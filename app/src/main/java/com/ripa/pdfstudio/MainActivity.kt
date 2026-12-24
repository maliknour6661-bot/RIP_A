package com.ripa.pdfstudio

import android.annotation.SuppressLint
import android.content.ContentUris
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.provider.Settings
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : AppCompatActivity() {
    private lateinit var webView: WebView
    private var pendingUri: Uri? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            try {
                val i = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))
                startActivity(i)
            } catch (_: Exception) {}
        }
        webView = WebView(this)
        setContentView(webView)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
            allowContentAccess = true
        }
        webView.webChromeClient = WebChromeClient()
        webView.addJavascriptInterface(AndroidBridge(), "AndroidBridge")
        if (intent?.action == Intent.ACTION_VIEW) pendingUri = intent.data
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                pendingUri?.let { uri -> openUriInWebView(uri); pendingUri = null }
            }
        }
        webView.loadUrl("file:///android_asset/index.html")
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent?.action == Intent.ACTION_VIEW && intent.data != null) openUriInWebView(intent.data!!)
    }

    private fun getFileName(uri: Uri): String {
        contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (c.moveToFirst() && idx >= 0) return c.getString(idx)
        }
        return uri.lastPathSegment ?: "document.pdf"
    }

    private fun openUriInWebView(uri: Uri) {
        try {
            val name = getFileName(uri).replace("'", "\\'")
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return
            val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            webView.post { webView.evaluateJavascript("window.openFromAndroidIntent('$name', '$b64');", null) }
        } catch (_: Exception) {}
    }

    inner class AndroidBridge {
        @JavascriptInterface
        fun scanPhoneFiles(): String {
            val arr = JSONArray()
            val exts = setOf("pdf", "doc", "docx", "xls", "xlsx", "csv", "txt", "jpg", "jpeg", "png", "webp")
            val projection = arrayOf(MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.DISPLAY_NAME, MediaStore.Files.FileColumns.SIZE, MediaStore.Files.FileColumns.RELATIVE_PATH)
            val uri = MediaStore.Files.getContentUri("external")
            try {
                contentResolver.query(uri, projection, null, null, "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC")?.use { c ->
                    val idCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                    val nameCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
                    val sizeCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
                    val pathCol = c.getColumnIndex(MediaStore.Files.FileColumns.RELATIVE_PATH)
                    var count = 0
                    while (c.moveToNext() && count < 250) {
                        val name = c.getString(nameCol) ?: continue
                        val ext = name.substringAfterLast('.', "").lowercase()
                        if (ext !in exts) continue
                        val obj = JSONObject()
                        obj.put("name", name)
                        obj.put("size", c.getLong(sizeCol))
                        obj.put("folder", if (pathCol >= 0) (c.getString(pathCol) ?: "التلفون") else "التلفون")
                        obj.put("uri", ContentUris.withAppendedId(uri, c.getLong(idCol)).toString())
                        arr.put(obj)
                        count++
                    }
                }
            } catch (_: Exception) {}
            return arr.toString()
        }

        @JavascriptInterface
        fun readFileBase64(uriString: String): String {
            return try {
                val bytes = contentResolver.openInputStream(Uri.parse(uriString))?.use { it.readBytes() } ?: ByteArray(0)
                Base64.encodeToString(bytes, Base64.NO_WRAP)
            } catch (_: Exception) { "" }
        }
    }
}
