package com.koenink.htmlviewer

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView

/** gitUploader bawaan app: assets/gitUploader.html dengan origin tetap agar token tersimpan. */
class GitUploaderActivity : Activity() {

    private lateinit var web: WebView
    private var chooser: ValueCallback<Array<Uri>>? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        web.fitsSystemWindows = false
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
        }
        web.webChromeClient = object : WebChromeClient() {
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
        val frame = android.widget.FrameLayout(this)
        frame.fitsSystemWindows = true
        frame.addView(web)
        setContentView(frame)

        val origin = "https://gituploader.viewer.local/"
        val html = assets.open("gitUploader.html").bufferedReader().use { it.readText() }
        web.loadDataWithBaseURL(origin, html, "text/html", "UTF-8", origin)
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 1) return
        chooser?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data))
        chooser = null
    }

    // Kembali = sembunyikan saja, supaya daftar file tidak hilang.
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        moveTaskToBack(true)
    }
}
