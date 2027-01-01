package com.starpiece.typen.presentation.compose.screens.layers

import android.graphics.Path
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.StrokeBody
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.model.domain.body.ArrayStrokeLod
import com.starpiece.typen.document.Pt

/**
 * 획 글로우 면 경로 재사용 저장소([RevealGlowPathCache])의 수명 — 한 산출 안의 중복 · 직전 산출 재사용 · 쓰지 않은 키 놓기 ·
 * 키의 인스턴스 동일성 · 경로 없음. 경로는 내용 없는 [Path] 인스턴스로만 쓴다(모양은 `RevealGlowFillPathTest` 가 본다).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class RevealGlowPathCacheTest : BaseTest() {

    private fun body(): StrokeBody = StrokeBody(listOf(StrokePoint(x = Emu(0L), y = Emu(0L), pressure = 0.5f), StrokePoint(x = Emu(1_000L), y = Emu(0L), pressure = 0.5f)))

    private val sharedBody = body()
    private val sharedLod = ArrayStrokeLod.of(sharedBody)

    private fun key(
        body: StrokeBody? = sharedBody,
        penType: PenType = PenType.PEN,
        baseWidth: Float = 2f,
        dpi: Float = 72f
    ) = RevealGlowKey(body, sharedLod, penType, Pt(baseWidth), dpi)

    /** 부를 때마다 새 [Path] 를 내고 횟수를 센다. */
    private class Spreader {
        var calls = 0
        fun spread(): Path = Path().also { calls++ }
    }

    @Test
    fun `the same key twice in one build spreads once`() {
        val cache = RevealGlowPathCache()
        val spreader = Spreader()

        val first = cache.obtain(key()) { spreader.spread() }
        val second = cache.obtain(key()) { spreader.spread() }

        assertThat(spreader.calls).isEqualTo(1)
        assertThat(second).isSameInstanceAs(first)
    }

    @Test
    fun `a key used in the previous build is reused without spreading`() {
        val cache = RevealGlowPathCache()
        val spreader = Spreader()
        val first = cache.obtain(key()) { spreader.spread() }
        cache.commit()

        val again = cache.obtain(key()) { spreader.spread() }

        assertThat(spreader.calls).isEqualTo(1)
        assertThat(again).isSameInstanceAs(first)
    }

    @Test
    fun `a key not used in a build is dropped at its commit`() {
        val cache = RevealGlowPathCache()
        val spreader = Spreader()
        cache.obtain(key()) { spreader.spread() }
        cache.commit()
        // 이 산출은 그 키를 쓰지 않는다.
        cache.obtain(key(penType = PenType.HIGHLIGHTER)) { spreader.spread() }
        cache.commit()

        cache.obtain(key()) { spreader.spread() }

        assertThat(spreader.calls).isEqualTo(3)
    }

    @Test
    fun `bodies with equal points but different instances are different keys`() {
        val cache = RevealGlowPathCache()
        val spreader = Spreader()

        val a = cache.obtain(key(body = body())) { spreader.spread() }
        val b = cache.obtain(key(body = body())) { spreader.spread() }

        assertThat(spreader.calls).isEqualTo(2)
        assertThat(b).isNotSameInstanceAs(a)
    }

    @Test
    fun `pen type, width, dpi and a missing original each make a different key`() {
        val cache = RevealGlowPathCache()
        val spreader = Spreader()

        listOf(key(), key(penType = PenType.PRESSURE_PEN), key(baseWidth = 4f), key(dpi = 320f), key(body = null))
            .forEach { cache.obtain(it) { spreader.spread() } }

        assertThat(spreader.calls).isEqualTo(5)
    }

    @Test
    fun `a stroke without an ink path is not stored`() {
        val cache = RevealGlowPathCache()
        var calls = 0

        val first = cache.obtain(key(penType = PenType.ERASER)) { calls++; null }
        cache.commit()
        val second = cache.obtain(key(penType = PenType.ERASER)) { calls++; null }

        assertThat(first).isNull()
        assertThat(second).isNull()
        assertThat(calls).isEqualTo(2)
    }
}
