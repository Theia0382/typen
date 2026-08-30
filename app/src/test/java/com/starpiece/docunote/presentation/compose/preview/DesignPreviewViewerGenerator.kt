package com.starpiece.docunote.presentation.compose.preview

/**
 * 프리뷰 문서의 뷰어 레이어(열람 편의 장치)를 emit합니다 — 상단 고정 2행 툴바, 뷰어 CSS,
 * 문서 말미 두 스크립트 블록(콘텐츠 소속 `geometry-engine` 블록 → 뷰어 블록) 중 뷰어 블록.
 *
 * 뷰어 레이어는 콘텐츠 레이어([DesignPreviewHtmlGenerator]/[DesignPreviewChromeMockupGenerator]
 * 가 emit하는 고정 스테이지)의 표시 방식만 조작한다 — 프레임 전체의 균등 축소(fit-to-window
 * 연속 배율 또는 100%/50%/33% 프리셋, 상한 1), chrome 스테이지의 테마 표시 전환(Light/Dark/병치),
 * chrome 스테이지의 화면 그룹·탭 표시 전환(전체/Toolbar/Library/다이얼로그 × HOME/DRAW/INSERT/LAYOUT),
 * chrome 스테이지의 밀도 세트 표시 전환(240/280/320/360/420dpi 중 하나), 타입스케일 폰트 스케일
 * 표시 전환(80%~200% 9단계 중 하나) 뿐이다(Preview 규약 C7 — 사전 emit 된 정적 대안 사이의 표시
 * 선택만 수행). 밀도·폰트 스케일은 화면 그룹·탭과 달리 비종속 축이라 어느 상태에서도 항상
 * 유효하고 서로 리셋하지 않는다.
 *
 * 폰트 스케일 전환([setFs])만은 값 층 선택(사전 emit CSS 변수 블록, body class)에 그치지 않고
 * 콘텐츠 소속 결정론 기하 엔진([DesignPreviewGeometryEngineGenerator] 이 emit 하는
 * `DocunoteGeometryEngine.apply`)의 산출 적용 호출로 이어진다 — 기하 층 SSoT 는 여전히 그
 * 엔진(콘텐츠 소속)이고, 이 뷰어는 선택된 fs 토큰을 그 호출에 전달할 뿐 기하 산식을 갖지 않는다.
 * 그 외 다섯 축(테마·배율·화면 그룹·탭·밀도)은 여전히 콘텐츠 DOM 구조·기하·값을 변경하지 않는다.
 *
 * emit되는 툴바 HTML·CSS·스크립트 텍스트 전체는 이 오브젝트의 고정 리터럴이다 — 재생성 산출물은
 * 항상 byte 단위로 동일하다.
 */
object DesignPreviewViewerGenerator {

    private const val TOOLBAR_HEIGHT_PX = 96.0
    private const val TOOLBAR_ROW_HEIGHT_PX = 48.0
    private const val BODY_PADDING_TOP_PX = 112.0
    private const val ZOOM_FIT_PAD_PX = 16.0

    /**
     * 뷰어가 초기 표시하는 밀도(280dpi) — 지원 매트릭스 기본점(D58). 값층 SSoT
     * ([DesignPreviewProfile.BASE])에서 파생한다 — 기본점이 이동하면 뷰어 초기 상태도
     * 자동 추종한다(별도 리터럴 재선언으로 이원화하지 않는다).
     */
    private val INITIAL_DS = DesignPreviewProfile.BASE.densityDpi

    /**
     * 뷰어가 초기 표시하는 폰트 스케일 percent 토큰(100 = 1.0) — 지원 매트릭스 기본점(D58).
     * 값층 SSoT([DesignPreviewProfile.BASE_FONT_SCALE])에서 [toFontScaleToken] 으로 파생한다.
     */
    private val INITIAL_FS = DesignPreviewProfile.BASE_FONT_SCALE.toFontScaleToken()

    /**
     * 밀도 하나의 `.viewer-scale` 표시 폭(px) — 해당 밀도 프레임 폭과 기본점(280dpi) 프레임 폭 중
     * 큰 값이다. 갤러리(기준점 고정)가 모든 화면 그룹 상태에서 상시 표시되므로, 래퍼 폭은 두
     * 값의 최대여야 어느 밀도를 선택해도 갤러리가 수평으로 잘리지 않는다.
     */
    private fun DesignPreviewDisplayProfile.viewerFrameWidthPx(): Double =
        maxOf(frameWidthPx, DesignPreviewProfile.BASE.frameWidthPx)

    /** 밀도 하나의 `.viewer-scale`/`FRAME` 표시 높이(px) — 폭과 동일한 최대값 산식. */
    private fun DesignPreviewDisplayProfile.viewerFrameHeightPx(): Double =
        maxOf(frameHeightPx, DesignPreviewProfile.BASE.frameHeightPx)

    /**
     * 상단 고정 2행 툴바 마크업.
     *
     * 1행: 테마 전환 [Light | Dark | 병치] + 배율 [맞춤 | 100% | 50% | 33%] + 화면 그룹
     * [전체 | Toolbar | Library | 다이얼로그] + 탭 [HOME | DRAW | INSERT | LAYOUT](Toolbar
     * 그룹에서만 활성).
     *
     * 2행: 글꼴 스케일 9단계 [80% ~ 200%] + 밀도 5단계 [240 ~ 420]. 두 축 모두 항상 활성(다른
     * 축의 상태와 무관하게 눌린다)이며 서로를 리셋하지 않는다.
     */
    fun toolbarHtml(): String = buildString {
        appendLine("<div class=\"viewer-toolbar\">")
        appendLine("<div class=\"viewer-toolbar-row\">")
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
        appendLine("<div class=\"viewer-toolbar-row\">")
        appendLine("<span class=\"viewer-toolbar-label\">글꼴</span>")
        for (fontScale in DesignPreviewProfile.FONT_SCALES) {
            val token = fontScale.toFontScaleToken()
            val activeSuffix = if (token == INITIAL_FS) " viewer-btn--active" else ""
            appendLine(
                "<button type=\"button\" id=\"viewer-fs-$token\" class=\"viewer-btn$activeSuffix\">" +
                    "$token%</button>"
            )
        }
        append(provisionalBadgeSpansHtml())
        appendLine("<span class=\"viewer-toolbar-label\">밀도</span>")
        for (profile in DesignPreviewProfile.DISPLAY_PROFILES) {
            val d = profile.densityDpi
            val activeSuffix = if (d == INITIAL_DS) " viewer-btn--active" else ""
            appendLine("<button type=\"button\" id=\"viewer-ds-$d\" class=\"viewer-btn$activeSuffix\">$d</button>")
        }
        appendLine("</div>")
        appendLine("</div>")
    }

    /**
     * 뷰어 CSS — `/* viewer-css:begin */`~`/* viewer-css:end */` 마커 사이에 emit한다.
     *
     * 마커는 게이트(V-5/V-5b)의 스코프 추출 앵커다. 콘텐츠(`.stage`/`.chrome-`/`.viewer-chrome`
     * 선택자를 포함하거나 본문에 `--md-sys-` 선언을 갖는 규칙)를 겨냥하는 규칙은 테마 표시
     * 전환 2건 + 화면 그룹·탭 표시 전환 18건 + 밀도 표시 전환 20건뿐이며 본문은 `display: none;`
     * 만 갖는다 — 콘텐츠 기하·토큰 프로퍼티를 일절 선언하지 않는다. 밀도 축의 `.viewer-scale`
     * 폭 오버라이드 5건은 뷰어 소유 셀렉터(`.viewer-scale`)를 겨냥하므로 이 제약의 대상이 아니다.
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
                "color: #EEEEEE; font: 13px sans-serif; }"
        )
        appendLine(
            ".viewer-toolbar-row { display: flex; align-items: center; gap: 8px; padding: 0 16px; " +
                "height: ${TOOLBAR_ROW_HEIGHT_PX.formatPx()}; }"
        )
        appendLine(".viewer-toolbar-label { opacity: 0.7; margin-left: 8px; }")
        appendLine(
            ".viewer-btn { background: #3A3A3A; color: #EEEEEE; border: 1px solid #555555; " +
                "border-radius: 4px; padding: 6px 12px; font: 13px sans-serif; cursor: pointer; }"
        )
        appendLine(".viewer-btn--active { background: #1976D2; border-color: #1976D2; }")
        appendLine(".viewer-btn--disabled { opacity: 0.4; cursor: default; }")
        appendLine(".viewer-provisional-badge { display: none; margin-left: 8px; color: #FFCC66; }")
        appendLine(".viewer-outer { overflow: hidden; }")
        appendLine(
            ".viewer-scale { transform-origin: 0 0; width: ${DesignPreviewProfile.BASE.frameWidthPx.formatPx()}; }"
        )
        for (profile in DesignPreviewProfile.DISPLAY_PROFILES) {
            appendLine(
                "body.viewer-ds-${profile.densityDpi} .viewer-scale " +
                    "{ width: ${profile.viewerFrameWidthPx().formatPx()}; }"
            )
        }
        appendLine("body.viewer-theme-light .viewer-chrome .stage--dark { display: none; }")
        appendLine("body.viewer-theme-dark .viewer-chrome .stage--light { display: none; }")
        for (rule in groupHideRules()) {
            appendLine(rule)
        }
        for (rule in tabHideRules()) {
            appendLine(rule)
        }
        for (rule in dsHideRules()) {
            appendLine(rule)
        }
        for (rule in provisionalBadgeDisplayRules()) {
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

    /** 밀도 은닉 규칙 20건 (5밀도 순열, D≠E) — `.viewer-chrome` 스코프 positive 기전. */
    private fun dsHideRules(): List<String> = DesignPreviewProfile.DISPLAY_PROFILES.flatMap { selected ->
        DesignPreviewProfile.DISPLAY_PROFILES.filter { it.densityDpi != selected.densityDpi }.map { other ->
            "body.viewer-ds-${selected.densityDpi} .viewer-chrome .stage--ds-${other.densityDpi} " +
                "{ display: none; }"
        }
    }

    // ===== provisional badge(D86=A) — fs 토큰별 미확정 원천 행 수 부기 =====

    /**
     * [fsToken] 에서 [ChromeFontScaleLineCounts] lineCount 가 미확정 원천
     * ([GeometryCellProvenance.DEVICE_PROVISIONAL]·[GeometryCellProvenance.DEVICE_EXTRAPOLATED])
     * 인 행 수 — 생성 시점 census. 뷰어는 이 값을 재계산하지 않는다(브라우저 계산 0, 생성기
     * 산출을 span 문구로 pre-emit 할 뿐이다).
     */
    private fun provisionalRowCountAt(fsToken: Int): Int =
        ChromeFontScaleLineCounts.table.count { (_, cells) ->
            val provenance = cells.getValue(fsToken).provenance
            provenance == GeometryCellProvenance.DEVICE_PROVISIONAL ||
                provenance == GeometryCellProvenance.DEVICE_EXTRAPOLATED
        }

    /**
     * provisional badge span pre-emit(D86=A) — [provisionalRowCountAt] 이 0 을 넘는 fs 토큰
     * (기준점 100 제외 — 기준점은 커밋 리터럴 표시라 표를 소비하지 않는다)마다 "기하 잠정
     * N행 — 실기기 확정 전" 문구의 `<span class="viewer-provisional-badge
     * viewer-provisional-badge--{F}">` 를 emit한다. 기본 표시는 [css] 의
     * `.viewer-provisional-badge { display: none; }` 이고, [provisionalBadgeDisplayRules] 가
     * emit 하는 표시 규칙만이 그 fs 표시 시점에 span 을 드러낸다 — `chrome-badge-fs` positive
     * 기전 선례([DesignPreviewChromeMockupGenerator.badge]/
     * [DesignPreviewHtmlGenerator.buildBadgeFsDisplayRules]) 동형이다. N=0 인 fs 토큰은 span
     * 자체를 emit 하지 않는다 — 하니스 표 patch 진행에 따라 이 span 이 자동으로 줄어든다
     * (재생성 파생, 산문 열거 비의존).
     */
    private fun provisionalBadgeSpansHtml(): String = buildString {
        for (fontScale in DesignPreviewProfile.FONT_SCALES) {
            val token = fontScale.toFontScaleToken()
            if (token == DesignPreviewProfile.BASE_FONT_SCALE.toFontScaleToken()) continue
            val n = provisionalRowCountAt(token)
            if (n == 0) continue
            append(provisionalBadgeSpanLine(token, n))
        }
    }

    /**
     * provisional badge span 한 줄의 emit 형식(internal — [DesignPreviewGeometryEngineProvenanceGateTest]
     * 의 positive-경로 검출력 축이 합성 [n] 값으로 이 함수를 직접 호출해 형식을 검증한다). 실
     * `ChromeFontScaleLineCounts` 표가 현재 21행 전건 확정이라(N=0) [provisionalBadgeSpansHtml]
     * 만으로는 N>0 분기가 실행되지 않는다 — 이 함수를 분리해 두면 표 데이터와 무관하게 형식
     * 자체의 회귀를 잡을 수 있다(같은 함수를 생산 경로와 테스트가 공유 — replica 아님).
     */
    internal fun provisionalBadgeSpanLine(fsToken: Int, n: Int): String =
        "<span class=\"viewer-provisional-badge viewer-provisional-badge--$fsToken\">" +
            "기하 잠정 ${n}행 — 실기기 확정 전</span>\n"

    /**
     * provisional badge positive 표시 규칙 — [provisionalBadgeSpansHtml] 이 실제로 emit 한 fs
     * 토큰(N>0)마다 정확히 하나씩, `body.viewer-fs-{F}` 표시 시점에만 그 span 을 드러낸다.
     * span 이 emit 되지 않은 fs 토큰(N=0)은 대응 규칙도 emit 하지 않는다(emit/실측 상호 정합).
     */
    private fun provisionalBadgeDisplayRules(): List<String> =
        DesignPreviewProfile.FONT_SCALES.mapNotNull { fontScale ->
            val token = fontScale.toFontScaleToken()
            if (token == DesignPreviewProfile.BASE_FONT_SCALE.toFontScaleToken()) return@mapNotNull null
            if (provisionalRowCountAt(token) == 0) return@mapNotNull null
            provisionalBadgeDisplayRule(token)
        }

    /**
     * provisional badge 표시 규칙 한 줄의 emit 형식(internal — [provisionalBadgeSpanLine] 과
     * 동일 이유로 분리, [DesignPreviewGeometryEngineProvenanceGateTest] 의 positive-경로
     * 검출력 축이 직접 호출한다).
     */
    internal fun provisionalBadgeDisplayRule(fsToken: Int): String =
        "body.viewer-fs-$fsToken .viewer-provisional-badge--$fsToken { display: inline; }"

    /** `FRAME` 스크립트 맵 리터럴 — 밀도별 `[width, height]` 쌍([DesignPreviewDisplayProfile.viewerFrameWidthPx]/[DesignPreviewDisplayProfile.viewerFrameHeightPx]). */
    private fun frameMapEntries(): String = DesignPreviewProfile.DISPLAY_PROFILES.joinToString(", ") { profile ->
        "'${profile.densityDpi}': [${profile.viewerFrameWidthPx().formatDecimal(2)}, " +
            "${profile.viewerFrameHeightPx().formatDecimal(2)}]"
    }

    /**
     * `</body>` 직전 두 스크립트 블록 중 뒤쪽 — 뷰어 스크립트 블록(앞쪽은 콘텐츠 소속
     * `geometry-engine` 블록이며, 뷰어 `setFs` 가 그 엔진 전역을 참조하므로 로드 순서상
     * 엔진 블록이 선행한다).
     *
     * 상태는 `theme`(light/dark/both, 초기 light)·`zoom`(fit/1/0.5/0.33, 초기 fit)·
     * `group`(all/toolbar/library/overlays, 초기 all)·`tab`(all/home/draw/insert/layout,
     * 초기 all)·`ds`(240/280/320/360/420, 초기 280)·`fs`(80~200 9단계, 초기 100) 여섯
     * 변수다. 여섯 축은 각자 독립 body 클래스 + `display: none` 규칙이라 규칙 곱 없이 CSS
     * cascade 로 합성된다. DOM 조회는 `getElementById` 로 `viewer-` 접두 id만 사용하고, DOM
     * 변경은 `body.classList`(테마·그룹·탭·밀도·폰트 스케일 마커)와 `#viewer-outer`/
     * `#viewer-scale` 의 `style`, 툴바 버튼의 `classList` 뿐이다 — 콘텐츠 마크업에는 id가 없어
     * 이 스크립트 자신은 콘텐츠 노드에 도달할 경로가 없다. 유일한 예외는 `setFs` 말미의
     * `DocunoteGeometryEngine.apply(f)` 호출이다 — 기하 적용은 콘텐츠 소속 엔진(positional
     * order-manifest 서수 주소화)에 위임하고, 이 뷰어 스크립트는 그 fs 토큰만 전달할 뿐 콘텐츠 노드를 직접
     * 조회·조작하지 않는다(UDQ-8=A — 무보호 호출, 엔진 부재·예외 시 `setFs` 전체가 즉시
     * 실패해 값 층 단독 전환 상태가 구조적으로 발생하지 않는다).
     *
     * 탭 선택기는 화면 그룹이 Toolbar 일 때만 활성이다 — `setTab` 은 진입에서 그룹이
     * Toolbar 가 아니면 즉시 반환하고, `setGroup` 은 매 호출마다 탭을 `all` 로 리셋한다
     * (다른 그룹 열람 후 Toolbar 로 복귀하면 항상 탭 필터가 해제된 9변형 전체가 보인다).
     * `ds`/`fs` 는 화면 그룹·탭과 달리 비종속 축이라 disabled 게이팅·상호 리셋이 없다 — 어느
     * group/theme/tab 상태에서도 유효하고, 서로도 리셋하지 않는다.
     *
     * `apply()` 는 현재 `ds` 값에 대응하는 `FRAME[ds]` 항목으로 fit 배율·프레임 표시 크기를
     * 산출한다 — 밀도 전환마다 프레임 물리 치수가 바뀌므로 고정 상수가 아니라 맵 조회다.
     */
    fun scriptHtml(): String {
        val toolbarH = BODY_PADDING_TOP_PX.formatDecimal(2)
        val pad = ZOOM_FIT_PAD_PX.formatDecimal(2)
        val fsTokens = DesignPreviewProfile.FONT_SCALES.map { it.toFontScaleToken() }
        val dsTokens = DesignPreviewProfile.DISPLAY_PROFILES.map { it.densityDpi }
        return buildString {
            appendLine("<script id=\"viewer-script\">")
            appendLine("(function () {")
            appendLine("  var FRAME = { ${frameMapEntries()} };")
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
            appendLine("  var ds = '$INITIAL_DS';")
            appendLine("  var fs = '$INITIAL_FS';")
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
            appendLine("  var dsButtons = {")
            for ((index, token) in dsTokens.withIndex()) {
                val comma = if (index == dsTokens.lastIndex) "" else ","
                appendLine("    '$token': document.getElementById('viewer-ds-$token')$comma")
            }
            appendLine("  };")
            appendLine("  var fsButtons = {")
            for ((index, token) in fsTokens.withIndex()) {
                val comma = if (index == fsTokens.lastIndex) "" else ","
                appendLine("    '$token': document.getElementById('viewer-fs-$token')$comma")
            }
            appendLine("  };")
            appendLine("  function apply() {")
            appendLine("    var k;")
            appendLine("    var frame = FRAME[ds];")
            appendLine("    var frameW = frame[0];")
            appendLine("    var frameH = frame[1];")
            appendLine("    if (zoom === 'fit') {")
            appendLine(
                "      k = Math.min((window.innerWidth - PAD) / frameW, " +
                    "(window.innerHeight - TOOLBAR_H - PAD) / frameH, 1);"
            )
            appendLine("    } else {")
            appendLine("      k = Math.min(zoom, 1);")
            appendLine("    }")
            appendLine("    scaleEl.style.transform = 'scale(' + k + ')';")
            appendLine("    outerEl.style.width = (frameW * k) + 'px';")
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
            appendLine("  function setDs(d) {")
            appendLine("    Object.keys(dsButtons).forEach(function (key) {")
            appendLine("      document.body.classList.remove('viewer-ds-' + key);")
            appendLine("    });")
            appendLine("    document.body.classList.add('viewer-ds-' + d);")
            appendLine("    ds = d;")
            appendLine("    Object.keys(dsButtons).forEach(function (key) {")
            appendLine("      dsButtons[key].classList.toggle('viewer-btn--active', key === d);")
            appendLine("    });")
            appendLine("    apply();")
            appendLine("  }")
            appendLine("  function setFs(f) {")
            appendLine("    Object.keys(fsButtons).forEach(function (key) {")
            appendLine("      document.body.classList.remove('viewer-fs-' + key);")
            appendLine("    });")
            appendLine("    document.body.classList.add('viewer-fs-' + f);")
            appendLine("    fs = f;")
            appendLine("    Object.keys(fsButtons).forEach(function (key) {")
            appendLine("      fsButtons[key].classList.toggle('viewer-btn--active', key === f);")
            appendLine("    });")
            appendLine("    apply();")
            appendLine("    DocunoteGeometryEngine.apply(f);")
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
            appendLine("  Object.keys(dsButtons).forEach(function (key) {")
            appendLine("    dsButtons[key].addEventListener('click', function () { setDs(key); });")
            appendLine("  });")
            appendLine("  Object.keys(fsButtons).forEach(function (key) {")
            appendLine("    fsButtons[key].addEventListener('click', function () { setFs(key); });")
            appendLine("  });")
            appendLine("  window.addEventListener('resize', apply);")
            appendLine("  setTheme('light');")
            appendLine("  setZoom('fit');")
            appendLine("  setGroup('all');")
            appendLine("  setDs('$INITIAL_DS');")
            appendLine("  setFs('$INITIAL_FS');")
            appendLine("})();")
            appendLine("</script>")
        }
    }
}
