package com.starpiece.docunote.presentation.compose.screens.model

import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType

/**
 * insert 탭 스타일 패널 emit 의 라우팅 대상.
 *
 * - SELECTED_ELEMENT : 도형이 선택됨 → ShapeViewModel.updateSelectedStyle 위임
 *                      (ReplaceOverlay 단일 dispatch — 선택 element 의 style 교체).
 * - NEXT_DRAW        : 도형 선택 없음 → ShapeViewModel.setStyle 위임
 *                      (다음-그리기 기본 스타일 갱신 — dispatch 0).
 */
enum class ShapeStyleTarget { SELECTED_ELEMENT, NEXT_DRAW }

/** 스타일 emit 의 라우팅 대상 판정 — Compose 무의존 순수 함수. */
fun resolveShapeStyleTarget(
    selectedShapeElement: ShapeElement?
): ShapeStyleTarget =
    if (selectedShapeElement != null) ShapeStyleTarget.SELECTED_ELEMENT
    else ShapeStyleTarget.NEXT_DRAW

/** 패널 표시값 + with* builder base 로 쓸 effective style derive. */
fun resolvePanelShapeStyle(
    selectedShapeElement: ShapeElement?,
    nextDrawStyle: ShapeStyle
): ShapeStyle = selectedShapeElement?.style ?: nextDrawStyle

/** 패널 채우기 섹션 노출 조건(isClosed) 등에 쓸 effective type derive. */
fun resolvePanelShapeType(
    selectedShapeElement: ShapeElement?,
    nextDrawType: ShapeType
): ShapeType = selectedShapeElement?.shapeType ?: nextDrawType
