package com.starpiece.typen.viewport

import com.starpiece.typen.document.Px

/**
 * 편집 화면 변환 layer 인자 묶음 — content px → screen px 정변환의 layer 표현.
 *
 * [TransformState.graphicsLayerSpec] 이 유일 산출 권위다 — 변환 layer 의 배율 / 이동 / pivot 과
 * 그 layer 를 담는 노드의 치수 · content origin 배치에 필요한 모든 스칼라를 단일 객체로 묶어,
 * 소비처가 각자 산식을 재유도하지 않고 동일 객체 참조만 읽도록 강제한다 (정변환 단일 권위).
 *
 * 점변환 [TransformState.contentToScreen] (center-pivot) 과 동일 변환을 layer 형태로 인코딩한다:
 * - `scaleX/Y = scale`
 * - `translationX/Y = translation*`
 * - pivot = layer-local px `(originScreenX, originScreenY)` — 변환 layer 를 담는 노드가 viewport (0, 0) 에
 *   놓이므로 layer-local pivot 이 곧 viewport 중앙 화면점이다
 * - content origin 은 노드 안 `(contentOriginX, contentOriginY)` 에 놓인다
 *
 * 여백(`contentOriginX/Y`)은 viewport 를 최소 배율로 나눈 값(정수 px 로 올림)이라 **배율과 무관**하다 —
 * 노드 치수와 content origin 배치는 viewport 크기 · 문서 치수가 바뀔 때만 바뀌고, pan · pinch 는
 * 배율 · 이동만 바꾼다.
 *
 * Domain Layer pure — Compose `Offset` 등을 반환하지 않고 배율(`Float`)과 [Px] 스칼라만 보유한다.
 * Compose 타입 wrapping 은 presentation 호출부 (EditorCanvas) 에 잔류한다 (DIP).
 *
 * @property scale 변환 layer scaleX / scaleY (= [TransformState.scale]).
 * @property translationX 변환 layer translationX = `(-offsetX - contentOriginX) * scale`.
 * @property translationY 변환 layer translationY = `(-offsetY - contentOriginY) * scale`.
 * @property paddedWidth 변환 layer 를 담는 노드 가로 = `min(cumulativeContentW + 2 * contentOriginX,
 *   maxNodeExtentPx)` — **노드 바인딩 전용 파생값**이며 content px 좌표 공간의 extent 가 아니다.
 * @property paddedHeight 변환 layer 를 담는 노드 세로 = `min(cumulativeContentH + 2 * contentOriginY,
 *   maxNodeExtentPx)` — 위와 동일하게 노드 바인딩 전용 파생값이다.
 * @property contentOriginX 노드 안 content origin 배치 X = 여백 = `ceil(viewport.width / MIN_SCALE)`
 *   (정수 px 값 — 배치와 이동량이 같은 값을 쓴다).
 * @property contentOriginY 노드 안 content origin 배치 Y = 여백 = `ceil(viewport.height / MIN_SCALE)`.
 * @property originScreenX center-pivot screen-px X = `viewport.width / 2`.
 * @property originScreenY center-pivot screen-px Y = `viewport.height / 2`.
 */
data class GraphicsLayerSpec(
    val scale: Float,
    val translationX: Px,
    val translationY: Px,
    val paddedWidth: Px,
    val paddedHeight: Px,
    val contentOriginX: Px,
    val contentOriginY: Px,
    val originScreenX: Px,
    val originScreenY: Px
)
