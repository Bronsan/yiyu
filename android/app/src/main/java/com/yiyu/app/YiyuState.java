package com.yiyu.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 忆隅 · 状态快照
 *
 * 网页原型通过 YiyuBridge.pushState(json) 把「同一份状态」推过来（与页面内「桌面卡片 · 小组件」预览同源同文案），
 * 原生侧只负责展示：桌面小组件（2×2 / 4×2 / 4×4）与实时更新通知都读这一份。
 */
public class YiyuState {
    public static final String PREF = "yiyu";
    public static final String KEY = "state";

    public String scene = "study";
    public String sceneLabel = "学习 / 记忆";
    public String task = "none";        // none / awaiting / running / done / suspended
    public int progress = 0;            // 0..100
    public String executed = "";        // 已完成的步骤，逗号分隔：alarm,materials
    public String mode = "idle";        // 实时更新胶囊六态：idle / pending / run / done / deliver
    public String title = "忆隅 · 在听";
    public String meta = "13 件";
    public String todo = "暂无待确认的待办";
    public String acts = "demo";        // yes,later / yes,less / demo / 空
    public String shortText = "";       // 一句关键状态（Live Updates 的 shortCriticalText）
    public List<String[]> steps = new ArrayList<>();   // [名称, done|cur|wait|""]
    public int mem = 0;
    public String lastMem = "—";
    public int objects = 0;
    public String buddy = "在桌边歇着";
    public String buddyTitle = "在听";
    public String buddySub = "点相机给我看日程";
    public boolean less = false;
    public String nextClass = "";   // v0.3：课表导入后的「下一节」（例：下一节 08:00 高等数学 · 教一101）；没导入时为空
    public boolean has = false;

    public static YiyuState fromJson(String json) {
        YiyuState s = new YiyuState();
        if (json == null) return s;
        try {
            JSONObject o = new JSONObject(json);
            s.scene = o.optString("scene", s.scene);
            s.sceneLabel = o.optString("sceneLabel", s.sceneLabel);
            s.task = o.optString("task", s.task);
            s.progress = o.optInt("progress", 0);
            s.executed = o.optString("executed", "");
            s.mode = o.optString("mode", s.mode);
            s.title = o.optString("title", s.title);
            s.meta = o.optString("meta", s.meta);
            s.todo = o.optString("todo", s.todo);
            s.acts = o.optString("acts", s.acts);
            s.shortText = o.optString("short", "");
            JSONArray st = o.optJSONArray("steps");
            if (st != null) {
                for (int i = 0; i < st.length(); i++) {
                    JSONObject x = st.optJSONObject(i);
                    if (x != null) s.steps.add(new String[]{x.optString("t", ""), x.optString("s", "")});
                }
            }
            s.mem = o.optInt("mem", 0);
            s.lastMem = o.optString("lastMem", "—");
            s.objects = o.optInt("objects", 0);
            s.buddy = o.optString("buddy", s.buddy);
            s.buddyTitle = o.optString("buddyTitle", s.buddyTitle);
            s.buddySub = o.optString("buddySub", s.buddySub);
            s.less = o.optBoolean("less", false);
            s.nextClass = o.optString("nextClass", "");
            s.has = true;
        } catch (Throwable ignored) {
        }
        return s;
    }

    public String toJson() {
        try {
            JSONObject o = new JSONObject();
            o.put("scene", scene);
            o.put("sceneLabel", sceneLabel);
            o.put("task", task);
            o.put("progress", progress);
            o.put("executed", executed);
            o.put("mode", mode);
            o.put("title", title);
            o.put("meta", meta);
            o.put("todo", todo);
            o.put("acts", acts);
            o.put("short", shortText);
            JSONArray st = new JSONArray();
            for (String[] x : steps) st.put(new JSONObject().put("t", x[0]).put("s", x[1]));
            o.put("steps", st);
            o.put("mem", mem);
            o.put("lastMem", lastMem);
            o.put("objects", objects);
            o.put("buddy", buddy);
            o.put("buddyTitle", buddyTitle);
            o.put("buddySub", buddySub);
            o.put("less", less);
            o.put("nextClass", nextClass == null ? "" : nextClass);
            return o.toString();
        } catch (Throwable t) {
            return "{}";
        }
    }

    public static YiyuState load(Context c) {
        SharedPreferences p = c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        return fromJson(p.getString(KEY, null));
    }

    public void save(Context c) {
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(KEY, toJson()).apply();
    }

    /** 是否处于「进行中 / 待确认 / 已挂起」——这三种状态显示实时更新通知与小组件动作按钮 */
    public boolean active() {
        return "awaiting".equals(task) || "running".equals(task) || "suspended".equals(task);
    }
}
