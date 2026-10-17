package com.starpiece.docunote.application.viewmodel.element

/**
 * 자르기 모드에서 회전 핸들을 끄는 동안의 핸들 표시 입력.
 *
 * 끄는 동안 crop rect 는 줄었다 커지지만, 회전 핸들은 손가락 반지름에 남아야 한다 — 그래서 핸들 자리는 지금 crop rect
 * 가 아니라 grab 시점 crop rect 의 반높이와 grab 이후 적용한 각도로 정한다
 * ([com.starpiece.docunote.domain.layout.model.HandlePosition.rotationHandleWhileDragging]). 끄지 않을 때는 null 이고,
 * 회전 핸들은 crop rect 상단 중앙 위 정지 자리다.
 *
 * @property grabHalfHeightEmu grab 시점 crop rect 높이의 절반 (EMU).
 * @property deltaDegrees grab 이후 적용한 회전 각도(도, 스냅 뒤 값, 시계 방향 양수).
 */
data class CropRotationDrag(val grabHalfHeightEmu: Long, val deltaDegrees: Double)
