package com.starpiece.docunote.domain.layout.model

/**
 * 경계 offset 이 시각적으로 어느 줄에 그려지는가를 가리키는 1비트 축.
 *
 * 비말단 시각 라인의 `endCharOffset` 은 그 줄의 끝과 다음 줄의 시작이 같은 문자 offset을
 * 공유한다 — [ParagraphLineLayout.findLineIndexForOffset] 은 이 offset 을 항상 다음 줄로
 * 사상하는 (Downstream) 한 가지 값만 낸다. [Upstream] 은 그 offset 을 **앞 줄의 끝**에
 * 그리도록 요청하는 힌트다.
 *
 * 정의역은 한 페이지 안의 wrap 경계에 그치지 않는다 — 페이지 fit 경계(부모 PermanentPage ↔
 * 첫 자식 EphemeralPage, 자식 ↔ 다음 자식 이음매)의 offset 도 정의상 앞 페이지 마지막 가시
 * 줄의 `endCharOffset` 이라 같은 offset 클래스이며, 같은 술어 하나가 둘을 구분하지 않고
 * 답한다.
 *
 * 유효성은 이 값 자체가 보증하지 않는다 — 소비 질의([ParagraphLineLayout.resolveLineIndex],
 * [ParagraphLineLayout.upstreamLineIndexOrNull])가 그 offset 이 실제로 비말단·비공 줄의
 * `endCharOffset` 인지를 판정하고, 무효한 [Upstream] 은 [Downstream] 과 같은 결과로 접힌다.
 *
 * @see ParagraphLineLayout.resolveLineIndex
 * @see ParagraphLineLayout.affinityForLine
 * @see <a href="/Docs/Decisions/ADR-0106-wrap경계커서affinity축도입과소비시점정규화">ADR-0106</a> —
 *   축 도입과 소비 시점 정규화의 정본.
 * @see <a href="/Docs/Decisions/ADR-0107-affinity정의역의페이지fit경계포함">ADR-0107</a> —
 *   정의역에 페이지 fit 경계를 포함한 근거.
 */
enum class CursorAffinity { Upstream, Downstream }
