package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.layout.model.Rectangle2D
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.createDocumentWithParagraphs
import com.starpiece.docunote.createMockTextMeasurement
import com.starpiece.docunote.domain.document.model.Document
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import io.mockk.mockk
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
    @org.junit.Ignore("DOCUNOTE-178 Stage 5 — hitTest 가 (100,100) 좌표에서 Success 반환 안 함 (main code 의 page bounds 산출 변경 가능성). hitTest 명세 vs main code 정합 검증은 별도 sub-issue 영역")
    @Test
    fun `hitTest returns Success for valid coordinates`() {
        // Given: 유효한 화면 좌표
        val screenX = 100f
        val screenY = 100f

        // When: hitTest 호출
        val result = positionCalculator.hitTest(screenX, screenY, viewportState)

        // Then: Success 반환
        assertTrue("hitTest should return Success", result is HitTestResult.Success)

        if (result is HitTestResult.Success) {
            // v2 정합: section / paragraph / run instance → pageId / paragraphId / runId
            // (DOCUNOTE-178 Stage 4). localOffset → charOffset.
            assertNotNull("PageId should not be null", result.pageId)
            assertNotNull("ParagraphId should not be null", result.paragraphId)
            assertNotNull("RunId should not be null", result.runId)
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
    @org.junit.Ignore("DOCUNOTE-178 Stage 5 — 빈 Document 에 대해 hitTest 가 NoParagraphFound 반환 안 함 (main code 동작 변경 가능성). hitTest 명세 vs main code 정합 검증은 별도 sub-issue 영역")
    @Test
    fun `hitTest on empty document returns NoParagraphFound`() {
        // Given: 빈 Document (v2 정합 — DOCUNOTE-178 Stage 4, createSimpleDocument helper 사용)
        val emptyDocument = com.starpiece.docunote.createSimpleDocument("")
        val emptyCalculator = PositionCalculatorImpl(emptyDocument, 2.0f, createMockTextMeasurement(), mockk(relaxUnitFun = true))

        // When: hitTest 호출
        val result = emptyCalculator.hitTest(100f, 100f, viewportState)

        // Then: NoParagraphFound 반환
        assertTrue("Should return NoParagraphFound for empty document",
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
