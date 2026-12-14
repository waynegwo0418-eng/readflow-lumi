package com.huangder.lumibooks.edition

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.huangder.lumibooks.R
import com.huangder.lumibooks.data.local.dao.BookDao
import com.huangder.lumibooks.data.local.entity.ReadingJournalEventEntity
import com.huangder.lumibooks.reading.journal.JournalRetention
import com.huangder.lumibooks.reading.journal.JournalRetentionUnit
import com.huangder.lumibooks.reading.journal.ReadingJournalRepository
import com.huangder.lumibooks.reading.journal.ReadingJournalState
import com.huangder.lumibooks.ui.components.AppBottomSheet
import com.huangder.lumibooks.ui.components.LiquidGlassSegmentedControl
import com.huangder.lumibooks.ui.components.LiquidGlassSwitch
import com.huangder.lumibooks.ui.components.appSheetMaxHeight
import com.huangder.lumibooks.ui.components.appSheetPadding
import com.huangder.lumibooks.ui.icons.AppIcons
import com.huangder.lumibooks.ui.statistics.InsightsCard
import com.huangder.lumibooks.ui.theme.AppColors
import com.huangder.lumibooks.ui.theme.AppRadius
import com.huangder.lumibooks.ui.theme.AppRoundedCornerShape
import com.huangder.lumibooks.ui.theme.AppSpace
import com.huangder.lumibooks.ui.theme.AppType
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface ReadingJournalEntryPoint {
    fun repository(): ReadingJournalRepository
    fun bookDao(): BookDao
}

@Composable
private fun rememberReadingJournalEntryPoint(): ReadingJournalEntryPoint? {
    val context = LocalContext.current.applicationContext
    return remember(context) {
        runCatching {
            EntryPointAccessors.fromApplication(context, ReadingJournalEntryPoint::class.java)
        }.getOrNull()
    }
}

private val RETENTION_OPTIONS = listOf(
    JournalRetention(3, JournalRetentionUnit.MONTH),
    JournalRetention(1, JournalRetentionUnit.YEAR),
    JournalRetention(3, JournalRetentionUnit.YEAR),
    JournalRetention(1, JournalRetentionUnit.NEVER)
)

@Composable
internal fun ReadingJournalStatisticsCard() {
    val deps = rememberReadingJournalEntryPoint() ?: return
    val repo = deps.repository()
    val bookDao = deps.bookDao()
    val scope = rememberCoroutineScope()

    val state by repo.settings.state.collectAsState(initial = ReadingJournalState())
    val eventCount by repo.observeEventCount().collectAsState(initial = 0)
    val allEvents by repo.observeEvents(0L, Long.MAX_VALUE).collectAsState(initial = emptyList())
    val books by bookDao.getAllBooks().collectAsState(initial = emptyList())
    val bookTitleMap = remember(books) { books.associate { it.id to it.title } }
    var sheetOpen by remember { mutableStateOf(false) }

    val recentEvents = remember(allEvents) {
        allEvents.sortedByDescending { it.endedAt }.take(3)
    }

    InsightsCard(
        title = stringResource(R.string.reading_journal_title),
        icon = AppIcons.Timer,
        action = if (state.enabled) {
            {
                Text(
                    text = stringResource(R.string.reading_journal_view_all, eventCount),
                    fontSize = AppType.Caption,
                    fontWeight = FontWeight.Medium,
                    color = AppColors.Accent,
                    modifier = Modifier
                        .clip(AppRoundedCornerShape(8.dp))
                        .clickable { sheetOpen = true }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        } else null
    ) {
        if (!state.enabled) {
            Text(
                text = stringResource(R.string.reading_journal_disabled_hint),
                fontSize = AppType.Footnote,
                color = AppColors.TextSecondary
            )
            Box(
                modifier = Modifier
                    .clip(AppRoundedCornerShape(10.dp))
                    .background(AppColors.Accent)
                    .clickable {
                        scope.launch { repo.enable(state.retention) }
                    }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(
                    text = stringResource(R.string.reading_journal_enable_action),
                    fontSize = AppType.Footnote,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.OnAccent
                )
            }
        } else if (recentEvents.isEmpty()) {
            Text(
                text = stringResource(R.string.reading_journal_empty),
                fontSize = AppType.Footnote,
                color = AppColors.TextSecondary
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                recentEvents.forEach { event ->
                    JournalEventCompactRow(
                        event = event,
                        bookTitle = bookTitleMap[event.bookId],
                        onClick = { sheetOpen = true }
                    )
                }
            }
        }
    }

    if (sheetOpen) {
        ReadingJournalSheet(
            filterBookId = null,
            deps = deps,
            onDismiss = { sheetOpen = false }
        )
    }
}

@Composable
internal fun BookReadingJournalEntry(bookId: String) {
    val deps = rememberReadingJournalEntryPoint() ?: return
    val repo = deps.repository()
    val state by repo.settings.state.collectAsState(initial = ReadingJournalState())
    val bookEvents by repo.observeBookEvents(bookId).collectAsState(initial = emptyList())
    var sheetOpen by remember { mutableStateOf(false) }

    val totalMs = remember(bookEvents) {
        bookEvents.sumOf { it.durationMs.coerceAtLeast(0L) }
    }
    val summaryText = if (!state.enabled && bookEvents.isEmpty()) {
        stringResource(R.string.reading_journal_disabled_hint)
    } else {
        stringResource(
            R.string.reading_journal_book_summary,
            bookEvents.size,
            formatDurationLabel(totalMs)
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppRoundedCornerShape(AppRadius.lg))
            .background(AppColors.CardBg)
            .clickable { sheetOpen = true }
            .padding(AppSpace.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = AppIcons.Timer,
            contentDescription = null,
            tint = AppColors.Accent,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.reading_journal_book_title),
                fontSize = AppType.BodySmall,
                fontWeight = FontWeight.SemiBold,
                color = AppColors.TextPrimary
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = summaryText,
                fontSize = AppType.Caption,
                color = AppColors.TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            imageVector = AppIcons.CaretRight,
            contentDescription = null,
            tint = AppColors.TextSecondary,
            modifier = Modifier.size(16.dp)
        )
    }

    if (sheetOpen) {
        ReadingJournalSheet(
            filterBookId = bookId,
            deps = deps,
            onDismiss = { sheetOpen = false }
        )
    }
}

@Composable
private fun ReadingJournalSheet(
    filterBookId: String?,
    deps: ReadingJournalEntryPoint,
    onDismiss: () -> Unit
) {
    val repo = deps.repository()
    val bookDao = deps.bookDao()
    val scope = rememberCoroutineScope()
    val zone = remember { ZoneId.systemDefault() }

    val state by repo.settings.state.collectAsState(initial = ReadingJournalState())
    val rawEvents by (if (filterBookId != null) {
        repo.observeBookEvents(filterBookId)
    } else {
        repo.observeEvents(0L, Long.MAX_VALUE)
    }).collectAsState(initial = emptyList())
    val books by bookDao.getAllBooks().collectAsState(initial = emptyList())
    val bookTitleMap = remember(books) { books.associate { it.id to it.title } }

    val groupedByDate = remember(rawEvents, zone) {
        rawEvents
            .sortedByDescending { it.endedAt }
            .groupBy { event ->
                Instant.ofEpochMilli(event.startedAt).atZone(zone).toLocalDate()
            }
            .toList()
            .sortedByDescending { it.first }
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
                Text(
                    text = stringResource(
                        if (filterBookId != null) R.string.reading_journal_book_title
                        else R.string.reading_journal_title
                    ),
                    fontSize = AppType.Headline,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                if (rawEvents.isNotEmpty() && filterBookId == null) {
                    Box(
                        modifier = Modifier
                            .clip(AppRoundedCornerShape(10.dp))
                            .background(AppColors.BgGray)
                            .clickable {
                                scope.launch {
                                    val wasEnabled = state.enabled
                                    val prevRetention = state.retention
                                    repo.disable(deleteHistory = true)
                                    if (wasEnabled) {
                                        repo.enable(prevRetention)
                                    }
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.reading_journal_clear_all),
                            fontSize = AppType.Caption,
                            color = AppColors.Destructive
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                }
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
                    .clip(AppRoundedCornerShape(14.dp))
                    .background(AppColors.BgGray)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.reading_journal_enabled_label),
                        fontSize = AppType.BodySmall,
                        color = AppColors.TextPrimary
                    )
                    Text(
                        text = stringResource(R.string.reading_journal_disabled_hint),
                        fontSize = AppType.Caption,
                        color = AppColors.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(10.dp))
                LiquidGlassSwitch(
                    checked = state.enabled,
                    onCheckedChange = { checked ->
                        scope.launch {
                            if (checked) repo.enable(state.retention)
                            else repo.disable(deleteHistory = false)
                        }
                    }
                )
            }

            Spacer(Modifier.height(10.dp))

            Text(
                text = stringResource(R.string.reading_journal_retention_title),
                fontSize = AppType.Caption,
                color = AppColors.TextSecondary
            )
            Spacer(Modifier.height(6.dp))
            val selectedRetentionIdx = RETENTION_OPTIONS.indexOfFirst {
                it.unit == state.retention.unit && it.amount == state.retention.amount
            }.let { if (it >= 0) it else 1 }
            LiquidGlassSegmentedControl(
                itemCount = RETENTION_OPTIONS.size,
                selectedIndex = selectedRetentionIdx,
                onSelected = { idx ->
                    scope.launch { repo.setRetention(RETENTION_OPTIONS[idx]) }
                },
                modifier = Modifier.fillMaxWidth()
            ) { index, selected ->
                val labelRes = when (index) {
                    0 -> R.string.reading_journal_retention_3m
                    1 -> R.string.reading_journal_retention_1y
                    2 -> R.string.reading_journal_retention_3y
                    else -> R.string.reading_journal_retention_forever
                }
                Text(
                    text = stringResource(labelRes),
                    fontSize = AppType.Caption,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) AppColors.TextPrimary else AppColors.TextSecondary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.height(14.dp))

            if (groupedByDate.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.reading_journal_empty),
                        fontSize = AppType.BodySmall,
                        color = AppColors.TextSecondary
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    groupedByDate.forEach { (date, events) ->
                        item("date:$date") {
                            Text(
                                text = formatDateHeader(date),
                                fontSize = AppType.Caption,
                                fontWeight = FontWeight.SemiBold,
                                color = AppColors.TextSecondary,
                                modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                            )
                        }
                        items(events, key = { it.id }) { event ->
                            JournalEventFullRow(
                                event = event,
                                bookTitle = if (filterBookId == null) bookTitleMap[event.bookId] else null
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun JournalEventCompactRow(
    event: ReadingJournalEventEntity,
    bookTitle: String?,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppRoundedCornerShape(10.dp))
            .background(AppColors.BgGray)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = eventIcon(event),
            contentDescription = null,
            tint = AppColors.Accent,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = bookTitle?.takeIf { it.isNotBlank() } ?: eventTypeLabel(event),
                fontSize = AppType.Footnote,
                fontWeight = FontWeight.Medium,
                color = AppColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${eventTypeLabel(event)} · ${formatShortDateTime(event.startedAt)}",
                fontSize = AppType.Caption,
                color = AppColors.TextSecondary,
                maxLines = 1
            )
        }
        if (event.type == ReadingJournalEventEntity.TYPE_SESSION) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = formatDurationLabel(event.durationMs),
                fontSize = AppType.Caption,
                fontWeight = FontWeight.SemiBold,
                color = AppColors.Accent
            )
        }
    }
}

@Composable
private fun JournalEventFullRow(
    event: ReadingJournalEventEntity,
    bookTitle: String?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppRoundedCornerShape(12.dp))
            .background(AppColors.BgGray)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = eventIcon(event),
            contentDescription = null,
            tint = AppColors.Accent,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            if (!bookTitle.isNullOrBlank()) {
                Text(
                    text = bookTitle,
                    fontSize = AppType.BodySmall,
                    fontWeight = FontWeight.Medium,
                    color = AppColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            val timeLabel = if (event.type == ReadingJournalEventEntity.TYPE_SESSION && event.endedAt > event.startedAt) {
                "${formatTimeOnly(event.startedAt)} – ${formatTimeOnly(event.endedAt)}"
            } else {
                formatTimeOnly(event.startedAt)
            }
            Text(
                text = "${eventTypeLabel(event)} · $timeLabel",
                fontSize = AppType.Caption,
                color = AppColors.TextSecondary
            )
        }
        if (event.type == ReadingJournalEventEntity.TYPE_SESSION) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = formatDurationLabel(event.durationMs),
                fontSize = AppType.Footnote,
                fontWeight = FontWeight.SemiBold,
                color = AppColors.Accent
            )
        }
    }
}

private fun eventIcon(event: ReadingJournalEventEntity) = when (event.type) {
    ReadingJournalEventEntity.TYPE_FINISHED -> AppIcons.CheckCircle
    ReadingJournalEventEntity.TYPE_WANT_TO_READ -> AppIcons.Bookmark.filled
    else -> if (event.listening) AppIcons.Headphones else AppIcons.BookOpen
}

@Composable
private fun eventTypeLabel(event: ReadingJournalEventEntity): String = when (event.type) {
    ReadingJournalEventEntity.TYPE_FINISHED -> stringResource(R.string.reading_journal_type_finished)
    ReadingJournalEventEntity.TYPE_WANT_TO_READ -> stringResource(R.string.reading_journal_type_want_to_read)
    else -> stringResource(
        if (event.listening) R.string.reading_journal_type_listening
        else R.string.reading_journal_type_reading
    )
}

@Composable
private fun formatDurationLabel(durationMs: Long): String {
    val minutes = (durationMs.coerceAtLeast(0L) / 60_000.0).roundToInt()
    return if (minutes <= 0) {
        stringResource(R.string.reading_journal_duration_less_than_min)
    } else {
        stringResource(R.string.reading_journal_duration_min, minutes)
    }
}

private val DATE_HEADER_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
private val TIME_ONLY_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val SHORT_DATETIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm")

private fun formatDateHeader(date: LocalDate): String = DATE_HEADER_FORMAT.format(date)

private fun formatTimeOnly(epochMs: Long): String =
    TIME_ONLY_FORMAT.format(Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()))

private fun formatShortDateTime(epochMs: Long): String =
    SHORT_DATETIME_FORMAT.format(Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()))
