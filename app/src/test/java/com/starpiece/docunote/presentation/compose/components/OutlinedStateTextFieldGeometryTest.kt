package com.starpiece.docunote.presentation.compose.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 공용 상태 기반 외곽선 필드([OutlinedStateTextField])의 라벨 위 여백과 래퍼 높이가 같은 라벨 · 값 ·
 * 폭의 Material 3 `OutlinedTextField` 실측과 같은지 판정한다 — 접두가 없는 칸(LAYOUT 탭 mm 필드 ·
 * 이름 바꾸기 칸)의 형태다. 접두가 있는 칸(색상 코드 칸)은 `HsvColorFieldTest` 의 같은 판정이 덮는다.
 * 라벨 없이 끝 자리 버튼을 둔 칸(HOME 탭 줄 간격 칸)은 래퍼 높이가 같은 형태의 참조 필드와 같은지 잰다 —
 * 라벨이 없으면 라벨 위 여백도 없다.
 *
 * 여백 · 라벨 배치 산식을 테스트에서 다시 유도하지 않고 라이브러리 노드를 오라클로 쓴다. 병합
 * 트리에서는 라벨 글자가 칸의 병합 노드로 흡수돼 텍스트로 직접 찾을 수 없으므로, 병합 해제 트리에서
 * 각 래퍼를 조상 조건으로 걸어 라벨 노드를 가려낸다. 글꼴 배율은 메서드 단위 [Config.fontScale] 로
 * 주입해 실제 앱의 밀도 구현을 그대로 타게 하고, 포착한 배율이 설정값과 다르면 그 사실로 실패한다.
 * 좌표는 조상 클립을 적용하지 않는 위치로 읽는다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h800dp-land")
class OutlinedStateTextFieldGeometryTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private fun assertLabelGeometryMatchesReference(expectedFontScale: Float) {
        var capturedFontScale = 0f
        composeRule.setContent {
            DocunoteTheme {
                capturedFontScale = LocalDensity.current.fontScale
                Column(Modifier.padding(top = 48.dp)) {
                    Box(Modifier.testTag("outlinedEq-ref")) {
                        OutlinedTextField(
                            value = "40",
                            onValueChange = {},
                            modifier = Modifier.width(120.dp),
                            label = { Text("좌측") },
                            singleLine = true,
                        )
                    }
                    Box(Modifier.testTag("outlinedEq-field")) {
                        OutlinedStateTextField(
                            state = remember { TextFieldState("40") },
                            label = "좌측",
                            modifier = Modifier.width(120.dp),
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        assertWithMessage(
            "전제 실패 — 포착한 fontScale($capturedFontScale)이 설정값($expectedFontScale)과 다르다"
        ).that(capturedFontScale).isEqualTo(expectedFontScale)

        val refWrapper = composeRule.onNode(hasTestTag("outlinedEq-ref"), useUnmergedTree = true).fetchSemanticsNode()
        val refLabel = composeRule.onNode(
            hasText("좌측") and hasAnyAncestor(hasTestTag("outlinedEq-ref")),
            useUnmergedTree = true,
        ).fetchSemanticsNode()
        val fieldWrapper = composeRule.onNode(hasTestTag("outlinedEq-field"), useUnmergedTree = true).fetchSemanticsNode()
        val fieldLabel = composeRule.onNode(
            hasText("좌측") and hasAnyAncestor(hasTestTag("outlinedEq-field")),
            useUnmergedTree = true,
        ).fetchSemanticsNode()

        val refLabelTop = refLabel.positionInRoot.y - refWrapper.positionInRoot.y
        val fieldLabelTop = fieldLabel.positionInRoot.y - fieldWrapper.positionInRoot.y
        val refHeight = refWrapper.size.height
        val fieldHeight = fieldWrapper.size.height
        val report = "포착 fontScale=$capturedFontScale — 참조 라벨 위쪽=$refLabelTop · 칸 라벨 위쪽=$fieldLabelTop, " +
            "참조 래퍼 높이=$refHeight · 칸 래퍼 높이=$fieldHeight"

        assertWithMessage("공용 필드 라벨 위쪽이 참조 외곽선 필드와 다르다 — $report")
            .that(fieldLabelTop).isEqualTo(refLabelTop)
        assertWithMessage("공용 필드 래퍼 높이가 참조 외곽선 필드와 다르다 — $report")
            .that(fieldHeight).isEqualTo(refHeight)
    }

    @Config(fontScale = 1.0f)
    @Test
    fun `라벨 없이 끝 자리를 둔 공용 필드의 높이는 같은 형태의 참조 외곽선 필드와 같다`() {
        composeRule.setContent {
            DocunoteTheme {
                Column(Modifier.padding(top = 48.dp)) {
                    Box(Modifier.testTag("unlabeled-ref")) {
                        OutlinedTextField(
                            value = "1.5",
                            onValueChange = {},
                            modifier = Modifier.width(160.dp),
                            singleLine = true,
                            trailingIcon = { Text("v") },
                        )
                    }
                    Box(Modifier.testTag("unlabeled-field")) {
                        OutlinedStateTextField(
                            state = remember { TextFieldState("1.5") },
                            label = null,
                            modifier = Modifier.width(160.dp),
                            trailingIcon = { Text("v") },
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val refHeight = composeRule.onNode(hasTestTag("unlabeled-ref"), useUnmergedTree = true).fetchSemanticsNode().size.height
        val fieldHeight = composeRule.onNode(hasTestTag("unlabeled-field"), useUnmergedTree = true).fetchSemanticsNode().size.height
        assertWithMessage("라벨 없는 공용 필드 래퍼 높이가 참조 외곽선 필드와 다르다 — 참조=$refHeight · 칸=$fieldHeight")
            .that(fieldHeight).isEqualTo(refHeight)
    }

    @Config(fontScale = 1.0f)
    @Test
    fun `접두 없는 공용 필드의 라벨 위 여백과 높이는 글꼴 배율 1배에서 참조 외곽선 필드와 같다`() {
        assertLabelGeometryMatchesReference(expectedFontScale = 1.0f)
    }

    /** 여백을 배율에 무감한 절대 길이로 고정하는 회귀는 기본 배율에서는 드러나지 않고 이 배율에서만 드러난다. */
    @Config(fontScale = 2.0f)
    @Test
    fun `접두 없는 공용 필드의 라벨 위 여백과 높이는 글꼴 배율 2배에서 참조 외곽선 필드와 같다`() {
        assertLabelGeometryMatchesReference(expectedFontScale = 2.0f)
    }
}
