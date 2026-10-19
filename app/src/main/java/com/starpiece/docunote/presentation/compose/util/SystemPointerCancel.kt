package com.starpiece.docunote.presentation.compose.util

import androidx.compose.ui.input.pointer.PointerEvent

/**
 * 이 포인터 이벤트가 시스템의 터치 취소인가 — 모든 포인터가 떨어졌고, 눌려 있던 포인터의 떨어짐이
 * **이미 소비된 채** 도착했다.
 *
 * # 시스템 취소의 모양
 *
 * Compose 는 플랫폼의 터치 취소(HOME · 최근 앱 · 시스템 제스처 · 손바닥 거부 · 누른 채 입력 장치가 바뀜 등으로
 * 오는 `ACTION_CANCEL`)를 포인터 이벤트로 바꾸지 않는다. 대신 hit 경로 위 `pointerInput` 노드마다 자기가
 * 직전에 본 이벤트로 "눌려 있던 포인터 전부 `pressed = false` · 떨어짐이 이미 소비됨" 인 이벤트를 합성해
 * 세 pass 로 보낸다(Compose UI 1.7 `SuspendingPointerInputModifierNodeImpl.onCancelPointerInput`). 직전에
 * 눌려 있지 않던 hover 포인터는 소비되지 않은 채 함께 실리므로, 소비 판정은 전부가 아니라 "눌려 있던
 * 포인터 중 하나라도" 로 본다.
 *
 * 실제 손 뗌은 플랫폼 이벤트마다 새로 만들어진 변화로 오며 소비되지 않은 채 시작한다 — 앞 프레임에서 그
 * 포인터를 소비했어도 떨어짐 변화는 미소비로 도착한다.
 *
 * # 호출 규약
 *
 * - 호출자는 **자기가 이 이벤트를 소비하기 전에** 부른다.
 * - 호출 지점마다 "실제 손 뗌을 이 호출보다 먼저 소비하는 노드가 없다" 는 전제가 성립해야 한다 — 그 근거는
 *   호출 지점의 주석에 적는다. 그 전제가 깨지면(상위에 떨어짐을 소비하는 pointer input 을 더하면) 실제
 *   손 뗌이 취소로 읽혀 확정이 사라진다.
 * - 위치 · 시각 불변(합성 취소는 직전 위치 · 시각을 그대로 싣는다)은 보지 않는다 — 소비 표지 하나로
 *   가르며, 시각 해상도에 기대는 조건을 더하지 않는다.
 *
 * 이 판정식은 이 함수 하나뿐이다 — 손 뗌을 판정하는 화면 지점들(편집 캔버스 입력 계층의 엔진 분류 ·
 * 손글씨 · 지우개 · 도형 경로, 색 편집 팝업의 HSV 면, 모달 카드 창(색상 팔레트 · 수식 편집 패널 공용)의 바깥 탭, 스포이드 카드의
 * 고르기 떼기, 끌기 슬라이더의 취소 관찰 래치)은 이것만 부른다.
 *
 * @return 시스템 취소이면 true. 포인터가 하나도 없거나, 아직 눌린 포인터가 있거나, 떨어짐이 소비되지
 *   않았으면(실제 손 뗌) false.
 */
internal fun PointerEvent.isSystemPointerCancel(): Boolean =
    changes.isNotEmpty() &&
        changes.all { !it.pressed } &&
        changes.any { it.previousPressed && it.isConsumed }
