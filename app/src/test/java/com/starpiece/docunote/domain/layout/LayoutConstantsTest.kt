package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import org.junit.Test

/**
 * LayoutConstants 단위 테스트
 *
 * DOCUNOTE-146 Stage 7 (UDQ-2) — BASELINE_OFFSET_RATIO SSoT 검증.
 *
 * 검증 항목:
 * 1. [LayoutConstants.FIRST_PARAGRAPH_OFFSET_PT] 값 정확성
 * 2. [LayoutConstants.DEFAULT_LINE_HEIGHT_PT] 값 정확성
 * 3. [LayoutConstants.DEFAULT_FONT_SIZE_PT] 값 정확성
 * 4. [LayoutConstants.BASELINE_OFFSET_RATIO] 값 정확성 (UDQ-2, 신규)
 * 5. [LayoutConstants.BASELINE_OFFSET_RATIO] 산술 적용 검증
 *
 * 허용 오차: 0 (정수/Double 정확값 비교)
 */
class LayoutConstantsTest : BaseTest() {

    // ========================================================================
    // Test 1: FIRST_PARAGRAPH_OFFSET_PT 값 정확성
    // ========================================================================

    @Test
    fun `FIRST_PARAGRAPH_OFFSET_PT should equal 30f`() {
        assertThat(LayoutConstants.FIRST_PARAGRAPH_OFFSET_PT).isEqualTo(30f)
    }

    // ========================================================================
    // Test 2: DEFAULT_LINE_HEIGHT_PT 값 정확성
    // ========================================================================

    @Test
    fun `DEFAULT_LINE_HEIGHT_PT should equal 14f`() {
        assertThat(LayoutConstants.DEFAULT_LINE_HEIGHT_PT).isEqualTo(14.0f)
    }

    // ========================================================================
    // Test 3: DEFAULT_FONT_SIZE_PT 값 정확성
    // ========================================================================

    @Test
    fun `DEFAULT_FONT_SIZE_PT should equal 14f`() {
        assertThat(LayoutConstants.DEFAULT_FONT_SIZE_PT).isEqualTo(14.0f)
    }

    // ========================================================================
    // Test 4: BASELINE_OFFSET_RATIO 값 정확성 (UDQ-2)
    // ========================================================================

    @Test
    fun `BASELINE_OFFSET_RATIO should equal 0_8 (UDQ-2)`() {
        // Given: UDQ-2 결정 — BASELINE_OFFSET_RATIO 는 0.8 (라인 높이 대비 80% baseline)
        // When & Then
        assertThat(LayoutConstants.BASELINE_OFFSET_RATIO).isEqualTo(0.8)
    }

    // ========================================================================
    // Test 5: BASELINE_OFFSET_RATIO 산술 검증
    //         LayoutEngineImpl.createSingleLineLayout 의 baselineOffset 계산 동등성
    // ========================================================================

    @Test
    fun `BASELINE_OFFSET_RATIO should produce same offset as legacy 0_8 magic`() {
        // Given: 라인 높이 (예: 14pt = 177800 EMU 등 다양한 케이스)
        val testHeights = listOf(0, 100, 1000, 14000, 177800, Int.MAX_VALUE / 2)

        // When & Then: legacy magic (height * 0.8).toInt() 과 동일 결과 보장
        testHeights.forEach { height ->
            val legacyOffset = (height * 0.8).toInt()
            val ssotOffset = (height * LayoutConstants.BASELINE_OFFSET_RATIO).toInt()
            assertThat(ssotOffset).isEqualTo(legacyOffset)
        }
    }

    // ========================================================================
    // Test 6: BASELINE_OFFSET_RATIO 타입 검증 (Double — Int.toDouble() 자연 결합)
    // ========================================================================

    @Test
    fun `BASELINE_OFFSET_RATIO type should be Double for Int multiplication`() {
        // Given: const val BASELINE_OFFSET_RATIO: Double = 0.8
        // When: Int * Double = Double 자연 결합 (LayoutEngineImpl.createSingleLineLayout 패턴)
        val height = 1000
        val result = height * LayoutConstants.BASELINE_OFFSET_RATIO

        // Then: Double 타입 결과 (Int 캐스팅은 호출자 책임)
        assertThat(result).isEqualTo(800.0)
    }
}
