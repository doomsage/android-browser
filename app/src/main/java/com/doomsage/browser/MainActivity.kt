package com.doomsage.browser

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Message
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.ByteArrayInputStream

class MainActivity : Activity() {

    private lateinit var webContainer: FrameLayout
    private lateinit var overlay: FrameLayout
    private lateinit var homeView: ScrollView
    private lateinit var speedDial: LinearLayout
    private lateinit var address: EditText
    private lateinit var progress: ProgressBar
    private lateinit var btnBack: ImageButton
    private lateinit var btnForward: ImageButton
    private lateinit var btnReload: ImageButton
    private lateinit var tabCount: TextView

    private lateinit var prefs: Prefs
    private lateinit var blocker: AdBlocker

    private val tabs = ArrayList<Tab>()
    private var active: Tab? = null
    private var nextId = 1L

    @Volatile
    private var blocked = 0

    private val defaultUa: String by lazy { WebSettings.getDefaultUserAgent(this) }
    private val desktopUa =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    private inner class Tab(val id: Long) {
        val webView: WebView = WebView(this@MainActivity)
        var title: String = "New tab"
        var url: String = ""
        var hasPage: Boolean = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        blocker = AdBlocker(this)
        setContentView(R.layout.activity_main)

        webContainer = findViewById(R.id.web_container)
        overlay = findViewById(R.id.overlay)
        homeView = findViewById(R.id.home)
        speedDial = findViewById(R.id.speed_dial)
        address = findViewById(R.id.address)
        progress = findViewById(R.id.progress)
        btnBack = findViewById(R.id.btn_back)
        btnForward = findViewById(R.id.btn_forward)
        btnReload = findViewById(R.id.btn_reload)
        tabCount = findViewById(R.id.tab_count)

        btnBack.setOnClickListener {
            val t = active
            if (t != null && t.webView.canGoBack()) t.webView.goBack()
        }
        btnForward.setOnClickListener {
            val t = active
            if (t != null && t.webView.canGoForward()) t.webView.goForward()
        }
        btnReload.setOnClickListener {
            val t = active ?: return@setOnClickListener
            if (t.webView.progress in 1..99) t.webView.stopLoading() else t.webView.reload()
        }
        findViewById<View>(R.id.btn_tabs).setOnClickListener { showTabSwitcher() }
        findViewById<View>(R.id.btn_menu).setOnClickListener { showMenu() }

        address.setOnEditorActionListener { _, actionId, event ->
            val enter = event != null && event.keyCode == KeyEvent.KEYCODE_ENTER &&
                event.action == KeyEvent.ACTION_DOWN
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE || enter) {
                go(address.text.toString())
                true
            } else {
                false
            }
        }
        address.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) address.setSelection(0, address.text.length)
        }

        buildSpeedDial()
        newTab()
    }

    // ---------------------------------------------------------------- tabs

    private fun newTab(select: Boolean = true): Tab {
        val t = Tab(nextId)
        nextId += 1
        configure(t)
        webContainer.addView(
            t.webView,
            FrameLayout.LayoutParams(MP, MP)
        )
        tabs.add(t)
        if (select) switchTo(t) else t.webView.visibility = View.GONE
        updateTabCount()
        return t
    }

    private fun switchTo(t: Tab) {
        active = t
        for (x in tabs) x.webView.visibility = if (x === t) View.VISIBLE else View.GONE
        showHome(!t.hasPage)
        setAddress(t.url)
        syncNav()
        updateTabCount()
    }

    private fun closeTab(t: Tab) {
        tabs.remove(t)
        webContainer.removeView(t.webView)
        t.webView.destroy()
        if (tabs.isEmpty()) {
            newTab()
        } else if (t === active) {
            switchTo(tabs[tabs.size - 1])
        } else {
            updateTabCount()
        }
    }

    private fun updateTabCount() {
        tabCount.text = tabs.size.toString()
    }

    private fun syncNav() {
        val t = active ?: return
        btnBack.isEnabled = t.webView.canGoBack()
        btnBack.alpha = if (btnBack.isEnabled) 1f else 0.3f
        btnForward.isEnabled = t.webView.canGoForward()
        btnForward.alpha = if (btnForward.isEnabled) 1f else 0.3f
    }

    private fun showHome(show: Boolean) {
        homeView.visibility = if (show) View.VISIBLE else View.GONE
    }

    // ------------------------------------------------------------- webview

    private fun configure(tab: Tab) {
        val wv = tab.webView
        wv.setBackgroundColor(0xFF050505.toInt())
        val s = wv.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.databaseEnabled = true
        s.setSupportZoom(true)
        s.builtInZoomControls = true
        s.displayZoomControls = false
        s.loadWithOverviewMode = true
        s.useWideViewPort = true
        s.setSupportMultipleWindows(true)
        s.javaScriptCanOpenWindowsAutomatically = true
        s.mediaPlaybackRequiresUserGesture = false
        s.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        s.cacheMode = WebSettings.LOAD_DEFAULT
        s.userAgentString = if (prefs.desktop) desktopUa else defaultUa
        wv.isScrollbarFadingEnabled = true
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)

        wv.webViewClient = object : WebViewClient() {

            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                if (request != null && prefs.adBlock && !request.isForMainFrame) {
                    val host = request.url.host
                    if (host != null && blocker.isBlocked(host)) {
                        blocked += 1
                        return WebResourceResponse(
                            "text/plain",
                            "utf-8",
                            ByteArrayInputStream(ByteArray(0))
                        )
                    }
                }
                return null
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val u = request?.url ?: return false
                val scheme = u.scheme ?: return false
                if (scheme == "http" || scheme == "https" || scheme == "about" ||
                    scheme == "data" || scheme == "file"
                ) {
                    return false
                }
                return try {
                    startActivity(Intent(Intent.ACTION_VIEW, u))
                    true
                } catch (e: Exception) {
                    true
                }
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                tab.hasPage = true
                if (url != null) tab.url = url
                if (view === active?.webView) {
                    showHome(false)
                    progress.progress = 0
                    progress.visibility = View.VISIBLE
                    btnReload.setImageResource(R.drawable.ic_close)
                    setAddress(tab.url)
                    syncNav()
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (url != null) tab.url = url
                val t = view?.title
                if (t != null && t.isNotBlank()) tab.title = t
                if (view === active?.webView) {
                    progress.visibility = View.GONE
                    btnReload.setImageResource(R.drawable.ic_refresh)
                    setAddress(tab.url)
                    syncNav()
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                if (request?.isForMainFrame != true) return
                if (view === active?.webView) {
                    progress.visibility = View.GONE
                    btnReload.setImageResource(R.drawable.ic_refresh)
                }
                view?.loadDataWithBaseURL(
                    null,
                    errorPage(request.url.toString()),
                    "text/html",
                    "utf-8",
                    null
                )
            }
        }

        wv.webChromeClient = object : WebChromeClient() {

            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (view === active?.webView) {
                    progress.progress = newProgress
                    progress.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
                }
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                if (title != null && title.isNotBlank()) tab.title = title
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                val t = newTab()
                val transport = resultMsg?.obj as? WebView.WebViewTransport
                transport?.webView = t.webView
                resultMsg?.sendToTarget()
                return true
            }
        }

        wv.setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
            startDownload(url, userAgent, contentDisposition, mimetype)
        }

        wv.setOnLongClickListener {
            val hit = wv.hitTestResult
            val link = hit.extra
            val isLink = hit.type == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
                hit.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
            if (isLink && link != null) {
                showLinkSheet(link)
                true
            } else {
                false
            }
        }
    }

    // ------------------------------------------------------------- address

    private fun go(input: String) {
        val text = input.trim()
        if (text.isEmpty()) return
        val t = active ?: newTab()
        t.webView.loadUrl(normalize(text))
        hideKeyboard()
        hideOverlay()
    }

    private fun normalize(text: String): String {
        val t = text.trim()
        if (t.startsWith("http://") || t.startsWith("https://") ||
            t.startsWith("file://") || t.startsWith("about:")
        ) {
            return t
        }
        val looksLikeHost = !t.contains(" ") && (t.contains(".") || t == "localhost")
        if (looksLikeHost) return "https://$t"
        return "https://duckduckgo.com/?q=" + Uri.encode(t)
    }

    private fun setAddress(url: String) {
        address.setText(if (url.isEmpty()) "" else pretty(url))
        address.setSelection(0)
    }

    private fun pretty(url: String): String {
        var u = url
        if (u.startsWith("https://")) u = u.substring(8)
        else if (u.startsWith("http://")) u = u.substring(7)
        if (u.endsWith("/")) u = u.substring(0, u.length - 1)
        return u
    }

    // ------------------------------------------------------------ downloads

    private fun startDownload(
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimetype: String?
    ) {
        try {
            val name = URLUtil.guessFileName(url, contentDisposition, mimetype)
            val req = DownloadManager.Request(Uri.parse(url))
            if (mimetype != null) req.setMimeType(mimetype)
            if (userAgent != null) req.addRequestHeader("User-Agent", userAgent)
            val cookie = CookieManager.getInstance().getCookie(url)
            if (cookie != null) req.addRequestHeader("Cookie", cookie)
            req.setTitle(name)
            req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            dm.enqueue(req)
            toast("Downloading " + name)
        } catch (e: Exception) {
            toast("Could not start the download")
        }
    }

    private fun openDownloads() {
        try {
            startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
        } catch (e: Exception) {
            toast("No downloads app found")
        }
    }

    // --------------------------------------------------------------- panels

    private fun showTabSwitcher() {
        overlay.removeAllViews()
        overlay.visibility = View.VISIBLE
        overlay.addView(scrim(), FrameLayout.LayoutParams(MP, MP))

        val sheet = LinearLayout(this)
        sheet.orientation = LinearLayout.VERTICAL
        sheet.setBackgroundResource(R.drawable.bg_sheet)
        sheet.setPadding(dp(18), dp(16), dp(18), dp(22))

        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL

        val label = TextView(this)
        label.text = "TABS"
        label.setTextColor(GOLD)
        label.textSize = 11f
        label.letterSpacing = 0.24f
        label.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        head.addView(label, LinearLayout.LayoutParams(0, WC, 1f))

        val addBtn = TextView(this)
        addBtn.text = "New tab"
        addBtn.setTextColor(Color.BLACK)
        addBtn.textSize = 12f
        addBtn.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        addBtn.setBackgroundResource(R.drawable.bg_pill_gold)
        addBtn.setPadding(dp(16), dp(9), dp(16), dp(9))
        addBtn.setOnClickListener {
            hideOverlay()
            newTab()
        }
        head.addView(addBtn, LinearLayout.LayoutParams(WC, WC))
        sheet.addView(head, LinearLayout.LayoutParams(MP, WC))

        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        for (t in tabs.toList()) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(dp(14), dp(12), dp(10), dp(12))
            row.setBackgroundResource(if (t === active) R.drawable.bg_tile_active else R.drawable.bg_tile)

            val col = LinearLayout(this)
            col.orientation = LinearLayout.VERTICAL

            val title = TextView(this)
            title.text = if (t.hasPage) t.title else "New tab"
            title.setTextColor(CREAM)
            title.textSize = 14f
            title.maxLines = 1
            col.addView(title, LinearLayout.LayoutParams(MP, WC))

            val sub = TextView(this)
            sub.text = if (t.url.isEmpty()) "Speed dial" else pretty(t.url)
            sub.setTextColor(MUTED)
            sub.textSize = 11f
            sub.maxLines = 1
            col.addView(sub, LinearLayout.LayoutParams(MP, WC))

            row.addView(col, LinearLayout.LayoutParams(0, WC, 1f))

            val close = TextView(this)
            close.text = "Close"
            close.setTextColor(MUTED)
            close.textSize = 11f
            close.setPadding(dp(12), dp(8), dp(12), dp(8))
            close.setOnClickListener {
                closeTab(t)
                if (tabs.isNotEmpty()) showTabSwitcher() else hideOverlay()
            }
            row.addView(close, LinearLayout.LayoutParams(WC, WC))

            row.setOnClickListener {
                hideOverlay()
                switchTo(t)
            }

            val lp = LinearLayout.LayoutParams(MP, WC)
            lp.topMargin = dp(8)
            list.addView(row, lp)
        }

        val scroll = ScrollView(this)
        scroll.addView(list)
        val slp = LinearLayout.LayoutParams(MP, WC)
        slp.topMargin = dp(10)
        sheet.addView(scroll, slp)

        overlay.addView(
            sheet,
            FrameLayout.LayoutParams(MP, WC, Gravity.BOTTOM)
        )
    }

    private fun showMenu() {
        overlay.removeAllViews()
        overlay.visibility = View.VISIBLE
        overlay.addView(scrim(), FrameLayout.LayoutParams(MP, MP))

        val sheet = LinearLayout(this)
        sheet.orientation = LinearLayout.VERTICAL
        sheet.setBackgroundResource(R.drawable.bg_sheet)
        sheet.setPadding(dp(22), dp(18), dp(22), dp(22))

        addToggle(sheet, "Ad and tracker blocking", prefs.adBlock) { on ->
            prefs.adBlock = on
            applySettings()
        }
        addToggle(sheet, "Desktop site", prefs.desktop) { on ->
            prefs.desktop = on
            applySettings()
        }
        addAction(sheet, "Downloads") {
            hideOverlay()
            openDownloads()
        }
        addAction(sheet, "New tab") {
            hideOverlay()
            newTab()
        }

        val foot = TextView(this)
        foot.text = "$blocked requests blocked on this run"
        foot.setTextColor(MUTED)
        foot.textSize = 11f
        foot.setPadding(dp(4), dp(16), dp(4), 0)
        sheet.addView(foot, LinearLayout.LayoutParams(MP, WC))

        overlay.addView(
            sheet,
            FrameLayout.LayoutParams(MP, WC, Gravity.BOTTOM)
        )
    }

    private fun addToggle(
        parent: LinearLayout,
        title: String,
        initial: Boolean,
        onChange: (Boolean) -> Unit
    ) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(4), dp(14), dp(4), dp(14))

        val label = TextView(this)
        label.text = title
        label.setTextColor(CREAM)
        label.textSize = 15f
        row.addView(label, LinearLayout.LayoutParams(0, WC, 1f))

        val pill = TextView(this)
        var state = initial
        pill.textSize = 10f
        pill.letterSpacing = 0.2f
        pill.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        pill.setPadding(dp(14), dp(7), dp(14), dp(7))
        paintPill(pill, state)
        row.addView(pill, LinearLayout.LayoutParams(WC, WC))

        row.setOnClickListener {
            state = !state
            paintPill(pill, state)
            onChange(state)
        }
        parent.addView(row, LinearLayout.LayoutParams(MP, WC))
    }

    private fun paintPill(pill: TextView, on: Boolean) {
        pill.text = if (on) "ON" else "OFF"
        pill.setBackgroundResource(if (on) R.drawable.bg_pill_gold else R.drawable.bg_pill_off)
        pill.setTextColor(if (on) Color.BLACK else MUTED)
    }

    private fun addAction(parent: LinearLayout, title: String, onClick: () -> Unit) {
        val row = TextView(this)
        row.text = title
        row.setTextColor(CREAM)
        row.textSize = 15f
        row.setPadding(dp(4), dp(14), dp(4), dp(14))
        row.setOnClickListener { onClick() }
        parent.addView(row, LinearLayout.LayoutParams(MP, WC))
    }

    private fun scrim(): View {
        val v = View(this)
        v.setBackgroundColor(0xE6000000.toInt())
        v.setOnClickListener { hideOverlay() }
        return v
    }

    private fun hideOverlay() {
        overlay.removeAllViews()
        overlay.visibility = View.GONE
    }

    private fun applySettings() {
        for (t in tabs) {
            t.webView.settings.userAgentString = if (prefs.desktop) desktopUa else defaultUa
        }
        val t = active
        if (t != null && t.hasPage) t.webView.reload()
    }

    // ---------------------------------------------------------- link sheet

    private fun showLinkSheet(link: String) {
        val items = arrayOf(
            "Open in new tab",
            "Open in background",
            "Copy link",
            "Share link"
        )
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(shorten(link))
            .setItems(items) { _, which ->
                when (which) {
                    0 -> {
                        val t = newTab()
                        t.webView.loadUrl(link)
                    }
                    1 -> {
                        val t = newTab(select = false)
                        t.webView.loadUrl(link)
                        toast("Opened in the background")
                    }
                    2 -> {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("link", link))
                        toast("Link copied")
                    }
                    else -> {
                        val i = Intent(Intent.ACTION_SEND)
                        i.type = "text/plain"
                        i.putExtra(Intent.EXTRA_TEXT, link)
                        startActivity(Intent.createChooser(i, "Share link"))
                    }
                }
            }
            .show()
    }

    private fun shorten(u: String): String {
        return if (u.length > 64) u.substring(0, 61) + "..." else u
    }

    // ------------------------------------------------------------ speed dial

    private fun buildSpeedDial() {
        speedDial.removeAllViews()
        var i = 0
        while (i < DIAL.size) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            var j = 0
            while (j < 2) {
                val idx = i + j
                if (idx < DIAL.size) {
                    val item = DIAL[idx]
                    val tile = tileView(item[0], item[1], item[2])
                    val lp = LinearLayout.LayoutParams(0, WC, 1f)
                    if (j == 0) lp.rightMargin = dp(10)
                    row.addView(tile, lp)
                } else {
                    row.addView(View(this), LinearLayout.LayoutParams(0, dp(1), 1f))
                }
                j += 1
            }
            val rlp = LinearLayout.LayoutParams(MP, WC)
            if (i > 0) rlp.topMargin = dp(10)
            speedDial.addView(row, rlp)
            i += 2
        }
    }

    private fun tileView(label: String, host: String, glyph: String): LinearLayout {
        val v = LinearLayout(this)
        v.orientation = LinearLayout.VERTICAL
        v.setBackgroundResource(R.drawable.bg_tile)
        v.setPadding(dp(16), dp(16), dp(16), dp(16))

        val g = TextView(this)
        g.text = glyph
        g.setTextColor(GOLD)
        g.textSize = 20f
        g.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        v.addView(g, LinearLayout.LayoutParams(WC, WC))

        val name = TextView(this)
        name.text = label
        name.setTextColor(CREAM)
        name.textSize = 14f
        name.setPadding(0, dp(12), 0, 0)
        v.addView(name, LinearLayout.LayoutParams(MP, WC))

        val sub = TextView(this)
        sub.text = host
        sub.setTextColor(MUTED)
        sub.textSize = 10f
        sub.maxLines = 1
        sub.setPadding(0, dp(3), 0, 0)
        v.addView(sub, LinearLayout.LayoutParams(MP, WC))

        v.setOnClickListener { go(host) }
        return v
    }

    // ---------------------------------------------------------------- misc

    private fun errorPage(url: String): String {
        val safe = url.replace("<", "&lt;")
        return "<html><head><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
            "<style>body{background:#050505;color:#F8F8D4;font-family:sans-serif;margin:0;height:100vh;" +
            "display:flex;align-items:center;justify-content:center;text-align:center}" +
            ".b{padding:28px}h1{font-size:12px;letter-spacing:.3em;color:#D4AF37;text-transform:uppercase;" +
            "margin:0 0 14px}p{font-size:14px;color:#8A8474;line-height:1.6;margin:0 0 8px}" +
            "code{color:#F8F8D4;font-size:12px;word-break:break-all}</style></head><body><div class=\"b\">" +
            "<h1>Page did not load</h1><p>Check the connection and pull to try again.</p>" +
            "<p><code>" + safe + "</code></p></div></body></html>"
    }

    private fun hideKeyboard() {
        try {
            val im = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            im.hideSoftInputFromWindow(address.windowToken, 0)
        } catch (e: Exception) {
        }
        address.clearFocus()
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun dp(v: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            v.toFloat(),
            resources.displayMetrics
        ).toInt()
    }

    override fun onBackPressed() {
        if (overlay.visibility == View.VISIBLE) {
            hideOverlay()
            return
        }
        val t = active
        if (t != null && t.webView.canGoBack()) {
            t.webView.goBack()
            return
        }
        if (t != null && tabs.size > 1) {
            closeTab(t)
            return
        }
        super.onBackPressed()
    }

    override fun onPause() {
        super.onPause()
        active?.webView?.onPause()
    }

    override fun onResume() {
        super.onResume()
        active?.webView?.onResume()
    }

    companion object {
        private val GOLD = 0xFFD4AF37.toInt()
        private val CREAM = 0xFFF8F8D4.toInt()
        private val MUTED = 0xFF8A8474.toInt()
        private val MP = ViewGroup.LayoutParams.MATCH_PARENT
        private val WC = ViewGroup.LayoutParams.WRAP_CONTENT

        private val DIAL = listOf(
            arrayOf("Doomsage", "doomsage.in", "D"),
            arrayOf("Locker", "locker.doomsage.in", "L"),
            arrayOf("Fetch", "fetch.doomsage.in", "F"),
            arrayOf("DoomCloud", "doomcloud.doomsage.in", "C")
        )
    }
}
