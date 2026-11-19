/*
 * Pure text anchoring (W3C Web Annotation style): a text-quote selector
 * (quote + prefix/suffix context) backed by a text-position selector.
 * No DOM here, so it runs under `node --test` too.
 */
(function (root) {
  'use strict';
  var CONTEXT = 32;

  function describe(text, start, end) {
    return {
      quote: text.slice(start, end),
      prefix: text.slice(Math.max(0, start - CONTEXT), start),
      suffix: text.slice(end, end + CONTEXT),
      start: start,
      end: end
    };
  }

  // Length of the common suffix of a and b (how well the text before a match agrees with prefix).
  function commonSuffix(a, b) {
    var n = 0;
    while (n < a.length && n < b.length && a[a.length - 1 - n] === b[b.length - 1 - n]) n++;
    return n;
  }
  function commonPrefix(a, b) {
    var n = 0;
    while (n < a.length && n < b.length && a[n] === b[n]) n++;
    return n;
  }

  // Collapses runs of whitespace; returns the normalised text and a map from
  // normalised index to original index.
  function normalise(text) {
    var out = '', map = [], prevSpace = false;
    for (var i = 0; i < text.length; i++) {
      var c = text[i];
      var space = /\s/.test(c);
      if (space) {
        if (prevSpace) continue;
        out += ' '; map.push(i); prevSpace = true;
      } else {
        out += c; map.push(i); prevSpace = false;
      }
    }
    map.push(text.length);
    return { text: out, map: map };
  }

  function bestOf(text, quote, sel, positions) {
    var best = null, bestScore = -Infinity;
    for (var k = 0; k < positions.length; k++) {
      var p = positions[k];
      var pre = commonSuffix(text.slice(Math.max(0, p - CONTEXT), p), sel.prefix || '');
      var suf = commonPrefix(text.slice(p + quote.length, p + quote.length + CONTEXT), sel.suffix || '');
      var dist = Math.abs(p - (sel.start || 0));
      var score = (pre + suf) * 4 - Math.min(dist, 100000) / 1000;
      if (score > bestScore) { bestScore = score; best = p; }
    }
    return best;
  }

  function occurrences(text, q) {
    var out = [], i = text.indexOf(q);
    while (i !== -1 && out.length < 500) { out.push(i); i = text.indexOf(q, i + 1); }
    return out;
  }

  /** Returns {start, end} in `text` for the selector, or null if it can't be found. */
  function locate(text, sel) {
    var quote = sel.quote || '';
    if (!quote) return null;
    // 1. Position selector still valid.
    if (text.slice(sel.start, sel.end) === quote) {
      var all = occurrences(text, quote);
      if (all.length === 1) return { start: sel.start, end: sel.end };
      var b0 = bestOf(text, quote, sel, all);
      return { start: b0, end: b0 + quote.length };
    }
    // 2. Exact quote elsewhere, disambiguated by context and distance.
    var occ = occurrences(text, quote);
    if (occ.length) {
      var b = bestOf(text, quote, sel, occ);
      return { start: b, end: b + quote.length };
    }
    // 3. Whitespace-insensitive match.
    var nt = normalise(text), nq = normalise(quote).text.trim();
    if (nq.length >= 3) {
      var nocc = occurrences(nt.text, nq);
      if (nocc.length) {
        var approx = { prefix: normalise(sel.prefix || '').text, suffix: normalise(sel.suffix || '').text, start: 0 };
        // translate original start into normalised coordinates for the distance term
        for (var j = 0; j < nt.map.length; j++) { if (nt.map[j] >= (sel.start || 0)) { approx.start = j; break; } }
        var nb = bestOf(nt.text, nq, approx, nocc);
        return { start: nt.map[nb], end: nt.map[nb + nq.length - 1] + 1 };
      }
    }
    return null;
  }

  var api = { describe: describe, locate: locate, normalise: normalise, CONTEXT: CONTEXT };
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  else root.AnchorCore = api;
})(this);
