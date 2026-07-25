package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * EN-3 축① — 텍스트-역할 박스 전수 폐쇄(§2.5.1). 커밋 산출물 CSS 에서 `font-size` 를 보유한
 * `.chrome-*` class 전수를 파싱해(구조적 유도 — 손목록 아님) 대상 집합으로 삼고, 그 집합의
 * 각 박스가 다음 중 **정확히 하나**임을 단언한다:
 *
 * 1. **용량 커버** — 그 class 를 emit 하는 [RowRecord.kind] 의 등록 요소([RowElement])가
 *    [ElementHeightMode.Row]/[ElementHeightMode.Text]/[ElementHeightMode.SwitchRowSpecial] 로
 *    fs 성장을 추종하도록 등록돼 있다(`NONE` 등록은 항상 위반 — "주소 커버(top 만 재기입)"는
 *    커버가 아니다).
 * 2. **폐쇄 면제** — file:line 정당 사유 + vacuous 가드(커밋본에 그 class 인스턴스가 1건
 *    이상 실재).
 *
 * 대상↔[RowRecord.kind] 사상은 [KIND_ELEMENT_CLASSES] 가 담당한다 — 중첩 div(segmented 자식
 * `chrome-segment`, shape-btn 내부 아이콘)는 이 사상 밖이다(등록 비대상, Contract C1). 이
 * 클래스는 §2.5.2 의 축②(containment 합성, 세로 조건부 면제 + 가로 CT-3 위임)도 함께 담는다.
 *
 * **검출 한계(정직 명시)**: 용량 커버 판정은 [ElementHeightMode] 등록 여부(구조 신호)이지
 * `compute()` 가 그 요소 개별 top/height 를 실제로 산출한다는 뜻은 아니다 — `Row`/
 * `SwitchRowSpecial` 요소는 이미 `compute()` 가 행/특수 산식으로 수치를 낸다(EN-3 45조합
 * 테스트가 그 수치를 검사한다), `Text(role)` 요소의 개별 수치 산출·`apply()` DOM 반영은 요소
 * 전 재기입("(라) apply 전 요소 전파") 소관이다 — 이 게이트는 그 전파가 이루어질 **등록**이
 * 정확한지를 봉인한다(등록 없이는 전파도 없다).
 */
class DesignPreviewGeometryEngineTextRoleCoverageGateTest {

    private val committedHtml: String by lazy { GeometryEngineBlockExtractor.committedHtml() }
    private val census: List<RowRecord> by lazy { allChromeCensusRecords() }

    // ===== 대상 집합 구조적 유도(22종) =====

    private fun fontSizeBearingClasses(html: String): Set<String> =
        Regex("""\.chrome-([a-z-]+) \{[^}]*font-size[^}]*}""")
            .findAll(html)
            .map { it.groupValues[1] }
            .toSet()

    @Test
    fun `구조적으로 유도된 font-size 보유 chrome class 집합이 22종이고 커버 집합 더하기 면제 집합과 정확히 같다`() {
        val classes = fontSizeBearingClasses(committedHtml)
        assertWithMessage("font-size 보유 chrome-* class 집합이 22종이 아니다: $classes").that(classes).hasSize(22)

        val coveredClasses = KIND_ELEMENT_CLASSES.values.flatMap { it.values }.toSet() + setOf("shape-btn", "textfield")
        val declaredClasses = coveredClasses + EXEMPT_CLASSES.keys
        assertWithMessage(
            "구조적으로 유도된 22종과 (커버 집합 ∪ 면제 집합) 이 다르다 — " +
                "구조 유도: $classes / 선언: $declaredClasses"
        ).that(declaredClasses).isEqualTo(classes)
        assertWithMessage("커버 집합과 면제 집합이 겹친다").that(coveredClasses).containsNoneIn(EXEMPT_CLASSES.keys)
    }

    // ===== 커버 판정 — kind → (요소 인덱스 → CSS class) 사상 =====

    /**
     * `kind` 가 emit 하는 패널-직속 자식 div 중 22종 font-size class 에 속하는 요소들의 인덱스→
     * class 명(접두 `chrome-` 제외) 사상. 인덱스는 [RowRecord.elements] 의 emit 순서 그대로다
     * (`RowRecorder.record` 의 `elementSpecs` 순서 = 실 emit 순서, 등록 모델이 emit 그 자리에서
     * 적재되므로 어긋날 수 없다). 중첩 div(segmented 형제 항목·shape-btn 내부 아이콘)는 등록
     * 비대상이라 이 표에 나타나지 않는다.
     */
    private val KIND_ELEMENT_CLASSES: Map<String, Map<Int, String>> = mapOf(
        "label" to mapOf(0 to "label"),
        "outlinedButton" to mapOf(0 to "outlined-btn"),
        "dropdown" to mapOf(0 to "dropdown"),
        "tab" to mapOf(0 to "tab"),
        "switchRow" to mapOf(0 to "value", 1 to "sublabel"), // 2=track, 3=thumb — 22종 밖(스킵)
        "valueRow" to mapOf(0 to "label", 1 to "sublabel"),
        "libraryEmptyTitle" to mapOf(0 to "value"),
        "libraryEmptySubtitle" to mapOf(0 to "sublabel")
        // "shapeGridRow"/"textFieldGridRow" 는 요소 수가 가변(항목 수·필드 수)이라 고정 인덱스
        // 표로 표현할 수 없다 — elementClassesFor 가 행마다 동적으로 유도한다.
    )

    /** `shapeGridRow` 는 행마다 항목 수(1~3)가 달라 전 요소가 `chrome-shape-btn` 이다(고정 인덱스 표 불가). */
    private fun shapeGridElementClasses(row: RowRecord): Map<Int, String> =
        row.elements.indices.associateWith { "shape-btn" }

    /** `textFieldGridRow` 는 필드 수(1~2)만큼 (floating label, textfield) 쌍이 반복된다 — 짝수=label, 홀수=cell. */
    private fun textFieldGridElementClasses(row: RowRecord): Map<Int, String> =
        row.elements.indices.associateWith { if (it % 2 == 0) "sublabel" else "textfield" }

    /** [row] 가 emit 한 요소 중 22종 font-size class 에 속하는 것만의 (인덱스→class 명) 사상. */
    private fun elementClassesFor(row: RowRecord): Map<Int, String> = when (row.kind) {
        "shapeGridRow" -> shapeGridElementClasses(row)
        "textFieldGridRow" -> textFieldGridElementClasses(row)
        else -> KIND_ELEMENT_CLASSES[row.kind] ?: emptyMap()
    }

    /**
     * [row] 의 [elementIndex] 번 요소가 22종 font-size class([expectedClass])에 속하는데 용량
     * 커버(NONE 이 아닌 heightMode)가 아니면 위반 메시지를 반환한다 — 그 외(커버됨)에는 `null`.
     * 이 함수가 실검사와 자기검증 RED(아래)가 공유하는 유일한 판정 지점이다.
     */
    private fun coverageViolation(row: RowRecord, elementIndex: Int, expectedClass: String): String? {
        val element = row.elements.getOrNull(elementIndex)
            ?: return "kind=${row.kind} 요소[$elementIndex](class=chrome-$expectedClass) 가 등록되지 않았다"
        return if (element.heightMode == ElementHeightMode.None) {
            "kind=${row.kind} 요소[$elementIndex](class=chrome-$expectedClass) 가 heightMode NONE 으로 " +
                "동결돼 있다 — 용량 커버가 아니다"
        } else {
            null
        }
    }

    @Test
    fun `축① 용량 커버 — 22종 중 커버 대상 클래스는 census 전 인스턴스에서 heightMode 가 NONE 이 아니다`() {
        val violations = mutableListOf<String>()
        var checkedElements = 0
        for (row in census) {
            for ((elementIndex, expectedClass) in elementClassesFor(row)) {
                checkedElements++
                coverageViolation(row, elementIndex, expectedClass)?.let { violations += it }
            }
        }
        assertWithMessage(
            "축① 용량 커버 위반 ${violations.size}건:\n${violations.take(10).joinToString("\n")}"
        ).that(violations).isEmpty()
        assertWithMessage("축① 커버 검사 대상 요소 수가 정확 총량 pin 과 다르다 — census 범위 축소").that(checkedElements)
            .isEqualTo(EXPECTED_COVERED_ELEMENT_COUNT)
    }

    @Test
    fun `자기검증 RED — 커버 대상 요소 1건을 heightMode NONE 으로 위장하면 coverageViolation 이 실제로 잡는다`() {
        val labelRow = census.first { it.kind == "label" }
        assertWithMessage("사전조건 — label 요소[0] 은 정상 상태에서 NONE 이 아니어야 한다")
            .that(labelRow.elements[0].heightMode).isNotEqualTo(ElementHeightMode.None)

        val corrupted = labelRow.copy(elements = listOf(labelRow.elements[0].copy(heightMode = ElementHeightMode.None)))
        val violation = coverageViolation(corrupted, elementIndex = 0, expectedClass = "label")
        assertWithMessage("heightMode NONE 위장 주입에도 coverageViolation 이 위반을 검출하지 못했다(자기검증 실패)")
            .that(violation).isNotNull()
    }

    // ===== 폐쇄 면제 — file:line 사유 + vacuous 가드 =====

    /**
     * 22종 중 커버 대상 밖(폐쇄 면제) class 전수와 정당 사유. 세 범주로 나뉜다 —
     * (i) LIBRARY/OVERLAYS static 스코프(D59, GEO `mode:"static"`, 엔진이 fs 매트릭스 안에서도
     * 이 스테이지를 전혀 건드리지 않는다 — `DesignPreviewGeometryEngineGenerator.kt` `sectionFor`
     * `ChromeStageVariant.LIBRARY, ChromeStageVariant.OVERLAYS -> "{mode:\"static\"}"`),
     * (ii) 아이콘 글리프(font-size 가 CSS 리터럴 px — typescale CSS 변수가 아니다, 코드 실측),
     * (iii) 단일 불변 콘텐츠(`chrome-thumb-page` 페이지 번호 "1"~"3" 한 글자 — 폭 여유가 극단적으로
     * 커 fs 어떤 값에서도 wrap 대상이 아니다) / 중첩 위임(`chrome-segment`, Contract C1 — 부모
     * `.chrome-segmented` 가 이미 커버되고 `overflow:hidden` 없이 형제 항목 각자 flex 배치이므로
     * 부모 성장분이 곧 자식의 여유 공간이 된다).
     */
    private val EXEMPT_CLASSES: Map<String, String> = mapOf(
        // (i) static 스코프 — DesignPreviewChromeMockupGenerator.kt:1911(card-meta, LIBRARY 카드),
        // :2090-2158(dialog-title/text/field/textbutton/menu-item/snackbar, OVERLAYS `dialogsAndOverlays()`)
        "card-meta" to "LIBRARY 카드 메타 — GEO static 스코프(D59), 엔진 fs 매트릭스 무개입",
        "dialog-title" to "OVERLAYS 다이얼로그 — GEO static 스코프(D59)",
        "dialog-text" to "OVERLAYS 다이얼로그 본문 — GEO static 스코프(D59)",
        "dialog-field" to "OVERLAYS 다이얼로그 입력 필드 — GEO static 스코프(D59)",
        "textbutton" to "OVERLAYS 다이얼로그 버튼 — GEO static 스코프(D59)",
        "menu-item" to "OVERLAYS 선택 element 컨텍스트 메뉴 — GEO static 스코프(D59)",
        "snackbar" to "OVERLAYS Snackbar — GEO static 스코프(D59)",
        // (ii) 아이콘 글리프 — font-size 가 typescale CSS 변수가 아니라 리터럴 px(코드 실측)
        "badge" to "font-size 13px 리터럴 — 밀도/fs 주석용 뷰어 메타 배지(`DesignPreviewChromeMockupGenerator.kt:536-539`), " +
            "실 UI 콘텐츠가 아니라 뷰어 도구 오버레이라 스테이지 콘텐츠 census 스코프 밖",
        "canvas" to "font-size 18px 리터럴(플레이스홀더 글리프, D60 비대상 — 대응 실 텍스트 없음)",
        "icon-btn" to "font-size 16px 리터럴(아이콘 글리프 크기)",
        "swatch" to "font-size 14px 리터럴(선택 체크마크 글리프 크기)",
        "fab" to "font-size 28px 리터럴(FAB '+' 글리프 크기)",
        // (iii) 단일 불변 콘텐츠 / 중첩 위임
        "thumb-page" to "editorShell 페이지 번호 — 항상 단일 숫자(\"1\"~\"3\") 콘텐츠라 폭 여유상 " +
            "어떤 fs 에서도 2줄 wrap 대상이 아니다(구조적으로 불변, census 비대상)",
        "segment" to "chrome-segmented(부모, 커버 대상 outlinedButton 동형 ROW 요소) 의 중첩 자식 — " +
            "등록 비대상(Contract C1). 부모만 overflow:hidden 이고 자식은 그 안에서 flex 배치라 " +
            "부모 성장분이 곧 자식의 여유 공간이 된다"
    )

    @Test
    fun `축① 폐쇄 면제 — 면제 class 마다 커밋본에 실 인스턴스가 1건 이상 존재한다(vacuous 가드)`() {
        for (cls in EXEMPT_CLASSES.keys) {
            val instanceCount = Regex("""class="[^"]*\bchrome-$cls\b[^"]*"""").findAll(committedHtml).count()
            assertWithMessage("면제 class 'chrome-$cls' 의 커밋본 인스턴스가 0건이다 — 면제가 vacuous 하다")
                .that(instanceCount).isAtLeast(1)
        }
    }

    // ===== 축② — containment 합성(§2.5.2), 세로 조건부 면제 + 가로 CT-3 위임 =====

    /**
     * 밀도별 Editor 패널 세로 예산(dp) — `DesignPreviewDensitySetGateTest` 의
     * `EDITOR_PANEL_HEIGHT_DP_TABLE` 과 동일 원장(§1.2 손계산)이나, 이 클래스는 독립적으로
     * 유지되는 hand-pinned 리터럴이다(`DesignPreviewContainmentGateTest` 의
     * `DENSITY_FRAME_HEIGHT_PX` 가 DS5b 예산 표와 별개로 유지되는 것과 동일 관례 — 공유 상수
     * 추출은 별도 정리 작업 소관).
     */
    private val EDITOR_PANEL_HEIGHT_DP_TABLE = mapOf(
        240 to 1168.0, 280 to 992.0, 320 to 860.0, 360 to 757.0, 420 to 640.0
    )

    /**
     * 축② 세로 — `compute()` 45조합(toolbarPanel 스코프)의 각 (밀도,fs) 조합에서, 그 조합의
     * chainBottom(마지막 행 top+height+gap)이 패널 예산을 넘지 않으면 그 조합의 전 행이
     * top+height ≤ 예산 을 충족해야 하고, chainBottom 이 예산을 넘으면(실재 overflow 미러, D69)
     * 그 조합은 조건부 면제된다. 가로(x/width)는 이 산식의 산출 대상이 아니므로(compute 는
     * top/height 만 산출, §0 가로 축 동결) 새 검출 표면이 아니다 — fs 불변인 커밋 x/width 좌표의
     * containment 는 이미 `DesignPreviewContainmentGateTest`(CT-3)가 봉인한다(위임, 재검사 없음).
     */
    @Test
    fun `축② 세로 — compute 45조합에서 패널 하단 초과는 chainBottom 초과 조합에서만 발생한다`() {
        RhinoGeometryEngineBridge.withEngine { bridge ->
            val sections = bridge.sections
            val overBudgetWithoutExemption = mutableListOf<String>()
            var checkedCombos = 0
            var exemptCombos = 0

            for (fs in DesignPreviewProfile.FONT_SCALES) {
                val fsToken = fs.toFontScaleToken()
                val computed = bridge.compute(fsToken)
                for ((sectionIndex, section) in sections.withIndex()) {
                    if (section.mode != "toolbarPanel") continue
                    val densityIndex = sectionIndex / DesignPreviewChromeMockupGenerator.ChromeStageVariant.entries.size
                    val profile = DesignPreviewProfile.DISPLAY_PROFILES[densityIndex]
                    val budgetPx = EDITOR_PANEL_HEIGHT_DP_TABLE.getValue(profile.densityDpi) * profile.scalePxPerDp
                    val computedSection = requireNotNull(computed[sectionIndex])
                    val rows = requireNotNull(section.rows)
                    if (rows.isEmpty()) continue
                    checkedCombos++

                    val lastRow = rows.last()
                    val lastEntry = computedSection.rows.last()
                    val chainBottomPx = lastEntry.top + lastEntry.height + lastRow.gap * requireNotNull(section.s)

                    if (chainBottomPx > budgetPx) {
                        exemptCombos++
                        continue
                    }
                    rows.forEachIndexed { rowIndex, row ->
                        val entry = computedSection.rows[rowIndex]
                        if (entry.top + entry.height > budgetPx + 0.01) {
                            overBudgetWithoutExemption += "fs=$fsToken section=$sectionIndex " +
                                "row=$rowIndex(${row.k}) top+height=${entry.top + entry.height} budget=$budgetPx"
                        }
                    }
                }
            }

            assertWithMessage(
                "축② 세로 containment 위반(chainBottom 예산 내인데 개별 행이 예산을 넘음) " +
                    "${overBudgetWithoutExemption.size}건:\n${overBudgetWithoutExemption.take(10).joinToString("\n")}"
            ).that(overBudgetWithoutExemption).isEmpty()

            assertWithMessage("축② 검사 조합 수가 정확 총량 pin(405 = 45섹션 x fs 9) 과 다르다")
                .that(checkedCombos).isEqualTo(405)
            assertWithMessage("축② chainBottom 초과 면제 조합이 0건이다 — 면제가 vacuous 하다")
                .that(exemptCombos).isAtLeast(1)
        }
    }

    private companion object {
        /**
         * [checkedElements] 정확 총량 pin — census 범위(4탭 대표 변형 + libraryEmptyState) 축소를
         * 봉인한다(독립 손계산 아닌 실행 결과 옮겨적기 — census 구성이 바뀌면 의식적 재확인
         * 대상, R6 계보와 달리 이 값 자체는 emit 실행 결과의 그대로의 기록이다).
         */
        const val EXPECTED_COVERED_ELEMENT_COUNT = 53
    }
}
