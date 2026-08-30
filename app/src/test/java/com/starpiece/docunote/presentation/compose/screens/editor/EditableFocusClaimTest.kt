package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.editor.applyEditableFocusClaimDelta
import com.starpiece.docunote.presentation.compose.editor.shouldReclaimImeFocus
import org.junit.Test

/**
 * 편집형 양보(claim) 판정 순수 함수 단위 테스트 — [applyEditableFocusClaimDelta] /
 * [shouldReclaimImeFocus] 의 SSoT 를 replica 없이 직접 검증한다(production 이 소비하는 함수를
 * 그대로 호출 — forward 재유도 아님).
 *
 * # 검증 시나리오
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | **C-6a** | 두 순열(A-false→B-true / B-true→A-false) net 보존, 이중 release, 음수 하한 | [applyEditableFocusClaimDelta] 결정론 (R3) |
 * | **C-6e** | [shouldReclaimImeFocus] 진리표 4조합 | `imeHasFocus=false` 이면 `editableFocusClaims` 축이 결과를 가른다(claims=0→true, claims=1→false) |
 *
 * C-6e 는 **특성화(characterization) 테스트**다 — 기대값이 production 판정식과 같은 커밋에서
 * 함께 이동했으므로 Stage 5→6 전환의 독립 증거가 아니다(전환의 증거는 오라클이 움직이지 않은
 * 실노드 하네스 C-1 과, production 심볼을 되돌려 RED 를 재현한 Fix-up 의 재실측이다). 본
 * 테스트가 봉인하는 것은 현행 진리표의 **회귀 고정**이다.
 */
class EditableFocusClaimTest : BaseTest() {

    // ================================================================================
    // C-6a — applyEditableFocusClaimDelta
    // ================================================================================

    /**
     * 순열 1 — A 해제(false) 먼저, B 획득(true) 나중. 필드 A 가 이미 claim 을 쥔 상태(카운터 1)에서
     * 시작해 두 전이(A 해제, B 획득)를 이 순서로 적용해도 최종 카운터는 1 로 settle 한다.
     */
    @Test
    fun c6a_permutation_aFalseThenBTrue_netsToOne() {
        var claims = 1 // A 가 이미 claim 을 쥔 상태에서 트랜잭션 시작
        claims = applyEditableFocusClaimDelta(claims, focused = false) // A release
        claims = applyEditableFocusClaimDelta(claims, focused = true) // B claim
        assertThat(claims).isEqualTo(1)
    }

    /** 순열 2 — B 획득(true) 먼저, A 해제(false) 나중. 순서를 뒤집어도 net 은 동일하게 1. */
    @Test
    fun c6a_permutation_bTrueThenAFalse_netsToOne() {
        var claims = 1
        claims = applyEditableFocusClaimDelta(claims, focused = true) // B claim
        claims = applyEditableFocusClaimDelta(claims, focused = false) // A release
        assertThat(claims).isEqualTo(1)
    }

    /** 이중 release — 이미 0 인 카운터에 release 가 한 번 더 와도 음수로 내려가지 않는다. */
    @Test
    fun c6a_doubleRelease_doesNotUnderflow() {
        var claims = 0
        claims = applyEditableFocusClaimDelta(claims, focused = false)
        assertThat(claims).isEqualTo(0)
    }

    /** 음수 하한 — 단일 release 가 0 카운터에 적용돼도 결과는 0 이상이다. */
    @Test
    fun c6a_singleRelease_fromZero_coercesToZero() {
        assertThat(applyEditableFocusClaimDelta(0, focused = false)).isEqualTo(0)
    }

    /** 획득(true) 은 단순 +1. */
    @Test
    fun c6a_claim_incrementsByOne() {
        assertThat(applyEditableFocusClaimDelta(0, focused = true)).isEqualTo(1)
        assertThat(applyEditableFocusClaimDelta(1, focused = true)).isEqualTo(2)
    }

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
