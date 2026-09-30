package com.starpiece.docunote.presentation.rendering.util

import android.graphics.Paint
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.shape.model.LineInkExtent
import com.starpiece.docunote.domain.shape.model.LineJoin
import com.starpiece.docunote.domain.shape.model.LineStyle
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * [LinePaintConfigurator] 가 Paint 의 miter 한도를 domain 상수 [LineInkExtent.MITER_LIMIT] 로 설정하는지
 * 봉인하는 가드 — 배치 판정의 잉크 돌출 산식과 렌더가 같은 한도를 쓰게 하는 결선.
 *
 * # 왜 `@GraphicsMode(NATIVE)` 인가
 *
 * Robolectric LEGACY 의 `ShadowPaint` 는 strokeMiter 를 보관하지 않는다(접근자 없음 — native 무동작,
 * 읽으면 0). 그래서 LEGACY 인 [LinePaintConfiguratorTest] 에서는 이 결선을 관측할 수 없다.
 *
 * # 공허함 차단
 *
 * 목표값 4 는 Paint 의 기본값과 같다. 결선이 없어도 새 Paint 는 4 라 통과해 버리므로, 풀링 Paint 에
 * 다른 값(10)을 먼저 넣은 뒤 `configure` 가 4 로 되돌리는지 단언한다(`configure` 의 "매 호출 전부
 * 재설정" 계약과 같은 형태).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LinePaintConfiguratorMiterNativeTest : BaseTest() {

    @Test
    fun `configure resets a pooled paint miter to the domain limit`() {
        val paint = Paint().apply { style = Paint.Style.STROKE }
        paint.strokeMiter = 10f
        assertWithMessage("NATIVE 에서 miter 가 보관되는 전제").that(paint.strokeMiter).isEqualTo(10f)

        LinePaintConfigurator.configure(paint, LineStyle(joinStyle = LineJoin.MITER), dpi = 160f)

        assertWithMessage("strokeMiter == LineInkExtent.MITER_LIMIT(4)").that(paint.strokeMiter).isEqualTo(4f)
    }
}
