/*
 * Philosophy Reader — reading view runtime.
 *
 * Kotlin → JS:  Reader.receive({type, ...})
 * JS → Kotlin:  window.bridge.postMessage(JSON.stringify({type, ...}))
 * Message types are listed in ReaderBridge.kt and must stay in sync.
 */
(function () {
  'use strict';
  var A = window.AnchorCore;
  var article, rail;
  var sections = [];           // [{id, el, level, words, top: [els]}]
  var railSegs = [];           // [{ids:[sectionIds], el, fill, words}]
  var blocks = [];             // block elements in document order
  var annotations = {};        // id -> annotation (from Kotlin)
  var readSet = {};            // sectionId -> true
  var settings = null;
  var userScrolled = false;
  var lastDir = 0, lastY = 0, lastProgressSent = 0;
  var selTimer = null, selActive = false;
  var loaded = false;
  var pendingRestore = null;
  var EXCLUDE = 'mjx-container, mjx-assistive-mml, script, style, .no-anchor';

  function post(msg) {
    try { if (window.bridge) window.bridge.postMessage(JSON.stringify(msg)); }
    catch (e) { /* bridge not ready */ }
  }

  // ------------------------------------------------------------------ text model
  function textNodes(container) {
    var out = [];
    var w = document.createTreeWalker(container, NodeFilter.SHOW_TEXT, {
      acceptNode: function (n) {
        var p = n.parentElement;
        return p && p.closest(EXCLUDE) ? NodeFilter.FILTER_REJECT : NodeFilter.FILTER_ACCEPT;
      }
    });
    while (w.nextNode()) out.push(w.currentNode);
    return out;
  }
  function textOf(container) {
    var nodes = textNodes(container), s = '';
    for (var i = 0; i < nodes.length; i++) s += nodes[i].data;
    return s;
  }
  // Character offset of (node, offset) within container's text.
  function offsetOf(container, node, offset) {
    if (node.nodeType !== 3) {
      // element boundary: count text before child[offset]
      var r = document.createRange();
      r.setStart(container, 0);
      try { r.setEnd(node, offset); } catch (e) { return 0; }
      var frag = r.cloneContents();
      var tmp = document.createElement('div'); tmp.appendChild(frag);
      return textOf(tmp).length;
    }
    var nodes = textNodes(container), n = 0;
    for (var i = 0; i < nodes.length; i++) {
      if (nodes[i] === node) return n + offset;
      n += nodes[i].data.length;
    }
    return -1;
  }
  function domAt(container, offset, preferNext) {
    var nodes = textNodes(container), n = 0;
    for (var i = 0; i < nodes.length; i++) {
      var len = nodes[i].data.length;
      if (offset < n + len || (offset === n + len && !preferNext)) return { node: nodes[i], offset: offset - n };
      n += len;
    }
    var last = nodes[nodes.length - 1];
    return last ? { node: last, offset: last.data.length } : null;
  }
  function rangeFor(container, start, end) {
    var s = domAt(container, start, true), e = domAt(container, end, false);
    if (!s || !e) return null;
    var r = document.createRange();
    r.setStart(s.node, s.offset); r.setEnd(e.node, e.offset);
    return r;
  }

  // ------------------------------------------------------------------ marks
  function wrap(range, a) {
    var root = range.commonAncestorContainer.nodeType === 1 ? range.commonAncestorContainer : range.commonAncestorContainer.parentNode;
    var nodes = textNodes(root).filter(function (n) { return range.intersectsNode(n); });
    var first = null;
    nodes.forEach(function (n) {
      if (n.parentElement.closest('sup')) return;
      var s = n === range.startContainer ? range.startOffset : 0;
      var e = n === range.endContainer ? range.endOffset : n.data.length;
      if (s >= e) return;
      var t = n;
      if (s > 0) t = t.splitText(s);
      if (e - s < t.data.length) t.splitText(e - s);
      if (!t.data.trim() && t.parentNode.nodeName === 'TR') return;
      var m = document.createElement('mark');
      m.dataset.a = a.id;
      styleMark(m, a);
      t.parentNode.insertBefore(m, t); m.appendChild(t);
      if (!first) first = m;
    });
    return first;
  }
  function styleMark(m, a) {
    m.className = (a.color || 'note') + (a.hasNote ? ' has-note' : '');
  }
  function unwrap(id) {
    var marks = article.querySelectorAll('mark[data-a="' + id + '"]');
    marks.forEach(function (m) {
      var p = m.parentNode;
      while (m.firstChild) p.insertBefore(m.firstChild, m);
      p.removeChild(m);
      p.normalize();
    });
  }
  function sectionEl(id) { return article.querySelector('[data-sec="' + cssEsc(id) + '"]'); }
  function cssEsc(s) { return (window.CSS && CSS.escape) ? CSS.escape(s) : s.replace(/"/g, '\\"'); }

  /** Anchors one annotation. Returns {id, status, sectionId, start, end}. */
  function anchor(a) {
    var sec = sectionEl(a.sectionId);
    var where = null, container = sec;
    if (sec) where = A.locate(textOf(sec), a);
    if (!where) {
      // Section renamed or passage moved to another section: search the whole article.
      var secs = article.querySelectorAll('[data-sec]');
      for (var i = 0; i < secs.length && !where; i++) {
        if (secs[i] === sec) continue;
        var w = A.locate(textOf(secs[i]), { quote: a.quote, prefix: a.prefix, suffix: a.suffix, start: 0, end: 0 });
        if (w) { where = w; container = secs[i]; }
      }
    }
    if (!where) return { id: a.id, status: 'detached' };
    var r = rangeFor(container, where.start, where.end);
    if (!r) return { id: a.id, status: 'detached' };
    wrap(r, a);
    return { id: a.id, status: 'ok', sectionId: container.dataset.sec, start: where.start, end: where.end };
  }

  // ------------------------------------------------------------------ layout helpers
  function padTop() { return parseFloat(getComputedStyle(document.documentElement).getPropertyValue('--pad-top')) || 64; }
  function docTop(el) { var r = el.getBoundingClientRect(); return r.top + window.scrollY; }

  function indexBlocks() {
    var sel = 'h1, h2, h3, h4, h5, p, li, dt, dd, pre, table, summary, blockquote, figure';
    var all = article.querySelectorAll(sel);
    blocks = [];
    all.forEach(function (el) {
      if (el.closest('table') && el.tagName !== 'TABLE') return;
      if (el.closest('mjx-container')) return;
      if (el.tagName !== 'TABLE' && el.querySelector('p, li, blockquote, table, dd, pre')) return;
      el.dataset.b = blocks.length;
      blocks.push(el);
    });
  }

  function indexSections() {
    sections = [];
    article.querySelectorAll('[data-sec]').forEach(function (el) {
      sections.push({ id: el.dataset.sec, el: el, level: parseInt(el.dataset.level || '2', 10), words: wordCount(el) });
    });
  }
  function wordCount(el) { var t = el.textContent || ''; var m = t.match(/\S+/g); return m ? m.length : 1; }

  /** Position anchor that survives typography changes: block index + fraction into it. */
  function currentAnchor() {
    var y = window.scrollY + padTop();
    var lo = 0, hi = blocks.length - 1, best = 0;
    while (lo <= hi) {
      var mid = (lo + hi) >> 1;
      var b = blocks[mid].getBoundingClientRect();
      var bottom = b.bottom + window.scrollY;
      if (bottom > y) { best = mid; hi = mid - 1; } else lo = mid + 1;
    }
    var el = blocks[best];
    if (!el) return { block: 0, frac: 0 };
    var r = el.getBoundingClientRect(), top = r.top + window.scrollY;
    var frac = r.height > 0 ? Math.min(1, Math.max(0, (y - top) / r.height)) : 0;
    return { block: best, frac: frac };
  }
  function restoreAnchor(a) {
    var el = blocks[a.block];
    if (!el) return;
    // A block inside a closed <details> has no layout; open it first.
    var d = el.closest('details'); if (d && !d.open) d.open = true;
    var r = el.getBoundingClientRect();
    window.scrollTo(0, Math.max(0, r.top + window.scrollY + r.height * (a.frac || 0) - padTop()));
  }

  function percent() {
    var max = document.documentElement.scrollHeight - window.innerHeight;
    return max > 0 ? Math.min(1, Math.max(0, window.scrollY / max)) : 1;
  }

  function currentSectionIndex() {
    var y = window.scrollY + padTop() + window.innerHeight * 0.25;
    var idx = 0;
    for (var i = 0; i < sections.length; i++) {
      if (sections[i].el.offsetParent === null && sections[i].el.tagName !== 'DETAILS') continue;
      if (docTop(sections[i].el) <= y) idx = i; else break;
    }
    return idx;
  }

  // ------------------------------------------------------------------ rail
  function buildRail() {
    rail.innerHTML = '';
    railSegs = [];
    var cur = null;
    sections.forEach(function (s) {
      if (!cur || s.level <= 2) {
        cur = { ids: [s.id], words: s.words, el: document.createElement('div') };
        cur.el.className = 'seg';
        cur.fill = document.createElement('div'); cur.fill.className = 'f';
        cur.el.appendChild(cur.fill);
        cur.el.dataset.sec = s.id;
        railSegs.push(cur);
        rail.appendChild(cur.el);
      } else { cur.ids.push(s.id); cur.words += s.words; }
    });
    var total = railSegs.reduce(function (n, s) { return n + s.words; }, 0) || 1;
    railSegs.forEach(function (s) { s.el.style.flex = Math.max(0.4, (s.words / total) * 100) + ' 1 0'; });
    rail.onclick = function (ev) {
      var seg = ev.target.closest('.seg'); if (!seg) return;
      ev.stopPropagation();
      scrollToSection(seg.dataset.sec);
    };
    layoutTicks();
    updateRail();
  }

  function segBounds(seg) {
    var first = sectionEl(seg.ids[0]), last = sectionEl(seg.ids[seg.ids.length - 1]);
    var top = docTop(first), bottom = docTop(last) + last.getBoundingClientRect().height;
    return { top: top, bottom: bottom };
  }

  /** Keeps the rail beside the text column when the column is centred on wide screens. */
  function positionRail() {
    var r = article.getBoundingClientRect();
    rail.style.left = Math.max(3, r.left + 7) + 'px';
  }

  function updateRail() {
    if (!railSegs.length) return;
    positionRail();
    var y = window.scrollY + window.innerHeight * 0.5;
    railSegs.forEach(function (s) {
      var b = segBounds(s);
      var p = b.bottom > b.top ? (y - b.top) / (b.bottom - b.top) : 0;
      p = Math.min(1, Math.max(0, p));
      var isRead = s.ids.every(function (id) { return readSet[id]; });
      var isCur = y >= b.top && y < b.bottom;
      s.fill.style.height = ((isRead && !isCur) ? 100 : p * 100) + '%';
      s.el.classList.toggle('cur', isCur);
      s.el.classList.toggle('read', isRead);
    });
  }

  function layoutTicks() {
    rail.querySelectorAll('.tick').forEach(function (t) { t.remove(); });
    var seen = {};
    article.querySelectorAll('mark[data-a]').forEach(function (m) {
      var id = m.dataset.a; if (seen[id]) return; seen[id] = 1;
      var secEl = m.closest('[data-sec]'); if (!secEl) return;
      var seg = railSegs.find(function (s) { return s.ids.indexOf(secEl.dataset.sec) >= 0; });
      if (!seg) return;
      var b = segBounds(seg), t = docTop(m);
      var f = b.bottom > b.top ? (t - b.top) / (b.bottom - b.top) : 0;
      var tick = document.createElement('div');
      var a = annotations[id];
      tick.className = 'tick ' + ((a && a.color) || 'note');
      tick.style.top = 'calc(' + Math.min(100, Math.max(0, f * 100)) + '% - 1px)';
      seg.el.appendChild(tick);
    });
  }

  // ------------------------------------------------------------------ scrolling
  function scrollToEl(el, flash) {
    var d = el.closest('details'); if (d && !d.open) d.open = true;
    window.scrollTo(0, Math.max(0, docTop(el) - padTop() - 8));
    if (flash) { el.classList.remove('sec-target'); void el.offsetWidth; el.classList.add('sec-target'); }
  }
  function scrollToSection(id) {
    var el = sectionEl(id); if (!el) return;
    var target = el.querySelector('h2, h3, h4, summary') || el;
    scrollToEl(target, false);
  }
  function findAnchor(id) {
    if (!id) return null;
    return document.getElementById(id) || article.querySelector('[data-alias="' + cssEsc(id) + '"]') ||
      article.querySelector('[data-sec="' + cssEsc(id) + '"]');
  }

  var scrollQueued = false;
  function onScroll() {
    if (scrollQueued) return;
    scrollQueued = true;
    requestAnimationFrame(function () {
      scrollQueued = false;
      if (!loaded) return;
      var y = window.scrollY;
      var dir = y > lastY + 4 ? 1 : (y < lastY - 4 ? -1 : 0);
      if (dir !== 0 && dir !== lastDir) { lastDir = dir; post({ type: 'scrollDir', dir: dir > 0 ? 'down' : 'up', atTop: y < 40 }); }
      if (y < 40 && lastDir !== -1) { lastDir = -1; post({ type: 'scrollDir', dir: 'up', atTop: true }); }
      lastY = y;
      updateRail();
      checkRead();
      var now = Date.now();
      if (now - lastProgressSent > 400) { lastProgressSent = now; sendProgress(); }
      else { clearTimeout(onScroll.t); onScroll.t = setTimeout(sendProgress, 450); }
    });
  }
  function sendProgress() {
    if (!loaded) return;
    var a = currentAnchor();
    var si = currentSectionIndex();
    post({ type: 'progress', block: a.block, frac: a.frac, percent: percent(), sectionId: sections[si] ? sections[si].id : null });
  }
  function checkRead() {
    if (!userScrolled) return;
    var bottom = window.scrollY + window.innerHeight * 0.92;
    sections.forEach(function (s) {
      if (readSet[s.id]) return;
      if (s.el.tagName === 'DETAILS' && !s.el.open) return;
      var r = s.el.getBoundingClientRect();
      if (r.height === 0) return;
      var end = r.bottom + window.scrollY;
      if (end <= bottom && end > 0) { readSet[s.id] = true; post({ type: 'sectionRead', id: s.id }); }
    });
  }

  // ------------------------------------------------------------------ selection
  function onSelectionChange() {
    clearTimeout(selTimer);
    selTimer = setTimeout(reportSelection, 220);
  }
  function selectionDescriptor() {
    var sel = window.getSelection();
    if (!sel || sel.rangeCount === 0 || sel.isCollapsed) return null;
    var r = sel.getRangeAt(0);
    if (!article.contains(r.commonAncestorContainer)) return null;
    var startEl = r.startContainer.nodeType === 1 ? r.startContainer : r.startContainer.parentElement;
    var sec = startEl.closest('[data-sec]');
    if (!sec) return null;
    var text = textOf(sec);
    var start = offsetOf(sec, r.startContainer, r.startOffset);
    var end;
    if (sec.contains(r.endContainer)) end = offsetOf(sec, r.endContainer, r.endOffset);
    else end = text.length; // clamp multi-section selections to the first section
    if (start < 0 || end <= start) return null;
    var d = A.describe(text, start, end);
    if (!d.quote.trim()) return null;
    var block = startEl.closest('[data-b]');
    var head = sec.querySelector('h2, h3, h4, summary');
    var rect = r.getBoundingClientRect();
    return {
      sectionId: sec.dataset.sec,
      sectionTitle: head ? head.textContent.trim() : (sec.dataset.sec === 'preamble' ? 'Preamble' : ''),
      quote: d.quote, prefix: d.prefix, suffix: d.suffix, start: d.start, end: d.end,
      text: d.quote.replace(/\s+/g, ' ').trim(),
      paragraph: block ? block.textContent.replace(/\s+/g, ' ').trim() : '',
      block: block ? parseInt(block.dataset.b, 10) : -1,
      rect: { left: rect.left, top: rect.top, right: rect.right, bottom: rect.bottom },
      viewport: { width: window.innerWidth, height: window.innerHeight }
    };
  }
  function reportSelection() {
    var d = selectionDescriptor();
    if (d) { selActive = true; post({ type: 'selection', sel: d }); }
    else if (selActive) { selActive = false; post({ type: 'selectionCleared' }); }
  }

  // ------------------------------------------------------------------ taps
  function onClick(ev) {
    var a = ev.target.closest('a[data-x]');
    if (a) {
      ev.preventDefault();
      var r = a.getBoundingClientRect();
      var msg = { type: 'link', kind: a.dataset.x, id: a.dataset.id || '', slug: a.dataset.slug || '',
        frag: a.dataset.frag || '', page: a.dataset.page || '', href: a.dataset.href || '',
        text: a.textContent.trim(), rect: { left: r.left, top: r.top, right: r.right, bottom: r.bottom } };
      if (msg.kind === 'anchor' || (msg.kind === 'main' && window.READER_MODE !== 'page')) {
        var target = findAnchor(msg.id);
        if (target) {
          post({ type: 'jumped', from: currentAnchor() });
          scrollToEl(target, true);
          return;
        }
      }
      post(msg);
      return;
    }
    var m = ev.target.closest('mark[data-a]');
    if (m && window.getSelection().isCollapsed) {
      var mr = m.getBoundingClientRect();
      post({ type: 'annotationTap', id: m.dataset.a, rect: { left: mr.left, top: mr.top, right: mr.right, bottom: mr.bottom } });
      return;
    }
    if (ev.target.closest('summary, #rail')) return;
    if (!window.getSelection().isCollapsed) return;
    post({ type: 'tap', x: ev.clientX, y: ev.clientY, width: window.innerWidth });
  }

  // ------------------------------------------------------------------ settings
  var FONT_STACK = {
    'Literata': '"Literata"', 'Source Serif 4': '"Source Serif 4"', 'EB Garamond': '"EB Garamond"',
    'Atkinson Hyperlegible': '"Atkinson Hyperlegible"', 'System serif': 'serif', 'System sans': 'sans-serif'
  };
  function rgb(hex) {
    var c = hex.replace('#', ''); if (c.length === 3) c = c.split('').map(function (x) { return x + x; }).join('');
    var n = parseInt(c, 16); return [(n >> 16) & 255, (n >> 8) & 255, n & 255];
  }
  /** a*t + b*(1-t) as an rgb() string; avoids CSS color-mix for older WebViews. */
  function mix(a, b, t) {
    var x = rgb(a), y = rgb(b);
    return 'rgb(' + [0, 1, 2].map(function (i) { return Math.round(x[i] * t + y[i] * (1 - t)); }).join(',') + ')';
  }
  function luminance(hex) {
    var c = hex.replace('#', ''); if (c.length === 3) c = c.split('').map(function (x) { return x + x; }).join('');
    var n = parseInt(c, 16), r = (n >> 16) & 255, g = (n >> 8) & 255, b = n & 255;
    return (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255;
  }
  function applySettings(s, keep) {
    var anchorBefore = keep && loaded ? currentAnchor() : null;
    settings = s;
    var root = document.documentElement;
    var theme = s.resolvedTheme || s.theme;
    if (theme === 'custom') {
      var dark = luminance(s.customBg) < 0.5;
      root.setAttribute('data-theme', dark ? 'dark' : 'light');
      root.style.setProperty('--bg', s.customBg);
      root.style.setProperty('--surface', s.customBg);
      root.style.setProperty('--ink', s.customInk);
      root.style.setProperty('--ink-2', mix(s.customInk, s.customBg, 0.75));
      root.style.setProperty('--ink-3', mix(s.customInk, s.customBg, 0.55));
      root.style.setProperty('--rule', mix(s.customInk, s.customBg, 0.14));
    } else {
      ['--bg', '--surface', '--ink', '--ink-2', '--ink-3', '--rule'].forEach(function (k) { root.style.removeProperty(k); });
      root.setAttribute('data-theme', theme);
    }
    var st = article.style;
    st.setProperty('--r-font', FONT_STACK[s.font] || '"Literata"');
    st.setProperty('--r-size', s.size + 'px');
    st.setProperty('--r-lh', s.lineHeight);
    st.setProperty('--r-para', s.paraSpacing);
    st.setProperty('--r-margin', s.margin + 'px');
    st.setProperty('--r-maxw', (s.maxWidth > 0 ? s.maxWidth : 999) + 'em');
    st.setProperty('--r-align', s.align === 'justify' ? 'justify' : 'left');
    article.dataset.maxw = s.maxWidth;
    article.classList.toggle('hyph', !!s.hyphenate);
    article.classList.toggle('no-rail', !s.showRail || !railSegs.length);
    rail.classList.toggle('hidden', !s.showRail);
    if (s.padTop != null) root.style.setProperty('--pad-top', s.padTop + 'px');
    if (s.padBottom != null) root.style.setProperty('--pad-bottom', s.padBottom + 'px');
    if (s.railTop != null) root.style.setProperty('--rail-top', s.railTop + 'px');
    if (s.railBottom != null) root.style.setProperty('--rail-bottom', s.railBottom + 'px');
    if (anchorBefore) {
      afterLayout(function () { restoreAnchor(anchorBefore); updateRail(); layoutTicks(); });
    }
  }
  function afterLayout(fn) {
    var go = function () { requestAnimationFrame(function () { requestAnimationFrame(fn); }); };
    if (document.fonts && document.fonts.ready) document.fonts.ready.then(go); else go();
  }

  // ------------------------------------------------------------------ load
  function typeset() {
    var html = article.innerHTML;
    if (!/\\\(|\\\[|\$\$|<math/.test(html)) return Promise.resolve();
    var wait = function () {
      if (window.MathJax && MathJax.typesetPromise && MathJax.startup && MathJax.startup.promise) {
        return MathJax.startup.promise.then(function () { return MathJax.typesetPromise([article]); });
      }
      return new Promise(function (res) { setTimeout(res, 60); }).then(wait);
    };
    var timeout = new Promise(function (res) { setTimeout(res, 8000); });
    return Promise.race([wait(), timeout]).catch(function () {});
  }

  function wrapTables() {
    article.querySelectorAll('table').forEach(function (t) {
      if (t.parentElement.classList.contains('table-wrap')) return;
      var w = document.createElement('div'); w.className = 'table-wrap';
      t.parentNode.insertBefore(w, t); w.appendChild(t);
    });
  }

  function load(msg) {
    loaded = false;
    userScrolled = false;
    window.READER_MODE = msg.mode || 'entry';
    // SEP's own MathJax config defines bold macros like \\bK, \\bS4; standard TeX commands
    // after \\b are lowercase (\\beta, \\bot), so capitalised ones are safe to expand.
    article.innerHTML = msg.html.replace(/\\b([A-Z][A-Za-z0-9]*)/g, '\\mathbf{$1}');
    wrapTables();
    readSet = {};
    (msg.read || []).forEach(function (id) { readSet[id] = true; });
    applySettings(msg.settings, false);
    typeset().then(function () {
      indexSections();
      indexBlocks();
      annotations = {};
      var results = [];
      (msg.annotations || []).forEach(function (a) { annotations[a.id] = a; results.push(anchor(a)); });
      buildRail();
      article.classList.toggle('no-rail', !msg.settings.showRail || !railSegs.length);
      afterLayout(function () {
        if (msg.jump) jump(msg.jump);
        else if (msg.resume) restoreAnchor(msg.resume);
        else window.scrollTo(0, 0);
        lastY = window.scrollY;
        loaded = true;
        updateRail();
        layoutTicks();
        post({ type: 'loaded', results: results, sections: sections.map(function (s) { return s.id; }) });
        sendProgress();
      });
    });
  }

  function jump(j) {
    if (j.annotationId) {
      var m = article.querySelector('mark[data-a="' + cssEsc(j.annotationId) + '"]');
      if (m) { scrollToEl(m, false); m.classList.add('flash'); setTimeout(function () { m.classList.remove('flash'); }, 1600); return; }
    }
    if (j.anchor) { var t = findAnchor(j.anchor); if (t) { scrollToEl(t, true); return; } }
    if (j.sectionId) { scrollToSection(j.sectionId); return; }
    if (j.block != null) restoreAnchor({ block: j.block, frac: j.frac || 0 });
  }

  function ttsBlocks(fromCurrent) {
    var start = fromCurrent ? currentAnchor().block : 0;
    var out = [];
    for (var i = start; i < blocks.length; i++) {
      var el = blocks[i];
      if (el.closest('details') && !el.closest('details').open) continue;
      var t = textOf(el).replace(/\s+/g, ' ').trim();
      if (t) out.push({ b: i, text: t });
    }
    return out;
  }
  function ttsAt(b) {
    article.querySelectorAll('.tts-cur').forEach(function (e) { e.classList.remove('tts-cur'); });
    if (b == null || b < 0) return;
    var el = blocks[b]; if (!el) return;
    el.classList.add('tts-cur');
    var r = el.getBoundingClientRect();
    if (r.top < padTop() || r.bottom > window.innerHeight - 80) scrollToEl(el, false);
  }

  // ------------------------------------------------------------------ API
  window.Reader = {
    receive: function (msg) {
      switch (msg.type) {
        case 'load': load(msg); break;
        case 'settings': applySettings(msg.settings, true); break;
        case 'addAnnotation': {
          var sel = window.getSelection(); if (sel) sel.removeAllRanges();
          selActive = false;
          annotations[msg.a.id] = msg.a;
          var res = anchor(msg.a);
          layoutTicks();
          post({ type: 'anchored', result: res });
          break;
        }
        case 'updateAnnotation':
          annotations[msg.a.id] = msg.a;
          article.querySelectorAll('mark[data-a="' + cssEsc(msg.a.id) + '"]').forEach(function (m) { styleMark(m, msg.a); });
          layoutTicks();
          break;
        case 'removeAnnotation':
          delete annotations[msg.id]; unwrap(msg.id); layoutTicks(); break;
        case 'jump': jump(msg); break;
        case 'restore': restoreAnchor(msg.anchor); break;
        case 'clearSelection': { var s2 = window.getSelection(); if (s2) s2.removeAllRanges(); selActive = false; break; }
        case 'setRead':
          if (msg.read) readSet[msg.id] = true; else delete readSet[msg.id];
          updateRail(); break;
        case 'ttsBlocks': post({ type: 'ttsBlocks', blocks: ttsBlocks(msg.fromCurrent !== false) }); break;
        case 'ttsAt': ttsAt(msg.block); break;
        case 'anchorNow': post({ type: 'progress', block: currentAnchor().block, frac: currentAnchor().frac, percent: percent(), sectionId: (sections[currentSectionIndex()] || {}).id || null }); break;
      }
    },
    // test hooks
    _state: function () { return { blocks: blocks.length, sections: sections.length, anchor: currentAnchor(), percent: percent(), marks: article.querySelectorAll('mark').length, rail: railSegs.length }; }
  };

  document.addEventListener('DOMContentLoaded', function () {
    article = document.getElementById('article');
    rail = document.getElementById('rail');
    window.addEventListener('scroll', onScroll, { passive: true });
    window.addEventListener('touchstart', function () { userScrolled = true; }, { passive: true });
    window.addEventListener('wheel', function () { userScrolled = true; }, { passive: true });
    document.addEventListener('selectionchange', onSelectionChange);
    document.addEventListener('click', onClick);
    document.addEventListener('toggle', function () { if (loaded) { updateRail(); layoutTicks(); } }, true);
    var resizeT;
    var keep = null;
    window.addEventListener('resize', function () {
      if (!loaded) return;
      if (!keep) keep = currentAnchor();
      clearTimeout(resizeT);
      resizeT = setTimeout(function () { restoreAnchor(keep); keep = null; updateRail(); layoutTicks(); }, 120);
    });
    post({ type: 'ready' });
  });
})();
