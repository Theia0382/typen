package com.starpiece.typen.presentation.compose.screens.input

import com.starpiece.typen.domain.document.model.Document
import com.starpiece.typen.domain.layout.TransformState
import com.starpiece.typen.presentation.rendering.InputCoordinateResolver

/** 화면 변환 layer 의 pivot 이 (0, 0) 인 좌표 변환. [transformState] 를 주지 않으면 확대 · 이동이 없다. */
internal fun testMapping(
    documentProvider: () -> Document,
    resolver: InputCoordinateResolver,
    dpi: Float,
    transformState: () -> TransformState = { TransformState.IDENTITY }
): ScreenPageMapping = ScreenPageMapping(
    documentProvider = documentProvider,
    resolver = resolver,
    transformStateProvider = transformState,
    originXProvider = { 0f },
    originYProvider = { 0f },
    dpi = dpi
)

/** element 핸들 규격만 정한 hit 크기 — 텍스트 선택 핸들은 잡히지 않는다. */
internal fun testHitMetrics(
    elementHandleHitRadiusPx: Float,
    elementRotationHandleOffsetPx: Float,
    selectionHandleSizePx: Float = 0f,
    selectionHandleHitRadiusPx: Float = 0f
): HitMetricsPx = HitMetricsPx(
    elementHandleHitRadiusPx = elementHandleHitRadiusPx,
    elementRotationHandleOffsetPx = elementRotationHandleOffsetPx,
    selectionHandleSizePx = selectionHandleSizePx,
    selectionHandleHitRadiusPx = selectionHandleHitRadiusPx
)
