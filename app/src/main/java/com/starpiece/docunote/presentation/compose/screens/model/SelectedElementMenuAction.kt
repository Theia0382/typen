package com.starpiece.docunote.presentation.compose.screens.model

/**
 * 선택 element (도형 / 이미지) context menu 가 노출하는 액션 모델.
 *
 * 선택된 element 위 long-press 로 떠오르는 context menu 의 항목을 표현한다. 삭제 ([Delete]) 는
 * 도형 / 이미지 공통 항목이며, 자르기 ([Crop]) 는 이미지 전용 보조 진입 항목이다 (호출부가 이미지
 * 선택 시에만 목록에 포함). 복제 (duplicate) · 스타일 (style) 은 본 메뉴에 포함하지 않는다.
 *
 * 텍스트 selection 용 메뉴 액션과는 별개의 모델로, 양자는 서로 다른 도메인 (선택 element vs
 * 텍스트 selection) 을 다루므로 재활용하지 않는다 (SRP — 단일 책임).
 */
enum class SelectedElementMenuAction {

    /**
     * 이미지 crop 편집 진입 — CROPPING mode 로 전환 (이미지 전용 보조 진입).
     *
     * 기본 진입은 INSERT 탭 패널의 crop 토글이며, 본 항목은 long-press context menu 를 통한 보조
     * 경로다. 호출부는 이미지 선택 context menu 에만 본 항목을 포함한다 (도형에는 노출하지 않음).
     */
    Crop,

    /** 선택 element 삭제 — owner page 의 overlay 에서 제거 + 선택 해제. */
    Delete
}
