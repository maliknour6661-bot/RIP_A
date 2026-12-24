package com.ripa.pdfstudio

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ContentUris
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.provider.Settings
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

class MainActivity : AppCompatActivity() {
    private lateinit var webView: WebView
    private var pendingUri: Uri? = null
    private var fileChooserCallback: ValueCallback<Array<Uri>>? = null

    private var currentPdfFile: File? = null
    private var currentPdfName: String = "document.pdf"
    private var currentPdfSize: Long = 0L
    private var currentPfd: ParcelFileDescriptor? = null
    private var currentRenderer: PdfRenderer? = null
    private val pdfLock = Any()

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uris = if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val d = result.data!!
            if (d.clipData != null) {
                Array(d.clipData!!.itemCount) { i -> d.clipData!!.getItemAt(i).uri }
            } else if (d.data != null) {
                arrayOf(d.data!!)
            } else null
        } else null
        fileChooserCallback?.onReceiveValue(uris)
        fileChooserCallback = null
    }

    private val pickPdfLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {}
            openUriInWebView(uri)
        }
    }

    private val mergePdfsLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNullOrEmpty() || uris.size < 2) {
            val msg = JSONObject().put("ok", false).put("error", "اختر ملفين PDF أو أكتر للدمج").toString()
            val q = JSONObject.quote(msg)
            runOnUiThread {
                webView.evaluateJavascript("window.onMergeDone && window.onMergeDone($q);", null)
            }
            return@registerForActivityResult
        }
        Thread {
            val res = mergePdfUrisInternal(uris)
            val q = JSONObject.quote(res.toString())
            runOnUiThread {
                webView.evaluateJavascript("window.onMergeDone && window.onMergeDone($q);", null)
            }
        }.start()
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        webView = WebView(this)
        setContentView(webView)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
            allowContentAccess = true
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = true
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = true
            builtInZoomControls = false
            displayZoomControls = false
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                fileChooserCallback?.onReceiveValue(null)
                fileChooserCallback = filePathCallback
                return try {
                    val intent = fileChooserParams?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                        type = "*/*"
                        addCategory(Intent.CATEGORY_OPENABLE)
                    }
                    fileChooserLauncher.launch(intent)
                    true
                } catch (_: Exception) {
                    fileChooserCallback = null
                    false
                }
            }
        }

        webView.addJavascriptInterface(AndroidBridge(), "AndroidBridge")

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                webView.evaluateJavascript("window.handleAndroidBack && window.handleAndroidBack();", null)
            }
        })

        if (intent?.action == Intent.ACTION_VIEW && intent.data != null) {
            pendingUri = intent.data
        }

        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                pendingUri?.let { uri ->
                    openUriInWebView(uri)
                    pendingUri = null
                }
            }
        }
        webView.loadUrl("file:///android_asset/index.html")
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent?.action == Intent.ACTION_VIEW && intent.data != null) {
            openUriInWebView(intent.data!!)
        }
    }

    override fun onDestroy() {
        closeCurrentPdf()
        super.onDestroy()
    }

    private fun closeCurrentPdf() {
        synchronized(pdfLock) {
            try { currentRenderer?.close() } catch (_: Exception) {}
            try { currentPfd?.close() } catch (_: Exception) {}
            currentRenderer = null
            currentPfd = null
        }
    }

    private fun getFileName(uri: Uri): String {
        if (uri.scheme == "file") {
            return File(uri.path ?: "document.pdf").name
        }
        try {
            contentResolver.query(uri, null, null, null, null)?.use { c ->
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (c.moveToFirst() && idx >= 0) {
                    val n = c.getString(idx)
                    if (!n.isNullOrBlank()) return n
                }
            }
        } catch (_: Exception) {}
        return uri.lastPathSegment?.substringAfterLast('/') ?: "document.pdf"
    }

    private fun copyUriToFile(uri: Uri, dest: File): Boolean {
        return try {
            if (uri.scheme == "file" && uri.path != null) {
                File(uri.path!!).inputStream().use { inp ->
                    FileOutputStream(dest).use { out -> inp.copyTo(out) }
                }
            } else {
                val inp = contentResolver.openInputStream(uri) ?: return false
                inp.use { stream ->
                    FileOutputStream(dest).use { out -> stream.copyTo(out) }
                }
            }
            dest.length() > 0L
        } catch (_: Exception) {
            false
        }
    }

    private fun openPdfFromUriInternal(uri: Uri): JSONObject {
        val res = JSONObject()
        try {
            val cacheFile = File(cacheDir, "rip_a_active.pdf")
            if (!copyUriToFile(uri, cacheFile)) {
                return res.put("ok", false).put("error", "تعذر قراءة الملف من الجهاز")
            }
            synchronized(pdfLock) {
                closeCurrentPdf()
                val pfd = ParcelFileDescriptor.open(cacheFile, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(pfd)
                currentPdfFile = cacheFile
                currentPdfName = getFileName(uri)
                currentPdfSize = cacheFile.length()
                currentPfd = pfd
                currentRenderer = renderer

                res.put("ok", true)
                res.put("name", currentPdfName)
                res.put("size", currentPdfSize)
                res.put("pages", renderer.pageCount)
                res.put("uri", uri.toString())
            }
        } catch (e: Exception) {
            res.put("ok", false)
            res.put("error", e.message ?: "تعذر فتح ملف PDF")
        }
        return res
    }

    private fun openUriInWebView(uri: Uri) {
        Thread {
            val info = openPdfFromUriInternal(uri)
            val jsonStr = JSONObject.quote(info.toString())
            runOnUiThread {
                webView.evaluateJavascript("window.onNativePdfOpened && window.onNativePdfOpened($jsonStr);", null)
            }
        }.start()
    }

    private fun parsePageIndices(pagesCsv: String, maxPages: Int): ArrayList<Int> {
        val indices = ArrayList<Int>()
        for (part in pagesCsv.split(",", " ")) {
            val p = part.trim()
            if (p.isEmpty()) continue
            if (p.contains("-")) {
                val sp = p.split("-")
                val a = sp.getOrNull(0)?.trim()?.toIntOrNull() ?: continue
                val b = sp.getOrNull(1)?.trim()?.toIntOrNull() ?: continue
                val step = if (a <= b) 1 else -1
                var cur = a
                while (true) {
                    if (cur in 1..maxPages) indices.add(cur - 1)
                    if (cur == b) break
                    cur += step
                }
            } else {
                val n = p.toIntOrNull()
                if (n != null && n in 1..maxPages) indices.add(n - 1)
            }
        }
        return indices
    }

    private fun mergePdfUrisInternal(uris: List<Uri>): JSONObject {
        val res = JSONObject()
        try {
            val doc = PdfDocument()
            var pageNum = 0
            val tmp = File(cacheDir, "rip_a_merge_tmp.pdf")
            for (u in uris) {
                if (!copyUriToFile(u, tmp)) continue
                val pfd = ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(pfd)
                for (i in 0 until renderer.pageCount) {
                    val page = renderer.openPage(i)
                    val w = 1100
                    val h = ((page.height.toFloat() / page.width.toFloat()) * w).toInt().coerceAtLeast(200)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    Canvas(bmp).drawColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                    page.close()

                    pageNum++
                    val info = PdfDocument.PageInfo.Builder(w, h, pageNum).create()
                    val newPage = doc.startPage(info)
                    newPage.canvas.drawBitmap(bmp, 0f, 0f, null)
                    doc.finishPage(newPage)
                    bmp.recycle()
                }
                renderer.close()
                pfd.close()
            }
            if (pageNum == 0) {
                doc.close()
                return res.put("ok", false).put("error", "لم يتم العثور على صفحات للدمج")
            }
            val baos = ByteArrayOutputStream()
            doc.writeTo(baos)
            doc.close()
            val outBytes = baos.toByteArray()
            val saved = saveBytesToDownloads("RIP_A_merged_${System.currentTimeMillis()}.pdf", outBytes, "application/pdf")
            if (saved.isEmpty()) {
                res.put("ok", false).put("error", "تعذر حفظ الملف المدمج")
            } else {
                res.put("ok", true).put("path", saved).put("pages", pageNum).put("size", outBytes.size)
            }
        } catch (e: Exception) {
            res.put("ok", false).put("error", e.message ?: "حدث خطأ أثناء الدمج")
        }
        return res
    }

    private fun saveBytesToDownloads(filename: String, bytes: ByteArray, mimeType: String): String {
        val safeName = filename.replace(Regex("[^a-zA-Z0-9._\\-\\u0600-\\u06FF ]"), "_")
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/RIP_A")
                }
                val outUri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return ""
                contentResolver.openOutputStream(outUri)?.use { it.write(bytes) }
                "Downloads/RIP_A/$safeName"
            } else {
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "RIP_A")
                if (!dir.exists()) dir.mkdirs()
                val outFile = File(dir, safeName)
                FileOutputStream(outFile).use { it.write(bytes) }
                outFile.absolutePath
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun shareFileInternal(file: File, displayName: String) {
        try {
            val shareDir = File(cacheDir, "shared")
            if (!shareDir.exists()) shareDir.mkdirs()
            val safeName = displayName.replace(Regex("[^a-zA-Z0-9._\\-\\u0600-\\u06FF ]"), "_")
            val target = File(shareDir, if (safeName.endsWith(".pdf", true)) safeName else "$safeName.pdf")
            file.copyTo(target, overwrite = true)
            val contentUri = FileProvider.getUriForFile(this, "$packageName.fileprovider", target)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, contentUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "مشاركة ملف PDF"))
        } catch (_: Exception) {}
    }

    inner class AndroidBridge {

        @JavascriptInterface
        fun exitApp() {
            runOnUiThread { finish() }
        }

        @JavascriptInterface
        fun hasStoragePermission(): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Environment.isExternalStorageManager()
            } else true
        }

        @JavascriptInterface
        fun requestStoragePermission() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                runOnUiThread {
                    try {
                        val i = Intent(
                            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            Uri.parse("package:$packageName")
                        )
                        startActivity(i)
                    } catch (_: Exception) {
                        try {
                            startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                        } catch (_: Exception) {}
                    }
                }
            }
        }

        @JavascriptInterface
        fun pickPdfFile() {
            runOnUiThread {
                try {
                    pickPdfLauncher.launch(arrayOf("application/pdf"))
                } catch (_: Exception) {}
            }
        }

        @JavascriptInterface
        fun pickPdfsToMerge() {
            runOnUiThread {
                try {
                    mergePdfsLauncher.launch(arrayOf("application/pdf"))
                } catch (_: Exception) {}
            }
        }

        @JavascriptInterface
        fun shareCurrentPdf(): Boolean {
            val f = currentPdfFile ?: return false
            if (!f.exists()) return false
            runOnUiThread { shareFileInternal(f, currentPdfName) }
            return true
        }

        @JavascriptInterface
        fun sharePdfUri(uriString: String, name: String): Boolean {
            val tmp = File(cacheDir, "rip_a_share_one.pdf")
            if (!copyUriToFile(Uri.parse(uriString), tmp)) return false
            runOnUiThread { shareFileInternal(tmp, name) }
            return true
        }

        @JavascriptInterface
        fun deletePdfFile(uriString: String): Boolean {
            return try {
                val u = Uri.parse(uriString)
                if (u.scheme == "file" && u.path != null) {
                    File(u.path!!).delete()
                } else {
                    contentResolver.delete(u, null, null) > 0
                }
            } catch (_: Exception) {
                false
            }
        }

        @JavascriptInterface
        fun renamePdfFile(uriString: String, newName: String): String {
            val res = JSONObject()
            try {
                val clean = newName.trim().replace(Regex("[^a-zA-Z0-9._\\-\\u0600-\\u06FF ]"), "_")
                if (clean.isEmpty()) return res.put("ok", false).put("error", "اكتب اسم صالح").toString()
                val finalName = if (clean.endsWith(".pdf", true)) clean else "$clean.pdf"
                val u = Uri.parse(uriString)
                if (u.scheme == "file" && u.path != null) {
                    val src = File(u.path!!)
                    val dst = File(src.parentFile, finalName)
                    if (src.renameTo(dst)) {
                        return res.put("ok", true).put("name", dst.name).put("uri", Uri.fromFile(dst).toString()).toString()
                    }
                    return res.put("ok", false).put("error", "تعذر إعادة التسمية").toString()
                } else {
                    val cv = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, finalName) }
                    val updated = contentResolver.update(u, cv, null, null)
                    if (updated > 0) return res.put("ok", true).put("name", finalName).toString()
                    return res.put("ok", false).put("error", "امنح إذن كل الملفات لإعادة التسمية").toString()
                }
            } catch (e: Exception) {
                return res.put("ok", false).put("error", e.message ?: "تعذر إعادة التسمية").toString()
            }
        }

        @JavascriptInterface
        fun scanPhoneFiles(): String {
            val arr = JSONArray()
            val seen = HashSet<String>()

            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()) {
                val root = Environment.getExternalStorageDirectory()
                val found = ArrayList<File>()
                fun walk(dir: File, depth: Int) {
                    if (depth > 5 || found.size >= 300) return
                    val list = dir.listFiles() ?: return
                    for (f in list) {
                        val n = f.name
                        if (n.startsWith(".")) continue
                        if (f.isDirectory) {
                            if (depth == 0 && (n == "Android" || n == "DCIM" || n == "Pictures" || n == "Movies" || n == "Music" || n == "Alarms" || n == "Ringtones")) {
                                continue
                            }
                            walk(f, depth + 1)
                        } else if (n.endsWith(".pdf", ignoreCase = true) && f.length() > 0) {
                            found.add(f)
                        }
                    }
                }
                try { walk(root, 0) } catch (_: Exception) {}
                val waDir = File(root, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents")
                if (waDir.exists()) try { walk(waDir, 3) } catch (_: Exception) {}

                found.sortByDescending { it.lastModified() }
                for (f in found.take(250)) {
                    val key = "${f.name}_${f.length()}"
                    if (!seen.add(key)) continue
                    val obj = JSONObject()
                    obj.put("name", f.name)
                    obj.put("size", f.length())
                    obj.put("folder", f.parentFile?.name ?: "التلفون")
                    obj.put("uri", Uri.fromFile(f).toString())
                    arr.put(obj)
                }
            }

            if (arr.length() == 0) {
                val projection = arrayOf(
                    MediaStore.Files.FileColumns._ID,
                    MediaStore.Files.FileColumns.DISPLAY_NAME,
                    MediaStore.Files.FileColumns.SIZE,
                    MediaStore.Files.FileColumns.RELATIVE_PATH
                )
                val uri = MediaStore.Files.getContentUri("external")
                try {
                    contentResolver.query(
                        uri,
                        projection,
                        "${MediaStore.Files.FileColumns.MIME_TYPE}=? OR ${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE ?",
                        arrayOf("application/pdf", "%.pdf"),
                        "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC"
                    )?.use { c ->
                        val idCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                        val nameCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
                        val sizeCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
                        val pathCol = c.getColumnIndex(MediaStore.Files.FileColumns.RELATIVE_PATH)
                        var count = 0
                        while (c.moveToNext() && count < 250) {
                            val name = c.getString(nameCol) ?: continue
                            if (!name.endsWith(".pdf", ignoreCase = true)) continue
                            val size = c.getLong(sizeCol)
                            val key = "${name}_$size"
                            if (!seen.add(key)) continue
                            val contentUri = ContentUris.withAppendedId(uri, c.getLong(idCol))
                            val obj = JSONObject()
                            obj.put("name", name)
                            obj.put("size", size)
                            obj.put("folder", if (pathCol >= 0) (c.getString(pathCol) ?: "التلفون").trimEnd('/') else "التلفون")
                            obj.put("uri", contentUri.toString())
                            arr.put(obj)
                            count++
                        }
                    }
                } catch (_: Exception) {}
            }

            return arr.toString()
        }

        @JavascriptInterface
        fun openPdfNative(uriString: String): String {
            return openPdfFromUriInternal(Uri.parse(uriString)).toString()
        }

        @JavascriptInterface
        fun renderPdfPage(pageIndex: Int, targetWidth: Int): String {
            synchronized(pdfLock) {
                val renderer = currentRenderer ?: return ""
                if (pageIndex < 0 || pageIndex >= renderer.pageCount) return ""
                return try {
                    val page = renderer.openPage(pageIndex)
                    val w = targetWidth.coerceIn(400, 1440)
                    val h = ((page.height.toFloat() / page.width.toFloat()) * w).toInt().coerceAtLeast(200)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bmp)
                    canvas.drawColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    page.close()

                    val out = ByteArrayOutputStream()
                    bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
                    bmp.recycle()
                    "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                } catch (_: Exception) {
                    ""
                }
            }
        }

        @JavascriptInterface
        fun rotatePdfNative(degrees: Int, outName: String): String {
            val res = JSONObject()
            synchronized(pdfLock) {
                val renderer = currentRenderer ?: return res.put("ok", false).put("error", "افتح ملف PDF الأول").toString()
                try {
                    val deg = ((degrees % 360) + 360) % 360
                    val doc = PdfDocument()
                    val matrix = Matrix().apply { postRotate(deg.toFloat()) }
                    for (i in 0 until renderer.pageCount) {
                        val page = renderer.openPage(i)
                        val w = 1040
                        val h = ((page.height.toFloat() / page.width.toFloat()) * w).toInt().coerceAtLeast(200)
                        val srcBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        Canvas(srcBmp).drawColor(Color.WHITE)
                        page.render(srcBmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        page.close()

                        val rotBmp = Bitmap.createBitmap(srcBmp, 0, 0, srcBmp.width, srcBmp.height, matrix, true)
                        srcBmp.recycle()

                        val info = PdfDocument.PageInfo.Builder(rotBmp.width, rotBmp.height, i + 1).create()
                        val newPage = doc.startPage(info)
                        newPage.canvas.drawBitmap(rotBmp, 0f, 0f, null)
                        doc.finishPage(newPage)
                        rotBmp.recycle()
                    }
                    val baos = ByteArrayOutputStream()
                    doc.writeTo(baos)
                    doc.close()
                    val finalName = if (outName.endsWith(".pdf", true)) outName else "$outName.pdf"
                    val savedPath = saveBytesToDownloads(finalName, baos.toByteArray(), "application/pdf")
                    if (savedPath.isEmpty()) {
                        res.put("ok", false).put("error", "تعذر حفظ الملف بعد التدوير")
                    } else {
                        res.put("ok", true).put("path", savedPath)
                    }
                } catch (e: Exception) {
                    res.put("ok", false).put("error", e.message ?: "تعذر تدوير الملف")
                }
            }
            return res.toString()
        }

        @JavascriptInterface
        fun extractPagesNative(pagesCsv: String, outName: String, qualityMode: String): String {
            val res = JSONObject()
            synchronized(pdfLock) {
                val renderer = currentRenderer ?: return res.put("ok", false).put("error", "افتح ملف PDF الأول").toString()
                try {
                    val indices = parsePageIndices(pagesCsv, renderer.pageCount)
                    if (indices.isEmpty()) {
                        return res.put("ok", false).put("error", "اكتب أرقام صفحات صحيحة (مثال: 1-3,5)").toString()
                    }
                    val targetW = when (qualityMode) {
                        "small" -> 780
                        "high" -> 1360
                        else -> 1040
                    }
                    val jpegQ = when (qualityMode) {
                        "small" -> 65
                        "high" -> 92
                        else -> 80
                    }
                    val doc = PdfDocument()
                    for ((i, idx) in indices.withIndex()) {
                        val page = renderer.openPage(idx)
                        val w = targetW
                        val h = ((page.height.toFloat() / page.width.toFloat()) * w).toInt().coerceAtLeast(200)
                        val rawBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        Canvas(rawBmp).drawColor(Color.WHITE)
                        page.render(rawBmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        page.close()

                        val jOut = ByteArrayOutputStream()
                        rawBmp.compress(Bitmap.CompressFormat.JPEG, jpegQ, jOut)
                        rawBmp.recycle()
                        val jBytes = jOut.toByteArray()
                        val compBmp = BitmapFactory.decodeByteArray(jBytes, 0, jBytes.size)

                        val pageInfo = PdfDocument.PageInfo.Builder(w, h, i + 1).create()
                        val newPage = doc.startPage(pageInfo)
                        newPage.canvas.drawBitmap(compBmp, 0f, 0f, null)
                        doc.finishPage(newPage)
                        compBmp.recycle()
                    }
                    val baos = ByteArrayOutputStream()
                    doc.writeTo(baos)
                    doc.close()
                    val outBytes = baos.toByteArray()
                    val finalName = if (outName.endsWith(".pdf", true)) outName else "$outName.pdf"
                    val savedPath = saveBytesToDownloads(finalName, outBytes, "application/pdf")
                    if (savedPath.isEmpty()) {
                        res.put("ok", false).put("error", "تعذر حفظ الملف")
                    } else {
                        res.put("ok", true)
                            .put("path", savedPath)
                            .put("count", indices.size)
                            .put("savedSize", outBytes.size)
                            .put("originalSize", currentPdfSize)
                    }
                } catch (e: Exception) {
                    res.put("ok", false).put("error", e.message ?: "حدث خطأ أثناء الاستخراج")
                }
            }
            return res.toString()
        }

        @JavascriptInterface
        fun exportLongImageNative(pagesCsv: String, outName: String): String {
            val res = JSONObject()
            synchronized(pdfLock) {
                val renderer = currentRenderer ?: return res.put("ok", false).put("error", "افتح ملف PDF الأول").toString()
                try {
                    val indices = parsePageIndices(pagesCsv, renderer.pageCount)
                    if (indices.isEmpty()) {
                        return res.put("ok", false).put("error", "اكتب أرقام الصفحات (مثال: 1-5)").toString()
                    }
                    val capped = indices.take(15)
                    val w = 960
                    val bitmaps = ArrayList<Bitmap>()
                    var totalH = 0
                    for (idx in capped) {
                        val page = renderer.openPage(idx)
                        val h = ((page.height.toFloat() / page.width.toFloat()) * w).toInt().coerceAtLeast(200)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        Canvas(bmp).drawColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        page.close()
                        bitmaps.add(bmp)
                        totalH += h
                    }
                    val stitched = Bitmap.createBitmap(w, totalH, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(stitched)
                    canvas.drawColor(Color.WHITE)
                    var curY = 0f
                    for (b in bitmaps) {
                        canvas.drawBitmap(b, 0f, curY, null)
                        curY += b.height
                        b.recycle()
                    }
                    val out = ByteArrayOutputStream()
                    stitched.compress(Bitmap.CompressFormat.JPEG, 86, out)
                    stitched.recycle()
                    val finalName = if (outName.endsWith(".jpg", true)) outName else "$outName.jpg"
                    val savedPath = saveBytesToDownloads(finalName, out.toByteArray(), "image/jpeg")
                    if (savedPath.isEmpty()) {
                        res.put("ok", false).put("error", "تعذر حفظ الصورة الطويلة")
                    } else {
                        res.put("ok", true).put("path", savedPath).put("count", capped.size)
                    }
                } catch (e: Exception) {
                    res.put("ok", false).put("error", e.message ?: "تعذر إنشاء الصورة الطويلة")
                }
            }
            return res.toString()
        }

        @JavascriptInterface
        fun createPdfFromImages(imagesJson: String, outName: String): String {
            val res = JSONObject()
            try {
                val arr = JSONArray(imagesJson)
                if (arr.length() == 0) return res.put("ok", false).put("error", "اختر صورة واحدة على الأقل").toString()
                val doc = PdfDocument()
                val pageW = 1080
                val pageH = 1528
                for (i in 0 until arr.length()) {
                    val dataUrl = arr.getString(i)
                    val b64 = dataUrl.substringAfter("base64,", dataUrl)
                    val bytes = Base64.decode(b64, Base64.DEFAULT)
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: continue
                    val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, i + 1).create()
                    val page = doc.startPage(pageInfo)
                    page.canvas.drawColor(Color.WHITE)
                    val pad = 32
                    val availW = pageW - pad * 2
                    val availH = pageH - pad * 2
                    val ratio = minOf(availW.toFloat() / bmp.width, availH.toFloat() / bmp.height)
                    val dw = (bmp.width * ratio).toInt()
                    val dh = (bmp.height * ratio).toInt()
                    val left = (pageW - dw) / 2
                    val top = (pageH - dh) / 2
                    page.canvas.drawBitmap(bmp, null, Rect(left, top, left + dw, top + dh), null)
                    doc.finishPage(page)
                    bmp.recycle()
                }
                val baos = ByteArrayOutputStream()
                doc.writeTo(baos)
                doc.close()
                val finalName = if (outName.endsWith(".pdf", true)) outName else "$outName.pdf"
                val savedPath = saveBytesToDownloads(finalName, baos.toByteArray(), "application/pdf")
                if (savedPath.isEmpty()) {
                    res.put("ok", false).put("error", "تعذر حفظ الملف")
                } else {
                    res.put("ok", true).put("path", savedPath)
                }
            } catch (e: Exception) {
                res.put("ok", false).put("error", e.message ?: "تعذر تحويل الصور")
            }
            return res.toString()
        }

        @JavascriptInterface
        fun saveBase64File(filename: String, dataUrl: String, mimeType: String): String {
            return try {
                val b64 = dataUrl.substringAfter("base64,", dataUrl)
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                saveBytesToDownloads(filename, bytes, mimeType)
            } catch (_: Exception) {
                ""
            }
        }
    }
}
