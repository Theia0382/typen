package com.starpiece.docunote.presentation.compose.screens

import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.Page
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
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import io.mockk.mockk
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 캔버스 콘텐츠가 자기 viewport rect 를 넘지 않는다는 불변식의 가로 축(fit-floor 진입 상태) +
 * modifier 결선 회귀 가드 — 직접 호스팅 하네스(호출자 modifier 는 clip 이 없는 `fillMaxSize`) 위에
 * [EditorCanvas] 를 구동한다. 인셋 가드 선례가 봉인한 캔버스 rect `(130, 104)~(1020, 1250)dp` 를
 * `Box(Modifier.offset(x, y).requiredSize(...))` 로 등가 재현한다 — 이 파일은 그 선례의 헬퍼를
 * 재사용하지 않고 독립 조립한다(패키지가 달라 참조 불가이기도 하다).
 *
 * # 가로 축이 fit-floor 로 진입하는 이유
 *
 * 커스텀 페이지(가로 [PAGE_WIDTH_PX] × 세로 [PAGE_HEIGHT_PX])는 이 캔버스 rect 대비 raw fit
 * scale 이 `min(0.92*890/6000, 0.92*1146/2000) ≈ 0.1365` 로 [TransformState.MIN_SCALE](0.25)
 * 보다 작다 — 진입 scale 이 0.25 로 바닥에 고정되고(fit-floor), 중앙 정렬된 offsetX 가 그대로
 * 보존되어 좌·우변이 viewport 밖으로 동시에 벗어난다(문서 로드만으로 — pinch 펌프나 상태 주입
 * 불필요). 세로는 같은 scale 아래서도 페이지 높이가 짧아 상·하변이 viewport 안에 머무는 음성
 * 대조축이다.
 *
 * # 무엇을 재는가 — 교집합 등식 + modifier 구조 단언
 *
 * [EditorCanvasTestTags.CONTENT_ANCHOR] 의 clipped bounds([clippedBoundsInRoot])가 unclipped
 * bounds(같은 노드를 clip 없이 잰 rect, [unclippedBoundsInRoot])와 viewport rect 의 교집합과
 * 같아야 한다. 두 면 모두 같은 노드의 같은 `layoutInfo.coordinates` 인스턴스에서
 * `localBoundingBoxOf(clipBounds=…)` 로 뜬다 — `SemanticsNode.boundsInRoot`(=
 * `findCoordinatorToGetBounds()` 가 고르는 별도 coordinator 경유)는 이 조립에서 실측상 다른
 * 좌표계를 참조해 신뢰할 수 없다(실측 확인). scale 이 1 이 아니므로(fit-floor), `positionInRoot`
 * + 원시 local size 를 그대로 조합해도 조상 scale 이 누락돼 오차가 난다 — 두 함수 모두
 * `localBoundingBoxOf` 의 완전한 좌표 변형을 거친다.
 * 별도로 [EditorCanvasTestTags.VIEWPORT_BOX] modifier 체인에 `Modifier.clipToBounds()` 가
 * 값 동치로 존재하는지도 단언한다 — 호출자 modifier 가 clip 이 없는 직접 호스팅이므로, 이 단언이
 * GREEN 이려면 [EditorCanvas] 내부 결선만으로 성립해야 한다(호출자 주입 위양성 차단).
 *
 * # 관측 범위 — 레이아웃 대리 관측
 *
 * 이 가드가 재는 것은 CONTENT_ANCHOR 의 clipped **layout bounds** 다. 실제로 흰 용지·그림자를
 * 그리는 본문 Canvas 는 CONTENT_ANCHOR 의 형제 노드이며, 그 래스터가 실제로 잘려 그려지는지는
 * 이 가드가 직접 관측하지 않는다 — 공통 조상의 clip 면을 공유한다는 사실로만 연결된다. 또한 이
 * 가드가 봉인하는 이탈 상태는 fit-floor(scale=[TransformState.MIN_SCALE]) 진입 상태뿐이다 —
 * 확대(pinch, scale>1) 후 가로 pan 으로 만들어지는 이탈은 2-finger 제스처를 구동할 수 없는
 * Robolectric 환경 밖의 관측 대상이다.
 *
 * # 재현 절차 (A·B 공통)
 *
 * `EditorCanvas` outer Box 의 `.clipToBounds()` 1행을 제거 → 이 클래스를 재실행 → 두 테스트가
 * 모두 FAIL 해야 한다. 실측 FAIL 형태: A 는 담지 변만 어긋난다(`clipped.left = -175`(기대 130) /
 * `clipped.right = 1325`(기대 1020), top=427·bottom=927 은 편차 0 — 음성 대조 유지), B 는
 * `contains(Modifier.clipToBounds()) == false`. `git diff -- app/src/main` 이 그 1행(+import+KDoc)
 * 만 보여야 유효한 채록이다 — 다른 변까지 어긋나거나 전제 단언이 먼저 깨지면 clip 결선이 아니라
 * fixture 도달·측정 경로가 무너진 것이므로 유효 RED 로 계상하지 않는다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class ViewportClipFitFloorHorizontalGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private class NoOpRenderingPipeline : RenderingPipeline {
        override fun renderPage(
            canvas: Canvas,
            document: Document,
            page: Page,
            mediaContext: RenderMediaContext
        ) { /* no-op */ }

        override fun renderDocument(
            document: Document,
            mediaContext: RenderMediaContext,
            onPageBegin: (page: Page, pageIndex: Int) -> Canvas,
            onPageEnd: (page: Page, pageIndex: Int) -> Unit
        ) { /* no-op */ }

        override fun renderViewport(
            canvas: Canvas,
            document: Document,
            viewportPages: List<PageViewport>,
            mediaContext: RenderMediaContext,
            skipElementIds: Set<ElementId>
        ) { /* no-op */ }

        override fun invalidateAllCaches() { /* no-op */ }
    }

    private fun hostFixture() {
        val document = wideFixtureDocument()
        val viewportManager = ViewportManagerImpl()
        val pipeline = NoOpRenderingPipeline()
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)

        composeTestRule.setContent {
            Box(
                Modifier
                    .offset(x = BASE_START_DP, y = BASE_TOP_DP)
                    .requiredSize(width = CANVAS_WIDTH_DP, height = CANVAS_HEIGHT_DP)
            ) {
                EditorCanvas(
                    document = document,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = pipeline,
                    viewportCalculator = viewportManager,
                    inputCoordinateResolver = viewportManager,
                    positionCalculator = positionCalculator,
                    handwritingViewModel = null,
                    cursor = null,
                    editorViewModel = null,
                    layoutEngine = null,
                    shapeViewModel = null,
                    imageViewModel = null,
                    elementControllers = null,
                    shapeRenderer = null,
                    imageRenderer = null,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    private fun wideFixtureDocument(): Document {
        val run = Run(id = RunId.generate(), text = "", format = TextFormat())
        val paragraph = Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = listOf(run))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize(widthEmu = PAGE_WIDTH_EMU, heightEmu = PAGE_HEIGHT_EMU),
                margins = PageMargins(left = 0L, top = 0L, right = 0L, bottom = 0L)
            ),
            overlays = emptyList(),
            flow = TextFlow(listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
    }

    /** [BASE_START_DP]~[BASE_TOP_DP] 캔버스 rect 리터럴 — 창 경계와 4변 모두 불일치(구조 보장). */
    private val literalViewportRect: Rect
        get() = Rect(
            left = BASE_START_DP.value,
            top = BASE_TOP_DP.value,
            right = BASE_START_DP.value + CANVAS_WIDTH_DP.value,
            bottom = BASE_TOP_DP.value + CANVAS_HEIGHT_DP.value
        )

    private fun assertPremises() {
        assertWithMessage(
            "전제 — 실행 density 가 1.0 이 아니다(density=${composeTestRule.density.density}) — " +
                "@Config qualifiers 의 mdpi 가 바뀌면 이 클래스의 모든 손계산 리터럴이 무근거가 된다"
        ).that(composeTestRule.density.density.toDouble()).isWithin(0.0001).of(1.0)

        val rawFitWidth = CANVAS_WIDTH_DP.value * TransformState.MARGIN_FACTOR / PAGE_WIDTH_PX
        val rawFitHeight = CANVAS_HEIGHT_DP.value * TransformState.MARGIN_FACTOR / PAGE_HEIGHT_PX
        val rawFit = minOf(rawFitWidth, rawFitHeight)
        assertWithMessage(
            "전제 — fit-floor 가 성립하지 않는다(rawFit=$rawFit, MIN_SCALE=${TransformState.MIN_SCALE})" +
                " — 이 fixture 는 진입 scale 이 정확히 MIN_SCALE 로 바닥에 고정된다는 전제 위에 서 있다"
        ).that(rawFit.toDouble()).isLessThan(TransformState.MIN_SCALE.toDouble())

        val scaledHeight = PAGE_HEIGHT_PX * TransformState.MIN_SCALE
        assertWithMessage(
            "전제(fixture 불변식) — scale*pageHeight($scaledHeight) 가 viewport 높이" +
                "(${CANVAS_HEIGHT_DP.value}) 이상이면 상·하변도 이탈해 음성 대조가 소멸한다"
        ).that(scaledHeight.toDouble()).isLessThan(CANVAS_HEIGHT_DP.value.toDouble())

        val viewportBoxBounds = unclippedBoundsInRoot(
            composeTestRule.onNodeWithTag(EditorCanvasTestTags.VIEWPORT_BOX).fetchSemanticsNode()
        )
        assertWithMessage(
            "전제 — VIEWPORT_BOX 실측 rect 가 호스트 리터럴 캔버스 rect 와 다르다. " +
                "VIEWPORT_BOX=$viewportBoxBounds, 리터럴=$literalViewportRect"
        ).that(rectsWithinTolerance(viewportBoxBounds, literalViewportRect, TOLERANCE_PX)).isTrue()
    }

    /**
     * A — 교집합 등식(fit-floor 진입 상태, 좌·우변). 손계산 리터럴 자체가 진입 상태(fit-floor
     * scale + 중앙 정렬)의 자가 봉인이다 — [TransformState.centered]/[TransformState.graphicsLayerSpec]
     * 등 production 함수를 호출해 기대값을 만들지 않는다.
     */
    @Test
    fun `A — fit-floor 진입 상태에서 좌우변이 viewport 를 벗어나고 교집합 등식이 성립해야 한다`() {
        hostFixture()
        assertPremises()

        val contentAnchor = composeTestRule.onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode()
        val unclipped = unclippedBoundsInRoot(contentAnchor)
        val clipped = clippedBoundsInRoot(contentAnchor)

        assertWithMessage(
            "전제 — unclipped rect 가 손계산 리터럴과 다르다(fit-floor 자가 봉인 붕괴). " +
                "실측=$unclipped, 기대=${literalUnclippedRect()}"
        ).that(rectsWithinTolerance(unclipped, literalUnclippedRect(), TOLERANCE_PX)).isTrue()

        val viewportRect = literalViewportRect
        assertWithMessage(
            "전제 — 좌변이 viewport 좌변을 벗어나지 못했다. unclippedLeft=${unclipped.left}, " +
                "viewportRect.left=${viewportRect.left}"
        ).that(unclipped.left.toDouble()).isLessThan(viewportRect.left.toDouble() - MIN_OVERFLOW_PX)
        assertWithMessage(
            "전제 — 우변이 viewport 우변을 벗어나지 못했다. unclippedRight=${unclipped.right}, " +
                "viewportRect.right=${viewportRect.right}"
        ).that(unclipped.right.toDouble()).isGreaterThan(viewportRect.right.toDouble() + MIN_OVERFLOW_PX)
        assertWithMessage(
            "전제(음성 대조) — 상변이 이미 viewport 밖이다. unclippedTop=${unclipped.top}, " +
                "viewportRect.top=${viewportRect.top}"
        ).that(unclipped.top.toDouble()).isAtLeast(viewportRect.top.toDouble())
        assertWithMessage(
            "전제(음성 대조) — 하변이 이미 viewport 밖이다. unclippedBottom=${unclipped.bottom}, " +
                "viewportRect.bottom=${viewportRect.bottom}"
        ).that(unclipped.bottom.toDouble()).isAtMost(viewportRect.bottom.toDouble())
        assertWithMessage(
            "전제 붕괴(측정 경로) — clipped 면적이 0 이다(localBoundingBoxOf 조기 반환 의심). " +
                "clipped=$clipped"
        ).that(clipped.width > 0f && clipped.height > 0f).isTrue()

        assertClipIntersectionEquation(clipped = clipped, unclipped = unclipped, viewportRect = viewportRect)
    }

    /**
     * B — [EditorCanvasTestTags.VIEWPORT_BOX] modifier 체인의 `Modifier.clipToBounds()` 값 동치
     * 결선 단언. 호출자 modifier(`fillMaxSize`)가 clip 이 없으므로, 이 단언이 GREEN 이려면
     * [EditorCanvas] 내부 결선만으로 성립해야 한다.
     *
     * # 무엇을 봉인하는가 — 표기 형태가 아니라 값과 소유 노드
     *
     * 이 단언이 봉인하는 명제는 "VIEWPORT_BOX 노드의 modifier 체인에 `clip = true` + 나머지 전부
     * 기본값인 `GraphicsLayerElement` 원소가 잔존한다" 이다. `clipToBounds()` 는
     * `graphicsLayer(clip = true)` 의 별칭이고(Compose UI 1.7.3 바이트코드 실측: `ClipKt` 가
     * `GraphicsLayerModifierKt.graphicsLayer` 를 clip 만 비-기본값으로 호출), `GraphicsLayerElement`
     * 의 `equals` 는 필드별 값 비교다 — 따라서 결선을 `graphicsLayer(clip = true)` 나
     * `clip(RectangleShape)` 로 바꿔 써도 값이 같아 이 단언은 **GREEN 을 유지한다**(표기 형태는
     * 봉인 대상이 아니다). 반면 clip 을 inner `graphicsLayer` 호출에 접어 넣는 재작성은 소유 노드와
     * 파라미터 조합이 모두 달라 RED 가 된다 — inner graphicsLayer 인자 삽입 금지 조건의 실효
     * 근거는 이쪽이다.
     *
     * 위 별칭 관계와 `equals` 값 비교는 **Compose UI 1.7.3 전제**다. BOM 상향 시 이 단언의 의미가
     * 유지되는지 재확인한다.
     */
    @Test
    fun `B — VIEWPORT_BOX modifier 체인에 clipToBounds 가 결선돼 있어야 한다`() {
        hostFixture()
        val modifierInfo = composeTestRule.onNodeWithTag(EditorCanvasTestTags.VIEWPORT_BOX)
            .fetchSemanticsNode().layoutInfo.getModifierInfo().map { it.modifier }
        assertWithMessage(
            "VIEWPORT_BOX modifier 체인에 Modifier.clipToBounds() 가 결선되지 않았다 — outer Box" +
                " 가 아직 자신의 viewport clip 을 소유하지 않는다(캔버스 콘텐츠가 viewport 밖으로" +
                " 그려질 수 있다)."
        ).that(modifierInfo.contains(Modifier.clipToBounds())).isTrue()
    }

    private companion object {
        /** 인셋 가드 선례가 봉인한 캔버스 rect 원점 — 좌 130dp(10 인셋+120 패널) / 상 104dp(40 인셋+64 AppBar). */
        private val BASE_START_DP = 130.dp
        private val BASE_TOP_DP = 104.dp

        /** 캔버스 rect 크기 — 890 = 1020−130(가로), 1146 = 1250−104(세로). */
        private val CANVAS_WIDTH_DP = 890.dp
        private val CANVAS_HEIGHT_DP = 1146.dp

        /** 커스텀 페이지 — 가로 binding axis 를 강제해 fit-floor(scale=MIN_SCALE) 진입을 조성한다. */
        private const val PAGE_WIDTH_PX = 6000f

        /**
         * fixture 불변식 — `PAGE_HEIGHT_PX * MIN_SCALE < CANVAS_HEIGHT_DP` (2000·0.25 = 500 <
         * 1146) 를 반드시 유지한다. 위반하면 상·하변까지 viewport 를 벗어나 **음성 대조가 조용히
         * 소멸**하고("차이 변 = left·right 뿐" 판별이 무너진다), 이 클래스의 손계산 리터럴도 전부
         * 무근거가 된다. 높이를 키우는 편집은 이 부등식을 먼저 확인한다(런타임 봉인은
         * [assertPremises] 의 fixture 불변식 단언).
         */
        private const val PAGE_HEIGHT_PX = 2000f

        /** dpi=160(mdpi, density=1.0) 기준 1px = 914_400/160 EMU. */
        private const val EMU_PER_PX = 5_715L
        private const val PAGE_WIDTH_EMU = PAGE_WIDTH_PX.toLong() * EMU_PER_PX
        private const val PAGE_HEIGHT_EMU = PAGE_HEIGHT_PX.toLong() * EMU_PER_PX

        private const val TOLERANCE_PX = 1.5
        private const val MIN_OVERFLOW_PX = 5.0

        /**
         * fit-floor 진입 상태(scale=[TransformState.MIN_SCALE], centered offsetX/offsetY 보존)의
         * unclipped 좌표를 손으로 계산한 리터럴 — `screenLocal = (content − offset) * scale +
         * pivot * (1 − scale)` 을 [BASE_START_DP]/[BASE_TOP_DP] 로 root 이동한 값이다.
         * offsetX = (contentWidthPx − viewportWidthPx) / 2 = (6000 − 890) / 2 = 2555,
         * offsetY(degeneracy 수렴) = (pageHeightPx − viewportHeightPx) / 2 = (2000 − 1146) / 2 = 427,
         * pivot = (viewportWidthPx / 2, viewportHeightPx / 2) = (445, 573), scale = 0.25.
         * left  = 130 + (0 − 2555) * 0.25 + 445 * 0.75 = −175
         * right = 130 + (6000 − 2555) * 0.25 + 445 * 0.75 = 1325
         * top   = 104 + (0 − 427) * 0.25 + 573 * 0.75 = 427
         * bottom= 104 + (2000 − 427) * 0.25 + 573 * 0.75 = 927
         */
        private fun literalUnclippedRect(): Rect = Rect(left = -175f, top = 427f, right = 1325f, bottom = 927f)

        private fun rectsWithinTolerance(a: Rect, b: Rect, tolerance: Double): Boolean {
            return kotlin.math.abs(a.left - b.left) <= tolerance &&
                kotlin.math.abs(a.top - b.top) <= tolerance &&
                kotlin.math.abs(a.right - b.right) <= tolerance &&
                kotlin.math.abs(a.bottom - b.bottom) <= tolerance
        }

        /**
         * [node] 를 clip 을 걷어내고 잰 root 좌표 bounding box — 노드의 `layoutInfo.coordinates`
         * 를 root 좌표계로 변형만 적용하고(clipBounds=false) 조상 clip 교집합은 적용하지 않는다.
         * 조상에 scale(fit-floor)이 있으므로 `positionInRoot` + 원시 local size 조합은 오차를 낸다 —
         * size 는 scale 을 반영하지 않는 raw 값이기 때문이다.
         */
        private fun unclippedBoundsInRoot(node: SemanticsNode): Rect {
            val coordinates = node.layoutInfo.coordinates
            return coordinates.findRootCoordinates().localBoundingBoxOf(coordinates, clipBounds = false)
        }

        /**
         * [node] 의 조상 clip 을 반영해 교집합된 root 좌표 bounding box — [unclippedBoundsInRoot]
         * 와 **같은** `layoutInfo.coordinates` 인스턴스에서 `clipBounds=true` 로 뜬다.
         * `SemanticsNode.boundsInRoot` 는 쓰지 않는다 — 그 프로퍼티는 `findCoordinatorToGetBounds()`
         * 가 고르는 별도 coordinator 를 경유해, 이 조립에서 unclipped 대비 캔버스 rect
         * 크기만큼 원점이 어긋난 값을 낸다(실측 확인 — 최외곽/최내곽 coordinator 좌표계 불일치).
         */
        private fun clippedBoundsInRoot(node: SemanticsNode): Rect {
            val coordinates = node.layoutInfo.coordinates
            return coordinates.findRootCoordinates().localBoundingBoxOf(coordinates, clipBounds = true)
        }

        /**
         * 교집합 등식 `clipped == unclipped ∩ viewportRect` 을 4변으로 전개해 편차를 모아 한 번에
         * 보고한다.
         */
        private fun assertClipIntersectionEquation(clipped: Rect, unclipped: Rect, viewportRect: Rect) {
            val expected = Rect(
                left = maxOf(unclipped.left, viewportRect.left),
                top = maxOf(unclipped.top, viewportRect.top),
                right = minOf(unclipped.right, viewportRect.right),
                bottom = minOf(unclipped.bottom, viewportRect.bottom)
            )
            val deviations = mutableListOf<String>()
            fun check(edge: String, actual: Float, expectedValue: Float) {
                if (kotlin.math.abs(actual - expectedValue) > TOLERANCE_PX) {
                    deviations += "$edge: 실측 clipped=$actual / 기대(unclipped∩viewport)=$expectedValue"
                }
            }
            check("left", clipped.left, expected.left)
            check("top", clipped.top, expected.top)
            check("right", clipped.right, expected.right)
            check("bottom", clipped.bottom, expected.bottom)

            assertWithMessage(
                "fit-floor 진입 상태(좌우변) — clipped bounds 가 unclipped ∩ viewportRect 와 다르다" +
                    "(viewport clip 이 결선되지 않았거나 잘못된 rect 를 자른다). unclipped=$unclipped, " +
                    "viewportRect=$viewportRect, 기대 clipped=$expected, 어긋난 변:\n" +
                    deviations.joinToString("\n")
            ).that(deviations).isEmpty()
        }
    }
}
