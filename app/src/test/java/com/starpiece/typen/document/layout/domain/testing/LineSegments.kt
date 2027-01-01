package com.starpiece.typen.document.layout.domain.testing

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.FormulaBox
import com.starpiece.typen.document.LineSegment

/**
 * [run] 의 `[startOffset, endOffset)` 조각 — 줄바꿈기가 싣는 값(Run 의 ID · 서식 · 텍스트 참조 · 수식 원문)을 그대로 옮긴다.
 *
 * 테스트가 줄 레이아웃을 손으로 짜며 Run 에서 조각을 만들 때 쓴다. 제품의 줄바꿈기(`LineBreaker`)와 같은 규칙으로 값을 고른다 —
 * 수식 원문은 수식 Run 일 때만 실린다.
 */
fun lineSegment(
    run: Run,
    startOffset: Int,
    endOffset: Int,
    widthEMU: Long,
    formula: FormulaBox? = null
): LineSegment = LineSegment(
    runId = run.id,
    format = run.format,
    runText = run.text,
    startOffset = startOffset,
    endOffset = endOffset,
    widthEMU = Emu(widthEMU),
    formula = formula,
    formulaPiece = run.formula
)
