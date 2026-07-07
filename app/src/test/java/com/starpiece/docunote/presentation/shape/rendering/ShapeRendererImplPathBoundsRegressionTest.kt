package com.starpiece.docunote.presentation.shape.rendering

import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import android.util.LruCache
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.rendering.ColorSpaceHint
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.lang.ref.WeakReference

/**
 * 리사이즈 stale-Path 회귀 oracle — 같은 id·다른 geometry·no-evict 경로의 반환 Path bounds 가
 * 신 geometry 를 반영함을 검증한다(D5-A).
 *
 * 기존 회귀 suite([ShapeRendererImplInvalidatePathTest] / [ShapeRendererImplCacheKeyTest])는
 * invalidatePath 멱등성·격리 및 합성 key/서명 산출만 검증할 뿐, **invalidatePath 없이 같은 id 의
 * geometry 만 바꿔 연속 render 했을 때 실제로 그려지는 Path 의 extent 가 신 geometry 를 따라가는지**
 * 를 측정하는 케이스가 부재했다(커버리지 공백). id 단독 key 하에서는 이 경로가 cache HIT → 옛 Path 반환 →
 * 옛 bounds 라는 리사이즈 stale 증상을 노출하지만, 어떤 테스트도 그 bounds 를 관찰하지 않았다.
 *
 * 본 oracle 은 그 공백을 메운다 — render(같은 id, 다른 geometry) 가 반환·캐시한 Path 를 reflection 으로
 * 관찰해 [Path.computeBounds] 로 실 extent 를 측정하고, **신 geometry 의 픽셀 extent** 와 비교한다.
 * 기대값은 독립 리터럴(생성자 dpi 와 EMU 좌표로부터 직접 계산한 픽셀 폭/높이)이며, production 의 합성
 * key·서명 산식을 재유도하지 않는다.
 *
 * pathCache / currentKeyById 는 private 이므로 reflection 으로 관찰한다(기존 회귀 suite 와 동일 패턴).
 */
@RunWith(RobolectricTestRunner::class)
class ShapeRendererImplPathBoundsRegressionTest : BaseTest() {

    private val dpi = 320f
    private val renderer = ShapeRendererImpl(dpi = dpi)

    private val mediaContext = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = dpi,
        dirtyRect = null,
        clipBounds = null,
        reservedColor = ColorSpaceHint.SRGB
    )

    private fun rectShape(
        id: ElementId,
        left: Long,
        top: Long,
        right: Long,
        bottom: Long,
        transform: ElementTransform = ElementTransform.IDENTITY
    ): ShapeElement = ShapeElement(
        id = id,
        bounds = RectEMU(left = left, top = top, right = right, bottom = bottom),
        zOrder = 0,
        shapeType = ShapeType.RECTANGLE,
        geometry = ShapeGeometry(
            vertices = listOf(
                PointEMU(x = left, y = top),
                PointEMU(x = right, y = bottom)
            )
        ),
        style = ShapeStyle.DEFAULT,
        transform = transform
    )

    private fun polygonShape(id: ElementId, vertices: List<PointEMU>): ShapeElement = ShapeElement(
        id = id,
        bounds = ShapeGeometry(vertices).calculateBounds(),
        zOrder = 0,
        shapeType = ShapeType.POLYGON,
        geometry = ShapeGeometry(vertices),
        style = ShapeStyle.DEFAULT
    )

    @Suppress("UNCHECKED_CAST")
    private fun pathCache(): LruCache<String, WeakReference<Path>> {
        val field = ShapeRendererImpl::class.java.getDeclaredField("pathCache")
        field.isAccessible = true
        return field.get(renderer) as LruCache<String, WeakReference<Path>>
    }

    @Suppress("UNCHECKED_CAST")
    private fun currentKeyById(): HashMap<String, String> {
        val field = ShapeRendererImpl::class.java.getDeclaredField("currentKeyById")
        field.isAccessible = true
        return field.get(renderer) as HashMap<String, String>
    }

    /**
     * 합성 key 정합 — id 의 현재 합성 key 를 보조 맵에서 얻어 pathCache 가 보유한 실 Path 를 반환한다.
     * id 단독으로는 합성 key 조회가 불가하므로 보조 맵 경유가 필수다.
     */
    private fun cachedPathForId(id: ElementId): Path? {
        val key = currentKeyById()[id.raw] ?: return null
        return pathCache().get(key)?.get()
    }

    private fun boundsOf(path: Path): RectF {
        val r = RectF()
        path.computeBounds(r, true)
        return r
    }

    /**
     * EMU 길이를 픽셀로 변환하는 독립 기대값 산식.
     * 1 inch = 914_400 EMU, pixel = EMU / EMU_PER_INCH * dpi. production 의 합성 key/서명 산식과 무관한
     * 좌표계 변환만 사용한다(replica 아님).
     */
    private fun emuToPixelExpected(emu: Long): Float = emu.toFloat() / 914_400f * dpi

    /**
     * D5-A 핵심 회귀 oracle: invalidatePath 없이 같은 id 의 geometry 만 바꿔 연속 render 하면,
     * 반환·캐시된 Path 의 extent 가 신 geometry 의 픽셀 폭/높이를 반영해야 한다.
     *
     * pre-fix(id 단독 key) 에서는 두 번째 render 가 cache HIT → 첫 geometry Path 반환 → 옛 bounds 라
     * 신 폭/높이 단언이 실패한다(RED). 합성 key 격상 후엔 cache miss → fresh Path → 신 bounds(GREEN).
     */
    @Test
    fun `같은 id 다른 geometry 연속 render 시 반환 Path bounds 가 신 geometry 를 반영한다`() {
        val id = ElementId.generate()
        val canvas = Canvas()

        // 첫 render — 작은 사각형(0,0 ~ 1000,1000 EMU).
        renderer.render(canvas, rectShape(id, 0, 0, 1000, 1000), mediaContext)

        // invalidatePath 호출 없이 같은 id 로 큰 사각형(0,0 ~ 2743200,2743200 EMU)을 render.
        // 2_743_200 EMU = 정확히 3 inch → 320 dpi 에서 960 px.
        renderer.render(canvas, rectShape(id, 0, 0, 2_743_200, 2_743_200), mediaContext)

        val path = cachedPathForId(id)
        assertThat(path).isNotNull()
        val bounds = boundsOf(path!!)

        // 독립 리터럴 기대값: 2_743_200 EMU = 3 inch = 960 px (320 dpi). production 산식 재유도 없음.
        val expectedExtent = emuToPixelExpected(2_743_200) // 960.0 px
        assertThat(expectedExtent).isWithin(0.01f).of(960f)

        assertThat(bounds.width()).isWithin(0.5f).of(expectedExtent)
        assertThat(bounds.height()).isWithin(0.5f).of(expectedExtent)

        // 첫 geometry(1000 EMU ≈ 0.35 px)의 옛 extent 가 아님을 추가 확인 — stale HIT 음성 단언.
        assertThat(bounds.width()).isGreaterThan(100f)
    }

    /**
     * 리사이즈 다단계 추종 — 같은 id 로 연속 확대 render 시 매 단계 신 geometry extent 추종.
     * 각 단계 독립 리터럴 기대값으로 검증(누적 stale 0).
     */
    @Test
    fun `같은 id 리사이즈 다단계 render 시 매 단계 신 extent 를 추종한다`() {
        val id = ElementId.generate()
        val canvas = Canvas()

        // 1단계: 914_400 EMU = 1 inch = 320 px.
        renderer.render(canvas, rectShape(id, 0, 0, 914_400, 914_400), mediaContext)
        run {
            val bounds = boundsOf(cachedPathForId(id)!!)
            assertThat(bounds.width()).isWithin(0.5f).of(320f)
        }

        // 2단계: 1_828_800 EMU = 2 inch = 640 px.
        renderer.render(canvas, rectShape(id, 0, 0, 1_828_800, 1_828_800), mediaContext)
        run {
            val bounds = boundsOf(cachedPathForId(id)!!)
            assertThat(bounds.width()).isWithin(0.5f).of(640f)
        }

        // 3단계(축소): 457_200 EMU = 0.5 inch = 160 px. 확대 후 축소도 옛 큰 Path 가 아닌 신 작은 extent.
        renderer.render(canvas, rectShape(id, 0, 0, 457_200, 457_200), mediaContext)
        run {
            val bounds = boundsOf(cachedPathForId(id)!!)
            assertThat(bounds.width()).isWithin(0.5f).of(160f)
        }
    }

    /**
     * transform-only 경로 비회귀 — 같은 id·같은 geometry 연속 render 는 재생성 없이 단일 엔트리를 유지한다
     * (이동·회전은 geometry 불변이므로 같은 key → 같은 Path → Canvas matrix 만 매 프레임 적용).
     *
     * "재생성 없음" 은 GC-robust 하게 구조적으로 관찰한다: 두 render 사이 보조 맵 key 불변 + 도형당 1엔트리
     * (WeakReference wrapper 개수라 referent GC 와 무관) → "동일 key → 단일 엔트리 → 재생성 없음".
     */
    @Test
    fun `같은 id 같은 geometry 연속 render 는 같은 key 로 단일 엔트리를 유지한다`() {
        val id = ElementId.generate()
        val canvas = Canvas()

        renderer.render(canvas, rectShape(id, 0, 0, 1000, 1000), mediaContext)
        val keyFirst = currentKeyById()[id.raw]
        renderer.render(canvas, rectShape(id, 0, 0, 1000, 1000), mediaContext)
        val keySecond = currentKeyById()[id.raw]

        assertThat(keyFirst).isNotNull()
        // geometry 불변 → 같은 합성 key → cache HIT → 재생성 없음(GC-robust): key 불변 + 단일 엔트리.
        assertThat(keySecond).isEqualTo(keyFirst)
        assertThat(pathCache().size()).isEqualTo(1)
    }

    /**
     * POLYGON same-id·다른 geometry 추종 — RECTANGLE 과 별도 분기(createPolygonPath, N 정점 전체)인
     * POLYGON 경로도 정점 추가/이동 시 반환 Path extent 가 신 다각형을 따라가야 한다.
     *
     * pre-fix(id 단독 key) 에서는 두 번째 render 가 cache HIT → 옛 작은 삼각형 Path → 옛 bounds 라 신
     * extent 단언이 실패한다(RED). 합성 key 격상 후엔 정점이 서명에 포함되어 cache miss → fresh Path(GREEN).
     */
    @Test
    fun `같은 id POLYGON geometry 변경 시 반환 Path bounds 가 신 다각형 extent 를 반영한다`() {
        val id = ElementId.generate()
        val canvas = Canvas()

        // 첫 render — 작은 삼각형(extent 1 inch = 320 px).
        renderer.render(
            canvas,
            polygonShape(id, listOf(
                PointEMU(0, 0),
                PointEMU(914_400, 0),
                PointEMU(457_200, 914_400)
            )),
            mediaContext
        )

        // 정점 추가 + 이동(0,0 ~ 1_828_800 = 2 inch = 640 px extent 의 사각형 다각형).
        renderer.render(
            canvas,
            polygonShape(id, listOf(
                PointEMU(0, 0),
                PointEMU(1_828_800, 0),
                PointEMU(1_828_800, 1_828_800),
                PointEMU(0, 1_828_800)
            )),
            mediaContext
        )

        val bounds = boundsOf(cachedPathForId(id)!!)
        // 독립 리터럴: 1_828_800 EMU = 2 inch = 640 px (320 dpi). production 산식 재유도 없음.
        assertThat(bounds.width()).isWithin(0.5f).of(640f)
        assertThat(bounds.height()).isWithin(0.5f).of(640f)
    }

    /**
     * transform-only cache-HIT 봉인 — 같은 id·같은 geometry 이되 transform(이동/회전)만 다른 두 element 를
     * 연속 render 하면, transform 은 합성 key 에 포함되지 않으므로 같은 key → cache HIT → 동일 Path 인스턴스다.
     *
     * 위 'same geometry' 테스트가 transform=IDENTITY 고정이라 'geometry 동일'만 입증하는 데 비해, 본 테스트는
     * transform 을 실제로 변화시켜 'transform 이 달라도 cache HIT'(이동·회전 비회귀의 핵심)를 명시 봉인한다.
     *
     * "재생성 없음" 은 GC-robust 하게 구조적으로 관찰한다: 세 render 사이 보조 맵 key 불변 + 도형당 1엔트리
     * (referent GC 무관).
     */
    @Test
    fun `같은 geometry 에 transform 만 달라도 합성 key 불변이라 단일 엔트리를 유지한다`() {
        val id = ElementId.generate()
        val canvas = Canvas()

        val base = rectShape(id, 0, 0, 914_400, 914_400, transform = ElementTransform.IDENTITY)
        val moved = rectShape(
            id, 0, 0, 914_400, 914_400,
            transform = ElementTransform(offsetX = 500_000L, offsetY = 300_000L)
        )
        val rotated = rectShape(
            id, 0, 0, 914_400, 914_400,
            transform = ElementTransform(rotation = 30f)
        )

        renderer.render(canvas, base, mediaContext)
        val keyBase = currentKeyById()[id.raw]
        renderer.render(canvas, moved, mediaContext)
        val keyMove = currentKeyById()[id.raw]
        renderer.render(canvas, rotated, mediaContext)
        val keyRotate = currentKeyById()[id.raw]

        assertThat(keyBase).isNotNull()
        // transform 은 cacheKey 산식에서 배제 → 이동·회전 모두 cache HIT → 재생성 없음(GC-robust): key 불변.
        assertThat(keyMove).isEqualTo(keyBase)
        assertThat(keyRotate).isEqualTo(keyBase)
        // 도형당 1엔트리 유지(transform 변화로 중복 put 없음).
        assertThat(pathCache().size()).isEqualTo(1)
    }
}
