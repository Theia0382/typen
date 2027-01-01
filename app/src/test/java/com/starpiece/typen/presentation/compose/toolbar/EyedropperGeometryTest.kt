package com.starpiece.typen.presentation.compose.toolbar

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Px
import org.junit.Test

/**
 * 스포이드 카드의 순수 산식 — 창 좌표 → 스냅샷 좌표, 고를 영역 판정, 돋보기 배치.
 *
 * 화소 읽기([pickRgbAt])는 Android Bitmap 을 읽으므로 [EyedropperPixelPickTest](Robolectric NATIVE)가
 * 따로 잰다. 이 클래스는 Compose 값 타입만 쓰는 순수 JVM 테스트다.
 *
 * # guard-first RED
 *
 * 최종 시그니처 스텁은 상수(`IntOffset.Zero` · `null` · `Offset.Zero`)를 돌려준다 — 원점 차 · 영역 안 ·
 * 돋보기 배치 leg 가 실패한다. 영역 오른쪽 · 아래 변 위 점이 null 인 leg 는 스텁에서도 통과하는
 * 대조 leg 다(반열린 구간 판정이 구현 뒤에도 같은 답이어야 한다). 아래로 뒤집은 돋보기의 아래 변
 * 자름 leg 는 그 경계를 지키는 봉인 leg 다(판별력은 자름을 지운 임시 변이에서 실패하는 것으로 확인한다).
 */
class EyedropperGeometryTest {

    /**
     * 스냅샷 원점이 창 원점보다 (100, 50) 오른쪽 · 아래에 있다 — delta = (100, 50).
     * 창 (150.7, 80.2) → 스냅샷 (50.7, 30.2) → 내림 (50, 30).
     */
    @Test
    fun `창 좌표는 원점 차를 빼고 내림해 스냅샷 좌표가 된다`() {
        assertThat(snapshotPointOf(Offset(150.7f, 80.2f), IntOffset(100, 50))).isEqualTo(IntOffset(50, 30))
    }

    /** 원점 차보다 위 · 왼쪽 점은 음수로 내림된다 — 창 (99.5, 49.5) → (−0.5, −0.5) → (−1, −1). */
    @Test
    fun `원점보다 위 왼쪽 점은 음수 스냅샷 좌표가 된다`() {
        assertThat(snapshotPointOf(Offset(99.5f, 49.5f), IntOffset(100, 50))).isEqualTo(IntOffset(-1, -1))
    }

    @Test
    fun `영역 안 점은 그 영역을 돌려준다 — 왼쪽 위 변은 안이다`() {
        val a = IntRect(10, 20, 110, 220)
        val b = IntRect(200, 20, 300, 220)

        assertThat(pickableRectAt(IntOffset(10, 20), listOf(a, b))).isEqualTo(a)
        assertThat(pickableRectAt(IntOffset(250, 100), listOf(a, b))).isEqualTo(b)
    }

    /** 대조 leg — 반열린 구간 `[left, right) × [top, bottom)`: 오른쪽 · 아래 변 위 점은 밖이다. */
    @Test
    fun `영역의 오른쪽 아래 변 위 점과 영역 밖 점은 null 이다`() {
        val a = IntRect(10, 20, 110, 220)

        assertThat(pickableRectAt(IntOffset(110, 100), listOf(a))).isNull()
        assertThat(pickableRectAt(IntOffset(50, 220), listOf(a))).isNull()
        assertThat(pickableRectAt(IntOffset(150, 100), listOf(a))).isNull()
    }

    /**
     * 기본은 포인터 위 — 포인터 (300, 400) · 크기 120 · 간격 24 · 컨테이너 1000 × 800.
     * x = 300 − 60 = 240, y = 400 − 24 − 120 = 256.
     */
    @Test
    fun `돋보기는 포인터 위에 가운데 맞춰 놓인다`() {
        assertThat(placeLoupe(Offset(300f, 400f), Px(120f), Px(24f), Size(1000f, 800f))).isEqualTo(Offset(240f, 256f))
    }

    /** 위가 모자라면 포인터 아래 — 포인터 (300, 100): 위 y = −44 < 0 → 아래 y = 100 + 24 = 124. */
    @Test
    fun `위 가장자리에서는 돋보기가 포인터 아래로 뒤집힌다`() {
        assertThat(placeLoupe(Offset(300f, 100f), Px(120f), Px(24f), Size(1000f, 800f))).isEqualTo(Offset(240f, 124f))
    }

    /**
     * 아래로 뒤집어도 넘치면 컨테이너 안으로 자른다 — 컨테이너 높이 200 · 포인터 (300, 100):
     * 위 y = −44 < 0 → 아래 y = 124 → 상한 200 − 120 = 80 으로 잘림.
     */
    @Test
    fun `아래로 뒤집은 돋보기가 넘치면 컨테이너 아래 변에 맞춰 잘린다`() {
        assertThat(placeLoupe(Offset(300f, 100f), Px(120f), Px(24f), Size(1000f, 200f))).isEqualTo(Offset(240f, 80f))
    }

    /** x 는 컨테이너 안으로 clamp — 왼쪽 (30 → −30 → 0), 오른쪽 (990 → 930 → 1000 − 120 = 880). */
    @Test
    fun `돋보기 x 는 컨테이너 안으로 잘린다`() {
        assertThat(placeLoupe(Offset(30f, 400f), Px(120f), Px(24f), Size(1000f, 800f))).isEqualTo(Offset(0f, 256f))
        assertThat(placeLoupe(Offset(990f, 400f), Px(120f), Px(24f), Size(1000f, 800f))).isEqualTo(Offset(880f, 256f))
    }
}
