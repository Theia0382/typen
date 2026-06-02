package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * DOCUNOTE-205 Iteration 2 경로 B — viewport 런타임 center 미발화 Robolectric 재현·진단.
 *
 * # 목적
 *
 * Editor 진입 시 페이지가 좌상단 `(0,0)` 에 박히는 (가로 중앙 배치 AC1 런타임 미적용) 증상이
 * 디바이스 없이 JVM(Robolectric + Compose UI Test) 에서 재현되는지, 그리고 다음 셋 중
 * 무엇인지 분별한다:
 *
 * - **(a)** center `LaunchedEffect(viewportSize)` 가 아예 미발화
 * - **(b)** 발화했으나 진입 가드(viewportSize.width>0 && cumulativeContentWidthPx>0 &&
 *   !userHasTransformed) 미충족으로 set 건너뜀
 * - **(c)** transformState.offsetX 는 set 됐으나 graphicsLayer translationX(렌더) 에 미반영
 *
 * # 재현 충실성
 *
 * 실제 `EditorCanvas` 는 다수 ViewModel/Koin DI 결합으로 단독 호스팅이 어렵다. 따라서
 * `EditorCanvas.kt` 의 **center 결선부만** 동일하게 재현한 최소 호스팅 컴포저블
 * ([HostCenterWiring])을 사용하되:
 *
 * - 동일한 `LaunchedEffect(viewportSize)` 키와 동일한 3-값 진입 가드(EditorCanvas.kt:316-329),
 * - 동일한 `Box.onSizeChanged { viewportSize = it }` 측정 SSoT(EditorCanvas.kt:348-352),
 * - 동일한 `graphicsLayer { translationX = (-offsetX - visibleW) * scale }`(EditorCanvas.kt:426-435),
 * - **실제 프로덕션 함수** [ViewportManagerImpl.computeInitialTransform] /
 *   [TransformState.centeredHorizontally] 호출
 *
 * 을 그대로 사용한다. 프로덕션 로직은 수정하지 않으며 진단 관찰 hook 만 추가한다.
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
    }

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
        // EditorCanvas.kt:271-272 — DPI SSoT
        val density = LocalDensity.current
        val dpi = remember(density) { DpiConstants.densityToDpi(density.density) }

        // EditorCanvas.kt:284 — 키 없는 remember
        var transformState by remember { mutableStateOf(TransformState.IDENTITY) }

        // EditorCanvas.kt:287
        var viewportSize by remember { mutableStateOf(IntSize.Zero) }

        // EditorCanvas.kt:292
        var userHasTransformed by remember { mutableStateOf(false) }

        // EditorCanvas.kt:301-303 — composition 중 동기 산출
        val cumulativeContentWidthPx = remember(document, dpi) {
            viewportCalculator.computeCumulativeContentWidthPx(document, dpi)
        }

        // EditorCanvas.kt:308-310 — document.id reset effect
        LaunchedEffect(document.id) {
            userHasTransformed = false
        }

        // EditorCanvas.kt:316-329 — center effect (키 = viewportSize 단독)
        LaunchedEffect(viewportSize) {
            diag.effectEntries.incrementAndGet()
            diag.lastGuardViewportWidth = viewportSize.width
            diag.lastGuardContentWidthPx = cumulativeContentWidthPx
            diag.lastGuardUserHasTransformed = userHasTransformed
            if (viewportSize.width > 0 &&
                cumulativeContentWidthPx > 0f &&
                !userHasTransformed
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
            }
        }

        // EditorCanvas.kt:348-352 — 측정 단일 SSoT
        Box(
            modifier = modifier.onSizeChanged { newSize ->
                viewportSize = newSize
            }
        ) {
            // EditorCanvas.kt:383-388 — visibleSize 산출
            val clampedScale = transformState.scale.coerceIn(
                TransformState.MIN_SCALE,
                TransformState.MAX_SCALE
            )
            val visibleWidthPx = viewportSize.width.toFloat() / clampedScale
            val visibleHeightPx = viewportSize.height.toFloat() / clampedScale

            // EditorCanvas.kt:420-438 — graphicsLayer translationX 소비 (렌더 반영 관측).
            Box(
                modifier = Modifier
                    .requiredSize(
                        width = with(density) { (cumulativeContentWidthPx + 2f * visibleWidthPx).toDp() },
                        height = with(density) { (1f + 2f * visibleHeightPx).toDp() }
                    )
                    .graphicsLayer {
                        val tx = (-transformState.offsetX - visibleWidthPx) * transformState.scale
                        diag.lastTranslationX = tx
                        diag.lastVisibleWidthPx = visibleWidthPx
                        translationX = tx
                        translationY = (-transformState.offsetY - visibleHeightPx) * transformState.scale
                        scaleX = transformState.scale
                        scaleY = transformState.scale
                        transformOrigin = TransformOrigin(0f, 0f)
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
        val viewportCalculator = ViewportManagerImpl()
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
        val expectedCenterOffsetX = -(viewportWidth.toFloat() - contentWidthPx) / 2f
        // graphicsLayer translationX @ center = (-offsetX - visibleW) * scale
        //   = (-expectedCenterOffsetX - viewportWidth) * 1.0
        val expectedTranslationX = (-expectedCenterOffsetX - viewportWidth.toFloat())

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

        // (c) graphicsLayer 렌더 반영
        assertThat(diag.lastTranslationX).isWithin(0.5f).of(expectedTranslationX)
    }

    /**
     * H1 타이밍 변형(§2.2) 직접 프로빙 — center effect 가 `viewportSize` 단독 키이므로,
     * **viewportSize 가 Zero→measured 로 단 1 회만 전이**한다면 effect 는 그 전이 시점에만
     * 재실행되고, 이후 가드의 비-키 입력(`userHasTransformed`)이 바뀌어도 재발화하지 않음을
     * 재현한다.
     *
     * 시나리오: 측정이 일어나는 그 프레임에 `userHasTransformed = true`(=사용자가 이미 조작한
     * 것처럼) 라면 가드가 막혀 center 가 set 되지 않으며, 그 뒤 가드가 풀려도 effect 가
     * 비재발화하여 **영구 IDENTITY(좌상단)** 가 됨을 확인한다. 이는 표준 진입(userHasTransformed
     * 초기 false)에서는 발생하지 않으나, 키 단독 semantics 의 구조적 취약점을 봉인 단언으로 고정한다.
     */
    @Test
    fun probe_key_single_semantics_no_refire_after_first_transition() {
        val document = buildSinglePagePortraitA4Document()
        val viewportCalculator = ViewportManagerImpl()
        val diag = Diagnostics()
        // 측정 프레임에 가드를 막는 조건을 강제 주입하는 변형 호스팅.
        var blockGuardOnFirstMeasure = true

        composeTestRule.setContent {
            val density = LocalDensity.current
            val dpi = remember(density) { DpiConstants.densityToDpi(density.density) }
            var transformState by remember { mutableStateOf(TransformState.IDENTITY) }
            var viewportSize by remember { mutableStateOf(IntSize.Zero) }
            // 측정 프레임에 true 로 시작(가드 차단) → effect 비재발화 확인용.
            var userHasTransformed by remember { mutableStateOf(true) }
            val cumulativeContentWidthPx = remember(document, dpi) {
                viewportCalculator.computeCumulativeContentWidthPx(document, dpi)
            }

            LaunchedEffect(viewportSize) {
                diag.effectEntries.incrementAndGet()
                diag.lastGuardViewportWidth = viewportSize.width
                diag.lastGuardContentWidthPx = cumulativeContentWidthPx
                diag.lastGuardUserHasTransformed = userHasTransformed
                if (viewportSize.width > 0 &&
                    cumulativeContentWidthPx > 0f &&
                    !userHasTransformed
                ) {
                    diag.guardPassed = true
                    val computed = viewportCalculator.computeInitialTransform(document, viewportSize, dpi)
                    transformState = computed
                    diag.committedOffsetX = transformState.offsetX
                }
                // 측정 후 가드를 푼다 — 하지만 viewportSize 키는 불변이라 effect 재발화 안 됨.
                if (blockGuardOnFirstMeasure && viewportSize.width > 0) {
                    blockGuardOnFirstMeasure = false
                    userHasTransformed = false
                }
            }

            Box(
                modifier = Modifier
                    .requiredSize(
                        width = with(density) { 2000.toDp() },
                        height = with(density) { 1200.toDp() }
                    )
                    .onSizeChanged { viewportSize = it }
            ) {}
        }

        composeTestRule.waitForIdle()

        println("=== H1 timing-variant probe ===")
        println("effectEntries     = ${diag.effectEntries.get()}")
        println("guardPassed       = ${diag.guardPassed}")
        println("committedOffsetX  = ${diag.committedOffsetX}")

        // 가드가 측정 프레임에 막혔으므로 center 미적용 → committedOffsetX 미설정(NaN, IDENTITY).
        // 그리고 가드를 풀어도 effect 재발화 안 함 → 좌상단 고착. 구조적 취약점 봉인.
        assertThat(diag.guardPassed).isFalse()
        assertThat(diag.committedOffsetX).isNaN()
    }

    // ==============================
    // Fixtures (ViewportManagerTest 패턴 동일)
    // ==============================

    private fun buildSinglePagePortraitA4Document(): Document {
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
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )
    }
}
