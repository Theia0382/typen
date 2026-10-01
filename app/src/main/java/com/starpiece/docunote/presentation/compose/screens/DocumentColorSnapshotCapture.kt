package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.presentation.compose.toolbar.DocumentColorSnapshot
import com.starpiece.docunote.presentation.rendering.InputCoordinateResolver
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderingPipeline

/**
 * 스포이드용 효과 없는 문서 그림을 만든다.
 *
 * @return 그림과 고를 영역, 만들 수 없으면 null
 */
internal fun captureDocumentColorSnapshot(
    document: Document,
    viewportPages: List<PageViewport>,
    transformState: TransformState,
    viewportSize: IntSize,
    viewportOriginOnScreen: IntOffset,
    mediaContext: RenderMediaContext,
    renderingPipeline: RenderingPipeline,
    inputCoordinateResolver: InputCoordinateResolver,
): DocumentColorSnapshot? = null
