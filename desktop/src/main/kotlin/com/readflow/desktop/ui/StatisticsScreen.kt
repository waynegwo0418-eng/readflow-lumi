package com.readflow.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.readflow.desktop.DesktopAppState
import com.readflow.desktop.LocalReadFlowPalette

@Composable
fun StatisticsScreen(appState: DesktopAppState) {
    val palette = LocalReadFlowPalette.current
    val activeDays = remember(appState.dailyTotals) {
        appState.dailyTotals.count { it.totalDuration > 0L }
    }
    val maxDaily = remember(appState.dailyTotals) {
        (appState.dailyTotals.maxOfOrNull { it.totalDuration } ?: 0L).coerceAtLeast(1L)
    }
    val booksById = remember(appState.books) { appState.books.associateBy { it.id } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Text("阅读统计", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            KpiCard("累计阅读时长", formatDurationZh(appState.totalReadingMs), Modifier.weight(1f))
            KpiCard("近14天活跃天数", "$activeDays 天", Modifier.weight(1f))
            KpiCard("馆藏图书", "${appState.books.size} 本", Modifier.weight(1f))
            KpiCard("书摘与笔记", "${appState.allNotes.size} 条", Modifier.weight(1f))
        }

        Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = palette.cardBg) {
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("最近 14 天阅读分布", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
                Row(
                    modifier = Modifier.fillMaxWidth().height(170.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    appState.dailyTotals.forEach { day ->
                        val ratio = (day.totalDuration.toFloat() / maxDaily.toFloat()).coerceIn(0f, 1f)
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.65f)
                                    .height((ratio * 124f).coerceAtLeast(6f).dp)
                                    .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                    .background(if (day.totalDuration > 0L) palette.accent else palette.bgGray)
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                day.date.takeLast(5),
                                fontSize = 10.sp,
                                color = palette.textSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = palette.cardBg) {
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("书籍阅读时长排行", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
                val ranked = appState.readingDurationByBook.entries.take(8)
                if (ranked.isEmpty()) {
                    Text(
                        "打开书籍阅读超过 5 秒后将自动记录时长并统计在这里。",
                        fontSize = 13.sp,
                        color = palette.textSecondary
                    )
                } else {
                    ranked.forEachIndexed { idx, (bookId, ms) ->
                        val book = booksById[bookId]
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${idx + 1}. ${book?.title ?: "已移除图书"}",
                                fontSize = 14.sp,
                                color = palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(formatDurationZh(ms), fontSize = 13.sp, color = palette.accent, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KpiCard(title: String, value: String, modifier: Modifier = Modifier) {
    val palette = LocalReadFlowPalette.current
    Surface(modifier = modifier, shape = RoundedCornerShape(16.dp), color = palette.cardBg) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, fontSize = 12.sp, color = palette.textSecondary)
            Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
        }
    }
}
