package com.starpiece.typen.core.document.shape

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import com.starpiece.typen.core.document.geometry.CoordinateSystem
import com.starpiece.typen.core.document.geometry.PointEMU
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/**
 * 선 끝 모양
 *
 * DrawingML의 ln/cap에 대응합니다.
 */
@Serializable
enum class LineCap {
    /** 끝이 잘린 형태 */
    @SerialName("BUTT")
    BUTT,
    /** 둥근 끝 */
    @SerialName("ROUND")
    ROUND,
    /** 사각형 끝 (선 두께만큼 연장) */
    @SerialName("SQUARE")
    SQUARE
}

/**
 * 선 연결 모양
 *
 * 두 선분이 만나는 꼭짓점의 형태를 정의합니다.
 */
@Serializable
enum class LineJoin {
    /** 뾰족한 연결 */
    @SerialName("MITER")
    MITER,
    /** 둥근 연결 */
    @SerialName("ROUND")
    ROUND,
    /** 잘린 연결 */
    @SerialName("BEVEL")
    BEVEL
}

/**
 * 선 패턴
 *
 * DrawingML의 ln/prstDash에 대응합니다.
 */
@Serializable
enum class LineDash {
    /** 실선 */
    @SerialName("SOLID")
    SOLID,
    /** 파선 */
    @SerialName("DASH")
    DASH,
    /** 점선 */
    @SerialName("DOT")
    DOT,
    /** 파선-점선 혼합 */
    @SerialName("DASH_DOT")
    DASH_DOT
}

/**
 * 채우기 타입
 *
 * DrawingML의 solidFill / noFill에 대응합니다.
 */
@Serializable
enum class FillType {
    /** 채우기 없음 */
    @SerialName("NONE")
    NONE,
    /** 단색 채우기 */
    @SerialName("SOLID")
    SOLID
}

/**
 * 선 스타일
 *
 * 불변 패턴 (Immutable)으로 설계하여 스레드 안전성을 보장합니다.
 * 렌더링 시 CoordinateSystem.pointToPixel()로 width를 픽셀 단위로 변환합니다.
 *
 * @property color 선 색상 (ARGB Int). 기본값: 검정(0xFF000000)
 * @property width 선 두께 (Points 단위). 기본값: 2.0pt
 * @property dashPattern 선 패턴
 * @property capStyle 선 끝 모양
 * @property joinStyle 선 연결 모양
 *
 * @see ShapeStyle
 */
@Serializable
data class LineStyle(
    val color: Int = DEFAULT_BLACK,
    val width: Float = 2.0f,
    val dashPattern: LineDash = LineDash.SOLID,
    val capStyle: LineCap = LineCap.ROUND,
    val joinStyle: LineJoin = LineJoin.ROUND
) {
    companion object {
        /**
         * 검정색 ARGB 값
         *
         * android.graphics.Color.BLACK과 동일한 값입니다.
         * Domain Layer에서 Android Framework 의존성을 제거하기 위해 상수로 정의합니다.
         */
        const val DEFAULT_BLACK: Int = 0xFF000000.toInt()

        /**
         * MITER join 의 첨점 비율 한도 — 이 값을 넘는 모서리는 BEVEL 로 그려진다.
         *
         * 렌더러가 `Paint.strokeMiter` 에 이 값을 설정한다(Android 기본값 4 와 같다). 돌출 산식과 렌더가 같은
         * 한도를 쓰게 하는 단일 정의다.
         */
        const val MITER_LIMIT: Float = 4f

        /** 직각 모서리(사각형 · 이미지 창)의 MITER 첨점 비율 — 1/sin(45°) = √2. */
        val RIGHT_ANGLE_MITER_RATIO: Double = sqrt(2.0)

        /** SQUARE cap 의 끝점 모서리 배율 — 반폭 정사각형의 대각 반지름 √2. */
        private val SQUARE_CAP_RATIO: Double = sqrt(2.0)

        /**
         * 닫힌 다각형 [vertices] 의 모서리별 MITER 첨점 비율 1/sin(θ/2) 중 [MITER_LIMIT] 이하인 값의 최댓값.
         *
         * 한도를 넘는 모서리(예각)는 BEVEL 로 그려져 돌출이 w/2 이하이므로 1 로 친다. 이웃과 같은 좌표의 정점
         * (길이 0 변)은 건너뛴다. 서로 다른 정점이 3개 미만이면 1 이다.
         */
        fun polygonMiterRatio(vertices: List<PointEMU>): Double {
            val distinct = vertices.filterIndexed { index, point ->
                point != vertices[(index + 1) % vertices.size]
            }
            if (distinct.size < 3) return 1.0
            var best = 1.0
            for (index in distinct.indices) {
                val corner = distinct[index]
                val prev = distinct[(index - 1 + distinct.size) % distinct.size]
                val next = distinct[(index + 1) % distinct.size]
                val ax = (prev.x - corner.x).toDouble()
                val ay = (prev.y - corner.y).toDouble()
                val bx = (next.x - corner.x).toDouble()
                val by = (next.y - corner.y).toDouble()
                val cos = ((ax * bx + ay * by) / (hypot(ax, ay) * hypot(bx, by))).coerceIn(-1.0, 1.0)
                // sin(θ/2) = √((1 − cos θ) / 2). θ → 0 이면 비율이 무한대로 한도를 넘는다(BEVEL).
                val sinHalf = sqrt((1.0 - cos) / 2.0)
                if (sinHalf <= 0.0) continue
                val ratio = 1.0 / sinHalf
                if (ratio <= MITER_LIMIT && ratio > best) best = ratio
            }
            return best
        }
    }

    /*
     * 잉크 돌출 — 선(도형 외곽선 · 이미지 테두리)의 잉크가 기하(선 중심) 밖으로 나가는 축 방향 최대 돌출량 산식 SSoT.
     *
     * 선은 기하에 걸쳐 그려지므로(선 폭의 절반씩 양쪽) 기하의 표시 rect 밖으로 잉크가 나간다. 도형·이미지를
     * 페이지 안에 두는 판정은 이 돌출량만큼 넓힌 경계(잉크 경계 —
     * `PageElement.inkBoundsEmu`)로 한다 — 벽에 닿은 선이 잘리지 않게 하기
     * 위해서다.
     *
     * # 보수적 상한
     *
     * 돌출량은 실제 렌더 잉크가 넘지 않는 **상한**이다. 선 끝·모서리 모양에 따라 다음 배율을 선 폭 절반에 곱한다.
     *
     * - ROUND cap · ROUND join(기본값) — 경로와 반지름 w/2 원판의 Minkowski 합이라 축 방향 돌출이 정확히 w/2.
     *   BUTT cap · BEVEL join 은 그 부분집합이라 w/2 이하다. 배율 1.
     * - SQUARE cap — 끝점에 반폭 정사각형을 덧대 모서리가 끝점에서 (w/2)·√2 떨어진다. 끝점이 있는 경로(열린
     *   경로 · 점선의 각 dash)에서만 그려진다. 배율 √2.
     * - MITER join — 첨점이 꼭짓점에서 이등분선 방향으로 (w/2)/sin(θ/2) 떨어진다(θ = 두 변이 이루는 각).
     *   비율 1/sin(θ/2) 가 [MITER_LIMIT] 를 넘으면 렌더러가 그 모서리를 BEVEL 로 그리므로 배율 1 이다.
     * - 레거시 scale ≠ 1 — 렌더러가 로컬 경로를 `canvas.scale` 안에서 그려 선 폭도 함께 커진다.
     *   `max(|scaleX|, |scaleY|)` 를 곱한다.
     *
     * 비기본 스타일에서는 상한이 실제 잉크보다 클 수 있다(예: 회전하지 않은 사각형 MITER 는 실제 w/2, 상한
     * (w/2)·√2) — 그만큼 벽과 틈이 남는 대신 선은 잘리지 않는다. 화살표 머리 날개는 돌출에 넣지 않는다(끝점
     * 근처 국소 기하 — 벽과 나란히 끝점을 놓을 때만 잘린다).
     *
     * # Domain Layer 순수성
     *
     * `android.*` / `androidx.*` 의존 0. 렌더러(`LinePaintConfigurator`)가 [MITER_LIMIT] 를 Paint 에 그대로 설정해 두
     * 층이 같은 한도를 쓴다.
     */

    /**
     * 이 스타일로 그린 선의 축 방향 최대 돌출량(EMU, 올림).
     *
     * @param cornerMiterRatio 경로 모서리 중 MITER 로 그려질 첨점 비율의 최댓값(모서리가 없으면 1) — 한도를
     *   넘는 값은 BEVEL 이므로 1 로 취급한다.
     * @param open 경로에 끝점이 있는가(LINE · ARROW 몸통). 닫힌 경로는 점선일 때만 dash 끝에 cap 이 그려진다.
     * @param scale 선 폭에 곱해지는 레거시 배율 (`max(|scaleX|, |scaleY|)`).
     * @return 돌출량 (EMU). 두께가 0 이하·NaN 이면 0.
     */
    fun outsetEmu(cornerMiterRatio: Double, open: Boolean, scale: Float): Long {
        if (!(width > 0f)) return 0L
        val half = width.toDouble() * CoordinateSystem.EMU_PER_PT / 2.0
        val capRatio =
            if (capStyle == LineCap.SQUARE && (open || dashPattern != LineDash.SOLID)) {
                SQUARE_CAP_RATIO
            } else {
                1.0
            }
        val joinRatio =
            if (joinStyle == LineJoin.MITER && cornerMiterRatio <= MITER_LIMIT) cornerMiterRatio else 1.0
        return ceil(half * max(capRatio, joinRatio) * abs(scale).toDouble()).toLong()
    }

    /**
     * 이 스타일로 그린 도형 외곽선의 돌출량 — [shapeType] 별 모서리 비율·열림 여부를 정해 [outsetEmu] 에 넘긴다.
     *
     * - RECTANGLE · TEXT_BOX — 직각 모서리 [RIGHT_ANGLE_MITER_RATIO].
     * - ELLIPSE — 모서리 없음(1).
     * - LINE · ARROW — 한 구간이라 join 없음(1), 열린 경로.
     * - POLYGON — [vertices] 의 모서리별 비율 중 한도 이하 최댓값([polygonMiterRatio]).
     *
     * 모서리 각은 base(로컬) 정점으로 잰다 — 렌더러는 로컬 정점으로 만든 경로를 `canvas.scale` 안에서
     * 그려, 모서리 판정(miter/bevel)이 로컬 경로에서 정해진 뒤 scale 로 늘어난다.
     *
     * @param shapeType 도형 종류.
     * @param vertices 도형의 base 정점 (`ShapeGeometry.vertices`).
     * @param scale 레거시 배율 (`max(|scaleX|, |scaleY|)`).
     * @return 돌출량 (EMU).
     */
    fun shapeOutsetEmu(shapeType: ShapeType, vertices: List<PointEMU>, scale: Float): Long {
        val cornerRatio = when (shapeType) {
            ShapeType.RECTANGLE, ShapeType.TEXT_BOX -> RIGHT_ANGLE_MITER_RATIO
            ShapeType.ELLIPSE, ShapeType.LINE, ShapeType.ARROW -> 1.0
            ShapeType.POLYGON -> polygonMiterRatio(vertices)
        }
        return outsetEmu(cornerRatio, open = !shapeType.isClosed, scale = scale)
    }
}

/**
 * 채우기 스타일
 *
 * @property type 채우기 타입 (NONE, SOLID)
 * @property color 채우기 색상 (ARGB Int). 기본값: 흰색(0xFFFFFFFF)
 * @property alpha 채우기 투명도 (0-255). 기본값: 255 (불투명)
 */
@Serializable
data class FillStyle(
    val type: FillType = FillType.NONE,
    val color: Int = DEFAULT_WHITE,
    val alpha: Int = 255
) {
    companion object {
        /**
         * 흰색 ARGB 값
         *
         * android.graphics.Color.WHITE와 동일한 값입니다.
         * Domain Layer에서 Android Framework 의존성을 제거하기 위해 상수로 정의합니다.
         */
        const val DEFAULT_WHITE: Int = 0xFFFFFFFF.toInt()
    }
}

/**
 * 도형 스타일 (선 + 채우기)
 *
 * 불변 패턴으로 설계되었습니다. with* 메서드로 복사본을 생성하여 스타일을 변경합니다.
 *
 * @property lineStyle 선 스타일
 * @property fillStyle 채우기 스타일
 *
 * @see ShapeElement
 */
@Serializable
data class ShapeStyle(
    val lineStyle: LineStyle = LineStyle(),
    val fillStyle: FillStyle = FillStyle()
) {
    /**
     * 선 색상 변경
     *
     * @param color 새 선 색상 (ARGB Int)
     * @return 선 색상이 변경된 새 ShapeStyle
     */
    fun withLineColor(color: Int): ShapeStyle =
        copy(lineStyle = lineStyle.copy(color = color))

    /**
     * 선 두께 변경
     *
     * @param width 새 선 두께 (Points)
     * @return 선 두께가 변경된 새 ShapeStyle
     */
    fun withLineWidth(width: Float): ShapeStyle =
        copy(lineStyle = lineStyle.copy(width = width))

    /**
     * 채우기 색상 변경 (SOLID 타입으로 자동 전환)
     *
     * @param color 새 채우기 색상 (ARGB Int)
     * @return 채우기가 적용된 새 ShapeStyle
     */
    fun withFillColor(color: Int): ShapeStyle =
        copy(fillStyle = fillStyle.copy(type = FillType.SOLID, color = color))

    /**
     * 채우기 타입 변경
     *
     * @param type 새 채우기 타입
     * @return 채우기 타입이 변경된 새 ShapeStyle
     */
    fun withFillType(type: FillType): ShapeStyle =
        copy(fillStyle = fillStyle.copy(type = type))

    /**
     * 선 패턴 변경
     *
     * @param pattern 새 선 패턴
     * @return 선 패턴이 변경된 새 ShapeStyle
     */
    fun withDashPattern(pattern: LineDash): ShapeStyle =
        copy(lineStyle = lineStyle.copy(dashPattern = pattern))

    companion object {
        /** 기본 스타일: 검정 2pt 실선, 채우기 없음 */
        val DEFAULT = ShapeStyle()
    }
}
