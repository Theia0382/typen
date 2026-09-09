package com.starpiece.docunote.presentation.compose.preview

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertPageBreak
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Description
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.starpiece.docunote.presentation.compose.toolbar.InkEraserIcon
import com.starpiece.docunote.presentation.compose.toolbar.InkHighlighterIcon
import com.starpiece.docunote.presentation.compose.toolbar.NON_SCROLLING_TAB_SOURCE_FILES
import com.starpiece.docunote.presentation.compose.toolbar.ShapeColors
import com.starpiece.docunote.presentation.compose.toolbar.TextColors
import kotlin.math.ceil
import kotlin.math.floor

/**
 * [DesignPreviewHtmlGenerator] 가 emit 한 CSS 커스텀 프로퍼티
 * (`--md-sys-color-*`/`--md-sys-typescale-*`/`--md-sys-shape-corner-*`)를 `var(...)` 참조로
 * 소비해 chrome 화면 목업(Editor AppBar · Toolbar 4탭 · Library 화면/카드/빈 상태 ·
 * 다이얼로그·Snackbar·선택 element 메뉴)을 고정 스테이지 HTML 로 조립합니다.
 *
 * 본 클래스는 새 CSS 변수를 emit 하지 않습니다 — 색·타이포·모양 값은 전부
 * [DesignPreviewHtmlGenerator] 가 이미 반사한 값을 참조만 합니다. 콘텐츠 색 스와치는
 * 실 팔레트 SSoT([PenColors]/[TextColors]/[ShapeColors])에서 직접 read 합니다(수동 전사 배제).
 * 좌표·치수는 실제 chrome 레이아웃 치수(Toolbar 240dp, 페이지 썸네일 패널 120dp 등,
 * `EditorScreen`/`LibraryScreen` 실측)의 dp 값을 생성자로 주입된 [profile] 의 배율로 절대 px 에
 * 사상합니다(Preview 규약 C1/C2). 텍스트 폰트 크기는 [DesignPreviewHtmlGenerator] 가 반사한
 * typescale `var(...)` 참조를 소비하고, cmap 서브셋이 보유한 글리프(＋ 등)·placeholder 박스의
 * font-size 만 dp→px 사상을 유지합니다 — cmap 부재 심볼·이모지(체크마크 포함)는 인라인 SVG
 * 아이콘으로 미러합니다. 배치는 절대 위치만 사용하고,
 * 고정 leaf 박스 내부의 단일 콘텐츠 센터링 외에는 flex 신축을 쓰지 않습니다(C4). 좌표 기준
 * 공간은 요소마다 다르다 — 프레임(스테이지 컨테이너) 직속 요소는 프레임 기준 좌표를, positioned
 * 컨테이너(Toolbar 패널 등) 내부의 자식은 그 컨테이너 기준의 상대 좌표를 갖는다(Contract C1).
 *
 * 각 스테이지의 콘텐츠는 [ChromeStageVariant] 로 구분되고 [stageContent] 가 이를 조립한다 —
 * [generate] 는 전체 변형을 순회해 Light/Dark 쌍으로 배치할 뿐, 변형별 조립 로직 자체는
 * [stageContent] 단일 지점에 있다. 탭 콘텐츠 상태 parity 오라클([ChromeTabMockupParityTest])이
 * 소비하는 문자열도 동일한 [stageContent] 이므로 오라클과 emit 경로가 같은 함수를 공유한다.
 *
 * @param profile 이 인스턴스가 emit 하는 밀도 세트의 표시 프로파일 — dp→px 배율(`s`)·논리
 * 가로/세로(`logicalWidthDp`/`logicalHeightDp`)의 출처다. 밀도 불변 dp 상수는 동반 객체에
 * 남고, 이 프로파일에 의존하는 파생 치수만 생성자 주입값으로 계산한다.
 */
class DesignPreviewChromeMockupGenerator(private val profile: DesignPreviewDisplayProfile) {

    // ===== 프로파일 의존 파생 치수 (밀도 세트마다 값이 다르다 — 생성자 [profile] 로 파생) =====

    private val CANVAS_WIDTH_DP = profile.logicalWidthDp - THUMB_PANEL_WIDTH_DP - TOOLBAR_WIDTH_DP
    private val TOOLBAR_LEFT_DP = profile.logicalWidthDp - TOOLBAR_WIDTH_DP
    private val FULL_HEIGHT_DP = profile.logicalHeightDp

    /**
     * Editor 3패널 시작 y — 상태바+AppBar 밴드 하단(프레임 미러 스테이지 콘텐츠 원점, 밀도별
     * [DesignPreviewGeometryReference.appBarBandDp]).
     */
    private val EDITOR_PANEL_TOP_DP = DesignPreviewGeometryReference.appBarBandDp(profile.densityDpi)

    /**
     * Editor 3패널 높이 — 전고 − 상태바+AppBar 밴드. [EDITOR_PANEL_TOP_DP] 와 같은 밴드 값에서
     * 파생하는 짝이라 항상 원자적으로 함께 바뀐다(한쪽만 옮기면 패널 하단이 프레임을 넘긴다).
     */
    private val EDITOR_PANEL_HEIGHT_DP = FULL_HEIGHT_DP - EDITOR_PANEL_TOP_DP

    /**
     * 도형 grid 셀 폭의 intrinsic-hug 근사 — h패딩 24dp(양쪽 12dp) + max(아이콘 20dp,
     * 라벨 글자수 × 11dp)(labelSmall CJK 정사각 em 근사). 실 셀은 텍스트 폭 파생 intrinsic-hug
     * (`InsertTab.kt:649-670`)라 폰트 메트릭에 의존하는데, 정적 목업은 이를 정확히 재현할 수
     * 없다 — 이 산식은 근사이며, 셀 폭 축은 oracle 대상에서 제외한다(텍스트 파생 축의
     * x축 연장 — `ChromeControlDimensionParityTest` 의 동일 축 제외 KDoc 참고).
     *
     * 실기기는 이 근사보다 셀 폭이 더 크게 자라 `FlowRow` 가 더 이른 fs 지점에서 wrap
     * 한다(`SHAPE_GRID_ROW_COUNT` census 의 3행 전환이 그 결과다) — 목업은 그 **원인**(셀 폭
     * 재산출)은 동결하고 **결과**(census 행 수)만 [SHAPE_GRID_ROW_COUNT] 로 반영한다. 셀 폭
     * 자체를 실기기에 맞춰 재산출하지 않는 것은 가로 동결 계약(기준점 폰트 스케일 커밋 리터럴
     * 유지)의 적용이며, 그 대가로 고 fs 에서 라벨이 이 근사 폭을 넘는 clip 이 남는다 —
     * `.chrome-shape-btn` 의 `white-space: nowrap` 이 그 clip 을 감추지 않고 그대로 드러낸다
     * (`nowrapHClipCount` informational 축이 관측).
     */
    private fun shapeGridCellWidth(label: String): Double =
        2 * 12.0 + maxOf(SHAPE_GRID_ICON_DP, label.length * 11.0)

    // ===== 목업 badge 라벨 (테마 역할과 무관한 주석 — 고정 반투명 배지) =====

    /**
     * [fsSpans] 이 주어지면(fs 토큰 → 세로 예산 초과 dp) badge div 내부 후미에 fs별 부기
     * `<span>` 을 pre-emit 한다(D72=A 경로 (b)) — 기본 표시는 `.chrome-badge-fs { display:
     * none; }` 이고, [DesignPreviewHtmlGenerator] 가 emit 하는 표시 규칙(`body.viewer-fs-{F}
     * .viewer-chrome .chrome-badge-fs--{F} { display: inline; }`)만이 해당 fs 표시 시점에
     * 그 span 을 드러낸다. badge div 의 기본 문면(`>{라벨} — {D}dpi`)은 이 span 유무와 무관하게
     * bit-동일하게 유지된다 — span 은 그 뒤에 이어붙는다.
     */
    private fun StringBuilder.badge(text: String, fsSpans: Map<Int, Double> = emptyMap()) {
        val spans = fsSpans.entries.joinToString("") { (fsToken, shortfallDp) ->
            "<span class=\"chrome-badge-fs chrome-badge-fs--$fsToken\"> · 세로 예산 초과(압착) — 하단 " +
                "${ceil(shortfallDp).toInt()}dp(무스크롤 탭 재도입 시에만 표시)</span>"
        }
        appendLine(
            "<div class=\"chrome-badge\" style=\"top:${8.0.px()};left:${8.0.px()};\">$text$spans</div>"
        )
    }

    /**
     * [activeTab] 의 [fs] 시점 콘텐츠 체인 진입 y(dp, 패널 상대) — 탭 밴드 하단 +
     * `TabRow` 하단 구분선 두께([TAB_ROW_DIVIDER_HEIGHT_DP]) + 패널 패딩([PANEL_PADDING_DP]).
     * 탭 밴드는 fs 성장 대상(INSERT/LAYOUT 라벨 2줄 onset)이므로 고정 `TAB_ROW_HEIGHT_DP` 가
     * 아니라 [DesignPreviewGeometryReference.tabBandHeightDp] 로 밴드 높이를 재산출한다(기하
     * 엔진 `computeToolbarSection` 의 `y = bandH + divDp + pad` 와 단일 모델). [badgeTextFor]·
     * [badgeFsSpansFor] 가 공유하는 단일 initialY 정의다(복제 방지).
     */
    private fun chainInitialYDp(activeTab: ChromeTab, fs: Double): Double {
        var tabRecords: List<RowRecord> = emptyList()
        tabRow(activeTab, recorderOut = { tabRecords = it.records })
        return DesignPreviewGeometryReference.tabBandHeightDp(tabRecords, fs) +
            TAB_ROW_DIVIDER_HEIGHT_DP + PANEL_PADDING_DP
    }

    /**
     * [variant] 의 badge 문자열 — 기본 배지에 이 인스턴스가 emit 하는 밀도(dpi)를 병기하고,
     * [nonScrollingTabRecords] 가 레코드를 반환하는 변형(무스크롤 탭 대상 집합의 원소)에
     * 한해서만 **그 변형 자신의** 콘텐츠
     * [모델 자연 체인 하단][DesignPreviewGeometryReference.naturalChainBottomDp]이 Toolbar
     * 세로 예산([EDITOR_PANEL_HEIGHT_DP])을 초과하는 경우 그 초과분을 기계 산출해 부기한다
     * — 현재 4탭(HOME/DRAW/INSERT/LAYOUT) 전건이 실코드에 `verticalScroll` 을 보유해 무스크롤
     * 탭 대상 집합이 공집합이므로 이 부기 경로는 구조적으로 도달하지 않는다(장치는 무스크롤
     * 탭 재도입 대비로 존치한다). 자체 체인이 예산 내면 부기하지 않는다 — 다른 탭의 최장
     * 체인을 귀속시킨 초과 부기는 허위 정량이다.
     *
     * 체인 산출은 [DesignPreviewGeometryReference.naturalChainBottomDp] 를 쓴다 —
     * [DesignPreviewGeometryReference.chainBottomDp] 의 보수적 트레일링(마지막 행 뒤 간격
     * 포함) 체인을 그대로 쓰면 실 콘텐츠 종단보다 한 행 간격만큼 낮은 지점을 하단으로 보고해
     * badge 초과분을 그만큼 과대 공시한다(모델 내부 오차 — 실기기 실측 대조는 별도 검증
     * 절차의 "모델 자연 체인 하단"이 전담).
     *
     * # 오라클 계급
     *
     * 기준 폰트 스케일(1.0)도 그 밖의 폰트 스케일과 동일하게 **참조 모델 재유도** 경로다 —
     * 행 레코드 + 체인 진입 y + 자연 체인 하단으로 값을 다시 만든다(emit 측 [Cursor] 진행을
     * 직접 읽지 않는다). emit 측과의 정합은 `RowRecorderGeometryReferenceTest` 의 chainBottom
     * parity 가 간접 담보한다. [DesignPreviewGeometryReference.naturalChainBottomDp] 자신은
     * 생산·판정 양측이 같은 함수를 소비하므로 독립 오라클이 없다.
     */
    private fun badgeTextFor(variant: ChromeStageVariant): String {
        val base = "${variant.badge} — ${profile.densityDpi}dpi"
        val records = nonScrollingTabRecords(variant) ?: return base
        val activeTab = ChromeTab.HOME
        val fs = DesignPreviewProfile.BASE_FONT_SCALE
        val chainBottomDp = DesignPreviewGeometryReference.naturalChainBottomDp(
            records,
            initialY = chainInitialYDp(activeTab, fs),
            fs = fs,
            densityDpi = profile.densityDpi
        )
        val shortfallDp = chainBottomDp - EDITOR_PANEL_HEIGHT_DP
        if (shortfallDp <= 0.0) return base
        return "$base · 세로 예산 초과(압착) — 하단 ${ceil(shortfallDp).toInt()}dp(무스크롤 탭 재도입 시에만 표시)"
    }

    /**
     * 무스크롤 탭([NON_SCROLLING_TAB_SOURCE_FILES] 멤버) 계열 [variant] 가 실제로 emit 하는
     * 탭 콘텐츠 함수를 그대로 실행해 적재된 행 레코드([RowRecord])를 반환한다 —
     * [badgeTextFor]·[badgeFsSpansFor] 가 fs-파라메트릭 chainBottom
     * ([DesignPreviewGeometryReference.naturalChainBottomDp])을 재산출하는 공통 입력이다.
     *
     * [variant] → 탭 소스 파일명 사상은 else 없는 완전 `when`이다([stageMarkerClasses] 와
     * 동형 구조 — 변형 추가 시 컴파일 실패로 사상 누락을 강제 검출한다). 탭 소스 파일이 없는
     * 변형([ChromeStageVariant.LIBRARY]·[ChromeStageVariant.LIBRARY_EMPTY]·
     * [ChromeStageVariant.OVERLAYS])은 `null` 로 사상해 membership 판정 대상 밖에 둔다.
     * 사상된 파일명이 [NON_SCROLLING_TAB_SOURCE_FILES] 의 원소가 아니면 레코드를 적재하지
     * 않고 `null` 을 반환한다 — 현재 이 집합은 공집합이라 어떤 변형도 레코드를 적재하지
     * 않는다(HOME 적재 분기는 무스크롤 탭 재도입 대비로 존치된 도달 불가 경로다). 적재 분기의
     * 판별 기준은 [variant] 자신이다 — 파일명 리터럴은 위 사상 한 곳에만 두어 사상과 분기가
     * 각자 리터럴을 보유하며 어긋나는 drift 를 없앤다. 적재기는 HOME 변형 하나만 존재하므로
     * 다른 탭이 무스크롤로 재도입되면 그 탭의 적재기를 함께 신설해야 한다. 세로 예산
     * 판정은 각 탭 **자신의** 체인으로만 한다(다른 탭의 최장 체인을 귀속시키면 badge 가
     * 허위 정량을 부기하게 된다).
     */
    private fun nonScrollingTabRecords(variant: ChromeStageVariant): List<RowRecord>? {
        val tabSourceFile: String? = when (variant) {
            ChromeStageVariant.HOME_DEFAULT -> "HomeTab.kt"
            ChromeStageVariant.DRAW_DEFAULT,
            ChromeStageVariant.DRAW_HIGHLIGHTER,
            ChromeStageVariant.DRAW_ERASER -> "DrawTab.kt"
            ChromeStageVariant.INSERT_DEFAULT,
            ChromeStageVariant.INSERT_SOLID_FILL,
            ChromeStageVariant.INSERT_IMAGE_SELECTED -> "InsertTab.kt"
            ChromeStageVariant.LAYOUT_DEFAULT,
            ChromeStageVariant.LAYOUT_CUSTOM_MARGIN -> "LayoutTab.kt"
            ChromeStageVariant.LIBRARY,
            ChromeStageVariant.LIBRARY_EMPTY,
            ChromeStageVariant.OVERLAYS -> null
        }
        if (tabSourceFile == null || tabSourceFile !in NON_SCROLLING_TAB_SOURCE_FILES) return null
        var records: List<RowRecord>? = null
        if (variant == ChromeStageVariant.HOME_DEFAULT) {
            homeTabContent(rowRecorderOut = { records = it.records })
        }
        return records
    }

    /**
     * [variant] 의 fs≠1.0 세로 예산 초과 부기표 — fs 토큰(100 제외) → 초과분(dp). [badgeTextFor]
     * 의 fs=1.0 산식을 [DesignPreviewGeometryReference.naturalChainBottomDp] 로 fs-파라메트릭
     * 확장한 것이다(같은 [nonScrollingTabRecords] 입력, 같은 [EDITOR_PANEL_HEIGHT_DP] 예산
     * 상수, 같은 [chainInitialYDp] initialY). 초과가 없는 fs 는 맵에 나타나지 않는다 — 부기
     * span 은 실재하는 초과 조합만 pre-emit 한다(빈 값을 등재하면 표시 규칙과의 정합이
     * 무의미해진다).
     */
    private fun badgeFsSpansFor(variant: ChromeStageVariant): Map<Int, Double> {
        val records = nonScrollingTabRecords(variant) ?: return emptyMap()
        val activeTab = ChromeTab.HOME
        val spans = LinkedHashMap<Int, Double>()
        for (fs in DesignPreviewProfile.FONT_SCALES) {
            if (fs == DesignPreviewProfile.BASE_FONT_SCALE) continue
            val chainBottomDp = DesignPreviewGeometryReference.naturalChainBottomDp(
                records,
                initialY = chainInitialYDp(activeTab, fs),
                fs = fs,
                densityDpi = profile.densityDpi
            )
            val shortfallDp = chainBottomDp - EDITOR_PANEL_HEIGHT_DP
            if (shortfallDp > 0.0) spans[fs.toFontScaleToken()] = shortfallDp
        }
        return spans
    }

    /** 실 Slider 의 `valueRange` 대비 [value] 의 fraction(0.0~1.0) — thumb/fill 위치 산식 SSoT. */
    private fun sliderFraction(value: Double, min: Double, max: Double): Double =
        (value - min) / (max - min)

    /**
     * 밀도 불변 레이아웃 치수(dp)·콘텐츠 팔레트·순수 데이터 형상 — 생성자로 주입되는
     * [profile] 과 무관하므로 인스턴스마다 다시 계산할 이유가 없어 companion 에 둔다
     * (실 chrome 코드 리터럴 + material3 1.3.0 토큰 실측 미러, 출처는 상수별 주석).
     */
    companion object {

        // ===== 레이아웃 치수 =====

        private const val THUMB_PANEL_WIDTH_DP = 120.0

        /**
         * Toolbar 패널 폭 — androidTest fontScale 하니스(`ChromeFontScaleLineCountHarnessTest`)의
         * `FIXTURE_WIDTH_DP` 손전사 리터럴과 test 소스셋 드리프트 게이트가 대조하는 SSoT라
         * `internal` 로 노출한다(androidTest 소스셋은 이 파일에 직접 접근할 수 없어 이 값
         * 자체를 참조하지 못하지만, 같은 test 소스셋의 드리프트 게이트는 참조한다).
         */
        internal const val TOOLBAR_WIDTH_DP = 240.0

        /**
         * Library 그리드 `GridCells.Adaptive(minSize = 160.dp)` 최소 셀 폭 — `LibraryScreen.kt:430-436`.
         * 열 수 산식의 분모 항이며, 실 셀 폭은 이 값 자체가 아니라 잔여 공간의 균등 분배로
         * 파생된다(`LIBRARY_GRID_GAP_DP` 와 함께 [libraryScreen] 참조).
         */
        private const val LIBRARY_GRID_MIN_CELL_DP = 160.0

        /**
         * Library 그리드 `contentPadding(12.dp)`/가로·세로 `spacedBy(12.dp)` 공유 간격 —
         * `LibraryScreen.kt:430-436` 세 콜사이트가 동일 값(12dp)이라 단일 상수로 통합한다.
         */
        private const val LIBRARY_GRID_GAP_DP = 12.0

        /**
         * Library 카드 썸네일 하단 ↔ 이름 행 사이의 상단 패딩 — 카드 메타 예약분 산식과 이름 행
         * `top` emit 이 공유하는 단일 상수다(두 곳에 리터럴로 두면 한쪽만 바뀌어도 예약분과 실제
         * 행 배치가 조용히 어긋난다).
         */
        private const val CARD_META_TOP_PAD_DP = 6.0

        /**
         * Library 카드 이름 행 ↔ 크기·수정일 행 사이의 행간 — [CARD_META_TOP_PAD_DP] 와 동일한
         * 이유로 예약분 산식과 크기·수정일 행 `top` emit 이 공유한다.
         */
        private const val CARD_META_ROW_GAP_DP = 2.0

        /**
         * M3 small TopAppBar ContainerHeight 실측 미러 — Editor 밴드 + LIBRARY 계열 공유. SSoT 는
         * [DesignPreviewGeometryReference.APPBAR_HEIGHT_DP](밀도 인자를 다루는 참조 모델), 여기서는
         * 그 값을 소비만 한다(복제 방지).
         */
        private const val APPBAR_HEIGHT_DP = DesignPreviewGeometryReference.APPBAR_HEIGHT_DP

        internal const val TAB_ROW_HEIGHT_DP = 48.0

        /**
         * 실 M3 `Tab` 라벨 슬롯 좌우 패딩(material3 1.3.0 `TabKt`/`TabRowDefaults` 바이트코드
         * 실측). 60dp 탭([TOOLBAR_WIDTH_DP]/4) 안에서 라벨의 실효 가용 폭을 28dp(60−2×16)로
         * 좁혀, 4자 이상 라벨(HOME/DRAW/INSERT/LAYOUT)이 fs=1.0 에서도 wrap 되는 실기기 거동
         * ([ChromeFontScaleLineCounts] 의 `tabs.*` 확정 곡선)을 CSS 로 근사 재현한다.
         * 이 패딩 반영 이전 값은 목업이 패딩 없는 60dp 박스로 wrap 을 근사해 실기기보다 늦게
         * 접히는 오귀속을 낳았다(오귀속 판명 — `ChromeFontScaleLineCounts` 의 `tabs.insert`/
         * `tabs.layout` 재확정 곡선과 함께 정정).
         */
        private const val TAB_LABEL_H_PAD_DP = 16.0

        /** Toolbar 패널 패딩 — [DesignPreviewGeometryEngineGenerator] 가 GEO `pad` 로 emit 하는 단일 정의(SSoT). */
        internal const val PANEL_PADDING_DP = 16.0

        /**
         * 실 `TabRow`(`ToolbarPanel.kt` — `divider` 인자 미지정, M3 기본값 소비) 하단 구분선
         * 두께(dp) — material3 1.3.0 바이트코드 실측. `TabRowKt.TabRow-pAZo6Ak` 의 `divider`
         * 기본 인자는 `ComposableSingletons$TabRowKt.lambda-3`(`getLambda-3$material3_release`)
         * 이고, 그 람다 바이트코드가 인자 없이 `DividerKt.HorizontalDivider-9IZ8Weo` 를 직접
         * 호출한다 — 즉 두께는 `HorizontalDivider` 자신의 기본값을 그대로 쓴다.
         * `HorizontalDivider` 기본 두께는 `DividerDefaults.getThickness-D9Ej5fM()` 이고, 그
         * getter 는 `DividerTokens.getThickness-D9Ej5fM()` 을 그대로 반환하며,
         * `DividerTokens` 의 `<clinit>` 이 그 필드를 `Dp(1.0f)` 로 초기화한다(전 경로 javap
         * 확인, `androidx.compose.material3:material3-android:1.3.0` classes.jar). 실기기
         * V-M1 캡처(밴드 하단 구분선 시작 y ↔ 콘텐츠 첫 행 진입 y 간극)가 이 두께와 정합함을
         * 확인했다 — 목업은 이 두께만큼 탭 밴드와 콘텐츠 진입 y 사이에 간격을 더한다(밴드
         * 자체의 높이·경계 판정에는 영향하지 않는다 — 밴드 하단은 여전히 "구분선 시작 y").
         */
        internal const val TAB_ROW_DIVIDER_HEIGHT_DP = 1.0

        /**
         * `outlinedButton`/`segmented`/`slider` 행이 레이아웃(Column 진행)에서 실제로 예약하는
         * 최소 세로 슬롯(dp) — 가시 박스 자체의 클램프 하한(`OUTLINED_BUTTON_HEIGHT_DP`/
         * `SEGMENTED_HEIGHT_DP` 40dp, [SLIDER_ROW_HEIGHT_DP] 44dp)과는 별개다.
         *
         * **근거의 성격**: material3 1.3.0 `ButtonKt`(`Button`/`OutlinedButton`)·
         * `SegmentedButtonKt`·이 둘이 위임하는 `SurfaceKt.Surface-o_FOJdg`(onClick 오버로드)
         * 바이트코드를 전수 javap 실측한 결과, `InteractiveComponentSizeKt.minimumInteractiveComponentSize`
         * 호출(또는 `MinimumInteractiveModifier` 참조)이 세 클래스 어디에도 없다 — 이 값은
         * 그 API 호출의 bytecode 확인으로 뒷받침되지 않는다(대조: `IconButtonKt` 는 그 호출을
         * 실제로 갖고 있어 [ICON_BUTTON_SLOT_DP] 는 API 확인 근거를 가진다). 그럼에도 이 상수를
         * 두는 이유는 V-M1 실기기 캡처(SM-X910)가 fs=1.15/2.0 두 배율 × INSERT `outlinedButton`
         * 2행 × `segmented` 인스턴스에서, 가시 박스 top 오프셋(레이아웃 슬롯 성장분의 절반)과
         * 다음 행 top 오프셋(레이아웃 슬롯 성장분 전체)이 모두 "슬롯 = max(48, 가시 높이)"
         * 모델과 소수점 이하로 정합함을 **여러 독립 지점에서** 확인했기 때문이다(자연 높이가
         * 48dp 를 넘어서면(예: fs=1.7+ pentype 세그먼트) 확장이 관측대로 소멸한다). 즉 이 값은
         * "API 이름"이 아니라 "관측된 dp 거동"의 SSoT다 — 정확한 확장 기전(예: 플랫폼
         * 접근성 터치 타깃 보정 등 라이브러리 바이트코드 밖의 경로)은 미확인 상태로 남는다.
         *
         * **`slider` 편입**: `slider` 행도 이 슬롯을 공유한다(체인 진행 44→48) — INSERT/DRAW
         * 실기기 핸들 top 실측(+2.286dp, `outlinedButton`/`segmented` 계열과 판독오차 내 정합)이
         * 같은 "슬롯 = max(48, 가시 높이)" 모델을 slider 행에서도 확인한다. 세 행 종류가 이름이
         * 아니라 근거(관측된 접근성 터치 타깃 dp 거동)로 묶이므로, 이름은 그 근거를 가리키는
         * 역할 중립명을 쓴다(개별 행 종류를 열거하지 않는다 — 넷째 행이 같은 근거로 편입돼도
         * 이름이 다시 거짓이 되지 않는다).
         */
        internal const val ACCESSIBILITY_TOUCH_TARGET_LAYOUT_FLOOR_DP = 48.0

        /** Toolbar 패널-상대 콘텐츠 기점 x(패널 좌측 패딩) — [Cursor] 가 이 값을 기준으로 emit 한다. */
        private const val CONTENT_LEFT_DP = PANEL_PADDING_DP
        private const val CONTENT_WIDTH_DP = TOOLBAR_WIDTH_DP - 2 * PANEL_PADDING_DP

        // ===== 스와치(색상 팔레트 primitive — 슬롯/시각 이원, D11=A 인라인·팝업 공통) =====

        /**
         * `ColorButton` 이 소유하는 48dp 터치 슬롯 — `ColorButton.kt`
         * `Box(modifier.size(ToolbarDimens.SwatchTouchSlot))` (호출자는 size 를 지정하지 않는다,
         * D11=A. 값 48dp 의 실코드 SSoT 는 `ToolbarDimens.SwatchTouchSlot`). 인라인 팔레트 행(HOME/DRAW/INSERT 선·채우기·
         * 이미지 테두리 6표면 전체)과 HOME BIUS 아이콘 버튼 행이 공유하는 슬롯 치수다
         * (`ICON_BUTTON_SLOT_DP` 와 값은 같으나 근거가 다른 별개 상수 — 스와치는 `ColorButton`
         * 소유 계약, 아이콘 버튼은 `LocalMinimumInteractiveComponentSize` 근거).
         */
        private const val SWATCH_SLOT_DP = 48.0

        /**
         * 색상 스와치 시각 원 지름 — `ToolbarDimens.SwatchVisualDiameter`(`ColorButton` 계약 값). 슬롯(48dp)
         * 안에 `(SWATCH_SLOT_DP − SWATCH_VISUAL_DP) / 2` 오프셋으로 센터링된다. 도형 타입 grid
         * 셀 치수가 아니다(그 셀은 독립 치수 — [InsertTab.kt] 도형 grid 참조).
         */
        private const val SWATCH_VISUAL_DP = 36.0

        // ===== 아이콘 버튼 이원(시각 박스를 레이아웃 슬롯 안에 센터링해 emit) =====

        /** `IconButtonTokens.StateLayerSize` — 아이콘 버튼 시각(원) 크기. */
        private const val ICON_BUTTON_VISUAL_DP = 40.0

        /** `LocalMinimumInteractiveComponentSize` — 아이콘 버튼 최소 터치 슬롯(F-1 pre-probe 확정). */
        private const val ICON_BUTTON_SLOT_DP = 48.0

        /** `IconButtonTokens.IconSize` — 아이콘 글리프 근사 font-size 사상. */
        private const val ICON_GLYPH_DP = 24.0

        // ===== cmap 부재 심볼·이모지 SVG 아이콘 미러 (path d 원천 = 런타임 ImageVector 반사) =====
        //
        // 아래 `d` 값 전부는 리터럴이 아니라, 각 상수 초기화 시점에 [DesignPreviewIconVectorSerializer]
        // (`serializeToSvgPathData`)가 실제 `ImageVector` 트리를 순회해 그 자리에서 산출한다 —
        // 생성기 소스에는 SVG path d 문자열이 존재하지 않는다(`DesignPreviewIconProvenanceGateTest`
        // 가 이 부재를 기계 확인). 대부분의 값은 test 실행 시점의 compose BOM
        // (`app/build.gradle.kts:121`)이 제공하는 material-icons 정의를 그대로 반영하므로 BOM 이
        // 올라가도 재실측이 필요 없다. 예외는 2종(`InkHighlighterIcon`/`InkEraserIcon`)으로, BOM 이
        // 아니라 앱 자체 소스(`MaterialSymbolsIcons.kt`)에서 유래한다. 직렬화기 자체의 정확성
        // (대응 SVG 명령 사상)은 [DesignPreviewIconVectorSerializerTest] 가 javap 바이트코드 실측
        // 리터럴 대조로 검증한다 — 단 PathNode 타입 중 3종(RelativeMoveTo·RelativeQuadTo·
        // RelativeReflectiveQuadTo)은 대조할 실 아이콘 javap 리터럴이 없어 SVG 명세 grammar
        // 손전사 대조로 검증한다.

        /** `Icons.Filled.Create` — DRAW 펜 타입 세그먼트 "펜" 아이콘(`DrawTab.kt:188`). */
        private val ICON_D_CREATE: String = Icons.Filled.Create.serializeToSvgPathData()

        /** `Icons.Filled.Brush` — DRAW 펜 타입 세그먼트 "압력 펜" 아이콘(`DrawTab.kt:200`). */
        private val ICON_D_BRUSH: String = Icons.Filled.Brush.serializeToSvgPathData()

        /**
         * `InkHighlighterIcon` — Google Material Symbols `ink_highlighter`(Fill) 이식.
         * DRAW 펜 타입 세그먼트 "형광펜" 아이콘(`DrawTab.kt:212`). `Icons.*` 표준 세트가 아닌
         * 앱 자체 [ImageVector]([MaterialSymbolsIcons.kt][com.starpiece.docunote.presentation.compose.toolbar])
         * 라 다른 항목들과 달리 `Icons.` 접두가 없다.
         */
        private val ICON_D_INK_HIGHLIGHTER: String = InkHighlighterIcon.serializeToSvgPathData()

        /**
         * `InkEraserIcon` — Google Material Symbols `ink_eraser`(Fill) 이식. DRAW 펜 타입
         * 세그먼트 "지우개" 아이콘(`DrawTab.kt:224`). `Icons.*` 표준 세트가 아닌 앱 자체
         * [ImageVector]([MaterialSymbolsIcons.kt][com.starpiece.docunote.presentation.compose.toolbar])
         * 라 다른 항목들과 달리 `Icons.` 접두가 없다.
         */
        private val ICON_D_INK_ERASER: String = InkEraserIcon.serializeToSvgPathData()

        /** `Icons.Filled.Delete` — 선택 element 컨텍스트 메뉴 "삭제" 항목(`SelectedElementContextMenu.kt:126`). */
        private val ICON_D_DELETE: String = Icons.Filled.Delete.serializeToSvgPathData()

        /**
         * `Icons.Outlined.Description` — Library 빈 상태 아이콘(`LibraryEmptyState.kt:59`, G8).
         */
        private val ICON_D_DESCRIPTION: String = Icons.Outlined.Description.serializeToSvgPathData()

        /**
         * `Icons.Filled.MoreVert` — Editor AppBar 더보기(`EditorAppBar.kt:143`) **및** Library
         * 카드 우상단 더보기(`LibraryItemCard.kt:252`) 공용.
         */
        private val ICON_D_MORE_VERT: String = Icons.Filled.MoreVert.serializeToSvgPathData()

        /** `Icons.AutoMirrored.Filled.Undo` — Editor AppBar 실행 취소(`EditorAppBar.kt:121`). */
        private val ICON_D_UNDO: String = Icons.AutoMirrored.Filled.Undo.serializeToSvgPathData()

        /** `Icons.AutoMirrored.Filled.Redo` — Editor AppBar 다시 실행(`EditorAppBar.kt:127`). */
        private val ICON_D_REDO: String = Icons.AutoMirrored.Filled.Redo.serializeToSvgPathData()

        /**
         * `Icons.Filled.ArrowDropDown` — 드롭다운 trailing icon. 앱 실코드가 아니라 M3 라이브러리
         * 기본값 실측(`ExposedDropdownMenuDefaults.TrailingIcon`, material3 1.3.0 바이트코드 —
         * `ExposedDropdownMenuDefaults.class` `ArrowDropDownKt.getArrowDropDown` 호출)이다 —
         * `HomeTab.kt:353`/`LayoutTab.kt:335,393` 가 이 컴포저블 기본값을 그대로 소비한다.
         */
        private val ICON_D_ARROW_DROP_DOWN: String = Icons.Filled.ArrowDropDown.serializeToSvgPathData()

        /**
         * `Icons.Filled.InsertPageBreak` — INSERT "페이지 나누기" 버튼의 **목업 전용** 아이콘.
         * 실 UI 버튼이 제거된 뒤에도 동결 목업 emit(`:2528`)이 이 상수를 계속 소비하므로
         * 존치하며, `app/src/main` 어디에서도 이 심볼을 사용하지 않는다
         * ([DesignPreviewIconProvenanceGateTest] `MOCKUP_ONLY_ICON_CONSTANTS` 예외 등재).
         */
        private val ICON_D_INSERT_PAGE_BREAK: String = Icons.Filled.InsertPageBreak.serializeToSvgPathData()

        /** `Icons.Default.Image` — INSERT "갤러리에서 선택" 버튼(`InsertTab.kt:173`). */
        private val ICON_D_IMAGE: String = Icons.Filled.Image.serializeToSvgPathData()

        /**
         * `Icons.Filled.Crop` — INSERT "자르기" 토글 버튼(`InsertTab.kt:561`) **및** 선택 element
         * 컨텍스트 메뉴 "자르기" 항목(`SelectedElementContextMenu.kt:107`) 공용.
         */
        internal val ICON_D_CROP: String = Icons.Filled.Crop.serializeToSvgPathData()

        /** `Icons.Default.CropSquare` — `ShapeType.RECTANGLE` 도형 grid 셀 "사각형"(`InsertTab.kt:581`). */
        private val ICON_D_CROP_SQUARE: String = Icons.Filled.CropSquare.serializeToSvgPathData()

        /**
         * `Icons.Filled.Check` — 선택된 SegmentedButton 항목의 접두 아이콘이다. 실코드가 이
         * 심볼을 직접 쓰는 지점은 없다 — `icon` 인자를 생략한 `SegmentedButton`(`InsertTab.kt:327`
         * 선 패턴 · `InsertTab.kt:359` 채우기 · `InsertTab.kt:532` 테두리 패턴)이 material3
         * 기본값(`SegmentedButtonDefaults.Icon` → 활성 콘텐츠 `SegmentedButtonDefaults.ActiveIcon`)
         * 을 그대로 소비하고, 그 기본값이 이 아이콘을 그린다(material3 1.3.0 바이트코드 —
         * `SegmentedButtonDefaults.class` `CheckKt.getCheck` 호출).
         *
         * DRAW 펜 타입 세그먼트는 여기에 해당하지 않는다 — `icon` 을 명시해 도구 아이콘을 직접
         * 그리므로(D4=A, `alwaysShowIcon`) 선택돼도 Check 로 교체되지 않는다.
         */
        private val ICON_D_CHECK: String = Icons.Filled.Check.serializeToSvgPathData()

        /** `Icons.Filled.Home` — 탭 밴드 HOME 아이콘(`ToolbarPanel.kt:163`, D5=A1). */
        private val ICON_D_TAB_HOME: String = Icons.Filled.Home.serializeToSvgPathData()

        /** `Icons.Filled.Draw` — 탭 밴드 DRAW 아이콘(`ToolbarPanel.kt:168`, D5=A1). */
        private val ICON_D_TAB_DRAW: String = Icons.Filled.Draw.serializeToSvgPathData()

        /** `Icons.Filled.AddBox` — 탭 밴드 INSERT 아이콘(`ToolbarPanel.kt:173`, D5=A1). */
        private val ICON_D_TAB_INSERT: String = Icons.Filled.AddBox.serializeToSvgPathData()

        /** `Icons.Filled.AspectRatio` — 탭 밴드 LAYOUT 아이콘(`ToolbarPanel.kt:179`, D5=A1). */
        private val ICON_D_TAB_LAYOUT: String = Icons.Filled.AspectRatio.serializeToSvgPathData()

        /**
         * 위 19개 상수가 반사하는 [ImageVector] 전체 — [DesignPreviewIconVectorSerializerTest] 의
         * PathNode 타입 커버리지 게이트가 이 목록을 그대로 순회해, 생성기가 실제로 소비하는
         * 아이콘 집합과 검증 대상 집합이 어긋나지 않게 한다(SSoT — 아이콘 추가·교체 시 이
         * 목록도 함께 갱신).
         */
        internal val ALL_MIRRORED_ICON_VECTORS: List<ImageVector> = listOf(
            Icons.Filled.Create,
            Icons.Filled.Brush,
            InkHighlighterIcon,
            InkEraserIcon,
            Icons.Filled.Delete,
            Icons.Outlined.Description,
            Icons.Filled.MoreVert,
            Icons.AutoMirrored.Filled.Undo,
            Icons.AutoMirrored.Filled.Redo,
            Icons.Filled.ArrowDropDown,
            Icons.Filled.InsertPageBreak,
            Icons.Filled.Image,
            Icons.Filled.Home,
            Icons.Filled.Draw,
            Icons.Filled.AddBox,
            Icons.Filled.AspectRatio,
            Icons.Filled.Crop,
            Icons.Filled.CropSquare,
            Icons.Filled.Check,
        )

        /** `SegmentedButtonDefaults` `IconSize`(material3 1.3.0 바이트코드 실측 — 18dp). */
        private const val SEGMENTED_ICON_SIZE_DP = 18.0

        /** `SegmentedButtonKt` `IconSpacing`(material3 1.3.0 바이트코드 실측 — 8dp). */
        private const val SEGMENTED_ICON_SPACING_DP = 8.0

        /** `OutlinedButton` 내부 `Icon(Modifier.size(20.dp))` — `InsertTab.kt:158,180`. */
        private const val OUTLINED_BUTTON_ICON_DP = 20.0

        /** `OutlinedButton` 내부 `Spacer(Modifier.width(8.dp))` — `InsertTab.kt:160,182`. */
        private const val OUTLINED_BUTTON_ICON_GAP_DP = 8.0

        /**
         * 선택 element 컨텍스트 메뉴 `Icon`(크기 미지정 — Compose 기본 24dp,
         * `SelectedElementContextMenu.kt:106,125`).
         */
        private const val MENU_ITEM_ICON_DP = 24.0

        /** 선택 element 컨텍스트 메뉴 `Text(Modifier.padding(start = 8.dp))` — `:114,133`. */
        private const val MENU_ITEM_ICON_GAP_DP = 8.0

        // ===== 컨트롤 유형별 높이(M3 토큰 1:1, 동일 토큰 값만 상수 공유) =====

        /** `ButtonDefaults.MinHeight`. */
        private const val OUTLINED_BUTTON_HEIGHT_DP = 40.0

        /** `OutlinedSegmentedButtonTokens.ContainerHeight` — OutlinedButton 과 우연 일치값이라 분리. */
        private const val SEGMENTED_HEIGHT_DP = 40.0

        /** `TextFieldDefaults.MinHeight` — 드롭다운·여백 필드 공용(동일 토큰). */
        private const val TEXTFIELD_HEIGHT_DP = 56.0

        // ===== 세로 성장 산식의 vPad 항(M3 바이트코드 javap 실측, 텍스트 결합 높이
        // 위에 더해지는 fs-불변 수직 상수) =====

        /**
         * `ButtonDefaults.ContentPadding` 수직 성분 — `ButtonKt.class` `<clinit>` javap 실측:
         * `ButtonVerticalPadding` 8dp(top+bottom 대칭) × 2 = 16.
         */
        private const val OUTLINED_BUTTON_V_PAD_DP = 16.0

        /**
         * `SegmentedButtonContent` 가 쓰는 `ButtonDefaults.TextButtonContentPadding` 수직 성분 —
         * `ButtonKt.class` `<clinit>` javap 실측: `ContentPadding.calculateTopPadding()`(8) +
         * `calculateBottomPadding()`(8) = 16. fs=1.0: labelLarge 20+16=36 ≤ 40, labelSmall
         * 16+16=32 ≤ 40 — 둘 다 [SEGMENTED_HEIGHT_DP] 클램프가 지배한다.
         */
        private const val SEGMENTED_V_PAD_DP = 16.0

        /**
         * `OutlinedTextField` 수직 `contentPadding` 성분(드롭다운·여백 필드 공용) —
         * `TextFieldImplKt.class` `<clinit>` javap 실측: `TextFieldPadding` 16dp(top+bottom
         * 대칭) × 2 = 32. fs=1.0: bodyLarge 24+32=56 — [TEXTFIELD_HEIGHT_DP] 와 정확 동일
         * (분해-유래 minH, 클램프가 아니라 항등 성립).
         */
        private const val TEXTFIELD_V_PAD_DP = 32.0

        /**
         * switchRow Section 0(입력 모드) 의 실 `padding(vertical = 8.dp)`(`DrawTab.kt:146`)
         * 수직 성분 — 8dp × 2 = 16. fs=1.0: 텍스트 2줄 36 + 16 = 52(분해-유래, 항등 성립).
         * Section 4 는 패딩이 없어(`DrawTab.kt:286-290`) 호출부가 `vPad = 0.0` 을 직접 넘긴다
         * (kind 단위가 아니라 인스턴스 단위로 상이 — switchRow 호출부 손전사).
         */
        private const val SWITCH_ROW_SECTION0_V_PAD_DP = 16.0

        /**
         * DRAW Slider 노드 실측(F-2) — `ChromeControlDimensionParityTest` CD5 pre-probe(확대 창
         * `w1280dp-h1280dp-land`)로 확정한 행 높이 목표값. 기본 창에서는 세로 예산 고갈로
         * 16dp 로 잘못 코어스되므로, 이 값은 실기기 조성과 무관한 확대 창 실측치다.
         */
        private const val SLIDER_ROW_HEIGHT_DP = 44.0

        /**
         * 선택 element 컨텍스트 메뉴 항목 높이 — 실 메뉴는 `SelectedElementContextMenu`(`Popup` +
         * `Surface` + `Column` of `TextButton`, `EditorCanvas` 가 렌더)이며 Material3
         * `DropdownMenu`/`DropdownMenuItem` 이 아니다. 항목(`TextButton`)의 노드 높이는
         * `ButtonDefaults.MinHeight`(40dp)를 M3 `Surface(onClick)` 의
         * `minimumInteractiveComponentSize`(48dp 최소 터치 타깃, 레이아웃 크기에 반영)가 지배해
         * 디바이스 불변 48dp 다. 실 노드 실측은 `ChromeControlDimensionParityTest` CD8(F-11) —
         * Robolectric 텍스트 메트릭 팽창분(52dp)은 테스트 환경 고유 편차라 목업에 반영하지
         * 않는다(F-3 → [TEXTFIELD_HEIGHT_DP] 채택과 동형 처리).
         */
        private const val MENU_ITEM_HEIGHT_DP = 48.0

        private const val DIVIDER_HEIGHT_DP = 1.0

        // ===== Slider 내부 기하(`SliderTokens` 바이트코드 javap 실측 —
        // material3-release-runtime.jar `<clinit>` 상수 로드 확인. 내측 코너만 토큰 부재로 근사) =====

        /** `SliderTokens.ActiveTrackHeight`/`InactiveTrackHeight`. */
        private const val SLIDER_TRACK_HEIGHT_DP = 16.0

        /** `SliderTokens.HandleWidth`. */
        private const val SLIDER_HANDLE_WIDTH_DP = 4.0

        /** `SliderTokens.HandleHeight`. */
        private const val SLIDER_HANDLE_HEIGHT_DP = 44.0

        /** `SliderTokens.ActiveHandlePadding` — handle 과 track/fill 사이 간격. */
        private const val SLIDER_HANDLE_TRACK_GAP_DP = 6.0

        /** `SliderTokens.StopIndicatorSize` — tick 원점 지름. */
        private const val SLIDER_TICK_SIZE_DP = 4.0

        /**
         * track/fill 의 handle 인접단 소코너 근사(px 시각 전용, oracle 비대상 — Slider 내부 기하는
         * 단일 semantics 노드라 전체 bounds 까지만 오라클 대상이다, `ChromeControlDimensionParityTest`
         * CD5 KDoc). 바이트코드에 대응 토큰이 없어 정확한 M3 산식이 아니라 시각 근사임을 명시한다.
         */
        private const val SLIDER_INNER_CORNER_DP = 2.0

        // ===== Switch 이원(`SwitchTokens` 바이트코드 javap 실측) =====

        /** `SwitchTokens.TrackWidth`. */
        private const val SWITCH_TRACK_WIDTH_DP = 52.0

        /** `SwitchTokens.TrackHeight`. */
        private const val SWITCH_TRACK_HEIGHT_DP = 32.0

        /** `SwitchTokens.SelectedHandleWidth`/`SelectedHandleHeight`. */
        private const val SWITCH_THUMB_ON_DP = 24.0

        /** `SwitchTokens.UnselectedHandleWidth`/`UnselectedHandleHeight`. */
        private const val SWITCH_THUMB_OFF_DP = 16.0

        /**
         * `Switch` 최소 터치 슬롯(`minimumInteractiveComponentSize`) — switchRow **콘텐츠**
         * 높이의 하한이다. 행 전체의 클램프 하한은 이 값에 그 인스턴스의 수직 패딩을 더한
         * `SWITCH_ROW_MIN_HEIGHT_DP + vPad` 이며(패딩은 콘텐츠 바깥이므로 하한 위에 더해진다),
         * 텍스트 결합 높이가 이 하한을 넘으면 텍스트가 지배한다.
         */
        private const val SWITCH_ROW_MIN_HEIGHT_DP = 48.0

        // ===== 수직 모델(실 `Column(spacedBy)` 모델 미러) =====

        /** `DrawTab.kt:120` · `InsertTab.kt:142` · `LayoutTab.kt:108` `Column spacedBy(16)`. */
        private const val SECTION_SPACING_DP = 16.0

        /** `HomeTab.kt:97` `Column spacedBy(12)`. */
        private const val SECTION_SPACING_HOME_DP = 12.0

        /**
         * labelMedium 단일 줄 슬롯 높이(fs=1.0) — `label()`/`valueRow()` 가 emit 하는 단일 줄
         * 텍스트 행의 fs=1.0 시각 높이. bodySmall 도 같은 fontSize(12sp)라 값이 우연히 같아
         * `valueRow` 우측(bodySmall) 박스에도 그대로 쓴다.
         */
        private val LABEL_HEIGHT_DP = DesignPreviewGeometryReference.singleLineBoxDp(
            "label-medium",
            DesignPreviewProfile.BASE_FONT_SCALE
        )

        // ===== 콘텐츠 색 팔레트 (실 SSoT 객체 직접 read — 수동 전사 금지) =====

        private val PEN_SWATCH_HEXES = PenColors.ALL.map { it.cssHex() }
        private val LINE_SWATCH_HEXES = ShapeColors.LINE_PALETTE.map { it.cssHex() }
        private val FILL_SWATCH_HEXES = ShapeColors.FILL_PALETTE.map { it.cssHex() }
        private val TEXT_SWATCH_HEXES = TextColors.palette.flatten().map { it.toArgb().cssHex() }
        private val HIGHLIGHTER_SWATCH_RGBAS = HighlighterColors.ALL.map { it.cssRgba() }

        /**
         * HOME 텍스트 색 인라인 프리셋 — `TextColors.palette` flatten 인덱스 `[0,4,8]`(각 행
         * 대표: 검정·빨강·파랑). 기본 `[0,1,2]`(선두 3색)를 쓰지 않는 이유는 그 경우
         * 무채색 3단계(검정·진회색·회색)가 되어 인라인 행의 색 대비가 0이 되기 때문이다.
         */
        private val TEXT_SWATCH_PRESET_INDICES = listOf(0, 4, 8)

        /**
         * SegmentedButton 항목 하나 — 선택 시 Check 아이콘([ICON_D_CHECK]), 비선택
         * 시 [inactiveIconPathD] 아이콘(있는 경우)을 라벨 옆 슬롯에 emit 한다.
         *
         * @property lcRef 이 항목 라벨의 [ChromeFontScaleLineCounts] 행 인스턴스 주소 — 계급 A
         * 등재 항목만 채운다(비등재 항목은 `null`, [RowRecorder] 가 항상 1줄로 간주).
         * @property alwaysShowIcon `true` 면 선택 여부와 무관하게 항상 [inactiveIconPathD] 를
         * 보인다(Check 아이콘으로 교체하지 않는다) — DRAW 펜 타입 세그먼트 전용(D4=A
         * `activeContent` 명시 배선 — 선택 상태에서도 도구 정체가 유지된다, D4=A).
         */
        private data class SegItem(
            val label: String,
            val selected: Boolean,
            val inactiveIconPathD: String? = null,
            val lcRef: String? = null,
            val alwaysShowIcon: Boolean = false
        )

        // ===== 도형 타입 grid (intrinsic-hug 근사) =====

        /**
         * 도형 grid 셀 하나 — 아이콘(상) + 라벨(하) 2단 구성. 아이콘은 [glyph](cmap 서브셋 보유
         * 문자, ―/○/→/△/T 5종 — 각 문자 cmap 실측 PRESENT) 아니면 [iconPathD](cmap 부재
         * SVG 미러) 중 정확히 하나를 갖는다 — "사각형"(▭, U+25AD)만 원본 서브셋에도
         * 부재해 [ICON_D_CROP_SQUARE] 를 쓴다.
         */
        private data class ShapeGridItem(val glyph: String? = null, val label: String, val iconPathD: String? = null) {
            init {
                // 둘 다 null 이면 emit 이 문자열 보간으로 "null" 을 산출물에 조용히 써넣는다 —
                // 이 패키지의 fail-loud 관례대로 구성 시점에 막는다.
                require((glyph == null) != (iconPathD == null)) {
                    "도형 grid 셀 \"$label\" 은 glyph/iconPathD 중 정확히 하나를 가져야 한다 " +
                        "(glyph=$glyph, iconPathD=${iconPathD?.take(12)})"
                }
            }
        }

        private val SHAPE_GRID_ITEMS = listOf(
            ShapeGridItem(glyph = "―", label = "직선"),
            ShapeGridItem(label = "사각형", iconPathD = ICON_D_CROP_SQUARE),
            ShapeGridItem(glyph = "○", label = "타원"),
            ShapeGridItem(glyph = "→", label = "화살표"),
            ShapeGridItem(glyph = "△", label = "다각형"),
            ShapeGridItem(glyph = "T", label = "텍스트")
        )

        /** v패딩 8×2 + Icon 20 + spacedBy 2 + labelSmall lineHeight 16 — `InsertTab.kt:649-670`. */
        private const val SHAPE_GRID_CELL_HEIGHT_DP = 54.0

        /**
         * `InsertTab.kt:649-664` 셀 내부 수직 구성 중 텍스트(labelSmall) 를 제외한 성분 —
         * `padding(vertical = 8.dp)` × 2 + `Icon` 20 + `spacedBy(2.dp)` = 8×2+20+2 = 38.
         * fs=1.0: labelSmall 16 + 38 = 54 = [SHAPE_GRID_CELL_HEIGHT_DP] (분해-유래, 항등 성립).
         */
        private const val SHAPE_GRID_V_PAD_DP = 38.0

        /** 아이콘 근사 글리프 font-size 사상(20dp) — `InsertTab.kt:659-664` `Icon` 크기. */
        private const val SHAPE_GRID_ICON_DP = 20.0

        /**
         * `FlowRow spacedBy(8)` — `InsertTab.kt:198-199`(가로·세로 공유 gap). 도형 grid 의
         * 세로 체인 성장 산식([DesignPreviewGeometryReference.shapeGridChainHeightDp])이 행
         * 사이 간격 값으로 이 상수를 공유 소비한다(internal — 참조 파일과 SSoT 공유).
         */
        internal const val SHAPE_GRID_GAP_DP = 8.0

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

        /** [css] 규칙 선택자 앞에 부여할 descendant 스코프 접두 정규식 — 매 규칙의 여는 행만 매치한다. */
        private val CSS_RULE_OPEN = Regex("""(?m)^\.[A-Za-z0-9_-]+(?::[A-Za-z-]+)?\s*\{""")

        /**
         * [css] 의 각 규칙 선택자 앞에 [scopeSelector] 를 기계적으로 부여한다(밀도 ds 스코프
         * 5벌 emit 이 이 함수를 호출) — 규칙 자체(속성·값·중첩 여부)는 그대로 두고 선택자만 감싼다.
         *
         * [css] 는 이 클래스의 [css] 가 emit 하는 형식(매 규칙이 `.class[:pseudo] {` 로
         * 시작하는 행)만 전제한다 — 규칙 사이의 CSS 주석 행은 [CSS_RULE_OPEN] 이 매치하지
         * 않아 스코프 접두 없이 그대로 통과한다(주석은 선택자가 아니라 동작 무영향). 그
         * 형식을 벗어나는 임의 CSS 텍스트 일반 파서가 아니다.
         */
        fun scopeCss(css: String, scopeSelector: String): String =
            CSS_RULE_OPEN.replace(css) { match -> "$scopeSelector ${match.value}" }
    }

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
            editorShell(ChromeTab.DRAW, drawTabContent(PenConfig.highlighter()))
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
        appendLine(
            "  background: rgba(0,0,0,0.55); color: #fff; font-size: ${13.0.px()}; font-weight: 700; " +
                "line-height: 1;"
        )
        appendLine("}")
        // fs 별 부기 span(D72=A 경로 (b)) — 기본 은닉, 표시 규칙은 [DesignPreviewHtmlGenerator] 가
        // 값 층 45블록 직후에 별도 emit 한다(뷰어 마커 구간 밖 — V-5/V-9 무풍).
        appendLine(".chrome-badge-fs { display: none; }")
        appendLine(".chrome-panel { position: absolute; top: 0; box-sizing: border-box; }")
        appendLine(
            "/* Editor 3패널 인스턴스는 인라인 top(상태바+AppBar 밴드 높이 오프셋)으로 이 top:0 을 " +
                "오버라이드한다. */"
        )
        appendLine(
            ".chrome-thumb { background: var(--md-sys-color-surface); " +
                "border-right: ${1.0.px()} solid var(--md-sys-color-outline-variant); }"
        )
        // 페이지 번호 텍스트 = 실 ThumbnailItem 스타일(`ThumbnailItem.kt:67` titleLarge) —
        // 손근사 13px 이 어떤 sp×1.75 와도 일치하지 않던 값을 실 스타일 var 로 승격한다(D60).
        appendLine(
            ".chrome-thumb-page { position: absolute; box-sizing: border-box; " +
                "background: var(--md-sys-color-surface-container-highest); " +
                "color: var(--md-sys-color-on-surface-variant); " +
                "border: ${1.0.px()} solid var(--md-sys-color-outline-variant); " +
                "border-radius: var(--md-sys-shape-corner-extra-small); " +
                "display: flex; align-items: center; justify-content: center; " +
                "font-size: var(--md-sys-typescale-title-large-size); " +
                "line-height: var(--md-sys-typescale-title-large-line-height); " +
                "font-weight: var(--md-sys-typescale-title-large-weight); " +
                "letter-spacing: var(--md-sys-typescale-title-large-tracking); " +
                "overflow-wrap: anywhere; }"
        )
        // `.chrome-canvas` 18px 는 D60 비대상 — 캔버스 플레이스홀더 텍스트("빈 캔버스" 안내 등)는
        // 실 EditorCanvas 가 렌더하는 실 텍스트 노드가 아닌 목업 전용 placeholder 라 대응하는 실
        // 스타일이 없다. px 리터럴을 그대로 유지한다.
        appendLine(
            ".chrome-canvas { background: var(--md-sys-color-background); " +
                "color: var(--md-sys-color-on-surface-variant); " +
                "display: flex; align-items: center; justify-content: center; font-size: ${18.0.px()}; " +
                "line-height: 1; }"
        )
        appendLine(".chrome-toolbar { background: var(--md-sys-color-surface); }")
        // 탭 라벨(HOME/DRAW/INSERT/LAYOUT)은 단일 영단어라 CSS 기본값은 중절 없이 가로
        // overflow 한다 — `overflow-wrap: anywhere` 로 좌우 TAB_LABEL_H_PAD_DP 패딩을 뺀
        // 실효 폭 안에서 브라우저 자연 줄바꿈이 fontScale 확대 시 실기기 wrap 을 근사
        // 재현하게 한다(경로 α — 패딩 반영으로 실효 폭이 60dp→28dp 로 좁아져 fs=1.0
        // 에서도 4자 이상 라벨이 접힌다). 탭 밴드 높이 권한은 이 α 가 아니라
        // [ChromeFontScaleLineCounts] 의 RT-1 lineCount 실측표(DEVICE 원천) 를 소비하는
        // 결정론 기하 엔진(`DocunoteGeometryEngine`) 단독이다 — α 는 그 엔진이 확정한 박스
        // 안에서 성장한 글리프의 시각 배치만 담당한다. 절단점 위치가 Compose 의 grapheme
        // 폴백 절단점과 정확히 일치하지는 않는다(근사 한계).
        appendLine(
            ".chrome-tab { position: absolute; top: 0; box-sizing: border-box; text-align: center; " +
                "padding: 0 ${TAB_LABEL_H_PAD_DP.px()}; " +
                "font-size: var(--md-sys-typescale-title-small-size); " +
                "line-height: var(--md-sys-typescale-title-small-line-height); " +
                "font-weight: var(--md-sys-typescale-title-small-weight); " +
                "letter-spacing: var(--md-sys-typescale-title-small-tracking); display: flex; " +
                "align-items: center; justify-content: center; overflow-wrap: anywhere; }"
        )
        appendLine(
            ".chrome-tab--active { color: var(--md-sys-color-primary); " +
                "border-bottom: ${3.0.px()} solid var(--md-sys-color-primary); }"
        )
        appendLine(".chrome-tab--inactive { color: var(--md-sys-color-on-surface-variant); }")
        appendLine(
            ".chrome-label { position: absolute; box-sizing: border-box; " +
                "color: var(--md-sys-color-on-surface-variant); " +
                "font-size: var(--md-sys-typescale-label-medium-size); " +
                "line-height: var(--md-sys-typescale-label-medium-line-height); " +
                "font-weight: var(--md-sys-typescale-label-medium-weight); " +
                "letter-spacing: var(--md-sys-typescale-label-medium-tracking); " +
                "overflow-wrap: anywhere; }"
        )
        appendLine(
            ".chrome-sublabel { position: absolute; box-sizing: border-box; " +
                "color: var(--md-sys-color-on-surface-variant); " +
                "font-size: var(--md-sys-typescale-body-small-size); " +
                "line-height: var(--md-sys-typescale-body-small-line-height); " +
                "font-weight: var(--md-sys-typescale-body-small-weight); " +
                "letter-spacing: var(--md-sys-typescale-body-small-tracking); " +
                "overflow-wrap: anywhere; }"
        )
        appendLine(
            ".chrome-value { position: absolute; box-sizing: border-box; " +
                "color: var(--md-sys-color-on-surface); " +
                "font-size: var(--md-sys-typescale-body-medium-size); " +
                "line-height: var(--md-sys-typescale-body-medium-line-height); " +
                "font-weight: var(--md-sys-typescale-body-medium-weight); " +
                "letter-spacing: var(--md-sys-typescale-body-medium-tracking); " +
                "overflow-wrap: anywhere; }"
        )
        appendLine(
            ".chrome-outlined-btn { position: absolute; box-sizing: border-box; " +
                "border: ${1.0.px()} solid var(--md-sys-color-outline); " +
                "border-radius: var(--md-sys-shape-corner-large); " +
                "color: var(--md-sys-color-primary); background: transparent; " +
                "display: flex; align-items: center; justify-content: center; " +
                "font-size: var(--md-sys-typescale-label-large-size); " +
                "line-height: var(--md-sys-typescale-label-large-line-height); " +
                "font-weight: var(--md-sys-typescale-label-large-weight); " +
                "letter-spacing: var(--md-sys-typescale-label-large-tracking); " +
                "overflow-wrap: anywhere; }"
        )
        // 2단(아이콘 위·라벨 아래) — column-reverse 로 소스 순서(라벨 텍스트 → 아이콘 div)를
        // 시각적으로 뒤집는다(`ChromeTabMockupParityTest` M2 의 `selectedLabels` 정규식이
        // 요구하는 "태그 직후 순 텍스트" 제약을 만족하려면 라벨이 인접 자식 없이 태그 바로
        // 뒤의 텍스트 노드여야 하므로, 아이콘을 뒤에 두고 시각 순서만 CSS 로 뒤집는다).
        // 실 라벨은 hug-content Column 안에 있어 줄바꿈 자체가 발생하지 않는다
        // (`InsertTab.kt:649-670`) — `white-space: nowrap` 만 적용해 그 전제를 미러한다. 셀
        // 폭은 fs=1.0 동결을 유지한다(재산출 없음 — 가로 폭·위치는 기준점 폰트 스케일에서
        // 커밋한 리터럴로 동결되며 폰트 스케일 전환에 반응해 재산출되지 않는다는 계약을
        // 따른다). 고 fs 에서 라벨이 셀 폭을 넘는 clip 은 그 동결의 대가이고,
        // `nowrapHClipCount` informational 축이 그 잔여를 판정 불참으로 공시한다.
        appendLine(
            ".chrome-shape-btn { position: absolute; box-sizing: border-box; " +
                "border-radius: var(--md-sys-shape-corner-small); " +
                "border: ${1.0.px()} solid var(--md-sys-color-outline); " +
                "background: var(--md-sys-color-surface); color: var(--md-sys-color-on-surface); " +
                "display: flex; flex-direction: column-reverse; gap: ${2.0.px()}; " +
                "align-items: center; justify-content: center; " +
                "font-size: var(--md-sys-typescale-label-small-size); " +
                "line-height: var(--md-sys-typescale-label-small-line-height); " +
                "font-weight: var(--md-sys-typescale-label-small-weight); " +
                "letter-spacing: var(--md-sys-typescale-label-small-tracking); " +
                "white-space: nowrap; }"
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
        // 아이콘 슬롯(체크·펜타입) 도입에 따라 라벨(DOM 선행) + 아이콘(DOM
        // 후행)을 row-reverse 로 시각 반전한다(`.chrome-shape-btn` column-reverse 선례 동형).
        // 아이콘 미보유 항목(단일 텍스트 자식)은 flex-direction 무영향.
        appendLine(
            ".chrome-segment { position: absolute; box-sizing: border-box; display: flex; " +
                "flex-direction: row-reverse; gap: ${SEGMENTED_ICON_SPACING_DP.px()}; " +
                "align-items: center; justify-content: center; " +
                "font-size: var(--md-sys-typescale-label-large-size); " +
                "line-height: var(--md-sys-typescale-label-large-line-height); " +
                "font-weight: var(--md-sys-typescale-label-large-weight); " +
                "letter-spacing: var(--md-sys-typescale-label-large-tracking); " +
                "overflow-wrap: anywhere; " +
                "border-left: ${1.0.px()} solid var(--md-sys-color-outline); " +
                "color: var(--md-sys-color-on-surface); }"
        )
        appendLine(".chrome-segment:first-child { border-left: none; }")
        // 실 M3 SegmentedButton 은 선택 weight override 가 없다(`DrawTab.kt:182`~`:226` 세그먼트 전건 fontWeight
        // 미지정 + SegmentedButtonKt 바이트코드 실측) — base 의 label-large weight var 만으로
        // 선택/비선택이 동일 굵기이므로 이 규칙은 배경·색 선언만 남는다(P8).
        appendLine(
            ".chrome-segment--selected { background: var(--md-sys-color-secondary-container); " +
                "color: var(--md-sys-color-on-secondary-container); }"
        )
        appendLine(
            ".chrome-swatch { position: absolute; box-sizing: border-box; border-radius: 50%; " +
                "border: ${1.0.px()} solid var(--md-sys-color-outline); display: flex; " +
                "align-items: center; justify-content: center; font-size: ${14.0.px()}; " +
                "line-height: 1; " +
                "color: var(--md-sys-color-on-primary); }"
        )
        // 실 [ColorButton] 선택 시각(`ColorButton.kt:112-140`) 의 근사 미러 — 실물은 시각 원을
        // 감싸는 이중 링(표면색 간극 2dp + primary 외곽 2.5dp, 외경 45dp)이지만, 목업 스와치는
        // leaf div 1개라는 구조적 상한 때문에 단일 3dp primary 테두리(base 의 1dp outline 을
        // override)로 근사한다 + 중앙 ✓ 글리프(base 의 flex 센터링을 그대로 사용).
        // 알려진 근사이며, 링 두께 합(2+2.5=4.5dp)이 아니라 시인성 등가의 3dp 를 택했다.
        appendLine(
            ".chrome-swatch--selected { border: ${3.0.px()} solid var(--md-sys-color-primary); }"
        )
        // 팔레트 트리거(4번째 슬롯) — chrome-swatch 와 달리 font-size(글리프)가 없다.
        // 실 트리거는 Role.Button 이라 selectable 시각(border 3dp 등)을 갖지 않는다.
        appendLine(
            ".chrome-color-trigger { position: absolute; box-sizing: border-box; border-radius: 50%; " +
                "border: ${1.0.px()} solid var(--md-sys-color-outline); }"
        )
        appendLine(
            ".chrome-icon-btn { position: absolute; box-sizing: border-box; border-radius: 50%; " +
                "display: flex; align-items: center; justify-content: center; font-size: ${16.0.px()}; " +
                "line-height: 1; " +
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
        // 형상(폭 4dp × 높이 44dp bar, radius full)은 인스턴스별 인라인 스타일로 재정의한다
        // ("형상만 인라인 재정의") — 클래스 자체의 `border-radius: 50%` 는 재정의로
        // 항상 오버라이드되므로(인라인 스타일 우선) 무해하다.
        appendLine(
            ".chrome-slider-thumb { position: absolute; box-sizing: border-box; border-radius: 50%; " +
                "background: var(--md-sys-color-primary); }"
        )
        // tick 은 인라인 좌표를 항상 보유한다(CT-4 완전성 게이트 등재 불요).
        appendLine(
            ".chrome-slider-tick { position: absolute; box-sizing: border-box; border-radius: 50%; " +
                "background: var(--md-sys-color-on-surface-variant); }"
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
        // 실 `OutlinedTextField`/dropdown 은 `singleLine = true`(`LayoutTab.kt:329-333`·
        // `:387-391`·`:613-622`) — 세로 모델(계급 B, 1줄 전제)은 이미 그 전제를 갖고 있었고,
        // 이 규칙은 그 전제를 브라우저 렌더와 정합시킨다(`overflow-wrap: anywhere` 는 좁은 폭에서
        // 실제로 줄바꿈해 세로 모델과 어긋났다). 가로 넘침은 ellipsis 로 흡수한다 — 셀 폭
        // 재산출은 하지 않는다(가로 동결 계약, `nowrapHClipCount` informational 관측 대상).
        appendLine(
            ".chrome-textfield { position: absolute; box-sizing: border-box; " +
                "border: ${1.0.px()} solid var(--md-sys-color-outline); " +
                "border-radius: var(--md-sys-shape-corner-extra-small); " +
                "color: var(--md-sys-color-on-surface); " +
                "font-size: var(--md-sys-typescale-body-large-size); " +
                "line-height: var(--md-sys-typescale-body-large-line-height); " +
                "font-weight: var(--md-sys-typescale-body-large-weight); " +
                "letter-spacing: var(--md-sys-typescale-body-large-tracking); " +
                "white-space: nowrap; overflow: hidden; text-overflow: ellipsis; " +
                "display: flex; align-items: center; padding: 0 ${10.0.px()}; }"
        )
        appendLine(
            ".chrome-dropdown { position: absolute; box-sizing: border-box; " +
                "border: ${1.0.px()} solid var(--md-sys-color-outline); " +
                "border-radius: var(--md-sys-shape-corner-extra-small); " +
                "color: var(--md-sys-color-on-surface); " +
                "font-size: var(--md-sys-typescale-body-large-size); " +
                "line-height: var(--md-sys-typescale-body-large-line-height); " +
                "font-weight: var(--md-sys-typescale-body-large-weight); " +
                "letter-spacing: var(--md-sys-typescale-body-large-tracking); " +
                "white-space: nowrap; overflow: hidden; text-overflow: ellipsis; " +
                "display: flex; align-items: center; padding: 0 ${10.0.px()}; }"
        )
        // 상태바 밴드 — 프레임 최상단(top:0/left:0 은 전 밀도 공통 CSS 기본값), height 만
        // 밀도별 인라인으로 갈린다(D123=B). 프레임 미러 스테이지(appbar emit 스테이지)만
        // emit 한다 — OVERLAYS(카탈로그)는 상태바 개념이 부적용이라 이 div 를 emit하지 않는다.
        appendLine(
            ".chrome-statusbar { position: absolute; top: 0; left: 0; box-sizing: border-box; " +
                "background: var(--md-sys-color-surface-variant); }"
        )
        // AppBar top 은 상태바 밴드 신설로 밀도별 값(inset(d))으로 갈라져 전역 CSS 규칙(top:0)
        // 대신 인스턴스 인라인으로 emit 한다(D123=B) — left 는 전 밀도 공통이라 CSS 잔류.
        appendLine(
            ".chrome-appbar { position: absolute; box-sizing: border-box; left: 0; " +
                "background: var(--md-sys-color-surface); color: var(--md-sys-color-on-surface); " +
                "display: flex; align-items: center; }"
        )
        appendLine(
            ".chrome-fab { position: absolute; box-sizing: border-box; border-radius: " +
                "var(--md-sys-shape-corner-large); background: var(--md-sys-color-primary-container); " +
                "color: var(--md-sys-color-on-primary-container); display: flex; align-items: center; " +
                "justify-content: center; font-size: ${28.0.px()}; line-height: 1; " +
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
        // 기본값(카드 이름, 명시 override 없음)은 bodyMedium(`LibraryItemCard.kt:241`) —
        // 파일 크기·수정일 행은 각자 인라인 body-small var override 를 유지해 무영향이다
        // (`LibraryItemCard.kt:333,340` 실 `MaterialTheme.typography.bodySmall`, D60 승격).
        // 실 `Text(maxLines = 1, overflow = TextOverflow.Ellipsis)`(`LibraryItemCard.kt:242-244`·
        // `:331-344`) 미러 — `overflow-wrap: anywhere` 는 좁은 폭에서 실제로 줄바꿈해 이
        // 행이 이미 갖는 1줄 전제(고정 height)와 어긋났다.
        appendLine(
            ".chrome-card-meta { position: absolute; box-sizing: border-box; left: 0; right: 0; " +
                "padding: 0 ${8.0.px()}; font-size: var(--md-sys-typescale-body-medium-size); " +
                "line-height: var(--md-sys-typescale-body-medium-line-height); " +
                "font-weight: var(--md-sys-typescale-body-medium-weight); " +
                "letter-spacing: var(--md-sys-typescale-body-medium-tracking); " +
                "white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }"
        )
        appendLine(
            ".chrome-dialog-scrim { position: absolute; box-sizing: border-box; " +
                "background: rgba(0,0,0,0.4); }"
        )
        appendLine(
            ".chrome-dialog { position: absolute; box-sizing: border-box; " +
                "background: var(--md-sys-color-surface); color: var(--md-sys-color-on-surface); " +
                "border-radius: var(--md-sys-shape-corner-extra-large); padding: ${24.0.px()}; " +
                "box-shadow: 0 ${4.0.px()} ${12.0.px()} rgba(0,0,0,0.4); }"
        )
        // DialogTokens 컨테이너 패딩 24dp(42.00px) — 구형 20px 리터럴 대체.
        appendLine(
            ".chrome-dialog-title { font-size: var(--md-sys-typescale-headline-small-size); " +
                "line-height: var(--md-sys-typescale-headline-small-line-height); " +
                "font-weight: var(--md-sys-typescale-headline-small-weight); " +
                "letter-spacing: var(--md-sys-typescale-headline-small-tracking); " +
                "margin: 0 0 ${12.0.px()} 0; }"
        )
        appendLine(
            ".chrome-dialog-text { font-size: var(--md-sys-typescale-body-medium-size); " +
                "line-height: var(--md-sys-typescale-body-medium-line-height); " +
                "font-weight: var(--md-sys-typescale-body-medium-weight); " +
                "letter-spacing: var(--md-sys-typescale-body-medium-tracking); " +
                "margin: 0 0 ${16.0.px()} 0; }"
        )
        // 실 RenameDialog 는 `OutlinedTextField`(Material3 `OutlinedTextFieldTokens.InputFont`
        // = bodyLarge, javap 실측) 를 사용한다 — `.chrome-textfield`/`.chrome-dropdown` 과 동일
        // body-large var 로 손근사 13px 을 승격한다(D60).
        appendLine(
            ".chrome-dialog-field { border: ${1.0.px()} solid var(--md-sys-color-outline); " +
                "border-radius: var(--md-sys-shape-corner-extra-small); padding: ${8.0.px()} ${10.0.px()}; " +
                "font-size: var(--md-sys-typescale-body-large-size); " +
                "line-height: var(--md-sys-typescale-body-large-line-height); " +
                "font-weight: var(--md-sys-typescale-body-large-weight); " +
                "letter-spacing: var(--md-sys-typescale-body-large-tracking); " +
                "overflow-wrap: anywhere; margin-bottom: ${16.0.px()}; " +
                "color: var(--md-sys-color-on-surface); }"
        )
        appendLine(
            ".chrome-dialog-actions { text-align: right; }"
        )
        appendLine(
            ".chrome-textbutton { display: inline-block; color: var(--md-sys-color-primary); " +
                "font-size: var(--md-sys-typescale-label-large-size); " +
                "line-height: var(--md-sys-typescale-label-large-line-height); " +
                "font-weight: var(--md-sys-typescale-label-large-weight); " +
                "letter-spacing: var(--md-sys-typescale-label-large-tracking); " +
                "overflow-wrap: anywhere; " +
                "padding: ${8.0.px()} ${12.0.px()}; margin-left: ${8.0.px()}; }"
        )
        appendLine(".chrome-textbutton--error { color: var(--md-sys-color-error); }")
        // 실 Snackbar 는 표준 M3 `SnackbarHost`/`Snackbar`(`EditorScreen.kt:936`) 이고
        // `SnackbarTokens.SupportingTextFont` = bodyMedium(javap 실측) — 손근사 13px 을 승격한다
        // (D60).
        appendLine(
            ".chrome-snackbar { position: absolute; box-sizing: border-box; " +
                "background: var(--md-sys-color-inverse-surface); " +
                "color: var(--md-sys-color-inverse-on-surface); " +
                "border-radius: var(--md-sys-shape-corner-extra-small); " +
                "display: flex; align-items: center; padding: 0 ${16.0.px()}; " +
                "font-size: var(--md-sys-typescale-body-medium-size); " +
                "line-height: var(--md-sys-typescale-body-medium-line-height); " +
                "font-weight: var(--md-sys-typescale-body-medium-weight); " +
                "letter-spacing: var(--md-sys-typescale-body-medium-tracking); " +
                "overflow-wrap: anywhere; " +
                "box-shadow: 0 ${2.0.px()} ${6.0.px()} rgba(0,0,0,0.3); }"
        )
        appendLine(
            ".chrome-menu { position: absolute; box-sizing: border-box; " +
                "background: var(--md-sys-color-surface); color: var(--md-sys-color-on-surface); " +
                "border-radius: var(--md-sys-shape-corner-medium); " +
                "box-shadow: 0 ${2.0.px()} ${8.0.px()} rgba(0,0,0,0.35); overflow: hidden; }"
        )
        // 라벨 타이포 = labelLarge — 실 element 컨텍스트 메뉴는 `SelectedElementContextMenu`
        // (`Surface` + `Column` of `TextButton`, `EditorCanvas` 가 렌더)이고 M3 Button 계열
        // 라벨은 `ProvideTextStyle(labelLarge)` 를 소비한다(`DropdownMenuItem` 해석을 취하더라도
        // `MenuKt.DropdownMenuItemContent` 가 labelLarge 를 소비해 동일 결론 — javap 실측.
        // BodyLarge 는 `ListItem` 컴포넌트 토큰 `ListTokens.ListItemLabelTextFont` 오귀속이었다).
        appendLine(
            ".chrome-menu-item { display: flex; align-items: center; padding: 0 ${14.0.px()}; " +
                "gap: ${MENU_ITEM_ICON_GAP_DP.px()}; " +
                "font-size: var(--md-sys-typescale-label-large-size); " +
                "line-height: var(--md-sys-typescale-label-large-line-height); " +
                "font-weight: var(--md-sys-typescale-label-large-weight); " +
                "letter-spacing: var(--md-sys-typescale-label-large-tracking); " +
                "overflow-wrap: anywhere; }"
        )
        appendLine(".chrome-menu-item--error { color: var(--md-sys-color-error); }")
        // Library 빈 상태 아이콘 근사 글리프 전용 — `chrome-icon-btn` 계열이 아니다(원형 클리핑·
        // 클릭 컨텍스트 없는 순수 시각 아이콘, `LibraryEmptyState.kt:58-63` `Icon(80dp)` 미러).
        appendLine(
            ".chrome-empty-icon { position: absolute; box-sizing: border-box; display: flex; " +
                "align-items: center; justify-content: center; " +
                "color: var(--md-sys-color-on-surface-variant); }"
        )
    }

    /**
     * 12개 chrome 목업 스테이지 쌍(Light/Dark 24 섹션)을 이 인스턴스의 [profile] 밀도 세트로
     * HTML 로 emit 한다. [DesignPreviewHtmlGenerator] 가 [DesignPreviewProfile.DISPLAY_PROFILES]
     * 각 항목마다 이 인스턴스를 새로 만들어 호출해 밀도 5세트(총 120 섹션)를 조립한다.
     */
    fun generate(): String = buildString {
        for (variant in ChromeStageVariant.entries) {
            append(stagePair(variant))
        }
    }

    // ===== 스테이지 프레임 조립 =====

    /**
     * 탭 밴드의 4탭 — D5=A1 로 아이콘 전용이 되어 라벨 문자열을 갖지 않는다(emit 은
     * [iconPathD] 의 벡터 path 를 쓰고, 마커 class 는 `name` 을, 배지 문구는
     * `ChromeStageVariant.badge` 를 각각 소유한다).
     */
    internal enum class ChromeTab {
        HOME, DRAW, INSERT, LAYOUT
    }

    /**
     * [variant] 하나의 Light/Dark 스테이지 쌍을 emit 한다 — `stage--light|dark` 뒤에
     * [stageMarkerClasses] 가 사상한 화면 그룹·탭 마커를 이어붙인다(뷰어 은닉 규칙이
     * `.stage--group-*`/`.stage--tab-*` 로 이 스테이지를 겨냥한다).
     */
    private fun stagePair(variant: ChromeStageVariant): String = buildString {
        val content = stageContent(variant)
        val markers = "${stageMarkerClasses(variant)} stage--ds-${profile.densityDpi}"
        val badgeText = badgeTextFor(variant)
        val fsSpans = badgeFsSpansFor(variant)
        appendLine(
            "<section class=\"stage stage--light $markers\" " +
                "style=\"background: var(--md-sys-color-background);\">"
        )
        badge(badgeText, fsSpans)
        append(content)
        appendLine("</section>")
        appendLine(
            "<section class=\"stage stage--dark $markers\" " +
                "style=\"background: var(--md-sys-color-background);\">"
        )
        badge(badgeText, fsSpans)
        append(content)
        appendLine("</section>")
    }

    // ===== Editor AppBar + Toolbar 4탭 — 전체 Editor chrome shell =====

    /**
     * 프레임 미러 스테이지(appbar emit 스테이지) 전용 상태바 밴드 div — 프레임 최상단
     * `top:0/left:0`(CSS 기본값)에 밀도별 높이([DesignPreviewGeometryReference.STATUS_BAR_INSET_DP])만
     * 인라인으로 싣는다. emit 순서는 badge 다음·appbar 앞으로 고정한다(프레임 chrome 이 콘텐츠보다
     * 앞선다는 기존 규약 승계). `OVERLAYS`(컴포넌트 카탈로그)는 이 함수를 호출하지 않는다 — 그
     * 스테이지는 appbar 를 emit하지 않아 상태바 개념도 부적용이다.
     */
    private fun StringBuilder.statusBar() {
        val insetDp = DesignPreviewGeometryReference.STATUS_BAR_INSET_DP.getValue(profile.densityDpi)
        appendLine(
            "<div class=\"chrome-statusbar\" style=\"width:${profile.logicalWidthDp.px()}; " +
                "height:${insetDp.px()};\"></div>"
        )
    }

    /**
     * Editor AppBar 밴드 하나를 단일 중첩 subtree(단일 [appendLine])로 emit 한다 — 뒤로가기 ·
     * title("새 문서", 실 SSoT [DefaultFileNameGeneratorImpl] 직접 read) · Undo/Redo(disabled) ·
     * 더보기. 저장 spinner 는 도달 불가 상태라 미표현, overflow 메뉴는 default 닫힘이라 미표현.
     */
    private fun editorAppBar(): String = buildString {
        val displayName = DefaultFileNameGeneratorImpl().generateDefault(emptyList())
        val appbarPaddingDp = 4.0
        val navTop = (APPBAR_HEIGHT_DP - ICON_BUTTON_VISUAL_DP) / 2.0
        val navLeft = appbarPaddingDp + (ICON_BUTTON_SLOT_DP - ICON_BUTTON_VISUAL_DP) / 2.0
        val titleLeft = appbarPaddingDp + ICON_BUTTON_SLOT_DP
        val titleTop = (APPBAR_HEIGHT_DP - 28.0) / 2.0
        // AppBar 자신은 상태바 밴드 아래(top:inset(d))에서 시작한다 — 내부 아이콘/타이틀
        // 배치(navTop/titleTop)는 AppBar 자기 높이(64dp) 기준 상대 좌표라 이 top 이동과 무관하다.
        val statusBarInsetDp = DesignPreviewGeometryReference.STATUS_BAR_INSET_DP.getValue(profile.densityDpi)
        // trailing 산식 — k=0 overflow, 1 Redo, 2 Undo (우단 기준, 프레임 폭 SSoT 직접 참조).
        fun trailingLeft(k: Int): Double =
            profile.logicalWidthDp - appbarPaddingDp - (k + 1) * ICON_BUTTON_SLOT_DP +
                (ICON_BUTTON_SLOT_DP - ICON_BUTTON_VISUAL_DP) / 2.0

        appendLine(
            "<div class=\"chrome-appbar\" style=\"width:${profile.logicalWidthDp.px()}; " +
                "height:${APPBAR_HEIGHT_DP.px()}; top:${statusBarInsetDp.px()};\">" +
                "<div class=\"chrome-icon-btn\" style=\"left:${navLeft.px()}; top:${navTop.px()}; " +
                "width:${ICON_BUTTON_VISUAL_DP.px()}; height:${ICON_BUTTON_VISUAL_DP.px()};\">←</div>" +
                "<div class=\"chrome-value\" style=\"left:${titleLeft.px()}; top:${titleTop.px()}; " +
                "font-size: var(--md-sys-typescale-title-large-size); " +
                "line-height: var(--md-sys-typescale-title-large-line-height); " +
                "font-weight: var(--md-sys-typescale-title-large-weight); " +
                "letter-spacing: var(--md-sys-typescale-title-large-tracking);\">$displayName</div>" +
                "<div class=\"chrome-icon-btn chrome-icon-btn--disabled\" style=\"left:${trailingLeft(2).px()}; " +
                "top:${navTop.px()}; width:${ICON_BUTTON_VISUAL_DP.px()}; height:${ICON_BUTTON_VISUAL_DP.px()}; " +
                "color: var(--md-sys-color-on-surface-variant);\">${svgIcon(ICON_D_UNDO, ICON_GLYPH_DP)}</div>" +
                "<div class=\"chrome-icon-btn chrome-icon-btn--disabled\" style=\"left:${trailingLeft(1).px()}; " +
                "top:${navTop.px()}; width:${ICON_BUTTON_VISUAL_DP.px()}; height:${ICON_BUTTON_VISUAL_DP.px()}; " +
                "color: var(--md-sys-color-on-surface-variant);\">${svgIcon(ICON_D_REDO, ICON_GLYPH_DP)}</div>" +
                "<div class=\"chrome-icon-btn\" style=\"left:${trailingLeft(0).px()}; top:${navTop.px()}; " +
                "width:${ICON_BUTTON_VISUAL_DP.px()}; height:${ICON_BUTTON_VISUAL_DP.px()}; " +
                "color: var(--md-sys-color-on-surface-variant);\">${svgIcon(ICON_D_MORE_VERT, ICON_GLYPH_DP)}</div>" +
                "</div>"
        )
    }

    private fun editorShell(activeTab: ChromeTab, tabContentHtml: String): String = buildString {
        // 상태바 밴드 → AppBar 밴드(full-width, 높이 64dp) 순 — 시각 순서상 3패널보다 선두에 emit.
        statusBar()
        append(editorAppBar())

        // 좌측: 페이지 썸네일 패널 (120dp) — top/height 는 상태바+AppBar 밴드 하단부터.
        appendLine(
            "<div class=\"chrome-panel chrome-thumb\" style=\"left:${0.0.px()}; " +
                "top:${EDITOR_PANEL_TOP_DP.px()}; width:${THUMB_PANEL_WIDTH_DP.px()}; " +
                "height:${EDITOR_PANEL_HEIGHT_DP.px()};\">"
        )
        // ThumbnailItem.kt:43-45 사상(F-10 실독 확정) — `fillMaxWidth().aspectRatio(0.7f)` 가
        // 아이템 피치(LazyColumn 행 높이)를 결정한 **후** `.padding(8.dp)` 가 4면 대칭으로 카드
        // 시각을 인셋한다(아이템 자체 크기는 무영향, 패널 폭 120dp 기준 파생) — 좌측(left 8dp)
        // 뿐 아니라 상단도 동일해 카드 시각 top = 아이템 top + 8dp 다. `PageThumbnailPanel` 은
        // `LazyColumn` 직속이라 컨테이너 상단 여백이 없다(첫 아이템 top=0, 첫 카드 시각 top=8dp).
        val thumbPitchDp = THUMB_PANEL_WIDTH_DP / 0.7
        val thumbPaddingDp = 8.0
        val thumbCardWidthDp = THUMB_PANEL_WIDTH_DP - 2 * thumbPaddingDp
        val thumbCardHeightDp = thumbPitchDp - 2 * thumbPaddingDp
        var thumbY = 0.0
        for (page in 1..3) {
            appendLine(
                "<div class=\"chrome-thumb-page\" style=\"left:${thumbPaddingDp.px()}; " +
                    "top:${(thumbY + thumbPaddingDp).px()}; width:${thumbCardWidthDp.px()}; " +
                    "height:${thumbCardHeightDp.px()};\">$page</div>"
            )
            thumbY += thumbPitchDp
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

    /** [tab] 이 emit 하는 탭 밴드 아이콘([ICON_D_TAB_HOME] 등, D5=A1 아이콘 선정). */
    private fun ChromeTab.iconPathD(): String = when (this) {
        ChromeTab.HOME -> ICON_D_TAB_HOME
        ChromeTab.DRAW -> ICON_D_TAB_DRAW
        ChromeTab.INSERT -> ICON_D_TAB_INSERT
        ChromeTab.LAYOUT -> ICON_D_TAB_LAYOUT
    }

    /**
     * [activeTab] 을 강조한 탭 밴드 4개를 emit 한다 — 라벨 대신 아이콘([iconPathD], D5=A1)을
     * 담는다. [recorderOut] 이 주어지면 탭 4개의 행 레코드를 담은 [RowRecorder] 를 전달한다 —
     * `chainBottomDpOut` 과 동형의 부수 출력 채널이다. 4개 탭은 같은 y 를 공유하는 병렬 행이라
     * (순차 [Cursor] 진행이 아니다) [DesignPreviewGeometryReference.tabBandHeightDp] 로
     * 소비한다 — 이 산식은 census(텍스트-랩 성장) 가 아니라 실기기 밴드 절대 캡처
     * ([DesignPreviewGeometryReference.TAB_BAND_GROWTH_DELTA_DP])에서 유도되므로 아이콘화로
     * 텍스트 슬롯이 사라져도 무접촉이다.
     *
     * emit 되는 각 탭 div 의 fs=1.0 `height` 는 [TAB_ROW_HEIGHT_DP] 고정이 아니라
     * [DesignPreviewGeometryReference.tabBandHeightDp] 의 fs=1.0 산출을 그대로 쓴다(등록을
     * 먼저 마쳐 4탭 레코드를 확보한 뒤 계산 — 결정론 기하 엔진 `compute(100)` 이 이 값으로
     * 수렴해야 EN-4/EN-6 fs=1.0 동등이 성립한다).
     */
    internal fun tabRow(activeTab: ChromeTab, recorderOut: ((RowRecorder) -> Unit)? = null): String {
        val recorder = tabBandRecorder()
        val tabWidthDp = TOOLBAR_WIDTH_DP / ChromeTab.entries.size
        val bandHeightAtBase = DesignPreviewGeometryReference.tabBandHeightDp(
            recorder.records,
            DesignPreviewProfile.BASE_FONT_SCALE
        )
        val html = buildString {
            ChromeTab.entries.forEachIndexed { index, tab ->
                val active = tab == activeTab
                val stateClass = if (active) "chrome-tab--active" else "chrome-tab--inactive"
                // `.chrome-tab` 은 flex 센터링(align-items/justify-content: center) 이라
                // 아이콘을 자식으로 두는 것만으로 가로·세로 모두 중앙에 배치된다 — 별도
                // 좌표 계산 불요.
                appendLine(
                    "<div class=\"chrome-tab $stateClass\" style=\"left:${(index * tabWidthDp).px()}; " +
                        "width:${tabWidthDp.px()}; height:${bandHeightAtBase.px()};\">" +
                        "${svgIcon(tab.iconPathD(), ICON_GLYPH_DP)}</div>"
                )
            }
        }
        recorderOut?.invoke(recorder)
        return html
    }

    /**
     * 4탭(HOME/DRAW/INSERT/LAYOUT) 공용 [RowRecord] 목록을 적재한 [RowRecorder] — [tabRow] 의
     * emit 과, 탭 콘텐츠 [Cursor] 진입 y([tabBandHeightAtBaseDp])가 공유하는 단일 원천이다
     * (재유도 금지 — 4탭 레코드는 항상 동일해 이 recorder 도 항상 동형이다). 탭이 아이콘 전용
     * (D5=A1)으로 전환되어 census 텍스트-랩 성장 대상이 아니므로 `lcRef` 는 `null` 이다(계급
     * B — "텍스트 슬롯은 있되 census 비대상, 항상 1줄 전제"). [ChromeFontScaleLineCounts]
     * 의 `tabs.*` 4행은 이 배선 단절로 사문화되며, 그 census 재배선(행 삭제·ROW_COUNT 재계산)은
     * 별도로 처리한다.
     */
    private fun tabBandRecorder(): RowRecorder {
        val recorder = RowRecorder()
        ChromeTab.entries.forEach { _ ->
            val texts = listOf(RowTextSlot("title-small"))
            recorder.record(
                kind = "tab",
                growthClass = RowGrowthClass.forTexts(texts),
                gapAfterDp = 0.0,
                texts = texts,
                minH = TAB_ROW_HEIGHT_DP
            )
        }
        return recorder
    }

    /**
     * 탭 콘텐츠 [Cursor] 진입 y 의 밴드 항 — fs=1.0 시점 실 탭 밴드 높이
     * ([DesignPreviewGeometryReference.tabBandHeightDp]). 아이콘 전용 탭(D5=A1) 세대의
     * uiautomator 직독값은 fs=1.0 에서 [TAB_ROW_HEIGHT_DP](48.0)와 정확히 일치하지만, 이
     * 함수는 그 고정값을 직결하지 않고 [tabBandHeightDp] 산출을 그대로 쓴다 — [tabRow] 가
     * emit 하는 탭 div 실 높이와 이 값이 항상 같은 원천([tabBandRecorder])에서 나와야
     * EN-4/EN-6 fs=1.0 동등이 성립한다.
     */
    private fun tabBandHeightAtBaseDp(): Double =
        DesignPreviewGeometryReference.tabBandHeightDp(tabBandRecorder().records, DesignPreviewProfile.BASE_FONT_SCALE)

    /**
     * 색상 스와치 하나를 emit 한다 — 선택 시 실 [ColorButton] 선택 시각의 단일-테두리 근사
     * (3dp primary 테두리 + 중앙 ✓ 글리프)를, 비선택 시 1dp outline 을 반영한다(D46/D47 공통
     * 시각 — `ColorButton.kt:112-140` 선택 분기, `:167-174` 비선택 outline 판정).
     * `chrome-swatch--selected` class 는 유지한다(M3/M7 게이트 계수·regex 무변).
     */
    private fun emitSwatch(
        sb: StringBuilder,
        x: Double,
        y: Double,
        width: Double,
        height: Double,
        hex: String,
        selected: Boolean
    ) {
        val cls = if (selected) "chrome-swatch chrome-swatch--selected" else "chrome-swatch"
        val glyph = if (selected) "✓" else ""
        sb.appendLine(
            "<div class=\"$cls\" style=\"left:${x.px()}; top:${y.px()}; " +
                "width:${width.px()}; height:${height.px()}; background:$hex;\">$glyph</div>"
        )
    }

    /**
     * cmap 부재 심볼·이모지 글리프를 미러하는 인라인 SVG 아이콘 — `viewBox="0 0 24 24"`
     * 고정(전 아이콘이 24×24 실측, companion `ICON_D_*` 참조), `fill="currentColor"` 로 부모
     * `color` cascade 를 그대로 승계한다(별도 색 emit 없음 — 클래스 color 사슬 재사용).
     * `width`/`height` 는 [sizeDp] 를 이 인스턴스의 [profile] 배율로 사상한 px 다. `<path>` 는
     * self-closing 없이 명시 종료 태그로 emit 한다(`DomStubTreeParser`/`PreviewHtmlBoxParser`
     * 파서 우주 증설 전제 — self-closing 미지원).
     */
    private fun svgIcon(pathD: String, sizeDp: Double): String = svgIconRaw(pathD, sizeDp.px(), sizeDp.px())

    /**
     * [svgIcon] 과 동형이지만 `width`/`height` 를 부모 박스에 꽉 채우는 `100%` 로 emit 한다 —
     * Library 빈 상태 아이콘(G8, `.chrome-empty-icon` 박스 자체가 이미 실측 80dp 크기라 별도
     * px 사상이 불필요).
     */
    private fun svgIconFill(pathD: String): String = svgIconRaw(pathD, "100%", "100%")

    private fun svgIconRaw(pathD: String, widthAttr: String, heightAttr: String): String =
        "<svg viewBox=\"0 0 24 24\" width=\"$widthAttr\" height=\"$heightAttr\" " +
            "fill=\"currentColor\"><path d=\"$pathD\"></path></svg>"

    /**
     * dp 좌표를 Toolbar **패널-상대**로 emit 하는 작은 커서 — 수평은 [CONTENT_LEFT_DP](패널
     * 좌측 패딩 기점), 수직은 패널 top 기준 누적 `y` 를 쓴다. absolute 자식의 좌표 기준은
     * 최근접 positioned 조상(Contract C1) — 이 커서가 emit 하는 요소들의 조상은 Toolbar
     * 패널이므로, 패널이 실제로 배치되는 프레임 절대 위치와 무관하게 패널 내부 상대값만
     * 다룬다.
     *
     * 실 chrome 의 `Column(verticalArrangement = spacedBy([spacing]))` 모델을 미러한다 —
     * 모든 인접 자식(Spacer 포함) 사이 간격이 [spacing] 이다. 탭별 [spacing] 은
     * `HomeTab.kt:97`(12) / `DrawTab.kt:120`·`InsertTab.kt:142`·`LayoutTab.kt:108`(16) 대응.
     *
     * `inner` 로 선언한다 — 바깥 인스턴스의 `.px()`(profile 배율)·`emitSwatch`·
     * `spaceEvenlySlotLefts`·`shapeGridCellWidth` 를 outer 참조로 그대로 소비한다.
     */
    private inner class Cursor(
        private val spacing: Double,
        var y: Double = tabBandHeightAtBaseDp() + TAB_ROW_DIVIDER_HEIGHT_DP + PANEL_PADDING_DP
    ) {

        /**
         * 이 Cursor 가 진행하며 적재하는 행 레코드 — [advance] 로 y 를 전진시키는 그 자리에서
         * [advanceRecording] 이 동시에 [RowRecorder.record] 를 호출한다(emit 문자열과 완전
         * 독립인 부수 출력, byte 무영향).
         */
        val recorder = RowRecorder()

        /**
         * `y` 를 [height] + [gap] 만큼 전진시키는 좌→우 결합(`(y + height) + gap`) 단일
         * 산술 — [DesignPreviewGeometryReference.chainBottomDp] 의 `fold` 결합 순서와
         * 정확히 동일하다. 압축 대입 `y += height + gap` 은 `y + (height + gap)` 로 평가돼
         * 결합 순서가 갈리고, 부동소수점 덧셈은 결합 법칙이 성립하지 않아 2자리 반올림 경계
         * 셀에서 산출 리터럴이 흔들릴 수 있다 — 이 함수가 결합 순서 지식의 단일 진실
         * 공급원이며, [advance]·[swatchGrid]·[textFieldGrid] 3곳이 모두 이 함수만 호출한다.
         */
        private fun advanceY(from: Double, height: Double, gap: Double): Double = (from + height) + gap

        /**
         * `y` 를 [height] + [spacing] 만큼 전진시키는 전진 primitive — 호출부는
         * [advanceRecording] 하나뿐이다(private — 계측 없는 단독 전진 경로를 가시성 수준에서
         * 봉쇄한다. 그룹 내부 행간이 다른 특수 primitive 는 `y` 를 직접 갱신하되 같은 자리에서
         * [RowRecorder.record] 를 함께 호출한다).
         */
        private fun advance(height: Double) {
            y = advanceY(y, height, spacing)
        }

        /**
         * [advance] 와 [RowRecorder.record] 를 한 호출로 묶는다 — HTML 진행과 계측이 서로
         * 어긋날 여지를 구조적으로 차단한다(별도 두 호출로 나누면 한쪽만 갱신되는 drift 가
         * 가능해진다). [gapAfterDp] 기본값은 이 Cursor 의 [spacing] — `swatchGrid`/`shapeGrid`/
         * `textFieldGrid` 처럼 그룹 내부 행간이 다른 특수 primitive 만 명시적으로 override 한다.
         */
        private fun advanceRecording(
            height: Double,
            kind: String,
            growthClass: RowGrowthClass = RowGrowthClass.D,
            hasDom: Boolean = true,
            texts: List<RowTextSlot> = emptyList(),
            combine: TextSlotCombine = TextSlotCombine.SUM,
            minH: Double = 0.0,
            vPad: Double = 0.0,
            layoutFloorDp: Double = 0.0,
            gapAfterDp: Double = spacing,
            elementSpecs: List<Pair<Double, ElementHeightMode>> = defaultElementSpecs(hasDom, growthClass),
            nestedSpecs: Map<Int, List<NestedCell>> = emptyMap(),
            gridRowSpecs: Map<Int, Int> = emptyMap()
        ) {
            recorder.record(
                kind = kind,
                growthClass = growthClass,
                gapAfterDp = gapAfterDp,
                hasDom = hasDom,
                texts = texts,
                combine = combine,
                minH = minH,
                fixedHeightDp = height,
                vPad = vPad,
                layoutFloorDp = layoutFloorDp,
                elementSpecs = elementSpecs,
                nestedSpecs = nestedSpecs,
                gridRowSpecs = gridRowSpecs
            )
            // 레이아웃 슬롯(layoutFloorDp>0 이면 max(floor, height))만큼 y 를 전진시킨다 — 가시
            // 박스(height)와 슬롯이 갈리는 행([RowRecord.layoutFloorDp] 참고)에서도 다음 행이
            // 슬롯 하단부터 시작해야 실기기와 정합한다(F-2, `ACCESSIBILITY_TOUCH_TARGET_LAYOUT_FLOOR_DP`).
            advance(maxOf(layoutFloorDp, height))
        }

        /**
         * 계급 B(census 비대상 — 항상 1줄 전제) — labelMedium(`.chrome-label` CSS 폰트,
         * lineHeight 16sp) 클램프 하한 대비 텍스트 높이(vPad 0, 실 `Text` 는 패딩 없는 leaf 라
         * 텍스트 외 성분이 없다)를 [DesignPreviewGeometryReference] 가 산출한다.
         */
        fun label(sb: StringBuilder, text: String) {
            sb.appendLine(
                "<div class=\"chrome-label\" style=\"left:${CONTENT_LEFT_DP.px()}; top:${y.px()}; " +
                    "width:${CONTENT_WIDTH_DP.px()}; height:${LABEL_HEIGHT_DP.px()};\">$text</div>"
            )
            advanceRecording(
                LABEL_HEIGHT_DP,
                kind = "label",
                growthClass = RowGrowthClass.B,
                texts = listOf(RowTextSlot("label-medium")),
                minH = LABEL_HEIGHT_DP
            )
        }

        /** 실 `Spacer(Modifier.height(h))` 대응 — [advance] 를 그대로 통해 `y` 를 전진시킨다(spacedBy 가 Spacer 양측에도 적용). */
        fun spacer(h: Double) {
            advanceRecording(h, kind = "spacer", hasDom = false)
        }

        /**
         * [lcRef] 가 있으면 이 버튼 라벨은 [ChromeFontScaleLineCounts] 계급 A 등재 행이다 —
         * `ButtonDefaults.MinHeight`([OUTLINED_BUTTON_HEIGHT_DP]) 클램프 하한 대비 labelLarge
         * 텍스트 결합 높이 + [OUTLINED_BUTTON_V_PAD_DP](`ButtonDefaults.ContentPadding` 수직
         * 성분 — `ButtonKt.class` javap 실측: `ButtonVerticalPadding` 8dp×2 = 16)를
         * [DesignPreviewGeometryReference] 가 산출한다.
         *
         * [iconPathD] 가 있으면 아이콘(SVG) + 간격 + 라벨을 DOM·시각 모두 실 UI 순서대로
         * emit 한다(`Icon`→`Spacer`→`Text`, `InsertTab.kt:155-161`/`:177-183` — 세그먼트와
         * 달리 M2 정규식 제약이 없어 row-reverse 우회가 불요하다).
         *
         * 가시 박스 top 은 행의 레이아웃 슬롯([ACCESSIBILITY_TOUCH_TARGET_LAYOUT_FLOOR_DP], F-2)
         * 안에서 수직 중앙 정렬된 위치다 — fs=1.0 시점 가시 높이가 항상 [OUTLINED_BUTTON_HEIGHT_DP]
         * 이므로 그 오프셋은 `(48 − 40) / 2 = 4.0` 으로 상수 접힘된다.
         */
        fun outlinedButton(sb: StringBuilder, text: String, iconPathD: String? = null, lcRef: String? = null) {
            val content = if (iconPathD != null) {
                svgIcon(iconPathD, OUTLINED_BUTTON_ICON_DP) +
                    "<span style=\"display:inline-block; width:${OUTLINED_BUTTON_ICON_GAP_DP.px()};\"></span>" +
                    text
            } else {
                text
            }
            val centerOffsetDp = maxOf(
                0.0,
                (ACCESSIBILITY_TOUCH_TARGET_LAYOUT_FLOOR_DP - OUTLINED_BUTTON_HEIGHT_DP) / 2.0
            )
            sb.appendLine(
                "<div class=\"chrome-outlined-btn\" style=\"left:${CONTENT_LEFT_DP.px()}; " +
                    "top:${(y + centerOffsetDp).px()}; width:${CONTENT_WIDTH_DP.px()}; " +
                    "height:${OUTLINED_BUTTON_HEIGHT_DP.px()};\">$content</div>"
            )
            val texts = listOf(RowTextSlot("label-large", lcRef))
            advanceRecording(
                OUTLINED_BUTTON_HEIGHT_DP,
                kind = "outlinedButton",
                growthClass = RowGrowthClass.forTexts(texts),
                texts = texts,
                minH = OUTLINED_BUTTON_HEIGHT_DP,
                vPad = OUTLINED_BUTTON_V_PAD_DP,
                layoutFloorDp = ACCESSIBILITY_TOUCH_TARGET_LAYOUT_FLOOR_DP
            )
        }

        /** 실 chrome 의 `HorizontalDivider()` 대응 — 1dp 구분선. */
        fun divider(sb: StringBuilder) {
            sb.appendLine(
                "<div class=\"chrome-divider\" style=\"left:${CONTENT_LEFT_DP.px()}; top:${y.px()}; " +
                    "width:${CONTENT_WIDTH_DP.px()}; height:${DIVIDER_HEIGHT_DP.px()};\"></div>"
            )
            advanceRecording(DIVIDER_HEIGHT_DP, kind = "divider")
        }

        /**
         * `TextFieldDefaults.MinHeight`(56dp) — [TEXTFIELD_HEIGHT_DP], 여백 필드와 공유하는 동일
         * 토큰. 계급 B(표 불요, bodyLarge 값 텍스트는 census 비대상 — 항상 1줄 전제). 클램프
         * 하한 대비 bodyLarge 텍스트 높이 + [TEXTFIELD_V_PAD_DP](`OutlinedTextField` 수직
         * `contentPadding` — `TextFieldImplKt.class` javap 실측: `TextFieldPadding` 16dp×2 =
         * 32, fs=1.0: 24+32=56 정확 동일)를 [DesignPreviewGeometryReference] 가 산출한다.
         */
        fun dropdown(sb: StringBuilder, text: String) {
            sb.appendLine(
                "<div class=\"chrome-dropdown\" style=\"left:${CONTENT_LEFT_DP.px()}; top:${y.px()}; " +
                    "width:${CONTENT_WIDTH_DP.px()}; height:${TEXTFIELD_HEIGHT_DP.px()};\">" +
                    "$text ${svgIcon(ICON_D_ARROW_DROP_DOWN, ICON_GLYPH_DP)}</div>"
            )
            advanceRecording(
                TEXTFIELD_HEIGHT_DP,
                kind = "dropdown",
                growthClass = RowGrowthClass.B,
                texts = listOf(RowTextSlot("body-large")),
                minH = TEXTFIELD_HEIGHT_DP,
                vPad = TEXTFIELD_V_PAD_DP
            )
        }

        /**
         * SegmentedButton 행 — 선택 항목은 Check 아이콘([ICON_D_CHECK]), 비선택
         * 항목은 [SegItem.inactiveIconPathD] 가 있으면 그 아이콘을 슬롯에 emit 한다(DRAW 펜
         * 타입처럼 M3 `icon` 파라미터를 명시하는 세그먼트만 해당 — 실 컴포저블에서 `icon` 을
         * 명시하지 않는 세그먼트는 비선택 시 아이콘이 없다). [SegItem.alwaysShowIcon] 이면
         * 선택 여부와 무관하게 항상 [SegItem.inactiveIconPathD] 를 보인다(Check 로 교체하지
         * 않는다 — DRAW 펜 타입, D4=A `activeContent` 명시 배선 미러, 라벨은 빈 문자열이라
         * 아이콘만 emit 된다). **DOM 순서**: 라벨 텍스트를 먼저, 아이콘 `<svg>` 를 뒤에
         * emit 하고 `.chrome-segment` 의 `flex-direction: row-reverse` 로 시각 순서만
         * 반전한다 — `ChromeTabMockupParityTest` M2 의 `selectedLabels` 정규식이 태그 직후
         * 순수 텍스트(`>([^<]+)<`)를 요구하므로, 아이콘이 라벨보다 먼저 오면 그 캡처가 빈
         * 문자열이 된다(`.chrome-shape-btn` column-reverse 선례와 동형 구조). 라벨이 빈
         * 문자열인 항목(DRAW 펜 타입)은 `>` 직후 바로 `<svg` 가 와 이 정규식 자체가 매치하지
         * 않는다 — 실 노드에 라벨 Text 가 없는 상태(D4=A)와 정확히 대응한다.
         *
         * [small] 은 패턴 세그먼트(선/테두리 패턴, `InsertTab.kt:339`/`:544` 명시 labelSmall)
         * 한정 — 기본값은 labelLarge(`InsertTab.kt` 선 패턴 세그먼트 등 라벨 보유 세그먼트). 인라인 `font-size`
         * 재정의로 적용한다(신규 modifier class 가 아니다) — `ChromeTabMockupParityTest` M2 의
         * `selectedLabels` 정규식이 `class="chrome-segment chrome-segment--selected"` 정확한
         * 2-토큰 값을 요구해, 세 번째 class 토큰을 더하면 선택된 패턴 세그먼트에서 그 정규식이
         * 깨진다 — class 목록은 항상 원 2-토큰 형태로 유지하고 크기만 인라인으로 얹는다.
         *
         * 행 높이는 `max(`[SEGMENTED_HEIGHT_DP]`(fs=1.0 clamp 하한), 항목 결합 높이 +
         * `[SEGMENTED_V_PAD_DP]`)` 로 이 함수가 직접 산출한다(호출부 손전사 금지 — 대다수
         * 세그먼트는 lc=1 유지라 하한이 지배하지만, 항목 중 하나라도 다중 줄로 자라면 결합
         * 높이가 하한을 넘어설 수 있다, 예 DRAW 펜 타입 세그먼트).
         *
         * 가시 박스(컨테이너) top 은 행의 레이아웃 슬롯([ACCESSIBILITY_TOUCH_TARGET_LAYOUT_FLOOR_DP],
         * F-2) 안에서 수직 중앙 정렬된다 — 산출 높이가 슬롯 하한(48dp)을 넘어서면 오프셋은
         * 0 으로 소멸한다(자연 높이가 슬롯을 넘어서는 fs 고배율 구간에서 실기기 확장이
         * 사라지는 것과 동형).
         */
        fun segmented(
            sb: StringBuilder,
            items: List<SegItem>,
            small: Boolean = false
        ) {
            val texts = items.map { RowTextSlot(if (small) "label-small" else "label-large", it.lcRef) }
            val combinedHeight = texts.maxOf {
                DesignPreviewGeometryReference.textSlotHeightDp(it, DesignPreviewProfile.BASE_FONT_SCALE, profile.densityDpi)
            }
            val heightOverride = maxOf(SEGMENTED_HEIGHT_DP, combinedHeight + SEGMENTED_V_PAD_DP)
            val centerOffsetDp = maxOf(0.0, (ACCESSIBILITY_TOUCH_TARGET_LAYOUT_FLOOR_DP - heightOverride) / 2.0)
            sb.appendLine(
                "<div class=\"chrome-segmented\" style=\"left:${CONTENT_LEFT_DP.px()}; " +
                    "top:${(y + centerOffsetDp).px()}; width:${CONTENT_WIDTH_DP.px()}; " +
                    "height:${heightOverride.px()};\">"
            )
            // C4 — 세그먼트는 flex 신축 균등 분배가 아니라 절대 좌표로 균등 분할해 배치한다.
            val segmentWidth = CONTENT_WIDTH_DP / items.size
            val sizeOverride = if (small) {
                "font-size: var(--md-sys-typescale-label-small-size); " +
                    "line-height: var(--md-sys-typescale-label-small-line-height); " +
                    "font-weight: var(--md-sys-typescale-label-small-weight); " +
                    "letter-spacing: var(--md-sys-typescale-label-small-tracking); "
            } else {
                ""
            }
            items.forEachIndexed { index, item ->
                val cls = if (item.selected) "chrome-segment chrome-segment--selected" else "chrome-segment"
                val iconPathD = when {
                    item.alwaysShowIcon -> item.inactiveIconPathD
                    item.selected -> ICON_D_CHECK
                    else -> item.inactiveIconPathD
                }
                val display = if (iconPathD != null) {
                    "${item.label}${svgIcon(iconPathD, SEGMENTED_ICON_SIZE_DP)}"
                } else {
                    item.label
                }
                sb.appendLine(
                    "<div class=\"$cls\" style=\"left:${(index * segmentWidth).px()}; top:${0.0.px()}; " +
                        "width:${segmentWidth.px()}; height:${heightOverride.px()}; " +
                        "$sizeOverride\">$display</div>"
                )
            }
            sb.appendLine("</div>")
            // 형제 항목은 같은 y 를 공유하는 병렬 텍스트라 TextSlotCombine.MAX — 어느 한 항목이
            // 2줄로 자라면 그 항목만이 아니라 컨테이너 전체(모든 형제)가 그 높이를 수용해야
            // clip 없이 담는다(항목 중 하나라도 잘리면 그 항목의 결함이다). vPad
            // (SEGMENTED_V_PAD_DP)는 항목 내부 `SegmentedButtonContent` 가 쓰는
            // `ButtonDefaults.TextButtonContentPadding` 수직 성분 — `ButtonKt.class` javap
            // 실측: top 8 + bottom 8 = 16(대다수 세그먼트는 lc=1 유지라 결합 높이+vPad 가 40dp
            // 클램프 하한에 못 미쳐 하한이 지배한다. lc=2 로 자라는 인스턴스, 예 DRAW 펜 타입은
            // 결합 높이+vPad 가 하한을 넘어서 [heightOverride] 산출값이 곧 그 결합값이 된다).
            advanceRecording(
                heightOverride,
                kind = "segmented",
                growthClass = RowGrowthClass.forTexts(texts),
                texts = texts,
                combine = TextSlotCombine.MAX,
                minH = heightOverride,
                vPad = SEGMENTED_V_PAD_DP,
                layoutFloorDp = ACCESSIBILITY_TOUCH_TARGET_LAYOUT_FLOOR_DP,
                // 컨테이너(패널-직속, 등록 요소 1개 — defaultElementSpecs)의 지역 인덱스 0 이
                // items 전수를 실 DOM 문서 순서 그대로 중첩 자식으로 보유한다(D74=A — 행 max
                // 균일 기입, NestedCellHeightMode.ROW 단일 모드).
                nestedSpecs = mapOf(0 to items.indices.map { NestedCell(it) })
            )
        }

        /**
         * `Arrangement.SpaceEvenly` n 슬롯의 슬롯 좌측 x 좌표 열 — `gap = (CONTENT_WIDTH_DP −
         * n×slotDp) / (n+1)`, `xᵢ = CONTENT_LEFT_DP + (i+1)×gap + i×slotDp`. 인라인 팔레트 행
         * ([swatchRowSpaceEvenly])과 HOME BIUS 아이콘 버튼 행([iconButtonRow])이 공유하는 단일
         * 산식 원천이다(P1 — 둘 다 48dp 슬롯 SpaceEvenly 로 동일 기하를 낸다). 이 산식을 게이트
         * 기대값 재유도에 쓰지 않는다 — 손전사 리터럴만 pin 근거로 삼는다(R6,
         * `ChromeControlDimensionParityTest` CD1~CD4 KDoc 계보).
         */
        private fun spaceEvenlySlotLefts(n: Int, slotDp: Double): List<Double> {
            val gap = (CONTENT_WIDTH_DP - n * slotDp) / (n + 1)
            return (0 until n).map { index -> CONTENT_LEFT_DP + (index + 1) * gap + index * slotDp }
        }

        /**
         * 인라인 팔레트 행(HOME 텍스트 색·DRAW 펜/형광펜 색·INSERT 선/채우기 색·이미지 테두리
         * 색 6표면 공통, D8=C·D11=A) — 프리셋 [presetHexes](3색) + 트리거(4번째 슬롯, 현재색
         * [triggerHex])를 [SWATCH_SLOT_DP] 4슬롯 SpaceEvenly 로 배치한다. 프리셋은 [emitSwatch]
         * (36dp 시각 원, `SWATCH_VISUAL_DP`)로, 트리거는 [emitColorTrigger]로 emit 한다 — 트리거는
         * `Role.Button`(실 컴포넌트)이라 `chrome-swatch` 계열과 다른 class 를 쓴다(M6
         * RadioButton 계수 무오염).
         */
        fun swatchRowSpaceEvenly(sb: StringBuilder, presetHexes: List<String>, selectedIndex: Int, triggerHex: String) {
            val n = presetHexes.size + 1
            val slotLefts = spaceEvenlySlotLefts(n, SWATCH_SLOT_DP)
            val visualOffset = (SWATCH_SLOT_DP - SWATCH_VISUAL_DP) / 2.0
            presetHexes.forEachIndexed { index, hex ->
                emitSwatch(
                    sb, slotLefts[index] + visualOffset, y, SWATCH_VISUAL_DP, SWATCH_VISUAL_DP, hex,
                    index == selectedIndex
                )
            }
            emitColorTrigger(sb, slotLefts[presetHexes.size] + visualOffset, y, triggerHex)
            advanceRecording(
                SWATCH_SLOT_DP,
                kind = "swatchRow",
                elementSpecs = List(n) { 0.0 to ElementHeightMode.None }
            )
        }

        /**
         * 팔레트 트리거(4번째 슬롯) — 현재색 [SWATCH_VISUAL_DP] 원. 실 팝업 진입점의 우하단
         * `ArrowDropDown` 12dp 배지는 미러하지 않는다 — 스와치 primitive 가 leaf div 1개라는
         * 구조적 상한 안의 알려진 근사다. `chrome-color-trigger` class 는 `chrome-swatch` 와
         * 달리 font-size 를 갖지 않는다(글리프가 없다 — 22종 font-size class 집합 무접촉).
         */
        private fun emitColorTrigger(sb: StringBuilder, x: Double, y: Double, hex: String) {
            sb.appendLine(
                "<div class=\"chrome-color-trigger\" style=\"left:${x.px()}; top:${y.px()}; " +
                    "width:${SWATCH_VISUAL_DP.px()}; height:${SWATCH_VISUAL_DP.px()}; background:$hex;\"></div>"
            )
        }

        /**
         * HOME BIUS(Bold/Italic/Underline/Strikethrough) 아이콘 버튼 행 — [SWATCH_SLOT_DP] 와
         * 값이 같은 [ICON_BUTTON_SLOT_DP] 슬롯을 [spaceEvenlySlotLefts] 로 4슬롯 SpaceEvenly
         * 배치한다(P1 — OVERFLOW-5 해소, `Row(spacedBy(8.dp))` 순차 코어스 폐기). 시각 원
         * ([ICON_BUTTON_VISUAL_DP])은 각 슬롯 안에 센터링해 emit 한다(슬롯 자체는 emit 하지
         * 않는다 — Editor AppBar 선례와 동일, `editorAppBar` 함수).
         */
        fun iconButtonRow(sb: StringBuilder, glyphs: List<String>) {
            val n = glyphs.size
            val slotLefts = spaceEvenlySlotLefts(n, ICON_BUTTON_SLOT_DP)
            val visualOffset = (ICON_BUTTON_SLOT_DP - ICON_BUTTON_VISUAL_DP) / 2.0
            val visualTop = y + visualOffset
            glyphs.forEachIndexed { index, glyph ->
                val visualLeft = slotLefts[index] + visualOffset
                sb.appendLine(
                    "<div class=\"chrome-icon-btn\" style=\"left:${visualLeft.px()}; top:${visualTop.px()}; " +
                        "width:${ICON_BUTTON_VISUAL_DP.px()}; height:${ICON_BUTTON_VISUAL_DP.px()}; " +
                        "font-size:${ICON_GLYPH_DP.px()}; line-height: 1;\">$glyph</div>"
                )
            }
            // dy 는 emit 지역변수(visualTop)에서 그대로 유도한다 — 센터링 산식을 여기서
            // 재유도하면 emit 상수 변경 시 등록값만 조용히 낡는다(SSoT: emit 이 단일 원천).
            val iconDy = visualTop - y
            advanceRecording(
                ICON_BUTTON_SLOT_DP,
                kind = "iconButtonRow",
                elementSpecs = List(glyphs.size) { iconDy to ElementHeightMode.None }
            )
        }

        /**
         * 도형 타입 grid(intrinsic-hug 근사) — 좌측 정렬 + `FlowRow(maxItemsInEachRow = 3, spacedBy(8))`
         * 줄바꿈을 미러한다(`InsertTab.kt:196-199`). `FlowRow` 는 폭 기반 자동 줄바꿈을 수행하고
         * `maxItemsInEachRow = 3` 은 그 위에 얹히는 행당 아이템 수 **상한**이다 — 폭이 좁아지면
         * (라벨 폰트가 커지는 고 fontScale 등) 3 미만에서도 먼저 접힌다. 이 목업은 그 폭 기반
         * wrap 자체는 재현하지 않고(고정 `itemsPerRow` 배치를 동결 유지 — 셀 재배치 emit
         * 없음), 실기기 DEVICE census([DesignPreviewGeometryReference.SHAPE_GRID_ROW_COUNT])가
         * 확정한 fs 별 실 행 수를 세로 체인 성장에만 반영한다
         * ([DesignPreviewGeometryReference.shapeGridChainHeightDp] — "그리드당" 성장 모델. 가로
         * 배열은 동결 유지하고 세로 체인만 모델링한다). 셀 폭은 [shapeGridCellWidth] intrinsic-hug 근사, 셀
         * 높이는 [SHAPE_GRID_CELL_HEIGHT_DP](54dp, 고정 dp 합산이라 oracle 제외 대상이 아니다 —
         * 폭만 텍스트 파생이라 제외).
         *
         * 셀 내부는 아이콘(상)+라벨(하) 2단이나, 라벨을 소스상 **먼저**(아이콘보다 앞) 텍스트
         * 노드로 두고 `flex-direction: column-reverse` 로 시각 순서만 뒤집는다 —
         * `ChromeTabMockupParityTest` M2 의 `selectedLabels` 정규식이 "태그 직후 순 텍스트"를
         * 요구하므로, 라벨이 태그 바로 뒤 텍스트 노드여야 정규식이 선택 라벨을 추출할 수 있다.
         *
         * # 단일 성장 행 통합 — 행별 레코드가 아니라 그리드 전체 1개 레코드
         *
         * 그리드 항목 전체(`items`)를 [RowRecorder] 에 **단일** `shapeGridRow` 레코드로 등록한다.
         * `elementSpecs` 는 그리드 전체 셀 수(`items.size`)와 결속하고, 각 요소는 자기가 속한
         * DOM 행 인덱스(`index / itemsPerRow`, 가로 배열 동결 — 셀 재배치 emit 없음)를
         * [RowElement.gridRowIndex] 로 보유한다. 셀의 실 수직 오프셋은 그 인덱스와
         * **fs 시점 셀 높이**의 곱([DesignPreviewGeometryReference.shapeGridCellPitchDp])이다 —
         * 셀 높이([ElementHeightMode.Row], [rowHeightDp] 추종)가 fs 를 따라 자라므로 오프셋을
         * fs=1.0 스냅샷으로 고정하면 고 fontScale 에서 아래 행이 위 행을 파고든다.
         * fs=1.0 에서 이 곱은 `54 + 8 = 62dp` 로 emit 시점 배치와 정확히 같다.
         *
         * 체인 진행 폭은 셀 높이가 아니라
         * [DesignPreviewGeometryReference.shapeGridChainHeightDp](행 수 census 반영 그리드 전체
         * footprint)가 산출한다 — DOM 은 fs=1.0 행 수를 유지하고 체인만 census 행 수를 반영하므로,
         * census 가 DOM 보다 많은 행을 보고하는 fs 구간에서는 그리드 하단에 미사용 예약 폭이 남는다.
         */
        fun shapeGrid(sb: StringBuilder, items: List<ShapeGridItem>, selectedIndex: Int?, itemsPerRow: Int = 3) {
            if (items.isEmpty()) return // 빈 grid 는 emit·계측·전진 모두 없음(행 0개는 정상 입력이다).
            val gridTopY = y
            var x = CONTENT_LEFT_DP
            // fs=1.0 고정 DOM 행 수 — 실 항목 수·itemsPerRow 로만 결정되는 구조값이다(census
            // 의존 없음). SHAPE_GRID_ROW_COUNT[fs=1.0 토큰] 은 이 값과 항상 일치해야 하고,
            // 어긋남의 1차 검출은 chainBottom parity 게이트(RowRecorderGeometryReferenceTest)가
            // fail-loud 로 수행한다. 산출물 면의 DOM 행 수 pin(ChromeFontScaleHarnessJsonZipGateTest)
            // 이 같은 등가성을 한 번 더 본다.
            val gridRowCount = (items.size + itemsPerRow - 1) / itemsPerRow
            val gridHeightAtBaseDp = gridRowCount * SHAPE_GRID_CELL_HEIGHT_DP +
                (gridRowCount - 1) * SHAPE_GRID_GAP_DP
            val elementSpecs = items.indices.map { 0.0 to ElementHeightMode.Row }
            val gridRowSpecs = items.indices.associateWith { index -> index / itemsPerRow }
            var emittedCellCount = 0
            items.forEachIndexed { index, item ->
                val domRowIndex = index / itemsPerRow
                if (index > 0 && index % itemsPerRow == 0) {
                    x = CONTENT_LEFT_DP
                }
                val rowTopY = gridTopY + domRowIndex * (SHAPE_GRID_CELL_HEIGHT_DP + SHAPE_GRID_GAP_DP)
                val width = shapeGridCellWidth(item.label)
                val cls = if (index == selectedIndex) "chrome-shape-btn chrome-shape-btn--selected" else "chrome-shape-btn"
                val iconHtml = if (item.iconPathD != null) {
                    svgIcon(item.iconPathD, SHAPE_GRID_ICON_DP)
                } else {
                    "<div style=\"font-size:${SHAPE_GRID_ICON_DP.px()}; line-height: 1;\">${item.glyph}</div>"
                }
                sb.appendLine(
                    "<div class=\"$cls\" style=\"left:${x.px()}; top:${rowTopY.px()}; width:${width.px()}; " +
                        "height:${SHAPE_GRID_CELL_HEIGHT_DP.px()};\">${item.label}$iconHtml</div>"
                )
                emittedCellCount++
                x += width + SHAPE_GRID_GAP_DP
            }
            // 등록 요소 수 ↔ 실제 emit 된 div 수 결속 — elementSpecs 는 items 에서 유도되므로
            // 그 둘의 size 대조는 항등이다. 실 검출력은 emit 루프가 센 카운터와의 대조에 있다.
            check(elementSpecs.size == emittedCellCount) {
                "도형 grid 요소 결속 불일치 — 등록 요소 수 ${elementSpecs.size}, emit 된 셀 div 수 $emittedCellCount"
            }
            check(gridRowSpecs.values.max() == gridRowCount - 1) {
                "도형 grid 행 인덱스 결속 불일치 — 최대 행 인덱스 ${gridRowSpecs.values.max()}, DOM 행 수 $gridRowCount"
            }
            advanceRecording(
                gridHeightAtBaseDp,
                kind = "shapeGridRow",
                growthClass = RowGrowthClass.B,
                texts = listOf(RowTextSlot("label-small")),
                minH = SHAPE_GRID_CELL_HEIGHT_DP,
                vPad = SHAPE_GRID_V_PAD_DP,
                elementSpecs = elementSpecs,
                gridRowSpecs = gridRowSpecs
            )
        }

        /**
         * Slider 신형 재작화 — track 16dp + bar handle 4×44dp + tick [tickCount]개.
         * 3개 class(`chrome-slider-track`/`chrome-slider-fill`/`chrome-slider-thumb`) 를
         * 그대로 재사용해 M5(`ProgressBarRangeInfo` 수 ↔ `chrome-slider-track` 수) 계수를
         * 무변으로 유지한다 — `chrome-slider-track` 은 슬라이더당 정확히 1건(inactive 구간)만
         * emit 하고 active 구간은 `chrome-slider-fill` 이 담당한다.
         *
         * handle 좌우로 [SLIDER_HANDLE_TRACK_GAP_DP](`SliderTokens.ActiveHandlePadding` javap
         * 실측) 만큼 간격을 두고 fill/track 을 나눈다. handle 인접단 소코너
         * ([SLIDER_INNER_CORNER_DP])는 시각 근사이고 oracle 비대상이다(`ChromeControlDimensionParityTest`
         * CD5 KDoc — Slider 내부 기하는 단일 semantics 노드라 전체 bounds 까지만 오라클 대상).
         *
         * [tickCount] 는 실 `Slider(steps = n)` 의 `n + 2`(양끝 포함) 를 그대로 미러한다 — DRAW
         * 두께 `steps=18` → 20, INSERT 두께/테두리 두께 `steps=8` → 10(`DrawTab.kt:280`,
         * `InsertTab.kt:311`/`:516`). handle 중심 x = `sliderFraction` SSoT 그대로(기존 산식 불변).
         *
         * 행은 [ACCESSIBILITY_TOUCH_TARGET_LAYOUT_FLOOR_DP](48dp) 레이아웃 슬롯을 예약한다 —
         * `outlinedButton`/`segmented` 와 동형(F-2)으로, 가시 콘텐츠(44dp) 는 그 슬롯 안에서
         * 수직 중앙 정렬([centerOffsetDp] = `(48−44)/2=2.0`, 실기기 핸들 top +2.286dp 실측과
         * 판독오차 내 정합)된다 — track/fill/thumb/tick 전부가 `y` 가 아니라 `y + centerOffsetDp`
         * (= [rowY]) 기준으로 배치된다.
         */
        fun slider(sb: StringBuilder, fraction: Double, tickCount: Int) {
            val centerOffsetDp = (ACCESSIBILITY_TOUCH_TARGET_LAYOUT_FLOOR_DP - SLIDER_ROW_HEIGHT_DP) / 2.0
            val rowY = y + centerOffsetDp
            val trackY = rowY + (SLIDER_ROW_HEIGHT_DP - SLIDER_TRACK_HEIGHT_DP) / 2.0
            val handleY = rowY + (SLIDER_ROW_HEIGHT_DP - SLIDER_HANDLE_HEIGHT_DP) / 2.0
            val handleCenterX = CONTENT_LEFT_DP + CONTENT_WIDTH_DP * fraction
            val handleLeft = handleCenterX - SLIDER_HANDLE_WIDTH_DP / 2.0
            val handleRight = handleCenterX + SLIDER_HANDLE_WIDTH_DP / 2.0
            val contentRight = CONTENT_LEFT_DP + CONTENT_WIDTH_DP

            val fillRight = (handleLeft - SLIDER_HANDLE_TRACK_GAP_DP).coerceIn(CONTENT_LEFT_DP, contentRight)
            val fillWidth = fillRight - CONTENT_LEFT_DP
            sb.appendLine(
                "<div class=\"chrome-slider-fill\" style=\"left:${CONTENT_LEFT_DP.px()}; " +
                    "top:${trackY.px()}; width:${fillWidth.px()}; height:${SLIDER_TRACK_HEIGHT_DP.px()}; " +
                    "border-radius: var(--md-sys-shape-corner-full) ${SLIDER_INNER_CORNER_DP.px()} " +
                    "${SLIDER_INNER_CORNER_DP.px()} var(--md-sys-shape-corner-full);\"></div>"
            )

            val trackLeft = (handleRight + SLIDER_HANDLE_TRACK_GAP_DP).coerceIn(CONTENT_LEFT_DP, contentRight)
            val trackWidth = contentRight - trackLeft
            sb.appendLine(
                "<div class=\"chrome-slider-track\" style=\"left:${trackLeft.px()}; top:${trackY.px()}; " +
                    "width:${trackWidth.px()}; height:${SLIDER_TRACK_HEIGHT_DP.px()}; " +
                    "border-radius: ${SLIDER_INNER_CORNER_DP.px()} var(--md-sys-shape-corner-full) " +
                    "var(--md-sys-shape-corner-full) ${SLIDER_INNER_CORNER_DP.px()};\"></div>"
            )

            sb.appendLine(
                "<div class=\"chrome-slider-thumb\" style=\"left:${handleLeft.px()}; top:${handleY.px()}; " +
                    "width:${SLIDER_HANDLE_WIDTH_DP.px()}; height:${SLIDER_HANDLE_HEIGHT_DP.px()}; " +
                    "border-radius: var(--md-sys-shape-corner-full);\"></div>"
            )

            val tickY = trackY + (SLIDER_TRACK_HEIGHT_DP - SLIDER_TICK_SIZE_DP) / 2.0
            for (i in 0 until tickCount) {
                val tickCenterX = CONTENT_LEFT_DP + CONTENT_WIDTH_DP * i / (tickCount - 1).toDouble()
                val tickX = tickCenterX - SLIDER_TICK_SIZE_DP / 2.0
                sb.appendLine(
                    "<div class=\"chrome-slider-tick\" style=\"left:${tickX.px()}; top:${tickY.px()}; " +
                        "width:${SLIDER_TICK_SIZE_DP.px()}; height:${SLIDER_TICK_SIZE_DP.px()};\"></div>"
                )
            }
            // emit 순서(fill → track → thumb → tick×tickCount) 그대로 요소를 등록한다 — fill/track
            // 은 같은 trackY, thumb 는 handleY, tick 은 tickY(모두 [rowY], 즉 이미 중앙 정렬된
            // 행 top 대비 dp 오프셋이다 — JS 엔진 `computeToolbarSection` 이 `y + centerOff` 를
            // 먼저 계산해 넘기므로[centerOffsetDp] 를 여기서 다시 얹으면 이중 계상이 된다).
            val sliderElementSpecs = listOf(
                (trackY - rowY) to ElementHeightMode.None, // fill
                (trackY - rowY) to ElementHeightMode.None, // track
                (handleY - rowY) to ElementHeightMode.None // thumb
            ) + List(tickCount) { (tickY - rowY) to ElementHeightMode.None }
            advanceRecording(
                SLIDER_ROW_HEIGHT_DP,
                kind = "slider",
                elementSpecs = sliderElementSpecs,
                layoutFloorDp = ACCESSIBILITY_TOUCH_TARGET_LAYOUT_FLOOR_DP
            )
        }

        /**
         * [lcRef] 가 기준점(fs=1.0)에서 이미 다중 줄([ChromeFontScaleLineCounts] lineCount≥2)
         * 이면 잉크 pitch 를 다중 줄 가산항([DesignPreviewGeometryReference.additiveLineHeightDp])
         * 으로 인라인 고정하는 CSS 선언 문자열을 반환한다(정적 커밋 상태의 다중 줄
         * 슬롯도 엔진 `apply()` 와 동일한 인라인 기입 규약을 따라야 하므로 생성기가 이 지점에서
         * 정적으로 emit 한다). 단일 줄이면 빈 문자열(CSS class 기본값 — 자연 라인박스 — 그대로).
         *
         * 배선 범위 = switchRow title/subtitle 4역할 인스턴스로 축소 확정(추인, 원 확장
         * 근거는 stale — 미배선 잔여는 계약에 공시) — 결정 원장은 Iteration 10 Planning
         * 문서의 사후 추인 기록 절에 있다. 이 축소 확정이 직전 Iteration 마무리 기록에서
         * blocking 으로 남았던 미배선 잔여 항목의 해소 근거다.
         */
        private fun multiLineInlineLineHeightStyle(role: String, lcRef: String?): String {
            if (lcRef == null) return ""
            val baseFsToken = DesignPreviewProfile.BASE_FONT_SCALE.toFontScaleToken()
            val lineCount = ChromeFontScaleLineCounts.table.getValue(lcRef).getValue(baseFsToken).lineCount
            if (lineCount <= 1) return ""
            val additiveDp = DesignPreviewGeometryReference.additiveLineHeightDp(
                role,
                DesignPreviewProfile.BASE_FONT_SCALE,
                profile.densityDpi
            )
            return "line-height:${additiveDp.px()}; "
        }

        /**
         * Switch 행 — 이원 치수 모델(F-4 실측 반영) 시각 track 52×32 를 행 우단에 배치하고, thumb
         * on 24dp/off 16dp 를 track 내 센터링(반 트랙-썸 차 산술 — on 우측 인셋과 off 좌측 인셋
         * 모두 `(트랙높이−썸크기)/2` 로 동일 산식이다)한다.
         *
         * 타이틀/서브타이틀은 bodyMedium/bodySmall 자연 라인박스 텍스트 블록이다 — 행 높이는
         * `max(`[SWITCH_ROW_MIN_HEIGHT_DP]`(Switch 최소 터치 슬롯), 제목+설명 결합 높이) + `[vPad]``
         * 으로 이 함수가 직접 산출한다(호출부 손전사 금지 — 자연 라인박스·다중 줄 가산항이 자랄
         * 때마다 호출부 리터럴을 따로 갱신해야 하는 drift 원천을 제거한다).
         *
         * 클램프 하한과 패딩의 결합 순서가 곱셈적으로 중요하다 — 실 `Row` 는 `padding` 을
         * **콘텐츠 바깥**에 두므로(`DrawTab.kt:146` `.padding(vertical = 8.dp)`), 터치 슬롯 하한은
         * 콘텐츠 높이에만 걸리고 패딩은 그 위에 더해진다. 하한을 결합 높이+패딩 전체에 걸면
         * 텍스트가 하한보다 짧은 저 fontScale 구간에서 행이 실 하한보다 [vPad] 만큼 얕아진다.
         * 그래서 [RowRecord.minH] 로 등록하는 클램프 하한도
         * `SWITCH_ROW_MIN_HEIGHT_DP + vPad`(Section 0: 64, Section 4: 48)이며,
         * [DesignPreviewGeometryReference.rowHeightDp] 의 `max(minH, 결합 + vPad)` 와 항등이다.
         *
         * [vPad] 는 실 `padding(vertical=…)` 의 수직 성분을 호출부가 그대로 넘긴다(Section 0:
         * 8dp×2=16, Section 4: 0 — 패딩 부재). 텍스트 블록은 행 안에서 수직 센터링해 배치한다.
         */
        fun switchRow(
            sb: StringBuilder,
            title: String,
            subtitle: String,
            on: Boolean,
            vPad: Double,
            titleLcRef: String? = null,
            subtitleLcRef: String? = null
        ) {
            // fs=1.0 실 lineCount(등재 없으면 1 — DesignPreviewGeometryReference.lineCount 계약)
            // 을 그대로 반영한다 — 결정론 기하 엔진 compute(100) 의 textH() 산식과 정확히
            // 동일해야 텍스트 중앙 정렬 textTop 이 EN-6/EN-4 fs=1.0 동등을 만족한다(
            // Section 4 subtitle 이 fs=1.0 에서도 2줄이라 더 이상 고정 16dp 가 아니다).
            val titleHeight = DesignPreviewGeometryReference.textSlotHeightDp(
                RowTextSlot("body-medium", titleLcRef),
                DesignPreviewProfile.BASE_FONT_SCALE,
                profile.densityDpi
            )
            val subtitleHeight = DesignPreviewGeometryReference.textSlotHeightDp(
                RowTextSlot("body-small", subtitleLcRef),
                DesignPreviewProfile.BASE_FONT_SCALE,
                profile.densityDpi
            )
            val clampFloor = SWITCH_ROW_MIN_HEIGHT_DP + vPad
            val rowHeight = maxOf(clampFloor, titleHeight + subtitleHeight + vPad)
            // 실 `Row` 는 텍스트 `Column` 이 `weight(1f)` 로 잔여 폭 전부를 차지하고(`DrawTab.kt:150`),
            // `Arrangement.SpaceBetween` 은 weighted 자식 하나가 잔여 폭을 전부 소비하는 구성에서
            // 분배할 여유 폭이 없어 추가 간격을 만들지 않는다 — track 좌측까지의 폭 전부가 텍스트
            // Column 몫이다. 별도 간격 상수를 빼면 실 레이아웃과 어긋난다.
            val textWidth = CONTENT_WIDTH_DP - SWITCH_TRACK_WIDTH_DP
            val textTop = y + (rowHeight - (titleHeight + subtitleHeight)) / 2.0
            sb.appendLine(
                "<div class=\"chrome-value\" style=\"left:${CONTENT_LEFT_DP.px()}; top:${textTop.px()}; " +
                    "width:${textWidth.px()}; height:${titleHeight.px()}; " +
                    "${multiLineInlineLineHeightStyle("body-medium", titleLcRef)}\">$title</div>"
            )
            sb.appendLine(
                "<div class=\"chrome-sublabel\" style=\"left:${CONTENT_LEFT_DP.px()}; " +
                    "top:${(textTop + titleHeight).px()}; width:${textWidth.px()}; " +
                    "height:${subtitleHeight.px()}; " +
                    "${multiLineInlineLineHeightStyle("body-small", subtitleLcRef)}\">$subtitle</div>"
            )
            val trackX = CONTENT_LEFT_DP + CONTENT_WIDTH_DP - SWITCH_TRACK_WIDTH_DP
            val trackY = y + (rowHeight - SWITCH_TRACK_HEIGHT_DP) / 2.0
            val trackCls = if (on) "chrome-switch-track chrome-switch-track--on" else {
                "chrome-switch-track chrome-switch-track--off"
            }
            sb.appendLine(
                "<div class=\"$trackCls\" style=\"left:${trackX.px()}; top:${trackY.px()}; " +
                    "width:${SWITCH_TRACK_WIDTH_DP.px()}; height:${SWITCH_TRACK_HEIGHT_DP.px()};\"></div>"
            )
            val thumbSize = if (on) SWITCH_THUMB_ON_DP else SWITCH_THUMB_OFF_DP
            val thumbInset = (SWITCH_TRACK_HEIGHT_DP - thumbSize) / 2.0
            val thumbX = if (on) trackX + SWITCH_TRACK_WIDTH_DP - thumbSize - thumbInset else trackX + thumbInset
            val thumbCls = if (on) "chrome-switch-thumb chrome-switch-thumb--on" else "chrome-switch-thumb"
            sb.appendLine(
                "<div class=\"$thumbCls\" style=\"left:${thumbX.px()}; " +
                    "top:${(trackY + thumbInset).px()}; width:${thumbSize.px()}; " +
                    "height:${thumbSize.px()};\"></div>"
            )
            // 제목·설명 텍스트 슬롯을 TextSlotCombine.SUM 으로 쌓는다 — [rowHeight] 는 이 함수가
            // `max(SWITCH_ROW_MIN_HEIGHT_DP, 결합 높이 + vPad)` 로 직접 산출하므로
            // [DesignPreviewGeometryReference.rowHeightDp] 의 재계산과 항상 정확히 같다(양쪽이
            // 같은 [SWITCH_ROW_MIN_HEIGHT_DP] 클램프 하한을 공유). Section 4 설명은 fs=1.0 에서도
            // 2줄이라(실기기 재확정 곡선) 결합 높이가 48dp 터치 슬롯 클램프를 넘어선다.
            // emit 순서(title → sub → track → thumb) 그대로 등록한다 — 넷 다 엔진의 switchRow
            // 전용 fs-가변 배치 산식([ElementHeightMode.SwitchRowSpecial])을 따르므로 dyDp 는
            // 행 top(y) 대비 emit 시점 오프셋을 그대로 싣는다(fs=1.0 표시값 그 자체).
            val texts = listOf(
                RowTextSlot("body-medium", titleLcRef),
                RowTextSlot("body-small", subtitleLcRef)
            )
            advanceRecording(
                rowHeight,
                kind = "switchRow",
                growthClass = RowGrowthClass.forTexts(texts),
                texts = texts,
                minH = clampFloor,
                vPad = vPad,
                elementSpecs = listOf(
                    (textTop - y) to ElementHeightMode.SwitchRowSpecial,
                    (textTop + titleHeight - y) to ElementHeightMode.SwitchRowSpecial,
                    (trackY - y) to ElementHeightMode.SwitchRowSpecial,
                    (trackY + thumbInset - y) to ElementHeightMode.SwitchRowSpecial
                )
            )
        }

        /**
         * 계급 B(census 비대상) — 좌 labelMedium(`.chrome-label`)·우 bodySmall(`.chrome-sublabel`)
         * 병렬 2박스가 같은 y 를 공유하므로 [TextSlotCombine.MAX] 로 결합한다(행 높이 = 둘 중 큰
         * 쪽). 두 박스는 실 `DrawTab.kt:291-301` 처럼 독립 `Text` 라 서로의 높이에 종속되지
         * 않는다 — [ElementHeightMode.Text] 로 각자 자기 typescale role 을 추종하도록 등록한다
         * (행 높이 [ElementHeightMode.Row] 를 쓰면 짧은 쪽 박스가 긴 쪽 높이까지 부풀어 실
         * 컴포저블과 어긋난다).
         */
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
            advanceRecording(
                LABEL_HEIGHT_DP,
                kind = "valueRow",
                growthClass = RowGrowthClass.B,
                texts = listOf(RowTextSlot("label-medium"), RowTextSlot("body-small")),
                combine = TextSlotCombine.MAX,
                minH = LABEL_HEIGHT_DP,
                elementSpecs = listOf(
                    0.0 to ElementHeightMode.Text("label-medium"),
                    0.0 to ElementHeightMode.Text("body-small")
                )
            )
        }

        /**
         * `OutlinedTextField` 4개를 2×2 그리드로 배치한다 (LAYOUT 사용자 정의 여백 필드) —
         * 그리드 행마다 **label 행 + field 행 2행**으로 분해한다.
         *
         * floating label("상단" 등)이 field 셀 상단 경계보다 위(M3 아웃라인 라벨 관용)에
         * 그려져야 하는데, 박스 자식으로 음수 top 을 주면 CT-3(containment)를 위반하므로
         * 형제 배치가 구조 제약이다 — 이 제약을 dy 오프셋(fs 성장 시 위치가 어긋나는 형태)이
         * 아니라 **행 구조**로 만족시킨다: label 행(`RowTextSlot("body-small")`, 높이 = 그
         * 자연 라인박스, `gapAfterDp = 8.0`)이 먼저 그 자리를 실제로 소비하고, field 행
         * (`TEXTFIELD_HEIGHT_DP` 56dp 클램프, 값+단위("mm")를 하나의 텍스트 노드로 근사
         * 표시 — C4)이 그 바로 아래에서 시작한다. 두 행 모두 요소 dy 는 0 이다(행-상대 top
         * 자체가 위치를 표현).
         *
         * 앵커 `label 하단 ≡ field 상단 − 8dp` 의 정확 성립 구간은 폰트 스케일 1.0 이상이다 —
         * label 행에는 fs 불변 클램프 하한(`minH`)이 걸려 있고 label 요소 자신은 폰트 스케일을
         * 따라 줄어들므로, 1.0 미만 구간에서는 그 클램프 잔차(하한 × (1 − fs))만큼 label 박스
         * 하단이 앵커보다 위에 남는다. 행 순서가 만드는 구조적 보장은 "label 이 field 위 자리를
         * 실제로 소비한다"는 것까지이고, 등호 자체는 그 구간에서만 정확하다.
         */
        fun textFieldGrid(sb: StringBuilder, fields: List<Pair<String, String>>) {
            val cols = 2
            val gap = 8.0
            val labelGap = 8.0
            val cellWidth = (CONTENT_WIDTH_DP - (cols - 1) * gap) / cols
            val cellHeight = TEXTFIELD_HEIGHT_DP
            val floatingLabelHeight = DesignPreviewGeometryReference.singleLineBoxDp(
                "body-small",
                DesignPreviewProfile.BASE_FONT_SCALE
            )
            val gridRowCount = (fields.size + cols - 1) / cols
            for (rowIndex in 0 until gridRowCount) {
                val fieldsInRow = minOf(cols, fields.size - rowIndex * cols)
                val labelRowTop = y
                for (col in 0 until fieldsInRow) {
                    val (label, _) = fields[rowIndex * cols + col]
                    val cellX = CONTENT_LEFT_DP + col * (cellWidth + gap)
                    sb.appendLine(
                        "<div class=\"chrome-sublabel\" style=\"left:${(cellX + 12.0).px()}; " +
                            "top:${labelRowTop.px()}; width:${(cellWidth - 24.0).px()}; " +
                            "height:${floatingLabelHeight.px()};\">$label</div>"
                    )
                }
                // label 행 — 자연 라인박스(body-small)가 그 자체로 minH(분해-유래 등호, "label"/
                // "valueRow" 행과 동형). 열이 나란한 label 들은 [TextSlotCombine.MAX] 로
                // 결합한다(같은 y 를 공유, valueRow 동형) — 동일 role 이라 실값은 늘 하나다.
                recorder.record(
                    kind = "textFieldGridLabelRow",
                    growthClass = RowGrowthClass.B,
                    gapAfterDp = labelGap,
                    texts = List(fieldsInRow) { RowTextSlot("body-small") },
                    combine = TextSlotCombine.MAX,
                    minH = floatingLabelHeight,
                    elementSpecs = List(fieldsInRow) { 0.0 to ElementHeightMode.Text("body-small") }
                )
                y = advanceY(y, floatingLabelHeight, labelGap)

                val fieldRowTop = y
                for (col in 0 until fieldsInRow) {
                    val (_, value) = fields[rowIndex * cols + col]
                    val cellX = CONTENT_LEFT_DP + col * (cellWidth + gap)
                    sb.appendLine(
                        "<div class=\"chrome-textfield\" style=\"left:${cellX.px()}; top:${fieldRowTop.px()}; " +
                            "width:${cellWidth.px()}; height:${cellHeight.px()};\">$value mm</div>"
                    )
                }
                val gapAfter = if (rowIndex == gridRowCount - 1) spacing else gap
                recorder.record(
                    kind = "textFieldGridRow",
                    growthClass = RowGrowthClass.B,
                    gapAfterDp = gapAfter,
                    texts = listOf(RowTextSlot("body-large")),
                    minH = cellHeight,
                    vPad = TEXTFIELD_V_PAD_DP,
                    elementSpecs = (0 until fieldsInRow).map { 0.0 to ElementHeightMode.Row }
                )
                y = advanceY(y, cellHeight, gapAfter)
            }
        }
    }

    /**
     * HOME 탭 콘텐츠. [chainBottomDpOut] 이 주어지면 [Cursor] 진행이 마지막 요소 뒤에 도달하는
     * 패널-상대 `y`(dp) 를 전달한다 — `RowRecorderGeometryReferenceTest` 가 emit-side 값으로
     * 소비하는 부수 출력 채널이다(별도 재계산 없음, 값 SSoT 는 이 함수의 [Cursor] 진행 그
     * 자체). [rowRecorderOut]
     * 이 주어지면 이 [Cursor] 가 적재한 행 레코드 전수([RowRecorder])를 전달한다 — 동일한
     * [Cursor] 진행의 또 다른 부수 출력 채널(값 SSoT 는 여전히 이 함수의 [Cursor] 진행 그
     * 자체, 재계산 없음). 테스트가 [DesignPreviewGeometryReference] 를 실 emit 진행과
     * 대조할 수 있도록 `internal` 가시성을 둔다(이 클래스 전체가 test 소스셋 전용 도구).
     */
    internal fun homeTabContent(
        chainBottomDpOut: ((Double) -> Unit)? = null,
        rowRecorderOut: ((RowRecorder) -> Unit)? = null
    ): String {
        val c = Cursor(SECTION_SPACING_HOME_DP)
        val html = buildString {
            c.label(this, "폰트 크기")
            c.dropdown(this, "12 pt")
            c.spacer(4.0) // HomeTab.kt:112 Spacer(Modifier.height(4.dp))
            c.label(this, "서식")
            // 신규 문서 기본 SimpleTextFormat 은 isBold=false — B/I/U/S 4버튼 전부 비활성이다
            // (HomeTab 은 tint 만 변경할 뿐 배경을 바꾸지 않아 비활성 시 시각 강조가 없다).
            c.iconButtonRow(this, listOf("B", "I", "U", "S"))
            c.spacer(8.0) // HomeTab.kt:197 — BIUS 행/정렬 섹션 사이 무조건부 Spacer(8.dp)
            c.label(this, "정렬")
            c.spacer(8.0) // HomeTab.kt:208 — 정렬 버튼 미구현(플레이스홀더만) Spacer(8.dp) 반영
            c.label(this, "텍스트 색상")
            // 인라인 프리셋 3(TEXT_SWATCH_PRESET_INDICES) + 트리거(D8=C·D10=A). 기본
            // SimpleTextFormat 색은 Black(팔레트 인덱스 0 = 프리셋 0번째)이 기본 선택.
            val textPresetHexes = TEXT_SWATCH_PRESET_INDICES.map { TEXT_SWATCH_HEXES[it] }
            c.swatchRowSpaceEvenly(
                this,
                textPresetHexes,
                selectedIndex = 0,
                triggerHex = TEXT_SWATCH_HEXES[0]
            )
        }
        chainBottomDpOut?.invoke(c.y)
        rowRecorderOut?.invoke(c.recorder)
        return html
    }

    /**
     * DRAW 탭 콘텐츠 — [penConfig] 의 펜 타입에 따라 색상·두께 섹션 노출이 갈린다
     * (지우개는 두 섹션 모두 부재 — `DrawTab.kt` Section 2/3 조건 분기 대응).
     *
     * 형광펜 전환 변형(`ChromeStageVariant.DRAW_HIGHLIGHTER`)은 `PenConfig.highlighter()`
     * (기본 인자 `HighlighterColors.YELLOW`, D13=C 착지 후 실기기가 도달하는 상태)를 쓴다 —
     * `PenConfig().withPenType(HIGHLIGHTER)`(색상 보존, BLACK carry-over)는 형광펜 팔레트
     * 어느 색과도 일치하지 않는 선택-없음 상태를 만들어, 선택이 성립하는 M7 을 검증할 수
     * 없는 vacuous fixture였다.
     *
     * [chainBottomDpOut] 이 주어지면 이 변형의 [Cursor] 진행이 마지막 요소 뒤에 도달하는
     * 패널-상대 `y`(dp) 를 전달한다 — `RowRecorderGeometryReferenceTest` 가 emit-side 값으로
     * 소비하는 부수 출력 채널이다(별도 재계산 없음, 값 SSoT 는 이 함수의 [Cursor] 진행 그
     * 자체). [rowRecorderOut] 은 [homeTabContent] 와 동형의 행 레코드 채널이다.
     */
    internal fun drawTabContent(
        penConfig: PenConfig = PenConfig.default(),
        chainBottomDpOut: ((Double) -> Unit)? = null,
        rowRecorderOut: ((RowRecorder) -> Unit)? = null
    ): String {
        val c = Cursor(SECTION_SPACING_DP)
        val html = buildString {
            c.label(this, "입력 모드")
            // Section 0(입력 모드) 행 — "활성화 시 화면 터치로 손글씨 입력" subtitle 이 fs=1.0 에서도
            // 2줄이라(실기기 재확정 곡선) 제목+설명 자연 라인박스 결합 높이가 `padding(vertical=8.dp)`
            // ×2 = 16 을 더해 48dp 터치 슬롯 클램프를 넘어선다 — [DesignPreviewChromeMockupGenerator.switchRow]
            // 가 이 결합 높이를 직접 산출한다(호출부 리터럴 손전사 아님, DrawTab.kt:146).
            c.switchRow(
                this, "손글씨 입력 모드", "활성화 시 화면 터치로 손글씨 입력", on = true,
                vPad = SWITCH_ROW_SECTION0_V_PAD_DP,
                titleLcRef = "draw.switch0.title", subtitleLcRef = "draw.switch0.subtitle"
            )
            c.spacer(8.0) // DrawTab.kt:167 — Section 0/1 사이 무조건부 Spacer(8.dp)
            c.label(this, "펜 타입")
            // D4=A — 라벨 없이 도구 아이콘(Create/Brush/InkHighlighterIcon/InkEraserIcon)만 emit 한다
            // (alwaysShowIcon — 선택 상태에서도 Check 로 교체되지 않고 도구 정체가 유지된다).
            // lcRef 는 null 이다 — 아이콘 전용은 census 텍스트-랩 성장 대상이 아니다.
            c.segmented(
                this,
                listOf(
                    SegItem("", penConfig.penType == PenType.PEN, ICON_D_CREATE, alwaysShowIcon = true),
                    SegItem(
                        "",
                        penConfig.penType == PenType.PRESSURE_PEN,
                        ICON_D_BRUSH,
                        alwaysShowIcon = true
                    ),
                    SegItem(
                        "",
                        penConfig.penType == PenType.HIGHLIGHTER,
                        ICON_D_INK_HIGHLIGHTER,
                        alwaysShowIcon = true
                    ),
                    SegItem("", penConfig.penType == PenType.ERASER, ICON_D_INK_ERASER, alwaysShowIcon = true)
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
                // 인라인 프리셋 3(기본 presetIndices [0,1,2]) + 트리거(D8=C). 프리셋
                // 밖 색이 선택 상태이면(예: 형광펜 검정 carry-over) 인라인 스와치는 전건
                // 비선택이고 트리거만 현재색을 표시한다.
                val presetHexes = paletteHexes.take(3)
                val selectedIndex = paletteColors.indexOf(penConfig.color).takeIf { it in presetHexes.indices } ?: -1
                val triggerHex = if (penConfig.penType == PenType.HIGHLIGHTER) {
                    penConfig.color.cssRgba()
                } else {
                    penConfig.color.cssHex()
                }
                c.swatchRowSpaceEvenly(this, presetHexes, selectedIndex, triggerHex)
                c.valueRow(this, "두께", "${penConfig.baseWidth.toInt()}pt")
                // DrawTab.kt:280 steps=18 → tickCount 20(양끝 포함)
                c.slider(this, fraction = sliderFraction(penConfig.baseWidth.toDouble(), 1.0, 20.0), tickCount = 20)
            }
            // Section 4(스타일러스) 행 — 패딩 없이(vPad=0) DrawTab.kt:302 Switch 최소 터치
            // 슬롯(48dp)이 클램프 하한이나, "터치 입력 무시 (향후 구현 예정)" subtitle 이 fs=1.0
            // 에서도 2줄이라(실기기 재확정 곡선) 제목+설명 자연 라인박스 결합 높이가 그 하한을
            // 넘어선다 — [DesignPreviewChromeMockupGenerator.switchRow] 가 결합 높이를 직접 산출한다.
            c.switchRow(
                this, "스타일러스 펜만 사용", "터치 입력 무시 (향후 구현 예정)", on = false,
                vPad = 0.0,
                titleLcRef = "draw.switch4.title", subtitleLcRef = "draw.switch4.subtitle"
            )
        }
        chainBottomDpOut?.invoke(c.y)
        rowRecorderOut?.invoke(c.recorder)
        return html
    }

    /** [LineDash] 의 한글 표시 이름 — `InsertTab.kt` `displayName()` 과 동일한 근사 미러 표기. */
    private fun LineDash.mockupLabel(): String = when (this) {
        LineDash.SOLID -> "실선"
        LineDash.DASH -> "파선"
        LineDash.DOT -> "점선"
        LineDash.DASH_DOT -> "혼합"
    }

    /** [LineDash] 의 [ChromeFontScaleLineCounts] 행 인스턴스 주소 접미 — `insert.*Dash.{접미}` 키. */
    private fun LineDash.lcRefKey(): String = when (this) {
        LineDash.SOLID -> "solid"
        LineDash.DASH -> "dash"
        LineDash.DOT -> "dot"
        LineDash.DASH_DOT -> "dashDot"
    }

    /**
     * INSERT 탭 콘텐츠.
     *
     * `selectedImageStyle` 이 non-null 이면 Image 선택 중 — 선 색상/두께/패턴/채우기
     * 그룹이 Image 테두리 섹션(토글/색상/두께/패턴 + 자르기 토글)으로 전환된다
     * (`InsertTab.kt` 패널 전환 분기 대응). 도형 grid 는 두 경로 모두 항상 표시되며,
     * [selectedShapeIndex] 가 있는 항목만 선택 강조(`ShapeDrawing` 모드 1차 게이트 대응 —
     * Image 선택 중에는 항상 null 이라 무강조).
     *
     * [chainBottomDpOut] 이 주어지면 이 탭 콘텐츠의 [Cursor] 진행이 마지막 요소 뒤에 도달하는
     * 패널-상대 `y`(dp) 를 전달한다(탭 `spacing` 만큼 시각적 하단보다 큰 값 —
     * `RowRecorderGeometryReferenceTest` 가 emit-side 값으로 소비하는 부수 출력 채널이다,
     * 별도 재계산 없음, 값 SSoT 는 이 함수의 [Cursor] 진행 그 자체). INSERT 는 실코드 `verticalScroll` 보유로
     * badge 세로 예산 부기 대상이 아니지만, 채널 자체는 HOME/DRAW 와 대칭으로 유지한다.
     * [rowRecorderOut] 은 [homeTabContent] 와 동형의 행 레코드 채널이다.
     */
    internal fun insertTabContent(
        shapeStyle: ShapeStyle = ShapeStyle.DEFAULT,
        selectedImageStyle: ImageStyle? = null,
        selectedShapeIndex: Int? = null,
        chainBottomDpOut: ((Double) -> Unit)? = null,
        rowRecorderOut: ((RowRecorder) -> Unit)? = null
    ): String {
        val c = Cursor(SECTION_SPACING_DP)
        val html = buildString {
        c.label(this, "페이지")
        c.outlinedButton(this, "페이지 나누기", ICON_D_INSERT_PAGE_BREAK, lcRef = "insert.pageBreakButton")
        c.divider(this)
        c.label(this, "이미지")
        c.outlinedButton(this, "갤러리에서 선택", ICON_D_IMAGE, lcRef = "insert.imageInsertButton")
        c.divider(this)
        c.label(this, "도형 타입")
        c.shapeGrid(this, SHAPE_GRID_ITEMS, selectedShapeIndex)
        c.spacer(8.0) // InsertTab.kt:218 — 도형 grid/후속 섹션 사이 무조건부 Spacer(8.dp)

        if (selectedImageStyle != null) {
            c.label(this, "테두리")
            c.segmented(
                this,
                listOf(
                    SegItem("없음", selectedImageStyle.border == null, lcRef = "insert.imageBorderToggle.none"),
                    SegItem("있음", selectedImageStyle.border != null, lcRef = "insert.imageBorderToggle.exists")
                )
            )
            val border = selectedImageStyle.border
            if (border != null) {
                c.label(this, "테두리 색상")
                val borderPresetHexes = LINE_SWATCH_HEXES.take(3)
                val borderSelectedIndex =
                    ShapeColors.LINE_PALETTE.indexOf(border.color).takeIf { it in borderPresetHexes.indices } ?: -1
                c.swatchRowSpaceEvenly(this, borderPresetHexes, borderSelectedIndex, border.color.cssHex())
                c.valueRow(this, "테두리 두께", "${border.width.toInt()}pt")
                // InsertTab.kt:516 steps=8 → tickCount 10(양끝 포함)
                c.slider(this, fraction = sliderFraction(border.width.toDouble(), 1.0, 10.0), tickCount = 10)
                c.label(this, "테두리 패턴")
                c.segmented(
                    this,
                    LineDash.entries.map { dash ->
                        SegItem(dash.mockupLabel(), border.dashPattern == dash, lcRef = "insert.imageBorderDash.${dash.lcRefKey()}")
                    },
                    small = true
                )
            }
            c.spacer(4.0) // InsertTab.kt:234 — 자르기 토글 앞 무조건부 Spacer(4.dp)
            c.outlinedButton(this, "자르기", ICON_D_CROP, lcRef = "insert.cropToggleButton")
        } else {
            c.label(this, "선 색상")
            val linePresetHexes = LINE_SWATCH_HEXES.take(3)
            val lineSelectedIndex =
                ShapeColors.LINE_PALETTE.indexOf(shapeStyle.lineStyle.color).takeIf { it in linePresetHexes.indices } ?: -1
            c.swatchRowSpaceEvenly(this, linePresetHexes, lineSelectedIndex, shapeStyle.lineStyle.color.cssHex())
            c.valueRow(this, "선 두께", "${shapeStyle.lineStyle.width.toInt()}pt")
            // InsertTab.kt:311 steps=8 → tickCount 10(양끝 포함)
            c.slider(this, fraction = sliderFraction(shapeStyle.lineStyle.width.toDouble(), 1.0, 10.0), tickCount = 10)
            c.label(this, "선 패턴")
            c.segmented(
                this,
                LineDash.entries.map { dash ->
                    SegItem(dash.mockupLabel(), shapeStyle.lineStyle.dashPattern == dash, lcRef = "insert.shapeLineDash.${dash.lcRefKey()}")
                },
                small = true
            )
            c.spacer(4.0) // InsertTab.kt:347 — 채우기 섹션 앞 Spacer(4.dp)
            c.label(this, "채우기")
            c.segmented(
                this,
                listOf(
                    SegItem("없음", shapeStyle.fillStyle.type == FillType.NONE, lcRef = "insert.shapeFillType.none"),
                    SegItem("단색", shapeStyle.fillStyle.type == FillType.SOLID, lcRef = "insert.shapeFillType.solid")
                )
            )
            if (shapeStyle.fillStyle.type == FillType.SOLID) {
                c.spacer(4.0) // InsertTab.kt:381 — 채우기 스와치 앞 Spacer(4.dp)
                val fillPresetHexes = FILL_SWATCH_HEXES.take(3)
                val fillSelectedIndex =
                    ShapeColors.FILL_PALETTE.indexOf(shapeStyle.fillStyle.color).takeIf { it in fillPresetHexes.indices } ?: -1
                c.swatchRowSpaceEvenly(this, fillPresetHexes, fillSelectedIndex, shapeStyle.fillStyle.color.cssHex())
            }
        }
        }
        chainBottomDpOut?.invoke(c.y)
        rowRecorderOut?.invoke(c.recorder)
        return html
    }

    /**
     * LAYOUT 탭 콘텐츠 — [customMargin] 이 true 면 여백 드롭다운이 "사용자 정의" 로 전환되고
     * 2×2 여백 입력 필드 4개(상단·하단·좌측·우측)가 노출된다(`MarginPreset.CUSTOM` 감지 —
     * `LayoutTab.kt` `detectMarginPreset`/`MarginInputFields` 대응, 사방 20mm 고정 근사).
     *
     * [chainBottomDpOut]/[rowRecorderOut] 은 [homeTabContent] 와 동형의 부수 출력 채널이다 —
     * LAYOUT 은 실코드 `verticalScroll` 보유로 badge 세로 예산 부기 대상이 아니지만, 채널
     * 자체는 HOME/DRAW/INSERT 와 대칭으로 유지한다.
     */
    internal fun layoutTabContent(
        customMargin: Boolean = false,
        chainBottomDpOut: ((Double) -> Unit)? = null,
        rowRecorderOut: ((RowRecorder) -> Unit)? = null
    ): String {
        val c = Cursor(SECTION_SPACING_DP)
        val html = buildString {
            c.label(this, "용지 크기")
            c.dropdown(this, "A4 (210 x 297 mm)")
            c.divider(this)
            c.label(this, "방향")
            // 신규 문서 기본 PageSettings.pageSize = PageSize.A4("세로") — PageSize.isWide 파생이 false
            c.segmented(
                this,
                listOf(
                    SegItem("세로", true, lcRef = "layout.orientation.portrait"),
                    SegItem("가로", false, lcRef = "layout.orientation.landscape")
                )
            )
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
        chainBottomDpOut?.invoke(c.y)
        rowRecorderOut?.invoke(c.recorder)
        return html
    }

    // ===== Library AppBar (LIBRARY · LIBRARY_EMPTY 공유) =====

    /**
     * Library 화면 상단 AppBar 밴드 — 제목("라이브러리", `LibraryAppBar.kt:44-47` 기본
     * `TopAppBar` title-large) + (선택적) Import 아이콘을 단일 중첩 subtree(단일 [appendLine])로
     * emit 한다. 제목은 [editorAppBar] 의 title-large 참조 방식과 통일한다(생성기 내부 비일관
     * 해소). Import 아이콘은 [editorAppBar] 의 trailing 슬롯 산술과 동형이다 — visual left =
     * `W − appbarPaddingDp − ICON_BUTTON_SLOT_DP + (ICON_BUTTON_SLOT_DP − ICON_BUTTON_VISUAL_DP) / 2`
     * (Editor AppBar `trailingLeft(0)` 과 동일 산식).
     *
     * AppBar 는 top:inset(d)/left:0 full-width 밴드(프레임 직속, 폭 = 프레임 폭 — 상태바 밴드
     * 하단부터 시작, D123=B)이므로 그 폭이 곧 Import 아이콘의 부모 기준 좌표계다 — auto 마진
     * 유동이 아니라 절대 좌표 배치다(C4).
     */
    private fun libraryAppBar(showImportIcon: Boolean): String {
        val appbarWidthDp = profile.logicalWidthDp
        val appbarPaddingDp = 4.0
        val titleLeft = 16.0
        val titleTop = (APPBAR_HEIGHT_DP - 28.0) / 2.0 // title-large lineHeight 28 — editorAppBar 동형
        // AppBar 자신은 상태바 밴드 아래(top:inset(d))에서 시작한다 — 내부 배치(titleTop 등)는
        // AppBar 자기 높이(64dp) 기준 상대 좌표라 이 top 이동과 무관하다.
        val statusBarInsetDp = DesignPreviewGeometryReference.STATUS_BAR_INSET_DP.getValue(profile.densityDpi)
        val importIcon = if (showImportIcon) {
            val visualLeft = appbarWidthDp - appbarPaddingDp - ICON_BUTTON_SLOT_DP +
                (ICON_BUTTON_SLOT_DP - ICON_BUTTON_VISUAL_DP) / 2.0
            val visualTop = (APPBAR_HEIGHT_DP - ICON_BUTTON_VISUAL_DP) / 2.0
            "<div class=\"chrome-icon-btn\" style=\"left:${visualLeft.px()}; top:${visualTop.px()}; " +
                "width:${ICON_BUTTON_VISUAL_DP.px()}; height:${ICON_BUTTON_VISUAL_DP.px()};\">⇩</div>"
        } else {
            ""
        }
        return "<div class=\"chrome-appbar\" style=\"width:${appbarWidthDp.px()}; " +
            "height:${APPBAR_HEIGHT_DP.px()}; top:${statusBarInsetDp.px()};\">" +
            "<div class=\"chrome-value\" style=\"left:${titleLeft.px()}; top:${titleTop.px()}; " +
            "font-size: var(--md-sys-typescale-title-large-size); " +
            "line-height: var(--md-sys-typescale-title-large-line-height); " +
            "font-weight: var(--md-sys-typescale-title-large-weight); " +
            "letter-spacing: var(--md-sys-typescale-title-large-tracking);\">라이브러리</div>" +
            "$importIcon</div>"
    }

    // ===== Library 화면 =====

    private fun libraryScreen(): String = buildString {
        statusBar()
        appendLine(libraryAppBar(showImportIcon = true))

        data class Card(val name: String, val size: String, val date: String)
        val items = listOf(
            Card("1학기 강의노트", "1.2 MB", "2026-07-20"),
            Card("프로젝트 기획안", "860 KB", "2026-07-18"),
            Card("회의록 0512", "2.4 MB", "2026-05-12")
        )

        // Library Adaptive 열 수 산식(D62) — 실 `GridCells.Adaptive(minSize = 160.dp)` +
        // `contentPadding(12.dp)` + 가로·세로 `spacedBy(12.dp)`(`LibraryScreen.kt:430-436`) 의
        // 정수 나눗셈 열 수 결정 + 잔여 균등 분배 셀 폭을 dp 공간에서 미러한다. 전 밀도
        // 일괄 적용(UDQ-7=A) — 기본점(280dpi) 도 예외 없이 이 산식의 한 점이다. 표시 카드 수는
        // 3 고정(콘텐츠 = 표본 문서 3건, T2 `chrome-card=3` 불변)이다 — 밀도 축이 바꾸는 것은
        // 열 폭·좌표(화면당 가시량의 기하)뿐이며, 6~11 열 변화 자체가 이 산식이 미러하는
        // 실제 열 수다(Compose 는 항상 이 폭의 그리드를 전체 열로 채운다 — 목업이 3장만 그리는
        // 것은 표본 콘텐츠 선택일 뿐, 열 폭 산식과는 독립이다).
        val availableDp = profile.logicalWidthDp - 2 * LIBRARY_GRID_GAP_DP
        val cols = maxOf(
            1,
            floor((availableDp + LIBRARY_GRID_GAP_DP) / (LIBRARY_GRID_MIN_CELL_DP + LIBRARY_GRID_GAP_DP)).toInt()
        )
        val cardWidth = (availableDp - (cols - 1) * LIBRARY_GRID_GAP_DP) / cols
        val cardHeight = cardWidth * 7.0 / 5.0

        // card-meta 이름 행(body-medium)·크기·수정일 행(body-small)의 단일 줄 높이 —
        // 기준점(fs=1.0) 은 정적 콘텐츠 스코프(엔진 미개입)라 항상
        // `DesignPreviewProfile.BASE_FONT_SCALE` 로 산출한다([DesignPreviewGeometryReference]
        // 의 `singleLineBoxDp` 는 자연 라인박스를 그대로 반환하므로 이 값들(20.272dp/
        // 17.376dp)은 직접 [naturalLineBoxDp] 를 호출하던 이전 형태와 정확히 같다).
        val nameBoxDp = DesignPreviewGeometryReference.singleLineBoxDp(
            "body-medium",
            DesignPreviewProfile.BASE_FONT_SCALE
        )
        val sizeBoxDp = DesignPreviewGeometryReference.singleLineBoxDp(
            "body-small",
            DesignPreviewProfile.BASE_FONT_SCALE
        )

        // 카드 내부 행 체인 — 메타 예약분(상단 패딩 + 이름 행 + 행간 + 크기·수정일 행)과 아래
        // emit 3곳의 행 top 이 같은 두 상수(CARD_META_TOP_PAD_DP·CARD_META_ROW_GAP_DP)에서
        // 조립된다. 예약분 산식과 emit 산식을 각자 리터럴로 적으면 한쪽만 바뀔 때 예약분과 실제
        // 행 배치가 조용히 어긋난다.
        //
        // 계급·한계 — `bottomResidueDp` 는 `metaReservedTopDp` 를 그대로 되빼는 보상항이라
        // `metaReservedDp` 가 `cardHeight × 0.28` 로 항등 상쇄되고, 결과적으로 `thumbHeight` 는
        // `cardHeight × 0.72` 스냅샷 그대로다. 즉 이 배선은 **명명 정리**이며, 이름 행·크기 행의
        // 높이가 바뀌어도 `thumbHeight` 는 그만큼 따라 움직이지 않는다(실 앱 썸네일
        // `weight(1f)`(`LibraryItemCard.kt:205-217`)의 미러가 값 수준에서는 아직 성립하지 않는다).
        val metaReservedTopDp = CARD_META_TOP_PAD_DP + nameBoxDp + CARD_META_ROW_GAP_DP + sizeBoxDp
        val bottomResidueDp = cardHeight * 0.28 - metaReservedTopDp
        val metaReservedDp = metaReservedTopDp + bottomResidueDp
        val thumbHeight = cardHeight - metaReservedDp
        val nameRowTopDp = thumbHeight + CARD_META_TOP_PAD_DP
        val sizeRowTopDp = nameRowTopDp + nameBoxDp + CARD_META_ROW_GAP_DP
        // 카드 목록의 콘텐츠 원점 — 상태바+AppBar 밴드 하단(밀도별, D123=B).
        val top = DesignPreviewGeometryReference.appBarBandDp(profile.densityDpi) + LIBRARY_GRID_GAP_DP
        for ((index, item) in items.withIndex()) {
            val x = LIBRARY_GRID_GAP_DP + index * (cardWidth + LIBRARY_GRID_GAP_DP)
            appendLine(
                "<div class=\"chrome-card\" style=\"left:${x.px()}; top:${top.px()}; " +
                    "width:${cardWidth.px()}; height:${cardHeight.px()};\">"
            )
            appendLine(
                "<div class=\"chrome-card-thumb\" style=\"width:${cardWidth.px()}; " +
                    "height:${thumbHeight.px()};\"></div>"
            )
            appendLine(
                "<div class=\"chrome-card-meta\" style=\"top:${nameRowTopDp.px()}; " +
                    "height:${nameBoxDp.px()};\">${item.name}</div>"
            )
            // 파일 크기(좌)와 수정일(우)은 space-between 유동이 아니라 정렬 방향이 다른
            // 두 절대 배치 행으로 emit 한다(C4). font-size 는 실 `LibraryItemCard.kt:333,340`
            // `MaterialTheme.typography.bodySmall` var 참조로 승격했다(D60 — 손근사 11px 제거).
            // top = 이름 행 top + 이름 행 높이 + 행간(CARD_META_ROW_GAP_DP).
            appendLine(
                "<div class=\"chrome-card-meta\" style=\"top:${sizeRowTopDp.px()}; " +
                    "height:${sizeBoxDp.px()}; color: var(--md-sys-color-on-surface-variant); " +
                    "font-size: var(--md-sys-typescale-body-small-size); " +
                    "line-height: var(--md-sys-typescale-body-small-line-height); " +
                    "font-weight: var(--md-sys-typescale-body-small-weight); " +
                    "letter-spacing: var(--md-sys-typescale-body-small-tracking);\">${item.size}</div>"
            )
            appendLine(
                "<div class=\"chrome-card-meta\" style=\"top:${sizeRowTopDp.px()}; " +
                    "height:${sizeBoxDp.px()}; color: var(--md-sys-color-on-surface-variant); " +
                    "font-size: var(--md-sys-typescale-body-small-size); " +
                    "line-height: var(--md-sys-typescale-body-small-line-height); " +
                    "font-weight: var(--md-sys-typescale-body-small-weight); " +
                    "letter-spacing: var(--md-sys-typescale-body-small-tracking); text-align:right;\">" +
                    "${item.date}</div>"
            )
            // 카드 우상단 flush 코너 배지 — 실 `IconButton(modifier = Modifier.size(48.dp))`
            // (`LibraryItemCard.kt:249`) 노드 전체를 그대로 emit 한다(다른 아이콘 버튼처럼
            // 40dp 시각을 48dp 슬롯 안에 센터링하는 대신, 이 배지는 이미 지속 표시되는
            // 배경/그림자를 갖는 기존 목업 관례를 그대로 유지 — 크기만 노드 실측치로 교정).
            appendLine(
                "<div class=\"chrome-icon-btn\" style=\"right:${0.0.px()}; top:${0.0.px()}; " +
                    "left:auto; width:${ICON_BUTTON_SLOT_DP.px()}; height:${ICON_BUTTON_SLOT_DP.px()}; " +
                    "background: var(--md-sys-color-surface); " +
                    "box-shadow: 0 ${1.0.px()} ${3.0.px()} rgba(0,0,0,0.3);\">" +
                    "${svgIcon(ICON_D_MORE_VERT, ICON_GLYPH_DP)}</div>"
            )
            appendLine("</div>")
        }

        val fabSize = 56.0
        appendLine(
            "<div class=\"chrome-fab\" style=\"left:${(profile.logicalWidthDp - fabSize - 24.0).px()}; " +
                "top:${(FULL_HEIGHT_DP - fabSize - 24.0).px()}; width:${fabSize.px()}; " +
                "height:${fabSize.px()};\">+</div>"
        )
    }

    // ===== Library 빈 상태 =====

    /**
     * [recorderOut] 이 주어지면 icon → title → subtitle 순 3행의 [RowRecorder] 를 전달한다 —
     * `chainBottomDpOut` 과 동형의 부수 출력 채널. 제목/부제 행은 [ChromeFontScaleLineCounts]
     * census 비대상(길이가 짧아 wrap 관측이 없어 항상 1줄 전제)이라 계급 B(클램프 하한 = 이
     * fs=1.0 emit 값)로 기록한다 — [DesignPreviewGeometryReference.centeredBlockTopDp] 가
     * `blockTop(fs) = centerY − Σh(fs)/2` 를 fs-파라메트릭으로 재산출하는 입력이다.
     */
    internal fun libraryEmptyState(recorderOut: ((RowRecorder) -> Unit)? = null): String {
        val recorder = RowRecorder()
        val html = buildString {
            statusBar()
            appendLine(libraryAppBar(showImportIcon = false))

            // 아이콘(80dp) + spacer(16) + 제목(headlineSmall 자연 라인박스) + spacer(8) +
            // 부제(bodyMedium 자연 라인박스) 수직 블록 전체를 centerY 기준으로 센터링한다
            // (`LibraryEmptyState.kt:58-74` `Column(verticalArrangement = Center)` 자식 시퀀스 미러).
            // centerY 는 프레임 전체 절반이 아니라 상태바+AppBar 밴드 아래 가시 영역의 중점이다
            // (D123=B — SSoT [DesignPreviewGeometryReference.centerY]).
            val centerX = profile.logicalWidthDp / 2.0
            val centerY = DesignPreviewGeometryReference.centerY(profile.densityDpi, FULL_HEIGHT_DP)
            val iconSizeDp = 80.0
            val iconTitleGapDp = 16.0
            val titleHeightDp = DesignPreviewGeometryReference.singleLineBoxDp(
                "headline-small",
                DesignPreviewProfile.BASE_FONT_SCALE
            )
            val titleSubtitleGapDp = 8.0
            val subtitleHeightDp = DesignPreviewGeometryReference.singleLineBoxDp(
                "body-medium",
                DesignPreviewProfile.BASE_FONT_SCALE
            )
            val totalBlockHeightDp = iconSizeDp + iconTitleGapDp + titleHeightDp +
                titleSubtitleGapDp + subtitleHeightDp
            val blockTop = centerY - totalBlockHeightDp / 2.0
            val iconTop = blockTop
            val titleTop = iconTop + iconSizeDp + iconTitleGapDp
            val subtitleTop = titleTop + titleHeightDp + titleSubtitleGapDp

            appendLine(
                "<div class=\"chrome-empty-icon\" style=\"left:${(centerX - iconSizeDp / 2.0).px()}; " +
                    "top:${iconTop.px()}; width:${iconSizeDp.px()}; height:${iconSizeDp.px()};\">" +
                    "${svgIconFill(ICON_D_DESCRIPTION)}</div>"
            )
            recorder.record(
                kind = "libraryEmptyIcon",
                growthClass = RowGrowthClass.D,
                gapAfterDp = iconTitleGapDp,
                fixedHeightDp = iconSizeDp
            )
            appendLine(
                "<div class=\"chrome-value\" style=\"left:${(centerX - 200.0).px()}; " +
                    "top:${titleTop.px()}; width:${400.0.px()}; height:${titleHeightDp.px()}; " +
                    "text-align:center; font-size: var(--md-sys-typescale-headline-small-size); " +
                    "line-height: var(--md-sys-typescale-headline-small-line-height); " +
                    "font-weight: var(--md-sys-typescale-headline-small-weight); " +
                    "letter-spacing: var(--md-sys-typescale-headline-small-tracking);\">문서가 없습니다</div>"
            )
            recorder.record(
                kind = "libraryEmptyTitle",
                growthClass = RowGrowthClass.B,
                gapAfterDp = titleSubtitleGapDp,
                texts = listOf(RowTextSlot("headline-small")),
                minH = titleHeightDp
            )
            appendLine(
                "<div class=\"chrome-sublabel\" style=\"left:${(centerX - 200.0).px()}; " +
                    "top:${subtitleTop.px()}; width:${400.0.px()}; height:${subtitleHeightDp.px()}; " +
                    "text-align:center; font-size: var(--md-sys-typescale-body-medium-size); " +
                    "line-height: var(--md-sys-typescale-body-medium-line-height); " +
                    "font-weight: var(--md-sys-typescale-body-medium-weight); " +
                    "letter-spacing: var(--md-sys-typescale-body-medium-tracking);\">" +
                    "새 문서를 만들어 시작하세요</div>"
            )
            recorder.record(
                kind = "libraryEmptySubtitle",
                growthClass = RowGrowthClass.B,
                gapAfterDp = 0.0,
                texts = listOf(RowTextSlot("body-medium")),
                minH = subtitleHeightDp
            )
            val fabSize = 56.0
            appendLine(
                "<div class=\"chrome-fab\" style=\"left:${(profile.logicalWidthDp - fabSize - 24.0).px()}; " +
                    "top:${(FULL_HEIGHT_DP - fabSize - 24.0).px()}; width:${fabSize.px()}; " +
                    "height:${fabSize.px()};\">+</div>"
            )
        }
        recorderOut?.invoke(recorder)
        return html
    }

    // ===== 다이얼로그 · Snackbar · 선택 element 메뉴 =====

    /**
     * 다이얼로그 3개(Rename/Delete/LoadFailed) + Snackbar + 선택 element 메뉴 2종을 emit 한다.
     *
     * 다이얼로그 배열은 실기기에서 동시에 표시되지 않는 항목들을 나열하는 표현적(presentational)
     * 갤러리 배치다 — 배열 자체의 밀도별 가변은 충실도 축이 아니다. 밀도가 좁아져 3개가 한
     * 행에 들어가지 못하면(`x` 누적이 이 프로파일의 논리 폭 − 40dp 여백을 넘는 지점) 다음
     * 행으로 넘어간다(행-wrap).
     *
     * Snackbar·선택 메뉴 스택의 배치는 wrap 여부에 따라 갈린다 — 1행 밀도(240/280/320)에서는
     * 종전과 동일하게 다이얼로그 블록 아래에 세로로 이어지고(고정 오프셋과 정확히 같은 값),
     * 2행 wrap 밀도(360/420)에서는 다이얼로그 블록 아래에 두면 스택 하단이 프레임 세로 예산
     * (360=821dp/420=704dp)을 넘어 전량 클립되므로, 마지막 행의 다이얼로그(1개) 우측
     * 잔여 수평 공간에 같은 스택을 배치한다 — 스택 우단(Snackbar 좌 500dp + 폭 560dp =
     * 1060dp)과 하단(도형 메뉴 하단 594dp)이 지원 매트릭스 최협 프레임(420dpi — 논리 폭
     * 1127dp·여백 40dp, 세로 704dp) 안에 들어감을 손계산으로 확인했고, 전량 클립 결함은
     * CT-3 기점 상한 검사가 봉인한다.
     *
     * 이 스테이지는 컴포넌트 카탈로그라 상태바·AppBar 를 emit 하지 않는다 — 따라서 상태바+AppBar
     * 밴드 개념이 부적용이고, 콘텐츠 원점은 스크림 상단 여백 하나만 두는 `startY = 60.0` 을
     * 유지한다(밴드만큼 내려가지 않아 세로 여유가 최대인 배치). 위 손계산 세로 예산도 이
     * 원점을 전제로 한다.
     */
    private fun dialogsAndOverlays(): String = buildString {
        val dialogWidth = 420.0
        val gap = 40.0
        val marginDp = 40.0
        val startX = 40.0
        val startY = 60.0
        // 다이얼로그 시각 높이(스크림 포함, 260dp 고정 슬롯) — 행 사이 세로 피치로 그대로
        // 재사용한다. 행 간 여백을 별도로 더하지 않는 것은 의도적이다 — 스크림 높이만큼만
        // 내려가면 앞 행 스크림과 겹치지 않고 맞닿아, 2행 wrap 밀도에서 우측 잔여 공간의
        // 세로 여유(오버레이 스택 예산)가 최대가 된다("세로 여유" 손계산).
        val rowPitchDp = 260.0

        data class DialogPlacement(val x: Double, val y: Double)

        val placements = ArrayList<DialogPlacement>(3)
        var x = startX
        var row = 0
        repeat(3) {
            if (x + dialogWidth > profile.logicalWidthDp - marginDp) {
                row += 1
                x = startX
            }
            placements += DialogPlacement(x, startY + row * rowPitchDp)
            x += dialogWidth + gap
        }
        val rowsUsed = row + 1

        fun scrimAndDialog(placement: DialogPlacement, bodyHtml: String) {
            appendLine(
                "<div class=\"chrome-dialog-scrim\" style=\"left:${(placement.x - 20.0).px()}; " +
                    "top:${(placement.y - 20.0).px()}; width:${(dialogWidth + 40.0).px()}; " +
                    "height:${260.0.px()};\"></div>"
            )
            appendLine(
                "<div class=\"chrome-dialog\" style=\"left:${placement.x.px()}; top:${placement.y.px()}; " +
                    "width:${dialogWidth.px()};\">$bodyHtml</div>"
            )
        }

        scrimAndDialog(
            placements[0],
            "<div class=\"chrome-dialog-title\">이름 변경</div>" +
                "<div class=\"chrome-dialog-field\">1학기 강의노트</div>" +
                "<div class=\"chrome-dialog-actions\">" +
                "<span class=\"chrome-textbutton\">취소</span>" +
                "<span class=\"chrome-textbutton\">확인</span>" +
                "</div>"
        )
        scrimAndDialog(
            placements[1],
            "<div class=\"chrome-dialog-title\">문서 삭제</div>" +
                "<div class=\"chrome-dialog-text\">\"1학기 강의노트\" 을(를) 삭제하시겠습니까?<br>" +
                "이 작업은 되돌릴 수 없습니다.</div>" +
                "<div class=\"chrome-dialog-actions\">" +
                "<span class=\"chrome-textbutton\">취소</span>" +
                "<span class=\"chrome-textbutton chrome-textbutton--error\">삭제</span>" +
                "</div>"
        )
        scrimAndDialog(
            placements[2],
            "<div class=\"chrome-dialog-title\">문서를 열 수 없습니다</div>" +
                "<div class=\"chrome-dialog-text\">항목을 찾을 수 없습니다</div>" +
                "<div class=\"chrome-dialog-actions\">" +
                "<span class=\"chrome-textbutton\">확인</span>" +
                "</div>"
        )

        // 오버레이 스택(Snackbar → 이미지 메뉴 → 도형 메뉴) 기점 — 1행 밀도는 다이얼로그
        // 블록 아래(종전 오프셋과 동일값), 2행 wrap 밀도는 마지막 행 다이얼로그(1개) 우측
        // 잔여 수평 공간(클래스 KDoc 손계산 — 최협 420dpi 에서도 우단 1060dp ≤ 1087dp,
        // 하단 594dp ≤ 704dp).
        val overlayLeftDp: Double
        val overlayTopDp: Double
        if (rowsUsed == 1) {
            val dialogBlockBottomDp = startY + 260.0
            overlayLeftDp = 40.0
            overlayTopDp = dialogBlockBottomDp + gap
        } else {
            overlayLeftDp = startX + dialogWidth + gap
            overlayTopDp = startY + (rowsUsed - 1) * rowPitchDp
        }

        appendLine(
            "<div class=\"chrome-snackbar\" style=\"left:${overlayLeftDp.px()}; top:${overlayTopDp.px()}; " +
                "width:${560.0.px()}; height:${48.0.px()};\">" +
                "서식 적용 실패: IllegalStateException</div>"
        )

        // 이미지 선택 element 컨텍스트 메뉴 (자르기 + 삭제) — 실 SelectedElementContextMenu
        // (Surface + Column of TextButton) 미러, 항목 높이 MENU_ITEM_HEIGHT_DP(48dp, CD8/F-11
        // 실측 근거 — 상수 KDoc 참조). Snackbar 하단(48dp) 아래 42dp 여백.
        val menuTop = overlayTopDp + 90.0
        val menuWidth = 160.0
        val cropMenuIcon = svgIcon(ICON_D_CROP, MENU_ITEM_ICON_DP)
        val deleteMenuIcon = svgIcon(ICON_D_DELETE, MENU_ITEM_ICON_DP)
        appendLine(
            "<div class=\"chrome-menu\" style=\"left:${overlayLeftDp.px()}; top:${menuTop.px()}; " +
                "width:${menuWidth.px()};\">" +
                "<div class=\"chrome-menu-item\" style=\"height:${MENU_ITEM_HEIGHT_DP.px()};\">${cropMenuIcon}자르기</div>" +
                "<div class=\"chrome-menu-item chrome-menu-item--error\" " +
                "style=\"height:${MENU_ITEM_HEIGHT_DP.px()};\">${deleteMenuIcon}삭제</div></div>"
        )

        // 도형 선택 element 컨텍스트 메뉴 (삭제 전용 — 자르기는 이미지 전용, EditorCanvas.kt KDoc /
        // EditorScreen.kt 실 분기 대응). 이미지 선택 메뉴(2항목 × MENU_ITEM_HEIGHT_DP, .chrome-menu
        // 자체 패딩 없음) 아래에 배치한다 — 상수 참조라 MENU_ITEM_HEIGHT_DP 변경 시 이 파생식도
        // 자동 추종한다.
        val shapeMenuTop = menuTop + 2 * MENU_ITEM_HEIGHT_DP + 40.0
        appendLine(
            "<div class=\"chrome-menu\" style=\"left:${overlayLeftDp.px()}; top:${shapeMenuTop.px()}; " +
                "width:${menuWidth.px()};\">" +
                "<div class=\"chrome-menu-item chrome-menu-item--error\" " +
                "style=\"height:${MENU_ITEM_HEIGHT_DP.px()};\">${deleteMenuIcon}삭제</div></div>"
        )
    }

    /** dp 수치를 이 인스턴스의 [profile] 배율(Preview 규약 C1/C2)로 절대 px 문자열로 사상한다. */
    private fun Double.px(): String =
        profile.dpToPx(this).formatPx()
}
