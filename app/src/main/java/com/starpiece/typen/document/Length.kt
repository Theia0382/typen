package com.starpiece.typen.document

import kotlinx.serialization.Serializable
import kotlin.math.abs

/**
 * 정수 EMU(English Metric Unit, ISO/IEC 29500) 길이 — 문서 좌표의 정준 단위다.
 *
 * 1 inch = 914,400 EMU 이고 기기 · 매체와 무관하다. 위치와 길이를 가리지 않는다 — page-local EMU 처럼 원점이 있는 좌표도 그
 * 원점에서 잰 EMU 길이다. 원점 가산은 부르는 쪽 몫이다.
 *
 * 다른 단위(매체 픽셀 [Px] · 타이포그래피 포인트 [Pt])와는 환산 멤버로만 오간다 — 단위가 다른 길이를 섞으면 컴파일되지 않는다.
 * 산술은 정확한 정수 연산만 둔다. `Float` · `Double` 이 끼는 식은 [value] 로 벗겨 계산하고 반올림을 그 식에서 정한다.
 *
 * 직렬화하면 감싼 `Long` 그대로 쓰고 읽는다 — 원시 `Long` 필드와 JSON 이 같다.
 *
 * @property value EMU 수
 */
@Serializable
@JvmInline
value class Emu(val value: Long) {

    /**
     * 이 길이를 [dpi] 의 매체 픽셀로 환산한다 — `pixel = EMU × (dpi / 914,400)`.
     *
     * 좌표 공간을 바꾸지 않는 스칼라 환산이라 위치와 길이 어디에나 쓴다.
     *
     * @param dpi 결과 픽셀의 DPI — 매체 래스터 DPI(화면 density × 160 · PDF · 썸네일 72) 또는 텍스트 측정의 정준 DPI(72)
     * @return 픽셀 길이
     * @throws IllegalArgumentException dpi 가 NaN · 무한이거나 유효 범위([Px.MIN_DPI] ~ [Px.MAX_DPI]) 밖인 경우
     */
    fun toPx(dpi: Float): Px {
        val validDpi = requireValidDpi(dpi)
        val pixelPerEmu = validDpi / PER_INCH.toFloat()
        return Px(value.toFloat() * pixelPerEmu)
    }

    /**
     * 가장 가까운 정수 포인트 — 정확히 .5 는 올림(half-up).
     *
     * Float 나눗셈을 거치지 않는 정수 산식 `(emu + PER_PT / 2) / PER_PT` 라 .5 경계에서도 결정적이다([PER_PT] = 12,700 은
     * 짝수라 절반 6,350 이 정확하다). 정수 포인트만 받는 소비자(PDF 페이지 박스)가 쓴다.
     *
     * @return 반올림한 포인트 수
     * @throws IllegalArgumentException 이 길이가 음수인 경우
     */
    fun toWholePoints(): Long {
        require(value >= 0) {
            "EMU must be non-negative: $value"
        }

        return (value + PER_PT / 2) / PER_PT
    }

    operator fun plus(other: Emu): Emu = Emu(value + other.value)

    operator fun minus(other: Emu): Emu = Emu(value - other.value)

    operator fun unaryMinus(): Emu = Emu(-value)

    operator fun times(factor: Int): Emu = Emu(value * factor)

    operator fun times(factor: Long): Emu = Emu(value * factor)

    /** 정수 나눗셈 — 0 쪽으로 버린다(`Long` 나눗셈과 같다). */
    operator fun div(divisor: Int): Emu = Emu(value / divisor)

    /** 정수 나눗셈 — 0 쪽으로 버린다(`Long` 나눗셈과 같다). */
    operator fun div(divisor: Long): Emu = Emu(value / divisor)

    operator fun compareTo(other: Emu): Int = value.compareTo(other.value)

    /** 감싼 수의 문자열 — 원시 `Long` 과 같은 표기라 로그 · 예외 메시지와 이 값을 성분으로 가진 data class 의 문자열이 원시 수일 때와 같다. */
    override fun toString(): String = value.toString()

    /** 절댓값 — `Long` 절댓값과 같다([Long.MIN_VALUE] 는 그대로). */
    fun abs(): Emu = Emu(kotlin.math.abs(value))

    /**
     * [minimum] 이상으로 올린 값 — `Long.coerceAtLeast` 와 같다.
     *
     * [Emu] 는 `Comparable` 이 아니어서 제네릭 `coerceAtLeast` 를 쓸 수 없다 — `Comparable` 로 만들면 그 제네릭 판이 값을 감싼다.
     */
    fun coerceAtLeast(minimum: Emu): Emu = Emu(value.coerceAtLeast(minimum.value))

    /** [maximum] 이하로 내린 값 — `Long.coerceAtMost` 와 같다. */
    fun coerceAtMost(maximum: Emu): Emu = Emu(value.coerceAtMost(maximum.value))

    /**
     * [minimum] ~ [maximum] 안으로 넣은 값 — `Long.coerceIn` 과 같다.
     *
     * @throws IllegalArgumentException maximum 이 minimum 보다 작은 경우
     */
    fun coerceIn(minimum: Emu, maximum: Emu): Emu = Emu(value.coerceIn(minimum.value, maximum.value))

    companion object {
        /**
         * 1 inch = 914,400 EMU (ISO/IEC 29500 표준 정의) — inch 기반 EMU 산출의 정본.
         *
         * 이 값을 바꾸면 모든 EMU ↔ 단위 환산과 `.typen` 의 시각 결과 · PDF 가 바뀐다.
         */
        const val PER_INCH: Int = 914_400

        /** 1 cm = 360,000 EMU — 미터법 환산의 정본. [PER_MM] 의 부모(× 10)이고 mm 기반 용지(A4 · A5 · B5) 산출에 쓴다. */
        const val PER_CM: Int = 360_000

        /** 1 mm = 36,000 EMU = [PER_CM] / 10. */
        const val PER_MM: Int = PER_CM / 10

        /** 1 point = 12,700 EMU (Adobe/DTP 표준 타이포그래피 단위) — 포인트 환산의 정본. */
        const val PER_PT: Int = 12_700

        /** 0 EMU. */
        val ZERO: Emu = Emu(0L)

        /** 둘 중 작은 값 — `minOf(Long, Long)` 과 같다. [Emu] 는 `Comparable` 이 아니어서 제네릭 `minOf` 대신 이 함수를 쓴다. */
        fun min(a: Emu, b: Emu): Emu = Emu(kotlin.math.min(a.value, b.value))

        /** 둘 중 큰 값 — `maxOf(Long, Long)` 과 같다. [Emu] 는 `Comparable` 이 아니어서 제네릭 `maxOf` 대신 이 함수를 쓴다. */
        fun max(a: Emu, b: Emu): Emu = Emu(kotlin.math.max(a.value, b.value))

        /**
         * 부호 있는 포인트를 가장 가까운 EMU 로 반올림한다 — 정확히 .5 는 0 에서 먼 쪽(대칭)으로 간다.
         *
         * 수식 조판 레코드처럼 `Double` 포인트로 오는 값, baseline 기준 음수 위치를 담는 값에 쓴다. [Pt.toEmu] 는 음수를 거부하고
         * `Float` 곱 뒤 버림이라 쓸 수 없다 — 두 환산은 정의역 · 반올림이 다른 별개 계약이고 [PER_PT] 하나를 공유한다. 대칭이라 같은
         * 크기의 위 · 아래 위치가 반올림으로 어긋나지 않는다(`f(-p) == -f(p)`).
         *
         * @param points 포인트 수 (음수 허용)
         * @return 반올림한 EMU 길이
         * @throws IllegalArgumentException points 가 NaN · 무한이거나 절댓값이 10000 보다 큰 경우
         */
        fun fromRoundedPoints(points: Double): Emu {
            require(!points.isNaN()) {
                "Point must not be NaN"
            }
            require(!points.isInfinite()) {
                "Point must not be Infinite"
            }
            require(abs(points) <= 10000.0) {
                "Point value too large (max |10000|): $points"
            }

            val magnitude = Math.round(abs(points) * PER_PT)
            return Emu(if (points < 0) -magnitude else magnitude)
        }
    }
}

/**
 * 매체 픽셀 길이 — 그 픽셀의 DPI 는 담지 않는다.
 *
 * DPI 는 환산하는 자리에서 받는다(매체 래스터 DPI · 측정 정준 DPI · 이미지 원본 DPI). DPI 가 다른 픽셀끼리 섞는 실수는 이
 * 타입이 막지 않는다.
 *
 * 비교 연산자(`compareTo`)는 두지 않는다 — 연산자 하나로는 `Float` 의 `<` 와 같은 결과를 낼 수 없다(`Float.compareTo` 는
 * `-0f < 0f` 를 참으로, NaN 을 가장 큰 값으로 본다). 비교는 [value] 끼리 한다.
 *
 * @property value 픽셀 수
 */
@Serializable
@JvmInline
value class Px(val value: Float) {

    /**
     * 이 길이를 EMU 로 환산한다 — `EMU = pixel × (914,400 / dpi)`, `Long` 으로 버림.
     *
     * 좌표 공간을 바꾸지 않는 스칼라 환산이라 content px → global EMU, page-local px → page-local EMU, 길이 어디에나 쓴다.
     * 픽셀 값은 NaN · 무한만 거부한다 — content 좌표는 화면 크기를 넘을 수 있고 page-local 좌표는 음수가 정상이다.
     *
     * @param dpi 이 픽셀의 DPI — 매체 래스터 DPI(화면 density × 160 · PDF · 썸네일 72), 텍스트 측정의 정준 DPI(72),
     *   이미지 원본 크기 DPI(96)
     * @return EMU 길이
     * @throws IllegalArgumentException 픽셀 값이 NaN · 무한이거나, dpi 가 NaN · 무한이거나 유효 범위 밖인 경우
     */
    fun toEmu(dpi: Float): Emu {
        // Content-space 좌표는 screen dimension을 초과할 수 있으므로 NaN/Infinite만 검증
        require(!value.isNaN()) { "pixel must not be NaN" }
        require(!value.isInfinite()) { "pixel must not be Infinite" }
        val validDpi = requireValidDpi(dpi)

        val emuPerPixel = Emu.PER_INCH.toFloat() / validDpi
        val emu = value * emuPerPixel

        // Long으로 변환 (버림)
        return Emu(emu.toLong())
    }

    operator fun plus(other: Px): Px = Px(value + other.value)

    operator fun minus(other: Px): Px = Px(value - other.value)

    operator fun unaryMinus(): Px = Px(-value)

    operator fun times(factor: Float): Px = Px(value * factor)

    operator fun div(divisor: Float): Px = Px(value / divisor)

    /** 감싼 수의 문자열 — 원시 `Float` 과 같은 표기라 로그 · 예외 메시지와 이 값을 성분으로 가진 data class 의 문자열이 원시 수일 때와 같다. */
    override fun toString(): String = value.toString()

    companion object {
        /**
         * 둘 중 큰 값 — `maxOf(Float, Float)` 와 같다(NaN 이 있으면 NaN). [Px] 는 `Comparable` 이 아니어서 제네릭 `maxOf` 대신 이 함수를
         * 쓴다.
         */
        fun max(a: Px, b: Px): Px = Px(kotlin.math.max(a.value, b.value))

        /**
         * 둘 중 작은 값 — `minOf(Float, Float)` 와 같다(NaN 이 있으면 NaN). [Px] 는 `Comparable` 이 아니어서 제네릭 `minOf` 대신 이 함수를
         * 쓴다.
         */
        fun min(a: Px, b: Px): Px = Px(kotlin.math.min(a.value, b.value))

        /**
         * Android `mdpi` 기준 DPI(`DisplayMetrics.DENSITY_MEDIUM` = 160) — 화면 래스터 DPI 등식 `density × 160` 의 분모가
         * 이 값을 다시 부른다(`ScreenDensity.DEFAULT_DENSITY_DPI`). 환산의 기본 인자가 아니다.
         *
         * 래스터 DPI 의 기준값이다. 텍스트 줄바꿈 측정 격자는 별개 상수(`CanonicalLayoutDpi.DPI`, 72)를 쓰고, PDF · 썸네일
         * 래스터 DPI(`PdfFormat.RASTER_DPI` · `CanvasThumbnailGenerator.THUMBNAIL_DPI`)는 이 값에서 파생되지 않는다.
         */
        const val DEFAULT_DPI: Float = 160f

        /**
         * 환산이 받는 DPI 의 최솟값 — PDF 표준(1 point = 1/72 inch)의 72 를 허용하고 0 · 음수를 막는다.
         *
         * 72 를 그대로 쓰는 매체(PDF · 썸네일 — 각자 독립 상수)와 화면 경로가 이 경계를 함께 쓴다.
         */
        const val MIN_DPI: Float = 72f

        /** 환산이 받는 DPI 의 최댓값 — 실무 범위(최신 기기 640)에 여유를 둔 800. */
        const val MAX_DPI: Float = 800f
    }
}

/**
 * 타이포그래피 포인트 길이 — 1 point = 1/72 inch = 12,700 EMU.
 *
 * 선 · 획 두께, 글자 크기, 화살촉 길이처럼 포인트로 정한 길이를 담는다. 직렬화하면 감싼 `Float` 그대로 쓰고 읽는다.
 *
 * @property value 포인트 수
 */
@Serializable
@JvmInline
value class Pt(val value: Float) {

    /**
     * 이 길이를 EMU 로 환산한다 — `EMU = point × 12,700`, `Float` 곱 뒤 `Long` 으로 버림.
     *
     * @return EMU 길이
     * @throws IllegalArgumentException 포인트가 NaN · 무한 · 음수이거나 10000 보다 큰 경우
     */
    fun toEmu(): Emu {
        // NaN 은 모든 비교가 거짓이고 ±∞ 는 범위 검사에 먼저 걸리므로 특수 값 검사를 앞에 둔다
        require(!value.isNaN()) {
            "Point must not be NaN"
        }
        require(!value.isInfinite()) {
            "Point must not be Infinite"
        }
        require(value >= 0f) {
            "Point must be non-negative: $value"
        }
        require(value <= 10000f) {
            "Point value too large (max 10000): $value"
        }

        return Emu((value * Emu.PER_PT).toLong())
    }

    /**
     * 반올림하지 않은 EMU — `point × 12,700` 을 `Double` 로.
     *
     * 반폭 · 돌출량처럼 결과를 직접 올림 · 반올림하는 기하 산식의 입력이다. 입력을 검사하지 않는다.
     */
    fun toEmuExact(): Double = value.toDouble() * Emu.PER_PT

    /**
     * 이 길이를 [dpi] 의 매체 픽셀로 환산한다 — `pixel = points × dpi / 72`.
     *
     * @param dpi 매체 래스터 DPI (화면 density × 160 · PDF · 썸네일 72)
     * @return 픽셀 길이
     * @throws IllegalArgumentException dpi 가 NaN · 무한이거나 유효 범위 밖인 경우
     */
    fun toPx(dpi: Float): Px {
        val validDpi = requireValidDpi(dpi)
        return Px(value * validDpi / PER_INCH)
    }

    /**
     * 글자 크기를 Paint 의 글자 크기 픽셀로 — `points × (dpi / 72)`.
     *
     * [toPx] 와 연산 순서가 다르다. 측정 풀(정준 DPI 72)에서는 반 포인트 단위 글자 크기에 대해 두 식의 결과가 같고, 래스터 풀(매체
     * dpi)에서는 1 ulp 다를 수 있다. 화면의 그리기 글자 크기를 바꾸지 않으려고 이 식을 따로 둔다. 입력을 검사하지 않는다.
     *
     * @param dpi 그 Paint 의 DPI
     */
    fun toTextSizePx(dpi: Float): Px = Px(value * (dpi / PER_INCH))

    /** `Float` 나눗셈 — 반폭(굵기 ÷ 2) 같은 포인트 길이의 몫. */
    operator fun div(divisor: Float): Pt = Pt(value / divisor)

    /** `Float` 곱 — 지우개 반지름(크기 × 비율)처럼 포인트 길이에 배율을 곱한다. */
    operator fun times(factor: Float): Pt = Pt(value * factor)

    operator fun plus(other: Pt): Pt = Pt(value + other.value)

    /** 감싼 수의 문자열 — 원시 `Float` 과 같은 표기라 로그 · 예외 메시지와 이 값을 성분으로 가진 data class 의 문자열이 원시 수일 때와 같다. */
    override fun toString(): String = value.toString()

    companion object {
        /** 1 inch = 72 points (Adobe/DTP 표준). */
        const val PER_INCH: Float = 72f
    }
}

/**
 * 있을 수도 없을 수도 있는 [Emu] — 프레임 경로에서 `Emu?` 대신 쓴다.
 *
 * 없음은 [None](객체 하나를 공유), 있음은 [Some] 이고, 갈래는 포괄 갈래 없는 `when` 으로 가른다. [Some] 은 부를 때마다 객체를
 * 하나 만든다 — `Emu?` 의 감싸기(`box-impl`)와 할당 수가 같고, 이 타입이 할당을 없애지는 않는다. 할당이 문제가 되는 자리에서는
 * 없음을 따로 가르는 꼴로 고친다.
 */
sealed interface OptionalEmu {

    /** 값 없음. */
    data object None : OptionalEmu

    /** [value] 가 있다. */
    data class Some(val value: Emu) : OptionalEmu
}

/*
 * 환산 입력의 DPI 검증 — DPI 가 0 · NaN · 무한이면 환산이 무한대나 NaN 을 내므로 환산 진입에서 거부한다.
 * 길이 값 자체의 부호나 크기는 여기서 보지 않는다(page-local EMU 는 음수가 정상이다).
 */
private fun requireValidDpi(dpi: Float): Float {
    require(!dpi.isNaN()) {
        "dpi must not be NaN: $dpi"
    }
    require(!dpi.isInfinite()) {
        "dpi must not be Infinite: $dpi"
    }
    require(dpi >= Px.MIN_DPI) {
        "dpi below minimum (${Px.MIN_DPI}): $dpi"
    }
    require(dpi <= Px.MAX_DPI) {
        "dpi exceeds maximum (${Px.MAX_DPI}): $dpi"
    }
    return dpi
}
