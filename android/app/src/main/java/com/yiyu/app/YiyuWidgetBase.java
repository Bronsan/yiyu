package com.yiyu.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;

/**
 * 忆隅 · 桌面小组件（基类）
 *
 * 同一份状态（YiyuState，由网页原型经 YiyuBridge 推送）按尺寸给三种内容（对应 Jetpack Glance 的响应式思路 / 流体云 sm·md·lg）：
 *   - 2×2 小（YiyuWidgetSmall）：伙伴 + 状态（在听 / 在忙 / 在整理…）
 *   - 4×2 中（YiyuWidgetMedium）：今日待办 + 动作（确认 / 稍后 / 继续 / 不用了 / 看演示）
 *   - 4×4 大（YiyuWidgetLarge）：今日小隅摘要（待办 / 记忆 / 伙伴 / 偏好）+ 动作 + 「这类提议少提 ↔ 恢复」
 * 尺寸变化（用户拉伸）由 onAppWidgetOptionsChanged 按最小宽高重新选布局。
 * 按钮全部是 PendingIntent.getActivity → MainActivity（singleTask）→ evaluateJavascript("__yiyuShell.action(...)")，
 * 与页面内提案卡、小组件预览、实时更新通知走同一条确认通道：确认前不执行。
 */
public abstract class YiyuWidgetBase extends AppWidgetProvider {

    /** 0 = 2×2 小，1 = 4×2 中，2 = 4×4 大（尺寸未知时的兜底） */
    protected abstract int sizeHint();

    @Override
    public void onUpdate(Context c, AppWidgetManager mgr, int[] ids) {
        if (ids == null) return;
        for (int id : ids) render(c, mgr, id, mgr.getAppWidgetOptions(id), sizeHint());
    }

    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager mgr, int id, Bundle newOptions) {
        render(c, mgr, id, newOptions, sizeHint());
    }

    /** 状态变了（网页推来新快照）：刷新所有已放置的小组件 */
    public static void refreshAll(Context c) {
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            if (m == null) return;
            Class<?>[] classes = {YiyuWidgetSmall.class, YiyuWidgetMedium.class, YiyuWidgetLarge.class};
            int[] hints = {0, 1, 2};
            for (int i = 0; i < classes.length; i++) {
                int[] ids = m.getAppWidgetIds(new ComponentName(c, classes[i]));
                if (ids == null) continue;
                for (int id : ids) render(c, m, id, m.getAppWidgetOptions(id), hints[i]);
            }
        } catch (Throwable ignored) {
        }
    }

    static int kindOf(Bundle opts, int fallback) {
        int w = opts != null ? opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) : 0;
        int h = opts != null ? opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0) : 0;
        if (w <= 0 && h <= 0) return fallback;
        if (h >= 200) return 2;
        if (w >= 200) return 1;
        return 0;
    }

    static void render(Context c, AppWidgetManager mgr, int id, Bundle opts, int fallback) {
        try {
            YiyuState s = YiyuState.load(c);
            int kind = kindOf(opts, fallback);
            if (kind == 0) mgr.updateAppWidget(id, small(c, id, s));
            else if (kind == 1) mgr.updateAppWidget(id, medium(c, id, s));
            else mgr.updateAppWidget(id, large(c, id, s));
        } catch (Throwable ignored) {
        }
    }

    static RemoteViews small(Context c, int id, YiyuState s) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_small);
        v.setTextViewText(R.id.w_title, s.buddyTitle);
        v.setTextViewText(R.id.w_sub, s.buddySub);
        v.setTextViewText(R.id.w_foot, "忆隅 · " + s.meta);
        v.setOnClickPendingIntent(R.id.widget_root, MainActivity.openIntent(c));
        return v;
    }

    /** v0.3：空闲且已导入课表时，4×2 / 4×4 卡片第一行改显「下一节 08:00 高等数学 · 教一101」（没有课表时仍是原来的待办文案） */
    static String todoLine(YiyuState s) {
        if (!s.active() && "none".equals(s.task) && s.nextClass != null && !s.nextClass.isEmpty()) return s.nextClass;   // nextClass 自带「下一节 / 上课中」前缀
        return s.todo;
    }

    static RemoteViews medium(Context c, int id, YiyuState s) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_medium);
        v.setTextViewText(R.id.w_meta, s.meta);
        v.setTextViewText(R.id.w_todo, todoLine(s));
        bindActions(v, c, id, s);
        v.setOnClickPendingIntent(R.id.widget_root, MainActivity.openIntent(c));
        return v;
    }

    static RemoteViews large(Context c, int id, YiyuState s) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_large);
        v.setTextViewText(R.id.w_meta, s.meta);
        v.setTextViewText(R.id.w_v1, todoLine(s));
        v.setTextViewText(R.id.w_v2, s.mem + " 件 · 最近：" + s.lastMem);
        v.setTextViewText(R.id.w_v3, s.buddy + " · " + s.sceneLabel);
        v.setTextViewText(R.id.w_v4, s.less ? "这类提议已设为少提（可恢复）" : "提议先说为什么 · 确认后才执行");
        v.setTextViewText(R.id.w_curate, s.less ? "恢复这类提议" : "这类提议少提");
        v.setOnClickPendingIntent(R.id.w_curate, MainActivity.actionIntent(c, (id & 0xFFFF) * 10 + 3, "curate"));
        bindActions(v, c, id, s);
        v.setOnClickPendingIntent(R.id.widget_root, MainActivity.openIntent(c));
        return v;
    }

    /** 动作行：acts = "yes,later" / "yes,less" / "demo" / 空 */
    static void bindActions(RemoteViews v, Context c, int id, YiyuState s) {
        String[] acts = (s.acts == null || s.acts.isEmpty()) ? new String[0] : s.acts.split(",");
        if (acts.length == 0 || acts[0].isEmpty()) {
            v.setViewVisibility(R.id.w_acts, View.GONE);
            return;
        }
        v.setViewVisibility(R.id.w_acts, View.VISIBLE);
        String a0 = acts[0];
        String label0 = "demo".equals(a0) ? "看演示" : ("awaiting".equals(s.task) ? "确认" : "继续");
        v.setTextViewText(R.id.w_btn_primary, label0);
        v.setOnClickPendingIntent(R.id.w_btn_primary, MainActivity.actionIntent(c, (id & 0xFFFF) * 10 + 1, a0));
        if (acts.length > 1 && !acts[1].isEmpty()) {
            String a1 = acts[1];
            v.setViewVisibility(R.id.w_btn_secondary, View.VISIBLE);
            v.setTextViewText(R.id.w_btn_secondary, "later".equals(a1) ? "稍后" : "不用了");
            v.setOnClickPendingIntent(R.id.w_btn_secondary, MainActivity.actionIntent(c, (id & 0xFFFF) * 10 + 2, a1));
        } else {
            v.setViewVisibility(R.id.w_btn_secondary, View.GONE);
        }
    }
}
