package com.starpiece.docunote.domain.layout.model

import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section

/**
 * 문서 위치 (논리적 구조)
 *
 * 문서 내 특정 위치를 Section, Paragraph, Run, offset으로 표현합니다.
 * 텍스트 커서 위치, 선택 범위 등에 사용됩니다.
 *
 * MVP Phase 1 간소화:
 * - Paragraph 레벨까지만 정확
 * - Run은 Paragraph의 첫 번째 Run 또는 null
 * - offset은 항상 0 (Paragraph 시작점)
 *
 * Phase 2+ 개선:
 * - Run 레벨 정밀도 추가
 * - 문자 단위 정확한 offset 계산
 *
 * @property section 위치가 속한 Section (페이지 설정 단위)
 * @property paragraph 위치가 속한 Paragraph (단락)
 * @property run 위치가 속한 Run (텍스트 조각), MVP에서는 null 가능
 * @property offset Run 내 문자 오프셋, MVP에서는 항상 0
 *
 * 사용 예:
 * ```kotlin
 * // 사용자가 화면을 터치했을 때
 * val position = positionCalculator.hitTest(touchX, touchY)
 * textEditor.setCursor(position.paragraph, position.run, position.offset)
 * ```
 */
data class DocumentPosition(
    val section: Section,
    val paragraph: Paragraph,
    val run: Run?,      // MVP: Paragraph의 첫 Run 또는 null
    val offset: Int     // MVP: 항상 0 (Phase 2+: 정확한 offset)
) {
    /**
     * DocumentPosition이 유효한지 검증
     *
     * @return true if valid, false otherwise
     */
    fun isValid(): Boolean {
        return offset >= 0
    }

    /**
     * Paragraph 시작 위치인지 확인
     *
     * MVP에서는 항상 true를 반환합니다.
     *
     * @return true if at paragraph start
     */
    fun isAtParagraphStart(): Boolean {
        return offset == 0 && (run == null || run == paragraph.runs.firstOrNull())
    }

    companion object {
        /**
         * 빈 위치 생성 (에러 처리용)
         *
         * 유효하지 않은 위치를 표현할 때 사용합니다.
         */
        fun empty(section: Section, paragraph: Paragraph): DocumentPosition {
            return DocumentPosition(
                section = section,
                paragraph = paragraph,
                run = null,
                offset = 0
            )
        }
    }
}

/**
 * 문서 좌표 (EMU 단위)
 *
 * 화면 픽셀 좌표를 문서의 EMU 좌표로 변환한 결과를 표현합니다.
 * 손글씨, 도형 등의 입력 시 터치 좌표를 문서 좌표로 변환하는 데 사용됩니다.
 *
 * @property section 좌표가 속한 Section
 * @property paragraph 좌표가 속한 Paragraph (가장 가까운 Paragraph)
 * @property x_EMU 문서 좌표계 기준 X 좌표 (EMU)
 * @property y_EMU 문서 좌표계 기준 Y 좌표 (EMU)
 *
 * 사용 예:
 * ```kotlin
 * // 손글씨 입력 시
 * val coord = positionCalculator.screenToDocumentEMU(touchX, touchY)
 * handwritingEngine.addStrokePoint(coord.x_EMU, coord.y_EMU)
 * ```
 */
data class DocumentCoordinate(
    val section: Section,
    val paragraph: Paragraph,
    val x_EMU: Int,
    val y_EMU: Int
) {
    /**
     * 좌표의 거리 계산 (유클리드 거리)
     *
     * @param other 비교할 다른 좌표
     * @return 거리 (EMU 단위)
     */
    fun distanceTo(other: DocumentCoordinate): Float {
        val dx = (x_EMU - other.x_EMU).toFloat()
        val dy = (y_EMU - other.y_EMU).toFloat()
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }
}

/**
 * 화면 좌표 (픽셀 단위)
 *
 * 화면 상의 픽셀 좌표를 표현합니다.
 * 렌더링 시 문서 요소의 화면 위치를 나타냅니다.
 *
 * @property x 화면 X 좌표 (픽셀)
 * @property y 화면 Y 좌표 (픽셀)
 *
 * 사용 예:
 * ```kotlin
 * // 렌더링 시
 * val screenCoord = positionCalculator.documentToScreenPixel(emu_x, emu_y)
 * canvas.drawText(text, screenCoord.x, screenCoord.y, paint)
 * ```
 */
data class ScreenCoordinate(
    val x: Float,
    val y: Float
) {
    /**
     * 좌표의 거리 계산 (유클리드 거리)
     *
     * @param other 비교할 다른 좌표
     * @return 거리 (픽셀 단위)
     */
    fun distanceTo(other: ScreenCoordinate): Float {
        val dx = x - other.x
        val dy = y - other.y
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }

    /**
     * 화면 경계 내에 있는지 확인
     *
     * @param width 화면 너비
     * @param height 화면 높이
     * @return true if within bounds, false otherwise
     */
    fun isWithinBounds(width: Float, height: Float): Boolean {
        return x >= 0f && x <= width && y >= 0f && y <= height
    }
}

/**
 * EMU 좌표계 기반 직사각형 영역
 *
 * 문서 요소(Paragraph, Drawing 등)의 경계를 표현합니다.
 * 레이아웃 계산, hit test, 렌더링 등에 사용됩니다.
 *
 * @property left 좌측 경계 (EMU)
 * @property top 상단 경계 (EMU)
 * @property right 우측 경계 (EMU)
 * @property bottom 하단 경계 (EMU)
 *
 * 사용 예:
 * ```kotlin
 * val bounds = layoutEngine.getParagraphBounds(paragraph)
 * if (bounds.contains(emu_x, emu_y)) {
 *     // 클릭된 Paragraph
 * }
 * ```
 */
@kotlinx.serialization.Serializable
data class RectEMU(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    /**
     * 영역 너비 (EMU)
     */
    val width: Int
        get() = right - left

    /**
     * 영역 높이 (EMU)
     */
    val height: Int
        get() = bottom - top

    /**
     * 중심점 X 좌표 (EMU)
     */
    val centerX: Int
        get() = (left + right) / 2

    /**
     * 중심점 Y 좌표 (EMU)
     */
    val centerY: Int
        get() = (top + bottom) / 2

    /**
     * 특정 점이 영역 내부에 있는지 확인
     *
     * @param x X 좌표 (EMU)
     * @param y Y 좌표 (EMU)
     * @return true if inside, false otherwise
     */
    fun contains(x: Int, y: Int): Boolean {
        return x in left..right && y in top..bottom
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
        return width <= 0 || height <= 0
    }

    // ========================================================================
    // P1: RectEMU 유효성 검증 (Stage 2)
    // ========================================================================

    /**
     * 영역이 유효한지 검증 (Stage 2)
     *
     * RectEMU의 유효성을 검증하여 잘못된 영역이 시스템에 전파되는 것을 방지합니다.
     *
     * **검증 항목**:
     * 1. ✅ 좌표가 음수가 아닌지 (문서 좌표계 정의상 음수 불가)
     * 2. ✅ left ≤ right (너비 >= 0)
     * 3. ✅ top ≤ bottom (높이 >= 0)
     * 4. ✅ 좌표가 MAX_EMU_COORDINATE를 초과하지 않는지 (DEBUG 빌드만)
     *
     * **Fail-Fast 정책**: 유효하지 않은 영역은 즉시 거부하여 조기 문제 발견.
     *
     * @throws IllegalArgumentException 다음의 경우 예외 발생:
     * - left, top, right, bottom 중 하나라도 음수인 경우
     * - left > right 또는 top > bottom인 경우 (좌표 순서 오류)
     * - 좌표가 MAX_EMU_COORDINATE를 초과하는 경우 (DEBUG 빌드만)
     *
     * @see isValid
     * @see com.starpiece.docunote.domain.layout.CoordinateValidator.MAX_EMU_COORDINATE
     *
     * **사용 예**:
     * ```kotlin
     * fun createBounds(x1: Int, y1: Int, x2: Int, y2: Int): RectEMU {
     *     val bounds = RectEMU(
     *         left = min(x1, x2),
     *         top = min(y1, y2),
     *         right = max(x1, x2),
     *         bottom = max(y1, y2)
     *     )
     *
     *     // 검증
     *     try {
     *         bounds.validate()
     *         return bounds
     *     } catch (e: IllegalArgumentException) {
     *         Log.e(TAG, "Invalid bounds: ${e.message}")
     *         throw e
     *     }
     * }
     * ```
     */
    @Throws(IllegalArgumentException::class)
    fun validate() {
        // 1. 음수 좌표 검증
        require(left >= 0) {
            "left must be non-negative: $left"
        }
        require(top >= 0) {
            "top must be non-negative: $top"
        }
        require(right >= 0) {
            "right must be non-negative: $right"
        }
        require(bottom >= 0) {
            "bottom must be non-negative: $bottom"
        }

        // 2. 좌표 순서 검증 (left ≤ right, top ≤ bottom)
        require(left <= right) {
            "left ($left) must be <= right ($right)"
        }
        require(top <= bottom) {
            "top ($top) must be <= bottom ($bottom)"
        }

        // 3. 최대값 검증
        val maxCoord = com.starpiece.docunote.domain.layout.CoordinateValidator.MAX_EMU_COORDINATE
        require(left <= maxCoord) {
            "left ($left) exceeds maximum ($maxCoord)"
        }
        require(top <= maxCoord) {
            "top ($top) exceeds maximum ($maxCoord)"
        }
        require(right <= maxCoord) {
            "right ($right) exceeds maximum ($maxCoord)"
        }
        require(bottom <= maxCoord) {
            "bottom ($bottom) exceeds maximum ($maxCoord)"
        }
    }

    /**
     * 영역이 유효한지 확인 (예외 없이)
     *
     * validate()와 동일한 검증을 수행하지만 예외를 던지지 않고 boolean을 반환합니다.
     * 검증 실패 시 복구 로직을 수행하거나 기본값을 사용하고자 할 때 유용합니다.
     *
     * **검증 항목**: validate()와 동일
     * - 좌표 음수 검증
     * - 좌표 순서 검증 (left ≤ right, top ≤ bottom)
     * - 최대값 검증 (MAX_EMU_COORDINATE)
     *
     * **validate()와의 차이**:
     * - `validate()`: 예외 발생 (Fail-Fast)
     * - `isValid()`: boolean 반환 (복구 가능)
     *
     * @return true if valid, false otherwise
     *
     * @see validate
     *
     * **사용 예**:
     * ```kotlin
     * fun normalizeRect(rect: RectEMU): RectEMU {
     *     if (rect.isValid()) {
     *         return rect  // 이미 유효함
     *     }
     *
     *     // 유효하지 않으면 정규화
     *     Log.w(TAG, "Invalid rect detected, normalizing: $rect")
     *     return RectEMU(
     *         left = max(0, min(rect.left, rect.right)),
     *         top = max(0, min(rect.top, rect.bottom)),
     *         right = max(0, max(rect.left, rect.right)),
     *         bottom = max(0, max(rect.top, rect.bottom))
     *     )
     * }
     * ```
     */
    fun isValid(): Boolean {
        return try {
            validate()
            true
        } catch (e: IllegalArgumentException) {
            false
        }
    }

    /**
     * 영역 확장
     *
     * 상하좌우로 지정된 크기만큼 영역을 확장합니다.
     *
     * @param delta 확장 크기 (EMU)
     * @return 확장된 새 영역
     */
    fun expand(delta: Int): RectEMU {
        return RectEMU(
            left = left - delta,
            top = top - delta,
            right = right + delta,
            bottom = bottom + delta
        )
    }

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
            left = maxOf(left, other.left),
            top = maxOf(top, other.top),
            right = minOf(right, other.right),
            bottom = minOf(bottom, other.bottom)
        )
    }

    companion object {
        /**
         * 빈 영역 생성
         */
        fun empty(): RectEMU = RectEMU(0, 0, 0, 0)

        /**
         * 너비와 높이로 영역 생성
         *
         * @param left 좌측 경계
         * @param top 상단 경계
         * @param width 너비
         * @param height 높이
         * @return 생성된 영역
         */
        fun fromDimensions(left: Int, top: Int, width: Int, height: Int): RectEMU {
            return RectEMU(left, top, left + width, top + height)
        }
    }
}

// ============================================================================
// MVP Phase 1: 도메인 모델 사용
// ============================================================================
//
// Document, Section, Paragraph, Run 클래스는 domain.document.model에서 import됩니다.
// ============================================================================
