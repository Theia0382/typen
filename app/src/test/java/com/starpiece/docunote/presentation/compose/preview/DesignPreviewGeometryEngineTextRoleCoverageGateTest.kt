package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * EN-3 축① — 텍스트-역할 박스 폐쇄. 커밋 산출물 CSS 에서 `font-size` 를 보유한
 * `.chrome-*` class 전수를 파싱해(구조적 유도 — 손목록 아님) 대상 집합으로 삼고, 그 집합의
 * 각 class 가 다음 중 **정확히 하나**임을 단언한다:
 *
 * 1. **용량 커버** — 패널-직속 class 는 그 class 를 emit 하는 [RowRecord.kind] 의 등록 요소
 *    ([RowElement])가 [ElementHeightMode.Row]/[ElementHeightMode.Text]/
 *    [ElementHeightMode.SwitchRowSpecial] 로 fs 성장을 추종하도록 등록돼 있다(`NONE` 등록은
 *    항상 위반 — "주소 커버(top 만 재기입)"는 커버가 아니다). 중첩(2단 서수, D74=A) class 는
 *    부모 요소의 [RowElement.nestedCells] 에 [NestedCell] 로 등록돼 있다([NESTED_KIND_ELEMENT_CLASSES]).
 * 2. **폐쇄 면제** — [MachineVerifiedExemption] 로 사유 문면 + 기계 검증 술어(D76=B) + vacuous
 *    가드(커밋본에 그 class 인스턴스가 1건 이상 실재).
 *
 * 대상↔[RowRecord.kind] 사상은 패널-직속 class 는 [KIND_ELEMENT_CLASSES], 중첩 class 는
 * [NESTED_KIND_ELEMENT_CLASSES] 가 담당한다 — shape-btn 내부 아이콘처럼 등록 자체가 없는
 * 장식 자식만 이 사상 밖이다. 이 클래스는 축②(containment 합성, 요소 단위 세로 재무장 + 가로
 * CT-3 위임)도 함께 담는다.
 *
 * **폐쇄 우주의 정직한 한정** — 인스턴스 판정의 우주는 산출물 박스 전수가 아니라 **census
 * 등록 요소**([allChromeCensusRecords])이고 면제는 class 단위다. 따라서 커버 class 에 속하면서
 * recorder 미등록인 인스턴스(대표적으로 editorAppBar/libraryAppBar 제목의 `chrome-value` —
 * fs typescale 오버라이드는 받지만 엔진 재기입·census 어느 쪽에도 속하지 않는 AppBar 스코프)
 * 는 이 폐쇄 밖에 남는다 — 그 잔여 표면의 확인은 브라우저 재열람·실기기 관측 몫이다(인스턴스
 * 단위 폐쇄 승격은 (섹션 모드 × 컨테이너 × class) 튜플 면제 재설계가 필요한 후속 과제).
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

        val coveredClasses = KIND_ELEMENT_CLASSES.values.flatMap { it.values }.toSet() +
            NESTED_KIND_ELEMENT_CLASSES.values.flatMap { it.values }.toSet() +
            setOf("shape-btn", "textfield")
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
        // "shapeGridRow"/"textFieldGridRow"/"textFieldGridLabelRow" 는 요소 수가 가변(항목
        // 수·필드 수)이라 고정 인덱스 표로 표현할 수 없다 — elementClassesFor 가 행마다
        // 동적으로 유도한다.
    )

    /**
     * `shapeGridRow` 는 그리드 전체가 단일 행으로 결속되고 항목 수(가변, 호출부마다 다름 —
     * 현재 도형 타입 6종)만큼 `chrome-shape-btn` 요소를 보유한다(고정 인덱스 표 불가, 전 요소
     * 동일 class).
     */
    private fun shapeGridElementClasses(row: RowRecord): Map<Int, String> =
        row.elements.indices.associateWith { "shape-btn" }

    /** `textFieldGridRow`(field 행)는 필드 수(1~2)만큼 `chrome-textfield` 요소를 보유한다(고정 인덱스 표 불가, 전 요소 동일 class). */
    private fun textFieldGridElementClasses(row: RowRecord): Map<Int, String> =
        row.elements.indices.associateWith { "textfield" }

    /** `textFieldGridLabelRow`(label 행)는 필드 수(1~2)만큼 `chrome-sublabel` 요소를 보유한다(고정 인덱스 표 불가, 전 요소 동일 class). */
    private fun textFieldGridLabelElementClasses(row: RowRecord): Map<Int, String> =
        row.elements.indices.associateWith { "sublabel" }

    /**
     * 22종 font-size class 요소를 하나도 emit 하지 않는 kind 전수 — [elementClassesFor] 가
     * 미등재 kind 를 `emptyMap()` 으로 조용히 통과시키면 신규 kind 가 텍스트-역할 class 를
     * emit 해도 무검사로 남는 손목록 누수가 생기므로, 무관 kind 도 명시 등재를 강제한다
     * (미등재 kind 는 즉시 RED).
     */
    private val NO_COVERED_ELEMENT_KINDS = setOf(
        "divider", "spacer", "swatchRow", "swatchRowCoarse", "swatchGridRow",
        "iconButtonRow", "slider", "libraryEmptyIcon"
        // segmented 는 여기 없다 — 패널-직속 자식(`chrome-segmented`, font-size 미보유)은 22종
        // 밖이지만, 그 중첩 자식(`chrome-segment`)은 22종에 속하고 D74=A 이후 [NestedCell] 로
        // 등록되므로 [NESTED_KIND_ELEMENT_CLASSES] 가 별도로 커버를 담당한다(아래).
    )

    /**
     * 22종 중 부모 요소 자신(패널-직속)은 커버 표 밖이나, 그 실 DOM 문서 순서상 직속 자식
     * (중첩 셀)이 22종에 속하는 kind → (부모 요소 지역 인덱스 → 중첩 자식 class 명) 사상
     * (D74=A/D75=B). [NestedCellHeightMode] 값 도메인이 `ROW` 단일이라([NestedCell] KDoc 참고)
     * "미등록"([RowElement.nestedCells] 부재)만이 검출 가능한 위반 형태다 — 패널-직속 축의
     * `heightMode NONE` 상당의 위장은 이 스키마 자체가 표현할 수 없다.
     */
    private val NESTED_KIND_ELEMENT_CLASSES: Map<String, Map<Int, String>> = mapOf(
        "segmented" to mapOf(0 to "segment")
    )

    /** [row] 가 emit 한 요소 중 22종 font-size class 에 속하는 것만의 (인덱스→class 명) 사상(패널-직속 축). */
    private fun elementClassesFor(row: RowRecord): Map<Int, String> = when (row.kind) {
        "shapeGridRow" -> shapeGridElementClasses(row)
        "textFieldGridRow" -> textFieldGridElementClasses(row)
        "textFieldGridLabelRow" -> textFieldGridLabelElementClasses(row)
        in KIND_ELEMENT_CLASSES -> KIND_ELEMENT_CLASSES.getValue(row.kind)
        in NO_COVERED_ELEMENT_KINDS -> emptyMap()
        // 패널-직속 요소 0건(segmented 자신은 22종 밖) — 중첩 축은 nestedCoverageViolation 이
        // 별도로 담당한다(아래 축① 본검사에서 NESTED_KIND_ELEMENT_CLASSES 를 함께 순회).
        in NESTED_KIND_ELEMENT_CLASSES -> emptyMap()
        else -> throw AssertionError(
            "kind=${row.kind} 가 KIND_ELEMENT_CLASSES/NO_COVERED_ELEMENT_KINDS/NESTED_KIND_ELEMENT_CLASSES " +
                "어느 표에도 없다 — 신규 kind 는 커버 대상 여부를 명시 등재해야 한다(손목록 누수 차단)"
        )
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

    /**
     * [row] 의 [parentIndex] 번 요소의 [cellIndex] 번 중첩 셀(class=[expectedClass])이 등록되지
     * 않았으면 위반 메시지를 반환한다 — 그 외(등록됨)에는 `null`. [NestedCellHeightMode] 값
     * 도메인이 `ROW` 단일이라 "위장 heightMode" 형 위반은 존재할 수 없고, "미등록"만이 검출
     * 가능한 형태다(패널-직속 [coverageViolation] 과의 구조 차이).
     */
    private fun nestedCoverageViolation(row: RowRecord, parentIndex: Int, cellIndex: Int, expectedClass: String): String? {
        val parent = row.elements.getOrNull(parentIndex)
            ?: return "kind=${row.kind} 중첩 부모[$parentIndex](class=chrome-$expectedClass) 가 등록되지 않았다"
        return if (parent.nestedCells.getOrNull(cellIndex) == null) {
            "kind=${row.kind} 중첩 자식[$parentIndex.$cellIndex](class=chrome-$expectedClass) 가 nestedCells 에 " +
                "등록되지 않았다"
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
            for ((parentIndex, expectedClass) in NESTED_KIND_ELEMENT_CLASSES[row.kind].orEmpty()) {
                // 반복 상한은 nestedCells.size(잠재적으로 손상 가능한 실 등록값)가 아니라
                // row.texts.size(items.map 으로 nestedSpecs 와 별도 코드 경로에서 구성되는
                // 독립 목격자)다 — nestedCells 가 통째로 비면(등록 누락 회귀) nestedCells.size
                // 를 상한으로 쓰는 순회는 0회 반복으로 무음 통과(vacuous)하지만, texts.size 를
                // 쓰면 그 회귀를 실제로 순회해 검출한다(`DesignPreviewChromeMockupGenerator.kt`
                // `segmented()` — `texts`/`nestedSpecs` 가 같은 `items` 에서 별도 `.map` 으로
                // 파생된다).
                for (cellIndex in row.texts.indices) {
                    checkedElements++
                    nestedCoverageViolation(row, parentIndex, cellIndex, expectedClass)?.let { violations += it }
                }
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

    @Test
    fun `자기검증 RED — 중첩 셀 등록을 통째로 비우면 nestedCoverageViolation 이 실제로 잡는다`() {
        val segmentedRow = census.first { it.kind == "segmented" }
        assertWithMessage("사전조건 — segmented 요소[0] 은 정상 상태에서 nestedCells 를 보유해야 한다")
            .that(segmentedRow.elements[0].nestedCells).isNotEmpty()

        val corrupted = segmentedRow.copy(
            elements = listOf(segmentedRow.elements[0].copy(nestedCells = emptyList()))
        )
        val violation = nestedCoverageViolation(corrupted, parentIndex = 0, cellIndex = 0, expectedClass = "segment")
        assertWithMessage("nestedCells 전량 삭제 위장 주입에도 nestedCoverageViolation 이 위반을 검출하지 못했다(자기검증 실패)")
            .that(violation).isNotNull()
    }

    // ===== 폐쇄 면제 — 사유 문면 + 기계 검증 술어(D76=B) + vacuous 가드 =====

    /**
     * 22종 중 커버 대상 밖(폐쇄 면제) class 13종 — [MachineVerifiedExemption] 으로 사유 문면과
     * 기계 검증 술어를 쌍으로 묶는다(D76=B, 공용 헬퍼 소비 — `DesignPreviewCssExemptionSupport.kt`).
     * 산문 사유만으로는 진위 검증이 없다는 구조 결함을 폐쇄한다 — 술어가 실패하면 면제 자체가
     * 무효(사유가 더 이상 사실이 아니게 드리프트했다는 신호)다. 네 범주로 나뉜다 —
     *
     * (i) LIBRARY/OVERLAYS static 스코프 7종(D59, GEO `mode:"static"`, 엔진이 fs 매트릭스 안에서도
     * 이 스테이지를 전혀 건드리지 않는다 — `DesignPreviewGeometryEngineGenerator.kt` `sectionFor`
     * `ChromeStageVariant.LIBRARY, ChromeStageVariant.OVERLAYS -> "{mode:\"static\"}"`), 술어는
     * [geoStaticModeLiteralPresent] + [classInstancesConfinedToStageGroup](card-meta 는
     * `stage--group-library`, 나머지 6종은 `stage--group-overlays`).
     * **주의 — 이 범주는 비성장 실증이 아니다**: 이 박스들도 fs 별 typescale CSS 변수
     * 오버라이드는 그대로 받으므로 실제로는 fs 에 따라 자란다. 여기 등재는 "엔진 검증 스코프
     * 밖"의 선언일 뿐이고, static 스코프의 C2 세로 적합은 미폐쇄 잔여 갭으로 남는다(브라우저
     * 재열람·실기기 확인 몫 — `DesignPreviewGeometryEngineGenerator` KDoc 동일 명시. D93=A 가
     * 선언한 card-meta·menu-item 명시 배제의 3중 계상 중 세 번째 축이 이 문면이다).
     * **[geoStaticModeLiteralPresent] 의 기계 검증 한계와 [classInstancesSectionModeStatic] 의
     * class 별 귀속 시설**: [geoStaticModeLiteralPresent] 는 GEO 전문에서 `mode:"static"` 리터럴
     * 총 개수가 10(LIBRARY 5밀도 + OVERLAYS 5밀도)인지만 본다 — 리터럴 자체가 완전히 동형
     * 문자열이라(위치·순번 정보를 담지 않는다) 텍스트 매칭만으로는 "이 class 자신을 감싸는 GEO
     * 섹션이 static 이다"라는 class 별 주장을 구분하지 못한다. [classInstancesSectionModeStatic]
     * 이 이 귀속을 시설한다 — `RhinoGeometryEngineBridge` 로 GEO 를 평가해 각 인스턴스가 담긴
     * chrome 스테이지 서수를 `sectionIndex = stageIndex / 2`(EN-4
     * `DesignPreviewGeometryEngineElementZipGateTest` 의 동일 사상)로 GEO 섹션 인덱스에 연결하고
     * 그 섹션의 `mode` 를 개별 조회한다. 두 술어를 아래 EXEMPT_CLASSES 의 7종 static 스코프
     * 항목이 함께(`&&`) 쓴다 — 총량 축(리터럴 10건 pin, 우주 붕괴 감시)은 존치 병기하고 class 별
     * 귀속 축을 더해, "표기 오기(비-static 스테이지가 static 으로 잘못 표기됨) → 판정 회피"
     * 경로를 인스턴스별 실귀속으로 닫는다(자기검증은 `engineBlockText` 위조 주입으로
     * `classInstancesSectionModeStatic` 이 실제로 mode 불일치를 검출하는지 확인한다).
     * (ii) 아이콘 글리프 4종(canvas/icon-btn/swatch/fab, font-size 가 CSS 리터럴 px — typescale
     * CSS 변수가 아니다, 코드 실측), 술어는 [ruleBodyHasLiteralPxFontSize].
     * (iii) 단일 불변 콘텐츠(`chrome-thumb-page` 페이지 번호 "1"~"3" 한 글자 — 폭 여유가 극단적으로
     * 커 fs 어떤 값에서도 wrap 대상이 아니다), 술어는 [classInstancesHaveSingleDigitContent].
     * (iv) 뷰어 메타 오버레이(`chrome-badge` — 실 UI 콘텐츠가 아닌 뷰어 도구 표면, 스테이지 1건당
     * 정확히 1개만 출현해 콘텐츠 census 와 무관하다), 술어는 [ruleBodyHasLiteralPxFontSize] +
     * [classInstanceCountEqualsDensityTaggedSectionCount](1건당 1개) +
     * [badgeIsFirstStageChild](뷰어 도구 오버레이 지위 그 자체 — badge 가 각 스테이지 콘텐츠보다
     * 먼저 emit 돼 콘텐츠 census 트리 밖에 위치한다는 사실을 emit 순서로 직접 확인).
     *
     * `chrome-segment`(segmented 형제 항목)는 이 면제 표의 대상이 아니다 —
     * [NESTED_KIND_ELEMENT_CLASSES] 가 담당하는 커버 집합에 속한다. 2단 서수 스키마가 중첩
     * 자식에 개별 [NestedCell] 주소를 부여해 fs-파라메트릭 높이 재기입 대상이기 때문이다.
     */
    private val EXEMPT_CLASSES: Map<String, MachineVerifiedExemption> = mapOf(
        // (i) static 스코프 — DesignPreviewChromeMockupGenerator.kt:1966-1978(card-meta, LIBRARY
        // 카드 메타 emit, CSS :752), :2090-2158(dialog-title/text/field/textbutton/menu-item/
        // snackbar, OVERLAYS `dialogsAndOverlays()`)
        "card-meta" to MachineVerifiedExemption(
            reason = "LIBRARY 카드 메타 — GEO static 스코프(D59), 엔진 검증 스코프 밖(C2 세로 잔여 갭)"
        ) { html ->
            geoStaticModeLiteralPresent(html) &&
                classInstancesConfinedToStageGroup(html, "card-meta", "stage--group-library") &&
                classInstancesSectionModeStatic(html, "card-meta")
        },
        "dialog-title" to MachineVerifiedExemption(
            reason = "OVERLAYS 다이얼로그 — GEO static 스코프(D59), 엔진 검증 스코프 밖(C2 세로 잔여 갭)"
        ) { html ->
            geoStaticModeLiteralPresent(html) &&
                classInstancesConfinedToOverlaysStage(html, "dialog-title") &&
                classInstancesSectionModeStatic(html, "dialog-title")
        },
        "dialog-text" to MachineVerifiedExemption(
            reason = "OVERLAYS 다이얼로그 본문 — GEO static 스코프(D59), 엔진 검증 스코프 밖(C2 세로 잔여 갭)"
        ) { html ->
            geoStaticModeLiteralPresent(html) &&
                classInstancesConfinedToOverlaysStage(html, "dialog-text") &&
                classInstancesSectionModeStatic(html, "dialog-text")
        },
        "dialog-field" to MachineVerifiedExemption(
            reason = "OVERLAYS 다이얼로그 입력 필드 — GEO static 스코프(D59), 엔진 검증 스코프 밖(C2 세로 잔여 갭)"
        ) { html ->
            geoStaticModeLiteralPresent(html) &&
                classInstancesConfinedToOverlaysStage(html, "dialog-field") &&
                classInstancesSectionModeStatic(html, "dialog-field")
        },
        "textbutton" to MachineVerifiedExemption(
            reason = "OVERLAYS 다이얼로그 버튼 — GEO static 스코프(D59), 엔진 검증 스코프 밖(C2 세로 잔여 갭)"
        ) { html ->
            geoStaticModeLiteralPresent(html) &&
                classInstancesConfinedToOverlaysStage(html, "textbutton") &&
                classInstancesSectionModeStatic(html, "textbutton")
        },
        "menu-item" to MachineVerifiedExemption(
            reason = "OVERLAYS 선택 element 컨텍스트 메뉴 — GEO static 스코프(D59), 엔진 검증 스코프 밖(C2 세로 잔여 갭)"
        ) { html ->
            geoStaticModeLiteralPresent(html) &&
                classInstancesConfinedToOverlaysStage(html, "menu-item") &&
                classInstancesSectionModeStatic(html, "menu-item")
        },
        "snackbar" to MachineVerifiedExemption(
            reason = "OVERLAYS Snackbar — GEO static 스코프(D59), 엔진 검증 스코프 밖(C2 세로 잔여 갭)"
        ) { html ->
            geoStaticModeLiteralPresent(html) &&
                classInstancesConfinedToOverlaysStage(html, "snackbar") &&
                classInstancesSectionModeStatic(html, "snackbar")
        },
        // (ii) 아이콘 글리프 — font-size 가 typescale CSS 변수가 아니라 리터럴 px(코드 실측)
        "canvas" to MachineVerifiedExemption(
            reason = "font-size 18px 리터럴(플레이스홀더 글리프, D60 비대상 — 대응 실 텍스트 없음)"
        ) { html -> chromeCssRules(html).filter { it.className == "canvas" }.let { it.isNotEmpty() && it.all { r -> ruleBodyHasLiteralPxFontSize(r.body) } } },
        "icon-btn" to MachineVerifiedExemption(
            reason = "font-size 16px 리터럴(아이콘 글리프 크기)"
        ) { html -> chromeCssRules(html).filter { it.className == "icon-btn" }.let { it.isNotEmpty() && it.all { r -> ruleBodyHasLiteralPxFontSize(r.body) } } },
        "swatch" to MachineVerifiedExemption(
            reason = "font-size 14px 리터럴(선택 체크마크 글리프 크기)"
        ) { html -> chromeCssRules(html).filter { it.className == "swatch" }.let { it.isNotEmpty() && it.all { r -> ruleBodyHasLiteralPxFontSize(r.body) } } },
        "fab" to MachineVerifiedExemption(
            reason = "font-size 28px 리터럴(FAB '+' 글리프 크기)"
        ) { html -> chromeCssRules(html).filter { it.className == "fab" }.let { it.isNotEmpty() && it.all { r -> ruleBodyHasLiteralPxFontSize(r.body) } } },
        // (iii) 단일 불변 콘텐츠
        "thumb-page" to MachineVerifiedExemption(
            reason = "editorShell 페이지 번호 — 항상 단일 숫자(\"1\"~\"3\") 콘텐츠라 폭 여유상 " +
                "어떤 fs 에서도 2줄 wrap 대상이 아니다(구조적으로 불변, census 비대상)"
        ) { html -> classInstancesHaveSingleDigitContent(html, "thumb-page") },
        // (iv) 뷰어 메타 오버레이
        "badge" to MachineVerifiedExemption(
            reason = "font-size 13px 리터럴 — 밀도/fs 주석용 뷰어 메타 배지(`DesignPreviewChromeMockupGenerator.kt:536-539`), " +
                "실 UI 콘텐츠가 아니라 뷰어 도구 오버레이(뷰어 emit 블록 유래·콘텐츠 스테이지 DOM 밖)라 " +
                "스테이지 콘텐츠 census 스코프 밖(스테이지 1건당 정확히 1개)"
        ) { html ->
            chromeCssRules(html).filter { it.className == "badge" }.let { it.isNotEmpty() && it.all { r -> ruleBodyHasLiteralPxFontSize(r.body) } } &&
                classInstanceCountEqualsDensityTaggedSectionCount(html, "badge") &&
                badgeIsFirstStageChild(html, "badge")
        }
    )

    @Test
    fun `축① 폐쇄 면제 — 면제 class 마다 커밋본에 실 인스턴스가 1건 이상 존재하고 기계 검증 술어를 통과한다`() {
        for ((cls, exemption) in EXEMPT_CLASSES) {
            val instanceCount = Regex("""class="[^"]*\bchrome-$cls\b[^"]*"""").findAll(committedHtml).count()
            assertWithMessage("면제 class 'chrome-$cls' 의 커밋본 인스턴스가 0건이다 — 면제가 vacuous 하다")
                .that(instanceCount).isAtLeast(1)
            assertWithMessage("면제 사유 '$cls' 기계 검증 실패 — ${exemption.reason}")
                .that(exemption.verify(committedHtml)).isTrue()
        }
    }

    // ===== 자기검증 RED — 면제 술어 위장 주입에도 실제로 잡는다(D76=B) =====

    @Test
    fun `자기검증 RED — static 스코프 class 인스턴스를 다른 스테이지 그룹으로 위장 이동하면 classInstancesConfinedToStageGroup 이 검출한다`() {
        val fabricated = "<section class=\"stage stage--group-toolbar\">" +
            "<div class=\"chrome-card-meta\" style=\"top:0px;\">x</div></section>"
        assertWithMessage(
            "card-meta 인스턴스를 toolbar 그룹으로 위장 이동해도 classInstancesConfinedToStageGroup 이 검출하지 못했다(자기검증 실패)"
        ).that(classInstancesConfinedToStageGroup(fabricated, "card-meta", "stage--group-library")).isFalse()
    }

    @Test
    fun `사전조건 — GEO 섹션 mode 가 실제로 static 이면 classInstancesSectionModeStatic 이 참을 반환한다`() {
        val fabricatedHtml = "<section class=\"stage stage--light stage--group-library stage--ds-280\">" +
            "<div class=\"chrome-card-meta\" style=\"top:0px;\">x</div></section>" +
            "<section class=\"stage stage--dark stage--group-library stage--ds-280\">" +
            "<div class=\"chrome-card-meta\" style=\"top:0px;\">x</div></section>"
        val engineBlockText = "var GEO = {\"sections\":[{\"mode\":\"static\"}]};"
        RhinoGeometryEngineBridge.withEngine(engineBlockText = engineBlockText) { bridge ->
            assertThat(classInstancesSectionModeStatic(fabricatedHtml, "card-meta", bridge)).isTrue()
        }
    }

    @Test
    fun `자기검증 RED — GEO 섹션 mode 가 static 이 아닌데 card-meta 를 담으면 classInstancesSectionModeStatic 이 검출한다`() {
        val fabricatedHtml = "<section class=\"stage stage--light stage--group-library stage--ds-280\">" +
            "<div class=\"chrome-card-meta\" style=\"top:0px;\">x</div></section>" +
            "<section class=\"stage stage--dark stage--group-library stage--ds-280\">" +
            "<div class=\"chrome-card-meta\" style=\"top:0px;\">x</div></section>"
        // stageIndex 0·1 이 모두 sectionIndex = stageIndex/2 = 0 으로 사상되므로, 그 유일한
        // GEO 섹션의 mode 를 비-static 으로 위장하면 두 인스턴스 모두 static 판정에서 빠져야 한다.
        val forgedEngineBlockText = "var GEO = {\"sections\":[{\"mode\":\"toolbarPanel\"}]};"
        RhinoGeometryEngineBridge.withEngine(engineBlockText = forgedEngineBlockText) { bridge ->
            assertWithMessage(
                "GEO section[0].mode 가 toolbarPanel(비-static) 인데도 classInstancesSectionModeStatic 이 " +
                    "card-meta 인스턴스를 static 으로 오판정했다(자기검증 실패)"
            ).that(classInstancesSectionModeStatic(fabricatedHtml, "card-meta", bridge)).isFalse()
        }
    }

    @Test
    fun `자기검증 RED — px 리터럴 규칙에 typescale var 참조를 위장 주입하면 ruleBodyHasLiteralPxFontSize 가 검출한다`() {
        val normal = "font-size: 16px; color: red;"
        assertWithMessage("사전조건 — 정상 px 리터럴 규칙은 참이어야 한다").that(ruleBodyHasLiteralPxFontSize(normal)).isTrue()

        val corrupted = "font-size: 16px; color: var(--md-sys-typescale-label-large-size);"
        assertWithMessage("var 참조 위장 주입에도 ruleBodyHasLiteralPxFontSize 가 검출하지 못했다(자기검증 실패)")
            .that(ruleBodyHasLiteralPxFontSize(corrupted)).isFalse()
    }

    @Test
    fun `자기검증 RED — thumb-page 콘텐츠를 두 글자로 위장 주입하면 classInstancesHaveSingleDigitContent 가 검출한다`() {
        val fabricated = "<div class=\"chrome-thumb-page\" style=\"top:0px;\">12</div>"
        assertWithMessage("두 글자 위장 주입에도 classInstancesHaveSingleDigitContent 가 검출하지 못했다(자기검증 실패)")
            .that(classInstancesHaveSingleDigitContent(fabricated, "thumb-page")).isFalse()
    }

    /**
     * 자기검증 RED — 손조립 최소 HTML(`<section>` 2개 + `<div>` 1개)이 아니라, **커밋
     * 산출물 자체에서 badge div 1건을 실제로 제거**해 위장한다. 손조립 스니펫은 실 문서의
     * 복잡도(다른 class 를 함께 보유한 stage-heading·중첩 div·개행 등)를 전혀 반영하지 않아,
     * 판정 함수가 실 문서 형태에서는 다르게 동작할 사각을 남길 수 있다 — 실경로(커밋 HTML →
     * 위장 주입)를 통과한 데이터로 검출력을 증명한다.
     */
    @Test
    fun `자기검증 RED — 커밋 산출물에서 badge 인스턴스 1건을 실제로 제거하면 classInstanceCountEqualsDensityTaggedSectionCount 가 검출한다`() {
        assertWithMessage("사전조건 — 커밋본은 정상 상태에서 위반이 없어야 한다")
            .that(classInstanceCountEqualsDensityTaggedSectionCount(committedHtml, "badge")).isTrue()

        val badgeInstancePattern = Regex("""<div class="chrome-badge"[^>]*>.*?</div>""")
        val originalCount = badgeInstancePattern.findAll(committedHtml).count()
        val corrupted = committedHtml.replaceFirst(badgeInstancePattern, "")
        assertWithMessage("사전조건 — 실제로 badge 인스턴스 1건이 제거됐어야 한다")
            .that(badgeInstancePattern.findAll(corrupted).count()).isEqualTo(originalCount - 1)

        assertWithMessage(
            "커밋 산출물에서 badge 1건 실제 제거 위장 주입에도 classInstanceCountEqualsDensityTaggedSectionCount 가 " +
                "검출하지 못했다(자기검증 실패)"
        ).that(classInstanceCountEqualsDensityTaggedSectionCount(corrupted, "badge")).isFalse()
    }

    /**
     * 자기검증 RED — [badgeIsFirstStageChild] 도 동일하게 커밋 산출물의 실 badge div 를
     * 제거해 위장한다. badge 가 사라지면 그 스테이지의 첫 최상위 div 가 콘텐츠 div 로
     * 바뀌므로("뷰어 도구 오버레이가 콘텐츠 DOM 밖에 있다"는 주장이 깨진 상태), 판정이
     * `false` 로 전환돼야 한다.
     */
    @Test
    fun `자기검증 RED — 커밋 산출물에서 badge 인스턴스 1건을 실제로 제거하면 badgeIsFirstStageChild 가 검출한다`() {
        assertWithMessage("사전조건 — 커밋본은 정상 상태에서 badge 가 각 스테이지의 첫 자식이어야 한다")
            .that(badgeIsFirstStageChild(committedHtml, "badge")).isTrue()

        val badgeInstancePattern = Regex("""<div class="chrome-badge"[^>]*>.*?</div>""")
        val corrupted = committedHtml.replaceFirst(badgeInstancePattern, "")

        assertWithMessage(
            "커밋 산출물에서 첫 badge 실제 제거 위장 주입에도 badgeIsFirstStageChild 가 검출하지 못했다(자기검증 실패)"
        ).that(badgeIsFirstStageChild(corrupted, "badge")).isFalse()
    }

    // ===== 축② — containment 합성, 요소 단위 세로 재무장(D75=B) + 가로 CT-3 위임 =====

    // 밀도별 패널 세로 예산은 DS5b 와 공유하는 단일 정의 [EDITOR_PANEL_HEIGHT_DP_TABLE]
    // (GeometryEngineTestSupport.kt) 를 소비한다 — 동일 판정 기준 값의 이원 보유 drift 차단.

    private val committedStages: List<PreviewHtmlBoxParser.StageBoxes> by lazy { PreviewHtmlBoxParser.parse(committedHtml) }

    /**
     * [sectionIndex](GEO `bridge.sections` 서수 — 밀도-major/변형-minor, 60항목)의 `.chrome-toolbar`
     * 패널 박스 — html 은 변형마다 Light/Dark 쌍으로 emit 되므로(`stagePair`) chrome 스테이지
     * 인덱스는 `sectionIndex * 2`(Light 대표, 기하는 테마 무관이라 어느 쪽을 골라도 같다).
     * [PreviewHtmlBoxParser.Box.children] 은 이 패널의 직속 positioned 자식을 문서 순서 그대로
     * 담으므로, [RowElement.ordinal]("panelEl.children[ordinal]" 로 해석) 이 이 목록의 인덱스와
     * 정확히 대응한다.
     */
    private fun toolbarPanelBoxFor(sectionIndex: Int): PreviewHtmlBoxParser.Box {
        val chromeStages = committedStages.filter { it.isChrome }
        val stage = chromeStages[sectionIndex * 2]
        return stage.rootBoxes.first { "chrome-toolbar" in it.classes }
    }

    /**
     * [computedEl] 의 요소 높이(px) — `r`/`t:<role>` 요소는 compute 산출([JsComputedElement.height])
     * 을 그대로, `n`(top 만 재기입, 높이 fs-불변) 요소는 [panelBox] 직속 자식 중
     * [JsComputedElement.o] 서수 위치의 커밋 fs=1.0 인라인 height([PreviewHtmlBoxParser] 실측)
     * 를 합성한다 — [ElementHeightMode.None] 의 "emit 시점 값이 fs 와 무관하게 유지된다"는
     * 의미론을 이 지점이 실현한다.
     */
    private fun resolvedElementHeightPx(computedEl: JsComputedElement, panelBox: PreviewHtmlBoxParser.Box): Double =
        computedEl.height ?: run {
            val box = panelBox.children.getOrNull(computedEl.o)
                ?: error("서수 ${computedEl.o} 의 committed box 를 panelBox 직속 자식에서 찾지 못했다(n 모드 높이 합성 실패)")
            requireNotNull(box.geometry.height) {
                "서수 ${computedEl.o} committed box 에 height 가 없다(n 모드 높이 합성 실패)"
            }
        }

    /**
     * [computedEl] 의 top + [heightPx] 가 [budgetPx] 를 넘으면 위반 메시지, 아니면 `null`.
     * **정밀도 혼합 tolerance** — `r`/`t` 요소([computedEl.height] non-null, compute
     * full precision 산출)는 기존 여유 0.01 을, `n` 요소([computedEl.height] null, [resolvedElementHeightPx]
     * 의 파서 실측 경로 — formatPx 2자리 반올림, ±0.005)는 반올림 상계를 더한 [NESTED_SYNTH_EPS]
     * (0.015)를 쓴다. 실검사와 자기검증 RED(아래)가 공유하는 유일한 판정 지점이다.
     */
    private fun elementOverBudgetViolation(where: String, computedEl: JsComputedElement, heightPx: Double, budgetPx: Double): String? {
        val eps = if (computedEl.height != null) 0.01 else NESTED_SYNTH_EPS
        return if (computedEl.top + heightPx > budgetPx + eps) {
            "$where top+height=${computedEl.top + heightPx} budget=$budgetPx"
        } else {
            null
        }
    }

    /**
     * 축② 세로 — `compute()` 45조합(toolbarPanel 스코프)의 각 (밀도,fs) 조합에서, 그 조합의
     * chainBottom(마지막 행 top+height+gap)이 패널 예산을 넘지 않으면 그 조합의 **전 요소**가
     * top+height ≤ 예산 을 충족해야 하고, chainBottom 이 예산을 넘으면(실재 overflow 미러, D69)
     * 그 조합은 조건부 면제된다(D75=B — 판정 단위를 행에서 요소로 재무장). elementTop 은 compute
     * 산출([JsComputedElement.top], `y+dy` 합성)이라 dy>0 요소의 개별 위반을 이 축이 처음으로
     * 본다 — 재무장 전에는 행 top+height(그 행의 모든 요소가 공유하는 대푯값)만 검사해, dy>0
     * 요소가 행 자체보다 아래로 삐져나오는 결함이 구조적으로 검출 불가였다. 가로(x/width)는 이
     * 산식의 산출 대상이 아니므로(compute 는 top/height 만 산출, 가로 축 동결) 새 검출 표면이
     * 아니다 — fs 불변인 커밋 x/width 좌표의 containment 는 이미
     * `DesignPreviewContainmentGateTest`(CT-3)가 봉인한다(위임, 재검사 없음).
     */
    @Test
    fun `축② 세로 요소 단위 — compute 45조합에서 예산 내 조합은 전 요소가 top+height 를 넘지 않는다`() {
        RhinoGeometryEngineBridge.withEngine { bridge ->
            val sections = bridge.sections
            val violations = mutableListOf<String>()
            var checkedCombos = 0
            var exemptCombos = 0
            var checkedElements = 0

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

                    val panelBox = toolbarPanelBoxFor(sectionIndex)
                    rows.forEachIndexed { rowIndex, row ->
                        val computedRow = computedSection.rows[rowIndex]
                        // switchRow 의 4요소는 'm'="s"(SwitchRowSpecial) — computeRowElements 가
                        // 스킵하고(row.els 인덱스와 computedRow.els 가 정렬되지 않는다) entry.
                        // titleTop/subTop(compute 산출, full precision)·trackTop/thumbTop(top 만
                        // 산출, 자기 고정 폭 유지 — 'n' 모드와 동형)으로 별도 노출된다. 4요소를
                        // 각각 합성 [JsComputedElement] 로 감싸 [resolvedElementHeightPx]/
                        // [elementOverBudgetViolation] 을 그대로 재사용한다(분기 중복 없음).
                        val computedByOrdinal = computedRow.els.associateBy { it.o }
                        row.els.forEachIndexed { elIndex, jsEl ->
                            val computedEl = if (row.k == "switchRow") {
                                when (elIndex) {
                                    0 -> JsComputedElement(o = jsEl.o, top = requireNotNull(computedRow.titleTop), height = computedRow.titleH)
                                    1 -> JsComputedElement(o = jsEl.o, top = requireNotNull(computedRow.subTop), height = computedRow.subH)
                                    2 -> JsComputedElement(o = jsEl.o, top = requireNotNull(computedRow.trackTop), height = null)
                                    else -> JsComputedElement(o = jsEl.o, top = requireNotNull(computedRow.thumbTop), height = null)
                                }
                            } else {
                                requireNotNull(computedByOrdinal[jsEl.o]) {
                                    "fs=$fsToken section=$sectionIndex row=$rowIndex(${row.k}) el=$elIndex(o=${jsEl.o}) " +
                                        "— compute els 산출에 이 서수가 없다"
                                }
                            }
                            checkedElements++
                            val heightPx = resolvedElementHeightPx(computedEl, panelBox)
                            val where = "fs=$fsToken section=$sectionIndex row=$rowIndex(${row.k}) el=$elIndex(o=${jsEl.o})"
                            elementOverBudgetViolation(where, computedEl, heightPx, budgetPx)?.let { violations += it }
                        }
                    }
                }
            }

            assertWithMessage(
                "축② 세로 요소 단위 containment 위반(chainBottom 예산 내인데 개별 요소가 예산을 넘음) " +
                    "${violations.size}건:\n${violations.take(10).joinToString("\n")}"
            ).that(violations).isEmpty()

            assertWithMessage("축② 검사 조합 수가 정확 총량 pin(405 = 45섹션 x fs 9) 과 다르다")
                .that(checkedCombos).isEqualTo(405)
            assertWithMessage(
                "축② chainBottom 초과 면제 조합 수가 정확 등호 pin($EXPECTED_AXIS2_EXEMPT_COMBO_COUNT) 과 다르다 — " +
                    "면제가 늘면 요소 검사 커버리지가 그만큼 잠식되므로 무음 증가를 허용하지 않는다"
            ).that(exemptCombos).isEqualTo(EXPECTED_AXIS2_EXEMPT_COMBO_COUNT)
            assertWithMessage("축② 검사 요소 수가 정확 총량 pin($EXPECTED_AXIS2_CHECKED_ELEMENT_COUNT) 과 다르다 — 스코프 축소")
                .that(checkedElements).isEqualTo(EXPECTED_AXIS2_CHECKED_ELEMENT_COUNT)
        }
    }

    /**
     * 자기검증 RED — 손조립 `JsComputedElement(o=3, top=500.0, height=40.0)` 대신, 커밋
     * 산출물을 실 `RhinoGeometryEngineBridge` 로 compute() 한 **실 요소**(top 은 실 산출,
     * `o` 는 실 서수)에 과대 높이를 주입해도 [elementOverBudgetViolation] 이 여전히 잡는지
     * 확인한다 — 실경로(committed HTML → 실 파서 → 실 compute)를 통과한 데이터 위에 위장을
     * 얹어야, 손조립 값이 우연히 실 데이터 형태를 벗어나 판정 함수의 실제 사용 조건과 어긋나는
     * 사각을 남기지 않는다.
     */
    @Test
    fun `자기검증 RED — 실 compute 산출 요소를 과대 높이로 위장 주입하면 elementOverBudgetViolation 이 검출한다`() {
        RhinoGeometryEngineBridge.withEngine { bridge ->
            val sections = bridge.sections
            val sectionIndex = sections.indexOfFirst { it.mode == "toolbarPanel" }
            assertWithMessage("toolbarPanel 섹션을 찾지 못했다 — 자기검증 기준선 성립 불가").that(sectionIndex).isAtLeast(0)
            val densityIndex = sectionIndex / DesignPreviewChromeMockupGenerator.ChromeStageVariant.entries.size
            val profile = DesignPreviewProfile.DISPLAY_PROFILES[densityIndex]
            val budgetPx = EDITOR_PANEL_HEIGHT_DP_TABLE.getValue(profile.densityDpi) * profile.scalePxPerDp

            val computed = bridge.compute(DesignPreviewProfile.BASE_FONT_SCALE.toFontScaleToken())
            val computedSection = requireNotNull(computed[sectionIndex])
            val row = requireNotNull(sections[sectionIndex].rows).first()
            val computedRow = computedSection.rows.first()
            val jsEl = row.els.first()
            val computedEl = requireNotNull(computedRow.els.firstOrNull { it.o == jsEl.o }) {
                "compute els 산출에 서수 ${jsEl.o} 가 없다 — 자기검증 기준선 성립 불가"
            }

            val panelBox = toolbarPanelBoxFor(sectionIndex)
            val heightPx = resolvedElementHeightPx(computedEl, panelBox)
            assertWithMessage("사전조건 — 실 compute 산출 요소는 정상 상태에서 위반이 없어야 한다")
                .that(elementOverBudgetViolation("사전조건", computedEl, heightPx, budgetPx)).isNull()

            val corruptedHeightPx = heightPx + budgetPx
            val violation = elementOverBudgetViolation("위장", computedEl, corruptedHeightPx, budgetPx)
            assertWithMessage("과대 높이 위장 주입에도 elementOverBudgetViolation 이 위반을 검출하지 못했다(자기검증 실패)")
                .that(violation).isNotNull()
        }
    }

    /**
     * 축② 중첩 셀 항등 pin(D75=B) — cellBottom = 컨테이너 top + rh ≡ 행 bottom(구성
     * 항등, 엔진 `computeRowElements` 가 kid.height 와 entry.height 를 동일 `rh*section.s` 로
     * 산출)이므로, 별도 예산 검사 대신 [JsComputedNestedCell.height] 가 소속 행의
     * [JsComputedRow.height] 와 정확히 같다는 항등 pin 1건으로 계상한다 — D74=A 가 만든 셀
     * 수치 표면 위의 최소 충분 검사다.
     *
     * **오라클 지위 공시**(EN-1 kids 축 동형 관례, `DesignPreviewGeometryEngineParityGateTest.kt:31-40`) —
     * 이 pin 은 compute 산출 내부의 구성 항등 확인이라 신규 검출력 0 에 수렴한다. 실검출
     * (오사상·top 오염·복원 실패)은 EN-4 kids DOM zip 과 EN-8 왕복 witness 가 담당한다 — 검출
     * 표면으로 오독 금지.
     */
    @Test
    fun `축② 중첩 셀 항등 — kids 높이가 소속 행 높이와 정확히 같다`() {
        RhinoGeometryEngineBridge.withEngine { bridge ->
            val sections = bridge.sections
            var checkedKids = 0
            for (fs in DesignPreviewProfile.FONT_SCALES) {
                val computed = bridge.compute(fs.toFontScaleToken())
                for ((sectionIndex, section) in sections.withIndex()) {
                    if (section.mode != "toolbarPanel") continue
                    val computedSection = requireNotNull(computed[sectionIndex])
                    computedSection.rows.forEach { row ->
                        row.els.forEach { el ->
                            el.kids.forEach { kid ->
                                assertWithMessage("section=$sectionIndex kid(ci=${kid.ci}) height 가 행 height 와 다르다")
                                    .that(kid.height).isEqualTo(row.height)
                                checkedKids++
                            }
                        }
                    }
                }
            }
            assertWithMessage("축② 중첩 셀 항등 검사 수가 정확 총량 pin($EXPECTED_AXIS2_KID_IDENTITY_COUNT) 과 다르다")
                .that(checkedKids).isEqualTo(EXPECTED_AXIS2_KID_IDENTITY_COUNT)
        }
    }

    private companion object {
        /**
         * [checkedElements] 정확 총량 pin — census 범위([allChromeCensusRecords] 수집 컨테이너
         * 8종) 축소를 봉인한다. 성격은 실행 결과 pin(emit 실행 결과의 그대로의 기록)이며,
         * census 구성이 바뀌면 의식적 재확인 대상이다. kind 별 구성(census 실측 합산):
         * label 25 + shapeGridRow 12 + textFieldGridRow 4 + textFieldGridLabelRow 4 + valueRow 6 + dropdown 5 +
         * outlinedButton 5 + switchRow 4(제목/설명 × 2행) + tab 4 + libraryEmptyTitle/Subtitle
         * 2 = 71(패널-직속) + segmented 중첩 셀 20(draw 4 + layout 2 + layoutCustom 2 +
         * insertDefault 6 + insertImage 6) = 91.
         */
        const val EXPECTED_COVERED_ELEMENT_COUNT = 91

        /**
         * [elementOverBudgetViolation] 의 `n` 모드(파서 실측 합성 높이) tolerance — 기존 축②
         * 여유 0.01([computedEl.top]+`r`/`t` compute full precision height 대조 여유)에
         * [resolvedElementHeightPx] 의 파서 실측 formatPx 2자리 반올림 상계(±0.005)를 더한 값.
         */
        const val NESTED_SYNTH_EPS = 0.015

        /**
         * 축② 요소 단위 검사([checkedElements]) 정확 총량 pin — 실행 결과 그대로 옮겨 적은 값
         * (fs 9 종 × 45조합 중 chainBottom 예산 내 조합의 등록 요소 총합).
         *
         * 이 값은 **조합 단위 면제와 반비례**한다 — 순회는 `chainBottom > 예산` 인 조합을 통째로
         * 건너뛰므로, 콘텐츠가 자라 예산을 넘는 조합이 늘면 검사 요소 수가 그만큼 줄어든다.
         * 즉 이 pin 의 감소는 등록 요소가 사라진 것이 아니라 **커버리지 잠식**의 신호다(등록
         * 요소 총량은 [EXPECTED_COVERED_ELEMENT_COUNT] 가 별도로 pin 한다). 그 잠식이 무음으로
         * 누적되지 않도록 면제 조합 수([EXPECTED_AXIS2_EXEMPT_COMBO_COUNT])도 정확 등호로 함께
         * 고정한다.
         *
         * 손계산 유도가 아니라 실행 결과 자체가 SSoT 다 — 조합별 예산 초과 여부는 fs·밀도·변형에
         * 따라 갈린다. `textFieldGrid()` 의 label/field 2행 분해(그리드 행당 field top +25.376dp,
         * 체인 종단 +50.752dp)로 LAYOUT 사용자 정의 여백 변형의 chainBottom 이 자라 예산 초과
         * 조합이 4개 늘고(146 → 150) 검사 요소 수는 6266 → 6202 로 줄었다. [EDITOR_PANEL_HEIGHT_DP_TABLE]
         * 가 의도 상태 파생값(`logicalHeightDp − appBarBandDp`)으로 이동해 밀도별 예산이 줄면서
         * 면제 조합이 다시 14개 늘고(150 → 164) 검사 요소 수는 6202 → 5701 로 줄었다.
         */
        const val EXPECTED_AXIS2_CHECKED_ELEMENT_COUNT = 5701

        /**
         * 축② 조합 단위 면제([exemptCombos]) 정확 총량 pin — `chainBottom` 이 패널 예산을 넘어
         * 요소 검사에서 통째로 빠지는 조합 수다. 하한(`isAtLeast(1)`)만 두면 면제가 늘어나는
         * 방향(= 검사 커버리지가 줄어드는 방향)이 무음 통과하므로 정확 등호로 고정한다.
         */
        const val EXPECTED_AXIS2_EXEMPT_COMBO_COUNT = 164

        /** 축② 중첩 셀 항등 검사([checkedKids]) 정확 총량 pin — GEO census 170셀 × fs 9. */
        const val EXPECTED_AXIS2_KID_IDENTITY_COUNT = 170 * 9
    }
}
