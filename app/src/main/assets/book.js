(function () {
  var N = window.Native, RC = window.RC;
  var root = document.documentElement;
  var W = 0, H = 0, pages = 1, page = 0, frac = RC.frac || 0;
  var styleEl, layoutEl, alt = null, touched = false, altTimer = 0, resizeTimer = 0;
  var mode = RC.mode; // pages | vpages | scroll
  var vertical = mode === 'vpages';
  var L0 = null, L1 = null; // page layers: L0 is the live body, L1 a clone used while turning
  var drag = null, animating = false;
  var K = 520, C = 2 * Math.sqrt(520);

  function el(tag, id) { var e = document.createElement(tag); e.id = id; (document.head || root).appendChild(e); return e; }
  function mk(tag, id, cls) { var e = document.createElement(tag); if (id) e.id = id; if (cls) e.className = cls; return e; }
  function vMargin() { return Math.max(RC.vm, 44); }
  function hfMargin() { return Math.max(RC.hm, 20); }

  function layout() {
    W = innerWidth; H = innerHeight;
    var M = RC.hm, T = mode === 'scroll' ? RC.vm : vMargin();
    styleEl.textContent = RC.css;
    if (mode === 'scroll') {
      layoutEl.textContent = 'html{overflow-x:hidden !important}body{margin:0 !important;padding:' + T + 'px ' + M + 'px !important;max-width:none !important;width:auto !important;height:auto !important}' +
        'section.rd{display:block}section.rd+section.rd{border-top:1px solid rgba(128,128,128,.35);margin-top:48px;padding-top:48px}' +
        '.rd-hf{position:fixed;left:0;width:100%;z-index:9;pointer-events:none;font:500 12px/16px sans-serif;letter-spacing:.2px;color:' + RC.fg + ';background:' + RC.bg + '}' +
        '.rd-hf.t{top:0;padding:14px ' + hfMargin() + 'px 12px;text-align:center;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;box-sizing:border-box}' +
        '.rd-hf.b{bottom:0;padding:12px ' + hfMargin() + 'px 14px;text-align:right;box-sizing:border-box}';
    } else {
      var hm = hfMargin();
      layoutEl.textContent = 'html{position:relative !important;width:' + W + 'px !important;height:' + H + 'px !important;overflow:hidden !important;--ph:' + (H - 2 * T) + 'px}' +
        'body{position:absolute !important;left:0;top:0;margin:0 !important;padding:' + T + 'px ' + M + 'px !important;box-sizing:border-box !important;width:' + W + 'px !important;height:' + H + 'px !important;' +
        'max-width:none !important;overflow:hidden !important;column-width:' + (W - 2 * M) + 'px !important;column-gap:' + (2 * M) + 'px !important;column-fill:auto !important;will-change:transform}' +
        '.rd-hf{position:absolute;left:0;top:0;width:' + W + 'px;height:' + H + 'px;pointer-events:none;font:500 12px/16px sans-serif;letter-spacing:.2px;color:' + RC.fg + ';will-change:transform}' +
        '.rd-hf>div{position:absolute;left:' + hm + 'px;right:' + hm + 'px;opacity:.6}' +
        '.rd-hf .h{top:14px;text-align:center;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}' +
        '.rd-hf .f{bottom:14px;display:flex;justify-content:space-between}';
    }
  }

  function makeLayers() {
    if (L0) return;
    var hf0 = mk('div', 'rd-hf0', 'rd-hf'), hf1 = mk('div', 'rd-hf1', 'rd-hf');
    hf0.innerHTML = hf1.innerHTML = '<div class="h"></div><div class="f"><span class="a"></span><span class="b"></span></div>';
    root.appendChild(hf0); root.appendChild(hf1);
    hf1.style.visibility = 'hidden';
    L0 = { el: document.body, hf: hf0 };
    L1 = { el: null, hf: hf1 };
    z(L0, 2);
  }

  function z(L, n) { if (L.el) L.el.style.zIndex = n * 2; L.hf.style.zIndex = n * 2 + 1; }

  function tr(L, v) {
    var s = vertical ? 'translate3d(0,' + v + 'px,0)' : 'translate3d(' + v + 'px,0,0)';
    if (L.el) L.el.style.transform = s;
    L.hf.style.transform = s;
  }

  // Book-wide page numbers. Per-chapter page counts are measured exactly in the background and cached per layout; until all are known the total is estimated from this chapter's share of the book.
  var cnt = [], cntSig = '', measTimer = 0, measGen = 0;
  function hash(str) { var h = 0; for (var i = 0; i < str.length; i++) h = (h * 31 + str.charCodeAt(i)) | 0; return h; }
  function sig() { return [W, H, RC.hm, vMargin(), mode, hash(RC.css || '')].join('_'); }
  function known() { if (!RC.spine || !RC.spine.length) return false; for (var i = 0; i < RC.spine.length; i++) if (!(cnt[i] > 0)) return false; return true; }
  function gt() {
    if (known()) { var t = 0; for (var i = 0; i < cnt.length; i++) t += cnt[i]; return t; }
    var w = RC.ows || 0; return w > 0 ? Math.max(pages, Math.round(pages / w)) : pages;
  }
  function gp(p) {
    var t = gt();
    if (known()) { var o = 0; for (var i = 0; i < RC.ch; i++) o += cnt[i]; return o + p + 1; }
    return Math.min(t, Math.round((RC.ow0 || 0) * t) + p + 1);
  }
  function loadCounts() {
    var sg = sig();
    if (sg === cntSig) return;
    cntSig = sg; cnt = []; measGen++;
    try { var a = JSON.parse(N.counts(sg) || '[]'); if (a.length === (RC.spine || []).length) cnt = a; } catch (e) { cnt = []; }
  }
  function relabel() { if (L0 && !drag) { label(L0, page); N.pos(RC.ch, frac, gp(page), gt()); } }

  function measureNext(gen) {
    if (gen !== measGen || mode === 'scroll') return;
    if (drag || animating || active) { measTimer = setTimeout(function () { measureNext(gen); }, 300); return; }
    var i = -1;
    for (var k = 0; k < RC.spine.length; k++) if (!(cnt[k] > 0)) { i = k; break; }
    if (i < 0) { N.putCounts(cntSig, JSON.stringify(cnt)); relabel(); return; }
    fetchSection(i).then(function (sec) {
      if (gen !== measGen) return;
      var m = document.createElement('body');
      m.id = 'rd-meas'; m.setAttribute('aria-hidden', 'true');
      m.style.cssText = 'visibility:hidden;pointer-events:none;z-index:-5';
      m.appendChild(sec);
      root.appendChild(m);
      var imgs = Array.prototype.filter.call(m.querySelectorAll('img'), function (im) { return !im.complete; });
      var wait = imgs.length ? new Promise(function (r) { var n = imgs.length; imgs.forEach(function (im) { var f = function () { if (--n <= 0) r(); }; im.addEventListener('load', f); im.addEventListener('error', f); }); setTimeout(r, 600); }) : Promise.resolve();
      wait.then(function () { return new Promise(function (r) { setTimeout(r, 30); }); }).then(function () {
        var n = Math.max(1, Math.round(m.scrollWidth / W));
        m.remove();
        if (gen !== measGen) return;
        cnt[i] = n;
        measTimer = setTimeout(function () { measureNext(gen); }, 20);
      });
    }).catch(function () { cnt[i] = 1; measTimer = setTimeout(function () { measureNext(gen); }, 20); });
  }
  function scheduleMeasure() {
    clearTimeout(measTimer);
    if (mode === 'scroll' || known()) return;
    var gen = measGen;
    measTimer = setTimeout(function () { measureNext(gen); }, 700);
  }

  function label(L, p) {
    var h = L.hf.children[0], f = L.hf.children[1];
    h.textContent = RC.title || '';
    f.children[0].textContent = gp(p) + ' / ' + gt();
    var o = (RC.ow0 || 0) + (RC.ows || 0) * Math.min(1, (p + 1) / pages);
    f.children[1].textContent = Math.round(o * 100) + '%';
  }

  function show(p) {
    L0.el.scrollLeft = p * W;
    tr(L0, 0);
    label(L0, p);
  }

  function measure() {
    if (mode === 'scroll') return;
    makeLayers();
    var b = document.body;
    pages = Math.max(1, Math.round(b.scrollWidth / W));
    loadCounts();
    cnt[RC.ch] = pages;
    page = Math.min(pages - 1, Math.max(0, Math.floor(frac * pages + 1e-6)));
    show(page);
    scheduleAlt();
    scheduleMeasure();
  }

  function dropAlt() {
    clearTimeout(altTimer);
    if (alt) { alt.remove(); alt = null; if (L1) L1.el = null; }
  }

  // The clone is rebuilt off the hot path, once the layout has been stable for a moment.
  function scheduleAlt() {
    clearTimeout(altTimer);
    if (mode === 'scroll' || alt) return;
    altTimer = setTimeout(buildAlt, 450);
  }

  function buildAlt() {
    if (alt || mode === 'scroll' || !L0) return;
    makeAlt(document.body.innerHTML, document.body.className);
  }
  function makeAlt(html, cls) {
    alt = document.createElement('body');
    alt.id = 'rd-alt';
    if (cls) alt.className = cls;
    alt.innerHTML = html;
    alt.setAttribute('aria-hidden', 'true');
    alt.style.pointerEvents = 'none';
    alt.style.visibility = 'hidden';
    root.insertBefore(alt, L1.hf);
    L1.el = alt;
  }

  function report() {
    if (mode === 'scroll') return;
    frac = pages > 1 ? page / pages : 0;
    N.pos(RC.ch, frac, gp(page), gt());
  }

  function reset(d) {
    if (!d) return;
    if (d.edge) dropAlt();
    tr(L0, 0);
    if (L1.el) { L1.el.style.visibility = 'hidden'; L1.el.style.boxShadow = 'none'; }
    L1.hf.style.visibility = 'hidden';
    L0.el.style.boxShadow = 'none';
    z(L0, 2);
  }

  // Sets up a card turn: dir > 0 slides the current page away over the next one; dir < 0 slides the previous page in over the current one.
  function begin(dir) {
    buildAlt();
    var np = page + dir, S = vertical ? H : W;
    L1.el.scrollLeft = np * W;
    label(L1, np);
    L1.el.style.visibility = 'visible'; L1.hf.style.visibility = 'visible';
    var card = dir > 0 ? L0 : L1, base = dir > 0 ? L1 : L0;
    tr(base, 0);
    z(base, 1); z(card, 3);
        card.el.style.boxShadow = '0 0 28px rgba(0,0,0,.45), 0 0 2px rgba(0,0,0,.5)';
    drag = { dir: dir, np: np, card: card, base: base, t: 0, shown: page };
    setT(0);
    N.drag(1, gp(page), gt());
  }

  function setT(t) {
    t = Math.max(0, Math.min(1, t));
    var S = vertical ? H : W;
    drag.t = t;
    tr(drag.card, drag.dir > 0 ? -t * S : -(1 - t) * S);
    var n = t > 0.5 ? drag.np : page;
    if (n !== drag.shown) { drag.shown = n; N.drag(1, gp(n), gt()); }
  }

  var anim = null;
  // Jumps a running animation to its end so the next swipe or tap isn't blocked by it.
  function finishAnim() {
    var a = anim;
    if (!a) return;
    anim = null; a.dead = true;
    a.step(a.target); animating = false; a.done();
  }
  function spring(from, vel, target, step, done) {
    finishAnim();
    var x = from, v = vel, last = performance.now();
    var me = { target: target, step: step, done: done, dead: false };
    anim = me;
    animating = true;
    function f(now) {
      if (me.dead) return;
      var dt = Math.min(0.032, Math.max(0.001, (now - last) / 1000)); last = now;
      v += (-K * (x - target) - C * v) * dt;
      x += v * dt;
      if (Math.abs(x - target) < 0.002 && Math.abs(v) < 0.02) { anim = null; step(target); animating = false; done(); return; }
      step(x);
      requestAnimationFrame(f);
    }
    requestAnimationFrame(f);
  }

  function settleTurn(commit) {
    var d = drag;
    drag = null;
    if (d.edge) {
      if (commit) swapIn(d.edge.ch, d.edge.sec, d.dir); else reset(d);
      return;
    }
    if (commit) { page = d.np; show(page); }
    reset(d);
    N.drag(0, gp(page), gt());
    if (commit) report();
  }

  function animateTo(commit, vel) {
    var d = drag;
    spring(d.t, vel, commit ? 1 : 0, setT, function () { settleTurn(commit); });
  }

  // Programmatic page turns (taps)
  function turn(dir) {
    finishAnim();
    if (drag) return;
    var np = page + dir;
    if (np < 0 || np >= pages) {
      if (!hasChapter(dir)) return;
      var nb = neighbour(RC.ch + dir);
      if (nb.sec) { beginEdge(dir, nb.sec); animateTo(true, 1.2); return; }
      var S = vertical ? H : W;
      z(L0, 3); L0.el.style.boxShadow = '0 0 28px rgba(0,0,0,.45), 0 0 2px rgba(0,0,0,.5)';
      spring(0, 1.2, 1, function (v) { tr(L0, -dir * v * S); }, function () { crossTo(dir); });
      return;
    }
    begin(dir);
    animateTo(true, 1.2);
  }

  // Touch handling for the paged modes
  var sx, sy, st, dx, dy, axis, active, samples = [], edgeDrag = null;
  function hasChapter(dir) { var c = RC.ch + dir; return !!RC.spine && c >= 0 && c < RC.spine.length; }
  function onStart(e) {
    touched = true;
    if (mode === 'scroll' || e.touches.length > 1) { active = false; return; }
    finishAnim();
    var t = e.touches[0];
    sx = t.clientX; sy = t.clientY; st = Date.now(); dx = dy = 0; axis = null; active = true; samples = [];
  }
  function onMove(e) {
    if (!active) return;
    var t = e.touches[0];
    dx = t.clientX - sx; dy = t.clientY - sy;
    if (!axis && Math.max(Math.abs(dx), Math.abs(dy)) > 10) {
      axis = (!vertical) === (Math.abs(dx) > Math.abs(dy)) ? 'ok' : 'bad';
      if (axis === 'bad') { active = false; return; }
    }
    if (axis !== 'ok') return;
    e.preventDefault();
    var d = vertical ? dy : dx, S = vertical ? H : W;
    var dir = d < 0 ? 1 : -1, np = page + dir;
    if (drag && drag.dir !== dir) { var old = drag; drag = null; reset(old); }
    if ((np < 0 || np >= pages) && !(drag && drag.edge)) {
      if (drag) { var o2 = drag; drag = null; reset(o2); }
      if (!hasChapter(dir)) { tr(L0, d * 0.22); samples = []; return; }
      var nb = neighbour(RC.ch + dir);
      if (nb.sec) {
        if (edgeDrag) { edgeDrag = null; tr(L0, 0); L0.el.style.boxShadow = 'none'; z(L0, 2); }
        beginEdge(dir, nb.sec); samples = [];
      } else {
        // Last/first page of a chapter: slide the page away just like a normal turn; the neighbouring chapter loads on release.
        if (!edgeDrag || edgeDrag.dir !== dir) { edgeDrag = { dir: dir }; z(L0, 3); L0.el.style.boxShadow = '0 0 28px rgba(0,0,0,.45), 0 0 2px rgba(0,0,0,.5)'; samples = []; }
        var et = Math.min(1, Math.abs(d) / S);
        tr(L0, -dir * et * S);
        var en = performance.now();
        samples.push([en, et]);
        while (samples.length > 2 && en - samples[0][0] > 90) samples.shift();
        return;
      }
    }
    if (edgeDrag) { edgeDrag = null; tr(L0, 0); L0.el.style.boxShadow = 'none'; z(L0, 2); }
    if (!drag) { begin(dir); samples = []; }
    var tt = Math.abs(d) / S;
    setT(tt);
    var now = performance.now();
    samples.push([now, drag.t]);
    while (samples.length > 2 && now - samples[0][0] > 90) samples.shift();
  }
  function onEnd(e) {
    if (!active) return;
    active = false;
    var dt = Date.now() - st;
    if (!axis) {
      if (dt < 400 && Math.abs(dx) < 10 && Math.abs(dy) < 10) tap(sx, sy);
      return;
    }
    var d = vertical ? dy : dx, S = vertical ? H : W;
    var dir = d < 0 ? 1 : -1, np = page + dir;
    var vt = 0;
    if (samples.length > 1) {
      var a = samples[0], b = samples[samples.length - 1];
      vt = (b[1] - a[1]) / Math.max(0.016, (b[0] - a[0]) / 1000);
    }
    if (edgeDrag) {
      var ed = edgeDrag; edgeDrag = null;
      var et0 = Math.min(1, Math.abs(d) / S), go = vt > 0.6 || (et0 > 0.33 && vt > -0.6);
      spring(et0, vt, go ? 1 : 0, function (v) { tr(L0, -ed.dir * v * S); }, function () {
        if (go) crossTo(ed.dir); else { L0.el.style.boxShadow = 'none'; z(L0, 2); }
      });
      return;
    }
    if (!drag) {
      // Book start/end: spring back from the resisted position.
      spring(d * 0.22, 0, 0, function (v) { tr(L0, v); }, function () {});
      return;
    }
    var commit = vt > 0.6 || (drag.t > 0.33 && vt > -0.6);
    animateTo(commit, vt);
  }
  function onCancel() { if (active && axis === 'ok' && drag) { animateTo(false, 0); } active = false; }

  function link(target) {
    var a = target && target.closest ? target.closest('a[href]') : null;
    if (!a) return false;
    var href = a.href;
    if (href) N.link(href);
    return true;
  }

  function tap(x, y) {
    if (link(document.elementFromPoint(x, y))) return;
    var zone = 'c';
    if (mode === 'pages') zone = x < W * 0.28 ? 'p' : x > W * 0.72 ? 'n' : 'c';
    else if (mode === 'vpages') zone = y < H * 0.25 ? 'p' : y > H * 0.75 ? 'n' : 'c';
    if (zone === 'p') turn(-1); else if (zone === 'n') turn(1); else N.tap();
  }

  // ---- continuous scroll ----
  var secs = [];
  var loadingNext = false, loadingPrev = false;

  function wrapFirst() {
    var s = document.createElement('section');
    s.className = 'rd'; s.setAttribute('data-ch', RC.ch);
    while (document.body.firstChild) s.appendChild(document.body.firstChild);
    document.body.appendChild(s);
    secs = [s];
  }

  // Neighbouring chapters are fetched ahead of time so crossing a chapter boundary swaps content in place instead of loading a new page.
  var nbr = {};
  function neighbour(i) {
    var e = nbr[i];
    if (!e) {
      e = nbr[i] = { sec: null, p: null };
      e.p = fetchSection(i).then(function (x) { e.sec = x; return x; });
      e.p.catch(function () { if (nbr[i] === e) delete nbr[i]; });
    }
    return e;
  }
  function prefetch() {
    if (mode === 'scroll' || !RC.spine) return;
    for (var k in nbr) if (Math.abs(k - RC.ch) > 1) delete nbr[k];
    if (hasChapter(1)) neighbour(RC.ch + 1);
    if (hasChapter(-1)) neighbour(RC.ch - 1);
  }
  function chLabel(L, ch, p, n) {
    var h = L.hf.children[0], f = L.hf.children[1], t = gt(), pg;
    h.textContent = (RC.titles && RC.titles[ch]) || '';
    if (known()) { pg = p + 1; for (var i = 0; i < ch; i++) pg += cnt[i]; }
    else pg = Math.min(t, Math.round(((RC.offs && RC.offs[ch]) || 0) * t) + p + 1);
    f.children[0].textContent = pg + ' / ' + t;
    var o = ((RC.offs && RC.offs[ch]) || 0) + ((RC.spans && RC.spans[ch]) || 0) * Math.min(1, (p + 1) / n);
    f.children[1].textContent = Math.round(o * 100) + '%';
  }
  // Card turn across a chapter boundary: the neighbouring chapter's first (or last) page is the page underneath (or sliding in).
  function beginEdge(dir, sec) {
    dropAlt();
    makeAlt(sec.innerHTML, sec.getAttribute('data-bc'));
    var n = Math.max(1, Math.round(alt.scrollWidth / W)), tp = dir > 0 ? 0 : n - 1;
    alt.scrollLeft = tp * W;
    chLabel(L1, RC.ch + dir, tp, n);
    alt.style.visibility = 'visible'; L1.hf.style.visibility = 'visible';
    var card = dir > 0 ? L0 : L1, base = dir > 0 ? L1 : L0;
    tr(base, 0);
    z(base, 1); z(card, 3);
    card.el.style.boxShadow = '0 0 28px rgba(0,0,0,.45), 0 0 2px rgba(0,0,0,.5)';
    drag = { dir: dir, np: page, card: card, base: base, t: 0, shown: page, edge: { ch: RC.ch + dir, sec: sec } };
    setT(0);
  }
  function crossTo(dir) {
    var ch = RC.ch + dir, nb = neighbour(ch);
    nb.p.then(function (sec) { swapIn(ch, sec, dir); }, function () { N.edge(dir); });
  }
  function swapIn(ch, sec, dir) {
    var b = document.body, old = document.createElement('section');
    old.innerHTML = b.innerHTML; old.setAttribute('data-bc', b.getAttribute('class') || '');
    nbr[RC.ch] = { sec: old, p: Promise.resolve(old) };
    b.innerHTML = sec.innerHTML;
    b.className = sec.getAttribute('data-bc') || '';
    RC.ch = ch;
    if (RC.titles) RC.title = RC.titles[ch];
    if (RC.offs) RC.ow0 = RC.offs[ch];
    if (RC.spans) RC.ows = RC.spans[ch];
    RC.frag = null; RC.fragDone = RC.endDone = true;
    dropAlt();
    tr(L0, 0); L0.el.style.boxShadow = 'none'; z(L0, 2);
    L1.hf.style.visibility = 'hidden';
    var n = Math.max(1, Math.round(b.scrollWidth / W));
    frac = dir > 0 ? 0 : (n - 1) / n;
    measure();
    report();
    N.drag(0, gp(page), gt());
    prefetch();
    Array.prototype.forEach.call(b.querySelectorAll('img'), function (im) {
      if (!im.complete) im.addEventListener('load', function () { if (RC.ch === ch && !drag && !animating) { dropAlt(); measure(); } });
    });
  }

  function fetchSection(i) {
    var url = RC.spine[i];
    return fetch(url + '?raw=1').then(function (r) { return r.text(); }).then(function (txt) {
      var doc = new DOMParser().parseFromString(txt, 'application/xhtml+xml');
      if (doc.getElementsByTagName('parsererror').length) doc = new DOMParser().parseFromString(txt, 'text/html');
      var s = document.createElement('section');
      s.className = 'rd'; s.setAttribute('data-ch', i);
      s.setAttribute('data-bc', (doc.body && doc.body.getAttribute('class')) || '');
      var kids = doc.body ? Array.prototype.slice.call(doc.body.childNodes) : [];
      kids.forEach(function (k) { s.appendChild(document.importNode(k, true)); });
      var abs = function (e, attr) { var v = e.getAttribute(attr); if (v && !/^[a-z]+:/i.test(v)) e.setAttribute(attr, new URL(v, url).href); };
      s.querySelectorAll('[src]').forEach(function (e) { abs(e, 'src'); });
      s.querySelectorAll('[href]').forEach(function (e) { abs(e, 'href'); });
      s.querySelectorAll('image').forEach(function (e) { abs(e, 'xlink:href'); });
      doc.querySelectorAll('link[rel~=stylesheet]').forEach(function (l) {
        var h = new URL(l.getAttribute('href'), url).href;
        if (!document.querySelector('link[href="' + h + '"]')) { var n = document.createElement('link'); n.rel = 'stylesheet'; n.href = h; document.head.appendChild(n); }
      });
      return s;
    });
  }

  function more() {
    if (mode !== 'scroll') return;
    var y = window.scrollY, h = root.scrollHeight;
    var last = secs[secs.length - 1], first = secs[0];
    var lastCh = +last.getAttribute('data-ch'), firstCh = +first.getAttribute('data-ch');
    if (!loadingNext && lastCh < RC.spine.length - 1 && y + innerHeight * 3 > h) {
      loadingNext = true;
      fetchSection(lastCh + 1).then(function (s) { document.body.appendChild(s); secs.push(s); loadingNext = false; }).catch(function () { loadingNext = false; });
    }
    if (!loadingPrev && firstCh > 0 && y < innerHeight * 2) {
      loadingPrev = true;
      fetchSection(firstCh - 1).then(function (s) {
        var before = root.scrollHeight, top = window.scrollY;
        document.body.insertBefore(s, first); secs.unshift(s);
        window.scrollTo(0, top + (root.scrollHeight - before));
        loadingPrev = false;
      }).catch(function () { loadingPrev = false; });
    }
  }

  var sh = null, sf = null;
  function scrollLabel(ch, f) {
    if (!sh) return;
    sh.textContent = (RC.titles && RC.titles[ch]) || RC.title || '';
    var o = ((RC.offs && RC.offs[ch]) || 0) + ((RC.spans && RC.spans[ch]) || 0) * f;
    sf.textContent = Math.round(Math.min(1, o) * 100) + '%';
  }

  var rafPending = false, lastReport = 0;
  function onScroll() {
    if (rafPending) return;
    rafPending = true;
    requestAnimationFrame(function () {
      rafPending = false;
      var y = window.scrollY + 2;
      for (var i = 0; i < secs.length; i++) {
        var s = secs[i], top = s.offsetTop;
        if (y >= top && y < top + s.offsetHeight + 48) {
          var ch = +s.getAttribute('data-ch');
          var f = Math.min(1, Math.max(0, (y - top) / Math.max(1, s.offsetHeight)));
          RC.ch = ch; frac = f;
          scrollLabel(ch, f);
          N.pos(ch, f, 0, 0);
          break;
        }
      }
      more();
    });
  }

  function scrollToFrac() {
    var s = secs[0];
    if (RC.frag) { var t = document.getElementById(RC.frag); if (t) { window.scrollTo(0, t.getBoundingClientRect().top + window.scrollY - RC.vm); return; } }
    window.scrollTo(0, s.offsetTop + frac * s.offsetHeight);
  }

  function start() {
    styleEl = el('style', 'rd-style'); layoutEl = el('style', 'rd-layout');
    layout();
    if (mode === 'scroll') {
      wrapFirst();
      sh = mk('div', 'rd-sh', 'rd-hf t'); sf = mk('div', 'rd-sf', 'rd-hf b');
      root.appendChild(sh); root.appendChild(sf);
      scrollLabel(RC.ch, frac);
      document.addEventListener('scroll', onScroll, { passive: true });
      document.addEventListener('click', function (e) {
        if (link(e.target)) { e.preventDefault(); return; }
        N.tap();
      });
      document.addEventListener('touchstart', function () { touched = true; }, { passive: true });
    } else {
      document.addEventListener('touchstart', onStart, { passive: true });
      document.addEventListener('touchmove', onMove, { passive: false });
      document.addEventListener('touchend', onEnd, { passive: true });
      document.addEventListener('touchcancel', onCancel, { passive: true });
      document.addEventListener('click', function (e) { e.preventDefault(); }, true);
    }
    settle();
    reveal();
    setTimeout(prefetch, 400);
    // Late layout changes (fonts, images) move content; re-anchor until the user interacts.
    var again = function () { if (!touched) settle(); };
    if (document.fonts && document.fonts.ready) document.fonts.ready.then(again);
    window.addEventListener('resize', function () {
      clearTimeout(resizeTimer);
      resizeTimer = setTimeout(function () { if (innerWidth !== W || innerHeight !== H) { layout(); if (mode !== 'scroll') { RC.frag = null; settle(); } } }, 60);
    });
    window.addEventListener('load', function () { again(); setTimeout(again, 250); setTimeout(again, 900); });
    Array.prototype.forEach.call(document.images, function (im) { if (!im.complete) im.addEventListener('load', again); });
  }

  function settle() {
    if (mode === 'scroll') { scrollToFrac(); more(); return; }
    dropAlt();
    if (RC.frag && !RC.fragDone) {
      var t = document.getElementById(RC.frag);
      if (t) {
        var b = document.body;
        var x = t.getBoundingClientRect().left - b.getBoundingClientRect().left + b.scrollLeft;
        measure0();
        frac = Math.max(0, Math.floor(x / W)) / pages;
        RC.fragDone = true;
      }
    }
    if (RC.end && !RC.endDone) { measure0(); frac = (pages - 1) / pages; RC.endDone = true; }
    measure();
    if (mode !== 'scroll') report();
  }
  function measure0() { pages = Math.max(1, Math.round(document.body.scrollWidth / W)); }

  var revealed = false;
  function reveal() {
    if (revealed) return; revealed = true;
    root.style.transition = 'opacity .12s'; root.style.opacity = 1;
    N.ready();
  }

  window.RD = {
    // Re-style after a settings change, keeping the reading position.
    apply: function (cfg) {
      var keepCh = RC.ch;
      for (var k in cfg) RC[k] = cfg[k];
      RC.ch = keepCh; RC.frag = null; RC.fragDone = true; RC.endDone = true;
      layout();
      if (mode === 'scroll') {
        var s = secs.filter(function (x) { return +x.getAttribute('data-ch') === keepCh; })[0] || secs[0];
        var f = frac;
        window.scrollTo(0, s.offsetTop + f * s.offsetHeight);
      } else { settle(); }
    },
    seek: function (f) {
      frac = f;
      if (mode === 'scroll') { var s = secs.filter(function (x) { return +x.getAttribute('data-ch') === RC.ch; })[0] || secs[0]; window.scrollTo(0, s.offsetTop + f * s.offsetHeight); }
      else { measure(); report(); }
    },
    next: function () { turn(1); },
    prev: function () { turn(-1); }
  };

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start); else start();
})();
