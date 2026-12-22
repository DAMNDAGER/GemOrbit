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

  var KNOWN_SIDEBAR_SEL = '.mat-drawer-opened,bard-sidenav,mat-sidenav,mat-drawer,nav,aside,[role="navigation"],[data-test-id*="side" i]';
  var CHAT_WORKSPACE_SEL = 'chat-window,conversation-container,input-area-v2,rich-textarea,.ql-editor,model-response';

  function isLeftOverlayPanel(el, vw, vh) {
    if (!el || el === document.body || el === document.documentElement) return false;
    if (el.matches && el.matches('main,chat-window,conversation-container,input-area-v2,rich-textarea')) return false;
    var r = el.getBoundingClientRect();
    if (r.left > 24 || r.top > 72) return false;
    if (r.width < vw * 0.45 || r.width > vw + 4) return false;
    if (r.height < vh * 0.65) return false;
    var cs = getComputedStyle(el);
    if (cs.display === 'none' || cs.visibility === 'hidden' || cs.opacity === '0') return false;
    // Never mistake the main chat workspace container for a sidebar drawer
    if (el.querySelector && el.querySelector(CHAT_WORKSPACE_SEL)) return false;
    // For near-full-width drawers (e.g. redesigned Agent mobile sidebar at 100% width), verify drawer/overlay semantics
    if (r.width > vw * 0.92) {
      var isKnown = el.matches && el.matches(KNOWN_SIDEBAR_SEL + ',[role="dialog"]');
      var isPositioned = cs.position === 'fixed' || cs.position === 'absolute';
      var hasSidebarLandmark = !!(el.querySelector && el.querySelector(
        'a[href*="/SignOutOptions"],[data-test-id="conversation"],a[href*="/app/"],button[aria-label*="close" i],button[aria-label*="关闭"],button[aria-label*="收起"],button[aria-label*="關閉"]'
      ));
      if (!isKnown && !isPositioned && !hasSidebarLandmark) return false;
    }
    return true;
  }

  function findOpenSidebar() {
    if (!isNarrowScreen()) return null;
    var vw = window.innerWidth || 360;
    var vh = window.innerHeight || 640;

    // 1. Known drawer / navigation elements
    var known = document.querySelectorAll(KNOWN_SIDEBAR_SEL);
    for (var i = 0; i < known.length; i++) {
      if (isLeftOverlayPanel(known[i], vw, vh)) return known[i];
    }

    // 2. Geometric fallback for redesigned Agent sidebar (including full-width mobile overlay drawers)
    var anchors = document.querySelectorAll(
      'a[href*="/SignOutOptions"],button[aria-label*="close" i],button[aria-label*="关闭"],button[aria-label*="收起"],button[aria-label*="關閉"],[data-test-id="conversation"],a[href*="/app/"]'
    );
    for (var j = 0; j < anchors.length; j++) {
      var cur = anchors[j];
      if (!isVisible(cur)) continue;
      for (var d = 0; d < 12 && cur && cur !== document.body; d++, cur = cur.parentElement) {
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
    // 1. Semantic close/collapse/toggle/back button inside sidebar
    var semantic = panel.querySelectorAll(
      'button[aria-label*="close" i],button[aria-label*="collapse" i],button[aria-label*="hide" i],button[aria-label*="toggle" i],' +
      'button[aria-label*="main menu" i],button[aria-label*="navigation" i],button[aria-label*="sidebar" i],button[aria-label*="back" i],' +
      'button[aria-label*="关闭"],button[aria-label*="收起"],button[aria-label*="隐藏"],button[aria-label*="主菜单"],button[aria-label*="侧边栏"],button[aria-label*="返回"],' +
      'button[aria-label*="關閉"],button[aria-label*="收合"],button[aria-label*="隱藏"],button[aria-label*="主選單"],button[aria-label*="側邊欄"],' +
      '[data-test-id*="close" i],[data-test-id="side-nav-menu-button"]'
    );
    for (var i = 0; i < semantic.length; i++) {
      var sb = semantic[i];
      if (!isVisible(sb)) continue;
      var sbr = sb.getBoundingClientRect();
      // Ignore tiny clear-search buttons inside search inputs
      if (sb.closest && sb.closest('[role="search"],[role="searchbox"]')) continue;
      if (sbr.top <= pr.top + 120) return sb;
    }

    // 2. Top-right ("×" in Agent sidebar) or top-left ("≡"/"←" in normal sidebar) icon button inside header
    var btns = panel.querySelectorAll('button,[role="button"]');
    var bestRightBtn = null;
    var bestRightX = -1;
    var bestLeftBtn = null;
    var bestLeftX = 99999;
    for (var j = 0; j < btns.length; j++) {
      var b = btns[j];
      if (!isVisible(b)) continue;
      var br = b.getBoundingClientRect();
      if (br.top < pr.top - 4 || br.bottom > pr.top + 104) continue;
      if (br.width < 24 || br.width > 64 || br.height < 24 || br.height > 64) continue;
      var lbl = norm(b.getAttribute('aria-label')) + ' ' + norm(b.textContent);
      if (/(?:search|new\s+chat|搜索|搜尋|新对话|新對話)/i.test(lbl)) continue;
      if (br.left >= pr.left + pr.width * 0.62 && br.right > bestRightX) {
        bestRightX = br.right;
        bestRightBtn = b;
      } else if (br.left <= pr.left + 72 && br.left < bestLeftX) {
        bestLeftX = br.left;
        bestLeftBtn = b;
      }
    }
    if (bestRightBtn) return bestRightBtn;
    if (bestLeftBtn) return bestLeftBtn;

    // 3. Global main menu toggle button
    var globalBtn = document.querySelector(
      '[data-test-id="side-nav-menu-button"],button[aria-label="Main menu"],button[aria-label*="Main menu" i],button[aria-label*="主菜单"],button[aria-label*="主選單"]'
    );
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
    if (!panel) return false;
    if (clickVisibleBackdrop('.mat-drawer-backdrop.mat-drawer-shown,.mat-sidenav-backdrop.mat-drawer-shown')) return true;
    var closeBtn = findSidebarCloseBtn(panel);
    if (closeBtn) {
      closeBtn.click();
      return true;
    }
    // Fallback: click the dimmed right strip outside the open sidebar
    var vw = window.innerWidth || 360;
    var vh = window.innerHeight || 640;
    var pr = panel.getBoundingClientRect();
    if (pr.right < vw - 12) {
      var outside = document.elementFromPoint(Math.min(vw - 6, Math.round(pr.right + (vw - pr.right) / 2)), Math.round(vh * 0.5));
      if (outside && !panel.contains(outside)) {
        outside.click();
        return true;
      }
    }
    // Final fallback: Escape key
    try {
      document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', code: 'Escape', keyCode: 27, bubbles: true }));
    } catch (e) {}
    return true;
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
  var closeRetryTimer = 0;
  var lastSidebarClickTs = 0;

  function scheduleDrawerClose(closeMenusToo, delayMs) {
    clearTimeout(closeTimer);
    clearTimeout(closeRetryTimer);
    closeTimer = setTimeout(function () {
      closeTimer = 0;
      dismissMenusThenSidebar(closeMenusToo);
      // Second pass for heavy Agent <-> Normal Chat route transitions where the drawer remounts
      closeRetryTimer = setTimeout(function () {
        closeRetryTimer = 0;
        if (!isNarrowScreen()) return;
        if (findOpenFloatingMenus().length > 0 && !closeMenusToo) return;
        var active = document.activeElement;
        if (active && active.matches && active.matches('input,textarea,[role="searchbox"]') && findOpenSidebar() && findOpenSidebar().contains(active)) {
          return;
        }
        if (findOpenSidebar()) {
          closeSidebarOnce();
        }
      }, 360);
    }, delayMs || 220);
  }

  var RE_KEEP_SIDEBAR = /^(?:more|less|show\s+more|show\s+less|settings|settings\s*&\s*help|search|filter|notebooks?|all|更多|收起|展开|设置|设置与帮助|搜索|筛选|笔记本|全部|新建笔记本|展開|設定|搜尋|篩選|筆記本)$/i;
  var RE_KEEP_LABEL = /(?:more|options|menu|rename|delete|pin|unpin|edit|search|filter|expand|collapse|settings|close|更多|选项|菜单|重命名|删除|置顶|取消置顶|编辑|搜索|筛选|展开|收起|设置|关闭|選項|選單|刪除|置頂|搜尋|篩選|展開|設定|關閉)/i;
  var RE_KEEP_MENU_ITEM = /(?:rename|delete|pin|unpin|theme|watermark|open\s+agent\s+on\s+start|重命名|删除|置顶|取消置顶|主题|媒体水印|刪除|置頂|主題|媒體浮水印)/i;

  function isSubmenuOrToggle(el) {
    if (el.hasAttribute('aria-expanded') || el.hasAttribute('aria-haspopup')) return true;
    var role = el.getAttribute('role') || '';
    if (role === 'menuitemcheckbox' || role === 'menuitemradio' || role === 'switch' || role === 'checkbox' || role === 'tab') return true;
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
    lastSidebarClickTs = Date.now();

    var item = target.closest('a,button,[role="button"],[role="menuitem"],[role="link"],[role="listitem"],[role="option"],[role="treeitem"],mat-list-item,[data-test-id="conversation"],[tabindex="0"]');
    if (!item || !sidebar.contains(item)) return;

    var sr = sidebar.getBoundingClientRect();
    var ir = item.getBoundingClientRect();
    // Ignore top header icon controls (search / close / menu) and bottom footer avatar/gear
    if (ir.top < sr.top + 56 && ir.height <= 56 && ir.width <= 72) return;
    if (ir.bottom > sr.bottom - 76 && (item.matches('a[href*="/SignOutOptions"]') || ir.width < 80)) return;
    if (isSubmenuOrToggle(item)) return;

    var text = norm(item.textContent);
    var label = norm(item.getAttribute('aria-label'));

    // Skip icon-only action buttons inside the sidebar (e.g. 3-dot menu on chat rows, filter funnel, settings gear)
    if (!text) return;
    if (RE_KEEP_SIDEBAR.test(text)) return;
    // Only apply RE_KEEP_LABEL to short control labels, never to full conversation titles
    var isConvLink = !!(item.closest && item.closest('[data-test-id="conversation"],a[href*="/app/"],a[href*="/gem/"]'));
    if (label && !isConvLink && label.length <= 24 && text.length <= 16 && RE_KEEP_LABEL.test(label)) return;
    // Skip tiny right-aligned action buttons inside conversation items
    if (ir.width < 60 && ir.left > sr.left + sr.width * 0.65) return;

    scheduleDrawerClose(false, 220);
  }

  // Also close sidebar automatically if a sidebar click triggers an SPA route change (e.g. Agent -> Normal Chat)
  var lastHref = location.href;
  function onPossibleRouteChange() {
    var cur = location.href;
    if (cur === lastHref) return;
    lastHref = cur;
    if (!isNarrowScreen()) return;
    if (Date.now() - lastSidebarClickTs < 2000 && findOpenSidebar()) {
      scheduleDrawerClose(false, 240);
    }
  }
  try {
    var origPush = history.pushState;
    if (typeof origPush === 'function') {
      history.pushState = function () {
        var r = origPush.apply(this, arguments);
        setTimeout(onPossibleRouteChange, 60);
        return r;
      };
    }
    var origReplace = history.replaceState;
    if (typeof origReplace === 'function') {
      history.replaceState = function () {
        var r = origReplace.apply(this, arguments);
        setTimeout(onPossibleRouteChange, 60);
        return r;
      };
    }
    window.addEventListener('popstate', function () {
      setTimeout(onPossibleRouteChange, 60);
    });
  } catch (e) {}

  // ---- Passive wake-up for Gemini's 100% OFFICIAL native quote tooltip on touch text selection
  // Zero custom UI, zero fake quote cards, zero Markdown ("> ") fallback, zero position changes.
  // Android WebView touch selection fires selectionchange without desktop mouseup/pointerup;
  // dispatching standard mouse completion events lets Gemini's own UI render its official native quote button.
  var selWakeTimer = 0;
  var lastWokenSel = '';
  function onSelectionChange() {
    clearTimeout(selWakeTimer);
    selWakeTimer = setTimeout(function () {
      selWakeTimer = 0;
      if (document.hidden) return;
      var sel = window.getSelection();
      var text = sel ? sel.toString().trim() : '';
      if (!text) {
        lastWokenSel = '';
        return;
      }
      if (text === lastWokenSel || !sel.rangeCount) return;
      try {
        var range = sel.getRangeAt(0).cloneRange();
        var anchor = sel.anchorNode;
        var el = anchor && (anchor.nodeType === 1 ? anchor : anchor.parentElement);
        if (!el || !el.closest) return;
        if (el.closest('rich-textarea,.ql-editor,textarea,input,bard-sidenav,mat-drawer')) return;
        if (!el.closest('model-response,message-content,response-container,.response-content,.model-response-text')) return;
        var rect = range.getBoundingClientRect();
        if (!rect || (!rect.width && !rect.height)) return;
        var endEl = range.endContainer;
        if (endEl && endEl.nodeType !== 1) endEl = endEl.parentElement;
        if (!endEl) return;
        lastWokenSel = text;
        var ex = Math.round(rect.right - 2);
        var ey = Math.round(rect.bottom - 2);
        endEl.dispatchEvent(new PointerEvent('pointerup', {
          bubbles: true, cancelable: true, view: window,
          clientX: ex, clientY: ey, pointerType: 'mouse', isPrimary: true, button: 0, buttons: 0
        }));
        endEl.dispatchEvent(new MouseEvent('mouseup', {
          bubbles: true, cancelable: true, view: window,
          clientX: ex, clientY: ey, button: 0, buttons: 0
        }));
        if (sel.rangeCount === 0) sel.addRange(range);
      } catch (e) {}
    }, 220);
  }

  function start() {
    scan();
    setTimeout(scan, 800);
    setTimeout(scan, 2200);
    // Capture phase guarantees sidebar clicks are seen before Angular stopPropagation() or DOM remount
    document.addEventListener('click', onDocumentClick, true);
    document.addEventListener('selectionchange', onSelectionChange, { passive: true });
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
