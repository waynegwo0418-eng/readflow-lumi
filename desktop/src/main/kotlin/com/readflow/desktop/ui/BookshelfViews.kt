package com.readflow.desktop.ui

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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Label
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.ViewColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.huangder.lumibooks.domain.model.Book
import com.readflow.desktop.DesktopAppState
import com.readflow.desktop.LocalReadFlowPalette
import java.util.Locale
import kotlin.math.abs

private sealed interface ShelfFilter {
    data object All : ShelfFilter
    data object Favorites : ShelfFilter
    data class Folder(val folderId: String) : ShelfFilter
    data class Tag(val tagId: String) : ShelfFilter
}

private val SpinePalette = listOf(
    Color(0xFF4A6FA5),
    Color(0xFF8E4A49),
    Color(0xFF4D7C5D),
    Color(0xFF6B5B8C),
    Color(0xFF9E6B43),
    Color(0xFF3E6B7E),
    Color(0xFF7B5E57)
)

@Composable
fun BookshelfScreen(appState: DesktopAppState) {
    val palette = LocalReadFlowPalette.current
    var query by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf<ShelfFilter>(ShelfFilter.All) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var showCreateTagDialog by remember { mutableStateOf(false) }
    var managingBook by remember { mutableStateOf<Book?>(null) }

    val folderIdsByBook = remember(appState.bookFolderLinks) {
        appState.bookFolderLinks.groupBy({ it.bookId }, { it.folderId })
            .mapValues { it.value.toSet() }
    }
    val tagIdsByBook = remember(appState.bookTagLinks) {
        appState.bookTagLinks.groupBy({ it.bookId }, { it.tagId })
            .mapValues { it.value.toSet() }
    }

    val filteredBooks = remember(appState.books, query, activeFilter, folderIdsByBook, tagIdsByBook) {
        val q = query.trim().lowercase(Locale.ROOT)
        appState.books.filter { book ->
            val filterOk = when (val f = activeFilter) {
                ShelfFilter.All -> true
                ShelfFilter.Favorites -> book.isFavorite
                is ShelfFilter.Folder -> folderIdsByBook[book.id]?.contains(f.folderId) == true
                is ShelfFilter.Tag -> tagIdsByBook[book.id]?.contains(f.tagId) == true
            }
            if (!filterOk) return@filter false
            if (q.isEmpty()) return@filter true
            book.title.lowercase(Locale.ROOT).contains(q) ||
                book.author.lowercase(Locale.ROOT).contains(q)
        }
    }

    Column(Modifier.fillMaxSize().padding(28.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "书架 (${filteredBooks.size})",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary
                )
                Text(
                    "支持将本地 EPUB / TXT / Markdown 图书直接拖入窗口导入",
                    fontSize = 12.sp,
                    color = palette.textSecondary
                )
            }

            // Layout switcher: Grid / List / Spine
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.bgGray)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                listOf(
                    Triple("grid", "网格", Icons.Rounded.GridView),
                    Triple("list", "列表", Icons.AutoMirrored.Rounded.ViewList),
                    Triple("spine", "书脊", Icons.Rounded.ViewColumn)
                ).forEach { (key, label, icon) ->
                    val selected = appState.bookshelfLayout == key
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) palette.cardBg else Color.Transparent)
                            .clickable { appState.saveBookshelfLayout(key) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            icon,
                            label,
                            tint = if (selected) palette.accent else palette.textSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            label,
                            fontSize = 12.sp,
                            color = if (selected) palette.textPrimary else palette.textSecondary,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }

            SearchInputBar(
                value = query,
                onValueChange = { query = it },
                placeholder = "搜索书名或作者",
                modifier = Modifier.width(210.dp)
            )

            if (appState.webdavConfig.serverUrl.isNotBlank()) {
                IconButton(
                    onClick = { appState.syncWebdavNow() },
                    enabled = !appState.isWebdavSyncing
                ) {
                    if (appState.isWebdavSyncing) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = palette.accent)
                    } else {
                        Icon(Icons.Rounded.CloudSync, "立即同步 WebDAV", tint = palette.accent)
                    }
                }
            }

            Button(
                onClick = {
                    val picked = pickFilesDialog(
                        title = "选择电子书 (EPUB / TXT / Markdown)",
                        extensions = setOf("epub", "txt", "md", "markdown")
                    )
                    appState.importFiles(picked)
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("导入电子书")
            }
        }

        Spacer(Modifier.height(12.dp))

        // Folder & Tag filter bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChipPill("全部", activeFilter == ShelfFilter.All) { activeFilter = ShelfFilter.All }
            FilterChipPill("收藏", activeFilter == ShelfFilter.Favorites) { activeFilter = ShelfFilter.Favorites }
            appState.folders.forEach { folder ->
                FilterChipPill("📁 ${folder.name}", activeFilter == ShelfFilter.Folder(folder.id)) {
                    activeFilter = ShelfFilter.Folder(folder.id)
                }
            }
            appState.tags.forEach { tag ->
                FilterChipPill("# ${tag.name}", activeFilter == ShelfFilter.Tag(tag.id)) {
                    activeFilter = ShelfFilter.Tag(tag.id)
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .border(1.dp, palette.divider, RoundedCornerShape(16.dp))
                    .clickable { showCreateFolderDialog = true }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Rounded.CreateNewFolder, null, tint = palette.textSecondary, modifier = Modifier.size(14.dp))
                    Text("新建分类", fontSize = 12.sp, color = palette.textSecondary)
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .border(1.dp, palette.divider, RoundedCornerShape(16.dp))
                    .clickable { showCreateTagDialog = true }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Rounded.Label, null, tint = palette.textSecondary, modifier = Modifier.size(14.dp))
                    Text("新建标签", fontSize = 12.sp, color = palette.textSecondary)
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        if (filteredBooks.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.LibraryBooks, null, tint = palette.textSecondary, modifier = Modifier.size(44.dp))
                    Text(
                        if (appState.books.isEmpty()) "点击右上角「导入电子书」或直接拖拽图书文件到窗口" else "当前筛选下暂无书籍",
                        color = palette.textSecondary,
                        fontSize = 14.sp
                    )
                }
            }
        } else {
            when (appState.bookshelfLayout) {
                "list" -> BookshelfListView(
                    books = filteredBooks,
                    onOpen = { appState.openBook(it) },
                    onToggleFav = { appState.toggleFavorite(it) },
                    onTogglePin = { appState.togglePinned(it) },
                    onManageMeta = { managingBook = it },
                    onDelete = { appState.deleteBook(it) }
                )
                "spine" -> BookshelfSpineView(
                    books = filteredBooks,
                    onOpen = { appState.openBook(it) }
                )
                else -> BookshelfGridView(
                    books = filteredBooks,
                    onOpen = { appState.openBook(it) },
                    onToggleFav = { appState.toggleFavorite(it) },
                    onTogglePin = { appState.togglePinned(it) },
                    onManageMeta = { managingBook = it },
                    onDelete = { appState.deleteBook(it) }
                )
            }
        }
    }

    if (showCreateFolderDialog) {
        CreateTextItemDialog(
            title = "新建书架分类",
            placeholder = "输入分类名称（最多 20 字）",
            onConfirm = { name ->
                appState.createFolder(name)
                showCreateFolderDialog = false
            },
            onDismiss = { showCreateFolderDialog = false }
        )
    }

    if (showCreateTagDialog) {
        CreateTextItemDialog(
            title = "新建图书标签",
            placeholder = "输入标签名称（最多 20 字）",
            onConfirm = { name ->
                appState.createTag(name)
                showCreateTagDialog = false
            },
            onDismiss = { showCreateTagDialog = false }
        )
    }

    managingBook?.let { target ->
        BookOrganizationDialog(
            book = target,
            appState = appState,
            selectedFolders = folderIdsByBook[target.id].orEmpty(),
            selectedTags = tagIdsByBook[target.id].orEmpty(),
            onDismiss = { managingBook = null }
        )
    }
}

@Composable
private fun FilterChipPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalReadFlowPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) palette.accent else palette.bgGray)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) palette.onAccent else palette.textPrimary
        )
    }
}

@Composable
private fun BookshelfGridView(
    books: List<Book>,
    onOpen: (Book) -> Unit,
    onToggleFav: (Book) -> Unit,
    onTogglePin: (Book) -> Unit,
    onManageMeta: (Book) -> Unit,
    onDelete: (Book) -> Unit
) {
    val palette = LocalReadFlowPalette.current
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 235.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        items(books, key = { it.id }) { book ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onOpen(book) },
                shape = RoundedCornerShape(16.dp),
                color = palette.cardBg
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BookCoverThumbnail(book, Modifier.size(width = 60.dp, height = 86.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                book.title,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                book.author,
                                fontSize = 12.sp,
                                color = palette.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${book.format.name} · ${(book.readingProgress * 100f).toInt().coerceIn(0, 100)}%",
                                fontSize = 11.sp,
                                color = palette.accent
                            )
                        }
                    }
                    LinearProgressIndicator(
                        progress = { book.readingProgress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)),
                        color = palette.accent,
                        trackColor = palette.bgGray
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row {
                            IconButton(onClick = { onToggleFav(book) }, modifier = Modifier.size(28.dp)) {
                                Icon(
                                    if (book.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    "收藏",
                                    tint = if (book.isFavorite) palette.accent else palette.textSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            IconButton(onClick = { onTogglePin(book) }, modifier = Modifier.size(28.dp)) {
                                Icon(
                                    Icons.Rounded.PushPin,
                                    "置顶",
                                    tint = if (book.isPinned) palette.accent else palette.textSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            IconButton(onClick = { onManageMeta(book) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Rounded.Label, "分类与标签", tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                        IconButton(onClick = { onDelete(book) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Delete, "移除", tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BookshelfListView(
    books: List<Book>,
    onOpen: (Book) -> Unit,
    onToggleFav: (Book) -> Unit,
    onTogglePin: (Book) -> Unit,
    onManageMeta: (Book) -> Unit,
    onDelete: (Book) -> Unit
) {
    val palette = LocalReadFlowPalette.current
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        items(books, key = { it.id }) { book ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onOpen(book) },
                shape = RoundedCornerShape(14.dp),
                color = palette.cardBg
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BookCoverThumbnail(book, Modifier.size(width = 40.dp, height = 56.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(book.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${book.author} · ${book.format.name}", fontSize = 12.sp, color = palette.textSecondary, maxLines = 1)
                    }
                    Column(modifier = Modifier.width(120.dp), horizontalAlignment = Alignment.End) {
                        Text("${(book.readingProgress * 100f).toInt().coerceIn(0, 100)}%", fontSize = 12.sp, color = palette.accent, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { book.readingProgress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(3.dp),
                            color = palette.accent,
                            trackColor = palette.bgGray
                        )
                    }
                    IconButton(onClick = { onToggleFav(book) }) {
                        Icon(if (book.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "收藏", tint = if (book.isFavorite) palette.accent else palette.textSecondary, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { onTogglePin(book) }) {
                        Icon(Icons.Rounded.PushPin, "置顶", tint = if (book.isPinned) palette.accent else palette.textSecondary, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { onManageMeta(book) }) {
                        Icon(Icons.Rounded.Label, "分类标签", tint = palette.textSecondary, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { onDelete(book) }) {
                        Icon(Icons.Rounded.Delete, "移除", tint = palette.textSecondary, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun BookshelfSpineView(
    books: List<Book>,
    onOpen: (Book) -> Unit
) {
    val palette = LocalReadFlowPalette.current
    val plankColor = if (palette.isDark) Color(0xFF3B2E26) else Color(0xFFD7B899)
    val rows = remember(books) { books.chunked(9) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        rows.forEach { rowBooks ->
            Column(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    rowBooks.forEach { book ->
                        val color = SpinePalette[abs(book.id.hashCode()) % SpinePalette.size]
                        val extraHeight = (abs(book.title.hashCode()) % 26).dp
                        val spineHeight = 166.dp + extraHeight
                        val spineWidth = (42 + (abs(book.author.hashCode()) % 14)).dp
                        Box(
                            modifier = Modifier
                                .width(spineWidth)
                                .height(spineHeight)
                                .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                .background(color)
                                .clickable { onOpen(book) }
                                .padding(vertical = 10.dp, horizontal = 5.dp),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Column(
                                modifier = Modifier.fillMaxHeight(),
                                verticalArrangement = Arrangement.SpaceBetween,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = book.title.take(10).toCharArray().joinToString("\n"),
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    lineHeight = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    textAlign = TextAlign.Center,
                                    maxLines = 8,
                                    overflow = TextOverflow.Clip
                                )
                                Text(
                                    text = book.format.name,
                                    color = Color.White.copy(alpha = 0.72f),
                                    fontSize = 9.sp
                                )
                            }
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(plankColor)
                )
            }
        }
    }
}

@Composable
private fun CreateTextItemDialog(
    title: String,
    placeholder: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalReadFlowPalette.current
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { PlainInputBar(text, { text = it.take(20) }, placeholder, Modifier.fillMaxWidth()) },
        confirmButton = {
            Button(
                onClick = { onConfirm(text) },
                enabled = text.trim().isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
            ) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun BookOrganizationDialog(
    book: Book,
    appState: DesktopAppState,
    selectedFolders: Set<String>,
    selectedTags: Set<String>,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("分类与标签 · ${book.title}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("所属分类", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                if (appState.folders.isEmpty()) {
                    Text("暂无分类，可在书架顶部点击「新建分类」添加", fontSize = 12.sp)
                } else {
                    appState.folders.forEach { folder ->
                        val checked = folder.id in selectedFolders
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                appState.toggleBookInFolder(book.id, folder.id, !checked)
                            },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = checked, onCheckedChange = {
                                appState.toggleBookInFolder(book.id, folder.id, it)
                            })
                            Text(folder.name, fontSize = 13.sp)
                        }
                    }
                }
                Text("图书标签", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                if (appState.tags.isEmpty()) {
                    Text("暂无标签，可在书架顶部点击「新建标签」添加", fontSize = 12.sp)
                } else {
                    appState.tags.forEach { tag ->
                        val checked = tag.id in selectedTags
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                appState.toggleBookTag(book.id, tag.id, !checked)
                            },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = checked, onCheckedChange = {
                                appState.toggleBookTag(book.id, tag.id, it)
                            })
                            Text(tag.name, fontSize = 13.sp)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("完成") } }
    )
}
