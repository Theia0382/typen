package com.starpiece.typen.domain.layout.model

import com.starpiece.typen.core.document.geometry.RectEMU
import com.starpiece.typen.core.document.model.PageId

/**
 * Caret (text cursor) 화면 위치 — LayoutEngine spec §10.1 의 `resolveCaretPosition` 결과.
 *
 * 실 산출 책임은 LayoutEngineImpl 의 cursor / Hit Test 구현이 수행한다.
 *
 * @property pageId caret 이 위치한 Page 의 식별자 (Document.pages 안 PermanentPage / EphemeralPage 모두 가능)
 * @property rect caret 의 표시 사각형 (Page-local EMU 좌표, baseline 영역 포함)
 * @property baselineOffsetEmu Page-local EMU 좌표계 baseline Y 오프셋 (`rect.top` 기준).
 *                             text rendering 의 baseline 정합 / 다국어 polyglot baseline 표시에 사용.
 *
 * @see com.starpiece.typen.domain.layout.LayoutEngine.resolveCaretPosition
 */
data class CaretPosition(
    val pageId: PageId,
    val rect: RectEMU,
    val baselineOffsetEmu: Long
)
