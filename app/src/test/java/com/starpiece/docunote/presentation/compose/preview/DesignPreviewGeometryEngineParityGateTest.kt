package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.shape.model.FillType
import com.starpiece.docunote.domain.shape.model.LineStyle
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.presentation.compose.preview.DesignPreviewChromeMockupGenerator.ChromeStageVariant
import com.starpiece.docunote.presentation.compose.preview.DesignPreviewChromeMockupGenerator.ChromeTab
import org.junit.Test

/**
 * EN-1(이식 동등성 — 추출-실행) — 커밋본에서 byte 추출한 `geometry-engine` 블록을 Rhino 로
 * 평가하고, `compute(fsToken)` 순수 산술 산출을 [DesignPreviewGeometryReference](Kotlin 참조
 * 기하)와 45조합(fs 9 × ds 5) × 전 섹션 항목(toolbarPanel 9변형 + centeredBlock 1변형, static
 * 2변형은 compute 스코프 밖이라 제외) 전수에서 double 수치 동등(tolerance 0)으로 대조한다.
 *
 * 추출 원천은 [GeometryEngineBlockExtractor] 를 거친 커밋본 그 자체다(round-trip byte 게이트
 * [DesignPreviewGeneratorTest] 가 신선도를 보증) — 생성기의 in-memory GEO 데이터 객체를
 * 재사용(사본 평가)하지 않는다. Kotlin 측 대조 기준도 원본 상수를 옮겨 적은 사본이 아니라
 * [DesignPreviewGeometryReference.rowHeightDp] 를 조합마다 독립 재호출한 결과다.
 *
 * 행 레코드는 GEO 데이터 emit 원본과 마찬가지로 [DesignPreviewChromeMockupGenerator] 를
 * 재호출해 얻는다 — 이 recorder 채널은 [RowRecorderGeometryReferenceTest] 가 이미
 * emit-side/structure-side 동등을 확인한 그 채널이므로 재유도가 아니라 소비다. `top`/`height`
 * 누적 순서(초기 y → 행별 `y += h(fs) + gap`)는 `geometry-engine` 블록의 `computeToolbarSection`/
 * `computeCenteredBlock` 과 동일한 좌→우 결합 순서를 그대로 재현해 IEEE754 상 동일 산출을
 * 보장한다(§1.5.1 위임 #2).
 */
class DesignPreviewGeometryEngineParityGateTest {

    private data class VariantRecords(val tabRecords: List<RowRecord>, val contentRecords: List<RowRecord>)

    private fun tabFor(variant: ChromeStageVariant): ChromeTab = when (variant) {
        ChromeStageVariant.HOME_DEFAULT -> ChromeTab.HOME
        ChromeStageVariant.DRAW_DEFAULT, ChromeStageVariant.DRAW_HIGHLIGHTER, ChromeStageVariant.DRAW_ERASER ->
            ChromeTab.DRAW
        ChromeStageVariant.INSERT_DEFAULT, ChromeStageVariant.INSERT_SOLID_FILL,
        ChromeStageVariant.INSERT_IMAGE_SELECTED -> ChromeTab.INSERT
        ChromeStageVariant.LAYOUT_DEFAULT, ChromeStageVariant.LAYOUT_CUSTOM_MARGIN -> ChromeTab.LAYOUT
        else -> error("$variant 는 toolbarPanel 변형이 아니다")
    }

    /** [variant] 의 행 레코드 — `null` 이면 static 스코프(LIBRARY/OVERLAYS, 엔진 무개입, D59). */
    private fun recordsFor(profile: DesignPreviewDisplayProfile, variant: ChromeStageVariant): VariantRecords? {
        val g = DesignPreviewChromeMockupGenerator(profile)
        var content: List<RowRecord>? = null
        when (variant) {
            ChromeStageVariant.HOME_DEFAULT -> g.homeTabContent(rowRecorderOut = { content = it.records })
            ChromeStageVariant.DRAW_DEFAULT -> g.drawTabContent(rowRecorderOut = { content = it.records })
            ChromeStageVariant.DRAW_HIGHLIGHTER -> g.drawTabContent(
                PenConfig().withPenType(PenType.HIGHLIGHTER),
                rowRecorderOut = { content = it.records }
            )
            ChromeStageVariant.DRAW_ERASER -> g.drawTabContent(
                PenConfig().withPenType(PenType.ERASER),
                rowRecorderOut = { content = it.records }
            )
            ChromeStageVariant.INSERT_DEFAULT -> g.insertTabContent(rowRecorderOut = { content = it.records })
            ChromeStageVariant.INSERT_SOLID_FILL -> g.insertTabContent(
                shapeStyle = ShapeStyle.DEFAULT.withFillType(FillType.SOLID),
                selectedShapeIndex = 1,
                rowRecorderOut = { content = it.records }
            )
            ChromeStageVariant.INSERT_IMAGE_SELECTED -> g.insertTabContent(
                selectedImageStyle = ImageStyle(border = LineStyle()),
                rowRecorderOut = { content = it.records }
            )
            ChromeStageVariant.LAYOUT_DEFAULT -> g.layoutTabContent(rowRecorderOut = { content = it.records })
            ChromeStageVariant.LAYOUT_CUSTOM_MARGIN -> g.layoutTabContent(
                customMargin = true,
                rowRecorderOut = { content = it.records }
            )
            ChromeStageVariant.LIBRARY_EMPTY -> g.libraryEmptyState(recorderOut = { content = it.records })
            ChromeStageVariant.LIBRARY, ChromeStageVariant.OVERLAYS -> return null
        }
        val tabRecords = if (variant == ChromeStageVariant.LIBRARY_EMPTY) {
            emptyList()
        } else {
            var t: List<RowRecord> = emptyList()
            g.tabRow(tabFor(variant), recorderOut = { t = it.records })
            t
        }
        return VariantRecords(tabRecords, requireNotNull(content))
    }

    /**
     * `Column(verticalArrangement = spacedBy(16))` 탭 밴드-콘텐츠 사이 패딩 —
     * `DesignPreviewGeometryEngineGenerator.PANEL_PADDING_DP`(16.0) 리터럴 손전사(R6).
     */
    private val PANEL_PADDING_DP = 16.0

    /** [slot] 이 [fs] 에서 차지하는 높이(dp) — [ChromeFontScaleLineCounts] + [DesignPreviewProfile.spToPx] 독립 재계산(참조 object 의 동명 private 함수와 동일 SSoT 를 그대로 소비할 뿐 재유도가 아니다). */
    private fun textSlotHeightDp(slot: RowTextSlot, fs: Double): Double {
        val lineCount = slot.lcRef?.let { lcRef ->
            ChromeFontScaleLineCounts.table.getValue(lcRef).getValue(fs.toFontScaleToken()).lineCount
        } ?: 1
        val sp = DesignPreviewGeometryReference.ROLE_LINE_HEIGHT_SP.getValue(slot.role)
        return lineCount * DesignPreviewProfile.spToPx(sp, fs, DesignPreviewDisplayProfile(160))
    }

    @Test
    fun `EN-1 compute 산출이 45조합 x 전 섹션 항목에서 Kotlin 참조 기하와 double 동등이다`() {
        var comparedRows = 0
        var comparedBands = 0

        RhinoGeometryEngineBridge.withEngine { bridge ->
            val sections = bridge.sections
            assertWithMessage("GEO.sections 개수가 60(밀도5 x 변형12) 이 아니다").that(sections).hasSize(60)

            for (fs in DesignPreviewProfile.FONT_SCALES) {
                val fsToken = fs.toFontScaleToken()
                val computed = bridge.compute(fsToken)

                for (densityIndex in DesignPreviewProfile.DISPLAY_PROFILES.indices) {
                    val profile = DesignPreviewProfile.DISPLAY_PROFILES[densityIndex]
                    val s = profile.scalePxPerDp

                    for ((variantIndex, variant) in ChromeStageVariant.entries.withIndex()) {
                        val records = recordsFor(profile, variant) ?: continue
                        val sectionIndex = densityIndex * ChromeStageVariant.entries.size + variantIndex
                        val where = "fs=$fs(token=$fsToken) ds=${profile.densityDpi} variant=$variant"

                        val jsSection = sections[sectionIndex]
                        val jsComputed = requireNotNull(computed[sectionIndex]) {
                            "섹션 $sectionIndex($where) compute 결과가 null 이다"
                        }

                        if (variant == ChromeStageVariant.LIBRARY_EMPTY) {
                            assertWithMessage("$where — 섹션 모드가 centeredBlock 이 아니다")
                                .that(jsSection.mode).isEqualTo("centeredBlock")
                            val centerY = profile.logicalHeightDp / 2.0
                            var y = DesignPreviewGeometryReference.centeredBlockTopDp(centerY, records.contentRecords, fs)
                            assertWithMessage("$where — 행 개수 불일치")
                                .that(jsComputed.rows).hasSize(records.contentRecords.size)
                            records.contentRecords.forEachIndexed { rowIndex, row ->
                                val h = DesignPreviewGeometryReference.rowHeightDp(row, fs)
                                val entry = jsComputed.rows[rowIndex]
                                assertWithMessage("$where 행 $rowIndex(${row.kind}) top 불일치")
                                    .that(entry.top).isEqualTo(y * s)
                                assertWithMessage("$where 행 $rowIndex(${row.kind}) height 불일치")
                                    .that(entry.height).isEqualTo(h * s)
                                y += h + row.gapAfterDp
                                comparedRows++
                            }
                        } else {
                            assertWithMessage("$where — 섹션 모드가 toolbarPanel 이 아니다")
                                .that(jsSection.mode).isEqualTo("toolbarPanel")

                            val refBandDp = DesignPreviewGeometryReference.maxRowHeightDp(records.tabRecords, fs)
                            assertWithMessage("$where — 탭 밴드 높이 불일치")
                                .that(requireNotNull(jsComputed.bandH)).isEqualTo(refBandDp * s)
                            comparedBands++

                            assertWithMessage("$where — 행 개수 불일치")
                                .that(jsComputed.rows).hasSize(records.contentRecords.size)

                            // 밴드가 fs 성장(RT-1 wrap onset)에 따라 자라면 콘텐츠 진입 y 도 함께
                            // 자란다 — `computeToolbarSection` 의 `y = bandH + section.pad` 와
                            // 동일 산식(고정 64dp 는 fs=1.0 전제에서만 성립하는 특수 값이다).
                            var y = refBandDp + PANEL_PADDING_DP
                            records.contentRecords.forEachIndexed { rowIndex, row ->
                                val rh = DesignPreviewGeometryReference.rowHeightDp(row, fs)
                                val top = y
                                val entry = jsComputed.rows[rowIndex]
                                assertWithMessage("$where 행 $rowIndex(${row.kind}) top 불일치")
                                    .that(entry.top).isEqualTo(top * s)
                                assertWithMessage("$where 행 $rowIndex(${row.kind}) height 불일치")
                                    .that(entry.height).isEqualTo(rh * s)

                                if (row.kind == "switchRow") {
                                    val titleH = textSlotHeightDp(row.texts[0], fs)
                                    val subH = textSlotHeightDp(row.texts[1], fs)
                                    val textTop = top + (rh - (titleH + subH)) / 2.0
                                    assertWithMessage("$where 행 $rowIndex switchRow titleTop 불일치")
                                        .that(requireNotNull(entry.titleTop)).isEqualTo(textTop * s)
                                    assertWithMessage("$where 행 $rowIndex switchRow titleH 불일치")
                                        .that(requireNotNull(entry.titleH)).isEqualTo(titleH * s)
                                    assertWithMessage("$where 행 $rowIndex switchRow subTop 불일치")
                                        .that(requireNotNull(entry.subTop)).isEqualTo((textTop + titleH) * s)
                                    assertWithMessage("$where 행 $rowIndex switchRow subH 불일치")
                                        .that(requireNotNull(entry.subH)).isEqualTo(subH * s)
                                }

                                y += rh + row.gapAfterDp
                                comparedRows++
                            }
                        }
                    }
                }
            }
        }

        assertWithMessage("검사된 행 수가 0 이다 — 스코프가 비어 vacuous-pass 위험")
            .that(comparedRows).isGreaterThan(0)
        assertWithMessage("검사된 탭 밴드 수가 0 이다 — 스코프가 비어 vacuous-pass 위험")
            .that(comparedBands).isGreaterThan(0)
    }
}
