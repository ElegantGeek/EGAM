# 项目开发规范 — 无障碍管理器

- 项目：无障碍管理器｜可取代系统设置无障碍页面的无障碍服务管理与保活 App（Kotlin + Jetpack Compose + EGUI）｜平台 Android
- 已启用 skill：
  | skill | 负责面 |
  |---|---|
  | egui | EGUI 插件层 SDK 接入与 UI 组件核对 |
  | egabout | 引用清单与关于页 / 致谢区块核对 |
  | egr | 发布文档与 GitHub Release 文案核对 |
- 约定：
  - 版本口径：最新版（以环境 skill 根当前版本为准，不写死版本号）
  - 构建验证命令与环境：`./gradlew assembleDebug --console=plain`（JDK 21 · Gradle 9.9.4 · compileSdk 37 · minSdk 24 · targetSdk 33；ANDROID_HOME 指向本机 Android SDK）
  - 目录禁区 / 用户约束：「重启」只用于 README 描述与 GitHub About 的 fork 版本名，应用名 / 包名 / 工程名 / 仓库名保持原名；`third_party/maven/` 为 EGUI 0.9.0 自包含本地仓库，不随意改；不提交 build 产物与 local.properties
  - 基线：git 提交 1efe537（ElegantGeek/EGAM main；v1.0.1 发布前）
- 偏差审计：egui — 项目接入 EGUI 0.9.0，落后 skill 当前基线 0.12.2，用户确认本次只核对不升级；已用 EgTheme 固定主题色、minSdk 24 + tools:overrideLibrary 符合；未用 EgNavigationBar / EgTabContent（单页应用无 Tab，不适用）；系统栏图标未按 SideEffect 同步（缺口，待补）。egabout — 原无 AGENTS.md 引用清单，已补本块并核对关于页 / 致谢。egr — 已按 EGR 接入：v1.0.1 起使用 RELEASE.md（本地）、versions/1.0.1 发布集与 GitHub Release。
- 待验证 / 遗留：EGUI SDK 升到 0.12.2 未做（本次只核对）；系统栏图标未按 SideEffect 同步；真机仅验证对话框显示与条目 / 开关点击
- 引用清单（关于页展示）：
  | 名称（项目 / 组件） | 一句说明（版本可写实际使用版本或最新版） |
  |---|---|
  | EGUI | 插件层 UI SDK（com.elegantgeek.egui:egui:0.9.0，内含完整上游 Miuix 0.9.5 基线） |
  | Miuix | Compose Multiplatform 的 MIUI 风格组件库（0.9.5，随 EGUI 0.9.0 引入） |
  | Shizuku | 通过 Shizuku 授权 WRITE_SECURE_SETTINGS（dev.rikka.shizuku:api / provider 13.1.5） |
  | AndroidX Activity Compose | 承载 Compose 界面的 Activity 组件（1.13.1） |
  | AndroidX Core KTX | Android 基础扩展库（1.19.1） |
  | Gradle | 项目构建工具（wrapper 9.9.4） |
  | Android Gradle Plugin | Android Gradle 构建插件（9.5.3） |
  | Kotlin Gradle Plugin | Kotlin 编译与 Compose 插件（2.5.0） |