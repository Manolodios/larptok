package com.descargador.videos;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.webkit.MimeTypeMap;

import androidx.core.app.NotificationCompat;
import androidx.core.content.FileProvider;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Chequea la version publicada en GitHub, avisa con una notificacion y, si el
 * usuario toca, descarga el APK nuevo y abre el instalador del sistema.
 */
public class UpdateChecker {

    public static final String RELEASES_PAGE_URL =
            "https://github.com/Manolodios/larptok/releases";
    private static final String RELEASES_URL =
            "https://api.github.com/repos/Manolodios/larptok/releases?per_page=10";
    private static final String CHANNEL_ID = "larptok_updates";
    private static final int NOTIFICATION_ID = 42;
    private static final String UPDATES_DIR = "updates";

    public interface Callback {
        void onUpdateFound(String tag, String apkUrl, long apkSize);
        void onNoUpdate();
        void onError(String message);
    }

    public static void checkForUpdate(final Context context, final Callback callback) {
        final String currentVersion = getVersionName(context);
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    JSONObject release = fetchLatestRelease();
                    String tag = release.optString("tag_name", "");
                    String apkUrl = pickApkUrl(release);
                    if (apkUrl.isEmpty()) {
                        callback.onNoUpdate();
                        return;
                    }
                    if (isNewerVersion(tag, currentVersion)) {
                        callback.onUpdateFound(displayVersion(tag), apkUrl, release.optLong("apkSize", 0L));
                    } else {
                        callback.onNoUpdate();
                    }
                } catch (Exception e) {
                    callback.onError(e.getMessage() == null ? "update_check_error" : e.getMessage());
                }
            }
        }).start();
    }

    static int getVersionCode(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(
                    context.getPackageName(), 0);
            return info.versionCode;
        } catch (PackageManager.NameNotFoundException e) {
            return 0;
        }
    }

    static String getVersionName(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(
                    context.getPackageName(), 0);
            return info.versionName == null ? "0" : info.versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "0";
        }
    }

    static JSONObject fetchLatestRelease() throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(RELEASES_URL).openConnection();
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(10000);
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        connection.setRequestProperty("User-Agent", "larptok-update-check");
        connection.connect();
        try {
            int code = connection.getResponseCode();
            if (code != 200) {
                throw new IllegalStateException("HTTP " + code);
            }
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(connection.getInputStream(), "UTF-8"));
            StringBuilder builder = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                builder.append(line);
            }
            reader.close();
            // La API devuelve un array de releases; elegimos el de mayor
            // version, porque /releases/latest solo mira la fecha de creacion
            // y un tag recreado podria quedar por encima del mas nuevo.
            org.json.JSONArray releases = new org.json.JSONArray(builder.toString());
            JSONObject best = null;
            for (int i = 0; i < releases.length(); i++) {
                JSONObject candidate = releases.optJSONObject(i);
                if (candidate == null) {
                    continue;
                }
                String tag = candidate.optString("tag_name", "");
                if (candidate.optBoolean("draft", false)
                        || candidate.optBoolean("prerelease", false)
                        || isTestTag(tag)) {
                    continue;
                }
                if (pickApkUrl(candidate).isEmpty()) {
                    continue;
                }
                if (best == null || compareVersionTag(tag, best.optString("tag_name", "")) > 0) {
                    best = candidate;
                }
            }
            if (best == null) {
                throw new IllegalStateException("sin releases con APK");
            }
            // Guardamos el tamano del APK para mostrarlo en la notificacion.
            org.json.JSONArray assets = best.optJSONArray("assets");
            if (assets != null) {
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject asset = assets.optJSONObject(i);
                    if (asset != null && asset.optString("name", "").endsWith(".apk")) {
                        best.put("apkSize", asset.optLong("size", 0L));
                        break;
                    }
                }
            }
            return best;
        } finally {
            connection.disconnect();
        }
    }

    static boolean isTestTag(String tag) {
        if (tag == null) {
            return false;
        }
        String lower = tag.toLowerCase(java.util.Locale.ROOT);
        return lower.contains("-test")
                || lower.contains("-alpha")
                || lower.contains("-beta")
                || lower.contains("-rc");
    }

    /** Compara dos tags de version ("larptok-2.1" > "larptok-2.0"). */
    static int compareVersionTag(String a, String b) {
        int[] va = parseVersion(a);
        int[] vb = parseVersion(b);
        for (int i = 0; i < Math.max(va.length, vb.length); i++) {
            int x = i < va.length ? va[i] : 0;
            int y = i < vb.length ? vb[i] : 0;
            if (x != y) {
                return x > y ? 1 : -1;
            }
        }
        return 0;
    }

    static String pickApkUrl(JSONObject release) {
        if (release.has("assets")) {
            org.json.JSONArray assets = release.optJSONArray("assets");
            if (assets != null) {
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject asset = assets.optJSONObject(i);
                    if (asset != null && asset.optString("name", "").endsWith(".apk")) {
                        return asset.optString("browser_download_url", "");
                    }
                }
            }
        }
        return "";
    }

    /**
     * La version publicada (tag "larptok-2.1", versionName "2.1") gana si es
     * mas nueva que la instalada. Compara componente a componente, ignorando
     * el prefijo "larptok-", "v" y cualquier sufijo no numerico.
     */
    static boolean isNewerVersion(String tag, String currentVersion) {
        int[] published = parseVersion(tag);
        int[] current = parseVersion(currentVersion);
        if (published.length == 0) {
            return false;
        }
        for (int i = 0; i < Math.max(published.length, current.length); i++) {
            int a = i < published.length ? published[i] : 0;
            int b = i < current.length ? current[i] : 0;
            if (a != b) {
                return a > b;
            }
        }
        return false;
    }

    static int[] parseVersion(String version) {
        String cleaned = version.toLowerCase()
                .replace("larptok-", "")
                .replace("larptok", "")
                .replaceAll("^v", "");
        String[] parts = cleaned.split("\\.");
        java.util.List<Integer> numbers = new java.util.ArrayList<>();
        for (String part : parts) {
            String digits = part.replaceAll("\\D", "");
            if (digits.isEmpty()) {
                continue;
            }
            numbers.add(Integer.parseInt(digits));
        }
        int[] result = new int[numbers.size()];
        for (int i = 0; i < numbers.size(); i++) {
            result[i] = numbers.get(i);
        }
        return result;
    }

    static String displayVersion(String tag) {
        String cleaned = tag.toLowerCase()
                .replace("larptok-", "")
                .replace("larptok", "");
        if (cleaned.startsWith("v")) {
            cleaned = cleaned.substring(1);
        }
        return cleaned.isEmpty() ? tag : cleaned;
    }

    public static void showUpdateNotification(Context context, String tag, String apkUrl) {
        createNotificationChannel(context);
        String text = context.getString(R.string.update_available_text, tag);
        Intent downloadIntent = new Intent(context, MainActivity.class)
                .setAction("ACTION_DOWNLOAD")
                .putExtra("update_apk_url", apkUrl);
        PendingIntent pending = PendingIntent.getActivity(
                context, 0, downloadIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder builder =
                new NotificationCompat.Builder(context, CHANNEL_ID)
                        .setSmallIcon(R.drawable.ic_tab_downloads)
                        .setContentTitle(context.getString(R.string.update_available_title))
                        .setContentText(text)
                        .setContentIntent(pending)
                        .setAutoCancel(true);
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            manager.notify(NOTIFICATION_ID, builder.build());
        }
    }

    static void createNotificationChannel(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.update_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT);
            NotificationManager manager =
                    (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    /** Abre la pagina de releases de GitHub en el navegador. */
    public static void openReleasesPage(Context context, String releaseUrl) {
        String target = (releaseUrl != null && releaseUrl.startsWith("https://"))
                ? releaseUrl
                : RELEASES_PAGE_URL;
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(target));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(intent);
        } catch (android.content.ActivityNotFoundException ignored) {
            // No hay navegador disponible en el dispositivo.
        }
    }

    /** Arranca la descarga del APK a updates/ y notifica el progreso. */
    public static void downloadUpdate(Context context, String apkUrl) {
        createNotificationChannel(context);
        String fileName = apkUrl.substring(apkUrl.lastIndexOf('/') + 1);
        if (fileName.isEmpty()) {
            fileName = "larptok-update.apk";
        }
        android.app.DownloadManager.Request request =
                new android.app.DownloadManager.Request(Uri.parse(apkUrl));
        request.setMimeType("application/vnd.android.package-archive");
        request.setTitle(context.getString(R.string.update_download_started));
        request.setDescription(context.getString(R.string.update_download_text));
        request.setNotificationVisibility(
                android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        request.setDestinationInExternalFilesDir(
                context, Environment.DIRECTORY_DOWNLOADS, UPDATES_DIR + "/" + fileName);
        android.app.DownloadManager manager =
                (android.app.DownloadManager) context.getSystemService(Context.DOWNLOAD_SERVICE);
        if (manager != null) {
            manager.enqueue(request);
        }
    }

    /** Abre el instalador del sistema sobre el APK descargado. */
    public static void installUpdate(Context context, File apkFile) {
        Uri uri = FileProvider.getUriForFile(
                context, context.getPackageName() + ".fileprovider", apkFile);
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(uri, "application/vnd.android.package-archive");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
    }
}
