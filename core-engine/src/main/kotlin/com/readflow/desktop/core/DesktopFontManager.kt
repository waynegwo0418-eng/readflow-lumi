package com.readflow.desktop.core

import com.huangder.lumibooks.domain.model.CustomFontPreset
import com.huangder.lumibooks.domain.model.FontDownloadState
import com.huangder.lumibooks.domain.model.OnlineFontCatalogCodec
import com.huangder.lumibooks.domain.model.OnlineFontItem
import com.huangder.lumibooks.util.OnlineFontUrlValidator
import com.huangder.lumibooks.util.ReaderFontFileFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

class DesktopFontManager(
    private val paths: DesktopAppPaths,
    private val store: DesktopLibraryStore
) {
    private val _downloadStates = MutableStateFlow<Map<String, FontDownloadState>>(emptyMap())
    val downloadStates: StateFlow<Map<String, FontDownloadState>> = _downloadStates.asStateFlow()

    private val activeJobs = ConcurrentHashMap<String, Job>()

    @Volatile
    private var cachedCatalog: List<OnlineFontItem>? = null

    @Volatile
    private var cachedCatalogAtMs: Long = 0L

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

            val resolved = if (remote.isNotEmpty()) remote else loadBundledCatalog()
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
            if (currentJob != null) activeJobs[fontId] = currentJob
            updateState(fontId, FontDownloadState.Downloading(0L, item.sizeBytes))
            val temporary = File(paths.fontsDir, "${presetId}.download.tmp")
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
                val target = File(paths.fontsDir, "${presetId}.${format.extension}")
                moveFileAtomically(temporary, target)
                val preset = registerPreset(presetId, target, item.name)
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
            if (currentJob != null) activeJobs[fontId] = currentJob
            updateState(fontId, FontDownloadState.Downloading(0L, 0L))
            val uid = UUID.randomUUID().toString().replace("-", "").take(10)
            val presetId = "online_custom_$uid"
            val temporary = File(paths.fontsDir, "${presetId}.download.tmp")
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
                val target = File(paths.fontsDir, "${presetId}.${format.extension}")
                moveFileAtomically(temporary, target)
                val fallbackName = validated.path
                    ?.substringAfterLast('/')
                    ?.substringBeforeLast('.')
                    ?.ifBlank { "在线字体" }
                    ?: "在线字体"
                val preset = registerPreset(presetId, target, clampDisplayName(displayName.ifBlank { fallbackName }))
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

    fun importLocalFont(sourceFile: File, displayName: String = ""): Result<CustomFontPreset> {
        val format = ReaderFontFileFormat.detect(sourceFile)
            ?: return Result.failure(IllegalArgumentException("仅支持 TTF / OTF / TTC 字体文件"))
        if (format != ReaderFontFileFormat.TRUETYPE &&
            format != ReaderFontFileFormat.OPENTYPE &&
            format != ReaderFontFileFormat.COLLECTION
        ) {
            return Result.failure(IllegalArgumentException("仅支持 TTF / OTF / TTC 字体文件"))
        }
        val uid = UUID.randomUUID().toString().replace("-", "").take(12)
        val presetId = "custom_$uid"
        val target = File(paths.fontsDir, "${presetId}.${format.extension}")
        sourceFile.copyTo(target, overwrite = true)
        val finalName = clampDisplayName(displayName.ifBlank { sourceFile.nameWithoutExtension })
        return Result.success(registerPreset(presetId, target, finalName))
    }

    fun deletePreset(presetId: String) {
        val existing = store.getCustomFonts()
        val removed = existing.firstOrNull { it.id == presetId }
        val updated = existing.filterNot { it.id == presetId }
        store.saveCustomFonts(updated)
        if (store.getActiveFontType() == "custom:$presetId") {
            store.saveActiveFontType("system")
        }
        if (removed != null) {
            runCatching { File(removed.path).delete() }
        }
        _downloadStates.update { it - presetId.removePrefix("online_") }
    }

    fun cancelDownload(fontId: String) {
        activeJobs.remove(fontId)?.cancel()
        updateState(fontId, FontDownloadState.Idle)
    }

    private fun loadBundledCatalog(): List<OnlineFontItem> = runCatching {
        DesktopFontManager::class.java.getResourceAsStream(BUNDLED_CATALOG_RESOURCE)
            ?.bufferedReader(Charsets.UTF_8)
            ?.use { OnlineFontCatalogCodec.parse(it.readText()) }
            .orEmpty()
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

    private fun registerPreset(presetId: String, target: File, displayName: String): CustomFontPreset {
        val safeName = clampDisplayName(displayName)
        val preset = CustomFontPreset(id = presetId, path = target.absolutePath, name = safeName)
        val updated = store.getCustomFonts().filterNot { it.id == presetId } + preset
        store.saveCustomFonts(updated)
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

    companion object {
        const val CUSTOM_URL_STATE_KEY = "_custom_url"
        private const val USER_AGENT = "ReadFlow-Desktop"
        private const val BUNDLED_CATALOG_RESOURCE = "/readflow/fonts_catalog.json"
        private const val CATALOG_URL =
            "https://raw.githubusercontent.com/waynegwo0418-eng/readflow-lumi/main/docs/fonts-catalog.json"
        private const val CATALOG_CACHE_MS = 60L * 60L * 1000L
        private const val MAX_ONLINE_FONT_BYTES = 50L * 1024L * 1024L
        private const val MAX_REDIRECTS = 5
    }
}
