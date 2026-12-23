(function () {
  'use strict';
  if (window.__gemOrbitAgState) return;
  var isTop = window.top === window && location.origin === 'https://antigravity.google.com';
  var isAgSubframe = false;
  if (!isTop && window.top !== window && location.origin === 'https://antigravity.static.usercontent.goog') {
    var anc = location.ancestorOrigins;
    if (anc && anc.length && anc[anc.length - 1] === 'https://antigravity.google.com') {
      isAgSubframe = true;
    }
  }
  if (!isTop && !isAgSubframe) return;
  window.__gemOrbitAgState = true;
  var frameRole = isTop ? 'top' : 'sub';

  function post(payload) {
    try {
      var b = window.gemOrbitBridge;
      if (b && typeof b.postMessage === 'function') {
        b.postMessage(JSON.stringify(payload));
      }
    } catch (e) {}
  }

  // ---- Signal 1: Read-only, non-invasive WebSocket, EventSource & WebRTC activity tracker
  var openSockets = 0;
  var openEventSources = 0;
  var openRtcPeers = 0;
  var openDataChannels = 0;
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

  try {
    var OrigRTC = window.RTCPeerConnection;
    if (typeof OrigRTC === 'function') {
      var trackChannel = function (dc) {
        if (!dc || dc.__gemOrbitTracked) return;
        dc.__gemOrbitTracked = true;
        var counted = false;
        var inc = function () {
          if (!counted) {
            counted = true;
            openDataChannels++;
            lastSocketActivityTs = Date.now();
            scheduleInspect();
          }
        };
        var dec = function () {
          if (counted) {
            counted = false;
            openDataChannels = Math.max(0, openDataChannels - 1);
            scheduleInspect();
          }
        };
        if (dc.readyState === 'open') inc();
        dc.addEventListener('open', inc);
        dc.addEventListener('message', function () {
          lastSocketActivityTs = Date.now();
        });
        dc.addEventListener('close', dec);
        dc.addEventListener('error', dec);
      };

      var WrappedRTC = function () {
        var pc = arguments.length > 1
          ? new OrigRTC(arguments[0], arguments[1])
          : (arguments.length === 1 ? new OrigRTC(arguments[0]) : new OrigRTC());
        try {
          var counted = false;
          var syncState = function () {
            var st = pc.connectionState || pc.iceConnectionState || '';
            var active = st === 'connected' || st === 'completed';
            if (active && !counted) {
              counted = true;
              openRtcPeers++;
              lastSocketActivityTs = Date.now();
              scheduleInspect();
            } else if (!active && counted && (st === 'disconnected' || st === 'failed' || st === 'closed')) {
              counted = false;
              openRtcPeers = Math.max(0, openRtcPeers - 1);
              scheduleInspect();
            }
          };
          pc.addEventListener('connectionstatechange', syncState);
          pc.addEventListener('iceconnectionstatechange', syncState);
          pc.addEventListener('datachannel', function (ev) {
            if (ev && ev.channel) trackChannel(ev.channel);
          });
          if (typeof pc.createDataChannel === 'function') {
            var origCreateDc = pc.createDataChannel;
            pc.createDataChannel = function () {
              var dc = origCreateDc.apply(this, arguments);
              try { trackChannel(dc); } catch (e) {}
              return dc;
            };
          }
          if (typeof pc.close === 'function') {
            var origClose = pc.close;
            pc.close = function () {
              if (counted) {
                counted = false;
                openRtcPeers = Math.max(0, openRtcPeers - 1);
                scheduleInspect();
              }
              return origClose.apply(this, arguments);
            };
          }
        } catch (e) {}
        return pc;
      };
      WrappedRTC.prototype = OrigRTC.prototype;
      Object.setPrototypeOf(WrappedRTC, OrigRTC);
      window.RTCPeerConnection = WrappedRTC;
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

    if (openRtcPeers > 0 || openDataChannels > 0) {
      remoteControl = true;
    }

    var transportActive = (openEventSources > 0) ||
      (openRtcPeers > 0) ||
      (openDataChannels > 0) ||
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
        frame: frameRole,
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

  // Report Angular SPA route changes from top frame so MainActivity tracks current URL
  var lastReportedUrl = '';
  function reportUrl() {
    if (!isTop) return;
    var href = location.href || '';
    if (href && href !== lastReportedUrl) {
      lastReportedUrl = href;
      post({ type: 'ag_url', tab: 'antigravity', url: href });
    }
  }
  if (isTop) {
    try {
      var origPush = history.pushState;
      if (typeof origPush === 'function') {
        history.pushState = function () {
          var r = origPush.apply(this, arguments);
          setTimeout(reportUrl, 50);
          return r;
        };
      }
      var origReplace = history.replaceState;
      if (typeof origReplace === 'function') {
        history.replaceState = function () {
          var r = origReplace.apply(this, arguments);
          setTimeout(reportUrl, 50);
          return r;
        };
      }
      window.addEventListener('popstate', function () {
        setTimeout(reportUrl, 50);
      });
    } catch (e) {}
  }

  function start() {
    reportUrl();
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
