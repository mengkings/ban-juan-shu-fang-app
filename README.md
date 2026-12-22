# 半卷书坊 手机 App 打包工程（老板定：直接出 App 看真液态玻璃）

状态：**出包准备完成，尚未建仓、尚未云端编译**。网页版 v3.2.5（App 模式 JS 桥）须先部署到固定链接，App 底栏切换才生效。

## 原理：App 壳 + 云端内容

- App 打开加载固定链接 `https://mengkings.github.io/?app=ios`（安卓 `?app=android`），网页隐藏自带底栏/搜索圆钮，原生底栏接管，永远是最新版。
- **iOS 真原生液态玻璃底栏**：系统 SwiftUI TabView 四栏（首页/书架/发现/我的），iOS 26 自动液态玻璃；编译走 mybox 成功路线——macos-15 旧 SDK 编译 + 打包前 patch 版本戳（DTPlatformVersion/DTSDKName）启用，避免新 SDK 全工程重编在 Zeus/zContainer 容器闪退。patch 值若与 mybox 实测不一致以 mybox 为准修正，不要直接换 macos-26。
- **安卓只出一个手机通用 APK**（老板定）：不做电视版、不分架构双包；原生 Material 3 底栏四栏半透明玻璃近似。
- JS 桥：原生点击调 `BanJuanApp.switchTab(home|shelf|discover|me)`；网页经 `webkit.messageHandlers.banjuan` / `BanJuanNative.onState` 回报当前页，阅读/播放时原生底栏自动隐藏。
- 新章、新朗读音频在云端更新，**不用重装 App**；只有壳本身（图标、启动屏、原生功能）改动才需要重新出包安装。
- 断网时：已缓存页面由网页 Service Worker 兜底；完全无缓存时显示友好提示页可重试。

## 工程结构

```
ban-juan-shu-fang-app/
├── ios/                        # SwiftUI + WKWebView，无第三方依赖
│   ├── BanJuanShuFang.xcodeproj（共享 scheme，可云端 xcodebuild）
│   └── BanJuanShuFang/         # App 入口、WebView、Info.plist、启动屏、图标全套
├── android/                    # Kotlin + WebView，Gradle 工程
│   └── app/src/main/           # MainActivity、Manifest、图标五档
└── .github/workflows/
    ├── build-ios.yml           # macos runner 出未签名 IPA
    └── build-android.yml       # ubuntu + JDK17 + Gradle 出 APK
```

两端共同：App 名「半卷书坊」，包名 `com.mengwei.banjuan`，图标源自网页版 `icon-512.png`，深绿启动屏，下拉刷新，外部链接跳系统浏览器。

- iOS：左右滑返回手势、媒体自动播放、AVAudioSession playback + audio 后台模式、文件导入走网页 `input type=file` 系统选择器（iOS 17+ WKWebView 原生支持多选）。
- Android：返回键网页后退、文件选择器多选、菜单刷新/清缓存、debug 签名直装。minSdk 24，targetSdk 35。

## 定稿后出包步骤

1. GitHub 新建仓库（建议名 `banjuan-shufang-app`，私有即可），把本目录全部文件传到仓库根目录（保持 `.github/workflows/` 路径）。
2. 仓库 Actions 页分别手动运行 `Build iOS IPA (unsigned)` 和 `Build Android APK`（或 push 改动自动触发）。
3. 在对应运行的 Artifacts 里下载 `banjuan-ios-unsigned`（内含 banjuan-ios-unsigned.ipa）与 `banjuan-android`（内含单个 banjuan-android.apk）。
4. 安装：
   - iPhone：把 IPA 导入 Zeus 签名安装（与 mybox 相同流程，7 天续签以 Zeus 为准）。
   - 安卓：APK 直接安装（允许未知来源）。
5. 真机验收清单：底栏是否真液态玻璃（iOS）、四栏切换与选中态同步、阅读/播放底栏自动隐藏、启动屏、首页加载、下拉刷新、阅读翻页、听书播放与锁屏、书籍导入（TXT/EPUB）、书源导入、断网提示。

## 如实局限

- **iOS 锁屏/后台听书**：已声明 audio 后台模式并设置 playback 音频会话，但 WKWebView 内网页音频在锁屏后是否持续，仍受 iOS 系统策略影响，不能保证与原生播放器一致；定稿真机实测为准，必要时再做原生播放桥。
- **书源跨域（CORS）**：与网页版相同，多数书源站会拦截，App 壳不改变这一点（除非以后加原生网络桥）。
- **数据不互通**：导入书、进度、设置存在 App 的 WebView 本地，与 Safari 打开的网页版、与安卓版互不相通；卸载 App 会清掉。
- **未编译验证**：本机无 Xcode/Android SDK，本工程只做了文件/语法/图标校验，首次云端编译可能要修小问题（如 Xcode 版本差异），出包时现场处理。
- Android 本地无 Gradle Wrapper jar（仓库只放 wrapper properties），CI 用 setup-gradle 装 Gradle 8.9 编译；本地 Android Studio 打开会自动补齐。
