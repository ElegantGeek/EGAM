# 无障碍管理器
> 无障碍管理器（fork 版本名「重启」）：可取代系统无障碍设置页面的无障碍服务管理与保活 App

## 来源

本项目 fork 自 [WuDi-ZhanShen/AccessibilityManager](https://github.com/WuDi-ZhanShen/AccessibilityManager)（无障碍管理器），基于上游源码继续维护（上游停更于 v8）。

- 上游项目：https://github.com/WuDi-ZhanShen/AccessibilityManager
- 本仓库：https://github.com/ElegantGeek/EGAM

## 功能
- 列表展示本机全部无障碍服务，一键开关
- 无障碍服务保活：被系统关掉后自动补回，并以前台通知提示保活结果
- 自定义保活通知标题与内容
- 长按服务置顶
- 开机自启保活、Toast 提示、隐藏后台等开关
- ADB / root / Shizuku 三种方式授予 WRITE_SECURE_SETTINGS
- 点击服务查看服务详细信息（能力、事件类型、标志位）

## 技术栈 / 目录
- 技术栈：Kotlin 2.5.0、Kotlin Gradle Plugin 2.5.0、Jetpack Compose、EGUI 0.9.0 (Miuix 0.9.5 基线)、AndroidX Activity Compose 1.13.1、AndroidX Core KTX 1.19.1、Shizuku 13.1.5、Android Gradle Plugin 9.5.3、Gradle 9.9.4、Android SDK 37
- 关键目录：app/src/main/java/com/accessibilitymanager、app/src/main/res、third_party/maven、gradle

## 构建与运行
```bash
# 安装依赖
无需额外安装依赖；仓库自带 third_party/maven（EGUI 0.9.0 自包含本地 Maven 仓库）

# 构建
./gradlew assembleDebug

# 运行
adb install -r app/build/outputs/apk/debug/app-debug.apk

# 测试 / 校验
./gradlew assembleDebug
```

## 使用
安装 APK 后打开：授权 WRITE_SECURE_SETTINGS（ADB 命令 / root / Shizuku 均可），在列表中开关无障碍服务；点击锁可保活，长按可置顶，右上角 ⋮ 打开设置。

## 版本与发布
- 当前版本：1.0.1
- 产物 / 下载：GitHub Releases：https://github.com/ElegantGeek/EGAM/releases

## 致谢

- 上游原作者：[WuDi-ZhanShen](https://github.com/WuDi-ZhanShen)（无障碍管理器）
- UI 组件库：[ElegantGeek/egui](https://github.com/ElegantGeek/egui) / [Miuix](https://github.com/compose-miuix-ui/miuix)
- 权限授权：[Shizuku](https://github.com/RikkaApps/Shizuku)（RikkaApps）
- 基础组件：AndroidX Activity Compose、AndroidX Core KTX
- 开发语言与构建：Kotlin 2.5.0、Android Gradle Plugin 9.5.3、Gradle 9.9.4
