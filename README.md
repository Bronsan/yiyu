# 忆隅 · 住在立方体里的个人智能体

安卓个人智能体：经授权理解情境、跨应用办事、计划变化主动兜底；立方体房间是记忆与任务状态的可视化操作系统界面。

模型负责想，框架负责管，记忆负责存，用户负责往空间里放自己的东西。

## 文档
- [总体开发架构](docs/总体开发架构.md)
- [设计文档 v1](docs/设计文档v1.md)
- [强约束框架](docs/强约束框架.md)
- [场景描述协议 v1](protocol/场景描述协议v1.md)
- [同类项目调研](docs/同类项目调研.md)
- [v3 原型变更说明与自检](docs/yiyu_prototype_v3_notes.md)
- [OPPO 接口适配清单](docs/OPPO接口适配清单.md)
- [OPPO 设计接口与 iOS27 液态玻璃调研](docs/OPPO设计接口与iOS27液态玻璃调研.md)
- [调研与执行计划 v4](docs/调研与执行计划-v4液态玻璃与陪伴式主界面.md)

## 原型
- prototype/index.html：初版原型，浏览器打开即跑（需联网加载 three.js）。
- prototype/yiyu_prototype_v3.html：v3 原型（v4/v5 增量，含液态玻璃、课表导入与上课提醒），自检记录见 docs/yiyu_prototype_v3_notes.md。

## Android
android/ 为 Android 工程源码（WebView 壳 + 原生小组件/通知桥），构建与真机待验证项见 android/README.md。APK 不入库。
注：70° 俯角墙面偏薄问题未定版，待真机验证后拍板。

## 并行开发约定
main 分支保护，功能分支 PR 合并；AI 辅助编程记录存 docs/ai-log/；材料匿名。
