package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.layout.model.RectEMU

/**
 * 레이아웃 엔진 인터페이스
 *
 * Document의 모든 요소(Paragraph, Drawing 등)의 화면 배치를 계산합니다.
 *
 * MVP Phase 1: 기본 텍스트 레이아웃만 지원
 * - Paragraph 단위 레이아웃
 * - 줄 바꿈 계산
 * - 경계 사각형 계산
 *
 * Phase 2 추가:
 * - 손글씨 레이아웃
 * - 도형 레이아웃
 * - 이미지, 수식 레이아웃
 *
 * @see LayoutEngineImpl (구현체는 Layout Module에서 제공)
 */
interface LayoutEngine {
    /**
     * 전체 문서 레이아웃 계산
     *
     * Document의 모든 Section, Paragraph를 순회하며 레이아웃을 계산합니다.
     *
     * @param document 레이아웃을 계산할 문서
     */
    fun calculateLayout(document: Document)

    /**
     * 특정 Paragraph 레이아웃 무효화
     *
     * 텍스트가 변경되었을 때 해당 Paragraph의 레이아웃을 다시 계산하도록 표시합니다.
     *
     * @param paragraph 무효화할 Paragraph
     */
    fun invalidate(paragraph: Paragraph)

    /**
     * Paragraph의 경계 사각형 가져오기
     *
     * 레이아웃 계산 결과에서 Paragraph의 화면 위치와 크기를 반환합니다.
     *
     * MVP: 간소화된 경계 반환
     * Phase 2: 정확한 텍스트 경계 계산
     *
     * @param paragraph 경계를 가져올 Paragraph
     * @return EMU 좌표계 기반 사각형
     */
    fun getParagraphBounds(paragraph: Paragraph): RectEMU

    /**
     * 레이아웃이 유효한지 확인
     *
     * @return 모든 요소의 레이아웃이 계산되었으면 true
     */
    fun isLayoutValid(): Boolean
}
