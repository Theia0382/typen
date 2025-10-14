package com.starpiece.docunote.domain.handwriting.model

import android.graphics.Path
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.RectEMU
import kotlinx.serialization.Serializable
import java.util.UUID

/**
 * 벡터 기반 손글씨 스트로크
 *
 * EMU 좌표계로 저장되며, 필압 정보를 포함합니다.
 * Android Path API로 변환하여 렌더링됩니다.
 *
 * MVP Phase 2:
 * - 벡터 기반 포인트 저장
 * - 필압 정보 포함
 * - Android Path 변환
 * - 바운딩 박스 계산
 * - JSON 직렬화 지원
 *
 * Phase 3+:
 * - Douglas-Peucker 알고리즘 (포인트 간소화)
 * - Bézier Curve 보간 (부드러운 곡선)
 * - .docx DrawingML 변환
 *
 * @property id 스트로크 고유 ID
 * @property _points 포인트 리스트 (private mutable, public immutable)
 * @property penType 펜 타입
 * @property color 색상 (ARGB 형식)
 * @property baseWidth 기본 선 굵기 (Points 단위)
 * @property timestamp 생성 시각
 */
@Serializable
data class Stroke(
    val id: String = UUID.randomUUID().toString(),
    @kotlinx.serialization.SerialName("points")
    private val _points: MutableList<StrokePoint> = mutableListOf(),
    val penType: PenType = PenType.PEN,
    val color: Int = 0xFF000000.toInt(),  // ARGB
    val baseWidth: Float = 2.0f,          // Points 단위
    val timestamp: Long = System.currentTimeMillis()
) {
    /**
     * 포인트 리스트 (읽기 전용)
     *
     * 외부에서 포인트 리스트를 직접 수정할 수 없도록 불변 리스트로 노출합니다.
     */
    val points: List<StrokePoint> get() = _points.toList()

    /**
     * 포인트 추가
     *
     * 터치 무브 이벤트 시 호출됩니다.
     * 새 포인트를 스트로크에 추가합니다.
     *
     * @param point 추가할 StrokePoint
     */
    fun addPoint(point: StrokePoint) {
        require(point.validate()) { "Invalid StrokePoint: pressure must be in 0.0..1.0" }
        _points.add(point)
    }

    /**
     * 스트로크의 바운딩 박스 계산
     *
     * 모든 포인트를 포함하는 최소 사각형 영역을 계산합니다.
     * 선 굵기를 고려하여 여백을 추가합니다.
     *
     * @return EMU 좌표계 바운딩 박스
     */
    fun getBounds(): RectEMU {
        if (_points.isEmpty()) {
            return RectEMU(0, 0, 0, 0)
        }

        var minX = Int.MAX_VALUE
        var minY = Int.MAX_VALUE
        var maxX = Int.MIN_VALUE
        var maxY = Int.MIN_VALUE

        for (point in _points) {
            if (point.x < minX) minX = point.x
            if (point.y < minY) minY = point.y
            if (point.x > maxX) maxX = point.x
            if (point.y > maxY) maxY = point.y
        }

        // 선 굵기를 고려한 여백 추가
        // PRESSURE_PEN의 경우 최대 굵기 (baseWidth * 1.5) 사용
        val effectiveWidth = if (penType == PenType.PRESSURE_PEN) {
            baseWidth * 1.5f
        } else {
            baseWidth
        }
        val widthMarginEMU = CoordinateSystem.pointToEMU(effectiveWidth / 2)

        minX -= widthMarginEMU
        minY -= widthMarginEMU
        maxX += widthMarginEMU
        maxY += widthMarginEMU

        return RectEMU(minX, minY, maxX - minX, maxY - minY)
    }

    /**
     * Android Path로 변환
     *
     * 렌더링을 위해 사용됩니다.
     * DPI를 고려하여 EMU → Pixel 변환합니다.
     *
     * MVP Phase 2: 단순 직선 연결
     * Phase 3+: Bézier Curve 보간
     *
     * @param dpi 화면 DPI
     * @return Android Path 객체
     */
    fun toPath(dpi: Float): Path {
        val path = Path()
        if (_points.isEmpty()) return path

        // 첫 포인트로 이동
        val firstPoint = _points.first()
        val firstX = CoordinateSystem.emuToPixel(firstPoint.x, dpi)
        val firstY = CoordinateSystem.emuToPixel(firstPoint.y, dpi)
        path.moveTo(firstX, firstY)

        // 나머지 포인트들을 직선으로 연결
        for (i in 1 until _points.size) {
            val point = _points[i]
            val x = CoordinateSystem.emuToPixel(point.x, dpi)
            val y = CoordinateSystem.emuToPixel(point.y, dpi)
            path.lineTo(x, y)
        }

        return path
    }

    /**
     * 빈 스트로크 여부
     *
     * @return 포인트가 없으면 true
     */
    fun isEmpty(): Boolean = _points.isEmpty()

    /**
     * 스트로크 유효성 검증
     *
     * 렌더링 가능한 스트로크인지 확인합니다.
     *
     * @return 유효하면 true
     */
    fun validate(): Boolean {
        return _points.size >= 2 &&
                baseWidth > 0 &&
                _points.all { it.validate() }
    }

    /**
     * DrawingElement로 변환
     *
     * Document 구조에 통합하기 위해 사용됩니다.
     * Phase 2+에서 구현됩니다.
     *
     * @return DrawingElement 객체
     */
    fun toDrawingElement(): com.starpiece.docunote.domain.handwriting.model.DrawingElement {
        return com.starpiece.docunote.domain.handwriting.model.DrawingElement(
            id = UUID.randomUUID().toString(),
            _strokes = mutableListOf(this),
            bounds = getBounds()
        )
    }

    /**
     * 포인트 개수
     *
     * @return 스트로크의 포인트 개수
     */
    fun getPointCount(): Int = _points.size

    /**
     * 스트로크 길이 추정
     *
     * 모든 포인트 간 직선 거리의 합으로 계산합니다.
     *
     * @return 추정 길이 (EMU 단위)
     */
    fun estimateLength(): Float {
        if (_points.size < 2) return 0f

        var length = 0f
        for (i in 0 until _points.size - 1) {
            val p1 = _points[i]
            val p2 = _points[i + 1]
            val dx = (p2.x - p1.x).toFloat()
            val dy = (p2.y - p1.y).toFloat()
            length += kotlin.math.sqrt(dx * dx + dy * dy)
        }
        return length
    }

    /**
     * 평균 필압 계산
     *
     * @return 평균 필압 값 (0.0 ~ 1.0)
     */
    fun getAveragePressure(): Float {
        if (_points.isEmpty()) return 0f
        return _points.map { it.pressure }.average().toFloat()
    }
}
