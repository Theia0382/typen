package com.starpiece.docunote.presentation.compose.screens.layers

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.ShapeRenderer

/**
 * 강조 hold 지속(ms) — 페이드가 시작되기 전 피크 알파(1.0)를 유지하는 구간.
 *
 * 사용자가 확정한 값이다. 총 지속은 본 상수와 [REVEAL_FADE_MS] 의 합이며 별도 상수를 두지
 * 않는다 — `RevealHighlightLayer.kt` 한 파일이 시간 축 상수 2개를 단독 소유한다(SSoT).
 */
internal const val REVEAL_HOLD_MS: Long = 400L

/**
 * 강조 페이드 지속(ms) — hold 구간 뒤 알파가 1.0 에서 0.0 으로 선형 감소하는 구간.
 *
 * 사용자가 확정한 값이다. 커브가 선형인 것은 그 확정의 선택 대상이 아니라 [revealFadeFactor]
 * 오라클의 전제다 — ease 커브는 기대값이 보간 함수 재유도가 되어 단위 테스트가
 * false-green 여지를 갖게 된다.
 */
internal const val REVEAL_FADE_MS: Long = 400L

/**
 * 되돌림 강조가 한 Page 안에서 그리는 표시 형상 묶음(page-local EMU 좌표) — [RevealHighlight] 의
 * 원소.
 *
 * @property pageId [shapes] 가 속한 Page 의 식별자.
 * @property shapes 종류별 표시 형상 list([RevealBandShape] — 획 글로우 / 도형 자기 윤곽 / 이미지
 *   회전 사각형 / 단순 채움 사각형).
 */
internal data class RevealHighlightBand(
    val pageId: PageId,
    val shapes: List<RevealBandShape>
)

/**
 * [RevealHighlightLayer] 가 보유하는 강조 상태 — 한 번의 되돌림(Undo/Redo) 요청이 낸 대상
 * 전체.
 *
 * @property sequence 요청 일련번호(`RevealRequest.sequence` 와 동형) — 같은 값의 대상이
 *   연속으로 와도 이 값이 바뀌므로 [RevealHighlightLayer] 의 `LaunchedEffect` 키로 쓰여 매 회
 *   재발화(코루틴 취소·재시작)를 보장한다.
 * @property bands 강조할 rect 묶음 list(여러 Page 에 걸칠 수 있다).
 */
internal data class RevealHighlight(
    val sequence: Long,
    val bands: List<RevealHighlightBand>
)

/**
 * 강조의 시간축 진행도를 순수 알파 계수로 사상하는 정책 함수 — hold·fade·커브를 전량 소유한다.
 *
 * 프레임워크·클록·Compose 어느 것에도 의존하지 않는 순수 함수라서 독립 리터럴 오라클로 단위
 * 테스트된다([RevealFadeFactorTest]). [RevealHighlightLayer] 의 프레임 클록 루프(구동 층)는 본
 * 함수가 산출한 값을 그대로 상태에 반영할 뿐, 커브 자체는 여기에만 있다(정책 층·구동 층 분리).
 *
 * - `elapsedMs <= 0`(경과 전·음수 입력 포함) 이거나 [REVEAL_HOLD_MS] 이내면 `1f`(피크 유지).
 * - hold 구간을 지나면 [REVEAL_FADE_MS] 동안 `1f` 에서 `0f` 로 **선형** 감소한다.
 * - 총 지속([REVEAL_HOLD_MS] + [REVEAL_FADE_MS]) 을 넘으면 `0f`.
 *
 * @param elapsedMs 강조 시작(첫 프레임, `0L`) 이후 경과 시간(ms).
 * @return `0f`..`1f` 범위의 알파 계수.
 */
internal fun revealFadeFactor(elapsedMs: Long): Float {
    if (elapsedMs <= REVEAL_HOLD_MS) return 1f
    val fadeElapsedMs = elapsedMs - REVEAL_HOLD_MS
    if (fadeElapsedMs >= REVEAL_FADE_MS) return 0f
    return 1f - fadeElapsedMs.toFloat() / REVEAL_FADE_MS.toFloat()
}

/**
 * 되돌림 강조 채움의 색 토큰 SSoT —
 * [TextSelectionColors][com.starpiece.docunote.presentation.compose.theme.TextSelectionColors] 와
 * 동형 구조(전용 alpha 상수 + 테마 색 역할을 반투명화하는 `@Composable` 함수 1개).
 *
 * `tertiary` 역할을 쓴다 — 선택 하이라이트(`primary` @ 0.35)·선택 핸들(불투명 `primary`)·
 * element 핸들 chrome 어느 것과도 색 역할이 겹치지 않는다(이 색 역할 구분은 사용자가 확정했다).
 */
internal object RevealHighlightColors {
    /** 강조 채움의 피크(alpha 배율 1.0 시점) alpha. */
    const val PEAK_ALPHA: Float = 0.30f

    /**
     * 강조 채움 색 — `tertiary` 를 `[PEAK_ALPHA] × [factor]` 로 반투명화한다.
     *
     * [RevealHighlightLayer] 는 본 함수를 **`factor = 1f`(피크) 로만** 호출한다 — 본 함수가
     * `@Composable` 이라 draw 람다(비-Composable `DrawScope`) 안에서 부를 수 없으므로, 피크 색을
     * composition 에서 한 번 얻고 그 alpha 에 [revealFadeFactor] 결과를 draw 람다 안에서 곱한다
     * (최종 alpha 는 `fill(factor)` 직접 호출과 같은 `PEAK_ALPHA × factor` 다). 매 프레임 변하는
     * 값을 composition 에서 읽지 않는 이 형태가 무효화를 draw-only 로 국한한다.
     *
     * @param factor [revealFadeFactor] 가 산출하는 `0f`..`1f` 알파 계수.
     */
    @Composable
    fun fill(factor: Float): Color =
        MaterialTheme.colorScheme.tertiary.copy(alpha = PEAK_ALPHA * factor)
}

/**
 * [RevealHighlightLayer] 내부 노드의 테스트 가시성 태그 — 테스트가 실제 렌더 노드를 단언하기
 * 위한 식별자다. 프로덕션 동작/레이아웃에 영향을 주지 않는다.
 *
 * 태그 소유자를 modifier 소유자(본 파일)와 일치시킨다(SRP) — [SelectionLayerTestTags] 와 같은
 * 구조.
 */
object RevealHighlightLayerTestTags {
    /**
     * 강조 채움 표시 [Canvas] 태그.
     */
    const val REVEAL_CANVAS: String = "reveal_highlight_layer_canvas"
}

/**
 * 되돌림(Undo/Redo) 지점 강조 Layer Composable.
 *
 * # 책임 (변경 영역 일시 강조 — 채움 + 페이드)
 *
 * [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 의 content-anchored
 * sub-Box(`EditorCanvasTestTags.CONTENT_ANCHOR`) 안 always-on sibling(z=2.75 — `InputMode`
 * 분기 밖, `InkPreviewLayer`/`ShapeLayer`/`ImageLayer` 와 같은 배치)으로 placement 된다.
 * 모드 무관 발화(도형 도구 무장 중에도 Undo/Redo 강조가 뜬다)가 이 배치로 보장된다.
 *
 * 1. **page-local EMU → content pixel 변환** ([buildRevealDrawItems] 위임, 1회 산출 — [remember]
 *    가 프레임마다 재변환하지 않는다). rect 항·이미지 quad 꼭짓점은 [positionCalculator] 의 dpi
 *    ([PositionCalculator.getDPI]), 획 path·글로우 폭은 [dpi] 를 권위로 쓰고, 도형은 [shapeRenderer]
 *    가 자기 dpi 로 그린다. [dpi] 는 호출자가 `DpiConstants.densityToDpi(LocalDensity.current.density)`
 *    로 얻은 값이고 [PositionCalculator.getDPI] 는 같은 함수에 `resources.displayMetrics.density` 를
 *    넣은 값이라 두 권위는 구성상 같다. element 표시 기하는 owner page 밖(음수 page-local EMU)
 *    으로 돌출할 수 있으므로 음수를 거부하는 [PositionCalculator.documentToScreenRect] 경로는 쓰지
 *    않는다([buildRevealDrawItems] KDoc).
 * 2. **시간 축 구동** — `LaunchedEffect(highlight?.sequence)` 안 `withFrameNanos` 프레임 클록
 *    루프가 [revealFadeFactor](정책 층)를 매 프레임 상태(`factor`)에 반영한다(구동 층). 새
 *    요청이 오면(sequence 변경) 진행 중 코루틴이 **취소**되고 즉시 재시작하며, 재시작은
 *    `factor` 를 `revealFadeFactor(0L)` = `1.0` 으로 되돌린다 — 잔여 알파에서 이어받지 않는다.
 *    취소된 코루틴은 [onFadeEnd] 에 도달하지 않는다. 자연 종료(총 지속 경과) 시에만
 *    [onFadeEnd] 가 호출된다.
 * 3. **종류별 강조 렌더** — `factor` 는 draw 람다 안에서만 read 한다([CursorLayer] 의
 *    `caretVisible` 과 같은 위치 — 무효화가 draw-only 로 국한되어 recomposition 을 유발하지
 *    않는다). 테마 색(`tertiary`) 자체는 composition 에서 한 번 읽고(`peakColor` — factor
 *    무관, 재합성을 유발하지 않는다) `toArgb()` 로 [drawRevealHighlightContent] 에 넘긴다 —
 *    그 함수가 매 프레임 `factor` 를 곱해 최종 alpha 를 산출한다(`PEAK_ALPHA × factor`, 종류별
 *    draw 는 rect/획/도형/quad 4 갈래 — [RevealBandShape] 참조). native [android.graphics.Canvas]
 *    로 그리므로 [drawIntoCanvas] 로 위임하고, 재사용 [android.graphics.Paint] 는 본
 *    Composable 의 [remember] 가 소유한다(할당 0).
 *
 * # draw 무효화 격리 미부여
 *
 * 본 Canvas 는 자체 draw 무효화 격리 layer 를 보유하지 않는다 — [CursorLayer] 와 같은 이유다
 * (ADR-0028: 격리 layer 는 가시 영역 이탈 후 복귀 시 미표시 회귀를 낳을 수 있고, 본문 Canvas
 * 의 재기록 차단은 그 Canvas 자신의 격리가 이미 맡는다).
 *
 * @param highlight 현재 강조 대상(없으면 `null` — 아무것도 그리지 않는다).
 * @param pageViewports 현재 가시 영역 안 [PageViewport] list.
 * @param positionCalculator [PositionCalculator] 인스턴스 — rect 항·이미지 quad 꼭짓점 변환의 dpi
 *   권위([PositionCalculator.getDPI]).
 * @param dpi 매체 dpi — 획 path·글로우 폭의 권위. 호출자
 *   ([com.starpiece.docunote.presentation.compose.screens.EditorCanvas])의 `dpi` 를 그대로
 *   받는다.
 * @param shapeRenderer 도형 항 렌더 위임 대상. `null` 이면 도형도 사각형 폴백으로 그린다.
 * @param mediaContext [shapeRenderer] 호출에 그대로 전달하는 매체 컨텍스트 — 강조하는 획의 원본도 그 본문
 *   조회([RenderMediaContext.bodies])에서 읽는다.
 * @param onFadeEnd 페이드가 **자연 종료**될 때(코루틴 취소로 중단된 경우는 호출되지 않는다)
 *   호출되는 콜백 — 호출자가 [highlight] 를 `null` 로 되돌리는 신호로 쓴다.
 * @param modifier Compose [Modifier] (호출자가 [Modifier.fillMaxSize] 등으로 layout 결정).
 *
 * # 가시성
 *
 * `internal` 이다 — [highlight] 의 타입 [RevealHighlight] 자체가 `internal` 이므로(Kotlin
 * 가시성 규칙상 public 함수가 internal 타입을 시그니처에 노출할 수 없다), 본 Composable 도
 * 같은 가시성을 따른다. 소비자([com.starpiece.docunote.presentation.compose.screens.EditorCanvas])
 * 는 같은 Gradle 모듈이라 접근에 지장이 없다.
 *
 * @see buildRevealDrawItems
 * @see drawRevealHighlightContent
 * @see revealFadeFactor
 * @see RevealHighlightColors
 * @see PageViewport
 */
@Composable
internal fun RevealHighlightLayer(
    highlight: RevealHighlight?,
    pageViewports: List<PageViewport>,
    positionCalculator: PositionCalculator,
    dpi: Float,
    shapeRenderer: ShapeRenderer?,
    mediaContext: RenderMediaContext,
    onFadeEnd: () -> Unit,
    modifier: Modifier = Modifier
) {
    var factor by remember { mutableStateOf(0f) }

    LaunchedEffect(highlight?.sequence) {
        val currentHighlight = highlight
        if (currentHighlight == null) {
            factor = 0f
            return@LaunchedEffect
        }
        factor = revealFadeFactor(0L)
        val startNanos = withFrameNanos { it }
        while (true) {
            val nowNanos = withFrameNanos { it }
            val elapsedMs = (nowNanos - startNanos) / 1_000_000L
            factor = revealFadeFactor(elapsedMs)
            if (elapsedMs >= REVEAL_HOLD_MS + REVEAL_FADE_MS) break
        }
        factor = 0f
        onFadeEnd()
    }

    val items = remember(highlight, pageViewports, positionCalculator, dpi, mediaContext.bodies) {
        buildRevealDrawItems(highlight?.bands.orEmpty(), pageViewports, positionCalculator, dpi, mediaContext.bodies)
    }

    // 피크(factor=1) 색을 composition 에서 한 번만 읽는다 — theme(`tertiary`) 의존 부분만
    // composable 이며, `factor` 자체는 여기서 읽지 않으므로 매 프레임 재합성을 유발하지 않는다.
    val peakColor = RevealHighlightColors.fill(factor = 1f)
    val peakArgb = peakColor.toArgb()

    // 재사용 Paint — 프레임마다 신규 할당 0 ([drawRevealHighlightContent] 가 in-place 재구성).
    val reusablePaint = remember { Paint() }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag(RevealHighlightLayerTestTags.REVEAL_CANVAS)
    ) {
        val currentFactor = factor
        if (currentFactor <= 0f) return@Canvas
        drawIntoCanvas { canvas ->
            drawRevealHighlightContent(
                canvas = canvas.nativeCanvas,
                items = items,
                factor = currentFactor,
                peakArgb = peakArgb,
                paint = reusablePaint,
                shapeRenderer = shapeRenderer,
                mediaContext = mediaContext
            )
        }
    }
}
