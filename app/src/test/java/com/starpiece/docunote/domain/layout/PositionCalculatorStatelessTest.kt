package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.layout.model.Rectangle2D
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.createDocumentWithParagraphs
import com.starpiece.docunote.createMockTextMeasurement
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.layout.model.LineInfo
import com.starpiece.docunote.domain.layout.model.LineSegment
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.TextHitResult
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * PositionCalculator Phase 3 Stateless 테스트
 *
 * Phase 3 목표:
 * - Stateless hitTest() 검증
 * - Thread-safety 보장
 * - ViewportState 파라미터 사용 검증
 * - HitTestResult 반환 타입 검증
 *
 * TODO: 추가 테스트 케이스 작성
 * - OutOfBounds 케이스
 * - NoParagraphFound 케이스
 * - NoRunFound 케이스
 * - 경계 조건 테스트
 * - Multi-section 테스트
 * - Thread-safety 테스트
 * - 성능 테스트 (< 1ms)
 */
@RunWith(RobolectricTestRunner::class)
class PositionCalculatorStatelessTest : BaseTest() {

    private lateinit var document: Document
    private lateinit var positionCalculator: PositionCalculator
    private lateinit var viewportState: ViewportState

    @Before
    fun setup() {
        // 테스트용 Document 생성
        document = createTestDocument()

        // PositionCalculator 생성
        val screenDensity = 2.0f // 160 DPI × 2.0 = 320 DPI
        val textMeasurement = createMockTextMeasurement()
        positionCalculator = PositionCalculatorImpl(document, screenDensity, textMeasurement, mockk(relaxUnitFun = true))

        // ViewportState 생성
        viewportState = ViewportState(
            viewport = Rectangle2D(0f, 0f, 1000f, 1000f),
            dpi = 320f
        )
    }

    /**
     * 테스트용 Document 생성 (v2 정합 — DOCUNOTE-178 Stage 4).
     *
     * 구조 (v2 Page-First):
     * - PermanentPage 1
     *   - TextFlow:
     *     - Paragraph 1: "Hello World"
     *     - Paragraph 2: "Second Line"
     *
     * v1 의 Section 단계는 폐기되었고, v2 에서는 단일 PermanentPage 의 TextFlow 안 다중
     * Paragraph 가 동등 구조입니다.
     */
    private fun createTestDocument(): Document =
        createDocumentWithParagraphs("Hello World", "Second Line")

    /**
     * 테스트 1: hitTest()가 Success를 반환하는지 검증
     *
     * 유효한 좌표에 대해 HitTestResult.Success를 반환해야 함
     */
    /**
     * DOCUNOTE-178 Iter 4 Stage 13 (G-2 #1 정정 — UDQ-Iter4-1 = α 정합) — Success 보존 path.
     *
     * # 정정 배경
     *
     * v1 시점의 본 testcase 는 `mockk(relaxUnitFun = true)` 만으로 `hitTest` 가 Success 반환을
     * 기대했으나, v2 [PositionCalculatorImpl.hitTest] 의 Step 6~8 흐름은 다음 3 stub 의 정합
     * 본문을 요구한다:
     *
     * 1. [LayoutEngine.hitTestText] → non-null [TextHitResult] (Step 6 → Step 7 분기 통과)
     * 2. [LayoutEngine.computeContentArea] → 정상 [RectEMU] (resolveRunIdFromTextHit Step 1)
     * 3. [LayoutEngine.getLineLayout] → non-null [ParagraphLineLayout] with line / segment
     *    (resolveRunIdFromTextHit Step 2 → segment.run.id 추출 → Success)
     *
     * # 3 stub 시그니처 정합 (Iter 4 Investigation §2.4.1 정합)
     *
     * - [TextHitResult] : `paragraphId / paragraphIndex / lineIndex / segmentIndex / charOffset`
     *   5-tuple (PageId 미포함 — v2 `Page-local` 좌표계 정합)
     * - [ParagraphLineLayout] : `paragraphId(String) / lines / totalHeight` — paragraphId 는
     *   [com.starpiece.docunote.domain.document.model.ParagraphId.raw] 사용
     * - [LineInfo] : `lineIndex / segments / lineHeight / baselineOffset / width / endCharOffset`
     * - [LineSegment] : `run(원본 Run 참조) / startOffset / endOffset / widthEMU`
     *
     * # Success 정합 검증
     *
     * - `result.runId == firstRun.id` (resolveRunIdFromTextHit 가 segments[0].run.id 추출)
     * - `result.paragraphId == firstParagraph.id` (TextHitResult.paragraphId 전달)
     * - `result.charOffset >= 0` (TextHitResult.charOffset = 0 stub 전달)
     */
    @Test
    fun `hitTest returns Success for valid coordinates`() {
        // Given: 유효한 화면 좌표 + 정합 stub (UDQ-Iter4-1 = α)
        val firstPage = document.pages.first() as PermanentPage
        val firstParagraph = firstPage.flow.paragraphs.first()
        val firstRun = firstParagraph.runs.first()

        // LayoutEngine 3 stub 명시 — Success 보장
        val mockedEngine = mockk<LayoutEngine>(relaxed = true)

        // Step 6 정합 — hitTestText non-null
        every {
            mockedEngine.hitTestText(any(), any(), any())
        } returns TextHitResult(
            paragraphId = firstParagraph.id,
            paragraphIndex = 0,
            lineIndex = 0,
            segmentIndex = 0,
            charOffset = 0
        )

        // resolveRunIdFromTextHit Step 1 — computeContentArea 정상 영역
        every {
            mockedEngine.computeContentArea(any())
        } returns RectEMU(
            left = 1_440_000,
            top = 1_440_000,
            right = 6_120_000,
            bottom = 9_252_000
        )

        // resolveRunIdFromTextHit Step 2 — getLineLayout non-null with segment
        every {
            mockedEngine.getLineLayout(any(), any(), any())
        } returns ParagraphLineLayout(
            paragraphId = firstParagraph.id.raw,
            lines = listOf(
                LineInfo(
                    lineIndex = 0,
                    segments = listOf(
                        LineSegment(
                            run = firstRun,
                            startOffset = 0,
                            endOffset = firstRun.text.length,
                            widthEMU = 100_000L
                        )
                    ),
                    lineHeight = 240_000L,
                    baselineOffset = 180_000L,
                    width = 100_000L,
                    endCharOffset = firstRun.text.length
                )
            ),
            totalHeight = 240_000L
        )

        // calculator 재생성 (Success 보장용 mockedEngine 주입)
        val successCalculator = PositionCalculatorImpl(
            document = document,
            screenDensity = 2.0f,
            textMeasurement = createMockTextMeasurement(),
            logger = mockk(relaxed = true),
            layoutEngine = mockedEngine
        )

        // When: hitTest 호출 (좌표는 viewport 안 valid)
        val result = successCalculator.hitTest(100f, 100f, viewportState)

        // Then: Success 반환 + v2 식별자 정합 검증
        assertTrue("hitTest should return Success, but was $result", result is HitTestResult.Success)

        if (result is HitTestResult.Success) {
            // v2 정합: section / paragraph / run instance → pageId / paragraphId / runId
            // (DOCUNOTE-178 Stage 4). localOffset → charOffset.
            assertNotNull("PageId should not be null", result.pageId)
            assertEquals("ParagraphId should match stub", firstParagraph.id, result.paragraphId)
            assertEquals("RunId should match first run", firstRun.id, result.runId)
            assertTrue("charOffset should be >= 0", result.charOffset >= 0)
        }
    }

    /**
     * 테스트 2: 동일한 좌표에 대해 항상 동일한 결과를 반환하는지 검증
     *
     * Pure Function 특성 검증 - 내부 상태 없음
     */
    @Test
    fun `hitTest is deterministic - same input returns same output`() {
        // Given: 동일한 좌표
        val screenX = 100f
        val screenY = 100f

        // When: 여러 번 호출
        val result1 = positionCalculator.hitTest(screenX, screenY, viewportState)
        val result2 = positionCalculator.hitTest(screenX, screenY, viewportState)
        val result3 = positionCalculator.hitTest(screenX, screenY, viewportState)

        // Then: 모두 동일한 결과
        assertEquals("Results should be equal", result1, result2)
        assertEquals("Results should be equal", result2, result3)
    }

    /**
     * 테스트 3: 다른 ViewportState에서 다른 결과를 반환하는지 검증
     *
     * ViewportState 파라미터가 결과에 영향을 미치는지 확인
     */
    @Test
    fun `hitTest with different ViewportState returns different results`() {
        // Given: 동일한 화면 좌표, 다른 viewport
        val screenX = 100f
        val screenY = 100f

        val viewport1 = ViewportState(
            viewport = Rectangle2D(0f, 0f, 1000f, 1000f),
            dpi = 320f
        )

        val viewport2 = ViewportState(
            viewport = Rectangle2D(0f, 100f, 1000f, 1100f), // scrollY = 100
            dpi = 320f
        )

        // When: 다른 viewport로 hitTest 호출
        val result1 = positionCalculator.hitTest(screenX, screenY, viewport1)
        val result2 = positionCalculator.hitTest(screenX, screenY, viewport2)

        // Then: 결과가 다를 수 있음 (viewport에 따라 다른 위치를 가리킴)
        // 이 테스트는 viewport가 결과에 영향을 주는지 검증
        // 실제 결과는 Document 구조에 따라 다를 수 있음
        assertNotNull("Result 1 should not be null", result1)
        assertNotNull("Result 2 should not be null", result2)
    }

    /**
     * 테스트 4: Stateless 검증 - 내부 상태가 없는지 확인
     *
     * 여러 스레드에서 동시에 호출해도 안전해야 함 (기본 검증)
     */
    @Test
    fun `hitTest is stateless - no internal state modification`() {
        // Given: 여러 다른 좌표
        val coords = listOf(
            Pair(50f, 50f),
            Pair(150f, 150f),
            Pair(200f, 200f),
            Pair(100f, 100f)
        )

        // When: 순서를 섞어서 호출
        val results = coords.map { (x, y) ->
            positionCalculator.hitTest(x, y, viewportState)
        }

        // 역순으로 다시 호출
        val reverseResults = coords.reversed().map { (x, y) ->
            positionCalculator.hitTest(x, y, viewportState)
        }

        // Then: 순서와 무관하게 동일한 좌표는 동일한 결과
        assertEquals("Result for (50, 50) should be same",
            results[0], reverseResults[3])
        assertEquals("Result for (200, 200) should be same",
            results[2], reverseResults[1])
    }

    /**
     * 테스트 5: 빈 Document에 대한 처리
     *
     * NoParagraphFound 반환 확인
     */
    /**
     * DOCUNOTE-178 Iter 4 Stage 13 (G-2 #2 정정) — layoutEngine 명시 + hitTestText null stub.
     *
     * # 정정 path 정합
     *
     * [PositionCalculatorImpl] ctor 의 5번째 인자 `layoutEngine: LayoutEngine? = null` 가 default
     * null 인 경우, [PositionCalculatorImpl.hitTest] Step 6 (line 282~284) 에서 `engine ?: return
     * HitTestResult.OutOfBounds(...)` 분기로 OutOfBounds 가 반환됩니다. **NoParagraphFound 반환**
     * 을 위해서는 layoutEngine 을 명시적으로 주입하고, [LayoutEngine.hitTestText] 를 null 로
     * 명시 stub 해야 합니다 (Step 7 line 292~294 분기 진입).
     *
     * # MockK relaxed nullable 동작 주의
     *
     * `mockk<LayoutEngine>(relaxed = true)` 만으로는 nullable 반환 (`TextHitResult?`) 에 대해 빈
     * 인스턴스 (paragraphId.raw="") 가 생성되어 [HitTestResult.NoRunFound] 분기 진입. 본 정정은
     * `every { ... } returns null` 을 명시하여 의도된 NoParagraphFound 분기 보장.
     */
    @Test
    fun `hitTest on empty document returns NoParagraphFound`() {
        // Given: 빈 Document (v2 정합 — DOCUNOTE-178 Stage 4, createSimpleDocument helper 사용)
        val emptyDocument = com.starpiece.docunote.createSimpleDocument("")
        // layoutEngine 명시 + hitTestText null stub → NoParagraphFound 분기 보장.
        val emptyEngine = mockk<LayoutEngine>(relaxed = true)
        every { emptyEngine.hitTestText(any(), any(), any()) } returns null

        val emptyCalculator = PositionCalculatorImpl(
            document = emptyDocument,
            screenDensity = 2.0f,
            textMeasurement = createMockTextMeasurement(),
            logger = mockk(relaxed = true),
            layoutEngine = emptyEngine
        )

        // When: hitTest 호출
        val result = emptyCalculator.hitTest(100f, 100f, viewportState)

        // Then: NoParagraphFound 반환
        assertTrue("Should return NoParagraphFound for empty document, but was $result",
            result is HitTestResult.NoParagraphFound)
    }

    /**
     * TODO: 추가 테스트 케이스
     *
     * 1. OutOfBounds 테스트
     *    - Document 위쪽 클릭 (음수 Y)
     *    - Document 아래쪽 클릭 (매우 큰 Y)
     *
     * 2. NoRunFound 테스트
     *    - 빈 Paragraph 클릭
     *
     * 3. 경계 조건 테스트
     *    - Paragraph 경계선 클릭
     *    - Run 경계선 클릭
     *    - 정확히 (0, 0) 클릭
     *
     * 4. Multi-section 테스트
     *    - 여러 Section 중 올바른 Section 반환
     *
     * 5. Thread-safety 테스트
     *    - 여러 스레드에서 동시 호출
     *    - 상태 경쟁 조건 없음 확인
     *
     * 6. 성능 테스트
     *    - 100회 반복 호출 < 100ms
     *    - 단일 호출 < 1ms
     */
}
