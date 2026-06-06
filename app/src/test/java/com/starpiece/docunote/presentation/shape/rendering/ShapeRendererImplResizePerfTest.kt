package com.starpiece.docunote.presentation.shape.rendering

import android.graphics.Canvas
import android.graphics.Path
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.LineDash
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.rendering.ColorSpaceHint
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * 리사이즈 매 프레임 Path 재생성 성능 측정 oracle (D3 / T-PERF).
 *
 * 합성 key 격상(geometry 가 cache key 에 포함됨) 이후, 리사이즈 드래그 중에는 매 tick geometry 가
 * 바뀌어 [getOrCreatePath] 가 구조적 cache miss → [createPathForElement] 재생성 + [geometrySignature]
 * 재산출을 수행한다. 본 oracle 은 그 매 프레임 비용이 120Hz frame budget(8.3ms) 안에 드는지를
 * **실측**으로 확인한다. 산식으로 단정하지 않고(replica 금지) 실제 호출 시간을 측정한다.
 *
 * 측정 범위(§2.8 T-PERF / Step 28.1):
 * - 도형 타입: RECTANGLE / ELLIPSE / POLYGON(N 다단계 정점: 4 / 16 / 64 / 256).
 * - DashPathEffect 4종(SOLID / DASH / DOT / DASH_DOT) — production [render] 경로가 매 프레임
 *   [configureLinePaint] 로 적용하므로 full render 경로 측정에 포함한다.
 * - 측정 대상: (i) [createPathForElement](miss) + [geometrySignature] 격리 측정,
 *   (ii) production [render] full 경로(매 프레임 geometry 변화 → 실 cache miss + 서명 + dash paint).
 *
 * 측정 방식(기존 perf oracle 관행 — StrokePathGenerator__성능 벤치마크 정합):
 * - JIT/Robolectric 워밍업 후 다수 샘플의 **중앙값** 으로 jitter 를 흡수한다.
 * - 매 프레임 geometry 를 변형해 실제 리사이즈 드래그(매 tick miss) 를 모사한다.
 * - private 멤버([createPathForElement] / [geometrySignature] / [getOrCreatePath])는 reflection 으로 호출한다
 *   (기존 회귀 suite 와 동일 패턴).
 *
 * frame budget 임계값은 CI/Robolectric 오버헤드를 고려해 목표(8.3ms) 를 1순위 단언으로 두되,
 * 측정값을 메시지로 항상 노출한다. 실측이 목표를 만족함을 보이는 것이 oracle 의 목적이다.
 */
@RunWith(RobolectricTestRunner::class)
class ShapeRendererImplResizePerfTest : BaseTest() {

    private val dpi = 320f
    private val renderer = ShapeRendererImpl(dpi = dpi)

    private val mediaContext = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = dpi,
        dirtyRect = null,
        clipBounds = null,
        reservedColor = ColorSpaceHint.SRGB
    )

    private val canvas = Canvas()

    // 120Hz frame budget. 8.3ms 안에 매 프레임 작업이 완료되어야 자연스러운 리사이즈 추종이 가능하다.
    private val frameBudgetMs = 8.3

    // ========== reflection 접근 (private 멤버) ==========

    private val createPathMethod = ShapeRendererImpl::class.java
        .getDeclaredMethod("createPathForElement", ShapeElement::class.java)
        .apply { isAccessible = true }

    private val geometrySignatureMethod = ShapeRendererImpl::class.java
        .getDeclaredMethod("geometrySignature", ShapeElement::class.java)
        .apply { isAccessible = true }

    private val getOrCreatePathMethod = ShapeRendererImpl::class.java
        .getDeclaredMethod("getOrCreatePath", ShapeElement::class.java)
        .apply { isAccessible = true }

    private fun createPathForElement(element: ShapeElement): Path =
        createPathMethod.invoke(renderer, element) as Path

    private fun geometrySignature(element: ShapeElement): String =
        geometrySignatureMethod.invoke(renderer, element) as String

    private fun getOrCreatePath(element: ShapeElement): Path =
        getOrCreatePathMethod.invoke(renderer, element) as Path

    // ========== ShapeElement 빌더 (리사이즈 프레임 모사) ==========

    /**
     * 리사이즈 frame 의 RECTANGLE/ELLIPSE element. frame 마다 우하단 좌표를 미세 증가시켜
     * geometry(vertices)를 바꿔 매 tick 구조적 cache miss 를 유발한다.
     */
    private fun twoVertexShape(id: ElementId, type: ShapeType, frame: Int): ShapeElement {
        // 1pt(=12_700 EMU) 단위로 우하단을 확장 — 매 frame geometry 가 달라짐.
        val extent = 914_400L + frame.toLong() * 12_700L
        return ShapeElement(
            id = id,
            bounds = RectEMU(left = 0, top = 0, right = extent, bottom = extent),
            zOrder = 0,
            shapeType = type,
            geometry = ShapeGeometry(
                vertices = listOf(
                    PointEMU(x = 0, y = 0),
                    PointEMU(x = extent, y = extent)
                )
            ),
            style = ShapeStyle.DEFAULT
        )
    }

    /**
     * N 정점 POLYGON element. frame 마다 반지름을 미세 증가시켜 모든 정점 좌표를 바꾼다(매 tick miss).
     * 정점은 원주 위 균등 분포 — N 이 클수록 Path 생성·서명 비용이 증가한다.
     */
    private fun polygonShape(id: ElementId, vertexCount: Int, frame: Int): ShapeElement {
        val cx = 1_500_000L
        val cy = 1_500_000L
        val radius = 1_000_000.0 + frame.toDouble() * 10_000.0
        val verts = (0 until vertexCount).map { i ->
            val theta = 2.0 * Math.PI * i / vertexCount
            PointEMU(
                x = (cx + radius * Math.cos(theta)).toLong(),
                y = (cy + radius * Math.sin(theta)).toLong()
            )
        }
        val geometry = ShapeGeometry(verts)
        return ShapeElement(
            id = id,
            bounds = geometry.calculateBounds(),
            zOrder = 0,
            shapeType = ShapeType.POLYGON,
            geometry = geometry,
            style = ShapeStyle.DEFAULT
        )
    }

    /**
     * 같은 도형을 dash 패턴만 바꿔 재구성한다. [ShapeElement] 는 plain class(no copy)이고 I-SE1
     * (bounds ≈ geometry.calculateBounds())을 강제하므로 id/bounds/geometry/transform 을 보존한 채
     * style 만 교체해 새 인스턴스를 만든다.
     */
    private fun ShapeElement.withDash(dash: LineDash): ShapeElement = ShapeElement(
        id = id,
        bounds = bounds,
        zOrder = zOrder,
        shapeType = shapeType,
        geometry = geometry,
        style = style.withDashPattern(dash),
        transform = transform
    )

    // ========== 측정 헬퍼 ==========

    /**
     * [frameWork] 를 워밍업 후 [samples] 회 측정한 ms 중앙값을 반환한다.
     * 각 호출은 1 frame 의 작업을 나타내며, [frameWork] 인자 frame index 는 매번 증가한다(geometry 변형).
     */
    private fun medianFrameMs(
        warmup: Int = 20,
        samples: Int = 60,
        frameWork: (frame: Int) -> Unit
    ): Double {
        repeat(warmup) { frameWork(it) }
        val times = (0 until samples).map { i ->
            val start = System.nanoTime()
            frameWork(warmup + i)
            (System.nanoTime() - start) / 1_000_000.0
        }.sorted()
        return times[times.size / 2]
    }

    private fun assertWithinBudget(label: String, medianMs: Double) {
        assertWithMessage("%s median frame: %.4f ms (budget %.1f ms)".format(label, medianMs, frameBudgetMs))
            .that(medianMs).isLessThan(frameBudgetMs)
    }

    // ========== 격리 측정: createPathForElement(miss) + geometrySignature ==========

    @Test
    fun `RECTANGLE 매 프레임 Path 재생성 + 서명 산출이 frame budget 내다`() {
        val id = ElementId.generate()
        val median = medianFrameMs { frame ->
            val element = twoVertexShape(id, ShapeType.RECTANGLE, frame)
            geometrySignature(element)
            createPathForElement(element)
        }
        assertWithinBudget("RECTANGLE createPath+signature", median)
    }

    @Test
    fun `ELLIPSE 매 프레임 Path 재생성 + 서명 산출이 frame budget 내다`() {
        val id = ElementId.generate()
        val median = medianFrameMs { frame ->
            val element = twoVertexShape(id, ShapeType.ELLIPSE, frame)
            geometrySignature(element)
            createPathForElement(element)
        }
        assertWithinBudget("ELLIPSE createPath+signature", median)
    }

    @Test
    fun `POLYGON N 다단계 정점 매 프레임 Path 재생성 + 서명 산출이 frame budget 내다`() {
        // N 다단계: 정점 수가 늘어도 매 프레임 비용이 budget 내인지 각 단계 독립 측정.
        for (vertexCount in listOf(4, 16, 64, 256)) {
            val id = ElementId.generate()
            val median = medianFrameMs { frame ->
                val element = polygonShape(id, vertexCount, frame)
                geometrySignature(element)
                createPathForElement(element)
            }
            assertWithinBudget("POLYGON(N=$vertexCount) createPath+signature", median)
        }
    }

    // ========== production render full 경로 (실 cache miss + 서명 + DashPathEffect 4종) ==========

    @Test
    fun `RECTANGLE render full 경로가 DashPathEffect 4종 모두 frame budget 내다`() {
        for (dash in LineDash.entries) {
            val id = ElementId.generate()
            val median = medianFrameMs { frame ->
                renderer.render(canvas, twoVertexShape(id, ShapeType.RECTANGLE, frame).withDash(dash), mediaContext)
            }
            assertWithinBudget("RECTANGLE render dash=$dash", median)
        }
    }

    @Test
    fun `ELLIPSE render full 경로가 DashPathEffect 4종 모두 frame budget 내다`() {
        for (dash in LineDash.entries) {
            val id = ElementId.generate()
            val median = medianFrameMs { frame ->
                renderer.render(canvas, twoVertexShape(id, ShapeType.ELLIPSE, frame).withDash(dash), mediaContext)
            }
            assertWithinBudget("ELLIPSE render dash=$dash", median)
        }
    }

    @Test
    fun `POLYGON N 다단계 정점 render full 경로가 DashPathEffect 4종 모두 frame budget 내다`() {
        for (vertexCount in listOf(4, 16, 64, 256)) {
            for (dash in LineDash.entries) {
                val id = ElementId.generate()
                val median = medianFrameMs { frame ->
                    renderer.render(canvas, polygonShape(id, vertexCount, frame).withDash(dash), mediaContext)
                }
                assertWithinBudget("POLYGON(N=$vertexCount) render dash=$dash", median)
            }
        }
    }

    // ========== 실 cache-miss 보장: 매 프레임 getOrCreatePath 가 신 Path 를 반환 ==========

    /**
     * 성능 측정 전제가 유효함을 봉인한다 — 리사이즈 매 프레임 [getOrCreatePath] 가 실제로 cache miss 하여
     * 새 Path 인스턴스를 반환해야(측정 대상이 캐시 HIT 의 O(1) 반환이 아니라 실 재생성이어야) D3 측정이
     * 의미를 갖는다. geometry 가 매 frame 다르므로 연속 두 frame 의 반환 Path 는 서로 다른 인스턴스다.
     *
     * 추가 전제: render-full 측정 도형은 [ShapeGeometry.validate] 를 통과해야 한다 — 통과 실패 시
     * renderShapeElement 가 조용히 early-return 하여 측정값이 0 에 가까운 false-green 이 된다. 측정에 쓰는
     * RECTANGLE/ELLIPSE(2 정점)·POLYGON(N≥4) 도형이 모두 validate 를 통과함을 명시 봉인한다.
     */
    @Test
    fun `리사이즈 매 프레임 getOrCreatePath 는 신 Path 인스턴스를 반환한다`() {
        val id = ElementId.generate()
        val first = getOrCreatePath(twoVertexShape(id, ShapeType.RECTANGLE, 0))
        val second = getOrCreatePath(twoVertexShape(id, ShapeType.RECTANGLE, 1))
        // 서로 다른 geometry → 다른 합성 key → 구조적 miss → 별개 인스턴스(측정 대상이 실 재생성임을 봉인).
        assertThat(second).isNotSameInstanceAs(first)

        // render-full 측정 도형이 validate 통과 → renderShapeElement early-return 없음(측정값 비-0 전제 봉인).
        assertThat(twoVertexShape(id, ShapeType.RECTANGLE, 0).geometry.validate(ShapeType.RECTANGLE)).isTrue()
        assertThat(twoVertexShape(id, ShapeType.ELLIPSE, 0).geometry.validate(ShapeType.ELLIPSE)).isTrue()
        assertThat(polygonShape(id, 4, 0).geometry.validate(ShapeType.POLYGON)).isTrue()
    }
}
