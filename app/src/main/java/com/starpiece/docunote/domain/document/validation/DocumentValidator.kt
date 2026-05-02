package com.starpiece.docunote.domain.document.validation

import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.TextFlow

/**
 * Document level 관계 invariant 외부 검증기 — Page-First Domain Model v2.
 *
 * Page-First Domain Model v2 의 invariant 검증은 두 layer 로 분배됩니다 (D2 결정):
 *
 * 1. **단일 인스턴스 invariant** (12 종): 각 모델 클래스의 `init` 블록에서 검증
 *    (예: I-EP1, I-EP3, I-PE1, I-TF3, I-PA2, I-D5, I-P3, I-P2 등)
 * 2. **관계 invariant** (14 종): 본 [DocumentValidator.validate] 가 [Document] 전체를
 *    순회하며 검증 (예: I-D2, I-D3, I-D4, I-D6, I-PP2, I-PP3, I-PP4, I-EP2, I-EP4, I-TF1)
 * 3. **격상 알고리즘 invariant** (5 종, I-FP1~I-FP5): 144-D (LayoutEngine 격상 트랜잭션)
 *    의 책임 — 본 클래스 영역 외.
 *
 * # 호출 책임자 (Stage 7 외 영역)
 *
 * 본 Stage 는 **시그니처 + 본문 + 단위 테스트**만 책임지며, 호출 site 강제는 후속 이슈
 * (DOCUNOTE-151~158) 의 영역입니다 (R3 위험 완화):
 * - `.dnote` Reader (DOCUNOTE-151): deserialize 직후 [validate] 호출
 * - LayoutEngine (DOCUNOTE-153 / 154): 격상 / Split / Merge 트랜잭션 종료 후 [validate] 호출
 *
 * # 검증 정책 (First-fail)
 *
 * 첫 번째 invariant 위반 발견 시 즉시 [DomainInvariantViolation] 을 throw 하고 그 이후의
 * 검증은 중단됩니다. 다중 위반의 누적 보고는 본 Stage 영역 외 (호출자가 catch 후 재시도
 * 정책 결정).
 *
 * # 검증 순서 (먼저 발견되는 위반이 우선)
 *
 * 1. I-D2 — `pages.first()` 가 PermanentPage
 * 2. I-D6 — Document 안 PageId / ElementId 유일성
 * 3. I-PP2 — PermanentPage.ephemeralPageIds 의 PageId 가 Document.pages 안 EphemeralPage 인스턴스에 대응
 * 4. I-D3 — 모든 EphemeralPage 가 정확히 1 PermanentPage 의 ephemeralPageIds 에 등록
 * 5. I-D4 — Document.pages 안 EphemeralPage 등장 순서 = 부모 PermanentPage.ephemeralPageIds 순서
 * 6. I-D5 — PermanentPage.ephemeralPageIds 안 PageId 중복 없음 (init 시점에도 검증되지만 관계 차원 재확인)
 * 7. I-EP2 — EphemeralPage.pageSettings = 부모 PermanentPage.pageSettings (값 동등)
 * 8. I-EP4 — EphemeralPage.flowRange.endParaIndex <= 부모 PermanentPage.flow.paragraphs.size
 * 9. I-PP4 — 같은 PermanentPage 의 자식 EphemeralPage 들의 flowRange 가 paragraph 순서대로 정렬, gap / 겹침 없음
 * 10. I-PP3 — PermanentPage.flow.paragraphs 와 자식 EphemeralPage flowRange 가 합쳐 모두 cover
 * 11. I-TF1 — 각 TextFlow 인스턴스가 정확히 1 PermanentPage 만 owned (instance identity)
 *
 * # message 형식
 *
 * `"Invariant ${invariantId} violation: ${context}"` (D3 명명 규약)
 *
 * # 본 Stage 영역 외
 *
 * - I-D1 (`pages` 비어있을 수 있음): 검증 0 또는 단순 — `Document.pages` 가 nullable
 *   아닌 [List] 이므로 컴파일 타임 보장. 빈 List 도 허용 (spec v0.2 §5.1 I-D1).
 * - I-PP1 (`flow` not-null): 컴파일 타임 강제 ([PermanentPage.flow] 가 nullable 아님).
 * - I-FP1~5 (격상 algorithm): 144-D 책임.
 * - I-PE2 (`zOrder` 모델 비강제): 모델 차원 강제 0 (spec v0.2 §5.8 명시).
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. JVM 표준 라이브러리 (`kotlin.collections`) 만 사용.
 *
 * @see Document
 * @see DomainInvariantViolation
 * @see <a href="/Docs/Specs/domain-model/docunote-domain-model-spec-v0.2">Domain Model spec v0.2 §5</a>
 */
object DocumentValidator {

    /**
     * 주어진 [document] 의 관계 invariant 를 검증합니다.
     *
     * 첫 위반 발견 시 즉시 [DomainInvariantViolation] 을 throw 하고 검증을 중단합니다
     * (first-fail 정책). 모든 invariant 통과 시 정상 반환 (`Unit`).
     *
     * @throws DomainInvariantViolation invariant 위반 시. [DomainInvariantViolation.invariantId]
     *   에 위반 ID (예: `"I-D2"`, `"I-PP3"`) 가 명시됨.
     */
    fun validate(document: Document) {
        validateD2FirstPagePermanent(document)
        validateD6IdsUnique(document)
        validatePermanentPageRelations(document)
        validateD3EphemeralPagesAreReferencedExactlyOnce(document)
        validateD4PagesOrderMatchesEphemeralIds(document)
        validateTF1TextFlowSingleOwner(document)
    }

    /**
     * I-D2: `pages` 가 비어있지 않다면 `pages.first()` 는 항상 [PermanentPage].
     * 빈 [Document.pages] 는 허용 (I-D1).
     */
    private fun validateD2FirstPagePermanent(document: Document) {
        if (document.pages.isEmpty()) return
        val first = document.pages.first()
        if (first !is PermanentPage) {
            throw DomainInvariantViolation(
                message = "Invariant I-D2 violation: " +
                    "pages[0] is ${first::class.simpleName}, expected PermanentPage " +
                    "(EphemeralPage cannot start the document, document=${document.id.raw})",
                invariantId = "I-D2"
            )
        }
    }

    /**
     * I-D6: Document 안 모든 PageId / ElementId 가 유일.
     */
    private fun validateD6IdsUnique(document: Document) {
        // PageId 유일성
        val pageIds = document.pages.map { it.id }
        val pageIdDuplicates = pageIds
            .groupingBy { it }
            .eachCount()
            .filterValues { it > 1 }
            .keys
        if (pageIdDuplicates.isNotEmpty()) {
            throw DomainInvariantViolation(
                message = "Invariant I-D6 violation: " +
                    "duplicate PageIds in document.pages " +
                    "(duplicates: ${pageIdDuplicates.map { it.raw }})",
                invariantId = "I-D6"
            )
        }

        // ElementId 유일성 (모든 Page 의 overlays 안 element 들의 id 합집합)
        val elementIds = document.pages
            .flatMap { it.overlays }
            .map { it.id }
        val elementIdDuplicates = elementIds
            .groupingBy { it }
            .eachCount()
            .filterValues { it > 1 }
            .keys
        if (elementIdDuplicates.isNotEmpty()) {
            throw DomainInvariantViolation(
                message = "Invariant I-D6 violation: " +
                    "duplicate ElementIds across document.pages overlays " +
                    "(duplicates: ${elementIdDuplicates.map { it.raw }})",
                invariantId = "I-D6"
            )
        }
    }

    /**
     * PermanentPage 별 관계 invariant 들을 검증.
     *
     * 검증 순서:
     * 1. I-PP2 (ephemeralPageIds 가 실 EphemeralPage 인스턴스에 대응)
     * 2. I-D5 (ephemeralPageIds 중복 없음)
     * 3. I-EP2 (자식 pageSettings = 부모 pageSettings)
     * 4. I-EP4 (자식 flowRange.endParaIndex <= 부모 flow.paragraphs.size)
     * 5. I-PP4 (자식 flowRange 가 paragraph 순서대로, gap / 겹침 없음)
     * 6. I-PP3 (자식 flowRange 합집합이 [0, paragraphs.size) 와 일치)
     */
    private fun validatePermanentPageRelations(document: Document) {
        // PageId → EphemeralPage 인스턴스 색인
        val ephemeralIndex: Map<PageId, EphemeralPage> = document.pages
            .filterIsInstance<EphemeralPage>()
            .associateBy { it.id }

        for (page in document.pages) {
            if (page !is PermanentPage) continue

            // I-PP2: ephemeralPageIds 의 모든 PageId 가 Document.pages 안 EphemeralPage 인스턴스에 대응
            for (ephemeralId in page.ephemeralPageIds) {
                if (!ephemeralIndex.containsKey(ephemeralId)) {
                    throw DomainInvariantViolation(
                        message = "Invariant I-PP2 violation: " +
                            "PermanentPage.ephemeralPageIds references unknown PageId " +
                            "(parent=${page.id.raw}, missing=${ephemeralId.raw})",
                        invariantId = "I-PP2"
                    )
                }
            }

            // I-D5: ephemeralPageIds 안 PageId 중복 없음 (init 에서도 검증되나 관계 차원 재확인)
            val duplicates = page.ephemeralPageIds
                .groupingBy { it }
                .eachCount()
                .filterValues { it > 1 }
                .keys
            if (duplicates.isNotEmpty()) {
                throw DomainInvariantViolation(
                    message = "Invariant I-D5 violation: " +
                        "duplicate PageIds in PermanentPage.ephemeralPageIds " +
                        "(parent=${page.id.raw}, duplicates: ${duplicates.map { it.raw }})",
                    invariantId = "I-D5"
                )
            }

            // 자식 EphemeralPage 들 (ephemeralPageIds 순서대로 — I-PP2 통과로 모두 존재 보장)
            val children: List<EphemeralPage> = page.ephemeralPageIds
                .map { ephemeralIndex.getValue(it) }

            // I-EP2: 각 자식의 pageSettings = 부모 pageSettings
            for (child in children) {
                if (child.pageSettings != page.pageSettings) {
                    throw DomainInvariantViolation(
                        message = "Invariant I-EP2 violation: " +
                            "EphemeralPage.pageSettings differs from parent PermanentPage.pageSettings " +
                            "(parent=${page.id.raw}, child=${child.id.raw})",
                        invariantId = "I-EP2"
                    )
                }
            }

            val parentParagraphsSize = page.flow.paragraphs.size

            // I-EP4: 각 자식의 flowRange.endParaIndex <= 부모 flow.paragraphs.size
            for (child in children) {
                if (child.flowRange.endParaIndex > parentParagraphsSize) {
                    throw DomainInvariantViolation(
                        message = "Invariant I-EP4 violation: " +
                            "EphemeralPage.flowRange.endParaIndex exceeds parent paragraphs.size " +
                            "(parent=${page.id.raw}, child=${child.id.raw}, " +
                            "end=${child.flowRange.endParaIndex}, parent.size=$parentParagraphsSize)",
                        invariantId = "I-EP4"
                    )
                }
            }

            // I-PP4: 자식 flowRange 들이 paragraph 순서대로 정렬, gap / 겹침 없음
            // (children 이 비어있으면 trivially OK)
            // 정렬 검증: prev.endParaIndex == curr.startParaIndex (gap 없음 + 겹침 없음)
            // 첫 자식의 startParaIndex 는 0 또는 그 이상 — I-PP3 cover 검증에서 추가 강제
            for (i in 1 until children.size) {
                val prev = children[i - 1].flowRange
                val curr = children[i].flowRange
                if (prev.endParaIndex != curr.startParaIndex) {
                    throw DomainInvariantViolation(
                        message = "Invariant I-PP4 violation: " +
                            "EphemeralPage flowRanges have gap or overlap " +
                            "(parent=${page.id.raw}, " +
                            "between child[${i - 1}]=${children[i - 1].id.raw} (end=${prev.endParaIndex}) " +
                            "and child[$i]=${children[i].id.raw} (start=${curr.startParaIndex}))",
                        invariantId = "I-PP4"
                    )
                }
            }

            // I-PP3: 자식 flowRange 들의 합집합이 [0, paragraphs.size) 를 정확히 cover
            // 자식 0 개 → flow.paragraphs 전체가 PermanentPage 본체에서 처리됨 (cover 만족)
            // 자식 1 개 이상 → 첫 자식 start = 0, 마지막 자식 end = paragraphs.size
            if (children.isNotEmpty()) {
                val firstStart = children.first().flowRange.startParaIndex
                val lastEnd = children.last().flowRange.endParaIndex
                if (firstStart != 0 || lastEnd != parentParagraphsSize) {
                    throw DomainInvariantViolation(
                        message = "Invariant I-PP3 violation: " +
                            "EphemeralPage flowRanges do not fully cover parent flow " +
                            "(parent=${page.id.raw}, parent.paragraphs.size=$parentParagraphsSize, " +
                            "firstStart=$firstStart, lastEnd=$lastEnd)",
                        invariantId = "I-PP3"
                    )
                }
            }
        }
    }

    /**
     * I-D3: 모든 [EphemeralPage] 는 정확히 1 개의 [PermanentPage.ephemeralPageIds] 에 등록.
     *
     * 한 PermanentPage 가 같은 PageId 를 두 번 register 하는 경우는 I-D5 (init 검증) 에서
     * 차단되며, 본 검증에서도 관계 차원에서 재확인합니다 (다중 부모 register 케이스).
     */
    private fun validateD3EphemeralPagesAreReferencedExactlyOnce(document: Document) {
        // PageId → register 한 PermanentPage 들 (count) 색인
        val registerCount = mutableMapOf<PageId, Int>()
        for (page in document.pages) {
            if (page is PermanentPage) {
                for (ephemeralId in page.ephemeralPageIds) {
                    registerCount[ephemeralId] = (registerCount[ephemeralId] ?: 0) + 1
                }
            }
        }

        for (page in document.pages) {
            if (page !is EphemeralPage) continue
            val count = registerCount[page.id] ?: 0
            if (count == 0) {
                throw DomainInvariantViolation(
                    message = "Invariant I-D3 violation: " +
                        "EphemeralPage is orphan (not registered in any PermanentPage.ephemeralPageIds) " +
                        "(ephemeral=${page.id.raw})",
                    invariantId = "I-D3"
                )
            }
            if (count > 1) {
                throw DomainInvariantViolation(
                    message = "Invariant I-D3 violation: " +
                        "EphemeralPage registered in multiple PermanentPages.ephemeralPageIds " +
                        "(ephemeral=${page.id.raw}, count=$count)",
                    invariantId = "I-D3"
                )
            }
        }
    }

    /**
     * I-D4: [Document.pages] 안 [EphemeralPage] 등장 순서가 부모 [PermanentPage.ephemeralPageIds]
     * 순서와 일치 (PermanentPage P 직후에 자식 EphemeralPage 들이 그 순서로 연속 배치).
     */
    private fun validateD4PagesOrderMatchesEphemeralIds(document: Document) {
        var i = 0
        val pages = document.pages
        while (i < pages.size) {
            val page = pages[i]
            if (page is PermanentPage) {
                val expectedSequence = page.ephemeralPageIds
                // P 직후 expectedSequence.size 만큼이 그 순서로 EphemeralPage 여야 함
                for ((offset, expectedId) in expectedSequence.withIndex()) {
                    val pos = i + 1 + offset
                    if (pos >= pages.size) {
                        throw DomainInvariantViolation(
                            message = "Invariant I-D4 violation: " +
                                "Document.pages truncates before parent's ephemeralPageIds end " +
                                "(parent=${page.id.raw}, expected child[$offset]=${expectedId.raw}, " +
                                "but pages ends at index ${pages.size - 1})",
                            invariantId = "I-D4"
                        )
                    }
                    val actual = pages[pos]
                    if (actual !is EphemeralPage || actual.id != expectedId) {
                        val actualDesc = when (actual) {
                            is EphemeralPage -> "EphemeralPage(id=${actual.id.raw})"
                            is PermanentPage -> "PermanentPage(id=${actual.id.raw})"
                        }
                        throw DomainInvariantViolation(
                            message = "Invariant I-D4 violation: " +
                                "Document.pages order does not match parent's ephemeralPageIds " +
                                "(parent=${page.id.raw}, expected child[$offset]=" +
                                "EphemeralPage(id=${expectedId.raw}) at index $pos, " +
                                "actual=$actualDesc)",
                            invariantId = "I-D4"
                        )
                    }
                }
                // 다음 PermanentPage (또는 pages 끝) 까지 건너뛰기
                i += 1 + expectedSequence.size
            } else {
                // EphemeralPage 가 PermanentPage 직후 자식 sequence 외부에 등장한 경우
                // (parent 가 register 하지 않았다면 I-D3 가 catch, register 했다면 I-D4 의
                // 위 case 에서 이미 catch). 본 분기는 pages.first() 가 EphemeralPage 인
                // 케이스가 I-D2 에서 차단되므로 도달하지 않음. 방어적으로 i++.
                i += 1
            }
        }
    }

    /**
     * I-TF1: 각 [TextFlow] 인스턴스가 정확히 1 개의 [PermanentPage] 에만 owned.
     *
     * 인스턴스 identity (`===`) 기반 검증 — 두 PermanentPage 가 같은 [TextFlow] 인스턴스를
     * reference 하면 위반.
     */
    private fun validateTF1TextFlowSingleOwner(document: Document) {
        // identity-based set: System.identityHashCode 또는 IdentityHashMap 사용
        val seen = java.util.IdentityHashMap<TextFlow, PermanentPage>()
        for (page in document.pages) {
            if (page !is PermanentPage) continue
            val flow = page.flow
            val previousOwner = seen[flow]
            if (previousOwner != null) {
                throw DomainInvariantViolation(
                    message = "Invariant I-TF1 violation: " +
                        "TextFlow instance shared by multiple PermanentPages " +
                        "(owners: ${previousOwner.id.raw}, ${page.id.raw})",
                    invariantId = "I-TF1"
                )
            }
            seen[flow] = page
        }
    }
}

