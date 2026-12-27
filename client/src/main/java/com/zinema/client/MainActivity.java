package com.zinema.client;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.res.ColorStateList;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Build;
import android.provider.Settings;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.text.Editable;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.TextWatcher;
import android.text.style.ImageSpan;
import android.text.method.PasswordTransformationMethod;
import android.util.LruCache;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.graphics.Rect;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.widget.Button;
import android.widget.ArrayAdapter;
import android.widget.AdapterView;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.PopupMenu;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.KeyStore;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    static class CachedSectionView {
        final ScrollView scroller;
        final LinearLayout content;
        final String profileId;
        final String language;
        final boolean lightInterface;
        final Map<Character, View> alphabetAnchors;
        final String listingTitle;
        final String listingSubtitle;
        final List<JSONObject> listingNodes;
        final boolean alphabetVisible;

        CachedSectionView(ScrollView scroller, LinearLayout content, String profileId,
                          String language, boolean lightInterface,
                          Map<Character, View> alphabetAnchors, String listingTitle,
                          String listingSubtitle, List<JSONObject> listingNodes,
                          boolean alphabetVisible) {
            this.scroller = scroller;
            this.content = content;
            this.profileId = profileId;
            this.language = language;
            this.lightInterface = lightInterface;
            this.alphabetAnchors = new HashMap<>(alphabetAnchors);
            this.listingTitle = listingTitle;
            this.listingSubtitle = listingSubtitle;
            this.listingNodes = listingNodes == null ? new ArrayList<>() : new ArrayList<>(listingNodes);
            this.alphabetVisible = alphabetVisible;
        }
    }

    static class RecommendationRowState {
        String nodeId;
        String scope;
        String kind;
        LinearLayout section;
        LinearLayout cards;
        HorizontalScrollView horizontal;
        TextView status;
        ProgressBar progress;
        int nextPage = 1;
        boolean hasMore = true;
        boolean loading;
        final Set<String> seen = new HashSet<>();
    }

    final class DownloadProgressOverlay extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private double percent;

        DownloadProgressOverlay(double value) {
            super(MainActivity.this);
            setClickable(false);
            setFocusable(false);
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            setProgress(value);
        }

        void setProgress(double value) {
            percent = Math.max(0.0, Math.min(100.0, value));
            setContentDescription(t("Descarga en curso") + ": "
                    + Math.round(percent) + "%");
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float width = getWidth();
            float height = getHeight();
            float revealedWidth = (float) (width * percent / 100.0);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xB8000000);
            canvas.drawRect(revealedWidth, 0, width, height, paint);
            paint.setColor(Color.WHITE);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(d(34));
            paint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            String text = Math.round(percent) + "%";
            paint.setShadowLayer(d(4), 0, 0, Color.BLACK);
            Paint.FontMetrics metrics = paint.getFontMetrics();
            canvas.drawText(text, width / 2.0f,
                    height / 2.0f - (metrics.ascent + metrics.descent) / 2.0f, paint);
            paint.clearShadowLayer();
        }
    }

    static final Pattern EPISODE_MARKER_PATTERN = Pattern.compile(
            "(?i)s(\\d{1,2})\\s*e(\\d{1,3})|(?:^|[^0-9])(\\d{1,2})x(\\d{1,3})(?:$|[^0-9])");
    static final int BG = Color.rgb(9, 10, 13);
    static final int PANEL = Color.rgb(24, 26, 32);
    static final int MUTED = Color.rgb(168, 172, 182);
    static final int RED = Color.rgb(229, 9, 20);
    static final String PREFS = "zinema_client";
    static final String DEFAULT_SERVER = ServerConfig.DEFAULT_SERVER;
    static final String CLIENT_TOKEN_ALIAS = "zinema_client_device_token";
    static final long CATALOG_CACHE_TTL_MS = 30000L;
    static final long BACK_NAVIGATION_DEBOUNCE_MS = 850L;
    static final long IMAGE_DISK_CACHE_MAX_BYTES = 160L * 1024L * 1024L;
    final ExecutorService io = Executors.newFixedThreadPool(4);
    final ExecutorService startupStatusIo = Executors.newFixedThreadPool(2);
    // Imágenes en su propio pool (LIFO: lo último que se pide es lo que está en pantalla) para que
    // decenas de carátulas no bloqueen las llamadas a la API ni el botón Atrás.
    final ExecutorService imageIo = newImageExecutor();
    boolean lazyScanPending;
    boolean deferredScanPending;
    boolean deferredScanListenerInstalled;
    final Handler adminSyncHandler = new Handler(Looper.getMainLooper());
    final Handler nasDownloadHandler = new Handler(Looper.getMainLooper());
    final Handler contentRequestSearchHandler = new Handler(Looper.getMainLooper());
    final Handler incomingDownloadStatusHandler = new Handler(Looper.getMainLooper());
    Runnable contentRequestSearchTask;
    Runnable adminSyncPollTask;
    Runnable incomingCatalogSyncPollTask;
    Runnable nasDownloadPollTask;
    Runnable serverUpdatePollTask;
    Runnable incomingDownloadStatusTask;
    boolean catalogDownloadStatusLoaded;
    boolean incomingDownloadStatusRequestRunning;
    boolean playbackCapacityLoaded;
    boolean startupDownloadStatusRequestStarted;
    boolean playbackCapacityRequestStarted;
    boolean playbackControlStateKnown;
    boolean playbackControlsWereEnabled = true;
    JSONObject playbackCapacity = new JSONObject();
    String incomingStatusRefreshedDownloadId = "";
    JSONObject catalogDownloadStatus = new JSONObject();
    LinearLayout adminContentRequestsSlot;
    LinearLayout adminManualTelegramDownloadsSlot;
    String manualTelegramRefreshedDownloadId = "";
    String manualSyncMonitoredDownloadId = "";
    String contentRequestsRefreshedDownloadId = "";
    String incomingCatalogSyncJobId = "";
    String incomingCatalogSyncPreviousJobId = "";
    boolean incomingCatalogSyncAwaitingJob;
    String incomingRefreshDownloadId = "";
    final LruCache<String, Bitmap> imageCache = new LruCache<String, Bitmap>(bitmapCacheBytes()) {
        @Override protected int sizeOf(String key, Bitmap value) {
            return Math.max(1, value.getAllocationByteCount());
        }
    };
    final Map<String, List<ImageView>> pendingImageTargets = new HashMap<>();
    final Map<ImageView, String[]> deferredImageRequests = new WeakHashMap<>();
    final Set<ImageView> lazyImageScrollWatchers = Collections.newSetFromMap(new WeakHashMap<>());
    final Map<String, List<JSONObject>> catalogCache = new HashMap<>();
    final Map<String, Long> catalogCacheUpdatedAt = new HashMap<>();
    final Map<String, JSONObject> catalogNodeCache = Collections.synchronizedMap(new HashMap<>());
    final Map<String, List<JSONObject>> searchResultCache = Collections.synchronizedMap(new HashMap<>());
    final Map<String, RecommendationRowState> recommendationRows = new HashMap<>();
    SharedPreferences prefs;
    FrameLayout frame;
    FrameLayout homeLoadingOverlay;
    LinearLayout page;
    LinearLayout content;
    ScrollView contentScroller;
    final Map<String, CachedSectionView> sectionViewCache = new HashMap<>();
    boolean restoreCachedSectionRequested;
    boolean homeViewRestoredInShell;
    LinearLayout playbackCapacityBanner;
    TextView backButton;
    View brandButton;
    TextView searchButton;
    View profileButton;
    HorizontalScrollView navScroll;
    String server;
    String serverName;
    String currentLibrary = "movies";
    String selectedSection = "home";
    String lastSearchQuery;
    String detailNodeId = "";
    int detailOpenGeneration;
    String detailReturnFocusTag = "";
    String pendingFocusRestoreTag = "";
    JSONObject currentDetailNode;
    String catalogVersion = "";
    int detailReturnScrollY;
    JSONObject externalRecommendationReturnNode;
    int externalRecommendationReturnScrollY;
    String loadingExternalRecommendationId = "";
    String externalRecommendationReturnFocusTag = "";
    final List<String> breadcrumbFocusTags = new ArrayList<>();
    int pendingListingRestoreY = -1;
    long lastCatalogVersionCheckMs;
    long lastProfileSyncMs;
    boolean catalogVersionCheckRunning;
    boolean profileSyncRunning;
    boolean profileStateSyncRunning;
    boolean profileStateSyncPending;
    boolean hasResumedOnce;
    boolean activityResumed;
    boolean playerLaunched;
    long lastPlayerLaunchMs;
    long ignoreBackUntilMs;
    boolean seriesSuggestionBackfillRunning;
    boolean libraryMode;
    boolean showingDetail;
    boolean showingAdmin;
    boolean showingDownloadManagement;
    boolean showingProfiles;
    boolean profileEditorVisible;
    boolean introShowing;
    WebView introWebView;
    boolean startupPrefetchStarted;
    boolean startupPrefetchPending = true;
    boolean startupPrefetchReady;
    boolean startupHomeAwaiting;
    boolean startupIntroFinished;
    List<JSONObject> startupMovies = new ArrayList<>();
    List<JSONObject> startupSeries = new ArrayList<>();
    List<JSONObject> startupHomeCatalog = new ArrayList<>();
    List<JSONObject> homeCatalog = new ArrayList<>();
    List<JSONObject> mostViewedCatalog = new ArrayList<>();
    JSONArray startupRemoteProfiles;
    String startupPrefetchError;
    volatile JSONArray incomingFilesCache;
    String adminReturnDetailId = "";
    String editingProfileId = "";
    String selectedProfileAvatar = "";
    boolean metadataEditorMode;
    boolean showingSeasons;
    String seasonsSeriesId = "";
    String seasonsReturnScreen = "";
    String seasonsReturnDetailId = "";
    int seasonsReturnScrollY;
    String seasonsReturnFocusTag = "";
    String seasonDetailParentId = "";
    String metadataEditorReturnScreen = "";
    String metadataEditorReturnDetailId = "";
    int metadataEditorReturnScrollY;
    boolean metadataEditorReturnPrepared;
    boolean metadataEditorPreviousBackVisible;
    boolean updateCheckInProgress;
    boolean installAfterPermission;
    int lastPromptedUpdateCode;
    List<JSONObject> movies = new ArrayList<>();
    List<JSONObject> series = new ArrayList<>();
    boolean catalogSnapshotLoaded;
    int homeGenreBuildToken;
    long lastUserInteractionMs;
    final Map<String, String> posterByStream = new HashMap<>();
    final Map<String, Set<String>> selectedGenresByLibrary = new HashMap<>();
    final Set<String> kidAllowedSeasonIds = new HashSet<>();
    final Map<ImageView, String> requestedImages = new WeakHashMap<>();
    final Map<View, Float> tvFocusOriginalAlphas = new WeakHashMap<>();
    final List<JSONObject> breadcrumbs = new ArrayList<>();
    final List<Integer> breadcrumbScrollPositions = new ArrayList<>();
    final Map<Character, View> alphabetAnchors = new HashMap<>();
    View alphabetRail;
    View alphabetToggleButton;
    boolean alphabetVisible;
    List<JSONObject> currentListingNodes;
    String currentListingTitle = "";
    String currentListingSubtitle = "";
    boolean advancingCompletedEpisode;

    static int bitmapCacheBytes() {
        return (int) Math.min(48L * 1024L * 1024L,
                Math.max(12L * 1024L * 1024L, Runtime.getRuntime().maxMemory() / 8L));
    }

    static ExecutorService newImageExecutor() {
        java.util.concurrent.LinkedBlockingDeque<Runnable> lifo =
                new java.util.concurrent.LinkedBlockingDeque<Runnable>() {
                    @Override public boolean offer(Runnable task) { return offerFirst(task); }
                    @Override public boolean add(Runnable task) { addFirst(task); return true; }
                };
        java.util.concurrent.ThreadPoolExecutor pool = new java.util.concurrent.ThreadPoolExecutor(
                3, 3, 30L, java.util.concurrent.TimeUnit.SECONDS, lifo, runnable -> {
                    Thread thread = new Thread(() -> {
                        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                        runnable.run();
                    }, "zinema-image");
                    thread.setDaemon(true);
                    return thread;
                });
        pool.allowCoreThreadTimeOut(true);
        return pool;
    }

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_RUNNING_LOW) {
            if (level >= TRIM_MEMORY_BACKGROUND) imageCache.evictAll();
            else imageCache.trimToSize(imageCache.maxSize() / 2);
        }
    }

    @Override public void onLowMemory() {
        super.onLowMemory();
        imageCache.evictAll();
    }

    /** Decodifica reduciendo la resolución a lo que realmente se pinta (la TV tiene poca RAM). */
    static Bitmap decodeSampled(byte[] bytes, File file, boolean backdrop) {
        int maxEdge = backdrop ? 1280 : 640;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        if (bytes != null) BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
        else BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
        int longest = Math.max(bounds.outWidth, bounds.outHeight);
        int sample = 1;
        while (longest / (sample * 2) >= maxEdge) sample *= 2;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        if (!backdrop) options.inPreferredConfig = Bitmap.Config.RGB_565;
        try {
            return bytes != null ? BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options)
                    : BitmapFactory.decodeFile(file.getAbsolutePath(), options);
        } catch (OutOfMemoryError error) {
            return null;
        }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        hideSystemBars();
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        prefs.edit().remove("profile_sync_token").apply();
        server = trimBase(DEFAULT_SERVER);
        serverName = "Zinema";
        checkForClientUpdate(true);
        if (!clientApiToken().isEmpty()) {
            verifySavedAccountBeforeStartup();
        } else {
            showLoginScreen();
        }
    }

    void verifySavedAccountBeforeStartup() {
        io.execute(() -> {
            try {
                JSONObject account = getJson("/api/v1/auth/me");
                boolean isAdmin = jsonBoolean(account, "is_admin", false);
                prefs.edit().putBoolean("account_is_admin", isAdmin).apply();
                if (!isAdmin && (!account.has("approved") || !jsonBoolean(account, "approved", false))) {
                    runOnUiThread(() -> invalidateSavedAccount("Esta cuenta todavía necesita aprobación de un administrador."));
                    return;
                }
                runOnUiThread(() -> {
                    if (isFinishing()) return;
                    startStartupPrefetch();
                    showIntro();
                });
            } catch (Exception e) {
                String message = e.getMessage() == null ? "" : e.getMessage();
                if (message.contains("HTTP 401") || message.contains("HTTP 403")) {
                    runOnUiThread(() -> invalidateSavedAccount("La sesión no está aprobada o ya no es válida. Inicia sesión con una cuenta aprobada."));
                } else {
                    runOnUiThread(() -> invalidateSavedAccount(
                            "No se pudo verificar la cuenta. Inicia sesión cuando haya conexión."));
                }
            }
        });
    }

    void invalidateSavedAccount(String message) {
        prefs.edit().remove("client_api_token_enc").remove("client_api_token")
                .remove("client_device_id").remove("account_email").remove("account_is_admin").apply();
        try {
            KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
            keyStore.load(null);
            if (keyStore.containsAlias(CLIENT_TOKEN_ALIAS)) keyStore.deleteEntry(CLIENT_TOKEN_ALIAS);
        } catch (Exception ignored) { }
        clearLocalProfilesForAccountSwitch();
        clearCatalogCache();
        movies.clear();
        series.clear();
        homeCatalog.clear();
        mostViewedCatalog.clear();
        catalogSnapshotLoaded = false;
        startupPrefetchStarted = false;
        startupPrefetchPending = false;
        startupPrefetchReady = false;
        showLoginScreen();
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    void hideSystemBars() {
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
        int flags = View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        getWindow().getDecorView().setSystemUiVisibility(flags);
    }

    @Override public boolean onKeyDown(int keyCode, android.view.KeyEvent event) {
        if (introShowing && (keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER
                || keyCode == android.view.KeyEvent.KEYCODE_ENTER
                || keyCode == android.view.KeyEvent.KEYCODE_SPACE
                || keyCode == android.view.KeyEvent.KEYCODE_BUTTON_A)) {
            finishIntro();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override public void onUserInteraction() {
        super.onUserInteraction();
        lastUserInteractionMs = System.currentTimeMillis();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemBars();
    }

    void showIntro() {
        introShowing = true;
        fetchStartupDownloadStatus();
        // En TV el WebView de la intro cuesta memoria y segundos de arranque: se omite por defecto.
        if (!prefs.getBoolean("intro_enabled", !isTelevision())) {
            finishIntro();
            return;
        }
        introWebView = new WebView(this);
        introWebView.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == android.view.KeyEvent.ACTION_DOWN
                    && (keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER
                    || keyCode == android.view.KeyEvent.KEYCODE_ENTER
                    || keyCode == android.view.KeyEvent.KEYCODE_BUTTON_A)) {
                finishIntro();
                return true;
            }
            return false;
        });
        introWebView.setOnTouchListener((v, event) -> {
            if (event.getAction() == android.view.MotionEvent.ACTION_UP) finishIntro();
            return false;
        });
        introWebView.setBackgroundColor(BG);
        introWebView.setVerticalScrollBarEnabled(false);
        introWebView.setHorizontalScrollBarEnabled(false);
        introWebView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        WebSettings webSettings = introWebView.getSettings();
        webSettings.setJavaScriptEnabled(true);
        webSettings.setAllowFileAccess(true);
        webSettings.setMediaPlaybackRequiresUserGesture(false);
        introWebView.addJavascriptInterface(new IntroBridge(), "ZinemaIntro");
        setContentView(introWebView);
        boolean introSoundEnabled = prefs.getBoolean("intro_sound_enabled", true);
        introWebView.loadUrl("file:///android_asset/zinema_intro.html?embed=1&sound="
                + (introSoundEnabled ? "1" : "0"));
    }

    public final class IntroBridge {
        @JavascriptInterface public void onIntroEnded() {
            runOnUiThread(MainActivity.this::finishIntro);
        }
    }

    void finishIntro() {
        if (!introShowing || isFinishing()) return;
        // La intro y la precarga del catálogo avanzan a la vez. Si la animación
        // termina antes que la red, mantenla visible hasta tener los datos de Inicio.
        if (!clientApiToken().isEmpty() && introWebView != null && startupPrefetchPending) {
            startupIntroFinished = true;
            startupHomeAwaiting = true;
            consumeStartupPrefetch();
            return;
        }
        closeIntroView();
        if (clientApiToken().isEmpty()) showLoginScreen();
        else loadHome();
    }

    void closeIntroView() {
        if (!introShowing) return;
        introShowing = false;
        if (introWebView != null) {
            introWebView.stopLoading();
            introWebView.removeJavascriptInterface("ZinemaIntro");
            introWebView.removeAllViews();
            introWebView.destroy();
            introWebView = null;
        }
    }

    void startStartupPrefetch() {
        if (clientApiToken().isEmpty()) return;
        synchronized (this) {
            if (startupPrefetchStarted) return;
            startupPrefetchStarted = true;
        }
        io.execute(() -> {
            List<JSONObject> movieList = null;
            List<JSONObject> seriesList = null;
            List<JSONObject> homeList = null;
            JSONArray remoteProfiles = null;
            String error = null;
            try {
                java.util.concurrent.Future<JSONArray> movieFuture = io.submit(
                        () -> getArray("/api/v1/catalog?library=movies"));
                java.util.concurrent.Future<JSONArray> seriesFuture = io.submit(
                        () -> getArray("/api/v1/catalog?library=series"));
                java.util.concurrent.Future<JSONArray> homeFuture = io.submit(
                        () -> getArray("/api/v1/catalog/home"));
                java.util.concurrent.Future<JSONArray> profilesFuture = readProfiles().isEmpty()
                        ? io.submit(() -> getAuthorizedProfileArray("/api/v1/profiles")) : null;
                JSONArray movieRows = movieFuture.get();
                JSONArray seriesRows = seriesFuture.get();
                try { if (profilesFuture != null) remoteProfiles = profilesFuture.get(); }
                catch (Exception ignored) { }
                movieList = toList(movieRows);
                seriesList = toList(seriesRows);
                try { homeList = toList(homeFuture.get()); }
                catch (Exception ignored) { homeList = rootPlayableItems(movieList, seriesList); }
                sortNewestFirst(movieList);
                sortNewestFirst(seriesList);
            } catch (Exception e) {
                error = e.getMessage();
            }
            synchronized (MainActivity.this) {
                startupMovies = movieList;
                startupSeries = seriesList;
                startupHomeCatalog = homeList;
                startupRemoteProfiles = remoteProfiles;
                startupPrefetchError = error;
                startupPrefetchReady = true;
            }
            runOnUiThread(this::consumeStartupPrefetch);
        });
    }

    void consumeStartupPrefetch() {
        List<JSONObject> movieList;
        List<JSONObject> seriesList;
        List<JSONObject> homeCatalogList;
        JSONArray remoteProfiles;
        String error;
        synchronized (this) {
            boolean revalidating = startupDiskHomeShown;
            if (!startupPrefetchPending || !startupPrefetchReady || (!startupHomeAwaiting && !revalidating)) return;
            startupPrefetchPending = false;
            startupHomeAwaiting = false;
            startupDiskHomeShown = false;
            if (revalidating) {
                if (startupPrefetchError == null && startupMovies != null && startupSeries != null) {
                    final List<JSONObject> newMovies = startupMovies, newSeries = startupSeries;
                    final List<JSONObject> newHome = startupHomeCatalog;
                    movies = newMovies;
                    series = newSeries;
                    homeCatalog = newHome == null ? rootPlayableItems(movies, series) : newHome;
                    mostViewedCatalog = mostViewedNodes(homeCatalog);
                    catalogSnapshotLoaded = true;
                    putCatalogList("movies", null, movies);
                    putCatalogList("series", null, series);
                    writeCatalogDisk("home", homeCatalog);
                    catalogVersion = "";
                    lastCatalogVersionCheckMs = System.currentTimeMillis();
                    if (!showingAdmin && !showingDetail && !showingProfiles
                            && !libraryMode && "home".equals(selectedSection)) {
                        int scrollY = contentScroller == null ? 0 : contentScroller.getScrollY();
                        renderHome();
                        if (contentScroller != null)
                            contentScroller.post(() -> contentScroller.scrollTo(0, scrollY));
                    }
                }
                return;
            }
            movieList = startupMovies;
            seriesList = startupSeries;
            homeCatalogList = startupHomeCatalog;
            remoteProfiles = startupRemoteProfiles;
            error = startupPrefetchError;
        }
        if (startupIntroFinished) {
            startupIntroFinished = false;
            closeIntroView();
            // La intro reemplaza el contenido de la Activity. Restaura la
            // estructura normal antes de que este método renderice Inicio.
            buildShell("Inicio");
        }
        boolean hasRemoteProfiles = false;
        if (remoteProfiles != null) {
            for (int i = 0; i < remoteProfiles.length(); i++) {
                JSONObject profile = remoteProfiles.optJSONObject(i);
                if (profile != null && !profile.optBoolean("deleted", false)) hasRemoteProfiles = true;
            }
        }
        boolean needsProfileChoice = hasRemoteProfiles && activeProfileId().isEmpty();
        if (error != null) {
            if (!readProfiles().isEmpty()) {
                if (showingProfiles) {
                    if (!profileEditorVisible) renderProfileManager();
                    Toast.makeText(this, error, Toast.LENGTH_LONG).show();
                } else renderError(error);
                return;
            }
            movieList = new ArrayList<>();
            seriesList = new ArrayList<>();
        }
        movies = movieList == null ? new ArrayList<>() : movieList;
        series = seriesList == null ? new ArrayList<>() : seriesList;
        homeCatalog = homeCatalogList == null ? rootPlayableItems(movies, series) : homeCatalogList;
        mostViewedCatalog = mostViewedNodes(homeCatalog);
        catalogSnapshotLoaded = error == null;
        if (remoteProfiles != null) mergeRemoteProfiles(remoteProfiles);
        putCatalogList("movies", null, movies);
        putCatalogList("series", null, series);
        writeCatalogDisk("home", homeCatalog);
        pruneCatalogDisk();
        catalogVersion = "";
        lastCatalogVersionCheckMs = System.currentTimeMillis();
        if (readProfiles().isEmpty()) {
            if (!profileEditorVisible) openProfileManager();
            return;
        }
        if (needsProfileChoice) {
            showingProfiles = true;
            buildShell("Perfiles");
            renderProfileManager();
            return;
        }
        renderHome();
    }

    void leaveStartupHomeWait() {
        startupHomeAwaiting = false;
    }

    int d(float value) { return (int) (value * getResources().getDisplayMetrics().density + 0.5f); }

    boolean isTelevision() {
        return getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK);
    }

    boolean isLightInterface() {
        return prefs.getBoolean("light_interface", isTelevision());
    }

    String trimBase(String value) {
        String result = value == null ? "" : value.trim();
        while (result.endsWith("/")) result = result.substring(0, result.length() - 1);
        return result;
    }

    String rootSectionCacheKey() {
        if (showingDetail || showingAdmin || showingProfiles || metadataEditorMode) return "";
        if (!libraryMode && breadcrumbs.isEmpty() && lastSearchQuery == null
                && "home".equals(selectedSection)) return "home";
        if (libraryMode && breadcrumbs.isEmpty()
                && ("movies".equals(selectedSection) || "series".equals(selectedSection)))
            return selectedSection;
        return "";
    }

    void rememberCurrentSectionView() {
        String key = rootSectionCacheKey();
        if (key.isEmpty() || contentScroller == null || content == null) return;
        sectionViewCache.put(key, new CachedSectionView(contentScroller, content,
                activeProfileId(), prefs.getString("language", "es"), isLightInterface(), alphabetAnchors,
                key.equals("home") ? "" : currentListingTitle,
                key.equals("home") ? "" : currentListingSubtitle,
                key.equals("home") ? null : currentListingNodes,
                key.equals("home") || alphabetVisible));
    }

    void invalidateSectionViewCache() {
        sectionViewCache.clear();
        homeGenreBuildToken++;
        gridBuildTokensByContent.clear();
    }

    void buildShell(String title) {
        hideHomeLoadingOverlay();
        homeViewRestoredInShell = false;
        String cacheKey = rootSectionCacheKey();
        CachedSectionView cachedSection = restoreCachedSectionRequested && !cacheKey.isEmpty()
                ? sectionViewCache.get(cacheKey) : null;
        boolean restoreSectionView = cachedSection != null
                && activeProfileId().equals(cachedSection.profileId)
                && prefs.getString("language", "es").equals(cachedSection.language)
                && isLightInterface() == cachedSection.lightInterface;
        if (cachedSection != null && !restoreSectionView) sectionViewCache.remove(cacheKey);
        restoreCachedSectionRequested = false;
        homeViewRestoredInShell = restoreSectionView;
        frame = new FrameLayout(this);
        boolean kidTheme = isActiveKidProfile() && !showingAdmin;
        boolean lightInterface = isLightInterface();
        if (lightInterface) {
            frame.setBackgroundColor(kidTheme ? 0xFF172B55 : 0xFF141925);
        } else {
            GradientDrawable appBackground = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    kidTheme
                            ? new int[]{0xFF172B55, 0xFF453078, 0xFF8B3C77, 0xFF176C83}
                            : new int[]{0xFF22243A, 0xFF141925, 0xFF191520, 0xFF29202D});
            frame.setBackground(appBackground);
        }
        frame.setClipChildren(false);
        if (kidTheme && !lightInterface) {
            View confetti = new View(this) {
                final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
                @Override protected void onDraw(Canvas canvas) {
                    super.onDraw(canvas);
                    int[][] dots = {{0x3038E7FF, 12, 15, 78}, {0x30FFE15A, 86, 30, 35},
                            {0x30FF80C8, 91, 78, 96}, {0x30FFFFFF, 18, 82, 43},
                            {0x30FFD166, 53, 8, 28}, {0x3047F5B8, 62, 52, 58}};
                    for (int[] dot : dots) {
                        paint.setColor(dot[0]);
                        canvas.drawCircle(getWidth() * dot[1] / 100f,
                                getHeight() * dot[2] / 100f, d(dot[3]), paint);
                    }
                }
            };
            confetti.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            frame.addView(confetti, new FrameLayout.LayoutParams(-1, -1));
        }
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setClipChildren(false);
        frame.addView(page, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(d(20), d(20), d(16), d(8));
        bar.setBackgroundColor(kidTheme ? 0xF12A3767 : 0xF0141721);
        bar.setElevation(lightInterface ? 0 : d(8));
        bar.setTranslationZ(lightInterface ? 0 : d(8));
        backButton = navAction("‹", "Atrás", v -> onBackPressed());
        backButton.setTextSize(30);
        boolean libraryRoot = libraryMode && !showingDetail && breadcrumbs.isEmpty()
                && ("movies".equals(selectedSection) || "series".equals(selectedSection));
        backButton.setVisibility(title.equals("Inicio") || libraryRoot ? View.GONE : View.VISIBLE);
        LinearLayout.LayoutParams backParams = new LinearLayout.LayoutParams(d(36), d(42));
        backParams.rightMargin = d(8);
        bar.addView(backButton, backParams);
        if (showingAdmin) {
            brandButton = label(serverName, 22, Color.WHITE, true);
        } else {
            ImageView logo = new ImageView(this);
            logo.setImageResource(R.drawable.zinema_wordmark);
            logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            logo.setAdjustViewBounds(true);
            logo.setContentDescription("Zinema");
            brandButton = logo;
        }
        brandButton.setOnClickListener(v -> { showingAdmin = false; loadHome(); });
        applyTvFocusStyle(brandButton, false);
        LinearLayout.LayoutParams brandParams = showingAdmin
                ? new LinearLayout.LayoutParams(0, -2, 1)
                : new LinearLayout.LayoutParams(d(132), d(42));
        bar.addView(brandButton, brandParams);
        if (!showingAdmin) bar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        searchButton = navAction("⌕", "Buscar", v -> showSearch());
        searchButton.setBackground(kidTheme
                ? gradientRound(new int[]{0xFF3779A5, 0xFF7851A2}, d(22))
                : round(PANEL, d(22)));
        searchButton.setElevation(d(4));
        bar.addView(searchButton, new LinearLayout.LayoutParams(d(44), d(44)));
        profileButton = buildProfileChip();
        LinearLayout.LayoutParams profileParams = new LinearLayout.LayoutParams(-2, d(42));
        profileParams.leftMargin = d(10);
        bar.addView(profileButton, profileParams);
        if (showingAdmin) {
            searchButton.setVisibility(View.GONE);
            profileButton.setVisibility(View.GONE);
        }
        page.addView(bar, new LinearLayout.LayoutParams(-1, d(68)));

        navScroll = new HorizontalScrollView(this);
        navScroll.setHorizontalScrollBarEnabled(false);
        navScroll.setElevation(lightInterface ? 0 : d(6));
        navScroll.setTranslationZ(lightInterface ? 0 : d(6));
        navScroll.setBackgroundColor(kidTheme ? 0xF1373978 : 0xF0141721);
        LinearLayout nav = new LinearLayout(this);
        nav.setPadding(d(16), 0, d(16), d(8));
        View homeTab = navChip("Inicio", this::openHomeFromNavigation, selectedSection.equals("home"));
        homeTab.setTag("nav-section:home");
        nav.addView(homeTab);
        View moviesTab = navChip("Películas", () -> openLibrary("movies"), selectedSection.equals("movies"));
        moviesTab.setTag("nav-section:movies");
        nav.addView(moviesTab);
        View seriesTab = navChip("Series", () -> openLibrary("series"), selectedSection.equals("series"));
        seriesTab.setTag("nav-section:series");
        nav.addView(seriesTab);
        alphabetToggleButton = navChip("A–Z", this::toggleAlphabet, alphabetVisible);
        alphabetToggleButton.setContentDescription(t("Mostrar u ocultar el abecedario"));
        nav.addView(alphabetToggleButton);
        boolean restoreAlphabetToggle = restoreSectionView && libraryMode && breadcrumbs.isEmpty()
                && ("movies".equals(selectedSection) || "series".equals(selectedSection));
        alphabetToggleButton.setVisibility(restoreAlphabetToggle ? View.VISIBLE : View.GONE);
        if (restoreAlphabetToggle) {
            alphabetVisible = cachedSection.alphabetVisible;
            currentListingTitle = cachedSection.listingTitle;
            currentListingSubtitle = cachedSection.listingSubtitle;
            currentListingNodes = new ArrayList<>(cachedSection.listingNodes);
            alphabetToggleButton.setAlpha(alphabetVisible ? 1f : 0.72f);
            alphabetToggleButton.setSelected(alphabetVisible);
            updateAlphabetToggleAppearance();
        }
        navScroll.addView(nav);
        page.addView(navScroll, new LinearLayout.LayoutParams(-1, d(48)));
        if (showingAdmin || showingProfiles) navScroll.setVisibility(View.GONE);

        playbackCapacityBanner = new LinearLayout(this);
        playbackCapacityBanner.setOrientation(LinearLayout.VERTICAL);
        playbackCapacityBanner.setPadding(d(16), d(10), d(16), d(10));
        playbackCapacityBanner.setBackground(round(0xEE814F13, d(10)));
        playbackCapacityBanner.setVisibility(View.GONE);
        page.addView(playbackCapacityBanner, new LinearLayout.LayoutParams(-1, -2));

        if (restoreSectionView) {
            ViewParent oldParent = cachedSection.scroller.getParent();
            if (oldParent instanceof ViewGroup) ((ViewGroup) oldParent).removeView(cachedSection.scroller);
            contentScroller = cachedSection.scroller;
            content = cachedSection.content;
            alphabetAnchors.clear();
            alphabetAnchors.putAll(cachedSection.alphabetAnchors);
        } else {
            contentScroller = new ScrollView(this);
            contentScroller.setFillViewport(true);
            contentScroller.setVerticalScrollBarEnabled(false);
            if (lightInterface) {
                contentScroller.setBackgroundColor(kidTheme ? 0xFF1A2840 : 0xFF171B24);
            } else {
                GradientDrawable sectionBackground = new GradientDrawable(
                        GradientDrawable.Orientation.LEFT_RIGHT,
                        kidTheme
                                ? new int[]{0xD91B4670, 0xD943347A, 0xD92D6874}
                                : new int[]{0xFF19243A, 0xFF131925, 0xFF211923});
                contentScroller.setBackground(sectionBackground);
            }
            contentScroller.setClipChildren(false);
            contentScroller.setClipToPadding(false);
            content = new LinearLayout(this);
            content.setOrientation(LinearLayout.VERTICAL);
            content.setClipChildren(false);
            content.setClipToPadding(false);
            content.setPadding(0, 0, 0, d(28));
            contentScroller.addView(content);
            contentScroller.setOnScrollChangeListener((View view, int x, int y, int oldX, int oldY) ->
                    scheduleLazyScan());
        }
        page.addView(contentScroller, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(frame);
        refreshPlaybackCapacityUi();
        frame.post(() -> {
            loadVisibleLazyRows();
            if (restoreSectionView && !pendingFocusRestoreTag.isEmpty()) {
                View restoredFocus = findTaggedView(content, pendingFocusRestoreTag);
                if (restoredFocus != null) {
                    restoredFocus.requestFocus();
                    pendingFocusRestoreTag = "";
                    return;
                }
            }
            if (showingDetail) return;
            if (showingAdmin) {
                backButton.requestFocus();
                return;
            }
            if (showingProfiles) {
                View first = firstFocusable(content);
                if (first != null) first.requestFocus();
                return;
            }
            int tabIndex = "movies".equals(selectedSection) ? 1
                    : "series".equals(selectedSection) ? 2 : 0;
            View navView = navScroll.getChildAt(0);
            if (navView instanceof ViewGroup && ((ViewGroup) navView).getChildAt(tabIndex) != null) {
                ((ViewGroup) navView).getChildAt(tabIndex).requestFocus();
            }
        });
    }

    View firstFocusable(View view) {
        if (view == null || view.getVisibility() != View.VISIBLE) return null;
        if (view.isFocusable()) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = firstFocusable(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    String focusedTagWithPrefix(String prefix) {
        View focused = getCurrentFocus();
        while (focused != null) {
            Object tag = focused.getTag();
            if (tag instanceof String && ((String) tag).startsWith(prefix)) return (String) tag;
            if (!(focused.getParent() instanceof View)) break;
            focused = (View) focused.getParent();
        }
        return "";
    }

    void restorePendingFocus() {
        if (pendingFocusRestoreTag.isEmpty() || content == null) return;
        String tag = pendingFocusRestoreTag;
        content.post(() -> {
            View target = findTaggedView(content, tag);
            View focus = firstFocusable(target);
            if (focus != null) {
                pendingFocusRestoreTag = "";
                focus.requestFocus();
            }
        });
    }

    TextView label(String text, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(t(cleanDisplayText(text)));
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(activeProfileTypeface(bold));
        return view;
    }

    TextView labelRaw(String text, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(cleanDisplayText(text));
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(activeProfileTypeface(bold));
        return view;
    }

    Typeface activeProfileTypeface(boolean bold) {
        int style = bold ? Typeface.BOLD : Typeface.NORMAL;
        return Typeface.create(isActiveKidProfile() ? "casual" : "sans-serif", style);
    }

    String cleanDisplayText(String value) {
        if (value == null) return "";
        return value.replaceAll("(?i)\\bnull\\b", "")
                .replaceAll("^[\\s·•|]+|[\\s·•|]+$", "")
                .replaceAll("\\s{2,}", " ").trim();
    }

    TextView navAction(String glyph, String hint, View.OnClickListener onClick) {
        TextView view = label(glyph, 23, Color.WHITE, true);
        view.setContentDescription(t(hint));
        view.setGravity(Gravity.CENTER);
        view.setMinWidth(d(40));
        view.setFocusable(true);
        view.setClickable(true);
        view.setOnClickListener(onClick);
        applyTvFocusStyle(view, false);
        return view;
    }

    void applyTvFocusStyle(View view, boolean scaleOnFocus) {
        view.setFocusable(true);
        view.setFocusableInTouchMode(false);
        GradientDrawable outline = new GradientDrawable();
        outline.setColor(Color.TRANSPARENT);
        outline.setCornerRadius(d(9));
        outline.setStroke(d(1), Color.TRANSPARENT);
        boolean posterFocus = scaleOnFocus && isTelevision() && !isLightInterface();
        if (!posterFocus) view.setForeground(outline);
        if (view instanceof ViewGroup) ((ViewGroup) view).setClipChildren(false);
        view.setOnFocusChangeListener((focusedView, hasFocus) -> {
            if (!(scaleOnFocus && isTelevision() && !isLightInterface())) {
                int focusColor = isActiveKidProfile() ? 0xFFFFD166 : RED;
                outline.setStroke(d(hasFocus ? 2 : 1), hasFocus ? focusColor : Color.TRANSPARENT);
                focusedView.setForeground(outline);
            } else {
                setTvFocusSiblingsDimmed(focusedView, hasFocus);
            }
            if (!isLightInterface()) {
                focusedView.animate().cancel();
                float scale = hasFocus && scaleOnFocus && isTelevision() ? 1.035f : 1f;
                focusedView.animate().scaleX(scale).scaleY(scale).setDuration(90).start();
            } else {
                focusedView.setScaleX(1f);
                focusedView.setScaleY(1f);
            }
            // La sombra por elevación obliga a recalcular el contorno en cada foco; en TV se evita.
            if (!isTelevision()) focusedView.setElevation(hasFocus ? d(7) : 0);
        });
    }

    static final int TV_DIM_WINDOW = 9;

    void setTvFocusSiblingsDimmed(View focusedView, boolean focused) {
        restoreTvFocusSiblingAlphas();
        if (!focused || !(focusedView.getParent() instanceof ViewGroup)) return;
        ViewGroup siblings = (ViewGroup) focusedView.getParent();
        // Las filas de Inicio pueden tener cientos de tarjetas: solo se atenúan las cercanas (las visibles).
        int focusedIndex = siblings.indexOfChild(focusedView);
        int from = Math.max(0, focusedIndex - TV_DIM_WINDOW);
        int to = Math.min(siblings.getChildCount() - 1, focusedIndex + TV_DIM_WINDOW);
        for (int i = from; i <= to; i++) {
            View sibling = siblings.getChildAt(i);
            if (sibling == focusedView) continue;
            float alpha = sibling.getAlpha();
            tvFocusOriginalAlphas.put(sibling, alpha);
            sibling.setAlpha(alpha * 0.58f);
        }
    }

    void restoreTvFocusSiblingAlphas() {
        for (Map.Entry<View, Float> entry : tvFocusOriginalAlphas.entrySet()) {
            View sibling = entry.getKey();
            if (sibling == null) continue;
            sibling.setAlpha(entry.getValue());
        }
        tvFocusOriginalAlphas.clear();
    }

    View navChip(String title, Runnable action, boolean active) {
        LinearLayout tab = new LinearLayout(this);
        tab.setOrientation(LinearLayout.VERTICAL);
        tab.setGravity(Gravity.CENTER);
        tab.setPadding(d(14), d(2), d(14), d(2));
        TextView text = label(title, 14, active ? Color.WHITE
                : isActiveKidProfile() ? 0xFFE3DCFF : MUTED, active);
        text.setGravity(Gravity.CENTER);
        tab.addView(text, new LinearLayout.LayoutParams(-2, -2));
        View indicator = new View(this);
        indicator.setBackground(round(active ? (isActiveKidProfile() ? 0xFFFFD166 : RED)
                : Color.TRANSPARENT, d(2)));
        if (isActiveKidProfile()) tab.setBackground(round(active ? 0x554F61B1 : Color.TRANSPARENT, d(14)));
        LinearLayout.LayoutParams indicatorParams = new LinearLayout.LayoutParams(d(24), d(3));
        indicatorParams.topMargin = d(3);
        tab.addView(indicator, indicatorParams);
        tab.setFocusable(true);
        tab.setClickable(true);
        tab.setOnClickListener(v -> {
            if (active && !showingDetail && !"A–Z".equals(title)) return;
            action.run();
        });
        applyTvFocusStyle(tab, false);
        return tab;
    }

    void refreshNavSelection() {
        if (navScroll == null || navScroll.getChildCount() == 0) return;
        View navContent = navScroll.getChildAt(0);
        if (!(navContent instanceof ViewGroup)) return;
        ViewGroup tabs = (ViewGroup) navContent;
        for (int i = 0; i < tabs.getChildCount(); i++) {
            View tab = tabs.getChildAt(i);
            Object tag = tab.getTag();
            if (!(tag instanceof String) || !((String) tag).startsWith("nav-section:")) continue;
            boolean active = selectedSection.equals(((String) tag).substring("nav-section:".length()));
            if (!(tab instanceof ViewGroup) || ((ViewGroup) tab).getChildCount() < 2) continue;
            ViewGroup chip = (ViewGroup) tab;
            View textView = chip.getChildAt(0);
            View indicator = chip.getChildAt(1);
            if (textView instanceof TextView) {
                TextView text = (TextView) textView;
                text.setTextColor(active ? Color.WHITE
                        : isActiveKidProfile() ? 0xFFE3DCFF : MUTED);
                text.setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            }
            indicator.setBackground(round(active ? (isActiveKidProfile() ? 0xFFFFD166 : RED)
                    : Color.TRANSPARENT, d(2)));
            chip.setBackground(isActiveKidProfile() && active
                    ? round(0x554F61B1, d(14)) : null);
        }
    }

    void showLoading(String message) {
        content.removeAllViews();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(d(24), d(48), d(24), d(48));
        ProgressBar progress = new ProgressBar(this);
        box.addView(progress);
        TextView text = label(message, 15, MUTED, false);
        text.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = d(16);
        box.addView(text, p);
        content.addView(box, new LinearLayout.LayoutParams(-1, d(320)));
    }

    void showHomeLoadingOverlay() {
        hideHomeLoadingOverlay();
        if (frame == null) return;
        FrameLayout overlay = new FrameLayout(this);
        overlay.setClickable(true);
        overlay.setFocusable(true);
        FrameLayout area = new FrameLayout(this);
        area.setBackgroundColor(0xF2090A0D);
        FrameLayout.LayoutParams areaParams = new FrameLayout.LayoutParams(-1, -1);
        areaParams.topMargin = d(116);
        overlay.addView(area, areaParams);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        ProgressBar progress = new ProgressBar(this);
        box.addView(progress);
        TextView text = label(t("Cargando Inicio…"), 15, MUTED, false);
        text.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(-1, -2);
        textParams.topMargin = d(16);
        box.addView(text, textParams);
        area.addView(box, new FrameLayout.LayoutParams(-1, -1));
        overlay.setElevation(d(24));
        frame.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        homeLoadingOverlay = overlay;
    }

    void hideHomeLoadingOverlay() {
        if (homeLoadingOverlay == null) return;
        if (homeLoadingOverlay.getParent() instanceof ViewGroup)
            ((ViewGroup) homeLoadingOverlay.getParent()).removeView(homeLoadingOverlay);
        homeLoadingOverlay = null;
    }

    boolean canStartPlayback() {
        return !playbackCapacityLoaded || isAccountAdmin()
                || playbackCapacity.optBoolean("can_play", true);
    }

    void refreshPlaybackCapacityUi() {
        boolean canPlay = canStartPlayback();
        if (!canPlay || (playbackControlStateKnown && playbackControlsWereEnabled != canPlay))
            setPlaybackControlsEnabled(content, canPlay);
        playbackControlStateKnown = true;
        playbackControlsWereEnabled = canPlay;
        if (playbackCapacityBanner == null) return;
        playbackCapacityBanner.removeAllViews();
        if (showingAdmin || showingProfiles || !playbackCapacityLoaded || isAccountAdmin()) {
            playbackCapacityBanner.setVisibility(View.GONE);
            return;
        }
        String message = "";
        if (!canPlay) {
            int occupied = playbackCapacity.optInt("occupied_count");
            int maximum = playbackCapacity.optInt("max_users", 3);
            message = t("Todas las plazas están ocupadas") + " · " + occupied + "/" + maximum
                    + "\n" + t("Puedes navegar por el catálogo; espera a que se libere una plaza para reproducir.");
            playbackCapacityBanner.setBackground(round(0xEE814F13, d(10)));
        } else if ("reserved".equals(playbackCapacity.optString("own_status"))) {
            int seconds = playbackCapacity.optInt("own_reserved_seconds");
            message = t("Tu plaza está reservada durante") + " "
                    + String.format(java.util.Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
            playbackCapacityBanner.setBackground(round(0xEE28735A, d(10)));
        }
        if (message.isEmpty()) {
            playbackCapacityBanner.setVisibility(View.GONE);
            return;
        }
        TextView notice = labelRaw(message, 13, Color.WHITE, true);
        notice.setGravity(Gravity.CENTER_VERTICAL);
        playbackCapacityBanner.addView(notice, new LinearLayout.LayoutParams(-1, -2));
        playbackCapacityBanner.setVisibility(View.VISIBLE);
    }

    void setPlaybackControlsEnabled(View view, boolean enabled) {
        if (view == null) return;
        Object tag = view.getTag();
        boolean playbackControl = "playback-control".equals(tag)
                || (tag instanceof String && ((String) tag).startsWith("resume-item:"));
        if (playbackControl) {
            view.setEnabled(enabled);
            view.setClickable(enabled);
            view.setFocusable(enabled);
            view.setAlpha(enabled ? 1f : 0.42f);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++)
                setPlaybackControlsEnabled(group.getChildAt(i), enabled);
        }
    }

    void fetchStartupDownloadStatus() {
        if (startupDownloadStatusRequestStarted || clientApiToken().isEmpty()) return;
        startupDownloadStatusRequestStarted = true;
        startupStatusIo.execute(() -> {
            JSONObject result = null;
            try { result = getJson("/api/v1/download-status"); }
            catch (Exception ignored) { }
            JSONObject status = result;
            if (status != null) runOnUiThread(() -> {
                boolean previousActive = "starting".equals(catalogDownloadStatus.optString("status"))
                        || "running".equals(catalogDownloadStatus.optString("status"));
                catalogDownloadStatus = status;
                catalogDownloadStatusLoaded = true;
                boolean currentActive = "starting".equals(status.optString("status"))
                        || "running".equals(status.optString("status"));
                if (!introShowing && isCatalogDownloadScreenVisible()
                        && (previousActive || currentActive)) refreshVisibleDownloadPosters(content);
            });
        });
    }

    void fetchPlaybackCapacityAfterHome() {
        if (playbackCapacityRequestStarted || clientApiToken().isEmpty()) return;
        playbackCapacityRequestStarted = true;
        startupStatusIo.execute(() -> {
            JSONObject result = null;
            try { result = getJson("/api/v1/playback-capacity"); }
            catch (Exception ignored) { }
            JSONObject status = result;
            if (status != null) runOnUiThread(() -> {
                playbackCapacity = status;
                playbackCapacityLoaded = true;
                if (page != null && !showingAdmin && !showingProfiles) refreshPlaybackCapacityUi();
            });
        });
    }

    JSONObject getJson(String path) throws Exception {
        String token = clientApiToken();
        if (token.isEmpty()) throw new Exception("Configura la clave de acceso a la API en Ajustes.");
        HttpURLConnection connection = (HttpURLConnection) new URL(server + path).openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(12000);
        connection.setReadTimeout(20000);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("Authorization", "Bearer " + token);
        int status = connection.getResponseCode();
        InputStream input = status < 400 ? connection.getInputStream() : connection.getErrorStream();
        String body = readText(input);
        connection.disconnect();
        if (status < 200 || status >= 300) throw new Exception("HTTP " + status + (body.isEmpty() ? "" : ": " + body));
        return new JSONObject(body);
    }

    JSONObject getAccountInfoForToken(String token) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(server + "/api/v1/auth/me").openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(12000);
        connection.setReadTimeout(20000);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("Authorization", "Bearer " + token);
        int status = connection.getResponseCode();
        InputStream input = status < 400 ? connection.getInputStream() : connection.getErrorStream();
        String body = readText(input);
        connection.disconnect();
        if (status < 200 || status >= 300) {
            String detail = body;
            try { detail = new JSONObject(body).optString("detail", body); }
            catch (JSONException ignored) { }
            throw new Exception("HTTP " + status + (detail.isEmpty() ? "" : ": " + detail));
        }
        return new JSONObject(body);
    }

    JSONArray getArray(String path) throws Exception {
        String token = clientApiToken();
        if (token.isEmpty()) throw new Exception("Configura la clave de acceso a la API en Ajustes.");
        HttpURLConnection connection = (HttpURLConnection) new URL(server + path).openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(12000);
        connection.setReadTimeout(20000);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("Authorization", "Bearer " + token);
        boolean revalidate = path.startsWith("/api/v1/catalog");
        String[] known = revalidate ? arrayEtagCache.get(path) : null;
        if (known != null) connection.setRequestProperty("If-None-Match", known[0]);
        int status = connection.getResponseCode();
        if (status == 304 && known != null) {
            connection.disconnect();
            return new JSONArray(known[1]);
        }
        InputStream input = status < 400 ? connection.getInputStream() : connection.getErrorStream();
        String body = readText(input);
        String etag = connection.getHeaderField("ETag");
        connection.disconnect();
        if (status < 200 || status >= 300) throw new Exception("HTTP " + status + (body.isEmpty() ? "" : ": " + body));
        if (revalidate && etag != null && !etag.isEmpty()) arrayEtagCache.put(path, new String[]{etag, body});
        return new JSONArray(body);
    }

    final Map<String, String[]> arrayEtagCache = java.util.Collections.synchronizedMap(new HashMap<>());

    String clientApiToken() {
        if (prefs == null) return "";
        String encrypted = prefs.getString("client_api_token_enc", "");
        if (encrypted.isEmpty()) return "";
        try {
            byte[] data = Base64.decode(encrypted, Base64.NO_WRAP);
            byte[] iv = java.util.Arrays.copyOfRange(data, 0, 12);
            byte[] ciphertext = java.util.Arrays.copyOfRange(data, 12, data.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, clientTokenKey(), new GCMParameterSpec(128, iv));
            return new String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8).trim();
        } catch (Exception ignored) { return ""; }
    }

    void storeClientApiToken(String token) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, clientTokenKey());
        byte[] iv = cipher.getIV();
        byte[] ciphertext = cipher.doFinal(token.getBytes(StandardCharsets.UTF_8));
        byte[] encrypted = new byte[iv.length + ciphertext.length];
        System.arraycopy(iv, 0, encrypted, 0, iv.length);
        System.arraycopy(ciphertext, 0, encrypted, iv.length, ciphertext.length);
        prefs.edit().putString("client_api_token_enc", Base64.encodeToString(encrypted, Base64.NO_WRAP))
                .remove("client_api_token").apply();
    }

    SecretKey clientTokenKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);
        if (keyStore.containsAlias(CLIENT_TOKEN_ALIAS)) {
            return (SecretKey) keyStore.getKey(CLIENT_TOKEN_ALIAS, null);
        }
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(CLIENT_TOKEN_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build());
        return generator.generateKey();
    }

    String authorizedProfileRequest(String method, String path, JSONObject payload) throws Exception {
        String token = clientApiToken();
        if (token.isEmpty()) throw new Exception("Vincula este dispositivo desde Ajustes.");
        HttpURLConnection connection = (HttpURLConnection) new URL(server + path).openConnection();
        connection.setRequestMethod(method);
        connection.setConnectTimeout(12000);
        connection.setReadTimeout(20000);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("Authorization", "Bearer " + token);
        if (payload != null) {
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            connection.getOutputStream().write(payload.toString().getBytes(StandardCharsets.UTF_8));
        }
        int status = connection.getResponseCode();
        InputStream input = status < 400 ? connection.getInputStream() : connection.getErrorStream();
        String body = readText(input);
        connection.disconnect();
        if (status < 200 || status >= 300) {
            String message = body;
            try { message = new JSONObject(body).optString("detail", body); }
            catch (JSONException ignored) { }
            throw new Exception("HTTP " + status + (message.isEmpty() ? "" : ": " + message));
        }
        return body;
    }

    JSONArray getAuthorizedProfileArray(String path) throws Exception {
        return new JSONArray(authorizedProfileRequest("GET", path, null));
    }

    JSONObject getAuthorizedProfileJson(String path) throws Exception {
        return new JSONObject(authorizedProfileRequest("GET", path, null));
    }

    JSONObject putAuthorizedProfileJson(String path, JSONObject payload) throws Exception {
        return new JSONObject(authorizedProfileRequest("PUT", path, payload));
    }

    JSONObject postAuthorizedProfileJson(String path, JSONObject payload) throws Exception {
        return new JSONObject(authorizedProfileRequest("POST", path, payload));
    }

    static String readText(InputStream input) throws Exception {
        if (input == null) return "";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = input.read(buffer)) != -1) out.write(buffer, 0, count);
        input.close();
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    void loadHome() {
        detailOpenGeneration++;
        stopIncomingDownloadStatusPolling();
        showingDownloadManagement = false;
        showingAdmin = false;
        if (clientApiToken().isEmpty()) {
            showingProfiles = false;
            profileEditorVisible = false;
            showSettings();
            return;
        }
        List<JSONObject> savedProfiles = readProfiles();
        if (savedProfiles.isEmpty()) {
            startupHomeAwaiting = true;
            openProfileManager();
            consumeStartupPrefetch();
            return;
        }
        boolean activeFound = false;
        for (JSONObject profile : savedProfiles) {
            if (activeProfileId().equals(profile.optString("id"))) activeFound = true;
        }
        if (!activeFound) prefs.edit().putString("active_profile", savedProfiles.get(0).optString("id")).apply();
        syncActiveProfileToServer(activeProfileId());
        showingProfiles = false;
        libraryMode = false;
        showingDetail = false;
        lastSearchQuery = null;
        selectedSection = "home";
        breadcrumbs.clear();
        breadcrumbScrollPositions.clear();
        restoreCachedSectionRequested = true;
        buildShell("Inicio");
        if (homeViewRestoredInShell) {
            fetchPlaybackCapacityAfterHome();
            return;
        }
        showHomeLoadingOverlay();
        LinearLayout loadingContent = content;
        loadingContent.postDelayed(() -> {
            if (loadingContent == content && "home".equals(selectedSection)
                    && !showingAdmin && !showingProfiles) loadHomeContent();
        }, 40L);
    }

    void openHomeFromNavigation() {
        loadHome();
    }

    void loadHomeContent() {
        List<JSONObject> cachedMovies = getCachedCatalogList("movies", null);
        List<JSONObject> cachedSeries = getCachedCatalogList("series", null);
        boolean missingCachedList = cachedMovies == null || cachedSeries == null;
        if (missingCachedList && catalogSnapshotLoaded) {
            if (cachedMovies == null) cachedMovies = new ArrayList<>(movies);
            if (cachedSeries == null) cachedSeries = new ArrayList<>(series);
        }
        if (cachedMovies != null && cachedSeries != null) {
            movies = cachedMovies;
            series = cachedSeries;
            catalogSnapshotLoaded = true;
            if (catalogServedFromDisk) {
                catalogServedFromDisk = false;
                List<JSONObject> diskHome = readCatalogDisk("home");
                homeCatalog = diskHome != null ? diskHome : rootPlayableItems(movies, series);
                mostViewedCatalog = mostViewedNodes(homeCatalog);
                startupDiskHomeShown = true;
                startupHomeAwaiting = false;
                renderHome();
                // Revalida en segundo plano: usa el prefetch de arranque o lanza una recarga.
                if (startupPrefetchStarted && startupPrefetchPending) consumeStartupPrefetch();
                else { startupDiskHomeShown = false; refreshCatalogAfterSync(); }
                return;
            }
            renderHome();
            // Show the in-memory snapshot immediately if a version check cleared a list cache.
            // Refresh all home data in the background so the other rows catch up without a loader.
            if (missingCachedList) fetchHomeFromServer();
            return;
        }
        showLoading("Conectando con tu biblioteca…");
        if (startupPrefetchPending) {
            startupHomeAwaiting = true;
            consumeStartupPrefetch();
            return;
        }
        fetchHomeFromServer();
    }

    List<JSONObject> readProfiles() {
        List<JSONObject> result = new ArrayList<>();
        String raw = prefs.getString("profiles_json", "[]");
        try {
            JSONArray profiles = new JSONArray(raw);
            for (int i = 0; i < profiles.length(); i++) {
                JSONObject profile = profiles.optJSONObject(i);
                if (profile != null && !profile.optString("id", "").isEmpty()) result.add(profile);
            }
        } catch (JSONException ignored) { }
        return result;
    }

    void saveProfiles(List<JSONObject> profiles) {
        JSONArray array = new JSONArray();
        for (JSONObject profile : profiles) array.put(profile);
        prefs.edit().putString("profiles_json", array.toString()).apply();
    }

    String profileStateDirtyKey(String id) { return "profile_sync_dirty:" + id; }
    String profileMetadataDirtyKey(String id) { return "profile_metadata_dirty:" + id; }

    Set<String> deletedProfileIds() {
        return new HashSet<>(prefs.getStringSet("profile_deleted_ids", new HashSet<>()));
    }

    void forgetDeletedProfile(String id) {
        Set<String> deleted = deletedProfileIds();
        if (!deleted.remove(id)) return;
        prefs.edit().putStringSet("profile_deleted_ids", deleted).apply();
    }

    void cleanupProfileLocalData(String id) {
        String prefix = "p:" + id + ":";
        SharedPreferences.Editor editor = prefs.edit();
        for (String key : prefs.getAll().keySet()) {
            if (key.startsWith(prefix) || key.equals(profileStateDirtyKey(id))
                    || key.equals(profileMetadataDirtyKey(id)) || key.equals("profile_sync_revision:" + id)) {
                editor.remove(key);
            }
        }
        if (activeProfileId().equals(id)) editor.remove("active_profile");
        editor.apply();
    }

    boolean isProfileStateKey(String key) {
        return key.startsWith("watch:") || key.startsWith("seen:") || key.startsWith("fav:");
    }

    JSONObject collectProfileState(String profileId) {
        JSONObject state = new JSONObject();
        String prefix = "p:" + profileId + ":";
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            String key = entry.getKey();
            if (!key.startsWith(prefix)) continue;
            String shortKey = key.substring(prefix.length());
            if (!isProfileStateKey(shortKey)) continue;
            try { state.put(shortKey, entry.getValue()); }
            catch (JSONException ignored) { }
        }
        return state;
    }

    void applyProfileState(String profileId, JSONObject state) {
        String prefix = "p:" + profileId + ":";
        SharedPreferences.Editor editor = prefs.edit();
        for (String key : prefs.getAll().keySet()) {
            if (!key.startsWith(prefix)) continue;
            if (isProfileStateKey(key.substring(prefix.length()))) editor.remove(key);
        }
        if (state != null) {
            java.util.Iterator<String> keys = state.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                if (!isProfileStateKey(key)) continue;
                Object value = state.opt(key);
                if (value instanceof Boolean) editor.putBoolean(prefix + key, (Boolean) value);
                else if (value != null && value != JSONObject.NULL) editor.putString(prefix + key, String.valueOf(value));
            }
        }
        editor.putBoolean(profileStateDirtyKey(profileId), false).apply();
    }

    JSONObject profilePayload(JSONObject profile) {
        JSONObject payload = new JSONObject();
        try {
            payload.put("id", profile.optString("id"));
            payload.put("name", profile.optString("name", "Profil"));
            payload.put("avatar", profile.optString("avatar", "generic:0"));
            payload.put("is_kid", profile.optBoolean("is_kid", false));
        } catch (JSONException ignored) { }
        return payload;
    }

    void mergeRemoteProfiles(JSONArray remoteRows) {
        List<JSONObject> local = readProfiles();
        Set<String> remoteIds = new HashSet<>();
        Set<String> deleted = deletedProfileIds();
        boolean deletionSetChanged = false;
        for (int i = 0; i < remoteRows.length(); i++) {
            JSONObject remote = remoteRows.optJSONObject(i);
            if (remote == null) continue;
            String id = remote.optString("id", "");
            if (id.isEmpty()) continue;
            if (remote.optBoolean("deleted", false)) {
                for (int j = local.size() - 1; j >= 0; j--) {
                    if (id.equals(local.get(j).optString("id"))) local.remove(j);
                }
                if (deleted.add(id)) deletionSetChanged = true;
                cleanupProfileLocalData(id);
                continue;
            }
            if (deleted.contains(id)) {
                deleteProfileFromServer(id);
                continue;
            }
            remoteIds.add(id);
            boolean replaced = false;
            for (int j = 0; j < local.size(); j++) {
                if (id.equals(local.get(j).optString("id"))) {
                    if (!prefs.getBoolean(profileMetadataDirtyKey(id), false)) {
                        if (!remote.has("is_kid")) {
                            try { remote.put("is_kid", local.get(j).optBoolean("is_kid", false)); }
                            catch (JSONException ignored) { }
                        }
                        local.set(j, remote);
                    }
                    replaced = true;
                    break;
                }
            }
            if (!replaced) local.add(remote);
        }
        if (deletionSetChanged) prefs.edit().putStringSet("profile_deleted_ids", deleted).apply();
        saveProfiles(local);
        String active = activeProfileId();
        boolean activeExists = false;
        for (JSONObject profile : local) if (active.equals(profile.optString("id"))) activeExists = true;
        if (!activeExists && !local.isEmpty()) {
            active = local.get(0).optString("id");
            prefs.edit().putString("active_profile", active).apply();
        }
        for (JSONObject profile : local) {
            String id = profile.optString("id");
            boolean metadataDirty = prefs.getBoolean(profileMetadataDirtyKey(id), false);
            boolean stateDirty = prefs.getBoolean(profileStateDirtyKey(id), false);
            if (!remoteIds.contains(id) || metadataDirty) {
                if (collectProfileState(id).keys().hasNext()) {
                    prefs.edit().putBoolean(profileStateDirtyKey(id), true).apply();
                }
                uploadProfileToServer(profile);
            } else if (stateDirty) {
                uploadProfileState(id);
            }
        }
    }

    void uploadProfileToServer(JSONObject profile) {
        if (clientApiToken().isEmpty()) return;
        JSONObject payload = profilePayload(profile);
        io.execute(() -> {
            try {
                postAuthorizedProfileJson("/api/v1/profiles", payload);
                String id = profile.optString("id");
                prefs.edit().putBoolean(profileMetadataDirtyKey(id), false).apply();
                JSONObject state = collectProfileState(profile.optString("id"));
                if (prefs.getBoolean(profileStateDirtyKey(id), false) && state.keys().hasNext()) {
                    JSONObject result = putAuthorizedProfileJson("/api/v1/profiles/" +
                            enc(id) + "/state", state);
                    prefs.edit().putInt("profile_sync_revision:" + id, result.optInt("revision"))
                            .putBoolean(profileStateDirtyKey(id), false).apply();
                }
            }
            catch (Exception ignored) { }
        });
    }

    void deleteProfileFromServer(String profileId) {
        if (clientApiToken().isEmpty()) return;
        io.execute(() -> {
            try {
                authorizedProfileRequest("DELETE", "/api/v1/profiles/" + enc(profileId), null);
                forgetDeletedProfile(profileId);
            }
            catch (Exception ignored) { }
        });
    }

    void uploadProfileState(String profileId) {
        if (clientApiToken().isEmpty()) return;
        JSONObject state = collectProfileState(profileId);
        JSONObject payload = new JSONObject();
        try {
            java.util.Iterator<String> keys = state.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                payload.put(key, state.opt(key));
            }
        } catch (JSONException ignored) { }
        io.execute(() -> {
            try {
                JSONObject result = putAuthorizedProfileJson("/api/v1/profiles/" + enc(profileId) + "/state", payload);
                prefs.edit().putInt("profile_sync_revision:" + profileId, result.optInt("revision"))
                        .putBoolean(profileStateDirtyKey(profileId), false).apply();
            } catch (Exception ignored) { }
        });
    }

    synchronized void scheduleProfileStateSync() {
        String id = activeProfileId();
        if (id.isEmpty()) return;
        prefs.edit().putBoolean(profileStateDirtyKey(id), true).apply();
        if (clientApiToken().isEmpty()) return;
        if (profileStateSyncRunning) {
            profileStateSyncPending = true;
            return;
        }
        profileStateSyncRunning = true;
        io.execute(() -> {
            while (true) {
                String profileId = activeProfileId();
                JSONObject state = collectProfileState(profileId);
                JSONObject payload = new JSONObject();
                try {
                    java.util.Iterator<String> keys = state.keys();
                    while (keys.hasNext()) {
                        String key = keys.next();
                        payload.put(key, state.opt(key));
                    }
                    JSONObject result = putAuthorizedProfileJson(
                            "/api/v1/profiles/" + enc(profileId) + "/state", payload);
                    prefs.edit().putInt("profile_sync_revision:" + profileId, result.optInt("revision"))
                            .putBoolean(profileStateDirtyKey(profileId), false).apply();
                } catch (Exception ignored) { }
                synchronized (MainActivity.this) {
                    if (profileStateSyncPending) {
                        profileStateSyncPending = false;
                    } else {
                        profileStateSyncRunning = false;
                        return;
                    }
                }
            }
        });
    }

    void synchronizeProfilesFromServer(boolean notifyError) {
        String token = clientApiToken();
        long now = System.currentTimeMillis();
        if (token.isEmpty() || profileSyncRunning || now - lastProfileSyncMs < 60000L) return;
        profileSyncRunning = true;
        lastProfileSyncMs = now;
        io.execute(() -> {
            try {
                JSONArray remote = getAuthorizedProfileArray("/api/v1/profiles");
                String currentId = activeProfileId();
                JSONObject remoteState = null;
                boolean localStateDirty = !currentId.isEmpty()
                        && prefs.getBoolean(profileStateDirtyKey(currentId), false);
                if (!currentId.isEmpty() && !localStateDirty) {
                    boolean found = false;
                    for (int i = 0; i < remote.length(); i++) {
                        JSONObject profile = remote.optJSONObject(i);
                        if (profile != null && currentId.equals(profile.optString("id"))) found = true;
                    }
                    if (found) remoteState = getAuthorizedProfileJson(
                            "/api/v1/profiles/" + enc(currentId) + "/state");
                }
                JSONObject stateResult = remoteState;
                runOnUiThread(() -> {
                    profileSyncRunning = false;
                    mergeRemoteProfiles(remote);
                    String activeId = activeProfileId();
                    if (stateResult != null && activeId.equals(currentId)) {
                        boolean localHasState = collectProfileState(activeId).keys().hasNext();
                        if (prefs.getBoolean(profileStateDirtyKey(activeId), false)
                                || (stateResult.optInt("revision") == 0 && localHasState)) {
                            scheduleProfileStateSync();
                        }
                        else applyProfileState(activeId, stateResult.optJSONObject("state"));
                    }
                    if (readProfiles().isEmpty()) {
                        if (showingProfiles) renderProfileManager();
                        else openProfileManager();
                    }
                    else if (showingProfiles && !profileEditorVisible) renderProfileManager();
                    else if (!showingDetail && !showingAdmin && !showingProfiles && "home".equals(selectedSection)) {
                        renderHome();
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    profileSyncRunning = false;
                    if (showingProfiles && !profileEditorVisible) renderProfileManager();
                    if (notifyError) Toast.makeText(MainActivity.this,
                            "No se pudieron sincronizar los perfiles: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    String activeProfileId() { return prefs.getString("active_profile", ""); }

    void syncActiveProfileToServer(String profileId) {
        String deviceId = prefs.getString("client_device_id", "");
        if (profileId == null || profileId.isEmpty() || deviceId.isEmpty() || clientApiToken().isEmpty()) return;
        String syncKey = deviceId + ":" + profileId;
        if (syncKey.equals(prefs.getString("active_profile_synced", ""))) return;
        io.execute(() -> {
            try {
                JSONObject payload = new JSONObject();
                payload.put("profile_id", profileId);
                putAuthorizedProfileJson("/api/v1/profiles/active", payload);
                if (profileId.equals(activeProfileId())
                        && deviceId.equals(prefs.getString("client_device_id", ""))) {
                    prefs.edit().putString("active_profile_synced", syncKey).apply();
                }
            } catch (Exception ignored) { }
        });
    }

    JSONObject activeProfile() {
        String id = activeProfileId();
        for (JSONObject profile : readProfiles()) {
            if (id.equals(profile.optString("id"))) return profile;
        }
        List<JSONObject> profiles = readProfiles();
        return profiles.isEmpty() ? null : profiles.get(0);
    }

    boolean isActiveKidProfile() {
        if (prefs == null) return false;
        JSONObject profile = activeProfile();
        return profile != null && profile.optBoolean("is_kid", false);
    }

    boolean isAccountAdmin() {
        return prefs != null && prefs.getBoolean("account_is_admin", false);
    }

    boolean isKidAllowedNode(JSONObject node) {
        if (!isActiveKidProfile()) return true;
        if (node == null) return false;
        if (node.optBoolean("is_incoming_pending")) {
            JSONArray genres = node.optJSONArray("genres");
            if (genres == null || genres.length() == 0) return false;
        }
        String kind = node.optString("kind", "");
        if ("movie".equals(kind) && node.optInt("age_limit", 0) >= 16
                && !hasFamilyGenre(node)) return false;
        if ("collection".equals(kind)) {
            JSONArray genres = node.optJSONArray("genres");
            return genres == null || genres.length() == 0 || isKidAllowedByGenres(node);
        }
        if ("season".equals(kind)) return kidAllowedSeasonIds.contains(node.optString("id", ""));
        if ("episode".equals(kind)) {
            if (node.optBoolean("is_incoming_pending")) return isKidAllowedByGenres(node);
            String seriesId = node.optString("series_id", "");
            JSONObject owner = seriesId.isEmpty() ? null : findCatalogNodeById(seriesId, series);
            return owner != null && isKidAllowedByGenres(owner);
        }
        return isKidAllowedByGenres(node);
    }

    boolean hasFamilyGenre(JSONObject node) {
        JSONArray genres = node == null ? null : node.optJSONArray("genres");
        if (genres == null) return false;
        for (int i = 0; i < genres.length(); i++) {
            String genre = normalizeGenre(genres.optString(i, ""));
            if ("familia".equals(genre) || "family".equals(genre)) return true;
        }
        return false;
    }

    boolean isKidAllowedByGenres(JSONObject node) {
        if (node == null) return false;
        JSONArray genres = node.optJSONArray("genres");
        if (genres == null || genres.length() == 0) return true;
        boolean hasFamily = false;
        boolean hasBlockedGenre = false;
        for (int i = 0; i < genres.length(); i++) {
            String genre = normalizeGenre(genres.optString(i, ""));
            if ("familia".equals(genre) || "family".equals(genre)) hasFamily = true;
            if (isKidBlockedGenre(genre)) hasBlockedGenre = true;
        }
        return !hasBlockedGenre || hasFamily;
    }

    boolean isKidBlockedGenre(String genre) {
        String[] terms = normalizeGenre(genre).split("[^a-z0-9]+");
        for (String term : terms) {
            if (term.equals("guerra") || term.equals("gerra") || term.equals("war")
                    || term.equals("belica") || term.equals("crimen") || term.equals("crime")
                    || term.equals("krimena") || term.equals("drama") || term.equals("terror")
                    || term.equals("horror") || term.equals("beldurrezkoa") || term.equals("western"))
                return true;
        }
        return false;
    }

    List<JSONObject> filterKidCatalog(List<JSONObject> nodes) {
        if (!isActiveKidProfile() || nodes == null) return nodes == null ? new ArrayList<>() : nodes;
        List<JSONObject> filtered = new ArrayList<>();
        for (JSONObject node : nodes) if (isKidAllowedNode(node)) filtered.add(node);
        return filtered;
    }

    boolean isKidAllowedProgress(JSONObject item) {
        if (!isActiveKidProfile()) return true;
        String seriesId = item.optString("series_id", "");
        if (!seriesId.isEmpty()) {
            JSONObject owner = findCatalogNodeById(seriesId, series);
            boolean allowed = owner != null && isKidAllowedByGenres(owner);
            String seasonId = item.optString("owner_node_id", "");
            if (allowed && !seasonId.isEmpty()) kidAllowedSeasonIds.add(seasonId);
            return allowed;
        }
        String ownerId = item.optString("owner_node_id", item.optString("node_id", ""));
        JSONObject owner = findCatalogNodeById(ownerId, movies);
        if (owner == null) owner = findCatalogNodeById(ownerId, series);
        if (owner != null) return isKidAllowedNode(owner);
        JSONObject media = findCatalogNodeById(item.optString("media_id", ""), movies);
        if (media == null) media = findCatalogNodeById(item.optString("media_id", ""), series);
        return media != null && isKidAllowedNode(media);
    }

    String activeProfileAvatar() {
        JSONObject profile = activeProfile();
        return profile == null ? "generic:0" : profile.optString("avatar", "generic:0");
    }

    String progressPrefix(String type) {
        String id = activeProfileId();
        return id.isEmpty() ? type + ":" : "p:" + id + ":" + type + ":";
    }

    List<JSONObject> profileAvatarOptions() {
        List<JSONObject> options = new ArrayList<>();
        Set<String> used = new HashSet<>();
        ArrayList<JSONObject> catalog = new ArrayList<>();
        catalog.addAll(movies);
        catalog.addAll(series);
        for (JSONObject node : catalog) {
            String poster = node.optString("poster_url", "");
            String avatar = "catalog:" + node.optString("id", "");
            if (poster.isEmpty()) {
                JSONArray mosaic = node.optJSONArray("mosaic_images");
                if (mosaic != null && mosaic.length() > 0) {
                    poster = mosaic.optString(0, "");
                    avatar = "url:" + poster;
                }
            }
            if (poster.isEmpty() || !used.add(poster)) continue;
            JSONObject option = new JSONObject();
            try {
                option.put("avatar", avatar);
                option.put("title", displayTitle(node));
            } catch (JSONException ignored) { }
            options.add(option);
            if (options.size() == 20) break;
        }
        for (int i = 0; options.size() < 20; i++) {
            JSONObject option = new JSONObject();
            try {
                option.put("avatar", "generic:" + i);
                option.put("title", t("Avatar") + " " + (options.size() + 1));
            } catch (JSONException ignored) { }
            options.add(option);
        }
        return options;
    }

    String genericAvatarGlyph(String avatar) {
        String[] glyphs = {"🎬", "🧙", "🚀", "🕵️", "🦸", "👽", "🐉", "🤖", "🧛", "🏴‍☠️",
                "🦊", "🐼", "🐺", "🦉", "🐱", "🦁", "👑", "⚔️", "🌟", "🎭"};
        int index = 0;
        try { index = Integer.parseInt(avatar.substring("generic:".length())); }
        catch (Exception ignored) { }
        return glyphs[(index % glyphs.length + glyphs.length) % glyphs.length];
    }

    String profileAvatarImagePath(String avatar) {
        if (avatar == null) return "";
        if (avatar.startsWith("url:")) return avatar.substring("url:".length());
        if (!avatar.startsWith("catalog:")) return "";
        String id = avatar.substring("catalog:".length());
        for (JSONObject node : movies) if (id.equals(node.optString("id"))) return node.optString("poster_url", "");
        for (JSONObject node : series) if (id.equals(node.optString("id"))) return node.optString("poster_url", "");
        return "";
    }

    FrameLayout profileAvatarView(String avatar, int size, String description, boolean clickable) {
        FrameLayout holder = new FrameLayout(this);
        GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{Color.rgb(79, 34, 48), Color.rgb(34, 55, 79)});
        base.setShape(GradientDrawable.OVAL);
        holder.setBackground(base);
        holder.setClipToOutline(true);
        holder.setFocusable(clickable);
        holder.setClickable(clickable);
        holder.setContentDescription(description);
        TextView fallback = label(genericAvatarGlyph(avatar), Math.max(20, size / d(2)), Color.WHITE, false);
        fallback.setGravity(Gravity.CENTER);
        holder.addView(fallback, new FrameLayout.LayoutParams(-1, -1));
        String imagePath = profileAvatarImagePath(avatar);
        boolean catalogAvatar = avatar != null && avatar.startsWith("catalog:");
        if (!imagePath.isEmpty() || catalogAvatar) {
            ImageView image = new ImageView(this);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            GradientDrawable clear = new GradientDrawable();
            clear.setColor(Color.TRANSPARENT);
            clear.setShape(GradientDrawable.OVAL);
            image.setBackground(clear);
            image.setClipToOutline(true);
            holder.addView(image, new FrameLayout.LayoutParams(-1, -1));
            if (!imagePath.isEmpty()) loadImage(imagePath, image, false);
            else loadCatalogProfileAvatar(avatar, image);
        }
        if (clickable) {
            applyTvFocusStyle(holder, false);
            holder.setOnClickListener(v -> openProfileManager());
        }
        return holder;
    }

    void loadCatalogProfileAvatar(String avatar, ImageView target) {
        if (avatar == null || !avatar.startsWith("catalog:") || clientApiToken().isEmpty()) return;
        String nodeId = avatar.substring("catalog:".length());
        target.setTag("profile-catalog:" + nodeId);
        io.execute(() -> {
            try {
                JSONObject node = getJson("/api/v1/catalog/" + enc(nodeId));
                String imagePath = node.optString("poster_url", "");
                if (imagePath.isEmpty()) {
                    JSONArray mosaic = node.optJSONArray("mosaic_images");
                    if (mosaic != null && mosaic.length() > 0) imagePath = mosaic.optString(0, "");
                }
                if (imagePath.isEmpty()) return;
                String resolvedImagePath = imagePath;
                runOnUiThread(() -> {
                    if (target.getParent() != null && ("profile-catalog:" + nodeId).equals(target.getTag())) {
                        loadImage(resolvedImagePath, target, false);
                    }
                });
            } catch (Exception ignored) { }
        });
    }

    View buildProfileChip() {
        LinearLayout chip = new LinearLayout(this);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPadding(d(5), d(3), d(10), d(3));
        chip.setBackground(isActiveKidProfile()
                ? gradientRound(new int[]{0xFF4B3A83, 0xFF137487}, d(24))
                : round(PANEL, d(24)));
        JSONObject profile = activeProfile();
        String name = profile == null ? t("Perfil") : profile.optString("name", t("Perfil"));
        FrameLayout avatar = profileAvatarView(activeProfileAvatar(), d(34), name, false);
        chip.addView(avatar, new LinearLayout.LayoutParams(d(34), d(34)));
        TextView label = label(name, 12, Color.WHITE, true);
        label.setMaxWidth(d(100));
        label.setSingleLine(true);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(-2, -2);
        textParams.leftMargin = d(7);
        chip.addView(label, textParams);
        TextView dropdown = label("▾", 15, MUTED, true);
        LinearLayout.LayoutParams dropdownParams = new LinearLayout.LayoutParams(-2, -2);
        dropdownParams.leftMargin = d(5);
        chip.addView(dropdown, dropdownParams);
        chip.setFocusable(true);
        chip.setClickable(true);
        chip.setContentDescription(t("Cambiar perfil") + ": " + name);
        applyTvFocusStyle(chip, false);
        chip.setOnClickListener(v -> {
            if (isActiveKidProfile()) {
                List<String> choices = new ArrayList<>();
                List<Integer> actions = new ArrayList<>();
                choices.add(t("Cambiar perfil")); actions.add(1);
                choices.add(t("Ajustes")); actions.add(2);
                choices.add(t("Pedir contenido")); actions.add(6);
                choices.add(t("Cerrar sesión")); actions.add(3);
                choices.add(t("Salir")); actions.add(4);
                showStyledActionDialog(t("Menú de perfil"), choices,
                        selected -> runAvatarMenuAction(actions.get(selected)));
                return;
            }
            PopupMenu menu = new PopupMenu(MainActivity.this, chip);
            addAvatarMenuItem(menu, 1, 1, t("Cambiar perfil"), MenuIconDrawable.PROFILE);
            addAvatarMenuItem(menu, 2, 2, t("Ajustes"), MenuIconDrawable.SETTINGS);
            addAvatarMenuItem(menu, 6, 3, t("Pedir contenido"), MenuIconDrawable.SEARCH);
            if (prefs.getBoolean("account_is_admin", false)) {
                addAvatarMenuItem(menu, 5, 4, t("Gestión de cuentas"), MenuIconDrawable.ACCOUNTS);
                addAvatarMenuItem(menu, 7, 5, "Admin", MenuIconDrawable.SETTINGS);
            }
            addAvatarMenuItem(menu, 3, 5, t("Cerrar sesión"), MenuIconDrawable.LOGOUT);
            addAvatarMenuItem(menu, 4, 6, t("Salir"), MenuIconDrawable.EXIT);
            menu.setOnMenuItemClickListener(item -> {
                runAvatarMenuAction(item.getItemId());
                return true;
            });
            menu.show();
        });
        return chip;
    }

    void runAvatarMenuAction(int id) {
        if (id == 1) openProfileManager();
        else if (id == 2) showSettings();
        else if (id == 5) showAccountManagement();
        else if (id == 6) showContentRequestScreen();
        else if (id == 7) showDownloadManagement();
        else if (id == 3) logoutAccount();
        else if (id == 4) finishAndRemoveTask();
    }

    void showContentRequestScreen() {
        if (clientApiToken().isEmpty()) {
            showLoginScreen();
            return;
        }
        leaveStartupHomeWait();
        stopIncomingDownloadStatusPolling();
        if (!showingAdmin) adminReturnDetailId = showingDetail ? detailNodeId : "";
        showingAdmin = true;
        showingDownloadManagement = false;
        showingDetail = false;
        buildShell(t("Pedir contenido"));
        content.removeAllViews();

        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setPadding(d(20), d(14), d(20), d(28));
        screen.addView(label(t("Pedir contenido"), 26, Color.WHITE, true));
        TextView explanation = label(t("Toca un resultado para añadirlo a la petición. Puedes elegir la temporada de cada serie y enviar varios títulos juntos."),
                14, MUTED, false);
        LinearLayout.LayoutParams explanationParams = new LinearLayout.LayoutParams(-1, -2);
        explanationParams.topMargin = d(6);
        explanationParams.bottomMargin = d(14);
        screen.addView(explanation, explanationParams);

        LinearLayout sourcePicker = new LinearLayout(this);
        sourcePicker.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams sourcePickerParams = new LinearLayout.LayoutParams(-1, d(40));
        sourcePickerParams.bottomMargin = d(8);
        screen.addView(sourcePicker, sourcePickerParams);
        boolean[] searchEuskalEncodings = {false};
        Button tmdbSource = actionButton("TMDb", true);
        Button euskalSource = actionButton("Euskal Encodings", false);
        sourcePicker.addView(tmdbSource, new LinearLayout.LayoutParams(0, -1, 1));
        LinearLayout.LayoutParams euskalSourceParams = new LinearLayout.LayoutParams(0, -1, 1);
        euskalSourceParams.leftMargin = d(6);
        sourcePicker.addView(euskalSource, euskalSourceParams);
        Runnable updateSourcePicker = () -> {
            tmdbSource.setBackground(round(searchEuskalEncodings[0] ? PANEL : 0xFF5A4165, d(9)));
            euskalSource.setBackground(round(searchEuskalEncodings[0] ? 0xFF5A4165 : PANEL, d(9)));
        };

        EditText query = settingsField("", t("Título de película o serie"), false);
        screen.addView(query, new LinearLayout.LayoutParams(-1, d(48)));
        LinearLayout results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        ProgressBar searchProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleSmall);
        searchProgress.setVisibility(View.GONE);
        LinearLayout.LayoutParams searchProgressParams = new LinearLayout.LayoutParams(d(24), d(24));
        searchProgressParams.topMargin = d(8);
        screen.addView(searchProgress, searchProgressParams);
        LinearLayout.LayoutParams resultsParams = new LinearLayout.LayoutParams(-1, -2);
        resultsParams.topMargin = d(8);
        screen.addView(results, resultsParams);

        TextView queueHeading = label(t("Elementos en la petición") + " · 0", 17, Color.WHITE, true);
        LinearLayout.LayoutParams queueHeadingParams = new LinearLayout.LayoutParams(-1, -2);
        queueHeadingParams.topMargin = d(18);
        screen.addView(queueHeading, queueHeadingParams);
        LinearLayout queue = new LinearLayout(this);
        queue.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams queueParams = new LinearLayout.LayoutParams(-1, -2);
        queueParams.topMargin = d(8);
        screen.addView(queue, queueParams);
        Button submit = actionButton(t("Enviar solicitudes") + " · 0", true);
        submit.setEnabled(false);
        LinearLayout.LayoutParams submitParams = new LinearLayout.LayoutParams(-1, d(46));
        submitParams.topMargin = d(12);
        screen.addView(submit, submitParams);
        content.addView(screen, new LinearLayout.LayoutParams(-1, -2));
        if (isTelevision()) query.requestFocus();

        tmdbSource.setOnClickListener(v -> {
            if (!searchEuskalEncodings[0]) return;
            searchEuskalEncodings[0] = false;
            updateSourcePicker.run();
            explanation.setText(t("Toca un resultado para añadirlo a la petición. Puedes elegir la temporada de cada serie y enviar varios títulos juntos."));
            query.setText(query.getText().toString() + " ");
        });
        euskalSource.setOnClickListener(v -> {
            if (searchEuskalEncodings[0]) return;
            searchEuskalEncodings[0] = true;
            updateSourcePicker.run();
            explanation.setText(t("Toca un resultado para añadirlo a la petición."));
            query.setText(query.getText().toString() + " ");
        });

        ArrayList<JSONObject> requestItems = new ArrayList<>();
        JSONArray[] searchResults = {new JSONArray()};
        Runnable[] renderGrid = {null};
        Runnable[] renderQueue = {null};
        ContentRequestCandidateHandler addRequestItem = candidate -> {
            String source = candidate.optString("source", "tmdb");
            String type = candidate.optString("content_type", "movie");
            long tmdbId = candidate.optLong("tmdb_id");
            String externalUrl = candidate.optString("url", "");
            for (JSONObject item : requestItems) {
                boolean duplicate = "euskal_encodings".equals(source)
                        ? "euskal_encodings".equals(item.optString("source"))
                            && externalUrl.equals(item.optString("external_url"))
                        : !"euskal_encodings".equals(item.optString("source"))
                            && item.optString("content_type").equals(type)
                            && item.optLong("tmdb_id") == tmdbId;
                if (duplicate) {
                    Toast.makeText(this, t("Ese contenido ya está en la petición."), Toast.LENGTH_SHORT).show();
                    return;
                }
            }
            if (requestItems.size() >= 20) {
                Toast.makeText(this, t("Puedes añadir hasta 20 elementos."), Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                JSONObject queued = new JSONObject();
                queued.put("source", source);
                queued.put("content_type", type);
                if (tmdbId > 0) queued.put("tmdb_id", tmdbId);
                if ("euskal_encodings".equals(source)) {
                    queued.put("external_url", externalUrl);
                    queued.put("cover_url", candidate.optString("cover_url", ""));
                } else {
                    queued.put("poster_path", candidate.optString("poster_path", ""));
                }
                queued.put("title", candidate.optString("title", ""));
                queued.put("year", candidate.opt("year"));
                queued.put("season_number", -1);
                requestItems.add(queued);
            } catch (JSONException ignored) { return; }
            searchResults[0] = new JSONArray();
            query.setText("");
            renderGrid[0].run();
            renderQueue[0].run();
        };
        renderGrid[0] = () -> renderContentRequestGrid(results, searchResults[0],
                null, addRequestItem);
        renderQueue[0] = () -> {
            queue.removeAllViews();
            queueHeading.setText(t("Elementos en la petición") + " · " + requestItems.size());
            submit.setText(t("Enviar solicitudes") + " · " + requestItems.size());
            submit.setEnabled(!requestItems.isEmpty());
            for (int i = 0; i < requestItems.size(); i++) {
                JSONObject item = requestItems.get(i);
                LinearLayout row = new LinearLayout(this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(d(8), d(7), d(8), d(7));
                row.setBackground(round(PANEL, d(9)));
                ImageView poster = new ImageView(this);
                poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
                row.addView(poster, new LinearLayout.LayoutParams(d(48), d(68)));
                String coverUrl = "euskal_encodings".equals(item.optString("source"))
                        ? item.optString("cover_url", "")
                        : tmdbPosterUrl(item.optString("poster_path", ""));
                if (!coverUrl.isEmpty()) loadImage(coverUrl, poster, false);
                LinearLayout textBox = new LinearLayout(this);
                textBox.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams textBoxParams = new LinearLayout.LayoutParams(0, -2, 1);
                textBoxParams.leftMargin = d(10);
                row.addView(textBox, textBoxParams);
                textBox.addView(labelRaw(item.optString("title", ""), 14, Color.WHITE, true));
                String subtitle = "euskal_encodings".equals(item.optString("source"))
                        ? "Euskal Encodings"
                        : ("movie".equals(item.optString("content_type"))
                            ? t("Película") : t("Serie"));
                textBox.addView(label(subtitle, 12, MUTED, false));
                if ("tv".equals(item.optString("content_type"))) {
                    int season = item.optInt("season_number", -1);
                    String seasonLabel = season > 0 ? t("Temporada") + " " + season : t("Serie completa");
                    Button seasonButton = actionButton(seasonLabel, false);
                    LinearLayout.LayoutParams seasonButtonParams = new LinearLayout.LayoutParams(-2, d(34));
                    seasonButtonParams.topMargin = d(4);
                    textBox.addView(seasonButton, seasonButtonParams);
                    seasonButton.setOnClickListener(v -> chooseContentRequestSeason(item, renderQueue[0]));
                }
                Button remove = actionButton(t("Quitar"), false);
                row.addView(remove, new LinearLayout.LayoutParams(-2, d(38)));
                remove.setOnClickListener(v -> {
                    requestItems.remove(item);
                    renderQueue[0].run();
                });
                LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
                rowParams.bottomMargin = d(6);
                queue.addView(row, rowParams);
            }
        };

        submit.setOnClickListener(v -> {
            if (requestItems.isEmpty()) return;
            JSONObject payload = new JSONObject();
            try {
                payload.put("request_type", "new_content");
                JSONArray items = new JSONArray();
                for (JSONObject item : requestItems) {
                    JSONObject entry = new JSONObject();
                    String source = item.optString("source", "tmdb");
                    entry.put("source", source);
                    entry.put("content_type", item.optString("content_type"));
                    if ("euskal_encodings".equals(source)) {
                        entry.put("external_url", item.optString("external_url"));
                        entry.put("title", item.optString("title"));
                        if (!item.isNull("year")) entry.put("year", item.optInt("year"));
                        entry.put("cover_url", item.optString("cover_url", ""));
                    } else {
                        entry.put("tmdb_id", item.optLong("tmdb_id"));
                        int season = item.optInt("season_number", -1);
                        if (season > 0) entry.put("season_number", season);
                    }
                    items.put(entry);
                }
                payload.put("items", items);
            } catch (JSONException ignored) { return; }
            submit.setEnabled(false);
            submit.setText(t("Enviando solicitudes…"));
            io.execute(() -> {
                try {
                    postJson("/api/v1/content-requests", payload);
                    runOnUiThread(() -> {
                        Toast.makeText(this, t("Solicitud enviada a administración."), Toast.LENGTH_LONG).show();
                        requestItems.clear();
                        renderGrid[0].run();
                        renderQueue[0].run();
                        query.setText("");
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        submit.setEnabled(!requestItems.isEmpty());
                        submit.setText(t("Enviar solicitudes") + " · " + requestItems.size());
                        Toast.makeText(this, t("No se pudo enviar la solicitud: ") + e.getMessage(),
                                Toast.LENGTH_LONG).show();
                    });
                }
            });
        });

        query.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable editable) {
                if (contentRequestSearchTask != null)
                    contentRequestSearchHandler.removeCallbacks(contentRequestSearchTask);
                String searchTerm = editable.toString().trim();
                searchResults[0] = new JSONArray();
                results.removeAllViews();
                searchProgress.setVisibility(View.GONE);
                if (searchTerm.length() < 2) return;
                contentRequestSearchTask = () -> {
                    final boolean useEuskalEncodings = searchEuskalEncodings[0];
                    searchProgress.setVisibility(View.VISIBLE);
                    io.execute(() -> {
                    try {
                        String searchPath = useEuskalEncodings
                                ? "/api/v1/content-requests/euskal-encodings/search?q="
                                : "/api/v1/content-requests/search?q=";
                        JSONArray found = getJson(searchPath + enc(searchTerm))
                                .optJSONArray("results");
                        runOnUiThread(() -> {
                            if (!showingAdmin || results.getParent() == null
                                    || !searchTerm.equals(query.getText().toString().trim())
                                    || useEuskalEncodings != searchEuskalEncodings[0]) return;
                            searchProgress.setVisibility(View.GONE);
                            if (found == null || found.length() == 0) {
                                results.removeAllViews();
                                results.addView(label(t("No se encontraron resultados."), 13, MUTED, false));
                                return;
                            }
                            searchResults[0] = found;
                            if (useEuskalEncodings) {
                                renderEuskalEncodingsGrid(results, found, addRequestItem);
                            } else {
                                renderGrid[0].run();
                            }
                        });
                    } catch (Exception e) {
                        runOnUiThread(() -> {
                            if (!showingAdmin || results.getParent() == null
                                    || !searchTerm.equals(query.getText().toString().trim())
                                    || useEuskalEncodings != searchEuskalEncodings[0]) return;
                            searchProgress.setVisibility(View.GONE);
                            results.removeAllViews();
                            String provider = useEuskalEncodings
                                    ? "Euskal Encodings: " : t("No se pudo buscar en TMDb: ");
                            results.addView(label(provider + e.getMessage(),
                                    13, MUTED, false));
                        });
                    }
                    });
                };
                contentRequestSearchHandler.postDelayed(contentRequestSearchTask, 350L);
            }
        });
    }

    interface ContentRequestCandidateHandler { void onSelected(JSONObject candidate); }

    String tmdbPosterUrl(String posterPath) {
        if (posterPath == null || posterPath.trim().isEmpty() || "null".equalsIgnoreCase(posterPath)) return "";
        if (posterPath.startsWith("http")) return posterPath;
        return "https://image.tmdb.org/t/p/w342" + (posterPath.startsWith("/") ? posterPath : "/" + posterPath);
    }

    void renderEuskalEncodingsGrid(LinearLayout results, JSONArray candidates,
                                  ContentRequestCandidateHandler handler) {
        results.removeAllViews();
        int columns = Math.max(2, Math.min(5,
                (getResources().getDisplayMetrics().widthPixels - d(48)) / d(158)));
        LinearLayout gridRow = null;
        int inRow = 0;
        for (int i = 0; i < candidates.length(); i++) {
            JSONObject candidate = candidates.optJSONObject(i);
            if (candidate == null) continue;
            if (gridRow == null || inRow == columns) {
                gridRow = new LinearLayout(this);
                gridRow.setGravity(Gravity.TOP);
                LinearLayout.LayoutParams gridRowParams = new LinearLayout.LayoutParams(-1, -2);
                gridRowParams.topMargin = d(8);
                results.addView(gridRow, gridRowParams);
                inRow = 0;
            }
            LinearLayout tile = new LinearLayout(this);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setPadding(d(5), d(5), d(5), d(7));
            tile.setFocusable(true);
            tile.setClickable(true);
            tile.setBackground(round(PANEL, d(10)));
            ImageView poster = new ImageView(this);
            poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
            poster.setBackground(round(0xFF30273B, d(8)));
            tile.addView(poster, new LinearLayout.LayoutParams(-1, d(174)));
            String coverUrl = candidate.optString("cover_url", "");
            if (!coverUrl.isEmpty()) loadImage(coverUrl, poster, false);
            else {
                poster.setImageResource(R.drawable.ic_poster_placeholder);
                poster.setScaleType(ImageView.ScaleType.FIT_CENTER);
            }
            TextView name = labelRaw(candidate.optString("title", ""), 13, Color.WHITE, true);
            name.setMaxLines(2);
            LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(-1, -2);
            nameParams.topMargin = d(6);
            tile.addView(name, nameParams);
            String year = candidate.isNull("year") ? "" : candidate.optString("year");
            tile.addView(label(t("Película") + (year.isEmpty() ? "" : " · " + year),
                    11, MUTED, false));
            tile.setOnClickListener(v -> handler.onSelected(candidate));
            applyTvFocusStyle(tile, false);
            LinearLayout.LayoutParams tileParams = new LinearLayout.LayoutParams(0, -2, 1);
            tileParams.setMargins(d(3), 0, d(3), d(5));
            gridRow.addView(tile, tileParams);
            inRow++;
        }
        if (gridRow != null) {
            while (inRow++ < columns) gridRow.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        }
    }

    void renderContentRequestGrid(LinearLayout results, JSONArray candidates, JSONObject selected,
                                  ContentRequestCandidateHandler handler) {
        results.removeAllViews();
        int columns = Math.max(2, Math.min(5,
                (getResources().getDisplayMetrics().widthPixels - d(48)) / d(158)));
        LinearLayout gridRow = null;
        int inRow = 0;
        for (int i = 0; i < candidates.length(); i++) {
            JSONObject candidate = candidates.optJSONObject(i);
            if (candidate == null) continue;
            if (gridRow == null || inRow == columns) {
                gridRow = new LinearLayout(this);
                gridRow.setGravity(Gravity.TOP);
                LinearLayout.LayoutParams gridRowParams = new LinearLayout.LayoutParams(-1, -2);
                gridRowParams.topMargin = d(8);
                results.addView(gridRow, gridRowParams);
                inRow = 0;
            }
            LinearLayout tile = new LinearLayout(this);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setPadding(d(5), d(5), d(5), d(7));
            tile.setFocusable(true);
            tile.setClickable(true);
            String tag = candidate.optString("content_type") + ":" + candidate.optLong("tmdb_id");
            String selectedTag = selected == null ? "" : selected.optString("content_type")
                    + ":" + selected.optLong("tmdb_id");
            GradientDrawable tileBackground = round(tag.equals(selectedTag) ? 0xFF393147 : PANEL, d(10));
            if (tag.equals(selectedTag)) tileBackground.setStroke(d(2), 0xFFFFC857);
            tile.setBackground(tileBackground);
            ImageView poster = new ImageView(this);
            poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
            poster.setBackground(round(PANEL, d(8)));
            tile.addView(poster, new LinearLayout.LayoutParams(-1, d(174)));
            loadImage(tmdbPosterUrl(candidate.optString("poster_path", "")), poster, false);
            TextView name = labelRaw(candidate.optString("title", ""), 13, Color.WHITE, true);
            name.setMaxLines(2);
            LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(-1, -2);
            nameParams.topMargin = d(6);
            tile.addView(name, nameParams);
            String type = "movie".equals(candidate.optString("content_type")) ? t("Película") : t("Serie");
            String year = candidate.isNull("year") ? "" : candidate.optString("year");
            tile.addView(label(type + (year.isEmpty() ? "" : " · " + year), 11, MUTED, false));
            tile.setOnClickListener(v -> handler.onSelected(candidate));
            applyTvFocusStyle(tile, false);
            LinearLayout.LayoutParams tileParams = new LinearLayout.LayoutParams(0, -2, 1);
            tileParams.setMargins(d(3), 0, d(3), d(5));
            gridRow.addView(tile, tileParams);
            inRow++;
        }
        if (gridRow != null) {
            while (inRow++ < columns) gridRow.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        }
    }

    void chooseContentRequestSeason(JSONObject item, Runnable rerenderQueue) {
        String type = item.optString("content_type", "");
        long tmdbId = item.optLong("tmdb_id");
        if (!"tv".equals(type) || tmdbId <= 0) return;
        io.execute(() -> {
            try {
                JSONObject details = getJson("/api/v1/content-requests/tmdb/" + type + "/" + tmdbId);
                runOnUiThread(() -> {
                    JSONArray seasons = details.optJSONArray("seasons");
                    int count = seasons == null ? 0 : seasons.length();
                    String[] labels = new String[count + 1];
                    int[] numbers = new int[count + 1];
                    labels[0] = t("Serie completa");
                    numbers[0] = -1;
                    for (int i = 0; i < count; i++) {
                        JSONObject season = seasons.optJSONObject(i);
                        int number = season == null ? i + 1 : season.optInt("season_number", i + 1);
                        int episodes = season == null ? 0 : season.optInt("episode_count");
                        labels[i + 1] = t("Temporada") + " " + number
                                + (episodes > 0 ? " · " + episodes + " "
                                + t(episodes == 1 ? "capítulo" : "capítulos") : "");
                        numbers[i + 1] = number;
                    }
                    new AlertDialog.Builder(this).setTitle(t("Selecciona una temporada"))
                            .setItems(labels, (dialog, which) -> {
                                try {
                                    item.put("season_number", numbers[which]);
                                    rerenderQueue.run();
                                } catch (JSONException ignored) { }
                            }).show();
                });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this,
                        t("No se pudo cargar la selección: ") + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        });
    }

    void addAvatarMenuItem(PopupMenu menu, int id, int order, String title, int iconKind) {
        int iconSize = d(20);
        MenuIconDrawable icon = new MenuIconDrawable(iconSize, iconKind);
        icon.setBounds(0, 0, iconSize, iconSize);
        SpannableString itemTitle = new SpannableString("\uFFFC  " + title);
        itemTitle.setSpan(new ImageSpan(icon, ImageSpan.ALIGN_BOTTOM), 0, 1,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        menu.getMenu().add(android.view.Menu.NONE, id, order, itemTitle);
    }

    static class MenuIconDrawable extends Drawable {
        static final int PROFILE = 1;
        static final int SETTINGS = 2;
        static final int SEARCH = 6;
        static final int ACCOUNTS = 3;
        static final int LOGOUT = 4;
        static final int EXIT = 5;
        final int kind;
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        MenuIconDrawable(int size, int kind) {
            this.kind = kind;
            paint.setColor(Color.WHITE);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1.5f, size * 0.085f));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override public void draw(Canvas canvas) {
            android.graphics.Rect bounds = getBounds();
            float left = bounds.left;
            float top = bounds.top;
            float size = Math.min(bounds.width(), bounds.height());
            float cx = left + size / 2f;
            float cy = top + size / 2f;
            float unit = size / 100f;
            canvas.save();
            canvas.translate(left, top);
            canvas.scale(unit, unit);
            if (kind == PROFILE) {
                canvas.drawCircle(50, 31, 14, paint);
                Path shoulders = new Path();
                shoulders.moveTo(19, 88);
                shoulders.cubicTo(22, 65, 37, 59, 50, 59);
                shoulders.cubicTo(64, 59, 78, 66, 81, 88);
                canvas.drawPath(shoulders, paint);
            } else if (kind == SETTINGS) {
                canvas.drawCircle(50, 50, 27, paint);
                canvas.drawCircle(50, 50, 10, paint);
                for (int i = 0; i < 8; i++) {
                    double angle = Math.PI * i / 4d;
                    float x1 = 50 + (float) Math.cos(angle) * 31;
                    float y1 = 50 + (float) Math.sin(angle) * 31;
                    float x2 = 50 + (float) Math.cos(angle) * 40;
                    float y2 = 50 + (float) Math.sin(angle) * 40;
                    canvas.drawLine(x1, y1, x2, y2, paint);
                }
            } else if (kind == SEARCH) {
                canvas.drawCircle(43, 43, 24, paint);
                canvas.drawLine(61, 61, 87, 87, paint);
            } else if (kind == ACCOUNTS) {
                canvas.drawCircle(36, 32, 11, paint);
                canvas.drawCircle(67, 35, 9, paint);
                Path group = new Path();
                group.moveTo(12, 84);
                group.cubicTo(15, 64, 26, 57, 38, 57);
                group.cubicTo(52, 57, 60, 67, 61, 84);
                group.moveTo(58, 62);
                group.cubicTo(75, 57, 88, 67, 89, 82);
                canvas.drawPath(group, paint);
            } else if (kind == LOGOUT) {
                canvas.drawLine(57, 13, 30, 13, paint);
                canvas.drawLine(30, 13, 30, 87, paint);
                canvas.drawLine(30, 87, 57, 87, paint);
                canvas.drawLine(44, 50, 91, 50, paint);
                canvas.drawLine(91, 50, 74, 33, paint);
                canvas.drawLine(91, 50, 74, 67, paint);
            } else {
                canvas.drawLine(23, 23, 77, 77, paint);
                canvas.drawLine(77, 23, 23, 77, paint);
            }
            canvas.restore();
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(android.graphics.ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
            invalidateSelf();
        }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    void logoutAccount() {
        String token = clientApiToken();
        String base = server;
        if (!token.isEmpty()) {
            io.execute(() -> {
                HttpURLConnection connection = null;
                try {
                    connection = (HttpURLConnection) new URL(base + "/api/v1/auth/logout").openConnection();
                    connection.setRequestMethod("POST");
                    connection.setConnectTimeout(7000);
                    connection.setReadTimeout(7000);
                    connection.setRequestProperty("Authorization", "Bearer " + token);
                    connection.getResponseCode();
                } catch (Exception ignored) { }
                finally { if (connection != null) connection.disconnect(); }
            });
        }
        prefs.edit().remove("client_api_token_enc").remove("client_api_token")
                .remove("client_device_id").remove("account_email").remove("account_is_admin")
                .remove("profile_sync_token").apply();
        try {
            KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
            keyStore.load(null);
            if (keyStore.containsAlias(CLIENT_TOKEN_ALIAS)) keyStore.deleteEntry(CLIENT_TOKEN_ALIAS);
        } catch (Exception ignored) { }
        clearLocalProfilesForAccountSwitch();
        clearCatalogCache();
        movies.clear();
        series.clear();
        homeCatalog.clear();
        mostViewedCatalog.clear();
        catalogSnapshotLoaded = false;
        catalogVersion = "";
        showingDetail = false;
        showingProfiles = false;
        profileEditorVisible = false;
        metadataEditorMode = false;
        libraryMode = false;
        startupPrefetchPending = false;
        startupPrefetchReady = false;
        startupPrefetchStarted = false;
        startupHomeAwaiting = false;
        showingAdmin = false;
        showLoginScreen();
        Toast.makeText(this, t("Has cerrado sesión."), Toast.LENGTH_LONG).show();
    }

    void refreshProfileChip() {
        if (profileButton == null || !(profileButton.getParent() instanceof ViewGroup)) return;
        ViewGroup parent = (ViewGroup) profileButton.getParent();
        int index = parent.indexOfChild(profileButton);
        ViewGroup.LayoutParams params = profileButton.getLayoutParams();
        parent.removeView(profileButton);
        profileButton = buildProfileChip();
        parent.addView(profileButton, index, params);
    }

    void openProfileManager() {
        if (clientApiToken().isEmpty()) {
            Toast.makeText(this, t("Inicia sesión con una cuenta aprobada para crear un perfil."), Toast.LENGTH_LONG).show();
            showSettings();
            return;
        }
        showingProfiles = true;
        profileEditorVisible = false;
        buildShell("Perfiles");
        if (readProfiles().isEmpty()) showLoading(t("Cargando perfiles…"));
        lastProfileSyncMs = 0L;
        synchronizeProfilesFromServer(true);
        renderProfileManager();
    }

    void renderProfileManager() {
        if (content == null) return;
        content.removeAllViews();
        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(d(28), d(18), d(28), d(30));
        scroll.addView(body);
        content.addView(scroll, new LinearLayout.LayoutParams(-1, -1));
        Button back = actionButton("‹  " + t("Atrás"), false);
        LinearLayout.LayoutParams backParams = new LinearLayout.LayoutParams(-2, d(44));
        backParams.bottomMargin = d(12);
        body.addView(back, backParams);
        back.setOnClickListener(v -> onBackPressed());
        body.addView(label(t("¿Quién está viendo?"), 26, Color.WHITE, true));
        if (profileSyncRunning) {
            LinearLayout loading = new LinearLayout(this);
            loading.setGravity(Gravity.CENTER_VERTICAL);
            ProgressBar progress = new ProgressBar(this);
            loading.addView(progress, new LinearLayout.LayoutParams(d(20), d(20)));
            TextView loadingLabel = label(t("Sincronizando perfiles…"), 12, MUTED, false);
            LinearLayout.LayoutParams loadingTextParams = new LinearLayout.LayoutParams(-2, -2);
            loadingTextParams.leftMargin = d(9);
            loading.addView(loadingLabel, loadingTextParams);
            LinearLayout.LayoutParams loadingParams = new LinearLayout.LayoutParams(-1, -2);
            loadingParams.topMargin = d(8);
            body.addView(loading, loadingParams);
        }
        TextView hint = label(t("Cada perfil conserva su lista y su progreso de reproducción."), 14, MUTED, false);
        hint.setPadding(0, d(6), 0, d(18));
        body.addView(hint);
        List<JSONObject> profiles = readProfiles();
        for (JSONObject profile : profiles) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(d(12), d(10), d(12), d(10));
            boolean kid = profile.optBoolean("is_kid", false);
            row.setBackground(kid
                    ? gradientRound(new int[]{0xFF17496B, 0xFF593779}, d(16))
                    : round(PANEL, d(12)));
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
            rowParams.bottomMargin = d(10);
            body.addView(row, rowParams);
            String id = profile.optString("id");
            String name = profile.optString("name", "Perfil");
            FrameLayout avatar = profileAvatarView(profile.optString("avatar", "generic:0"), d(58), name, false);
            row.addView(avatar, new LinearLayout.LayoutParams(d(58), d(58)));
            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            info.setGravity(Gravity.CENTER_VERTICAL);
            info.setPadding(d(12), 0, d(10), 0);
            row.addView(info, new LinearLayout.LayoutParams(0, -1, 1));
            info.addView(label(name, 17, Color.WHITE, true));
            if (id.equals(activeProfileId())) info.addView(label(t("Perfil actual"), 12, 0xFFFF777D, false));
            if (kid) info.addView(label(t("Perfil infantil · filtro por género"), 11, 0xFF9EF4E2, true));
            Button use = actionButton(t("Usar"), true);
            row.addView(use, new LinearLayout.LayoutParams(-2, d(42)));
            use.setOnClickListener(v -> selectProfile(id));
            Button edit = actionButton("✎", false);
            LinearLayout.LayoutParams editParams = new LinearLayout.LayoutParams(d(44), d(42));
            editParams.leftMargin = d(8);
            row.addView(edit, editParams);
            edit.setContentDescription(t("Editar perfil") + " " + name);
            edit.setOnClickListener(v -> showProfileEditor(profile));
            row.setFocusable(true);
            applyTvFocusStyle(row, true);
            row.setOnClickListener(v -> selectProfile(id));
        }
        Button add = actionButton(t("Añadir perfil"), profiles.isEmpty());
        LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(-2, d(48));
        addParams.topMargin = d(8);
        body.addView(add, addParams);
        add.setOnClickListener(v -> showProfileEditor(null));
    }

    void selectProfile(String id) {
        prefs.edit().putString("active_profile", id).apply();
        syncActiveProfileToServer(id);
        lastProfileSyncMs = 0L;
        showingProfiles = false;
        profileEditorVisible = false;
        loadHome();
        synchronizeProfilesFromServer(false);
    }

    void showProfileEditor(JSONObject existing) {
        profileEditorVisible = true;
        editingProfileId = existing == null ? "" : existing.optString("id", "");
        selectedProfileAvatar = existing == null ? "generic:0" : existing.optString("avatar", "generic:0");
        content.removeAllViews();
        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(d(28), d(16), d(28), d(28));
        scroll.addView(body);
        content.addView(scroll, new LinearLayout.LayoutParams(-1, -1));
        Button back = actionButton("‹  " + t("Atrás"), false);
        LinearLayout.LayoutParams backParams = new LinearLayout.LayoutParams(-2, d(42));
        backParams.bottomMargin = d(6);
        body.addView(back, backParams);
        back.setOnClickListener(v -> onBackPressed());
        body.addView(label(existing == null ? t("Crear perfil") : t("Editar perfil"), 25, Color.WHITE, true));
        LinearLayout buttons = new LinearLayout(this);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams buttonsParams = new LinearLayout.LayoutParams(-1, -2);
        buttonsParams.topMargin = d(8);
        buttonsParams.bottomMargin = d(8);
        body.addView(buttons, buttonsParams);
        Button save = actionButton(t("Guardar perfil"), true);
        buttons.addView(save, new LinearLayout.LayoutParams(0, d(48), 1));
        Button cancel = actionButton(t("Cancelar"), false);
        LinearLayout.LayoutParams cancelParams = new LinearLayout.LayoutParams(0, d(48), 1);
        cancelParams.leftMargin = d(8);
        buttons.addView(cancel, cancelParams);
        cancel.setOnClickListener(v -> onBackPressed());
        if (existing != null) {
            Button delete = actionButton(t("Eliminar"), false);
            LinearLayout.LayoutParams deleteParams = new LinearLayout.LayoutParams(0, d(48), 1);
            deleteParams.leftMargin = d(8);
            buttons.addView(delete, deleteParams);
            delete.setOnClickListener(v -> confirmDeleteProfile(existing));
        }
        TextView nameLabel = label(t("Nombre"), 14, MUTED, true);
        nameLabel.setPadding(0, d(18), 0, d(7));
        body.addView(nameLabel);
        EditText name = metadataField(existing == null ? "" : existing.optString("name", ""), t("Nombre del perfil"), false);
        name.setSingleLine(true);
        body.addView(name, new LinearLayout.LayoutParams(-1, d(50)));
        LinearLayout kidPanel = new LinearLayout(this);
        kidPanel.setOrientation(LinearLayout.VERTICAL);
        kidPanel.setPadding(d(14), d(7), d(14), d(10));
        kidPanel.setBackground(gradientRound(new int[]{0xFF243F66, 0xFF56366F}, d(16)));
        LinearLayout.LayoutParams kidPanelParams = new LinearLayout.LayoutParams(-1, -2);
        kidPanelParams.topMargin = d(16);
        body.addView(kidPanel, kidPanelParams);
        CheckBox kidToggle = new CheckBox(this);
        kidToggle.setText(t("Perfil infantil"));
        kidToggle.setTextColor(Color.WHITE);
        kidToggle.setTextSize(16);
        kidToggle.setTypeface(activeProfileTypeface(true));
        if (Build.VERSION.SDK_INT >= 21) kidToggle.setButtonTintList(
                android.content.res.ColorStateList.valueOf(0xFFFFD166));
        kidToggle.setChecked(existing != null && existing.optBoolean("is_kid", false));
        save.setOnClickListener(v -> saveProfile(existing, name.getText().toString(), kidToggle.isChecked()));
        kidPanel.addView(kidToggle, new LinearLayout.LayoutParams(-1, d(48)));
        TextView kidDescription = label(t("Oculta títulos de Guerra, Crimen, Drama, Terror y Western, salvo los que también incluyan Familia."),
                12, 0xFFE5E7FF, false);
        kidDescription.setPadding(d(4), 0, d(4), d(4));
        kidPanel.addView(kidDescription);
        TextView avatarLabel = label(t("Elige un avatar"), 14, MUTED, true);
        avatarLabel.setPadding(0, d(20), 0, d(10));
        body.addView(avatarLabel);
        List<JSONObject> options = profileAvatarOptions();
        List<View> cells = new ArrayList<>();
        EditText avatarSearch = metadataField("", t("Buscar entre los pósteres"), false);
        avatarSearch.setSingleLine(true);
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(-1, d(48));
        searchParams.bottomMargin = d(12);
        body.addView(avatarSearch, searchParams);
        LinearLayout avatarGrid = new LinearLayout(this);
        avatarGrid.setOrientation(LinearLayout.VERTICAL);
        avatarGrid.setClipChildren(false);
        body.addView(avatarGrid, new LinearLayout.LayoutParams(-1, -2));
        renderAvatarGrid(avatarGrid, options, cells, "");
        avatarSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                renderAvatarGrid(avatarGrid, options, cells, s.toString());
            }
            @Override public void afterTextChanged(Editable s) { }
        });
        io.execute(() -> {
            try {
                JSONArray remote = getArray("/api/v1/profile-avatars");
                runOnUiThread(() -> {
                    if (avatarGrid.getParent() == null || !profileEditorVisible) return;
                    Set<String> known = new HashSet<>();
                    for (JSONObject option : options) known.add(option.optString("avatar", ""));
                    for (int i = 0; i < remote.length(); i++) {
                        JSONObject option = remote.optJSONObject(i);
                        if (option != null && known.add(option.optString("avatar", ""))) options.add(option);
                    }
                    renderAvatarGrid(avatarGrid, options, cells, avatarSearch.getText().toString());
                });
            } catch (Exception ignored) { }
        });
    }

    void renderAvatarGrid(LinearLayout grid, List<JSONObject> options, List<View> cells, String query) {
        grid.removeAllViews();
        cells.clear();
        String needle = query == null ? "" : query.trim().toLowerCase(java.util.Locale.ROOT);
        List<JSONObject> matches = new ArrayList<>();
        for (JSONObject option : options) {
            String title = option.optString("title", "").toLowerCase(java.util.Locale.ROOT);
            if (needle.isEmpty() || title.contains(needle)) matches.add(option);
        }
        int columns = isTelevision() ? Math.max(6, Math.min(10,
                getResources().getDisplayMetrics().widthPixels / d(122)))
                : (getResources().getDisplayMetrics().widthPixels / getResources().getDisplayMetrics().density > 850 ? 5 : 4);
        int cellHeight = d(isTelevision() ? 142 : 112);
        int imageSize = d(isTelevision() ? 94 : 62);
        for (int r = 0; r * columns < matches.size(); r++) {
            LinearLayout line = new LinearLayout(this);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setClipChildren(false);
            grid.addView(line, new LinearLayout.LayoutParams(-1, cellHeight));
            for (int c = 0; c < columns; c++) {
                int index = r * columns + c;
                if (index >= matches.size()) break;
                JSONObject option = matches.get(index);
                String avatar = option.optString("avatar", "generic:0");
                LinearLayout cell = new LinearLayout(this);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER);
                cell.setPadding(d(4), d(4), d(4), d(4));
                cell.setBackground(round(avatar.equals(selectedProfileAvatar) ? 0xB9472732 : 0x33242A38, d(12)));
                cell.setFocusable(true);
                cell.setClickable(true);
                cell.setTag(avatar);
                applyTvFocusStyle(cell, false);
                FrameLayout picture = profileAvatarView(avatar, imageSize,
                        option.optString("title", "Avatar"), false);
                LinearLayout.LayoutParams pictureParams = new LinearLayout.LayoutParams(imageSize, imageSize);
                pictureParams.bottomMargin = d(4);
                cell.addView(picture, pictureParams);
                TextView title = label(option.optString("title", "Avatar"), isTelevision() ? 11 : 10,
                        Color.WHITE, false);
                title.setGravity(Gravity.CENTER);
                title.setMaxLines(2);
                cell.addView(title, new LinearLayout.LayoutParams(-1, d(isTelevision() ? 34 : 30)));
                cells.add(cell);
                line.addView(cell, new LinearLayout.LayoutParams(0, -1, 1));
                cell.setOnClickListener(v -> {
                    selectedProfileAvatar = avatar;
                    for (View entry : cells) {
                        String value = String.valueOf(entry.getTag());
                        entry.setBackground(round(value.equals(selectedProfileAvatar)
                                ? 0xB9472732 : 0x33242A38, d(12)));
                    }
                });
            }
        }
        if (matches.isEmpty()) {
            TextView empty = label("No se encontraron pósteres.", 13, MUTED, false);
            empty.setPadding(d(8), d(16), d(8), d(16));
            grid.addView(empty);
        }
    }

    void saveProfile(JSONObject existing, String rawName, boolean isKid) {
        if (clientApiToken().isEmpty()) {
            Toast.makeText(this, t("Inicia sesión con una cuenta aprobada para crear un perfil."), Toast.LENGTH_LONG).show();
            showSettings();
            return;
        }
        String name = rawName == null ? "" : rawName.trim();
        if (name.isEmpty()) {
            Toast.makeText(this, t("Escribe un nombre para el perfil."), Toast.LENGTH_SHORT).show();
            return;
        }
        boolean first = readProfiles().isEmpty();
        String id = existing == null ? UUID.randomUUID().toString() : existing.optString("id");
        JSONObject profile = new JSONObject();
        try {
            profile.put("id", id);
            profile.put("name", name);
            profile.put("avatar", selectedProfileAvatar);
            profile.put("is_kid", isKid);
        } catch (JSONException ignored) { }
        List<JSONObject> profiles = readProfiles();
        boolean replaced = false;
        for (int i = 0; i < profiles.size(); i++) {
            if (id.equals(profiles.get(i).optString("id"))) {
                profiles.set(i, profile);
                replaced = true;
                break;
            }
        }
        if (!replaced) profiles.add(profile);
        saveProfiles(profiles);
        prefs.edit().putBoolean(profileMetadataDirtyKey(id), true).apply();
        if (first) {
            migrateLegacyProfileData(id);
            prefs.edit().putString("active_profile", id).apply();
            if (collectProfileState(id).keys().hasNext()) {
                prefs.edit().putBoolean(profileStateDirtyKey(id), true).apply();
            }
        }
        uploadProfileToServer(profile);
        profileEditorVisible = false;
        if (first) {
            showingProfiles = false;
            loadHome();
        } else if (id.equals(activeProfileId())) {
            buildShell("Perfiles");
            renderProfileManager();
        } else renderProfileManager();
    }

    void migrateLegacyProfileData(String profileId) {
        SharedPreferences.Editor editor = prefs.edit();
        Map<String, ?> all = prefs.getAll();
        for (Map.Entry<String, ?> entry : all.entrySet()) {
            String key = entry.getKey();
            String target = null;
            for (String type : new String[]{"watch", "seen", "fav"}) {
                String prefix = type + ":";
                if (key.startsWith(prefix)) target = "p:" + profileId + ":" + key;
            }
            if (target != null) {
                Object value = entry.getValue();
                if (value instanceof String) editor.putString(target, (String) value);
                else if (value instanceof Boolean) editor.putBoolean(target, (Boolean) value);
                else if (value instanceof Integer) editor.putInt(target, (Integer) value);
                editor.remove(key);
            }
        }
        editor.apply();
    }

    void backFromProfileEditor() {
        profileEditorVisible = false;
        if (readProfiles().isEmpty()) {
            Toast.makeText(this, t("Crea un perfil para continuar."), Toast.LENGTH_SHORT).show();
            renderProfileManager();
        } else renderProfileManager();
    }

    void confirmDeleteProfile(JSONObject profile) {
        String id = profile.optString("id");
        new AlertDialog.Builder(this).setTitle(t("Eliminar perfil"))
                .setMessage(t("Se eliminará el perfil de este dispositivo."))
                .setNegativeButton(t("Cancelar"), null)
                .setPositiveButton(t("Eliminar"), (dialog, which) -> {
                    List<JSONObject> profiles = readProfiles();
                    List<JSONObject> kept = new ArrayList<>();
                    for (JSONObject value : profiles) if (!id.equals(value.optString("id"))) kept.add(value);
                    saveProfiles(kept);
                    boolean wasActive = id.equals(activeProfileId());
                    Set<String> deleted = deletedProfileIds();
                    deleted.add(id);
                    prefs.edit().putStringSet("profile_deleted_ids", deleted).apply();
                    cleanupProfileLocalData(id);
                    deleteProfileFromServer(id);
                    if (wasActive) {
                        if (kept.isEmpty()) prefs.edit().remove("active_profile").apply();
                        else prefs.edit().putString("active_profile", kept.get(0).optString("id")).apply();
                    }
                    profileEditorVisible = false;
                    renderProfileManager();
                }).show();
    }

    void fetchHomeFromServer() {
        final boolean hadSnapshot = catalogSnapshotLoaded;
        io.execute(() -> {
            try {
                java.util.concurrent.Future<JSONArray> movieFuture = io.submit(
                        () -> getArray("/api/v1/catalog?library=movies"));
                java.util.concurrent.Future<JSONArray> seriesFuture = io.submit(
                        () -> getArray("/api/v1/catalog?library=series"));
                java.util.concurrent.Future<JSONArray> homeFuture = io.submit(
                        () -> getArray("/api/v1/catalog/home"));
                JSONArray m = movieFuture.get();
                JSONArray s = seriesFuture.get();
                List<JSONObject> movieList = toList(m);
                List<JSONObject> seriesList = toList(s);
                List<JSONObject> homeCatalogList;
                try { homeCatalogList = toList(homeFuture.get()); }
                catch (Exception ignored) { homeCatalogList = rootPlayableItems(movieList, seriesList); }
                final List<JSONObject> resolvedHomeCatalog = homeCatalogList;
                final List<JSONObject> resolvedMostViewed = mostViewedNodes(homeCatalogList);
                sortNewestFirst(movieList);
                sortNewestFirst(seriesList);
                runOnUiThread(() -> {
                    movies = movieList;
                    series = seriesList;
                    homeCatalog = resolvedHomeCatalog;
                    mostViewedCatalog = resolvedMostViewed;
                    catalogSnapshotLoaded = true;
                    putCatalogList("movies", null, movieList);
                    putCatalogList("series", null, seriesList);
                    writeCatalogDisk("home", resolvedHomeCatalog);
                    catalogVersion = "";
                    lastCatalogVersionCheckMs = System.currentTimeMillis();
                    if (!hadSnapshot && !showingAdmin && !showingDetail && !showingProfiles && !libraryMode
                            && "home".equals(selectedSection)) renderHome();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (!catalogSnapshotLoaded && !showingAdmin && !showingDetail
                            && !showingProfiles && !libraryMode && "home".equals(selectedSection))
                        renderError(e.getMessage());
                });
            }
        });
    }

    List<JSONObject> toList(JSONArray array) {
        List<JSONObject> result = new ArrayList<>();
        if (array == null) return result;
        for (int i = 0; i < array.length(); i++) {
            JSONObject value = array.optJSONObject(i);
            if (value != null) result.add(value);
        }
        return result;
    }

    List<JSONObject> rootPlayableItems(List<JSONObject> movieNodes, List<JSONObject> seriesNodes) {
        List<JSONObject> result = new ArrayList<>();
        if (movieNodes != null) for (JSONObject node : movieNodes)
            if ("movie".equals(node.optString("kind")) && !node.optBoolean("is_placeholder")) result.add(node);
        if (seriesNodes != null) for (JSONObject node : seriesNodes)
            if ("series".equals(node.optString("kind")) && !node.optBoolean("is_placeholder")) result.add(node);
        return result;
    }

    void sortNewestFirst(List<JSONObject> nodes) {
        Collections.sort(nodes, (left, right) -> newestCatalogTimestamp(right)
                .compareTo(newestCatalogTimestamp(left)));
    }

    String newestCatalogTimestamp(JSONObject node) {
        String latestEpisode = node.optString("latest_episode_added_at", "");
        String addedAt = node.optString("added_at", "");
        return latestEpisode.compareTo(addedAt) > 0 ? latestEpisode : addedAt;
    }

    void sortAlphabetically(List<JSONObject> nodes) {
        java.text.Collator collator = java.text.Collator.getInstance(java.util.Locale.forLanguageTag("es"));
        collator.setStrength(java.text.Collator.PRIMARY);
        Collections.sort(nodes, (left, right) -> collator.compare(displayTitle(left), displayTitle(right)));
    }

    char alphabetInitial(String title) {
        String normalized = Normalizer.normalize(title == null ? "" : title.trim(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").toUpperCase(java.util.Locale.ROOT);
        if (normalized.isEmpty()) return '#';
        char first = normalized.charAt(0);
        return first >= 'A' && first <= 'Z' ? first : '#';
    }

    String catalogCacheKey(String library, String parentId) {
        return library + "|" + (parentId == null ? "root" : parentId);
    }

    List<JSONObject> getCachedCatalogList(String library, String parentId) {
        String key = catalogCacheKey(library, parentId);
        List<JSONObject> cached = catalogCache.get(key);
        if (cached == null) {
            // Memoria vacía (arranque en frío): se pinta lo último guardado en disco y se revalida en segundo plano.
            cached = readCatalogDisk(key);
            if (cached != null) {
                catalogCache.put(key, new ArrayList<>(cached));
                catalogCacheUpdatedAt.put(key, 0L);
                catalogServedFromDisk = true;
            }
        }
        return cached == null ? null : new ArrayList<>(cached);
    }

    // ---- Caché de catálogo persistente en disco (stale-while-revalidate) ----
    final ExecutorService catalogDiskIo = Executors.newSingleThreadExecutor();
    volatile boolean catalogServedFromDisk;
    boolean startupDiskHomeShown;

    File catalogDiskDir() {
        File dir = new File(getFilesDir(), "catalog-cache");
        if (!dir.isDirectory()) dir.mkdirs();
        return dir;
    }

    String catalogDiskPrefix() {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            byte[] hash = digest.digest((server + "|" + clientApiToken() + "|" + activeProfileId())
                    .getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < 6; i++) out.append(String.format("%02x", hash[i]));
            return out.toString();
        } catch (Exception e) { return "default"; }
    }

    File catalogDiskFile(String key) {
        String safe = Integer.toHexString(key.hashCode()) + "-" + Integer.toHexString(key.length());
        return new File(catalogDiskDir(), catalogDiskPrefix() + "_" + safe + ".json");
    }

    List<JSONObject> readCatalogDisk(String key) {
        try {
            File file = catalogDiskFile(key);
            if (!file.isFile()) return null;
            JSONObject wrapper = new JSONObject(readText(new java.io.FileInputStream(file)));
            if (!key.equals(wrapper.optString("key"))) return null;
            JSONArray rows = wrapper.optJSONArray("rows");
            return rows == null ? null : toList(rows);
        } catch (Exception ignored) { return null; }
    }

    void writeCatalogDisk(String key, List<JSONObject> rows) {
        final List<JSONObject> snapshot = new ArrayList<>(rows);
        final File file = catalogDiskFile(key);
        catalogDiskIo.execute(() -> {
            try {
                JSONObject wrapper = new JSONObject();
                wrapper.put("key", key);
                wrapper.put("rows", new JSONArray(snapshot));
                File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
                try (FileOutputStream out = new FileOutputStream(tmp)) {
                    out.write(wrapper.toString().getBytes(StandardCharsets.UTF_8));
                }
                if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file); }
            } catch (Exception ignored) { }
        });
    }

    void wipeCatalogDisk() {
        catalogDiskIo.execute(() -> {
            File[] files = catalogDiskDir().listFiles();
            if (files != null) for (File f : files) f.delete();
        });
    }

    /** Borra la caché de otras cuentas/perfiles/servidores para que no crezca sin límite. */
    void pruneCatalogDisk() {
        final String prefix = catalogDiskPrefix() + "_";
        catalogDiskIo.execute(() -> {
            File[] files = catalogDiskDir().listFiles();
            if (files != null) for (File f : files) if (!f.getName().startsWith(prefix)) f.delete();
        });
    }

    List<JSONObject> mostViewedNodes(List<JSONObject> catalog) {
        List<JSONObject> result = new ArrayList<>();
        if (catalog == null) return result;
        for (JSONObject node : catalog)
            if (node != null && node.optInt("view_count") > 0) result.add(node);
        return result;
    }

    void putCatalogList(String library, String parentId, List<JSONObject> rows) {
        String key = catalogCacheKey(library, parentId);
        catalogCache.put(key, new ArrayList<>(rows));
        catalogCacheUpdatedAt.put(key, System.currentTimeMillis());
        writeCatalogDisk(key, rows);
    }

    void clearCatalogCache() {
        clearCatalogCache(true);
    }

    void clearCatalogCachePreservingHomeView() {
        clearCatalogCache(false);
    }

    void clearCatalogCache(boolean discardHomeView) {
        if (discardHomeView) invalidateSectionViewCache();
        catalogCache.clear();
        catalogCacheUpdatedAt.clear();
        catalogNodeCache.clear();
        searchResultCache.clear();
        wipeCatalogDisk();
    }

    JSONObject getCatalogNode(String nodeId) throws Exception {
        JSONObject cached = catalogNodeCache.get(nodeId);
        if (cached != null) return new JSONObject(cached.toString());
        JSONObject node = getJson("/api/v1/catalog/" + enc(nodeId));
        catalogNodeCache.put(nodeId, new JSONObject(node.toString()));
        return node;
    }

    String fetchCatalogVersionSafely() {
        try { return getJson("/api/v1/catalog/version").optString("version", ""); }
        catch (Exception ignored) { return ""; }
    }

    String catalogListingPath(String library, String parentId) {
        String path = "/api/v1/catalog?library=" + enc(library);
        if (parentId != null) path += "&parent_id=" + enc(parentId);
        return path;
    }

    boolean isListingVisible(String library, String parentId) {
        if (!libraryMode || !library.equals(currentLibrary)) return false;
        if (parentId == null) return breadcrumbs.isEmpty();
        return !breadcrumbs.isEmpty() && parentId.equals(
                breadcrumbs.get(breadcrumbs.size() - 1).optString("id"));
    }

    void maybeRefreshCatalogListing(String library, String parentId) {
        long now = System.currentTimeMillis();
        if (catalogVersionCheckRunning || now - lastCatalogVersionCheckMs < CATALOG_CACHE_TTL_MS) return;
        catalogVersionCheckRunning = true;
        lastCatalogVersionCheckMs = now;
        String knownVersion = catalogVersion;
        io.execute(() -> {
            String remoteVersion = fetchCatalogVersionSafely();
            if (!remoteVersion.isEmpty() && remoteVersion.equals(knownVersion)) {
                runOnUiThread(() -> catalogVersionCheckRunning = false);
                return;
            }
            try {
                List<JSONObject> rows = toList(getArray(catalogListingPath(library, parentId)));
                if (parentId == null) sortAlphabetically(rows);
                runOnUiThread(() -> {
                    catalogVersionCheckRunning = false;
                    if (!remoteVersion.isEmpty() && !remoteVersion.equals(catalogVersion))
                        clearCatalogCachePreservingHomeView();
                    if (!remoteVersion.isEmpty()) catalogVersion = remoteVersion;
                    putCatalogList(library, parentId, rows);
                    if (parentId == null) {
                        if ("movies".equals(library)) movies = new ArrayList<>(rows);
                        else series = new ArrayList<>(rows);
                    }
                    if (isListingVisible(library, parentId)) {
                        int previousY = contentScroller == null ? 0 : contentScroller.getScrollY();
                        pendingListingRestoreY = previousY;
                        if (parentId == null) {
                            renderListing(library.equals("movies") ? "Películas" : "Series", rows);
                        } else {
                            JSONObject collection = breadcrumbs.get(breadcrumbs.size() - 1);
                            renderListing(displayTitle(collection), collectionSubtitle(rows), rows);
                        }
                    }
                });
            } catch (Exception ignored) {
                runOnUiThread(() -> catalogVersionCheckRunning = false);
            }
        });
    }

    boolean isCatalogDownloadScreenVisible() {
        return activityResumed && page != null && content != null && !showingAdmin
                && !showingDetail && !showingProfiles && !metadataEditorMode
                && ("home".equals(selectedSection)
                || (libraryMode && ("movies".equals(selectedSection)
                || "series".equals(selectedSection))));
    }

    void invalidateCatalogDownloadStatus() {
        // Status snapshots are intentionally fetched once during startup only.
    }

    String collectionSubtitle(List<JSONObject> items) {
        int movieCount = 0;
        int collectionCount = 0;
        for (JSONObject item : items) {
            if ("movie".equals(item.optString("kind"))) movieCount++;
            else if ("collection".equals(item.optString("kind"))) collectionCount++;
        }
        String subtitle = movieCount + (movieCount == 1 ? " película" : " películas");
        if (collectionCount > 0) subtitle += " · " + collectionCount +
                (collectionCount == 1 ? " colección" : " colecciones");
        return subtitle;
    }

    void renderHome() {
        homeGenreBuildToken++;
        refreshProfileChip();
        content.removeAllViews();
        List<JSONObject> resume = readContinueWatching();
        List<JSONObject> continueItems = new ArrayList<>();
        Set<String> includedSeries = new HashSet<>();
        Set<String> includedStreams = new HashSet<>();
        for (JSONObject item : resume) {
            if (!isKidAllowedProgress(item)) continue;
            JSONObject card = decorateResumeItem(item, false);
            String stream = item.optString("stream", item.optString("path", ""));
            String seriesId = card.optString("series_id", "");
            if (!stream.isEmpty() && !includedStreams.add(stream)) continue;
            if (!seriesId.isEmpty() && !includedSeries.add(seriesId)) continue;
            continueItems.add(card);
        }
        List<JSONObject> suggestions = readSeriesNextEpisodes();
        JSONObject legacyNext = readNextEpisode();
        if (legacyNext != null) suggestions.add(legacyNext);
        for (JSONObject suggestion : suggestions) {
            if (!isKidAllowedProgress(suggestion)) continue;
            String stream = suggestion.optString("stream", suggestion.optString("stream_url", ""));
            String mediaId = suggestion.optString("media_id", suggestion.optString("id", ""));
            JSONObject card = decorateResumeItem(suggestion, true);
            String seriesId = card.optString("series_id", "");
            if ((!stream.isEmpty() && includedStreams.contains(stream))
                    || (!seriesId.isEmpty() && includedSeries.contains(seriesId))
                    || (!mediaId.isEmpty() && isMediaSeen(suggestion))) continue;
            continueItems.add(card);
            if (!stream.isEmpty()) includedStreams.add(stream);
            if (!seriesId.isEmpty()) includedSeries.add(seriesId);
        }
        Collections.sort(continueItems, (a, b) -> Long.compare(
                resumeItemUpdated(b), resumeItemUpdated(a)));
        if (!continueItems.isEmpty()) addResumeRow("Seguir viendo", continueItems);
        List<JSONObject> favorites = filterKidCatalog(readFavorites());
        List<JSONObject> visibleMovies = filterKidCatalog(movies);
        List<JSONObject> visibleSeries = filterKidCatalog(series);
        if (!favorites.isEmpty()) addRow("Favoritos", favorites);
        List<JSONObject> pendingItems = new ArrayList<>();
        Set<String> pendingIds = new HashSet<>();
        Set<String> requestedSeriesIds = new HashSet<>();
        for (JSONObject node : visibleMovies)
            collectPendingHomeItems(node, "", pendingItems, pendingIds);
        for (JSONObject node : visibleSeries)
            collectPendingHomeItems(node, "", pendingItems, pendingIds);
        for (JSONObject node : visibleSeries)
            collectRequestedIncompleteSeries(node, pendingItems, pendingIds, requestedSeriesIds);
        for (int i = pendingItems.size() - 1; i >= 0; i--) {
            JSONObject pending = pendingItems.get(i);
            if ("season".equals(pending.optString("kind"))
                    && requestedSeriesIds.contains(pending.optString("parent_id", "")))
                pendingItems.remove(i);
        }
        List<JSONObject> catalogItems = new ArrayList<>();
        List<JSONObject> homeItems = homeCatalog.isEmpty()
                ? rootPlayableItems(visibleMovies, visibleSeries) : homeCatalog;
        Set<String> homeItemIds = new HashSet<>();
        for (JSONObject node : filterKidCatalog(homeItems)) {
            String kind = node.optString("kind");
            String id = node.optString("id", "");
            if (("movie".equals(kind) || "series".equals(kind))
                    && !node.optBoolean("is_placeholder") && !node.optBoolean("is_incoming_pending")
                    && (id.isEmpty() || homeItemIds.add(id))) catalogItems.add(node);
        }
        List<JSONObject> newestItems = new ArrayList<>(catalogItems);
        newestItems.addAll(incomingItemsFrom(visibleMovies));
        newestItems.addAll(incomingItemsFrom(visibleSeries));
        sortNewestFirst(catalogItems);
        sortNewestFirst(newestItems);
        List<JSONObject> viewedItems = new ArrayList<>();
        for (JSONObject item : filterKidCatalog(mostViewedCatalog)) {
            if ("movie".equals(item.optString("kind")) || "series".equals(item.optString("kind")))
                viewedItems.add(item);
        }
        Collections.sort(viewedItems, (left, right) -> Integer.compare(
                right.optInt("view_count"), left.optInt("view_count")));
        if (!viewedItems.isEmpty()) addRow(t("Más vistos"), viewedItems.subList(0,
                Math.min(10, viewedItems.size())), true);
        if (newestItems.size() > 15) newestItems = new ArrayList<>(newestItems.subList(0, 15));
        addRow("Lo más nuevo", newestItems);
        sortPendingHomeItems(pendingItems);
        addRow("Pendientes de añadir", pendingItems);
        appendHomeGenreRows(homeGenres(catalogItems), catalogItems);
        refreshPlaybackCapacityUi();
        if (visibleMovies.isEmpty() && visibleSeries.isEmpty()) {
            TextView empty = label("Tu biblioteca está vacía. Sincroniza el catálogo en el servidor.", 16, MUTED, false);
            empty.setPadding(d(24), d(36), d(24), d(32));
            content.addView(empty);
        }
        restoreListingScrollIfPending();
        restorePendingFocus();
        fetchPlaybackCapacityAfterHome();
    }

    void appendHomeGenreRows(List<String> genres, List<JSONObject> catalogItems) {
        if (genres == null || genres.isEmpty()) {
            rememberHomeView();
            hideHomeLoadingOverlay();
            return;
        }
        final int token = ++homeGenreBuildToken;
        final LinearLayout target = content;
        target.post(new Runnable() {
            int nextGenre;

            @Override public void run() {
                CachedSectionView cachedHome = sectionViewCache.get("home");
                boolean targetIsCachedHome = cachedHome != null && cachedHome.content == target;
                if (token != homeGenreBuildToken || (target != content && !targetIsCachedHome)
                        || isFinishing() || (target == content
                        && (showingDetail || showingAdmin || showingProfiles || libraryMode
                        || !"home".equals(selectedSection)))) {
                    if (token == homeGenreBuildToken) hideHomeLoadingOverlay();
                    return;
                }
                long quietForMs = System.currentTimeMillis() - lastUserInteractionMs;
                if (homeLoadingOverlay == null && lastUserInteractionMs > 0 && quietForMs < 300L) {
                    target.postDelayed(this, 300L - quietForMs);
                    return;
                }
                String genre = genres.get(nextGenre++);
                List<JSONObject> genreItems = new ArrayList<>();
                for (JSONObject node : catalogItems) {
                    JSONArray nodeGenres = node.optJSONArray("genres");
                    if (nodeGenres == null) continue;
                    for (int i = 0; i < nodeGenres.length(); i++) {
                        if (normalizeGenre(genre).equals(normalizeGenre(nodeGenres.optString(i, "")))) {
                            genreItems.add(node);
                            break;
                        }
                    }
                }
                addGenreRow(target, genre, genreItems);
                if (nextGenre < genres.size()) {
                    target.postDelayed(this, homeLoadingOverlay != null ? 16L : 40L);
                } else {
                    rememberHomeView();
                    hideHomeLoadingOverlay();
                }
            }
        });
    }

    void rememberHomeView() {
        if (!"home".equals(selectedSection) || libraryMode) return;
        rememberCurrentSectionView();
    }

    void collectPendingHomeItems(JSONObject node, String parentSeriesTitle,
                                 List<JSONObject> output, Set<String> includedIds) {
        if (node == null) return;
        if (node.optBoolean("is_incoming_pending")) return;
        if (node.optBoolean("is_placeholder")) {
            String id = node.optString("id", "");
            if (!id.isEmpty() && includedIds.add(id)) {
                JSONObject card;
                try { card = new JSONObject(node.toString()); }
                catch (JSONException ignored) { card = node; }
                if ("season".equals(card.optString("kind")) && !parentSeriesTitle.isEmpty()) {
                    try { card.put("series_title", parentSeriesTitle); }
                    catch (JSONException ignored) { }
                }
                output.add(card);
            }
            return;
        }
        String seriesTitle = "series".equals(node.optString("kind"))
                ? displayTitle(node) : parentSeriesTitle;
        JSONArray children = node.optJSONArray("children");
        if (children == null) return;
        for (int i = 0; i < children.length(); i++)
            collectPendingHomeItems(children.optJSONObject(i), seriesTitle, output, includedIds);
    }

    boolean hasRequestedMissingEpisodes(JSONObject seriesNode) {
        if (!"series".equals(seriesNode.optString("kind"))) return false;
        if (seriesNode.optBoolean("has_active_missing_episode_request")
                && (seriesNode.optBoolean("incomplete")
                    || seriesNode.optInt("missing_episode_count") > 0)) return true;
        JSONArray seasons = seriesNode.optJSONArray("children");
        if (seasons == null) return false;
        for (int i = 0; i < seasons.length(); i++) {
            JSONObject season = seasons.optJSONObject(i);
            if (season == null || !"season".equals(season.optString("kind"))
                    || season.optBoolean("is_placeholder")) continue;
            String requestStatus = season.optString("request_status", "");
            if (requestStatus.isEmpty()) continue;
            if (season.optBoolean("incomplete") || season.optInt("missing_episode_count") > 0)
                return true;
        }
        return false;
    }

    void collectRequestedIncompleteSeries(JSONObject node, List<JSONObject> output,
                                          Set<String> includedIds, Set<String> requestedSeriesIds) {
        if (node == null) return;
        if ("series".equals(node.optString("kind"))
                && isKidAllowedNode(node) && hasRequestedMissingEpisodes(node)) {
            String id = node.optString("id", "");
            if (!id.isEmpty()) requestedSeriesIds.add(id);
            if (!id.isEmpty() && includedIds.add(id)) {
                try {
                    JSONObject requestedSeries = new JSONObject(node.toString());
                requestedSeries.put("is_placeholder", true);
                requestedSeries.remove("is_requested_incomplete_series");
                requestedSeries.remove("incomplete");
                requestedSeries.remove("missing_seasons");
                requestedSeries.remove("missing_episodes");
                requestedSeries.remove("missing_episode_count");
                    output.add(requestedSeries);
                } catch (JSONException ignored) { }
            }
        }
        JSONArray children = node.optJSONArray("children");
        if (children != null)
            for (int i = 0; i < children.length(); i++)
                collectRequestedIncompleteSeries(children.optJSONObject(i), output,
                        includedIds, requestedSeriesIds);
    }

    List<JSONObject> incomingItemsFrom(List<JSONObject> nodes) {
        List<JSONObject> incoming = new ArrayList<>();
        if (nodes != null) {
            for (JSONObject node : nodes)
                if (node != null && node.optBoolean("is_incoming_pending")) incoming.add(node);
        }
        return incoming;
    }

    void sortPendingHomeItems(List<JSONObject> nodes) {
        java.text.Collator collator = java.text.Collator.getInstance(
                java.util.Locale.forLanguageTag("eu".equals(prefs.getString("language", "eu")) ? "eu" : "es"));
        collator.setStrength(java.text.Collator.PRIMARY);
        Collections.sort(nodes, (left, right) -> {
            String leftTitle = left.optString("series_title", "") + " " + displayTitle(left);
            String rightTitle = right.optString("series_title", "") + " " + displayTitle(right);
            return collator.compare(leftTitle.trim(), rightTitle.trim());
        });
    }

    List<String> homeGenres(List<JSONObject> nodes) {
        Map<String, String> unique = new HashMap<>();
        for (JSONObject node : nodes) {
            JSONArray genres = node.optJSONArray("genres");
            if (genres == null) continue;
            for (int i = 0; i < genres.length(); i++) {
                String genre = genres.optString(i, "").trim();
                String normalized = normalizeGenre(genre);
                if (genre.isEmpty() || normalized.isEmpty()
                        || (isActiveKidProfile() && isKidBlockedGenre(normalized))) continue;
                if (!unique.containsKey(normalized)) unique.put(normalized, genre);
            }
        }
        List<String> result = new ArrayList<>(unique.values());
        java.text.Collator collator = java.text.Collator.getInstance(
                java.util.Locale.forLanguageTag("eu".equals(prefs.getString("language", "eu")) ? "eu" : "es"));
        collator.setStrength(java.text.Collator.PRIMARY);
        Collections.sort(result, (left, right) -> collator.compare(genreLabel(left), genreLabel(right)));
        return result;
    }

    long resumeItemUpdated(JSONObject item) {
        return item.optLong("updated", item.optLong("suggested_at", 0L));
    }

    void backfillMissingSeriesSuggestions() {
        String profileId = activeProfileId();
        if (profileId.isEmpty() || seriesSuggestionBackfillRunning) return;
        String timestampKey = "series_suggestion_backfill_v2_ms:" + profileId;
        if (System.currentTimeMillis() - prefs.getLong(timestampKey, 0L) < 5 * 60 * 1000L) return;
        List<JSONObject> allSeries = new ArrayList<>();
        for (JSONObject root : series) collectSeriesNodes(root, allSeries);
        if (allSeries.isEmpty()) return;
        Set<String> seenFileIds = new HashSet<>();
        String seenPrefix = "p:" + profileId + ":seen:file:";
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            if (entry.getKey().startsWith(seenPrefix) && Boolean.TRUE.equals(entry.getValue()))
                seenFileIds.add(entry.getKey().substring(seenPrefix.length()));
        }
        if (seenFileIds.isEmpty()) return;
        seriesSuggestionBackfillRunning = true;
        io.execute(() -> {
            boolean succeeded = false;
            boolean checked = false;
            try {
                Set<String> startedSeriesIds = new HashSet<>();
                int offset = 0;
                JSONArray catalogItems;
                do {
                    catalogItems = getArray("/api/v1/items?limit=500&offset=" + offset);
                    for (int i = 0; i < catalogItems.length(); i++) {
                        JSONObject file = catalogItems.optJSONObject(i);
                        if (file != null && seenFileIds.contains(file.optString("id"))) {
                            String id = file.optString("series_id", "");
                            if (!id.isEmpty() && !"null".equals(id)) startedSeriesIds.add(id);
                        }
                    }
                    offset += catalogItems.length();
                    checked = true;
                } while (catalogItems.length() == 500);
                for (JSONObject summary : allSeries) {
                    String seriesId = summary.optString("id", "");
                    if (seriesId.isEmpty() || !startedSeriesIds.contains(seriesId)) continue;
                    String suggestionKey = "series_next_episode:" + profileId + ":" + seriesId;
                    JSONObject fullSeries = getJson("/api/v1/catalog/" + enc(seriesId));
                    checked = true;
                    List<JSONObject> seasons = toList(fullSeries.optJSONArray("children"));
                    Collections.sort(seasons, (left, right) ->
                            Integer.compare(left.optInt("season_number"), right.optInt("season_number")));
                    boolean hasActiveEpisode = false;
                    int lastSeenIndex = -1;
                    List<JSONObject> orderedFiles = new ArrayList<>();
                    List<JSONObject> orderedSeasons = new ArrayList<>();
                    for (JSONObject seasonSummary : seasons) {
                        String seasonId = seasonSummary.optString("id", "");
                        if (seasonId.isEmpty()) continue;
                        JSONObject fullSeason = getJson("/api/v1/catalog/" + enc(seasonId));
                        JSONArray files = fullSeason.optJSONArray("files");
                        if (files == null) continue;
                        for (int i = 0; i < files.length(); i++) {
                            JSONObject file = files.optJSONObject(i);
                            if (file == null) continue;
                            orderedFiles.add(file);
                            orderedSeasons.add(fullSeason);
                            int episodeIndex = orderedFiles.size() - 1;
                            if (isMediaSeen(file)) {
                                lastSeenIndex = episodeIndex;
                            } else {
                                long position = mediaProgressPosition(file);
                                if (position > 10000L) hasActiveEpisode = true;
                            }
                        }
                    }
                    if (hasActiveEpisode) continue;
                    int nextIndex = lastSeenIndex + 1;
                    if (lastSeenIndex < 0 || nextIndex >= orderedFiles.size()) {
                        SharedPreferences.Editor editor = prefs.edit().remove(suggestionKey);
                        String global = prefs.getString("next_episode:" + profileId, "");
                        try {
                            if (!global.isEmpty() && seriesId.equals(new JSONObject(global).optString("series_id")))
                                editor.remove("next_episode:" + profileId);
                        } catch (JSONException ignored) { }
                        editor.apply();
                        continue;
                    }
                    JSONObject nextFile = orderedFiles.get(nextIndex);
                    JSONObject nextSeason = orderedSeasons.get(nextIndex);
                    JSONObject lastSeenSeason = orderedSeasons.get(lastSeenIndex);
                    JSONObject suggestion = nextEpisodePayload(nextFile, nextSeason);
                    if (suggestion == null) continue;
                    suggestion.put("series_id", seriesId);
                    suggestion.put("suggestion_type", !lastSeenSeason.optString("id").equals(nextSeason.optString("id"))
                            ? "next_season" : "next_episode");
                    String existing = prefs.getString(suggestionKey, "");
                    long suggestionTime = System.currentTimeMillis();
                    try {
                        JSONObject previous = new JSONObject(existing);
                        if (nextFile.optString("id").equals(previous.optString("media_id")))
                            suggestionTime = previous.optLong("updated", suggestionTime);
                    } catch (JSONException ignored) { }
                    suggestion.put("updated", suggestionTime);
                    prefs.edit().putString(suggestionKey, suggestion.toString())
                            .putString("next_episode:" + profileId, suggestion.toString()).apply();
                    succeeded = true;
                }
            } catch (Exception ignored) { }
            if (checked) prefs.edit().putLong(timestampKey, System.currentTimeMillis()).apply();
            seriesSuggestionBackfillRunning = false;
            if (succeeded) runOnUiThread(() -> {
                if ("home".equals(selectedSection) && !showingDetail && !showingAdmin)
                    renderHome();
            });
        });
    }

    void collectSeriesNodes(JSONObject node, List<JSONObject> output) {
        if (node == null) return;
        if ("series".equals(node.optString("kind"))) {
            output.add(node);
            return;
        }
        JSONArray children = node.optJSONArray("children");
        if (children == null) return;
        for (int i = 0; i < children.length(); i++) collectSeriesNodes(children.optJSONObject(i), output);
    }

    JSONObject decorateResumeItem(JSONObject item, boolean nextEpisode) {
        JSONObject decorated;
        try { decorated = new JSONObject(item.toString()); }
        catch (JSONException ignored) { decorated = new JSONObject(); }
        String seasonId = item.optString("owner_node_id", item.optString("node_id", ""));
        JSONObject seriesNode = findSeriesForSeason(seasonId);
        if (seriesNode != null) {
            try {
                if (decorated.optString("series_id", "").isEmpty())
                    decorated.put("series_id", seriesNode.optString("id", ""));
                decorated.put("series_title", displayTitle(seriesNode));
                decorated.put("series_poster_url", posterField(seriesNode, "poster_url"));
                decorated.put("episode_title", item.optString("title", ""));
                JSONObject seasonNode = findSeasonNode(seriesNode, seasonId);
                if (seasonNode != null)
                    decorated.put("season_poster_url", posterField(seasonNode, "poster_url"));
            } catch (JSONException ignored) { }
        }
        if (decorated.optString("episode_title", "").isEmpty()) {
            try { decorated.put("episode_title", item.optString("title", "")); }
            catch (JSONException ignored) { }
        }
        try { decorated.put("next_episode_row", nextEpisode); }
        catch (JSONException ignored) { }
        return decorated;
    }

    String posterField(JSONObject node, String key) {
        String value = node == null ? "" : node.optString(key, "").trim();
        return "null".equalsIgnoreCase(value) ? "" : value;
    }

    JSONObject findSeasonNode(JSONObject seriesNode, String seasonId) {
        JSONArray seasons = seriesNode == null ? null : seriesNode.optJSONArray("children");
        if (seasons == null) return null;
        for (int i = 0; i < seasons.length(); i++) {
            JSONObject season = seasons.optJSONObject(i);
            if (season != null && seasonId.equals(season.optString("id", ""))) return season;
        }
        return null;
    }

    JSONObject findSeriesForSeason(String seasonId) {
        if (seasonId.isEmpty()) return null;
        for (JSONObject root : series) {
            JSONObject match = findSeriesForSeason(root, seasonId);
            if (match != null) return match;
        }
        return null;
    }

    JSONObject findSeriesForSeason(JSONObject node, String seasonId) {
        if ("series".equals(node.optString("kind"))) {
            JSONArray seasons = node.optJSONArray("children");
            if (seasons != null) {
                for (int i = 0; i < seasons.length(); i++) {
                    JSONObject season = seasons.optJSONObject(i);
                    if (season != null && seasonId.equals(season.optString("id"))) return node;
                }
            }
            return null;
        }
        JSONArray children = node.optJSONArray("children");
        if (children == null) return null;
        for (int i = 0; i < children.length(); i++) {
            JSONObject child = children.optJSONObject(i);
            if (child == null) continue;
            JSONObject found = findSeriesForSeason(child, seasonId);
            if (found != null) return found;
        }
        return null;
    }

    void cachePosterByStream(JSONArray items) {
        posterByStream.clear();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) continue;
            String stream = item.optString("stream_url", "");
            String poster = item.optString("poster_url", "");
            if (!stream.isEmpty() && !poster.isEmpty()) posterByStream.put(stream, poster);
        }
    }

    String displayTitle(JSONObject node) {
        String title = cleanDisplayText(node.optString("display_title", node.optString("title", "Zinema")));
        if (title.isEmpty()) title = cleanDisplayText(node.optString("title", "Zinema"));
        if (node.optString("kind").equals("season")) {
            if (node.optBoolean("is_placeholder") && node.optInt("season_number") <= 0)
                return t("Capítulos pendientes");
            String standardTitle = "Temporada "
                    + String.format(java.util.Locale.ROOT, "%02d", node.optInt("season_number"));
            if (!title.isEmpty() && !title.equalsIgnoreCase(standardTitle)) return title;
            return t("Temporada") + " " + String.format("%02d", node.optInt("season_number"));
        }
        return title;
    }

    void addRow(String title, List<JSONObject> nodes) {
        addRow(title, nodes, false);
    }

    void addRow(String title, List<JSONObject> nodes, boolean showViewCounts) {
        if (nodes == null || nodes.isEmpty()) return;
        LinearLayout section = new LinearLayout(this);
        section.setOrientation(LinearLayout.VERTICAL);
        TextView heading = label(t(title), 22, Color.WHITE, true);
        heading.setPadding(d(20), d(8), d(20), d(12));
        section.addView(heading);
        HorizontalScrollView horizontal = new HorizontalScrollView(this);
        horizontal.setHorizontalScrollBarEnabled(false);
        horizontal.setClipChildren(false);
        horizontal.setClipToPadding(false);
        horizontal.setTag("zinema-lazy-posters");
        LinearLayout cards = new LinearLayout(this);
        cards.setClipChildren(false);
        cards.setPadding(d(16), 0, d(16), d(8));
        for (JSONObject node : nodes) {
            JSONObject cardNode = node;
            if (showViewCounts) {
                try {
                    cardNode = new JSONObject(node.toString());
                    cardNode.put("home_show_view_count", true);
                } catch (JSONException ignored) { }
            }
            cards.addView(posterCard(cardNode, true));
        }
        horizontal.addView(cards);
        installLazyRowScroll(horizontal);
        section.addView(horizontal);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.bottomMargin = d(8);
        content.addView(section, p);
    }

    void addGenreRow(LinearLayout target, String genre, List<JSONObject> nodes) {
        if (nodes == null || nodes.isEmpty()) return;
        LinearLayout section = new LinearLayout(this);
        section.setOrientation(LinearLayout.VERTICAL);
        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setPadding(d(20), d(8), d(20), d(8));
        TextView title = label(genreLabel(genre), 22, Color.WHITE, true);
        heading.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView popular = labelRaw("★", 22, Color.WHITE, true);
        popular.setGravity(Gravity.CENTER);
        popular.setFocusable(true);
        popular.setClickable(true);
        popular.setContentDescription(t("Más populares en TMDb"));
        popular.setBackground(round(PANEL, d(10)));
        applyTvFocusStyle(popular, false);
        popular.setOnClickListener(v -> openPopularGenreWindow(genre));
        LinearLayout.LayoutParams popularParams = new LinearLayout.LayoutParams(d(42), d(38));
        popularParams.leftMargin = d(8);
        heading.addView(popular, popularParams);
        section.addView(heading);
        HorizontalScrollView horizontal = new HorizontalScrollView(this);
        horizontal.setHorizontalScrollBarEnabled(false);
        horizontal.setClipChildren(false);
        horizontal.setClipToPadding(false);
        horizontal.setTag("zinema-lazy-posters");
        LinearLayout cards = new LinearLayout(this);
        cards.setClipChildren(false);
        cards.setPadding(d(16), 0, d(16), d(8));
        int count = Math.min(10, nodes.size());
        for (int i = 0; i < count; i++) cards.addView(posterCard(nodes.get(i), true));
        LinearLayout.LayoutParams moreParams = new LinearLayout.LayoutParams(d(142), d(204));
        moreParams.setMargins(d(2), 0, d(12), 0);
        cards.addView(genreMoreCard(genre), moreParams);
        horizontal.addView(cards);
        installLazyRowScroll(horizontal);
        section.addView(horizontal);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.bottomMargin = d(8);
        target.addView(section, p);
    }

    void openPopularGenreWindow(String genre) {
        AlertDialog dialog = new AlertDialog.Builder(this).create();
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(d(18), d(16), d(18), d(12));
        panel.setBackground(round(BG, d(18)));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = label(genreLabel(genre), 23, Color.WHITE, true);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView close = labelRaw("×", 28, MUTED, true);
        close.setGravity(Gravity.CENTER);
        close.setFocusable(true);
        close.setClickable(true);
        close.setContentDescription(t("Cerrar"));
        applyTvFocusStyle(close, false);
        close.setOnClickListener(v -> dialog.dismiss());
        header.addView(close, new LinearLayout.LayoutParams(d(44), d(42)));
        panel.addView(header);

        TextView source = label(t("Películas y series ordenadas por popularidad de TMDb"),
                13, MUTED, false);
        source.setPadding(0, d(2), 0, d(10));
        panel.addView(source);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        TextView status = label(t("Cargando títulos de TMDb…"), 15, MUTED, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(d(16), d(40), d(16), d(40));
        scroll.addView(status, new ScrollView.LayoutParams(-1, -2));
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        dialog.setView(panel);
        dialog.show();
        if (dialog.getWindow() != null) {
            int width = Math.min(getResources().getDisplayMetrics().widthPixels - d(36), d(1180));
            int height = Math.min(getResources().getDisplayMetrics().heightPixels - d(56), d(820));
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setDimAmount(0.68f);
            dialog.getWindow().setLayout(width, height);
        }
        io.execute(() -> {
            try {
                JSONObject response = getJson("/api/v1/tmdb/popular-by-genre?genre=" + enc(genre));
                JSONArray results = response.optJSONArray("items");
                List<JSONObject> items = toList(results);
                runOnUiThread(() -> renderPopularGenreGrid(scroll, status, dialog, items, ""));
            } catch (Exception e) {
                runOnUiThread(() -> renderPopularGenreGrid(scroll, status, dialog,
                        new ArrayList<>(), e.getMessage() == null ? "" : e.getMessage()));
            }
        });
    }

    void renderPopularGenreGrid(ScrollView scroll, TextView status, AlertDialog dialog,
                                List<JSONObject> items, String error) {
        scroll.removeAllViews();
        if (!error.isEmpty()) {
            status.setText(t("No se pudieron cargar los títulos de TMDb: ") + error);
            status.setGravity(Gravity.CENTER);
            scroll.addView(status, new ScrollView.LayoutParams(-1, -2));
            return;
        }
        items = filterKidCatalog(items);
        if (items.isEmpty()) {
            status.setText(t("TMDb no devolvió títulos para esta temática"));
            status.setGravity(Gravity.CENTER);
            scroll.addView(status, new ScrollView.LayoutParams(-1, -2));
            return;
        }
        float density = getResources().getDisplayMetrics().density;
        int dialogWidthPx = Math.min(getResources().getDisplayMetrics().widthPixels - d(36), d(1180));
        int gridWidthPx = dialogWidthPx - d(40); // Dialog padding plus the grid's own padding.
        int availableWidthDp = Math.max(1, Math.round(gridWidthPx / density));
        int columns = isTelevision()
                ? Math.max(2, Math.min(7, availableWidthDp / 154))
                : (getResources().getConfiguration().orientation == 2
                    ? Math.max(2, Math.min(5, availableWidthDp / 120))
                    : Math.max(2, Math.min(3, availableWidthDp / 100)));
        int cellWidth = Math.max(d(90), (gridWidthPx - d(columns * 8)) / columns);
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(d(2), d(2), d(2), d(12));
        LinearLayout row = null;
        for (int i = 0; i < items.size(); i++) {
            if (i % columns == 0) {
                row = new LinearLayout(this);
                row.setGravity(Gravity.TOP);
                LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
                rowParams.bottomMargin = d(10);
                grid.addView(row, rowParams);
            }
            JSONObject item = items.get(i);
            LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(cellWidth, -2);
            cardParams.setMargins(d(4), 0, d(4), 0);
            row.addView(popularGenreCard(item, dialog, cellWidth), cardParams);
        }
        scroll.addView(grid, new ScrollView.LayoutParams(-1, -2));
        scroll.post(() -> loadDeferredPosters(grid));
    }

    View popularGenreCard(JSONObject item, AlertDialog dialog, int cellWidth) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(d(4), d(4), d(4), d(8));
        ImageView poster = new ImageView(this);
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.setBackground(round(PANEL, d(9)));
        poster.setClipToOutline(true);
        showPoster(item.optString("poster_url", ""), poster, true);
        poster.setFocusable(isTelevision());
        poster.setClickable(true);
        poster.setContentDescription(cleanDisplayText(item.optString("title", ""))
                + ", " + t("Abrir detalle"));
        applyTvFocusStyle(poster, true);
        poster.setOnClickListener(v -> {
            dialog.dismiss();
            openExternalRecommendation(item);
        });
        card.addView(poster, new LinearLayout.LayoutParams(-1,
                Math.max(d(132), Math.round((cellWidth - d(8)) * 1.48f))));

        String kind = item.optString("kind", "movie");
        TextView type = label(kindLabel(kind),
                9, "series".equals(kind) ? 0xFFB9A5FF : 0xFFFFB0A8, true);
        type.setPadding(d(2), d(6), d(2), 0);
        card.addView(type);
        TextView name = labelRaw(cleanDisplayText(item.optString("title", "")), 12, Color.WHITE, true);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setGravity(Gravity.TOP | Gravity.LEFT);
        name.setPadding(d(2), d(4), d(2), 0);
        card.addView(name, new LinearLayout.LayoutParams(-1, d(38)));
        TextView description = labelRaw(cleanDisplayText(item.optString("overview", "")),
                10, MUTED, false);
        description.setMaxLines(2);
        description.setEllipsize(android.text.TextUtils.TruncateAt.END);
        description.setGravity(Gravity.TOP | Gravity.LEFT);
        description.setPadding(d(2), d(2), d(2), 0);
        card.addView(description, new LinearLayout.LayoutParams(-1, d(34)));
        int year = item.optInt("year", 0);
        TextView meta = labelRaw(year > 0 ? Integer.toString(year) : "", 10, MUTED, false);
        meta.setGravity(Gravity.CENTER_VERTICAL | Gravity.LEFT);
        meta.setPadding(d(2), 0, d(2), 0);
        card.addView(meta, new LinearLayout.LayoutParams(-1, d(20)));
        Button request = new Button(this);
        boolean inCatalog = item.optBoolean("in_catalog", false);
        boolean requested = item.optBoolean("requested", false);
        request.setText(t(inCatalog ? "En biblioteca" : requested ? "Solicitado" : "Pedir"));
        request.setTextSize(11);
        request.setTextColor(Color.WHITE);
        request.setAllCaps(false);
        request.setTypeface(activeProfileTypeface(true));
        request.setPadding(d(3), 0, d(3), 0);
        request.setMinWidth(0);
        request.setMinHeight(0);
        request.setBackground(round(inCatalog || requested ? 0xCC286B4C : RED, d(7)));
        request.setContentDescription(t(inCatalog ? "Ya disponible en la biblioteca"
                : requested ? "Ya solicitado" : "Pedir contenido"));
        request.setEnabled(!inCatalog && !requested);
        applyTvFocusStyle(request, false);
        LinearLayout.LayoutParams requestParams = new LinearLayout.LayoutParams(-1, d(34));
        requestParams.topMargin = d(6);
        card.addView(request, requestParams);
        if (!inCatalog && !requested)
            request.setOnClickListener(v -> confirmRecommendationRequest(item, request));
        return card;
    }

    View genreMoreCard(String genre) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setPadding(d(12), d(12), d(12), d(12));
        card.setBackground(round(PANEL, d(10)));
        card.setFocusable(false);
        LinearLayout moviesLink = genreMoreButton(t("Ver más películas"), false);
        moviesLink.setOnClickListener(v -> openGenreLibrary("movies", genre));
        LinearLayout seriesLink = genreMoreButton(t("Ver más series"), true);
        seriesLink.setOnClickListener(v -> openGenreLibrary("series", genre));
        card.addView(moviesLink, new LinearLayout.LayoutParams(-1, d(58)));
        View divider = new View(this);
        divider.setBackgroundColor(0x553A3F4B);
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(-1, d(1));
        dividerParams.setMargins(0, d(10), 0, d(10));
        card.addView(divider, dividerParams);
        card.addView(seriesLink, new LinearLayout.LayoutParams(-1, d(58)));
        return card;
    }

    LinearLayout genreMoreButton(String text, boolean series) {
        LinearLayout link = new LinearLayout(this);
        link.setOrientation(LinearLayout.HORIZONTAL);
        link.setGravity(Gravity.CENTER);
        link.setPadding(d(9), d(6), d(9), d(6));
        link.setBackground(round(series ? 0xFF584596 : 0xFF9C3139, d(8)));
        link.setFocusable(true);
        link.setClickable(true);
        link.setContentDescription(text);
        applyTvFocusStyle(link, false);
        View icon = series ? seriesStripIcon() : movieClapperIcon();
        TextView plus = labelRaw("+", 25, Color.WHITE, true);
        plus.setGravity(Gravity.CENTER);
        plus.setFocusable(false);
        LinearLayout.LayoutParams plusParams = new LinearLayout.LayoutParams(d(26), d(36));
        plusParams.setMargins(0, 0, d(3), 0);
        link.addView(plus, plusParams);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(d(36), d(36));
        link.addView(icon, iconParams);
        return link;
    }

    View seriesStripIcon() {
        return new View(this) {
            final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                canvas.save();
                canvas.translate(getWidth() / 2f, getHeight() / 2f);
                canvas.scale(1.75f, 1.75f);
                canvas.translate(-d(13), -d(12));
                iconPaint.setColor(Color.WHITE);
                iconPaint.setStyle(Paint.Style.STROKE);
                iconPaint.setStrokeWidth(d(1.5f));
                iconPaint.setStrokeCap(Paint.Cap.ROUND);
                iconPaint.setStrokeJoin(Paint.Join.ROUND);
                float left = d(7);
                float top = d(8);
                float right = d(19);
                float bottom = d(16);
                canvas.drawRoundRect(left, top, right, bottom,
                        d(1.5f), d(1.5f), iconPaint);
                canvas.drawLine(left + d(3), top - d(3), left + d(5), top, iconPaint);
                canvas.drawLine(right - d(3), top - d(3), right - d(5), top, iconPaint);
                canvas.drawLine(left + d(6), bottom + d(1), right - d(6), bottom + d(1), iconPaint);
                canvas.restore();
            }
        };
    }

    View movieClapperIcon() {
        return new View(this) {
            final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                float scale = Math.min(getWidth(), getHeight()) / 36f;
                canvas.save();
                canvas.scale(scale, scale);
                iconPaint.setColor(Color.WHITE);
                iconPaint.setStyle(Paint.Style.STROKE);
                iconPaint.setStrokeWidth(2.1f);
                iconPaint.setStrokeJoin(Paint.Join.ROUND);
                iconPaint.setStrokeCap(Paint.Cap.ROUND);
                Path board = new Path();
                board.moveTo(7, 7);
                board.lineTo(29, 7);
                board.lineTo(32, 14);
                board.lineTo(10, 14);
                board.close();
                canvas.drawPath(board, iconPaint);
                canvas.drawRoundRect(7, 14, 29, 30, 2.5f, 2.5f, iconPaint);
                canvas.drawLine(13, 18, 13, 26, iconPaint);
                canvas.drawLine(19, 18, 19, 26, iconPaint);
                canvas.drawLine(25, 18, 25, 26, iconPaint);
                iconPaint.setStyle(Paint.Style.FILL);
                Path stripe = new Path();
                stripe.moveTo(11, 8);
                stripe.lineTo(15, 8);
                stripe.lineTo(18, 13);
                stripe.lineTo(14, 13);
                stripe.close();
                canvas.drawPath(stripe, iconPaint);
                stripe.reset();
                stripe.moveTo(21, 8);
                stripe.lineTo(25, 8);
                stripe.lineTo(28, 13);
                stripe.lineTo(24, 13);
                stripe.close();
                canvas.drawPath(stripe, iconPaint);
                canvas.restore();
            }
        };
    }

    void openGenreLibrary(String library, String genre) {
        Set<String> selected = new HashSet<>();
        selected.add(normalizeGenre(genre));
        selectedGenresByLibrary.put(library, selected);
        openLibrary(library);
    }

    TextView favoriteButton(JSONObject node) {
        return favoriteButton(node, 48, 27);
    }

    TextView favoriteButton(JSONObject node, int sizeDp, int textSize) {
        TextView heart = labelRaw(isFavorite(node) ? "♥" : "♡", textSize,
                isFavorite(node) ? 0xFFFF6672 : Color.WHITE, true);
        heart.setGravity(Gravity.CENTER);
        heart.setFocusable(true);
        heart.setClickable(true);
        heart.setBackground(round(0xBB171B25, d(sizeDp >= 40 ? 12 : 8)));
        heart.setContentDescription(t(isFavorite(node) ? "Quitar de favoritos" : "Añadir a favoritos"));
        heart.setTag("favorite-button:" + node.optString("id", ""));
        applyTvFocusStyle(heart, false);
        heart.setOnClickListener(v -> {
            toggleFavorite(node);
            updateFavoriteButton(heart, node);
        });
        return heart;
    }

    void updateFavoriteButton(TextView heart, JSONObject node) {
        boolean favorite = isFavorite(node);
        heart.setText(favorite ? "♥" : "♡");
        heart.setTextColor(favorite ? 0xFFFF6672 : Color.WHITE);
        heart.setContentDescription(t(favorite ? "Quitar de favoritos" : "Añadir a favoritos"));
        heart.setSelected(favorite);
    }

    void addCollectionListingHeader(JSONObject collection, String title, String subtitle) {
        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        heading.setPadding(d(20), d(12), d(20), 0);
        TextView name = label(title, 27, Color.WHITE, true);
        heading.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        TextView heart = favoriteButton(collection);
        heading.addView(heart, new LinearLayout.LayoutParams(d(48), d(44)));
        content.addView(heading);
        TextView sub = label(subtitle, 14, MUTED, false);
        sub.setPadding(d(20), d(2), d(20), d(18));
        content.addView(sub);
    }

    View posterCard(JSONObject node) {
        return posterCard(node, false, shouldShowSeriesFlag());
    }

    View posterCard(JSONObject node, boolean lazyPosters) {
        return posterCard(node, lazyPosters, shouldShowSeriesFlag());
    }

    boolean shouldShowSeriesFlag() {
        return !(libraryMode && !showingDetail && "series".equals(selectedSection)
                && breadcrumbs.isEmpty());
    }

    View seriesCornerMarker() {
        return new View(this) {
            final Paint flagPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                float w = getWidth();
                float h = getHeight();
                flagPaint.setColor(0xFF8067D5);
                flagPaint.setStyle(Paint.Style.FILL);
                Path corner = new Path();
                corner.moveTo(0, 0);
                corner.lineTo(w, 0);
                corner.lineTo(0, h);
                corner.close();
                canvas.drawPath(corner, flagPaint);
                flagPaint.setColor(Color.WHITE);
                flagPaint.setStyle(Paint.Style.STROKE);
                flagPaint.setStrokeWidth(d(1.5f));
                flagPaint.setStrokeCap(Paint.Cap.ROUND);
                float left = d(7);
                float top = d(8);
                float right = d(19);
                float bottom = d(16);
                canvas.drawRoundRect(left, top, right, bottom, d(1.5f), d(1.5f), flagPaint);
                canvas.drawLine(left + d(3), top - d(3), left + d(5), top, flagPaint);
                canvas.drawLine(right - d(3), top - d(3), right - d(5), top, flagPaint);
                canvas.drawLine(left + d(6), bottom + d(1), right - d(6), bottom + d(1), flagPaint);
                flagPaint.setStyle(Paint.Style.FILL);
            }
        };
    }

    View posterCard(JSONObject node, boolean lazyPosters, boolean showSeriesFlag) {
        // Sin renderizado superpuesto: el alpha del atenuado TV no crea una capa offscreen por tarjeta.
        LinearLayout card = new LinearLayout(this) {
            @Override public boolean hasOverlappingRendering() { return false; }
        };
        card.setOrientation(LinearLayout.VERTICAL);
        boolean placeholder = node.optBoolean("is_placeholder");
        card.setFocusable(!placeholder);
        card.setClickable(!placeholder);
        card.setLongClickable(!placeholder);
        card.setEnabled(!placeholder);
        if (placeholder) card.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        if (!placeholder) applyTvFocusStyle(card, true);
        int width = d(142);
        FrameLayout art = new FrameLayout(this);
        art.setBackground(round(PANEL, d(10)));
        JSONArray mosaic = node.optJSONArray("mosaic_images");
        boolean isCollection = node.optString("kind").equals("collection");
        boolean hasMosaic = mosaic != null && mosaic.length() > 0;
        boolean showMosaic = isCollection && hasMosaic &&
                (node.optBoolean("poster_is_assigned")
                        ? prefs.getBoolean(collectionMosaicKey(node), false)
                        : node.optInt("item_count") > 1);
        if (showMosaic) {
            LinearLayout mosaicBox = new LinearLayout(this);
            mosaicBox.setOrientation(LinearLayout.VERTICAL);
            for (int r = 0; r < 2; r++) {
                LinearLayout mosaicRow = new LinearLayout(this);
                for (int c = 0; c < 2; c++) {
                    int index = r * 2 + c;
                    ImageView tile = new ImageView(this);
                    tile.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    showPosterPlaceholder(tile);
                    LinearLayout.LayoutParams tileParams = new LinearLayout.LayoutParams(0, -1, 1);
                    tileParams.setMargins(d(1), d(1), d(1), d(1));
                    mosaicRow.addView(tile, tileParams);
                    if (index < mosaic.length()) showPoster(mosaic.optString(index), tile, lazyPosters);
                }
                mosaicBox.addView(mosaicRow, new LinearLayout.LayoutParams(-1, 0, 1));
            }
            art.addView(mosaicBox, new FrameLayout.LayoutParams(-1, -1));
        } else {
            ImageView poster = new ImageView(this);
            poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
            art.addView(poster, new FrameLayout.LayoutParams(-1, -1));
            showPoster(node.optString("poster_url", ""), poster, lazyPosters);
        }
        boolean incomingPending = node.optBoolean("is_incoming_pending");
        boolean downloading = isNodeDownloadActive(node);
        if (placeholder && !incomingPending && !downloading) {
            View shade = new View(this);
            shade.setBackgroundColor(0x99090A0D);
            art.addView(shade, new FrameLayout.LayoutParams(-1, -1));
            ImageView stampImage = new ImageView(this);
            stampImage.setImageResource(R.drawable.pending_request_stamp);
            stampImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
            stampImage.setAlpha(0.32f);
            stampImage.setRotation(-5f);
            FrameLayout.LayoutParams stampParams = new FrameLayout.LayoutParams(
                    d(180), d(180), Gravity.RIGHT | Gravity.BOTTOM);
            art.addView(stampImage, stampParams);
            stampImage.setTranslationX(d(58));
            stampImage.setTranslationY(d(48));
        }
        if (incomingPending) {
            TextView pendingMove = label(t("Pendiente de mover"), 9, Color.WHITE, true);
            pendingMove.setPadding(d(7), d(5), d(7), d(5));
            pendingMove.setBackground(round(0xDD9B4D00, d(7)));
            FrameLayout.LayoutParams pendingMoveParams = new FrameLayout.LayoutParams(
                    -2, -2, Gravity.TOP | Gravity.RIGHT);
            pendingMoveParams.setMargins(0, d(7), d(7), 0);
            art.addView(pendingMove, pendingMoveParams);
        }
        if (isCollection) {
            TextView collectionIcon = label("▦", 17, Color.WHITE, true);
            collectionIcon.setGravity(Gravity.CENTER);
            collectionIcon.setContentDescription(t("Colección"));
            FrameLayout.LayoutParams collectionParams = new FrameLayout.LayoutParams(d(34), d(34), Gravity.TOP | Gravity.LEFT);
            collectionParams.setMargins(d(6), d(6), 0, 0);
            art.addView(collectionIcon, collectionParams);
        }
        if ("series".equals(node.optString("kind")) && node.optBoolean("incomplete")) {
            TextView incomplete = label("⚠", 17, 0xFF211600, true);
            incomplete.setGravity(Gravity.CENTER);
            incomplete.setContentDescription(t("Serie incompleta"));
            incomplete.setBackground(round(0xFFFFC857, d(18)));
            FrameLayout.LayoutParams incompleteParams = new FrameLayout.LayoutParams(
                    d(32), d(32), Gravity.TOP | Gravity.RIGHT);
            incompleteParams.setMargins(0, d(7), d(7), 0);
            art.addView(incomplete, incompleteParams);
        }
        if (showSeriesFlag && "series".equals(node.optString("kind"))) {
            View seriesMarker = seriesCornerMarker();
            seriesMarker.setContentDescription(t("Serie"));
            FrameLayout.LayoutParams seriesParams = new FrameLayout.LayoutParams(d(36), d(36),
                    Gravity.TOP | Gravity.LEFT);
            art.addView(seriesMarker, seriesParams);
        }
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(width, d(204));
        card.addView(art, ap);
        TextView name = labelRaw(displayTitle(node), 13, Color.WHITE, true);
        name.setMaxLines(2);
        name.setPadding(d(2), d(7), d(2), 0);
        card.addView(name, new LinearLayout.LayoutParams(width, -2));
        String subtitle = cardSubtitle(node);
        if (node.optBoolean("home_show_view_count") && node.optInt("view_count") > 0) {
            String countText = node.optInt("view_count") + " " + t(
                    node.optInt("view_count") == 1 ? "visualización" : "visualizaciones");
            subtitle = subtitle.isEmpty() ? countText : subtitle + " · " + countText;
        }
        TextView meta = label(subtitle, 11, MUTED, false);
        meta.setPadding(d(2), d(3), d(2), 0);
        card.addView(meta);
        if (!placeholder) card.setOnLongClickListener(v -> { showActions(node); return true; });
        boolean seenNode = "episode".equals(node.optString("kind"))
                ? isMediaSeen(node) : isNodeSeen(node);
        if (seenNode) {
            TextView seen = label("✓ " + t("VISTO"), 10, Color.WHITE, true);
            seen.setGravity(Gravity.CENTER);
            seen.setPadding(d(8), d(5), d(8), d(5));
            seen.setBackground(round(0xDD22936F, d(10)));
            FrameLayout.LayoutParams seenParams = new FrameLayout.LayoutParams(-2, -2, Gravity.LEFT | Gravity.BOTTOM);
            seenParams.setMargins(d(7), 0, 0, d(7));
            art.addView(seen, seenParams);
        }
        art.setTag(node);
        updatePosterDownloadOverlay(art, node);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(width, -2);
        cp.setMargins(0, 0, d(12), 0);
        if (!placeholder) card.setOnClickListener(v -> {
            if ("episode".equals(node.optString("kind"))) openSearchEpisodeDetail(node);
            else openNode(node);
        });
        View wrapped = wrap(card, cp);
        wrapped.setTag("catalog-node:" + node.optString("id", ""));
        return wrapped;
    }

    String normalizedDownloadMatch(String value) {
        if (value == null) return "";
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "");
        return normalized;
    }

    String normalizedDownloadPhrase(String value) {
        if (value == null) return "";
        return Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[^a-z0-9]+", " ").trim().replaceAll("\\s+", " ");
    }

    boolean downloadTitlesAreSimilar(String catalogTitle, String downloadTitle) {
        Set<String> ignored = new HashSet<>(Arrays.asList(
                "a", "al", "and", "con", "de", "del", "el", "en", "la", "las",
                "los", "of", "the", "un", "una", "y", "e"
        ));
        List<String> catalogWords = new ArrayList<>();
        List<String> downloadWords = new ArrayList<>();
        for (String word : normalizedDownloadPhrase(catalogTitle).split(" "))
            if (word.length() >= 3 && !ignored.contains(word)) catalogWords.add(word);
        for (String word : normalizedDownloadPhrase(downloadTitle).split(" "))
            if (word.length() >= 3 && !ignored.contains(word)) downloadWords.add(word);
        if (catalogWords.size() < 2 || downloadWords.size() < 2) return false;

        int matches = 0;
        boolean hasDistinctiveMatch = false;
        boolean[] used = new boolean[catalogWords.size()];
        for (String downloadWord : downloadWords) {
            for (int i = 0; i < catalogWords.size(); i++) {
                String catalogWord = catalogWords.get(i);
                if (!used[i] && (catalogWord.equals(downloadWord)
                        || (Math.min(catalogWord.length(), downloadWord.length()) >= 5
                        && editDistanceAtMostOne(catalogWord, downloadWord)))) {
                    used[i] = true;
                    matches++;
                    if (Math.min(catalogWord.length(), downloadWord.length()) >= 5)
                        hasDistinctiveMatch = true;
                    break;
                }
            }
        }
        return hasDistinctiveMatch && matches >= 2
                && matches * 1.0 / downloadWords.size() >= 0.8
                && matches * 1.0 / catalogWords.size() >= 0.5;
    }

    boolean editDistanceAtMostOne(String left, String right) {
        if (Math.abs(left.length() - right.length()) > 1) return false;
        int leftIndex = 0;
        int rightIndex = 0;
        int differences = 0;
        while (leftIndex < left.length() && rightIndex < right.length()) {
            if (left.charAt(leftIndex) == right.charAt(rightIndex)) {
                leftIndex++;
                rightIndex++;
                continue;
            }
            if (++differences > 1) return false;
            if (left.length() > right.length()) leftIndex++;
            else if (right.length() > left.length()) rightIndex++;
            else {
                leftIndex++;
                rightIndex++;
            }
        }
        return differences + (leftIndex < left.length() || rightIndex < right.length() ? 1 : 0) <= 1;
    }

    boolean matchesDownloadName(String nodeKey, String candidateKey,
                                String nodePhrase, String candidatePhrase,
                                boolean series) {
        if (nodeKey.isEmpty() || candidateKey.isEmpty()) return false;
        if (candidateKey.equals(nodeKey)) return true;
        if (!candidateKey.startsWith(nodeKey)) return false;
        String suffix = candidateKey.substring(nodeKey.length());
        if (suffix.matches("^(19|20)\\d{2}.*")) return true;
        return series && (EPISODE_MARKER_PATTERN.matcher(suffix).find()
                || (!nodePhrase.isEmpty() && candidatePhrase.startsWith(nodePhrase + " ")
                && EPISODE_MARKER_PATTERN.matcher(candidatePhrase).find()));
    }

    boolean downloadMatchesNode(JSONObject state, JSONObject node) {
        if (node == null) return false;
        String kind = node.optString("kind", "");
        if (!"movie".equals(kind) && !"series".equals(kind)) return false;
        String currentFile = new File(state.optString("current_file", "")).getName();
        String currentTitle = state.optString("current_title", "");
        String fileKey = normalizedDownloadMatch(currentFile);
        String titleKey = normalizedDownloadMatch(currentTitle);
        String filePhrase = normalizedDownloadPhrase(currentFile);
        String titlePhrase = normalizedDownloadPhrase(currentTitle);
        List<String> nodeKeys = new ArrayList<>();
        nodeKeys.add(normalizedDownloadMatch(displayTitle(node)));
        nodeKeys.add(normalizedDownloadMatch(node.optString("metadata_title", "")));
        nodeKeys.add(normalizedDownloadMatch(node.optString("original_title", "")));
        List<String> nodePhrases = new ArrayList<>();
        nodePhrases.add(normalizedDownloadPhrase(displayTitle(node)));
        nodePhrases.add(normalizedDownloadPhrase(node.optString("metadata_title", "")));
        nodePhrases.add(normalizedDownloadPhrase(node.optString("original_title", "")));
        for (int index = 0; index < nodeKeys.size(); index++) {
            String nodeKey = nodeKeys.get(index);
            String nodePhrase = nodePhrases.get(index);
            if (nodeKey.length() < 5) continue;
            boolean series = "series".equals(kind);
            if (matchesDownloadName(nodeKey, titleKey, nodePhrase, titlePhrase, series)
                    || matchesDownloadName(nodeKey, fileKey, nodePhrase, filePhrase, series)
                    || downloadTitlesAreSimilar(nodePhrase, titlePhrase)
                    || downloadTitlesAreSimilar(nodePhrase, filePhrase))
                return true;
        }
        JSONArray files = node.optJSONArray("files");
        if (files != null) {
            for (int i = 0; i < files.length(); i++) {
                JSONObject file = files.optJSONObject(i);
                if (file == null) continue;
                String known = normalizedDownloadMatch(
                        new File(file.optString("filename", "")).getName());
                if (known.equals(fileKey) || known.equals(titleKey)) return true;
            }
        }
        return false;
    }

    boolean isNodeDownloadActive(JSONObject node) {
        String state = catalogDownloadStatus.optString("status", "idle");
        return ("running".equals(state) || "starting".equals(state))
                && downloadMatchesNode(catalogDownloadStatus, node);
    }

    void updatePosterDownloadOverlay(FrameLayout art, JSONObject node) {
        if (art == null) return;
        View existing = null;
        for (int i = 0; i < art.getChildCount(); i++) {
            View child = art.getChildAt(i);
            if ("telegram-download-progress".equals(child.getTag())) {
                existing = child;
                break;
            }
        }
        JSONObject state = catalogDownloadStatus;
        String downloadState = state.optString("status", "idle");
        double percent = state.optDouble("current_percent", -1.0);
        boolean show = ("running".equals(downloadState) || "starting".equals(downloadState))
                && percent >= 0.0 && downloadMatchesNode(state, node);
        if (!show) {
            if (existing != null) art.removeView(existing);
            return;
        }
        if (existing instanceof DownloadProgressOverlay) {
            ((DownloadProgressOverlay) existing).setProgress(percent);
            return;
        }
        DownloadProgressOverlay overlay = new DownloadProgressOverlay(percent);
        overlay.setTag("telegram-download-progress");
        art.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
    }

    void refreshVisibleDownloadPosters(View view) {
        if (view == null) return;
        if (view instanceof FrameLayout && view.getTag() instanceof JSONObject) {
            updatePosterDownloadOverlay((FrameLayout) view, (JSONObject) view.getTag());
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++)
                refreshVisibleDownloadPosters(group.getChildAt(i));
        }
    }

    View wrap(View view, LinearLayout.LayoutParams params) {
        view.setLayoutParams(params);
        return view;
    }

    String cardSubtitle(JSONObject node) {
        if (node.optBoolean("is_incoming_pending")) {
            if ("episode".equals(node.optString("kind"))) {
                String seriesTitle = node.optString("series_title", "");
                String marker = String.format(java.util.Locale.ROOT, "S%02dE%02d",
                        node.optInt("season_number"), node.optInt("episode_number"));
                return (seriesTitle.isEmpty() ? marker : seriesTitle + " · " + marker)
                        + " · " + t("Pendiente de mover");
            }
            return t("Pendiente de mover");
        }
        if (node.optBoolean("is_placeholder")) {
            if ("season".equals(node.optString("kind"))) {
                String seriesTitle = node.optString("series_title", "");
                String waiting = t("A la espera de ser añadido");
                return seriesTitle.isEmpty() ? waiting : seriesTitle + " · " + waiting;
            }
            String kind = "movie".equals(node.optString("kind")) ? t("Película") : t("Serie");
            String year = node.isNull("year") ? "" : node.optString("year", "");
            String subtitle = kind + (year.isEmpty() ? "" : " · " + year);
            int season = node.optInt("season_number");
            if (season > 0) subtitle += " · " + t("Temporada") + " " + season;
            return subtitle;
        }
        String kind = node.optString("kind");
        if (kind.equals("series")) {
            JSONArray children = node.optJSONArray("children");
            int seasons = 0;
            int pendingSeasons = 0;
            if (children != null) {
                for (int i = 0; i < children.length(); i++) {
                    JSONObject child = children.optJSONObject(i);
                    if (child != null && "season".equals(child.optString("kind"))) {
                        if (child.optBoolean("is_placeholder")) pendingSeasons++;
                        else seasons++;
                    }
                }
            }
            String summary = seasons + (seasons == 1 ? " " + t("temporada") : " " + t("temporadas"));
            if (pendingSeasons > 0)
                summary += " · " + pendingSeasons + " " + t("Pendiente de añadir").toLowerCase();
            return summary;
        }
        if (kind.equals("season")) {
            String seriesTitle = node.optString("series_title", "");
            String season = t("Temporada") + " " + String.format("%02d", node.optInt("season_number"));
            return seriesTitle.isEmpty() ? season : seriesTitle + " · " + season;
        }
        if (kind.equals("episode")) {
            String seriesTitle = node.optString("series_title", "");
            String marker = String.format(java.util.Locale.ROOT, "S%02dE%02d",
                    node.optInt("season_number"), node.optInt("episode_number"));
            return seriesTitle.isEmpty() ? marker : seriesTitle + " · " + marker;
        }
        JSONArray genres = node.optJSONArray("genres");
        if (kind.equals("collection")) {
            int count = node.optInt("item_count");
            String countLabel = count + (count == 1 ? " " + t("título") : " " + t("títulos"));
            if (genres == null || genres.length() == 0) return countLabel;
            List<String> shown = new ArrayList<>();
            for (int i = 0; i < Math.min(2, genres.length()); i++) shown.add(genres.optString(i));
            return countLabel + " · " + join(new JSONArray(shown));
        }
        if (genres != null && genres.length() > 0) {
            List<String> shown = new ArrayList<>();
            for (int i = 0; i < Math.min(2, genres.length()); i++) shown.add(genres.optString(i));
            return join(new JSONArray(shown));
        }
        return kind.equals("movie") ? "Sin género disponible" : "";
    }

    String incompleteSummary(JSONObject node) {
        if (!"series".equals(node.optString("kind")) || !node.optBoolean("incomplete")) return "";
        int seasons = node.optJSONArray("missing_seasons") == null
                ? 0 : node.optJSONArray("missing_seasons").length();
        int episodes = node.optInt("missing_episode_count");
        ArrayList<String> parts = new ArrayList<>();
        if (seasons > 0) parts.add(seasons + " " + t(seasons == 1 ? "temporada" : "temporadas"));
        if (episodes > 0) parts.add(episodes + " " + t(episodes == 1 ? "capítulo" : "capítulos"));
        if (parts.isEmpty()) return t("Serie incompleta");
        return t("Faltan") + " " + android.text.TextUtils.join(" · ", parts);
    }

    GradientDrawable round(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    GradientDrawable gradientRound(int[] colors, int radius) {
        if (isLightInterface() && colors != null && colors.length > 0)
            return round(colors[0], radius);
        GradientDrawable drawable = new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    android.graphics.drawable.Drawable bottomShade(int[] colors) {
        if (isLightInterface()) return new android.graphics.drawable.ColorDrawable(0x99090A0D);
        return new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, colors);
    }

    File imageDiskFile(String url) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(url.getBytes(StandardCharsets.UTF_8));
            StringBuilder name = new StringBuilder();
            for (byte value : digest) name.append(String.format(java.util.Locale.ROOT, "%02x", value & 0xff));
            File directory = new File(getCacheDir(), "zinema-images");
            if (!directory.exists()) directory.mkdirs();
            return new File(directory, name + ".img");
        } catch (Exception ignored) { return null; }
    }

    Bitmap readDiskImage(String url, boolean backdrop) {
        File file = imageDiskFile(url);
        if (file == null || !file.isFile()) return null;
        Bitmap bitmap = decodeSampled(null, file, backdrop);
        if (bitmap == null) file.delete();
        else file.setLastModified(System.currentTimeMillis());
        return bitmap;
    }

    byte[] downloadImage(String url) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(15000);
        connection.setInstanceFollowRedirects(true);
        if (url.startsWith("https://www.euskal-encodings.eus/")) {
            connection.setRequestProperty("Referer", "https://www.euskal-encodings.eus/aurkibidea/filmak");
            connection.setRequestProperty("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8");
        }
        if (url.startsWith(server + "/") && !clientApiToken().isEmpty()) {
            connection.setRequestProperty("Authorization", "Bearer " + clientApiToken());
        }
        try {
            InputStream input = connection.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[16384];
            int count;
            while ((count = input.read(buffer)) != -1) out.write(buffer, 0, count);
            input.close();
            return out.toByteArray();
        } finally { connection.disconnect(); }
    }

    void writeDiskImage(String url, byte[] bytes) {
        File file = imageDiskFile(url);
        if (file == null || bytes == null || bytes.length == 0) return;
        File temporary = new File(file.getParentFile(), file.getName() + ".tmp");
        try {
            FileOutputStream output = new FileOutputStream(temporary);
            output.write(bytes);
            output.close();
            if (!temporary.renameTo(file)) {
                FileOutputStream fallback = new FileOutputStream(file);
                fallback.write(bytes);
                fallback.close();
                temporary.delete();
            }
            file.setLastModified(System.currentTimeMillis());
            trimDiskImageCache(file.getParentFile());
        } catch (Exception ignored) { temporary.delete(); }
    }

    void trimDiskImageCache(File directory) {
        if (directory == null) return;
        File[] files = directory.listFiles((dir, name) -> name.endsWith(".img"));
        if (files == null) return;
        long total = 0;
        for (File file : files) total += file.length();
        if (total <= IMAGE_DISK_CACHE_MAX_BYTES) return;
        java.util.Arrays.sort(files,
                (left, right) -> Long.compare(left.lastModified(), right.lastModified()));
        for (File file : files) {
            if (total <= IMAGE_DISK_CACHE_MAX_BYTES) break;
            long size = file.length();
            if (file.delete()) total -= size;
        }
    }

    void showPosterPlaceholder(ImageView target) {
        if (target != null) target.setImageResource(R.drawable.ic_poster_placeholder);
    }

    void loadImage(String path, ImageView target, boolean backdrop) {
        loadImage(path, target, backdrop, "");
    }

    void loadImage(String path, ImageView target, boolean backdrop, String fallbackPath) {
        if (path == null || path.trim().isEmpty() || "null".equalsIgnoreCase(path.trim())) {
            deferredImageRequests.remove(target);
            requestedImages.remove(target);
            target.setTag(null);
            if (fallbackPath != null && !fallbackPath.trim().isEmpty()
                    && !"null".equalsIgnoreCase(fallbackPath.trim()))
                loadImage(fallbackPath, target, backdrop, "");
            else showPosterPlaceholder(target);
            return;
        }
        String url = path.startsWith("http") ? path : server + (path.startsWith("/") ? path : "/" + path);
        if (url.equals(requestedImages.get(target))) return;
        if (!isImageVisible(target)) {
            requestedImages.remove(target);
            showPosterPlaceholder(target);
            target.setTag(url);
            deferredImageRequests.put(target, new String[]{path, Boolean.toString(backdrop),
                    fallbackPath == null ? "" : fallbackPath});
            watchDeferredImageScroll(target);
            target.post(() -> loadDeferredImageIfVisible(target));
            return;
        }
        deferredImageRequests.remove(target);
        target.setTag(url);
        requestedImages.put(target, url);
        String cacheKey = backdrop ? url + "#b" : url;
        Bitmap cached = imageCache.get(cacheKey);
        if (cached != null) { target.setImageBitmap(cached); return; }
        showPosterPlaceholder(target);
        List<ImageView> pending = pendingImageTargets.get(cacheKey);
        if (pending != null) {
            pending.add(target);
            return;
        }
        pending = new ArrayList<>();
        pending.add(target);
        pendingImageTargets.put(cacheKey, pending);
        imageIo.execute(() -> {
            Bitmap bitmap = null;
            try {
                bitmap = readDiskImage(url, backdrop);
                if (bitmap == null) {
                    byte[] bytes = downloadImage(url);
                    bitmap = decodeSampled(bytes, null, backdrop);
                    if (bitmap != null) writeDiskImage(url, bytes);
                }
            } catch (Exception ignored) {
            }
            Bitmap result = bitmap;
            runOnUiThread(() -> {
                List<ImageView> targets = pendingImageTargets.remove(cacheKey);
                if (targets == null) return;
                if (result != null) imageCache.put(cacheKey, result);
                for (ImageView image : targets) {
                    if (!url.equals(image.getTag())) continue;
                    if (result != null) image.setImageBitmap(result);
                    else if (fallbackPath != null && !fallbackPath.isEmpty()
                            && !fallbackPath.equals(path))
                        loadImage(fallbackPath, image, backdrop, "");
                    else showPosterPlaceholder(image);
                }
            });
        });
    }

    boolean isImageVisible(ImageView target) {
        if (target == null || target.getVisibility() != View.VISIBLE || target.getAlpha() <= 0f) return false;
        Rect visible = new Rect();
        return target.getGlobalVisibleRect(visible) && visible.width() > 0 && visible.height() > 0;
    }

    /** Un único listener de scroll para toda la ventana (antes había uno por carátula). */
    void watchDeferredImageScroll(ImageView target) {
        if (!deferredScanListenerInstalled) {
            android.view.ViewTreeObserver observer = getWindow().getDecorView().getViewTreeObserver();
            if (observer.isAlive()) {
                observer.addOnScrollChangedListener(this::scheduleDeferredImageScan);
                deferredScanListenerInstalled = true;
            }
        }
    }

    void scheduleDeferredImageScan() {
        if (deferredScanPending || deferredImageRequests.isEmpty()) return;
        deferredScanPending = true;
        getWindow().getDecorView().postDelayed(() -> {
            deferredScanPending = false;
            if (deferredImageRequests.isEmpty()) return;
            for (ImageView image : new ArrayList<>(deferredImageRequests.keySet()))
                loadDeferredImageIfVisible(image);
        }, 90L);
    }

    void scheduleLazyScan() {
        if (lazyScanPending) return;
        lazyScanPending = true;
        getWindow().getDecorView().postDelayed(() -> {
            lazyScanPending = false;
            loadVisibleLazyRows();
        }, 90L);
    }

    void loadDeferredImageIfVisible(ImageView target) {
        String[] request = deferredImageRequests.get(target);
        if (request == null || !isImageVisible(target)) return;
        loadImage(request[0], target, Boolean.parseBoolean(request[1]), request[2]);
    }

    void showPoster(String path, ImageView target, boolean lazy) {
        showPosterPlaceholder(target);
        if (!lazy) {
            loadImage(path, target, false);
            return;
        }
        if (path == null || path.trim().isEmpty() || "null".equalsIgnoreCase(path.trim())) {
            return;
        }
        String url = path.startsWith("http") ? path : server + (path.startsWith("/") ? path : "/" + path);
        target.setTag(url);
        Bitmap cached = imageCache.get(url);
        if (cached != null) {
            target.setImageBitmap(cached);
            requestedImages.put(target, url);
        }
    }

    void installLazyRowScroll(HorizontalScrollView horizontal) {
        horizontal.setOnScrollChangeListener((View view, int x, int y, int oldX, int oldY) ->
                loadLazyRow(horizontal));
        horizontal.post(() -> loadLazyRow(horizontal));
    }

    void loadVisibleLazyRows() {
        View root = page == null ? content : page;
        if (root != null) loadVisibleLazyRowsIn(root);
    }

    void loadVisibleLazyRowsIn(View view) {
        if (view instanceof HorizontalScrollView) {
            Object tag = view.getTag();
            if ("zinema-lazy-posters".equals(tag) || "zinema-lazy-cast".equals(tag)) {
                loadLazyRow((HorizontalScrollView) view);
                return;
            }
            if (tag instanceof String && ((String) tag).startsWith("zinema-recommendations-")) {
                HorizontalScrollView row = (HorizontalScrollView) view;
                loadLazyRow(row);
                requestRecommendationsIfVisible(row, false);
                return;
            }
        }
        if (view instanceof ImageView) {
            ImageView image = (ImageView) view;
            if (deferredImageRequests.containsKey(image)) {
                loadDeferredImageIfVisible(image);
            } else if (!requestedImages.containsKey(image)) {
                Object value = image.getTag();
                if (value instanceof String && ((String) value).startsWith("http")) {
                    if (isImageVisible(image)) loadImage((String) value, image, false);
                }
            }
            return;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) loadVisibleLazyRowsIn(group.getChildAt(i));
        }
    }

    void loadLazyRow(HorizontalScrollView horizontal) {
        Rect visible = new Rect();
        if (!horizontal.getGlobalVisibleRect(visible) || horizontal.getChildCount() == 0) return;
        ViewGroup cards = (ViewGroup) horizontal.getChildAt(0);
        int cardStep = cards.getChildCount() == 0 ? d(154) : cards.getChildAt(0).getWidth() + d(10);
        // Keep the image queue close to the viewport so scrolling stays responsive on TV.
        int end = horizontal.getScrollX() + horizontal.getWidth() + cardStep;
        for (int i = 0; i < cards.getChildCount(); i++) {
            View card = cards.getChildAt(i);
            if (card.getRight() >= horizontal.getScrollX() && card.getLeft() <= end) {
                loadDeferredPosters(card);
            }
        }
    }

    void loadDeferredPosters(View view) {
        if (view instanceof ImageView) {
            Object value = view.getTag();
            if (value instanceof String && ((String) value).startsWith("http")) {
                loadImage((String) value, (ImageView) view, false);
            }
            return;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) loadDeferredPosters(group.getChildAt(i));
        }
    }

    void openLibrary(String library) {
        detailOpenGeneration++;
        leaveStartupHomeWait();
        libraryMode = true;
        showingDetail = false;
        lastSearchQuery = null;
        selectedSection = library;
        currentLibrary = library;
        breadcrumbs.clear();
        breadcrumbScrollPositions.clear();
        restoreCachedSectionRequested = true;
        buildShell(library.equals("movies") ? "Películas" : "Series");
        if (homeViewRestoredInShell) {
            return;
        }
        List<JSONObject> cached = getCachedCatalogList(library, null);
        if (cached != null) {
            renderListing(library.equals("movies") ? "Películas" : "Series", cached);
            return;
        }
        showLoading("Cargando catálogo…");
        io.execute(() -> {
            try {
                JSONArray rows = getArray("/api/v1/catalog?library=" + library);
                List<JSONObject> nodes = toList(rows);
                sortNewestFirst(nodes);
                runOnUiThread(() -> {
                    putCatalogList(library, null, nodes);
                    renderListing(library.equals("movies") ? "Películas" : "Series", nodes);
                });
            } catch (Exception e) { runOnUiThread(() -> renderError(e.getMessage())); }
        });
    }

    void renderListing(String title, List<JSONObject> nodes) {
        renderListing(title, "Explora tu biblioteca", nodes);
    }

    void renderListing(String title, String subtitle, List<JSONObject> nodes) {
        nodes = filterKidCatalog(nodes);
        currentListingTitle = title;
        currentListingSubtitle = subtitle;
        currentListingNodes = nodes == null ? new ArrayList<>() : new ArrayList<>(nodes);
        content.removeAllViews();
        boolean showAlphabet = breadcrumbs.isEmpty() && libraryMode
                && ("movies".equals(selectedSection) || "series".equals(selectedSection));
        boolean showGenreFilter = showAlphabet
                && ("movies".equals(selectedSection) || "series".equals(selectedSection));
        List<JSONObject> alphabetized = new ArrayList<>(nodes);
        if (showAlphabet) sortAlphabetically(alphabetized);
        List<JSONObject> visibleNodes = nodes;
        if (showAlphabet) visibleNodes = alphabetized;
        Set<String> selected = null;
        if (showGenreFilter) {
            String library = selectedSection;
            selected = selectedGenresByLibrary.get(library);
            if (selected == null) {
                selected = new HashSet<>();
                selectedGenresByLibrary.put(library, selected);
            }
            visibleNodes = filterByGenres(alphabetized, selected);
            addLibraryListingHeader(title, subtitle, library, nodes, selected);
        } else {
            JSONObject collection = breadcrumbs.isEmpty() ? null : breadcrumbs.get(breadcrumbs.size() - 1);
            if (collection != null && "collection".equals(collection.optString("kind")))
                addCollectionListingHeader(collection, title, subtitle);
            else addSectionHeader(title, subtitle);
        }
        addGrid(visibleNodes, true);
        boolean showAlphabetRail = showAlphabet && alphabetVisible;
        content.setPadding(0, 0, showAlphabetRail ? d(42) : 0, d(28));
        if (showAlphabetRail) addAlphabetRail(); else removeAlphabetRail();
        if (alphabetToggleButton != null) {
            alphabetToggleButton.setVisibility(showAlphabet ? View.VISIBLE : View.GONE);
            alphabetToggleButton.setAlpha(alphabetVisible ? 1f : 0.72f);
            alphabetToggleButton.setSelected(alphabetVisible);
            updateAlphabetToggleAppearance();
        }
        if (visibleNodes.isEmpty()) {
            addEmpty(showGenreFilter && selected != null && !selected.isEmpty()
                    ? "No hay títulos que coincidan con los géneros seleccionados."
                    : "No hay títulos en esta sección.");
        }
        restoreListingScrollIfPending();
        restorePendingFocus();
        refreshPlaybackCapacityUi();
        rememberCurrentSectionView();
    }

    void toggleAlphabet() {
        if (currentListingNodes == null || contentScroller == null) return;
        alphabetVisible = !alphabetVisible;
        pendingListingRestoreY = contentScroller.getScrollY();
        renderListing(currentListingTitle, currentListingSubtitle, currentListingNodes);
    }

    void updateAlphabetToggleAppearance() {
        if (!(alphabetToggleButton instanceof ViewGroup)) return;
        ViewGroup button = (ViewGroup) alphabetToggleButton;
        if (button.getChildCount() < 2 || !(button.getChildAt(0) instanceof TextView)) return;
        TextView label = (TextView) button.getChildAt(0);
        label.setTextColor(alphabetVisible ? Color.WHITE : MUTED);
        View indicator = button.getChildAt(1);
        indicator.setBackground(round(alphabetVisible ? RED : Color.TRANSPARENT, d(2)));
    }

    void restoreListingScrollIfPending() {
        if (pendingListingRestoreY < 0 || contentScroller == null) return;
        int restoreY = pendingListingRestoreY;
        pendingListingRestoreY = -1;
        contentScroller.post(() -> contentScroller.scrollTo(0, restoreY));
    }

    void addAlphabetRail() {
        removeAlphabetRail();
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setBackground(round(0xBB151923, d(18)));
        LinearLayout letters = new LinearLayout(this);
        letters.setOrientation(LinearLayout.VERTICAL);
        letters.setPadding(d(3), d(6), d(3), d(6));
        String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ#";
        for (int i = 0; i < alphabet.length(); i++) {
            char letter = alphabet.charAt(i);
            boolean available = alphabetAnchors.containsKey(letter);
            TextView key = labelRaw(String.valueOf(letter), 11,
                    available ? Color.WHITE : 0xFF666B77, true);
            key.setGravity(Gravity.CENTER);
            key.setFocusable(available);
            key.setClickable(available);
            if (available) {
                key.setOnClickListener(v -> {
                    View anchor = alphabetAnchors.get(letter);
                    if (anchor != null && contentScroller != null) {
                        contentScroller.smoothScrollTo(0, viewTopInContent(anchor));
                        anchor.requestFocus();
                    }
                });
                applyTvFocusStyle(key, false);
            }
            letters.addView(key, new LinearLayout.LayoutParams(-1, d(21)));
        }
        scroll.addView(letters);
        int railHeight = Math.max(d(200), Math.min(d(620),
                getResources().getDisplayMetrics().heightPixels - d(120)));
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(d(38), railHeight,
                Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        params.rightMargin = d(5);
        frame.addView(scroll, params);
        alphabetRail = scroll;
    }

    void removeAlphabetRail() {
        if (alphabetRail != null && alphabetRail.getParent() instanceof ViewGroup)
            ((ViewGroup) alphabetRail.getParent()).removeView(alphabetRail);
        alphabetRail = null;
    }

    int viewTopInContent(View target) {
        int top = 0;
        View current = target;
        while (current != null && current != content) {
            top += current.getTop();
            if (!(current.getParent() instanceof View)) break;
            current = (View) current.getParent();
        }
        return Math.max(0, top);
    }

    void addLibraryListingHeader(String title, String subtitle, String library,
                                 List<JSONObject> allNodes, Set<String> selected) {
        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setPadding(d(20), d(12), d(20), d(4));
        TextView heading = label(title, 27, Color.WHITE, true);
        headerRow.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        Button genreButton = actionButton(genreFilterButtonText(selected.size()), false);
        genreButton.setTextSize(12);
        genreButton.setMinHeight(d(42));
        headerRow.addView(genreButton, new LinearLayout.LayoutParams(-2, d(42)));
        genreButton.setOnClickListener(v -> showLibraryGenrePicker(
                library, title, subtitle, allNodes, genreButton));
        content.addView(headerRow);
        TextView sub = label(subtitle, 14, MUTED, false);
        sub.setPadding(d(20), 0, d(20), d(18));
        content.addView(sub);
    }

    String genreFilterButtonText(int selectedCount) {
        return selectedCount == 0 ? t("Todos los géneros")
                : t("Géneros") + " · " + selectedCount;
    }

    List<String> availableGenres(List<JSONObject> nodes) {
        Map<String, String> unique = new HashMap<>();
        for (JSONObject node : nodes) {
            JSONArray genres = node.optJSONArray("genres");
            if (genres == null) continue;
            for (int i = 0; i < genres.length(); i++) {
                String genre = genres.optString(i, "").trim();
                if (!genre.isEmpty() && !unique.containsKey(normalizeGenre(genre)))
                    unique.put(normalizeGenre(genre), genre);
            }
        }
        List<String> result = new ArrayList<>(unique.values());
        Collections.sort(result, String.CASE_INSENSITIVE_ORDER);
        return result;
    }

    List<JSONObject> filterByGenres(List<JSONObject> nodes, Set<String> selected) {
        if (selected.isEmpty()) return nodes;
        List<JSONObject> filtered = new ArrayList<>();
        for (JSONObject node : nodes) {
            if (node.optBoolean("is_placeholder")) {
                filtered.add(node);
                continue;
            }
            JSONArray genres = node.optJSONArray("genres");
            if (genres == null) continue;
            boolean matches = false;
            for (int i = 0; i < genres.length(); i++) {
                if (selected.contains(normalizeGenre(genres.optString(i, "")))) {
                    matches = true;
                    break;
                }
            }
            if (matches) filtered.add(node);
        }
        return filtered;
    }

    void showLibraryGenrePicker(String library, String title, String subtitle,
                                List<JSONObject> nodes, Button button) {
        List<String> options = availableGenres(nodes);
        Set<String> selected = selectedGenresByLibrary.get(library);
        if (selected == null) selected = new HashSet<>();
        boolean[] checked = new boolean[options.size()];
        String[] displayLabels = new String[options.size()];
        for (int i = 0; i < options.size(); i++) {
            checked[i] = selected.contains(normalizeGenre(options.get(i)));
            displayLabels[i] = genreLabel(options.get(i));
        }
        AlertDialog.Builder dialog = new AlertDialog.Builder(this)
                .setTitle(t("Filtrar por género"))
                .setMultiChoiceItems(displayLabels, checked, (d, which, isChecked) ->
                        checked[which] = isChecked)
                .setPositiveButton(t("Aplicar"), (d, which) -> {
                    Set<String> updated = new HashSet<>();
                    for (int i = 0; i < options.size(); i++) {
                        if (checked[i]) updated.add(normalizeGenre(options.get(i)));
                    }
                    selectedGenresByLibrary.put(library, updated);
                    button.setText(genreFilterButtonText(updated.size()));
                    renderListing(title, subtitle, nodes);
                })
                .setNegativeButton(t("Cancelar"), null)
                .setNeutralButton(t("Limpiar"), (d, which) -> {
                    selectedGenresByLibrary.put(library, new HashSet<>());
                    button.setText(genreFilterButtonText(0));
                    renderListing(title, subtitle, nodes);
                });
        dialog.show();
    }

    void addSectionHeader(String title, String subtitle) {
        TextView h = label(title, 27, Color.WHITE, true);
        h.setPadding(d(20), d(16), d(20), d(4));
        content.addView(h);
        TextView sub = label(subtitle, 14, MUTED, false);
        sub.setPadding(d(20), 0, d(20), d(18));
        content.addView(sub);
    }

    void addGrid(List<JSONObject> nodes) { addGrid(nodes, false); }

    void addGrid(List<JSONObject> nodes, boolean progressive) {
        final LinearLayout target = content;
        alphabetAnchors.clear();
        boolean reserveAlphabetRail = alphabetVisible && libraryMode && !showingDetail
                && breadcrumbs.isEmpty()
                && ("movies".equals(selectedSection) || "series".equals(selectedSection));
        int screenWidthDp = Math.round(getResources().getDisplayMetrics().widthPixels
                / getResources().getDisplayMetrics().density);
        int availableWidthDp = screenWidthDp - 32 - (reserveAlphabetRail ? 42 : 0);
        int columns = isTelevision()
                ? Math.max(2, Math.min(6, availableWidthDp / 160))
                : (getResources().getConfiguration().orientation == 2 ? 5 : 2);
        int gridWidth = getResources().getDisplayMetrics().widthPixels - d(32)
                - (reserveAlphabetRail ? d(42) : 0);
        int cellWidth = Math.max(1, (gridWidth - d(columns * 8)) / columns);
        // Construir cientos de tarjetas de golpe bloquea la UI (sobre todo en TV y al volver con Atrás):
        // se pintan primero las filas necesarias y el resto se añade por tandas entre fotogramas.
        int rowHeight = d(262);
        int screenHeight = getResources().getDisplayMetrics().heightPixels;
        int neededRows = 4 + (screenHeight / Math.max(1, rowHeight));
        if (pendingListingRestoreY > 0) neededRows = Math.max(neededRows,
                (pendingListingRestoreY + screenHeight) / Math.max(1, rowHeight) + 2);
        if (!pendingFocusRestoreTag.isEmpty()) {
            for (int i = 0; i < nodes.size(); i++) {
                String nodeId = nodes.get(i).optString("id", "");
                if (!nodeId.isEmpty() && pendingFocusRestoreTag.endsWith(nodeId)) {
                    neededRows = Math.max(neededRows, i / columns + 3);
                    break;
                }
            }
        }
        int syncCount = (!progressive || reserveAlphabetRail || nodes.size() <= 60) ? nodes.size() : neededRows * columns;
        final View[] firstRow = new View[1];
        final LinearLayout[] lastRow = new LinearLayout[1];
        final int token = ++nextGridBuildToken;
        gridBuildTokensByContent.put(target, token);
        appendGridRows(target, nodes, 0, syncCount, columns, cellWidth, firstRow, lastRow);
        if (syncCount < nodes.size()) {
            final int batch = columns * 3;
            Runnable next = new Runnable() {
                int from = syncCount;
                @Override public void run() {
                    if (!Integer.valueOf(token).equals(gridBuildTokensByContent.get(target))
                            || firstRow[0] == null || firstRow[0].getParent() != target
                            || isFinishing()) return;
                    int to = Math.min(nodes.size(), from + batch);
                    appendGridRows(target, nodes, from, to, columns, cellWidth, firstRow, lastRow);
                    from = to;
                    if (from < nodes.size()) target.postDelayed(this, 16L);
                }
            };
            target.postDelayed(next, 16L);
        }
    }

    int nextGridBuildToken;
    final Map<LinearLayout, Integer> gridBuildTokensByContent = new WeakHashMap<>();

    void appendGridRows(LinearLayout target, List<JSONObject> nodes, int from, int to,
                        int columns, int cellWidth, View[] firstRow, LinearLayout[] lastRow) {
        LinearLayout row = from % columns == 0 ? null : lastRow[0];
        CachedSectionView cachedSection = null;
        for (CachedSectionView cached : sectionViewCache.values()) {
            if (cached.content == target) { cachedSection = cached; break; }
        }
        for (int index = from; index < to; index++) {
            JSONObject node = nodes.get(index);
            if (index % columns == 0 || row == null) {
                row = new LinearLayout(this);
                row.setGravity(Gravity.TOP);
                row.setClipChildren(false);
                row.setPadding(d(16), 0, d(16), d(14));
                row.setTag("alphabet-anchor:" + alphabetInitial(displayTitle(node)));
                target.addView(row, new LinearLayout.LayoutParams(-1, -2));
                if (firstRow[0] == null) firstRow[0] = row;
            }
            View card = posterCard(node);
            char initial = alphabetInitial(displayTitle(node));
            if (target == content && !alphabetAnchors.containsKey(initial))
                alphabetAnchors.put(initial, card);
            if (cachedSection != null && !cachedSection.alphabetAnchors.containsKey(initial))
                cachedSection.alphabetAnchors.put(initial, card);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(cellWidth, -2);
            p.setMargins(d(4), 0, d(4), 0);
            row.addView(card, p);
        }
        lastRow[0] = row;
    }

    void openNode(JSONObject node) {
        if (node == null || node.optBoolean("is_placeholder")) return;
        leaveStartupHomeWait();
        if (!isKidAllowedNode(node)) {
            Toast.makeText(this, t("Este contenido no está disponible en un perfil infantil."), Toast.LENGTH_LONG).show();
            return;
        }
        String kind = node.optString("kind");
        String sourceRootSection = rootSectionCacheKey();
        if (!sourceRootSection.isEmpty()) rememberCurrentSectionView();
        String sourceFocusTag = focusedTagWithPrefix("catalog-node:");
        if (sourceFocusTag.isEmpty()) sourceFocusTag = focusedTagWithPrefix("recommendation:");
        if (kind.equals("collection")) {
            showingDetail = false;
            if (backButton != null) backButton.setVisibility(View.VISIBLE);
            breadcrumbScrollPositions.add(contentScroller == null ? 0 : contentScroller.getScrollY());
            breadcrumbFocusTags.add(sourceFocusTag);
            breadcrumbs.add(node);
            currentLibrary = node.optString("library", currentLibrary);
            if (!sourceRootSection.isEmpty()) {
                restoreCachedSectionRequested = false;
                buildShell(displayTitle(node));
            }
            showCollectionContents(node);
        } else {
            if (!libraryMode && breadcrumbs.isEmpty() && lastSearchQuery == null) {
                if ("series".equals(kind)) selectedSection = "series";
                else if ("movie".equals(kind)) selectedSection = "movies";
                refreshNavSelection();
            }
            String requestedDetailId = node.optString("id", "");
            int requestGeneration = ++detailOpenGeneration;
            detailNodeId = requestedDetailId;
            detailReturnScrollY = contentScroller == null ? 0 : contentScroller.getScrollY();
            detailReturnFocusTag = sourceFocusTag;
            showingDetail = true;
            if (backButton != null) backButton.setVisibility(View.VISIBLE);
            restoreCachedSectionRequested = false;
            buildShell(displayTitle(node));
            io.execute(() -> {
                try {
                    JSONObject full = getCatalogNode(requestedDetailId);
                    runOnUiThread(() -> {
                        if (requestGeneration != detailOpenGeneration || !showingDetail
                                || !requestedDetailId.equals(detailNodeId)) return;
                        renderDetail(full);
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        if (requestGeneration != detailOpenGeneration || !showingDetail
                                || !requestedDetailId.equals(detailNodeId)) return;
                        renderError(e.getMessage());
                    });
                }
            });
            showLoading("Cargando ficha…");
        }
    }

    void showCollectionContents(JSONObject collection) {
        String listingLibrary = currentLibrary;
        String collectionId = collection.optString("id");
        List<JSONObject> cached = getCachedCatalogList(listingLibrary, collectionId);
        if (cached != null) {
            renderListing(displayTitle(collection), collectionSubtitle(cached), cached);
            return;
        }
        showLoading("Abriendo " + displayTitle(collection) + "…");
        io.execute(() -> {
            try {
                JSONArray children = getArray("/api/v1/catalog?library=" + listingLibrary +
                        "&parent_id=" + enc(collectionId));
                List<JSONObject> items = toList(children);
                runOnUiThread(() -> {
                    putCatalogList(listingLibrary, collectionId, items);
                    renderListing(displayTitle(collection), collectionSubtitle(items), items);
                });
            } catch (Exception e) { runOnUiThread(() -> renderError(e.getMessage())); }
        });
    }

    JSONObject postJson(String path) throws Exception {
        String token = clientApiToken();
        if (token.isEmpty()) throw new Exception("Configura la clave de acceso a la API en Ajustes.");
        HttpURLConnection connection = (HttpURLConnection) new URL(server + path).openConnection();
        connection.setRequestMethod("POST");
        connection.setConnectTimeout(12000);
        connection.setReadTimeout(20000);
        connection.setDoOutput(true);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("Authorization", "Bearer " + token);
        connection.getOutputStream().close();
        int status = connection.getResponseCode();
        InputStream input = status < 400 ? connection.getInputStream() : connection.getErrorStream();
        String body = readText(input);
        connection.disconnect();
        if (status < 200 || status >= 300) {
            String detail = "";
            try { detail = new JSONObject(body).optString("detail", ""); }
            catch (JSONException ignored) { }
            throw new Exception(detail.isEmpty() ? "HTTP " + status : detail);
        }
        return new JSONObject(body);
    }

    JSONObject postJson(String path, JSONObject payload) throws Exception {
        String token = clientApiToken();
        if (token.isEmpty()) throw new Exception("Configura la clave de acceso a la API en Ajustes.");
        HttpURLConnection connection = (HttpURLConnection) new URL(server + path).openConnection();
        connection.setRequestMethod("POST");
        connection.setConnectTimeout(12000);
        connection.setReadTimeout(45000);
        connection.setDoOutput(true);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("Authorization", "Bearer " + token);
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        connection.getOutputStream().write(payload.toString().getBytes(StandardCharsets.UTF_8));
        int status = connection.getResponseCode();
        InputStream input = status < 400 ? connection.getInputStream() : connection.getErrorStream();
        String body = readText(input);
        connection.disconnect();
        if (status < 200 || status >= 300) {
            String detail = "";
            try { detail = new JSONObject(body).optString("detail", ""); }
            catch (JSONException ignored) { }
            throw new Exception(detail.isEmpty() ? "HTTP " + status : detail);
        }
        return new JSONObject(body);
    }

    interface StyledActionHandler { void run(int selected); }

    void showStyledActionDialog(String title, List<String> options, StyledActionHandler handler) {
        AlertDialog dialog = new AlertDialog.Builder(this).create();
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.TRANSPARENT);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(d(18), d(18), d(18), d(14));
        GradientDrawable panelBg = isLightInterface()
                ? round(isActiveKidProfile() ? 0xFF253B78 : 0xFF1C2332,
                        d(isActiveKidProfile() ? 26 : 20))
                : new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                        isActiveKidProfile()
                                ? new int[]{0xFF253B78, 0xFF663A87, 0xFF146E82}
                                : new int[]{0xFF1C2332, 0xFF211B2B});
        if (!isLightInterface()) panelBg.setCornerRadius(d(isActiveKidProfile() ? 26 : 20));
        panel.setBackground(panelBg);
        TextView heading = label(title, 21, Color.WHITE, true);
        heading.setPadding(d(4), d(2), d(4), d(14));
        panel.addView(heading);
        for (int i = 0; i < options.size(); i++) {
            final int index = i;
            LinearLayout option = new LinearLayout(this);
            option.setGravity(Gravity.CENTER_VERTICAL);
            option.setPadding(d(14), d(4), d(14), d(4));
            GradientDrawable optionBg = isLightInterface()
                    ? round(isActiveKidProfile() ? 0xFF3478A5 : 0xFF342737,
                            d(isActiveKidProfile() ? 18 : 12))
                    : new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                            isActiveKidProfile()
                                    ? new int[]{0xFF3478A5, 0xFF7650A5}
                                    : new int[]{0xFF342737, 0xFF252D3D});
            if (!isLightInterface()) optionBg.setCornerRadius(d(isActiveKidProfile() ? 18 : 12));
            option.setBackground(optionBg);
            option.setFocusable(true);
            option.setClickable(true);
            TextView symbol = labelRaw("✦", 18,
                    isActiveKidProfile() ? (i % 2 == 0 ? 0xFFFFD166 : 0xFF9EF4E2)
                            : (i == 0 ? 0xFFFF858C : 0xFFB7C4E1), true);
            symbol.setGravity(Gravity.CENTER);
            option.addView(symbol, new LinearLayout.LayoutParams(d(34), d(48)));
            TextView text = label(t(options.get(i)), 15, Color.WHITE, true);
            text.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(0, d(52), 1);
            textParams.leftMargin = d(8);
            option.addView(text, textParams);
            applyTvFocusStyle(option, false);
            option.setOnClickListener(v -> { dialog.dismiss(); handler.run(index); });
            LinearLayout.LayoutParams optionParams = new LinearLayout.LayoutParams(-1, -2);
            optionParams.bottomMargin = d(8);
            panel.addView(option, optionParams);
        }
        scroll.addView(panel);
        dialog.setView(scroll);
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                    new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setDimAmount(0.58f);
        }
        if (isTelevision() && panel.getChildCount() > 1) panel.getChildAt(1).requestFocus();
    }

    void showActions(JSONObject node) {
        if (node == null || node.optBoolean("is_placeholder")) return;
        List<String> actions = new ArrayList<>();
        List<Runnable> handlers = new ArrayList<>();
        String kind = node.optString("kind");
        boolean favorite = isFavorite(node);
        actions.add(favorite ? "Quitar de favoritos" : "Añadir a favoritos");
        handlers.add(() -> toggleFavorite(node));
        if ("series".equals(kind)) {
            actions.add("Ver temporadas");
            handlers.add(() -> showSeriesSeasons(node, false));
        }
        if (kind.equals("movie") || kind.equals("series")) {
            actions.add("Modo de reproducción");
            handlers.add(() -> showNodePlaybackMode(node));
            actions.add("Marcar como visto");
            handlers.add(() -> setNodeWatched(node, true));
            actions.add("Marcar como no visto");
            handlers.add(() -> setNodeWatched(node, false));
            if (kind.equals("series") && node.optBoolean("incomplete")) {
                actions.add(t("Pedir temporadas restantes"));
                handlers.add(() -> requestRemainingSeasons(node));
            }
            if (canAccessAdminTools()) {
                actions.add("Reintentar metadata (TMDb)");
                handlers.add(() -> retryMetadata(node));
                actions.add("series".equals(kind) ? "Borrar serie completa" : "Borrar película");
                handlers.add(() -> confirmDeleteCatalogNode(node));
            }
        }
        if (kind.equals("collection") && node.optBoolean("poster_is_assigned")) {
            boolean showingMosaic = prefs.getBoolean(collectionMosaicKey(node), false);
            actions.add(showingMosaic ? "Usar póster manual" : "Usar mosaico de pósters");
            handlers.add(() -> {
                prefs.edit().putBoolean(collectionMosaicKey(node), !showingMosaic).apply();
                refreshPosterCard(node);
            });
        }
        if (canAccessAdminTools()) {
            actions.add("Metadata manual");
            handlers.add(() -> showMetadataEditor(node, new JSONArray()));
        }
        if (actions.isEmpty()) return;
        showStyledActionDialog(t("Acciones"), actions, index -> handlers.get(index).run());
    }

    void requestRemainingSeasons(JSONObject seriesNode) {
        String seriesId = seriesNode.optString("id", "");
        if (seriesId.isEmpty() || !"series".equals(seriesNode.optString("kind"))) return;
        new AlertDialog.Builder(this)
                .setTitle(t("Pedir temporadas restantes"))
                .setMessage(t("Enviar una solicitud para las temporadas o capítulos que faltan de ")
                        + displayTitle(seriesNode) + "?")
                .setNegativeButton(t("Cancelar"), null)
                .setPositiveButton(t("Enviar solicitud"), (dialog, which) -> {
                    JSONObject payload = new JSONObject();
                    try {
                        payload.put("request_type", "remaining_seasons");
                        payload.put("catalog_node_id", seriesId);
                    } catch (JSONException ignored) { return; }
                    io.execute(() -> {
                        try {
                            postJson("/api/v1/content-requests", payload);
                            runOnUiThread(() -> Toast.makeText(this,
                                    t("Solicitud enviada a administración."), Toast.LENGTH_LONG).show());
                        } catch (Exception e) {
                            runOnUiThread(() -> Toast.makeText(this,
                                    t("No se pudo enviar la solicitud: ") + e.getMessage(),
                                    Toast.LENGTH_LONG).show());
                        }
                    });
                }).show();
    }

    void requestSeason(JSONObject seriesNode, JSONObject season, TextView requestBadge) {
        requestSeasonContent(seriesNode, season, true, requestBadge);
    }

    void requestMissingSeasonEpisodes(JSONObject seriesNode, JSONObject season, TextView requestBadge) {
        requestSeasonContent(seriesNode, season, false, requestBadge);
    }

    void requestSeasonContent(JSONObject seriesNode, JSONObject season, boolean wholeSeason,
                              TextView requestBadge) {
        String seriesId = seriesNode == null ? "" : seriesNode.optString("id", "");
        int seasonNumber = season == null ? 0 : season.optInt("season_number");
        if (seriesId.isEmpty() || seasonNumber <= 0) return;
        String seasonLabel = t("Temporada") + " "
                + String.format(java.util.Locale.ROOT, "%02d", seasonNumber);
        String title = wholeSeason ? t("Pedir temporada completa") : t("Pedir capítulos restantes");
        String message = wholeSeason
                ? displayTitle(seriesNode) + " · " + seasonLabel
                : displayTitle(seriesNode) + " · " + seasonLabel + " · "
                    + season.optInt("missing_episode_count") + " "
                    + t(season.optInt("missing_episode_count") == 1 ? "capítulo" : "capítulos");
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setNegativeButton(t("Cancelar"), null)
                .setPositiveButton(t("Enviar solicitud"), (dialog, which) -> {
                    JSONObject payload = new JSONObject();
                    try {
                        payload.put("request_type", "remaining_seasons");
                        payload.put("catalog_node_id", seriesId);
                        payload.put("season_number", seasonNumber);
                    } catch (JSONException ignored) { return; }
                    io.execute(() -> {
                        try {
                            postJson("/api/v1/content-requests", payload);
                            runOnUiThread(() -> {
                                try { season.put("request_status", "pending"); }
                                catch (JSONException ignored) { }
                                if (requestBadge != null) {
                                    if (season.optBoolean("is_placeholder")) {
                                        requestBadge.setText(t("Solicitada"));
                                        requestBadge.setBackground(round(0xDD477A55, d(6)));
                                    } else {
                                        requestBadge.setVisibility(View.VISIBLE);
                                    }
                                }
                                Toast.makeText(this, t("Solicitud enviada a administración."),
                                        Toast.LENGTH_LONG).show();
                            });
                        } catch (Exception e) {
                            runOnUiThread(() -> Toast.makeText(this,
                                    t("No se pudo enviar la solicitud: ") + e.getMessage(),
                                    Toast.LENGTH_LONG).show());
                        }
                    });
                }).show();
    }

    String[] localizedOptions(List<String> options) {
        String[] result = new String[options.size()];
        for (int i = 0; i < options.size(); i++) result[i] = t(options.get(i));
        return result;
    }

    String collectionMosaicKey(JSONObject node) {
        return "collection:mosaic:" + node.optString("id", "");
    }

    void refreshPosterCard(JSONObject node) {
        if (content == null) return;
        String tag = "catalog-node:" + node.optString("id", "");
        View existing = findTaggedView(content, tag);
        if (existing == null) return;
        ViewGroup parent = (ViewGroup) existing.getParent();
        int index = parent.indexOfChild(existing);
        View replacement = posterCard(node);
        replacement.setLayoutParams(existing.getLayoutParams());
        parent.removeViewAt(index);
        parent.addView(replacement, index);
        loadVisibleLazyRows();
    }

    void refreshWatchedDisplay(JSONObject node) {
        String nodeId = node.optString("id", "");
        String detailId = currentDetailNode == null ? "" : currentDetailNode.optString("id", "");
        boolean isCurrentDetail = showingDetail && !detailId.isEmpty()
                && detailNodeId.equals(detailId) && detailId.equals(nodeId);
        if (isCurrentDetail) {
            int scrollY = contentScroller == null ? 0 : contentScroller.getScrollY();
            renderDetail(currentDetailNode);
            if (contentScroller != null) {
                String expectedDetailId = detailId;
                contentScroller.post(() -> {
                    if (showingDetail && expectedDetailId.equals(detailNodeId))
                        contentScroller.scrollTo(0, scrollY);
                });
            }
            return;
        }
        refreshPosterCard(node);
    }

    View findTaggedView(View view, String tag) {
        if (tag.equals(view.getTag())) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View match = findTaggedView(group.getChildAt(i), tag);
                if (match != null) return match;
            }
        }
        return null;
    }

    String watchKey(String stream) { return progressPrefix("watch") + stream; }
    long mediaProgressPosition(JSONObject media) {
        String stream = media.optString("stream_url", media.optString("stream", ""));
        if (stream.isEmpty()) return 0L;
        try { return new JSONObject(prefs.getString(watchKey(stream), "{}")).optLong("position"); }
        catch (JSONException ignored) { return 0L; }
    }
    String favoriteKey(String nodeId) { return progressPrefix("fav") + nodeId; }
    String nodeSeenKey(String nodeId) { return progressPrefix("seen") + "node:" + nodeId; }
    String mediaSeenKey(JSONObject media) {
        String id = media.optString("id", "");
        if (id.isEmpty() || id.equals("null")) id = media.optString("stream_url", media.optString("stream", ""));
        return progressPrefix("seen") + "file:" + id;
    }
    boolean isNodeSeen(JSONObject node) {
        String id = node.optString("id", "");
        return !id.isEmpty() && prefs.getBoolean(nodeSeenKey(id), false);
    }
    boolean isMediaSeen(JSONObject media) { return prefs.getBoolean(mediaSeenKey(media), false); }

    void setNodeWatched(JSONObject node, boolean seen) {
        String id = node.optString("id", "");
        if (id.isEmpty()) return;
        setNodeSeen(id, seen);
        removeContinueForNode(id);
        refreshWatchedDisplay(node);
        io.execute(() -> {
            try {
                JSONObject full = getJson("/api/v1/catalog/" + enc(id));
                removeContinueForFiles(full.optJSONArray("files"));
                if ("series".equals(node.optString("kind"))) {
                    JSONArray seasons = full.optJSONArray("children");
                    if (seasons != null) {
                        for (int i = 0; i < seasons.length(); i++) {
                            JSONObject season = seasons.optJSONObject(i);
                            if (season != null) {
                                removeContinueForNode(season.optString("id"));
                                JSONObject fullSeason = getJson("/api/v1/catalog/" + enc(season.optString("id")));
                                removeContinueForFiles(fullSeason.optJSONArray("files"));
                            }
                        }
                    }
                }
                refreshWatchedAncestors(full.optString("parent_id", ""));
            } catch (Exception ignored) { }
        });
        Toast.makeText(this, seen ? "Marcado como visto" : "Marcado como no visto", Toast.LENGTH_SHORT).show();
    }

    void setNodeSeen(String id, boolean seen) {
        SharedPreferences.Editor editor = prefs.edit();
        if (seen) editor.putBoolean(nodeSeenKey(id), true);
        else editor.remove(nodeSeenKey(id));
        editor.apply();
        scheduleProfileStateSync();
    }

    void removeContinueForNode(String nodeId) {
        SharedPreferences.Editor editor = prefs.edit();
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            if (!entry.getKey().startsWith(progressPrefix("watch"))) continue;
            try {
                JSONObject item = new JSONObject(String.valueOf(entry.getValue()));
                if (nodeId.equals(item.optString("owner_node_id")) || nodeId.equals(item.optString("node_id"))) {
                    editor.remove(entry.getKey());
                }
            } catch (JSONException ignored) { }
        }
        editor.apply();
        scheduleProfileStateSync();
    }

    void removeContinueForFiles(JSONArray files) {
        if (files == null) return;
        SharedPreferences.Editor editor = prefs.edit();
        for (int i = 0; i < files.length(); i++) {
            JSONObject file = files.optJSONObject(i);
            if (file != null) editor.remove(watchKey(file.optString("stream_url", "")));
        }
        editor.apply();
        scheduleProfileStateSync();
    }

    void showMediaActions(JSONObject media, JSONObject owner) {
        showMediaActions(media, owner, owner);
    }

    void showMediaActions(JSONObject media, JSONObject owner, JSONObject metadataNode) {
        List<String> actions = new ArrayList<>();
        List<Runnable> handlers = new ArrayList<>();
        String metadataKind = metadataNode.optString("kind", "");
        JSONObject favoriteNode = episodeFavoriteNode(media, owner);
        boolean favorite = isFavorite(favoriteNode);
        actions.add(favorite ? "Quitar de favoritos" : "Añadir a favoritos");
        handlers.add(() -> toggleFavorite(favoriteNode));
        actions.add("Modo de reproducción");
        handlers.add(() -> showMediaPlaybackMode(media, owner));
        if (canAccessAdminTools() && (metadataKind.equals("movie") || metadataKind.equals("series"))) {
            actions.add("Reintentar metadata (TMDb)");
            handlers.add(() -> retryMetadata(metadataNode));
            actions.add("Metadata manual");
            handlers.add(() -> showMetadataEditor(metadataNode, new JSONArray()));
        }
        if (canAccessAdminTools()) {
            actions.add("Borrar capítulo");
            handlers.add(() -> confirmDeleteLibraryItem(media, owner));
        }
        actions.add("Marcar como visto");
        handlers.add(() -> setMediaWatched(media, owner, true));
        actions.add("Marcar como no visto");
        handlers.add(() -> setMediaWatched(media, owner, false));
        showStyledActionDialog(t("Acciones"), actions, index -> handlers.get(index).run());
    }

    void showNodePlaybackMode(JSONObject node) {
        String kind = node.optString("kind", "");
        String nodeId = node.optString("id", "");
        if (nodeId.isEmpty()) return;
        if ("series".equals(kind)) {
            showPlaybackModeSelector("/api/v1/catalog/" + enc(nodeId) + "/playback-mode",
                    displayTitle(node), true);
            return;
        }
        if (!"movie".equals(kind)) return;
        JSONArray files = node.optJSONArray("files");
        if (files != null && files.length() > 0) {
            chooseMoviePlaybackFile(node, files);
            return;
        }
        io.execute(() -> {
            try {
                JSONObject full = getJson("/api/v1/catalog/" + enc(nodeId));
                JSONArray fullFiles = full.optJSONArray("files");
                runOnUiThread(() -> {
                    if (fullFiles == null || fullFiles.length() == 0) {
                        Toast.makeText(this, t("No se encontró el archivo de la película."), Toast.LENGTH_LONG).show();
                    } else chooseMoviePlaybackFile(full, fullFiles);
                });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this,
                        t("No se pudo cargar la película: ") + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        });
    }

    void chooseMoviePlaybackFile(JSONObject movie, JSONArray files) {
        List<JSONObject> available = new ArrayList<>();
        for (int i = 0; i < files.length(); i++) {
            JSONObject file = files.optJSONObject(i);
            if (file != null && !file.optBoolean("is_placeholder")) available.add(file);
        }
        if (available.isEmpty()) return;
        if (available.size() == 1) {
            showMediaPlaybackMode(available.get(0), movie);
            return;
        }
        List<String> names = new ArrayList<>();
        for (JSONObject file : available)
            names.add(file.optString("filename", file.optString("title", "Vídeo")));
        showStyledActionDialog(t("Elige el vídeo"), names,
                index -> showMediaPlaybackMode(available.get(index), movie));
    }

    void showMediaPlaybackMode(JSONObject media, JSONObject owner) {
        String itemId = media == null ? "" : media.optString("id", "");
        if (itemId.isEmpty()) return;
        String ownerKind = owner == null ? "" : owner.optString("kind", "");
        boolean wholeSeries = "series".equals(ownerKind) || "season".equals(ownerKind);
        String seriesId = owner == null ? "" : owner.optString("id", "");
        if ("season".equals(ownerKind)) seriesId = owner.optString("parent_id", "");
        String endpoint = wholeSeries
                ? "/api/v1/catalog/" + enc(seriesId) + "/playback-mode"
                : "/api/v1/items/" + enc(itemId) + "/playback-mode";
        String title = wholeSeries ? displayTitle(owner) : media.optString("title", "Vídeo");
        showPlaybackModeSelector(endpoint, title, wholeSeries);
    }

    void showPlaybackModeSelector(String endpoint, String title, boolean wholeSeries) {
        io.execute(() -> {
            try {
                JSONObject current = getJson(endpoint);
                String mode = current.optString("mode", "direct");
                runOnUiThread(() -> {
                    String directLabel = "direct".equals(mode)
                            ? "✓  Reproducir directamente (actual)" : "Reproducir directamente";
                    String transcodeLabel = "transcode".equals(mode)
                            ? "✓  Transcodificar al vuelo (actual)" : "Transcodificar al vuelo";
                    List<String> choices = Arrays.asList(directLabel, transcodeLabel);
                    showStyledActionDialog(wholeSeries
                                    ? t("Reproducción · serie: ") + title
                                    : t("Reproducción · ") + title,
                            choices, selected -> {
                                String selectedMode = selected == 0 ? "direct" : "transcode";
                                JSONObject payload = new JSONObject();
                                try { payload.put("mode", selectedMode); }
                                catch (JSONException ignored) { return; }
                                io.execute(() -> {
                                    try {
                                        postJson(endpoint, payload);
                                        String result = selectedMode.equals("direct")
                                                ? t("Se usará el archivo original.")
                                                : wholeSeries
                                                        ? t("La transcodificación queda activa para toda la serie.")
                                                        : t("La transcodificación queda activa para este vídeo.");
                                        runOnUiThread(() -> Toast.makeText(this, result, Toast.LENGTH_LONG).show());
                                    } catch (Exception e) {
                                        runOnUiThread(() -> Toast.makeText(this,
                                                t("No se pudo guardar el modo: ") + e.getMessage(),
                                                Toast.LENGTH_LONG).show());
                                    }
                                });
                            });
                });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this,
                        t("No se pudo consultar el modo de reproducción: ") + e.getMessage(),
                        Toast.LENGTH_LONG).show());
            }
        });
    }

    void confirmDeleteCatalogNode(JSONObject node) {
        if (!canAccessAdminTools() || node == null) return;
        String kind = node.optString("kind", "");
        boolean seriesItem = "series".equals(kind);
        if (!seriesItem && !"movie".equals(kind)) return;
        String title = displayTitle(node);
        new AlertDialog.Builder(this)
                .setTitle(t(seriesItem ? "Borrar serie completa" : "Borrar película"))
                .setMessage(t(seriesItem
                        ? "Se borrarán físicamente todos los episodios de la serie y las carpetas que queden vacías: "
                        : "Se borrarán físicamente los vídeos de la película y las carpetas que queden vacías: ")
                        + title)
                .setNegativeButton(t("Cancelar"), null)
                .setPositiveButton(t("Borrar"), (dialog, which) -> deleteCatalogNodeMedia(node, seriesItem))
                .show();
    }

    void deleteCatalogNodeMedia(JSONObject node, boolean seriesItem) {
        if (!canAccessAdminTools() || node == null) return;
        String nodeId = node.optString("id", "");
        if (nodeId.isEmpty()) return;
        io.execute(() -> {
            try {
                authorizedProfileRequest("DELETE", "/api/v1/admin/catalog-nodes/"
                        + enc(nodeId) + "/media", null);
                runOnUiThread(() -> {
                    clearCatalogCache();
                    catalogVersion = "";
                    lastCatalogVersionCheckMs = 0L;
                    showingDetail = false;
                    if (!breadcrumbs.isEmpty())
                        showCollectionContents(breadcrumbs.get(breadcrumbs.size() - 1));
                    else if (libraryMode) openLibrary(currentLibrary);
                    else loadHome();
                    Toast.makeText(this, t(seriesItem ? "Serie y vídeos borrados." : "Película borrada."),
                            Toast.LENGTH_LONG).show();
                });
            } catch (Exception error) {
                String detail = error.getMessage() == null ? "" : error.getMessage();
                runOnUiThread(() -> Toast.makeText(this,
                        t("No se pudo borrar el contenido: ") + detail, Toast.LENGTH_LONG).show());
            }
        });
    }

    void confirmDeleteLibraryItem(JSONObject media, JSONObject owner) {
        if (!canAccessAdminTools() || media == null || owner == null) return;
        String itemId = media.optString("id", "");
        if (itemId.isEmpty()) return;
        String title = displayTitle(media);
        if (title.isEmpty()) title = media.optString("filename", t("este capítulo"));
        new AlertDialog.Builder(this)
                .setTitle(t("Borrar capítulo"))
                .setMessage(t("Se borrará físicamente el vídeo y su carpeta si queda vacía: ") + title)
                .setNegativeButton(t("Cancelar"), null)
                .setPositiveButton(t("Borrar"), (dialog, which) -> {
                    io.execute(() -> {
                        try {
                            authorizedProfileRequest("DELETE", "/api/v1/admin/library-items/"
                                    + enc(itemId), null);
                            runOnUiThread(() -> {
                                removeContinueForFiles(new JSONArray().put(media));
                                clearCatalogCache();
                                catalogVersion = "";
                                lastCatalogVersionCheckMs = 0L;
                                refreshCurrentScreen();
                                Toast.makeText(this, t("Capítulo borrado."), Toast.LENGTH_LONG).show();
                            });
                        } catch (Exception error) {
                            String detail = error.getMessage() == null ? "" : error.getMessage();
                            runOnUiThread(() -> Toast.makeText(this,
                                    t("No se pudo borrar el contenido: ") + detail,
                                    Toast.LENGTH_LONG).show());
                        }
                    });
                }).show();
    }

    JSONObject episodeFavoriteNode(JSONObject media, JSONObject owner) {
        JSONObject episode;
        try { episode = new JSONObject(media.toString()); }
        catch (JSONException ignored) { episode = new JSONObject(); }
        try {
            episode.put("kind", "episode");
            episode.put("owner_node_id", owner.optString("id", ""));
            episode.put("node_id", owner.optString("id", ""));
            episode.put("owner_kind", owner.optString("kind", "season"));
            episode.put("series_id", "season".equals(owner.optString("kind"))
                    ? owner.optString("parent_id", "") : owner.optString("id", ""));
            episode.put("series_title", owner.optString("series_title", ""));
            if (episode.optString("series_title").isEmpty()) {
                JSONObject seriesNode = "season".equals(owner.optString("kind"))
                        ? findSeriesForSeason(owner.optString("id", "")) : owner;
                if (seriesNode != null) {
                    episode.put("series_id", seriesNode.optString("id", ""));
                    episode.put("series_title", displayTitle(seriesNode));
                    if (episode.optString("poster_url").isEmpty())
                        episode.put("poster_url", seriesNode.optString("poster_url", ""));
                }
            }
            if (episode.optString("display_title").isEmpty())
                episode.put("display_title", episode.optString("title", t("Capítulo")));
        } catch (JSONException ignored) { }
        return episode;
    }

    void setMediaWatched(JSONObject media, JSONObject owner, boolean seen) {
        String stream = media.optString("stream_url", media.optString("stream", ""));
        String key = mediaSeenKey(media);
        if (seen) prefs.edit().putBoolean(key, true).remove(watchKey(stream)).apply();
        else prefs.edit().remove(key).remove(watchKey(stream)).apply();
        refreshEpisodeWatchedRow(media);
        scheduleProfileStateSync();
        if ("movie".equals(owner.optString("kind"))) setNodeSeen(owner.optString("id"), seen);
        if ("season".equals(owner.optString("kind"))) {
            if (seen) updateSeriesSuggestionAfterManualWatch();
            if (owner.optJSONArray("files") != null) refreshSeasonSeen(owner);
            else io.execute(() -> {
                try {
                    JSONObject fullSeason = getJson("/api/v1/catalog/" + enc(owner.optString("id")));
                    runOnUiThread(() -> refreshSeasonSeen(fullSeason));
                } catch (Exception ignored) { }
            });
        }
        else refreshParentOfNode(owner.optString("id", ""));
        refreshWatchedDisplay(owner);
        Toast.makeText(this, seen ? "Marcado como visto" : "Marcado como no visto", Toast.LENGTH_SHORT).show();
    }

    void refreshEpisodeWatchedRow(JSONObject media) {
        if (content == null) return;
        View view = findTaggedView(content, "episode-status:" + mediaSeenKey(media));
        if (!(view instanceof TextView)) return;
        TextView status = (TextView) view;
        String baseText = status.getContentDescription() == null
                ? "" : status.getContentDescription().toString();
        boolean seen = isMediaSeen(media);
        long position = mediaProgressPosition(media);
        boolean inProgress = !seen && position > 10000L;
        String suffix = seen ? "   ·   ✓ " + t("VISTO")
                : inProgress ? "   ·   " + t("EN CURSO") + " ·   "
                + formatTime((int) Math.min(Integer.MAX_VALUE, position)) : "";
        status.setText(baseText + suffix);
        status.setTextColor(seen ? 0xFF79E3B7 : inProgress ? 0xFFFFC078 : MUTED);
    }

    void updateSeriesSuggestionAfterManualWatch() {
        String profileId = activeProfileId();
        if (profileId.isEmpty()) return;
        prefs.edit().remove("series_suggestion_backfill_v2_ms:" + profileId).apply();
        backfillMissingSeriesSuggestions();
    }

    void refreshSeasonSeen(JSONObject season) {
        JSONArray files = season.optJSONArray("files");
        boolean allSeen = files != null && files.length() > 0;
        if (files != null) {
            for (int i = 0; i < files.length(); i++) {
                JSONObject file = files.optJSONObject(i);
                if (file == null || !isMediaSeen(file)) { allSeen = false; break; }
            }
        }
        setNodeSeen(season.optString("id"), allSeen);
        refreshWatchedAncestors(season.optString("parent_id", ""));
    }

    void refreshParentOfNode(String nodeId) {
        if (nodeId == null || nodeId.isEmpty() || nodeId.equals("null")) return;
        io.execute(() -> {
            try {
                JSONObject node = getJson("/api/v1/catalog/" + enc(nodeId));
                refreshWatchedAncestors(node.optString("parent_id", ""));
            } catch (Exception ignored) { }
        });
    }

    void refreshWatchedAncestors(String parentId) {
        if (parentId == null || parentId.isEmpty() || parentId.equals("null")) return;
        io.execute(() -> {
            String nextParent = parentId;
            List<JSONObject> changedParents = new ArrayList<>();
            while (!nextParent.isEmpty() && !nextParent.equals("null")) {
                try {
                    JSONObject parent = getJson("/api/v1/catalog/" + enc(nextParent));
                    JSONArray children = parent.optJSONArray("children");
                    boolean allSeen = children != null && children.length() > 0;
                    if (children != null) {
                        for (int i = 0; i < children.length(); i++) {
                            JSONObject child = children.optJSONObject(i);
                            if (child == null || !isNodeSeen(child)) { allSeen = false; break; }
                        }
                    }
                    setNodeSeen(parent.optString("id"), allSeen);
                    changedParents.add(parent);
                    nextParent = parent.optString("parent_id", "");
                } catch (Exception e) { break; }
            }
            runOnUiThread(() -> {
                for (JSONObject parent : changedParents) refreshPosterCard(parent);
            });
        });
    }

    void showResumeActions(JSONObject item) {
        List<String> actions = java.util.Arrays.asList(
                "Marcar como visto", "Marcar como no visto", "Quitar de Seguir viendo", t("Ir al detalle"));
        showStyledActionDialog(t("Acciones"), actions, which -> {
                    if (which == 0) setResumeSeen(item, true);
                    else if (which == 1) setResumeSeen(item, false);
                    else if (which == 3) {
                        openResumeDetail(item);
                        return;
                    }
                    else {
                        prefs.edit().remove(watchKey(item.optString("path", item.optString("stream")))).apply();
                        scheduleProfileStateSync();
                    }
                    removeResumeCard(item);
                });
    }

    void openResumeDetail(JSONObject item) {
        String ownerKind = item.optString("owner_kind", "");
        String nodeId = item.optString("owner_node_id", item.optString("node_id", ""));
        String kind = ownerKind;
        if ("season".equals(ownerKind)) {
            nodeId = item.optString("series_id", "");
            if (nodeId.isEmpty()) {
                JSONObject ownerSeries = findSeriesForSeason(item.optString("owner_node_id", ""));
                if (ownerSeries != null) nodeId = ownerSeries.optString("id", "");
            }
            kind = "series";
        }
        if (nodeId.isEmpty()) {
            Toast.makeText(this, t("No se encontró el detalle de este elemento."), Toast.LENGTH_SHORT).show();
            return;
        }
        JSONObject node = findCatalogNodeById(nodeId, movies);
        if (node == null) node = findCatalogNodeById(nodeId, series);
        if (node == null) node = new JSONObject();
        try {
            node.put("id", nodeId);
            if (node.optString("kind", "").isEmpty()) node.put("kind", kind);
        } catch (JSONException ignored) { }
        openNode(node);
    }

    JSONObject findCatalogNodeById(String id, List<JSONObject> roots) {
        for (JSONObject root : roots) {
            JSONObject found = findCatalogNodeById(id, root);
            if (found != null) return found;
        }
        return null;
    }

    JSONObject findCatalogNodeById(String id, JSONObject node) {
        if (node == null) return null;
        if (id.equals(node.optString("id", ""))) return node;
        JSONArray children = node.optJSONArray("children");
        if (children == null) return null;
        for (int i = 0; i < children.length(); i++) {
            JSONObject found = findCatalogNodeById(id, children.optJSONObject(i));
            if (found != null) return found;
        }
        return null;
    }

    void removeResumeCard(JSONObject item) {
        if (content == null) return;
        String key = "resume-item:" + item.optString("path", item.optString("stream", ""));
        View card = findTaggedView(content, key);
        if (card == null || !(card.getParent() instanceof ViewGroup)) return;
        ViewGroup cards = (ViewGroup) card.getParent();
        cards.removeView(card);
        if (cards.getChildCount() == 0 && cards.getParent() instanceof View) {
            View horizontal = (View) cards.getParent();
            if (horizontal.getParent() instanceof View) content.removeView((View) horizontal.getParent());
        }
    }

    void setResumeSeen(JSONObject item, boolean seen) {
        String nodeId = item.optString("owner_node_id", item.optString("node_id", ""));
        String kind = item.optString("owner_kind", "");
        JSONObject media = mediaFromProgress(item);
        String mediaKey = mediaSeenKey(media);
        SharedPreferences.Editor editor = prefs.edit().remove(watchKey(item.optString("path", item.optString("stream"))));
        if (seen) editor.putBoolean(mediaKey, true); else editor.remove(mediaKey);
        editor.apply();
        scheduleProfileStateSync();
        if (kind.equals("movie") || kind.equals("series")) {
            setNodeSeen(nodeId, seen);
            removeContinueForNode(nodeId);
        }
        if (kind.equals("season") && !nodeId.isEmpty()) {
            io.execute(() -> {
                try {
                    JSONObject season = getJson("/api/v1/catalog/" + enc(nodeId));
                    runOnUiThread(() -> refreshSeasonSeen(season));
                } catch (Exception ignored) { }
            });
        } else if (!nodeId.isEmpty()) refreshParentOfNode(nodeId);
    }

    JSONObject mediaFromProgress(JSONObject item) {
        JSONObject media = new JSONObject();
        try {
            media.put("id", item.optString("media_id", ""));
            media.put("stream", item.optString("stream", ""));
        } catch (JSONException ignored) { }
        return media;
    }

    void refreshCurrentScreen() {
        if (content == null || movies.size() + series.size() == 0) return;
        if (showingDetail && !detailNodeId.isEmpty()) {
            String id = detailNodeId;
            io.execute(() -> {
                try {
                    JSONObject updated = getJson("/api/v1/catalog/" + enc(id));
                    runOnUiThread(() -> renderDetail(updated));
                } catch (Exception ignored) { }
            });
        } else if (!breadcrumbs.isEmpty()) showCollectionContents(breadcrumbs.get(breadcrumbs.size() - 1));
        else if (libraryMode) openLibrary(currentLibrary);
        else if (lastSearchQuery != null) performSearch(lastSearchQuery);
        else renderHome();
    }

    void retryMetadata(JSONObject node) {
        if (!canAccessAdminTools()) {
            if (isActiveKidProfile()) {
                showKidAdminAccessDenied();
                return;
            }
            Toast.makeText(this, t("Solo los administradores pueden modificar los metadatos."), Toast.LENGTH_LONG).show();
            return;
        }
        String nodeId = node.optString("id");
        if (nodeId.isEmpty()) return;
        captureMetadataEditorReturnState();
        showLoading(t("Buscando coincidencias en TMDb…"));
        io.execute(() -> {
            try {
                JSONObject result = postJson("/api/v1/catalog/" + enc(nodeId) + "/metadata/candidates");
                JSONArray candidates = result.optJSONArray("candidates");
                runOnUiThread(() -> showMetadataEditor(node,
                        candidates == null ? new JSONArray() : candidates));
            } catch (Exception e) {
                runOnUiThread(() -> {
                    showMetadataEditor(node, new JSONArray());
                    String message = e.getMessage() == null ? t("Error desconocido") : e.getMessage();
                    if (message.contains("Metadata was recently requested")) {
                        message = t("Ya se buscó hace poco. Espera un minuto antes de volver a intentarlo.");
                    }
                    Toast.makeText(this, t("No se pudieron buscar coincidencias: ") + message,
                            Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    EditText metadataField(String value, String hint, boolean multiline) {
        EditText field = new EditText(this);
        field.setTextColor(Color.WHITE);
        field.setTypeface(activeProfileTypeface(false));
        field.setHintTextColor(MUTED);
        field.setHint(hint);
        field.setText(cleanDisplayText(value));
        field.setSingleLine(!multiline);
        if (multiline) {
            field.setMinLines(3);
            field.setGravity(Gravity.TOP | Gravity.LEFT);
        }
        field.setPadding(d(12), d(10), d(12), d(10));
        field.setBackground(round(PANEL, d(8)));
        return field;
    }

    void showMetadataEditor(JSONObject node, JSONArray candidates) {
        if (!canAccessAdminTools()) {
            if (isActiveKidProfile()) {
                showKidAdminAccessDenied();
                return;
            }
            Toast.makeText(this, t("Solo los administradores pueden modificar los metadatos."), Toast.LENGTH_LONG).show();
            return;
        }
        if (!metadataEditorReturnPrepared) captureMetadataEditorReturnState();
        showingDetail = false;
        setMetadataEditorChrome(true);
        content.removeAllViews();
        ScrollView scroll = new ScrollView(this);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(d(18), d(8), d(18), d(30));
        scroll.addView(form);
        content.addView(scroll, new LinearLayout.LayoutParams(-1, -1));
        form.addView(label(t("Metadata manual"), 23, Color.WHITE, true));
        TextView subtitle = labelRaw(displayTitle(node) + " · " + kindLabel(node.optString("kind")), 13, MUTED, false);
        subtitle.setPadding(0, d(4), 0, d(14));
        form.addView(subtitle);

        EditText title = metadataField(node.optString("display_title", node.optString("title", "")), t("Título"), false);
        EditText year = metadataField(node.isNull("year") ? "" : node.optString("year"), t("Año"), false);
        EditText overview = metadataField(node.optString("overview", ""), t("Sinopsis"), true);
        ArrayList<String> genreOptions = new ArrayList<>();
        ArrayList<String> selectedGenres = new ArrayList<>();
        addGenreValues(genreOptions, node.optJSONArray("genres"));
        addGenreValues(selectedGenres, node.optJSONArray("genres"));
        Button genres = actionButton(genrePickerText(selectedGenres.size()), false);
        genres.setOnClickListener(v -> showGenrePicker(genres, genreOptions, selectedGenres));
        form.addView(title, fieldMargins());
        form.addView(year, fieldMargins());
        form.addView(genres, fieldMargins());
        form.addView(overview, fieldMargins());

        long[] selectedTmdbId = {node.optLong("tmdb_id", 0)};
        String[] selectedImagePath = {null};
        String[] selectedImageType = {"poster"};
        LinearLayout candidateGallery = new LinearLayout(this);
        HorizontalScrollView candidateScroller = new HorizontalScrollView(this);
        candidateScroller.setHorizontalScrollBarEnabled(false);
        candidateScroller.addView(candidateGallery);
        LinearLayout imageGallery = new LinearLayout(this);
        HorizontalScrollView imageScroller = new HorizontalScrollView(this);
        imageScroller.setHorizontalScrollBarEnabled(false);
        imageScroller.addView(imageGallery);
        form.addView(label(t("Coincidencias TMDb · selecciona para validar"), 16, Color.WHITE, true), fieldMargins());
        form.addView(candidateScroller, new LinearLayout.LayoutParams(-1, d(195)));
        form.addView(label(t("Imágenes online · selecciona una miniatura"), 16, Color.WHITE, true), fieldMargins());
        form.addView(imageScroller, new LinearLayout.LayoutParams(-1, d(174)));

        Button searchImages = actionButton(t("Buscar imágenes"), false);
        form.addView(searchImages, fieldMargins());
        searchImages.setOnClickListener(v -> searchMetadataImages(node, title.getText().toString(),
                selectedTmdbId[0], imageGallery, selectedImagePath, selectedImageType));
        Button save = actionButton(t("Guardar metadata"), true);
        LinearLayout.LayoutParams saveParams = fieldMargins();
        saveParams.topMargin = d(14);
        form.addView(save, saveParams);
        save.setOnClickListener(v -> saveMetadata(node, title, year, selectedGenres, overview,
                selectedTmdbId[0], selectedImagePath[0], selectedImageType[0], save));

        io.execute(() -> {
            try {
                JSONArray importedGenres = getArray("/api/v1/genres");
                runOnUiThread(() -> {
                    addGenreValues(genreOptions, importedGenres);
                    addGenreValues(genreOptions, new JSONArray(selectedGenres));
                    genres.setText(genrePickerText(selectedGenres.size()));
                });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this,
                        t("No se pudo cargar la lista de géneros: ") + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        });

        candidateGallery.removeAllViews();
        for (int i = 0; i < candidates.length(); i++) {
            JSONObject candidate = candidates.optJSONObject(i);
            if (candidate == null) continue;
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(d(4), d(4), d(10), d(4));
            applyTvFocusStyle(card, true);
            ImageView poster = new ImageView(this);
            poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
            poster.setBackground(round(PANEL, d(7)));
            card.addView(poster, new LinearLayout.LayoutParams(d(102), d(142)));
            String path = candidate.optString("poster_path", "");
            if (!path.isEmpty()) loadImage("https://image.tmdb.org/t/p/w342" + path, poster, false);
            String candidateLabel = candidate.optString("title", t("Título")) +
                    (candidate.isNull("year") ? "" : " (" + candidate.optString("year") + ")");
            TextView candidateName = labelRaw(candidateLabel, 11, Color.WHITE, false);
            candidateName.setMaxLines(2);
            card.addView(candidateName, new LinearLayout.LayoutParams(d(102), -2));
            card.setOnClickListener(v -> selectMetadataCandidate(node, candidate, title, year,
                    genres, genreOptions, selectedGenres, overview, selectedTmdbId,
                    selectedImagePath, selectedImageType, imageGallery));
            candidateGallery.addView(card);
        }
        if (candidates.length() == 0) {
            candidateGallery.addView(label(t("No se encontraron coincidencias. Puedes completar los campos manualmente."),
                    13, MUTED, false));
        }
        searchMetadataImages(node, title.getText().toString(), selectedTmdbId[0],
                imageGallery, selectedImagePath, selectedImageType);
    }

    void addGenreValues(List<String> destination, JSONArray values) {
        if (values == null) return;
        for (int i = 0; i < values.length(); i++) {
            String value = values.optString(i, "").trim();
            if (value.isEmpty()) continue;
            String normalized = normalizeGenre(value);
            if (normalized.equals("animacion")) value = "Animación";
            else if (normalized.equals("fantasia")) value = "Fantasía";
            boolean exists = false;
            for (String current : destination) {
                if (normalizeGenre(current).equals(normalizeGenre(value))) { exists = true; break; }
            }
            if (!exists) destination.add(value);
        }
    }

    String normalizeGenre(String value) {
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").trim().toLowerCase(java.util.Locale.ROOT);
        return normalized.replaceAll("\\s+", " ");
    }

    void showGenrePicker(Button button, List<String> options, List<String> selected) {
        String[] labels = options.toArray(new String[0]);
        String[] displayLabels = new String[labels.length];
        boolean[] checked = new boolean[labels.length];
        for (int i = 0; i < labels.length; i++) {
            displayLabels[i] = genreLabel(labels[i]);
            for (String genre : selected) {
                if (genre.equalsIgnoreCase(labels[i])) { checked[i] = true; break; }
            }
        }
        new AlertDialog.Builder(this)
                .setTitle(t("Selecciona los géneros"))
                .setMultiChoiceItems(displayLabels, checked, (dialog, which, isChecked) -> {
                    String genre = labels[which];
                    java.util.Iterator<String> selectedIterator = selected.iterator();
                    while (selectedIterator.hasNext()) {
                        if (selectedIterator.next().equalsIgnoreCase(genre)) selectedIterator.remove();
                    }
                    if (isChecked) selected.add(genre);
                    button.setText(genrePickerText(selected.size()));
                })
                .setPositiveButton(t("Listo"), (dialog, which) ->
                        button.setText(genrePickerText(selected.size())))
                .setNegativeButton(t("Cancelar"), null)
                .setNeutralButton(t("Añadir nuevo"), (dialog, which) ->
                        promptNewGenre(button, options, selected))
                .show();
    }

    String genrePickerText(int count) {
        return t("Seleccionar géneros") + " (" + count + ")";
    }

    void promptNewGenre(Button button, List<String> options, List<String> selected) {
        EditText input = metadataField("", t("Nombre del género"), false);
        new AlertDialog.Builder(this)
                .setTitle(t("Añadir género"))
                .setView(input)
                .setNegativeButton(t("Cancelar"), null)
                .setPositiveButton(t("Añadir"), (dialog, which) -> {
                    String value = input.getText().toString().trim();
                    if (value.isEmpty()) return;
                    JSONArray added = new JSONArray();
                    added.put(value);
                    addGenreValues(options, added);
                    addGenreValues(selected, added);
                    button.setText(genrePickerText(selected.size()));
                    button.post(() -> showGenrePicker(button, options, selected));
                })
                .show();
    }

    void setMetadataEditorChrome(boolean visible) {
        if (backButton != null) {
            if (visible && !metadataEditorMode) {
                metadataEditorPreviousBackVisible = backButton.getVisibility() == View.VISIBLE;
            }
            backButton.setVisibility(visible || metadataEditorPreviousBackVisible ? View.VISIBLE : View.GONE);
        }
        int menuVisibility = visible ? View.GONE : View.VISIBLE;
        if (brandButton != null) brandButton.setVisibility(menuVisibility);
        if (searchButton != null) searchButton.setVisibility(menuVisibility);
        if (navScroll != null) navScroll.setVisibility(menuVisibility);
        metadataEditorMode = visible;
    }

    LinearLayout.LayoutParams fieldMargins() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = d(9);
        return params;
    }

    void selectMetadataCandidate(JSONObject node, JSONObject candidate, EditText title,
                                 EditText year, Button genres, List<String> genreOptions,
                                 List<String> selectedGenres, EditText overview,
                                 long[] selectedTmdbId, String[] selectedImagePath,
                                 String[] selectedImageType, LinearLayout imageGallery) {
        long tmdbId = candidate.optLong("tmdb_id", 0);
        if (tmdbId <= 0) return;
        Toast.makeText(this, t("Cargando coincidencia…"), Toast.LENGTH_SHORT).show();
        io.execute(() -> {
            try {
                JSONObject detail = getJson("/api/v1/catalog/" + enc(node.optString("id")) +
                        "/metadata/candidate/" + tmdbId);
                runOnUiThread(() -> {
                    selectedTmdbId[0] = tmdbId;
                    selectedImagePath[0] = detail.optString("poster_path", null);
                    selectedImageType[0] = "poster";
                    title.setText(detail.optString("metadata_title", ""));
                    year.setText(detail.isNull("year") ? "" : detail.optString("year"));
                    JSONArray values = detail.optJSONArray("genres");
                    selectedGenres.clear();
                    addGenreValues(selectedGenres, values);
                    addGenreValues(genreOptions, values);
                    genres.setText(genrePickerText(selectedGenres.size()));
                    overview.setText(detail.optString("overview", ""));
                    showMetadataEditorWithSelection(node, selectedTmdbId[0], detail, title,
                            year, genres, genreOptions, selectedGenres, overview,
                            selectedImagePath, selectedImageType, imageGallery);
                });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, t("No se pudo cargar la coincidencia: ") + e.getMessage(),
                        Toast.LENGTH_LONG).show());
            }
        });
    }

    void showMetadataEditorWithSelection(JSONObject node, long tmdbId, JSONObject detail,
                                         EditText title, EditText year, Button genres,
                                         List<String> genreOptions, List<String> selectedGenres,
                                         EditText overview, String[] selectedImagePath,
                                         String[] selectedImageType, LinearLayout imageGallery) {
        // The editor stays visible while the selected match supplies its image choices.
        imageCache.evictAll();
        searchMetadataImages(node, title.getText().toString(), tmdbId,
                imageGallery, selectedImagePath, selectedImageType);
    }

    void searchMetadataImages(JSONObject node, String query, long tmdbId,
                              LinearLayout gallery, String[] selectedPath, String[] selectedType) {
        String nodeId = node.optString("id");
        if (nodeId.isEmpty() || query.trim().isEmpty()) return;
        gallery.removeAllViews();
        gallery.addView(label(t("Buscando imágenes…"), 13, MUTED, false));
        io.execute(() -> {
            try {
                String path = "/api/v1/catalog/" + enc(nodeId) + "/metadata/images?q=" + enc(query.trim());
                if (tmdbId > 0) path += "&tmdb_id=" + tmdbId;
                JSONArray images = getJson(path).optJSONArray("images");
                runOnUiThread(() -> {
                    gallery.removeAllViews();
                    if (images == null || images.length() == 0) {
                        gallery.addView(label(t("No hay imágenes disponibles para esta búsqueda."), 13, MUTED, false));
                        return;
                    }
                    for (int i = 0; i < images.length(); i++) {
                        JSONObject option = images.optJSONObject(i);
                        if (option == null) continue;
                        LinearLayout card = new LinearLayout(this);
                        card.setOrientation(LinearLayout.VERTICAL);
                        card.setPadding(d(4), d(4), d(8), d(4));
                        applyTvFocusStyle(card, true);
                        ImageView image = new ImageView(this);
                        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                        image.setBackground(round(PANEL, d(7)));
                        card.addView(image, new LinearLayout.LayoutParams(d(104), d(138)));
                        loadImage(option.optString("url", ""), image, false);
                        card.setTag(new String[]{option.optString("path", ""),
                                option.optString("type", "poster")});
                        TextView kind = label(option.optString("type", "poster").equals("backdrop")
                                ? t("Horizontal") : t("Póster"), 10, MUTED, false);
                        card.addView(kind);
                        card.setOnClickListener(v -> {
                            selectedPath[0] = option.optString("path", null);
                            selectedType[0] = option.optString("type", "poster");
                            highlightImageSelection(gallery, selectedPath[0], selectedType[0]);
                            Toast.makeText(this, t("Miniatura seleccionada."), Toast.LENGTH_SHORT).show();
                        });
                        gallery.addView(card);
                    }
                    highlightImageSelection(gallery, selectedPath[0], selectedType[0]);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    gallery.removeAllViews();
                    String error = e.getMessage() == null ? t("Error desconocido") : e.getMessage();
                    if (error.contains("HTTP 404") && error.contains("Not Found")) {
                        error = t("El servidor del NAS aún no tiene la ruta de búsqueda de imágenes. " +
                                "Actualiza el contenedor con: docker compose up --build -d");
                    } else if (error.contains("Catalog node not found")) {
                        error = t("El elemento ya no existe en el catálogo. Resincroniza el catálogo e inténtalo de nuevo.");
                    }
                    gallery.addView(label(t("No se pudieron buscar imágenes: ") + error, 12, MUTED, false));
                });
            }
        });
    }

    void highlightImageSelection(LinearLayout gallery, String selectedPath, String selectedType) {
        for (int i = 0; i < gallery.getChildCount(); i++) {
            View child = gallery.getChildAt(i);
            Object tag = child.getTag();
            boolean selected = false;
            if (tag instanceof String[] && selectedPath != null) {
                String[] image = (String[]) tag;
                selected = selectedPath.equals(image[0]) && selectedType.equals(image[1]);
            }
            GradientDrawable border = new GradientDrawable();
            border.setColor(Color.TRANSPARENT);
            border.setCornerRadius(d(8));
            border.setStroke(d(selected ? 3 : 1), selected ? RED : 0x66585B66);
            child.setBackground(border);
            child.setElevation(selected ? d(5) : 0);
        }
    }

    void saveMetadata(JSONObject node, EditText title, EditText year, List<String> selectedGenres,
                      EditText overview, long tmdbId, String imagePath, String imageType,
                      Button saveButton) {
        if (!canAccessAdminTools()) {
            if (isActiveKidProfile()) {
                showKidAdminAccessDenied();
                return;
            }
            Toast.makeText(this, t("Solo los administradores pueden modificar los metadatos."), Toast.LENGTH_LONG).show();
            return;
        }
        String itemTitle = title.getText().toString().trim();
        if (itemTitle.isEmpty()) {
            Toast.makeText(this, t("El título no puede estar vacío."), Toast.LENGTH_SHORT).show();
            return;
        }
        JSONObject payload = new JSONObject();
        try {
            payload.put("metadata_title", itemTitle);
            payload.put("overview", overview.getText().toString());
            payload.put("year", year.getText().toString().trim().isEmpty()
                    ? JSONObject.NULL : Integer.parseInt(year.getText().toString().trim()));
            JSONArray genreList = new JSONArray();
            for (String genre : selectedGenres) genreList.put(genre);
            payload.put("genres", genreList);
            if (imagePath != null && !imagePath.isEmpty()) payload.put("image_path", imagePath);
            payload.put("image_type", imageType == null ? "poster" : imageType);
            if (tmdbId > 0) payload.put("tmdb_id", tmdbId);
        } catch (JSONException | NumberFormatException e) {
            Toast.makeText(this, t("Revisa el año introducido."), Toast.LENGTH_SHORT).show();
            return;
        }
        String nodeId = node.optString("id");
        saveButton.setEnabled(false);
        saveButton.setText(t("Guardando metadata…"));
        io.execute(() -> {
            try {
                postJson("/api/v1/catalog/" + enc(nodeId) + "/metadata/manual", payload);
                imageCache.evictAll();
                runOnUiThread(() -> finishMetadataRetry(t("Metadata guardada y cliente actualizado.")));
            } catch (Exception e) {
                runOnUiThread(() -> {
                    saveButton.setEnabled(true);
                    saveButton.setText(t("Guardar metadata"));
                    Toast.makeText(this, t("No se pudo guardar: ") + e.getMessage(),
                            Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    void finishMetadataRetry(String summary) {
        Toast.makeText(this, summary, Toast.LENGTH_LONG).show();
        clearCatalogCache();
        catalogVersion = "";
        lastCatalogVersionCheckMs = 0L;
        returnFromMetadataEditor();
    }

    void captureMetadataEditorReturnState() {
        if (metadataEditorReturnPrepared) return;
        metadataEditorReturnScrollY = contentScroller == null ? 0 : contentScroller.getScrollY();
        metadataEditorReturnDetailId = showingDetail ? detailNodeId : "";
        if (showingSeasons) {
            metadataEditorReturnScreen = "seasons";
            metadataEditorReturnDetailId = seasonsSeriesId;
        } else if (showingDetail) metadataEditorReturnScreen = "detail";
        else if (!breadcrumbs.isEmpty()) metadataEditorReturnScreen = "collection";
        else if (lastSearchQuery != null) metadataEditorReturnScreen = "search";
        else if (libraryMode) metadataEditorReturnScreen = "library";
        else metadataEditorReturnScreen = "home";
        metadataEditorReturnPrepared = true;
    }

    void returnFromMetadataEditor() {
        setMetadataEditorChrome(false);
        showingDetail = false;
        String returnScreen = metadataEditorReturnScreen;
        String returnDetailId = metadataEditorReturnDetailId;
        int returnScrollY = metadataEditorReturnScrollY;
        metadataEditorReturnPrepared = false;
        metadataEditorReturnScreen = "";
        metadataEditorReturnDetailId = "";

        if ("detail".equals(returnScreen) && !returnDetailId.isEmpty()) {
            io.execute(() -> {
                try {
                    JSONObject node = getCatalogNode(returnDetailId);
                    runOnUiThread(() -> {
                        renderDetail(node);
                        if (contentScroller != null) contentScroller.post(
                                () -> contentScroller.scrollTo(0, returnScrollY));
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> renderError("No se pudo volver a la ficha: " + e.getMessage()));
                }
            });
            return;
        }

        if ("seasons".equals(returnScreen) && !returnDetailId.isEmpty()) {
            io.execute(() -> {
                try {
                    JSONObject series = getCatalogNode(returnDetailId);
                    runOnUiThread(() -> {
                        showingSeasons = true;
                        seasonsSeriesId = returnDetailId;
                        renderSeasonsWindow(series);
                    });
                } catch (Exception e) { runOnUiThread(this::loadHome); }
            });
            return;
        }

        pendingListingRestoreY = returnScrollY;
        if ("collection".equals(returnScreen) && !breadcrumbs.isEmpty()) {
            showCollectionContents(breadcrumbs.get(breadcrumbs.size() - 1));
        } else if ("search".equals(returnScreen) && lastSearchQuery != null) {
            performSearch(lastSearchQuery);
        } else if ("library".equals(returnScreen)) {
            openLibrary(currentLibrary);
        } else {
            loadHome();
        }
    }

    void renderDetail(JSONObject node) {
        if (!isKidAllowedNode(node)) {
            showingDetail = false;
            Toast.makeText(this, t("Este contenido no está disponible en un perfil infantil."), Toast.LENGTH_LONG).show();
            if (libraryMode) openLibrary(currentLibrary); else loadHome();
            return;
        }
        showingDetail = true;
        detailNodeId = node.optString("id");
        currentDetailNode = node;
        recommendationRows.clear();
        boolean externalRecommendation = node.optBoolean("is_external_recommendation", false);
        if ("series".equals(node.optString("kind")) && isKidAllowedByGenres(node)) {
            JSONArray seasons = node.optJSONArray("children");
            if (seasons != null) for (int i = 0; i < seasons.length(); i++) {
                JSONObject season = seasons.optJSONObject(i);
                if (season != null && !season.optString("id", "").isEmpty())
                    kidAllowedSeasonIds.add(season.optString("id"));
            }
        }
        if (backButton != null) backButton.setVisibility(View.VISIBLE);
        if (alphabetToggleButton != null) alphabetToggleButton.setVisibility(View.GONE);
        removeAlphabetRail();
        content.setPadding(0, 0, 0, d(28));
        content.removeAllViews();
        if (contentScroller != null) contentScroller.scrollTo(0, 0);
        FrameLayout banner = new FrameLayout(this);
        ImageView bgImage = new ImageView(this);
        bgImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        banner.addView(bgImage, new FrameLayout.LayoutParams(-1, -1));
        String detailPoster = posterField(node, "poster_url");
        String detailBackdrop = posterField(node, "backdrop_url");
        boolean seriesDetail = "series".equals(node.optString("kind"));
        String detailImage = seriesDetail ? detailPoster : detailBackdrop;
        String detailFallback = seriesDetail ? detailBackdrop : detailPoster;
        if (detailImage.isEmpty()) detailImage = detailFallback;
        loadImage(detailImage, bgImage, true, detailFallback);
        View shade = new View(this);
        shade.setBackground(bottomShade(new int[]{BG, 0xCC090A0D, 0x22090A0D}));
        banner.addView(shade, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setGravity(Gravity.BOTTOM);
        info.setPadding(d(24), d(26), d(24), d(24));
        TextView kind = label(kindLabel(node.optString("kind")), 11, 0xFFFF646B, true);
        kind.setLetterSpacing(0.12f);
        info.addView(kind);
        String incompleteText = incompleteSummary(node);
        if (!incompleteText.isEmpty()) {
            TextView incomplete = label(incompleteText, 12, 0xFFFFD278, true);
            incomplete.setPadding(0, d(5), 0, 0);
            info.addView(incomplete);
        }
        if (isNodeSeen(node)) {
            TextView watched = label("✓  " + t("VISTO"), 11, 0xFF79E3B7, true);
            watched.setPadding(0, d(5), 0, 0);
            info.addView(watched);
        }
        info.addView(labelRaw(displayTitle(node), 30, Color.WHITE, true));
        String year = cleanDisplayText(node.optString("year", ""));
        String genres = node.optJSONArray("genres") == null ? "" : cleanDisplayText(join(node.optJSONArray("genres")));
        String meta = "series".equals(node.optString("kind")) && !externalRecommendation
                ? cleanDisplayText(cardSubtitle(node))
                : year + (year.isEmpty() || genres.isEmpty() ? "" : "   •   ") + genres;
        if (!meta.isEmpty()) {
            TextView metadata = label(meta, 13, 0xFFD7D9DF, false);
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(-1, -2);
            mp.topMargin = d(5);
            info.addView(metadata, mp);
        }
        String overviewText = cleanDisplayText(node.optString("overview", ""));
        if (!overviewText.isEmpty()) {
            TextView overview = labelRaw(overviewText, 14, 0xFFE0E1E6, false);
            overview.setMaxLines(4);
            overview.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(-1, -2);
            op.topMargin = d(10);
            info.addView(overview, op);
            TextView readMore = label("Leer más", 13, 0xFFFF6B73, true);
            readMore.setVisibility(View.GONE);
            readMore.setPadding(0, d(5), d(12), d(5));
            readMore.setFocusable(true);
            readMore.setClickable(true);
            readMore.setContentDescription(t("Leer más"));
            applyTvFocusStyle(readMore, false);
            LinearLayout.LayoutParams readMoreParams = new LinearLayout.LayoutParams(-2, -2);
            readMoreParams.topMargin = d(2);
            info.addView(readMore, readMoreParams);
            final boolean[] expandedOverview = {false};
            readMore.setOnClickListener(v -> {
                expandedOverview[0] = !expandedOverview[0];
                overview.setMaxLines(expandedOverview[0] ? Integer.MAX_VALUE : 4);
                readMore.setText(t(expandedOverview[0] ? "Leer menos" : "Leer más"));
                readMore.setContentDescription(t(expandedOverview[0] ? "Leer menos" : "Leer más"));
            });
            overview.post(() -> {
                android.text.Layout layout = overview.getLayout();
                if (layout == null || layout.getLineCount() == 0) return;
                int lastVisibleLine = layout.getLineCount() - 1;
                if (layout.getEllipsisCount(lastVisibleLine) > 0) {
                    readMore.setVisibility(View.VISIBLE);
                }
            });
        }
        JSONArray files = node.optJSONArray("files");
        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        Button primaryAction = actionButton(externalRecommendation
                ? (node.optBoolean("requested") ? "Ya solicitado" : "Pedir contenido")
                : "Reproducir", !node.optBoolean("requested"));
        primaryAction.setEnabled(!externalRecommendation || !node.optBoolean("requested"));
        controls.addView(primaryAction, new LinearLayout.LayoutParams(-2, d(44)));
        if (!externalRecommendation) {
            TextView heart = favoriteButton(node);
            LinearLayout.LayoutParams heartParams = new LinearLayout.LayoutParams(d(48), d(44));
            heartParams.leftMargin = d(8);
            controls.addView(heart, heartParams);
        }
        if ("series".equals(node.optString("kind")) && !externalRecommendation) {
            Button seasonsButton = actionButton("▤", false);
            seasonsButton.setContentDescription(t("Temporadas"));
            LinearLayout.LayoutParams seasonsParams = new LinearLayout.LayoutParams(d(48), d(44));
            seasonsParams.leftMargin = d(8);
            controls.addView(seasonsButton, seasonsParams);
            seasonsButton.setOnClickListener(v -> showSeriesSeasons(node, true));
        }
        if ("movie".equals(node.optString("kind")) && files != null && files.length() > 0) {
            Button details = actionButton("ⓘ  " + t("Details"), false);
            LinearLayout.LayoutParams detailsParams = new LinearLayout.LayoutParams(-2, d(44));
            detailsParams.leftMargin = d(8);
            controls.addView(details, detailsParams);
            details.setOnClickListener(v -> showMovieFileDetails(node));
        }
        LinearLayout.LayoutParams controlsP = new LinearLayout.LayoutParams(-1, -2);
        controlsP.topMargin = d(14);
        info.addView(controls, controlsP);
        if (externalRecommendation) {
            primaryAction.setOnClickListener(v -> confirmRecommendationRequest(node, primaryAction));
        } else {
            primaryAction.setTag("playback-control");
            primaryAction.setOnClickListener(v -> playDetailItem(node, false));
            primaryAction.setOnLongClickListener(v -> {
                String[] options = {
                        t("Reproducir normalmente"),
                        t("Empezar desde el principio")
                };
                AlertDialog playbackOptions = new AlertDialog.Builder(this)
                        .setTitle(t("Opciones de reproducción"))
                        .setItems(options, (dialog, which) -> playDetailItem(node, which == 1))
                        .setNegativeButton(t("Cancelar"), null)
                        .create();
                playbackOptions.setOnShowListener(dialog -> {
                    if (isTelevision() && playbackOptions.getListView().getChildCount() > 0)
                        playbackOptions.getListView().getChildAt(0).requestFocus();
                });
                playbackOptions.show();
                return true;
            });
        }
        banner.addView(info, new FrameLayout.LayoutParams(-1, -1));
        if (!externalRecommendation)
            banner.setOnLongClickListener(v -> { showActions(node); return true; });
        int heroHeight = contentScroller == null ? 0 : contentScroller.getHeight();
        if (heroHeight <= 0)
            heroHeight = getResources().getDisplayMetrics().heightPixels - d(116);
        heroHeight = Math.max(d(390), heroHeight);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, heroHeight);
        bp.setMargins(0, 0, 0, d(10));
        content.addView(banner, bp);
        if (isTelevision() && primaryAction.isEnabled())
            primaryAction.post(() -> primaryAction.requestFocus());
        refreshPlaybackCapacityUi();

        JSONArray children = node.optJSONArray("children");
        if ("series".equals(node.optString("kind"))) {
            addSeasonNavigator(node, children == null ? new JSONArray() : children);
        }
        if ("movie".equals(node.optString("kind")) || "series".equals(node.optString("kind")))
            addCastSection(node.optJSONArray("cast"));
        if (!externalRecommendation && ("movie".equals(node.optString("kind"))
                || "series".equals(node.optString("kind")))) {
            addRecommendationSection(node, "library");
            addRecommendationSection(node, "external");
        }
        if (!"series".equals(node.optString("kind")) && children != null && children.length() > 0) {
            addSectionHeader("Explorar", "Selecciona para continuar");
            addGrid(toList(children));
        }
        if (files != null && files.length() > 0) {
            if (!"movie".equals(node.optString("kind"))) addEpisodeList(files, node.optString("poster_url", ""), node);
        }
        if (!externalRecommendation && (files == null || files.length() == 0)
                && (children == null || children.length() == 0)
                && (node.optJSONArray("missing_seasons") == null
                    || node.optJSONArray("missing_seasons").length() == 0)
                && !node.optString("kind").equals("movie")) addEmpty("No se encontraron episodios.");
        restorePendingFocus();
    }

    void showSeriesSeasons(JSONObject seriesSummary, boolean returnToDetail) {
        if (seriesSummary == null || !"series".equals(seriesSummary.optString("kind"))) return;
        String seriesId = seriesSummary.optString("id", "");
        if (seriesId.isEmpty()) return;
        if (!showingSeasons) {
            seasonsReturnScreen = (returnToDetail || showingDetail) ? "detail"
                    : !breadcrumbs.isEmpty() ? "collection"
                    : libraryMode ? "library" : lastSearchQuery != null ? "search" : "home";
            seasonsReturnDetailId = (returnToDetail || showingDetail) ? seriesId : "";
            seasonsReturnScrollY = contentScroller == null ? 0 : contentScroller.getScrollY();
            seasonsReturnFocusTag = focusedTagWithPrefix("catalog-node:");
            if (backButton != null) backButton.setVisibility(View.VISIBLE);
        }
        showingSeasons = true;
        seasonsSeriesId = seriesId;
        showingDetail = false;
        if (alphabetToggleButton != null) alphabetToggleButton.setVisibility(View.GONE);
        removeAlphabetRail();
        content.removeAllViews();
        if (contentScroller != null) contentScroller.scrollTo(0, 0);
        showLoading(t("Cargando temporadas…"));
        io.execute(() -> {
            try {
                JSONObject fullSeries = getJson("/api/v1/catalog/" + enc(seriesId));
                runOnUiThread(() -> {
                    if (!showingSeasons || !seriesId.equals(seasonsSeriesId)) return;
                    renderSeasonsWindow(fullSeries);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (showingSeasons && seriesId.equals(seasonsSeriesId)) renderError(e.getMessage());
                });
            }
        });
    }

    void renderSeasonsWindow(JSONObject series) {
        content.removeAllViews();
        addSectionHeader(t("Temporadas"), displayTitle(series));
        TextView help = label(t("Selecciona una temporada para ver sus capítulos."), 13, MUTED, false);
        help.setPadding(d(20), 0, d(20), d(14));
        content.addView(help);
        JSONArray children = series.optJSONArray("children");
        List<JSONObject> seasons = new ArrayList<>();
        if (children != null) {
            for (int i = 0; i < children.length(); i++) {
                JSONObject child = children.optJSONObject(i);
                if (child != null && "season".equals(child.optString("kind"))) seasons.add(child);
            }
        }
        JSONArray missingNumbers = series.optJSONArray("missing_seasons");
        if (missingNumbers != null) {
            for (int i = 0; i < missingNumbers.length(); i++) {
                int number = missingNumbers.optInt(i, -1);
                if (number <= 0 || findSeasonByNumber(seasons, number) != null) continue;
                JSONObject placeholder = new JSONObject();
                try {
                    placeholder.put("id", "missing-season:" + series.optString("id") + ":" + number);
                    placeholder.put("kind", "season");
                    placeholder.put("season_number", number);
                    placeholder.put("title", "Temporada " + String.format(java.util.Locale.ROOT, "%02d", number));
                    placeholder.put("display_title", placeholder.optString("title"));
                    placeholder.put("poster_url", series.optString("poster_url", ""));
                    placeholder.put("is_placeholder", true);
                    JSONObject statuses = series.optJSONObject("season_request_statuses");
                    if (statuses != null) placeholder.put("request_status", statuses.optString(String.valueOf(number), ""));
                } catch (JSONException ignored) { }
                seasons.add(placeholder);
            }
        }
        Collections.sort(seasons, (left, right) -> Integer.compare(
                left.optInt("season_number", Integer.MAX_VALUE),
                right.optInt("season_number", Integer.MAX_VALUE)));
        if (seasons.isEmpty()) {
            addEmpty(t("No se encontraron temporadas."));
            return;
        }
        int screenWidthDp = Math.round(getResources().getDisplayMetrics().widthPixels
                / getResources().getDisplayMetrics().density);
        int columns = isTelevision() ? Math.max(2, Math.min(6, (screenWidthDp - 32) / 170))
                : (getResources().getConfiguration().orientation == 2 ? 4 : 2);
        int cardWidthDp = Math.max(1, (screenWidthDp - 32 - columns * 8) / columns);
        int rowIndex = 0;
        LinearLayout row = null;
        for (JSONObject season : seasons) {
            if (rowIndex % columns == 0) {
                row = new LinearLayout(this);
                row.setGravity(Gravity.TOP);
                row.setPadding(d(16), 0, d(16), d(14));
                content.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
            final JSONObject selectedSeason = season;
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setFocusable(true);
            card.setClickable(!season.optBoolean("is_placeholder"));
            card.setLongClickable(!season.optBoolean("is_placeholder"));
            applyTvFocusStyle(card, true);
            FrameLayout art = new FrameLayout(this);
            art.setBackground(round(PANEL, d(9)));
            ImageView poster = new ImageView(this);
            poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
            art.addView(poster, new FrameLayout.LayoutParams(-1, -1));
            showPoster(season.optString("poster_url", series.optString("poster_url", "")), poster, false);
            if (season.optBoolean("is_placeholder")) {
                View shade = new View(this);
                shade.setBackgroundColor(0x99090A0D);
                art.addView(shade, new FrameLayout.LayoutParams(-1, -1));
                TextView missing = label("pending".equals(season.optString("request_status"))
                        || "approved".equals(season.optString("request_status"))
                        ? t("Solicitada") : t("Pendiente"), 11, Color.WHITE, true);
                missing.setGravity(Gravity.CENTER);
                missing.setBackground(round(0xDD343945, d(7)));
                FrameLayout.LayoutParams badge = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER);
                art.addView(missing, badge);
            }
            LinearLayout.LayoutParams artParams = new LinearLayout.LayoutParams(-1, d(205));
            card.addView(art, artParams);
            TextView title = labelRaw(displayTitle(season), 14, Color.WHITE, true);
            title.setMaxLines(2);
            title.setPadding(d(3), d(8), d(3), 0);
            card.addView(title);
            TextView meta = label(cardSubtitle(season), 11, MUTED, false);
            meta.setPadding(d(3), d(3), d(3), 0);
            card.addView(meta);
            card.setTag("season-window:" + season.optString("id"));
            card.setOnClickListener(v -> {
                if (selectedSeason.optBoolean("is_placeholder")) return;
                openSeasonFromWindow(series, selectedSeason);
            });
            if (!season.optBoolean("is_placeholder"))
                card.setOnLongClickListener(v -> { showActions(selectedSeason); return true; });
            LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(d(cardWidthDp), -2);
            cardParams.setMargins(d(4), 0, d(4), 0);
            row.addView(card, cardParams);
            rowIndex++;
        }
        loadVisibleLazyRows();
        if (isTelevision() && content.getChildCount() > 3
                && content.getChildAt(3) instanceof ViewGroup) {
            ViewGroup firstRow = (ViewGroup) content.getChildAt(3);
            if (firstRow.getChildCount() > 0) firstRow.getChildAt(0).requestFocus();
        }
    }

    JSONObject findSeasonByNumber(List<JSONObject> seasons, int number) {
        for (JSONObject season : seasons)
            if (season.optInt("season_number", -1) == number) return season;
        return null;
    }

    void openSeasonFromWindow(JSONObject series, JSONObject season) {
        String id = season.optString("id", "");
        if (id.isEmpty()) return;
        seasonDetailParentId = series.optString("id", "");
        showingSeasons = false;
        showingDetail = true;
        showLoading(t("Cargando temporada…"));
        io.execute(() -> {
            try {
                JSONObject fullSeason = getCatalogNode(id);
                runOnUiThread(() -> renderDetail(fullSeason));
            } catch (Exception e) { runOnUiThread(() -> renderError(e.getMessage())); }
        });
    }

    void returnFromSeasonWindow() {
        showingSeasons = false;
        seasonsSeriesId = "";
        String screen = seasonsReturnScreen;
        String detailId = seasonsReturnDetailId;
        int scrollY = seasonsReturnScrollY;
        String focusTag = seasonsReturnFocusTag;
        seasonsReturnScreen = "";
        seasonsReturnDetailId = "";
        seasonsReturnFocusTag = "";
        pendingFocusRestoreTag = focusTag;
        if ("detail".equals(screen) && !detailId.isEmpty()) {
            io.execute(() -> {
                try {
                    JSONObject node = getCatalogNode(detailId);
                    runOnUiThread(() -> renderDetail(node));
                } catch (Exception e) { runOnUiThread(this::loadHome); }
            });
        } else if ("collection".equals(screen) && !breadcrumbs.isEmpty()) {
            pendingListingRestoreY = scrollY;
            showCollectionContents(breadcrumbs.get(breadcrumbs.size() - 1));
        } else if ("library".equals(screen)) {
            pendingListingRestoreY = scrollY;
            openLibrary(currentLibrary);
        } else if ("search".equals(screen) && lastSearchQuery != null) {
            pendingListingRestoreY = scrollY;
            performSearch(lastSearchQuery);
        } else loadHome();
    }

    void addSeasonNavigator(JSONObject seriesNode, JSONArray children) {
        List<JSONObject> availableSeasons = new ArrayList<>();
        List<JSONObject> allSeasons = new ArrayList<>();
        Map<Integer, JSONObject> seasonsByNumber = new HashMap<>();
        for (int i = 0; i < children.length(); i++) {
            JSONObject child = children.optJSONObject(i);
            if (child == null || !"season".equals(child.optString("kind"))) continue;
            int number = child.optInt("season_number", -1);
            if (number >= 0) seasonsByNumber.put(number, child);
            allSeasons.add(child);
            if (!child.optBoolean("is_placeholder")) availableSeasons.add(child);
        }
        Collections.sort(availableSeasons, (left, right) ->
                Integer.compare(left.optInt("season_number"), right.optInt("season_number")));
        JSONArray missingNumbers = seriesNode.optJSONArray("missing_seasons");
        if (missingNumbers != null) {
            for (int i = 0; i < missingNumbers.length(); i++) {
                int number = missingNumbers.optInt(i, -1);
                if (number < 0 || seasonsByNumber.containsKey(number)) continue;
                JSONObject season = new JSONObject();
                try {
                    season.put("id", "missing-season:" + seriesNode.optString("id") + ":" + number);
                    season.put("kind", "season");
                    season.put("title", "Temporada " + String.format(java.util.Locale.ROOT, "%02d", number));
                    season.put("display_title", season.optString("title"));
                    season.put("season_number", number);
                    season.put("poster_url", seriesNode.optString("poster_url", ""));
                    season.put("is_placeholder", true);
                    season.put("is_missing_season", true);
                    JSONObject requestStatuses = seriesNode.optJSONObject("season_request_statuses");
                    if (requestStatuses != null) {
                        String status = requestStatuses.optString(String.valueOf(number), "");
                        if (!status.isEmpty()) season.put("request_status", status);
                    }
                } catch (JSONException ignored) { }
                allSeasons.add(season);
                seasonsByNumber.put(number, season);
            }
        }
        Collections.sort(allSeasons, (left, right) -> Integer.compare(
                left.optInt("season_number", Integer.MAX_VALUE),
                right.optInt("season_number", Integer.MAX_VALUE)));
        if (!allSeasons.isEmpty()) {
            LinearLayout section = new LinearLayout(this);
            section.setOrientation(LinearLayout.VERTICAL);
            section.setPadding(d(20), d(15), d(20), d(8));
            TextView heading = label("Temporadas", 22, Color.WHITE, true);
            section.addView(heading);
            HorizontalScrollView seasonScroll = new HorizontalScrollView(this);
            seasonScroll.setHorizontalScrollBarEnabled(false);
            seasonScroll.setClipChildren(false);
            seasonScroll.setClipToPadding(false);
            seasonScroll.setTag("zinema-lazy-posters");
            LinearLayout seasonCards = new LinearLayout(this);
            seasonCards.setOrientation(LinearLayout.HORIZONTAL);
            seasonCards.setClipChildren(false);
            seasonCards.setPadding(d(2), d(8), d(12), d(10));
            seasonScroll.addView(seasonCards);
            section.addView(seasonScroll, new LinearLayout.LayoutParams(-1, -2));
            LinearLayout episodes = new LinearLayout(this);
            episodes.setOrientation(LinearLayout.VERTICAL);
            section.addView(episodes, new LinearLayout.LayoutParams(-1, -2));
            content.addView(section, new LinearLayout.LayoutParams(-1, -2));
            final JSONObject[] selectedSeason = {availableSeasons.isEmpty() ? null : availableSeasons.get(0)};
            final boolean[] userSelectedSeason = {false};
            List<View> seasonTiles = new ArrayList<>();
            List<TextView> seasonSelectionMarks = new ArrayList<>();
            List<TextView> seasonNumbers = new ArrayList<>();
            List<ImageView> seasonPosters = new ArrayList<>();
            List<TextView> seasonRequestBadges = new ArrayList<>();
            for (JSONObject season : allSeasons) {
                LinearLayout tile = new LinearLayout(this);
                tile.setOrientation(LinearLayout.VERTICAL);
                tile.setGravity(Gravity.CENTER_HORIZONTAL);
                boolean missingSeason = season.optBoolean("is_placeholder");
                boolean alreadyRequested = "pending".equals(season.optString("request_status"))
                        || "sending".equals(season.optString("request_status"))
                        || "approved".equals(season.optString("request_status"));
                boolean incomplete = season.optBoolean("incomplete")
                        || season.optInt("missing_episode_count") > 0;
                tile.setFocusable(true);
                tile.setClickable(!missingSeason);
                tile.setLongClickable(missingSeason || incomplete);
                tile.setContentDescription(t("Temporada") + " "
                        + String.format(java.util.Locale.ROOT, "%02d", season.optInt("season_number")));
                applyTvFocusStyle(tile, true);
                FrameLayout posterFrame = new FrameLayout(this);
                GradientDrawable posterFrameBackground = new GradientDrawable();
                posterFrameBackground.setColor(PANEL);
                posterFrameBackground.setCornerRadius(d(7));
                posterFrameBackground.setStroke(d(2), 0xFF626A78);
                posterFrame.setBackground(posterFrameBackground);
                ImageView poster = new ImageView(this);
                poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
                posterFrame.addView(poster, new FrameLayout.LayoutParams(-1, -1));
                seasonPosters.add(poster);
                TextView requestBadge = null;
                if (missingSeason) {
                    View shade = new View(this);
                    shade.setBackgroundColor(0xB8000000);
                    posterFrame.addView(shade, new FrameLayout.LayoutParams(-1, -1));
                    TextView missing = label(alreadyRequested ? t("Solicitada") : t("Pendiente"),
                            9, Color.WHITE, true);
                    missing.setGravity(Gravity.CENTER);
                    missing.setPadding(d(4), d(4), d(4), d(4));
                    missing.setBackground(round(alreadyRequested ? 0xDD477A55 : 0xDD6C717A, d(6)));
                    FrameLayout.LayoutParams missingParams = new FrameLayout.LayoutParams(-1, -2,
                            Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
                    missingParams.setMargins(d(4), 0, d(4), d(5));
                    posterFrame.addView(missing, missingParams);
                    requestBadge = missing;
                } else if (incomplete) {
                    TextView incompleteFlag = label("⚠", 15, 0xFF211600, true);
                    incompleteFlag.setGravity(Gravity.CENTER);
                    incompleteFlag.setContentDescription(t("Temporada incompleta"));
                    incompleteFlag.setBackground(round(0xFFFFC857, d(16)));
                    FrameLayout.LayoutParams incompleteParams = new FrameLayout.LayoutParams(
                            d(28), d(28), Gravity.TOP | Gravity.RIGHT);
                    incompleteParams.setMargins(0, d(4), d(4), 0);
                    posterFrame.addView(incompleteFlag, incompleteParams);
                }
                if (!missingSeason && incomplete) {
                    TextView requestedFlag = label(t("Solicitada"), 9, Color.WHITE, true);
                    requestedFlag.setPadding(d(5), d(4), d(5), d(4));
                    requestedFlag.setBackground(round(0xDD477A55, d(6)));
                    requestedFlag.setVisibility(alreadyRequested ? View.VISIBLE : View.GONE);
                    FrameLayout.LayoutParams requestedParams = new FrameLayout.LayoutParams(
                            -2, -2, Gravity.BOTTOM | Gravity.LEFT);
                    requestedParams.setMargins(d(4), 0, 0, d(4));
                    posterFrame.addView(requestedFlag, requestedParams);
                    requestBadge = requestedFlag;
                }
                if (!missingSeason) {
                    TextView heart = favoriteButton(season, 30, 18);
                    FrameLayout.LayoutParams heartParams = new FrameLayout.LayoutParams(
                            d(30), d(30), Gravity.TOP | Gravity.LEFT);
                    heartParams.setMargins(d(4), d(4), 0, 0);
                    posterFrame.addView(heart, heartParams);
                }
                seasonRequestBadges.add(requestBadge);
                TextView selectedMark = label("✓", 16, 0xFF241A00, true);
                selectedMark.setGravity(Gravity.CENTER);
                selectedMark.setBackground(round(0xFFFFC857, d(20)));
                selectedMark.setElevation(d(3));
                FrameLayout.LayoutParams markParams = new FrameLayout.LayoutParams(d(28), d(28),
                        Gravity.TOP | Gravity.RIGHT);
                markParams.setMargins(0, d(5), d(5), 0);
                posterFrame.addView(selectedMark, markParams);
                seasonSelectionMarks.add(selectedMark);
                showPoster(season.optString("poster_url", seriesNode.optString("poster_url", "")),
                        poster, true);
                LinearLayout.LayoutParams posterParams = new LinearLayout.LayoutParams(d(72), d(102));
                posterParams.setMargins(d(5), d(3), d(5), 0);
                tile.addView(posterFrame, posterParams);
                TextView number = label(String.format(java.util.Locale.ROOT, "T%02d",
                        season.optInt("season_number")), 12,
                        missingSeason ? MUTED : Color.WHITE, true);
                number.setGravity(Gravity.CENTER);
                number.setPadding(0, d(5), 0, 0);
                tile.addView(number, new LinearLayout.LayoutParams(-1, -2));
                seasonNumbers.add(number);
                LinearLayout.LayoutParams tileParams = new LinearLayout.LayoutParams(d(88), -2);
                tileParams.rightMargin = d(4);
                seasonCards.addView(tile, tileParams);
                seasonTiles.add(tile);
            }
            Runnable updateSeasonSelection = () -> {
                String selectedId = selectedSeason[0] == null ? "" : selectedSeason[0].optString("id", "");
                for (int i = 0; i < seasonTiles.size(); i++) {
                    JSONObject season = allSeasons.get(i);
                    FrameLayout frame = (FrameLayout) ((LinearLayout) seasonTiles.get(i)).getChildAt(0);
                    GradientDrawable frameBackground = new GradientDrawable();
                    boolean selected = selectedId.equals(season.optString("id", ""));
                    frameBackground.setColor(selected ? 0xFF3A3020 : PANEL);
                    frameBackground.setCornerRadius(d(7));
                    frameBackground.setStroke(d(selected ? 4 : 1),
                            selected ? 0xFFFFC857 : season.optBoolean("is_placeholder")
                                    ? 0xFF777777 : 0xFF626A78);
                    frame.setBackground(frameBackground);
                    seasonTiles.get(i).setSelected(selected);
                    seasonTiles.get(i).setElevation(d(selected ? 5 : 0));
                    seasonSelectionMarks.get(i).setVisibility(selected ? View.VISIBLE : View.GONE);
                    seasonNumbers.get(i).setTextColor(selected ? 0xFFFFD778
                            : season.optBoolean("is_placeholder") ? MUTED : Color.WHITE);
                }
            };
            for (int i = 0; i < allSeasons.size(); i++) {
                final JSONObject season = allSeasons.get(i);
                final View tile = seasonTiles.get(i);
                final TextView requestBadge = seasonRequestBadges.get(i);
                final boolean missingSeason = season.optBoolean("is_placeholder");
                final boolean incomplete = season.optBoolean("incomplete")
                        || season.optInt("missing_episode_count") > 0;
                tile.setOnClickListener(view -> {
                    if (missingSeason) return;
                    userSelectedSeason[0] = true;
                    selectedSeason[0] = season;
                    updateSeasonSelection.run();
                    loadSeasonEpisodes(seriesNode, season, episodes);
                });
                if (missingSeason || incomplete) {
                    tile.setOnLongClickListener(view -> {
                        String requestStatus = season.optString("request_status", "");
                        if ("pending".equals(requestStatus) || "sending".equals(requestStatus)
                                || "approved".equals(requestStatus)) {
                            Toast.makeText(this, t("Esta temporada ya tiene una solicitud."),
                                    Toast.LENGTH_LONG).show();
                        } else if (missingSeason) {
                            requestSeason(seriesNode, season, requestBadge);
                        } else {
                            requestMissingSeasonEpisodes(seriesNode, season, requestBadge);
                        }
                        return true;
                    });
                }
            }
            updateSeasonSelection.run();
            installLazyRowScroll(seasonScroll);
            if (selectedSeason[0] != null) loadSeasonEpisodes(seriesNode, selectedSeason[0], episodes);
            else {
                TextView emptyEpisodes = label(t("No hay temporadas disponibles para reproducir."),
                        13, MUTED, false);
                emptyEpisodes.setPadding(d(4), d(10), d(4), d(10));
                episodes.addView(emptyEpisodes);
            }
            if (missingNumbers != null && missingNumbers.length() > 0) {
                io.execute(() -> {
                    try {
                        JSONObject artwork = getJson("/api/v1/catalog/" + enc(seriesNode.optString("id"))
                                + "/missing-season-artwork");
                        JSONArray seasonArt = artwork.optJSONArray("seasons");
                        if (seasonArt == null) return;
                        runOnUiThread(() -> {
                            if (!showingDetail || !seriesNode.optString("id").equals(detailNodeId)) return;
                            for (int i = 0; i < seasonArt.length(); i++) {
                                JSONObject art = seasonArt.optJSONObject(i);
                                if (art == null || art.optString("poster_url").isEmpty()) continue;
                                JSONObject season = seasonsByNumber.get(art.optInt("season_number", -1));
                                if (season == null) continue;
                                try { season.put("poster_url", art.optString("poster_url")); }
                                catch (JSONException ignored) { }
                                int index = allSeasons.indexOf(season);
                                if (index >= 0) showPoster(art.optString("poster_url"),
                                        seasonPosters.get(index), false);
                            }
                        });
                    } catch (Exception ignored) { }
                });
            }
            if (availableSeasons.size() > 1) {
                io.execute(() -> {
                    JSONObject lastSeenSeason = null;
                    try {
                        for (JSONObject seasonStub : availableSeasons) {
                            String seasonId = seasonStub.optString("id", "");
                            if (seasonId.isEmpty()) continue;
                            JSONObject seasonDetail = getJson("/api/v1/catalog/" + enc(seasonId));
                            JSONArray files = seasonDetail.optJSONArray("files");
                            if (files == null) continue;
                            boolean hasSeenEpisode = false;
                            for (int i = 0; i < files.length(); i++) {
                                JSONObject episode = files.optJSONObject(i);
                                if (episode != null && isMediaSeen(episode)) {
                                    hasSeenEpisode = true;
                                    break;
                                }
                            }
                            if (hasSeenEpisode) lastSeenSeason = seasonStub;
                        }
                    } catch (Exception ignored) { }
                    JSONObject watchedSeason = lastSeenSeason;
                    if (watchedSeason == null) return;
                    runOnUiThread(() -> {
                        if (!showingDetail || !seriesNode.optString("id").equals(detailNodeId)
                                || userSelectedSeason[0]) return;
                        selectedSeason[0] = watchedSeason;
                        updateSeasonSelection.run();
                        int index = allSeasons.indexOf(watchedSeason);
                        if (index >= 0) seasonScroll.smoothScrollTo(d(Math.max(0, index * 92)), 0);
                        loadSeasonEpisodes(seriesNode, watchedSeason, episodes);
                    });
                });
            }
        }
        refreshPlaybackCapacityUi();
    }

    void loadSeasonEpisodes(JSONObject seriesNode, JSONObject seasonStub, LinearLayout target) {
        String seasonId = seasonStub.optString("id", "");
        if (seasonId.isEmpty()) return;
        target.removeAllViews();
        target.setTag("season-content:" + seasonId);
        LinearLayout loading = new LinearLayout(this);
        loading.setGravity(Gravity.CENTER_VERTICAL);
        loading.setPadding(0, d(12), 0, d(12));
        ProgressBar indicator = new ProgressBar(this, null, android.R.attr.progressBarStyleSmall);
        loading.addView(indicator, new LinearLayout.LayoutParams(d(20), d(20)));
        TextView loadingText = label("Cargando episodios…", 13, MUTED, false);
        LinearLayout.LayoutParams loadingTextParams = new LinearLayout.LayoutParams(-2, -2);
        loadingTextParams.leftMargin = d(9);
        loading.addView(loadingText, loadingTextParams);
        target.addView(loading);
        io.execute(() -> {
            try {
                JSONObject season = getJson("/api/v1/catalog/" + enc(seasonId));
                runOnUiThread(() -> {
                    if (!showingDetail || !seriesNode.optString("id").equals(detailNodeId)
                            || !("season-content:" + seasonId).equals(target.getTag())) return;
                    target.removeAllViews();
                    JSONArray files = season.optJSONArray("files");
                    if (files == null || files.length() == 0) {
                        TextView empty = label("No se encontraron episodios.", 13, MUTED, false);
                        empty.setPadding(0, d(12), 0, d(12));
                        target.addView(empty);
                    } else {
                        addEpisodeList(files, season.optString("poster_url",
                                seriesNode.optString("poster_url", "")), season, target);
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (!showingDetail || !seriesNode.optString("id").equals(detailNodeId)
                            || !("season-content:" + seasonId).equals(target.getTag())) return;
                    target.removeAllViews();
                    TextView error = label(t("No se pudieron cargar los episodios: ") + e.getMessage(),
                            13, MUTED, false);
                    error.setPadding(0, d(12), 0, d(12));
                    target.addView(error);
                });
            }
        });
    }

    String join(JSONArray values) {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < values.length(); i++) {
            if (i > 0) result.append(" · ");
            result.append(genreLabel(values.optString(i)));
        }
        return result.toString();
    }

    String genreLabel(String genre) {
        if (prefs == null || !"eu".equals(prefs.getString("language", "eu"))) return genre;
        switch (genre) {
            case "Acción": return "Ekintza";
            case "Aventura": return "Abentura";
            case "Animación": return "Animazioa";
            case "Comedia": return "Komedia";
            case "Crimen": return "Krimena";
            case "Documental": return "Dokumentala";
            case "Drama": return "Drama";
            case "Familia": return "Familia";
            case "Fantasía": return "Fantasia";
            case "Historia": return "Historia";
            case "Terror": return "Beldurrezkoa";
            case "Música": return "Musika";
            case "Misterio": return "Misterioa";
            case "Romance": return "Erromantzea";
            case "Ciencia ficción": return "Zientzia-fikzioa";
            case "Suspense": return "Suspense";
            case "Bélica": return "Gerra";
            case "Reality": return "Reality";
            case "Kids": return "Haurrak";
            case "Soap": return "Telenobela";
            case "Talk": return "Eztabaida";
            case "News": return "Albisteak";
            case "War & Politics": return "Gerra eta politika";
            case "Sci-Fi & Fantasy": return "Zientzia-fikzioa eta fantasia";
            case "Action & Adventure": return "Ekintza eta abentura";
            case "TV Movie": return "Telebistarako filma";
            default: return genre;
        }
    }

    String kindLabel(String kind) {
        if ("eu".equals(prefs.getString("language", "eu"))) {
            if ("movie".equals(kind)) return "FILMA";
            if ("series".equals(kind)) return "TELESAILA";
            if ("season".equals(kind)) return "DENBORALDIA";
            if ("collection".equals(kind)) return "BILDUMA";
            if ("episode".equals(kind)) return "ATALA";
        }
        if ("movie".equals(kind)) return "PELÍCULA";
        if ("series".equals(kind)) return "SERIE";
        if ("season".equals(kind)) return "TEMPORADA";
        if ("collection".equals(kind)) return "COLECCIÓN";
        if ("episode".equals(kind)) return "CAPÍTULO";
        return kind == null ? "" : kind.toUpperCase(java.util.Locale.ROOT);
    }

    String t(String text) {
        if (text == null || prefs == null || !"eu".equals(prefs.getString("language", "eu"))) return text;
        switch (text) {
            case "INCOMPLETA": return "OSATUGABEA";
            case "Serie incompleta": return "Telesaila osatu gabe";
            case "Temporada incompleta": return "Denboraldia osatu gabe";
            case "Faltan": return "Falta dira";
            case "capítulo": return "atal";
            case "capítulos": return "atal";
            case "Inicio": return "Hasiera";
            case "Lo más nuevo": return "Eduki berrienak";
            case "Más vistos": return "Ikusienak";
            case "Ver más películas": return "Ikusi film gehiago";
            case "Ver más series": return "Ikusi telesail gehiago";
            case "visualización": return "ikustaldi";
            case "visualizaciones": return "ikustaldi";
            case "Todas las plazas están ocupadas": return "Plaza guztiak beteta daude";
            case "Puedes navegar por el catálogo; espera a que se libere una plaza para reproducir.":
                return "Katalogoan nabiga dezakezu; erreproduzitzeko plaza bat libre egon arte itxaron.";
            case "Tu plaza está reservada durante": return "Zure plaza gordeta dago denbora honetan:";
            case "Todas las plazas están ocupadas. Espera a que se libere una.":
                return "Plaza guztiak beteta daude. Itxaron bat libre geratu arte.";
            case "Reproducciones simultáneas": return "Aldibereko erreprodukzioak";
            case "Número máximo de dispositivos reproduciendo a la vez.":
                return "Aldi berean erreproduzi dezaketen gailuen gehieneko kopurua.";
            case "Máximo de usuarios": return "Gehieneko erabiltzaile kopurua";
            case "Guardar límite": return "Muga gorde";
            case "Introduce un límite entre 1 y 32.": return "Sartu 1 eta 32 arteko muga.";
            case "Límite de reproducción guardado.": return "Erreprodukzio-muga gorde da.";
            case "No se pudo cargar el límite de reproducción: ":
                return "Ezin izan da erreprodukzio-muga kargatu: ";
            case "Favoritos": return "Gogokoenak";
            case "Añadir a favoritos": return "Gogokoetara gehitu";
            case "Quitar de favoritos": return "Gogokoetatik kendu";
            case "Añadido a favoritos": return "Gogokoetara gehituta";
            case "Eliminado de favoritos": return "Gogokoetatik kenduta";
            case "Más como esto en tu catálogo": return "Antzeko gehiago zure katalogoan";
            case "Más sugerencias de TMDb": return "TMDb-ko iradokizun gehiago";
            case "TMDb populares": return "TMDb-ko ezagunenak";
            case "Más populares en TMDb": return "TMDb-ko ezagunenak";
            case "Películas y series ordenadas por popularidad de TMDb":
                return "TMDb-ko ospearen arabera ordenatutako filmak eta telesailak";
            case "Cargando títulos de TMDb…": return "TMDb-ko tituluak kargatzen…";
            case "TMDb no devolvió títulos para esta temática":
                return "TMDb-k ez du gai honetarako titulurik itzuli";
            case "No se pudieron cargar los títulos de TMDb: ":
                return "Ezin izan dira TMDb-ko tituluak kargatu: ";
            case "En biblioteca": return "Liburutegian";
            case "Ya disponible en la biblioteca": return "Dagoeneko liburutegian dago";
            case "Reproducir normalmente": return "Erreproduzitu normalean";
            case "Opciones de reproducción": return "Erreprodukzio-aukerak";
            case "Vídeo en curso": return "Abian dagoen bideoa";
            case "Este vídeo está en curso. ¿Quieres continuar desde %s?":
                return "Bideo hau abian dago. Hemendik jarraitu nahi duzu: %s?";
            case "Leer más": return "Irakurri gehiago";
            case "Leer menos": return "Irakurri gutxiago";
            case "Cargando sugerencias…": return "Iradokizunak kargatzen…";
            case "Abrir detalle": return "Xehetasunak ireki";
            case "Solicitar descarga": return "Deskarga eskatu";
            case "Pedir": return "Eskatu";
            case "Solicitado": return "Eskatuta";
            case "Vas a crear una solicitud de descarga para:":
                return "Deskarga eskaria sortuko duzu honetarako:";
            case "Solicitud enviada": return "Eskaera bidalita";
            case "Ya solicitado": return "Dagoeneko eskatuta";
            case "No se encontraron sugerencias visibles. Pulsa para seguir buscando.":
                return "Ez da iradokizun ikusgarririk aurkitu. Sakatu bilatzen jarraitzeko.";
            case "No se pudieron cargar las sugerencias: ":
                return "Ezin izan dira iradokizunak kargatu: ";
            case "Perfiles": return "Profilak";
            case "Perfil": return "Profila";
            case "Cambiar perfil": return "Profila aldatu";
            case "Salir": return "Irten";
            case "Cerrar sesión": return "Saioa itxi";
            case "¿Quién está viendo?": return "Nor ari da ikusten?";
            case "Cada perfil conserva su lista y su progreso de reproducción.":
                return "Profil bakoitzak bere zerrenda eta erreprodukzio-aurrerapena gordetzen ditu.";
            case "Perfil actual": return "Uneko profila";
            case "Perfil infantil": return "Haurren profila";
            case "Perfil infantil · filtro por género": return "Haurren profila · genero-iragazkia";
            case "Oculta títulos de Guerra, Crimen, Drama, Terror y Western, salvo los que también incluyan Familia.":
                return "Gerra, krimen, drama, beldurrezko eta western generoak dituzten tituluak ezkutatzen ditu, Familia ere badutenak izan ezik.";
            case "Este contenido no está disponible en un perfil infantil.":
                return "Eduki hau ez dago eskuragarri haurren profilean.";
            case "Esta opción no está disponible en un perfil infantil.":
                return "Aukera hau ez dago eskuragarri haurren profilean.";
            case "Solo los administradores pueden modificar los metadatos.":
                return "Administratzaileek soilik alda ditzakete metadatuak.";
            case "Menú de perfil": return "Profilaren menua";
            case "No hay contenido infantil para esta búsqueda.":
                return "Ez dago haurrentzako edukirik bilaketa honetarako.";
            case "Vincular este dispositivo": return "Gailu hau lotu";
            case "Introduce la clave del NAS; se guardará una credencial exclusiva para este dispositivo.":
                return "Sartu NASeko gakoa; gailu honetarako kredentzial esklusibo bat gordeko da.";
            case "Introduce la clave de vinculación del NAS para este dispositivo.":
                return "Sartu NASeko lotura-gakoa gailu honetarako.";
            case "Vinculando este dispositivo…": return "Gailu hau lotzen…";
            case "Usar": return "Erabili";
            case "Editar perfil": return "Profila editatu";
            case "Añadir perfil": return "Gehitu profila";
            case "Crear perfil": return "Sortu profila";
            case "Nombre": return "Izena";
            case "Nombre del perfil": return "Profilaren izena";
            case "Elige un avatar": return "Aukeratu avatar bat";
            case "Avatar": return "Avatarra";
            case "Guardar perfil": return "Gorde profila";
            case "Eliminar": return "Ezabatu";
            case "Eliminar perfil": return "Profila ezabatu";
            case "Se eliminará el perfil de este dispositivo.":
                return "Profila gailu honetatik ezabatuko da.";
            case "Escribe un nombre para el perfil.": return "Idatzi profilaren izena.";
            case "Crea un perfil para continuar.": return "Sortu profil bat jarraitzeko.";
            case "Atrás": return "Atzera";
            case "Buscar": return "Bilatu";
            case "Servidor": return "Zerbitzaria";
            case "Películas": return "Filmak";
            case "Series": return "Telesailak";
            case "Seguir viendo": return "Ikusten jarraitu";
            case "Mi lista": return "Nire zerrenda";
            case "Colección": return "Bilduma";
            case "Temporada": return "Denboraldia";
            case "Temporadas": return "Denboraldiak";
            case "Explorar": return "Arakatu";
            case "Acciones": return "Ekintzak";
            case "Pedir contenido": return "Edukia eskatu";
            case "Pedir temporadas restantes": return "Gainerako denboraldiak eskatu";
            case "Ver temporadas": return "Denboraldiak ikusi";
            case "Cargando temporadas…": return "Denboraldiak kargatzen…";
            case "Cargando temporada…": return "Denboraldia kargatzen…";
            case "Selecciona una temporada para ver sus capítulos.": return "Hautatu denboraldi bat haren atalak ikusteko.";
            case "No se encontraron temporadas.": return "Ez da denboraldirik aurkitu.";
            case "Editar metadata": return "Metadatuak editatu";
            case "Pedir temporada completa": return "Denboraldi osoa eskatu";
            case "Pedir capítulos restantes": return "Falta diren atalak eskatu";
            case "temporada completa": return "denboraldi osoa";
            case "Solicitada": return "Eskatuta";
            case "Esta temporada ya tiene una solicitud.": return "Denboraldi honek eskaera bat du dagoeneko.";
            case "No hay temporadas disponibles para reproducir.":
                return "Ez dago erreproduzitzeko denboraldirik.";
            case "Gestión de cuentas": return "Kontuen kudeaketa";
            case "Gestión de Incoming": return "Incoming karpetaren kudeaketa";
            case "Detecta los vídeos de Incoming y edita su ruta de destino antes de moverlos.":
                return "Bilatu Incoming karpetako bideoak eta editatu helmugako bidea mugitu aurretik.";
            case "Detectar vídeos": return "Bideoak bilatu";
            case "Detectando vídeos…": return "Bideoak bilatzen…";
            case "No hay vídeos en Incoming.": return "Ez dago bideorik Incoming karpetan.";
            case "No se pudieron detectar los vídeos: ": return "Ezin izan dira bideoak aurkitu: ";
            case "Petición previa asociada": return "Aurreko eskaera lotuta";
            case "Ruta definitiva": return "Behin betiko bidea";
            case "Generar": return "Sortu";
            case "Moviendo…": return "Mugitzen…";
            case "Fichero movido; sincronización del catálogo en cola.":
                return "Fitxategia mugituta; katalogoaren sinkronizazioa ilaran dago.";
            case "Fichero movido; sincronización del catálogo iniciada.":
                return "Fitxategia mugituta; katalogoaren sinkronizazioa hasi da.";
            case "Fichero movido; sincronización no disponible (configura TMDb).":
                return "Fitxategia mugituta; sinkronizazioa ez dago erabilgarri (konfiguratu TMDb).";
            case "Fichero movido a su destino.": return "Fitxategia helmugara mugitu da.";
            case "No se pudo mover el fichero: ": return "Ezin izan da fitxategia mugitu: ";
            case "Toca un resultado para añadirlo a la petición. Puedes elegir la temporada de cada serie y enviar varios títulos juntos.":
                return "Ukitu emaitza bat eskaerara gehitzeko. Telesail bakoitzaren denboraldia aukeratu eta hainbat titulu batera bidal ditzakezu.";
            case "Toca un resultado para añadirlo a la petición.":
                return "Ukitu emaitza bat eskaerara gehitzeko.";
            case "Toca un resultado para abrir su tema en Euskal Encodings.":
                return "Ukitu emaitza Euskal Encodings-eko gaia irekitzeko.";
            case "No se pudo abrir el tema de Euskal Encodings.":
                return "Ezin izan da Euskal Encodings-eko gaia ireki.";
            case "Validando…": return "Egiaztatzen…";
            case "Título de película o serie": return "Filmaren edo telesailaren izenburua";
            case "Contenido seleccionado": return "Hautatutako edukia";
            case "Selecciona un resultado para continuar.": return "Hautatu emaitza bat jarraitzeko.";
            case "No se encontraron resultados.": return "Ez da emaitzarik aurkitu.";
            case "No se pudo buscar en TMDb: ": return "Ezin izan da TMDb-n bilatu: ";
            case "Cargando selección…": return "Hautapena kargatzen…";
            case "No se pudo cargar la selección: ": return "Ezin izan da hautapena kargatu: ";
            case "Serie completa": return "Telesail osoa";
            case "Selecciona una temporada": return "Hautatu denboraldi bat";
            case "Seleccionar temporada": return "Hautatu denboraldia";
            case "Enviar solicitud": return "Eskaera bidali";
            case "Añadir a la petición": return "Gehitu eskaerara";
            case "Elementos en la petición": return "Eskaerako elementuak";
            case "Enviar solicitudes": return "Eskaerak bidali";
            case "Enviando solicitudes…": return "Eskaerak bidaltzen…";
            case "Quitar": return "Kendu";
            case "Ese contenido ya está en la petición.": return "Eduki hori dagoeneko eskaeran dago.";
            case "Puedes añadir hasta 20 elementos.": return "Gehienez 20 elementu gehi ditzakezu.";
            case "Solicitud enviada a administración.": return "Eskaera administraziora bidali da.";
            case "No se pudo enviar la solicitud: ": return "Ezin izan da eskaera bidali: ";
            case "Enviar una solicitud para las temporadas o capítulos que faltan de ":
                return "Bidali falta diren denboraldiak edo atalak eskatzeko eskaera: ";
            case "Película": return "Filma";
            case "Serie": return "Telesaila";
            case "Solicitudes de contenido": return "Eduki-eskaerak";
            case "Cargando solicitudes…": return "Eskaerak kargatzen…";
            case "No se pudieron cargar las solicitudes.": return "Ezin izan dira eskaerak kargatu.";
            case "pendientes": return "zain";
            case "No hay solicitudes de contenido.": return "Ez dago eduki-eskaerarik.";
            case "Descargas manuales de Telegram": return "Eskuzko Telegram deskargak";
            case "Cargando descargas manuales…": return "Eskuzko deskargak kargatzen…";
            case "No hay vídeos manuales disponibles.": return "Ez dago eskuzko bideo eskuragarririk.";
            case "No se pudieron cargar las descargas manuales.": return "Ezin izan dira eskuzko deskargak kargatu.";
            case "Descargar": return "Deskargatu";
            case "Selecciona el archivo": return "Hautatu fitxategia";
            case "Capítulos disponibles": return "Atal eskuragarriak";
            case "Expandir capítulos": return "Zabaldu atalak";
            case "Contraer capítulos": return "Tolestu atalak";
            case "Descarga capítulo": return "Atala deskargatu";
            case "Iniciando…": return "Hasten…";
            case "Descarga iniciada en Incoming.": return "Deskarga Incoming karpetan hasi da.";
            case "Temporadas restantes": return "Gainerako denboraldiak";
            case "Solicitó": return "Eskatzailea";
            case "Aprobada": return "Onartuta";
            case "Validada": return "Balioztatuta";
            case "Pendiente de añadir": return "Gehitzeko zain";
            case "Pendientes de añadir": return "Gehitzeko zain";
            case "A la espera de ser añadido": return "Gehitzeko zain";
            case "Pendiente de mover": return "Mugitzeko zain";
            case "Temporadas pendientes": return "Gehitzeko zain dauden denboraldiak";
            case "Cargando episodios…": return "Atalak kargatzen…";
            case "No se pudieron cargar los episodios: ": return "Ezin izan dira atalak kargatu: ";
            case "Capítulos pendientes": return "Atalak gehitzeko zain";
            case "SOLICITUD VALIDADA": return "ESKAERA BALIOZTATUTA";
            case "Pendiente": return "Zain";
            case "Validar": return "Balioztatu";
            case "Enviando a Telegram…": return "Telegramera bidaltzen…";
            case "Reenviar a Telegram": return "Birbidali";
            case "Telegram enviado": return "Telegramera bidali da";
            case "Borrar": return "Ezabatu";
            case "Borrar película": return "Filma ezabatu";
            case "Borrar serie completa": return "Telesail osoa ezabatu";
            case "Borrar capítulo": return "Atala ezabatu";
            case "este capítulo": return "atal hau";
            case "Se borrarán físicamente los vídeos de la película y las carpetas que queden vacías: ":
                return "Filmaren bideoak eta hutsik geratzen diren karpetak ezabatuko dira: ";
            case "Se borrarán físicamente todos los episodios de la serie y las carpetas que queden vacías: ":
                return "Telesailaren atal guztiak eta hutsik geratzen diren karpetak ezabatuko dira: ";
            case "Se borrará físicamente el vídeo y su carpeta si queda vacía: ":
                return "Bideoa eta karpeta hutsik geratzen bada, ezabatu egingo dira: ";
            case "Película borrada.": return "Filma ezabatu da.";
            case "Serie y vídeos borrados.": return "Telesaila eta bideoak ezabatu dira.";
            case "Capítulo borrado.": return "Atala ezabatu da.";
            case "No se pudo borrar el contenido: ": return "Ezin izan da edukia ezabatu: ";
            case "Borrar solicitud": return "Eskaera ezabatu";
            case "¿Borrar la solicitud de ": return "Ezabatu nahi duzu honen eskaera: ";
            case "No se pudo actualizar la solicitud: ": return "Ezin izan da eskaera eguneratu: ";
            case "Marcar como visto": return "Ikusitzat markatu";
            case "Marcar como no visto": return "Ikusi gabe markatu";
            case "Reintentar metadata (TMDb)": return "Metadatuak berriro bilatu (TMDb)";
            case "Usar póster manual": return "Eskuzko posterra erabili";
            case "Usar mosaico de pósters": return "Posterren mosaikoa erabili";
            case "Metadata manual": return "Eskuzko metadatuak";
            case "Quitar de Seguir viendo": return "Ikusten jarraitutik kendu";
            case "Título": return "Izenburua";
            case "Título…": return "Izenburua…";
            case "Año": return "Urtea";
            case "Sinopsis": return "Laburpena";
            case "Seleccionar géneros": return "Generoak hautatu";
            case "Buscar imágenes": return "Irudiak bilatu";
            case "Guardar metadata": return "Metadatuak gorde";
            case "Cancelar": return "Utzi";
            case "Listo": return "Eginda";
            case "Añadir": return "Gehitu";
            case "Añadir nuevo": return "Berria gehitu";
            case "Añadir género": return "Generoa gehitu";
            case "Nombre del género": return "Generoaren izena";
            case "Selecciona los géneros": return "Hautatu generoak";
            case "Reproducir": return "Erreproduzitu";
            case "Ver episodios": return "Atalak ikusi";
            case "Reparto": return "Antzezleak";
            case "Reparto principal": return "Antzezle nagusiak";
            case "Episodios": return "Atalak";
            case "Detalles del archivo": return "Fitxategiaren xehetasunak";
            case "Selecciona un archivo": return "Hautatu fitxategi bat";
            case "Cerrar": return "Itxi";
            case "Selecciona para continuar": return "Hautatu jarraitzeko";
            case "No se encontraron episodios.": return "Ez da atalik aurkitu.";
            case "vídeo": return "bideo";
            case "vídeos": return "bideo";
            case "temporada": return "denboraldi";
            case "temporadas": return "denboraldi";
            case "título": return "izenburu";
            case "títulos": return "izenburu";
            case "VISTO": return "IKUSITA";
            case "CONTINUAR": return "JARRAITU";
            case "SIGUIENTE CAPÍTULO": return "HURRENGO ATALA";
            case "EMPEZAR SIGUIENTE TEMPORADA": return "HASI HURRENGO DENBORALDIA";
            case "CONTINUAR CAPÍTULO": return "ATALA IKUSTEN JARRAITU";
            case "CONTINUAR PELÍCULA": return "FILMA IKUSTEN JARRAITU";
            case "EN CURSO": return "ABIAN";
            case "Ir al detalle": return "Joan xehetasunera";
            case "Capítulo": return "Atala";
            case "Tu biblioteca está vacía. Sincroniza el catálogo en el servidor.":
                return "Zure liburutegia hutsik dago. Sinkronizatu katalogoa zerbitzarian.";
            case "Explora tu biblioteca": return "Arakatu zure liburutegia";
            case "No hay títulos en esta sección.": return "Atal honetan ez dago izenbururik.";
            case "Todos los géneros": return "Genero guztiak";
            case "Géneros": return "Generoak";
            case "Filtrar por género": return "Iragazi generoaren arabera";
            case "Aplicar": return "Aplikatu";
            case "Limpiar": return "Garbitu";
            case "No hay títulos que coincidan con los géneros seleccionados.":
                return "Ez dago hautatutako generoekin bat datorren izenbururik.";
            case "Cargando catálogo…": return "Katalogoa kargatzen…";
            case "Cargando Inicio…": return "Hasiera kargatzen…";
            case "Cargando perfiles…": return "Profilak kargatzen…";
            case "Sincronizando perfiles…": return "Profilak sinkronizatzen…";
            case "Cargando ficha…": return "Fitxa kargatzen…";
            case "Conectando con tu biblioteca…": return "Zure liburutegira konektatzen…";
            case "Buscar coincidencias en TMDb…": return "TMDb-n bat-etortzeak bilatzen…";
            case "Coincidencias TMDb · selecciona para validar": return "TMDb-ko bat-etortzeak · hautatu egiaztatzeko";
            case "Imágenes online · selecciona una miniatura": return "Sareko irudiak · hautatu miniatura bat";
            case "No hay imágenes disponibles para esta búsqueda.": return "Ez dago irudirik bilaketa honetarako.";
            case "Horizontal": return "Horizontala";
            case "Póster": return "Posterra";
            case "Miniatura seleccionada.": return "Miniatura hautatuta.";
            case "El título no puede estar vacío.": return "Izenburua ezin da hutsik egon.";
            case "Revisa el año introducido.": return "Egiaztatu sartutako urtea.";
            case "Guardando metadata…": return "Metadatuak gordetzen…";
            case "Detalles": return "Xehetasunak";
            case "Details": return "Xehetasunak";
            case "Nombre:": return "Izena:";
            case "Extensión:": return "Luzapena:";
            case "Tamaño:": return "Tamaina:";
            case "Ruta:": return "Bidea:";
            case "Biblioteca:": return "Liburutegia:";
            case "Modificado:": return "Aldatuta:";
            case "Sin género disponible": return "Generorik ez dago";
            case "Encuentra películas, series y episodios": return "Bilatu filmak, telesailak eta atalak";
            case "Resultados": return "Emaitzak";
            case "Buscando…": return "Bilatzen…";
            case "No se pudo conectar": return "Ezin izan da konektatu";
            case "Comprueba que el servidor esté encendido.": return "Egiaztatu zerbitzaria piztuta dagoela.";
            case "Reintentar": return "Berriro saiatu";
            case "Configurar servidor": return "Zerbitzaria konfiguratu";
            case "Ajustes": return "Ezarpenak";
            case "No se encontraron pósteres.": return "Ez da posterik aurkitu.";
            case "Reproductor": return "Erreproduzitzailea";
            case "Reproducción de series": return "Telesailen erreprodukzioa";
            case "Reproducir automáticamente el siguiente episodio":
                return "Hurrengo atala automatikoki erreproduzitu";
            case "Activa esta opción para que al terminar un capítulo se inicie el siguiente de la misma temporada.":
                return "Aktibatu aukera hau atal bat amaitzean denboraldi bereko hurrengoa hasteko.";
            case "Zinema prioriza el audio en euskera y después en español; inicia sin subtítulos. VLC usa sus propias preferencias.":
                return "Zinemak euskarazko audioari ematen dio lehentasuna, eta ondoren gaztelaniazkoari; azpititulurik gabe hasten da. VLCk bere hobespenak erabiltzen ditu.";
            case "Reproductor de Zinema": return "Zinemaren erreproduzitzailea";
            case "Cuentas pendientes de aprobación": return "Onarpenaren zain dauden kontuak";
            case "Estas cuentas todavía no pueden acceder a la biblioteca.":
                return "Kontu hauek oraindik ezin dira liburutegira sartu.";
            case "Aprobar": return "Onartu";
            case "Rechazar": return "Baztertu";
            case "Aprobar cuenta": return "Kontua onartu";
            case "Rechazar cuenta": return "Kontua baztertu";
            case "¿Permitir que ": return "Baimendu ";
            case " acceda a Zinema y cree sus perfiles?": return "Zinemara sartzea eta bere profilak sortzea?";
            case "¿Rechazar y eliminar la cuenta de ": return "Baztertu eta ezabatu kontu hau: ";
            case "Cuenta aprobada: ": return "Kontua onartuta: ";
            case "No se pudo aprobar la cuenta: ": return "Ezin izan da kontua onartu: ";
            case "Cuenta rechazada y eliminada: ": return "Kontua baztertu eta ezabatu da: ";
            case "No se pudo rechazar la cuenta: ": return "Ezin izan da kontua baztertu: ";
            case "Todavía no hay cuentas registradas.": return "Oraindik ez dago erregistratutako konturik.";
            case "Permite, deniega o elimina el acceso a Zinema.":
                return "Zinemarako sarbidea baimendu, ukatu edo ezabatzen du.";
            case "Permitido": return "Baimenduta";
            case "Denegado": return "Ukatuta";
            case "Permitir acceso": return "Sarbidea baimendu";
            case "Denegar acceso": return "Sarbidea ukatu";
            case " acceda al catálogo?": return " katalogora sartzea?";
            case "¿Denegar temporalmente a ": return "Aldi baterako sarbidea ukatu ";
            case "? Podrás permitirlo después.": return "? Gero baimendu ahal izango duzu.";
            case "Borrar cuenta": return "Kontua ezabatu";
            case "¿Borrar definitivamente la cuenta ": return "Betiko ezabatu kontu hau: ";
            case " y sus perfiles?": return " eta haren profilak?";
            case "Confirmar": return "Berretsi";
            case "Cuenta actualizada: ": return "Kontua eguneratuta: ";
            case "Sesión actual": return "Uneko saioa";
            case "Acceso denegado": return "Sarbidea ukatuta";
            case "Pendiente de aprobación": return "Onarpenaren zain";
            case "Admin": return "Administratzailea";
            case "No se pudieron cargar las cuentas.": return "Ezin izan dira kontuak kargatu.";
            case "No hay capítulos disponibles.": return "Ez dago atal erabilgarririk.";
            case "Buscando el siguiente capítulo…": return "Hurrengo atala bilatzen…";
            case "No hay capítulos pendientes.": return "Ez dago atal gehiagorik.";
            case "Se usará VLC. Si no está instalado, se abrirá el reproductor de Zinema.":
                return "VLC erabiliko da. Instalatu gabe badago, Zinemaren erreproduzitzailea irekiko da.";
            case "Se usará el reproductor de Zinema.": return "Zinemaren erreproduzitzailea erabiliko da.";
            case "Hay una actualización de Zinema": return "Zinemaren eguneraketa bat dago";
            case "Nueva versión disponible": return "Bertsio berria eskuragarri";
            case "Descarga la nueva versión para seguir usando el cliente actualizado.":
                return "Deskargatu bertsio berria bezero eguneratua erabiltzen jarraitzeko.";
            case "Actualizar": return "Eguneratu";
            case "Más tarde": return "Geroago";
            case "Descargando actualización…": return "Eguneraketa deskargatzen…";
            case "Permitir actualizaciones": return "Eguneraketak baimendu";
            case "Android necesita permiso para instalar actualizaciones descargadas desde Zinema.":
                return "Androiden baimena behar da Zinematik deskargatutako eguneraketak instalatzeko.";
            case "Abrir ajustes": return "Ezarpenak ireki";
            case "No se pudo abrir el instalador de Android: ": return "Ezin izan da Androiden instalatzailea ireki: ";
            case "No se encontró el detalle de este elemento.": return "Ez da elementu honen xehetasunik aurkitu.";
            case "No se pudo identificar el vídeo para reproducirlo.": return "Ezin izan da erreproduzitzeko bideoa identifikatu.";
            case "Preparando reproducción…": return "Erreprodukzioa prestatzen…";
            case "Continuar viendo": return "Ikusten jarraitu";
            case "¿Quieres continuar desde": return "Hemendik jarraitu nahi duzu";
            case "Continuar": return "Jarraitu";
            case "Empezar desde el principio": return "Hasieratik hasi";
            case "No se pudo buscar el siguiente capítulo: ": return "Ezin izan da hurrengo atala bilatu: ";
            case "No se pudo actualizar la cuenta.": return "Ezin izan da kontua eguneratu.";
            case "La descarga no coincide con la versión publicada.":
                return "Deskarga ez dator bat argitaratutako bertsioarekin.";
            case "No se pudo descargar la actualización: ": return "Ezin izan da eguneraketa deskargatu: ";
            case "No se pudo preparar el vídeo: ": return "Ezin izan da bideoa prestatu: ";
            case "Iniciar sesión o crear cuenta": return "Hasi saioa edo sortu kontua";
            case "Iniciar sesión": return "Hasi saioa";
            case "Películas y series, para toda la familia": return "Filmak eta telesailak, familia osoarentzat";
            case "Entra para acceder a tus perfiles y a todo el catálogo.":
                return "Sartu zure profilak eta katalogo osoa ikusteko.";
            case "Las cuentas nuevas necesitan la aprobación de un administrador.":
                return "Kontu berriek administratzaile baten onespena behar dute.";
            case "Introduce tu usuario y contraseña.": return "Sartu erabiltzailea eta pasahitza.";
            case "El usuario debe tener al menos 3 caracteres y la contraseña 8.":
                return "Erabiltzaileak gutxienez 3 karaktere eta pasahitzak 8 izan behar dituzte.";
            case "Ajustes de Zinema": return "Zinemaren ezarpenak";
            case "Interfaz": return "Interfazea";
            case "La interfaz ligera reduce efectos visuales para mejorar la fluidez.":
                return "Interfaze arinak ikus-efektuak murrizten ditu arintasuna hobetzeko.";
            case "Usar interfaz ligera": return "Interfaze arina erabili";
            case "Intro": return "Hasierako animazioa";
            case "Sonido del intro": return "Introko soinua";
            case "Activa o desactiva el sonido de la animación inicial.":
                return "Hasierako animazioaren soinua aktibatu edo desaktibatu.";
            case "Configuración del servidor": return "Zerbitzariaren ezarpenak";
            case "Nombre del servidor": return "Zerbitzariaren izena";
            case "Dirección del servidor": return "Zerbitzariaren helbidea";
            case "Cuenta Zinema": return "Zinema kontua";
            case "Usuario": return "Erabiltzailea";
            case "Email": return "Posta elektronikoa";
            case "Contraseña": return "Pasahitza";
            case "Inicia sesión para vincular esta instalación a tu cuenta. Cada dispositivo recibe su propio token.":
                return "Hasi saioa instalazio hau zure kontuarekin lotzeko. Gailu bakoitzak bere tokena jasoko du.";
            case "Crear cuenta": return "Kontua sortu";
            case "Solicitud enviada. Espera a que un administrador apruebe tu cuenta; después inicia sesión para recuperar tus perfiles y el catálogo.":
                return "Eskaera bidalita. Itxaron administratzaileak kontua onartu arte; ondoren hasi saioa profilak eta katalogoa berreskuratzeko.";
            case "Iniciando sesión…": return "Saioa hasten…";
            case "Creando cuenta…": return "Kontua sortzen…";
            case "Introduce usuario y contraseña para iniciar sesión.":
                return "Sartu erabiltzailea eta pasahitza saioa hasteko.";
            case "Indica un usuario (3 caracteres o más) y una contraseña de al menos 8 caracteres.":
                return "Sartu erabiltzaile bat (gutxienez 3 karaktere) eta gutxienez 8 karaktereko pasahitza.";
            case "Revisa la dirección y el nombre del servidor.":
                return "Egiaztatu zerbitzariaren helbidea eta izena.";
            case "Idioma de la aplicación": return "Aplikazioaren hizkuntza";
            case "Reiniciar servidor": return "Zerbitzaria berrabiarazi";
            case "Pull y recrear": return "Eguneratu eta berriro sortu";
            case "Actualización en curso…": return "Eguneraketa martxan…";
            case "Actualización en cola…": return "Eguneraketa ilaran…";
            case "Actualización completada.": return "Eguneraketa osatu da.";
            case "Actualización fallida: ": return "Eguneraketak huts egin du: ";
            case "Preparado para actualizar el servidor.":
                return "Zerbitzaria eguneratzeko prest.";
            case "No se pudo consultar el estado de la actualización.":
                return "Ezin izan da eguneraketaren egoera kontsultatu.";
            case "El servidor se está reiniciando; esperando respuesta…":
                return "Zerbitzaria berrabiarazten ari da; erantzunaren zain…";
            case "No se pudo iniciar la actualización: ":
                return "Ezin izan da eguneraketa hasi: ";
            case "Motivo no disponible.": return "Ez dago arrazoirik eskuragarri.";
            case "El auxiliar de actualización no recogió la orden; revisa docker compose logs zinema-updater.":
                return "Eguneraketa-laguntzaileak ez du agindua jaso; begiratu docker compose logs zinema-updater.";
            case "El auxiliar dejó de responder durante la actualización; revisa docker compose logs zinema-updater.":
                return "Laguntzaileak erantzuteari utzi dio eguneraketan; begiratu docker compose logs zinema-updater.";
            case "Descargando cambios (git pull)": return "Aldaketak deskargatzen (git pull)";
            case "Reconstruyendo y recreando el servidor":
                return "Zerbitzaria berreraikitzen eta berriro sortzen";
            case "Actualización en cola": return "Eguneraketa ilaran";
            case "Actualización completada": return "Eguneraketa osatu da";
            case "Actualización fallida": return "Eguneraketak huts egin du";
            case "Descarga desde Telegram": return "Telegram bidez deskargatu";
            case "Ejecuta la descarga de Telegram y muestra el progreso.":
                return "Telegram deskarga hasi eta aurrerapena erakusten du.";
            case "Iniciar descarga": return "Deskarga hasi";
            case "Listo para descargar.": return "Deskargatzeko prest.";
            case "Iniciando descarga…": return "Deskarga hasten…";
            case "Descarga en curso…": return "Deskarga martxan…";
            case "Descarga en curso": return "Deskarga martxan";
            case "Descargando archivo: ": return "Fitxategia deskargatzen: ";
            case "Descarga detectada en Incoming…": return "Deskarga bat detektatu da Incoming-en…";
            case "Descarga finalizada.": return "Deskarga amaitu da.";
            case "Descarga finalizada; buscando vídeos en Incoming…":
                return "Deskarga amaitu da; Incoming-eko bideoak bilatzen…";
            case "Descarga finalizada; vídeos detectados en Incoming: ":
                return "Deskarga amaitu da; Incoming-en aurkitutako bideoak: ";
            case "Descarga fallida: ": return "Deskargak huts egin du: ";
            case "No se pudo iniciar la descarga: ": return "Ezin izan da deskarga hasi: ";
            case "Descarga/script no disponible.": return "Deskarga-script-a ez dago erabilgarri.";
            case "Sincronización del catálogo": return "Katalogoa sinkronizatzea";
            case "Escanea las carpetas del NAS y vuelve a obtener metadata.":
                return "NASeko karpetak eskaneatu eta metadatuak berriro lortzen ditu.";
            case "Sincronizar ahora": return "Sinkronizatu orain";
            case "Sincronización nunca ejecutada": return "Sinkronizazioa ez da inoiz egin";
            case "Iniciando sincronización…": return "Sinkronizazioa hasten…";
            case "No se pudo iniciar la sincronización": return "Ezin izan da sinkronizazioa hasi";
            case "No se pudo consultar el estado": return "Ezin izan da egoera kontsultatu";
            case "Sincronización en cola…": return "Sinkronizazioa ilaran…";
            case "Escaneando carpetas…": return "Karpetak eskaneatzen…";
            case "Obteniendo metadata…": return "Metadatuak eskuratzen…";
            case "Sincronización en curso…": return "Sinkronizazioa egiten…";
            case "Sincronización completada": return "Sinkronizazioa osatu da";
            case "archivos revisados": return "fitxategi aztertu dira";
            case "Sincronización fallida": return "Sinkronizazioak huts egin du";
            case "El servidor no devolvió el ID de sincronización.":
                return "Zerbitzariak ez du sinkronizazio IDrik itzuli.";
            case "Probar conexión": return "Konexioa probatu";
            case "Guardar y conectar": return "Gorde eta konektatu";
            case "Dirección pública o local de tu servidor Zinema.": return "Zure Zinema zerbitzariaren helbide publikoa edo lokala.";
            case "Español": return "Gaztelania";
            case "Euskara": return "Euskara";
            case "Conectando…": return "Konektatzen…";
            case "Conexión correcta": return "Konexioa ondo dago";
            case "No se pudo conectar con esa dirección.": return "Ezin izan da helbide horretara konektatu.";
            case "Escribe una URL válida.": return "Idatzi baliozko URL bat.";
            case "El nombre del servidor no puede estar vacío.": return "Zerbitzariaren izena ezin da hutsik egon.";
            case "Marcado como visto": return "Ikusitzat markatuta";
            case "Marcado como no visto": return "Ikusi gabe markatuta";
            case "No hay un vídeo disponible.": return "Ez dago bideorik.";
            case "No se encontraron coincidencias. Puedes completar los campos manualmente.":
                return "Ez da bat-etortzerik aurkitu. Eremuak eskuz bete ditzakezu.";
            case "Buscando coincidencias en TMDb…": return "TMDb-n bat-etortzeak bilatzen…";
            case "Ya se buscó hace poco. Espera un minuto antes de volver a intentarlo.":
                return "Duela gutxi bilatu da. Itxaron minutu bat berriro saiatu aurretik.";
            case "No se pudieron buscar coincidencias: ": return "Ezin izan dira bat-etortzeak bilatu: ";
            case "No se pudo cargar la lista de géneros: ": return "Ezin izan da generoen zerrenda kargatu: ";
            case "No encontramos resultados para": return "Ez dugu emaitzarik aurkitu honentzat";
            case "No se encontraron coincidencias.": return "Ez da bat-etortzerik aurkitu.";
            case "No pudimos cargar la lista de géneros.": return "Ezin izan da generoen zerrenda kargatu.";
            case "Cargando coincidencia…": return "Bat-etortzea kargatzen…";
            case "Buscando imágenes…": return "Irudiak bilatzen…";
            case "No se pudo cargar la coincidencia": return "Ezin izan da bat-etortzea kargatu";
            case "No se pudo cargar la coincidencia: ": return "Ezin izan da bat-etortzea kargatu: ";
            case "No se pudieron buscar imágenes": return "Ezin izan dira irudiak bilatu";
            case "No se pudieron buscar imágenes: ": return "Ezin izan dira irudiak bilatu: ";
            case "El servidor del NAS aún no tiene la ruta de búsqueda de imágenes. Actualiza el contenedor con: docker compose up --build -d":
                return "NASeko zerbitzariak oraindik ez du irudiak bilatzeko biderik. Eguneratu edukiontzia komando honekin: docker compose up --build -d";
            case "El elemento ya no existe en el catálogo. Resincroniza el catálogo e inténtalo de nuevo.":
                return "Elementua ez dago katalogoan. Sinkronizatu katalogoa berriro eta saiatu.";
            case "No se pudo guardar": return "Ezin izan da gorde";
            case "No se pudo guardar: ": return "Ezin izan da gorde: ";
            case "Error desconocido": return "Errore ezezaguna";
            case "Metadata guardada y cliente actualizado.": return "Metadatuak gorde dira eta bezeroa eguneratu da.";
            case "Añadido a Mi lista": return "Nire zerrendara gehituta";
            case "Eliminado de Mi lista": return "Nire zerrendatik kenduta";
            case "Servidor actual": return "Uneko zerbitzaria";
            default: return text;
        }
    }

    void addCastSection(JSONArray cast) {
        if (cast == null || cast.length() == 0) return;
        addSectionHeader("Reparto", "Reparto principal");
        HorizontalScrollView horizontal = new HorizontalScrollView(this);
        horizontal.setHorizontalScrollBarEnabled(false);
        horizontal.setTag("zinema-lazy-cast");
        LinearLayout cards = new LinearLayout(this);
        cards.setPadding(d(16), 0, d(16), d(16));
        for (int i = 0; i < cast.length(); i++) {
            JSONObject member = cast.optJSONObject(i);
            if (member == null) continue;
            FrameLayout card = new FrameLayout(this);
            card.setBackground(round(PANEL, d(10)));
            card.setClipToOutline(true);
            ImageView portrait = new ImageView(this);
            portrait.setScaleType(ImageView.ScaleType.CENTER_CROP);
            portrait.setImageResource(R.drawable.ic_actor_placeholder);
            card.addView(portrait, new FrameLayout.LayoutParams(-1, -1));
            String profilePath = member.optString("profile_path", "");
            if (!profilePath.isEmpty() && !profilePath.equals("null")) {
                portrait.setTag("https://image.tmdb.org/t/p/w342" + profilePath);
            }
            View shade = new View(this);
            shade.setBackground(bottomShade(new int[]{0xEE090A0D, 0x66090A0D, 0x11090A0D}));
            card.addView(shade, new FrameLayout.LayoutParams(-1, -1));
            LinearLayout text = new LinearLayout(this);
            text.setOrientation(LinearLayout.VERTICAL);
            text.setGravity(Gravity.BOTTOM);
            text.setPadding(d(12), d(10), d(12), d(10));
            TextView name = labelRaw(member.optString("name"), 14, Color.WHITE, true);
            name.setMaxLines(2);
            text.addView(name);
            String character = member.optString("character", "").trim();
            if (!character.isEmpty()) {
                TextView role = labelRaw(character, 12, MUTED, false);
                role.setMaxLines(2);
                LinearLayout.LayoutParams roleParams = new LinearLayout.LayoutParams(-1, -2);
                roleParams.topMargin = d(5);
                text.addView(role, roleParams);
            }
            card.addView(text, new FrameLayout.LayoutParams(-1, -1));
            LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(d(152), d(228));
            cardParams.setMargins(0, 0, d(8), 0);
            cards.addView(card, cardParams);
        }
        horizontal.addView(cards);
        content.addView(horizontal, new LinearLayout.LayoutParams(-1, -2));
        installLazyRowScroll(horizontal);
    }

    String recommendationKey(String nodeId, String scope) {
        return nodeId + ":" + scope;
    }

    void addRecommendationSection(JSONObject node, String scope) {
        String nodeId = node.optString("id", "");
        if (nodeId.isEmpty()) return;
        RecommendationRowState state = new RecommendationRowState();
        state.nodeId = nodeId;
        state.scope = scope;
        state.kind = node.optString("kind", "");
        state.section = new LinearLayout(this);
        state.section.setOrientation(LinearLayout.VERTICAL);

        String heading = "library".equals(scope)
                ? "Más como esto en tu catálogo" : "Más sugerencias de TMDb";
        TextView title = label(t(heading), 19, Color.WHITE, true);
        title.setPadding(d(20), d(14), d(20), d(4));
        state.section.addView(title);

        LinearLayout statusLine = new LinearLayout(this);
        statusLine.setGravity(Gravity.CENTER_VERTICAL);
        statusLine.setPadding(d(20), 0, d(20), d(6));
        state.progress = new ProgressBar(this, null, android.R.attr.progressBarStyleSmall);
        statusLine.addView(state.progress, new LinearLayout.LayoutParams(d(18), d(18)));
        state.status = label(t("Cargando sugerencias…"), 11, MUTED, false);
        LinearLayout.LayoutParams statusTextParams = new LinearLayout.LayoutParams(-1, -2);
        statusTextParams.leftMargin = d(8);
        statusLine.addView(state.status, statusTextParams);
        state.section.addView(statusLine);
        state.status.setOnClickListener(v -> requestRecommendationsIfVisible(state.horizontal, true));

        state.horizontal = new HorizontalScrollView(this);
        state.horizontal.setHorizontalScrollBarEnabled(false);
        state.horizontal.setClipToPadding(false);
        state.horizontal.setClipChildren(false);
        state.horizontal.setTag("zinema-recommendations-" + scope);
        state.cards = new LinearLayout(this);
        state.cards.setOrientation(LinearLayout.HORIZONTAL);
        state.cards.setPadding(d(16), 0, d(16), d(12));
        state.horizontal.addView(state.cards, new HorizontalScrollView.LayoutParams(-2, -2));
        state.section.addView(state.horizontal, new LinearLayout.LayoutParams(-1, -2));
        state.horizontal.setOnScrollChangeListener((View view, int x, int y, int oldX, int oldY) -> {
            loadLazyRow(state.horizontal);
            View cards = state.horizontal.getChildCount() == 0 ? null : state.horizontal.getChildAt(0);
            if (cards != null && x + state.horizontal.getWidth() + d(220) >= cards.getWidth())
                requestRecommendationsIfVisible(state.horizontal, true);
        });
        content.addView(state.section, new LinearLayout.LayoutParams(-1, -2));
        recommendationRows.put(recommendationKey(nodeId, scope), state);
        state.horizontal.post(() -> requestRecommendationsIfVisible(state.horizontal, false));
    }

    void requestRecommendationsIfVisible(HorizontalScrollView horizontal, boolean loadNext) {
        if (horizontal == null || !showingDetail || horizontal.getParent() == null) return;
        Rect visible = new Rect();
        if (!horizontal.getGlobalVisibleRect(visible)) return;
        Object tag = horizontal.getTag();
        if (!(tag instanceof String) || !((String) tag).startsWith("zinema-recommendations-")) return;
        String scope = ((String) tag).substring("zinema-recommendations-".length());
        RecommendationRowState state = recommendationRows.get(recommendationKey(detailNodeId, scope));
        if (state == null || state.loading || !state.hasMore) return;
        if (state.nextPage > 1 && !loadNext) return;

        state.loading = true;
        state.progress.setVisibility(View.VISIBLE);
        if (state.cards.getChildCount() == 0) {
            state.status.setText(t("Cargando sugerencias…"));
            state.status.setVisibility(View.VISIBLE);
        }
        final int firstPage = state.nextPage;
        io.execute(() -> {
            List<JSONObject> fetched = new ArrayList<>();
            int nextPage = firstPage;
            int pagesRead = 0;
            String error = "";
            try {
                while (nextPage > 0 && pagesRead < 5 && fetched.size() < 8) {
                    JSONObject payload = getJson("/api/v1/catalog/" + enc(state.nodeId)
                            + "/recommendations?scope=" + enc(state.scope) + "&page=" + nextPage);
                    JSONArray items = payload.optJSONArray("items");
                    if (items != null) {
                        for (int i = 0; i < items.length(); i++) {
                            JSONObject item = items.optJSONObject(i);
                            if (item != null) fetched.add(new JSONObject(item.toString()));
                        }
                    }
                    nextPage = payload.isNull("next_page") ? 0 : payload.optInt("next_page", 0);
                    pagesRead++;
                }
            } catch (Exception e) {
                error = e.getMessage() == null ? "" : e.getMessage();
            }
            final int followingPage = nextPage;
            final int readCount = pagesRead;
            final String loadError = error;
            runOnUiThread(() -> {
                state.loading = false;
                state.progress.setVisibility(View.GONE);
                if (!showingDetail || !state.nodeId.equals(detailNodeId)
                        || state.horizontal.getParent() == null) return;
                state.nextPage = followingPage;
                state.hasMore = followingPage > 0;
                int added = 0;
                for (JSONObject item : fetched) {
                    String itemId = item.optString("id", "");
                    if (itemId.isEmpty() || state.seen.contains(itemId)
                            || !state.kind.equals(item.optString("kind", ""))
                            || !isKidAllowedNode(item)) continue;
                    state.seen.add(itemId);
                    addRecommendationCard(state, item);
                    added++;
                }
                if (!loadError.isEmpty()) {
                    state.status.setText(t("No se pudieron cargar las sugerencias: ") + loadError);
                    state.status.setVisibility(View.VISIBLE);
                    state.status.setOnClickListener(v -> requestRecommendationsIfVisible(state.horizontal, true));
                } else if (state.cards.getChildCount() == 0 && !state.hasMore) {
                    content.removeView(state.section);
                    recommendationRows.remove(recommendationKey(state.nodeId, state.scope));
                } else if (added > 0) {
                    state.status.setVisibility(View.GONE);
                    state.status.setOnClickListener(null);
                    state.horizontal.post(() -> {
                        loadLazyRow(state.horizontal);
                        View cards = state.horizontal.getChildAt(0);
                        if (state.hasMore && cards != null && cards.getWidth() <= state.horizontal.getWidth())
                            requestRecommendationsIfVisible(state.horizontal, true);
                    });
                } else if (state.cards.getChildCount() > 0) {
                    state.status.setVisibility(View.GONE);
                    state.status.setOnClickListener(null);
                } else if (state.hasMore && readCount >= 5) {
                    state.status.setText(t("No se encontraron sugerencias visibles. Pulsa para seguir buscando."));
                    state.status.setVisibility(View.VISIBLE);
                    state.status.setOnClickListener(v -> requestRecommendationsIfVisible(state.horizontal, true));
                }
            });
        });
    }

    void addRecommendationCard(RecommendationRowState state, JSONObject item) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(0, 0, 0, d(4));
        boolean inCatalog = "library".equals(state.scope);
        String focusTag = "recommendation:" + state.scope + ":" + item.optString("id", "");
        card.setTag(focusTag);
        if (inCatalog) {
            card.setFocusable(isTelevision());
            card.setClickable(true);
            card.setOnClickListener(v -> openNode(item));
        }
        ImageView poster = new ImageView(this);
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.setBackground(round(PANEL, d(8)));
        poster.setClipToOutline(true);
        showPoster(item.optString("poster_url", ""), poster, true);
        if (!inCatalog) {
            poster.setFocusable(isTelevision());
            poster.setClickable(true);
            poster.setContentDescription(cleanDisplayText(item.optString("title", ""))
                    + ", " + t("Abrir detalle"));
            poster.setOnClickListener(v -> openExternalRecommendation(item));
            applyTvFocusStyle(poster, true);
            poster.setFocusable(isTelevision());
        }
        card.addView(poster, new LinearLayout.LayoutParams(d(104), d(146)));
        if (!inCatalog) {
            boolean alreadyRequested = item.optBoolean("requested", false);
            Button request = new Button(this);
            request.setText(t(alreadyRequested ? "Solicitado" : "Pedir"));
            request.setTextSize(11);
            request.setTextColor(Color.WHITE);
            request.setAllCaps(false);
            request.setTypeface(activeProfileTypeface(true));
            request.setPadding(d(4), 0, d(4), 0);
            request.setMinWidth(0);
            request.setMinHeight(0);
            request.setBackground(round(alreadyRequested ? 0xCC286B4C : RED, d(7)));
            request.setContentDescription(t(alreadyRequested ? "Ya solicitado" : "Pedir contenido"));
            request.setEnabled(!alreadyRequested);
            applyTvFocusStyle(request, false);
            LinearLayout.LayoutParams requestParams = new LinearLayout.LayoutParams(-1, d(36));
            requestParams.topMargin = d(5);
            card.addView(request, requestParams);
            if (!alreadyRequested)
                request.setOnClickListener(v -> confirmRecommendationRequest(item, request));
        }
        TextView title = labelRaw(cleanDisplayText(item.optString("title", "")), 12, Color.WHITE, true);
        title.setMaxLines(2);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-1, -2);
        titleParams.topMargin = d(5);
        card.addView(title, titleParams);
        int year = item.optInt("year", 0);
        if (year > 0) {
            TextView yearView = labelRaw(Integer.toString(year), 10, MUTED, false);
            card.addView(yearView);
        }
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(d(104), -2);
        cardParams.setMargins(0, 0, d(9), 0);
        state.cards.addView(card, cardParams);
        if (focusTag.equals(pendingFocusRestoreTag)) restorePendingFocus();
    }

    void openExternalRecommendation(JSONObject item) {
        if (item == null || !isKidAllowedNode(item)) return;
        String kind = item.optString("kind", "");
        String contentType = "movie".equals(kind) ? "movie" : "tv";
        long tmdbId = item.optLong("tmdb_id", 0);
        if (tmdbId <= 0) return;
        externalRecommendationReturnNode = showingDetail ? currentDetailNode : null;
        externalRecommendationReturnScrollY = contentScroller == null ? 0 : contentScroller.getScrollY();
        externalRecommendationReturnFocusTag = focusedTagWithPrefix("recommendation:");
        detailReturnScrollY = externalRecommendationReturnScrollY;
        loadingExternalRecommendationId = contentType + ":" + tmdbId;
        showingDetail = true;
        if (backButton != null) backButton.setVisibility(View.VISIBLE);
        showLoading("Cargando ficha…");
        io.execute(() -> {
            try {
                JSONObject details = getJson("/api/v1/content-requests/tmdb/" + contentType + "/" + tmdbId);
                runOnUiThread(() -> {
                    if (!(contentType + ":" + tmdbId).equals(loadingExternalRecommendationId)) return;
                    loadingExternalRecommendationId = "";
                    renderDetail(details);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (!(contentType + ":" + tmdbId).equals(loadingExternalRecommendationId)) return;
                    loadingExternalRecommendationId = "";
                    renderError(e.getMessage());
                });
            }
        });
    }

    void confirmRecommendationRequest(JSONObject item, Button requestButton) {
        String contentType = "movie".equals(item.optString("kind")) ? "movie" : "tv";
        String title = cleanDisplayText(item.optString("title", ""));
        int year = item.optInt("year", 0);
        String requestedTitle = title + (year > 0 ? " (" + year + ")" : "");
        String mediaType = "movie".equals(contentType) ? t("Película") : t("Serie completa");
        new AlertDialog.Builder(this)
                .setTitle(t("Solicitar descarga"))
                .setMessage(t("Vas a crear una solicitud de descarga para:") + "\n"
                        + mediaType + "\n" + requestedTitle)
                .setNegativeButton(t("Cancelar"), null)
                .setPositiveButton(t("Enviar solicitud"), (dialog, which) -> {
                    JSONObject payload = new JSONObject();
                    try {
                        payload.put("request_type", "new_content");
                        payload.put("content_type", contentType);
                        payload.put("tmdb_id", item.optLong("tmdb_id"));
                    } catch (JSONException ignored) { return; }
                    requestButton.setEnabled(false);
                    requestButton.setText("…");
                    io.execute(() -> {
                        try {
                            postJson("/api/v1/content-requests", payload);
                            runOnUiThread(() -> {
                                requestButton.setText("✓");
                                requestButton.setContentDescription(t("Ya solicitado"));
                                Toast.makeText(this, t("Solicitud enviada a administración."),
                                        Toast.LENGTH_LONG).show();
                            });
                        } catch (Exception e) {
                            runOnUiThread(() -> {
                                requestButton.setEnabled(true);
                                requestButton.setText("+");
                                Toast.makeText(this, t("No se pudo enviar la solicitud: ")
                                        + e.getMessage(), Toast.LENGTH_LONG).show();
                            });
                        }
                    });
                }).show();
    }

    void showMovieFileDetails(JSONObject node) {
        JSONArray files = node.optJSONArray("files");
        if (files == null || files.length() == 0) return;
        if (files.length() == 1) {
            showVideoFileDetails(files.optJSONObject(0), node.optString("library", ""));
            return;
        }
        String[] names = new String[files.length()];
        for (int i = 0; i < files.length(); i++) {
            JSONObject file = files.optJSONObject(i);
            names[i] = file == null ? "Vídeo " + (i + 1)
                    : file.optString("filename", file.optString("title", "Vídeo " + (i + 1)));
        }
        new AlertDialog.Builder(this).setTitle(t("Selecciona un archivo"))
                .setItems(names, (dialog, which) ->
                        showVideoFileDetails(files.optJSONObject(which), node.optString("library", "")))
                .show();
    }

    void showVideoFileDetails(JSONObject file, String library) {
        if (file == null) return;
        String filename = cleanDisplayText(file.optString("filename", file.optString("title", "Vídeo")));
        String title = cleanDisplayText(file.optString("title", ""));
        String extension = cleanDisplayText(file.optString("extension", ""));
        long bytes = file.optLong("size_bytes", 0);
        String modified = cleanDisplayText(file.optString("modified_at", ""));
        StringBuilder message = new StringBuilder();
        if (!filename.isEmpty()) message.append(t("Nombre:")).append(" ").append(filename);
        if (!title.isEmpty()) appendDetailLine(message, t("Título"), title);
        if (!extension.isEmpty()) appendDetailLine(message, t("Extensión:"), extension);
        if (bytes > 0) appendDetailLine(message, t("Tamaño:"), formatDetailedSize(bytes));
        String relativePath = cleanDisplayText(file.optString("relative_path", ""));
        if (!relativePath.isEmpty()) appendDetailLine(message, t("Ruta:"), relativePath);
        String libraryName = cleanDisplayText(library);
        if (!libraryName.isEmpty()) appendDetailLine(message, t("Biblioteca:"), libraryName);
        if (!modified.isEmpty()) appendDetailLine(message, t("Modificado:"), modified);
        new AlertDialog.Builder(this).setTitle(t("Detalles del archivo"))
                .setMessage(message.toString()).setPositiveButton(t("Cerrar"), null).show();
    }

    void appendDetailLine(StringBuilder message, String label, String value) {
        if (message.length() > 0) message.append("\n");
        message.append(label).append(" ").append(cleanDisplayText(value));
    }

    String formatDetailedSize(long bytes) {
        if (bytes <= 0) return "—";
        if (bytes >= 1024L * 1024 * 1024)
            return String.format(java.util.Locale.US, "%.2f GB", bytes / (1024.0 * 1024 * 1024));
        if (bytes >= 1024L * 1024)
            return String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024));
        return String.format(java.util.Locale.US, "%.0f KB", bytes / 1024.0);
    }

    void addEpisodeList(JSONArray files, String fallbackPoster, JSONObject owner) {
        addEpisodeList(files, fallbackPoster, owner, content);
    }

    void addEpisodeList(JSONArray files, String fallbackPoster, JSONObject owner,
                       LinearLayout parent) {
        TextView heading = label("Episodios", 22, Color.WHITE, true);
        heading.setPadding(d(20), d(16), d(20), d(4));
        parent.addView(heading);
        TextView subtitle = labelRaw(files.length() + " "
                + t(files.length() == 1 ? "vídeo" : "vídeos"), 14, MUTED, false);
        subtitle.setPadding(d(20), 0, d(20), d(12));
        parent.addView(subtitle);
        for (int i = 0; i < files.length(); i++) {
            JSONObject file = files.optJSONObject(i);
            if (file == null) continue;
            LinearLayout item = new LinearLayout(this);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(d(12), d(9), d(12), d(9));
            GradientDrawable episodeRowBackground = new GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{0xFF202838, 0xFF191D29});
            episodeRowBackground.setCornerRadius(d(13));
            item.setBackground(episodeRowBackground);
            item.setFocusable(true);
            item.setClickable(true);
            applyTvFocusStyle(item, false);
            int episodeNumber = episodeNumberForDisplay(file, i + 1);
            int thumbnailWidth = d(150);
            int thumbnailHeight = d(84);
            FrameLayout thumbnailFrame = new FrameLayout(this);
            thumbnailFrame.setBackground(round(0xFF202534, d(8)));
            ImageView thumbnail = new ImageView(this);
            thumbnail.setScaleType(ImageView.ScaleType.CENTER_CROP);
            String episodePoster = file.optString("poster_url", fallbackPoster);
            loadImage(episodePoster, thumbnail, false);
            thumbnailFrame.addView(thumbnail, new FrameLayout.LayoutParams(-1, -1));
            LinearLayout.LayoutParams thumbParams = new LinearLayout.LayoutParams(thumbnailWidth, thumbnailHeight);
            thumbParams.rightMargin = d(22);
            item.addView(thumbnailFrame, thumbParams);
            TextView play = label("▶", 20, Color.WHITE, true);
            play.setGravity(Gravity.CENTER);
            play.setVisibility(View.GONE);
            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            TextView name = labelRaw(episodeNumber + ". " + episodeTitleForDisplay(file, episodeNumber),
                    16, Color.WHITE, true);
            boolean watchedEpisode = isMediaSeen(file);
            boolean incomingPending = file.optBoolean("is_incoming_pending");
            long position = mediaProgressPosition(file);
            boolean inProgress = !watchedEpisode && position > 10000L;
            String watched = watchedEpisode ? "   ·   ✓ " + t("VISTO")
                    : inProgress ? "   ·   " + t("EN CURSO") + " ·   "
                    + formatTime((int) Math.min(Integer.MAX_VALUE, position)) : "";
            String extension = file.optString("extension", "").replace(".", "").toUpperCase();
            String subText = incomingPending ? t("Pendiente de mover")
                    : extension.isEmpty() ? formatSize(file.optLong("size_bytes"))
                    : extension + "   ·   " + formatSize(file.optLong("size_bytes"));
            if (incomingPending && !extension.isEmpty()) subText += "   ·   " + extension;
            TextView sub = label(subText + watched,
                    12, watchedEpisode ? 0xFF79E3B7 : inProgress ? 0xFFFFC078 : MUTED, false);
            sub.setTag("episode-status:" + mediaSeenKey(file));
            sub.setContentDescription(subText);
            texts.addView(name);
            LinearLayout.LayoutParams subP = new LinearLayout.LayoutParams(-1, -2);
            subP.topMargin = d(4);
            texts.addView(sub, subP);
            item.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(-1, -2);
            ip.setMargins(d(16), 0, d(16), d(8));
            parent.addView(item, ip);
            if (incomingPending) {
                item.setFocusable(false);
                item.setClickable(false);
                item.setLongClickable(false);
                TextView pending = label(t("Pendiente de mover"), 10, Color.WHITE, true);
                pending.setPadding(d(7), d(4), d(7), d(4));
                pending.setBackground(round(0xDD9B4D00, d(7)));
                FrameLayout.LayoutParams pendingParams = new FrameLayout.LayoutParams(
                        -2, -2, Gravity.RIGHT | Gravity.TOP);
                pendingParams.setMargins(0, d(5), d(5), 0);
                thumbnailFrame.addView(pending, pendingParams);
            } else {
                item.setTag("playback-control");
                item.setOnClickListener(v -> launchPlayer(file.optString("stream_url"),
                        file.optString("title", "Zinema"), file.optString("poster_url", fallbackPoster),
                        owner.optString("id", ""), file.optString("id", ""), owner.optString("kind", "")));
                item.setOnLongClickListener(v -> {
                    showMediaActions(file, owner);
                    return true;
                });
            }
        }
    }

    int episodeNumberForDisplay(JSONObject file, int fallback) {
        String filename = file.optString("filename", "");
        Matcher marker = EPISODE_MARKER_PATTERN.matcher(filename);
        boolean found = marker.find();
        if (!found) {
            marker = EPISODE_MARKER_PATTERN.matcher(file.optString("title", ""));
            found = marker.find();
        }
        if (found) {
            String number = marker.group(2) != null ? marker.group(2) : marker.group(4);
            try { return Integer.parseInt(number); }
            catch (NumberFormatException ignored) { }
        }
        int number = file.optInt("episode_number", 0);
        return number > 0 ? number : fallback;
    }

    String episodeTitleForDisplay(JSONObject file, int episodeNumber) {
        String title = file.optString("title", "").trim();
        String filename = file.optString("filename", "").trim();
        if (title.isEmpty() || title.equalsIgnoreCase("null")) title = filename;
        Matcher marker = EPISODE_MARKER_PATTERN.matcher(title);
        if (marker.find()) title = marker.replaceAll(" ");
        title = title.replaceAll("[._]+", " ")
                .replaceAll("^[\\s\\-–—:]+|[\\s\\-–—:]+$", "")
                .replaceAll("\\s+", " ").trim();
        return title.isEmpty() ? t("Episodio") + " " + episodeNumber : title;
    }

    void playFirst(JSONObject node) {
        playFirst(node, false);
    }

    void playDetailItem(JSONObject node, boolean fromBeginning) {
        if ("series".equals(node.optString("kind")))
            playNextSeriesEpisode(node, fromBeginning);
        else
            playFirst(node, fromBeginning);
    }

    void playFirst(JSONObject node, boolean fromBeginning) {
        if (!isKidAllowedNode(node)) {
            Toast.makeText(this, t("Este contenido no está disponible en un perfil infantil."), Toast.LENGTH_LONG).show();
            return;
        }
        JSONArray files = node.optJSONArray("files");
        if (files != null && files.length() > 0) {
            JSONObject file = files.optJSONObject(0);
            if (file != null) launchPlayer(file.optString("stream_url"),
                    file.optString("title", displayTitle(node)), file.optString("poster_url", node.optString("poster_url", "")),
                    node.optString("id", ""), file.optString("id", ""), node.optString("kind", ""),
                    fromBeginning);
            return;
        }
        JSONArray children = node.optJSONArray("children");
        if (children != null && children.length() > 0) openNode(children.optJSONObject(0));
        else Toast.makeText(this, t("No hay un vídeo disponible."), Toast.LENGTH_SHORT).show();
    }

    void playNextSeriesEpisode(JSONObject seriesNode) {
        playNextSeriesEpisode(seriesNode, false);
    }

    void playNextSeriesEpisode(JSONObject seriesNode, boolean fromBeginning) {
        if (!isKidAllowedNode(seriesNode)) {
            Toast.makeText(this, t("Este contenido no está disponible en un perfil infantil."), Toast.LENGTH_LONG).show();
            return;
        }
        JSONArray seasonNodes = seriesNode.optJSONArray("children");
        if (seasonNodes == null || seasonNodes.length() == 0) {
            Toast.makeText(this, t("No hay capítulos disponibles."), Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(this, t("Buscando el siguiente capítulo…"), Toast.LENGTH_SHORT).show();
        io.execute(() -> {
            try {
                List<JSONObject> seasons = toList(seasonNodes);
                Collections.sort(seasons, (left, right) ->
                        Integer.compare(left.optInt("season_number"), right.optInt("season_number")));
                List<JSONObject> episodes = new ArrayList<>();
                for (JSONObject seasonStub : seasons) {
                    String seasonId = seasonStub.optString("id", "");
                    if (seasonId.isEmpty()) continue;
                    JSONObject season = getJson("/api/v1/catalog/" + enc(seasonId));
                    JSONArray files = season.optJSONArray("files");
                    if (files == null) continue;
                    for (int i = 0; i < files.length(); i++) {
                        JSONObject file = files.optJSONObject(i);
                        if (file == null) continue;
                        JSONObject episode = new JSONObject(file.toString());
                        episode.put("owner_node_id", seasonId);
                        episode.put("owner_kind", "season");
                        episodes.add(episode);
                    }
                }
                int lastSeenIndex = -1;
                JSONObject inProgressEpisode = null;
                long newestProgress = Long.MIN_VALUE;
                for (int i = 0; i < episodes.size(); i++) {
                    JSONObject episode = episodes.get(i);
                    if (isMediaSeen(episode)) {
                        lastSeenIndex = i;
                        continue;
                    }
                    if (mediaProgressPosition(episode) > 10000L) {
                        long updated = 0L;
                        String stream = episode.optString("stream_url", "");
                        try {
                            updated = new JSONObject(prefs.getString(watchKey(stream), "{}"))
                                    .optLong("updated");
                        } catch (JSONException ignored) { }
                        if (updated >= newestProgress) {
                            newestProgress = updated;
                            inProgressEpisode = episode;
                        }
                    }
                }
                JSONObject selected = inProgressEpisode;
                if (selected == null) {
                    for (int i = lastSeenIndex + 1; i < episodes.size(); i++) {
                        if (!isMediaSeen(episodes.get(i))) {
                            selected = episodes.get(i);
                            break;
                        }
                    }
                }
                JSONObject nextEpisode = selected;
                runOnUiThread(() -> {
                    if (nextEpisode == null) {
                        Toast.makeText(this, t("No hay capítulos pendientes."), Toast.LENGTH_SHORT).show();
                        return;
                    }
                    launchPlayer(nextEpisode.optString("stream_url"),
                            nextEpisode.optString("title", displayTitle(seriesNode)),
                            nextEpisode.optString("poster_url", seriesNode.optString("poster_url", "")),
                            nextEpisode.optString("owner_node_id", ""),
                            nextEpisode.optString("id", ""), "season", fromBeginning);
                });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this,
                        t("No se pudo buscar el siguiente capítulo: ") + e.getMessage(),
                        Toast.LENGTH_LONG).show());
            }
        });
    }

    String formatSize(long bytes) {
        if (bytes < 1024L * 1024L) return Math.max(1, bytes / 1024L) + " KB";
        return String.format(java.util.Locale.US, "%.1f GB", bytes / (1024.0 * 1024 * 1024));
    }

    Button actionButton(String title, boolean primary) {
        Button button = new Button(this);
        button.setText(t(title));
        button.setTextSize(13);
        button.setTextColor(Color.WHITE);
        button.setAllCaps(false);
        button.setTypeface(activeProfileTypeface(true));
        button.setPadding(d(15), 0, d(15), 0);
        button.setBackground(isActiveKidProfile()
                ? gradientRound(primary
                        ? new int[]{0xFFFF8A5B, 0xFFEC4D91}
                        : new int[]{0xFF326CB3, 0xFF6653B8}, d(18))
                : round(primary ? RED : 0xCC22252C, d(8)));
        applyTvFocusStyle(button, false);
        return button;
    }

    Button iconActionButton(int iconResource, String accessibilityLabel, boolean primary,
                            int iconSizeDp, boolean transparentBackground) {
        Button button = actionButton("", primary);
        button.setPadding(0, 0, 0, 0);
        button.setMinWidth(d(44));
        button.setGravity(Gravity.CENTER);
        if (transparentBackground) button.setBackgroundColor(Color.TRANSPARENT);
        setCenteredActionIcon(button, iconResource, iconSizeDp);
        button.setContentDescription(t(accessibilityLabel));
        return button;
    }

    void setCenteredActionIcon(Button button, int iconResource, int iconSizeDp) {
        android.graphics.drawable.Drawable icon = getDrawable(iconResource);
        if (button == null || icon == null) return;
        icon = icon.mutate();
        int iconSize = d(iconSizeDp);
        icon.setBounds(0, 0, iconSize, iconSize);
        android.graphics.drawable.Drawable currentBackground = button.getBackground();
        android.graphics.drawable.LayerDrawable layers;
        if (currentBackground instanceof android.graphics.drawable.LayerDrawable
                && ((android.graphics.drawable.LayerDrawable) currentBackground).getNumberOfLayers() == 2) {
            layers = (android.graphics.drawable.LayerDrawable) currentBackground;
            layers.setDrawable(1, icon);
        } else {
            layers = new android.graphics.drawable.LayerDrawable(
                    new android.graphics.drawable.Drawable[]{currentBackground, icon});
            layers.setLayerGravity(0, Gravity.FILL);
            layers.setLayerGravity(1, Gravity.CENTER);
            layers.setLayerSize(1, iconSize, iconSize);
            button.setBackground(layers);
        }
        button.setCompoundDrawables(null, null, null, null);
    }

    void showSearch() {
        leaveStartupHomeWait();
        showingDetail = false;
        libraryMode = false;
        breadcrumbs.clear();
        breadcrumbScrollPositions.clear();
        lastSearchQuery = null;
        if (backButton != null) backButton.setVisibility(View.VISIBLE);
        content.removeAllViews();
        addSectionHeader("Buscar", "Encuentra películas, series y episodios");
        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(d(18), 0, d(18), d(14));
        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setHint("Título…");
        field.setTextColor(Color.WHITE);
        field.setHintTextColor(MUTED);
        field.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        field.setBackground(round(PANEL, d(9)));
        field.setPadding(d(14), 0, d(14), 0);
        line.addView(field, new LinearLayout.LayoutParams(0, d(48), 1));
        Button search = actionButton("Buscar", true);
        LinearLayout.LayoutParams searchP = new LinearLayout.LayoutParams(-2, d(48));
        searchP.leftMargin = d(8);
        line.addView(search, searchP);
        content.addView(line);
        Runnable submit = () -> performSearch(field.getText().toString());
        search.setOnClickListener(v -> submit.run());
        field.setOnEditorActionListener((v, actionId, event) -> { if (actionId == EditorInfo.IME_ACTION_SEARCH) { submit.run(); return true; } return false; });
        field.requestFocus();
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
    }

    void performSearch(String query) {
        if (query.trim().isEmpty()) return;
        lastSearchQuery = query;
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(content.getWindowToken(), 0);
        List<JSONObject> cached = searchResultCache.get(query.trim().toLowerCase(java.util.Locale.ROOT));
        if (cached != null) {
            renderSearchResults(query, cached);
            return;
        }
        showLoading("Buscando…");
        io.execute(() -> {
            try {
                JSONArray results = getArray("/api/v1/search?q=" + enc(query.trim()) + "&limit=100");
                List<JSONObject> resultRows = toList(results);
                searchResultCache.put(query.trim().toLowerCase(java.util.Locale.ROOT),
                        new ArrayList<>(resultRows));
                runOnUiThread(() -> {
                    renderSearchResults(query, resultRows);
                });
            } catch (Exception e) { runOnUiThread(() -> renderError(e.getMessage())); }
        });
    }

    void renderSearchResults(String query, List<JSONObject> results) {
        List<JSONObject> visibleResults = filterKidCatalog(results);
        content.removeAllViews();
        addSectionHeader("Resultados", visibleResults.size() + " encontrados");
        for (JSONObject result : visibleResults) addSearchResult(result);
        if (visibleResults.isEmpty()) addEmpty(isActiveKidProfile()
                ? t("No hay contenido infantil para esta búsqueda.")
                : "No encontramos resultados para “" + query + "”.");
        restoreListingScrollIfPending();
    }

    void addSearchResult(JSONObject result) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(d(14), d(11), d(14), d(11));
        row.setBackground(round(PANEL, d(10)));
        row.setFocusable(true);
        row.setClickable(true);
        applyTvFocusStyle(row, true);
        ImageView poster = new ImageView(this);
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.setBackground(round(BG, d(6)));
        row.addView(poster, new LinearLayout.LayoutParams(d(62), d(88)));
        loadImage(result.optString("poster_url", ""), poster, false);
        LinearLayout textBox = new LinearLayout(this);
        textBox.setOrientation(LinearLayout.VERTICAL);
        textBox.setPadding(d(12), 0, d(8), 0);
        TextView type = label(kindLabel(result.optString("kind")), 10, 0xFFFF646B, true);
        type.setLetterSpacing(0.08f);
        textBox.addView(type);
        TextView title = labelRaw(result.optString("display_title", result.optString("title", "Vídeo")),
                15, Color.WHITE, true);
        title.setMaxLines(2);
        LinearLayout.LayoutParams titleP = new LinearLayout.LayoutParams(-1, -2);
        titleP.topMargin = d(3);
        textBox.addView(title, titleP);
        TextView detail = label(searchSubtitle(result), 12, MUTED, false);
        detail.setMaxLines(2);
        LinearLayout.LayoutParams detailP = new LinearLayout.LayoutParams(-1, -2);
        detailP.topMargin = d(4);
        textBox.addView(detail, detailP);
        if ("episode".equals(result.optString("kind")) && isMediaSeen(result)) {
            TextView watched = label("✓ " + t("VISTO"), 10, 0xFF79E3B7, true);
            LinearLayout.LayoutParams watchedP = new LinearLayout.LayoutParams(-1, -2);
            watchedP.topMargin = d(3);
            textBox.addView(watched, watchedP);
        }
        row.addView(textBox, new LinearLayout.LayoutParams(0, -2, 1));
        TextView arrow = label("›", 27, MUTED, true);
        arrow.setGravity(Gravity.CENTER);
        row.addView(arrow, new LinearLayout.LayoutParams(d(28), d(44)));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(d(16), 0, d(16), d(8));
        content.addView(row, p);
        row.setOnClickListener(v -> openSearchResult(result));
    }

    void openSearchResult(JSONObject result) {
        if ("episode".equals(result.optString("kind"))) openSearchEpisodeDetail(result);
        else openNode(result);
    }

    void openSearchEpisodeDetail(JSONObject episode) {
        leaveStartupHomeWait();
        detailReturnScrollY = contentScroller == null ? 0 : contentScroller.getScrollY();
        showingDetail = true;
        detailNodeId = "";
        if (backButton != null) backButton.setVisibility(View.VISIBLE);
        content.removeAllViews();

        FrameLayout banner = new FrameLayout(this);
        ImageView background = new ImageView(this);
        background.setScaleType(ImageView.ScaleType.CENTER_CROP);
        banner.addView(background, new FrameLayout.LayoutParams(-1, -1));
        loadImage(episode.optString("poster_url", ""), background, true);
        View shade = new View(this);
        shade.setBackground(bottomShade(new int[]{BG, 0xCC090A0D, 0x22090A0D}));
        banner.addView(shade, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setGravity(Gravity.BOTTOM);
        info.setPadding(d(24), d(26), d(24), d(24));
        TextView type = label(kindLabel("episode"), 11, 0xFFFF646B, true);
        type.setLetterSpacing(0.12f);
        info.addView(type);
        TextView title = labelRaw(episode.optString("display_title", episode.optString("title", "Capítulo")),
                28, Color.WHITE, true);
        title.setMaxLines(2);
        LinearLayout.LayoutParams titleP = new LinearLayout.LayoutParams(-1, -2);
        titleP.topMargin = d(6);
        info.addView(title, titleP);
        String episodeMeta = episode.optString("series_title", "") + "  ·  "
                + String.format(java.util.Locale.ROOT, "T%02d E%02d",
                episode.optInt("season_number"), episode.optInt("episode_number"));
        TextView meta = label(episodeMeta, 13, 0xFFD7D9DF, false);
        LinearLayout.LayoutParams metaP = new LinearLayout.LayoutParams(-1, -2);
        metaP.topMargin = d(7);
        info.addView(meta, metaP);

        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        Button play = actionButton("Reproducir", true);
        controls.addView(play, new LinearLayout.LayoutParams(-2, d(44)));
        Button details = actionButton("ⓘ  Details", false);
        LinearLayout.LayoutParams detailsP = new LinearLayout.LayoutParams(-2, d(44));
        detailsP.leftMargin = d(8);
        controls.addView(details, detailsP);
        TextView heart = favoriteButton(episode);
        LinearLayout.LayoutParams heartParams = new LinearLayout.LayoutParams(d(48), d(44));
        heartParams.leftMargin = d(8);
        controls.addView(heart, heartParams);
        LinearLayout.LayoutParams controlsP = new LinearLayout.LayoutParams(-1, -2);
        controlsP.topMargin = d(14);
        info.addView(controls, controlsP);
        banner.addView(info, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams bannerP = new LinearLayout.LayoutParams(-1, d(390));
        bannerP.setMargins(d(16), d(10), d(16), d(10));
        content.addView(banner, bannerP);
        play.setOnClickListener(v -> launchPlayer(episode.optString("stream_url"),
                episode.optString("title", "Zinema"), episode.optString("poster_url", ""),
                episode.optString("node_id", ""), episode.optString("id", ""), "season"));
        play.setTag("playback-control");
        details.setOnClickListener(v -> showVideoFileDetails(episode, episode.optString("library", "")));
        refreshPlaybackCapacityUi();
    }

    String searchSubtitle(JSONObject result) {
        String kind = result.optString("kind");
        if ("collection".equals(kind)) {
            int count = result.optInt("item_count");
            return count + (count == 1 ? " elemento" : " elementos");
        }
        if ("series".equals(kind)) {
            int seasons = result.optInt("season_count");
            return seasons + (seasons == 1 ? " " + t("temporada") : " " + t("temporadas"));
        }
        if ("season".equals(kind)) {
            JSONArray files = result.optJSONArray("files");
            int episodes = files == null ? 0 : files.length();
            return t("Temporada") + " " + String.format(java.util.Locale.ROOT, "%02d", result.optInt("season_number"))
                    + "  ·  " + episodes + (episodes == 1 ? " capítulo" : " capítulos");
        }
        if ("episode".equals(kind)) {
            return result.optString("series_title", "") + "  ·  "
                    + String.format(java.util.Locale.ROOT, "T%02d E%02d",
                    result.optInt("season_number"), result.optInt("episode_number"));
        }
        String year = result.isNull("year") ? "" : result.optString("year", "");
        JSONArray genres = result.optJSONArray("genres");
        String genreText = genres == null || genres.length() == 0 ? "" : join(genres);
        if (!year.isEmpty() && !genreText.isEmpty()) return year + "  ·  " + genreText;
        if (!year.isEmpty()) return year;
        return genreText.isEmpty() ? "" : genreText;
    }

    void loadPendingAccountControls(LinearLayout slot) {
        if (clientApiToken().isEmpty()) return;
        io.execute(() -> {
            try {
                JSONObject account = getJson("/api/v1/auth/me");
                if (!account.optBoolean("is_admin")) return;
                JSONArray pending = getArray("/api/v1/admin/accounts/pending");
                runOnUiThread(() -> {
                    if (!showingAdmin || slot.getParent() == null) return;
                    slot.removeAllViews();
                    if (pending.length() == 0) {
                        slot.setVisibility(View.GONE);
                        return;
                    }
                    slot.setVisibility(View.VISIBLE);
                    LinearLayout card = settingsCard();
                    slot.addView(card);
                    card.addView(label(t("Cuentas pendientes de aprobación") + " (" + pending.length() + ")",
                            16, Color.WHITE, true));
                    TextView hint = label("Estas cuentas todavía no pueden acceder a la biblioteca.",
                            12, MUTED, false);
                    LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(-1, -2);
                    hintParams.topMargin = d(5);
                    card.addView(hint, hintParams);
                    for (int i = 0; i < pending.length(); i++) {
                        JSONObject request = pending.optJSONObject(i);
                        if (request == null) continue;
                        String accountId = request.optString("id", "");
                        String username = request.optString("username", request.optString("email", ""));
                        LinearLayout row = new LinearLayout(this);
                        row.setGravity(Gravity.CENTER_VERTICAL);
                        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
                        rowParams.topMargin = d(10);
                        card.addView(row, rowParams);
                        TextView usernameLabel = label(username, 14, Color.WHITE, false);
                        usernameLabel.setSingleLine(true);
                        usernameLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);
                        row.addView(usernameLabel, new LinearLayout.LayoutParams(0, d(46), 1));
                        LinearLayout actions = new LinearLayout(this);
                        actions.setGravity(Gravity.CENTER_VERTICAL);
                        row.addView(actions, new LinearLayout.LayoutParams(-2, -2));
                        Button approve = actionButton("Aprobar", true);
                        actions.addView(approve, new LinearLayout.LayoutParams(-2, d(44)));
                        approve.setOnClickListener(v -> new AlertDialog.Builder(this)
                                .setTitle(t("Aprobar cuenta"))
                                .setMessage(t("¿Permitir que ") + username + t(" acceda a Zinema y cree sus perfiles?"))
                                .setNegativeButton(t("Cancelar"), null)
                                .setPositiveButton(t("Aprobar"), (dialog, which) -> {
                                    approve.setEnabled(false);
                                    io.execute(() -> {
                                        try {
                                            postJson("/api/v1/admin/accounts/" + enc(accountId) + "/approve");
                                            runOnUiThread(() -> {
                                                Toast.makeText(this, t("Cuenta aprobada: ") + username,
                                                        Toast.LENGTH_LONG).show();
                                                loadPendingAccountControls(slot);
                                            });
                                        } catch (Exception e) {
                                            runOnUiThread(() -> {
                                                approve.setEnabled(true);
                                                Toast.makeText(this, t("No se pudo aprobar la cuenta: ") + e.getMessage(),
                                                        Toast.LENGTH_LONG).show();
                                            });
                                        }
                                    });
                                }).show());
                        Button reject = actionButton("Rechazar", false);
                        LinearLayout.LayoutParams rejectParams = new LinearLayout.LayoutParams(-2, d(44));
                        rejectParams.leftMargin = d(7);
                        actions.addView(reject, rejectParams);
                        reject.setOnClickListener(v -> new AlertDialog.Builder(this)
                                .setTitle(t("Rechazar cuenta"))
                                .setMessage(t("¿Rechazar y eliminar la cuenta de ") + username + "?")
                                .setNegativeButton(t("Cancelar"), null)
                                .setPositiveButton(t("Rechazar"), (dialog, which) -> {
                                    reject.setEnabled(false);
                                    approve.setEnabled(false);
                                    io.execute(() -> {
                                        try {
                                            postJson("/api/v1/admin/accounts/" + enc(accountId) + "/reject");
                                            runOnUiThread(() -> {
                                                Toast.makeText(this, t("Cuenta rechazada y eliminada: ") + username,
                                                        Toast.LENGTH_LONG).show();
                                                loadPendingAccountControls(slot);
                                            });
                                        } catch (Exception e) {
                                            runOnUiThread(() -> {
                                                reject.setEnabled(true);
                                                approve.setEnabled(true);
                                                Toast.makeText(this, t("No se pudo rechazar la cuenta: ") + e.getMessage(),
                                                        Toast.LENGTH_LONG).show();
                                            });
                                        }
                                    });
                                }).show());
                    }
                });
            } catch (Exception ignored) {
                // Hide account approval controls when the device is not an administrator.
            }
        });
    }

    void loadAdminSyncControls(LinearLayout slot) {
        io.execute(() -> {
            try {
                JSONObject account = getJson("/api/v1/auth/me");
                if (!account.optBoolean("is_admin")) return;
                JSONObject latest = getJson("/api/v1/admin/sync");
                runOnUiThread(() -> {
                    if (!showingAdmin || slot.getParent() == null) return;
                    if (adminSyncPollTask != null) adminSyncHandler.removeCallbacks(adminSyncPollTask);
                    slot.removeAllViews();
                    slot.setVisibility(View.VISIBLE);
                    LinearLayout card = settingsCard();
                    slot.addView(card, new LinearLayout.LayoutParams(-1, d(220)));
                    card.addView(label(t("Sincronización del catálogo"), 16, Color.WHITE, true));
                    ProgressBar progress = new ProgressBar(this);
                    progress.setIndeterminate(true);
                    LinearLayout.LayoutParams progressP = new LinearLayout.LayoutParams(-1, d(4));
                    progressP.topMargin = d(14);
                    card.addView(progress, progressP);
                    progress.setVisibility(View.GONE);
                    TextView status = label(t("Sincronización nunca ejecutada"), 12, MUTED, false);
                    LinearLayout.LayoutParams statusP = new LinearLayout.LayoutParams(-1, 0, 1);
                    card.addView(status, statusP);
                    Button sync = actionButton("Sincronizar ahora", true);
                    LinearLayout.LayoutParams syncP = new LinearLayout.LayoutParams(-1, d(46));
                    syncP.topMargin = d(12);
                    card.addView(sync, syncP);

                    boolean active = applyAdminSyncState(latest, status, progress, sync, false);
                    if (active && !latest.optString("id", "").isEmpty())
                        pollAdminSync(latest.optString("id"), status, progress, sync, false);
                    sync.setOnClickListener(v -> startCatalogSyncFromAdmin(status, progress, sync));
                });
            } catch (Exception ignored) {
                // Hide admin-only controls if the account cannot be verified.
            }
        });
    }

    void startCatalogSyncFromAdmin(TextView status, ProgressBar progress, Button button) {
        status.setText(t("Iniciando sincronización…"));
        progress.setVisibility(View.VISIBLE);
        button.setEnabled(false);
        io.execute(() -> {
            try {
                JSONObject started;
                try {
                    started = postJson("/api/v1/admin/sync");
                } catch (Exception startError) {
                    if (startError.getMessage() == null || !startError.getMessage().contains("409"))
                        throw startError;
                    started = getJson("/api/v1/admin/sync");
                }
                String jobId = started.optString("id", "");
                if (jobId.isEmpty()) throw new Exception("El servidor no devolvió el ID de sincronización.");
                runOnUiThread(() -> pollAdminSync(jobId, status, progress, button, true));
            } catch (Exception e) {
                String message = e.getMessage() == null ? "Error desconocido" : e.getMessage();
                runOnUiThread(() -> {
                    if (!showingAdmin || status.getParent() == null) return;
                    progress.setVisibility(View.GONE);
                    button.setEnabled(true);
                    status.setText(t("No se pudo iniciar la sincronización") + ": " + message);
                    Toast.makeText(this, t("No se pudo iniciar la sincronización") + ": " + message,
                            Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    void pollAdminSync(String jobId, TextView status, ProgressBar progress,
                       Button button, boolean notifyCompletion) {
        if (!showingAdmin || status.getParent() == null) return;
        io.execute(() -> {
            try {
                JSONObject job = getJson("/api/v1/admin/sync/" + enc(jobId));
                runOnUiThread(() -> {
                    if (!showingAdmin || status.getParent() == null) return;
                    boolean active = applyAdminSyncState(job, status, progress, button, notifyCompletion);
                    if (active) scheduleAdminSyncPoll(jobId, status, progress, button, notifyCompletion);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (!showingAdmin || status.getParent() == null) return;
                    status.setText(t("No se pudo consultar el estado") + ": " + e.getMessage());
                    scheduleAdminSyncPoll(jobId, status, progress, button, notifyCompletion);
                });
            }
        });
    }

    void scheduleAdminSyncPoll(String jobId, TextView status, ProgressBar progress,
                               Button button, boolean notifyCompletion) {
        if (adminSyncPollTask != null) adminSyncHandler.removeCallbacks(adminSyncPollTask);
        adminSyncPollTask = () -> {
            adminSyncPollTask = null;
            pollAdminSync(jobId, status, progress, button, notifyCompletion);
        };
        adminSyncHandler.postDelayed(adminSyncPollTask, 2000L);
    }

    boolean applyAdminSyncState(JSONObject job, TextView status, ProgressBar progress,
                                Button button, boolean notifyCompletion) {
        String state = job.optString("status", "");
        String stage = job.optString("stage", "");
        boolean active = "queued".equals(state) || "running".equals(state);
        progress.setVisibility(active ? View.VISIBLE : View.GONE);
        button.setEnabled(!active);
        if ("queued".equals(state)) status.setText(t("Sincronización en cola…"));
        else if ("running".equals(state)) {
            if ("scan".equals(stage)) status.setText(t("Escaneando carpetas…"));
            else if (stage.startsWith("metadata:"))
                status.setText(t("Obteniendo metadata…") + " (" + stage.substring("metadata:".length()) + ")");
            else status.setText(t("Sincronización en curso…"));
        } else if ("completed".equals(state)) {
            JSONObject result = job.optJSONObject("result");
            JSONObject catalog = result == null ? null : result.optJSONObject("catalog");
            int scanned = catalog == null ? 0 : catalog.optInt("scanned");
            status.setText(scanned > 0
                    ? t("Sincronización completada") + " · " + scanned + " " + t("archivos revisados")
                    : t("Sincronización completada"));
            clearCatalogCache();
            catalogVersion = "";
            lastCatalogVersionCheckMs = 0L;
            if (notifyCompletion) {
                Toast.makeText(this, t("Sincronización completada"), Toast.LENGTH_LONG).show();
                refreshCatalogAfterSync();
            }
        } else if ("failed".equals(state)) {
            String error = job.optString("error", "");
            status.setText(t("Sincronización fallida") + (error.isEmpty() ? "" : ": " + error));
            clearCatalogCache();
            catalogVersion = "";
            lastCatalogVersionCheckMs = 0L;
            if (notifyCompletion) Toast.makeText(this, t("Sincronización fallida"), Toast.LENGTH_LONG).show();
        } else if ("never_run".equals(state)) {
            status.setText(t("Sincronización nunca ejecutada"));
        } else {
            status.setText(t("Estado") + ": " + state);
        }
        return active;
    }

    void refreshCatalogAfterSync() {
        io.execute(() -> {
            try {
                List<JSONObject> updatedMovies = toList(getArray(catalogListingPath("movies", null)));
                List<JSONObject> updatedSeries = toList(getArray(catalogListingPath("series", null)));
                List<JSONObject> updatedHome = toList(getArray("/api/v1/catalog/home"));
                sortNewestFirst(updatedMovies);
                sortNewestFirst(updatedSeries);
                String version = fetchCatalogVersionSafely();
                final List<JSONObject> homeSnapshot = updatedHome;
                runOnUiThread(() -> {
                    clearCatalogCache();
                    imageCache.evictAll();
                    movies = updatedMovies;
                    series = updatedSeries;
                    homeCatalog = homeSnapshot;
                    mostViewedCatalog = mostViewedNodes(homeSnapshot);
                    catalogSnapshotLoaded = true;
                    putCatalogList("movies", null, movies);
                    putCatalogList("series", null, series);
                    writeCatalogDisk("home", homeSnapshot);
                    if (!version.isEmpty()) catalogVersion = version;
                    lastCatalogVersionCheckMs = System.currentTimeMillis();
                    if (!showingAdmin && !showingDetail && !showingProfiles
                            && !libraryMode && "home".equals(selectedSection)) {
                        int scrollY = contentScroller == null ? 0 : contentScroller.getScrollY();
                        renderHome();
                        if (contentScroller != null)
                            contentScroller.post(() -> contentScroller.scrollTo(0, scrollY));
                    }
                });
            } catch (Exception ignored) { }
        });
    }

    void monitorIncomingCatalogSync(String jobId, String previousJobId, boolean queued) {
        incomingCatalogSyncJobId = jobId == null ? "" : jobId;
        incomingCatalogSyncPreviousJobId = previousJobId == null ? "" : previousJobId;
        incomingCatalogSyncAwaitingJob = incomingCatalogSyncJobId.isEmpty() && queued;
        if (incomingCatalogSyncJobId.isEmpty() && !incomingCatalogSyncAwaitingJob) return;
        scheduleIncomingCatalogSyncPoll(0L);
    }

    void scheduleIncomingCatalogSyncPoll(long delayMs) {
        if (incomingCatalogSyncPollTask != null)
            adminSyncHandler.removeCallbacks(incomingCatalogSyncPollTask);
        incomingCatalogSyncPollTask = () -> {
            incomingCatalogSyncPollTask = null;
            io.execute(() -> {
                try {
                    JSONObject job = incomingCatalogSyncAwaitingJob
                            ? getJson("/api/v1/admin/sync")
                            : getJson("/api/v1/admin/sync/" + enc(incomingCatalogSyncJobId));
                    String currentId = job.optString("id", "");
                    if (incomingCatalogSyncAwaitingJob) {
                        if (currentId.isEmpty() || currentId.equals(incomingCatalogSyncPreviousJobId)) {
                            scheduleIncomingCatalogSyncPoll(2000L);
                            return;
                        }
                        incomingCatalogSyncJobId = currentId;
                        incomingCatalogSyncAwaitingJob = false;
                    }
                    String status = job.optString("status", "");
                    if ("queued".equals(status) || "running".equals(status)) {
                        scheduleIncomingCatalogSyncPoll(2000L);
                    } else {
                        runOnUiThread(() -> {
                            if ("completed".equals(status)) {
                                Toast.makeText(this, t("Sincronización completada"), Toast.LENGTH_LONG).show();
                            } else if ("failed".equals(status)) {
                                Toast.makeText(this, t("Sincronización fallida"), Toast.LENGTH_LONG).show();
                            }
                            refreshCatalogAfterSync();
                            if (adminManualTelegramDownloadsSlot != null)
                                loadManualTelegramDownloadControls(adminManualTelegramDownloadsSlot);
                        });
                        incomingCatalogSyncJobId = "";
                        incomingCatalogSyncPreviousJobId = "";
                    }
                } catch (Exception e) {
                    scheduleIncomingCatalogSyncPoll(5000L);
                }
            });
        };
        adminSyncHandler.postDelayed(incomingCatalogSyncPollTask, delayMs);
    }

    void showSettings() {
        if (clientApiToken().isEmpty()) {
            showLoginScreen();
            return;
        }
        leaveStartupHomeWait();
        stopIncomingDownloadStatusPolling();
        if (!showingAdmin) adminReturnDetailId = showingDetail ? detailNodeId : "";
        showingAdmin = true;
        showingDownloadManagement = false;
        showingDetail = false;
        buildShell(t("Ajustes"));
        renderAdminWindow();
    }

    void showDownloadManagement() {
        if (isActiveKidProfile()) {
            showKidAdminAccessDenied();
            return;
        }
        if (!prefs.getBoolean("account_is_admin", false)) return;
        if (clientApiToken().isEmpty()) {
            showLoginScreen();
            return;
        }
        leaveStartupHomeWait();
        if (!showingAdmin) adminReturnDetailId = showingDetail ? detailNodeId : "";
        showingAdmin = true;
        showingDownloadManagement = true;
        showingDetail = false;
        buildShell("Admin");
        renderDownloadManagementWindow();
    }

    void showLoginScreen() {
        leaveStartupHomeWait();
        showingAdmin = false;
        showingDownloadManagement = false;
        showingProfiles = false;
        profileEditorVisible = false;
        FrameLayout root = new FrameLayout(this);
        GradientDrawable background = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF27090D, 0xFF111014, BG, 0xFF060709});
        root.setBackground(background);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setGravity(Gravity.CENTER_HORIZONTAL);
        screen.setPadding(d(24), d(34), d(24), d(34));
        scroll.addView(screen);
        root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));

        View topSpacer = new View(this);
        screen.addView(topSpacer, new LinearLayout.LayoutParams(1, 0, 1));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.zinema_wordmark);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setContentDescription("Zinema");
        screen.addView(logo, new LinearLayout.LayoutParams(d(220), d(74)));
        TextView tagline = label(t("Películas y series, para toda la familia"), 15, 0xFFD7D7DB, false);
        LinearLayout.LayoutParams taglineParams = new LinearLayout.LayoutParams(-2, -2);
        taglineParams.topMargin = d(8);
        taglineParams.bottomMargin = d(28);
        screen.addView(tagline, taglineParams);

        int width = Math.max(d(250), Math.min(d(430),
                getResources().getDisplayMetrics().widthPixels - d(48)));
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(d(26), d(26), d(26), d(24));
        card.setBackground(round(0xF01A1B20, d(18)));
        card.setElevation(d(12));
        screen.addView(card, new LinearLayout.LayoutParams(width, -2));

        TextView heading = label(t("Iniciar sesión"), 27, Color.WHITE, true);
        card.addView(heading);
        TextView intro = label(t("Entra para acceder a tus perfiles y a todo el catálogo."),
                14, MUTED, false);
        LinearLayout.LayoutParams introParams = new LinearLayout.LayoutParams(-1, -2);
        introParams.topMargin = d(6);
        introParams.bottomMargin = d(22);
        card.addView(intro, introParams);

        EditText usernameInput = settingsField("", t("Usuario"), false);
        usernameInput.setSingleLine(true);
        usernameInput.setTextSize(16);
        usernameInput.setPadding(d(15), 0, d(15), 0);
        usernameInput.setBackground(round(0xFF303139, d(9)));
        usernameInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        card.addView(usernameInput, new LinearLayout.LayoutParams(-1, d(52)));

        EditText passwordInput = settingsField("", t("Contraseña"), false);
        passwordInput.setSingleLine(true);
        passwordInput.setTextSize(16);
        passwordInput.setPadding(d(15), 0, d(15), 0);
        passwordInput.setBackground(round(0xFF303139, d(9)));
        passwordInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        passwordInput.setTransformationMethod(PasswordTransformationMethod.getInstance());
        LinearLayout.LayoutParams passwordParams = new LinearLayout.LayoutParams(-1, d(52));
        passwordParams.topMargin = d(12);
        card.addView(passwordInput, passwordParams);

        TextView accountStatus = label("", 13, 0xFFFFB1B5, false);
        accountStatus.setVisibility(View.GONE);
        LinearLayout.LayoutParams accountStatusParams = new LinearLayout.LayoutParams(-1, -2);
        accountStatusParams.topMargin = d(14);
        card.addView(accountStatus, accountStatusParams);

        Button login = actionButton(t("Iniciar sesión"), true);
        LinearLayout.LayoutParams loginParams = new LinearLayout.LayoutParams(-1, d(50));
        loginParams.topMargin = d(20);
        card.addView(login, loginParams);
        Button register = actionButton(t("Crear cuenta"), false);
        LinearLayout.LayoutParams registerParams = new LinearLayout.LayoutParams(-1, d(48));
        registerParams.topMargin = d(10);
        card.addView(register, registerParams);
        TextView approvalHint = label(t("Las cuentas nuevas necesitan la aprobación de un administrador."),
                12, MUTED, false);
        approvalHint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams approvalParams = new LinearLayout.LayoutParams(-1, -2);
        approvalParams.topMargin = d(16);
        card.addView(approvalHint, approvalParams);

        TextView brand = label("ZINEMA", 12, 0xFF85858D, true);
        LinearLayout.LayoutParams brandParams = new LinearLayout.LayoutParams(-2, -2);
        brandParams.topMargin = d(24);
        screen.addView(brand, brandParams);
        View bottomSpacer = new View(this);
        screen.addView(bottomSpacer, new LinearLayout.LayoutParams(1, 0, 1));

        login.setOnClickListener(v -> {
            String username = usernameInput.getText().toString().trim();
            String password = passwordInput.getText().toString();
            if (username.length() < 3 || password.isEmpty()) {
                accountStatus.setText(t("Introduce tu usuario y contraseña."));
                accountStatus.setVisibility(View.VISIBLE);
                return;
            }
            authenticateAccount(username, password, false, "", passwordInput, accountStatus);
        });
        register.setOnClickListener(v -> {
            String username = usernameInput.getText().toString().trim();
            String password = passwordInput.getText().toString();
            if (username.length() < 3 || password.length() < 8) {
                accountStatus.setText(t("El usuario debe tener al menos 3 caracteres y la contraseña 8."));
                accountStatus.setVisibility(View.VISIBLE);
                return;
            }
            authenticateAccount(username, password, true, "", passwordInput, accountStatus);
        });
        setContentView(root);
        login.requestFocus();
    }

    EditText settingsField(String value, String hint, boolean uri) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setTextColor(Color.WHITE);
        input.setHintTextColor(MUTED);
        input.setHint(t(hint));
        if (uri) input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        input.setText(value);
        input.setSelectAllOnFocus(true);
        input.setPadding(d(14), 0, d(14), 0);
        input.setBackground(round(0xFF17191F, d(9)));
        return input;
    }

    void renderAdminWindow() {
        content.removeAllViews();
        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setPadding(d(20), d(14), d(20), d(24));
        TextView heading = label(t("Ajustes"), 27, Color.WHITE, true);
        screen.addView(heading);
        TextView intro = label(t("Ajustes de Zinema"), 14, MUTED, false);
        LinearLayout.LayoutParams introP = new LinearLayout.LayoutParams(-1, -2);
        introP.topMargin = d(5);
        introP.bottomMargin = d(20);
        screen.addView(intro, introP);

        LinearLayout languageCard = settingsCard();
        LinearLayout.LayoutParams languageP = new LinearLayout.LayoutParams(-1, -2);
        languageP.topMargin = d(14);
        screen.addView(languageCard, languageP);
        languageCard.addView(label("Idioma de la aplicación", 14, Color.WHITE, true));
        LinearLayout languageButtons = new LinearLayout(this);
        LinearLayout.LayoutParams langButtonsP = new LinearLayout.LayoutParams(-1, -2);
        langButtonsP.topMargin = d(12);
        languageCard.addView(languageButtons, langButtonsP);
        String activeLanguage = prefs.getString("language", "eu");
        Button spanish = actionButton("Español", "es".equals(activeLanguage));
        languageButtons.addView(spanish, new LinearLayout.LayoutParams(0, d(46), 1));
        Button basque = actionButton("Euskara", "eu".equals(activeLanguage));
        LinearLayout.LayoutParams basqueP = new LinearLayout.LayoutParams(0, d(46), 1);
        basqueP.leftMargin = d(9);
        languageButtons.addView(basque, basqueP);
        spanish.setOnClickListener(v -> changeLanguage("es"));
        basque.setOnClickListener(v -> changeLanguage("eu"));

        LinearLayout introCard = settingsCard();
        LinearLayout.LayoutParams introCardParams = new LinearLayout.LayoutParams(-1, -2);
        introCardParams.topMargin = d(14);
        screen.addView(introCard, introCardParams);
        introCard.addView(label(t("Intro"), 14, Color.WHITE, true));
        TextView introSoundHint = label(t("Activa o desactiva el sonido de la animación inicial."),
                12, MUTED, false);
        LinearLayout.LayoutParams introSoundHintParams = new LinearLayout.LayoutParams(-1, -2);
        introSoundHintParams.topMargin = d(5);
        introCard.addView(introSoundHint, introSoundHintParams);
        Switch introEnabledSwitch = new Switch(this);
        introEnabledSwitch.setText(t("Mostrar la animación de inicio"));
        introEnabledSwitch.setTextColor(Color.WHITE);
        introEnabledSwitch.setButtonTintList(ColorStateList.valueOf(0xFFFF6B73));
        introEnabledSwitch.setChecked(prefs.getBoolean("intro_enabled", !isTelevision()));
        LinearLayout.LayoutParams introEnabledParams = new LinearLayout.LayoutParams(-1, d(48));
        introEnabledParams.topMargin = d(7);
        introCard.addView(introEnabledSwitch, introEnabledParams);
        introEnabledSwitch.setOnCheckedChangeListener((button, checked) ->
                prefs.edit().putBoolean("intro_enabled", checked).apply());
        Switch introSoundSwitch = new Switch(this);
        introSoundSwitch.setText(t("Sonido del intro"));
        introSoundSwitch.setTextColor(Color.WHITE);
        introSoundSwitch.setButtonTintList(ColorStateList.valueOf(0xFFFF6B73));
        introSoundSwitch.setChecked(prefs.getBoolean("intro_sound_enabled", true));
        LinearLayout.LayoutParams introSoundSwitchParams = new LinearLayout.LayoutParams(-1, d(48));
        introSoundSwitchParams.topMargin = d(7);
        introCard.addView(introSoundSwitch, introSoundSwitchParams);
        introSoundSwitch.setOnCheckedChangeListener((button, checked) ->
                prefs.edit().putBoolean("intro_sound_enabled", checked).apply());

        LinearLayout interfaceCard = settingsCard();
        LinearLayout.LayoutParams interfaceCardParams = new LinearLayout.LayoutParams(-1, -2);
        interfaceCardParams.topMargin = d(14);
        screen.addView(interfaceCard, interfaceCardParams);
        interfaceCard.addView(label(t("Interfaz"), 14, Color.WHITE, true));
        TextView interfaceHint = label(t("La interfaz ligera reduce efectos visuales para mejorar la fluidez."),
                12, MUTED, false);
        LinearLayout.LayoutParams interfaceHintParams = new LinearLayout.LayoutParams(-1, -2);
        interfaceHintParams.topMargin = d(5);
        interfaceCard.addView(interfaceHint, interfaceHintParams);
        Switch lightInterfaceSwitch = new Switch(this);
        lightInterfaceSwitch.setText(t("Usar interfaz ligera"));
        lightInterfaceSwitch.setTextColor(Color.WHITE);
        lightInterfaceSwitch.setButtonTintList(ColorStateList.valueOf(0xFFFF6B73));
        lightInterfaceSwitch.setChecked(isLightInterface());
        lightInterfaceSwitch.setTag("light-interface-switch");
        LinearLayout.LayoutParams lightInterfaceParams = new LinearLayout.LayoutParams(-1, d(48));
        lightInterfaceParams.topMargin = d(7);
        interfaceCard.addView(lightInterfaceSwitch, lightInterfaceParams);
        lightInterfaceSwitch.setOnCheckedChangeListener((button, checked) -> {
            prefs.edit().putBoolean("light_interface", checked).apply();
            invalidateSectionViewCache();
            buildShell(t("Ajustes"));
            renderAdminWindow();
            content.post(() -> {
                View updatedSwitch = findTaggedView(content, "light-interface-switch");
                if (updatedSwitch != null) updatedSwitch.requestFocus();
            });
        });

        LinearLayout playerCard = settingsCard();
        LinearLayout.LayoutParams playerCardParams = new LinearLayout.LayoutParams(-1, -2);
        playerCardParams.topMargin = d(14);
        screen.addView(playerCard, playerCardParams);
        playerCard.addView(label("Reproductor", 14, Color.WHITE, true));
        TextView playerHint = label("Zinema prioriza el audio en euskera y después en español; inicia sin subtítulos. VLC usa sus propias preferencias.",
                12, MUTED, false);
        LinearLayout.LayoutParams playerHintParams = new LinearLayout.LayoutParams(-1, -2);
        playerHintParams.topMargin = d(5);
        playerCard.addView(playerHint, playerHintParams);
        RadioGroup playerGroup = new RadioGroup(this);
        playerGroup.setOrientation(RadioGroup.VERTICAL);
        LinearLayout.LayoutParams playerGroupParams = new LinearLayout.LayoutParams(-1, -2);
        playerGroupParams.topMargin = d(8);
        playerCard.addView(playerGroup, playerGroupParams);
        RadioButton zinemaPlayer = settingsRadio("Reproductor de Zinema", "builtin".equals(prefs.getString("player", "builtin")));
        zinemaPlayer.setId(View.generateViewId());
        playerGroup.addView(zinemaPlayer);
        RadioButton vlcPlayer = settingsRadio("VLC", "vlc".equals(prefs.getString("player", "builtin")));
        vlcPlayer.setId(View.generateViewId());
        playerGroup.addView(vlcPlayer);
        playerGroup.setOnCheckedChangeListener((group, checkedId) -> {
            String choice = checkedId == vlcPlayer.getId() ? "vlc" : "builtin";
            prefs.edit().putString("player", choice).apply();
            Toast.makeText(this, choice.equals("vlc")
                    ? t("Se usará VLC. Si no está instalado, se abrirá el reproductor de Zinema.")
                    : t("Se usará el reproductor de Zinema."), Toast.LENGTH_SHORT).show();
        });

        String profileId = activeProfileId();
        if (!profileId.isEmpty()) {
            LinearLayout seriesPlaybackCard = settingsCard();
            LinearLayout.LayoutParams seriesPlaybackParams = new LinearLayout.LayoutParams(-1, -2);
            seriesPlaybackParams.topMargin = d(14);
            screen.addView(seriesPlaybackCard, seriesPlaybackParams);
            seriesPlaybackCard.addView(label(t("Reproducción de series"), 14, Color.WHITE, true));
            TextView autoNextHint = label(
                    t("Activa esta opción para que al terminar un capítulo se inicie el siguiente de la misma temporada."),
                    12, MUTED, false);
            LinearLayout.LayoutParams autoNextHintParams = new LinearLayout.LayoutParams(-1, -2);
            autoNextHintParams.topMargin = d(5);
            seriesPlaybackCard.addView(autoNextHint, autoNextHintParams);
            Switch autoNextSwitch = new Switch(this);
            autoNextSwitch.setText(t("Reproducir automáticamente el siguiente episodio"));
            autoNextSwitch.setTextColor(Color.WHITE);
            autoNextSwitch.setButtonTintList(ColorStateList.valueOf(0xFFFF6B73));
            autoNextSwitch.setChecked(prefs.getBoolean(autoNextEpisodeKey(profileId), false));
            LinearLayout.LayoutParams autoNextSwitchParams = new LinearLayout.LayoutParams(-1, d(52));
            autoNextSwitchParams.topMargin = d(7);
            seriesPlaybackCard.addView(autoNextSwitch, autoNextSwitchParams);
            autoNextSwitch.setOnCheckedChangeListener((button, checked) ->
                    prefs.edit().putBoolean(autoNextEpisodeKey(profileId), checked).apply());
        }

        content.addView(screen, new LinearLayout.LayoutParams(-1, -2));
    }

    void loadPlaybackLimitControls(LinearLayout slot) {
        io.execute(() -> {
            try {
                JSONObject settings = getJson("/api/v1/admin/playback-limit");
                runOnUiThread(() -> {
                    if (!showingDownloadManagement || slot.getParent() == null) return;
                    LinearLayout card = settingsCard();
                    card.addView(label(t("Reproducciones simultáneas"), 16, Color.WHITE, true));
                    TextView hint = label(t("Número máximo de dispositivos reproduciendo a la vez."),
                            12, MUTED, false);
                    LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(-1, -2);
                    hintParams.topMargin = d(5);
                    card.addView(hint, hintParams);
                    EditText limit = settingsField(String.valueOf(settings.optInt("max_users", 3)),
                            t("Máximo de usuarios"), false);
                    limit.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
                    LinearLayout.LayoutParams limitParams = new LinearLayout.LayoutParams(-1, d(48));
                    limitParams.topMargin = d(10);
                    card.addView(limit, limitParams);
                    Button save = actionButton("Guardar límite", true);
                    LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(-2, d(42));
                    saveParams.topMargin = d(8);
                    card.addView(save, saveParams);
                    save.setOnClickListener(v -> {
                        int maximum;
                        try { maximum = Integer.parseInt(limit.getText().toString().trim()); }
                        catch (NumberFormatException ignored) { maximum = 0; }
                        if (maximum < 1 || maximum > 32) {
                            Toast.makeText(this, t("Introduce un límite entre 1 y 32."),
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        final int requestedMaximum = maximum;
                        save.setEnabled(false);
                        io.execute(() -> {
                            try {
                                JSONObject payload = new JSONObject();
                                payload.put("max_users", requestedMaximum);
                                JSONObject updated = postJson("/api/v1/admin/playback-limit", payload);
                                runOnUiThread(() -> {
                                    limit.setText(String.valueOf(updated.optInt("max_users", requestedMaximum)));
                                    save.setEnabled(true);
                                    Toast.makeText(this, t("Límite de reproducción guardado."),
                                            Toast.LENGTH_SHORT).show();
                                });
                            } catch (Exception e) {
                                runOnUiThread(() -> {
                                    save.setEnabled(true);
                                    Toast.makeText(this, t("No se pudo guardar: ") + e.getMessage(),
                                            Toast.LENGTH_LONG).show();
                                });
                            }
                        });
                    });
                    slot.removeAllViews();
                    slot.addView(card);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (!showingDownloadManagement || slot.getParent() == null) return;
                    slot.removeAllViews();
                    LinearLayout card = settingsCard();
                    card.addView(label(t("No se pudo cargar el límite de reproducción: ")
                            + e.getMessage(), 13, 0xFFFF858A, false));
                    slot.addView(card);
                });
            }
        });
    }

    void renderDownloadManagementWindow() {
        content.removeAllViews();
        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setPadding(d(20), d(14), d(20), d(24));
        screen.addView(label("Admin", 27, Color.WHITE, true));

        LinearLayout topAdminRow = new LinearLayout(this);
        topAdminRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams topAdminRowParams = new LinearLayout.LayoutParams(-1, -2);
        topAdminRowParams.topMargin = d(14);
        screen.addView(topAdminRow, topAdminRowParams);
        LinearLayout downloadSlot = new LinearLayout(this);
        downloadSlot.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams downloadSlotParams = new LinearLayout.LayoutParams(0, -2, 1);
        topAdminRow.addView(downloadSlot, downloadSlotParams);
        LinearLayout syncSlot = new LinearLayout(this);
        syncSlot.setOrientation(LinearLayout.VERTICAL);
        syncSlot.setVisibility(View.GONE);
        LinearLayout.LayoutParams syncSlotParams = new LinearLayout.LayoutParams(0, -2, 1);
        syncSlotParams.leftMargin = d(10);
        topAdminRow.addView(syncSlot, syncSlotParams);

        LinearLayout incomingSlot = new LinearLayout(this);
        incomingSlot.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams incomingParams = new LinearLayout.LayoutParams(-1, -2);
        incomingParams.topMargin = d(14);
        screen.addView(incomingSlot, incomingParams);
        LinearLayout requestsSlot = new LinearLayout(this);
        adminContentRequestsSlot = requestsSlot;
        requestsSlot.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams requestsParams = new LinearLayout.LayoutParams(-1, -2);
        requestsParams.topMargin = d(14);
        screen.addView(requestsSlot, requestsParams);
        LinearLayout manualTelegramSlot = new LinearLayout(this);
        adminManualTelegramDownloadsSlot = manualTelegramSlot;
        manualTelegramSlot.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams manualParams = new LinearLayout.LayoutParams(-1, -2);
        manualParams.topMargin = d(14);
        screen.addView(manualTelegramSlot, manualParams);
        content.addView(screen, new LinearLayout.LayoutParams(-1, -2));

        loadServerUpdateControls(downloadSlot);
        loadAdminSyncControls(syncSlot);
        loadIncomingControls(incomingSlot);
        loadContentRequestControls(requestsSlot);
        loadManualTelegramDownloadControls(manualTelegramSlot);

        LinearLayout playbackSlot = new LinearLayout(this);
        playbackSlot.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams playbackParams = new LinearLayout.LayoutParams(-1, -2);
        playbackParams.topMargin = d(14);
        screen.addView(playbackSlot, playbackParams);
        loadPlaybackLimitControls(playbackSlot);
    }

    void loadNasDownloadControls(LinearLayout slot) {
        io.execute(() -> {
            try {
                JSONObject account = getJson("/api/v1/auth/me");
                if (!account.optBoolean("is_admin")) return;
                JSONObject state = null;
                String loadError = "";
                try { state = getJson("/api/v1/admin/incoming-download?refresh=true"); }
                catch (Exception e) { loadError = e.getMessage() == null ? "" : e.getMessage(); }
                JSONObject loadedState = state;
                String error = loadError;
                runOnUiThread(() -> buildNasDownloadControls(slot, loadedState, error));
            } catch (Exception ignored) { }
        });
    }

    void loadServerUpdateControls(LinearLayout slot) {
        io.execute(() -> {
            try {
                JSONObject account = getJson("/api/v1/auth/me");
                if (!account.optBoolean("is_admin")) return;
                JSONObject state = getJson("/api/v1/admin/server-update");
                runOnUiThread(() -> buildServerUpdateControls(slot, state));
            } catch (Exception error) {
                runOnUiThread(() -> buildServerUpdateControls(slot, null));
            }
        });
    }

    void buildServerUpdateControls(LinearLayout slot, JSONObject state) {
        if (slot == null || !showingDownloadManagement || slot.getParent() == null) return;
        if (serverUpdatePollTask != null) nasDownloadHandler.removeCallbacks(serverUpdatePollTask);
        slot.removeAllViews();
        slot.setVisibility(View.VISIBLE);
        LinearLayout card = settingsCard();
        slot.addView(card, new LinearLayout.LayoutParams(-1, d(220)));
        card.addView(label(t("Reiniciar servidor"), 16, Color.WHITE, true));
        ProgressBar progress = new ProgressBar(this);
        progress.setIndeterminate(true);
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(-1, d(4));
        progressParams.topMargin = d(11);
        card.addView(progress, progressParams);
        TextView status = label("", 10, MUTED, false);
        status.setMovementMethod(new android.text.method.ScrollingMovementMethod());
        status.setVerticalScrollBarEnabled(true);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(-1, 0, 1);
        statusParams.topMargin = d(8);
        card.addView(status, statusParams);
        Button update = actionButton(t("Pull y recrear"), true);
        LinearLayout.LayoutParams updateParams = new LinearLayout.LayoutParams(-1, d(44));
        updateParams.topMargin = d(8);
        card.addView(update, updateParams);
        if (state == null) {
            progress.setVisibility(View.GONE);
            status.setText(t("No se pudo consultar el estado de la actualización."));
            update.setEnabled(false);
            update.setAlpha(0.38f);
        } else applyServerUpdateState(state, status, progress, update);
        update.setOnClickListener(v -> startServerUpdate(status, progress, update));
    }

    boolean applyServerUpdateState(JSONObject state, TextView status, ProgressBar progress,
                                   Button update) {
        String stateName = state.optString("status", "idle");
        boolean active = "queued".equals(stateName) || "running".equals(stateName);
        progress.setVisibility(active ? View.VISIBLE : View.GONE);
        update.setEnabled(!active);
        update.setAlpha(active ? 0.38f : 1.0f);
        update.setText(t(active ? "Actualización en curso…" : "Pull y recrear"));
        String stage = state.optString("stage", "");
        String output = state.optString("output", "").trim();
        String message;
        if ("queued".equals(stateName)) message = t("Actualización en cola…");
        else if ("running".equals(stateName)) message = t(stage.isEmpty()
                ? "Actualización en curso…" : stage);
        else if ("completed".equals(stateName)) message = t("Actualización completada.");
        else if ("failed".equals(stateName)) message = t("Actualización fallida: ")
                + state.optString("error", t("Motivo no disponible."));
        else message = t("Preparado para actualizar el servidor.");
        if (!output.isEmpty()) message += "\n\n" + output;
        status.setText(message);
        status.post(() -> status.scrollTo(0, status.getLayout() == null ? 0
                : status.getLayout().getHeight()));
        return active;
    }

    void startServerUpdate(TextView status, ProgressBar progress, Button update) {
        update.setEnabled(false);
        update.setAlpha(0.38f);
        update.setText(t("Actualización en curso…"));
        progress.setVisibility(View.VISIBLE);
        status.setText(t("Actualización en cola…"));
        io.execute(() -> {
            try {
                postJson("/api/v1/admin/server-update", new JSONObject());
                runOnUiThread(() -> pollServerUpdate(status, progress, update));
            } catch (Exception error) {
                String detail = error.getMessage() == null ? "" : error.getMessage();
                if (detail.contains("409")) {
                    runOnUiThread(() -> pollServerUpdate(status, progress, update));
                    return;
                }
                runOnUiThread(() -> {
                    if (!showingDownloadManagement || status.getParent() == null) return;
                    progress.setVisibility(View.GONE);
                    update.setEnabled(true);
                    update.setAlpha(1.0f);
                    update.setText(t("Pull y recrear"));
                    status.setText(t("No se pudo iniciar la actualización: ") + detail);
                });
            }
        });
    }

    void pollServerUpdate(TextView status, ProgressBar progress, Button update) {
        if (!showingDownloadManagement || status.getParent() == null) return;
        io.execute(() -> {
            try {
                JSONObject state = getJson("/api/v1/admin/server-update");
                runOnUiThread(() -> {
                    if (!showingDownloadManagement || status.getParent() == null) return;
                    boolean active = applyServerUpdateState(state, status, progress, update);
                    if (active) scheduleServerUpdatePoll(status, progress, update);
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (!showingDownloadManagement || status.getParent() == null) return;
                    status.setText(t("El servidor se está reiniciando; esperando respuesta…")
                            + "\n" + (error.getMessage() == null ? "" : error.getMessage()));
                    scheduleServerUpdatePoll(status, progress, update);
                });
            }
        });
    }

    void scheduleServerUpdatePoll(TextView status, ProgressBar progress, Button update) {
        if (serverUpdatePollTask != null) nasDownloadHandler.removeCallbacks(serverUpdatePollTask);
        serverUpdatePollTask = () -> {
            serverUpdatePollTask = null;
            pollServerUpdate(status, progress, update);
        };
        nasDownloadHandler.postDelayed(serverUpdatePollTask, 2500L);
    }

    void buildNasDownloadControls(LinearLayout slot, JSONObject state, String loadError) {
        if (slot == null || !showingAdmin || slot.getParent() == null) return;
        slot.removeAllViews();
        slot.setVisibility(View.VISIBLE);
        LinearLayout card = settingsCard();
        slot.addView(card, new LinearLayout.LayoutParams(-1, d(190)));
        card.addView(label(t("Descarga desde Telegram"), 15, Color.WHITE, true));
        ProgressBar progress = new ProgressBar(this);
        progress.setIndeterminate(true);
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(-1, d(4));
        progressParams.topMargin = d(14);
        card.addView(progress, progressParams);
        TextView status = label(t(loadError.isEmpty() ? "Listo para descargar." : "Descarga/script no disponible."),
                11, MUTED, false);
        status.setTag("nas-download-status");
        status.setMaxLines(2);
        status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(-1, 0, 1);
        card.addView(status, statusParams);
        TextView percentLabel = label("", 20, RED, true);
        percentLabel.setTag("nas-download-percent");
        percentLabel.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        percentLabel.setVisibility(View.GONE);
        card.addView(percentLabel, new LinearLayout.LayoutParams(-1, d(28)));
        Button start = actionButton(t("Iniciar descarga"), true);
        start.setTag("nas-download-start");
        LinearLayout.LayoutParams startParams = new LinearLayout.LayoutParams(-1, d(46));
        startParams.topMargin = d(12);
        card.addView(start, startParams);
        start.setOnClickListener(v -> startNasDownload(status, progress, start));

        if (state != null) {
            String jobId = state.optString("id", "");
            applyNasDownloadState(state, status, progress, start, false);
            pollNasDownload(jobId, status, progress, start);
        } else {
            progress.setVisibility(View.GONE);
            start.setEnabled(loadError.isEmpty());
            start.setAlpha(loadError.isEmpty() ? 1.0f : 0.38f);
            pollNasDownload("", status, progress, start);
        }
    }

    boolean applyNasDownloadState(JSONObject state, TextView status, ProgressBar progress,
                                  Button start, boolean notifyCompletion) {
        String stateName = state.optString("status", "idle");
        boolean active = "starting".equals(stateName) || "running".equals(stateName);
        double percent = downloadPercentFromState(state);
        progress.setVisibility(active ? View.VISIBLE : View.GONE);
        progress.setIndeterminate(active && percent < 0.0);
        if (percent >= 0.0) progress.setProgress((int) Math.round(percent));
        start.setEnabled(!active);
        start.setAlpha(active ? 0.38f : 1.0f);
        start.setText(t(active ? "Descarga en curso…" : "Iniciar descarga"));
        ViewGroup parent = status.getParent() instanceof ViewGroup
                ? (ViewGroup) status.getParent() : null;
        TextView percentLabel = parent == null ? null
                : parent.findViewWithTag("nas-download-percent");
        if (percentLabel != null) {
            percentLabel.setVisibility(active && percent >= 0.0 ? View.VISIBLE : View.GONE);
            if (active && percent >= 0.0)
                percentLabel.setText(String.format(java.util.Locale.US, "%.0f%%", percent));
        }
        if ("starting".equals(stateName)) status.setText(t("Iniciando descarga…"));
        else if ("running".equals(stateName)) {
            String currentFile = state.optString("current_file", "").trim();
            String output = state.optString("progress", "").trim();
            if (!currentFile.isEmpty()) {
                long bytes = state.optLong("current_bytes", 0);
                String size = bytes > 0 ? String.format(java.util.Locale.US, " · %.1f MB",
                        bytes / (1024.0 * 1024.0)) : "";
                status.setText(t("Descargando archivo: ") + currentFile + size);
            } else if ("incoming".equals(state.optString("source")))
                status.setText(t("Descarga detectada en Incoming…"));
            else status.setText(output.isEmpty() ? t("Descarga en curso…") : output);
        } else if ("completed".equals(stateName)) {
            String completedId = state.optString("id", "");
            if (notifyCompletion && !completedId.isEmpty()
                    && !completedId.equals(incomingRefreshDownloadId)) {
                incomingRefreshDownloadId = completedId;
                status.setText(t("Descarga finalizada; buscando vídeos en Incoming…"));
                refreshIncomingAfterDownload(status);
            } else status.setText(t("Descarga finalizada."));
        } else if ("failed".equals(stateName)) {
            String detail = state.optString("error", "");
            String output = state.optString("progress", "").trim();
            if (!output.isEmpty()) detail += (detail.isEmpty() ? "" : " · ") + output;
            status.setText(t("Descarga fallida: ") + detail);
        } else status.setText(t("Listo para descargar."));
        return active;
    }

    double downloadPercentFromState(JSONObject state) {
        double percent = state.optDouble("current_percent", -1.0);
        if (percent < 0.0) {
            long downloaded = state.optLong("downloaded_bytes", 0);
            long total = state.optLong("total_bytes", 0);
            if (downloaded > 0 && total > 0)
                percent = downloaded * 100.0 / total;
        }
        if (percent < 0.0) {
            Matcher match = Pattern.compile("(?<![\\d.])(\\d{1,3}(?:[.,]\\d+)?)\\s*%")
                    .matcher(state.optString("progress", ""));
            if (match.find()) {
                try { percent = Double.parseDouble(match.group(1).replace(',', '.')); }
                catch (NumberFormatException ignored) { percent = -1.0; }
            }
        }
        return Math.max(-1.0, Math.min(100.0, percent));
    }

    void startNasDownload(TextView status, ProgressBar progress, Button start) {
        invalidateCatalogDownloadStatus();
        start.setEnabled(false);
        start.setAlpha(0.38f);
        start.setText(t("Descarga en curso…"));
        setRequestDownloadButtonsEnabled(false);
        progress.setVisibility(View.VISIBLE);
        status.setText(t("Iniciando descarga…"));
        io.execute(() -> {
            try {
                JSONObject started = postJson("/api/v1/admin/incoming-download", new JSONObject());
                String jobId = started.optString("id", "");
                if (jobId.isEmpty()) throw new Exception("El servidor no devolvió el ID de descarga.");
                runOnUiThread(() -> pollNasDownload(jobId, status, progress, start));
            } catch (Exception e) {
                String message = e.getMessage() == null ? "" : e.getMessage();
                if (message.contains("409")) {
                    try {
                        JSONObject current = getJson("/api/v1/admin/incoming-download");
                        String jobId = current.optString("id", "");
                        if (!jobId.isEmpty()) {
                            runOnUiThread(() -> pollNasDownload(jobId, status, progress, start));
                            return;
                        }
                    } catch (Exception ignored) { }
                }
                runOnUiThread(() -> {
                    if (!showingAdmin || status.getParent() == null) return;
                    progress.setVisibility(View.GONE);
                    start.setEnabled(true);
                    start.setAlpha(1.0f);
                    start.setText(t("Iniciar descarga"));
                    setRequestDownloadButtonsEnabled(true);
                    status.setText(t("No se pudo iniciar la descarga: ") + message);
                });
            }
        });
    }

    void pollNasDownload(String jobId, TextView status, ProgressBar progress, Button start) {
        if (!showingAdmin || status.getParent() == null) return;
        io.execute(() -> {
            try {
                JSONObject state = getJson("/api/v1/admin/incoming-download");
                runOnUiThread(() -> {
                    if (!showingAdmin || status.getParent() == null) return;
                    applyNasDownloadState(state, status, progress, start, true);
                    refreshContentRequestDownloadIndicators(state);
                    if ("completed".equals(state.optString("status"))
                            && adminContentRequestsSlot != null) {
                        String completedDownloadId = state.optString("id", "");
                        if (!completedDownloadId.isEmpty()
                                && !completedDownloadId.equals(contentRequestsRefreshedDownloadId)) {
                            contentRequestsRefreshedDownloadId = completedDownloadId;
                            loadContentRequestControls(adminContentRequestsSlot);
                        }
                        if (!completedDownloadId.isEmpty()
                                && !completedDownloadId.equals(manualTelegramRefreshedDownloadId)
                                && adminManualTelegramDownloadsSlot != null) {
                            manualTelegramRefreshedDownloadId = completedDownloadId;
                            loadManualTelegramDownloadControls(adminManualTelegramDownloadsSlot);
                        }
                        if ("telegram-manual".equals(state.optString("source"))
                                && !completedDownloadId.isEmpty()
                                && !completedDownloadId.equals(manualSyncMonitoredDownloadId)) {
                            manualSyncMonitoredDownloadId = completedDownloadId;
                            monitorIncomingCatalogSync(
                                    state.optString("catalog_sync_job_id", ""),
                                    state.optString("catalog_sync_previous_job_id", ""),
                                    state.optBoolean("catalog_sync_queued"));
                        }
                    }
                    scheduleNasDownloadPoll(state.optString("id", ""), status, progress, start);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (!showingAdmin || status.getParent() == null) return;
                    status.setText(t("No se pudo consultar el estado") + ": " + e.getMessage());
                    scheduleNasDownloadPoll(jobId, status, progress, start);
                });
            }
        });
    }

    void scheduleNasDownloadPoll(String jobId, TextView status, ProgressBar progress, Button start) {
        if (nasDownloadPollTask != null) nasDownloadHandler.removeCallbacks(nasDownloadPollTask);
        nasDownloadPollTask = () -> {
            nasDownloadPollTask = null;
            pollNasDownload(jobId, status, progress, start);
        };
        nasDownloadHandler.postDelayed(nasDownloadPollTask, 2500);
    }

    void refreshIncomingAfterDownload(TextView status) {
        io.execute(() -> {
            try {
                JSONArray files = getArray("/api/v1/admin/incoming");
                incomingFilesCache = files;
                runOnUiThread(() -> {
                    if (!showingAdmin) return;
                    View rowsView = content == null ? null : content.findViewWithTag("incoming-rows");
                    if (rowsView instanceof LinearLayout)
                        renderIncomingVideos((LinearLayout) rowsView, files);
                    if (status.getParent() != null)
                        status.setText(t("Descarga finalizada; vídeos detectados en Incoming: ")
                                + files.length());
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (status.getParent() != null)
                        status.setText(t("Descarga finalizada; buscando vídeos en Incoming…"));
                });
            }
        });
    }

    void loadIncomingControls(LinearLayout slot) {
        if (slot == null || !showingAdmin) return;
        io.execute(() -> {
            try {
                JSONObject account = getJson("/api/v1/auth/me");
                if (!account.optBoolean("is_admin")) return;
                runOnUiThread(() -> buildIncomingControls(slot));
            } catch (Exception ignored) { }
        });
    }

    void buildIncomingControls(LinearLayout slot) {
        if (slot == null || !showingAdmin || slot.getParent() == null) return;
        slot.removeAllViews();
        slot.setVisibility(View.VISIBLE);
        LinearLayout card = settingsCard();
        slot.addView(card);
        card.addView(label(t("Gestión de Incoming"), 16, Color.WHITE, true));
        TextView hint = label(t("Detecta los vídeos de Incoming y edita su ruta de destino antes de moverlos."),
                12, MUTED, false);
        LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(-1, -2);
        hintParams.topMargin = d(5);
        card.addView(hint, hintParams);
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setTag("incoming-rows");
        LinearLayout.LayoutParams rowsParams = new LinearLayout.LayoutParams(-1, -2);
        rowsParams.topMargin = d(10);
        card.addView(rows, rowsParams);
        Button detect = actionButton(t("Detectar vídeos"), true);
        detect.setTag("incoming-detect");
        LinearLayout.LayoutParams detectParams = new LinearLayout.LayoutParams(-1, d(46));
        detectParams.topMargin = d(10);
        card.addView(detect, detectParams);
        detect.setOnClickListener(v -> detectIncomingVideos(rows, detect));
        JSONArray cachedFiles = incomingFilesCache;
        if (cachedFiles != null) renderIncomingVideos(rows, cachedFiles);
    }

    void prefetchIncomingVideosForAdmin() {
        if (!isAccountAdmin()) return;
        io.execute(() -> {
            try {
                JSONArray files = getArray("/api/v1/admin/incoming");
                incomingFilesCache = files;
                runOnUiThread(() -> {
                    if (!showingAdmin || content == null) return;
                    View rowsView = content.findViewWithTag("incoming-rows");
                    if (rowsView instanceof LinearLayout)
                        renderIncomingVideos((LinearLayout) rowsView, files);
                });
            } catch (Exception ignored) { }
        });
    }

    void detectIncomingVideos(LinearLayout rows, Button detect) {
        detect.setEnabled(false);
        detect.setText(t("Detectando vídeos…"));
        io.execute(() -> {
            try {
                JSONArray files = getArray("/api/v1/admin/incoming");
                incomingFilesCache = files;
                runOnUiThread(() -> {
                    if (!showingAdmin || rows.getParent() == null) return;
                    renderIncomingVideos(rows, files);
                    detect.setText(t("Detectar vídeos"));
                    detect.setEnabled(true);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    detect.setText(t("Detectar vídeos"));
                    detect.setEnabled(true);
                    Toast.makeText(this, t("No se pudieron detectar los vídeos: ") + e.getMessage(),
                            Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    void renderIncomingVideos(LinearLayout rows, JSONArray files) {
        if (rows == null || files == null) return;
        rows.removeAllViews();
        if (files.length() == 0) {
            rows.addView(label(t("No hay vídeos en Incoming."), 13, MUTED, false));
            return;
        }
        for (int i = 0; i < files.length(); i++) {
            JSONObject file = files.optJSONObject(i);
            if (file != null) addIncomingVideoRow(rows, file);
        }
    }

    void addIncomingVideoRow(LinearLayout rows, JSONObject file) {
        LinearLayout entry = settingsCard();
        LinearLayout.LayoutParams entryParams = new LinearLayout.LayoutParams(-1, -2);
        entryParams.bottomMargin = d(10);
        rows.addView(entry, entryParams);
        LinearLayout summary = new LinearLayout(this);
        summary.setGravity(Gravity.CENTER_VERTICAL);
        entry.addView(summary, new LinearLayout.LayoutParams(-1, -2));
        ImageView thumbnail = new ImageView(this);
        thumbnail.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumbnail.setBackground(round(PANEL, d(6)));
        LinearLayout.LayoutParams thumbnailParams = new LinearLayout.LayoutParams(d(54), d(78));
        thumbnailParams.rightMargin = d(10);
        summary.addView(thumbnail, thumbnailParams);
        loadImage(file.optString("poster_url", ""), thumbnail, false);
        LinearLayout summaryText = new LinearLayout(this);
        summaryText.setOrientation(LinearLayout.VERTICAL);
        summary.addView(summaryText, new LinearLayout.LayoutParams(0, -2, 1));
        TextView filename = labelRaw(file.optString("filename", ""), 15, Color.WHITE, true);
        filename.setMaxLines(2);
        summaryText.addView(filename);
        String kind = "series".equals(file.optString("library"))
                ? t("Serie") + " · " + t("Temporada") + " " + file.optInt("season_number")
                    + " · " + t("Capítulo") + " " + file.optInt("episode_number")
                : t("Película") + (file.isNull("year") ? "" : " · " + file.optString("year"));
        TextView info = label(kind + " · " + formatSize(file.optLong("size_bytes")), 12, MUTED, false);
        LinearLayout.LayoutParams infoParams = new LinearLayout.LayoutParams(-1, -2);
        infoParams.topMargin = d(4);
        summaryText.addView(info, infoParams);
        if (file.optBoolean("request_matched")) {
            TextView request = label(t("Petición previa asociada") + ": " + file.optString("title", ""),
                    12, 0xFF79E3B7, true);
            LinearLayout.LayoutParams requestParams = new LinearLayout.LayoutParams(-1, -2);
            requestParams.topMargin = d(4);
            summaryText.addView(request, requestParams);
        }
        EditText destination = settingsField(file.optString("destination_path", ""),
                t("Ruta definitiva"), true);
        destination.setTextSize(12);
        destination.setHorizontallyScrolling(true);
        LinearLayout destinationRow = new LinearLayout(this);
        destinationRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams destinationRowParams = new LinearLayout.LayoutParams(-1, d(44));
        destinationRowParams.topMargin = d(8);
        entry.addView(destinationRow, destinationRowParams);
        LinearLayout.LayoutParams destinationParams = new LinearLayout.LayoutParams(0, d(44), 1);
        destinationRow.addView(destination, destinationParams);
        FrameLayout generateSlot = new FrameLayout(this);
        LinearLayout.LayoutParams generateSlotParams = new LinearLayout.LayoutParams(d(50), d(44));
        generateSlotParams.leftMargin = d(8);
        destinationRow.addView(generateSlot, generateSlotParams);
        Button generate = actionButton(t("Generar"), true);
        generate.setText("➜");
        generate.setTextSize(19);
        generate.setContentDescription(t("Generar"));
        generateSlot.addView(generate, new FrameLayout.LayoutParams(-1, -1));
        ProgressBar loading = new ProgressBar(this, null, android.R.attr.progressBarStyleSmall);
        loading.setIndeterminate(true);
        loading.setIndeterminateTintList(ColorStateList.valueOf(Color.WHITE));
        loading.setContentDescription(t("Moviendo…"));
        FrameLayout.LayoutParams loadingParams = new FrameLayout.LayoutParams(d(26), d(26), Gravity.CENTER);
        generateSlot.addView(loading, loadingParams);
        loading.setVisibility(View.GONE);
        generate.setOnClickListener(v -> moveIncomingVideo(file, destination, generate, loading, rows));
    }

    void moveIncomingVideo(JSONObject file, EditText destination, Button generate,
                           ProgressBar loading, LinearLayout rows) {
        String fileId = file.optString("file_id", "");
        if (fileId.isEmpty()) return;
        JSONObject payload = new JSONObject();
        try { payload.put("destination_path", destination.getText().toString().trim()); }
        catch (JSONException ignored) { return; }
        generate.setEnabled(false);
        generate.setText("");
        loading.setVisibility(View.VISIBLE);
        loading.bringToFront();
        io.execute(() -> {
            try {
                JSONObject result = postJson("/api/v1/admin/incoming/" + enc(fileId) + "/generate", payload);
                runOnUiThread(() -> {
                    String syncJobId = result.optString("catalog_sync_job_id", "");
                    boolean syncQueued = result.optBoolean("catalog_sync_queued");
                    monitorIncomingCatalogSync(syncJobId,
                            result.optString("catalog_sync_previous_job_id", ""), syncQueued);
                    if (!showingAdmin) return;
                    String message = !syncJobId.isEmpty()
                            ? t("Fichero movido; sincronización del catálogo iniciada.")
                            : syncQueued
                                ? t("Fichero movido; sincronización del catálogo en cola.")
                                : t("Fichero movido; sincronización no disponible (configura TMDb).");
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                    Button detect = (Button) ((ViewGroup) rows.getParent()).findViewWithTag("incoming-detect");
                    if (detect != null) detectIncomingVideos(rows, detect);
                    else rows.removeView((View) generate.getParent());
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    generate.setEnabled(true);
                    generate.setText(t("Generar"));
                    loading.setVisibility(View.GONE);
                    Toast.makeText(this, t("No se pudo mover el fichero: ") + e.getMessage(),
                            Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    void loadContentRequestControls(LinearLayout slot) {
        slot.removeAllViews();
        slot.setVisibility(View.VISIBLE);
        LinearLayout loadingRow = new LinearLayout(this);
        loadingRow.setGravity(Gravity.CENTER_VERTICAL);
        loadingRow.setPadding(d(8), d(12), d(8), d(12));
        loadingRow.addView(new ProgressBar(this), new LinearLayout.LayoutParams(d(24), d(24)));
        TextView loadingLabel = label(t("Cargando solicitudes…"), 13, MUTED, false);
        LinearLayout.LayoutParams loadingLabelParams = new LinearLayout.LayoutParams(-2, -2);
        loadingLabelParams.leftMargin = d(10);
        loadingRow.addView(loadingLabel, loadingLabelParams);
        slot.addView(loadingRow);
        io.execute(() -> {
            try {
                JSONArray requests = getArray("/api/v1/admin/content-requests");
                JSONArray manualDownloads = new JSONArray();
                try { manualDownloads = getArray("/api/v1/admin/telegram-manual-downloads"); }
                catch (Exception ignored) { }
                JSONObject downloadState = null;
                try { downloadState = getJson("/api/v1/admin/incoming-download"); }
                catch (Exception ignored) { }
                JSONObject activeDownloadState = downloadState;
                JSONArray availableManualDownloads = manualDownloads;
                runOnUiThread(() -> {
                    if (!showingDownloadManagement || slot.getParent() == null) return;
                    slot.removeAllViews();
                    slot.setVisibility(View.VISIBLE);
                    LinearLayout card = settingsCard();
                    slot.addView(card);
                    int pending = 0;
                    for (int i = 0; i < requests.length(); i++) {
                        JSONObject request = requests.optJSONObject(i);
                        if (request != null && "pending".equals(request.optString("status"))) pending++;
                    }
                    card.addView(label(t("Solicitudes de contenido") + " · " + pending
                            + " " + t("pendientes"), 16, Color.WHITE, true));
                    if (requests.length() == 0) {
                        TextView empty = label(t("No hay solicitudes de contenido."), 13, MUTED, false);
                        empty.setPadding(0, d(8), 0, 0);
                        card.addView(empty);
                        return;
                    }
                    for (int i = 0; i < requests.length(); i++) {
                        JSONObject request = requests.optJSONObject(i);
                        if (request == null) continue;
                        LinearLayout row = new LinearLayout(this);
                        row.setGravity(Gravity.TOP);
                        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
                        rowParams.topMargin = d(14);
                        card.addView(row, rowParams);
                        ImageView poster = new ImageView(this);
                        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
                        poster.setBackground(round(PANEL, d(7)));
                        row.addView(poster, new LinearLayout.LayoutParams(d(68), d(100)));
                        loadContentRequestPoster(request, poster);
                        LinearLayout detailsColumn = new LinearLayout(this);
                        detailsColumn.setOrientation(LinearLayout.VERTICAL);
                        LinearLayout.LayoutParams detailsColumnParams = new LinearLayout.LayoutParams(0, -2, 1);
                        detailsColumnParams.leftMargin = d(10);
                        row.addView(detailsColumn, detailsColumnParams);
                        TextView title = labelRaw(request.optString("title", ""), 16, Color.WHITE, true);
                        detailsColumn.addView(title);
                        String typeLabel;
                        boolean isEuskalRequest = "euskal_encodings".equals(request.optString("source"));
                        if (isEuskalRequest) {
                            typeLabel = "Euskal Encodings · " + t("Película");
                        } else if ("remaining_seasons".equals(request.optString("request_type"))) {
                            typeLabel = t("Temporadas restantes");
                            JSONObject details = request.optJSONObject("details");
                            JSONArray missing = details == null ? null : details.optJSONArray("missing_seasons");
                            int requestedSeason = request.optInt("season_number");
                            boolean requestingWholeSeason = false;
                            if (requestedSeason > 0 && missing != null) {
                                for (int j = 0; j < missing.length(); j++)
                                    if (missing.optInt(j) == requestedSeason) requestingWholeSeason = true;
                            }
                            if (requestingWholeSeason) {
                                typeLabel = t("Temporada") + " "
                                        + String.format(java.util.Locale.ROOT, "%02d", requestedSeason)
                                        + " · " + t("temporada completa");
                            } else if (requestedSeason > 0) {
                                typeLabel = t("Temporada") + " "
                                        + String.format(java.util.Locale.ROOT, "%02d", requestedSeason);
                                if (details != null && details.optInt("missing_episode_count") > 0)
                                    typeLabel += " · " + details.optInt("missing_episode_count") + " "
                                            + t("capítulos");
                            } else if (missing != null && missing.length() > 0) {
                                ArrayList<String> numbers = new ArrayList<>();
                                for (int j = 0; j < missing.length(); j++) numbers.add("T" + missing.optInt(j));
                                typeLabel += " · " + t("Faltan") + " " + android.text.TextUtils.join(", ", numbers);
                            } else if (details != null && details.optInt("missing_episode_count") > 0) {
                                typeLabel += " · " + details.optInt("missing_episode_count") + " "
                                        + t("capítulos");
                            }
                        } else {
                            typeLabel = "movie".equals(request.optString("content_type"))
                                    ? t("Película") : t("Serie");
                            int season = request.optInt("season_number");
                            if (season > 0) typeLabel += " · " + t("Temporada") + " " + season;
                        }
                        String year = request.isNull("year") ? "" : request.optString("year");
                        if (!year.isEmpty()) typeLabel += " · " + year;
                        typeLabel += " · " + t("Solicitó") + ": " + request.optString("requester_name", "");
                        String requestStatus = request.optString("status");
                        typeLabel += " · " + ("approved".equals(requestStatus)
                                ? t("Validada") : ("sending".equals(requestStatus)
                                ? (isEuskalRequest ? t("Validando…") : t("Enviando a Telegram…"))
                                : t("Pendiente")));
                        TextView info = label(typeLabel, 12, MUTED, false);
                        LinearLayout.LayoutParams infoParams = new LinearLayout.LayoutParams(-1, -2);
                        infoParams.topMargin = d(4);
                        detailsColumn.addView(info, infoParams);
                        JSONArray telegramDownloads = request.optJSONArray("telegram_downloads");
                        boolean hasTelegramDownloads = telegramDownloads != null
                                && telegramDownloads.length() > 0;
                        boolean isSeriesRequest = "tv".equals(request.optString("content_type"));
                        if (hasTelegramDownloads && isSeriesRequest) {
                            LinearLayout episodesHeader = new LinearLayout(this);
                            episodesHeader.setGravity(Gravity.CENTER_VERTICAL);
                            LinearLayout.LayoutParams episodesHeaderParams =
                                    new LinearLayout.LayoutParams(-1, -2);
                            episodesHeaderParams.topMargin = d(6);
                            detailsColumn.addView(episodesHeader, episodesHeaderParams);
                            TextView episodesLabel = label(t("Capítulos disponibles") + " · "
                                    + telegramDownloads.length(), 12, MUTED, true);
                            episodesHeader.addView(episodesLabel,
                                    new LinearLayout.LayoutParams(0, -2, 1));
                            LinearLayout episodesPanel = new LinearLayout(this);
                            episodesPanel.setOrientation(LinearLayout.VERTICAL);
                            episodesPanel.setVisibility(View.GONE);
                            episodesPanel.setTag("request-download-episodes-panel:"
                                    + request.optString("id", ""));
                            LinearLayout.LayoutParams episodesPanelParams =
                                    new LinearLayout.LayoutParams(-1, -2);
                            episodesPanelParams.topMargin = d(4);
                            detailsColumn.addView(episodesPanel, episodesPanelParams);
                            int lastSeasonHeader = -1;
                            for (int j = 0; j < telegramDownloads.length(); j++) {
                                JSONObject candidate = telegramDownloads.optJSONObject(j);
                                if (candidate == null) continue;
                                int candidateSeason = candidate.optInt("season_number");
                                if (candidateSeason > 0 && candidateSeason != lastSeasonHeader) {
                                    lastSeasonHeader = candidateSeason;
                                    int seasonCount = 0;
                                    for (int k = 0; k < telegramDownloads.length(); k++) {
                                        JSONObject other = telegramDownloads.optJSONObject(k);
                                        if (other != null && other.optInt("season_number") == candidateSeason)
                                            seasonCount++;
                                    }
                                    TextView seasonHeader = label(t("Temporada") + " " + candidateSeason
                                            + " · " + seasonCount, 12, Color.WHITE, true);
                                    seasonHeader.setPadding(d(4), d(8), 0, d(2));
                                    episodesPanel.addView(seasonHeader);
                                }
                                LinearLayout episodeRow = new LinearLayout(this);
                                episodeRow.setGravity(Gravity.CENTER_VERTICAL);
                                episodeRow.setPadding(d(8), d(3), d(4), d(3));
                                episodeRow.setBackground(round(0x6622252C, d(6)));
                                int messageId = candidate.optInt("message_id");
                                episodeRow.setTag("request-download-episode:" + messageId);
                                LinearLayout.LayoutParams episodeRowParams =
                                        new LinearLayout.LayoutParams(-1, -2);
                                episodeRowParams.topMargin = d(3);
                                episodesPanel.addView(episodeRow, episodeRowParams);
                                String filename = candidate.optString("filename", "");
                                int season = candidate.optInt("season_number");
                                int episode = candidate.optInt("episode_number");
                                String episodeLabel = season > 0 && episode > 0
                                        ? String.format(java.util.Locale.ROOT, "S%02dE%02d · ", season, episode)
                                        : "";
                                TextView episodeName = labelRaw(episodeLabel + filename, 12,
                                        Color.WHITE, false);
                                episodeName.setMaxLines(2);
                                episodeName.setEllipsize(android.text.TextUtils.TruncateAt.END);
                                LinearLayout episodeInfo = new LinearLayout(this);
                                episodeInfo.setOrientation(LinearLayout.VERTICAL);
                                episodeRow.addView(episodeInfo,
                                        new LinearLayout.LayoutParams(0, -2, 1));
                                episodeInfo.addView(episodeName);
                                LinearLayout episodeProgressRow = new LinearLayout(this);
                                episodeProgressRow.setGravity(Gravity.CENTER_VERTICAL);
                                episodeProgressRow.setVisibility(View.GONE);
                                episodeProgressRow.setTag("request-download-progress-row:" + messageId);
                                LinearLayout.LayoutParams episodeProgressRowParams =
                                        new LinearLayout.LayoutParams(-1, d(16));
                                episodeProgressRowParams.topMargin = d(3);
                                episodeInfo.addView(episodeProgressRow, episodeProgressRowParams);
                                ProgressBar episodeProgress = new ProgressBar(this, null,
                                        android.R.attr.progressBarStyleHorizontal);
                                episodeProgress.setMax(100);
                                episodeProgress.setProgressTintList(
                                        android.content.res.ColorStateList.valueOf(Color.WHITE));
                                episodeProgress.setProgressBackgroundTintList(
                                        android.content.res.ColorStateList.valueOf(0x66FFFFFF));
                                episodeProgress.setTag("request-download-progress:" + messageId);
                                episodeProgressRow.addView(episodeProgress,
                                        new LinearLayout.LayoutParams(0, d(6), 1));
                                TextView episodePercent = label("", 10, Color.WHITE, true);
                                episodePercent.setTag("request-download-percent:" + messageId);
                                episodePercent.setPadding(d(6), 0, d(2), 0);
                                episodeProgressRow.addView(episodePercent,
                                        new LinearLayout.LayoutParams(-2, -2));
                                Button episodeDownload = iconActionButton(
                                        R.drawable.ic_request_download, "Descarga capítulo", false, 22, false);
                                episodeDownload.setTag("request-download-button:episode:" + messageId);
                                LinearLayout.LayoutParams episodeDownloadParams =
                                        new LinearLayout.LayoutParams(d(44), d(40));
                                episodeDownloadParams.leftMargin = d(5);
                                episodeRow.addView(episodeDownload, episodeDownloadParams);
                                episodeDownload.setOnClickListener(v ->
                                        startContentRequestDownload(request, candidate, episodeDownload));
                            }
                            Button expandEpisodes = iconActionButton(
                                    R.drawable.ic_expand_more, "Expandir capítulos", false, 34, true);
                            expandEpisodes.setTag("request-download-expander:"
                                    + request.optString("id", ""));
                            episodesHeader.addView(expandEpisodes,
                                    new LinearLayout.LayoutParams(d(48), d(48)));
                            expandEpisodes.setOnClickListener(v -> {
                                boolean expanded = episodesPanel.getVisibility() != View.VISIBLE;
                                episodesPanel.setVisibility(expanded ? View.VISIBLE : View.GONE);
                                setCenteredActionIcon(expandEpisodes, expanded
                                        ? R.drawable.ic_expand_less : R.drawable.ic_expand_more, 34);
                                expandEpisodes.setContentDescription(t(expanded
                                        ? "Contraer capítulos" : "Expandir capítulos"));
                            });
                        }
                        if (hasTelegramDownloads && !isSeriesRequest) {
                            for (int j = 0; j < telegramDownloads.length(); j++) {
                                JSONObject candidate = telegramDownloads.optJSONObject(j);
                                if (candidate != null)
                                    addRequestDownloadProgressRow(detailsColumn,
                                            candidate.optInt("message_id"));
                            }
                        }
                        LinearLayout actions = new LinearLayout(this);
                        actions.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
                        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(-1, -2);
                        actionsParams.topMargin = d(7);
                        detailsColumn.addView(actions, actionsParams);
                        if (hasTelegramDownloads && !isSeriesRequest) {
                            Button download = iconActionButton(
                                    R.drawable.ic_request_download, "Descargar", false, 22, false);
                            int downloadMessageId = telegramDownloads.optJSONObject(0) == null ? 0
                                    : telegramDownloads.optJSONObject(0).optInt("message_id");
                            download.setTag("request-download-button:movie:" + downloadMessageId);
                            LinearLayout.LayoutParams downloadParams =
                                    new LinearLayout.LayoutParams(d(44), d(40));
                            downloadParams.rightMargin = d(8);
                            actions.addView(download, downloadParams);
                            download.setOnClickListener(v -> {
                                if (telegramDownloads.length() == 1) {
                                    startContentRequestDownload(request, telegramDownloads.optJSONObject(0), download);
                                    return;
                                }
                                String[] choices = new String[telegramDownloads.length()];
                                for (int j = 0; j < telegramDownloads.length(); j++) {
                                    JSONObject candidate = telegramDownloads.optJSONObject(j);
                                    String filename = candidate == null ? "" : candidate.optString("filename", "");
                                    int season = candidate == null ? 0 : candidate.optInt("season_number");
                                    int episode = candidate == null ? 0 : candidate.optInt("episode_number");
                                    String episodeLabel = season > 0 && episode > 0
                                            ? String.format(java.util.Locale.ROOT, " · S%02dE%02d", season, episode)
                                            : "";
                                    choices[j] = filename + episodeLabel;
                                }
                                new AlertDialog.Builder(this).setTitle(t("Selecciona el archivo"))
                                        .setItems(choices, (dialog, which) -> startContentRequestDownload(
                                                request, telegramDownloads.optJSONObject(which), download))
                                        .setNegativeButton(t("Cancelar"), null).show();
                            });
                        } else if (!isSeriesRequest && !isEuskalRequest
                                && hasManualCandidateForRequest(availableManualDownloads, request)) {
                            Button manualDownload = iconActionButton(
                                    R.drawable.ic_request_download, "Elegir de Telegram", false, 22, false);
                            manualDownload.setTag("request-manual-picker:" + request.optString("id", ""));
                            LinearLayout.LayoutParams manualDownloadParams =
                                    new LinearLayout.LayoutParams(d(44), d(40));
                            manualDownloadParams.rightMargin = d(8);
                            actions.addView(manualDownload, manualDownloadParams);
                            manualDownload.setOnClickListener(v ->
                                    chooseManualTelegramCandidate(request, manualDownload, detailsColumn));
                        }
                        if (isEuskalRequest) {
                            Button openForum = iconActionButton(
                                    R.drawable.ic_euskal_encodings, "Ir al detalle", false, 22, false);
                            android.graphics.drawable.Drawable openForumBackground = openForum.getBackground();
                            if (openForumBackground instanceof android.graphics.drawable.LayerDrawable) {
                                ((android.graphics.drawable.LayerDrawable) openForumBackground)
                                        .setDrawable(0, round(0xFFE7E9EC, d(8)));
                            }
                            LinearLayout.LayoutParams openForumParams =
                                    new LinearLayout.LayoutParams(d(44), d(40));
                            actions.addView(openForum, openForumParams);
                            openForum.setOnClickListener(v -> {
                                String url = request.optString("source_url", "");
                                if (url.isEmpty()) return;
                                try {
                                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                                } catch (Exception e) {
                                    Toast.makeText(this, t("No se pudo abrir el tema de Euskal Encodings."),
                                            Toast.LENGTH_LONG).show();
                                }
                            });
                        }
                        if ("pending".equals(requestStatus) && !isEuskalRequest) {
                            Button approve = iconActionButton(
                                    R.drawable.ic_request_approve, "Validar", true, 22, false);
                            actions.addView(approve, new LinearLayout.LayoutParams(d(44), d(40)));
                            approve.setOnClickListener(v -> updateContentRequest(
                                    request.optString("id"), "approve", approve, slot));
                        } else if ("approved".equals(requestStatus) && !isEuskalRequest) {
                            Button resend = iconActionButton(
                                    R.drawable.ic_request_resend, "Reenviar a Telegram", true, 22, false);
                            actions.addView(resend, new LinearLayout.LayoutParams(d(44), d(40)));
                            resend.setOnClickListener(v -> updateContentRequest(
                                    request.optString("id"), "resend", resend, slot));
                        }
                        Button delete = iconActionButton(
                                R.drawable.ic_request_delete, "Borrar", false, 22, false);
                        LinearLayout.LayoutParams deleteParams = new LinearLayout.LayoutParams(d(44), d(40));
                        deleteParams.leftMargin = d(8);
                        actions.addView(delete, deleteParams);
                        delete.setOnClickListener(v -> new AlertDialog.Builder(this)
                                .setTitle(t("Borrar solicitud"))
                                .setMessage(t("¿Borrar la solicitud de ") + request.optString("title", "") + "?")
                                .setNegativeButton(t("Cancelar"), null)
                                .setPositiveButton(t("Borrar"), (dialog, which) ->
                                        updateContentRequest(request.optString("id"), "delete", delete, slot))
                                .show());
                    }
                    refreshContentRequestDownloadIndicators(activeDownloadState);
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (!showingDownloadManagement || slot.getParent() == null) return;
                    slot.removeAllViews();
                    TextView failure = label(t("No se pudieron cargar las solicitudes."),
                            13, MUTED, false);
                    failure.setPadding(d(8), d(12), d(8), d(12));
                    slot.addView(failure);
                });
            }
        });
    }

    void refreshContentRequestDownloadIndicators(JSONObject state) {
        if (state == null) return;
        String downloadStatus = state.optString("status", "idle");
        boolean active = "starting".equals(downloadStatus) || "running".equals(downloadStatus);
        int currentMessageId = state.optInt("current_message_id", 0);
        double percent = downloadPercentFromState(state);
        if (adminContentRequestsSlot != null)
            updateContentRequestDownloadIndicators(adminContentRequestsSlot, active,
                    currentMessageId, percent);
        if (adminManualTelegramDownloadsSlot != null
                && !"content-request".equals(state.optString("source")))
            updateContentRequestDownloadIndicators(adminManualTelegramDownloadsSlot, active,
                    currentMessageId, percent);
        if (active) scheduleIncomingDownloadStatusPoll(1000L);
        else if (isDownloadManagementVisible()) {
            if ("completed".equals(downloadStatus)) refreshCompletedDownloadLists(state);
            scheduleIncomingDownloadStatusPoll(60000L);
        }
    }

    boolean isDownloadManagementVisible() {
        return activityResumed && showingAdmin && showingDownloadManagement
                && content != null && !isFinishing();
    }

    void scheduleIncomingDownloadStatusPoll(long delayMs) {
        if (!isDownloadManagementVisible()) return;
        if (incomingDownloadStatusTask != null)
            incomingDownloadStatusHandler.removeCallbacks(incomingDownloadStatusTask);
        incomingDownloadStatusTask = () -> {
            incomingDownloadStatusTask = null;
            pollIncomingDownloadStatus();
        };
        incomingDownloadStatusHandler.postDelayed(incomingDownloadStatusTask, delayMs);
    }

    void stopIncomingDownloadStatusPolling() {
        if (incomingDownloadStatusTask != null)
            incomingDownloadStatusHandler.removeCallbacks(incomingDownloadStatusTask);
        incomingDownloadStatusTask = null;
    }

    void pollIncomingDownloadStatus() {
        if (!isDownloadManagementVisible() || incomingDownloadStatusRequestRunning) return;
        incomingDownloadStatusRequestRunning = true;
        io.execute(() -> {
            JSONObject state = null;
            try { state = getJson("/api/v1/admin/incoming-download"); }
            catch (Exception ignored) { }
            JSONObject result = state;
            runOnUiThread(() -> {
                incomingDownloadStatusRequestRunning = false;
                if (!isDownloadManagementVisible()) return;
                if (result == null) {
                    scheduleIncomingDownloadStatusPoll(5000L);
                    return;
                }
                refreshContentRequestDownloadIndicators(result);
            });
        });
    }

    void refreshCompletedDownloadLists(JSONObject state) {
        String downloadId = state.optString("id", "");
        if (downloadId.isEmpty() || downloadId.equals(incomingStatusRefreshedDownloadId)) return;
        incomingStatusRefreshedDownloadId = downloadId;
        if (adminContentRequestsSlot != null)
            loadContentRequestControls(adminContentRequestsSlot);
        if (adminManualTelegramDownloadsSlot != null)
            loadManualTelegramDownloadControls(adminManualTelegramDownloadsSlot);
        if ("telegram-manual".equals(state.optString("source"))) {
            monitorIncomingCatalogSync(state.optString("catalog_sync_job_id", ""),
                    state.optString("catalog_sync_previous_job_id", ""),
                    state.optBoolean("catalog_sync_queued"));
        }
    }

    void loadManualTelegramDownloadControls(LinearLayout slot) {
        if (slot == null) return;
        slot.removeAllViews();
        slot.setVisibility(View.VISIBLE);
        LinearLayout loading = new LinearLayout(this);
        loading.setGravity(Gravity.CENTER_VERTICAL);
        loading.setPadding(d(8), d(12), d(8), d(12));
        loading.addView(new ProgressBar(this), new LinearLayout.LayoutParams(d(24), d(24)));
        TextView loadingText = label(t("Cargando descargas manuales…"), 13, MUTED, false);
        LinearLayout.LayoutParams loadingTextParams = new LinearLayout.LayoutParams(-2, -2);
        loadingTextParams.leftMargin = d(10);
        loading.addView(loadingText, loadingTextParams);
        slot.addView(loading);
        io.execute(() -> {
            try {
                JSONArray items = getArray("/api/v1/admin/telegram-manual-downloads");
                JSONObject state = null;
                try { state = getJson("/api/v1/admin/incoming-download"); }
                catch (Exception ignored) { }
                JSONObject activeState = state;
                runOnUiThread(() -> {
                    if (!showingAdmin || slot.getParent() == null) return;
                    slot.removeAllViews();
                    slot.setVisibility(View.VISIBLE);
                    LinearLayout card = settingsCard();
                    slot.addView(card);
                    card.addView(label(t("Descargas manuales de Telegram") + " · "
                            + items.length(), 16, Color.WHITE, true));
                    if (items.length() == 0) {
                        TextView empty = label(t("No hay vídeos manuales disponibles."), 13, MUTED, false);
                        empty.setPadding(0, d(8), 0, 0);
                        card.addView(empty);
                        refreshContentRequestDownloadIndicators(activeState);
                        return;
                    }
                    // Lista con scroll propio (hasta 90 vídeos) sin alargar toda la pantalla.
                    ScrollView listScroll = new ScrollView(this);
                    listScroll.setVerticalScrollBarEnabled(true);
                    listScroll.setScrollbarFadingEnabled(false);
                    listScroll.setNestedScrollingEnabled(true);
                    LinearLayout listBox = new LinearLayout(this);
                    listBox.setOrientation(LinearLayout.VERTICAL);
                    listScroll.addView(listBox, new ViewGroup.LayoutParams(-1, -2));
                    listScroll.setOnTouchListener((v, event) -> {
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                        return false;
                    });
                    int maxListHeight = Math.min(d(420),
                            getResources().getDisplayMetrics().heightPixels * 6 / 10);
                    card.addView(listScroll, new LinearLayout.LayoutParams(-1, maxListHeight));
                    for (int i = 0; i < items.length(); i++) {
                        JSONObject item = items.optJSONObject(i);
                        if (item != null) addManualTelegramRow(listBox, item);
                    }
                    refreshContentRequestDownloadIndicators(activeState);
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (!showingAdmin || slot.getParent() == null) return;
                    slot.removeAllViews();
                    slot.addView(label(t("No se pudieron cargar las descargas manuales."),
                            13, MUTED, false));
                });
            }
        });
    }

    void addManualTelegramRow(LinearLayout card, JSONObject candidate) {
        int messageId = candidate.optInt("message_id");
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(d(8), d(5), d(4), d(5));
        row.setBackground(round(0x6622252C, d(6)));
        row.setTag("request-download-episode:" + messageId);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
        rowParams.topMargin = d(7);
        card.addView(row, rowParams);
        LinearLayout itemInfo = new LinearLayout(this);
        itemInfo.setOrientation(LinearLayout.VERTICAL);
        row.addView(itemInfo, new LinearLayout.LayoutParams(0, -2, 1));
        String fileName = candidate.optString("filename", "").trim();
        String displayTitle = fileName.isEmpty()
                ? candidate.optString("title", "") : fileName;
        TextView name = labelRaw(displayTitle, 13, Color.WHITE, false);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        itemInfo.addView(name);
        String descriptionText = candidate.optString("description", "").trim();
        if (!descriptionText.isEmpty() && !descriptionText.equals(displayTitle)) {
            TextView description = labelRaw(descriptionText, 11, MUTED, false);
            description.setMaxLines(2);
            description.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams descriptionParams = new LinearLayout.LayoutParams(-1, -2);
            descriptionParams.topMargin = d(2);
            itemInfo.addView(description, descriptionParams);
        }
        LinearLayout progressRow = new LinearLayout(this);
        progressRow.setGravity(Gravity.CENTER_VERTICAL);
        progressRow.setVisibility(View.GONE);
        progressRow.setTag("request-download-progress-row:" + messageId);
        LinearLayout.LayoutParams progressRowParams = new LinearLayout.LayoutParams(-1, d(14));
        progressRowParams.topMargin = d(3);
        itemInfo.addView(progressRow, progressRowParams);
        ProgressBar progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        progress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x66FFFFFF));
        progress.setTag("request-download-progress:" + messageId);
        progressRow.addView(progress, new LinearLayout.LayoutParams(0, d(6), 1));
        TextView percent = label("", 10, Color.WHITE, true);
        percent.setTag("request-download-percent:" + messageId);
        percent.setPadding(d(6), 0, d(2), 0);
        progressRow.addView(percent, new LinearLayout.LayoutParams(-2, -2));
        Button download = iconActionButton(R.drawable.ic_request_download,
                "Descargar", false, 22, false);
        download.setTag("request-download-button:movie:" + messageId);
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(d(44), d(40));
        buttonParams.leftMargin = d(5);
        row.addView(download, buttonParams);
        download.setOnClickListener(v -> startManualTelegramDownload(candidate, download));
    }

    void chooseManualTelegramCandidate(JSONObject request, Button button, LinearLayout detailsColumn) {
        if (request == null || button == null) return;
        CharSequence initialText = button.getText();
        CharSequence initialDescription = button.getContentDescription();
        button.setEnabled(false);
        button.setText("");
        button.setContentDescription(t("Cargando descargas manuales…"));
        io.execute(() -> {
            try {
                JSONArray items = getArray("/api/v1/admin/telegram-manual-downloads");
                ArrayList<JSONObject> candidates = new ArrayList<>();
                for (int i = 0; i < items.length(); i++) {
                    JSONObject item = items.optJSONObject(i);
                    if (item != null && item.optInt("season_number") == 0
                            && isManualTelegramMatch(item, request))
                        candidates.add(item);
                }
                Collections.sort(candidates, (left, right) -> Integer.compare(
                        manualTelegramMatchScore(right, request),
                        manualTelegramMatchScore(left, request)));
                runOnUiThread(() -> {
                    button.setEnabled(true);
                    button.setText(initialText);
                    button.setContentDescription(initialDescription);
                    if (candidates.isEmpty()) {
                        Toast.makeText(this, t("No hay vídeos coincidentes disponibles en Saved Messages."),
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    if (candidates.size() == 1) {
                        JSONObject candidate = candidates.get(0);
                        startSelectedRequestTelegramDownload(request, candidate, button, detailsColumn);
                        return;
                    }
                    String[] labels = new String[candidates.size()];
                    for (int i = 0; i < candidates.size(); i++) {
                        JSONObject candidate = candidates.get(i);
                        String filename = candidate.optString("filename", "").trim();
                        String title = candidate.optString("title", "").trim();
                        labels[i] = filename.isEmpty() ? title : filename;
                        String description = candidate.optString("description", "").trim();
                        if (!description.isEmpty() && !description.equals(labels[i]))
                            labels[i] += "\n" + description;
                    }
                    AlertDialog picker = new AlertDialog.Builder(this)
                            .setTitle(t("Selecciona un vídeo de Saved Messages"))
                            .setItems(labels, (dialog, which) -> {
                                JSONObject candidate = candidates.get(which);
                                startSelectedRequestTelegramDownload(
                                        request, candidate, button, detailsColumn);
                            })
                            .setNegativeButton(t("Cancelar"), (dialog, which) -> {
                                button.setEnabled(true);
                                button.setText(initialText);
                                button.setContentDescription(initialDescription);
                            }).create();
                    picker.setOnCancelListener(dialog -> {
                        button.setEnabled(true);
                        button.setText(initialText);
                        button.setContentDescription(initialDescription);
                    });
                    picker.show();
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    button.setEnabled(true);
                    button.setText(initialText);
                    button.setContentDescription(initialDescription);
                    Toast.makeText(this, t("No se pudieron cargar las descargas manuales."),
                            Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    void startSelectedRequestTelegramDownload(JSONObject request, JSONObject candidate,
                                              Button button, LinearLayout detailsColumn) {
        int messageId = candidate == null ? 0 : candidate.optInt("message_id");
        if (messageId <= 0) return;
        button.setTag("request-download-button:movie:" + messageId);
        addRequestDownloadProgressRow(detailsColumn, messageId);
        View progressRow = detailsColumn.findViewWithTag("request-download-progress-row:" + messageId);
        View progressView = detailsColumn.findViewWithTag("request-download-progress:" + messageId);
        View percentView = detailsColumn.findViewWithTag("request-download-percent:" + messageId);
        if (progressRow != null) progressRow.setVisibility(View.VISIBLE);
        if (progressView instanceof ProgressBar) ((ProgressBar) progressView).setIndeterminate(true);
        if (percentView instanceof TextView) ((TextView) percentView).setText("…");
        startContentRequestDownload(request, candidate, button, true);
    }

    int manualTelegramMatchScore(JSONObject candidate, JSONObject request) {
        JSONObject details = request.optJSONObject("details");
        ArrayList<String> titles = new ArrayList<>();
        String title = request.optString("title", "").trim();
        String originalTitle = details == null ? "" : details.optString("original_title", "").trim();
        if (!title.isEmpty()) titles.add(title);
        if (!originalTitle.isEmpty() && !originalTitle.equalsIgnoreCase(title)) titles.add(originalTitle);
        String candidateText = candidate.optString("filename", "") + " "
                + candidate.optString("title", "") + " " + candidate.optString("description", "");
        String candidatePhrase = normalizedDownloadPhrase(candidateText);
        String[] candidateWords = candidatePhrase.split(" ");
        Set<String> candidateTokens = new HashSet<>(Arrays.asList(candidateWords));
        int bestScore = 0;
        Set<String> ignored = new HashSet<>(Arrays.asList(
                "a", "al", "and", "de", "del", "el", "la", "las", "los", "of", "the", "y"));
        for (String value : titles) {
            String phrase = normalizedDownloadPhrase(value);
            if (phrase.isEmpty()) continue;
            if (candidatePhrase.contains(phrase)) bestScore = Math.max(bestScore, 1000 + phrase.length());
            ArrayList<String> tokens = new ArrayList<>();
            for (String token : phrase.split(" "))
                if (token.length() > 1 && !ignored.contains(token)) tokens.add(token);
            if (tokens.isEmpty()) continue;
            int matches = 0;
            for (String token : tokens) if (candidateTokens.contains(token)) matches++;
            if (matches > 0) bestScore = Math.max(bestScore, matches * 100 / tokens.size());
        }
        return bestScore;
    }

    boolean hasManualCandidateForRequest(JSONArray candidates, JSONObject request) {
        if (candidates == null || request == null) return false;
        for (int i = 0; i < candidates.length(); i++) {
            JSONObject candidate = candidates.optJSONObject(i);
            if (candidate != null && candidate.optInt("season_number") == 0
                    && isManualTelegramMatch(candidate, request)) return true;
        }
        return false;
    }

    boolean isManualTelegramMatch(JSONObject candidate, JSONObject request) {
        int score = manualTelegramMatchScore(candidate, request);
        return score >= 75 || score >= 1000;
    }

    void startManualTelegramDownload(JSONObject candidate, Button button) {
        if (candidate == null || button == null) return;
        int messageId = candidate.optInt("message_id");
        if (messageId <= 0) return;
        invalidateCatalogDownloadStatus();
        boolean episode = candidate.optInt("season_number") > 0
                && candidate.optInt("episode_number") > 0;
        button.setEnabled(false);
        button.setText("");
        button.setContentDescription(t("Iniciando…"));
        setRequestDownloadButtonsEnabled(false);
        if (episode) setRequestEpisodeLoading(messageId, true);
        io.execute(() -> {
            try {
                postJson("/api/v1/admin/telegram-manual-downloads/" + messageId + "/download");
                runOnUiThread(() -> {
                    Toast.makeText(this, t("Descarga iniciada en Incoming."), Toast.LENGTH_LONG).show();
                    scheduleIncomingDownloadStatusPoll(0L);
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (episode) setRequestEpisodeLoading(messageId, false);
                    Toast.makeText(this, t("No se pudo iniciar la descarga: ")
                            + (error.getMessage() == null ? "" : error.getMessage()),
                            Toast.LENGTH_LONG).show();
                    io.execute(() -> {
                        JSONObject state = null;
                        try { state = getJson("/api/v1/admin/incoming-download"); }
                        catch (Exception ignored) { }
                        JSONObject current = state;
                        runOnUiThread(() -> {
                            if (current != null) refreshContentRequestDownloadIndicators(current);
                            else setRequestDownloadButtonsEnabled(true);
                        });
                    });
                });
            }
        });
    }

    void updateContentRequestDownloadIndicators(View view, boolean active,
                                                 int currentMessageId, double percent) {
        if (view == null) return;
        Object tagValue = view.getTag();
        if (tagValue instanceof String) {
            String tag = (String) tagValue;
            if (tag.startsWith("request-download-episode:")) {
                int messageId = parseTaggedMessageId(tag);
                boolean episodeActive = active && messageId > 0 && messageId == currentMessageId;
                if (episodeActive) expandRequestEpisodePanel(view);
            } else if (tag.startsWith("request-download-progress-row:")) {
                int messageId = parseTaggedMessageId(tag);
                boolean itemActive = active && messageId > 0 && messageId == currentMessageId;
                view.setVisibility(itemActive ? View.VISIBLE : View.GONE);
                View progressView = ((ViewGroup) view)
                        .findViewWithTag("request-download-progress:" + messageId);
                View percentView = ((ViewGroup) view)
                        .findViewWithTag("request-download-percent:" + messageId);
                if (progressView instanceof ProgressBar && itemActive) {
                    ProgressBar bar = (ProgressBar) progressView;
                    bar.setIndeterminate(percent < 0.0);
                    if (percent >= 0.0) bar.setProgress((int) Math.round(percent));
                }
                if (percentView instanceof TextView && itemActive)
                    ((TextView) percentView).setText(percent >= 0.0
                            ? String.format(java.util.Locale.US, "%.0f%%", percent) : "…");
            } else if (tag.startsWith("request-download-button:")) {
                int messageId = parseTaggedMessageId(tag);
                boolean episodeActive = active && messageId > 0 && messageId == currentMessageId;
                Button button = (Button) view;
                button.setEnabled(!active);
                button.setAlpha(active ? 0.38f : 1.0f);
                button.setText("");
                button.setContentDescription(t(episodeActive
                        ? "Descarga en curso…"
                        : tag.contains(":episode:") ? "Descarga capítulo" : "Descargar"));
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++)
                updateContentRequestDownloadIndicators(group.getChildAt(i), active,
                        currentMessageId, percent);
        }
    }

    void addRequestDownloadProgressRow(LinearLayout parent, int messageId) {
        if (parent == null || messageId <= 0) return;
        LinearLayout progressRow = new LinearLayout(this);
        progressRow.setGravity(Gravity.CENTER_VERTICAL);
        progressRow.setVisibility(View.GONE);
        progressRow.setTag("request-download-progress-row:" + messageId);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, d(16));
        rowParams.topMargin = d(5);
        parent.addView(progressRow, rowParams);
        ProgressBar progress = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgressTintList(ColorStateList.valueOf(Color.WHITE));
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(0x66FFFFFF));
        progress.setTag("request-download-progress:" + messageId);
        progressRow.addView(progress, new LinearLayout.LayoutParams(0, d(6), 1));
        TextView percent = label("", 10, Color.WHITE, true);
        percent.setTag("request-download-percent:" + messageId);
        percent.setPadding(d(6), 0, d(2), 0);
        progressRow.addView(percent, new LinearLayout.LayoutParams(-2, -2));
    }

    void expandRequestEpisodePanel(View episodeRow) {
        if (episodeRow == null || !(episodeRow.getParent() instanceof View)) return;
        View episodePanel = (View) episodeRow.getParent();
        episodePanel.setVisibility(View.VISIBLE);
        Object panelTag = episodePanel.getTag();
        if (!(panelTag instanceof String)
                || !((String) panelTag).startsWith("request-download-episodes-panel:")) return;
        String requestId = ((String) panelTag).substring(
                "request-download-episodes-panel:".length());
        View expander = findRequestDownloadView("request-download-expander:" + requestId);
        if (!(expander instanceof Button)) return;
        setCenteredActionIcon((Button) expander, R.drawable.ic_expand_less, 34);
        expander.setContentDescription(t("Contraer capítulos"));
    }

    void setRequestEpisodeLoading(int messageId, boolean loading) {
        if (messageId <= 0) return;
        View episodeRow = findRequestDownloadView("request-download-episode:" + messageId);
        if (episodeRow == null) return;
        if (loading) expandRequestEpisodePanel(episodeRow);
        View progressRow = findRequestDownloadView("request-download-progress-row:" + messageId);
        View progressView = findRequestDownloadView("request-download-progress:" + messageId);
        View percentView = findRequestDownloadView("request-download-percent:" + messageId);
        View buttonView = findRequestDownloadView("request-download-button:episode:" + messageId);
        if (progressRow != null) progressRow.setVisibility(loading ? View.VISIBLE : View.GONE);
        if (progressView instanceof ProgressBar) {
            ProgressBar bar = (ProgressBar) progressView;
            bar.setIndeterminate(loading);
            if (loading) bar.setProgress(0);
        }
        if (percentView instanceof TextView) ((TextView) percentView).setText(loading ? "…" : "");
        if (buttonView instanceof Button) {
            Button button = (Button) buttonView;
            button.setEnabled(!loading);
            button.setAlpha(loading ? 0.38f : 1.0f);
            button.setText("");
            button.setContentDescription(t(loading ? "Iniciando…" : "Descarga capítulo"));
        }
    }

    void setRequestDownloadButtonsEnabled(boolean enabled) {
        if (adminContentRequestsSlot != null)
            setRequestDownloadButtonsEnabled(adminContentRequestsSlot, enabled);
        if (adminManualTelegramDownloadsSlot != null)
            setRequestDownloadButtonsEnabled(adminManualTelegramDownloadsSlot, enabled);
    }

    View findRequestDownloadView(String tag) {
        View found = adminContentRequestsSlot == null ? null
                : adminContentRequestsSlot.findViewWithTag(tag);
        if (found == null && adminManualTelegramDownloadsSlot != null)
            found = adminManualTelegramDownloadsSlot.findViewWithTag(tag);
        return found;
    }

    void setRequestDownloadButtonsEnabled(View view, boolean enabled) {
        if (view == null) return;
        Object tagValue = view.getTag();
        if (tagValue instanceof String
                && ((String) tagValue).startsWith("request-download-button:")
                && view instanceof Button) {
            String tag = (String) tagValue;
            Button button = (Button) view;
            button.setEnabled(enabled);
            button.setAlpha(enabled ? 1.0f : 0.38f);
            button.setContentDescription(t(enabled
                    ? (tag.contains(":episode:") ? "Descarga capítulo" : "Descargar")
                    : "Descarga en curso…"));
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++)
                setRequestDownloadButtonsEnabled(group.getChildAt(i), enabled);
        }
    }

    int parseTaggedMessageId(String tag) {
        int separator = tag.lastIndexOf(':');
        if (separator < 0 || separator == tag.length() - 1) return 0;
        try { return Integer.parseInt(tag.substring(separator + 1)); }
        catch (NumberFormatException ignored) { return 0; }
    }

    void startContentRequestDownload(JSONObject request, JSONObject candidate, Button button) {
        startContentRequestDownload(request, candidate, button, false);
    }

    void startContentRequestDownload(JSONObject request, JSONObject candidate, Button button,
                                     boolean manualSelection) {
        if (request == null || candidate == null) return;
        String requestId = request.optString("id", "");
        int messageId = candidate.optInt("message_id");
        if (requestId.isEmpty() || messageId <= 0) return;
        invalidateCatalogDownloadStatus();
        boolean isEpisodeDownload = candidate.optInt("season_number") > 0
                && candidate.optInt("episode_number") > 0;
        String initialText = button.getText().toString();
        CharSequence initialDescription = button.getContentDescription();
        button.setEnabled(false);
        button.setText("");
        button.setContentDescription(t("Iniciando…"));
        setRequestDownloadButtonsEnabled(false);
        if (isEpisodeDownload) setRequestEpisodeLoading(messageId, true);
        io.execute(() -> {
            try {
                JSONObject payload = new JSONObject();
                payload.put("message_id", messageId);
                payload.put("manual_selection", manualSelection);
                postJson("/api/v1/admin/content-requests/" + enc(requestId) + "/download", payload);
                runOnUiThread(() -> {
                    button.setText("");
                    button.setContentDescription(t("Descarga en curso…"));
                    Toast.makeText(this, t("Descarga iniciada en Incoming."), Toast.LENGTH_LONG).show();
                    if (manualSelection) {
                        if (adminContentRequestsSlot != null)
                            loadContentRequestControls(adminContentRequestsSlot);
                        if (adminManualTelegramDownloadsSlot != null)
                            loadManualTelegramDownloadControls(adminManualTelegramDownloadsSlot);
                    }
                    scheduleIncomingDownloadStatusPoll(0L);
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (isEpisodeDownload) setRequestEpisodeLoading(messageId, false);
                    String message = error.getMessage() == null ? "" : error.getMessage();
                    Toast.makeText(this, t("No se pudo iniciar la descarga: ") + message,
                            Toast.LENGTH_LONG).show();
                    io.execute(() -> {
                        JSONObject state = null;
                        try { state = getJson("/api/v1/admin/incoming-download"); }
                        catch (Exception ignored) { }
                        JSONObject currentState = state;
                        runOnUiThread(() -> {
                            if (currentState != null)
                                refreshContentRequestDownloadIndicators(currentState);
                            else setRequestDownloadButtonsEnabled(true);
                            button.setText(initialText);
                            button.setContentDescription(initialDescription);
                        });
                    });
                });
            }
        });
    }

    void loadContentRequestPoster(JSONObject request, ImageView target) {
        String posterUrl = request.optString("poster_url", "");
        if (posterUrl.isEmpty() || "null".equals(posterUrl))
            posterUrl = tmdbPosterUrl(request.optString("poster_path", ""));
        if (!posterUrl.isEmpty()) {
            loadImage(posterUrl, target, false);
            return;
        }
        io.execute(() -> {
            String resolved = "";
            try {
                if ("remaining_seasons".equals(request.optString("request_type"))) {
                    String nodeId = request.optString("catalog_node_id", "");
                    if (!nodeId.isEmpty() && !"null".equals(nodeId))
                        resolved = getJson("/api/v1/catalog/" + enc(nodeId)).optString("poster_url", "");
                } else {
                    String type = request.optString("content_type", "");
                    long tmdbId = request.optLong("tmdb_id");
                    if (tmdbId > 0 && ("movie".equals(type) || "tv".equals(type))) {
                        JSONObject details = getJson("/api/v1/content-requests/tmdb/" + type + "/" + tmdbId);
                        resolved = tmdbPosterUrl(details.optString("poster_path", ""));
                    }
                }
            } catch (Exception ignored) { }
            String finalResolved = resolved;
            if (!finalResolved.isEmpty()) runOnUiThread(() -> {
                if (target.getParent() != null) loadImage(finalResolved, target, false);
            });
        });
    }

    void updateContentRequest(String requestId, String action, Button button, LinearLayout slot) {
        button.setEnabled(false);
        io.execute(() -> {
            try {
                if ("approve".equals(action)) {
                    postJson("/api/v1/admin/content-requests/" + enc(requestId) + "/approve");
                } else if ("resend".equals(action)) {
                    postJson("/api/v1/admin/content-requests/" + enc(requestId) + "/resend");
                } else {
                    authorizedProfileRequest("DELETE", "/api/v1/admin/content-requests/" + enc(requestId), null);
                }
                runOnUiThread(() -> {
                    if ("resend".equals(action))
                        Toast.makeText(this, t("Telegram enviado"), Toast.LENGTH_SHORT).show();
                    loadContentRequestControls(slot);
                });
            } catch (Exception e) {
                String errorMessage = e.getMessage() == null ? "" : e.getMessage();
                if ("approve".equals(action) || "resend".equals(action)) {
                    android.util.Log.e("Zinema", "Content request " + action + " failed ("
                            + requestId + "): " + errorMessage);
                }
                runOnUiThread(() -> {
                    button.setEnabled(true);
                    Toast.makeText(this, t("No se pudo actualizar la solicitud: ") + e.getMessage(),
                            Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    void showAccountManagement() {
        if (isActiveKidProfile()) {
            showKidAdminAccessDenied();
            return;
        }
        if (clientApiToken().isEmpty()) {
            showLoginScreen();
            return;
        }
        leaveStartupHomeWait();
        showingAdmin = true;
        showingDownloadManagement = false;
        showingDetail = false;
        buildShell("Gestión de cuentas");
        renderAccountManagement();
    }

    boolean canAccessAdminTools() {
        return isAccountAdmin() && !isActiveKidProfile();
    }

    void showKidAdminAccessDenied() {
        Toast.makeText(this, t("Esta opción no está disponible en un perfil infantil."), Toast.LENGTH_LONG).show();
        showingAdmin = false;
        showingDownloadManagement = false;
        showingDetail = false;
        loadHome();
    }

    void renderAccountManagement() {
        content.removeAllViews();
        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setPadding(d(20), d(14), d(20), d(24));
        screen.addView(label("Gestión de cuentas", 27, Color.WHITE, true));
        TextView description = label("Permite, deniega o elimina el acceso a Zinema.", 14, MUTED, false);
        LinearLayout.LayoutParams descriptionParams = new LinearLayout.LayoutParams(-1, -2);
        descriptionParams.topMargin = d(5);
        descriptionParams.bottomMargin = d(16);
        screen.addView(description, descriptionParams);
        ProgressBar progress = new ProgressBar(this);
        progress.setIndeterminate(true);
        screen.addView(progress, new LinearLayout.LayoutParams(-2, d(44)));
        content.addView(screen, new LinearLayout.LayoutParams(-1, -2));
        io.execute(() -> {
            try {
                JSONObject current = getJson("/api/v1/auth/me");
                if (!jsonBoolean(current, "is_admin", false)) throw new Exception("Solo los administradores pueden gestionar cuentas.");
                String currentAccountId = current.optString("id", "");
                JSONArray accounts = getArray("/api/v1/admin/accounts");
                runOnUiThread(() -> {
                    if (!showingAdmin || screen.getParent() == null) return;
                    screen.removeView(progress);
                    if (accounts.length() == 0) {
                        screen.addView(label("Todavía no hay cuentas registradas.", 14, MUTED, false));
                        return;
                    }
                    for (int i = 0; i < accounts.length(); i++) {
                        JSONObject account = accounts.optJSONObject(i);
                        if (account == null) continue;
                        String accountId = account.optString("id", "");
                        String username = account.optString("username", "Cuenta");
                        boolean isCurrentAccount = accountId.equals(currentAccountId);
                        boolean approved = jsonBoolean(account, "approved", false);
                        boolean disabled = jsonBoolean(account, "disabled", false);
                        boolean isAdmin = jsonBoolean(account, "is_admin", false);
                        boolean approvalSatisfied = approved || isAdmin;
                        boolean canAccess = approvalSatisfied && !disabled;
                        String state = isCurrentAccount ? "Sesión actual"
                                : (disabled ? "Acceso denegado"
                                : (!approvalSatisfied ? "Pendiente de aprobación" : ""));
                        LinearLayout card = settingsCard();
                        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
                        cardParams.bottomMargin = d(10);
                        screen.addView(card, cardParams);
                        LinearLayout identity = new LinearLayout(this);
                        identity.setGravity(Gravity.CENTER_VERTICAL);
                        card.addView(identity, new LinearLayout.LayoutParams(-1, -2));
                        FrameLayout accountAvatar = profileAvatarView(
                                account.optString("avatar", "generic:0"), d(48), username, false);
                        LinearLayout.LayoutParams accountAvatarParams = new LinearLayout.LayoutParams(d(48), d(48));
                        accountAvatarParams.rightMargin = d(12);
                        identity.addView(accountAvatar, accountAvatarParams);
                        LinearLayout identityDetails = new LinearLayout(this);
                        identityDetails.setOrientation(LinearLayout.VERTICAL);
                        identityDetails.setGravity(Gravity.CENTER_VERTICAL);
                        identity.addView(identityDetails, new LinearLayout.LayoutParams(0, -2, 1));
                        TextView userLabel = label(username + (isAdmin ? "  ·  " + t("Admin") : ""), 16, Color.WHITE, true);
                        identityDetails.addView(userLabel);
                        if (!state.isEmpty()) {
                            TextView stateLabel = label(state, 12,
                                    !approvalSatisfied || disabled ? 0xFFFFB1B5 : 0xFF79E3B7, false);
                            LinearLayout.LayoutParams stateParams = new LinearLayout.LayoutParams(-1, -2);
                            stateParams.topMargin = d(4);
                            identityDetails.addView(stateLabel, stateParams);
                        }

                        LinearLayout actions = new LinearLayout(this);
                        actions.setGravity(Gravity.CENTER_VERTICAL);
                        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(-1, -2);
                        actionsParams.topMargin = d(10);
                        card.addView(actions, actionsParams);
                        if (isCurrentAccount) continue;
                        Button allow = actionButton("Permitido", canAccess);
                        actions.addView(allow, new LinearLayout.LayoutParams(0, d(44), 1));
                        allow.setOnClickListener(v -> {
                            if (canAccess) return;
                            confirmAccountChange(username, "Permitir acceso",
                                    t("¿Permitir que ") + username + t(" acceda al catálogo?"), () -> {
                                        try { postJson("/api/v1/admin/accounts/" + enc(accountId) + "/approve"); }
                                        catch (Exception e) { throw new RuntimeException(e); }
                                    });
                        });
                        Button deny = actionButton("Denegado", !canAccess);
                        LinearLayout.LayoutParams denyParams = new LinearLayout.LayoutParams(0, d(44), 1);
                        denyParams.leftMargin = d(6);
                        actions.addView(deny, denyParams);
                        deny.setOnClickListener(v -> {
                            if (!canAccess) return;
                            confirmAccountChange(username, "Denegar acceso",
                                    t("¿Denegar temporalmente a ") + username + t("? Podrás permitirlo después."), () -> {
                                        try { adminAccountRequest("POST", "/api/v1/admin/accounts/" + enc(accountId) + "/disable"); }
                                        catch (Exception e) { throw new RuntimeException(e); }
                                    });
                        });
                        Button delete = actionButton("Borrar", false);
                        LinearLayout.LayoutParams deleteParams = new LinearLayout.LayoutParams(0, d(44), 1);
                        deleteParams.leftMargin = d(6);
                        actions.addView(delete, deleteParams);
                        delete.setOnClickListener(v -> confirmAccountChange(username, "Borrar cuenta",
                                t("¿Borrar definitivamente la cuenta ") + username + t(" y sus perfiles?"), () -> {
                                    try { adminAccountRequest("DELETE", "/api/v1/admin/accounts/" + enc(accountId)); }
                                    catch (Exception e) { throw new RuntimeException(e); }
                                }));
                    }
                });
            } catch (Exception e) {
                String message = e.getMessage() == null ? t("No se pudieron cargar las cuentas.") : e.getMessage();
                runOnUiThread(() -> {
                    if (!showingAdmin || screen.getParent() == null) return;
                    screen.removeView(progress);
                    screen.addView(label(message, 14, 0xFFFFB1B5, false));
                    Button retry = actionButton("Reintentar", true);
                    LinearLayout.LayoutParams retryParams = new LinearLayout.LayoutParams(-2, d(44));
                    retryParams.topMargin = d(12);
                    screen.addView(retry, retryParams);
                    retry.setOnClickListener(v -> renderAccountManagement());
                });
            }
        });
    }

    interface AccountChange { void run() throws Exception; }

    void confirmAccountChange(String username, String title, String message, AccountChange change) {
        new AlertDialog.Builder(this).setTitle(t(title)).setMessage(t(message))
                .setNegativeButton(t("Cancelar"), null)
                .setPositiveButton(t("Confirmar"), (dialog, which) -> io.execute(() -> {
                    try {
                        change.run();
                        runOnUiThread(() -> {
                            Toast.makeText(this, t("Cuenta actualizada: ") + username, Toast.LENGTH_SHORT).show();
                            renderAccountManagement();
                        });
                    } catch (Exception e) {
                        Throwable cause = e instanceof RuntimeException && e.getCause() != null ? e.getCause() : e;
                        String messageText = cause.getMessage() == null ? "No se pudo actualizar la cuenta." : cause.getMessage();
                        runOnUiThread(() -> Toast.makeText(this, messageText, Toast.LENGTH_LONG).show());
                    }
                })).show();
    }

    JSONObject adminAccountRequest(String method, String path) throws Exception {
        String token = clientApiToken();
        if (token.isEmpty()) throw new Exception("Inicia sesión con una cuenta administradora.");
        HttpURLConnection connection = (HttpURLConnection) new URL(server + path).openConnection();
        connection.setRequestMethod(method);
        connection.setConnectTimeout(12000);
        connection.setReadTimeout(20000);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("Authorization", "Bearer " + token);
        if ("POST".equals(method)) {
            connection.setDoOutput(true);
            connection.getOutputStream().close();
        }
        int status = connection.getResponseCode();
        InputStream input = status < 400 ? connection.getInputStream() : connection.getErrorStream();
        String body = readText(input);
        connection.disconnect();
        if (status < 200 || status >= 300) {
            String detail = body;
            try { detail = new JSONObject(body).optString("detail", body); }
            catch (JSONException ignored) { }
            throw new Exception(detail.isEmpty() ? "HTTP " + status : detail);
        }
        return body.isEmpty() ? new JSONObject() : new JSONObject(body);
    }

    void authenticateAccount(String username, String password, boolean register,
                             String currentDeviceId, EditText passwordInput,
                             TextView accountStatus) {
        Toast.makeText(this, register ? t("Creando cuenta…") : t("Iniciando sesión…"), Toast.LENGTH_SHORT).show();
        io.execute(() -> {
            HttpURLConnection connection = null;
            try {
                JSONObject payload = new JSONObject();
                String deviceName = (android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL).trim();
                payload.put("device_name", deviceName.isEmpty() ? "Android" : deviceName);
                payload.put("username", username);
                payload.put("email", username);
                payload.put("password", password);
                if (currentDeviceId != null && !currentDeviceId.isEmpty()) {
                    payload.put("device_id", currentDeviceId);
                }
                String authPath = register ? "/api/v1/auth/register" : "/api/v1/auth/login";
                connection = (HttpURLConnection) new URL(server + authPath).openConnection();
                connection.setRequestMethod("POST");
                connection.setConnectTimeout(12000);
                connection.setReadTimeout(20000);
                connection.setDoOutput(true);
                connection.setRequestProperty("Accept", "application/json");
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                connection.getOutputStream().write(payload.toString().getBytes(StandardCharsets.UTF_8));
                int status = connection.getResponseCode();
                InputStream input = status < 400 ? connection.getInputStream() : connection.getErrorStream();
                String body = readText(input);
                if (status < 200 || status >= 300) {
                    String detail = body;
                    try { detail = new JSONObject(body).optString("detail", body); }
                    catch (JSONException ignored) { }
                    throw new Exception("HTTP " + status + (detail.isEmpty() ? "" : ": " + detail));
                }
                JSONObject result = new JSONObject(body);
                if (register && "pending_approval".equals(result.optString("status"))) {
                    runOnUiThread(() -> {
                        passwordInput.setText("");
                        accountStatus.setText(t("Solicitud enviada. Espera a que un administrador apruebe tu cuenta; después inicia sesión para recuperar tus perfiles y el catálogo."));
                        accountStatus.setVisibility(View.VISIBLE);
                    });
                    return;
                }
                String deviceToken = result.optString("token", "");
                String deviceId = result.optString("device_id", "");
                if (deviceToken.isEmpty() || deviceId.isEmpty()) {
                    throw new Exception("El servidor no devolvió las credenciales del dispositivo.");
                }
                JSONObject verifiedAccount = getAccountInfoForToken(deviceToken);
                boolean isAdmin = jsonBoolean(verifiedAccount, "is_admin", false);
                if (!isAdmin
                        && (!verifiedAccount.has("approved") || !jsonBoolean(verifiedAccount, "approved", false))) {
                    throw new Exception("El servidor no confirma la aprobación de esta cuenta. Actualiza el servidor antes de continuar.");
                }
                String previousUsername = prefs.getString("account_email", "");
                if (!previousUsername.equalsIgnoreCase(username)) {
                    clearLocalProfilesForAccountSwitch();
                }
                storeClientApiToken(deviceToken);
                prefs.edit().putString("client_device_id", deviceId)
                        .putString("account_email", username).putBoolean("account_is_admin", isAdmin)
                        .remove("profile_sync_token").apply();
                incomingFilesCache = null;
                runOnUiThread(() -> {
                    passwordInput.setText("");
                    accountStatus.setVisibility(View.GONE);
                    showingAdmin = false;
                    lastProfileSyncMs = 0L;
                    synchronized (MainActivity.this) {
                        startupPrefetchPending = true;
                        startupPrefetchReady = false;
                        startupPrefetchStarted = false;
                        startupHomeAwaiting = false;
                    }
                    startupPrefetchError = null;
                    startStartupPrefetch();
                    loadHome();
                });
            } catch (Exception e) {
                String message = e.getMessage();
                runOnUiThread(() -> {
                    String detail = message == null ? "No se pudo completar la solicitud." : message;
                    detail = detail.replaceFirst("^HTTP \\d+: ", "");
                    if (detail.startsWith("Invalid email or password")) {
                        detail = "Usuario o contraseña incorrectos.";
                    }
                    accountStatus.setText(detail);
                    accountStatus.setVisibility(View.VISIBLE);
                });
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    void clearLocalProfilesForAccountSwitch() {
        SharedPreferences.Editor editor = prefs.edit().remove("profiles_json")
                .remove("active_profile").remove("profile_deleted_ids");
        for (String key : prefs.getAll().keySet()) {
            if (key.startsWith("p:") || key.startsWith("profile_sync_dirty:")
                    || key.startsWith("profile_metadata_dirty:")
                    || key.startsWith("profile_sync_revision:")
                    || key.startsWith("watch:") || key.startsWith("seen:")
                    || key.startsWith("fav:")) {
                editor.remove(key);
            }
        }
        editor.apply();
    }

    LinearLayout settingsCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(d(16), d(16), d(16), d(16));
        card.setBackground(round(PANEL, d(13)));
        return card;
    }

    RadioButton settingsRadio(String text, boolean checked) {
        RadioButton button = new RadioButton(this);
        button.setText(t(text));
        button.setTextColor(Color.WHITE);
        button.setTextSize(14);
        button.setButtonTintList(android.content.res.ColorStateList.valueOf(RED));
        button.setChecked(checked);
        button.setMinHeight(d(44));
        button.setFocusable(true);
        button.setFocusableInTouchMode(false);
        applyTvFocusStyle(button, false);
        return button;
    }

    void changeLanguage(String language) {
        prefs.edit().putString("language", language).apply();
        renderAdminWindow();
    }

    void renderError(String error) {
        hideHomeLoadingOverlay();
        content.removeAllViews();
        TextView title = label("No se pudo conectar", 23, Color.WHITE, true);
        title.setPadding(d(22), d(48), d(22), d(8));
        content.addView(title);
        TextView detail = label(error == null ? "Comprueba que el servidor esté encendido." : error, 14, MUTED, false);
        detail.setPadding(d(22), 0, d(22), d(20));
        content.addView(detail);
        LinearLayout buttons = new LinearLayout(this);
        buttons.setPadding(d(22), 0, d(22), 0);
        Button retry = actionButton("Reintentar", true);
        buttons.addView(retry);
        Button settings = actionButton("Configurar servidor", false);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, -2);
        sp.leftMargin = d(10);
        buttons.addView(settings, sp);
        content.addView(buttons);
        retry.setOnClickListener(v -> loadHome());
        settings.setOnClickListener(v -> showSettings());
    }

    void addEmpty(String message) {
        TextView empty = label(message, 14, MUTED, false);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(d(24), d(28), d(24), d(28));
        content.addView(empty, new LinearLayout.LayoutParams(-1, -2));
    }

    String enc(String value) {
        try { return URLEncoder.encode(value, "UTF-8"); }
        catch (Exception e) { return value; }
    }

    boolean jsonBoolean(JSONObject object, String key, boolean fallback) {
        if (object == null || !object.has(key) || object.isNull(key)) return fallback;
        Object value = object.opt(key);
        if (value instanceof Boolean) return (Boolean) value;
        if (value instanceof Number) return ((Number) value).intValue() != 0;
        if (value instanceof String) {
            String normalized = ((String) value).trim();
            if ("1".equals(normalized) || "true".equalsIgnoreCase(normalized) || "yes".equalsIgnoreCase(normalized)) return true;
            if ("0".equals(normalized) || "false".equalsIgnoreCase(normalized) || "no".equalsIgnoreCase(normalized)) return false;
        }
        return fallback;
    }

    void checkForClientUpdate(boolean force) {
        if (prefs == null || updateCheckInProgress) return;
        long now = System.currentTimeMillis();
        if (!force && now - prefs.getLong("client_update_checked_at", 0L) < 15L * 60L * 1000L) return;
        updateCheckInProgress = true;
        prefs.edit().putLong("client_update_checked_at", now).apply();
        io.execute(() -> {
            try {
                HttpURLConnection connection = (HttpURLConnection) new URL(server + "/api/v1/client/update").openConnection();
                connection.setConnectTimeout(12000);
                connection.setReadTimeout(20000);
                connection.setRequestProperty("Accept", "application/json");
                int status = connection.getResponseCode();
                InputStream input = status < 400 ? connection.getInputStream() : connection.getErrorStream();
                String body = readText(input);
                connection.disconnect();
                if (status < 200 || status >= 300) throw new Exception("HTTP " + status);
                JSONObject update = new JSONObject(body);
                int version = update.optInt("version_code", 0);
                if (version > installedClientVersionCode() && version != lastPromptedUpdateCode) {
                    runOnUiThread(() -> showUpdateAvailable(update));
                }
            } catch (Exception ignored) {
                // Update checks are optional; offline clients continue normally.
            } finally {
                updateCheckInProgress = false;
            }
        });
    }

    void showUpdateAvailable(JSONObject update) {
        int version = update.optInt("version_code", 0);
        if (version <= installedClientVersionCode() || isFinishing()) return;
        lastPromptedUpdateCode = version;
        String versionName = update.optString("version_name", "");
        String title = versionName.isEmpty() ? t("Hay una actualización de Zinema")
                : t("Nueva versión disponible") + " " + versionName;
        new AlertDialog.Builder(this).setTitle(title)
                .setMessage(t("Descarga la nueva versión para seguir usando el cliente actualizado."))
                .setPositiveButton(t("Actualizar"), (dialog, which) -> downloadAndInstallUpdate(update))
                .setNegativeButton(t("Más tarde"), null).show();
    }

    int installedClientVersionCode() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionCode; }
        catch (PackageManager.NameNotFoundException e) { return 0; }
    }

    void downloadAndInstallUpdate(JSONObject update) {
        Toast.makeText(this, t("Descargando actualización…"), Toast.LENGTH_SHORT).show();
        io.execute(() -> {
            File apk = new File(getCacheDir(), "zinema-prod.apk");
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL(server + "/api/v1/client/update/apk").openConnection();
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(120000);
                connection.setRequestProperty("Accept", "application/vnd.android.package-archive");
                int status = connection.getResponseCode();
                if (status < 200 || status >= 300) throw new Exception("HTTP " + status);
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                try (InputStream input = connection.getInputStream(); FileOutputStream output = new FileOutputStream(apk)) {
                    byte[] buffer = new byte[32768];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        digest.update(buffer, 0, count);
                        output.write(buffer, 0, count);
                    }
                }
                String expectedHash = update.optString("sha256", "");
                String actualHash = hex(digest.digest());
                if (expectedHash.isEmpty() || !expectedHash.equalsIgnoreCase(actualHash)) {
                    apk.delete();
                        throw new Exception(t("La descarga no coincide con la versión publicada."));
                }
                runOnUiThread(() -> startApkInstall(apk));
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this,
                        t("No se pudo descargar la actualización: ") + e.getMessage(), Toast.LENGTH_LONG).show());
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) result.append(String.format(java.util.Locale.ROOT, "%02x", value & 0xff));
        return result.toString();
    }

    void startApkInstall(File apk) {
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            installAfterPermission = true;
            new AlertDialog.Builder(this).setTitle(t("Permitir actualizaciones"))
                    .setMessage(t("Android necesita permiso para instalar actualizaciones descargadas desde Zinema."))
                    .setPositiveButton(t("Abrir ajustes"), (dialog, which) -> {
                        Intent settings = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + getPackageName()));
                        startActivity(settings);
                    }).setNegativeButton(t("Cancelar"), null).show();
            return;
        }
        try {
            Uri apkUri = Uri.parse("content://" + getPackageName() + ".updates/zinema-prod.apk");
            Intent install = new Intent(Intent.ACTION_VIEW);
            install.setDataAndType(apkUri, "application/vnd.android.package-archive");
            install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(install);
        } catch (Exception e) {
            Toast.makeText(this, t("No se pudo abrir el instalador de Android: ") + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    boolean isFavorite(JSONObject node) {
        return prefs.contains(favoriteKey(node.optString("id")));
    }

    void toggleFavorite(JSONObject node) {
        String key = favoriteKey(node.optString("id"));
        if (node.optString("id").isEmpty()) return;
        if (prefs.contains(key)) prefs.edit().remove(key).apply();
        else prefs.edit().putString(key, favoriteDisplayNode(node).toString()).apply();
        scheduleProfileStateSync();
        boolean added = prefs.contains(key);
        Toast.makeText(this, t(added ? "Añadido a favoritos" : "Eliminado de favoritos"), Toast.LENGTH_SHORT).show();
        if (showingDetail) {
            View button = findTaggedView(content, "favorite-button:" + node.optString("id"));
            if (button instanceof TextView) updateFavoriteButton((TextView) button, node);
        } else if ("home".equals(selectedSection) && !showingAdmin && !showingProfiles) {
            renderHome();
        } else if (libraryMode && !showingAdmin && currentListingNodes != null) {
            pendingListingRestoreY = contentScroller == null ? 0 : contentScroller.getScrollY();
            renderListing(currentListingTitle, currentListingSubtitle, currentListingNodes);
        }
    }

    List<JSONObject> readFavorites() {
        List<JSONObject> list = new ArrayList<>();
        String prefix = progressPrefix("fav");
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            if (!entry.getKey().startsWith(prefix)) continue;
            try { list.add(favoriteDisplayNode(new JSONObject(String.valueOf(entry.getValue())))); }
            catch (JSONException ignored) { }
        }
        return list;
    }

    JSONObject favoriteDisplayNode(JSONObject original) {
        if (original == null) return new JSONObject();
        JSONObject node;
        try { node = new JSONObject(original.toString()); }
        catch (JSONException ignored) { return original; }
        if ("season".equals(node.optString("kind"))) {
            JSONObject owner = findSeriesForSeason(node.optString("id", ""));
            if (owner != null) {
                try {
                    node.put("series_title", displayTitle(owner));
                    node.put("series_id", owner.optString("id", ""));
                } catch (JSONException ignored) { }
            }
        } else if ("episode".equals(node.optString("kind"))
                && node.optString("series_title", "").isEmpty()) {
            JSONObject owner = findSeriesForSeason(node.optString("owner_node_id", ""));
            if (owner != null) {
                try {
                    node.put("series_title", displayTitle(owner));
                    node.put("series_id", owner.optString("id", ""));
                    if (node.optString("poster_url", "").isEmpty())
                        node.put("poster_url", owner.optString("poster_url", ""));
                } catch (JSONException ignored) { }
            }
        }
        return node;
    }

    List<JSONObject> readContinueWatching() {
        List<JSONObject> list = new ArrayList<>();
        String prefix = progressPrefix("watch");
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            if (!entry.getKey().startsWith(prefix)) continue;
            try {
                JSONObject item = new JSONObject(String.valueOf(entry.getValue()));
                String ownerId = item.optString("owner_node_id", item.optString("node_id", ""));
                if (item.optInt("position") > 10000 && !isMediaSeen(mediaFromProgress(item))
                        && (ownerId.isEmpty() || !prefs.getBoolean(nodeSeenKey(ownerId), false))) list.add(item);
            } catch (JSONException ignored) { }
        }
        Collections.sort(list, (a, b) -> Long.compare(b.optLong("updated"), a.optLong("updated")));
        return list;
    }

    String nextEpisodeKey() { return "next_episode:" + activeProfileId(); }
    String autoNextEpisodeKey(String profileId) { return "auto_next_episode:" + profileId; }
    String seriesNextEpisodePrefix() { return "series_next_episode:" + activeProfileId() + ":"; }
    String seriesNextEpisodeKey(String seriesId) { return seriesNextEpisodePrefix() + seriesId; }

    List<JSONObject> readSeriesNextEpisodes() {
        List<JSONObject> list = new ArrayList<>();
        String prefix = seriesNextEpisodePrefix();
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            if (!entry.getKey().startsWith(prefix)) continue;
            try {
                JSONObject item = new JSONObject(String.valueOf(entry.getValue()));
                String mediaId = item.optString("media_id", item.optString("id", ""));
                if (!mediaId.isEmpty() && isMediaSeen(item)) continue;
                list.add(item);
            } catch (JSONException ignored) { }
        }
        Collections.sort(list, (left, right) ->
                Integer.compare(left.optInt("season_number"), right.optInt("season_number")));
        return list;
    }

    JSONObject readNextEpisode() {
        try {
            String raw = prefs.getString(nextEpisodeKey(), "");
            if (!raw.isEmpty()) return new JSONObject(raw);
        } catch (JSONException ignored) { }
        return null;
    }

    void addResumeRow(String title, List<JSONObject> items) {
        LinearLayout section = new LinearLayout(this);
        section.setOrientation(LinearLayout.VERTICAL);
        TextView heading = label(title, 22, Color.WHITE, true);
        heading.setPadding(d(20), d(8), d(20), d(12));
        section.addView(heading);
        HorizontalScrollView horizontal = new HorizontalScrollView(this);
        horizontal.setHorizontalScrollBarEnabled(false);
        horizontal.setClipToPadding(false);
        horizontal.setClipChildren(false);
        horizontal.setTag("zinema-lazy-posters");
        LinearLayout cards = new LinearLayout(this);
        cards.setClipChildren(false);
        cards.setPadding(d(16), 0, d(16), d(8));
        for (JSONObject item : items) {
            boolean nextEpisodeRow = item.optBoolean("next_episode_row", false);
            FrameLayout card = new FrameLayout(this);
            card.setBackground(round(PANEL, d(12)));
            card.setClipToOutline(true);
            card.setFocusable(true);
            card.setClickable(true);
            applyTvFocusStyle(card, true);
            card.setTag("resume-item:" + item.optString("path", item.optString("stream", "")));
            ImageView poster = new ImageView(this);
            poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
            card.addView(poster, new FrameLayout.LayoutParams(-1, -1));
            View shade = new View(this);
            shade.setBackground(bottomShade(new int[]{0xFF090A0D, 0xAA090A0D, 0x11090A0D}));
            card.addView(shade, new FrameLayout.LayoutParams(-1, -1));
            LinearLayout details = new LinearLayout(this);
            details.setOrientation(LinearLayout.VERTICAL);
            details.setGravity(Gravity.BOTTOM);
            details.setPadding(d(14), d(12), d(14), d(12));
            String actionLabel;
            if (nextEpisodeRow) {
                actionLabel = "next_season".equals(item.optString("suggestion_type"))
                        ? "▶  " + t("EMPEZAR SIGUIENTE TEMPORADA")
                        : "▶  " + t("SIGUIENTE CAPÍTULO");
            } else {
                actionLabel = "season".equals(item.optString("owner_kind"))
                        ? "▶  " + t("CONTINUAR CAPÍTULO") + " · " + formatTime(item.optInt("position"))
                        : "▶  " + t("CONTINUAR PELÍCULA") + " · " + formatTime(item.optInt("position"));
            }
            details.addView(label(actionLabel,
                    10, 0xFFFF858A, true));
            String cardTitle = item.optString("series_title", item.optString("title", "Vídeo"));
            TextView name = labelRaw(cardTitle, 14, Color.WHITE, true);
            name.setMaxLines(2);
            LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(-1, -2);
            nameParams.topMargin = d(5);
            details.addView(name, nameParams);
            String episodeTitle = item.optString("episode_title", "");
            if (!episodeTitle.isEmpty() && !episodeTitle.equals(cardTitle)) {
                TextView episode = labelRaw(episodeTitle, 12, 0xFFD4D7E0, false);
                episode.setMaxLines(1);
                episode.setEllipsize(android.text.TextUtils.TruncateAt.END);
                details.addView(episode);
            }
            String episodeMarker = "";
            int markerSeason = item.optInt("season_number");
            int markerEpisode = item.optInt("episode_number");
            if (markerSeason > 0 && markerEpisode > 0)
                episodeMarker = t("Temporada") + " " + markerSeason + " · " + t("Capítulo") + " " + markerEpisode;
            else if (markerSeason > 0) episodeMarker = t("Temporada") + " " + markerSeason;
            if (!episodeMarker.isEmpty()) details.addView(labelRaw(episodeMarker, 11, 0xFFB8BEC9, false));
            card.addView(details, new FrameLayout.LayoutParams(-1, -1));
            boolean nextSeasonRow = nextEpisodeRow && "next_season".equals(item.optString("suggestion_type"));
            String cover = nextSeasonRow ? posterField(item, "season_poster_url")
                    : posterField(item, "poster_url");
            if (cover.isEmpty() && !nextSeasonRow)
                cover = posterByStream.get(item.optString("stream", ""));
            if (cover.isEmpty()) cover = nextSeasonRow ? posterField(item, "series_poster_url")
                    : posterField(item, "season_poster_url");
            if (cover.isEmpty() && !nextSeasonRow) cover = posterField(item, "series_poster_url");
            String resumePoster = cover == null ? "" : cover;
            showPoster(resumePoster, poster, true);
            card.setOnClickListener(v -> {
                if (nextEpisodeRow) prefs.edit()
                        .remove(watchKey(item.optString("stream"))).apply();
                launchPlayer(item.optString("stream"),
                    item.optString("title", "Zinema"), resumePoster,
                    item.optString("owner_node_id", item.optString("node_id", "")),
                    item.optString("media_id", ""), item.optString("owner_kind", ""));
            });
            card.setOnLongClickListener(v -> {
                showResumeActions(item);
                return true;
            });
            LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(d(224), d(148));
            cardParams.setMargins(0, 0, d(10), 0);
            cards.addView(card, cardParams);
        }
        horizontal.addView(cards);
        installLazyRowScroll(horizontal);
        section.addView(horizontal);
        content.addView(section);
    }

    String formatTime(int millis) {
        int total = Math.max(0, millis / 1000);
        return String.format(java.util.Locale.US, "%02d:%02d:%02d", total / 3600, (total / 60) % 60, total % 60);
    }

    void launchPlayer(String path, String title) {
        launchPlayer(path, title, "");
    }

    void launchPlayer(String path, String title, String posterUrl) {
        launchPlayer(path, title, posterUrl, "", "", "");
    }

    void launchPlayer(String path, String title, String posterUrl,
                      String ownerNodeId, String mediaId, String ownerKind) {
        launchPlayer(path, title, posterUrl, ownerNodeId, mediaId, ownerKind, false);
    }

    void launchPlayer(String path, String title, String posterUrl,
                      String ownerNodeId, String mediaId, String ownerKind,
                      boolean fromBeginning) {
        if (!canStartPlayback()) {
            Toast.makeText(this, t("Todas las plazas están ocupadas. Espera a que se libere una."),
                    Toast.LENGTH_LONG).show();
            return;
        }
        if (isActiveKidProfile()) {
            JSONObject owner = findCatalogNodeById(ownerNodeId, movies);
            if (owner == null) owner = findCatalogNodeById(ownerNodeId, series);
            if (owner != null && !isKidAllowedNode(owner)) {
                Toast.makeText(this, t("Este contenido no está disponible en un perfil infantil."), Toast.LENGTH_LONG).show();
                return;
            }
            boolean allowedSeason = owner == null && "season".equals(ownerKind)
                    && kidAllowedSeasonIds.contains(ownerNodeId);
            if (owner == null && !allowedSeason) {
                Toast.makeText(this, t("Este contenido no está disponible en un perfil infantil."), Toast.LENGTH_LONG).show();
                return;
            }
        }
        if (path == null || path.isEmpty()) return;
        String itemId = mediaId == null ? "" : mediaId;
        if (itemId.isEmpty()) {
            String relative = path.startsWith(server) ? path.substring(server.length()) : path;
            String prefix = "/api/v1/items/";
            String suffix = "/stream";
            if (relative.startsWith(prefix) && relative.endsWith(suffix)) {
                itemId = relative.substring(prefix.length(), relative.length() - suffix.length());
            }
        }
        if (itemId.isEmpty()) {
            Toast.makeText(this, t("No se pudo identificar el vídeo para reproducirlo."), Toast.LENGTH_LONG).show();
            return;
        }
        final String resolvedItemId = itemId;
        String key = watchKey(path);
        long position = 0L;
        try { position = new JSONObject(prefs.getString(key, "{}")).optLong("position"); }
        catch (JSONException ignored) { }
        final long resumePosition = position;
        if (resumePosition > 10000L && !fromBeginning) {
            AlertDialog resumeDialog = new AlertDialog.Builder(this)
                    .setTitle(t("Vídeo en curso"))
                    .setMessage(String.format(java.util.Locale.ROOT,
                            t("Este vídeo está en curso. ¿Quieres continuar desde %s?"),
                            formatTime((int) Math.min(Integer.MAX_VALUE, resumePosition))))
                    .setPositiveButton(t("Continuar"), (dialog, which) -> preparePlayback(
                            path, title, posterUrl, ownerNodeId, resolvedItemId, ownerKind,
                            key, resumePosition))
                    .setNegativeButton(t("Empezar desde el principio"), (dialog, which) -> preparePlayback(
                            path, title, posterUrl, ownerNodeId, resolvedItemId, ownerKind, key, 0L))
                    .setNeutralButton(t("Cancelar"), null)
                    .create();
            resumeDialog.setOnShowListener(dialog -> {
                if (isTelevision()) resumeDialog.getButton(AlertDialog.BUTTON_POSITIVE).requestFocus();
            });
            resumeDialog.show();
            return;
        }
        preparePlayback(path, title, posterUrl, ownerNodeId, resolvedItemId, ownerKind, key, 0L);
    }

    void preparePlayback(String path, String title, String posterUrl, String ownerNodeId,
                         String resolvedItemId, String ownerKind, String key, long resumePosition) {
        Toast.makeText(this, t("Preparando reproducción…"), Toast.LENGTH_SHORT).show();
        io.execute(() -> {
            try {
                JSONObject playbackRequest = new JSONObject();
                playbackRequest.put("start_position_ms", resumePosition);
                JSONObject ticket = postJson("/api/v1/items/" + enc(resolvedItemId)
                        + "/playback-ticket", playbackRequest);
                String playbackSessionId = ticket.optString("session_id", "");
                JSONObject nextEpisode = null;
                JSONObject previousEpisode = null;
                String seriesId = "";
                int seasonNumber = 0;
                if ("season".equals(ownerKind) && ownerNodeId != null && !ownerNodeId.isEmpty()) {
                    try {
                        JSONObject playingSeason = getJson("/api/v1/catalog/" + enc(ownerNodeId));
                        seriesId = playingSeason.optString("parent_id", "");
                        seasonNumber = playingSeason.optInt("season_number");
                        nextEpisode = findNextEpisode(ownerNodeId, resolvedItemId);
                        previousEpisode = findPreviousEpisode(ownerNodeId, resolvedItemId);
                        if (nextEpisode != null && !seriesId.isEmpty()) {
                            nextEpisode.put("series_id", seriesId);
                            nextEpisode.put("suggestion_type", ownerNodeId.equals(nextEpisode.optString("owner_node_id"))
                                    ? "next_episode" : "next_season");
                        }
                    }
                    catch (Exception ignored) { }
                }
                String ticketPath = ticket.optString("url", "");
                if (ticketPath.isEmpty()) throw new Exception("El servidor no devolvió el acceso temporal al vídeo.");
                String url = ticketPath.startsWith("http") ? ticketPath
                        : server + (ticketPath.startsWith("/") ? ticketPath : "/" + ticketPath);
                String nextEpisodeJson = nextEpisode == null ? "" : nextEpisode.toString();
                String previousEpisodeJson = previousEpisode == null ? "" : previousEpisode.toString();
                String playingSeriesId = seriesId;
                int playingSeasonNumber = seasonNumber;
                boolean transcoding = "transcode".equals(ticket.optString("mode", "direct"));
                long playerPosition = transcoding ? 0L : resumePosition;
                long positionOffset = transcoding ? ticket.optLong("position_offset_ms", 0L) : 0L;
                runOnUiThread(() -> startPlayerActivity(url, path, title, posterUrl, ownerNodeId,
                        resolvedItemId, ownerKind, key, playerPosition, positionOffset,
                        nextEpisodeJson, previousEpisodeJson,
                        playbackSessionId,
                        playingSeriesId, playingSeasonNumber));
            } catch (Exception e) {
                String error = e.getMessage() == null ? "" : e.getMessage();
                runOnUiThread(() -> {
                    if (error.contains("HTTP 409")) {
                        Toast.makeText(this, t("Todas las plazas están ocupadas. Espera a que se libere una."),
                                Toast.LENGTH_LONG).show();
                    } else Toast.makeText(this,
                            t("No se pudo preparar el vídeo: ") + error, Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    void startPlayerActivity(String url, String path, String title, String posterUrl,
                             String ownerNodeId, String mediaId, String ownerKind,
                             String key, long position, long positionOffset,
                             String nextEpisodeJson, String previousEpisodeJson,
                             String playbackSessionId,
                             String seriesId, int seasonNumber) {
        Intent intent = new Intent(this, PlayerActivity.class);
        intent.putExtra("url", url);
        intent.putExtra("path", path);
        intent.putExtra("title", title);
        intent.putExtra("poster_url", posterUrl);
        intent.putExtra("position", position);
        intent.putExtra("position_offset", positionOffset);
        intent.putExtra("owner_node_id", ownerNodeId);
        intent.putExtra("media_id", mediaId);
        intent.putExtra("owner_kind", ownerKind);
        intent.putExtra("progress_key", key);
        intent.putExtra("profile_id", activeProfileId());
        intent.putExtra("next_episode_json", nextEpisodeJson);
        intent.putExtra("previous_episode_json", previousEpisodeJson);
        intent.putExtra("series_id", seriesId);
        intent.putExtra("season_number", seasonNumber);
        intent.putExtra("playback_session_id", playbackSessionId);
        intent.putExtra("playback_api_base", server);
        intent.putExtra("playback_api_token", clientApiToken());
        long now = System.currentTimeMillis();
        if (now - lastPlayerLaunchMs < 2500L) return; // doble pulsación del mando: un solo reproductor
        lastPlayerLaunchMs = now;
        playerLaunched = true;
        startActivity(intent);
    }

    JSONObject findNextEpisode(String seasonId, String mediaId) throws Exception {
        JSONObject season = getJson("/api/v1/catalog/" + enc(seasonId));
        JSONArray files = season.optJSONArray("files");
        if (files != null) {
            for (int i = 0; i < files.length(); i++) {
                JSONObject file = files.optJSONObject(i);
                if (file != null && mediaId.equals(file.optString("id")) && i + 1 < files.length())
                    return nextEpisodePayload(files.optJSONObject(i + 1), season);
            }
        }
        String seriesId = season.optString("parent_id", "");
        if (seriesId.isEmpty() || "null".equals(seriesId)) return null;
        JSONObject seriesNode = getJson("/api/v1/catalog/" + enc(seriesId));
        List<JSONObject> seasons = toList(seriesNode.optJSONArray("children"));
        Collections.sort(seasons, (left, right) ->
                Integer.compare(left.optInt("season_number"), right.optInt("season_number")));
        boolean afterCurrent = false;
        for (JSONObject entry : seasons) {
            if (seasonId.equals(entry.optString("id"))) { afterCurrent = true; continue; }
            if (!afterCurrent) continue;
            JSONObject followingSeason = getJson("/api/v1/catalog/" + enc(entry.optString("id")));
            JSONArray followingFiles = followingSeason.optJSONArray("files");
            if (followingFiles != null && followingFiles.length() > 0)
                return nextEpisodePayload(followingFiles.optJSONObject(0), followingSeason);
        }
        return null;
    }

    JSONObject findPreviousEpisode(String seasonId, String mediaId) throws Exception {
        JSONObject season = getJson("/api/v1/catalog/" + enc(seasonId));
        JSONArray files = season.optJSONArray("files");
        if (files != null) {
            for (int i = 0; i < files.length(); i++) {
                JSONObject file = files.optJSONObject(i);
                if (file != null && mediaId.equals(file.optString("id")) && i > 0)
                    return nextEpisodePayload(files.optJSONObject(i - 1), season);
            }
        }
        String seriesId = season.optString("parent_id", "");
        if (seriesId.isEmpty() || "null".equals(seriesId)) return null;
        JSONObject seriesNode = getJson("/api/v1/catalog/" + enc(seriesId));
        List<JSONObject> seasons = toList(seriesNode.optJSONArray("children"));
        Collections.sort(seasons, (left, right) ->
                Integer.compare(left.optInt("season_number"), right.optInt("season_number")));
        int currentIndex = -1;
        for (int i = 0; i < seasons.size(); i++) {
            if (seasonId.equals(seasons.get(i).optString("id"))) {
                currentIndex = i;
                break;
            }
        }
        for (int i = currentIndex - 1; i >= 0; i--) {
            JSONObject previousSeason = getJson("/api/v1/catalog/" + enc(seasons.get(i).optString("id")));
            JSONArray previousFiles = previousSeason.optJSONArray("files");
            if (previousFiles != null && previousFiles.length() > 0)
                return nextEpisodePayload(previousFiles.optJSONObject(previousFiles.length() - 1), previousSeason);
        }
        return null;
    }

    JSONObject nextEpisodePayload(JSONObject file, JSONObject season) {
        if (file == null || season == null) return null;
        JSONObject next = new JSONObject();
        String stream = file.optString("stream_url", "");
        try {
            next.put("id", file.optString("id", ""));
            next.put("title", file.optString("title", "Siguiente capítulo"));
            next.put("stream", stream);
            next.put("stream_url", stream);
            String seasonPoster = posterField(season, "poster_url");
            String episodePoster = posterField(file, "poster_url");
            if (episodePoster.isEmpty()) episodePoster = seasonPoster;
            next.put("poster_url", episodePoster);
            next.put("season_poster_url", seasonPoster);
            next.put("media_id", file.optString("id", ""));
            next.put("owner_node_id", season.optString("id", ""));
            next.put("owner_kind", "season");
            JSONObject seriesNode = findSeriesForSeason(season.optString("id", ""));
            if (seriesNode != null) {
                next.put("series_id", seriesNode.optString("id", ""));
                next.put("series_poster_url", posterField(seriesNode, "poster_url"));
            }
            int seasonNumber = season.optInt("season_number");
            int episodeNumber = file.optInt("episode_number", file.optInt("episode", 0));
            next.put("season_number", seasonNumber);
            next.put("episode_number", episodeNumber);
            if (seasonNumber > 0 && episodeNumber > 0)
                next.put("season_episode_label", "Temporada " + seasonNumber + " · Capítulo " + episodeNumber);
            else if (seasonNumber > 0)
                next.put("season_episode_label", "Temporada " + seasonNumber);
        } catch (JSONException ignored) { return null; }
        return next;
    }

    @Override protected void onResume() {
        super.onResume();
        activityResumed = true;
        checkForClientUpdate(false);
        if (installAfterPermission && Build.VERSION.SDK_INT >= 26 && getPackageManager().canRequestPackageInstalls()) {
            installAfterPermission = false;
            File apk = new File(getCacheDir(), "zinema-prod.apk");
            if (apk.isFile()) startApkInstall(apk);
        }
        if (hasResumedOnce) {
            boolean returnedFromPlayer = playerLaunched;
            playerLaunched = false;
            if (returnedFromPlayer) ignoreBackUntilMs = System.currentTimeMillis() + 600L;
            // MainActivity remains alive underneath VLC. Keep its existing views on a normal
            // Back return; processPlayerReturn refreshes only when playback completed.
            processPlayerReturn();
            String activeId = activeProfileId();
            if (!activeId.isEmpty() && prefs.getBoolean(profileStateDirtyKey(activeId), false)) {
                scheduleProfileStateSync();
            }
            if (!startupPrefetchPending) {
                if (!"home".equals(selectedSection) || showingAdmin || showingDetail)
                    synchronizeProfilesFromServer(false);
            }
        } else hasResumedOnce = true;
        if (isDownloadManagementVisible()) pollIncomingDownloadStatus();
    }

    @Override protected void onPause() {
        activityResumed = false;
        stopIncomingDownloadStatusPolling();
        super.onPause();
    }

    boolean processPlayerReturn() {
        String profileId = activeProfileId();
        if (profileId.isEmpty() || advancingCompletedEpisode) return false;
        String completedMedia = prefs.getString("completed_media:" + profileId, "");
        String completedOwner = prefs.getString("completed_owner:" + profileId, "");
        String completedKind = prefs.getString("completed_kind:" + profileId, "");
        String autoPlay = prefs.getString("auto_play_episode:" + profileId, "");
        boolean autoAdvanceEnabled = prefs.getBoolean(autoNextEpisodeKey(profileId), false);
        if (completedMedia.isEmpty() && autoPlay.isEmpty()) return false;
        prefs.edit().remove("completed_media:" + profileId).remove("completed_owner:" + profileId)
                .remove("completed_kind:" + profileId).remove("auto_play_episode:" + profileId)
                .apply();
        refreshCurrentScreen();
        if (!completedOwner.isEmpty() && "season".equals(completedKind)) {
            advancingCompletedEpisode = true;
            io.execute(() -> {
                try {
                    JSONObject season = getJson("/api/v1/catalog/" + enc(completedOwner));
                    String seriesId = season.optString("parent_id", "");
                    JSONObject next = findNextEpisode(completedOwner, completedMedia);
                    SharedPreferences.Editor suggestionEdit = prefs.edit();
                    String seriesSuggestionKey = "series_next_episode:" + profileId + ":" + seriesId;
                    if (next != null && !seriesId.isEmpty() && !"null".equals(seriesId)) {
                        next.put("series_id", seriesId);
                        next.put("suggestion_type", completedOwner.equals(next.optString("owner_node_id"))
                                ? "next_episode" : "next_season");
                        next.put("updated", System.currentTimeMillis());
                        suggestionEdit.putString(seriesSuggestionKey, next.toString())
                                .putString("next_episode:" + profileId, next.toString());
                    } else {
                        suggestionEdit.remove(seriesSuggestionKey);
                        String global = prefs.getString("next_episode:" + profileId, "");
                        try {
                            if (!global.isEmpty()
                                    && seriesId.equals(new JSONObject(global).optString("series_id")))
                                suggestionEdit.remove("next_episode:" + profileId);
                        } catch (JSONException ignored) { }
                    }
                    suggestionEdit.apply();
                    runOnUiThread(() -> {
                        refreshSeasonSeen(season);
                        scheduleProfileStateSync();
                        advancingCompletedEpisode = false;
                        refreshCurrentScreen();
                        if (autoAdvanceEnabled && next != null
                                && completedOwner.equals(next.optString("owner_node_id"))
                                && profileId.equals(activeProfileId())) {
                            launchPlayer(next.optString("stream", next.optString("stream_url", "")),
                                    next.optString("title", "Siguiente capítulo"),
                                    next.optString("poster_url", ""),
                                    next.optString("owner_node_id", ""),
                                    next.optString("media_id", next.optString("id", "")),
                                    next.optString("owner_kind", "season"));
                        }
                    });
                } catch (Exception ignored) {
                    runOnUiThread(() -> advancingCompletedEpisode = false);
                }
            });
        }
        if (!autoPlay.isEmpty()) {
            try {
                JSONObject next = new JSONObject(autoPlay);
                prefs.edit().remove(nextEpisodeKey()).apply();
                launchPlayer(next.optString("stream", next.optString("stream_url", "")),
                        next.optString("title", "Zinema"), next.optString("poster_url", ""),
                        next.optString("owner_node_id", ""), next.optString("media_id", ""),
                        next.optString("owner_kind", "season"));
            } catch (JSONException ignored) { }
        }
        return true;
    }

    @Override public void onBackPressed() {
        long now = System.currentTimeMillis();
        if (now < ignoreBackUntilMs) return;
        ignoreBackUntilMs = now + BACK_NAVIGATION_DEBOUNCE_MS;
        if (introShowing) { finishIntro(); return; }
        if (clientApiToken().isEmpty()) {
            finishAndRemoveTask();
            return;
        }
        if (showingProfiles) {
            if (profileEditorVisible) backFromProfileEditor();
            else if (readProfiles().isEmpty()) showProfileEditor(null);
            else {
                showingProfiles = false;
                loadHome();
            }
            return;
        }
        if (showingAdmin) {
            showingAdmin = false;
            showingDownloadManagement = false;
            String returnDetailId = adminReturnDetailId;
            adminReturnDetailId = "";
            if (!returnDetailId.isEmpty()) {
                buildShell("Inicio");
                io.execute(() -> {
                    try {
                        JSONObject node = getCatalogNode(returnDetailId);
                        runOnUiThread(() -> renderDetail(node));
                    } catch (Exception e) { runOnUiThread(this::loadHome); }
                });
            } else if (!breadcrumbs.isEmpty()) {
                JSONObject parent = breadcrumbs.get(breadcrumbs.size() - 1);
                buildShell("Inicio");
                showCollectionContents(parent);
            } else if (libraryMode) {
                openLibrary(currentLibrary);
            } else if (lastSearchQuery != null) {
                buildShell("Inicio");
                performSearch(lastSearchQuery);
            } else {
                loadHome();
            }
            return;
        }
        if (metadataEditorMode) {
            returnFromMetadataEditor();
            return;
        }
        if (showingSeasons) {
            returnFromSeasonWindow();
            return;
        }
        if (showingDetail && !seasonDetailParentId.isEmpty()) {
            String parentId = seasonDetailParentId;
            seasonDetailParentId = "";
            showingDetail = false;
            showingSeasons = true;
            seasonsSeriesId = parentId;
            showLoading(t("Cargando temporadas…"));
            io.execute(() -> {
                try {
                    JSONObject series = getCatalogNode(parentId);
                    runOnUiThread(() -> {
                        if (showingSeasons && parentId.equals(seasonsSeriesId)) renderSeasonsWindow(series);
                    });
                } catch (Exception e) { runOnUiThread(this::loadHome); }
            });
            return;
        }
        if (showingDetail && externalRecommendationReturnNode != null) {
            JSONObject returnNode = externalRecommendationReturnNode;
            int returnScrollY = externalRecommendationReturnScrollY;
            externalRecommendationReturnNode = null;
            loadingExternalRecommendationId = "";
            pendingFocusRestoreTag = externalRecommendationReturnFocusTag;
            externalRecommendationReturnFocusTag = "";
            renderDetail(returnNode);
            if (contentScroller != null)
                contentScroller.post(() -> contentScroller.scrollTo(0, returnScrollY));
            return;
        }
        if (showingDetail) {
            showingDetail = false;
            pendingFocusRestoreTag = detailReturnFocusTag;
            detailReturnFocusTag = "";
            if (!breadcrumbs.isEmpty()) {
                pendingListingRestoreY = detailReturnScrollY;
                showCollectionContents(breadcrumbs.get(breadcrumbs.size() - 1));
            } else if (libraryMode) {
                pendingListingRestoreY = detailReturnScrollY;
                openLibrary(currentLibrary);
            } else if (lastSearchQuery != null) {
                pendingListingRestoreY = detailReturnScrollY;
                performSearch(lastSearchQuery);
            } else {
                loadHome();
            }
            return;
        }
        if (!breadcrumbs.isEmpty()) {
            breadcrumbs.remove(breadcrumbs.size() - 1);
            pendingFocusRestoreTag = breadcrumbFocusTags.isEmpty()
                    ? "" : breadcrumbFocusTags.remove(breadcrumbFocusTags.size() - 1);
            int returnScrollY = breadcrumbScrollPositions.isEmpty()
                    ? 0 : breadcrumbScrollPositions.remove(breadcrumbScrollPositions.size() - 1);
            pendingListingRestoreY = returnScrollY;
            if (breadcrumbs.isEmpty()) {
                if (libraryMode) openLibrary(currentLibrary);
                else if (lastSearchQuery != null) {
                    pendingListingRestoreY = returnScrollY;
                    performSearch(lastSearchQuery);
                }
                else loadHome();
            } else {
                JSONObject parent = breadcrumbs.get(breadcrumbs.size() - 1);
                showCollectionContents(parent);
            }
            return;
        }
        // Ya estamos en Inicio: en vez de reconstruir toda la pantalla, dejamos la app en segundo plano
        // (se reanuda al instante, sin intro ni recarga).
        if ("home".equals(selectedSection) && backButton != null
                && backButton.getVisibility() == View.GONE && !showingProfiles) {
            moveTaskToBack(true);
            return;
        }
        loadHome();
    }
}
