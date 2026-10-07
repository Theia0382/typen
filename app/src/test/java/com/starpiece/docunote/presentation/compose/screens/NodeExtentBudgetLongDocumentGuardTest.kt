package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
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
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import com.starpiece.docunote.presentation.rendering.fixtures.NoOpRenderingPipeline
import com.starpiece.docunote.testing.compose.CLIP_EQUATION_TOLERANCE_PX
import com.starpiece.docunote.testing.compose.assertClipIntersectionEquation
import com.starpiece.docunote.testing.compose.assertClippedAreaIsPositive
import com.starpiece.docunote.testing.compose.assertDensityIs
import com.starpiece.docunote.testing.compose.assertOnlyClipOwningAncestorIs
import com.starpiece.docunote.testing.compose.clippedBoundsInRoot
import com.starpiece.docunote.testing.compose.rectsWithinTolerance
import com.starpiece.docunote.testing.compose.unclippedBoundsInRoot
import io.mockk.mockk
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 콘텐츠 캔버스 노드 extent 예산 가드 — 장문서(누적 높이) 축 (G-A ⓒ·ⓐ·ⓑⓖ 형상).
 *
 * # 무엇을 재는가
 *
 * 실 [EditorCanvas] 를 [layoutEngine]·VM 전부 null(`EditorCanvasRealHostingPlacementTest.kt:189-232`
 * 하네스와 동형 — [NoOpRenderingPipeline] + relaxed mock [PositionCalculator])로 호스팅하고, 페이지
 * 개수만 다른 N-페이지 문서를 태워 [EditorCanvasTestTags.GRAPHICS_LAYER_BOX](①)의 `requiredSize`
 * 가 Compose `Constraints` 축쌍 비트 예산(절사 도입 전 자연 상한)을 넘는 지점을
 * 실측한다.
 *
 * # pre-fix 관측 형태 (R35 — 실행 확인 결과)
 *
 * `composeTestRule.setContent { ... }` 자체가 (내부에서 초기 composition + [LaunchedEffect] 로
 * 인한 fit-scale 수렴까지 settle 시키므로) **동기적으로** `IllegalArgumentException("Can't
 * represent a width of … and height of … in Constraints")` 를 던진다 — 실측: 121-페이지 A4
 * 가로 @280dpi leg 에서 `Can't represent a width of 3274 and height of 280110 in Constraints`.
 * 이 예외는 테스트 메서드 밖으로 **그대로 전파**되어 JUnit 이 RED 로 표시한다(`assertThrows` 래핑
 * 불필요, `runCatching` 후퇴 경로도 불필요 — 1 차 관측만으로 충분했다). 예외가 던져진 뒤에는
 * [ComposeContentTestRule.waitForIdle] 을 호출하지 않는다(`setContent` 가 던지면 `hostAndMeasure`
 * 본문 아래의 `waitForIdle` 에 도달하지 않는다) — 이미 실패해 죽은 컴포지션에 `waitForIdle` 을 걸면
 * idling 조건이 영원히 해소되지 않아 60 초 `AppNotIdleException` 타임아웃으로 새는 것을 실측으로
 * 확인했다(별도 RED 가 아니라 순수 시간 낭비이므로 각 leg 는 `hostAndMeasure` 단일 호출로 끝낸다).
 *
 * # viewport 20×20 px 고정 — padding 오염 차단
 *
 * `GRAPHICS_LAYER_BOX` 의 `requiredSize` 인자는 padded 값(`cumulative + 2·visible`)이다.
 * `visibleHeightPx = viewportHeightPx / scale` 이고 [TransformState.computeFitScale] 은
 * [TransformState.MIN_SCALE](0.25)로 바닥 고정되므로, viewport 가 클수록 padding 이 커져 141/140
 * 페이지처럼 **단 한 페이지(1,870.87px) 차이인 절벽**의 판별력을 padding 이 집어삼킨다(실측
 * 확인 — viewport 2000×1400 이면 두 leg 가 모두 padding 만으로 RED 가 된다). viewport 를 실 px
 * 20×20 로 고정하면(밀도 무관 — `with(density) { 20f.toDp() }` 로 매 dpi 한정자에서 실측 20px 를
 * 재현) `visibleHeightPx = 20/0.25 = 80`, `padding = 160px` 로, 140/141 페이지 쌍의 여유
 * (261,921 대 262,142 자연 상한, 여유 221px)보다 작아 안전 leg 의 padding 오염을 피한다. viewport
 * px 를 밀도와 무관하게 고정하는 이유는 `Dp → px` 환산이 [LocalDensity] 를 매개하기 때문이다(같은
 * 기법을 [EditorCanvasRealHostingPlacementTest] 가 이미 쓴다).
 *
 * @see EditorCanvasRealHostingPlacementTest
 * @see com.starpiece.docunote.testing.compose.assertOnlyClipOwningAncestorIs
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "mdpi")
class NodeExtentBudgetLongDocumentGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    // ============================================================
    // 초과 leg (i)~(iv) — pre-fix RED(자연 Constraints 비트 예산 초과)
    // ============================================================

    /** 초과 leg (i) — A4 세로 141 페이지 @mdpi(cum 263,792px, 부록 B). 전건 단언의 대표 leg. */
    @Test
    fun `초과 leg i A4 세로 141페이지 mdpi`() {
        composeTestRule.assertDensityIs(1.0f)
        val document = buildUniformDocument(PageSize.A4, pageCount = 141)
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)

        val measurement = hostAndMeasure(composeTestRule, document, viewportManager, VIEWPORT_PX, VIEWPORT_PX)

        // ── 이 지점 이하는 절사 도입 후 전용 — 절사 미도입 pre-fix HEAD(Stage 16 이전)는 위 hostAndMeasure 가 이미 던진다.
        // GRAPHICS_LAYER_BOX(①, padded) — 장문서 형상의 padded 높이도 노드 예산으로 절사된다(폭은
        //   20px viewport·MIN_SCALE 유도 padding 에 종속이라 등호 리터럴 대신 상한만 잰다).
        assertWithMessage("GRAPHICS_LAYER_BOX 높이가 노드 예산(32,766)과 정확히 같지 않다")
            .that(measurement.graphicsLayerBoxSize.height).isEqualTo(MAX_NODE_EXTENT_PX_LITERAL.toInt())
        assertWithMessage("GRAPHICS_LAYER_BOX 폭이 노드 예산(32,766) 이상이다(padding 포함 폭까지 절사되면 안 된다)")
            .that(measurement.graphicsLayerBoxSize.width.toDouble()).isLessThan(MAX_NODE_EXTENT_PX_LITERAL.toDouble())
        // CONTENT_ANCHOR — 141 페이지 누적 높이(263,792px)가 예산을 넘어 절사됨(높이만 — 폭 1,323
        //   은 예산 미만).
        assertNodeSizeClampedTo(measurement.contentAnchorSize, MAX_NODE_EXTENT_PX_LITERAL)
        // FIRST_PAGE_ANCHOR — 이 leg 의 예산 초과는 **누적** 높이(node②) 축이지 첫 페이지 개별
        //   높이(node③) 축이 아니다(A4 세로 한 페이지 1,871px 는 예산에 한참 못 미친다). 첫 페이지
        //   축이 절사되는 leg 는 대형 단일 페이지 형상(ⓔ/ⓕ, NodeExtentBudgetLargePageGuardTest)
        //   이지 이 leg 가 아니다 — 여기서는 원값 그대로 유지됨을 확인해 절사가 노드별로 독립임을
        //   보인다.
        assertWithMessage("FIRST_PAGE_ANCHOR 폭이 max 폭(= cumulative content 폭 1,323, 예산 미만)과 다르다")
            .that(measurement.firstPageAnchorSize.width).isEqualTo(1_323)
        assertWithMessage("FIRST_PAGE_ANCHOR 높이가 첫 페이지 원값(예산 미만)과 다르다")
            .that(measurement.firstPageAnchorSize.height.toDouble())
            .isWithin(NODE_SIZE_TOLERANCE_PX).of(A4_PORTRAIT_HEIGHT_MDPI_PX.toDouble())

        // AC-P2 대표 교차검증 — 원값(좌표·pan·컬링)은 절사와 무관하게 예산을 넘어선 그대로다.
        //   이 셋은 EditorCanvas 호스팅과 독립인 순수 ViewportManager 호출이라 절사 도입 여부와
        //   무관하게 지금도 성립한다(prod 값 재계산 아님 — 프로덕션 API 반환값 자체를 리터럴과
        //   비교).
        val dpi = CoordinateSystem.DEFAULT_DPI
        val viewportIntSize = IntSize(VIEWPORT_PX.toInt(), VIEWPORT_PX.toInt())
        val constrained = viewportManager.constrainTransform(
            document = document,
            transformState = TransformState(scale = 1f, offsetY = 1.0e7f),
            viewportSize = viewportIntSize,
            dpi = dpi
        )
        assertWithMessage(
            "AC-P2 — constrainTransform 의 pan 밴드 상한(offsetY)이 예산(${MAX_NODE_EXTENT_PX_LITERAL}px) " +
                "이내로 눌렸다. 원값 cumulativeContentHeightPx 가 절사되면 pan 이 문서 끝까지 도달하지" +
                " 못한다(좌표 keystone 회귀)."
        ).that(constrained.offsetY.toDouble()).isGreaterThan(MAX_NODE_EXTENT_PX_LITERAL.toDouble())

        // offsetY 를 예산 너머(문서 중반부)로 깊이 스크롤한 상태에서 재는다 — 문서 최상단
        //   (offsetY=0)에서는 20px 짜리 viewport 가 첫 페이지만 보여줘 pageOriginContentPx.y 가
        //   0 인 채로 끝나 이 단언이 무의미해진다(측정 전제 파손).
        val deepScrollOffsetY = MAX_NODE_EXTENT_PX_LITERAL + 1_000f
        val pageViewports = viewportManager.getPageViewports(
            document = document,
            transformState = TransformState(scale = 1f, offsetY = deepScrollOffsetY),
            viewportSize = viewportIntSize,
            dpi = dpi
        )
        assertWithMessage("전제 — getPageViewports 가 빈 리스트를 반환했다").that(pageViewports).isNotEmpty()
        assertWithMessage(
            "AC-P2 — getPageViewports 의 마지막 가시 페이지 pageOriginContentPx.y 가 예산 이내로 절사됐다" +
                "(컬링 입력이 원값이어야 한다)."
        ).that(pageViewports.last().pageOriginContentPx.y.toDouble()).isGreaterThan(MAX_NODE_EXTENT_PX_LITERAL.toDouble())

        val hit = viewportManager.contentPixelToPageLocalEMU(
            document = document,
            contentX = 10f,
            contentY = MAX_NODE_EXTENT_PX_LITERAL + 1000f,
            dpi = dpi,
            transformStateProvider = { TransformState(scale = 1f, offsetY = MAX_NODE_EXTENT_PX_LITERAL + 1000f) }
        )
        assertWithMessage(
            "AC-P2 — 예산 초과 구간(예산+1000px)의 pointer 좌표가 PageLocalHit 을 산출하지 못했다" +
                "(입력 역변환이 절사값을 쓰면 이 구간이 '문서 밖'으로 잘못 판정된다)."
        ).that(hit).isNotNull()

        // AC-P2 보조 — CONTENT_ANCHOR 의 layer 변환(localToRoot) 확인. 원값 소비의 1차 증거는
        //   위 constrainTransform / getPageViewports / contentPixelToPageLocalEMU 3종이며, 이
        //   항은 layer 변환 자체가 노드 크기(절사 여부)에 무의존임을 보조로 확인한다. scale 은
        //   전제 단언으로 먼저 고정한다 — rawFit(20px viewport, A4 세로 폭 1,323 × 높이 1,870.866,
        //   TransformState.MARGIN_FACTOR) 이 MIN_SCALE(0.25) 미만이라 진입 scale 이 바닥 고정된다
        //   (TransformState.computeFitScale 산식 위임).
        val rawFitWidth = VIEWPORT_PX * TransformState.MARGIN_FACTOR / 1_323f
        val rawFitHeight = VIEWPORT_PX * TransformState.MARGIN_FACTOR / A4_PORTRAIT_HEIGHT_MDPI_PX
        val rawFit = minOf(rawFitWidth, rawFitHeight)
        assertWithMessage(
            "전제 — rawFit($rawFit) 이 MIN_SCALE(${TransformState.MIN_SCALE}) 이상이다 — 이 leg 는" +
                " 진입 scale 이 정확히 MIN_SCALE 로 바닥 고정된다는 전제 위에 서 있다"
        ).that(rawFit.toDouble()).isLessThan(TransformState.MIN_SCALE.toDouble())
        val scale = TransformState.MIN_SCALE

        val contentAnchorCoordinates = measurement.contentAnchorNode.layoutInfo.coordinates
        val deltaY = contentAnchorCoordinates.localToRoot(Offset(0f, CUM_HEIGHT_A4_PORTRAIT_141_MDPI_PX)).y -
            contentAnchorCoordinates.localToRoot(Offset.Zero).y
        assertWithMessage(
            "AC-P2 보조 — CONTENT_ANCHOR 의 localToRoot 세로 차분이 원값(cum " +
                "${CUM_HEIGHT_A4_PORTRAIT_141_MDPI_PX}px) × scale($scale) 과 다르다"
        ).that(deltaY.toDouble()).isWithin(NODE_SIZE_TOLERANCE_PX)
            .of((CUM_HEIGHT_A4_PORTRAIT_141_MDPI_PX * scale).toDouble())

        // T8 — 절사 leg 에서 clip 소유 조상 집합 == {VIEWPORT_BOX} 정확 등호.
        assertOnlyClipOwningAncestorIs(
            "CONTENT_ANCHOR",
            measurement.contentAnchorNode,
            "VIEWPORT_BOX",
            measurement.viewportBoxNode
        )

        // F-A① — 절사 발동 leg 에서 clip 교집합 등식을 봉인한다(기존 호출부 4곳(FitFloor 가로·
        //   세로 각 1, EntryVertical 2)은 전부 절사 미발동 픽스처였다). 20px viewport·scale
        //   MIN_SCALE(0.25) 고정 상태에서 content 폭(1,323 × 0.25 ≈ 331px)이 viewport(20px)를
        //   완전히 덮어 교집합이 viewport 전체(20×20 = 400px²)로 계산된다 — R58 이 우려한
        //   퇴화(면적 0)는 발생하지 않으며, 그 구분은 아래 assertClippedAreaIsPositive 가 가른다.
        val contentUnclipped = unclippedBoundsInRoot(measurement.contentAnchorNode)
        val contentClipped = clippedBoundsInRoot(measurement.contentAnchorNode)
        assertClippedAreaIsPositive(contentClipped)
        val viewportRect = unclippedBoundsInRoot(measurement.viewportBoxNode)
        // 전제 — 기준 rect 고정. VIEWPORT_BOX 실측 크기가 호스트 리터럴 20px(VIEWPORT_PX)과
        //   다르면 아래 등식은 다른 크기로 조립된 하네스에서도 우연히 성립할 수 있다.
        assertWithMessage(
            "전제 — VIEWPORT_BOX 실측 폭이 호스트 리터럴 20px(VIEWPORT_PX)과 다르다. " +
                "width=${viewportRect.width}"
        ).that(viewportRect.width.toDouble()).isWithin(CLIP_EQUATION_TOLERANCE_PX).of(VIEWPORT_PX.toDouble())
        assertWithMessage(
            "전제 — VIEWPORT_BOX 실측 높이가 호스트 리터럴 20px(VIEWPORT_PX)과 다르다. " +
                "height=${viewportRect.height}"
        ).that(viewportRect.height.toDouble()).isWithin(CLIP_EQUATION_TOLERANCE_PX).of(VIEWPORT_PX.toDouble())
        // 전제 — 절단이 실제로 일어난다. content 가 viewport 를 4변 모두 덮으므로 clipped 는
        //   unclipped 의 부분집합이 아니라 viewport 전체(400px²)와 같아야 한다 — 이 등호가
        //   깨지면 VIEWPORT_PX·MIN_SCALE 변화로 content 가 viewport 안에 들어가 clip 결선이
        //   사라진 채로도 아래 교집합 등식이 우연히 성립하는 경우를 잡는다.
        assertWithMessage(
            "전제 — clipped rect 가 viewportRect 전체와 다르다(clip 미결선 의심). " +
                "clipped=$contentClipped, viewportRect=$viewportRect"
        ).that(rectsWithinTolerance(contentClipped, viewportRect, CLIP_EQUATION_TOLERANCE_PX)).isTrue()
        assertClipIntersectionEquation(
            label = "초과 leg (i) — CONTENT_ANCHOR clip 교집합",
            clipped = contentClipped,
            unclipped = contentUnclipped,
            viewportRect = viewportRect,
            tolerancePx = CLIP_EQUATION_TOLERANCE_PX
        )
    }

    /** 초과 leg (ii) — A4 세로 81 페이지 @280dpi(cum 265,195px — 실기기 K 임계 1:1, 부록 B). */
    @Test
    @Config(qualifiers = "280dpi")
    fun `초과 leg ii A4 세로 81페이지 280dpi`() {
        composeTestRule.assertDensityIs(1.75f)
        val document = buildUniformDocument(PageSize.A4, pageCount = 81)
        val measurement = hostAndMeasure(composeTestRule, document, ViewportManagerImpl(PageFlowAxis.VERTICAL), VIEWPORT_PX, VIEWPORT_PX)
        assertNodeSizeClampedTo(measurement.contentAnchorSize, MAX_NODE_EXTENT_PX_LITERAL)
        // 축 귀속 — 높이가 예산과 정확히 같고(절사 발동), 폭은 여전히 예산 미만(절사 미발동)이다.
        assertWithMessage("초과 leg (ii) — CONTENT_ANCHOR 높이가 노드 예산(32,766)과 정확히 같지 않다")
            .that(measurement.contentAnchorSize.height).isEqualTo(MAX_NODE_EXTENT_PX_LITERAL.toInt())
        assertWithMessage("초과 leg (ii) — CONTENT_ANCHOR 폭이 예산 미만(절사 미발동)이 아니다")
            .that(measurement.contentAnchorSize.width.toDouble()).isLessThan(MAX_NODE_EXTENT_PX_LITERAL.toDouble())
    }

    /** 초과 leg (iii) — A5 가로 161 페이지 @280dpi(cum 262,671px — ⓑⓖ 임계, 부록 B). */
    @Test
    @Config(qualifiers = "280dpi")
    fun `초과 leg iii A5 가로 161페이지 280dpi`() {
        composeTestRule.assertDensityIs(1.75f)
        val document = buildUniformDocument(PageSize.A5.transposed(), pageCount = 161)
        val measurement = hostAndMeasure(composeTestRule, document, ViewportManagerImpl(PageFlowAxis.VERTICAL), VIEWPORT_PX, VIEWPORT_PX)
        assertNodeSizeClampedTo(measurement.contentAnchorSize, MAX_NODE_EXTENT_PX_LITERAL)
        // 축 귀속 — 높이가 예산과 정확히 같고(절사 발동), 폭은 여전히 예산 미만(절사 미발동)이다.
        assertWithMessage("초과 leg (iii) — CONTENT_ANCHOR 높이가 노드 예산(32,766)과 정확히 같지 않다")
            .that(measurement.contentAnchorSize.height).isEqualTo(MAX_NODE_EXTENT_PX_LITERAL.toInt())
        assertWithMessage("초과 leg (iii) — CONTENT_ANCHOR 폭이 예산 미만(절사 미발동)이 아니다")
            .that(measurement.contentAnchorSize.width.toDouble()).isLessThan(MAX_NODE_EXTENT_PX_LITERAL.toDouble())
    }

    /**
     * 초과 leg (iv) — A4 가로 121 페이지 @280dpi(cum 280,110px — 실기기 K 와 같은 규모, 부록 B).
     * 폭 축(cumulativeContentWidthPx = 3,274px)은 예산 미만이라 절사 미발동 — 높이 축만 절사되는
     * 비대칭 leg.
     */
    @Test
    @Config(qualifiers = "280dpi")
    fun `초과 leg iv A4 가로 121페이지 280dpi`() {
        composeTestRule.assertDensityIs(1.75f)
        val document = buildUniformDocument(PageSize.A4.transposed(), pageCount = 121)
        val measurement = hostAndMeasure(composeTestRule, document, ViewportManagerImpl(PageFlowAxis.VERTICAL), VIEWPORT_PX, VIEWPORT_PX)
        assertNodeSizeClampedTo(measurement.contentAnchorSize, MAX_NODE_EXTENT_PX_LITERAL)
        // 폭 축은 절사 미발동 — 원값(3,274px 근방) 그대로.
        assertWithMessage("폭 축(cumulativeContentWidthPx)이 예산 미만인데 절사됐다")
            .that(measurement.contentAnchorSize.width.toDouble())
            .isLessThan(MAX_NODE_EXTENT_PX_LITERAL.toDouble())
        // F-A⑧a — 폭 축 리터럴 이중화(EMU 유도 독립 손계산): A4 가로 폭 297mm =
        //   10,692,000 EMU × 280dpi / 914,400 EMU-per-inch = 3,274.016px(companion
        //   A4_PORTRAIT_HEIGHT_280DPI_PX 와 동일 정밀도로 병기 — tolerance 1.5px 이내라
        //   판별력 영향은 없다).
        assertWithMessage(
            "폭 축(cumulativeContentWidthPx)이 손계산 리터럴(A4 가로 폭 297mm = " +
                "10,692,000 × 280 / 914,400 = 3,274.016px)과 다르다"
        ).that(measurement.contentAnchorSize.width.toDouble())
            .isWithin(NODE_SIZE_TOLERANCE_PX).of(3_274.016)
    }

    // ============================================================
    // 인접 안전 대조 leg (i')~(iii') — pre-fix GREEN(자연 비트 예산 이내)
    // ============================================================

    /**
     * 안전 대조 leg (i') — A4 세로 140 페이지 @mdpi(cum 261,921px, 부록 B) — **자연** Constraints
     * 18bit 단일축 상한(262,142) 이내라 pre-fix 에서 크래시하지 않는다(141 페이지와의 절벽을
     * 정확히 가르는 대조군). 그러나 이 자연 상한은 [ContentCanvasNodeExtentBudget] 이 도입하는
     * **훨씬 작은** 균일 노드 예산(32,766)과는 무관한 별개의 경계다 — cum 261,921 은 32,766 을
     * 넘으므로 post-fix 에서는 (다른 초과 leg 와 마찬가지로) CONTENT_ANCHOR 높이가 절사된다.
     */
    @Test
    fun `안전 대조 leg i프라임 A4 세로 140페이지 mdpi`() {
        composeTestRule.assertDensityIs(1.0f)
        val document = buildUniformDocument(PageSize.A4, pageCount = 140)
        val measurement = hostAndMeasure(composeTestRule, document, ViewportManagerImpl(PageFlowAxis.VERTICAL), VIEWPORT_PX, VIEWPORT_PX)
        // post-fix 는 절사 발동 — cum(261,921, 자연 18bit 상한 이내) 이 새 노드 예산(32,766) 은
        //   넘는다. 이 leg 의 pre-fix 역할(자연 상한 안에서 크래시하지 않음)은 Stage 15 의 실행
        //   확인으로 이미 봉인됐고, 여기서는 절사 발동 leg 로서 예산 리터럴과 비교한다.
        assertWithMessage("안전 대조 leg — CONTENT_ANCHOR 높이가 노드 예산(32,766)으로 절사되지 않았다")
            .that(measurement.contentAnchorSize.height).isEqualTo(MAX_NODE_EXTENT_PX_LITERAL.toInt())
    }

    /** 안전 대조 leg (ii') — A4 세로 80 페이지 @280dpi(cum 261,921px, 부록 B) — leg (i') 와 동형. */
    @Test
    @Config(qualifiers = "280dpi")
    fun `안전 대조 leg ii프라임 A4 세로 80페이지 280dpi`() {
        composeTestRule.assertDensityIs(1.75f)
        val document = buildUniformDocument(PageSize.A4, pageCount = 80)
        val measurement = hostAndMeasure(composeTestRule, document, ViewportManagerImpl(PageFlowAxis.VERTICAL), VIEWPORT_PX, VIEWPORT_PX)
        assertWithMessage("안전 대조 leg — CONTENT_ANCHOR 높이가 노드 예산(32,766)으로 절사되지 않았다")
            .that(measurement.contentAnchorSize.height).isEqualTo(MAX_NODE_EXTENT_PX_LITERAL.toInt())
        // 예산 미만 축(절사 미발동) — FIRST_PAGE_ANCHOR 높이는 density 종속 손계산 리터럴과
        //   비교한다. @Config qualifiers 가 280dpi 로 실제 적용되지 않으면(예: mdpi 로 조용히
        //   무효화되면) 이 리터럴과 어긋나 RED 가 된다 — CONTENT_ANCHOR 높이 단언만으로는 이
        //   판별력이 없다(절사 발동 축은 density 무관하게 32,766 으로 같다).
        assertWithMessage("안전 대조 leg — FIRST_PAGE_ANCHOR 높이가 A4 세로 높이(280dpi, 3,274.016)와 다르다")
            .that(measurement.firstPageAnchorSize.height.toDouble())
            .isWithin(NODE_SIZE_TOLERANCE_PX).of(A4_PORTRAIT_HEIGHT_280DPI_PX.toDouble())
    }

    /** 안전 대조 leg (iii') — A5 가로 160 페이지 @280dpi(cum 261,039px — ⓑⓖ 임계, 부록 B) — leg (i') 와 동형. */
    @Test
    @Config(qualifiers = "280dpi")
    fun `안전 대조 leg iii프라임 A5 가로 160페이지 280dpi`() {
        composeTestRule.assertDensityIs(1.75f)
        val document = buildUniformDocument(PageSize.A5.transposed(), pageCount = 160)
        val measurement = hostAndMeasure(composeTestRule, document, ViewportManagerImpl(PageFlowAxis.VERTICAL), VIEWPORT_PX, VIEWPORT_PX)
        assertWithMessage("안전 대조 leg — CONTENT_ANCHOR 높이가 노드 예산(32,766)으로 절사되지 않았다")
            .that(measurement.contentAnchorSize.height).isEqualTo(MAX_NODE_EXTENT_PX_LITERAL.toInt())
        // 예산 미만 축(절사 미발동) — FIRST_PAGE_ANCHOR 높이는 density 종속 손계산 리터럴과
        //   비교한다(leg (ii') 와 동형 판별력 회복).
        assertWithMessage("안전 대조 leg — FIRST_PAGE_ANCHOR 높이가 A5 가로 높이(280dpi, 1,631.496)와 다르다")
            .that(measurement.firstPageAnchorSize.height.toDouble())
            .isWithin(NODE_SIZE_TOLERANCE_PX).of(A5_LANDSCAPE_HEIGHT_280DPI_PX.toDouble())
    }

    // ============================================================
    // inert leg — A4 세로 3 페이지 @mdpi (예산 근처와 무관 — 절사 항상 no-op)
    // ============================================================

    @Test
    fun `inert leg A4 세로 3페이지 mdpi`() {
        composeTestRule.assertDensityIs(1.0f)
        val document = buildUniformDocument(PageSize.A4, pageCount = 3)
        val measurement = hostAndMeasure(composeTestRule, document, ViewportManagerImpl(PageFlowAxis.VERTICAL), VIEWPORT_PX, VIEWPORT_PX)
        // round(3 × 1,870.866) = 5,613 (부록 B 손계산).
        assertWithMessage("inert leg 의 cum 높이(3 × 1,870.866 = 5,612.6 → 노드 5,613)와 실측이 다르다")
            .that(measurement.contentAnchorSize.height).isEqualTo(5_613)
    }

    // ============================================================
    // T9 — 이종 폭 inert leg (E 축, §2.9 정합 — 세 기대값이 서로 다른 수)
    // ============================================================

    /**
     * T9 — A5 가로 → A4 가로 → A4 세로 순 이종 페이지. 세 기대값(max 폭 · 첫 페이지 폭 · 첫 페이지
     * 높이)이 서로 다른 수가 되도록 골라, 축 교환 결함·정사각 회귀를 오라클이 가를 수 있게 한다
     * (부록 B — 구 픽스처는 첫 페이지를 A4 세로로 두어 max 폭과 첫 페이지 높이가 우연히 같은 수라
     * 판별력이 없었다).
     */
    @Test
    fun `T9 이종 폭 A5가로 A4가로 A4세로 순`() {
        composeTestRule.assertDensityIs(1.0f)
        val document = buildHeterogeneousDocument(
            listOf(PageSize.A5.transposed(), PageSize.A4.transposed(), PageSize.A4)
        )
        val measurement = hostAndMeasure(composeTestRule, document, ViewportManagerImpl(PageFlowAxis.VERTICAL), VIEWPORT_PX, VIEWPORT_PX)

        // max 폭 = A4 가로 폭(297mm) = 1,870.866 → 노드 1,871 (첫 페이지 폭 1,323 이 아님).
        assertWithMessage("T9 — CONTENT_ANCHOR 폭이 max 폭(1,871, 첫 페이지 폭 아님)과 다르다")
            .that(measurement.contentAnchorSize.width).isEqualTo(1_871)
        assertWithMessage("T9 — FIRST_PAGE_ANCHOR 폭이 max 폭(1,871)과 다르다")
            .that(measurement.firstPageAnchorSize.width).isEqualTo(1_871)
        // 첫 페이지(A5 가로) 높이 = 148mm = 932.283 → 노드 932 (max 폭·첫 페이지 폭 어느 쪽과도 다른 수).
        assertWithMessage("T9 — FIRST_PAGE_ANCHOR 높이가 첫 페이지(A5 가로) 높이(932)와 다르다")
            .that(measurement.firstPageAnchorSize.height).isEqualTo(932)
        // 세로 누적 = 932.283 + 1,322.835 + 1,870.866 = 4,125.984 → 노드 4,126.
        assertWithMessage("T9 — CONTENT_ANCHOR 높이가 이종 폭 누적(4,126)과 다르다")
            .that(measurement.contentAnchorSize.height).isEqualTo(4_126)
    }

    // ============================================================
    // 픽스처 빌더
    // ============================================================

    private fun buildUniformDocument(pageSize: PageSize, pageCount: Int): Document {
        val pages = (1..pageCount).map { idx -> buildPage(pageSize, "page$idx") }
        return Document(id = DocumentId.generate(), pages = pages, metadata = null)
    }

    private fun buildHeterogeneousDocument(pageSizes: List<PageSize>): Document {
        val pages = pageSizes.mapIndexed { idx, pageSize -> buildPage(pageSize, "page$idx") }
        return Document(id = DocumentId.generate(), pages = pages, metadata = null)
    }

    private fun buildPage(pageSize: PageSize, text: String): PermanentPage {
        val run = Run(id = RunId.generate(), text = text, format = TextFormat())
        val paragraph = Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = listOf(run))
        return PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = pageSize,
                margins = PageMargins(left = 0L, top = 0L, right = 0L, bottom = 0L)
            ),
            overlays = emptyList(),
            flow = TextFlow(listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
    }

    private companion object {
        /** viewport 실 px 고정값(밀도 무관) — 클래스 KDoc "viewport 20×20 px 고정" 참조. */
        const val VIEWPORT_PX: Float = 20f

        /** 균일 예산 상수(`ContentCanvasNodeExtentBudget.MAX_NODE_EXTENT_PX`)의 리터럴 값 — 프로덕션 심볼 미참조(리터럴 pin). */
        const val MAX_NODE_EXTENT_PX_LITERAL: Float = 32_766f

        /** 노드 px 측정 허용오차 — [com.starpiece.docunote.testing.compose.CLIP_EQUATION_TOLERANCE_PX] 와 동형. */
        const val NODE_SIZE_TOLERANCE_PX: Double = 1.5

        /** A4 세로 높이(297mm) @mdpi(160dpi) — 독립 손계산(부록 B). */
        const val A4_PORTRAIT_HEIGHT_MDPI_PX: Float = 1_870.866f

        /** A4 세로 높이(297mm) @280dpi — 독립 손계산(297/25.4×280, 부록 B). 안전 대조 leg (ii') 전용. */
        const val A4_PORTRAIT_HEIGHT_280DPI_PX: Float = 3_274.016f

        /** A5 가로 높이(148mm) @280dpi — 독립 손계산(148/25.4×280, 부록 B). 안전 대조 leg (iii') 전용. */
        const val A5_LANDSCAPE_HEIGHT_280DPI_PX: Float = 1_631.496f

        /** A4 세로 141 페이지 누적 높이(141 × 1,870.866, 부록 B 손계산 — round) @mdpi. 초과 leg (i) 전용. */
        const val CUM_HEIGHT_A4_PORTRAIT_141_MDPI_PX: Float = 263_792f

        fun assertNodeSizeClampedTo(size: IntSize, budget: Float) {
            assertThat(size.width.toDouble()).isAtMost(budget.toDouble())
            assertThat(size.height.toDouble()).isAtMost(budget.toDouble())
            assertWithMessage("절사 발동 leg 인데 두 축 모두 예산 미만이다(절사가 실제로 걸렸는지 의심)")
                .that(size.width >= budget.toInt() || size.height >= budget.toInt())
                .isTrue()
        }
    }
}

/** 호스팅 측정 결과 묶음 — 파일 로컬(다른 `NodeExtentBudget*GuardTest` 파일과 이름은 같으나 각자 소유, 클래스 KDoc 참조). */
private data class NodeExtentMeasurement(
    val graphicsLayerBoxSize: IntSize,
    val contentAnchorSize: IntSize,
    val contentAnchorNode: SemanticsNode,
    val firstPageAnchorSize: IntSize,
    val viewportBoxNode: SemanticsNode
)

/**
 * 실 [EditorCanvas] 를 [layoutEngine]·VM 전부 null 로 호스팅하고 노드 3종([EditorCanvasTestTags.GRAPHICS_LAYER_BOX] ·
 * [EditorCanvasTestTags.CONTENT_ANCHOR] · [EditorCanvasTestTags.FIRST_PAGE_ANCHOR])의 측정 크기와
 * [EditorCanvasTestTags.VIEWPORT_BOX] 노드를 반환한다 — `NodeExtentBudget*GuardTest` 3파일이 공유하는
 * 호스팅 형태이나, [PageNavigationGuardHarness][com.starpiece.docunote.presentation.compose.screens.editor.PageNavigationGuardHarness]
 * KDoc 의 선례 규율("선례와 동일한 조립 경계를 별도로 구성한다 — 코드를 공유하지 않고 같은 형태를
 * 각자 세운다")을 따라 3파일 각자가 이 함수를 로컬로 둔다(공유 추출 대상은 순수 단언 헬퍼뿐).
 *
 * pre-fix(절사 미도입) 예산 초과 fixture 에서는 `setContent` 자체가 동기적으로
 * `IllegalArgumentException` 을 던진다(클래스 KDoc "pre-fix 관측 형태" 참조) — 이 함수는 그 예외를
 * 잡지 않고 그대로 전파한다.
 */
private fun hostAndMeasure(
    composeTestRule: ComposeContentTestRule,
    document: Document,
    viewportManager: ViewportManagerImpl,
    viewportWidthPx: Float,
    viewportHeightPx: Float
): NodeExtentMeasurement {
    val pipeline = NoOpRenderingPipeline()
    val positionCalculator = mockk<PositionCalculator>(relaxed = true)

    composeTestRule.setContent {
        val density = LocalDensity.current
        Box(
            modifier = Modifier.requiredSize(
                width = with(density) { viewportWidthPx.toDp() },
                height = with(density) { viewportHeightPx.toDp() }
            )
        ) {
            EditorCanvas(
                document = document,
                inputMode = InputMode.TextInput,
                renderingPipeline = pipeline,
                viewportCalculatorFor = { viewportManager },
                inputCoordinateResolverFor = { viewportManager },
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
                modifier = Modifier.requiredSize(
                    width = with(density) { viewportWidthPx.toDp() },
                    height = with(density) { viewportHeightPx.toDp() }
                )
            )
        }
    }
    composeTestRule.waitForIdle()

    val graphicsLayerBoxNode = composeTestRule.onNodeWithTag(EditorCanvasTestTags.GRAPHICS_LAYER_BOX).fetchSemanticsNode()
    val contentAnchorNode = composeTestRule.onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR).fetchSemanticsNode()
    val firstPageAnchorNode = composeTestRule.onNodeWithTag(EditorCanvasTestTags.FIRST_PAGE_ANCHOR).fetchSemanticsNode()
    val viewportBoxNode = composeTestRule.onNodeWithTag(EditorCanvasTestTags.VIEWPORT_BOX).fetchSemanticsNode()

    return NodeExtentMeasurement(
        graphicsLayerBoxSize = graphicsLayerBoxNode.layoutInfo.coordinates.size,
        contentAnchorSize = contentAnchorNode.layoutInfo.coordinates.size,
        contentAnchorNode = contentAnchorNode,
        firstPageAnchorSize = firstPageAnchorNode.layoutInfo.coordinates.size,
        viewportBoxNode = viewportBoxNode
    )
}
