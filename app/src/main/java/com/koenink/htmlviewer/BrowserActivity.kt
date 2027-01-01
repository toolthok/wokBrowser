package com.koenink.htmlviewer

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Message
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout

/** Browser sederhana. Sengaja tanpa jembatan JavaScript: halaman web tidak bisa menyentuh file. */
class BrowserActivity : Activity() {

    private lateinit var web: WebView   // tab yang sedang tampil
    private val tabs = mutableListOf<WebView>()
    private lateinit var strip: LinearLayout
    private lateinit var holder: FrameLayout
    private val home = "https://www.google.com"
    private lateinit var address: EditText
    private var chooser: ValueCallback<Array<Uri>>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val d = resources.displayMetrics.density
        fun px(v: Int) = (v * d).toInt()

        address = EditText(this).apply {
            hint = "Ketik URL atau kata pencarian"
            setSingleLine()
            setSelectAllOnFocus(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setOnEditorActionListener { _, action, event ->
                val enter = event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN
                if (action == EditorInfo.IME_ACTION_GO || enter) {
                    open(text.toString())
                    true
                } else false
            }
        }

        fun button(label: String, action: () -> Unit) =
            Button(this, null, android.R.attr.borderlessButtonStyle).apply {
                text = label
                minWidth = 0
                minimumWidth = 0
                setPadding(px(12), 0, px(12), 0)
                setOnClickListener { action() }
            }

        val bar = LinearLayout(this).apply {
            addView(button("\u25C0") { if (web.canGoBack()) web.goBack() })
            addView(button("\u25B6") { if (web.canGoForward()) web.goForward() })
            addView(address, LinearLayout.LayoutParams(0, px(52), 1f))
            addView(button("\u21BB") { web.reload() })
            addView(button("</>") { inspect() })
        }

        strip = LinearLayout(this)
        holder = FrameLayout(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(HorizontalScrollView(this@BrowserActivity).apply { addView(strip) })
            addView(bar)
            addView(holder, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        setContentView(root)

        val prefs = getSharedPreferences("browser", MODE_PRIVATE)
        val saved = prefs.getString("tabs", null)?.split("\n")?.filter { it.isNotBlank() }
            ?: listOf(prefs.getString("url", null) ?: home)
        val last = prefs.getInt("current", 0)
        saved.forEach { addTab(it) }
        if (tabs.isEmpty()) addTab(home)
        select(last.coerceIn(0, tabs.size - 1))
    }

    private fun addTab(url: String?): WebView {
        val w = newWeb()
        tabs.add(w)
        if (url != null) {
            w.tag = url
            w.loadUrl(url)
        }
        select(tabs.size - 1)
        return w
    }

    private fun select(index: Int) {
        web = tabs[index]
        holder.removeAllViews()
        holder.addView(web)
        address.clearFocus()
        address.setText(web.tag as? String ?: "")
        renderTabs()
        save()
    }

    private fun closeTab(index: Int) {
        if (index !in tabs.indices) return
        val old = tabs.removeAt(index)
        holder.removeView(old)
        old.destroy()
        if (tabs.isEmpty()) {
            addTab(home)
            return
        }
        val now = tabs.indexOf(web)
        select(if (now >= 0) now else index.coerceAtMost(tabs.size - 1))
    }

    private fun save() {
        getSharedPreferences("browser", MODE_PRIVATE).edit()
            .putString("tabs", tabs.mapNotNull { it.tag as? String }.joinToString("\n"))
            .putInt("current", tabs.indexOf(web))
            .apply()
    }

    private fun renderTabs() {
        strip.removeAllViews()
        fun chip(label: String, action: () -> Unit) =
            Button(this, null, android.R.attr.borderlessButtonStyle).apply {
                text = label
                isAllCaps = false
                minWidth = 0
                minimumWidth = 0
                setOnClickListener { action() }
                strip.addView(this)
            }
        tabs.forEachIndexed { i, w ->
            val name = w.title?.takeIf { it.isNotBlank() } ?: "Tab baru"
            val active = w === web
            val tab = chip(name.take(18)) { select(i) }
            tab.alpha = if (active) 1f else 0.55f
            if (active) chip("\u2715") { closeTab(i) }
        }
        chip("\uFF0B") {
            addTab(home)
            address.requestFocus()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun newWeb(): WebView {
        val w = WebView(this)
        w.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportMultipleWindows(true)
        }
        w.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val u = request?.url ?: return false
                if (u.scheme == "http" || u.scheme == "https") return false
                external(u)   // mailto:, tel:, whatsapp:, dll.
                return true
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                if (view == null || url == null || !url.startsWith("http")) return
                view.tag = url
                if (view === web && !address.hasFocus()) address.setText(url)
                if (view in tabs) save()
            }
        }
        w.webChromeClient = object : WebChromeClient() {
            override fun onReceivedTitle(view: WebView?, title: String?) {
                renderTabs()
            }

            // Link target=_blank / window.open dibuka di tab baru.
            override fun onCreateWindow(view: WebView?, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message?): Boolean {
                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                if (!isUserGesture) return false
                transport.webView = addTab(null)
                resultMsg.sendToTarget()
                return true
            }

            override fun onCloseWindow(window: WebView?) {
                closeTab(tabs.indexOf(window))
            }

            override fun onShowFileChooser(
                webView: WebView?,
                callback: ValueCallback<Array<Uri>>?,
                params: FileChooserParams?
            ): Boolean {
                chooser?.onReceiveValue(null)
                chooser = callback
                val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, params?.mode == FileChooserParams.MODE_OPEN_MULTIPLE)
                }
                return try {
                    startActivityForResult(Intent.createChooser(intent, "Pilih file"), 1)
                    true
                } catch (e: Exception) {
                    chooser = null
                    false
                }
            }
        }
        // Unduhan diserahkan ke browser HP.
        w.setDownloadListener { url, _, _, _, _ -> external(Uri.parse(url)) }
        return w
    }

    /** Inspect element: pasang/lepas Eruda (assets/eruda.min.js) di halaman tab aktif. */
    private fun inspect() {
        val target = web
        target.evaluateJavascript(
            "(function(){if(window.__wokInspect){window.eruda.destroy();window.__wokInspect=false;return true}return false})()"
        ) { removed ->
            if (removed == "true") return@evaluateJavascript
            val lib = assets.open("eruda.min.js").bufferedReader().use { it.readText() }
            // define/module disembunyikan supaya Eruda selalu terpasang di window.
            target.evaluateJavascript(
                "(function(){var define,module,exports;\n" + lib +
                    "\n}).call(window);eruda.init();eruda.show('elements');window.__wokInspect=true;",
                null
            )
        }
    }

    private fun open(input: String) {
        val t = input.trim()
        if (t.isEmpty()) return
        val local = Regex("^(localhost|127\\.0\\.0\\.1|192\\.168\\.[0-9.]+|10\\.[0-9.]+)(:\\d+)?(/.*)?$")
        val url = when {
            t.startsWith("http://") || t.startsWith("https://") -> t
            local.matches(t) -> "http://$t"
            !t.contains(' ') && t.contains('.') -> "https://$t"
            else -> "https://www.google.com/search?q=" + Uri.encode(t)
        }
        address.clearFocus()
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(address.windowToken, 0)
        address.setText(url)
        web.tag = url
        web.loadUrl(url)
        save()
    }

    private fun external(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: Exception) {
        }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 1) return
        chooser?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data))
        chooser = null
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else moveTaskToBack(true)
    }
}
