package com.starpiece.docunote.presentation.compose.preview

import androidx.compose.ui.graphics.toArgb
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.handwriting.model.HighlighterColors
import com.starpiece.docunote.domain.handwriting.model.PenColors
import com.starpiece.docunote.presentation.compose.toolbar.ShapeColors
import com.starpiece.docunote.presentation.compose.toolbar.TextColors
import org.junit.Test
import java.util.Locale

/**
 * [DesignPreviewChromeMockupGenerator] 가 emit 하는 chrome 화면 목업(Toolbar 4탭 ·
 * Library 화면/카드/빈 상태 · 다이얼로그·Snackbar·선택 element 메뉴)의 구조를 검증한다.
 *
 * Preview 규약의 전역 조항(고정 px 프레임·`@media` 부재·뷰어 레이어 구조(C7)·GENERATED/C6 배너)은
 * [DesignPreviewGeneratorTest] 의 G-html 이 [DesignPreviewHtmlGenerator.generate] 전체 산출물에
 * 대해 이미 검증하므로(본 목업도 그 산출물에 포함되어 함께 대상이 된다), 본 파일은 chrome 목업
 * 콘텐츠에 고유한 것만 다룬다 — 7개 화면 각각의 Light/Dark 존재, 실 chrome 라벨 텍스트 노출,
 * C2 배율(s=1.75)이 적용된 절대 좌표(대표 요소 독립 리터럴 대조), 콘텐츠 색 팔레트 SSoT 정합,
 * flex 신축 배치 부재(C4).
 */
class DesignPreviewChromeMockupGeneratorTest {

    private val chromeMockup = DesignPreviewChromeMockupGenerator(DesignPreviewProfile.BASE)
    private val html = chromeMockup.generate()
    private val css = chromeMockup.css()

    @Test
    fun `12개 화면 목업이 Light Dark 각각 하나씩 총 24개 스테이지로 존재한다`() {
        val stageCount = Regex("""<section class="stage stage--(light|dark)""").findAll(html).count()
        // 12 화면(Toolbar 4탭 default + 상태 변형 5종 + Library 2종 + 다이얼로그) x Light/Dark
        assertThat(stageCount).isEqualTo(24)
    }

    /**
     * 게이트 — chrome 24 section 이 화면 그룹·탭 마커를 `stage--light|dark` 뒤에 정확한
     * 순서(group 이 theme 뒤, tab 이 group 뒤)로 보유하고, 마커별 출현 수가 독립 리터럴
     * 분포(toolbar 18 / library 4 / overlays 2, home 2 / draw 6 / insert 6 / layout 4)와
     * 일치한다. 정규식이 class 속성 전체를 정확히 매치해야 하므로(순서 위반은 비매치),
     * 매치 수 == 24 자체가 순서 게이트를 겸한다 — 입력 [html] 은 chrome 전용 산출물이라
     * 24 section 전건이 그룹 마커를 보유해야 하며, 마커 부재 section 은 비매치로 즉시 개수
     * 미달을 유발한다.
     */
    @Test
    fun `게이트-마커 chrome 24 section 이 화면 그룹 탭 마커를 순서·분포대로 보유한다`() {
        // `stage--ds-{D}` 밀도 스코프 마커가 tab 마커 뒤에 이어붙으므로 닫는 따옴표 앞에 그 마커를
        // 위한 비capture 여지를 둔다 — group/tab 마커 자체의 존재·순서·분포 판정은 무관하다.
        val markerRegex = Regex(
            """class="stage stage--(?:light|dark)( stage--group-[a-z]+)( stage--tab-[a-z]+)?""" +
                """(?: stage--ds-[0-9]+)?""""
        )
        val matches = markerRegex.findAll(html).toList()
        assertThat(matches).hasSize(24)

        val groupCounts = matches.map { it.groupValues[1].trim() }.groupingBy { it }.eachCount()
        assertThat(groupCounts.getOrDefault("stage--group-toolbar", 0)).isEqualTo(18)
        assertThat(groupCounts.getOrDefault("stage--group-library", 0)).isEqualTo(4)
        assertThat(groupCounts.getOrDefault("stage--group-overlays", 0)).isEqualTo(2)

        val tabCounts = matches.map { it.groupValues[2].trim() }
            .filter { it.isNotEmpty() }
            .groupingBy { it }
            .eachCount()
        assertThat(tabCounts.getOrDefault("stage--tab-home", 0)).isEqualTo(2)
        assertThat(tabCounts.getOrDefault("stage--tab-draw", 0)).isEqualTo(6)
        assertThat(tabCounts.getOrDefault("stage--tab-insert", 0)).isEqualTo(6)
        assertThat(tabCounts.getOrDefault("stage--tab-layout", 0)).isEqualTo(4)
    }

    @Test
    fun `Toolbar 4탭 배지와 탭 아이콘이 모두 존재한다`() {
        // D5=A1 — 탭 라벨은 아이콘으로 전환됐다(뷰어 배지 문자열은 여전히 텍스트로 "HOME" 등을
        // 담지만, 탭 자신은 라벨 텍스트가 아니라 아이콘 SVG 만 emit 한다).
        for (tab in listOf("HOME", "DRAW", "INSERT", "LAYOUT")) {
            assertThat(html).contains("Toolbar + $tab 탭")
            assertThat(html).doesNotContain(">$tab</div>")
        }
        // 4탭 x 18 스테이지(toolbarPanel 9 변형 x Light/Dark — LIBRARY/LIBRARY_EMPTY/OVERLAYS
        // 3종은 탭 밴드가 없다) = 72.
        assertThat(Regex("""class="chrome-tab chrome-tab--\w+"[^>]*><svg""").findAll(html).count())
            .isEqualTo(72)
    }

    @Test
    fun `HOME 탭 서식 라벨이 실 chrome 문구와 동일하다`() {
        for (label in listOf("폰트 크기", "서식", "정렬", "텍스트 색상")) {
            assertThat(html).contains(">$label</div>")
        }
    }

    @Test
    fun `DRAW 탭 펜 타입 세그먼트는 아이콘 전용이고 나머지 라벨은 존재한다`() {
        // D4=A — 펜 타입 4종 라벨(펜/압력 펜/형광펜/지우개)은 삭제됐다(아이콘 전용, 라벨은
        // 빈 문자열). 그 외 DRAW 라벨은 무접촉이라 그대로 존재해야 한다.
        for (label in listOf("손글씨 입력 모드", "스타일러스 펜만 사용")) {
            assertThat(html).contains(label)
        }
        for (removedLabel in listOf(">펜<", ">압력 펜<", ">형광펜<", ">지우개<")) {
            assertThat(html).doesNotContain(removedLabel)
        }
    }

    @Test
    fun `INSERT 탭 도형 6종과 선 패턴 4종이 존재한다`() {
        for (label in listOf("직선", "사각형", "타원", "화살표", "다각형", "텍스트")) {
            assertThat(html).contains(label)
        }
        // 실선(SOLID) 이 default 선택 상태 — 텍스트 체크마크가 아니라 Check SVG 아이콘 접두
        // (DOM 상 라벨 뒤, row-reverse 로 시각만 반전)가 emit 된다.
        // 라벨 직후 아이콘 태그 인접(구조) + Check 아이콘 실 path 데이터 존재(콘텐츠) 2축 대조 —
        // 완화(글리프 제거만) 가 아니라 이전 1건 단언보다 검출력을 늘린 2건 단언이다.
        assertThat(html).contains(">실선<svg")
        assertThat(html).contains(
            "d=\"M9.000,16.170L4.830,12.000l-1.420,1.410L9.000,19.000L21.000,7.000l-1.410,-1.410Z\""
        )
        for (label in listOf("파선", "점선", "혼합")) {
            assertThat(html).contains(">$label</div>")
        }
    }

    @Test
    fun `LAYOUT 탭 방향 세로 가로와 용지 라벨이 존재한다`() {
        assertThat(html).contains("용지 크기")
        // 신규 문서 기본 PageSettings.pageSize = PageSize.A4("세로") — PageSize.isWide 파생이 false.
        // 텍스트 체크마크 대신 Check SVG 아이콘(라벨 직후 DOM, row-reverse
        // 시각 반전). 구조(라벨-아이콘 인접) + 콘텐츠(Check path 데이터) 2축.
        assertThat(html).contains(">세로<svg")
        assertThat(html).contains(
            "d=\"M9.000,16.170L4.830,12.000l-1.420,1.410L9.000,19.000L21.000,7.000l-1.410,-1.410Z\""
        )
        assertThat(html).contains(">가로</div>")
        assertThat(html).contains("여백")
    }

    @Test
    fun `INSERT LAYOUT 기본 화면에 실 구분선 위치가 2개씩 존재하고 제거된 active 클래스가 잔존하지 않는다`() {
        // 게이트-D — semantics 무노출 요소(HorizontalDivider)의 충실도 및 D14 #1(HOME Bold
        // 비활성)로 소비처가 사라진 CSS 클래스의 잔존 여부를 손계산 리터럴로 봉인한다.
        val insertDefault =
            chromeMockup.stageContent(DesignPreviewChromeMockupGenerator.ChromeStageVariant.INSERT_DEFAULT)
        val layoutDefault =
            chromeMockup.stageContent(DesignPreviewChromeMockupGenerator.ChromeStageVariant.LAYOUT_DEFAULT)
        // InsertTab.kt:188(페이지 삭제 뒤) · :211(갤러리 버튼 뒤) 대응.
        assertThat(Regex("chrome-divider").findAll(insertDefault).count()).isEqualTo(2)
        // LayoutTab.kt:165(용지 드롭다운·CUSTOM 2필드 섹션 뒤) · :219(방향 세그먼트 뒤) 대응 —
        // 첫 구분선은 CUSTOM 2필드가 조건부 표출로 추가된 뒤에도 용지 섹션 전체 뒤라는 의미가
        // 유효하다.
        assertThat(Regex("chrome-divider").findAll(layoutDefault).count()).isEqualTo(2)
        assertThat(html).doesNotContain("chrome-icon-btn--active")
    }

    @Test
    fun `Library 화면 AppBar 타이틀과 카드 3장 메타 텍스트가 존재한다`() {
        assertThat(html).contains("라이브러리")
        for (name in listOf("1학기 강의노트", "프로젝트 기획안", "회의록 0512")) {
            assertThat(html).contains(name)
        }
    }

    @Test
    fun `Library 빈 상태 안내 문구가 존재한다`() {
        assertThat(html).contains("문서가 없습니다")
        assertThat(html).contains("새 문서를 만들어 시작하세요")
    }

    @Test
    fun `RenameDialog DeleteConfirmDialog LoadFailedDialog 제목이 모두 존재한다`() {
        assertThat(html).contains("이름 변경")
        assertThat(html).contains("문서 삭제")
        assertThat(html).contains("문서를 열 수 없습니다")
    }

    @Test
    fun `Snackbar 메시지와 선택 element 메뉴 2항목이 존재한다`() {
        assertThat(html).contains("서식 적용 실패")
        assertThat(html).contains("자르기")
        // 48dp × 1.75 = 84.00px — 실 SelectedElementContextMenu 메뉴 항목(TextButton)의
        // ButtonDefaults.MinHeight(40dp)를 minimumInteractiveComponentSize(48dp)가 지배한
        // 값([ChromeControlDimensionParityTest] CD8/F-11 실측 근거)에 C2 배율이 적용된 emit
        // (독립 리터럴). 구형 44dp(77.00px) 리터럴은 D51 확장 표면 교정으로 대체되었다.
        // 텍스트 "✕" 대신 Delete SVG 아이콘(라벨 선행, 아이콘 후행 — 세그먼트와 달리
        // row-reverse 불요, 실 UI Icon→Text 순 그대로). 높이+아이콘 태그 인접(구조) + Delete
        // 아이콘 실 path 데이터 + 라벨 인접(콘텐츠) 2축 — 이전 1건보다 검출력을 늘린 2건 단언.
        assertThat(html).contains("chrome-menu-item--error\" style=\"height:84.00px;\"><svg")
        assertThat(html).contains(
            "d=\"M6.000,19.000c0.000,1.100 0.900,2.000 2.000,2.000h8.000c1.100,0.000 2.000,-0.900 2.000,-2.000" +
                "V7.000H6.000v12.000ZM19.000,4.000h-3.500l-1.000,-1.000h-5.000l-1.000,1.000H5.000v2.000h14.000V4.000Z\"" +
                "></path></svg>삭제"
        )
    }

    @Test
    fun `게이트-L overlay 확장 — 이미지 선택 메뉴만 자르기를 보유하고 도형 선택 메뉴는 삭제 전용으로 병기된다`() {
        // 이미지 = 자르기 + 삭제, 도형 = 삭제만 (EditorCanvas.kt KDoc, EditorScreen.kt 실 분기) —
        // stageContent(OVERLAYS) 단일 스테이지 콘텐츠 기준(전체 generate() 는 Light/Dark 중복
        // emit 이라 리터럴 개수가 2배로 오염된다). 이미지 선택 메뉴(⛶ 자르기 1건) 아래 도형
        // 선택 메뉴(✕ 삭제 단독)가 별도로 병기된다.
        val overlays =
            chromeMockup.stageContent(DesignPreviewChromeMockupGenerator.ChromeStageVariant.OVERLAYS)
        // 텍스트 글리프 접두 대신 실 아이콘(Crop/Delete) SVG path 데이터 + 라벨 인접을
        // 카운트 대상으로 삼는다(글리프 제거만으로 단언을 완화하지 않는다 — 아이콘 종류까지
        // 특정하는 콘텐츠 대조라 이전 리터럴 대조보다 검출력이 낮지 않다).
        val cropIconThenLabel =
            "d=\"M17.000,15.000h2.000V7.000c0.000,-1.100 -0.900,-2.000 -2.000,-2.000H9.000v2.000h8.000v8.000" +
                "ZM7.000,17.000V1.000H5.000v4.000H1.000v2.000h4.000v10.000c0.000,1.100 0.900,2.000 2.000,2.000" +
                "h10.000v4.000h2.000v-4.000h4.000v-2.000H7.000Z\"></path></svg>자르기"
        val deleteIconThenLabel =
            "d=\"M6.000,19.000c0.000,1.100 0.900,2.000 2.000,2.000h8.000c1.100,0.000 2.000,-0.900 2.000,-2.000" +
                "V7.000H6.000v12.000ZM19.000,4.000h-3.500l-1.000,-1.000h-5.000l-1.000,1.000H5.000v2.000h14.000" +
                "V4.000Z\"></path></svg>삭제"
        assertThat(Regex(Regex.escape(cropIconThenLabel)).findAll(overlays).count()).isEqualTo(1)
        assertThat(Regex(Regex.escape(deleteIconThenLabel)).findAll(overlays).count()).isEqualTo(2)
    }

    @Test
    fun `C2 배율 — 대표 요소 절대 좌표가 독립 리터럴 기대값으로 프레임을 채운다`() {
        // 기대값은 DesignPreviewProfile 재유도가 아닌 손계산 독립 리터럴이다(replica oracle 금지).
        // Toolbar 패널 left = (1691 − 240)dp × 1.75 = 2539.25px
        assertThat(html).contains("left:2539.25px")
        // Library AppBar 폭 = 1691dp × 1.75 = 2959.25px — 프레임 가로를 정확히 채운다
        assertThat(html).contains("width:2959.25px")
        // FAB left = (1691 − 56 − 24)dp × 1.75 = 2819.25px — 우하단 코너
        assertThat(html).contains("left:2819.25px")
        // Editor 3패널 높이(전고−상태바+AppBar 밴드) = (1056 − 94.286)dp × 1.75 = 1682.9995 → 1683.00px
        assertThat(html).contains("height:1683.00px")
        // AppBar 밴드 높이 = 64dp × 1.75 = 112.00px
        assertThat(html).contains("height:112.00px")
    }

    @Test
    fun `모든 절대 좌표 left 값이 프레임 폭 이내이고 콘텐츠가 프레임 우측까지 도달한다`() {
        val leftValues = Regex("""left:(-?[0-9.]+)px""").findAll(html)
            .map { it.groupValues[1].toDouble() }
            .toList()
        assertThat(leftValues).isNotEmpty()
        for (left in leftValues) {
            assertThat(left).isAtMost(2959.25) // = 1691dp × 1.75 (독립 리터럴)
            assertThat(left).isAtLeast(0.0)
        }
        // 미스케일 회귀 방지 — 배율 누락 시 left 최대치는 ≈1691px 에 머물러 이 하한이 RED 가 된다
        assertThat(leftValues.max()).isAtLeast(2539.25)
    }

    @Test
    fun `목업 CSS 와 HTML 은 새 CSS 커스텀 프로퍼티를 선언하지 않고 기존 토큰을 참조만 한다`() {
        // 좌변 선언(--md-sys-…:)은 DesignPreviewHtmlGenerator 의 :root/.stage--light/.stage--dark
        // 블록에만 존재해야 한다 — chrome CSS 규칙과 chrome HTML(인라인 style 포함) 양쪽 모두
        // 선언 0 을 직접 assert 한다(참조 var(...) 는 콜론이 뒤따르지 않아 매치되지 않는다).
        val declaration = Regex("""--md-sys-[a-z0-9-]+\s*:""")
        assertThat(declaration.findAll(css).count()).isEqualTo(0)
        assertThat(declaration.findAll(html).count()).isEqualTo(0)
        assertThat(Regex("""var\(--md-sys-[a-z0-9-]+\)""").findAll(css).count()).isGreaterThan(0)
        assertThat(Regex("""var\(--md-sys-[a-z0-9-]+\)""").findAll(html).count()).isGreaterThan(0)
    }

    @Test
    fun `C4 — flex 신축과 auto 마진과 양끝 정렬 배치가 emit 되지 않는다`() {
        // 고정 leaf 박스 내부의 단일 콘텐츠 센터링(display:flex + center)은 C4 가 허용하는
        // 고정 프레임 내 정렬이다. 금지 대상은 형제 요소를 콘텐츠/여백 기반으로 유동 분배하는
        // 신축 배치 family — flex 성장 계수, auto 마진, 양끝 정렬 — 이다(구조적 정규식 대조).
        val fluid = Regex(
            """flex:\s*[0-9]|margin-(left|right):\s*auto|justify-content:\s*(space-between|space-around|flex-end)"""
        )
        assertThat(fluid.findAll(css).map { it.value }.toList()).isEmpty()
        assertThat(fluid.findAll(html).map { it.value }.toList()).isEmpty()
    }

    @Test
    fun `콘텐츠 색 스와치가 실 팔레트 SSoT 값으로 emit 된다`() {
        // 인라인 프리셋 3색만 emit 된다(D8=C — 팔레트 전량은 팝업 그리드 소관이고 팝업은
        // 미러 대상 밖, P16). DrawTab 펜 프리셋 = PenColors.ALL 선두 3, InsertTab 선 프리셋 =
        // ShapeColors.LINE_PALETTE 선두 3, HomeTab 텍스트 프리셋 = TextColors.palette flatten
        // 인덱스 [0,4,8](검정·빨강·파랑, D10=A) — SSoT 객체에서 직접 read 한 값이 전부
        // 산출물에 나타나야 한다(하드코딩 복제 drift 차단).
        val penPresetHexes = PenColors.ALL.take(3).map { "#%06X".format(it and 0xFFFFFF) }
        val linePresetHexes = ShapeColors.LINE_PALETTE.take(3).map { "#%06X".format(it and 0xFFFFFF) }
        val textAll = TextColors.all.map { it.toArgb() }
        assertThat(textAll).hasSize(12)
        val textPresetHexes = listOf(0, 4, 8).map { "#%06X".format(textAll[it] and 0xFFFFFF) }
        for (hex in penPresetHexes + linePresetHexes + textPresetHexes) {
            assertThat(html).contains("background:$hex")
        }
        // 독립 리터럴 스폿체크 — 과거 하드코딩과 값이 다른 역할로 SSoT 소비를 실증한다
        assertThat(html).contains("background:#0066CC") // PenColors.BLUE (프리셋 2번째)
        assertThat(html).contains("background:#D32F2F") // TextColors.Red (프리셋 인덱스 4)
    }

    @Test
    fun `게이트-P 형광펜 팔레트 인라인 프리셋 3색이 cssRgba SSoT 값으로 emit 되고 독립 리터럴과 일치한다`() {
        // 인라인 프리셋 3색만 emit 된다(D8=C, 위 테스트와 동형 근거) — HighlighterColors.ALL
        // 선두 3(YELLOW/GREEN/PINK) 을 SSoT 에서 직접 read(기존 #%06X 선례와 동형). 생성기의
        // private cssRgba() 를 재구현하지 않고 rgba 산식만 독립 계산한다.
        for (color in HighlighterColors.ALL.take(3)) {
            val r = (color shr 16) and 0xFF
            val g = (color shr 8) and 0xFF
            val b = color and 0xFF
            val a = (color ushr 24) and 0xFF
            val expected = "rgba($r, $g, $b, ${"%.2f".format(Locale.ROOT, a / 255.0)})"
            assertThat(html).contains(expected)
        }
        // 독립 리터럴 스폿체크 — YELLOW(0x80FFFF00) 손계산: r=255,g=255,b=0, a=128/255=0.50
        assertThat(html).contains("rgba(255, 255, 0, 0.50)")
    }
}
