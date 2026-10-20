package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 뷰포트 writer 효과 단위([EditorViewportWriterEffects])의 초기 배치 결선 가드 — 실 효과 단위 · 실 중재기 · 실
 * [ViewportManagerImpl] 를 호스팅해, 초기 배치 수집(`snapshotFlow` 다값 관찰 + `distinctUntilChanged` + 중재기의 가드 ·
 * commit)이 측정 생명주기에서 한 번 center 를 commit 하고 사용자 조작 · 문서 교체에 맞게 재발화 · 억제하는지 잰다.
 *
 * # 범위
 *
 * viewport 크기는 측정 대신 테스트가 쥔 State 로 바꾼다(측정 프레임의 순서를 결정론적으로 만들기 위해). 초기 배치 트리거는 편집
 * 캔버스와 같은 다섯 입력(기준 크기 · 교차축 크기 · 적용 축 · 중재기 래치 · 문서 id)을 읽는 순간의 값으로 만든다. 편집 캔버스 본문의
 * 트리거 결선 자체와 변환 layer 반영은 실 편집 캔버스 호스팅 테스트(재열기 복원 · 첫 페이지 앵커 · viewport clip 가드)가 잰다.
 *
 * # 오라클
 *
 * commit 은 중재기 기록(초기 배치 `Wrote`)으로 센다. 기대값은 손으로 계산한 리터럴이다 — A4(7 560 000 × 10 692 000 EMU) 한 장 ·
 * dpi 160 · viewport 2000 × 1200 에서 문서 폭 7 560 000 / 914 400 × 160 = 1322.83 px, 높이 1870.87 px. 가로 중앙 offsetX =
 * (1322.83 − 2000) / 2 = −338.58(center-pivot 이라 배율 무관). fit-whole 배율 = min(2000 × 0.92 / 1322.83, 1200 × 0.92 / 1870.87)
 * = min(1.3910, 0.5901) = 0.5901(세로 binding, 여백 계수 0.92).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "mdpi")
class EditorViewportWriterEffectsTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val calculator = ViewportManagerImpl(PageFlowAxis.VERTICAL)
    private val dpi = 160f
    private val recorder = ViewportWriteRecorder()
    private val arbiter = EditorViewportArbiter(recorder)

    private val landscape = IntSize(2000, 1200)

    @Composable
    private fun Host(document: Document, viewportSize: MutableState<IntSize>) {
        val documentState = remember(document.id) { ViewportDocumentState(PageFlowAxis.VERTICAL) }
        val cumulativeHeight = calculator.computeCumulativeContentHeightPx(document, dpi)
        val cumulativeWidth = calculator.computeCumulativeContentWidthPx(document, dpi)
        val crossExtent = PageFlowAxis.VERTICAL.cross(cumulativeWidth, cumulativeHeight)
        remember(documentState) {
            documentState.seedReclampBasis(ContentWidthBasis(document.id, dpi, PageFlowAxis.VERTICAL, crossExtent))
        }
        val currentDocument by rememberUpdatedState(document)
        val currentCrossExtent by rememberUpdatedState(crossExtent)
        val cursor = Cursor(paragraphId = (document.pages[0] as PermanentPage).flow.paragraphs.first().id, charOffset = 0)
        EditorViewportWriterEffects(
            arbiter = arbiter,
            documentState = documentState,
            writerContext = ViewportWriterContext(
                document = document,
                dpi = dpi,
                appliedAxis = PageFlowAxis.VERTICAL,
                viewportCalculator = calculator,
                viewportCalculatorFor = { calculator },
                inputCoordinateResolverFor = { calculator },
                caretFollowKeyFor = { _, _, _ -> null },
                viewportSize = { viewportSize.value },
                centerBasisSize = { viewportSize.value },
                crossExtentPx = crossExtent,
                restoreAnchor = null,
                layoutEngine = EditorCanvasTestFixtures.layoutEngine(),
                cursor = cursor,
                inputMode = InputMode.TextInput,
                selectionFragmentsEmpty = true,
                selectionDragActive = false,
            ),
            writerInputs = ViewportWriterInputs(
                documentId = document.id,
                pageFlowAxis = PageFlowAxis.VERTICAL,
                appliedAxis = PageFlowAxis.VERTICAL,
                cumulativeContentHeightPx = cumulativeHeight,
                cumulativeContentWidthPx = cumulativeWidth,
                viewportSize = viewportSize.value,
                pageJumpRequest = null,
                caretFollowKey = null,
                revealRequest = null,
                viewportHoldRequest = null,
            ),
            callbacks = ViewportWriterCallbacks(onPageJumpHandled = {}, onRevealHandled = {}, onViewportHoldHandled = {}),
            centerTrigger = {
                CenterTrigger(
                    viewportWidth = viewportSize.value.width,
                    viewportHeight = viewportSize.value.height,
                    crossExtentPx = currentCrossExtent,
                    axis = PageFlowAxis.VERTICAL,
                    userHasTransformed = arbiter.userHasTransformed,
                    documentId = currentDocument.id
                )
            },
        )
    }

    private fun commits() = recorder.wrote(ViewportWriter.INITIAL_PLACEMENT)

    private fun blocked() =
        recorder.skipped(ViewportWriter.INITIAL_PLACEMENT).count { it.reason == ViewportSkipReason.INITIAL_GUARD_BLOCKED }

    /** A4 한 장 · dpi 160 · viewport [landscape] 의 가로 중앙 offsetX — 클래스 KDoc 의 손계산. */
    private val expectedCenterOffsetX = -338.58

    /** 같은 조건의 fit-whole 배율 — 클래스 KDoc 의 손계산. */
    private val expectedFitScale = 0.5901

    @Test
    fun `측정이 끝나면 center 를 한 번 commit 한다 — 가로 중앙 · fit-whole 배율`() {
        val document = a4Document()
        val viewport = mutableStateOf(IntSize.Zero)
        composeTestRule.setContent { Host(document, viewport) }
        composeTestRule.waitForIdle()
        assertWithMessage("측정 전에는 commit 이 없다").that(commits()).isEmpty()

        composeTestRule.runOnIdle { viewport.value = landscape }
        composeTestRule.waitForIdle()

        val commit = commits().single()
        assertThat(commit.after.offsetX.toDouble()).isWithin(0.01).of(expectedCenterOffsetX)
        assertThat(commit.after.scale.toDouble()).isWithin(0.0001).of(expectedFitScale)
        assertThat(arbiter.transformState).isEqualTo(commit.after)
        assertWithMessage("center write 는 래치를 세우지 않는다").that(arbiter.userHasTransformed).isFalse()
    }

    @Test
    fun `측정 프레임에 래치가 서 있으면 차단하고 문서 전환으로 래치가 내려가면 재방출해 commit 한다`() {
        val documentState = mutableStateOf(a4Document())
        val viewport = mutableStateOf(IntSize.Zero)
        composeTestRule.setContent { Host(documentState.value, viewport) }
        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle { arbiter.onGestureTransform(TransformState.IDENTITY) }
        composeTestRule.runOnIdle { viewport.value = landscape }
        composeTestRule.waitForIdle()
        assertWithMessage("측정 프레임은 래치로 차단된다").that(commits()).isEmpty()
        assertThat(blocked()).isAtLeast(1)

        val next = a4Document()
        composeTestRule.runOnIdle { documentState.value = next }
        composeTestRule.waitForIdle()

        assertWithMessage("문서 전환 래치 초기화 뒤 재방출로 center 를 commit 한다").that(commits()).hasSize(1)
        assertThat(commits().single().after.offsetX.toDouble()).isWithin(0.01).of(expectedCenterOffsetX)
    }

    @Test
    fun `사용자 조작 뒤 viewport 높이가 바뀌어도 재center 하지 않고 배율을 지킨다`() {
        val document = a4Document()
        val viewport = mutableStateOf(IntSize.Zero)
        composeTestRule.setContent { Host(document, viewport) }
        composeTestRule.runOnIdle { viewport.value = landscape }
        composeTestRule.waitForIdle()
        assertWithMessage("전제 — center 1 회").that(commits()).hasSize(1)

        composeTestRule.runOnIdle { arbiter.onGestureTransform(arbiter.transformState.copy(scale = 2f)) }
        composeTestRule.runOnIdle { viewport.value = IntSize(landscape.width, landscape.height - 100) }
        composeTestRule.waitForIdle()

        assertWithMessage("래치가 선 뒤의 재방출은 차단된다").that(commits()).hasSize(1)
        assertThat(blocked()).isAtLeast(1)
        assertWithMessage("사용자 배율이 fit-whole 로 되돌아가지 않는다").that(arbiter.transformState.scale).isEqualTo(2f)
    }

    @Test
    fun `높이가 늦게 측정되면 너비만의 프레임은 commit 하지 않고 높이 완료에 한 번 commit 한다`() {
        val document = a4Document()
        val viewport = mutableStateOf(IntSize.Zero)
        composeTestRule.setContent { Host(document, viewport) }
        composeTestRule.runOnIdle { viewport.value = IntSize(landscape.width, 0) }
        composeTestRule.waitForIdle()
        assertWithMessage("너비만 측정된 프레임은 IDENTITY 를 commit 하지 않는다").that(commits()).isEmpty()

        composeTestRule.runOnIdle { viewport.value = landscape }
        composeTestRule.waitForIdle()

        assertThat(commits()).hasSize(1)
        assertThat(commits().single().after.offsetX).isLessThan(0f)
    }

    @Test
    fun `다른 문서로 바꾸면 조작이 있어도 새 문서로 한 번 재center 한다`() {
        val documentState = mutableStateOf(a4Document())
        val viewport = mutableStateOf(IntSize.Zero)
        composeTestRule.setContent { Host(documentState.value, viewport) }
        composeTestRule.runOnIdle { viewport.value = landscape }
        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle { arbiter.onGestureTransform(arbiter.transformState.copy(offsetX = 123f)) }
        composeTestRule.waitForIdle()
        val before = commits().size

        composeTestRule.runOnIdle { documentState.value = a4Document() }
        composeTestRule.waitForIdle()

        assertWithMessage("문서 교체에 정확히 한 번 재center").that(commits().size - before).isEqualTo(1)
        assertThat(arbiter.transformState.offsetX).isNotEqualTo(123f)
    }

    @Test
    fun `같은 id 의 새 문서 인스턴스(편집)는 조작을 지키고 재center 하지 않는다`() {
        val id = DocumentId.generate()
        val documentState = mutableStateOf(a4Document(id))
        val viewport = mutableStateOf(IntSize.Zero)
        composeTestRule.setContent { Host(documentState.value, viewport) }
        composeTestRule.runOnIdle { viewport.value = landscape }
        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle { arbiter.onGestureTransform(arbiter.transformState.copy(offsetX = 123f)) }
        composeTestRule.waitForIdle()
        val before = commits().size

        composeTestRule.runOnIdle { documentState.value = a4Document(id) }
        composeTestRule.waitForIdle()

        assertWithMessage("같은 id 의 교체는 재center 하지 않는다").that(commits().size).isEqualTo(before)
        assertThat(arbiter.transformState.offsetX).isEqualTo(123f)
    }

    private fun a4Document(id: DocumentId = DocumentId.generate()): Document {
        val run = Run(id = RunId.generate(), text = "", format = SimpleTextFormat().toTextFormat())
        val paragraph = Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = listOf(run))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(pageSize = PageSize.A4, margins = PageMargins.DEFAULT_40MM),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        return Document(id = id, pages = listOf(page), metadata = null)
    }
}
