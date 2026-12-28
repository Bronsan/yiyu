package com.yiyu.app;

import android.Manifest;
import android.app.Activity;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.Window;
import android.view.WindowInsetsController;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;

/**
 * 忆隅 · Android 主界面（v0.3 WebView 壳 + 原生小组件 / 实时更新通知）
 *
 * 页面：assets/www/index.html（构建时由 Gradle 从仓库根目录同步）+ assets/www/three.module.js（r160，本地内置），
 *      从 https://appassets.androidplatform.net/assets/www/index.html 加载，shouldInterceptRequest 直接从 assets 返回，离线、无 INTERNET 权限。
 * 桥接：addJavascriptInterface → window.YiyuBridge（pushState / onReady）；原生按钮 → evaluateJavascript("__yiyuShell.action('…')")。
 * 文件选择（v0.3）：WebChromeClient.onShowFileChooser → 系统文件选择器 → 回传 content:// URI，供「导入课表 · 从文件选…」读取 .txt / .csv。
 * 启动：WebView 创建、状态栏设置都包了 try/catch —— 任何一步失败都不闪退，改为在屏幕上显示原因并写崩溃日志（files/crash.txt）。
 */
public class MainActivity extends Activity {
    private static final String TAG = "YiyuMain";
    private static final String HOST = "appassets.androidplatform.net";
    private static final String ASSET_PREFIX = "/assets/www/";
    private static final String START_URL = "https://" + HOST + ASSET_PREFIX + "index.html";
    private static final String BAR_COLOR = "#F1EDE5";   // 与原型学习场景的暖纸底一致

    public static final String ACTION_DO = "com.yiyu.app.action.DO";
    public static final String EXTRA_ACT = "act";
    private static final int REQ_NOTIFY = 1;
    private static final int REQ_FILE = 2;

    private WebView web;
    private volatile boolean pageReady = false;
    private String pendingAct = null;     // 小组件 / 通知按钮带进来的动作，等页面就绪后执行
    private ValueCallback<Uri[]> filePathCallback = null;   // 页面 <input type="file"> 的文件选择回调（一次一个）

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String first = actOf(getIntent());
        if (first != null) pendingAct = first;

        try {
            web = new WebView(this);
            web.setBackgroundColor(Color.parseColor(BAR_COLOR));

            WebSettings s = web.getSettings();
            s.setJavaScriptEnabled(true);
            s.setDomStorageEnabled(true);
            s.setMediaPlaybackRequiresUserGesture(false);
            s.setSupportZoom(false);
            s.setBuiltInZoomControls(false);
            s.setDisplayZoomControls(false);
            s.setAllowFileAccess(false);
            s.setAllowContentAccess(true);   // v0.3：文件选择器回传的 content:// URI 需要它才能被页面读取（仅用户主动选择的文件）
            s.setTextZoom(100);
            WebView.setWebContentsDebuggingEnabled(true);   // 调试：adb forward 后桌面 chrome://inspect 可看控制台

            web.addJavascriptInterface(new YiyuBridge(this), "YiyuBridge");

            web.setWebViewClient(new WebViewClient() {
                @Override
                public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                    Uri u = request.getUrl();
                    String method = request.getMethod();
                    // GET 与 HEAD 都要接：原型的 three.js 探活用的是 fetch(HEAD)
                    if (u != null && HOST.equals(u.getHost()) && ("GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method))) {
                        return serveAsset(u.getPath());
                    }
                    return null;   // 其他地址：没有 INTERNET 权限，外部请求自然失败（离线）
                }

                @Override
                public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                    return true;    // 壳内不允许跳转到外部页面
                }
            });

            /* v0.3：页面里的 <input type="file">（导入课表 · 从文件选…）→ 系统文件选择器；结果经 onActivityResult 回传 */
            web.setWebChromeClient(new WebChromeClient() {
                @Override
                public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                    if (filePathCallback != null) {
                        try { filePathCallback.onReceiveValue(null); } catch (Throwable ignored) {}
                    }
                    filePathCallback = callback;
                    try {
                        Intent i = params != null ? params.createIntent() : new Intent(Intent.ACTION_GET_CONTENT).setType("*/*");
                        startActivityForResult(Intent.createChooser(i, "选择课表文件（.txt / .csv）"), REQ_FILE);
                        return true;
                    } catch (Throwable t) {
                        Log.w(TAG, "file chooser failed", t);
                        filePathCallback = null;
                        return false;
                    }
                }
            });

            setContentView(web);
            try {
                setupBars();    // decor 已创建后再设状态栏，整体容错
            } catch (Throwable t) {
                Log.w(TAG, "setupBars failed", t);
            }
            web.loadUrl(START_URL);
        } catch (Throwable e) {
            // WebView 不可用（被禁用 / 数据损坏）或其它启动异常：不闪退，把原因显示在屏幕上并写日志
            showStartupError(e);
        }

        askNotificationPermission();
    }

    /* ---------- 页面桥接 ---------- */

    /** JS 线程调用：收到状态快照 → 存盘 → 刷新实时更新通知与桌面小组件 */
    void onWebState(String json) {
        final YiyuState st = YiyuState.fromJson(json);
        if (!st.has) return;
        final Context app = getApplicationContext();
        st.save(app);
        runOnUiThread(() -> {
            YiyuNotify.update(app, st);
            YiyuWidgetBase.refreshAll(app);
        });
    }

    /** JS 调用：页面脚本就绪 → 执行挂起的动作，并主动拉一次最新状态 */
    void onWebReady() {
        runOnUiThread(() -> {
            pageReady = true;
            if (pendingAct != null) {
                String a = pendingAct;
                pendingAct = null;
                deliverAction(a);
            }
            if (web != null) {
                try {
                    web.evaluateJavascript("window.__yiyuShell && window.__yiyuShell.push()", null);
                } catch (Throwable ignored) {
                }
            }
        });
    }

    /** 把小组件 / 通知按钮的动作送进页面（__yiyuShell.action → UI.onWidgetAct，同一条确认通道） */
    void deliverAction(String a) {
        if (a == null || a.isEmpty()) return;
        if (web == null || !pageReady) {
            pendingAct = a;
            return;
        }
        try {
            web.evaluateJavascript("window.__yiyuShell && window.__yiyuShell.action(" + JSONObject.quote(a) + ")", null);
        } catch (Throwable t) {
            Log.w(TAG, "deliverAction failed", t);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        String a = actOf(intent);
        if (a != null) deliverAction(a);
    }

    private static String actOf(Intent i) {
        if (i == null) return null;
        String a = i.getStringExtra(EXTRA_ACT);
        return (a == null || a.isEmpty()) ? null : a;
    }

    /* ---------- 小组件 / 通知用的 PendingIntent ---------- */

    /** 点卡片主体：打开（或切回）App */
    static PendingIntent openIntent(Context c) {
        Intent i = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(c, 100, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** 点动作按钮：带动作回到 MainActivity（singleTask → 已在前台时走 onNewIntent，不重建页面） */
    static PendingIntent actionIntent(Context c, int req, String act) {
        Intent i = new Intent(c, MainActivity.class)
                .setAction(ACTION_DO)
                .putExtra(EXTRA_ACT, act)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(c, req, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /* ---------- 资源拦截 ---------- */

    /** 把 https://appassets.androidplatform.net/assets/www/x 映射到 assets/www/x */
    private WebResourceResponse serveAsset(String path) {
        if (path == null || !path.startsWith(ASSET_PREFIX)) return notFound();
        String rel = path.substring(ASSET_PREFIX.length());
        if (rel.isEmpty() || rel.contains("..")) return notFound();
        try {
            InputStream in = getAssets().open("www/" + rel);
            String mime = mimeOf(rel);
            String enc = (mime.startsWith("text/") || mime.equals("application/javascript") || mime.equals("application/json") || mime.equals("image/svg+xml")) ? "utf-8" : null;
            return new WebResourceResponse(mime, enc, in);
        } catch (IOException e) {
            return notFound();
        }
    }

    private static WebResourceResponse notFound() {
        return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", new HashMap<String, String>(), new ByteArrayInputStream(new byte[0]));
    }

    private static String mimeOf(String p) {
        String q = p.toLowerCase();
        if (q.endsWith(".html") || q.endsWith(".htm")) return "text/html";
        if (q.endsWith(".js") || q.endsWith(".mjs")) return "application/javascript";   // ES Module 必须是 JS MIME
        if (q.endsWith(".css")) return "text/css";
        if (q.endsWith(".json")) return "application/json";
        if (q.endsWith(".svg")) return "image/svg+xml";
        if (q.endsWith(".png")) return "image/png";
        if (q.endsWith(".jpg") || q.endsWith(".jpeg")) return "image/jpeg";
        if (q.endsWith(".webp")) return "image/webp";
        if (q.endsWith(".woff2")) return "font/woff2";
        return "application/octet-stream";
    }

    /* ---------- 状态栏 / 通知权限 / 兜底 ---------- */

    /** 状态栏 / 导航栏：暖纸底 + 深色图标 */
    private void setupBars() {
        Window w = getWindow();
        w.setStatusBarColor(Color.parseColor(BAR_COLOR));
        w.setNavigationBarColor(Color.parseColor(BAR_COLOR));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController c = w.getInsetsController();
            if (c != null) {
                int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                c.setSystemBarsAppearance(light, light);
            }
        } else {
            int flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            w.getDecorView().setSystemUiVisibility(flags);
        }
    }

    /** Android 13+ 发通知要运行时权限（只影响实时更新通知；不授予时其它功能照常） */
    private void askNotificationPermission() {
        try {
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFY);
            }
        } catch (Throwable ignored) {
        }
    }

    private void showStartupError(Throwable e) {
        String log = YiyuApp.writeCrash(this, e);
        try {
            TextView tv = new TextView(this);
            tv.setText("忆隅启动失败\n\n" + e + "\n\nWebView：" + YiyuApp.webViewVersion(this) + "\n\n" + log);
            tv.setTextSize(12);
            tv.setTextColor(Color.parseColor("#262D39"));
            tv.setPadding(48, 120, 48, 48);
            tv.setBackgroundColor(Color.parseColor("#F1EDE5"));
            tv.setTextIsSelectable(true);
            setContentView(tv);
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQ_FILE) {
            if (filePathCallback != null) {
                Uri[] res = null;
                if (resultCode == RESULT_OK && data != null && data.getData() != null) res = new Uri[]{ data.getData() };
                try { filePathCallback.onReceiveValue(res); } catch (Throwable ignored) {}
                filePathCallback = null;
            }
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack(); else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
