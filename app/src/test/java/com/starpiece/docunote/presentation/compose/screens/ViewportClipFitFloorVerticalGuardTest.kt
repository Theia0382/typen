package com.starpiece.docunote.presentation.compose.screens

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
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
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.presentation.compose.screens.editor.PageNavigationGuardHarness
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import com.starpiece.docunote.presentation.rendering.fixtures.NoOpRenderingPipeline
import com.starpiece.docunote.testing.compose.CLIP_EQUATION_TOLERANCE_PX
import com.starpiece.docunote.testing.compose.assertClipIntersectionEquation
import com.starpiece.docunote.testing.compose.assertClippedAreaIsPositive
import com.starpiece.docunote.testing.compose.assertNoClipOwningAncestors
import com.starpiece.docunote.testing.compose.assertViewportBoxMatchesRect
import com.starpiece.docunote.testing.compose.clippedBoundsInRoot
import com.starpiece.docunote.testing.compose.ClipObservationGraphicsLayerScope
import com.starpiece.docunote.testing.compose.collectAncestorClipObservations
import com.starpiece.docunote.testing.compose.rectsWithinTolerance
import com.starpiece.docunote.testing.compose.unclippedBoundsInRoot
import io.mockk.mockk
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 캔버스 콘텐츠가 자기 viewport rect 를 넘지 않는다는 불변식의 세로 축(fit-floor 진입 상태) +
 * modifier 결선 **판별** 가드 — 직접 호스팅 하네스(호출자 modifier 는 clip 이 없는 `fillMaxSize`)
 * 위에 [EditorCanvas] 를 구동한다. [ViewportClipFitFloorHorizontalGuardTest] 가 가로 축에서 쓰는
 * 것과 같은 직접 호스팅 원리를 세로 축에 적용한다 — tall fixture(세로가 긴 커스텀 페이지)로 세로
 * 축을 fit-floor 진입의 binding axis 로 강제한다.
 *
 * # 역할 분계 — 세로 축은 2가드 체제다 (명명 규약)
 *
 * `ViewportClipFitFloor*`(본 클래스, 직접 호스팅) = **결선 판별** / `ViewportClipEntry*`
 * (`ViewportClipEntryVerticalGuardTest`, full-assembly) = **실 조립 정합 감시**(과도 절단·clip 면
 * 드리프트 검출). 두 접두어는 진입 상태 어휘(fit-floor 로 바닥 고정 / 실 조립에 그대로 진입)일 뿐
 * 역할 어휘가 아니다 — 클래스명만으로 역할이 갈리지 않으므로 이 규약을 두 가드 KDoc 에 병기한다.
 * `ViewportClipEntryVerticalGuardTest` 는 `EditorScreenHost` 전체 조립에서 outer Box 위쪽 조상
 * (내부 Scaffold Surface)이 결선과 무관하게 세로를 선점해 결선 판별력이 0 이다 — 판별력의 한정
 * 사실(어떤 호스트에서 레이아웃 오라클이 판별력을 갖는가)은 그 클래스 KDoc 이 정본이며 실증
 * 사례도 그쪽이 소유한다. 본 클래스는 클래스명 지목으로만 참조하고 그 문면을 복제하지 않는다.
 * 직접 호스팅(clipping 조상 0 실측)인 본 클래스만 결선 제거 시 상·하 담지 변이 실제로 반전되어
 * 세로 축 결선의 1차 자동 증거가 된다.
 * **ADR-0026 귀결(캔버스 콘텐츠의 viewport 경계 클리핑 소유) :54 "레이아웃 계층 오라클이 판별력을
 * 갖는다" 는 무조건 서술이 아니다 — 해당 항은 조상 clip 면이 측정 축에서 viewport 와 겹치지 않는
 * 호스트에 한한다(호스트 조건부). 본 클래스가 그 조건을 만족하는 호스트다.**
 *
 * # 세로 재현 절차 (본 클래스가 단독 소유 — 공용 추출·봉인 부착 완료 후 새 스택 앵커로 재실측)
 *
 * `main:EditorCanvas.kt:772` 의 `.clipToBounds()` 1행을 제거 → 이 클래스를 재실행 → 판별 등식이
 * FAIL 해야 한다. 유효 RED 시그니처: 상변 −73.0(기대 104.0)·하변 1427.0(기대 1250.0), 편차 ±177
 * 대칭 — 담지 변(top/bottom)에만 나타난다(어긋난 변 목록에 left/right 없음). 좌·우변 편차는
 * 0(325.0 / 825.0, 가로 가드 RED 의 정확한 거울상). 실패 스택 앵커는 오라클 공용 정의처
 * `ViewportClipGuardAssertionsKt.assertClipIntersectionEquation`(`ViewportClipGuardAssertions.kt` 의
 * 그 함수 말미 `isEmpty()` 단언)로 옮겨졌다(오라클 이동 전 채록의 로컬 앵커는 무효 — 이 채록이
 * 정정 기록처다).
 * 측정 전제 (g)~(l) 은 전량 GREEN 이어야 한다 — "fixture 도달은 정상, clip 결선만 소실"이 성립
 * 하는 조건이다. 같은 실행에서 조상 clip 봉인 3건(상시 단언·양성 대조·판정불능 대조)도 GREEN 을
 * 유지해야 한다 — 봉인은 결선 명제가 아니다(P6 분리, [assertNoClipOwningAncestors] 참조). 가로
 * 가드 파일은 이 절차와 무관해 무접촉이다(그쪽 재현 절차는 자기 클래스 기준으로 여전히 정확하다).
 *
 * # 유도 주석 — tall fixture 독립 손계산 (가로 가드 KDoc 복사 금지)
 *
 * tall fixture(2000×6000px)는 X·Y 양축 모두 wide fixture(6000×2000px, 가로 가드)와 다른 분기를
 * 탄다 — 아래는 그 독립 유도다:
 *
 * 1. **fitScale(fit-floor 진입)**: `min(890×0.92/2000, 1146×0.92/6000) = min(0.4094, 0.17572)
 *    = 0.17572 < MIN_SCALE(0.25)` → **0.25 채택**.
 * 2. **진입 centering**: `offsetX = (2000−890)/2 = 555`, `offsetY = (6000−1146)/2 = 2427`.
 * 3. **constrain**: X(교차축)는 여유 `m = 0.12 × 890 = 106.8` 으로 `0.25 × 2000 + 2m = 713.6 ≤ 890`
 *    이라 **중앙 수렴 분기** → 555 유지. Y(주축)는 `cumulativeContentHeightPx`(단일 페이지 fixture 라
 *    [PAGE_HEIGHT_PX] 와 등가) 기준 밴드 `[−573, 6000 − 573 = 5427]`(화면 세로 중앙이 문서 안 — 배율
 *    무관) 안이라 2427 **보존**(기제는 진입 centering 보존이다).
 * 4. **forward 모델** `screen = (content − offset) × scale + pivot × (1 − scale) + root 이동`
 *    (pivot = (445, 573)): left `130 + (0−555)×0.25 + 445×0.75 = 325`, right `825`,
 *    top `104 + (0−2427)×0.25 + 573×0.75 = −73`, bottom `104 + (6000−2427)×0.25 + 429.75 =
 *    1427`. 양변 초과량 대칭 `(1500−1146)/2 = 177px`.
 *
 * **wide↔tall 분기 상이표** (복사 금지의 근거):
 *
 * | 축 | wide fixture (6000×2000, 가로 가드) | tall fixture (2000×6000, 본 클래스) |
 * |----|-------------------------------------|--------------------------------------|
 * | X | `1500 + 213.6 > 890` → pan 분기, 밴드 `[907.8, 4202.2]` 안 (2555 보존) | `500 + 213.6 ≤ 890` → 중앙 수렴 분기 (555) |
 * | Y | 주축 밴드 `[−573, 1427]` 안 → centered 427 보존 | 주축 밴드 `[−573, 5427]` 안 → centered 2427 보존 |
 *
 * 프로덕션 분기 앵커(설계 근거 — 테스트 코드는 호출하지 않는다): `ViewportManager.kt` 의
 * `constrainTransform`(교차축 X 수렴 / pan 분기 · 주축 Y clamp)·`computeInitialTransform`·
 * `computeCumulativeContentHeightPx`(전 페이지 합), `TransformState.kt` 의 `computeFitScale`·
 * `centered`, `PageSurfaceGeometry.kt` 의 widthFit/heightFit min.
 *
 * # 전제/오라클 비대칭
 *
 * [assertPremises] 의 (e) 항은 `ViewportManagerImpl.constrainTransform` clamp 산식의 **동결
 * 사본**(추종이 아니다 — 프로덕션 산식이 바뀌어도 이 사본은 불변)이고, 오라클([assertClipIntersectionEquation])은
 * **실측** unclipped 기반이라 프로덕션 산식과 독립이다. 프로덕션 산식 변경 시 1차 검출은 (g) 자가
 * 봉인 RED 가 담당하고, 그때 (e) 의 동결 사본도 재유도 의무가 발생한다. `cumulative ==
 * PAGE_HEIGHT_PX` 등가는 **단일 페이지 fixture 전제**다([Document.pages] 가 페이지 1개일 때만
 * 성립) — (e) 의 세 번째 단언(`document.pages.size == 1`)이 이 전제를 런타임 봉인한다.
 *
 * # 관측면 제약
 *
 * `captureToImage` 는 Robolectric 스택에서 확정 실패(forceRedraw 타임아웃)하므로 관측면은
 * `localBoundingBoxOf(clipBounds=true/false)` 편차 비교로 한정한다. `NodeCoordinator.isClipping`
 * reflection 이나 `SemanticsNode.boundsInRoot` 는 쓰지 않는다(가로 가드와 동일 근거 — 별도
 * coordinator 를 경유해 이 조립에서 신뢰할 수 없는 값을 낸다).
 *
 * # 공용 정의처
 *
 * 측정 헬퍼·등식 오라클·전제 단언은 `com.starpiece.docunote.testing.compose` 패키지의
 * `ViewportClipGuardAssertions.kt` 가 단일 정의처로 소유한다(가로 가드·본 클래스·
 * `ViewportClipEntryVerticalGuardTest` 3가드 공용). 이 클래스는 그 심볼을 참조만 하고 로컬
 * 사본을 두지 않는다.
 *
 * # 관측 범위 — 레이아웃 대리 관측
 *
 * 가로 가드와 동일 — 이 가드가 재는 것은 CONTENT_ANCHOR 의 clipped **layout bounds** 다. 실제
 * 래스터가 잘려 그려지는지는 직접 관측하지 않으며, 봉인하는 이탈 상태는 fit-floor 진입뿐이다
 * (pinch 확대 후 세로 pan 이탈은 이 가드의 관측 대상 밖 — 실기기 확인 소관).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
class ViewportClipFitFloorVerticalGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    /** @return 조립에 쓴 [Document] — [assertPremises] 의 (e)③ 단일 페이지 단언이 이를 소비한다. */
    private fun hostFixture(): Document {
        val document = tallFixtureDocument()
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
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
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        composeTestRule.waitForIdle()
        return document
    }

    /** 세로가 긴 커스텀 페이지(2000×6000px) — 단일 페이지(전제 (e)③ 이 이를 요구한다). */
    private fun tallFixtureDocument(): Document {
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

    /** [BASE_START_DP]~[BASE_TOP_DP] 캔버스 rect 리터럴 — VIEWPORT_RECT 오라클과 동치. */
    private val literalViewportRect: Rect
        get() = Rect(
            left = BASE_START_DP.value,
            top = BASE_TOP_DP.value,
            right = BASE_START_DP.value + CANVAS_WIDTH_DP.value,
            bottom = BASE_TOP_DP.value + CANVAS_HEIGHT_DP.value
        )

    /**
     * 상수 전제 6항 — fixture 치수와 프로덕션 상수([TransformState.MIN_SCALE]·
     * [TransformState.MARGIN_FACTOR])의 산술이라 fixture 파일을 편집하지 않는 한 런타임 거동이
     * 무너져도 RED 가 되지 않는다 — fixture 편집 봉인용이며 "전제 선파손"(fixture 도달·측정 경로
     * 붕괴)의 판별자가 아니다. 판별자는 테스트 본문의 측정 전제 (g)~(l) 이다.
     */
    private fun assertPremises(document: Document) {
        // (a) 밀도 전제 — 유일한 측정 기반 항.
        assertWithMessage(
            "전제 — 실행 density 가 1.0 이 아니다(density=${composeTestRule.density.density}) — " +
                "@Config qualifiers 의 mdpi 가 바뀌면 이 클래스의 모든 손계산 리터럴이 무근거가 된다"
        ).that(composeTestRule.density.density.toDouble()).isWithin(0.0001).of(1.0)

        // (b) fit-floor 성립 — 축 무관 min 산식.
        val rawFitWidth = CANVAS_WIDTH_DP.value * TransformState.MARGIN_FACTOR / PAGE_WIDTH_PX
        val rawFitHeight = CANVAS_HEIGHT_DP.value * TransformState.MARGIN_FACTOR / PAGE_HEIGHT_PX
        val rawFit = minOf(rawFitWidth, rawFitHeight)
        assertWithMessage(
            "전제 — fit-floor 가 성립하지 않는다(rawFit=$rawFit, MIN_SCALE=${TransformState.MIN_SCALE})" +
                " — 이 fixture 는 진입 scale 이 정확히 MIN_SCALE 로 바닥에 고정된다는 전제 위에 서 있다"
        ).that(rawFit.toDouble()).isLessThan(TransformState.MIN_SCALE.toDouble())

        // (c) 세로 이탈 성립(C7-i) — 가로 가드 (c)의 정반대 부등호(음성 대조 보존)를 반전한 것.
        val scaledHeight = PAGE_HEIGHT_PX * TransformState.MIN_SCALE
        assertWithMessage(
            "전제(fixture 불변식) — scale*pageHeight($scaledHeight) 가 viewport 높이" +
                "(${CANVAS_HEIGHT_DP.value}) 이하이면 상·하변이 viewport 를 벗어나지 못해 담지 변이" +
                " 소멸한다"
        ).that(scaledHeight.toDouble()).isGreaterThan(CANVAS_HEIGHT_DP.value.toDouble())

        // (d) 가로 음성 대조 보존(C7-ii) — 가로 가드에는 대응 항 없음, 신설.
        val scaledWidth = PAGE_WIDTH_PX * TransformState.MIN_SCALE
        assertWithMessage(
            "전제(fixture 불변식) — scale*pageWidth($scaledWidth) 가 viewport 너비" +
                "(${CANVAS_WIDTH_DP.value}) 이상이면 좌·우변도 이탈해 음성 대조가 소멸한다"
        ).that(scaledWidth.toDouble()).isLessThan(CANVAS_WIDTH_DP.value.toDouble())

        // (e) clamp band 통과 + 단일 페이지(C7-iii) — 동결 사본 산식 + 리터럴 이중 단언 + 단일 페이지.
        val centeredOffsetY = (PAGE_HEIGHT_PX - CANVAS_HEIGHT_DP.value) / 2
        // 주축(Y) 밴드 `[−Py, C − Py]` — 화면 세로 중앙이 문서 안(배율 무관), C = PAGE_HEIGHT_PX(단일 페이지).
        val minOffsetY = -(CANVAS_HEIGHT_DP.value / 2)
        val maxOffsetY = PAGE_HEIGHT_PX - CANVAS_HEIGHT_DP.value / 2
        assertWithMessage(
            "전제 — 동결 사본 centeredOffsetY($centeredOffsetY) 가 손계산 리터럴(2427)과 다르다 — " +
                "fixture 치수가 편집됐을 가능성"
        ).that(centeredOffsetY.toDouble()).isWithin(0.01).of(2427.0)
        assertWithMessage(
            "전제 — 동결 사본 minOffsetY($minOffsetY) 가 손계산 리터럴(-573)과 다르다"
        ).that(minOffsetY.toDouble()).isWithin(0.01).of(-573.0)
        assertWithMessage(
            "전제 — 동결 사본 maxOffsetY($maxOffsetY) 가 손계산 리터럴(5427)과 다르다"
        ).that(maxOffsetY.toDouble()).isWithin(0.01).of(5427.0)
        assertWithMessage(
            "전제 — clamp band 를 벗어났다(minOffsetY=$minOffsetY, centeredOffsetY=$centeredOffsetY," +
                " maxOffsetY=$maxOffsetY) — clamp 가 진입 centering 을 옮겨 아래 리터럴이 무효다"
        ).that(minOffsetY.toDouble()).isAtMost(centeredOffsetY.toDouble())
        assertWithMessage(
            "전제 — clamp band 를 벗어났다(centeredOffsetY=$centeredOffsetY, maxOffsetY=$maxOffsetY)"
        ).that(centeredOffsetY.toDouble()).isAtMost(maxOffsetY.toDouble())
        assertWithMessage(
            "전제 — fixture 문서가 단일 페이지가 아니다(size=${document.pages.size}) — (e) 의 동결" +
                " 사본은 cumulativeContentHeightPx == PAGE_HEIGHT_PX 등가(단일 페이지 전제) 위에서만" +
                " 유효하다"
        ).that(document.pages.size).isEqualTo(1)

        // (f) viewport rect 정합 — 측정 기반 항.
        assertViewportBoxMatchesRect(
            composeTestRule.onNodeWithTag(EditorCanvasTestTags.VIEWPORT_BOX).fetchSemanticsNode(),
            literalViewportRect,
            "호스트 리터럴 캔버스 rect",
            CLIP_EQUATION_TOLERANCE_PX
        )
    }

    /**
     * 세로 축 결선 판별 — fit-floor 진입 상태에서 상·하변이 viewport 를 벗어나고 교집합 등식이
     * 성립해야 한다. 오라클은 3단으로 분리한다:
     * ① [literalUnclippedRect] 대조(전제 — fit-floor 자가 봉인), ② 실측 unclipped 기반 교집합
     * 등식([assertClipIntersectionEquation], **판별 등식** — clip 결선 유무에만 감응),
     * ③ [literalClippedRect] 대조(귀결값 — ①∧② 의 산술 귀결이 손계산과 맞는지 확인). 프로덕션
     * 함수([TransformState.centered]·`ViewportManagerImpl.constrainTransform` 등)는 호출해
     * 기대값을 만들지 않는다 — 상수 참조([TransformState.MIN_SCALE]·[TransformState.MARGIN_FACTOR])만
     * 허용한다(오라클 독립성).
     */
    @Test
    fun `세로 축 — 상하변이 viewport 를 벗어나고 교집합 등식이 성립해야 한다`() {
        val document = hostFixture()
        assertPremises(document)

        val contentAnchor = composeTestRule.onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode()
        // fit-floor 조립 고유 — scale 이 1 이 아니므로 `positionInRoot` + 원시 local size 조합은
        // 조상 scale 이 누락돼 오차가 난다. 두 측정 헬퍼는 `localBoundingBoxOf` 의 완전한 좌표
        // 변형을 거쳐 그 오차가 없다(공용 정의처는 이 논거를 조립 무관 일반형으로만 소유한다).
        val unclipped = unclippedBoundsInRoot(contentAnchor)
        val clipped = clippedBoundsInRoot(contentAnchor)
        val viewportRect = literalViewportRect

        // (g) fit-floor 진입 자가 봉인 — 3단 오라클의 ① 전제 단계.
        assertWithMessage(
            "전제 — unclipped rect 가 손계산 리터럴과 다르다(fit-floor 자가 봉인 붕괴). " +
                "실측=$unclipped, 기대=${literalUnclippedRect()}"
        ).that(rectsWithinTolerance(unclipped, literalUnclippedRect(), CLIP_EQUATION_TOLERANCE_PX)).isTrue()

        // (h) 상변 이탈 실측.
        assertWithMessage(
            "전제 — 상변이 viewport 상변을 벗어나지 못했다. unclippedTop=${unclipped.top}, " +
                "viewportRect.top=${viewportRect.top}"
        ).that(unclipped.top.toDouble()).isLessThan(viewportRect.top.toDouble() - MIN_OVERFLOW_PX)

        // (i) 하변 이탈 실측.
        assertWithMessage(
            "전제 — 하변이 viewport 하변을 벗어나지 못했다. unclippedBottom=${unclipped.bottom}, " +
                "viewportRect.bottom=${viewportRect.bottom}"
        ).that(unclipped.bottom.toDouble()).isGreaterThan(viewportRect.bottom.toDouble() + MIN_OVERFLOW_PX)

        // (j) 좌변 음성 대조 실측.
        assertWithMessage(
            "전제(음성 대조) — 좌변이 이미 viewport 밖이다. unclippedLeft=${unclipped.left}, " +
                "viewportRect.left=${viewportRect.left}"
        ).that(unclipped.left.toDouble()).isAtLeast(viewportRect.left.toDouble())

        // (k) 우변 음성 대조 실측.
        assertWithMessage(
            "전제(음성 대조) — 우변이 이미 viewport 밖이다. unclippedRight=${unclipped.right}, " +
                "viewportRect.right=${viewportRect.right}"
        ).that(unclipped.right.toDouble()).isAtMost(viewportRect.right.toDouble())

        // (l) clipped 면적 > 0 — 측정 경로 붕괴 검출.
        assertClippedAreaIsPositive(clipped)

        // ② 오라클 — 판별 등식(실측 unclipped 기반, 프로덕션 함수 미호출).
        // 실패 분해: fixture 도달 붕괴는 (g) 전제가, 산술 귀결 이탈은 ③ 귀결값 대조가 담당한다 —
        // 이 등식 자체는 clip 결선 유무에만 감응한다.
        assertClipIntersectionEquation(
            label = "fit-floor 진입 상태(상하변)",
            clipped = clipped,
            unclipped = unclipped,
            viewportRect = viewportRect,
            tolerancePx = CLIP_EQUATION_TOLERANCE_PX
        )

        // ③ 귀결값 대조 — ①∧② 의 산술 귀결이 손계산 리터럴과 맞는지 확인.
        assertWithMessage(
            "귀결값 — clipped rect 가 손계산 CLIPPED_EXPECTED 리터럴과 다르다. " +
                "실측=$clipped, 기대=${literalClippedRect()}"
        ).that(rectsWithinTolerance(clipped, literalClippedRect(), CLIP_EQUATION_TOLERANCE_PX)).isTrue()
    }

    /**
     * 조상 clip 봉인의 상시 단언(본 클래스가 본안 소유, 가로 가드는 동형 부착). 이 단언이 직접
     * 호스팅 조상 체인의 실제 구성을 실행마다 드러낸다 — 기대값 0 은 소스 근거(`setContent`
     * 경로가 컴포저블 래퍼 없이 하네스 Box → root 로 전달한다는 실측)를 가지므로 vacuous 관측이
     * 아니며, 조상 0(관측 창 공허) 자체는 [assertNoClipOwningAncestors] 가 별도로 차단한다.
     *
     * # 반경 고지 — 이 봉인이 무엇을 덮지 않는가
     *
     * 조상 한정이다. VIEWPORT_BOX **자신의** clip 은 이 봉인이 아니라 가로 가드의 B 단언(값
     * 동치)이 소유한다 — 세로 가드 단독으로는 미봉인. caller 주입 clip 은 조상이 아니라
     * VIEWPORT_BOX 자기 체인이라 반경 밖이다. 그 밖의 관측 사각(람다형 `graphicsLayer` 는 블록을 관측 scope 에서
     * 실행해 clip 값으로 분류하고 실행하지 못하면 판정불능 FAIL, `placeWithLayer` 는 원리상 관측 불가)의 일반 논거는
     * [com.starpiece.docunote.testing.compose.assertNoClipOwningAncestors] KDoc 이 소유한다.
     */
    @Test
    fun `조상 clip 봉인 — 상시 단언`() {
        hostFixture()
        val node = composeTestRule.onNodeWithTag(EditorCanvasTestTags.VIEWPORT_BOX).fetchSemanticsNode()
        assertNoClipOwningAncestors("VIEWPORT_BOX", node)
    }

    /**
     * 조상 clip 봉인 판별자의 양성 대조 — 최소 조립(clip 을 실제로 부여한 조상 1개 + 자손 프로브)
     * 에서 (i) [collectAncestorClipObservations] 가 그 조상을 정확히 1건 clip 표명으로 검출하고
     * (판별자 생존), (ii) [assertNoClipOwningAncestors] 가 **실제로 FAIL 하며** 그 메시지가 조상
     * 체인(`depth=`)과 위반 조상의 clip 표명 원소(`clip표명=`)를 함께 열거함(단언 본체·메시지
     * 조립 생존)을 확인한다. 채택 사유는 [assertNoClipOwningAncestors] KDoc 의 "양성 대조 레그가
     * 필요한 이유" 절이 소유한다.
     */
    @Test
    fun `조상 clip 봉인 판별자 양성 대조`() {
        composeTestRule.setContent {
            Box(Modifier.clipToBounds()) {
                Box(Modifier.testTag(ANCESTOR_CLIP_SEAL_POSITIVE_PROBE_TAG))
            }
        }
        composeTestRule.waitForIdle()
        val node = composeTestRule.onNodeWithTag(ANCESTOR_CLIP_SEAL_POSITIVE_PROBE_TAG).fetchSemanticsNode()

        val observations = collectAncestorClipObservations(node)
        assertWithMessage(
            "판별자가 최소 조립의 주입 조상(clipToBounds)을 검출하지 못했다 — clip 표명 조상이" +
                " 정확히 1건이어야 한다. 관측=$observations"
        ).that(observations.count { it.clipOwningElements.isNotEmpty() }).isEqualTo(1)

        val failure = assertThrows(AssertionError::class.java) {
            assertNoClipOwningAncestors("PROBE", node)
        }
        assertWithMessage(
            "단언 본체가 FAIL 했지만 조상 체인 열거(depth=)가 메시지에 없다. message=${failure.message}"
        ).that(failure.message.orEmpty()).contains("depth=")
        assertWithMessage(
            "단언 본체가 FAIL 했지만 위반 조상의 clip 표명 원소 열거(clip표명=)가 메시지에 없다 —" +
                " 체인 열거에서 '어느 원소가 clip 을 표명했는가' 가 빠지면 진단력이 사라진다." +
                " message=${failure.message}"
        ).that(failure.message.orEmpty()).contains("clip표명=")
    }

    /**
     * 람다형 graphicsLayer 조상의 분류 대조 — 세로 가드 단독 소유(공용 분기의 생존 증명이라 파일마다 반복할 필요가 없다,
     * DRY). 람다형 `Modifier.graphicsLayer { … }` 는 clip 값을 inspector 값으로 싣지 않아, 판별식은 그 블록을 조상 노드의
     * 크기 · 밀도를 실은 관측 scope 에서 실행해 clip 값을 읽는다([assertNoClipOwningAncestors] KDoc 의 사각 열거 (i)).
     * 네 레그가 그 분류의 네 갈래를 같은 최소 조립(람다형 graphicsLayer 조상 1개 + 자손 프로브)으로 확인한다:
     * ① `clip = true` → clip 소유 + 봉인 FAIL ② clip 을 켜지 않는 블록 → 무해 + 봉인 GREEN ③ 관측 scope 에서만 예외를
     * 던지는 블록 → 판정불능 + 처분 안내를 담은 보수적 FAIL ④ 노드 크기에 기대어 clip 을 켜는 블록 → clip 소유(관측
     * scope 가 노드 크기를 싣는지).
     */
    @Test
    fun `람다형 graphicsLayer 조상 ① clip 을 켜는 블록은 clip 소유로 검출되어 봉인이 FAIL 한다`() {
        val node = hostBlockAncestorProbe { clip = true }

        val observations = collectAncestorClipObservations(node)
        assertWithMessage("블록 실행 결과 clip=true 인 조상이 clip 소유로 검출되지 않았다. 관측=$observations")
            .that(observations.count { it.clipOwningElements.isNotEmpty() }).isEqualTo(1)
        val failure = assertThrows(AssertionError::class.java) { assertNoClipOwningAncestors("PROBE", node) }
        assertWithMessage("봉인 FAIL 이 위반 조상의 clip 표명 원소(clip표명=)를 싣지 않는다. message=${failure.message}")
            .that(failure.message.orEmpty()).contains("clip표명=")
    }

    @Test
    fun `람다형 graphicsLayer 조상 ② clip 을 켜지 않는 블록은 무해로 분류되어 봉인이 통과한다`() {
        val node = hostBlockAncestorProbe { alpha = 0.5f }

        val observations = collectAncestorClipObservations(node)
        assertWithMessage("전제 — 람다형 graphicsLayer 조상이 관측되어야 아래 '없음' 단언이 공허하지 않다. 관측=$observations")
            .that(observations.count { "graphicsLayer" in it.nodeDescription }).isEqualTo(1)
        assertWithMessage("clip 을 켜지 않는 블록의 조상이 clip 소유 · 판정불능으로 분류됐다. 관측=$observations")
            .that(observations.filter { it.clipOwningElements.isNotEmpty() || it.indeterminateElements.isNotEmpty() })
            .isEmpty()
        assertNoClipOwningAncestors("PROBE", node)
    }

    @Test
    fun `람다형 graphicsLayer 조상 ③ 블록을 실행하지 못하면 판정불능으로 보수적 FAIL 한다`() {
        // 실제 layer 갱신의 scope 는 관측 scope 타입이 아니므로 조립은 정상이고, 관측 실행만 예외를 던진다
        val node = hostBlockAncestorProbe {
            if (this is ClipObservationGraphicsLayerScope) error("관측 scope 에서만 던진다")
            clip = true
        }

        val observations = collectAncestorClipObservations(node)
        assertWithMessage("블록 실행이 실패한 조상이 판정불능으로 분류되지 않았다. 관측=$observations")
            .that(observations.count { it.indeterminateElements.isNotEmpty() }).isEqualTo(1)
        val failure = assertThrows(AssertionError::class.java) { assertNoClipOwningAncestors("PROBE", node) }
        assertWithMessage("판정불능 FAIL 이 처분 안내 문구를 담지 않는다. message=${failure.message}")
            .that(failure.message.orEmpty()).contains("판정 불능")
        assertWithMessage(
            "판정불능 FAIL 이 체인 열거에 판정불능 원소(판정불능=)를 싣지 않는다 — 어느 조상이 판정불능인지 지목되지 않으면" +
                " 처분 안내가 무의미하다. message=${failure.message}"
        ).that(failure.message.orEmpty()).contains("판정불능=")
    }

    @Test
    fun `람다형 graphicsLayer 조상 ④ 노드 크기에 기대어 clip 을 켜는 블록도 clip 소유로 검출된다`() {
        val node = hostBlockAncestorProbe { clip = size.width > 0f }

        val observations = collectAncestorClipObservations(node)
        assertWithMessage(
            "노드 크기에 기대어 clip 을 켜는 블록이 clip 소유로 검출되지 않았다 — 관측 scope 가 노드 크기를 싣지 않으면" +
                " 크기가 지정되지 않아 clip=false 로 조용히 지나간다. 관측=$observations"
        ).that(observations.count { it.clipOwningElements.isNotEmpty() }).isEqualTo(1)
    }

    /** 람다형 graphicsLayer([block]) 조상 1개 + 크기 있는 자손 프로브를 조립하고 프로브 노드를 돌려준다. */
    private fun hostBlockAncestorProbe(block: GraphicsLayerScope.() -> Unit): SemanticsNode {
        composeTestRule.setContent {
            Box(Modifier.size(40.dp).graphicsLayer(block)) {
                Box(Modifier.size(10.dp).testTag(ANCESTOR_CLIP_SEAL_BLOCK_PROBE_TAG))
            }
        }
        composeTestRule.waitForIdle()
        return composeTestRule.onNodeWithTag(ANCESTOR_CLIP_SEAL_BLOCK_PROBE_TAG).fetchSemanticsNode()
    }

    private companion object {
        private const val ANCESTOR_CLIP_SEAL_POSITIVE_PROBE_TAG = "ancestorClipSealPositiveProbeV"
        private const val ANCESTOR_CLIP_SEAL_BLOCK_PROBE_TAG = "ancestorClipSealBlockProbeV"

        /** 인셋 가드 선례가 봉인한 캔버스 rect 원점 — 좌 130dp(10 인셋+120 패널) / 상 104dp(40 인셋+64 AppBar). */
        private val BASE_START_DP = 130.dp
        private val BASE_TOP_DP = 104.dp

        /** 캔버스 rect 크기 — 890 = 1020−130(가로), 1146 = 1250−104(세로). */
        private val CANVAS_WIDTH_DP = 890.dp
        private val CANVAS_HEIGHT_DP = 1146.dp

        /**
         * 세로가 긴 커스텀 페이지 — 세로 binding axis 를 강제해 fit-floor(scale=MIN_SCALE) 진입을
         * 조성한다. 가로 가드(wide fixture)의 가로·세로를 전치한 값이다.
         */
        private const val PAGE_WIDTH_PX = 2000f

        /**
         * fixture 불변식 — `PAGE_HEIGHT_PX * MIN_SCALE > CANVAS_HEIGHT_DP` (6000·0.25 = 1500 >
         * 1146) 를 반드시 유지한다. 위반하면 상·하변이 viewport 를 벗어나지 못해 담지 변이 조용히
         * **소멸**하고, 이 클래스의 손계산 리터럴도 전부 무근거가 된다. 런타임 봉인은
         * [assertPremises] 의 (c) 항.
         */
        private const val PAGE_HEIGHT_PX = 6000f

        /** dpi=160(mdpi, density=1.0) 기준 1px = 914_400/160 EMU([PageNavigationGuardHarness.EMU_PER_PX] 참조). */
        private const val PAGE_WIDTH_EMU = PAGE_WIDTH_PX.toLong() * PageNavigationGuardHarness.EMU_PER_PX
        private const val PAGE_HEIGHT_EMU = PAGE_HEIGHT_PX.toLong() * PageNavigationGuardHarness.EMU_PER_PX

        private const val MIN_OVERFLOW_PX = 5.0

        /**
         * fit-floor 진입 상태(scale=[TransformState.MIN_SCALE], centered offsetX/offsetY 보존)의
         * unclipped 좌표를 손으로 계산한 리터럴 — `screenLocal = (content − offset) * scale +
         * pivot * (1 − scale)` 을 [BASE_START_DP]/[BASE_TOP_DP] 로 root 이동한 값이다.
         * offsetX = (contentWidthPx − viewportWidthPx) / 2 = (2000 − 890) / 2 = 555,
         * offsetY(centering 보존 — 주축 밴드 [−573, 5427] 안) = (pageHeightPx − viewportHeightPx) / 2
         * = (6000 − 1146) / 2 = 2427, pivot = (viewportWidthPx / 2, viewportHeightPx / 2) =
         * (445, 573), scale = 0.25.
         * left  = 130 + (0 − 555) * 0.25 + 445 * 0.75 = 325
         * right = 130 + (2000 − 555) * 0.25 + 445 * 0.75 = 825
         * top   = 104 + (0 − 2427) * 0.25 + 573 * 0.75 = −73
         * bottom= 104 + (6000 − 2427) * 0.25 + 573 * 0.75 = 1427
         */
        private fun literalUnclippedRect(): Rect = Rect(left = 325f, top = -73f, right = 825f, bottom = 1427f)

        /** 귀결값 리터럴 — `literalUnclippedRect() ∩ VIEWPORT_RECT((130,104)-(1020,1250))`. */
        private fun literalClippedRect(): Rect = Rect(left = 325f, top = 104f, right = 825f, bottom = 1250f)
    }
}
