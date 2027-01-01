package com.starpiece.typen.viewport

import com.starpiece.typen.document.Px
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * [TransformState.graphicsLayerSpec] 의 `maxNodeExtentPx` 절사 단위 테스트.
 *
 * padded 치수(`cumulativeContentPx + 2 * 여백`, 여백 = `ceil(viewport / MIN_SCALE)`)가 예산을
 * 초과하는 구간에서 [GraphicsLayerSpec.paddedWidth]/[GraphicsLayerSpec.paddedHeight] 가 예산으로
 * 절사됨을 봉인한다. pivot(`originScreenX/Y` — layer-local px) · content origin(`contentOriginX/Y`) ·
 * translation 은 padded 를 참조하지 않으므로 절사 발동 여부와 무관하게 원래 값 그대로다.
 *
 * 오라클은 독립 손계산 리터럴이다 — production 산식(`min(cum + 2*margin, budget)`)을 테스트
 * 안에서 재유도하지 않는다.
 */
class TransformStateNodeExtentClampTest {

    private companion object {
        // 절사 발동 검증용 예산 리터럴 — 프로덕션 MAX_NODE_EXTENT_PX(32,766)와 무관한 독립 값.
        const val BUDGET: Float = 10_000f
        const val VIEWPORT_W: Float = 2000f
        const val VIEWPORT_H: Float = 1000f
    }

    @Test
    fun `절사 발동 구간 — paddedWidth Height 가 예산으로 절사되고 pivot 과 content origin 은 그대로`() {
        // cum 20,000 x 50,000, viewport 2000 x 1000 → 여백 8,000 x 4,000, padded raw = 36,000 x 58,000
        //   (둘 다 예산 10,000 초과) → 절사 후 10,000 x 10,000.
        val offsetX = 300f
        val offsetY = 150f
        val state = TransformState(scale = 1f, offsetX = Px(offsetX), offsetY = Px(offsetY))

        val spec = state.graphicsLayerSpec(
            viewportWidthPx = Px(VIEWPORT_W),
            viewportHeightPx = Px(VIEWPORT_H),
            cumulativeContentWidthPx = Px(20_000f),
            cumulativeContentHeightPx = Px(50_000f),
            maxNodeExtentPx = Px(BUDGET)
        )

        assertEquals("paddedWidth == 예산으로 절사", 10_000f, spec.paddedWidth.value, 0.0001f)
        assertEquals("paddedHeight == 예산으로 절사", 10_000f, spec.paddedHeight.value, 0.0001f)
        // originScreenX/Y = viewport/2 (절사 무관 원값).
        assertEquals("originScreenX == viewportW/2", 1000f, spec.originScreenX.value, 0.0001f)
        assertEquals("originScreenY == viewportH/2", 500f, spec.originScreenY.value, 0.0001f)
        // content origin = 여백 — 절사 무관.
        assertEquals("contentOriginX == 8000", 8_000f, spec.contentOriginX.value, 0.0001f)
        assertEquals("contentOriginY == 4000", 4_000f, spec.contentOriginY.value, 0.0001f)
        // translation 은 padded 무의존 — (-offset - 여백) × scale = (-300 - 8000, -150 - 4000).
        assertEquals("translationX padded 무의존", -8_300f, spec.translationX.value, 0.0001f)
        assertEquals("translationY padded 무의존", -4_150f, spec.translationY.value, 0.0001f)
    }

    @Test
    fun `inert leg — padded 가 예산 미만이면 절사 없이 원식 그대로`() {
        // cum 3,000 x 4,000, viewport 500 x 250 → 여백 2,000 x 1,000, padded raw = 7,000 x 6,000
        //   (둘 다 예산 10,000 미만) → 절사 미발동, 원식과 동일.
        val state = TransformState(scale = 1f, offsetX = Px(0f), offsetY = Px(0f))

        val spec = state.graphicsLayerSpec(
            viewportWidthPx = Px(500f),
            viewportHeightPx = Px(250f),
            cumulativeContentWidthPx = Px(3_000f),
            cumulativeContentHeightPx = Px(4_000f),
            maxNodeExtentPx = Px(BUDGET)
        )

        assertEquals("paddedWidth == 원식(절사 미발동)", 7_000f, spec.paddedWidth.value, 0.0001f)
        assertEquals("paddedHeight == 원식(절사 미발동)", 6_000f, spec.paddedHeight.value, 0.0001f)
    }

    @Test
    fun `P-EQ3 합성 오라클 — 절사 발동 리터럴에서도 graphicsLayer 합성이 contentToScreen 과 동치다`() {
        // cum 20,000 x 50,000 은 예산(10,000) 을 넘으므로 아래 전 scale 에서 절사가 발동한다
        //   (여백과 무관 — cum 자체가 이미 예산을 넘는다).
        val cumulativeW = 20_000f
        val cumulativeH = 50_000f
        val offsetX = -120f
        val offsetY = 340f
        val contentPoints = floatArrayOf(0f, 500f, 12_345f)

        for (scale in floatArrayOf(0.25f, 0.5f, 1.0f, 2.0f, 4.0f)) {
            val state = TransformState(scale = scale, offsetX = Px(offsetX), offsetY = Px(offsetY))
            val spec = state.graphicsLayerSpec(
                viewportWidthPx = Px(VIEWPORT_W),
                viewportHeightPx = Px(VIEWPORT_H),
                cumulativeContentWidthPx = Px(cumulativeW),
                cumulativeContentHeightPx = Px(cumulativeH),
                maxNodeExtentPx = Px(BUDGET)
            )

            // 절사가 실제로 발동했음을 전제 단언으로 먼저 확인한다 — 그렇지 않으면 아래 동치가
            //   절사 발동 구간을 재는지가 불확실해진다.
            assertEquals(
                "절사 발동 전제 — paddedWidth 가 예산으로 클램프됨 at scale=$scale",
                BUDGET, spec.paddedWidth.value, 0.0001f
            )
            assertEquals(
                "절사 발동 전제 — paddedHeight 가 예산으로 클램프됨 at scale=$scale",
                BUDGET, spec.paddedHeight.value, 0.0001f
            )

            // pivot = layer-local px(originScreen) — 절사와 무관.
            val pivotX = spec.originScreenX
            val pivotY = spec.originScreenY

            for (c in contentPoints) {
                val layerLocalX = c + spec.contentOriginX.value
                val layerLocalY = c + spec.contentOriginY.value
                val composedX = spec.translationX + Px(spec.scale) * layerLocalX + pivotX * (1f - spec.scale)
                val composedY = spec.translationY + Px(spec.scale) * layerLocalY + pivotY * (1f - spec.scale)

                val (pointX, pointY) =
                    state.contentToScreen(Px(c), Px(c), spec.originScreenX, spec.originScreenY)

                assertEquals(
                    "graphicsLayer composition X == contentToScreen at scale=$scale c=$c",
                    pointX.value, composedX.value, 0.01f
                )
                assertEquals(
                    "graphicsLayer composition Y == contentToScreen at scale=$scale c=$c",
                    pointY.value, composedY.value, 0.01f
                )
            }
        }
    }
}
