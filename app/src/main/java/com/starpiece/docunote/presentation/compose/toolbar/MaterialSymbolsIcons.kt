package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Google Material Symbols 의 `ink_highlighter`(형광펜)·`ink_eraser`(지우개) fill 변형과 `lasso_select`(올가미)
 * 기본(Outlined) 변형을 이 프로젝트의 [ImageVector] 로 포팅한 상수 — DrawTab 도구 세그먼트 아이콘 전용이다. 세
 * 아이콘 모두 이 프로젝트가 앱 내에 자산 파일로 번들하지 않고, 원본 SVG `path` `d` 문자열을
 * 이 소스 파일에 상수로 옮겨 [ImageVector] 를 직접 빌드한다.
 *
 * 라이선스: Material Symbols 는 Apache License 2.0 — 고지 정본은 앱 자산
 * `app/src/main/assets/LICENSE.txt` 의 PART 2. 출처: https://fonts.google.com/icons (검색어
 * `ink_highlighter`, `ink_eraser`, `lasso_select`).
 *
 * # 좌표계 변환
 *
 * 원본 SVG 는 `viewBox="0 -960 960 960"` 다 — 원점이 (0,-960) 인 960×960 캔버스라는 뜻이다.
 * 이 프로젝트의 다른 모든 아이콘(material-icons-extended, `Icons.Filled.*`)은 `viewBox="0 0
 * 24 24"` 이다. 좌표계 차이는 그룹 변환([ImageVector.Builder.addGroup] 의 `translationY`)으로
 * 흡수하지 않고 경로 노드 수준에서 흡수한다 — 원본 path 를 파싱한 [PathNode] 값 각각에 스케일(24/960)과
 * y 오프셋(+960, **절대** 좌표에만 — 상대 좌표 delta 는 오프셋이 차감돼 사라지므로 스케일만
 * 적용)을 기계적으로 적용해 24×24 뷰포트의 절대 좌표로 사전 변환한다([toMaterialIconSpace]).
 * path 의 기하학적 형태(제어점 relationship)는 원본과 동일하고, 좌표계만 바뀐다 — 임의
 * 재해석이 아니다.
 */

private const val InkSymbolScale = 24f / 960f
private const val InkSymbolYOffset = 960f

/** `ink_highlighter` fill, 원본(960 뷰포트) path — DrawTab.kt 펜 타입 "형광펜" 세그먼트. */
private const val InkHighlighterPathData960 =
    "m384-560 216 216-200 200q-24 24-56 24t-56-24l-2-2-26 26H60l126-126-2-2q-24-24-24-56t24-56l200-200Zm57-57 199-199q24-24 56-24t56 24l104 104q24 24 24 56t-24 56L657-401 441-617Z"

/** `ink_eraser` fill, 원본(960 뷰포트) path — DrawTab.kt 펜 타입 "지우개" 세그먼트. */
private const val InkEraserPathData960 =
    "M690-240h190v80H610l80-80Zm-500 80-85-85q-23-23-23.5-57t22.5-58l440-456q23-24 56.5-24t56.5 23l199 199q23 23 23 57t-23 57L520-160H190Z"

/** `lasso_select` 기본(Outlined), 원본(960 뷰포트) path — DrawTab.kt 도구 "올가미" 세그먼트. */
private const val LassoSelectPathData960 =
    "m161-516-80-8q6-46 20.5-89.5T141-696l68 42q-20 31-31.5 66T161-516Zm36 316q-33-32-57-70.5T101-352l76-26q12 35 31 65.5t45 56.5l-56 56Zm110-552-42-68q39-25 82.5-39.5T437-880l8 80q-37 5-72 16.5T307-752ZM479-82q-35 0-69.5-5.5T343-106l26-76q27 9 54 14.5t56 5.5v80Zm226-626q-26-26-56.5-45T583-784l26-76q43 15 81.5 39t70.5 57l-56 56Zm86 594L679-226v104h-80v-240h240v80H735l112 112-56 56Zm8-368q0-29-5.5-56T779-592l76-26q13 32 18.5 66.5T879-482h-80Z"

/**
 * 형광펜 도구 아이콘 — Material Symbols `ink_highlighter`(Fill) 이식
 * ([InkHighlighterPathData960]). DRAW 탭 펜 타입 "형광펜" 세그먼트가 소비한다.
 */
internal val InkHighlighterIcon: ImageVector by lazy {
    buildInkSymbolIcon(name = "InkHighlighter", pathData960 = InkHighlighterPathData960)
}

/**
 * 지우개 도구 아이콘 — Material Symbols `ink_eraser`(Fill) 이식 ([InkEraserPathData960]).
 * DRAW 탭 펜 타입 "지우개" 세그먼트가 소비한다.
 */
internal val InkEraserIcon: ImageVector by lazy {
    buildInkSymbolIcon(name = "InkEraser", pathData960 = InkEraserPathData960)
}

/**
 * 올가미 도구 아이콘 — Material Symbols `lasso_select`(Outlined) 이식 ([LassoSelectPathData960]). DRAW 탭 도구
 * "올가미" 세그먼트가 소비한다. 첫 명령이 상대 moveto(`m`)라 [buildInkSymbolIcon] 의 첫 moveto 정규화를 탄다.
 */
internal val LassoSelectIcon: ImageVector by lazy {
    buildInkSymbolIcon(name = "LassoSelect", pathData960 = LassoSelectPathData960)
}

private fun buildInkSymbolIcon(name: String, pathData960: String): ImageVector {
    val parsedNodes = PathParser().parsePathString(pathData960).toNodes()
    // SVG 명세: 경로의 첫 명령이 상대 moveto(m) 면 절대 좌표쌍으로 취급한다("If a relative
    // moveto (m) appears as the first element of the path, then it is treated as a pair of
    // absolute coordinates"). Compose PathParser 는 이 특례를 적용하지 않고 문자 그대로
    // RelativeMoveTo(암묵적 원점 (0,0) 기준 상대 — 산출 위치는 절대와 수치상 동일하지만 노드
    // 타입이 다르다)를 만든다. 아래 [toMaterialIconSpace] 의 "상대 좌표는 오프셋 없이 스케일만"
    // 규칙은 이미 변환된 두 실좌표 사이 델타에만 성립하고, 암묵적 원점을 참조하는 첫 좌표에는
    // 성립하지 않는다(그 원점은 원본 960 좌표계의 절대 원점이지, 변환된 24 좌표계의 원점이
    // 아니다 — 오프셋을 누락하면 y 가 960 만큼 밀린 채 렌더된다, 실측 재현). 명세가 이미 이
    // 노드를 절대로 정의하므로, 동일 (dx, dy) 값을 그대로 쓴 [PathNode.MoveTo] 로 바꿔치기하는
    // 것은 임의 재해석이 아니라 표기 정규화다 — `ink_eraser` 처럼 첫 명령이 이미 대문자 `M`
    // 인 경로는 애초에 해당하지 않는다.
    val nodes960 = parsedNodes.mapIndexed { index, node ->
        if (index == 0 && node is PathNode.RelativeMoveTo) {
            PathNode.MoveTo(node.dx, node.dy)
        } else {
            node
        }
    }
    val nodes24 = nodes960.map { it.toMaterialIconSpace() }
    return ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        addPath(pathData = nodes24, fill = SolidColor(Color.Black))
    }.build()
}

/**
 * [InkSymbolScale]·[InkSymbolYOffset] 를 이 노드의 절대/상대 좌표 성분 전부에 기계적으로
 * 적용한다 — 절대 좌표(무접두 대문자 명령)는 `(v + 960) × scale`, 상대 좌표(소문자 명령의
 * `d` 접두 필드)는 `v × scale`(오프셋 없음). [PathNode] sealed 계층을 전건 분기해 새 하위
 * 타입이 생기면 컴파일 실패로 드러나게 한다.
 */
private fun PathNode.toMaterialIconSpace(): PathNode {
    fun ax(v: Float) = v * InkSymbolScale
    fun ay(v: Float) = (v + InkSymbolYOffset) * InkSymbolScale
    fun rx(v: Float) = v * InkSymbolScale
    fun ry(v: Float) = v * InkSymbolScale
    return when (this) {
        PathNode.Close -> PathNode.Close
        is PathNode.MoveTo -> PathNode.MoveTo(ax(x), ay(y))
        is PathNode.RelativeMoveTo -> PathNode.RelativeMoveTo(rx(dx), ry(dy))
        is PathNode.LineTo -> PathNode.LineTo(ax(x), ay(y))
        is PathNode.RelativeLineTo -> PathNode.RelativeLineTo(rx(dx), ry(dy))
        is PathNode.HorizontalTo -> PathNode.HorizontalTo(ax(x))
        is PathNode.RelativeHorizontalTo -> PathNode.RelativeHorizontalTo(rx(dx))
        is PathNode.VerticalTo -> PathNode.VerticalTo(ay(y))
        is PathNode.RelativeVerticalTo -> PathNode.RelativeVerticalTo(ry(dy))
        is PathNode.CurveTo -> PathNode.CurveTo(ax(x1), ay(y1), ax(x2), ay(y2), ax(x3), ay(y3))
        is PathNode.RelativeCurveTo ->
            PathNode.RelativeCurveTo(rx(dx1), ry(dy1), rx(dx2), ry(dy2), rx(dx3), ry(dy3))
        is PathNode.ReflectiveCurveTo -> PathNode.ReflectiveCurveTo(ax(x1), ay(y1), ax(x2), ay(y2))
        is PathNode.RelativeReflectiveCurveTo ->
            PathNode.RelativeReflectiveCurveTo(rx(dx1), ry(dy1), rx(dx2), ry(dy2))
        is PathNode.QuadTo -> PathNode.QuadTo(ax(x1), ay(y1), ax(x2), ay(y2))
        is PathNode.RelativeQuadTo -> PathNode.RelativeQuadTo(rx(dx1), ry(dy1), rx(dx2), ry(dy2))
        is PathNode.ReflectiveQuadTo -> PathNode.ReflectiveQuadTo(ax(x), ay(y))
        is PathNode.RelativeReflectiveQuadTo -> PathNode.RelativeReflectiveQuadTo(rx(dx), ry(dy))
        is PathNode.ArcTo -> PathNode.ArcTo(
            rx(horizontalEllipseRadius), ry(verticalEllipseRadius), theta,
            isMoreThanHalf, isPositiveArc, ax(arcStartX), ay(arcStartY)
        )
        is PathNode.RelativeArcTo -> PathNode.RelativeArcTo(
            rx(horizontalEllipseRadius), ry(verticalEllipseRadius), theta,
            isMoreThanHalf, isPositiveArc, rx(arcStartDx), ry(arcStartDy)
        )
    }
}
