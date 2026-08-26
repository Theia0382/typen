package com.starpiece.docunote.domain.layout.fixtures

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.PermanentPage

/**
 * 자식 [EphemeralPage] chain 의 **cover 연속성** 공통 단언 — 도메인 단위 테스트와 Editor 통합
 * 테스트가 같은 검사 산식을 공유하기 위한 test fixture.
 *
 * # 검사 명제
 *
 * 1. **I-PP4 인접** — 앞 자식의 `flowRange.end` 와 뒤 자식의 `flowRange.start` 가 char-level 로
 *    정확히 맞물린다 (틈도 겹침도 없음).
 * 2. **I-PP3 종단** — 마지막 자식의 `flowRange.end` 가 parent 의 `flow.paragraphs.size` 에
 *    `charInPara = 0` 형태로 도달한다 (chain 이 결합 flow 끝까지 cover).
 *
 * # 단일 정의인 이유
 *
 * 이 산식이 두 벌로 복제되면 한쪽만 갱신됐을 때 두 가드의 판정이 갈린다 —
 * `LayoutEngineMergeAnchorChildGapGuardTest` (도메인 단위) 와
 * `EditorEngineImplRealLayoutEngineMergeIntegrationTest` (Editor 통합) 이 서로 다른 패키지에
 * 있으므로, 두 패키지가 이미 공유하는 이 fixture 패키지로 승격해 단일 정의를 유지한다.
 *
 * @param document 검사 대상 결과 [Document] (자식 [EphemeralPage] 인스턴스 lookup 용).
 * @param parent chain 을 보유한 [PermanentPage] (통상 병합 결과 combinedAnchor).
 */
internal fun assertChainCoverContinuous(document: Document, parent: PermanentPage) {
    // non-vacuity — 빈 chain 위에서 아래 단언이 공허하게 통과하지 않도록 선행 고정.
    assertThat(parent.ephemeralPageIds).isNotEmpty()

    val children = parent.ephemeralPageIds.map { id ->
        document.pages.first { it.id == id } as EphemeralPage
    }
    for (i in 1 until children.size) {
        val prevEnd = children[i - 1].flowRange
        val currStart = children[i].flowRange
        assertThat(prevEnd.endParaIndex).isEqualTo(currStart.startParaIndex)
        assertThat(prevEnd.endCharInPara).isEqualTo(currStart.startCharInPara)
    }
    val lastChild = children.last()
    assertThat(lastChild.flowRange.endParaIndex).isEqualTo(parent.flow.paragraphs.size)
    assertThat(lastChild.flowRange.endCharInPara).isEqualTo(0)
}
