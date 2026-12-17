// readerPM: ad blocking inside each page and frame of the WebView browser (WebAdBlock.java, WebBrowserActivity.java).
// Runs at document start in every frame (WebViewCompat.addDocumentStartJavaScript), or right after the page
// starts on old WebViews. Talks to the app through window.__rpm (WebBrowserActivity.Bridge).
//
// What it does:
// 1. tells the app which requests are XHR / fetch / beacons, so filters written for those types match;
// 2. runs the filters' scriptlets (when the app could not put them in place ahead of the page);
// 3. hides what the site rules and the user's rules name (CSS);
// 4. hides elements by the generic class / id rules, asking the app for the classes and ids the page uses;
// 5. runs uBlock's procedural rules (:has-text, :upward, :xpath, :matches-css, :remove, :style …),
//    which no CSS can express;
// 6. does the same inside frames that have no address of their own (about:blank, srcdoc), with the rules
//    of the page around them, because ad scripts often write their ads into such frames;
// 7. finds ad banners that no list names, by look (r.banners): common ad class names, then each picture:
//    where a tap on it goes, its shape, whether it floats over the page, ad words in its address.
(function () {
  try {
    if (window.__rpmAb || !window.__rpm) return;
    window.__rpmAb = 1;
    var W = window, R = W.__rpm;

    // ------------------------------------------------------------------ the page's address
    function pageUrl() {
      var h = location.href;
      if (/^https?:/i.test(h)) return h;
      var w = W;
      try {
        while (w !== w.parent) { w = w.parent; var u = w.location.href; if (/^https?:/i.test(u)) return u; }
      } catch (x) { }
      var a = location.ancestorOrigins;
      if (a && a.length && /^https?:/i.test(a[0])) return a[0] + '/';
      return document.referrer || h;
    }
    var url = pageUrl();
    if (!/^https?:/i.test(url)) return;
    var r = JSON.parse(R.cosmetic(url) || '{}');
    if (!r.on) return;

    // ------------------------------------------------------------------ 1. request types
    if (r.kinds) (function () {
      function mark(u, k) {
        try { if (u) R.kind(String(new URL(String(u), location.href).href).split('#')[0], k); } catch (x) { }
      }
      function same(f, o) { try { f.toString = function () { return o.toString(); }; } catch (x) { } return f; }
      var X = W.XMLHttpRequest && XMLHttpRequest.prototype, open = X && X.open;
      if (open) X.open = same(function (m, u) { mark(u, 'x'); return open.apply(this, arguments); }, open);
      var f = W.fetch;
      if (f) W.fetch = same(function (i) {
        mark(i && typeof i === 'object' && typeof i.url === 'string' ? i.url : i, 'x');
        return f.apply(this, arguments);
      }, f);
      var N = W.Navigator && Navigator.prototype, b = N && N.sendBeacon;
      if (b) N.sendBeacon = same(function (u) { mark(u, 'p'); return b.apply(this, arguments); }, b);
    })();

    // ------------------------------------------------------------------ 2. scriptlets
    // r.pre: the app registered them as a start script for this site; they run right after this one.
    function runJs() {
      if (W.__rpmSl || !r.js) return;
      W.__rpmSl = 1;
      try { (0, eval)(r.js); } catch (x) { if (W === W.top && x instanceof EvalError) R.needEval(url); }
    }
    if (r.pre) setTimeout(runJs, 0); else runJs();

    // ------------------------------------------------------------------ 5. procedural rules: compile
    var ATTR = 'data-r' + Math.random().toString(36).slice(2, 8);   // marks what the procedural rules hide
    var OPS = /^(has-text|-abp-contains|contains|upward|nth-ancestor|xpath|matches-css-before|matches-css-after|matches-css|matches-attr|matches-path|min-text-length|watch-attr|if-not|if|-abp-has|has|not|remove-attr|remove-class|remove|style|others|matches-prop)\(/;
    var PROC = /:(has-text|-abp-contains|contains|upward|nth-ancestor|xpath|matches-css|matches-attr|matches-path|min-text-length|watch-attr|if-not|if|-abp-has|remove|style|others|matches-prop)\(/;
    var ACTIONS = /^(remove|style|remove-attr|remove-class)$/;

    /** Index of the ")" closing the "(" at i, or -1. Backslash escapes a character. */
    function close(s, i) {
      for (var d = 0; i < s.length; i++) {
        var c = s[i];
        if (c === '\\') { i++; continue; }
        if (c === '(') d++;
        else if (c === ')' && --d === 0) return i;
      }
      return -1;
    }

    /** Index of the "]" closing the "[" at i, quotes respected, or -1. */
    function closeBr(s, i) {
      for (var q = ''; i < s.length; i++) {
        var c = s[i];
        if (c === '\\') { i++; continue; }
        if (q) { if (c === q) q = ''; } else if (c === '"' || c === "'") q = c; else if (c === ']') return i;
      }
      return -1;
    }

    /** "div.a:has-text(Ad) > span:upward(2)" -> [{css:"div.a"},{op:"has-text",arg:"Ad"},{css:" > span"},{op:"upward",arg:"2"}] */
    function split(s) {
      var out = [], css = '', i = 0, n = s.length;
      while (i < n) {
        var c = s[i], e;
        if (c === '\\') { css += s.substr(i, 2); i += 2; continue; }
        if (c === '[') { e = closeBr(s, i); if (e < 0) return null; css += s.slice(i, e + 1); i = e + 1; continue; }
        if (c === ':') {
          var m = OPS.exec(s.slice(i + 1));
          if (m) {
            var name = m[1], open = i + m[0].length;   // index of "("
            e = close(s, open);
            if (e < 0) return null;
            var arg = s.slice(open + 1, e);
            if ((name === 'has' || name === 'not') && !PROC.test(arg)) { css += s.slice(i, e + 1); i = e + 1; continue; }
            if (css) out.push({ css: css });
            css = '';
            out.push({ op: name, arg: arg });
            i = e + 1;
            continue;
          }
        }
        if (c === '(') { e = close(s, i); if (e < 0) return null; css += s.slice(i, e + 1); i = e + 1; continue; }
        css += c;
        i++;
      }
      if (css) out.push({ css: css });
      return out;
    }

    function qsa(root, sel) {
      try { return Array.prototype.slice.call(root.querySelectorAll(sel)); } catch (x) { return []; }
    }

    /** Elements reached from el by a selector that starts with a combinator (" a", "> a", "+ a", "~ a"). */
    function rel(el, sel) {
      var t = sel.replace(/^\s+/, '');
      if (t[0] !== '+' && t[0] !== '~') return qsa(el, ':scope ' + t);
      var p = el.parentElement, k = 1, e = el;
      if (!p) return [];
      while ((e = e.previousElementSibling)) k++;
      return qsa(p, ':scope > :nth-child(' + k + ') ' + t);
    }

    function uniq(a) { return a.length < 2 ? a : Array.from(new Set(a)); }

    function each(ns, f) { var out = []; for (var i = 0; i < ns.length; i++) { var x = f(ns[i]); if (x) out = out.concat(x); } return uniq(out); }

    function filter(ns, f) { return ns.filter(function (n) { try { return f(n); } catch (x) { return false; } }); }

    /** "/re/flags" -> that regex; plain text -> a regex that finds the text. */
    function re(a, exact) {
      var m = /^\/(.+)\/([imsu]*)$/.exec(a);
      if (m) { try { return new RegExp(m[1], m[2]); } catch (x) { return null; } }
      a = a.replace(/^(["'])(.*)\1$/, '$2');
      var q = a.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
      return new RegExp(exact ? '^' + q + '$' : q);
    }

    /** One step of a procedural rule: a function from a list of elements to a list of elements, or null when not supported. */
    function step(name, arg) {
      var x, n;
      switch (name) {
        case 'has-text': case 'contains': case '-abp-contains':
          if (!(x = re(arg))) return null;
          return function (ns) { return filter(ns, function (e) { return x.test(e.textContent); }); };
        case 'min-text-length':
          n = parseInt(arg, 10) || 0;
          return function (ns) { return filter(ns, function (e) { return e.textContent.length >= n; }); };
        case 'upward': case 'nth-ancestor':
          if (/^\s*\d+\s*$/.test(arg)) {
            n = parseInt(arg, 10);
            if (n < 1 || n > 256) return null;
            return function (ns) {
              return each(ns, function (e) { for (var i = 0; i < n && e; i++) e = e.parentElement; return e ? [e] : null; });
            };
          }
          if (name === 'nth-ancestor') return null;
          return function (ns) {
            return each(ns, function (e) { try { var p = e.parentElement && e.parentElement.closest(arg); return p ? [p] : null; } catch (y) { return null; } });
          };
        case 'xpath':
          return function (ns) {
            return each(ns, function (e) {
              var out = [], d = e.ownerDocument || e;
              try {
                var s = d.evaluate(arg, e, null, XPathResult.ORDERED_NODE_SNAPSHOT_TYPE, null);
                for (var i = 0; i < s.snapshotLength; i++) { var it = s.snapshotItem(i); if (it.nodeType === 1) out.push(it); }
              } catch (y) { }
              return out;
            });
          };
        case 'matches-css': case 'matches-css-before': case 'matches-css-after':
          var k = arg.indexOf(':');
          if (k < 1) return null;
          var prop = arg.slice(0, k).trim(), val = re(arg.slice(k + 1).trim(), true);
          var pseudo = name === 'matches-css-before' ? '::before' : name === 'matches-css-after' ? '::after' : null;
          if (!val) return null;
          return function (ns) {
            return filter(ns, function (e) {
              var w = (e.ownerDocument || document).defaultView || W;
              return val.test(w.getComputedStyle(e, pseudo).getPropertyValue(prop));
            });
          };
        case 'matches-attr':
          var m = /^\s*("[^"]*"|\/.+?\/[imsu]*|[^=]+?)\s*(?:=\s*(.+?))?\s*$/.exec(arg);
          if (!m) return null;
          var an = re(m[1], true), av = m[2] === undefined ? null : re(m[2], true);
          if (!an || (m[2] !== undefined && !av)) return null;
          return function (ns) {
            return filter(ns, function (e) {
              for (var i = 0; i < e.attributes.length; i++) {
                var a = e.attributes[i];
                if (an.test(a.name) && (!av || av.test(a.value))) return true;
              }
              return false;
            });
          };
        case 'matches-path':
          if (!(x = re(arg))) return null;
          return function (ns) {
            var p;
            try { var u = new URL(url); p = u.pathname + u.search; } catch (y) { p = ''; }
            return x.test(p) ? ns : [];
          };
        case 'watch-attr':
          return function (ns) { return ns; };
        case 'has': case 'if': case '-abp-has': case 'not': case 'if-not':
          var sub = compile(arg, true), want = name !== 'not' && name !== 'if-not';
          if (!sub) return null;
          return function (ns) { return filter(ns, function (e) { return (exec(sub, e).length > 0) === want; }); };
      }
      return null;   // :others(), :matches-prop() and anything unknown: the rule is skipped
    }

    /** A CSS part after an operator: a combinator goes on from each element, anything else filters them. */
    function cssStep(s) {
      var t = s.replace(/^\s+/, '');
      if (!t) return null;
      if (t !== s || /^[>+~]/.test(t)) return function (ns) { return each(ns, function (e) { return rel(e, s); }); };
      return function (ns) { return filter(ns, function (e) { return e.matches(t); }); };
    }

    /** Rule text -> {prefix, steps, action} or null. sub: inside :has() / :not(), relative to an element. */
    function compile(s, sub) {
      var parts = split(s.trim());
      if (!parts || !parts.length) return null;
      var c = { prefix: null, steps: [], action: null };
      var last = parts[parts.length - 1];
      if (!sub && last.op && ACTIONS.test(last.op)) { c.action = [last.op, last.arg]; parts.pop(); }
      if (parts.length && parts[0].css !== undefined) c.prefix = parts.shift().css;
      for (var i = 0; i < parts.length; i++) {
        var f = parts[i].css !== undefined ? cssStep(parts[i].css) : ACTIONS.test(parts[i].op) ? null : step(parts[i].op, parts[i].arg);
        if (!f) return null;
        c.steps.push(f);
      }
      if (!c.prefix || !c.prefix.trim()) {
        if (sub) c.prefix = '*';
        else if (!(parts.length && parts[0].op === 'xpath')) return null;
        else c.prefix = null;
      }
      if (c.action) {
        var a = c.action;
        if (a[0] === 'style') {
          if (/url\(|\\|[{}]|expression|@import|<\//i.test(a[1])) return null;
          c.mark = ATTR + 's' + (nStyle++);
          styles += '[' + c.mark + ']{' + a[1] + '}\n';
        } else if (a[0] === 'remove-attr' || a[0] === 'remove-class') {
          c.match = a[1].charAt(0) === '/' ? re(a[1]) : new RegExp('^(' + a[1].split('|').map(function (v) {
            return v.trim().replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
          }).join('|') + ')$');
          if (!c.match) return null;
        }
      }
      return c;
    }

    /** Elements a compiled rule finds under root (a document, or an element for :has()). */
    function exec(c, root) {
      var ns;
      if (c.prefix === null) ns = [root.nodeType === 9 ? root.documentElement : root];
      else if (root.nodeType === 9) ns = qsa(root, c.prefix);
      else ns = /^\s*[>+~]/.test(c.prefix) ? rel(root, c.prefix) : qsa(root, c.prefix);
      for (var i = 0; i < c.steps.length && ns.length; i++) ns = c.steps[i](ns);
      return ns;
    }

    function act(c, ns) {
      var a = c.action;
      ns.forEach(function (e) {
        if (!a) { if (!e.hasAttribute(ATTR)) e.setAttribute(ATTR, ''); return; }
        switch (a[0]) {
          case 'remove': e.remove(); break;
          case 'style': if (!e.hasAttribute(c.mark)) e.setAttribute(c.mark, ''); break;
          case 'remove-attr':
            Array.prototype.slice.call(e.attributes).forEach(function (at) { if (c.match.test(at.name)) e.removeAttribute(at.name); });
            break;
          case 'remove-class':
            Array.prototype.slice.call(e.classList).forEach(function (k) { if (c.match.test(k)) e.classList.remove(k); });
            break;
        }
      });
    }


    // ------------------------------------------------------------------ 7. banners no list names, found by look
    var BA = 'data-b' + Math.random().toString(36).slice(2, 8);
    var BWORDS = ['catfish', 'banner-preload', 'banner_preload', 'preload-ad', 'preload_ad', 'ads-preload', 'ads_preload',
      'sticky-ad', 'sticky_ad', 'float-ad', 'float_ad', 'floating-ad', 'ads-float', 'ads_float', 'float-banner',
      'banner-float', 'popup-ad', 'popup_ad', 'ads-popup', 'ads_popup', 'ad-popup', 'balloon-ad', 'banner-ads',
      'banner_ads', 'ads-banner', 'ads_banner', 'top-ads', 'top_ads', 'bottom-ads', 'bottom_ads', 'ads-top', 'ads_top',
      'ads-bottom', 'ads_bottom', 'ads-left', 'ads-right', 'ads-mobile', 'mobile-ads', 'ads-pc', 'pc-ads', 'quangcao',
      'quang-cao', 'ads-catfish', 'ads-sticky', 'ads-fixed', 'fixed-ads', 'ads-overlay', 'overlay-ads', 'adsbanner'];
    var BSEL = BWORDS.map(function (k) {
      return ':not(html):not(body)[id*="' + k + '" i],:not(html):not(body)[class*="' + k + '" i]';
    }).join(',');
    var bannerCss = r.banners ? '\n[' + BA + ']{display:none!important}\n' + BSEL + '{display:none!important}' : '';
    // betting and casino words, as words of an address or a name ("9bet", "nohu", "w88", "tai-xiu" …)
    var GAMBLE = /(^|[^a-z])(\d*bet\d*|\d+win|casino|nohu|no-hu|nhacai|nha-cai|ca-do|taixiu|tai-xiu|xoso|xo-so|lo-de|baccarat|poker|jackpot|ban-ca|w88|fb88|kubet|sv388|hi88|jun88|new88|mu88|okvip|vic\d*|go88|sunwin|b52|rikvip|hitclub|789club|iwin|fun88|m88|v9bet|12bet|dafabet|cmd368|bk8|letou|k8)([^a-z]|$)/i;
    // ad words in a picture's address, id, class or alt text
    var ADW = /(^|[^a-z])(ads?|adv|advert\w*|banners?|qc|quangcao|quang-cao|sponsor\w*|promo\w*|catfish|preload|popup|aff|affiliate|partners?|campaign|bn)([^a-z0-9]|$)/i;
    // same-site addresses that only send you on ("/go/…", "/out?url=…")
    var REDIR = /\/(go|out|away|redirect|redir|link|click|aff|ref|ads?|banner|qc)(\/|\.php|\?|$)|[?&](url|u|link|target|redirect|goto|to|dest)=/i;
    var SIZES = [[300, 250], [320, 50], [320, 100], [728, 90], [970, 90], [970, 250], [300, 600], [160, 600], [468, 60],
      [336, 280], [300, 100], [300, 50], [250, 250], [200, 200], [120, 600], [980, 90], [1200, 90]];
    function base(h) {
      var p = String(h || '').toLowerCase().split('.'), n = p.length;
      if (n > 2 && p[n - 1].length === 2 && /^(com|net|org|edu|gov|co|ac|info|biz)$/.test(p[n - 2])) return p.slice(-3).join('.');
      return p.slice(-2).join('.');
    }
    var HOME = '';
    try { HOME = base(new URL(url).hostname); } catch (x) { }
    function shape(w, h) {
      if (w < 100 || h < 28 || w * h < 6000) return -1;   // icons, avatars, small logos
      if (w / h >= 2.8 && h <= 280) return 1;              // strip / leaderboard
      for (var i = 0; i < SIZES.length; i++) {
        var s = SIZES[i];
        if (Math.abs(w - s[0]) <= s[0] * 0.08 && Math.abs(h - s[1]) <= s[1] * 0.08) return 1;
      }
      return 0;
    }
    /** Text of a block minus close buttons and "ad" labels. */
    function txt(n) {
      return (n.innerText || n.textContent || '').replace(/\s+|[x×✕✖✗]|đóng|close|tắt|skip|bỏ qua|quảng cáo|advertisement|sponsored|ads?\b/gi, '').length;
    }
    function hasCloser(n) {
      return !!(n.querySelector && n.querySelector('[class*="close" i],[id*="close" i],[aria-label*="close" i],[aria-label*="đóng" i]'));
    }
    function bgUrl(e, win) {
      try { var b = win.getComputedStyle(e).backgroundImage; var m = /url\(["']?([^"')]+)/.exec(b || ''); return m ? m[1] : ''; } catch (x) { return ''; }
    }
    /** Outermost fixed / sticky box around e (popups, bars stuck to the screen), or null. */
    function floating(e, D, win) {
      var top = null, n = e, k = 0;
      while (n && n.nodeType === 1 && n !== D.body && n !== D.documentElement && k++ < 15) {
        var p = win.getComputedStyle(n).position;
        if (p === 'fixed' || p === 'sticky') top = n;
        n = n.parentElement;
      }
      return top;
    }
    /** The smallest block around the banner that holds nothing else. */
    function unit(n, rc, D) {
      var area = Math.max(1, rc.width * rc.height), p = n.parentElement;
      while (p && p !== D.body && p !== D.documentElement) {
        var pr = p.getBoundingClientRect();
        if (pr.width * pr.height > area * 1.8 + 8000 || txt(p) > 25) break;
        if (p.querySelector('video') || p.querySelectorAll('img,iframe').length > 3) break;
        n = p; p = p.parentElement;
      }
      return n;
    }
    /** What to hide for one picture or frame: an element, null (not an ad), or 0 (not laid out yet: look again later). */
    function judge(c, D, win) {
      var tag = c.tagName;
      if (tag === 'IMG' && !(c.complete && c.naturalWidth)) return 0;
      var rc = c.getBoundingClientRect();
      if (rc.width < 2 || rc.height < 2) return 0;
      var sz = shape(rc.width, rc.height);
      if (sz < 0) return null;
      if (c.closest('video,audio,[contenteditable],form,nav')) return null;
      var a = c.closest('a[href]'), href = a ? a.href : '', s = 0, out = false;
      var src = tag === 'IMG' ? (c.currentSrc || c.src || '') : tag === 'IFRAME' ? (c.src || '') : bgUrl(c, win);
      if (tag === 'IFRAME') {
        if (/embed|player|video|stream|watch|youtube|vimeo|dailymotion|facebook\.com\/plugins|recaptcha|captcha|disqus|comment/i.test(src)) return null;
        if (sz < 1) return null;   // frames only when shaped like an ad slot
      }
      if (href) {
        try {
          var u = new URL(href, location.href);
          if (/^https?:$/.test(u.protocol) && HOME && base(u.hostname) !== HOME) { s += 2; out = true; }
          else if (REDIR.test(u.pathname + u.search)) { s += 2; out = true; }
        } catch (x) { }
      } else if (tag === 'IFRAME' && src) {
        try { if (HOME && base(new URL(src, location.href).hostname) !== HOME) { s += 1; out = true; } } catch (x) { }
      }
      var name = (c.id || '') + ' ' + (typeof c.className === 'string' ? c.className : '') + ' ' + (c.alt || '') + ' '
        + (a ? (a.id || '') + ' ' + (typeof a.className === 'string' ? a.className : '') + ' ' + (a.title || '') : '');
      var bet = GAMBLE.test(src) || GAMBLE.test(href) || GAMBLE.test(name);
      if (bet) { s += 3; out = true; }
      if (ADW.test(src) || ADW.test(name)) s += 1;
      if (/\.gif([?#]|$)/i.test(src)) s += 1;
      s += sz;
      var alt = (c.alt || '').trim();
      if (alt.length > 30 && !bet) s -= 2;                // pictures that describe content
      var fx = floating(c, D, win);
      if (fx) {
        if (fx.querySelector('video')) return null;     // a floating player
        var t = txt(fx);
        if (!out && (t > 30 || !(hasCloser(fx) || s >= 2))) return null;   // a site's own header or bar
        if (s + 2 < 4) return null;
        // the whole floating box when it is just the ad (a popup and its backdrop, a bar), not a page laid out in a fixed box
        if (t <= 60 && fx.querySelectorAll('img,iframe').length <= 3 && fx.querySelectorAll('a[href]').length <= 4) return fx;
        return unit(a || c, rc, D);
      }
      if (!out || s < 4) return null;
      return unit(a || c, rc, D);
    }
    /** After a big popup is hidden: let the page scroll again if the popup had locked it. */
    function unlock(D, win) {
      [D.documentElement, D.body].forEach(function (n) {
        try { if (n && win.getComputedStyle(n).overflowY === 'hidden') n.style.setProperty('overflow', 'auto', 'important'); } catch (x) { }
      });
    }

    var styles = '', nStyle = 0, procs = [];
    (r.proc || []).forEach(function (s) { try { var c = compile(s, false); if (c) procs.push(c); } catch (x) { } });
    var baseCss = (r.css || '') + (procs.length ? '\n[' + ATTR + ']{display:none!important}\n' + styles : '') + bannerCss;

    // ------------------------------------------------------------------ per document: this one and address-less frames
    function setup(D) {
      if (D.__rpmIn) return;
      D.__rpmIn = 1;
      var gen = '', seen = new Set(), q = [], qt = 0, pt = 0, gap = 100;

      function put(id, css) {
        if (!css) return true;
        var s = D.getElementById(id);
        if (!s) {
          var p = D.head || D.documentElement;
          if (!p) return false;
          s = D.createElement('style');
          s.id = id;
          p.appendChild(s);
        }
        if (s.textContent !== css) s.textContent = css;
        return true;
      }
      function ensure() { put('__rpm_ab', baseCss); put('__rpm_g', gen); }

      // generic class / id rules
      function add(k) { if (k.length < 80 && !seen.has(k)) { seen.add(k); q.push(k); } }
      function el(e) {
        if (!e || e.nodeType !== 1) return;
        if (e.id) add('#' + e.id);
        var c = e.classList;
        if (c) for (var i = 0; i < c.length; i++) add('.' + c[i]);
      }
      function tree(n) {
        if (!n || !n.querySelectorAll) return;
        el(n);
        var a = n.querySelectorAll('[id],[class]');
        for (var i = 0; i < a.length; i++) el(a[i]);
      }
      function flush() {
        if (qt || !q.length) return;
        qt = setTimeout(function () {
          qt = 0;
          var b = q.splice(0, 3000);
          try { var css = R.generic(JSON.stringify(b), url); if (css) { gen += css; put('__rpm_g', gen); } } catch (x) { }
          if (q.length) flush();
        }, 60);
      }

      // procedural rules, again as the page changes
      function proc() {
        if (!procs.length || pt) return;
        pt = setTimeout(function () {
          pt = 0;
          var t0 = Date.now();
          for (var i = 0; i < procs.length; i++) {
            try { var ns = exec(procs[i], D); if (ns.length) act(procs[i], ns); } catch (x) { }
          }
          gap = Math.min(1000, Math.max(100, (Date.now() - t0) * 8));
        }, gap);
      }

      // frames without their own address get this page's rules
      function attach(f) {
        var w, d;
        try { w = f.contentWindow; d = f.contentDocument; if (!w || !d || w.__rpmAb) return; } catch (x) { return; }
        setup(d);
      }
      function hook(f) {
        if (!f.__rpmF) { f.__rpmF = 1; f.addEventListener('load', function () { attach(f); }); }
        attach(f);
      }
      function frames(n) {
        if (!n || n.nodeType !== 1) return;
        if (n.tagName === 'IFRAME' || n.tagName === 'FRAME') { hook(n); return; }
        if (!n.querySelectorAll) return;
        var fs = n.querySelectorAll('iframe,frame');
        for (var i = 0; i < fs.length; i++) hook(fs[i]);
      }

      // banners found by look (part 7)
      var win = D.defaultView || W, judged = new WeakMap(), bt = 0, unlocked = false;
      function banners() {
        if (!r.banners || bt) return;
        bt = setTimeout(function () {
          bt = 0;
          var hid = 0, big = false;
          try {
            var cs = D.querySelectorAll('img,iframe,a[style*="background"],div[style*="background-image"]');
            for (var i = 0, n = 0; i < cs.length && n < 600; i++) {
              var c = cs[i];
              var key = c.tagName === 'IMG' ? (c.currentSrc || c.src || '') : c.tagName === 'IFRAME' ? (c.src || '') : 'x';
              if (judged.get(c) === key || c.closest('[' + BA + ']')) continue;   // a lazy picture is judged again when its address changes
              if (c.closest(BSEL)) { judged.set(c, key); continue; }              // already hidden by the class names
              n++;
              var v;
              try { v = judge(c, D, win); } catch (x) { v = null; }
              if (v === 0) continue;
              judged.set(c, key);
              if (!v || v === D.body || v === D.documentElement || v.hasAttribute(BA)) continue;
              var vr = v.getBoundingClientRect();
              if (vr.width * vr.height > win.innerWidth * win.innerHeight * 0.4) big = true;
              v.setAttribute(BA, '');
              hid++;
            }
            if (!unlocked) {
              var ks = D.querySelectorAll(BSEL);
              for (var j = 0; j < ks.length && !big; j++) {
                var p = win.getComputedStyle(ks[j]).position;
                if (p === 'fixed') big = true;
              }
            }
          } catch (x) { }
          if (big && !unlocked) { unlocked = true; unlock(D, win); }
          if (hid) { try { R.hid(hid); } catch (x) { } }
        }, 250);
      }
      if (r.banners) {
        D.addEventListener('load', function (e) { var t = e.target; if (t && (t.tagName === 'IMG' || t.tagName === 'IFRAME')) banners(); }, true);
        [1000, 3000, 6000, 10000, 20000].forEach(function (ms) { setTimeout(banners, ms); });
      }

      function all() { ensure(); if (r.generic) { tree(D.documentElement); flush(); } frames(D.documentElement); proc(); banners(); }

      new MutationObserver(function (ms) {
        ensure();
        for (var i = 0; i < ms.length; i++) {
          var m = ms[i];
          if (m.type === 'attributes') { if (r.generic) el(m.target); continue; }
          for (var j = 0; j < m.addedNodes.length; j++) {
            var a = m.addedNodes[j];
            if (r.generic) tree(a);
            frames(a);
          }
        }
        if (r.generic) flush();
        proc();
        banners();
      }).observe(D, { childList: true, subtree: true, attributes: true, attributeFilter: ['class', 'id'] });

      all();
      D.addEventListener('DOMContentLoaded', all);
      ((D.defaultView) || W).addEventListener('load', all);
    }

    setup(document);
  } catch (x) { }
})();
