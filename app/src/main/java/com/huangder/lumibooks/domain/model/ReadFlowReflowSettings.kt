package com.huangder.lumibooks.domain.model

import androidx.compose.runtime.compositionLocalOf

enum class ReadFlowReflowMode(val key: String) {
    ORIGINAL("original"),
    SENTENCE("sentence"),
    CASCADE("cascade");

    companion object {
        fun fromKey(key: String?): ReadFlowReflowMode =
            entries.firstOrNull { it.key == key } ?: ORIGINAL
    }
}

enum class ReadFlowCascadeRhythm(
    val key: String,
    val targetMin: Int,
    val targetMax: Int,
    val hardMax: Int
) {
    BALANCED("balanced", 13, 19, 20),
    RELAXED("relaxed", 17, 23, 25),
    WIDE("wide", 22, 28, 30),
    EXPANSIVE("expansive", 28, 35, 38);

    companion object {
        fun fromKey(key: String?): ReadFlowCascadeRhythm =
            entries.firstOrNull { it.key == key } ?: BALANCED
    }
}

enum class ReadFlowParaMarkerStyle(val key: String) {
    BAR("bar"),
    DOT("dot"),
    DIVIDER("divider"),
    NONE("none");

    companion object {
        fun fromKey(key: String?): ReadFlowParaMarkerStyle =
            entries.firstOrNull { it.key == key } ?: BAR
    }
}

data class ReadFlowReflowSettings(
    val mode: ReadFlowReflowMode = ReadFlowReflowMode.ORIGINAL,
    val rhythm: ReadFlowCascadeRhythm = ReadFlowCascadeRhythm.BALANCED,
    val cascadeIndent: Boolean = true,
    val paraMarkerStyle: ReadFlowParaMarkerStyle = ReadFlowParaMarkerStyle.BAR
) {
    val isActive: Boolean
        get() = mode != ReadFlowReflowMode.ORIGINAL

    val isCascade: Boolean
        get() = mode == ReadFlowReflowMode.CASCADE

    val identityKey: String
        get() = if (!isActive) {
            "original"
        } else {
            "${mode.key}:${rhythm.key}:$cascadeIndent:${paraMarkerStyle.key}"
        }

    companion object {
        val DEFAULT = ReadFlowReflowSettings()
    }
}

val LocalReadFlowReflowSettings = compositionLocalOf { ReadFlowReflowSettings.DEFAULT }
