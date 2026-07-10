package com.starpiece.docunote.application.viewmodel.element

/**
 * element(Image/Shape) 공통 조작 상태 머신.
 *
 * Shape / Image 두 모듈의 조작 상태(선택 + 이동/리사이즈/회전)를 단일 enum 으로 통일한
 * 공통 계약입니다. 생성 상태(Shape 의 DRAWING / Image 의 INSERTING)는 각 element 고유 책임
 * 이므로 본 enum 에 포함하지 않습니다 — 생성 mode 는 각 ViewModel-local StateFlow 로 분리
 * 보유합니다.
 *
 * 상태 전이:
 * - IDLE → SELECTED: [ElementTransformController.select]
 * - SELECTED → IDLE: [ElementTransformController.deselect] / [ElementTransformController.delete]
 * - SELECTED → MOVING / RESIZING / ROTATING: drag 진행 중 ([ElementTransformController.move] /
 *   [ElementTransformController.resize] / [ElementTransformController.rotate])
 * - MOVING / RESIZING / ROTATING → SELECTED: drag 완료 ([ElementTransformController.finishTransform])
 *   또는 drag 취소 ([ElementTransformController.cancelTransform])
 * - SELECTED → CROPPING: Image crop 편집 진입 ([ElementTransformController.enterCropMode])
 * - CROPPING → SELECTED: crop 커밋 ([ElementTransformController.commitCrop]) 또는 crop 취소
 *   ([ElementTransformController.cancelCrop])
 *
 * CROPPING 은 Image crop 편집 전용 상태입니다. Shape 는 CROPPING 으로 전이하지 않으므로 (crop 은
 * 이미지 전용 기능) 본 enum 을 공유하는 Shape 조작에서는 미사용 variant 입니다 — 공통 계약의
 * substitutability(LSP) 를 위반하지 않습니다.
 */
enum class ElementTransformMode {
    /** 초기 상태: element 조작 없음. */
    IDLE,

    /** element 선택됨 (핸들 + bounds 테두리 표시). */
    SELECTED,

    /** 선택된 element 이동 중 (drag). */
    MOVING,

    /** 선택된 element 크기 조절 중 (handle drag). */
    RESIZING,

    /** 선택된 element 회전 중 (rotation handle drag). */
    ROTATING,

    /** 선택된 Image 를 crop 편집 중 (crop 핸들 drag + 편집-중 프리뷰). */
    CROPPING;

    /**
     * 변환(이동/리사이즈/회전/crop) drag 가 진행 중인지 여부 — 미커밋 ephemeral 판정 단일 술어(SSoT).
     *
     * MOVING / RESIZING / ROTATING / CROPPING 이면 true, SELECTED / IDLE 이면 false. 핸들 재정합
     * 게이트, ephemeral 렌더 게이트, 키보드 단축키 차단 게이트가 본 술어를 공통 소비합니다 —
     * 「어떤 mode 가 변환 활성인가」 의 지식이 본 enum 한 곳에만 존재하도록 보장합니다. CROPPING 도
     * 미커밋 ephemeral(crop 프리뷰)을 유통하므로 세 게이트가 동일하게 활성 취급해야 합니다.
     */
    val isTransforming: Boolean
        get() = this == MOVING || this == RESIZING || this == ROTATING || this == CROPPING

    /**
     * Image crop 편집 mode 인지 여부 — 편집-중 프리뷰(full source + dim + crop rect) 렌더 분기
     * 전용 술어. [isTransforming] 이 참인 mode 중 CROPPING 만 committed 렌더 대신 crop 프리뷰
     * 경로를 소유하므로, 프리뷰 vs 일반 ephemeral 렌더를 가르는 지점에서만 소비합니다.
     */
    val isCropping: Boolean
        get() = this == CROPPING
}
