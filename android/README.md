# 忆隅 · Android 工程（v0.3 WebView 壳 + 桌面小组件 + 实时更新通知）

> 目标：装得上、点得开、离线能跑；把原型里的「任务胶囊 / 小组件预览 / 实时更新」延伸到真正的桌面小组件和系统通知。APK 里装的就是 `yiyu_prototype_v3.html` 原型本身。

## 这是什么

- 纯 Java + Android 框架 API（`android.app.Activity` + `android.webkit.WebView` + `AppWidgetProvider` + `Notification`），**不依赖 AndroidX / Kotlin**，**不要 INTERNET 权限**（完全离线）。
- `assets/www/index.html`：构建时由 Gradle 任务 `syncWebAssets` 从仓库根目录的 `yiyu_prototype_v3.html` 复制而来（单一来源，改完原型重新构建即可）。
- `assets/www/three.module.js`：three.js r160（MIT），本地内置；原型在壳里会优先加载它（`./three.module.js`），不联网。
- 页面从 `https://appassets.androidplatform.net/assets/www/index.html` 加载，由 `MainActivity.shouldInterceptRequest` 直接从 assets 读文件返回——不起本地服务器。用 https 虚拟域而不是 `file://`，是为了让 ES Module 的同源 `import` 正常工作；GET 和 HEAD 都要接（原型的 three.js 探活用的是 `fetch(HEAD)`）。

## v0.3 新增

- **原型 v5 同步进 APK**：性能优化（Lambert 黏土材质 / 关 MSAA / PCF 阴影 / 按需渲染休眠）、舞台优先布局（话题托盘移到拇指区、状态带改成 toast + 小圆点）、**课表导入 + 上课提醒场景**。详见根目录 notes §12。
- **「从文件选…」可用**：`MainActivity` 加了 `WebChromeClient.onShowFileChooser` + `onActivityResult`，页面里的 `<input type="file">`（课表 .txt / .csv）会拉起系统文件选择器，选完回传 `content://` URI 给 `FileReader` 读取；`setAllowContentAccess(true)` 仅为读取用户主动选择的文件（`setAllowFileAccess` 仍为 false，壳内仍不允许跳转外部页面）。不选文件 / 取消 → 页面保持原样，不影响粘贴导入。
- **课表进状态快照**：`shellState()` 多带一个 `nextClass` 字段（如「下一节 08:00 高等数学 · 教一101」，没导入课表时为空串）；`YiyuState` 解析并持久化；4×2 / 4×4 小组件在空闲（没有待确认 / 进行中任务）且 `nextClass` 非空时，第一行改显这句，其余文案与按钮不变。旧版壳忽略未知字段，不受影响。
- 版本：versionCode 3 / versionName 0.3.0；APK 副本 `yiyu_android_v0.3.0_debug.apk`。

## v0.2 新增

### 1. 桌面小组件（长按桌面 → 小组件 → 忆隅）

三种尺寸，同一份状态（`YiyuState`），按尺寸给不同内容（对应 Jetpack Glance 响应式思路 / 流体云 sm·md·lg）：

| 小组件 | 尺寸 | 内容 | 按钮 |
| --- | --- | --- | --- |
| `YiyuWidgetSmall` | 2×2 | 伙伴状态：在听 / 在整理 / 在忙… + 一句状态 + 「忆隅 · N 件」 | 点卡片打开 App |
| `YiyuWidgetMedium` | 4×2 | 今日待办 + 进度/百分比 | 待确认：确认 / 稍后；已挂起：继续 / 不用了；空闲：看演示 |
| `YiyuWidgetLarge` | 4×4 | 今日小隅 4 行（待办 / 记忆 N 件 · 最近 / 伙伴 · 场景 / 偏好）+ 动作 | 同上 + 「这类提议少提 ↔ 恢复这类提议」 |

- 用户拉伸小组件时 `onAppWidgetOptionsChanged` 按最小宽高重新选布局（h≥200dp → 大，w≥200dp → 中，否则小）。
- 按钮全部是 `PendingIntent.getActivity` → `MainActivity`（singleTask，已在前台走 `onNewIntent`）→ `evaluateJavascript("window.__yiyuShell.action('…')")` → `UI.onWidgetAct`，与页面内提案卡、小组件预览**同一条确认通道**：确认前不执行。
- 状态一变，网页立即 `YiyuBridge.pushState(json)` → 存 `SharedPreferences("yiyu"/"state")` → 刷新所有已放置的小组件。

### 2. 实时更新通知（Live Updates）

进行中 / 待确认 / 已挂起时发一条**常驻、静默、不重复提醒**的通知（渠道 `yiyu_task`，`IMPORTANCE_LOW`，无声音无振动）；完成或回到空闲时自动撤掉。

- **Android 16+（API 36）**：`Notification.ProgressStyle`（进度条 + 30% / 100% 两个分段点 + 跟踪图标）、`Builder.setShortCriticalText("约 15 秒" / "等你确认" / "点此继续"…)`、并在 extras 写 `android.requestPromotedOngoing=true` 请求「提升为实时更新」（与 androidx `NotificationCompat.Builder#setRequestPromotedOngoing(true)` 等价；平台 SDK 36 没有公开 setter），清单声明 `POST_PROMOTED_NOTIFICATIONS`。系统 / 用户允许时进入状态栏胶囊、锁屏、ColorOS 流体云等展示位（ColorOS 16 已接入 Android 16 Live Updates API）。
- **Android 8–15**：普通常驻进度通知（`setProgress(100, pct, false)` / `BigTextStyle` + 操作按钮）。
- 通知按钮：待确认「确认 / 稍后」，已挂起「继续 / 不用了」——同样经 `__yiyuShell.action` 回到确认通道；点通知主体打开 App。
- 通知只读状态快照，不自己造状态；`POST_NOTIFICATIONS`（Android 13+ 运行时权限）未授予时静默跳过，不影响 App 其它功能。

### 3. 网页 ↔ 原生桥

- 原生注入：`web.addJavascriptInterface(new YiyuBridge(this), "YiyuBridge")` → `window.YiyuBridge.pushState(json)`、`window.YiyuBridge.onReady()`。
- 网页侧（原型 `v4c.js` 末尾）：`shellState()` 把 `Task / S / MEM / Buddy / Prefs` 压成一份紧凑 JSON（与页面内「桌面卡片 · 小组件」预览同源同文案），签名变了才推；状态 / 进度变化当场推，另外每 20 帧兜底一次；`__yiyuShell.action('yes'|'later'|'less'|'demo'|'curate')` 是原生下行指令入口；页面脚本就绪后调 `onReady()`，原生据此放行小组件 / 通知带进来的挂起动作。
- 壳内切到后台（下拉通知、回桌面看小组件）时渲染帧暂停：网页用 250ms 定时器兜底推进演示时钟并上报，进度条在后台继续走；回前台由渲染帧接管。
- 普通浏览器（无 `YiyuBridge`）下这些代码全部不生效，原型行为不变。

**状态快照字段**（`YiyuState`，`pushState` 的 JSON）：

| 字段 | 含义 |
| --- | --- |
| `v` | 版本（1） |
| `scene` / `sceneLabel` | 场景键 / 中文名（如 `study` / 学习 · 记忆） |
| `task` | `none` / `awaiting` / `running` / `done` / `suspended` |
| `progress` | 0–100 |
| `executed` | 已执行步骤，逗号分隔（`alarm,materials`）——确认前恒为空 |
| `mode` | 胶囊六态：`idle` / `pending` / `run` / `done` / `deliver` |
| `title` / `meta` / `todo` | 胶囊标题 / 角标 / 一句话待办 |
| `acts` | 可用动作：`yes,later` / `yes,less` / `demo` / 空 |
| `short` | 一句关键状态（shortCriticalText） |
| `steps` | `[{t: 步骤名, s: done\|cur\|wait}]` |
| `mem` / `lastMem` / `objects` | 记忆条数 / 最近一条 / 房间物件数 |
| `buddy` / `buddyTitle` / `buddySub` | 伙伴当前动作 / 小组件标题 / 副标题 |
| `less` | 「这类提议少提」偏好 |
| `nextClass` | v0.3：课表导入后的下一节（「下一节 08:00 高等数学 · 教一101」/「上课中 …」），没有课表时为空串 |

### 4. 闪退防护与日志（针对 v0.1.0 真机闪退）

v0.1.0 在真机上闪退，但本机没有设备日志，无法直接定位。v0.2 做了三件事：

- `YiyuApp`（Application）装全局未捕获异常记录器：任何崩溃都把时间、机型、Android 版本、WebView 版本、完整堆栈写到
  - `Android/data/com.yiyu.app/files/crash.txt`（文件管理器 / USB 可见）
  - 应用内部 `files/crash.txt`（`adb shell run-as com.yiyu.app cat files/crash.txt`）
  - 同时 `Log.e("YiyuApp", "CRASH\n…")`
- `MainActivity.onCreate`：`new WebView(...)`、WebSettings、`setContentView`、`loadUrl` 整段包 `try/catch`——WebView 被禁用 / 缺失 / 数据损坏等任何启动异常都**不再闪退**，改为在屏幕上显示原因（异常 + WebView 版本 + 日志），可长按复制。
- `setupBars()`（状态栏配色）移到 `setContentView` 之后并单独 `try/catch`（v0.1.0 在 `setContentView` 之前调用 `getInsetsController()`）。

**如果 v0.2 还闪退，请把日志发我**（任选其一）：

```powershell
# 1) 手机开「开发者选项 → USB 调试」连电脑后
C:\Android\Sdk\platform-tools\adb.exe logcat -d -s AndroidRuntime:E YiyuApp:E YiyuMain:W
C:\Android\Sdk\platform-tools\adb.exe shell run-as com.yiyu.app cat files/crash.txt
```

或直接用手机文件管理器打开 `Android/data/com.yiyu.app/files/crash.txt` 截图 / 复制内容。

## 目录

```
android/
├── settings.gradle.kts / build.gradle.kts / gradle.properties
├── local.properties            # 本机 SDK 路径（不要提交）
├── gradlew / gradlew.bat / gradle/wrapper/   # Gradle 9.6.1 wrapper
└── app/
    ├── build.gradle.kts        # AGP 9.3.1；compileSdk 36 / targetSdk 34 / minSdk 26；versionName 0.3.0；syncWebAssets
    └── src/main/
        ├── AndroidManifest.xml # YiyuApp、POST_NOTIFICATIONS、POST_PROMOTED_NOTIFICATIONS、3 个小组件 receiver
        ├── java/com/yiyu/app/
        │   ├── YiyuApp.java          # Application：通知渠道 + 全局崩溃记录
        │   ├── MainActivity.java     # WebView 壳、资源拦截、桥接、文件选择器（v0.3）、PendingIntent、通知权限、兜底错误页
        │   ├── YiyuBridge.java       # @JavascriptInterface：pushState / onReady
        │   ├── YiyuState.java        # 状态快照（JSON ↔ 对象 ↔ SharedPreferences）
        │   ├── YiyuNotify.java       # 实时更新通知（API 36 ProgressStyle + promoted ongoing；旧版进度通知）
        │   ├── YiyuWidgetBase.java   # 小组件基类：尺寸选择、三种布局绑定、refreshAll
        │   └── YiyuWidgetSmall/Medium/Large.java
        ├── assets/www/         # index.html（构建时同步）+ three.module.js
        └── res/
            ├── layout/widget_small|medium|large.xml
            ├── xml/widget_small|medium|large_info.xml     # minWidth/Height、targetCellWidth/Height、previewLayout
            ├── drawable/widget_bg|widget_btn_primary|widget_btn_secondary|ic_widget_buddy|ic_stat_yiyu.xml
            ├── values/colors.xml、strings.xml、themes.xml
            └── mipmap-anydpi-v26/ic_launcher.xml、drawable/ic_launcher_foreground.xml
```

## 构建

需要：JDK 17、Android SDK（platforms;android-36、build-tools;36.0.0）。本机 SDK 在 `C:\Android\Sdk`。

```powershell
$env:JAVA_HOME = "C:\Program Files\Microsoft\jdk-17.0.11.9-hotspot"
$env:ANDROID_HOME = "C:\Android\Sdk"
cd H:\project\yiyu\android
.\gradlew.bat assembleDebug
```

产物：`android\app\build\outputs\apk\debug\app-debug.apk`（debug 签名，可直接安装）；仓库根目录的 `yiyu_android_v0.3.0_debug.apk` 就是它的副本。也可以用 Android Studio 直接打开 `android/` 目录。

## 安装

- 手机开「USB 调试」连电脑：`adb install -r yiyu_android_v0.3.0_debug.apk`（已装过 v0.2.0 可直接覆盖）
- 或把 APK 拷到手机，用文件管理器点开安装（需允许「安装未知来源应用」）。
- 首次启动会弹通知权限（Android 13+）——允许后实时更新通知才会显示；拒绝也不影响其它功能，之后可在系统设置里打开。

## 已验证 / 未验证

已验证（本机无设备、无模拟器，做的是构建、静态校验与无头浏览器模拟）：

- `gradlew assembleDebug` 成功；`aapt2 dump badging`：`com.yiyu.app`、versionCode 3、versionName 0.3.0、minSdk 26、targetSdk 34、label「忆隅」、launchable activity `com.yiyu.app.MainActivity`；
- `aapt2 dump permissions`：只有 `POST_NOTIFICATIONS`、`POST_PROMOTED_NOTIFICATIONS`（无 INTERNET）；3 个小组件 receiver 与 provider info 同 v0.2（未改动）；
- `apksigner verify`：v2 签名通过（Android Debug 证书）；APK 内 `assets/www/index.html` 与仓库根目录原型逐字节一致；dex 含 `YiyuApp / YiyuBridge / YiyuNotify / YiyuState / YiyuWidgetBase / YiyuWidgetSmall / YiyuWidgetMedium / YiyuWidgetLarge`，`classes3.dex` 含 `onShowFileChooser` 与 `nextClass`；
- 桥接模拟（无头 Edge 注入假 `window.YiyuBridge`，`cdp_shell.mjs` 14 项全过）：`onReady()` 被调用；初始 / 待确认 / 运行中 / 完成 / 挂起快照字段与文案正确；运行中进度持续上报 48 次（0→100%）；`action("yes"/"later"/"less"/"demo"/"curate")` 全部走通，`less` 挂起时 `executed` 仍为空（确认前不执行）；
- v5 回归：`cdp_v4c.mjs` 30 项、`cdp_v4b.mjs` 6 项、`cdp_tt.mjs` 40 项（课表导入 + 上课提醒）、`cdp_v4.mjs` 五幕 38 项全过；离线加载模拟（`cdp_android_web.mjs`，主机名 `appassets.androidplatform.net` + 屏蔽全部 CDN）5 项全过，控制台 0 错误。

**未验证（真机待测）**：没有连接安卓设备，也没有模拟器，v0.3.0 APK 没有实际安装运行过。真机上要确认：

- 启动是否正常（若闪退，取 `crash.txt` / logcat，见上）；
- 小组件能否添加、三种尺寸内容与按钮是否正常、拉伸后是否切换布局；导入课表后 4×2 / 4×4 卡片第一行是否显示「下一节 …」；
- 通知权限弹窗、待确认 / 运行中 / 完成时通知是否出现与消失、按钮是否生效；
- Android 16 / ColorOS 16 上是否被提升为实时更新（状态栏胶囊 / 流体云）——取决于系统与用户设置（`NotificationManager.canPostPromotedNotifications()`），非 App 可强制；
- **v0.3 文件选择器**：点「从文件选…」是否拉起系统文件选择器、选中 .txt/.csv 后能否读入并预览（`content://` URI 经 `onShowFileChooser` → `FileReader`，只在无头浏览器里测过 `<input type=file>` 的页面逻辑，没测过真机选择器）；取消选择后页面是否正常；
- **课表持久化**：WebView 里 `localStorage`（`setDomStorageEnabled(true)` 已开）重启后是否保留课表；
- 后台 / 息屏时上课提醒的 1 秒定时器会被系统限流或暂停（原型按前台场景设计；要做真正的后台准点提醒需要原生 AlarmManager / 通知，属后续工作）；
- WebView 内核版本（`backdrop-filter: url()` 真折射要求 Chromium ≥130，旧内核自动退回模糊玻璃）、WebGL 帧率（hud 显示，软件渲染标注「软件渲染」）、状态栏配色、返回键。

## OPPO 流体云

- ColorOS 16（2025-10-15 发布）已完整接入 Android 16 Live Updates API：按标准 API 发「进行中的实时更新」通知即可被流体云展示，**不需要专有 SDK**（本工程走的就是这条路，核心不依赖 OPPO 专有接口）。
- OPPO 开放平台的「流体云 SDK」（文档中心 → 小布建议 / 负一屏 / 流体云 → 服务接入指南，SDK 版本日志见 `open.oppomobile.com/documentation/page/info?id=13331`）提供更强的模板 / 动效（如 v3.0.1 设置流体云动效），但下载与开通需要**登录 OPPO 开发者账号并完成应用登记（包名 `com.yiyu.app` + 签名）**，属于可选增强，未接入。
- 若后续要做：在 OPPO 开放平台注册开发者、创建应用（包名 `com.yiyu.app`）、申请流体云能力，拿到 SDK 后再在 `YiyuNotify` 旁加一个可选通道；不影响现有标准通知。

## 下一步

1. 拿到真机日志（crash.txt / logcat）定位 v0.1.0 闪退根因并回归。
2. 真机验证小组件与实时更新通知，按 ColorOS 实际展示效果微调文案与进度点。
3. 原生能力接入（按调研文档优先级）：碰一碰（金标联盟统一 SDK，低风险结合点）> 互联（跨设备任务状态）> 健康（可选）> 上架 OPPO 软件商店。
4. 多模态真入口：系统分享 / 相册选图 / 语音 → 待办或记忆卡片（替换原型的模拟截图入口）。
5. 端侧存储：记忆本地持久化（Room / SQLite），替代原型的会话内存。
6. 渐进替换：状态胶囊、提案卡可先用原生 View / Compose 重写，3D 房间继续走 WebView（同一份协议与 diff）。
