package com.starpiece.docunote.domain.handwriting.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 지우개 모드를 정의합니다.
 *
 * 지우개는 두 가지 삭제 모드를 지원합니다:
 *
 * MVP Phase 2:
 * - STROKE_GROUP: 획(DrawingElement) 단위 삭제
 *   - 지우개가 닿은 영역 내의 모든 DrawingElement를 삭제
 *   - 구현 단순, 사용자 경험 직관적
 *   - 손글씨 수정의 기본 모드
 *
 * Phase 3+:
 * - PARTIAL: 개별 Stroke 단위 정밀 삭제
 *   - 지우개가 닿은 영역 내의 스트로크만 부분 삭제
 *   - 구현 복잡 (경로 교차 감지, 선 분할)
 *   - 세밀한 손글씨 수정 가능
 *
 * @property STROKE_GROUP 획 단위 삭제 (MVP)
 * @property PARTIAL 부분 삭제 (Phase 3+)
 */
@Serializable
enum class EraserMode {
    /**
     * 획(DrawingElement) 단위 지우개
     *
     * 동작:
     * - 지우개 팁이 닿은 영역 내에 있는 모든 DrawingElement를 삭제
     * - Hit Test를 통해 지우개 영역과 교차하는 DrawingElement 검출
     * - 교차하는 모든 DrawingElement를 한 번에 삭제
     *
     * 특징:
     * - 간단하고 빠른 구현
     * - 사용자가 예측 가능한 동작
     * - 손글씨 모양 완전 보존 (개별 스트로크 손상 없음)
     * - 부분 삭제 불가 (전체 삭제만 가능)
     *
     * 사용 시나리오:
     * - 전체 글씨/그림 지우개
     * - 잘못 그린 도형 삭제
     * - 손글씨 수정
     */
    @SerialName("STROKE_GROUP")
    STROKE_GROUP,

    /**
     * 개별 Stroke 단위 부분 지우개
     *
     * 동작:
     * - 지우개가 닿은 영역 내에 있는 스트로크만 삭제
     * - 경로-원형 교차 감지 (Stroke 경로 vs 지우개 팁)
     * - 교차 부분만 정밀하게 제거
     * - 스트로크를 분할할 수 있음 (예: 중간 부분만 삭제)
     *
     * 특징:
     * - 복잡한 구현 (경로 교차, 선 분할)
     * - 세밀한 수정 가능
     * - 개별 스트로크의 일부만 삭제 가능
     * - 손글씨 일부만 보존 가능
     *
     * 사용 시나리오:
     * - 글씨의 일부 부분만 수정
     * - 겹친 글씨 중 일부만 지우개
     * - 세밀한 손글씨 깎기/수정
     *
     * Phase 3+ 예정 (현재 미구현)
     */
    @SerialName("PARTIAL")
    PARTIAL
}
