(function () {
  var root = document.getElementById('root');
  var html = document.documentElement;
  var shown = [], theme = '', scripts = {}, diagrams = {}, ids = 0, last = 0, queued = false;

  // Libraries are large, so each is loaded only when a reply first needs it.
  function load(src) {
    return scripts[src] || (scripts[src] = new Promise(function (ok, fail) {
      var s = document.createElement('script');
      s.src = src; s.onload = ok; s.onerror = fail;
      document.head.appendChild(s);
    }));
  }

  // Search in chat. Skips what searchSegments() in the app skips, so both count the same matches.
  var query = { find: '', current: -1, seq: 0 }, answered = 0;
  var SKIP = '.math, .head, .diagram, .chat-btn, .meter, .om, svg';
  var BLOCKS = 'p, li, td, th, pre, h1, h2, h3, h4, h5, h6, div, blockquote';

  function fold(text) {
    return Array.from(text, function (c) { var low = c.toLowerCase(); return low.length === c.length ? low : c; }).join('');
  }

  function matches() {
    var needle = fold(query.find), out = [];
    if (!needle.trim()) return out;
    var walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
    var parts = [], text = '', block = null, node;
    function flush() {
      var hay = fold(text), part = 0;
      for (var at = hay.indexOf(needle); at >= 0; at = hay.indexOf(needle, at + needle.length)) {
        var end = at + needle.length;
        while (part + 1 < parts.length && parts[part + 1].start <= at) part++;
        var last = part;
        while (last + 1 < parts.length && parts[last + 1].start < end) last++;
        var range = document.createRange();
        range.setStart(parts[part].node, at - parts[part].start);
        range.setEnd(parts[last].node, end - parts[last].start);
        out.push(range);
      }
      parts = []; text = '';
    }
    while ((node = walker.nextNode())) {
      if (node.parentElement.closest(SKIP)) continue;
      var parent = node.parentElement.closest(BLOCKS);
      if (parent !== block) flush();
      block = parent;
      parts.push({ node: node, start: text.length });
      text += node.data;
    }
    flush();
    return out;
  }

  function search() {
    var ranges = matches(), active = ranges[query.current];
    if (window.Highlight && window.CSS && CSS.highlights) {
      CSS.highlights.clear();
      if (ranges.length) CSS.highlights.set('find', new Highlight(...ranges));
      if (active) {
        var current = new Highlight(active);
        current.priority = 1;
        CSS.highlights.set('find-current', current);
      }
    }
    if (!active || !query.seq || query.seq === answered) return;
    answered = query.seq;
    var wide = active.startContainer.parentElement.closest('pre, .table');
    if (wide) wide.scrollLeft += active.getBoundingClientRect().left - wide.getBoundingClientRect().left - wide.clientWidth / 2;
    Bridge.found(query.seq, active.getBoundingClientRect().top);
  }

  function report() {
    // Drawing maths, code colours and diagrams replaces text, so highlights are set again.
    if (query.find) search();
    var h = Math.ceil(root.getBoundingClientRect().height);
    if (h !== last) { last = h; Bridge.height(h); }
  }

  function each(el, selector, fn) { Array.prototype.forEach.call(el.querySelectorAll(selector), fn); }

  function math(el) {
    var tex = el.textContent.replace(/\\(begin|end)\{(multline|eqnarray)(\*?)\}/g, function (all, edge, env, star) {
      return '\\' + edge + '{' + (env === 'multline' ? 'gather' : 'align') + star + '}';
    });
    load('../katex/katex.min.js').then(function () {
      katex.render(tex, el, { displayMode: el.classList.contains('display'), throwOnError: false, strict: 'ignore', trust: false, maxExpand: 1000 });
      report();
    });
  }

  function highlight(card) {
    var lang = card.getAttribute('data-lang');
    if (!lang) return;
    var code = card.querySelector('code');
    load('../highlight/highlight.all.min.js').then(function () {
      var known = hljs.getLanguage(lang);
      if (!known || code.textContent.length > 100000) return;
      card.querySelector('.head span').textContent = known.name || lang;
      code.innerHTML = hljs.highlight(code.textContent, { language: lang, ignoreIllegals: true }).value;
      report();
    });
  }

  function diagram(card, cfg) {
    var source = card.getAttribute('data-source');
    var area = card.querySelector('.canvas-area');
    if (diagrams[source]) { area.innerHTML = diagrams[source]; return; }
    function failed() {
      area.innerHTML = '';
      // Nothing to enlarge: drop the expand button and stop the box from opening the full-screen view.
      var expand = card.querySelector('.expand');
      if (expand) expand.remove();
      area.className = 'failed';
      var note = document.createElement('div'), pre = document.createElement('pre');
      note.className = 'note'; note.textContent = cfg.diagramFailed;
      pre.textContent = source; pre.style.textAlign = 'left';
      area.appendChild(note); area.appendChild(pre);
      report();
    }
    load('../mermaid/mermaid.min.js').then(function () {
      mermaid.initialize({ startOnLoad: false, suppressErrorRendering: true, securityLevel: 'strict', theme: 'base', fontFamily: 'sans-serif', themeVariables: cfg.mermaid });
      var id = 'm' + (++ids);
      return mermaid.render(id, source).then(function (r) {
        area.innerHTML = diagrams[source] = r.svg;
        report();
      });
    }).catch(failed);
  }

  window.update = function () {
    var raw = Bridge.payload();
    if (!raw) return; // still being built; the app calls again when it is ready
    var data = JSON.parse(raw);
    var next = JSON.stringify(data.vars) + data.dark + data.deva;
    if (next !== theme) {
      theme = next; shown = []; diagrams = {}; root.innerHTML = '';
      for (var key in data.vars) html.style.setProperty('--' + key, data.vars[key]);
      html.classList.toggle('dark', data.dark);
      html.classList.toggle('deva', data.deva);
    }
    data.blocks.forEach(function (markup, i) {
      if (shown[i] === markup) return;
      var el = document.createElement('div');
      el.innerHTML = markup;
      if (root.children[i]) root.replaceChild(el, root.children[i]); else root.appendChild(el);
      each(el, '.math', math);
      each(el, '.codeblock', highlight);
      each(el, '.diagram', function (card) { diagram(card, data); });
    });
    while (root.children.length > data.blocks.length) root.removeChild(root.lastChild);
    shown = data.blocks;
    query = { find: data.find, current: data.current, seq: data.seq };
    search();
    report();
  };

  root.addEventListener('click', function (e) {
    var el = e.target.closest('button, .canvas-area');
    if (!el) return;
    if (el.hasAttribute('data-send')) return Bridge.chat(el.getAttribute('data-send'));
    if (el.hasAttribute('data-share')) {
      return Bridge.share(el.getAttribute('data-heading'), el.getAttribute('data-share'), el.getAttribute('data-meaning'));
    }
    if (el.hasAttribute('data-expand') || el.classList.contains('canvas-area')) {
      return Bridge.expand(el.closest('.diagram').getAttribute('data-source'));
    }
    var text = el.hasAttribute('data-copy-code') ? el.closest('.codeblock').querySelector('code').textContent : el.getAttribute('data-copy');
    if (text === null) return;
    Bridge.copy(text);
    el.classList.add('done');
    setTimeout(function () { el.classList.remove('done'); }, 1200);
  });

  // Tells the app when a finger starts on something that scrolls sideways, so the drawer does not take the swipe.
  document.addEventListener('touchstart', function (e) {
    var el = e.target.nodeType === 1 ? e.target : e.target.parentElement;
    var wide = false;
    for (; el && el !== root && !wide; el = el.parentElement) {
      wide = el.scrollWidth > el.clientWidth + 1 && /auto|scroll/.test(getComputedStyle(el).overflowX);
    }
    Bridge.sideScroll(wide);
  }, { passive: true });

  new ResizeObserver(function () {
    if (queued) return;
    queued = true;
    requestAnimationFrame(function () { queued = false; report(); });
  }).observe(root);

  window.update();
})();
