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
 * 누적 순서(초기 y → 행별 좌→우 결합 `(y + h(fs)) + gap`, `Cursor.advanceY`·`chainBottomDp` 와
 * 동일 결합 계약)는 `geometry-engine` 블록의 `computeToolbarSection`/`computeCenteredBlock` 과
 * 같으며 이 테스트가 그대로 재현해 IEEE754 상 동일 산출을 보장한다(누적 loop 자체는 참조
 * object 밖 — 이 테스트의 재현 산술이다).
 *
 * # 오라클 지위 — engine-parity 렌즈, truth 아님
 *
 * 이 GREEN 은 **이식 동등성**(JS 엔진 ≡ Kotlin 참조)만 보증한다 — truth 로 승격하지 않는다.
 * 입력 lineCounts 는 `tabs.insert`/`tabs.layout` 실기기 관측 2행을 제외하면 전부 DEVICE
 * 잠정값(1)이라, 이 대조의 GREEN 은 fs≠1.0 기하의 실기기 정확성이 아니라 두 구현이 같은
 * 데이터에서 같은 산출을 낸다는 사실만 말한다(기하 진실 anchor 는 실기기 캡처다). 이 게이트의
 * "엔진 부재→존재" RED 역시 행동-RED(EN-3/EN-3w 의 세로 용량 위반 실관측)의 대체물이 아니다.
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

    /**
     * 실 `TabRow` 하단 구분선 두께(F-1) —
     * `DesignPreviewChromeMockupGenerator.TAB_ROW_DIVIDER_HEIGHT_DP`(1.0) 리터럴 손전사(R6).
     */
    private val TAB_ROW_DIVIDER_HEIGHT_DP = 1.0

    /**
     * 탭 밴드와 콘텐츠 영역은 서로 다른 [RowRecorder] 인스턴스라 서수가 각자 0부터 시작한다 —
     * 실 DOM 은 탭 4개(탭당 1 요소)가 콘텐츠보다 먼저 emit 되므로, GEO `els[].o` 는 콘텐츠 행의
     * [RowElement.ordinal] 에 이 오프셋을 더한 값이다(엔진 생성기 `toolbarPanelSection` 의
     * `tabElementOffset` 과 동일 리터럴 손전사, R6).
     */
    private val CONTENT_ELEMENT_ORDINAL_OFFSET = 4

    /** [slot] 이 [fs]/[densityDpi] 에서 차지하는 높이(dp) — 참조 object 의 산식을 직접 소비한다(테스트 로컬 사본 없음). */
    private fun textSlotHeightDp(slot: RowTextSlot, fs: Double, densityDpi: Int): Double =
        DesignPreviewGeometryReference.textSlotHeightDp(slot, fs, densityDpi)

    @Test
    fun `EN-1 compute 산출이 45조합 x 전 섹션 항목에서 Kotlin 참조 기하와 double 동등이다`() {
        var comparedRows = 0
        var comparedBands = 0
        var comparedKidsElements = 0
        var comparedKidsCells = 0
        var independentKidsAnchorChecked = false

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
                            val centerY = DesignPreviewGeometryReference.centerY(profile.densityDpi, profile.logicalHeightDp)
                            var y = DesignPreviewGeometryReference.centeredBlockTopDp(
                                centerY,
                                records.contentRecords,
                                fs,
                                profile.densityDpi
                            )
                            assertWithMessage("$where — 행 개수 불일치")
                                .that(jsComputed.rows).hasSize(records.contentRecords.size)
                            records.contentRecords.forEachIndexed { rowIndex, row ->
                                val h = DesignPreviewGeometryReference.rowHeightDp(row, fs, profile.densityDpi)
                                val entry = jsComputed.rows[rowIndex]
                                assertWithMessage("$where 행 $rowIndex(${row.kind}) top 불일치")
                                    .that(entry.top).isEqualTo(y * s)
                                assertWithMessage("$where 행 $rowIndex(${row.kind}) height 불일치")
                                    .that(entry.height).isEqualTo(h * s)
                                // JS `y = y + h + row.gap;` 과 동일 좌→우 결합 순서(위 toolbarPanel
                                // 분기와 동일 사유).
                                y = y + h + row.gapAfterDp
                                comparedRows++
                            }
                        } else {
                            assertWithMessage("$where — 섹션 모드가 toolbarPanel 이 아니다")
                                .that(jsSection.mode).isEqualTo("toolbarPanel")

                            val refBandDp = DesignPreviewGeometryReference.tabBandHeightDp(records.tabRecords, fs)
                            assertWithMessage("$where — 탭 밴드 높이 불일치")
                                .that(requireNotNull(jsComputed.bandH)).isEqualTo(refBandDp * s)
                            comparedBands++

                            assertWithMessage("$where — 행 개수 불일치")
                                .that(jsComputed.rows).hasSize(records.contentRecords.size)

                            // 밴드가 fs 성장(RT-1 wrap onset)에 따라 자라면 콘텐츠 진입 y 도 함께
                            // 자란다 — `computeToolbarSection` 의
                            // `y = bandH + TAB_ROW_DIVIDER_HEIGHT_DP + section.pad` 와 동일
                            // 산식(F-1, 고정 64dp 는 fs=1.0 전제에서만 성립하는 특수 값이다).
                            var y = refBandDp + TAB_ROW_DIVIDER_HEIGHT_DP + PANEL_PADDING_DP
                            records.contentRecords.forEachIndexed { rowIndex, row ->
                                val rh = DesignPreviewGeometryReference.rowHeightDp(row, fs, profile.densityDpi)
                                val lh = DesignPreviewGeometryReference.rowLayoutHeightDp(row, fs, profile.densityDpi)
                                // centerOff — 레이아웃 슬롯(lh)이 가시 높이(rh)보다 큰 행
                                // (row.layoutFloorDp>0, F-2)에서만 0 이 아니다. row 수준
                                // entry.top 은 그 오프셋을 포함한다(엔진 `computeToolbarSection`
                                // 과 동일 계약 — EN-4/EN-6 의 addr 기반 실 DOM 박스 대조와
                                // 정합해야 한다).
                                val centerOff = (lh - rh) / 2.0
                                val top = y + centerOff
                                val entry = jsComputed.rows[rowIndex]
                                assertWithMessage("$where 행 $rowIndex(${row.kind}) top 불일치")
                                    .that(entry.top).isEqualTo(top * s)
                                assertWithMessage("$where 행 $rowIndex(${row.kind}) height 불일치")
                                    .that(entry.height).isEqualTo(rh * s)

                                if (row.kind == "switchRow") {
                                    val titleH = textSlotHeightDp(row.texts[0], fs, profile.densityDpi)
                                    val subH = textSlotHeightDp(row.texts[1], fs, profile.densityDpi)
                                    val textTop = top + (rh - (titleH + subH)) / 2.0
                                    assertWithMessage("$where 행 $rowIndex switchRow titleTop 불일치")
                                        .that(requireNotNull(entry.titleTop)).isEqualTo(textTop * s)
                                    assertWithMessage("$where 행 $rowIndex switchRow titleH 불일치")
                                        .that(requireNotNull(entry.titleH)).isEqualTo(titleH * s)
                                    assertWithMessage("$where 행 $rowIndex switchRow subTop 불일치")
                                        .that(requireNotNull(entry.subTop)).isEqualTo((textTop + titleH) * s)
                                    assertWithMessage("$where 행 $rowIndex switchRow subH 불일치")
                                        .that(requireNotNull(entry.subH)).isEqualTo(subH * s)
                                } else {
                                    // switchRow 전용 필드가 다른 kind 로 새어 나가지 않는지의
                                    // 대칭 확인 — switchRow 축만 편측으로 검사하면 엔진이
                                    // 비-switchRow 행에 title/sub 필드를 오기입해도(예: 이전
                                    // 행의 값이 잔류) 이 게이트가 알아채지 못한다.
                                    assertWithMessage("$where 행 $rowIndex(${row.kind}) titleTop 이 null 이 아니다(switchRow 전용 필드 누출)")
                                        .that(entry.titleTop).isNull()
                                    assertWithMessage("$where 행 $rowIndex(${row.kind}) titleH 가 null 이 아니다(switchRow 전용 필드 누출)")
                                        .that(entry.titleH).isNull()
                                    assertWithMessage("$where 행 $rowIndex(${row.kind}) subTop 이 null 이 아니다(switchRow 전용 필드 누출)")
                                        .that(entry.subTop).isNull()
                                    assertWithMessage("$where 행 $rowIndex(${row.kind}) subH 가 null 이 아니다(switchRow 전용 필드 누출)")
                                        .that(entry.subH).isNull()
                                }

                                // kids 축(D74=A) — segmented 컨테이너의 중첩 셀 산출(rh*s
                                // 균일 기입, NestedCellHeightMode.ROW 항등 사상)을 엔진과
                                // 대조한다. 오라클 지위: 양측이 rh 를 공유하는 항등 대조라
                                // 신규 검출력은 0 에 수렴한다 — 실검출(오사상·top 오염·복원
                                // 실패)은 EN-4(GEO↔DOM zip)/EN-8(왕복 witness) 이 담당한다.
                                //
                                // 루프 진입은 요소별 `nestedCells.isEmpty()` 가 아니라 `row.kind`
                                // 로 결속한다 — 순수 empty 판정만 쓰면 등록이 통째로 소실된
                                // segmented 행이 무음으로 스킵돼 아래 두 분기 중 어느 쪽도 그
                                // 소실을 직접 검출하지 못한다(총량 pin 이 최종 방어선이지만
                                // 이 지점에서는 vacuous). segmented 가 아닌 kind 에 nestedCells 가
                                // 실린 경우(등록 축 이탈)도 대칭으로 검출한다.
                                row.elements.forEachIndexed elLoop@{ elIdx, el ->
                                    if (row.kind != "segmented") {
                                        assertWithMessage(
                                            "$where 행 $rowIndex(${row.kind}) 요소[$elIdx] 가 nestedCells 를 " +
                                                "보유한다 — segmented 전용 축을 벗어난 등록"
                                        ).that(el.nestedCells).isEmpty()
                                        return@elLoop
                                    }
                                    assertWithMessage(
                                        "$where 행 $rowIndex(${row.kind}) 요소[$elIdx] 가 nestedCells 를 " +
                                            "보유하지 않는다 — 중첩 셀 등록 소실"
                                    ).that(el.nestedCells).isNotEmpty()

                                    val computedEl = entry.els[elIdx]
                                    val expectedKidHeight =
                                        DesignPreviewGeometryReference.nestedCellHeightDp(row, fs, profile.densityDpi) * s
                                    assertWithMessage("$where 행 $rowIndex(${row.kind}) el=$elIdx kids 개수 불일치")
                                        .that(computedEl.kids).hasSize(el.nestedCells.size)
                                    // GEO 입력 측 kids[].m(NestedCellHeightMode 압축 인코딩) —
                                    // compute() 산출([JsComputedNestedCell])은 ci/height 만
                                    // 노출해 m 을 소비하지 않으므로, 이 단언이 그 emit 정확성의
                                    // 유일한 확인 지점이다. 도메인 값역이 ROW
                                    // 단일이라 기대 인코딩("r")도 고정값이지만, GEO emit
                                    // 경로(`nestedModeTag`)가 그 상수를 실제로 정확히 내보내는지
                                    // 자체는 이 단언 없이는 아무 게이트도 확인하지 않았다.
                                    val jsKids = requireNotNull(jsSection.rows?.getOrNull(rowIndex)?.els?.getOrNull(elIdx)?.kids) {
                                        "$where 행 $rowIndex(${row.kind}) el=$elIdx — GEO 입력 측 els[].kids 를 찾지 못했다"
                                    }
                                    computedEl.kids.forEachIndexed { kIdx, kid ->
                                        assertWithMessage(
                                            "$where 행 $rowIndex(${row.kind}) el=$elIdx kid=$kIdx(ci=${kid.ci}) height 불일치"
                                        ).that(kid.height).isEqualTo(expectedKidHeight)
                                        val jsKid = jsKids.getOrNull(kIdx)
                                            ?: error("$where 행 $rowIndex(${row.kind}) el=$elIdx kid=$kIdx — GEO 입력 kids 서수가 없다")
                                        assertWithMessage(
                                            "$where 행 $rowIndex(${row.kind}) el=$elIdx kid=$kIdx(ci=${kid.ci}) " +
                                                "GEO 입력 mode tag(m)=\"${jsKid.m}\" 가 NestedCellHeightMode.ROW 인코딩(\"r\") 과 다르다"
                                        ).that(jsKid.m).isEqualTo("r")
                                        comparedKidsCells++
                                    }
                                    comparedKidsElements++

                                    // 독립 리터럴 앵커 — fs=1.0/240dpi(s=1.5)/DRAW_DEFAULT 펜
                                    // 타입 세그먼트의 커밋 인라인 height(labelLarge 자연
                                    // 라인박스 2줄(20.272+16.0=36.272)+vPad16=56.272dp 가
                                    // 40dp 클램프를 넘어서 상향, `segmented()` 가 직접 산출)
                                    // 를 산식이 아닌 손전사 리터럴(56.272×1.5=84.408)로 직접
                                    // 대조한다(항등 오라클의 자기지시 방지).
                                    if (fs == 1.0 && densityIndex == 0 && variant == ChromeStageVariant.DRAW_DEFAULT) {
                                        assertWithMessage(
                                            "$where 행 $rowIndex(${row.kind}) 독립 리터럴 앵커 — fs=1.0 240dpi 셀 height 가 84.408(56.272dp×1.5) 과 다르다"
                                        ).that(computedEl.kids.first().height).isEqualTo(84.408)
                                        independentKidsAnchorChecked = true
                                    }
                                }

                                // JS `y = y + chainAdvance + row.gap;` 과 동일 좌→우 결합 순서로
                                // 쓴다(`y += (X + Y)` 형 압축 대입은 X+Y 를 먼저 묶어 IEEE754
                                // 반올림 결과가 갈릴 수 있다 — 이식 동등성 double 항등 전제,
                                // Generator KDoc "동일 좌→우 결합 순서" 참고). shapeGridRow 는
                                // rowLayoutHeightDp(개별 셀 rh 기반) 대신
                                // rowChainAdvanceDp(그리드 census footprint)로 진행한다.
                                y = y + DesignPreviewGeometryReference.rowChainAdvanceDp(row, fs, profile.densityDpi) +
                                    row.gapAfterDp
                                comparedRows++
                            }
                        }
                    }
                }
            }
        }

        // 정확 총량 pin — 스코프 부분 붕괴(변형 누락·행 누락)도 GREEN 으로 남지 않게 한다.
        // 5310 = 전 비교 행(centeredBlock 3행 x 5밀도 + toolbarPanel 콘텐츠 행 전수 x 5밀도) x fs 9,
        // 405 = toolbarPanel 45섹션 x fs 9. `shapeGrid()` 가 그리드 전체를 단일 성장 행으로
        // 통합해(행별 별도 레코드 폐기 — F-4 세로 census 반영) INSERT×3 변형 × 5밀도 = 15
        // 섹션에서 각 1개씩 shapeGridRow 레코드가 사라져 콘텐츠 행 전수가 15 만큼 줄었다
        // (5355 → 5220 = 이전 값 − 15×9). `textFieldGrid()` 가 그리드 행당 단일 레코드에서
        // label 행 + field 행 2레코드로 분해되며, LAYOUT 사용자 정의 여백 변형(1개) × 2그리드
        // 행 × 5밀도 = 10 콘텐츠 행이 늘어 5220 → 5310(+10×9)이 됐다.
        assertWithMessage("검사된 행 수가 정확 총량 pin 과 다르다 — 스코프 붕괴 또는 행 구성 변화")
            .that(comparedRows).isEqualTo(5310)
        assertWithMessage("검사된 탭 밴드 수가 정확 총량 pin(45x9) 과 다르다")
            .that(comparedBands).isEqualTo(405)
        // kids 축 정확 총량 pin — 11행/34셀(census 실측) x 5밀도 x fs 9 = 495행/1530셀.
        assertWithMessage("kids 보유 요소 수가 정확 총량 pin(495) 과 다르다").that(comparedKidsElements).isEqualTo(495)
        assertWithMessage("검사된 kids 셀 수가 정확 총량 pin(1530) 과 다르다").that(comparedKidsCells).isEqualTo(1530)
        assertWithMessage("독립 리터럴 앵커가 실행되지 않았다 — 대상 조합(fs=1.0/240dpi/DRAW_DEFAULT) 이 유실됐다")
            .that(independentKidsAnchorChecked).isTrue()
    }

    /**
     * [expectedTopDp]([rowTopWithCenterOffDp] + `elementDyDp`)와 [actualTopPx]([scalePxPerDp]
     * 배율 적용 JS 엔진 산출)가 동등한지 판정하는 본체 — 실 판정(아래)과 위조 dy
     * 자기검증(아래)이 이 함수 하나를 공유한다.
     */
    private fun elementTopMatches(expectedTopDp: Double, actualTopPx: Double, scalePxPerDp: Double): Boolean =
        actualTopPx == expectedTopDp * scalePxPerDp

    /**
     * Parity 게이트의 요소 top 대조 축. [DesignPreviewGeometryReference.elementDyDp] 가
     * 처음으로 실 소비 축을 얻는다(이전까지는 엔진 생성기 주석 하나("이식 동등성 대조
     * 대상")에만 그 지위가 적혀 있었을 뿐 어떤 테스트도 실제로 소비하지 않았다).
     *
     * # 계급 — fs≠1.0 은 3급 transport 한정
     *
     * 이 축은 Kotlin 참조([DesignPreviewGeometryReference.elementDyDp])와 JS 엔진
     * (`computedEl.top`)을 대조한다 — 두 생산자가 위 EN-1 텍스트 top 축과 동일한 종류의
     * **이식 동등성**만 증명한다.
     * 양쪽이 같은 오류를 공유하면(예: [DesignPreviewGeometryReference.elementDyDp] 자체가 실기기와 다른 오프셋을 산출해도
     * 엔진 이식이 그 오식을 충실히 복제했다면) 이 축은 GREEN 이다 — 모델이 실기기와 맞는지는
     * 1급 실측 축의 몫이다.
     *
     * fs=1.0 요소 top 은 이 축이 재유도하지 않는다(스코프 밖) —
     * [DesignPreviewGeometryEngineElementZipGateTest] 가 이미 **2급 앵커**로(대조 좌변은 커밋
     * DOM 인라인 top 리터럴 — 생산자는 Kotlin `Cursor` 진행인 생성기, 대조 우변은
     * `compute(100)` — 생산자는 JS 이식 구현, 서로 다른 두 생산자라 참조 모델을 경유하지
     * 않는다) 전 45섹션·전 등록 요소의 fs=1.0 top 을 이미 봉인했다 — 이 축을 fs=1.0 에서
     * 재현하면 같은 계약의 emit-emit 이중화(replica)로 퇴화한다. `EN-4 zip` 을 fs 전건으로
     * 확장하는 대신(대규모 pin 비용), 3급 축(이 테스트)과 2급 앵커(EN-4 zip, fs=1.0 한정)의
     * 조합으로 사각을 닫는다.
     *
     * # 스코프 — 대표 스테이지 하나 x fs 9토큰
     *
     * INSERT_DEFAULT@280dpi 하나로 한정한다(비용 대비) — 이 변형은 swatchRow/slider/valueRow/
     * segmented/outlinedButton(일반 `dyDp` 오프셋)과 shapeGridRow([RowElement.gridRowIndex] > 0
     * 인 격자 셀, 격자 오프셋 분기)를 모두 보유해, 한 스테이지 안에서
     * [DesignPreviewGeometryReference.elementDyDp] 의 두 분기(일반/격자)를 함께 대조한다.
     */
    @Test
    fun `EN-1 요소 top 대조 — 대표 스테이지에서 fs 9토큰 전건이 Kotlin 참조 elementDyDp 와 double 동등이다(fs neq 1_0, 3급 transport)`() {
        var comparedElements = 0
        val profile = DesignPreviewProfile.BASE
        val s = profile.scalePxPerDp
        val variant = ChromeStageVariant.INSERT_DEFAULT
        val records = requireNotNull(recordsFor(profile, variant))
        val densityIndex = DesignPreviewProfile.DISPLAY_PROFILES.indexOf(profile)
        val variantIndex = ChromeStageVariant.entries.indexOf(variant)
        val sectionIndex = densityIndex * ChromeStageVariant.entries.size + variantIndex

        RhinoGeometryEngineBridge.withEngine { bridge ->
            for (fs in DesignPreviewProfile.FONT_SCALES) {
                if (fs == 1.0) continue // fs=1.0 anchor 는 EN-4 zip(2급) 의 스코프 — 여기서 재현하지 않는다
                val fsToken = fs.toFontScaleToken()
                val computed = bridge.compute(fsToken)
                val jsComputed = requireNotNull(computed[sectionIndex]) { "섹션 $sectionIndex compute($fsToken) 결과가 null 이다" }

                val refBandDp = DesignPreviewGeometryReference.tabBandHeightDp(records.tabRecords, fs)
                var y = refBandDp + TAB_ROW_DIVIDER_HEIGHT_DP + PANEL_PADDING_DP
                records.contentRecords.forEachIndexed { rowIndex, row ->
                    val rh = DesignPreviewGeometryReference.rowHeightDp(row, fs, profile.densityDpi)
                    val lh = DesignPreviewGeometryReference.rowLayoutHeightDp(row, fs, profile.densityDpi)
                    val centerOff = (lh - rh) / 2.0
                    val top = y + centerOff
                    val entry = jsComputed.rows[rowIndex]
                    val where = "fs=$fs variant=$variant 행=$rowIndex(${row.kind})"

                    if (row.kind != "switchRow") {
                        val computedByOrdinal = entry.els.associateBy { it.o }
                        row.elements.forEach { el ->
                            if (el.heightMode is ElementHeightMode.SwitchRowSpecial) return@forEach
                            val computedEl = requireNotNull(computedByOrdinal[el.ordinal + CONTENT_ELEMENT_ORDINAL_OFFSET]) {
                                "$where el=${el.ordinal} — compute($fsToken) els 산출에 이 서수가 없다"
                            }
                            val expectedTopDp =
                                top + DesignPreviewGeometryReference.elementDyDp(row, el, fs, profile.densityDpi)
                            assertWithMessage("$where el=${el.ordinal} top 불일치(elementDyDp 3급 transport)")
                                .that(elementTopMatches(expectedTopDp, computedEl.top, s)).isTrue()
                            comparedElements++
                        }
                    }
                    y = y + DesignPreviewGeometryReference.rowChainAdvanceDp(row, fs, profile.densityDpi) + row.gapAfterDp
                }
            }
        }

        // 정확 총량 pin — INSERT_DEFAULT 콘텐츠 행 요소 수 x fs 8(9 - fs=1.0 제외).
        assertWithMessage("검사된 요소 수가 정확 총량 pin 과 다르다 — 대표 스테이지 축소 또는 요소 등록 붕괴")
            .that(comparedElements).isEqualTo(EXPECTED_ELEMENT_TOP_COMPARISONS)
    }

    /**
     * 검출력 실증 — [elementDyDp] 산출값에 실경로 위조(+1.0dp)를 주입해도
     * [elementTopMatches] 가 그 불일치를 실제로 잡는지 확인한다(판정 본체 공유형,
     * `DesignPreviewApproximationBudgetGateTest` 의 `evaluateCombo(…, ::legacy…)` 와 동형).
     */
    @Test
    fun `자기검증 RED — 요소 dy 를 위조하면 elementTopMatches 가 검출한다`() {
        val profile = DesignPreviewProfile.BASE
        val s = profile.scalePxPerDp
        val variant = ChromeStageVariant.INSERT_DEFAULT
        val fs = 1.3
        val records = requireNotNull(recordsFor(profile, variant))
        val densityIndex = DesignPreviewProfile.DISPLAY_PROFILES.indexOf(profile)
        val variantIndex = ChromeStageVariant.entries.indexOf(variant)
        val sectionIndex = densityIndex * ChromeStageVariant.entries.size + variantIndex

        RhinoGeometryEngineBridge.withEngine { bridge ->
            val computed = bridge.compute(fs.toFontScaleToken())
            val jsComputed = requireNotNull(computed[sectionIndex])

            val refBandDp = DesignPreviewGeometryReference.tabBandHeightDp(records.tabRecords, fs)
            var y = refBandDp + TAB_ROW_DIVIDER_HEIGHT_DP + PANEL_PADDING_DP
            var forgedMismatchFound = false
            var genuineMatchFound = false
            records.contentRecords.forEachIndexed { rowIndex, row ->
                val rh = DesignPreviewGeometryReference.rowHeightDp(row, fs, profile.densityDpi)
                val lh = DesignPreviewGeometryReference.rowLayoutHeightDp(row, fs, profile.densityDpi)
                val top = y + (lh - rh) / 2.0
                val entry = jsComputed.rows[rowIndex]
                if (row.kind != "switchRow") {
                    val computedByOrdinal = entry.els.associateBy { it.o }
                    row.elements.forEach { el ->
                        if (el.heightMode is ElementHeightMode.SwitchRowSpecial) return@forEach
                        val computedEl = requireNotNull(computedByOrdinal[el.ordinal + CONTENT_ELEMENT_ORDINAL_OFFSET])
                        val genuineTopDp = top + DesignPreviewGeometryReference.elementDyDp(row, el, fs, profile.densityDpi)
                        if (elementTopMatches(genuineTopDp, computedEl.top, s)) genuineMatchFound = true
                        val forgedTopDp = genuineTopDp + 1.0
                        if (!elementTopMatches(forgedTopDp, computedEl.top, s)) forgedMismatchFound = true
                    }
                }
                y = y + DesignPreviewGeometryReference.rowChainAdvanceDp(row, fs, profile.densityDpi) + row.gapAfterDp
            }
            assertWithMessage("정상 dy 대조가 하나도 참이 아니다 — 이 자기검증의 실 판정 축 자체가 무력하다")
                .that(genuineMatchFound).isTrue()
            assertWithMessage("위조 dy(+1.0dp) 가 elementTopMatches 에서 구별되지 않는다 — 자기검증 무력")
                .that(forgedMismatchFound).isTrue()
        }
    }

    private companion object {
        /** INSERT_DEFAULT@280dpi 콘텐츠 행 등록 요소 수 x fs 8토큰(9 − fs=1.0 제외) — census 실측. */
        const val EXPECTED_ELEMENT_TOP_COMPARISONS = 304
    }
}
