(function () {
  'use strict';
  if (window.__gemOrbitNotifyBridge) return;
  var origin = location.origin;
  var tab = '';
  if (window.top === window) {
    if (origin === 'https://gemini.google.com') tab = 'gemini';
    else if (origin === 'https://antigravity.google.com') tab = 'antigravity';
    else return;
  } else if (origin === 'https://antigravity.static.usercontent.goog') {
    var anc = location.ancestorOrigins;
    if (!anc || !anc.length || anc[anc.length - 1] !== 'https://antigravity.google.com') return;
    tab = 'antigravity';
  } else {
    return;
  }
  window.__gemOrbitNotifyBridge = true;

  function post(payload) {
    try {
      var b = window.gemOrbitBridge;
      if (b && typeof b.postMessage === 'function') {
        b.postMessage(JSON.stringify(payload));
      }
    } catch (e) {}
  }

  // ---- Channel A: Native window.Notification bridge (zero polling)
  try {
    var NativeNotification = window.Notification;
    var GemOrbitNotification = function (title, options) {
      if (!(this instanceof GemOrbitNotification)) {
        throw new TypeError("Failed to construct 'Notification': Please use the 'new' operator.");
      }
      var opts = (options && typeof options === 'object') ? options : {};
      this.title = String(title == null ? '' : title);
      this.body = opts.body != null ? String(opts.body) : '';
      this.tag = opts.tag != null ? String(opts.tag) : '';
      this.icon = opts.icon != null ? String(opts.icon) : '';
      this.silent = !!opts.silent;
      this.data = opts.data;
      this.onclick = null;
      this.onclose = null;
      this.onerror = null;
      this.onshow = null;
      post({
        type: 'web_notification',
        tab: tab,
        title: this.title,
        body: this.body,
        tag: this.tag,
        silent: this.silent,
        ts: Date.now()
      });
    };
    GemOrbitNotification.prototype.close = function () {};
    GemOrbitNotification.prototype.addEventListener = function () {};
    GemOrbitNotification.prototype.removeEventListener = function () {};
    GemOrbitNotification.prototype.dispatchEvent = function () { return true; };

    Object.defineProperty(GemOrbitNotification, 'permission', {
      configurable: true,
      enumerable: true,
      get: function () { return 'granted'; }
    });
    GemOrbitNotification.maxActions = (NativeNotification && NativeNotification.maxActions) || 2;
    GemOrbitNotification.requestPermission = function (callback) {
      post({ type: 'notif_permission_requested', tab: tab });
      if (typeof callback === 'function') {
        try { callback('granted'); } catch (e) {}
      }
      return Promise.resolve('granted');
    };

    Object.defineProperty(window, 'Notification', {
      configurable: true,
      writable: true,
      value: GemOrbitNotification
    });
  } catch (e) {}

  // ---- Native clipboard writeText fallback (fixes intermittent WebView NotAllowedError)
  try {
    if (navigator.clipboard) {
      var origWriteText = typeof navigator.clipboard.writeText === 'function'
        ? navigator.clipboard.writeText.bind(navigator.clipboard)
        : null;
      var gemOrbitWriteText = function (text) {
        var str = String(text == null ? '' : text);
        if (origWriteText) {
          return origWriteText(str).catch(function () {
            post({ type: 'copy_text', tab: tab, text: str });
          });
        }
        post({ type: 'copy_text', tab: tab, text: str });
        return Promise.resolve();
      };
      try {
        Object.defineProperty(navigator.clipboard, 'writeText', {
          configurable: true,
          writable: true,
          value: gemOrbitWriteText
        });
      } catch (e) {
        navigator.clipboard.writeText = gemOrbitWriteText;
      }
    }
  } catch (e) {}

  // ---- Channel B (Gemini): Lightweight DOM state & transition fallback (strictly zero setInterval)
  if (tab !== 'gemini') return;

  var RE_STOP_BTN = /(?:stop\s+generating|stop\s+response|stop\s+answering|cancel\s+task|停止生成|停止回答|停止响应|停止輸出|停止)/i;
  var RE_AGENT_AUTH = /^(?:allow\s+once|allow\s+always|take\s+over|approve|confirm|permit|允许一次|始终允许|接管|批准|确认|允許一次|接管任務)$/i;
  var RE_AGENT_PROMPT = /(?:allow\s+once|take\s+over|needs\s+your\s+approval|waiting\s+for\s+your\s+confirmation|需要你的授权|需要你的确认|请求接管|允许一次)/i;

  var lastRunning = false;
  var lastNeedsYou = false;
  var lastSnippet = '';
  var scanTimer = 0;
  var sendIntentPending = false;
  var sendBaselineCount = 0;
  var sendBaselineLen = 0;
  var activeLockRelease = null;

  // Hold a standard Web Lock only while a task is actively streaming so Chromium exempts the page from freezing
  function syncWebLock(active) {
    if (active) {
      if (activeLockRelease || !navigator.locks || typeof navigator.locks.request !== 'function') return;
      try {
        navigator.locks.request('gemorbit-gemini-active', function () {
          return new Promise(function (resolve) { activeLockRelease = resolve; });
        }).catch(function () { activeLockRelease = null; });
      } catch (e) {}
    } else if (activeLockRelease) {
      try { activeLockRelease(); } catch (e) {}
      activeLockRelease = null;
    }
  }

  function isVisible(el) {
    if (!el || !el.isConnected) return false;
    if (el.offsetParent === null && (!el.getClientRects || el.getClientRects().length === 0)) return false;
    var r = el.getBoundingClientRect();
    if (r.width <= 0 || r.height <= 0) return false;
    var cs = getComputedStyle(el);
    return cs.display !== 'none' && cs.visibility !== 'hidden' && cs.opacity !== '0';
  }

  function norm(s) {
    return (s || '').replace(/\s+/g, ' ').trim();
  }

  function isBackgrounded() {
    return !!(document.hidden || window.__gemOrbitBg);
  }

  function geminiResponseMetrics() {
    var nodes = document.querySelectorAll('model-response');
    var count = nodes.length;
    var lastLen = count > 0 ? norm(nodes[count - 1].textContent).length : 0;
    return { count: count, lastLen: lastLen };
  }

  function inspectGemini(forcePost) {
    if (!document.body) return;
    var running = false;
    var needsYou = false;
    var snippet = '';

    // 1. Check stop-generating / active streaming button
    var stopBtns = document.querySelectorAll(
      'button[aria-label*="Stop" i],button[aria-label*="停止"],button[data-test-id*="stop" i],button.send-button.stop,.stop-icon,button.stop,mat-icon[fonticon="stop"]'
    );
    for (var i = 0; i < stopBtns.length; i++) {
      var b = stopBtns[i];
      if (!isVisible(b) || b.disabled) continue;
      var lbl = norm(b.getAttribute('aria-label')) + ' ' + norm(b.textContent);
      if (!lbl || RE_STOP_BTN.test(lbl) || b.matches('.stop-icon,button.stop,button.send-button.stop,[data-test-id*="stop" i],mat-icon[fonticon="stop"]')) {
        running = true;
        break;
      }
    }

    // 2. Check Agent authorization / takeover prompt
    var btns = document.querySelectorAll('button,[role="button"]');
    for (var j = 0; j < btns.length; j++) {
      var ab = btns[j];
      if (!isVisible(ab) || ab.disabled) continue;
      if (ab.closest && ab.closest('model-response,user-query,bard-sidenav,mat-drawer')) continue;
      var txt = norm(ab.textContent);
      var albl = norm(ab.getAttribute('aria-label'));
      if ((txt && txt.length <= 28 && RE_AGENT_AUTH.test(txt)) ||
          (albl && albl.length <= 36 && RE_AGENT_AUTH.test(albl))) {
        needsYou = true;
        snippet = txt || albl;
        break;
      }
    }
    if (!needsYou && isBackgrounded()) {
      var alerts = document.querySelectorAll('[role="dialog"],[role="alertdialog"],[role="status"],[role="alert"]');
      for (var k = 0; k < alerts.length; k++) {
        if (!isVisible(alerts[k])) continue;
        var t = norm(alerts[k].textContent);
        if (t && t.length <= 240 && RE_AGENT_PROMPT.test(t)) {
          needsYou = true;
          snippet = t.slice(0, 80);
          break;
        }
      }
    }

    if (running || needsYou) {
      sendIntentPending = false;
    } else if (sendIntentPending && (Date.now() - lastSendIntentTs) >= 1200) {
      var m = geminiResponseMetrics();
      if (m.count > sendBaselineCount || m.lastLen > sendBaselineLen + 20) {
        sendIntentPending = false;
        post({ type: 'response_settled', tab: 'gemini', ts: Date.now() });
      } else if ((Date.now() - lastSendIntentTs) > 12500) {
        sendIntentPending = false;
      }
    }

    syncWebLock(running || sendIntentPending);
    syncSettingsEntry();
    if (forcePost === true || running !== lastRunning || needsYou !== lastNeedsYou || (needsYou && snippet !== lastSnippet)) {
      lastRunning = running;
      lastNeedsYou = needsYou;
      lastSnippet = needsYou ? snippet : '';

      post({
        type: 'tab_state',
        tab: 'gemini',
        running: running,
        needsYou: needsYou,
        snippet: lastSnippet,
        remoteControl: false
      });
    }
  }

  // Subtle light-blue GemOrbit settings entry embedded into native Gemini Settings menu when floating switcher is OFF (ZH + EN only)
  var SETTINGS_MENU_HINTS = [
    /(?:^|\b)(?:theme|dark\s+theme|appearance)(?:\b|$)|主题|主題|深色/i,
    /(?:^|\b)(?:saved\s+info|personalization|instructions)(?:\b|$)|已保存的信息|已儲存的資訊|个性化|個人化/i,
    /(?:^|\b)(?:activity|gemini\s+apps\s+activity)(?:\b|$)|活动记录|活動記錄/i,
    /(?:^|\b)(?:extensions|apps)(?:\b|$)|扩展程序|擴充功能|应用/i,
    /(?:^|\b)(?:public\s+links|shared\s+links)(?:\b|$)|公开链接|公開連結/i,
    /(?:^|\b)(?:help|feedback|updates)(?:\b|$)|帮助|說明|反馈|意見回饋/i,
    /(?:^|\b)settings(?:\b|$)|设置|设定|設定/i
  ];
  function isSettingsMenuText(mt) {
    if (!mt || mt.length > 1400) return false;
    var hits = 0;
    for (var i = 0; i < SETTINGS_MENU_HINTS.length; i++) {
      if (SETTINGS_MENU_HINTS[i].test(mt) && ++hits >= 2) return true;
    }
    return false;
  }
  function isDarkUi() {
    try {
      var bg = getComputedStyle(document.body).backgroundColor || '';
      var m = bg.match(/\d+/g);
      if (m && m.length >= 3) {
        return ((+m[0]) * 299 + (+m[1]) * 587 + (+m[2]) * 114) / 1000 < 140;
      }
    } catch (e) {}
    return window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches;
  }
  function dismissWebSettingsMenu() {
    try {
      var backdrops = document.querySelectorAll('.cdk-overlay-backdrop');
      for (var i = 0; i < backdrops.length; i++) {
        if (isVisible(backdrops[i])) backdrops[i].click();
      }
      document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', code: 'Escape', keyCode: 27, bubbles: true }));
    } catch (e) {}
  }
  function buildSettingsEntryNode() {
    var dark = isDarkUi();
    var isZh = /^zh/i.test(navigator.language || '');
    var btn = document.createElement('button');
    btn.type = 'button';
    btn.setAttribute('data-gemorbit-settings-entry', '1');
    btn.style.cssText = [
      'display:flex', 'align-items:center', 'gap:8px', 'width:calc(100% - 16px)',
      'margin:6px 8px', 'padding:9px 12px', 'border-radius:10px', 'cursor:pointer',
      'font:500 13px/1.25 system-ui,-apple-system,sans-serif', 'text-align:left',
      'transition:opacity .15s ease',
      dark ? 'background:rgba(138,180,248,0.11);border:1px solid rgba(138,180,248,0.22);color:#8ab4f8;'
           : 'background:rgba(26,115,232,0.08);border:1px solid rgba(26,115,232,0.18);color:#1a73e8;'
    ].join(';');
    var dot = document.createElement('span');
    dot.style.cssText = 'width:6px;height:6px;border-radius:50%;flex:0 0 auto;background:' + (dark ? '#8ab4f8' : '#1a73e8') + ';opacity:0.85;';
    var label = document.createElement('span');
    label.textContent = isZh ? 'GemOrbit 快捷设置' : 'GemOrbit Settings';
    btn.appendChild(dot);
    btn.appendChild(label);
    btn.addEventListener('click', function (e) {
      e.preventDefault();
      e.stopPropagation();
      dismissWebSettingsMenu();
      post({ type: 'open_mini_menu', tab: 'gemini' });
    });
    return btn;
  }
  function pickSettingsTarget() {
    // 1. Prefer innermost open Material popup menu content (never [role="menu"] parent + child)
    var menus = document.querySelectorAll('.mat-mdc-menu-content');
    for (var i = 0; i < menus.length; i++) {
      var m = menus[i];
      if (!isVisible(m)) continue;
      var mt = norm(m.textContent);
      if (isSettingsMenuText(mt)) return m;
    }
    // 2. Fallback to side-drawer Settings & Help container only when no popup menu is open
    var sidebars = document.querySelectorAll('bard-sidenav .settings-and-help-container');
    for (var j = 0; j < sidebars.length; j++) {
      var s = sidebars[j];
      if (isVisible(s)) return s;
    }
    return null;
  }
  function syncSettingsEntry() {
    try {
      var existing = document.querySelectorAll('[data-gemorbit-settings-entry="1"]');
      if (!window.__gemOrbitSwitcherOff) {
        for (var r = 0; r < existing.length; r++) existing[r].remove();
        return;
      }
      var target = pickSettingsTarget();
      if (!target) {
        for (var k = 0; k < existing.length; k++) existing[k].remove();
        return;
      }
      var kept = null;
      for (var i = 0; i < existing.length; i++) {
        if (!kept && existing[i].parentNode === target) {
          kept = existing[i];
        } else {
          existing[i].remove();
        }
      }
      if (!kept) {
        target.appendChild(buildSettingsEntryNode());
      }
    } catch (e) {}
  }
  window.__gemOrbitSyncSettingsEntry = syncSettingsEntry;

  try {
    if (window.gemOrbitBridge) {
      var prevOnMsg = window.gemOrbitBridge.onmessage;
      window.gemOrbitBridge.onmessage = function (ev) {
        try {
          var d = JSON.parse(ev && ev.data ? ev.data : '{}');
          if (d && d.type === 'switcher_state') {
            window.__gemOrbitSwitcherOff = !!d.off;
            syncSettingsEntry();
          }
        } catch (e) {}
        if (typeof prevOnMsg === 'function') {
          try { prevOnMsg(ev); } catch (e) {}
        }
      };
    }
  } catch (e) {}
  post({ type: 'bridge_ready', tab: 'gemini' });

  window.__gemOrbitInspect = function () { inspectGemini(true); };

  function scheduleInspect() {
    if (scanTimer) return;
    var delay = (isBackgrounded() || lastRunning || lastNeedsYou || sendIntentPending) ? 550 : (window.__gemOrbitSwitcherOff ? 700 : 1800);
    scanTimer = setTimeout(function () {
      scanTimer = 0;
      inspectGemini(false);
    }, delay);
  }

  // ---- 0ms Send-Intent Capture (prevents race when swiping home right after tapping Send)
  var lastSendIntentTs = 0;
  function emitSendIntent() {
    var now = Date.now();
    if (now - lastSendIntentTs < 600) return;
    lastSendIntentTs = now;
    var m = geminiResponseMetrics();
    sendBaselineCount = m.count;
    sendBaselineLen = m.lastLen;
    sendIntentPending = true;
    post({ type: 'send_intent', tab: 'gemini', ts: now });
    setTimeout(function () { inspectGemini(false); }, 180);
    setTimeout(function () { inspectGemini(false); }, 600);
    setTimeout(function () { inspectGemini(false); }, 1400);
    setTimeout(function () { inspectGemini(false); }, 2800);
  }

  function isGeminiSendControl(target) {
    if (!target || !target.closest) return false;
    var btn = target.closest(
      'button.send-button,[data-test-id="send-button"],[data-test-id*="regenerate" i],' +
      'button[aria-label*="Send" i],button[aria-label*="发送"],button[aria-label*="傳送"],' +
      'button[aria-label*="Submit" i],button[aria-label*="提交"],' +
      'button[aria-label*="Regenerate" i],button[aria-label*="重新生成"],' +
      'button[aria-label*="Retry" i],button[aria-label*="重试"],button[aria-label*="重試"],' +
      'button[aria-label*="Update" i]'
    );
    if (!btn || btn.disabled || btn.getAttribute('aria-disabled') === 'true') return false;
    return isVisible(btn);
  }

  function hasGeminiComposerContent(target) {
    var ed = target && target.closest ? target.closest('rich-textarea .ql-editor,.ql-editor[contenteditable="true"],textarea') : null;
    if (!ed) return false;
    var val = ed.tagName === 'TEXTAREA' ? (ed.value || '') : (ed.textContent || '');
    if (val.trim().length > 0) return true;
    return !!document.querySelector('uploader-file-preview,file-preview-chip,[data-test-id*="attachment" i]');
  }

  function start() {
    inspectGemini(false);
    document.addEventListener('visibilitychange', function () { inspectGemini(false); });
    window.addEventListener('pagehide', function () { syncWebLock(false); });
    window.addEventListener('beforeunload', function () { syncWebLock(false); });
    document.addEventListener('pointerdown', function (e) {
      if (e && e.isTrusted && isGeminiSendControl(e.target)) emitSendIntent();
    }, true);
    document.addEventListener('click', function (e) {
      if (e && e.isTrusted && isGeminiSendControl(e.target)) emitSendIntent();
    }, true);
    document.addEventListener('keydown', function (e) {
      if (!e || !e.isTrusted) return;
      if (e.isComposing || e.keyCode === 229) return;
      if (e.key === 'Enter' && !e.shiftKey && !e.ctrlKey && !e.altKey && !e.metaKey && hasGeminiComposerContent(e.target)) {
        emitSendIntent();
      }
    }, true);
    if (document.documentElement) {
      new MutationObserver(scheduleInspect).observe(document.documentElement, {
        childList: true,
        subtree: true,
        attributes: true,
        attributeFilter: ['aria-label', 'disabled', 'class', 'aria-busy', 'hidden']
      });
    }
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start);
  else start();
})();
