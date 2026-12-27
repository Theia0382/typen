package com.starpiece.typen.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Test

/**
 * 편집형 양보(claim) 판정 순수 함수 단위 테스트 — [shouldReclaimImeFocus] 를 직접 부른다. 양보 수를 세는 쪽은 `core/ui` 의
 * `EditableFocusClaimDeltaTest` 가 본다.
 *
 * # 검증 시나리오
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | **C-6e** | [shouldReclaimImeFocus] 진리표 4조합 | `imeHasFocus=false` 이면 `editableFocusClaims` 축이 결과를 가른다(claims=0→true, claims=1→false) |
 *
 * C-6e 는 **특성화(characterization) 테스트**다 — 기대값이 production 판정식과 같은 커밋에서
 * 함께 이동했으므로 Stage 5→6 전환의 독립 증거가 아니다(전환의 증거는 오라클이 움직이지 않은
 * 실노드 하네스 C-1 과, production 심볼을 되돌려 RED 를 재현한 Fix-up 의 재실측이다). 본
 * 테스트가 봉인하는 것은 현행 진리표의 **회귀 고정**이다.
 */
class EditableFocusClaimTest : BaseTest() {

    // ================================================================================
    // C-6e — shouldReclaimImeFocus 진리표 (claims 축 미반영이 이 Stage 의 진리표에 드러난다)
    // ================================================================================

    /**
     * IME 필드가 이미 focus 를 쥐면(imeHasFocus=true), claims 값과 무관하게 재획득 불요(false).
     */
    @Test
    fun c6e_imeHasFocus_neverReclaims_regardlessOfClaims() {
        assertThat(shouldReclaimImeFocus(imeHasFocus = true, editableFocusClaims = 0)).isFalse()
        assertThat(shouldReclaimImeFocus(imeHasFocus = true, editableFocusClaims = 1)).isFalse()
    }

    /**
     * IME 필드가 focus 를 잃으면(imeHasFocus=false), `editableFocusClaims` 축이 결과를 가른다 —
     * claims=0(편집형 보유자 없음)이면 재획득이 발화(true)하고, claims=1(편집형 보유자가
     * 양보 claim 을 쥠)이면 재요청이 억제된다(false — Stage 5 시점에는 이 조합도 true 였다).
     *
     * 이 기대값은 production 판정식과 같은 커밋에서 함께 이동했으므로 전환의 독립 증거가
     * 아니다(클래스 KDoc 의 특성화 성격 참조) — 현행 진리표의 회귀 고정이 본 케이스의 역할이다.
     */
    @Test
    fun c6e_imeLosesFocus_reclaimsOnlyWhenNoClaims() {
        assertThat(shouldReclaimImeFocus(imeHasFocus = false, editableFocusClaims = 0)).isTrue()
        assertThat(shouldReclaimImeFocus(imeHasFocus = false, editableFocusClaims = 1)).isFalse()
    }
}
