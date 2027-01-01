package com.starpiece.typen.viewport
import kotlin.math.ceil

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Px

/**
 * Zoom/Pan Transform State (Immutable)
 *
 * Single Source of Truth (SSoT) for all coordinate transformations.
 * This class manages the zoom level and pan offset for document viewing.
 *
 * Design Principles:
 * - Immutable: All state changes return new instances
 * - Validated: Scale is constrained to [MIN_SCALE, MAX_SCALE]
 * - Testable: Pure functions for transform calculations
 *
 * Coordinate System (transformOrigin pivot 반영):
 * ```
 * Screen Space (screen coordinates)
 *     |
 *     | Reverse Transform:
 *     |   contentX = (screenX - transformOriginX * (1 - scale)) / scale + offsetX
 *     v
 * Content Space (content coordinates)
 *     |
 *     | DPI conversion: pixel * (Emu.PER_INCH / dpi)
 *     v
 * Document Space (EMU coordinates)
 * ```
 *
 * Transform Formulas (화면 변환 layer pivot 반영):
 * - Content -> Screen: screenX = (contentX - offsetX) * scale
 * - Screen -> Content: contentX = (screenX - transformOriginX * (1 - scale)) / scale + offsetX
 *   (transformOriginX = 0 default → pivot 미적용)
 *
 * Usage Example:
 * ```kotlin
 * // Create initial state
 * var transform = TransformState.IDENTITY
 *
 * // Apply zoom (pinch gesture)
 * transform = transform.zoom(factor = 1.5f, pivotX = Px(500f), pivotY = Px(300f))
 *
 * // Apply pan (drag gesture)
 * transform = transform.pan(deltaX = Px(100f), deltaY = Px(50f))
 *
 * // Reset to default
 * transform = transform.reset()
 * ```
 *
 * @property scale Zoom level (0.25 = 25%, 1.0 = 100%, 4.0 = 400%)
 * @property offsetX Content offset X (pixels, pan position)
 * @property offsetY Content offset Y (pixels, pan position)
 * @property pivotX Last zoom pivot point X (screen coordinates)
 * @property pivotY Last zoom pivot point Y (screen coordinates)
 *
 */
data class TransformState(
    val scale: Float = DEFAULT_SCALE,
    val offsetX: Px = Px(0f),
    val offsetY: Px = Px(0f),
    val pivotX: Px = Px(0f),
    val pivotY: Px = Px(0f)
) {
    companion object {
        /**
         * Identity transform (no zoom, no pan)
         *
         * Use this as the initial state or to reset transforms.
         */
        val IDENTITY = TransformState()

        // ── 화면 길이 환산 — 화면 상수 크기 chrome 의 길이를 content px · page-local EMU 로 (정본) ──

        /**
         * 화면에서 [screenLength] px 로 보이는 길이의 content px 길이 — 표시 시점 배율 [scale] 을 벗겨 낸다(배율 역보정).
         *
         * 점 좌표의 역변환이 아니라 **길이**의 환산이므로 viewport offset · transformOrigin 항은 개입하지 않는다. 결과를
         * content 좌표에 그리면 같은 배율의 화면에서 정확히 [screenLength] px 로 보이므로, 이 길이는 배율과 무관하게
         * 화면에서 일정하다.
         *
         * 화면 상수 크기로 그려지는 chrome 을 content 좌표계에 그리는 소비자(텍스트 선택 핸들 · element 선택 핸들과
         * 테두리 · crop chrome · 페이지 chrome 테두리)와 그 길이를 EMU 로 놓는 [screenLengthToPageLocalEmu] 가 전부 이 함수를 거친다 — 화면 길이
         * → content px 환산의 단일 권위다.
         *
         * @param screenLength 화면 px 길이(호출부가 자신의 `Density` 로 dp 를 px 화한 값).
         * @param scale 표시 시점 viewport 배율(> 0).
         * @return content px 길이.
         * @throws IllegalArgumentException [scale] 이 0 이하일 때(표시 배율은 `TransformState` 가 `MIN_SCALE` 이상으로
         *   묶으므로 화면 경로에서는 발화하지 않는다).
         */
        fun screenLengthToContentPx(screenLength: Px, scale: Float): Px {
            require(scale > 0f) { "scale must be positive: $scale" }
            return screenLength / scale
        }

        /**
         * 화면 px 로 주어진 길이를 표시 시점 배율의 page-local EMU 길이로 환산한다.
         *
         * [screenLengthToContentPx] 로 content px 길이(zoom 을 벗겨낸 길이)를 얻고, 그 값을
         * [Px.toEmu] 로 EMU 화한다 — 점 좌표의 역변환이 아니라 **길이**의 환산이므로
         * viewport offset·transformOrigin 항은 개입하지 않는다. 결과 EMU 를 어떤 점에 더해 같은 배율로
         * 다시 화면에 정변환하면 정확히 [screenPx] 만큼 이동한 점이 되므로, 이 길이는 배율과 무관하게
         * 화면에서 일정하다.
         *
         * 텍스트 선택 핸들 여유와 element 선택 핸들 규격이 함께 쓰는 화면 dp → EMU 환산 권위다 — 화면
         * 상수 크기로 그려지는 chrome 을 문서 좌표계(EMU)에 놓아야 하는 소비자는 전부 이 함수를 거친다.
         *
         * @param screenPx 화면 px 길이(호출부가 자신의 `Density` 로 dp 를 px 화한 값).
         * @param scale 표시 시점 viewport 배율(> 0).
         * @param dpi 화면 DPI([com.starpiece.typen.viewport.ScreenDensity.dpi]).
         * @return page-local EMU 길이(버림).
         * @throws IllegalArgumentException [scale] 이 0 이하이거나([screenLengthToContentPx]), 위임 대상
         *   [Px.toEmu] 가 거부하는 입력일 때 — [screenPx] 가 NaN·Infinite 이거나
         *   [dpi] 가 유효 범위 밖이면 그 안의 검증이 던진다(호출부가 화면 Density·표시 배율에서
         *   유도한 유한값·양의 DPI 를 넘기면 발화하지 않는다).
         */
        fun screenLengthToPageLocalEmu(screenPx: Px, scale: Float, dpi: Float): Emu =
            screenLengthToContentPx(screenPx, scale).toEmu(dpi)

        /**
         * Minimum allowed scale (25% zoom)
         *
         * Prevents content from becoming too small to read.
         */
        const val MIN_SCALE = 0.25f

        /**
         * Maximum allowed scale (400% zoom)
         *
         * Prevents excessive zoom that degrades performance.
         */
        const val MAX_SCALE = 4.0f

        /**
         * Default scale (100% zoom, no magnification)
         */
        const val DEFAULT_SCALE = 1.0f

        /**
         * fit-whole 초기 배치 여백 비율 (Single Source of Truth).
         *
         * 진입 시 첫 페이지 전체를 viewport 정중앙에 배치할 때 viewport 의
         * 가로·세로 공통으로 적용하는 여백 계수다. 1.0 미만이면 페이지와 viewport
         * 경계 사이에 대칭 여백을 남긴다. 가로·세로 단일 값 (KISS — 양축 대칭).
         *
         * @see computeFitScale
         */
        const val MARGIN_FACTOR = 0.92f

        /**
         * 커서 추종 · 되돌림 노출 edge 정렬의 가장자리 여백 비율 (Single Source of Truth).
         *
         * 각 축 viewport 길이에 대한 비율이며 양 끝 대칭 · 두 축 공통 단일값이다. content 축에서는
         * `factor × viewport 길이 / scale` 로 환산되어 화면에서는 배율 무관하게 같은 폭으로 보인다. [MARGIN_FACTOR] 가 fit-whole 의 **점유** 비율
         * (콘텐츠가 차지하는 92%) 인 것과 달리 본 상수는 **inset** 비율(가장자리에서 4% 들여놓기) 이다.
         * 유효 범위 `0 ≤ factor < 0.5` — 범위를 벗어나면(음수이거나 0.5 이상) [bringRectIntoViewOffset] 가
         * 인자 계약(`require`)으로 거부한다. 값 조정은 이 상수 1곳에서 이뤄지며, renderer Spec §20.6 의
         * 값 서술은 이 상수의 현행 값을 미러한다 — 조정 시 함께 갱신한다.
         *
         * @see bringRectIntoViewOffset
         */
        const val FOLLOW_EDGE_INSET_FACTOR = 0.04f

        /**
         * pan 경계 교차축 끝단 여유 비율 (Single Source of Truth) — viewport 교차축 길이에 대한 비율.
         *
         * 교차축 끝까지 밀었을 때 문서 변과 화면 변 사이에 보이는 회색의 폭이다 — 펜으로 페이지 가장자리를
         * 쓰기 편한 자리로 끌어올 수 있게 맞춤 여백([MARGIN_FACTOR] 의 한쪽 4%)보다 넓게 둔 독립 값이다.
         * 교차축은 `scale · 교차축 길이 + 2 · 여유 ≤ viewport` 이면 중앙에 수렴하고([clampCrossAxisOffset]),
         * 맞춤 배율에서 문서 교차축이 viewport 의 `1 − 2 · 여유`(76%)를 넘으면 맞춤 상태에서도 교차축으로
         * 움직인다. 커서 추종의 inset 비율([FOLLOW_EDGE_INSET_FACTOR])과는 개념이 달라 공유하지 않으며, 이
         * 값이 그 inset 이상이어야 추종 정렬값이 교차축 pan 밴드 안에 든다.
         *
         * @see clampCrossAxisOffset
         */
        const val CROSS_AXIS_EDGE_MARGIN_FACTOR = 0.12f

        /**
         * fit-whole 초기 scale 산출 (순수 함수).
         *
         * fit 상자([fitWidthPx] × [fitHeightPx]) **전체** 가 viewport 안에 들어오는 최대 scale 을
         * 산출한다. fit 상자는 페이지 배열 축([PageFlowAxis])이 정한다 — 상하는 (문서 최대 폭,
         * 첫 page 높이), 좌우는 (첫 page 폭, 문서 최대 높이)다. 즉 첫 page 의 주축 길이와 문서의
         * 교차축 최대 길이다. 가로 fit 과 세로 fit 중 더 작은 값 (binding axis) 을 택해 두 축
         * 모두 viewport 를 넘지 않도록 보장하고, [MIN_SCALE]..[MAX_SCALE] 범위로 clamp
         * 하여 [init] 불변식 위반을 차단한다.
         *
         * 산식:
         * ```
         * widthFit  = (viewportWidthPx  * marginFactor) / fitWidthPx
         * heightFit = (viewportHeightPx * marginFactor) / fitHeightPx
         * raw       = min(widthFit, heightFit)
         * fitScale  = min(raw, DEFAULT_SCALE).coerceIn(MIN_SCALE, MAX_SCALE)
         * ```
         *
         * 소문서 (첫 페이지가 viewport 보다 작아 raw > 1.0) 는 [DEFAULT_SCALE] (1.0) 로
         * 상한을 두어 과확대를 막는다.
         *
         * fit 상자의 주축 길이는 반드시 **단일 (첫) 페이지** 의 주축 길이여야 한다. 주축 누적
         * 길이를 전달하면 긴 문서에서 과축소되므로 fit/center 대상은 단일 페이지로 한정한다
         * (pan/padding/culling 은 누적 길이 사용).
         *
         * Domain Layer pure — [Px] 인자만 수용 (Compose / Android Framework 의존 0).
         *
         * # 구현 — [ContainPlacement] 위임
         *
         * 무-clamp scale 산식 자체는 [ContainPlacement.of] 가
         * 단일 정의(SSoT)하며, 본 함수는 그 결과에 [DEFAULT_SCALE] 상한 + [MIN_SCALE]..
         * [MAX_SCALE] clamp 를 씌우는 층이다 — Editor 뷰포트 상호작용(과확대/과소축소 방지)
         * 의미론은 이 clamp 층에만 있고, 다른 매체(썸네일 등) 는 clamp 없이 동일 산식을
         * 직접 소비한다.
         *
         * # 전제조건 강화
         *
         * [ContainPlacement.of] 의 `require` 가 전파되어, 네 인자
         * 중 하나라도 0 이하면 [IllegalArgumentException] 을 던진다. 프로덕션 유일
         * 호출부(`ViewportManagerImpl.computeInitialTransform`)
         * 는 이미 0 이하 인자를 선가드한다.
         *
         * @param viewportWidthPx viewport 가로 pixel (> 0, 위반 시 [IllegalArgumentException]).
         * @param viewportHeightPx viewport 세로 pixel (> 0, 위반 시 [IllegalArgumentException]).
         * @param fitWidthPx fit 상자 가로 pixel (> 0, 위반 시 [IllegalArgumentException]).
         * @param fitHeightPx fit 상자 세로 pixel (> 0, 위반 시 [IllegalArgumentException]).
         * @param marginFactor 가로·세로 공통 여백 비율 (기본 [MARGIN_FACTOR]).
         * @return [MIN_SCALE]..[MAX_SCALE] 범위로 clamp 된 fit-whole scale.
         * @throws IllegalArgumentException 네 인자 중 하나라도 0 이하면.
         */
        fun computeFitScale(
            viewportWidthPx: Px,
            viewportHeightPx: Px,
            fitWidthPx: Px,
            fitHeightPx: Px,
            marginFactor: Float = MARGIN_FACTOR
        ): Float {
            val raw = ContainPlacement.of(
                surfaceWidthPx = viewportWidthPx,
                surfaceHeightPx = viewportHeightPx,
                pageWidthPx = fitWidthPx,
                pageHeightPx = fitHeightPx,
                marginFactor = marginFactor
            ).scale
            return minOf(raw, DEFAULT_SCALE).coerceIn(MIN_SCALE, MAX_SCALE)
        }

        /**
         * 대상 구간(page 또는 문서 전체 누적 길이)을 viewport 의 한 축 중앙에 배치하는 offset 산출 (순수 함수).
         *
         * 축 중립 산식이다 — 가로 축에 쓰면 offsetX, 세로 축에 쓰면 offsetY 다. center-pivot
         * (`P = viewportLengthPx/2`) forward 모델 `screen = (c − offset)·scale + P·(1 − scale)` 에서
         * 대상 구간 중심(`segmentStartPx + segmentLengthPx/2`) 이 화면 중앙 (`P`) 에 오도록 풀면
         * `P·(1−scale)` 항이 양변에서 소거되어 scale 이 결과에 영향을 주지 않는다:
         * ```
         * offset = segmentStartPx + (segmentLengthPx − viewportLengthPx) / 2
         * ```
         * 이 소거는 **pivot 이 목표점(화면 중앙)과 일치하는 center-pivot 정책의 귀결**이다 —
         * pivot 정책이 바뀌면 (예: top-pivot) 본 산식도 함께 바뀐다.
         *
         * [segmentStartPx] = 0f 이면 [centered] 의 각 축 항과 완전 동형이다 — [centered] 는 본 함수에
         * 위임한다 (DRY / SSoT).
         *
         * 소비자는 세 범주다 — ① 초기 배치 · 방향 전환 · 페이지 명령 뒤 화면 유지: [centered] (fit 상자 중앙), 그리고
         * `ViewportManagerImpl.computeInitialTransform` 의 뷰포트 앵커 목표점과
         * `ViewportManagerImpl.computeAnchorCenteredTransform` 의 앵커 목표점(방향 전환 · 페이지 명령 뒤 화면
         * 유지) (두 목표점은 두 축 모두
         * 구간 시작 = 그 점의 content 좌표 · 길이 0f — 점 자체가 목표이므로 구간 길이가 없다) ② 페이지
         * 점프 (대상 page) ③ pan 경계의 교차축 중앙 수렴 ([clampCrossAxisOffset] — 문서 교차축 전체). 세 범주는
         * 목표점 = pivot 인 중앙 배치를 **의도적으로 공유**한다 — 추종([bringRectIntoViewOffset])은
         * 목표점이 가장자리라 이 함수의 소비자가 아니다.
         *
         * Domain Layer pure — [Px] 스칼라만 수용 (Compose / Android Framework 의존 0).
         *
         * @param segmentStartPx 대상 구간의 content space 시작 좌표 (pixel).
         * @param segmentLengthPx 대상 구간 길이 (pixel — 단일 page 또는 문서 전체 누적 길이).
         * @param viewportLengthPx 같은 축의 viewport 길이 (pixel).
         * @return 대상 구간을 그 축 viewport 중앙에 두는 offset (scale 무관).
         *
         * @see centered
         */
        fun segmentCenterOffset(
            segmentStartPx: Px,
            segmentLengthPx: Px,
            viewportLengthPx: Px
        ): Px = segmentStartPx + (segmentLengthPx - viewportLengthPx) / 2f

        /**
         * pan 경계의 **주축** offset clamp (순수 함수) — 화면 중앙이 가리키는 content 주축 좌표를
         * 문서 주축 범위 `[0, contentLengthPx]` 안에 둔다.
         *
         * center-pivot forward 에서 화면 중앙(pivot)이 가리키는 content 좌표는
         * `screenToContent(P) = P + offset` 이다(pivot 은 배율 불변 고정점). 그래서 경계는 배율과
         * 무관하게
         * ```
         * offset ∈ [−P, contentLengthPx − P]
         * ```
         * 이고, page 가장자리는 화면 중앙까지 온다(화면 절반 여유). 밴드는 `contentLengthPx > 0` 이면
         * 비지 않으므로 중앙 수렴 갈래가 없다 — 짧은 문서도 주축으로 움직인다. 범위 안의 [offsetPx] 는
         * 그대로 돌려준다(값이 바뀌지 않으면 비트 동일).
         *
         * @param offsetPx clamp 대상 주축 offset (content px).
         * @param contentLengthPx 문서 주축 누적 길이 (content px).
         * @param pivotPx viewport 주축 pivot (screen px — viewport 주축 길이의 절반).
         * @return clamp 된 주축 offset.
         */
        fun clampMainAxisOffset(offsetPx: Px, contentLengthPx: Px, pivotPx: Px): Px =
            Px(offsetPx.value.coerceIn(-pivotPx.value, contentLengthPx.value - pivotPx.value))

        /**
         * pan 경계의 **교차축** offset clamp (순수 함수) — 문서가 화면에 (여유까지) 들어오면 중앙
         * 수렴, 아니면 끝단 여유 [marginPx] 를 둔 pan 경계.
         *
         * ```
         * 수렴:  scale · contentLengthPx + 2 · marginPx ≤ viewportLengthPx
         *          → offset = segmentCenterOffset(0, contentLengthPx, viewportLengthPx)
         * pan:   offset ∈ [P(1 − s)/s − m/s,  contentLengthPx − (V − P(1 − s))/s + m/s]
         * ```
         * pan 경계의 두 끝에서 문서 변과 화면 변 사이에 화면 px [marginPx] 만큼 회색이 보인다. 밴드
         * 중점이 수렴값과 같아 두 갈래 경계에서 연속이다. 경계 근방 float 오차로 하한이 상한을 넘으면
         * 수렴값을 쓴다(밴드 폭이 sub-pixel 인 구간).
         *
         * @param offsetPx clamp 대상 교차축 offset (content px).
         * @param contentLengthPx 문서 교차축 최대 길이 (content px).
         * @param viewportLengthPx viewport 교차축 길이 (screen px).
         * @param pivotPx viewport 교차축 pivot (screen px — viewport 교차축 길이의 절반).
         * @param scale 현재 배율.
         * @param marginPx 끝단 여유 (screen px — [CROSS_AXIS_EDGE_MARGIN_FACTOR] · viewport 교차축 길이).
         * @return clamp 된 교차축 offset.
         */
        fun clampCrossAxisOffset(
            offsetPx: Px,
            contentLengthPx: Px,
            viewportLengthPx: Px,
            pivotPx: Px,
            scale: Float,
            marginPx: Px
        ): Px {
            val centerOffset = segmentCenterOffset(
                segmentStartPx = Px(0f),
                segmentLengthPx = contentLengthPx,
                viewportLengthPx = viewportLengthPx
            )
            val content = contentLengthPx.value
            val viewport = viewportLengthPx.value
            val pivot = pivotPx.value
            val margin = marginPx.value
            if (scale * content + 2f * margin <= viewport) return centerOffset
            val minOffset = pivot * (1f - scale) / scale - margin / scale
            val maxOffset = content - (viewport - pivot * (1f - scale)) / scale + margin / scale
            if (minOffset > maxOffset) return centerOffset
            return Px(offsetPx.value.coerceIn(minOffset, maxOffset))
        }
    }

    init {
        require(scale in MIN_SCALE..MAX_SCALE) {
            "Scale must be between $MIN_SCALE and $MAX_SCALE, but was: $scale"
        }
    }

    /**
     * Apply zoom transformation
     *
     * Zooms around a pivot point (usually the center of the pinch gesture).
     * The pivot point remains stationary on screen during the zoom.
     *
     * Algorithm:
     * 1. Calculate new scale (clamped to [MIN_SCALE, MAX_SCALE])
     * 2. Find the content point currently visible at the pivot
     * 3. Adjust offset so that content point still appears at the pivot after zoom
     *
     * Mathematical derivation:
     * - Content at pivot before zoom: C = pivot / oldScale + oldOffset
     * - For C to appear at pivot after zoom: pivot = (C - newOffset) * newScale
     * - Solving for newOffset: newOffset = oldOffset + pivot * (1/oldScale - 1/newScale)
     *
     * @param factor Zoom factor (e.g., 1.5 = 150% of current zoom)
     * @param pivotX Zoom center X coordinate (screen pixels)
     * @param pivotY Zoom center Y coordinate (screen pixels)
     * @return New TransformState with updated zoom
     *
     * Usage:
     * ```kotlin
     * // Double the zoom, centered at (500, 300)
     * val zoomed = state.zoom(factor = 2.0f, pivotX = 500f, pivotY = 300f)
     * ```
     */
    fun zoom(factor: Float, pivotX: Px, pivotY: Px): TransformState {
        // Calculate new scale, clamped to valid range
        val newScale = (scale * factor).coerceIn(MIN_SCALE, MAX_SCALE)

        // If scale didn't change (at limit), return unchanged state
        if (newScale == scale) {
            return this
        }

        // Adjust offset to keep pivot point fixed on screen
        // Formula: newOffset = oldOffset + pivot * (newScale - oldScale) / (oldScale * newScale)
        // This ensures the content point at the pivot stays at the same screen position
        val deltaScale = newScale - scale
        val scaleFactor = deltaScale / (scale * newScale)
        val newOffsetX = offsetX + pivotX * scaleFactor
        val newOffsetY = offsetY + pivotY * scaleFactor

        return copy(
            scale = newScale,
            offsetX = newOffsetX,
            offsetY = newOffsetY,
            pivotX = pivotX,
            pivotY = pivotY
        )
    }

    /**
     * Apply pan transformation (content pixel 단위 — 직접 갱신)
     *
     * Moves the content offset by the specified delta.
     * Positive delta moves the viewport (shows content that was to the left/top).
     *
     * 본 overload는 content pixel 단위 직접 갱신용으로 보존됨. screen pixel 입력
     * 호출자는 [pan(deltaScreenX, deltaScreenY, scale)] overload 사용 권장.
     *
     * @param deltaX X direction movement (content pixels)
     * @param deltaY Y direction movement (content pixels)
     * @return New TransformState with updated offset
     *
     * Usage:
     * ```kotlin
     * // Pan right by 100 pixels, down by 50 pixels
     * val panned = state.pan(deltaX = 100f, deltaY = 50f)
     * ```
     */
    fun pan(deltaX: Px, deltaY: Px): TransformState {
        return copy(
            offsetX = offsetX + deltaX,
            offsetY = offsetY + deltaY
        )
    }

    /**
     * Apply pan transformation (screen pixel 단위 — scale 변환 SSoT)
     *
     * Screen pixel → content pixel 변환 SSoT.
     *
     * ## 책임
     * 본 overload = panning delta **단위 변환의 Single Source of Truth (SSoT)**.
     * screen pixel 입력을 content pixel 로 변환 (`/scale`) 하여
     * [pan(deltaX, deltaY)] overload 에 위임 (DRY 정합).
     *
     * ## 산식
     * ```
     * deltaContentX = deltaScreenX / scale
     * deltaContentY = deltaScreenY / scale
     * ```
     *
     * Forward transform `screen = (content - offset) * scale` 의 자연 inverse.
     * scale = 2.0 일 때 동일 screen delta 는 content delta 절반으로 매핑되어
     * panning 속도가 zoom level 과 정합 (사용자 손가락 추종).
     *
     * ## 부호 책임
     * 부호 반전 (`-`) 은 **호출자 책임**.
     * - drag delta `+` → 콘텐츠가 손가락 따라 같은 방향 이동 → offset `-` 갱신 필요
     * - 호출자는 `pan(-dragDeltaX, -dragDeltaY, scale)` 형태로 호출
     *
     * ## 호출 site
     * - `EditorCanvas` 1-finger panning (X+Y 양 방향)
     * - `EditorCanvas` 2-finger pinch+pan (centroid drag)
     *
     * ## scale = 0 차단
     * [TransformState] init block 의 `MIN_SCALE..MAX_SCALE` clamp 가
     * scale = 0 입력을 자연 차단. 본 함수에서 별도 require 불필요.
     *
     * ## Domain Layer pure
     * [Px] 인자만 사용 (Compose `Offset` / Android Framework 의존성 0).
     *
     * @param deltaScreenX Screen X delta (screen pixels — drag 부호 그대로)
     * @param deltaScreenY Screen Y delta (screen pixels — drag 부호 그대로)
     * @param scale Current zoom level (typically `this.scale`, 명시적 인자로 호출자 책임 명확화)
     * @return New TransformState with updated offset
     *
     * Usage:
     * ```kotlin
     * // 1-finger drag (delta = drag pixel)
     * transformState = transformState.pan(
     *     deltaScreenX = -dragDelta.x,    // 호출자 부호 책임
     *     deltaScreenY = -dragDelta.y,
     *     scale = transformState.scale
     * )
     * ```
     *
     * @see pan
     */
    fun pan(deltaScreenX: Px, deltaScreenY: Px, scale: Float): TransformState {
        // screen pixel → content pixel 변환 (DRY SSoT)
        val deltaContentX = deltaScreenX / scale
        val deltaContentY = deltaScreenY / scale
        return pan(deltaContentX, deltaContentY)
    }

    /**
     * 가로 + 세로 양축 중앙 정렬 초기 배치 TransformState 산출 (순수 함수).
     *
     * fit 상자 중심이 viewport 중앙 (가로 Px, 세로 Py) 에 오도록 offsetX·offsetY 를
     * 동시에 갱신한다. viewport 중앙 screen pivot forward 모델
     * (`screen = (c − offset)·scale + P·(1 − scale)`) 에서 이 offset 은 scale 무관하게
     * fit 상자 중심을 화면 중앙에 고정한다.
     *
     * 산식:
     * ```
     * offsetX = (fitWidthPx  - viewportWidthPx)  / 2
     * offsetY = (fitHeightPx - viewportHeightPx) / 2
     * ```
     *
     * fit 상자는 content 원점 `(0, 0)` 에서 시작하는 [fitWidthPx] × [fitHeightPx] 사각형이다 —
     * 상하 배치는 (문서 최대 폭, 첫 page 높이), 좌우 배치는 (첫 page 폭, 문서 최대 높이)라 어느
     * 쪽이든 그 중심이 첫 page 의 중심이다([computeFitScale] 과 같은 상자). 첫 페이지가 viewport
     * 보다 짧으면 offset 은 양수가 되어 페이지가 가운데에 온다.
     *
     * 두 축 항은 [segmentCenterOffset] (`segmentStartPx = 0f`) 위임이다 (DRY).
     *
     * Domain Layer pure — [Px] 인자만 수용 (Compose IntSize/Offset 의존 0).
     *
     * @param viewportWidthPx viewport 가로 pixel.
     * @param viewportHeightPx viewport 세로 pixel.
     * @param fitWidthPx fit 상자 가로 pixel.
     * @param fitHeightPx fit 상자 세로 pixel.
     * @param scale 적용 scale.
     * @return offsetX·offsetY 양축 중앙 + scale 적용한 새 TransformState.
     * @throws IllegalArgumentException scale 이 [MIN_SCALE]..[MAX_SCALE] 범위를 벗어나면
     *   data class init 불변식이 거부한다 (pan/zoom 선례와 동일 계약).
     *
     * @see segmentCenterOffset
     */
    fun centered(
        viewportWidthPx: Px,
        viewportHeightPx: Px,
        fitWidthPx: Px,
        fitHeightPx: Px,
        scale: Float = DEFAULT_SCALE
    ): TransformState {
        val centeredOffsetX = segmentCenterOffset(
            segmentStartPx = Px(0f),
            segmentLengthPx = fitWidthPx,
            viewportLengthPx = viewportWidthPx
        )
        val centeredOffsetY = segmentCenterOffset(
            segmentStartPx = Px(0f),
            segmentLengthPx = fitHeightPx,
            viewportLengthPx = viewportHeightPx
        )
        return copy(scale = scale, offsetX = centeredOffsetX, offsetY = centeredOffsetY)
    }

    /**
     * Reset to identity transform
     *
     * Returns the default state (100% zoom, no offset).
     *
     * @return TransformState.IDENTITY
     */
    fun reset(): TransformState = IDENTITY

    /**
     * Apply transform to content coordinates -> screen coordinates
     *
     * Formula: screenCoord = (contentCoord - offset) * scale
     *
     * @param contentX Content X coordinate (pixels)
     * @param contentY Content Y coordinate (pixels)
     * @return screen 좌표 점
     */
    fun contentToScreen(contentX: Px, contentY: Px): PointPx {
        val screenX = (contentX - offsetX) * scale
        val screenY = (contentY - offsetY) * scale
        return PointPx(screenX, screenY)
    }

    /**
     * Apply transform to content coordinates -> screen coordinates (transformOrigin pivot 반영)
     *
     * [screenToContent] 의 정확한 forward 역이다. 화면 변환 layer 의 pivot(screen px)을
     * 반영하여 round-trip (`content -> screen -> content == content`) 을 보장한다.
     *
     * Formula:
     * ```
     * screen = (content - offset) * scale + transformOrigin * (1 - scale)
     * ```
     *
     * ## Round-trip 정합 ([screenToContent] inverse)
     *
     * ```
     * content
     *   -> screen = (content - offset) * scale + transformOrigin * (1 - scale)   [본 함수]
     *   -> ((screen - transformOrigin * (1 - scale)) / scale) + offset           [screenToContent]
     *   = content  ✅
     * ```
     *
     * forward / inverse 가 동일 `transformOrigin` (screen-px) pivot 을 공유해야 round-trip 이
     * 성립한다 (`ViewportPivot.center` SSoT 공유). 무인자 [contentToScreen] 은 pivot-naive 라
     * round-trip 비정합이므로, pivot 이 활성 (scale != 1) 인 경로는 본 overload 를 사용한다.
     *
     * ## transformOrigin 미지정 케이스
     *
     * `transformOriginX = 0f`, `transformOriginY = 0f` 일 때 pivot 항이 소거되어
     * 식이 다음으로 환원된다:
     * ```
     * screen = (content - offset) * scale + 0 * (1 - scale)
     *        = (content - offset) * scale    (pivot 미적용)
     * ```
     *
     * 이는 무인자 [contentToScreen] overload 와 동일한 결과를 산출한다 (LSP).
     *
     * @param contentX Content X coordinate (pixels)
     * @param contentY Content Y coordinate (pixels)
     * @param transformOriginX 화면 변환 layer pivot X in screen pixels
     *                         (기본 0f — pivot 미적용).
     * @param transformOriginY 화면 변환 layer pivot Y in screen pixels
     *                         (기본 0f — pivot 미적용).
     * @return screen 좌표 점
     *
     * @see screenToContent
     */
    fun contentToScreen(
        contentX: Px,
        contentY: Px,
        transformOriginX: Px = Px(0f),
        transformOriginY: Px = Px(0f)
    ): PointPx {
        val screenX = (contentX - offsetX) * scale + transformOriginX * (1 - scale)
        val screenY = (contentY - offsetY) * scale + transformOriginY * (1 - scale)
        return PointPx(screenX, screenY)
    }

    /**
     * 가시 영역 content 치수 산출 — `viewport / scale` 단일 권위.
     *
     * scale 이 적용된 viewport 가 덮는 content space 의 가로·세로 크기 (content pixel) 다.
     * pan boundary clamp, viewport culling, 배치 dim 의 viewport 덮개 사각형이 이 보조량을 소비하므로,
     * 분산 재계산을 차단하기 위해 본 메서드를 단일 산출점으로 둔다. 변환 layer 를 담는 노드의 여백은
     * 이 값이 아니라 배율 무관 여백([graphicsLayerSpec] 의 `contentOriginX/Y`)이다.
     *
     * 산식:
     * ```
     * visibleW = viewportWidthPx  / scale
     * visibleH = viewportHeightPx / scale
     * ```
     *
     * scale = 2.0 이면 viewport 가 덮는 content 영역은 절반으로 줄고, scale = 0.5 이면 두 배로
     * 늘어난다 (zoom out 시 더 넓은 content 가 한 화면에 들어온다). scale 은 [init] 불변식이
     * [MIN_SCALE]..[MAX_SCALE] 로 강제하므로 0 division 은 구조적으로 차단된다.
     *
     * Domain Layer pure — [Px] 인자만 수용 (Compose `IntSize` 는 호출부에서 unwrap, DIP).
     *
     * @param viewportWidthPx viewport 가로 pixel (Compose `IntSize` 는 호출부에서 unwrap).
     * @param viewportHeightPx viewport 세로 pixel.
     * @return 가시 영역 content 치수 (content pixel).
     *
     * @see graphicsLayerSpec
     */
    fun visibleSize(viewportWidthPx: Px, viewportHeightPx: Px): SizePx =
        SizePx(viewportWidthPx / scale, viewportHeightPx / scale)

    /**
     * 변환 layer 인자 산출 — content px → screen px 정변환의 layer 표현 단일 권위.
     *
     * 편집 화면 변환 layer(배율 / 이동 / pivot)와 그 layer 를 담는 노드(치수 · content origin 배치)에
     * 필요한 모든 스칼라를 [GraphicsLayerSpec] 하나로 묶어 반환한다. 점변환 [contentToScreen]
     * (center-pivot, transformOrigin = Px/Py 공급) 과 동일 변환을 layer 형태로 인코딩하므로, 두 산출이
     * 동일 forward 모델을 공유한다:
     *
     * ```
     * scaleX/Y      = scale
     * margin        = ceil(viewport / MIN_SCALE)          (배율 무관 여백 — 정수 px)
     * translationX  = (-offsetX - marginW) * scale
     * translationY  = (-offsetY - marginH) * scale
     * pivot         = (originScreenX, originScreenY)       (layer-local px)
     *   originScreenX = viewport.width  / 2   (center-pivot screen-px)
     *   originScreenY = viewport.height / 2
     * contentOrigin = (marginW, marginH)                   (노드 안 content origin 배치)
     * ```
     *
     * 노드가 viewport (0, 0) 에 놓이고 content 점 c 가 노드 안 `c + margin` 에 있으므로
     * `screen = Px + (c + margin - Px) * scale + (-offset - margin) * scale = (c - offset)*scale + Px*(1-scale)`
     * — 여백 값과 무관하게 forward 모델이 성립한다. 여백을 최소 배율의 가시 치수(`viewport / MIN_SCALE`)
     * 이상으로 두는 것은 어느 배율에서든 어느 방향으로 밀어도 viewport 안이 노드 범위로 덮이게 하려는
     * 것이고([visibleSize] `≤ viewport / MIN_SCALE`), 배율과 무관하게 두는 것은 pinch 중 노드 치수 ·
     * content origin 배치가 바뀌지 않게 하려는 것이다(레이아웃 변화가 없으면 Compose 가 접근성 ·
     * content capture 에 레이아웃 변화를 알리지 않는다). 여백을 정수로 올리는 것은 content origin
     * 배치(정수 px)와 이동량이 같은 값을 쓰게 하려는 것이다.
     *
     * padded 치수는 [maxNodeExtentPx] 로 절사한다 — `min(cumulativeContentPx + 2*margin,
     * maxNodeExtentPx)`. 이 절사는 Compose 노드에 바인딩되는 값에만 적용되는 layout 표현 제약이며,
     * 좌표·pan·입력에 소비되는 원값(cumulativeContentWidthPx/HeightPx 그 자체)에는 영향을 주지
     * 않는다 — 이 메서드 밖의 소비처는 원값을 그대로 쓴다. pivot 은 layer-local px 값이라 절사와
     * 무관하다.
     *
     * Domain Layer pure — Compose `Offset` 미반환, [Px] 스칼라만 보유 ([GraphicsLayerSpec]).
     * Compose 타입 wrapping 및 `IntSize` → [Px] unwrap 은 presentation 잔류 (DIP).
     * [maxNodeExtentPx] 도 같은 이유로 [Px] 스칼라 인자다 — 이 값의 유도(Compose `Constraints` 비트
     * 패킹)는 presentation 이 소유하며, domain 은 "어떤 유한 상한" 이라는 사실만 안다.
     *
     * @param viewportWidthPx viewport 가로 pixel (Compose `IntSize` 는 호출부에서 unwrap).
     * @param viewportHeightPx viewport 세로 pixel.
     * @param cumulativeContentWidthPx 누적 content 가로 pixel.
     * @param cumulativeContentHeightPx 누적 content 세로 pixel.
     * @param maxNodeExtentPx 노드 치수 한 축의 px 상한 (presentation 소유 — 기본값 없음, 호출부가
     *   항상 명시).
     * @return 변환 layer 스칼라 묶음 [GraphicsLayerSpec].
     *
     * @see contentToScreen
     * @see GraphicsLayerSpec
     */
    fun graphicsLayerSpec(
        viewportWidthPx: Px,
        viewportHeightPx: Px,
        cumulativeContentWidthPx: Px,
        cumulativeContentHeightPx: Px,
        maxNodeExtentPx: Px
    ): GraphicsLayerSpec {
        val (marginW, marginH) = coverMargin(viewportWidthPx, viewportHeightPx)
        val paddedW = Px((cumulativeContentWidthPx.value + 2f * marginW.value).coerceAtMost(maxNodeExtentPx.value))
        val paddedH = Px((cumulativeContentHeightPx.value + 2f * marginH.value).coerceAtMost(maxNodeExtentPx.value))
        return GraphicsLayerSpec(
            scale = scale,
            translationX = (-offsetX - marginW) * scale,
            translationY = (-offsetY - marginH) * scale,
            paddedWidth = paddedW,
            paddedHeight = paddedH,
            contentOriginX = marginW,
            contentOriginY = marginH,
            originScreenX = viewportWidthPx / 2f,
            originScreenY = viewportHeightPx / 2f
        )
    }

    /**
     * 배율 무관 여백 — `ceil(viewport / MIN_SCALE)` (정수 px 값).
     *
     * 최소 배율에서의 가시 치수 이상이라 모든 배율의 가시 치수([visibleSize])를 덮는다.
     * 소비처는 [graphicsLayerSpec] 하나다.
     */
    private fun coverMargin(viewportWidthPx: Px, viewportHeightPx: Px): SizePx =
        SizePx(Px(ceil(viewportWidthPx.value / MIN_SCALE)), Px(ceil(viewportHeightPx.value / MIN_SCALE)))

    /**
     * Reverse transform: screen coordinates -> content coordinates
     *
     * transformOrigin pivot inverse 정합.
     *
     * ## transformOrigin pivot 반영 inverse
     *
     * 화면 변환 layer 는 forward transform 을 다음과 같이 적용한다
     * (pivot 포함):
     *
     * ```
     * screen = (content - offset) * scale + transformOrigin * (1 - scale)
     * ```
     *
     * 이에 대한 정확한 inverse 는 pivot 항을 반영한다:
     * ```
     * content = (screen - transformOrigin * (1 - scale)) / scale + offset
     * ```
     *
     * ## 수학 검증 (Round-trip)
     *
     * `content -> screen -> content` 항상 동일 값 산출:
     * ```
     * content
     *   -> screen = (content - offset) * scale + transformOrigin * (1 - scale)
     *   -> ((screen - transformOrigin * (1 - scale)) / scale) + offset
     *   = (((content - offset) * scale + transformOrigin * (1 - scale)) - transformOrigin * (1 - scale)) / scale + offset
     *   = ((content - offset) * scale) / scale + offset
     *   = (content - offset) + offset
     *   = content  ✅
     * ```
     *
     * ## transformOrigin 미지정 케이스
     *
     * `transformOriginX = 0f`, `transformOriginY = 0f` 일 때 pivot 항이 소거되어
     * 식이 다음으로 환원된다:
     * ```
     * content = (screen - 0 * (1 - scale)) / scale + offset
     *         = screen / scale + offset    (pivot 미적용)
     * ```
     *
     * pivot 을 지정하지 않는 호출은 이 형태로 동작한다 (LSP).
     *
     * @param screenX Screen X coordinate (pixels)
     * @param screenY Screen Y coordinate (pixels)
     * @param transformOriginX 화면 변환 layer pivot X in screen pixels
     *                         (기본 0f — pivot 미적용).
     * @param transformOriginY 화면 변환 layer pivot Y in screen pixels
     *                         (기본 0f — pivot 미적용).
     * @return content 좌표 점
     */
    fun screenToContent(
        screenX: Px,
        screenY: Px,
        transformOriginX: Px = Px(0f),
        transformOriginY: Px = Px(0f)
    ): PointPx {
        // origin/pivot 반영 정확한 inverse:
        // content = (screen - transformOrigin * (1 - scale)) / scale + offset
        val contentX = (screenX - transformOriginX * (1 - scale)) / scale + offsetX
        val contentY = (screenY - transformOriginY * (1 - scale)) / scale + offsetY
        return PointPx(contentX, contentY)
    }

    /**
     * content 사각형을 viewport **여백 밴드** 안으로 들여오는 축별 최소 이동 offset (순수 함수).
     *
     * 가로 · 세로 두 축에 같은 규칙을 따로 적용한다. 한 축의 가시 구간 =
     * `[visibleStart, visibleStart + visibleLength]` (visibleStart = [screenToContent]`(0f, 0f, pivot)` 의
     * 그 축 성분, visibleLength = [visibleSize] 의 그 축 성분 — INV-A/INV-C 재사용, 재유도 0) 에서 양
     * 가장자리를 `p = paddingFactor × visibleLength` 만큼 대칭으로 들여놓은 **여백 밴드**
     * `[visibleStart + p, visibleStart + visibleLength − p]` 로 술어 · 정렬을 모두 판정한다.
     * 사각형의 그 축 구간이 완전 포함(양 끝 모두 안, 경계 등호는 "안")이면 그 축은 null — 이동 불요.
     * 시작 쪽(위 · 왼쪽)으로 이탈이면 구간 시작을 여백 밴드 시작에, 끝 쪽(아래 · 오른쪽)으로 이탈이면
     * 구간 끝을 여백 밴드 끝에 정렬한다. 양쪽 다 이탈이면 시작 쪽이 우선이다 — 구간이 여백 밴드보다
     * 커도 한쪽으로만 벗어나 있으면 그쪽에 정렬한다. 결과는 raw edge 정렬(`paddingFactor = 0f`) 값에서
     * `p` 만큼 안쪽으로 물러난 값과 같다.
     *
     * center-pivot forward 에서 정렬 결과는 `start − p + P*(1-scale)/scale` /
     * `end + p − viewport/scale + P*(1-scale)/scale` 로 pivot 항이 남는 **scale 의존** 식이다 —
     * 목표점이 pivot 이라 항이 소거되는 [segmentCenterOffset] 와 성질이 다르다.
     * 결과는 출발 offset 과 무관하다(술어에만 쓰인다). 커서 추종과 Undo/Redo 되돌림 노출이 이 함수
     * 하나를 쓴다 — 두 축이 같은 규칙이라 사본이 없다. Domain pure — [Px] 스칼라만.
     *
     * @param rectLeftPx content-space 사각형 left (pixel).
     * @param rectTopPx content-space 사각형 top (pixel).
     * @param rectRightPx content-space 사각형 right (pixel).
     * @param rectBottomPx content-space 사각형 bottom (pixel).
     * @param viewportWidthPx viewport 가로 pixel.
     * @param viewportHeightPx viewport 세로 pixel.
     * @param transformOriginX 화면 변환 layer pivot X in screen pixels.
     * @param transformOriginY 화면 변환 layer pivot Y in screen pixels.
     * @param paddingFactor 가시 구간 양 가장자리 들여놓기 비율 (기본 [FOLLOW_EDGE_INSET_FACTOR], 두 축
     *   공통). `0f` 이면 여백 없는 raw edge 정렬로 퇴화한다. 유효 범위 `0 ≤ factor < 0.5`.
     * @return 축별 정렬 offset — 그 축이 이미 여백 밴드 안이면 그 축은 옮기지 않는다([BringIntoViewOffset.movesX] ·
     *   [BringIntoViewOffset.movesY] 가 false, offset 은 지금 값).
     * @throws IllegalArgumentException [paddingFactor] 가 `0 ≤ factor < 0.5` 범위를 벗어나면.
     *
     * @see visibleSize
     * @see screenToContent
     * @see segmentCenterOffset
     * @see FOLLOW_EDGE_INSET_FACTOR
     */
    fun bringRectIntoViewOffset(
        rectLeftPx: Px, rectTopPx: Px,
        rectRightPx: Px, rectBottomPx: Px,
        viewportWidthPx: Px, viewportHeightPx: Px,
        transformOriginX: Px, transformOriginY: Px,
        paddingFactor: Float = FOLLOW_EDGE_INSET_FACTOR
    ): BringIntoViewOffset {
        require(paddingFactor >= 0f && paddingFactor < 0.5f) {
            "paddingFactor must be in [0, 0.5), but was: $paddingFactor"
        }
        val (visibleLeft, visibleTop) = screenToContent(Px(0f), Px(0f), transformOriginX, transformOriginY)
        val (visibleWidth, visibleHeight) = visibleSize(viewportWidthPx, viewportHeightPx)
        val exitX = insetBandExitOrNaN(rectLeftPx, rectRightPx, visibleLeft, visibleWidth, paddingFactor)
        val exitY = insetBandExitOrNaN(rectTopPx, rectBottomPx, visibleTop, visibleHeight, paddingFactor)
        val movesX = !exitX.value.isNaN()
        val movesY = !exitY.value.isNaN()
        return BringIntoViewOffset(
            offsetX = if (movesX) offsetX + exitX else offsetX,
            offsetY = if (movesY) offsetY + exitY else offsetY,
            movesX = movesX,
            movesY = movesY
        )
    }

    /**
     * 한 축의 여백 밴드 술어 + edge 이탈량 — [bringRectIntoViewOffset] 의 축별 본체.
     *
     * 구간이 여백 밴드 안이면 NaN(옮기지 않음), 시작 쪽 이탈이면 `구간 시작 − 밴드 시작`, 끝 쪽 이탈이면 `구간 끝 − 밴드 끝` 이다.
     * 술어가 모두 거짓이면(입력에 NaN 이 섞인 경우 포함) NaN 이고, 참인 갈래의 뺄셈은 NaN 을 내지 않는다(∞ − ∞ 는 술어가 막는다).
     * NaN 을 "옮기지 않음" 표지로 쓰는 것은 nullable 반환이 값을 감싸지 않게 하려는 것이다.
     */
    private fun insetBandExitOrNaN(
        segmentStart: Px,
        segmentEnd: Px,
        visibleStart: Px,
        visibleLength: Px,
        paddingFactor: Float
    ): Px {
        val pad = paddingFactor * visibleLength.value
        val insetStart = visibleStart.value + pad
        val insetEnd = visibleStart.value + visibleLength.value - pad
        return when {
            segmentStart.value < insetStart -> Px(segmentStart.value - insetStart)
            segmentEnd.value > insetEnd -> Px(segmentEnd.value - insetEnd)
            else -> Px(Float.NaN)
        }
    }
}
