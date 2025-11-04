package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.layout.model.DocumentPosition
import com.starpiece.docunote.domain.layout.model.Point2D

/**
 * hitTest() 결과를 명시적으로 표현하는 Sealed Class
 *
 * 성공/실패를 타입으로 구분하고, 실패 원인을 구체화합니다.
 * when 표현식으로 컴파일 타임 에러 처리를 강제합니다.
 */
sealed class HitTestResult {

    /**
     * hitTest 성공
     *
     * @property section 찾은 Section
     * @property paragraph 찾은 Paragraph
     * @property run 찾은 Run (nullable: Paragraph에 Run이 없을 수 있음)
     * @property localOffset Run 내 문자 offset (0-based)
     */
    data class Success(
        val section: Section,
        val paragraph: Paragraph,
        val run: Run?,
        val localOffset: Int
    ) : HitTestResult() {
        init {
            require(localOffset >= 0) { "localOffset must be non-negative: $localOffset" }
            if (run != null) {
                require(localOffset <= run.text.length) {
                    "localOffset ($localOffset) exceeds run text length (${run.text.length})"
                }
            }
        }
    }

    /**
     * 클릭 지점이 Document 범위 밖
     *
     * @property clickedPoint 클릭한 좌표 (global)
     */
    data class OutOfBounds(
        val clickedPoint: Point2D
    ) : HitTestResult()

    /**
     * Section은 찾았으나 Paragraph를 찾지 못함
     *
     * @property section 찾은 Section (nullable: Section도 못 찾은 경우)
     */
    data class NoParagraphFound(
        val section: Section?
    ) : HitTestResult()

    /**
     * Paragraph는 찾았으나 Run을 찾지 못함
     *
     * Paragraph가 비어있거나, 클릭 위치가 텍스트 범위 밖인 경우.
     *
     * @property paragraph 찾은 Paragraph
     */
    data class NoRunFound(
        val paragraph: Paragraph
    ) : HitTestResult()

    /**
     * 성공 여부 확인
     */
    fun isSuccess(): Boolean = this is Success

    /**
     * Success인 경우 DocumentPosition 변환
     * 실패 시 null 반환
     */
    fun toDocumentPositionOrNull(): DocumentPosition? {
        return when (this) {
            is Success -> DocumentPosition(section, paragraph, run, localOffset)
            else -> null
        }
    }
}
