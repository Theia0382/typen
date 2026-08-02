/* ============================================================================
 * 브라우저 RV(Rendering Verification) 수치 원장 채록 스니펫
 *
 * 대상 산출물 : Docunote/docs/design-preview/index.html
 * 측정 규약   : 절차서(rv-capture-snippet.js 와 같은 폴더의 rv-capture-procedure.md)
 *               "채록 검증 키"·"판정 규칙" 절 — 측정 축 이원화 + 채록 검증 키 +
 *               RV-1′~10′ 정의
 * 판정 배율   : 등배(100%) 고정 — preview-contract.md:117
 *               ("축소 표시 상태는 브라우저 리샘플링이 개입하므로 시각 판정에
 *                사용하지 않는다 — 판정은 등배(100%) 표시 또는 실기기 스크린샷")
 *
 * 이 스니펫은 **측정만** 한다.
 *   - DOM 변형: 뷰어 툴바 버튼 클릭(테마/배율/그룹/글꼴/밀도 선택기)뿐이다.
 *     노드 추가·제거·재배열·class 직접 조작·style 기입을 하지 않는다.
 *   - 측정 종료 후 초기 상태(Light / 배율 맞춤 / 전체 / fs=100 / ds=280)를 복원한다.
 *   - 외부 네트워크 접근 없음. 유일한 fetch 는 `location.href`(지금 열려 있는 그
 *     문서 자신)이며 file:// 에서는 실패가 정상이다(대체 키로 폴백).
 *
 * 사용법: Firefox DevTools 콘솔에 이 파일 전문을 붙여넣고 Enter.
 *         (최초 1회는 콘솔에 `allow pasting` 을 먼저 입력해야 붙여넣기가 허용된다)
 * ==========================================================================*/

(async function DocunoteRvCapture() {
  'use strict';

  // ---------------------------------------------------------------- 상수 --
  const SCHEMA_VERSION = 'dn-rv-ledger/1';
  // 채록 세대 식별자 — 이 스니펫으로 원장을 새로 채록할 때마다 사람이 순번을 올린다.
  // 원장 JSON 의 `issue`/`ac`/`decision` 3필드(이슈 좌표)를 대체하는 자기완결 필드다.
  const LEDGER_GENERATION = '1';
  // 측정 축 정의(아래 axes 블록) 버전 — 판정 임계·측정 원천이 바뀌면 사람이 올린다.
  const AXES_VERSION = '1';
  const FS_TOKENS = ['80', '90', '100', '108', '115', '130', '150', '170', '200'];
  const DS_TOKENS = ['240', '280', '320', '360', '420'];
  // Dark 스테이지는 Light 와 동일 마크업·동일 기하다(색만 다름). 따라서 Dark 는
  // RV-9′ tint 축(테마 의존)과 대표 content-fit 확인만 축소 채록한다 —
  // 축소 사실과 잔여를 JSON scopeNotes 에 명시한다(축소 시 미충족 잔여 명시 규약).
  const DARK_CELLS = FS_TOKENS.map((f) => ['280', f])
    .concat([['420', '170'], ['420', '200']]);

  const EPS = 0.05;          // px — 부동소수 잡음 가드
  const VIOLATION_CAP = 60;  // 조합당 위반 상세 상한

  // content-fit(RV-1′) · 잉크 적합(RV-8′) 측정 대상 — 텍스트를 싣는 실 표면
  const FIT_CLASSES = [
    'chrome-label', 'chrome-value', 'chrome-sublabel', 'chrome-segmented',
    'chrome-segment', 'chrome-tab', 'chrome-outlined-btn', 'chrome-textfield',
    'chrome-dropdown', 'chrome-shape-btn', 'chrome-menu-item', 'chrome-card-meta',
    'chrome-thumb-page', 'chrome-snackbar', 'chrome-dialog-title', 'chrome-dialog-text',
    'chrome-dialog-field', 'chrome-textbutton', 'chrome-badge', 'chrome-canvas',
    'chrome-fab', 'chrome-swatch', 'chrome-icon-btn', 'chrome-empty-icon'
  ];
  // 형제 행 교차(RV-2′) 측정 대상 — 컨테이너(패널/카드/다이얼로그)와
  // 설계상 겹치는 장식(slider track/fill/tick, switch thumb, card-thumb, scrim)은 제외.
  // 행 대표로 slider-thumb(그 행의 최대 세로 범위) 과 switch-track 을 편입한다.
  const OVERLAP_CLASSES = [
    'chrome-label', 'chrome-value', 'chrome-sublabel', 'chrome-segmented',
    'chrome-tab', 'chrome-outlined-btn', 'chrome-textfield', 'chrome-dropdown',
    'chrome-shape-btn', 'chrome-menu-item', 'chrome-card-meta', 'chrome-thumb-page',
    'chrome-snackbar', 'chrome-badge', 'chrome-fab', 'chrome-swatch',
    'chrome-divider', 'chrome-slider-thumb', 'chrome-switch-track',
    'chrome-empty-icon', 'chrome-icon-btn'
  ];

  // ------------------------------------------------------------ 유틸리티 --
  const r3 = (n) => Math.round(n * 1000) / 1000;
  const nowIso = () => new Date().toISOString();
  const sleep = (ms) => new Promise((res) => setTimeout(res, ms));
  const raf = () => new Promise((res) => requestAnimationFrame(() => res()));
  async function settle() { await raf(); await raf(); await sleep(24); }

  async function sha256hex(str) {
    try {
      const buf = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(str));
      return Array.from(new Uint8Array(buf)).map((b) => b.toString(16).padStart(2, '0')).join('');
    } catch (e) { return 'unavailable:' + (e && e.message); }
  }

  function parseColor(s) {
    if (!s) return null;
    const t = String(s).trim();
    if (t[0] === '#') {
      const h = t.slice(1);
      const ex = h.length === 3 ? h.split('').map((c) => c + c).join('') : h;
      if (ex.length < 6) return null;
      return [parseInt(ex.slice(0, 2), 16), parseInt(ex.slice(2, 4), 16), parseInt(ex.slice(4, 6), 16)];
    }
    const nums = t.match(/-?\d*\.?\d+/g);
    if (!nums || nums.length < 3) return null;
    return [Math.round(+nums[0]), Math.round(+nums[1]), Math.round(+nums[2])];
  }
  const sameColor = (a, b) => {
    const x = parseColor(a), y = parseColor(b);
    return !!(x && y && x[0] === y[0] && x[1] === y[1] && x[2] === y[2]);
  };

  const isVisible = (el) => {
    const cs = getComputedStyle(el);
    return cs.display !== 'none' && cs.visibility !== 'hidden';
  };
  const hasClass = (el, list) => {
    for (let i = 0; i < list.length; i++) if (el.classList.contains(list[i])) return true;
    return false;
  };
  // 기하 구속 여부 — 인라인 height 가 있는 요소만 content-fit 이 실판정이다.
  // height:auto 요소의 scrollHeight<=clientHeight 는 항진이므로 별도 계상한다.
  const heightModeOf = (el) => (el.style && el.style.height ? 'fixed' : 'auto');

  function textNodesOf(el) {
    const out = [];
    const w = document.createTreeWalker(el, NodeFilter.SHOW_TEXT, null);
    let n;
    while ((n = w.nextNode())) {
      if (!n.nodeValue || !n.nodeValue.trim()) continue;
      const p = n.parentElement;
      if (!p || p.closest('svg')) continue;   // svg 내부 텍스트는 잉크 축에서 제외
      out.push(n);
    }
    return out;
  }

  // RV-8′ — 텍스트 노드 Range.getClientRects() 의 합 높이 / 합집합 높이
  function inkOf(el) {
    const nodes = textNodesOf(el);
    if (!nodes.length) return null;
    let top = Infinity, bottom = -Infinity, sum = 0, count = 0;
    const seen = new Set();
    for (const n of nodes) {
      const range = document.createRange();
      range.selectNodeContents(n);
      const rects = range.getClientRects();
      for (let i = 0; i < rects.length; i++) {
        const r = rects[i];
        if (r.width === 0 && r.height === 0) continue;
        const key = r3(r.left) + '|' + r3(r.top) + '|' + r3(r.width) + '|' + r3(r.height);
        if (seen.has(key)) continue;
        seen.add(key);
        top = Math.min(top, r.top);
        bottom = Math.max(bottom, r.bottom);
        sum += r.height;
        count++;
      }
      range.detach && range.detach();
    }
    if (!count) return null;
    return { top, bottom, unionH: bottom - top, sumH: sum, rectCount: count };
  }

  function overlapOf(a, b) {
    const ow = Math.min(a.right, b.right) - Math.max(a.left, b.left);
    const oh = Math.min(a.bottom, b.bottom) - Math.max(a.top, b.top);
    return { w: ow, h: oh, hit: ow > EPS && oh > EPS };
  }

  const idOf = (el, parent) => {
    const ord = parent ? Array.prototype.indexOf.call(parent.children, el) : -1;
    const cls = (el.getAttribute('class') || '').replace(/\s+/g, '.');
    const txt = (el.textContent || '').trim().replace(/\s+/g, ' ').slice(0, 24);
    return { cls, ord, text: txt };
  };

  // ------------------------------------------------------------ preflight --
  const need = (sel) => {
    const el = document.querySelector(sel);
    if (!el) throw new Error('[RV] 필수 컨트롤 없음: ' + sel + ' — 대상 산출물이 아니거나 페이지 로드가 끝나지 않았습니다.');
    return el;
  };

  const ctl = {
    themeLight: need('#viewer-theme-light'),
    themeDark: need('#viewer-theme-dark'),
    zoom100: need('#viewer-zoom-100'),
    zoomFit: need('#viewer-zoom-fit'),
    groupAll: need('#viewer-group-all'),
    fs: {}, ds: {}
  };
  FS_TOKENS.forEach((f) => { ctl.fs[f] = need('#viewer-fs-' + f); });
  DS_TOKENS.forEach((d) => { ctl.ds[d] = need('#viewer-ds-' + d); });
  const chromeRoot = need('.viewer-chrome');
  const geoScript = need('#geometry-engine');
  const viewerScript = need('#viewer-script');
  const styleEl = need('style');

  const initial = {
    bodyClass: document.body.className,
    activeButtons: Array.from(document.querySelectorAll('.viewer-btn--active')).map((b) => b.id)
  };

  // RV-5′ — fail-loud 축: 채록 구간 동안 오류를 계수한다(콘솔은 그대로 통과시킨다)
  const errLog = { onerror: [], rejection: [], consoleError: [] };
  const origOnError = window.onerror;
  const origConsoleError = console.error;
  const onRejection = (ev) => errLog.rejection.push(String(ev && ev.reason));
  window.onerror = function (msg, src, line, col) {
    errLog.onerror.push(String(msg) + ' @' + src + ':' + line + ':' + col);
    if (typeof origOnError === 'function') return origOnError.apply(this, arguments);
    return false;
  };
  window.addEventListener('unhandledrejection', onRejection);
  console.error = function () {
    try { errLog.consoleError.push(Array.prototype.map.call(arguments, String).join(' ')); } catch (e) { /* noop */ }
    return origConsoleError.apply(console, arguments);
  };
  const restoreHooks = () => {
    window.onerror = origOnError;
    console.error = origConsoleError;
    window.removeEventListener('unhandledrejection', onRejection);
  };

  // --------------------------------------------------------- 검증 키 산출 --
  async function buildKeys() {
    const geoText = geoScript.textContent;
    const viewerText = viewerScript.textContent;
    const styleText = styleEl.textContent;
    let fileSha = null, fileShaSource = null, fileBytes = null;
    try {
      const res = await fetch(location.href, { cache: 'no-store' }); // 같은 문서 자신 — 외부 호스트 접근 아님
      const buf = await res.arrayBuffer();
      fileBytes = buf.byteLength;
      const d = await crypto.subtle.digest('SHA-256', buf);
      fileSha = Array.from(new Uint8Array(d)).map((b) => b.toString(16).padStart(2, '0')).join('');
      fileShaSource = 'fetch(location.href) 원바이트';
    } catch (e) {
      fileSha = null;
      fileShaSource = 'fetch 불가(file:// CORS 등) — 블록 해시로 대체 판정: ' + (e && e.message);
    }
    return {
      // ① 산출물 동일성 — 파일 SHA(가능 시) + 블록 텍스트 SHA(항상 가능, 바이트 동일)
      indexHtmlSha256: fileSha,
      indexHtmlBytes: fileBytes,
      indexHtmlShaSource: fileShaSource,
      geometryEngineSha256: await sha256hex(geoText),
      geometryEngineLen: geoText.length,
      viewerScriptSha256: await sha256hex(viewerText),
      viewerScriptLen: viewerText.length,
      styleSha256: await sha256hex(styleText),
      styleLen: styleText.length,
      stageCount: document.querySelectorAll('section.stage').length,
      chromeStageCount: chromeRoot.querySelectorAll('section.stage').length,
      // ④⑤⑥ 환경
      devicePixelRatio: window.devicePixelRatio,
      userAgent: navigator.userAgent,
      innerWidth: window.innerWidth,
      innerHeight: window.innerHeight,
      capturedAt: nowIso(),
      capturedAtLocal: new Date().toString(),
      fontsReady: false
    };
  }

  // ------------------------------------------------------- 표시 상태 조작 --
  async function setState(theme, ds, fs) {
    if (theme === 'light') ctl.themeLight.click(); else ctl.themeDark.click();
    ctl.groupAll.click();
    ctl.zoom100.click();               // 등배 고정 — preview-contract.md:117
    ctl.ds[ds].click();
    ctl.fs[fs].click();
    await settle();
  }

  // ------------------------------------------- RV-3′ verbatim 서명 스냅샷 --
  // 인라인 top/height/line-height + 텍스트 — 기하 엔진이 재기입하는 전 표면.
  // (중첩 segmented 셀 = kids 포함: 전 후손을 순회하므로 자연 포함)
  function signature() {
    const parts = [];
    const stages = chromeRoot.querySelectorAll('section.stage');
    for (let s = 0; s < stages.length; s++) {
      const all = stages[s].querySelectorAll('*');
      for (let i = 0; i < all.length; i++) {
        const el = all[i];
        parts.push(s + ':' + i + ':' + el.tagName + ':' + (el.getAttribute('class') || '') +
          '|t=' + (el.style.top || '') + '|h=' + (el.style.height || '') +
          '|lh=' + (el.style.lineHeight || '') + '|c=' + el.childElementCount +
          '|x=' + (el.childElementCount === 0 ? (el.textContent || '').trim() : ''));
      }
    }
    return parts;
  }
  function diffSignature(a, b) {
    const out = { equal: a.length === b.length, lenA: a.length, lenB: b.length, mismatches: [] };
    const n = Math.min(a.length, b.length);
    for (let i = 0; i < n; i++) {
      if (a[i] !== b[i]) {
        out.equal = false;
        if (out.mismatches.length < 10) out.mismatches.push({ idx: i, before: a[i], after: b[i] });
      }
    }
    out.mismatchCount = out.mismatches.length;
    return out;
  }

  // 행 원장(verbatim 수치)을 전량 채록할 조합 — 확인 셀(DRAW fs=1.7/2.0) + 밀도
  // 대표 확장 셀(fs=1.3/1.5) + 기준점(fs=1.0). 전 조합에 대해 채록하면 JSON 이
  // 수 MB 로 불어나므로 이 5셀에 한정한다(잔여 조합은 집계 + 위반 상세로 판정).
  const LEDGER_FS = ['100', '130', '150', '170', '200'];
  const LEDGER_DS = '280';

  // ------------------------------------------------------------- 측정 본체 --
  function measureStage(stage, opts) {
    opts = opts || {};
    const sRect = stage.getBoundingClientRect();
    const rel = (r) => ({
      x: r3(r.left - sRect.left), y: r3(r.top - sRect.top),
      w: r3(r.width), h: r3(r.height),
      right: r3(r.right - sRect.left), bottom: r3(r.bottom - sRect.top)
    });

    const badgeEl = stage.querySelector('.chrome-badge');
    const badgeText = badgeEl && badgeEl.childNodes[0] ? String(badgeEl.childNodes[0].nodeValue).trim() : '(no-badge)';
    const cls = stage.getAttribute('class') || '';
    const dsMark = (cls.match(/stage--ds-(\d+)/) || [null, null])[1];
    const theme = cls.indexOf('stage--dark') >= 0 ? 'dark' : 'light';
    const stageId = badgeText + ' | ' + theme;

    // --- 요소 수집(쓰기 없음 → 레이아웃 스래시 없음) ---
    const fitEls = [], ovEls = [];
    const walk = stage.querySelectorAll('*');
    for (let i = 0; i < walk.length; i++) {
      const el = walk[i];
      if (el.tagName === 'SVG' || el.tagName === 'PATH' || el.namespaceURI === 'http://www.w3.org/2000/svg') continue;
      if (hasClass(el, FIT_CLASSES)) fitEls.push(el);
      if (hasClass(el, OVERLAP_CLASSES)) ovEls.push(el);
    }

    // --- RV-1′ content-fit + RV-8′ 잉크 적합 ---
    // 잉크 측정(Range)은 비싸므로 기하 구속(height 인라인) 요소로만 한정한다 —
    // height:auto 요소는 잉크가 박스를 넘길 수 없어 RV-8′ 판정이 항진이다.
    const rectCache = new Map();
    const rectOf = (el) => {
      let r = rectCache.get(el);
      if (!r) { r = el.getBoundingClientRect(); rectCache.set(el, r); }
      return r;
    };
    const rv1 = {
      constrainedChecked: 0, autoSkipped: 0, violations: 0, structural: 0,
      worst: 0, list: [], structuralList: [], byClass: {}
    };
    const rv8 = { checked: 0, violations: 0, worst: 0, list: [], byClass: {} };
    const bump = (map, cls) => { map[cls] = (map[cls] || 0) + 1; };
    for (const el of fitEls) {
      const hm = heightModeOf(el);
      if (hm !== 'fixed') { rv1.autoSkipped++; continue; }
      const cs = getComputedStyle(el);
      const bt = parseFloat(cs.borderTopWidth) || 0, bb = parseFloat(cs.borderBottomWidth) || 0;
      const pt = parseFloat(cs.paddingTop) || 0, pb = parseFloat(cs.paddingBottom) || 0;
      const r = rectOf(el);
      const contentH = r.height - bt - bb - pt - pb;    // float 정밀 콘텐츠 박스 높이
      const ink = inkOf(el);
      const key = el.classList[0] || el.tagName.toLowerCase();

      // RV-1′ — scrollHeight <= clientHeight (브라우저 정수 반올림 축)
      const ch = el.clientHeight, sh = el.scrollHeight;
      rv1.constrainedChecked++;
      const over = sh - ch;
      if (over > rv1.worst) rv1.worst = over;
      if (over >= 1) {
        // 텍스트 잉크가 콘텐츠 박스 안에 전부 들어 있는데도 scrollHeight 가 큰 경우는
        // 절대 배치 자식 박스(예: segmented 컨테이너의 셀이 border-box 높이를 그대로
        // 쓰는 emit 특성)에 기인한 구조적 초과다 — 텍스트 클리핑 위반과 분리 계상한다.
        const inkInside = !ink ||
          (ink.top >= r.top + bt + pt - EPS && ink.bottom <= r.bottom - bb - pb + EPS);
        const rec = Object.assign(idOf(el, el.parentElement), {
          clientH: ch, scrollH: sh, overflowPx: over, rect: rel(r),
          borderTopPx: r3(bt), borderBottomPx: r3(bb),
          paddingTopPx: r3(pt), paddingBottomPx: r3(pb),
          contentBoxHpx: r3(contentH),
          inkUnionH: ink ? r3(ink.unionH) : null,
          inkTopInBox: ink ? r3(ink.top - r.top) : null,
          inkBottomInBox: ink ? r3(ink.bottom - r.top) : null,
          hasElementChildren: el.childElementCount > 0
        });
        if (inkInside && el.childElementCount > 0) {
          rv1.structural++;
          rec.classifiedAs = 'structural(child-box overflow, text ink inside content box)';
          if (rv1.structuralList.length < 12) rv1.structuralList.push(rec);
        } else {
          rv1.violations++;
          rec.classifiedAs = 'violation(text ink outside content box)';
          bump(rv1.byClass, key);
          if (rv1.list.length < VIOLATION_CAP) rv1.list.push(rec);
        }
      }

      // RV-8′ — 텍스트 노드 Range.getClientRects() 합 높이 <= 박스 높이 (float 정밀 축)
      if (!ink) continue;
      rv8.checked++;
      const overSum = ink.sumH - contentH;
      const overUnion = ink.unionH - contentH;
      const overMax = Math.max(overSum, overUnion);
      if (overMax > rv8.worst) rv8.worst = overMax;
      if (overMax > EPS) {
        rv8.violations++;
        bump(rv8.byClass, key);
        if (rv8.list.length < VIOLATION_CAP) {
          rv8.list.push(Object.assign(idOf(el, el.parentElement), {
            borderBoxHpx: r3(r.height), contentBoxHpx: r3(contentH),
            inkSumH: r3(ink.sumH), inkUnionH: r3(ink.unionH),
            rectCount: ink.rectCount, overflowSumPx: r3(overSum), overflowUnionPx: r3(overUnion)
          }));
        }
      }
    }

    // --- RV-2′ 형제 행 rect 교차 (부모가 같은 요소 = 형제) ---
    const rv2 = {
      pairsChecked: 0, boxOverlaps: 0, inkOverlaps: 0, stackedByDesign: 0,
      worstBoxAreaPx2: 0, list: [], designList: []
    };
    const groups = new Map();
    const inkCache = new Map();
    const inkLazy = (el) => {
      if (!inkCache.has(el)) inkCache.set(el, inkOf(el));
      return inkCache.get(el);
    };
    for (const el of ovEls) {
      const p = el.parentElement;
      if (!groups.has(p)) groups.set(p, []);
      groups.get(p).push(el);
      rectOf(el);
    }
    for (const [parent, sibs] of groups) {
      for (let i = 0; i < sibs.length; i++) {
        for (let j = i + 1; j < sibs.length; j++) {
          const a = sibs[i], b = sibs[j];
          const ra = rectOf(a), rb = rectOf(b);
          if (ra.width <= 0 || ra.height <= 0 || rb.width <= 0 || rb.height <= 0) continue;
          rv2.pairsChecked++;
          const ov = overlapOf(ra, rb);
          if (!ov.hit) continue;
          // 설계상 동일 밴드 스택: 같은 top·같은 height 의 card-meta 좌/우 정렬 쌍
          const designed = a.classList.contains('chrome-card-meta') &&
            b.classList.contains('chrome-card-meta') &&
            Math.abs(ra.top - rb.top) < 0.01 && Math.abs(ra.height - rb.height) < 0.01;
          const entry = {
            a: idOf(a, parent), b: idOf(b, parent),
            aRect: rel(ra), bRect: rel(rb),
            overlapW: r3(ov.w), overlapH: r3(ov.h), overlapAreaPx2: r3(ov.w * ov.h)
          };
          const ia = inkLazy(a), ib = inkLazy(b);
          if (ia && ib) {
            const iov = overlapOf(
              { left: 0, right: 1, top: ia.top, bottom: ia.bottom },
              { left: 0, right: 1, top: ib.top, bottom: ib.bottom }
            );
            // 잉크 축은 세로 침범만 본다(가로는 박스 교차로 이미 확정)
            entry.inkOverlapH = r3(Math.max(0, iov.h));
            if (iov.h > EPS) { entry.inkHit = true; }
          }
          if (designed) {
            rv2.stackedByDesign++;
            if (rv2.designList.length < 12) rv2.designList.push(entry);
          } else {
            rv2.boxOverlaps++;
            if (entry.inkHit) rv2.inkOverlaps++;
            if (entry.overlapAreaPx2 > rv2.worstBoxAreaPx2) rv2.worstBoxAreaPx2 = entry.overlapAreaPx2;
            if (rv2.list.length < VIOLATION_CAP) rv2.list.push(entry);
          }
        }
      }
    }

    // --- RV-9′ 전용 3축 (빈 상태 아이콘) ---
    const rv9 = [];
    stage.querySelectorAll('.chrome-empty-icon').forEach((box) => {
      const svg = box.querySelector('svg');
      const path = box.querySelector('path');
      const bRect = box.getBoundingClientRect();
      const sRect2 = svg ? svg.getBoundingClientRect() : null;
      const pRect = path ? path.getBoundingClientRect() : null;
      const tokenRaw = getComputedStyle(box).getPropertyValue('--md-sys-color-on-surface-variant').trim();
      const boxColor = getComputedStyle(box).color;
      const svgFill = svg ? getComputedStyle(svg).fill : null;
      const d = sRect2 ? {
        left: r3(sRect2.left - bRect.left), top: r3(sRect2.top - bRect.top),
        right: r3(sRect2.right - bRect.right), bottom: r3(sRect2.bottom - bRect.bottom)
      } : null;
      rv9.push({
        // (a) svg 실 렌더 rect == 부모 박스 rect
        boxRect: rel(bRect),
        svgRect: sRect2 ? rel(sRect2) : null,
        svgVsBoxDelta: d,
        svgMatchesBox: !!(d && Math.abs(d.left) <= EPS && Math.abs(d.top) <= EPS &&
          Math.abs(d.right) <= EPS && Math.abs(d.bottom) <= EPS),
        // 보조: 실 잉크(path)가 박스를 벗어나지 않는가 (잘림 직접 관측)
        pathInkRect: pRect ? rel(pRect) : null,
        pathInkWithinBox: !!(pRect && pRect.left >= bRect.left - EPS && pRect.top >= bRect.top - EPS &&
          pRect.right <= bRect.right + EPS && pRect.bottom <= bRect.bottom + EPS),
        // (b) computed color == --md-sys-color-on-surface-variant 해상값
        tokenOnSurfaceVariant: tokenRaw,
        computedColor: boxColor,
        computedSvgFill: svgFill,
        colorMatchesToken: sameColor(boxColor, tokenRaw),
        fillMatchesToken: svgFill ? sameColor(svgFill, tokenRaw) : null,
        // (c) 부모 scrollHeight <= clientHeight
        parentClientH: box.clientHeight,
        parentScrollH: box.scrollHeight,
        parentFits: box.scrollHeight <= box.clientHeight
      });
    });

    // --- RV-4′ Library 빈 상태 3행 ---
    let rv4 = null;
    if (badgeText.indexOf('Library 빈 상태') === 0) {
      const icon = stage.querySelector('.chrome-empty-icon');
      const title = stage.querySelector('.chrome-value');
      const sub = stage.querySelector('.chrome-sublabel');
      if (icon && title && sub) {
        const ri = rel(icon.getBoundingClientRect());
        const rt = rel(title.getBoundingClientRect());
        const rs = rel(sub.getBoundingClientRect());
        rv4 = {
          icon: ri, title: rt, subtitle: rs,
          gapIconTitle: r3(rt.y - ri.bottom),
          gapTitleSub: r3(rs.y - rt.bottom),
          ordered: ri.bottom <= rt.y + EPS && rt.bottom <= rs.y + EPS,
          titleFits: title.scrollHeight <= title.clientHeight,
          subFits: sub.scrollHeight <= sub.clientHeight,
          centersAligned: Math.abs((rt.x + rt.w / 2) - (rs.x + rs.w / 2)) <= EPS
        };
      }
    }

    // --- RV-6′ switchRow track/thumb 재센터링 ---
    const rv6 = [];
    stage.querySelectorAll('.chrome-switch-track').forEach((track) => {
      let thumb = track.nextElementSibling;
      while (thumb && !thumb.classList.contains('chrome-switch-thumb')) thumb = thumb.nextElementSibling;
      if (!thumb) return;
      const rt = track.getBoundingClientRect(), rh = thumb.getBoundingClientRect();
      // 같은 행의 title/subtitle 을 DOM 역순 탐색으로 결속(emit 순서: value, sublabel, track, thumb)
      let sub = null, val = null, cur = track.previousElementSibling;
      while (cur && (!sub || !val)) {
        if (!sub && cur.classList.contains('chrome-sublabel')) sub = cur;
        else if (sub && !val && cur.classList.contains('chrome-value')) val = cur;
        cur = cur.previousElementSibling;
      }
      const rowTop = val ? val.getBoundingClientRect().top : rt.top;
      const rowBottom = sub ? sub.getBoundingClientRect().bottom : rt.bottom;
      rv6.push({
        trackRect: rel(rt), thumbRect: rel(rh),
        thumbCenterDy: r3((rh.top + rh.bottom) / 2 - (rt.top + rt.bottom) / 2),
        thumbInsetTop: r3(rh.top - rt.top),
        thumbInsetBottom: r3(rt.bottom - rh.bottom),
        thumbWithinTrack: rh.top >= rt.top - EPS && rh.bottom <= rt.bottom + EPS,
        rowTitle: val ? idOf(val, val.parentElement).text : null,
        rowTop: r3(rowTop - sRect.top), rowBottom: r3(rowBottom - sRect.top),
        trackCenterVsRowCenter: r3((rt.top + rt.bottom) / 2 - (rowTop + rowBottom) / 2)
      });
    });

    // --- RV-7′ / U-16 초과 badge 부기 span ---
    const badgeSpans = [];
    stage.querySelectorAll('.chrome-badge-fs').forEach((sp) => {
      if (!isVisible(sp)) return;
      badgeSpans.push({
        cls: sp.getAttribute('class'),
        text: (sp.textContent || '').trim().replace(/\s+/g, ' ')
      });
    });

    // --- 확인 셀: .chrome-thumb-page (title-large 소비처) ---
    const thumbPages = [];
    stage.querySelectorAll('.chrome-thumb-page').forEach((el) => {
      const ink = inkOf(el);
      const r = el.getBoundingClientRect();
      thumbPages.push({
        text: (el.textContent || '').trim(), rect: rel(r),
        clientH: el.clientHeight, scrollH: el.scrollHeight,
        fits: el.scrollHeight <= el.clientHeight,
        inkSumH: ink ? r3(ink.sumH) : null, inkUnionH: ink ? r3(ink.unionH) : null,
        inkFits: ink ? (ink.sumH <= r.height + EPS && ink.unionH <= r.height + EPS) : null
      });
    });

    // --- 확인 셀: segmented 전 셀 균일 성장 · clip 소멸 (RV-8′ 축) ---
    const segmenteds = [];
    stage.querySelectorAll('.chrome-segmented').forEach((cont) => {
      const cr = cont.getBoundingClientRect();
      const cells = [];
      Array.prototype.forEach.call(cont.children, (cell) => {
        if (!cell.classList || !cell.classList.contains('chrome-segment')) return;
        const r = cell.getBoundingClientRect();
        const ink = inkOf(cell);
        cells.push({
          text: (cell.textContent || '').trim().replace(/\s+/g, ' '),
          rect: rel(r), clientH: cell.clientHeight, scrollH: cell.scrollHeight,
          fits: cell.scrollHeight <= cell.clientHeight,
          inkSumH: ink ? r3(ink.sumH) : null, inkUnionH: ink ? r3(ink.unionH) : null,
          inkFits: ink ? (ink.sumH <= r.height + EPS) : null
        });
      });
      const hs = cells.map((c) => c.rect.h);
      segmenteds.push({
        containerRect: rel(cr), cellCount: cells.length,
        uniformHeight: hs.length > 0 && (Math.max.apply(null, hs) - Math.min.apply(null, hs)) <= EPS,
        maxCellH: hs.length ? r3(Math.max.apply(null, hs)) : null,
        minCellH: hs.length ? r3(Math.min.apply(null, hs)) : null,
        cellsFillContainer: cells.every((c) => Math.abs(c.rect.h - cr.height) <= 2 * EPS + 4),
        cells: cells
      });
    });

    // --- 확인 셀: 탭 밴드 ---
    const tabs = [];
    stage.querySelectorAll('.chrome-tab').forEach((el) => {
      tabs.push({
        text: (el.textContent || '').trim(), rect: rel(el.getBoundingClientRect()),
        clientH: el.clientHeight, scrollH: el.scrollHeight,
        fits: el.scrollHeight <= el.clientHeight
      });
    });

    // --- M-9 / F-4 지원: 도형 격자 가로 배열 + DOM 행 수 ---
    let shapeGrid = null;
    const shapeBtns = stage.querySelectorAll('.chrome-shape-btn');
    if (shapeBtns.length) {
      const label = stage.querySelector('.chrome-toolbar .chrome-label');
      const band = label ? rel(label.getBoundingClientRect()) : null;
      const panel = stage.querySelector('.chrome-toolbar');
      const panelRect = panel ? rel(panel.getBoundingClientRect()) : null;
      const rows = new Map();
      shapeBtns.forEach((b) => {
        const r = rel(b.getBoundingClientRect());
        const key = Math.round(r.y * 10) / 10;
        if (!rows.has(key)) rows.set(key, []);
        rows.get(key).push(r);
      });
      const rowList = Array.from(rows.entries()).sort((a, b) => a[0] - b[0]).map(([top, cells]) => {
        cells.sort((a, b) => a.x - b.x);
        const gaps = [];
        for (let i = 1; i < cells.length; i++) gaps.push(r3(cells[i].x - cells[i - 1].right));
        return {
          top: top, cellCount: cells.length, cells: cells, gaps: gaps,
          rowRight: r3(Math.max.apply(null, cells.map((c) => c.right))),
          minGap: gaps.length ? r3(Math.min.apply(null, gaps)) : null
        };
      });
      shapeGrid = {
        domRowCount: rowList.length, cellCount: shapeBtns.length,
        contentBand: band, panelRect: panelRect,
        rows: rowList,
        overflowRightPx: band ? r3(Math.max.apply(null, rowList.map((r) => r.rowRight)) - band.right) : null,
        anyRowOverflowsBand: band ? rowList.some((r) => r.rowRight > band.right + EPS) : null,
        anyNegativeGap: rowList.some((r) => r.minGap !== null && r.minGap < -EPS)
      };
    }

    // --- 행 원장 (확인 셀 조합 한정 — verbatim 수치) ---
    let rowLedger = null;
    if (opts.rowLedger) {
      const host = stage.querySelector('.chrome-toolbar') || stage;
      rowLedger = { host: host === stage ? 'section.stage' : '.chrome-toolbar', rows: [] };
      Array.prototype.forEach.call(host.children, (el, ord) => {
        if (!el.getAttribute) return;
        const r = el.getBoundingClientRect();
        rowLedger.rows.push({
          ord: ord,
          cls: (el.getAttribute('class') || '').replace(/\s+/g, '.'),
          text: (el.textContent || '').trim().replace(/\s+/g, ' ').slice(0, 24),
          inlineTop: el.style.top || '', inlineHeight: el.style.height || '',
          inlineLineHeight: el.style.lineHeight || '',
          y: r3(r.top - sRect.top), h: r3(r.height), bottom: r3(r.bottom - sRect.top),
          x: r3(r.left - sRect.left), w: r3(r.width),
          clientH: el.clientHeight, scrollH: el.scrollHeight
        });
      });
    }

    return {
      stageId, badgeText, theme, dsMark,
      stageClass: cls,
      stageRect: { w: r3(sRect.width), h: r3(sRect.height) },
      rv1, rv2, rv8, rv9,
      rv4, rv6, badgeSpans,
      cells: { thumbPages, segmenteds, tabs, shapeGrid },
      rowLedger
    };
  }

  function engineProbe() {
    const probe = chromeRoot.querySelector('.chrome-toolbar .chrome-label');
    return probe ? (probe.style.top || '') : '(no-probe)';
  }

  function measureCombo(theme, ds, fs) {
    const ledger = (theme === 'light' && ds === LEDGER_DS && LEDGER_FS.indexOf(fs) >= 0);
    const stages = [];
    const all = chromeRoot.querySelectorAll('section.stage');
    for (let i = 0; i < all.length; i++) {
      if (!isVisible(all[i])) continue;
      stages.push(measureStage(all[i], { rowLedger: ledger }));
    }
    const agg = {
      visibleStages: stages.length,
      rv1Constrained: 0, rv1Auto: 0, rv1Violations: 0, rv1Structural: 0, rv1Worst: 0, rv1ByClass: {},
      rv2Pairs: 0, rv2BoxOverlaps: 0, rv2InkOverlaps: 0, rv2Designed: 0, rv2WorstArea: 0,
      rv8Checked: 0, rv8Violations: 0, rv8Worst: 0, rv8ByClass: {},
      rv9Icons: 0, rv9AllAxesPass: true,
      badgeSpanCount: 0
    };
    const mergeMap = (dst, src) => { for (const k in src) dst[k] = (dst[k] || 0) + src[k]; };
    for (const s of stages) {
      agg.rv1Constrained += s.rv1.constrainedChecked;
      agg.rv1Auto += s.rv1.autoSkipped;
      agg.rv1Violations += s.rv1.violations;
      agg.rv1Structural += s.rv1.structural;
      mergeMap(agg.rv1ByClass, s.rv1.byClass);
      mergeMap(agg.rv8ByClass, s.rv8.byClass);
      agg.rv1Worst = Math.max(agg.rv1Worst, s.rv1.worst);
      agg.rv2Pairs += s.rv2.pairsChecked;
      agg.rv2BoxOverlaps += s.rv2.boxOverlaps;
      agg.rv2InkOverlaps += s.rv2.inkOverlaps;
      agg.rv2Designed += s.rv2.stackedByDesign;
      agg.rv2WorstArea = Math.max(agg.rv2WorstArea, s.rv2.worstBoxAreaPx2);
      agg.rv8Checked += s.rv8.checked;
      agg.rv8Violations += s.rv8.violations;
      agg.rv8Worst = Math.max(agg.rv8Worst, s.rv8.worst);
      agg.rv9Icons += s.rv9.length;
      for (const ic of s.rv9) {
        if (!(ic.svgMatchesBox && ic.colorMatchesToken && ic.parentFits)) agg.rv9AllAxesPass = false;
      }
      agg.badgeSpanCount += s.badgeSpans.length;
    }
    agg.rv1Worst = r3(agg.rv1Worst);
    agg.rv8Worst = r3(agg.rv8Worst);

    // RV-10′ / U-17 — provisional badge (문서 전역)
    const prov = Array.from(document.querySelectorAll('.viewer-provisional-badge'));
    const dsButtonText = {};
    DS_TOKENS.forEach((d) => { dsButtonText[d] = (ctl.ds[d].textContent || '').trim(); });

    return {
      theme, ds, fs,
      bodyClassName: document.body.className,          // 검증 키 ②
      dsMarkersVisible: Array.from(new Set(stages.map((s) => s.dsMark))),  // 검증 키 ③
      rowLedgerCaptured: ledger,
      engineProbeInlineTop: engineProbe(),   // RV-5′ 보조: 엔진 재기입 실증
      engineApplied: null,   // 호출부에서 채움
      agg,
      rv10: {
        provisionalBadgeDomCount: prov.length,
        provisionalBadgeVisibleCount: prov.filter(isVisible).length,
        densityButtonText: dsButtonText
      },
      stages
    };
  }

  // ============================================================ 실행 절차 ==
  const t0 = performance.now();
  const keys = await buildKeys();
  const result = {
    schema: SCHEMA_VERSION,
    ledgerGeneration: LEDGER_GENERATION,
    axesVersion: AXES_VERSION,
    keys,
    axes: {
      'RV-1′': 'content-fit — 기하 구속(인라인 height) 요소의 scrollHeight <= clientHeight. ' +
        '브라우저가 정수로 반올림하는 축이라 sub-px 초과는 검출하지 못한다(그 정밀도는 RV-8′ 담당). ' +
        'height:auto 요소는 판정이 항진이므로 autoSkipped 로 분리 계상한다. ' +
        '텍스트 잉크가 콘텐츠 박스 안에 있는데도 초과가 나는 절대 배치 자식 기인 초과는 structural 로 분리한다.',
      'RV-2′': '형제 행 rect 교차 0 — 같은 parentElement 를 갖는 행 대표 요소의 2D 교차 면적. ' +
        '설계상 겹치는 장식(slider track/fill/tick · switch thumb · card-thumb · scrim)과 컨테이너는 대상 밖. ' +
        '같은 top·같은 height 의 card-meta 좌/우 정렬 쌍은 stackedByDesign 으로 분리 계상한다. ' +
        '박스 교차가 잡힌 쌍에 한해 텍스트 잉크(Range) 세로 침범도 함께 기록한다(inkOverlaps).',
      'RV-8′': '텍스트 노드 Range.getClientRects() 의 합 높이·합집합 높이 <= 콘텐츠 박스 높이(float 정밀). ' +
        'border·padding 을 뺀 콘텐츠 박스와 비교한다. svg 내부 텍스트는 제외.',
      'RV-9′': '(a) svg 실 렌더 rect == 부모 박스 rect (b) computed color == --md-sys-color-on-surface-variant ' +
        '해상값 (c) 부모 scrollHeight <= clientHeight. 보조로 path 실 잉크 rect 의 박스 내포 여부를 함께 기록.',
      'RV-3′': 'fs 왕복 1.0→2.0→1.0 표시 동일성 — 전 chrome 스테이지 후손의 인라인 top/height/line-height + ' +
        '리프 텍스트 서명 비교(중첩 segmented kids 포함). 스윕 종단(45조합 통과 후) 복귀도 함께 대조.',
      'RV-4′': 'Library 빈 상태 3행(아이콘/제목/부제) fs 재배치 — 순서·간격·중심 정렬·content-fit.',
      'RV-5′': 'fail-loud — 채록 구간 window.onerror / unhandledrejection / console.error 계수 + setFs 동작 실증.',
      'RV-6′': 'switchRow track/thumb 재센터링 — thumb 중심 dy·track 내포 여부·행 중심 대비 track 중심.',
      'RV-7′': '초과 badge 부기 span 가시 계수와 문면(U-16 고유 튜플 실재성 대조 입력).',
      'RV-10′': 'provisional badge — DOM 실재 수 0 + 가시 수 0 (U-17 밀도 버튼 문면 동반 기록).',
      'M-9/F-4 지원': '도형 격자 DOM 행 수·행별 셀 rect·가로 간격·콘텐츠 밴드 초과량(가로 배열은 목시가 최종 판정).',
      '배율': '전 측정은 등배(100%)에서 수행한다 — preview-contract.md:117 (축소 표시는 리샘플링 개입으로 판정 불가).'
    },
    scopeNotes: [],
    rv3: null,
    rv5: null,
    combos: [],
    restore: null,
    errors: null,
    runtimeMs: null
  };

  try {
    console.log('%c[RV] 채록 시작 — 중간에 페이지를 조작하지 마세요.', 'font-weight:bold');
    try { await document.fonts.ready; keys.fontsReady = true; } catch (e) { keys.fontsReady = false; }

    // ---- Phase 1: RV-3′ fs 왕복(1.0 → 2.0 → 1.0) verbatim ----
    await setState('light', '280', '100');
    const sigBase = signature();
    await setState('light', '280', '200');
    const sigHigh = signature();
    await setState('light', '280', '100');
    const sigBack = signature();
    result.rv3 = {
      axis: 'fs 왕복 1.0→2.0→1.0 표시 동일성 (kids 포함 verbatim)',
      roundTrip: diffSignature(sigBase, sigBack),
      changedUnderFs200: (function () {
        let n = 0;
        for (let i = 0; i < Math.min(sigBase.length, sigHigh.length); i++) if (sigBase[i] !== sigHigh[i]) n++;
        return n;   // 0 이면 엔진이 아무 것도 재기입하지 않은 것 → RV-5′ 관점 이상 신호
      })(),
      signatureEntries: sigBase.length
    };

    // ---- Phase 2: Light 전수 스윕 (fs 9 × ds 5 = 45) ----
    let done = 0;
    const total = DS_TOKENS.length * FS_TOKENS.length + DARK_CELLS.length;
    for (const ds of DS_TOKENS) {
      for (const fs of FS_TOKENS) {
        await setState('light', ds, fs);
        const combo = measureCombo('light', ds, fs);
        combo.engineApplied = (fs === '100') ? 'baseline' : (combo.engineProbeInlineTop !== '');
        result.combos.push(combo);
        done++;
        console.log('[RV] ' + done + '/' + total + '  light ds=' + ds + ' fs=' + fs +
          '  RV1v=' + combo.agg.rv1Violations + ' RV2v=' + combo.agg.rv2BoxOverlaps +
          ' RV8v=' + combo.agg.rv8Violations + ' RV9=' + (combo.agg.rv9AllAxesPass ? 'ok' : 'FAIL'));
      }
    }

    // ---- Phase 3: Dark 축소 채록 (RV-9′ tint 는 테마 의존) ----
    result.scopeNotes.push(
      'Light 는 fs 9 × ds 5 = 45 조합 전수 채록. Dark 는 동일 마크업·동일 기하이므로 ' +
      'RV-9′ tint(테마 의존)와 대표 content-fit 확인만 ' + DARK_CELLS.length +
      '셀(ds=280 전 fs + ds=420 fs=170/200)로 축소 채록했다. ' +
      'Dark 미채록 잔여 = ds∈{240,320,360} 전 fs + ds=420 의 fs∈{80,90,100,108,115,130,150} (총 ' +
      (45 - DARK_CELLS.length) + '셀) — 기하 축은 Light 채록으로 대표되고 색 축만 미채록이다.'
    );
    for (const [ds, fs] of DARK_CELLS) {
      await setState('dark', ds, fs);
      const combo = measureCombo('dark', ds, fs);
      combo.engineApplied = (fs === '100') ? 'baseline' : (combo.engineProbeInlineTop !== '');
      result.combos.push(combo);
      done++;
      console.log('[RV] ' + done + '/' + total + '  dark  ds=' + ds + ' fs=' + fs +
        '  RV9=' + (combo.agg.rv9AllAxesPass ? 'ok' : 'FAIL'));
    }

    // ---- Phase 4: 초기 상태 복원 + 스윕 종단 왕복 확인 ----
    ctl.themeLight.click();
    ctl.groupAll.click();
    ctl.ds['280'].click();
    ctl.fs['100'].click();
    ctl.zoomFit.click();
    await settle();
    const sigFinal = signature();
    result.restore = {
      bodyClassName: document.body.className,
      activeButtons: Array.from(document.querySelectorAll('.viewer-btn--active')).map((b) => b.id),
      matchesInitialBodyClass: document.body.className === initial.bodyClass,
      initialBodyClass: initial.bodyClass,
      initialActiveButtons: initial.activeButtons,
      sweepEndRoundTrip: diffSignature(sigBase, sigFinal)   // 45조합 통과 후 fs=1.0 verbatim 복귀
    };
  } catch (e) {
    result.fatal = { message: String(e && e.message), stack: String(e && e.stack) };
    // 자체 보고는 원본 console.error 로 — RV-5′ 계수를 오염시키지 않는다
    origConsoleError.call(console, '[RV] 채록 중단:', e);
    try {   // 중단해도 뷰어는 초기 상태로 되돌린다
      ctl.themeLight.click(); ctl.groupAll.click();
      ctl.ds['280'].click(); ctl.fs['100'].click(); ctl.zoomFit.click();
      await settle();
      result.restore = {
        bodyClassName: document.body.className,
        activeButtons: Array.from(document.querySelectorAll('.viewer-btn--active')).map((b) => b.id),
        matchesInitialBodyClass: document.body.className === initial.bodyClass,
        initialBodyClass: initial.bodyClass,
        initialActiveButtons: initial.activeButtons,
        sweepEndRoundTrip: { equal: null, note: '채록 중단으로 미대조' }
      };
    } catch (e2) { /* noop */ }
  } finally {
    result.rv5 = {
      axis: 'fail-loud — 채록 구간 콘솔 오류 0 + setFs 동작',
      windowOnErrorCount: errLog.onerror.length,
      unhandledRejectionCount: errLog.rejection.length,
      consoleErrorCount: errLog.consoleError.length,
      samples: errLog.onerror.slice(0, 5).concat(errLog.consoleError.slice(0, 5)),
      note: '이 계수는 스니펫 실행 구간만 포함한다. 페이지 로드 시점 오류는 절차서 목시 항목 V-1 로 확인한다.'
    };
    result.errors = errLog;
    result.runtimeMs = Math.round(performance.now() - t0);
    restoreHooks();
  }

  // -------------------------------------------------------------- 요약 산출 --
  const summary = {
    schema: SCHEMA_VERSION, ledgerGeneration: LEDGER_GENERATION, axesVersion: AXES_VERSION,
    keys: {
      indexHtmlSha256: keys.indexHtmlSha256,
      indexHtmlShaSource: keys.indexHtmlShaSource,
      geometryEngineSha256: keys.geometryEngineSha256,
      viewerScriptSha256: keys.viewerScriptSha256,
      styleSha256: keys.styleSha256,
      stageCount: keys.stageCount, chromeStageCount: keys.chromeStageCount,
      devicePixelRatio: keys.devicePixelRatio, userAgent: keys.userAgent,
      innerWidth: keys.innerWidth, innerHeight: keys.innerHeight,
      fontsReady: keys.fontsReady, capturedAt: keys.capturedAt
    },
    scopeNotes: result.scopeNotes,
    rv3: result.rv3 && {
      roundTripEqual: result.rv3.roundTrip.equal,
      mismatchCount: result.rv3.roundTrip.mismatchCount,
      changedUnderFs200: result.rv3.changedUnderFs200,
      signatureEntries: result.rv3.signatureEntries
    },
    rv5: result.rv5,
    rv10: result.combos.length ? result.combos[0].rv10 : null,
    restore: result.restore && {
      bodyClassName: result.restore.bodyClassName,
      matchesInitialBodyClass: result.restore.matchesInitialBodyClass,
      sweepEndRoundTripEqual: result.restore.sweepEndRoundTrip.equal
    },
    axes: result.axes,
    totals: {
      rv1Violations: 0, rv1Structural: 0, rv2BoxOverlaps: 0, rv2InkOverlaps: 0,
      rv2StackedByDesign: 0, rv8Violations: 0, rv9FailCombos: 0, combos: 0
    },
    perCombo: result.combos.map((c) => ({
      theme: c.theme, ds: c.ds, fs: c.fs,
      bodyClassName: c.bodyClassName,
      dsMarkersVisible: c.dsMarkersVisible,
      engineApplied: c.engineApplied,
      visibleStages: c.agg.visibleStages,
      rv1: {
        checked: c.agg.rv1Constrained, autoSkipped: c.agg.rv1Auto, v: c.agg.rv1Violations,
        structural: c.agg.rv1Structural, worstPx: c.agg.rv1Worst, byClass: c.agg.rv1ByClass
      },
      rv2: { pairs: c.agg.rv2Pairs, boxV: c.agg.rv2BoxOverlaps, inkV: c.agg.rv2InkOverlaps, designed: c.agg.rv2Designed, worstAreaPx2: c.agg.rv2WorstArea },
      rv8: { checked: c.agg.rv8Checked, v: c.agg.rv8Violations, worstPx: c.agg.rv8Worst, byClass: c.agg.rv8ByClass },
      rv9: { icons: c.agg.rv9Icons, allAxesPass: c.agg.rv9AllAxesPass },
      rv7BadgeSpans: c.agg.badgeSpanCount
    })),
    firstViolations: [],
    // 확인 셀은 요약본에도 verbatim 수치로 싣는다
    // (전체 JSON 이 유실돼도 요약만으로 확인 셀 판정이 가능하도록).
    confirmCells: []
  };
  for (const c of result.combos) {
    const isConfirm = (c.theme === 'light' && c.ds === '280' &&
      (c.fs === '100' || c.fs === '170' || c.fs === '200'));
    if (!isConfirm) continue;
    for (const s of c.stages) {
      const wantDraw = s.badgeText.indexOf('Toolbar + DRAW 탭 — 280dpi') === 0;
      const wantEmpty = s.badgeText.indexOf('Library 빈 상태') === 0;
      const wantInsert = s.badgeText.indexOf('Toolbar + INSERT') === 0 && !!s.cells.shapeGrid;
      if (!wantDraw && !wantEmpty && !wantInsert) continue;
      summary.confirmCells.push({
        cell: c.theme + '/ds' + c.ds + '/fs' + c.fs, stage: s.stageId,
        thumbPages: wantDraw ? s.cells.thumbPages : undefined,
        segmenteds: wantDraw ? s.cells.segmenteds : undefined,
        tabs: wantDraw ? s.cells.tabs : undefined,
        rv9: wantEmpty ? s.rv9 : undefined,
        rv4: wantEmpty ? s.rv4 : undefined,
        rv6: wantDraw ? s.rv6 : undefined,
        shapeGrid: wantInsert ? s.cells.shapeGrid : undefined,
        rv1: { v: s.rv1.violations, structural: s.rv1.structural, worst: s.rv1.worst },
        rv2: { boxV: s.rv2.boxOverlaps, inkV: s.rv2.inkOverlaps, worstAreaPx2: s.rv2.worstBoxAreaPx2 },
        rv8: { v: s.rv8.violations, worst: r3(s.rv8.worst) },
        badgeSpans: s.badgeSpans
      });
    }
  }
  for (const c of result.combos) {
    summary.totals.combos++;
    summary.totals.rv1Violations += c.agg.rv1Violations;
    summary.totals.rv1Structural += c.agg.rv1Structural;
    summary.totals.rv2BoxOverlaps += c.agg.rv2BoxOverlaps;
    summary.totals.rv2InkOverlaps += c.agg.rv2InkOverlaps;
    summary.totals.rv2StackedByDesign += c.agg.rv2Designed;
    summary.totals.rv8Violations += c.agg.rv8Violations;
    if (!c.agg.rv9AllAxesPass) summary.totals.rv9FailCombos++;
    for (const s of c.stages) {
      if (summary.firstViolations.length >= 40) break;
      const tag = c.theme + '/ds' + c.ds + '/fs' + c.fs + ' :: ' + s.stageId;
      s.rv1.list.slice(0, 3).forEach((v) => summary.firstViolations.push({ axis: 'RV-1′', where: tag, detail: v }));
      s.rv2.list.slice(0, 3).forEach((v) => summary.firstViolations.push({ axis: 'RV-2′', where: tag, detail: v }));
      s.rv8.list.slice(0, 3).forEach((v) => summary.firstViolations.push({ axis: 'RV-8′', where: tag, detail: v }));
    }
  }

  const fullJson = JSON.stringify(result);
  const summaryJson = JSON.stringify(summary, null, 1);

  // 파일로 내려받기 — 자동 호출하지 않는다(사용자가 필요할 때만 호출).
  // 문서에 삽입되지 않는 detached anchor 만 쓰므로 페이지 DOM 은 변형되지 않는다.
  function download(which) {
    const text = which === 'summary' ? summaryJson : fullJson;
    const name = 'dn-rv-ledger-' + (which === 'summary' ? 'summary' : 'full') + '-' +
      keys.capturedAt.replace(/[:.]/g, '') + '.json';
    const url = URL.createObjectURL(new Blob([text], { type: 'application/json' }));
    const a = document.createElement('a');
    a.href = url; a.download = name; a.click();
    setTimeout(() => URL.revokeObjectURL(url), 4000);
    return name;
  }

  window.__DN_RV__ = {
    full: result, summary: summary, json: fullJson, summaryJson: summaryJson, download: download
  };

  // 클립보드 복사 시도 (① Firefox 콘솔 copy() → ② navigator.clipboard)
  let copied = 'no';
  try {
    // eslint-disable-next-line no-undef
    if (typeof copy === 'function') { copy(fullJson); copied = 'console-copy(full)'; }
  } catch (e) { /* noop */ }
  if (copied === 'no') {
    try { await navigator.clipboard.writeText(fullJson); copied = 'navigator.clipboard(full)'; }
    catch (e) { copied = 'failed: ' + (e && e.message); }
  }

  console.log('%c================ RV 원장 채록 완료 ================', 'font-weight:bold');
  console.log('실행 시간(ms):', result.runtimeMs, ' / 조합 수:', result.combos.length,
    ' / 전체 JSON 길이:', fullJson.length, ' / 클립보드:', copied);
  console.log('RED 합계 — RV-1′:', summary.totals.rv1Violations,
    ' RV-2′(box):', summary.totals.rv2BoxOverlaps,
    ' RV-2′(ink):', summary.totals.rv2InkOverlaps,
    ' RV-8′:', summary.totals.rv8Violations,
    ' RV-9′ FAIL 조합:', summary.totals.rv9FailCombos);
  console.log('분리 계상 — RV-1′ structural(자식 박스 기인):', summary.totals.rv1Structural,
    ' / RV-2′ stackedByDesign(card-meta 좌우쌍):', summary.totals.rv2StackedByDesign,
    ' / RV-3′ 왕복 동일:', summary.rv3 && summary.rv3.roundTripEqual,
    ' / RV-5′ 오류 계수:', result.rv5.windowOnErrorCount + result.rv5.consoleErrorCount + result.rv5.unhandledRejectionCount);
  console.log('복원 상태:', result.restore && result.restore.bodyClassName,
    ' / 초기 일치:', result.restore && result.restore.matchesInitialBodyClass);
  console.log('%c--- 아래 요약 JSON 을 복사해 돌려주세요 (전체는 클립보드 또는 __DN_RV__.json) ---', 'font-weight:bold');
  console.log(summaryJson);
  console.log('%c전체 JSON 재복사: copy(__DN_RV__.json)   /   요약만: copy(__DN_RV__.summaryJson)', 'font-weight:bold');
  console.log('%c파일로 저장: __DN_RV__.download("full")  또는  __DN_RV__.download("summary")', 'font-weight:bold');

  return window.__DN_RV__;
})();
