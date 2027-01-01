package com.starpiece.typen.presentation.compose.toolbar

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.core.ui.theme.TypenTheme
import com.starpiece.typen.domain.handwriting.model.PenConfig
import com.starpiece.typen.presentation.input.InputMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.Pt

/**
 * [DrawTab] 펜 두께 라벨 — 저장값이 정수에 아주 가까운 float 이어도 반올림 정수로 보인다.
 *
 * | ID | 시나리오 | oracle |
 * |----|---------|--------|
 * | G15-4 | 펜 두께 7.9999995 주입 | 라벨 "8pt" (절사 "7pt" 아님) |
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h1280dp-land")
class DrawTabWidthLabelTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `pen width label rounds a near-integer stored width`() {
        composeRule.setContent {
            TypenTheme {
                DrawTab(
                    currentInputMode = InputMode.TextInput,
                    currentPenConfig = PenConfig.default().copy(baseWidth = Pt(7.9999995f)),
                    fingerAsPenEnabled = true,
                    onPenConfigChanged = {},
                    onFingerAsPenEnabledChanged = {},
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }

        composeRule.onNodeWithText("8pt").assertExists()
    }
}
