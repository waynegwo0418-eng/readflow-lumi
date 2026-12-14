package com.readflow.desktop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FontDownload
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.huangder.lumibooks.domain.model.FontDownloadState
import com.huangder.lumibooks.domain.model.OnlineFontCategory
import com.huangder.lumibooks.domain.model.parseAppAccentArgb
import com.readflow.desktop.DesktopAccentPresets
import com.readflow.desktop.DesktopAppState
import com.readflow.desktop.LocalReadFlowPalette
import com.readflow.desktop.core.DesktopFontManager
import java.awt.Desktop
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(appState: DesktopAppState) {
    val palette = LocalReadFlowPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("ReadFlow", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                Spacer(Modifier.height(4.dp))
                Text("基于 Lumi_Books · 双端云同步 & 意群阶梯 / 一句一段阅读器", fontSize = 14.sp, color = palette.textSecondary)
            }
            Button(
                onClick = {
                    val picked = pickFilesDialog("导入电子书 (EPUB / TXT / Markdown)", setOf("epub", "txt", "md", "markdown"))
                    appState.importFiles(picked)
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("导入图书")
            }
        }

        val recent = appState.books.firstOrNull()
        Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = palette.cardBg) {
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("继续阅读", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
                if (recent == null) {
                    Text(
                        "书架暂时为空，可直接把桌面上的 EPUB / TXT / Markdown 拖入窗口，或点击右上角「导入图书」。",
                        fontSize = 14.sp,
                        color = palette.textSecondary
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        BookCoverThumbnail(recent, Modifier.size(width = 68.dp, height = 96.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(recent.title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
                            Text("${recent.author} · ${recent.format.name}", fontSize = 13.sp, color = palette.textSecondary)
                            val pct = (recent.readingProgress * 100f).toInt().coerceIn(0, 100)
                            Text("阅读进度 $pct% · 累计阅读 ${formatDurationZh(appState.totalReadingMs)}", fontSize = 12.sp, color = palette.accent)
                        }
                        Button(
                            onClick = { appState.openBook(recent) },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.MenuBook, null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("继续阅读")
                        }
                    }
                }
            }
        }

        Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = palette.cardBg) {
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("默认重排模式", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
                DesktopReflowControls(settings = appState.reflowSettings, onSettingsChange = appState::saveReflowSettings)
            }
        }
    }
}

private enum class DesktopFontFilter(val label: String) {
    ALL("全部"),
    SERIF("宋体"),
    KAI("楷体"),
    SANS("黑体"),
    LATIN("英文"),
    INSTALLED("已下载")
}

@Composable
fun OnlineFontsScreen(appState: DesktopAppState) {
    val palette = LocalReadFlowPalette.current
    val downloadStates by appState.downloadStates.collectAsState()
    var filter by remember { mutableStateOf(DesktopFontFilter.ALL) }
    var search by remember { mutableStateOf("") }
    var showCustomUrl by remember { mutableStateOf(false) }
    var customUrl by remember { mutableStateOf("") }
    var customName by remember { mutableStateOf("") }

    val customById = remember(appState.customFonts) { appState.customFonts.associateBy { it.id } }
    val customUrlState = downloadStates[DesktopFontManager.CUSTOM_URL_STATE_KEY] ?: FontDownloadState.Idle

    val filtered = remember(appState.onlineFonts, filter, search, customById) {
        val q = search.trim().lowercase(Locale.ROOT)
        appState.onlineFonts.filter { item ->
            val installed = customById[item.presetId]?.let { File(it.path).isFile } == true
            val catMatch = when (filter) {
                DesktopFontFilter.ALL -> true
                DesktopFontFilter.SERIF -> item.category == OnlineFontCategory.SERIF
                DesktopFontFilter.KAI -> item.category == OnlineFontCategory.KAI
                DesktopFontFilter.SANS -> item.category == OnlineFontCategory.SANS
                DesktopFontFilter.LATIN -> item.category == OnlineFontCategory.LATIN
                DesktopFontFilter.INSTALLED -> installed
            }
            if (!catMatch) return@filter false
            if (q.isEmpty()) return@filter true
            item.name.lowercase(Locale.ROOT).contains(q) ||
                item.englishName.lowercase(Locale.ROOT).contains(q) ||
                item.description.lowercase(Locale.ROOT).contains(q)
        }
    }

    Column(Modifier.fillMaxSize().padding(28.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text("在线字体中心", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                Text("共收录 ${appState.onlineFonts.size} 款开源字体 · 支持拖入本地 .ttf / .otf 字体", fontSize = 13.sp, color = palette.textSecondary)
            }
            OutlinedButton(
                onClick = {
                    val picked = pickFilesDialog("导入本地字体 (.ttf / .otf / .ttc)", setOf("ttf", "otf", "ttc"))
                    picked.firstOrNull()?.let { appState.importLocalFontFile(it) }
                },
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(Icons.Rounded.FontDownload, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("本地导入")
            }
            OutlinedButton(onClick = { showCustomUrl = !showCustomUrl }, shape = RoundedCornerShape(10.dp)) {
                Icon(Icons.Rounded.Link, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("自定义链接")
            }
            IconButton(onClick = { appState.loadOnlineFonts(forceRefresh = true) }) {
                if (appState.catalogLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Rounded.Refresh, "刷新列表", tint = palette.textPrimary)
                }
            }
        }

        AnimatedVisibility(showCustomUrl) {
            Surface(modifier = Modifier.fillMaxWidth().padding(top = 12.dp), shape = RoundedCornerShape(14.dp), color = palette.cardBg) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SearchInputBar(customUrl, { customUrl = it }, "输入 https:// 字体直链 (.ttf / .otf / .ttc)", Modifier.fillMaxWidth())
                    SearchInputBar(customName, { customName = it }, "显示名称（可选，最多 12 字）", Modifier.fillMaxWidth())
                    if (customUrlState is FontDownloadState.Failed) {
                        Text(customUrlState.message, color = palette.destructive, fontSize = 12.sp)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Button(
                            onClick = { appState.downloadCustomFontUrl(customUrl, customName) },
                            enabled = customUrl.isNotBlank() && customUrlState !is FontDownloadState.Downloading,
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                            shape = RoundedCornerShape(10.dp)
                        ) { Text("下载并应用") }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DesktopFontFilter.entries.forEach { entry ->
                    val selected = filter == entry
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (selected) palette.accent else palette.bgGray)
                            .clickable { filter = entry }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            entry.label,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) palette.onAccent else palette.textPrimary
                        )
                    }
                }
            }
            SearchInputBar(search, { search = it }, "搜索字体或授权协议", Modifier.width(240.dp))
        }

        Spacer(Modifier.height(14.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            items(filtered, key = { it.id }) { item ->
                val installed = customById[item.presetId]?.takeIf { File(it.path).isFile }
                val dlState = downloadStates[item.id] ?: FontDownloadState.Idle
                val isActive = appState.activeFontType == item.fontTypeKey
                val previewFamily = remember(installed?.path) { appState.resolvePresetFontFamily(installed) }

                Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = palette.cardBg) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(item.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, fontFamily = previewFamily, color = palette.textPrimary)
                                Text("${item.englishName} · ${item.format} · ${formatBytes(item.sizeBytes)} · ${item.license}", fontSize = 12.sp, color = palette.textSecondary)
                            }
                            when {
                                dlState is FontDownloadState.Downloading -> OutlinedButton(
                                    onClick = { appState.cancelFontDownload(item.id) },
                                    shape = RoundedCornerShape(10.dp)
                                ) { Text("取消", color = palette.destructive) }
                                installed != null -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    IconButton(onClick = { appState.deleteCustomFont(installed.id) }) {
                                        Icon(Icons.Rounded.Delete, "删除", tint = palette.textSecondary)
                                    }
                                    Button(
                                        onClick = { appState.selectFont(item.fontTypeKey) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (isActive) palette.bgGray else palette.accent,
                                            contentColor = if (isActive) palette.accent else palette.onAccent
                                        ),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        if (isActive) {
                                            Icon(Icons.Rounded.Check, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                        }
                                        Text(if (isActive) "使用中" else "应用")
                                    }
                                }
                                else -> Button(
                                    onClick = { appState.downloadOnlineFont(item) },
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                                    shape = RoundedCornerShape(10.dp)
                                ) { Text(if (dlState is FontDownloadState.Failed) "重试" else "下载") }
                            }
                        }

                        Text(item.description, fontSize = 13.sp, color = palette.textSecondary)

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.bgGray)
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            Text(item.sampleText, fontSize = 14.sp, fontFamily = previewFamily, color = palette.textPrimary)
                        }

                        if (dlState is FontDownloadState.Downloading) {
                            val total = dlState.totalBytes.coerceAtLeast(item.sizeBytes)
                            val progress = if (total > 0L) (dlState.downloadedBytes.toFloat() / total).coerceIn(0f, 1f) else null
                            if (progress != null) {
                                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(), color = palette.accent)
                                Text("${formatBytes(dlState.downloadedBytes)} / ${formatBytes(total)}", fontSize = 11.sp, color = palette.textSecondary)
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = palette.accent)
                            }
                        } else if (dlState is FontDownloadState.Failed) {
                            Text(dlState.message, fontSize = 12.sp, color = palette.destructive)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(appState: DesktopAppState) {
    val palette = LocalReadFlowPalette.current
    var urlInput by remember(appState.webdavConfig.serverUrl) { mutableStateOf(appState.webdavConfig.serverUrl) }
    var userInput by remember(appState.webdavConfig.username) { mutableStateOf(appState.webdavConfig.username) }
    var passInput by remember(appState.webdavPassword) { mutableStateOf(appState.webdavPassword) }
    var pathInput by remember(appState.webdavConfig.syncPath) { mutableStateOf(appState.webdavConfig.syncPath) }
    var syncBooks by remember(appState.webdavConfig.syncBookFiles) { mutableStateOf(appState.webdavConfig.syncBookFiles) }
    var syncData by remember(appState.webdavConfig.syncReadingData) { mutableStateOf(appState.webdavConfig.syncReadingData) }
    val dateFmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("设置", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)

        Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = palette.cardBg) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("深色外观", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = palette.textPrimary)
                        Text("切换桌面端浅色 / 深色界面主题", fontSize = 12.sp, color = palette.textSecondary)
                    }
                    Switch(checked = appState.darkTheme, onCheckedChange = appState::toggleDarkMode)
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("主题强调色（Lumi 调色板）", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = palette.textPrimary)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        DesktopAccentPresets.forEach { (hex, label) ->
                            val selected = appState.accentHex.equals(hex, ignoreCase = true)
                            val swatch = Color(parseAppAccentArgb(hex))
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.bgGray)
                                    .border(
                                        width = if (selected) 2.dp else 0.dp,
                                        color = if (selected) swatch else Color.Transparent,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .clickable { appState.saveAccentHex(hex) }
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(Modifier.size(12.dp).clip(CircleShape).background(swatch))
                                Text(label, fontSize = 12.sp, color = palette.textPrimary)
                            }
                        }
                    }
                }
            }
        }

        // WebDAV bidirectional sync configuration card
        Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = palette.cardBg) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.CloudSync, null, tint = palette.accent)
                    Column(Modifier.weight(1f)) {
                        Text("WebDAV 双向云同步（与手机 ReadFlow 互通）", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
                        val lastSyncLabel = if (appState.webdavConfig.lastSyncTime > 0L) {
                            "上次同步：${dateFmt.format(Date(appState.webdavConfig.lastSyncTime))}"
                        } else {
                            "尚未执行同步 · 目录与手机端 LumiBooks 默认协议完全一致"
                        }
                        Text(lastSyncLabel, fontSize = 12.sp, color = palette.textSecondary)
                    }
                }

                PlainInputBar(urlInput, { urlInput = it }, "WebDAV 地址（如 https://dav.jianguoyun.com/dav/）", Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PlainInputBar(userInput, { userInput = it }, "用户名 / 邮箱", Modifier.weight(1f))
                    PlainInputBar(passInput, { passInput = it }, "应用授权密码", Modifier.weight(1f), maskInput = true)
                }
                PlainInputBar(pathInput, { pathInput = it }, "同步目录名（默认 LumiBooks）", Modifier.fillMaxWidth())

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { syncBooks = !syncBooks }) {
                        Checkbox(checked = syncBooks, onCheckedChange = { syncBooks = it })
                        Text("同步图书文件与封面", fontSize = 13.sp, color = palette.textPrimary)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { syncData = !syncData }) {
                        Checkbox(checked = syncData, onCheckedChange = { syncData = it })
                        Text("同步阅读进度、书签与笔记", fontSize = 13.sp, color = palette.textPrimary)
                    }
                }

                appState.webdavStatusText?.let { msg ->
                    Text(msg, fontSize = 12.sp, color = palette.accent)
                }

                val buildCurrentConfig = {
                    appState.webdavConfig.copy(
                        enabled = true,
                        serverUrl = urlInput,
                        username = userInput,
                        syncPath = pathInput.ifBlank { "LumiBooks" },
                        syncBookFiles = syncBooks,
                        syncReadingData = syncData
                    )
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                    OutlinedButton(
                        onClick = { appState.saveWebdavSettings(buildCurrentConfig(), passInput) },
                        shape = RoundedCornerShape(10.dp)
                    ) { Text("保存配置") }
                    OutlinedButton(
                        onClick = { appState.testWebdavConnection(buildCurrentConfig(), passInput) },
                        enabled = !appState.isWebdavSyncing,
                        shape = RoundedCornerShape(10.dp)
                    ) { Text("测试连接") }
                    Button(
                        onClick = { appState.syncWebdavNow(buildCurrentConfig(), passInput) },
                        enabled = !appState.isWebdavSyncing,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        if (appState.isWebdavSyncing) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = palette.onAccent)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(if (appState.isWebdavSyncing) "同步中…" else "立即同步")
                    }
                }
            }
        }

        Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = palette.cardBg) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("本地数据目录", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = palette.textPrimary)
                Text(appState.paths.rootDir.absolutePath, fontSize = 12.sp, color = palette.textSecondary)
                OutlinedButton(
                    onClick = {
                        runCatching {
                            if (Desktop.isDesktopSupported()) {
                                Desktop.getDesktop().open(appState.paths.rootDir)
                            }
                        }
                    },
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("在文件管理器中打开")
                }
            }
        }

        Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = palette.cardBg) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("关于 ReadFlow Desktop", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = palette.textPrimary)
                Text("版本：v1.0.0-desktop (Phase 2 架构)", fontSize = 13.sp, color = palette.textSecondary)
                Text("基于开源项目 Lumi_Books (Apache-2.0) 构建", fontSize = 12.sp, color = palette.textSecondary)
            }
        }
    }
}
