package com.starpiece.docunote.presentation.compose.preview

import androidx.compose.ui.graphics.toArgb
import com.starpiece.docunote.domain.handwriting.model.HighlighterColors
import com.starpiece.docunote.domain.handwriting.model.PenColors
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.library.naming.DefaultFileNameGeneratorImpl
import com.starpiece.docunote.domain.shape.model.FillType
import com.starpiece.docunote.domain.shape.model.LineDash
import com.starpiece.docunote.domain.shape.model.LineStyle
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.presentation.compose.toolbar.ShapeColors
import com.starpiece.docunote.presentation.compose.toolbar.TextColors

/**
 * [DesignPreviewHtmlGenerator] 가 emit 한 CSS 커스텀 프로퍼티
 * (`--md-sys-color-*`/`--md-sys-typescale-*`/`--md-sys-shape-corner-*`)를 `var(...)` 참조로
 * 소비해 chrome 화면 목업(Editor AppBar · Toolbar 4탭 · Library 화면/카드/빈 상태 ·
 * 다이얼로그·Snackbar·선택 element 메뉴)을 고정 스테이지 HTML 로 조립합니다.
 *
 * 본 오브젝트는 새 CSS 변수를 emit 하지 않습니다 — 색·타이포·모양 값은 전부
 * [DesignPreviewHtmlGenerator] 가 이미 반사한 값을 참조만 합니다. 콘텐츠 색 스와치는
 * 실 팔레트 SSoT([PenColors]/[TextColors]/[ShapeColors])에서 직접 read 합니다(수동 전사 배제).
 * 좌표·치수·폰트 크기는 실제 chrome 레이아웃 치수(Toolbar 240dp, 페이지 썸네일 패널 120dp 등,
 * `EditorScreen`/`LibraryScreen` 실측)의 dp/sp 값을 [DesignPreviewProfile] 단일 배율
 * `s = 1.75` 로 절대 px 에 사상합니다(Preview 규약 C1/C2). 배치는 절대 위치만 사용하고,
 * 고정 leaf 박스 내부의 단일 콘텐츠 센터링 외에는 flex 신축을 쓰지 않습니다(C4). 좌표 기준
 * 공간은 요소마다 다르다 — 프레임(스테이지 컨테이너) 직속 요소는 프레임 기준 좌표를, positioned
 * 컨테이너(Toolbar 패널 등) 내부의 자식은 그 컨테이너 기준의 상대 좌표를 갖는다(Contract C1).
 *
 * 각 스테이지의 콘텐츠는 [ChromeStageVariant] 로 구분되고 [stageContent] 가 이를 조립한다 —
 * [generate] 는 전체 변형을 순회해 Light/Dark 쌍으로 배치할 뿐, 변형별 조립 로직 자체는
 * [stageContent] 단일 지점에 있다. 탭 콘텐츠 상태 parity 오라클([ChromeTabMockupParityTest])이
 * 소비하는 문자열도 동일한 [stageContent] 이므로 오라클과 emit 경로가 같은 함수를 공유한다.
 */
object DesignPreviewChromeMockupGenerator {

    // ===== 레이아웃 치수 (dp, 실 chrome 코드 치수 반영) =====

    private const val THUMB_PANEL_WIDTH_DP = 120.0
    private const val TOOLBAR_WIDTH_DP = 240.0
    private val CANVAS_WIDTH_DP =
        DesignPreviewProfile.LOGICAL_WIDTH_DP - THUMB_PANEL_WIDTH_DP - TOOLBAR_WIDTH_DP
    private val TOOLBAR_LEFT_DP = DesignPreviewProfile.LOGICAL_WIDTH_DP - TOOLBAR_WIDTH_DP
    private val FULL_HEIGHT_DP = DesignPreviewProfile.LOGICAL_HEIGHT_DP

    /** M3 small TopAppBar ContainerHeight 실측 미러 — Editor 밴드 + LIBRARY 계열 공유 (SSoT hoist). */
    private const val APPBAR_HEIGHT_DP = 64.0

    /** Editor 3패널 시작 y — AppBar 밴드 하단. */
    private val EDITOR_PANEL_TOP_DP = APPBAR_HEIGHT_DP

    /** Editor 3패널 높이 — 전고 − AppBar 밴드 (1056 − 64 = 992). */
    private val EDITOR_PANEL_HEIGHT_DP = FULL_HEIGHT_DP - APPBAR_HEIGHT_DP

    private const val TAB_ROW_HEIGHT_DP = 48.0
    private const val PANEL_PADDING_DP = 16.0

    /** Toolbar 패널-상대 콘텐츠 기점 x(패널 좌측 패딩) — [Cursor] 가 이 값을 기준으로 emit 한다. */
    private val CONTENT_LEFT_DP = PANEL_PADDING_DP
    private val CONTENT_WIDTH_DP = TOOLBAR_WIDTH_DP - 2 * PANEL_PADDING_DP

    private const val LABEL_HEIGHT_DP = 20.0
    private const val LABEL_GAP_DP = 6.0
    private const val CONTROL_HEIGHT_DP = 40.0
    private const val SECTION_GAP_DP = 16.0
    private const val SWATCH_SIZE_DP = 28.0
    private const val ICON_BUTTON_SIZE_DP = 40.0
    private const val DIVIDER_HEIGHT_DP = 1.0

    // ===== 콘텐츠 색 팔레트 (실 SSoT 객체 직접 read — 수동 전사 금지) =====

    private val PEN_SWATCH_HEXES = PenColors.ALL.map { it.cssHex() }
    private val LINE_SWATCH_HEXES = ShapeColors.LINE_PALETTE.map { it.cssHex() }
    private val FILL_SWATCH_HEXES = ShapeColors.FILL_PALETTE.map { it.cssHex() }
    private val TEXT_SWATCH_HEX_ROWS = TextColors.palette.map { row -> row.map { it.toArgb().cssHex() } }
    private val HIGHLIGHTER_SWATCH_RGBAS = HighlighterColors.ALL.map { it.cssRgba() }

    // ===== 목업 badge 라벨 (테마 역할과 무관한 주석 — 고정 반투명 배지) =====

    private fun StringBuilder.badge(text: String) {
        appendLine(
            "<div class=\"chrome-badge\" style=\"top:${8.0.px()};left:${8.0.px()};\">$text</div>"
        )
    }

    /** 실 Slider 의 `valueRange` 대비 [value] 의 fraction(0.0~1.0) — thumb/fill 위치 산식 SSoT. */
    private fun sliderFraction(value: Double, min: Double, max: Double): Double =
        (value - min) / (max - min)

    /** SegmentedButton 항목 하나 — 선택 시 체크마크, 비선택 시 [inactiveGlyph] 접두(있는 경우)로 emit. */
    private data class SegItem(val label: String, val selected: Boolean, val inactiveGlyph: String? = null)

    // ===== 공개 API =====

    /** chrome 목업 스테이지의 종류 — [stageContent] 가 각 항목을 실제 HTML 로 조립한다. */
    enum class ChromeStageVariant(val badge: String) {
        HOME_DEFAULT("Toolbar + HOME 탭"),
        DRAW_DEFAULT("Toolbar + DRAW 탭"),
        DRAW_HIGHLIGHTER("Toolbar + DRAW 탭 — 형광펜"),
        DRAW_ERASER("Toolbar + DRAW 탭 — 지우개"),
        INSERT_DEFAULT("Toolbar + INSERT 탭"),
        INSERT_SOLID_FILL("Toolbar + INSERT 탭 — 단색 채우기"),
        INSERT_IMAGE_SELECTED("Toolbar + INSERT 탭 — 이미지 선택"),
        LAYOUT_DEFAULT("Toolbar + LAYOUT 탭"),
        LAYOUT_CUSTOM_MARGIN("Toolbar + LAYOUT 탭 — 사용자 정의 여백"),
        LIBRARY("Library 화면"),
        LIBRARY_EMPTY("Library 빈 상태"),
        OVERLAYS("다이얼로그 · Snackbar · 선택 메뉴")
    }

    /**
     * [variant] 가 속한 뷰어 표시 그룹·탭 마커 클래스를 emit 한다 — `stagePair` 가 이 값을
     * `<section>` 의 `stage--light|dark` 뒤에 덧붙인다(뷰어 2단 선택기 은닉 규칙 앵커).
     *
     * `when` 은 else 없는 완전 분기다 — [ChromeStageVariant] 에 항목이 추가되면 이 사상이
     * 누락된 채로는 컴파일이 되지 않는다(조용한 오필터 차단).
     */
    private fun stageMarkerClasses(variant: ChromeStageVariant): String = when (variant) {
        ChromeStageVariant.HOME_DEFAULT -> "stage--group-toolbar stage--tab-home"
        ChromeStageVariant.DRAW_DEFAULT,
        ChromeStageVariant.DRAW_HIGHLIGHTER,
        ChromeStageVariant.DRAW_ERASER -> "stage--group-toolbar stage--tab-draw"
        ChromeStageVariant.INSERT_DEFAULT,
        ChromeStageVariant.INSERT_SOLID_FILL,
        ChromeStageVariant.INSERT_IMAGE_SELECTED -> "stage--group-toolbar stage--tab-insert"
        ChromeStageVariant.LAYOUT_DEFAULT,
        ChromeStageVariant.LAYOUT_CUSTOM_MARGIN -> "stage--group-toolbar stage--tab-layout"
        ChromeStageVariant.LIBRARY,
        ChromeStageVariant.LIBRARY_EMPTY -> "stage--group-library"
        ChromeStageVariant.OVERLAYS -> "stage--group-overlays"
    }

    /** [variant] 하나의 스테이지 콘텐츠(배지 제외, `<section>` 내부) 를 HTML 로 emit 한다. */
    fun stageContent(variant: ChromeStageVariant): String = when (variant) {
        ChromeStageVariant.HOME_DEFAULT -> editorShell(ChromeTab.HOME, homeTabContent())
        ChromeStageVariant.DRAW_DEFAULT -> editorShell(ChromeTab.DRAW, drawTabContent())
        ChromeStageVariant.DRAW_HIGHLIGHTER ->
            editorShell(ChromeTab.DRAW, drawTabContent(PenConfig().withPenType(PenType.HIGHLIGHTER)))
        ChromeStageVariant.DRAW_ERASER ->
            editorShell(ChromeTab.DRAW, drawTabContent(PenConfig().withPenType(PenType.ERASER)))
        ChromeStageVariant.INSERT_DEFAULT -> editorShell(ChromeTab.INSERT, insertTabContent())
        ChromeStageVariant.INSERT_SOLID_FILL -> editorShell(
            ChromeTab.INSERT,
            insertTabContent(shapeStyle = ShapeStyle.DEFAULT.withFillType(FillType.SOLID), selectedShapeIndex = 1)
        )
        ChromeStageVariant.INSERT_IMAGE_SELECTED -> editorShell(
            ChromeTab.INSERT,
            insertTabContent(selectedImageStyle = ImageStyle(border = LineStyle()))
        )
        ChromeStageVariant.LAYOUT_DEFAULT -> editorShell(ChromeTab.LAYOUT, layoutTabContent())
        ChromeStageVariant.LAYOUT_CUSTOM_MARGIN ->
            editorShell(ChromeTab.LAYOUT, layoutTabContent(customMargin = true))
        ChromeStageVariant.LIBRARY -> libraryScreen()
        ChromeStageVariant.LIBRARY_EMPTY -> libraryEmptyState()
        ChromeStageVariant.OVERLAYS -> dialogsAndOverlays()
    }

    /** chrome 목업 전용 CSS 규칙(기존 [DesignPreviewHtmlGenerator] CSS 변수만 참조, 신규 변수 없음). */
    fun css(): String = buildString {
        appendLine(".chrome-badge {")
        appendLine("  position: absolute; z-index: 10; padding: ${4.0.px()} ${10.0.px()}; border-radius: 999px;")
        appendLine("  background: rgba(0,0,0,0.55); color: #fff; font-size: ${13.0.px()}; font-weight: 700;")
        appendLine("}")
        appendLine(".chrome-panel { position: absolute; top: 0; box-sizing: border-box; }")
        appendLine(
            "/* Editor 3패널 인스턴스는 인라인 top(AppBar 밴드 높이 오프셋)으로 이 top:0 을 " +
                "오버라이드한다. */"
        )
        appendLine(
            ".chrome-thumb { background: var(--md-sys-color-surface); " +
                "border-right: ${1.0.px()} solid var(--md-sys-color-outline-variant); }"
        )
        appendLine(
            ".chrome-thumb-page { position: absolute; box-sizing: border-box; " +
                "background: var(--md-sys-color-surface-container-highest); " +
                "color: var(--md-sys-color-on-surface-variant); " +
                "border: ${1.0.px()} solid var(--md-sys-color-outline-variant); " +
                "border-radius: var(--md-sys-shape-corner-extra-small); " +
                "display: flex; align-items: center; justify-content: center; font-size: ${13.0.px()}; }"
        )
        appendLine(
            ".chrome-canvas { background: var(--md-sys-color-background); " +
                "color: var(--md-sys-color-on-surface-variant); " +
                "display: flex; align-items: center; justify-content: center; font-size: ${18.0.px()}; }"
        )
        appendLine(".chrome-toolbar { background: var(--md-sys-color-surface); }")
        appendLine(
            ".chrome-tab { position: absolute; top: 0; box-sizing: border-box; text-align: center; " +
                "font-size: ${13.0.px()}; font-weight: 700; display: flex; align-items: center; " +
                "justify-content: center; }"
        )
        appendLine(
            ".chrome-tab--active { color: var(--md-sys-color-primary); " +
                "border-bottom: ${3.0.px()} solid var(--md-sys-color-primary); }"
        )
        appendLine(".chrome-tab--inactive { color: var(--md-sys-color-on-surface-variant); }")
        appendLine(
            ".chrome-label { position: absolute; box-sizing: border-box; " +
                "color: var(--md-sys-color-on-surface-variant); font-size: ${12.0.px()}; font-weight: 700; }"
        )
        appendLine(
            ".chrome-sublabel { position: absolute; box-sizing: border-box; " +
                "color: var(--md-sys-color-on-surface-variant); font-size: ${11.0.px()}; }"
        )
        appendLine(
            ".chrome-value { position: absolute; box-sizing: border-box; " +
                "color: var(--md-sys-color-on-surface); font-size: ${13.0.px()}; }"
        )
        appendLine(
            ".chrome-outlined-btn { position: absolute; box-sizing: border-box; " +
                "border: ${1.0.px()} solid var(--md-sys-color-outline); " +
                "border-radius: var(--md-sys-shape-corner-large); " +
                "color: var(--md-sys-color-primary); background: transparent; " +
                "display: flex; align-items: center; justify-content: center; font-size: ${13.0.px()}; }"
        )
        appendLine(
            ".chrome-shape-btn { position: absolute; box-sizing: border-box; " +
                "border-radius: var(--md-sys-shape-corner-small); " +
                "border: ${1.0.px()} solid var(--md-sys-color-outline); " +
                "background: var(--md-sys-color-surface); color: var(--md-sys-color-on-surface); " +
                "display: flex; align-items: center; justify-content: center; font-size: ${13.0.px()}; }"
        )
        appendLine(
            ".chrome-shape-btn--selected { border: ${2.0.px()} solid var(--md-sys-color-primary); " +
                "background: var(--md-sys-color-primary-container); " +
                "color: var(--md-sys-color-on-primary-container); }"
        )
        appendLine(
            ".chrome-divider { position: absolute; box-sizing: border-box; " +
                "background: var(--md-sys-color-outline-variant); }"
        )
        appendLine(
            ".chrome-segmented { position: absolute; box-sizing: border-box; " +
                "border-radius: var(--md-sys-shape-corner-large); overflow: hidden; " +
                "border: ${1.0.px()} solid var(--md-sys-color-outline); }"
        )
        appendLine(
            ".chrome-segment { position: absolute; box-sizing: border-box; display: flex; " +
                "align-items: center; justify-content: center; " +
                "font-size: ${12.0.px()}; border-left: ${1.0.px()} solid var(--md-sys-color-outline); " +
                "color: var(--md-sys-color-on-surface); }"
        )
        appendLine(".chrome-segment:first-child { border-left: none; }")
        appendLine(
            ".chrome-segment--selected { background: var(--md-sys-color-secondary-container); " +
                "color: var(--md-sys-color-on-secondary-container); font-weight: 700; }"
        )
        appendLine(
            ".chrome-swatch { position: absolute; box-sizing: border-box; border-radius: 50%; " +
                "border: ${1.0.px()} solid var(--md-sys-color-outline); }"
        )
        appendLine(
            ".chrome-swatch--selected { box-shadow: 0 0 0 ${2.0.px()} var(--md-sys-color-surface), " +
                "0 0 0 ${4.0.px()} var(--md-sys-color-primary); }"
        )
        appendLine(
            ".chrome-icon-btn { position: absolute; box-sizing: border-box; border-radius: 50%; " +
                "display: flex; align-items: center; justify-content: center; font-size: ${16.0.px()}; " +
                "color: var(--md-sys-color-on-surface); }"
        )
        // 0.38 = M3 IconButtonTokens.DisabledIconOpacity 실측 미러 — disabled 아이콘 시각(D39).
        appendLine(".chrome-icon-btn--disabled { opacity: 0.38; }")
        appendLine(
            ".chrome-slider-track { position: absolute; box-sizing: border-box; " +
                "background: var(--md-sys-color-surface-variant); border-radius: 999px; }"
        )
        appendLine(
            ".chrome-slider-fill { position: absolute; box-sizing: border-box; " +
                "background: var(--md-sys-color-primary); border-radius: 999px; }"
        )
        appendLine(
            ".chrome-slider-thumb { position: absolute; box-sizing: border-box; border-radius: 50%; " +
                "background: var(--md-sys-color-primary); }"
        )
        appendLine(
            ".chrome-switch-track { position: absolute; box-sizing: border-box; border-radius: 999px; " +
                "border: ${2.0.px()} solid var(--md-sys-color-outline); }"
        )
        appendLine(
            ".chrome-switch-track--on { background: var(--md-sys-color-primary); " +
                "border-color: var(--md-sys-color-primary); }"
        )
        appendLine(
            ".chrome-switch-track--off { background: var(--md-sys-color-surface-variant); }"
        )
        appendLine(
            ".chrome-switch-thumb { position: absolute; box-sizing: border-box; border-radius: 50%; " +
                "background: var(--md-sys-color-outline); }"
        )
        appendLine(
            ".chrome-switch-thumb--on { background: var(--md-sys-color-on-primary); }"
        )
        appendLine(
            ".chrome-textfield { position: absolute; box-sizing: border-box; " +
                "border: ${1.0.px()} solid var(--md-sys-color-outline); " +
                "border-radius: var(--md-sys-shape-corner-extra-small); " +
                "color: var(--md-sys-color-on-surface); font-size: ${13.0.px()}; " +
                "display: flex; align-items: center; padding: 0 ${10.0.px()}; }"
        )
        appendLine(
            ".chrome-dropdown { position: absolute; box-sizing: border-box; " +
                "border: ${1.0.px()} solid var(--md-sys-color-outline); " +
                "border-radius: var(--md-sys-shape-corner-extra-small); " +
                "color: var(--md-sys-color-on-surface); font-size: ${13.0.px()}; " +
                "display: flex; align-items: center; padding: 0 ${10.0.px()}; }"
        )
        appendLine(
            ".chrome-appbar { position: absolute; box-sizing: border-box; top: 0; left: 0; " +
                "background: var(--md-sys-color-surface); color: var(--md-sys-color-on-surface); " +
                "display: flex; align-items: center; }"
        )
        appendLine(
            ".chrome-fab { position: absolute; box-sizing: border-box; border-radius: " +
                "var(--md-sys-shape-corner-large); background: var(--md-sys-color-primary-container); " +
                "color: var(--md-sys-color-on-primary-container); display: flex; align-items: center; " +
                "justify-content: center; font-size: ${28.0.px()}; " +
                "box-shadow: 0 ${2.0.px()} ${6.0.px()} rgba(0,0,0,0.3); }"
        )
        appendLine(
            ".chrome-card { position: absolute; box-sizing: border-box; " +
                "background: var(--md-sys-color-surface); color: var(--md-sys-color-on-surface); " +
                "border-radius: var(--md-sys-shape-corner-medium); overflow: hidden; " +
                "box-shadow: 0 ${1.0.px()} ${3.0.px()} rgba(0,0,0,0.3); }"
        )
        appendLine(
            ".chrome-card-thumb { position: absolute; box-sizing: border-box; top: 0; left: 0; " +
                "background: var(--md-sys-color-surface-variant); }"
        )
        appendLine(
            ".chrome-card-meta { position: absolute; box-sizing: border-box; left: 0; right: 0; " +
                "padding: 0 ${8.0.px()}; font-size: ${12.0.px()}; }"
        )
        appendLine(
            ".chrome-dialog-scrim { position: absolute; box-sizing: border-box; " +
                "background: rgba(0,0,0,0.4); }"
        )
        appendLine(
            ".chrome-dialog { position: absolute; box-sizing: border-box; " +
                "background: var(--md-sys-color-surface); color: var(--md-sys-color-on-surface); " +
                "border-radius: var(--md-sys-shape-corner-extra-large); padding: ${20.0.px()}; " +
                "box-shadow: 0 ${4.0.px()} ${12.0.px()} rgba(0,0,0,0.4); }"
        )
        appendLine(
            ".chrome-dialog-title { font-size: ${18.0.px()}; font-weight: 700; " +
                "margin: 0 0 ${12.0.px()} 0; }"
        )
        appendLine(
            ".chrome-dialog-text { font-size: ${13.0.px()}; line-height: 1.5; " +
                "margin: 0 0 ${16.0.px()} 0; }"
        )
        appendLine(
            ".chrome-dialog-field { border: ${1.0.px()} solid var(--md-sys-color-outline); " +
                "border-radius: var(--md-sys-shape-corner-extra-small); padding: ${8.0.px()} ${10.0.px()}; " +
                "font-size: ${13.0.px()}; margin-bottom: ${16.0.px()}; color: var(--md-sys-color-on-surface); }"
        )
        appendLine(
            ".chrome-dialog-actions { text-align: right; }"
        )
        appendLine(
            ".chrome-textbutton { display: inline-block; color: var(--md-sys-color-primary); " +
                "font-size: ${13.0.px()}; font-weight: 700; padding: ${8.0.px()} ${12.0.px()}; " +
                "margin-left: ${8.0.px()}; }"
        )
        appendLine(".chrome-textbutton--error { color: var(--md-sys-color-error); }")
        appendLine(
            ".chrome-snackbar { position: absolute; box-sizing: border-box; " +
                "background: var(--md-sys-color-inverse-surface); " +
                "color: var(--md-sys-color-inverse-on-surface); " +
                "border-radius: var(--md-sys-shape-corner-extra-small); " +
                "display: flex; align-items: center; padding: 0 ${16.0.px()}; font-size: ${13.0.px()}; " +
                "box-shadow: 0 ${2.0.px()} ${6.0.px()} rgba(0,0,0,0.3); }"
        )
        appendLine(
            ".chrome-menu { position: absolute; box-sizing: border-box; " +
                "background: var(--md-sys-color-surface); color: var(--md-sys-color-on-surface); " +
                "border-radius: var(--md-sys-shape-corner-medium); " +
                "box-shadow: 0 ${2.0.px()} ${8.0.px()} rgba(0,0,0,0.35); overflow: hidden; }"
        )
        appendLine(
            ".chrome-menu-item { display: flex; align-items: center; padding: 0 ${14.0.px()}; " +
                "font-size: ${13.0.px()}; }"
        )
        appendLine(".chrome-menu-item--error { color: var(--md-sys-color-error); }")
    }

    /** 12개 chrome 목업 스테이지 쌍(Light/Dark 24 섹션)을 HTML 로 emit 한다. */
    fun generate(): String = buildString {
        for (variant in ChromeStageVariant.entries) {
            append(stagePair(variant))
        }
    }

    // ===== 스테이지 프레임 조립 =====

    private enum class ChromeTab(val label: String) {
        HOME("HOME"), DRAW("DRAW"), INSERT("INSERT"), LAYOUT("LAYOUT")
    }

    /**
     * [variant] 하나의 Light/Dark 스테이지 쌍을 emit 한다 — `stage--light|dark` 뒤에
     * [stageMarkerClasses] 가 사상한 화면 그룹·탭 마커를 이어붙인다(뷰어 은닉 규칙이
     * `.stage--group-*`/`.stage--tab-*` 로 이 스테이지를 겨냥한다).
     */
    private fun stagePair(variant: ChromeStageVariant): String = buildString {
        val content = stageContent(variant)
        val markers = stageMarkerClasses(variant)
        appendLine(
            "<section class=\"stage stage--light $markers\" " +
                "style=\"background: var(--md-sys-color-background);\">"
        )
        badge(variant.badge)
        append(content)
        appendLine("</section>")
        appendLine(
            "<section class=\"stage stage--dark $markers\" " +
                "style=\"background: var(--md-sys-color-background);\">"
        )
        badge(variant.badge)
        append(content)
        appendLine("</section>")
    }

    // ===== Editor AppBar + Toolbar 4탭 — 전체 Editor chrome shell =====

    /**
     * Editor AppBar 밴드 하나를 단일 중첩 subtree(단일 [appendLine])로 emit 한다 — 뒤로가기 ·
     * title("새 문서", 실 SSoT [DefaultFileNameGeneratorImpl] 직접 read) · Undo/Redo(disabled) ·
     * 더보기. 저장 spinner 는 도달 불가 상태라 미표현, overflow 메뉴는 default 닫힘이라 미표현.
     */
    private fun editorAppBar(): String = buildString {
        val displayName = DefaultFileNameGeneratorImpl().generateDefault(emptyList())
        val appbarPaddingDp = 4.0
        val touchTargetDp = 48.0 // M3 아이콘 버튼 최소 터치 타깃(시각 크기 ICON_BUTTON_SIZE_DP 40dp 보다 큼)
        val navTop = (APPBAR_HEIGHT_DP - ICON_BUTTON_SIZE_DP) / 2.0
        val navLeft = appbarPaddingDp + (touchTargetDp - ICON_BUTTON_SIZE_DP) / 2.0
        val titleLeft = appbarPaddingDp + touchTargetDp
        val titleTop = (APPBAR_HEIGHT_DP - 28.0) / 2.0
        // trailing 산식 — k=0 overflow, 1 Redo, 2 Undo (우단 기준, 프레임 폭 SSoT 직접 참조).
        fun trailingLeft(k: Int): Double =
            DesignPreviewProfile.LOGICAL_WIDTH_DP - appbarPaddingDp - (k + 1) * touchTargetDp +
                (touchTargetDp - ICON_BUTTON_SIZE_DP) / 2.0

        appendLine(
            "<div class=\"chrome-appbar\" style=\"width:${DesignPreviewProfile.LOGICAL_WIDTH_DP.px()}; " +
                "height:${APPBAR_HEIGHT_DP.px()};\">" +
                "<div class=\"chrome-icon-btn\" style=\"left:${navLeft.px()}; top:${navTop.px()}; " +
                "width:${ICON_BUTTON_SIZE_DP.px()}; height:${ICON_BUTTON_SIZE_DP.px()};\">←</div>" +
                "<div class=\"chrome-value\" style=\"left:${titleLeft.px()}; top:${titleTop.px()}; " +
                "font-size: var(--md-sys-typescale-title-large-size); " +
                "line-height: var(--md-sys-typescale-title-large-line-height); " +
                "font-weight: var(--md-sys-typescale-title-large-weight);\">$displayName</div>" +
                "<div class=\"chrome-icon-btn chrome-icon-btn--disabled\" style=\"left:${trailingLeft(2).px()}; " +
                "top:${navTop.px()}; width:${ICON_BUTTON_SIZE_DP.px()}; height:${ICON_BUTTON_SIZE_DP.px()}; " +
                "color: var(--md-sys-color-on-surface-variant);\">↶</div>" +
                "<div class=\"chrome-icon-btn chrome-icon-btn--disabled\" style=\"left:${trailingLeft(1).px()}; " +
                "top:${navTop.px()}; width:${ICON_BUTTON_SIZE_DP.px()}; height:${ICON_BUTTON_SIZE_DP.px()}; " +
                "color: var(--md-sys-color-on-surface-variant);\">↷</div>" +
                "<div class=\"chrome-icon-btn\" style=\"left:${trailingLeft(0).px()}; top:${navTop.px()}; " +
                "width:${ICON_BUTTON_SIZE_DP.px()}; height:${ICON_BUTTON_SIZE_DP.px()}; " +
                "color: var(--md-sys-color-on-surface-variant);\">⋮</div>" +
                "</div>"
        )
    }

    private fun editorShell(activeTab: ChromeTab, tabContentHtml: String): String = buildString {
        // AppBar 밴드 (full-width, 높이 64dp) — 시각 순서상 3패널보다 선두에 emit.
        append(editorAppBar())

        // 좌측: 페이지 썸네일 패널 (120dp) — top/height 는 AppBar 밴드 하단부터.
        appendLine(
            "<div class=\"chrome-panel chrome-thumb\" style=\"left:${0.0.px()}; " +
                "top:${EDITOR_PANEL_TOP_DP.px()}; width:${THUMB_PANEL_WIDTH_DP.px()}; " +
                "height:${EDITOR_PANEL_HEIGHT_DP.px()};\">"
        )
        var thumbY = 24.0
        for (page in 1..3) {
            appendLine(
                "<div class=\"chrome-thumb-page\" style=\"left:${16.0.px()}; top:${thumbY.px()}; " +
                    "width:${(THUMB_PANEL_WIDTH_DP - 32.0).px()}; height:${120.0.px()};\">$page</div>"
            )
            thumbY += 140.0
        }
        appendLine("</div>")

        // 중앙: Canvas placeholder
        appendLine(
            "<div class=\"chrome-panel chrome-canvas\" style=\"left:${THUMB_PANEL_WIDTH_DP.px()}; " +
                "top:${EDITOR_PANEL_TOP_DP.px()}; width:${CANVAS_WIDTH_DP.px()}; " +
                "height:${EDITOR_PANEL_HEIGHT_DP.px()};\">캔버스</div>"
        )

        // 우측: Toolbar 패널 (240dp)
        appendLine(
            "<div class=\"chrome-panel chrome-toolbar\" style=\"left:${TOOLBAR_LEFT_DP.px()}; " +
                "top:${EDITOR_PANEL_TOP_DP.px()}; width:${TOOLBAR_WIDTH_DP.px()}; " +
                "height:${EDITOR_PANEL_HEIGHT_DP.px()};\">"
        )
        append(tabRow(activeTab))
        append(tabContentHtml)
        appendLine("</div>")
    }

    private fun tabRow(activeTab: ChromeTab): String = buildString {
        val tabWidthDp = TOOLBAR_WIDTH_DP / ChromeTab.entries.size
        ChromeTab.entries.forEachIndexed { index, tab ->
            val active = tab == activeTab
            val stateClass = if (active) "chrome-tab--active" else "chrome-tab--inactive"
            appendLine(
                "<div class=\"chrome-tab $stateClass\" style=\"left:${(index * tabWidthDp).px()}; " +
                    "width:${tabWidthDp.px()}; height:${TAB_ROW_HEIGHT_DP.px()};\">${tab.label}</div>"
            )
        }
    }

    /**
     * dp 좌표를 Toolbar **패널-상대**로 emit 하는 작은 커서 — 수평은 [CONTENT_LEFT_DP](패널
     * 좌측 패딩 기점), 수직은 패널 top 기준 누적 `y` 를 쓴다. absolute 자식의 좌표 기준은
     * 최근접 positioned 조상(Contract C1) — 이 커서가 emit 하는 요소들의 조상은 Toolbar
     * 패널이므로, 패널이 실제로 배치되는 프레임 절대 위치와 무관하게 패널 내부 상대값만
     * 다룬다.
     */
    private class Cursor(var y: Double = TAB_ROW_HEIGHT_DP + PANEL_PADDING_DP) {
        fun label(sb: StringBuilder, text: String) {
            sb.appendLine(
                "<div class=\"chrome-label\" style=\"left:${CONTENT_LEFT_DP.px()}; top:${y.px()}; " +
                    "width:${CONTENT_WIDTH_DP.px()}; height:${LABEL_HEIGHT_DP.px()};\">$text</div>"
            )
            y += LABEL_HEIGHT_DP + LABEL_GAP_DP
        }

        fun outlinedButton(sb: StringBuilder, text: String) {
            sb.appendLine(
                "<div class=\"chrome-outlined-btn\" style=\"left:${CONTENT_LEFT_DP.px()}; top:${y.px()}; " +
                    "width:${CONTENT_WIDTH_DP.px()}; height:${CONTROL_HEIGHT_DP.px()};\">$text</div>"
            )
            y += CONTROL_HEIGHT_DP + SECTION_GAP_DP
        }

        /** 실 chrome 의 `HorizontalDivider()` 대응 — 1dp 구분선. */
        fun divider(sb: StringBuilder) {
            sb.appendLine(
                "<div class=\"chrome-divider\" style=\"left:${CONTENT_LEFT_DP.px()}; top:${y.px()}; " +
                    "width:${CONTENT_WIDTH_DP.px()}; height:${DIVIDER_HEIGHT_DP.px()};\"></div>"
            )
            y += DIVIDER_HEIGHT_DP + SECTION_GAP_DP
        }

        fun dropdown(sb: StringBuilder, text: String) {
            sb.appendLine(
                "<div class=\"chrome-dropdown\" style=\"left:${CONTENT_LEFT_DP.px()}; top:${y.px()}; " +
                    "width:${CONTENT_WIDTH_DP.px()}; height:${CONTROL_HEIGHT_DP.px()};\">$text ▾</div>"
            )
            y += CONTROL_HEIGHT_DP + SECTION_GAP_DP
        }

        /**
         * SegmentedButton 행 — 선택 항목은 체크마크(`✓ `) 접두, 비선택 항목은 [SegItem.inactiveGlyph]
         * 가 있으면 그 글리프를 접두한다(DRAW 펜 타입처럼 M3 `icon` 파라미터를 명시하는 세그먼트만
         * 해당 — 실 컴포저블에서 `icon` 을 명시하지 않는 세그먼트는 비선택 시 글리프가 없다).
         */
        fun segmented(sb: StringBuilder, items: List<SegItem>) {
            sb.appendLine(
                "<div class=\"chrome-segmented\" style=\"left:${CONTENT_LEFT_DP.px()}; top:${y.px()}; " +
                    "width:${CONTENT_WIDTH_DP.px()}; height:${CONTROL_HEIGHT_DP.px()};\">"
            )
            // C4 — 세그먼트는 flex 신축 균등 분배가 아니라 절대 좌표로 균등 분할해 배치한다.
            val segmentWidth = CONTENT_WIDTH_DP / items.size
            items.forEachIndexed { index, item ->
                val cls = if (item.selected) "chrome-segment chrome-segment--selected" else "chrome-segment"
                val display = when {
                    item.selected -> "✓ ${item.label}"
                    item.inactiveGlyph != null -> "${item.inactiveGlyph} ${item.label}"
                    else -> item.label
                }
                sb.appendLine(
                    "<div class=\"$cls\" style=\"left:${(index * segmentWidth).px()}; top:${0.0.px()}; " +
                        "width:${segmentWidth.px()}; height:${CONTROL_HEIGHT_DP.px()};\">$display</div>"
                )
            }
            sb.appendLine("</div>")
            y += CONTROL_HEIGHT_DP + SECTION_GAP_DP
        }

        fun swatchRow(sb: StringBuilder, colorsHex: List<String>, selectedIndex: Int) {
            var x = CONTENT_LEFT_DP
            val gap = (CONTENT_WIDTH_DP - colorsHex.size * SWATCH_SIZE_DP) /
                (colorsHex.size - 1).coerceAtLeast(1)
            colorsHex.forEachIndexed { index, hex ->
                val cls = if (index == selectedIndex) {
                    "chrome-swatch chrome-swatch--selected"
                } else {
                    "chrome-swatch"
                }
                sb.appendLine(
                    "<div class=\"$cls\" style=\"left:${x.px()}; top:${y.px()}; " +
                        "width:${SWATCH_SIZE_DP.px()}; height:${SWATCH_SIZE_DP.px()}; " +
                        "background:$hex;\"></div>"
                )
                x += SWATCH_SIZE_DP + gap
            }
            y += SWATCH_SIZE_DP + SECTION_GAP_DP
        }

        fun slider(sb: StringBuilder, fraction: Double) {
            val trackHeight = 4.0
            val thumbSize = 16.0
            val trackY = y + (CONTROL_HEIGHT_DP - trackHeight) / 2.0
            sb.appendLine(
                "<div class=\"chrome-slider-track\" style=\"left:${CONTENT_LEFT_DP.px()}; " +
                    "top:${trackY.px()}; width:${CONTENT_WIDTH_DP.px()}; height:${trackHeight.px()};\">" +
                    "</div>"
            )
            val fillWidth = CONTENT_WIDTH_DP * fraction
            sb.appendLine(
                "<div class=\"chrome-slider-fill\" style=\"left:${CONTENT_LEFT_DP.px()}; " +
                    "top:${trackY.px()}; width:${fillWidth.px()}; height:${trackHeight.px()};\"></div>"
            )
            val thumbX = CONTENT_LEFT_DP + fillWidth - thumbSize / 2.0
            val thumbY = y + (CONTROL_HEIGHT_DP - thumbSize) / 2.0
            sb.appendLine(
                "<div class=\"chrome-slider-thumb\" style=\"left:${thumbX.px()}; top:${thumbY.px()}; " +
                    "width:${thumbSize.px()}; height:${thumbSize.px()};\"></div>"
            )
            y += CONTROL_HEIGHT_DP + SECTION_GAP_DP
        }

        fun switchRow(sb: StringBuilder, title: String, subtitle: String, on: Boolean) {
            val rowHeight = 44.0
            sb.appendLine(
                "<div class=\"chrome-value\" style=\"left:${CONTENT_LEFT_DP.px()}; top:${y.px()}; " +
                    "width:${(CONTENT_WIDTH_DP - 48.0).px()}; height:${18.0.px()};\">$title</div>"
            )
            sb.appendLine(
                "<div class=\"chrome-sublabel\" style=\"left:${CONTENT_LEFT_DP.px()}; " +
                    "top:${(y + 18.0).px()}; width:${(CONTENT_WIDTH_DP - 48.0).px()}; " +
                    "height:${16.0.px()};\">$subtitle</div>"
            )
            val trackW = 36.0
            val trackH = 20.0
            val trackX = CONTENT_LEFT_DP + CONTENT_WIDTH_DP - trackW
            val trackY = y + (rowHeight - trackH) / 2.0
            val trackCls = if (on) "chrome-switch-track chrome-switch-track--on" else {
                "chrome-switch-track chrome-switch-track--off"
            }
            sb.appendLine(
                "<div class=\"$trackCls\" style=\"left:${trackX.px()}; top:${trackY.px()}; " +
                    "width:${trackW.px()}; height:${trackH.px()};\"></div>"
            )
            val thumbSize = 14.0
            val thumbX = if (on) trackX + trackW - thumbSize - 3.0 else trackX + 3.0
            val thumbCls = if (on) "chrome-switch-thumb chrome-switch-thumb--on" else "chrome-switch-thumb"
            sb.appendLine(
                "<div class=\"$thumbCls\" style=\"left:${thumbX.px()}; " +
                    "top:${(trackY + (trackH - thumbSize) / 2.0).px()}; width:${thumbSize.px()}; " +
                    "height:${thumbSize.px()};\"></div>"
            )
            y += rowHeight + SECTION_GAP_DP
        }

        fun valueRow(sb: StringBuilder, left: String, right: String) {
            sb.appendLine(
                "<div class=\"chrome-label\" style=\"left:${CONTENT_LEFT_DP.px()}; top:${y.px()}; " +
                    "width:${(CONTENT_WIDTH_DP / 2).px()}; height:${LABEL_HEIGHT_DP.px()};\">$left</div>"
            )
            sb.appendLine(
                "<div class=\"chrome-sublabel\" style=\"left:${(CONTENT_LEFT_DP + CONTENT_WIDTH_DP / 2).px()}; " +
                    "top:${y.px()}; width:${(CONTENT_WIDTH_DP / 2).px()}; height:${LABEL_HEIGHT_DP.px()}; " +
                    "text-align:right;\">$right</div>"
            )
            y += LABEL_HEIGHT_DP + LABEL_GAP_DP
        }

        /**
         * `OutlinedTextField` 4개를 2×2 그리드로 배치한다 (LAYOUT 사용자 정의 여백 필드).
         *
         * 각 필드는 라벨·값·"mm" 단위를 하나의 텍스트 노드로 근사 표시한다(C4 — 신축 배치
         * 없이 고정 leaf 박스 내부 콘텐츠 단일 표시).
         */
        fun textFieldGrid(sb: StringBuilder, fields: List<Pair<String, String>>) {
            val cols = 2
            val gap = 8.0
            val cellWidth = (CONTENT_WIDTH_DP - (cols - 1) * gap) / cols
            val cellHeight = 48.0
            fields.forEachIndexed { index, (label, value) ->
                val row = index / cols
                val col = index % cols
                sb.appendLine(
                    "<div class=\"chrome-textfield\" style=\"left:${(CONTENT_LEFT_DP + col * (cellWidth + gap)).px()}; " +
                        "top:${(y + row * (cellHeight + gap)).px()}; width:${cellWidth.px()}; " +
                        "height:${cellHeight.px()};\">$label $value mm</div>"
                )
            }
            val rows = (fields.size + cols - 1) / cols
            y += rows * (cellHeight + gap) + SECTION_GAP_DP - gap
        }
    }

    private fun homeTabContent(): String = buildString {
        val c = Cursor()
        c.label(this, "폰트 크기")
        c.dropdown(this, "12 pt")
        c.label(this, "서식")
        run {
            // 신규 문서 기본 SimpleTextFormat 은 isBold=false — B/I/U/S 4버튼 전부 비활성이다
            // (HomeTab 은 tint 만 변경할 뿐 배경을 바꾸지 않아 비활성 시 시각 강조가 없다).
            val icons = listOf("B", "I", "U", "S")
            var x = CONTENT_LEFT_DP
            for (glyph in icons) {
                appendLine(
                    "<div class=\"chrome-icon-btn\" style=\"left:${x.px()}; top:${c.y.px()}; " +
                        "width:${ICON_BUTTON_SIZE_DP.px()}; height:${ICON_BUTTON_SIZE_DP.px()};\">$glyph</div>"
                )
                x += ICON_BUTTON_SIZE_DP + 4.0
            }
            c.y += ICON_BUTTON_SIZE_DP + SECTION_GAP_DP
        }
        c.label(this, "정렬")
        c.y += LABEL_HEIGHT_DP // 실 chrome 과 동일하게 정렬 버튼 미구현(플레이스홀더만) 반영
        c.label(this, "텍스트 색상")
        // TextColors.palette 12색(3x4) 전수 — 첫 행 Black 이 기본 선택(SimpleTextFormat 기본값)
        TEXT_SWATCH_HEX_ROWS.forEachIndexed { rowIndex, rowHexes ->
            c.swatchRow(this, rowHexes, selectedIndex = if (rowIndex == 0) 0 else -1)
        }
    }

    /**
     * DRAW 탭 콘텐츠 — [penConfig] 의 펜 타입에 따라 색상·두께 섹션 노출이 갈린다
     * (지우개는 두 섹션 모두 부재 — `DrawTab.kt` Section 2/3 조건 분기 대응).
     *
     * `withPenType()` 은 색상을 보존하므로(`PenConfig.kt`), 형광펜 전환 변형에서
     * `PenConfig().withPenType(HIGHLIGHTER)` 의 color 는 BLACK 그대로다 — 형광펜 팔레트
     * 6색 중 어느 것과도 일치하지 않아 선택 없음 상태가 실기기와 정확히 대응한다.
     */
    private fun drawTabContent(penConfig: PenConfig = PenConfig.default()): String = buildString {
        val c = Cursor()
        c.label(this, "입력 모드")
        c.switchRow(this, "손글씨 입력 모드", "활성화 시 화면 터치로 손글씨 입력", on = true)
        c.label(this, "펜 타입")
        // 비선택 세그먼트는 실 타입 아이콘(Create/Brush/FormatColorFill/Delete)의 근사 글리프를 접두한다.
        c.segmented(
            this,
            listOf(
                SegItem("펜", penConfig.penType == PenType.PEN, "✏"),
                SegItem("압력 펜", penConfig.penType == PenType.PRESSURE_PEN, "🖌"),
                SegItem("형광펜", penConfig.penType == PenType.HIGHLIGHTER, "🖍"),
                SegItem("지우개", penConfig.penType == PenType.ERASER, "🗑")
            )
        )
        if (penConfig.penType != PenType.ERASER) {
            c.label(this, "색상")
            val paletteColors = if (penConfig.penType == PenType.HIGHLIGHTER) HighlighterColors.ALL else PenColors.ALL
            val paletteHexes = if (penConfig.penType == PenType.HIGHLIGHTER) {
                HIGHLIGHTER_SWATCH_RGBAS
            } else {
                PEN_SWATCH_HEXES
            }
            c.swatchRow(this, paletteHexes, selectedIndex = paletteColors.indexOf(penConfig.color))
            c.valueRow(this, "두께", "${penConfig.baseWidth.toInt()}pt")
            c.slider(this, fraction = sliderFraction(penConfig.baseWidth.toDouble(), 1.0, 20.0))
        }
        c.switchRow(this, "스타일러스 펜만 사용", "터치 입력 무시 (향후 구현 예정)", on = false)
    }

    /** [LineDash] 의 한글 표시 이름 — `InsertTab.kt` `displayName()` 과 동일한 근사 미러 표기. */
    private fun LineDash.mockupLabel(): String = when (this) {
        LineDash.SOLID -> "실선"
        LineDash.DASH -> "파선"
        LineDash.DOT -> "점선"
        LineDash.DASH_DOT -> "혼합"
    }

    /**
     * INSERT 탭 콘텐츠.
     *
     * `selectedImageStyle` 이 non-null 이면 Image 선택 중 — 선 색상/두께/패턴/채우기
     * 그룹이 Image 테두리 섹션(토글/색상/두께/패턴 + 자르기 토글)으로 전환된다
     * (`InsertTab.kt` 패널 전환 분기 대응). 도형 grid 는 두 경로 모두 항상 표시되며,
     * [selectedShapeIndex] 가 있는 항목만 선택 강조(`ShapeDrawing` 모드 1차 게이트 대응 —
     * Image 선택 중에는 항상 null 이라 무강조).
     */
    private fun insertTabContent(
        shapeStyle: ShapeStyle = ShapeStyle.DEFAULT,
        selectedImageStyle: ImageStyle? = null,
        selectedShapeIndex: Int? = null
    ): String = buildString {
        val c = Cursor()
        c.label(this, "페이지")
        c.outlinedButton(this, "⊞ 페이지 나누기")
        c.divider(this)
        c.label(this, "이미지")
        c.outlinedButton(this, "🖼 갤러리에서 선택")
        c.divider(this)
        c.label(this, "도형 타입")
        run {
            val shapes = listOf("― 직선", "▭ 사각형", "○ 타원", "→ 화살표", "△ 다각형", "T 텍스트")
            val cols = 3
            val cellWidth = (CONTENT_WIDTH_DP - (cols - 1) * 8.0) / cols
            val cellHeight = 40.0
            shapes.forEachIndexed { index, shapeLabel ->
                val row = index / cols
                val col = index % cols
                val cls = if (index == selectedShapeIndex) {
                    "chrome-shape-btn chrome-shape-btn--selected"
                } else {
                    "chrome-shape-btn"
                }
                appendLine(
                    "<div class=\"$cls\" style=\"left:${(CONTENT_LEFT_DP + col * (cellWidth + 8.0)).px()}; " +
                        "top:${(c.y + row * (cellHeight + 8.0)).px()}; width:${cellWidth.px()}; " +
                        "height:${cellHeight.px()};\">$shapeLabel</div>"
                )
            }
            c.y += 2 * cellHeight + 8.0 + SECTION_GAP_DP
        }

        if (selectedImageStyle != null) {
            c.label(this, "테두리")
            c.segmented(
                this,
                listOf(
                    SegItem("없음", selectedImageStyle.border == null),
                    SegItem("있음", selectedImageStyle.border != null)
                )
            )
            val border = selectedImageStyle.border
            if (border != null) {
                c.label(this, "테두리 색상")
                c.swatchRow(this, LINE_SWATCH_HEXES, selectedIndex = ShapeColors.LINE_PALETTE.indexOf(border.color))
                c.valueRow(this, "테두리 두께", "${border.width.toInt()}pt")
                c.slider(this, fraction = sliderFraction(border.width.toDouble(), 1.0, 10.0))
                c.label(this, "테두리 패턴")
                c.segmented(
                    this,
                    LineDash.entries.map { dash -> SegItem(dash.mockupLabel(), border.dashPattern == dash) }
                )
            }
            c.outlinedButton(this, "⛶ 자르기")
        } else {
            c.label(this, "선 색상")
            c.swatchRow(this, LINE_SWATCH_HEXES, selectedIndex = ShapeColors.LINE_PALETTE.indexOf(shapeStyle.lineStyle.color))
            c.valueRow(this, "선 두께", "${shapeStyle.lineStyle.width.toInt()}pt")
            c.slider(this, fraction = sliderFraction(shapeStyle.lineStyle.width.toDouble(), 1.0, 10.0))
            c.label(this, "선 패턴")
            c.segmented(
                this,
                LineDash.entries.map { dash -> SegItem(dash.mockupLabel(), shapeStyle.lineStyle.dashPattern == dash) }
            )
            c.label(this, "채우기")
            c.segmented(
                this,
                listOf(
                    SegItem("없음", shapeStyle.fillStyle.type == FillType.NONE),
                    SegItem("단색", shapeStyle.fillStyle.type == FillType.SOLID)
                )
            )
            if (shapeStyle.fillStyle.type == FillType.SOLID) {
                c.swatchRow(
                    this,
                    FILL_SWATCH_HEXES,
                    selectedIndex = ShapeColors.FILL_PALETTE.indexOf(shapeStyle.fillStyle.color)
                )
            }
        }
    }

    /**
     * LAYOUT 탭 콘텐츠 — [customMargin] 이 true 면 여백 드롭다운이 "사용자 정의" 로 전환되고
     * 2×2 여백 입력 필드 4개(상단·하단·좌측·우측)가 노출된다(`MarginPreset.CUSTOM` 감지 —
     * `LayoutTab.kt` `detectMarginPreset`/`MarginInputFields` 대응, 사방 20mm 고정 근사).
     */
    private fun layoutTabContent(customMargin: Boolean = false): String = buildString {
        val c = Cursor()
        c.label(this, "용지 크기")
        c.dropdown(this, "A4 (210 x 297 mm)")
        c.divider(this)
        c.label(this, "방향")
        // 신규 문서 기본 PageSettings.orientation = Portrait("세로") — PageSettings.kt:58,83-87
        c.segmented(this, listOf(SegItem("세로", true), SegItem("가로", false)))
        c.divider(this)
        c.label(this, "여백")
        if (customMargin) {
            c.dropdown(this, "사용자 정의")
            c.textFieldGrid(
                this,
                listOf("상단" to "20", "하단" to "20", "좌측" to "20", "우측" to "20")
            )
        } else {
            c.dropdown(this, "보통")
        }
    }

    // ===== Library 화면 =====

    private fun libraryScreen(): String = buildString {
        // AppBar 는 top:0/left:0 full-width 밴드(높이 64dp)(프레임 직속, 폭 = 프레임 폭) 이므로
        // 그 폭이 곧 부모 기준 좌표계다 — Import 아이콘 left 는 이 부모(AppBar)-상대 산식(폭 -
        // 우단 여백 - 버튼 크기)으로 emit 한다. auto 마진 유동이 아니라 절대 좌표 배치다(C4).
        val appbarWidthDp = DesignPreviewProfile.LOGICAL_WIDTH_DP
        appendLine(
            "<div class=\"chrome-appbar\" style=\"width:${appbarWidthDp.px()}; " +
                "height:${APPBAR_HEIGHT_DP.px()}; padding-left:${16.0.px()}; font-size:${20.0.px()}; " +
                "font-weight:700;\">라이브러리" +
                "<div class=\"chrome-icon-btn\" style=\"left:${
                    (appbarWidthDp - 16.0 - ICON_BUTTON_SIZE_DP).px()
                }; top:${((APPBAR_HEIGHT_DP - ICON_BUTTON_SIZE_DP) / 2.0).px()}; " +
                "width:${ICON_BUTTON_SIZE_DP.px()}; height:${ICON_BUTTON_SIZE_DP.px()};\">⇩</div></div>"
        )

        data class Card(val name: String, val size: String, val date: String)
        val items = listOf(
            Card("1학기 강의노트", "1.2 MB", "2026-07-20"),
            Card("프로젝트 기획안", "860 KB", "2026-07-18"),
            Card("회의록 0512", "2.4 MB", "2026-05-12")
        )
        val cardWidth = 260.0
        val cardHeight = cardWidth * 7.0 / 5.0
        val gap = 24.0
        val thumbHeight = cardHeight * 0.72
        var x = 24.0
        val top = APPBAR_HEIGHT_DP + 24.0
        for (item in items) {
            appendLine(
                "<div class=\"chrome-card\" style=\"left:${x.px()}; top:${top.px()}; " +
                    "width:${cardWidth.px()}; height:${cardHeight.px()};\">"
            )
            appendLine(
                "<div class=\"chrome-card-thumb\" style=\"width:${cardWidth.px()}; " +
                    "height:${thumbHeight.px()};\"></div>"
            )
            appendLine(
                "<div class=\"chrome-card-meta\" style=\"top:${(thumbHeight + 6.0).px()}; " +
                    "height:${18.0.px()}; font-weight:700;\">${item.name}</div>"
            )
            // 파일 크기(좌)와 수정일(우)은 space-between 유동이 아니라 정렬 방향이 다른
            // 두 절대 배치 행으로 emit 한다(C4).
            appendLine(
                "<div class=\"chrome-card-meta\" style=\"top:${(thumbHeight + 26.0).px()}; " +
                    "height:${16.0.px()}; color: var(--md-sys-color-on-surface-variant); " +
                    "font-size:${11.0.px()};\">${item.size}</div>"
            )
            appendLine(
                "<div class=\"chrome-card-meta\" style=\"top:${(thumbHeight + 26.0).px()}; " +
                    "height:${16.0.px()}; color: var(--md-sys-color-on-surface-variant); " +
                    "font-size:${11.0.px()}; text-align:right;\">${item.date}</div>"
            )
            appendLine(
                "<div class=\"chrome-icon-btn\" style=\"right:${4.0.px()}; top:${4.0.px()}; " +
                    "left:auto; width:${28.0.px()}; height:${28.0.px()}; " +
                    "background: var(--md-sys-color-surface); " +
                    "box-shadow: 0 ${1.0.px()} ${3.0.px()} rgba(0,0,0,0.3);\">⋮</div>"
            )
            appendLine("</div>")
            x += cardWidth + gap
        }

        val fabSize = 56.0
        appendLine(
            "<div class=\"chrome-fab\" style=\"left:${(DesignPreviewProfile.LOGICAL_WIDTH_DP - fabSize - 24.0).px()}; " +
                "top:${(FULL_HEIGHT_DP - fabSize - 24.0).px()}; width:${fabSize.px()}; " +
                "height:${fabSize.px()};\">+</div>"
        )
    }

    // ===== Library 빈 상태 =====

    private fun libraryEmptyState(): String = buildString {
        appendLine(
            "<div class=\"chrome-appbar\" style=\"width:${DesignPreviewProfile.LOGICAL_WIDTH_DP.px()}; " +
                "height:${APPBAR_HEIGHT_DP.px()}; padding-left:${16.0.px()}; font-size:${20.0.px()}; " +
                "font-weight:700;\">라이브러리</div>"
        )
        val centerX = DesignPreviewProfile.LOGICAL_WIDTH_DP / 2.0
        val centerY = FULL_HEIGHT_DP / 2.0
        appendLine(
            "<div class=\"chrome-value\" style=\"left:${(centerX - 200.0).px()}; " +
                "top:${(centerY - 20.0).px()}; width:${400.0.px()}; height:${32.0.px()}; " +
                "text-align:center; font-size:${22.0.px()}; font-weight:700;\">문서가 없습니다</div>"
        )
        appendLine(
            "<div class=\"chrome-sublabel\" style=\"left:${(centerX - 200.0).px()}; " +
                "top:${(centerY + 16.0).px()}; width:${400.0.px()}; height:${20.0.px()}; " +
                "text-align:center; font-size:${14.0.px()};\">새 문서를 만들어 시작하세요</div>"
        )
        val fabSize = 56.0
        appendLine(
            "<div class=\"chrome-fab\" style=\"left:${(DesignPreviewProfile.LOGICAL_WIDTH_DP - fabSize - 24.0).px()}; " +
                "top:${(FULL_HEIGHT_DP - fabSize - 24.0).px()}; width:${fabSize.px()}; " +
                "height:${fabSize.px()};\">+</div>"
        )
    }

    // ===== 다이얼로그 · Snackbar · 선택 element 메뉴 =====

    private fun dialogsAndOverlays(): String = buildString {
        val dialogWidth = 420.0
        val gap = 40.0
        var x = 40.0
        val top = 60.0

        // Rename Dialog
        appendLine(
            "<div class=\"chrome-dialog-scrim\" style=\"left:${(x - 20.0).px()}; top:${(top - 20.0).px()}; " +
                "width:${(dialogWidth + 40.0).px()}; height:${260.0.px()};\"></div>"
        )
        appendLine(
            "<div class=\"chrome-dialog\" style=\"left:${x.px()}; top:${top.px()}; " +
                "width:${dialogWidth.px()};\">" +
                "<div class=\"chrome-dialog-title\">이름 변경</div>" +
                "<div class=\"chrome-dialog-field\">1학기 강의노트</div>" +
                "<div class=\"chrome-dialog-actions\">" +
                "<span class=\"chrome-textbutton\">취소</span>" +
                "<span class=\"chrome-textbutton\">확인</span>" +
                "</div></div>"
        )
        x += dialogWidth + gap

        // Delete Confirm Dialog
        appendLine(
            "<div class=\"chrome-dialog-scrim\" style=\"left:${(x - 20.0).px()}; top:${(top - 20.0).px()}; " +
                "width:${(dialogWidth + 40.0).px()}; height:${260.0.px()};\"></div>"
        )
        appendLine(
            "<div class=\"chrome-dialog\" style=\"left:${x.px()}; top:${top.px()}; " +
                "width:${dialogWidth.px()};\">" +
                "<div class=\"chrome-dialog-title\">문서 삭제</div>" +
                "<div class=\"chrome-dialog-text\">\"1학기 강의노트\" 을(를) 삭제하시겠습니까?<br>" +
                "이 작업은 되돌릴 수 없습니다.</div>" +
                "<div class=\"chrome-dialog-actions\">" +
                "<span class=\"chrome-textbutton\">취소</span>" +
                "<span class=\"chrome-textbutton chrome-textbutton--error\">삭제</span>" +
                "</div></div>"
        )
        x += dialogWidth + gap

        // LoadFailed Dialog
        appendLine(
            "<div class=\"chrome-dialog-scrim\" style=\"left:${(x - 20.0).px()}; top:${(top - 20.0).px()}; " +
                "width:${(dialogWidth + 40.0).px()}; height:${260.0.px()};\"></div>"
        )
        appendLine(
            "<div class=\"chrome-dialog\" style=\"left:${x.px()}; top:${top.px()}; " +
                "width:${dialogWidth.px()};\">" +
                "<div class=\"chrome-dialog-title\">문서를 열 수 없습니다</div>" +
                "<div class=\"chrome-dialog-text\">항목을 찾을 수 없습니다</div>" +
                "<div class=\"chrome-dialog-actions\">" +
                "<span class=\"chrome-textbutton\">확인</span>" +
                "</div></div>"
        )

        // Snackbar
        val snackbarTop = top + 300.0
        appendLine(
            "<div class=\"chrome-snackbar\" style=\"left:${40.0.px()}; top:${snackbarTop.px()}; " +
                "width:${560.0.px()}; height:${48.0.px()};\">" +
                "서식 적용 실패: IllegalStateException</div>"
        )

        // 이미지 선택 element 컨텍스트 메뉴 (자르기 + 삭제)
        val menuTop = snackbarTop + 90.0
        val menuWidth = 160.0
        appendLine(
            "<div class=\"chrome-menu\" style=\"left:${40.0.px()}; top:${menuTop.px()}; " +
                "width:${menuWidth.px()};\">" +
                "<div class=\"chrome-menu-item\" style=\"height:${44.0.px()};\">⛶ 자르기</div>" +
                "<div class=\"chrome-menu-item chrome-menu-item--error\" style=\"height:${44.0.px()};\">" +
                "✕ 삭제</div></div>"
        )

        // 도형 선택 element 컨텍스트 메뉴 (삭제 전용 — 자르기는 이미지 전용, EditorCanvas.kt KDoc /
        // EditorScreen.kt 실 분기 대응). 이미지 선택 메뉴(2항목 × 44dp, .chrome-menu 자체 패딩
        // 없음) 아래에 배치한다.
        val shapeMenuTop = menuTop + 2 * 44.0 + 40.0
        appendLine(
            "<div class=\"chrome-menu\" style=\"left:${40.0.px()}; top:${shapeMenuTop.px()}; " +
                "width:${menuWidth.px()};\">" +
                "<div class=\"chrome-menu-item chrome-menu-item--error\" style=\"height:${44.0.px()};\">" +
                "✕ 삭제</div></div>"
        )
    }

    /** dp/sp 수치를 Preview 규약 C2 단일 배율(`s = 1.75`)로 절대 px 문자열로 사상한다. */
    private fun Double.px(): String =
        DesignPreviewProfile.scaleToPx(this).formatPx()

    /**
     * 불투명 ARGB Int 를 CSS 6자리 `#RRGGBB` 로 변환한다.
     *
     * 콘텐츠 팔레트 대부분(펜/도형/텍스트 색상)은 전색 불투명(alpha=255)이라 이 변환으로
     * 충분하다. alpha ≠ 255 인 반투명 팔레트(형광펜)는 [cssRgba] 를 경유한다.
     */
    private fun Int.cssHex(): String = "#%06X".format(this and 0xFFFFFF)

    /**
     * 반투명 ARGB Int 를 CSS `rgba(r, g, b, a)` 로 변환한다(a = alpha/255, 소수 둘째 자리).
     *
     * 형광펜 팔레트([HighlighterColors.ALL], alpha=128)처럼 불투명이 아닌 콘텐츠 색상 emit 에
     * 사용한다 — [formatDecimal] 공용 primitive 경유로 Locale.ROOT 소수점을 보장한다(H1).
     */
    private fun Int.cssRgba(): String {
        val r = (this shr 16) and 0xFF
        val g = (this shr 8) and 0xFF
        val b = this and 0xFF
        val a = ((this ushr 24) and 0xFF) / 255.0
        return "rgba($r, $g, $b, ${a.formatDecimal(2)})"
    }
}
