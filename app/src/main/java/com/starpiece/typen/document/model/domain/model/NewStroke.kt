package com.starpiece.typen.document.model.domain.model

import com.starpiece.typen.document.StrokeBody
import com.starpiece.typen.document.model.StrokeElement

/**
 * [StrokeElement.create] 의 결과 — 새 element 와 그 원본 본문. 본문은 element 의 [StrokeElement.body] 키로 본문 저장소에
 * 고정해야 한다.
 *
 * @property element 새 획 element.
 * @property body element 의 원본 점(상대 EMU).
 */
class NewStroke(val element: StrokeElement, val body: StrokeBody)
