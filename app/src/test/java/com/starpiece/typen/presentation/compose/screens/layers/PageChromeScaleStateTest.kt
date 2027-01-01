package com.starpiece.typen.presentation.compose.screens.layers

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateObserver
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.Px
import com.starpiece.typen.viewport.TransformState
import com.starpiece.typen.core.testing.BaseTest
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * G9 — 페이지 chrome 레이어에 넘기는 배율 상태([pageChromeScaleState])가 배율이 바뀔 때만 읽는 쪽을 무효화하는지 가드한다.
 *
 * chrome 레이어는 테두리 두께(화면 1 px)를 배율로 나눠 그리므로 그리기 단계에서 배율을 읽는다. 그 읽기가 변환 전체에 묶이면
 * offset 만 바뀌는 pan 프레임마다 chrome 레이어가 다시 기록된다. 그리기 단계의 상태 읽기 관측은 Compose 의
 * [SnapshotStateObserver] 가 맡으므로, 같은 관측기로 배율 상태를 읽는 범위를 등록하고 변경 통지 수를 센다 — offset 만 바뀐
 * 변환은 0 회, 배율이 바뀐 변환은 1 회여야 한다.
 *
 * 실제 다시 기록 횟수는 이 계층이 관측하지 못한다(Robolectric 에서 Compose `Canvas` 그리기 람다가 돌지 않는다) — 이 가드는
 * 무효화 계기만 본다.
 */
class PageChromeScaleStateTest : BaseTest() {

    private val observer = SnapshotStateObserver { it() }
    private val transform = mutableStateOf(TransformState(scale = 0.5f, offsetX = Px(0f), offsetY = Px(0f)))
    private var invalidations = 0

    @Before
    fun start() {
        observer.start()
    }

    @After
    fun stop() {
        observer.stop()
        observer.clear()
    }

    private fun observe(read: () -> Float) {
        observer.observeReads(Unit, onValueChangedForScope = {
            invalidations++
            observe(read)
        }) { read() }
    }

    private fun apply(change: (TransformState) -> TransformState) {
        transform.value = change(transform.value)
        Snapshot.sendApplyNotifications()
    }

    @Test
    fun `offset 만 바뀐 변환은 배율 상태를 읽는 쪽을 무효화하지 않는다`() {
        val scale = pageChromeScaleState { transform.value }
        observe { scale.value }

        apply { it.copy(offsetX = Px(120f), offsetY = Px(40f)) }
        apply { it.copy(offsetY = Px(900f)) }

        assertWithMessage("pan(offset 만 변경) 의 무효화 수").that(invalidations).isEqualTo(0)
    }

    @Test
    fun `배율이 바뀐 변환은 배율 상태를 읽는 쪽을 한 번 무효화한다`() {
        val scale = pageChromeScaleState { transform.value }
        observe { scale.value }

        apply { it.copy(scale = 0.75f) }

        assertWithMessage("pinch(배율 변경) 의 무효화 수").that(invalidations).isEqualTo(1)
        assertWithMessage("무효화 뒤 읽은 배율").that(scale.value).isEqualTo(0.75f)
    }

    @Test
    fun `대조 — 변환을 직접 읽는 쪽은 offset 만 바뀌어도 무효화된다`() {
        observe { transform.value.scale }

        apply { it.copy(offsetX = Px(120f)) }

        assertWithMessage("변환 직접 읽기의 pan 무효화 수").that(invalidations).isEqualTo(1)
    }
}
