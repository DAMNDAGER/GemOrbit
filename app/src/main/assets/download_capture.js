(function () {
  'use strict';
  // Loaded in every frame. Only act inside Gemini or Antigravity pages, never on other sites.
  var anc = location.ancestorOrigins;
  var top = anc && anc.length ? anc[anc.length - 1] : location.origin;
  if (top !== 'https://gemini.google.com' && top !== 'https://antigravity.google.com') return;
  if (window.__geminiLiteDownload) return;
  window.__geminiLiteDownload = true;

  var BRIDGE = 'geminiAssistDownload';
  var MAX_BLOBS = 8;
  var blobs = [];
  var last = { h: '', t: 0 };

  var createUrl = URL.createObjectURL;
  var revokeUrl = URL.revokeObjectURL;
  var origClick = HTMLElement.prototype.click;
  var origDispatch = EventTarget.prototype.dispatchEvent;

  // Keep the Blob behind each object URL. The page may revoke the URL before the app can read it.
  URL.createObjectURL = function (obj) {
    var u = createUrl.apply(this, arguments);
    try {
      if (obj instanceof Blob) {
        blobs.push({ u: u, b: obj });
        if (blobs.length > MAX_BLOBS) blobs.shift();
      }
    } catch (e) {}
    return u;
  };

  URL.revokeObjectURL = function (u) {
    setTimeout(function () {
      blobs = blobs.filter(function (e) { return e.u !== u; });
    }, 5000);
    return revokeUrl.apply(this, arguments);
  };

  function post(m) {
    var b = window[BRIDGE];
    if (b) b.postMessage(JSON.stringify(m));
  }

  function fromDataUrl(u) {
    var i = u.indexOf(',');
    if (i < 0) throw new Error('bad data link');
    var head = u.slice(5, i);
    var body = u.slice(i + 1);
    var type = head.split(';')[0] || 'text/plain';
    var bytes;
    if (/;base64/i.test(head)) {
      var bin = atob(decodeURIComponent(body).replace(/\s/g, ''));
      bytes = new Uint8Array(bin.length);
      for (var k = 0; k < bin.length; k++) bytes[k] = bin.charCodeAt(k);
    } else {
      bytes = new TextEncoder().encode(decodeURIComponent(body));
    }
    return new Blob([bytes], { type: type });
  }

  function grab(href) {
    for (var i = blobs.length - 1; i >= 0; i--) {
      if (blobs[i].u === href) return Promise.resolve(blobs[i].b);
    }
    if (/^data:/i.test(href)) {
      try { return Promise.resolve(fromDataUrl(href)); } catch (e) { /* fall through to fetch */ }
    }
    return fetch(href).then(function (r) { return r.blob(); });
  }

  function read(blob) {
    return new Promise(function (resolve, reject) {
      var fr = new FileReader();
      fr.onload = function () { resolve({ type: blob.type || '', data: fr.result }); };
      fr.onerror = function () { reject(fr.error || new Error('read failed')); };
      fr.readAsDataURL(blob);
    });
  }

  function send(href, name, type) {
    grab(href).then(read).then(function (r) {
      post({ name: name, type: r.type || type || '', data: r.data });
    }).catch(function (e) {
      post({ error: String((e && e.message) || e) });
    });
  }

  // The app asks the frame that made a blob to read it, only that frame can
  var registered = false;
  function register() {
    var b = window[BRIDGE];
    if (!b || registered) return;
    registered = true;
    b.onmessage = function (ev) {
      try {
        var m = JSON.parse(ev.data);
        if (m && m.get) send(m.get, m.name || '', m.type || '');
      } catch (e) {}
    };
    post({ hello: true });
  }
  register();
  setTimeout(register, 0);
  document.addEventListener('DOMContentLoaded', register);
  window.addEventListener('load', register);

  // Returns true when the download is taken over and the default action must be skipped
  function handle(a) {
    if (!a || a.tagName !== 'A' || !a.hasAttribute('download') || !window[BRIDGE]) return false;
    var href = a.href || '';
    if (!/^(blob|data):/i.test(href)) return false;
    var now = Date.now();
    if (href === last.h && now - last.t < 800) return true;
    last = { h: href, t: now };
    send(href, a.getAttribute('download') || '', '');
    return true;
  }

  HTMLAnchorElement.prototype.click = function () {
    try { if (handle(this)) return; } catch (e) {}
    return origClick.apply(this, arguments);
  };

  EventTarget.prototype.dispatchEvent = function (ev) {
    try {
      if (ev && ev.type === 'click' && this instanceof HTMLAnchorElement && handle(this)) return true;
    } catch (e) {}
    return origDispatch.apply(this, arguments);
  };

  document.addEventListener('click', function (e) {
    var t = e.target;
    var a = t && t.closest ? t.closest('a[download]') : null;
    try { if (a && handle(a)) e.preventDefault(); } catch (x) {}
  }, true);
})();
