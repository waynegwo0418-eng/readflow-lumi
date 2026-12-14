package com.readflow.desktop.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.huangder.lumibooks.domain.model.Note
import com.readflow.desktop.DesktopAppState
import com.readflow.desktop.LocalReadFlowPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun NotesScreen(appState: DesktopAppState) {
    val palette = LocalReadFlowPalette.current
    var search by remember { mutableStateOf("") }
    var selectedBookId by remember { mutableStateOf<String?>(null) }
    var editingNote by remember { mutableStateOf<Note?>(null) }

    val booksById = remember(appState.books) { appState.books.associateBy { it.id } }
    val filteredNotes = remember(appState.allNotes, search, selectedBookId) {
        val q = search.trim().lowercase(Locale.ROOT)
        appState.allNotes.filter { note ->
            if (selectedBookId != null && note.bookId != selectedBookId) return@filter false
            if (q.isEmpty()) return@filter true
            note.selectedText.lowercase(Locale.ROOT).contains(q) ||
                note.note.lowercase(Locale.ROOT).contains(q)
        }
    }
    val dateFormat = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }

    Column(Modifier.fillMaxSize().padding(28.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text("笔记与书摘 (${filteredNotes.size})", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                Text("支持与手机端通过 WebDAV 合并同步高亮、书签与批注", fontSize = 12.sp, color = palette.textSecondary)
            }
            SearchInputBar(search, { search = it }, "搜索摘录正文或想法笔记", Modifier.width(260.dp))
        }

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BookFilterChip("全部书籍", selectedBookId == null) { selectedBookId = null }
            appState.books.forEach { book ->
                BookFilterChip(book.title.take(12), selectedBookId == book.id) { selectedBookId = book.id }
            }
        }

        Spacer(Modifier.height(16.dp))

        if (filteredNotes.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.FormatQuote, null, tint = palette.textSecondary, modifier = Modifier.size(44.dp))
                    Text(
                        "暂无书摘笔记，阅读时可点击右上角「记笔记」或从手机端 WebDAV 同步",
                        color = palette.textSecondary,
                        fontSize = 14.sp
                    )
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(filteredNotes, key = { "${it.id}-${it.createdAt}" }) { note ->
                    val book = booksById[note.bookId]
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = palette.cardBg
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "${book?.title ?: "未知书籍"} · 第 ${note.chapterIndex + 1} 章",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.accent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    dateFormat.format(Date(note.createdAt)),
                                    fontSize = 11.sp,
                                    color = palette.textSecondary
                                )
                                if (book != null) {
                                    IconButton(
                                        onClick = { appState.openBook(book, targetChapterIndex = note.chapterIndex) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, "定位阅读", tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                                    }
                                }
                                IconButton(
                                    onClick = { editingNote = note },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Rounded.Edit, "编辑想法", tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                                }
                                IconButton(
                                    onClick = { appState.deleteNote(note.id) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Rounded.Delete, "删除", tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                                }
                            }

                            if (note.selectedText.isNotBlank()) {
                                Row(Modifier.fillMaxWidth()) {
                                    Box(
                                        Modifier
                                            .width(3.dp)
                                            .height(22.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(palette.accent)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        note.selectedText,
                                        fontSize = 14.sp,
                                        color = palette.textPrimary
                                    )
                                }
                            }

                            if (note.note.isNotBlank()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(palette.bgGray)
                                        .padding(10.dp)
                                ) {
                                    Text(
                                        "想法：${note.note}",
                                        fontSize = 13.sp,
                                        color = palette.textSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingNote?.let { target ->
        var text by remember(target.id) { mutableStateOf(target.note) }
        AlertDialog(
            onDismissRequest = { editingNote = null },
            title = { Text("编辑笔记想法") },
            text = { PlainInputBar(text, { text = it }, "输入批注或想法内容", Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(
                    onClick = {
                        appState.updateNoteContent(target.id, text.trim())
                        editingNote = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
                ) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { editingNote = null }) { Text("取消") } }
        )
    }
}

@Composable
private fun BookFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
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
            color = if (selected) palette.onAccent else palette.textPrimary
        )
    }
}
