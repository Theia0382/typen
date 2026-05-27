package com.starpiece.docunote.domain.handwriting

import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.StrokePoint

/**
 * 손글씨 스트로크 엔진 인터페이스 — Page-First Domain Model v2 정합 (DOCUNOTE-158 Stage 2).
 *
 * # 책임
 *
 * 사용자 펜 입력 (touch down → move → up) 을 누적하여 immutable [StrokeElement]
 * (PageElement sealed 자식 1/3) 를 산출합니다. 본 엔진은 *builder 역할만* 수행하며 —
 * Document mutation (Page.overlays 에 추가) 은 호출자 (HandwritingViewModel) 가
 * [com.starpiece.docunote.domain.editor.EditorCommand.AddOverlay] 로 dispatch 합니다.
 *
 * # v1 → v2 마이그레이션 (DOCUNOTE-158 Stage 2 — Tier B-1)
 *
 * v1 에서 본 엔진은 `targetParagraph: Paragraph` 인자를 받아 `Paragraph.addElement` 를
 * 직접 호출하는 mutation 책임을 가졌으나, v2 의 Page-First Domain Model 에서는 손글씨
 * 가 [Page.overlays] (Paragraph 가 아닌 Page) 에 보유되며 모든 Document mutation 은
 * [com.starpiece.docunote.domain.editor.EditorEngine] 의 4-step atomic transaction 으로
 * 통합되었습니다. 따라서 본 엔진은 mutation 책임을 폐기하고, *builder 책임만* 보유합니다:
 *
 * - [startStroke] / [continueStroke] / [endStroke] / [cancelStroke] / [getCurrentStroke] —
 *   모두 internal mutable state 의 stroke point 누적 흐름이며, [endStroke] 는 누적된
 *   point list 로부터 immutable [StrokeElement] 를 산출하여 반환합니다.
 * - 호출자는 반환된 [StrokeElement] 를
 *   [com.starpiece.docunote.domain.editor.EditorCommand.AddOverlay] 로 dispatch 하여
 *   [com.starpiece.docunote.domain.document.model.Page.overlays] 에 추가합니다 (격상
 *   atomic transaction 트리거 가능 — EphemeralPage → PermanentPage).
 *
 * # 사용 예
 *
 * ```kotlin
 * // 터치 다운
 * engine.startStroke(xEmu, yEmu, pressure)  // xEmu / yEmu: Long
 *
 * // 터치 무브
 * engine.continueStroke(xEmu, yEmu, pressure)
 *
 * // 터치 업
 * val finishedElement: StrokeElement = engine.endStroke(targetPageId)
 * editorViewModel.dispatch(EditorCommand.AddOverlay(targetPageId, finishedElement))
 * ```
 *
 * @see StrokeElement
 * @see com.starpiece.docunote.domain.editor.EditorCommand.AddOverlay
 */
interface StrokeEngine {
    /**
     * 새 스트로크 시작 (터치 다운).
     *
     * 좌표는 이미 page-local EMU 좌표로 변환된 상태입니다 (호출자가
     * [com.starpiece.docunote.domain.layout.PositionCalculator] 로 사전 변환).
     *
     * @param x page-local EMU 좌표 X (Long, dnote-format-spec v2.4 §6.6.2 정합).
     * @param y page-local EMU 좌표 Y (Long).
     * @param pressure 필압 값 (0.0 ~ 1.0).
     * @throws IllegalStateException 이미 그리는 중인 스트로크가 있는 경우.
     */
    fun startStroke(x: Long, y: Long, pressure: Float)

    /**
     * 스트로크에 포인트 추가 (터치 무브).
     *
     * @param x page-local EMU 좌표 X (Long, dnote-format-spec v2.4 §6.6.2 정합).
     * @param y page-local EMU 좌표 Y (Long).
     * @param pressure 필압 값 (0.0 ~ 1.0).
     * @throws IllegalStateException 진행 중인 스트로크가 없는 경우.
     */
    fun continueStroke(x: Long, y: Long, pressure: Float)

    /**
     * 스트로크 완료 (터치 업) — immutable [StrokeElement] 산출.
     *
     * 누적된 point list 로부터 최종 [StrokeElement] 인스턴스를 산출합니다. 호출자는
     * 반환된 element 를 [com.starpiece.docunote.domain.editor.EditorCommand.AddOverlay]
     * 로 dispatch 하여 Document mutation 을 트리거합니다.
     *
     * # bounds 산출
     *
     * 누적된 [StrokePoint] 의 (x, y) 의 min/max 로부터 [com.starpiece.docunote.domain.layout.model.RectEMU]
     * 가 산출됩니다 (I-PE1 invariant: width > 0 && height > 0 보장 — 단일 점 stroke 는
     * 1 EMU 의 padding 이 자동 적용됨). 이 bounds 는 page-local 절대 EMU 좌표로 표현되며
     * Page 좌상단을 (0, 0) 기준으로 합니다.
     *
     * @return 완성된 immutable [StrokeElement] 인스턴스.
     * @throws IllegalStateException 진행 중인 스트로크가 없거나 point 가 2개 미만인 경우.
     */
    fun endStroke(): StrokeElement

    /**
     * 스트로크 취소 (터치 캔슬) — 현재 그리는 중인 스트로크를 파기합니다.
     */
    fun cancelStroke()

    /**
     * 현재 그리는 중인 스트로크 조회 — 실시간 렌더링 (live preview) 용.
     *
     * @return 진행 중인 stroke 의 누적 point list 로부터 산출된 intermediate
     *         [StrokeElement] 인스턴스. 진행 중 stroke 가 없으면 null.
     */
    fun getCurrentStroke(): StrokeElement?

    /**
     * 현재 펜 설정 조회.
     */
    fun getPenConfig(): PenConfig

    /**
     * 펜 설정 변경.
     *
     * @param config 새 [PenConfig].
     * @throws IllegalArgumentException config 가 유효하지 않은 경우.
     */
    fun setPenConfig(config: PenConfig)
}
