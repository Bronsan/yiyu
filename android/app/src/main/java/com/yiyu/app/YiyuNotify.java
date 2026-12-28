package com.yiyu.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Bundle;

/**
 * 忆隅 · 实时更新通知（Live Updates）
 *
 * 进行中 / 待确认 / 已挂起时发一条常驻通知，完成或空闲时撤掉：
 *   - Android 16+（API 36）：用 Notification.ProgressStyle（进度条 + 分段点 + 跟踪图标）、Builder.setShortCriticalText（一句关键状态）、
 *     并在 extras 写 android.requestPromotedOngoing=true 请求「提升为实时更新」（与 androidx NotificationCompat.Builder#setRequestPromotedOngoing(true)
 *     等价；平台 SDK 36 没有公开 setter）。系统允许时进入状态栏胶囊 / 锁屏 / 流体云等展示位（ColorOS 16 已接入 Android 16 Live Updates API）；
 *     是否展示由系统与用户设置决定，可用 NotificationManager.canPostPromotedNotifications() 查询；
 *   - Android 8–15：普通常驻进度通知（setProgress + 操作按钮），同样常驻、静默、不重复提醒。
 * 通知上的「确认 / 稍后 / 继续 / 不用了」按钮与桌面小组件、页面内提案卡走同一条确认通道（PendingIntent → MainActivity → __yiyuShell.action）。
 */
public class YiyuNotify {
    public static final String CHANNEL = "yiyu_task";
    public static final int NID = 101;
    private static final int COLOR_MAIN = 0xFF8CCBB4;
    /** Notification.extras 键：请求提升为实时更新（值取自 androidx NotificationCompat.EXTRA_REQUEST_PROMOTED_ONGOING） */
    private static final String EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing";

    public static void ensureChannel(Context c) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null || nm.getNotificationChannel(CHANNEL) != null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL, "任务进度", NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("进行中的任务与待确认的待办（实时更新）");
        ch.setShowBadge(false);
        ch.setSound(null, null);
        ch.enableVibration(false);
        nm.createNotificationChannel(ch);
    }

    public static void update(Context c, YiyuState s) {
        try {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            if (nm == null) return;
            if (!s.active()) {
                nm.cancel(NID);
                return;
            }
            boolean api36 = Build.VERSION.SDK_INT >= 36;
            boolean running = "running".equals(s.task);

            Notification.Builder b = new Notification.Builder(c, CHANNEL)
                    .setSmallIcon(R.drawable.ic_stat_yiyu)
                    .setContentTitle(s.title)
                    .setContentText(s.todo)
                    .setColor(COLOR_MAIN)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setShowWhen(false)
                    .setAutoCancel(false)
                    .setCategory(Notification.CATEGORY_PROGRESS)
                    .setContentIntent(MainActivity.openIntent(c));

            if (running) {
                if (api36) {
                    Notification.ProgressStyle ps = new Notification.ProgressStyle();
                    ps.setStyledByProgress(false);
                    ps.setProgress(Math.max(0, Math.min(100, s.progress)));
                    try {
                        ps.addProgressPoint(new Notification.ProgressStyle.Point(30).setColor(0xFF8FA9D6));
                        ps.addProgressPoint(new Notification.ProgressStyle.Point(100).setColor(0xFF3F7F6B));
                        ps.setProgressTrackerIcon(Icon.createWithResource(c, R.drawable.ic_stat_yiyu));
                    } catch (Throwable ignored) {
                    }
                    b.setStyle(ps);
                } else {
                    b.setProgress(100, Math.max(0, Math.min(100, s.progress)), false);
                }
            } else {
                b.setStyle(new Notification.BigTextStyle().bigText(s.todo));
            }

            if (api36) {
                if (s.shortText != null && !s.shortText.isEmpty()) b.setShortCriticalText(s.shortText);
                // 请求「提升为实时更新」：等价于 androidx NotificationCompat.Builder#setRequestPromotedOngoing(true)
                // （Notification.hasPromotableCharacteristics() 的第一项要求）；配合清单里的 POST_PROMOTED_NOTIFICATIONS。
                // 系统 / 用户允许时才真正提升（状态栏胶囊、锁屏、ColorOS 流体云等展示位）。
                Bundle ex = new Bundle();
                ex.putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true);
                b.addExtras(ex);
            }

            // 操作按钮：与小组件、提案卡同一条确认通道
            Icon icon = Icon.createWithResource(c, R.drawable.ic_stat_yiyu);
            if ("awaiting".equals(s.task)) {
                b.addAction(new Notification.Action.Builder(icon, "确认", MainActivity.actionIntent(c, 201, "yes")).build());
                b.addAction(new Notification.Action.Builder(icon, "稍后", MainActivity.actionIntent(c, 202, "later")).build());
            } else if ("suspended".equals(s.task)) {
                b.addAction(new Notification.Action.Builder(icon, "继续", MainActivity.actionIntent(c, 203, "yes")).build());
                b.addAction(new Notification.Action.Builder(icon, "不用了", MainActivity.actionIntent(c, 204, "less")).build());
            }

            nm.notify(NID, b.build());
        } catch (Throwable ignored) {
            // 没有通知权限（POST_NOTIFICATIONS 未授予）等情况：静默，不影响 App 其它功能
        }
    }

    public static void cancel(Context c) {
        try {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            if (nm != null) nm.cancel(NID);
        } catch (Throwable ignored) {
        }
    }
}
