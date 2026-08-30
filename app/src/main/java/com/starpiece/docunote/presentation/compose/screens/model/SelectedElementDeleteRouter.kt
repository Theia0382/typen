package com.starpiece.docunote.presentation.compose.screens.model

import com.starpiece.docunote.application.viewmodel.element.ContextMenuRequest

/**
 * 선택 element context menu 삭제 액션의 라우팅 대상 (어느 type VM 으로 삭제를 위임할지).
 *
 * 도형 / 이미지 두 element type 은 cross-type 단일 선택 불변 (양 [ContextMenuRequest] StateFlow
 * 중 최대 1개만 non-null) 을 만족하므로, 라우팅 대상은 셋 중 하나로 결정된다.
 *
 * - [SHAPE] : 도형 context menu 가 활성 → `ShapeViewModel.deleteSelectedShape` 위임.
 * - [IMAGE] : 이미지 context menu 가 활성 → `ImageViewModel.deleteSelectedImage` 위임.
 * - [NONE] : 양쪽 모두 비활성 → 위임 없음 (no-op).
 */
enum class SelectedElementDeleteTarget { SHAPE, IMAGE, NONE }

/**
 * 두 [ContextMenuRequest] 신호 중 non-null 인 측을 식별해 삭제 라우팅 대상을 판정한다.
 *
 * Compose 에 의존하지 않는 순수 함수로, 라우팅 분기를 Composable lambda 밖으로 추출해 JVM 단위
 * 테스트가 Compose host 없이 직접 도달할 수 있게 한다 (SRP — 판정 분리, 테스트 가능성).
 *
 * cross-type 단일 선택 불변에 의해 [shapeRequest] / [imageRequest] 가 동시에 non-null 이 되는
 * 상황은 발생하지 않으나, 방어적으로 [shapeRequest] 를 우선 판정한다.
 *
 * @param shapeRequest 도형 context menu 신호 (없으면 null).
 * @param imageRequest 이미지 context menu 신호 (없으면 null).
 * @return non-null 측에 대응하는 [SelectedElementDeleteTarget]. 둘 다 null 이면 [SelectedElementDeleteTarget.NONE].
 */
fun resolveSelectedElementDeleteTarget(
    shapeRequest: ContextMenuRequest?,
    imageRequest: ContextMenuRequest?
): SelectedElementDeleteTarget = when {
    shapeRequest != null -> SelectedElementDeleteTarget.SHAPE
    imageRequest != null -> SelectedElementDeleteTarget.IMAGE
    else -> SelectedElementDeleteTarget.NONE
}
