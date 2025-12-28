package com.starpiece.docunote.presentation.compose.selection

/**
 * 기존 코드 호환성을 위한 typealias.
 *
 * 실제 정의는 domain/gesture/HandleType.kt에 있습니다.
 * Clean Architecture 원칙에 따라 domain 레이어에서 정의되었으며,
 * presentation 레이어에서는 이 typealias를 통해 기존 import를 유지합니다.
 *
 * ## 사용처
 * - SelectionHandleCalculator: 핸들 위치 계산
 * - UnifiedGestureLayer: 핸들 터치 감지 및 드래그 처리
 * - ParagraphViewModel: 핸들별 선택 영역 업데이트
 *
 * @see com.starpiece.docunote.domain.gesture.HandleType
 */
typealias HandleType = com.starpiece.docunote.domain.gesture.HandleType
