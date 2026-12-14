package com.huangder.lumibooks.ui.reader

import android.graphics.Typeface
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.huangder.lumibooks.R
import com.huangder.lumibooks.domain.model.CustomFontPreset
import com.huangder.lumibooks.domain.model.FontDownloadState
import com.huangder.lumibooks.domain.model.OnlineFontCategory
import com.huangder.lumibooks.domain.model.OnlineFontItem
import com.huangder.lumibooks.ui.components.AppBottomSheet
import com.huangder.lumibooks.ui.components.appSheetMaxHeight
import com.huangder.lumibooks.ui.components.appSheetPadding
import com.huangder.lumibooks.ui.icons.AppIcons
import com.huangder.lumibooks.ui.theme.AppColors
import com.huangder.lumibooks.ui.theme.AppRoundedCornerShape
import com.huangder.lumibooks.ui.theme.AppSpace
import com.huangder.lumibooks.ui.theme.AppType
import com.huangder.lumibooks.util.FontDownloadManager
import java.io.File
import java.util.Locale

private enum class FontStoreFilter {
    ALL,
    SERIF,
    KAI,
    SANS,
    LATIN,
    INSTALLED
}

@Composable
internal fun OnlineFontStoreSheet(
    fonts: List<OnlineFontItem>,
    downloadStates: Map<String, FontDownloadState>,
    customFonts: List<CustomFontPreset>,
    currentFontType: String,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    onDownload: (OnlineFontItem) -> Unit,
    onCancelDownload: (String) -> Unit,
    onApplyFont: (String) -> Unit,
    onDeleteFont: (String) -> Unit,
    onDownloadCustomUrl: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedFilter by remember { mutableStateOf(FontStoreFilter.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var showCustomUrlBox by remember { mutableStateOf(false) }
    var customUrlInput by remember { mutableStateOf("") }
    var customNameInput by remember { mutableStateOf("") }

    val customById = remember(customFonts) {
        customFonts.associateBy { it.id }
    }
    val customUrlState = downloadStates[FontDownloadManager.CUSTOM_URL_STATE_KEY] ?: FontDownloadState.Idle

    val filteredFonts = remember(fonts, selectedFilter, searchQuery, customById) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        fonts.filter { item ->
            val installed = customById[item.presetId]?.let { File(it.path).isFile } == true
            val categoryOk = when (selectedFilter) {
                FontStoreFilter.ALL -> true
                FontStoreFilter.SERIF -> item.category == OnlineFontCategory.SERIF
                FontStoreFilter.KAI -> item.category == OnlineFontCategory.KAI
                FontStoreFilter.SANS -> item.category == OnlineFontCategory.SANS
                FontStoreFilter.LATIN -> item.category == OnlineFontCategory.LATIN
                FontStoreFilter.INSTALLED -> installed
            }
            if (!categoryOk) return@filter false
            if (q.isEmpty()) return@filter true
            item.name.lowercase(Locale.ROOT).contains(q) ||
                item.englishName.lowercase(Locale.ROOT).contains(q) ||
                item.description.lowercase(Locale.ROOT).contains(q) ||
                item.license.lowercase(Locale.ROOT).contains(q)
        }
    }

    val downloadedOnlineExtras = remember(customFonts, fonts, selectedFilter, searchQuery) {
        if (selectedFilter != FontStoreFilter.ALL && selectedFilter != FontStoreFilter.INSTALLED) {
            emptyList()
        } else {
            val catalogPresetIds = fonts.mapTo(HashSet()) { it.presetId }
            val q = searchQuery.trim().lowercase(Locale.ROOT)
            customFonts.filter { preset ->
                preset.id.startsWith("online_custom_") &&
                    preset.id !in catalogPresetIds &&
                    File(preset.path).isFile &&
                    (q.isEmpty() || preset.name.lowercase(Locale.ROOT).contains(q))
            }
        }
    }

    AppBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = appSheetMaxHeight())
                .padding(appSheetPadding(horizontal = 20.dp))
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.online_fonts_title),
                        fontSize = AppType.Headline,
                        fontWeight = FontWeight.SemiBold,
                        color = AppColors.TextPrimary
                    )
                    if (isLoading) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.online_fonts_loading),
                            fontSize = AppType.Caption,
                            color = AppColors.TextSecondary
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(AppRoundedCornerShape(10.dp))
                        .background(AppColors.BgGray)
                        .clickable { showCustomUrlBox = !showCustomUrlBox }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(AppIcons.Link, null, tint = AppColors.TextPrimary, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.online_fonts_custom_url_toggle),
                            fontSize = AppType.Caption,
                            color = AppColors.TextPrimary
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(AppRoundedCornerShape(10.dp))
                        .background(AppColors.BgGray)
                        .clickable(enabled = !isLoading, onClick = onRefresh),
                    contentAlignment = Alignment.Center
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 2.dp,
                            color = AppColors.Accent
                        )
                    } else {
                        Icon(
                            AppIcons.ArrowsClockwise,
                            stringResource(R.string.online_fonts_refresh),
                            tint = AppColors.TextPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(AppRoundedCornerShape(10.dp))
                        .background(AppColors.BgGray)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(AppIcons.X, null, tint = AppColors.TextPrimary, modifier = Modifier.size(16.dp))
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AppRoundedCornerShape(12.dp))
                    .background(AppColors.BgGray)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    AppIcons.MagnifyingGlass,
                    null,
                    tint = AppColors.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = stringResource(R.string.online_fonts_search_hint),
                            fontSize = AppType.BodySmall,
                            color = AppColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        cursorBrush = SolidColor(AppColors.Accent),
                        textStyle = TextStyle(color = AppColors.TextPrimary, fontSize = AppType.BodySmall),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    Icon(
                        AppIcons.X,
                        null,
                        tint = AppColors.TextSecondary,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable { searchQuery = "" }
                    )
                }
            }

            AnimatedVisibility(
                visible = showCustomUrlBox,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .clip(AppRoundedCornerShape(14.dp))
                        .background(AppColors.BgGray)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SheetInputBox(
                        value = customUrlInput,
                        onValueChange = { customUrlInput = it },
                        placeholder = stringResource(R.string.online_fonts_custom_url_hint)
                    )
                    SheetInputBox(
                        value = customNameInput,
                        onValueChange = { customNameInput = it },
                        placeholder = stringResource(R.string.online_fonts_custom_name_hint)
                    )
                    when (customUrlState) {
                        is FontDownloadState.Downloading -> {
                            val progress = if (customUrlState.totalBytes > 0L) {
                                (customUrlState.downloadedBytes.toFloat() / customUrlState.totalBytes).coerceIn(0f, 1f)
                            } else null
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (progress != null) {
                                    LinearProgressIndicator(
                                        progress = { progress },
                                        modifier = Modifier.weight(1f),
                                        color = AppColors.Accent
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        modifier = Modifier.weight(1f),
                                        color = AppColors.Accent
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.online_fonts_cancel),
                                    fontSize = AppType.Caption,
                                    color = AppColors.Destructive,
                                    modifier = Modifier.clickable {
                                        onCancelDownload(FontDownloadManager.CUSTOM_URL_STATE_KEY)
                                    }
                                )
                            }
                        }
                        is FontDownloadState.Failed -> {
                            Text(
                                text = customUrlState.message,
                                fontSize = AppType.Caption,
                                color = AppColors.Destructive
                            )
                        }
                        else -> Unit
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        val canSubmit = customUrlInput.trim().isNotEmpty() &&
                            customUrlState !is FontDownloadState.Downloading
                        Box(
                            modifier = Modifier
                                .clip(AppRoundedCornerShape(10.dp))
                                .background(if (canSubmit) AppColors.Accent else AppColors.Divider)
                                .clickable(enabled = canSubmit) {
                                    onDownloadCustomUrl(customUrlInput.trim(), customNameInput.trim())
                                }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.online_fonts_custom_download),
                                fontSize = AppType.Footnote,
                                fontWeight = FontWeight.Medium,
                                color = AppColors.OnAccent
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FontStoreFilter.entries.forEach { filter ->
                    val selected = selectedFilter == filter
                    val labelRes = when (filter) {
                        FontStoreFilter.ALL -> R.string.online_fonts_category_all
                        FontStoreFilter.SERIF -> R.string.online_fonts_category_serif
                        FontStoreFilter.KAI -> R.string.online_fonts_category_kai
                        FontStoreFilter.SANS -> R.string.online_fonts_category_sans
                        FontStoreFilter.LATIN -> R.string.online_fonts_category_latin
                        FontStoreFilter.INSTALLED -> R.string.online_fonts_category_installed
                    }
                    Box(
                        modifier = Modifier
                            .clip(AppRoundedCornerShape(AppSpace.md))
                            .background(if (selected) AppColors.Accent else AppColors.BgGray)
                            .clickable(
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() }
                            ) { selectedFilter = filter }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = stringResource(labelRes),
                            fontSize = AppType.Caption,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) AppColors.OnAccent else AppColors.TextPrimary
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            if (filteredFonts.isEmpty() && downloadedOnlineExtras.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.online_fonts_empty),
                        fontSize = AppType.BodySmall,
                        color = AppColors.TextSecondary
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(downloadedOnlineExtras, key = { "extra:${it.id}" }) { preset ->
                        CustomDownloadedFontRow(
                            preset = preset,
                            isActive = currentFontType == preset.fontTypeKey,
                            onApply = { onApplyFont(preset.fontTypeKey) },
                            onDelete = { onDeleteFont(preset.id) }
                        )
                    }
                    items(filteredFonts, key = { it.id }) { item ->
                        val installedPreset = customById[item.presetId]?.takeIf { File(it.path).isFile }
                        val state = downloadStates[item.id] ?: FontDownloadState.Idle
                        OnlineFontCard(
                            item = item,
                            installedPreset = installedPreset,
                            isActive = currentFontType == item.fontTypeKey,
                            downloadState = state,
                            onDownload = { onDownload(item) },
                            onCancel = { onCancelDownload(item.id) },
                            onApply = { onApplyFont(item.fontTypeKey) },
                            onDelete = { onDeleteFont(item.presetId) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetInputBox(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppRoundedCornerShape(10.dp))
            .background(AppColors.CardBg)
            .border(1.dp, AppColors.Divider, AppRoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 9.dp)
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                fontSize = AppType.Caption,
                color = AppColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            cursorBrush = SolidColor(AppColors.Accent),
            textStyle = TextStyle(color = AppColors.TextPrimary, fontSize = AppType.BodySmall),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun OnlineFontCard(
    item: OnlineFontItem,
    installedPreset: CustomFontPreset?,
    isActive: Boolean,
    downloadState: FontDownloadState,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onApply: () -> Unit,
    onDelete: () -> Unit
) {
    val previewFamily = remember(installedPreset?.path) {
        installedPreset?.path?.let { path ->
            runCatching { FontFamily(Typeface.createFromFile(path)) }.getOrNull()
        } ?: FontFamily.Default
    }
    val sizeText = remember(item.sizeBytes) { formatByteSize(item.sizeBytes) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppRoundedCornerShape(16.dp))
            .background(AppColors.BgGray)
            .then(
                if (isActive) {
                    Modifier.border(1.5.dp, AppColors.Accent, AppRoundedCornerShape(16.dp))
                } else {
                    Modifier
                }
            )
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    fontSize = AppType.Body,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = previewFamily,
                    color = AppColors.TextPrimary
                )
                Text(
                    text = "${item.englishName} · ${item.format} · $sizeText · ${item.license}",
                    fontSize = AppType.Caption,
                    color = AppColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(10.dp))
            when {
                downloadState is FontDownloadState.Downloading -> {
                    ActionPill(
                        text = stringResource(R.string.online_fonts_cancel),
                        background = AppColors.CardBg,
                        contentColor = AppColors.Destructive,
                        onClick = onCancel
                    )
                }
                installedPreset != null -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(AppRoundedCornerShape(10.dp))
                                .background(AppColors.CardBg)
                                .clickable(onClick = onDelete),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                AppIcons.Trash,
                                stringResource(R.string.online_fonts_delete),
                                tint = AppColors.TextSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        ActionPill(
                            text = stringResource(if (isActive) R.string.online_fonts_applied else R.string.online_fonts_apply),
                            background = if (isActive) AppColors.Accent.copy(alpha = 0.16f) else AppColors.Accent,
                            contentColor = if (isActive) AppColors.Accent else AppColors.OnAccent,
                            onClick = onApply
                        )
                    }
                }
                else -> {
                    ActionPill(
                        text = stringResource(
                            if (downloadState is FontDownloadState.Failed) R.string.online_fonts_retry
                            else R.string.online_fonts_download
                        ),
                        background = AppColors.Accent,
                        contentColor = AppColors.OnAccent,
                        onClick = onDownload
                    )
                }
            }
        }

        if (item.description.isNotEmpty()) {
            Text(
                text = item.description,
                fontSize = AppType.Caption,
                color = AppColors.TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (item.sampleText.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AppRoundedCornerShape(10.dp))
                    .background(AppColors.CardBg)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Text(
                    text = item.sampleText,
                    fontSize = AppType.BodySmall,
                    fontFamily = previewFamily,
                    color = AppColors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        when (downloadState) {
            is FontDownloadState.Downloading -> {
                val target = downloadState.totalBytes.coerceAtLeast(item.sizeBytes)
                val progress = if (target > 0L) {
                    (downloadState.downloadedBytes.toFloat() / target).coerceIn(0f, 1f)
                } else null
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (progress != null) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth(),
                            color = AppColors.Accent
                        )
                        Text(
                            text = "${formatByteSize(downloadState.downloadedBytes)} / ${formatByteSize(target)}",
                            fontSize = AppType.Caption,
                            color = AppColors.TextSecondary
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = AppColors.Accent
                        )
                    }
                }
            }
            is FontDownloadState.Failed -> {
                Text(
                    text = downloadState.message,
                    fontSize = AppType.Caption,
                    color = AppColors.Destructive
                )
            }
            else -> Unit
        }
    }
}

@Composable
private fun CustomDownloadedFontRow(
    preset: CustomFontPreset,
    isActive: Boolean,
    onApply: () -> Unit,
    onDelete: () -> Unit
) {
    val previewFamily = remember(preset.path) {
        runCatching { FontFamily(Typeface.createFromFile(preset.path)) }.getOrNull() ?: FontFamily.Default
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppRoundedCornerShape(16.dp))
            .background(AppColors.BgGray)
            .then(
                if (isActive) {
                    Modifier.border(1.5.dp, AppColors.Accent, AppRoundedCornerShape(16.dp))
                } else {
                    Modifier
                }
            )
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = preset.name,
                fontSize = AppType.Body,
                fontWeight = FontWeight.SemiBold,
                fontFamily = previewFamily,
                color = AppColors.TextPrimary
            )
            Text(
                text = File(preset.path).extension.uppercase(Locale.ROOT),
                fontSize = AppType.Caption,
                color = AppColors.TextSecondary
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(AppRoundedCornerShape(10.dp))
                    .background(AppColors.CardBg)
                    .clickable(onClick = onDelete),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    AppIcons.Trash,
                    stringResource(R.string.online_fonts_delete),
                    tint = AppColors.TextSecondary,
                    modifier = Modifier.size(15.dp)
                )
            }
            ActionPill(
                text = stringResource(if (isActive) R.string.online_fonts_applied else R.string.online_fonts_apply),
                background = if (isActive) AppColors.Accent.copy(alpha = 0.16f) else AppColors.Accent,
                contentColor = if (isActive) AppColors.Accent else AppColors.OnAccent,
                onClick = onApply
            )
        }
    }
}

@Composable
private fun ActionPill(
    text: String,
    background: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(AppRoundedCornerShape(10.dp))
            .background(background)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = AppType.Caption,
            fontWeight = FontWeight.SemiBold,
            color = contentColor
        )
    }
}

private fun formatByteSize(bytes: Long): String {
    if (bytes <= 0L) return "--"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}
