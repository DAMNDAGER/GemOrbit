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

  // Exact match for standalone "Download app / Open in app" buttons
  var RE_APP_BTN = /^(?:(?:download|get|install|try)\s+(?:the\s+)?(?:gemini\s+)?app|open\s+in\s+(?:the\s+)?(?:gemini\s+)?app|(?:下载|获取|安装|试用)\s*(?:gemini\s*)?(?:应用|app|客户端)|在\s*(?:gemini\s*)?(?:应用|app)中打开|(?:下載|取得|安裝|試用)\s*(?:gemini\s*)?(?:應用程式|app)|在\s*(?:gemini\s*)?(?:應用程式|app)中開啟)$/i;

  // Generic CTA buttons that appear inside a top blue "Open/Download Gemini app" promo bar
  var RE_GENERIC_CTA = /^(?:open|get|install|download|try|打开|下载|安装|获取|立即下载|去打开|開啟|下載|安裝|取得)$/i;

  // Promo banner copy patterns (compact bar recommending the Gemini mobile app)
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

  function norm(s) {
    return (s || '').replace(/\s+/g, ' ').trim();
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

  // Walk up at most 4 levels from a matched CTA button to see if it belongs to a compact promo bar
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
      var nearEdge = r.top <= 140 || r.bottom >= vh - 140;
      if (!nearEdge) continue;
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

  function scan() {
    if (!document.body || document.hidden) return;
    var nodes = document.querySelectorAll('a,button,[role="button"]');
    var vh = window.innerHeight || 640;
    for (var i = 0; i < nodes.length; i++) {
      var el = nodes[i];
      if (el.getAttribute(HIDDEN_ATTR) === '1') continue;
      if (isInsideProtectedContent(el)) continue;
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
        continue;
      }

      // Generic short button ("打开" / "下载" / "Open" / "Get") near top/bottom edge inside a promo bar
      if (text.length > 0 && text.length <= 16 && RE_GENERIC_CTA.test(text)) {
        var r = el.getBoundingClientRect();
        if (r.width > 0 && r.height > 0 && (r.top <= 140 || r.bottom >= vh - 140)) {
          tryHideEnclosingBanner(el, true);
        }
      }
    }
  }

  var timer = 0;
  function schedule() {
    if (timer) return;
    timer = setTimeout(function () {
      timer = 0;
      scan();
    }, 180);
  }

  function start() {
    scan();
    setTimeout(scan, 600);
    setTimeout(scan, 1500);
    setTimeout(scan, 3000);
    if (document.documentElement) {
      new MutationObserver(schedule).observe(document.documentElement, {
        childList: true,
        subtree: true
      });
    }
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start);
  else start();
})();
