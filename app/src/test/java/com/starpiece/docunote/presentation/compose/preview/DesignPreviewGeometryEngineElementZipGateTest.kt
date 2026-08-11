package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * EN-4 확장(els 전수 fs=1.0 zip) — `apply()` 의 실 재기입 데이터인 [JsRow.els](서수 `o` +
 * `dy` + heightMode 태그) **전수**를 커밋 fs=1.0 실 DOM 인라인 리터럴에 앵커한다. addr 축소
 * 노출분만 zip 하는 `DesignPreviewGeometryEngineManifestGateTest`(EN-4)/
 * `DesignPreviewGeometryEngineBaseEquivalenceGateTest`(EN-6) 와 달리, addr 미노출 행
 * (label/valueRow/divider/스와치/아이콘 버튼/슬라이더/shapeGrid/textFieldGrid)의 등록 요소와
 * switchRow 4요소까지 빠짐없이 대조한다.
 *
 * # 왜 [DomStubTreeParser] 인가 — 파서 비의존 축
 *
 * [PreviewHtmlBoxParser] 는 positioned 자식만 담고 in-flow 래퍼를 투과시키는 근사라, 그
 * 파서를 다시 truth 로 삼으면 "파서 전제를 파서로 검증"하는 자기 대조가 된다. 이 게이트는
 * 실 브라우저 `Element.children` 과 동일한 서수 공간(`<br>` 포함, 투과 없음)을 보존하는
 * [DomStubTreeParser] 로 커밋 마크업을 독립 파싱한다 — `chrome-toolbar` 직속 자식 총수가 GEO
 * 등록 총수와 같음(전역 동등의 파서 비의존 판)과, `els[].o` 서수 위치의 실 요소 값이
 * `compute(100)` 산출과 formatPx 동등임(zip)을 함께 봉인한다.
 *
 * # 검출 논거 — replica 가 아니다
 *
 * 기대값의 한 변은 **커밋 DOM 인라인 리터럴**(emit 실행의 결과물, compute 경로 미경유)이다.
 * 따라서 (a) 미주소 행의 compute rowTop 이 emit 누적과 어긋나는 drift, (b) `els[].o` 서수
 * 오정렬(총수를 보존하는 행 내부 순서 뒤바뀜 포함 — 서수가 밀리면 엉뚱한 요소의 top 과
 * 대조되어 즉시 RED), (c) emit 산식과 별도로 재유도된 dy 등록값의 drift 를 모두 실 DOM
 * 대조로 검출한다. dy 가 emit 지역변수에서 그대로 기록된 요소는 이 대조가 구성상 성립하는데,
 * 그 항등성 자체가 "등록値는 emit 이 단일 원천"이라는 SSoT 계약의 기계 확인이다.
 *
 * # centeredBlock 직속 자식 구성 pin
 *
 * `stagePair` 의 badge, `statusBar`, `libraryAppBar` 래퍼(셋 다 recorder 미등록)가 등록 3행
 * (icon/title/subtitle) 앞에, `chrome-fab` 이 뒤에 온다 — 생성기의 서수 오프셋 상수
 * (3 = badge + statusbar + appbar)가 근거하는 실 DOM 구성 `[badge, statusbar, appbar, icon, title, sub,
 * fab]` 을 여기서 직접 pin 해, "래퍼 N개 투과 == 래퍼 N슬롯" 우연 일치 논증(EN-6 KDoc)을 기계
 * 단언으로 대체한다.
 */
class DesignPreviewGeometryEngineElementZipGateTest {

    private val stubRoot: DomStubTreeParser.DomStubNode by lazy {
        DomStubTreeParser.parseBody(GeometryEngineBlockExtractor.committedHtml())
    }

    private fun collectByClass(
        node: DomStubTreeParser.DomStubNode,
        cls: String,
        out: MutableList<DomStubTreeParser.DomStubNode>
    ) {
        for (child in node.children) {
            if (cls in child.classes) out += child
            collectByClass(child, cls, out)
        }
    }

    /** [root] 후손 중 class 토큰 [cls] 를 보유한 노드 전수(문서 순서) — 스텁 `getElementsByClassName` 과 동일 의미. */
    private fun allByClass(root: DomStubTreeParser.DomStubNode, cls: String): List<DomStubTreeParser.DomStubNode> =
        mutableListOf<DomStubTreeParser.DomStubNode>().also { collectByClass(root, cls, it) }

    @Test
    fun `EN-4 확장 els 전수 zip — 전 등록 요소의 커밋 fs=1_0 인라인 top(및 height)이 compute(100) 과 formatPx 동등이고 직속 자식 총수가 등록 총수와 같다`() {
        val chromeRoot = allByClass(stubRoot, "viewer-chrome").single()
        val stages = allByClass(chromeRoot, "stage")
        assertWithMessage("chrome stage 수가 120(밀도5 x 변형12 x Light/Dark2) 이 아니다")
            .that(stages).hasSize(120)

        RhinoGeometryEngineBridge.withEngine { bridge ->
            val sections = bridge.sections
            val computed100 = bridge.compute(100)
            var checkedElements = 0

            for (s in stages.indices) {
                val sectionIndex = s / 2
                val section = sections[sectionIndex]
                if (section.mode == "static") continue
                val computedSection = requireNotNull(computed100[sectionIndex])
                val rows = requireNotNull(section.rows)

                val panel: DomStubTreeParser.DomStubNode
                if (section.mode == "toolbarPanel") {
                    panel = allByClass(stages[s], "chrome-toolbar").single()
                    // 파서 비의존 전역 동등 — 실 DOM children 서수 공간 기준(래퍼 투과 없음).
                    val registered = (section.tabs?.sumOf { it.n } ?: 0) + rows.sumOf { it.n }
                    assertWithMessage(
                        "stage=$s GEO 등록 요소 총수($registered) 가 실 DOM chrome-toolbar 직속 자식 수" +
                            "(${panel.children.size}, DomStubTreeParser) 와 다르다 — 서수의 브라우저 대리성 붕괴"
                    ).that(registered).isEqualTo(panel.children.size)
                } else {
                    panel = stages[s]
                    assertWithMessage("stage=$s centeredBlock 실 DOM 직속 자식 수가 7이 아니다")
                        .that(panel.children).hasSize(7)
                    val expectedClasses = listOf(
                        "chrome-badge", "chrome-statusbar", "chrome-appbar", "chrome-empty-icon",
                        "chrome-value", "chrome-sublabel", "chrome-fab"
                    )
                    expectedClasses.forEachIndexed { index, cls ->
                        assertWithMessage("stage=$s centeredBlock 직속 자식[$index] 이 $cls 가 아니다")
                            .that(panel.children[index].classes).contains(cls)
                    }
                }

                rows.forEachIndexed { rowIndex, row ->
                    val entry = computedSection.rows[rowIndex]
                    val computedByOrdinal = entry.els.associateBy { it.o }
                    row.els.forEachIndexed { k, el ->
                        val where = "stage=$s row=$rowIndex(${row.k}) el=$k o=${el.o}"
                        val node = panel.children[el.o]
                        val expectedTop: Double
                        val expectedHeight: Double?
                        if (row.k == "switchRow") {
                            expectedTop = when (k) {
                                0 -> requireNotNull(entry.titleTop)
                                1 -> requireNotNull(entry.subTop)
                                2 -> requireNotNull(entry.trackTop)
                                else -> requireNotNull(entry.thumbTop)
                            }
                            expectedHeight = when (k) {
                                0 -> entry.titleH
                                1 -> entry.subH
                                else -> null // track/thumb 는 자기 고정 높이 유지(top 만 재기입 대상)
                            }
                        } else {
                            val ce = requireNotNull(computedByOrdinal[el.o]) {
                                "$where — compute(100) els 산출에 이 서수가 없다"
                            }
                            expectedTop = ce.top
                            expectedHeight = ce.height
                        }

                        assertWithMessage("$where 커밋 인라인 top 이 없다(빈 문자열) — 서수 오정렬 신호")
                            .that(node.styleTop).isNotEmpty()
                        assertWithMessage("$where 커밋 인라인 top 불일치")
                            .that(node.styleTop).isEqualTo(expectedTop.formatPx())
                        if (expectedHeight != null) {
                            assertWithMessage("$where 커밋 인라인 height 불일치")
                                .that(node.styleHeight).isEqualTo(expectedHeight.formatPx())
                        }
                        checkedElements++
                    }
                }
            }

            // 정확 총량 pin — 실행 결과 자체가 SSoT(산식 재유도 아님, D24=A). 탭 4개×45섹션은
            // 인라인 top 미보유라 이 대조 밖이다(밴드 높이는 EN-6 이 대조). D8=C(인라인
            // 팔레트 4슬롯 착지로 등록 요소 수 축소) 이후 재측정된 값 — 스코프 붕괴(행·요소
            // 누락)가 GREEN 으로 남지 않게 한다.
            assertWithMessage("검사된 등록 요소 수가 정확 총량 pin(2490) 과 다르다 — 스코프 붕괴 또는 등록 구성 변화")
                .that(checkedElements).isEqualTo(2490)
        }
    }

    /**
     * EN-4 kids 확장(segmented 2단 서수, D74=A) — [JsElement.kids] `ci` 전수를 실 DOM 컨테이너
     * (`el.o` 요소)의 직속 자식 수·순서와 zip 하고, fs=1.0 커밋 인라인 height 를 소속 행 높이
     * ([JsRow.minH] × `section.s` — segmented 는 클램프 하한이 곧 emit 높이라 fs=1.0 에서 항상
     * 이 값과 같다)와 대조한다. `els 전수 zip` 과 같은 논거로 커밋 DOM 인라인이 기대값의 한
     * 변이라 replica 가 아니다.
     */
    @Test
    fun `EN-4 kids 확장 — GEO 중첩 셀 ci 전수가 실 DOM 컨테이너 직속 자식 수와 zip 이고 fs=1_0 인라인 height 가 행 높이와 일치한다`() {
        val chromeRoot = allByClass(stubRoot, "viewer-chrome").single()
        val stages = allByClass(chromeRoot, "stage")

        RhinoGeometryEngineBridge.withEngine { bridge ->
            val sections = bridge.sections
            var checkedCells = 0
            var checkedElementsWithKids = 0

            for (s in stages.indices) {
                val sectionIndex = s / 2
                val section = sections[sectionIndex]
                if (section.mode != "toolbarPanel") continue
                val panel = allByClass(stages[s], "chrome-toolbar").single()
                val rows = requireNotNull(section.rows)
                val sectionScale = requireNotNull(section.s)

                rows.forEachIndexed { rowIndex, row ->
                    row.els.forEachIndexed { elIdx, el ->
                        if (el.kids.isEmpty()) return@forEachIndexed
                        checkedElementsWithKids++
                        val containerNode = panel.children[el.o]
                        val where = "stage=$s row=$rowIndex(${row.k}) el=$elIdx(o=${el.o})"
                        assertWithMessage(
                            "$where 컨테이너 실 DOM 직속 자식 수(${containerNode.children.size}) 가 GEO kids 등록 수" +
                                "(${el.kids.size}) 와 다르다 — 2단 서수 등록 붕괴"
                        ).that(containerNode.children).hasSize(el.kids.size)

                        val expectedCellHeight = (row.minH * sectionScale).formatPx()
                        el.kids.forEachIndexed { kIdx, kid ->
                            val kidWhere = "$where kid=$kIdx(ci=${kid.ci})"
                            assertWithMessage("$kidWhere — ci 가 문서 순서($kIdx)와 다르다 — 셀 서수 오정렬")
                                .that(kid.ci).isEqualTo(kIdx)
                            val cellNode = containerNode.children[kid.ci]
                            assertWithMessage("$kidWhere 커밋 인라인 height 가 없다(빈 문자열)")
                                .that(cellNode.styleHeight).isNotEmpty()
                            assertWithMessage("$kidWhere 커밋 인라인 height 가 행 높이(minH×s) 와 다르다")
                                .that(cellNode.styleHeight).isEqualTo(expectedCellHeight)
                            checkedCells++
                        }
                    }
                }
            }

            // 정확 총량 pin — 11행/34셀 × 5밀도 × Light/Dark 2 = 110행/340셀(census 실측,
            // `chrome-segment` 실 DOM 340 = 34×5×L/D 교차 검산과 일치).
            assertWithMessage("kids 보유 요소 수가 정확 총량 pin(110) 과 다르다 — 스코프 붕괴 또는 segmented 구성 변화")
                .that(checkedElementsWithKids).isEqualTo(110)
            assertWithMessage("검사된 중첩 셀 수가 정확 총량 pin(340) 과 다르다 — 스코프 붕괴 또는 segmented 구성 변화")
                .that(checkedCells).isEqualTo(340)
        }
    }

    /**
     * EN-4 kids GEO census(D74=A) — `bridge.sections`(60, 밀도×변형 — Light/Dark 비중복 GEO
     * 데이터 그 자체)만으로 segmented 중첩 행·셀 총량을 pin 한다. 위 DOM zip 테스트의 340 이
     * Light/Dark 이중 계상인 것과 달리, 이 pin 은 GEO 데이터 층 단독의 census(밀도당 11행/34셀
     * × 5밀도)다.
     */
    @Test
    fun `EN-4 kids GEO census — segmented 중첩 행 55 셀 170`() {
        RhinoGeometryEngineBridge.withEngine { bridge ->
            var rows = 0
            var cells = 0
            bridge.sections.forEach { section ->
                if (section.mode != "toolbarPanel") return@forEach
                section.rows?.forEach { row ->
                    row.els.forEach { el ->
                        if (el.kids.isNotEmpty()) {
                            rows++
                            cells += el.kids.size
                        }
                    }
                }
            }
            assertWithMessage("GEO segmented 중첩 행 수가 정확 총량 pin(55) 과 다르다").that(rows).isEqualTo(55)
            assertWithMessage("GEO segmented 중첩 셀 수가 정확 총량 pin(170) 과 다르다").that(cells).isEqualTo(170)
        }
    }
}
