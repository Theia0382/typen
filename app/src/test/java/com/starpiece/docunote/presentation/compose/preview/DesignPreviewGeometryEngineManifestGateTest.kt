package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * EN-4(order-manifest 정렬) — GEO row/tab 항목이 보유한 `addr`(단일 요소 주소, switchRow 는
 * `titleAddr`+`subAddr`) 서수 주소화가 (1) 섹션 전체에서 전역 유일·문서 순서로 비감소하며
 * 모든 성장 행이 주소를 보유하고 (2) 그 섹션이 등록한 요소 총수([JsRow.n] 합)가 커밋 DOM
 * (fs=1.0) 의 실 `chrome-toolbar` 직속 자식 수와 정확히 같으며(positional order-manifest 의
 * zip 성립 전제) (3) 그 서수로 실 DOM 직속 자식을 색인하면 인라인 값이 `compute(100)`(base
 * fs) 해당 항목과 일치함을 검증한다.
 *
 * **positional order-manifest**: 주소는 `panelEl.children[addr]`(실 DOM 직속 자식 인덱스)로
 * 해석된다 — class+occurrence 카운터가 아니다. 중첩 div(segmented 형제 항목·shape-btn 아이콘
 * 등)는 이 서수 공간 밖이라(컨테이너-상대 좌표, 조상 이동에 자동 추종) 등록되지 않는다.
 * [PreviewHtmlBoxParser.Box.children] 은 "positioned 자식"(in-flow 래퍼 투과)이지만,
 * `chrome-toolbar` 의 실 DOM 직속 자식은 예외 없이 인라인 `left`/`top` 을 갖춰(Cursor 가
 * emit 하는 모든 div) 파서 트리에서도 투과가 일어나지 않는다 — 그래서 이 스코프에서
 * `Box.children` 은 실 DOM 직속 자식 목록과 정확히 같은 순서·개수를 이룬다.
 *
 * **`compute(100)` 은 formatPx(2자리 반올림) 로 양자화한 뒤 문자열로 대조한다** — 커밋 인라인
 * 리터럴 자체가 `formatPx` 반올림 값이라(`DesignPreviewFormat.kt:13`,
 * `DesignPreviewChromeMockupGenerator.kt:1764`), switchRow textTop 처럼 `/2` 나눗셈이 낀 산식은
 * fs=1.0 에서도 2자리를 초과하는 잔여 소수(예: 280dpi 반정수 dp × 1.75 → `x.875`)를 낼 수 있어
 * full-precision tolerance-0 대조는 반올림 artifact false-RED 를 낸다(EN-6 과 동일 근거).
 *
 * **`apply()` DOM 스텁 강화는 이 클래스의 axis 가 아니다** — 이 zip 은 `compute` 값 대조일
 * 뿐 `apply()` 의 기준점 복원 경로(cacheBox/restoreBox, fs 왕복 후 fsBase=100 복귀)는 커버하지
 * 않는다. 그 1차 게이트는 브라우저 재열람이다.
 */
class DesignPreviewGeometryEngineManifestGateTest {

    /** [section] 의 tabs+rows 를 문서 순서(탭 → 콘텐츠 행)로 순회하며 주소 서수 전수를 모은다. */
    private fun addressedOrdinals(section: JsSection): List<Int> {
        val ordinals = mutableListOf<Int>()
        section.tabs?.forEach { row -> if (row.addr >= 0) ordinals += row.addr }
        section.rows?.forEach { row ->
            if (row.k == "switchRow") {
                if (row.titleAddr >= 0) ordinals += row.titleAddr
                if (row.subAddr >= 0) ordinals += row.subAddr
            } else if (row.addr >= 0) {
                ordinals += row.addr
            }
        }
        return ordinals
    }

    @Test
    fun `EN-4 addr 서수가 toolbarPanel 섹션마다 전역 유일·문서 순서 비감소이고, addr 노출 성장 행은 주소를, 그 밖 성장 행은 등록만을 보유한다`() {
        RhinoGeometryEngineBridge.withEngine { bridge ->
            var checkedSections = 0
            for ((sectionIndex, section) in bridge.sections.withIndex()) {
                if (section.mode != "toolbarPanel") continue
                val ordinals = addressedOrdinals(section)
                assertWithMessage("섹션 $sectionIndex addr 서수에 중복이 있다: $ordinals")
                    .that(ordinals.distinct()).hasSize(ordinals.size)
                assertWithMessage("섹션 $sectionIndex addr 서수가 문서 순서로 비감소가 아니다: $ordinals")
                    .that(ordinals).isEqualTo(ordinals.sorted())

                for (row in requireNotNull(section.tabs)) {
                    assertWithMessage("섹션 $sectionIndex 탭 행이 주소를 보유하지 않는다")
                        .that(row.addr >= 0).isTrue()
                }
                // addr 노출 성장 행 ⇒ 주소 보유 불변식 — 주소 없는 addr-노출 대상 성장 행은
                // apply() 가 조용히 건너뛰어 브라우저에서 영영 재기입되지 않는데도 EN 스위트가
                // GREEN 으로 남는 false-green 표면이므로, 데이터 수준에서 봉쇄한다. addr 노출
                // 대상 밖 성장 행(R21 대응)은 "등록은 됐다"(n>=1, 요소 서수가 실제로 매겨졌다)
                // 만 확인한다 — GEO 가 그 kind 를 애초에 addr 로 노출하지 않으므로 addr 보유를
                // 요구하면 vacuous RED(positional order-manifest 서수 등록 모델 하에서는
                // 애초에 발생하지 않는 조건)가 된다.
                for (row in requireNotNull(section.rows)) {
                    if (!row.g) continue
                    if (row.k in DesignPreviewGeometryEngineGenerator.ADDRESSED_KINDS) {
                        val addressed = if (row.k == "switchRow") {
                            row.titleAddr >= 0 && row.subAddr >= 0
                        } else {
                            row.addr >= 0
                        }
                        assertWithMessage(
                            "섹션 $sectionIndex addr 노출 대상 성장 행(kind=${row.k}) 이 주소를 보유하지 않는다 — " +
                                "apply() 재기입 스코프 밖 성장 행은 브라우저 동결 false-green 경로다"
                        ).that(addressed).isTrue()
                    } else {
                        assertWithMessage(
                            "섹션 $sectionIndex addr 미노출 성장 행(kind=${row.k}) 이 요소를 하나도 등록하지 않았다 " +
                                "— 등록 누락은 apply 전 요소 전파의 전제 자체가 무너지는 결함이다(R21)"
                        ).that(row.n).isAtLeast(1)
                    }
                }
                checkedSections++
            }
            assertWithMessage("toolbarPanel 섹션 수가 정확 총량 pin(45) 과 다르다")
                .that(checkedSections).isEqualTo(45)
        }
    }

    /**
     * zip 성립 전제의 봉인 — 섹션이 등록한 요소 총수([JsRow.n] 합, 탭 밴드 포함)가 실 커밋 DOM
     * 의 `chrome-toolbar` 직속 자식 수와 정확히 같아야 한다. 등록 누락·과잉이 하나라도 있으면
     * 이후 서수가 가리키는 실 요소가 밀려 `addr` 서수의 브라우저 대리성이 깨진다 — 이 전역
     * 동등이 그 seam 을 닫는다(class+occurrence 시절의 "원시 발생 수 vs 파서 가시 박스 수"
     * 전역 동등 검사를 서수 모델로 치환한 것).
     */
    @Test
    fun `EN-4 섹션이 등록한 요소 총수가 실 DOM chrome-toolbar 직속 자식 총수와 전역 동등이다`() {
        val html = GeometryEngineBlockExtractor.committedHtml()
        val stages = PreviewHtmlBoxParser.parse(html).filter { it.isChrome }
        assertWithMessage("chrome stage 수가 120(밀도5 x 변형12 x Light/Dark2) 이 아니다")
            .that(stages).hasSize(120)

        RhinoGeometryEngineBridge.withEngine { bridge ->
            val sections = bridge.sections
            var checkedStages = 0

            for (s in stages.indices) {
                val sectionIndex = s / 2
                val section = sections[sectionIndex]
                if (section.mode != "toolbarPanel") continue
                val toolbarBox = stages[s].rootBoxes.firstOrNull { "chrome-toolbar" in it.classes }
                    ?: error("stage=$s(섹션 $sectionIndex) chrome-toolbar 박스를 찾지 못했다")
                val registeredCount = (section.tabs?.sumOf { it.n } ?: 0) + (section.rows?.sumOf { it.n } ?: 0)
                assertWithMessage(
                    "stage=$s(섹션 $sectionIndex) GEO 등록 요소 총수($registeredCount) 가 " +
                        "실 chrome-toolbar 직속 자식 수(${toolbarBox.children.size}) 와 다르다"
                ).that(registeredCount).isEqualTo(toolbarBox.children.size)
                checkedStages++
            }
            assertWithMessage("검사된 toolbarPanel stage 수가 정확 총량 pin(90 = 45섹션 x Light/Dark2) 과 다르다")
                .that(checkedStages).isEqualTo(90)
        }
    }

    @Test
    fun `EN-4 fs=1_0 addr 서수로 실 DOM 직속 자식을 직접 색인하면 compute(100) 과 formatPx 양자화 동등이다`() {
        val html = GeometryEngineBlockExtractor.committedHtml()
        val stages = PreviewHtmlBoxParser.parse(html).filter { it.isChrome }
        assertWithMessage("chrome stage 수가 120(밀도5 x 변형12 x Light/Dark2) 이 아니다")
            .that(stages).hasSize(120)

        RhinoGeometryEngineBridge.withEngine { bridge ->
            val sections = bridge.sections
            val computed100 = bridge.compute(100)
            var checkedElements = 0

            for (s in stages.indices) {
                val sectionIndex = s / 2
                val section = sections[sectionIndex]
                if (section.mode != "toolbarPanel") continue
                val toolbarBox = stages[s].rootBoxes.first { "chrome-toolbar" in it.classes }

                val computedSection = requireNotNull(computed100[sectionIndex])
                val rows = requireNotNull(section.rows)
                rows.forEachIndexed { rowIndex, row ->
                    val entry = computedSection.rows[rowIndex]
                    val where = "stage=$s row=$rowIndex(${row.k})"
                    if (row.k == "switchRow") {
                        val titleBox = toolbarBox.children[row.titleAddr]
                        val subBox = toolbarBox.children[row.subAddr]
                        assertWithMessage("$where switchRow title top 불일치")
                            .that(requireNotNull(titleBox.geometry.top).formatPx())
                            .isEqualTo(requireNotNull(entry.titleTop).formatPx())
                        assertWithMessage("$where switchRow title height 불일치")
                            .that(requireNotNull(titleBox.geometry.height).formatPx())
                            .isEqualTo(requireNotNull(entry.titleH).formatPx())
                        assertWithMessage("$where switchRow subtitle top 불일치")
                            .that(requireNotNull(subBox.geometry.top).formatPx())
                            .isEqualTo(requireNotNull(entry.subTop).formatPx())
                        assertWithMessage("$where switchRow subtitle height 불일치")
                            .that(requireNotNull(subBox.geometry.height).formatPx())
                            .isEqualTo(requireNotNull(entry.subH).formatPx())
                        checkedElements += 2
                    } else if (row.addr >= 0) {
                        val box = toolbarBox.children[row.addr]
                        assertWithMessage("$where top 불일치")
                            .that(requireNotNull(box.geometry.top).formatPx())
                            .isEqualTo(entry.top.formatPx())
                        assertWithMessage("$where height 불일치")
                            .that(requireNotNull(box.geometry.height).formatPx())
                            .isEqualTo(entry.height.formatPx())
                        checkedElements++
                    }
                }
            }
            assertWithMessage("검사된 addressed 요소 수가 정확 총량 pin(350) 과 다르다 — 스코프 붕괴 또는 주소 구성 변화")
                .that(checkedElements).isEqualTo(350)
        }
    }
}
