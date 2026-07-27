package com.starpiece.docunote.presentation.compose.preview

import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.addPathNodes
import kotlin.math.abs

/**
 * SVG `d` 문자열의 정규화 동치 판정 primitive — [DesignPreviewIconVectorSerializer] 의 emit
 * 산출과 javap 로 손전사한 리터럴처럼, 표기(절대/상대, `H`/`V`/`S`/`T` shorthand 사용 여부)가
 * 달라도 같은 도형을 그리면 동치로 판정하기 위해 양쪽을 절대좌표 명령열로 정규화한 뒤 비교한다.
 *
 * 파싱 자체는 이 앱이 새로 작성하지 않는다 — Compose 프레임워크의
 * `androidx.compose.ui.graphics.vector.addPathNodes`(Android vector drawable 과 동일한 SVG
 * path 문법 파서, 직렬화기가 소비하는 것과 별개의 독립 구현)를 그대로 통과시켜 얻은
 * [PathNode] 열을 이 파일이 절대좌표 명령([NormalizedPathCommand])으로 접는다 — 직렬화기
 * 자신의 인코딩 규칙을 재유도(replica)해 자기 자신과 대조하는 형태가 아니다.
 *
 * 이 함수는 spike 실행 **전에** 커밋되고, 판정 실패 시에도 이 정규화 규칙 자체는 완화하지
 * 않는다(불일치는 폴백 B 채택으로만 처리한다) — tunable oracle 을 봉쇄한다.
 */
internal data class NormalizedPathCommand(val type: Char, val values: List<Double>)

/** [d] 를 절대좌표 명령열로 정규화한다 — `H`/`V` 는 `L` 로, `S`/`T` 는 반사 제어점 계산 후 `C`/`Q` 로 접는다. */
internal fun normalizeSvgPathData(d: String): List<NormalizedPathCommand> = canonicalize(addPathNodes(d))

/**
 * 두 SVG `d` 문자열이 정규화 후 동일 명령 타입 열 + 허용오차 [epsilon] 이내 좌표 수치를
 * 갖는지 판정한다.
 */
internal fun svgPathDataEquivalent(a: String, b: String, epsilon: Double = 1e-4): Boolean {
    val normalizedA = normalizeSvgPathData(a)
    val normalizedB = normalizeSvgPathData(b)
    if (normalizedA.size != normalizedB.size) return false
    return normalizedA.indices.all { i ->
        val ca = normalizedA[i]
        val cb = normalizedB[i]
        ca.type == cb.type &&
            ca.values.size == cb.values.size &&
            ca.values.indices.all { j -> abs(ca.values[j] - cb.values[j]) <= epsilon }
    }
}

private enum class ControlKind { NONE, CURVE, QUAD }

private fun canonicalize(nodes: List<PathNode>): List<NormalizedPathCommand> {
    val out = mutableListOf<NormalizedPathCommand>()
    var curX = 0.0
    var curY = 0.0
    var startX = 0.0
    var startY = 0.0
    var lastControlX = 0.0
    var lastControlY = 0.0
    var lastControlKind = ControlKind.NONE

    fun moveTo(x: Double, y: Double) {
        out += NormalizedPathCommand('M', listOf(x, y))
        curX = x
        curY = y
        startX = x
        startY = y
        lastControlKind = ControlKind.NONE
    }
    fun lineTo(x: Double, y: Double) {
        out += NormalizedPathCommand('L', listOf(x, y))
        curX = x
        curY = y
        lastControlKind = ControlKind.NONE
    }
    fun curveTo(x1: Double, y1: Double, x2: Double, y2: Double, x3: Double, y3: Double) {
        out += NormalizedPathCommand('C', listOf(x1, y1, x2, y2, x3, y3))
        curX = x3
        curY = y3
        lastControlX = x2
        lastControlY = y2
        lastControlKind = ControlKind.CURVE
    }
    fun quadTo(x1: Double, y1: Double, x2: Double, y2: Double) {
        out += NormalizedPathCommand('Q', listOf(x1, y1, x2, y2))
        curX = x2
        curY = y2
        lastControlX = x1
        lastControlY = y1
        lastControlKind = ControlKind.QUAD
    }
    fun arcTo(rx: Double, ry: Double, theta: Double, large: Boolean, sweep: Boolean, x: Double, y: Double) {
        out += NormalizedPathCommand(
            'A',
            listOf(rx, ry, theta, if (large) 1.0 else 0.0, if (sweep) 1.0 else 0.0, x, y),
        )
        curX = x
        curY = y
        lastControlKind = ControlKind.NONE
    }
    fun closePath() {
        out += NormalizedPathCommand('Z', emptyList())
        curX = startX
        curY = startY
        lastControlKind = ControlKind.NONE
    }
    fun reflected(kind: ControlKind): Pair<Double, Double> =
        if (lastControlKind == kind) (2 * curX - lastControlX) to (2 * curY - lastControlY) else curX to curY

    for (node in nodes) {
        when (node) {
            is PathNode.MoveTo -> moveTo(node.x.toDouble(), node.y.toDouble())
            is PathNode.RelativeMoveTo -> moveTo(curX + node.dx, curY + node.dy)
            is PathNode.LineTo -> lineTo(node.x.toDouble(), node.y.toDouble())
            is PathNode.RelativeLineTo -> lineTo(curX + node.dx, curY + node.dy)
            is PathNode.HorizontalTo -> lineTo(node.x.toDouble(), curY)
            is PathNode.RelativeHorizontalTo -> lineTo(curX + node.dx, curY)
            is PathNode.VerticalTo -> lineTo(curX, node.y.toDouble())
            is PathNode.RelativeVerticalTo -> lineTo(curX, curY + node.dy)
            is PathNode.CurveTo -> curveTo(
                node.x1.toDouble(), node.y1.toDouble(),
                node.x2.toDouble(), node.y2.toDouble(),
                node.x3.toDouble(), node.y3.toDouble(),
            )
            is PathNode.RelativeCurveTo -> curveTo(
                curX + node.dx1, curY + node.dy1,
                curX + node.dx2, curY + node.dy2,
                curX + node.dx3, curY + node.dy3,
            )
            is PathNode.ReflectiveCurveTo -> {
                val (c1x, c1y) = reflected(ControlKind.CURVE)
                curveTo(c1x, c1y, node.x1.toDouble(), node.y1.toDouble(), node.x2.toDouble(), node.y2.toDouble())
            }
            is PathNode.RelativeReflectiveCurveTo -> {
                val (c1x, c1y) = reflected(ControlKind.CURVE)
                curveTo(c1x, c1y, curX + node.dx1, curY + node.dy1, curX + node.dx2, curY + node.dy2)
            }
            is PathNode.QuadTo -> quadTo(node.x1.toDouble(), node.y1.toDouble(), node.x2.toDouble(), node.y2.toDouble())
            is PathNode.RelativeQuadTo -> quadTo(curX + node.dx1, curY + node.dy1, curX + node.dx2, curY + node.dy2)
            is PathNode.ReflectiveQuadTo -> {
                val (c1x, c1y) = reflected(ControlKind.QUAD)
                quadTo(c1x, c1y, node.x.toDouble(), node.y.toDouble())
            }
            is PathNode.RelativeReflectiveQuadTo -> {
                val (c1x, c1y) = reflected(ControlKind.QUAD)
                quadTo(c1x, c1y, curX + node.dx, curY + node.dy)
            }
            is PathNode.ArcTo -> arcTo(
                node.horizontalEllipseRadius.toDouble(), node.verticalEllipseRadius.toDouble(),
                node.theta.toDouble(), node.isMoreThanHalf, node.isPositiveArc,
                node.arcStartX.toDouble(), node.arcStartY.toDouble(),
            )
            is PathNode.RelativeArcTo -> arcTo(
                node.horizontalEllipseRadius.toDouble(), node.verticalEllipseRadius.toDouble(),
                node.theta.toDouble(), node.isMoreThanHalf, node.isPositiveArc,
                curX + node.arcStartDx, curY + node.arcStartDy,
            )
            PathNode.Close -> closePath()
        }
    }
    return out
}
