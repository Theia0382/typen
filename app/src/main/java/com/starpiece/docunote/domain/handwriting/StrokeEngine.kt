package com.starpiece.docunote.domain.handwriting

import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.Stroke

/**
 * 손글씨 스트로크 엔진 인터페이스 (MVP Phase 2)
 *
 * MVP Phase 2 기능:
 * - 벡터 기반 스트로크 생성
 * - 필압 감지 및 처리
 * - 3가지 펜 타입 (PEN, PRESSURE_PEN, HIGHLIGHTER)
 * - EMU 좌표계 기반 저장
 *
 * Phase 3+ 추가:
 * - 스트로크 선택/이동/삭제
 * - Path 간소화 (Douglas-Peucker)
 * - Undo/Redo (Command 패턴)
 *
 * 사용 예:
 * ```kotlin
 * // 터치 다운
 * engine.startStroke(x_EMU, y_EMU, pressure, targetParagraph)
 *
 * // 터치 무브
 * engine.continueStroke(x_EMU, y_EMU, pressure)
 *
 * // 터치 업
 * val finishedStroke = engine.endStroke()
 * ```
 */
interface StrokeEngine {
    /**
     * 새 스트로크 시작
     *
     * 터치 다운 시 호출됩니다.
     * 좌표는 이미 문서 EMU 좌표로 변환된 상태입니다.
     *
     * @param x 문서 EMU 좌표 X
     * @param y 문서 EMU 좌표 Y
     * @param pressure 필압 값 (0.0 ~ 1.0)
     * @param targetParagraph 스트로크가 속할 Paragraph
     * @throws IllegalStateException 이미 그리는 중인 스트로크가 있는 경우
     */
    fun startStroke(x: Int, y: Int, pressure: Float, targetParagraph: Paragraph)

    /**
     * 스트로크에 포인트 추가
     *
     * 터치 무브 시 호출됩니다.
     * 좌표는 이미 문서 EMU 좌표로 변환된 상태입니다.
     *
     * @param x 문서 EMU 좌표 X
     * @param y 문서 EMU 좌표 Y
     * @param pressure 필압 값 (0.0 ~ 1.0)
     * @throws IllegalStateException 진행 중인 스트로크가 없는 경우
     */
    fun continueStroke(x: Int, y: Int, pressure: Float)

    /**
     * 스트로크 완료
     *
     * 터치 업 시 호출됩니다.
     * 완성된 Stroke를 반환하고, Document에 추가합니다.
     *
     * @return 완성된 Stroke 객체
     * @throws IllegalStateException 진행 중인 스트로크가 없는 경우
     */
    fun endStroke(): Stroke

    /**
     * 스트로크 취소
     *
     * 터치 캔슬 시 호출됩니다.
     * 현재 그리는 중인 스트로크를 파기합니다.
     */
    fun cancelStroke()

    /**
     * 현재 그리는 중인 스트로크 조회
     *
     * 실시간 렌더링을 위해 사용됩니다.
     *
     * @return 현재 Stroke 또는 null
     */
    fun getCurrentStroke(): Stroke?

    /**
     * 현재 펜 설정 조회
     *
     * @return 현재 PenConfig
     */
    fun getPenConfig(): PenConfig

    /**
     * 펜 설정 변경
     *
     * @param config 새 PenConfig
     * @throws IllegalArgumentException config가 유효하지 않은 경우
     */
    fun setPenConfig(config: PenConfig)
}
