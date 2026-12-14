package com.readflow.desktop.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.graphics.Color
import com.readflow.desktop.LocalReadFlowPalette
import javafx.application.Platform
import javafx.concurrent.Worker
import javafx.embed.swing.JFXPanel
import javafx.scene.Scene
import javafx.scene.web.WebView
import netscape.javascript.JSObject
import org.json.JSONObject
import java.awt.BorderLayout
import java.awt.event.MouseWheelEvent
import java.awt.event.MouseWheelListener
import javax.swing.JPanel
import javax.swing.SwingUtilities

class ReadFlowWebBridge(
    private val onSelection: (String, Int, Int) -> Unit,
    private val onPageState: (Int, Int) -> Unit,
    private val onBoundaryTurn: (Int) -> Unit,
    private val onHighlightClick: (Long) -> Unit
) {
    @Suppress("unused")
    fun onSelectionChanged(text: String?, start: Int, end: Int) {
        val clean = text.orEmpty()
        SwingUtilities.invokeLater { onSelection(clean, start, end) }
    }

    @Suppress("unused")
    fun onPageState(pageIndex: Int, pageCount: Int) {
        SwingUtilities.invokeLater { onPageState(pageIndex, pageCount) }
    }

    @Suppress("unused")
    fun onBoundaryTurn(direction: Int) {
        SwingUtilities.invokeLater { onBoundaryTurn(direction) }
    }

    @Suppress("unused")
    fun onHighlightClick(noteId: Int) {
        SwingUtilities.invokeLater { onHighlightClick(noteId.toLong()) }
    }
}

class DesktopWebReaderController {
    @Volatile
    private var webView: WebView? = null

    internal fun attach(view: WebView?) {
        webView = view
    }

    fun applyConfig(configJson: String) {
        execJs("if (window.rfReader) window.rfReader.applyConfig(${JSONObject.quote(configJson)});")
    }

    fun applyHighlights(notesJson: String) {
        execJs("if (window.rfReader) window.rfReader.applyHighlights(${JSONObject.quote(notesJson)});")
    }

    fun highlightSearch(query: String) {
        execJs("if (window.rfReader) window.rfReader.highlightSearch(${JSONObject.quote(query)});")
    }

    fun turnPage(delta: Int) {
        execJs("if (window.rfReader) window.rfReader.goPage($delta);")
    }

    fun clearSelection() {
        execJs("if (window.rfReader) window.rfReader.clearSelection();")
    }

    fun loadUrl(url: String) {
        val view = webView ?: return
        Platform.runLater {
            runCatching {
                if (view.engine.location != url) {
                    view.engine.load(url)
                }
            }
        }
    }

    private fun execJs(script: String) {
        val view = webView ?: return
        Platform.runLater {
            runCatching { view.engine.executeScript(script) }
        }
    }
}

@Composable
fun DesktopWebReaderPane(
    chapterUrl: String,
    configJson: String,
    notesJson: String,
    searchQuery: String,
    isPagedMode: Boolean,
    controller: DesktopWebReaderController,
    onSelectionChanged: (String, Int, Int) -> Unit,
    onPageStateChanged: (Int, Int) -> Unit,
    onBoundaryChapterTurn: (Int) -> Unit,
    onHighlightClicked: (Long) -> Unit,
    onEngineUnavailable: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalReadFlowPalette.current
    val currentConfigJson by rememberUpdatedState(configJson)
    val currentNotesJson by rememberUpdatedState(notesJson)
    val currentSearchQuery by rememberUpdatedState(searchQuery)
    val currentIsPaged by rememberUpdatedState(isPagedMode)
    val currentOnSelection by rememberUpdatedState(onSelectionChanged)
    val currentOnPageState by rememberUpdatedState(onPageStateChanged)
    val currentOnBoundary by rememberUpdatedState(onBoundaryChapterTurn)
    val currentOnHighlight by rememberUpdatedState(onHighlightClicked)
    val currentOnFailed by rememberUpdatedState(onEngineUnavailable)

    var loadedOnce by remember { mutableStateOf(false) }

    val hostPanel = remember {
        JPanel(BorderLayout()).apply {
            runCatching {
                Platform.setImplicitExit(false)
                val jfxPanel = JFXPanel()
                add(jfxPanel, BorderLayout.CENTER)
                jfxPanel.addMouseWheelListener(object : MouseWheelListener {
                    private var lastTurnAt = 0L
                    override fun mouseWheelMoved(e: MouseWheelEvent) {
                        if (!currentIsPaged) return
                        val now = System.currentTimeMillis()
                        if (now - lastTurnAt < 180L) return
                        if (e.wheelRotation > 0) {
                            lastTurnAt = now
                            controller.turnPage(1)
                        } else if (e.wheelRotation < 0) {
                            lastTurnAt = now
                            controller.turnPage(-1)
                        }
                    }
                })

                Platform.runLater {
                    runCatching {
                        val view = WebView()
                        view.isContextMenuEnabled = false
                        val bridge = ReadFlowWebBridge(
                            onSelection = { t, s, e -> currentOnSelection(t, s, e) },
                            onPageState = { idx, cnt -> currentOnPageState(idx, cnt) },
                            onBoundaryTurn = { dir -> currentOnBoundary(dir) },
                            onHighlightClick = { id -> currentOnHighlight(id) }
                        )
                        view.engine.loadWorker.stateProperty().addListener { _, _, newState ->
                            if (newState == Worker.State.SUCCEEDED) {
                                runCatching {
                                    val windowObj = view.engine.executeScript("window") as? JSObject
                                    windowObj?.setMember("ReadFlowBridge", bridge)
                                    view.engine.executeScript(
                                        "if (window.rfReader) { " +
                                            "window.rfReader.applyConfig(${JSONObject.quote(currentConfigJson)}); " +
                                            "window.rfReader.applyHighlights(${JSONObject.quote(currentNotesJson)}); " +
                                            (if (currentSearchQuery.isNotBlank()) "window.rfReader.highlightSearch(${JSONObject.quote(currentSearchQuery)}); " else "") +
                                            "}"
                                    )
                                }
                                SwingUtilities.invokeLater { loadedOnce = true }
                            }
                        }
                        controller.attach(view)
                        jfxPanel.scene = Scene(view)
                        view.engine.load(chapterUrl)
                    }.onFailure { err ->
                        SwingUtilities.invokeLater {
                            currentOnFailed(err.message ?: "JavaFX WebView 初始化失败")
                        }
                    }
                }
            }.onFailure { err ->
                SwingUtilities.invokeLater {
                    currentOnFailed(err.message ?: "无法创建 JavaFX 容器")
                }
            }
        }
    }

    LaunchedEffect(chapterUrl) {
        controller.loadUrl(chapterUrl)
    }

    LaunchedEffect(configJson) {
        controller.applyConfig(configJson)
    }

    LaunchedEffect(notesJson) {
        controller.applyHighlights(notesJson)
    }

    LaunchedEffect(searchQuery) {
        controller.highlightSearch(searchQuery)
    }

    DisposableEffect(Unit) {
        onDispose {
            controller.attach(null)
        }
    }

    Box(Modifier.fillMaxSize()) {
        SwingPanel(
            background = Color.Transparent,
            factory = { hostPanel },
            modifier = Modifier.fillMaxSize()
        )
        if (!loadedOnce) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = palette.accent
            )
        }
    }
}
