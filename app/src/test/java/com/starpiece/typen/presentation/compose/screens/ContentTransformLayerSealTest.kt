package com.starpiece.typen.presentation.compose.screens

import androidx.compose.runtime.SideEffect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.test.junit4.createComposeRule
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.Px
import com.starpiece.typen.viewport.GraphicsLayerSpec
import com.starpiece.typen.core.testing.BaseTest
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * 편집 화면 inner Box 의 명시 변환 layer 봉인 — viewport clip 의 소유자는 outer Box 하나뿐이어야 한다.
 *
 * inner Box 의 변환은 modifier 원소가 아니라 배치 단계의 명시 `GraphicsLayer` 라서, modifier 원소를 관측하는 조상 clip
 * 봉인(`AncestorClipSealAssertions`)이 이 layer 의 clip 을 보지 못한다. 그 사각을 두 관측으로 맡는다.
 *
 * - **쓰기 지점 단일**: `EditorContentLayers.kt`(편집 캔버스의 콘텐츠 레이어 — inner Box 를 담는 유일한 파일)에서 명시 layer 식별자 `contentTransformLayer` 는 선언(줄 전체가
 *   `rememberGraphicsLayer()` 호출뿐) · [applyContentTransform] 수신 · `placeWithLayer` 인자 세 자리에만 나오고, 그 식별자의
 *   다른 멤버 접근은 없다(소스 스캔 — 주석 줄 제외). 다른 곳에서 clip 을 켜는 회귀를 잡는다
 * - **값**: 실제 `GraphicsLayer` 에 [applyContentTransform] 을 적용하면 spec 의 배율 · 이동 · pivot 이 그대로 실리고
 *   clip 은 꺼져 있다. 함수 안에서 clip 을 켜는 회귀를 잡는다
 *
 * 둘 다 봉인 가드다 — 지킬 상태를 이 변경이 처음 만들었으므로 판별력은 임시 변이(함수 밖 대입 · 함수 안 `clip = true`)로
 * 보인다.
 */
@RunWith(RobolectricTestRunner::class)
class ContentTransformLayerSealTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `명시 변환 layer 식별자는 세 자리에만 나오고 속성 대입이 없다`() {
        val codeLines = contentLayersFile().readLines(Charsets.UTF_8).withIndex()
            .filterNot { (_, line) -> line.trim().let { it.startsWith("//") || it.startsWith("*") } }
        val identifierLines = codeLines.filter { (_, line) -> IDENTIFIER.containsMatchIn(line) }
        assertWithMessage(
            "contentTransformLayer 는 선언 · applyContentTransform 수신 · placeWithLayer 인자 세 줄에만 나와야 한다 — " +
                identifierLines.joinToString { "${it.index + 1}: ${it.value.trim()}" }
        ).that(identifierLines).hasSize(3)
        assertWithMessage("선언 줄").that(identifierLines.count { DECLARATION.containsMatchIn(it.value) }).isEqualTo(1)
        assertWithMessage("applyContentTransform 수신 줄")
            .that(identifierLines.count { RECEIVER.containsMatchIn(it.value) }).isEqualTo(1)
        assertWithMessage("placeWithLayer 인자 줄")
            .that(identifierLines.count { PLACE_ARGUMENT.containsMatchIn(it.value) }).isEqualTo(1)

        val memberAccesses = codeLines.flatMap { (_, line) -> MEMBER_ACCESS.findAll(line).map { it.groupValues[1] }.toList() }
        assertWithMessage("contentTransformLayer 의 멤버 접근은 applyContentTransform 하나여야 한다")
            .that(memberAccesses).containsExactly("applyContentTransform")
    }

    @Test
    fun `applyContentTransform 은 spec 의 배율 · 이동 · pivot 을 싣고 clip 을 켜지 않는다`() {
        var captured: GraphicsLayer? = null
        composeTestRule.setContent {
            val layer = rememberGraphicsLayer()
            SideEffect { captured = layer }
        }
        composeTestRule.runOnIdle {
            val layer = checkNotNull(captured) { "rememberGraphicsLayer 가 잡히지 않았다" }
            layer.applyContentTransform(
                GraphicsLayerSpec(
                    scale = 0.5f,
                    translationX = Px(-1_234.5f),
                    translationY = Px(678.25f),
                    paddedWidth = Px(9_000f),
                    paddedHeight = Px(7_000f),
                    contentOriginX = Px(3_680f),
                    contentOriginY = Px(2_400f),
                    originScreenX = Px(460f),
                    originScreenY = Px(300f)
                )
            )
            assertWithMessage("scaleX").that(layer.scaleX).isEqualTo(0.5f)
            assertWithMessage("scaleY").that(layer.scaleY).isEqualTo(0.5f)
            assertWithMessage("translationX").that(layer.translationX).isEqualTo(-1_234.5f)
            assertWithMessage("translationY").that(layer.translationY).isEqualTo(678.25f)
            assertWithMessage("pivotOffset = originScreen (layer-local px)").that(layer.pivotOffset).isEqualTo(Offset(460f, 300f))
            assertWithMessage("clip 은 꺼져 있다(viewport clip 의 소유는 outer Box 단독)").that(layer.clip).isFalse()
        }
    }

    private fun contentLayersFile(): File {
        val process = ProcessBuilder("git", "rev-parse", "--show-toplevel").redirectErrorStream(true).start()
        val root = process.inputStream.bufferedReader(Charsets.UTF_8).readText().trim()
        check(process.waitFor() == 0) { "git rev-parse --show-toplevel 실패: $root" }
        val file = File(root, CONTENT_LAYERS_PATH)
        check(file.isFile) { "$CONTENT_LAYERS_PATH 를 찾지 못했다 — 파일이 옮겨졌을 수 있다" }
        return file
    }

    private companion object {
        const val CONTENT_LAYERS_PATH =
            "app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorContentLayers.kt"
        val IDENTIFIER = Regex("""\bcontentTransformLayer\b""")
        // 선언 줄 전체가 `rememberGraphicsLayer()` 호출뿐이어야 한다 — `.apply { clip = true }` 같은 꼬리를 붙인 선언은
        //   식별자 출현 수도 멤버 접근도 바꾸지 않아 줄 앵커 없이는 빠져나간다.
        val DECLARATION = Regex("""^\s*val\s+contentTransformLayer\s*=\s*rememberGraphicsLayer\(\)\s*$""")
        val RECEIVER = Regex("""\bcontentTransformLayer\s*\.\s*applyContentTransform\(""")
        val PLACE_ARGUMENT = Regex("""placeWithLayer\([^)]*\bcontentTransformLayer\b""")
        val MEMBER_ACCESS = Regex("""\bcontentTransformLayer\s*\.\s*(\w+)""")
    }
}
