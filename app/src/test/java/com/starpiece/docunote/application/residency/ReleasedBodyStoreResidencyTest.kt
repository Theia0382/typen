package com.starpiece.docunote.application.residency

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.body.BodyKeys
import com.starpiece.docunote.domain.document.body.BodyUnavailableException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Test

/** 해제된 편집 세션의 대체 저장소의 상주 포트 — 고정 · 상주 맵이 없어 내릴 것이 없고, 적재가 실패해도 세대는 언제나 0 이다. */
class ReleasedBodyStoreResidencyTest {

    @Test
    fun evictsNothing_andGenerationStaysZero_evenAfterAFailedLoad() {
        assertThat(ReleasedBodyStore.evictExcept(emptySet())).isEqualTo(0)
        assertThrows(BodyUnavailableException::class.java) {
            runBlocking { ReleasedBodyStore.load(listOf(BodyKeys.newStroke())) }
        }

        assertThat(ReleasedBodyStore.residencyGeneration()).isEqualTo(0)
    }
}
