package com.descargador.videos;

import android.Manifest;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.view.LayoutInflater;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ProgressBar;
import android.widget.Toast;
import android.webkit.CookieManager;
import android.webkit.URLUtil;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.chaquo.python.Python;
import com.chaquo.python.PyObject;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {

    private static final int TAB_HOME = 0;
    private static final int TAB_DOWNLOADS = 1;
    private static final int TAB_FAVORITES = 2;
    private static final int TAB_HISTORY = 3;
    private static final int TAB_SETTINGS = 4;

    private static final int REQUEST_STORAGE = 1;
    private static final int REQUEST_NOTIFICATIONS = 2;
    private static final long DUPLICATE_WINDOW_MS = 2000L;
    private static final int EMBED_CAPTURE_ATTEMPTS = 8;
    private static final long EMBED_CAPTURE_DELAY_MS = 1500L;
    private static final String MOBILE_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/136.0.0.0 Mobile Safari/537.36";
    private static final java.util.regex.Pattern INSTAGRAM_POST_PATTERN =
            java.util.regex.Pattern.compile(
                    "instagram\\.com/(?:p|reel|tv)/([A-Za-z0-9_-]+)");
    private static final java.util.regex.Pattern INSTAGRAM_STORIES_PATTERN =
            java.util.regex.Pattern.compile("instagram\\.com/stories/");
    private static final java.util.regex.Pattern FIRST_URL_PATTERN =
            java.util.regex.Pattern.compile("https?://[^\\s<>\"']+");
    private static final String PREFS_NAME = "larptok_prefs";
    private static final String PREF_AVATAR_URI = "avatar_uri";
    private static final String PREF_COOKIES_URI = "cookies_uri";
    private static final String PREF_HISTORY_JSON = "download_history_json";
    private static final int MAX_HISTORY_ITEMS = 50;
    private static final String COOKIES_FILE_NAME = "instagram_cookies.txt";
    private static final String[] SUPPORTED_HOSTS = {
            "instagram.com", "tiktok.com", "facebook.com", "fb.watch",
            "x.com", "twitter.com"
    };

    private EditText editUrl;
    private TextView btnPasteOrClear;
    private TextView chipClipboard;
    private Button btnProcesar;
    private ProgressBar progressBar;
    private WebView webView;
    private View homeEmptyState;
    private View homeCardBadge;
    private ImageView homeCardIcon;
    private ProgressBar homeCardSpinner;
    private TextView homeCardTitle;
    private TextView homeCardSubtitle;
    private ProgressBar homeCardProgressBar;
    private View homeCardActions;
    private View homeCardPlatforms;
    private TextView tvEstado;
    private TextView tvStatusAction;
    private TextView tvDownloadsSummary;
    private String detectedClipboardUrl;
    private String currentSourceUrl;

    private final Handler downloadHandler = new Handler(Looper.getMainLooper());
    private long activeDownloadId = -1L;
    private String activeDownloadFileName = "";
    private boolean downloadReceiverRegistered = false;
    private final BroadcastReceiver downloadReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (!DownloadManager.ACTION_DOWNLOAD_COMPLETE.equals(intent.getAction())) {
                return;
            }
            long completedId = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L);
            if (completedId != -1L && completedId == activeDownloadId) {
                checkActiveDownloadStatus();
            }
        }
    };
    private final Runnable downloadProgressPoll = new Runnable() {
        @Override
        public void run() {
            if (activeDownloadId == -1L || isFinishing() || isDestroyed()) {
                return;
            }
            checkActiveDownloadStatus();
            if (activeDownloadId != -1L) {
                downloadHandler.postDelayed(this, 400L);
            }
        }
    };

    private enum CardState {
        IDLE,
        SEARCHING,
        DOWNLOADING,
        DONE,
        ERROR
    }

    private TextView tvHistoryCount;
    private TextView actionClearHistory;
    private View historyEmptyState;
    private View historyScroll;
    private LinearLayout historyList;
    private JSONArray historyItems = new JSONArray();

    private LinearLayout[] tabs;
    private View[] contents;
    private ImageView[] icons;
    private TextView[] labels;
    private TextView badgeDownloads;
    private View badgeHistory;

    private int currentTab = TAB_HOME;
    private int downloadsCount = 0;
    private boolean historyPending = false;
    private boolean updateDialogShown = false;
    private boolean pageLoadFailed = false;
    private boolean awaitingEmbedCapture = false;
    private boolean networkCaptureEnabled = false;
    private boolean embedCaptureScheduled = false;
    private int embedCaptureAttempts = 0;

    private String lastDownloadUrl;
    private long lastDownloadAt = 0L;

    private String pendingDownloadUrl;
    private String pendingDownloadContentDisposition;
    private String pendingDownloadMimeType;
    private String pendingDownloadUserAgent;

private View imagePickerOverlay;
private LinearLayout imagePickerTrack;
private Button imagePickerCancel;
private Button imagePickerDownload;
private TextView imagePickerSelectAll;
private final List<String> imagePickerUrls = new ArrayList<>();
private final List<Boolean> imagePickerSelected = new ArrayList<>();
private final List<ImageView> imagePickerViews = new ArrayList<>();
private final List<CheckBox> imagePickerChecks = new ArrayList<>();

    private View avatarContainer;
    private ImageView imgAvatar;
    private ImageView icAvatarPlaceholder;
    private TextView tvProfileHint;
    private TextView actionRemovePhoto;
    private ActivityResultLauncher<String[]> avatarPicker;
    private String avatarUri;

    private TextView tvCookiesHint;
    private TextView actionRemoveCookies;
    private TextView actionCheckUpdates;
    private TextView tvUpdateStatus;
    private ActivityResultLauncher<String[]> cookiePicker;
    private String cookiesUri;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        editUrl = findViewById(R.id.editUrl);
        btnPasteOrClear = findViewById(R.id.btnPasteOrClear);
        chipClipboard = findViewById(R.id.chipClipboard);
        btnProcesar = findViewById(R.id.btnProcesar);
        progressBar = findViewById(R.id.progressBar);
        webView = findViewById(R.id.webView);
        homeEmptyState = findViewById(R.id.homeEmptyState);
        homeCardBadge = findViewById(R.id.homeCardBadge);
        homeCardIcon = findViewById(R.id.homeCardIcon);
        homeCardSpinner = findViewById(R.id.homeCardSpinner);
        homeCardTitle = findViewById(R.id.homeCardTitle);
        homeCardSubtitle = findViewById(R.id.homeCardSubtitle);
        homeCardProgressBar = findViewById(R.id.homeCardProgressBar);
        homeCardActions = findViewById(R.id.homeCardActions);
        homeCardPlatforms = findViewById(R.id.homeCardPlatforms);
        findViewById(R.id.homeCardActionHistory).setOnClickListener(v -> selectTab(TAB_HISTORY));
        findViewById(R.id.homeCardActionNew).setOnClickListener(v -> {
            editUrl.setText("");
            clearStatusAction();
            setLoading(false);
            tvEstado.setText(R.string.status_ready);
            setHomeCardState(CardState.IDLE, null, -1);
            checkClipboardSuggestion();
        });
        registerDownloadReceiver();
        setHomeCardState(CardState.IDLE, null, -1);
        tvEstado = findViewById(R.id.tvEstado);
        tvStatusAction = findViewById(R.id.tvStatusAction);
        tvDownloadsSummary = findViewById(R.id.tvDownloadsSummary);
        tvHistoryCount = findViewById(R.id.tvHistoryCount);
        actionClearHistory = findViewById(R.id.actionClearHistory);
        historyEmptyState = findViewById(R.id.historyEmptyState);
        historyScroll = findViewById(R.id.historyScroll);
        historyList = findViewById(R.id.historyList);
        actionClearHistory.setOnClickListener(v -> confirmClearHistory());
        loadHistory();
        renderHistory();
        imagePickerOverlay = findViewById(R.id.imagePickerOverlay);
        imagePickerTrack = findViewById(R.id.imagePickerTrack);
        imagePickerCancel = findViewById(R.id.imagePickerCancel);
        imagePickerDownload = findViewById(R.id.imagePickerDownload);
        imagePickerSelectAll = findViewById(R.id.imagePickerSelectAll);
        imagePickerCancel.setOnClickListener(v -> hideImagePicker());
        imagePickerDownload.setOnClickListener(v -> downloadSelectedImages());
        imagePickerSelectAll.setOnClickListener(v -> toggleSelectAllImages());

        btnPasteOrClear.setOnClickListener(v -> {
            if (editUrl.getText().length() > 0) {
                editUrl.setText("");
                clearStatusAction();
                setLoading(false);
                tvEstado.setText(R.string.status_ready);
                setHomeCardState(CardState.IDLE, null, -1);
                checkClipboardSuggestion();
            } else {
                pasteFromClipboard();
            }
        });

        chipClipboard.setOnClickListener(v -> {
            if (detectedClipboardUrl != null && !detectedClipboardUrl.isEmpty()) {
                editUrl.setText(detectedClipboardUrl);
                editUrl.setSelection(detectedClipboardUrl.length());
                chipClipboard.setVisibility(View.GONE);
                clearStatusAction();
            }
        });

        editUrl.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                updatePasteClearButton();
                if (detectedClipboardUrl != null
                        && s.toString().trim().equals(detectedClipboardUrl)) {
                    chipClipboard.setVisibility(View.GONE);
                }
            }
        });

        editUrl.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                btnProcesar.performClick();
                return true;
            }
            return false;
        });
        updatePasteClearButton();

        tabs = new LinearLayout[]{
                findViewById(R.id.tabHome),
                findViewById(R.id.tabDownloads),
                findViewById(R.id.tabFavorites),
                findViewById(R.id.tabHistory),
                findViewById(R.id.tabSettings)
        };
        contents = new View[]{
                findViewById(R.id.contentHome),
                findViewById(R.id.contentDownloads),
                findViewById(R.id.contentFavorites),
                findViewById(R.id.contentHistory),
                findViewById(R.id.contentSettings)
        };
        icons = new ImageView[]{
                findViewById(R.id.iconHome),
                findViewById(R.id.iconDownloads),
                findViewById(R.id.iconFavorites),
                findViewById(R.id.iconHistory),
                findViewById(R.id.iconSettings)
        };
        labels = new TextView[]{
                findViewById(R.id.labelHome),
                findViewById(R.id.labelDownloads),
                findViewById(R.id.labelFavorites),
                findViewById(R.id.labelHistory),
                findViewById(R.id.labelSettings)
        };
        badgeDownloads = findViewById(R.id.badgeDownloads);
        badgeHistory = findViewById(R.id.badgeHistory);

        avatarContainer = findViewById(R.id.avatarContainer);
        imgAvatar = findViewById(R.id.imgAvatar);
        icAvatarPlaceholder = findViewById(R.id.icAvatarPlaceholder);
        tvProfileHint = findViewById(R.id.tvProfileHint);
        actionRemovePhoto = findViewById(R.id.actionRemovePhoto);

        avatarPicker = registerForActivityResult(
                new ActivityResultContracts.OpenDocument(),
                uri -> {
                    if (uri == null) {
                        return;
                    }
                    try {
                        getContentResolver().takePersistableUriPermission(
                                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    } catch (SecurityException ignored) {
                        // Algunos proveedores de imágenes no permiten conservar el permiso.
                    }
                    avatarUri = uri.toString();
                    getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                            .edit()
                            .putString(PREF_AVATAR_URI, avatarUri)
                            .apply();
                    loadAvatar(uri);
                });

        View.OnClickListener chooseAvatar = v -> avatarPicker.launch(new String[]{"image/*"});
        avatarContainer.setOnClickListener(chooseAvatar);
        findViewById(R.id.actionChangePhoto).setOnClickListener(chooseAvatar);
        actionRemovePhoto.setOnClickListener(v -> removeAvatar());

        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        avatarUri = prefs.getString(PREF_AVATAR_URI, null);
        if (avatarUri != null) {
            loadAvatar(Uri.parse(avatarUri));
        }

        tvCookiesHint = findViewById(R.id.tvCookiesHint);
        actionRemoveCookies = findViewById(R.id.actionRemoveCookies);

        cookiePicker = registerForActivityResult(
                new ActivityResultContracts.OpenDocument(),
                uri -> {
                    if (uri == null) {
                        return;
                    }
                    if (!copyCookiesToPrivateStorage(uri)) {
                        tvCookiesHint.setText(R.string.cookies_error);
                        return;
                    }
                    try {
                        getContentResolver().takePersistableUriPermission(
                                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    } catch (SecurityException ignored) {
                        // Sin permiso persistente el archivo sigue copiado localmente.
                    }
                    cookiesUri = uri.toString();
                    getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                            .edit()
                            .putString(PREF_COOKIES_URI, cookiesUri)
                            .apply();
                    refreshCookiesUi();
                });

        View.OnClickListener pickCookies = v ->
                cookiePicker.launch(new String[]{"*/*"});
        findViewById(R.id.actionPickCookies).setOnClickListener(pickCookies);
        actionRemoveCookies.setOnClickListener(v -> removeCookies());

        actionCheckUpdates = findViewById(R.id.actionCheckUpdates);
        tvUpdateStatus = findViewById(R.id.tvUpdateStatus);
        actionCheckUpdates.setOnClickListener(v -> checkUpdatesManually());

        cookiesUri = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .getString(PREF_COOKIES_URI, null);
        if (cookiesUri != null) {
            // Revalidamos el permiso: si expiro, seguimos con el archivo local.
            copyCookiesToPrivateStorage(Uri.parse(cookiesUri));
        }
        refreshCookiesUi();

        for (int i = 0; i < tabs.length; i++) {
            final int tab = i;
            tabs[i].setOnClickListener(v -> selectTab(tab));
        }

        webView.getSettings().setJavaScriptEnabled(true);
        webView.getSettings().setDomStorageEnabled(true);
        webView.getSettings().setAllowFileAccess(false);
        webView.getSettings().setAllowContentAccess(false);
        webView.getSettings().setUserAgentString(MOBILE_USER_AGENT);
        webView.getSettings().setMediaPlaybackRequiresUserGesture(false);
        webView.setBackgroundColor(getColor(R.color.surface));

        checkUpdatesOnOpen(getIntent());

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                pageLoadFailed = false;
                if (!awaitingEmbedCapture || url == null || !url.contains("/embed/")) {
                    awaitingEmbedCapture = false;
                }
                homeEmptyState.setVisibility(View.GONE);
                setLoading(true);
                tvEstado.setText(R.string.status_loading);
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) {
                    pageLoadFailed = true;
                    setLoading(false);
                    tvEstado.setText("Error al cargar (" + error.getDescription() + ")");
                }
            }

            @Override
            public void onReceivedHttpError(WebView view, WebResourceRequest request,
                                            WebResourceResponse errorResponse) {
                if (request.isForMainFrame()) {
                    pageLoadFailed = true;
                    setLoading(false);
                    tvEstado.setText("Error HTTP " + errorResponse.getStatusCode());
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (!pageLoadFailed) {
                    setLoading(awaitingEmbedCapture);
                    tvEstado.setText(awaitingEmbedCapture
                            ? R.string.status_embed_opening
                            : R.string.status_ready);
                }
                if (awaitingEmbedCapture && !pageLoadFailed) {
                    scheduleEmbedCapture(EMBED_CAPTURE_DELAY_MS);
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();
                if (isMediaUrl(url)) {
                    startDownload(url, null, null, null);
                    return true;
                }
                return false;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                if (isMediaUrl(url)) {
                    startDownload(url, null, null, null);
                    return true;
                }
                return false;
            }

            @Override
            public android.webkit.WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();
                if (request.getUrl().getHost() != null) {
                    String host = request.getUrl().getHost().toLowerCase(Locale.ROOT);
                    boolean isResourceHost = host.endsWith("instagram.com")
                            || host.endsWith("instagramstatic.com")
                            || host.endsWith("cdninstagram.com")
                            || host.endsWith("tiktok.com")
                            || host.endsWith("tiktokcdn.com")
                            || host.endsWith("tiktokv.com")
                            || host.endsWith("fb.watch")
                            || host.endsWith("facebook.com")
                            || host.endsWith("fbcdn.net")
                            || host.equals("x.com")
                            || host.endsWith(".x.com")
                            || host.equals("twitter.com")
                            || host.endsWith(".twitter.com")
                            || host.equals("twimg.com")
                            || host.endsWith(".twimg.com")
                            || host.contains("instagram")
                            || host.contains("tiktok")
                            || host.contains("facebook");
                    if (networkCaptureEnabled && isResourceHost
                            && isVideoUrl(url) && !isLikelyThumbnail(url)) {
                        view.post(() -> startDownload(url, null, null, null));
                    }
                }
                return super.shouldInterceptRequest(view, request);
            }
        });

        webView.setDownloadListener((url, userAgent, contentDisposition, mimeType, contentLength) ->
                startDownload(url, contentDisposition, mimeType, userAgent));

        btnProcesar.setOnClickListener(v -> {
            clearStatusAction();
            String rawInput = editUrl.getText().toString().trim();
            String url = extractFirstUrl(rawInput);
            if (!url.isEmpty() && !url.equals(rawInput)) {
                editUrl.setText(url);
                editUrl.setSelection(url.length());
            }
            if (!isSupportedUrl(url)) {
                setLoading(false);
                tvEstado.setText("URL no válida: pegá un link de instagram.com, tiktok.com, facebook.com, fb.watch, x.com o twitter.com");
                return;
            }
            if (isInstagramStoriesUrl(url) && getCookiesLocalPath().isEmpty()) {
                setLoading(false);
                tvEstado.setText(R.string.stories_require_cookies);
                showStatusAction(R.string.action_go_settings, () -> selectTab(TAB_SETTINGS));
                return;
            }
            currentSourceUrl = url;
            hideKeyboard();
            pageLoadFailed = false;
            networkCaptureEnabled = true;
            setLoading(true);
            setHomeCardState(CardState.SEARCHING, detectPlatformLabel(url), -1);
            tvEstado.setText(R.string.status_searching);
            btnProcesar.setEnabled(false);

            // yt-dlp hace red y puede tardar: nunca en el hilo principal.
            new Thread(() -> {
                List<String> imageUrls = getImageMediaUrls(url);
                if (!imageUrls.isEmpty()) {
                    runOnUiThread(() -> {
                        btnProcesar.setEnabled(true);
                        setLoading(false);
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        networkCaptureEnabled = false;
                        awaitingEmbedCapture = false;
                        if (imageUrls.size() == 1) {
                            startDownload(imageUrls.get(0), null, null, null);
                            markHistoryPending();
                            requestLegacyStoragePermission();
                            return;
                        }
                        showImagePicker(imageUrls);
                    });
                    return;
                }

                String extracted = getBestQualityUrl(url);
                runOnUiThread(() -> {
                    btnProcesar.setEnabled(true);
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }

                    if (!extracted.isEmpty()) {
                        setLoading(false);
                        startDownload(extracted, null, null, null);
                        markHistoryPending();
                        requestLegacyStoragePermission();
                        return;
                    }

                    String embedUrl = buildInstagramEmbedUrl(url);
                    homeEmptyState.setVisibility(View.GONE);
                    if (!embedUrl.isEmpty()) {
                        // El embed publico se renderiza sin login y expone el
                        // archivo cuando el JavaScript termina de cargarlo.
                        tvEstado.setText(R.string.status_embed_opening);
                        awaitingEmbedCapture = true;
                        embedCaptureAttempts = 0;
                        webView.loadUrl(embedUrl);
                    } else {
                        tvEstado.setText(R.string.status_loading);
                        webView.loadUrl(url);
                    }
                    markHistoryPending();
                    requestLegacyStoragePermission();
                });
            }, "larptok-extract").start();
        });

        selectTab(TAB_HOME);
        updateBadges();
        handleShareIntent(getIntent());
    }

    private void selectTab(int tab) {
        currentTab = tab;
        for (int i = 0; i < tabs.length; i++) {
            boolean selected = i == tab;
            tabs[i].setSelected(selected);
            contents[i].setVisibility(selected ? View.VISIBLE : View.GONE);
            int color = getColor(selected ? R.color.tab_selected : R.color.text_secondary);
            icons[i].setColorFilter(color);
            labels[i].setTextColor(color);
        }
        if (tab == TAB_HISTORY) {
            historyPending = false;
        }
        updateBadges();
    }

    private void updateBadges() {
        if (downloadsCount > 0) {
            badgeDownloads.setText(downloadsCount > 99 ? "99+" : String.valueOf(downloadsCount));
            badgeDownloads.setVisibility(View.VISIBLE);
            tvDownloadsSummary.setText(getString(R.string.downloads_summary, downloadsCount));
        } else {
            badgeDownloads.setVisibility(View.GONE);
            tvDownloadsSummary.setText(R.string.empty_downloads);
        }
        badgeHistory.setVisibility(historyPending ? View.VISIBLE : View.GONE);
    }

    private void markHistoryPending() {
        historyPending = true;
        updateBadges();
    }

    private void loadHistory() {
        String raw = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .getString(PREF_HISTORY_JSON, "[]");
        try {
            historyItems = new JSONArray(raw);
        } catch (JSONException e) {
            historyItems = new JSONArray();
        }
    }

    private void saveHistory() {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .edit()
                .putString(PREF_HISTORY_JSON, historyItems.toString())
                .apply();
    }

    private void addHistoryEntry(String sourceUrl, String fileName) {
        try {
            JSONObject entry = new JSONObject();
            entry.put("url", sourceUrl == null ? "" : sourceUrl);
            entry.put("platform", detectPlatformLabel(sourceUrl));
            entry.put("fileName", fileName == null ? "" : fileName);
            entry.put("timestamp", System.currentTimeMillis());

            JSONArray updated = new JSONArray();
            updated.put(entry);
            for (int i = 0; i < historyItems.length() && updated.length() < MAX_HISTORY_ITEMS; i++) {
                JSONObject existing = historyItems.optJSONObject(i);
                if (existing != null) {
                    updated.put(existing);
                }
            }
            historyItems = updated;
            saveHistory();
            renderHistory();
        } catch (JSONException ignored) {
            // No bloquear la descarga si falla el guardado del historial.
        }
    }

    private void removeHistoryEntry(int index) {
        JSONArray updated = new JSONArray();
        for (int i = 0; i < historyItems.length(); i++) {
            if (i != index) {
                JSONObject existing = historyItems.optJSONObject(i);
                if (existing != null) {
                    updated.put(existing);
                }
            }
        }
        historyItems = updated;
        saveHistory();
        renderHistory();
    }

    private void confirmClearHistory() {
        if (historyItems.length() == 0) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.history_clear_title)
                .setMessage(R.string.history_clear_message)
                .setPositiveButton(R.string.history_clear_confirm, (dialog, which) -> {
                    historyItems = new JSONArray();
                    saveHistory();
                    renderHistory();
                })
                .setNegativeButton(R.string.history_cancel, null)
                .show();
    }

    private String detectPlatformLabel(String url) {
        if (url == null) {
            return getString(R.string.history_platform_web);
        }
        String lower = url.toLowerCase(Locale.ROOT);
        if (lower.contains("instagram.com") || lower.contains("cdninstagram.com")) {
            return getString(R.string.platform_instagram);
        }
        if (lower.contains("tiktok.com") || lower.contains("tiktokcdn.com")
                || lower.contains("tiktokv.com")) {
            return getString(R.string.platform_tiktok);
        }
        if (lower.contains("facebook.com") || lower.contains("fb.watch")
                || lower.contains("fbcdn.net")) {
            return getString(R.string.platform_facebook);
        }
        if (lower.contains("x.com") || lower.contains("twitter.com")
                || lower.contains("twimg.com")) {
            return getString(R.string.platform_x);
        }
        return getString(R.string.history_platform_web);
    }

    private void renderHistory() {
        if (historyList == null || historyEmptyState == null || historyScroll == null) {
            return;
        }
        historyList.removeAllViews();
        int count = historyItems.length();
        boolean hasItems = count > 0;
        historyEmptyState.setVisibility(hasItems ? View.GONE : View.VISIBLE);
        historyScroll.setVisibility(hasItems ? View.VISIBLE : View.GONE);
        actionClearHistory.setVisibility(hasItems ? View.VISIBLE : View.GONE);
        tvHistoryCount.setVisibility(hasItems ? View.VISIBLE : View.GONE);
        if (!hasItems) {
            return;
        }
        tvHistoryCount.setText(getString(R.string.history_count, count));

        LayoutInflater inflater = LayoutInflater.from(this);
        SimpleDateFormat fmt = new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault());
        for (int i = 0; i < count; i++) {
            JSONObject entry = historyItems.optJSONObject(i);
            if (entry == null) {
                continue;
            }
            final int index = i;
            final String url = entry.optString("url", "");
            final String platform = entry.optString("platform",
                    getString(R.string.history_platform_web));
            final String fileName = entry.optString("fileName", "");
            final long timestamp = entry.optLong("timestamp", 0L);

            View card = inflater.inflate(R.layout.item_history, historyList, false);
            ((TextView) card.findViewById(R.id.historyItemPlatform)).setText(platform);
            ((TextView) card.findViewById(R.id.historyItemDate)).setText(
                    timestamp > 0 ? fmt.format(new Date(timestamp)) : "");
            ((TextView) card.findViewById(R.id.historyItemUrl)).setText(url);
            TextView tvFile = card.findViewById(R.id.historyItemFile);
            if (fileName.isEmpty()) {
                tvFile.setVisibility(View.GONE);
            } else {
                tvFile.setText(fileName);
                tvFile.setVisibility(View.VISIBLE);
            }

            View.OnClickListener repeatAction = v -> {
                if (url.isEmpty()) {
                    return;
                }
                selectTab(TAB_HOME);
                editUrl.setText(url);
                editUrl.setSelection(url.length());
                chipClipboard.setVisibility(View.GONE);
                btnProcesar.performClick();
            };
            card.setOnClickListener(repeatAction);
            card.findViewById(R.id.historyItemRepeat).setOnClickListener(repeatAction);

            card.findViewById(R.id.historyItemCopy).setOnClickListener(v -> {
                ClipboardManager clipboard =
                        (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (clipboard != null && !url.isEmpty()) {
                    clipboard.setPrimaryClip(ClipData.newPlainText("larptok_url", url));
                    Toast.makeText(this, R.string.history_copied, Toast.LENGTH_SHORT).show();
                }
            });

            card.findViewById(R.id.historyItemDelete).setOnClickListener(
                    v -> removeHistoryEntry(index));

            historyList.addView(card);
        }
    }

    private boolean isSupportedUrl(String url) {
        try {
            Uri uri = Uri.parse(url);
            String scheme = uri.getScheme();
            if (scheme == null) {
                return false;
            }
            scheme = scheme.toLowerCase(Locale.ROOT);
            if (!scheme.equals("https") && !scheme.equals("http")) {
                return false;
            }
            if (uri.getUserInfo() != null) {
                return false;
            }
            String host = uri.getHost();
            if (host == null) {
                return false;
            }
            host = host.toLowerCase(Locale.ROOT);
            for (String domain : SUPPORTED_HOSTS) {
                if (host.equals(domain) || host.endsWith("." + domain)) {
                    return true;
                }
            }
        } catch (Exception ignored) {
            return false;
        }
        return false;
    }

    private boolean isMediaUrl(String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        return lower.contains(".mp4")
                || lower.contains(".jpg")
                || lower.contains(".jpeg")
                || lower.contains(".png")
                || lower.contains(".webp");
    }

    /**
     * La captura pasiva solo acepta videos: las imagenes del CDN incluyen
     * avatares, sprites y posters que no son el archivo pedido.
     */
    private boolean isVideoUrl(String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        return lower.contains(".mp4");
    }

    /** Descarta fotos de perfil y miniaturas que no son el archivo pedido. */
    private boolean isLikelyThumbnail(String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        return lower.contains("t51.2885-19")
                || lower.contains("s150x150")
                || lower.contains("s320x320")
                || lower.contains("/s100x100/");
    }

    /** Historias y destacados no tienen embed publico: exigen sesion. */
    private boolean isInstagramStoriesUrl(String url) {
        return url != null && INSTAGRAM_STORIES_PATTERN.matcher(url).find();
    }

    /**
     * Convierte un link de Instagram en su embed publico.
     * Devuelve "" si el link no es un post, reel o video.
     */
    private String buildInstagramEmbedUrl(String url) {
        if (url == null) {
            return "";
        }
        java.util.regex.Matcher matcher = INSTAGRAM_POST_PATTERN.matcher(url);
        if (!matcher.find()) {
            return "";
        }
        return "https://www.instagram.com/p/" + matcher.group(1) + "/embed/";
    }

    private void scheduleEmbedCapture(long delayMs) {
        if (embedCaptureScheduled) {
            return;
        }
        embedCaptureScheduled = true;
        webView.postDelayed(() -> {
            embedCaptureScheduled = false;
            captureMediaFromPage();
        }, delayMs);
    }

    /**
     * Lee el DOM del embed ya renderizado y busca el archivo multimedia.
     * El HTML inicial es solo JavaScript: la URL aparece despues de cargar.
     */
    private void captureMediaFromPage() {
        if (!awaitingEmbedCapture) {
            return;
        }
        if (embedCaptureAttempts >= EMBED_CAPTURE_ATTEMPTS) {
            awaitingEmbedCapture = false;
            setLoading(false);
            tvEstado.setText(R.string.status_embed_not_found);
            return;
        }
        embedCaptureAttempts++;

        String js = "(function(){"
                + "var m=document.querySelector('meta[property=\"og:video\"],"
                + "meta[property=\"og:video:secure_url\"]');"
                + "if(m&&m.content&&m.content.indexOf('http')===0){return m.content;}"
                + "var v=document.querySelector('video');"
                + "if(v){"
                + "if(v.currentSrc&&v.currentSrc.indexOf('http')===0){return v.currentSrc;}"
                + "if(v.src&&v.src.indexOf('http')===0){return v.src;}"
                + "var s=v.querySelector('source');"
                + "if(s&&s.src&&s.src.indexOf('http')===0){return s.src;}"
                + "return '';"
                + "}"
                + "var oi=document.querySelector('meta[property=\"og:image\"]');"
                + "if(oi&&oi.content&&oi.content.indexOf('http')===0){return oi.content;}"
                + "var i=document.querySelector('img.EmbeddedMedia,"
                + "img[src*=\"cdninstagram\"],img[src*=\"fbcdn\"]');"
                + "if(i&&i.src&&i.src.indexOf('http')===0){return i.src;}"
                + "return '';})()";

        webView.evaluateJavascript(js, value -> {
            String media = decodeJsString(value);
            if (!media.isEmpty() && isMediaUrl(media)) {
                awaitingEmbedCapture = false;
                tvEstado.setText("Estado: descargando...");
                startDownload(media, null, null, null);
            } else {
                scheduleEmbedCapture(EMBED_CAPTURE_DELAY_MS);
            }
        });
    }

    /** Convierte el valor JSON que devuelve evaluateJavascript en texto plano. */
    private String decodeJsString(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        if (trimmed.length() < 2 || !trimmed.startsWith("\"") || !trimmed.endsWith("\"")) {
            return "";
        }
        String body = trimmed.substring(1, trimmed.length() - 1);
        return body
                .replace("\\/", "/")
                .replace("\\u003d", "=")
                .replace("\\u0026", "&")
                .replace("\\\"", "\"")
                .replace("\\\\", "\\");
    }

    /**
     * Pide a Python (yt-dlp) la URL directa del archivo multimedia.
     * Devuelve "" si no se pudo extraer.
     */
    private String getBestQualityUrl(String url) {
        try {
            Python py = Python.getInstance();
            if (py == null) {
                return "";
            }
            PyObject module = py.getModule("main");
            PyObject result = module.callAttr("get_media_url", url, getCookiesLocalPath());
            if (result == null) {
                return "";
            }
            String extracted = result.toString();
            if (extracted == null) {
                return "";
            }
            extracted = extracted.trim();
            if (extracted.isEmpty() || extracted.equals(url)) {
                return "";
            }
            if (!extracted.startsWith("http")) {
                return "";
            }
            return extracted;
        } catch (Throwable ignored) {
            return "";
        }
    }

    /** Ruta local del cookies.txt, o "" si no hay cookies configuradas. */
    private List<String> getImageMediaUrls(String url) {
        try {
            Python py = Python.getInstance();
            if (py == null) {
                return new ArrayList<>();
            }
            PyObject module = py.getModule("main");
            PyObject result = module.callAttr("get_image_media_urls", url);
            if (result == null) {
                return new ArrayList<>();
            }
            List<String> urls = new ArrayList<>();
            for (PyObject item : result.asList()) {
                if (item == null) {
                    continue;
                }
                String value = item.toString().trim();
                if (!value.isEmpty() && value.startsWith("http")) {
                    urls.add(value);
                }
            }
            return urls;
        } catch (Throwable ignored) {
            return new ArrayList<>();
        }
    }

    /** Muestra el carrusel real y deja que el usuario elija que fotos bajar. */
    private void showImagePicker(List<String> urls) {
        hideKeyboard();
        imagePickerUrls.clear();
        imagePickerUrls.addAll(urls);
        imagePickerSelected.clear();
        imagePickerViews.clear();
        imagePickerChecks.clear();
        imagePickerTrack.removeAllViews();

        LayoutInflater inflater = LayoutInflater.from(this);
        for (String url : imagePickerUrls) {
            View item = inflater.inflate(R.layout.item_image_picker, imagePickerTrack, false);
            ImageView thumb = item.findViewById(R.id.imagePickerThumb);
            CheckBox check = item.findViewById(R.id.imagePickerCheck);
            item.setOnClickListener(v -> {
                int position = imagePickerViews.indexOf(thumb);
                if (position < 0 || position >= imagePickerSelected.size()) {
                    return;
                }
                boolean selected = !imagePickerSelected.get(position);
                imagePickerSelected.set(position, selected);
                check.setChecked(selected);
                updateImagePickerSelection();
            });

            imagePickerSelected.add(true);
            imagePickerViews.add(thumb);
            imagePickerChecks.add(check);
            imagePickerTrack.addView(item);
        }

        imagePickerOverlay.setVisibility(View.VISIBLE);
        updateImagePickerSelection();
        loadImagePickerThumbnails();
        tvEstado.setText(R.string.image_picker_title);
    }

    private void updateImagePickerSelection() {
        int selected = 0;
        for (boolean value : imagePickerSelected) {
            if (value) {
                selected++;
            }
        }
        imagePickerDownload.setEnabled(selected > 0);
        imagePickerDownload.setText(
                getString(R.string.image_picker_download) + " (" + selected + ")");
        if (imagePickerSelectAll != null) {
            boolean allSelected = !imagePickerSelected.isEmpty()
                    && selected == imagePickerSelected.size();
            imagePickerSelectAll.setText(allSelected
                    ? R.string.image_picker_select_none
                    : R.string.image_picker_select_all);
        }
        if (selected == 0) {
            tvEstado.setText(R.string.image_picker_title);
        } else {
            tvEstado.setText(getString(R.string.image_picker_queued, selected));
        }
    }

    private void toggleSelectAllImages() {
        boolean allSelected = true;
        for (boolean value : imagePickerSelected) {
            if (!value) {
                allSelected = false;
                break;
            }
        }
        boolean target = !allSelected;
        for (int i = 0; i < imagePickerSelected.size(); i++) {
            imagePickerSelected.set(i, target);
            if (i < imagePickerChecks.size()) {
                imagePickerChecks.get(i).setChecked(target);
            }
        }
        updateImagePickerSelection();
    }

    private void loadImagePickerThumbnails() {
        for (int index = 0; index < imagePickerViews.size(); index++) {
            final ImageView thumb = imagePickerViews.get(index);
            final String url = imagePickerUrls.get(index);
            new Thread(() -> {
                Bitmap bitmap = downloadThumbnail(url);
                thumb.post(() -> {
                    if (bitmap != null && imagePickerOverlay.getVisibility() == View.VISIBLE) {
                        thumb.setImageBitmap(bitmap);
                    }
                });
            }, "larptok-image-thumb").start();
        }
    }

    private Bitmap downloadThumbnail(String urlString) {
        HttpURLConnection connection = null;
        try {
            URL url = new URL(urlString);
            connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(12000);
            connection.setReadTimeout(12000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("User-Agent", MOBILE_USER_AGENT);

            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            try (InputStream input = connection.getInputStream()) {
                byte[] chunk = new byte[8192];
                int read;
                while ((read = input.read(chunk)) != -1) {
                    buffer.write(chunk, 0, read);
                }
            }
            byte[] data = buffer.toByteArray();
            if (data.length == 0) {
                return null;
            }

            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return null;
            }

            int sampleSize = 1;
            int shortestSide = Math.min(bounds.outWidth, bounds.outHeight);
            while (shortestSide / sampleSize > 320) {
                sampleSize *= 2;
            }

            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sampleSize;
            return BitmapFactory.decodeByteArray(data, 0, data.length, options);
        } catch (Exception ignored) {
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private void downloadSelectedImages() {
        List<String> selected = new ArrayList<>();
        for (int index = 0; index < imagePickerSelected.size()
                && index < imagePickerUrls.size(); index++) {
            if (imagePickerSelected.get(index)) {
                selected.add(imagePickerUrls.get(index));
            }
        }

        if (selected.isEmpty()) {
            updateImagePickerSelection();
            return;
        }

        for (String url : selected) {
            startDownload(url, null, null, null);
        }
        markHistoryPending();
        requestLegacyStoragePermission();
        tvEstado.setText(getString(R.string.image_picker_queued, selected.size()));
        hideImagePicker();
    }

    private void hideImagePicker() {
        for (ImageView thumb : imagePickerViews) {
            thumb.setImageDrawable(null);
            thumb.setImageBitmap(null);
        }
        imagePickerTrack.removeAllViews();
        imagePickerViews.clear();
        imagePickerChecks.clear();
        imagePickerSelected.clear();
        imagePickerUrls.clear();
        imagePickerOverlay.setVisibility(View.GONE);
    }

    private String getCookiesLocalPath() {
        File file = new File(getFilesDir(), COOKIES_FILE_NAME);
        if (cookiesUri != null && file.isFile() && file.length() > 0) {
            return file.getAbsolutePath();
        }
        return "";
    }

    /** Copia el archivo elegido al almacenamiento privado de la app. */
    private boolean copyCookiesToPrivateStorage(Uri uri) {
        try (InputStream input = getContentResolver().openInputStream(uri);
             FileOutputStream output = openFileOutput(COOKIES_FILE_NAME, MODE_PRIVATE)) {
            if (input == null) {
                return false;
            }
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
            output.flush();
            File file = new File(getFilesDir(), COOKIES_FILE_NAME);
            return file.isFile() && file.length() > 0;
        } catch (Exception e) {
            return false;
        }
    }

    private void refreshCookiesUi() {
        boolean hasCookies = !getCookiesLocalPath().isEmpty();
        tvCookiesHint.setText(hasCookies ? R.string.cookies_hint_active : R.string.cookies_hint);
        actionRemoveCookies.setVisibility(hasCookies ? View.VISIBLE : View.GONE);
    }

    private void removeCookies() {
        cookiesUri = null;
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .edit()
                .remove(PREF_COOKIES_URI)
                .apply();
        File file = new File(getFilesDir(), COOKIES_FILE_NAME);
        file.delete();
        refreshCookiesUi();
    }

    private void startDownload(String url, String contentDisposition, String mimeType, String userAgent) {
        if (url == null || !(url.startsWith("https://") || url.startsWith("http://"))) {
            tvEstado.setText("Estado: enlace no descargable");
            return;
        }

        if (!hasStoragePermission()) {
            pendingDownloadUrl = url;
            pendingDownloadContentDisposition = contentDisposition;
            pendingDownloadMimeType = mimeType;
            pendingDownloadUserAgent = userAgent;
            tvEstado.setText("Estado: permiso de almacenamiento necesario");
            requestLegacyStoragePermission();
            return;
        }

        long now = System.currentTimeMillis();
        if (url.equals(lastDownloadUrl) && now - lastDownloadAt < DUPLICATE_WINDOW_MS) {
            tvEstado.setText(R.string.status_download_duplicate);
            return;
        }

        String fileName = buildFileName(url, contentDisposition, mimeType);
        DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url));
        if (mimeType != null && !mimeType.isEmpty()) {
            request.setMimeType(mimeType);
        }
        String effectiveUserAgent = (userAgent != null && !userAgent.isEmpty())
                ? userAgent
                : MOBILE_USER_AGENT;
        request.addRequestHeader("User-Agent", effectiveUserAgent);
        String cookie = CookieManager.getInstance().getCookie(url);
        if (cookie != null) {
            request.addRequestHeader("Cookie", cookie);
        }
        String referer = webView.getUrl();
        if (referer == null || referer.isEmpty()) {
            String src = (currentSourceUrl != null ? currentSourceUrl : url).toLowerCase(Locale.ROOT);
            if (src.contains("tiktok")) {
                referer = "https://www.tiktok.com/";
            } else if (src.contains("instagram")) {
                referer = "https://www.instagram.com/";
            } else if (src.contains("facebook") || src.contains("fb.watch")) {
                referer = "https://www.facebook.com/";
            } else if (src.contains("x.com") || src.contains("twitter.com")) {
                referer = "https://x.com/";
            }
        }
        if (referer != null && !referer.isEmpty()) {
            request.addRequestHeader("Referer", referer);
        }
        request.setTitle(fileName);
        request.setDescription("larptok · descarga de contenido público");
        request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName);

        DownloadManager dm = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
        if (dm == null) {
            tvEstado.setText("Estado: no se pudo iniciar la descarga");
            return;
        }

        try {
            long downloadId = dm.enqueue(request);
            // Una sola descarga pasiva por procesamiento: evita que la
            // captura de red y el DOM bajen el mismo video dos veces.
            networkCaptureEnabled = false;
            awaitingEmbedCapture = false;
            lastDownloadUrl = url;
            lastDownloadAt = now;
            downloadsCount++;
            addHistoryEntry(
                    (currentSourceUrl != null && !currentSourceUrl.isEmpty())
                            ? currentSourceUrl : url,
                    fileName);
            updateBadges();
            markHistoryPending();
            setLoading(false);
            activeDownloadId = downloadId;
            activeDownloadFileName = fileName;
            setHomeCardState(CardState.DOWNLOADING, fileName, 0);
            startDownloadProgressPolling();
            tvEstado.setText(R.string.status_download_started);
            showStatusAction(R.string.action_view_downloads, () -> selectTab(TAB_DOWNLOADS));
            Toast.makeText(this, R.string.status_download_started, Toast.LENGTH_SHORT).show();
        } catch (SecurityException | IllegalArgumentException e) {
            setHomeCardState(CardState.ERROR, e.getMessage(), -1);
            tvEstado.setText("Estado: no se pudo iniciar la descarga (" + e.getMessage() + ")");
        }
    }

    private String buildFileName(String url, String contentDisposition, String mimeType) {
        String guessed = URLUtil.guessFileName(url, contentDisposition, mimeType);
        if (guessed == null || guessed.trim().isEmpty() || !guessed.contains(".")) {
            guessed = "media" + extensionFromUrl(url);
        }
        return "larptok_" + System.currentTimeMillis() + "_" + guessed;
    }

    private String extensionFromUrl(String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        if (lower.contains(".webp")) {
            return ".webp";
        }
        if (lower.contains(".png")) {
            return ".png";
        }
        if (lower.contains(".jpeg")) {
            return ".jpeg";
        }
        if (lower.contains(".jpg")) {
            return ".jpg";
        }
        return ".mp4";
    }

    private boolean hasStoragePermission() {
        if (Build.VERSION.SDK_INT > Build.VERSION_CODES.P) {
            return true;
        }
        return checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestLegacyStoragePermission() {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P && !hasStoragePermission()) {
            requestPermissions(
                    new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},
                    REQUEST_STORAGE);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_NOTIFICATIONS) {
            return;
        }
        if (requestCode != REQUEST_STORAGE) {
            return;
        }
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            if (pendingDownloadUrl != null) {
                String url = pendingDownloadUrl;
                String contentDisposition = pendingDownloadContentDisposition;
                String mimeType = pendingDownloadMimeType;
                String userAgent = pendingDownloadUserAgent;
                clearPendingDownload();
                startDownload(url, contentDisposition, mimeType, userAgent);
            }
        } else {
            clearPendingDownload();
            tvEstado.setText("Estado: permiso de almacenamiento denegado");
        }
    }

    private void clearPendingDownload() {
        pendingDownloadUrl = null;
        pendingDownloadContentDisposition = null;
        pendingDownloadMimeType = null;
        pendingDownloadUserAgent = null;
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(editUrl.getWindowToken(), 0);
        }
    }

    private void loadAvatar(Uri uri) {
        final String uriString = uri.toString();
        new Thread(() -> {
            Bitmap bitmap = decodeAvatar(uri);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || !uriString.equals(avatarUri)) {
                    return;
                }
                if (bitmap == null) {
                    imgAvatar.setImageDrawable(null);
                    imgAvatar.setVisibility(View.GONE);
                    icAvatarPlaceholder.setVisibility(View.VISIBLE);
                    actionRemovePhoto.setVisibility(View.VISIBLE);
                    tvProfileHint.setText(R.string.profile_photo_error);
                    return;
                }
                imgAvatar.setImageBitmap(bitmap);
                imgAvatar.setVisibility(View.VISIBLE);
                icAvatarPlaceholder.setVisibility(View.GONE);
                actionRemovePhoto.setVisibility(View.VISIBLE);
                tvProfileHint.setText(R.string.profile_photo_hint_saved);
            });
        }, "larptok-avatar").start();
    }

    private Bitmap decodeAvatar(Uri uri) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream input = getContentResolver().openInputStream(uri)) {
                if (input == null) {
                    return null;
                }
                BitmapFactory.decodeStream(input, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return null;
            }

            int sampleSize = 1;
            int shortestSide = Math.min(bounds.outWidth, bounds.outHeight);
            while (shortestSide / sampleSize > 512) {
                sampleSize *= 2;
            }

            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sampleSize;
            try (InputStream input = getContentResolver().openInputStream(uri)) {
                if (input == null) {
                    return null;
                }
                return BitmapFactory.decodeStream(input, null, options);
            }
        } catch (Exception e) {
            return null;
        }
    }

    private void removeAvatar() {
        if (avatarUri != null) {
            try {
                getContentResolver().releasePersistableUriPermission(
                        Uri.parse(avatarUri), Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignored) {
                // El permiso pudo haberse liberado antes; no afecta la limpieza local.
            }
        }
        avatarUri = null;
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .edit()
                .remove(PREF_AVATAR_URI)
                .apply();
        imgAvatar.setImageDrawable(null);
        imgAvatar.setVisibility(View.GONE);
        icAvatarPlaceholder.setVisibility(View.VISIBLE);
        actionRemovePhoto.setVisibility(View.GONE);
        tvProfileHint.setText(R.string.profile_photo_hint);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        checkUpdatesOnOpen(intent);
        handleShareIntent(intent);
    }

    private void updatePasteClearButton() {
        if (btnPasteOrClear == null) {
            return;
        }
        boolean hasText = editUrl.getText().length() > 0;
        btnPasteOrClear.setText(hasText ? R.string.action_clear : R.string.action_paste);
    }

    private void setLoading(boolean loading) {
        if (progressBar != null) {
            progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
        }
    }

    private void showStatusAction(int labelRes, Runnable action) {
        if (tvStatusAction == null) {
            return;
        }
        tvStatusAction.setText(labelRes);
        tvStatusAction.setOnClickListener(v -> action.run());
        tvStatusAction.setVisibility(View.VISIBLE);
    }

    private void clearStatusAction() {
        if (tvStatusAction != null) {
            tvStatusAction.setVisibility(View.GONE);
            tvStatusAction.setOnClickListener(null);
        }
    }

    private String extractFirstUrl(String text) {
        if (text == null) {
            return "";
        }
        java.util.regex.Matcher matcher = FIRST_URL_PATTERN.matcher(text);
        if (!matcher.find()) {
            return text.trim();
        }
        String candidate = matcher.group();
        while (candidate.endsWith(".") || candidate.endsWith(",")
                || candidate.endsWith(";") || candidate.endsWith(")")) {
            candidate = candidate.substring(0, candidate.length() - 1);
        }
        return candidate;
    }

    private String readClipboardText() {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (clipboard == null || !clipboard.hasPrimaryClip()) {
            return "";
        }
        ClipData clip = clipboard.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) {
            return "";
        }
        CharSequence text = clip.getItemAt(0).coerceToText(this);
        return text == null ? "" : text.toString().trim();
    }

    private void pasteFromClipboard() {
        String raw = readClipboardText();
        String url = extractFirstUrl(raw);
        if (url.isEmpty()) {
            tvEstado.setText(R.string.status_clipboard_empty);
            return;
        }
        editUrl.setText(url);
        editUrl.setSelection(url.length());
        chipClipboard.setVisibility(View.GONE);
        clearStatusAction();
    }

    private void checkClipboardSuggestion() {
        if (chipClipboard == null) {
            return;
        }
        String candidate = extractFirstUrl(readClipboardText());
        String current = editUrl.getText().toString().trim();
        if (isSupportedUrl(candidate) && !candidate.equals(current)) {
            detectedClipboardUrl = candidate;
            chipClipboard.setVisibility(View.VISIBLE);
        } else {
            detectedClipboardUrl = null;
            chipClipboard.setVisibility(View.GONE);
        }
    }

    private void handleShareIntent(Intent intent) {
        if (intent == null || !Intent.ACTION_SEND.equals(intent.getAction())) {
            return;
        }
        if (!"text/plain".equals(intent.getType())) {
            return;
        }
        String sharedText = intent.getStringExtra(Intent.EXTRA_TEXT);
        if (sharedText == null || sharedText.trim().isEmpty()) {
            return;
        }
        selectTab(TAB_HOME);
        String url = extractFirstUrl(sharedText);
        if (!isSupportedUrl(url)) {
            tvEstado.setText(R.string.status_shared_unsupported);
            return;
        }
        editUrl.setText(url);
        editUrl.setSelection(url.length());
        chipClipboard.setVisibility(View.GONE);
        intent.removeExtra(Intent.EXTRA_TEXT);
        btnProcesar.performClick();
    }

    private void checkUpdatesOnOpen(Intent intent) {
        if (intent != null && "ACTION_DOWNLOAD".equals(intent.getAction())) {
            String apkUrl = intent.getStringExtra("update_apk_url");
            if (apkUrl != null && !apkUrl.isEmpty()) {
                UpdateChecker.downloadUpdate(this, apkUrl);
                return;
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                    new String[]{android.Manifest.permission.POST_NOTIFICATIONS},
                    REQUEST_NOTIFICATIONS);
        }
        UpdateChecker.checkForUpdate(this, new UpdateChecker.Callback() {
            @Override
            public void onUpdateFound(String tag, String apkUrl, long apkSize) {
                runOnUiThread(() -> {
                    UpdateChecker.showUpdateNotification(
                            MainActivity.this, tag, apkUrl);
                    showUpdateDialog(tag, false);
                });
            }

            @Override
            public void onNoUpdate() {
                // La version instalada es la mas reciente: no molestar.
            }

            @Override
            public void onError(String message) {
                // Sin conexion o API caida: el usuario no pierde nada,
                // el chequeo se repite la proxima apertura.
            }
        });
    }

    private void checkUpdatesManually() {
        actionCheckUpdates.setEnabled(false);
        tvUpdateStatus.setText(R.string.update_checking);
        tvUpdateStatus.setVisibility(View.VISIBLE);
        UpdateChecker.checkForUpdate(this, new UpdateChecker.Callback() {
            @Override
            public void onUpdateFound(String tag, String apkUrl, long apkSize) {
                runOnUiThread(() -> {
                    actionCheckUpdates.setEnabled(true);
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    tvUpdateStatus.setVisibility(View.GONE);
                    showUpdateDialog(tag, true);
                });
            }

            @Override
            public void onNoUpdate() {
                runOnUiThread(() -> {
                    actionCheckUpdates.setEnabled(true);
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    tvUpdateStatus.setText(R.string.update_up_to_date);
                    tvUpdateStatus.setVisibility(View.VISIBLE);
                });
            }

            @Override
            public void onError(String message) {
                runOnUiThread(() -> {
                    actionCheckUpdates.setEnabled(true);
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    tvUpdateStatus.setText(R.string.update_check_error);
                    tvUpdateStatus.setVisibility(View.VISIBLE);
                });
            }
        });
    }

    private void showUpdateDialog(String versionTag, boolean force) {
        if ((!force && updateDialogShown) || isFinishing() || isDestroyed()) {
            return;
        }
        updateDialogShown = true;
        new AlertDialog.Builder(this)
                .setTitle(R.string.update_dialog_title)
                .setMessage(getString(R.string.update_dialog_message, versionTag))
                .setPositiveButton(R.string.update_dialog_github, (dialog, which) ->
                        UpdateChecker.openReleasesPage(
                                MainActivity.this, UpdateChecker.RELEASES_PAGE_URL))
                .setNegativeButton(R.string.update_dialog_later, null)
                .show();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("currentTab", currentTab);
        outState.putInt("downloadsCount", downloadsCount);
        outState.putBoolean("historyPending", historyPending);
        outState.putString("lastDownloadUrl", lastDownloadUrl);
        outState.putLong("lastDownloadAt", lastDownloadAt);
        webView.saveState(outState);
    }

    @Override
    protected void onRestoreInstanceState(Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);
        currentTab = savedInstanceState.getInt("currentTab", TAB_HOME);
        downloadsCount = savedInstanceState.getInt("downloadsCount", 0);
        historyPending = savedInstanceState.getBoolean("historyPending", false);
        lastDownloadUrl = savedInstanceState.getString("lastDownloadUrl");
        lastDownloadAt = savedInstanceState.getLong("lastDownloadAt", 0L);
        webView.restoreState(savedInstanceState);
        selectTab(currentTab);
        updateBadges();
    }

    @Override
    protected void onPause() {
        super.onPause();
        webView.onPause();
        webView.pauseTimers();
    }

    @Override
    protected void onResume() {
        super.onResume();
        webView.onResume();
        webView.resumeTimers();
        if (currentTab == TAB_HOME) {
            checkClipboardSuggestion();
        }
    }

    private void registerDownloadReceiver() {
        if (downloadReceiverRegistered) {
            return;
        }
        IntentFilter filter = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        registerReceiver(downloadReceiver, filter);
        downloadReceiverRegistered = true;
    }

    private void startDownloadProgressPolling() {
        downloadHandler.removeCallbacks(downloadProgressPoll);
        downloadHandler.postDelayed(downloadProgressPoll, 350L);
    }

    private void stopDownloadProgressPolling() {
        downloadHandler.removeCallbacks(downloadProgressPoll);
    }

    private void checkActiveDownloadStatus() {
        if (activeDownloadId == -1L) {
            return;
        }
        DownloadManager dm = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
        if (dm == null) {
            return;
        }
        DownloadManager.Query query = new DownloadManager.Query().setFilterById(activeDownloadId);
        try (Cursor cursor = dm.query(query)) {
            if (cursor == null || !cursor.moveToFirst()) {
                return;
            }
            int status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
            if (status == DownloadManager.STATUS_SUCCESSFUL) {
                String savedFile = activeDownloadFileName;
                activeDownloadId = -1L;
                stopDownloadProgressPolling();
                setHomeCardState(CardState.DONE, savedFile, 100);
                tvEstado.setText(R.string.home_card_done_title);
                showStatusAction(R.string.home_card_action_history, () -> selectTab(TAB_HISTORY));
            } else if (status == DownloadManager.STATUS_FAILED) {
                activeDownloadId = -1L;
                stopDownloadProgressPolling();
                setHomeCardState(CardState.ERROR, null, -1);
                tvEstado.setText(R.string.home_card_error_title);
            } else if (status == DownloadManager.STATUS_RUNNING
                    || status == DownloadManager.STATUS_PENDING) {
                long downloaded = cursor.getLong(
                        cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
                long total = cursor.getLong(
                        cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                int percent = total > 0 ? (int) Math.min(100L, (downloaded * 100L) / total) : -1;
                setHomeCardState(CardState.DOWNLOADING, activeDownloadFileName, percent);
            }
        } catch (Exception ignored) {
            // No interrumpir la UI si el sistema aún no publica columnas.
        }
    }

    private void setHomeCardState(CardState state, String detail, int percent) {
        if (homeEmptyState == null || homeCardTitle == null || homeCardSubtitle == null) {
            return;
        }
        homeEmptyState.setVisibility(View.VISIBLE);
        switch (state) {
            case IDLE:
                homeCardBadge.setBackgroundResource(R.drawable.bg_button);
                homeCardIcon.setImageResource(R.drawable.ic_tab_downloads);
                homeCardIcon.setVisibility(View.VISIBLE);
                homeCardSpinner.setVisibility(View.GONE);
                homeCardTitle.setText(R.string.home_empty_title);
                homeCardSubtitle.setText(R.string.home_empty_subtitle);
                homeCardProgressBar.setVisibility(View.GONE);
                homeCardActions.setVisibility(View.GONE);
                homeCardPlatforms.setVisibility(View.VISIBLE);
                break;
            case SEARCHING:
                homeCardBadge.setBackgroundResource(R.drawable.bg_button);
                homeCardIcon.setVisibility(View.GONE);
                homeCardSpinner.setVisibility(View.VISIBLE);
                homeCardTitle.setText(R.string.home_card_searching_title);
                homeCardSubtitle.setText(getString(
                        R.string.home_card_searching_subtitle,
                        detail != null && !detail.isEmpty()
                                ? detail : getString(R.string.history_platform_web)));
                homeCardProgressBar.setVisibility(View.GONE);
                homeCardActions.setVisibility(View.GONE);
                homeCardPlatforms.setVisibility(View.GONE);
                break;
            case DOWNLOADING:
                homeCardBadge.setBackgroundResource(R.drawable.bg_button);
                homeCardIcon.setVisibility(View.GONE);
                homeCardSpinner.setVisibility(View.VISIBLE);
                if (percent > 0) {
                    homeCardTitle.setText(getString(R.string.home_card_downloading_percent, percent));
                    homeCardProgressBar.setIndeterminate(false);
                    homeCardProgressBar.setProgress(percent);
                } else {
                    homeCardTitle.setText(R.string.home_card_downloading_title);
                    homeCardProgressBar.setIndeterminate(true);
                }
                homeCardSubtitle.setText(R.string.home_card_downloading_subtitle);
                homeCardProgressBar.setVisibility(View.VISIBLE);
                homeCardActions.setVisibility(View.GONE);
                homeCardPlatforms.setVisibility(View.GONE);
                break;
            case DONE:
                homeCardBadge.setBackgroundResource(R.drawable.bg_status_done);
                homeCardIcon.setImageResource(R.drawable.ic_check);
                homeCardIcon.setVisibility(View.VISIBLE);
                homeCardSpinner.setVisibility(View.GONE);
                homeCardTitle.setText(R.string.home_card_done_title);
                homeCardSubtitle.setText(detail != null && !detail.isEmpty()
                        ? getString(R.string.home_card_done_subtitle, detail)
                        : getString(R.string.home_card_done_generic));
                homeCardProgressBar.setVisibility(View.GONE);
                homeCardActions.setVisibility(View.VISIBLE);
                homeCardPlatforms.setVisibility(View.GONE);
                homeCardBadge.setScaleX(0.6f);
                homeCardBadge.setScaleY(0.6f);
                homeCardBadge.animate().scaleX(1f).scaleY(1f).setDuration(260L).start();
                break;
            case ERROR:
                homeCardBadge.setBackgroundResource(R.drawable.bg_status_error);
                homeCardIcon.setImageResource(R.drawable.ic_tab_downloads);
                homeCardIcon.setVisibility(View.VISIBLE);
                homeCardSpinner.setVisibility(View.GONE);
                homeCardTitle.setText(R.string.home_card_error_title);
                homeCardSubtitle.setText(detail != null && !detail.isEmpty()
                        ? detail
                        : getString(R.string.home_card_error_subtitle));
                homeCardProgressBar.setVisibility(View.GONE);
                homeCardActions.setVisibility(View.VISIBLE);
                homeCardPlatforms.setVisibility(View.GONE);
                break;
        }
    }

    @Override
    protected void onDestroy() {
        stopDownloadProgressPolling();
        if (downloadReceiverRegistered) {
            try {
                unregisterReceiver(downloadReceiver);
            } catch (IllegalArgumentException ignored) {
                // El receiver ya no estaba registrado.
            }
            downloadReceiverRegistered = false;
        }
        webView.destroy();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (imagePickerOverlay != null && imagePickerOverlay.getVisibility() == View.VISIBLE) {
            hideImagePicker();
            return;
        }
        if (currentTab != TAB_HOME) {
            selectTab(TAB_HOME);
            return;
        }
        if (webView.canGoBack()) {
            webView.goBack();
            return;
        }
        super.onBackPressed();
    }
}
