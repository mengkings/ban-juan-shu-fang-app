package com.mengwei.banjuan

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.core.content.ContextCompat
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.navigation.NavigationBarView
import com.google.android.material.bottomnavigation.BottomNavigationView
import org.json.JSONObject

/**
 * 半卷书坊安卓手机版（老板定：只出一个手机通用 APK，不做电视版/双包）。
 * 原生 Material 3 底栏（半透明玻璃近似）四栏，网页以 ?app=android 打开
 * 并隐藏自带底栏；原生点击经 JS 桥 switchTab 切页，网页经
 * BanJuanNative.onState 回报同步选中态，阅读/播放时隐藏原生底栏。
 * 内容云端更新，新章不用重装；导入书/进度存在 WebView 本地。
 */
class MainActivity : Activity() {

    private lateinit var webView: WebView
    private lateinit var refresher: SwipeRefreshLayout
    private lateinit var navBar: NavigationBarView
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var syncingFromWeb = false

    companion object {
        private const val HOME_URL = "https://mengkings.github.io/?app=android"
        private const val HOME_HOST = "mengkings.github.io"
        private const val FILE_CHOOSER = 1001
        private val TAB_IDS = listOf(1, 2, 3, 4)
        private val TAB_NAMES = listOf("home", "shelf", "discover", "me")
    }

    inner class NativeBridge {
        @JavascriptInterface
        fun onState(json: String) {
            runOnUiThread {
                try {
                    val obj = JSONObject(json)
                    val tab = obj.optString("tab", "home")
                    val view = obj.optString("view", "tab")
                    val idx = TAB_NAMES.indexOf(tab)
                    if (idx >= 0 && navBar.selectedItemId != TAB_IDS[idx]) {
                        syncingFromWeb = true
                        navBar.selectedItemId = TAB_IDS[idx]
                        syncingFromWeb = false
                    }
                    val hide = view == "reader" || view == "player"
                    navBar.animate().alpha(if (hide) 0f else 1f)
                        .translationY(if (hide) 90f else 0f).setDuration(220)
                        .withEndAction {
                            navBar.visibility = if (hide) View.GONE else View.VISIBLE
                        }.start()
                    if (!hide) navBar.visibility = View.VISIBLE
                } catch (e: Exception) {
                    // 网页回报异常不影响阅读
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        webView = WebView(this)
        refresher = SwipeRefreshLayout(this)
        refresher.addView(webView)

        // 原生底栏：Material 3 NavigationBar，半透明底色近似玻璃
        navBar = BottomNavigationView(this).apply {
            setBackgroundColor(Color.argb(235, 255, 253, 248))
            elevation = 18f
            val items = listOf(
                Triple(1, "首页", R.drawable.ic_home),
                Triple(2, "书架", R.drawable.ic_shelf),
                Triple(3, "发现", R.drawable.ic_discover),
                Triple(4, "我的", R.drawable.ic_person)
            )
            items.forEach { (id, title, icon) ->
                menu.add(0, id, id, title).icon =
                    ContextCompat.getDrawable(this@MainActivity, icon)
            }
            labelVisibilityMode = NavigationBarView.LABEL_VISIBILITY_LABELED
            setOnItemSelectedListener { item ->
                if (!syncingFromWeb) {
                    val idx = TAB_IDS.indexOf(item.itemId)
                    if (idx >= 0) {
                        webView.evaluateJavascript(
                            "window.BanJuanApp&&BanJuanApp.switchTab('${TAB_NAMES[idx]}')",
                            null
                        )
                    }
                }
                true
            }
        }

        val root = FrameLayout(this)
        root.addView(
            refresher,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        root.addView(
            navBar,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        )
        setContentView(root)

        with(webView.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = true
            allowContentAccess = true
            loadsImagesAutomatically = true
            useWideViewPort = true
            loadWithOverviewMode = true
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
        webView.addJavascriptInterface(NativeBridge(), "BanJuanNative")
        refresher.setOnRefreshListener { webView.reload() }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView, request: WebResourceRequest
            ): Boolean {
                val url = request.url
                if (url.scheme == "banjuan" && url.host == "retry") {
                    view.loadUrl(HOME_URL); return true
                }
                if ((url.scheme == "http" || url.scheme == "https") &&
                    url.host != HOME_HOST
                ) {
                    startActivity(Intent(Intent.ACTION_VIEW, url)); return true
                }
                if (url.scheme != "http" && url.scheme != "https") {
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, url)) }
                    return true
                }
                return false
            }

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                refresher.isRefreshing = true
            }

            override fun onPageFinished(view: WebView, url: String) {
                refresher.isRefreshing = false
            }

            override fun onReceivedError(
                view: WebView, request: WebResourceRequest, error: WebResourceError
            ) {
                if (request.isForMainFrame) {
                    refresher.isRefreshing = false
                    view.loadDataWithBaseURL(
                        HOME_URL,
                        """<meta name="viewport" content="width=device-width,initial-scale=1">
                        <body style="background:#F5F0E4;font-family:sans-serif;text-align:center;padding:64px 32px">
                        <h1 style="color:#123B2F">半卷书坊</h1>
                        <p>网络连不上，书架在云端。<br>检查网络后重试。</p>
                        <p><a href="banjuan://retry" style="color:#123B2F;font-size:18px">重新加载</a></p></body>""",
                        "text/html", "UTF-8", null
                    )
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                view: WebView,
                callback: ValueCallback<Array<Uri>>,
                params: FileChooserParams
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                val intent = params.createIntent().apply {
                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                }
                return try {
                    startActivityForResult(intent, FILE_CHOOSER)
                    true
                } catch (e: Exception) {
                    fileCallback = null
                    false
                }
            }
        }

        if (savedInstanceState == null) webView.loadUrl(HOME_URL)
        else webView.restoreState(savedInstanceState)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != FILE_CHOOSER) return
        val uris = mutableListOf<Uri>()
        if (resultCode == RESULT_OK && data != null) {
            data.clipData?.let { clip ->
                for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri)
            }
            if (uris.isEmpty()) data.data?.let { uris.add(it) }
        }
        fileCallback?.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
        fileCallback = null
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (webView.canGoBack()) webView.goBack() else super.onBackPressed()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, 1, 0, "刷新")
        menu.add(0, 2, 0, "清除缓存")
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            1 -> webView.reload()
            2 -> { webView.clearCache(true); webView.reload() }
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    override fun onDestroy() {
        webView.destroy()
        super.onDestroy()
    }
}
