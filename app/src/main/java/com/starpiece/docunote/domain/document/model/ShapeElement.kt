package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.HandlePosition
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeTransform
import com.starpiece.docunote.domain.shape.model.ShapeType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import java.util.UUID

/**
 * 도형 요소 (ParagraphElement 구현체)
 *
 * Paragraph 내에 포함되는 도형 데이터 모델입니다.
 * DrawingElement(손글씨)와 동일한 계층 위치에서 독립적으로 운영됩니다.
 *
 * ParagraphElement 계층:
 * - [Run] (텍스트) - Phase 1
 * - [DrawingElement] (손글씨) - Phase 2
 * - ShapeElement (도형) - Phase 3 (본 클래스)
 *
 * 패키지 배치: DrawingElement와 동일하게 domain.document.model 패키지에 배치합니다.
 * Kotlin의 sealed interface는 같은 패키지 내에서만 구현할 수 있기 때문입니다.
 * Shape 관련 보조 타입(ShapeType, ShapeGeometry 등)은 domain.shape.model에 위치합니다.
 *
 * 좌표계: 모든 좌표는 EMU (English Metric Unit) 단위
 * 직렬화: @SerialName("ShapeElement")으로 ParagraphElement 다형적 직렬화 자동 지원
 *
 * @property id 요소 고유 ID (UUID)
 * @property shapeType 도형 타입
 * @property geometry 꼭짓점/제어점 (EMU 좌표)
 * @property style 선 스타일 + 채우기 스타일
 * @property transform 변환 정보 (이동, 회전, 스케일)
 * @property bounds 바운딩 박스 (EMU 좌표, [updateBounds]로 계산)
 *
 * @see ParagraphElement
 * @see ShapeType
 * @see ShapeGeometry
 * @see ShapeStyle
 * @see ShapeTransform
 */
@Serializable
@SerialName("ShapeElement")
data class ShapeElement(
    override val id: String = UUID.randomUUID().toString(),
    val shapeType: ShapeType,
    val geometry: ShapeGeometry,
    val style: ShapeStyle = ShapeStyle.DEFAULT,
    val transform: ShapeTransform = ShapeTransform.IDENTITY,
    var bounds: RectEMU = RectEMU.empty()
) : ParagraphElement {

    /**
     * 소속 Paragraph 참조 (양방향)
     *
     * Serialization에서 제외하여 순환 참조를 방지합니다.
     * [Paragraph.addElement] 시 설정됩니다.
     *
     * 패턴 참조: Run.parentParagraph (domain/document/model/Run.kt)
     */
    @Transient
    var parentParagraph: Paragraph? = null

    /**
     * 유효성 검증
     *
     * ParagraphElement.validate() 구현
     *
     * 규칙:
     * - geometry.vertices가 도형 타입의 최소 요구 꼭짓점 수를 충족
     * - lineStyle.width > 0
     * - bounds가 비어있지 않음 (빈 bounds는 updateBounds() 미호출 의미)
     *
     * @return 유효하면 true
     */
    override fun validate(): Boolean {
        return geometry.validate(shapeType) &&
                style.lineStyle.width > 0f &&
                !bounds.isEmpty()
    }

    /**
     * 바운딩 박스 업데이트
     *
     * geometry로부터 바운딩 박스를 재계산합니다.
     * ShapeEngine에서 도형 생성/수정 시 호출합니다.
     *
     * 패턴 참조: DrawingElement.updateBounds() (domain/document/model/DrawingElement.kt:89)
     */
    fun updateBounds() {
        bounds = geometry.calculateBounds()
    }

    /**
     * 점이 도형 내부에 있는지 확인 (히트 테스트)
     *
     * 도형 타입별로 다른 알고리즘을 적용합니다:
     * - LINE/ARROW: 점-선분 거리 기반 (threshold 이내)
     * - RECTANGLE/TEXT_BOX: 바운딩 박스 내부 판정
     * - ELLIPSE: 타원 방정식 기반
     * - POLYGON: Ray casting 알고리즘
     *
     * @param x 검사할 X 좌표 (EMU)
     * @param y 검사할 Y 좌표 (EMU)
     * @param threshold 선형 도형의 근접 판정 임계값 (EMU). 기본 45720 EMU (~0.5mm)
     * @return 도형 내부이면 true
     */
    fun containsPoint(x: Int, y: Int, threshold: Int = DEFAULT_HIT_THRESHOLD): Boolean {
        // 역변환: 터치 좌표를 원본 geometry 공간으로 변환
        val inv = inverseTransformPoint(x, y)
        val ix = inv.x
        val iy = inv.y

        return when (shapeType) {
            ShapeType.LINE, ShapeType.ARROW -> {
                // LINE/ARROW는 원본 vertices 사용 (normalizedVertices는 기울기를 왜곡)
                val v = geometry.vertices
                if (v.size < 2) return false
                pointToSegmentDistance(ix, iy, v[0], v[1]) <= threshold
            }
            ShapeType.RECTANGLE, ShapeType.TEXT_BOX -> {
                val nv = geometry.normalizedVertices()
                ix in nv[0].x..nv[1].x && iy in nv[0].y..nv[1].y
            }
            ShapeType.ELLIPSE -> {
                val nv = geometry.normalizedVertices()
                val cx = (nv[0].x + nv[1].x) / 2.0
                val cy = (nv[0].y + nv[1].y) / 2.0
                val a = (nv[1].x - nv[0].x) / 2.0
                val b = (nv[1].y - nv[0].y) / 2.0
                if (a == 0.0 || b == 0.0) return false
                val dx = (ix - cx) / a
                val dy = (iy - cy) / b
                (dx * dx + dy * dy) <= 1.0
            }
            ShapeType.POLYGON -> {
                raycastContains(ix, iy, geometry.vertices)
            }
        }
    }

    /**
     * 지정한 좌표에 위치한 편집 핸들 반환
     *
     * @param x 검사할 X 좌표 (EMU)
     * @param y 검사할 Y 좌표 (EMU)
     * @param handleRadius 핸들 판정 반경 (EMU). 기본 91440 EMU (~1mm)
     * @return 해당 위치의 HandlePosition, 없으면 null
     */
    fun getHandleAt(x: Int, y: Int, handleRadius: Int = DEFAULT_HANDLE_RADIUS): HandlePosition? {
        // 역변환: 터치 좌표를 원본 geometry 공간으로 변환
        val inv = inverseTransformPoint(x, y)
        val handles = getHandlePositions()
        for ((handle, point) in handles) {
            if (point.distanceTo(inv) <= handleRadius) {
                return handle
            }
        }
        return null
    }

    /**
     * 도형의 모든 편집 핸들 좌표 반환
     *
     * 선형 도형(LINE, ARROW)은 시작점/끝점 핸들만 반환합니다.
     * 닫힌 도형은 8방향 + 회전 핸들을 반환합니다.
     *
     * @return HandlePosition과 EMU 좌표의 Map
     */
    fun getHandlePositions(): Map<HandlePosition, PointEMU> {
        val b = bounds

        return when (shapeType) {
            ShapeType.LINE, ShapeType.ARROW -> mapOf(
                HandlePosition.LINE_START to geometry.vertices[0],
                HandlePosition.LINE_END to geometry.vertices[1]
            )
            else -> mapOf(
                HandlePosition.TOP_LEFT to PointEMU(b.left, b.top),
                HandlePosition.TOP_CENTER to PointEMU(b.centerX, b.top),
                HandlePosition.TOP_RIGHT to PointEMU(b.right, b.top),
                HandlePosition.MIDDLE_LEFT to PointEMU(b.left, b.centerY),
                HandlePosition.MIDDLE_RIGHT to PointEMU(b.right, b.centerY),
                HandlePosition.BOTTOM_LEFT to PointEMU(b.left, b.bottom),
                HandlePosition.BOTTOM_CENTER to PointEMU(b.centerX, b.bottom),
                HandlePosition.BOTTOM_RIGHT to PointEMU(b.right, b.bottom),
                HandlePosition.ROTATION to PointEMU(b.centerX, b.top - ROTATION_HANDLE_OFFSET)
            )
        }
    }

    // ========== Private 헬퍼 ==========

    /**
     * 터치 좌표를 원본 geometry 공간으로 역변환
     *
     * transform의 역순(Translate → Rotate → Scale)으로 적용하여
     * 이동/회전/스케일된 도형의 히트 테스트를 정확하게 수행합니다.
     */
    private fun inverseTransformPoint(x: Int, y: Int): PointEMU {
        if (transform.isIdentity()) return PointEMU(x, y)

        val bounds = geometry.calculateBounds()
        val cx = bounds.centerX.toDouble()
        val cy = bounds.centerY.toDouble()

        // 역순: 1. offset 역변환
        var invX = (x - transform.offsetX).toDouble()
        var invY = (y - transform.offsetY).toDouble()

        // 2. rotation 역변환 (피벗 = geometry 중심)
        if (transform.rotation != 0f) {
            val rad = -Math.toRadians(transform.rotation.toDouble())
            val dx = invX - cx
            val dy = invY - cy
            invX = dx * kotlin.math.cos(rad) - dy * kotlin.math.sin(rad) + cx
            invY = dx * kotlin.math.sin(rad) + dy * kotlin.math.cos(rad) + cy
        }

        // 3. scale 역변환
        if (transform.scaleX != 1f || transform.scaleY != 1f) {
            invX = (invX - cx) / transform.scaleX + cx
            invY = (invY - cy) / transform.scaleY + cy
        }

        return PointEMU(invX.toInt(), invY.toInt())
    }

    /**
     * 점에서 선분까지의 최단 거리 (EMU 단위)
     *
     * 점 (px, py)에서 선분 ab까지의 최단 수직 거리를 계산합니다.
     * 투영점이 선분 밖에 있으면 가장 가까운 끝점까지의 거리를 반환합니다.
     */
    private fun pointToSegmentDistance(px: Int, py: Int, a: PointEMU, b: PointEMU): Double {
        val dx = (b.x - a.x).toDouble()
        val dy = (b.y - a.y).toDouble()
        val lenSq = dx * dx + dy * dy
        if (lenSq == 0.0) return PointEMU(px, py).distanceTo(a)

        val t = ((px - a.x) * dx + (py - a.y) * dy) / lenSq
        val clamped = t.coerceIn(0.0, 1.0)
        val projX = a.x + clamped * dx
        val projY = a.y + clamped * dy
        val ddx = px - projX
        val ddy = py - projY
        return kotlin.math.sqrt(ddx * ddx + ddy * ddy)
    }

    /**
     * Ray casting 알고리즘으로 점이 다각형 내부인지 판정
     *
     * 점에서 오른쪽으로 반직선을 쏘아 다각형 변과 교차하는 횟수를 셉니다.
     * 홀수이면 내부, 짝수이면 외부입니다.
     */
    private fun raycastContains(px: Int, py: Int, vertices: List<PointEMU>): Boolean {
        var inside = false
        val n = vertices.size
        var j = n - 1
        for (i in 0 until n) {
            val vi = vertices[i]
            val vj = vertices[j]
            if ((vi.y > py) != (vj.y > py) &&
                px < (vj.x - vi.x).toLong() * (py - vi.y) / (vj.y - vi.y) + vi.x
            ) {
                inside = !inside
            }
            j = i
        }
        return inside
    }

    companion object {
        /** 회전 핸들의 바운딩 박스 상단으로부터의 오프셋 (EMU, ~5mm) */
        private const val ROTATION_HANDLE_OFFSET = 180000

        /** 히트 테스트 기본 임계값 (EMU, ~0.5mm). 스타일러스 정밀도 고려 */
        private const val DEFAULT_HIT_THRESHOLD = 45720

        /** 핸들 판정 기본 반경 (EMU, ~1mm) */
        private const val DEFAULT_HANDLE_RADIUS = 91440
    }
}
