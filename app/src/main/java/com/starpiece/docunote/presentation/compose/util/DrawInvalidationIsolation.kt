package com.starpiece.docunote.presentation.compose.util

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/**
 * draw 무효화 전파를 절단하는 compositing layer 를 부여한다 — 이 layer 를 보유한 노드의 draw-only
 * 재기록은 layer 안에서 정지해 조상 layer 로 전파되지 않고, 역으로 형제 노드(오버레이 Layer /
 * caret)의 draw 무효화가 공유 transform layer 를 재기록시킬 때도 이 노드는 그 재기록에 동반되지
 * 않는다. 현 소비처는 EditorCanvas 의 main 렌더 Canvas 와 페이지 chrome 레이어(그림자 · 테두리) 둘이다.
 *
 * # 계약 — compositing 전용, 기하 identity
 *
 * 이 layer 는 draw 무효화 전파 절단 **전용**이다(compositing 전용, 기하 identity). **어떤 속성도
 * 넣지 말 것** — `scaleX`/`scaleY`/`translationX`/`translationY`/`transformOrigin` 등 정변환
 * 인자를 하나라도 넣으면 renderer Spec §8.6.2 INV-B(정변환 산출 권위 단일점)를 위반한다. 무인자
 * 파라미터 overload(전 필드 identity 기본값)만 쓴다 — 값 동치 가드(`EditorCanvasDrawIsolationGuardTest`,
 * `getModifierInfo().contains(Modifier.graphicsLayer())`, 페이지 chrome 레이어는 `EditorCanvasPageChromeWiringTest`)가 두 소비처의 전 인자
 * identity 를 상시 봉인하고, caret 노드에 격리 원소가 부여되지 않음은 타입 판별 가드
 * (`CursorLayerIsolationAbsenceGuardTest`,
 * `getModifierInfo().none { it.modifier.javaClass.simpleName.endsWith("GraphicsLayerElement") }`
 * — 파라미터 overload·block overload 를 모두 덮는 접미사 family 판별)가 봉인한다.
 *
 * # INV-F(converter 금지선) / ADR-0011 비저촉
 *
 * 이 layer 는 좌표 변환을 수행하지 않으므로 renderer Spec §8.6.2 INV-F(좌표 변환 전담 신규
 * layer/클래스 금지선)·ADR-0011(가역 Viewport 변환 계약)의 규제 대상이 아니다 — 근거는 renderer
 * Spec §6.1.1.
 *
 * # offscreen 버퍼 경고
 *
 * `alpha < 1` 은 [androidx.compose.ui.graphics.CompositingStrategy.Auto] 경로에서 layer bounds
 * 규모(소비처의 배치 크기 — main 렌더 Canvas 는 노드 예산 절사 content 크기)의 offscreen 버퍼를 요청해 GL
 * 최대 텍스처 초과 실패로 이어질 수 있다. 소비처는 alpha 를 항상 1(고정)로 유지해야 이 경로를
 * 피한다.
 */
fun Modifier.drawInvalidationIsolation(): Modifier = this.graphicsLayer()
