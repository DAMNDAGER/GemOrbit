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

  // ---- Signal 2: Structural & Semantic DOM State Observer (zero setInterval)
  var RE_STOP_BTN = /(?:^|\b)(?:stop(?:\s+generating|\s+response|\s+task)?|abort|cancel\s+(?:generation|task|run)|停止生成|停止响应|停止|中止)(?:\b|$)/i;
  var RE_RUNNING_TXT = /^(?:running|thinking|working|executing|planning|generating|in\s+progress|运行中|执行中|思考中|处理中|生成中|進行中)$/i;
  var RE_REMOTE_ON = /(?:remote\s+control.{0,24}(?:connected|live|active)|disconnect\s+remote|已连接.{0,12}远程|断开远程)/i;

  // Approval & confirmation detection (unanchored so custom labels like "批准测试申请" or "Run command" match)
  var RE_APPROVE_ACTION = /(?:allow|approve|confirm|accept|permit|proceed|run(?:\s+command)?|continue|submit|yes|允许|批准|确认|同意|运行|执行|继续|提交|通过|允許|確認)/i;
  var RE_REJECT_ACTION = /(?:reject|deny|cancel|decline|dismiss|skip|refuse|no|拒绝|取消|跳过|放弃|不批准|不同意|不允许|拒絕|跳過)/i;
  var RE_SUBMIT_BTN = /^(?:submit|send|confirm|apply|ok|done|提交|确认|确定|完成|發送)$/i;
  var RE_OTHER_OPTION = /^(?:other|custom|type\s+your\s+own|其他|自定义|自訂)(?:\.{0,3}|\s*[:：]?)$/i;
  var RE_NEEDS_YOU = /(?:needs\s+you|waiting\s+for\s+(?:you|approval|confirmation)|action\s+required|approval\s+required|permission\s+required|requesting\s+permission|等待确认|需要你|待确认|确认申请|请求授权|需要授权|手动确认|等待授權|需要您)/i;
  var RE_RESOLVED_CARD = /(?:已收到你的确认|已批准|已拒绝|已取消|已跳过|confirmed|approved|rejected|denied|cancelled|skipped)/i;

  // Standard UI buttons to ignore when looking for approval cards
  var RE_IGNORE_BTN = /^(?:copy|copied|retry|regenerate|share|edit|send|attach|upload|voice|mic|microphone|new\s+chat|settings|help|close|back|menu|expand|collapse|show\s+more|show\s+less|more|thumbs?\s+(?:up|down)|good\s+response|bad\s+response|sign\s+out|feedback|download|fullscreen|复制|已复制|重试|重新生成|分享|编辑|发送|上传|附件|语音|新对话|新建对话|设置|帮助|关闭|返回|菜单|展开|收起|更多|反馈|下载|全屏)$/i;

  // Active timer / waiting patterns (strictly tail-scoped so historical "Timed 10s" never sticks)
  var RE_TIMED_CHIP = /\b(?:timed|timer|scheduled|sleeping)\s+(\d+)\s*([smh])\b/i;
  var RE_WAITING_ACTIVE = /(?:timer\s+running|waiting\s+for\s+(?:timer|wakeup|schedule|background|task)|sleeping\s+for|countdown|计时中|定时中|等待定时|等待唤醒|后台等待|倒计时)/i;

  var lastStateSig = '';
  var scanTimer = 0;
  var waitLeaseTimer = 0;
  var cardSeq = 0;
  var activeCardEl = null;
  var activeCardId = '';
  var activeSubmitBtnId = '';
  var activeCardActions = {}; // actionId -> label

  // Track the most recently seen static timer chip (e.g. "Timed 10s") with a bounded lease & tail-growth guard
  var trackedWaitEl = null;
  var trackedWaitUntilTs = 0;
  var trackedWaitTailLen = 0;

  function norm(s) {
    return (s || '').replace(/\s+/g, ' ').trim();
  }

  function isVisible(el) {
    if (!el || !el.isConnected) return false;
    var r = el.getBoundingClientRect();
    if (r.width <= 0 || r.height <= 0) return false;
    var cs = getComputedStyle(el);
    return cs.display !== 'none' && cs.visibility !== 'hidden' && parseFloat(cs.opacity || '1') > 0.05;
  }

  function isDisabled(el) {
    if (!el) return true;
    if (el.disabled) return true;
    if (el.getAttribute('aria-disabled') === 'true') return true;
    var cls = typeof el.className === 'string' ? el.className : '';
    return /\bdisabled\b/i.test(cls);
  }

  function isChromeArea(el) {
    if (!el || !el.closest) return false;
    if (el.closest('[role="dialog"],[role="alertdialog"]')) return false;
    return !!el.closest('nav,header,aside,[role="navigation"],[role="menubar"],[role="banner"],[role="tablist"]');
  }

  function stripOptionPrefix(s) {
    return norm(s).replace(/^\d+\s*[.)、:：]\s*/, '').trim();
  }

  function isIgnoredButton(el, txt, lbl) {
    var t = norm(txt);
    var l = norm(lbl);
    if (!t && !l) return true;
    if (t && RE_IGNORE_BTN.test(t)) return true;
    if (!t && l && RE_IGNORE_BTN.test(l)) return true;
    if (el.closest && el.closest('[role="toolbar"],.code-block-decoration,pre,code')) return true;
    return false;
  }

  function getDocTailLength() {
    var root = document.querySelector('main,[role="main"]') || document.body;
    if (!root) return 0;
    return (root.textContent || '').length;
  }

  function isNearConversationTail(el) {
    if (!el || !el.isConnected) return false;
    var r = el.getBoundingClientRect();
    var vh = window.innerHeight || 720;
    // Must be in the lower region or close to the bottom of the main scroll container
    var root = el.closest('main,[role="main"],[class*="scroll" i]') || document.body;
    if (root) {
      var rr = root.getBoundingClientRect();
      // If root scrolls, check distance from scroll bottom; otherwise check distance from root bottom
      if (root.scrollHeight > root.clientHeight + 40) {
        var elBottomInScroll = (r.bottom - rr.top) + root.scrollTop;
        var distFromEnd = root.scrollHeight - elBottomInScroll;
        return distFromEnd <= 320;
      }
      return (rr.bottom - r.bottom) <= 320;
    }
    return r.bottom >= vh * 0.35;
  }

  function parseDurationMs(text) {
    var m = RE_TIMED_CHIP.exec(text || '');
    if (!m) return 0;
    var n = parseInt(m[1], 10);
    if (!n || n <= 0) return 0;
    var u = (m[2] || 's').toLowerCase();
    var ms = u === 'h' ? n * 3600000 : (u === 'm' ? n * 60000 : n * 1000);
    return Math.min(ms, 10 * 60 * 1000); // cap at 10m
  }

  function hasActiveSpinner(container) {
    if (!container || !container.querySelector) return false;
    var sp = container.querySelector('[aria-busy="true"],[role="progressbar"],[class*="animate-spin" i],[class*="animate-pulse" i],[class*="spinner" i],mat-spinner,mat-progress-spinner');
    return !!(sp && isVisible(sp));
  }

  function detectActiveWaiting(running, needsYou) {
    if (needsYou) {
      trackedWaitEl = null;
      trackedWaitUntilTs = 0;
      return false;
    }
    var now = Date.now();
    var root = document.querySelector('main,[role="main"]') || document.body;
    if (!root) return false;
    var tailLen = (root.textContent || '').length;

    // 1. Check existing tracked static wait chip: clear immediately if expired, detached, no longer at tail, or significant new output arrived after it
    if (trackedWaitEl) {
      var grewSignificantly = tailLen > trackedWaitTailLen + 45;
      if (!trackedWaitEl.isConnected || !isVisible(trackedWaitEl) || !isNearConversationTail(trackedWaitEl)
          || grewSignificantly || (trackedWaitUntilTs > 0 && now >= trackedWaitUntilTs)) {
        trackedWaitEl = null;
        trackedWaitUntilTs = 0;
      } else {
        return true;
      }
    }

    // 2. Scan bottom-up (tail-first, capped at last 90 candidate nodes) for active timer/waiting chips
    var cands = root.querySelectorAll('[role="status"],[data-status],button,code,span,div');
    var startIdx = Math.max(0, cands.length - 90);
    for (var i = cands.length - 1; i >= startIdx; i--) {
      var el = cands[i];
      if (!el || el.childElementCount > 3 || isChromeArea(el) || !isVisible(el)) continue;
      var txt = norm(el.textContent);
      if (!txt || txt.length > 72) continue;

      var isTimedChip = RE_TIMED_CHIP.test(txt);
      var isWaitingTxt = RE_WAITING_ACTIVE.test(txt);
      if (!isTimedChip && !isWaitingTxt) continue;
      if (!isNearConversationTail(el)) continue;

      var card = el.closest('[class*="card" i],[class*="chip" i],[class*="tool" i],[class*="step" i],[role="status"]') || el.parentElement;
      // If the enclosing card already shows a spinner or an enabled cancel/stop button, it's unambiguously active!
      if (card && hasActiveSpinner(card)) {
        return true;
      }
      if (card && card.querySelector) {
        var cancelBtn = card.querySelector('button[aria-label*="cancel" i],button[aria-label*="stop" i],button[aria-label*="取消"],button[aria-label*="停止"]');
        if (cancelBtn && isVisible(cancelBtn) && !isDisabled(cancelBtn)) {
          return true;
        }
      }

      // Static timer chip (like `Timed 10s`): only latch when we just saw it while running/transitioning and never re-latch the same historical element
      if (isTimedChip && !el.__gemOrbitWaitSeen) {
        el.__gemOrbitWaitSeen = true;
        var durMs = parseDurationMs(txt);
        if (durMs > 0) {
          trackedWaitEl = el;
          trackedWaitTailLen = tailLen;
          // Lease = timer duration + 12s grace for wakeup, automatically cleared earlier if new output/approval arrives
          trackedWaitUntilTs = now + durMs + 12000;
          clearTimeout(waitLeaseTimer);
          waitLeaseTimer = setTimeout(function () {
            waitLeaseTimer = 0;
            inspectAntigravity();
          }, durMs + 12500);
          return true;
        }
      }
    }
    return false;
  }

  function extractPromptText(container) {
    if (!container) return '';
    // Prefer heading, legend, question paragraph, or first meaningful text line
    var heading = container.querySelector('h1,h2,h3,h4,legend,[role="heading"],p,[class*="title" i],[class*="question" i],[class*="prompt" i]');
    if (heading && isVisible(heading)) {
      var ht = norm(heading.textContent);
      if (ht && ht.length >= 2) return ht.slice(0, 96);
    }
    var raw = norm(container.textContent);
    return raw.slice(0, 96);
  }

  function buildApprovalPayload(container, rawButtons, isMultiSelect, hasTextInput, submitBtn) {
    if (container !== activeCardEl) {
      cardSeq++;
      activeCardEl = container;
      activeCardId = 'ag-card-' + cardSeq;
    }
    activeCardActions = {};
    activeSubmitBtnId = '';

    if (submitBtn && submitBtn.isConnected && !isDisabled(submitBtn)) {
      activeSubmitBtnId = 'ag-act-' + cardSeq + '-submit';
      submitBtn.setAttribute('data-gemorbit-act-id', activeSubmitBtnId);
    }

    var actions = [];
    var allLabelsShort = true;
    for (var i = 0; i < rawButtons.length; i++) {
      var btn = rawButtons[i];
      var rawLbl = norm(btn.textContent) || norm(btn.getAttribute('aria-label'));
      var cleanLbl = stripOptionPrefix(rawLbl);
      if (!cleanLbl) continue;
      if (RE_OTHER_OPTION.test(cleanLbl)) {
        // Skip "Other" free-text option from quick action buttons
        continue;
      }
      var actId = 'ag-act-' + cardSeq + '-' + actions.length;
      btn.setAttribute('data-gemorbit-act-id', actId);
      activeCardActions[actId] = cleanLbl;
      var kind = RE_REJECT_ACTION.test(cleanLbl) ? 'secondary' : 'primary';
      if (cleanLbl.length > 18) allLabelsShort = false;
      actions.push({ id: actId, label: cleanLbl, kind: kind });
    }

    var canQuickAct = !isMultiSelect
      && !hasTextInput
      && actions.length >= 1
      && actions.length <= 3
      && allLabelsShort;

    return {
      cardId: activeCardId,
      frame: frameRole,
      prompt: extractPromptText(container),
      multiSelect: !!isMultiSelect,
      canQuickAct: canQuickAct,
      actions: canQuickAct ? actions : []
    };
  }

  function findActionableButtons(container) {
    var nodes = container.querySelectorAll('button,[role="button"],[role="radio"],[role="option"]');
    var out = [];
    for (var i = 0; i < nodes.length; i++) {
      var el = nodes[i];
      if (!isVisible(el) || isDisabled(el) || isChromeArea(el)) continue;
      var txt = norm(el.textContent);
      var lbl = norm(el.getAttribute('aria-label'));
      if (isIgnoredButton(el, txt, lbl)) continue;
      // Avoid nested duplicate clickable elements
      if (el.parentElement && el.parentElement.closest('button,[role="button"],[role="radio"]') && container.contains(el.parentElement.closest('button,[role="button"],[role="radio"]'))) {
        continue;
      }
      var labelText = txt || lbl;
      if (labelText.length > 80) continue;
      out.push(el);
    }
    return out;
  }

  function detectApprovalCard() {
    if (!document.body) return null;

    // 1. Check open dialogs / alertdialogs first
    var dialogs = document.querySelectorAll('[role="dialog"],[role="alertdialog"]');
    for (var d = dialogs.length - 1; d >= 0; d--) {
      var dlg = dialogs[d];
      if (!isVisible(dlg)) continue;
      var dlgBtns = findActionableButtons(dlg);
      if (dlgBtns.length < 1 || dlgBtns.length > 6) continue;
      var hasPos = false;
      var hasNeg = false;
      var dlgText = norm(dlg.textContent);
      for (var db = 0; db < dlgBtns.length; db++) {
        var dt = norm(dlgBtns[db].textContent) + ' ' + norm(dlgBtns[db].getAttribute('aria-label'));
        if (RE_APPROVE_ACTION.test(dt)) hasPos = true;
        if (RE_REJECT_ACTION.test(dt)) hasNeg = true;
      }
      if ((hasPos && hasNeg) || (hasPos && RE_NEEDS_YOU.test(dlgText))) {
        var hasTextIn = !!dlg.querySelector('input[type="text"],textarea');
        var isMulti = dlg.querySelectorAll('input[type="checkbox"],[role="checkbox"]').length >= 2;
        return buildApprovalPayload(dlg, dlgBtns, isMulti, hasTextIn, null);
      }
    }

    // 2. Check radiogroups / structured ask_question cards near the bottom of the conversation
    var radioGroups = document.querySelectorAll('[role="radiogroup"],form');
    for (var rg = radioGroups.length - 1; rg >= 0; rg--) {
      var grp = radioGroups[rg];
      if (isChromeArea(grp) || !isVisible(grp) || !isNearConversationTail(grp)) continue;
      var radios = grp.querySelectorAll('[role="radio"],input[type="radio"]');
      var enabledRadios = [];
      for (var r = 0; r < radios.length; r++) {
        if (!isDisabled(radios[r]) && isVisible(radios[r])) enabledRadios.push(radios[r]);
      }
      if (enabledRadios.length >= 1 && enabledRadios.length <= 6) {
        var card = grp.closest('[class*="card" i],[class*="question" i],[class*="approval" i],[class*="prompt" i],section,article') || grp.parentElement || grp;
        var submitBtn = null;
        var cardBtns = findActionableButtons(card);
        for (var cb = 0; cb < cardBtns.length; cb++) {
          var bt = norm(cardBtns[cb].textContent);
          if (RE_SUBMIT_BTN.test(bt)) {
            submitBtn = cardBtns[cb];
            break;
          }
        }
        var optionBtns = enabledRadios.map(function (rad) {
          return rad.closest('label,button,[role="radio"]') || rad;
        });
        var hasFreeInput = !!card.querySelector('input[type="text"]:not([placeholder*="Other" i]):not([placeholder*="其他"]),textarea');
        return buildApprovalPayload(card, optionBtns, false, hasFreeInput, submitBtn);
      }
    }

    // 3. Scan actionable buttons bottom-up in the tail of the conversation to find approval/choice cards
    var allBtns = document.querySelectorAll('button,[role="button"]');
    var checkedContainers = [];
    var minIdx = Math.max(0, allBtns.length - 60);
    for (var i = allBtns.length - 1; i >= minIdx; i--) {
      var b = allBtns[i];
      if (isChromeArea(b) || !isVisible(b) || isDisabled(b)) continue;
      if (!isNearConversationTail(b)) continue;
      var btTxt = norm(b.textContent);
      var btLbl = norm(b.getAttribute('aria-label'));
      if (isIgnoredButton(b, btTxt, btLbl)) continue;

      // Walk up 1-3 levels to find the enclosing action bar / card
      var container = b.parentElement;
      for (var depth = 0; depth < 3 && container && container !== document.body; depth++) {
        if (checkedContainers.indexOf(container) >= 0) break;
        var cBtns = findActionableButtons(container);
        if (cBtns.length >= 1 && cBtns.length <= 6) {
          checkedContainers.push(container);
          // Skip containers that are huge page wrappers
          var cr = container.getBoundingClientRect();
          if (cr.height > (window.innerHeight || 720) * 0.72) break;

          var posCount = 0;
          var negCount = 0;
          var hasOther = false;
          var hasNumbered = false;
          var submitCandidate = null;
          var optionButtons = [];

          for (var k = 0; k < cBtns.length; k++) {
            var kb = cBtns[k];
            var kt = norm(kb.textContent);
            var kl = norm(kb.getAttribute('aria-label'));
            var combined = kt + ' ' + kl;
            if (RE_APPROVE_ACTION.test(combined)) posCount++;
            if (RE_REJECT_ACTION.test(combined)) negCount++;
            if (RE_OTHER_OPTION.test(kt)) hasOther = true;
            if (/^\d+\s*[.)、]/.test(kt)) hasNumbered = true;
            if (RE_SUBMIT_BTN.test(kt) && cBtns.length >= 3) {
              submitCandidate = kb;
            } else {
              optionButtons.push(kb);
            }
          }

          var cardText = norm(container.textContent);
          var looksLikePair = (cBtns.length >= 2 && posCount >= 1 && negCount >= 1);
          var looksLikeChoiceCard = (cBtns.length >= 2 && (hasOther || hasNumbered || !!submitCandidate) && optionButtons.length >= 1);
          var looksLikeSemanticCard = posCount >= 1 && RE_NEEDS_YOU.test(cardText) && !RE_RESOLVED_CARD.test(cardText);

          if ((looksLikePair || looksLikeChoiceCard || looksLikeSemanticCard) && !(RE_RESOLVED_CARD.test(cardText) && !looksLikePair && !looksLikeChoiceCard)) {
            var isMultiSel = container.querySelectorAll('input[type="checkbox"],[role="checkbox"]').length >= 2;
            var hasReqInput = !!container.querySelector('input[type="text"][required],textarea[required]');
            var finalBtns = submitCandidate ? optionButtons : cBtns;
            return buildApprovalPayload(container, finalBtns, isMultiSel, hasReqInput, submitCandidate);
          }
          break;
        }
        container = container.parentElement;
      }
    }

    return null;
  }

  function inspectAntigravity() {
    if (!document.body) return;
    var remoteControl = false;
    var running = false;
    var needsYou = false;
    var approval = null;

    // 1. Detect active approval / confirmation card (top priority)
    approval = detectApprovalCard();
    if (approval) {
      needsYou = true;
    }

    // 2. Check buttons for Stop/Cancel (Running) & Remote Control badges
    var btns = document.querySelectorAll('button,[role="button"]');
    var btnStart = Math.max(0, btns.length - 80);
    for (var i = btns.length - 1; i >= btnStart; i--) {
      var b = btns[i];
      if (!isVisible(b) || isDisabled(b)) continue;
      // Do not treat an approval card's Cancel/Reject button as a running Stop button
      if (activeCardEl && activeCardEl.contains(b)) continue;
      var txt = norm(b.textContent);
      var lbl = norm(b.getAttribute('aria-label'));
      if (!running && ((txt && txt.length <= 24 && RE_STOP_BTN.test(txt)) ||
          (lbl && lbl.length <= 32 && RE_STOP_BTN.test(lbl)))) {
        running = true;
      }
      if (!remoteControl && RE_REMOTE_ON.test(txt + ' ' + lbl)) {
        remoteControl = true;
      }
    }

    // 3. Check progress indicators & semantic status badges (tail-first, no raw <span> flood)
    if (!running) {
      var busy = document.querySelector('[aria-busy="true"],[role="progressbar"]');
      if (busy && isVisible(busy) && !isChromeArea(busy)) running = true;
    }

    var statusNodes = document.querySelectorAll('[role="status"],[role="alert"],[data-status],[class*="status" i],[class*="badge" i]');
    var stStart = Math.max(0, statusNodes.length - 60);
    for (var j = statusNodes.length - 1; j >= stStart; j--) {
      var el = statusNodes[j];
      if (!el || el.childElementCount > 3 || !isVisible(el)) continue;
      var t = norm(el.textContent);
      if (!t || t.length > 72) continue;
      if (!needsYou && RE_NEEDS_YOU.test(t) && isNearConversationTail(el)) {
        needsYou = true;
        approval = {
          cardId: 'ag-semantic',
          frame: frameRole,
          prompt: t,
          multiSelect: false,
          canQuickAct: false,
          actions: []
        };
      }
      if (!running && RE_RUNNING_TXT.test(t) && isNearConversationTail(el)) {
        running = true;
      }
      if (!remoteControl && RE_REMOTE_ON.test(t)) {
        remoteControl = true;
      }
    }

    if (!needsYou) {
      activeCardEl = null;
      activeCardId = '';
      activeSubmitBtnId = '';
      activeCardActions = {};
    }

    // 4. Detect active timer / scheduled waiting state (never stuck on history)
    var waiting = detectActiveWaiting(running, needsYou);

    if (openRtcPeers > 0 || openDataChannels > 0) {
      remoteControl = true;
    }

    var transportActive = (openEventSources > 0) ||
      (openRtcPeers > 0) ||
      (openDataChannels > 0) ||
      (openSockets > 0 && (Date.now() - lastSocketActivityTs < 45000));

    var sig = JSON.stringify({
      rc: remoteControl,
      run: running,
      wait: waiting,
      ny: needsYou,
      tr: transportActive,
      ap: approval ? (approval.cardId + '|' + approval.prompt + '|' + approval.actions.map(function (a) { return a.id + ':' + a.label; }).join(',')) : ''
    });

    if (sig !== lastStateSig) {
      lastStateSig = sig;
      post({
        type: 'tab_state',
        tab: 'antigravity',
        frame: frameRole,
        remoteControl: remoteControl,
        running: running,
        waiting: waiting,
        needsYou: needsYou,
        transportActive: transportActive,
        approval: approval
      });
    }
  }

  function scheduleInspect() {
    if (scanTimer) return;
    scanTimer = setTimeout(function () {
      scanTimer = 0;
      inspectAntigravity();
    }, 600);
  }

  // ---- Bidirectional Quick-Action Click Handler (via JavaScriptReplyProxy)
  function findElementByActId(actId) {
    if (!actId || !/^ag-act-\d+-(?:\d+|submit)$/.test(actId)) return null;
    return document.querySelector('[data-gemorbit-act-id="' + actId + '"]');
  }

  function handleQuickClick(msg) {
    var cardId = msg.cardId || '';
    var actionId = msg.actionId || '';
    var el = findElementByActId(actionId);
    if (!el || !el.isConnected || !isVisible(el) || isDisabled(el)) {
      post({
        type: 'click_action_result',
        tab: 'antigravity',
        frame: frameRole,
        ok: false,
        cardId: cardId,
        actionId: actionId,
        label: activeCardActions[actionId] || ''
      });
      return;
    }

    var label = activeCardActions[actionId] || stripOptionPrefix(el.textContent || el.getAttribute('aria-label') || '');
    try {
      el.click();
      // If this was a radio/option in a form with a separate Submit button, auto-click Submit shortly after
      if (activeSubmitBtnId && activeSubmitBtnId !== actionId) {
        var subId = activeSubmitBtnId;
        setTimeout(function () {
          try {
            var subEl = findElementByActId(subId);
            if (subEl && subEl.isConnected && isVisible(subEl) && !isDisabled(subEl)) {
              subEl.click();
            }
          } catch (e) {}
        }, 120);
      }
      post({
        type: 'click_action_result',
        tab: 'antigravity',
        frame: frameRole,
        ok: true,
        cardId: cardId,
        actionId: actionId,
        label: label
      });
      setTimeout(inspectAntigravity, 260);
    } catch (e) {
      post({
        type: 'click_action_result',
        tab: 'antigravity',
        frame: frameRole,
        ok: false,
        cardId: cardId,
        actionId: actionId,
        label: label
      });
    }
  }

  var bridgeRegistered = false;
  function registerBridgeListener() {
    var b = window.gemOrbitBridge;
    if (!b || bridgeRegistered) return;
    bridgeRegistered = true;
    try {
      b.onmessage = function (ev) {
        try {
          var m = JSON.parse(ev.data);
          if (m && m.type === 'click_action') {
            handleQuickClick(m);
          }
        } catch (e) {}
      };
    } catch (e) {}
    post({ type: 'bridge_hello', tab: 'antigravity', frame: frameRole });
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
    registerBridgeListener();
    reportUrl();
    inspectAntigravity();
    document.addEventListener('visibilitychange', inspectAntigravity);
    if (document.documentElement) {
      new MutationObserver(scheduleInspect).observe(document.documentElement, {
        childList: true,
        subtree: true,
        attributes: true,
        attributeFilter: ['aria-busy', 'aria-label', 'aria-disabled', 'disabled', 'data-status', 'class']
      });
    }
  }

  registerBridgeListener();
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start);
  else start();
})();
