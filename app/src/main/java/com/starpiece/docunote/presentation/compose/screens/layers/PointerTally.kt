package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType

// 편집 캔버스 입력 어댑터의 다중 포인터 셈법 — 한 프레임의 포인터 이벤트를 "눌린 Touch 포인터 수" 와 "추적 포인터" 로 읽는다.
//
// - 두 손가락 판정(viewport 승격 · 그리기 경로의 양보)은 눌린 **Touch** 포인터 수로만 한다. 스타일러스 획 중 손바닥 하나는
//   세지 않고, 손가락 조작 중 닿은 스타일러스도 세지 않는다.
// - 위치 · 필압 · 손 뗌을 읽는 포인터는 이 gesture 의 첫 down 포인터(추적 포인터)다 — 다른 포인터가 changes 앞에 와도 섞이지 않는다.
// - 포인터가 남아 있는지는 "눌린 Touch 포인터 수 + 추적 포인터가 비-Touch 로 눌려 있으면 1" 이다. 배치 모드의 스타일러스 ·
//   마우스 끌기처럼 추적 포인터가 Touch 가 아닌 gesture 도 그 포인터가 눌려 있는 동안은 끝나지 않는다.
//
// 다중 포인터를 읽는 판정 지점(펌프 프레임 분류 · 그리기 경로 진행 중 판정 · 첫 프레임 동시 두 손가락 · viewport 변형 소비 ·
// 조기 종결 뒤 잔여 펌프를 열지의 판정)은 이 파일의 함수만 부른다.

/** 눌린 Touch 포인터 수. */
internal fun PointerEvent.pressedTouchCount(): Int =
    changes.count { it.pressed && it.type == PointerType.Touch }

/** [trackedId] 포인터의 change. 이 프레임에 없으면 첫 change. */
internal fun PointerEvent.trackedChange(trackedId: PointerId): PointerInputChange =
    changes.firstOrNull { it.id == trackedId } ?: changes.first()

/**
 * 남은 포인터 수 — 눌린 Touch 포인터 수에, [trackedId] 포인터가 Touch 가 아닌 종류로 눌려 있으면 1 을 더한다.
 * 0 이면 이 gesture 의 손이 모두 떨어졌다.
 */
internal fun PointerEvent.remainingPointerCount(trackedId: PointerId): Int {
    val tracked = changes.firstOrNull { it.id == trackedId }
    val trackedNonTouchPressed = tracked != null && tracked.pressed && tracked.type != PointerType.Touch
    return pressedTouchCount() + if (trackedNonTouchPressed) 1 else 0
}

/**
 * Touch change 만 담은 이벤트 — 두 손가락 배율 · 이동 · 중심을 Touch 포인터로만 내기 위해 Compose 의 산식
 * (`calculateZoom` · `calculatePan` · `calculateCentroid`)에 넘긴다.
 */
internal fun PointerEvent.touchPointersOnly(): PointerEvent =
    PointerEvent(changes.filter { it.type == PointerType.Touch })
