package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.findOwningPermanentPage
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.textLength

/**
 * 커서 직전 문단 지역 텍스트를 조회하는 순수 함수 — IME 버퍼↔모델 정합 술어의 입력 소스.
 *
 * # 책임
 *
 * [Cursor] 가 가리키는 문단 안에서 커서 바로 앞의 최대 [textBefore] `maxChars` 자를 반환한다.
 * 매 IME 값 변경마다(키 입력 빈도) 호출되는 조회이므로, 문단 전체를 [String] 으로 concat 한
 * 뒤 `takeLast` 하지 않고 [Run] 을 **역방향으로** 걸어 필요한 창만 조립한다 — 문단이 길어도
 * 창을 채우는 즉시 순회를 멈춘다.
 *
 * # 문단 경계를 넘지 않는 이유
 *
 * 커서가 문단 선두여서 `maxChars` 를 채우지 못하는 상황을 **그대로 노출**해야 한다 — 그 상황
 * 자체가 `EditorEngineImpl` 의 `MergeWithPreviousParagraph`(문단 병합, 앞 문단이 현재 문단에
 * 흡수됨)가 방금 실행됐음을 드러내는 신호다. IME 버퍼 정합 술어는 이 신호로 "버퍼가 알지
 * 못하는 사이 모델이 문단 경계를 넘어 바뀌었다"는 손상을 탐지한다. 따라서 본 함수는 이전
 * 문단의 텍스트를 이어 붙이지 않는다 — 문단 지역(paragraph-local) 조회다.
 *
 * # `SelectionText.extract` 와의 의미론 차이
 *
 * 선택 영역 평문 추출(`SelectionText.extract`, `Paragraph.plainText()` 를 소비 — 본 저장소
 * 기점에는 아직 신설되지 않은 이슈 선택 표면의 예정 심볼)은 여러 문단에 걸친 선택을
 * `"\n"` 으로 이어 붙여 **문서 조각**을 만드는 것이 목적이라 문단
 * 경계를 넘어야 한다. 본 함수는 반대로 **단일 문단 안의 국소 창**만 필요하다 — 목적이 다르므로
 * 경계 취급이 의도적으로 갈린다. offset 을 문단 길이로 clamp 하는 하한/상한 처리(coerce)
 * 의미론은 두 구현이 동일해야 하므로, 이 조회 또는 `SelectionText.extract` 중 하나를
 * 개정한다면 다른 쪽의 clamp 규칙과 어긋나지 않는지 함께 확인한다. 성능상 창 순회를 유지할
 * 근거(매 키 입력 호출)가 사라지면 문단 평문 헬퍼에 `takeLast(maxChars)` 를 위임하는 형태로
 * 두 구현을 하나로 모을 수 있다.
 *
 * # 소비자
 *
 * `ImeInputCoordinator` 의 `observeModel` 결선(관측 공급자)이 이 함수를 직접 호출해
 * `ImeModelObservation.textBeforeCursor` 를 채운다 — Presentation 이 도메인 순수 함수를
 * 직접 호출하는 배치이며, `EditorEngine` 표면은 변경되지 않는다.
 *
 * Android / Compose 의존 0 — 순수 domain 함수.
 */
internal object CursorPrecedingText {

    /**
     * [cursor] 가 가리키는 문단 안에서 커서 직전 최대 [maxChars] 자를 반환한다.
     *
     * # 해상
     *
     * [Document.findOwningPermanentPage] 로 [Cursor.paragraphId] 가 속한 [PermanentPage] 와
     * 그 안 문단 index 를 해상한다. 해상에 실패하면(문단이 Document 안에 없음) `null` 을
     * 반환한다 — 이 `null` 은 "빈 문자열" 로 축소되지 않는다(호출자는 이 구분으로 커서 미해상
     * 사실 자체를 판별한다).
     *
     * [Cursor.charOffset] 이 문단 길이를 넘으면 문단 길이로 clamp 한다(초과 offset 자체는
     * [Cursor] 의 invariant 가 막지 않는다 — 이 함수가 방어적으로 처리한다).
     *
     * @param document 조회 대상 [Document].
     * @param cursor 커서 위치 — [Cursor.paragraphId] 로 소유 문단을 해상하고 [Cursor.charOffset]
     *   을 창의 끝으로 삼는다.
     * @param maxChars 창 크기(0 이하이면 항상 `""`).
     * @return 커서 직전 최대 [maxChars] 자, 문단 선두면 `""`, [cursor] 의 문단이 [document] 에
     *   없으면 `null`.
     */
    fun textBefore(document: Document, cursor: Cursor, maxChars: Int): String? {
        val (page, paragraphIndex) = document.findOwningPermanentPage(cursor.paragraphId)
            ?: return null
        val paragraph = page.flow.paragraphs[paragraphIndex]
        val paragraphLength = paragraph.textLength()
        val end = cursor.charOffset.coerceIn(0, paragraphLength)
        val start = (end - maxChars).coerceIn(0, end)
        if (start >= end) return ""

        // Run 을 역방향으로 걸어 [start, end) 구간만 조립한다 — 문단 전체 concat 회피.
        val chunksNewestFirst = mutableListOf<String>()
        var runEndOffset = paragraphLength
        for (run in paragraph.runs.asReversed()) {
            val runStartOffset = runEndOffset - run.text.length
            if (runEndOffset > start) {
                val overlapStart = maxOf(runStartOffset, start)
                val overlapEnd = minOf(runEndOffset, end)
                if (overlapEnd > overlapStart) {
                    chunksNewestFirst.add(
                        run.text.substring(overlapStart - runStartOffset, overlapEnd - runStartOffset)
                    )
                }
            }
            runEndOffset = runStartOffset
            if (runStartOffset <= start) break
        }
        return chunksNewestFirst.asReversed().joinToString(separator = "")
    }
}
