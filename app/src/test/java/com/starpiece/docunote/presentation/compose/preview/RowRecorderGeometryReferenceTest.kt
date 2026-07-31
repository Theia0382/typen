package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.shape.model.FillType
import com.starpiece.docunote.domain.shape.model.LineStyle
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import org.junit.Test

/**
 * [RowRecorder] 가 실 [DesignPreviewChromeMockupGenerator] 진행에서 적재한 행 레코드가
 * [DesignPreviewGeometryReference] 의 fs=1.0 산출과 정확히 일치함을 검증한다.
 *
 * 두 값은 emit-side(`Cursor` 의 `advance` 누적 — `chainBottomDpOut` 채널)와 structure-side
 * (recorder 적재 데이터의 참조 재계산)라는 별개 경로에서 나온다. 다만 **실 검출 표면은
 * 정직하게 한정된다** — 대부분의 행은 `advanceRecording` 이 동일 인자를 양쪽에 한 호출로
 * 공급하므로 그 행들에서 parity 는 구조적으로 성립하고, 이 게이트가 실제로 잡는 것은
 * (a) 기록/전진을 분리 수행하는 특수 primitive(swatchGrid/shapeGrid/textFieldGrid)의 간격
 * 기록 drift, (b) 행 누락·중복·순서·gapAfterDp 오기·minH 불일치다. 텍스트 슬롯의 role/lcRef
 * 오배선은 fs=1.0 산출을 바꾸지 않아 여기서 관측되지 않으며(성장 행은 fs=1.0 에서 항상
 * minH 가 지배), fs≠1.0 산식의 진실 앵커는 실기기 캡처다.
 */
class RowRecorderGeometryReferenceTest {

    private val profile = DesignPreviewDisplayProfile(280)
    private val generator = DesignPreviewChromeMockupGenerator(profile)

    /**
     * Toolbar 콘텐츠 [Cursor] 의 y 초기값 — 실기기 캡처로 확정된 fs=1.0 탭 밴드 높이
     * (78.86dp, SM-X910 density 280 픽셀 판독) + 실 `TabRow` 하단 구분선 두께
     * (`TAB_ROW_DIVIDER_HEIGHT_DP`, 1.0, F-1) + `PANEL_PADDING_DP`(16.0) = 95.86dp.
     *
     * **손전사 독립 리터럴이다** — 생성기 산출을 다시 불러 만들면 이 파일의 chainBottom parity
     * 단언이 "생성기 산출 대 생성기 산출" 자기 대조가 되어 독립 pin 성격을 잃는다. 생성기
     * 파생값과 이 리터럴이 일치하는지는 아래
     * [탭 밴드 파생값이 손전사 진입 y 리터럴과 일치한다] 가 별도 축으로 확인한다.
     */
    private val TOOLBAR_CONTENT_INITIAL_Y: Double = 95.86

    private fun assertChainBottomParity(label: String, actualY: Double?, recorder: RowRecorder?) {
        assertWithMessage("$label — chainBottomDpOut 이 호출되지 않았다").that(actualY).isNotNull()
        assertWithMessage("$label — rowRecorderOut 이 호출되지 않았다").that(recorder).isNotNull()

        val referenceY = DesignPreviewGeometryReference.chainBottomDp(
            recorder!!.records,
            TOOLBAR_CONTENT_INITIAL_Y,
            fs = DesignPreviewProfile.BASE_FONT_SCALE
        )

        assertWithMessage("$label — fs=1.0 참조 chainBottom 이 실 Cursor 진행과 불일치")
            .that(referenceY).isEqualTo(actualY)
    }

    // ===== chainBottom(fs=1.0) parity — 4탭 x 대표 변형 =====

    @Test
    fun `HOME 탭 fs=1_0 참조 chainBottom 이 실 Cursor 진행과 일치한다`() {
        var actualY: Double? = null
        var recorder: RowRecorder? = null
        generator.homeTabContent(chainBottomDpOut = { actualY = it }, rowRecorderOut = { recorder = it })
        assertChainBottomParity("HOME", actualY, recorder)
    }

    @Test
    fun `DRAW 탭(기본 펜) fs=1_0 참조 chainBottom 이 실 Cursor 진행과 일치한다`() {
        var actualY: Double? = null
        var recorder: RowRecorder? = null
        generator.drawTabContent(chainBottomDpOut = { actualY = it }, rowRecorderOut = { recorder = it })
        assertChainBottomParity("DRAW default", actualY, recorder)
    }

    @Test
    fun `DRAW 탭(지우개, 색상 섹션 부재) fs=1_0 참조 chainBottom 이 실 Cursor 진행과 일치한다`() {
        var actualY: Double? = null
        var recorder: RowRecorder? = null
        generator.drawTabContent(
            penConfig = PenConfig().withPenType(PenType.ERASER),
            chainBottomDpOut = { actualY = it },
            rowRecorderOut = { recorder = it }
        )
        assertChainBottomParity("DRAW eraser", actualY, recorder)
    }

    @Test
    fun `INSERT 탭(기본, 도형 채우기 없음) fs=1_0 참조 chainBottom 이 실 Cursor 진행과 일치한다`() {
        var actualY: Double? = null
        var recorder: RowRecorder? = null
        generator.insertTabContent(chainBottomDpOut = { actualY = it }, rowRecorderOut = { recorder = it })
        assertChainBottomParity("INSERT default", actualY, recorder)
    }

    @Test
    fun `INSERT 탭(도형 단색 채우기) fs=1_0 참조 chainBottom 이 실 Cursor 진행과 일치한다`() {
        var actualY: Double? = null
        var recorder: RowRecorder? = null
        generator.insertTabContent(
            shapeStyle = ShapeStyle.DEFAULT.withFillType(FillType.SOLID),
            chainBottomDpOut = { actualY = it },
            rowRecorderOut = { recorder = it }
        )
        assertChainBottomParity("INSERT solid fill", actualY, recorder)
    }

    @Test
    fun `INSERT 탭(이미지 선택, 테두리 있음) fs=1_0 참조 chainBottom 이 실 Cursor 진행과 일치한다`() {
        var actualY: Double? = null
        var recorder: RowRecorder? = null
        generator.insertTabContent(
            selectedImageStyle = ImageStyle(border = LineStyle()),
            chainBottomDpOut = { actualY = it },
            rowRecorderOut = { recorder = it }
        )
        assertChainBottomParity("INSERT image border", actualY, recorder)
    }

    @Test
    fun `LAYOUT 탭(기본 여백) fs=1_0 참조 chainBottom 이 실 Cursor 진행과 일치한다`() {
        var actualY: Double? = null
        var recorder: RowRecorder? = null
        generator.layoutTabContent(chainBottomDpOut = { actualY = it }, rowRecorderOut = { recorder = it })
        assertChainBottomParity("LAYOUT default", actualY, recorder)
    }

    @Test
    fun `LAYOUT 탭(사용자 정의 여백, textFieldGrid 4개) fs=1_0 참조 chainBottom 이 실 Cursor 진행과 일치한다`() {
        var actualY: Double? = null
        var recorder: RowRecorder? = null
        generator.layoutTabContent(
            customMargin = true,
            chainBottomDpOut = { actualY = it },
            rowRecorderOut = { recorder = it }
        )
        assertChainBottomParity("LAYOUT custom margin", actualY, recorder)
    }

    /**
     * 손전사 진입 y 리터럴([TOOLBAR_CONTENT_INITIAL_Y])이 생성기 실 emit 경로의 파생값과
     * 일치하는지 확인한다 — 리터럴을 독립 pin 으로 유지하면서도 emit 경로 변경 시 즉시
     * RED 가 되도록 두 값을 이 한 축에서만 만나게 한다.
     */
    @Test
    fun `탭 밴드 파생값이 손전사 진입 y 리터럴과 일치한다`() {
        var tabRecords: List<RowRecord> = emptyList()
        generator.tabRow(
            DesignPreviewChromeMockupGenerator.ChromeTab.HOME,
            recorderOut = { tabRecords = it.records }
        )
        val derived = DesignPreviewGeometryReference.tabBandHeightDp(
            tabRecords,
            DesignPreviewProfile.BASE_FONT_SCALE
        ) + DesignPreviewChromeMockupGenerator.TAB_ROW_DIVIDER_HEIGHT_DP +
            DesignPreviewChromeMockupGenerator.PANEL_PADDING_DP

        assertWithMessage("생성기 파생 진입 y 가 손전사 리터럴(95.86dp)과 다르다 — emit 경로 변경 미반영")
            .that(derived).isWithin(0.01).of(TOOLBAR_CONTENT_INITIAL_Y)
    }

    // ===== tabRow — 병렬 4행 =====

    /**
     * `hByLc[0]`(lc=1 안전 하한 앵커)이 M3 `Tab` 컨테이너 하한 상수
     * [DesignPreviewChromeMockupGenerator.TAB_ROW_HEIGHT_DP] 에서 직접 파생되는 배선을
     * 확인한다(두 곳 독립 리터럴 drift 차단). 이 상수는 밴드 emit 높이로 직접 쓰이지 않는다 —
     * emit 은 `tabBandHeightDp` 산출을 쓰고, 그 산출은 실측 델타 항이 지배한다.
     */
    @Test
    fun `tabRow 4개 병렬 행의 hByLc(0) 이 M3 Tab 하한 상수 TAB_ROW_HEIGHT_DP 에서 파생된다`() {
        assertWithMessage("hByLc[0] 이 M3 Tab 하한 상수 TAB_ROW_HEIGHT_DP 에서 파생되지 않았다")
            .that(DesignPreviewGeometryReference.TAB_BAND_HEIGHT_BY_LINE_COUNT[0])
            .isEqualTo(DesignPreviewChromeMockupGenerator.TAB_ROW_HEIGHT_DP)
    }

    /**
     * 4탭(HOME/DRAW/INSERT/LAYOUT) 병렬 밴드의 fs=1.0 산출이 **텍스트가 요구하는 최소 높이**를
     * 실제로 담는지, `Δ` 표를 소비하지 않는 독립 축으로 확인한다.
     *
     * 밴드 산출값을 `Δ` 표에서 나온 절대 리터럴과 등호로 맞추면 자기지시가 된다 — `Δ(100)` 자체가
     * "캡처 절대 78.86 − 48.0" 으로 역산된 값이라 `48 + (78.86 − 48) == 78.86` 을 확인하는 꼴이기
     * 때문이다. 그래서 여기서는 표(lineCount)와 typescale(line-height) 두 독립 SSoT 로 하한을
     * 재계산해 부등식으로 단언한다: 가장 많이 접히는 탭이 `lc` 줄이면 밴드는 최소
     * `lc × title-small line-height` 이상이어야 한다.
     */
    @Test
    fun `tabRow 4개 병렬 행의 fs=1_0 밴드 높이가 표·typescale 독립 하한을 담는다`() {
        var recorder: RowRecorder? = null
        generator.tabRow(DesignPreviewChromeMockupGenerator.ChromeTab.HOME, recorderOut = { recorder = it })

        assertThat(recorder).isNotNull()
        assertThat(recorder!!.records).hasSize(4)
        assertThat(recorder!!.records.map { it.kind }).containsExactly("tab", "tab", "tab", "tab")

        val fs = DesignPreviewProfile.BASE_FONT_SCALE
        val bandHeight = DesignPreviewGeometryReference.tabBandHeightDp(recorder!!.records, fs = fs)
        val textFloor = recorder!!.records.flatMap { it.texts }
            .maxOf { DesignPreviewGeometryReference.textSlotHeightDp(it, fs) }

        assertWithMessage("탭 밴드 fs=1.0 산출이 텍스트 요구 높이(표 lineCount x title-small line-height)보다 작다")
            .that(bandHeight).isAtLeast(textFloor)
        assertWithMessage("탭 밴드 fs=1.0 산출이 M3 Tab 컨테이너 하한(48dp) 미만이다")
            .that(bandHeight).isAtLeast(DesignPreviewChromeMockupGenerator.TAB_ROW_HEIGHT_DP)
    }

    /**
     * 탭 밴드 모델 두 항의 실제 지배 관계를 명시 pin 한다 —
     * `bandH(fs) = max(hByLc[lc-1], hByLc[0] + Δ(fs))` 에서 `Δ` 곡선이 캡처 절대 높이를
     * `hByLc[0]` 대비 델타로 역산한 값이라, 현 데이터에서는 9 fs 토큰 전 구간에서 델타 항이
     * 지배한다. `hByLc` 는 그 아래에 놓인 lineCount 단계별 **안전 하한**이다.
     *
     * 이 관계를 코드로 고정해 두면, 두 항 중 어느 쪽이 판정을 좌우하는지가 문면 주장이 아니라
     * 실측이 된다 — 지배 관계가 뒤집히면(예: 캡처 재판독으로 델타가 낮아지면) 이 pin 이
     * RED 로 알린다.
     */
    @Test
    fun `탭 밴드 모델은 fs 전 구간에서 실측 델타 항이 lineCount 단계 하한을 지배한다`() {
        var recorder: RowRecorder? = null
        generator.tabRow(DesignPreviewChromeMockupGenerator.ChromeTab.HOME, recorderOut = { recorder = it })
        val records = recorder!!.records

        val byLcFloor = DesignPreviewGeometryReference.TAB_BAND_HEIGHT_BY_LINE_COUNT[0]
        for (fs in DesignPreviewProfile.FONT_SCALES) {
            val delta = DesignPreviewGeometryReference.TAB_BAND_GROWTH_DELTA_DP.getValue(fs.toFontScaleToken())
            val deltaFloor = byLcFloor + delta
            val bandHeight = DesignPreviewGeometryReference.tabBandHeightDp(records, fs = fs)
            assertWithMessage("fs=${fs.toFontScaleToken()} 에서 밴드 높이가 델타 항 산출과 다르다 — 지배 관계 전환")
                .that(bandHeight).isWithin(0.001).of(deltaFloor)
        }
    }

    @Test
    fun `tabRow 4개 행의 lcRef 가 ChromeFontScaleLineCounts 표 rowId 와 정확히 대응한다`() {
        var recorder: RowRecorder? = null
        generator.tabRow(DesignPreviewChromeMockupGenerator.ChromeTab.DRAW, recorderOut = { recorder = it })

        val lcRefs = recorder!!.records.flatMap { it.texts }.map { it.lcRef }
        assertThat(lcRefs).containsExactly("tabs.home", "tabs.draw", "tabs.insert", "tabs.layout").inOrder()
        for (lcRef in lcRefs) {
            assertWithMessage("$lcRef 가 ChromeFontScaleLineCounts.table 에 없다")
                .that(ChromeFontScaleLineCounts.table).containsKey(lcRef)
        }
    }

    // ===== centeredBlock(Library 빈 상태) =====

    @Test
    fun `Library 빈 상태 centered block fs=1_0 참조 top 이 실 emit 산식과 일치한다`() {
        var recorder: RowRecorder? = null
        generator.libraryEmptyState(recorderOut = { recorder = it })

        assertThat(recorder).isNotNull()
        assertThat(recorder!!.records).hasSize(3)

        // libraryEmptyState 실 emit 산식(아이콘 80 + 간격 16 + 제목 32 + 간격 8 + 부제 20) 독립
        // 재현 — 상수는 실 emit 파일의 리터럴 그대로 손전사(재계산이 아니라 값 재확인, R6).
        val centerY = profile.logicalHeightDp / 2.0
        val expectedTotalHeight = 80.0 + 16.0 + 32.0 + 8.0 + 20.0
        val expectedTop = centerY - expectedTotalHeight / 2.0

        val referenceTop = DesignPreviewGeometryReference.centeredBlockTopDp(
            centerY,
            recorder!!.records,
            fs = DesignPreviewProfile.BASE_FONT_SCALE
        )
        assertWithMessage("Library 빈 상태 fs=1.0 참조 blockTop 이 실 emit 산식과 불일치")
            .that(referenceTop).isEqualTo(expectedTop)
    }

    // ===== ChromeFontScaleLineCounts 표 대비 wiring 완전성 =====

    /**
     * [ChromeFontScaleLineCounts.table] 의 29개 rowId 전부가 recorder wiring 어딘가에서 실제로
     * 나타나는지 대조한다 — 표와 recorder wiring 은 서로 독립적으로 유지되는 별개 산출물이라
     * 이 대조는 진짜 커버리지 오라클이다(recorder 자신의 lcRef 목록을 표로 삼아 자기 자신과
     * 대조하는 tautology 가 아니다).
     */
    @Test
    fun `ChromeFontScaleLineCounts 표 rowId 29종 전부가 recorder wiring 에 나타난다`() {
        val wiredLcRefs = mutableSetOf<String>()

        var tabRecorder: RowRecorder? = null
        generator.tabRow(DesignPreviewChromeMockupGenerator.ChromeTab.HOME, recorderOut = { tabRecorder = it })
        wiredLcRefs += tabRecorder!!.records.flatMap { it.texts }.mapNotNull { it.lcRef }

        var drawRecorder: RowRecorder? = null
        generator.drawTabContent(rowRecorderOut = { drawRecorder = it })
        wiredLcRefs += drawRecorder!!.records.flatMap { it.texts }.mapNotNull { it.lcRef }

        var layoutRecorder: RowRecorder? = null
        generator.layoutTabContent(rowRecorderOut = { layoutRecorder = it })
        wiredLcRefs += layoutRecorder!!.records.flatMap { it.texts }.mapNotNull { it.lcRef }

        var insertDefaultRecorder: RowRecorder? = null
        generator.insertTabContent(rowRecorderOut = { insertDefaultRecorder = it })
        wiredLcRefs += insertDefaultRecorder!!.records.flatMap { it.texts }.mapNotNull { it.lcRef }

        var insertImageRecorder: RowRecorder? = null
        generator.insertTabContent(
            selectedImageStyle = ImageStyle(border = LineStyle()),
            rowRecorderOut = { insertImageRecorder = it }
        )
        wiredLcRefs += insertImageRecorder!!.records.flatMap { it.texts }.mapNotNull { it.lcRef }

        assertWithMessage("표 rowId 와 recorder wiring lcRef 집합이 정확히 일치하지 않는다")
            .that(wiredLcRefs).containsExactlyElementsIn(ChromeFontScaleLineCounts.table.keys)
        assertThat(wiredLcRefs).hasSize(ChromeFontScaleLineCounts.ROW_COUNT)
    }

    // ===== 요소 재기입 방식 계약 — heightMode 가 행 계급과 정합 =====

    /**
     * 엔진 재기입 방식의 SSoT 는 요소 단위 [ElementHeightMode] 다 — 고정 행(계급 C/D)의 등록
     * 요소는 전부 [ElementHeightMode.None](top 만 재기입)이어야 하고, 성장 행(A/B)은 fs 성장을
     * 추종하는 요소([ElementHeightMode.Row]/[ElementHeightMode.Text]/
     * [ElementHeightMode.SwitchRowSpecial])를 1개 이상 보유해야 한다(성장 분류인데 전 요소가
     * 동결이면 브라우저 표시가 fs 에 잠긴다).
     */
    @Test
    fun `고정 행 요소는 전부 heightMode None 이고 성장 행은 성장 추종 요소를 1개 이상 보유한다`() {
        for (row in allChromeCensusRecords()) {
            if (!row.hasDom) continue
            if (row.growthClass.isGrowing) {
                assertWithMessage("성장 행 kind=${row.kind} 에 fs 성장 추종 요소가 하나도 없다")
                    .that(row.elements.any { it.heightMode != ElementHeightMode.None }).isTrue()
            } else {
                row.elements.forEachIndexed { index, element ->
                    assertWithMessage("고정 행 kind=${row.kind} 요소[$index] 가 None 이 아니다(${element.heightMode})")
                        .that(element.heightMode).isEqualTo(ElementHeightMode.None)
                }
            }
        }
    }

    // ===== 표↔계급 계약 확장 — 4탭 대표 변형 + libraryEmptyState 전체 census =====
    // census 수집([allChromeCensusRecords])은 이 클래스와 EN-3 축①
    // ([DesignPreviewGeometryEngineTextRoleCoverageGateTest]) 이 공유하는 SSoT다(ChromeCensusRecords.kt).

    /**
     * 불변식 — lcRef 보유 텍스트 슬롯이 있으면 반드시 계급 A, 계급 B 행은 lcRef 를
     * 전혀 보유하지 않는다. [RowGrowthClass.forTexts] 가 이 invariant 를 유도하므로, 이 테스트는
     * "유도 함수가 옳다"가 아니라 "실 [DesignPreviewChromeMockupGenerator] 호출부가 유도 함수를
     * 실제로 쓴다"를 확인하는 배선 오라클이다(호출부가 계급을 손전사로 되돌리면 이 테스트가
     * 잡는다).
     */
    @Test
    fun `lcRef 보유 텍스트 슬롯이 있는 행은 전부 계급 A 이고, 계급 B 행은 lcRef 를 전혀 보유하지 않는다`() {
        for (row in allChromeCensusRecords()) {
            if (row.texts.isEmpty()) continue
            val hasLcRef = row.texts.any { it.lcRef != null }
            if (hasLcRef) {
                assertWithMessage("kind=${row.kind} 가 lcRef 를 보유하는데 계급 A 가 아니다(실제: ${row.growthClass})")
                    .that(row.growthClass).isEqualTo(RowGrowthClass.A)
            } else {
                assertWithMessage("kind=${row.kind} 가 lcRef 없이 계급 B 가 아니다(실제: ${row.growthClass})")
                    .that(row.growthClass).isEqualTo(RowGrowthClass.B)
            }
        }
    }

    /**
     * 계급 A/B 행 수의 pin — census 컨테이너 8종([allChromeCensusRecords] — tabRow + HOME +
     * DRAW + LAYOUT×2 + INSERT×2 콘텐츠 + libraryEmptyState) 이 실제로 적재한 계급 A/B 행
     * 수를 고정값과 대조한다. 값 자체는 산식 재유도가 아니라 이 스위트를 실행해 얻은 결과를
     * 그대로 옮겨 적은 "실행 결과 pin"이다(변화 감지 전용 — truth 아님). census 구성(census
     * 컨테이너 종류·탭 변형)이 바뀌면 이 값도 함께 재측정해야 한다.
     */
    @Test
    fun `census 컨테이너 8종의 계급 A B 행 수가 실행 결과 pin 과 일치한다`() {
        val records = allChromeCensusRecords()
        val aCount = records.count { it.growthClass == RowGrowthClass.A }
        val bCount = records.count { it.growthClass == RowGrowthClass.B }
        assertWithMessage("계급 A 행 수(census 컨테이너 8종 합)").that(aCount).isEqualTo(EXPECTED_A_COUNT)
        assertWithMessage("계급 B 행 수(census 컨테이너 8종 합)").that(bCount).isEqualTo(EXPECTED_B_COUNT)
    }

    /**
     * emit↔record 폐쇄 — kind 가 텍스트-역할 CSS class(font-size 보유 `.chrome-*`)를
     * emit 하면 그 kind 의 [RowRecord.texts] 는 비어있지 않아야 한다. `RowRecorder.record` 의
     * 가드([RowGrowthClass.forTexts] 사용 강제)는 "texts 보유 ⟹ 계급 growing" 방향만 막는다 —
     * 이 표는 그 반대 방향(텍스트-역할 div 를 emit 하면서 texts 인자 자체를 누락)을 막는다.
     */
    private val KIND_TEXT_ROLE_CLASSES: Map<String, Boolean> = mapOf(
        "label" to true,
        "valueRow" to true,
        "textFieldGridRow" to true,
        "shapeGridRow" to true,
        "outlinedButton" to true,
        "dropdown" to true,
        // chrome-segmented(컨테이너) 자신은 22종 font-size class 밖이지만, 그 자식
        // chrome-segment 는 22종 텍스트-역할 class 이고 2단 서수(NestedCell)로 등록된다 —
        // 즉 이 kind 는 텍스트-역할 class 를 emit 한다.
        "segmented" to true,
        "tab" to true,
        "switchRow" to true,
        "libraryEmptyTitle" to true,
        "libraryEmptySubtitle" to true,
        "libraryEmptyIcon" to false,
        "divider" to false,
        "spacer" to false,
        // 텍스트-역할 class 미emit kind — 명시 false 등재(미등재 kind 는 아래 테스트가 즉시 RED)
        "swatchRow" to false,
        "swatchRowCoarse" to false,
        "swatchGridRow" to false,
        "iconButtonRow" to false, // chrome-icon-btn 은 글리프 리터럴 px(면제 class) — 텍스트 역할 아님
        "slider" to false
    )

    @Test
    fun `텍스트-역할 class 를 emit 하는 kind 는 RowRecord texts 가 비어있지 않다`() {
        for (row in allChromeCensusRecords()) {
            val emitsTextRole = KIND_TEXT_ROLE_CLASSES[row.kind]
                ?: throw AssertionError(
                    "kind=${row.kind} 가 KIND_TEXT_ROLE_CLASSES 에 미등재다 — 신규 kind 는 텍스트-역할 " +
                        "emit 여부를 명시 등재해야 한다(손목록 누수 차단)"
                )
            if (emitsTextRole) {
                assertWithMessage("kind=${row.kind} 는 텍스트-역할 class 를 emit 하는데 texts 가 비어있다")
                    .that(row.texts).isNotEmpty()
            }
        }
    }

    private companion object {
        /** [allChromeCensusRecords] 실행 결과의 계급 A 행 수 — 이 스위트 실행 결과를 그대로 옮겨 적은 값. */
        const val EXPECTED_A_COUNT = 18
        /** [allChromeCensusRecords] 실행 결과의 계급 B 행 수 — 이 스위트 실행 결과를 그대로 옮겨 적은 값. */
        const val EXPECTED_B_COUNT = 41
    }
}
