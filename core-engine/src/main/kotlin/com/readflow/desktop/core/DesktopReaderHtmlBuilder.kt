package com.readflow.desktop.core

import com.huangder.lumibooks.domain.model.Note
import com.huangder.lumibooks.domain.model.ReadFlowReflowSettings
import com.huangder.lumibooks.util.epub.EPUB_REFLOW_SCRIPT
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URLEncoder

enum class DesktopReaderLayoutMode(val key: String, val label: String) {
    SCROLL("scroll", "滚动"),
    SINGLE_PAGE("single", "单页"),
    TWO_PAGE("two_page", "双栏");

    companion object {
        fun fromKey(key: String?): DesktopReaderLayoutMode =
            entries.firstOrNull { it.key == key } ?: SCROLL
    }
}

data class DesktopReaderRenderConfig(
    val layoutMode: DesktopReaderLayoutMode = DesktopReaderLayoutMode.SCROLL,
    val fontSizeSp: Float = 19f,
    val lineHeight: Float = 1.65f,
    val backgroundHex: String = "#FDFCF8",
    val textHex: String = "#1F1F24",
    val accentHex: String = "#E85D5D",
    val fontUrl: String? = null,
    val fontFormat: String? = null,
    val reflowSettings: ReadFlowReflowSettings = ReadFlowReflowSettings.DEFAULT,
    val searchQuery: String = ""
) {
    fun toJsConfigJson(): String = JSONObject().apply {
        put("layoutMode", layoutMode.key)
        put("fontSizePx", fontSizeSp.toDouble())
        put("lineHeight", lineHeight.toDouble())
        put("backgroundHex", backgroundHex)
        put("textHex", textHex)
        put("accentHex", accentHex)
        put("fontUrl", fontUrl ?: "")
        put("fontFormat", fontFormat ?: "")
        put("reflowMode", reflowSettings.mode.key)
        put("reflowRhythm", reflowSettings.rhythm.key)
        put("reflowCascadeIndent", reflowSettings.cascadeIndent)
        put("reflowParaMarker", reflowSettings.paraMarkerStyle.key)
        put("searchQuery", searchQuery)
    }.toString()
}

object DesktopReaderHtmlBuilder {

    fun notesToJson(notes: List<Note>): String {
        val arr = JSONArray()
        notes.forEach { note ->
            if (note.selectedText.isNotBlank()) {
                arr.put(JSONObject().apply {
                    put("id", note.id)
                    put("selectedText", note.selectedText)
                    put("color", note.color.ifBlank { "#FFEB3B" })
                    put("note", note.note)
                })
            }
        }
        return arr.toString()
    }

    fun buildChapterHtml(
        chapter: LoadedChapter,
        bookId: String,
        config: DesktopReaderRenderConfig,
        notes: List<Note>
    ): String {
        val bodyHtml = rewriteResourceUrls(chapter.htmlContent, bookId, chapter.baseDir)
        val stylesheetLinks = chapter.stylesheetHrefs.joinToString("\n") { cssPath ->
            """<link rel="stylesheet" href="${assetUrl(bookId, cssPath)}"/>"""
        }
        val customFontFace = if (!config.fontUrl.isNullOrBlank()) {
            val fmt = when (config.fontFormat?.lowercase()) {
                "otf" -> "opentype"
                else -> "truetype"
            }
            """
            @font-face {
              font-family: 'ReadFlowCustomFont';
              src: url('${escapeJsString(config.fontUrl)}') format('$fmt');
              font-display: swap;
            }
            """.trimIndent()
        } else ""

        val initialConfigJson = config.toJsConfigJson()
        val initialNotesJson = notesToJson(notes)

        return """
<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="utf-8"/>
<meta name="viewport" content="width=device-width, initial-scale=1.0"/>
<title>${escapeHtml(chapter.title)}</title>
$stylesheetLinks
<style id="rf-font-style">
$customFontFace
</style>
<style id="rf-base-style">
:root {
  --rf-bg: ${config.backgroundHex};
  --rf-fg: ${config.textHex};
  --rf-accent: ${config.accentHex};
  --rf-font-size: ${config.fontSizeSp}px;
  --rf-line-height: ${config.lineHeight};
}
html, body {
  margin: 0;
  padding: 0;
  background: var(--rf-bg);
  color: var(--rf-fg);
  font-size: var(--rf-font-size);
  line-height: var(--rf-line-height);
  font-family: ${if (!config.fontUrl.isNullOrBlank()) "'ReadFlowCustomFont', " else ""}'Microsoft YaHei UI', 'PingFang SC', 'Segoe UI', serif;
  -webkit-font-smoothing: antialiased;
  overflow-x: hidden;
}
body.rf-paged {
  overflow: hidden;
  height: 100vh;
}
#rf-viewport {
  box-sizing: border-box;
  width: 100%;
  margin: 0 auto;
}
body.rf-scroll #rf-viewport {
  max-width: 820px;
  padding: 36px 46px 72px 46px;
}
body.rf-paged #rf-viewport {
  height: 100vh;
  overflow: hidden;
  padding: 30px 36px;
}
#rf-stage {
  box-sizing: border-box;
}
body.rf-paged #rf-stage {
  height: calc(100vh - 60px);
  column-fill: auto;
  transition: transform 0.16s ease-out;
}
#rf-content img, #rf-content svg {
  max-width: 100%;
  height: auto;
  display: block;
  margin: 12px auto;
  border-radius: 6px;
}
#rf-content h1, #rf-content h2, #rf-content h3 {
  line-height: 1.35;
  margin: 0.9em 0 0.55em 0;
  break-after: avoid;
}
#rf-content p {
  margin: 0 0 0.85em 0;
  text-align: justify;
}
#rf-content blockquote {
  margin: 0.9em 0;
  padding: 0.4em 0.9em;
  border-left: 3px solid var(--rf-accent);
  opacity: 0.88;
}
#rf-content pre, #rf-content code {
  font-family: 'Cascadia Mono', Consolas, monospace;
  font-size: 0.9em;
}
#rf-content table {
  border-collapse: collapse;
  width: 100%;
  margin: 1em 0;
}
#rf-content th, #rf-content td {
  border: 1px solid rgba(128,128,128,0.28);
  padding: 6px 10px;
}
mark.rf-hl {
  background: rgba(255, 235, 59, 0.36);
  color: inherit;
  border-radius: 3px;
  padding: 1px 0;
  cursor: pointer;
}
mark.rf-search-hit {
  background: rgba(232, 93, 93, 0.34);
  color: inherit;
  border-radius: 3px;
  padding: 1px 2px;
  outline: 1px solid var(--rf-accent);
}
</style>
</head>
<body class="rf-scroll">
<div id="rf-viewport">
  <div id="rf-stage">
    <div id="rf-content">
$bodyHtml
    </div>
  </div>
</div>
<script>
(function() {
  var state = {
    rfTransformed: null,
    viewportWidth: window.innerWidth || 800,
    insets: { left: 36, right: 36 }
  };

  $EPUB_REFLOW_SCRIPT

  var currentConfig = $initialConfigJson;
  var currentNotes = $initialNotesJson;
  var pageIndex = 0;
  var pageCount = 1;
  var stepWidthPx = 0;

  function notifyBridge(fnName, a, b, c) {
    try {
      var bridge = window.ReadFlowBridge;
      if (bridge && typeof bridge[fnName] === 'function') {
        if (arguments.length === 2) bridge[fnName](a);
        else if (arguments.length === 3) bridge[fnName](a, b);
        else if (arguments.length === 4) bridge[fnName](a, b, c);
      }
    } catch (e) {}
  }

  function layoutPagedColumns() {
    var stage = document.getElementById('rf-stage');
    var viewport = document.getElementById('rf-viewport');
    if (!stage || !viewport) return;

    var mode = currentConfig.layoutMode || 'scroll';
    if (mode === 'scroll') {
      document.body.className = 'rf-scroll';
      stage.style.columnWidth = '';
      stage.style.columnGap = '';
      stage.style.width = '';
      stage.style.transform = '';
      pageIndex = 0;
      pageCount = 1;
      stepWidthPx = 0;
      notifyBridge('onPageState', 0, 1);
      return;
    }

    document.body.className = 'rf-paged';
    var vpW = viewport.clientWidth || window.innerWidth || 800;
    var innerW = Math.max(320, vpW - 72);
    var gap = 48;
    if (mode === 'two_page') {
      var colW = Math.max(240, Math.floor((innerW - gap) / 2));
      stage.style.columnWidth = colW + 'px';
      stage.style.columnGap = gap + 'px';
      stepWidthPx = (colW + gap) * 2;
      state.viewportWidth = colW + 72;
    } else {
      var singleW = Math.min(760, innerW);
      stage.style.columnWidth = singleW + 'px';
      stage.style.columnGap = gap + 'px';
      stage.style.width = singleW + 'px';
      stage.style.margin = '0 auto';
      stepWidthPx = singleW + gap;
      state.viewportWidth = singleW + 72;
    }

    setTimeout(function() {
      var sw = stage.scrollWidth || innerW;
      pageCount = Math.max(1, Math.ceil((sw - 8) / Math.max(1, stepWidthPx)));
      if (pageIndex >= pageCount) pageIndex = pageCount - 1;
      if (pageIndex < 0) pageIndex = 0;
      stage.style.transform = 'translateX(-' + (pageIndex * stepWidthPx) + 'px)';
      notifyBridge('onPageState', pageIndex, pageCount);
    }, 20);
  }

  function unwrapMarks(className) {
    var root = document.getElementById('rf-content');
    if (!root) return;
    var marks = root.querySelectorAll('mark.' + className);
    for (var i = 0; i < marks.length; i++) {
      var m = marks[i];
      var parent = m.parentNode;
      if (!parent) continue;
      while (m.firstChild) parent.insertBefore(m.firstChild, m);
      parent.removeChild(m);
    }
    root.normalize();
  }

  function collectTextNodes(root) {
    var nodes = [];
    var walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT, {
      acceptNode: function(node) {
        if (!node.parentNode) return NodeFilter.FILTER_REJECT;
        var pTag = node.parentNode.tagName ? node.parentNode.tagName.toLowerCase() : '';
        if (pTag === 'script' || pTag === 'style') return NodeFilter.FILTER_REJECT;
        if (!node.nodeValue || !node.nodeValue.length) return NodeFilter.FILTER_REJECT;
        return NodeFilter.FILTER_ACCEPT;
      }
    });
    var cur;
    while ((cur = walker.nextNode())) nodes.push(cur);
    return nodes;
  }

  function wrapMatchAcrossNodes(nodes, matchStart, matchEnd, normOffsets, className, attrs) {
    var firstCreated = null;
    for (var i = 0; i < nodes.length; i++) {
      var n = nodes[i];
      var len = n.nodeValue.length;
      // Check overlap using normOffsets
    }
    var byNode = new Map();
    for (var k = matchStart; k < matchEnd; k++) {
      var info = normOffsets[k];
      if (!info) continue;
      var entry = byNode.get(info.node);
      if (!entry) {
        byNode.set(info.node, { min: info.offset, max: info.offset + 1 });
      } else {
        if (info.offset < entry.min) entry.min = info.offset;
        if (info.offset + 1 > entry.max) entry.max = info.offset + 1;
      }
    }
    byNode.forEach(function(span, textNode) {
      try {
        var r = document.createRange();
        r.setStart(textNode, span.min);
        r.setEnd(textNode, Math.min(textNode.nodeValue.length, span.max));
        var mark = document.createElement('mark');
        mark.className = className;
        if (attrs) {
          for (var ak in attrs) {
            if (Object.prototype.hasOwnProperty.call(attrs, ak)) {
              if (ak === 'styleBg') mark.style.background = attrs[ak];
              else mark.setAttribute(ak, attrs[ak]);
            }
          }
        }
        r.surroundContents(mark);
        if (!firstCreated) firstCreated = mark;
      } catch (e) {}
    });
    return firstCreated;
  }

  function buildNormalizedIndex(root) {
    var nodes = collectTextNodes(root);
    var normChars = [];
    var normMap = [];
    for (var i = 0; i < nodes.length; i++) {
      var val = nodes[i].nodeValue;
      for (var j = 0; j < val.length; j++) {
        var ch = val.charAt(j);
        if (!/\s/.test(ch)) {
          normChars.push(ch);
          normMap.push({ node: nodes[i], offset: j });
        }
      }
    }
    return { text: normChars.join(''), map: normMap, nodes: nodes };
  }

  function hexToRgba(hex, alpha) {
    var h = String(hex || '#FFEB3B').replace('#', '');
    if (h.length !== 6) return 'rgba(255, 235, 59, ' + alpha + ')';
    var r = parseInt(h.substring(0, 2), 16);
    var g = parseInt(h.substring(2, 4), 16);
    var b = parseInt(h.substring(4, 6), 16);
    if (isNaN(r) || isNaN(g) || isNaN(b)) return 'rgba(255, 235, 59, ' + alpha + ')';
    return 'rgba(' + r + ',' + g + ',' + b + ',' + alpha + ')';
  }

  function renderHighlights(notesList) {
    currentNotes = Array.isArray(notesList) ? notesList : [];
    unwrapMarks('rf-hl');
    if (!currentNotes.length) return;
    var root = document.getElementById('rf-content');
    if (!root) return;
    var index = buildNormalizedIndex(root);
    var full = index.text;
    for (var i = 0; i < currentNotes.length; i++) {
      var item = currentNotes[i];
      var needle = String(item.selectedText || '').replace(/\s+/g, '');
      if (!needle) continue;
      var pos = full.indexOf(needle);
      if (pos >= 0) {
        wrapMatchAcrossNodes(index.nodes, pos, pos + needle.length, index.map, 'rf-hl', {
          'data-rf-note-id': String(item.id || 0),
          'styleBg': hexToRgba(item.color, 0.36)
        });
        // rebuild index if text nodes split
        index = buildNormalizedIndex(root);
        full = index.text;
      }
    }
  }

  function renderSearchQuery(query) {
    unwrapMarks('rf-search-hit');
    var q = String(query || '').trim().replace(/\s+/g, '');
    if (!q) return;
    var root = document.getElementById('rf-content');
    if (!root) return;
    var index = buildNormalizedIndex(root);
    var fullLower = index.text.toLowerCase();
    var qLower = q.toLowerCase();
    var cursor = 0;
    var firstEl = null;
    var guard = 0;
    while (guard < 40 && cursor <= fullLower.length - qLower.length) {
      var found = fullLower.indexOf(qLower, cursor);
      if (found < 0) break;
      var created = wrapMatchAcrossNodes(index.nodes, found, found + qLower.length, index.map, 'rf-search-hit', null);
      if (created && !firstEl) firstEl = created;
      index = buildNormalizedIndex(root);
      fullLower = index.text.toLowerCase();
      cursor = found + qLower.length;
      guard++;
    }
    if (firstEl) {
      if (currentConfig.layoutMode === 'scroll') {
        firstEl.scrollIntoView({ behavior: 'smooth', block: 'center' });
      } else if (stepWidthPx > 0) {
        var rect = firstEl.getBoundingClientRect();
        var stage = document.getElementById('rf-stage');
        var stageLeft = stage ? stage.getBoundingClientRect().left : 0;
        var relX = rect.left - stageLeft;
        var targetPage = Math.max(0, Math.floor(relX / stepWidthPx));
        pageIndex = targetPage;
        layoutPagedColumns();
      }
    }
  }

  function applyConfigObj(cfg) {
    if (!cfg) return;
    currentConfig = cfg;
    var rootStyle = document.documentElement.style;
    if (cfg.backgroundHex) rootStyle.setProperty('--rf-bg', cfg.backgroundHex);
    if (cfg.textHex) rootStyle.setProperty('--rf-fg', cfg.textHex);
    if (cfg.accentHex) rootStyle.setProperty('--rf-accent', cfg.accentHex);
    if (cfg.fontSizePx) rootStyle.setProperty('--rf-font-size', cfg.fontSizePx + 'px');
    if (cfg.lineHeight) rootStyle.setProperty('--rf-line-height', String(cfg.lineHeight));

    var fontStyle = document.getElementById('rf-font-style');
    if (fontStyle) {
      if (cfg.fontUrl) {
        var fmt = (cfg.fontFormat || '').toLowerCase() === 'otf' ? 'opentype' : 'truetype';
        fontStyle.textContent = "@font-face { font-family: 'ReadFlowCustomFont'; src: url('" + cfg.fontUrl + "') format('" + fmt + "'); font-display: swap; }";
        document.body.style.fontFamily = "'ReadFlowCustomFont', 'Microsoft YaHei UI', 'PingFang SC', 'Segoe UI', serif";
      } else {
        fontStyle.textContent = '';
        document.body.style.fontFamily = "'Microsoft YaHei UI', 'PingFang SC', 'Segoe UI', serif";
      }
    }

    unwrapMarks('rf-hl');
    unwrapMarks('rf-search-hit');

    layoutPagedColumns();
    rfApplyReflow(state, {
      mode: cfg.reflowMode || 'original',
      rhythm: cfg.reflowRhythm || 'balanced',
      cascadeIndent: cfg.reflowCascadeIndent !== false,
      paraMarkerStyle: cfg.reflowParaMarker || 'bar'
    });
    renderHighlights(currentNotes);
    if (cfg.searchQuery) renderSearchQuery(cfg.searchQuery);
    layoutPagedColumns();
  }

  window.rfReader = {
    applyConfig: function(cfgOrJson) {
      var cfg = typeof cfgOrJson === 'string' ? JSON.parse(cfgOrJson) : cfgOrJson;
      applyConfigObj(cfg);
    },
    applyHighlights: function(notesOrJson) {
      var list = typeof notesOrJson === 'string' ? JSON.parse(notesOrJson) : notesOrJson;
      renderHighlights(list);
    },
    highlightSearch: function(q) {
      currentConfig.searchQuery = q || '';
      renderSearchQuery(q);
    },
    goPage: function(delta) {
      if ((currentConfig.layoutMode || 'scroll') === 'scroll') {
        window.scrollBy(0, delta * Math.round((window.innerHeight || 700) * 0.82));
        return;
      }
      var next = pageIndex + delta;
      if (next < 0) {
        notifyBridge('onBoundaryTurn', -1);
      } else if (next >= pageCount) {
        notifyBridge('onBoundaryTurn', 1);
      } else {
        pageIndex = next;
        var stage = document.getElementById('rf-stage');
        if (stage) stage.style.transform = 'translateX(-' + (pageIndex * stepWidthPx) + 'px)';
        notifyBridge('onPageState', pageIndex, pageCount);
      }
    },
    goToLastPage: function() {
      pageIndex = Math.max(0, pageCount - 1);
      layoutPagedColumns();
    },
    clearSelection: function() {
      try {
        var sel = window.getSelection();
        if (sel) sel.removeAllRanges();
      } catch (e) {}
    }
  };

  document.addEventListener('mouseup', function() {
    setTimeout(function() {
      try {
        var sel = window.getSelection();
        var text = sel ? String(sel.toString() || '').trim() : '';
        if (text.length > 0) {
          notifyBridge('onSelectionChanged', text, 0, text.length);
        } else {
          notifyBridge('onSelectionChanged', '', 0, 0);
        }
      } catch (e) {}
    }, 10);
  });

  document.addEventListener('click', function(ev) {
    var target = ev.target;
    if (target && target.closest) {
      var mark = target.closest('mark.rf-hl');
      if (mark) {
        var noteId = parseInt(mark.getAttribute('data-rf-note-id') || '0', 10);
        if (noteId > 0) notifyBridge('onHighlightClick', noteId);
      }
    }
  });

  window.addEventListener('resize', function() {
    layoutPagedColumns();
  });

  document.addEventListener('DOMContentLoaded', function() {
    applyConfigObj(currentConfig);
  });
})();
</script>
</body>
</html>
        """.trimIndent()
    }

    internal fun rewriteResourceUrls(
        rawBodyHtml: String,
        bookId: String,
        chapterBaseDir: String
    ): String {
        if (rawBodyHtml.isBlank()) return ""
        val doc = Jsoup.parseBodyFragment(rawBodyHtml)
        doc.select("img[src]").forEach { img ->
            val src = img.attr("src").trim()
            if (src.isNotEmpty() && !src.startsWith("http", true) && !src.startsWith("data:", true)) {
                val resolved = DesktopBookLoader.resolveZipRelativePath(chapterBaseDir, src)
                img.attr("src", assetUrl(bookId, resolved))
            }
        }
        doc.select("image[xlink\\:href], image[href]").forEach { img ->
            val attrName = if (img.hasAttr("xlink:href")) "xlink:href" else "href"
            val href = img.attr(attrName).trim()
            if (href.isNotEmpty() && !href.startsWith("http", true) && !href.startsWith("data:", true)) {
                val resolved = DesktopBookLoader.resolveZipRelativePath(chapterBaseDir, href)
                val url = assetUrl(bookId, resolved)
                img.attr(attrName, url)
            }
        }
        return doc.body().html()
    }

    private fun assetUrl(bookId: String, resolvedZipPath: String): String {
        val encodedSegments = resolvedZipPath.split('/')
            .filter { it.isNotEmpty() }
            .joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        return "/book/$bookId/$encodedSegments"
    }

    private fun escapeHtml(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun escapeJsString(value: String): String = value
        .replace("\\", "\\\\")
        .replace("'", "\\'")
}
