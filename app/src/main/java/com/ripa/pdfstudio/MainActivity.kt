@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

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
import android.speech.tts.TextToSpeech
import android.text.Html
import android.util.LruCache
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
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
import androidx.fragment.app.FragmentActivity
import com.github.junrar.Archive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.zip.ZipFile

// ==================== THEME & DESIGN SYSTEM (AMOLED + Dark + Light + 5 Live Accents) ====================
enum class ThemeMode(val key: String, val label: String) {
    AMOLED("amoled", "أموليد"),
    DARK("dark", "داكن"),
    LIGHT("light", "فاتح");

    companion object {
        fun fromKey(k: String?): ThemeMode = entries.firstOrNull { it.key == k } ?: AMOLED
    }
}

enum class AccentPreset(val key: String, val label: String, val color: Color) {
    INDIGO("indigo", "نيلي", Color(0xFF6366F1)),
    CRIMSON("crimson", "قرمزي", Color(0xFFEF4444)),
    EMERALD("emerald", "زمردي", Color(0xFF10B981)),
    AMBER("amber", "عنبر", Color(0xFFF59E0B)),
    VIOLET("violet", "بنفسجي", Color(0xFFA855F7));

    companion object {
        fun fromKey(k: String?): AccentPreset = entries.firstOrNull { it.key == k } ?: INDIGO
    }
}

data class RipAPalette(
    val bg: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val border: Color,
    val accent: Color,
    val accentSoft: Color,
    val isLight: Boolean
)

private fun buildRipAPalette(mode: ThemeMode, accent: AccentPreset): RipAPalette {
    val a = accent.color
    val aSoft = a.copy(alpha = if (mode == ThemeMode.LIGHT) 0.14f else 0.20f)
    return when (mode) {
        ThemeMode.AMOLED -> RipAPalette(
            bg = Color(0xFF000000),
            surface = Color(0xFF0E0F13),
            surfaceHigh = Color(0xFF171921),
            textPrimary = Color(0xFFF3F4F8),
            textSecondary = Color(0xFF9399A8),
            border = Color(0x1EFFFFFF),
            accent = a,
            accentSoft = aSoft,
            isLight = false
        )
        ThemeMode.DARK -> RipAPalette(
            bg = Color(0xFF121318),
            surface = Color(0xFF1B1D25),
            surfaceHigh = Color(0xFF252834),
            textPrimary = Color(0xFFECEEF4),
            textSecondary = Color(0xFF98A0B3),
            border = Color(0x1AFFFFFF),
            accent = a,
            accentSoft = aSoft,
            isLight = false
        )
        ThemeMode.LIGHT -> RipAPalette(
            bg = Color(0xFFF5F6FA),
            surface = Color(0xFFFFFFFF),
            surfaceHigh = Color(0xFFEBEFF7),
            textPrimary = Color(0xFF12141A),
            textSecondary = Color(0xFF5D6577),
            border = Color(0x1A000000),
            accent = a,
            accentSoft = aSoft,
            isLight = true
        )
    }
}

private fun buildRipAColorScheme(p: RipAPalette): ColorScheme {
    return if (p.isLight) {
        lightColorScheme(
            primary = p.accent,
            onPrimary = Color.White,
            primaryContainer = p.accentSoft,
            onPrimaryContainer = p.accent,
            secondary = p.accent,
            background = p.bg,
            onBackground = p.textPrimary,
            surface = p.surface,
            onSurface = p.textPrimary,
            surfaceVariant = p.surfaceHigh,
            onSurfaceVariant = p.textSecondary,
            outline = p.border
        )
    } else {
        darkColorScheme(
            primary = p.accent,
            onPrimary = Color.White,
            primaryContainer = p.accentSoft,
            onPrimaryContainer = p.accent,
            secondary = p.accent,
            background = p.bg,
            onBackground = p.textPrimary,
            surface = p.surface,
            onSurface = p.textPrimary,
            surfaceVariant = p.surfaceHigh,
            onSurfaceVariant = p.textSecondary,
            outline = p.border
        )
    }
}

// ==================== DATA MODELS ====================
data class DocBook(
    val uri: String,
    val path: String,
    val name: String,
    val ext: String,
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
    val ext: String,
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
    val ext: String = "PDF",
    val seriesName: String = "",
    val chapterNum: Double = 0.0,
    val webUrl: String = ""
)

data class BookmarkItem(
    val id: String,
    val uri: String,
    val path: String,
    val title: String,
    val ext: String,
    val isManhwa: Boolean,
    val isDir: Boolean,
    val page: Int,
    val note: String,
    val timestamp: Long
)

data class VocabItem(
    val id: String,
    val word: String,
    val translation: String,
    val sourceTitle: String,
    val timestamp: Long
)

data class ResumeRecord(
    val uri: String,
    val path: String,
    val title: String,
    val ext: String,
    val isManhwa: Boolean,
    val isDir: Boolean,
    val seriesName: String,
    val page: Int,
    val total: Int,
    val timestamp: Long
)

enum class ReadingColorMode(val key: String, val label: String) {
    AMOLED("amoled", "أموليد"),
    NIGHT("night", "ليلي"),
    SEPIA("sepia", "سيبيا"),
    DAY("day", "نهاري");

    companion object {
        fun fromKey(k: String?): ReadingColorMode = entries.firstOrNull { it.key == k } ?: AMOLED
    }
}

// ==================== PERSISTENT PREFERENCES & DATA STORE ====================
class RipAStore(context: Context) {
    private val prefs = context.getSharedPreferences("rip_a_v5_pro", Context.MODE_PRIVATE)

    // --- Theme & Layout ---
    var themeMode: ThemeMode
        get() = ThemeMode.fromKey(prefs.getString("theme_mode", ThemeMode.AMOLED.key))
        set(v) { prefs.edit().putString("theme_mode", v.key).apply() }

    var accentPreset: AccentPreset
        get() = AccentPreset.fromKey(prefs.getString("accent_preset", AccentPreset.INDIGO.key))
        set(v) { prefs.edit().putString("accent_preset", v.key).apply() }

    var gridColumns: Int
        get() = prefs.getInt("grid_cols", 2).coerceIn(2, 3)
        set(v) { prefs.edit().putInt("grid_cols", v.coerceIn(2, 3)).apply() }

    // --- Reader Settings ---
    var volumeKeysNav: Boolean
        get() = prefs.getBoolean("volume_keys_nav", true)
        set(v) { prefs.edit().putBoolean("volume_keys_nav", v).apply() }

    var keepScreenOn: Boolean
        get() = prefs.getBoolean("keep_screen_on", true)
        set(v) { prefs.edit().putBoolean("keep_screen_on", v).apply() }

    var autoCropMargins: Boolean
        get() = prefs.getBoolean("auto_crop_margins", false)
        set(v) { prefs.edit().putBoolean("auto_crop_margins", v).apply() }

    var eyeComfort: Boolean
        get() = prefs.getBoolean("eye_comfort", false)
        set(v) { prefs.edit().putBoolean("eye_comfort", v).apply() }

    var incognitoMode: Boolean
        get() = prefs.getBoolean("incognito_mode", false)
        set(v) { prefs.edit().putBoolean("incognito_mode", v).apply() }

    var fontSizeSp: Float
        get() = prefs.getFloat("font_size_sp", 18f).coerceIn(14f, 28f)
        set(v) { prefs.edit().putFloat("font_size_sp", v.coerceIn(14f, 28f)).apply() }

    var readerBrightness: Float
        get() = prefs.getFloat("reader_brightness", -1f)
        set(v) { prefs.edit().putFloat("reader_brightness", v).apply() }

    var readingColorMode: ReadingColorMode
        get() = ReadingColorMode.fromKey(prefs.getString("reading_color_mode", ReadingColorMode.AMOLED.key))
        set(v) { prefs.edit().putString("reading_color_mode", v.key).apply() }

    var ttsSpeed: Float
        get() = prefs.getFloat("tts_speed", 1.0f).coerceIn(1.0f, 2.0f)
        set(v) { prefs.edit().putFloat("tts_speed", v.coerceIn(1.0f, 2.0f)).apply() }

    // --- Private Vault ---
    var vaultPinHash: String
        get() = prefs.getString("vault_pin_hash", "") ?: ""
        set(v) { prefs.edit().putString("vault_pin_hash", v).apply() }

    var vaultBiometricEnabled: Boolean
        get() = prefs.getBoolean("vault_biometric", true)
        set(v) { prefs.edit().putBoolean("vault_biometric", v).apply() }

    fun hasVaultPin(): Boolean = vaultPinHash.isNotBlank()

    fun setVaultPin(pin: String) {
        vaultPinHash = sha256Hex("ripa_vault_$pin")
    }

    fun verifyVaultPin(pin: String): Boolean {
        return vaultPinHash.isNotBlank() && vaultPinHash == sha256Hex("ripa_vault_$pin")
    }

    fun getVaultHiddenKeys(): Set<String> = prefs.getStringSet("vault_hidden_keys", emptySet())?.toSet() ?: emptySet()

    fun isHiddenInVault(key: String): Boolean = getVaultHiddenKeys().contains(key)

    fun setHiddenInVault(key: String, hidden: Boolean) {
        val set = getVaultHiddenKeys().toMutableSet()
        if (hidden) set.add(key) else set.remove(key)
        prefs.edit().putStringSet("vault_hidden_keys", set).apply()
    }

    // --- Favorites ---
    fun getFavorites(): Set<String> = prefs.getStringSet("favorites_v5", emptySet())?.toSet() ?: emptySet()

    fun isFavorite(key: String): Boolean = getFavorites().contains(key)

    fun toggleFavorite(key: String): Boolean {
        val set = getFavorites().toMutableSet()
        val nowFav = if (set.contains(key)) { set.remove(key); false } else { set.add(key); true }
        prefs.edit().putStringSet("favorites_v5", set).apply()
        return nowFav
    }

    // --- Trackers (AniList, MyAnimeList, Kitsu, MangaUpdates) ---
    fun getTrackerUser(trackerId: String): String = prefs.getString("tracker_$trackerId", "") ?: ""

    fun setTrackerUser(trackerId: String, username: String) {
        prefs.edit().putString("tracker_$trackerId", username.trim()).apply()
    }

    // --- Reading Progress & Resume ---
    fun getProgress(uri: String): Pair<Int, Int> {
        val raw = prefs.getString("prog_${md5Hex(uri)}", null) ?: return 0 to 0
        val parts = raw.split("/")
        return (parts.getOrNull(0)?.toIntOrNull() ?: 0) to (parts.getOrNull(1)?.toIntOrNull() ?: 0)
    }

    fun saveProgress(doc: ActiveDoc, page: Int, total: Int) {
        if (incognitoMode || total <= 0) return
        val prev = getProgress(doc.uri)
        val safePage = page.coerceIn(1, total)
        prefs.edit().putString("prog_${md5Hex(doc.uri)}", "$safePage/$total").apply()

        // Save Quick Resume record
        val obj = JSONObject().apply {
            put("uri", doc.uri)
            put("path", doc.path)
            put("title", doc.title)
            put("ext", doc.ext)
            put("isManhwa", doc.isManhwa)
            put("isDir", doc.isDir)
            put("seriesName", doc.seriesName)
            put("page", safePage)
            put("total", total)
            put("timestamp", System.currentTimeMillis())
        }
        prefs.edit().putString("last_resume_json", obj.toString()).apply()

        // Record real daily reading activity if page advanced
        if (safePage > prev.first) {
            recordDailyPages(safePage - prev.first)
        }
    }

    fun getLastResume(): ResumeRecord? {
        val raw = prefs.getString("last_resume_json", null) ?: return null
        return try {
            val o = JSONObject(raw)
            val path = o.optString("path", "")
            if (path.isNotBlank() && !File(path).exists()) return null
            ResumeRecord(
                uri = o.optString("uri", ""),
                path = path,
                title = o.optString("title", ""),
                ext = o.optString("ext", "PDF"),
                isManhwa = o.optBoolean("isManhwa", false),
                isDir = o.optBoolean("isDir", false),
                seriesName = o.optString("seriesName", ""),
                page = o.optInt("page", 1),
                total = o.optInt("total", 1),
                timestamp = o.optLong("timestamp", 0L)
            )
        } catch (_: Exception) { null }
    }

    // --- Real Reading Stats ---
    fun recordDailyPages(delta: Int) {
        if (incognitoMode || delta <= 0) return
        val key = todayKey()
        val cur = prefs.getInt("stat_day_$key", 0)
        val total = prefs.getInt("stat_total_pages", 0)
        prefs.edit()
            .putInt("stat_day_$key", cur + delta)
            .putInt("stat_total_pages", total + delta)
            .apply()
    }

    fun getPagesForDay(dayKey: String): Int = prefs.getInt("stat_day_$dayKey", 0)

    fun getTotalPagesRead(): Int = prefs.getInt("stat_total_pages", 0)

    fun getPomodoroSessions(): Int = prefs.getInt("stat_pomodoro_sessions", 0)

    fun incrementPomodoroSessions() {
        if (incognitoMode) return
        prefs.edit().putInt("stat_pomodoro_sessions", getPomodoroSessions() + 1).apply()
    }

    fun computeStreakDays(): Int {
        val cal = Calendar.getInstance()
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        var streak = 0
        for (i in 0 until 365) {
            val k = fmt.format(cal.time)
            val pages = getPagesForDay(k)
            if (pages > 0) {
                streak++
            } else if (i > 0) {
                break
            }
            cal.add(Calendar.DAY_OF_YEAR, -1)
        }
        return streak
    }

    // --- Bookmarks ---
    fun getBookmarks(): List<BookmarkItem> {
        val raw = prefs.getString("bookmarks_json", "[]") ?: "[]"
        val out = ArrayList<BookmarkItem>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    BookmarkItem(
                        id = o.optString("id"),
                        uri = o.optString("uri"),
                        path = o.optString("path"),
                        title = o.optString("title"),
                        ext = o.optString("ext", "PDF"),
                        isManhwa = o.optBoolean("isManhwa", false),
                        isDir = o.optBoolean("isDir", false),
                        page = o.optInt("page", 1),
                        note = o.optString("note", ""),
                        timestamp = o.optLong("timestamp", 0L)
                    )
                )
            }
        } catch (_: Exception) {}
        return out.sortedByDescending { it.timestamp }
    }

    fun addBookmark(item: BookmarkItem) {
        val list = getBookmarks().filterNot { it.uri == item.uri && it.page == item.page }.toMutableList()
        list.add(0, item)
        saveBookmarks(list)
    }

    fun removeBookmark(id: String) {
        saveBookmarks(getBookmarks().filterNot { it.id == id })
    }

    private fun saveBookmarks(list: List<BookmarkItem>) {
        val arr = JSONArray()
        for (b in list) {
            arr.put(JSONObject().apply {
                put("id", b.id)
                put("uri", b.uri)
                put("path", b.path)
                put("title", b.title)
                put("ext", b.ext)
                put("isManhwa", b.isManhwa)
                put("isDir", b.isDir)
                put("page", b.page)
                put("note", b.note)
                put("timestamp", b.timestamp)
            })
        }
        prefs.edit().putString("bookmarks_json", arr.toString()).apply()
    }

    // --- Vocabulary List ---
    fun getVocabulary(): List<VocabItem> {
        val raw = prefs.getString("vocab_json", "[]") ?: "[]"
        val out = ArrayList<VocabItem>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    VocabItem(
                        id = o.optString("id"),
                        word = o.optString("word"),
                        translation = o.optString("translation"),
                        sourceTitle = o.optString("sourceTitle", ""),
                        timestamp = o.optLong("timestamp", 0L)
                    )
                )
            }
        } catch (_: Exception) {}
        return out.sortedByDescending { it.timestamp }
    }

    fun addVocabulary(word: String, translation: String, sourceTitle: String) {
        val cleanWord = word.trim()
        val cleanTrans = translation.trim()
        if (cleanWord.isBlank() || cleanTrans.isBlank()) return
        val list = getVocabulary().filterNot { it.word.equals(cleanWord, true) }.toMutableList()
        list.add(
            0,
            VocabItem(
                id = md5Hex("${cleanWord}_${System.currentTimeMillis()}"),
                word = cleanWord,
                translation = cleanTrans,
                sourceTitle = sourceTitle,
                timestamp = System.currentTimeMillis()
            )
        )
        saveVocabulary(list)
    }

    fun removeVocabulary(id: String) {
        saveVocabulary(getVocabulary().filterNot { it.id == id })
    }

    private fun saveVocabulary(list: List<VocabItem>) {
        val arr = JSONArray()
        for (v in list) {
            arr.put(JSONObject().apply {
                put("id", v.id)
                put("word", v.word)
                put("translation", v.translation)
                put("sourceTitle", v.sourceTitle)
                put("timestamp", v.timestamp)
            })
        }
        prefs.edit().putString("vocab_json", arr.toString()).apply()
    }

    // --- JSON Backup & Restore ---
    fun exportBackupJson(): String {
        val root = JSONObject()
        root.put("app", "RIP_A")
        root.put("version", "5.0")
        root.put("exportedAt", System.currentTimeMillis())
        val data = JSONObject()
        for ((k, v) in prefs.all) {
            if (k == "vault_pin_hash") continue // Do not export raw PIN hash in plain backup
            when (v) {
                is Boolean -> data.put(k, v)
                is Int -> data.put(k, v)
                is Float -> data.put(k, v.toDouble())
                is Long -> data.put(k, v)
                is String -> data.put(k, v)
                is Set<*> -> {
                    val arr = JSONArray()
                    v.forEach { if (it is String) arr.put(it) }
                    data.put("SET::$k", arr)
                }
            }
        }
        root.put("prefs", data)
        return root.toString(2)
    }

    fun importBackupJson(json: String): Boolean {
        return try {
            val root = JSONObject(json)
            val data = root.optJSONObject("prefs") ?: return false
            val ed = prefs.edit()
            val keys = data.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = data.get(k)
                if (k.startsWith("SET::") && v is JSONArray) {
                    val realKey = k.removePrefix("SET::")
                    val set = HashSet<String>()
                    for (i in 0 until v.length()) set.add(v.getString(i))
                    ed.putStringSet(realKey, set)
                } else {
                    when (v) {
                        is Boolean -> ed.putBoolean(k, v)
                        is Int -> ed.putInt(k, v)
                        is Double -> ed.putFloat(k, v.toFloat())
                        is Long -> ed.putLong(k, v)
                        is String -> ed.putString(k, v)
                    }
                }
            }
            ed.apply()
            true
        } catch (_: Exception) { false }
    }
}

// ==================== UTILITIES & BITMAP CACHE ====================
object BitmapMemoryCache {
    private val maxKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
    private val cache = object : LruCache<String, Bitmap>((maxKb / 7).coerceAtLeast(8192)) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }
    fun get(key: String): Bitmap? = cache.get(key)
    fun put(key: String, bmp: Bitmap) { cache.put(key, bmp) }
    fun clear() { cache.evictAll() }
}

private val DOC_EXTENSIONS = setOf("pdf", "epub", "docx", "txt", "rtf", "fb2", "odt", "md", "html", "htm", "mobi", "azw3")
private val COMIC_ARCHIVE_EXTENSIONS = setOf("cbz", "cbr", "cb7", "cbt", "zip", "rar", "7z", "tar")
private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "avif", "gif")

private fun fileExt(name: String): String = name.substringAfterLast('.', "").lowercase(Locale.ROOT)

private fun isImageEntry(name: String): Boolean {
    val low = name.lowercase(Locale.ROOT)
    if (low.contains("__macosx") || low.substringAfterLast('/').startsWith(".")) return false
    return fileExt(low) in IMAGE_EXTENSIONS
}

private fun isDocumentFile(name: String): Boolean = fileExt(name) in DOC_EXTENSIONS

private fun isComicArchive(name: String): Boolean = fileExt(name) in COMIC_ARCHIVE_EXTENSIONS

private fun naturalCompare(a: String, b: String): Int {
    val ra = Regex("\\d+|\\D+").findAll(a.lowercase(Locale.ROOT)).map { it.value }.toList()
    val rb = Regex("\\d+|\\D+").findAll(b.lowercase(Locale.ROOT)).map { it.value }.toList()
    val len = minOf(ra.size, rb.size)
    for (i in 0 until len) {
        val na = ra[i].toBigIntegerOrNull()
        val nb = rb[i].toBigIntegerOrNull()
        val cmp = if (na != null && nb != null) na.compareTo(nb) else ra[i].compareTo(rb[i])
        if (cmp != 0) return cmp
    }
    return ra.size.compareTo(rb.size)
}

private fun md5Hex(s: String): String {
    val bytes = MessageDigest.getInstance("MD5").digest(s.toByteArray())
    return bytes.joinToString("") { "%02x".format(it) }
}

private fun sha256Hex(s: String): String {
    val bytes = MessageDigest.getInstance("SHA-256").digest(s.toByteArray())
    return bytes.joinToString("") { "%02x".format(it) }
}

private fun formatFileSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}

private fun extractXmlTag(xml: String, tag: String): String {
    val m = Regex("<$tag[^>]*>([\\s\\S]*?)</$tag>", RegexOption.IGNORE_CASE).find(xml) ?: return ""
    return m.groupValues[1]
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .trim()
}

private fun parseChapterNumber(name: String): Double {
    val m = Regex("(?:ch|chapter|ep|فصل|الفصل)[\\s._-]*(\\d+(?:\\.\\d+)?)", RegexOption.IGNORE_CASE).find(name)
        ?: Regex("(\\d+(?:\\.\\d+)?)").find(name)
    return m?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 0.0
}

private fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

private fun last7DayKeys(): List<Pair<String, String>> {
    val cal = Calendar.getInstance()
    val keyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val dayNames = arrayOf("ح", "ن", "ث", "ر", "خ", "ج", "س")
    val out = ArrayList<Pair<String, String>>()
    cal.add(Calendar.DAY_OF_YEAR, -6)
    for (i in 0 until 7) {
        val k = keyFmt.format(cal.time)
        val dow = (cal.get(Calendar.DAY_OF_WEEK) - 1).coerceIn(0, 6)
        out.add(k to dayNames[dow])
        cal.add(Calendar.DAY_OF_YEAR, 1)
    }
    return out
}

private fun decodeSampledBytes(bytes: ByteArray, maxW: Int): Bitmap? {
    return try {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        var sample = 1
        while (opts.outWidth / (sample * 2) >= maxW) sample *= 2
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
    } catch (_: Exception) { null }
}

private fun decodeSampledFile(file: File, maxW: Int): Bitmap? {
    return try {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        var sample = 1
        while (opts.outWidth / (sample * 2) >= maxW) sample *= 2
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
    } catch (_: Exception) { null }
}

private fun autoCropWhiteMargins(src: Bitmap): Bitmap {
    return try {
        val w = src.width
        val h = src.height
        if (w < 60 || h < 60) return src
        val stepX = (w / 120).coerceAtLeast(1)
        val stepY = (h / 160).coerceAtLeast(1)

        fun isContentPixel(px: Int): Boolean {
            val r = AndroidColor.red(px)
            val g = AndroidColor.green(px)
            val b = AndroidColor.blue(px)
            return r < 240 || g < 240 || b < 240
        }

        var top = 0
        outerTop@ for (y in 0 until h step stepY) {
            for (x in 0 until w step stepX) {
                if (isContentPixel(src.getPixel(x, y))) { top = y; break@outerTop }
            }
        }
        var bottom = h - 1
        outerBottom@ for (y in h - 1 downTo top step stepY) {
            for (x in 0 until w step stepX) {
                if (isContentPixel(src.getPixel(x, y))) { bottom = y; break@outerBottom }
            }
        }
        var left = 0
        outerLeft@ for (x in 0 until w step stepX) {
            for (y in top..bottom step stepY) {
                if (isContentPixel(src.getPixel(x, y))) { left = x; break@outerLeft }
            }
        }
        var right = w - 1
        outerRight@ for (x in w - 1 downTo left step stepX) {
            for (y in top..bottom step stepY) {
                if (isContentPixel(src.getPixel(x, y))) { right = x; break@outerRight }
            }
        }

        val padX = (w * 0.02f).toInt()
        val padY = (h * 0.02f).toInt()
        val cLeft = (left - padX).coerceAtLeast(0)
        val cTop = (top - padY).coerceAtLeast(0)
        val cRight = (right + padX).coerceAtMost(w - 1)
        val cBottom = (bottom + padY).coerceAtMost(h - 1)
        val cw = (cRight - cLeft + 1)
        val ch = (cBottom - cTop + 1)
        if (cw < w * 0.45f || ch < h * 0.45f || (cw >= w - 4 && ch >= h - 4)) return src
        Bitmap.createBitmap(src, cLeft, cTop, cw, ch)
    } catch (_: Exception) { src }
}

private fun calculateCacheSizeBytes(context: Context): Long {
    var total = 0L
    fun walk(f: File) {
        if (f.isDirectory) f.listFiles()?.forEach { walk(it) } else total += f.length()
    }
    try { walk(context.cacheDir) } catch (_: Exception) {}
    return total
}

private fun clearAppCache(context: Context) {
    BitmapMemoryCache.clear()
    try {
        context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
    } catch (_: Exception) {}
}

// ==================== UNIVERSAL MULTI-FORMAT TEXT EXTRACTOR ====================
object UniversalTextExtractor {

    fun extractPages(file: File): List<String> {
        val ext = fileExt(file.name)
        val rawText = try {
            when (ext) {
                "txt" -> file.readText(Charsets.UTF_8)
                "md" -> cleanMarkdown(file.readText(Charsets.UTF_8))
                "html", "htm" -> htmlToPlainText(file.readText(Charsets.UTF_8))
                "rtf" -> extractRtf(file.readText(Charsets.ISO_8859_1))
                "docx" -> extractDocx(file)
                "odt" -> extractOdt(file)
                "fb2" -> extractFb2(file)
                "epub" -> extractEpubText(file)
                "mobi", "azw3" -> extractMobiText(file)
                else -> file.readText(Charsets.UTF_8)
            }
        } catch (e: Exception) {
            "تعذر قراءة هذا الملف (${ext.uppercase(Locale.US)}): ${e.message ?: "صيغة غير مدعومة أو ملف تالف"}"
        }
        return paginateText(rawText)
    }

    private fun paginateText(raw: String, targetChars: Int = 1750): List<String> {
        val normalized = raw
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
        if (normalized.isBlank()) return listOf("لا يوجد نص قابل للعرض في هذا الملف.")

        val paragraphs = normalized.split("\n\n").map { it.trim() }.filter { it.isNotEmpty() }
        val pages = ArrayList<String>()
        val sb = StringBuilder()

        for (p in paragraphs) {
            if (p.length > targetChars * 1.4) {
                if (sb.isNotEmpty()) {
                    pages.add(sb.toString().trim())
                    sb.clear()
                }
                var idx = 0
                while (idx < p.length) {
                    val end = (idx + targetChars).coerceAtMost(p.length)
                    val cut = if (end < p.length) {
                        val sp = p.lastIndexOf(' ', end)
                        if (sp > idx + 300) sp else end
                    } else end
                    pages.add(p.substring(idx, cut).trim())
                    idx = cut
                }
            } else {
                if (sb.length + p.length + 2 > targetChars && sb.isNotEmpty()) {
                    pages.add(sb.toString().trim())
                    sb.clear()
                }
                if (sb.isNotEmpty()) sb.append("\n\n")
                sb.append(p)
            }
        }
        if (sb.isNotEmpty()) pages.add(sb.toString().trim())
        return pages.ifEmpty { listOf("لا يوجد نص قابل للعرض في هذا الملف.") }
    }

    private fun htmlToPlainText(html: String): String {
        val cleaned = html
            .replace(Regex("<(script|style|head)[\\s\\S]*?</\\1>", RegexOption.IGNORE_CASE), "")
            .replace(Regex("</(p|div|h1|h2|h3|h4|h5|h6|li|tr)>", RegexOption.IGNORE_CASE), "\n\n")
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            Html.fromHtml(cleaned, Html.FROM_HTML_MODE_LEGACY).toString()
        } else {
            @Suppress("DEPRECATION")
            Html.fromHtml(cleaned).toString()
        }
    }

    private fun cleanMarkdown(md: String): String {
        return md
            .replace(Regex("^#{1,6}\\s*", RegexOption.MULTILINE), "")
            .replace(Regex("\\*\\*(.*?)\\*\\*"), "$1")
            .replace(Regex("__(.*?)__"), "$1")
            .replace(Regex("\\*(.*?)\\*"), "$1")
            .replace(Regex("`([^`]*)`"), "$1")
            .replace(Regex("!\\[[^]]*]\\([^)]*\\)"), "")
            .replace(Regex("\\[([^]]*)]\\([^)]*\\)"), "$1")
    }

    private fun extractDocx(file: File): String {
        ZipFile(file).use { zf ->
            val entry = zf.getEntry("word/document.xml") ?: return "ملف DOCX لا يحتوي على مستند نصي."
            val xml = zf.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
            val withBreaks = xml
                .replace(Regex("<w:br[^>]*/>"), "\n")
                .replace(Regex("<w:tab[^>]*/>"), "    ")
                .replace("</w:p>", "\n\n")
            val text = withBreaks.replace(Regex("<[^>]+>"), "")
            return decodeXmlEntities(text)
        }
    }

    private fun extractOdt(file: File): String {
        ZipFile(file).use { zf ->
            val entry = zf.getEntry("content.xml") ?: return "ملف ODT لا يحتوي على محتوى نصي."
            val xml = zf.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
            val withBreaks = xml
                .replace(Regex("<text:line-break[^>]*/>"), "\n")
                .replace(Regex("</text:[ph]>"), "\n\n")
            return decodeXmlEntities(withBreaks.replace(Regex("<[^>]+>"), ""))
        }
    }

    private fun extractFb2(file: File): String {
        val xml = file.readText(Charsets.UTF_8)
        val body = Regex("<body[^>]*>([\\s\\S]*?)</body>", RegexOption.IGNORE_CASE).find(xml)?.groupValues?.get(1) ?: xml
        val withBreaks = body
            .replace(Regex("</(p|title|subtitle|v|empty-line)>", RegexOption.IGNORE_CASE), "\n\n")
        return decodeXmlEntities(withBreaks.replace(Regex("<[^>]+>"), ""))
    }

    private fun extractEpubText(file: File): String {
        val sb = StringBuilder()
        ZipFile(file).use { zf ->
            val htmlEntries = zf.entries().asSequence()
                .filter { !it.isDirectory && (it.name.endsWith(".xhtml", true) || it.name.endsWith(".html", true) || it.name.endsWith(".htm", true)) }
                .sortedWith { a, b -> naturalCompare(a.name, b.name) }
                .toList()
            for (e in htmlEntries) {
                val html = zf.getInputStream(e).bufferedReader(Charsets.UTF_8).use { it.readText() }
                val plain = htmlToPlainText(html).trim()
                if (plain.isNotBlank()) {
                    sb.append(plain).append("\n\n")
                }
            }
        }
        return sb.toString()
    }

    private fun extractRtf(rtf: String): String {
        val sb = StringBuilder()
        var i = 0
        val n = rtf.length
        var skipGroupDepth = 0
        var depth = 0
        while (i < n) {
            val c = rtf[i]
            when (c) {
                '{' -> {
                    depth++
                    val ahead = rtf.substring(i + 1, (i + 24).coerceAtMost(n))
                    if (skipGroupDepth == 0 && (ahead.startsWith("\\fonttbl") || ahead.startsWith("\\colortbl") || ahead.startsWith("\\stylesheet") || ahead.startsWith("\\info") || ahead.startsWith("\\*\\"))) {
                        skipGroupDepth = depth
                    }
                    i++
                }
                '}' -> {
                    if (depth == skipGroupDepth) skipGroupDepth = 0
                    depth = (depth - 1).coerceAtLeast(0)
                    i++
                }
                '\\' -> {
                    i++
                    if (i >= n) break
                    val next = rtf[i]
                    if (next == '\\' || next == '{' || next == '}') {
                        if (skipGroupDepth == 0) sb.append(next)
                        i++
                    } else if (next == '\'') {
                        if (i + 2 < n && skipGroupDepth == 0) {
                            val code = rtf.substring(i + 1, i + 3).toIntOrNull(16)
                            if (code != null) sb.append(code.toChar())
                        }
                        i += 3
                    } else if (next == 'u' && i + 1 < n && (rtf[i + 1].isDigit() || rtf[i + 1] == '-')) {
                        i++
                        val start = i
                        if (rtf[i] == '-') i++
                        while (i < n && rtf[i].isDigit()) i++
                        val num = rtf.substring(start, i).toIntOrNull()
                        if (num != null && skipGroupDepth == 0) {
                            val ch = if (num < 0) (num + 65536).toChar() else num.toChar()
                            sb.append(ch)
                        }
                        if (i < n && rtf[i] == ' ') i++
                        if (i < n && rtf[i] == '?') i++
                    } else {
                        val start = i
                        while (i < n && rtf[i].isLetter()) i++
                        val word = rtf.substring(start, i)
                        if (i < n && (rtf[i] == '-' || rtf[i].isDigit())) {
                            if (rtf[i] == '-') i++
                            while (i < n && rtf[i].isDigit()) i++
                        }
                        if (i < n && rtf[i] == ' ') i++
                        if (skipGroupDepth == 0) {
                            if (word == "par" || word == "line") sb.append("\n\n")
                            else if (word == "tab") sb.append("    ")
                        }
                    }
                }
                '\r', '\n' -> i++
                else -> {
                    if (skipGroupDepth == 0) sb.append(c)
                    i++
                }
            }
        }
        return sb.toString()
    }

    private fun extractMobiText(file: File): String {
        val bytes = file.readBytes()
        if (bytes.size < 96) return "ملف MOBI/AZW3 غير صالح."
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        val numRecords = bb.getShort(76).toInt() and 0xFFFF
        if (numRecords < 2 || 78 + numRecords * 8 > bytes.size) return "تعذر قراءة ترويسة MOBI."
        val offsets = IntArray(numRecords) { idx -> bb.getInt(78 + idx * 8) }
        val r0Start = offsets[0]
        val r0End = offsets[1].coerceAtMost(bytes.size)
        if (r0Start >= r0End || r0Start + 16 > bytes.size) return "تعذر قراءة سجل PalmDOC."
        val compression = bb.getShort(r0Start).toInt() and 0xFFFF
        val textRecordCount = (bb.getShort(r0Start + 8).toInt() and 0xFFFF).coerceAtMost(numRecords - 1)

        val out = ByteArrayOutputStream()
        for (recIdx in 1..textRecordCount) {
            val start = offsets[recIdx]
            val end = if (recIdx + 1 < numRecords) offsets[recIdx + 1] else bytes.size
            if (start < 0 || end <= start || end > bytes.size) continue
            val chunk = bytes.copyOfRange(start, end)
            if (compression == 1) {
                out.write(chunk)
            } else if (compression == 2) {
                out.write(decompressPalmDoc(chunk))
            } else {
                return "ملف MOBI/AZW3 مشفر بضغط HUFF/CDIC أو DRM غير مدعوم أوفلاين."
            }
            if (out.size() > 6_000_000) break
        }
        val html = out.toString(Charsets.UTF_8.name())
        return htmlToPlainText(html)
    }

    private fun decompressPalmDoc(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(data.size * 2)
        var i = 0
        while (i < data.size) {
            val c = data[i++].toInt() and 0xFF
            when {
                c == 0 -> out.write(0)
                c in 1..8 -> {
                    var k = 0
                    while (k < c && i < data.size) {
                        out.write(data[i++].toInt() and 0xFF)
                        k++
                    }
                }
                c in 9..0x7F -> out.write(c)
                c in 0x80..0xBF -> {
                    if (i >= data.size) break
                    val next = data[i++].toInt() and 0xFF
                    val pair = ((c shl 8) or next) and 0x3FFF
                    val dist = pair shr 3
                    val len = (pair and 0x07) + 3
                    val cur = out.toByteArray()
                    val base = cur.size - dist
                    if (base >= 0) {
                        for (j in 0 until len) {
                            val pos = base + j
                            if (pos < cur.size) out.write(cur[pos].toInt() and 0xFF)
                        }
                    }
                }
                else -> {
                    out.write(' '.code)
                    out.write(c xor 0x80)
                }
            }
        }
        return out.toByteArray()
    }

    private fun decodeXmlEntities(s: String): String {
        return s
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
    }
}

// ==================== UNIVERSAL COMIC ARCHIVE HELPER (CBZ/ZIP, CBR/RAR, CB7/7Z, CBT/TAR) ====================
object ComicArchiveHelper {

    fun countImageEntries(file: File): Int {
        val ext = fileExt(file.name)
        return try {
            when (ext) {
                "cbz", "zip", "epub" -> ZipFile(file).use { zf ->
                    zf.entries().asSequence().count { !it.isDirectory && isImageEntry(it.name) }
                }
                "cbr", "rar" -> Archive(file).use { arc ->
                    var count = 0
                    var fh = arc.nextFileHeader()
                    while (fh != null) {
                        if (!fh.isDirectory && isImageEntry(fh.fileName)) count++
                        fh = arc.nextFileHeader()
                    }
                    count
                }
                "cb7", "7z" -> SevenZFile(file).use { sz ->
                    var count = 0
                    var entry = sz.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory && isImageEntry(entry.name)) count++
                        entry = sz.nextEntry
                    }
                    count
                }
                "cbt", "tar" -> TarArchiveInputStream(BufferedInputStream(FileInputStream(file))).use { tis ->
                    var count = 0
                    var entry = tis.nextTarEntry
                    while (entry != null) {
                        if (!entry.isDirectory && isImageEntry(entry.name)) count++
                        entry = tis.nextTarEntry
                    }
                    count
                }
                else -> 0
            }
        } catch (_: Exception) { 0 }
    }

    fun extractFirstImageBytes(file: File): ByteArray? {
        val ext = fileExt(file.name)
        return try {
            when (ext) {
                "cbz", "zip", "epub" -> ZipFile(file).use { zf ->
                    val first = zf.entries().asSequence()
                        .filter { !it.isDirectory && isImageEntry(it.name) }
                        .sortedWith { a, b -> naturalCompare(a.name, b.name) }
                        .firstOrNull() ?: return null
                    zf.getInputStream(first).use { it.readBytes() }
                }
                "cbr", "rar" -> Archive(file).use { arc ->
                    val headers = ArrayList<com.github.junrar.rarfile.FileHeader>()
                    var fh = arc.nextFileHeader()
                    while (fh != null) {
                        if (!fh.isDirectory && isImageEntry(fh.fileName)) headers.add(fh)
                        fh = arc.nextFileHeader()
                    }
                    val first = headers.minWithOrNull { a, b -> naturalCompare(a.fileName, b.fileName) } ?: return null
                    val baos = ByteArrayOutputStream()
                    arc.extractFile(first, baos)
                    baos.toByteArray()
                }
                "cb7", "7z" -> SevenZFile(file).use { sz ->
                    var entry = sz.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory && isImageEntry(entry.name) && entry.size > 0 && entry.size < 15_000_000) {
                            val buf = ByteArray(entry.size.toInt())
                            var off = 0
                            while (off < buf.size) {
                                val r = sz.read(buf, off, buf.size - off)
                                if (r <= 0) break
                                off += r
                            }
                            return buf
                        }
                        entry = sz.nextEntry
                    }
                    null
                }
                "cbt", "tar" -> TarArchiveInputStream(BufferedInputStream(FileInputStream(file))).use { tis ->
                    var entry = tis.nextTarEntry
                    while (entry != null) {
                        if (!entry.isDirectory && isImageEntry(entry.name)) {
                            return tis.readBytes()
                        }
                        entry = tis.nextTarEntry
                    }
                    null
                }
                else -> null
            }
        } catch (_: Exception) { null }
    }

    fun extractAllImagesToCache(file: File, cacheDir: File): List<File> {
        val targetDir = File(cacheDir, "arc_${md5Hex(file.absolutePath + "_" + file.lastModified())}")
        val existing = targetDir.listFiles()?.filter { it.isFile && isImageEntry(it.name) }
        if (!existing.isNullOrEmpty()) {
            return existing.sortedWith { a, b -> naturalCompare(a.name, b.name) }
        }
        targetDir.mkdirs()
        val ext = fileExt(file.name)
        val outFiles = ArrayList<File>()
        try {
            when (ext) {
                "cbr", "rar" -> Archive(file).use { arc ->
                    var fh = arc.nextFileHeader()
                    var idx = 0
                    while (fh != null) {
                        if (!fh.isDirectory && isImageEntry(fh.fileName)) {
                            val safeName = "%04d_%s".format(idx++, fh.fileName.substringAfterLast('/').substringAfterLast('\\'))
                            val dest = File(targetDir, safeName)
                            FileOutputStream(dest).use { fos -> arc.extractFile(fh, fos) }
                            outFiles.add(dest)
                        }
                        fh = arc.nextFileHeader()
                    }
                }
                "cb7", "7z" -> SevenZFile(file).use { sz ->
                    var entry = sz.nextEntry
                    var idx = 0
                    while (entry != null) {
                        if (!entry.isDirectory && isImageEntry(entry.name) && entry.size > 0) {
                            val safeName = "%04d_%s".format(idx++, entry.name.substringAfterLast('/'))
                            val dest = File(targetDir, safeName)
                            FileOutputStream(dest).use { fos ->
                                val buf = ByteArray(16384)
                                var remaining = entry.size
                                while (remaining > 0) {
                                    val r = sz.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                                    if (r <= 0) break
                                    fos.write(buf, 0, r)
                                    remaining -= r
                                }
                            }
                            outFiles.add(dest)
                        }
                        entry = sz.nextEntry
                    }
                }
                "cbt", "tar" -> TarArchiveInputStream(BufferedInputStream(FileInputStream(file))).use { tis ->
                    var entry = tis.nextTarEntry
                    var idx = 0
                    while (entry != null) {
                        if (!entry.isDirectory && isImageEntry(entry.name)) {
                            val safeName = "%04d_%s".format(idx++, entry.name.substringAfterLast('/'))
                            val dest = File(targetDir, safeName)
                            FileOutputStream(dest).use { fos -> tis.copyTo(fos) }
                            outFiles.add(dest)
                        }
                        entry = tis.nextTarEntry
                    }
                }
            }
        } catch (_: Exception) {}
        return outFiles.sortedWith { a, b -> naturalCompare(a.name, b.name) }
    }
}

// ==================== STORAGE SCANNING (100% REAL USER FILES ONLY) ====================
private fun hasAllFilesAccess(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }
}

private suspend fun scanAllDocBooks(): List<DocBook> = withContext(Dispatchers.IO) {
    val root = Environment.getExternalStorageDirectory()
    val result = ArrayList<DocBook>()
    fun walk(dir: File, depth: Int) {
        if (depth > 6 || result.size >= 500) return
        val list = dir.listFiles() ?: return
        for (f in list) {
            val n = f.name
            if (n.startsWith(".")) continue
            if (f.isDirectory) {
                if (depth == 0 && (n == "Android" || n == "DCIM" || n == "Pictures" || n == "Movies" || n == "Music" || n == "Alarms" || n == "Ringtones")) {
                    continue
                }
                walk(f, depth + 1)
            } else if (isDocumentFile(n) && f.length() > 20) {
                val ext = fileExt(n).uppercase(Locale.US)
                result.add(
                    DocBook(
                        uri = Uri.fromFile(f).toString(),
                        path = f.absolutePath,
                        name = f.nameWithoutExtension,
                        ext = if (ext == "HTM") "HTML" else ext,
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
        if (depth > 7 || (archiveFiles.size + chapterDirs.size) >= 900) return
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
            } else if (f.length() > 100) {
                val ext = fileExt(n)
                val pathLow = f.absolutePath.lowercase(Locale.ROOT)
                val isMangaHint = pathLow.contains("mihon") || pathLow.contains("tachiyomi") || pathLow.contains("manhwa") || pathLow.contains("manga")
                if (isComicArchive(n) || ext == "epub" || (ext == "pdf" && isMangaHint)) {
                    archiveFiles.add(f)
                }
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
            val ext = fileExt(f.name)
            val imgCount = if (ext == "pdf") 1 else ComicArchiveHelper.countImageEntries(f)
            if (ext == "epub" && imgCount < 5) continue // Text EPUB belongs in Documents, image EPUB in Manhwa
            if (imgCount == 0) continue

            var seriesName = f.parentFile?.name?.takeIf {
                it.isNotBlank() && !it.equals("Download", true) && !it.equals("Downloads", true)
            } ?: f.nameWithoutExtension
            var title = f.nameWithoutExtension
            var chNum = parseChapterNumber(f.nameWithoutExtension)
            var summary = ""
            var genre = ""
            var source = ""
            var status = ""
            var web = ""

            if (ext == "cbz" || ext == "zip") {
                try {
                    ZipFile(f).use { zf ->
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
                    }
                } catch (_: Exception) {}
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
                    ext = ext.uppercase(Locale.US),
                    chapterNum = chNum,
                    pages = imgCount,
                    size = f.length(),
                    mtime = f.lastModified(),
                    seriesName = seriesName
                )
            )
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
                    ext = "DIR",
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
        b.chapters.sortWith(compareBy<ManhwaChapter> { it.chapterNum }.thenComparator { x, y -> naturalCompare(x.name, y.name) })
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
            chapters = b.chapters.toList()
        )
    }.sortedByDescending { it.latestMtime }
}

// ==================== OFFICIAL COVER PIPELINE (AniList -> Jikan -> Local cover -> First page) ====================
object CoverMetaApi {
    private val failedTitles = HashSet<String>()

    suspend fun loadManhwaCover(context: Context, series: ManhwaSeries): Bitmap? = withContext(Dispatchers.IO) {
        val cacheKey = "cover_${md5Hex(series.series)}"
        BitmapMemoryCache.get(cacheKey)?.let { return@withContext it }

        val coverDir = File(context.cacheDir, "covers").apply { mkdirs() }
        val diskFile = File(coverDir, "${md5Hex(series.series)}.jpg")
        if (diskFile.exists() && diskFile.length() > 500) {
            decodeSampledFile(diskFile, 440)?.let {
                BitmapMemoryCache.put(cacheKey, it)
                return@withContext it
            }
        }

        // 1) AniList GraphQL
        if (!failedTitles.contains(series.series)) {
            val anilistUrl = fetchAniListCoverUrl(series.series)
            val remoteUrl = anilistUrl ?: fetchJikanCoverUrl(series.series)
            if (remoteUrl != null) {
                downloadImageToDisk(remoteUrl, diskFile)?.let {
                    BitmapMemoryCache.put(cacheKey, it)
                    return@withContext it
                }
            } else {
                failedTitles.add(series.series)
            }
        }

        // 2) Local cover.jpg / cover.png / cover.webp in parent folder
        val srcFile = File(series.coverSourcePath)
        val searchDirs = listOfNotNull(srcFile.parentFile, srcFile.parentFile?.parentFile)
        for (dir in searchDirs) {
            val localCover = dir.listFiles()?.firstOrNull {
                it.isFile && it.name.startsWith("cover.", true) && isImageEntry(it.name)
            }
            if (localCover != null) {
                decodeSampledFile(localCover, 440)?.let {
                    BitmapMemoryCache.put(cacheKey, it)
                    return@withContext it
                }
            }
        }

        // 3) First page of first chapter
        val firstBmp = if (series.coverIsDir) {
            val firstImg = srcFile.listFiles()
                ?.filter { it.isFile && isImageEntry(it.name) }
                ?.minWithOrNull { a, b -> naturalCompare(a.name, b.name) }
            firstImg?.let { decodeSampledFile(it, 440) }
        } else if (fileExt(srcFile.name) == "pdf") {
            renderPdfThumbnail(context, srcFile)
        } else {
            ComicArchiveHelper.extractFirstImageBytes(srcFile)?.let { decodeSampledBytes(it, 440) }
        }
        if (firstBmp != null) BitmapMemoryCache.put(cacheKey, firstBmp)
        firstBmp
    }

    private fun fetchAniListCoverUrl(title: String): String? {
        return try {
            val conn = URL("https://graphql.anilist.co").openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 5000
            conn.readTimeout = 5000
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Accept", "application/json")
            conn.doOutput = true
            val query = "query (\$search: String) { Media(search: \$search, type: MANGA) { coverImage { large medium } } }"
            val payload = JSONObject().apply {
                put("query", query)
                put("variables", JSONObject().put("search", title))
            }
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode !in 200..299) return null
            val resp = conn.inputStream.bufferedReader().use { it.readText() }
            val media = JSONObject(resp).optJSONObject("data")?.optJSONObject("Media") ?: return null
            val ci = media.optJSONObject("coverImage") ?: return null
            ci.optString("large").ifBlank { ci.optString("medium") }.takeIf { it.startsWith("http") }
        } catch (_: Exception) { null }
    }

    private fun fetchJikanCoverUrl(title: String): String? {
        return try {
            val q = URLEncoder.encode(title, "UTF-8")
            val conn = URL("https://api.jikan.moe/v4/manga?q=$q&limit=1").openConnection() as HttpURLConnection
            conn.connectTimeout = 5000
            conn.readTimeout = 5000
            if (conn.responseCode !in 200..299) return null
            val resp = conn.inputStream.bufferedReader().use { it.readText() }
            val arr = JSONObject(resp).optJSONArray("data") ?: return null
            if (arr.length() == 0) return null
            val jpg = arr.getJSONObject(0).optJSONObject("images")?.optJSONObject("jpg") ?: return null
            jpg.optString("large_image_url").ifBlank { jpg.optString("image_url") }.takeIf { it.startsWith("http") }
        } catch (_: Exception) { null }
    }

    private fun downloadImageToDisk(url: String, dest: File): Bitmap? {
        return try {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 6000
            conn.readTimeout = 6000
            if (conn.responseCode !in 200..299) return null
            val bytes = conn.inputStream.use { it.readBytes() }
            if (bytes.size < 400) return null
            dest.writeBytes(bytes)
            decodeSampledBytes(bytes, 440)
        } catch (_: Exception) { null }
    }
}

private suspend fun renderPdfThumbnail(context: Context, file: File): Bitmap? = withContext(Dispatchers.IO) {
    val key = "pdfthumb_${md5Hex(file.absolutePath + "_" + file.lastModified())}"
    BitmapMemoryCache.get(key)?.let { return@withContext it }
    val thumbDir = File(context.cacheDir, "pdf_thumbs").apply { mkdirs() }
    val disk = File(thumbDir, "$key.jpg")
    if (disk.exists() && disk.length() > 300) {
        decodeSampledFile(disk, 320)?.let {
            BitmapMemoryCache.put(key, it)
            return@withContext it
        }
    }
    try {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                if (renderer.pageCount <= 0) return@withContext null
                renderer.openPage(0).use { page ->
                    val targetW = 300
                    val targetH = ((page.height.toFloat() / page.width.toFloat()) * targetW).toInt().coerceIn(220, 480)
                    val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    val c = Canvas(bmp)
                    c.drawColor(AndroidColor.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    FileOutputStream(disk).use { fos -> bmp.compress(Bitmap.CompressFormat.JPEG, 82, fos) }
                    BitmapMemoryCache.put(key, bmp)
                    bmp
                }
            }
        }
    } catch (_: Exception) { null }
}

// ==================== QUICK TRANSLATE API ====================
object QuickTranslateApi {
    suspend fun translate(word: String): String = withContext(Dispatchers.IO) {
        val clean = word.trim()
        if (clean.isBlank()) return@withContext ""
        val isArabic = clean.any { it in '\u0600'..'\u06FF' }
        val tl = if (isArabic) "en" else "ar"
        try {
            val q = URLEncoder.encode(clean, "UTF-8")
            val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$tl&dt=t&q=$q"
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 5000
            conn.readTimeout = 5000
            conn.setRequestProperty("User-Agent", "Mozilla/5.0")
            if (conn.responseCode in 200..299) {
                val resp = conn.inputStream.bufferedReader().use { it.readText() }
                val root = JSONArray(resp)
                val segs = root.optJSONArray(0)
                if (segs != null) {
                    val sb = StringBuilder()
                    for (i in 0 until segs.length()) {
                        val s = segs.optJSONArray(i)?.optString(0) ?: ""
                        sb.append(s)
                    }
                    val out = sb.toString().trim()
                    if (out.isNotBlank()) return@withContext out
                }
            }
            "تعذر الاتصال بخدمة الترجمة. تأكد من الإنترنت."
        } catch (_: Exception) {
            "تعذر الاتصال بخدمة الترجمة. تأكد من الإنترنت."
        }
    }
}

// ==================== UNIVERSAL NATIVE DOCUMENT & COMIC ENGINE ====================
class NativeDocEngine(private val context: Context) {
    private var pfd: ParcelFileDescriptor? = null
    private var pdfRenderer: PdfRenderer? = null
    private var zipFile: ZipFile? = null
    private var zipEntries: List<String> = emptyList()
    private var imageFiles: List<File> = emptyList()
    private var textPages: List<String> = emptyList()

    var isTextMode: Boolean = false
        private set
    var pageCount: Int = 0
        private set
    var docId: String = ""
        private set

    fun close() {
        try { pdfRenderer?.close() } catch (_: Exception) {}
        try { pfd?.close() } catch (_: Exception) {}
        try { zipFile?.close() } catch (_: Exception) {}
        pdfRenderer = null
        pfd = null
        zipFile = null
        zipEntries = emptyList()
        imageFiles = emptyList()
        textPages = emptyList()
        isTextMode = false
        pageCount = 0
    }

    suspend fun open(doc: ActiveDoc): Int = withContext(Dispatchers.IO) {
        close()
        docId = md5Hex(doc.uri)
        val file = File(doc.path)
        if (!file.exists()) return@withContext 0

        if (doc.isDir) {
            isTextMode = false
            imageFiles = (file.listFiles() ?: emptyArray())
                .filter { it.isFile && isImageEntry(it.name) && !it.name.startsWith("cover.", true) }
                .sortedWith { a, b -> naturalCompare(a.name, b.name) }
            pageCount = imageFiles.size
            return@withContext pageCount
        }

        val ext = fileExt(file.name)
        when {
            ext == "pdf" -> {
                isTextMode = false
                try {
                    pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                    pdfRenderer = PdfRenderer(pfd!!)
                    pageCount = pdfRenderer!!.pageCount
                } catch (_: Exception) { pageCount = 0 }
            }
            ext == "cbz" || ext == "zip" || (ext == "epub" && doc.isManhwa) -> {
                isTextMode = false
                try {
                    zipFile = ZipFile(file)
                    zipEntries = zipFile!!.entries().asSequence()
                        .filter { !it.isDirectory && isImageEntry(it.name) }
                        .map { it.name }
                        .sortedWith { a, b -> naturalCompare(a, b) }
                        .toList()
                    pageCount = zipEntries.size
                } catch (_: Exception) { pageCount = 0 }
            }
            ext in setOf("cbr", "rar", "cb7", "7z", "cbt", "tar") -> {
                isTextMode = false
                imageFiles = ComicArchiveHelper.extractAllImagesToCache(file, context.cacheDir)
                pageCount = imageFiles.size
            }
            else -> {
                isTextMode = true
                textPages = UniversalTextExtractor.extractPages(file)
                pageCount = textPages.size
            }
        }
        pageCount
    }

    fun getTextPage(index: Int): String {
        return textPages.getOrNull(index) ?: ""
    }

    suspend fun renderImagePage(index: Int, maxWidth: Int = 1440, autoCrop: Boolean = false): Bitmap? = withContext(Dispatchers.IO) {
        if (isTextMode || index < 0 || index >= pageCount) return@withContext null
        val key = "${docId}_p${index}_c${if (autoCrop) 1 else 0}"
        BitmapMemoryCache.get(key)?.let { return@withContext it }

        val rawBmp: Bitmap? = when {
            pdfRenderer != null -> synchronized(this@NativeDocEngine) {
                try {
                    pdfRenderer?.openPage(index)?.use { page ->
                        val scale = (maxWidth.toFloat() / page.width.toFloat()).coerceIn(1.0f, 2.5f)
                        val w = (page.width * scale).toInt().coerceAtMost(2048)
                        val h = (page.height * scale).toInt().coerceAtMost(3200)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        val c = Canvas(bmp)
                        c.drawColor(AndroidColor.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp
                    }
                } catch (_: Exception) { null }
            }
            zipFile != null && index < zipEntries.size -> synchronized(this@NativeDocEngine) {
                try {
                    val entry = zipFile?.getEntry(zipEntries[index]) ?: return@synchronized null
                    val bytes = zipFile?.getInputStream(entry)?.use { it.readBytes() } ?: return@synchronized null
                    decodeSampledBytes(bytes, maxWidth)
                } catch (_: Exception) { null }
            }
            index < imageFiles.size -> decodeSampledFile(imageFiles[index], maxWidth)
            else -> null
        }

        val finalBmp = if (rawBmp != null && autoCrop) autoCropWhiteMargins(rawBmp) else rawBmp
        if (finalBmp != null) BitmapMemoryCache.put(key, finalBmp)
        finalBmp
    }
}


// ==================== MAIN ACTIVITY ====================
class MainActivity : FragmentActivity() {
    private val pendingOpenDoc = mutableStateOf<ActiveDoc?>(null)
    private var volumeKeyHandler: ((Int) -> Boolean)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, true)
        handleIncomingIntent(intent)

        setContent {
            RipANativeApp(
                activity = this,
                incomingDoc = pendingOpenDoc.value,
                onConsumeIncomingDoc = { pendingOpenDoc.value = null },
                onRegisterVolumeHandler = { handler -> volumeKeyHandler = handler }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (volumeKeyHandler?.invoke(keyCode) == true) return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val uri = intent?.data ?: return
        val resolved = copyUriToCacheIfNeeded(this, uri) ?: return
        val ext = fileExt(resolved.name).uppercase(Locale.US)
        val isManga = isComicArchive(resolved.name)
        pendingOpenDoc.value = ActiveDoc(
            isManhwa = isManga,
            uri = Uri.fromFile(resolved).toString(),
            path = resolved.absolutePath,
            isDir = false,
            title = resolved.nameWithoutExtension,
            ext = ext.ifBlank { "PDF" }
        )
    }
}

private fun copyUriToCacheIfNeeded(context: Context, uri: Uri): File? {
    if (uri.scheme == "file") {
        val path = uri.path ?: return null
        val f = File(path)
        if (f.exists()) return f
    }
    return try {
        var displayName = "document.pdf"
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val n = c.getString(0)
                if (!n.isNullOrBlank()) displayName = n
            }
        }
        val dir = File(context.cacheDir, "imported").apply { mkdirs() }
        val dest = File(dir, displayName)
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(dest).use { output -> input.copyTo(output) }
        }
        if (dest.exists() && dest.length() > 0) dest else null
    } catch (_: Exception) { null }
}

private fun requestStorageAccess(activity: Activity) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        try {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:${activity.packageName}")
            }
            activity.startActivity(intent)
        } catch (_: Exception) {
            try {
                activity.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            } catch (_: Exception) {}
        }
    } else {
        ActivityCompat.requestPermissions(
            activity,
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE),
            1001
        )
    }
}

private fun triggerBiometricAuth(
    activity: FragmentActivity,
    onSuccess: () -> Unit,
    onError: (String) -> Unit
) {
    val bm = BiometricManager.from(activity)
    val canAuth = bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
    if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
        onError("المصادقة الحيوية غير متاحة على هذا الجهاز")
        return
    }
    val executor = ContextCompat.getMainExecutor(activity)
    val prompt = BiometricPrompt(
        activity,
        executor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onSuccess()
            }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                onError(errString.toString())
            }
        }
    )
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle("فتح الخزنة الخاصة")
        .setSubtitle("استخدم البصمة أو قفل الجهاز للوصول إلى ملفاتك المخفية")
        .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        .build()
    prompt.authenticate(info)
}

// ==================== ROOT COMPOSABLE ====================
@Composable
fun RipANativeApp(
    activity: FragmentActivity,
    incomingDoc: ActiveDoc?,
    onConsumeIncomingDoc: () -> Unit,
    onRegisterVolumeHandler: (((Int) -> Boolean)?) -> Unit
) {
    val context = LocalContext.current
    val store = remember { RipAStore(context) }
    val scope = rememberCoroutineScope()

    var themeMode by remember { mutableStateOf(store.themeMode) }
    var accentPreset by remember { mutableStateOf(store.accentPreset) }
    var gridCols by remember { mutableIntStateOf(store.gridColumns) }
    var incognitoMode by remember { mutableStateOf(store.incognitoMode) }

    val palette = remember(themeMode, accentPreset) { buildRipAPalette(themeMode, accentPreset) }
    val colorScheme = remember(palette) { buildRipAColorScheme(palette) }

    // Sync system bars with current theme
    LaunchedEffect(palette) {
        val w = activity.window
        val bgInt = AndroidColor.argb(
            255,
            (palette.bg.red * 255).toInt(),
            (palette.bg.green * 255).toInt(),
            (palette.bg.blue * 255).toInt()
        )
        @Suppress("DEPRECATION")
        w.statusBarColor = bgInt
        @Suppress("DEPRECATION")
        w.navigationBarColor = bgInt
        val insetsCtrl = WindowCompat.getInsetsController(w, w.decorView)
        insetsCtrl.isAppearanceLightStatusBars = palette.isLight
        insetsCtrl.isAppearanceLightNavigationBars = palette.isLight
    }

    var selectedTab by remember { mutableIntStateOf(0) } // 0: المكتبة, 1: مانهوا, 2: الإحصائيات, 3: الإعدادات
    var hasPermission by remember { mutableStateOf(hasAllFilesAccess(context)) }
    var isScanning by remember { mutableStateOf(false) }

    var allDocs by remember { mutableStateOf<List<DocBook>>(emptyList()) }
    var allSeries by remember { mutableStateOf<List<ManhwaSeries>>(emptyList()) }
    var dataRefreshTick by remember { mutableIntStateOf(0) }

    var activeSeries by remember { mutableStateOf<ManhwaSeries?>(null) }
    var activeDoc by remember { mutableStateOf<ActiveDoc?>(null) }

    // Vault states
    var showVaultPinDialog by remember { mutableStateOf(false) }
    var vaultSetupMode by remember { mutableStateOf(false) }
    var showVaultScreen by remember { mutableStateOf(false) }

    fun triggerScan() {
        hasPermission = hasAllFilesAccess(context)
        if (!hasPermission) return
        scope.launch {
            isScanning = true
            val docs = scanAllDocBooks()
            val series = scanAllManhwaSeries()
            allDocs = docs
            allSeries = series
            isScanning = false
        }
    }

    LaunchedEffect(Unit) {
        triggerScan()
    }

    // Re-check permission periodically when returning from Android Settings
    LaunchedEffect(hasPermission) {
        if (!hasPermission) {
            while (!hasPermission) {
                delay(1200)
                val now = hasAllFilesAccess(context)
                if (now) {
                    hasPermission = true
                    triggerScan()
                    break
                }
            }
        }
    }

    LaunchedEffect(incomingDoc) {
        if (incomingDoc != null) {
            activeDoc = incomingDoc
            onConsumeIncomingDoc()
        }
    }

    // Import single file via SAF
    val importFileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val f = withContext(Dispatchers.IO) { copyUriToCacheIfNeeded(context, uri) }
                if (f != null) {
                    val ext = fileExt(f.name).uppercase(Locale.US)
                    val isManga = isComicArchive(f.name)
                    activeDoc = ActiveDoc(
                        isManhwa = isManga,
                        uri = Uri.fromFile(f).toString(),
                        path = f.absolutePath,
                        isDir = false,
                        title = f.nameWithoutExtension,
                        ext = ext.ifBlank { "PDF" }
                    )
                } else {
                    Toast.makeText(context, "تعذر فتح الملف المختار", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // Export JSON Backup via SAF
    val exportBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val ok = try {
                    context.contentResolver.openOutputStream(uri)?.use { os ->
                        os.write(store.exportBackupJson().toByteArray(Charsets.UTF_8))
                    }
                    true
                } catch (_: Exception) { false }
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        context,
                        if (ok) "تم تصدير النسخة الاحتياطية بنجاح" else "فشل تصدير النسخة الاحتياطية",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    // Import JSON Backup via SAF
    val importBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val ok = try {
                    val json = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
                    store.importBackupJson(json)
                } catch (_: Exception) { false }
                withContext(Dispatchers.Main) {
                    if (ok) {
                        themeMode = store.themeMode
                        accentPreset = store.accentPreset
                        gridCols = store.gridColumns
                        incognitoMode = store.incognitoMode
                        dataRefreshTick++
                        Toast.makeText(context, "تمت استعادة النسخة الاحتياطية بنجاح", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "ملف النسخة الاحتياطية غير صالح", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    fun openVaultFlow() {
        if (!store.hasVaultPin()) {
            vaultSetupMode = true
            showVaultPinDialog = true
        } else if (store.vaultBiometricEnabled) {
            triggerBiometricAuth(
                activity = activity,
                onSuccess = { showVaultScreen = true },
                onError = {
                    vaultSetupMode = false
                    showVaultPinDialog = true
                }
            )
        } else {
            vaultSetupMode = false
            showVaultPinDialog = true
        }
    }

    // Visible (non-vault) items
    val hiddenKeys = remember(dataRefreshTick) { store.getVaultHiddenKeys() }
    val visibleDocs = remember(allDocs, hiddenKeys) { allDocs.filterNot { hiddenKeys.contains(it.uri) } }
    val visibleSeries = remember(allSeries, hiddenKeys) { allSeries.filterNot { hiddenKeys.contains("series:${it.series}") } }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(colorScheme = colorScheme) {
            Surface(modifier = Modifier.fillMaxSize(), color = palette.bg) {
                when {
                    activeDoc != null -> {
                        val doc = activeDoc!!
                        val seriesForNav = if (doc.isManhwa && doc.seriesName.isNotBlank()) {
                            allSeries.firstOrNull { it.series == doc.seriesName }
                        } else null
                        ReaderScreen(
                            activity = activity,
                            doc = doc,
                            store = store,
                            palette = palette,
                            series = seriesForNav,
                            onRegisterVolumeHandler = onRegisterVolumeHandler,
                            onOpenChapter = { ch ->
                                activeDoc = ActiveDoc(
                                    isManhwa = true,
                                    uri = ch.uri,
                                    path = ch.path,
                                    isDir = ch.isDir,
                                    title = ch.title,
                                    ext = ch.ext,
                                    seriesName = ch.seriesName,
                                    chapterNum = ch.chapterNum
                                )
                            },
                            onClose = {
                                onRegisterVolumeHandler(null)
                                activeDoc = null
                                dataRefreshTick++
                            }
                        )
                    }

                    showVaultScreen -> {
                        BackHandler { showVaultScreen = false }
                        PrivateVaultScreen(
                            palette = palette,
                            hiddenDocs = allDocs.filter { hiddenKeys.contains(it.uri) },
                            hiddenSeries = allSeries.filter { hiddenKeys.contains("series:${it.series}") },
                            onBack = { showVaultScreen = false },
                            onOpenDoc = { b ->
                                activeDoc = ActiveDoc(
                                    isManhwa = false,
                                    uri = b.uri,
                                    path = b.path,
                                    isDir = false,
                                    title = b.name,
                                    ext = b.ext
                                )
                            },
                            onOpenSeries = { s ->
                                showVaultScreen = false
                                activeSeries = s
                            },
                            onUnhideDoc = { uri ->
                                store.setHiddenInVault(uri, false)
                                dataRefreshTick++
                            },
                            onUnhideSeries = { name ->
                                store.setHiddenInVault("series:$name", false)
                                dataRefreshTick++
                            }
                        )
                    }

                    activeSeries != null -> {
                        val s = activeSeries!!
                        BackHandler { activeSeries = null }
                        SeriesDetailScreen(
                            series = s,
                            store = store,
                            palette = palette,
                            refreshTick = dataRefreshTick,
                            onBack = { activeSeries = null },
                            onToggleFav = {
                                store.toggleFavorite("series:${s.series}")
                                dataRefreshTick++
                            },
                            onHideToVault = {
                                store.setHiddenInVault("series:${s.series}", true)
                                activeSeries = null
                                dataRefreshTick++
                                Toast.makeText(context, "تم نقل السلسلة إلى الخزنة الخاصة", Toast.LENGTH_SHORT).show()
                            },
                            onOpenChapter = { ch ->
                                activeDoc = ActiveDoc(
                                    isManhwa = true,
                                    uri = ch.uri,
                                    path = ch.path,
                                    isDir = ch.isDir,
                                    title = ch.title,
                                    ext = ch.ext,
                                    seriesName = s.series,
                                    chapterNum = ch.chapterNum,
                                    webUrl = s.web
                                )
                            }
                        )
                    }

                    else -> {
                        Scaffold(
                            containerColor = palette.bg,
                            bottomBar = {
                                Column {
                                    HorizontalDivider(color = palette.border, thickness = 1.dp)
                                    NavigationBar(
                                        containerColor = palette.surface,
                                        tonalElevation = 0.dp
                                    ) {
                                        val navItems = listOf(
                                            Triple(0, "المكتبة", Icons.AutoMirrored.Rounded.MenuBook),
                                            Triple(1, "مانهوا", Icons.Rounded.CollectionsBookmark),
                                            Triple(2, "الإحصائيات", Icons.Rounded.BarChart),
                                            Triple(3, "الإعدادات", Icons.Rounded.Settings)
                                        )
                                        navItems.forEach { (idx, label, icon) ->
                                            val sel = selectedTab == idx
                                            NavigationBarItem(
                                                selected = sel,
                                                onClick = { selectedTab = idx },
                                                icon = { Icon(icon, contentDescription = label, modifier = Modifier.size(22.dp)) },
                                                label = {
                                                    Text(
                                                        text = label,
                                                        fontSize = 11.sp,
                                                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                },
                                                colors = NavigationBarItemDefaults.colors(
                                                    selectedIconColor = palette.accent,
                                                    selectedTextColor = palette.accent,
                                                    indicatorColor = palette.accentSoft,
                                                    unselectedIconColor = palette.textSecondary,
                                                    unselectedTextColor = palette.textSecondary
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        ) { innerPadding ->
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                            ) {
                                when (selectedTab) {
                                    0 -> DocLibraryScreen(
                                        docs = visibleDocs,
                                        store = store,
                                        palette = palette,
                                        gridCols = gridCols,
                                        hasPermission = hasPermission,
                                        isScanning = isScanning,
                                        incognitoMode = incognitoMode,
                                        refreshTick = dataRefreshTick,
                                        onRequestPerm = { requestStorageAccess(activity) },
                                        onRefresh = { triggerScan() },
                                        onImportFile = { importFileLauncher.launch(arrayOf("*/*")) },
                                        onOpenVault = { openVaultFlow() },
                                        onOpenDoc = { b ->
                                            activeDoc = ActiveDoc(
                                                isManhwa = false,
                                                uri = b.uri,
                                                path = b.path,
                                                isDir = false,
                                                title = b.name,
                                                ext = b.ext
                                            )
                                        },
                                        onOpenResume = { r ->
                                            activeDoc = ActiveDoc(
                                                isManhwa = r.isManhwa,
                                                uri = r.uri,
                                                path = r.path,
                                                isDir = r.isDir,
                                                title = r.title,
                                                ext = r.ext,
                                                seriesName = r.seriesName
                                            )
                                        },
                                        onToggleFav = { uri ->
                                            store.toggleFavorite(uri)
                                            dataRefreshTick++
                                        },
                                        onHideToVault = { uri ->
                                            store.setHiddenInVault(uri, true)
                                            dataRefreshTick++
                                            Toast.makeText(context, "تم نقل الملف إلى الخزنة الخاصة", Toast.LENGTH_SHORT).show()
                                        }
                                    )

                                    1 -> ManhwaLibraryScreen(
                                        seriesList = visibleSeries,
                                        store = store,
                                        palette = palette,
                                        gridCols = gridCols,
                                        hasPermission = hasPermission,
                                        isScanning = isScanning,
                                        refreshTick = dataRefreshTick,
                                        onRequestPerm = { requestStorageAccess(activity) },
                                        onRefresh = { triggerScan() },
                                        onOpenVault = { openVaultFlow() },
                                        onSelectSeries = { activeSeries = it }
                                    )

                                    2 -> StatsScreen(
                                        store = store,
                                        palette = palette,
                                        docsCount = visibleDocs.size,
                                        seriesCount = visibleSeries.size,
                                        refreshTick = dataRefreshTick,
                                        onOpenBookmark = { bm ->
                                            if (File(bm.path).exists()) {
                                                activeDoc = ActiveDoc(
                                                    isManhwa = bm.isManhwa,
                                                    uri = bm.uri,
                                                    path = bm.path,
                                                    isDir = bm.isDir,
                                                    title = bm.title,
                                                    ext = bm.ext
                                                )
                                            } else {
                                                Toast.makeText(context, "الملف غير موجود في هذا المسار", Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        onDeleteBookmark = { id ->
                                            store.removeBookmark(id)
                                            dataRefreshTick++
                                        },
                                        onDeleteVocab = { id ->
                                            store.removeVocabulary(id)
                                            dataRefreshTick++
                                        }
                                    )

                                    3 -> SettingsScreen(
                                        store = store,
                                        palette = palette,
                                        themeMode = themeMode,
                                        accentPreset = accentPreset,
                                        gridCols = gridCols,
                                        onThemeChange = {
                                            themeMode = it
                                            store.themeMode = it
                                        },
                                        onAccentChange = {
                                            accentPreset = it
                                            store.accentPreset = it
                                        },
                                        onGridColsChange = {
                                            gridCols = it
                                            store.gridColumns = it
                                        },
                                        onIncognitoChange = {
                                            incognitoMode = it
                                            store.incognitoMode = it
                                        },
                                        onOpenVault = { openVaultFlow() },
                                        onChangeVaultPin = {
                                            vaultSetupMode = true
                                            showVaultPinDialog = true
                                        },
                                        onExportBackup = {
                                            exportBackupLauncher.launch("RIP_A_Backup_v5.json")
                                        },
                                        onImportBackup = {
                                            importBackupLauncher.launch(arrayOf("application/json", "*/*"))
                                        },
                                        onClearCache = {
                                            clearAppCache(context)
                                            Toast.makeText(context, "تم مسح الكاش بنجاح", Toast.LENGTH_SHORT).show()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Vault PIN Setup / Unlock Dialog
                if (showVaultPinDialog) {
                    VaultPinDialog(
                        isSetup = vaultSetupMode,
                        palette = palette,
                        onDismiss = { showVaultPinDialog = false },
                        onSubmitPin = { pin ->
                            if (vaultSetupMode) {
                                store.setVaultPin(pin)
                                showVaultPinDialog = false
                                showVaultScreen = true
                                Toast.makeText(context, "تم تعيين رمز الخزنة الخاصة", Toast.LENGTH_SHORT).show()
                                true
                            } else {
                                if (store.verifyVaultPin(pin)) {
                                    showVaultPinDialog = false
                                    showVaultScreen = true
                                    true
                                } else {
                                    false
                                }
                            }
                        }
                    )
                }
            }
        }
    }
}

// ==================== SHARED UI COMPONENTS ====================
@Composable
private fun BorderlessFilterTabs(
    tabs: List<String>,
    selectedIndex: Int,
    palette: RipAPalette,
    onSelect: (Int) -> Unit
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        items(tabs.size) { idx ->
            val selected = idx == selectedIndex
            Column(
                modifier = Modifier
                    .clickable { onSelect(idx) }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = tabs[idx],
                    fontSize = 14.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) palette.accent else palette.textSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .width(28.dp)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(if (selected) palette.accent else Color.Transparent)
                )
            }
        }
    }
}

@Composable
private fun PermissionBanner(palette: RipAPalette, onRequestPerm: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        shape = RoundedCornerShape(18.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = palette.accent, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "إذن الوصول إلى ملفات الجهاز",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "امنح التطبيق إذن الوصول لجميع الملفات ليقوم بفحص كتبك وملفات PDF والمانهوا الموجودة على جهازك تلقائياً.",
                fontSize = 13.sp,
                color = palette.textSecondary,
                lineHeight = 19.sp
            )
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = onRequestPerm,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color.White),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Text("منح الإذن الآن", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun EmptyStateView(
    icon: ImageVector,
    title: String,
    subtitle: String,
    palette: RipAPalette,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(palette.surfaceHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(30.dp))
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = palette.textPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            fontSize = 13.sp,
            color = palette.textSecondary,
            textAlign = TextAlign.Center,
            lineHeight = 20.sp
        )
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(18.dp))
            Button(
                onClick = onAction,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color.White)
            ) {
                Text(actionLabel, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }
        }
    }
}

// ==================== TAB 1: DOCUMENT LIBRARY (READERA STYLE) ====================
@Composable
fun DocLibraryScreen(
    docs: List<DocBook>,
    store: RipAStore,
    palette: RipAPalette,
    gridCols: Int,
    hasPermission: Boolean,
    isScanning: Boolean,
    incognitoMode: Boolean,
    refreshTick: Int,
    onRequestPerm: () -> Unit,
    onRefresh: () -> Unit,
    onImportFile: () -> Unit,
    onOpenVault: () -> Unit,
    onOpenDoc: (DocBook) -> Unit,
    onOpenResume: (ResumeRecord) -> Unit,
    onToggleFav: (String) -> Unit,
    onHideToVault: (String) -> Unit
) {
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var filterIdx by remember { mutableIntStateOf(0) }
    var menuBook by remember { mutableStateOf<DocBook?>(null) }

    val resumeRecord = remember(refreshTick) { store.getLastResume() }
    val favSet = remember(refreshTick) { store.getFavorites() }

    val filtered = remember(docs, searchQuery, filterIdx, favSet, refreshTick) {
        docs.filter { b ->
            val matchQ = searchQuery.isBlank() || b.name.contains(searchQuery, true) || b.ext.contains(searchQuery, true)
            val matchFilter = when (filterIdx) {
                1 -> store.getProgress(b.uri).first > 0
                2 -> favSet.contains(b.uri)
                3 -> b.ext == "PDF"
                4 -> b.ext != "PDF"
                else -> true
            }
            matchQ && matchFilter
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (searchOpen) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("ابحث في مكتبتك...", fontSize = 14.sp, color = palette.textSecondary) },
                    singleLine = true,
                    shape = CircleShape,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.accent,
                        unfocusedBorderColor = palette.border,
                        focusedContainerColor = palette.surface,
                        unfocusedContainerColor = palette.surface
                    ),
                    trailingIcon = {
                        IconButton(onClick = { searchQuery = ""; searchOpen = false }) {
                            Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = palette.textSecondary)
                        }
                    }
                )
            } else {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "RIP_A",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = palette.textPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = CircleShape,
                            color = palette.accentSoft
                        ) {
                            Text(
                                text = "v5.0 Pro",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.accent,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                        if (incognitoMode) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(Icons.Rounded.VisibilityOff, contentDescription = "وضع خفي", tint = palette.accent, modifier = Modifier.size(16.dp))
                        }
                    }
                    Text(
                        text = if (docs.isEmpty()) "المكتبة جاهزة لفحص ملفاتك" else "${docs.size} ملف في جهازك",
                        fontSize = 12.sp,
                        color = palette.textSecondary
                    )
                }
                IconButton(onClick = { searchOpen = true }) {
                    Icon(Icons.Rounded.Search, contentDescription = "بحث", tint = palette.textPrimary)
                }
                IconButton(onClick = onOpenVault) {
                    Icon(Icons.Rounded.Lock, contentDescription = "الخزنة الخاصة", tint = palette.textPrimary)
                }
                IconButton(onClick = onImportFile) {
                    Icon(Icons.Rounded.Add, contentDescription = "فتح ملف", tint = palette.accent)
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "تحديث", tint = palette.textSecondary)
                }
            }
        }

        BorderlessFilterTabs(
            tabs = listOf("الكل", "قيد القراءة", "المفضلة", "PDF", "كتب ومستندات"),
            selectedIndex = filterIdx,
            palette = palette,
            onSelect = { filterIdx = it }
        )
        HorizontalDivider(color = palette.border, thickness = 1.dp)

        if (!hasPermission) {
            PermissionBanner(palette = palette, onRequestPerm = onRequestPerm)
        }

        if (isScanning) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = palette.accent,
                trackColor = palette.surface
            )
        }

        // Quick Resume Banner (ONLY when real reading history exists)
        if (resumeRecord != null && !searchOpen) {
            QuickResumeBanner(
                record = resumeRecord,
                palette = palette,
                onClick = { onOpenResume(resumeRecord) }
            )
        }

        if (filtered.isEmpty() && !isScanning) {
            EmptyStateView(
                icon = Icons.AutoMirrored.Rounded.MenuBook,
                title = if (docs.isEmpty()) "لا توجد كتب أو مستندات حالياً" else "لا توجد نتائج مطابقة",
                subtitle = if (docs.isEmpty()) {
                    "يدعم التطبيق PDF و EPUB و DOCX و TXT و RTF و FB2 و ODT و MD و HTML و MOBI و AZW3. افتح ملفاً يدوياً أو امنح إذن التخزين للفحص التلقائي."
                } else {
                    "جرّب البحث باسم آخر أو غيّر التبويب المختار."
                },
                palette = palette,
                actionLabel = if (docs.isEmpty()) "فتح ملف من الجهاز" else null,
                onAction = if (docs.isEmpty()) onImportFile else null
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(gridCols),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filtered, key = { it.uri }) { book ->
                    val (curP, totP) = store.getProgress(book.uri)
                    DocBookCard(
                        book = book,
                        currentPage = curP,
                        totalPages = totP,
                        isFav = favSet.contains(book.uri),
                        palette = palette,
                        onClick = { onOpenDoc(book) },
                        onMoreClick = { menuBook = book }
                    )
                }
            }
        }
    }

    // Book Options Bottom Sheet
    if (menuBook != null) {
        val b = menuBook!!
        val isFav = favSet.contains(b.uri)
        ModalBottomSheet(
            onDismissRequest = { menuBook = null },
            containerColor = palette.surface
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(b.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${b.ext} • ${formatFileSize(b.size)} • ${b.folder}", fontSize = 12.sp, color = palette.textSecondary)
                Spacer(modifier = Modifier.height(14.dp))
                SheetActionRow(
                    icon = if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    label = if (isFav) "إزالة من المفضلة" else "إضافة إلى المفضلة",
                    palette = palette,
                    onClick = { onToggleFav(b.uri); menuBook = null }
                )
                SheetActionRow(
                    icon = Icons.Rounded.Lock,
                    label = "نقل إلى الخزنة الخاصة",
                    palette = palette,
                    onClick = { onHideToVault(b.uri); menuBook = null }
                )
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun QuickResumeBanner(
    record: ResumeRecord,
    palette: RipAPalette,
    onClick: () -> Unit
) {
    val pct = if (record.total > 0) ((record.page.toFloat() / record.total.toFloat()) * 100).toInt().coerceIn(0, 100) else 0
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.border)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.accentSoft),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = palette.accent, modifier = Modifier.size(26.dp))
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("أكمل من حيث توقفت", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.accent)
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = record.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { pct / 100f },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                    color = palette.accent,
                    trackColor = palette.surfaceHigh
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "${record.page}/${record.total}",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textSecondary
            )
        }
    }
}

@Composable
private fun DocBookCard(
    book: DocBook,
    currentPage: Int,
    totalPages: Int,
    isFav: Boolean,
    palette: RipAPalette,
    onClick: () -> Unit,
    onMoreClick: () -> Unit
) {
    val context = LocalContext.current
    var thumb by remember(book.path) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(book.path) {
        if (book.ext == "PDF") {
            thumb = renderPdfThumbnail(context, File(book.path))
        }
    }

    val pct = if (totalPages > 0) ((currentPage.toFloat() / totalPages.toFloat()) * 100).toInt().coerceIn(0, 100) else 0

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.border)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
                    .background(palette.surfaceHigh),
                contentAlignment = Alignment.Center
            ) {
                if (thumb != null) {
                    Image(
                        bitmap = thumb!!.asImageBitmap(),
                        contentDescription = book.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = if (book.ext == "PDF") Icons.Rounded.PictureAsPdf else Icons.Rounded.Description,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(38.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(book.ext, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.textSecondary)
                    }
                }

                // Format Badge
                Surface(
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.72f)
                ) {
                    Text(
                        text = book.ext,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }

                // More Options Button
                IconButton(
                    onClick = onMoreClick,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                ) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "خيارات", tint = Color.White, modifier = Modifier.size(16.dp))
                }

                if (isFav) {
                    Icon(
                        Icons.Rounded.Favorite,
                        contentDescription = null,
                        tint = Color(0xFFEF4444),
                        modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).size(18.dp)
                    )
                }
            }

            Column(modifier = Modifier.padding(10.dp)) {
                Text(
                    text = book.name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 18.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text(formatFileSize(book.size), fontSize = 11.sp, color = palette.textSecondary)
                    if (pct > 0) {
                        Text("$pct%", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.accent)
                    }
                }
                if (pct > 0) {
                    Spacer(modifier = Modifier.height(5.dp))
                    LinearProgressIndicator(
                        progress = { pct / 100f },
                        modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape),
                        color = palette.accent,
                        trackColor = palette.surfaceHigh
                    )
                }
            }
        }
    }
}

// ==================== TAB 2: MANHWA / MANGA LIBRARY (MIHON STYLE) ====================
@Composable
fun ManhwaLibraryScreen(
    seriesList: List<ManhwaSeries>,
    store: RipAStore,
    palette: RipAPalette,
    gridCols: Int,
    hasPermission: Boolean,
    isScanning: Boolean,
    refreshTick: Int,
    onRequestPerm: () -> Unit,
    onRefresh: () -> Unit,
    onOpenVault: () -> Unit,
    onSelectSeries: (ManhwaSeries) -> Unit
) {
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var filterIdx by remember { mutableIntStateOf(0) }
    val favSet = remember(refreshTick) { store.getFavorites() }

    val filtered = remember(seriesList, searchQuery, filterIdx, favSet, refreshTick) {
        seriesList.filter { s ->
            val matchQ = searchQuery.isBlank() || s.series.contains(searchQuery, true)
            val matchF = when (filterIdx) {
                1 -> s.chapters.any { store.getProgress(it.uri).first > 0 }
                2 -> favSet.contains("series:${s.series}")
                else -> true
            }
            matchQ && matchF
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (searchOpen) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("ابحث عن مانهوا أو مانجا...", fontSize = 14.sp, color = palette.textSecondary) },
                    singleLine = true,
                    shape = CircleShape,
                    trailingIcon = {
                        IconButton(onClick = { searchQuery = ""; searchOpen = false }) {
                            Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = palette.textSecondary)
                        }
                    }
                )
            } else {
                Column(modifier = Modifier.weight(1f)) {
                    Text("مكتبة المانهوا والمانجا", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = palette.textPrimary)
                    Text(
                        text = if (seriesList.isEmpty()) "يدعم CBZ و CBR و CB7 و CBT و ZIP و RAR و 7Z و TAR ومجلدات Mihon" else "${seriesList.size} سلسلة محلية",
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { searchOpen = true }) {
                    Icon(Icons.Rounded.Search, contentDescription = "بحث", tint = palette.textPrimary)
                }
                IconButton(onClick = onOpenVault) {
                    Icon(Icons.Rounded.Lock, contentDescription = "الخزنة", tint = palette.textPrimary)
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "تحديث", tint = palette.textSecondary)
                }
            }
        }

        BorderlessFilterTabs(
            tabs = listOf("الكل", "قيد القراءة", "المفضلة"),
            selectedIndex = filterIdx,
            palette = palette,
            onSelect = { filterIdx = it }
        )
        HorizontalDivider(color = palette.border, thickness = 1.dp)

        if (!hasPermission) {
            PermissionBanner(palette = palette, onRequestPerm = onRequestPerm)
        }

        if (isScanning) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp), color = palette.accent, trackColor = palette.surface)
        }

        if (filtered.isEmpty() && !isScanning) {
            EmptyStateView(
                icon = Icons.Rounded.CollectionsBookmark,
                title = "لا توجد سلاسل مانهوا أو مانجا",
                subtitle = "ضع ملفات CBZ أو CBR أو CB7 أو CBT أو مجلدات Mihon في ذاكرة الهاتف وسيقوم التطبيق بجلب أغلفتها الرسمية وتنظيمها تلقائياً.",
                palette = palette
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(gridCols),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filtered, key = { it.series }) { series ->
                    ManhwaPosterCard(
                        series = series,
                        palette = palette,
                        onClick = { onSelectSeries(series) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ManhwaPosterCard(
    series: ManhwaSeries,
    palette: RipAPalette,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    var cover by remember(series.series) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(series.series) {
        cover = CoverMetaApi.loadManhwaCover(context, series)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.68f)
            .clip(RoundedCornerShape(16.dp))
            .background(palette.surfaceHigh)
            .border(1.dp, palette.border, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        if (cover != null) {
            Image(
                bitmap = cover!!.asImageBitmap(),
                contentDescription = series.series,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                Icons.Rounded.CollectionsBookmark,
                contentDescription = null,
                tint = palette.textSecondary,
                modifier = Modifier.align(Alignment.Center).size(36.dp)
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.45f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = 0.88f)
                    )
                )
        )

        Surface(
            modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
            shape = CircleShape,
            color = palette.accent
        ) {
            Text(
                text = "${series.chapters.size} فصل",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }

        Text(
            text = series.series,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp)
        )
    }
}

// ==================== SERIES DETAIL SCREEN ====================
@Composable
fun SeriesDetailScreen(
    series: ManhwaSeries,
    store: RipAStore,
    palette: RipAPalette,
    refreshTick: Int,
    onBack: () -> Unit,
    onToggleFav: () -> Unit,
    onHideToVault: () -> Unit,
    onOpenChapter: (ManhwaChapter) -> Unit
) {
    val context = LocalContext.current
    var cover by remember(series.series) { mutableStateOf<Bitmap?>(null) }
    val isFav = remember(refreshTick) { store.isFavorite("series:${series.series}") }

    LaunchedEffect(series.series) {
        cover = CoverMetaApi.loadManhwaCover(context, series)
    }

    val nextUnread = remember(series, refreshTick) {
        series.chapters.firstOrNull { ch ->
            val (p, t) = store.getProgress(ch.uri)
            t == 0 || p < t
        } ?: series.chapters.firstOrNull()
    }

    Column(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "رجوع", tint = palette.textPrimary)
            }
            Text(
                text = series.series,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onToggleFav) {
                Icon(
                    if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = "مفضلة",
                    tint = if (isFav) Color(0xFFEF4444) else palette.textSecondary
                )
            }
            IconButton(onClick = onHideToVault) {
                Icon(Icons.Rounded.Lock, contentDescription = "نقل للخزنة", tint = palette.textSecondary)
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .width(108.dp)
                            .height(156.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.surfaceHigh)
                    ) {
                        if (cover != null) {
                            Image(
                                bitmap = cover!!.asImageBitmap(),
                                contentDescription = series.series,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(series.series, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = palette.textPrimary)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("${series.chapters.size} فصل • ${series.source}", fontSize = 12.sp, color = palette.textSecondary)
                        if (series.genre.isNotBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(series.genre, fontSize = 12.sp, color = palette.accent, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        if (nextUnread != null) {
                            Button(
                                onClick = { onOpenChapter(nextUnread) },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color.White),
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("ابدأ القراءة", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                if (series.summary.isNotBlank()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(series.summary, fontSize = 13.sp, color = palette.textSecondary, lineHeight = 20.sp)
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text("الفصول", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
            }

            items(series.chapters, key = { it.uri }) { ch ->
                val (cur, tot) = store.getProgress(ch.uri)
                val done = tot > 0 && cur >= tot
                Surface(
                    modifier = Modifier.fillMaxWidth().clickable { onOpenChapter(ch) },
                    shape = RoundedCornerShape(14.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.border)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ch.title,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (done) palette.textSecondary else palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${ch.ext} • ${ch.pages} صفحة • ${formatFileSize(ch.size)}",
                                fontSize = 11.sp,
                                color = palette.textSecondary
                            )
                        }
                        if (done) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = "مقروء", tint = palette.accent, modifier = Modifier.size(18.dp))
                        } else if (cur > 0) {
                            Text("$cur/$tot", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.accent)
                        }
                    }
                }
            }
        }
    }
}

// ==================== UNIVERSAL READER SCREEN (PDF + EBOOKS + MANHWA + TTS + POMODORO + TRANSLATE + AUTO-CROP) ====================
@Composable
fun ReaderScreen(
    activity: FragmentActivity,
    doc: ActiveDoc,
    store: RipAStore,
    palette: RipAPalette,
    series: ManhwaSeries?,
    onRegisterVolumeHandler: (((Int) -> Boolean)?) -> Unit,
    onOpenChapter: (ManhwaChapter) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val engine = remember(doc.uri) { NativeDocEngine(context) }

    var isLoading by remember { mutableStateOf(true) }
    var pageCount by remember { mutableIntStateOf(0) }
    var isTextMode by remember { mutableStateOf(false) }
    var currentPage by remember { mutableIntStateOf(1) }

    // Reader preferences
    var barsVisible by remember { mutableStateOf(true) }
    var autoCrop by remember { mutableStateOf(store.autoCropMargins) }
    var eyeComfort by remember { mutableStateOf(store.eyeComfort) }
    var fontSizeSp by remember { mutableFloatStateOf(store.fontSizeSp) }
    var brightness by remember { mutableFloatStateOf(store.readerBrightness) }
    var colorMode by remember { mutableStateOf(store.readingColorMode) }

    // Sheets
    var showDisplaySheet by remember { mutableStateOf(false) }
    var showTranslateSheet by remember { mutableStateOf(false) }
    var translateQuery by remember { mutableStateOf("") }
    var translateResult by remember { mutableStateOf("") }
    var isTranslating by remember { mutableStateOf(false) }
    var showBookmarkDialog by remember { mutableStateOf(false) }
    var bookmarkNote by remember { mutableStateOf("") }

    // Pomodoro Timer (25:00 Focus / 05:00 Break)
    var showPomodoro by remember { mutableStateOf(false) }
    var pomoRunning by remember { mutableStateOf(false) }
    var pomoIsBreak by remember { mutableStateOf(false) }
    var pomoSeconds by remember { mutableIntStateOf(25 * 60) }

    // Offline Text-to-Speech (TTS)
    var ttsReady by remember { mutableStateOf(false) }
    var ttsSpeaking by remember { mutableStateOf(false) }
    var ttsSpeed by remember { mutableFloatStateOf(store.ttsSpeed) }
    val tts = remember {
        TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
            }
        }
    }

    val listState = rememberLazyListState()

    // Keep Screen On
    DisposableEffect(Unit) {
        if (store.keepScreenOn) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val lp = activity.window.attributes
            lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            activity.window.attributes = lp
            try { tts.stop(); tts.shutdown() } catch (_: Exception) {}
            engine.close()
        }
    }

    // Apply custom brightness
    LaunchedEffect(brightness) {
        val lp = activity.window.attributes
        lp.screenBrightness = if (brightness < 0f) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE else brightness.coerceIn(0.05f, 1.0f)
        activity.window.attributes = lp
    }

    // Pomodoro countdown loop
    LaunchedEffect(pomoRunning) {
        while (pomoRunning) {
            delay(1000)
            if (pomoSeconds > 0) {
                pomoSeconds--
            } else {
                pomoRunning = false
                if (!pomoIsBreak) {
                    store.incrementPomodoroSessions()
                    Toast.makeText(context, "أنهيت جلسة مذاكرة بومودورو! خذ استراحة 5 دقائق", Toast.LENGTH_LONG).show()
                    pomoIsBreak = true
                    pomoSeconds = 5 * 60
                } else {
                    Toast.makeText(context, "انتهت الاستراحة! جاهز لجلسة جديدة", Toast.LENGTH_SHORT).show()
                    pomoIsBreak = false
                    pomoSeconds = 25 * 60
                }
            }
        }
    }

    // Open document
    LaunchedEffect(doc.uri) {
        isLoading = true
        val count = engine.open(doc)
        pageCount = count
        isTextMode = engine.isTextMode
        val saved = store.getProgress(doc.uri).first
        val startIdx = if (saved in 1..count) saved - 1 else 0
        currentPage = (startIdx + 1).coerceAtLeast(1)
        isLoading = false
        if (!isTextMode && count > 0) {
            listState.scrollToItem(startIdx)
        }
    }

    // Save progress when page changes
    LaunchedEffect(currentPage, pageCount) {
        if (pageCount > 0 && !isLoading) {
            store.saveProgress(doc, currentPage, pageCount)
        }
    }

    // Track scroll page in image/PDF mode
    LaunchedEffect(listState.firstVisibleItemIndex, isTextMode, pageCount) {
        if (!isTextMode && pageCount > 0) {
            currentPage = (listState.firstVisibleItemIndex + 1).coerceIn(1, pageCount)
        }
    }

    // Volume keys page navigation
    LaunchedEffect(pageCount, isTextMode, currentPage) {
        if (store.volumeKeysNav) {
            onRegisterVolumeHandler { keyCode ->
                if (pageCount <= 0) return@onRegisterVolumeHandler false
                val next = if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
                    (currentPage + 1).coerceAtMost(pageCount)
                } else {
                    (currentPage - 1).coerceAtLeast(1)
                }
                currentPage = next
                if (!isTextMode) {
                    scope.launch { listState.animateScrollToItem(next - 1) }
                }
                true
            }
        } else {
            onRegisterVolumeHandler(null)
        }
    }

    BackHandler { onClose() }

    val readerBg = when (colorMode) {
        ReadingColorMode.AMOLED -> Color(0xFF000000)
        ReadingColorMode.NIGHT -> Color(0xFF14161D)
        ReadingColorMode.SEPIA -> Color(0xFFF4ECD8)
        ReadingColorMode.DAY -> Color(0xFFFAFAFA)
    }
    val readerFg = when (colorMode) {
        ReadingColorMode.AMOLED, ReadingColorMode.NIGHT -> Color(0xFFEAECEF)
        ReadingColorMode.SEPIA -> Color(0xFF3E3224)
        ReadingColorMode.DAY -> Color(0xFF16181D)
    }

    val pdfColorFilter = when {
        doc.isManhwa -> null
        colorMode == ReadingColorMode.AMOLED || colorMode == ReadingColorMode.NIGHT -> ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    -1f, 0f, 0f, 0f, 255f,
                    0f, -1f, 0f, 0f, 255f,
                    0f, 0f, -1f, 0f, 255f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
        colorMode == ReadingColorMode.SEPIA -> ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    0.96f, 0f, 0f, 0f, 0f,
                    0f, 0.91f, 0f, 0f, 0f,
                    0f, 0f, 0.78f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
        else -> null
    }

    fun speakCurrentTextPage() {
        if (!ttsReady) {
            Toast.makeText(context, "محرك النطق الصوتي غير جاهز بعد", Toast.LENGTH_SHORT).show()
            return
        }
        if (ttsSpeaking) {
            tts.stop()
            ttsSpeaking = false
            return
        }
        val text = if (isTextMode) engine.getTextPage(currentPage - 1) else ""
        if (text.isBlank()) {
            Toast.makeText(context, "القارئ الصوتي يعمل مع الكتب النصية (EPUB, DOCX, TXT, MOBI, HTML, MD)", Toast.LENGTH_SHORT).show()
            return
        }
        val isAr = text.any { it in '\u0600'..'\u06FF' }
        tts.language = if (isAr) Locale("ar") else Locale.US
        tts.setSpeechRate(ttsSpeed)
        tts.speak(text.take(3800), TextToSpeech.QUEUE_FLUSH, null, "ripa_tts_${currentPage}")
        ttsSpeaking = true
    }

    fun runTranslate(word: String) {
        val clean = word.trim().trim(',', '.', ';', ':', '!', '?', '"', '\'', '(', ')', '«', '»', '،', '؛')
        if (clean.isBlank()) return
        translateQuery = clean
        translateResult = ""
        showTranslateSheet = true
        scope.launch {
            isTranslating = true
            translateResult = QuickTranslateApi.translate(clean)
            isTranslating = false
        }
    }

    // Chapter navigation helpers for Manhwa
    val chIndex = series?.chapters?.indexOfFirst { it.uri == doc.uri } ?: -1
    val prevChapter = if (series != null && chIndex > 0) series.chapters[chIndex - 1] else null
    val nextChapter = if (series != null && chIndex in 0 until series.chapters.size - 1) series.chapters[chIndex + 1] else null

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(readerBg)
            .pointerInput(Unit) {
                detectTapGestures(onTap = { barsVisible = !barsVisible })
            }
    ) {
        if (isLoading) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center), color = palette.accent)
        } else if (pageCount == 0) {
            EmptyStateView(
                icon = Icons.Rounded.Description,
                title = "تعذر فتح هذا الملف",
                subtitle = "تأكد أن الملف غير محمي بكلمة مرور أو تالف.",
                palette = palette,
                actionLabel = "رجوع",
                onAction = onClose
            )
        } else if (isTextMode) {
            // Reflowable Text Reader (EPUB, DOCX, TXT, RTF, FB2, ODT, MD, HTML, MOBI, AZW3)
            val pageText = engine.getTextPage(currentPage - 1)
            val paragraphs = remember(pageText) { pageText.split("\n\n").filter { it.isNotBlank() } }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 72.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                paragraphs.forEach { para ->
                    // Interactive Tap-to-Translate word flow
                    val words = remember(para) { para.split(Regex("\\s+")).filter { it.isNotBlank() } }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        words.forEach { w ->
                            Text(
                                text = w,
                                fontSize = fontSizeSp.sp,
                                lineHeight = (fontSizeSp * 1.65f).sp,
                                color = readerFg,
                                modifier = Modifier.clickable { runTranslate(w) }
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    OutlinedButton(
                        onClick = { if (currentPage > 1) currentPage-- },
                        enabled = currentPage > 1,
                        shape = CircleShape
                    ) {
                        Text("السابق")
                    }
                    Text("$currentPage / $pageCount", color = palette.textSecondary, modifier = Modifier.align(Alignment.CenterVertically))
                    Button(
                        onClick = { if (currentPage < pageCount) currentPage++ },
                        enabled = currentPage < pageCount,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
                    ) {
                        Text("التالي", color = Color.White)
                    }
                }
            }
        } else {
            // PDF & Manhwa Image Reader
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(if (doc.isManhwa) 0.dp else 8.dp)
            ) {
                items(pageCount) { idx ->
                    ReaderImagePageItem(
                        engine = engine,
                        pageIndex = idx,
                        autoCrop = autoCrop,
                        colorFilter = pdfColorFilter
                    )
                }
                if (nextChapter != null) {
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Button(
                                onClick = { onOpenChapter(nextChapter) },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color.White)
                            ) {
                                Text("الفصل التالي: ${nextChapter.title}", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // Eye Comfort Warm Filter Overlay
        if (eyeComfort) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x28FF9800))
            )
        }

        // Top Floating Toolbar
        AnimatedVisibility(
            visible = barsVisible,
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.surface.copy(alpha = 0.95f))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "رجوع", tint = palette.textPrimary)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = doc.title,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${doc.ext} • صفحة $currentPage من $pageCount",
                            fontSize = 11.sp,
                            color = palette.textSecondary
                        )
                    }
                    if (!doc.isManhwa) {
                        IconButton(onClick = { showPomodoro = !showPomodoro }) {
                            Icon(
                                Icons.Rounded.Timer,
                                contentDescription = "مؤقت بومودورو",
                                tint = if (showPomodoro || pomoRunning) palette.accent else palette.textPrimary
                            )
                        }
                        IconButton(onClick = { speakCurrentTextPage() }) {
                            Icon(
                                if (ttsSpeaking) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = "قراءة صوتية",
                                tint = if (ttsSpeaking) palette.accent else palette.textPrimary
                            )
                        }
                        IconButton(onClick = { showTranslateSheet = true }) {
                            Icon(Icons.Rounded.Translate, contentDescription = "ترجمة فورية", tint = palette.textPrimary)
                        }
                    }
                    IconButton(onClick = { showBookmarkDialog = true }) {
                        Icon(Icons.Rounded.BookmarkBorder, contentDescription = "إشارة مرجعية", tint = palette.textPrimary)
                    }
                    IconButton(onClick = { showDisplaySheet = true }) {
                        Icon(Icons.Rounded.Tune, contentDescription = "إعدادات العرض", tint = palette.textPrimary)
                    }
                }

                // Pomodoro Pill Bar
                if (showPomodoro) {
                    val mins = pomoSeconds / 60
                    val secs = pomoSeconds % 60
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                            .clip(CircleShape)
                            .background(palette.surfaceHigh)
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Timer, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${if (pomoIsBreak) "استراحة" else "تركيز"}  %02d:%02d".format(mins, secs),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.textPrimary
                            )
                        }
                        Row {
                            TextButton(onClick = { pomoRunning = !pomoRunning }) {
                                Text(if (pomoRunning) "إيقاف" else "ابدأ", color = palette.accent, fontWeight = FontWeight.Bold)
                            }
                            TextButton(onClick = {
                                pomoRunning = false
                                pomoIsBreak = false
                                pomoSeconds = 25 * 60
                            }) {
                                Text("إعادة", color = palette.textSecondary)
                            }
                        }
                    }
                }

                // TTS Speed Strip when speaking
                if (ttsSpeaking) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("سرعة القارئ الصوتي", fontSize = 12.sp, color = palette.textSecondary)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(1.0f, 1.25f, 1.5f, 1.75f, 2.0f).forEach { sp ->
                                val active = ttsSpeed == sp
                                Surface(
                                    shape = CircleShape,
                                    color = if (active) palette.accent else palette.surfaceHigh,
                                    modifier = Modifier.clickable {
                                        ttsSpeed = sp
                                        store.ttsSpeed = sp
                                        tts.setSpeechRate(sp)
                                    }
                                ) {
                                    Text(
                                        text = "${sp}x",
                                        fontSize = 11.sp,
                                        color = if (active) Color.White else palette.textPrimary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom Scrubber & Chapter Controls
        AnimatedVisibility(
            visible = barsVisible && pageCount > 0,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = palette.surface.copy(alpha = 0.95f)
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (prevChapter != null) {
                            IconButton(onClick = { onOpenChapter(prevChapter) }) {
                                Icon(Icons.Rounded.SkipPrevious, contentDescription = "الفصل السابق", tint = palette.textPrimary)
                            }
                        }
                        Text("$currentPage", fontSize = 12.sp, color = palette.textSecondary)
                        Slider(
                            value = currentPage.toFloat(),
                            onValueChange = { v ->
                                val target = v.toInt().coerceIn(1, pageCount)
                                currentPage = target
                                if (!isTextMode) {
                                    scope.launch { listState.scrollToItem(target - 1) }
                                }
                            },
                            valueRange = 1f..pageCount.coerceAtLeast(2).toFloat(),
                            enabled = pageCount > 1,
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                            colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.accent)
                        )
                        Text("$pageCount", fontSize = 12.sp, color = palette.textSecondary)
                        if (nextChapter != null) {
                            IconButton(onClick = { onOpenChapter(nextChapter) }) {
                                Icon(Icons.Rounded.SkipNext, contentDescription = "الفصل التالي", tint = palette.textPrimary)
                            }
                        }
                    }
                }
            }
        }
    }

    // Reader Display Settings Bottom Sheet
    if (showDisplaySheet) {
        ModalBottomSheet(onDismissRequest = { showDisplaySheet = false }, containerColor = palette.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text("إعدادات القراءة والعرض", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                Spacer(modifier = Modifier.height(14.dp))

                // Color Modes
                Text("وضع ألوان الصفحة", fontSize = 13.sp, color = palette.textSecondary)
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    ReadingColorMode.entries.forEach { m ->
                        val sel = colorMode == m
                        Surface(
                            modifier = Modifier.weight(1f).clickable {
                                colorMode = m
                                store.readingColorMode = m
                            },
                            shape = CircleShape,
                            color = if (sel) palette.accent else palette.surfaceHigh
                        ) {
                            Text(
                                text = m.label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (sel) Color.White else palette.textPrimary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                // Brightness
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Brightness6, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("السطوع المخصص", fontSize = 13.sp, color = palette.textPrimary)
                    Spacer(modifier = Modifier.weight(1f))
                    TextButton(onClick = { brightness = -1f; store.readerBrightness = -1f }) {
                        Text("تلقائي", fontSize = 12.sp, color = palette.accent)
                    }
                }
                Slider(
                    value = if (brightness < 0f) 0.5f else brightness,
                    onValueChange = { brightness = it; store.readerBrightness = it },
                    valueRange = 0.05f..1.0f,
                    colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.accent)
                )

                // Font Size (for text formats)
                if (isTextMode) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.FormatSize, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("حجم الخط: ${fontSizeSp.toInt()}", fontSize = 13.sp, color = palette.textPrimary)
                    }
                    Slider(
                        value = fontSizeSp,
                        onValueChange = { fontSizeSp = it; store.fontSizeSp = it },
                        valueRange = 14f..28f,
                        colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.accent)
                    )
                }

                // Toggles
                ReaderToggleRow("قص الهوامش البيضاء تلقائياً", Icons.Rounded.Crop, autoCrop, palette) {
                    autoCrop = it
                    store.autoCropMargins = it
                }
                ReaderToggleRow("فلتر حماية العين الدافئ", Icons.Rounded.RemoveRedEye, eyeComfort, palette) {
                    eyeComfort = it
                    store.eyeComfort = it
                }
                Spacer(modifier = Modifier.height(22.dp))
            }
        }
    }

    // Tap-to-Translate Quick Dictionary Sheet
    if (showTranslateSheet) {
        ModalBottomSheet(onDismissRequest = { showTranslateSheet = false }, containerColor = palette.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
                Text("الترجمة الفورية والقاموس", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                Spacer(modifier = Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = translateQuery,
                        onValueChange = { translateQuery = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("اكتب كلمة للترجمة...", fontSize = 13.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { runTranslate(translateQuery) },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color.White)
                    ) {
                        Text("ترجمة")
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                if (isTranslating) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = palette.accent)
                } else if (translateResult.isNotBlank()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = palette.surfaceHigh
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(translateQuery, fontSize = 13.sp, color = palette.textSecondary)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(translateResult, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = {
                            store.addVocabulary(translateQuery, translateResult, doc.title)
                            Toast.makeText(context, "تم حفظ الكلمة في القاموس", Toast.LENGTH_SHORT).show()
                            showTranslateSheet = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color.White)
                    ) {
                        Text("حفظ في قائمة القاموس", fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(modifier = Modifier.height(22.dp))
            }
        }
    }

    // Bookmark Dialog
    if (showBookmarkDialog) {
        AlertDialog(
            onDismissRequest = { showBookmarkDialog = false },
            containerColor = palette.surface,
            title = { Text("حفظ إشارة مرجعية", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("الصفحة $currentPage من ${doc.title}", fontSize = 13.sp, color = palette.textSecondary)
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = bookmarkNote,
                        onValueChange = { bookmarkNote = it },
                        placeholder = { Text("ملاحظة اختيارية...", fontSize = 13.sp) },
                        singleLine = false,
                        maxLines = 3
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        store.addBookmark(
                            BookmarkItem(
                                id = md5Hex("${doc.uri}_$currentPage"),
                                uri = doc.uri,
                                path = doc.path,
                                title = doc.title,
                                ext = doc.ext,
                                isManhwa = doc.isManhwa,
                                isDir = doc.isDir,
                                page = currentPage,
                                note = bookmarkNote.trim(),
                                timestamp = System.currentTimeMillis()
                            )
                        )
                        bookmarkNote = ""
                        showBookmarkDialog = false
                        Toast.makeText(context, "تم حفظ الإشارة المرجعية", Toast.LENGTH_SHORT).show()
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color.White)
                ) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { showBookmarkDialog = false }) { Text("إلغاء", color = palette.textSecondary) }
            }
        )
    }
}

@Composable
private fun ReaderToggleRow(
    label: String,
    icon: ImageVector,
    checked: Boolean,
    palette: RipAPalette,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Text(label, fontSize = 14.sp, color = palette.textPrimary, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = palette.accent)
        )
    }
}

@Composable
private fun ReaderImagePageItem(
    engine: NativeDocEngine,
    pageIndex: Int,
    autoCrop: Boolean,
    colorFilter: ColorFilter?
) {
    var bmp by remember(engine.docId, pageIndex, autoCrop) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(engine.docId, pageIndex, autoCrop) {
        bmp = engine.renderImagePage(pageIndex, maxWidth = 1440, autoCrop = autoCrop)
    }

    if (bmp != null) {
        val ratio = (bmp!!.width.toFloat() / bmp!!.height.toFloat()).coerceIn(0.25f, 3.0f)
        Image(
            bitmap = bmp!!.asImageBitmap(),
            contentDescription = "صفحة ${pageIndex + 1}",
            contentScale = ContentScale.FillWidth,
            colorFilter = colorFilter,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
        )
    } else {
        Box(
            modifier = Modifier.fillMaxWidth().height(420.dp),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
        }
    }
}

// ==================== TAB 3: READING STATS (100% REAL DATA ONLY) ====================
@Composable
fun StatsScreen(
    store: RipAStore,
    palette: RipAPalette,
    docsCount: Int,
    seriesCount: Int,
    refreshTick: Int,
    onOpenBookmark: (BookmarkItem) -> Unit,
    onDeleteBookmark: (String) -> Unit,
    onDeleteVocab: (String) -> Unit
) {
    var subTab by remember { mutableIntStateOf(0) } // 0: النشاط, 1: الإشارات المرجعية, 2: القاموس

    val totalPages = remember(refreshTick) { store.getTotalPagesRead() }
    val streak = remember(refreshTick) { store.computeStreakDays() }
    val pomoSessions = remember(refreshTick) { store.getPomodoroSessions() }
    val bookmarks = remember(refreshTick) { store.getBookmarks() }
    val vocabList = remember(refreshTick) { store.getVocabulary() }
    val last7 = remember(refreshTick) { last7DayKeys().map { (k, lbl) -> lbl to store.getPagesForDay(k) } }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text("الإحصائيات والنشاط", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = palette.textPrimary)
            Text("سجل قراءتك الحقيقي ومحفوظاتك", fontSize = 12.sp, color = palette.textSecondary)
        }

        BorderlessFilterTabs(
            tabs = listOf("النشاط", "الإشارات (${bookmarks.size})", "القاموس (${vocabList.size})"),
            selectedIndex = subTab,
            palette = palette,
            onSelect = { subTab = it }
        )
        HorizontalDivider(color = palette.border, thickness = 1.dp)

        when (subTab) {
            0 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            StatMetricCard("سلسلة القراءة", "$streak يوم", Icons.Rounded.LocalFireDepartment, palette, Modifier.weight(1f))
                            StatMetricCard("الصفحات المقروءة", "$totalPages", Icons.Rounded.AutoStories, palette, Modifier.weight(1f))
                        }
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            StatMetricCard("جلسات بومودورو", "$pomoSessions", Icons.Rounded.Timer, palette, Modifier.weight(1f))
                            StatMetricCard("ملفات المكتبة", "${docsCount + seriesCount}", Icons.Rounded.CollectionsBookmark, palette, Modifier.weight(1f))
                        }
                    }
                    item {
                        // 7-day real activity bar chart
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = palette.surface,
                            border = BorderStroke(1.dp, palette.border)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text("النشاط الأسبوعي (صفحات)", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                                Spacer(modifier = Modifier.height(16.dp))
                                val maxVal = (last7.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
                                Row(
                                    modifier = Modifier.fillMaxWidth().height(130.dp),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                    verticalAlignment = Alignment.Bottom
                                ) {
                                    last7.forEach { (dayLabel, count) ->
                                        val frac = (count.toFloat() / maxVal.toFloat()).coerceIn(0.05f, 1f)
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text(
                                                text = if (count > 0) "$count" else "",
                                                fontSize = 10.sp,
                                                color = palette.textSecondary
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Box(
                                                modifier = Modifier
                                                    .width(22.dp)
                                                    .height((90f * if (count > 0) frac else 0.08f).dp)
                                                    .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                                    .background(if (count > 0) palette.accent else palette.surfaceHigh)
                                            )
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(dayLabel, fontSize = 11.sp, color = palette.textSecondary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                if (bookmarks.isEmpty()) {
                    EmptyStateView(
                        icon = Icons.Rounded.BookmarkBorder,
                        title = "لا توجد إشارات مرجعية بعد",
                        subtitle = "اضغط على أيقونة الإشارة المرجعية أثناء القراءة لحفظ الصفحات والملاحظات المهمة هنا.",
                        palette = palette
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(bookmarks, key = { it.id }) { bm ->
                            Surface(
                                modifier = Modifier.fillMaxWidth().clickable { onOpenBookmark(bm) },
                                shape = RoundedCornerShape(16.dp),
                                color = palette.surface,
                                border = BorderStroke(1.dp, palette.border)
                            ) {
                                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(bm.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("صفحة ${bm.page} • ${bm.ext}", fontSize = 12.sp, color = palette.accent)
                                        if (bm.note.isNotBlank()) {
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(bm.note, fontSize = 12.sp, color = palette.textSecondary)
                                        }
                                    }
                                    IconButton(onClick = { onDeleteBookmark(bm.id) }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "حذف", tint = palette.textSecondary)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            2 -> {
                if (vocabList.isEmpty()) {
                    EmptyStateView(
                        icon = Icons.Rounded.Translate,
                        title = "قاموسك الشخصي فارغ حالياً",
                        subtitle = "اضغط على أي كلمة أثناء القراءة لترجمتها وحفظها هنا للمراجعة لاحقاً.",
                        palette = palette
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(vocabList, key = { it.id }) { v ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = palette.surface,
                                border = BorderStroke(1.dp, palette.border)
                            ) {
                                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(v.word, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                                        Text(v.translation, fontSize = 14.sp, color = palette.accent, fontWeight = FontWeight.SemiBold)
                                        if (v.sourceTitle.isNotBlank()) {
                                            Text(v.sourceTitle, fontSize = 11.sp, color = palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    IconButton(onClick = { onDeleteVocab(v.id) }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "حذف", tint = palette.textSecondary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatMetricCard(
    label: String,
    value: String,
    icon: ImageVector,
    palette: RipAPalette,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.border)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Icon(icon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.height(10.dp))
            Text(value, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = palette.textPrimary)
            Spacer(modifier = Modifier.height(2.dp))
            Text(label, fontSize = 12.sp, color = palette.textSecondary)
        }
    }
}

// ==================== TAB 4: SETTINGS SCREEN (CLEAN SPACING & ALIGNMENT) ====================
@Composable
fun SettingsScreen(
    store: RipAStore,
    palette: RipAPalette,
    themeMode: ThemeMode,
    accentPreset: AccentPreset,
    gridCols: Int,
    onThemeChange: (ThemeMode) -> Unit,
    onAccentChange: (AccentPreset) -> Unit,
    onGridColsChange: (Int) -> Unit,
    onIncognitoChange: (Boolean) -> Unit,
    onOpenVault: () -> Unit,
    onChangeVaultPin: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onClearCache: () -> Unit
) {
    val context = LocalContext.current
    var volumeKeys by remember { mutableStateOf(store.volumeKeysNav) }
    var keepScreenOn by remember { mutableStateOf(store.keepScreenOn) }
    var autoCrop by remember { mutableStateOf(store.autoCropMargins) }
    var eyeComfort by remember { mutableStateOf(store.eyeComfort) }
    var incognito by remember { mutableStateOf(store.incognitoMode) }
    var vaultBio by remember { mutableStateOf(store.vaultBiometricEnabled) }
    var cacheBytes by remember { mutableLongStateOf(calculateCacheSizeBytes(context)) }

    var editingTracker by remember { mutableStateOf<Pair<String, String>?>(null) }
    var trackerInput by remember { mutableStateOf("") }
    var trackerTick by remember { mutableIntStateOf(0) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text("الإعدادات", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = palette.textPrimary)
                Text("تخصيص المظهر والقارئ والنسخ الاحتياطي", fontSize = 12.sp, color = palette.textSecondary)
            }
        }

        // 1) Appearance Card
        item {
            SettingsGroupCard("المظهر والألوان", palette) {
                Text("وضع الشاشة", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.textSecondary)
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    ThemeMode.entries.forEach { m ->
                        val sel = themeMode == m
                        Surface(
                            modifier = Modifier.weight(1f).clickable { onThemeChange(m) },
                            shape = CircleShape,
                            color = if (sel) palette.accent else palette.surfaceHigh
                        ) {
                            Text(
                                text = m.label,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (sel) Color.White else palette.textPrimary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 9.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Text("لون التمييز", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.textSecondary)
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    AccentPreset.entries.forEach { preset ->
                        val sel = accentPreset == preset
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.clickable { onAccentChange(preset) }
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(preset.color)
                                    .border(
                                        width = if (sel) 2.5.dp else 0.dp,
                                        color = if (sel) palette.textPrimary else Color.Transparent,
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (sel) Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(preset.label, fontSize = 11.sp, color = palette.textSecondary)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = palette.border)
                Spacer(modifier = Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.GridView, contentDescription = null, tint = palette.accent, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Text("أعمدة شبكة المكتبة", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary, modifier = Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(2, 3).forEach { cols ->
                            val sel = gridCols == cols
                            Surface(
                                shape = CircleShape,
                                color = if (sel) palette.accent else palette.surfaceHigh,
                                modifier = Modifier.clickable { onGridColsChange(cols) }
                            ) {
                                Text(
                                    text = "$cols",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (sel) Color.White else palette.textPrimary,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2) Reader Controls Card
        item {
            SettingsGroupCard("خيارات القارئ", palette) {
                SettingsSwitchRow(
                    icon = Icons.AutoMirrored.Rounded.VolumeUp,
                    title = "التقليب بأزرار الصوت",
                    subtitle = "استخدام زري رفع وخفض الصوت للتنقل بين الصفحات",
                    checked = volumeKeys,
                    palette = palette,
                    onCheckedChange = { volumeKeys = it; store.volumeKeysNav = it }
                )
                HorizontalDivider(color = palette.border, modifier = Modifier.padding(vertical = 8.dp))
                SettingsSwitchRow(
                    icon = Icons.Rounded.Brightness6,
                    title = "إبقاء الشاشة مضاءة",
                    subtitle = "منع انطفاء الشاشة تلقائياً أثناء القراءة",
                    checked = keepScreenOn,
                    palette = palette,
                    onCheckedChange = { keepScreenOn = it; store.keepScreenOn = it }
                )
                HorizontalDivider(color = palette.border, modifier = Modifier.padding(vertical = 8.dp))
                SettingsSwitchRow(
                    icon = Icons.Rounded.Crop,
                    title = "قص الهوامش البيضاء تلقائياً",
                    subtitle = "تكبير محتوى صفحات PDF والمانهوا بإزالة الحواف الفارغة",
                    checked = autoCrop,
                    palette = palette,
                    onCheckedChange = { autoCrop = it; store.autoCropMargins = it }
                )
                HorizontalDivider(color = palette.border, modifier = Modifier.padding(vertical = 8.dp))
                SettingsSwitchRow(
                    icon = Icons.Rounded.RemoveRedEye,
                    title = "فلتر حماية العين",
                    subtitle = "طبقة دافئة مريحة للعين أثناء القراءة الليلية",
                    checked = eyeComfort,
                    palette = palette,
                    onCheckedChange = { eyeComfort = it; store.eyeComfort = it }
                )
                HorizontalDivider(color = palette.border, modifier = Modifier.padding(vertical = 8.dp))
                SettingsSwitchRow(
                    icon = Icons.Rounded.VisibilityOff,
                    title = "وضع التصفح الخفي",
                    subtitle = "إيقاف تسجيل سجل القراءة والإحصائيات مؤقتاً",
                    checked = incognito,
                    palette = palette,
                    onCheckedChange = { incognito = it; onIncognitoChange(it) }
                )
            }
        }

        // 3) Private Vault Card
        item {
            SettingsGroupCard("الخزنة الخاصة والخصوصية", palette) {
                SettingsActionRow(
                    icon = Icons.Rounded.Lock,
                    title = "فتح الخزنة الخاصة",
                    subtitle = "عرض الكتب والسلاسل المخفية المحمية برمز أو بصمة",
                    palette = palette,
                    onClick = onOpenVault
                )
                HorizontalDivider(color = palette.border, modifier = Modifier.padding(vertical = 8.dp))
                SettingsActionRow(
                    icon = Icons.Rounded.Shield,
                    title = if (store.hasVaultPin()) "تغيير رمز PIN للخزنة" else "تعيين رمز PIN للخزنة",
                    subtitle = "رمز من 4 أرقام لحماية ملفاتك الخاصة",
                    palette = palette,
                    onClick = onChangeVaultPin
                )
                HorizontalDivider(color = palette.border, modifier = Modifier.padding(vertical = 8.dp))
                SettingsSwitchRow(
                    icon = Icons.Rounded.Fingerprint,
                    title = "فتح الخزنة بالبصمة",
                    subtitle = "استخدام بصمة الهاتف قبل طلب رمز PIN",
                    checked = vaultBio,
                    palette = palette,
                    onCheckedChange = { vaultBio = it; store.vaultBiometricEnabled = it }
                )
            }
        }

        // 4) Trackers Card (AniList, MyAnimeList, Kitsu, MangaUpdates)
        item {
            SettingsGroupCard("متتبعات القراءة (Trackers)", palette) {
                val trackers = listOf(
                    "anilist" to "AniList",
                    "mal" to "MyAnimeList",
                    "kitsu" to "Kitsu",
                    "mangaupdates" to "MangaUpdates"
                )
                trackers.forEachIndexed { idx, (id, name) ->
                    val savedUser = remember(trackerTick) { store.getTrackerUser(id) }
                    SettingsActionRow(
                        icon = Icons.Rounded.Sync,
                        title = name,
                        subtitle = if (savedUser.isBlank()) "غير مرتبط — اضغط لربط حسابك" else "مرتبط: @$savedUser",
                        palette = palette,
                        onClick = {
                            trackerInput = savedUser
                            editingTracker = id to name
                        }
                    )
                    if (idx < trackers.lastIndex) {
                        HorizontalDivider(color = palette.border, modifier = Modifier.padding(vertical = 8.dp))
                    }
                }
            }
        }

        // 5) Data & Backup Card
        item {
            SettingsGroupCard("التخزين والنسخ الاحتياطي", palette) {
                SettingsActionRow(
                    icon = Icons.Rounded.Backup,
                    title = "تصدير نسخة احتياطية JSON",
                    subtitle = "حفظ تقدم القراءة والمفضلة والإشارات والقاموس والإعدادات",
                    palette = palette,
                    onClick = onExportBackup
                )
                HorizontalDivider(color = palette.border, modifier = Modifier.padding(vertical = 8.dp))
                SettingsActionRow(
                    icon = Icons.Rounded.Restore,
                    title = "استعادة نسخة احتياطية JSON",
                    subtitle = "استرجاع بياناتك وإعداداتك من ملف محفوظ",
                    palette = palette,
                    onClick = onImportBackup
                )
                HorizontalDivider(color = palette.border, modifier = Modifier.padding(vertical = 8.dp))
                SettingsActionRow(
                    icon = Icons.Rounded.DeleteOutline,
                    title = "مسح الكاش والصور المؤقتة",
                    subtitle = "المساحة المستخدمة حالياً: ${formatFileSize(cacheBytes)}",
                    palette = palette,
                    onClick = {
                        onClearCache()
                        cacheBytes = calculateCacheSizeBytes(context)
                    }
                )
            }
        }

        // 6) About Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.border)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Info, contentDescription = null, tint = palette.accent, modifier = Modifier.size(22.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text("RIP_A v5.0 Pro", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                        Text("Native Kotlin + Jetpack Compose • AMOLED Edition", fontSize = 12.sp, color = palette.textSecondary)
                    }
                }
            }
        }
    }

    // Tracker Username Dialog
    if (editingTracker != null) {
        val (id, name) = editingTracker!!
        AlertDialog(
            onDismissRequest = { editingTracker = null },
            containerColor = palette.surface,
            title = { Text("ربط حساب $name", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = trackerInput,
                    onValueChange = { trackerInput = it },
                    placeholder = { Text("اسم المستخدم في $name", fontSize = 13.sp) },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        store.setTrackerUser(id, trackerInput)
                        trackerTick++
                        editingTracker = null
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color.White)
                ) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { editingTracker = null }) { Text("إلغاء", color = palette.textSecondary) }
            }
        )
    }
}

@Composable
private fun SettingsGroupCard(
    title: String,
    palette: RipAPalette,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.border)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.accent)
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    palette: RipAPalette,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
            Text(subtitle, fontSize = 12.sp, color = palette.textSecondary, lineHeight = 17.sp)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = palette.accent)
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    palette: RipAPalette,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
            Text(subtitle, fontSize = 12.sp, color = palette.textSecondary, lineHeight = 17.sp)
        }
        Icon(Icons.Rounded.ChevronLeft, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    palette: RipAPalette,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.width(14.dp))
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
    }
}

// ==================== PRIVATE VAULT PIN DIALOG & SCREEN ====================
@Composable
private fun VaultPinDialog(
    isSetup: Boolean,
    palette: RipAPalette,
    onDismiss: () -> Unit,
    onSubmitPin: (String) -> Boolean
) {
    var pin by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = {
            Text(
                text = if (isSetup) "تعيين رمز الخزنة الخاصة" else "إدخال رمز الخزنة الخاصة",
                color = palette.textPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = if (isSetup) "اختر رمزاً من 4 أرقام لحماية ملفاتك المخفية" else "أدخل الرمز المكون من 4 أرقام",
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (i in 0 until 4) {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(if (i < pin.length) palette.accent else palette.surfaceHigh)
                        )
                    }
                }
                if (errorMsg.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(errorMsg, fontSize = 12.sp, color = Color(0xFFEF4444))
                }
                Spacer(modifier = Modifier.height(16.dp))
                val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("", "0", "DEL"))
                rows.forEach { row ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(vertical = 4.dp)
                    ) {
                        row.forEach { key ->
                            if (key.isEmpty()) {
                                Spacer(modifier = Modifier.size(54.dp))
                            } else {
                                Surface(
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            errorMsg = ""
                                            if (key == "DEL") {
                                                if (pin.isNotEmpty()) pin = pin.dropLast(1)
                                            } else if (pin.length < 4) {
                                                pin += key
                                                if (pin.length == 4) {
                                                    val ok = onSubmitPin(pin)
                                                    if (!ok) {
                                                        errorMsg = "الرمز غير صحيح"
                                                        pin = ""
                                                    }
                                                }
                                            }
                                        },
                                    shape = CircleShape,
                                    color = palette.surfaceHigh
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (key == "DEL") {
                                            Icon(Icons.Rounded.Backspace, contentDescription = "مسح", tint = palette.textPrimary, modifier = Modifier.size(20.dp))
                                        } else {
                                            Text(key, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء", color = palette.textSecondary) }
        }
    )
}

@Composable
private fun PrivateVaultScreen(
    palette: RipAPalette,
    hiddenDocs: List<DocBook>,
    hiddenSeries: List<ManhwaSeries>,
    onBack: () -> Unit,
    onOpenDoc: (DocBook) -> Unit,
    onOpenSeries: (ManhwaSeries) -> Unit,
    onUnhideDoc: (String) -> Unit,
    onUnhideSeries: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "رجوع", tint = palette.textPrimary)
            }
            Icon(Icons.Rounded.LockOpen, contentDescription = null, tint = palette.accent, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("الخزنة الخاصة", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = palette.textPrimary)
        }
        HorizontalDivider(color = palette.border)

        if (hiddenDocs.isEmpty() && hiddenSeries.isEmpty()) {
            EmptyStateView(
                icon = Icons.Rounded.Lock,
                title = "الخزنة الخاصة فارغة",
                subtitle = "لإخفاء أي كتاب أو سلسلة مانهوا، افتح خيارات الملف واختر (نقل إلى الخزنة الخاصة).",
                palette = palette
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(hiddenDocs, key = { it.uri }) { b ->
                    Surface(
                        modifier = Modifier.fillMaxWidth().clickable { onOpenDoc(b) },
                        shape = RoundedCornerShape(14.dp),
                        color = palette.surface,
                        border = BorderStroke(1.dp, palette.border)
                    ) {
                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Description, contentDescription = null, tint = palette.accent)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(b.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${b.ext} • ${formatFileSize(b.size)}", fontSize = 11.sp, color = palette.textSecondary)
                            }
                            TextButton(onClick = { onUnhideDoc(b.uri) }) {
                                Text("إظهار", color = palette.accent, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                items(hiddenSeries, key = { it.series }) { s ->
                    Surface(
                        modifier = Modifier.fillMaxWidth().clickable { onOpenSeries(s) },
                        shape = RoundedCornerShape(14.dp),
                        color = palette.surface,
                        border = BorderStroke(1.dp, palette.border)
                    ) {
                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.CollectionsBookmark, contentDescription = null, tint = palette.accent)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(s.series, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${s.chapters.size} فصل • مانهوا", fontSize = 11.sp, color = palette.textSecondary)
                            }
                            TextButton(onClick = { onUnhideSeries(s.series) }) {
                                Text("إظهار", color = palette.accent, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
