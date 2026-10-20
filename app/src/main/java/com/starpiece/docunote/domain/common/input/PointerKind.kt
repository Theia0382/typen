package com.starpiece.docunote.domain.common.input

/**
 * 포인터 종류 (Platform-independent).
 *
 * 통합 제스처 엔진(`presentation/gesture/`)이 androidx `PointerType` 에 직접 의존하지 않도록
 * 도메인-중립 어휘를 제공한다. 어댑터(`EditorInputLayer`)가 첫 down 의 Compose `PointerType` 과 버튼 상태로
 * `PointerKind` 를 해상해 엔진에 주입한다(측면 버튼을 누른 스타일러스만 1:1 이 아니다 — [Eraser]).
 *
 * 각 종류의 의미:
 * - [Touch]: 손가락 입력. element 조작(선택 / 이동 / 리사이즈 / 회전) 발동 대상.
 * - [Stylus]: 스타일러스 펜. 진입 판정이 손글씨로 보낸다(element 위에서도 손글씨 우선 — 도형 도구 무장이면 도형, 이미지
 *   배치 모드면 배치).
 * - [Eraser]: 지우개 입력 — 스타일러스 지우개 끝, 또는 접촉 시작에 측면 버튼을 누른 스타일러스. 현재 펜 설정 ·
 *   입력 모드와 무관하게 지우개로 지운다(도형 도구가 무장돼 있어도 지우고, 크기 · 필압 반영은 지우개 도구 설정).
 *   이미지 배치 모드에서만 다른 포인터처럼 배치한다.
 * - [Mouse]: 마우스. 현재 제스처 매트릭스에서 미구현(방어적으로 무시).
 * - [Unknown]: 위 어디에도 속하지 않는 입력.
 */
enum class PointerKind {
    Touch,
    Stylus,
    Eraser,
    Mouse,
    Unknown
}
