package com.starpiece.docunote.presentation.compose.preview

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorNode
import androidx.compose.ui.graphics.vector.VectorPath

/**
 * `DesignPreviewChromeMockupGenerator` 의 `ICON_D_*` 상수 전수는 이 파일의
 * [ImageVector.serializeToSvgPathData] 런타임 산출을 그 자리에서 소비한다 — 생성기 소스에
 * SVG path d 문자열 리터럴을 두지 않는다(개수는 여기 적지 않는다 — 전수 pin 은
 * `DesignPreviewIconProvenanceGateTest` 의 `EXPECTED_ICON_CONSTANT_COUNT` 가 소유한다).
 * 직렬화기 자체의 정확성(대응 SVG 명령 사상)은 [DesignPreviewIconVectorSerializerTest] 가
 * javap 바이트코드 실측 리터럴 대조로 검증한다 — 대조할 실 아이콘 리터럴이 없는 3종
 * (RelativeMoveTo·RelativeQuadTo·RelativeReflectiveQuadTo)만 SVG 명세 grammar 손전사 대조다.
 *
 * [ImageVector.serializeToSvgPathData] 가 지원 범위를 벗어난 노드·속성(그룹 변환·clip, stroke,
 * 부분 투명·trim)을 만났을 때 던진다 — 무음 근사 대신 즉시 실패해, currentColor 단색 단일
 * fill 미러라는 전제가 깨지는 지점을 은폐하지 않는다. [PathNode]/[VectorNode] 자체의 미사상
 * 구체 타입은 두 `when` 이 각 sealed 계층을 전건 분기하므로 새 하위 타입 도입 시 이 예외가
 * 아니라 컴파일 실패로 드러난다(런타임 fail-loud 보다 이른 시점의 동일 원칙 집행).
 */
internal class UnsupportedVectorFeatureException(message: String) : IllegalStateException(message)

/**
 * Compose [ImageVector] 트리(`root`부터 [VectorGroup]/[VectorPath] 재귀)를 문서 순서로 순회해
 * SVG `<path>` `d` 속성 문자열로 직렬화한다 — 여러 [VectorPath] 가 존재하면 각각의 `d` 를
 * 문서 순서로 그대로 이어 붙인다(별도 구분자 없음, 각 subpath 는 자신의 `M`/`Z` 로 스스로
 * 닫힌다).
 *
 * 그룹 변환(rotation/pivot/scale/translation)이 기본값이 아니거나 clip 을 보유하면, 또는
 * path 가 stroke 를 보유하거나 fillAlpha/trim 이 기본값이 아니면 [UnsupportedVectorFeatureException]
 * 을 던진다 — 이 앱이 미러하는 아이콘은 currentColor 로 칠해지는 단색 단일 fill 도형뿐이며,
 * 이 지원 범위를 벗어난 아이콘을 무음으로 근사하지 않는다.
 */
internal fun ImageVector.serializeToSvgPathData(): String {
    val sb = StringBuilder()
    appendNode(root, sb)
    return sb.toString()
}

/**
 * [ImageVector] 트리에 등장하는 [PathNode] 구체 타입 전수를 수집한다 — 새 아이콘을 이 미러
 * 우주에 추가할 때, 그 아이콘이 요구하는 노드 타입이 javap 리터럴 대조로 이미 검증된 타입
 * 집합에 포함되는지 판별하는 데 쓰인다(등장 자체는 직렬화기가 throw 로 막지 않지만, 그
 * 타입의 상대/절대 판·플래그 순서 등 **사상**이 검증되지 않았을 수 있다는 별개의 위험을
 * 이 함수가 노출한다).
 */
internal fun ImageVector.collectPathNodeTypes(): Set<Class<out PathNode>> {
    val types = mutableSetOf<Class<out PathNode>>()
    collectTypes(root, types)
    return types
}

private fun collectTypes(node: VectorNode, out: MutableSet<Class<out PathNode>>) {
    when (node) {
        is VectorGroup -> for (child in node) collectTypes(child, out)
        is VectorPath -> node.pathData.forEach { out.add(it.javaClass) }
    }
}

private fun appendNode(node: VectorNode, sb: StringBuilder) {
    when (node) {
        is VectorGroup -> {
            requireDefaultGroup(node)
            for (child in node) appendNode(child, sb)
        }
        is VectorPath -> {
            requireDefaultPath(node)
            node.pathData.forEach { sb.append(svgCommand(it)) }
        }
    }
}

private fun requireDefaultGroup(group: VectorGroup) {
    val hasTransform = group.rotation != 0f || group.pivotX != 0f || group.pivotY != 0f ||
        group.scaleX != 1f || group.scaleY != 1f ||
        group.translationX != 0f || group.translationY != 0f
    if (hasTransform || group.clipPathData.isNotEmpty()) {
        throw UnsupportedVectorFeatureException(
            "그룹 변환·clip 이 기본값이 아님(name='${group.name}') — currentColor 단색 단일 fill 미러 전제 밖",
        )
    }
}

private fun requireDefaultPath(path: VectorPath) {
    if (path.fill == null) {
        throw UnsupportedVectorFeatureException(
            "fill 이 없는 path(name='${path.name}') — currentColor 미러 대상이 아님",
        )
    }
    if (path.fillAlpha != 1f) {
        throw UnsupportedVectorFeatureException(
            "fillAlpha(${path.fillAlpha})가 기본값 1 이 아님(name='${path.name}') — 부분 투명 path 미지원",
        )
    }
    if (path.stroke != null) {
        throw UnsupportedVectorFeatureException(
            "stroke 를 보유한 path(name='${path.name}') — stroke 렌더 미지원",
        )
    }
    if (path.trimPathStart != 0f || path.trimPathEnd != 1f || path.trimPathOffset != 0f) {
        throw UnsupportedVectorFeatureException(
            "trimPath 가 기본값이 아님(name='${path.name}') — 부분 경로 렌더 미지원",
        )
    }
}

private fun svgCommand(node: PathNode): String = when (node) {
    is PathNode.MoveTo -> "M${n(node.x)},${n(node.y)}"
    is PathNode.RelativeMoveTo -> "m${n(node.dx)},${n(node.dy)}"
    is PathNode.LineTo -> "L${n(node.x)},${n(node.y)}"
    is PathNode.RelativeLineTo -> "l${n(node.dx)},${n(node.dy)}"
    is PathNode.HorizontalTo -> "H${n(node.x)}"
    is PathNode.RelativeHorizontalTo -> "h${n(node.dx)}"
    is PathNode.VerticalTo -> "V${n(node.y)}"
    is PathNode.RelativeVerticalTo -> "v${n(node.dy)}"
    is PathNode.CurveTo ->
        "C${n(node.x1)},${n(node.y1)} ${n(node.x2)},${n(node.y2)} ${n(node.x3)},${n(node.y3)}"
    is PathNode.RelativeCurveTo ->
        "c${n(node.dx1)},${n(node.dy1)} ${n(node.dx2)},${n(node.dy2)} ${n(node.dx3)},${n(node.dy3)}"
    is PathNode.ReflectiveCurveTo -> "S${n(node.x1)},${n(node.y1)} ${n(node.x2)},${n(node.y2)}"
    is PathNode.RelativeReflectiveCurveTo -> "s${n(node.dx1)},${n(node.dy1)} ${n(node.dx2)},${n(node.dy2)}"
    is PathNode.QuadTo -> "Q${n(node.x1)},${n(node.y1)} ${n(node.x2)},${n(node.y2)}"
    is PathNode.RelativeQuadTo -> "q${n(node.dx1)},${n(node.dy1)} ${n(node.dx2)},${n(node.dy2)}"
    is PathNode.ReflectiveQuadTo -> "T${n(node.x)},${n(node.y)}"
    is PathNode.RelativeReflectiveQuadTo -> "t${n(node.dx)},${n(node.dy)}"
    is PathNode.ArcTo -> "A${n(node.horizontalEllipseRadius)},${n(node.verticalEllipseRadius)} " +
        "${n(node.theta)} ${flag(node.isMoreThanHalf)},${flag(node.isPositiveArc)} " +
        "${n(node.arcStartX)},${n(node.arcStartY)}"
    is PathNode.RelativeArcTo -> "a${n(node.horizontalEllipseRadius)},${n(node.verticalEllipseRadius)} " +
        "${n(node.theta)} ${flag(node.isMoreThanHalf)},${flag(node.isPositiveArc)} " +
        "${n(node.arcStartDx)},${n(node.arcStartDy)}"
    PathNode.Close -> "Z"
}

/** SVG 좌표 리터럴 포맷 — 부동소수 → CSS px 리터럴([formatDecimal])과 동일한 고정 자리 primitive 재사용. */
private fun n(value: Float): String = value.toDouble().formatDecimal(3)

private fun flag(value: Boolean): String = if (value) "1" else "0"
