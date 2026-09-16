package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.BaseTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * [TransformState.graphicsLayerSpec] 의 `maxNodeExtentPx` 절사 단위 테스트.
 *
 * padded 치수(`cumulativeContentPx + 2 * visibleSize`)가 예산을 초과하는 구간에서
 * [GraphicsLayerSpec.paddedWidth]/[GraphicsLayerSpec.paddedHeight] 가 예산으로 절사되고,
 * `originFractionX/Y`(= `Px/paddedW`, `Py/paddedH`) 는 절사된 padded 를 분모로 삼아
 * `fraction * padded == Px/Py` 등식을 유지함을 봉인한다. translation 은 padded 를 참조하지
 * 않으므로 절사 발동 여부와 무관하게 원래 산식 그대로다.
 *
 * 오라클은 독립 손계산 리터럴이다 — production 산식(`min(cum + 2*visible, budget)`)을 테스트
 * 안에서 재유도하지 않는다.
 */
class TransformStateNodeExtentClampTest : BaseTest() {

    private companion object {
        // 절사 발동 검증용 예산 리터럴 — 프로덕션 MAX_NODE_EXTENT_PX(32,766)와 무관한 독립 값.
        const val BUDGET: Float = 10_000f
        const val VIEWPORT_W: Float = 2000f
        const val VIEWPORT_H: Float = 1000f
    }

    @Test
    fun `절사 발동 구간 — paddedWidth Height 가 예산으로 절사되고 fraction 은 padded 를 분모로 유지`() {
        // cum 20,000 x 50,000, viewport 2000 x 1000, scale=1 → padded raw = 24,000 x 52,000
        //   (둘 다 예산 10,000 초과) → 절사 후 10,000 x 10,000.
        val offsetX = 300f
        val offsetY = 150f
        val state = TransformState(scale = 1f, offsetX = offsetX, offsetY = offsetY)

        val spec = state.graphicsLayerSpec(
            viewportWidthPx = VIEWPORT_W,
            viewportHeightPx = VIEWPORT_H,
            cumulativeContentWidthPx = 20_000f,
            cumulativeContentHeightPx = 50_000f,
            maxNodeExtentPx = BUDGET
        )

        assertEquals("paddedWidth == 예산으로 절사", 10_000f, spec.paddedWidth, 0.0001f)
        assertEquals("paddedHeight == 예산으로 절사", 10_000f, spec.paddedHeight, 0.0001f)
        // originScreenX/Y = viewport/2 (절사 무관 원값).
        assertEquals("originScreenX == viewportW/2", 1000f, spec.originScreenX, 0.0001f)
        assertEquals("originScreenY == viewportH/2", 500f, spec.originScreenY, 0.0001f)
        // fraction = Px / paddedWidth(절사값) — 절사된 분모를 그대로 반영.
        assertEquals("originFractionX == 1000/10000", 0.1f, spec.originFractionX, 0.000001f)
        assertEquals("originFractionY == 500/10000", 0.05f, spec.originFractionY, 0.000001f)
        // translation 은 padded 무의존 — visibleW/H = viewport/scale = (2000, 1000) 그대로 소비.
        assertEquals("translationX padded 무의존", -2300f, spec.translationX, 0.0001f)
        assertEquals("translationY padded 무의존", -1150f, spec.translationY, 0.0001f)

        // fraction * padded == Px/Py 보존 — 절사가 양쪽(분자 유래 padded, 분모 padded)에 같은 값으로
        //   걸려 이 등식이 절사 발동 구간에서도 그대로 성립한다(keystone 오라클의 절사 발동 leg).
        assertEquals(
            "fraction * padded == Px",
            spec.originScreenX, spec.originFractionX * spec.paddedWidth, 0.0001f
        )
        assertEquals(
            "fraction * padded == Py",
            spec.originScreenY, spec.originFractionY * spec.paddedHeight, 0.0001f
        )
    }

    @Test
    fun `inert leg — padded 가 예산 미만이면 절사 없이 원식 그대로`() {
        // cum 3,000 x 4,000, viewport 2000 x 1000, scale=1 → padded raw = 7,000 x 6,000
        //   (둘 다 예산 10,000 미만) → 절사 미발동, 원식과 동일.
        val state = TransformState(scale = 1f, offsetX = 0f, offsetY = 0f)

        val spec = state.graphicsLayerSpec(
            viewportWidthPx = VIEWPORT_W,
            viewportHeightPx = VIEWPORT_H,
            cumulativeContentWidthPx = 3_000f,
            cumulativeContentHeightPx = 4_000f,
            maxNodeExtentPx = BUDGET
        )

        assertEquals("paddedWidth == 원식(절사 미발동)", 7_000f, spec.paddedWidth, 0.0001f)
        assertEquals("paddedHeight == 원식(절사 미발동)", 6_000f, spec.paddedHeight, 0.0001f)
    }

    @Test
    fun `P-EQ3 합성 오라클 — 절사 발동 리터럴에서도 graphicsLayer 합성이 contentToScreen 과 동치다`() {
        // cum 20,000 x 50,000 은 예산(10,000) 을 넘으므로 아래 전 scale 에서 절사가 발동한다
        //   (visibleW/H 의 scale 기여와 무관 — cum 자체가 이미 예산을 넘는다).
        val cumulativeW = 20_000f
        val cumulativeH = 50_000f
        val offsetX = -120f
        val offsetY = 340f
        val contentPoints = floatArrayOf(0f, 500f, 12_345f)

        for (scale in floatArrayOf(0.25f, 0.5f, 1.0f, 2.0f, 4.0f)) {
            val state = TransformState(scale = scale, offsetX = offsetX, offsetY = offsetY)
            val spec = state.graphicsLayerSpec(
                viewportWidthPx = VIEWPORT_W,
                viewportHeightPx = VIEWPORT_H,
                cumulativeContentWidthPx = cumulativeW,
                cumulativeContentHeightPx = cumulativeH,
                maxNodeExtentPx = BUDGET
            )

            // 절사가 실제로 발동했음을 전제 단언으로 먼저 확인한다 — 그렇지 않으면 아래 동치가
            //   절사 발동 구간을 재는지가 불확실해진다.
            assertEquals(
                "절사 발동 전제 — paddedWidth 가 예산으로 클램프됨 at scale=$scale",
                BUDGET, spec.paddedWidth, 0.0001f
            )
            assertEquals(
                "절사 발동 전제 — paddedHeight 가 예산으로 클램프됨 at scale=$scale",
                BUDGET, spec.paddedHeight, 0.0001f
            )

            val visibleW = VIEWPORT_W / scale
            val visibleH = VIEWPORT_H / scale
            // pivot = fraction * padded — 절사된 padded 를 분모로 나눴다가 다시 곱해도 Px/Py 로
            //   복원된다(위 테스트가 등식으로 확인한 성질의 재사용).
            val pivotX = spec.originFractionX * spec.paddedWidth
            val pivotY = spec.originFractionY * spec.paddedHeight

            for (c in contentPoints) {
                val layerLocalX = c + visibleW
                val layerLocalY = c + visibleH
                val composedX = spec.translationX + spec.scale * layerLocalX + pivotX * (1f - spec.scale)
                val composedY = spec.translationY + spec.scale * layerLocalY + pivotY * (1f - spec.scale)

                val (pointX, pointY) =
                    state.contentToScreen(c, c, spec.originScreenX, spec.originScreenY)

                assertEquals(
                    "graphicsLayer composition X == contentToScreen at scale=$scale c=$c",
                    pointX, composedX, 0.01f
                )
                assertEquals(
                    "graphicsLayer composition Y == contentToScreen at scale=$scale c=$c",
                    pointY, composedY, 0.01f
                )
            }
        }
    }
}
