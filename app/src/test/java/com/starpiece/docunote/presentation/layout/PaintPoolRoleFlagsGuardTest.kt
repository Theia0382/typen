package com.starpiece.docunote.presentation.layout

import android.content.Context
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.TextFormat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * [PaintPoolRole] 이 실제로 [Paint] 의 텍스트 플래그(`isLinearText`/`isSubpixelText`/
 * `hinting`)에 반영되는지를 봉인하는 가드 (D2=C).
 *
 * # 왜 `@GraphicsMode(NATIVE)` 인가
 *
 * Robolectric LEGACY 의 `ShadowPaint` 는 텍스트 플래그 setter(`nSetLinearText` /
 * `nSetSubpixelText` / `nSetHinting`)를 shadow 하지 않는다 — 네이티브 호출이 무동작으로
 * 떨어져 `isLinearText`/`isSubpixelText`/`hinting` 이 구현과 무관하게 항상 false/0 이 된다.
 * 이 클래스는 그 환경 함정을 피해 `@GraphicsMode(NATIVE)` 에서만 플래그를 단언한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PaintPoolRoleFlagsGuardTest : BaseTest() {

    private fun fontResolver(): FontResolver =
        FontResolver(ApplicationProvider.getApplicationContext<Context>().assets)

    /**
     * PP-ROLE-1: 측정 풀의 Paint 는 LINEAR 만 켜지고 SUBPIXEL 은 꺼지며 hinting 은 기본
     * (`HINTING_ON`) 을 유지한다 — 측정은 선형 advance 만 필요하고 SUBPIXEL 은 측정에
     * 무영향이라 켜지 않는다(P12).
     */
    @Test
    fun `PP-ROLE-1 measurement pool sets linear only, hinting default`() {
        val paint = PaintPool.measurement(fontResolver()).acquirePaint(TextFormat())

        assertWithMessage("측정 풀은 isLinearText == true 여야 한다").that(paint.isLinearText).isTrue()
        assertWithMessage("측정 풀은 isSubpixelText == false 여야 한다").that(paint.isSubpixelText).isFalse()
        assertWithMessage("측정 풀은 hinting 을 건드리지 않아야 한다(기본 HINTING_ON)")
            .that(paint.hinting).isEqualTo(Paint.HINTING_ON)
    }

    /**
     * PP-ROLE-2: 래스터 풀의 Paint 는 LINEAR·SUBPIXEL 이 모두 켜진다 — LINEAR 로 글리프
     * advance 를 측정 풀과 같은 산식에 두고, SUBPIXEL 로 글리프 위치의 정수 px 스냅을 막는다.
     */
    @Test
    fun `PP-ROLE-2 raster pool sets linear and subpixel`() {
        val paint = PaintPool.raster(280f, fontResolver()).acquirePaint(TextFormat())

        assertWithMessage("래스터 풀은 isLinearText == true 여야 한다").that(paint.isLinearText).isTrue()
        assertWithMessage("래스터 풀은 isSubpixelText == true 여야 한다").that(paint.isSubpixelText).isTrue()
    }

    /**
     * PP-ROLE-3: 풀 순환(기본 `maxPoolSize` 10 을 초과하는 11 회 [PaintPool.acquirePaint])
     * 뒤에도 역할이 정한 플래그가 유지된다 — [PaintPool.configurePaint] 가 매 acquire 마다
     * 재보장하므로 풀 재사용으로 인한 잔여 상태 누수가 없다.
     */
    @Test
    fun `PP-ROLE-3 flags survive pool cycling past maxPoolSize`() {
        val pool = PaintPool.raster(280f, fontResolver())
        val format = TextFormat()

        val paints = (0 until 11).map { pool.acquirePaint(format) }

        paints.forEachIndexed { index, paint ->
            assertWithMessage("acquire #$index 의 isLinearText 가 풀 순환 뒤 유지되지 않았다")
                .that(paint.isLinearText).isTrue()
            assertWithMessage("acquire #$index 의 isSubpixelText 가 풀 순환 뒤 유지되지 않았다")
                .that(paint.isSubpixelText).isTrue()
        }
    }

    /**
     * PP-ROLE-4 (대조): [PaintPool] 을 거치지 않은 원시 [Paint] 기본 인스턴스는
     * `isLinearText == false` 다 — NATIVE 환경에서 setter 가 실제로 동작함을 증명하는
     * 대조군이며, 이 값이 우연히 true 로 뒤집히면 위 세 단언이 false-green 이라는 뜻이다.
     */
    @Test
    fun `PP-ROLE-4 negative control raw Paint defaults to non-linear`() {
        val paint = Paint()

        assertWithMessage(
            "원시 Paint 기본값이 isLinearText == true 다 — NATIVE 환경에서 setter 가 실제로 " +
                "동작함을 증명하는 대조군이 무너졌다"
        ).that(paint.isLinearText).isFalse()
    }
}
