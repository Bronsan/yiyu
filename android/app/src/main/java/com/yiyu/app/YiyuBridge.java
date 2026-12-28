package com.yiyu.app;

import android.webkit.JavascriptInterface;

/**
 * 忆隅 · WebView JS 桥（页面里是 window.YiyuBridge）
 *
 * 上行：pushState(json) 状态快照（只在状态变化时推，运行中约 3Hz）；onReady() 页面脚本就绪。
 * 下行：不走这里 —— 原生用 evaluateJavascript("__yiyuShell.action('yes')") 把按钮指令送回页面。
 */
public class YiyuBridge {
    private final MainActivity act;

    YiyuBridge(MainActivity a) {
        this.act = a;
    }

    @JavascriptInterface
    public void pushState(String json) {
        act.onWebState(json);
    }

    @JavascriptInterface
    public void onReady() {
        act.onWebReady();
    }
}
