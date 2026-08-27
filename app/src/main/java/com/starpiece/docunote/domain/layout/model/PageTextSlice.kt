package com.starpiece.docunote.domain.layout.model

import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.ParagraphId

/**
 * 한 Page 가 표시하는 텍스트의 문단별 line 슬라이스 — "페이지 표시 슬라이스" 의 유일 표현.
 *
 * 렌더 / hit-test / caret·selection 이 공유하는 단일 생산자
 * ([com.starpiece.docunote.domain.layout.LayoutEngine.computePageTextSlice]) 의 반환 타입이다.
 * 좌표는 전부 contentArea-local EMU. platform-agnostic (`android.*` 의존 0).
 *
 * @property pageId 슬라이스의 대상 Page ([com.starpiece.docunote.domain.document.model.PermanentPage] /
 *                   [com.starpiece.docunote.domain.document.model.EphemeralPage])
 * @property ownerPermanentPageId 문단 원본을 소유한 PermanentPage 의 [PageId] — [pageId] 가
 *                                 PermanentPage 면 자기 자신
 * @property entries [pageId] 에 표시되는 문단 순서대로의 슬라이스 항목. 빈 list 허용
 *                    (표시 문단 0)
 *
 * @see com.starpiece.docunote.domain.layout.LayoutEngine.computePageTextSlice
 */
data class PageTextSlice(
    val pageId: PageId,
    val ownerPermanentPageId: PageId,
    val entries: List<ParagraphSliceEntry>
)

/**
 * [PageTextSlice] 안 문단 하나의 표시 슬라이스 — line 범위 + 배치 Y + 부분 높이.
 *
 * @property paraIndex owner PermanentPage 의 `flow.paragraphs` 안 0-based 절대 index
 * @property paragraphId 이 슬라이스가 가리키는 [com.starpiece.docunote.domain.document.model.Paragraph] 의 식별자
 * @property visibleLines [ParagraphLineLayout.lines] 안 표시 line 범위 (inclusive). 빈 범위의
 *                         표현은 [IntRange.EMPTY] 하나로 고정된다 (역순 range 로 빈 범위를
 *                         표현하지 않는다 — 생산자
 *                         [com.starpiece.docunote.domain.layout.LayoutEngineImpl.buildParagraphSliceEntries]
 *                         가 보장). 두 경우에 발생한다: ⑴ 문단의 line 이 하나도 없음
 *                         (`lines.isEmpty()`) ⑵ 이 문단의 구간이 경계 스냅 후 이 line 격자에서
 *                         완전히 비게 절단됨 — 외래(다른 격자) char 경계가 이 격자의 어떤
 *                         line 도 완결하지 못하는 위치인 경우. 두 경우 모두 `partialHeight == 0`
 *                         이고 `spaceBefore`/`spaceAfter` 를 소비하지 않는다 (아래
 *                         [topYInContent] 참조). 소비자는 이 값을 정당 입력으로 처리해야 한다 —
 *                         렌더는 즉시 스킵, hit-test 는 명시적으로 건너뛰고, caret 질의는
 *                         도달 시 fail-loud, selection 은 그 displayPage 를 skip 한다
 * @property topYInContent [visibleLines] 의 첫 line 상단 Y (EMU, contentArea.top 기준, 이 문단의
 *                          `spaceBefore` 가산 후). 단, `visibleLines == `[IntRange.EMPTY]` 인
 *                          entry 는 `spaceBefore` 를 소비하지 않으므로 이 가산이 적용되지 않는다
 * @property partialHeight [visibleLines] 구간의 line height 합 (EMU) — `spaceBefore` /
 *                          `spaceAfter` 는 불포함
 */
data class ParagraphSliceEntry(
    val paraIndex: Int,
    val paragraphId: ParagraphId,
    val visibleLines: IntRange,
    val topYInContent: Long,
    val partialHeight: Long
)
