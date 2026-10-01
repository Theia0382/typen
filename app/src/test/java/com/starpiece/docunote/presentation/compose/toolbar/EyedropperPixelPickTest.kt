package com.starpiece.docunote.presentation.compose.toolbar

import android.graphics.Bitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * [pickRgbAt] — 스냅샷의 고를 영역 안 화소를 RGB 24비트로 읽는다.
 *
 * 실 Bitmap 화소를 읽으므로 `@GraphicsMode(NATIVE)` 다. 2색 Bitmap 은 `eraseColor` · `setPixel` 로
 * 만든다 — 왼쪽 절반(x < 50) 초록 `0xFF00FF00`, 오른쪽 절반 빨강 `0xFFFF0000`.
 *
 * # guard-first RED
 *
 * 스텁(항상 null)에서 영역 안 leg 가 실패하고, 영역 밖 leg 는 스텁에서도 통과하는 대조 leg 다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EyedropperPixelPickTest : BaseTest() {

    @Test
    fun `고를 영역 안 화소는 알파를 뺀 RGB 로 읽힌다`() {
        val snapshot = twoColorSnapshot(pickable = listOf(IntRect(0, 0, 100, 60)))

        assertThat(pickRgbAt(snapshot, IntOffset(10, 10))).isEqualTo(0x00FF00)
        assertThat(pickRgbAt(snapshot, IntOffset(80, 30))).isEqualTo(0xFF0000)
    }

    /** 대조 leg — 고를 영역 밖(Bitmap 안이어도)은 null. */
    @Test
    fun `고를 영역 밖 점은 null 이다`() {
        val snapshot = twoColorSnapshot(pickable = listOf(IntRect(0, 0, 40, 60)))

        assertThat(pickRgbAt(snapshot, IntOffset(80, 30))).isNull()
        assertThat(pickRgbAt(snapshot, IntOffset(-1, 10))).isNull()
    }

    private fun twoColorSnapshot(pickable: List<IntRect>): DocumentColorSnapshot {
        val bitmap = Bitmap.createBitmap(100, 60, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(0xFFFF0000.toInt())
        for (x in 0 until 50) for (y in 0 until 60) bitmap.setPixel(x, y, 0xFF00FF00.toInt())
        return DocumentColorSnapshot(bitmap, IntOffset(0, 0), pickable)
    }
}
