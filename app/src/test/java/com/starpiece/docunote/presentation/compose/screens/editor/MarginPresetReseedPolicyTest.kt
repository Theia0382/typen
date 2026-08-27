package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.presentation.compose.editor.shouldReseedMarginPreset
import org.junit.Test

/**
 * [shouldReseedMarginPreset] 순수 판정 함수 단위 테스트 (T12) — 여백 프리셋 재-seed 발화를
 * owner PageId "전환" 국면에만 한정하는 진리표를 봉인한다.
 *
 * production 이 소비하는 함수를 replica 없이 직접 호출한다(forward 재유도 아님). 이 함수는
 * `margins` 값을 입력으로 받지 않는다 — 같은 owner 안 값 변화(사용자 mm 편집·Undo)로는 구조적으로
 * true 를 낼 수 없다는 것이 219 재발 방지 2차 방어다.
 */
class MarginPresetReseedPolicyTest : BaseTest() {

    private val pageA = PageId("page-a")
    private val pageB = PageId("page-b")

    /** (A,A) — 같은 owner. 미발화(같은 페이지 안 값 변화로 명시 CUSTOM 을 덮지 않는다). */
    @Test
    fun samePage_doesNotFire() {
        assertThat(shouldReseedMarginPreset(pageA, pageA)).isFalse()
    }

    /** (A,B) — owner 전환. 유일한 발화 국면(D6=B). */
    @Test
    fun ownerTransition_fires() {
        assertThat(shouldReseedMarginPreset(pageA, pageB)).isTrue()
    }

    /** (A,null) — 전이 창(owner 해상 실패로 진입). 미발화·판정 보류. */
    @Test
    fun transitionToNull_doesNotFire() {
        assertThat(shouldReseedMarginPreset(pageA, null)).isFalse()
    }

    /** (null,B) — 전이 창에서 owner 복귀. 최초 컴포지션과 구분 불가라 미발화(진리표 봉인). */
    @Test
    fun transitionFromNull_doesNotFire() {
        assertThat(shouldReseedMarginPreset(null, pageB)).isFalse()
    }

    /** (null,null) — 양쪽 모두 해상 실패. 미발화. */
    @Test
    fun bothNull_doesNotFire() {
        assertThat(shouldReseedMarginPreset(null, null)).isFalse()
    }
}
