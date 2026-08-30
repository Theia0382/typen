package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorNode
import androidx.compose.ui.graphics.vector.VectorPath
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * Material Symbols 이식 아이콘([InkHighlighterIcon]/[InkEraserIcon])의 **좌표계 변환**을
 * 결속한다 — 원본은 `viewBox="0 -960 960 960"` 이고 이 프로젝트 아이콘은 `0 0 24 24` 라,
 * 이식은 스케일(24/960)과 y 오프셋(+960, 절대 좌표에만)의 기계적 적용에 성립한다.
 *
 * 이 변환에는 앱 측 단위 가드가 없었고, 유일한 회귀 pin 은 프리뷰 채널 `index.html` 의 바이트
 * pin 이었다 — 사후 봉인이라 이식 도중 실제로 발생했던 결함(첫 `RelativeMoveTo` 에 오프셋
 * 누락 → y 가 960 만큼 밀림)을 사전에 잡지 못한다.
 *
 * # 오라클
 *
 * 변환 산식을 다시 계산하지 않는다(그러면 산식이 틀렸을 때 함께 틀린다). 대신 결과 path 의
 * 절대 좌표 전량을 누적 산출해, **24×24 뷰포트 안에 들어온다**는 독립 불변식과 실측 bbox
 * 리터럴로 대조한다. y 오프셋 누락(전량이 음수 구간으로 밀림)·오프셋 이중 적용·스케일 오기는
 * 모두 이 한 조건에서 즉시 RED 다.
 */
class MaterialSymbolsIconsTest {

    @Test
    fun `형광펜 아이콘의 절대 좌표 전량이 24x24 뷰포트 안에 있다`() {
        assertViewportBounds(
            icon = InkHighlighterIcon,
            name = "InkHighlighterIcon",
            expectedBounds = Bounds(minX = 1.500f, maxX = 22.000f, minY = 3.000f, maxY = 21.000f)
        )
    }

    @Test
    fun `지우개 아이콘의 절대 좌표 전량이 24x24 뷰포트 안에 있다`() {
        assertViewportBounds(
            icon = InkEraserIcon,
            name = "InkEraserIcon",
            expectedBounds = Bounds(minX = 2.038f, maxX = 22.000f, minY = 3.000f, maxY = 20.000f)
        )
    }

    /**
     * 원본 `ink_highlighter` path 는 상대 moveto(`m`)로 시작한다 — SVG 명세는 이 첫 명령을
     * 절대 좌표쌍으로 정의하지만 Compose `PathParser` 는 [PathNode.RelativeMoveTo] 로 만든다.
     * 이식이 이 특례를 [PathNode.MoveTo] 로 정규화하지 않으면 y 오프셋이 누락돼 도형 전체가
     * 960 단위(=24 뷰포트 전체)만큼 밀린다 — 그 정규화가 실제로 살아있는지 노드 타입으로 직접
     * 단언한다(위 뷰포트 단언과 독립된 축).
     */
    @Test
    fun `첫 상대 moveto 는 절대 MoveTo 로 정규화된다`() {
        assertThat(InkHighlighterIcon.pathNodes().first()).isInstanceOf(PathNode.MoveTo::class.java)
        assertThat(InkEraserIcon.pathNodes().first()).isInstanceOf(PathNode.MoveTo::class.java)
    }

    @Test
    fun `이식 아이콘의 뷰포트 선언이 24x24 다`() {
        listOf(InkHighlighterIcon, InkEraserIcon).forEach { icon ->
            assertThat(icon.viewportWidth).isEqualTo(24f)
            assertThat(icon.viewportHeight).isEqualTo(24f)
        }
    }

    private data class Bounds(val minX: Float, val maxX: Float, val minY: Float, val maxY: Float)

    private fun assertViewportBounds(icon: ImageVector, name: String, expectedBounds: Bounds) {
        val points = icon.absoluteCoordinates()
        assertWithMessage("$name 의 좌표 누적이 비었다 — path 순회가 무음 실패했다")
            .that(points).isNotEmpty()

        val outside = points.filter { (x, y) -> x < 0f || x > 24f || y < 0f || y > 24f }
        assertWithMessage(
            "$name 의 좌표 ${outside.size}개가 24×24 뷰포트 밖이다(${outside.take(5)}) — " +
                "y 오프셋 누락·이중 적용·스케일 오기"
        ).that(outside).isEmpty()

        // 뷰포트 수납만으로는 통과하는 오기(예: 스케일 절반)까지 잡도록 실측 bbox 를 함께 pin 한다.
        assertWithMessage("$name minX").that(points.minOf { it.first })
            .isWithin(TOLERANCE).of(expectedBounds.minX)
        assertWithMessage("$name maxX").that(points.maxOf { it.first })
            .isWithin(TOLERANCE).of(expectedBounds.maxX)
        assertWithMessage("$name minY").that(points.minOf { it.second })
            .isWithin(TOLERANCE).of(expectedBounds.minY)
        assertWithMessage("$name maxY").that(points.maxOf { it.second })
            .isWithin(TOLERANCE).of(expectedBounds.maxY)
    }

    /** [ImageVector] 트리를 문서 순서로 순회해 path 노드 전량을 모은다. */
    private fun ImageVector.pathNodes(): List<PathNode> {
        val collected = mutableListOf<PathNode>()
        fun walk(node: VectorNode) {
            when (node) {
                is VectorPath -> collected += node.pathData
                is VectorGroup -> node.forEach { walk(it) }
            }
        }
        walk(root)
        return collected
    }

    /**
     * path 노드를 순회하며 **절대 좌표**를 누적한다 — 상대 명령은 현재점에 누적하고, 제어점도
     * 함께 기록한다. 이 두 아이콘에 등장하지 않는 노드 타입은 fail-loud 로 남긴다(누적 규칙을
     * 추가하지 않은 채 조용히 건너뛰면 그 좌표가 검사 우주 밖으로 샌다).
     */
    private fun ImageVector.absoluteCoordinates(): List<Pair<Float, Float>> {
        val points = mutableListOf<Pair<Float, Float>>()
        var x = 0f
        var y = 0f
        var subpathX = 0f
        var subpathY = 0f
        pathNodes().forEach { node ->
            when (node) {
                is PathNode.MoveTo -> {
                    x = node.x; y = node.y; subpathX = x; subpathY = y; points += x to y
                }
                is PathNode.RelativeMoveTo -> {
                    x += node.dx; y += node.dy; subpathX = x; subpathY = y; points += x to y
                }
                is PathNode.LineTo -> { x = node.x; y = node.y; points += x to y }
                is PathNode.RelativeLineTo -> { x += node.dx; y += node.dy; points += x to y }
                is PathNode.HorizontalTo -> { x = node.x; points += x to y }
                is PathNode.RelativeHorizontalTo -> { x += node.dx; points += x to y }
                is PathNode.VerticalTo -> { y = node.y; points += x to y }
                is PathNode.RelativeVerticalTo -> { y += node.dy; points += x to y }
                is PathNode.QuadTo -> {
                    points += node.x1 to node.y1
                    x = node.x2; y = node.y2; points += x to y
                }
                is PathNode.RelativeQuadTo -> {
                    points += (x + node.dx1) to (y + node.dy1)
                    x += node.dx2; y += node.dy2; points += x to y
                }
                is PathNode.ReflectiveQuadTo -> { x = node.x; y = node.y; points += x to y }
                is PathNode.RelativeReflectiveQuadTo -> {
                    x += node.dx; y += node.dy; points += x to y
                }
                PathNode.Close -> { x = subpathX; y = subpathY }
                else -> error("좌표 누적 규칙이 없는 PathNode 타입: $node")
            }
        }
        return points
    }

    private companion object {
        /** 실측 bbox 대조 허용오차 — 부동소수 누적 오차만 흡수한다(실측 편차 ≤ 1e-6). */
        private const val TOLERANCE = 0.01f
    }
}
