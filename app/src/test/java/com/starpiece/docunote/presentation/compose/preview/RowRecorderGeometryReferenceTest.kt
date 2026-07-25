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
     * Toolbar 콘텐츠 [Cursor] 의 y 초기값 — `TAB_ROW_HEIGHT_DP`(48.0) + `PANEL_PADDING_DP`
     * (16.0), `DesignPreviewChromeMockupGenerator.kt` companion 상수 리터럴 그대로 손전사
     * (재계산이 아니라 값 재확인 — R6).
     */
    private val TOOLBAR_CONTENT_INITIAL_Y = 64.0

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

    // ===== tabRow — 병렬 4행 =====

    @Test
    fun `tabRow 4개 병렬 행의 fs=1_0 참조 최대 높이가 TAB_ROW_HEIGHT_DP 와 일치한다`() {
        var recorder: RowRecorder? = null
        generator.tabRow(DesignPreviewChromeMockupGenerator.ChromeTab.HOME, recorderOut = { recorder = it })

        assertThat(recorder).isNotNull()
        assertThat(recorder!!.records).hasSize(4)
        assertThat(recorder!!.records.map { it.kind }).containsExactly("tab", "tab", "tab", "tab")

        val maxHeight = DesignPreviewGeometryReference.maxRowHeightDp(
            recorder!!.records,
            fs = DesignPreviewProfile.BASE_FONT_SCALE
        )
        assertWithMessage("탭 밴드 fs=1.0 참조 최대 높이가 실 TAB_ROW_HEIGHT_DP(48.0) 와 불일치")
            .that(maxHeight).isEqualTo(48.0)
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

    // ===== 계급 C/D(고정) 행 props — top 만, A/B(성장) 행 — top+height =====

    @Test
    fun `고정 행(divider label 등)의 props 는 top 만이고, 성장 행(switchRow dropdown 등)은 top+height 다`() {
        var recorder: RowRecorder? = null
        generator.drawTabContent(rowRecorderOut = { recorder = it })

        val fixedKinds = setOf("label", "spacer")
        val growingKinds = setOf("switchRow", "segmented")

        for (row in recorder!!.records) {
            when (row.kind) {
                in fixedKinds -> assertWithMessage("${row.kind}(ord=${row.ord}) 는 top 만 재기입해야 한다")
                    .that(row.props).containsExactly("top")
                in growingKinds -> assertWithMessage("${row.kind}(ord=${row.ord}) 는 top+height 를 재기입해야 한다")
                    .that(row.props).containsExactly("top", "height")
                else -> {}
            }
        }
    }
}
