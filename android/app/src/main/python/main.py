import os
import re
import urllib.request

# User-Agent de navegador movil: Instagram responde distinto segun el cliente
# y el embed publico necesita uno de navegador.
MOBILE_UA = (
    "Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) "
    "AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 "
    "Mobile/15E148 Safari/604.1"
)


def build_embed_url(link: str) -> str:
    """Convierte el link de un post en la URL del embed publico.

    El endpoint /embed/ de Instagram devuelve el HTML del post sin exigir
    sesion para contenido publico. Devuelve '' si el link no es un post.
    """
    if not link:
        return ""
    match = re.search(r"instagram\.com/(?:p|reel|tv)/([A-Za-z0-9_-]+)", link)
    if not match:
        return ""
    return "https://www.instagram.com/p/%s/embed/" % match.group(1)


def _unescape(value: str) -> str:
    return value.replace("\\/", "/").replace("&amp;", "&")


def _normalize_embedded_html(html: str) -> str:
    """Deshace el escapado doble del JSON incrustado en el embed.

    Instagram mete el JSON dentro de un script como texto escapado:
    \\"video_url\\" y https:\\\\/\\\\/... Hay que normalizarlo antes de buscar.
    """
    return re.sub(r'\\+/', "/", re.sub(r'\\+"', '"', html))


def extract_media_url_from_embed(html: str) -> str:
    """Saca la URL directa del archivo multimedia del HTML del embed.

    Busca primero el video (mp4) y despues la imagen, porque un post puede
    tener ambos. Devuelve '' si no encuentra nada.
    """
    if not html:
        return ""

    html = _normalize_embedded_html(html)

    # 1) video: meta og:video o "video_url" en el JSON incrustado.
    for pattern in (
        r'<meta[^>]+property="og:video"[^>]+content="([^"]+)"',
        r'"video_url"\s*:\s*"([^"]+)"',
    ):
        match = re.search(pattern, html)
        if match:
            url = _unescape(match.group(1))
            if url.startswith("http"):
                return url

    # Un video bloqueado (copyright o pais) marca is_video=true pero no
    # expone video_url. Devolver la portada haria descargar una imagen falsa.
    if re.search(r'"is_video"\s*:\s*true', html) or "GraphVideo" in html:
        return ""

    # 2) imagen: meta og:image o el <img> del embed.
    for pattern in (
        r'<meta[^>]+property="og:image"[^>]+content="([^"]+)"',
        r'<img[^>]+class="[^"]*EmbeddedMedia[^"]*"[^>]+src="([^"]+)"',
        r'<img[^>]+src="(https://[^"]*cdninstagram\.com[^"]+)"',
    ):
        match = re.search(pattern, html)
        if match:
            url = _unescape(match.group(1))
            if url.startswith("http"):
                return url

    return ""


def _decode_embedded_url(value: str) -> str:
    """Limpia escapes que Instagram deja dentro de las URLs del embed."""
    decoded = _unescape(value)
    return decoded.replace("\\u0025", "%").replace("&#92;u0025", "%").replace("&#37;", "%")


def _is_image_url(url: str) -> bool:
    lower = url.lower()
    return any(ext in lower for ext in (".jpg", ".jpeg", ".png", ".webp"))


def _image_dedup_key(url: str) -> str:
    return url.split("?", 1)[0].split("#", 1)[0].lower()


def extract_image_media_urls(html: str) -> list:
    """Devuelve todas las URLs de imagen publicas que expone el embed.

    Un post simple devuelve una foto. Un carrusel devuelve cada foto de
    edge_sidecar_to_children, sin repetir la portada ni bajar videos.
    """
    if not html:
        return []

    html = _normalize_embedded_html(html)
    sidecar_key = '"edge_sidecar_to_children"'

    if sidecar_key in html:
        part = html.split(sidecar_key, 1)[1]
        nodes = list(re.finditer(r'"node"\s*:\s*{', part))
        urls = []
        seen = set()
        for index, node in enumerate(nodes):
            chunk_end = nodes[index + 1].start() if index + 1 < len(nodes) else len(part)
            chunk = part[node.end():chunk_end]
            if re.search(r'"is_video"\s*:\s*true', chunk):
                continue
            match = re.search(r'"display_url"\s*:\s*"([^"]+)"', chunk)
            if not match:
                continue
            url = _decode_embedded_url(match.group(1))
            if not url.startswith("http") or not _is_image_url(url):
                continue
            key = _image_dedup_key(url)
            if key in seen:
                continue
            seen.add(key)
            urls.append(url)
        return urls

    if re.search(r'"is_video"\s*:\s*true', html) or "GraphVideo" in html:
        return []

    for pattern in (
        r'<meta[^>]+property="og:image"[^>]+content="([^"]+)"',
        r'<img[^>]+class="[^"]*EmbeddedMedia[^"]*"[^>]+src="([^"]+)"',
        r'<img[^>]+src="(https://[^"]*cdninstagram\.com[^"]+)"',
    ):
        match = re.search(pattern, html)
        if match:
            url = _decode_embedded_url(match.group(1))
            if url.startswith("http") and _is_image_url(url):
                return [url]
    return []


def fetch_embed_html(url: str) -> str:
    """Descarga el HTML del embed publico. Devuelve '' si falla."""
    if not url:
        return ""
    request = urllib.request.Request(
        url,
        headers={"User-Agent": MOBILE_UA, "Accept-Language": "es-AR,es;q=0.9,en;q=0.8"},
    )
    try:
        with urllib.request.urlopen(request, timeout=12) as response:
            return response.read().decode("utf-8", "replace")
    except Exception:
        return ""


def _is_hls(url: str) -> bool:
    return ".m3u8" in (url or "").lower()


def _pick_best_format(formats) -> str:
    """Elige el mejor archivo progresivo, nunca un playlist HLS.

    DownloadManager no puede descargar un .m3u8 como si fuera un video:
    bajaría la lista de segmentos, no la película.
    """
    best = None
    best_key = None
    for fmt in formats:
        if not isinstance(fmt, dict):
            continue
        url = fmt.get("url")
        if not url or not url.startswith("http") or _is_hls(url):
            continue
        if fmt.get("vcodec") == "none":
            continue
        key = (fmt.get("height") or 0, fmt.get("tbr") or 0)
        if best_key is None or key > best_key:
            best_key = key
            best = fmt
    return best["url"] if best else ""


def get_media_url(link: str, cookie_path: str = "") -> str:
    """Devuelve la URL directa del archivo multimedia de un link publico.

    Estrategia:
      1. Embed publico de Instagram (sin login, sin cookies).
      2. yt-dlp, usando cookies de sesion si las configuraste.

    Retorna '' si no se pudo extraer.
    """
    if not link:
        return ""

    # 1) Embed publico: no pide sesion para posts publicos.
    embed_url = build_embed_url(link)
    if embed_url:
        html = fetch_embed_html(embed_url)
        extracted = extract_media_url_from_embed(html)
        if extracted:
            return extracted

    # 2) yt-dlp como respaldo (con o sin cookies).
    opts = {
        "quiet": True,
        "no_warnings": True,
        "skip_download": True,
        "noplaylist": True,
        "socket_timeout": 15,
        "http_headers": {
            "User-Agent": MOBILE_UA,
            "Accept-Language": "es-AR,es;q=0.9,en;q=0.8",
        },
    }
    if "tiktok.com" in link.lower():
        opts["http_headers"]["Referer"] = "https://www.tiktok.com/"

    if cookie_path and os.path.isfile(cookie_path):
        opts["cookiefile"] = cookie_path

    try:
        from yt_dlp import YoutubeDL

        with YoutubeDL(opts) as ydl:
            info = ydl.extract_info(link, download=False)
    except Exception:
        return ""

    if not info:
        return ""

    # extract_info puede devolver un playlist si el link lo es; tomamos la
    # primera entrada valida.
    if isinstance(info, dict) and info.get("_type") == "playlist":
        entries = info.get("entries") or []
        info = entries[0] if entries else None
        if not info:
            return ""

    if not isinstance(info, dict):
        return ""

    url = info.get("url")
    if url and not _is_hls(url):
        return url

    # yt-dlp suele devolver el archivo en formats, no en url (por ejemplo X).
    # Hay que elegir el MP4 progresivo de mayor calidad y descartar los HLS.
    best = _pick_best_format(info.get("formats") or [])
    if best:
        return best

    return ""


def get_image_media_urls(link: str) -> list:
    """Devuelve las URLs de imagenes publicas de un post de Instagram.

    Solo usa el embed publico: si el link no es un post devuelve [] y no
    recurre a yt-dlp, porque aca se piden fotos, no videos.
    """
    if not link:
        return []
    embed_url = build_embed_url(link)
    if not embed_url:
        return []
    return extract_image_media_urls(fetch_embed_html(embed_url))
