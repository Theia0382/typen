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
