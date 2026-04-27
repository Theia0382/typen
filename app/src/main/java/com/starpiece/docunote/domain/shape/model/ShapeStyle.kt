package com.starpiece.docunote.domain.shape.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 선 끝 모양
 *
 * DrawingML의 ln/cap에 대응합니다.
 */
@Serializable
enum class LineCap {
    /** 끝이 잘린 형태 (기본) */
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
    DASH_DOT;

    /**
     * Android DashPathEffect 간격으로 변환
     *
     * @param strokeWidth 선 두께 (pixel)
     * @return FloatArray(on, off) 패턴, SOLID이면 null
     */
    fun toDashIntervals(strokeWidth: Float): FloatArray? {
        return when (this) {
            SOLID -> null
            DASH -> floatArrayOf(strokeWidth * 4, strokeWidth * 2)
            DOT -> floatArrayOf(strokeWidth, strokeWidth * 2)
            DASH_DOT -> floatArrayOf(
                strokeWidth * 4, strokeWidth * 2,
                strokeWidth, strokeWidth * 2
            )
        }
    }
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
