package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * EN-6(fs=1.0 전 표면 등가) — `compute(100)`(raw compute, 복원-캐시 경유가 API 상 존재하지
 * 않는 순수 함수) 출력을 formatPx(2자리 HALF_UP·`Locale.ROOT`) 로 양자화한 뒤, 커밋본을
 * [PreviewHtmlBoxParser] 로 파싱한 인라인 px 리터럴과 **문자열 동등**으로 대조한다 — 대조
 * 스코프는 **주소 보유 요소**(탭 밴드·switchRow 제목/설명·`addr` 를 실은
 * `ADDRESSED_KINDS` 성장 행·centeredBlock 3행)다. `addr` 미노출 행(등록은 `els[]` 로 되어
 * 있는 apply 재기입 대상)은 이 zip 의 대조 대상이 아니다 — 그 전수 대조는
 * `DesignPreviewGeometryEngineElementZipGateTest`(els 전수 fs=1.0 zip)가, fs≠1.0 의 apply
 * 실행 정합은 EN-8(`DesignPreviewGeometryEngineApplyStubGateTest`)이, 잔여 표면은 chainBottom
 * 계열 게이트(DS5b)와 브라우저 재열람이 담당한다. 122섹션(전 스테이지,
 * `DesignPreviewDensitySetGateTest` DS1 122 pin 과 동일 총량) 전수를 순회한다.
 *
 * **양자화 이유**: 커밋 인라인 리터럴 자체가 `formatPx` 2자리 반올림 값이라(`DesignPreviewFormat.kt:13`,
 * `DesignPreviewChromeMockupGenerator.kt:1787`), switchRow textTop 처럼 `/2` 나눗셈이 낀 산식은
 * fs=1.0 에서도 2자리를 초과하는 소수(예: 280dpi 반정수 dp × 1.75 → `x.875`)를 낼 수 있어
 * full-precision tolerance-0 대조는 반올림 artifact **false-RED** 를 낸다. 양자화는
 * tolerance 완화가 아니라 emit 포맷의 정확한 재현이다 — `compute()` 경로 자체는 여전히 raw
 * full-precision 산술이고(R19, 복원-캐시 배제), 비교 직전에만 두 값을 같은 표시 정밀도로
 * 맞춘다.
 *
 * `DesignPreviewGeometryEngineManifestGateTest`(EN-4) 와 스코프가 겹친다 — 의도된 상호
 * 보강이다: EN-4 는 addressed toolbarPanel 행의 주소 구조 정합에 집중하고, 이 클래스는 탭
 * 밴드·centeredBlock 을 더해 엔진이 값을 산출하는 주소 보유 표면 전체를 커버한다. 두 클래스가
 * 공유하는 행 단위 값 대조 본체는 [assertAddressedRowGeometryMatches](`GeometryEngineTestSupport.kt`)
 * 단일 정의다(centeredBlock 은 전 행 addr 보유 불변식을 `requireAddressed=true` 로 함께 봉인).
 *
 * **centeredBlock 서수 색인**: `stagePair` 가 스테이지마다 `chrome-badge` div 1개를
 * [RowRecorder] 등록 없이 먼저 emit 하고, 이어서 `libraryEmptyState` 가 `statusBar`
 * (`chrome-statusbar`, D123=B)와 `libraryAppBar`(`chrome-appbar` 래퍼, 내부에 제목 1개만 —
 * `showImportIcon=false`)를 마찬가지로 등록 없이 emit 한다. `chrome-appbar` 는 상태바 밴드
 * 신설로 밀도별 인라인 `top` 을 갖게 돼(D123=B) [PreviewHtmlBoxParser] 가 자체 판별로도
 * positioned 로 보지만, `chrome-statusbar` 는 인라인 좌표가 없는 leaf div 라 판별 테이블
 * 등재 없이는 non-positioned 로 투과(소멸)한다 — 실 DOM 서수와 정확히 맞추려면 두 class 를
 * 함께 [CHROME_STAGE_WRAPPER_GEOMETRY] 오버레이 테이블에 등재해 `stage.rootBoxes` 가 실
 * DOM 직속 자식 7개(`[badge, statusbar, appbar, icon, title, sub, fab]`)와 정확히 대응하게
 * 한다 — 그래야 GEO 서수 오프셋 3(badge+statusbar+appbar)이 `stage.rootBoxes[addr]` 직접
 * 색인과 일치한다. 이 실 DOM 구성 자체(직속 자식 7 + 위치별 class)는
 * `DesignPreviewGeometryEngineElementZipGateTest` 가 파서 비의존([DomStubTreeParser])으로
 * 직접 pin 한다 — 이 색인의 성립 전제가 산문 논증이 아니라 기계 단언이다.
 */
class DesignPreviewGeometryEngineBaseEquivalenceGateTest {

    /**
     * badge/statusbar/appbar 래퍼가 실 DOM 서수 그대로 [PreviewHtmlBoxParser] 트리에 올라오도록
     * 하는 최소 오버레이 — `chrome-badge` 는 이미 인라인 좌표를 가져 등재가 불필요하지만,
     * `chrome-statusbar`(인라인 좌표 없는 leaf) 는 등재 없이는 투과·소멸한다. `chrome-appbar` 는
     * 이제 인라인 top 을 가져 등재 없이도 positioned 이지만, left 값 공급을 위해 함께 등재한다
     * (D24=A 규율과 무관한 색인 보정 전용 — 기하 값 자체의 정당성은 별도 pin 이 검증한다).
     */
    private val CHROME_STAGE_WRAPPER_GEOMETRY = mapOf(
        "chrome-statusbar" to PreviewHtmlBoxParser.BoxGeometry(top = 0.0, left = 0.0),
        "chrome-appbar" to PreviewHtmlBoxParser.BoxGeometry(left = 0.0)
    )

    @Test
    fun `EN-6 파싱된 전 스테이지 섹션 수가 122 로 DS1 과 동일하다`() {
        val html = GeometryEngineBlockExtractor.committedHtml()
        val stages = PreviewHtmlBoxParser.parse(html, CHROME_STAGE_WRAPPER_GEOMETRY)
        assertWithMessage("파싱된 전체 stage 섹션 수가 122(DS1 SSoT) 가 아니다").that(stages).hasSize(122)
    }

    @Test
    fun `EN-6 compute(100) 이 엔진 스코프 전 요소에서 커밋 fs=1_0 인라인 값과 formatPx 양자화 동등이다`() {
        val html = GeometryEngineBlockExtractor.committedHtml()
        val stages = PreviewHtmlBoxParser.parse(html, CHROME_STAGE_WRAPPER_GEOMETRY)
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

                    val tabBoxes = requireNotNull(section.tabs).map { toolbarBox.children[it.addr] }
                    val expectedBand = requireNotNull(computedSection.bandH).formatPx()
                    for (tabBox in tabBoxes) {
                        assertWithMessage("stage=$s 탭 밴드 height 불일치")
                            .that(requireNotNull(tabBox.geometry.height).formatPx()).isEqualTo(expectedBand)
                        checkedElements++
                    }

                    checkedElements += assertAddressedRowGeometryMatches(
                        where = "stage=$s",
                        boxAt = { idx -> toolbarBox.children[idx] },
                        rows = requireNotNull(section.rows),
                        computedRows = computedSection.rows
                    )
                } else {
                    assertWithMessage("stage=$s 섹션 모드가 centeredBlock 이 아니다").that(section.mode).isEqualTo("centeredBlock")
                    assertWithMessage(
                        "stage=$s centeredBlock rootBoxes 수가 7(badge+statusbar+appbar+icon+title+sub+fab) 가 아니다"
                    ).that(stage.rootBoxes).hasSize(7)

                    checkedElements += assertAddressedRowGeometryMatches(
                        where = "stage=$s",
                        boxAt = { idx -> stage.rootBoxes[idx] },
                        rows = requireNotNull(section.rows),
                        computedRows = computedSection.rows,
                        requireAddressed = true
                    )
                }
            }

            assertWithMessage("검사된 요소 수가 정확 총량 pin(740) 과 다르다 — 스코프 붕괴 또는 주소 구성 변화")
                .that(checkedElements).isEqualTo(740)
            assertWithMessage("정적 스코프(LIBRARY/OVERLAYS) stage 수가 20(밀도5 x 변형2 x Light/Dark2) 이 아니다")
                .that(checkedStaticStages).isEqualTo(20)
        }
    }
}
