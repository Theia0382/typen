package com.starpiece.docunote.presentation.compose.preview

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Description
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * [DesignPreviewIconVectorSerializer]/[DesignPreviewSvgPathNormalizer] 자체의 동작을
 * 검증한다 — 어느 아이콘의 최종 SVG `d` 원천이 채택되는지(D84=A/B)와 무관하게, 이 두
 * 유틸리티가 실제로 옳게 동작한다는 사실은 별개로 성립·검증돼야 한다.
 *
 * D84 spike 의 채택 판정(Description/MoreVert 대 javap 리터럴 대조, 정규화 동치)은
 * [DesignPreviewComposeBomVersionDriftGateTest] KDoc 에 그 결과(폴백 B 전환 + 불일치 원문)를
 * 기록한다 — 이 클래스는 spike 판정 자체를 다루지 않는다.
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
