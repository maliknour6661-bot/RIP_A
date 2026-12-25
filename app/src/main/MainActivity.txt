package com.ripa.pdfstudio

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.provider.Settings
import android.util.LruCache
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipFile

// ==================== DESIGN SYSTEM (Dark Obsidian + Electric Blue Material 3) ====================
private val ObsidianBg = Color(0xFF141418)
private val ObsidianSurface = Color(0xFF1B1C22)
private val ObsidianSurfaceHigh = Color(0xFF242630)
private val ElectricBlue = Color(0xFF4C8BF5)
private val SoftBlue = Color(0xFFA8C7FA)
private val BlueTonal = Color(0xFF1E2B44)
private val TextPrimary = Color(0xFFEAECEF)
private val TextSecondary = Color(0xFF949CAE)
private val DividerSubtle = Color(0x14FFFFFF)
private val SuccessGreen = Color(0xFF34D399)

private val RipAColorScheme = darkColorScheme(
    primary = ElectricBlue,
    onPrimary = Color.White,
    primaryContainer = BlueTonal,
    onPrimaryContainer = SoftBlue,
    secondary = SoftBlue,
    onSecondary = Color(0xFF0A1D3B),
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = TextSecondary,
    outline = DividerSubtle
)

// ==================== DATA MODELS ====================
data class PdfBook(
    val uri: String,
    val path: String,
    val name: String,
    val folder: String,
    val size: Long,
    val mtime: Long
)

data class ManhwaChapter(
    val uri: String,
    val path: String,
    val isDir: Boolean,
    val name: String,
    val title: String,
    val chapterNum: Double,
    val pages: Int,
    val size: Long,
    val mtime: Long,
    val seriesName: String
)

data class ManhwaSeries(
    val series: String,
    val summary: String,
    val genre: String,
    val source: String,
    val status: String,
    val web: String,
    val coverSourcePath: String,
    val coverIsDir: Boolean,
    val latestMtime: Long,
    val chapters: List<ManhwaChapter>
)

data class ActiveDoc(
    val isManhwa: Boolean,
    val uri: String,
    val path: String,
    val isDir: Boolean,
    val title: String,
    val seriesName: String = "",
    val chapterNum: Double = 0.0,
    val webUrl: String = ""
)

enum class PdfColorMode(val label: String) {
    DAY("نهاري"),
    SEPIA("سيبيا"),
    NIGHT("ليلي"),
    CONSOLE("كونسول")
}

// ==================== PERSISTENT PREFERENCES STORE ====================
class RipAStore(context: Context) {
    private val prefs = context.getSharedPreferences("rip_a_native_v4", Context.MODE_PRIVATE)

    fun getProgress(uri: String): Pair<Int, Int> {
        val raw = prefs.getString("prog_$uri", null) ?: return 0 to 0
        val parts = raw.split(":")
        return (parts.getOrNull(0)?.toIntOrNull() ?: 0) to (parts.getOrNull(1)?.toIntOrNull() ?: 0)
    }

    fun setProgress(uri: String, page: Int, total: Int) {
        prefs.edit().putString("prog_$uri", "$page:$total").apply()
    }

    fun isFavorite(uri: String): Boolean = prefs.getBoolean("fav_$uri", false)
    fun setFavorite(uri: String, v: Boolean) = prefs.edit().putBoolean("fav_$uri", v).apply()

    fun isToRead(uri: String): Boolean = prefs.getBoolean("toread_$uri", false)
    fun setToRead(uri: String, v: Boolean) = prefs.edit().putBoolean("toread_$uri", v).apply()

    fun isCompleted(uri: String): Boolean = prefs.getBoolean("done_$uri", false)
    fun setCompleted(uri: String, v: Boolean) = prefs.edit().putBoolean("done_$uri", v).apply()

    fun getPdfColorMode(): PdfColorMode {
        val name = prefs.getString("pdf_color_mode", PdfColorMode.DAY.name)
        return PdfColorMode.entries.firstOrNull { it.name == name } ?: PdfColorMode.DAY
    }

    fun setPdfColorMode(mode: PdfColorMode) {
        prefs.edit().putString("pdf_color_mode", mode.name).apply()
    }

    fun getAniListToken(): String = prefs.getString("al_token", "") ?: ""
    fun setAniListToken(token: String) = prefs.edit().putString("al_token", token.trim()).apply()

    fun getAniListUser(): String = prefs.getString("al_user", "") ?: ""
    fun setAniListUser(name: String) = prefs.edit().putString("al_user", name).apply()

    fun isAutoSyncAniList(): Boolean = prefs.getBoolean("al_auto", true)
    fun setAutoSyncAniList(v: Boolean) = prefs.edit().putBoolean("al_auto", v).apply()
}

// ==================== BITMAP CACHE & FILE HELPERS ====================
object BitmapMemoryCache {
    private val maxKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
    private val cache = object : LruCache<String, Bitmap>(maxKb / 6) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    fun get(key: String): Bitmap? = cache.get(key)
    fun put(key: String, bmp: Bitmap) {
        if (cache.get(key) == null) cache.put(key, bmp)
    }

    fun clear() = cache.evictAll()
}

private fun isImageEntry(name: String): Boolean {
    val low = name.lowercase(Locale.ROOT)
    return low.endsWith(".jpg") || low.endsWith(".jpeg") || low.endsWith(".png") || low.endsWith(".webp")
}

private fun naturalCompare(a: String, b: String): Int {
    val re = Regex("""(\d+|\D+)""")
    val pa = re.findAll(a.lowercase(Locale.ROOT)).map { it.value }.toList()
    val pb = re.findAll(b.lowercase(Locale.ROOT)).map { it.value }.toList()
    val len = minOf(pa.size, pb.size)
    for (i in 0 until len) {
        val na = pa[i].toLongOrNull()
        val nb = pb[i].toLongOrNull()
        val cmp = if (na != null && nb != null) na.compareTo(nb) else pa[i].compareTo(pb[i])
        if (cmp != 0) return cmp
    }
    return pa.size.compareTo(pb.size)
}

private fun md5Hex(s: String): String {
    val d = MessageDigest.getInstance("MD5").digest(s.toByteArray())
    return d.joinToString("") { "%02x".format(it) }
}

private fun formatFileSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}

private fun extractXmlTag(xml: String, tag: String): String {
    val m = Regex("""<$tag[^>]*>(.*?)</$tag>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(xml)
    return m?.groupValues?.getOrNull(1)?.trim()
        ?.replace("&amp;", "&")
        ?.replace("&quot;", "\"")
        ?.replace("&apos;", "'")
        ?.replace("&lt;", "<")
        ?.replace("&gt;", ">")
        ?: ""
}

private fun parseChapterNumber(name: String): Double {
    val m = Regex("""(\d+(?:\.\d+)?)""").find(name)
    return m?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 0.0
}

// ==================== STORAGE SCANNING ====================
private fun hasAllFilesAccess(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }
}

private suspend fun scanAllPdfBooks(): List<PdfBook> = withContext(Dispatchers.IO) {
    val root = Environment.getExternalStorageDirectory()
    val result = ArrayList<PdfBook>()
    fun walk(dir: File, depth: Int) {
        if (depth > 6 || result.size >= 400) return
        val list = dir.listFiles() ?: return
        for (f in list) {
            val n = f.name
            if (n.startsWith(".")) continue
            if (f.isDirectory) {
                if (depth == 0 && (n == "Android" || n == "DCIM" || n == "Pictures" || n == "Movies" || n == "Music" || n == "Alarms" || n == "Ringtones")) {
                    continue
                }
                walk(f, depth + 1)
            } else if (n.endsWith(".pdf", ignoreCase = true) && f.length() > 100) {
                result.add(
                    PdfBook(
                        uri = Uri.fromFile(f).toString(),
                        path = f.absolutePath,
                        name = n.removeSuffix(".pdf").removeSuffix(".PDF"),
                        folder = f.parentFile?.name ?: "التخزين",
                        size = f.length(),
                        mtime = f.lastModified()
                    )
                )
            }
        }
    }
    try { walk(root, 0) } catch (_: Exception) {}
    result.sortByDescending { it.mtime }
    result
}

private suspend fun scanAllManhwaSeries(): List<ManhwaSeries> = withContext(Dispatchers.IO) {
    val root = Environment.getExternalStorageDirectory()
    val archiveFiles = ArrayList<File>()
    val chapterDirs = ArrayList<File>()

    fun walk(dir: File, depth: Int) {
        if (depth > 7 || (archiveFiles.size + chapterDirs.size) >= 800) return
        val list = dir.listFiles() ?: return
        for (f in list) {
            val n = f.name
            if (n.startsWith(".")) continue
            if (f.isDirectory) {
                if (depth == 0 && (n == "DCIM" || n == "Pictures" || n == "Movies" || n == "Music" || n == "Alarms" || n == "Ringtones")) {
                    continue
                }
                if (depth == 1 && dir.name == "Android" && n == "obb") continue
                val sub = f.listFiles()
                if (sub != null && depth >= 2) {
                    val pathLow = f.absolutePath.lowercase(Locale.ROOT)
                    val isHint = pathLow.contains("mihon") || pathLow.contains("tachiyomi") ||
                        pathLow.contains("manhwa") || pathLow.contains("manga") ||
                        sub.any { it.name.equals("ComicInfo.xml", true) }
                    if (isHint) {
                        val imgs = sub.filter { it.isFile && isImageEntry(it.name) && !it.name.startsWith("cover.", true) }
                        if (imgs.size >= 3) {
                            chapterDirs.add(f)
                            continue
                        }
                    }
                }
                walk(f, depth + 1)
            } else if ((n.endsWith(".cbz", true) || n.endsWith(".zip", true) || n.endsWith(".epub", true)) && f.length() > 100) {
                archiveFiles.add(f)
            }
        }
    }
    try { walk(root, 0) } catch (_: Exception) {}

    data class SeriesBuilder(
        val series: String,
        var summary: String = "",
        var genre: String = "",
        var source: String = "",
        var status: String = "",
        var web: String = "",
        var coverSourcePath: String = "",
        var coverIsDir: Boolean = false,
        var latestMtime: Long = 0L,
        val chapters: MutableList<ManhwaChapter> = ArrayList()
    )

    val map = LinkedHashMap<String, SeriesBuilder>()

    for (f in archiveFiles) {
        try {
            ZipFile(f).use { zf ->
                val imgCount = zf.entries().asSequence().count { !it.isDirectory && isImageEntry(it.name) }
                if (imgCount == 0) return@use
                var seriesName = f.parentFile?.name?.takeIf { it.isNotBlank() && !it.equals("Download", true) && !it.equals("Downloads", true) }
                    ?: f.nameWithoutExtension
                var title = f.nameWithoutExtension
                var chNum = parseChapterNumber(f.nameWithoutExtension)
                var summary = ""
                var genre = ""
                var source = ""
                var status = ""
                var web = ""

                val xmlEntry = zf.entries().asSequence().firstOrNull { !it.isDirectory && it.name.endsWith("ComicInfo.xml", true) }
                if (xmlEntry != null) {
                    val xml = zf.getInputStream(xmlEntry).bufferedReader().use { it.readText() }
                    extractXmlTag(xml, "Series").takeIf { it.isNotBlank() }?.let { seriesName = it }
                    extractXmlTag(xml, "Title").takeIf { it.isNotBlank() }?.let { title = it }
                    extractXmlTag(xml, "Number").toDoubleOrNull()?.let { chNum = it }
                    summary = extractXmlTag(xml, "Summary")
                    genre = extractXmlTag(xml, "Genre")
                    source = extractXmlTag(xml, "SourceMihon").ifBlank { extractXmlTag(xml, "SourceTachiyomi") }
                    status = extractXmlTag(xml, "PublishingStatusTachiyomi")
                    web = extractXmlTag(xml, "Web")
                }

                val b = map.getOrPut(seriesName) {
                    SeriesBuilder(
                        series = seriesName,
                        summary = summary,
                        genre = genre,
                        source = source.ifBlank { "محلي" },
                        status = status,
                        web = web,
                        coverSourcePath = f.absolutePath,
                        coverIsDir = false,
                        latestMtime = f.lastModified()
                    )
                }
                if (b.summary.isBlank() && summary.isNotBlank()) b.summary = summary
                if (b.genre.isBlank() && genre.isNotBlank()) b.genre = genre
                if (b.web.isBlank() && web.isNotBlank()) b.web = web
                if (f.lastModified() > b.latestMtime) b.latestMtime = f.lastModified()

                b.chapters.add(
                    ManhwaChapter(
                        uri = Uri.fromFile(f).toString(),
                        path = f.absolutePath,
                        isDir = false,
                        name = f.name,
                        title = title,
                        chapterNum = chNum,
                        pages = imgCount,
                        size = f.length(),
                        mtime = f.lastModified(),
                        seriesName = seriesName
                    )
                )
            }
        } catch (_: Exception) {}
    }

    for (d in chapterDirs) {
        try {
            val imgs = (d.listFiles() ?: emptyArray())
                .filter { it.isFile && isImageEntry(it.name) && !it.name.startsWith("cover.", true) }
            if (imgs.size < 3) continue
            val seriesName = d.parentFile?.name?.takeIf { it.isNotBlank() } ?: "مانهوا"
            val chNum = parseChapterNumber(d.name)
            val b = map.getOrPut(seriesName) {
                SeriesBuilder(
                    series = seriesName,
                    source = "Mihon",
                    coverSourcePath = d.absolutePath,
                    coverIsDir = true,
                    latestMtime = d.lastModified()
                )
            }
            if (d.lastModified() > b.latestMtime) b.latestMtime = d.lastModified()
            b.chapters.add(
                ManhwaChapter(
                    uri = Uri.fromFile(d).toString(),
                    path = d.absolutePath,
                    isDir = true,
                    name = d.name,
                    title = d.name,
                    chapterNum = chNum,
                    pages = imgs.size,
                    size = imgs.sumOf { it.length() },
                    mtime = d.lastModified(),
                    seriesName = seriesName
                )
            )
        } catch (_: Exception) {}
    }

    map.values.map { b ->
        b.chapters.sortWith(compareBy<ManhwaChapter> { it.chapterNum }.thenComparator { x, y -> naturalCompare(x.title, y.title) })
        ManhwaSeries(
            series = b.series,
            summary = b.summary,
            genre = b.genre,
            source = b.source,
            status = b.status,
            web = b.web,
            coverSourcePath = b.coverSourcePath,
            coverIsDir = b.coverIsDir,
            latestMtime = b.latestMtime,
            chapters = b.chapters
        )
    }.sortedByDescending { it.latestMtime }
}

// ==================== COVER & PDF THUMBNAIL LOADERS ====================
private suspend fun loadPdfThumbBitmap(context: Context, pdfPath: String): Bitmap? = withContext(Dispatchers.IO) {
    val key = "pdfthumb_$pdfPath"
    BitmapMemoryCache.get(key)?.let { return@withContext it }
    val cacheDir = File(context.cacheDir, "pdf_thumbs").apply { mkdirs() }
    val cachedFile = File(cacheDir, "${md5Hex(pdfPath)}.jpg")
    if (cachedFile.exists() && cachedFile.length() > 500) {
        val bmp = BitmapFactory.decodeFile(cachedFile.absolutePath)
        if (bmp != null) {
            BitmapMemoryCache.put(key, bmp)
            return@withContext bmp
        }
    }
    try {
        val f = File(pdfPath)
        if (!f.exists()) return@withContext null
        ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                if (renderer.pageCount <= 0) return@withContext null
                renderer.openPage(0).use { page ->
                    val w = 260
                    val h = (page.height * (w.toFloat() / page.width.coerceAtLeast(1))).toInt().coerceIn(220, 420)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bmp)
                    canvas.drawColor(AndroidColor.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    FileOutputStream(cachedFile).use { bmp.compress(Bitmap.CompressFormat.JPEG, 82, it) }
                    BitmapMemoryCache.put(key, bmp)
                    return@withContext bmp
                }
            }
        }
    } catch (_: Exception) { null }
}

private suspend fun loadSeriesOfficialCover(context: Context, series: ManhwaSeries): Bitmap? = withContext(Dispatchers.IO) {
    val key = "cover_${series.series}"
    BitmapMemoryCache.get(key)?.let { return@withContext it }

    val cacheDir = File(context.cacheDir, "covers").apply { mkdirs() }
    val cachedFile = File(cacheDir, "${md5Hex(series.series)}.jpg")
    if (cachedFile.exists() && cachedFile.length() > 1000) {
        val bmp = BitmapFactory.decodeFile(cachedFile.absolutePath)
        if (bmp != null) {
            BitmapMemoryCache.put(key, bmp)
            return@withContext bmp
        }
    }

    // 1. Check local cover.jpg/png/webp in series folder (Mihon standard)
    val srcFile = File(series.coverSourcePath)
    val parentDir = if (series.coverIsDir) srcFile.parentFile else srcFile.parentFile
    val localCover = parentDir?.let { d ->
        listOf("cover.jpg", "cover.jpeg", "cover.png", "cover.webp")
            .map { File(d, it) }
            .firstOrNull { it.exists() && it.length() > 500 }
    }
    if (localCover != null) {
        val bmp = decodeSampledFile(localCover, 360)
        if (bmp != null) {
            BitmapMemoryCache.put(key, bmp)
            return@withContext bmp
        }
    }

    // 2. Fetch official cover online from AniList GraphQL (by ID or Series Name) -> Jikan fallback
    var coverUrl = ""
    try {
        val aniId = Regex("""anilist\.co/manga/(\d+)""", RegexOption.IGNORE_CASE)
            .find(series.web)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val payload = if (aniId != null) {
            JSONObject()
                .put("query", "query (\$id: Int) { Media(id: \$id, type: MANGA) { coverImage { extraLarge large } } }")
                .put("variables", JSONObject().put("id", aniId))
        } else {
            JSONObject()
                .put("query", "query (\$s: String) { Media(search: \$s, type: MANGA) { coverImage { extraLarge large } } }")
                .put("variables", JSONObject().put("s", series.series))
        }
        val conn = (URL("https://graphql.anilist.co").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 7000
            readTimeout = 7000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
        }
        conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
        if (conn.responseCode in 200..299) {
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val img = JSONObject(body).optJSONObject("data")?.optJSONObject("Media")?.optJSONObject("coverImage")
            coverUrl = img?.optString("extraLarge", "").orEmpty().ifBlank { img?.optString("large", "").orEmpty() }
        }
    } catch (_: Exception) {}

    if (coverUrl.isBlank()) {
        try {
            val q = java.net.URLEncoder.encode(series.series, "UTF-8")
            val conn = (URL("https://api.jikan.moe/v4/manga?q=$q&limit=1").openConnection() as HttpURLConnection).apply {
                connectTimeout = 7000
                readTimeout = 7000
            }
            if (conn.responseCode in 200..299) {
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val arr = JSONObject(body).optJSONArray("data")
                if (arr != null && arr.length() > 0) {
                    coverUrl = arr.getJSONObject(0).optJSONObject("images")?.optJSONObject("jpg")?.optString("large_image_url", "") ?: ""
                }
            }
        } catch (_: Exception) {}
    }

    if (coverUrl.isNotBlank()) {
        try {
            val conn = (URL(coverUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
            }
            if (conn.responseCode in 200..299) {
                val bytes = conn.inputStream.use { it.readBytes() }
                if (bytes.size > 1000) {
                    cachedFile.writeBytes(bytes)
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    if (bmp != null) {
                        BitmapMemoryCache.put(key, bmp)
                        return@withContext bmp
                    }
                }
            }
        } catch (_: Exception) {}
    }

    // 3. Fallback: first page of the chapter archive or directory
    try {
        val rawBytes: ByteArray? = if (series.coverIsDir && srcFile.isDirectory) {
            (srcFile.listFiles() ?: emptyArray())
                .filter { it.isFile && isImageEntry(it.name) }
                .sortedWith { a, b -> naturalCompare(a.name, b.name) }
                .firstOrNull()?.readBytes()
        } else if (srcFile.exists()) {
            ZipFile(srcFile).use { zf ->
                val first = zf.entries().asSequence()
                    .filter { !it.isDirectory && isImageEntry(it.name) }
                    .map { it.name }.toList()
                    .sortedWith { a, b -> naturalCompare(a, b) }
                    .firstOrNull()
                first?.let { name -> zf.getInputStream(zf.getEntry(name)).use { it.readBytes() } }
            }
        } else null

        if (rawBytes != null) {
            val bmp = decodeSampledBytes(rawBytes, 360)
            if (bmp != null) {
                BitmapMemoryCache.put(key, bmp)
                return@withContext bmp
            }
        }
    } catch (_: Exception) {}
    null
}

private fun decodeSampledBytes(bytes: ByteArray, maxW: Int): Bitmap? {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    val sample = (opts.outWidth / maxW.coerceAtLeast(1)).coerceAtLeast(1)
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
}

private fun decodeSampledFile(file: File, maxW: Int): Bitmap? {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, opts)
    val sample = (opts.outWidth / maxW.coerceAtLeast(1)).coerceAtLeast(1)
    return BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
}

// ==================== ANILIST API ====================
object AniListApi {
    private fun queryGraphQL(token: String, query: String, variables: JSONObject?): JSONObject {
        val payload = JSONObject().put("query", query)
        if (variables != null) payload.put("variables", variables)
        val conn = (URL("https://graphql.anilist.co").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 8000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
            if (token.isNotBlank()) setRequestProperty("Authorization", "Bearer $token")
        }
        conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
        val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        val body = stream?.bufferedReader()?.use { it.readText() } ?: "{}"
        return JSONObject(body)
    }

    suspend fun getViewerName(token: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val resp = queryGraphQL(token, "query { Viewer { id name } }", null)
            val name = resp.optJSONObject("data")?.optJSONObject("Viewer")?.optString("name", "") ?: ""
            if (name.isBlank()) Result.failure(Exception("الرمز غير صالح أو منتهي"))
            else Result.success(name)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun syncChapter(token: String, seriesName: String, webUrl: String, chapterNum: Int): Result<Int> = withContext(Dispatchers.IO) {
        try {
            var mediaId = Regex("""anilist\.co/manga/(\d+)""", RegexOption.IGNORE_CASE)
                .find(webUrl)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            if (mediaId <= 0) {
                val findResp = queryGraphQL(
                    token,
                    "query (\$s: String) { Media(search: \$s, type: MANGA) { id } }",
                    JSONObject().put("s", seriesName)
                )
                mediaId = findResp.optJSONObject("data")?.optJSONObject("Media")?.optInt("id", 0) ?: 0
            }
            if (mediaId <= 0) return@withContext Result.failure(Exception("لم يتم العثور على العمل في AniList"))
            val mut = "mutation (\$m: Int, \$p: Int, \$st: MediaListStatus) { SaveMediaListEntry(mediaId: \$m, progress: \$p, status: \$st) { id progress } }"
            val vars = JSONObject().put("m", mediaId).put("p", chapterNum.coerceAtLeast(1)).put("st", "CURRENT")
            val r = queryGraphQL(token, mut, vars)
            val saved = r.optJSONObject("data")?.optJSONObject("SaveMediaListEntry")?.optInt("progress", -1) ?: -1
            if (saved < 0) Result.failure(Exception("تعذر تحديث التقدم"))
            else Result.success(saved)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

// ==================== NATIVE DOCUMENT ENGINE (PDF + CBZ/ZIP/EPUB + DIR) ====================
class NativeDocEngine(private val context: Context) {
    private val lock = Any()
    private var pdfPfd: ParcelFileDescriptor? = null
    private var pdfRenderer: PdfRenderer? = null
    private var zipFile: ZipFile? = null
    private var zipEntries: List<String> = emptyList()
    private var dirFiles: List<File> = emptyList()
    private var currentKey: String = ""
    var pageCount: Int = 0
        private set

    fun open(doc: ActiveDoc): Boolean {
        synchronized(lock) {
            close()
            currentKey = doc.uri
            return try {
                if (!doc.isManhwa) {
                    val file = File(doc.path)
                    if (!file.exists()) return false
                    val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                    val r = PdfRenderer(pfd)
                    pdfPfd = pfd
                    pdfRenderer = r
                    pageCount = r.pageCount
                    pageCount > 0
                } else if (doc.isDir) {
                    val dir = File(doc.path)
                    val imgs = (dir.listFiles() ?: emptyArray())
                        .filter { it.isFile && isImageEntry(it.name) && !it.name.startsWith("cover.", true) }
                        .sortedWith { a, b -> naturalCompare(a.name, b.name) }
                    dirFiles = imgs
                    pageCount = imgs.size
                    pageCount > 0
                } else {
                    val file = File(doc.path)
                    if (!file.exists()) return false
                    val zf = ZipFile(file)
                    val entries = zf.entries().asSequence()
                        .filter { !it.isDirectory && isImageEntry(it.name) }
                        .map { it.name }.toList()
                        .sortedWith { a, b -> naturalCompare(a, b) }
                    zipFile = zf
                    zipEntries = entries
                    pageCount = entries.size
                    pageCount > 0
                }
            } catch (_: Exception) {
                close()
                false
            }
        }
    }

    fun renderPage(index: Int, targetWidth: Int): Bitmap? {
        val cacheKey = "${currentKey}_p$index"
        BitmapMemoryCache.get(cacheKey)?.let { return it }
        synchronized(lock) {
            if (index < 0 || index >= pageCount) return null
            val bmp: Bitmap? = try {
                when {
                    pdfRenderer != null -> {
                        pdfRenderer!!.openPage(index).use { page ->
                            val w = targetWidth.coerceIn(720, 1440)
                            val h = (page.height * (w.toFloat() / page.width.coerceAtLeast(1))).toInt().coerceAtLeast(200)
                            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            val c = Canvas(out)
                            c.drawColor(AndroidColor.WHITE)
                            page.render(out, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            out
                        }
                    }
                    dirFiles.isNotEmpty() -> {
                        decodeSampledFile(dirFiles[index], targetWidth.coerceIn(720, 1440))
                    }
                    zipFile != null -> {
                        val entry = zipFile!!.getEntry(zipEntries[index]) ?: return null
                        val bytes = zipFile!!.getInputStream(entry).use { it.readBytes() }
                        decodeSampledBytes(bytes, targetWidth.coerceIn(720, 1440))
                    }
                    else -> null
                }
            } catch (_: Exception) { null }
            if (bmp != null) BitmapMemoryCache.put(cacheKey, bmp)
            return bmp
        }
    }

    fun close() {
        synchronized(lock) {
            try { pdfRenderer?.close() } catch (_: Exception) {}
            try { pdfPfd?.close() } catch (_: Exception) {}
            try { zipFile?.close() } catch (_: Exception) {}
            pdfRenderer = null
            pdfPfd = null
            zipFile = null
            zipEntries = emptyList()
            dirFiles = emptyList()
            pageCount = 0
        }
    }
}

// ==================== MAIN ACTIVITY ====================
class MainActivity : ComponentActivity() {
    private var externalOpenUri by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, true)
        window.statusBarColor = AndroidColor.parseColor("#141418")
        window.navigationBarColor = AndroidColor.parseColor("#1B1C22")

        handleIncomingIntent(intent)

        setContent {
            MaterialTheme(colorScheme = RipAColorScheme) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    RipANativeApp(
                        activity = this,
                        incomingUri = externalOpenUri,
                        onIncomingUriConsumed = { externalOpenUri = null }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW && intent.data != null) {
            externalOpenUri = intent.data
        }
    }

    fun setImmersiveFullscreen(enable: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val ctrl = window.insetsController
            if (enable) {
                ctrl?.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                ctrl?.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                ctrl?.show(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = if (enable) {
                (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
            } else {
                View.SYSTEM_UI_FLAG_VISIBLE
            }
        }
        if (enable) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}

// ==================== ROOT COMPOSABLE ====================
@Composable
fun RipANativeApp(
    activity: MainActivity,
    incomingUri: Uri?,
    onIncomingUriConsumed: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { RipAStore(context) }
    val engine = remember { NativeDocEngine(context) }

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = PDF, 1 = Manhwa, 2 = Settings
    var hasPerm by remember { mutableStateOf(hasAllFilesAccess(context)) }
    var pdfBooks by remember { mutableStateOf<List<PdfBook>>(emptyList()) }
    var manhwaList by remember { mutableStateOf<List<ManhwaSeries>>(emptyList()) }
    var isScanning by remember { mutableStateOf(false) }
    var stateVersion by remember { mutableIntStateOf(0) }

    var selectedSeries by remember { mutableStateOf<ManhwaSeries?>(null) }
    var activeDoc by remember { mutableStateOf<ActiveDoc?>(null) }
    var activeSeriesChapters by remember { mutableStateOf<List<ManhwaChapter>>(emptyList()) }

    fun refreshAll() {
        hasPerm = hasAllFilesAccess(context)
        if (!hasPerm) return
        scope.launch {
            isScanning = true
            pdfBooks = scanAllPdfBooks()
            manhwaList = scanAllManhwaSeries()
            isScanning = false
        }
    }

    // Copy content:// URI to cache file so PdfRenderer / ZipFile can open it cleanly
    fun openExternalUri(uri: Uri) {
        scope.launch(Dispatchers.IO) {
            var name = "document.pdf"
            try {
                context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && c.moveToFirst()) name = c.getString(idx) ?: name
                }
            } catch (_: Exception) {}
            val isManhwa = name.endsWith(".cbz", true) || name.endsWith(".zip", true) || name.endsWith(".epub", true)
            val ext = if (isManhwa) ".cbz" else ".pdf"
            val dst = File(context.cacheDir, "picked_${md5Hex(uri.toString())}$ext")
            try {
                context.contentResolver.openInputStream(uri)?.use { ins ->
                    FileOutputStream(dst).use { outs -> ins.copyTo(outs) }
                }
                withContext(Dispatchers.Main) {
                    activeSeriesChapters = emptyList()
                    activeDoc = ActiveDoc(
                        isManhwa = isManhwa,
                        uri = uri.toString(),
                        path = dst.absolutePath,
                        isDir = false,
                        title = name.substringBeforeLast('.')
                    )
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, "تعذر فتح الملف المحدد", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) openExternalUri(uri)
    }

    LaunchedEffect(incomingUri) {
        if (incomingUri != null) {
            openExternalUri(incomingUri)
            onIncomingUriConsumed()
        }
    }

    LaunchedEffect(Unit) {
        refreshAll()
    }

    DisposableEffect(Unit) {
        onDispose { engine.close() }
    }

    // Active Fullscreen Reader takes over entire screen
    if (activeDoc != null) {
        val doc = activeDoc!!
        ReaderScreen(
            activity = activity,
            doc = doc,
            engine = engine,
            store = store,
            seriesChapters = activeSeriesChapters,
            onClose = {
                activity.setImmersiveFullscreen(false)
                engine.close()
                activeDoc = null
                stateVersion++
            },
            onOpenNextChapter = { nextCh ->
                activeDoc = ActiveDoc(
                    isManhwa = true,
                    uri = nextCh.uri,
                    path = nextCh.path,
                    isDir = nextCh.isDir,
                    title = nextCh.title,
                    seriesName = nextCh.seriesName,
                    chapterNum = nextCh.chapterNum,
                    webUrl = selectedSeries?.web ?: doc.webUrl
                )
            },
            onProgressUpdated = { stateVersion++ }
        )
        return
    }

    // Series Detail Screen (Mihon Style)
    if (selectedSeries != null) {
        val ser = selectedSeries!!
        BackHandler { selectedSeries = null }
        SeriesDetailScreen(
            series = ser,
            store = store,
            stateVersion = stateVersion,
            onBack = { selectedSeries = null },
            onOpenChapter = { ch ->
                activeSeriesChapters = ser.chapters
                activeDoc = ActiveDoc(
                    isManhwa = true,
                    uri = ch.uri,
                    path = ch.path,
                    isDir = ch.isDir,
                    title = ch.title,
                    seriesName = ser.series,
                    chapterNum = ch.chapterNum,
                    webUrl = ser.web
                )
            },
            onStateChanged = { stateVersion++ }
        )
        return
    }

    // Main 3-Tab Shell (Docked Material 3 NavigationBar matching the mockup!)
    Scaffold(
        containerColor = ObsidianBg,
        bottomBar = {
            NavigationBar(
                containerColor = ObsidianSurface,
                tonalElevation = 0.dp
            ) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Rounded.MenuBook, contentDescription = "المكتبة") },
                    label = { Text("المكتبة", fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = SoftBlue,
                        selectedTextColor = SoftBlue,
                        indicatorColor = BlueTonal,
                        unselectedIconColor = TextSecondary,
                        unselectedTextColor = TextSecondary
                    )
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Rounded.CollectionsBookmark, contentDescription = "مانهوا") },
                    label = { Text("مانهوا", fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = SoftBlue,
                        selectedTextColor = SoftBlue,
                        indicatorColor = BlueTonal,
                        unselectedIconColor = TextSecondary,
                        unselectedTextColor = TextSecondary
                    )
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Rounded.Settings, contentDescription = "الإعدادات") },
                    label = { Text("الإعدادات", fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = SoftBlue,
                        selectedTextColor = SoftBlue,
                        indicatorColor = BlueTonal,
                        unselectedIconColor = TextSecondary,
                        unselectedTextColor = TextSecondary
                    )
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(ObsidianBg)
        ) {
            when (selectedTab) {
                0 -> PdfLibraryScreen(
                    books = pdfBooks,
                    store = store,
                    hasPerm = hasPerm,
                    isScanning = isScanning,
                    stateVersion = stateVersion,
                    onRequestPerm = { requestStorageAccess(activity) },
                    onRefresh = { refreshAll() },
                    onPickFile = { filePicker.launch(arrayOf("application/pdf", "application/zip", "application/octet-stream", "*/*")) },
                    onOpenBook = { book ->
                        activeSeriesChapters = emptyList()
                        activeDoc = ActiveDoc(
                            isManhwa = false,
                            uri = book.uri,
                            path = book.path,
                            isDir = false,
                            title = book.name
                        )
                    },
                    onStateChanged = { stateVersion++ }
                )

                1 -> ManhwaLibraryScreen(
                    seriesList = manhwaList,
                    store = store,
                    hasPerm = hasPerm,
                    isScanning = isScanning,
                    stateVersion = stateVersion,
                    onRequestPerm = { requestStorageAccess(activity) },
                    onRefresh = { refreshAll() },
                    onOpenSeries = { selectedSeries = it }
                )

                2 -> SettingsScreen(
                    store = store,
                    hasPerm = hasPerm,
                    onRequestPerm = { requestStorageAccess(activity) },
                    onClearCache = {
                        BitmapMemoryCache.clear()
                        File(context.cacheDir, "covers").deleteRecursively()
                        File(context.cacheDir, "pdf_thumbs").deleteRecursively()
                        Toast.makeText(context, "تم مسح ذاكرة التخزين المؤقت", Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }
    }
}

private fun requestStorageAccess(activity: Activity) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        try {
            val i = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${activity.packageName}"))
            activity.startActivity(i)
        } catch (_: Exception) {
            activity.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
        }
    } else {
        ActivityCompat.requestPermissions(activity, arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), 1001)
    }
}

// ==================== SCREEN 1: PDF LIBRARY (READERA STYLE) ====================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfLibraryScreen(
    books: List<PdfBook>,
    store: RipAStore,
    hasPerm: Boolean,
    isScanning: Boolean,
    stateVersion: Int,
    onRequestPerm: () -> Unit,
    onRefresh: () -> Unit,
    onPickFile: () -> Unit,
    onOpenBook: (PdfBook) -> Unit,
    onStateChanged: () -> Unit
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var activeShelf by remember { mutableIntStateOf(0) } // 0 All, 1 Reading, 2 ToRead, 3 Fav, 4 Done
    var menuBook by remember { mutableStateOf<PdfBook?>(null) }

    val shelves = listOf("الكل", "أقرأ الآن", "للقراءة لاحقًا", "المفضلة", "تم قراءته")

    val filtered = remember(books, searchQuery, activeShelf, stateVersion) {
        books.filter { b ->
            val matchQ = searchQuery.isBlank() || b.name.contains(searchQuery, true) || b.folder.contains(searchQuery, true)
            if (!matchQ) return@filter false
            val (pg, _) = store.getProgress(b.uri)
            val done = store.isCompleted(b.uri)
            when (activeShelf) {
                1 -> pg > 0 && !done
                2 -> store.isToRead(b.uri)
                3 -> store.isFavorite(b.uri)
                4 -> done
                else -> true
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Clean Flat Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("RIP_A", fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(onClick = onPickFile) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = "فتح ملف", tint = TextSecondary)
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "تحديث", tint = TextSecondary)
                }
            }
        }

        // Rounded Search Pill
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("ابحث في الكتب أو المجلدات...", fontSize = 13.sp, color = TextSecondary) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp)) },
            singleLine = true,
            shape = RoundedCornerShape(999.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = ObsidianSurface,
                unfocusedContainerColor = ObsidianSurface,
                focusedBorderColor = Color.Transparent,
                unfocusedBorderColor = Color.Transparent,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(48.dp)
        )

        Spacer(Modifier.height(10.dp))

        // Borderless ReadEra Shelf Tabs with Blue Underline Indicator
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            items(shelves.indices.toList()) { idx ->
                val selected = activeShelf == idx
                Column(
                    modifier = Modifier.clickable { activeShelf = idx },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = shelves[idx],
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) SoftBlue else TextSecondary,
                        modifier = Modifier.padding(vertical = 6.dp)
                    )
                    Box(
                        modifier = Modifier
                            .height(2.5.dp)
                            .width(28.dp)
                            .background(if (selected) ElectricBlue else Color.Transparent, RoundedCornerShape(99.dp))
                    )
                }
            }
        }

        HorizontalDivider(color = DividerSubtle)

        if (!hasPerm) {
            PermissionBanner(onRequestPerm = onRequestPerm)
        } else if (isScanning && books.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = ElectricBlue, strokeWidth = 2.5.dp)
            }
        } else if (filtered.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("لا توجد ملفات PDF في هذا الرف", color = TextSecondary, fontSize = 14.sp)
                    Spacer(Modifier.height(12.dp))
                    TextButton(onClick = onPickFile) {
                        Text("فتح ملف PDF من الجهاز", color = SoftBlue, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            // 3-Column ReadEra Book Cover Grid (Exact Mockup Layout!)
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filtered, key = { it.uri }) { book ->
                    val (pg, total) = store.getProgress(book.uri)
                    val done = store.isCompleted(book.uri)
                    val pct = when {
                        done -> 100
                        total > 0 -> ((pg * 100) / total).coerceIn(0, 100)
                        else -> 0
                    }
                    PdfBookCard(
                        book = book,
                        pct = pct,
                        onClick = { onOpenBook(book) },
                        onMenuClick = { menuBook = book }
                    )
                }
            }
        }
    }

    // Book Action Bottom Sheet
    if (menuBook != null) {
        val b = menuBook!!
        ModalBottomSheet(
            onDismissRequest = { menuBook = null },
            containerColor = ObsidianSurface
        ) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                Text(b.name, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary, maxLines = 2)
                Text("${b.folder} · ${formatFileSize(b.size)}", fontSize = 12.sp, color = TextSecondary)
                Spacer(Modifier.height(14.dp))
                SheetActionRow(
                    icon = Icons.Rounded.BookmarkBorder,
                    label = if (store.isToRead(b.uri)) "إزالة من للقراءة لاحقًا" else "إضافة إلى للقراءة لاحقًا",
                    onClick = {
                        store.setToRead(b.uri, !store.isToRead(b.uri))
                        onStateChanged()
                        menuBook = null
                    }
                )
                SheetActionRow(
                    icon = Icons.Rounded.FavoriteBorder,
                    label = if (store.isFavorite(b.uri)) "إزالة من المفضلة" else "إضافة إلى المفضلة",
                    onClick = {
                        store.setFavorite(b.uri, !store.isFavorite(b.uri))
                        onStateChanged()
                        menuBook = null
                    }
                )
                SheetActionRow(
                    icon = Icons.Rounded.CheckCircleOutline,
                    label = if (store.isCompleted(b.uri)) "تعليم كغير مكتمل" else "تعليم كمقروء بالكامل",
                    onClick = {
                        store.setCompleted(b.uri, !store.isCompleted(b.uri))
                        onStateChanged()
                        menuBook = null
                    }
                )
                Spacer(Modifier.height(22.dp))
            }
        }
    }
}

@Composable
private fun PdfBookCard(
    book: PdfBook,
    pct: Int,
    onClick: () -> Unit,
    onMenuClick: () -> Unit
) {
    val context = LocalContext.current
    var thumb by remember(book.path) { mutableStateOf<Bitmap?>(BitmapMemoryCache.get("pdfthumb_${book.path}")) }

    LaunchedEffect(book.path) {
        if (thumb == null) {
            thumb = loadPdfThumbBitmap(context, book.path)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.70f)
                .clip(RoundedCornerShape(8.dp))
                .background(ObsidianSurfaceHigh)
        ) {
            if (thumb != null) {
                Image(
                    bitmap = thumb!!.asImageBitmap(),
                    contentDescription = book.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(listOf(Color(0xFF1E3A8A), Color(0xFF172554))))
                        .padding(8.dp)
                ) {
                    Text("PDF", fontSize = 10.sp, fontWeight = FontWeight.Black, color = SoftBlue)
                    Text(
                        text = book.name,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.BottomStart)
                    )
                }
            }

            // Subtle More Icon in top corner
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color(0x88000000))
                    .clickable(onClick = onMenuClick),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "خيارات", tint = Color.White, modifier = Modifier.size(14.dp))
            }
        }

        Spacer(Modifier.height(6.dp))

        // Thin ReadEra Progress Bar + Percentage
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(3.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(ObsidianSurfaceHigh)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(pct / 100f)
                        .fillMaxHeight()
                        .background(if (pct >= 100) SuccessGreen else ElectricBlue)
                )
            }
            Text("$pct%", fontSize = 10.sp, color = TextSecondary, fontWeight = FontWeight.SemiBold)
        }

        Spacer(Modifier.height(3.dp))
        Text(
            text = book.name,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 15.sp
        )
        Text(
            text = book.folder,
            fontSize = 10.sp,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// ==================== SCREEN 2: MANHWA LIBRARY (MIHON STYLE) ====================
@Composable
fun ManhwaLibraryScreen(
    seriesList: List<ManhwaSeries>,
    store: RipAStore,
    hasPerm: Boolean,
    isScanning: Boolean,
    stateVersion: Int,
    onRequestPerm: () -> Unit,
    onRefresh: () -> Unit,
    onOpenSeries: (ManhwaSeries) -> Unit
) {
    var searchOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var filterIdx by remember { mutableIntStateOf(0) } // 0 All, 1 Unread, 2 Completed
    val filters = listOf("الكل", "غير مقروء", "مكتمل")

    val filtered = remember(seriesList, query, filterIdx, stateVersion) {
        seriesList.filter { s ->
            val matchQ = query.isBlank() || s.series.contains(query, true)
            if (!matchQ) return@filter false
            val unread = s.chapters.count { !store.isCompleted(it.uri) }
            when (filterIdx) {
                1 -> unread > 0
                2 -> unread == 0 && s.chapters.isNotEmpty()
                else -> true
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Mihon Clean Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (searchOpen) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("ابحث باسم المانهوا...", fontSize = 13.sp, color = TextSecondary) },
                    singleLine = true,
                    shape = RoundedCornerShape(999.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = ObsidianSurface,
                        unfocusedContainerColor = ObsidianSurface,
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.weight(1f).height(46.dp)
                )
                IconButton(onClick = { searchOpen = false; query = "" }) {
                    Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = TextSecondary)
                }
            } else {
                Text("مانهوا", fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = { searchOpen = true }) {
                        Icon(Icons.Rounded.Search, contentDescription = "بحث", tint = TextSecondary)
                    }
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "تحديث", tint = TextSecondary)
                    }
                }
            }
        }

        // Mihon Borderless Filter Tabs
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            filters.forEachIndexed { idx, label ->
                val selected = filterIdx == idx
                Column(
                    modifier = Modifier.clickable { filterIdx = idx },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = label,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) SoftBlue else TextSecondary,
                        modifier = Modifier.padding(vertical = 6.dp)
                    )
                    Box(
                        modifier = Modifier
                            .height(2.5.dp)
                            .width(26.dp)
                            .background(if (selected) ElectricBlue else Color.Transparent, RoundedCornerShape(99.dp))
                    )
                }
            }
        }

        HorizontalDivider(color = DividerSubtle)

        if (!hasPerm) {
            PermissionBanner(onRequestPerm = onRequestPerm)
        } else if (isScanning && seriesList.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = ElectricBlue, strokeWidth = 2.5.dp)
            }
        } else if (filtered.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    "لا توجد فصول مانهوا محمّلة بعد (.cbz / .zip / مجلدات Mihon)",
                    color = TextSecondary,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            // Mihon 2-Column Full-Bleed Poster Grid (Exact Mockup!)
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filtered, key = { it.series }) { series ->
                    val unread = series.chapters.count { !store.isCompleted(it.uri) }
                    ManhwaPosterCard(
                        series = series,
                        unreadCount = unread,
                        onClick = { onOpenSeries(series) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ManhwaPosterCard(
    series: ManhwaSeries,
    unreadCount: Int,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    var coverBmp by remember(series.series) { mutableStateOf<Bitmap?>(BitmapMemoryCache.get("cover_${series.series}")) }

    LaunchedEffect(series.series) {
        if (coverBmp == null) {
            coverBmp = loadSeriesOfficialCover(context, series)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.67f)
            .clip(RoundedCornerShape(8.dp))
            .background(ObsidianSurfaceHigh)
            .clickable(onClick = onClick)
    ) {
        if (coverBmp != null) {
            Image(
                bitmap = coverBmp!!.asImageBitmap(),
                contentDescription = series.series,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Bottom dark scrim for legible white title
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0x14000000),
                            0.55f to Color.Transparent,
                            1.0f to Color(0xE8080A0F)
                        )
                    )
                )
        )

        // Mihon Blue Unread Count Badge in Top Corner
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(7.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(if (unreadCount == 0) SuccessGreen else ElectricBlue)
                .padding(horizontal = 7.dp, vertical = 2.dp)
        ) {
            Text(
                text = if (unreadCount == 0) "مكتمل" else unreadCount.toString(),
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }

        // Series Title at bottom
        Text(
            text = series.series,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 16.sp,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 9.dp, vertical = 8.dp)
        )
    }
}

// ==================== SCREEN 3: SERIES DETAILS (MIHON STYLE) ====================
@Composable
fun SeriesDetailScreen(
    series: ManhwaSeries,
    store: RipAStore,
    stateVersion: Int,
    onBack: () -> Unit,
    onOpenChapter: (ManhwaChapter) -> Unit,
    onStateChanged: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var coverBmp by remember(series.series) { mutableStateOf<Bitmap?>(BitmapMemoryCache.get("cover_${series.series}")) }
    var sortAsc by remember { mutableStateOf(false) }
    var showOnlyUnread by remember { mutableStateOf(false) }

    LaunchedEffect(series.series) {
        if (coverBmp == null) coverBmp = loadSeriesOfficialCover(context, series)
    }

    val chapters = remember(series.chapters, sortAsc, showOnlyUnread, stateVersion) {
        val base = if (showOnlyUnread) series.chapters.filter { !store.isCompleted(it.uri) } else series.chapters
        if (sortAsc) base else base.reversed()
    }

    val nextChapterToRead = remember(series.chapters, stateVersion) {
        series.chapters.firstOrNull { !store.isCompleted(it.uri) } ?: series.chapters.lastOrNull()
    }

    val aniUser = store.getAniListUser()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
    ) {
        // Blurred Hero Header (Exact Mockup!)
        item {
            Box(modifier = Modifier.fillMaxWidth()) {
                if (coverBmp != null) {
                    Image(
                        bitmap = coverBmp!!.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .matchParentSize()
                            .blur(20.dp)
                            .alpha(0.32f)
                    )
                }
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0x55141418), ObsidianBg)
                            )
                        )
                )

                Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                    // Top Nav Row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "رجوع", tint = TextPrimary)
                        }
                        Row {
                            IconButton(onClick = { sortAsc = !sortAsc }) {
                                Icon(Icons.Rounded.SwapVert, contentDescription = "ترتيب", tint = TextPrimary)
                            }
                            IconButton(onClick = { showOnlyUnread = !showOnlyUnread }) {
                                Icon(
                                    Icons.Rounded.FilterList,
                                    contentDescription = "تصفية",
                                    tint = if (showOnlyUnread) ElectricBlue else TextPrimary
                                )
                            }
                        }
                    }

                    // Poster + Metadata Row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(106.dp)
                                .height(154.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(ObsidianSurfaceHigh)
                        ) {
                            if (coverBmp != null) {
                                Image(
                                    bitmap = coverBmp!!.asImageBitmap(),
                                    contentDescription = series.series,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = series.series,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                lineHeight = 23.sp
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = listOfNotNull(
                                    series.status.takeIf { it.isNotBlank() },
                                    "${series.chapters.size} فصل",
                                    series.source.takeIf { it.isNotBlank() }
                                ).joinToString(" · "),
                                fontSize = 12.sp,
                                color = TextSecondary
                            )
                            if (series.genre.isNotBlank()) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = series.genre,
                                    fontSize = 11.sp,
                                    color = SoftBlue,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    // Primary Blue Continue Reading Pill + Tonal AniList Sync Pill (Exact Mockup!)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { nextChapterToRead?.let(onOpenChapter) },
                            enabled = nextChapterToRead != null,
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = Color.White),
                            modifier = Modifier.fillMaxWidth().height(44.dp)
                        ) {
                            Text(
                                text = nextChapterToRead?.let { "متابعة القراءة · ${it.title}" } ?: "لا توجد فصول",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp
                            )
                        }

                        FilledTonalButton(
                            onClick = {
                                val tok = store.getAniListToken()
                                if (tok.isBlank()) {
                                    Toast.makeText(context, "اربط حساب AniList من الإعدادات أولاً", Toast.LENGTH_SHORT).show()
                                } else {
                                    val maxRead = series.chapters.filter { store.isCompleted(it.uri) }
                                        .maxOfOrNull { it.chapterNum.toInt() } ?: 1
                                    scope.launch {
                                        val r = AniListApi.syncChapter(tok, series.series, series.web, maxRead)
                                        r.onSuccess { p ->
                                            Toast.makeText(context, "تم تحديث AniList إلى الفصل $p", Toast.LENGTH_SHORT).show()
                                        }.onFailure { e ->
                                            Toast.makeText(context, e.message ?: "تعذر المزامنة", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            },
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = ObsidianSurfaceHigh,
                                contentColor = TextPrimary
                            ),
                            modifier = Modifier.fillMaxWidth().height(40.dp)
                        ) {
                            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (aniUser.isNotBlank()) "مزامنة مع AniList ($aniUser)" else "مزامنة مع AniList",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // Chapters Count Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("الفصول (${chapters.size})", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
                val readCount = series.chapters.count { store.isCompleted(it.uri) }
                Text("مقروء $readCount / ${series.chapters.size}", fontSize = 12.sp, color = TextSecondary)
            }
            HorizontalDivider(color = DividerSubtle)
        }

        // Flat Hairline-Divided Mihon Chapter List
        items(chapters, key = { it.uri }) { ch ->
            val isRead = store.isCompleted(ch.uri)
            val (pg, total) = store.getProgress(ch.uri)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenChapter(ch) }
                    .padding(horizontal = 16.dp, vertical = 13.dp)
                    .alpha(if (isRead) 0.45f else 1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = ch.title,
                        fontSize = 14.sp,
                        fontWeight = if (isRead) FontWeight.Normal else FontWeight.SemiBold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = when {
                            isRead -> "مقروء · ${ch.pages} صفحة"
                            pg > 1 -> "صفحة $pg من ${if (total > 0) total else ch.pages}"
                            else -> "${ch.pages} صفحة · ${formatFileSize(ch.size)}"
                        },
                        fontSize = 11.5.sp,
                        color = if (!isRead && pg > 1) SoftBlue else TextSecondary
                    )
                }

                IconButton(
                    onClick = {
                        store.setCompleted(ch.uri, !isRead)
                        onStateChanged()
                    },
                    modifier = Modifier.size(32.dp)
                ) {
                    if (isRead) {
                        Icon(Icons.Rounded.Check, contentDescription = "مقروء", tint = TextSecondary, modifier = Modifier.size(18.dp))
                    } else {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(ElectricBlue)
                        )
                    }
                }
            }
            HorizontalDivider(color = DividerSubtle)
        }

        item { Spacer(Modifier.height(28.dp)) }
    }
}

// ==================== SCREEN 4: IMMERSIVE READER (PDF + MANHWA) ====================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    activity: MainActivity,
    doc: ActiveDoc,
    engine: NativeDocEngine,
    store: RipAStore,
    seriesChapters: List<ManhwaChapter>,
    onClose: () -> Unit,
    onOpenNextChapter: (ManhwaChapter) -> Unit,
    onProgressUpdated: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var totalPages by remember(doc.uri) { mutableIntStateOf(0) }
    var isLoaded by remember(doc.uri) { mutableStateOf(false) }
    var loadError by remember(doc.uri) { mutableStateOf(false) }

    var showOverlay by remember { mutableStateOf(true) }
    var showOptionsSheet by remember { mutableStateOf(false) }
    var pdfColorMode by remember { mutableStateOf(store.getPdfColorMode()) }
    var autoScrollOn by remember { mutableStateOf(false) }
    var zoomScale by remember(doc.uri) { mutableFloatStateOf(1f) }
    var autoNextTriggered by remember(doc.uri) { mutableStateOf(false) }

    val nextChapter = remember(doc.uri, seriesChapters) {
        val idx = seriesChapters.indexOfFirst { it.uri == doc.uri }
        if (idx >= 0 && idx + 1 < seriesChapters.size) seriesChapters[idx + 1] else null
    }

    BackHandler {
        if (!showOverlay) {
            showOverlay = true
            activity.setImmersiveFullscreen(false)
        } else {
            onClose()
        }
    }

    LaunchedEffect(doc.uri) {
        isLoaded = false
        loadError = false
        autoNextTriggered = false
        val ok = withContext(Dispatchers.IO) { engine.open(doc) }
        if (ok) {
            totalPages = engine.pageCount
            isLoaded = true
            val (savedPage, _) = store.getProgress(doc.uri)
            if (savedPage in 2..totalPages) {
                listState.scrollToItem(savedPage - 1)
            } else {
                listState.scrollToItem(0)
            }
        } else {
            loadError = true
        }
    }

    LaunchedEffect(showOverlay) {
        activity.setImmersiveFullscreen(!showOverlay)
    }

    // Auto-scroll loop when enabled
    LaunchedEffect(autoScrollOn) {
        while (autoScrollOn) {
            listState.dispatchRawDelta(5f)
            delay(18)
        }
    }

    val currentPage by remember {
        derivedStateOf {
            (listState.firstVisibleItemIndex + 1).coerceIn(1, totalPages.coerceAtLeast(1))
        }
    }

    // Track progress & strict bottom-scroll completion + automatic next chapter flow!
    val reachedEnd by remember {
        derivedStateOf {
            totalPages > 0 && !listState.canScrollForward && listState.firstVisibleItemIndex >= (totalPages - 2).coerceAtLeast(0)
        }
    }

    LaunchedEffect(currentPage, totalPages) {
        if (totalPages > 0) {
            store.setProgress(doc.uri, currentPage, totalPages)
            onProgressUpdated()
        }
    }

    LaunchedEffect(reachedEnd, doc.uri) {
        if (reachedEnd && isLoaded && !autoNextTriggered) {
            autoNextTriggered = true
            store.setCompleted(doc.uri, true)
            store.setProgress(doc.uri, totalPages, totalPages)
            onProgressUpdated()

            if (doc.isManhwa) {
                val tok = store.getAniListToken()
                if (tok.isNotBlank() && store.isAutoSyncAniList() && doc.chapterNum > 0) {
                    scope.launch { AniListApi.syncChapter(tok, doc.seriesName, doc.webUrl, doc.chapterNum.toInt()) }
                }
                if (nextChapter != null) {
                    Toast.makeText(context, "تم إنهاء ${doc.title} — الانتقال إلى ${nextChapter.title}", Toast.LENGTH_SHORT).show()
                    delay(950)
                    onOpenNextChapter(nextChapter)
                } else {
                    Toast.makeText(context, "تم إنهاء ${doc.title} بالكامل", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val pdfColorFilter = remember(doc.isManhwa, pdfColorMode) {
        if (doc.isManhwa) null
        else when (pdfColorMode) {
            PdfColorMode.DAY -> null
            PdfColorMode.SEPIA -> ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        0.96f, 0f, 0f, 0f, 0f,
                        0f, 0.90f, 0f, 0f, 0f,
                        0f, 0f, 0.78f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
            PdfColorMode.NIGHT -> ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        -1f, 0f, 0f, 0f, 240f,
                        0f, -1f, 0f, 0f, 240f,
                        0f, 0f, -1f, 0f, 240f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
            PdfColorMode.CONSOLE -> ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        -0.88f, 0f, 0f, 0f, 224f,
                        0f, -0.88f, 0f, 0f, 228f,
                        0f, 0f, -0.85f, 0f, 236f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (doc.isManhwa) Color.Black else ObsidianBg)
            .pointerInput(doc.uri) {
                detectTapGestures(
                    onTap = {
                        if (autoScrollOn) {
                            autoScrollOn = false
                        } else {
                            showOverlay = !showOverlay
                        }
                    },
                    onDoubleTap = {
                        zoomScale = if (zoomScale > 1.1f) 1f else 1.8f
                    }
                )
            }
    ) {
        if (loadError) {
            Column(
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("تعذر فتح هذا الملف", color = TextPrimary, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                TextButton(onClick = onClose) { Text("رجوع", color = SoftBlue) }
            }
        } else if (!isLoaded) {
            CircularProgressIndicator(
                color = ElectricBlue,
                strokeWidth = 2.5.dp,
                modifier = Modifier.align(Alignment.Center)
            )
        } else {
            LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(if (doc.isManhwa) 0.dp else 12.dp),
                contentPadding = PaddingValues(
                    top = if (doc.isManhwa) 0.dp else 64.dp,
                    bottom = if (doc.isManhwa) 24.dp else 80.dp,
                    start = if (doc.isManhwa) 0.dp else 10.dp,
                    end = if (doc.isManhwa) 0.dp else 10.dp
                ),
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(scaleX = zoomScale, scaleY = zoomScale)
            ) {
                items(totalPages, key = { "${doc.uri}_$it" }) { idx ->
                    ReaderPageItem(
                        docUri = doc.uri,
                        pageIndex = idx,
                        isManhwa = doc.isManhwa,
                        engine = engine,
                        colorFilter = pdfColorFilter
                    )
                }

                // End of Chapter / Book footer
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp, horizontal = 20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = if (doc.isManhwa && nextChapter != null) {
                                    "نهاية ${doc.title} — جاري الانتقال إلى ${nextChapter.title}..."
                                } else {
                                    "نهاية ${doc.title}"
                                },
                                color = TextSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                            if (nextChapter != null) {
                                Spacer(Modifier.height(8.dp))
                                TextButton(onClick = { onOpenNextChapter(nextChapter) }) {
                                    Text("افتح ${nextChapter.title} الآن", color = SoftBlue, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Top Translucent Overlay Bar (Exact Mockup!)
        AnimatedVisibility(
            visible = showOverlay,
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xEB141418))
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "رجوع", tint = TextPrimary)
                }
                Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    Text(
                        text = doc.title,
                        color = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$currentPage / $totalPages",
                        color = TextSecondary,
                        fontSize = 11.5.sp
                    )
                }
                IconButton(onClick = { showOverlay = false }) {
                    Icon(Icons.Rounded.Fullscreen, contentDescription = "ملء الشاشة", tint = TextPrimary)
                }
                IconButton(onClick = { showOptionsSheet = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "خيارات", tint = TextPrimary)
                }
            }
        }

        // Bottom Page Scrubber Bar (Exact Mockup!)
        AnimatedVisibility(
            visible = showOverlay && totalPages > 1,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xEB141418))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("$currentPage / $totalPages", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Slider(
                    value = currentPage.toFloat(),
                    onValueChange = { v ->
                        scope.launch { listState.scrollToItem((v.toInt() - 1).coerceIn(0, totalPages - 1)) }
                    },
                    valueRange = 1f..totalPages.coerceAtLeast(2).toFloat(),
                    colors = SliderDefaults.colors(
                        thumbColor = ElectricBlue,
                        activeTrackColor = ElectricBlue,
                        inactiveTrackColor = ObsidianSurfaceHigh
                    ),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    // Reader Options Bottom Sheet
    if (showOptionsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showOptionsSheet = false },
            containerColor = ObsidianSurface
        ) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                Text(
                    text = if (doc.isManhwa) "خيارات قراءة المانهوا" else "خيارات قراءة الـ PDF",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Spacer(Modifier.height(14.dp))

                if (!doc.isManhwa) {
                    Text("وضع ألوان الصفحة (ReadEra)", fontSize = 12.sp, color = TextSecondary)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        PdfColorMode.entries.forEach { mode ->
                            val active = pdfColorMode == mode
                            FilterChip(
                                selected = active,
                                onClick = {
                                    pdfColorMode = mode
                                    store.setPdfColorMode(mode)
                                },
                                label = { Text(mode.label, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = BlueTonal,
                                    selectedLabelColor = SoftBlue
                                )
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                }

                SheetActionRow(
                    icon = Icons.Rounded.Fullscreen,
                    label = "تفعيل وضع ملء الشاشة",
                    onClick = { showOptionsSheet = false; showOverlay = false }
                )
                SheetActionRow(
                    icon = if (autoScrollOn) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    label = if (autoScrollOn) "إيقاف التمرير التلقائي" else "تشغيل التمرير التلقائي",
                    onClick = { autoScrollOn = !autoScrollOn; showOptionsSheet = false }
                )
                SheetActionRow(
                    icon = Icons.Rounded.ZoomIn,
                    label = if (zoomScale > 1.1f) "إعادة الحجم الطبيعي (100%)" else "تكبير الصفحة (180%)",
                    onClick = { zoomScale = if (zoomScale > 1.1f) 1f else 1.8f; showOptionsSheet = false }
                )
                Spacer(Modifier.height(22.dp))
            }
        }
    }
}

@Composable
private fun ReaderPageItem(
    docUri: String,
    pageIndex: Int,
    isManhwa: Boolean,
    engine: NativeDocEngine,
    colorFilter: ColorFilter?
) {
    var bmp by remember(docUri, pageIndex) { mutableStateOf<Bitmap?>(BitmapMemoryCache.get("${docUri}_p$pageIndex")) }

    LaunchedEffect(docUri, pageIndex) {
        if (bmp == null) {
            bmp = withContext(Dispatchers.IO) { engine.renderPage(pageIndex, 1080) }
        }
    }

    if (bmp != null) {
        val ratio = bmp!!.width.toFloat() / bmp!!.height.coerceAtLeast(1).toFloat()
        Image(
            bitmap = bmp!!.asImageBitmap(),
            contentDescription = "صفحة ${pageIndex + 1}",
            contentScale = ContentScale.FillWidth,
            colorFilter = colorFilter,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                .clip(if (isManhwa) RoundedCornerShape(0.dp) else RoundedCornerShape(8.dp))
        )
    } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(420.dp)
                .background(if (isManhwa) Color(0xFF0A0A0D) else ObsidianSurface),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = ElectricBlue, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
        }
    }
}

// ==================== SCREEN 5: SETTINGS & ANILIST ====================
@Composable
fun SettingsScreen(
    store: RipAStore,
    hasPerm: Boolean,
    onRequestPerm: () -> Unit,
    onClearCache: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf(store.getAniListToken()) }
    var user by remember { mutableStateOf(store.getAniListUser()) }
    var autoSync by remember { mutableStateOf(store.isAutoSyncAniList()) }
    var connecting by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Spacer(Modifier.height(10.dp))
            Text("الإعدادات", fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
        }

        // AniList Card
        item {
            Surface(
                color = ObsidianSurface,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("ربط حساب AniList", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (user.isNotBlank()) "متصل بحساب: $user" else "اربط حسابك لمزامنة فصول المانهوا تلقائيًا عند الانتهاء",
                        fontSize = 12.sp,
                        color = if (user.isNotBlank()) SuccessGreen else TextSecondary
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = token,
                        onValueChange = { token = it },
                        placeholder = { Text("الصق AniList Access Token هنا...", fontSize = 12.5.sp, color = TextSecondary) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = ObsidianSurfaceHigh,
                            unfocusedContainerColor = ObsidianSurfaceHigh,
                            focusedBorderColor = ElectricBlue,
                            unfocusedBorderColor = Color.Transparent,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                if (token.isBlank()) {
                                    Toast.makeText(context, "الصق الرمز أولاً", Toast.LENGTH_SHORT).show()
                                    return@Button
                                }
                                connecting = true
                                scope.launch {
                                    val r = AniListApi.getViewerName(token.trim())
                                    connecting = false
                                    r.onSuccess { name ->
                                        store.setAniListToken(token.trim())
                                        store.setAniListUser(name)
                                        user = name
                                        Toast.makeText(context, "تم الربط بنجاح: $name", Toast.LENGTH_SHORT).show()
                                    }.onFailure { e ->
                                        Toast.makeText(context, e.message ?: "تعذر الربط", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            enabled = !connecting,
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue)
                        ) {
                            Text(if (connecting) "جاري الربط..." else "ربط الحساب", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                        if (user.isNotBlank()) {
                            TextButton(onClick = {
                                store.setAniListToken("")
                                store.setAniListUser("")
                                token = ""
                                user = ""
                                Toast.makeText(context, "تم فصل الحساب", Toast.LENGTH_SHORT).show()
                            }) {
                                Text("فصل", color = Color(0xFFF87171))
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("مزامنة تلقائية عند إنهاء كل فصل", fontSize = 13.sp, color = TextPrimary)
                        Switch(
                            checked = autoSync,
                            onCheckedChange = { autoSync = it; store.setAutoSyncAniList(it) }
                        )
                    }
                }
            }
        }

        // Storage & Cache
        item {
            Surface(
                color = ObsidianSurface,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("التخزين والأذونات", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("إذن الوصول لكل الملفات", fontSize = 13.sp, color = TextPrimary)
                            Text(
                                if (hasPerm) "مفعّل — يقرأ PDF وفصول Mihon تلقائيًا" else "مطلوب لفحص الملفات تلقائيًا",
                                fontSize = 11.5.sp,
                                color = if (hasPerm) SuccessGreen else TextSecondary
                            )
                        }
                        TextButton(onClick = onRequestPerm) {
                            Text(if (hasPerm) "الإعدادات" else "تفعيل", color = SoftBlue, fontWeight = FontWeight.Bold)
                        }
                    }
                    HorizontalDivider(color = DividerSubtle)
                    SheetActionRow(
                        icon = Icons.Rounded.CleaningServices,
                        label = "مسح ذاكرة الأغلفة والمصغرات المؤقتة",
                        onClick = onClearCache
                    )
                }
            }
        }

        item {
            Text(
                "RIP_A v4.0 · Native Kotlin + Jetpack Compose",
                fontSize = 11.5.sp,
                color = TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
            )
        }
    }
}

// ==================== SHARED UI HELPERS ====================
@Composable
private fun PermissionBanner(onRequestPerm: () -> Unit) {
    Surface(
        color = ObsidianSurface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().padding(16.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("إذن الوصول لكل الملفات مطلوب", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
            Spacer(Modifier.height(4.dp))
            Text(
                "فعّل الإذن مرة واحدة عشان التطبيق يقرأ ملفات الـ PDF وفصول المانهوا من Mihon تلقائيًا.",
                fontSize = 12.5.sp,
                color = TextSecondary
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onRequestPerm,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue)
            ) {
                Text("منح الإذن الآن", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
            }
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = SoftBlue, modifier = Modifier.size(20.dp))
        Text(label, fontSize = 13.5.sp, color = TextPrimary, fontWeight = FontWeight.Medium)
    }
}
