package com.starpiece.typen.presentation.compose.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** 편집형 입력란이 문서의 입력 focus 를 양보받는 수를 세는 순수 함수([applyEditableFocusClaimDelta]) — 순서를 바꿔도 합이 같고 음수가 되지 않는다. */
class EditableFocusClaimDeltaTest {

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
}
