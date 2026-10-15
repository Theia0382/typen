package com.starpiece.docunote.domain.editor.engine

import com.starpiece.docunote.domain.document.findParagraph
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.textLength
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.model.CursorAffinity
import com.starpiece.docunote.domain.layout.model.PromotionResult

// 격상 뒤 커서 재사상 — overlay 추가의 격상과 페이지 삭제의 자식 승계가 함께 쓴다.

/**
 * [LayoutEngine.promote] 의 `splitMappings` 로 [cursor] 의 [Cursor.paragraphId] 를
 * 재매핑한다 — `splitMappings` 에 없는(= split 대상이 아니었던) [cursor] 는 그대로 반환.
 *
 * split 경계 정확 일치(`charOffset == leftLength`)는 좌측 말미와 우측 선두가 같은 문서
 * 위치이므로 **우측(격상 페이지 선두, offset 0)** 으로 수렴한다 — promote 직전 caret 이
 * 렌더되던 자식 밴드와 promote 직후 caret 위치가 시각 연속이도록 하는 규약 (표시 권위의
 * `charOffset == lastFitCharInPara` → 자식 밴드 수렴 규약과 동일 방향).
 *
 * [splitMappings] 의 값은 항상 `[좌측, 우측]` 2 원소로 가정한다 — promote 는 격상 대상
 * paragraph 부터 flow 끝까지로 추출 범위를 넓혀(`widenedFlowRange`, `endCharInPara = 0`)
 * 호출하므로 단일 paragraph 3 분할(좌/가운데/우) 분기에 도달하지 않는다. 이 가정은
 * `require` 로 강제한다.
 *
 * @param cursor 재매핑 대상 [Cursor] (promote 이전 문서 기준 [Cursor.paragraphId]).
 * @param splitMappings [PromotionResult.splitMappings] — 원 [ParagraphId] → [좌측, 우측]
 *                       재발급 id.
 * @param document 격상 완료 [Document] ([PromotionResult.document]) — 재발급 paragraph 의
 *                  길이 조회에 사용.
 * @return 재매핑된 [Cursor], 또는 매핑 대상이 아니면 [cursor] 그대로.
 * @throws IllegalArgumentException [splitMappings] 의 매핑 값이 2 원소가 아닌 경우 — 위
 *   가정 위반은 내부 불변식 오류다.
 * @throws IllegalStateException 좌측 재발급 paragraph 가 [document] 에 없는 경우 — promote 가
 *   발급한 id 는 반환 Document 에 반드시 존재하므로, 유효 문서에서는 도달 불가능한 내부
 *   불변식 방어선이다.
 */
internal fun remapCursorAfterPromotion(
    cursor: Cursor,
    splitMappings: Map<ParagraphId, List<ParagraphId>>,
    document: Document
): Cursor {
    val sides = splitMappings[cursor.paragraphId] ?: return cursor
    require(sides.size == 2) {
        "remapCursorAfterPromotion: expected [left, right] 2-element split for " +
            "${cursor.paragraphId.raw}, was ${sides.size}"
    }
    val (leftId, rightId) = sides[0] to sides[1]
    val leftLength = document.findParagraph(leftId)?.textLength()
        ?: error(
            "remapCursorAfterPromotion: split left paragraph ${leftId.raw} not found in " +
                "promoted Document"
        )
    return if (cursor.charOffset < leftLength) {
        // affinity 는 승계(명시 없음) — leftPart 는 원 격자의 접두라 wrap 경계가
        // 그대로 보존된다.
        cursor.copy(paragraphId = leftId)
    } else {
        // 우측(격상 페이지 선두, offset 0)은 항상 downstream — 그 자리는 문단 시작이라
        // upstream(앞 문단 끝) 의미가 성립하지 않는다.
        cursor.copy(
            paragraphId = rightId,
            charOffset = cursor.charOffset - leftLength,
            affinity = CursorAffinity.Downstream
        )
    }
}
