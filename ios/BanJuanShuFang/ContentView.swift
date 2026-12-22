import SwiftUI
import WebKit

/// 半卷书坊 App 壳：真原生液态玻璃底栏（系统 TabView，iOS 26 自动液态玻璃，
/// 与 mybox 成功路线一致：旧 SDK 编译 + 版本戳 patch 启用，见 workflow 注释）。
/// 网页以 ?app=ios 打开并隐藏自带底栏；原生底栏点击经 JS 桥 switchTab 切页，
/// 网页状态经 webkit.messageHandlers.banjuan 回报同步选中态/阅读播放时隐藏底栏。
/// 内容云端更新（https://mengkings.github.io/?app=ios），新章不用重装。
final class BridgeState: ObservableObject {
    @Published var selectedTab = "home"
    @Published var hideTabBar = false
    @Published var loadFailed = false
    @Published var reloadToken = 0
    var webView: WKWebView?
    var coordinator: AnyObject?
    var pendingReload = false
    var syncingFromWeb = false

    func sharedWebView() -> WKWebView {
        if let webView { return webView }
        let web = WebView.makeShared(bridge: self)
        webView = web
        return web
    }

    func nativeSelect(_ tab: String) {
        guard !syncingFromWeb else { return }
        webView?.evaluateJavaScript(
            "window.BanJuanApp&&BanJuanApp.switchTab('\(tab)')",
            completionHandler: nil)
    }

    func handleWebState(tab: String?, view: String?) {
        syncingFromWeb = true
        if let tab, ["home", "shelf", "discover", "me"].contains(tab) {
            selectedTab = tab
        }
        hideTabBar = (view == "reader" || view == "player")
        DispatchQueue.main.async { self.syncingFromWeb = false }
    }
}

struct ContentView: View {
    @StateObject private var bridge = BridgeState()

    var body: some View {
        ZStack {
            // 真原生 TabView 承载底栏（iOS 26 液态玻璃放大镜胶囊）；
            // 四个标签页共用同一个 WKWebView（切页时搬移挂载），
            // 不能把 TabView 盖在网页上层——其内容区不透明会挡住网页（首版黑屏教训）。
            TabView(selection: $bridge.selectedTab) {
                WebHost(bridge: bridge, tab: "home")
                    .ignoresSafeArea()
                    .tabItem { Label("首页", systemImage: "house") }
                    .tag("home")
                WebHost(bridge: bridge, tab: "shelf")
                    .ignoresSafeArea()
                    .tabItem { Label("书架", systemImage: "books.vertical") }
                    .tag("shelf")
                WebHost(bridge: bridge, tab: "discover")
                    .ignoresSafeArea()
                    .tabItem { Label("发现", systemImage: "safari") }
                    .tag("discover")
                WebHost(bridge: bridge, tab: "me")
                    .ignoresSafeArea()
                    .tabItem { Label("我的", systemImage: "person") }
                    .tag("me")
            }
            .tint(Color(red: 0.07, green: 0.36, blue: 0.29))
            .toolbar(bridge.hideTabBar ? .hidden : .visible, for: .tabBar)
            .animation(.easeInOut(duration: 0.25), value: bridge.hideTabBar)
            .onChange(of: bridge.selectedTab) { _, tab in
                bridge.nativeSelect(tab)
            }

            if bridge.loadFailed {
                VStack(spacing: 16) {
                    Text("半卷书坊")
                        .font(.system(size: 28, weight: .semibold, design: .serif))
                    Text("网络连不上，书架在云端。\n检查网络后重试；已缓存的页面可能仍可打开。")
                        .multilineTextAlignment(.center)
                        .foregroundStyle(.secondary)
                    Button("重新加载") {
                        bridge.loadFailed = false
                        bridge.pendingReload = true
                        bridge.reloadToken += 1
                    }
                    .buttonStyle(.borderedProminent)
                }
                .padding(32)
                .background(Color(red: 0.96, green: 0.94, blue: 0.89).ignoresSafeArea())
            }
        }
    }
}

/// 标签页宿主：把共享 WKWebView 搬进当前选中标签页的容器。
struct WebHost: UIViewRepresentable {
    @ObservedObject var bridge: BridgeState
    let tab: String
    func makeUIView(context: Context) -> UIView {
        let v = UIView()
        v.backgroundColor = UIColor(red: 0.96, green: 0.94, blue: 0.89, alpha: 1)
        return v
    }
    func updateUIView(_ container: UIView, context: Context) {
        guard bridge.selectedTab == tab else { return }
        let web = bridge.sharedWebView()
        if web.superview !== container {
            web.removeFromSuperview()
            web.translatesAutoresizingMaskIntoConstraints = false
            container.addSubview(web)
            NSLayoutConstraint.activate([
                web.leadingAnchor.constraint(equalTo: container.leadingAnchor),
                web.trailingAnchor.constraint(equalTo: container.trailingAnchor),
                web.topAnchor.constraint(equalTo: container.topAnchor),
                web.bottomAnchor.constraint(equalTo: container.bottomAnchor),
            ])
        }
        if bridge.pendingReload {
            bridge.pendingReload = false
            web.load(URLRequest(url: WebView.homeURL))
        }
    }
}

struct WebView: UIViewRepresentable {
    @ObservedObject var bridge: BridgeState
    static let homeURL = URL(string: "https://mengkings.github.io/?app=ios")!
    static let homeHost = "mengkings.github.io"

    func makeCoordinator() -> Coordinator { Coordinator(bridge) }

    static func makeShared(bridge: BridgeState) -> WKWebView {
        let coordinator = Coordinator(bridge)
        bridge.coordinator = coordinator
        let config = WKWebViewConfiguration()
        config.allowsInlineMediaPlayback = true
        config.mediaTypesRequiringUserActionForPlayback = []
        config.preferences.javaScriptCanOpenWindowsAutomatically = true
        config.websiteDataStore = .default()
        config.userContentController.add(coordinator, name: "banjuan")
        let webView = WKWebView(frame: .zero, configuration: config)
        webView.navigationDelegate = coordinator
        webView.uiDelegate = coordinator
        webView.allowsBackForwardNavigationGestures = true
        webView.scrollView.contentInsetAdjustmentBehavior = .never
        webView.backgroundColor = UIColor(red: 0.96, green: 0.94, blue: 0.89, alpha: 1)
        webView.isOpaque = true
        let refresh = UIRefreshControl()
        refresh.addTarget(coordinator,
                          action: #selector(Coordinator.pullRefresh(_:)),
                          for: .valueChanged)
        webView.scrollView.refreshControl = refresh
        coordinator.webView = webView
        webView.load(URLRequest(url: Self.homeURL))
        return webView
    }

    func makeUIView(context: Context) -> WKWebView { bridge.sharedWebView() }

    func updateUIView(_ webView: WKWebView, context: Context) {
        if context.coordinator.lastReloadToken != bridge.reloadToken {
            context.coordinator.lastReloadToken = bridge.reloadToken
            webView.load(URLRequest(url: Self.homeURL))
        }
    }

    final class Coordinator: NSObject, WKNavigationDelegate, WKUIDelegate,
                             WKScriptMessageHandler {
        let bridge: BridgeState
        weak var webView: WKWebView?
        var lastReloadToken = 0
        init(_ bridge: BridgeState) { self.bridge = bridge }

        func userContentController(_ controller: WKUserContentController,
                                   didReceive message: WKScriptMessage) {
            guard message.name == "banjuan",
                  let body = message.body as? [String: Any] else { return }
            DispatchQueue.main.async {
                self.bridge.handleWebState(tab: body["tab"] as? String,
                                           view: body["view"] as? String)
            }
        }

        @objc func pullRefresh(_ sender: UIRefreshControl) {
            webView?.reload()
            DispatchQueue.main.asyncAfter(deadline: .now() + 1.2) {
                sender.endRefreshing()
            }
        }

        func webView(_ webView: WKWebView,
                     decidePolicyFor navigationAction: WKNavigationAction,
                     decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
            guard let url = navigationAction.request.url else {
                decisionHandler(.allow); return
            }
            if let scheme = url.scheme, scheme != "http", scheme != "https" {
                UIApplication.shared.open(url)
                decisionHandler(.cancel)
                return
            }
            if navigationAction.navigationType == .linkActivated,
               let host = url.host, host != WebView.homeHost {
                UIApplication.shared.open(url)
                decisionHandler(.cancel)
                return
            }
            decisionHandler(.allow)
        }

        func webView(_ webView: WKWebView,
                     createWebViewWith configuration: WKWebViewConfiguration,
                     for navigationAction: WKNavigationAction,
                     windowFeatures: WKWindowFeatures) -> WKWebView? {
            if let url = navigationAction.request.url {
                if let host = url.host, host != WebView.homeHost {
                    UIApplication.shared.open(url)
                } else {
                    webView.load(navigationAction.request)
                }
            }
            return nil
        }

        func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
            DispatchQueue.main.async { self.bridge.loadFailed = false }
        }

        func webView(_ webView: WKWebView,
                     didFailProvisionalNavigation navigation: WKNavigation!,
                     withError error: Error) {
            DispatchQueue.main.async { self.bridge.loadFailed = true }
        }
    }
}
