package com.yiyu.app;

import android.app.Application;
import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 忆隅 · Application
 *
 * 做两件事：
 *  1. 建通知渠道（实时更新通知用）；
 *  2. 装一个全局崩溃记录器：任何未捕获异常都会把堆栈写到
 *     Android/data/com.yiyu.app/files/crash.txt（外部可见）和 应用内部 files/crash.txt，
 *     然后交回系统默认处理。这样即使真机闪退，也能拿到日志定位。
 */
public class YiyuApp extends Application {
    private static final String TAG = "YiyuApp";

    @Override
    public void onCreate() {
        super.onCreate();
        try {
            YiyuNotify.ensureChannel(this);
        } catch (Throwable t) {
            Log.w(TAG, "create channel failed", t);
        }
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, e) -> {
            try {
                writeCrash(YiyuApp.this, e);
            } catch (Throwable ignored) {
            }
            if (prev != null) prev.uncaughtException(thread, e);
        });
    }

    /** 把异常堆栈追加写入崩溃日志（内部存储 + 外部私有目录各一份），返回写入内容 */
    public static String writeCrash(Context c, Throwable e) {
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        pw.println("time: " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()));
        pw.println("device: " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL + " / Android " + android.os.Build.VERSION.RELEASE + " (API " + android.os.Build.VERSION.SDK_INT + ")");
        pw.println("webview: " + webViewVersion(c));
        e.printStackTrace(pw);
        pw.flush();
        String text = sw.toString();
        Log.e(TAG, "CRASH\n" + text);
        writeFile(new File(c.getFilesDir(), "crash.txt"), text);
        try {
            File ext = c.getExternalFilesDir(null);
            if (ext != null) writeFile(new File(ext, "crash.txt"), text);
        } catch (Throwable ignored) {
        }
        return text;
    }

    private static void writeFile(File f, String text) {
        try (FileOutputStream out = new FileOutputStream(f, false)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        } catch (Throwable ignored) {
        }
    }

    /** 系统 WebView 版本（排查「WebView 缺失 / 版本过旧」用） */
    public static String webViewVersion(Context c) {
        try {
            android.content.pm.PackageInfo pi = android.webkit.WebView.getCurrentWebViewPackage();
            if (pi == null) return "(none)";
            return pi.packageName + " " + pi.versionName;
        } catch (Throwable t) {
            return "(unknown: " + t + ")";
        }
    }
}
