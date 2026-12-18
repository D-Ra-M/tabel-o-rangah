package ru.dram.tabel;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.WindowInsets;
import android.webkit.*;
import android.widget.Toast;
import java.io.*;
import java.nio.charset.StandardCharsets;

public final class MainActivity extends Activity {
    private static final String ORIGIN = "https://appassets.androidplatform.net/";
    private static final int IMPORT = 1, EXPORT = 2, ARCHIVE = 4;
    private final ArchiveWriter archive = new ArchiveWriter(this);
    private WebView web;
    private final String capability = java.util.UUID.randomUUID().toString();

    private void checkCaller(String supplied) {
        if (!capability.equals(supplied)) throw new SecurityException("Untrusted WebView caller");
    }

    private WebResourceResponse mainDocument() throws IOException {
        try (InputStream input = getAssets().open("index.html");
             ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = input.read(buf)) != -1) bytes.write(buf, 0, n);
            String html = bytes.toString("UTF-8").replace("__TABEL_CAPABILITY__", capability);
            return new WebResourceResponse("text/html", "UTF-8", 200, "OK",
                    java.util.Collections.singletonMap("Cache-Control", "no-store"),
                    new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)));
        }
    }
    private final VoiceSearch voice = new VoiceSearch(this);
    private final FolderBiometrics auth = new FolderBiometrics(this);
    private final TableShare share = new TableShare(this);

    void evaluate(String script) {
        if (!isFinishing() && !isDestroyed()) web.evaluateJavascript(script, null);
    }
    private ValueCallback<Uri[]> picker;
    private String pending;
    private volatile boolean ready;
    private boolean keyboardVisible;
    private volatile boolean restoring;

    private void updateKeyboard(boolean visible) {
        if (keyboardVisible == visible) return;
        keyboardVisible = visible;
        if (ready) notifyKeyboard();
    }

    private void notifyKeyboard() {
        web.evaluateJavascript("window.keyboardChanged?.(" + keyboardVisible + ")", null);
    }

    private Uri waiting;
    private final java.util.concurrent.ConcurrentMap<String,Uri> incoming =
        new java.util.concurrent.ConcurrentHashMap<>();

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        receive(intent);
    }

    @SuppressWarnings("deprecation")
    private void receive(Intent intent) {
        Uri uri;
        if (Intent.ACTION_VIEW.equals(intent.getAction())) uri = intent.getData();
        else if (Intent.ACTION_SEND.equals(intent.getAction())) {
            Object value = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            uri = value instanceof Uri ? (Uri)value : null;
        } else return;
        if (uri == null || !"content".equals(uri.getScheme())) {
            message("Не удалось открыть файл");
            return;
        }
        waiting = uri;
        deliver();
    }

    private void deliver() {
        if (!ready || waiting == null) return;
        String path = "/incoming/" + java.util.UUID.randomUUID();
        incoming.put(path,waiting);
        waiting = null;
        web.evaluateJavascript("window.openTableFile(" + org.json.JSONObject.quote(path) + ")", null);
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        restoring = state != null && state.getBoolean("tabelSession");
        new Thread(() -> ShareProvider.expire(getApplicationContext())).start();
        web = new WebView(this);
        android.widget.FrameLayout root = new android.widget.FrameLayout(this);
        root.addView(web);
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets edges = insets.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                updateKeyboard(insets.isVisible(WindowInsets.Type.ime()));
                view.setPadding(edges.left, edges.top, edges.right, edges.bottom);
                return WindowInsets.CONSUMED;
            });
        } else {
            // Before API 30 adjustResize reports the keyboard through the visible window frame.
            android.graphics.Rect visible = new android.graphics.Rect();
            int threshold = Math.round(100 * getResources().getDisplayMetrics().density);
            root.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
                root.getWindowVisibleDisplayFrame(visible);
                updateKeyboard(root.getRootView().getHeight() - visible.bottom > threshold);
            });
        }
        setContentView(root);
        WebSettings settings = web.getSettings();
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setBlockNetworkLoads(true);
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageStarted(WebView view, String url, android.graphics.Bitmap icon) {
                if ((ORIGIN + "index.html").equals(url)) ready = false;
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return request.isForMainFrame() || !request.getUrl().toString().startsWith(ORIGIN);
            }

            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String path = uri.getPath();
                if (uri.toString().startsWith(ORIGIN) && path != null && !path.contains("..")) {
                    try {
                        if (request.isForMainFrame() && (ORIGIN + "index.html").equals(uri.toString()))
                            return mainDocument();
                        Uri source = incoming.remove(path);
                        if (source != null) {
                            InputStream input = getContentResolver().openInputStream(source);
                            if (input == null) throw new IOException();
                            return new WebResourceResponse("application/json", "UTF-8", 200, "OK",
                                java.util.Collections.singletonMap("Cache-Control", "no-store"), input);
                        }
                        return new WebResourceResponse(mime(path), null, getAssets().open(path.substring(1)));
                    } catch (IOException | RuntimeException ignored) { }
                }
                return new WebResourceResponse("text/plain", "UTF-8", 404, "Missing", null, null);
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> result,
                                                       FileChooserParams params) {
                if (picker != null) picker.onReceiveValue(null);
                picker = result;
                String type = "*/*";
                for (String accept : params.getAcceptTypes()) {
                    if (accept.contains("image/")) type = "image/*";
                }
                Intent intent = document(Intent.ACTION_OPEN_DOCUMENT, type);
                if (!launch(intent, IMPORT)) {
                    picker = null;
                    result.onReceiveValue(null);
                }
                return true;
            }
        });
        web.addJavascriptInterface(new Files(), "NativeFiles");
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::handleBack);
        }
        if (state == null) receive(getIntent());
        web.loadUrl(ORIGIN + "index.html");
    }

    private static String mime(String path) {
        if (path.endsWith(".js")) return "application/javascript";
        if (path.endsWith(".css")) return "text/css";
        if (path.endsWith(".svg")) return "image/svg+xml";
        if (path.endsWith(".png")) return "image/png";
        if (path.endsWith(".webmanifest")) return "application/manifest+json";
        if (path.endsWith(".html")) return "text/html";
        return "application/octet-stream";
    }

    private Intent document(String action, String type) {
        return new Intent(action).addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_LOCAL_ONLY, true).setType(type);
    }

    private boolean launch(Intent intent, int code) {
        try {
            startActivityForResult(intent, code);
            return true;
        } catch (android.content.ActivityNotFoundException e) {
            message("Не удалось открыть приложение для выбора файлов");
            return false;
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        if (code == 3 && results.length > 0 && results[0] == 0) voice.listenOffline();
    }

    void pickArchiveDestination() {
        if (isFinishing() || isDestroyed() || !launch(document(Intent.ACTION_CREATE_DOCUMENT,
                "application/octet-stream").putExtra(Intent.EXTRA_TITLE, "Табель.tabel"), ARCHIVE))
            archive.cancel();
    }

    public final class Files {
        @JavascriptInterface public boolean beginArchive(String caller) {
            checkCaller(caller);
            return archive.begin();
        }
        @JavascriptInterface public boolean archiveChunk(String caller, String chunk) {
            checkCaller(caller);
            return archive.chunk(chunk);
        }
        @JavascriptInterface public boolean finishArchive(String caller) {
            checkCaller(caller);
            return archive.finish();
        }
        @JavascriptInterface public void cancelArchive(String caller) {
            checkCaller(caller);
            archive.cancel();
        }
        @JavascriptInterface public boolean restoring(String caller) {
            checkCaller(caller); return restoring; }
        @JavascriptInterface public void privateScreen(String caller, boolean enabled) {
            checkCaller(caller);
            runOnUiThread(() -> {
                int flag = android.view.WindowManager.LayoutParams.FLAG_SECURE;
                if (enabled) getWindow().addFlags(flag);
                else getWindow().clearFlags(flag);
            });
        }
        @JavascriptInterface public String vaultKey(String caller, String envelope) {
            checkCaller(caller);
            return ready ? null : VaultKey.open(envelope);
        }
        @JavascriptInterface public void unlockFolder(String caller, int token) {
            checkCaller(caller);
            if (android.os.Build.VERSION.SDK_INT >= 28) runOnUiThread(() -> auth.authenticate(token));
        }

        @JavascriptInterface public void listen(String caller) {
            checkCaller(caller); runOnUiThread(voice::listenOffline); }

        @JavascriptInterface public boolean supportsBiometric(String caller) {
            checkCaller(caller); return auth.supportsBiometric(); }
        @JavascriptInterface public boolean stage(String caller, String name, String json, boolean first) {
            checkCaller(caller);
            return share.stage(name, json, first);
        }
        @JavascriptInterface public void send(String caller) {
            checkCaller(caller); share.send(); }

        @JavascriptInterface public void ready(String caller) {
            checkCaller(caller);
            runOnUiThread(() -> {
                restoring = false;
                ready = true;
                notifyKeyboard();
                deliver();
            });
        }

        @JavascriptInterface public void hideKeyboard(String caller) {
            checkCaller(caller);
            runOnUiThread(() -> {
                android.view.inputmethod.InputMethodManager keyboard =
                    getSystemService(android.view.inputmethod.InputMethodManager.class);
                keyboard.hideSoftInputFromWindow(web.getWindowToken(), 0);
            });
        }

        @JavascriptInterface public void save(String caller, String name, String json) {
            checkCaller(caller);
            runOnUiThread(() -> {
                if (pending != null || isFinishing() || isDestroyed()) return;
                pending = json;
                Intent intent = document(Intent.ACTION_CREATE_DOCUMENT, "application/json");
                intent.putExtra(Intent.EXTRA_TITLE, name);
                if (!launch(intent, EXPORT)) pending = null;
            });
        }
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        Uri uri = result == RESULT_OK && data != null ? data.getData() : null;
        if (uri != null && !"content".equals(uri.getScheme())) uri = null;
        if (code == IMPORT && picker != null) {
            picker.onReceiveValue(uri == null ? null : new Uri[]{uri});
            picker = null;
        } else if (code == ARCHIVE) {
            archive.deliver(uri);
        } else if (code == EXPORT) {
            String json = pending;
            pending = null;
            if (uri == null) return;
            if (json == null) {
                message("Сохранение прервано. Повторите экспорт.");
                return;
            }
            final Uri destination = uri;
            new Thread(() -> write(destination, json)).start();
        }
    }

    private void write(Uri uri, String json) {
        try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
            if (out == null) throw new IOException();
            out.write(json.getBytes(StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            message("Не удалось записать файл. Повторите экспорт.");
            return;
        }
        message("Файл сохранён");
    }

    void message(String text) {
        runOnUiThread(() -> Toast.makeText(this, text, Toast.LENGTH_LONG).show());
    }

    @Override public void onBackPressed() { handleBack(); }

    private void handleBack() {
        web.evaluateJavascript("window.androidBack && window.androidBack()", handled -> {
            if (!"true".equals(handled)) moveTaskToBack(true);
        });
    }

    @Override protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean("tabelSession", true);
    }

    @Override protected void onPause() {
        if (ready) evaluate("window.flushEditor?.()");
        super.onPause();
    }

    @Override protected void onStop() {
        super.onStop();
        // Let the system file picker return its result to the original editor.
        if (ready && picker == null) web.evaluateJavascript("window.leaveProtectedFolder?.()", null);
    }

    @Override protected void onDestroy() {
        if (picker != null) picker.onReceiveValue(null);
        archive.cancel();
        voice.destroy();
        auth.cancel();
        web.removeJavascriptInterface("NativeFiles");
        if (web.getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup)web.getParent()).removeView(web);
        web.destroy();
        super.onDestroy();
    }
}
