package com.starpiece.docunote.application.viewmodel.element

/**
 * 자르기 모드에서 회전 핸들을 끄는 동안의 핸들 표시 입력.
 *
 * 끄는 동안 crop rect 는 돌면서 줄었다 커지지만, 회전 핸들은 손가락 반지름에 남아야 한다 — 그래서 핸들 자리는 지금
 * crop rect 상단이 아니라 grab 시점 crop rect 의 반높이로 정한다
 * ([com.starpiece.docunote.domain.layout.model.HandlePosition.rotationHandleWhileDragging] — element 로컬 점, 회전은
 * element 변환이 준다). 끄지 않을 때는 null 이고, 회전 핸들은 crop rect 상단 중앙 위 정지 자리다.
 *
 * @property grabHalfHeightEmu grab 시점 crop rect 높이의 절반 (EMU).
 */
data class CropRotationDrag(val grabHalfHeightEmu: Long)
