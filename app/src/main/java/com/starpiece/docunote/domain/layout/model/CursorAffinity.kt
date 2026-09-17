package com.starpiece.docunote.domain.layout.model

/**
 * wrap 경계 offset 이 시각적으로 어느 줄에 그려지는가를 가리키는 1비트 축.
 *
 * 비말단 시각 라인의 `endCharOffset` 은 그 줄의 끝과 다음 줄의 시작이 같은 문자 offset을
 * 공유한다 — [ParagraphLineLayout.findLineIndexForOffset] 은 이 offset 을 항상 다음 줄로
 * 사상하는 (Downstream) 한 가지 값만 낸다. [Upstream] 은 그 offset 을 **앞 줄의 끝**에
 * 그리도록 요청하는 힌트다.
 *
 * 유효성은 이 값 자체가 보증하지 않는다 — 소비 질의([ParagraphLineLayout.resolveLineIndex],
 * [ParagraphLineLayout.upstreamLineIndexOrNull])가 그 offset 이 실제로 비말단·비공 줄의
 * `endCharOffset` 인지를 판정하고, 무효한 [Upstream] 은 [Downstream] 과 같은 결과로 접힌다.
 *
 * @see ParagraphLineLayout.resolveLineIndex
 * @see ParagraphLineLayout.affinityForLine
 * @see <a href="/Docs/Decisions/ADR-0106-wrap경계커서affinity축도입과소비시점정규화">ADR-0106</a>
 */
enum class CursorAffinity { Upstream, Downstream }
