package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * EN-4(order-manifest 정렬) — GEO row/tab 항목이 보유한 `cls`+`idx`(occurrence index) 주소화가
 * (1) class 별로 0 이상·중복 없는 서수를 이루고(그림자 소비자 때문에 0..n-1 완전 폐쇄는
 * 요구하지 않는다 — 아래 메서드 KDoc), 문서 순서로 비감소하며, 선언 개수(최대 idx+1)가 실
 * DOM 발생 횟수를 **초과하지 않고**(상한 구조 검증), 모든 성장 행이 주소를 보유하며
 * (2) 커밋 DOM(fs=1.0) 을 [PreviewHtmlBoxParser] 로 파싱한 결과와 class+occurrence-index 로
 * zip 했을 때, 그 요소의 인라인 값이 `compute(100)`(base fs) 해당 항목과 일치함을 검증한다.
 *
 * 실 구현은 별도 `manifest:[{ord,props},...]` 배열이 아니라 `cls`+`idx`(+switchRow 전용
 * `subIdx`) 를 각 row 객체에 직접 실어 주소화한다 — "manifest 항목" 은 이 주소를 보유한
 * row/tab 전체를 가리킨다.
 *
 * **zip 의 성립 전제**: 이 게이트의 occurrence 대조는 "파서 가시 발생 서수 == 브라우저
 * `getElementsByClassName` 전 발생 서수" 불변식 위에서만 브라우저 대리가 된다 — 인라인 기하
 * 없는 동일 class 요소가 끼어들면 파서 서수만 유지된 채 브라우저 서수가 밀린다. 그래서 이
 * 클래스는 주소화 대상 class 의 원시(raw) `class="..."` 발생 횟수와 파서 가시 박스 수의 전역
 * 동등을 별도 테스트로 함께 봉인한다.
 *
 * **`compute(100)` 은 formatPx(2자리 반올림) 로 양자화한 뒤 문자열로 대조한다** — 커밋 인라인
 * 리터럴 자체가 `formatPx` 반올림 값이라(`DesignPreviewFormat.kt:13`, `DesignPreviewChromeMockupGenerator.kt:1764`),
 * switchRow textTop 처럼 `/2` 나눗셈이 낀 산식은 fs=1.0 에서도 2자리를 초과하는 잔여
 * 소수(예: 280dpi 반정수 dp × 1.75 → `x.875`)를 낼 수 있어 full-precision tolerance-0 대조는
 * 반올림 artifact false-RED 를 낸다(EN-6 과 동일 근거).
 *
 * **`apply()` DOM 스텁 강화 옵션은 채택하지 않는다**. Rhino Scriptable DOM 목(mock)을 구현해
 * `apply(115)` 실행 자체를 자동화하는 방안은 이 클래스가 이미 제공하는 "실 DOM 발생 순서 zip +
 * 값 일치" 교차검증(주소가 가리키는 요소가 곧 그 행이 의도한 요소임을 실 DOM 으로 실증) 대비
 * 한계 추가 확신이 낮고, `getElementsByClassName` 인덱싱·style 프로퍼티 쓰기를 Scriptable 로
 * 흉내 내는 구현·유지 비용이 그 확신 대비 부담이 크다. 단, 이 zip 은 `compute` 값 대조일 뿐
 * `apply()` 의 기준점 복원 경로(cacheBox/restoreBox, fs 왕복 후 fsBase=100 복귀)는 커버하지
 * 않는다 — `apply()` 의 라이브 DOM 순회·복원은 자동 게이트 비대상으로 남고, 그 1차 게이트는
 * 브라우저 재열람(fs 왕복 1.0 → 확대 → 1.0 후 기준점 표시 동일성 포함, 수동 확인)이다.
 */
class DesignPreviewGeometryEngineManifestGateTest {

    /**
     * addressed idx 는 class 별로 항상 0 이상·중복 없음을 요구하지만, 반드시 0..n-1 로 조밀하게
     * 연속이지는 않는다 — `valueRow` 처럼 실 DOM 에 `chrome-sublabel` div 를 emit 하면서도 그
     * 행 자체는 (성장하지 않아) `cls` 로 주소화되지 않는 "그림자 소비자"가 있으면, 뒤따르는
     * switchRow 의 `subIdx` 가 그 실 발생 슬롯을 건너뛰어야 실 DOM 순서와 정합하기 때문이다
     * (`DesignPreviewGeometryEngineGenerator.computeAddresses` 의 `sublabelCount` 가 valueRow
     * 에서도 증가하는 이유). 이 간격 자체가 결함이 아니므로 폐쇄 서수를 요구하지 않는다 — 실 DOM
     * 정합은 아래 두 테스트(개수 상한 + 값 대조)가 담당한다.
     */
    @Test
    fun `EN-4 addressed idx 가 toolbarPanel 섹션마다 class 별로 0 이상·중복 없음·문서 순서 비감소를 이룬다`() {
        RhinoGeometryEngineBridge.withEngine { bridge ->
            var checkedSections = 0
            for ((sectionIndex, section) in bridge.sections.withIndex()) {
                if (section.mode != "toolbarPanel") continue
                val rows = requireNotNull(section.rows)
                val byClass = mutableMapOf<String, MutableList<Int>>()
                for (row in rows) {
                    if (row.k == "switchRow") {
                        byClass.getOrPut("chrome-value") { mutableListOf() }.add(row.idx)
                        byClass.getOrPut("chrome-sublabel") { mutableListOf() }.add(row.subIdx)
                    } else if (row.cls != null) {
                        byClass.getOrPut(row.cls) { mutableListOf() }.add(row.idx)
                    }

                    // 성장 행 ⇒ 주소 보유 불변식 — 주소 없는 성장 행은 apply() 가 조용히
                    // 건너뛰어 브라우저에서 영영 재기입되지 않는데도 EN 스위트가 GREEN 으로
                    // 남는 false-green 표면이므로, 데이터 수준에서 봉쇄한다.
                    if (row.g) {
                        val addressed = if (row.k == "switchRow") {
                            row.idx >= 0 && row.subIdx >= 0
                        } else {
                            row.cls != null && row.idx >= 0
                        }
                        assertWithMessage(
                            "섹션 $sectionIndex 성장 행(kind=${row.k}) 이 주소를 보유하지 않는다 — " +
                                "apply() 재기입 스코프 밖 성장 행은 브라우저 동결 false-green 경로다"
                        ).that(addressed).isTrue()
                    }
                }
                for ((cls, idxs) in byClass) {
                    assertWithMessage("섹션 $sectionIndex class=$cls 에 음수 idx 가 있다: $idxs")
                        .that(idxs.all { it >= 0 }).isTrue()
                    assertWithMessage("섹션 $sectionIndex class=$cls idx 에 중복이 있다: $idxs")
                        .that(idxs.distinct()).hasSize(idxs.size)
                    assertWithMessage("섹션 $sectionIndex class=$cls idx 가 문서 순서로 비감소가 아니다: $idxs")
                        .that(idxs).isEqualTo(idxs.sorted())
                }
                checkedSections++
            }
            assertWithMessage("toolbarPanel 섹션 수가 정확 총량 pin(45) 과 다르다")
                .that(checkedSections).isEqualTo(45)
        }
    }

    /**
     * zip 성립 전제의 봉인 — 주소화 대상 class 각각에 대해, 문서 전체의 원시 `class="..."`
     * 발생 횟수(정규식 계수)와 [PreviewHtmlBoxParser] 가 가시 박스로 올린 수가 정확히 같아야
     * 한다. 인라인 기하 없는 동일 class 요소가 하나라도 생기면(파서 투과) 브라우저
     * `getElementsByClassName` 서수와 파서 서수가 어긋나 apply() 가 다른 요소를 재기입하는데,
     * 값 zip 은 파서 서수 기준이라 그 drift 를 보지 못한다 — 이 전역 동등이 그 seam 을 닫는다.
     */
    @Test
    fun `EN-4 주소화 class 의 원시 발생 횟수와 파서 가시 박스 수가 전역 동등이다`() {
        val html = GeometryEngineBlockExtractor.committedHtml()
        val stages = PreviewHtmlBoxParser.parse(html)
        val allBoxes = stages.flatMap { stage -> stage.flatten() }

        val addressedClasses = mutableSetOf("chrome-value", "chrome-sublabel")
        RhinoGeometryEngineBridge.withEngine { bridge ->
            for (section in bridge.sections) {
                section.rows?.forEach { row -> row.cls?.let { addressedClasses += it } }
                section.tabs?.forEach { row -> row.cls?.let { addressedClasses += it } }
            }
        }
        addressedClasses += "chrome-tab"
        addressedClasses += "chrome-empty-icon"

        val classAttrRegex = Regex("""class="([^"]+)"""")
        val rawClassLists = classAttrRegex.findAll(html).map { it.groupValues[1].split(' ') }.toList()

        for (cls in addressedClasses.sorted()) {
            val rawCount = rawClassLists.count { cls in it }
            val parsedCount = allBoxes.count { cls in it.classes }
            assertWithMessage(
                "class=$cls — 원시 발생($rawCount) 과 파서 가시 박스($parsedCount) 수가 다르다: " +
                    "인라인 기하 없는 동일 class 요소가 존재해 occurrence zip 의 브라우저 대리성이 깨진다"
            ).that(parsedCount).isEqualTo(rawCount)
        }
    }

    /**
     * 그림자 소비자(valueRow 등)가 존재할 수 있어 GEO 선언 개수(주소화된 idx 최댓값+1)가 실 DOM
     * 발생 횟수보다 **작을 수** 있다(같은 class 를 공유하는 미주소화 행이 사이·뒤에 있으면) — 그러나
     * 선언 개수가 실 DOM 발생 횟수를 **초과할 수는 없다**(주소화된 모든 idx 는 반드시 실재하는
     * 발생을 가리켜야 하므로). 이 상한 검사가 "존재하지 않는 발생을 가리키는 오프바이원" 류 결함을
     * 잡는다 — 정확한 값 대응(그림자 소비자 건너뛰기 포함)은 다음 테스트가 담당한다.
     */
    @Test
    fun `EN-4 addressed class 별 idx 최댓값+1 이 toolbarPanel 실 DOM 발생 횟수를 초과하지 않는다`() {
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
                val descendants = toolbarBox.flatten()

                val declaredCounts = mutableMapOf<String, Int>()
                for (row in requireNotNull(section.rows)) {
                    if (row.k == "switchRow") {
                        declaredCounts["chrome-value"] = maxOf(declaredCounts["chrome-value"] ?: 0, row.idx + 1)
                        declaredCounts["chrome-sublabel"] = maxOf(declaredCounts["chrome-sublabel"] ?: 0, row.subIdx + 1)
                    } else if (row.cls != null) {
                        declaredCounts[row.cls] = maxOf(declaredCounts[row.cls] ?: 0, row.idx + 1)
                    }
                }

                for ((cls, declaredCount) in declaredCounts) {
                    val actualCount = descendants.count { cls in it.classes }
                    assertWithMessage(
                        "stage=$s(섹션 $sectionIndex) class=$cls — GEO 선언 개수($declaredCount) 가 " +
                            "실 DOM 발생 횟수($actualCount) 를 초과한다(존재하지 않는 발생을 가리킨다)"
                    ).that(declaredCount).isAtMost(actualCount)
                }
                checkedStages++
            }
            assertWithMessage("검사된 toolbarPanel stage 수가 정확 총량 pin(90 = 45섹션 x Light/Dark2) 과 다르다")
                .that(checkedStages).isEqualTo(90)
        }
    }

    @Test
    fun `EN-4 fs=1_0 addressed div 를 실 DOM 순서로 찾으면 compute(100) 과 formatPx 양자화 동등이다`() {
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
                val descendants = toolbarBox.flatten()
                fun nthByClass(cls: String, idx: Int) = descendants.filter { cls in it.classes }[idx]

                val computedSection = requireNotNull(computed100[sectionIndex])
                val rows = requireNotNull(section.rows)
                rows.forEachIndexed { rowIndex, row ->
                    val entry = computedSection.rows[rowIndex]
                    val where = "stage=$s row=$rowIndex(${row.k})"
                    if (row.k == "switchRow") {
                        val titleBox = nthByClass("chrome-value", row.idx)
                        val subBox = nthByClass("chrome-sublabel", row.subIdx)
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
                    } else if (row.cls != null) {
                        val box = nthByClass(row.cls, row.idx)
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
