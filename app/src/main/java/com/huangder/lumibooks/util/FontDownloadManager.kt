package com.huangder.lumibooks.util

import android.content.Context
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import com.huangder.lumibooks.data.local.DataStoreManager
import com.huangder.lumibooks.domain.model.CustomFontPreset
import com.huangder.lumibooks.domain.model.FontDownloadState
import com.huangder.lumibooks.domain.model.OnlineFontCatalogCodec
import com.huangder.lumibooks.domain.model.OnlineFontItem
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

object OnlineFontUrlValidator {
    private val ipv4Regex = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")

    private val catalogAllowedExactHosts = setOf(
        "raw.githubusercontent.com",
        "cdn.jsdelivr.net",
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com"
    )

    fun validateHttpsUrl(rawUrl: String): Result<URI> {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("请输入字体链接"))
        }
        val uri = runCatching { URI(trimmed) }.getOrElse {
            return Result.failure(IllegalArgumentException("链接格式无效"))
        }
        if (!uri.scheme.equals("https", ignoreCase = true)) {
            return Result.failure(IllegalArgumentException("仅支持 https:// 安全链接"))
        }
        val rawHost = uri.host?.trim()?.lowercase()
            ?: return Result.failure(IllegalArgumentException("链接缺少主机名"))
        val host = rawHost.removePrefix("[").removeSuffix("]")
        if (host.isEmpty() || isDisallowedHost(host)) {
            return Result.failure(IllegalArgumentException("不支持局域网或本地地址"))
        }
        return Result.success(uri)
    }

    fun isCatalogTrustedHost(host: String): Boolean {
        val normalized = host.trim().lowercase().removePrefix("[").removeSuffix("]")
        return normalized in catalogAllowedExactHosts ||
            normalized.endsWith(".githubusercontent.com")
    }

    private fun isDisallowedHost(host: String): Boolean {
        if (host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local")) {
            return true
        }
        if (host == "::1" || host == "::" || host.startsWith("fe80:") ||
            host.startsWith("fc") || host.startsWith("fd")
        ) {
            return true
        }
        val ipv4Match = ipv4Regex.matchEntire(host) ?: return false
        val octets = ipv4Match.groupValues.drop(1).map { it.toIntOrNull() ?: return true }
        if (octets.any { it !in 0..255 }) return true
        val (a, b, _, _) = octets
        return when {
            a == 0 -> true
            a == 10 -> true
            a == 127 -> true
            a == 169 && b == 254 -> true
            a == 172 && b in 16..31 -> true
            a == 192 && b == 168 -> true
            else -> false
        }
    }
}

/**
 * 远程字体按需下载与在线字体中心管理器：
 * 1. 保留原 `ensure("fangsong")` 接口兼容 `UpdateChecker.fetchUpdateConfig()`。
 * 2. 提供分类目录拉取（GitHub Raw 主源 + 本地 assets 兜底）、进度流式下载、重定向校验、魔数验证与取消。
 */
@Singleton
class FontDownloadManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dataStoreManager: DataStoreManager
) {
    private val allowedHosts = setOf(
        "raw.githubusercontent.com",
        "cdn.jsdelivr.net"
    )

    private val _downloadStates = MutableStateFlow<Map<String, FontDownloadState>>(emptyMap())
    val downloadStates: StateFlow<Map<String, FontDownloadState>> = _downloadStates.asStateFlow()

    private val activeJobs = ConcurrentHashMap<String, Job>()

    @Volatile
    private var cachedCatalog: List<OnlineFontItem>? = null

    @Volatile
    private var cachedCatalogAtMs: Long = 0L

    /** 确保 key 对应字体已下载且版本最新；成功返回字体文件，失败返回 null。 */
    suspend fun ensure(key: String): File? = withContext(Dispatchers.IO) {
        val config = UpdateChecker.fetchUpdateConfig()
            ?.remoteFonts
            ?.firstOrNull { it.key == key }
            ?: return@withContext null
        val target = fontFile(key)
        val versions = dataStoreManager.remoteFontVersions.first()
        if (versions[key] == config.version && target.isFile && target.length() == config.sizeBytes) {
            return@withContext target
        }

        val temporary = File(target.parentFile, "remote_$key.ttf.tmp")
        for (url in config.urls) {
            val ok = runCatching { download(url, temporary, config.sizeBytes) }.isSuccess &&
                temporary.length() == config.sizeBytes
            if (ok) {
                target.parentFile?.mkdirs()
                val moved = temporary.renameTo(target) ||
                    (temporary.copyTo(target, overwrite = true).let { temporary.delete(); true })
                if (moved) {
                    dataStoreManager.saveRemoteFontVersion(key, config.version)
                    return@withContext target
                }
            }
            temporary.delete()
        }
        null
    }

    /** 拉取在线字体目录（远程 1 小时缓存 + 本地 assets/readflow/fonts_catalog.json 兜底）。 */
    suspend fun fetchCatalog(forceRefresh: Boolean = false): List<OnlineFontItem> =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val cached = cachedCatalog
            if (!forceRefresh && cached != null && now - cachedCatalogAtMs < CATALOG_CACHE_MS) {
                return@withContext cached
            }

            val remote = runCatching {
                fetchText(CATALOG_URL)?.let(OnlineFontCatalogCodec::parse).orEmpty()
            }.getOrDefault(emptyList())

            val resolved = if (remote.isNotEmpty()) {
                remote
            } else {
                loadBundledCatalog()
            }
            if (resolved.isNotEmpty()) {
                cachedCatalog = resolved
                cachedCatalogAtMs = now
            }
            resolved
        }

    suspend fun downloadCatalogFont(item: OnlineFontItem): Result<CustomFontPreset> =
        withContext(Dispatchers.IO) {
            val fontId = item.id
            val presetId = item.presetId
            val currentJob = coroutineContext[Job]
            if (currentJob != null) {
                activeJobs[fontId] = currentJob
            }
            updateState(fontId, FontDownloadState.Downloading(0L, item.sizeBytes))
            val fontDir = File(context.filesDir, "fonts").apply { mkdirs() }
            val temporary = File(fontDir, "${presetId}.download.tmp")
            try {
                var lastError: Throwable? = null
                var detectedFormat: ReaderFontFileFormat? = null
                for (url in item.urls) {
                    coroutineContext.ensureActive()
                    temporary.delete()
                    val attempt = runCatching {
                        downloadWithRedirects(
                            initialUrl = url,
                            requireTrustedCatalogHost = true,
                            destination = temporary,
                            totalBytesHint = item.sizeBytes,
                            maxBytes = MAX_ONLINE_FONT_BYTES
                        ) { downloaded, total ->
                            updateState(fontId, FontDownloadState.Downloading(downloaded, total))
                        }
                    }
                    if (attempt.isSuccess) {
                        val fmt = ReaderFontFileFormat.detect(temporary)
                        if (fmt == ReaderFontFileFormat.TRUETYPE ||
                            fmt == ReaderFontFileFormat.OPENTYPE ||
                            fmt == ReaderFontFileFormat.COLLECTION
                        ) {
                            detectedFormat = fmt
                            break
                        } else {
                            lastError = IllegalStateException("文件不是有效的 TTF / OTF / TTC 字体")
                        }
                    } else {
                        lastError = attempt.exceptionOrNull()
                    }
                }
                val format = detectedFormat
                    ?: return@withContext fail(fontId, lastError ?: IllegalStateException("下载失败"))
                val target = File(fontDir, "${presetId}.${format.extension}")
                moveFileAtomically(temporary, target)
                val preset = registerOnlinePreset(presetId, target, item.name)
                updateState(fontId, FontDownloadState.Completed(preset.id))
                Result.success(preset)
            } catch (ce: CancellationException) {
                temporary.delete()
                updateState(fontId, FontDownloadState.Idle)
                throw ce
            } catch (t: Throwable) {
                temporary.delete()
                fail(fontId, t)
            } finally {
                temporary.delete()
                if (currentJob != null) activeJobs.remove(fontId, currentJob) else activeJobs.remove(fontId)
            }
        }

    suspend fun downloadCustomUrlFont(rawUrl: String, displayName: String): Result<CustomFontPreset> =
        withContext(Dispatchers.IO) {
            val validated = OnlineFontUrlValidator.validateHttpsUrl(rawUrl)
                .getOrElse { return@withContext fail(CUSTOM_URL_STATE_KEY, it) }
            val fontId = CUSTOM_URL_STATE_KEY
            val currentJob = coroutineContext[Job]
            if (currentJob != null) {
                activeJobs[fontId] = currentJob
            }
            updateState(fontId, FontDownloadState.Downloading(0L, 0L))
            val uid = UUID.randomUUID().toString().replace("-", "").take(10)
            val presetId = "online_custom_$uid"
            val fontDir = File(context.filesDir, "fonts").apply { mkdirs() }
            val temporary = File(fontDir, "${presetId}.download.tmp")
            try {
                downloadWithRedirects(
                    initialUrl = validated.toString(),
                    requireTrustedCatalogHost = false,
                    destination = temporary,
                    totalBytesHint = 0L,
                    maxBytes = MAX_ONLINE_FONT_BYTES
                ) { downloaded, total ->
                    updateState(fontId, FontDownloadState.Downloading(downloaded, total))
                }
                val format = ReaderFontFileFormat.detect(temporary)
                if (format != ReaderFontFileFormat.TRUETYPE &&
                    format != ReaderFontFileFormat.OPENTYPE &&
                    format != ReaderFontFileFormat.COLLECTION
                ) {
                    return@withContext fail(
                        fontId,
                        IllegalStateException("仅支持 TTF / OTF / TTC 字体文件")
                    )
                }
                val target = File(fontDir, "${presetId}.${format.extension}")
                moveFileAtomically(temporary, target)
                val fallbackName = validated.path
                    ?.substringAfterLast('/')
                    ?.substringBeforeLast('.')
                    ?.ifBlank { "在线字体" }
                    ?: "在线字体"
                val finalName = clampDisplayName(displayName.ifBlank { fallbackName })
                val preset = registerOnlinePreset(presetId, target, finalName)
                updateState(fontId, FontDownloadState.Idle)
                Result.success(preset)
            } catch (ce: CancellationException) {
                temporary.delete()
                updateState(fontId, FontDownloadState.Idle)
                throw ce
            } catch (t: Throwable) {
                temporary.delete()
                fail(fontId, t)
            } finally {
                temporary.delete()
                if (currentJob != null) activeJobs.remove(fontId, currentJob) else activeJobs.remove(fontId)
            }
        }

    fun cancelDownload(fontId: String) {
        activeJobs.remove(fontId)?.cancel()
        updateState(fontId, FontDownloadState.Idle)
    }

    fun clearDownloadState(fontId: String) {
        _downloadStates.update { current -> current - fontId }
    }

    private fun loadBundledCatalog(): List<OnlineFontItem> = runCatching {
        context.assets.open(BUNDLED_CATALOG_ASSET).bufferedReader().use { reader ->
            OnlineFontCatalogCodec.parse(reader.readText())
        }
    }.getOrDefault(emptyList())

    private fun fetchText(rawUrl: String): String? {
        val uri = OnlineFontUrlValidator.validateHttpsUrl(rawUrl).getOrNull() ?: return null
        val host = uri.host ?: return null
        if (!OnlineFontUrlValidator.isCatalogTrustedHost(host)) return null
        val connection = (URL(uri.toString()).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5_000
            readTimeout = 8_000
            instanceFollowRedirects = false
            useCaches = false
            setRequestProperty("User-Agent", USER_AGENT)
        }
        return try {
            if (connection.responseCode == HttpURLConnection.HTTP_OK) {
                connection.inputStream.bufferedReader().use { it.readText() }
            } else null
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun downloadWithRedirects(
        initialUrl: String,
        requireTrustedCatalogHost: Boolean,
        destination: File,
        totalBytesHint: Long,
        maxBytes: Long,
        onProgress: (Long, Long) -> Unit
    ) {
        var currentUrl = initialUrl
        for (hop in 0..MAX_REDIRECTS) {
            coroutineContext.ensureActive()
            val uri = OnlineFontUrlValidator.validateHttpsUrl(currentUrl).getOrThrow()
            val host = uri.host ?: throw IllegalStateException("下载地址无主机")
            if (requireTrustedCatalogHost && !OnlineFontUrlValidator.isCatalogTrustedHost(host)) {
                throw IllegalStateException("不信任的字体下载源: $host")
            }
            val connection = (URL(uri.toString()).openConnection() as HttpURLConnection).apply {
                connectTimeout = 12_000
                readTimeout = 45_000
                instanceFollowRedirects = false
                useCaches = false
                setRequestProperty("User-Agent", USER_AGENT)
            }
            try {
                val code = connection.responseCode
                if (code == HttpURLConnection.HTTP_MOVED_PERM ||
                    code == HttpURLConnection.HTTP_MOVED_TEMP ||
                    code == HttpURLConnection.HTTP_SEE_OTHER ||
                    code == 307 ||
                    code == 308
                ) {
                    val location = connection.getHeaderField("Location")?.trim()
                        ?: throw IllegalStateException("重定向缺少目标地址")
                    currentUrl = uri.resolve(location).toString()
                    continue
                }
                if (code != HttpURLConnection.HTTP_OK) {
                    throw IllegalStateException("HTTP $code")
                }
                val contentLength = connection.contentLengthLong
                if (contentLength > maxBytes) {
                    throw IllegalStateException("字体体积超过 50MB 上限")
                }
                val totalTarget = if (contentLength > 0L) contentLength else totalBytesHint
                var downloaded = 0L
                var lastNotifiedAt = 0L
                connection.inputStream.buffered().use { input ->
                    FileOutputStream(destination).buffered().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            downloaded += read
                            if (downloaded > maxBytes) {
                                throw IllegalStateException("字体体积超过 50MB 上限")
                            }
                            output.write(buffer, 0, read)
                            val now = System.currentTimeMillis()
                            if (now - lastNotifiedAt >= 120L || (totalTarget > 0L && downloaded >= totalTarget)) {
                                lastNotifiedAt = now
                                onProgress(downloaded, totalTarget)
                            }
                        }
                    }
                }
                onProgress(downloaded, maxOf(totalTarget, downloaded))
                return
            } finally {
                connection.disconnect()
            }
        }
        throw IllegalStateException("重定向次数过多")
    }

    private fun moveFileAtomically(source: File, target: File) {
        target.parentFile?.mkdirs()
        if (target.exists()) target.delete()
        val moved = source.renameTo(target) ||
            source.copyTo(target, overwrite = true).let { source.delete(); true }
        if (!moved || !target.isFile || target.length() <= 0L) {
            throw IllegalStateException("写入字体文件失败")
        }
    }

    private suspend fun registerOnlinePreset(
        presetId: String,
        target: File,
        displayName: String
    ): CustomFontPreset {
        val safeName = clampDisplayName(displayName)
        val preset = CustomFontPreset(
            id = presetId,
            path = target.absolutePath,
            name = safeName
        )
        val existing = dataStoreManager.customFonts.first()
        val updated = existing.filterNot { it.id == presetId } + preset
        dataStoreManager.saveCustomFonts(updated)
        return preset
    }

    private fun clampDisplayName(raw: String): String {
        val trimmed = raw.trim().ifBlank { "在线字体" }
        val count = trimmed.codePointCount(0, trimmed.length).coerceAtMost(12)
        return trimmed.substring(0, trimmed.offsetByCodePoints(0, count))
    }

    private fun fail(fontId: String, throwable: Throwable): Result<CustomFontPreset> {
        val message = throwable.message?.takeIf { it.isNotBlank() } ?: "下载失败"
        updateState(fontId, FontDownloadState.Failed(message))
        return Result.failure(throwable)
    }

    private fun updateState(fontId: String, state: FontDownloadState) {
        _downloadStates.update { current -> current + (fontId to state) }
    }

    private fun fontFile(key: String): File =
        File(context.filesDir, "fonts/remote_$key.ttf").apply { parentFile?.mkdirs() }

    private fun download(url: String, destination: File, maxBytes: Long) {
        val uri = URI(url)
        val host = uri.host?.lowercase() ?: throw IllegalStateException("下载地址无主机")
        if (uri.scheme != "https" || host !in allowedHosts) throw IllegalStateException("不信任的下载源")
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            useCaches = false
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IllegalStateException("HTTP ${connection.responseCode}")
            }
            val declaredLength = connection.contentLengthLong
            if (declaredLength > maxBytes) throw IllegalStateException("超出下载上限")
            var total = 0L
            connection.inputStream.buffered().use { input ->
                FileOutputStream(destination).buffered().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > maxBytes) throw IllegalStateException("超出下载上限")
                        output.write(buffer, 0, read)
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        const val CUSTOM_URL_STATE_KEY = "_custom_url"
        private const val USER_AGENT = "ReadFlow-Android"
        private const val BUNDLED_CATALOG_ASSET = "readflow/fonts_catalog.json"
        private const val CATALOG_URL =
            "https://raw.githubusercontent.com/waynegwo0418-eng/readflow-lumi/main/docs/fonts-catalog.json"
        private const val CATALOG_CACHE_MS = 60L * 60L * 1000L
        private const val MAX_ONLINE_FONT_BYTES = 50L * 1024L * 1024L
        private const val MAX_REDIRECTS = 5
    }
}

/** 已下载字体的纯函数加载入口（无需注入，供各渲染路径调用）。 */
object DownloadedFonts {
    fun file(context: Context, key: String): File? =
        File(context.filesDir, "fonts/remote_$key.ttf").takeIf { it.isFile && it.length() > 0L }

    fun typeface(context: Context, key: String): Typeface? =
        file(context, key)?.let { runCatching { Typeface.createFromFile(it) }.getOrNull() }

    fun family(context: Context, key: String): FontFamily? =
        typeface(context, key)?.let(::FontFamily)

    /** Compose 侧加载：未下载时回退系统字体。 */
    @Composable
    fun familyOrDefault(key: String): FontFamily {
        val context = LocalContext.current
        return remember(context, key) { family(context, key) ?: FontFamily.Default }
    }
}
