package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect

/** 창 좌표 → 스냅샷 좌표. */
internal fun snapshotPointOf(windowPoint: Offset, delta: IntOffset): IntOffset = IntOffset.Zero

/** 점이 든 고를 영역. */
internal fun pickableRectAt(point: IntOffset, rects: List<IntRect>): IntRect? = null

/** 고를 영역 안 화소의 RGB. */
internal fun pickRgbAt(snapshot: DocumentColorSnapshot, point: IntOffset): Int? = null

/** 돋보기 좌상단 위치. */
internal fun placeLoupe(pointer: Offset, loupeSizePx: Float, gapPx: Float, container: Size): Offset = Offset.Zero
