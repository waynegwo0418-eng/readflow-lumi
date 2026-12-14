package com.huangder.lumibooks.domain.model

import androidx.compose.runtime.Immutable
import org.json.JSONObject

enum class OnlineFontCategory(val key: String) {
    SERIF("serif"),
    KAI("kai"),
    SANS("sans"),
    LATIN("latin");

    companion object {
        fun fromKey(key: String?): OnlineFontCategory =
            entries.firstOrNull { it.key.equals(key?.trim(), ignoreCase = true) } ?: SERIF
    }
}

@Immutable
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
    val sampleText: String
) {
    val presetId: String
        get() = "online_$id"

    val fontTypeKey: String
        get() = "custom:$presetId"
}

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
                sampleText = obj.optString("sampleText").trim().ifEmpty { defaultSample }
            )
        }
        return result
    }
}
