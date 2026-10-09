package com.starpiece.docunote.domain.editor

import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.validation.DocumentValidator
import com.starpiece.docunote.domain.layout.ILineBreaker
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockMultiLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.model.CursorAffinity
import org.junit.Test

/**
 * `LayoutEngineImpl.split` Step 3 (`distributeChildrenForSplit`) 의 "자식 flowRange 재정규화"
 * 축 전담 가드 — 실 [LayoutEngineImpl] 구동, 순수 JVM.
 *
 * [SplitPageBoundaryOverlayGuardTest] (B-1~B-6·R10)가 Step 4 overlay 분배 축을 봉인한다면,
 * 본 클래스는 Step 3 자식 분배의 char-level 4분기(① 잔존 / ② 이동 / ③ 경계 절단 재정규화 /
 * ④ 거부)를 봉인한다. 세 leg 는 서로 다른 판별 축을 나눠 갖는다 — B-5(overlay 축) 단독은
 * 재정규화 축의 오수리(자식 폐기 / 분기 순서 뒤바뀜 / start 훼손)를 봉인하지 못한다.
 *
 * # leg 구성 (판별 축)
 *
 * - **RN-1** (editor 경로 — ③ B-5 국면): outcome 전이(SplitFailed 소거) + 자식 id 연속성.
 *   drop-child 오수리(잔존 걸침 자식을 아예 제거)는 staged 검증을 통과하고 reflow 가 새 id
 *   로 자식을 재생성할 수 있어 outcome 만으로는 판별되지 않는다 — 이 leg 가 id 등치로
 *   판별한다.
 * - **RN-2** (엔진 직접 호출 — ② corner 국면): corner outcome 전이 + ③-우선 분기 순서
 *   오수리(R14) 판별. `startCharInPara > 0` 인 수제 자식이 핵심 — ③ 을 ② 앞에 두면 그
 *   자식이 `(splitParaIndex, endCharInPara, splitParaIndex, 0)` 로 절단돼 start > end
 *   역전(I-EP3)이 발생하고, 그 역전이 SplitFailed 로 강등되어 RED 로 판별된다.
 * - **RN-3** (엔진 직접 호출 — ③ 국면 × 잔존 자식 2개): start 훼손 오수리(③ 이 end 만이 아닌
 *   start 까지 뭉개는 오수리 → I-PP4 인접 위반) 판별 + "③ 은 end 만 바꾸고 start 를 보존하
 *   므로 잔존 열의 I-PP4 가 유지된다"는 회귀 안전 논거의 유일한 자동 증거(잔존 자식 2개 이상
 *   국면).
 *
 * # 판별력의 한계선 (과잉 주장 금지)
 *
 * `autoCreateForPermanentPage` 가 Step 9 cascading reflow 에서 자식 chain 을 전량 폐기하거나
 * 전량 재도출하므로, **staged 산출 flowRange 의 값 자체는 post-reflow 관측으로 봉인되지
 * 않는다**. 아래 각 leg 의 post-fix 단언은 reflow 이후 관측이며, 판별 축은 outcome·자식
 * id 연속성·인접 불변식(I-PP4) 위반 3가지로 한정한다 — `flowRange`·중간값 등치 단언이
 * 있더라도 이는 회귀 채록 목적일 뿐 판별 근거가 아니다.
 */
class SplitPageChildFlowRangeGuardTest {

    private fun newLayoutEngine(
        lineBreaker: ILineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L)
    ): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = lineBreaker,
        cacheConfig = LayoutCacheConfig.default()
    )

    // =================================================================================
    // RN-1 — editor 경로, ③ B-5 국면 (경계 char-level 걸침 잔존 자식)
    // =================================================================================

    /**
     * [SplitPageBoundaryOverlayGuardTest.threeParagraphFixture] 와 동형 조립(약 15행 중복 —
     * §2.4 설계로 명시 허용된 DRY 결손. 미커밋 leg 파일과의 교차 리팩토링이 더 큰 위험) —
     * `smallPageSettings()`(100,000 x 200,000, margins 0) + 3 문단 "P0"·"P1"·"P2"(각 길이 2,
     * `spaceBefore` 없음 — overlay 축과 무관하므로 B-5 의 P2 spaceBefore 조건은 재현하지 않음).
     *
     * spaceBefore 를 생략한 귀결로, pre-fix 국면에서 관측되는 걸침 자식의 end 는 B-5 실측값
     * `endCharInPara = 1` 이 아니라 **`endCharInPara = 2`** 다 — P2 가 문단 전 간격만큼 밀리지
     * 않아 자식이 P2 를 전량 덮기 때문이다. 두 값 모두 "char-level 걸침(`endCharInPara > 0`)"
     * 이라는 국면 조건을 만족하며, 본 leg 의 판별 축(outcome 전이·자식 id 연속성)은 그 차이에
     * 불변이다. 위 전제 단언이 리터럴 대신 `isGreaterThan(0)` 인 이유이기도 하다.
     */
    @Test
    fun `RN-1 child-origin split at a straddling paragraph end renormalizes the residual child and preserves its id`() {
        val layoutEngine = newLayoutEngine(
            lineBreaker = MockMultiLineBreaker(linesPerParagraph = 3, lineHeight = 50_000L)
        )
        val editorEngine = EditorEngineImpl(layoutEngine = layoutEngine)

        val p0 = LayoutEngineV2Fixtures.paragraph(text = "P0")
        val p1 = LayoutEngineV2Fixtures.paragraph(text = "P1")
        val p2 = LayoutEngineV2Fixtures.paragraph(text = "P2")
        val parent = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = LayoutEngineV2Fixtures.smallPageSettings(),
            paragraphs = listOf(p0, p1, p2)
        )
        val document = LayoutEngineV2Fixtures.document(pages = listOf(parent))

        val overflowed = layoutEngine.applyTextFlowChange(document, setOf(parent.id), emptySet())
        val parentAfterOverflow = overflowed.pages.first { it.id == parent.id } as PermanentPage
        assertWithMessage("전제 — P1 이 straddle 해 자식이 최소 1개 생성돼야 한다")
            .that(parentAfterOverflow.ephemeralPageIds).isNotEmpty()
        val childIdBeforeSplit = parentAfterOverflow.ephemeralPageIds.first()
        val childBeforeSplit = overflowed.pages.first { it.id == childIdBeforeSplit } as EphemeralPage
        assertWithMessage("전제 — 첫 자식은 P1 을 char-level 로 걸쳐야 한다(B-5 국면과 동형)")
            .that(childBeforeSplit.flowRange.endParaIndex).isEqualTo(2)
        assertWithMessage("전제 — 걸침이 char-level 이어야 한다(endCharInPara > 0)")
            .that(childBeforeSplit.flowRange.endCharInPara).isGreaterThan(0)

        val resolvedPageId = layoutEngine.resolveCaretPosition(
            document = overflowed,
            paragraphId = p1.id,
            charOffset = 2,
            affinity = CursorAffinity.Downstream
        )?.pageId
        assertWithMessage("전제 — P1 끝(charOffset=2) 은 straddle 로 자식 페이지에 표시돼야 한다")
            .that(resolvedPageId).isNotEqualTo(parent.id)

        val cursor = Cursor(paragraphId = p1.id, charOffset = 2)
        val selection = Selection.collapsed(cursor)

        val result = editorEngine.execute(
            document = overflowed,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.SplitPageAtCursor
        )

        assertWithMessage(
            "재정규화 수리 후에는 이 outcome 이 SplitFailed(I-EP4) 로 회귀하지 않고 Success 여야 " +
                "한다(was: ${result.outcome})"
        ).that(result.outcome).isEqualTo(ExecutionOutcome.Success)

        val permanentPages = result.document.pages.filterIsInstance<PermanentPage>()
        val anchorAfter = permanentPages.first { it.id == parent.id }
        val newPermanent = permanentPages.first { it.id != parent.id }

        assertWithMessage(
            "anchor 는 걸침 자식이 절단 재정규화된 채로 정확히 1개 잔존해야 한다"
        ).that(anchorAfter.ephemeralPageIds).hasSize(1)
        assertWithMessage(
            "drop-child 판별 — 재정규화 자식의 id 는 분할 전 걸침 자식의 id 와 등치여야 한다 " +
                "(폐기 후 재생성 오수리라면 pool 재사용 위치가 어긋나 새 id 가 나온다)"
        ).that(anchorAfter.ephemeralPageIds.first()).isEqualTo(childIdBeforeSplit)
        // 회귀 채록(판별 축 아님 — 클래스 KDoc "판별력의 한계선" 참조): 분할 후 잔존 자식의
        // flowRange 는 Step 9 cascading reflow 가 잔존 문단 [P0, P1] 위에서 재도출한 값이다.
        // P0 이 3 line(150,000)을 채우고 P1 의 첫 line(50,000)까지 fit(=200,000)이므로, 자식은
        // P1 의 두 번째 char 부터 시작해 잔존 문단 수(2)의 end marker 로 닫힌다.
        val residualChildAfter = result.document.pages
            .first { it.id == anchorAfter.ephemeralPageIds.first() } as EphemeralPage
        assertWithMessage("잔존 자식의 재도출 flowRange 채록 — reflow 재도출 정합")
            .that(residualChildAfter.flowRange)
            .isEqualTo(FlowRange(1, 1, 2, 0))
        assertWithMessage("anchor 의 문단은 P0·P1 만 남아야 한다")
            .that(anchorAfter.flow.paragraphs.map { it.runs.joinToString("") { r -> r.text } })
            .containsExactly("P0", "P1")
            .inOrder()

        assertWithMessage(
            "이관 문단(P2) 의 head chars 는 newPermanentPage 가 직접 표시하므로, newPermanentPage " +
                "는 P2 전량이 자기 fit 안에 들어가 자식 chain 이 완전 소멸해야 한다(전량 재계산 " +
                "폐기 분기 — 빈 range 제거 Auto-Disposal 이 아니다)"
        ).that(newPermanent.ephemeralPageIds).isEmpty()
        assertWithMessage("newPermanentPage 의 첫 문단은 P2 여야 한다")
            .that(newPermanent.flow.paragraphs.first().runs.joinToString("") { it.text })
            .isEqualTo("P2")

        DocumentValidator.validate(result.document)
    }

    // =================================================================================
    // RN-2 — 엔진 직접 호출, ② corner 국면 (자식 전체가 이관 문단 내부)
    // =================================================================================

    /**
     * 수제 자식 c1 `(2,1,2,2)` (corner — `startParaIndex == endParaIndex == splitParaIndex`,
     * `startCharInPara > 0`) · c2 `(2,2,3,0)` — parent.ephemeralPageIds = [c1, c2].
     *
     * `startCharInPara > 0` 이 이 leg 의 핵심이다 — ③ 을 ② 보다 우선 적용하는 오수리라면 c1 이
     * `(2, 1, 2, 0)` 로 절단되어 start `(2,1)` > end `(2,0)` 역전(I-EP3)이 발생하고, staged
     * build 의 entity-invariant catch 가 이를 SplitFailureException 으로 강등한다(R14).
     *
     * 사전 단언(입력) — [DocumentValidator.validate] 통과: I-EP3 `(2,1) <= (2,2)` /
     * I-EP4 c1 `endParaIndex 2 < 3`·`endCharInPara 2 <= len(P2)=2` / I-PP4 `c1.end (2,2) ==
     * c2.start` / I-PP3 `c2.end (3,0) == size`.
     */
    @Test
    fun `RN-2 direct engine split moves a corner child fully inside the transferred paragraph`() {
        val engine = newLayoutEngine()

        val p0 = LayoutEngineV2Fixtures.paragraph(text = "P0")
        val p1 = LayoutEngineV2Fixtures.paragraph(text = "P1")
        val p2 = LayoutEngineV2Fixtures.paragraph(text = "P2")
        val settings = LayoutEngineV2Fixtures.smallPageSettings()

        val c1 = LayoutEngineV2Fixtures.ephemeralPage(
            pageSettings = settings,
            flowRange = FlowRange(startParaIndex = 2, startCharInPara = 1, endParaIndex = 2, endCharInPara = 2)
        )
        val c2 = LayoutEngineV2Fixtures.ephemeralPage(
            pageSettings = settings,
            flowRange = FlowRange(startParaIndex = 2, startCharInPara = 2, endParaIndex = 3, endCharInPara = 0)
        )
        val parent = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = listOf(p0, p1, p2),
            ephemeralPageIds = listOf(c1.id, c2.id)
        )
        val document = LayoutEngineV2Fixtures.document(pages = listOf(parent, c1, c2))

        DocumentValidator.validate(document)

        val result = engine.split(
            document = document,
            permanentPageId = parent.id,
            splitParaIndex = 2,
            splitOriginPageId = parent.id,
            cursorCharOffset = 0
        )

        val permanentPages = result.pages.filterIsInstance<PermanentPage>()
        assertWithMessage("split 은 PermanentPage 2개를 산출해야 한다").that(permanentPages).hasSize(2)
        val anchorAfter = permanentPages.first { it.id == parent.id }
        val newPermanent = permanentPages.first { it.id != parent.id }

        assertWithMessage("anchor 문단은 P0·P1 만 남아야 한다")
            .that(anchorAfter.flow.paragraphs.map { it.runs.joinToString("") { r -> r.text } })
            .containsExactly("P0", "P1")
            .inOrder()
        assertWithMessage(
            "corner 자식은 ② 이동 분류라 anchor 에는 잔존 자식이 없어야 한다"
        ).that(anchorAfter.ephemeralPageIds).isEmpty()

        assertWithMessage("newPermanent 문단은 P2 만 남아야 한다")
            .that(newPermanent.flow.paragraphs.map { it.runs.joinToString("") { r -> r.text } })
            .containsExactly("P2")
        assertWithMessage(
            "이동된 두 자식(c1·c2)은 P2 전량이 1-line 이라 자기 fit 안에 들어가 chain 이 " +
                "완전 소멸해야 한다"
        ).that(newPermanent.ephemeralPageIds).isEmpty()

        DocumentValidator.validate(result)
    }

    // =================================================================================
    // RN-3 — 엔진 직접 호출, ③ 국면 × 잔존 자식 2개 (정리 2·3 자동 증거)
    // =================================================================================

    /**
     * 4 문단 P0/P1/P2/P3(각 1-line, `MockSingleLineBreaker` 50,000 — 4 line 총 200,000 은
     * `contentArea.height` 200,000 과 정확히 일치, 포함 부등호로 전량 fit) + 수제 자식
     * c1 `(1,1,2,1)`(① 잔존) · c2 `(2,1,3,1)`(③ 걸침 — 마지막 잔존 자식) · c3 `(3,1,4,0)`
     * (② 이동). splitParaIndex=3.
     *
     * start 훼손 오수리 판별 — ③ 이 `flowRange.copy(endCharInPara = 0)` 대신 start 까지
     * 뭉개면(예: `FlowRange(0, 0, splitParaIndex, 0)`) c2 가 `(2,0,3,0)` 이 되어 c1.end
     * `(2,1)` != c2.start `(2,0)` → I-PP4 인접 위반 → SplitFailed 로 판별된다.
     */
    @Test
    fun `RN-3 direct engine split truncates the straddling residual child while preserving the adjacency chain`() {
        val engine = newLayoutEngine()

        val p0 = LayoutEngineV2Fixtures.paragraph(text = "P0")
        val p1 = LayoutEngineV2Fixtures.paragraph(text = "P1")
        val p2 = LayoutEngineV2Fixtures.paragraph(text = "P2")
        val p3 = LayoutEngineV2Fixtures.paragraph(text = "P3")
        val settings = LayoutEngineV2Fixtures.smallPageSettings()

        val c1 = LayoutEngineV2Fixtures.ephemeralPage(
            pageSettings = settings,
            flowRange = FlowRange(startParaIndex = 1, startCharInPara = 1, endParaIndex = 2, endCharInPara = 1)
        )
        val c2 = LayoutEngineV2Fixtures.ephemeralPage(
            pageSettings = settings,
            flowRange = FlowRange(startParaIndex = 2, startCharInPara = 1, endParaIndex = 3, endCharInPara = 1)
        )
        val c3 = LayoutEngineV2Fixtures.ephemeralPage(
            pageSettings = settings,
            flowRange = FlowRange(startParaIndex = 3, startCharInPara = 1, endParaIndex = 4, endCharInPara = 0)
        )
        val parent = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = listOf(p0, p1, p2, p3),
            ephemeralPageIds = listOf(c1.id, c2.id, c3.id)
        )
        val document = LayoutEngineV2Fixtures.document(pages = listOf(parent, c1, c2, c3))

        DocumentValidator.validate(document)
        assertWithMessage("전제 — Step 1 게이트 통과 (P3 시작 caret 질의가 non-null)")
            .that(engine.queryCursorPageLocalPosition(document, parent.id, p3.id, 0)).isNotNull()

        val result = engine.split(
            document = document,
            permanentPageId = parent.id,
            splitParaIndex = 3,
            splitOriginPageId = parent.id,
            cursorCharOffset = 0
        )

        val permanentPages = result.pages.filterIsInstance<PermanentPage>()
        assertWithMessage("split 은 PermanentPage 2개를 산출해야 한다").that(permanentPages).hasSize(2)
        val anchorAfter = permanentPages.first { it.id == parent.id }
        val newPermanent = permanentPages.first { it.id != parent.id }

        assertWithMessage("anchor 문단은 P0·P1·P2 만 남아야 한다")
            .that(anchorAfter.flow.paragraphs.map { it.runs.joinToString("") { r -> r.text } })
            .containsExactly("P0", "P1", "P2")
            .inOrder()
        assertWithMessage(
            "anchor 3 문단 전량이 1-line 이라 자기 fit 안에 들어가 chain 이 완전 소멸해야 한다 " +
                "(c1·c2 모두 소멸 — c2 의 start 보존만으로는 이 leg 를 관측하지 못하지만, " +
                "start 훼손 오수리는 이 지점 이전 staged validation 에서 이미 I-PP4 로 걸러진다)"
        ).that(anchorAfter.ephemeralPageIds).isEmpty()

        assertWithMessage("newPermanent 문단은 P3 만 남아야 한다")
            .that(newPermanent.flow.paragraphs.map { it.runs.joinToString("") { r -> r.text } })
            .containsExactly("P3")
        assertWithMessage("이동 자식(c3) 도 P3 전량 fit 으로 chain 이 완전 소멸해야 한다")
            .that(newPermanent.ephemeralPageIds).isEmpty()

        DocumentValidator.validate(result)
    }
}
