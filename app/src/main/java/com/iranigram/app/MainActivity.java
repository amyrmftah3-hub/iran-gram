package com.amyrmftah3.irangram;

import android.Manifest;
import android.app.Activity;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.IntentFilter;
import android.os.Environment;
import android.provider.Settings;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.pm.PackageManager;
import android.content.Intent;
import android.provider.ContactsContract;
import android.database.Cursor;
import org.json.JSONArray;
import org.json.JSONObject;
import android.net.Uri;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.http.SslError;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.ValueCallback;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.webkit.WebViewAssetLoader;

public class MainActivity extends Activity {
    private static final int MEDIA_PERMISSION_REQUEST = 41;
    private static final int NOTIFICATION_PERMISSION_REQUEST = 43;
    private static final int CONTACTS_PERMISSION_REQUEST = 44;
    private static final String NOTIFICATION_CHANNEL_ID = "irangram_messages";
    private int nextNotificationId = 1000;
    private static final int FILE_CHOOSER_REQUEST = 42;
    private static final String APP_URL = "https://appassets.androidplatform.net/assets/app.html?v=1.3.27";
    private static final String LIVE_APP_URL = "https://amyrmftah3-hub.github.io/iran-gram/app.html";
    private static final String RELEASE_API = "https://api.github.com/repos/amyrmftah3-hub/iran-gram/releases/latest";
    private static final String RELEASE_DOWNLOAD_PREFIX = "https://github.com/amyrmftah3-hub/iran-gram/releases/download/";
    private static final String UPDATE_PREFS = "irangram_updates";
    private static final String UPDATE_DOWNLOAD_ID = "download_id";
    private static final String APK_MIME = "application/vnd.android.package-archive";
    private final ExecutorService updateExecutor = Executors.newSingleThreadExecutor();
    private boolean updateReceiverRegistered = false;
    private final BroadcastReceiver updateDownloadReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!DownloadManager.ACTION_DOWNLOAD_COMPLETE.equals(intent.getAction())) return;
            long completedId = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L);
            long expectedId = getSharedPreferences(UPDATE_PREFS, MODE_PRIVATE).getLong(UPDATE_DOWNLOAD_ID, -1L);
            if (completedId != expectedId) return;
            DownloadManager manager = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
            DownloadManager.Query query = new DownloadManager.Query().setFilterById(completedId);
            android.database.Cursor cursor = manager == null ? null : manager.query(query);
            boolean success = false;
            try {
                if (cursor != null && cursor.moveToFirst()) {
                    int status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                    success = status == DownloadManager.STATUS_SUCCESSFUL;
                }
            } finally { if (cursor != null) cursor.close(); }
            if (webView != null) {
                final boolean downloaded = success;
                webView.post(() -> webView.evaluateJavascript(
                    downloaded ? "window.onIranGramUpdateDownloaded && window.onIranGramUpdateDownloaded()"
                               : "window.onIranGramUpdateFailed && window.onIranGramUpdateFailed()",
                    null));
            }
        }
    };
    private static final int NAVY = Color.rgb(7, 22, 55);

    private FrameLayout root;
    private WebView webView;
    private WebViewAssetLoader assetLoader;
    private ValueCallback<Uri[]> filePathCallback;
    private LinearLayout loadingPanel;
    private TextView statusText;
    private ProgressBar progressBar;
    private Button retryButton;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean pageLoaded = false;
    private PermissionRequest pendingWebPermission;
    private String[] pendingAndroidPermissions = new String[0];

    private final Runnable loadTimeout = () -> {
        if (!pageLoaded && !tryLoadBundledFallback()) showError("بارگذاری ایرانگرام بیشتر از حد معمول طول کشید. اتصال اینترنت را بررسی کن و دوباره بزن.");
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(NAVY);
        getWindow().setNavigationBarColor(NAVY);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), true);
        buildScreen();
        createWebView();
        registerUpdateReceiver();
        if (savedInstanceState != null) {
            Bundle webState = savedInstanceState.getBundle("web_state");
            if (webState != null && webView.restoreState(webState) != null) {
                showLoading("در حال بازگردانی ایرانگرام...");
                handler.postDelayed(loadTimeout, 30000);
                return;
            }
        }
        loadApp();
    }

    private void buildScreen() {
        root = new FrameLayout(this);
        root.setBackgroundColor(NAVY);
        setContentView(root);

        loadingPanel = new LinearLayout(this);
        loadingPanel.setOrientation(LinearLayout.VERTICAL);
        loadingPanel.setGravity(Gravity.CENTER);
        loadingPanel.setPadding(32, 32, 32, 32);
        loadingPanel.setBackgroundColor(NAVY);

        TextView mark = new TextView(this);
        mark.setText("✈");
        mark.setTextColor(Color.WHITE);
        mark.setTextSize(54);
        mark.setGravity(Gravity.CENTER);
        loadingPanel.addView(mark, new LinearLayout.LayoutParams(-2, -2));

        TextView title = new TextView(this);
        title.setText("ایران‌گرام");
        title.setTextColor(Color.WHITE);
        title.setTextSize(27);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-2, -2);
        titleParams.topMargin = 12;
        loadingPanel.addView(title, titleParams);

        statusText = new TextView(this);
        statusText.setText("در حال اتصال به ایرانگرام...");
        statusText.setTextColor(Color.rgb(205, 222, 245));
        statusText.setTextSize(14);
        statusText.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(-1, -2);
        statusParams.topMargin = 18;
        loadingPanel.addView(statusText, statusParams);

        progressBar = new ProgressBar(this);
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(180, -2);
        progressParams.topMargin = 22;
        loadingPanel.addView(progressBar, progressParams);

        retryButton = new Button(this);
        retryButton.setText("تلاش دوباره");
        retryButton.setOnClickListener(v -> loadApp());
        LinearLayout.LayoutParams retryParams = new LinearLayout.LayoutParams(-2, -2);
        retryParams.topMargin = 18;
        loadingPanel.addView(retryButton, retryParams);
        retryButton.setVisibility(View.GONE);

        root.addView(loadingPanel, new FrameLayout.LayoutParams(-1, -1));
    }

    private void createWebView() {
        webView = new WebView(this);
        webView.setBackgroundColor(NAVY);
        WebSettings settings = webView.getSettings();
        webView.addJavascriptInterface(new AndroidNotificationBridge(), "IranGramAndroid");
        assetLoader = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setAllowFileAccess(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        CookieManager.getInstance().setAcceptCookie(true);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public android.webkit.WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return assetLoader.shouldInterceptRequest(request.getUrl());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (isTrustedAppUrl(uri.toString())) return false;
                if (request.isForMainFrame()) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, uri)); }
                    catch (Exception ignored) {}
                    return true;
                }
                return false;
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                pageLoaded = false;
                showLoading("در حال باز کردن ایرانگرام...");
                handler.removeCallbacks(loadTimeout);
                handler.postDelayed(loadTimeout, 30000);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                pageLoaded = true;
                handler.removeCallbacks(loadTimeout);
                loadingPanel.setVisibility(View.GONE);
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                super.onReceivedError(view, request, error);
                if (request.isForMainFrame()) {
                    handler.removeCallbacks(loadTimeout);
                    if (!tryLoadBundledFallback()) showError("اتصال به سرور برقرار نشد. اینترنت را بررسی کن و دوباره تلاش کن.");
                }
            }

            @Override
            public void onReceivedHttpError(WebView view, WebResourceRequest request, android.webkit.WebResourceResponse response) {
                super.onReceivedHttpError(view, request, response);
                if (request.isForMainFrame()) {
                    handler.removeCallbacks(loadTimeout);
                    if (!tryLoadBundledFallback()) showError("سرور ایرانگرام پاسخ مناسب نداد (کد " + response.getStatusCode() + "). دوباره تلاش کن.");
                }
            }

            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler sslHandler, SslError error) {
                sslHandler.cancel();
                handler.removeCallbacks(loadTimeout);
                if (!tryLoadBundledFallback()) showError("اتصال امن برقرار نشد. تاریخ و ساعت گوشی و اینترنت را بررسی کن.");
            }

            @Override
            public boolean onRenderProcessGone(WebView view, android.webkit.RenderProcessGoneDetail detail) {
                handler.removeCallbacks(loadTimeout);
                pageLoaded = false;
                if (filePathCallback != null) {
                    filePathCallback.onReceiveValue(null);
                    filePathCallback = null;
                }
                if (pendingWebPermission != null) {
                    try { pendingWebPermission.deny(); } catch (Exception ignored) {}
                    pendingWebPermission = null;
                }
                if (view != null) {
                    try { view.stopLoading(); } catch (Exception ignored) {}
                    if (root != null) root.removeView(view);
                    try { view.setWebViewClient(null); view.setWebChromeClient(null); } catch (Exception ignored) {}
                    view.destroy();
                }
                webView = null;
                createWebView();
                showError("بخش نمایش برنامه متوقف شد؛ دوباره تلاش کن تا با یک نمونه تازه راه‌اندازی شود.");
                return true;
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (filePathCallback != null) filePathCallback.onReceiveValue(null);
                filePathCallback = callback;
                try {
                    java.util.LinkedHashSet<String> accepted = new java.util.LinkedHashSet<>();
                    String[] acceptTypes = params.getAcceptTypes();
                    if (acceptTypes != null) {
                        for (String value : acceptTypes) {
                            if (value == null) continue;
                            for (String type : value.split(",")) {
                                String clean = type.trim().toLowerCase(java.util.Locale.ROOT);
                                if (clean.contains("/")) accepted.add(clean);
                            }
                        }
                    }
                    String mime = accepted.isEmpty() ? "*/*" : (accepted.size() == 1 ? accepted.iterator().next() : "*/*");
                    Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    picker.addCategory(Intent.CATEGORY_OPENABLE);
                    picker.setType(mime);
                    if (accepted.size() > 1) picker.putExtra(Intent.EXTRA_MIME_TYPES, accepted.toArray(new String[0]));
                    if (params.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE) picker.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                    picker.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivityForResult(Intent.createChooser(picker, "انتخاب عکس، ویدئو یا فایل"), FILE_CHOOSER_REQUEST);
                    return true;
                } catch (Exception firstError) {
                    try {
                        Intent picker = new Intent(Intent.ACTION_GET_CONTENT);
                        picker.addCategory(Intent.CATEGORY_OPENABLE);
                        picker.setType("*/*");
                        picker.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        if (params.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE) picker.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                        startActivityForResult(Intent.createChooser(picker, "انتخاب فایل"), FILE_CHOOSER_REQUEST);
                        return true;
                    } catch (Exception secondError) {
                        if (filePathCallback != null) filePathCallback.onReceiveValue(null);
                        filePathCallback = null;
                        Toast.makeText(MainActivity.this, "باز کردن گالری یا فایل‌گزین ممکن نشد؛ دوباره تلاش کن.", Toast.LENGTH_LONG).show();
                        return true;
                    }
                }
            }

            @Override
            public void onPermissionRequest(PermissionRequest request) {
                runOnUiThread(() -> {
                    boolean needsAudio = false, needsVideo = false;
                    for (String resource : request.getResources()) {
                        if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(resource)) needsAudio = true;
                        if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(resource)) needsVideo = true;
                    }
                    boolean audioOk = !needsAudio || ContextCompat.checkSelfPermission(MainActivity.this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
                    boolean videoOk = !needsVideo || ContextCompat.checkSelfPermission(MainActivity.this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
                    if (audioOk && videoOk) {
                        request.grant(request.getResources());
                    } else {
                        pendingWebPermission = request;
                        java.util.ArrayList<String> needed = new java.util.ArrayList<>();
                        if (needsAudio && !audioOk) needed.add(Manifest.permission.RECORD_AUDIO);
                        if (needsVideo && !videoOk) needed.add(Manifest.permission.CAMERA);
                        pendingAndroidPermissions = needed.toArray(new String[0]);
                        ActivityCompat.requestPermissions(MainActivity.this, pendingAndroidPermissions, MEDIA_PERMISSION_REQUEST);
                    }
                });
            }

            @Override
            public void onPermissionRequestCanceled(PermissionRequest request) {
                if (pendingWebPermission == request) pendingWebPermission = null;
            }
        });

        root.addView(webView, 0, new FrameLayout.LayoutParams(-1, -1));
    }

    private boolean isTrustedAppUrl(String value) {
        if (value == null) return false;
        Uri uri = Uri.parse(value);
        String scheme = uri.getScheme();
        String host = uri.getHost();
        String path = uri.getPath() == null ? "" : uri.getPath();
        boolean localAsset = "https".equalsIgnoreCase(scheme)
                && "appassets.androidplatform.net".equalsIgnoreCase(host)
                && path.startsWith("/assets/");
        boolean liveWebsite = "https".equalsIgnoreCase(scheme)
                && "amyrmftah3-hub.github.io".equalsIgnoreCase(host)
                && path.startsWith("/iran-gram/");
        return localAsset || liveWebsite;
    }

    private boolean isTrustedLocalPage() {
        // The bridge is available only to the bundled app or the exact HTTPS GitHub Pages app origin.
        if (Looper.myLooper() != Looper.getMainLooper() || isFinishing() || isDestroyed()) return false;
        WebView current = webView;
        return current != null && isTrustedAppUrl(current.getUrl());
    }

    private boolean tryLoadBundledFallback() {
        if (webView == null) return false;
        String currentUrl = webView.getUrl();
        if (currentUrl == null || !currentUrl.startsWith(LIVE_APP_URL)) return false;
        webView.stopLoading();
        webView.loadUrl(APP_URL);
        return true;
    }

    private final class AndroidNotificationBridge {
        @JavascriptInterface
        public void requestContacts() {
            runOnUiThread(() -> {
                if (!isTrustedLocalPage()) return;
                if (ContextCompat.checkSelfPermission(MainActivity.this, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) sendContactsToWeb();
                else ActivityCompat.requestPermissions(MainActivity.this, new String[]{Manifest.permission.READ_CONTACTS}, CONTACTS_PERMISSION_REQUEST);
            });
        }

        @JavascriptInterface
        public void dialNumber(String number) {
            String safe = number == null ? "" : number.replaceAll("[^0-9+*#]", "");
            if (safe.isEmpty() || safe.length() > 32) return;
            runOnUiThread(() -> {
                if (!isTrustedLocalPage()) return;
                try { startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(safe)))); }
                catch (Exception e) { Toast.makeText(MainActivity.this, "بازکردن شماره‌گیر ممکن نشد.", Toast.LENGTH_SHORT).show(); }
            });
        }

        @JavascriptInterface
        public void requestPermission() {
            runOnUiThread(() -> {
                if (!isTrustedLocalPage()) return;
                requestNativeNotificationPermission();
            });
        }

        @JavascriptInterface
        public void showNotification(String title, String body) {
            runOnUiThread(() -> {
                if (!isTrustedLocalPage()) return;
                showNativeNotification(title, body);
            });
        }

        @JavascriptInterface
        public void checkForUpdates() {
            // JavascriptInterface methods run on a WebView bridge thread.
            // Read WebView state only on the UI thread to avoid Java bridge exceptions.
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || webView == null) return;
                if (!isTrustedLocalPage()) return;
                try {
                    if (!updateExecutor.isShutdown()) {
                        updateExecutor.execute(() -> fetchLatestRelease());
                    }
                } catch (RuntimeException error) {
                    android.util.Log.w("IranGramUpdater", "Could not queue update check", error);
                }
            });
        }

        @JavascriptInterface
        public void downloadUpdate(String downloadUrl) {
            if (downloadUrl == null || !downloadUrl.startsWith(RELEASE_DOWNLOAD_PREFIX)
                    || !downloadUrl.endsWith("/app-release.apk")) {
                runOnUiThread(() -> Toast.makeText(MainActivity.this, "لینک به‌روزرسانی معتبر نیست.", Toast.LENGTH_LONG).show());
                return;
            }
            runOnUiThread(() -> {
                if (!isTrustedLocalPage()) return;
                startUpdateDownload(downloadUrl);
            });
        }

        @JavascriptInterface
        public void installDownloadedUpdate() {
            runOnUiThread(() -> {
                if (!isTrustedLocalPage()) return;
                installDownloadedUpdateNow();
            });
        }
    }

    private void registerUpdateReceiver() {
        if (updateReceiverRegistered) return;
        ContextCompat.registerReceiver(this, updateDownloadReceiver,
                new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
                ContextCompat.RECEIVER_EXPORTED);
        updateReceiverRegistered = true;
    }

    private void fetchLatestRelease() {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(RELEASE_API).openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(9000);
            connection.setReadTimeout(9000);
            connection.setRequestProperty("Accept", "application/vnd.github+json");
            connection.setRequestProperty("User-Agent", "IranGram-Android-Updater");
            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) return;
            StringBuilder response = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream(), "UTF-8"))) {
                String line;
                while ((line = reader.readLine()) != null) response.append(line);
            }
            JSONObject release = new JSONObject(response.toString());
            String body = release.optString("body", "");
            Matcher matcher = Pattern.compile("(?im)^\\s*Version code\\s*:\\s*(\\d+)\\s*$").matcher(body);
            if (!matcher.find()) return;
            int latestVersionCode = Integer.parseInt(matcher.group(1));
            android.content.pm.PackageInfo installedInfo = getPackageManager().getPackageInfo(getPackageName(), 0);
            long installedVersionCode = Build.VERSION.SDK_INT >= 28
                    ? installedInfo.getLongVersionCode() : installedInfo.versionCode;
            if (latestVersionCode <= installedVersionCode) return;
            JSONArray assets = release.optJSONArray("assets");
            if (assets == null) return;
            JSONObject apk = null;
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.optJSONObject(i);
                if (asset != null && "app-release.apk".equals(asset.optString("name"))) { apk = asset; break; }
            }
            if (apk == null) return;
            String downloadUrl = apk.optString("browser_download_url", "");
            if (!downloadUrl.startsWith(RELEASE_DOWNLOAD_PREFIX) || !downloadUrl.endsWith("/app-release.apk")) return;
            JSONObject payload = new JSONObject();
            payload.put("versionName", release.optString("name", release.optString("tag_name", "نسخه جدید")));
            payload.put("versionCode", latestVersionCode);
            payload.put("downloadUrl", downloadUrl);
            payload.put("size", apk.optLong("size", 0));
            payload.put("releaseNotes", body);
            runOnUiThread(() -> {
                if (webView != null) webView.evaluateJavascript(
                    "window.onIranGramUpdateAvailable && window.onIranGramUpdateAvailable(" + payload.toString() + ")", null);
            });
        } catch (Exception error) {
            android.util.Log.w("IranGramUpdater", "Update check failed", error);
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private void startUpdateDownload(String downloadUrl) {
        try {
            DownloadManager manager = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
            if (manager == null) throw new IllegalStateException("Download service unavailable");
            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(downloadUrl));
            request.setTitle("به‌روزرسانی ایرانگرام");
            request.setDescription("در حال دریافت نسخه جدید ایرانگرام");
            request.setMimeType(APK_MIME);
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            request.setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS,
                    "IranGram-update-" + System.currentTimeMillis() + ".apk");
            long id = manager.enqueue(request);
            getSharedPreferences(UPDATE_PREFS, MODE_PRIVATE).edit().putLong(UPDATE_DOWNLOAD_ID, id).apply();
            Toast.makeText(this, "دانلود به‌روزرسانی شروع شد؛ می‌توانی به استفاده از برنامه ادامه بدهی.", Toast.LENGTH_LONG).show();
        } catch (Exception error) {
            android.util.Log.e("IranGramUpdater", "Could not start APK download", error);
            Toast.makeText(this, "شروع دانلود به‌روزرسانی ممکن نشد؛ دوباره تلاش کن.", Toast.LENGTH_LONG).show();
        }
    }

    private void installDownloadedUpdateNow() {
        long id = getSharedPreferences(UPDATE_PREFS, MODE_PRIVATE).getLong(UPDATE_DOWNLOAD_ID, -1L);
        if (id < 0) {
            Toast.makeText(this, "فایل به‌روزرسانی پیدا نشد؛ دوباره دانلود کن.", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            DownloadManager manager = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
            if (manager == null) throw new IllegalStateException("Download service unavailable");
            android.database.Cursor cursor = manager.query(new DownloadManager.Query().setFilterById(id));
            boolean success = false;
            try {
                if (cursor != null && cursor.moveToFirst()) {
                    success = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) == DownloadManager.STATUS_SUCCESSFUL;
                }
            } finally { if (cursor != null) cursor.close(); }
            if (!success) {
                Toast.makeText(this, "دانلود هنوز کامل نشده یا ناموفق بوده است.", Toast.LENGTH_LONG).show();
                return;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !getPackageManager().canRequestPackageInstalls()) {
                Intent settings = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getPackageName()));
                startActivity(settings);
                Toast.makeText(this, "اجازه نصب از ایرانگرام را فعال کن و دوباره روی نصب بزن.", Toast.LENGTH_LONG).show();
                return;
            }
            Uri apkUri = manager.getUriForDownloadedFile(id);
            if (apkUri == null) throw new IllegalStateException("Downloaded APK URI unavailable");
            Intent install = new Intent(Intent.ACTION_VIEW);
            install.setDataAndType(apkUri, APK_MIME);
            install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(install);
        } catch (Exception error) {
            android.util.Log.e("IranGramUpdater", "Could not launch APK installer", error);
            Toast.makeText(this, "باز کردن نصب‌کننده اندروید ممکن نشد.", Toast.LENGTH_LONG).show();
        }
    }

    private void sendContactsToWeb() {
        if (webView == null) return;
        JSONArray contacts = new JSONArray();
        Cursor cursor = null;
        try {
            cursor = getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER},
                null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE NOCASE ASC");
            if (cursor != null) {
                java.util.HashSet<String> seen = new java.util.HashSet<>();
                while (cursor.moveToNext() && contacts.length() < 5000) {
                    String name = cursor.getString(0), number = cursor.getString(1);
                    if (number == null || number.trim().isEmpty()) continue;
                    String key = number.replaceAll("[^0-9]", "");
                    if (key.isEmpty() || !seen.add(key)) continue;
                    JSONObject item = new JSONObject();
                    item.put("name", name == null ? "" : name);
                    item.put("phone", number);
                    contacts.put(item);
                }
            }
        } catch (Exception e) { android.util.Log.e("IranGram", "Reading contacts failed", e); }
        finally { if (cursor != null) cursor.close(); }
        String payload = contacts.toString();
        webView.post(() -> webView.evaluateJavascript("window.onIranGramContacts && window.onIranGramContacts(" + JSONObject.quote(payload) + ");", null));
    }

    private void requestNativeNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFICATION_PERMISSION_REQUEST);
        } else {
            ensureNotificationChannel();
            Toast.makeText(this, "اعلان‌های ایرانگرام فعال است.", Toast.LENGTH_SHORT).show();
        }
    }

    private void ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                NotificationChannel channel = new NotificationChannel(NOTIFICATION_CHANNEL_ID, "پیام‌های ایرانگرام", NotificationManager.IMPORTANCE_DEFAULT);
                channel.setDescription("اعلان پیام‌های جدید ایرانگرام");
                manager.createNotificationChannel(channel);
            }
        }
    }

    private void showNativeNotification(String title, String body) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        ensureNotificationChannel();
        Intent openIntent = new Intent(this, MainActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(this, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, NOTIFICATION_CHANNEL_ID)
                : new Notification.Builder(this);
        builder.setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title == null || title.trim().isEmpty() ? "ایرانگرام" : title.substring(0, Math.min(title.length(), 80)))
                .setContentText(body == null ? "پیام جدید" : body.substring(0, Math.min(body.length(), 180)))
                .setAutoCancel(true)
                .setContentIntent(pendingIntent);
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager != null) manager.notify(nextNotificationId++, builder.build());
    }

    private void showLoading(String message) {
        statusText.setText(message);
        progressBar.setVisibility(View.VISIBLE);
        retryButton.setVisibility(View.GONE);
        loadingPanel.setVisibility(View.VISIBLE);
    }

    private void showError(String message) {
        pageLoaded = false;
        statusText.setText(message);
        progressBar.setVisibility(View.GONE);
        retryButton.setVisibility(View.VISIBLE);
        loadingPanel.setVisibility(View.VISIBLE);
    }

    private void loadApp() {
        if (webView == null) return;
        pageLoaded = false;
        showLoading("در حال اتصال به ایرانگرام...");
        handler.removeCallbacks(loadTimeout);
        handler.postDelayed(loadTimeout, 30000);
        java.util.HashMap<String, String> headers = new java.util.HashMap<>();
        headers.put("Cache-Control", "no-cache");
        headers.put("Pragma", "no-cache");
        webView.loadUrl(LIVE_APP_URL + "?live=" + System.currentTimeMillis(), headers);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == FILE_CHOOSER_REQUEST) {
            if (filePathCallback != null) {
                Uri[] results = null;
                if (resultCode == Activity.RESULT_OK && data != null) {
                    results = WebChromeClient.FileChooserParams.parseResult(resultCode, data);
                    if ((results == null || results.length == 0) && data.getClipData() != null) {
                        android.content.ClipData clip = data.getClipData();
                        results = new Uri[clip.getItemCount()];
                        for (int i = 0; i < clip.getItemCount(); i++) results[i] = clip.getItemAt(i).getUri();
                    }
                    if ((results == null || results.length == 0) && data.getData() != null) results = new Uri[]{data.getData()};
                }
                ValueCallback<Uri[]> callback = filePathCallback;
                filePathCallback = null;
                callback.onReceiveValue(results);
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == CONTACTS_PERMISSION_REQUEST) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) sendContactsToWeb();
            else if (webView != null) webView.evaluateJavascript("window.onIranGramContacts && window.onIranGramContacts('[]')", null);
            return;
        }
        if (requestCode == NOTIFICATION_PERMISSION_REQUEST) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                ensureNotificationChannel();
                Toast.makeText(this, "اعلان‌های ایرانگرام فعال شد.", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "اجازه اعلان داده نشد.", Toast.LENGTH_SHORT).show();
            }
            return;
        }
        if (requestCode == MEDIA_PERMISSION_REQUEST && pendingWebPermission != null) {
            boolean allGranted = grantResults.length == pendingAndroidPermissions.length;
            for (int result : grantResults) if (result != PackageManager.PERMISSION_GRANTED) allGranted = false;
            pendingAndroidPermissions = new String[0];
            if (allGranted) pendingWebPermission.grant(pendingWebPermission.getResources());
            else {
                pendingWebPermission.deny();
                Toast.makeText(this, "برای تماس، دسترسی میکروفون و دوربین لازم است.", Toast.LENGTH_LONG).show();
            }
            pendingWebPermission = null;
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (webView != null) {
            Bundle webState = new Bundle();
            webView.saveState(webState);
            outState.putBundle("web_state", webState);
        }
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(loadTimeout);
        if (updateReceiverRegistered) { try { unregisterReceiver(updateDownloadReceiver); } catch (Exception ignored) {} updateReceiverRegistered = false; }
        updateExecutor.shutdownNow();
        if (filePathCallback != null) { filePathCallback.onReceiveValue(null); filePathCallback = null; }
        if (webView != null) {
            webView.stopLoading();
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}
