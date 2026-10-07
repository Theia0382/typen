package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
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
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.DpiConstants
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.distinctUntilChanged
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * viewport 런타임 center 재발화 보장 결선 Robolectric 봉인.
 *
 * # 목적
 *
 * Editor 진입 시 페이지가 좌상단 `(0,0)` 에 박히는 (가로 중앙 배치 AC1 런타임 미적용) 증상을
 * `snapshotFlow` 재발화 보장 결선이 디바이스 없이 JVM(Robolectric + Compose UI Test) 에서
 * 해소함을 봉인하고, 다음 런타임 정합을 검증한다:
 *
 * - **center 발화**: `LaunchedEffect(Unit){ snapshotFlow{ CenterTrigger(5-field) }
 *   .distinctUntilChanged().collect{ ... } }` 가 측정 완료 시점에 1 회 center commit.
 * - **가드 SSoT**: 진입 가드 [CenterTriggerDecision.shouldCenter] (viewportWidth>0 &&
 *   viewportHeight>0 && cumulativeContentWidthPx>0 && !userHasTransformed) 가 collect 본문에서
 *   fresh 평가되어 측정 프레임 차단 후에도 가드 충족 시점에 재발화·commit.
 * - **렌더 반영**: transformState.offsetX 가 graphicsLayer translationX 에 반영.
 *
 * # 재현 충실성
 *
 * 실제 `EditorCanvas` 는 다수 ViewModel/Koin DI 결합으로 단독 호스팅이 어렵다. 따라서
 * `EditorCanvas.kt` 의 **center 결선부만** 동일하게 재현한 최소 호스팅 컴포저블
 * ([HostCenterWiring])을 사용하되:
 *
 * - 동일한 `LaunchedEffect(Unit){ snapshotFlow{ CenterTrigger(...) }.distinctUntilChanged()
 *   .collect{ ... } }` 재발화 보장 결선(EditorCanvas.kt 의 center 결선과 1:1),
 * - 동일한 가드 SSoT [CenterTriggerDecision.shouldCenter] (width>0 AND height>0 AND
 *   contentWidthPx>0 AND !userHasTransformed),
 * - 동일한 `Box.onSizeChanged { viewportSize = it }` 측정 SSoT,
 * - 동일한 `graphicsLayer { translationX = (-offsetX - visibleW) * scale }`,
 * - **실제 프로덕션 함수** [ViewportManagerImpl.computeInitialTransform] /
 *   [TransformState.centered] 호출
 *
 * 을 그대로 사용한다. 프로덕션 로직은 수정하지 않으며 진단 관찰 hook 만 추가한다. 프로덕션
 * `CenterTrigger` 는 file-private 이므로, 동치 비교(distinctUntilChanged) 단위를 재현하는
 * 테스트 로컬 [HostTrigger] 를 동일 5-필드로 사용한다(가드 술어는 프로덕션 SSoT 직접 호출).
 *
 * # 진단 계측 (테스트 전용 관찰)
 *
 * - `effectEntries`: center effect 본문 진입 횟수
 * - `lastGuard`: effect 본문 진입 시점의 가드 3값(viewportSize / contentWidthPx / userHasTransformed)
 * - `lastComputedOffsetX`: computeInitialTransform 반환 offsetX
 * - `committedOffsetX`: transformState 에 실제 set 된 offsetX
 * - `lastTranslationX`: graphicsLayer 람다가 렌더 시점에 read 한 translationX
 *
 * # 환경
 *
 * landscape viewport(폭 > 높이, contentWidth < viewportWidth) + portrait A4 문서. 첫 컴포지션 +
 * onSizeChanged 측정을 `createComposeRule` 로 구동하여 런타임 발화/적용을 관측한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class EditorCanvasCenterWiringDiagnosticTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /**
     * center effect 결선 + graphicsLayer 소비의 런타임 관찰값을 모으는 진단 컨테이너.
     * 모든 필드는 Compose 외부(테스트 스레드 / effect 스레드)에서 읽히므로 가시성 안전 타입 사용.
     */
    class Diagnostics {
        val effectEntries = AtomicInteger(0)

        @Volatile var lastGuardViewportWidth: Int = -1
        @Volatile var lastGuardContentWidthPx: Float = Float.NaN
        @Volatile var lastGuardUserHasTransformed: Boolean = false
        @Volatile var guardPassed: Boolean = false

        @Volatile var lastComputedOffsetX: Float = Float.NaN

        // transformState 에 실제 commit 된 offsetX (graphicsLayer 가 read 하는 그 값).
        @Volatile var committedOffsetX: Float = Float.NaN

        // graphicsLayer 람다가 렌더 시점 read 한 translationX (렌더에 실제 반영된 변환).
        @Volatile var lastTranslationX: Float = Float.NaN
        @Volatile var lastVisibleWidthPx: Float = Float.NaN

        // center commit 1 회 발생 후 추가 commit 여부 봉인용 — center write 진입 횟수.
        val commitCount = AtomicInteger(0)

        // transformState 에 commit 된 scale (zoom 후 center scale 리셋 봉인용, AC3).
        @Volatile var committedScale: Float = Float.NaN
    }

    /**
     * 프로덕션 [CenterTrigger] (file-private) 의 동치 비교(distinctUntilChanged) 단위를 재현하는
     * 테스트 로컬 트리거. 동일 5-필드 — snapshotFlow 재방출 동치(`==`)가 프로덕션과 동일하게
     * 동작하도록 한다. 가드 평가는 프로덕션 [CenterTriggerDecision.shouldCenter] 를 직접 호출한다.
     */
    private data class HostTrigger(
        val viewportWidth: Int,
        val viewportHeight: Int,
        val contentWidthPx: Float,
        val userHasTransformed: Boolean,
        val documentId: DocumentId
    )

    /**
     * EditorCanvas.kt 의 center 결선부 최소 재현 호스팅 컴포저블.
     *
     * 결선은 EditorCanvas.kt 와 1:1 대응한다(주석에 원본 라인 부기). 실제 프로덕션
     * [ViewportManagerImpl] 인스턴스를 사용하여 computeInitialTransform 을 호출한다.
     */
    @Composable
    private fun HostCenterWiring(
        document: Document,
        viewportCalculator: ViewportManagerImpl,
        diag: Diagnostics,
        modifier: Modifier = Modifier
    ) {
        // EditorCanvas.kt DPI SSoT 와 동일.
        val density = LocalDensity.current
        val dpi = remember(density) { DpiConstants.densityToDpi(density.density) }

        // EditorCanvas.kt transformState — 키 없는 remember.
        var transformState by remember { mutableStateOf(TransformState.IDENTITY) }

        // EditorCanvas.kt viewportSize — onSizeChanged 측정 SSoT.
        var viewportSize by remember { mutableStateOf(IntSize.Zero) }

        // EditorCanvas.kt userHasTransformed 가드.
        var userHasTransformed by remember { mutableStateOf(false) }

        // EditorCanvas.kt cumulativeContentWidthPx — composition 중 동기 산출.
        val cumulativeContentWidthPx = remember(document, dpi) {
            viewportCalculator.computeCumulativeContentWidthPx(document, dpi)
        }

        // EditorCanvas.kt document.id reset effect 와 동일.
        LaunchedEffect(document.id) {
            userHasTransformed = false
        }

        // EditorCanvas.kt center 결선 1:1 — snapshotFlow 다값 관찰 재발화 보장 결선.
        //   viewportSize.width/height / contentWidth / userHasTransformed / document.id 중
        //   어느 값이 바뀌어도 cold Flow 가 재방출 → 측정 프레임 가드 차단 후에도 가드 충족
        //   시점에 재발화하여 center commit 보장. 가드는 프로덕션 SSoT shouldCenter 직접 호출.
        LaunchedEffect(Unit) {
            snapshotFlow {
                HostTrigger(
                    viewportWidth = viewportSize.width,
                    viewportHeight = viewportSize.height,
                    contentWidthPx = cumulativeContentWidthPx,
                    userHasTransformed = userHasTransformed,
                    documentId = document.id
                )
            }
                .distinctUntilChanged()
                .collect { trigger ->
                    diag.effectEntries.incrementAndGet()
                    diag.lastGuardViewportWidth = trigger.viewportWidth
                    diag.lastGuardContentWidthPx = trigger.contentWidthPx
                    diag.lastGuardUserHasTransformed = trigger.userHasTransformed
                    if (CenterTriggerDecision.shouldCenter(
                            viewportWidth = trigger.viewportWidth,
                            viewportHeight = trigger.viewportHeight,
                            contentWidthPx = trigger.contentWidthPx,
                            userHasTransformed = trigger.userHasTransformed
                        )
                    ) {
                        diag.guardPassed = true
                        val computed = viewportCalculator.computeInitialTransform(
                            document = document,
                            viewportSize = viewportSize,
                            dpi = dpi
                        )
                        diag.lastComputedOffsetX = computed.offsetX
                        transformState = computed
                        diag.committedOffsetX = transformState.offsetX
                        diag.committedScale = transformState.scale
                        diag.commitCount.incrementAndGet()
                    }
                }
        }

        // EditorCanvas.kt onSizeChanged 측정 단일 SSoT 와 동일.
        Box(
            modifier = modifier.onSizeChanged { newSize ->
                viewportSize = newSize
            }
        ) {
            // EditorCanvas.kt visibleSize 산출과 동일.
            val clampedScale = transformState.scale.coerceIn(
                TransformState.MIN_SCALE,
                TransformState.MAX_SCALE
            )
            val visibleWidthPx = viewportSize.width.toFloat() / clampedScale
            val visibleHeightPx = viewportSize.height.toFloat() / clampedScale

            // EditorCanvas.kt graphicsLayer translationX 소비와 동일 (렌더 반영 관측).
            val paddedInnerWidthPx = cumulativeContentWidthPx + 2f * visibleWidthPx
            val paddedInnerHeightPx = 1f + 2f * visibleHeightPx
            Box(
                modifier = Modifier
                    .requiredSize(
                        width = with(density) { paddedInnerWidthPx.toDp() },
                        height = with(density) { paddedInnerHeightPx.toDp() }
                    )
                    .graphicsLayer {
                        val tx = (-transformState.offsetX - visibleWidthPx) * transformState.scale
                        diag.lastTranslationX = tx
                        diag.lastVisibleWidthPx = visibleWidthPx
                        translationX = tx
                        translationY = (-transformState.offsetY - visibleHeightPx) * transformState.scale
                        scaleX = transformState.scale
                        scaleY = transformState.scale
                        // EditorCanvas.kt 와 동일 — graphicsLayer pivot 을 viewport 중앙 screen
                        //   point (Px, Py) 에 고정 (Px/paddedW, Py/paddedH fraction). scale-불변 중앙.
                        transformOrigin = TransformOrigin(
                            pivotFractionX = (viewportSize.width.toFloat() / 2f) / paddedInnerWidthPx,
                            pivotFractionY = (viewportSize.height.toFloat() / 2f) / paddedInnerHeightPx
                        )
                    }
            ) {}
        }
    }

    /**
     * 핵심 진단: landscape viewport + portrait A4 문서로 첫 컴포지션 + 측정을 구동한 뒤
     * effect 발화 / 가드 / offsetX / translationX 를 캡처하여 (a)/(b)/(c) 를 분별한다.
     */
    @Test
    fun diagnose_center_wiring_runtime_emission() {
        val document = buildSinglePagePortraitA4Document()
        val viewportCalculator = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val diag = Diagnostics()

        // landscape viewport: 폭 2000 > 높이 1200, contentWidth(A4 ~1322px @160dpi) < 2000.
        val viewportWidth = 2000
        val viewportHeight = 1200

        composeTestRule.setContent {
            // 외곽을 명시 size 로 강제하여 onSizeChanged 가 비-Zero 로 발화하도록 한다.
            Box(
                modifier = Modifier.requiredSize(
                    width = with(LocalDensity.current) { viewportWidth.toDp() },
                    height = with(LocalDensity.current) { viewportHeight.toDp() }
                )
            ) {
                HostCenterWiring(
                    document = document,
                    viewportCalculator = viewportCalculator,
                    diag = diag,
                    modifier = Modifier.requiredSize(
                        width = with(LocalDensity.current) { viewportWidth.toDp() },
                        height = with(LocalDensity.current) { viewportHeight.toDp() }
                    )
                )
            }
        }

        composeTestRule.waitForIdle()

        // 기대값 계산 (DEFAULT_DPI = 160).
        val dpi = CoordinateSystem.DEFAULT_DPI
        val contentWidthPx = viewportCalculator.computeCumulativeContentWidthPx(document, dpi)
        val firstPageHeightPx = viewportCalculator.computeFitBoxPx(document, dpi).second
        // 가로 중앙 (X 중앙 수렴) — scale 무관. offsetX = (contentW − viewportW)/2 < 0.
        val expectedCenterOffsetX = (contentWidthPx - viewportWidth.toFloat()) / 2f
        // fit-whole scale (binding axis = 세로) < 1.0.
        val expectedScale = TransformState.computeFitScale(
            viewportWidthPx = viewportWidth.toFloat(),
            viewportHeightPx = viewportHeight.toFloat(),
            fitWidthPx = contentWidthPx,
            fitHeightPx = firstPageHeightPx
        )
        // graphicsLayer translationX @ fit-whole center = (-offsetX − visibleW) * scale,
        //   visibleW = viewportWidth / scale → (-offsetX * scale − viewportWidth).
        val visibleWidthAtFit = viewportWidth.toFloat() / expectedScale
        val expectedTranslationX = (-expectedCenterOffsetX - visibleWidthAtFit) * expectedScale

        // === 진단 리포트 (테스트 로그로 캡처) ===
        println("=== DOCUNOTE-205 center wiring 진단 ===")
        println("contentWidthPx           = $contentWidthPx")
        println("viewport                 = ${viewportWidth}x$viewportHeight (landscape)")
        println("effectEntries            = ${diag.effectEntries.get()}")
        println("guard.viewportWidth      = ${diag.lastGuardViewportWidth}")
        println("guard.contentWidthPx     = ${diag.lastGuardContentWidthPx}")
        println("guard.userHasTransformed = ${diag.lastGuardUserHasTransformed}")
        println("guardPassed              = ${diag.guardPassed}")
        println("computedOffsetX          = ${diag.lastComputedOffsetX} (기대 center ≈ $expectedCenterOffsetX)")
        println("committedOffsetX         = ${diag.committedOffsetX}")
        println("renderedTranslationX     = ${diag.lastTranslationX} (기대 center ≈ $expectedTranslationX)")
        println("renderedVisibleWidthPx   = ${diag.lastVisibleWidthPx}")

        // === (a)/(b)/(c) 분별 단언 ===
        // 본 테스트는 "증상 재현"이 아니라 "결선이 정상 동작함"을 기대값으로 단언한다.
        // 만약 런타임 center 가 동작하면 PASS → 최소 재현 호스팅에서는 결선이 정상임을 의미(증상 미재현).
        // 만약 실패하면 어느 단계에서 끊겼는지 위 println 으로 (a)/(b)/(c) 가 드러난다.

        // (a) center effect 발화 여부
        assertThat(diag.effectEntries.get()).isGreaterThan(0)

        // (b) 가드 통과 + offsetX commit
        assertThat(diag.guardPassed).isTrue()
        assertThat(diag.committedOffsetX).isWithin(0.5f).of(expectedCenterOffsetX)
        // center 는 음수 offsetX (좌상단 IDENTITY=0 과 구별)
        assertThat(diag.committedOffsetX).isLessThan(0f)
        // fit-whole retarget → commit 된 scale 이 fit-whole scale (< 1.0) 로 적용됨 (좌상단 IDENTITY
        //   scale 1.0 과 구별 — scale-불변 정중앙 진입 봉인).
        assertThat(diag.committedScale).isWithin(0.0001f).of(expectedScale)
        assertThat(diag.committedScale).isLessThan(1.0f)

        // (c) graphicsLayer 렌더 반영
        assertThat(diag.lastTranslationX).isWithin(0.5f).of(expectedTranslationX)
    }

    /**
     * 봉인 방향 반전 — snapshotFlow 재발화 보장 결선이 측정 프레임 가드 차단 후에도 가드 충족
     * 시점에 재center commit 함을 봉인한다(AC4 런타임 가드).
     *
     * 시나리오: 측정 프레임에 `userHasTransformed = true`(가드 차단) 로 시작 → 측정 후
     * `userHasTransformed = false` 복귀. 단일 키(viewportSize) 결선이라면 키 불변으로 비재발화하여
     * 좌상단 IDENTITY 에 고착되지만, snapshotFlow 결선은 `userHasTransformed` false 복귀(비-키
     * 입력 변화)에 재방출하여 가드 충족 시점에 center 를 commit 한다. 따라서 `guardPassed=true`,
     * `committedOffsetX≈expectedCenterOffsetX(<0)` 로 봉인(기존 NaN 비재발화 봉인을 반전).
     */
    @Test
    fun refire_after_gate_release_commits_center() {
        val document = buildSinglePagePortraitA4Document()
        val viewportCalculator = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val diag = Diagnostics()
        // 측정 프레임에 가드를 막는 조건을 강제 주입하는 변형 호스팅.
        var blockGuardOnFirstMeasure = true

        val viewportWidth = 2000
        val viewportHeight = 1200

        composeTestRule.setContent {
            val density = LocalDensity.current
            val dpi = remember(density) { DpiConstants.densityToDpi(density.density) }
            var transformState by remember { mutableStateOf(TransformState.IDENTITY) }
            var viewportSize by remember { mutableStateOf(IntSize.Zero) }
            // 측정 프레임에 true 로 시작(가드 차단) → 재발화 보장 확인용.
            var userHasTransformed by remember { mutableStateOf(true) }
            val cumulativeContentWidthPx = remember(document, dpi) {
                viewportCalculator.computeCumulativeContentWidthPx(document, dpi)
            }

            // 측정 프레임에 가드를 풀어주는 보조 effect — viewportSize 측정 완료(width>0)를 관찰하여
            //   userHasTransformed 를 false 로 복귀시킨다(비-키 입력 변화 유도). snapshotFlow 결선이
            //   이 변화에 재방출하는지를 검증.
            LaunchedEffect(Unit) {
                snapshotFlow { viewportSize.width > 0 }
                    .distinctUntilChanged()
                    .collect { measured ->
                        if (measured && blockGuardOnFirstMeasure) {
                            blockGuardOnFirstMeasure = false
                            userHasTransformed = false
                        }
                    }
            }

            // center 결선 — 프로덕션과 동일 snapshotFlow 재발화 보장.
            LaunchedEffect(Unit) {
                snapshotFlow {
                    HostTrigger(
                        viewportWidth = viewportSize.width,
                        viewportHeight = viewportSize.height,
                        contentWidthPx = cumulativeContentWidthPx,
                        userHasTransformed = userHasTransformed,
                        documentId = document.id
                    )
                }
                    .distinctUntilChanged()
                    .collect { trigger ->
                        diag.effectEntries.incrementAndGet()
                        diag.lastGuardUserHasTransformed = trigger.userHasTransformed
                        if (CenterTriggerDecision.shouldCenter(
                                viewportWidth = trigger.viewportWidth,
                                viewportHeight = trigger.viewportHeight,
                                contentWidthPx = trigger.contentWidthPx,
                                userHasTransformed = trigger.userHasTransformed
                            )
                        ) {
                            diag.guardPassed = true
                            val computed = viewportCalculator.computeInitialTransform(document, viewportSize, dpi)
                            transformState = computed
                            diag.committedOffsetX = transformState.offsetX
                            diag.commitCount.incrementAndGet()
                        }
                    }
            }

            Box(
                modifier = Modifier
                    .requiredSize(
                        width = with(density) { viewportWidth.toDp() },
                        height = with(density) { viewportHeight.toDp() }
                    )
                    .onSizeChanged { viewportSize = it }
            ) {}
        }

        composeTestRule.waitForIdle()

        val dpi = CoordinateSystem.DEFAULT_DPI
        val contentWidthPx = viewportCalculator.computeCumulativeContentWidthPx(document, dpi)
        val expectedCenterOffsetX = -(viewportWidth.toFloat() - contentWidthPx) / 2f

        println("=== refire after gate release ===")
        println("effectEntries     = ${diag.effectEntries.get()}")
        println("guardPassed       = ${diag.guardPassed}")
        println("committedOffsetX  = ${diag.committedOffsetX} (기대 center ≈ $expectedCenterOffsetX)")
        println("commitCount       = ${diag.commitCount.get()}")

        // 측정 프레임에 가드 차단됐으나, userHasTransformed false 복귀로 snapshotFlow 재발화 →
        //   가드 충족 시점에 center commit. 좌상단 고착 차단(AC1 런타임 해소 봉인).
        assertThat(diag.guardPassed).isTrue()
        assertThat(diag.committedOffsetX).isWithin(0.5f).of(expectedCenterOffsetX)
        assertThat(diag.committedOffsetX).isLessThan(0f)
    }

    /**
     * AC2/AC3 선행-commit-후-억제 회귀(§2.6 (c), R1) — `distinctUntilChanged + collect` 결선이
     * **center 1 회 정상 commit 이후** 트리거 재방출에 추가 commit 하지 않고 사용자 조작을
     * 보존함을 봉인한다(가드 술어 단독 단위 테스트와 구별되는 결선 억제 경로).
     *
     * 3-phase 결정론적 구동:
     * 1. `userHasTransformed=false` 로 측정 시작 → center 1 회 정상 commit(offsetX<0, commitCount=1).
     * 2. 사용자 조작 모사 — `userHasTransformed=true` + zoom `scale=2.0` 적용(onViewportTransform
     *    합류점 모사).
     * 3. height-only 트리거 1 회 변동 → snapshotFlow 재방출. 가드 `!userHasTransformed` 차단으로:
     *    - center 재commit 없음 → `commitCount` 가 1 에서 불변, `committedOffsetX` 가 Phase 1 center
     *      값으로 보존(AC2 offset 보존).
     *    - `transformState.scale` 이 `DEFAULT_SCALE(1.0)` 으로 리셋되지 않고 zoom scale(2.0) 보존(AC3).
     *
     * 새 다입력 관찰이 신설한 과발화 위험(R1/R4)의 flow 결선 경로를 직접 봉인한다(단일 결선으로
     * AC2+AC3 동시 커버, KISS).
     */
    @Test
    fun suppressed_after_user_transform_preserves_offset_and_scale() {
        val document = buildSinglePagePortraitA4Document()
        val viewportCalculator = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val diag = Diagnostics()

        val viewportWidth = 2000
        val viewportHeight = 1200

        // 결정론적 phasing 입력 — setContent 밖 hoist (swap 회귀와 동일 패턴).
        val userTransformedState = mutableStateOf(false)
        val extraHeightState = mutableStateOf(0)
        // transformState 를 Phase 2 zoom 모사로 직접 조작하기 위해 hoist.
        val transformStateHolder = mutableStateOf(TransformState.IDENTITY)

        composeTestRule.setContent {
            val density = LocalDensity.current
            val dpi = remember(density) { DpiConstants.densityToDpi(density.density) }
            var transformState by transformStateHolder
            var viewportSize by remember { mutableStateOf(IntSize.Zero) }
            val userHasTransformed by userTransformedState
            val extraHeight by extraHeightState
            val cumulativeContentWidthPx = remember(document, dpi) {
                viewportCalculator.computeCumulativeContentWidthPx(document, dpi)
            }

            LaunchedEffect(Unit) {
                snapshotFlow {
                    HostTrigger(
                        viewportWidth = viewportSize.width,
                        viewportHeight = viewportSize.height + extraHeight,
                        contentWidthPx = cumulativeContentWidthPx,
                        userHasTransformed = userHasTransformed,
                        documentId = document.id
                    )
                }
                    .distinctUntilChanged()
                    .collect { trigger ->
                        diag.effectEntries.incrementAndGet()
                        if (CenterTriggerDecision.shouldCenter(
                                viewportWidth = trigger.viewportWidth,
                                viewportHeight = trigger.viewportHeight,
                                contentWidthPx = trigger.contentWidthPx,
                                userHasTransformed = trigger.userHasTransformed
                            )
                        ) {
                            diag.guardPassed = true
                            transformState = viewportCalculator.computeInitialTransform(document, viewportSize, dpi)
                            diag.committedOffsetX = transformState.offsetX
                            diag.commitCount.incrementAndGet()
                        }
                        // 현재 transformState 의 scale 을 매 방출 시 기록(리셋 여부 관측).
                        diag.committedScale = transformState.scale
                    }
            }

            Box(
                modifier = Modifier
                    .requiredSize(
                        width = with(density) { viewportWidth.toDp() },
                        height = with(density) { viewportHeight.toDp() }
                    )
                    .onSizeChanged { viewportSize = it }
            ) {}
        }

        val dpi = CoordinateSystem.DEFAULT_DPI
        val contentWidthPx = viewportCalculator.computeCumulativeContentWidthPx(document, dpi)
        val expectedCenterOffsetX = -(viewportWidth.toFloat() - contentWidthPx) / 2f

        // Phase 1 — 측정 → center 1 회 정상 commit.
        composeTestRule.waitForIdle()
        val commitCountAfterCenter = diag.commitCount.get()
        val offsetXAfterCenter = diag.committedOffsetX

        // Phase 2 — 사용자 조작 모사: 가드 true + zoom scale 2.0 직접 적용.
        composeTestRule.runOnIdle {
            transformStateHolder.value = transformStateHolder.value.copy(scale = 2.0f)
            userTransformedState.value = true
        }
        composeTestRule.waitForIdle()

        // Phase 3 — height-only 트리거 변동 → 재방출. 가드 차단으로 center 미commit.
        composeTestRule.runOnIdle { extraHeightState.value = 1 }
        composeTestRule.waitForIdle()

        val commitCountAfterSuppress = diag.commitCount.get()
        val offsetXAfterSuppress = diag.committedOffsetX

        println("=== suppressed after user transform (3-phase) ===")
        println("center : commitCount=$commitCountAfterCenter offsetX=$offsetXAfterCenter (center ≈ $expectedCenterOffsetX)")
        println("suppress: commitCount=$commitCountAfterSuppress offsetX=$offsetXAfterSuppress")
        println("committedScale = ${diag.committedScale}")

        // Phase 1 — center 1 회 정상 commit(좌상단 IDENTITY 아님).
        assertThat(commitCountAfterCenter).isEqualTo(1)
        assertThat(offsetXAfterCenter).isWithin(0.5f).of(expectedCenterOffsetX)
        assertThat(offsetXAfterCenter).isLessThan(0f)

        // Phase 3 — 조작 후 트리거 재방출됐어도 가드 차단으로 추가 commit 없음(AC2 offset 보존).
        assertThat(commitCountAfterSuppress).isEqualTo(commitCountAfterCenter)
        assertThat(offsetXAfterSuppress).isEqualTo(offsetXAfterCenter)
        // zoom scale(2.0) 보존 — DEFAULT_SCALE(1.0) 리셋 부재(AC3).
        assertThat(diag.committedScale).isWithin(0.001f).of(2.0f)
    }

    /**
     * height 축 재발화 회귀(§2.6 (d)) — width 선측정(`height==0`) 중간 프레임이 IDENTITY 를
     * commit·소진하지 않고, height 지연 측정 완료 시 `viewportHeight` 트리거 필드 변화로 재방출하여
     * center 가 1 회 commit 됨을 봉인한다(height 게이트 실증, R7).
     *
     * 시나리오: viewportSize 를 `width>0 & height==0`(예: 2000x0) 로 1 회 set → 이후
     * `height>0`(1200) 로 완료. width-only 프레임에서는 `shouldCenter=false`(height==0 게이트) 로
     * IDENTITY 미commit, height 완료 후 center commit.
     */
    @Test
    fun height_completion_refires_center_no_identity_consumption() {
        val document = buildSinglePagePortraitA4Document()
        val viewportCalculator = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val diag = Diagnostics()

        val viewportWidth = 2000
        val viewportHeight = 1200

        composeTestRule.setContent {
            val density = LocalDensity.current
            val dpi = remember(density) { DpiConstants.densityToDpi(density.density) }
            var transformState by remember { mutableStateOf(TransformState.IDENTITY) }
            // 측정 시뮬레이션 — 직접 set 으로 width-first / height-later 단계화.
            var viewportSize by remember { mutableStateOf(IntSize.Zero) }
            var userHasTransformed by remember { mutableStateOf(false) }
            val cumulativeContentWidthPx = remember(document, dpi) {
                viewportCalculator.computeCumulativeContentWidthPx(document, dpi)
            }

            // 단계화: Zero → (width>0, height==0) → (width>0, height>0).
            LaunchedEffect(Unit) {
                viewportSize = IntSize(viewportWidth, 0)
                // height==0 프레임이 snapshotFlow 에 방출되도록 idle 양보.
                kotlinx.coroutines.yield()
                viewportSize = IntSize(viewportWidth, viewportHeight)
            }

            LaunchedEffect(Unit) {
                snapshotFlow {
                    HostTrigger(
                        viewportWidth = viewportSize.width,
                        viewportHeight = viewportSize.height,
                        contentWidthPx = cumulativeContentWidthPx,
                        userHasTransformed = userHasTransformed,
                        documentId = document.id
                    )
                }
                    .distinctUntilChanged()
                    .collect { trigger ->
                        diag.effectEntries.incrementAndGet()
                        if (CenterTriggerDecision.shouldCenter(
                                viewportWidth = trigger.viewportWidth,
                                viewportHeight = trigger.viewportHeight,
                                contentWidthPx = trigger.contentWidthPx,
                                userHasTransformed = trigger.userHasTransformed
                            )
                        ) {
                            diag.guardPassed = true
                            transformState = viewportCalculator.computeInitialTransform(document, viewportSize, dpi)
                            diag.committedOffsetX = transformState.offsetX
                            diag.commitCount.incrementAndGet()
                        }
                    }
            }
        }

        composeTestRule.waitForIdle()

        val dpi = CoordinateSystem.DEFAULT_DPI
        val contentWidthPx = viewportCalculator.computeCumulativeContentWidthPx(document, dpi)
        val expectedCenterOffsetX = -(viewportWidth.toFloat() - contentWidthPx) / 2f

        println("=== height completion refire ===")
        println("effectEntries     = ${diag.effectEntries.get()}")
        println("commitCount       = ${diag.commitCount.get()}")
        println("committedOffsetX  = ${diag.committedOffsetX} (기대 center ≈ $expectedCenterOffsetX)")

        // width-only(height==0) 프레임이 IDENTITY 를 commit·소진하지 않고, height 완료 후
        //   center 1 회 commit. 좌상단 고착이 height 축에서 재현되지 않음(R7 봉인).
        assertThat(diag.commitCount.get()).isEqualTo(1)
        assertThat(diag.guardPassed).isTrue()
        assertThat(diag.committedOffsetX).isWithin(0.5f).of(expectedCenterOffsetX)
        assertThat(diag.committedOffsetX).isLessThan(0f)
    }

    /**
     * D4 문서 swap 1회 재center 회귀 — `document.id` A→B 전환 시 `HostCenterWiring` 내
     * `LaunchedEffect(document.id){ userHasTransformed = false }` 가 가드를 reset 하고,
     * snapshotFlow 트리거 필드 `documentId` 변화가 재방출을 유발하여 **새 문서 center 로 1회
     * 재center commit** 됨을 봉인한다(D4 / R5).
     *
     * 시나리오:
     * 1. 문서 A(A4 portrait) 진입 → 측정 완료 후 center commit(offsetX_A < 0).
     * 2. 사용자 조작 모사: `userHasTransformed = true` 로 강제(이후 동일 문서면 억제).
     * 3. 문서 B(다른 `DocumentId`) 로 swap → reset effect 가 `userHasTransformed=false`,
     *    트리거 `documentId` 변화로 재방출 → 새 문서 center 로 1회 재center commit.
     *
     * 단언: swap 후 `commitCount == A 진입분 + 1`(정확히 1 회 추가 재center), `committedOffsetX`
     * 가 문서 B center(<0)로 갱신. 이전 transform 누출 없음의 봉인은 commitCount delta(정확히 +1)
     * 가 담당한다 — 본 fixture 는 A/B 가 동일 A4 구조라 center offsetX 값이 같으므로, offsetX 값
     * 단언은 fresh B-center 와 leaked A-center 를 구별하지 못한다(누출 가드 = commitCount delta).
     */
    @Test
    fun document_id_swap_refires_center_once_for_new_document() {
        // A 와 B 는 서로 다른 DocumentId(generate 기본). 동일 A4 구조이나 트리거 documentId 필드가 달라
        //   distinctUntilChanged 가 재방출하도록 한다.
        val documentA = buildSinglePagePortraitA4Document()
        val documentB = buildSinglePagePortraitA4Document()
        val viewportCalculator = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val diag = Diagnostics()

        val viewportWidth = 2000
        val viewportHeight = 1200

        // 테스트 스레드가 idle barrier 사이에서 결정론적으로 mutate 하는 호스팅 입력.
        //   (A center 정착 → 조작 모사 → B swap 을 명시적 phase 로 분리하여 distinctUntilChanged
        //   collapse 레이스를 제거.)
        val documentState = mutableStateOf<Document>(documentA)
        val userTransformedState = mutableStateOf(false)

        composeTestRule.setContent {
            val density = LocalDensity.current
            val dpi = remember(density) { DpiConstants.densityToDpi(density.density) }
            var transformState by remember { mutableStateOf(TransformState.IDENTITY) }
            var viewportSize by remember { mutableStateOf(IntSize.Zero) }
            val document by documentState
            val userHasTransformed by userTransformedState

            val cumulativeContentWidthPx = remember(document, dpi) {
                viewportCalculator.computeCumulativeContentWidthPx(document, dpi)
            }

            // 프로덕션 동일 — EditorCanvas.kt 의 document.id reset effect. id 변화 시
            //   userHasTransformed 를 false 로 복귀시켜 swap 재center 를 가능하게 한다.
            LaunchedEffect(document.id) {
                userTransformedState.value = false
            }

            // center 결선 — 프로덕션과 동일 snapshotFlow 재발화 보장(documentId 필드 포함).
            LaunchedEffect(Unit) {
                snapshotFlow {
                    HostTrigger(
                        viewportWidth = viewportSize.width,
                        viewportHeight = viewportSize.height,
                        contentWidthPx = cumulativeContentWidthPx,
                        userHasTransformed = userHasTransformed,
                        documentId = document.id
                    )
                }
                    .distinctUntilChanged()
                    .collect { trigger ->
                        diag.effectEntries.incrementAndGet()
                        if (CenterTriggerDecision.shouldCenter(
                                viewportWidth = trigger.viewportWidth,
                                viewportHeight = trigger.viewportHeight,
                                contentWidthPx = trigger.contentWidthPx,
                                userHasTransformed = trigger.userHasTransformed
                            )
                        ) {
                            diag.guardPassed = true
                            transformState = viewportCalculator.computeInitialTransform(document, viewportSize, dpi)
                            diag.committedOffsetX = transformState.offsetX
                            diag.commitCount.incrementAndGet()
                        }
                    }
            }

            Box(
                modifier = Modifier
                    .requiredSize(
                        width = with(density) { viewportWidth.toDp() },
                        height = with(density) { viewportHeight.toDp() }
                    )
                    .onSizeChanged { viewportSize = it }
            ) {}
        }

        val dpi = CoordinateSystem.DEFAULT_DPI
        val contentWidthPxA = viewportCalculator.computeCumulativeContentWidthPx(documentA, dpi)
        val expectedCenterOffsetXA = -(viewportWidth.toFloat() - contentWidthPxA) / 2f
        val contentWidthPxB = viewportCalculator.computeCumulativeContentWidthPx(documentB, dpi)
        val expectedCenterOffsetXB = -(viewportWidth.toFloat() - contentWidthPxB) / 2f

        // Phase 1 — 문서 A 진입 center 정착.
        composeTestRule.waitForIdle()
        val commitCountAfterA = diag.commitCount.get()
        val offsetXAfterA = diag.committedOffsetX

        // Phase 2 — 사용자 조작 모사(userHasTransformed=true) → 동일 문서면 이후 억제.
        composeTestRule.runOnIdle { userTransformedState.value = true }
        composeTestRule.waitForIdle()

        // Phase 3 — 문서 B swap. reset effect 가 userHasTransformed=false 복귀 + documentId 필드
        //   변화로 snapshotFlow 재방출 → 새 문서 center 1회 재center commit.
        composeTestRule.runOnIdle { documentState.value = documentB }
        composeTestRule.waitForIdle()

        val commitCountAfterSwap = diag.commitCount.get()
        val offsetXAfterSwap = diag.committedOffsetX

        println("=== document.id swap refire ===")
        println("A center  : commitCount=$commitCountAfterA offsetX=$offsetXAfterA (A center ≈ $expectedCenterOffsetXA)")
        println("B swap    : commitCount=$commitCountAfterSwap offsetX=$offsetXAfterSwap (B center ≈ $expectedCenterOffsetXB)")

        // A 진입 시 center 1회 commit(좌상단 IDENTITY 아님, A center).
        assertThat(diag.guardPassed).isTrue()
        assertThat(commitCountAfterA).isEqualTo(1)
        assertThat(offsetXAfterA).isWithin(0.5f).of(expectedCenterOffsetXA)

        // B swap 후 정확히 1회 추가 재center(A center 1 + B swap 1 = 2). 이전 transform 누출 없이
        //   최종 committedOffsetX 는 문서 B center 산식 결과와 일치(<0).
        assertThat(commitCountAfterSwap).isEqualTo(commitCountAfterA + 1)
        assertThat(offsetXAfterSwap).isWithin(0.5f).of(expectedCenterOffsetXB)
        assertThat(offsetXAfterSwap).isLessThan(0f)
    }

    /**
     * D4 보존측 회귀 — 동일 문서 편집(객체 교체, `DocumentId` 불변)에는 재center 가 발생하지
     * 않아 사용자 조작이 보존됨을 봉인한다(R5). swap 회귀의 음성 대조군.
     *
     * 시나리오: 동일 `DocumentId` 를 공유하는 두 `Document` 인스턴스(편집 모사)로 교체. 측정
     * 완료 후 `userHasTransformed=true`(조작 모사) 강제 → 동일 id 새 객체로 교체.
     *
     * 억제는 두 경로가 협력한다: (1) 교체 후 트리거 5-필드(documentId/contentWidth/viewport/
     * userHasTransformed)가 직전 방출과 완전히 동일하므로 `distinctUntilChanged` 가 emission 을
     * 상류에서 collapse 하여 collect 가 재진입하지 않고, (2) 설령 어떤 필드 변동으로 재방출되어도
     * 가드 `!userHasTransformed` 가 fallback 으로 차단한다. 둘 중 어느 경로로도 center 미commit.
     *
     * 단언: `committedOffsetX` 가 center 로 재set 되지 않음(조작 후 시점 commitCount 미증가).
     */
    @Test
    fun same_document_id_edit_preserves_transform_no_refire() {
        val sharedId = DocumentId.generate()
        val documentV1 = buildSinglePagePortraitA4Document(id = sharedId)
        // 동일 id, 다른 인스턴스(편집 모사).
        val documentV2 = buildSinglePagePortraitA4Document(id = sharedId)
        val viewportCalculator = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val diag = Diagnostics()

        val viewportWidth = 2000
        val viewportHeight = 1200

        // swap 회귀와 동일한 결정론적 phasing 호스팅 입력.
        val documentState = mutableStateOf<Document>(documentV1)
        val userTransformedState = mutableStateOf(false)

        composeTestRule.setContent {
            val density = LocalDensity.current
            val dpi = remember(density) { DpiConstants.densityToDpi(density.density) }
            var transformState by remember { mutableStateOf(TransformState.IDENTITY) }
            var viewportSize by remember { mutableStateOf(IntSize.Zero) }
            val document by documentState
            val userHasTransformed by userTransformedState

            val cumulativeContentWidthPx = remember(document, dpi) {
                viewportCalculator.computeCumulativeContentWidthPx(document, dpi)
            }

            // 동일 id reset effect — id 불변이라 편집 교체 시 재실행되지 않음(조작 억제 보존).
            LaunchedEffect(document.id) {
                userTransformedState.value = false
            }

            LaunchedEffect(Unit) {
                snapshotFlow {
                    HostTrigger(
                        viewportWidth = viewportSize.width,
                        viewportHeight = viewportSize.height,
                        contentWidthPx = cumulativeContentWidthPx,
                        userHasTransformed = userHasTransformed,
                        documentId = document.id
                    )
                }
                    .distinctUntilChanged()
                    .collect { trigger ->
                        diag.effectEntries.incrementAndGet()
                        if (CenterTriggerDecision.shouldCenter(
                                viewportWidth = trigger.viewportWidth,
                                viewportHeight = trigger.viewportHeight,
                                contentWidthPx = trigger.contentWidthPx,
                                userHasTransformed = trigger.userHasTransformed
                            )
                        ) {
                            diag.guardPassed = true
                            transformState = viewportCalculator.computeInitialTransform(document, viewportSize, dpi)
                            diag.committedOffsetX = transformState.offsetX
                            diag.commitCount.incrementAndGet()
                        }
                    }
            }

            Box(
                modifier = Modifier
                    .requiredSize(
                        width = with(density) { viewportWidth.toDp() },
                        height = with(density) { viewportHeight.toDp() }
                    )
                    .onSizeChanged { viewportSize = it }
            ) {}
        }

        // Phase 1 — V1 진입 center 정착(1회 commit).
        composeTestRule.waitForIdle()
        val commitCountAfterEntry = diag.commitCount.get()
        val offsetXAfterEntry = diag.committedOffsetX

        // Phase 2 — 사용자 조작 모사.
        composeTestRule.runOnIdle { userTransformedState.value = true }
        composeTestRule.waitForIdle()

        // Phase 3 — 동일 id 새 객체 교체(편집 모사). documentId 불변 → reset effect 미재실행,
        //   userHasTransformed 보존(true) → 가드 차단 → center 미commit.
        composeTestRule.runOnIdle { documentState.value = documentV2 }
        composeTestRule.waitForIdle()

        val commitCountAfterEdit = diag.commitCount.get()
        val offsetXAfterEdit = diag.committedOffsetX

        println("=== same document.id edit preserve ===")
        println("entry : commitCount=$commitCountAfterEntry offsetX=$offsetXAfterEntry")
        println("edit  : commitCount=$commitCountAfterEdit offsetX=$offsetXAfterEdit")

        // V1 진입 center 1회 commit. 동일 id 편집 교체에는 가드 차단으로 재center 미발생 →
        //   commit 미증가(조작 보존 R5). 최종 offsetX 가 진입 시점 값에서 변하지 않음.
        assertThat(commitCountAfterEntry).isEqualTo(1)
        assertThat(commitCountAfterEdit).isEqualTo(commitCountAfterEntry)
        assertThat(offsetXAfterEdit).isEqualTo(offsetXAfterEntry)
    }

    // ==============================
    // Fixtures (ViewportManagerTest 패턴 동일)
    // ==============================

    private fun buildSinglePagePortraitA4Document(
        id: DocumentId = DocumentId.generate()
    ): Document {
        val run = Run(
            id = RunId.generate(),
            text = "",
            format = SimpleTextFormat().toTextFormat()
        )
        val paragraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(run)
        )
        val flow = TextFlow(paragraphs = listOf(paragraph))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize.A4,
                margins = PageMargins.DEFAULT_40MM
            ),
            overlays = emptyList(),
            flow = flow,
            ephemeralPageIds = emptyList()
        )
        return Document(
            id = id,
            pages = listOf(page),
            metadata = null
        )
    }
}
