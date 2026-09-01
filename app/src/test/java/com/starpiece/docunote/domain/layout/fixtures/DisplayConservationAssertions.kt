package com.starpiece.docunote.domain.layout.fixtures

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.model.ParagraphSliceEntry

/**
 * 표시 경계 보존(I-LE3) 공용 단언 — 부모 [PermanentPage] 와 그 자식 EphemeralPage chain 이
 * 표시하는 line 이 문단별로 서로소·완비이고, 부모↔첫 자식 이음매가 연속임을 검사하는 test
 * fixture.
 *
 * # 검사 명제
 *
 * 1. **비공허성** — [PermanentPage.ephemeralPageIds] 가 비공집합이어야 한다(자식 chain 없이
 *    보존을 논하는 것은 공허하다).
 * 2. **서로소 + 합집합** — 부모와 전 자식의 [LayoutEngine.computePageTextSlice] 를 순회해
 *    문단별 표시 line 집합을 누적하고, 중복 배정은 즉시 실패시킨다. 누적 결과는 부모
 *    [RectEMU 폭][LayoutEngine.computeContentArea] 하나로 산출한 [LayoutEngine.getLineLayout]
 *    의 `0 until lines.size` 와 문단별로 정확히 일치해야 한다(자식과 격자가 같다는 근거는
 *    I-EP2 — 자식 `pageSettings` 는 부모 사본).
 * 3. **이음매 연속** — 부모 슬라이스의 마지막 비-EMPTY entry 와, 자식 chain 을 순서대로 훑어
 *    만난 첫 비-EMPTY entry 사이의 관계. 같은 문단이면 부모 마지막 line + 1 == 자식 첫 line,
 *    다른 문단이면 부모 entry 가 그 문단의 마지막 line 까지 표시하고 자식 entry 는 다음
 *    비-빈 문단의 line 0 부터 시작하며 그 사이 문단은 전부 line 이 없다. 전량 EMPTY 자식
 *    (예: char-공집합 tail 자식)은 첫 비-EMPTY entry 후보에서 자연 제외된다 — 전 자식이
 *    전량 EMPTY 인 경우(첫 비-EMPTY entry 후보 자체가 없음)는 이음매를 논할 대상이 없으므로
 *    명제 3 을 조용히 건너뛴다(이 helper 가 승인하는 유일한 skip 전제). 부모가 표시하는
 *    line 이 0 인 경우는 이 전제에 해당하지 않는다 — 자식 chain 이 비공집합인데 부모가
 *    아무 line 도 표시하지 않는 것은 그 자체로 결함이므로 loud 하게 실패시킨다.
 *
 * # 회귀 가드
 *
 * 이 helper 는 시드 A pre-fix 에서도 GREEN 이다 — 보존 자체(명제 2)는 그 시드에서도 성립하고,
 * 부모 EMPTY entry 는 첫 비-EMPTY entry 후보에서 걸러진다. RED 청구는 이 helper 를 호출하는
 * 개별 가드(시드 A 리터럴 가드 · AC5 ⓐ 세대 간 가드)가 각자의 pre-fix 조건에서 수행한다.
 *
 * @param layoutEngine 질의를 수행할 [LayoutEngine] 인스턴스. 3 가드가 엔진을 서로 다른 출처
 *        (`deps.layoutEngine` / `stack.layoutEngine` / 직접 생성한 [LayoutEngineImpl])에서
 *        얻고 문서도 다르기 때문에, 이 helper 는 엔진·문서를 스스로 조립하지 않고 인자로
 *        받는다.
 * @param document 질의 대상 [Document] (자식 EphemeralPage lookup 은 [LayoutEngine] 내부에
 *        위임 — 이 helper 는 [PermanentPage.ephemeralPageIds] 를 그대로 pageId 로 질의한다).
 * @param parent 검사 대상 chain 을 보유한 [PermanentPage].
 */
internal fun assertDisplayConservation(layoutEngine: LayoutEngine, document: Document, parent: PermanentPage) {
    // 1. 비공허성 — 자식 chain 없이 보존을 논하는 것은 공허하다.
    assertThat(parent.ephemeralPageIds).isNotEmpty()

    val contentArea = layoutEngine.computeContentArea(parent.pageSettings)
    val contentWidthEmu = contentArea.width
    val allPageIds: List<PageId> = listOf(parent.id) + parent.ephemeralPageIds

    // 2. 서로소 + 합집합 — 문단별 표시 line 집합을 전 페이지에서 누적한다.
    val coveredLines = mutableMapOf<Int, MutableSet<Int>>()
    val nonEmptyEntriesByPage = mutableMapOf<PageId, List<ParagraphSliceEntry>>()

    for (pageId in allPageIds) {
        val slice = layoutEngine.computePageTextSlice(document, pageId)
        assertWithMessage("page=$pageId 의 computePageTextSlice 가 null 을 반환했다")
            .that(slice).isNotNull()
        nonEmptyEntriesByPage[pageId] = slice!!.entries.filter { !it.visibleLines.isEmpty() }
        for (entry in slice.entries) {
            if (entry.visibleLines.isEmpty()) continue
            val covered = coveredLines.getOrPut(entry.paraIndex) { mutableSetOf() }
            for (lineIndex in entry.visibleLines) {
                assertWithMessage(
                    "paraIndex=${entry.paraIndex} line=$lineIndex 이 두 페이지 이상에 " +
                        "중복 배정됐다 — 전역 분할이 서로소가 아니다"
                ).that(covered.add(lineIndex)).isTrue()
            }
        }
    }

    parent.flow.paragraphs.forEachIndexed { paraIndex, paragraph ->
        val lineLayout = layoutEngine.getLineLayout(
            document = document,
            paragraphId = paragraph.id,
            contentWidthEmu = contentWidthEmu
        )
        assertWithMessage("paraIndex=$paraIndex 의 line layout 이 null 을 반환했다")
            .that(lineLayout).isNotNull()
        val expected = (0 until lineLayout!!.lines.size).toSet()
        assertWithMessage(
            "paraIndex=$paraIndex 의 line 배정이 전 페이지 union 과 불일치한다 — 결락 또는 " +
                "중복이 있다 (expected=$expected, covered=${coveredLines[paraIndex]})"
        ).that(coveredLines[paraIndex] ?: emptySet<Int>()).isEqualTo(expected)
    }
    assertWithMessage("슬라이스가 문단 범위 밖 paraIndex 를 냈다: ${coveredLines.keys}")
        .that(coveredLines.keys.all { it in parent.flow.paragraphs.indices }).isTrue()

    // 3. 이음매 연속 — 부모의 마지막 비-EMPTY entry 와 자식 chain 의 첫 비-EMPTY entry.
    val nonEmptyParentEntries = nonEmptyEntriesByPage[parent.id]
    assertWithMessage("부모가 표시하는 line 이 0 이다 — 이음매 검사가 공허해진다")
        .that(nonEmptyParentEntries).isNotEmpty()
    val parentLastEntry = nonEmptyParentEntries!!.last()
    val firstChildEntry = parent.ephemeralPageIds
        .firstNotNullOfOrNull { childId -> nonEmptyEntriesByPage[childId]?.firstOrNull() }
        ?: return // 전 자식이 전량 EMPTY(char-공집합 tail chain) — 이음매 대상이 없다(§ 검사 명제 3 의 승인된 skip 전제).

    val eP = parentLastEntry.visibleLines.last
    val pP = parentLastEntry.paraIndex
    val sC = firstChildEntry.visibleLines.first
    val pC = firstChildEntry.paraIndex

    if (pP == pC) {
        assertWithMessage(
            "이음매 불연속 — 부모 마지막 line(paraIndex=$pP, line=$eP) 다음 line 이 자식 첫 " +
                "entry(line=$sC) 와 다르다"
        ).that(eP + 1).isEqualTo(sC)
    } else {
        assertWithMessage(
            "부모 마지막 비-EMPTY entry(paraIndex=$pP)가 자식 첫 비-EMPTY entry(paraIndex=$pC) " +
                "보다 뒤 문단이다 — chain 순서가 역전됐다"
        ).that(pC).isGreaterThan(pP)

        val parentParagraphLayout = layoutEngine.getLineLayout(
            document = document,
            paragraphId = parent.flow.paragraphs[pP].id,
            contentWidthEmu = contentWidthEmu
        )
        assertWithMessage("paraIndex=$pP 의 line layout 이 null 을 반환했다")
            .that(parentParagraphLayout).isNotNull()
        assertWithMessage(
            "이음매 불연속 — 부모 마지막 비-EMPTY entry(paraIndex=$pP)가 그 문단의 마지막 " +
                "line(${parentParagraphLayout!!.lines.lastIndex})까지 표시하지 않는다(실제 $eP)"
        ).that(eP).isEqualTo(parentParagraphLayout.lines.lastIndex)
        assertWithMessage(
            "이음매 불연속 — 자식 첫 비-EMPTY entry(paraIndex=$pC)는 line 0 부터 시작해야 " +
                "한다(실제 $sC)"
        ).that(sC).isEqualTo(0)

        for (betweenIndex in (pP + 1) until pC) {
            val betweenLayout = layoutEngine.getLineLayout(
                document = document,
                paragraphId = parent.flow.paragraphs[betweenIndex].id,
                contentWidthEmu = contentWidthEmu
            )
            assertWithMessage("paraIndex=$betweenIndex 의 line layout 이 null 을 반환했다")
                .that(betweenLayout).isNotNull()
            assertWithMessage(
                "paraIndex=$betweenIndex 는 부모↔자식 이음매 사이 문단인데 line 이 있다 — " +
                    "어느 페이지도 표시하지 않는 line 이 존재한다"
            ).that(betweenLayout!!.lines).isEmpty()
        }
    }
}
