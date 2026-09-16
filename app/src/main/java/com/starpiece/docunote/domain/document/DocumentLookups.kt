package com.starpiece.docunote.domain.document

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.textLength

/**
 * spec §7.1 / §7.2 — Document 식별자 기반 lookup SSoT (top-level extension).
 *
 * # 책임
 *
 * 외부 컴포넌트 (Editor / ViewModel / Layout / Rendering) 가 Page / Paragraph 인스턴스를 직접
 * 보유하지 않고 PageId / ParagraphId 만 보유하도록 한다. 인스턴스 lookup 은 매 호출마다 본
 * 모듈의 extension 으로 수행한다. 이로써 격상 / 페이지 나누기 / 페이지 합치기 / TextFlow
 * 재구성 등 도메인 변경 시 인스턴스 교체에도 외부 식별자 보유는 무영향.
 *
 * # 단일 진실 공급원 (SSoT) 정합
 *
 * Document 안 식별자 → 인스턴스 변환 규약은 본 모듈에서만 정의한다. 다른 모듈에서 동일 의도의
 * private helper 를 신규 작성하지 않고 본 extension 을 호출한다.
 *
 * # invariant 정합 가정
 *
 * - **I-D3** (단일 부모): EphemeralPage 는 정확히 한 PermanentPage.ephemeralPageIds 안에서만
 *   참조됨 — [findParentPermanentPage] 의 `firstOrNull` 결과는 0 개 / 1 개 매칭만 가능.
 * - **I-TF4** (Paragraph 단일 등장): Paragraph 는 정확히 1 개 PermanentPage.flow.paragraphs
 *   안에만 등장 — [findParagraph] / [findOwningPermanentPage] 의 first match 가 유일 owner.
 *
 * 위 invariant 위반 시 [com.starpiece.docunote.domain.document.validation.DocumentValidator] 가
 * 사전 차단 — 본 모듈은 valid Document 가정 하에 동작한다.
 */

/**
 * Document 안 [pageId] 에 해당하는 [Page] 인스턴스를 조회한다.
 *
 * 외부 컴포넌트는 Page 인스턴스를 직접 보유하지 않고 [PageId] 만 보유한 후 매번 본 함수로
 * lookup 한다. 격상 / 페이지 나누기 / 페이지 합치기 시 인스턴스 교체에도 외부 [PageId] 보유는
 * 무영향.
 *
 * @param pageId 검색 대상 [PageId]
 * @return 매칭 [Page] 또는 `null` (Document 안에 없음)
 */
fun Document.findPage(pageId: PageId): Page? =
    pages.firstOrNull { it.id == pageId }

/**
 * [pageId] 의 1-based 평탄 페이지 번호 사상 산식 — [List] 수신자 형이 이 계산의 유일한
 * 소유자다. `EphemeralPage` 포함 순서상 위치 + 1이며, 없으면 `null`(엄격 — clamp·직전값
 * 대체 없음).
 *
 * `internal` 인 이유: 산식 자체는 이 파일 밖에서 재구현되어서는 안 되지만(DRY), 공개
 * 진입점은 [Document.pageNumberOf] 하나로 좁힌다. 같은 Gradle 모듈(`app`) 안의
 * `computeCurrentPageIndex`(presentation) 가 이 함수로 위임한다.
 */
internal fun List<Page>.pageNumberOf(pageId: PageId): Int? =
    indexOfFirst { it.id == pageId }.takeIf { it >= 0 }?.plus(1)

/**
 * [pageId] 의 1-based 평탄 페이지 번호 — [Document.pages] 순서(EphemeralPage 포함)에서의
 * 위치 + 1. Document 에 없으면 `null`(엄격 — clamp·직전값 대체 없음). 페이지 삭제 확인
 * 문면과 페이지 패널 번호가 같은 순번을 쓴다(참고: editor Spec §8.7.7).
 */
fun Document.pageNumberOf(pageId: PageId): Int? = pages.pageNumberOf(pageId)

/**
 * Document 안 [pageId] 의 부모 [PermanentPage] 를 조회한다.
 *
 * # 동작
 *
 * - [pageId] 가 [PermanentPage] 자신을 가리키면 → 그 [PermanentPage] 자신을 반환
 *   (PermanentPage 자체는 자기 자신이 부모 책임 boundary).
 * - [pageId] 가 [EphemeralPage] 를 가리키면 → 그 [EphemeralPage] 가 등록된 부모
 *   [PermanentPage] (`ephemeralPageIds` 안 매칭) 를 반환. I-D3 (단일 부모) 정합으로 매칭은
 *   유일.
 * - [pageId] 가 Document 안에 없거나 EphemeralPage 가 어떤 PermanentPage 에서도 참조되지 않은
 *   orphan 케이스 → `null` 반환.
 *
 * # spec 정합
 *
 * spec §7.2 Step 1 (격상 사전 검증) — orphan EphemeralPage 식별 시
 * 격상 시퀀스가 [com.starpiece.docunote.domain.document.exception.PromotionFailureException]
 * 으로 변환하기 위한 단일 검색 진입점.
 *
 * @param pageId 검색 대상 [PageId]
 * @return 부모 [PermanentPage] 또는 `null` (Document 안에 없거나 orphan EphemeralPage)
 */
fun Document.findParentPermanentPage(pageId: PageId): PermanentPage? {
    val page = findPage(pageId) ?: return null
    return when (page) {
        is PermanentPage -> page
        is EphemeralPage -> pages.asSequence()
            .filterIsInstance<PermanentPage>()
            .firstOrNull { permanent -> pageId in permanent.ephemeralPageIds }
    }
}

/**
 * Document 안 [paragraphId] 에 해당하는 [Paragraph] 인스턴스를 조회한다.
 *
 * # 알고리즘
 *
 * Document 의 모든 [PermanentPage] 의 `flow.paragraphs` 를 평탄화 (flatten) 후 첫 매칭 반환.
 * I-TF4 (Paragraph 단일 등장) 정합으로 첫 매칭이 유일 owner — DocumentValidator 가 사전
 * 검증.
 *
 * EphemeralPage 는 [PermanentPage] 의 paragraph subset 을 viewport 로 reference 만 하므로
 * Paragraph 인스턴스 자체는 보유하지 않는다 → EphemeralPage 는 본 검색에서 제외.
 *
 * @param paragraphId 검색 대상 [ParagraphId]
 * @return 매칭 [Paragraph] 또는 `null` (Document 안에 없음)
 */
fun Document.findParagraph(paragraphId: ParagraphId): Paragraph? =
    pages.asSequence()
        .filterIsInstance<PermanentPage>()
        .flatMap { it.flow.paragraphs.asSequence() }
        .firstOrNull { it.id == paragraphId }

/**
 * Document 안 [paragraphId] 의 owner [PermanentPage] 와 그 안 paragraph index 를 조회한다.
 *
 * # 반환
 *
 * - First : owner [PermanentPage] (Paragraph 를 보유한 PermanentPage 인스턴스)
 * - Second : 그 [PermanentPage] 의 `flow.paragraphs` 안 0-based index
 *
 * I-TF4 (Paragraph 단일 등장) 정합으로 owner 는 정확히 1 개 — DocumentValidator 사전 검증.
 *
 * # 알고리즘
 *
 * Document 의 [PermanentPage] 들을 순회하며 각 page 의 `flow.paragraphs` 안에 [paragraphId] 가
 * 존재하는지 `indexOfFirst` 로 검사. 첫 매칭에서 즉시 반환 (early-exit) — 후속 page 검사
 * 불필요.
 *
 * @param paragraphId 검색 대상 [ParagraphId]
 * @return owner [PermanentPage] 와 paragraph index pair, 또는 `null` (Document 안에 없음)
 */
fun Document.findOwningPermanentPage(paragraphId: ParagraphId): Pair<PermanentPage, Int>? {
    for (page in pages) {
        if (page is PermanentPage) {
            val index = page.flow.paragraphs.indexOfFirst { it.id == paragraphId }
            if (index >= 0) return page to index
        }
    }
    return null
}

/**
 * Document 안 [elementId] 를 overlay 로 보유한 [Page] 의 [PageId] 를 조회한다.
 *
 * # 알고리즘
 *
 * Document 의 [Page] 들을 순회하며 각 page 의 `overlays` 안에 [elementId] 가 존재하는지 `any`
 * 로 검사. 첫 매칭에서 즉시 반환. EphemeralPage 는 I-EP1 (overlays 항상 empty) 로 매칭
 * 불가하므로 PermanentPage 만 자연 hit.
 *
 * overlay 조작 (RemoveOverlay / ReplaceOverlay) dispatch 의 owner pageId 인자 산출용 —
 * 외부 컴포넌트가 element 만 보유한 상태에서 그 element 가 속한 page 의 [PageId] 를 lookup
 * 한다.
 *
 * @param elementId 검색 대상 [ElementId]
 * @return overlay 를 보유한 [Page] 의 [PageId], 또는 `null` (overlay 가 Document 안에 없음)
 */
fun Document.findOwnerPageId(elementId: ElementId): PageId? =
    pages.firstOrNull { page -> page.overlays.any { it.id == elementId } }?.id

/**
 * [pageId] 앞에 위치한 가장 가까운 [PermanentPage] 를 조회한다.
 *
 * # 용도
 *
 * "이전 페이지와 합치기" (`EditorCommand.MergeAdjacentPages` 의 anchor 해상, editor Spec
 * §8.5) 의 앞쪽 대상 조회 SSoT. 명령 dispatch 가 [pageId] 로 [findOwningPermanentPage] 의
 * owner PermanentPage id 를 전달해 그 앞의 병합 anchor 를 구한다.
 *
 * 실제 소비자: Left 방향 커서 흐름 횡단(editor Spec §23.3) 뿐이다.
 * `MergeAdjacentPages` anchor 해상(editor Spec §8.5)은 의도된 용도이나, 그 명령을 발행하는
 * UI 진입점이 없어 그 경로로 이 함수에 닿는 호출은 아직 없다.
 *
 * # 알고리즘
 *
 * [Document.pages] 순서에서 [pageId] 의 index 를 찾고, 그 앞 구간([0, index)) 을
 * [PermanentPage] 로 필터링한 마지막 원소를 반환한다 — [Document.pages] 순서가 문서 안
 * 페이지의 논리적 앞뒤 순서 그 자체이므로(Page-First v2 모델), 별도 좌표 계산 없이 리스트
 * 순회만으로 조회된다.
 *
 * # 이중 방어
 *
 * 본 함수는 "제안" 지점이다 — 실제 병합 실행은 `LayoutEngine.merge` 의 `isAdjacent`
 * pre-condition 이 인접성을 재검증하는 집행 지점으로 남는다. `Document.pages` 사이에
 * [EphemeralPage] 가 끼어 있어도(정상 상태) 반환값은 항상 인접 PermanentPage 다 — 두
 * PermanentPage 사이에 다른 PermanentPage 가 있을 수 없기 때문이다.
 *
 * @param pageId 병합 대상(merged) [PermanentPage] 의 [PageId].
 * @return [pageId] 바로 앞의 [PermanentPage] (anchor 후보), 없으면 `null` ([pageId] 가
 *   Document 의 첫 [PermanentPage] 이거나 Document 안에 없는 경우).
 */
fun Document.findPreviousPermanentPage(pageId: PageId): PermanentPage? {
    val index = pages.indexOfFirst { it.id == pageId }
    if (index <= 0) return null
    return pages.subList(0, index).filterIsInstance<PermanentPage>().lastOrNull()
}

/**
 * [pageId] 뒤에 위치한 가장 가까운 [PermanentPage] 를 조회한다 — [findPreviousPermanentPage] 의
 * 거울상.
 *
 * # 용도
 *
 * "다음 페이지와 합치기"(editor Spec §8.5)의 뒤쪽 대상 조회, 그리고 커서 Right 방향 흐름
 * 횡단(editor Spec §23.3)의 다음 문단 탐색 SSoT.
 *
 * # 알고리즘
 *
 * [Document.pages] 순서에서 [pageId] 의 index 를 찾고, 그 뒤 구간(`(index, size)`) 을
 * [PermanentPage] 로 필터링한 첫 원소를 반환한다. `Document.pages` 사이에 [EphemeralPage] 가
 * 끼어 있어도(정상 상태) 반환값은 항상 인접 PermanentPage 다.
 *
 * @param pageId 기준 [PermanentPage] 의 [PageId].
 * @return [pageId] 바로 뒤의 [PermanentPage], 없으면 `null` ([pageId] 가 Document 의 마지막
 *   [PermanentPage] 이거나 Document 안에 없는 경우).
 */
fun Document.findNextPermanentPage(pageId: PageId): PermanentPage? {
    val index = pages.indexOfFirst { it.id == pageId }
    if (index < 0) return null
    return pages.subList(index + 1, pages.size).filterIsInstance<PermanentPage>().firstOrNull()
}

/**
 * [pageId] 앞에서 `flow.paragraphs` 가 비어 있지 않은 첫 [PermanentPage] 를 찾는다 —
 * [findPreviousPermanentPage] 를 반복 적용해 빈 flow [PermanentPage] (`TextFlow` 는 빈 리스트를
 * 허용한다)를 건너뛴다. 커서 Left 방향 흐름 횡단(D3=C, editor Spec §23.3) 의 전용 helper.
 *
 * @param pageId 탐색 기준 [PermanentPage] 의 [PageId].
 * @return 빈 flow 를 모두 건너뛴 뒤 만나는 첫 [PermanentPage], 없으면 `null`.
 */
fun Document.findPreviousNonEmptyFlowPermanentPage(pageId: PageId): PermanentPage? {
    var candidate = findPreviousPermanentPage(pageId)
    while (candidate != null && candidate.flow.paragraphs.isEmpty()) {
        candidate = findPreviousPermanentPage(candidate.id)
    }
    return candidate
}

/**
 * [pageId] 뒤에서 `flow.paragraphs` 가 비어 있지 않은 첫 [PermanentPage] 를 찾는다 —
 * [findPreviousNonEmptyFlowPermanentPage] 의 거울상. 커서 Right 방향 흐름 횡단(D3=C, editor Spec
 * §23.3) 의 전용 helper.
 *
 * @param pageId 탐색 기준 [PermanentPage] 의 [PageId].
 * @return 빈 flow 를 모두 건너뛴 뒤 만나는 첫 [PermanentPage], 없으면 `null`.
 */
fun Document.findNextNonEmptyFlowPermanentPage(pageId: PageId): PermanentPage? {
    var candidate = findNextPermanentPage(pageId)
    while (candidate != null && candidate.flow.paragraphs.isEmpty()) {
        candidate = findNextPermanentPage(candidate.id)
    }
    return candidate
}

/**
 * `EditorCommand.DeletePage` 로 삭제 가능한 상태인지 검사한다.
 *
 * # 술어 정의의 소유자
 *
 * 삭제 시 Document 가 완전히 비게 되는 것(D1(d) — 마지막 남은 page 삭제 차단)의 술어 정의는
 * 본 함수가 단일 소유한다. `EditorEngineImpl.executeDeletePage` 의 도메인 NoOp 가드와
 * `EditorViewModel` 의 버튼 enabled 파생 [kotlinx.coroutines.flow.StateFlow] 가 모두 본 함수를
 * 호출한다 — `pages.size > 1` 을 각 레이어에 리터럴로 복제하지 않는다 (이중 방어는 유지하되
 * 정의는 단일).
 *
 * # 등가성
 *
 * `pages.size > 1` 이 성립하지 않는(즉 `pages.size <= 1`) 경우는 정확히 "Document 가 정확히
 * 1 개의 [PermanentPage] 만 보유하고 자식 [EphemeralPage] 가 0 개"인 상태와 같다 — 자식이
 * 하나라도 있으면 그 자식도 [Document.pages] 의 원소이므로 `pages.size >= 2` 가 된다. 따라서
 * 삭제 가능 여부는 [PermanentPage] 개수가 아니라 `pages.size` 전체로 판정해야 한다 (자식 보유
 * 상태의 유일 PermanentPage 는 삭제 가능 — 첫 자식이 격상 승계하므로).
 *
 * @return `pages.size > 1` 이면 true (삭제 가능), 아니면 false (문서의 유일 남은 page — 삭제
 *         시 Document 가 완전히 비게 되어 차단, I-D1 이 빈 `pages` 자체는 허용하지만 사용자
 *         액션으로의 도달은 본 함수가 차단).
 */
fun Document.canDeletePage(): Boolean = pages.size > 1

/**
 * [pageId] 페이지가 "삭제해도 파괴될 콘텐츠가 없는" 상태인지 검사한다.
 *
 * # 술어 정의의 소유자
 *
 * `EditorCommand.DeletePage` 의 확인 UX 게이팅(파괴될 콘텐츠가 있으면 확인 다이얼로그, 없으면
 * 즉시 삭제)이 소비하는 술어의 정의를 본 함수가 단일 소유한다 — [canDeletePage] 와 동형으로
 * **정의는 도메인 / 표시는 ViewModel 파생 상태** 배치다. 판정 규칙을 application 레이어에
 * 리터럴로 적으면 엔진이 실제로 파괴하는 범위와 어긋나도 컴파일러·테스트가 잡지 못한다.
 *
 * # 판정 규칙
 *
 * - [EphemeralPage] — 정의상 owner flow 의 비어있지 않은 표시 슬라이스이고, 그 삭제는 owner
 *   flow 의 해당 범위를 영구 파괴하므로 **항상 false**(파괴될 콘텐츠 있음).
 * - [PermanentPage] — `overlays` 가 비어있고 모든 paragraph 의 텍스트 길이 합이 0이면 true.
 *   자식 [EphemeralPage] 를 보유한 [PermanentPage] 는 통상 Auto-Creation 불변식(첫 자식
 *   `flowRange.start` 가 `(0,0)` 초과)상 자기 fit 구간이 비어있지 않으므로, 이 정의가
 *   "무자식 빈 페이지만 무마찰 즉시 삭제" 와 자연히 일치한다 — 자식 보유 여부를 별도 검사하지
 *   않는다. **퇴화 구성**(`contentArea.height` 가 첫 line 의 `lineHeight` 보다 작은 구성 —
 *   layout-engine Spec §3.4 "퇴화 구성 — 강제 1줄 배치") 에서도 이 전제는 유지된다: 강제
 *   1줄 배치로 부모가 최소 한 줄을 항상 표시하므로 fit 구간이 비지 않고, 첫 자식
 *   `flowRange.start` 는 `(0, 0)` 을 초과한다. 이 전제가 깨지려면 진행 없는 line(`endCharOffset`
 *   이 시작 char 와 같은 line)을 내는 결함 `ILineBreaker` 구현이 필요하고, 그 경우는 I-LE1 이
 *   차단한다. 본 함수의 판정 규칙 자체는 텍스트 길이만으로 그대로 적용된다.
 * - [pageId] 가 Document 에 없으면 **false** — 파괴 연산 UX 안전망의 보수적 기본값이다.
 *
 * @param pageId 판정 대상 페이지 (선택 인지 표시 페이지 — 페이지 삭제의 대상 해상과 같은 질의
 *   `EditorEngine.resolveDisplayPageId` 가 산출한다, ADR-0093).
 * @return 파괴될 콘텐츠가 없으면 true.
 */
fun Document.isPageContentEmpty(pageId: PageId): Boolean =
    when (val page = findPage(pageId)) {
        is EphemeralPage -> false
        is PermanentPage -> page.overlays.isEmpty() &&
            page.flow.paragraphs.all { it.textLength() == 0 }
        null -> false
    }
