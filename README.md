> **资金管理器扩展版（Money Manager Ex）浩科社区优化版 `5.6.2-haoke.2`（Android 版）**  
> 本仓库为基于上游开源项目 [Android Money Manager Ex](https://github.com/moneymanagerex/android-money-manager-ex) `5.6.2`（commit `65a389993ad881a6e61d91d9e8e42c9132bc7848`，**GNU GPL v3.0**）的二次优化对应源码，**非上游官方发布**。  
> - **统一公开下载页 / Official Haoke Download Page**：[https://www.haoke.org/software/9bd01770af47c65b](https://www.haoke.org/software/9bd01770af47c65b)  
> - **配套桌面端对应源码（Windows / macOS，GNU GPL v2.0）**：[zh1414319052-lgtm/moneymanagerex-haoke](https://github.com/zh1414319052-lgtm/moneymanagerex-haoke)
>
> ### 本版核心优化 / What's Included in `5.6.2-haoke.2` (`versionCode 2009`)
> - **风格 C 冰雾拟态毛玻璃界面、新图标与桌面小组件**：重绘自适应应用图标（前景/背景/单色，安全区居中无裁切）、重构首页净资产卡片/2×2 快捷工具栅格/无缝毛玻璃账户卡片/月度收支预算进度条与深海青胶囊 FAB、全量统一弹窗/溢出菜单/抽屉/密码页/关于页毛玻璃表面、全站浅/深色 Toolbar 菜单图标自动染色与 Edge-to-Edge 系统栏极性适配，同步升级全部 4 套桌面小组件与 GPU 合成层交互动效（`HaokeMotionHelper`），内置 `design/design.haoke-ui.json` 与 `design/MOTION_SPEC.md`。
> - **8 项本地/局域网离线扩展功能**（不改标准 `.mmb` 表结构，与官方及桌面端双向兼容）：微信/支付宝/银行账单智能导入与双重去重、局域网直连同步（同 Wi-Fi 发现 + 仅限 RFC1918 私网 + SHA-256 校验 + 增量合并）、极速记账模板与离线自然语言/扣款短信解析、本地快照与一键时光机回滚、信用卡账单日/免息期计算与一键还款、月度财务健康体检与三色预算预警、小票图片采样压缩与 `LruCache` 缩略图图库、报销与借入借出往来追踪。
> - **体验与合规修复**：系统第一语言严格映射（`zh*` → `资金管理器扩展版`，其余 → `Money Manager Ex`，132/132 语言标签零误差）、遥测关闭时绝不初始化 Amplitude SDK、`NotificationUtils` R8 静态分发修复、抽屉菜单子项越界防护与多选/FAB 滚动修复。
> - **Ed25519 签名更新检查器**：内置纯 Java RFC 8032 Ed25519 签名更新检查器（`HaokeEd25519Verifier` + `HaokeUpdateManager`，公钥 ID `haoke-updates-000ef7a45a5a58d5`，关于页/浩科扩展中心支持手动检查），发现新版本仅跳转官方详情页，不静默下载安装。
>
> ### 正式安装包校验与构建 / Formal Release Checksums & Build
> - **Android Formal APK** (`资金管理器扩展版_5.6.2-haoke.2_Android.apk`, `com.money.manager.ex`, `versionCode 2009`, `targetSdk 36`):  
>   Size: `33,916,299` bytes · SHA-256: `f832289666510b567271b36683b8aa23112ecbdbb649980e432c44b8e7dff3b7`  
>   Signing Certificate (APK Signature Scheme v2): `CN=Haoke Tools Android Release, OU=Android Release, O=Haoke Tools, L=Hangzhou, ST=Zhejiang, C=CN` · Cert SHA-256: `2634cbd6f8e2b791b666fef1cde457f95662387ea292320c69f9a56dfc33dc01`
> - **构建命令**：配置签名环境变量 `SIGNING_STORE_FILE`、`SIGNING_KEY_ALIAS`、`SIGNING_STORE_PASSWORD`、`SIGNING_KEY_PASSWORD` 后运行 `./gradlew :app:assembleFdroidRelease`（无密钥环境变量时默认以 debug 签名构建本地开发包）。
> - **已验证 / 真机实测记录**：已通过 `:app:assembleFdroidRelease`（R8 + `lintVitalFdroidRelease`）、`HaokeUpdateManagerTest`（5/5 PASS）、`apksigner verify`、`aapt2 dump badging`（`BAD_LABELS=0`），并在物理真机 **Redmi K30 Pro（Android 12 / 60Hz / 1080×2400 / 440dpi）** 上实装完成冷启动（`359–486 ms`）、浅/深色首页、抽屉、弹窗、健康体检、信用卡中心、关于与更新检查全流程验收（`0` 崩溃；`dumpsys gfxinfo` `Janky frames = 3.60%–3.67%`、`P50 = 10–12ms`、`P95 = 22–30ms`、`Slow bitmap uploads = 0`；设计稿三联审校浅色 `84.29` / 深色 `89.56`、`warnings = []`）。
>
> ---
>
# MoneyManagerEx for Android

See our homepage at [android.moneymanagerex.org](http://android.moneymanagerex.org/) for more user-oriented information.

New [User Manual](https://android.moneymanagerex.org/usermanual/) is there.

## Badges
[![GitHub License](https://img.shields.io/github/license/moneymanagerex/android-money-manager-ex)](https://github.com/wolfsolver/android-money-manager-ex/tree/master?tab=License-1-ov-file)
[![GitHub Release](https://img.shields.io/github/v/release/moneymanagerex/android-money-manager-ex?include_prereleases&label=github%20release)](https://github.com/moneymanagerex/android-money-manager-ex/releases/latest)
[![F-Droid Version](https://img.shields.io/f-droid/v/com.money.manager.ex?include_prereleases&label=f-droid%20release)](https://f-droid.org/it/packages/com.money.manager.ex/)
[![GPlay Version](https://img.shields.io/endpoint?color=green&logo=google-play&logoColor=green&url=https%3A%2F%2Fplay.cuzi.workers.dev%2Fplay%3Fi%3Dcom.money.manager.ex.android%26gl%3DUS%26hl%3Den%26l%3DAndroid%26m%3D%24version)](https://play.google.com/store/apps/details?id=com.money.manager.ex.android)<img alt="GitHub Downloads (all assets, latest release)" src="https://img.shields.io/github/downloads-pre/moneymanagerex/android-money-manager-ex/latest/total">

[![Build status](https://ci.appveyor.com/api/projects/status/bn231orqqh7bi6um?svg=true)](https://ci.appveyor.com/project/moneymanagerex/android-money-manager-ex)
[![GitHub Issues or Pull Requests](https://img.shields.io/github/issues/moneymanagerex/android-money-manager-ex)](https://github.com/moneymanagerex/android-money-manager-ex/issues)
[![GitHub Issues or Pull Requests](https://img.shields.io/github/issues-pr/moneymanagerex/android-money-manager-ex)](https://github.com/moneymanagerex/android-money-manager-ex/pulls)
[![Crowdin](https://badges.crowdin.net/android-money-manager-ex/localized.svg)](https://crowdin.com/project/android-money-manager-ex)


#### Basic information

Money Manager Ex for Android is a mobile companion to PC/desktop personal finance applications currently available for Windows, Mac OSX and LINUX. It can be used with the same database used by MoneyManagerEx Desktop, or as an addition to GnuCash or other applications that import transactions via .qif files.

#### Download
[<img alt="Get it on F-Droid" src="https://fdroid.gitlab.io/artwork/badge/get-it-on.png" width="240">](https://f-droid.org/packages/com.money.manager.ex)
[<img alt="Get it on GitHub" src="https://raw.githubusercontent.com/Kunzisoft/Github-badge/main/get-it-on-github.png" width="240">](https://github.com/moneymanagerex/android-money-manager-ex/releases/latest)
[<img alt="Get it on Google Play" src="http://steverichey.github.io/google-play-badge-svg/img/en_get.svg" width="240">](https://play.google.com/store/apps/details?id=com.money.manager.ex.android)


#### Build Variants & Releases

We provide several build variants depending on the distribution platform and desired features:

* **`*-foss.apk`**: The standard application version, which is also available on F-Droid.
* **`*-restrict.aab`**: The version optimized for the Google Play Store, compiled without the SMS receiver.

**Note on Releases:** New releases are generated automatically via Pull Requests that target branches following the `release/V*` naming convention.

#### Cloud Sync (PocketBase)
Starting from recent versions, the Cloud Sync feature based on PocketBase is fully integrated into all build variants. For technical details on the sync mechanism and to set up your own server, see the [mmex-sync repository](https://github.com/moneymanagerex/mmex-sync).


#### Documentation
- [User Manual](https://android.moneymanagerex.org/usermanual/)

##### Discord Channel (unofficial)
thanks to [snaggletoothlover](https://github.com/snaggletoothlover) unofficial Discord channel for support: [https://discord.gg/XJJP4BQ7FE](https://discord.gg/XJJP4BQ7FE)

#### Contributing

There are several ways you can contribute to the project:

- code
- translation via [MMEX4Android on Crowdin](https://crowdin.net/project/android-money-manager-ex)
- beta testing via [Google Play Open Testing](https://play.google.com/apps/testing/com.money.manager.ex.android)
- donations

#### Translate

If you want to join our translation team: [MMEX4Android on Crowdin](https://crowdin.net/project/android-money-manager-ex)

# Build

To build the project, the following settings are recommended:

- current stable version of Android Studio,
- use embedded JDK (now compatible with JDK17+),
- use gradle wrapper.

See [BUILD_AND_RELEASE](BUILD_AND_RELEASE.md) for detail.

## Continuous Integration

// TODO: Add a Continuous Integration test to cover all unit tests and integration tests and UI tests service

## Star History

[![Star History Chart](https://star-history.dera.page/svg?repos=moneymanagerex/android-money-manager-ex&type=Date)](https://star-history.dera.page/#moneymanagerex/android-money-manager-ex&Date)
