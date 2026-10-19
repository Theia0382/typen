package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.presentation.compose.components.cardBottomLimit
import com.starpiece.docunote.presentation.compose.components.placeTriggerAnchoredCard
import org.junit.Test

/**
 * 팔레트 카드 배치(창 골격의 [cardBottomLimit] 위 [placeTriggerAnchoredCard] — 아래 [placePaletteCard] 가 팔레트 창이
 * 쓰는 그대로 합성한다)의 배치 규칙(카드는 항상 앵커 아래를 기준으로 하고, 화면 하단(또는 IME
 * 윗변)에 넘친 만큼만 위로 올라간다 — 하한 clamp 없음)을 순수 JVM 리터럴로 봉인한다. 기대값은
 * 이 파일 안에서 수기로 미리 계산해 적은 독립 리터럴이며, 함수 자신의 산식을 재유도하지 않는다.
 *
 * 컨테이너는 항상 창 콘텐츠 전체 크기다(키보드로 줄어들지 않는다) — IME 가림은
 * `imeBottomPx` · `keyboardGapPx` 두 인자로만 반영된다.
 *
 * 순수 함수 테스트라 Robolectric 이 필요 없다 — [PaletteModalWindowTest] 와 러너가 다르다.
 */
class PaletteModalPlacementTest {

    /**
     * 앵커 (1196,150,1244,198), 카드 240×300, 컨테이너 1280×800, 여백 48, IME 0.
     *
     * x: 시작 정렬 1196+240=1436>1280 기각 → 끝 정렬 1244−240=1004(0≤1004·1244≤1280) 채택.
     * y: limit = 800−48 = 752(IME 0 이라 min 미적용). 198+300=498 ≤ 752 → 넘치지 않아 아래 그대로.
     * 결과 (1004,198).
     */
    @Test
    fun `앵커 오른쪽이 좁아 끝 정렬로 x가 밀리고 카드는 앵커 아래 그대로`() {
        val offset = placePaletteCard(
            anchor = IntRect(1196, 150, 1244, 198),
            card = IntSize(240, 300),
            container = IntSize(1280, 800),
            bottomMarginPx = 48,
            imeBottomPx = 0,
            keyboardGapPx = 16,
        )
        assertThat(offset).isEqualTo(IntOffset(1004, 198))
    }

    /**
     * 앵커 (1196,600,1244,648), 카드 240×390, 컨테이너 1280×800, 여백 48, IME 0.
     *
     * y: limit = 752. 아래로 두면 648+390=1038>752 → 752 를 넘는 만큼(1038−752=286)만 위로
     * 올린다 → 648−286=362(뒤집지 않는다 — 카드가 앵커를 덮는다). x 는 위 case와 같은 끝 정렬
     * 1004. 결과 (1004,362).
     */
    @Test
    fun `아래에 자리가 없으면 뒤집지 않고 넘친 만큼만 위로 올라가 앵커를 덮는다`() {
        val offset = placePaletteCard(
            anchor = IntRect(1196, 600, 1244, 648),
            card = IntSize(240, 390),
            container = IntSize(1280, 800),
            bottomMarginPx = 48,
            imeBottomPx = 0,
            keyboardGapPx = 16,
        )
        assertThat(offset).isEqualTo(IntOffset(1004, 362))
    }

    /**
     * 앵커 (1196,300,1244,348), 카드 240×390, 컨테이너 1280×800, 여백 48, IME 330(간격 16).
     *
     * limit = min(752, 800−330−16=454) = 454(IME 윗변이 하단 여백보다 우선). 아래로 두면
     * 348+390=738>454 → 738−454=284 만큼 위로 → 348−284=64. x 는 끝 정렬 1004. 결과 (1004,64).
     */
    @Test
    fun `IME가 뜨면 하단 여백 대신 키보드 윗변 간격이 한계가 된다`() {
        val offset = placePaletteCard(
            anchor = IntRect(1196, 300, 1244, 348),
            card = IntSize(240, 390),
            container = IntSize(1280, 800),
            bottomMarginPx = 48,
            imeBottomPx = 330,
            keyboardGapPx = 16,
        )
        assertThat(offset).isEqualTo(IntOffset(1004, 64))
    }

    /**
     * 앵커 (40,100,88,148), 카드 240×300, 컨테이너 1280×800, 여백 48, IME 0.
     *
     * x: 시작 정렬 40+240=280≤1280·0≤40 → 채택(=40). y: limit=752, 148+300=448≤752 → 넘치지
     * 않아 아래 그대로. 결과 (40,148).
     */
    @Test
    fun `앵커가 왼쪽에 있으면 시작 정렬을 그대로 쓴다`() {
        val offset = placePaletteCard(
            anchor = IntRect(40, 100, 88, 148),
            card = IntSize(240, 300),
            container = IntSize(1280, 800),
            bottomMarginPx = 48,
            imeBottomPx = 0,
            keyboardGapPx = 16,
        )
        assertThat(offset).isEqualTo(IntOffset(40, 148))
    }

    /**
     * 앵커 (60,700,108,748), 카드 240×390, 컨테이너 200×800(폭이 카드보다 좁다), 여백 48, IME 0.
     *
     * x: 시작 정렬 60+240=300>200 기각, 끝 정렬 108−240=−132<0 기각 → fallback
     * (200−240).coerceAtLeast(0)=0. y: limit=800−48=752(컨테이너 세로는 폭과 무관하게 800).
     * 748+390=1138>752 → 1138−752=386 만큼 위로 → 748−386=362. 결과 (0,362).
     */
    @Test
    fun `컨테이너가 카드보다 좁으면 x는 0으로 clamp되고 y는 여전히 넘친 만큼만 올라간다`() {
        val offset = placePaletteCard(
            anchor = IntRect(60, 700, 108, 748),
            card = IntSize(240, 390),
            container = IntSize(200, 800),
            bottomMarginPx = 48,
            imeBottomPx = 0,
            keyboardGapPx = 16,
        )
        assertThat(offset).isEqualTo(IntOffset(0, 362))
    }

    /**
     * 앵커 (1196,300,1244,348), 카드 240×390, 컨테이너 1280×800, 여백 48, IME 700(간격 16).
     *
     * limit = min(752, 800−700−16=84) = 84. 아래로 두면 348+390=738>84 → 738−84=654 만큼 위로
     * → 348−654=−306. 하한 clamp 가 없어 화면 위로 잘린다. 결과 (1004,−306).
     */
    @Test
    fun `IME가 아주 크면 하한 clamp 없이 화면 위로 잘린다`() {
        val offset = placePaletteCard(
            anchor = IntRect(1196, 300, 1244, 348),
            card = IntSize(240, 390),
            container = IntSize(1280, 800),
            bottomMarginPx = 48,
            imeBottomPx = 700,
            keyboardGapPx = 16,
        )
        assertThat(offset).isEqualTo(IntOffset(1004, -306))
    }

    /**
     * 앵커 (1196,300,1244,348), 카드 240×410, 컨테이너 1280×800, 여백 48, IME 20(간격 16).
     *
     * limit = min(752, 800−20−16=764) = 752(하단 여백 한계가 더 좁아 우선한다 — `min` 이 없으면
     * 764 를 써 넘치지 않는다고 잘못 판단한다). 아래로 두면 348+410=758>752 → 758−752=6 만큼
     * 위로 → 348−6=342. 결과 (1004,342).
     */
    @Test
    fun `IME 간격 한계가 하단 여백 한계보다 넓어도 더 좁은 한계를 쓴다`() {
        val offset = placePaletteCard(
            anchor = IntRect(1196, 300, 1244, 348),
            card = IntSize(240, 410),
            container = IntSize(1280, 800),
            bottomMarginPx = 48,
            imeBottomPx = 20,
            keyboardGapPx = 16,
        )
        assertThat(offset).isEqualTo(IntOffset(1004, 342))
    }

    /**
     * 앵커 (1196,50,1244,98), 카드 240×300, 컨테이너 1280×800, 여백 48, IME 330(간격 16).
     *
     * limit = min(752, 800−330−16=454) = 454. 98+300=398≤454 → 넘치지 않아 아래 그대로.
     * 결과 (1004,98).
     */
    @Test
    fun `IME가 떠도 카드가 그 한계 안에 들면 아래 그대로 놓인다`() {
        val offset = placePaletteCard(
            anchor = IntRect(1196, 50, 1244, 98),
            card = IntSize(240, 300),
            container = IntSize(1280, 800),
            bottomMarginPx = 48,
            imeBottomPx = 330,
            keyboardGapPx = 16,
        )
        assertThat(offset).isEqualTo(IntOffset(1004, 98))
    }

    /** 팔레트 창이 카드를 놓는 합성 — 아랫변 한계([cardBottomLimit]) 위의 트리거 아래 배치([placeTriggerAnchoredCard]). */
    private fun placePaletteCard(
        anchor: IntRect,
        card: IntSize,
        container: IntSize,
        bottomMarginPx: Int,
        imeBottomPx: Int,
        keyboardGapPx: Int,
    ): IntOffset = placeTriggerAnchoredCard(
        anchor = anchor,
        card = card,
        containerWidth = container.width,
        bottomLimit = cardBottomLimit(container.height, bottomMarginPx, imeBottomPx, keyboardGapPx),
    )
}
