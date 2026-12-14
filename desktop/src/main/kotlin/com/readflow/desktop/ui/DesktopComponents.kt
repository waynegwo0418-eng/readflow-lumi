package com.readflow.desktop.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.huangder.lumibooks.domain.model.Book
import com.huangder.lumibooks.domain.model.ReadFlowCascadeRhythm
import com.huangder.lumibooks.domain.model.ReadFlowParaMarkerStyle
import com.huangder.lumibooks.domain.model.ReadFlowReflowMode
import com.huangder.lumibooks.domain.model.ReadFlowReflowSettings
import com.readflow.desktop.LocalReadFlowPalette
import org.jetbrains.skia.Image as SkiaImage
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.io.FilenameFilter
import java.util.Locale

@Composable
fun BookCoverThumbnail(book: Book, modifier: Modifier = Modifier) {
    val palette = LocalReadFlowPalette.current
    val bitmap: ImageBitmap? = remember(book.coverPath) {
        book.coverPath?.let { path ->
            val file = File(path)
            if (file.isFile) {
                runCatching { SkiaImage.makeFromEncoded(file.readBytes()).toComposeImageBitmap() }.getOrNull()
            } else null
        }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = book.title,
            modifier = modifier.clip(RoundedCornerShape(8.dp)),
            contentScale = ContentScale.Crop
        )
    } else {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(8.dp))
                .background(palette.bgGray),
            contentAlignment = Alignment.Center
        ) {
            Text(
                book.title.take(2),
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textSecondary
            )
        }
    }
}

@Composable
fun DesktopReflowControls(
    settings: ReadFlowReflowSettings,
    onSettingsChange: (ReadFlowReflowSettings) -> Unit
) {
    val palette = LocalReadFlowPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                ReadFlowReflowMode.ORIGINAL to "原版",
                ReadFlowReflowMode.SENTENCE to "一句一段",
                ReadFlowReflowMode.CASCADE to "意群阶梯"
            ).forEach { (mode, label) ->
                val selected = settings.mode == mode
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) palette.accent else palette.bgGray)
                        .clickable { onSettingsChange(settings.copy(mode = mode)) }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        label,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) palette.onAccent else palette.textPrimary
                    )
                }
            }
        }

        if (settings.isCascade) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    ReadFlowCascadeRhythm.BALANCED to "适中 13-19字",
                    ReadFlowCascadeRhythm.RELAXED to "舒展 17-23字",
                    ReadFlowCascadeRhythm.WIDE to "长行 22-28字",
                    ReadFlowCascadeRhythm.EXPANSIVE to "宽幅 28-35字"
                ).forEach { (rhythm, label) ->
                    val selected = settings.rhythm == rhythm
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) palette.accent.copy(alpha = 0.16f) else palette.bgGray)
                            .border(
                                width = 1.dp,
                                color = if (selected) palette.accent else palette.bgGray,
                                shape = RoundedCornerShape(8.dp)
                            )
                            .clickable { onSettingsChange(settings.copy(rhythm = rhythm)) }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(label, fontSize = 12.sp, color = if (selected) palette.accent else palette.textPrimary)
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text("阶梯缩进", fontSize = 12.sp, color = palette.textPrimary)
                Switch(
                    checked = settings.cascadeIndent,
                    onCheckedChange = { onSettingsChange(settings.copy(cascadeIndent = it)) }
                )
            }
        }

        if (settings.isActive) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("原段首标记：", fontSize = 12.sp, color = palette.textSecondary)
                listOf(
                    ReadFlowParaMarkerStyle.BAR to "竖条",
                    ReadFlowParaMarkerStyle.DOT to "圆点",
                    ReadFlowParaMarkerStyle.DIVIDER to "分割线",
                    ReadFlowParaMarkerStyle.NONE to "无"
                ).forEach { (marker, label) ->
                    val selected = settings.paraMarkerStyle == marker
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) palette.accent else palette.bgGray)
                            .clickable { onSettingsChange(settings.copy(paraMarkerStyle = marker)) }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(label, fontSize = 12.sp, color = if (selected) palette.onAccent else palette.textPrimary)
                    }
                }
            }
        }
    }
}

@Composable
fun SearchInputBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalReadFlowPalette.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(palette.bgGray)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Search, null, tint = palette.textSecondary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(placeholder, fontSize = 13.sp, color = palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                cursorBrush = SolidColor(palette.accent),
                textStyle = TextStyle(color = palette.textPrimary, fontSize = 13.sp),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (value.isNotEmpty()) {
            Icon(
                Icons.Rounded.Close,
                null,
                tint = palette.textSecondary,
                modifier = Modifier.size(15.dp).clickable { onValueChange("") }
            )
        }
    }
}

@Composable
fun PlainInputBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    maskInput: Boolean = false
) {
    val palette = LocalReadFlowPalette.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(palette.bgGray)
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        if (value.isEmpty()) {
            Text(placeholder, fontSize = 13.sp, color = palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            visualTransformation = if (maskInput) androidx.compose.ui.text.input.PasswordVisualTransformation()
            else androidx.compose.ui.text.input.VisualTransformation.None,
            cursorBrush = SolidColor(palette.accent),
            textStyle = TextStyle(color = palette.textPrimary, fontSize = 13.sp),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun StatusBanner(
    message: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalReadFlowPalette.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = palette.cardBg,
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(message, fontSize = 13.sp, color = palette.textPrimary)
            IconButton(onClick = onDismiss, modifier = Modifier.size(24.dp)) {
                Icon(Icons.Rounded.Close, "关闭", tint = palette.textSecondary, modifier = Modifier.size(15.dp))
            }
        }
    }
}

fun pickFilesDialog(title: String, extensions: Set<String>): List<File> {
    val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD).apply {
        isMultipleMode = true
        filenameFilter = FilenameFilter { _, name ->
            val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
            ext in extensions
        }
        isVisible = true
    }
    return dialog.files?.toList().orEmpty()
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "--"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
    return String.format(Locale.US, "%.1f MB", kb / 1024.0)
}

fun formatDurationZh(ms: Long): String {
    if (ms <= 0L) return "0 分钟"
    val totalMin = (ms / 60_000L).coerceAtLeast(1L)
    val hours = totalMin / 60L
    val mins = totalMin % 60L
    return when {
        hours > 0L && mins > 0L -> "${hours} 小时 ${mins} 分"
        hours > 0L -> "${hours} 小时"
        else -> "${mins} 分钟"
    }
}
