package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import com.starpiece.docunote.application.formula.FormulaPanelAnchor
import com.starpiece.docunote.application.formula.FormulaPanelCloseReason
import com.starpiece.docunote.application.formula.FormulaPanelState
import com.starpiece.docunote.domain.document.body.BodyLookup
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.layout.TextGeometryQuery
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.presentation.compose.components.ModalCardDismissReason
import com.starpiece.docunote.presentation.compose.components.ModalCardPlacement
import com.starpiece.docunote.presentation.compose.components.ModalCardWindow
import com.starpiece.docunote.presentation.compose.screens.model.PageAnchoredPoint
import com.starpiece.docunote.presentation.compose.screens.model.PageAnchoredRect
import com.starpiece.docunote.presentation.compose.screens.model.textContextMenuAnchors
import com.starpiece.docunote.presentation.formula.panel.FormulaPanelCard
import com.starpiece.docunote.presentation.layout.ViewportPivot
import com.starpiece.docunote.presentation.rendering.InputCoordinateResolver
import kotlin.math.roundToInt

/**
 * 수식 편집 패널의 창 — 편집 위치에 붙은 카드 하나를 모달 창([ModalCardWindow])으로 띄운다(ADR-0289).
 *
 * 앵커는 편집 위치 줄이다 — 새 수식은 열 때 커서의 caret 사각형, 재편집은 그 수식 글자의 사각형. 그 사각형의 위 · 아래 앵커
 * 점은 텍스트 메뉴와 같은 산식([textContextMenuAnchors])으로 내고, viewport 기준 px 로 바꾸는 것도 텍스트 메뉴와 같은
 * [InputCoordinateResolver.pageLocalEmuToScreenPx] 다. 앵커는 [FormulaPanelState.anchor] 가 바뀔 때(열 때)만 계산한다 —
 * 패널이 열린 동안 반영으로 문서가 다시 흘러도 카드는 움직이지 않는다(키보드 가림 회피 이동은 창 골격이 한다). 이 host 는
 * viewport 바깥 Box 안에 놓인다 — 창 골격이 호출 자리(그 Box)의 화면 좌표에 앵커를 더해 카드를 붙인다.
 *
 * 닫기 수단(닫기 버튼 · Enter · IME 완료 · 바깥 tap · back · Esc · 일시정지)은 모두 닫기이고 입력은 문서에 남는다 — 일시정지만 닫힌
 * 까닭을 [FormulaPanelCloseReason.PAUSE] 로 싣는다.
 */
@Composable
internal fun FormulaPanelHost(
    binding: FormulaPanelBinding,
    state: FormulaPanelState,
    document: Document,
    layoutEngine: TextGeometryQuery,
    dpi: Float,
    inputCoordinateResolver: InputCoordinateResolver,
    transformState: () -> TransformState,
    viewportSize: () -> IntSize,
    bodies: BodyLookup,
) {
    val anchorRect = remember(state.anchor) {
        formulaPanelAnchorRect(
            rects = formulaPanelAnchorRects(state.anchor, document, layoutEngine),
            toViewportPx = { rect ->
                inputCoordinateResolver.pageLocalEmuToScreenPx(
                    document = document,
                    pageId = rect.pageId,
                    anchor = rect.point,
                    dpi = dpi,
                    transformStateProvider = transformState,
                    transformOriginScreenXProvider = { ViewportPivot.center(viewportSize()).x },
                    transformOriginScreenYProvider = { ViewportPivot.center(viewportSize()).y },
                )
            },
        )
    } ?: return
    ModalCardWindow(
        onDismissRequest = { reason ->
            binding.onClose(if (reason == ModalCardDismissReason.PAUSE) FormulaPanelCloseReason.PAUSE else FormulaPanelCloseReason.DISMISS)
        },
        onFocusClaimChanged = binding.onFocusClaimChanged,
        placement = ModalCardPlacement.EditAnchored(anchorRect),
        logTag = "FormulaPanel",
        testTagPrefix = "formulaPanel",
        cardContentPadding = PaddingValues(),
    ) {
        FormulaPanelCard(
            state = state,
            formulaRenderer = binding.formulaRenderer,
            bodies = bodies,
            onSourceChanged = binding.onSourceChanged,
            onDisplayChanged = binding.onDisplayChanged,
            onDismiss = { binding.onClose(FormulaPanelCloseReason.DISMISS) },
        )
    }
}

/**
 * 패널 앵커의 page 귀속 사각형 — 새 수식은 커서의 caret 사각형, 재편집은 그 수식 글자(`[k, k + 1)`)의 선택 사각형(문서 순서).
 * 해상하지 못하면 빈 목록.
 */
internal fun formulaPanelAnchorRects(anchor: FormulaPanelAnchor, document: Document, layoutEngine: TextGeometryQuery): List<PageAnchoredRect> =
    when (anchor) {
        is FormulaPanelAnchor.Caret -> {
            val cursor = anchor.cursor
            layoutEngine.resolveCaretPosition(document, cursor.paragraphId, cursor.charOffset, cursor.affinity)
                ?.let { listOf(PageAnchoredRect(it.pageId, it.rect)) }
                .orEmpty()
        }
        is FormulaPanelAnchor.Formula -> {
            val target = anchor.target
            layoutEngine.resolveSelectionBounds(document, target.paragraphId, target.charOffset, target.paragraphId, target.charOffset + 1)
                .flatMap { fragment -> fragment.rects.map { PageAnchoredRect(fragment.pageId, it) } }
        }
    }

/**
 * 앵커 사각형(viewport 기준 px) — 텍스트 메뉴와 같은 위 · 아래 앵커 점([textContextMenuAnchors])을 [toViewportPx] 로 바꿔, 위
 * 점의 x 를 왼쪽 변으로 두고 위 · 아래 점의 y 를 위 · 아랫변으로 둔다. 사각형이 없거나 바꾸지 못하면 null.
 */
internal fun formulaPanelAnchorRect(
    rects: List<PageAnchoredRect>,
    toViewportPx: (PageAnchoredPoint) -> Offset?,
): IntRect? {
    val (top, bottom) = textContextMenuAnchors(rects, 0L) ?: return null
    val topPx = toViewportPx(top) ?: return null
    val bottomPx = toViewportPx(bottom) ?: return null
    val left = topPx.x.roundToInt()
    return IntRect(left = left, top = topPx.y.roundToInt(), right = left + 1, bottom = bottomPx.y.roundToInt())
}
