package com.starpiece.typen.presentation.compose.screens

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.application.viewmodel.element.BundleSelection
import com.starpiece.typen.application.viewmodel.element.LassoSelectionController
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.PageId
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.viewport.TransformState
import com.starpiece.typen.core.rendering.ViewportManagerImpl
import com.starpiece.typen.core.testing.BaseTest
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [BundleContextMenuHost] — 메뉴가 닫힌 동안에는 묶음 경계가 바뀌어도(끄는 프레임마다 바뀐다) 이 스코프가 다시 구성되지 않는다.
 *
 * 재구성 횟수는 host 가 구성될 때마다 읽는 메뉴 신호 프로퍼티(`menuRequest`)의 접근 횟수로 센다 — 앱에 계수 후크를 두지 않는다.
 * 대조: 메뉴가 열린 동안에는 경계 변화가 anchor 를 다시 산출하므로 다시 구성된다(선택의 소유 페이지가 빈 문서에 없어 anchor 는
 * 해상되지 않고 메뉴는 뜨지 않지만, 재구성 자체는 일어난다).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class BundleContextMenuHostRecompositionTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private val page = PageId("p")
    private val menuRequest = MutableStateFlow(false)
    private val bounds = MutableStateFlow<RectEMU?>(RectEMU(Emu(0L), Emu(0L), Emu(10_000L), Emu(10_000L)))
    private var menuRequestReads = 0
    private val lasso = mockk<LassoSelectionController>(relaxed = true).also {
        every { it.menuRequest } answers { menuRequestReads++; menuRequest }
        every { it.selection } returns MutableStateFlow(BundleSelection(page, listOf(ElementId("a"))))
        every { it.boundsEmu } returns bounds
    }

    private fun setHost() {
        composeRule.setContent {
            BundleContextMenuHost(
                lassoController = lasso,
                document = Document.createEmpty(),
                dpi = 160f,
                inputCoordinateResolver = ViewportManagerImpl(PageFlowAxis.VERTICAL),
                transformState = { TransformState() },
                viewportSize = { IntSize(1_000, 1_000) },
                onAction = {},
                onDismiss = {}
            )
        }
        composeRule.waitForIdle()
    }

    private fun moveBoundsTenTimes() {
        repeat(10) { i ->
            bounds.value = RectEMU(Emu(1_000L * (i + 1)), Emu(0L), Emu(10_000L + 1_000L * (i + 1)), Emu(10_000L))
            composeRule.waitForIdle()
        }
    }

    @Test
    fun `closed menu is not recomposed by bounds changes`() {
        setHost()
        val before = menuRequestReads

        moveBoundsTenTimes()

        assertThat(menuRequestReads - before).isEqualTo(0)
    }

    @Test
    fun `open menu is recomposed by bounds changes`() {
        menuRequest.value = true
        setHost()
        val before = menuRequestReads

        moveBoundsTenTimes()

        assertThat(menuRequestReads - before).isAtLeast(10)
    }
}
