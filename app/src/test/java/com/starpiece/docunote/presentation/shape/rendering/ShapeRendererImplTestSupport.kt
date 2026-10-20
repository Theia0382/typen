package com.starpiece.docunote.presentation.shape.rendering

import android.graphics.Path
import android.util.LruCache
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import java.lang.ref.WeakReference

/**
 * [ShapeRendererImpl] pathCache 회귀 suite 공통 fixture / reflection accessor.
 *
 * pathCache 격상 suite(CacheKey / InvalidatePath / MediaRegression / PathBoundsRegression /
 * ResizePerf / GeometrySignatureBoundary / CurrentKeyLifetime)는 동일한 private 멤버
 * (`pathCache` / `currentKeyById` / `geometrySignature` / `cacheKey` / `createPathForElement` /
 * `getOrCreatePath` / `PATH_CACHE_SIZE`)를 reflection 으로 관찰하고 같은 rect/polygon 도형 fixture 를
 * 반복 정의했다. 그 중복을 단일 위치로 모아 accessor 형태를 SSoT 로 고정한다.
 *
 * accessor 는 production 산식을 재유도하지 않고 실제 private 멤버를 reflection 실측으로 관찰한다
 * (replica 배제 — 서명/합성 key 는 production 이 산출한 값 그대로 관찰).
 *
 * LinePaintDelegation suite 는 cache reflection 을 쓰지 않고 발산 lineStyle 빌더 + mockk Canvas 만
 * 사용하므로 본 support 로 편입하지 않고 독립 유지한다.
 */
object ShapeRendererImplTestSupport {

    // ========== reflection handle (1회 resolve) ==========

    private val geometrySignatureMethod = ShapeRendererImpl::class.java
        .getDeclaredMethod("geometrySignature", ShapeElement::class.java)
        .apply { isAccessible = true }

    private val cacheKeyMethod = ShapeRendererImpl::class.java
        .getDeclaredMethod("cacheKey", ShapeElement::class.java, Float::class.javaPrimitiveType)
        .apply { isAccessible = true }

    private val createPathForElementMethod = ShapeRendererImpl::class.java
        .getDeclaredMethod("createPathForElement", ShapeElement::class.java, Float::class.javaPrimitiveType)
        .apply { isAccessible = true }

    private val getOrCreatePathMethod = ShapeRendererImpl::class.java
        .getDeclaredMethod("getOrCreatePath", ShapeElement::class.java, Float::class.javaPrimitiveType)
        .apply { isAccessible = true }

    private val pathCacheField = ShapeRendererImpl::class.java
        .getDeclaredField("pathCache")
        .apply { isAccessible = true }

    private val currentKeyByIdField = ShapeRendererImpl::class.java
        .getDeclaredField("currentKeyById")
        .apply { isAccessible = true }

    private val pathCacheSizeField = ShapeRendererImpl::class.java
        .getDeclaredField("PATH_CACHE_SIZE")
        .apply { isAccessible = true }

    // ========== reflection accessor (실측) ==========

    fun geometrySignature(renderer: ShapeRendererImpl, element: ShapeElement): String =
        geometrySignatureMethod.invoke(renderer, element) as String

    fun cacheKey(renderer: ShapeRendererImpl, element: ShapeElement, dpi: Float): String =
        cacheKeyMethod.invoke(renderer, element, dpi) as String

    fun createPathForElement(renderer: ShapeRendererImpl, element: ShapeElement, dpi: Float): Path =
        createPathForElementMethod.invoke(renderer, element, dpi) as Path

    fun getOrCreatePath(renderer: ShapeRendererImpl, element: ShapeElement, dpi: Float): Path =
        getOrCreatePathMethod.invoke(renderer, element, dpi) as Path

    @Suppress("UNCHECKED_CAST")
    fun pathCache(renderer: ShapeRendererImpl): LruCache<String, WeakReference<Path>> =
        pathCacheField.get(renderer) as LruCache<String, WeakReference<Path>>

    @Suppress("UNCHECKED_CAST")
    fun currentKeyById(renderer: ShapeRendererImpl): HashMap<String, String> =
        currentKeyByIdField.get(renderer) as HashMap<String, String>

    /** companion `PATH_CACHE_SIZE`(=100) 상한 값. */
    fun pathCacheSize(): Int = pathCacheSizeField.getInt(null)

    /**
     * id 의 현재 합성 key 를 보조 맵에서 얻어 pathCache 가 보유한 실 Path 를 반환한다.
     * id 단독으로는 합성 key 조회가 불가하므로 보조 맵 경유가 필수이며, 미적재/evict 된 id 는 null.
     */
    fun cachedPathForId(renderer: ShapeRendererImpl, id: ElementId): Path? {
        val key = currentKeyById(renderer)[id.raw] ?: return null
        return pathCache(renderer).get(key)?.get()
    }

    // ========== 공통 도형 fixture ==========

    /** 두 대각 정점(left,top)-(right,bottom) 의 RECTANGLE. bounds ≈ geometry.calculateBounds() 정합. */
    fun rectShape(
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

    /** N 정점 POLYGON. bounds 는 정점 bbox 로 파생(I-SE1). */
    fun polygonShape(id: ElementId, vertices: List<PointEMU>): ShapeElement = ShapeElement(
        id = id,
        bounds = ShapeGeometry(vertices).calculateBounds(),
        zOrder = 0,
        shapeType = ShapeType.POLYGON,
        geometry = ShapeGeometry(vertices),
        style = ShapeStyle.DEFAULT
    )
}
