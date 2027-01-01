package com.starpiece.typen.presentation.compose.screens.input

import androidx.compose.ui.unit.IntSize
import com.starpiece.typen.document.Px
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.viewport.TransformState
import com.starpiece.typen.core.rendering.ViewportCalculator
import com.starpiece.typen.core.rendering.ViewportPivot
import com.starpiece.typen.platform.logging.android.AndroidLogger
import com.starpiece.typen.presentation.gesture.GestureAction

/**
 * 입력이 화면 변환(확대 · 이동)을 쓰는 유일한 자리.
 *
 * 1-finger pan · 2-finger pinch 와 텍스트 선택 드래그의 가장자리 자동 스크롤이 모두 [apply] 를 지난다. 두 책임이 함께 쓰므로 어느 한
 * 처리기에 두지 않는다.
 *
 * @param mapping 문서와 dpi 의 출처.
 * @param transformStateProvider 변환의 base — 쓸 때마다 다시 읽는다(끌기 도중의 외부 변경을 반영한다).
 * @param viewportCalculator 배율 · 이동 경계 제한. null(미배선)이면 쓰지 않는다.
 * @param viewportSizeProvider 현재 viewport 크기(px). 아직 재지 않았으면 [IntSize.Zero].
 * @param onViewportTransform 제한까지 끝난 변환을 받는 콜백 — 호출자(EditorCanvas)가 자기 상태를 갱신한다.
 */
internal class InputViewportWriter(
    private val mapping: ScreenPageMapping,
    private val transformStateProvider: () -> TransformState,
    private val viewportCalculator: ViewportCalculator?,
    private val viewportSizeProvider: () -> IntSize,
    private val onViewportTransform: (TransformState) -> Unit
) {
    /** 현재 viewport 크기(px). */
    val viewportSize: IntSize get() = viewportSizeProvider()

    /**
     * [action] 을 [viewportCascade] 로 적용해 콜백으로 내보낸다.
     *
     * 계산기가 배선되지 않았거나 viewport 가 아직 측정되지 않았으면([IntSize.Zero]) 아무것도 하지 않는다 —
     * [ViewportCalculator.constrainTransform] 이 측정 전에는 pan 경계 제한을 건너뛰므로, 측정 전 입력을 받으면 제한 없는 이동이
     * 생긴다.
     *
     * @param skipIfUnchanged `true` 면 결과가 base 와 같을 때 콜백을 부르지 않는다 — 문서 끝에서 멈춘 가장자리 자동 스크롤이
     *   매 tick 같은 변환을 내보내 화면을 다시 구성하지 않게 한다. pan · pinch 는 `false`.
     * @return 내보낸 변환. 내보내지 않았으면 null.
     */
    fun apply(action: GestureAction.ViewportTransform, skipIfUnchanged: Boolean): TransformState? {
        if (viewportCalculator == null) {
            AndroidLogger.warning(INPUT_LOG_TAG, "ViewportTransform 미실행 — viewportCalculator 미배선")
            return null
        }

        val viewportSize = viewportSize
        if (viewportSize == IntSize.Zero) {
            AndroidLogger.warning(INPUT_LOG_TAG, "ViewportTransform 미실행 — viewportSize 미측정(IntSize.Zero)")
            return null
        }

        val base = transformStateProvider()
        val constrained = viewportCascade(
            base = base,
            action = action,
            documentProvider = mapping.documentProvider,
            viewportSize = viewportSize,
            viewportCalculator = viewportCalculator,
            dpi = mapping.dpi
        )
        if (skipIfUnchanged && constrained == base) {
            return null
        }
        onViewportTransform(constrained)
        return constrained
    }
}

/**
 * `ViewportTransform` 합성 액션의 [TransformState] cascade (순수 산식, Compose scope 비의존).
 *
 * 1-finger pan(`factor=1f`)과 2-finger pinch zoom + pan 이 모두 이 cascade 로 합류한다(viewport 변형
 * 단일 합류 지점):
 *
 * 1. [TransformState.zoom] — `factor` 배율을 `centroid` 를 pivot 으로 적용하되, viewport 중앙 screen
 *    pivot(`Px = viewportSize.width/2`, `Py = viewportSize.height/2`) 모델에 맞춰 화면 centroid 를
 *    중앙 기준 상대좌표(`centroid.x − Px`, `centroid.y − Py`)로 보정해 전달한다. [TransformState.zoom]
 *    본문은 origin-relative pivot 순수 계약(domain)이므로, 화면 centroid 가 zoom 전후 같은 screen 위치에
 *    고정되려면 이 중앙 보정이 양축에 필요하다(보정 없이 raw centroid 를 직접 쓰면 forward 의 `Px·(1−scale)`
 *    항이 보정되지 않아 모든 centroid 에서 일정 drift 발생).
 *    1-finger pan 은 `factor=1f` 이라 scale 불변(pivot 무영향) — pan 만 적용된다.
 * 2. [TransformState.pan] — `panDelta`(화면 px 증분)를 부호 반전(`-`)해 screen→content 변환과 함께
 *    적용. 부호 반전 = finger 이동 방향과 viewport 이동 방향 반대(finger 아래로 → content 위로).
 *    `scale` 은 zoom 갱신 후 값(`zoomed.scale`).
 * 3. [ViewportCalculator.constrainTransform] — scale clamp([TransformState.MIN_SCALE] ~
 *    [TransformState.MAX_SCALE]) + pan boundary clamp.
 *
 * `internal` 가시성 — Compose pointer scope 비의존 순수 산식이라 모듈 내 단위 테스트로 cascade 정합을 검증한다.
 *
 * @param dpi 매체 dpi (content↔EMU 변환 + [ViewportCalculator.constrainTransform] pan boundary clamp 정합 source).
 * @return cascade + constrain 적용 후의 [TransformState].
 */
internal fun viewportCascade(
    base: TransformState,
    action: GestureAction.ViewportTransform,
    documentProvider: () -> Document,
    viewportSize: IntSize,
    viewportCalculator: ViewportCalculator,
    dpi: Float
): TransformState {
    // viewport 중앙 screen pivot 보정 — screen centroid 를 중앙(Px, Py) 기준 상대좌표로 변환해
    // origin-relative zoom 계약과 정합(화면 centroid 가 zoom 전후 같은 screen 위치에 고정).
    // (Px, Py) = ViewportPivot.center(viewportSize) (단일 SSoT).
    val pivotCenter = ViewportPivot.center(viewportSize)
    val zoomed = base.zoom(
        factor = action.factor,
        pivotX = action.centroid.x - Px(pivotCenter.x),
        pivotY = action.centroid.y - Px(pivotCenter.y)
    )
    val panned = zoomed.pan(
        deltaScreenX = -action.panDelta.x,
        deltaScreenY = -action.panDelta.y,
        scale = zoomed.scale
    )
    return viewportCalculator.constrainTransform(
        document = documentProvider(),
        transformState = panned,
        viewportSize = viewportSize,
        dpi = dpi
    )
}
