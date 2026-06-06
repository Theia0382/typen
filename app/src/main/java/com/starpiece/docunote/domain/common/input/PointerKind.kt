package com.starpiece.docunote.domain.common.input

/**
 * 포인터 종류 (Platform-independent).
 *
 * 통합 제스처 엔진(`presentation/gesture/`)이 androidx `PointerType` 에 직접 의존하지 않도록
 * 도메인-중립 어휘를 제공한다. 어댑터(`EditorInputLayer`)가 Compose `PointerType` 을
 * `PointerKind` 로 1:1 변환해 엔진에 주입한다.
 *
 * 도메인 입력 어휘(`KeyCode` / `KeyInput`)와 동일하게 `domain/common/input/` 에 합류한다.
 *
 * 각 종류의 의미:
 * - [Touch]: 손가락 입력. element 조작(선택 / 이동 / 리사이즈 / 회전) 발동 대상.
 * - [Stylus]: 스타일러스 펜. 손글씨로 선차단된다(element 위에서도 손글씨 우선).
 * - [Eraser]: 스타일러스 지우개 끝. 지우개 스트로크로 처리된다.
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
