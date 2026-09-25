package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * [placePaletteCard] 의 배치 사다리(시작 정렬 → 끝 정렬 → clamp fallback, 아래 → 위 →
 * clamp fallback)를 순수 JVM 리터럴로 봉인한다. 기대값은 이 파일 안에서 수기로 미리 계산해
 * 적은 독립 리터럴이며, 함수 자신의 산식을 재유도하지 않는다.
 *
 * 순수 함수 테스트라 Robolectric 이 필요 없다 — [PaletteModalWindowTest] 와 러너가 다르다.
 */
class PaletteModalPlacementTest {

    /**
     * 앵커 (1196,150,1244,198), 카드 240×300, 컨테이너 1280×800, 여백 48px.
     *
     * x: 시작 정렬 1196+240=1436>1280 기각 → 끝 정렬 1244−240=1004(0≤1004·1244≤1280) 채택.
     * y: 아래 배치 198+300=498≤752(=800−48)·198≥48 → 채택. 결과 (1004,198).
     */
    @Test
    fun `앵커 오른쪽이 좁아 끝 정렬로 x가 밀리고 y는 아래 배치`() {
        val offset = placePaletteCard(
            anchor = IntRect(1196, 150, 1244, 198),
            card = IntSize(240, 300),
            container = IntSize(1280, 800),
            verticalMarginPx = 48,
        )
        assertThat(offset).isEqualTo(IntOffset(1004, 198))
    }

    /**
     * 앵커 (1196,600,1244,648), 카드 240×390, 컨테이너 1280×800.
     *
     * y: 아래 배치 648+390=1038>752 기각 → 위 배치 600−390=210(≥48·+390=600≤752) 채택.
     * x 는 위 case와 같은 끝 정렬 1004. 결과 (1004,210).
     */
    @Test
    fun `아래에 자리가 없으면 위 배치로 flip`() {
        val offset = placePaletteCard(
            anchor = IntRect(1196, 600, 1244, 648),
            card = IntSize(240, 390),
            container = IntSize(1280, 800),
            verticalMarginPx = 48,
        )
        assertThat(offset).isEqualTo(IntOffset(1004, 210))
    }

    /**
     * 앵커 (1196,300,1244,348), 카드 240×390, 컨테이너 1280×470(IME 330px 차감 — H−m=422).
     *
     * y: 아래 348+390=738>422 기각, 위 300−390=−90<48 기각 → fallback
     * (H−m−h)=470−48−390=32. x 는 끝 정렬 1004. 결과 (1004,32).
     */
    @Test
    fun `위아래 모두 불가하면 컨테이너 하단 고정 fallback`() {
        val offset = placePaletteCard(
            anchor = IntRect(1196, 300, 1244, 348),
            card = IntSize(240, 390),
            container = IntSize(1280, 470),
            verticalMarginPx = 48,
        )
        assertThat(offset).isEqualTo(IntOffset(1004, 32))
    }

    /**
     * 앵커 (40,100,88,148), 카드 240×300, 컨테이너 1280×800.
     *
     * x: 시작 정렬 40+240=280≤1280·0≤40 → 채택(=40). y: 아래 148+300=448≤752·148≥48 → 채택.
     * 결과 (40,148).
     */
    @Test
    fun `앵커가 왼쪽에 있으면 시작 정렬을 그대로 쓴다`() {
        val offset = placePaletteCard(
            anchor = IntRect(40, 100, 88, 148),
            card = IntSize(240, 300),
            container = IntSize(1280, 800),
            verticalMarginPx = 48,
        )
        assertThat(offset).isEqualTo(IntOffset(40, 148))
    }

    /**
     * 앵커 (60,700,108,748), 카드 240×390, 컨테이너 200×800(폭이 카드보다 좁다).
     *
     * x: 시작 정렬 60+240=300>200 기각, 끝 정렬 108−240=−132<0 기각 → fallback
     * (200−240).coerceAtLeast(0)=0. y: 아래 748+390=1138>752 기각, 위 700−390=310
     * (≥48·+390=700≤752) 채택. 결과 (0,310).
     */
    @Test
    fun `컨테이너가 카드보다 좁으면 x는 0으로 clamp`() {
        val offset = placePaletteCard(
            anchor = IntRect(60, 700, 108, 748),
            card = IntSize(240, 390),
            container = IntSize(200, 800),
            verticalMarginPx = 48,
        )
        assertThat(offset).isEqualTo(IntOffset(0, 310))
    }
}
