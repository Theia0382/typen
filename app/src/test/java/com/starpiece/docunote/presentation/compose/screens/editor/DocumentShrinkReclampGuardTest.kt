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
import androidx.compose.ui.unit.IntSize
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
 * DOCUNOTE-264 P5 재-clamp compose 가드 — 문서·viewport 기하 변화가 [EditorCanvas] 의 재-clamp
 * write effect(`presentation/compose/screens/EditorCanvas.kt` 의 `constrainTransform` 직접
 * 호출 [androidx.compose.runtime.LaunchedEffect])를 통해 transform 을 새 clamp 밴드로 정합시키는지
 * 검증하는 guard-first compose 가드 (AC2, §3.8-3 ②).
 *
 * # 조립 경계 — "중간 조립"
 *
 * `EditorScreenHost`(Koin 전체 그래프)도, `handwritingViewModel`/`cursor` 모두 non-null 인 완전
 * 조립도 아니다. `editorViewModel` 만 non-null(실물)로 두고 `handwritingViewModel`/`cursor` 는
 * null 로 둔다 — `EditorCanvas` 의 [EditorInputLayer][com.starpiece.docunote.presentation.compose.screens.layers.EditorInputLayer]
 * 호스팅 게이트가 3-파라미터(`handwritingViewModel`/`cursor`/`editorViewModel`) 동시 non-null
 * 이므로(`EditorCanvas.kt:1203`), `cursor = null` 만으로 그 Layer 가 미호스팅되어
 * [DocumentGrowthPanGuardTest] 가 규율한 `pointerInput` 지연 기동·미재시작 제약(4-key stale
 * closure)을 원천 회피한다 — 이 가드는 gesture 를 전혀 쓰지 않고 `editorViewModel.dispatch(...)`
 * 직접 호출로만 구동한다.
 *
 * # 하네스 배선 2건 (Verify 차단 정정 흡수)
 *
 * 1. **커서 배치는 viewport 배치와 별개 축이다.** `DeletePage` 는 대상을
 *    [LayoutEngine.resolveCaretPosition][com.starpiece.docunote.domain.layout.LayoutEngine.resolveCaretPosition]
 *    `(cursor.paragraphId, cursor.charOffset)` 로 해상하므로([EditorEngineImpl] 의 private
 *    `executeDeletePage`), 커서를 말미 빈 [PermanentPage] 로 옮기려면
 *    [EditorCommand.InsertNewPageAfter] 를 dispatch 한다 — 그 결과 cursor 가 새 페이지의 첫
 *    문단으로 자동 이동한다([EditorEngineImpl] 의 private `executeInsertNewPageAfter` 가 새
 *    첫 문단 id 로 `Cursor` 를 조립해 `EditorResult` 에 싣는다). `pageJumpRequest` 는 viewport
 *    만 옮길 뿐 커서는 옮기지 않는다(`EditorScreen.kt:1229-1230` — `pageJumpRequest` 하향 +
 *    `onPageJumpHandled` 리셋 콜백).
 * 2. **`document` 재투입 결선.** `EditorCanvas` 는 `document` 를 평범한 파라미터로 받으므로
 *    (`EditorCanvas.kt:317`), `editorViewModel.document` 를 `collectAsState()` 로
 *    `EditorCanvas(document = …)` 에 직접 결선한다 — 결선 없이는 dispatch 결과가 컴포지션에
 *    반영되지 않아 "기하 변화 없음" 이라는 무의미한 이유로 가드가 항상 GREEN 이 된다.
 *
 * # 오라클 규율 (real-node oracle)
 *
 * post-fix 기대값은 전부 [ViewportManagerImpl.constrainTransform] 의 손계산 리터럴(선례
 * `ViewportManagerTest` / `DocumentGrowthPanGuardTest` R8 규율 승계)이다 — 검증 대상인 재-clamp
 * effect 가 호출하는 그 함수를 테스트가 재호출해 기대값을 만들지 않는다. 각 leg 의 viewport /
 * page 치수는 `TransformState.computeFitScale` 이 정확히 1.0 을 산출하도록(폭·높이 raw fit 비율이
 * 모두 [com.starpiece.docunote.domain.layout.TransformState.MARGIN_FACTOR] 역수 이상) 선택했다 —
 * ②-b 만 예외로, 유일 광폭 페이지
 * 자체가 raw fit 비율을 1 미만으로 강제하므로 scale=0.5 로 고정한 뒤 pivot 항을 손계산에 포함한다.
 *
 * # ②-b 의 "regime 전환"에 대한 정확한 서술
 *
 * `TransformState.computeFitScale` 은 폭이 binding 이면 `scale · content = MARGIN_FACTOR · viewport`
 * (920)로 산출하고, 교차축 끝단 여유 `m = CROSS_AXIS_EDGE_MARGIN_FACTOR · viewport`(120)의 두 배와
 * 합하면 viewport 를 넘어(`920 + 240 > 1000`) 자연 fit-center 직후 상태는 X 축이 pan 분기다 — 진입
 * 중앙값 420 은 pan 밴드 `[260, 580]` 의 중점이라 clamp 항등으로 남는다. 폭 축소(200)는 X 를 중앙 수렴
 * 분기(`100 + 240 ≤ 1000`)로 옮기므로, 관측 대상은 **재-clamp 가 새 폭의 중앙 수렴 리터럴(−400)을
 * 실제로 써 넣는지**다(수리 전에는 옛 폭 기준 값 420 에 고착). 관측 자체는 AC2 X leg 문면
 * ("폭 축소 시 offsetX 가 새 중앙값으로 이동")과 정합한다.
 *
 * # userHasTransformed 래치
 *
 * 기존 center effect(`EditorCanvas.kt:566-599`)는 `contentWidthPx`/`viewportSize` 변화에도
 * 재발화한다(`!userHasTransformed` 게이트). 이 가드가 검증 대상으로 삼는 것은 그 기존 effect 가
 * 아니라 신설 재-clamp effect 이므로, 각 leg 는 `pageJumpRequest` 로 1 회 점프해
 * `userHasTransformed = true` 를 래치(`EditorCanvas.kt:691` — `pageJumpRequest` 를 소비하는
 * `LaunchedEffect(pageJumpRequest, viewportSize)` 안의 방침 6 래치)한 뒤에만 폭·viewport 변경을
 * dispatch 한다 — 래치 없이 변경하면 기존 center effect 가 재발화해 재-clamp effect 유무와
 * 무관하게 항상 올바른 값이 나와(vacuous) 가드가 무의미해진다.
 *
 * # pre-fix RED
 *
 * ②-a/②-b/②-c 는 모두 `EditorCanvas.kt` 에 재-clamp effect 가 없는 pre-fix HEAD 에서 RED 로
 * 실측되었다(Stage Worklog 채록) — effect 부재 시 transform 이 기하 변화 후에도 stale 값에
 * 고착되어 기대 리터럴과 어긋난다. ②-d 2 leg 는 RED 대상이 아니다(effect 유무와 무관하게
 * 항등이 성립하는 안전망 성격).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class DocumentShrinkReclampGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /** dpi=160 (mdpi, `@Config` 에 qualifiers 미지정 시 기본 density=1.0) 환산 — 1 px = 914_400/160 EMU. */
    private val emuPerPx = 5_715L

    private val positionCalculator = mockk<PositionCalculator>(relaxed = true)

    // ============================================================
    // ②-a — Y leg: 페이지 삭제(문서 세로 축소) → 재-clamp
    // ============================================================

    @Test
    fun `말미 빈 페이지 삭제로 문서가 세로 축소되면 viewport 가 새 clamp 밴드로 재-clamp 된다`() {
        val pageWidthPx = 400
        val pageHeightPx = 900
        val viewportWidthDp = 1200.dp
        val viewportHeightPx = 1200f

        val baseDocument = buildUniformPagesDocument(pageWidthPx, pageHeightPx, count = 3)
        val editorViewModel = newEditorViewModel(baseDocument)
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)

        var pageJumpRequest by mutableStateOf<PageId?>(null)
        composeTestRule.setContent {
            val doc by editorViewModel.document.collectAsState()
            Box(Modifier.requiredSize(width = viewportWidthDp, height = viewportHeightPx.dp)) {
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

        // 커서 배치(하네스 배선 1) — 말미에 새 빈 PermanentPage 를 만들고 커서를 그리로 이동.
        editorViewModel.dispatch(EditorCommand.InsertNewPageAfter(baseDocument.pages.last().id))
        composeTestRule.waitForIdle()
        val grownDocument = editorViewModel.document.value
        assertWithMessage(
            "전제 — InsertNewPageAfter dispatch 후 pages.size 가 4 가 아니다 (page 삽입 실패, " +
                "pages=${grownDocument.pages.size})"
        ).that(grownDocument.pages.size).isEqualTo(4)

        // viewport 배치(하네스 배선 1, 별개 축) — 새 말미 페이지로 점프. userHasTransformed 래치.
        pageJumpRequest = grownDocument.pages.last().id
        composeTestRule.waitForIdle()

        val sizeBeforeDelete = contentAnchorSize(composeTestRule)

        // 순 -1 페이지 dispatch — 방금 삽입한 말미 페이지(커서 · 점프 대상)를 지운다. 화면 유지 요청
        //   없이(앵커 null) 현행 재-clamp 경로를 본다.
        editorViewModel.deletePage(grownDocument.pages.last().id)
        composeTestRule.waitForIdle()

        val shrunkDocument = editorViewModel.document.value
        assertWithMessage(
            "전제 — DeletePage dispatch 후 pages.size 가 3 이 아니다 (삭제 실패, " +
                "pages=${shrunkDocument.pages.size})"
        ).that(shrunkDocument.pages.size).isEqualTo(3)

        val sizeAfterDelete = contentAnchorSize(composeTestRule)

        // 선행 단언(leg 규약) — 축소가 실제로 컴포지션에 도달했음을 CONTENT_ANCHOR size 로 확인
        //   (transform 과 무관한 독립 증거 — 확정방침 D).
        assertWithMessage(
            "선행 단언 — CONTENT_ANCHOR 세로 size 가 정확히 1 페이지분(${pageHeightPx}px) 줄지 " +
                "않았다 (before=${sizeBeforeDelete.height}, after=${sizeAfterDelete.height})"
        ).that(sizeBeforeDelete.height - sizeAfterDelete.height).isEqualTo(pageHeightPx)

        // 본 단언 — CONTENT_ANCHOR 의 localToRoot Y 가 새 clamp 밴드의 maxOffsetY 리터럴을 반영한다.
        //   scale=1.0(fitScale, viewport 가 첫 페이지보다 충분히 커 raw fit ≥ 1) 이므로 pivot 항 0.
        //   삭제 전 말미(index 3) 점프 offsetY = 2700 + (900 − 1200)/2 = 2550 (4 page 밴드
        //   [−600, 3600 − 600 = 3000] 안). 삭제 후 주축 밴드 [−600, 2700 − 600 = 2100] 의 상한을 넘어
        //   maxOffsetY = cumulative(2700) − viewportH/2(600) = 2100 으로 재-clamp 된다.
        val cumulativeAfterDeletePx = 3 * pageHeightPx.toFloat()
        val expectedOffsetYPostFix = cumulativeAfterDeletePx - viewportHeightPx / 2f
        val viewportRootY = viewportBoxRoot(composeTestRule).y
        val expectedRootY = viewportRootY - expectedOffsetYPostFix
        val actualRootY = contentAnchorRoot(composeTestRule).y

        assertWithMessage(
            "본 단언 — 페이지 삭제 후 CONTENT_ANCHOR root Y 가 새 clamp 상한(오프셋=" +
                "$expectedOffsetYPostFix, rootY=$expectedRootY) 으로 재-clamp 되지 않았다 " +
                "(실측 rootY=$actualRootY) — 재-clamp effect 부재 시 stale 오프셋에 고착된다."
        ).that(actualRootY.toDouble()).isWithin(1.0).of(expectedRootY.toDouble())
    }

    // ============================================================
    // ②-b — X leg (신 D4=A): 유일 최광폭 페이지의 폭 축소 → 중앙값 갱신
    // ============================================================

    @Test
    fun `유일 광폭 페이지의 폭이 축소되면 offsetX 가 새 폭 기준 중앙값으로 갱신된다`() {
        val viewportWidthPx = 1000f
        val viewportHeightDp = 1200.dp
        val wideWidthPx = 1_840
        val narrowWidthPx = 200
        val pageHeightPx = 900

        val document = buildSinglePageDocument(wideWidthPx, pageHeightPx)
        val editorViewModel = newEditorViewModel(document)
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)

        var pageJumpRequest by mutableStateOf<PageId?>(null)
        composeTestRule.setContent {
            val doc by editorViewModel.document.collectAsState()
            Box(Modifier.requiredSize(width = viewportWidthPx.dp, height = viewportHeightDp)) {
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

        // userHasTransformed 래치 (동일 페이지로 점프 — 기존 center effect 재발화 차단).
        pageJumpRequest = document.pages.first().id
        composeTestRule.waitForIdle()

        // scale = widthFit = (1000*0.92)/1840 = 0.5 (heightFit=(1200*0.92)/900=1.2267 이 더 커
        //   폭이 binding). 전제 — 축소 전 offsetX 손계산: m = 0.12·1000 = 120, s·W + 2m =
        //   920 + 240 > 1000 → pan 밴드 [500·0.5/0.5 − 120/0.5, 1840 − (1000 − 250)/0.5 + 120/0.5] =
        //   [260, 580] 안이라 진입 중앙값 (1840-1000)/2 = 420 유지. screenX = (0-420)*0.5+500*0.5=40.
        val scale = 0.5f
        val pivotX = viewportWidthPx / 2f
        val viewportRootX = viewportBoxRoot(composeTestRule).x
        val expectedRootXBeforeShrink = viewportRootX +
            (0f - 420f) * scale + pivotX * (1f - scale)
        val actualRootXBeforeShrink = contentAnchorRoot(composeTestRule).x
        assertWithMessage(
            "전제 — 폭 축소 전 offsetX 손계산(420, scale=0.5)이 실측과 어긋난다 (기대 rootX=" +
                "$expectedRootXBeforeShrink, 실측=$actualRootXBeforeShrink) — 이후 본 단언의 새 " +
                "중앙값(-400)과 구별되지 않으면 이 leg 는 무의미해진다."
        ).that(actualRootXBeforeShrink.toDouble()).isWithin(1.0).of(expectedRootXBeforeShrink.toDouble())

        val page = document.pages.first() as PermanentPage
        editorViewModel.dispatch(
            EditorCommand.ApplyPageSettings(
                pageId = page.id,
                pageSettings = page.pageSettings.copy(
                    pageSize = PageSize(
                        widthEmu = narrowWidthPx.toLong() * emuPerPx,
                        heightEmu = pageHeightPx.toLong() * emuPerPx
                    )
                )
            )
        )
        composeTestRule.waitForIdle()

        // 본 단언 — 새 폭(200) 기준 중앙 수렴: scale 불변(0.5)이라 s·W + 2m = 100 + 240 ≤ 1000
        //   → 중앙 수렴 (200-1000)/2 = -400.
        //   screenX = (0-(-400))*0.5 + 500*0.5 = 450.
        val expectedRootXAfterShrink = viewportRootX +
            (0f - (-400f)) * scale + pivotX * (1f - scale)
        val actualRootXAfterShrink = contentAnchorRoot(composeTestRule).x

        assertWithMessage(
            "본 단언 — 폭 축소 후 CONTENT_ANCHOR root X 가 새 중앙값(offsetX=-400, rootX=" +
                "$expectedRootXAfterShrink) 으로 갱신되지 않았다 (실측=$actualRootXAfterShrink) — " +
                "재-clamp effect 부재 시 옛 폭 기준 값(420)에 고착된다."
        ).that(actualRootXAfterShrink.toDouble()).isWithin(1.0).of(expectedRootXAfterShrink.toDouble())
    }

    // ============================================================
    // ②-c — viewportSize leg (구 D7=A): 컨테이너 축소 → 재-clamp
    // ============================================================

    @Test
    fun `viewport 컨테이너가 축소되면 transform 이 새 clamp 밴드로 재-clamp 된다`() {
        val pageWidthPx = 300
        val pageHeightPx = 900

        val document = buildSinglePageDocument(pageWidthPx, pageHeightPx)
        val editorViewModel = newEditorViewModel(document)
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)

        var pageJumpRequest by mutableStateOf<PageId?>(null)
        var stageWidthDp by mutableStateOf(1200.dp)
        var stageHeightDp by mutableStateOf(1200.dp)
        composeTestRule.setContent {
            val doc by editorViewModel.document.collectAsState()
            Box(Modifier.requiredSize(width = stageWidthDp, height = stageHeightDp)) {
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

        // userHasTransformed 래치.
        pageJumpRequest = document.pages.first().id
        composeTestRule.waitForIdle()

        // 컨테이너 축소 — (1200,1200) → (400,200). scale 은 1.0 로 고정(재-clamp 는 scale 을
        //   재적합하지 않는다 — 오프셋만 clamp). 높이를 200 으로 줄이는 이유: 주축 하한 −Py 가
        //   이전 offsetY(−150) 위로 올라와야 Y 도 재-clamp 를 요구한다(높이 400 이면 하한 −200 이라
        //   −150 이 그대로 유효해 Y leg 가 재-clamp 유무를 가르지 못한다).
        stageWidthDp = 400.dp
        stageHeightDp = 200.dp
        composeTestRule.waitForIdle()

        // 본 단언 — 새 viewport(400x200) 기준: X 는 m = 0.12·400 = 48, s·W + 2m = 300 + 96 ≤ 400
        //   → 중앙 수렴 (300-400)/2=-50. Y 는 주축 밴드 [−Py, C − Py] = [−100, 900 − 100 = 800] —
        //   이전 offsetY(-150, 1200 높이 기준 첫 page 세로 중앙값)가 새 하한(−100) 아래로 벗어나 −100
        //   으로 clamp. scale=1 이라 pivot 항 0 — screenX=-(-50)=50, screenY=-(-100)=100.
        val viewportRoot = viewportBoxRoot(composeTestRule)
        val expectedRootX = viewportRoot.x + 50f
        val expectedRootY = viewportRoot.y + 100f
        val actualRoot = contentAnchorRoot(composeTestRule)

        assertWithMessage(
            "본 단언(X) — viewport 축소 후 CONTENT_ANCHOR root X 가 새 중앙값(50) 으로 재-clamp " +
                "되지 않았다 (기대=$expectedRootX, 실측=${actualRoot.x})"
        ).that(actualRoot.x.toDouble()).isWithin(1.0).of(expectedRootX.toDouble())
        assertWithMessage(
            "본 단언(Y) — viewport 축소 후 CONTENT_ANCHOR root Y 가 새 clamp 하한(-100) 으로 " +
                "재-clamp 되지 않았다 (기대=$expectedRootY, 실측=${actualRoot.y}) — 재-clamp effect " +
                "부재 시 옛(1200 높이 기준) center 오프셋(-150, 새 [-100,800] 밴드 밖)에 고착된다."
        ).that(actualRoot.y.toDouble()).isWithin(1.0).of(expectedRootY.toDouble())
    }

    // ============================================================
    // ②-d — 항등 2 leg (RED 비대상, 안전망)
    // ============================================================

    @Test
    fun `초기 조립 직후 transform 은 center 산출을 그대로 보존한다`() {
        val pageWidthPx = 300
        val pageHeightPx = 300
        val viewportPx = 1200f

        val document = buildSinglePageDocument(pageWidthPx, pageHeightPx)
        val editorViewModel = newEditorViewModel(document)
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)

        composeTestRule.setContent {
            val doc by editorViewModel.document.collectAsState()
            Box(Modifier.requiredSize(width = viewportPx.dp, height = viewportPx.dp)) {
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

        // 정사각 300x300 페이지, 정사각 1200x1200 viewport → scale=1.0(fitScale, raw fit ≥ 1),
        //   첫 page 중앙 배치 (300-1200)/2 = -450 — X 는 교차축 수렴(300 + 2·48 ≤ 1200), Y 는 주축
        //   밴드 [−600, 300 − 600 = −300] 안이라 그대로. screenX=screenY=450.
        val viewportRoot = viewportBoxRoot(composeTestRule)
        val expectedRootX = viewportRoot.x + 450f
        val expectedRootY = viewportRoot.y + 450f
        val actualRoot = contentAnchorRoot(composeTestRule)

        assertWithMessage(
            "초기 조립 직후 CONTENT_ANCHOR root X 가 center 산출값(450) 을 벗어났다 — 재-clamp " +
                "effect 가 기존 center effect 의 결과와 충돌한다 (기대=$expectedRootX, " +
                "실측=${actualRoot.x})"
        ).that(actualRoot.x.toDouble()).isWithin(1.0).of(expectedRootX.toDouble())
        assertWithMessage(
            "초기 조립 직후 CONTENT_ANCHOR root Y 가 center 산출값(450) 을 벗어났다 — 재-clamp " +
                "effect 가 기존 center effect 의 결과와 충돌한다 (기대=$expectedRootY, " +
                "실측=${actualRoot.y})"
        ).that(actualRoot.y.toDouble()).isWithin(1.0).of(expectedRootY.toDouble())
    }

    @Test
    fun `문서 성장 시 재-clamp 는 발화하되 이미 유효 범위인 transform 을 무변경으로 유지한다`() {
        val pageWidthPx = 300
        val pageHeightPx = 900
        val viewportWidthDp = 1200.dp
        val viewportHeightPx = 1200f

        val baseDocument = buildUniformPagesDocument(pageWidthPx, pageHeightPx, count = 2)
        val editorViewModel = newEditorViewModel(baseDocument)
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)

        var pageJumpRequest by mutableStateOf<PageId?>(null)
        composeTestRule.setContent {
            val doc by editorViewModel.document.collectAsState()
            Box(Modifier.requiredSize(width = viewportWidthDp, height = viewportHeightPx.dp)) {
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

        // userHasTransformed 래치 — 첫 페이지로 점프(현재 위치와 동일, 값 무변경 전제).
        pageJumpRequest = baseDocument.pages.first().id
        composeTestRule.waitForIdle()

        // 성장 전 — 주축 밴드 [−Py, C − Py] = [−600, 1800 − 600 = 1200]. 첫 page 세로 중앙 목표
        //   (900 − 1200)/2 = −150 이 밴드 안이라 그대로 −150 → screenY = 150.
        //   X 는 m = 48, 300 + 96 ≤ 1200 → 중앙 수렴 -450.
        val viewportRoot = viewportBoxRoot(composeTestRule)
        val expectedRootXBeforeGrowth = viewportRoot.x + 450f
        val expectedRootYBeforeGrowth = viewportRoot.y + 150f
        val rootBeforeGrowth = contentAnchorRoot(composeTestRule)
        assertWithMessage(
            "전제 — 성장 전 CONTENT_ANCHOR root X 가 손계산(450) 과 다르다 (실측=" +
                "${rootBeforeGrowth.x})"
        ).that(rootBeforeGrowth.x.toDouble()).isWithin(1.0).of(expectedRootXBeforeGrowth.toDouble())
        assertWithMessage(
            "전제 — 성장 전 CONTENT_ANCHOR root Y 가 첫 page 세로 중앙(150) 과 다르다 (실측=" +
                "${rootBeforeGrowth.y})"
        ).that(rootBeforeGrowth.y.toDouble()).isWithin(1.0).of(expectedRootYBeforeGrowth.toDouble())

        // 성장 — 3번째 PermanentPage 추가(cumulative 2700). 새 밴드 [−600, 2100] 안에 현재
        //   offsetY(−150) → clamp 항등. contentWidth 는 무변(동일 폭 페이지 삽입) → X 도 항등.
        editorViewModel.dispatch(EditorCommand.InsertNewPageAfter(baseDocument.pages.last().id))
        composeTestRule.waitForIdle()
        val grownDocument = editorViewModel.document.value
        assertWithMessage(
            "전제 — InsertNewPageAfter dispatch 후 pages.size 가 3 이 아니다 (성장 실패, " +
                "pages=${grownDocument.pages.size})"
        ).that(grownDocument.pages.size).isEqualTo(3)

        val rootAfterGrowth = contentAnchorRoot(composeTestRule)
        assertWithMessage(
            "본 단언(X) — 문서 성장 후 CONTENT_ANCHOR root X 가 무변경(450) 이 아니다 (실측=" +
                "${rootAfterGrowth.x}) — 재-clamp effect 가 유효 범위 안 transform 을 불필요하게 " +
                "움직였다."
        ).that(rootAfterGrowth.x.toDouble()).isWithin(1.0).of(expectedRootXBeforeGrowth.toDouble())
        assertWithMessage(
            "본 단언(Y) — 문서 성장 후 CONTENT_ANCHOR root Y 가 무변경(150) 이 아니다 (실측=" +
                "${rootAfterGrowth.y}) — 재-clamp effect 가 유효 범위 안 transform 을 불필요하게 " +
                "움직였다."
        ).that(rootAfterGrowth.y.toDouble()).isWithin(1.0).of(expectedRootYBeforeGrowth.toDouble())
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

    private fun buildSinglePageDocument(widthPx: Int, heightPx: Int): Document = Document(
        id = DocumentId.generate(),
        pages = listOf(buildPermanentPage(widthPx, heightPx)),
        metadata = null
    )

    private fun buildUniformPagesDocument(widthPx: Int, heightPx: Int, count: Int): Document = Document(
        id = DocumentId.generate(),
        pages = (1..count).map { buildPermanentPage(widthPx, heightPx) },
        metadata = null
    )

    private fun contentAnchorRoot(rule: ComposeContentTestRule): Offset = rule
        .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
        .fetchSemanticsNode().layoutInfo.coordinates.localToRoot(Offset.Zero)

    private fun contentAnchorSize(rule: ComposeContentTestRule): IntSize = rule
        .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
        .fetchSemanticsNode().size

    private fun viewportBoxRoot(rule: ComposeContentTestRule): Offset = rule
        .onNodeWithTag(EditorCanvasTestTags.VIEWPORT_BOX)
        .fetchSemanticsNode().layoutInfo.coordinates.localToRoot(Offset.Zero)
}
