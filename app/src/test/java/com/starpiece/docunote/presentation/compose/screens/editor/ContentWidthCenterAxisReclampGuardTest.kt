package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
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
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngineImpl
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.presentation.compose.screens.EditorCanvas
import com.starpiece.docunote.presentation.compose.screens.EditorCanvasTestTags
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import com.starpiece.docunote.presentation.rendering.fixtures.NoOpRenderingPipeline
import io.mockk.mockk
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.docunote.TestBodies

/**
 * 문서 최대 폭이 바뀐 확대 상태에서 가로 중심축을 고정하는 재-clamp 보정(`EditorCanvas` 의 재-clamp
 * write effect 안 `constrainTransformKeepingCenterAxis` 분기)을 검증하는 guard-first compose 가드.
 *
 * # 조립 경계·오라클 규율
 *
 * [DocumentShrinkReclampGuardTest] 의 "중간 조립"(`cursor = null` 로 [EditorInputLayer]
 * [com.starpiece.docunote.presentation.compose.screens.layers.EditorInputLayer] 미호스팅) +
 * "real-node oracle"(post-fix 기대값은 [ViewportManagerImpl] 의 손계산 리터럴 — 검증 대상 effect
 * 가 호출하는 함수를 테스트가 재호출해 기대값을 만들지 않는다) 규율을 그대로 승계한다.
 *
 * # userHasTransformed 래치
 *
 * 기존 center effect(`EditorCanvas.kt` `LaunchedEffect(Unit)`+`snapshotFlow`)는 폭 변화에도
 * 재발화한다(`!userHasTransformed` 게이트). 검증 대상은 그 effect 가 아니라 재-clamp effect 이므로,
 * 본 단언 leg·높이 변경 leg·Undo 복귀 leg·문서 전환 leg 는 `pageJumpRequest` 로 1 회 점프해
 * `userHasTransformed = true` 를 래치한 뒤에만 폭·높이를 dispatch 한다 — 래치 없이 변경하면 기존
 * center effect 가 재발화해 재-clamp effect 유무와 무관하게 항상 올바른 값이 나와(vacuous) 가드가
 * 무의미해진다. 래치 없는 leg 는 의도적으로 래치를 생략한 인접 대조 leg 다.
 *
 * # 픽스처 — regime (b) 진입
 *
 * pinch 없이 확대 상태(pan-clamp regime)를 만들려면 fit 이 `MIN_SCALE`(0.25) 에 걸리는 폭이
 * 필요하다 — viewport 1000×1200, page0 6000×900px, page1 2000×900px 이면 widthFit =
 * 0.92·1000/6000 ≈ 0.1533 < heightFit(0.92·1200/900 ≈ 1.2267) 이 binding 이고 `MIN_SCALE`(0.25)
 * 로 clamp 된다. 이 scale 에서 `centered` offsetX = (6000−1000)/2 = 2500, `constrainTransform`
 * pan-clamp 범위는 pivotX=500 · 교차축 여유 m = 0.12·1000 = 120 기준
 * `[1500 − 120/0.25, 6000 − 2500 + 120/0.25]` = [1020, 3980] — 2500 은 그 안이라 항등 통과한다(전제).
 *
 * page0 폭을 8000px 로 넓히면 문서 최대 폭이 8000 이 되어 pan-clamp 상한만 8000−2500+480=5980 으로
 * 늘어난다(하한은 pivot 항과 여유 항이라 폭과 무관하게 1020 유지). 보정 없이 clamp 만 하면 옛 offsetX(2500)
 * 가 새 범위 [1020, 5980] 안이라 그대로 유지되지만(회귀 — 좁아진 상대 위치로 왼쪽에 치우침), 중심축
 * 보정은 반-차 (8000−6000)/2=1000 을 먼저 더해 3500 으로 옮긴 뒤 clamp 한다(여전히 범위 안).
 *
 * CONTENT_ANCHOR 의 `localToRoot` 스크린 X 는 `screenX = -offsetX·scale + pivotX·(1-scale)` 이다
 * (scale=0.25, pivotX=500) — offsetX=2500 → screenX=-250, offsetX=3500 → screenX=-500.
 *
 * # pre-fix RED
 *
 * 본 단언 leg(래치 후 최대 폭 확장)는 재-clamp effect 에 중심축 보정 분기가 없는 pre-fix HEAD 에서
 * RED 로 실측되었다 — 보정 없이 clamp 만 하면 옛 offsetX(2500, screenX=-250)에 고착되어 기대
 * 리터럴(3500, screenX=-500)과 250px 어긋난다. 래치 없는 leg·높이 변경 leg·Undo 복귀 leg 는
 * pre-fix 에도 GREEN 인 인접 대조 leg 다(각 구획 주석 참조). 문서 전환 leg 는 보정 분기가 생긴 뒤에
 * 직전 폭 보관소의 문서별 seed 가 빠지는 회귀를 판별한다.
 *
 * @see DocumentShrinkReclampGuardTest
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class ContentWidthCenterAxisReclampGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /** dpi=160 (mdpi, `@Config` 에 qualifiers 미지정 시 기본 density=1.0) 환산 — 1 px = 914_400/160 EMU. */
    private val emuPerPx = 5_715L

    private val positionCalculator = mockk<PositionCalculator>(relaxed = true)

    private val viewportWidthPx = 1000f
    private val viewportHeightPx = 1200f
    private val wideWidthPx = 6_000
    private val narrowWidthPx = 2_000
    private val pageHeightPx = 900
    private val expandedWidthPx = 8_000

    // scale·pivot·clamp 손계산(전제 — KDoc "픽스처" 문단).
    private val scale = 0.25f
    private val pivotX = viewportWidthPx / 2f
    private val centeredOffsetX = (wideWidthPx - viewportWidthPx) / 2f // 2500

    // ============================================================
    // 본 단언 — 래치 후 최대 폭 확장: 중심축 보정이 발화해 offsetX 가 새 중심값(3500)으로 이동한다.
    // ============================================================

    @Test
    fun `래치 후 최대 폭이 확장되면 offsetX 가 새 중심값으로 보정된다`() {
        val document = buildTwoPageDocument(wideWidthPx, narrowWidthPx, pageHeightPx)
        val editorViewModel = newEditorViewModel(document)
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)

        var pageJumpRequest by mutableStateOf<PageId?>(null)
        composeTestRule.setContent {
            val doc by editorViewModel.document.collectAsState()
            Box(Modifier.requiredSize(width = viewportWidthPx.dp, height = viewportHeightPx.dp)) {
                EditorCanvas(
                    document = doc,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculatorFor = { viewportManager },
                    inputCoordinateResolverFor = { viewportManager },
                    positionCalculator = positionCalculator,
                    handwritingViewModel = null,
                    cursor = null,
                    editorViewModel = editorViewModel,
                    layoutEngine = null,
                    pageJumpRequest = pageJumpRequest,
                    onPageJumpHandled = { pageJumpRequest = null }
                )
            }
        }
        composeTestRule.waitForIdle()

        // userHasTransformed 래치 — 첫 페이지로 점프(offsetX·scale 은 보존, offsetY 만 바뀐다).
        pageJumpRequest = document.pages.first().id
        composeTestRule.waitForIdle()

        val viewportRootX = viewportBoxRoot(composeTestRule).x
        val expectedRootXBeforeExpand = viewportRootX + (-centeredOffsetX * scale + pivotX * (1f - scale))
        val actualRootXBeforeExpand = contentAnchorRoot(composeTestRule).x
        assertWithMessage(
            "전제 — 확장 전 offsetX 손계산(2500, scale=0.25)이 실측과 어긋난다 (기대 rootX=" +
                "$expectedRootXBeforeExpand, 실측=$actualRootXBeforeExpand) — 이후 본 단언의 새 " +
                "중심값(3500)과 구별되지 않으면 이 가드는 무의미해진다."
        ).that(actualRootXBeforeExpand.toDouble()).isWithin(1.0).of(expectedRootXBeforeExpand.toDouble())

        val page0 = document.pages.first() as PermanentPage
        editorViewModel.dispatch(
            EditorCommand.ApplyPageSettings(
                pageId = page0.id,
                pageSettings = page0.pageSettings.copy(
                    pageSize = PageSize(
                        widthEmu = expandedWidthPx.toLong() * emuPerPx,
                        heightEmu = pageHeightPx.toLong() * emuPerPx
                    )
                )
            )
        )
        composeTestRule.waitForIdle()

        // 본 단언 — 중심축 보정된 offsetX(3500)로 이동: screenX = -3500*0.25 + 500*0.75 = -500.
        val expectedOffsetXAfterExpand = 3_500f
        val expectedRootXAfterExpand = viewportRootX +
            (-expectedOffsetXAfterExpand * scale + pivotX * (1f - scale))
        val actualRootXAfterExpand = contentAnchorRoot(composeTestRule).x

        assertWithMessage(
            "본 단언 — 최대 폭 확장 후 CONTENT_ANCHOR root X 가 중심축 보정값(offsetX=3500, rootX=" +
                "$expectedRootXAfterExpand) 으로 이동하지 않았다 (실측=$actualRootXAfterExpand) — " +
                "중심축 보정 부재 시 옛 offsetX(2500)에 고착된다(새 clamp 범위 [1020, 5980] 안이라 " +
                "clamp 만으로는 걸러지지 않는다)."
        ).that(actualRootXAfterExpand.toDouble()).isWithin(1.0).of(expectedRootXAfterExpand.toDouble())
    }

    // ============================================================
    // 인접 대조 — 래치 없이 같은 폭 변화: 기존 center effect 가 재-fit 해 같은 결과(3500)에 도달한다.
    //   보정 술어의 래치 조건이 빠지면(이중 적용) 재-fit 3500 위에 보정 +1000 이 겹쳐 4500
    //   (screenX=-750)이 되어 RED 가 된다 — 단 이 판별은 center effect 가 재-clamp effect 보다 먼저
    //   쓰는 실행 순서에서만 성립한다(반대 순서면 보정 뒤 재-fit 이 덮어써 GREEN). 실행 순서와
    //   무관한 봉인은 ContentWidthReclampDecisionTest 의 "사용자 변형 상태가 아니면 false" 행이 진다.
    // ============================================================

    @Test
    fun `래치 없이 최대 폭이 확장되면 기존 center effect 재-fit 으로 같은 중심값에 도달한다`() {
        val document = buildTwoPageDocument(wideWidthPx, narrowWidthPx, pageHeightPx)
        val editorViewModel = newEditorViewModel(document)
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)

        composeTestRule.setContent {
            val doc by editorViewModel.document.collectAsState()
            Box(Modifier.requiredSize(width = viewportWidthPx.dp, height = viewportHeightPx.dp)) {
                EditorCanvas(
                    document = doc,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculatorFor = { viewportManager },
                    inputCoordinateResolverFor = { viewportManager },
                    positionCalculator = positionCalculator,
                    handwritingViewModel = null,
                    cursor = null,
                    editorViewModel = editorViewModel,
                    layoutEngine = null
                )
            }
        }
        composeTestRule.waitForIdle()

        val viewportRootX = viewportBoxRoot(composeTestRule).x

        // 래치 없음(userHasTransformed=false 유지) — page0 폭 확장.
        val page0 = document.pages.first() as PermanentPage
        editorViewModel.dispatch(
            EditorCommand.ApplyPageSettings(
                pageId = page0.id,
                pageSettings = page0.pageSettings.copy(
                    pageSize = PageSize(
                        widthEmu = expandedWidthPx.toLong() * emuPerPx,
                        heightEmu = pageHeightPx.toLong() * emuPerPx
                    )
                )
            )
        )
        composeTestRule.waitForIdle()

        // 기존 center effect 가 재-fit + 재-center 해 새 폭(8000) 기준 centered offsetX = 3500 을
        //   산출한다(같은 scale=0.25, 여전히 MIN_SCALE 걸림) — screenX = -500.
        val expectedOffsetXAfterExpand = 3_500f
        val expectedRootXAfterExpand = viewportRootX +
            (-expectedOffsetXAfterExpand * scale + pivotX * (1f - scale))
        val actualRootXAfterExpand = contentAnchorRoot(composeTestRule).x

        assertWithMessage(
            "인접 대조 — 래치 없는 최대 폭 확장 후 CONTENT_ANCHOR root X 가 재-fit 중심값(rootX=" +
                "$expectedRootXAfterExpand) 과 다르다 (실측=$actualRootXAfterExpand)"
        ).that(actualRootXAfterExpand.toDouble()).isWithin(1.0).of(expectedRootXAfterExpand.toDouble())
    }

    // ============================================================
    // 인접 대조 — 래치 후 높이만 변경: 폭 불변이라 보정이 발화하지 않는다.
    // ============================================================

    @Test
    fun `래치 후 page1 높이만 바뀌면 폭 불변이라 offsetX 는 무변경이다`() {
        val document = buildTwoPageDocument(wideWidthPx, narrowWidthPx, pageHeightPx)
        val editorViewModel = newEditorViewModel(document)
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)

        var pageJumpRequest by mutableStateOf<PageId?>(null)
        composeTestRule.setContent {
            val doc by editorViewModel.document.collectAsState()
            Box(Modifier.requiredSize(width = viewportWidthPx.dp, height = viewportHeightPx.dp)) {
                EditorCanvas(
                    document = doc,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculatorFor = { viewportManager },
                    inputCoordinateResolverFor = { viewportManager },
                    positionCalculator = positionCalculator,
                    handwritingViewModel = null,
                    cursor = null,
                    editorViewModel = editorViewModel,
                    layoutEngine = null,
                    pageJumpRequest = pageJumpRequest,
                    onPageJumpHandled = { pageJumpRequest = null }
                )
            }
        }
        composeTestRule.waitForIdle()

        pageJumpRequest = document.pages.first().id
        composeTestRule.waitForIdle()

        val viewportRootX = viewportBoxRoot(composeTestRule).x
        val expectedRootX = viewportRootX + (-centeredOffsetX * scale + pivotX * (1f - scale))

        val page1 = document.pages[1] as PermanentPage
        editorViewModel.dispatch(
            EditorCommand.ApplyPageSettings(
                pageId = page1.id,
                pageSettings = page1.pageSettings.copy(
                    pageSize = PageSize(
                        widthEmu = narrowWidthPx.toLong() * emuPerPx,
                        heightEmu = (pageHeightPx + 300).toLong() * emuPerPx
                    )
                )
            )
        )
        composeTestRule.waitForIdle()

        val actualRootX = contentAnchorRoot(composeTestRule).x
        assertWithMessage(
            "인접 대조 — page1 높이만 변경(폭 불변) 후 CONTENT_ANCHOR root X 가 무변경(rootX=" +
                "$expectedRootX) 이 아니다 (실측=$actualRootX) — 폭이 안 바뀌었으므로 중심축 보정은 " +
                "발화하지 않아야 한다."
        ).that(actualRootX.toDouble()).isWithin(1.0).of(expectedRootX.toDouble())
    }

    // ============================================================
    // 인접 대조(대칭 봉인) — 래치 → 확장 → Undo: 대칭 복귀로 옛 중심값(2500)으로 돌아온다.
    // ============================================================

    @Test
    fun `래치 후 확장했다가 Undo 하면 대칭 복귀로 옛 중심값으로 돌아온다`() {
        val document = buildTwoPageDocument(wideWidthPx, narrowWidthPx, pageHeightPx)
        val editorViewModel = newEditorViewModel(document)
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)

        var pageJumpRequest by mutableStateOf<PageId?>(null)
        composeTestRule.setContent {
            val doc by editorViewModel.document.collectAsState()
            Box(Modifier.requiredSize(width = viewportWidthPx.dp, height = viewportHeightPx.dp)) {
                EditorCanvas(
                    document = doc,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculatorFor = { viewportManager },
                    inputCoordinateResolverFor = { viewportManager },
                    positionCalculator = positionCalculator,
                    handwritingViewModel = null,
                    cursor = null,
                    editorViewModel = editorViewModel,
                    layoutEngine = null,
                    pageJumpRequest = pageJumpRequest,
                    onPageJumpHandled = { pageJumpRequest = null }
                )
            }
        }
        composeTestRule.waitForIdle()

        pageJumpRequest = document.pages.first().id
        composeTestRule.waitForIdle()

        val viewportRootX = viewportBoxRoot(composeTestRule).x

        val page0 = document.pages.first() as PermanentPage
        editorViewModel.dispatch(
            EditorCommand.ApplyPageSettings(
                pageId = page0.id,
                pageSettings = page0.pageSettings.copy(
                    pageSize = PageSize(
                        widthEmu = expandedWidthPx.toLong() * emuPerPx,
                        heightEmu = pageHeightPx.toLong() * emuPerPx
                    )
                )
            )
        )
        composeTestRule.waitForIdle()

        editorViewModel.dispatch(EditorCommand.Undo)
        composeTestRule.waitForIdle()

        // 전제 — Undo 후 page0 폭이 원래(6000px = 34,290,000 EMU)로 복귀했다. 복귀하지 않으면 이
        //   leg 는 무의미하다.
        val revertedWidthEmu = (document.pages.first() as PermanentPage).pageSettings.pageSize.widthEmu
        val restoredWidthEmu = editorViewModel.document.value.pages.first().pageSettings.pageSize.widthEmu
        assertWithMessage(
            "전제 — Undo 후 page0 폭이 원래값($revertedWidthEmu EMU)으로 복귀하지 않았다 (실측=" +
                "$restoredWidthEmu EMU)"
        ).that(restoredWidthEmu).isEqualTo(revertedWidthEmu)

        // 본 단언 — 대칭 복귀: 확장(2500→3500) 뒤 Undo 로 인한 축소(8000→6000)도 같은 보정 식을
        //   거쳐 3500-1000=2500 으로 되돌아온다. screenX = -2500*0.25+375 = -250.
        val expectedRootXAfterUndo = viewportRootX + (-centeredOffsetX * scale + pivotX * (1f - scale))
        val actualRootXAfterUndo = contentAnchorRoot(composeTestRule).x

        assertWithMessage(
            "인접 대조(대칭 봉인) — 확장 후 Undo 뒤 CONTENT_ANCHOR root X 가 옛 중심값(rootX=" +
                "$expectedRootXAfterUndo) 으로 복귀하지 않았다 (실측=$actualRootXAfterUndo)"
        ).that(actualRootXAfterUndo.toDouble()).isWithin(1.0).of(expectedRootXAfterUndo.toDouble())
    }

    // ============================================================
    // 문서 전환 — 높이·폭이 같은 두 문서 A→B 전환 뒤 B 에서 래치·폭 확장: 보정이 B 기준으로 발화한다.
    //   두 문서의 기하가 같으면 전환 프레임에 재-clamp effect 가 재발화하지 않는다. 직전 폭
    //   보관소가 문서마다 새로 seed 되지 않으면(문서 키 없는 보관소는 A 의 스냅숏을, null seed 는
    //   빈 스냅숏을 들고 있어) B 의 첫 폭 변화에서 술어가 false 가 되어 보정이 한 번 누락된다 —
    //   offsetX 가 2500(screenX=-250)에 고착.
    // ============================================================

    @Test
    fun `같은 기하의 문서로 전환한 뒤 래치 후 최대 폭이 확장되면 새 문서 기준으로 보정된다`() {
        val documentA = buildTwoPageDocument(wideWidthPx, narrowWidthPx, pageHeightPx)
        val documentB = buildTwoPageDocument(wideWidthPx, narrowWidthPx, pageHeightPx)
        val editorViewModelA = newEditorViewModel(documentA)
        val editorViewModelB = newEditorViewModel(documentB)
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)

        var activeViewModel by mutableStateOf(editorViewModelA)
        var pageJumpRequest by mutableStateOf<PageId?>(null)
        composeTestRule.setContent {
            val doc by activeViewModel.document.collectAsState()
            Box(Modifier.requiredSize(width = viewportWidthPx.dp, height = viewportHeightPx.dp)) {
                EditorCanvas(
                    document = doc,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculatorFor = { viewportManager },
                    inputCoordinateResolverFor = { viewportManager },
                    positionCalculator = positionCalculator,
                    handwritingViewModel = null,
                    cursor = null,
                    editorViewModel = activeViewModel,
                    layoutEngine = null,
                    pageJumpRequest = pageJumpRequest,
                    onPageJumpHandled = { pageJumpRequest = null }
                )
            }
        }
        composeTestRule.waitForIdle()

        // A → B 전환(같은 높이·폭) 후 B 에서 래치.
        activeViewModel = editorViewModelB
        composeTestRule.waitForIdle()
        pageJumpRequest = documentB.pages.first().id
        composeTestRule.waitForIdle()

        val viewportRootX = viewportBoxRoot(composeTestRule).x
        val expectedRootXBeforeExpand = viewportRootX + (-centeredOffsetX * scale + pivotX * (1f - scale))
        val actualRootXBeforeExpand = contentAnchorRoot(composeTestRule).x
        assertWithMessage(
            "전제 — 문서 B 전환·래치 후 offsetX 가 B 의 fit 중앙값(2500)이 아니다 (기대 rootX=" +
                "$expectedRootXBeforeExpand, 실측=$actualRootXBeforeExpand)"
        ).that(actualRootXBeforeExpand.toDouble()).isWithin(1.0).of(expectedRootXBeforeExpand.toDouble())

        val pageB0 = documentB.pages.first() as PermanentPage
        editorViewModelB.dispatch(
            EditorCommand.ApplyPageSettings(
                pageId = pageB0.id,
                pageSettings = pageB0.pageSettings.copy(
                    pageSize = PageSize(
                        widthEmu = expandedWidthPx.toLong() * emuPerPx,
                        heightEmu = pageHeightPx.toLong() * emuPerPx
                    )
                )
            )
        )
        composeTestRule.waitForIdle()

        // 본 단언 — B 기준 중심축 보정 offsetX 3500: screenX = -3500*0.25 + 500*0.75 = -500.
        val expectedOffsetXAfterExpand = 3_500f
        val expectedRootXAfterExpand = viewportRootX +
            (-expectedOffsetXAfterExpand * scale + pivotX * (1f - scale))
        val actualRootXAfterExpand = contentAnchorRoot(composeTestRule).x
        assertWithMessage(
            "문서 전환 뒤 B 의 최대 폭 확장에서 중심축 보정(offsetX=3500, rootX=" +
                "$expectedRootXAfterExpand)이 발화하지 않았다 (실측=$actualRootXAfterExpand) — 직전 폭 " +
                "보관소의 문서별 seed 누락이면 옛 offsetX(2500)에 고착된다."
        ).that(actualRootXAfterExpand.toDouble()).isWithin(1.0).of(expectedRootXAfterExpand.toDouble())
    }

    // ============================================================
    // 하네스 helper
    // ============================================================

    private fun newRealLayoutEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L),
        cacheConfig = LayoutCacheConfig.default()
    )

    private fun newEditorViewModel(document: Document): EditorViewModel {
        val engine = EditorEngineImpl(layoutEngine = newRealLayoutEngine())
        return EditorViewModel(editorEngine = engine, initialDocument = document, initialBodies = TestBodies.store)
    }

    private fun buildPermanentPage(widthPx: Int, heightPx: Int): PermanentPage {
        val run = Run(id = RunId.generate(), text = "", format = SimpleTextFormat().toTextFormat())
        val paragraph = Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = listOf(run))
        return PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize(
                    widthEmu = widthPx.toLong() * emuPerPx,
                    heightEmu = heightPx.toLong() * emuPerPx
                ),
                margins = PageMargins(left = 0L, top = 0L, right = 0L, bottom = 0L)
            ),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
    }

    private fun buildTwoPageDocument(widthPx0: Int, widthPx1: Int, heightPx: Int): Document = Document(
        id = DocumentId.generate(),
        pages = listOf(
            buildPermanentPage(widthPx0, heightPx),
            buildPermanentPage(widthPx1, heightPx)
        ),
        metadata = null
    )

    private fun contentAnchorRoot(rule: ComposeContentTestRule): Offset = rule
        .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
        .fetchSemanticsNode().layoutInfo.coordinates.localToRoot(Offset.Zero)

    private fun viewportBoxRoot(rule: ComposeContentTestRule): Offset = rule
        .onNodeWithTag(EditorCanvasTestTags.VIEWPORT_BOX)
        .fetchSemanticsNode().layoutInfo.coordinates.localToRoot(Offset.Zero)
}
