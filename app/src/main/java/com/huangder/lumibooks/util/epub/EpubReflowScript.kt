package com.huangder.lumibooks.util.epub

/**
 * Bilingual Sentence-per-line and Sense-Group Cascade reflow engine for EPUB WebView.
 * Runs inside LumiReader's IIFE; keeps original DOM child nodes in a DocumentFragment snapshot
 * so toggling between Original / Sentence / Cascade or changing Chinese conversion is lossless.
 * Must stay free of raw `]]>` sequences for strict XHTML CDATA safety.
 */
internal const val EPUB_REFLOW_SCRIPT: String = """
  function rfGetRubyBaseText(ruby) {
    var out = '';
    var children = ruby.childNodes;
    for (var i = 0; i < children.length; i++) {
      var c = children[i];
      if (c.nodeType === 3) {
        out += c.nodeValue || '';
      } else if (c.nodeType === 1) {
        var tag = c.tagName ? c.tagName.toLowerCase() : '';
        if (tag !== 'rt' && tag !== 'rp') {
          out += rfGetRubyBaseText(c);
        }
      }
    }
    return out;
  }

  function rfCollectPlainText(node) {
    if (node.nodeType === 3) return node.nodeValue || '';
    if (node.nodeType !== 1) return '';
    var tag = node.tagName ? node.tagName.toLowerCase() : '';
    if (tag === 'script' || tag === 'style') return '';
    if (tag === 'br') return ' ';
    if (tag === 'ruby') return rfGetRubyBaseText(node);
    var out = '';
    var children = node.childNodes;
    for (var i = 0; i < children.length; i++) {
      out += rfCollectPlainText(children[i]);
    }
    return out;
  }

  function rfNodeTextLength(node) {
    if (node.nodeType === 3) return (node.nodeValue || '').length;
    if (node.nodeType !== 1) return 0;
    var tag = node.tagName ? node.tagName.toLowerCase() : '';
    if (tag === 'script' || tag === 'style') return 0;
    if (tag === 'br') return 1;
    if (tag === 'ruby') return rfGetRubyBaseText(node).length;
    var len = 0;
    var children = node.childNodes;
    for (var i = 0; i < children.length; i++) {
      len += rfNodeTextLength(children[i]);
    }
    return len;
  }

  function rfCloneShallowElement(doc, source, seenIds) {
    var ns = source.namespaceURI;
    var el = ns
      ? doc.createElementNS(ns, source.localName || source.tagName.toLowerCase())
      : doc.createElement(source.tagName.toLowerCase());
    var attrs = source.attributes;
    for (var i = 0; i < attrs.length; i++) {
      var attr = attrs[i];
      if (attr.name === 'id') {
        if (seenIds[attr.value]) continue;
        seenIds[attr.value] = true;
      }
      el.setAttribute(attr.name, attr.value);
    }
    return el;
  }

  function rfSliceNodeInto(doc, node, absStart, sliceStart, sliceEnd, seenIds, targetParent) {
    if (node.nodeType === 3) {
      var data = node.nodeValue || '';
      var localStart = Math.max(0, sliceStart - absStart);
      var localEnd = Math.min(data.length, sliceEnd - absStart);
      if (localEnd > localStart) {
        targetParent.appendChild(doc.createTextNode(data.slice(localStart, localEnd)));
      }
      return;
    }
    if (node.nodeType !== 1) return;
    var tag = node.tagName ? node.tagName.toLowerCase() : '';
    if (tag === 'script' || tag === 'style') return;
    if (tag === 'br') {
      if (absStart >= sliceStart && absStart < sliceEnd) {
        targetParent.appendChild(doc.createTextNode(' '));
      }
      return;
    }
    if (tag === 'ruby') {
      var baseLen = rfGetRubyBaseText(node).length;
      if (baseLen > 0 && absStart >= sliceStart && absStart < sliceEnd) {
        targetParent.appendChild(doc.importNode(node, true));
      }
      return;
    }
    var totalLen = rfNodeTextLength(node);
    if (totalLen === 0) {
      if (absStart >= sliceStart && absStart < sliceEnd) {
        targetParent.appendChild(rfCloneShallowElement(doc, node, seenIds));
      }
      return;
    }
    if (sliceEnd <= absStart || sliceStart >= absStart + totalLen) return;
    var wrapper = rfCloneShallowElement(doc, node, seenIds);
    var cursor = absStart;
    var children = node.childNodes;
    for (var i = 0; i < children.length; i++) {
      var child = children[i];
      var childLen = rfNodeTextLength(child);
      rfSliceNodeInto(doc, child, cursor, sliceStart, sliceEnd, seenIds, wrapper);
      cursor += childLen;
    }
    if (wrapper.childNodes.length > 0) {
      targetParent.appendChild(wrapper);
    }
  }

  function rfCreateSpan(doc, ns, className) {
    var el = ns ? doc.createElementNS(ns, 'span') : doc.createElement('span');
    el.setAttribute('class', className);
    return el;
  }

  var RF_ABBR = {
    'dr.': 1, 'mr.': 1, 'mrs.': 1, 'ms.': 1, 'prof.': 1, 'sr.': 1, 'jr.': 1, 'st.': 1, 'vs.': 1,
    'etc.': 1, 'e.g.': 1, 'i.e.': 1, 'fig.': 1, 'no.': 1, 'vol.': 1, 'ch.': 1, 'pp.': 1,
    'inc.': 1, 'ltd.': 1, 'co.': 1, 'u.s.': 1, 'u.s.a.': 1, 'u.k.': 1
  };
  var RF_ZH_CAPS = { balanced: 19, relaxed: 23, wide: 28, expansive: 35 };
  var RF_EN_PRESETS = {
    balanced: { minWords: 3, maxWords: 5, hardMaxWords: 6 },
    relaxed: { minWords: 4, maxWords: 7, hardMaxWords: 8 },
    wide: { minWords: 6, maxWords: 9, hardMaxWords: 11 },
    expansive: { minWords: 8, maxWords: 12, hardMaxWords: 14 }
  };
  var RF_PIVOT_BEFORE = {
    '是':1,'就是':1,'正是':1,'不是':1,'也是':1,'却是':1,'便是':1,'还是':1,'都是':1,'乃是':1,
    '把':1,'被':1,'将':1,'向':1,'从':1,'对':1,'对于':1,'给':1,'为':1,'为了':1,'由于':1,'关于':1,'按照':1,'通过':1,
    '在':1,'于':1,'与':1,'同':1,'跟':1,'而':1,'而且':1,'并':1,'并且':1,'却':1,'就':1,'才':1,'便':1,
    '也':1,'都':1,'还':1,'又':1,'再':1,'甚至':1,'或者':1,
    '但':1,'但是':1,'不过':1,'然而':1,'可是':1,'只是':1,
    '所以':1,'因此':1,'于是':1,'因为':1,'如果':1,'只要':1,'虽然':1,'即使':1,'无论':1,'尽管':1,
    '可以':1,'能够':1,'应该':1,'必须':1,'需要':1,
    '已经':1,'正在':1,'终于':1,'立刻':1,'突然':1,'逐渐':1,'开始':1,'继续':1,'准备':1,'决定':1,
    '试图':1,'企图':1,'正式':1,'连忙':1,'赶紧':1,
    '觉得':1,'认为':1,'希望':1,'发现':1,'知道':1,'以为':1,'相信':1,'明白':1,'记得':1,
    '看到':1,'听到':1,'感到':1,'问道':1,'说道':1,'告诉':1,
    '那些':1,'这些':1,'那个':1,'这个':1,'这样':1,'那样':1,'所有':1,'一切':1
  };
  var RF_PIVOT_AFTER = { '的':1,'地':1,'得':1,'了':1,'着':1,'过':1,'时':1,'后':1,'中':1,'里':1 };
  var RF_CLAUSE_RESET_RE = /^(?:但是|可是|然而|不过|但|却|所以|因此|于是|因而|其实|事实上|而且|并且|此外|另外|同时|因为|由于|如果|假如|要是|只要|虽然|尽管|即使|哪怕|我觉得|我认为|我希望|我以为|我想|他说|她说|换句话说|也就是说|总之|归根结底)/;
  var RF_INVIS_RE = /[\u200B-\u200F\u2028-\u202F\u2060-\u206F\uFEFF\u00AD\u034F]/g;
  var RF_SINGLE_INVIS_RE = /[\u200B-\u200F\u2028-\u202F\u2060-\u206F\uFEFF\u00AD\u034F]/;
  var RF_TRAILING_PUNCT_ONLY_RE = /^(?:[”’"'』」》】）\)\]。！？!?；;：:，,、…—\s]|\[\d{1,3}\]|【\d{1,3}】|[\u2460-\u2473\u3251-\u325F])+$/;
  var RF_CLOSING_PUNCT_RE = /^(?:[”’"'』」》】）\)\]。！？!?；;：:，,、…—]+|\[\d{1,3}\]|【\d{1,3}】|[\u2460-\u2473\u3251-\u325F])/;

  var rfWordSeg = null;
  var rfSentSegMap = Object.create(null);
  function rfGetWordSeg() {
    if (rfWordSeg !== null) return rfWordSeg;
    try {
      if (typeof Intl !== 'undefined' && typeof Intl.Segmenter === 'function') {
        rfWordSeg = new Intl.Segmenter('zh-CN', { granularity: 'word' });
        return rfWordSeg;
      }
    } catch (e) {}
    rfWordSeg = false;
    return rfWordSeg;
  }
  function rfGetSentSeg(locale) {
    if (locale in rfSentSegMap) return rfSentSegMap[locale];
    try {
      if (typeof Intl !== 'undefined' && typeof Intl.Segmenter === 'function') {
        rfSentSegMap[locale] = new Intl.Segmenter(locale, { granularity: 'sentence' });
        return rfSentSegMap[locale];
      }
    } catch (e) {}
    rfSentSegMap[locale] = false;
    return false;
  }

  function rfDetectScript(text) {
    var cjk = 0, lat = 0;
    for (var i = 0; i < text.length; i++) {
      var code = text.charCodeAt(i);
      if ((code >= 0x4e00 && code <= 0x9fff) || (code >= 0x3400 && code <= 0x4dbf) || (code >= 0xf900 && code <= 0xfaff)) cjk++;
      else if ((code >= 0x41 && code <= 0x5a) || (code >= 0x61 && code <= 0x7a)) lat++;
    }
    var letters = cjk + lat;
    if (letters > 0) {
      if (cjk / letters >= 0.15) return 'zh';
      if (lat / letters >= 0.5) return 'en';
    }
    return 'en';
  }

  function rfIsCitation(text) {
    var s = text.trim();
    if (!s) return false;
    return /^\[[0-9a-zA-Z]{1,4}\]$/.test(s) || /^\([0-9]{1,3}\)$/.test(s) || /^[\u2460-\u2473]$/.test(s) || /^[¹²³⁴⁵⁶⁷⁸⁹⁰]+$/.test(s);
  }

  function rfSplitSentences(text) {
    if (!text || !text.trim()) return [];
    var locale = /[\u4e00-\u9fff\u3400-\u4dbf]/.test(text) ? 'zh-CN' : 'en';
    var raw = [];
    var seg = rfGetSentSeg(locale);
    if (seg) {
      var iter = seg.segment(text)[Symbol.iterator]();
      var step;
      while (!(step = iter.next()).done) {
        var part = step.value;
        if (part.segment) {
          raw.push({ start: part.index, end: part.index + part.segment.length, text: part.segment });
        }
      }
    } else {
      var start = 0;
      for (var i = 0; i < text.length; i++) {
        var ch = text[i];
        var isEnd = ch === '。' || ch === '！' || ch === '？' || ch === '!' || ch === '?';
        var isPeriod = ch === '.' && (i === text.length - 1 || /\s/.test(text[i + 1]));
        if (isEnd || isPeriod) {
          var j = i + 1;
          while (j < text.length && /[”’」』）\)\]\s]/.test(text[j])) j++;
          raw.push({ start: start, end: j, text: text.slice(start, j) });
          start = j;
          i = j - 1;
        }
      }
      if (start < text.length) raw.push({ start: start, end: text.length, text: text.slice(start) });
    }

    var merged = [];
    for (var k = 0; k < raw.length; k++) {
      var span = raw[k];
      if (!merged.length) { merged.push(span); continue; }
      var prev = merged[merged.length - 1];
      var t = span.text.trim();
      var pTrim = prev.text.replace(/\s+$/, '');
      var lastSp = Math.max(pTrim.lastIndexOf(' '), pTrim.lastIndexOf('\n'), pTrim.lastIndexOf('\t'));
      var tail = (lastSp >= 0 ? pTrim.slice(lastSp + 1) : pTrim).toLowerCase();
      var abbr = !!RF_ABBR[tail] || (/^[a-z]\.$/.test(tail) && /^\s*[A-Z]/.test(span.text)) || (/[0-9]\.$/.test(tail) && /^[0-9]/.test(span.text.trimStart()));
      var glued = !t || rfIsCitation(t) || (/^[”’」』）\)\]>》]+/.test(t) && (!t.replace(/^[”’」』）\)\]>》\s]+/, '') || rfIsCitation(t.replace(/^[”’」』）\)\]>》\s]+/, ''))));
      var diag = /[”’」』"']$/.test(pTrim) && t.length > 0 && t.length <= 8 && /(?:说|道|问|笑|叹|答|喊|叫|想|补|接)[。！!？?]*$/.test(t);
      if (glued || abbr || diag) {
        prev.end = span.end;
        prev.text = text.slice(prev.start, prev.end);
      } else {
        merged.push(span);
      }
    }

    for (var m = 1; m < merged.length; m++) {
      var p = merged[m - 1], c = merged[m];
      var openBr = p.text.endsWith('[') || p.text.endsWith('(');
      var cit = openBr ? c.text.match(/^([0-9a-zA-Z]{1,4}[\]\)]\s*)/) : c.text.match(/^(\s*(?:\[[0-9a-zA-Z]{1,4}\]|\([0-9]{1,3}\)|[\u2460-\u2473])+)/);
      if (cit && cit[1]) {
        var cl = cit[1].length;
        p.end += cl; p.text = text.slice(p.start, p.end);
        c.start += cl; c.text = text.slice(c.start, c.end);
      }
      var om = p.text.match(/([“‘「『《（]+)\s*$/);
      if (om && om[1] && om[0].length < p.text.length) {
        var sl = om[0].length;
        p.end -= sl; p.text = text.slice(p.start, p.end);
        c.start -= sl; c.text = text.slice(c.start, c.end);
      }
    }

    return merged.filter(function (s) { return s.text.trim().length > 0; });
  }

  function rfVisualLen(s) {
    var len = 0;
    for (var i = 0; i < s.length; i++) {
      var ch = s[i];
      if (/[\u4e00-\u9fff\u3000-\u303f\uff00-\uffef]/.test(ch)) len += 1;
      else if (/\s/.test(ch)) len += 0.35;
      else len += 0.55;
    }
    return len;
  }

  function rfSegmentZhWords(clause) {
    var seg = rfGetWordSeg();
    if (seg) {
      var out = [];
      var iter = seg.segment(clause)[Symbol.iterator]();
      var step;
      while (!(step = iter.next()).done) {
        var part = step.value;
        out.push({ text: part.segment, start: part.index, end: part.index + part.segment.length });
      }
      return out;
    }
    var out2 = [], re = /[A-Za-z0-9]+(?:[.'-][A-Za-z0-9]+)*|[\u4e00-\u9fff]+|[^\u4e00-\u9fffA-Za-z0-9]/g, m;
    while ((m = re.exec(clause)) !== null) out2.push({ text: m[0], start: m.index, end: m.index + m[0].length });
    return out2;
  }

  function rfGlueZhTokens(rawWords) {
    if (rawWords.length <= 1) return rawWords;
    var closeMap = { '（':'）', '(':')', '《':'》', '【':'】', '“':'”', '『':'』', '「':'」' };
    var br = [], i = 0;
    while (i < rawWords.length) {
      var cur = rawWords[i], exp = closeMap[cur.text];
      if (exp) {
        var j = i + 1, acc = cur.text, found = false, isQ = cur.text === '“' || cur.text === '『' || cur.text === '「';
        while (j < rawWords.length) {
          acc += rawWords[j].text;
          if (rawWords[j].text.indexOf(exp) !== -1) { found = true; break; }
          if (isQ && acc.length > 14) break;
          j++;
        }
        if (found && (!isQ || acc.length <= 14)) {
          br.push({ text: acc, start: cur.start, end: rawWords[j].end, atomic: true });
          i = j + 1;
          continue;
        }
      }
      br.push({ text: cur.text, start: cur.start, end: cur.end, atomic: !!cur.atomic });
      i++;
    }
    var num = [];
    for (var k = 0; k < br.length; k++) {
      var tok = br[k], prev = num[num.length - 1];
      if (prev) {
        if (/^[（(]\d{2,4}[)）]$/.test(tok.text) ||
            (/[)）]$/.test(prev.text) && /^(?:[一二三四五六七八九十正腊冬春夏秋初]+[月日]?|\d+月)$/.test(tok.text)) ||
            (/^(?:[0-9]+(?:\.[0-9]+)?|[一二三四五六七八九十百千万亿两几每第]+)$/.test(prev.text) && /^(?:年|月|日|天|岁|次|个|条|件|位|名|人|回|章|节|卷|本|页|层|步|分|秒|元|两|里|丈|尺|寸|斤|世纪|年代|元年|余|多)$/.test(tok.text))) {
          prev.text += tok.text; prev.end = tok.end; prev.atomic = true;
          continue;
        }
      }
      num.push({ text: tok.text, start: tok.start, end: tok.end, atomic: !!tok.atomic });
    }
    var out = [];
    var isSolid = function (s) { return /^[\u4e00-\u9fff]$/.test(s) && !RF_PIVOT_BEFORE[s] && !RF_PIVOT_AFTER[s]; };
    for (var p = 0; p < num.length; p++) {
      var tk = num[p], pv = out[out.length - 1];
      if (pv && !pv.atomic && !tk.atomic && isSolid(tk.text) &&
          (isSolid(pv.text) || (pv.text.length <= 3 && /^[\u4e00-\u9fff]+$/.test(pv.text) && !RF_PIVOT_BEFORE[pv.text] && !RF_PIVOT_AFTER[pv.text]))) {
        pv.text += tk.text; pv.end = tk.end; continue;
      }
      out.push(tk);
    }
    return out;
  }

  function rfSplitZhSyntax(fullText, start, end, maxLen) {
    var clause = fullText.slice(start, end);
    var totalV = rfVisualLen(clause);
    if (totalV <= maxLen) return [{ start: start, end: end, sub: false }];
    var words = rfGlueZhTokens(rfSegmentZhWords(clause));
    if (words.length <= 2) return [{ start: start, end: end, sub: false }];
    var mid = totalV / 2, bestIdx = -1, bestScore = -1e9, leftV = 0, qD = 0, pD = 0;
    for (var i = 0; i < words.length - 1; i++) {
      var w = words[i];
      for (var c = 0; c < w.text.length; c++) {
        var ch = w.text[c];
        if (ch === '“' || ch === '『' || ch === '「') qD++;
        else if (ch === '”' || ch === '』' || ch === '」') qD = Math.max(0, qD - 1);
        else if (ch === '（' || ch === '(' || ch === '《' || ch === '【') pD++;
        else if (ch === '）' || ch === ')' || ch === '》' || ch === '】') pD = Math.max(0, pD - 1);
      }
      leftV += rfVisualLen(w.text);
      var rightV = totalV - leftV, nextW = words[i + 1];
      if (pD > 0 || qD > 0) continue;
      if (RF_CLOSING_PUNCT_RE.test(nextW.text)) continue;
      if (leftV < 5 || rightV < 5) continue;
      if (RF_PIVOT_BEFORE[w.text] || RF_PIVOT_AFTER[nextW.text]) continue;
      var bonus = 0;
      if (RF_PIVOT_BEFORE[nextW.text]) bonus = 14;
      else if (w.text === '、') bonus = 11;
      else if (RF_PIVOT_AFTER[w.text] && !/^[\u4e00-\u9fff]$/.test(nextW.text)) bonus = 9;
      if (bonus === 0) continue;
      var score = bonus + (10 - Math.abs(leftV - mid) * 0.85);
      if (leftV >= 6 && leftV <= maxLen && rightV >= 6 && rightV <= maxLen) score += 3;
      if (score > bestScore) { bestScore = score; bestIdx = i; }
    }
    if (bestIdx === -1) return [{ start: start, end: end, sub: false }];
    var off = start + words[bestIdx].end;
    var left = rfSplitZhSyntax(fullText, start, off, maxLen);
    var right = rfSplitZhSyntax(fullText, off, end, maxLen).map(function (p, idx) {
      return { start: p.start, end: p.end, sub: idx === 0 ? true : p.sub };
    });
    return left.concat(right);
  }

  function rfSegmentChinese(sentence, rhythm, viewportChars) {
    var cap = RF_ZH_CAPS[rhythm] || 19;
    var maxLen = (typeof viewportChars === 'number' && isFinite(viewportChars) && viewportChars >= 8)
      ? Math.max(8, Math.min(cap, Math.floor((viewportChars - 2.35) / 1.04)))
      : cap;
    var clean = sentence.replace(RF_INVIS_RE, '');
    if (!clean) return [];
    var clamped = Math.max(8, Math.min(35, maxLen));
    var shortLim = Math.max(7, Math.min(30, clamped - 1.5));
    var lines;
    if (rfVisualLen(clean) <= shortLim) {
      lines = [{ start: 0, end: clean.length, level: 0 }];
    } else {
      var raw = [], segS = 0, qD = 0, pD = 0, qS = -1;
      for (var i = 0; i < clean.length; i++) {
        var ch = clean[i];
        if (ch === '“' || ch === '『' || ch === '「') { if (qD === 0) qS = i; qD++; continue; }
        if (ch === '”' || ch === '』' || ch === '」') { qD = Math.max(0, qD - 1); if (qD === 0) qS = -1; continue; }
        if (ch === '（' || ch === '(' || ch === '《' || ch === '【') { pD++; continue; }
        if (ch === '）' || ch === ')' || ch === '》' || ch === '】') { pD = Math.max(0, pD - 1); continue; }
        if (pD > 0 || (qD > 0 && qS !== -1 && i - qS < 12)) continue;
        var brEnd = -1;
        if (ch === '，' || ch === '；' || ch === '：') {
          if (ch === '：' && i + 1 < clean.length && /[“『「"']/.test(clean[i + 1])) {
            if (rfVisualLen(clean.slice(segS, i + 1)) >= 8) brEnd = i + 1;
          } else brEnd = i + 1;
        } else if ((ch === '—' && clean[i + 1] === '—') || (ch === '…' && clean[i + 1] === '…')) {
          var j = i + 2; while (j < clean.length && clean[j] === ch) j++; brEnd = j; i = j - 1;
        }
        if (brEnd !== -1) {
          while (brEnd < clean.length && /[”’"'』」》】）\)\]]/.test(clean[brEnd])) brEnd++;
          if (brEnd > segS) { raw.push({ start: segS, end: brEnd }); segS = brEnd; i = brEnd - 1; }
        }
      }
      if (segS < clean.length) raw.push({ start: segS, end: clean.length });
      var cleaned = [];
      for (var r = 0; r < raw.length; r++) {
        var it = raw[r], pc = clean.slice(it.start, it.end);
        if (cleaned.length && RF_TRAILING_PUNCT_ONLY_RE.test(pc)) cleaned[cleaned.length - 1].end = it.end;
        else cleaned.push({ start: it.start, end: it.end });
      }
      var mf = [];
      for (var f = 0; f < cleaned.length; f++) {
        var cItem = cleaned[f], cStr = clean.slice(cItem.start, cItem.end);
        if (rfVisualLen(cStr) <= 4.8 && f < cleaned.length - 1 && !/[；：]$/.test(cStr)) {
          cleaned[f + 1] = { start: cItem.start, end: cleaned[f + 1].end };
          continue;
        }
        mf.push(cItem);
      }
      var lim = Math.min(14.5, clamped - 2), clauses = [];
      for (var b = 0; b < mf.length; b++) {
        var segItem = mf[b];
        if (!clauses.length) { clauses.push({ start: segItem.start, end: segItem.end }); continue; }
        var pItem = clauses[clauses.length - 1];
        var pt = clean.slice(pItem.start, pItem.end), ct = clean.slice(segItem.start, segItem.end);
        var comb = rfVisualLen(pt) + rfVisualLen(ct);
        if (!/[；：—…]$/.test(pt) && !RF_CLAUSE_RESET_RE.test(ct) && (comb <= lim || (rfVisualLen(ct) <= 4.2 && comb <= clamped))) {
          pItem.end = segItem.end;
        } else clauses.push({ start: segItem.start, end: segItem.end });
      }
      lines = [];
      for (var ci = 0; ci < clauses.length; ci++) {
        var subs = rfSplitZhSyntax(clean, clauses[ci].start, clauses[ci].end, clamped);
        for (var si = 0; si < subs.length; si++) {
          var sb = subs[si];
          if (sb.end <= sb.start) continue;
          var lvl = !lines.length ? 0 : (si > 0 || sb.sub ? (lines[lines.length - 1].level === 0 ? 1 : 2) : 1);
          lines.push({ start: sb.start, end: sb.end, level: lvl });
        }
      }
      if (!lines.length) lines = [{ start: 0, end: clean.length, level: 0 }];
    }

    var cleanToOrig = [];
    for (var x = 0; x < sentence.length; x++) {
      if (!RF_SINGLE_INVIS_RE.test(sentence[x])) cleanToOrig.push(x);
    }
    var chunks = [], cursor = 0;
    for (var li = 0; li < lines.length; li++) {
      var ln = lines[li], isLast = li === lines.length - 1;
      var origEnd = isLast ? sentence.length : (lines[li + 1].start < cleanToOrig.length ? Math.max(cursor, cleanToOrig[lines[li + 1].start]) : sentence.length);
      if (origEnd > cursor) {
        chunks.push({ start: cursor, end: origEnd, indentLevel: chunks.length === 0 ? 0 : ln.level });
        cursor = origEnd;
      }
    }
    if (cursor < sentence.length) {
      if (chunks.length) chunks[chunks.length - 1].end = sentence.length;
      else chunks.push({ start: 0, end: sentence.length, indentLevel: 0 });
    }
    if (chunks.length) chunks[0].indentLevel = 0;
    return chunks;
  }

  var RF_EN_DET = { the:1,a:1,an:1,'this':1,that:1,these:1,those:1,my:1,your:1,his:1,her:1,its:1,our:1,their:1,some:1,any:1,every:1,each:1,no:1,such:1 };
  var RF_EN_AUX = { is:1,are:1,was:1,were:1,be:1,been:1,being:1,am:1,has:1,have:1,had:1,will:1,would:1,can:1,could:1,should:1,may:1,might:1,must:1,'do':1,does:1,did:1,not:1 };
  var RF_EN_SUB = { because:1,although:1,though:1,'while':1,whereas:1,since:1,unless:1,until:1,'if':1,when:1,whenever:1,where:1,wherever:1,whether:1,which:1,who:1,whom:1,whose:1,that:1,whatever:1,however:1,therefore:1,moreover:1,furthermore:1,nevertheless:1,meanwhile:1,instead:1 };
  var RF_EN_CO = { and:1,but:1,or:1,nor:1,yet:1,so:1 };
  var RF_EN_PREP = { 'in':1,on:1,at:1,'for':1,'with':1,by:1,from:1,about:1,into:1,through:1,throughout:1,during:1,before:1,after:1,under:1,over:1,above:1,below:1,between:1,among:1,without:1,within:1,against:1,across:1,despite:1,toward:1,towards:1,beyond:1,around:1,upon:1 };
  var RF_EN_TINY = { it:1,him:1,her:1,them:1,me:1,us:1,you:1,'this':1,that:1 };

  function rfSegmentEnglish(sentence, rhythm, viewportChars) {
    if (!sentence.trim()) return [];
    var preset = RF_EN_PRESETS[rhythm] || RF_EN_PRESETS.balanced;
    var tokens = [], raw = [], i = 0;
    while (i < sentence.length) {
      var ch = sentence[i];
      if (/\s/.test(ch)) {
        var j = i + 1; while (j < sentence.length && /\s/.test(sentence[j])) j++;
        if (raw.length) { raw[raw.length - 1].end = j; raw[raw.length - 1].text = sentence.slice(raw[raw.length - 1].start, j); }
        i = j; continue;
      }
      if (/[a-zA-Z0-9]/.test(ch)) {
        var j2 = i + 1;
        while (j2 < sentence.length && (/[a-zA-Z0-9]/.test(sentence[j2]) || ((sentence[j2] === "'" || sentence[j2] === '’' || sentence[j2] === '-' || sentence[j2] === '.') && /[a-zA-Z0-9]/.test(sentence[j2 + 1] || '')))) j2++;
        raw.push({ start: i, end: j2, text: sentence.slice(i, j2) }); i = j2; continue;
      }
      if (',.!?;:”’)\]>—…'.indexOf(ch) !== -1 && raw.length) {
        raw[raw.length - 1].end = i + 1; raw[raw.length - 1].text = sentence.slice(raw[raw.length - 1].start, i + 1);
      } else {
        raw.push({ start: i, end: i + 1, text: ch });
      }
      i++;
    }
    for (var k = 0; k < raw.length; k++) {
      var rt = raw[k], tr = rt.text.trim();
      if (!tr) continue;
      var lc = tr[tr.length - 1] || '', fc = tr[0] || '';
      var low = tr.replace(/^[\s"'“‘(\[<]+/, '').replace(/[\s"'”’)\]>.,!?;:—…]+$/, '').toLowerCase();
      var vw = 0;
      for (var q = 0; q < rt.text.length; q++) vw += /\s/.test(rt.text[q]) ? 0.32 : (rt.text.charCodeAt(q) <= 0x7e ? 0.52 : 0.9);
      tokens.push({
        start: rt.start, end: rt.end, lowerClean: low, wordCount: low ? 1 : 0, vw: vw,
        strongBr: lc === ';' || lc === ':' || lc === '—' || tr.endsWith('--'),
        commaBr: lc === ',', anyPunct: ',.!?;:”’)\]>—…'.indexOf(lc) !== -1,
        startClose: ',.!?;:”’)\]>—…'.indexOf(fc) !== -1 || rfIsCitation(tr),
        endOpen: '“‘([<'.indexOf(lc) !== -1, isCit: rfIsCitation(tr)
      });
    }
    var n = tokens.length;
    if (n <= 1) return [{ start: 0, end: sentence.length, indentLevel: 0 }];
    var pw = [0], pvw = [0];
    for (var ti = 0; ti < n; ti++) { pw.push(pw[ti] + tokens[ti].wordCount); pvw.push(pvw[ti] + tokens[ti].vw); }
    var sv = (typeof viewportChars === 'number' && viewportChars >= 8) ? viewportChars : Infinity;
    var baseCap = isFinite(sv) ? Math.max(10, sv - 0.8) : Infinity;
    var indCap = isFinite(sv) ? Math.max(9.5, sv - 2.9) : Infinity;
    if (pw[n] <= preset.maxWords && pvw[n] <= baseCap) return [{ start: 0, end: sentence.length, indentLevel: 0 }];

    function scoreBr(idx, leftW) {
      var prev = tokens[idx - 1], cur = tokens[idx];
      if (cur.startClose || cur.isCit || prev.endOpen) return -10000;
      var s = prev.strongBr ? 180 : (prev.commaBr ? (leftW >= 2 ? 140 : 40) : 0);
      if (!prev.anyPunct && RF_EN_DET[prev.lowerClean]) s -= 140;
      if (!prev.anyPunct && RF_EN_AUX[prev.lowerClean]) s -= 115;
      if (!prev.anyPunct && prev.lowerClean === 'of') s -= 80;
      if (RF_EN_SUB[cur.lowerClean]) s += leftW >= 2 ? 85 : 25;
      else if (RF_EN_CO[cur.lowerClean]) s += leftW >= 2 ? 75 : 20;
      else if (RF_EN_PREP[cur.lowerClean]) {
        var nx = tokens[idx + 1];
        s += (nx && RF_EN_TINY[nx.lowerClean]) ? -35 : (leftW >= 2 ? 55 : 0);
      } else if (cur.lowerClean === 'to') {
        var nx2 = tokens[idx + 1];
        s += (nx2 && RF_EN_TINY[nx2.lowerClean]) ? -40 : (leftW >= Math.max(2, preset.minWords - 1) ? 42 : -25);
      }
      return s;
    }

    var dp = new Array(n + 1).fill(1e12), prevC = new Array(n + 1).fill(-1), segW = new Array(n + 1).fill(0);
    dp[0] = 0;
    var idealW = (preset.minWords + preset.maxWords) / 2;
    for (var j3 = 1; j3 <= n; j3++) {
      for (var i3 = j3 - 1; i3 >= 0; i3--) {
        if (dp[i3] >= 1e12) continue;
        var ws = pw[j3] - pw[i3], wd = pvw[j3] - pvw[i3], isOne = j3 === i3 + 1;
        var cap = i3 === 0 ? baseCap : indCap;
        if (j3 < n && (ws > preset.hardMaxWords || wd > cap) && !isOne) break;
        var sb = i3 === 0 ? 0 : scoreBr(i3, segW[i3]);
        if (sb <= -5000 && !isOne) continue;
        var isLast = j3 === n, cost = 0;
        if (wd > cap) cost += 650 + Math.pow(wd - cap, 2) * 35;
        if (ws > preset.hardMaxWords) cost += 400 + Math.pow(ws - preset.hardMaxWords, 2) * 40;
        else if (ws > preset.maxWords) cost += Math.pow(ws - preset.maxWords, 2) * 18;
        else if (ws < preset.minWords) {
          cost += Math.pow(preset.minWords - ws, 2) * (isLast ? 2.5 : 14);
          if (ws <= 1 && (!isLast || pw[n] >= preset.minWords + 1)) cost += isLast ? 260 : 220;
        } else cost += Math.pow(ws - idealW, 2) * 2.2;
        var cand = dp[i3] + cost + (j3 < n ? -scoreBr(j3, ws) : 0) - (i3 > 0 ? sb * 0.28 : 0);
        if (cand < dp[j3]) { dp[j3] = cand; prevC[j3] = i3; segW[j3] = ws; }
      }
    }
    if (prevC[n] === -1) return [{ start: 0, end: sentence.length, indentLevel: 0 }];
    var ranges = [], curI = n;
    while (curI > 0) { var st = prevC[curI]; ranges.push([st, curI]); curI = st; }
    ranges.reverse();
    var chunks = [], ind = 0;
    for (var ri = 0; ri < ranges.length; ri++) {
      var ts = ranges[ri][0], te = ranges[ri][1], ft = tokens[ts];
      if (ri === 0) ind = 0;
      else {
        var pl = tokens[ranges[ri - 1][1] - 1], hl = ft.lowerClean;
        if (pl.strongBr || hl === 'but' || hl === 'yet' || hl === 'however' || hl === 'therefore' || hl === 'meanwhile' || hl === 'instead') ind = 0;
        else if (RF_EN_CO[hl] && pl.commaBr) ind = 0;
        else if (RF_EN_SUB[hl] || RF_EN_PREP[hl]) ind = Math.min(2, Math.max(1, ind + 1));
        else if (pl.commaBr && ind === 2) ind = 1;
        else ind = Math.min(2, ind + 1);
      }
      var slS = ri === 0 ? 0 : chunks[chunks.length - 1].end;
      var slE = ri === ranges.length - 1 ? sentence.length : tokens[te - 1].end;
      if (slE > slS) chunks.push({ start: slS, end: slE, indentLevel: ind });
    }
    if (chunks.length) chunks[0].indentLevel = 0;
    return chunks;
  }

  function applyReadFlowReflow(config) {
    if (state.rfTransformed && state.rfTransformed.length) {
      for (var r = 0; r < state.rfTransformed.length; r++) {
        var rec = state.rfTransformed[r];
        if (rec.el && rec.el.parentNode) {
          rec.el.textContent = '';
          rec.el.removeAttribute('data-rf-orig-para');
          rec.el.removeAttribute('data-rf-lang');
          rec.el.appendChild(rec.fragment);
        }
      }
      state.rfTransformed = [];
    }
    var oldStyle = document.getElementById('readflow-reflow-style');
    if (!config || !config.reflowMode || config.reflowMode === 'original' ||
        state.fixed || document.body.getAttribute('data-lumi-media-only') === 'true' ||
        getComputedStyle(document.body).writingMode.indexOf('horizontal') !== 0) {
      if (oldStyle) oldStyle.remove();
      return;
    }

    var mode = config.reflowMode;
    var rhythm = config.reflowRhythm || 'balanced';
    var cascadeIndent = config.reflowCascadeIndent !== false;
    var markerStyle = config.reflowParaMarker || 'bar';

    var css = '[data-rf-orig-para="1"]{position:relative;margin-block-start:1.05em !important;margin-block-end:0.2em !important;text-indent:0 !important;}' +
      '.rf-sent{display:block;margin-block-end:0.55em;text-indent:0 !important;}' +
      '.rf-chunk{display:block;margin-block-end:2px;break-inside:avoid;-webkit-column-break-inside:avoid;text-align:start !important;hyphens:none !important;-webkit-hyphens:none !important;}' +
      '.rf-chunk:last-child{margin-block-end:0;}';
    if (mode === 'cascade' && cascadeIndent) {
      css += '.rf-chunk[data-rf-indent="1"]{padding-inline-start:1.25em;}.rf-chunk[data-rf-indent="2"]{padding-inline-start:2.35em;}';
    }
    if (markerStyle === 'bar') {
      css += '[data-rf-orig-para="1"]>.rf-sent{position:relative;padding-inline-start:0.78em !important;box-sizing:border-box !important;}' +
        '[data-rf-orig-para="1"]>.rf-sent:first-child::before{content:"";position:absolute;inset-inline-start:0.14em;inset-block-start:0.34em;inline-size:2px;block-size:0.85em;border-radius:1px;background:currentColor;opacity:0.38;pointer-events:none;user-select:none;-webkit-user-select:none;}';
    } else if (markerStyle === 'divider') {
      css += '[data-rf-orig-para="1"]{padding-block-start:0.55em;}' +
        '[data-rf-orig-para="1"]::before{content:"";position:absolute;inset-inline-start:0;inset-block-start:0.12em;inline-size:1.6em;block-size:1.5px;border-radius:1px;background:currentColor;opacity:0.22;pointer-events:none;user-select:none;-webkit-user-select:none;}';
    } else if (markerStyle === 'dot') {
      var sel = mode === 'cascade' ? '[data-rf-orig-para="1"]>.rf-sent:first-child>.rf-chunk:first-child::before' : '[data-rf-orig-para="1"]>.rf-sent:first-child::before';
      css += sel + '{content:"\\00B7";display:inline;margin-inline-end:0.3em;font-weight:700;opacity:0.42;pointer-events:none;user-select:none;-webkit-user-select:none;}';
    }

    var styleEl = oldStyle || document.createElement('style');
    styleEl.id = 'readflow-reflow-style';
    styleEl.textContent = css;
    if (!styleEl.parentNode && document.head) document.head.appendChild(styleEl);

    var bodyStyle = getComputedStyle(document.body);
    var fontPx = Math.max(10, parseFloat(bodyStyle.fontSize) || 16);
    var colWidth = Math.max(180, (state.viewportWidth || window.innerWidth || 360) - (state.insets ? (state.insets.left + state.insets.right) : 32));
    var viewportChars = Math.max(8, colWidth / fontPx);

    var candidates = Array.prototype.slice.call(document.body.querySelectorAll('p, li, div'));
    var nestedSel = 'p, div, ul, ol, li, blockquote, table, pre, h1, h2, h3, h4, h5, h6, section, article, aside, figure';
    var skipAncestor = 'h1, h2, h3, h4, h5, h6, pre, code, table, figure, figcaption, svg, nav, #lumi-page-stage, #lumi-footnote-popover';
    var records = [];
    var sentIdx = 0;

    for (var i = 0; i < candidates.length; i++) {
      var el = candidates[i];
      if (el.closest(skipAncestor)) continue;
      if (el.childElementCount > 0 && el.querySelector(nestedSel)) continue;
      var isPlain = el.childElementCount === 0;
      var plain = isPlain ? (el.textContent || '') : rfCollectPlainText(el);
      if (!plain.trim()) continue;
      if (el.tagName && el.tagName.toLowerCase() === 'div' && plain.trim().length < 20) continue;

      var sentences = rfSplitSentences(plain);
      if (!sentences.length) continue;

      var origFrag = document.createDocumentFragment();
      while (el.firstChild) origFrag.appendChild(el.firstChild);

      var ns = el.namespaceURI;
      var snapshot = origFrag.cloneNode(true);
      var seenIds = Object.create(null);
      var newFrag = document.createDocumentFragment();
      var scriptLang = rfDetectScript(plain);

      for (var si = 0; si < sentences.length; si++) {
        var sSpan = sentences[si];
        var sentEl = rfCreateSpan(document, ns, 'rf-sent');
        sentEl.setAttribute('data-rf-sent-idx', String(sentIdx++));

        if (mode === 'sentence') {
          rfSliceNodeInto(document, snapshot, 0, sSpan.start, sSpan.end, seenIds, sentEl);
        } else {
          var chunks = scriptLang === 'zh'
            ? rfSegmentChinese(sSpan.text, rhythm, viewportChars)
            : rfSegmentEnglish(sSpan.text, rhythm, viewportChars);
          for (var ci = 0; ci < chunks.length; ci++) {
            var chItem = chunks[ci];
            var chEl = rfCreateSpan(document, ns, 'rf-chunk');
            chEl.setAttribute('data-rf-indent', String(chItem.indentLevel));
            rfSliceNodeInto(document, snapshot, 0, sSpan.start + chItem.start, sSpan.start + chItem.end, seenIds, chEl);
            if (chEl.childNodes.length > 0) sentEl.appendChild(chEl);
          }
        }
        if (sentEl.childNodes.length > 0) newFrag.appendChild(sentEl);
      }

      if (newFrag.childNodes.length > 0) {
        el.setAttribute('data-rf-orig-para', '1');
        el.setAttribute('data-rf-lang', scriptLang);
        el.appendChild(newFrag);
        records.push({ el: el, fragment: origFrag });
      } else {
        el.appendChild(origFrag);
      }
    }
    state.rfTransformed = records;
  }
"""
