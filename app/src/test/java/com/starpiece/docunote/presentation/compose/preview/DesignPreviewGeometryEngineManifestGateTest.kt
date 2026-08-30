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
 * `chrome-toolbar` 의 실 DOM 직속 자식은 예외 없이 인라인 `left`/`top`/`right` 중 하나를
 * 보유해(탭 div 는 `left` 만, 나머지 행 요소는 `top` 포함) 파서 트리에서도 투과가 일어나지
 * 않는다 — 이 전제 자체는 산문이 아니라 파서 비의존 게이트가 봉인한다:
 * `DesignPreviewGeometryEngineElementZipGateTest`(EN-4 확장) 가 [DomStubTreeParser](실 DOM
 * `children` 과 동일 서수 공간)로 직속 자식 총수·요소별 값을 독립 대조한다.
 *
 * **`compute(100)` 은 formatPx(2자리 반올림) 로 양자화한 뒤 문자열로 대조한다** — 커밋 인라인
 * 리터럴 자체가 `formatPx` 반올림 값이라(`DesignPreviewFormat.kt:13`,
 * `DesignPreviewChromeMockupGenerator.kt:1787`), switchRow textTop 처럼 `/2` 나눗셈이 낀 산식은
 * fs=1.0 에서도 2자리를 초과하는 잔여 소수(예: 280dpi 반정수 dp × 1.75 → `x.875`)를 낼 수 있어
 * full-precision tolerance-0 대조는 반올림 artifact false-RED 를 낸다(EN-6 과 동일 근거).
 *
 * **EN-8 과의 분담** — `apply()` 의 순회·산술·fs 왕복 복원(cacheBox/restoreBox)은 EN-8
 * (`DesignPreviewGeometryEngineApplyStubGateTest` 의 DOM 스텁 실행)이 자동 봉인하고, 라이브
 * 브라우저 DOM 의 1차 게이트 지위는 브라우저 재열람이 유지한다. 반대로 **주소 서수가 가리키는
 * 실 요소의 정합(주소 해석 정합)은 EN-8 이 원리적으로 담당할 수 없는 축**(스텁이 엔진과 같은
 * 주소 모델을 공유)이라, 이 클래스의 fs=1.0 실 DOM 값 zip 과
 * `DesignPreviewGeometryEngineElementZipGateTest` 의 els 전수 zip 이 담당한다.
 *
 * 세 번째 테스트(fs=1.0 addr 서수 zip)의 실 값 대조 본체는 [assertAddressedRowGeometryMatches]
 * (`GeometryEngineTestSupport.kt`) 로 옮겨져 있다 — `DesignPreviewGeometryEngineBaseEquivalenceGateTest`
 * (EN-6) 의 값 대조와 동형이던 코드를 단일 정의로 합친 것이다.
 */
class DesignPreviewGeometryEngineManifestGateTest {

    /**
     * addr 노출 대상 성장 행 kind — 생성기 `ADDRESSED_KINDS`(SUT 상수)를 재사용하지 않는 손
     * pin 집합이다. SUT 상수를 분기 조건에 그대로 쓰면 생성기의 `ordAt` 이 정확히 같은
     * 조건에서만 주소를 emit 하므로 단언이 tautology 가 된다 — 손 pin 이면 GEO 에 새 성장
     * kind 가 나타나거나 기존 kind 의 노출 처분이 바뀔 때 즉시 RED 로 드러난다.
     */
    private val ADDR_EXPOSED_GROWING_KINDS = setOf("switchRow", "outlinedButton", "dropdown", "segmented")

    /** addr 미노출(등록만 보유) 성장 행 kind — 손 pin(위와 동일 근거). */
    private val REGISTER_ONLY_GROWING_KINDS = setOf(
        "label", "valueRow", "textFieldGridRow", "textFieldGridLabelRow", "shapeGridRow"
    )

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
                    when (row.k) {
                        in ADDR_EXPOSED_GROWING_KINDS -> {
                            val addressed = if (row.k == "switchRow") {
                                row.titleAddr >= 0 && row.subAddr >= 0
                            } else {
                                row.addr >= 0
                            }
                            assertWithMessage(
                                "섹션 $sectionIndex addr 노출 대상 성장 행(kind=${row.k}) 이 주소를 보유하지 않는다 — " +
                                    "EN-4/EN-6 fs=1.0 값 zip 의 대조 전제가 무너진다"
                            ).that(addressed).isTrue()
                        }
                        in REGISTER_ONLY_GROWING_KINDS -> {
                            assertWithMessage(
                                "섹션 $sectionIndex addr 미노출 성장 행(kind=${row.k}) 이 요소를 하나도 등록하지 않았다 " +
                                    "— 등록 누락은 apply 전 요소 전파의 전제 자체가 무너지는 결함이다(R21)"
                            ).that(row.n).isAtLeast(1)
                        }
                        else -> throw AssertionError(
                            "섹션 $sectionIndex 미분류 성장 행 kind=${row.k} — 신규 성장 kind 는 addr 노출/등록-전용 " +
                                "손 pin 집합에 명시 분류해야 한다(손목록 누수 차단)"
                        )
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
     * 동등이 그 seam 을 닫는다. 이 축은 [PreviewHtmlBoxParser](positioned 투영) 기준이고,
     * 파서 비의존(실 DOM `children` 서수 공간) 동등은
     * `DesignPreviewGeometryEngineElementZipGateTest` 가 별도로 봉인한다(이중 축 — 파서 투과
     * seam 까지 폐쇄).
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
                checkedElements += assertAddressedRowGeometryMatches(
                    where = "stage=$s",
                    boxAt = { idx -> toolbarBox.children[idx] },
                    rows = requireNotNull(section.rows),
                    computedRows = computedSection.rows
                )
            }
            assertWithMessage("검사된 addressed 요소 수가 정확 총량 pin(350) 과 다르다 — 스코프 붕괴 또는 주소 구성 변화")
                .that(checkedElements).isEqualTo(350)
        }
    }
}
