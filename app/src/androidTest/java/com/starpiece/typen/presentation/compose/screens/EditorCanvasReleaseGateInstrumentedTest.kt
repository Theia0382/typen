package com.starpiece.typen.presentation.compose.screens

import com.starpiece.typen.document.FormulaFontIdentity
import com.starpiece.typen.document.MediaFormat
import androidx.compose.runtime.remember
import com.starpiece.typen.application.viewmodel.HandwritingViewModel
import com.starpiece.typen.application.viewmodel.element.ElementControllerSet
import com.starpiece.typen.document.LayoutEngine
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.layout.domain.engine.LineBreaker
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.core.rendering.PageViewport
import com.starpiece.typen.core.rendering.RenderMediaContext
import com.starpiece.typen.core.rendering.RenderingPipeline
import com.starpiece.typen.core.rendering.ResolvedHandleChrome
import com.starpiece.typen.core.rendering.ShapeRenderer
import com.starpiece.typen.core.rendering.ViewportManagerImpl
import com.starpiece.typen.core.rendering.handwriting.rendering.HandwritingRenderer
import com.starpiece.typen.core.rendering.image.cache.ImageBitmapCache
import com.starpiece.typen.core.rendering.image.intake.BitmapImageIntake
import com.starpiece.typen.core.rendering.image.lod.BitmapImageLodEncoder
import com.starpiece.typen.core.rendering.image.rendering.ImageRendererImpl
import com.starpiece.typen.core.rendering.shape.rendering.ShapeRendererImpl
import com.starpiece.typen.typography.adapter.android.AndroidTextMeasurement
import com.starpiece.typen.typography.adapter.android.FontResolver
import com.starpiece.typen.typography.adapter.android.PaintPool
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.handwriting.model.PenConfig
import com.starpiece.typen.document.PenType
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.ImageViewModel
import com.starpiece.typen.application.viewmodel.ShapeViewModel
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.domain.editor.DefaultUndoStack
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.image.ImageEngineImpl
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.domain.shape.ShapeEngineImpl
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import com.starpiece.typen.presentation.input.InputMode
import com.starpiece.typen.presentation.shape.fixtures.makeShapeElement
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.starpiece.typen.document.ImageLod
import com.starpiece.typen.document.MediaBody
import com.starpiece.typen.document.model.domain.body.MemoryBodyStore
import com.starpiece.typen.document.MediaBytes
import com.starpiece.typen.application.viewmodel.element.LassoSelectionController
import com.starpiece.typen.application.viewmodel.element.LassoKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import com.starpiece.typen.document.BodyKey
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry
import com.starpiece.typen.platform.logging.api.NoOpLogger
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Pt

/**
 * 놓은 뒤(release/crop 커밋)에도 조작 layer 게이트가 유지되지 않고 합성 순서(committed 문서) 로
 * 즉시 돌아오는지를 실 [EditorCanvas] 위에서 확인한다(editor Spec §28.6).
 *
 * # 겨냥하는 계약
 *
 * 조작 layer 게이트는 선택 controller mode 의 `ElementTransformMode.isTransforming` 단독이다.
 * [com.starpiece.typen.application.viewmodel.element.ElementTransformController.finishTransform]
 * / [ImageViewModel.commitImageCrop] 의 커밋 dispatch 는 mode 전이보다 먼저, 같은 입력 처리
 * 안에서 반영된다(editor Spec §11.6 `I-EE9`).
 * 그래서 mode 가 SELECTED 로 전이하는 시점에는 이미 committed 문서가 그 커밋을 담고 있다 —
 * 게이트가 꺼지는 재구성이 committed 를 그리기 전에 문서가 stale 인 구간이 없다. G-S11-1~4 는
 * 이 사실을 [RenderingPipeline.renderViewport] 가 받는 `skipElementIds` 와 [ShapeLayer] 가
 * 그리는 본체 여부로 관측한다 — 놓은 뒤에는 둘 다 "committed 가 담당" 쪽 값(빈 skip / 본체 미그림)
 * 으로 즉시 떨어져야 한다.
 *
 * # false-green 차단 (함정 1~8)
 *
 * 1. **테스트 디스패처 회피** — `kotlinx-coroutines-test` 가 androidTest 클래스패스에도 전이
 *    의존으로 올라와 있으나(`androidx.compose.ui:ui-test-android` 경유), 본 클래스는
 *    `Dispatchers.setMain` 을 호출하지 않는다. 호출하지 않으면 `Dispatchers.Main` 은 실
 *    Android main 스레드에 위임하는 래퍼이므로 production 과 동일하게 거동한다 — 호출했다면
 *    dispatch 가 테스트 스케줄러 큐에 먼저 들어가 mode 전이가 그보다 먼저 관측돼 결함이
 *    가려진다.
 * 2. **호출 스레드** — VM 조립과 모든 controller 호출을 `composeTestRule.runOnUiThread { }`
 *    안에서 한다. 다른 스레드나 코루틴 경유로 부르면 호출 순서가 뒤집힐 수 있다. G-S11-1 은
 *    release 블록 안에서 `documentVersion` 이 반환 직후 이미 1 증가했음을 함께 단언해 이 순서를
 *    직접 확인한다.
 * 3. **판정 시점** — mode 전이 직후 첫 프레임만 보면 게이트가 꺼지기 전 과도기 프레임을 잡을 수
 *    있다. 모든 판정은 `waitForIdle()` + 강제 draw 뒤에 한다.
 * 4. **오라클** — 기대값은 독립 리터럴(`emptySet()`, 선택 id 의 `setOf(id)`, `true`/`false`)이다.
 *    게이트가 실제로 산출하는 값을 다시 유도하지 않는다.
 * 5. **실행 직렬화** — 본 클래스의 실기기 실행은 디바이스 단위 락 구간에서, 설치 APK 의 md5 대조
 *    뒤에 한다(다른 세션의 설치와 상호 덮어쓰기 방지).
 * 6. **composition 선행 확인** — grab 시 mode 전이가 아직 composition 에 반영되지 않은 채
 *    release 하면 이 가드가 겨냥하는 경로(선택 → 조작 중 → release)를 실제로 밟지 않는다.
 *    각 시나리오는 `move` 뒤 강제 draw 로 조작 중 값(`lastSkip == {id}`)을 먼저 확인한 뒤에만
 *    release 로 넘어간다.
 * 7. **draw 최신성** — `waitForIdle()` 만으로는 Choreographer draw 가 실제로 끝났다는 보장이
 *    없다. `composeTestRule.onRoot().captureToImage()` 는 `decorView` 전체 강제 재-draw 를
 *    프레임 커밋까지 동기 대기시키므로, 그 뒤에 읽는 기록은 마지막 재구성이 무효화한 draw 를
 *    반영한다. 기록형 구현의 초기값은 `null`(미기록 sentinel)이며, 판정 전에 non-null 을
 *    확인해 draw 가 한 번도 안 돈 상태의 "빈 집합 통과"를 차단한다.
 * 8. **호스팅 매체** — 본 가드는 androidTest 로만 둔다. 이 저장소의 Robolectric Compose 구성
 *    (`Config(manifest = Config.NONE)`, SDK 는 전역 `robolectric.properties`)에서는 `Canvas` draw 람다가 `waitForIdle()`
 *    로도 `captureToImage()` 로도 실행되지 않는다 — `CursorLayerBlinkRecompositionGuardTest`
 *    클래스 KDoc 이 GraphicsMode LEGACY · NATIVE 두 모드에서 실측한 사실이다. 그 위에서는 기록이
 *    항상 비어 판정 자체가 vacuous 해진다.
 *
 * # 실행
 *
 * 기기 instrument 로만 돈다 — 디바이스 락(`flock /tmp/docunote-device.lock`) 구간에서 앱 · 테스트
 * APK 를 설치하고 두 APK 의 md5 를 대조한 뒤 `adb shell am instrument -w -r -e class
 * com.starpiece.typen.presentation.compose.screens.EditorCanvasReleaseGateInstrumentedTest
 * com.starpiece.typen.test/androidx.test.runner.AndroidJUnitRunner` 를 실행한다. 7 테스트
 * (G-S11-1~4 판정 + L-S11-1~3 대조)다.
 *
 * @see EditorCanvas
 * @see com.starpiece.typen.application.viewmodel.element.ElementTransformController.finishTransform
 */
@RunWith(AndroidJUnit4::class)
class EditorCanvasReleaseGateInstrumentedTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var shapeViewModel: ShapeViewModel
    private lateinit var imageViewModel: ImageViewModel
    private lateinit var layoutEngine: LayoutEngine
    private lateinit var recordingPipeline: RecordingRenderingPipeline
    private lateinit var recordingShapeRenderer: RecordingShapeRenderer

    private lateinit var s1: ShapeElement
    private lateinit var s2: ShapeElement
    private lateinit var image: ImageElement

    /**
     * 실 파이프라인을 조립하고 문서에 S1 · S2(겹치지 않는 두 도형) · 이미지 I 를
     * [EditorCommand.AddOverlay] 로 넣는다. VM 조립과 dispatch 모두 이 함수를 호출하는
     * `runOnUiThread` 블록 안에서 실행된다(함정 2).
     */
    private fun buildPipelineAndSeedOverlays() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val fontResolver = FontResolver(context.assets)
        val paintPool = PaintPool.measurement(fontResolver)
        val formulaFonts = object : FormulaFontIdentity { override val fontDigest: String = "instrumented-formula-font" }
        val textMeasurement = AndroidTextMeasurement(paintPool)
        val lineBreaker = LineBreaker(textMeasurement, formulaFonts)
        layoutEngine = LayoutEngineImpl(textMeasurement, lineBreaker, formulaFonts = formulaFonts, logger = NoOpLogger)
        val document = layoutEngine.layoutDocument(Document.createEmpty())

        val editorEngine = EditorEngineImpl(
            layoutEngine = layoutEngine,
            undoStack = DefaultUndoStack(bufferWindowMs = 0L),
            pageTranslation = DefaultElementPageTranslation()
        )
        val bodies = MemoryBodyStore()
        editorViewModel = EditorViewModel(editorEngine = editorEngine, initialDocument = document, initialBodies = bodies)
        shapeViewModel = ShapeViewModel(shapeEngine = ShapeEngineImpl(), editorViewModel = editorViewModel, placement = DefaultElementPagePlacement(), cropGeometry = DefaultImageCropGeometry(), pageTranslation = DefaultElementPageTranslation())
        imageViewModel = ImageViewModel(
            imageEngine = ImageEngineImpl(),
            editorViewModel = editorViewModel,
            contentResolver = context.contentResolver,
            imageIntake = BitmapImageIntake(),
            imageLodEncoder = BitmapImageLodEncoder(),
            placement = DefaultElementPagePlacement(),
            cropGeometry = DefaultImageCropGeometry()
        )

        val firstPageId: PageId = (editorViewModel.document.value.pages.first() as PermanentPage).id
        s1 = makeShapeElement(
            type = ShapeType.RECTANGLE,
            vertices = listOf(PointEMU(Emu(0L), Emu(0L)), PointEMU(Emu(200_000L), Emu(200_000L))),
            style = ShapeStyle.DEFAULT
        )
        s2 = makeShapeElement(
            type = ShapeType.RECTANGLE,
            vertices = listOf(PointEMU(Emu(400_000L), Emu(400_000L)), PointEMU(Emu(600_000L), Emu(600_000L))),
            style = ShapeStyle.DEFAULT
        )
        val imageKey = BodyKey.newMedia(MediaFormat.PNG)
        bodies.pin(imageKey, MediaBody(MediaBytes(byteArrayOf(1, 2, 3, 4))))
        image = ImageElement(
            id = ElementId.generate(),
            bounds = RectEMU(left = Emu(800_000L), top = Emu(800_000L), right = Emu(1_000_000L), bottom = Emu(1_100_000L)),
            zOrder = 0,
            body = imageKey,
            mimeType = "image/png",
            lod = ImageLod.Undecodable
        )
        editorViewModel.dispatch(
            EditorCommand.AddOverlay(EditorCommand.AddOverlay.Target.Page(firstPageId), s1)
        )
        editorViewModel.dispatch(
            EditorCommand.AddOverlay(EditorCommand.AddOverlay.Target.Page(firstPageId), s2)
        )
        editorViewModel.dispatch(
            EditorCommand.AddOverlay(EditorCommand.AddOverlay.Target.Page(firstPageId), image)
        )
    }

    @Before
    fun setUp() {
        composeTestRule.runOnUiThread { buildPipelineAndSeedOverlays() }

        recordingPipeline = RecordingRenderingPipeline()
        recordingShapeRenderer = RecordingShapeRenderer(ShapeRendererImpl())
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)

        composeTestRule.setContent {
            val document by editorViewModel.document.collectAsState()
            Box(modifier = Modifier.requiredSize(width = 800.dp, height = 1000.dp)) {
                // 편집 세션 — 기록 파이프라인 · 기록 도형 렌더러와 실 ViewModel · 실 이미지 렌더러(원본 비트맵 캐시)로 조립한다.
                val session = remember {
                    val bitmaps = ImageBitmapCache()
                    val controllers = ElementControllerSet(
                        shapeController = shapeViewModel.transformController,
                        imageController = imageViewModel.transformController,
                        hitTestOverlay = { pageId, point, isCandidate ->
                            layoutEngine.hitTestOverlay(editorViewModel.document.value, pageId, point, isCandidate)
                        },
                        onSelectShape = { shapeViewModel.selectShape(it) },
                        onSelectImage = { imageViewModel.selectImage(it) },
                        onDeselectShape = { shapeViewModel.deselectShape() },
                        onDeselectImage = { imageViewModel.deselectImage() }
                    )
                    EditorCanvasSession(
                        editorViewModel = editorViewModel,
                        handwritingViewModel = HandwritingViewModel(editorViewModel),
                        shapeViewModel = shapeViewModel,
                        imageViewModel = imageViewModel,
                        elementControllers = controllers,
                        lassoController = LassoSelectionController(
                            editorViewModel = editorViewModel,
                            elementControllers = controllers,
                            hitTestLasso = { _, _, _ -> emptyList() },
                            pageRect = { null },
                            scope = CoroutineScope(Dispatchers.Main.immediate),
                            placement = DefaultElementPagePlacement()
                        ),
                        collaborators = EditorCanvasCollaborators(
                            renderingPipeline = recordingPipeline,
                            layoutEngine = layoutEngine,
                            strokeRenderer = HandwritingRenderer(),
                            shapeRenderer = recordingShapeRenderer,
                            imageRenderer = ImageRendererImpl(bitmaps, cropGeometry = DefaultImageCropGeometry()),
                            screenOriginalBitmaps = bitmaps,
                            viewportCalculatorFor = { viewportManager },
                            inputCoordinateResolverFor = { viewportManager },
                        ),
                    )
                }
                val cursor = editorViewModel.cursor.value
                EditorCanvas(
                    session = session,
                    document = document,
                    cursor = cursor,
                    selection = Selection.collapsed(cursor),
                    composingRange = null,
                    inputMode = InputMode.TextInput,
                    imeSessionActive = true,
                    pageFlowAxis = PageFlowAxis.VERTICAL,
                    rotationSnapEnabled = true,
                    pen = CanvasPenState(
                        fingerAsPenEnabled = false,
                        penConfig = PenConfig.default(),
                        eraserTipConfig = PenConfig.default().withPenType(PenType.ERASER),
                        lassoKinds = LassoKind.entries.toSet()
                    ),
                    elementMenu = ElementMenuBinding(
                        request = null, actions = emptyList(), isActionEnabled = { true },
                        onDelete = {}, onCrop = {}, onReorder = {}, onDismiss = {}, onCut = {}, onCopy = {}
                    ),
                    lassoMenu = LassoMenuBinding(
                        onBundleAction = {}, onBundleDismiss = {}, pasteMenuAt = null, onPaste = {}, onPasteDismiss = {},
                        onLongPress = { _, _ -> }
                    ),
                    textMenu = TextMenuBinding(
                        request = null, actions = emptyList(), isActionEnabled = { true }, onAction = {}, onDismiss = {}
                    ),
                    input = CanvasInputCallbacks(
                        onTapDispatched = {}, onTapOutsidePage = {}, onSelectionChanging = {}, onTextSelectionDispatching = {},
                        onTextSelectionDispatched = {}, onFormulaTapped = {}
                    ),
                    viewportRequests = ViewportRequests(pageJump = null, reveal = null, hold = null, restoreAnchor = null),
                    viewportCallbacks = ViewportCallbacks(
                        onPageJumpHandled = {}, onRevealHandled = {}, onViewportHoldHandled = {},
                        onViewportAnchorProviderChanged = {}, onCurrentPageChanged = {}, onViewportAnchorCaptured = {},
                        onDocumentColorSnapshotProviderChanged = {}, imeShrinkPx = { 0 }
                    ),
                    modifier = Modifier.requiredSize(width = 800.dp, height = 1000.dp)
                )
            }
        }
        forceRedraw()
    }

    /** idle 대기 + 강제 draw(함정 3·7) — 마지막 재구성이 무효화한 draw 를 프레임 커밋까지 확정한다. */
    private fun forceRedraw() {
        composeTestRule.waitForIdle()
        composeTestRule.onRoot().captureToImage()
    }

    /** [recordingPipeline.lastSkip] 의 미기록 sentinel(null) 을 판정 전에 배제한다(함정 7). */
    private fun requireSkip(tag: String): Set<ElementId> {
        val value = recordingPipeline.lastSkip
        assertWithMessage("[전제] $tag 프레임의 draw 가 기록되지 않았다").that(value).isNotNull()
        return value!!
    }

    /** [recordingShapeRenderer.lastFrameDrewBody] 의 미기록 sentinel(null) 을 판정 전에 배제한다. */
    private fun requireBodyDrawn(tag: String): Boolean {
        val value = recordingShapeRenderer.lastFrameDrewBody
        assertWithMessage("[전제] $tag 프레임의 본체 draw 가 기록되지 않았다").that(value).isNotNull()
        return value!!
    }

    /**
     * G-S11-1 — same-page 이동 release.
     *
     * S1 선택 → 조작 중(`lastSkip == {S1}` · 본체 draw `true`, C-5 보존 — `[전제]`) → release. release
     * 블록 안에서 `documentVersion` 이 반환 직후 이미 1 증가했음을 확인한다(함정 2). release
     * 뒤에는 skip 이 비고 본체를 그리지 않는다.
     */
    @Test
    fun gS11_1_moveRelease_gateReturnsToCommittedCompositingOrder() {
        composeTestRule.runOnUiThread { shapeViewModel.selectShape(s1.id) }
        forceRedraw()

        composeTestRule.runOnUiThread {
            shapeViewModel.transformController.beginTransform()
            shapeViewModel.transformController.move(Emu(457_200L), Emu(0L))
        }
        forceRedraw()
        val skipDuringTransform = requireSkip("조작 중(G-S11-1)")
        val bodyDuringTransform = requireBodyDrawn("조작 중(G-S11-1)")

        var beforeVersion = 0L
        var versionRightAfterRelease = 0L
        composeTestRule.runOnUiThread {
            beforeVersion = editorViewModel.documentVersion.value
            shapeViewModel.transformController.finishTransform()
            versionRightAfterRelease = editorViewModel.documentVersion.value
        }
        val drawCountBeforeIdle = recordingPipeline.drawCount
        forceRedraw()
        val drawCountAfterIdle = recordingPipeline.drawCount
        val skipAfterRelease = requireSkip("release 뒤(G-S11-1)")
        val bodyAfterRelease = requireBodyDrawn("release 뒤(G-S11-1)")

        assertWithMessage("[전제] 조작 중 skip").that(skipDuringTransform).isEqualTo(setOf(s1.id))
        assertWithMessage("[전제] 조작 중 본체 draw").that(bodyDuringTransform).isTrue()
        assertWithMessage("[전제] release 반환 직후 커밋 반영")
            .that(versionRightAfterRelease).isEqualTo(beforeVersion + 1L)
        assertWithMessage("[전제] idle 뒤 draw 재발생")
            .that(drawCountAfterIdle).isGreaterThan(drawCountBeforeIdle)

        assertWithMessage("[놓은 뒤 잔류] skip").that(skipAfterRelease).isEqualTo(emptySet<ElementId>())
        assertWithMessage("[놓은 뒤 잔류] 본체 draw").that(bodyAfterRelease).isFalse()
    }

    /**
     * G-S11-2 — 무변경 crop 커밋.
     *
     * 이미지 I 선택 → crop 세션 진입(`lastSkip == {I}`, C-5 crop 보존 — `[전제]`) → 무변경 커밋. 이
     * 시나리오는 dispatch 를 내지 않으므로(변경 없음), 게이트 해제가 mode 전이 자체(SELECTED
     * 복귀)에서 오는지를 별도로 확인한다 — skip 은 [ImageViewModel] 의 mode 만으로 산출된다는 사실이 이
     * 시나리오가 보이는 것이다.
     */
    @Test
    fun gS11_2_cropCommitWithoutChange_gateReturnsToCommittedCompositingOrder() {
        composeTestRule.runOnUiThread { imageViewModel.selectImage(image.id) }
        forceRedraw()

        composeTestRule.runOnUiThread { imageViewModel.beginImageCrop() }
        forceRedraw()
        val skipDuringCrop = requireSkip("crop 세션 중(G-S11-2)")

        composeTestRule.runOnUiThread { imageViewModel.commitImageCrop() }
        forceRedraw()
        val skipAfterCommit = requireSkip("crop 커밋 뒤(G-S11-2)")

        assertWithMessage("[전제] crop 세션 중 skip").that(skipDuringCrop).isEqualTo(setOf(image.id))
        assertWithMessage("[놓은 뒤 잔류] skip")
            .that(skipAfterCommit).isEqualTo(emptySet<ElementId>())
    }

    /**
     * G-S11-3 — 조작 취소(cancelTransform).
     *
     * dispatch 없는 종료(MOVING → SELECTED)에서도 게이트가 같은 값(mode)만으로 즉시 풀린다.
     */
    @Test
    fun gS11_3_moveCancel_gateReturnsToCommittedCompositingOrder() {
        composeTestRule.runOnUiThread { shapeViewModel.selectShape(s1.id) }
        forceRedraw()

        composeTestRule.runOnUiThread {
            shapeViewModel.transformController.beginTransform()
            shapeViewModel.transformController.move(Emu(457_200L), Emu(0L))
        }
        forceRedraw()
        val skipDuringTransform = requireSkip("조작 중(G-S11-3)")

        composeTestRule.runOnUiThread { shapeViewModel.transformController.cancelTransform() }
        forceRedraw()
        val skipAfterCancel = requireSkip("취소 뒤(G-S11-3)")

        assertWithMessage("[전제] 조작 중 skip").that(skipDuringTransform).isEqualTo(setOf(s1.id))
        assertWithMessage("[놓은 뒤 잔류] skip")
            .that(skipAfterCancel).isEqualTo(emptySet<ElementId>())
    }

    /**
     * G-S11-4 — release 뒤 SELECTED→SELECTED 동값 전이(다른 element 재선택).
     *
     * S1 을 조작 중(`lastSkip == {S1}` — `[전제]`, 함정 6)으로 올린 뒤 release 하고, release 와
     * 재선택 사이에는 판정하지 않은 채 곧바로 S2 를 선택한다 — mode 가 SELECTED 에서 SELECTED 로
     * 옮기며 값이 바뀌지 않는 전이에서도, 대기 상태를 두지 않는 게이트는 값이 이미 false 인 채로
     * 유지된다.
     */
    @Test
    fun gS11_4_selectAnotherElementAfterRelease_gateStaysOff() {
        composeTestRule.runOnUiThread { shapeViewModel.selectShape(s1.id) }
        forceRedraw()
        composeTestRule.runOnUiThread {
            shapeViewModel.transformController.beginTransform()
            shapeViewModel.transformController.move(Emu(457_200L), Emu(0L))
        }
        forceRedraw()
        val skipDuringTransform = requireSkip("조작 중(G-S11-4)")
        composeTestRule.runOnUiThread { shapeViewModel.transformController.finishTransform() }
        forceRedraw()

        composeTestRule.runOnUiThread { shapeViewModel.selectShape(s2.id) }
        forceRedraw()
        val skipAfterReselect = requireSkip("재선택 뒤(G-S11-4)")

        assertWithMessage("[전제] 조작 중 skip").that(skipDuringTransform).isEqualTo(setOf(s1.id))
        assertWithMessage("[놓은 뒤 잔류] skip")
            .that(skipAfterReselect).isEqualTo(emptySet<ElementId>())
    }

    /**
     * L-S11-1 — 조작 중 상승 유지(대조, C-5).
     *
     * S1 선택 → begin → move 뒤 release 하지 않고 조작 중 값만 본다 — skip 이 선택 id 하나를 담고
     * 조작 layer 가 본체를 그린다. 수정 전후 모두 성립해야 하는 대조이므로 판정 단언이 없다.
     */
    @Test
    fun lS11_1_duringMove_gateRaisedAndBodyDrawn() {
        composeTestRule.runOnUiThread { shapeViewModel.selectShape(s1.id) }
        forceRedraw()

        composeTestRule.runOnUiThread {
            shapeViewModel.transformController.beginTransform()
            shapeViewModel.transformController.move(Emu(457_200L), Emu(0L))
        }
        forceRedraw()
        val skip = requireSkip("조작 중(L-S11-1)")
        val bodyDrawn = requireBodyDrawn("조작 중(L-S11-1)")

        assertWithMessage("조작 중 skip").that(skip).isEqualTo(setOf(s1.id))
        assertWithMessage("조작 중 본체 draw").that(bodyDrawn).isTrue()
    }

    /**
     * L-S11-2 — crop 세션 중 상승 유지(대조, C-5 crop).
     *
     * 이미지 I 선택 → crop 세션 진입 뒤 커밋하지 않고 세션 중 값만 본다 — skip 이 I 하나를 담는다.
     * 수정 전후 모두 성립해야 하는 대조이므로 판정 단언이 없다.
     */
    @Test
    fun lS11_2_duringCropSession_gateRaised() {
        composeTestRule.runOnUiThread { imageViewModel.selectImage(image.id) }
        forceRedraw()

        composeTestRule.runOnUiThread { imageViewModel.beginImageCrop() }
        forceRedraw()
        val skip = requireSkip("crop 세션 중(L-S11-2)")

        assertWithMessage("crop 세션 중 skip").that(skip).isEqualTo(setOf(image.id))
    }

    /**
     * L-S11-3 — 무이동 release(대조).
     *
     * select → begin → move 없이 곧바로 finish —
     * [com.starpiece.typen.application.viewmodel.element.ElementTransformController.finishTransform]
     * 의 `transformed = false` 분기(mode 가 SELECTED 를 벗어난 적이 없음)라 dispatch 가 없다.
     * skip·본체 모두 애초에 켜지지 않았어야 한다.
     */
    @Test
    fun lS11_3_releaseWithoutMove_gateNeverTurnsOn() {
        composeTestRule.runOnUiThread { shapeViewModel.selectShape(s1.id) }
        forceRedraw()

        composeTestRule.runOnUiThread {
            shapeViewModel.transformController.beginTransform()
            shapeViewModel.transformController.finishTransform()
        }
        forceRedraw()
        val skip = requireSkip("무이동 release(L-S11-3)")
        val bodyDrawn = requireBodyDrawn("무이동 release(L-S11-3)")

        assertWithMessage("skip").that(skip).isEqualTo(emptySet<ElementId>())
        assertWithMessage("본체 draw").that(bodyDrawn).isFalse()
    }
}

/**
 * [RenderingPipeline] 의 기록형 구현 — 실제로는 그리지 않고, [renderViewport] 호출마다 받은
 * `skipElementIds` 와 호출 횟수만 기록한다.
 *
 * [lastSkip] 의 초기값은 `null`(미기록 sentinel)이다 — draw 가 한 번도 일어나지 않았을 때
 * `emptySet()` 을 기본값으로 두면 "놓은 뒤 빈 집합" 판정이 draw 부재와 구별되지 않는다(함정 7).
 */
private class RecordingRenderingPipeline : RenderingPipeline {

    @Volatile
    var drawCount: Int = 0

    @Volatile
    var lastSkip: Set<ElementId>? = null

    override fun renderPage(
        canvas: Canvas,
        document: Document,
        page: com.starpiece.typen.document.model.Page,
        mediaContext: RenderMediaContext
    ) {
        // 본 가드는 renderViewport 경로만 관측한다 — 전체 페이지 강제 출력 경로는 미사용.
    }

    override fun renderViewport(
        canvas: Canvas,
        document: Document,
        viewportPages: List<PageViewport>,
        mediaContext: RenderMediaContext,
        skipElementIds: Set<ElementId>
    ) {
        drawCount++
        lastSkip = skipElementIds
    }
}

/**
 * [ShapeRenderer] 의 기록형 구현 — 실 [ShapeRendererImpl] 에 렌더링을 위임하면서, 한 draw 프레임
 * 안에서 [render] 가 [renderHandles] 보다 먼저 불렸는지(=본체가 그려졌는지)만 별도로 기록한다.
 *
 * [ShapeLayer] 의 `drawShapeLayerContent` 는 draw 마다 `render(조건부) → renderHandles` 순서로
 * 부른다 — [renderHandles] 호출을 프레임 경계로 삼아 그 직전 [render] 호출 여부를
 * [lastFrameDrewBody] 로 확정하고 다음 프레임을 위해 리셋한다.
 *
 * [lastFrameDrewBody] 의 초기값도 `null`(미기록 sentinel)이다(함정 7). 되돌림 강조 레이어 등
 * 다른 소비자는 본 가드의 시나리오에서 부르지 않으므로 프레임 경계 가정이 깨지지 않는다.
 */
private class RecordingShapeRenderer(private val delegate: ShapeRenderer) : ShapeRenderer {

    @Volatile
    var lastFrameDrewBody: Boolean? = null

    @Volatile
    private var bodyInFrame: Boolean = false

    override fun render(
        canvas: Canvas,
        element: ShapeElement,
        mediaContext: RenderMediaContext,
        strokeWidthMarginPt: Pt
    ) {
        bodyInFrame = true
        delegate.render(canvas, element, mediaContext, Pt(strokeWidthMarginPt.value))
    }

    override fun renderLiveShape(
        canvas: Canvas,
        type: ShapeType,
        start: PointEMU,
        end: PointEMU,
        style: ShapeStyle,
        mediaContext: RenderMediaContext
    ) {
        delegate.renderLiveShape(canvas, type, start, end, style, mediaContext)
    }

    override fun renderHandles(
        canvas: Canvas,
        element: ShapeElement,
        chrome: ResolvedHandleChrome,
        mediaContext: RenderMediaContext
    ) {
        lastFrameDrewBody = bodyInFrame
        bodyInFrame = false
        delegate.renderHandles(canvas, element, chrome, mediaContext)
    }

    override fun invalidatePath(id: ElementId) {
        delegate.invalidatePath(id)
    }
}
