package com.starpiece.docunote.presentation.compose.preview

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Description
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * [serializeToSvgPathData]/[svgPathDataEquivalent] 의 동작과, 생성기가 실제로 미러하는 19종
 * 아이콘 전체에 대한 그 채택 판정을 검증한다.
 *
 * **D84 spike 판정(GREEN, D84=A)**: `Icons.Outlined.Description`/`Icons.Filled.MoreVert` 를
 * 이 직렬화기로 직렬화한 산출을 각각의 javap 바이트코드 실측 리터럴과 [svgPathDataEquivalent]
 * (정규화 동치, 허용오차 1e-4)로 대조한 결과 **둘 다 성립**한다 — 생성기(`DesignPreviewChromeMockupGenerator`)
 * 의 `ICON_D_*` 상수 19종은 이 직렬화기의 런타임 산출을 그대로 소비하며 path d 문자열 리터럴을
 * 두지 않는다([DesignPreviewIconProvenanceGateTest] 가 리터럴 부재를 기계 확인).
 *
 * 이전에 한 차례 Description 대조가 실패한 적이 있었는데, 원인은 직렬화기가 아니라 **대조
 * 리터럴의 출처 오류**였다 — 그 리터럴은 `DescriptionKt` 바이트코드가 아니라 상류 Material
 * SVG 자산의 `H`/`V` shorthand 표기를 손전사한 것이었고, 실제 바이트코드는 그 지점에서
 * `lineTo`(절대좌표)를 직접 호출한다. 아래 [description javap 리터럴][descriptionJavapLiteral]
 * 은 `DescriptionKt.class` 를 직접 역어셈블해 재확인한 값이다.
 */
class DesignPreviewIconVectorSerializerTest {

    @Test
    fun `그룹·path 기본값만 보유한 실 아이콘은 예외 없이 직렬화된다`() {
        val description = Icons.Outlined.Description.serializeToSvgPathData()
        val moreVert = Icons.Filled.MoreVert.serializeToSvgPathData()

        assertThat(description).isNotEmpty()
        assertThat(moreVert).isNotEmpty()
    }

    @Test
    fun `Description(직선·curveRelative 혼합) 직렬화 산출이 javap 리터럴과 정규화 동치`() {
        // androidx.compose.material.icons.outlined.DescriptionKt `javap -c` 역어셈블 손전사 —
        // moveTo(8,16)+h8+v2+lineTo(8,18)+close, moveTo(8,12)+h8+v2+lineTo(8,14)+close,
        // moveTo(14,2)+lineTo(6,2)+curveToRelative(-1.1,0,-2,0.9,-2,2)+v16+
        // curveToRelative(0,1.1,0.89,2,1.99,2)+lineTo(18,22)+curveToRelative(1.1,0,2,-0.9,2,-2)+
        // lineTo(20,8)+lineToRelative(-6,-6)+close, moveTo(18,20)+lineTo(6,20)+lineTo(6,4)+h7+v5+
        // h5+v11+close. 이전 spike 실패의 대조 리터럴(상류 Material SVG 자산 `H`/`V` shorthand
        // 표기)과 달리 이 값은 바이트코드가 실제로 호출하는 lineTo/lineToRelative 를 그대로 옮긴 것이다.
        val descriptionJavapLiteral =
            "M8,16h8v2L8,18zM8,12h8v2L8,14zM14,2L6,2c-1.1,0,-2,0.9,-2,2v16c0,1.1,0.89,2,1.99,2" +
                "L18,22c1.1,0,2,-0.9,2,-2L20,8l-6,-6zM18,20L6,20L6,4h7v5h5v11z"

        val serialized = Icons.Outlined.Description.serializeToSvgPathData()
        assertThat(svgPathDataEquivalent(serialized, descriptionJavapLiteral)).isTrue()
    }

    @Test
    fun `MoreVert(곡선 계열) 직렬화 산출이 javap 리터럴과 정규화 동치`() {
        // androidx.compose.material.icons.filled.MoreVertKt `javap -c` 역어셈블 손전사 —
        // 3개 원(subpath) 각각 moveTo 절대좌표 + curveToRelative(1항) +
        // reflectiveCurveToRelative(3항) + close.
        val moreVertJavapLiteral =
            "M12,8c1.1,0 2,-0.9 2,-2s-0.9,-2 -2,-2s-2,0.9 -2,2s0.9,2 2,2z" +
                "M12,10c-1.1,0 -2,0.9 -2,2s0.9,2 2,2s2,-0.9 2,-2s-0.9,-2 -2,-2z" +
                "M12,16c-1.1,0 -2,0.9 -2,2s0.9,2 2,2s2,-0.9 2,-2s-0.9,-2 -2,-2z"

        val serialized = Icons.Filled.MoreVert.serializeToSvgPathData()
        assertThat(svgPathDataEquivalent(serialized, moreVertJavapLiteral)).isTrue()
    }

    @Test
    fun `수집된 PathNode 타입은 실제 노드 구성과 정확히 일치한다`() {
        val types = Icons.Filled.MoreVert.collectPathNodeTypes()
        assertThat(types).containsExactly(
            PathNode.MoveTo::class.java,
            PathNode.RelativeCurveTo::class.java,
            PathNode.RelativeReflectiveCurveTo::class.java,
            PathNode.Close::class.java,
        )
    }

    @Test
    fun `생성기가 미러하는 19종 아이콘의 PathNode 타입 전부가 검증된 타입에 포함된다`() {
        // Description/MoreVert(위 두 테스트) 와 Delete/Redo(javap 실측)의 대조로 확인된
        // 타입 집합. Delete 는 HorizontalTo/VerticalTo(절대) 를, Redo 는 CurveTo(절대) 를
        // 추가로 검증한다(둘 다 Description/MoreVert 표본에는 없던 타입). RelativeMoveTo·
        // RelativeQuadTo·RelativeReflectiveQuadTo 는 위 "Quad·RelativeMoveTo" 테스트가 SVG
        // 명세 grammar 직접 대조로 검증한다(대조할 실 아이콘 javap 리터럴이 없어 이 세 타입만
        // 방식이 다르다).
        val validatedTypes = setOf(
            PathNode.MoveTo::class.java,
            PathNode.RelativeMoveTo::class.java,
            PathNode.LineTo::class.java,
            PathNode.RelativeLineTo::class.java,
            PathNode.HorizontalTo::class.java,
            PathNode.RelativeHorizontalTo::class.java,
            PathNode.VerticalTo::class.java,
            PathNode.RelativeVerticalTo::class.java,
            PathNode.CurveTo::class.java,
            PathNode.RelativeCurveTo::class.java,
            PathNode.RelativeReflectiveCurveTo::class.java,
            PathNode.RelativeQuadTo::class.java,
            PathNode.RelativeReflectiveQuadTo::class.java,
            PathNode.Close::class.java,
        )

        val unvalidated = DesignPreviewChromeMockupGenerator.ALL_MIRRORED_ICON_VECTORS
            .flatMap { it.collectPathNodeTypes() }
            .filter { it !in validatedTypes }
            .distinct()

        assertWithMessage(
            "검증되지 않은 PathNode 타입 발견: $unvalidated — 그 타입을 보유한 실 아이콘을 javap " +
                "실측하거나(실 아이콘이 없으면 SVG 명세 grammar 직접 대조로) 이 테스트의 대조 표에 등재해야 한다",
        ).that(unvalidated).isEmpty()
    }

    @Test
    fun `Delete(HorizontalTo·VerticalTo 절대) 직렬화 산출이 javap 리터럴과 정규화 동치`() {
        // androidx.compose.material.icons.filled.DeleteKt `javap -c` 역어셈블 손전사 —
        // moveTo(6,19)+curveToRelative+h8+curveToRelative+verticalLineTo(7,절대)+
        // horizontalLineTo(6,절대)+v12+close, moveTo(19,4)+h-3.5+l-1,-1+h-5+l-1,1+
        // horizontalLineTo(5,절대)+v2+h14+verticalLineTo(4,절대)+close.
        val deleteJavapLiteral =
            "M6,19c0,1.1,0.9,2,2,2h8c1.1,0,2,-0.9,2,-2V7H6v12zM19,4h-3.5l-1,-1h-5l-1,1H5v2h14V4z"

        val serialized = Icons.Filled.Delete.serializeToSvgPathData()
        assertThat(svgPathDataEquivalent(serialized, deleteJavapLiteral)).isTrue()
    }

    @Test
    fun `Redo(CurveTo 절대) 직렬화 산출이 javap 리터럴과 정규화 동치`() {
        // androidx.compose.material.icons.automirrored.filled.RedoKt `javap -c` 역어셈블 손전사 —
        // moveTo(18.4,10.6)+curveTo(절대)+curveToRelative+lineTo+curveToRelative+curveToRelative+
        // lineTo+h9+verticalLineTo(7,절대)+l-3.6,3.6+close.
        val redoJavapLiteral =
            "M18.4,10.6C16.55,8.99,14.15,8,11.5,8c-4.65,0,-8.58,3.03,-9.96,7.22L3.9,16c1.05,-3.19," +
                "4.05,-5.5,7.6,-5.5c1.95,0,3.73,0.72,5.12,1.88L13,16h9V7l-3.6,3.6z"

        val serialized = Icons.AutoMirrored.Filled.Redo.serializeToSvgPathData()
        assertThat(svgPathDataEquivalent(serialized, redoJavapLiteral)).isTrue()
    }

    /**
     * `RelativeMoveTo`/`RelativeQuadTo`/`RelativeReflectiveQuadTo` — 이 프로젝트가 소비하는
     * 어떤 `Icons.*` 아이콘도 이 세 타입을 쓰지 않는다(material-icons-core·extended 전체
     * AAR 바이트코드 실측 — `grep -rlaE QuadTo` 전건 0건. Google 의 레거시 VectorDrawable
     * 생성기가 quadratic 곡선을 전부 cubic 으로 승격해 내보내는 것으로 보인다). Material
     * Symbols 이식([InkHighlighterIcon]/[InkEraserIcon], `ink_highlighter`/`ink_eraser`)이
     * 이 앱에서 그 타입을 처음 도입해, 대조할 실 아이콘 javap 리터럴이 없다.
     *
     * 대신 SVG Path 명세 grammar(`m dx,dy` / `q dx1,dy1 dx2,dy2` / `t dx,dy` / `z`)를 그대로
     * 손으로 구성한 [PathNode] 값을 [sampleVector] 로 감싸 직렬화하고, 그 결과를 같은 명세로
     * 손으로 쓴 SVG 문자열과 [svgPathDataEquivalent] 로 대조한다 — 파서를 거치지 않고 값을
     * 직접 구성하므로, parser·serializer 가 대칭으로 동일하게 틀려 이 대조를 통과할 가능성이
     * 없다(다른 모든 테스트와 동일한 오라클 기계를 쓰되, 대조 상대만 "실 아이콘 javap 리터럴"
     * 대신 "명세 손전사"다).
     */
    @Test
    fun `Quad·RelativeMoveTo(Material Symbols 이식이 처음 도입) 직렬화 산출이 SVG 명세 grammar와 동치`() {
        val nodes = listOf(
            PathNode.RelativeMoveTo(dx = 5f, dy = 10f),
            PathNode.RelativeQuadTo(dx1 = 1f, dy1 = 2f, dx2 = 3f, dy2 = 4f),
            PathNode.RelativeReflectiveQuadTo(dx = 6f, dy = 7f),
            PathNode.Close,
        )
        val vector = sampleVector { addPath(pathData = nodes, fill = SolidColor(Color.Black)) }
        val specLiteral = "m5,10 q1,2 3,4 t6,7 z"

        val serialized = vector.serializeToSvgPathData()
        assertThat(svgPathDataEquivalent(serialized, specLiteral)).isTrue()
    }

    @Test
    fun `stroke 를 보유한 path 는 즉시 throw 된다(fail-loud)`() {
        val vector = sampleVector { addPath(pathData = listOf(PathNode.MoveTo(0f, 0f), PathNode.Close), fill = SolidColor(Color.Black), stroke = SolidColor(Color.Red)) }

        assertThrows<UnsupportedVectorFeatureException> { vector.serializeToSvgPathData() }
    }

    @Test
    fun `fillAlpha 가 기본값이 아니면 즉시 throw 된다(fail-loud)`() {
        val vector = sampleVector { addPath(pathData = listOf(PathNode.MoveTo(0f, 0f), PathNode.Close), fill = SolidColor(Color.Black), fillAlpha = 0.5f) }

        assertThrows<UnsupportedVectorFeatureException> { vector.serializeToSvgPathData() }
    }

    @Test
    fun `trimPath 가 기본값이 아니면 즉시 throw 된다(fail-loud)`() {
        val vector = sampleVector {
            addPath(
                pathData = listOf(PathNode.MoveTo(0f, 0f), PathNode.Close),
                fill = SolidColor(Color.Black),
                trimPathEnd = 0.5f,
            )
        }

        assertThrows<UnsupportedVectorFeatureException> { vector.serializeToSvgPathData() }
    }

    @Test
    fun `그룹 변환이 기본값이 아니면 즉시 throw 된다(fail-loud)`() {
        val vector = ImageVector.Builder(
            name = "GroupTransformSample",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).addGroup(rotate = 45f)
            .addPath(pathData = listOf(PathNode.MoveTo(0f, 0f), PathNode.Close), fill = SolidColor(Color.Black))
            .build()

        assertThrows<UnsupportedVectorFeatureException> { vector.serializeToSvgPathData() }
    }

    @Test
    fun `fill 이 없는 path 는 즉시 throw 된다(fail-loud)`() {
        val vector = sampleVector { addPath(pathData = listOf(PathNode.MoveTo(0f, 0f), PathNode.Close), fill = null) }

        assertThrows<UnsupportedVectorFeatureException> { vector.serializeToSvgPathData() }
    }

    @Test
    fun `정규화 동치는 표기가 달라도 동일 도형이면 참이다(비-vacuous 양성)`() {
        // 상대좌표 h·v·l 전용 사각형과, 그 좌표를 절대 H·V·L 로 완전히 풀어 쓴 동일 도형.
        val relativeForm = "M0,0h4v4h-4z"
        val absoluteForm = "M0,0L4,0L4,4L0,4z"
        assertThat(svgPathDataEquivalent(relativeForm, absoluteForm)).isTrue()
    }

    @Test
    fun `S shorthand 는 이전 C 제어점 반사로 전개되어 동치 판정된다(비-vacuous 양성)`() {
        // "s" 의 첫 제어점은 직전 C 의 두 번째 제어점을 현재점 기준으로 반사한 값과 같다.
        val withShorthand = "M0,0c1,0 2,1 2,2s2,1 2,2"
        val expandedForm = "M0,0C1,0 2,1 2,2C2,3 4,3 4,4"
        assertThat(svgPathDataEquivalent(withShorthand, expandedForm)).isTrue()
    }

    @Test
    fun `좌표가 다른 두 도형은 동치 판정에서 위장 검출된다(음성 통제)`() {
        val a = "M0,0L4,0L4,4L0,4z"
        val mutated = a.replace("L4,0", "L5,0")
        assertThat(svgPathDataEquivalent(a, mutated)).isFalse()
    }

    private fun sampleVector(
        block: ImageVector.Builder.() -> ImageVector.Builder,
    ): ImageVector = ImageVector.Builder(
        name = "Sample",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).block().build()

    private inline fun <reified T : Throwable> assertThrows(noinline block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            assertThat(t).isInstanceOf(T::class.java)
            return
        }
        throw AssertionError("${T::class.java} 가 던져지지 않았다")
    }
}
