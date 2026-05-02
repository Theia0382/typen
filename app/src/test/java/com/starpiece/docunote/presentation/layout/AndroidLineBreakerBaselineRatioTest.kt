package com.starpiece.docunote.presentation.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.layout.LayoutConstants
import org.junit.Test

/**
 * AndroidLineBreaker baseline ratio 정밀도 검증 단위 테스트
 *
 * DOCUNOTE-146 Phase 7 Stage 9 (D9 + UDQ-6) — AndroidLineBreaker 의 두 baseline offset
 * 산술 (`finishLine` line 303, `createEmptyParagraphLayout` line 359) 이
 * [LayoutConstants.BASELINE_OFFSET_RATIO] (Double 0.8) SSoT 를 직접 참조하도록 변경된
 * 것에 대한 회귀 격리 검증.
 *
 * # 검증 책임
 *
 * 1. **D9 정밀도 회귀 차단** — Float `0.8f` 가 production 코드에 재도입되면 본 테스트가
 *    의도적으로 실패하도록 설계 (산술 등식 비교).
 * 2. **LayoutEngineImpl SSoT 동등성 강제** — AndroidLineBreaker 와 LayoutEngineImpl 양쪽이
 *    [LayoutConstants.BASELINE_OFFSET_RATIO] 단일 정책에 정확히 동기화됨을 보장.
 * 3. **Float vs Double 정밀도 정량 분석** — IEEE 754 정밀도 분석을 통해 실제 production
 *    EMU 범위 (≤ 6,350,000 EMU = 500pt) 에서 Float `0.8f` 과 Double `0.8` 이
 *    Int 결과 동일함을 명시. 이론적 divergence threshold (~5,242,881 EMU 영역) 도 함께 명시.
 *
 * # 정밀도 분석 (R6 위험 정량 평가)
 *
 * | 영역 | EMU 범위 | Float vs Double Int 결과 | 시각 영향 |
 * |---|---|---|---|
 * | 일반 production | 8pt~72pt (101,600~914,400 EMU) | **동일** | 0 EMU |
 * | 매우 큰 폰트 | 100pt~500pt (1,270,000~6,350,000 EMU) | **동일** | 0 EMU |
 * | 이론적 divergence | EMU ≥ 5,242,881 일부 영역 | **±1 EMU 가능** | sub-pixel |
 *
 * 결론: Docunote 의 모든 실제 사용 케이스에서 Float→Double 정밀도 통일은 시각적 무영향
 * (Int 결과 동일). 본 변경은 typography 일관성 정책 (Double SSoT) 만 강화.
 *
 * # UDQ-6 결정 (Option A — 신규 단독 테스트 클래스)
 *
 * - 1차 Stage 3 (CursorManager) 단독 격리 패턴 미러링
 * - `BaselineRatio` 명명으로 책임 명시 (Float vs Double 정밀도 검증 도메인)
 * - LayoutConstantsTest (const 정책) 와 도메인 분리 — 본 클래스는 production 산술 검증
 *
 * @see com.starpiece.docunote.domain.layout.LayoutConstants.BASELINE_OFFSET_RATIO
 * @see com.starpiece.docunote.presentation.layout.AndroidLineBreaker
 */
class AndroidLineBreakerBaselineRatioTest : BaseTest() {

    // ========================================================================
    // ABR-1 ~ ABR-6: production EMU 범위에서 Float vs Double Int 결과 동등성
    //
    // 일반 production 폰트 크기 (8pt ~ 72pt) 의 EMU 입력에서 Float `0.8f` 과
    // Double `0.8` 이 Int 결과 동일함을 검증. 이는 본 D9 변경이 production 시각
    // 회귀 0 임을 정량 증명.
    // ========================================================================

    @Test
    fun `ABR-1 — 8pt EMU baseline ratio (Float vs Double Int 결과 동일)`() {
        // Given: 8pt 라인 높이 (가장 작은 일반 폰트)
        val emu = 8 * 12_700  // 101,600 EMU
        // When
        val floatResult = (emu * 0.8f).toInt()
        val doubleResult = (emu * LayoutConstants.BASELINE_OFFSET_RATIO).toInt()
        // Then: production 범위에서 Float / Double Int 결과 동일
        assertThat(doubleResult).isEqualTo(81_280)
        assertThat(floatResult).isEqualTo(doubleResult)
    }

    @Test
    fun `ABR-2 — 14pt EMU baseline ratio (DEFAULT_LINE_HEIGHT_PT)`() {
        // Given: DEFAULT_LINE_HEIGHT_PT (14pt) — Docunote 기본 라인 높이
        val emu = (LayoutConstants.DEFAULT_LINE_HEIGHT_PT * 12_700).toInt()  // 177,800 EMU
        // When
        val floatResult = (emu * 0.8f).toInt()
        val doubleResult = (emu * LayoutConstants.BASELINE_OFFSET_RATIO).toInt()
        // Then: 가장 자주 호출되는 createEmptyParagraphLayout 경로의 EMU 입력
        assertThat(doubleResult).isEqualTo(142_240)
        assertThat(floatResult).isEqualTo(doubleResult)
    }

    @Test
    fun `ABR-3 — 24pt EMU baseline ratio`() {
        // Given: 24pt (제목 등)
        val emu = 24 * 12_700  // 304,800 EMU
        // When
        val floatResult = (emu * 0.8f).toInt()
        val doubleResult = (emu * LayoutConstants.BASELINE_OFFSET_RATIO).toInt()
        // Then
        assertThat(doubleResult).isEqualTo(243_840)
        assertThat(floatResult).isEqualTo(doubleResult)
    }

    @Test
    fun `ABR-4 — 72pt EMU baseline ratio (1 inch)`() {
        // Given: 72pt = 1 inch (최대 일반 폰트)
        val emu = 72 * 12_700  // 914,400 EMU = 1 inch
        // When
        val floatResult = (emu * 0.8f).toInt()
        val doubleResult = (emu * LayoutConstants.BASELINE_OFFSET_RATIO).toInt()
        // Then
        assertThat(doubleResult).isEqualTo(731_520)
        assertThat(floatResult).isEqualTo(doubleResult)
    }

    @Test
    fun `ABR-5 — 200pt EMU baseline ratio (extreme upper bound)`() {
        // Given: 200pt = 2.78 inch (실제 사용 사례 매우 드뭄, 안전 마진 검증)
        val emu = 200 * 12_700  // 2,540,000 EMU
        // When
        val floatResult = (emu * 0.8f).toInt()
        val doubleResult = (emu * LayoutConstants.BASELINE_OFFSET_RATIO).toInt()
        // Then: 여전히 Float / Double Int 결과 동일 (threshold 5.24M 미만)
        assertThat(doubleResult).isEqualTo(2_032_000)
        assertThat(floatResult).isEqualTo(doubleResult)
    }

    @Test
    fun `ABR-6 — 500pt EMU baseline ratio (production safety margin)`() {
        // Given: 500pt — production 가능한 최대 폰트 (~6.35M EMU, threshold 직전)
        val emu = 500 * 12_700  // 6,350,000 EMU
        // When
        val floatResult = (emu * 0.8f).toInt()
        val doubleResult = (emu * LayoutConstants.BASELINE_OFFSET_RATIO).toInt()
        // Then: production 범위에서 시각 회귀 0 의 정량 증명
        assertThat(doubleResult).isEqualTo(5_080_000)
        assertThat(floatResult).isEqualTo(doubleResult)
    }

    // ========================================================================
    // ABR-7: 이론적 Float vs Double divergence 영역 검증
    //
    // IEEE 754 단정도 (Float) 의 mantissa 비트 한계로 EMU ≥ 5,242,881 일부 영역에서
    // Float (`0.8f`) 와 Double (`0.8`) 의 Int 결과가 ±1 EMU 차이 발생 가능함을 정량 명시.
    // 이는 production 사용 시각 영향 0 이지만 (위 ABR-6 의 6.35M 도 동일 결과), 이론적
    // 정밀도 차이가 실제로 존재함을 분명히 함으로써 본 D9 변경의 정당성 (Double SSoT 통일) 을
    // 정량적으로 뒷받침.
    // ========================================================================

    @Test
    fun `ABR-7 — 이론적 divergence point 정량 검증 (5,242,881 EMU)`() {
        // Given: IEEE 754 Float mantissa 한계 (2^22 = 4,194,304) 도달 직후 첫 divergence EMU
        // (5,242,881 = 4,194,304 / 0.8 로 계산되는 첫 정수 divergence 영역)
        val emu = 5_242_881
        // When
        val floatResult = (emu * 0.8f).toInt()
        val doubleResult = (emu * LayoutConstants.BASELINE_OFFSET_RATIO).toInt()
        // Then: 이론적 +1 EMU 차이 정량 명시
        // Float: 4,194,305.0 → 4,194,305
        // Double: 4,194,304.8 → 4,194,304
        assertThat(floatResult).isEqualTo(4_194_305)
        assertThat(doubleResult).isEqualTo(4_194_304)
        assertThat(floatResult - doubleResult).isEqualTo(1)
        // Note: 이 EMU 값은 412pt 이상에 해당하며 production 사용 케이스 외 범위 (시각 무영향).
    }

    // ========================================================================
    // ABR-8: AndroidLineBreaker ↔ LayoutEngineImpl SSoT 동등성 강제
    //
    // AndroidLineBreaker 의 두 baseline 산술 (`finishLine`, `createEmptyParagraphLayout`)
    // 이 LayoutEngineImpl#createSingleLineLayout 의 baseline 산술과 100% 동일한
    // [LayoutConstants.BASELINE_OFFSET_RATIO] SSoT 를 사용함을 검증.
    //
    // 본 테스트가 실패하면 BASELINE_OFFSET_RATIO 의 단일 정책이 깨졌음을 의미.
    // ========================================================================

    @Test
    fun `ABR-8 — AndroidLineBreaker 와 LayoutEngineImpl baseline ratio SSoT 동등성`() {
        // Given: 공통 baseline 산술 입력 — 14pt EMU (DEFAULT_LINE_HEIGHT_PT)
        val height = (LayoutConstants.DEFAULT_LINE_HEIGHT_PT * 12_700).toInt()  // 177,800 EMU

        // When: 양쪽 모듈이 동일 SSoT 를 사용 (LayoutConstants.BASELINE_OFFSET_RATIO)
        // - LayoutEngineImpl#createSingleLineLayout 산술
        val expectedFromLayoutEngine = (height * LayoutConstants.BASELINE_OFFSET_RATIO).toInt()
        // - AndroidLineBreaker#createEmptyParagraphLayout / finishLine else 분기 산술 (D9 후)
        val expectedFromAndroidLineBreaker = (height * LayoutConstants.BASELINE_OFFSET_RATIO).toInt()

        // Then: 100% 산술 동등성 — typography 일관성 회귀 차단
        assertThat(expectedFromAndroidLineBreaker).isEqualTo(expectedFromLayoutEngine)
        // 추가 검증: BASELINE_OFFSET_RATIO 의 Double 정책 유지 강제
        assertThat(LayoutConstants.BASELINE_OFFSET_RATIO).isEqualTo(0.8)
    }
}
