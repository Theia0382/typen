package com.starpiece.typen.document

/**
 * EMU 좌표계 기반 직사각형 영역
 *
 * 문서 요소(Paragraph, Drawing 등)의 경계를 표현합니다.
 * 레이아웃 계산, hit test, 렌더링 등에 사용됩니다.
 *
 * **좌표 타입**: [Emu] (정수 `Long` EMU 를 감싼 값 타입 — 직렬화하면 `Long` 그대로)
 * - A0 페이지(~42M EMU) + multi-page 누적(>= 10 pages, ~107M+) + extreme zoom out 안전 보장
 * - PointEMU 와 같은 [Emu] 성분
 *
 * @property left 좌측 경계 (EMU)
 * @property top 상단 경계 (EMU)
 * @property right 우측 경계 (EMU)
 * @property bottom 하단 경계 (EMU)
 *
 * 사용 예:
 * ```kotlin
 * val contentArea = layoutEngine.computeContentArea(pageSettings)
 * if (contentArea.contains(emuX, emuY)) {
 *     // 페이지 콘텐츠 영역 안
 * }
 * ```
 */
@kotlinx.serialization.Serializable
data class RectEMU(
    val left: Emu,
    val top: Emu,
    val right: Emu,
    val bottom: Emu
) {
    /**
     * 영역 너비 (EMU)
     */
    val width: Emu
        get() = right - left

    /**
     * 영역 높이 (EMU)
     */
    val height: Emu
        get() = bottom - top

    /**
     * 중심점 X 좌표 (EMU)
     */
    val centerX: Emu
        get() = (left + right) / 2

    /**
     * 중심점 Y 좌표 (EMU)
     */
    val centerY: Emu
        get() = (top + bottom) / 2

    /**
     * 특정 점이 영역 내부에 있는지 확인
     *
     * **반열림 구간**: `left ≤ x < right && top ≤ y < bottom`
     *
     * 인접 영역 hit test 중복 방지를 위한 반열림 구간 (`RectPx.contains` /
     * `android.graphics.RectF.contains` / `RectF.intersects` 등 Android Graphics 정합).
     *
     * @param x X 좌표 (EMU)
     * @param y Y 좌표 (EMU)
     * @return 내부이면 true (right / bottom 경계는 제외)
     */
    fun contains(x: Emu, y: Emu): Boolean {
        return x >= left && x < right && y >= top && y < bottom
    }

    /**
     * 다른 영역과 교차하는지 확인
     *
     * @param other 비교할 영역
     * @return true if intersects, false otherwise
     */
    fun intersects(other: RectEMU): Boolean {
        return !(right < other.left ||
                left > other.right ||
                bottom < other.top ||
                top > other.bottom)
    }

    /**
     * 빈 영역인지 확인
     *
     * 너비 또는 높이가 0 이하인 경우 빈 영역으로 간주합니다.
     *
     * @return true if empty, false otherwise
     */
    fun isEmpty(): Boolean {
        return width.value <= 0 || height.value <= 0
    }

    // ========================================================================
    // RectEMU 유효성 검증
    // ========================================================================

    /**
     * I-PE1 invariant 보장 — `width > 0 && height > 0` 를 위한 epsilon padding 적용.
     *
     * 단일 점 도형 / 동일 좌표 시작점-끝점의 경우 calculateBounds 가 width / height = 0 인
     * RectEMU 를 산출할 수 있으므로, [EPSILON] padding 을 right / bottom 에 적용합니다
     * (1 EMU = 1/914400 inch, 시각적 영향 0).
     *
     * 이미 positive (width > 0 && height > 0) 인 경우 `this` 를 그대로 반환합니다
     * (불필요한 인스턴스 생성 방지).
     *
     * @return width > 0 && height > 0 이 보장된 RectEMU
     */
    fun ensurePositive(): RectEMU {
        val needsRightPadding = right <= left
        val needsBottomPadding = bottom <= top
        if (!needsRightPadding && !needsBottomPadding) return this
        return RectEMU(
            left = left,
            top = top,
            right = if (needsRightPadding) left + EPSILON else right,
            bottom = if (needsBottomPadding) top + EPSILON else bottom
        )
    }

    /**
     * 영역 확장
     *
     * 상하좌우로 지정된 크기만큼 영역을 확장합니다.
     *
     * @param delta 확장 크기 (EMU)
     * @return 확장된 새 영역
     */
    fun expand(delta: Emu): RectEMU {
        return RectEMU(
            left = left - delta,
            top = top - delta,
            right = right + delta,
            bottom = bottom + delta
        )
    }

    /**
     * 평행 이동
     *
     * 네 변을 같은 양만큼 옮깁니다. 크기는 그대로입니다.
     *
     * @param dx 가로 이동량 (EMU)
     * @param dy 세로 이동량 (EMU)
     * @return 이동한 새 영역
     */
    fun offset(dx: Emu, dy: Emu): RectEMU = RectEMU(left + dx, top + dy, right + dx, bottom + dy)

    /**
     * 두 영역의 교집합 계산
     *
     * @param other 다른 영역
     * @return 교집합 영역, 교차하지 않으면 empty 반환
     */
    fun intersect(other: RectEMU): RectEMU {
        if (!intersects(other)) {
            return empty()
        }
        return RectEMU(
            left = Emu.max(left, other.left),
            top = Emu.max(top, other.top),
            right = Emu.min(right, other.right),
            bottom = Emu.min(bottom, other.bottom)
        )
    }

    /**
     * 두 영역을 모두 포함하는 최소 bounding rect 계산
     *
     * 두 영역이 교차하지 않아도 항상 유효한 결과를 반환한다(빈 영역 폴백 없음) — [intersect] 와
     * 달리 합집합은 두 rect 의 최소/최대 좌표를 그대로 묶으면 항상 두 영역을 포함하는 사각형이
     * 성립하기 때문이다.
     *
     * @param other 다른 영역
     * @return 두 영역을 모두 포함하는 최소 bounding rect
     */
    fun union(other: RectEMU): RectEMU {
        return RectEMU(
            left = Emu.min(left, other.left),
            top = Emu.min(top, other.top),
            right = Emu.max(right, other.right),
            bottom = Emu.max(bottom, other.bottom)
        )
    }

    companion object {
        /**
         * EMU 좌표 비교 시 사용하는 허용 오차 (1 EMU = 1/914400 inch, 시각적 영향 0).
         *
         * Domain / Application / Presentation 레이어 전체에서 bounds padding 및
         * bounds-geometry 정합 검증 (`I-SE1`) 에 사용되는 **SSoT 상수**.
         *
         * **용도**:
         * - I-PE1 invariant 보장: `bounds.width > 0 && bounds.height > 0` 를 위해
         *   단일 점 / 정지 도형 / 수직·수평 선에 epsilon padding 적용.
         * - I-SE1 invariant 검증: `bounds ≈ geometry.calculateBounds()` 정합 시
         *   허용 오차로 사용.
         *
         * @see com.starpiece.typen.document.model.ShapeElement (I-SE1)
         * @see com.starpiece.typen.document.model.PageElement (I-PE1)
         */
        val EPSILON: Emu = Emu(1L)

        /**
         * 빈 영역 생성
         */
        fun empty(): RectEMU = RectEMU(Emu.ZERO, Emu.ZERO, Emu.ZERO, Emu.ZERO)
    }

    /**
     * RectEMU의 중심점 반환
     */
    val center: PointEMU
        get() = PointEMU(centerX, centerY)

    /**
     * RectEMU의 좌상단 점 반환
     */
    val topLeft: PointEMU
        get() = PointEMU(left, top)

    /**
     * RectEMU의 우상단 점 반환
     */
    val topRight: PointEMU
        get() = PointEMU(right, top)

    /**
     * RectEMU의 좌하단 점 반환
     */
    val bottomLeft: PointEMU
        get() = PointEMU(left, bottom)

    /**
     * RectEMU의 우하단 점 반환
     */
    val bottomRight: PointEMU
        get() = PointEMU(right, bottom)

    /**
     * RectEMU의 상단 중간점 반환
     */
    val topCenter: PointEMU
        get() = PointEMU(centerX, top)

    /**
     * RectEMU의 하단 중간점 반환
     */
    val bottomCenter: PointEMU
        get() = PointEMU(centerX, bottom)

    /**
     * RectEMU의 좌측 중간점 반환
     */
    val middleLeft: PointEMU
        get() = PointEMU(left, centerY)

    /**
     * RectEMU의 우측 중간점 반환
     */
    val middleRight: PointEMU
        get() = PointEMU(right, centerY)
}
