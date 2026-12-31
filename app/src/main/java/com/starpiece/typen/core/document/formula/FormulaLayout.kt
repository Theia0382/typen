package com.starpiece.typen.core.document.formula

import com.starpiece.typen.core.document.shape.LineCap
import com.starpiece.typen.core.document.shape.LineJoin
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 수식 하나의 조판 결과 — 엔진과 무관한 그림과 크기.
 *
 * 모든 길이 · 위치는 EMU, +y 는 아래다. 최상위 [items] 의 원점은 수식의 **왼쪽 baseline 점**이고, [FormulaItem.Group]
 * 안 항목은 그 그룹의 좌표계 기준이다. 크기는 수식의 잉크 경계다 — [ascent] 는 baseline 위, [descent] 는 baseline 아래.
 *
 * 문서에 저장되는 그림의 정본이다(ADR-0280) — 갈래 이름(`@SerialName`)은 `.typen` wire 의 일부라 바꾸지 않는다.
 *
 * @property advance 수식 폭
 * @property key 이 결과를 만든 입력 — 저장 결과의 무효 판정에 쓴다(ADR-0280)
 */
@Serializable
data class FormulaLayout(
    val advance: Long,
    val ascent: Long,
    val descent: Long,
    val items: List<FormulaItem>,
    val key: FormulaLayoutKey,
) {
    /**
     * 조판 결과의 형상이 렌더러가 그리기에 맞는가 — 클립보드 붙여넣기 표현을 해독할 때 결과마다 건다(ADR-0296).
     *
     * 다른 앱이 extras 키와 평문을 맞춰 심은 표현도 해독 · 평문 대조를 통과하고, 결과 유효 판정 키는 공개 값으로 맞출 수 있다. 그래서
     * 렌더러로 바로 가는 값 중 앱을 멈추거나 그리기를 정의되지 않게 만드는 것을 여기서 거른다:
     *
     * - 그룹 중첩 깊이 ≤ [MAX_GROUP_DEPTH] — 렌더러의 재귀(그룹 → 항목 → 그룹). 검사 자신도 상한을 넘는 순간 더 내려가지 않는다
     * - 변환 행렬 계수(sx · ky · kx · sy)와 선 이음 한계(miter)가 유한 — 행렬 · 선 Paint 에 NaN · 무한대가 들어가지 않게
     * - 글자 크기 > 0, 선 굵기 ≥ 0, 점선 간격 각각 ≥ 0 — 글자 크기 · 선 굵기 · 점선 효과로 바로 가는 값
     *
     * 글리프 배열 길이 일치는 [FormulaItem.Glyphs] 의 init 이 이미 강제한다. advance · ascent · descent 의 부호는 보지 않는다 —
     * ascent · descent 는 잉크 경계라 잉크가 baseline 한쪽에만 있는 정상 수식(빼기 기호 · 프라임 등)에서 음수일 수 있고, 렌더러가
     * 이 값으로 Paint · 행렬을 만들지 않는다.
     */
    fun isWellFormed(): Boolean = itemsWellFormed(items, depth = 0)

    /**
     * [items] 가 놓인 그룹 깊이가 [depth] 일 때 모두 형상이 맞는가. 그룹 안 항목은 [depth] + 1 에 놓인다.
     */
    private fun itemsWellFormed(items: List<FormulaItem>, depth: Int): Boolean = items.all { item ->
        when (item) {
            is FormulaItem.Glyphs -> item.size > 0
            is FormulaItem.Shape -> item.stroke?.let(::strokeWellFormed) ?: true
            is FormulaItem.Group ->
                depth + 1 <= MAX_GROUP_DEPTH && transformWellFormed(item.transform) && itemsWellFormed(item.items, depth + 1)
        }
    }

    private fun strokeWellFormed(stroke: FormulaStroke): Boolean =
        stroke.thickness >= 0 && stroke.miterLimit.isFinite() && stroke.dash.all { it >= 0 }

    private fun transformWellFormed(transform: FormulaTransform): Boolean =
        transform.sx.isFinite() && transform.ky.isFinite() && transform.kx.isFinite() && transform.sy.isFinite()

    companion object {
        /**
         * 그룹 중첩 깊이의 상한 — 렌더러가 그룹을 재귀로 그리므로 스택을 지키는 기술 가드다(ADR-0296).
         *
         * 값은 실제 엔진 출력의 깊이를 잰 값(`FormulaLayoutChecksEngineCorpusTest` 의 코퍼스 최대 깊이)의 넉넉한 배수다 — 정상 수식을
         * 거르지 않는다. 크기 정책이 아니다.
         */
        const val MAX_GROUP_DEPTH: Int = 64
    }
}

/** 조판 결과의 그리기 항목. */
@Serializable
sealed interface FormulaItem {

    /**
     * 같은 폰트 · 크기 · 칠의 글리프 묶음. 세 목록은 길이가 같고, i 번째 글리프의 원점은 (`xs[i]`, `ys[i]`)다.
     *
     * @property size 글자 크기
     * @property glyphIds 폰트 안 글리프 ID
     */
    @Serializable
    @SerialName("glyphs")
    data class Glyphs(
        val font: FormulaFont,
        val size: Long,
        val glyphIds: List<Int>,
        val xs: List<Long>,
        val ys: List<Long>,
        val paint: FormulaPaint,
    ) : FormulaItem {
        init {
            require(glyphIds.size == xs.size && xs.size == ys.size) {
                "glyph lists differ in length: ids ${glyphIds.size}, xs ${xs.size}, ys ${ys.size}"
            }
        }
    }

    /**
     * 도형 — 선 · 사각형 · 곡선. [geometry] 의 점은 도형 원점 ([x], [y]) 기준이다.
     *
     * @property fill 채움 칠. null 이면 채우지 않는다
     * @property stroke 선. null 이면 선을 긋지 않는다
     */
    @Serializable
    @SerialName("shape")
    data class Shape(
        val x: Long,
        val y: Long,
        val geometry: FormulaGeometry,
        val fill: FormulaPaint?,
        val fillRule: FormulaFillRule,
        val stroke: FormulaStroke?,
    ) : FormulaItem

    /**
     * 변환 · clip 이 걸린 그룹. 자식은 그룹 좌표계 기준이고, [transform] 이 그 좌표를 부모 좌표로 옮긴다(그룹 위치 포함).
     *
     * @property clip 그룹 좌표계의 clip 경계. null 이면 자르지 않는다
     */
    @Serializable
    @SerialName("group")
    data class Group(
        val transform: FormulaTransform,
        val clip: FormulaGeometry.Curve?,
        val items: List<FormulaItem>,
    ) : FormulaItem
}

/** 글리프의 폰트 — 수식 엔진에 등록한 폰트. 자산 파일과의 대응은 `core/formula` 한 곳이 갖는다. */
@Serializable
enum class FormulaFont {
    /** 수식 폰트. */
    MATH,

    /** 수식 안 한글 · 문자열 텍스트용 본문 폰트. */
    TEXT,
}

/** 칠. */
@Serializable
sealed interface FormulaPaint {

    /** 소스가 색을 정하지 않았다 — 렌더 시점의 글자 색으로 그린다(ADR-0284). */
    @Serializable
    @SerialName("run")
    data object RunColor : FormulaPaint

    /** 소스가 정한 단색(ARGB). */
    @Serializable
    @SerialName("solid")
    data class Solid(val argb: Int) : FormulaPaint
}

/** 도형 · clip 경계의 모양. 점은 도형 원점(또는 그룹 좌표계) 기준이다. */
@Serializable
sealed interface FormulaGeometry {

    /** 원점에서 ([dx], [dy]) 까지의 선분. */
    @Serializable
    @SerialName("line")
    data class Line(val dx: Long, val dy: Long) : FormulaGeometry

    /** 원점이 왼쪽 위인 사각형. */
    @Serializable
    @SerialName("rect")
    data class Rect(val width: Long, val height: Long) : FormulaGeometry

    /** 경로. */
    @Serializable
    @SerialName("curve")
    data class Curve(val commands: List<FormulaCurveCommand>) : FormulaGeometry
}

/** 경로 명령. */
@Serializable
sealed interface FormulaCurveCommand {
    @Serializable
    @SerialName("moveTo")
    data class MoveTo(val x: Long, val y: Long) : FormulaCurveCommand

    @Serializable
    @SerialName("lineTo")
    data class LineTo(val x: Long, val y: Long) : FormulaCurveCommand

    @Serializable
    @SerialName("cubicTo")
    data class CubicTo(
        val x1: Long, val y1: Long,
        val x2: Long, val y2: Long,
        val x3: Long, val y3: Long,
    ) : FormulaCurveCommand

    @Serializable
    @SerialName("close")
    data object Close : FormulaCurveCommand
}

/** 채움 규칙. */
@Serializable
enum class FormulaFillRule { NON_ZERO, EVEN_ODD }

/**
 * 선 — 끝 · 연결 모양은 도형 선과 같은 어휘다.
 *
 * @property dash 점선 패턴(그리기 · 띄우기 길이 반복). 비어 있으면 실선
 */
@Serializable
data class FormulaStroke(
    val paint: FormulaPaint,
    val thickness: Long,
    val cap: LineCap,
    val join: LineJoin,
    val miterLimit: Double,
    val dash: List<Long>,
    val dashPhase: Long,
)

/**
 * 2 차원 아핀 변환 — 자식 좌표 (x, y) 를 부모 좌표 (sx·x + kx·y + tx, ky·x + sy·y + ty) 로 옮긴다.
 */
@Serializable
data class FormulaTransform(
    val sx: Double,
    val ky: Double,
    val kx: Double,
    val sy: Double,
    val tx: Long,
    val ty: Long,
)

/**
 * 조판 결과를 만든 입력 — 저장된 결과가 지금 소스 · 크기 · 폰트와 맞는지 가르는 키(ADR-0280).
 *
 * @property sourceDigest 소스 UTF-8 바이트의 SHA-256(소문자 16 진)
 * @property fontDigest 엔진에 등록한 폰트 바이트를 등록 순서대로 이은 것의 SHA-256(소문자 16 진)
 * @property engineVersion 조판한 엔진 판 — 기록용이다. 엔진 판이 달라도 저장 결과를 버리지 않는다
 */
@Serializable
data class FormulaLayoutKey(
    val sourceDigest: String,
    val display: FormulaDisplay,
    val fontSizeHalfPoints: Int,
    val fontDigest: String,
    val engineVersion: String,
)
