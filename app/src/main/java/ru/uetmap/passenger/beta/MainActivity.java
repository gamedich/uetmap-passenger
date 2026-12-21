package ru.uetmap.passenger.beta;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.webkit.GeolocationPermissions;
import android.webkit.HttpAuthHandler;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ProgressBar;
import android.widget.Toast;

public class MainActivity extends Activity {

    private WebView webView;
    private ProgressBar spinner;
    private static final String START_URL = "https://uet-map.ru/";
    private static final String OFFLINE_FALLBACK = "file:///android_asset/public_beta.html";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        webView = findViewById(R.id.webview);
        spinner = findViewById(R.id.loading_spinner);

        setupWebView();
        findViewById(R.id.movement_alert_settings).setOnClickListener(v -> showMovementSettings());

        if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{
                android.Manifest.permission.ACCESS_FINE_LOCATION,
                android.Manifest.permission.ACCESS_COARSE_LOCATION
            }, 101);
        }

        loadApp();
    }

    private static final int MOVEMENT_PERMISSION_REQUEST = 102;

    @Override
    protected void onResume() {
        super.onResume();
        MovementAlerts.resetIfPermissionOff(this);
        MovementAlerts.restoreScheduling(this);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (MovementAlerts.OPEN_MAP.equals(intent.getAction())) loadApp();
    }

    private void showMovementSettings() {
        boolean enabled = MovementAlerts.generation(this) != null;
        AlertDialog.Builder dialog = new AlertDialog.Builder(this)
                .setTitle("Уведомления о перекрытиях");
        if (enabled) {
            dialog.setMessage(MovementAlerts.canNotify(this)
                    ? "Уведомления включены. Android проверяет карту в фоне, возможны задержки."
                    : "Android отключил уведомления. Их можно разрешить в настройках приложения.");
            dialog.setNegativeButton("Отключить", (d, w) -> MovementAlerts.disable(this));
            if (!MovementAlerts.canNotify(this)) {
                dialog.setNeutralButton("Настройки Android", (d, w) -> showAndroidAlertSettings());
            }
            dialog.setPositiveButton("Готово", null);
        } else {
            dialog.setMessage("Сообщим о новых перекрытиях и о том, что запись снята с карты. "
                    + "Проверка работает в фоне примерно раз в 15 минут или реже.");
            dialog.setPositiveButton("Включить", (d, w) -> requestMovementAlerts());
            dialog.setNegativeButton("Не сейчас", null);
        }
        dialog.show();
    }

    private void showAndroidAlertSettings() {
        if (Build.VERSION.SDK_INT >= 26) {
            startActivity(new Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName())
                    .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, MovementAlerts.CHANNEL));
        } else {
            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.fromParts("package", getPackageName(), null)));
        }
    }

    private void requestMovementAlerts() {
        MovementAlerts.ensureChannel(this);
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, MOVEMENT_PERMISSION_REQUEST);
        } else if (!MovementAlerts.canNotify(this)) {
            showAndroidAlertSettings();
        } else {
            activateMovementAlerts();
        }
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == MOVEMENT_PERMISSION_REQUEST && results.length == 1
                && results[0] == PackageManager.PERMISSION_GRANTED) {
            activateMovementAlerts();
        }
    }

    private void activateMovementAlerts() {
        Toast.makeText(this, MovementAlerts.enable(this) ? "Уведомления включены"
                : "Не удалось включить уведомления", Toast.LENGTH_SHORT).show();
    }

    private void setupWebView() {
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setGeolocationEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback) {
                callback.invoke(origin, "https://uet-map.ru".equals(origin), false);
            }

            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (newProgress < 100) {
                    spinner.setVisibility(View.VISIBLE);
                } else {
                    spinner.setVisibility(View.GONE);
                }
            }
        });

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                // Неверный сертификат не допускается.
                handler.cancel();
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame() && !OFFLINE_FALLBACK.equals(request.getUrl().toString())) {
                    showBundledMap(view);
                }
            }

            @Override
            public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse error) {
                if (!request.isForMainFrame()) return;
                int code = error.getStatusCode();
                if (code < 500 || code >= 600) return;

                String failedUrl = request.getUrl().toString();
                boolean mapPage = START_URL.equals(failedUrl) || failedUrl.startsWith(START_URL + "?");
                if (mapPage) showBundledMap(view);
            }

            private void showBundledMap(WebView view) {
                view.loadUrl(OFFLINE_FALLBACK);
                Toast.makeText(MainActivity.this, "Офлайн-режим: запущено из памяти устройства", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private boolean isOnline() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        NetworkInfo netInfo = cm != null ? cm.getActiveNetworkInfo() : null;
        return netInfo != null && netInfo.isConnected();
    }

    private void loadApp() {
        if (isOnline()) {
            webView.loadUrl(START_URL);
        } else {
            webView.loadUrl(OFFLINE_FALLBACK);
        }
    }

    @Override
    public void onBackPressed() {
        if (webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }
}
