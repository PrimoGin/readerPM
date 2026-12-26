// readerPM 15bo: put only into the frames of a server that the Wi-Fi filter cuts with every way of splitting (the app
// loads its files over HTTP/3, 15bm). WebView gives the app no body of a POST, so a page's own fetch / XHR that sends
// data to its own server is handed here to the app (bridge __rpm.quicSend), which sends it over HTTP/3 and gives back
// the answer (__rpm.quicTake, polled). Everything else goes the page's usual way, and so does a send whenever the
// app will not take it (__rpm.quicOk), e.g. once the phone is on mobile data where the server is not cut (15bp).
(function () {
  if (window.__rpmQ) return;
  window.__rpmQ = 1;
  var B = window.__rpm, K = '%KEY%';
  if (!B || !B.quicSend || !B.quicTake || !B.quicOk) return;
  var SKIP = {};   // the app did not take the send: the page sends it itself
  function ok(u) { try { return B.quicOk(K, u) === '1'; } catch (e) { return false; } }
  var seq = 0;

  function same(u) {
    try {
      var x = new URL(u, location.href);
      return x.protocol === 'https:' && x.host === location.host ? x.href : null;
    } catch (e) { return null; }
  }
  function b64(buf) {
    var a = new Uint8Array(buf), s = '', n = 0x8000;
    for (var i = 0; i < a.length; i += n) s += String.fromCharCode.apply(null, a.subarray(i, i + n));
    return btoa(s);
  }
  function unb64(s) {
    var b = atob(s || ''), a = new Uint8Array(b.length);
    for (var i = 0; i < b.length; i++) a[i] = b.charCodeAt(i);
    return a;
  }
  function send(method, url, headers, buf) {
    return new Promise(function (ok, bad) {
      var id = 'q' + (++seq) + '_' + Date.now();
      var r = B.quicSend(K, id, method, url, JSON.stringify(headers), buf && buf.byteLength ? b64(buf) : '', location.href);
      if (r !== '1') { bad(SKIP); return; }
      var waited = 0;
      (function poll() {
        var j = B.quicTake(K, id);
        if (j) {
          var o;
          try { o = JSON.parse(j); } catch (e) { bad(new TypeError('Failed to fetch')); return; }
          if (o.e) bad(new TypeError('Failed to fetch')); else ok(o);
          return;
        }
        waited += 40;
        if (waited > 120000) { bad(new TypeError('Failed to fetch')); return; }
        setTimeout(poll, 40);
      })();
    });
  }
  function headersOf(req) {
    var hs = [];
    req.headers.forEach(function (v, k) { hs.push([k, v]); });
    return hs;
  }

  // fetch
  var F = window.fetch;
  if (F) window.fetch = function (input, init) {
    var self = this, args = arguments, req, m, u, isReq;
    try {
      // method and address first, without reading the body, so that a send the app will not take goes on untouched
      isReq = typeof Request !== 'undefined' && input instanceof Request;
      m = String((init && init.method) || (isReq ? input.method : 'GET')).toUpperCase();
      u = same(isReq ? input.url : String(input));
      if (m === 'GET' || m === 'HEAD' || !u || !ok(u)) return F.apply(self, args);
      req = new Request(isReq ? input : u, init);
    } catch (e) { return F.apply(self, args); }
    var hs = headersOf(req);
    return req.arrayBuffer().then(function (buf) { return send(m, u, hs, buf); }).then(function (o) {
      var st = o.s >= 200 && o.s <= 599 ? o.s : 200;
      var body = (st === 204 || st === 205 || st === 304) ? null : unb64(o.b);
      var hh = new Headers();
      (o.h || []).forEach(function (p) { try { hh.append(p[0], p[1]); } catch (e) { } });
      var res = new Response(body, { status: st, statusText: o.t || '', headers: hh });
      try { Object.defineProperty(res, 'url', { value: o.u || u }); } catch (e) { }
      return res;
    }, function (err) {
      // the app gave it back (the network changed meanwhile): the page sends it itself; a Request's body is read
      if (err === SKIP && !isReq) return F.apply(self, args);
      throw err === SKIP ? new TypeError('Failed to fetch') : err;
    });
  };

  // XMLHttpRequest
  var X = window.XMLHttpRequest && XMLHttpRequest.prototype;
  if (!X) return;
  var O = X.open, S = X.send, H = X.setRequestHeader;
  function def(x, k, v) {
    try { Object.defineProperty(x, k, { configurable: true, get: function () { return v; } }); } catch (e) { }
  }
  function fire(x, n, len) {
    try {
      x.dispatchEvent(n === 'readystatechange' ? new Event(n)
        : new ProgressEvent(n, { lengthComputable: len >= 0, loaded: len > 0 ? len : 0, total: len > 0 ? len : 0 }));
    } catch (e) { }
  }
  function done(x, o, q) {
    var bytes = unb64(o.b), text = null, rt = x.responseType || '', map = {}, all = '';
    (o.h || []).forEach(function (p) {
      var k = String(p[0]).toLowerCase();
      map[k] = map[k] !== undefined ? map[k] + ', ' + p[1] : p[1];
    });
    for (var k in map) all += k + ': ' + map[k] + '\r\n';
    function dec() { if (text === null) text = new TextDecoder().decode(bytes); return text; }
    var resp = null;
    if (rt === '' || rt === 'text') resp = dec();
    else if (rt === 'json') { try { resp = JSON.parse(dec()); } catch (e) { resp = null; } }
    else if (rt === 'arraybuffer') resp = bytes.buffer;
    else if (rt === 'blob') resp = new Blob([bytes], { type: map['content-type'] || '' });
    else if (rt === 'document') {
      try { resp = new DOMParser().parseFromString(dec(), (map['content-type'] || 'text/html').split(';')[0]); } catch (e) { resp = null; }
    }
    def(x, 'readyState', 4);
    def(x, 'status', o.s);
    def(x, 'statusText', o.t || '');
    def(x, 'response', resp);
    def(x, 'responseText', rt === '' || rt === 'text' ? resp : '');
    def(x, 'responseURL', o.u || q.u);
    x.getResponseHeader = function (n) { var v = map[String(n).toLowerCase()]; return v === undefined ? null : v; };
    x.getAllResponseHeaders = function () { return all; };
    fire(x, 'readystatechange');
    fire(x, 'load', bytes.length);
    fire(x, 'loadend', bytes.length);
  }
  function fail(x) {
    def(x, 'readyState', 4);
    def(x, 'status', 0);
    def(x, 'responseText', '');
    def(x, 'response', '');
    fire(x, 'readystatechange');
    fire(x, 'error', -1);
    fire(x, 'loadend', -1);
  }
  X.open = function (m, u, a) {
    this.__q = null;
    var mm = String(m).toUpperCase(), su = same(u);
    if (su && mm !== 'GET' && mm !== 'HEAD' && a !== false && ok(su)) this.__q = { m: mm, u: su, h: [] };
    return O.apply(this, arguments);
  };
  X.setRequestHeader = function (k, v) {
    if (this.__q) this.__q.h.push([k, v]);
    return H.apply(this, arguments);
  };
  X.send = function (body) {
    var q = this.__q;
    if (!q) return S.apply(this, arguments);
    var x = this, init = { method: q.m, headers: q.h }, req;
    if (body !== undefined && body !== null)
      init.body = (typeof Document !== 'undefined' && body instanceof Document) ? new XMLSerializer().serializeToString(body) : body;
    try { req = new Request(q.u, init); } catch (e) { return S.apply(this, arguments); }
    var hs = headersOf(req);
    fire(x, 'loadstart', -1);
    req.arrayBuffer().then(function (buf) { return send(q.m, q.u, hs, buf); })
      .then(function (o) { done(x, o, q); }, function (err) {
        if (err === SKIP) { try { S.call(x, body); return; } catch (e) { } }   // the page sends it itself
        fail(x);
      });
  };
})();
