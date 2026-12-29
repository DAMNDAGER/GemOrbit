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
    '[data-test-id*="app-download" i],',
    '[data-test-id*="download-app" i],',
    '[data-test-id*="get-app" i],',
    '[data-test-id*="open-in-app" i],',
    '[data-test-id*="mobile-app-upsell" i]{display:none!important}',
    'html[data-glp-selectable-page="1"] main,html[data-glp-selectable-page="1"] main p,html[data-glp-selectable-page="1"] main li,html[data-glp-selectable-page="1"] main span,html[data-glp-selectable-page="1"] main div,',
    '[role="dialog"] p,[role="dialog"] li,[role="dialog"] span,[role="dialog"] div,[aria-modal="true"] p,[aria-modal="true"] li,[aria-modal="true"] span,[aria-modal="true"] div{user-select:text!important;-webkit-user-select:text!important;-webkit-touch-callout:default!important}',
    'html[data-glp-selectable-page="1"] button,html[data-glp-selectable-page="1"] [role="button"],html[data-glp-selectable-page="1"] mat-icon,html[data-glp-selectable-page="1"] svg,html[data-glp-selectable-page="1"] [role="switch"],html[data-glp-selectable-page="1"] [role="checkbox"],',
    '[role="dialog"] button,[role="dialog"] [role="button"],[role="dialog"] mat-icon,[role="dialog"] svg,[aria-modal="true"] button,[aria-modal="true"] [role="button"],[aria-modal="true"] mat-icon,[aria-modal="true"] svg{user-select:none!important;-webkit-user-select:none!important}'
  ].join('\n');

  function syncSelectablePageAttr() {
    try {
      var root = document.documentElement;
      if (!root) return;
      var p = location.pathname || '';
      var isMemPage = /(?:saved-info|personalization|memor|mystuff|settings)/i.test(p);
      if (isMemPage) root.setAttribute('data-glp-selectable-page', '1');
      else root.removeAttribute('data-glp-selectable-page');
    } catch (e) {}
  }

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
  syncSelectablePageAttr();

  // ---- Lightweight promo cleaner (WeakSet-cached: each element checked once, zero scroll reflow jank)
  var RE_APP_BTN = /(?:^|\s)(?:(?:download|get|install|try)\s+(?:the\s+)?(?:gemini\s+)?app|open\s+in\s+(?:the\s+)?(?:gemini\s+)?app|(?:下载|获取|安装|试用)\s*(?:gemini\s*)?(?:应用|app|客户端)|在\s*(?:gemini\s*)?(?:应用|app)中打开|(?:下載|取得|安裝|試用)\s*(?:gemini\s*)?(?:應用程式|app)|在\s*(?:gemini\s*)?(?:應用程式|app)中開啟)(?:\s|$)/i;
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

  var lastScrollTs = 0;
  function onScrollActivity() {
    lastScrollTs = Date.now();
  }

  function isStreamingActive() {
    var stops = document.querySelectorAll('button.send-button.stop,.stop-icon,button[aria-label*="Stop" i],button[aria-label*="停止"]');
    for (var i = 0; i < stops.length; i++) {
      if (isVisible(stops[i]) && !stops[i].disabled) return true;
    }
    return false;
  }

  function scan() {
    syncSelectablePageAttr();
    var now = Date.now();
    if (!document.body || document.hidden || (now - lastScrollTs) < 350) return;
    // Skip full-DOM promo sweep while a response is actively streaming to keep token rendering jank-free
    if (isStreamingActive()) return;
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
        (text.length > 0 && text.length <= 48 && RE_APP_BTN.test(text)) ||
        (label.length > 0 && label.length <= 64 && RE_APP_BTN.test(label));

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

      if (text.length > 0 || label.length > 0 || href.length > 0
          || (el.childElementCount > 0 && el.querySelector('svg,mat-icon,img'))) {
        if (seenNodes) seenNodes.add(el);
      }
    }
  }

  var scanTimer = 0;
  function scheduleScan() {
    if (scanTimer || (Date.now() - lastScrollTs) < 350) return;
    scanTimer = setTimeout(function () {
      scanTimer = 0;
      scan();
    }, 650);
  }

  // ---- Class-independent Mobile Sidebar & Settings Popup Auto-Collapse (supports classic & new Agent UI)

  function isNarrowScreen() {
    return window.matchMedia('(max-width: 840px)').matches;
  }

  var KNOWN_SIDEBAR_SEL = '.mat-drawer-opened,bard-sidenav,mat-sidenav,mat-drawer,[role="navigation"],[data-test-id*="side" i]';
  var SIDEBAR_LANDMARK_SEL = 'a[href*="/SignOutOptions"],[data-test-id="conversation"],a[href*="/app/"]';
  var CHAT_WORKSPACE_SEL = 'chat-window,conversation-container,input-area-v2,rich-textarea,.ql-editor,model-response';

  function isInsideDialog(el) {
    if (!el) return false;
    if (el.matches && el.matches('[role="dialog"],[aria-modal="true"]')) return true;
    return !!(el.closest && el.closest('[role="dialog"],[aria-modal="true"]'));
  }

  function isLeftOverlayPanel(el, vw, vh) {
    if (!el || el === document.body || el === document.documentElement) return false;
    if (isInsideDialog(el)) return false;
    if (el.matches && el.matches('main,chat-window,conversation-container,input-area-v2,rich-textarea')) return false;
    var r = el.getBoundingClientRect();
    if (r.left > 24 || r.top > 72) return false;
    if (r.width < vw * 0.45 || r.width > vw + 4) return false;
    if (r.height < vh * 0.65) return false;
    var cs = getComputedStyle(el);
    if (cs.display === 'none' || cs.visibility === 'hidden' || cs.opacity === '0') return false;
    // Never mistake the main chat workspace container for a sidebar drawer
    if (el.querySelector && el.querySelector(CHAT_WORKSPACE_SEL)) return false;
    var isKnown = !!(el.matches && el.matches(KNOWN_SIDEBAR_SEL));
    var hasLandmark = !!(el.querySelector && el.querySelector(SIDEBAR_LANDMARK_SEL));
    // Near-full-width drawers (e.g. redesigned Agent mobile sidebar) MUST contain real sidebar landmarks
    if (r.width > vw * 0.90) {
      return hasLandmark || isKnown;
    }
    return isKnown || hasLandmark;
  }

  function findOpenSidebar() {
    if (!isNarrowScreen()) return null;
    var vw = window.innerWidth || 360;
    var vh = window.innerHeight || 640;

    // 1. Known drawer / navigation elements (never dialogs/modals like Memory Summary)
    var known = document.querySelectorAll(KNOWN_SIDEBAR_SEL);
    for (var i = 0; i < known.length; i++) {
      if (isLeftOverlayPanel(known[i], vw, vh)) return known[i];
    }

    // 2. Geometric fallback strictly anchored on real sidebar landmarks (avatar / conversation list)
    var anchors = document.querySelectorAll(SIDEBAR_LANDMARK_SEL);
    for (var j = 0; j < anchors.length; j++) {
      var cur = anchors[j];
      if (!isVisible(cur) || isInsideDialog(cur)) continue;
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
    if (target.closest('input,textarea,[contenteditable="true"],[role="searchbox"],rich-textarea,input-area-v2')) return;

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
    hideQuotePill();
    removeQuoteCard();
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

  // ---- Helper: Page Dark Mode Detection
  function isDarkPage() {
    var els = [document.body, document.documentElement];
    for (var i = 0; i < els.length; i++) {
      if (!els[i]) continue;
      try {
        var m = getComputedStyle(els[i]).backgroundColor.match(/[\d.]+/g);
        if (m && m.length >= 3 && (m.length < 4 || +m[3] > 0.5)) {
          return 0.299 * +m[0] + 0.587 * +m[1] + 0.114 * +m[2] < 128;
        }
      } catch (e) {}
    }
    return !!(window.matchMedia && matchMedia('(prefers-color-scheme: dark)').matches);
  }

  // ---- Material 3 Left Sidebar Pull-to-Refresh (strictly scoped to open sidebar at scrollTop <= 1)
  var PTR_STYLE_ID = 'glp-ptr-style';
  var ptrOrb = null;
  var ptrSvg = null;
  var ptrArc = null;
  var ptrArrow = null;
  var ptrRefreshing = false;
  var ptr = null;
  var PTR_CIRC = 56.55; // 2 * Math.PI * 9

  function ensurePtrUi() {
    if (!document.getElementById(PTR_STYLE_ID) && (document.head || document.documentElement)) {
      var st = document.createElement('style');
      st.id = PTR_STYLE_ID;
      st.textContent = [
        '@keyframes glp-ptr-spin{0%{transform:rotate(0deg)}100%{transform:rotate(360deg)}}',
        '@keyframes glp-ptr-dash{0%{stroke-dasharray:8 57;stroke-dashoffset:0}50%{stroke-dasharray:42 57;stroke-dashoffset:-14}100%{stroke-dasharray:8 57;stroke-dashoffset:-56}}',
        '#glp-ptr-orb{position:fixed;top:0;left:0;width:40px;height:40px;border-radius:50%;display:flex;align-items:center;justify-content:center;pointer-events:none;z-index:2147483640;opacity:0;transform:translate3d(-50%,-56px,0);will-change:transform,opacity}',
        '#glp-ptr-orb.glp-ptr-anim{transition:transform .24s cubic-bezier(.22,1,.36,1),opacity .2s ease}',
        '#glp-ptr-orb.glp-ptr-spin svg{animation:glp-ptr-spin 1.15s linear infinite}',
        '#glp-ptr-orb.glp-ptr-spin .glp-ptr-arc{animation:glp-ptr-dash 1.4s ease-in-out infinite}',
        '#glp-ptr-orb.glp-ptr-spin .glp-ptr-arrow{opacity:0}'
      ].join('\n');
      (document.head || document.documentElement).appendChild(st);
    }
    if (!ptrOrb && document.documentElement) {
      var NS = 'http://www.w3.org/2000/svg';
      ptrOrb = document.createElement('div');
      ptrOrb.id = 'glp-ptr-orb';
      ptrSvg = document.createElementNS(NS, 'svg');
      ptrSvg.setAttribute('viewBox', '0 0 24 24');
      ptrSvg.setAttribute('width', '22');
      ptrSvg.setAttribute('height', '22');
      ptrArc = document.createElementNS(NS, 'circle');
      ptrArc.setAttribute('class', 'glp-ptr-arc');
      ptrArc.setAttribute('cx', '12');
      ptrArc.setAttribute('cy', '12');
      ptrArc.setAttribute('r', '9');
      ptrArc.setAttribute('fill', 'none');
      ptrArc.setAttribute('stroke-width', '2.5');
      ptrArc.setAttribute('stroke-linecap', 'round');
      ptrArrow = document.createElementNS(NS, 'path');
      ptrArrow.setAttribute('class', 'glp-ptr-arrow');
      ptrArrow.setAttribute('d', 'M18.2 7.2 L21.4 11.4 L16.2 11.6 Z');
      ptrSvg.appendChild(ptrArc);
      ptrSvg.appendChild(ptrArrow);
      ptrOrb.appendChild(ptrSvg);
      document.documentElement.appendChild(ptrOrb);
    }
    if (ptrOrb) {
      var dark = isDarkPage();
      ptrOrb.style.background = dark ? '#282A2C' : '#FFFFFF';
      ptrOrb.style.boxShadow = dark
        ? '0 4px 12px rgba(0,0,0,.48), 0 1px 3px rgba(0,0,0,.32)'
        : '0 4px 12px rgba(15,23,42,.18), 0 1px 3px rgba(15,23,42,.10)';
      var accent = dark ? '#A8C7FA' : '#1A73E8';
      ptrArc.setAttribute('stroke', accent);
      ptrArrow.setAttribute('fill', accent);
    }
  }

  function areSidebarScrollersAtTop(startEl, sidebar) {
    var cur = startEl;
    while (cur && cur !== document.body && cur !== document.documentElement) {
      if (cur.scrollTop > 1) return false;
      if (cur === sidebar) break;
      cur = cur.parentElement;
    }
    // Also check primary scrollable descendant inside sidebar if user touched header/padding
    var scrollers = sidebar.querySelectorAll('[style*="overflow"],.mat-drawer-inner-container,.conversation-list,nav');
    for (var i = 0; i < scrollers.length; i++) {
      if (scrollers[i].scrollTop > 1) return false;
    }
    return true;
  }

  function detachPtrMove() {
    document.removeEventListener('touchmove', onPtrTouchMove, true);
  }

  function onPtrTouchStart(e) {
    if (ptrRefreshing || !e.touches || e.touches.length !== 1) return;
    var target = e.target;
    if (!target || !target.closest) return;
    if (target.closest('input,textarea,[contenteditable="true"],[role="searchbox"],rich-textarea,input-area-v2')) return;
    var sidebar = findOpenSidebar();
    if (!sidebar || !sidebar.contains(target)) return;
    if (!areSidebarScrollersAtTop(target, sidebar)) return;
    var t = e.touches[0];
    ptr = {
      active: true,
      pulling: false,
      ready: false,
      sx: t.clientX,
      sy: t.clientY,
      panel: sidebar
    };
    document.addEventListener('touchmove', onPtrTouchMove, { capture: true, passive: false });
  }

  function onPtrTouchMove(e) {
    if (!ptr || !ptr.active || ptrRefreshing) return;
    if (!e.touches || e.touches.length !== 1) {
      ptr.active = false;
      return;
    }
    var t = e.touches[0];
    var dx = t.clientX - ptr.sx;
    var dy = t.clientY - ptr.sy;

    if (!ptr.pulling) {
      if (dy <= 0 || Math.abs(dx) > dy) {
        ptr.active = false;
        return;
      }
      if (dy <= 12) return;
      if (!areSidebarScrollersAtTop(e.target, ptr.panel)) {
        ptr.active = false;
        return;
      }
      ptr.pulling = true;
      ensurePtrUi();
      if (ptrOrb) {
        ptrOrb.classList.remove('glp-ptr-anim', 'glp-ptr-spin');
        var pr = ptr.panel.getBoundingClientRect();
        ptrOrb.style.left = Math.round(pr.left + pr.width / 2) + 'px';
      }
    }

    if (ptr.pulling) {
      e.preventDefault();
      var raw = Math.max(0, dy - 12);
      var p = Math.min(1, raw / 90); // Reaches threshold at dy >= 102px
      var ty = Math.min(78, Math.pow(raw, 0.86) * 1.12);
      var scale = p >= 1 ? 1.05 : (0.85 + 0.15 * p);
      if (ptrOrb) {
        ptrOrb.style.opacity = String(Math.min(1, 0.25 + p * 0.75));
        ptrOrb.style.transform = 'translate3d(-50%,' + Math.round(ty) + 'px,0) scale(' + scale.toFixed(2) + ')';
      }
      if (ptrArc && ptrSvg && ptrArrow) {
        var arcLen = 8 + p * 38;
        ptrArc.setAttribute('stroke-dasharray', arcLen.toFixed(1) + ' ' + PTR_CIRC);
        ptrArc.setAttribute('stroke-dashoffset', '0');
        ptrSvg.style.transform = 'rotate(' + Math.round(-45 + p * 300) + 'deg)';
        ptrArrow.style.opacity = String(Math.min(1, 0.35 + p * 0.65));
      }
      if (p >= 1 && !ptr.ready) {
        ptr.ready = true;
        try { if (navigator.vibrate) navigator.vibrate(10); } catch (x) {}
      } else if (p < 1) {
        ptr.ready = false;
      }
    }
  }

  function finishPtr(canceled) {
    detachPtrMove();
    if (!ptr) return;
    var was = ptr;
    ptr = null;
    if (!was.pulling || !ptrOrb) return;
    ptrOrb.classList.add('glp-ptr-anim');
    if (!canceled && was.ready) {
      ptrRefreshing = true;
      ptrOrb.style.opacity = '1';
      ptrOrb.style.transform = 'translate3d(-50%,28px,0) scale(1)';
      if (ptrSvg) ptrSvg.style.transform = '';
      ptrOrb.classList.add('glp-ptr-spin');
      setTimeout(function () {
        location.reload();
      }, 240);
    } else {
      ptrOrb.style.opacity = '0';
      ptrOrb.style.transform = 'translate3d(-50%,-56px,0) scale(0.85)';
    }
  }

  // ---- Native-Like Quote Chip (strictly on /app and /gem/ model replies; zero dialog/Memory Summary interference)
  var touchActive = false;
  var quotePillTimer = 0;
  var quotePill = null;
  var pendingQuote = '';
  var bypassSendIntercept = false;

  function isChatRoute() {
    return /^\/(?:u\/\d+\/)?(?:app|gem)(?:\/|$)/i.test(location.pathname || '');
  }

  function isValidQuoteNode(node) {
    if (!node) return false;
    var el = node.nodeType === 1 ? node : node.parentElement;
    if (!el || !el.closest) return false;
    if (isInsideDialog(el)) return false;
    if (el.closest('rich-textarea,.ql-editor,textarea,input,bard-sidenav,mat-drawer,#glp-quote-card,#glp-quote-pill')) return false;
    return !!el.closest('model-response,message-content,response-container,.response-content,.model-response-text');
  }

  function extractMathAwareText(range) {
    try {
      var frag = range.cloneContents();
      var wrap = document.createElement('div');
      wrap.appendChild(frag);

      // 1. Replace Gemini / KaTeX math containers with clean LaTeX source
      var mathEls = wrap.querySelectorAll('[data-math],.math-block,.math-inline,.katex,math-block,math-inline');
      for (var i = 0; i < mathEls.length; i++) {
        var m = mathEls[i];
        if (!m.parentNode) continue;
        var latex = m.getAttribute('data-math');
        if (!latex) {
          var ann = m.querySelector('annotation[encoding="application/x-tex"],annotation');
          if (ann) latex = ann.textContent;
        }
        if (latex) {
          latex = latex.trim();
          var isBlock = m.matches('.math-block,math-block') || m.classList.contains('katex-display');
          var txt = isBlock ? ('\n$$' + latex + '$$\n') : ('$' + latex + '$');
          m.parentNode.replaceChild(document.createTextNode(txt), m);
        }
      }

      // 2. Remove duplicate assistive MathML nodes if any remain
      var dupes = wrap.querySelectorAll('.katex-mathml,mjx-assistive-mml,script,style');
      for (var j = 0; j < dupes.length; j++) {
        if (dupes[j].parentNode) dupes[j].parentNode.removeChild(dupes[j]);
      }

      // 3. Serialize preserving natural paragraph / list / line breaks
      var BLOCK_TAGS = /^(P|DIV|LI|BR|TR|H[1-6]|PRE|BLOCKQUOTE|HR)$/i;
      var out = '';
      function walk(node) {
        if (node.nodeType === 3) {
          out += node.nodeValue;
          return;
        }
        if (node.nodeType !== 1) return;
        var tag = node.tagName;
        if (tag === 'BR') {
          out += '\n';
          return;
        }
        var isBlock = BLOCK_TAGS.test(tag);
        if (isBlock && out && out.charAt(out.length - 1) !== '\n') out += '\n';
        for (var c = node.firstChild; c; c = c.nextSibling) walk(c);
        if (isBlock && out && out.charAt(out.length - 1) !== '\n') out += '\n';
      }
      walk(wrap);
      var cleaned = out.replace(/[ \t]+\n/g, '\n').replace(/\n{3,}/g, '\n\n').trim();
      if (cleaned) return cleaned;
    } catch (e) {}
    return range ? range.toString().trim() : '';
  }

  function hideQuotePill() {
    clearTimeout(quotePillTimer);
    if (quotePill) quotePill.style.display = 'none';
  }

  function ensureQuotePill() {
    if (quotePill && quotePill.isConnected) return quotePill;
    quotePill = document.createElement('button');
    quotePill.id = 'glp-quote-pill';
    quotePill.type = 'button';
    quotePill.textContent = /^zh/i.test(navigator.language || '') ? '\u21B3 \u5F15\u7528' : '\u21B3 Quote';
    quotePill.style.cssText = [
      'position:fixed',
      'left:0',
      'top:0',
      'display:none',
      'align-items:center',
      'justify-content:center',
      'height:34px',
      'padding:0 14px',
      'border-radius:17px',
      'font:500 13px/1 system-ui,-apple-system,Roboto,sans-serif',
      'z-index:2147483642',
      'cursor:pointer',
      'user-select:none',
      '-webkit-user-select:none',
      '-webkit-tap-highlight-color:transparent'
    ].join(';');
    // Prevent pointerdown from clearing selection before click reads it
    quotePill.addEventListener('pointerdown', function (ev) {
      ev.preventDefault();
      ev.stopPropagation();
    });
    quotePill.addEventListener('click', function (ev) {
      ev.preventDefault();
      ev.stopPropagation();
      var sel = window.getSelection();
      var text = '';
      if (sel && sel.rangeCount > 0) {
        text = extractMathAwareText(sel.getRangeAt(0));
      }
      hideQuotePill();
      if (text) setQuoteCard(text);
    });
    if (document.documentElement) document.documentElement.appendChild(quotePill);
    return quotePill;
  }

  function isEditingInput() {
    var ae = document.activeElement;
    return !!(ae && ae.closest && ae.closest('rich-textarea,input-area-v2,.ql-editor,textarea,input,[contenteditable="true"]'));
  }

  function scheduleQuotePill() {
    clearTimeout(quotePillTimer);
    if (touchActive || !isChatRoute() || isEditingInput()) {
      if (quotePill) quotePill.style.display = 'none';
      return;
    }
    quotePillTimer = setTimeout(function () {
      quotePillTimer = 0;
      if (touchActive || document.hidden || !isChatRoute() || isEditingInput()) return;
      var sel = window.getSelection();
      if (!sel || sel.isCollapsed || !sel.rangeCount) {
        hideQuotePill();
        return;
      }
      var raw = sel.toString().trim();
      if (!raw || !isValidQuoteNode(sel.anchorNode) || !isValidQuoteNode(sel.focusNode)) {
        hideQuotePill();
        return;
      }
      var range = sel.getRangeAt(0);
      var rects = range.getClientRects();
      var anchorRect = (rects && rects.length) ? rects[rects.length - 1] : range.getBoundingClientRect();
      var fullRect = range.getBoundingClientRect();
      if (!fullRect || (!fullRect.width && !fullRect.height)) {
        hideQuotePill();
        return;
      }

      var pill = ensureQuotePill();
      var dark = isDarkPage();
      pill.style.background = dark ? '#282A2C' : '#FFFFFF';
      pill.style.color = dark ? '#E3E3E3' : '#1F1F1F';
      pill.style.border = '1px solid ' + (dark ? 'rgba(255,255,255,0.14)' : 'rgba(15,23,42,0.12)');
      pill.style.boxShadow = dark
        ? '0 4px 14px rgba(0,0,0,0.48), 0 1px 3px rgba(0,0,0,0.3)'
        : '0 4px 14px rgba(15,23,42,0.16), 0 1px 3px rgba(15,23,42,0.08)';
      pill.style.display = 'inline-flex';

      var vw = window.innerWidth || 360;
      var vh = window.innerHeight || 640;
      var pw = pill.offsetWidth || 72;
      var cx = (anchorRect.left + anchorRect.right) / 2;
      var left = Math.max(12, Math.min(cx - pw / 2, vw - pw - 12));
      // Anchor strictly BELOW the selection to avoid Android's native Copy/Share bar above the selection
      var top = Math.min(vh - 116, Math.max(64, fullRect.bottom + 12));
      pill.style.left = Math.round(left) + 'px';
      pill.style.top = Math.round(top) + 'px';
    }, 340);
  }

  function findPromptEditor() {
    return document.querySelector('rich-textarea .ql-editor,.ql-editor[contenteditable="true"],textarea');
  }

  function findQuoteAnchor(ed) {
    if (!ed) return null;
    var box = ed.closest('input-area-v2') || ed.closest('.input-area-container') || ed.closest('.text-input-field') || ed.closest('rich-textarea') || ed;
    for (var depth = 0; depth < 6 && box && box.parentElement && box.parentElement !== document.body; depth++) {
      var pcs = getComputedStyle(box.parentElement);
      var disp = pcs.display || '';
      var isGrid = disp.indexOf('grid') >= 0;
      var isRowFlex = disp.indexOf('flex') >= 0 && (pcs.flexDirection || 'row').indexOf('column') < 0;
      if (!isGrid && !isRowFlex) break;
      box = box.parentElement;
    }
    return box && box.parentElement ? box : null;
  }

  function removeQuoteCard() {
    pendingQuote = '';
    var old = document.getElementById('glp-quote-card');
    if (old && old.parentNode) old.parentNode.removeChild(old);
  }

  function setQuoteCard(rawText) {
    var text = (rawText || '').trim();
    if (!text) return false;
    var ed = findPromptEditor();
    if (!ed) return false;
    var anchor = findQuoteAnchor(ed);
    if (!anchor || !anchor.parentElement) return false;

    try {
      var s = window.getSelection();
      if (s && s.rangeCount) s.removeAllRanges();
    } catch (e) {}

    removeQuoteCard();
    pendingQuote = text;

    var dark = isDarkPage();
    var anchorRect = anchor.getBoundingClientRect();
    var targetWidth = anchorRect && anchorRect.width >= 200 ? Math.round(anchorRect.width) + 'px' : 'calc(100% - 24px)';
    var card = document.createElement('div');
    card.id = 'glp-quote-card';
    card.style.cssText = [
      'display:flex',
      'align-items:flex-start',
      'gap:8px',
      'flex:0 0 auto',
      'grid-column:1 / -1',
      'width:' + targetWidth,
      'max-width:calc(100% - 16px)',
      'margin:0 auto 8px auto',
      'padding:10px 14px',
      'border-radius:16px',
      'background:' + (dark ? '#282A2C' : '#F0F4F9'),
      'border:1px solid ' + (dark ? 'rgba(255,255,255,0.10)' : 'rgba(0,0,0,0.07)'),
      'box-shadow:' + (dark ? '0 1px 4px rgba(0,0,0,0.28)' : '0 1px 4px rgba(0,0,0,0.06)'),
      'color:' + (dark ? '#C4C7C5' : '#444746'),
      'font:400 13px/1.45 system-ui,-apple-system,Roboto,sans-serif',
      'box-sizing:border-box',
      'position:relative',
      'z-index:2'
    ].join(';');

    var icon = document.createElement('span');
    icon.textContent = '\u21B3';
    icon.style.cssText = 'flex:0 0 auto;font-size:15px;line-height:1.3;opacity:0.78;user-select:none;';

    var body = document.createElement('div');
    body.textContent = text;
    body.style.cssText = [
      'flex:1 1 auto',
      'min-width:0',
      'display:-webkit-box',
      '-webkit-line-clamp:2',
      '-webkit-box-orient:vertical',
      'overflow:hidden',
      'text-overflow:ellipsis',
      'word-break:break-word'
    ].join(';');

    var close = document.createElement('button');
    close.type = 'button';
    close.setAttribute('aria-label', 'Dismiss quote');
    close.textContent = '\u00D7';
    close.style.cssText = [
      'flex:0 0 auto',
      'border:none',
      'background:transparent',
      'color:' + (dark ? '#9AA0A6' : '#5F6368'),
      'font:400 18px/1 system-ui,sans-serif',
      'padding:0 4px',
      'margin:-2px -4px 0 0',
      'cursor:pointer'
    ].join(';');
    close.addEventListener('click', function (ev) {
      ev.preventDefault();
      ev.stopPropagation();
      removeQuoteCard();
    });

    card.appendChild(icon);
    card.appendChild(body);
    card.appendChild(close);
    card.addEventListener('click', function () {
      var curEd = findPromptEditor();
      if (curEd) curEd.focus();
    });

    anchor.parentElement.insertBefore(card, anchor);
    try { ed.scrollIntoView({ block: 'nearest' }); } catch (e) {}
    ed.click();
    ed.focus();
    return true;
  }

  function prependQuoteToEditor(ed, rawText) {
    if (!ed || !rawText) return false;
    var lines = rawText.trim().split(/\r?\n/);
    var quoteBlock = lines.map(function (l) { return '> ' + l; }).join('\n') + '\n\n';
    if (ed.tagName === 'TEXTAREA') {
      ed.value = quoteBlock + (ed.value || '');
      ed.dispatchEvent(new Event('input', { bubbles: true }));
      return true;
    }
    ed.focus();
    try {
      var r = document.createRange();
      r.selectNodeContents(ed);
      r.collapse(true);
      var s = window.getSelection();
      s.removeAllRanges();
      s.addRange(r);
      if (document.execCommand('insertText', false, quoteBlock)) return true;
    } catch (e) {}
    var frag = document.createDocumentFragment();
    quoteBlock.split('\n').forEach(function (l) {
      var p = document.createElement('p');
      if (l) p.textContent = l;
      else p.appendChild(document.createElement('br'));
      frag.appendChild(p);
    });
    ed.insertBefore(frag, ed.firstChild);
    ed.dispatchEvent(new InputEvent('input', { bubbles: true, inputType: 'insertText', data: quoteBlock }));
    return true;
  }

  function findSendButton() {
    var btns = document.querySelectorAll(
      'button.send-button,[data-test-id="send-button"],button[aria-label*="Send" i],button[aria-label*="发送"],button[aria-label*="傳送"],button[aria-label*="Submit" i],button[aria-label*="提交"]'
    );
    for (var i = 0; i < btns.length; i++) {
      if (isVisible(btns[i]) && !btns[i].disabled) return btns[i];
    }
    return null;
  }

  function flushQuoteAndSend(sendBtn) {
    if (!pendingQuote) return;
    var ed = findPromptEditor();
    if (!ed) return;
    var q = pendingQuote;
    removeQuoteCard();
    prependQuoteToEditor(ed, q);
    bypassSendIntercept = true;
    setTimeout(function () {
      try {
        var btn = (sendBtn && sendBtn.isConnected && !sendBtn.disabled) ? sendBtn : findSendButton();
        if (btn) btn.click();
      } finally {
        setTimeout(function () { bypassSendIntercept = false; }, 120);
      }
    }, 35);
  }

  function onSendClickCapture(e) {
    if (!pendingQuote || bypassSendIntercept) return;
    var target = e.target;
    if (!target || !target.closest) return;
    var btn = target.closest(
      'button.send-button,[data-test-id="send-button"],button[aria-label*="Send" i],button[aria-label*="发送"],button[aria-label*="傳送"],button[aria-label*="Submit" i],button[aria-label*="提交"]'
    );
    if (!btn || btn.disabled) return;
    e.preventDefault();
    e.stopPropagation();
    e.stopImmediatePropagation();
    flushQuoteAndSend(btn);
  }

  function onEditorKeydownCapture(e) {
    if (!pendingQuote || bypassSendIntercept) return;
    if (e.key !== 'Enter' || e.shiftKey || e.ctrlKey || e.altKey || e.metaKey || e.isComposing) return;
    var target = e.target;
    if (!target || !target.closest || !target.closest('rich-textarea,.ql-editor,textarea')) return;
    var btn = findSendButton();
    if (!btn) return;
    e.preventDefault();
    e.stopPropagation();
    e.stopImmediatePropagation();
    flushQuoteAndSend(btn);
  }

  function start() {
    syncSelectablePageAttr();
    scan();
    setTimeout(function () { syncSelectablePageAttr(); scan(); }, 800);
    setTimeout(function () { syncSelectablePageAttr(); scan(); }, 2200);
    window.addEventListener('popstate', syncSelectablePageAttr, { passive: true });
    window.addEventListener('hashchange', syncSelectablePageAttr, { passive: true });
    // Capture phase guarantees sidebar clicks are seen before Angular stopPropagation() or DOM remount
    document.addEventListener('click', onDocumentClick, true);
    document.addEventListener('click', onSendClickCapture, true);
    document.addEventListener('keydown', onEditorKeydownCapture, true);
    document.addEventListener('selectionchange', scheduleQuotePill, { passive: true });

    // Track finger state cleanly (both touchend & touchcancel reset touchActive) + Sidebar Pull-to-Refresh
    document.addEventListener('touchstart', function (e) {
      touchActive = true;
      if (quotePill && (!e.target || !quotePill.contains(e.target))) hideQuotePill();
      onPtrTouchStart(e);
    }, { capture: true, passive: true });
    document.addEventListener('touchend', function () {
      touchActive = false;
      finishPtr(false);
      scheduleQuotePill();
    }, { capture: true, passive: true });
    document.addEventListener('touchcancel', function () {
      touchActive = false;
      finishPtr(true);
      scheduleQuotePill();
    }, { capture: true, passive: true });

    window.addEventListener('scroll', function () {
      onScrollActivity();
      hideQuotePill();
    }, { capture: true, passive: true });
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
