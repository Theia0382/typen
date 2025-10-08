package com.starpiece.docunote.domain.document.model

import kotlinx.serialization.Serializable

/**
 * 단락 내 요소의 공통 인터페이스
 *
 * Paragraph는 여러 타입의 요소를 포함할 수 있습니다.
 * sealed interface를 사용하여 타입 안전성을 보장합니다.
 *
 * MVP Phase 1 구현:
 * - Run (텍스트 조각)
 *
 * Phase 2 추가:
 * - DrawingElement (손글씨, 도형)
 *
 * Phase 3 추가:
 * - MathElement (수식)
 * - ImageElement (이미지)
 *
 * sealed interface 사용 이유:
 * - 타입 안전성: when 표현식에서 모든 타입 처리 강제
 * - 확장성: 새 타입 추가 시 컴파일 타임 검증
 * - 명시적 계층: ParagraphElement의 하위 타입이 명확함
 *
 * @see Run
 */
@Serializable
sealed interface ParagraphElement {
    /**
     * 요소의 고유 ID
     *
     * 문서 내에서 요소를 식별하는 UUID 문자열입니다.
     */
    val id: String

    /**
     * 요소 검증
     *
     * 요소의 데이터 무결성을 확인합니다.
     * MVP에서는 기본 검증만 수행합니다.
     *
     * @return 요소가 유효하면 true
     */
    fun validate(): Boolean
}
