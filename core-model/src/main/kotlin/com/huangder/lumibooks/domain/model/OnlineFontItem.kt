package com.huangder.lumibooks.domain.model

import org.json.JSONObject

enum class OnlineFontSource(val key: String) {
    MOON_STORE("moon_store"),
    CURATED("curated")
}

enum class OnlineFontCategory(val key: String) {
    SERIF("serif"),
    KAI("kai"),
    SANS("sans"),
    ROUND("yuan"),
    VERTICAL("vertical"),
    LATIN("latin"),
    OTHER("other");

    companion object {
        fun fromKey(key: String?): OnlineFontCategory =
            when (key?.trim()?.lowercase()) {
                "serif", "song" -> SERIF
                "kai" -> KAI
                "sans", "hei" -> SANS
                "yuan", "round" -> ROUND
                "vertical" -> VERTICAL
                "latin" -> LATIN
                "other" -> OTHER
                else -> OTHER
            }
    }
}

data class OnlineFontItem(
    val id: String,
    val name: String,
    val englishName: String,
    val category: OnlineFontCategory,
    val description: String,
    val license: String,
    val format: String,
    val sizeBytes: Long,
    val urls: List<String>,
    val sampleText: String,
    val previewUrl: String? = null,
    val source: OnlineFontSource = OnlineFontSource.CURATED,
    val sizeLabel: String? = null,
    val categoryLabel: String? = null
) {
    val presetId: String
        get() = "online_$id"

    val fontTypeKey: String
        get() = "custom:$presetId"
}

data class MoonStoreFontPage(
    val items: List<OnlineFontItem>,
    val totalCount: Int,
    val page: Int,
    val hasMore: Boolean
)

sealed interface FontDownloadState {
    data object Idle : FontDownloadState
    data class Downloading(val downloadedBytes: Long, val totalBytes: Long) : FontDownloadState
    data class Completed(val presetId: String) : FontDownloadState
    data class Failed(val message: String) : FontDownloadState
}

object OnlineFontCatalogCodec {
    fun parse(json: String): List<OnlineFontItem> {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val array = root.optJSONArray("fonts") ?: return emptyList()
        val result = ArrayList<OnlineFontItem>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            val name = obj.optString("name").trim()
            if (id.isEmpty() || name.isEmpty()) continue
            val urlsArray = obj.optJSONArray("urls") ?: continue
            val urls = buildList {
                for (u in 0 until urlsArray.length()) {
                    val candidate = urlsArray.optString(u).trim()
                    if (candidate.startsWith("https://", ignoreCase = true)) {
                        add(candidate)
                    }
                }
            }
            if (urls.isEmpty()) continue
            val category = OnlineFontCategory.fromKey(obj.optString("category"))
            val defaultSample = if (category == OnlineFontCategory.LATIN) {
                "Typography brings quiet rhythm to long-form reading."
            } else {
                "山川异域，风月同天。字句成行，心随意往。"
            }
            result += OnlineFontItem(
                id = id,
                name = name,
                englishName = obj.optString("englishName").trim().ifEmpty { id },
                category = category,
                description = obj.optString("description").trim(),
                license = obj.optString("license").trim().ifEmpty { "Open Source" },
                format = obj.optString("format").trim().uppercase().ifEmpty { "TTF" },
                sizeBytes = obj.optLong("sizeBytes", 0L).coerceAtLeast(0L),
                urls = urls,
                sampleText = obj.optString("sampleText").trim().ifEmpty { defaultSample },
                source = OnlineFontSource.CURATED
            )
        }
        return result
    }

    fun parseMoonStorePage(json: String, page: Int, limit: Int): MoonStoreFontPage {
        val root = runCatching { JSONObject(json) }.getOrNull()
            ?: return MoonStoreFontPage(emptyList(), 0, page, false)
        val totalCount = root.optInt("count", 0).coerceAtLeast(0)
        val array = root.optJSONArray("data")
            ?: return MoonStoreFontPage(emptyList(), totalCount, page, false)
        val items = ArrayList<OnlineFontItem>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val uid = obj.optString("uid").trim()
            val name = obj.optString("name").trim()
                .ifEmpty { obj.optString("filename").trim().substringBeforeLast('.') }
            val downloadUrl = obj.optString("download_url").trim()
            if (uid.isEmpty() || name.isEmpty() || !downloadUrl.startsWith("https://", ignoreCase = true)) {
                continue
            }
            val filename = obj.optString("filename").trim()
            val ext = filename.substringAfterLast('.', "").uppercase().ifEmpty {
                downloadUrl.substringAfterLast('.', "TTF").substringBefore('?').uppercase()
            }.take(4)
            val previewUrl = obj.optString("preview_url").trim()
                .takeIf { it.startsWith("https://", ignoreCase = true) }
            val categoryRaw = obj.optString("category").trim()
            val categoryName = obj.optString("category_name").trim().ifEmpty { null }
            val note = obj.optString("note").trim()
            val sizeBytes = obj.optLong("size_bytes", 0L).coerceAtLeast(0L)
            val sizeLabel = obj.optString("size_label").trim().ifEmpty { null }
            items += OnlineFontItem(
                id = "ms_$uid",
                name = name,
                englishName = filename.ifEmpty { uid },
                category = OnlineFontCategory.fromKey(categoryRaw),
                description = note,
                license = categoryName ?: "月读市场",
                format = ext,
                sizeBytes = sizeBytes,
                urls = listOf(downloadUrl),
                sampleText = "",
                previewUrl = previewUrl,
                source = OnlineFontSource.MOON_STORE,
                sizeLabel = sizeLabel,
                categoryLabel = categoryName
            )
        }
        val hasMore = (page * limit) < totalCount && items.isNotEmpty()
        return MoonStoreFontPage(
            items = items,
            totalCount = maxOf(totalCount, items.size),
            page = page,
            hasMore = hasMore
        )
    }
}
