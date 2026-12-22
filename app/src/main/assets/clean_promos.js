(function () {
  'use strict';
  if (window.top !== window || window.__glpCleanPromos) return;
  if (location.origin !== 'https://gemini.google.com') return;
  window.__glpCleanPromos = true;

  var HIDDEN_ATTR = 'data-glp-hidden';

  // Layer 1: Zero-flash CSS rules injected at document_start for unambiguous app-download promos
  var CSS = [
    '[' + HIDDEN_ATTR + '="1"]{display:none!important}',
    'a[href*="play.google.com/store/apps/details?id=com.google.android.apps.bard"],',
    'a[href*="gemini.google.com/app/download"],',
    'a[href*="g.co/gemini/app"],',
    'app-download-banner,',
    'mobile-app-download-banner,',
    'get-app-banner,',
    'download-app-banner,',
    'open-in-app-banner,',
    'mobile-app-upsell-banner,',
    '[data-test-id="app-download-button"],',
    '[data-test-id="download-app-button"],',
    '[data-test-id="get-app-button"],',
    '[data-test-id="app-download-banner"],',
    '[data-test-id="mobile-app-download-banner"],',
    '[data-test-id="open-in-app-banner"],',
    '[data-test-id="mobile-app-upsell-banner"]{display:none!important}'
  ].join('\n');

  function injectCss() {
    try {
      var sheet = new CSSStyleSheet();
      sheet.replaceSync(CSS);
      if (document.adoptedStyleSheets.indexOf(sheet) < 0) {
        document.adoptedStyleSheets = Array.prototype.slice.call(document.adoptedStyleSheets).concat([sheet]);
      }
      return;
    } catch (e) {}
    var root = document.head || document.documentElement;
    if (!root) return;
    var st = document.createElement('style');
    st.textContent = CSS;
    root.appendChild(st);
  }

  injectCss();

  // ---- Lightweight promo cleaner (WeakSet-cached: each element checked once, zero scroll reflow jank)
  var RE_APP_BTN = /^(?:(?:download|get|install|try)\s+(?:the\s+)?(?:gemini\s+)?app|open\s+in\s+(?:the\s+)?(?:gemini\s+)?app|(?:下载|获取|安装|试用)\s*(?:gemini\s*)?(?:应用|app|客户端)|在\s*(?:gemini\s*)?(?:应用|app)中打开|(?:下載|取得|安裝|試用)\s*(?:gemini\s*)?(?:應用程式|app)|在\s*(?:gemini\s*)?(?:應用程式|app)中開啟)$/i;
  var RE_GENERIC_CTA = /^(?:open|get|install|download|try|打开|下载|安装|获取|立即下载|去打开|開啟|下載|安裝|取得)$/i;
  var RE_PROMO_COPY = /(?:(?:get|download|install|try|open|use)\s+(?:the\s+)?gemini\s+app|open\s+in\s+(?:the\s+)?app|better\s+in\s+the\s+app|(?:下载|获取|安装|使用|打开|体验).{0,14}(?:gemini.{0,6})?(?:应用|app|客户端)|(?:下載|取得|安裝|使用|開啟).{0,14}(?:gemini.{0,6})?(?:應用程式|app))/i;
  var RE_APP_HREF = /(?:play\.google\.com\/store\/apps\/details\?id=com\.google\.android\.apps\.bard|gemini\.google\.com\/app\/download|g\.co\/gemini\/app|goo\.gle\/gemini)/i;
  var RE_BANNER_HINT = /(?:banner|upsell|promo|app[-_]?download|download[-_]?app|open[-_]?in[-_]?app|get[-_]?app)/i;

  var PROTECTED_SELECTOR = [
    'model-response',
    'user-query',
    'conversation-container',
    'chat-window',
    'rich-textarea',
    'input-area-v2',
    '.ql-editor',
    '.conversation-list',
    '.mat-drawer-inner-container',
    'a[href*="/SignOutOptions"]'
  ].join(',');

  var NEVER_HIDE_TAGS = /^(html|body|main|nav|aside|header|form|chat-window|bard-sidenav|bard-sidenav-container|mat-sidenav|mat-sidenav-container|mat-drawer|mat-drawer-container)$/i;
  var seenNodes = typeof WeakSet !== 'undefined' ? new WeakSet() : null;

  function norm(s) {
    return (s || '').replace(/\s+/g, ' ').trim();
  }

  function isVisible(el) {
    if (!el || !el.isConnected) return false;
    var r = el.getBoundingClientRect();
    if (r.width <= 0 || r.height <= 0) return false;
    var cs = getComputedStyle(el);
    return cs.display !== 'none' && cs.visibility !== 'hidden' && cs.opacity !== '0';
  }

  function isInsideProtectedContent(el) {
    if (!el || !el.closest) return true;
    return !!el.closest('model-response,user-query,rich-textarea,.ql-editor,.conversation-list');
  }

  function isProtectedContainer(el) {
    if (!el || el.nodeType !== 1) return true;
    if (NEVER_HIDE_TAGS.test(el.tagName)) return true;
    if (el.getAttribute('href') && el.getAttribute('href').indexOf('/SignOutOptions') >= 0) return true;
    if (el.querySelector && el.querySelector(PROTECTED_SELECTOR)) return true;
    return false;
  }

  function isBlueish(el) {
    try {
      var bg = getComputedStyle(el).backgroundColor;
      var m = bg && bg.match(/[\d.]+/g);
      if (!m || m.length < 3) return false;
      if (m.length >= 4 && +m[3] < 0.35) return false;
      var r = +m[0], g = +m[1], b = +m[2];
      return b > 110 && b > r + 24 && b >= g;
    } catch (e) {
      return false;
    }
  }

  function hasBannerHint(el) {
    var role = el.getAttribute('role') || '';
    if (role === 'banner' || role === 'alert' || role === 'status') return true;
    var tag = el.tagName || '';
    var cls = typeof el.className === 'string' ? el.className : '';
    var tid = el.getAttribute('data-test-id') || el.getAttribute('data-testid') || '';
    return RE_BANNER_HINT.test(tag) || RE_BANNER_HINT.test(cls) || RE_BANNER_HINT.test(tid);
  }

  function hasDismissButton(el) {
    return !!el.querySelector('button[aria-label*="close" i],button[aria-label*="dismiss" i],button[aria-label*="关闭"],button[aria-label*="關閉"],[data-test-id*="close" i],[data-test-id*="dismiss" i]');
  }

  function hideNode(el) {
    if (!el || el.getAttribute(HIDDEN_ATTR) === '1') return;
    if (isProtectedContainer(el)) return;
    var r = el.getBoundingClientRect();
    if (r.height > 140) return;
    el.setAttribute(HIDDEN_ATTR, '1');
  }

  function tryHideEnclosingBanner(btn, requirePromoCopy) {
    var vw = window.innerWidth || 360;
    var vh = window.innerHeight || 640;
    var p = btn.parentElement;
    for (var depth = 0; depth < 4 && p && p !== document.body && p !== document.documentElement; depth++, p = p.parentElement) {
      if (p.getAttribute(HIDDEN_ATTR) === '1') return true;
      if (isProtectedContainer(p)) break;
      var r = p.getBoundingClientRect();
      if (r.height < 28 || r.height > 130) continue;
      if (r.width < vw * 0.6) continue;
      if (!(r.top <= 140 || r.bottom >= vh - 140)) continue;
      var text = norm(p.textContent);
      if (text.length > 160) continue;
      var copyOk = RE_PROMO_COPY.test(text);
      if (requirePromoCopy && !copyOk) continue;
      if (copyOk || isBlueish(p) || hasBannerHint(p) || hasDismissButton(p)) {
        hideNode(p);
        return true;
      }
    }
    return false;
  }

  var scrolling = false;
  var scrollEndTimer = 0;
  function onScrollActivity() {
    scrolling = true;
    clearTimeout(scrollEndTimer);
    scrollEndTimer = setTimeout(function () { scrolling = false; }, 350);
  }

  function scan() {
    if (!document.body || document.hidden || scrolling) return;
    var nodes = document.querySelectorAll('a,button,[role="button"]');
    var vh = window.innerHeight || 640;
    for (var i = 0; i < nodes.length; i++) {
      var el = nodes[i];
      if (seenNodes && seenNodes.has(el)) continue;
      if (el.getAttribute(HIDDEN_ATTR) === '1') {
        if (seenNodes) seenNodes.add(el);
        continue;
      }
      if (isInsideProtectedContent(el)) {
        if (seenNodes) seenNodes.add(el);
        continue;
      }
      var href = el.tagName === 'A' ? (el.getAttribute('href') || '') : '';
      var text = norm(el.textContent);
      var label = norm(el.getAttribute('aria-label'));

      var isDirectAppCta =
        (href && RE_APP_HREF.test(href)) ||
        (text.length > 0 && text.length <= 32 && RE_APP_BTN.test(text)) ||
        (label.length > 0 && label.length <= 48 && RE_APP_BTN.test(label));

      if (isDirectAppCta) {
        if (!tryHideEnclosingBanner(el, false)) {
          hideNode(el);
        }
        if (seenNodes) seenNodes.add(el);
        continue;
      }

      if (text.length > 0 && text.length <= 16 && RE_GENERIC_CTA.test(text)) {
        var r = el.getBoundingClientRect();
        if (r.width > 0 && r.height > 0) {
          if (r.top <= 140 || r.bottom >= vh - 140) {
            tryHideEnclosingBanner(el, true);
          }
          if (seenNodes) seenNodes.add(el);
        }
        continue;
      }

      if (text.length > 0 || label.length > 0 || href.length > 0) {
        if (seenNodes) seenNodes.add(el);
      }
    }
  }

  var scanTimer = 0;
  function scheduleScan() {
    if (scanTimer || scrolling) return;
    scanTimer = setTimeout(function () {
      scanTimer = 0;
      scan();
    }, 650);
  }

  // ---- Class-independent Mobile Sidebar & Settings Popup Auto-Collapse (supports classic & new Agent UI)

  function isNarrowScreen() {
    return window.matchMedia('(max-width: 840px)').matches;
  }

  function isLeftOverlayPanel(el, vw, vh) {
    if (!el || el === document.body || el === document.documentElement) return false;
    var r = el.getBoundingClientRect();
    if (r.left > 20 || r.top > 24) return false;
    if (r.width < vw * 0.45 || r.width > vw * 0.96) return false;
    if (r.height < vh * 0.72) return false;
    var cs = getComputedStyle(el);
    return cs.display !== 'none' && cs.visibility !== 'hidden' && cs.opacity !== '0';
  }

  function findOpenSidebar() {
    if (!isNarrowScreen()) return null;
    var vw = window.innerWidth || 360;
    var vh = window.innerHeight || 640;

    // 1. Known drawer / navigation elements
    var known = document.querySelectorAll('.mat-drawer-opened,bard-sidenav,mat-sidenav,mat-drawer,nav,aside,[role="navigation"],[data-test-id*="side" i]');
    for (var i = 0; i < known.length; i++) {
      if (isLeftOverlayPanel(known[i], vw, vh)) return known[i];
    }

    // 2. Geometric fallback for the redesigned Agent sidebar (left-docked overlay panel containing avatar/settings or search+close header)
    var anchors = document.querySelectorAll('a[href*="/SignOutOptions"],button[aria-label*="close" i],button[aria-label*="关闭"],button[aria-label*="收起"],button[aria-label*="關閉"]');
    for (var j = 0; j < anchors.length; j++) {
      var cur = anchors[j];
      if (!isVisible(cur)) continue;
      for (var d = 0; d < 10 && cur && cur !== document.body; d++, cur = cur.parentElement) {
        if (isLeftOverlayPanel(cur, vw, vh)) return cur;
      }
    }
    return null;
  }

  function findOpenFloatingMenus() {
    var out = [];
    var vw = window.innerWidth || 360;
    var vh = window.innerHeight || 640;
    var cands = document.querySelectorAll('.cdk-overlay-pane [role="menu"],.cdk-overlay-pane .mat-mdc-menu-panel,.cdk-overlay-pane [role="listbox"],[role="menu"]');
    for (var i = 0; i < cands.length; i++) {
      var m = cands[i];
      if (!isVisible(m)) continue;
      var r = m.getBoundingClientRect();
      if (r.width >= 120 && r.height >= 40 && r.width <= vw * 0.96 && r.height <= vh * 0.96) {
        if (out.indexOf(m) < 0) out.push(m);
      }
    }
    return out;
  }

  function findSidebarCloseBtn(panel) {
    if (!panel) return null;
    var pr = panel.getBoundingClientRect();
    // 1. Semantic close/collapse button inside sidebar
    var semantic = panel.querySelectorAll('button[aria-label*="close" i],button[aria-label*="collapse" i],button[aria-label*="关闭"],button[aria-label*="收起"],button[aria-label*="關閉"],button[aria-label*="收合"],[data-test-id*="close" i],[data-test-id="side-nav-menu-button"]');
    for (var i = 0; i < semantic.length; i++) {
      if (isVisible(semantic[i])) return semantic[i];
    }
    // 2. Top-right icon button inside the Agent sidebar header (the "×" button next to search)
    var btns = panel.querySelectorAll('button,[role="button"]');
    var best = null;
    var bestRight = -1;
    for (var j = 0; j < btns.length; j++) {
      var b = btns[j];
      if (!isVisible(b)) continue;
      var br = b.getBoundingClientRect();
      if (br.top < pr.top - 4 || br.bottom > pr.top + 110) continue;
      if (br.width < 24 || br.width > 64 || br.height < 24 || br.height > 64) continue;
      if (br.left < pr.left + pr.width * 0.62) continue;
      var lbl = norm(b.getAttribute('aria-label')) + ' ' + norm(b.textContent);
      if (/(?:search|搜索|搜尋)/i.test(lbl)) continue;
      if (br.right > bestRight) {
        bestRight = br.right;
        best = b;
      }
    }
    if (best) return best;

    // 3. Global main menu toggle button
    var globalBtn = document.querySelector('[data-test-id="side-nav-menu-button"],button[aria-label="Main menu"],button[aria-label*="主菜单"],button[aria-label*="主選單"]');
    return isVisible(globalBtn) ? globalBtn : null;
  }

  function clickVisibleBackdrop(selector) {
    var list = document.querySelectorAll(selector);
    for (var i = list.length - 1; i >= 0; i--) {
      if (isVisible(list[i])) {
        list[i].click();
        return true;
      }
    }
    return false;
  }

  function dismissMenusThenSidebar(closeMenusToo) {
    if (!isNarrowScreen()) return;
    if (closeMenusToo) {
      var menus = findOpenFloatingMenus();
      if (menus.length > 0) {
        if (!clickVisibleBackdrop('.cdk-overlay-backdrop.cdk-overlay-backdrop-showing')) {
          try {
            document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', code: 'Escape', keyCode: 27, bubbles: true }));
          } catch (e) {}
        }
        setTimeout(function () {
          closeSidebarOnce();
        }, 160);
        return;
      }
    }
    if (findOpenFloatingMenus().length > 0) return;
    closeSidebarOnce();
  }

  function closeSidebarOnce() {
    var panel = findOpenSidebar();
    if (!panel) return;
    if (clickVisibleBackdrop('.mat-drawer-backdrop.mat-drawer-shown,.mat-sidenav-backdrop.mat-drawer-shown')) return;
    var closeBtn = findSidebarCloseBtn(panel);
    if (closeBtn) {
      closeBtn.click();
      return;
    }
    // Fallback: click the dimmed right strip outside the open sidebar
    var vw = window.innerWidth || 360;
    var vh = window.innerHeight || 640;
    var pr = panel.getBoundingClientRect();
    if (pr.right < vw - 12) {
      var outside = document.elementFromPoint(Math.min(vw - 6, Math.round(pr.right + (vw - pr.right) / 2)), Math.round(vh * 0.5));
      if (outside && !panel.contains(outside)) {
        outside.click();
      }
    }
  }

  // Expose helper for MainActivity handleBack() & quote insertion so Java & JS share exact same closing logic
  window.__glpCloseTopLayer = function () {
    if (clickVisibleBackdrop('.cdk-overlay-backdrop.cdk-overlay-backdrop-showing')) return true;
    if (clickVisibleBackdrop('.mat-drawer-backdrop.mat-drawer-shown,.mat-sidenav-backdrop.mat-drawer-shown')) return true;
    var panel = findOpenSidebar();
    if (panel) {
      var btn = findSidebarCloseBtn(panel);
      if (btn) {
        btn.click();
        return true;
      }
    }
    return false;
  };

  var closeTimer = 0;
  function scheduleDrawerClose(closeMenusToo, delayMs) {
    clearTimeout(closeTimer);
    closeTimer = setTimeout(function () {
      closeTimer = 0;
      dismissMenusThenSidebar(closeMenusToo);
    }, delayMs || 220);
  }

  var RE_KEEP_SIDEBAR = /^(?:more|less|show\s+more|show\s+less|settings|settings\s*&\s*help|search|filter|notebooks?|all|更多|收起|展开|设置|设置与帮助|搜索|筛选|笔记本|全部|新建笔记本|展開|設定|搜尋|篩選|筆記本)$/i;
  var RE_KEEP_LABEL = /(?:more|options|menu|rename|delete|pin|unpin|edit|search|filter|expand|collapse|settings|close|更多|选项|菜单|重命名|删除|置顶|取消置顶|编辑|搜索|筛选|展开|收起|设置|关闭|選項|選單|刪除|置頂|搜尋|篩選|展開|設定|關閉)/i;
  var RE_KEEP_MENU_ITEM = /(?:rename|delete|pin|unpin|theme|watermark|open\s+agent\s+on\s+start|重命名|删除|置顶|取消置顶|主题|媒体水印|刪除|置頂|主題|媒體浮水印)/i;

  function isSubmenuOrToggle(el) {
    if (el.hasAttribute('aria-expanded') || el.hasAttribute('aria-haspopup')) return true;
    var role = el.getAttribute('role') || '';
    if (role === 'menuitemcheckbox' || role === 'menuitemradio' || role === 'switch' || role === 'checkbox') return true;
    if (el.querySelector && el.querySelector('input[type="checkbox"],[role="switch"],[role="checkbox"],mat-slide-toggle')) return true;
    // Detect right chevron arrow indicating a submenu (e.g. "主题 >", "媒体水印 >")
    var txt = norm(el.textContent);
    if (el.querySelector && el.querySelector('[fonticon*="chevron_right"],[data-mat-icon-name*="chevron_right"],[fonticon*="arrow_right"]')) return true;
    if (/(?:chevron_right|keyboard_arrow_right|navigate_next|expand_more|expand_less)/i.test(txt)) return true;
    return false;
  }

  function onDocumentClick(e) {
    if (!e || !e.isTrusted) return;
    if (!isNarrowScreen()) return;
    var target = e.target;
    if (!target || !target.closest) return;
    if (target.closest('input,textarea,[contenteditable="true"],[role="searchbox"]')) return;

    var sidebar = findOpenSidebar();
    var menus = findOpenFloatingMenus();

    // Case 1: Clicked inside an open floating menu (e.g. Settings menu -> "用量限额", "管理订阅", "Gem", "个性化智能服务")
    for (var i = 0; i < menus.length; i++) {
      if (menus[i].contains(target)) {
        var mItem = target.closest('a,button,[role="menuitem"],[role="button"],[role="link"],li');
        if (!mItem || !menus[i].contains(mItem)) return;
        if (isSubmenuOrToggle(mItem)) return;
        var mText = norm(mItem.textContent) + ' ' + norm(mItem.getAttribute('aria-label'));
        if (!mText || RE_KEEP_MENU_ITEM.test(mText)) return;
        scheduleDrawerClose(true, 260);
        return;
      }
    }

    // Case 2: Clicked inside the open sidebar (classic or new Agent sidebar)
    if (!sidebar || !sidebar.contains(target)) return;
    var item = target.closest('a,button,[role="button"],[role="menuitem"],[role="link"],[role="listitem"],[data-test-id="conversation"]');
    if (!item || !sidebar.contains(item)) return;

    // Ignore top header buttons (search, close) and bottom footer (avatar, settings gear)
    var sr = sidebar.getBoundingClientRect();
    var ir = item.getBoundingClientRect();
    if (ir.top < sr.top + 88) return;
    if (ir.bottom > sr.bottom - 76 && (item.matches('a[href*="/SignOutOptions"]') || ir.width < 80)) return;
    if (isSubmenuOrToggle(item)) return;

    var text = norm(item.textContent);
    var label = norm(item.getAttribute('aria-label'));

    // Skip icon-only action buttons inside the sidebar (e.g. 3-dot menu on chat rows, filter funnel, settings gear)
    if (!text) return;
    if (RE_KEEP_SIDEBAR.test(text)) return;
    if (label && RE_KEEP_LABEL.test(label) && !item.closest('[data-test-id="conversation"],a[href*="/app/"]')) return;
    // Skip tiny right-aligned action buttons inside conversation items
    if (ir.width < 60 && ir.left > sr.left + sr.width * 0.65) return;

    scheduleDrawerClose(false, 220);
  }

  // ---- Native Gemini Grey Quote Helper (triggered from Android ActionMode "Ask Gemini")
  window.__glpTryNativeQuote = function () {
    var sel = window.getSelection();
    var text = sel ? sel.toString().trim() : '';
    var inEd = false;
    var inReply = false;
    var range = null;
    try {
      if (sel && sel.rangeCount > 0) range = sel.getRangeAt(0);
      var n = sel && sel.anchorNode;
      var el = n && (n.nodeType === 1 ? n : n.parentElement);
      inEd = !!(el && el.closest && el.closest('rich-textarea,.ql-editor,textarea'));
      inReply = !!(el && el.closest && el.closest('model-response,message-content,response-container,.response-content,.model-response-text'));
    } catch (e) {}

    function findNativeAskBtn() {
      var btns = document.querySelectorAll('button,[role="button"]');
      for (var i = btns.length - 1; i >= 0; i--) {
        var b = btns[i];
        if (!isVisible(b)) continue;
        if (b.closest('rich-textarea,.ql-editor,bard-sidenav,mat-drawer')) continue;
        var t = norm(b.textContent);
        var l = norm(b.getAttribute('aria-label'));
        if (/^(?:ask\s+gemini|向\s*gemini\s*提问|向\s*gemini\s*提問|quote|引用)$/i.test(t) ||
            /^(?:ask\s+gemini|向\s*gemini\s*提问|向\s*gemini\s*提問|quote\s+reply|引用回复|引用回覆)$/i.test(l)) {
          return b;
        }
      }
      return null;
    }

    if (!text || inEd) {
      return { text: '', inEd: inEd, clickedNative: false };
    }

    // 1. If Gemini already rendered its native floating "Ask Gemini" button, click it immediately
    var existing = findNativeAskBtn();
    if (existing) {
      existing.click();
      return { text: text, inEd: false, clickedNative: true };
    }

    // 2. Otherwise synthesize desktop mouseup/pointerup at selection rect so Gemini spawns its native quote tooltip
    if (inReply && range) {
      try {
        var rect = range.getBoundingClientRect();
        var cx = Math.round(rect.left + rect.width / 2);
        var cy = Math.round(rect.top + rect.height / 2);
        var target = range.endContainer;
        if (target && target.nodeType !== 1) target = target.parentElement;
        if (target) {
          target.dispatchEvent(new PointerEvent('pointerup', { bubbles: true, cancelable: true, clientX: cx, clientY: cy, pointerType: 'mouse', isPrimary: true }));
          target.dispatchEvent(new MouseEvent('mouseup', { bubbles: true, cancelable: true, clientX: cx, clientY: cy, button: 0 }));
        }
        document.dispatchEvent(new Event('selectionchange'));
      } catch (e) {}
    }

    var spawned = findNativeAskBtn();
    if (spawned) {
      spawned.click();
      return { text: text, inEd: false, clickedNative: true };
    }

    return { text: text, inEd: false, clickedNative: false, waitForNative: inReply };
  };

  window.__glpClickNativeAskIfPresent = function () {
    var btns = document.querySelectorAll('button,[role="button"]');
    for (var i = btns.length - 1; i >= 0; i--) {
      var b = btns[i];
      if (!isVisible(b)) continue;
      if (b.closest('rich-textarea,.ql-editor,bard-sidenav,mat-drawer')) continue;
      var t = norm(b.textContent);
      var l = norm(b.getAttribute('aria-label'));
      if (/^(?:ask\s+gemini|向\s*gemini\s*提问|向\s*gemini\s*提問|quote|引用)$/i.test(t) ||
          /^(?:ask\s+gemini|向\s*gemini\s*提问|向\s*gemini\s*提問|quote\s+reply|引用回复|引用回覆)$/i.test(l)) {
        b.click();
        return true;
      }
    }
    return false;
  };

  function start() {
    scan();
    setTimeout(scan, 800);
    setTimeout(scan, 2200);
    document.addEventListener('click', onDocumentClick, false);
    window.addEventListener('scroll', onScrollActivity, { capture: true, passive: true });
    window.addEventListener('touchmove', onScrollActivity, { capture: true, passive: true });
    if (document.documentElement) {
      new MutationObserver(scheduleScan).observe(document.documentElement, {
        childList: true,
        subtree: true
      });
    }
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start);
  else start();
})();
