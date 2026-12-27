(() => {
  'use strict';

  if (window.top !== window || window.__ftlCodeBlocks) return;
  window.__ftlCodeBlocks = true;

  const LINES = 6;
  const NS = 'http://www.w3.org/2000/svg';
  const FS_D = 'M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5';
  const BACK_D = 'M15 18l-6-6 6-6';
  const MONO = '"JetBrains Mono","Fira Code","Cascadia Code",ui-monospace,SFMono-Regular,Menlo,Consolas,monospace';
  const SANS = 'ui-sans-serif,system-ui,-apple-system,"Segoe UI",Roboto,sans-serif';
  const LANG = (navigator.language || '').toLowerCase();
  const IS_ZH_TW = LANG.startsWith('zh-tw') || LANG.startsWith('zh-hk') || LANG.startsWith('zh-hant');
  const IS_ZH = !IS_ZH_TW && LANG.startsWith('zh');
  const L_BACK = (IS_ZH || IS_ZH_TW) ? '返回' : 'Back';
  const L_FULL = IS_ZH_TW ? '全螢幕' : (IS_ZH ? '全屏' : 'Fullscreen');
  const formatMore = (n) => IS_ZH_TW
    ? ('展開剩餘 ' + n + ' 行')
    : (IS_ZH ? ('展开剩余 ' + n + ' 行') : ('Show ' + n + ' more line' + (n === 1 ? '' : 's')));

  const css = `
:root{
  --ftl-bg:#fff;--ftl-hdr:#f6f7f9;--ftl-border:#e5e7eb;--ftl-gutter-sep:#f1f5f9;
  --ftl-fg:#1f2937;--ftl-muted:#64748b;--ftl-lang:#475569;--ftl-num:#a3aab8;
  --ftl-hover:rgba(15,23,42,.07);--ftl-more-hover:#eef0f4;--ftl-accent:#4f46e5;
  --ftl-scroll:#cbd5e1;--ftl-sel:#c7d2fe;--ftl-sh:0 1px 2px rgba(15,23,42,.05);
  --ftl-kw:#6d28d9;--ftl-fn:#1d4ed8;--ftl-type:#0e7490;--ftl-str:#0f766e;
  --ftl-numc:#b45309;--ftl-attr:#0369a1;--ftl-var:#334155;--ftl-tag:#15803d;
  --ftl-cmt:#64748b;--ftl-add:#15803d;--ftl-add-bg:#dcfce7;--ftl-del:#b91c1c;--ftl-del-bg:#fee2e2
}
html[data-ftl-theme="dark"]{
  --ftl-bg:#16181d;--ftl-hdr:#1e2128;--ftl-border:#2e3340;--ftl-gutter-sep:#242834;
  --ftl-fg:#e6edf3;--ftl-muted:#9aa4b2;--ftl-lang:#cbd5e1;--ftl-num:#647082;
  --ftl-hover:rgba(255,255,255,.09);--ftl-more-hover:#262b36;--ftl-accent:#8ab4f8;
  --ftl-scroll:#3b4252;--ftl-sel:rgba(138,180,248,.28);--ftl-sh:0 1px 3px rgba(0,0,0,.35);
  --ftl-kw:#c084fc;--ftl-fn:#60a5fa;--ftl-type:#38bdf8;--ftl-str:#34d399;
  --ftl-numc:#fbbf24;--ftl-attr:#7dd3fc;--ftl-var:#d1d5db;--ftl-tag:#4ade80;
  --ftl-cmt:#8b949e;--ftl-add:#4ade80;--ftl-add-bg:rgba(34,197,94,.16);--ftl-del:#f87171;--ftl-del-bg:rgba(239,68,68,.16)
}
code-block:not([data-ftl]) .ftl-gutter,
code-block:not([data-ftl]) .ftl-more,
code-block:not([data-ftl]) .ftl-collapse-btn,
code-block:not([data-ftl]) .ftl-x,
code-block[hidden]{display:none!important}
code-block[data-ftl]{--ftl-fs:12.5px;--ftl-lh:20px;--ftl-px:14px;--ftl-py:10px;--ftl-lines:${LINES};--ftl-d:2;--ftl-gw:calc(var(--ftl-d) * 1ch + 24px);--ftl-collapsed-h:calc(var(--ftl-lines) * var(--ftl-lh) + var(--ftl-py) * 2);margin:10px 0!important;width:auto!important;max-width:none!important;transform:none!important}
code-block[data-ftl] .code-block{width:auto!important;max-width:none!important;transform:none!important;background:var(--ftl-bg)!important;border:1px solid var(--ftl-border)!important;border-radius:12px!important;box-shadow:var(--ftl-sh)!important;overflow:hidden!important;color:var(--ftl-fg)!important;padding:0!important;margin:0!important}
code-block[data-ftl] .code-block>*{margin-left:0!important;margin-right:0!important;max-width:none!important;transform:none!important}
code-block[data-ftl] .code-block-decoration{display:flex!important;align-items:center!important;justify-content:space-between!important;flex:0 0 100%!important;align-self:auto!important;box-sizing:border-box!important;width:100%!important;min-height:36px!important;height:auto!important;margin:0!important;padding:2px 6px 2px 14px!important;border-radius:0!important;background:var(--ftl-hdr)!important;border-bottom:1px solid var(--ftl-border)!important;color:var(--ftl-muted)!important;--gem-sys-color--on-surface:var(--ftl-muted);--mat-icon-button-icon-color:var(--ftl-muted)}
code-block[data-ftl] .code-block-decoration>span{display:inline-flex!important;align-items:center!important;font:500 12.5px/1 ${SANS}!important;letter-spacing:0!important;text-transform:none!important;color:var(--ftl-lang)!important}
code-block[data-ftl] .ftl-btns{display:flex!important;align-items:center!important;margin:0!important;padding:0!important}
code-block[data-ftl] .code-block-decoration button,code-block[data-ftl] .code-block-decoration button *{color:var(--ftl-muted)!important}
code-block[data-ftl] .code-block-decoration .mat-mdc-icon-button{border-radius:50%!important;align-self:center!important;margin:0!important;width:32px!important;height:32px!important;padding:4px!important}
code-block[data-ftl] .code-block-decoration .mat-mdc-icon-button:hover,code-block[data-ftl] .ftl-collapse-btn:hover,code-block[data-ftl] .ftl-x:hover{background:var(--ftl-hover)!important}
code-block[data-ftl] .ftl-collapse-btn,code-block[data-ftl] .ftl-x{all:unset;box-sizing:border-box;display:inline-flex;flex:none;align-items:center;justify-content:center;align-self:center;width:32px;height:32px;border-radius:50%;cursor:pointer;color:var(--ftl-muted);-webkit-tap-highlight-color:transparent}
code-block[data-ftl] .ftl-collapse-btn svg,code-block[data-ftl] .ftl-x svg{width:18px;height:18px}
code-block[data-ftl] .ftl-x{display:none}
code-block[data-ftl="short"] .ftl-collapse-btn{display:none!important}
code-block[data-ftl] .formatted-code-block-internal-container,code-block[data-ftl] .animated-opacity,code-block[data-ftl] .ftl-host{position:relative;margin:0!important;padding:0!important;border:0!important;border-radius:0!important;background:var(--ftl-bg)!important;background-image:none!important;overflow:hidden!important}
code-block[data-ftl] .ftl-host{display:flex!important;flex-direction:row!important;flex-wrap:wrap!important;align-items:stretch!important}
code-block[data-ftl] .ftl-host>*:not(.ftl-gutter):not(pre){flex:0 0 100%!important;width:100%!important;max-width:100%!important;align-self:auto!important}
code-block[data-ftl] .ftl-host>.ftl-gutter{flex:0 0 var(--ftl-gw)!important;width:var(--ftl-gw)!important;position:static!important;min-width:0;overflow:hidden!important;box-sizing:border-box;background:var(--ftl-bg)!important;border-right:1px solid var(--ftl-gutter-sep)!important;-webkit-user-select:none;user-select:none;pointer-events:none}
code-block[data-ftl] .ftl-host>.ftl-gutter>div{position:static!important;box-sizing:border-box;padding:var(--ftl-py) 8px var(--ftl-py) 10px;color:var(--ftl-num);font-family:${MONO};font-size:var(--ftl-fs);line-height:var(--ftl-lh);text-align:right;white-space:pre}
code-block[data-ftl] .ftl-host>pre{flex:1 1 0!important;min-width:0!important}
code-block[data-ftl] pre{box-sizing:border-box!important;width:auto!important;max-width:none!important;margin:0!important;padding:var(--ftl-py) 0!important;border:0!important;outline:0!important;box-shadow:none!important;border-radius:0!important;background:var(--ftl-bg)!important;background-image:none!important;overflow-x:auto!important;overflow-y:hidden!important;scrollbar-width:thin;scrollbar-color:var(--ftl-scroll) transparent}
code-block[data-ftl] pre,code-block[data-ftl] pre code,code-block[data-ftl] code.formatted{font-family:${MONO}!important;font-size:var(--ftl-fs)!important;line-height:var(--ftl-lh)!important;color:var(--ftl-fg)!important;background:transparent!important;white-space:pre!important;tab-size:4}
code-block[data-ftl] pre code{display:block!important;box-sizing:border-box!important;width:max-content!important;min-width:100%!important;margin:0!important;padding:0 var(--ftl-px) 0 10px!important;border:0!important;outline:0!important;box-shadow:none!important;overflow:visible!important}
code-block[data-ftl] pre span{background:transparent!important;border:0!important;outline:0!important;box-shadow:none!important;font-size:inherit!important;line-height:inherit!important}
code-block[data-ftl="collapsed"] .ftl-host>.ftl-gutter{max-height:var(--ftl-collapsed-h)!important;overflow:hidden!important}
code-block[data-ftl="collapsed"] pre{max-height:var(--ftl-collapsed-h)!important;padding-bottom:var(--ftl-py)!important;overflow-x:auto!important;overflow-y:hidden!important;scrollbar-width:none}
code-block[data-ftl="collapsed"] pre::-webkit-scrollbar{display:none}
code-block[data-ftl] .ftl-more{position:relative;display:none;flex:0 0 100%!important;width:100%!important;box-sizing:border-box;align-items:center;justify-content:center;gap:6px;padding:8px 12px;border-top:1px solid var(--ftl-border);background:var(--ftl-hdr);color:var(--ftl-muted);font:500 12px/1 ${SANS};cursor:pointer;-webkit-user-select:none;user-select:none;-webkit-tap-highlight-color:transparent}
code-block[data-ftl="collapsed"] .ftl-more{display:flex}
code-block[data-ftl="collapsed"] .ftl-more::before{content:"";position:absolute;left:0;right:0;bottom:100%;height:26px;background:linear-gradient(to bottom,rgba(0,0,0,0),var(--ftl-bg));pointer-events:none;z-index:2}
code-block[data-ftl] .ftl-more:hover{background:var(--ftl-more-hover);color:var(--ftl-accent)}
code-block[data-ftl] .ftl-more svg{width:13px;height:13px}
code-block[data-ftl="full"]{position:fixed!important;inset:0!important;width:100%!important;height:100%!important;max-width:none!important;max-height:none!important;margin:0!important;padding:0!important;border:0!important;background:var(--ftl-bg)!important;overflow:hidden!important;overscroll-behavior:contain;z-index:2147483000}
code-block[data-ftl="full"]::backdrop{background:transparent}
code-block[data-ftl="full"] .code-block{height:100%!important;border:0!important;border-radius:0!important;box-shadow:none!important;overflow-x:hidden!important;overflow-y:auto!important;overscroll-behavior:contain}
code-block[data-ftl="full"] .ftl-host{display:flex!important;flex-wrap:wrap!important}
code-block[data-ftl="full"] .code-block-decoration{position:sticky!important;top:0;z-index:5;justify-content:flex-start!important;padding-left:6px!important}
code-block[data-ftl="full"] .code-block-decoration>span{flex:1 1 auto;min-width:0;margin-left:4px}
code-block[data-ftl="full"] .ftl-collapse-btn{display:none!important}
code-block[data-ftl="full"] .ftl-x{display:inline-flex}
code-block[data-ftl="full"] .ftl-host>.ftl-gutter{max-height:none!important}
code-block[data-ftl="full"] .ftl-host>pre{max-height:none!important;overflow-x:auto!important;overflow-y:hidden!important}
code-block ::selection{background:var(--ftl-sel)}
code-block .hljs-keyword,code-block .hljs-doctag,code-block .hljs-selector-tag,code-block .hljs-template-tag{color:var(--ftl-kw)!important}
code-block .hljs-title,code-block .hljs-title.function_,code-block .hljs-section{color:var(--ftl-fn)!important}
code-block .hljs-title.class_,code-block .hljs-built_in,code-block .hljs-type,code-block .hljs-class .hljs-title{color:var(--ftl-type)!important}
code-block .hljs-string,code-block .hljs-regexp,code-block .hljs-meta .hljs-string,code-block .hljs-template-variable{color:var(--ftl-str)!important}
code-block .hljs-number,code-block .hljs-literal,code-block .hljs-symbol,code-block .hljs-bullet{color:var(--ftl-numc)!important}
code-block .hljs-attr,code-block .hljs-attribute,code-block .hljs-property,code-block .hljs-selector-class,code-block .hljs-selector-id,code-block .hljs-selector-attr,code-block .hljs-selector-pseudo{color:var(--ftl-attr)!important}
code-block .hljs-variable,code-block .hljs-params,code-block .hljs-subst,code-block .hljs-operator,code-block .hljs-punctuation{color:var(--ftl-var)!important}
code-block .hljs-tag,code-block .hljs-name{color:var(--ftl-tag)!important}
code-block .hljs-meta,code-block .hljs-meta .hljs-keyword{color:var(--ftl-cmt)!important}
code-block .hljs-comment,code-block .hljs-quote,code-block .hljs-code,code-block .hljs-formula{color:var(--ftl-cmt)!important;font-style:italic}
code-block .hljs-emphasis{font-style:italic}
code-block .hljs-strong{font-weight:700}
code-block .hljs-addition{color:var(--ftl-add)!important;background:var(--ftl-add-bg)!important}
code-block .hljs-deletion{color:var(--ftl-del)!important;background:var(--ftl-del-bg)!important}
`;

  const whenRoot = (fn) => {
    if (document.documentElement) {
      fn();
      return;
    }
    const o = new MutationObserver(() => {
      if (document.documentElement) {
        o.disconnect();
        fn();
      }
    });
    o.observe(document, { childList: true });
  };

  const isDarkPage = () => {
    const els = [document.body, document.documentElement];
    for (let i = 0; i < els.length; i++) {
      const el = els[i];
      if (!el) continue;
      try {
        const m = getComputedStyle(el).backgroundColor.match(/[\d.]+/g);
        if (m && m.length >= 3 && (m.length < 4 || +m[3] > 0.5)) {
          return 0.299 * +m[0] + 0.587 * +m[1] + 0.114 * +m[2] < 128;
        }
      } catch (_) {}
    }
    return !!(window.matchMedia && matchMedia('(prefers-color-scheme: dark)').matches);
  };

  const syncTheme = () => {
    if (!document.documentElement) return;
    const t = isDarkPage() ? 'dark' : 'light';
    if (document.documentElement.dataset.ftlTheme !== t) {
      document.documentElement.dataset.ftlTheme = t;
    }
  };

  whenRoot(() => {
    syncTheme();
    const st = document.createElement('style');
    st.textContent = css;
    (document.head || document.documentElement).appendChild(st);
  });

  const icon = (d) => {
    const svg = document.createElementNS(NS, 'svg');
    svg.setAttribute('viewBox', '0 0 24 24');
    svg.setAttribute('fill', 'none');
    svg.setAttribute('stroke', 'currentColor');
    svg.setAttribute('stroke-width', '2');
    svg.setAttribute('stroke-linecap', 'round');
    svg.setAttribute('stroke-linejoin', 'round');
    const path = document.createElementNS(NS, 'path');
    path.setAttribute('d', d);
    svg.appendChild(path);
    return svg;
  };

  let fs = null;
  let ph = null;
  let pushed = false;
  let skip = false;

  const openFs = (block) => {
    if (fs) return;
    const h = block.getBoundingClientRect().height;
    ph = document.createElement('div');
    ph.style.cssText = 'height:' + h + 'px;margin:10px 0;pointer-events:none';
    block.before(ph);
    fs = block;
    block.dataset.ftl = 'full';
    if (typeof block.showPopover === 'function') {
      block.setAttribute('popover', 'manual');
      try {
        block.showPopover();
      } catch (_) {}
    }
    let st = {};
    try {
      st = Object.assign({}, history.state);
    } catch (_) {}
    st.ftlFs = 1;
    try {
      history.pushState(st, '');
      pushed = true;
    } catch (_) {}
    const sc = block.querySelector('.code-block');
    if (sc) sc.scrollTop = 0;
  };

  const closeFs = () => {
    const block = fs;
    if (!block) return;
    fs = null;
    if (block.hasAttribute('popover')) {
      try {
        block.hidePopover();
      } catch (_) {}
      block.removeAttribute('popover');
    }
    if (ph) {
      ph.remove();
      ph = null;
    }
    apply(block);
  };

  const exitFs = () => {
    if (!fs) return;
    closeFs();
    if (pushed) {
      pushed = false;
      skip = true;
      history.back();
      setTimeout(() => {
        skip = false;
      }, 700);
    }
  };

  window.addEventListener(
    'popstate',
    (e) => {
      if (skip) {
        skip = false;
        e.stopImmediatePropagation();
        return;
      }
      if (fs) {
        pushed = false;
        closeFs();
        e.stopImmediatePropagation();
      }
    },
    true
  );

  window.addEventListener(
    'keydown',
    (e) => {
      if (fs && e.key === 'Escape') {
        e.stopPropagation();
        exitFs();
      }
    },
    true
  );

  const isCollapsedOrHidden = (block) => {
    if (!block || !block.isConnected) return true;
    if (fs === block) return false;
    if (block.hidden || block.getAttribute('aria-hidden') === 'true') return true;
    let cur = block;
    for (let depth = 0; depth < 8 && cur && cur !== document.body; depth++, cur = cur.parentElement) {
      if (cur.hidden || cur.getAttribute('aria-hidden') === 'true') return true;
      try {
        const cs = getComputedStyle(cur);
        if (cs.display === 'none' || cs.visibility === 'hidden' || parseFloat(cs.opacity || '1') === 0) {
          return true;
        }
        // Collapsed thinking / expansion panel container (height/max-height shrunk to 0)
        if (cur !== block && (cur.matches('model-thoughts,.thoughts-container,.thoughts-content,.thoughts-body,mat-expansion-panel-body,[class*="thought" i]')
            || cs.overflow === 'hidden' || cs.overflowY === 'hidden')) {
          const r = cur.getBoundingClientRect();
          if (r.height < 4 || r.width < 20) return true;
        }
      } catch (_) {}
    }
    const br = block.getBoundingClientRect();
    if (br.width < 20 || br.height < 4) return true;
    return false;
  };

  const clearBlock = (block) => {
    if (block && block.dataset && block.dataset.ftl) {
      delete block.dataset.ftl;
    }
  };

  const apply = (block) => {
    if (isCollapsedOrHidden(block)) {
      clearBlock(block);
      return;
    }
    const head = block.querySelector('.code-block-decoration');
    const pre = block.querySelector('pre');
    if (!head || !pre) {
      clearBlock(block);
      return;
    }
    const text = pre.textContent.replace(/\s+$/, '');
    if (!text) {
      clearBlock(block);
      return;
    }

    const anchor = head.querySelector('.download-button') || head.querySelector('.copy-button');

    if (anchor && anchor.parentNode !== head && !anchor.parentNode.classList.contains('ftl-btns')) {
      anchor.parentNode.classList.add('ftl-btns');
    }

    let x = head.querySelector('.ftl-x');
    if (!x) {
      x = document.createElement('button');
      x.type = 'button';
      x.className = 'ftl-x';
      x.title = L_BACK;
      x.setAttribute('aria-label', L_BACK);
      x.appendChild(icon(BACK_D));
      x.addEventListener('click', (e) => {
        e.preventDefault();
        e.stopPropagation();
        exitFs();
      });
      head.prepend(x);
    }

    let btn = head.querySelector('.ftl-collapse-btn');
    if (!btn) {
      btn = document.createElement('button');
      btn.type = 'button';
      btn.className = 'ftl-collapse-btn';
      btn.title = L_FULL;
      btn.setAttribute('aria-label', L_FULL);
      btn.appendChild(icon(FS_D));
      btn.addEventListener('click', (e) => {
        e.preventDefault();
        e.stopPropagation();
        openFs(block);
      });
    }
    if (anchor) {
      if (btn.nextElementSibling !== anchor) anchor.parentNode.insertBefore(btn, anchor);
    } else if (btn.parentNode !== head) {
      head.appendChild(btn);
    }

    const parent = pre.parentNode;
    if (!parent.classList.contains('ftl-host')) parent.classList.add('ftl-host');

    let gutter = parent.querySelector(':scope > .ftl-gutter');
    if (!gutter) {
      gutter = document.createElement('div');
      gutter.className = 'ftl-gutter';
      gutter.setAttribute('aria-hidden', 'true');
      gutter.appendChild(document.createElement('div'));
    }
    if (gutter.nextSibling !== pre) parent.insertBefore(gutter, pre);

    let more = block.querySelector('.ftl-more');
    if (!more) {
      more = document.createElement('div');
      more.className = 'ftl-more';
      more.setAttribute('role', 'button');
      more.appendChild(document.createElement('span'));
      more.appendChild(icon(FS_D));
      more.addEventListener('click', (e) => {
        e.stopPropagation();
        openFs(block);
      });
    }
    // Always place .ftl-more directly after <pre> (or after .formatted-code-block-internal-container if separate from .code-block-decoration)
    const internal = pre.closest('.formatted-code-block-internal-container');
    const moreAnchor = (internal && !internal.contains(head)) ? internal : pre;
    if (moreAnchor.nextElementSibling !== more) moreAnchor.after(more);

    let lines = 1;
    for (let i = 0; i < text.length; i++) if (text.charCodeAt(i) === 10) lines++;

    const total = Math.max(lines, 1);
    const state = lines <= LINES ? 'short' : fs === block ? 'full' : 'collapsed';
    if (block.dataset.ftl !== state) block.dataset.ftl = state;

    const shownLines = state === 'collapsed' ? Math.min(total, LINES) : total;
    if (gutter.dataset.n !== String(shownLines)) {
      gutter.dataset.n = String(shownLines);
      let nums = '1';
      for (let i = 2; i <= shownLines; i++) nums += '\n' + i;
      gutter.firstChild.textContent = nums;
    }

    const digits = String(Math.max(2, String(shownLines).length));
    if (block.dataset.ftlD !== digits) {
      block.dataset.ftlD = digits;
      block.style.setProperty('--ftl-d', digits);
    }

    const hidden = lines - LINES;
    const label = formatMore(hidden);
    const span = more.firstChild;
    if (hidden > 0 && span.textContent !== label) span.textContent = label;
  };

  let timer = 0;
  let hasBlocks = false;
  const run = () => {
    timer = 0;
    if (fs && !fs.isConnected) {
      fs = null;
      pushed = false;
      if (ph) {
        ph.remove();
        ph = null;
      }
    }
    const blocks = document.querySelectorAll('code-block');
    hasBlocks = blocks.length > 0;
    if (hasBlocks) blocks.forEach(apply);
  };
  const schedule = (delay) => {
    if (timer) return;
    timer = setTimeout(run, delay);
  };
  const onMutations = (mutations) => {
    if (hasBlocks) {
      schedule(120);
      return;
    }
    for (let i = 0; i < mutations.length; i++) {
      const m = mutations[i];
      if (m.type !== 'childList' || !m.addedNodes.length) continue;
      for (let j = 0; j < m.addedNodes.length; j++) {
        const node = m.addedNodes[j];
        if (node.nodeType !== 1) continue;
        if (node.tagName === 'CODE-BLOCK' || (node.querySelector && node.querySelector('code-block'))) {
          hasBlocks = true;
          schedule(60);
          return;
        }
      }
    }
  };

  whenRoot(() => {
    const watchTheme = () => {
      syncTheme();
      setTimeout(syncTheme, 400);
      setTimeout(syncTheme, 1500);
      if (document.body) {
        new MutationObserver(syncTheme).observe(document.body, { attributes: true, attributeFilter: ['class', 'style'] });
      }
      try {
        const mq = window.matchMedia('(prefers-color-scheme: dark)');
        if (mq.addEventListener) mq.addEventListener('change', syncTheme);
      } catch (_) {}
    };
    if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', watchTheme);
    else watchTheme();

    new MutationObserver(onMutations).observe(document.documentElement, {
      childList: true,
      subtree: true,
      characterData: true,
      attributes: true,
      attributeFilter: ['class', 'style', 'hidden', 'aria-expanded', 'aria-hidden']
    });
    // Also re-check shortly after user clicks (e.g., collapsing/expanding Thinking panel with CSS transitions)
    document.addEventListener('click', () => {
      if (hasBlocks) {
        schedule(120);
        setTimeout(run, 420);
      }
    }, true);
    schedule(300);
  });
})();
