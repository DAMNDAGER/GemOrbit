(function () {
  if (window.top !== window || window.__ftlBlocker) return;
  window.__ftlBlocker = true;

  var KEY = 'ftl_blocked_selectors';
  var POS_KEY = 'ftl_blocker_bar';
  var PILL_KEY = 'ftl_blocker_pill';
  var TREE_KEY = 'ftl_blocker_tree';
  var FAB_KEY = 'ftl_blocker_fab';
  var NS = 'http://www.w3.org/2000/svg';
  var BAD = /^(ng-|cdk-|mat-|mdc-|ripple|focus|hover|active|selected|disabled|open|opened|visible|hidden|loading|ftl-)|\d{3,}/i;

  var UI_CSS = [
    ':host{--bg:#f6f6f8;--fg:#1a1a1c;--muted:#6b7280;--line:#e4e4e8;--row:#ececef;--primary:#0f172a;--primary-fg:#fff;--danger:#dc2626;--danger-bg:#fde4e4;--handle:#2e2e33;--icon:#444746;--fab-bg:rgba(255,255,255,.88);--fab-line:rgba(15,23,42,.12);--fab-sh:0 4px 14px rgba(15,23,42,.16),0 1px 3px rgba(15,23,42,.1);--p-bg:#fff;--p-fg:#1f2430;--p-line:#e8eaf0;--p-soft:#f3f4f8;--p-soft2:#e7e9f0;--p-muted:#8a93a6;--p-tree:#f8f9fc;--p-guide:#dfe3ec;--p-cur:rgba(79,70,229,.09);--p-sub:#5f6882;--hl:#4f46e5;--hl-a:rgba(79,70,229,.13);--hl-b:rgba(79,70,229,.06);--hl-g:rgba(79,70,229,.18);--p-tag:#4f46e5;--p-id:#b45309;--p-cls:#0f766e;--p-grip:#d3d8e2;--p-accent:#4f46e5;--p-chip:rgba(79,70,229,.1);--p-sh:0 12px 32px rgba(24,30,50,.2),0 2px 8px rgba(24,30,50,.1)}',
    ':host([data-theme=dark]){--bg:#222226;--fg:#ececee;--muted:#9a9aa3;--line:#35353b;--row:#2e2e33;--primary:#e8eaf0;--primary-fg:#10131a;--danger:#ff8a80;--danger-bg:#4a2a2a;--handle:#b8b8c0;--icon:#c4c7c5;--fab-bg:rgba(37,39,46,.88);--fab-line:rgba(255,255,255,.14);--fab-sh:0 4px 16px rgba(0,0,0,.45),0 1px 4px rgba(0,0,0,.3);--p-bg:#25272e;--p-fg:#eceef4;--p-line:#363944;--p-soft:#2f323b;--p-soft2:#3b3f4a;--p-muted:#8f97aa;--p-tree:#1f2127;--p-guide:#3a3e4a;--p-cur:rgba(129,140,248,.16);--p-sub:#a3abc0;--hl:#818cf8;--hl-a:rgba(129,140,248,.2);--hl-b:rgba(129,140,248,.1);--hl-g:rgba(129,140,248,.26);--p-tag:#a5b4fc;--p-id:#fbbf24;--p-cls:#5eead4;--p-grip:#4a4e5b;--p-accent:#818cf8;--p-chip:rgba(129,140,248,.18);--p-sh:0 12px 32px rgba(0,0,0,.5)}',
    '*{box-sizing:border-box;-webkit-tap-highlight-color:transparent}',
    'button{font:inherit;color:inherit;border:0;background:none;padding:0;margin:0;cursor:pointer;touch-action:manipulation}',
    'svg{width:22px;height:22px;fill:none;stroke:currentColor;stroke-width:2;stroke-linecap:round;stroke-linejoin:round;display:block;pointer-events:none}',
    '.dock{position:fixed;left:0;top:0;display:flex;flex-direction:column;align-items:center;gap:4px;padding:3px;border-radius:24px;background:var(--fab-bg);border:1px solid var(--fab-line);box-shadow:var(--fab-sh);backdrop-filter:blur(8px);-webkit-backdrop-filter:blur(8px);opacity:.42;transition:left .22s cubic-bezier(.22,1,.36,1),top .22s cubic-bezier(.22,1,.36,1),opacity .25s ease,transform .15s ease;z-index:1;touch-action:none;user-select:none;-webkit-user-select:none;pointer-events:auto;cursor:grab}',
    '.dock.no-anim{transition:none}',
    '.dock.active,.dock.dragging,.dock:hover{opacity:1}',
    '.dock.dragging{transition:none;cursor:grabbing;transform:scale(1.06)}',
    '.dock.snap-left{border-top-left-radius:14px;border-bottom-left-radius:14px}',
    '.dock.snap-right{border-top-right-radius:14px;border-bottom-right-radius:14px}',
    '.hdr{width:38px;height:38px;display:flex;align-items:center;justify-content:center;border-radius:50%;color:var(--icon);touch-action:none;pointer-events:auto}',
    '.hdr:active{background:rgba(128,128,128,.22)}',
    '.hdr svg{width:20px;height:20px}',
    '.backdrop{position:fixed;left:0;top:0;right:0;bottom:0;background:rgba(0,0,0,.4);opacity:0;pointer-events:none;transition:opacity .2s;z-index:2}',
    '.backdrop.on{opacity:1;pointer-events:auto}',
    '.sheet{position:fixed;left:0;right:0;bottom:0;max-height:72vh;display:flex;flex-direction:column;background:var(--bg);color:var(--fg);border-radius:24px 24px 0 0;transform:translateY(105%);visibility:hidden;pointer-events:none;transition:transform .25s ease,visibility 0s .25s;z-index:3;padding-bottom:env(safe-area-inset-bottom,0px);box-shadow:0 -4px 24px rgba(0,0,0,.18)}',
    '.sheet.on{transform:none;visibility:visible;pointer-events:auto;transition:transform .25s ease}',
    '.handle{width:44px;height:4px;border-radius:2px;background:var(--handle);margin:14px auto 12px;flex:none;opacity:.85}',
    '.head{display:flex;align-items:center;justify-content:space-between;padding:0 8px 0 16px;height:48px;border-bottom:1px solid var(--line);flex:none}',
    '.title{font-size:14px;font-weight:500}',
    '.icon{width:40px;height:40px;display:flex;align-items:center;justify-content:center;border-radius:50%}',
    '.body{padding:16px;display:flex;flex-direction:column;min-height:0}',
    '.primary{display:flex;align-items:center;justify-content:center;gap:10px;width:100%;height:54px;border-radius:12px;background:var(--primary);color:var(--primary-fg);font-size:16px;font-weight:600;flex:none}',
    '.primary svg{width:20px;height:20px}',
    '.count{margin:12px 0 8px;color:var(--muted);font-size:14px;flex:none}',
    '.list{overflow:auto;display:flex;flex-direction:column;gap:8px;min-height:0;overscroll-behavior:contain}',
    '.row{display:flex;align-items:center;gap:8px;background:var(--row);border-radius:10px;padding:8px 8px 8px 12px;flex:none}',
    '.sel{flex:1;min-width:0;font:13px ui-monospace,SFMono-Regular,Menlo,Consolas,monospace;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}',
    '.sq{width:36px;height:32px;border-radius:8px;display:flex;align-items:center;justify-content:center;background:var(--danger-bg);color:var(--danger);flex:none}',
    '.sq svg{width:18px;height:18px}',
    '.clear{display:none;margin-top:12px;height:46px;width:100%;border-radius:10px;background:var(--row);border:1px solid var(--line);color:var(--danger);font-size:15px;flex:none}',
    '.hl{position:fixed;display:none;border:1.5px dashed var(--hl);background:var(--hl-b);pointer-events:none;z-index:0;border-radius:4px}',
    '.hl.t{border:2px solid var(--hl);background:var(--hl-a);box-shadow:0 0 0 3px var(--hl-g)}',
    '.bar{position:fixed;left:0;top:0;width:min(calc(100vw - 20px),520px);display:none;flex-direction:column;border-radius:20px;background:var(--p-bg);color:var(--p-fg);border:1px solid var(--p-line);box-shadow:var(--p-sh);z-index:4;overflow:hidden;pointer-events:auto}',
    '.grip{height:20px;flex:none;display:flex;align-items:center;justify-content:center;touch-action:none;cursor:grab}',
    '.grip i{display:block;width:36px;height:4px;border-radius:2px;background:var(--p-grip)}',
    '.top{display:flex;align-items:flex-start;gap:2px;padding:0 6px 0 12px;flex:none}',
    '.field{flex:1;min-width:0;resize:none;border:1.5px solid transparent;background:var(--p-soft);color:var(--p-fg);border-radius:12px;padding:8px 11px;font:12.5px/1.4 ui-monospace,SFMono-Regular,Menlo,Consolas,monospace;outline:none;overflow:auto;height:38px;max-height:54px;margin:0}',
    '.field:focus{border-color:var(--p-accent);background:var(--p-bg)}',
    '.field.bad{border-color:#ef4444}',
    '.field::placeholder{color:var(--p-muted);font-family:system-ui,-apple-system,Roboto,sans-serif;font-size:13.5px}',
    '.gh{width:34px;height:38px;flex:none;border-radius:11px;display:flex;align-items:center;justify-content:center;color:var(--p-muted)}',
    '.gh:active{background:var(--p-soft)}',
    '.gh svg{width:19px;height:19px}',
    '.meta{display:flex;align-items:center;justify-content:space-between;gap:6px;padding:6px 12px 0;min-height:30px;flex:none}',
    '.stat{display:flex;align-items:center;min-width:0;font-size:12px;font-weight:500;color:var(--p-muted);white-space:nowrap;overflow:hidden;text-overflow:ellipsis}',
    '.stat::before{content:"";width:8px;height:8px;border-radius:50%;background:currentColor;margin-right:6px;flex:none}',
    '.stat:empty::before{display:none}',
    '.stat.ok{color:#16a34a}',
    '.stat.multi{color:var(--p-accent)}',
    '.stat.warn{color:#d97706}',
    '.stat.bad{color:#dc2626}',
    '.scope{display:none;align-items:center;gap:2px;flex:none;font-size:11.5px;color:var(--p-muted)}',
    '.sl{margin:0 4px 0 6px}',
    '.st{width:24px;height:24px;border-radius:8px;background:var(--p-soft);color:var(--p-fg);display:flex;align-items:center;justify-content:center}',
    '.st svg{width:15px;height:15px}',
    '.tb{width:auto;padding:0 8px 0 4px;gap:1px;font-size:12px;font-weight:500}',
    '.tb svg{transition:transform .15s}',
    '.tb.open svg{transform:rotate(90deg)}',
    '.sn{min-width:16px;text-align:center;font-weight:600;color:var(--p-fg)}',
    '.toks{display:none;gap:6px;padding:6px 12px 0;overflow-x:auto;flex:none;scrollbar-width:none}',
    '.toks::-webkit-scrollbar{display:none}',
    '.tok{flex:none;max-width:220px;height:26px;padding:0 10px;border-radius:13px;border:1.5px solid var(--p-line);background:var(--p-bg);color:var(--p-muted);font:11.5px ui-monospace,SFMono-Regular,Menlo,Consolas,monospace;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}',
    '.toks.stale .tok{opacity:.45}',
    '.tok.on{background:var(--p-chip);border-color:var(--p-accent);color:var(--p-accent);font-weight:600}',
    '.acts{display:flex;gap:6px;padding:8px 12px 10px;flex:none}',
    '.act{width:42px;height:40px;flex:none;border-radius:12px;background:var(--p-soft);color:var(--p-fg);display:flex;align-items:center;justify-content:center}',
    '.act:active{background:var(--p-soft2)}',
    '.act svg{width:20px;height:20px}',
    '.act.pv{width:auto;padding:0 12px;gap:6px;font-size:13.5px;font-weight:500}',
    '.act.pv svg{width:18px;height:18px}',
    '.act.pv.on{background:var(--p-chip);color:var(--p-accent)}',
    '.blk{flex:1;min-width:0;height:40px;border-radius:12px;background:#ef4444;color:#fff;display:flex;align-items:center;justify-content:center;gap:7px;font-size:14.5px;font-weight:600;box-shadow:0 2px 8px rgba(239,68,68,.28)}',
    '.blk:active{background:#dc3a3a}',
    '.blk svg{width:17px;height:17px}',
    '.blk[disabled]{box-shadow:none}',
    '.near{display:none;position:relative;margin:0 10px 10px;border-radius:12px;background:var(--p-tree);border:1px solid var(--p-line);max-height:min(20vh,148px);overflow:auto;overscroll-behavior:contain;padding:3px}',
    '.nb{display:flex;align-items:center;width:100%;height:28px;padding:0 8px 0 3px;border-radius:8px;color:var(--p-fg);font:12px ui-monospace,SFMono-Regular,Menlo,Consolas,monospace;text-align:left;white-space:nowrap;overflow:hidden;flex:none}',
    '.nb:active{background:var(--p-soft)}',
    '.nb.sib{opacity:.78}',
    '.nb.cur{background:var(--p-cur);opacity:1;box-shadow:inset 3px 0 0 var(--p-accent)}',
    '.gd{flex:none;width:12px;height:28px;margin-left:2px;border-left:1px solid var(--p-guide)}',
    '.tw{flex:none;width:16px;height:16px;margin-right:2px;display:flex;align-items:center;justify-content:center;color:var(--p-muted)}',
    '.tw svg{width:12px;height:12px;stroke-width:2.6;transition:transform .15s}',
    '.tw.open svg{transform:rotate(90deg)}',
    '.tw em{display:block;width:4px;height:4px;border-radius:50%;background:var(--p-guide)}',
    '.tg{flex:none;color:var(--p-tag);font-weight:600}',
    '.tx{flex:0 1 auto;min-width:0;max-width:62%;margin-left:8px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;font:12.5px system-ui,-apple-system,Roboto,sans-serif;color:var(--p-sub)}',
    '.mt{flex:1 1 0;min-width:0;margin-left:8px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}',
    '.ii{color:var(--p-id)}',
    '.cl{color:var(--p-cls)}',
    'button[disabled]{opacity:.45}',
    '.pill{position:fixed;display:none;left:0;top:0;width:48px;height:48px;border-radius:50%;background:var(--p-bg);color:var(--p-accent);border:1px solid var(--p-line);align-items:center;justify-content:center;box-shadow:var(--p-sh);z-index:4;touch-action:none;pointer-events:auto;cursor:grab}',
    '.toast{position:fixed;left:50%;bottom:calc(88px + env(safe-area-inset-bottom,0px));transform:translateX(-50%);background:#1c2230;color:#fff;padding:10px 16px;border-radius:12px;font-size:14px;opacity:0;pointer-events:none;transition:opacity .2s;z-index:5;max-width:80vw;white-space:nowrap}',
    '.toast.on{opacity:1}'
  ].join('\n');

  var ICONS = {
    shield: ['M12 3l7 3v5c0 4.5-3 8.2-7 10-4-1.8-7-5.5-7-10V6z', 'M9.5 9.5l5 5', 'M14.5 9.5l-5 5'],
    cursor: ['M5 3.5v15l4.2-4 2.8 6 2.3-1-2.8-5.9H18z'],
    copy: ['M9 9h10a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H9a1 1 0 0 1-1-1V10a1 1 0 0 1 1-1z', 'M5 15V5a1 1 0 0 1 1-1h10'],
    x: ['M6 6l12 12', 'M18 6L6 18'],
    minus: ['M6 12h12'],
    up: ['M12 19V5', 'M6 11l6-6 6 6'],
    down: ['M12 5v14', 'M6 13l6 6 6-6'],
    plus: ['M12 6v12', 'M6 12h12'],
    chev: ['M9 6l6 6-6 6'],
    eye: ['M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12z', 'M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6z'],
    tune: ['M4 7h10', 'M18 7h2', 'M16 5v4', 'M4 17h2', 'M10 17h10', 'M8 15v4'],
    eyeoff: ['M3 3l18 18', 'M10.6 6.1A9.9 9.9 0 0 1 12 6c6.4 0 10 6 10 6a17 17 0 0 1-3.1 3.8', 'M6.6 6.7A16.6 16.6 0 0 0 2 12s3.6 6 10 6a9.7 9.7 0 0 0 4-.9', 'M9.9 9.9a3 3 0 0 0 4.2 4.2']
  };

  var blocked = [];
  try {
    var saved = JSON.parse(localStorage.getItem(KEY) || '[]');
    if (Array.isArray(saved)) {
      blocked = saved.filter(function (s) { return typeof s === 'string' && s; });
    }
  } catch (e) {}

  var posFrac = null;
  var pillFrac = null;
  var treeOpen = true;
  var fabPos = { side: 'right', y: 0.30 };
  try {
    var pf = JSON.parse(localStorage.getItem(POS_KEY) || 'null');
    if (pf && isFinite(pf.x) && isFinite(pf.y)) {
      posFrac = { x: Math.max(0, Math.min(1, pf.x)), y: Math.max(0, Math.min(1, pf.y)) };
    }
  } catch (e) {}

  try {
    var qf = JSON.parse(localStorage.getItem(PILL_KEY) || 'null');
    if (qf && isFinite(qf.x) && isFinite(qf.y)) {
      pillFrac = { x: Math.max(0, Math.min(1, qf.x)), y: Math.max(0, Math.min(1, qf.y)) };
    }
    treeOpen = localStorage.getItem(TREE_KEY) !== '0';
  } catch (e) {}

  try {
    var ff = JSON.parse(localStorage.getItem(FAB_KEY) || 'null');
    if (ff && (ff.side === 'left' || ff.side === 'right') && isFinite(ff.y)) {
      fabPos = { side: ff.side, y: Math.max(0, Math.min(1, ff.y)) };
    }
  } catch (e) {}

  function save() {
    try { localStorage.setItem(KEY, JSON.stringify(blocked)); } catch (e) {}
  }

  var blockH = { sheet: null, style: null };
  var prevH = { sheet: null, style: null };

  function injectCss(h, css) {
    try {
      if (!h.sheet) h.sheet = new CSSStyleSheet();
      h.sheet.replaceSync(css);
      if (document.adoptedStyleSheets.indexOf(h.sheet) < 0) {
        document.adoptedStyleSheets = Array.prototype.slice.call(document.adoptedStyleSheets).concat([h.sheet]);
      }
      return;
    } catch (e) {}
    var root = document.head || document.documentElement;
    if (!root) return;
    if (!h.style || !h.style.isConnected) {
      h.style = document.createElement('style');
      root.appendChild(h.style);
    }
    h.style.textContent = css;
  }

  function applyBlocks() {
    injectCss(blockH, blocked.map(function (s) { return s + '{display:none!important}'; }).join('\n'));
  }

  applyBlocks();

  function esc(s) {
    return window.CSS && CSS.escape ? CSS.escape(s) : s.replace(/[^\w-]/g, '\\$&');
  }

  function unique(sel, el) {
    try {
      var l = document.querySelectorAll(sel);
      return l.length === 1 && l[0] === el;
    } catch (e) {
      return false;
    }
  }

  function part(el) {
    var tag = el.tagName.toLowerCase();
    var id = el.getAttribute('id');
    if (id && /^[A-Za-z][\w-]*$/.test(id) && !/\d{3,}/.test(id)) return '#' + id;
    var s = tag;
    var tid = el.hasAttribute('data-test-id') ? 'data-test-id' : el.hasAttribute('data-testid') ? 'data-testid' : '';
    var tv = tid ? el.getAttribute(tid) : '';
    if (tv && tv.length < 60) {
      s += '[' + tid + '="' + tv.replace(/["\\]/g, '\\$&') + '"]';
    } else {
      var cls = Array.prototype.filter.call(el.classList, function (c) { return c.length < 40 && !BAD.test(c); }).slice(0, 3);
      cls.forEach(function (c) { s += '.' + esc(c); });
      var al = el.getAttribute('aria-label');
      if (!cls.length && al && al.length < 40) s += '[aria-label="' + al.replace(/["\\]/g, '\\$&') + '"]';
    }
    var parent = el.parentElement;
    if (parent) {
      var same = 0;
      var idx = 0;
      for (var c = parent.firstElementChild; c; c = c.nextElementSibling) {
        if (c.tagName === el.tagName) {
          idx++;
          if (c === el) var at = idx;
        }
        try { if (c.matches(s)) same++; } catch (e) {}
      }
      if (same > 1) s += ':nth-of-type(' + at + ')';
    }
    return s;
  }

  function build(el) {
    var parts = [];
    var cur = el;
    while (cur && cur.nodeType === 1 && cur !== document.body && cur !== document.documentElement) {
      parts.unshift(part(cur));
      var sel = parts.join(' > ');
      if (unique(sel, el)) return sel;
      cur = cur.parentElement;
    }
    parts = [];
    for (cur = el; cur && cur !== document.documentElement; cur = cur.parentElement) {
      var n = 1;
      for (var p = cur.previousElementSibling; p; p = p.previousElementSibling) {
        if (p.tagName === cur.tagName) n++;
      }
      parts.unshift(cur.tagName.toLowerCase() + ':nth-of-type(' + n + ')');
    }
    return parts.join(' > ');
  }

  function dark() {
    var els = [document.body, document.documentElement];
    for (var i = 0; i < els.length; i++) {
      if (!els[i]) continue;
      var m = getComputedStyle(els[i]).backgroundColor.match(/[\d.]+/g);
      if (m && m.length >= 3 && (m.length < 4 || +m[3] > 0.5)) {
        return 0.299 * m[0] + 0.587 * m[1] + 0.114 * m[2] < 128;
      }
    }
    return !!(window.matchMedia && matchMedia('(prefers-color-scheme: dark)').matches);
  }

  function mk(tag, cls, text) {
    var e = document.createElement(tag);
    if (cls) e.className = cls;
    if (text) e.textContent = text;
    return e;
  }

  function icon(name) {
    var s = document.createElementNS(NS, 'svg');
    s.setAttribute('viewBox', '0 0 24 24');
    ICONS[name].forEach(function (d) {
      var p = document.createElementNS(NS, 'path');
      p.setAttribute('d', d);
      s.appendChild(p);
    });
    return s;
  }

  function btn(cls, name, label) {
    var b = mk('button', cls);
    b.type = 'button';
    if (label) b.setAttribute('aria-label', label);
    if (name) b.appendChild(icon(name));
    return b;
  }

  function copy(text) {
    var ok = false;
    try {
      var ta = document.createElement('textarea');
      ta.value = text;
      ta.setAttribute('readonly', '');
      ta.style.position = 'fixed';
      ta.style.left = '0';
      ta.style.top = '0';
      ta.style.opacity = '0';
      shadow.appendChild(ta);
      ta.select();
      ta.setSelectionRange(0, text.length);
      ok = document.execCommand('copy');
      shadow.removeChild(ta);
    } catch (e) {}
    if (ok) return Promise.resolve(true);
    try {
      return navigator.clipboard.writeText(text).then(function () { return true; }, function () { return false; });
    } catch (e) {
      return Promise.resolve(false);
    }
  }

  var host, shadow, dock, hdr, diagBtn, backdrop, sheet, countEl, listEl, clearBtn, bar, field, stat, scope, scopeNum, scopeMinus, scopePlus, treeBtn, metaEl, toks, blockBtn, prevBtn, upBtn, downBtn, pill, toastEl;
  var hls = [];
  var dragging = false;
  var near;
  var toastTimer = 0;
  var clearTimer = 0;
  var fabIdleTimer = 0;
  var fabPlaced = false;
  var fabSnapUntil = 0;
  var suppressClickUntil = 0;
  var pick = { on: false, min: false, target: null, trail: [], craft: null, matches: [], ok: false, prev: false };
  var st = { theme: '' };

  function toast(msg) {
    toastEl.textContent = msg;
    toastEl.classList.add('on');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(function () { toastEl.classList.remove('on'); }, 1600);
  }

  function render() {
    var n = blocked.length;
    countEl.textContent = n === 0 ? 'No elements blocked' : n === 1 ? '1 element blocked' : n + ' elements blocked';
    listEl.textContent = '';
    blocked.forEach(function (s) {
      var row = mk('div', 'row');
      var t = mk('div', 'sel', s);
      var c = btn('sq', 'copy', 'Copy selector');
      var d = btn('sq', 'x', 'Remove');
      c.addEventListener('click', function () {
        copy(s).then(function (ok) { toast(ok ? 'Selector copied' : 'Copy failed'); });
      });
      d.addEventListener('click', function () {
        var i = blocked.indexOf(s);
        if (i >= 0) blocked.splice(i, 1);
        save();
        applyBlocks();
        render();
      });
      row.appendChild(t);
      row.appendChild(c);
      row.appendChild(d);
      listEl.appendChild(row);
    });
    clearBtn.style.display = n ? 'block' : 'none';
    clearBtn.textContent = 'Clear all blocks';
    clearTimeout(clearTimer);
  }

  function openSheet() {
    render();
    backdrop.classList.add('on');
    sheet.classList.add('on');
  }

  function closeSheet() {
    backdrop.classList.remove('on');
    sheet.classList.remove('on');
  }

  function snippet(e) {
    var w = document.createTreeWalker(e, NodeFilter.SHOW_TEXT);
    var out = '';
    var steps = 0;
    var n;
    while (out.length < 32 && steps++ < 40 && (n = w.nextNode())) {
      var t = n.nodeValue.replace(/\s+/g, ' ').trim();
      if (t) out += (out ? ' ' : '') + t;
    }
    return out.slice(0, 32);
  }

  function skip(e) {
    if (/^(script|style|link|meta|noscript|template)$/i.test(e.tagName) || e === host) return true;
    try { return getComputedStyle(e).display === 'none'; } catch (x) { return false; }
  }

  function nearbyRows(el) {
    var rows = [];
    var anc = [];
    var cut = false;
    for (var p = el.parentElement; p && p !== document.body && p !== document.documentElement; p = p.parentElement) {
      if (anc.length >= 6) {
        cut = true;
        break;
      }
      anc.unshift(p);
    }
    if (cut) rows.push({ more: true, depth: 0 });
    anc.forEach(function (a, i) { rows.push({ el: a, depth: i, open: true }); });
    var d = anc.length;
    var before = [];
    for (var a = el.previousElementSibling; a && before.length < 2; a = a.previousElementSibling) {
      if (!skip(a)) before.unshift(a);
    }
    var after = [];
    for (var b = el.nextElementSibling; b && after.length < 2; b = b.nextElementSibling) {
      if (!skip(b)) after.push(b);
    }
    var kids = [];
    var more = false;
    for (var c = el.firstElementChild; c; c = c.nextElementSibling) {
      if (skip(c)) continue;
      if (kids.length >= 8) {
        more = true;
        break;
      }
      kids.push(c);
    }
    before.forEach(function (x) { rows.push({ el: x, depth: d, sib: true }); });
    rows.push({ el: el, depth: d, cur: true, open: kids.length > 0 });
    kids.forEach(function (k) { rows.push({ el: k, depth: d + 1 }); });
    if (more) rows.push({ more: true, depth: d + 1 });
    after.forEach(function (x) { rows.push({ el: x, depth: d, sib: true }); });
    return rows;
  }

  function renderNear() {
    near.textContent = '';
    var t = pick.target;
    if (!t || !treeOpen) {
      near.style.display = 'none';
      return;
    }
    var cur = null;
    nearbyRows(t).forEach(function (r) {
      var b = mk('button', 'nb' + (r.cur ? ' cur' : '') + (r.sib ? ' sib' : ''));
      b.type = 'button';
      for (var g = 0; g < Math.min(r.depth, 9); g++) b.appendChild(mk('span', 'gd'));
      var tw = mk('span', 'tw' + (r.open ? ' open' : ''));
      if (r.more || !r.el.firstElementChild) tw.appendChild(mk('em'));
      else tw.appendChild(icon('chev'));
      b.appendChild(tw);
      if (r.more) {
        b.disabled = true;
        b.appendChild(mk('span', 'tg', 'more\u2026'));
      } else {
        var e = r.el;
        b.appendChild(mk('span', 'tg', e.tagName.toLowerCase()));
        var s = snippet(e);
        if (s) b.appendChild(mk('span', 'tx', s));
        var mt = mk('span', 'mt');
        if (e.id && e.id.length < 30) mt.appendChild(mk('span', 'ii', '#' + e.id));
        Array.prototype.filter.call(e.classList, function (c) { return c.length < 30 && !BAD.test(c); }).slice(0, 3).forEach(function (c) {
          mt.appendChild(mk('span', 'cl', '.' + c));
        });
        b.appendChild(mt);
        b.addEventListener('click', function () { setTarget(e); });
      }
      if (r.cur) cur = b;
      near.appendChild(b);
    });
    near.style.display = 'block';
    if (cur) near.scrollTop = Math.max(0, cur.offsetTop - near.clientHeight / 3);
  }

  function tokensFor(el) {
    var t = [{ k: 'tag', s: el.tagName.toLowerCase(), on: true }];
    var id = el.getAttribute('id');
    if (id && /^[A-Za-z][\w-]*$/.test(id) && !/\d{3,}/.test(id)) t.push({ k: 'id', s: '#' + id, on: true });
    var tid = el.hasAttribute('data-test-id') ? 'data-test-id' : el.hasAttribute('data-testid') ? 'data-testid' : '';
    var tv = tid ? el.getAttribute(tid) : '';
    if (tv && tv.length < 60) t.push({ k: 'attr', s: '[' + tid + '="' + tv.replace(/["\\]/g, '\\$&') + '"]', on: true });
    Array.prototype.filter.call(el.classList, function (c) { return c.length < 40 && !BAD.test(c); }).slice(0, 6).forEach(function (c, i) {
      t.push({ k: 'cls', s: '.' + esc(c), on: i < 3 });
    });
    var al = el.getAttribute('aria-label');
    if (al && al.length < 40) t.push({ k: 'attr', s: '[aria-label="' + al.replace(/["\\]/g, '\\$&') + '"]', on: false });
    var role = el.getAttribute('role');
    if (role && role.length < 30) t.push({ k: 'attr', s: '[role="' + role.replace(/["\\]/g, '\\$&') + '"]', on: false });
    if (el.parentElement) {
      var n = 1;
      for (var p = el.previousElementSibling; p; p = p.previousElementSibling) {
        if (p.tagName === el.tagName) n++;
      }
      t.push({ k: 'nth', s: ':nth-of-type(' + n + ')', on: false });
    }
    return t;
  }

  function assemble(c) {
    var core = c.tokens.filter(function (t) { return t.on; }).map(function (t) { return t.s; }).join('') || '*';
    return c.anc.slice(0, c.k).reverse().concat([core]).join(' > ');
  }

  function craftFor(el) {
    var c = { tokens: tokensFor(el), anc: [], k: 0, fallback: false };
    for (var p = el.parentElement; p && p !== document.body && p !== document.documentElement && c.anc.length < 6; p = p.parentElement) {
      c.anc.push(part(p));
    }
    var last = c.tokens[c.tokens.length - 1];
    var nth = last.k === 'nth' ? last : null;
    for (var pass = 0; pass < 2; pass++) {
      if (pass === 1) {
        if (!nth) break;
        nth.on = true;
      }
      for (c.k = 0; c.k <= c.anc.length; c.k++) {
        if (unique(assemble(c), el)) return c;
      }
    }
    if (nth) nth.on = false;
    c.k = Math.min(2, c.anc.length);
    c.fallback = true;
    return c;
  }

  function evalSel(sel) {
    var out = { list: [], err: false, unsafe: false };
    if (!sel) return out;
    try {
      var l = document.querySelectorAll(sel);
      for (var i = 0; i < l.length; i++) {
        var e = l[i];
        if (e === host) continue;
        if (e === document.documentElement || e === document.body || e.contains(host)) out.unsafe = true;
        out.list.push(e);
      }
    } catch (x) {
      out.err = true;
    }
    if (out.list.length > 500) out.unsafe = true;
    return out;
  }

  function updateMatches() {
    var sel = field.value.trim();
    var r = evalSel(sel);
    pick.matches = r.list;
    pick.ok = !!sel && !r.err && !r.unsafe;
    var cls = 'stat';
    var txt = '';
    if (!sel) txt = '';
    else if (r.err) {
      txt = 'Invalid selector';
      cls += ' bad';
    } else if (r.unsafe) {
      txt = 'Too broad';
      cls += ' bad';
    } else if (!r.list.length) {
      txt = 'No match';
      cls += ' warn';
    } else if (r.list.length === 1) {
      txt = '1 match';
      cls += ' ok';
    } else {
      txt = r.list.length + ' matches';
      cls += ' multi';
    }
    stat.className = cls;
    stat.textContent = txt;
    metaEl.style.display = sel || pick.target ? 'flex' : 'none';
    field.classList.toggle('bad', r.err || r.unsafe);
    blockBtn.disabled = !pick.ok;
    prevBtn.disabled = !pick.ok && !pick.prev;
    applyPreview();
    positionHl();
  }

  function autosize() {
    field.style.height = 'auto';
    if (field.scrollHeight) field.style.height = Math.min(field.scrollHeight + 2, 54) + 'px';
  }

  function renderCraft() {
    var c = pick.craft;
    toks.textContent = '';
    toks.classList.remove('stale');
    toks.style.display = c ? 'flex' : 'none';
    scope.style.display = c ? 'flex' : 'none';
    if (!c) return;
    c.tokens.forEach(function (tk) {
      var b = mk('button', 'tok' + (tk.on ? ' on' : ''), tk.s);
      b.type = 'button';
      b.addEventListener('click', function () {
        tk.on = !tk.on;
        applyCraft();
      });
      toks.appendChild(b);
    });
    scopeNum.textContent = String(c.k);
    scopeMinus.disabled = c.k <= 0;
    scopePlus.disabled = c.k >= c.anc.length;
  }

  function applyCraft() {
    field.value = assemble(pick.craft);
    field.scrollTop = 0;
    renderCraft();
    updateMatches();
    autosize();
    placePanel();
  }

  function placeEl(el, frac, gap) {
    if (!el || el.style.display !== 'flex') return;
    var r = el.getBoundingClientRect();
    var vw = innerWidth;
    var vh = innerHeight;
    var x = frac ? frac.x * (vw - r.width) : (vw - r.width) / 2;
    var y = frac ? frac.y * (vh - r.height) : vh - r.height - gap;
    el.style.left = Math.round(Math.max(0, Math.min(x, vw - r.width))) + 'px';
    el.style.top = Math.round(Math.max(0, Math.min(y, vh - r.height))) + 'px';
  }

  function placePanel() {
    if (dragging) return;
    placeEl(bar, posFrac, 16);
    placeEl(pill, pillFrac, 24);
  }

  function bindDrag(h, el, get, set, key, onTap) {
    var d = null;
    h.addEventListener('pointerdown', function (e) {
      var r = el.getBoundingClientRect();
      d = { id: e.pointerId, ox: e.clientX - r.left, oy: e.clientY - r.top, sx: e.clientX, sy: e.clientY, moved: false };
      dragging = true;
      try { h.setPointerCapture(e.pointerId); } catch (x) {}
      e.preventDefault();
    });
    h.addEventListener('pointermove', function (e) {
      if (!d || e.pointerId !== d.id) return;
      if (!d.moved && Math.abs(e.clientX - d.sx) + Math.abs(e.clientY - d.sy) < 6) return;
      d.moved = true;
      var r = el.getBoundingClientRect();
      var fw = innerWidth - r.width;
      var fh = innerHeight - r.height;
      var x = Math.max(0, Math.min(e.clientX - d.ox, fw));
      var y = Math.max(0, Math.min(e.clientY - d.oy, fh));
      el.style.left = Math.round(x) + 'px';
      el.style.top = Math.round(y) + 'px';
      set({ x: fw > 0 ? x / fw : 0.5, y: fh > 0 ? y / fh : 1 });
    });
    var finish = function (e, tapOk) {
      if (!d || e.pointerId !== d.id) return;
      var was = d;
      d = null;
      dragging = false;
      if (was.moved) {
        var f = get();
        if (f) {
          try { localStorage.setItem(key, JSON.stringify(f)); } catch (x) {}
        }
      } else if (tapOk && onTap) {
        onTap();
      }
    };
    h.addEventListener('pointerup', function (e) { finish(e, true); });
    h.addEventListener('pointercancel', function (e) { finish(e, false); });
  }

  function positionHl() {
    var list = pick.on && !pick.min ? pick.matches : [];
    var n = Math.min(list.length, 40);
    while (hls.length < n) {
      var d = mk('div', 'hl');
      shadow.appendChild(d);
      hls.push(d);
    }
    for (var i = 0; i < hls.length; i++) {
      var e = i < n ? list[i] : null;
      var r = e && e.isConnected ? e.getBoundingClientRect() : null;
      var h = hls[i];
      if (!r || (!r.width && !r.height)) {
        h.style.display = 'none';
        continue;
      }
      h.className = e === pick.target ? 'hl t' : 'hl';
      var br = '';
      try { br = getComputedStyle(e).borderRadius; } catch (x) {}
      h.style.borderRadius = br && br !== '0px' ? br : '4px';
      h.style.display = 'block';
      h.style.left = r.left + 'px';
      h.style.top = r.top + 'px';
      h.style.width = r.width + 'px';
      h.style.height = r.height + 'px';
    }
  }

  function showPick() {
    if (dock) dock.style.display = pick.on ? 'none' : 'flex';
    bar.style.display = pick.on && !pick.min ? 'flex' : 'none';
    pill.style.display = pick.on && pick.min ? 'flex' : 'none';
    if (!pick.on) placeFab(false);
    placePanel();
    positionHl();
  }

  function setTarget(e, trail) {
    pick.target = e;
    pick.trail = trail || [];
    pick.craft = e ? craftFor(e) : null;
    field.value = e ? (pick.craft.fallback ? build(e) : assemble(pick.craft)) : '';
    field.scrollTop = 0;
    upBtn.disabled = !e;
    downBtn.disabled = !e;
    renderCraft();
    renderNear();
    updateMatches();
    autosize();
    placePanel();
  }

  function goUp() {
    var t = pick.target;
    var p = t && t.parentElement;
    if (!p || p === document.body || p === document.documentElement) {
      toast('Cannot select higher');
      return;
    }
    setTarget(p, pick.trail.concat([t]));
  }

  function goDown() {
    var t = pick.target;
    if (!t) return;
    var tr = pick.trail.slice();
    var next = null;
    while (tr.length) {
      var x = tr[tr.length - 1];
      if (x !== t && t.contains(x)) {
        var c = x;
        while (c.parentElement !== t) c = c.parentElement;
        next = c;
        if (c === x) tr.pop();
        break;
      }
      tr.pop();
    }
    if (!next) {
      for (var k = t.firstElementChild; k; k = k.nextElementSibling) {
        if (!skip(k)) {
          next = k;
          break;
        }
      }
    }
    if (!next) {
      toast('No child element');
      return;
    }
    setTarget(next, tr);
  }

  function applyPreview() {
    var sel = pick.prev && pick.ok ? field.value.trim() : '';
    injectCss(prevH, sel ? sel + '{display:none!important}' : '');
  }

  function setPreview(on) {
    pick.prev = on;
    if (prevBtn) {
      prevBtn.classList.toggle('on', on);
      prevBtn.textContent = '';
      prevBtn.appendChild(icon(on ? 'eyeoff' : 'eye'));
      prevBtn.appendChild(document.createTextNode(on ? 'Restore' : 'Preview'));
    }
    applyPreview();
    positionHl();
  }

  function startPick() {
    closeSheet();
    pick.on = true;
    pick.min = false;
    setPreview(false);
    setTarget(null);
    showPick();
  }

  function stopPick() {
    pick.on = false;
    pick.min = false;
    pick.target = null;
    pick.craft = null;
    pick.trail = [];
    pick.matches = [];
    setPreview(false);
    field.value = '';
    field.blur();
    showPick();
  }

  function commit() {
    var sel = field.value.trim();
    if (!sel) return;
    var r = evalSel(sel);
    if (r.err) {
      toast('Invalid selector');
      return;
    }
    if (r.unsafe) {
      toast('Selector too broad');
      return;
    }
    if (blocked.indexOf(sel) < 0) blocked.push(sel);
    save();
    applyBlocks();
    field.blur();
    setPreview(false);
    setTarget(null);
    toast(r.list.length ? 'Blocked ' + r.list.length : 'Rule added');
  }

  function choose(x, y) {
    var stack = document.elementsFromPoint(x, y);
    for (var i = 0; i < stack.length; i++) {
      var e = stack[i];
      if (e === host || e === document.documentElement || e === document.body) continue;
      field.blur();
      setTarget(e);
      return;
    }
    toast('Cannot select this');
  }

  function ours(e) {
    var p = e.composedPath ? e.composedPath() : [];
    return p.indexOf(host) >= 0;
  }

  function gate(e) {
    return host && pick.on && !pick.min && !ours(e);
  }

  var tap = null;

  function bindPickEvents() {
    var o = { capture: true, passive: false };
    window.addEventListener('touchstart', function (e) {
      if (!gate(e)) return;
      var t = e.touches[0];
      tap = { x: t.clientX, y: t.clientY, at: Date.now(), multi: e.touches.length > 1 };
    }, o);
    window.addEventListener('touchend', function (e) {
      if (!gate(e) || !tap) return;
      var s = tap;
      tap = null;
      var t = e.changedTouches[0];
      if (s.multi || Date.now() - s.at > 600 || Math.hypot(t.clientX - s.x, t.clientY - s.y) > 10) return;
      e.preventDefault();
      e.stopImmediatePropagation();
      choose(t.clientX, t.clientY);
    }, o);
    window.addEventListener('click', function (e) {
      if (!gate(e) || !e.isTrusted) return;
      e.preventDefault();
      e.stopImmediatePropagation();
      choose(e.clientX, e.clientY);
    }, o);
    ['mousedown', 'mouseup', 'pointerdown', 'pointerup', 'auxclick', 'dblclick'].forEach(function (type) {
      window.addEventListener(type, function (e) {
        if (!gate(e) || !e.isTrusted) return;
        e.stopImmediatePropagation();
      }, o);
    });
    window.addEventListener('scroll', positionHl, true);
    window.addEventListener('resize', positionHl);
  }

  // The diagnostics button sits inside the floating dock when the app provides its bridge.
  function hasDiag() {
    return !!(window.ftlDiag && window.ftlDiag.postMessage);
  }

  function wakeFab(hold) {
    if (!dock) return;
    clearTimeout(fabIdleTimer);
    dock.classList.add('active');
    if (!hold) {
      fabIdleTimer = setTimeout(function () {
        if (dock && !dock.classList.contains('dragging')) dock.classList.remove('active');
      }, 1800);
    }
  }

  function fabBounds(w, h) {
    var vw = innerWidth || document.documentElement.clientWidth || 360;
    var vh = innerHeight || document.documentElement.clientHeight || 640;
    var edgeX = Math.min(10, Math.max(4, Math.floor((vw - w) / 4)));
    var minTop = Math.min(16, Math.max(6, Math.floor((vh - h) / 4)));
    var minBot = Math.min(16, Math.max(6, Math.floor((vh - h) / 4)));
    var maxTop = Math.max(minTop, vh - h - minBot);
    return { vw: vw, vh: vh, edgeX: edgeX, minTop: minTop, maxTop: maxTop };
  }

  function saveFabPos() {
    try { localStorage.setItem(FAB_KEY, JSON.stringify(fabPos)); } catch (x) {}
  }

  function placeFab(animate) {
    if (!dock || dragging || dock.style.display === 'none') return;
    if (!animate && fabPlaced && Date.now() < fabSnapUntil) return;
    var r = dock.getBoundingClientRect();
    var w = r.width || 46;
    var h = r.height || (hasDiag() ? 88 : 46);
    var b = fabBounds(w, h);
    var left = Math.round(fabPos.side === 'left' ? b.edgeX : Math.max(b.edgeX, b.vw - w - b.edgeX));
    var top = Math.round(Math.max(b.minTop, Math.min(b.minTop + fabPos.y * (b.maxTop - b.minTop), b.maxTop)));
    var leftPx = left + 'px';
    var topPx = top + 'px';
    if (!animate && fabPlaced && dock.style.left === leftPx && dock.style.top === topPx) return;
    if (animate && fabPlaced) {
      fabSnapUntil = Date.now() + 260;
      dock.classList.remove('no-anim');
    } else {
      dock.classList.add('no-anim');
    }
    dock.style.left = leftPx;
    dock.style.top = topPx;
    dock.classList.toggle('snap-left', fabPos.side === 'left');
    dock.classList.toggle('snap-right', fabPos.side !== 'left');
    if (!fabPlaced || !animate) {
      fabPlaced = true;
      requestAnimationFrame(function () {
        if (dock) dock.classList.remove('no-anim');
      });
    }
  }

  function openBlocker() {
    wakeFab(false);
    stopPick();
    openSheet();
  }

  function openDiag() {
    wakeFab(false);
    try {
      window.ftlDiag.postMessage('open');
    } catch (e) {
      toast('Diagnostics not available');
    }
  }

  function bindFabDrag() {
    var d = null;
    dock.addEventListener('pointerdown', function (e) {
      if (e.button && e.button !== 0) return;
      var r = dock.getBoundingClientRect();
      var targetBtn = e.target && e.target.closest ? e.target.closest('button') : null;
      d = {
        id: e.pointerId,
        btn: targetBtn,
        ox: e.clientX - r.left,
        oy: e.clientY - r.top,
        sx: e.clientX,
        sy: e.clientY,
        w: r.width || 46,
        h: r.height || 46,
        moved: false
      };
      dragging = true;
      wakeFab(true);
      try { dock.setPointerCapture(e.pointerId); } catch (x) {}
      e.preventDefault();
    });
    dock.addEventListener('pointermove', function (e) {
      if (!d || e.pointerId !== d.id) return;
      if (!d.moved && Math.hypot(e.clientX - d.sx, e.clientY - d.sy) < 8) return;
      if (!d.moved) {
        d.moved = true;
        dock.classList.add('dragging');
        dock.classList.remove('snap-left', 'snap-right', 'no-anim');
      }
      var b = fabBounds(d.w, d.h);
      var x = Math.max(b.edgeX, Math.min(e.clientX - d.ox, Math.max(b.edgeX, b.vw - d.w - b.edgeX)));
      var y = Math.max(b.minTop, Math.min(e.clientY - d.oy, b.maxTop));
      dock.style.left = Math.round(x) + 'px';
      dock.style.top = Math.round(y) + 'px';
    });
    var finish = function (e, tapOk) {
      if (!d || e.pointerId !== d.id) return;
      var was = d;
      d = null;
      dragging = false;
      dock.classList.remove('dragging');
      try { dock.releasePointerCapture(e.pointerId); } catch (x) {}
      if (was.moved) {
        suppressClickUntil = Date.now() + 400;
        var r = dock.getBoundingClientRect();
        var b = fabBounds(r.width || was.w, r.height || was.h);
        var span = b.maxTop - b.minTop;
        fabPos.side = (r.left + (r.width || was.w) / 2) < b.vw / 2 ? 'left' : 'right';
        fabPos.y = span > 0 ? Math.max(0, Math.min(1, (r.top - b.minTop) / span)) : 0.30;
        saveFabPos();
        placeFab(true);
        wakeFab(false);
      } else if (tapOk) {
        suppressClickUntil = Date.now() + 400;
        if (was.btn === diagBtn) openDiag();
        else openBlocker();
      } else {
        placeFab(true);
        wakeFab(false);
      }
    };
    dock.addEventListener('pointerup', function (e) { finish(e, true); });
    dock.addEventListener('pointercancel', function (e) { finish(e, false); });
  }

  function sync() {
    if (!host || document.hidden) return;
    if (!host.isConnected && document.documentElement) document.documentElement.appendChild(host);
    var theme = dark() ? 'dark' : 'light';
    if (theme !== st.theme) {
      st.theme = theme;
      host.setAttribute('data-theme', theme);
    }
    if (blockH.sheet && document.adoptedStyleSheets.indexOf(blockH.sheet) < 0) applyBlocks();
    if (prevH.sheet && document.adoptedStyleSheets.indexOf(prevH.sheet) < 0) applyPreview();
    if (pick.on && !pick.min) updateMatches();
    else positionHl();
    placePanel();

    var diagVisible = hasDiag();
    if (diagBtn) diagBtn.style.display = diagVisible ? 'flex' : 'none';
    if (dock) {
      dock.style.display = pick.on ? 'none' : 'flex';
      placeFab(false);
    }
  }

  function buildUi() {
    host = document.createElement('div');
    host.id = 'ftl-blocker-host';
    host.style.cssText = 'all:initial;position:fixed;top:0;left:0;width:0;height:0;overflow:visible;pointer-events:none;z-index:2147483647;font:14px/1.3 system-ui,-apple-system,Roboto,sans-serif;color:#1a1a1c;';
    shadow = host.attachShadow({ mode: 'closed' });
    try {
      var cs = new CSSStyleSheet();
      cs.replaceSync(UI_CSS);
      shadow.adoptedStyleSheets = [cs];
    } catch (e) {
      shadow.appendChild(mk('style', '', UI_CSS));
    }

    dock = mk('div', 'dock no-anim');

    diagBtn = btn('hdr', 'tune', 'Diagnostics');
    diagBtn.style.display = hasDiag() ? 'flex' : 'none';
    diagBtn.addEventListener('click', function () {
      if (Date.now() < suppressClickUntil) return;
      openDiag();
    });

    hdr = btn('hdr', 'shield', 'Element blocker');
    hdr.addEventListener('click', function () {
      if (Date.now() < suppressClickUntil) return;
      openBlocker();
    });

    dock.appendChild(diagBtn);
    dock.appendChild(hdr);
    bindFabDrag();

    backdrop = mk('div', 'backdrop');
    backdrop.addEventListener('click', closeSheet);

    sheet = mk('div', 'sheet');
    sheet.appendChild(mk('div', 'handle'));
    var head = mk('div', 'head');
    head.appendChild(mk('div', 'title', 'Element Blocker'));
    var close = btn('icon', 'x', 'Close');
    close.addEventListener('click', closeSheet);
    head.appendChild(close);
    sheet.appendChild(head);

    var body = mk('div', 'body');
    var sel = mk('button', 'primary');
    sel.type = 'button';
    sel.appendChild(icon('cursor'));
    sel.appendChild(document.createTextNode('Select element to block'));
    sel.addEventListener('click', startPick);
    countEl = mk('div', 'count');
    listEl = mk('div', 'list');
    clearBtn = mk('button', 'clear', 'Clear all blocks');
    clearBtn.type = 'button';
    clearBtn.addEventListener('click', function () {
      if (clearBtn.getAttribute('data-arm')) {
        clearBtn.removeAttribute('data-arm');
        blocked = [];
        save();
        applyBlocks();
        render();
        return;
      }
      clearBtn.setAttribute('data-arm', '1');
      clearBtn.textContent = 'Tap again to confirm';
      clearTimeout(clearTimer);
      clearTimer = setTimeout(function () {
        clearBtn.removeAttribute('data-arm');
        clearBtn.textContent = 'Clear all blocks';
      }, 2500);
    });
    body.appendChild(sel);
    body.appendChild(countEl);
    body.appendChild(listEl);
    body.appendChild(clearBtn);
    sheet.appendChild(body);

    bar = mk('div', 'bar');
    var grip = mk('div', 'grip');
    grip.appendChild(mk('i'));

    var top = mk('div', 'top');
    field = mk('textarea', 'field');
    field.rows = 1;
    field.placeholder = 'Tap an element or type a selector';
    field.setAttribute('spellcheck', 'false');
    field.setAttribute('autocomplete', 'off');
    field.setAttribute('autocorrect', 'off');
    field.setAttribute('autocapitalize', 'off');
    field.setAttribute('enterkeyhint', 'go');
    field.addEventListener('input', function () {
      toks.classList.add('stale');
      updateMatches();
      autosize();
      placePanel();
    });
    field.addEventListener('keydown', function (e) {
      if (e.key === 'Enter' && !e.shiftKey) {
        e.preventDefault();
        if (!blockBtn.disabled) commit();
      }
    });
    var min = btn('gh', 'minus', 'Minimize');
    min.addEventListener('click', function () {
      field.blur();
      pick.min = true;
      showPick();
    });
    var stop = btn('gh', 'x', 'Exit');
    stop.addEventListener('click', stopPick);
    top.appendChild(field);
    top.appendChild(min);
    top.appendChild(stop);

    var meta = mk('div', 'meta');
    metaEl = meta;
    meta.style.display = 'none';
    stat = mk('div', 'stat');
    scope = mk('div', 'scope');
    treeBtn = mk('button', 'st tb' + (treeOpen ? ' open' : ''));
    treeBtn.type = 'button';
    treeBtn.appendChild(icon('chev'));
    treeBtn.appendChild(document.createTextNode('Tree'));
    treeBtn.addEventListener('click', function () {
      treeOpen = !treeOpen;
      treeBtn.classList.toggle('open', treeOpen);
      try { localStorage.setItem(TREE_KEY, treeOpen ? '1' : '0'); } catch (x) {}
      renderNear();
      placePanel();
    });
    scope.appendChild(treeBtn);
    scope.appendChild(mk('span', 'sl', 'Ancestors'));
    scopeMinus = btn('st', 'minus', 'Fewer ancestors');
    scopeNum = mk('span', 'sn', '0');
    scopePlus = btn('st', 'plus', 'More ancestors');
    scopeMinus.addEventListener('click', function () {
      if (pick.craft && pick.craft.k > 0) {
        pick.craft.k--;
        applyCraft();
      }
    });
    scopePlus.addEventListener('click', function () {
      if (pick.craft && pick.craft.k < pick.craft.anc.length) {
        pick.craft.k++;
        applyCraft();
      }
    });
    scope.appendChild(scopeMinus);
    scope.appendChild(scopeNum);
    scope.appendChild(scopePlus);
    meta.appendChild(stat);
    meta.appendChild(scope);

    toks = mk('div', 'toks');

    var acts = mk('div', 'acts');
    upBtn = btn('act', 'up', 'Select parent');
    upBtn.disabled = true;
    upBtn.addEventListener('click', goUp);
    downBtn = btn('act', 'down', 'Select child');
    downBtn.disabled = true;
    downBtn.addEventListener('click', goDown);
    prevBtn = mk('button', 'act pv');
    prevBtn.type = 'button';
    prevBtn.disabled = true;
    prevBtn.appendChild(icon('eye'));
    prevBtn.appendChild(document.createTextNode('Preview'));
    prevBtn.addEventListener('click', function () { setPreview(!pick.prev); });
    blockBtn = mk('button', 'blk');
    blockBtn.type = 'button';
    blockBtn.disabled = true;
    blockBtn.appendChild(icon('shield'));
    blockBtn.appendChild(document.createTextNode('Block'));
    blockBtn.addEventListener('click', commit);
    acts.appendChild(upBtn);
    acts.appendChild(downBtn);
    acts.appendChild(prevBtn);
    acts.appendChild(blockBtn);

    near = mk('div', 'near');

    bar.appendChild(grip);
    bar.appendChild(top);
    bar.appendChild(meta);
    bar.appendChild(toks);
    bar.appendChild(acts);
    bar.appendChild(near);
    bindDrag(grip, bar, function () { return posFrac; }, function (f) { posFrac = f; }, POS_KEY);

    pill = btn('pill', 'shield', 'Resume selecting');
    bindDrag(pill, pill, function () { return pillFrac; }, function (f) { pillFrac = f; }, PILL_KEY, function () {
      pick.min = false;
      showPick();
    });

    toastEl = mk('div', 'toast');

    ['keydown', 'keyup', 'keypress'].forEach(function (t) {
      shadow.addEventListener(t, function (e) { e.stopPropagation(); });
    });
    [dock, backdrop, sheet, bar, pill, toastEl].forEach(function (e) { shadow.appendChild(e); });
    document.documentElement.appendChild(host);
    bindPickEvents();
    setInterval(sync, 500);
    window.addEventListener('resize', sync);
    if (window.visualViewport) window.visualViewport.addEventListener('resize', sync);
    sync();
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', buildUi);
  else buildUi();
})();
