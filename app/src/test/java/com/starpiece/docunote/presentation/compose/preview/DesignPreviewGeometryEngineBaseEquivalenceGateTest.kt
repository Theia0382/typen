package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * EN-6(fs=1.0 전 표면 등가) — `compute(100)`(raw compute, 복원-캐시 경유가 API 상 존재하지
 * 않는 순수 함수) 출력을 formatPx(2자리 HALF_UP·`Locale.ROOT`) 로 양자화한 뒤, 커밋본을
 * [PreviewHtmlBoxParser] 로 파싱한 인라인 px 리터럴과 **문자열 동등**으로 대조한다 — 대조
 * 스코프는 **주소 보유 요소**(탭 밴드·switchRow 제목/설명·`cls` 를 실은 성장 행·centeredBlock
 * 3행)다. `cls` 가 없는 비성장 행은 compute 가 top/height 를 산출하더라도 이 zip 의 대조
 * 대상이 아니다 — 다만 cursor 순차 전파 구조상 중간 행의 누적 오차는 다음 주소 행의 top 에서
 * 드러나고, 마지막 주소 행 뒤 미대조 구간의 잔여 오차는 chainBottom 계열 게이트(DS5b)와
 * 브라우저 재열람이 담당한다. 122섹션(전 스테이지, `DesignPreviewDensitySetGateTest` DS1 122
 * pin 과 동일 총량) 전수를 순회한다.
 *
 * **양자화 이유**: 커밋 인라인 리터럴 자체가 `formatPx` 2자리 반올림 값이라(`DesignPreviewFormat.kt:13`,
 * `DesignPreviewChromeMockupGenerator.kt:1764`), switchRow textTop 처럼 `/2` 나눗셈이 낀 산식은
 * fs=1.0 에서도 2자리를 초과하는 소수(예: 280dpi 반정수 dp × 1.75 → `x.875`)를 낼 수 있어
 * full-precision tolerance-0 대조는 반올림 artifact **false-RED** 를 낸다. 양자화는
 * tolerance 완화가 아니라 emit 포맷의 정확한 재현이다 — `compute()` 경로 자체는 여전히 raw
 * full-precision 산술이고(R19, 복원-캐시 배제), 비교 직전에만 두 값을 같은 표시 정밀도로
 * 맞춘다.
 *
 * `DesignPreviewGeometryEngineManifestGateTest`(EN-4) 와 스코프가 겹친다 — 의도된 상호
 * 보강이다: EN-4 는 addressed toolbarPanel 행의 주소 구조 정합에 집중하고, 이 클래스는 탭
 * 밴드·centeredBlock 을 더해 엔진이 값을 산출하는 주소 보유 표면 전체를 커버한다.
 */
class DesignPreviewGeometryEngineBaseEquivalenceGateTest {

    @Test
    fun `EN-6 파싱된 전 스테이지 섹션 수가 122 로 DS1 과 동일하다`() {
        val html = GeometryEngineBlockExtractor.committedHtml()
        val stages = PreviewHtmlBoxParser.parse(html)
        assertWithMessage("파싱된 전체 stage 섹션 수가 122(DS1 SSoT) 가 아니다").that(stages).hasSize(122)
    }

    @Test
    fun `EN-6 compute(100) 이 엔진 스코프 전 요소에서 커밋 fs=1_0 인라인 값과 formatPx 양자화 동등이다`() {
        val html = GeometryEngineBlockExtractor.committedHtml()
        val stages = PreviewHtmlBoxParser.parse(html)
        val chromeStages = stages.filter { it.isChrome }
        assertWithMessage("chrome stage 수가 120(밀도5 x 변형12 x Light/Dark2) 이 아니다")
            .that(chromeStages).hasSize(120)

        RhinoGeometryEngineBridge.withEngine { bridge ->
            val sections = bridge.sections
            val computed = bridge.compute(100)
            var checkedElements = 0
            var checkedStaticStages = 0

            for (s in chromeStages.indices) {
                val sectionIndex = s / 2
                val section = sections[sectionIndex]
                val stage = chromeStages[s]

                if (section.mode == "static") {
                    assertWithMessage("stage=$s 정적 스코프인데 compute 결과가 null 이 아니다")
                        .that(computed[sectionIndex]).isNull()
                    checkedStaticStages++
                    continue
                }

                val computedSection = requireNotNull(computed[sectionIndex])

                if (section.mode == "toolbarPanel") {
                    val toolbarBox = stage.rootBoxes.first { "chrome-toolbar" in it.classes }
                    val descendants = toolbarBox.flatten()
                    fun nthByClass(cls: String, idx: Int) = descendants.filter { cls in it.classes }[idx]

                    val tabBoxes = descendants.filter { "chrome-tab" in it.classes }
                    val expectedBand = requireNotNull(computedSection.bandH).formatPx()
                    for (tabBox in tabBoxes) {
                        assertWithMessage("stage=$s 탭 밴드 height 불일치")
                            .that(requireNotNull(tabBox.geometry.height).formatPx()).isEqualTo(expectedBand)
                        checkedElements++
                    }

                    requireNotNull(section.rows).forEachIndexed { rowIndex, row ->
                        val entry = computedSection.rows[rowIndex]
                        val where = "stage=$s row=$rowIndex(${row.k})"
                        if (row.k == "switchRow") {
                            val titleBox = nthByClass("chrome-value", row.idx)
                            val subBox = nthByClass("chrome-sublabel", row.subIdx)
                            assertWithMessage("$where switchRow title top")
                                .that(requireNotNull(titleBox.geometry.top).formatPx())
                                .isEqualTo(requireNotNull(entry.titleTop).formatPx())
                            assertWithMessage("$where switchRow title height")
                                .that(requireNotNull(titleBox.geometry.height).formatPx())
                                .isEqualTo(requireNotNull(entry.titleH).formatPx())
                            assertWithMessage("$where switchRow subtitle top")
                                .that(requireNotNull(subBox.geometry.top).formatPx())
                                .isEqualTo(requireNotNull(entry.subTop).formatPx())
                            assertWithMessage("$where switchRow subtitle height")
                                .that(requireNotNull(subBox.geometry.height).formatPx())
                                .isEqualTo(requireNotNull(entry.subH).formatPx())
                            checkedElements += 2
                        } else if (row.cls != null) {
                            val box = nthByClass(row.cls, row.idx)
                            assertWithMessage("$where top")
                                .that(requireNotNull(box.geometry.top).formatPx())
                                .isEqualTo(entry.top.formatPx())
                            assertWithMessage("$where height")
                                .that(requireNotNull(box.geometry.height).formatPx())
                                .isEqualTo(entry.height.formatPx())
                            checkedElements++
                        }
                    }
                } else {
                    assertWithMessage("stage=$s 섹션 모드가 centeredBlock 이 아니다").that(section.mode).isEqualTo("centeredBlock")
                    val descendants = stage.flatten()
                    fun nthByClass(cls: String, idx: Int) = descendants.filter { cls in it.classes }[idx]

                    requireNotNull(section.rows).forEachIndexed { rowIndex, row ->
                        val entry = computedSection.rows[rowIndex]
                        requireNotNull(row.cls) { "stage=$s row=$rowIndex centeredBlock 행에 cls 가 없다" }
                        val box = nthByClass(row.cls, row.idx)
                        val where = "stage=$s row=$rowIndex(${row.k})"
                        assertWithMessage("$where top")
                            .that(requireNotNull(box.geometry.top).formatPx())
                            .isEqualTo(entry.top.formatPx())
                        assertWithMessage("$where height")
                            .that(requireNotNull(box.geometry.height).formatPx())
                            .isEqualTo(entry.height.formatPx())
                        checkedElements++
                    }
                }
            }

            assertWithMessage("검사된 요소 수가 정확 총량 pin(740) 과 다르다 — 스코프 붕괴 또는 주소 구성 변화")
                .that(checkedElements).isEqualTo(740)
            assertWithMessage("정적 스코프(LIBRARY/OVERLAYS) stage 수가 20(밀도5 x 변형2 x Light/Dark2) 이 아니다")
                .that(checkedStaticStages).isEqualTo(20)
        }
    }
}
