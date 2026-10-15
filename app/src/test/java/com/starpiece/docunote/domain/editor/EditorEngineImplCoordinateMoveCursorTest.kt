package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.findOwningPermanentPage
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.docunote.domain.layout.model.CursorAffinity
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.TextHitResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Application chain 통합 테스트.
 *
 * # 본 테스트의 영역 정합 (+ )
 *
 * 본 테스트는 **R-CRIT 차단 해제** 와 **Application Layer 의 cursor placement
 * chain 정합** 을 단위 검증합니다. 기존 [EditorEngineImplCursorTest] 가 cursor 이동의 다양한
 * Direction / Granularity 조합을 검증하는 반면, 본 테스트는 **`MoveCursor(CursorTarget.Coordinate)`
 * 단일 path 의 정합** 에 집중하여 (tap → cursor placement chain — `EditorInputLayer`(tap 경로)
 * + CursorLayer) 의 진입 조건의 단위 검증을 보강합니다.
 *
 * # Application chain 의 단계
 *
 * `EditorCommand.MoveCursor(CursorTarget.Coordinate(pageId, pointPageLocal))` 의 처리 흐름:
 *
 * 1. [EditorEngineImpl.execute] — 명령 실행의 단일 진입.
 * 2. `CursorNavigation.moveCursor` — 커서 이동 협력 객체의 §11.1 본문.
 * 3. `CursorNavigation.resolveCursorTarget` (private) — [CursorTarget] sealed when 분기.
 * 4. `CursorNavigation.resolveCursorAtPoint` — [LayoutEngine.hitTestText] 위임 + Cursor 매핑.
 * 5. [LayoutEngine.hitTestText] — Page-local EMU → (paragraphId, charOffset) 매핑.
 * 6. [EditorResult] — Success / NoOp 분기 + Selection.collapse.
 *
 * # 검증 매트릭스 (영역 한정)
 *
 * | # | 시나리오 | 검증 항목 |
 * |---|---------|----------|
 * | A1 | hitTestText 성공 → Cursor 매핑 + Selection collapse | EditorResult 의 Cursor 정합 + selection.isCollapsed |
 * | A2 | hitTestText null (정합 — 빈 영역 hit) → NoOp + Document 보존 | NoOp outcome + Document referential identity |
 * | A3 | StubLayoutEngine 의 hitTestTextCalls 인자 정합 (pageId / pointPageLocal 정확 전달) | call recording 정합 |
 * | A4 | EditorResult.outcome 의 Success / NoOp 분기 정합 | ExecutionOutcome.Success vs NoOp(MOVE_CURSOR_COORDINATE_UNRESOLVABLE_REASON) |
 * | A5 | Document 무변동 + cursor 갱신 (referential identity) | result.document === input document |
 * | A6 | NotImplementedError throw 0 (R-CRIT 차단 해제 — Application 단) | StubLayoutEngine 정합 production 호출 흐름 무 throwable |
 * | A7 | active selection 도 Coordinate hit 시 collapsed 됨 | Selection.collapsed 의 anchor / focus = newCursor |
 *
 * # 흡수 영역 명시
 *
 * 본 테스트는 의 잔여 작업 (Application chain 의 Coordinate 시나리오 단위 테스트
 * 보강) 을 본 안 흡수 — 별도 jira issue 발급 0 (정합).
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0 — [StubLayoutEngine] 만 사용 (Robolectric 회피
 * 의 R2 정합).
 */
class EditorEngineImplCoordinateMoveCursorTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine)
    }

    // =================================================================================
    // A1 — hitTestText 성공 → Cursor 매핑 + Selection collapse
    // =================================================================================

    @Test
    fun `MoveCursor with Coordinate target maps hitTestText result to Cursor and collapses Selection`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val originalCursor = EditorEngineFixtures.cursorAt(
            builder = builder,
            paragraphIndex = 0,
            charOffset = 0
        )
        val originalSelection = Selection.collapsed(originalCursor)
        val targetPageId = builder.permanentPageIds.first()
        val targetPoint = PointEMU(x = 1_500, y = 200)

        // hitTestText 의 시뮬레이션 응답 — paragraph 0 의 charOffset 7 위치.
        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = builder.paragraphIds.first(),
            paragraphIndex = 0,
            lineIndex = 0,
            segmentIndex = 0,
            charOffset = 7
        )

        val result = engine.execute(
            document = builder.document,
            cursor = originalCursor,
            selection = originalSelection,
            command = EditorCommand.MoveCursor(
                target = CursorTarget.Coordinate(
                    pageId = targetPageId,
                    pointPageLocal = targetPoint
                )
            )
        )

        // A1.1 — outcome = Success
        assertEquals(ExecutionOutcome.Success, result.outcome)

        // A1.2 — Cursor 매핑 정합 (Cursor 의 논리 위치는 paragraphId / charOffset — 페이지 정체
        // 무보유. targetPageId 는 hitTestText 호출 인자 정합으로 A3 이 별도 검증한다).
        assertEquals(builder.paragraphIds.first(), result.cursor.paragraphId)
        assertEquals(7, result.cursor.charOffset)

        // A1.3 — Selection collapsed (anchor = focus = newCursor)
        assertTrue(
            "Selection must be collapsed after MoveCursor (MoveCursor 정합)",
            result.selection.isCollapsed
        )
        assertEquals(result.cursor, result.selection.anchor)
        assertEquals(result.cursor, result.selection.focus)

        // A1.4 — Document 무변동 (referential identity)
        assertSame(builder.document, result.document)
    }

    // =================================================================================
    // A1b (G9) — hit 의 Upstream affinity 가 결과 Cursor 로 그대로 전파된다 (stub 전파 가드 —
    // 생산 규칙(X 초과 arm 이 실제로 Upstream 을 싣는지)은 실엔진 가드(G14, Stage 3)가 잰다.
    // =================================================================================

    @Test
    fun `MoveCursor with Coordinate target propagates the hit's Upstream affinity to the resulting Cursor`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val originalCursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val originalSelection = Selection.collapsed(originalCursor)
        val targetPageId = builder.permanentPageIds.first()

        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = builder.paragraphIds.first(),
            paragraphIndex = 0,
            lineIndex = 0,
            segmentIndex = 0,
            charOffset = 4,
            affinity = CursorAffinity.Upstream
        )

        val result = engine.execute(
            document = builder.document,
            cursor = originalCursor,
            selection = originalSelection,
            command = EditorCommand.MoveCursor(
                target = CursorTarget.Coordinate(pageId = targetPageId, pointPageLocal = PointEMU(x = 100, y = 100))
            )
        )

        assertEquals(Cursor(builder.paragraphIds.first(), 4, CursorAffinity.Upstream), result.cursor)
        assertEquals(
            Cursor(builder.paragraphIds.first(), 4, CursorAffinity.Upstream),
            engine.execute(
                builder.document,
                originalCursor,
                Selection.collapsed(originalCursor),
                EditorCommand.MoveCursor(CursorTarget.Coordinate(targetPageId, PointEMU(x = 100, y = 100)))
            ).cursor
        )
    }

    // =================================================================================
    // A2 — hitTestText null (정합 — 빈 영역 hit) → NoOp + Document 보존
    // =================================================================================

    @Test
    fun `MoveCursor with Coordinate target returns NoOp when hitTestText returns null (UDQ_ITER5-13)`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val originalCursor = EditorEngineFixtures.cursorAt(
            builder = builder,
            paragraphIndex = 0,
            charOffset = 3
        )
        val originalSelection = Selection.collapsed(originalCursor)
        val targetPageId = builder.permanentPageIds.first()
        val targetPoint = PointEMU(x = 999_999, y = 999_999)  // 빈 영역 시뮬레이션.

        // hitTestText 의 시뮬레이션 응답 — null (정합 — 빈 영역 hit = null).
        stubLayoutEngine.stubTextHitResult = null

        val result = engine.execute(
            document = builder.document,
            cursor = originalCursor,
            selection = originalSelection,
            command = EditorCommand.MoveCursor(
                target = CursorTarget.Coordinate(
                    pageId = targetPageId,
                    pointPageLocal = targetPoint
                )
            )
        )

        // A2.1 — outcome = NoOp (Coordinate 갈래 전용 reason — MOVE_CURSOR_COORDINATE_UNRESOLVABLE_REASON)
        assertTrue(
            "Outcome must be NoOp when hitTestText returns null",
            result.outcome is ExecutionOutcome.NoOp
        )
        assertEquals(
            MOVE_CURSOR_COORDINATE_UNRESOLVABLE_REASON,
            (result.outcome as ExecutionOutcome.NoOp).reason
        )

        // A2.2 — Cursor 보존 (이동 0)
        assertEquals(originalCursor, result.cursor)

        // A2.3 — Document 보존 (referential identity)
        assertSame(builder.document, result.document)

        // A2.4 — Selection collapsed (`CursorNavigation.moveCursor` 의 NoOp path 정책 — Selection.collapsed(cursor))
        assertTrue(
            "Selection must be collapsed after NoOp MoveCursor",
            result.selection.isCollapsed
        )
        assertEquals(originalCursor, result.selection.anchor)
        assertEquals(originalCursor, result.selection.focus)
    }

    // =================================================================================
    // A3 — StubLayoutEngine 의 hitTestTextCalls 인자 정합
    // =================================================================================

    @Test
    fun `MoveCursor with Coordinate target delegates exact pageId and pointPageLocal to LayoutEngine hitTestText`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Test")
        val originalCursor = EditorEngineFixtures.cursorAt(
            builder = builder,
            paragraphIndex = 0,
            charOffset = 0
        )
        val originalSelection = Selection.collapsed(originalCursor)
        val targetPageId = builder.permanentPageIds.first()
        val targetPoint = PointEMU(x = 12345, y = 67890)

        // hitTestText 의 시뮬레이션 응답 — paragraph 0 의 charOffset 2 위치.
        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = builder.paragraphIds.first(),
            paragraphIndex = 0,
            lineIndex = 0,
            segmentIndex = 0,
            charOffset = 2
        )

        engine.execute(
            document = builder.document,
            cursor = originalCursor,
            selection = originalSelection,
            command = EditorCommand.MoveCursor(
                target = CursorTarget.Coordinate(
                    pageId = targetPageId,
                    pointPageLocal = targetPoint
                )
            )
        )

        // A3.1 — hitTestText 가 정확히 1 회 호출됨.
        assertEquals(
            "hitTestText must be called exactly once for MoveCursor(Coordinate)",
            1,
            stubLayoutEngine.hitTestTextCalls.size
        )

        // A3.2 — 호출 인자 정합 — pageId / pointPageLocal 정확 전달.
        val recordedCall = stubLayoutEngine.hitTestTextCalls.first()
        assertEquals(targetPageId, recordedCall.pageId)
        assertEquals(targetPoint, recordedCall.pointPageLocal)
    }

    // =================================================================================
    // A4 — EditorResult.outcome 의 Success / NoOp 분기 정합
    // =================================================================================

    @Test
    fun `MoveCursor with Coordinate target outcome Success vs NoOp branches based on hitTestText result`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Branch")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection = Selection.collapsed(cursor)
        val targetPageId = builder.permanentPageIds.first()

        // 분기 1 : hitTestText 성공 → Success outcome.
        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = builder.paragraphIds.first(),
            paragraphIndex = 0,
            lineIndex = 0,
            segmentIndex = 0,
            charOffset = 3
        )
        val resultSuccess = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.MoveCursor(
                target = CursorTarget.Coordinate(
                    pageId = targetPageId,
                    pointPageLocal = PointEMU(x = 100, y = 100)
                )
            )
        )
        assertEquals(ExecutionOutcome.Success, resultSuccess.outcome)

        // 분기 2 : hitTestText null → NoOp outcome.
        stubLayoutEngine.stubTextHitResult = null
        val resultNoOp = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.MoveCursor(
                target = CursorTarget.Coordinate(
                    pageId = targetPageId,
                    pointPageLocal = PointEMU(x = 999_999, y = 999_999)
                )
            )
        )
        assertTrue(
            "NoOp outcome 분기 정합",
            resultNoOp.outcome is ExecutionOutcome.NoOp
        )
        assertNotEquals(resultSuccess.outcome, resultNoOp.outcome)
    }

    // =================================================================================
    // A5 — Document 무변동 + cursor 갱신 (referential identity)
    // =================================================================================

    @Test
    fun `MoveCursor with Coordinate target preserves Document referential identity (no model mutation)`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Identity")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 4)
        val selection = Selection.collapsed(cursor)
        val originalDocument = builder.document

        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = builder.paragraphIds.first(),
            paragraphIndex = 0,
            lineIndex = 0,
            segmentIndex = 0,
            charOffset = 1
        )

        val result = engine.execute(
            document = originalDocument,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.MoveCursor(
                target = CursorTarget.Coordinate(
                    pageId = builder.permanentPageIds.first(),
                    pointPageLocal = PointEMU(x = 100, y = 100)
                )
            )
        )

        // A5.1 — Document referential identity 보존.
        assertSame(
            "MoveCursor must not mutate Document — referential identity must be preserved",
            originalDocument,
            result.document
        )

        // A5.2 — cursor 는 갱신됨 (charOffset 0 → 1).
        assertEquals(1, result.cursor.charOffset)
        assertNotEquals(cursor, result.cursor)
    }

    // =================================================================================
    // A6 — NotImplementedError throw 0 (R-CRIT 차단 해제 — Application 단)
    // =================================================================================

    @Test
    fun `MoveCursor with Coordinate target does not throw NotImplementedError (R-CRIT unblocked at Application layer)`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("R-CRIT")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection = Selection.collapsed(cursor)
        val targetPageId = builder.permanentPageIds.first()

        // 다양한 hitTestText 응답 시뮬레이션 — 어떤 결과든 NotImplementedError throw 0 검증.
        val testCases = listOf(
            // Case 1 : hit 성공 (paragraphId / charOffset 정합)
            TextHitResult(
                paragraphId = builder.paragraphIds.first(),
                paragraphIndex = 0,
                lineIndex = 0,
                segmentIndex = 0,
                charOffset = 3
            ),
            // Case 2 : hit 성공 (charOffset 0 — paragraph 시작)
            TextHitResult(
                paragraphId = builder.paragraphIds.first(),
                paragraphIndex = 0,
                lineIndex = 0,
                segmentIndex = 0,
                charOffset = 0
            ),
            // Case 3 : null (빈 영역 hit) — case는 별도 처리.
            null
        )

        // 각 케이스에 대해 호출 — Throwable 가 발생하지 않음을 검증.
        testCases.forEach { stubResult ->
            stubLayoutEngine.stubTextHitResult = stubResult

            // execute 호출 — NotImplementedError / 기타 throw 0 검증.
            val result = engine.execute(
                document = builder.document,
                cursor = cursor,
                selection = selection,
                command = EditorCommand.MoveCursor(
                    target = CursorTarget.Coordinate(
                        pageId = targetPageId,
                        pointPageLocal = PointEMU(x = 100, y = 100)
                    )
                )
            )

            // result 는 항상 EditorResult 인스턴스 — Throwable 미발생 검증.
            assertNotNull(result)
            assertNotNull(result.outcome)
            assertNotNull(result.document)
            assertNotNull(result.cursor)
            assertNotNull(result.selection)
        }
    }

    // =================================================================================
    // A7 — active selection 도 Coordinate hit 시 collapsed 됨
    // =================================================================================

    @Test
    fun `MoveCursor with Coordinate target collapses active selection to new cursor position`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Active Selection")
        val anchor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 2)
        val focus = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 8)
        val activeSelection = Selection(anchor = anchor, focus = focus)
        // pre-condition : active selection (anchor != focus).
        assertTrue(
            "pre-condition : active selection must be non-collapsed",
            !activeSelection.isCollapsed
        )

        val targetPageId = builder.permanentPageIds.first()
        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = builder.paragraphIds.first(),
            paragraphIndex = 0,
            lineIndex = 0,
            segmentIndex = 0,
            charOffset = 12
        )

        val result = engine.execute(
            document = builder.document,
            cursor = focus,
            selection = activeSelection,
            command = EditorCommand.MoveCursor(
                target = CursorTarget.Coordinate(
                    pageId = targetPageId,
                    pointPageLocal = PointEMU(x = 500, y = 100)
                )
            )
        )

        // A7.1 — outcome = Success
        assertEquals(ExecutionOutcome.Success, result.outcome)

        // A7.2 — Cursor 갱신 (charOffset = 12)
        assertEquals(12, result.cursor.charOffset)

        // A7.3 — Selection 은 강제 collapsed 됨 (anchor != original anchor)
        assertTrue(
            "Active selection must be collapsed after MoveCursor",
            result.selection.isCollapsed
        )
        // anchor 는 더 이상 original anchor (charOffset = 2) 가 아님 — newCursor (charOffset = 12).
        assertEquals(result.cursor, result.selection.anchor)
        assertEquals(result.cursor, result.selection.focus)
        assertNotEquals(anchor, result.selection.anchor)
    }

    // =================================================================================
    // A8 — 여러 PermanentPage 시나리오 — 다른 page 의 hit 도 정상 처리
    // =================================================================================

    @Test
    fun `MoveCursor with Coordinate target on different PermanentPage updates pageId correctly`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument("Page1", "Page2")
        // cursor 는 page0 (paragraph 0 의 charOffset 0).
        val originalCursor = Cursor(
            paragraphId = builder.paragraphIds[0],
            charOffset = 0
        )
        val originalSelection = Selection.collapsed(originalCursor)
        // target : page1 의 paragraph (cross-PermanentPage 이동).
        val targetPageId = builder.permanentPageIds[1]
        val targetPoint = PointEMU(x = 100, y = 100)

        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = builder.paragraphIds[1],  // page1 의 paragraph
            paragraphIndex = 0,  // page1 안 paragraph index
            lineIndex = 0,
            segmentIndex = 0,
            charOffset = 4
        )

        val result = engine.execute(
            document = builder.document,
            cursor = originalCursor,
            selection = originalSelection,
            command = EditorCommand.MoveCursor(
                target = CursorTarget.Coordinate(
                    pageId = targetPageId,
                    pointPageLocal = targetPoint
                )
            )
        )

        // A8.1 — outcome = Success
        assertEquals(ExecutionOutcome.Success, result.outcome)

        // A8.2 — Cursor 가 page1 소유 paragraph(fixture literal)로 갱신.
        assertEquals(builder.paragraphIds[1], result.cursor.paragraphId)
        assertEquals(4, result.cursor.charOffset)

        // A8.3 — cross-PermanentPage 이동 확인: originalCursor 소유 PermanentPage 와
        // result.cursor 소유 PermanentPage 가 다르다.
        assertNotEquals(
            builder.document.findOwningPermanentPage(originalCursor.paragraphId)?.first?.id,
            builder.document.findOwningPermanentPage(result.cursor.paragraphId)?.first?.id
        )
    }

    // =================================================================================
    // A9 — null hitTestText 결과 보존성 — Cursor / Selection 무변동 검증
    // =================================================================================

    @Test
    fun `MoveCursor with Coordinate target on null hitTestText preserves cursor and selection (no input loss)`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Preserve")
        val originalCursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val originalSelection = Selection.collapsed(originalCursor)

        // hitTestText null 시뮬레이션 — 빈 영역 hit (정합).
        stubLayoutEngine.stubTextHitResult = null

        val result = engine.execute(
            document = builder.document,
            cursor = originalCursor,
            selection = originalSelection,
            command = EditorCommand.MoveCursor(
                target = CursorTarget.Coordinate(
                    pageId = builder.permanentPageIds.first(),
                    pointPageLocal = PointEMU(x = 999_999, y = 999_999)
                )
            )
        )

        // A9.1 — Cursor 무변동 (사용자 입력 유실 방지 — 모델 무변동 정책)
        assertEquals(originalCursor, result.cursor)
        assertEquals(5, result.cursor.charOffset)

        // A9.2 — Selection 무변동 (collapsed 보존)
        assertTrue(result.selection.isCollapsed)
        assertEquals(originalCursor, result.selection.anchor)
        assertEquals(originalCursor, result.selection.focus)

        // A9.3 — Document 무변동 (referential identity)
        assertSame(builder.document, result.document)

        // A9.4 — outcome 은 NoOp
        assertTrue(result.outcome is ExecutionOutcome.NoOp)
    }

    // =================================================================================
    // A10 — null hitTestText + 비-collapsed selection(forward, 단일 paragraph) →
    // 그 selection 을 Document 순서 시작점으로 접는다(anchor 가 이미 시작점).
    // =================================================================================

    @Test
    fun `MoveCursor with Coordinate target on unresolved hit collapses forward selection to its Document order start`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val anchor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 2)
        val focus = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 8)
        val originalSelection = Selection(anchor = anchor, focus = focus)

        // hitTestText null 시뮬레이션 — 히트는 성립했으나 텍스트로 해상되지 않은 tap.
        stubLayoutEngine.stubTextHitResult = null

        val result = engine.execute(
            document = builder.document,
            cursor = focus,
            selection = originalSelection,
            command = EditorCommand.MoveCursor(
                target = CursorTarget.Coordinate(
                    pageId = builder.permanentPageIds.first(),
                    pointPageLocal = PointEMU(x = 999_999, y = 999_999)
                )
            )
        )

        // A10.1 — cursor 가 selection 의 Document 순서 시작점(anchor)으로 착지한다.
        assertEquals(anchor, result.cursor)

        // A10.2 — selection 도 그 지점으로 collapse.
        assertTrue(result.selection.isCollapsed)
        assertEquals(anchor, result.selection.anchor)
        assertEquals(anchor, result.selection.focus)

        // A10.3 — Document 무변동 (referential identity).
        assertSame(builder.document, result.document)

        // A10.4 — outcome 은 Coordinate 갈래 전용 reason 의 NoOp(관측 채록 보존) — 술어로 판별.
        assertTrue(result.outcome.isMoveCursorCoordinateUnresolvable())
    }

    // =================================================================================
    // A11 — null hitTestText + 비-collapsed selection(forward, cross-paragraph) →
    // 같은 착지 산식(anchor 가 앞선 paragraph 라 Document 순서 시작점).
    // =================================================================================

    @Test
    fun `MoveCursor with Coordinate target on unresolved hit collapses cross-paragraph forward selection to its Document order start`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("가나다", "라마바"))
        val anchor = Cursor(paragraphId = builder.paragraphIds[0], charOffset = 1)
        val focus = Cursor(paragraphId = builder.paragraphIds[1], charOffset = 2)
        val originalSelection = Selection(anchor = anchor, focus = focus)

        stubLayoutEngine.stubTextHitResult = null

        val result = engine.execute(
            document = builder.document,
            cursor = focus,
            selection = originalSelection,
            command = EditorCommand.MoveCursor(
                target = CursorTarget.Coordinate(
                    pageId = builder.permanentPageIds.first(),
                    pointPageLocal = PointEMU(x = 999_999, y = 999_999)
                )
            )
        )

        assertEquals(anchor, result.cursor)
        assertTrue(result.selection.isCollapsed)
        assertEquals(anchor, result.selection.anchor)
        assertSame(builder.document, result.document)
        assertEquals(
            MOVE_CURSOR_COORDINATE_UNRESOLVABLE_REASON,
            (result.outcome as ExecutionOutcome.NoOp).reason
        )
    }

    // =================================================================================
    // A12 — null hitTestText + 비-collapsed selection(backward, 단일 paragraph) →
    // cursor 가 이미 Document 순서 시작점(=focus)이라 착지 전후 무변동(회귀 대조군, RED 아님).
    // =================================================================================

    @Test
    fun `MoveCursor with Coordinate target on unresolved hit leaves cursor unchanged when it already sits at the Document order start`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val anchor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 8)
        val focus = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 2)
        val originalSelection = Selection(anchor = anchor, focus = focus)

        stubLayoutEngine.stubTextHitResult = null

        val result = engine.execute(
            document = builder.document,
            cursor = focus,
            selection = originalSelection,
            command = EditorCommand.MoveCursor(
                target = CursorTarget.Coordinate(
                    pageId = builder.permanentPageIds.first(),
                    pointPageLocal = PointEMU(x = 999_999, y = 999_999)
                )
            )
        )

        assertEquals(focus, result.cursor)
        assertTrue(result.selection.isCollapsed)
        assertEquals(focus, result.selection.anchor)
        assertSame(builder.document, result.document)
        assertEquals(
            MOVE_CURSOR_COORDINATE_UNRESOLVABLE_REASON,
            (result.outcome as ExecutionOutcome.NoOp).reason
        )
    }

    // =================================================================================
    // A13 — Direction 갈래의 미해상은 Coordinate 갈래와 다른 reason 을 유지하고(범위 대조군),
    // cursor 는 무변동이다 — 위임 분기는 target 이 Coordinate 인 경우로 좁혀야 한다.
    // =================================================================================

    @Test
    fun `MoveCursor with Direction target at document end returns target-unresolvable NoOp not the Coordinate reason`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val anchor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 2)
        val focus = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val originalSelection = Selection(anchor = anchor, focus = focus)

        val result = engine.execute(
            document = builder.document,
            cursor = focus,
            selection = originalSelection,
            command = EditorCommand.MoveCursor(
                target = CursorTarget.Direction(
                    direction = MoveDirection.Right,
                    granularity = MoveGranularity.Character
                )
            )
        )

        assertEquals(
            MOVE_CURSOR_TARGET_UNRESOLVABLE_REASON,
            (result.outcome as ExecutionOutcome.NoOp).reason
        )
        // 위임 분기는 target 이 Coordinate 인 경우로 좁혀야 한다 — Direction 미해상은 이 술어가
        // false 라야 한다.
        assertFalse(result.outcome.isMoveCursorCoordinateUnresolvable())
        assertEquals(focus, result.cursor)
        assertTrue(result.selection.isCollapsed)
        assertEquals(focus, result.selection.anchor)
    }
}
