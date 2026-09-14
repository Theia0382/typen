package com.starpiece.docunote.domain.layout

/**
 * Compose graphicsLayer 인자 묶음 — content px → screen px 정변환의 layer 표현.
 *
 * [TransformState.graphicsLayerSpec] 이 유일 산출 권위다 — graphicsLayer scale / translation /
 * transformOrigin 합성에 필요한 모든 스칼라를 단일 객체로 묶어, 소비처가 각자 산식을 재유도하지
 * 않고 동일 객체 참조만 읽도록 강제한다 (정변환 단일 권위).
 *
 * 점변환 [TransformState.contentToScreen] (center-pivot) 과 동일 변환을 layer 형태로 인코딩한다:
 * - `scaleX/Y = scale`
 * - `translationX/Y = translation*`
 * - `transformOrigin = TransformOrigin(originFractionX, originFractionY)`
 *
 * Domain Layer pure — Compose `TransformOrigin` / `Offset` 을 반환하지 않고 Float 스칼라만 보유한다.
 * Compose 타입 wrapping 은 presentation 호출부 (EditorCanvas) 에 잔류한다 (DIP).
 *
 * @property scale graphicsLayer scaleX / scaleY (= [TransformState.scale]).
 * @property translationX graphicsLayer translationX = `(-offsetX - visibleW) * scale`.
 * @property translationY graphicsLayer translationY = `(-offsetY - visibleH) * scale`.
 * @property paddedWidth padded inner layer 가로 = `min(cumulativeContentW + 2 * visibleW,
 *   maxNodeExtentPx)` — **노드 바인딩 전용 파생값**이며 content px 좌표 공간의 extent 가 아니다.
 * @property paddedHeight padded inner layer 세로 = `min(cumulativeContentH + 2 * visibleH,
 *   maxNodeExtentPx)` — 위와 동일하게 노드 바인딩 전용 파생값이다.
 * @property originScreenX center-pivot screen-px X = `viewport.width / 2`.
 * @property originScreenY center-pivot screen-px Y = `viewport.height / 2`.
 * @property originFractionX transformOrigin X fraction = `originScreenX / paddedWidth`.
 * @property originFractionY transformOrigin Y fraction = `originScreenY / paddedHeight`.
 */
data class GraphicsLayerSpec(
    val scale: Float,
    val translationX: Float,
    val translationY: Float,
    val paddedWidth: Float,
    val paddedHeight: Float,
    val originScreenX: Float,
    val originScreenY: Float,
    val originFractionX: Float,
    val originFractionY: Float
)
