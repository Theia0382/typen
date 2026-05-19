package com.starpiece.docunote.domain.layout.model

import com.starpiece.docunote.domain.document.model.ParagraphId

/**
 * 텍스트 hit test 결과 — LayoutEngine spec v0.3 §11.1 의 `hitTestText` 반환 타입.
 *
 * Page-local EMU 좌표가 가리키는 텍스트 위치를 paragraph / line / segment / char-offset
 * 4 단계로 표현한다. v1 의 `HitTestResult` 가 Document → Section → Paragraph → Run 4-tuple
 * 이었던 것과 달리, v2 는 Page-First 모델 (Section 폐기 — UDQ-5 / D6) 정합으로 paragraph
 * 단위로 직접 식별한다.
 *
 * 본 타입은 본 Iteration 2 (DOCUNOTE-152) 에서 시그니처만 노출되며, 실 산출 책임은 후속
 * 이슈 (DOCUNOTE-153 Hit Test) 가 수행한다.
 *
 * @property paragraphId hit 한 [Paragraph] 의 식별자 (TextFlow 안 유일 — I-TF3)
 * @property paragraphIndex hit 한 paragraph 가 PermanentPage.flow.paragraphs 안 0-based index
 * @property lineIndex hit 한 line 의 0-based index (해당 paragraph 의 [com.starpiece.docunote.domain.layout.model.ParagraphLineLayout.lines] 안)
 * @property segmentIndex hit 한 [com.starpiece.docunote.domain.layout.model.LineSegment] 의 0-based index (해당 line 의 segments 안)
 * @property charOffset hit 위치의 paragraph-안 char offset (0-based, [com.starpiece.docunote.domain.layout.model.LineInfo.endCharOffset] 정합)
 *
 * @see com.starpiece.docunote.domain.layout.LayoutEngine.hitTestText
 */
data class TextHitResult(
    val paragraphId: ParagraphId,
    val paragraphIndex: Int,
    val lineIndex: Int,
    val segmentIndex: Int,
    val charOffset: Int
)
