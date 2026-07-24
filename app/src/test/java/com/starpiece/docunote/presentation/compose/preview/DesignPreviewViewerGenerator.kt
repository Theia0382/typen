package com.starpiece.docunote.presentation.compose.preview

/**
 * 프리뷰 문서의 뷰어 레이어(열람 편의 장치)를 emit합니다 — 상단 고정 툴바, 뷰어 CSS,
 * 문서 말미의 단일 스크립트 블록.
 *
 * 뷰어 레이어는 콘텐츠 레이어([DesignPreviewHtmlGenerator]/[DesignPreviewChromeMockupGenerator]
 * 가 emit하는 고정 스테이지)의 표시 방식만 조작한다 — 프레임 전체의 균등 축소(fit-to-window
 * 연속 배율 또는 100%/50%/33% 프리셋, 상한 1), chrome 스테이지의 테마 표시 전환(Light/Dark/병치),
 * chrome 스테이지의 화면 그룹·탭 표시 전환(전체/Toolbar/Library/다이얼로그 × HOME/DRAW/INSERT/LAYOUT)
 * 뿐이며, 어느 조작도 콘텐츠 DOM 구조·기하·값을 변경하지 않는다(Preview 규약 C7). 화면 그룹과 탭은
 * 별개 컨트롤이다 — 탭 선택기는 Toolbar 그룹에서만 활성화되고, 다른 그룹에서는 비활성 표시로
 * 무시된다(눌러도 상태가 바뀌지 않는 거짓 어포던스를 피하기 위해 클릭 자체를 가드한다).
 *
 * emit되는 툴바 HTML·CSS·스크립트 텍스트 전체는 이 오브젝트의 고정 리터럴이다 — 재생성 산출물은
 * 항상 byte 단위로 동일하다.
 */
object DesignPreviewViewerGenerator {

    private const val TOOLBAR_HEIGHT_PX = 48.0
    private const val BODY_PADDING_TOP_PX = 64.0
    private const val ZOOM_FIT_PAD_PX = 16.0

    /** 상단 고정 툴바 마크업 — 테마 전환 [Light | Dark | 병치] + 배율 [맞춤 | 100% | 50% | 33%]. */
    fun toolbarHtml(): String = buildString {
        appendLine("<div class=\"viewer-toolbar\">")
        appendLine("<span class=\"viewer-toolbar-label\">테마</span>")
        appendLine(
            "<button type=\"button\" id=\"viewer-theme-light\" class=\"viewer-btn viewer-btn--active\">" +
                "Light</button>"
        )
        appendLine("<button type=\"button\" id=\"viewer-theme-dark\" class=\"viewer-btn\">Dark</button>")
        appendLine("<button type=\"button\" id=\"viewer-theme-both\" class=\"viewer-btn\">병치</button>")
        appendLine("<span class=\"viewer-toolbar-label\">배율</span>")
        appendLine(
            "<button type=\"button\" id=\"viewer-zoom-fit\" class=\"viewer-btn viewer-btn--active\">" +
                "맞춤</button>"
        )
        appendLine("<button type=\"button\" id=\"viewer-zoom-100\" class=\"viewer-btn\">100%</button>")
        appendLine("<button type=\"button\" id=\"viewer-zoom-50\" class=\"viewer-btn\">50%</button>")
        appendLine("<button type=\"button\" id=\"viewer-zoom-33\" class=\"viewer-btn\">33%</button>")
        appendLine("<span class=\"viewer-toolbar-label\">화면</span>")
        appendLine(
            "<button type=\"button\" id=\"viewer-group-all\" class=\"viewer-btn viewer-btn--active\">" +
                "전체</button>"
        )
        appendLine("<button type=\"button\" id=\"viewer-group-toolbar\" class=\"viewer-btn\">Toolbar</button>")
        appendLine("<button type=\"button\" id=\"viewer-group-library\" class=\"viewer-btn\">Library</button>")
        appendLine(
            "<button type=\"button\" id=\"viewer-group-overlays\" class=\"viewer-btn\">다이얼로그</button>"
        )
        appendLine("<span class=\"viewer-toolbar-label\">탭</span>")
        appendLine(
            "<button type=\"button\" id=\"viewer-tab-home\" class=\"viewer-btn viewer-btn--disabled\">" +
                "HOME</button>"
        )
        appendLine(
            "<button type=\"button\" id=\"viewer-tab-draw\" class=\"viewer-btn viewer-btn--disabled\">" +
                "DRAW</button>"
        )
        appendLine(
            "<button type=\"button\" id=\"viewer-tab-insert\" class=\"viewer-btn viewer-btn--disabled\">" +
                "INSERT</button>"
        )
        appendLine(
            "<button type=\"button\" id=\"viewer-tab-layout\" class=\"viewer-btn viewer-btn--disabled\">" +
                "LAYOUT</button>"
        )
        appendLine("</div>")
    }

    /**
     * 뷰어 CSS — `/* viewer-css:begin */`~`/* viewer-css:end */` 마커 사이에 emit한다.
     *
     * 마커는 게이트(V-5)의 스코프 추출 앵커다. 콘텐츠(`.stage` 선택자를 포함하는 규칙)를
     * 겨냥하는 규칙은 테마 표시 전환 2건 + 화면 그룹·탭 표시 전환 18건뿐이며 본문은
     * `display: none;` 만 갖는다 — 콘텐츠 기하 프로퍼티를 일절 선언하지 않는다.
     *
     * 은닉 규칙은 전부 "선택 외 **마커 보유** 스테이지"만 겨냥하는 positive 기전이다 —
     * `:not()` 형 부정 선택자는 쓰지 않는다. 마커가 없는 스테이지(토큰 갤러리)는 어느
     * 규칙에도 매치되지 않아 자연히 상시 표시된다(`.viewer-chrome` 스코프가 갤러리를
     * 애초에 배제하므로 이중으로 안전하다).
     */
    fun css(): String = buildString {
        appendLine("/* viewer-css:begin */")
        appendLine("body { padding-top: ${BODY_PADDING_TOP_PX.formatPx()}; }")
        appendLine(
            ".viewer-toolbar { position: fixed; top: 0; left: 0; right: 0; " +
                "height: ${TOOLBAR_HEIGHT_PX.formatPx()}; z-index: 100; background: #222222; " +
                "color: #EEEEEE; display: flex; align-items: center; gap: 8px; padding: 0 16px; " +
                "font: 13px sans-serif; }"
        )
        appendLine(".viewer-toolbar-label { opacity: 0.7; margin-left: 8px; }")
        appendLine(
            ".viewer-btn { background: #3A3A3A; color: #EEEEEE; border: 1px solid #555555; " +
                "border-radius: 4px; padding: 6px 12px; font: 13px sans-serif; cursor: pointer; }"
        )
        appendLine(".viewer-btn--active { background: #1976D2; border-color: #1976D2; }")
        appendLine(".viewer-btn--disabled { opacity: 0.4; cursor: default; }")
        appendLine(".viewer-outer { overflow: hidden; }")
        appendLine(
            ".viewer-scale { transform-origin: 0 0; width: ${DesignPreviewProfile.BASE.frameWidthPx.formatPx()}; }"
        )
        appendLine("body.viewer-theme-light .viewer-chrome .stage--dark { display: none; }")
        appendLine("body.viewer-theme-dark .viewer-chrome .stage--light { display: none; }")
        for (rule in groupHideRules()) {
            appendLine(rule)
        }
        for (rule in tabHideRules()) {
            appendLine(rule)
        }
        appendLine("/* viewer-css:end */")
    }

    private val SCREEN_GROUPS = listOf("toolbar", "library", "overlays")
    private val TOOLBAR_TABS = listOf("home", "draw", "insert", "layout")

    /** 화면 그룹 은닉 규칙 6건 (3그룹 순열, X≠Y) — `.viewer-chrome` 스코프 positive 기전. */
    private fun groupHideRules(): List<String> = SCREEN_GROUPS.flatMap { selected ->
        SCREEN_GROUPS.filter { it != selected }.map { other ->
            "body.viewer-group-$selected .viewer-chrome .stage--group-$other { display: none; }"
        }
    }

    /** 탭 은닉 규칙 12건 (4탭 순열, T≠U) — `.viewer-chrome` 스코프 positive 기전. */
    private fun tabHideRules(): List<String> = TOOLBAR_TABS.flatMap { selected ->
        TOOLBAR_TABS.filter { it != selected }.map { other ->
            "body.viewer-tab-$selected .viewer-chrome .stage--tab-$other { display: none; }"
        }
    }

    /**
     * `</body>` 직전에 위치하는 단일 스크립트 블록.
     *
     * 상태는 `theme`(light/dark/both, 초기 light)·`zoom`(fit/1/0.5/0.33, 초기 fit)·
     * `group`(all/toolbar/library/overlays, 초기 all)·`tab`(all/home/draw/insert/layout,
     * 초기 all) 네 변수다. 네 축은 각자 독립 body 클래스 + `display: none` 규칙이라 규칙 곱
     * 없이 CSS cascade 로 합성된다. DOM 조회는 `getElementById` 로 `viewer-` 접두 id만
     * 사용하고, DOM 변경은 `body.classList`(테마·그룹·탭 마커)와 `#viewer-outer`/`#viewer-scale`
     * 의 `style`, 툴바 버튼의 `classList` 뿐이다 — 콘텐츠 마크업에는 id가 없어 이 스크립트로
     * 콘텐츠 노드에 도달할 경로 자체가 없다.
     *
     * 탭 선택기는 화면 그룹이 Toolbar 일 때만 활성이다 — `setTab` 은 진입에서 그룹이
     * Toolbar 가 아니면 즉시 반환하고, `setGroup` 은 매 호출마다 탭을 `all` 로 리셋한다
     * (다른 그룹 열람 후 Toolbar 로 복귀하면 항상 탭 필터가 해제된 9변형 전체가 보인다).
     */
    fun scriptHtml(): String {
        val frameW = DesignPreviewProfile.BASE.frameWidthPx.formatDecimal(2)
        val frameH = DesignPreviewProfile.BASE.frameHeightPx.formatDecimal(2)
        val toolbarH = BODY_PADDING_TOP_PX.formatDecimal(2)
        val pad = ZOOM_FIT_PAD_PX.formatDecimal(2)
        return buildString {
            appendLine("<script id=\"viewer-script\">")
            appendLine("(function () {")
            appendLine("  var FRAME_W = $frameW;")
            appendLine("  var FRAME_H = $frameH;")
            appendLine("  var TOOLBAR_H = $toolbarH;")
            appendLine("  var PAD = $pad;")
            appendLine("  var zoom = 'fit';")
            appendLine("  var scaleEl = document.getElementById('viewer-scale');")
            appendLine("  var outerEl = document.getElementById('viewer-outer');")
            appendLine("  var themeButtons = {")
            appendLine("    light: document.getElementById('viewer-theme-light'),")
            appendLine("    dark: document.getElementById('viewer-theme-dark'),")
            appendLine("    both: document.getElementById('viewer-theme-both')")
            appendLine("  };")
            appendLine("  var zoomButtons = {")
            appendLine("    fit: document.getElementById('viewer-zoom-fit'),")
            appendLine("    '1': document.getElementById('viewer-zoom-100'),")
            appendLine("    '0.5': document.getElementById('viewer-zoom-50'),")
            appendLine("    '0.33': document.getElementById('viewer-zoom-33')")
            appendLine("  };")
            appendLine("  var group = 'all';")
            appendLine("  var tab = 'all';")
            appendLine("  var groupButtons = {")
            appendLine("    all: document.getElementById('viewer-group-all'),")
            appendLine("    toolbar: document.getElementById('viewer-group-toolbar'),")
            appendLine("    library: document.getElementById('viewer-group-library'),")
            appendLine("    overlays: document.getElementById('viewer-group-overlays')")
            appendLine("  };")
            appendLine("  var tabButtons = {")
            appendLine("    home: document.getElementById('viewer-tab-home'),")
            appendLine("    draw: document.getElementById('viewer-tab-draw'),")
            appendLine("    insert: document.getElementById('viewer-tab-insert'),")
            appendLine("    layout: document.getElementById('viewer-tab-layout')")
            appendLine("  };")
            appendLine("  function apply() {")
            appendLine("    var k;")
            appendLine("    if (zoom === 'fit') {")
            appendLine(
                "      k = Math.min((window.innerWidth - PAD) / FRAME_W, " +
                    "(window.innerHeight - TOOLBAR_H - PAD) / FRAME_H, 1);"
            )
            appendLine("    } else {")
            appendLine("      k = Math.min(zoom, 1);")
            appendLine("    }")
            appendLine("    scaleEl.style.transform = 'scale(' + k + ')';")
            appendLine("    outerEl.style.width = (FRAME_W * k) + 'px';")
            appendLine("    outerEl.style.height = (scaleEl.scrollHeight * k) + 'px';")
            appendLine("  }")
            appendLine("  function setTheme(t) {")
            appendLine("    document.body.classList.remove('viewer-theme-light', 'viewer-theme-dark', 'viewer-theme-both');")
            appendLine("    document.body.classList.add('viewer-theme-' + t);")
            appendLine("    Object.keys(themeButtons).forEach(function (name) {")
            appendLine("      themeButtons[name].classList.toggle('viewer-btn--active', name === t);")
            appendLine("    });")
            appendLine("    apply();")
            appendLine("  }")
            appendLine("  function setZoom(z) {")
            appendLine("    zoom = z;")
            appendLine("    Object.keys(zoomButtons).forEach(function (key) {")
            appendLine("      zoomButtons[key].classList.toggle('viewer-btn--active', key === String(z));")
            appendLine("    });")
            appendLine("    apply();")
            appendLine("  }")
            appendLine("  function setGroup(g) {")
            appendLine(
                "    document.body.classList.remove('viewer-group-toolbar', 'viewer-group-library', " +
                    "'viewer-group-overlays');"
            )
            appendLine(
                "    document.body.classList.remove('viewer-tab-home', 'viewer-tab-draw', " +
                    "'viewer-tab-insert', 'viewer-tab-layout');"
            )
            appendLine("    if (g !== 'all') {")
            appendLine("      document.body.classList.add('viewer-group-' + g);")
            appendLine("    }")
            appendLine("    group = g;")
            appendLine("    tab = 'all';")
            appendLine("    Object.keys(groupButtons).forEach(function (name) {")
            appendLine("      groupButtons[name].classList.toggle('viewer-btn--active', name === g);")
            appendLine("    });")
            appendLine("    Object.keys(tabButtons).forEach(function (name) {")
            appendLine("      tabButtons[name].classList.toggle('viewer-btn--disabled', g !== 'toolbar');")
            appendLine("      tabButtons[name].classList.remove('viewer-btn--active');")
            appendLine("    });")
            appendLine("    apply();")
            appendLine("  }")
            appendLine("  function setTab(t) {")
            appendLine("    if (group !== 'toolbar') { return; }")
            appendLine(
                "    document.body.classList.remove('viewer-tab-home', 'viewer-tab-draw', " +
                    "'viewer-tab-insert', 'viewer-tab-layout');"
            )
            appendLine("    document.body.classList.add('viewer-tab-' + t);")
            appendLine("    tab = t;")
            appendLine("    Object.keys(tabButtons).forEach(function (name) {")
            appendLine("      tabButtons[name].classList.toggle('viewer-btn--active', name === t);")
            appendLine("    });")
            appendLine("    apply();")
            appendLine("  }")
            appendLine("  themeButtons.light.addEventListener('click', function () { setTheme('light'); });")
            appendLine("  themeButtons.dark.addEventListener('click', function () { setTheme('dark'); });")
            appendLine("  themeButtons.both.addEventListener('click', function () { setTheme('both'); });")
            appendLine("  zoomButtons.fit.addEventListener('click', function () { setZoom('fit'); });")
            appendLine("  zoomButtons['1'].addEventListener('click', function () { setZoom(1); });")
            appendLine("  zoomButtons['0.5'].addEventListener('click', function () { setZoom(0.5); });")
            appendLine("  zoomButtons['0.33'].addEventListener('click', function () { setZoom(0.33); });")
            appendLine("  groupButtons.all.addEventListener('click', function () { setGroup('all'); });")
            appendLine(
                "  groupButtons.toolbar.addEventListener('click', function () { setGroup('toolbar'); });"
            )
            appendLine(
                "  groupButtons.library.addEventListener('click', function () { setGroup('library'); });"
            )
            appendLine(
                "  groupButtons.overlays.addEventListener('click', function () { setGroup('overlays'); });"
            )
            appendLine("  tabButtons.home.addEventListener('click', function () { setTab('home'); });")
            appendLine("  tabButtons.draw.addEventListener('click', function () { setTab('draw'); });")
            appendLine("  tabButtons.insert.addEventListener('click', function () { setTab('insert'); });")
            appendLine("  tabButtons.layout.addEventListener('click', function () { setTab('layout'); });")
            appendLine("  window.addEventListener('resize', apply);")
            appendLine("  setTheme('light');")
            appendLine("  setZoom('fit');")
            appendLine("  setGroup('all');")
            appendLine("})();")
            appendLine("</script>")
        }
    }
}
