(function () {
  'use strict';
  if (window.top !== window || window.__gemOrbitAgState) return;
  if (location.origin !== 'https://antigravity.google.com') return;
  window.__gemOrbitAgState = true;

  function post(payload) {
    try {
      var b = window.gemOrbitBridge;
      if (b && typeof b.postMessage === 'function') {
        b.postMessage(JSON.stringify(payload));
      }
    } catch (e) {}
  }

  // ---- Signal 1: Read-only, non-invasive WebSocket & EventSource activity tracker
  var openSockets = 0;
  var openEventSources = 0;
  var lastSocketActivityTs = 0;

  try {
    var OrigWebSocket = window.WebSocket;
    if (typeof OrigWebSocket === 'function') {
      var WrappedWebSocket = function (url, protocols) {
        var ws = arguments.length > 1 ? new OrigWebSocket(url, protocols) : new OrigWebSocket(url);
        try {
          var counted = false;
          var dec = function () {
            if (counted) {
              counted = false;
              openSockets = Math.max(0, openSockets - 1);
              scheduleInspect();
            }
          };
          ws.addEventListener('open', function () {
            if (!counted) {
              counted = true;
              openSockets++;
              lastSocketActivityTs = Date.now();
              scheduleInspect();
            }
          });
          ws.addEventListener('message', function () {
            lastSocketActivityTs = Date.now();
          });
          ws.addEventListener('close', dec);
          ws.addEventListener('error', dec);
        } catch (e) {}
        return ws;
      };
      WrappedWebSocket.prototype = OrigWebSocket.prototype;
      Object.setPrototypeOf(WrappedWebSocket, OrigWebSocket);
      WrappedWebSocket.CONNECTING = OrigWebSocket.CONNECTING;
      WrappedWebSocket.OPEN = OrigWebSocket.OPEN;
      WrappedWebSocket.CLOSING = OrigWebSocket.CLOSING;
      WrappedWebSocket.CLOSED = OrigWebSocket.CLOSED;
      window.WebSocket = WrappedWebSocket;
    }
  } catch (e) {}

  try {
    var OrigEventSource = window.EventSource;
    if (typeof OrigEventSource === 'function') {
      var WrappedEventSource = function (url, dict) {
        var es = arguments.length > 1 ? new OrigEventSource(url, dict) : new OrigEventSource(url);
        try {
          var counted = false;
          var origClose = es.close;
          var dec = function () {
            if (counted) {
              counted = false;
              openEventSources = Math.max(0, openEventSources - 1);
              scheduleInspect();
            }
          };
          es.addEventListener('open', function () {
            if (!counted) {
              counted = true;
              openEventSources++;
              scheduleInspect();
            }
          });
          es.addEventListener('error', function () {
            if (es.readyState === OrigEventSource.CLOSED) dec();
          });
          if (typeof origClose === 'function') {
            es.close = function () {
              dec();
              return origClose.apply(this, arguments);
            };
          }
        } catch (e) {}
        return es;
      };
      WrappedEventSource.prototype = OrigEventSource.prototype;
      Object.setPrototypeOf(WrappedEventSource, OrigEventSource);
      WrappedEventSource.CONNECTING = OrigEventSource.CONNECTING;
      WrappedEventSource.OPEN = OrigEventSource.OPEN;
      WrappedEventSource.CLOSED = OrigEventSource.CLOSED;
      window.EventSource = WrappedEventSource;
    }
  } catch (e) {}

  // ---- Signal 2: Lightweight DOM semantic state observer (zero setInterval)
  var RE_APPROVE_BTN = /^(?:allow|approve|confirm|accept|permit|proceed|run|allow\s+once|allow\s+always|continue|允许|批准|确认|同意|允许一次|始终允许|继续|允許|確認)$/i;
  var RE_NEEDS_YOU = /(?:needs\s+you|waiting\s+for\s+(?:you|approval|confirmation)|action\s+required|approval\s+required|等待确认|需要你|待确认|等待授權|需要您)/i;
  var RE_STOP_BTN = /^(?:stop|cancel|abort|pause|停止|取消|中止)$/i;
  var RE_RUNNING_TXT = /^(?:running|thinking|working|executing|planning|generating|in\s+progress|运行中|执行中|思考中|处理中|進行中)$/i;
  var RE_REMOTE_ON = /(?:remote\s+control.{0,24}(?:connected|live|active)|disconnect\s+remote|已连接.{0,12}远程|断开远程)/i;

  var lastState = { remoteControl: false, running: false, needsYou: false, transportActive: false };
  var scanTimer = 0;
  var doneDebounceTimer = 0;

  function isVisible(el) {
    if (!el || !el.isConnected) return false;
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

  function inspectAntigravity() {
    if (!document.body) return;
    var remoteControl = false;
    var running = false;
    var needsYou = false;
    var actionSnippet = '';

    // 1. Check buttons for approval (Needs You) or active Stop/Cancel (Running)
    var btns = document.querySelectorAll('button,[role="button"]');
    for (var i = 0; i < btns.length; i++) {
      var b = btns[i];
      if (!isVisible(b) || b.disabled) continue;
      var txt = norm(b.textContent);
      var lbl = norm(b.getAttribute('aria-label'));
      if (!needsYou && ((txt && txt.length <= 24 && RE_APPROVE_BTN.test(txt)) ||
          (lbl && lbl.length <= 32 && RE_APPROVE_BTN.test(lbl)))) {
        needsYou = true;
        actionSnippet = txt || lbl;
      }
      if (!running && ((txt && txt.length <= 16 && RE_STOP_BTN.test(txt)) ||
          (lbl && lbl.length <= 24 && RE_STOP_BTN.test(lbl)))) {
        running = true;
      }
      if (!remoteControl && RE_REMOTE_ON.test(txt + ' ' + lbl)) {
        remoteControl = true;
      }
    }

    // 2. Check status badges, progress indicators, and Remote Control banners
    if (!running) {
      var busy = document.querySelector('[aria-busy="true"],[role="progressbar"]');
      if (busy && isVisible(busy)) running = true;
    }

    var badges = document.querySelectorAll('[role="status"],[role="alert"],[data-status],.status,.badge,span,div[class*="status" i]');
    var maxScan = Math.min(badges.length, 160);
    for (var j = 0; j < maxScan; j++) {
      var el = badges[j];
      if (!el || el.childElementCount > 2 || !isVisible(el)) continue;
      var t = norm(el.textContent);
      if (!t || t.length > 64) continue;
      if (!needsYou && RE_NEEDS_YOU.test(t)) {
        needsYou = true;
        actionSnippet = t;
      }
      if (!running && RE_RUNNING_TXT.test(t)) {
        running = true;
      }
      if (!remoteControl && RE_REMOTE_ON.test(t)) {
        remoteControl = true;
      }
      if (needsYou && running && remoteControl) break;
    }

    var transportActive = (openEventSources > 0) ||
      (openSockets > 0 && (Date.now() - lastSocketActivityTs < 45000));

    var changed = remoteControl !== lastState.remoteControl ||
      running !== lastState.running ||
      needsYou !== lastState.needsYou ||
      transportActive !== lastState.transportActive;

    if (changed) {
      var prevRunning = lastState.running;
      var prevNeedsYou = lastState.needsYou;
      lastState = {
        remoteControl: remoteControl,
        running: running,
        needsYou: needsYou,
        transportActive: transportActive
      };

      post({
        type: 'tab_state',
        tab: 'antigravity',
        remoteControl: remoteControl,
        running: running,
        needsYou: needsYou,
        transportActive: transportActive
      });

      if (running) {
        clearTimeout(doneDebounceTimer);
        doneDebounceTimer = 0;
      }

      if (isBackgrounded()) {
        if (needsYou && !prevNeedsYou) {
          post({
            type: 'dom_alert',
            tab: 'antigravity',
            kind: 'needs_you',
            body: actionSnippet
          });
        } else if (prevRunning && !running && !needsYou) {
          clearTimeout(doneDebounceTimer);
          doneDebounceTimer = setTimeout(function () {
            doneDebounceTimer = 0;
            if (!lastState.running && !lastState.needsYou && isBackgrounded()) {
              post({
                type: 'dom_alert',
                tab: 'antigravity',
                kind: 'done',
                body: ''
              });
            }
          }, 2500);
        }
      }
    }
  }

  function scheduleInspect() {
    if (scanTimer) return;
    scanTimer = setTimeout(function () {
      scanTimer = 0;
      inspectAntigravity();
    }, 800);
  }

  function start() {
    inspectAntigravity();
    document.addEventListener('visibilitychange', inspectAntigravity);
    if (document.documentElement) {
      new MutationObserver(scheduleInspect).observe(document.documentElement, {
        childList: true,
        subtree: true,
        attributes: true,
        attributeFilter: ['aria-busy', 'aria-label', 'disabled', 'data-status', 'class']
      });
    }
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start);
  else start();
})();
