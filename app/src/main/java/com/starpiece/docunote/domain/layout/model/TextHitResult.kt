package com.starpiece.docunote.domain.layout.model

import com.starpiece.docunote.domain.document.model.ParagraphId

/**
 * 텍스트 hit test 결과 — LayoutEngine spec §11.1 의 `hitTestText` 반환 타입.
 *
 * Page-local EMU 좌표가 가리키는 텍스트 위치를 paragraph / line / segment / char-offset
 * 4 단계로 표현한다. Page-First 모델 정합으로 paragraph 단위로 직접 식별한다.
 *
 * 실 산출 책임은 LayoutEngineImpl 의 Hit Test 구현이 수행한다.
 *
 * @property paragraphId hit 한 [Paragraph] 의 식별자 (Document 안 유일 — I-D7, TextFlow 안 유일 — I-TF3)
 * @property paragraphIndex hit 한 paragraph 가 PermanentPage.flow.paragraphs 안 0-based index
 * @property lineIndex hit 한 line 의 0-based index (해당 paragraph 의 [com.starpiece.docunote.domain.layout.model.ParagraphLineLayout.lines] 안)
 * @property segmentIndex hit 한 [com.starpiece.docunote.domain.layout.model.LineSegment] 의 0-based index (해당 line 의 segments 안)
 * @property charOffset hit 위치의 paragraph-안 char offset (0-based, [com.starpiece.docunote.domain.layout.model.LineInfo.endCharOffset] 정합)
 * @property affinity [charOffset] 의 시각 축 — wrap 경계 여백을 hit 했을 때만 [CursorAffinity.Upstream].
 *   기본값 [CursorAffinity.Downstream] (production 산출은 항상 명시한다).
 *
 * @see com.starpiece.docunote.domain.layout.LayoutEngine.hitTestText
 */
data class TextHitResult(
    val paragraphId: ParagraphId,
    val paragraphIndex: Int,
    val lineIndex: Int,
    val segmentIndex: Int,
    val charOffset: Int,
    val affinity: CursorAffinity = CursorAffinity.Downstream
)
