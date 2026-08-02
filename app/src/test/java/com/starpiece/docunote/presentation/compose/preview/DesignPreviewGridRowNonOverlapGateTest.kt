package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * 격자 행 무겹침 축 — 커밋 `geometry-engine` 이 산출하는 격자 셀([JsElement.gr] > 0 을 보유한
 * 행)의 가시 박스가 45조합(fs 9 x 밀도 5) 전수에서 **인접 DOM 행끼리 겹치지 않는지**를 판정한다.
 *
 * # 오라클 — 산식 재유도가 아니라 독립 기하 조건, 그러나 실 검출력은 "우주 붕괴 감시" 한정
 *
 * 기대값을 참조 산식으로 다시 계산하지 않는다. 엔진이 낸 `(top, height)` 만 읽고
 * "DOM 행 k 의 하단 ≤ DOM 행 k+1 의 상단" 이라는 좌표 조건을 [rowPairOverlaps] 로 직접
 * 확인한다. 다만 이 조건이 **실제로 겹침을 검출하는 힘**은 정직하게 한정적이다 — 격자 셀
 * 오프셋 산식(`gridOff = gr × (rowHeight + gap)`)은 `gr`(격자 행 서수) 이 커질수록 오프셋이
 * 항상 양(+)만큼 늘어나는 구조라, 그 산식이 낸 좌표를 그 산식 자신에 다시 대는 이 대조는
 * **`gr` 이 실제로 증가 배열되어 있기만 하면 구조적으로 항상 통과하는 항진(tautology)** 에
 * 가깝다 — 어떤 오프셋 값을 쓰든 겹치면 RED 라는 문구는 "그 좌표가 실제로 온다면"의 전제를
 * 생략한 과대 진술이었다. 이 축이 실제로 검출하는 것은 **격자 셀 census 가 45조합·135행·135쌍
 * 전수를 그대로 순회하는지의 붕괴 감시**(`checkedGridRows`/`checkedAdjacentPairs` 등호 pin)다
 * — 순회 자체가 축소되면(예: 격자 행이 무음으로 스킵) 그 결손을 이 축이 fail-loud 로 잡는다.
 * 진짜 겹침 참양성(고 fontScale 에서 오프셋이 fs=1.0 스냅샷으로 고정된 채 셀 높이만 자라
 * 아래 행이 위 행을 파고드는 결함)은 fs=1.0 앵커 게이트(EN-4)·참조-엔진 이식 동등 게이트(EN-1)
 * 양쪽을 통과해 무음으로 남을 수 있었던 사각을 겨냥해 신설됐고, 자기검증(아래)이 그 형태의
 * 좌표를 실제로 판정 본체에 흘려 RED 가 나는지 실증한다 — 다만 이 신설 축 자신도 **3급
 * transport 추가**(엔진 산출을 엔진 자신의 기하 조건으로 재확인)이지, 겹침 참양성의 독립
 * 증명(1급)을 대체하지 않는다. Parity 게이트의 요소 top 대조 축([DesignPreviewGeometryEngineParityGateTest])
 * 신설도 마찬가지로 3급 transport 추가일 뿐 이 겹침 참양성 공백을 메우지 않는다.
 *
 * 같은 DOM 행에 속한 셀(가로 형제)은 top 을 공유하므로 겹침 판정 대상이 아니다 — 판정은
 * [JsElement.gr] 이 다른 요소 사이에서만 수행한다.
 */
class DesignPreviewGridRowNonOverlapGateTest {

    /**
     * 인접 DOM 행 쌍이 겹치는지의 판정 본체 — 위 행 하단([upperBottomDp])이 아래 행
     * 상단([lowerTopDp])을 넘어서면(즉 아래 행 상단이 위 행 하단보다 작으면) 겹침이다. 실
     * 판정(census 순회)과 자기검증(mutation, 아래)이 이 함수 하나를 공유한다(손유도 부등식
     * 중복 금지).
     */
    private fun rowPairOverlaps(upperBottomDp: Double, lowerTopDp: Double): Boolean =
        lowerTopDp < upperBottomDp

    @Test
    fun `격자 셀은 45조합 전수에서 인접 DOM 행끼리 겹치지 않는다`() {
        RhinoGeometryEngineBridge.withEngine { bridge ->
            val sections = bridge.sections
            var checkedGridRows = 0
            var checkedAdjacentPairs = 0

            for (fs in DesignPreviewProfile.FONT_SCALES) {
                val fsToken = fs.toFontScaleToken()
                val computed = bridge.compute(fsToken)
                for (sectionIndex in sections.indices) {
                    val section = sections[sectionIndex]
                    val rows = section.rows ?: continue
                    val computedSection = computed[sectionIndex] ?: continue

                    rows.forEachIndexed { rowIndex, row ->
                        if (row.els.none { it.gr > 0 }) return@forEachIndexed
                        val computedRow = computedSection.rows[rowIndex]
                        val topByOrdinal = computedRow.els.associateBy({ it.o }, { it })

                        // DOM 행 인덱스별 (top, bottom) — 같은 행 셀은 top 이 같아야 하고,
                        // 그 등호 자체도 함께 확인한다(행 내부 오프셋 오염 검출).
                        val byGridRow = sortedMapOf<Int, MutableList<JsComputedElement>>()
                        for (el in row.els) {
                            val computedEl = topByOrdinal[el.o]
                                ?: error("격자 행 요소 서수 ${el.o} 의 compute 산출이 없다")
                            byGridRow.getOrPut(el.gr) { mutableListOf() } += computedEl
                        }
                        val where = "fs=$fsToken 섹션=$sectionIndex 행=$rowIndex(${row.k})"
                        assertWithMessage("$where — 격자 DOM 행이 1개뿐이라 겹침 판정이 성립하지 않는다")
                            .that(byGridRow.size).isAtLeast(2)

                        val bounds = byGridRow.map { (gridRow, els) ->
                            val tops = els.map { it.top }.distinct()
                            assertWithMessage("$where DOM 행 $gridRow — 같은 행 셀의 top 이 갈렸다: $tops")
                                .that(tops).hasSize(1)
                            val heights = els.map {
                                requireNotNull(it.height) { "$where DOM 행 $gridRow — 격자 셀 height 가 null 이다" }
                            }.distinct()
                            assertWithMessage("$where DOM 행 $gridRow — 같은 행 셀의 height 가 갈렸다: $heights")
                                .that(heights).hasSize(1)
                            Triple(gridRow, tops.single(), tops.single() + heights.single())
                        }
                        checkedGridRows++

                        bounds.zipWithNext { (upperIndex, _, upperBottom), (lowerIndex, lowerTop, _) ->
                            assertWithMessage(
                                "$where — DOM 행 $upperIndex 하단($upperBottom)이 DOM 행 $lowerIndex 상단($lowerTop)을 파고든다" +
                                    "(격자 셀 오프셋이 셀 높이 성장을 추종하지 않는다)"
                            ).that(rowPairOverlaps(upperBottomDp = upperBottom, lowerTopDp = lowerTop)).isFalse()
                            checkedAdjacentPairs++
                        }
                    }
                }
            }

            // 격자 행은 INSERT 계열 3변형 x 밀도 5 = 15섹션에 각 1행, fs 9토큰 전수 순회 =
            // 135행. 각 행의 인접 DOM 행 쌍은 1건(fs=1.0 고정 DOM 2행)이라 쌍도 135건이다.
            assertWithMessage("격자 행 순회 표면이 기대와 다르다(census 수집 붕괴 또는 우주 축소)")
                .that(checkedGridRows).isEqualTo(135)
            assertWithMessage("인접 DOM 행 쌍 판정 수가 기대와 다르다")
                .that(checkedAdjacentPairs).isEqualTo(135)
        }
    }

    @Test
    fun `자기검증 RED — 격자 오프셋을 fs=1_0 스냅샷으로 고정하면 고 fontScale 에서 겹침이 검출된다`() {
        // 실 판정과 같은 판정 본체(rowPairOverlaps)를, 오프셋만 fs=1.0 스냅샷(62dp)으로 고정한
        // 산출에 적용한다(방침④ — 손유도 부등식이 아니라 판정 본체 공유형) — 셀 높이는 커밋 GEO
        // typescale 에서 그대로 읽어 실 성장 곡선을 쓴다.
        val engineBlock = GeometryEngineBlockExtractor.extractEngineBlock()
        val typescale = GeoTypescaleParser.parse(engineBlock)
        val labelSmall = requireNotNull(typescale["label-small"]) { "GEO.typescale 에 label-small 이 없다" }
        val cellFloorDp = 54.0
        val vPadDp = 38.0
        val frozenOffsetDp = 62.0

        val overlapping = DesignPreviewProfile.FONT_SCALES.indices.filter { i ->
            val cellHeight = maxOf(cellFloorDp, labelSmall[i] + vPadDp)
            rowPairOverlaps(upperBottomDp = cellHeight, lowerTopDp = frozenOffsetDp)
        }
        assertWithMessage("오프셋 고정 모델에서 겹침이 하나도 산출되지 않으면 이 자기검증이 무의미하다")
            .that(overlapping).isNotEmpty()
    }
}
