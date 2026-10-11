package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.ViewportCalculator
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import com.starpiece.docunote.presentation.rendering.fixtures.NoOpRenderingPipeline
import io.mockk.mockk
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTrace

/**
 * 편집 화면의 가시 페이지 목록 재산출이 프레임 측정 구간 `Docunote:pageViewports` 안에서 일어난다.
 *
 * 프레임 측정은 이 구간의 횟수를 pan · 확대 · 자동 스크롤이 가시 페이지를 다시 산출했는지의 판별과 재산출 횟수 지표로
 * 쓴다. 구간 이름은 앱 상수와 독립인 리터럴이다.
 *
 * 관측: 실 [EditorCanvas] 를 호스팅하고 [RecordingViewportCalculator] 가 `getPageViewports` 진입 순간 그 스레드에 열린
 * trace 구간(Robolectric `ShadowTrace`, 안쪽부터)을 채록한다. 구간이 재산출만 감싸는지는 같은 composition 의 다른 산출
 * (`constrainTransform` 등)이 그 구간 밖에서 불리는 것으로 대조한다.
 *
 * 관측하지 않는 것: 콘텐츠 Canvas 그리기 · 획 미리보기 그리기의 구간 — Robolectric 에서 Compose `Canvas` 의 draw 람다는
 * 실행되지 않는다(테스트 전략 §2 ④). 그 두 구간의 존재는 실기기 측정의 구간 횟수가 근거다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class EditorCanvasPageViewportsTraceSectionTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Before
    fun setUp() {
        ShadowTrace.reset()
    }

    @Test
    fun `가시 페이지 재산출은 pageViewports 구간 안에서 일어난다`() {
        val recording = hostEditorCanvas()

        assertWithMessage("가시 페이지 재산출이 한 번도 일어나지 않았다 — 하네스가 화면을 구성하지 못했다")
            .that(recording.openSectionsAtPageViewports).isNotEmpty()
        recording.openSectionsAtPageViewports.forEach { open ->
            assertWithMessage("가시 페이지 재산출 순간의 가장 안쪽 구간").that(open.firstOrNull()).isEqualTo("Docunote:pageViewports")
        }
    }

    @Test
    fun `대조 - 같은 composition 의 다른 산출은 pageViewports 구간 밖이다`() {
        val recording = hostEditorCanvas()

        assertWithMessage("대조 산출이 한 번도 불리지 않았다").that(recording.openSectionsAtOtherCalls).isNotEmpty()
        recording.openSectionsAtOtherCalls.forEach { open ->
            assertThat(open).doesNotContain("Docunote:pageViewports")
        }
    }

    /** 실 [EditorCanvas] 를 viewport 2000 × 1400 px 로 호스팅하고 idle 까지 기다린 뒤 채록기를 돌려준다. */
    private fun hostEditorCanvas(): RecordingViewportCalculator {
        val recording = RecordingViewportCalculator(ViewportManagerImpl(PageFlowAxis.VERTICAL))
        val viewportWidth = 2000
        val viewportHeight = 1400

        composeTestRule.setContent {
            val density = LocalDensity.current
            Box(
                modifier = Modifier.requiredSize(
                    width = with(density) { viewportWidth.toDp() },
                    height = with(density) { viewportHeight.toDp() }
                )
            ) {
                EditorCanvas(
                    document = Document.createEmpty(),
                    inputMode = InputMode.TextInput,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculatorFor = { recording },
                    inputCoordinateResolverFor = { ViewportManagerImpl(it) },
                    positionCalculator = mockk<PositionCalculator>(relaxed = true),
                    handwritingViewModel = null,
                    cursor = null,
                    editorViewModel = null,
                    layoutEngine = null,
                    shapeViewModel = null,
                    imageViewModel = null,
                    elementControllers = null,
                    shapeRenderer = null,
                    imageRenderer = null,
                    modifier = Modifier.requiredSize(
                        width = with(density) { viewportWidth.toDp() },
                        height = with(density) { viewportHeight.toDp() }
                    )
                )
            }
        }
        composeTestRule.waitForIdle()
        return recording
    }

    /** `getPageViewports` · `constrainTransform` 진입 순간 그 스레드에 열린 trace 구간(안쪽부터)을 채록하고 위임한다. */
    private class RecordingViewportCalculator(private val delegate: ViewportManagerImpl) : ViewportCalculator by delegate {
        val openSectionsAtPageViewports = mutableListOf<List<String>>()
        val openSectionsAtOtherCalls = mutableListOf<List<String>>()

        override fun getPageViewports(
            document: Document,
            transformState: TransformState,
            viewportSize: IntSize,
            dpi: Float
        ): List<PageViewport> {
            openSectionsAtPageViewports += ShadowTrace.getCurrentSections().toList()
            return delegate.getPageViewports(document, transformState, viewportSize, dpi)
        }

        override fun constrainTransform(
            document: Document,
            transformState: TransformState,
            viewportSize: IntSize,
            dpi: Float
        ): TransformState {
            openSectionsAtOtherCalls += ShadowTrace.getCurrentSections().toList()
            return delegate.constrainTransform(document, transformState, viewportSize, dpi)
        }
    }
}
