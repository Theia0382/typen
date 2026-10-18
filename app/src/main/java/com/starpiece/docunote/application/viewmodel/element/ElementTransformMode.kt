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
 * - CROPPING → CROPPING: crop 세션 안 조작 — crop 마크 drag([ElementTransformController.crop]) · crop rect 회전
 *   ([ElementTransformController.rotate] 의 자르기 모드) · crop rect 이동([ElementTransformController.translateCrop])
 *   은 mode 를 바꾸지 않는다(release · mid-drag 취소도 세션 유지)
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

    /** 선택된 Image 를 crop 편집 중 (crop 마크 drag · crop rect 회전 · crop rect 이동 + crop 미리보기). */
    CROPPING;

    /**
     * 미커밋 ephemeral 이 유통 중인지 여부 — 미커밋 ephemeral 판정 단일 술어(SSoT).
     *
     * MOVING / RESIZING / ROTATING / CROPPING 이면 true, SELECTED / IDLE 이면 false. MOVING /
     * RESIZING / ROTATING 은 drag-scoped(drag 시작 시 set, finishTransform 시 clear)인 반면,
     * CROPPING 은 session-scoped(enterCropMode 부터 commit/cancel 까지, 핸들 drag 사이 idle 구간에도
     * 유지)입니다. 세 게이트 — 핸들 재정합 게이트, ephemeral 렌더 게이트, 키보드 단축키 차단 게이트 —
     * 가 본 술어를 read-only 로 공통 소비하며, 그 외에 [ElementTransformController.finishTransform]
     * 이 본 술어로 커밋 dispatch 여부를 분기합니다(mutating 소비자). 따라서 CROPPING 포함은
     * finishTransform 의 CROPPING defer 가드를 전제로 합니다 — 세션 안 끌기의 release 가 여기서 커밋되지
     * 않고 [ElementTransformController.commitCrop] 이 세션 종료 시 단독 커밋하도록. 「어떤 mode 가
     * 미커밋 ephemeral 을 유통하는가」 의 지식이 본 enum 한 곳에만 존재하도록 보장합니다.
     */
    val isTransforming: Boolean
        get() = this == MOVING || this == RESIZING || this == ROTATING || this == CROPPING

    /**
     * Image crop 모드인지 여부 — crop 미리보기(두 단계 dim + 이미지 원본 전체 + crop rect) 렌더 분기
     * 전용 술어. [isTransforming] 이 참인 mode 중 CROPPING 만 committed 렌더 대신 crop 프리뷰
     * 경로를 소유하므로, 프리뷰 vs 일반 ephemeral 렌더를 가르는 지점에서만 소비합니다.
     */
    val isCropping: Boolean
        get() = this == CROPPING
}
