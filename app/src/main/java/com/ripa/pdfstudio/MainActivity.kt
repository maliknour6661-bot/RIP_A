package com.ripa.pdfstudio

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.util.Base64
import android.view.KeyEvent
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.zip.ZipFile

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {
    private lateinit var webView: WebView
    private var pendingUri: Uri? = null
    private var fileChooserCallback: ValueCallback<Array<Uri>>? = null

    private var currentDocType: String = "pdf" // "pdf" or "cbz"
    private var currentPdfFile: File? = null
    private var currentPdfName: String = "document.pdf"
    private var currentPdfSize: Long = 0L
    private var currentPfd: ParcelFileDescriptor? = null
    private var currentRenderer: PdfRenderer? = null

    private var currentCbzFile: File? = null
    private var currentCbzZip: ZipFile? = null
    private var currentCbzEntries: List<String> = emptyList()
    private var currentDirImages: List<File> = emptyList()
    private val docLock = Any()

    private var volumeScrollEnabled: Boolean = false
    private var tts: TextToSpeech? = null
    private var ttsReady: Boolean = false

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

    private val pickDocLauncher = registerForActivityResult(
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

    private val cameraScanLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicturePreview()
    ) { bmp ->
        if (bmp != null) {
            Thread {
                try {
                    val out = ByteArrayOutputStream()
                    bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
                    val b64 = "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                    val q = JSONObject.quote(b64)
                    runOnUiThread {
                        webView.evaluateJavascript("window.onCameraScanResult && window.onCameraScanResult($q);", null)
                    }
                } catch (_: Exception) {}
            }.start()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try { PDFBoxResourceLoader.init(applicationContext) } catch (_: Exception) {}
        try {
            tts = TextToSpeech(this, this)
        } catch (_: Exception) {}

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
            mediaPlaybackRequiresUserGesture = false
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

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            ttsReady = true
            try {
                val res = tts?.setLanguage(Locale("ar"))
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.setLanguage(Locale.US)
                }
            } catch (_: Exception) {}
        }
    }

    override fun onPause() {
        super.onPause()
        try {
            webView.evaluateJavascript("window.onAppPaused && window.onAppPaused();", null)
        } catch (_: Exception) {}
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (volumeScrollEnabled) {
            if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
                webView.evaluateJavascript("window.onVolumeKey && window.onVolumeKey('down');", null)
                return true
            }
            if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
                webView.evaluateJavascript("window.onVolumeKey && window.onVolumeKey('up');", null)
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent?.action == Intent.ACTION_VIEW && intent.data != null) {
            openUriInWebView(intent.data!!)
        }
    }

    override fun onDestroy() {
        closeCurrentDoc()
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {}
        super.onDestroy()
    }

    private fun closeCurrentDoc() {
        synchronized(docLock) {
            try { currentRenderer?.close() } catch (_: Exception) {}
            try { currentPfd?.close() } catch (_: Exception) {}
            try { currentCbzZip?.close() } catch (_: Exception) {}
            currentRenderer = null
            currentPfd = null
            currentCbzZip = null
            currentCbzEntries = emptyList()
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

    private fun isImageEntry(name: String): Boolean {
        val low = name.lowercase(Locale.ROOT)
        if (low.contains("__macosx") || low.startsWith(".")) return false
        return low.endsWith(".webp") || low.endsWith(".jpg") || low.endsWith(".jpeg") ||
            low.endsWith(".png") || low.endsWith(".bmp") || low.endsWith(".gif")
    }

    private fun naturalCompare(a: String, b: String): Int {
        var ia = 0
        var ib = 0
        val la = a.length
        val lb = b.length
        while (ia < la && ib < lb) {
            val ca = a[ia]
            val cb = b[ib]
            if (ca.isDigit() && cb.isDigit()) {
                var na = 0L
                while (ia < la && a[ia].isDigit()) {
                    na = na * 10 + (a[ia] - '0')
                    ia++
                }
                var nb = 0L
                while (ib < lb && b[ib].isDigit()) {
                    nb = nb * 10 + (b[ib] - '0')
                    ib++
                }
                if (na != nb) return na.compareTo(nb)
            } else {
                val cmp = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                if (cmp != 0) return cmp
                ia++
                ib++
            }
        }
        return (la - ia).compareTo(lb - ib)
    }

    private fun normalizeArabicDigits(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch in s) {
            when (ch) {
                in '\u0660'..'\u0669' -> sb.append(('0'.code + (ch.code - 0x0660)).toChar())
                in '\u06F0'..'\u06F9' -> sb.append(('0'.code + (ch.code - 0x06F0)).toChar())
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun extractXmlTag(xml: String, tag: String): String {
        val rx = Regex("<(?:[a-zA-Z0-9_]+:)?$tag(?:\\s[^>]*)?>([\\s\\S]*?)</(?:[a-zA-Z0-9_]+:)?$tag>", RegexOption.IGNORE_CASE)
        val m = rx.find(xml) ?: return ""
        return m.groupValues[1]
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("\u200F", "")
            .replace("\u200E", "")
            .trim()
    }

    private fun parseChapterNumber(text: String): Double {
        val norm = normalizeArabicDigits(text)
        val patterns = listOf(
            Regex("(?:الفصل|فصل|chapter|chap|ch\\.?|ep\\.?|#)\\s*[:\\-_]?\\s*(\\d+(?:\\.\\d+)?)", RegexOption.IGNORE_CASE),
            Regex("(\\d+(?:\\.\\d+)?)")
        )
        for (rx in patterns) {
            val m = rx.find(norm)
            if (m != null) {
                val v = m.groupValues[1].toDoubleOrNull()
                if (v != null) return v
            }
        }
        return 0.0
    }

    private fun readCbzMeta(zf: ZipFile, fallbackFileName: String, parentFolder: String): JSONObject {
        val meta = JSONObject()
        var series = ""
        var title = fallbackFileName.substringBeforeLast('.')
            .replace("\u200F", "").replace("\u200E", "").trim()
        var numberStr = ""
        var summary = ""
        var genre = ""
        var status = ""
        var source = ""
        var webUrl = ""

        val xmlEntry = zf.entries().asSequence().firstOrNull {
            it.name.equals("ComicInfo.xml", ignoreCase = true) ||
                it.name.endsWith("/ComicInfo.xml", ignoreCase = true)
        }
        if (xmlEntry != null) {
            try {
                val xml = zf.getInputStream(xmlEntry).bufferedReader(Charsets.UTF_8).use { it.readText() }
                series = extractXmlTag(xml, "Series")
                val t = extractXmlTag(xml, "Title")
                if (t.isNotEmpty()) title = t
                numberStr = extractXmlTag(xml, "Number")
                summary = extractXmlTag(xml, "Summary")
                genre = extractXmlTag(xml, "Genre")
                status = extractXmlTag(xml, "PublishingStatusTachiyomi")
                source = extractXmlTag(xml, "SourceMihon")
                webUrl = extractXmlTag(xml, "Web")
            } catch (_: Exception) {}
        }

        if (series.isEmpty()) {
            val generic = setOf("download", "downloads", "documents", "telegram", "whatsapp documents", "rip_a", "0", "")
            if (parentFolder.lowercase(Locale.ROOT) !in generic) {
                series = parentFolder
            } else {
                val cleaned = title.replace(Regex("\\s*[-–|_]?\\s*(?:الفصل|فصل|chapter|ch\\.?)\\s*\\d+.*$", RegexOption.IGNORE_CASE), "").trim()
                series = if (cleaned.isNotEmpty() && cleaned != title) cleaned else "مانهوا متنوعة"
            }
        }
        val chNum = numberStr.toDoubleOrNull() ?: parseChapterNumber(title.ifEmpty { fallbackFileName })

        meta.put("series", series)
        meta.put("title", title)
        meta.put("chapterNum", chNum)
        meta.put("summary", summary)
        meta.put("genre", genre)
        meta.put("status", status)
        meta.put("source", source)
        meta.put("web", webUrl)
        return meta
    }

    private fun openCbzFromUriInternal(uri: Uri): JSONObject {
        val res = JSONObject()
        try {
            val fileName = getFileName(uri)
            val targetFile: File
            val parentName: String
            if (uri.scheme == "file" && uri.path != null && File(uri.path!!).exists()) {
                targetFile = File(uri.path!!)
                parentName = targetFile.parentFile?.name ?: ""
            } else {
                targetFile = File(cacheDir, "rip_a_active.cbz")
                if (!copyUriToFile(uri, targetFile)) {
                    return res.put("ok", false).put("error", "تعذر قراءة ملف المانهوا من الجهاز")
                }
                parentName = ""
            }

            synchronized(docLock) {
                closeCurrentDoc()
                val zf = ZipFile(targetFile)
                val imgEntries = zf.entries().asSequence()
                    .filter { !it.isDirectory && isImageEntry(it.name) }
                    .map { it.name }
                    .toList()
                    .sortedWith { a, b -> naturalCompare(a, b) }

                if (imgEntries.isEmpty()) {
                    zf.close()
                    return res.put("ok", false).put("error", "ملف المانهوا لا يحتوي على صور")
                }

                val meta = readCbzMeta(zf, fileName, parentName)
                currentDocType = "cbz"
                currentCbzFile = targetFile
                currentCbzZip = zf
                currentCbzEntries = imgEntries
                currentPdfFile = targetFile
                currentPdfName = fileName
                currentPdfSize = targetFile.length()

                res.put("ok", true)
                res.put("type", "cbz")
                res.put("name", fileName)
                res.put("series", meta.optString("series"))
                res.put("title", meta.optString("title"))
                res.put("chapterNum", meta.optDouble("chapterNum", 0.0))
                res.put("size", currentPdfSize)
                res.put("pages", imgEntries.size)
                res.put("uri", uri.toString())
            }
        } catch (e: Exception) {
            res.put("ok", false)
            res.put("error", e.message ?: "تعذر فتح ملف المانهوا")
        }
        return res
    }

    private fun openDirManhwaInternal(dir: File): JSONObject {
        val res = JSONObject()
        try {
            val imgs = (dir.listFiles() ?: emptyArray())
                .filter { it.isFile && isImageEntry(it.name) && !it.name.startsWith("cover.", true) }
                .sortedWith { a, b -> naturalCompare(a.name, b.name) }
            if (imgs.isEmpty()) return res.put("ok", false).put("error", "المجلد لا يحتوي على صور")
            val totalSize = imgs.sumOf { it.length() }
            val seriesName = dir.parentFile?.name?.takeIf { it.isNotBlank() } ?: "مانهوا"
            val chNum = Regex("""(\d+(?:\.\d+)?)""").find(dir.name)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 0.0
            synchronized(docLock) {
                closeCurrentDoc()
                currentDocType = "dir"
                currentDirImages = imgs
                currentPdfName = dir.name
                currentPdfSize = totalSize
                res.put("ok", true)
                res.put("type", "cbz")
                res.put("name", dir.name)
                res.put("title", dir.name)
                res.put("series", seriesName)
                res.put("chapterNum", chNum)
                res.put("size", totalSize)
                res.put("pages", imgs.size)
                res.put("uri", Uri.fromFile(dir).toString())
            }
        } catch (e: Exception) {
            res.put("ok", false).put("error", e.message ?: "تعذر فتح مجلد الفصل")
        }
        return res
    }

    private fun openPdfFromUriInternal(uri: Uri): JSONObject {
        val res = JSONObject()
        try {
            val fileName = getFileName(uri)
            if (uri.scheme == "file" && uri.path != null && File(uri.path!!).isDirectory) {
                return openDirManhwaInternal(File(uri.path!!))
            }
            if (fileName.endsWith(".cbz", true) || fileName.endsWith(".zip", true) || fileName.endsWith(".epub", true)) {
                return openCbzFromUriInternal(uri)
            }
            val cacheFile = File(cacheDir, "rip_a_active.pdf")
            if (!copyUriToFile(uri, cacheFile)) {
                return res.put("ok", false).put("error", "تعذر قراءة الملف من الجهاز")
            }
            synchronized(docLock) {
                closeCurrentDoc()
                val pfd = ParcelFileDescriptor.open(cacheFile, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(pfd)
                currentDocType = "pdf"
                currentPdfFile = cacheFile
                currentPdfName = fileName
                currentPdfSize = cacheFile.length()
                currentPfd = pfd
                currentRenderer = renderer

                res.put("ok", true)
                res.put("type", "pdf")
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

    private fun shareFileInternal(file: File, displayName: String, mime: String = "application/pdf") {
        try {
            val shareDir = File(cacheDir, "shared")
            if (!shareDir.exists()) shareDir.mkdirs()
            val safeName = displayName.replace(Regex("[^a-zA-Z0-9._\\-\\u0600-\\u06FF ]"), "_")
            val target = File(shareDir, safeName)
            file.copyTo(target, overwrite = true)
            val contentUri = FileProvider.getUriForFile(this, "$packageName.fileprovider", target)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, contentUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "مشاركة الملف"))
        } catch (_: Exception) {}
    }

    inner class AndroidBridge {

        @JavascriptInterface
        fun exitApp() {
            runOnUiThread { finish() }
        }

                @JavascriptInterface
        fun setFullscreen(enable: Boolean) {
            runOnUiThread {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        val ctrl = window.insetsController
                        if (enable) {
                            ctrl?.hide(android.view.WindowInsets.Type.statusBars() or android.view.WindowInsets.Type.navigationBars())
                            ctrl?.systemBarsBehavior = android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        } else {
                            ctrl?.show(android.view.WindowInsets.Type.statusBars() or android.view.WindowInsets.Type.navigationBars())
                        }
                    } else {
                        @Suppress("DEPRECATION")
                        window.decorView.systemUiVisibility = if (enable) {
                            (android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                                or android.view.View.SYSTEM_UI_FLAG_FULLSCREEN
                                or android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                                or android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                                or android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                                or android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
                        } else {
                            android.view.View.SYSTEM_UI_FLAG_VISIBLE
                        }
                    }
                } catch (_: Exception) {}
            }
        }

        @JavascriptInterface
        fun setKeepScreenOn(enabled: Boolean) {
            runOnUiThread {
                if (enabled) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }

        @JavascriptInterface
        fun setSecureMode(enabled: Boolean) {
            runOnUiThread {
                if (enabled) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }

        @JavascriptInterface
        fun setVolumeScroll(enabled: Boolean) {
            volumeScrollEnabled = enabled
        }

        @JavascriptInterface
        fun setBrightness(level: Float) {
            runOnUiThread {
                val lp = window.attributes
                lp.screenBrightness = if (level < 0f) -1f else level.coerceIn(0.02f, 1f)
                window.attributes = lp
            }
        }

        @JavascriptInterface
        fun speakText(text: String, rate: Float): Boolean {
            if (!ttsReady || text.isBlank()) return false
            try {
                tts?.setSpeechRate(rate.coerceIn(0.5f, 2.0f))
                tts?.speak(text.take(3500), TextToSpeech.QUEUE_FLUSH, null, "rip_a_tts")
                return true
            } catch (_: Exception) {
                return false
            }
        }

        @JavascriptInterface
        fun stopSpeaking() {
            try { tts?.stop() } catch (_: Exception) {}
        }

        @JavascriptInterface
        fun launchCameraScanner() {
            runOnUiThread {
                try { cameraScanLauncher.launch(null) } catch (_: Exception) {}
            }
        }

        @JavascriptInterface
        fun printCurrentPdf(): Boolean {
            val file = currentPdfFile ?: return false
            if (!file.exists() || currentDocType != "pdf") return false
            runOnUiThread {
                try {
                    val pm = getSystemService(Context.PRINT_SERVICE) as PrintManager
                    val adapter = object : PrintDocumentAdapter() {
                        override fun onLayout(
                            oldAttributes: PrintAttributes?,
                            newAttributes: PrintAttributes?,
                            cancellationSignal: CancellationSignal?,
                            callback: LayoutResultCallback?,
                            extras: Bundle?
                        ) {
                            if (cancellationSignal?.isCanceled == true) {
                                callback?.onLayoutCancelled()
                                return
                            }
                            val info = PrintDocumentInfo.Builder(currentPdfName)
                                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                                .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                                .build()
                            callback?.onLayoutFinished(info, true)
                        }

                        override fun onWrite(
                            pages: Array<out PageRange>?,
                            destination: ParcelFileDescriptor?,
                            cancellationSignal: CancellationSignal?,
                            callback: WriteResultCallback?
                        ) {
                            try {
                                FileInputStream(file).use { inp ->
                                    FileOutputStream(destination!!.fileDescriptor).use { out ->
                                        inp.copyTo(out)
                                    }
                                }
                                callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                            } catch (e: Exception) {
                                callback?.onWriteFailed(e.message)
                            }
                        }
                    }
                    pm.print("RIP_A - $currentPdfName", adapter, null)
                } catch (_: Exception) {}
            }
            return true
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
                    pickDocLauncher.launch(arrayOf("application/pdf", "application/vnd.comicbook+zip", "application/x-cbz", "application/zip", "*/*"))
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
            val mime = if (currentDocType == "cbz") "application/vnd.comicbook+zip" else "application/pdf"
            runOnUiThread { shareFileInternal(f, currentPdfName, mime) }
            return true
        }

        @JavascriptInterface
        fun sharePdfUri(uriString: String, name: String): Boolean {
            val isCbz = name.endsWith(".cbz", true) || name.endsWith(".zip", true)
            val tmp = File(cacheDir, if (isCbz) "rip_a_share_one.cbz" else "rip_a_share_one.pdf")
            if (!copyUriToFile(Uri.parse(uriString), tmp)) return false
            runOnUiThread { shareFileInternal(tmp, name, if (isCbz) "application/vnd.comicbook+zip" else "application/pdf") }
            return true
        }

        @JavascriptInterface
        fun sharePageImage(dataUrl: String, name: String): Boolean {
            return try {
                val b64 = dataUrl.substringAfter("base64,", dataUrl)
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                val tmp = File(cacheDir, "rip_a_share_page.jpg")
                FileOutputStream(tmp).use { it.write(bytes) }
                val safe = if (name.endsWith(".jpg", true)) name else "$name.jpg"
                runOnUiThread { shareFileInternal(tmp, safe, "image/jpeg") }
                true
            } catch (_: Exception) {
                false
            }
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
                val u = Uri.parse(uriString)
                if (u.scheme == "file" && u.path != null) {
                    val src = File(u.path!!)
                    val ext = if (src.name.endsWith(".cbz", true)) ".cbz" else ".pdf"
                    val finalName = if (clean.endsWith(ext, true)) clean else "$clean$ext"
                    val dst = File(src.parentFile, finalName)
                    if (src.renameTo(dst)) {
                        return res.put("ok", true).put("name", dst.name).put("uri", Uri.fromFile(dst).toString()).toString()
                    }
                    return res.put("ok", false).put("error", "تعذر إعادة التسمية").toString()
                } else {
                    val finalName = if (clean.endsWith(".pdf", true) || clean.endsWith(".cbz", true)) clean else "$clean.pdf"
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
        fun scanPhoneFiles(excludedCsv: String): String {
            val arr = JSONArray()
            val seen = HashSet<String>()
            val excluded = excludedCsv.split(",").map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }.toSet()

            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()) {
                val root = Environment.getExternalStorageDirectory()
                val found = ArrayList<File>()
                fun walk(dir: File, depth: Int) {
                    if (depth > 6 || found.size >= 400) return
                    val list = dir.listFiles() ?: return
                    for (f in list) {
                        val n = f.name
                        if (n.startsWith(".")) continue
                        if (f.isDirectory) {
                            val nl = n.lowercase(Locale.ROOT)
                            if (nl in excluded) continue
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
                if (waDir.exists() && "whatsapp" !in excluded) try { walk(waDir, 3) } catch (_: Exception) {}

                found.sortByDescending { it.lastModified() }
                for (f in found.take(350)) {
                    val key = f.absolutePath
                    if (!seen.add(key)) continue
                    val obj = JSONObject()
                    obj.put("name", f.name)
                    obj.put("size", f.length())
                    obj.put("mtime", f.lastModified())
                    obj.put("folder", f.parentFile?.name ?: "التلفون")
                    obj.put("path", f.absolutePath)
                    obj.put("uri", Uri.fromFile(f).toString())
                    arr.put(obj)
                }
            }

            if (arr.length() == 0) {
                val projection = arrayOf(
                    MediaStore.Files.FileColumns._ID,
                    MediaStore.Files.FileColumns.DISPLAY_NAME,
                    MediaStore.Files.FileColumns.SIZE,
                    MediaStore.Files.FileColumns.DATE_MODIFIED,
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
                        val modCol = c.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED)
                        val pathCol = c.getColumnIndex(MediaStore.Files.FileColumns.RELATIVE_PATH)
                        var count = 0
                        while (c.moveToNext() && count < 300) {
                            val name = c.getString(nameCol) ?: continue
                            if (!name.endsWith(".pdf", ignoreCase = true)) continue
                            val size = c.getLong(sizeCol)
                            val key = "${name}_$size"
                            if (!seen.add(key)) continue
                            val contentUri = ContentUris.withAppendedId(uri, c.getLong(idCol))
                            val folder = if (pathCol >= 0) (c.getString(pathCol) ?: "التلفون").trimEnd('/') else "التلفون"
                            val obj = JSONObject()
                            obj.put("name", name)
                            obj.put("size", size)
                            obj.put("mtime", if (modCol >= 0) c.getLong(modCol) * 1000L else 0L)
                            obj.put("folder", folder)
                            obj.put("path", "$folder/$name")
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
        fun scanManhwaLibrary(): String {
            val seriesMap = LinkedHashMap<String, JSONObject>()
            val chaptersMap = LinkedHashMap<String, MutableList<JSONObject>>()

            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()) {
                val root = Environment.getExternalStorageDirectory()
                val cbzFiles = ArrayList<File>()
                val chapterDirs = ArrayList<File>()
                fun walk(dir: File, depth: Int) {
                    if (depth > 7 || cbzFiles.size >= 800) return
                    val list = dir.listFiles() ?: return
                    for (f in list) {
                        val n = f.name
                        if (n.startsWith(".")) continue
                        if (f.isDirectory) {
                            if (depth == 0 && (n == "DCIM" || n == "Pictures" || n == "Movies" || n == "Music" || n == "Alarms" || n == "Ringtones")) {
                                continue
                            }
                            if (depth == 1 && dir.name == "Android" && n == "obb") continue
                            val subFiles = f.listFiles()
                            if (subFiles != null && depth >= 2) {
                                val pathLow = f.absolutePath.lowercase(Locale.ROOT)
                                val isManhwaHint = pathLow.contains("mihon") || pathLow.contains("tachiyomi") || pathLow.contains("manhwa") || pathLow.contains("manga") || subFiles.any { it.name.equals("ComicInfo.xml", true) }
                                if (isManhwaHint) {
                                    val imgFiles = subFiles.filter { it.isFile && isImageEntry(it.name) && !it.name.startsWith("cover.", true) }
                                    if (imgFiles.size >= 3) {
                                        chapterDirs.add(f)
                                        continue
                                    }
                                }
                            }
                            walk(f, depth + 1)
                        } else if ((n.endsWith(".cbz", ignoreCase = true) || n.endsWith(".zip", ignoreCase = true) || n.endsWith(".epub", ignoreCase = true)) && f.length() > 100) {
                            cbzFiles.add(f)
                        }
                    }
                }
                try { walk(root, 0) } catch (_: Exception) {}

                for (f in cbzFiles) {
                    try {
                        ZipFile(f).use { zf ->
                            val imgCount = zf.entries().asSequence().count { !it.isDirectory && isImageEntry(it.name) }
                            if (imgCount == 0) return@use
                            val meta = readCbzMeta(zf, f.name, f.parentFile?.name ?: "")
                            val seriesName = meta.optString("series", "مانهوا")
                            val chObj = JSONObject().apply {
                                put("name", f.name)
                                put("title", meta.optString("title", f.name.substringBeforeLast('.')))
                                put("chapterNum", meta.optDouble("chapterNum", 0.0))
                                put("pages", imgCount)
                                put("size", f.length())
                                put("mtime", f.lastModified())
                                put("uri", Uri.fromFile(f).toString())
                                put("folder", f.parentFile?.name ?: "")
                            }
                            val sInfo = seriesMap.getOrPut(seriesName) {
                                JSONObject().apply {
                                    put("series", seriesName)
                                    put("summary", meta.optString("summary", ""))
                                    put("genre", meta.optString("genre", ""))
                                    put("status", meta.optString("status", ""))
                                    put("source", meta.optString("source", ""))
                                    put("web", meta.optString("web", ""))
                                    put("coverUri", Uri.fromFile(f).toString())
                                    put("latestMtime", f.lastModified())
                                }
                            }
                            if (sInfo.optString("summary").isEmpty() && meta.optString("summary").isNotEmpty()) {
                                sInfo.put("summary", meta.optString("summary"))
                            }
                            if (sInfo.optString("genre").isEmpty() && meta.optString("genre").isNotEmpty()) {
                                sInfo.put("genre", meta.optString("genre"))
                            }
                            if (f.lastModified() > sInfo.optLong("latestMtime", 0L)) {
                                sInfo.put("latestMtime", f.lastModified())
                            }
                            chaptersMap.getOrPut(seriesName) { ArrayList() }.add(chObj)
                        }
                    } catch (_: Exception) {}
                }
                for (d in chapterDirs) {
                    try {
                        val imgs = (d.listFiles() ?: emptyArray())
                            .filter { it.isFile && isImageEntry(it.name) && !it.name.startsWith("cover.", true) }
                        if (imgs.size < 3) continue
                        val seriesName = d.parentFile?.name?.takeIf { it.isNotBlank() } ?: "مانهوا"
                        val chNum = Regex("""(\d+(?:\.\d+)?)""").find(d.name)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 0.0
                        val chObj = JSONObject().apply {
                            put("name", d.name)
                            put("title", d.name)
                            put("chapterNum", chNum)
                            put("pages", imgs.size)
                            put("size", imgs.sumOf { it.length() })
                            put("mtime", d.lastModified())
                            put("uri", Uri.fromFile(d).toString())
                            put("folder", seriesName)
                        }
                        val sInfo = seriesMap.getOrPut(seriesName) {
                            JSONObject().apply {
                                put("series", seriesName)
                                put("summary", "")
                                put("genre", "")
                                put("source", "محلي / Mihon")
                                put("status", "")
                                put("web", "")
                                put("coverUri", Uri.fromFile(d).toString())
                                put("latestMtime", d.lastModified())
                            }
                        }
                        if (d.lastModified() > sInfo.optLong("latestMtime", 0L)) {
                            sInfo.put("latestMtime", d.lastModified())
                        }
                        chaptersMap.getOrPut(seriesName) { ArrayList() }.add(chObj)
                    } catch (_: Exception) {}
                }
            }

            val outArr = JSONArray()
            for ((sName, sInfo) in seriesMap) {
                val chList = chaptersMap[sName] ?: continue
                chList.sortWith(compareBy<JSONObject> { it.optDouble("chapterNum", 0.0) }.thenBy { it.optString("name") })
                val chArr = JSONArray()
                for (c in chList) chArr.put(c)
                sInfo.put("chapters", chArr)
                sInfo.put("chapterCount", chList.size)
                if (chList.isNotEmpty()) {
                    sInfo.put("coverUri", chList[0].optString("uri"))
                }
                outArr.put(sInfo)
            }
            return outArr.toString()
        }


        @JavascriptInterface
        fun fetchOnlineCover(seriesName: String, webUrl: String, fallbackUri: String): String {
            return try {
                val coversDir = File(cacheDir, "covers")
                if (!coversDir.exists()) coversDir.mkdirs()
                val key = seriesName.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9\u0600-\u06FF]+"), "_").take(48)
                val cached = File(coversDir, "$key.jpg")
                if (cached.exists() && cached.length() > 1000) {
                    return "data:image/jpeg;base64," + Base64.encodeToString(cached.readBytes(), Base64.NO_WRAP)
                }

                var coverUrl = ""
                // 1) Try AniList GraphQL API (by AniList ID from ComicInfo.xml <Web> or by Series Name)
                try {
                    val aniId = Regex("""anilist\.co/manga/(\d+)""", RegexOption.IGNORE_CASE).find(webUrl)?.groupValues?.get(1)?.toIntOrNull()
                    val payload = if (aniId != null) {
                        JSONObject().put("query", "query (\$id: Int) { Media(id: \$id, type: MANGA) { coverImage { large } } }")
                            .put("variables", JSONObject().put("id", aniId)).toString()
                    } else {
                        JSONObject().put("query", "query (\$s: String) { Media(search: \$s, type: MANGA) { coverImage { large } } }")
                            .put("variables", JSONObject().put("s", seriesName)).toString()
                    }
                    val conn = URL("https://graphql.anilist.co").openConnection() as HttpURLConnection
                    conn.requestMethod = "POST"
                    conn.connectTimeout = 6000
                    conn.readTimeout = 6000
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.setRequestProperty("Accept", "application/json")
                    conn.setRequestProperty("User-Agent", "RIP_A-Android/3.0")
                    conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                    if (conn.responseCode in 200..299) {
                        val body = conn.inputStream.bufferedReader().use { it.readText() }
                        coverUrl = JSONObject(body).optJSONObject("data")?.optJSONObject("Media")?.optJSONObject("coverImage")?.optString("large", "") ?: ""
                    }
                } catch (_: Exception) {}

                // 2) Fallback: Jikan (MyAnimeList) public API
                if (coverUrl.isEmpty()) {
                    try {
                        val q = java.net.URLEncoder.encode(seriesName, "UTF-8")
                        val conn = URL("https://api.jikan.moe/v4/manga?q=$q&limit=1").openConnection() as HttpURLConnection
                        conn.connectTimeout = 6000
                        conn.readTimeout = 6000
                        conn.setRequestProperty("User-Agent", "RIP_A-Android/3.0")
                        if (conn.responseCode in 200..299) {
                            val body = conn.inputStream.bufferedReader().use { it.readText() }
                            val arr = JSONObject(body).optJSONArray("data")
                            if (arr != null && arr.length() > 0) {
                                coverUrl = arr.getJSONObject(0).optJSONObject("images")?.optJSONObject("jpg")?.optString("large_image_url", "") ?: ""
                            }
                        }
                    } catch (_: Exception) {}
                }

                if (coverUrl.isNotEmpty()) {
                    val imgConn = URL(coverUrl).openConnection() as HttpURLConnection
                    imgConn.connectTimeout = 7000
                    imgConn.readTimeout = 7000
                    imgConn.setRequestProperty("User-Agent", "RIP_A-Android/3.0")
                    val raw = imgConn.inputStream.use { it.readBytes() }
                    val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size)
                    if (bmp != null) {
                        val out = ByteArrayOutputStream()
                        bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
                        bmp.recycle()
                        val bytes = out.toByteArray()
                        FileOutputStream(cached).use { it.write(bytes) }
                        return "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
                    }
                }
                getCbzCover(fallbackUri)
            } catch (_: Exception) {
                getCbzCover(fallbackUri)
            }
        }

        @JavascriptInterface
        fun getCbzCover(uriString: String): String {
            return try {
                val u = Uri.parse(uriString)
                val f = if (u.scheme == "file" && u.path != null) File(u.path!!) else return ""
                if (!f.exists()) return ""
                // Check for cover.jpg/png/webp in same folder first (Mihon style)
                val dir = f.parentFile
                val coverFile = dir?.let { d ->
                    listOf("cover.jpg", "cover.jpeg", "cover.png", "cover.webp")
                        .map { File(d, it) }
                        .firstOrNull { it.exists() && it.length() > 0 }
                }
                val rawBytes: ByteArray = if (coverFile != null) {
                    coverFile.readBytes()
                } else {
                    ZipFile(f).use { zf ->
                        val firstEntry = zf.entries().asSequence()
                            .filter { !it.isDirectory && isImageEntry(it.name) }
                            .map { it.name }
                            .toList()
                            .sortedWith { a, b -> naturalCompare(a, b) }
                            .firstOrNull() ?: return ""
                        zf.getInputStream(zf.getEntry(firstEntry)).use { it.readBytes() }
                    }
                }
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts)
                val sample = (opts.outWidth / 240).coerceAtLeast(1)
                val decOpts = BitmapFactory.Options().apply { inSampleSize = sample }
                val bmp = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decOpts) ?: return ""
                val out = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.JPEG, 76, out)
                bmp.recycle()
                "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            } catch (_: Exception) {
                ""
            }
        }

        @JavascriptInterface
        fun openPdfNative(uriString: String): String {
            return openPdfFromUriInternal(Uri.parse(uriString)).toString()
        }

        @JavascriptInterface
        fun renderPdfPage(pageIndex: Int, targetWidth: Int): String {
            synchronized(docLock) {
                if (currentDocType == "dir") {
                    if (pageIndex < 0 || pageIndex >= currentDirImages.size) return ""
                    return try {
                        val imgFile = currentDirImages[pageIndex]
                        val rawBytes = imgFile.readBytes()
                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts)
                        val maxW = targetWidth.coerceIn(500, 1440)
                        if (opts.outWidth in 1..maxW && rawBytes.size <= 700_000) {
                            val low = imgFile.name.lowercase(Locale.ROOT)
                            val mime = when {
                                low.endsWith(".webp") -> "image/webp"
                                low.endsWith(".png") -> "image/png"
                                else -> "image/jpeg"
                            }
                            return "data:$mime;base64," + Base64.encodeToString(rawBytes, Base64.NO_WRAP)
                        }
                        val sample = (opts.outWidth / maxW).coerceAtLeast(1)
                        val decOpts = BitmapFactory.Options().apply { inSampleSize = sample }
                        val bmp = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decOpts) ?: return ""
                        val out = ByteArrayOutputStream()
                        bmp.compress(Bitmap.CompressFormat.JPEG, 86, out)
                        bmp.recycle()
                        "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                    } catch (_: Exception) { "" }
                }
                if (currentDocType == "cbz") {
                    val zf = currentCbzZip ?: return ""
                    if (pageIndex < 0 || pageIndex >= currentCbzEntries.size) return ""
                    return try {
                        val entry = zf.getEntry(currentCbzEntries[pageIndex]) ?: return ""
                        val rawBytes = zf.getInputStream(entry).use { it.readBytes() }
                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts)
                        val maxW = targetWidth.coerceIn(500, 1440)
                        if (opts.outWidth in 1..maxW && rawBytes.size <= 700_000) {
                            val low = entry.name.lowercase(Locale.ROOT)
                            val mime = when {
                                low.endsWith(".webp") -> "image/webp"
                                low.endsWith(".png") -> "image/png"
                                else -> "image/jpeg"
                            }
                            return "data:$mime;base64," + Base64.encodeToString(rawBytes, Base64.NO_WRAP)
                        }
                        val sample = (opts.outWidth / maxW).coerceAtLeast(1)
                        val decOpts = BitmapFactory.Options().apply { inSampleSize = sample }
                        val bmp = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decOpts) ?: return ""
                        val out = ByteArrayOutputStream()
                        bmp.compress(Bitmap.CompressFormat.JPEG, 86, out)
                        bmp.recycle()
                        "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                    } catch (_: Exception) {
                        ""
                    }
                }

                val renderer = currentRenderer ?: return ""
                if (pageIndex < 0 || pageIndex >= renderer.pageCount) return ""
                return try {
                    val page = renderer.openPage(pageIndex)
                    val w = targetWidth.coerceIn(300, 1440)
                    val h = ((page.height.toFloat() / page.width.toFloat()) * w).toInt().coerceAtLeast(150)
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
            synchronized(docLock) {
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
                    if (savedPath.isEmpty()) res.put("ok", false).put("error", "تعذر حفظ الملف بعد التدوير")
                    else res.put("ok", true).put("path", savedPath)
                } catch (e: Exception) {
                    res.put("ok", false).put("error", e.message ?: "تعذر تدوير الملف")
                }
            }
            return res.toString()
        }

        @JavascriptInterface
        fun compressPdfNative(level: String, grayscale: Boolean, outName: String): String {
            val res = JSONObject()
            synchronized(docLock) {
                val renderer = currentRenderer ?: return res.put("ok", false).put("error", "افتح ملف PDF الأول").toString()
                try {
                    val targetW = when (level) {
                        "strong" -> 720
                        "light" -> 1200
                        else -> 940
                    }
                    val jpegQ = when (level) {
                        "strong" -> 55
                        "light" -> 85
                        else -> 72
                    }
                    val grayPaint = if (grayscale) {
                        Paint().apply {
                            val cm = ColorMatrix()
                            cm.setSaturation(0f)
                            colorFilter = ColorMatrixColorFilter(cm)
                        }
                    } else null

                    val doc = PdfDocument()
                    for (i in 0 until renderer.pageCount) {
                        val page = renderer.openPage(i)
                        val w = targetW
                        val h = ((page.height.toFloat() / page.width.toFloat()) * w).toInt().coerceAtLeast(200)
                        val rawBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        Canvas(rawBmp).drawColor(Color.WHITE)
                        page.render(rawBmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        page.close()

                        val workBmp = if (grayPaint != null) {
                            val g = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            Canvas(g).drawBitmap(rawBmp, 0f, 0f, grayPaint)
                            rawBmp.recycle()
                            g
                        } else rawBmp

                        val jOut = ByteArrayOutputStream()
                        workBmp.compress(Bitmap.CompressFormat.JPEG, jpegQ, jOut)
                        workBmp.recycle()
                        val jBytes = jOut.toByteArray()
                        val compBmp = BitmapFactory.decodeByteArray(jBytes, 0, jBytes.size)

                        val info = PdfDocument.PageInfo.Builder(w, h, i + 1).create()
                        val newPage = doc.startPage(info)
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
                    if (savedPath.isEmpty()) res.put("ok", false).put("error", "تعذر حفظ الملف المضغوط")
                    else res.put("ok", true).put("path", savedPath).put("savedSize", outBytes.size).put("originalSize", currentPdfSize)
                } catch (e: Exception) {
                    res.put("ok", false).put("error", e.message ?: "تعذر الضغط")
                }
            }
            return res.toString()
        }

        @JavascriptInterface
        fun modifyPdfNative(pagesOrderCsv: String, addPageNums: Boolean, watermark: String, resizeA4: Boolean, insertBlankAfter: Int, outName: String): String {
            val res = JSONObject()
            synchronized(docLock) {
                val renderer = currentRenderer ?: return res.put("ok", false).put("error", "افتح ملف PDF الأول").toString()
                try {
                    val indices = if (pagesOrderCsv.isBlank()) {
                        ArrayList((0 until renderer.pageCount).toList())
                    } else {
                        parsePageIndices(pagesOrderCsv, renderer.pageCount)
                    }
                    if (indices.isEmpty()) return res.put("ok", false).put("error", "اختر صفحة واحدة على الأقل").toString()

                    val doc = PdfDocument()
                    val numPaint = Paint().apply {
                        color = Color.DKGRAY
                        textSize = 26f
                        isAntiAlias = true
                        textAlign = Paint.Align.CENTER
                    }
                    val wmPaint = Paint().apply {
                        color = Color.argb(45, 100, 100, 100)
                        textSize = 68f
                        isAntiAlias = true
                        textAlign = Paint.Align.CENTER
                    }
                    val linePaint = Paint().apply {
                        color = Color.rgb(220, 226, 234)
                        strokeWidth = 2f
                    }

                    var outNum = 0
                    for ((pos, idx) in indices.withIndex()) {
                        val page = renderer.openPage(idx)
                        val w = if (resizeA4) 1080 else 1040
                        val h = if (resizeA4) 1528 else ((page.height.toFloat() / page.width.toFloat()) * w).toInt().coerceAtLeast(200)
                        val rawW = 1040
                        val rawH = ((page.height.toFloat() / page.width.toFloat()) * rawW).toInt().coerceAtLeast(200)
                        val bmp = Bitmap.createBitmap(rawW, rawH, Bitmap.Config.ARGB_8888)
                        Canvas(bmp).drawColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        page.close()

                        outNum++
                        val info = PdfDocument.PageInfo.Builder(w, h, outNum).create()
                        val newPage = doc.startPage(info)
                        val c = newPage.canvas
                        c.drawColor(Color.WHITE)
                        if (resizeA4) {
                            val ratio = minOf((w - 40f) / bmp.width, (h - 60f) / bmp.height)
                            val dw = (bmp.width * ratio).toInt()
                            val dh = (bmp.height * ratio).toInt()
                            val left = (w - dw) / 2
                            val top = (h - dh) / 2
                            c.drawBitmap(bmp, null, Rect(left, top, left + dw, top + dh), null)
                        } else {
                            c.drawBitmap(bmp, 0f, 0f, null)
                        }
                        bmp.recycle()

                        if (watermark.isNotBlank()) {
                            c.save()
                            c.rotate(-32f, w / 2f, h / 2f)
                            c.drawText(watermark, w / 2f, h / 2f, wmPaint)
                            c.restore()
                        }
                        if (addPageNums) {
                            c.drawText("$outNum", w / 2f, h - 24f, numPaint)
                        }
                        doc.finishPage(newPage)

                        if (insertBlankAfter > 0 && (pos + 1) == insertBlankAfter) {
                            outNum++
                            val bInfo = PdfDocument.PageInfo.Builder(1080, 1528, outNum).create()
                            val bPage = doc.startPage(bInfo)
                            val bc = bPage.canvas
                            bc.drawColor(Color.WHITE)
                            var y = 120f
                            while (y < 1440f) {
                                bc.drawLine(60f, y, 1020f, y, linePaint)
                                y += 56f
                            }
                            if (addPageNums) bc.drawText("$outNum", 540f, 1504f, numPaint)
                            doc.finishPage(bPage)
                        }
                    }

                    val baos = ByteArrayOutputStream()
                    doc.writeTo(baos)
                    doc.close()
                    val finalName = if (outName.endsWith(".pdf", true)) outName else "$outName.pdf"
                    val savedPath = saveBytesToDownloads(finalName, baos.toByteArray(), "application/pdf")
                    if (savedPath.isEmpty()) res.put("ok", false).put("error", "تعذر حفظ الملف المعدل")
                    else res.put("ok", true).put("path", savedPath).put("pages", outNum)
                } catch (e: Exception) {
                    res.put("ok", false).put("error", e.message ?: "تعذر تعديل الملف")
                }
            }
            return res.toString()
        }

        @JavascriptInterface
        fun splitPdfEveryN(chunkSize: Int, outPrefix: String): String {
            val res = JSONObject()
            synchronized(docLock) {
                val renderer = currentRenderer ?: return res.put("ok", false).put("error", "افتح ملف PDF الأول").toString()
                val step = chunkSize.coerceAtLeast(1)
                try {
                    var partCount = 0
                    var start = 0
                    while (start < renderer.pageCount) {
                        val end = minOf(start + step, renderer.pageCount)
                        val doc = PdfDocument()
                        var pNum = 0
                        for (i in start until end) {
                            val page = renderer.openPage(i)
                            val w = 1000
                            val h = ((page.height.toFloat() / page.width.toFloat()) * w).toInt().coerceAtLeast(200)
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            Canvas(bmp).drawColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                            page.close()
                            pNum++
                            val newPage = doc.startPage(PdfDocument.PageInfo.Builder(w, h, pNum).create())
                            newPage.canvas.drawBitmap(bmp, 0f, 0f, null)
                            doc.finishPage(newPage)
                            bmp.recycle()
                        }
                        val baos = ByteArrayOutputStream()
                        doc.writeTo(baos)
                        doc.close()
                        partCount++
                        saveBytesToDownloads("${outPrefix}_part${partCount}.pdf", baos.toByteArray(), "application/pdf")
                        start = end
                    }
                    res.put("ok", true).put("parts", partCount)
                } catch (e: Exception) {
                    res.put("ok", false).put("error", e.message ?: "تعذر تقسيم الملف")
                }
            }
            return res.toString()
        }

        @JavascriptInterface
        fun exportPagesToImagesNative(pagesCsv: String, outPrefix: String): String {
            val res = JSONObject()
            synchronized(docLock) {
                val renderer = currentRenderer ?: return res.put("ok", false).put("error", "افتح ملف PDF الأول").toString()
                try {
                    val indices = parsePageIndices(pagesCsv, renderer.pageCount).take(30)
                    if (indices.isEmpty()) return res.put("ok", false).put("error", "اكتب أرقام الصفحات").toString()
                    var count = 0
                    for (idx in indices) {
                        val page = renderer.openPage(idx)
                        val w = 1080
                        val h = ((page.height.toFloat() / page.width.toFloat()) * w).toInt().coerceAtLeast(200)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        Canvas(bmp).drawColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        page.close()
                        val out = ByteArrayOutputStream()
                        bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
                        bmp.recycle()
                        val saved = saveBytesToDownloads("${outPrefix}_p${idx + 1}.jpg", out.toByteArray(), "image/jpeg")
                        if (saved.isNotEmpty()) count++
                    }
                    res.put("ok", count > 0).put("count", count)
                } catch (e: Exception) {
                    res.put("ok", false).put("error", e.message ?: "تعذر تصدير الصور")
                }
            }
            return res.toString()
        }

        @JavascriptInterface
        fun createTextPdfNative(title: String, bodyText: String, outName: String): String {
            val res = JSONObject()
            try {
                if (bodyText.isBlank()) return res.put("ok", false).put("error", "اكتب النص الأول").toString()
                val doc = PdfDocument()
                val pageW = 1080
                val pageH = 1528
                val titlePaint = Paint().apply {
                    color = Color.BLACK
                    textSize = 42f
                    isFakeBoldText = true
                    isAntiAlias = true
                }
                val textPaint = Paint().apply {
                    color = Color.rgb(30, 30, 30)
                    textSize = 30f
                    isAntiAlias = true
                }
                val lines = ArrayList<String>()
                val maxChars = 48
                for (rawLine in bodyText.split("\n")) {
                    var rem = rawLine.trim()
                    if (rem.isEmpty()) { lines.add(""); continue }
                    while (rem.length > maxChars) {
                        var cut = rem.lastIndexOf(' ', maxChars)
                        if (cut <= 10) cut = maxChars
                        lines.add(rem.substring(0, cut))
                        rem = rem.substring(cut).trimStart()
                    }
                    lines.add(rem)
                }

                var pageNum = 0
                var idx = 0
                while (idx < lines.size || pageNum == 0) {
                    pageNum++
                    val page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
                    val c = page.canvas
                    c.drawColor(Color.WHITE)
                    var y = 100f
                    if (pageNum == 1 && title.isNotBlank()) {
                        c.drawText(title.take(40), 70f, y, titlePaint)
                        y += 70f
                    }
                    while (idx < lines.size && y < pageH - 90f) {
                        c.drawText(lines[idx], 70f, y, textPaint)
                        y += 46f
                        idx++
                    }
                    doc.finishPage(page)
                    if (idx >= lines.size) break
                }
                val baos = ByteArrayOutputStream()
                doc.writeTo(baos)
                doc.close()
                val finalName = if (outName.endsWith(".pdf", true)) outName else "$outName.pdf"
                val savedPath = saveBytesToDownloads(finalName, baos.toByteArray(), "application/pdf")
                if (savedPath.isEmpty()) res.put("ok", false).put("error", "تعذر حفظ الملف")
                else res.put("ok", true).put("path", savedPath).put("pages", pageNum)
            } catch (e: Exception) {
                res.put("ok", false).put("error", e.message ?: "تعذر إنشاء الملف")
            }
            return res.toString()
        }

        @JavascriptInterface
        fun extractPagesNative(pagesCsv: String, outName: String, qualityMode: String): String {
            val res = JSONObject()
            synchronized(docLock) {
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
            synchronized(docLock) {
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
                if (savedPath.isEmpty()) res.put("ok", false).put("error", "تعذر حفظ الملف")
                else res.put("ok", true).put("path", savedPath)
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

        @JavascriptInterface
        fun saveBackupJson(jsonStr: String): String {
            return try {
                val bytes = jsonStr.toByteArray(Charsets.UTF_8)
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "RIP_A")
                if (!dir.exists()) dir.mkdirs()
                val f = File(dir, "RIP_A_Backup.json")
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()) {
                    FileOutputStream(f).use { it.write(bytes) }
                    "Downloads/RIP_A/RIP_A_Backup.json"
                } else {
                    saveBytesToDownloads("RIP_A_Backup.json", bytes, "application/json")
                }
            } catch (_: Exception) {
                saveBytesToDownloads("RIP_A_Backup.json", jsonStr.toByteArray(Charsets.UTF_8), "application/json")
            }
        }

        @JavascriptInterface
        fun loadBackupJson(): String {
            return try {
                val f = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "RIP_A/RIP_A_Backup.json")
                if (f.exists()) f.readText(Charsets.UTF_8) else ""
            } catch (_: Exception) {
                ""
            }
        }

        @JavascriptInterface
        fun clearAppCache(): Long {
            var freed = 0L
            try {
                cacheDir.listFiles()?.forEach { f ->
                    if (f.name != "rip_a_active.pdf" && f.name != "rip_a_active.cbz") {
                        freed += f.length()
                        f.deleteRecursively()
                    }
                }
            } catch (_: Exception) {}
            return freed
        }


        @JavascriptInterface
        fun authenticateBiometric(reason: String) {
            runOnUiThread {
                try {
                    val bm = BiometricManager.from(this@MainActivity)
                    val canAuth = bm.canAuthenticate(
                        BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
                    )
                    if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
                        webView.evaluateJavascript("window.onBiometricResult && window.onBiometricResult(false, 'البصمة غير مفعلة على الجهاز');", null)
                        return@runOnUiThread
                    }
                    val executor = ContextCompat.getMainExecutor(this@MainActivity)
                    val prompt = BiometricPrompt(this@MainActivity, executor, object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            webView.evaluateJavascript("window.onBiometricResult && window.onBiometricResult(true, '');", null)
                        }
                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                            val q = JSONObject.quote(errString.toString())
                            webView.evaluateJavascript("window.onBiometricResult && window.onBiometricResult(false, $q);", null)
                        }
                    })
                    val info = BiometricPrompt.PromptInfo.Builder()
                        .setTitle("RIP_A")
                        .setSubtitle(reason.ifBlank { "استخدم البصمة للفتح" })
                        .setAllowedAuthenticators(
                            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                            BiometricManager.Authenticators.DEVICE_CREDENTIAL
                        )
                        .build()
                    prompt.authenticate(info)
                } catch (e: Exception) {
                    val q = JSONObject.quote(e.message ?: "تعذر تشغيل البصمة")
                    webView.evaluateJavascript("window.onBiometricResult && window.onBiometricResult(false, $q);", null)
                }
            }
        }

        private fun renderPageToBitmapInternal(pageIndex: Int, maxW: Int): Bitmap? {
            synchronized(docLock) {
                if (currentDocType == "cbz") {
                    val zf = currentCbzZip ?: return null
                    if (pageIndex < 0 || pageIndex >= currentCbzEntries.size) return null
                    val entry = zf.getEntry(currentCbzEntries[pageIndex]) ?: return null
                    val raw = zf.getInputStream(entry).use { it.readBytes() }
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(raw, 0, raw.size, opts)
                    val sample = (opts.outWidth / maxW).coerceAtLeast(1)
                    return BitmapFactory.decodeByteArray(raw, 0, raw.size, BitmapFactory.Options().apply { inSampleSize = sample })
                }
                val renderer = currentRenderer ?: return null
                if (pageIndex < 0 || pageIndex >= renderer.pageCount) return null
                val page = renderer.openPage(pageIndex)
                val w = maxW.coerceIn(600, 1400)
                val h = ((page.height.toFloat() / page.width.toFloat()) * w).toInt().coerceAtLeast(200)
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                Canvas(bmp).drawColor(Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                page.close()
                return bmp
            }
        }

        @JavascriptInterface
        fun ocrCurrentPageNative(pageIndex: Int): String {
            val res = JSONObject()
            try {
                val bmp = renderPageToBitmapInternal(pageIndex, 1280)
                    ?: return res.put("ok", false).put("error", "افتح صفحة الأول").toString()
                val image = InputImage.fromBitmap(bmp, 0)
                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                val result = Tasks.await(recognizer.process(image))
                bmp.recycle()
                recognizer.close()
                res.put("ok", true).put("text", result.text ?: "")
            } catch (e: Exception) {
                res.put("ok", false).put("error", e.message ?: "تعذر قراءة النص من الصورة")
            }
            return res.toString()
        }

        @JavascriptInterface
        fun extractPageTextNative(pageIndex: Int): String {
            val res = JSONObject()
            try {
                if (currentDocType == "pdf" && currentPdfFile != null && currentPdfFile!!.exists()) {
                    PDDocument.load(currentPdfFile!!).use { doc ->
                        val p = (pageIndex + 1).coerceIn(1, doc.numberOfPages)
                        val stripper = PDFTextStripper().apply {
                            startPage = p
                            endPage = p
                        }
                        val txt = stripper.getText(doc)?.trim() ?: ""
                        if (txt.isNotEmpty()) {
                            return res.put("ok", true).put("source", "pdf").put("text", txt).toString()
                        }
                    }
                }
                // Fallback to offline ML Kit OCR for scanned PDFs or CBZ pages
                return ocrCurrentPageNative(pageIndex)
            } catch (e: Exception) {
                return res.put("ok", false).put("error", e.message ?: "تعذر استخراج النص").toString()
            }
        }

        @JavascriptInterface
        fun searchInPdfNative(query: String): String {
            val res = JSONObject()
            val matches = JSONArray()
            val q = query.trim()
            if (q.isEmpty()) return res.put("ok", false).put("error", "اكتب كلمة للبحث").toString()
            if (currentDocType != "pdf" || currentPdfFile == null || !currentPdfFile!!.exists()) {
                return res.put("ok", false).put("error", "افتح ملف PDF الأول").toString()
            }
            try {
                PDDocument.load(currentPdfFile!!).use { doc ->
                    val stripper = PDFTextStripper()
                    val qLow = q.lowercase(Locale.ROOT)
                    val total = doc.numberOfPages.coerceAtMost(400)
                    for (p in 1..total) {
                        stripper.startPage = p
                        stripper.endPage = p
                        val txt = stripper.getText(doc) ?: continue
                        val idx = txt.lowercase(Locale.ROOT).indexOf(qLow)
                        if (idx >= 0) {
                            val start = (idx - 35).coerceAtLeast(0)
                            val end = (idx + q.length + 55).coerceAtMost(txt.length)
                            val snip = txt.substring(start, end).replace("\\s+".toRegex(), " ").trim()
                            matches.put(JSONObject().put("page", p).put("snippet", snip))
                            if (matches.length() >= 40) break
                        }
                    }
                }
                res.put("ok", true).put("matches", matches)
            } catch (e: Exception) {
                res.put("ok", false).put("error", e.message ?: "تعذر البحث في الملف")
            }
            return res.toString()
        }

        @JavascriptInterface
        fun getPdfTocNative(): String {
            val res = JSONObject()
            val items = JSONArray()
            if (currentDocType != "pdf" || currentPdfFile == null || !currentPdfFile!!.exists()) {
                return res.put("ok", false).put("error", "افتح ملف PDF الأول").toString()
            }
            try {
                PDDocument.load(currentPdfFile!!).use { doc ->
                    val outline = doc.documentCatalog.documentOutline
                    fun walkOutline(node: PDOutlineItem?, depth: Int) {
                        var cur = node
                        while (cur != null && items.length() < 150) {
                            var pageNum = -1
                            try {
                                val dest = cur.destination
                                if (dest is PDPageDestination) {
                                    pageNum = dest.retrievePageNumber() + 1
                                } else {
                                    val pg = cur.findDestinationPage(doc)
                                    if (pg != null) pageNum = doc.pages.indexOf(pg) + 1
                                }
                            } catch (_: Exception) {}
                            if (pageNum > 0) {
                                items.put(JSONObject().put("title", cur.title ?: "قسم").put("page", pageNum).put("depth", depth))
                            }
                            if (cur.firstChild != null && depth < 3) walkOutline(cur.firstChild, depth + 1)
                            cur = cur.nextSibling
                        }
                    }
                    if (outline != null) walkOutline(outline.firstChild, 0)
                }
                res.put("ok", true).put("items", items)
            } catch (e: Exception) {
                res.put("ok", false).put("error", e.message ?: "تعذر قراءة الفهرس")
            }
            return res.toString()
        }

        @JavascriptInterface
        fun encryptPdfNative(password: String, outName: String): String {
            val res = JSONObject()
            if (password.isBlank()) return res.put("ok", false).put("error", "اكتب كلمة سر قوية").toString()
            if (currentDocType != "pdf" || currentPdfFile == null || !currentPdfFile!!.exists()) {
                return res.put("ok", false).put("error", "افتح ملف PDF الأول").toString()
            }
            try {
                val baos = ByteArrayOutputStream()
                PDDocument.load(currentPdfFile!!).use { doc ->
                    val ap = AccessPermission()
                    val spp = StandardProtectionPolicy(password, password, ap)
                    spp.encryptionKeyLength = 128
                    doc.protect(spp)
                    doc.save(baos)
                }
                val finalName = if (outName.endsWith(".pdf", true)) outName else "$outName.pdf"
                val saved = saveBytesToDownloads(finalName, baos.toByteArray(), "application/pdf")
                if (saved.isEmpty()) res.put("ok", false).put("error", "تعذر حفظ الملف المشفر")
                else res.put("ok", true).put("path", saved)
            } catch (e: Exception) {
                res.put("ok", false).put("error", e.message ?: "تعذر تشفير الملف")
            }
            return res.toString()
        }

        @JavascriptInterface
        fun decryptPdfNative(password: String, outName: String): String {
            val res = JSONObject()
            if (currentPdfFile == null || !currentPdfFile!!.exists()) {
                return res.put("ok", false).put("error", "افتح ملف PDF الأول").toString()
            }
            try {
                val baos = ByteArrayOutputStream()
                PDDocument.load(currentPdfFile!!, password).use { doc ->
                    doc.isAllSecurityToBeRemoved = true
                    doc.save(baos)
                }
                val finalName = if (outName.endsWith(".pdf", true)) outName else "$outName.pdf"
                val saved = saveBytesToDownloads(finalName, baos.toByteArray(), "application/pdf")
                if (saved.isEmpty()) res.put("ok", false).put("error", "تعذر حفظ الملف المفتوح")
                else res.put("ok", true).put("path", saved)
            } catch (e: Exception) {
                res.put("ok", false).put("error", "كلمة السر غير صحيحة أو الملف غير مشفر")
            }
            return res.toString()
        }


        private fun anilistGraphQL(token: String, query: String, variables: JSONObject? = null): JSONObject {
            val payload = JSONObject().put("query", query)
            if (variables != null) payload.put("variables", variables)
            val conn = URL("https://graphql.anilist.co").openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("User-Agent", "RIP_A-Android/3.1")
            if (token.isNotBlank()) conn.setRequestProperty("Authorization", "Bearer $token")
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() } ?: "{}"
            return JSONObject(body)
        }

        @JavascriptInterface
        fun anilistGetViewer(token: String): String {
            val res = JSONObject()
            if (token.isBlank()) return res.put("ok", false).put("error", "ادخل الـ Access Token أولاً").toString()
            return try {
                val q = "query { Viewer { id name avatar { medium } statistics { manga { count chaptersRead } } } }"
                val resp = anilistGraphQL(token.trim(), q, null)
                val v = resp.optJSONObject("data")?.optJSONObject("Viewer")
                if (v == null) {
                    res.put("ok", false).put("error", "الرمز غير صالح أو منتهي الصلاحية").toString()
                } else {
                    val st = v.optJSONObject("statistics")?.optJSONObject("manga")
                    res.put("ok", true)
                        .put("id", v.optInt("id"))
                        .put("name", v.optString("name"))
                        .put("avatar", v.optJSONObject("avatar")?.optString("medium", "") ?: "")
                        .put("mangaCount", st?.optInt("count", 0) ?: 0)
                        .put("chaptersRead", st?.optInt("chaptersRead", 0) ?: 0)
                        .toString()
                }
            } catch (e: Exception) {
                res.put("ok", false).put("error", e.message ?: "تعذر الاتصال بـ AniList").toString()
            }
        }

        @JavascriptInterface
        fun anilistSyncChapter(token: String, seriesName: String, webUrl: String, chapterNum: Int, status: String, score: Int): String {
            val res = JSONObject()
            if (token.isBlank()) return res.put("ok", false).put("error", "اربط حساب AniList من الإعدادات أولاً").toString()
            return try {
                var mediaId = Regex("""anilist\.co/manga/(\d+)""", RegexOption.IGNORE_CASE)
                    .find(webUrl)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                if (mediaId <= 0) {
                    val findQ = "query (\$s: String) { Media(search: \$s, type: MANGA) { id } }"
                    val findResp = anilistGraphQL(token.trim(), findQ, JSONObject().put("s", seriesName))
                    mediaId = findResp.optJSONObject("data")?.optJSONObject("Media")?.optInt("id", 0) ?: 0
                }
                if (mediaId <= 0) {
                    return res.put("ok", false).put("error", "لم يتم العثور على المانهوا في AniList").toString()
                }
                val mut = "mutation (\$m: Int, \$p: Int, \$st: MediaListStatus, \$sc: Float) { SaveMediaListEntry(mediaId: \$m, progress: \$p, status: \$st, score: \$sc) { id progress status score } }"
                val vars = JSONObject()
                    .put("m", mediaId)
                    .put("p", chapterNum.coerceAtLeast(0))
                    .put("st", status.ifBlank { "CURRENT" })
                if (score > 0) vars.put("sc", score.toDouble())
                val resp = anilistGraphQL(token.trim(), mut, vars)
                val entry = resp.optJSONObject("data")?.optJSONObject("SaveMediaListEntry")
                if (entry == null) {
                    res.put("ok", false).put("error", "تعذر التحديث على AniList").toString()
                } else {
                    res.put("ok", true)
                        .put("mediaId", mediaId)
                        .put("progress", entry.optInt("progress"))
                        .put("status", entry.optString("status"))
                        .toString()
                }
            } catch (e: Exception) {
                res.put("ok", false).put("error", e.message ?: "خطأ في المزامنة مع AniList").toString()
            }
        }

        @JavascriptInterface
        fun checkLatestRelease(): String {
            val res = JSONObject()
            try {
                val conn = URL("https://api.github.com/repos/maliknour6661-bot/RIP_A/releases/latest").openConnection() as HttpURLConnection
                conn.connectTimeout = 7000
                conn.readTimeout = 7000
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                conn.setRequestProperty("User-Agent", "RIP_A-Android")
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val j = JSONObject(body)
                res.put("ok", true)
                res.put("tag", j.optString("tag_name", "v1.0"))
                res.put("updated", j.optString("published_at", ""))
                res.put("url", "https://github.com/maliknour6661-bot/RIP_A/releases/download/v1.0/RIP_A.apk")
            } catch (e: Exception) {
                res.put("ok", false).put("error", e.message ?: "تعذر الاتصال بالإنترنت")
            }
            return res.toString()
        }
    }
}
