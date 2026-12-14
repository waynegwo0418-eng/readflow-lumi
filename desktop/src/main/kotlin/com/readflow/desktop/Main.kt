package com.readflow.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.readflow.desktop.ui.BookshelfScreen
import com.readflow.desktop.ui.DesktopReaderView
import com.readflow.desktop.ui.HomeScreen
import com.readflow.desktop.ui.NotesScreen
import com.readflow.desktop.ui.OnlineFontsScreen
import com.readflow.desktop.ui.SettingsScreen
import com.readflow.desktop.ui.StatisticsScreen
import com.readflow.desktop.ui.StatusBanner
import java.awt.datatransfer.DataFlavor
import java.awt.dnd.DnDConstants
import java.awt.dnd.DropTarget
import java.awt.dnd.DropTargetAdapter
import java.awt.dnd.DropTargetDropEvent
import java.io.File

fun main() = application {
    val windowState = rememberWindowState(size = DpSize(1240.dp, 820.dp))
    val scope = rememberCoroutineScope()
    val appState = remember { DesktopAppState(scope) }

    Window(
        onCloseRequest = {
            appState.dispose()
            exitApplication()
        },
        state = windowState.apply {
            placement = if (appState.isFullscreen) WindowPlacement.Fullscreen else WindowPlacement.Floating
        },
        title = "ReadFlow"
    ) {
        // Native Windows Explorer drag-and-drop import for books and fonts.
        DisposableEffect(window) {
            val previousDropTarget = window.contentPane.dropTarget
            window.contentPane.dropTarget = DropTarget(window.contentPane, DnDConstants.ACTION_COPY, object : DropTargetAdapter() {
                override fun drop(event: DropTargetDropEvent) {
                    runCatching {
                        event.acceptDrop(DnDConstants.ACTION_COPY)
                        val transferable = event.transferable
                        if (transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                            @Suppress("UNCHECKED_CAST")
                            val files = transferable.getTransferData(DataFlavor.javaFileListFlavor) as? List<File>
                            if (!files.isNullOrEmpty()) {
                                appState.handleDroppedFiles(files)
                            }
                            event.dropComplete(true)
                        } else {
                            event.dropComplete(false)
                        }
                    }.onFailure {
                        event.dropComplete(false)
                    }
                }
            }, true)
            onDispose {
                window.contentPane.dropTarget = previousDropTarget
            }
        }

        ReadFlowDesktopTheme(darkTheme = appState.darkTheme, accentHex = appState.accentHex) {
            val palette = LocalReadFlowPalette.current
            Surface(modifier = Modifier.fillMaxSize(), color = palette.windowBg) {
                Box(Modifier.fillMaxSize()) {
                    val openedBook = appState.activeBook
                    if (openedBook != null) {
                        DesktopReaderView(book = openedBook, appState = appState)
                    } else {
                        DesktopMainShell(appState = appState)
                    }

                    appState.statusMessage?.let { msg ->
                        StatusBanner(
                            message = msg,
                            onDismiss = { appState.statusMessage = null },
                            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopMainShell(appState: DesktopAppState) {
    val palette = LocalReadFlowPalette.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 880.dp
        if (isWide) {
            Row(Modifier.fillMaxSize()) {
                NavigationRail(
                    containerColor = palette.cardBg,
                    contentColor = palette.textPrimary,
                    header = {
                        Column(
                            modifier = Modifier.padding(vertical = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(palette.accent),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("RF", color = palette.onAccent, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text("ReadFlow", fontSize = 11.sp, color = palette.textSecondary)
                        }
                    }
                ) {
                    DesktopTab.entries.forEach { tab ->
                        NavigationRailItem(
                            selected = appState.selectedTab == tab,
                            onClick = { appState.selectedTab = tab },
                            icon = { TabIcon(tab) },
                            label = { Text(tab.label, fontSize = 12.sp) }
                        )
                    }
                }
                Box(Modifier.fillMaxHeight().width(1.dp).background(palette.divider))
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    MainTabContent(appState)
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    MainTabContent(appState)
                }
                HorizontalDivider(color = palette.divider)
                NavigationBar(containerColor = palette.cardBg) {
                    DesktopTab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = appState.selectedTab == tab,
                            onClick = { appState.selectedTab = tab },
                            icon = { TabIcon(tab) },
                            label = { Text(tab.label, fontSize = 11.sp) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TabIcon(tab: DesktopTab) {
    val icon = when (tab) {
        DesktopTab.HOME -> Icons.Rounded.Home
        DesktopTab.BOOKSHELF -> Icons.AutoMirrored.Rounded.LibraryBooks
        DesktopTab.STATISTICS -> Icons.Rounded.BarChart
        DesktopTab.NOTES -> Icons.Rounded.FormatQuote
        DesktopTab.FONTS -> Icons.Rounded.CloudDownload
        DesktopTab.SETTINGS -> Icons.Rounded.Settings
    }
    Icon(icon, contentDescription = tab.label)
}

@Composable
private fun MainTabContent(appState: DesktopAppState) {
    when (appState.selectedTab) {
        DesktopTab.HOME -> HomeScreen(appState)
        DesktopTab.BOOKSHELF -> BookshelfScreen(appState)
        DesktopTab.STATISTICS -> StatisticsScreen(appState)
        DesktopTab.NOTES -> NotesScreen(appState)
        DesktopTab.FONTS -> OnlineFontsScreen(appState)
        DesktopTab.SETTINGS -> SettingsScreen(appState)
    }
}
