package com.starpiece.typen.document.model.domain.validation

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.DomainInvariantViolation
import com.starpiece.typen.document.ImageCrop
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.document.model.CropAdvisory
import com.starpiece.typen.document.model.DocumentValidator

/** [DocumentValidator] 의 구현 — 관계 invariant 를 정해진 순서로 first-fail 검사한다. */
internal class DocumentInvariantValidator : DocumentValidator {

    override fun validate(document: Document) {
        validateD2FirstPagePermanent(document)
        validateD6IdsUnique(document)
        validateD7ParagraphIdUnique(document)
        validateD8RunIdUnique(document)
        validatePermanentPageRelations(document)
        validateD3EphemeralPagesAreReferencedExactlyOnce(document)
        validateD4PagesOrderMatchesEphemeralIds(document)
        validateTF1TextFlowSingleOwner(document)
        validateTF4ParagraphSingleOwner(document)
    }

    override fun adviseImageCrop(document: Document): List<CropAdvisory> {
        val advisories = mutableListOf<CropAdvisory>()
        for (page in document.pages) {
            for (element in page.overlays) {
                if (element !is ImageElement) continue
                val crop = element.style.crop ?: continue
                val issue = cropContractIssue(crop, ImageCrop.contractTolerance(Emu(element.bounds.width), Emu(element.bounds.height)))
                if (issue != null) {
                    advisories.add(CropAdvisory(element.id, crop, issue))
                }
            }
        }
        return advisories
    }

    /**
     * [ImageCrop] 의미 계약 위반 사유를 반환합니다. 위반 없으면 null.
     *
     * 계약([ImageCrop] — crop rect 를 source 분율 공간으로 옮긴 평행사변형): 여섯 값이 유한하고, 네 꼭짓점(TL · TR · BL ·
     * BR)이 모두 `[0, 1]²` 안이며([tolerance] 이내의 넘침은 안 — element 의 crop rect 크기로 정한 [ImageCrop.contractTolerance]), 두 변 벡터(TR − TL · BL − TL)의 길이가 0 이 아니고 넓이(외적)가 0 이 아니다. 두 오프셋이
     * 0 이면 네 값이 `[0, 1]` 안이고 `left ≠ right` · `top ≠ bottom` 인지의 판정이다 — 꼭짓점이 방향을 담으므로 순서가
     * 뒤집힌 값(source 가 180° 돈 `left = 1 · right = 0` 등)은 위반이 아니다.
     */
    private fun cropContractIssue(crop: ImageCrop, tolerance: Float): String? {
        val values = floatArrayOf(crop.left, crop.top, crop.right, crop.bottom, crop.topRightDy, crop.bottomLeftDx)
        if (values.any { !it.isFinite() }) {
            return "non-finite value ($crop)"
        }
        val reasons = mutableListOf<String>()
        // 변 벡터 — TR − TL, BL − TL (source 분율).
        val xAxisX = crop.right - crop.left
        val xAxisY = crop.topRightDy
        val yAxisX = crop.bottomLeftDx
        val yAxisY = crop.bottom - crop.top
        val corners = listOf(
            "TL" to (crop.left to crop.top),
            "TR" to (crop.right to crop.top + xAxisY),
            "BL" to (crop.left + yAxisX to crop.bottom),
            "BR" to (crop.right + yAxisX to crop.bottom + xAxisY)
        )
        for ((name, corner) in corners) {
            val (x, y) = corner
            if (x < -tolerance || x > 1f + tolerance || y < -tolerance || y > 1f + tolerance) {
                reasons.add("$name corner outside source (x=$x, y=$y; expected within [0, 1])")
            }
        }
        if ((xAxisX == 0f && xAxisY == 0f) || (yAxisX == 0f && yAxisY == 0f)) {
            reasons.add("degenerate edge (zero-length edge vector)")
        } else if (xAxisX * yAxisY - xAxisY * yAxisX == 0f) {
            reasons.add("degenerate area (edge vectors are parallel)")
        }
        return if (reasons.isEmpty()) null else reasons.joinToString("; ")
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
     * I-D7: Document 안 모든 [ParagraphId] 가 유일 (모든 [PermanentPage.flow] 의
     * [TextFlow.paragraphs] 합집합 차원, spec §5.1).
     *
     * UUID v4 발급 시점 자연 만족이지만, 외부 입력 (`.typen` / Import) 수용 케이스를 위해
     * 명시 검증합니다 (PageId / ElementId 와 동일한 Document-level 유일성 패턴, I-D6 와 일관).
     */
    private fun validateD7ParagraphIdUnique(document: Document) {
        val seen = HashSet<ParagraphId>()
        val duplicates = LinkedHashSet<ParagraphId>()
        for (page in document.pages) {
            if (page !is PermanentPage) continue
            for (para in page.flow.paragraphs) {
                if (!seen.add(para.id)) duplicates.add(para.id)
            }
        }
        if (duplicates.isNotEmpty()) {
            throw DomainInvariantViolation(
                message = "Invariant I-D7 violation: " +
                    "duplicate ParagraphIds across document.pages " +
                    "(duplicates: ${duplicates.map { it.raw }})",
                invariantId = "I-D7"
            )
        }
    }

    /**
     * I-D8: Document 안 모든 [RunId] 가 유일 (모든 [Paragraph.runs] 합집합 차원,
     * spec §5.1).
     *
     * UUID v4 발급 시점 자연 만족이지만, 외부 입력 (`.typen` / Import) 수용 케이스를 위해
     * 명시 검증합니다 (ParagraphId / PageId / ElementId 와 동일한 Document-level 유일성
     * 패턴, I-D7 / I-D6 와 일관).
     */
    private fun validateD8RunIdUnique(document: Document) {
        val seen = HashSet<RunId>()
        val duplicates = LinkedHashSet<RunId>()
        for (page in document.pages) {
            if (page !is PermanentPage) continue
            for (para in page.flow.paragraphs) {
                for (run in para.runs) {
                    if (!seen.add(run.id)) duplicates.add(run.id)
                }
            }
        }
        if (duplicates.isNotEmpty()) {
            throw DomainInvariantViolation(
                message = "Invariant I-D8 violation: " +
                    "duplicate RunIds across document.pages " +
                    "(duplicates: ${duplicates.map { it.raw }})",
                invariantId = "I-D8"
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
     * 4. I-EP4 (자식 flowRange 의 char range 가 부모 paragraphs 안 유효 — char-level)
     * 5. I-PP4 (자식 flowRange 가 char-level 순서대로, gap / 겹침 없음)
     * 6. I-PP3 (부모 직접 표시 구간 ∪ 자식 flowRange 합집합이 `[(0,0), (paragraphs.size, 0))`
     *    전체를 cover — 마지막 자식 end 검사로 확인. 첫 자식 start 는 부모 자신의 fit 경계에서
     *    시작하며, 그 유효 구간은 I-EP3(사전순) + I-EP4(범위) + I-PP4(인접 연속) + 본 검사(last
     *    end) 의 결합이 함의하므로 별도 검사를 두지 않는다)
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

            val parentParagraphs = page.flow.paragraphs
            val parentParagraphsSize = parentParagraphs.size

            // I-EP4: 각 자식의 flowRange 의 char range 가 부모 paragraphs 안 유효 (char-level — Domain Model Spec §5.4)
            // - endParaIndex <= parentParagraphsSize
            // - endParaIndex < parentParagraphsSize 인 경우 endCharInPara <= paragraphs[endParaIndex].textLength
            // - endParaIndex == parentParagraphsSize 인 경우 endCharInPara == 0
            // - 동일 패턴 start (startParaIndex < parentParagraphsSize 인 경우 startCharInPara <= paragraphs[startParaIndex].textLength,
            //   startParaIndex == parentParagraphsSize 인 경우 startCharInPara == 0)
            for (child in children) {
                val range = child.flowRange

                // end 검증
                if (range.endParaIndex > parentParagraphsSize) {
                    throw DomainInvariantViolation(
                        message = "Invariant I-EP4 violation: " +
                            "EphemeralPage.flowRange.endParaIndex exceeds parent paragraphs.size " +
                            "(parent=${page.id.raw}, child=${child.id.raw}, " +
                            "end=${range.endParaIndex}, parent.size=$parentParagraphsSize)",
                        invariantId = "I-EP4"
                    )
                }
                if (range.endParaIndex < parentParagraphsSize) {
                    val endParaTextLength = parentParagraphs[range.endParaIndex].textLength()
                    if (range.endCharInPara > endParaTextLength) {
                        throw DomainInvariantViolation(
                            message = "Invariant I-EP4 violation: " +
                                "EphemeralPage.flowRange.endCharInPara exceeds parent " +
                                "paragraphs[endParaIndex].textLength " +
                                "(parent=${page.id.raw}, child=${child.id.raw}, " +
                                "endParaIndex=${range.endParaIndex}, " +
                                "endCharInPara=${range.endCharInPara}, " +
                                "textLength=$endParaTextLength)",
                            invariantId = "I-EP4"
                        )
                    }
                } else {
                    // endParaIndex == parentParagraphsSize → endCharInPara == 0 강제
                    if (range.endCharInPara != 0) {
                        throw DomainInvariantViolation(
                            message = "Invariant I-EP4 violation: " +
                                "EphemeralPage.flowRange.endCharInPara must be 0 when " +
                                "endParaIndex == parent paragraphs.size " +
                                "(parent=${page.id.raw}, child=${child.id.raw}, " +
                                "endParaIndex=${range.endParaIndex}, " +
                                "endCharInPara=${range.endCharInPara}, " +
                                "parent.size=$parentParagraphsSize)",
                            invariantId = "I-EP4"
                        )
                    }
                }

                // start 검증 (동일 패턴)
                // start 의 endParaIndex 상한 검증은 I-EP3 (사전적 비교 start <= end) 와 위 end 검증
                // 결합으로 자연 만족 (start.paraIndex <= end.paraIndex <= parent.size). 하지만 명시
                // 검증으로 message 정확성을 우선합니다.
                if (range.startParaIndex > parentParagraphsSize) {
                    throw DomainInvariantViolation(
                        message = "Invariant I-EP4 violation: " +
                            "EphemeralPage.flowRange.startParaIndex exceeds parent paragraphs.size " +
                            "(parent=${page.id.raw}, child=${child.id.raw}, " +
                            "start=${range.startParaIndex}, parent.size=$parentParagraphsSize)",
                        invariantId = "I-EP4"
                    )
                }
                if (range.startParaIndex < parentParagraphsSize) {
                    val startParaTextLength = parentParagraphs[range.startParaIndex].textLength()
                    if (range.startCharInPara > startParaTextLength) {
                        throw DomainInvariantViolation(
                            message = "Invariant I-EP4 violation: " +
                                "EphemeralPage.flowRange.startCharInPara exceeds parent " +
                                "paragraphs[startParaIndex].textLength " +
                                "(parent=${page.id.raw}, child=${child.id.raw}, " +
                                "startParaIndex=${range.startParaIndex}, " +
                                "startCharInPara=${range.startCharInPara}, " +
                                "textLength=$startParaTextLength)",
                            invariantId = "I-EP4"
                        )
                    }
                } else {
                    // startParaIndex == parentParagraphsSize → startCharInPara == 0 강제
                    if (range.startCharInPara != 0) {
                        throw DomainInvariantViolation(
                            message = "Invariant I-EP4 violation: " +
                                "EphemeralPage.flowRange.startCharInPara must be 0 when " +
                                "startParaIndex == parent paragraphs.size " +
                                "(parent=${page.id.raw}, child=${child.id.raw}, " +
                                "startParaIndex=${range.startParaIndex}, " +
                                "startCharInPara=${range.startCharInPara}, " +
                                "parent.size=$parentParagraphsSize)",
                            invariantId = "I-EP4"
                        )
                    }
                }
            }

            // I-PP4: 자식 flowRange 들이 char-level 순서대로 정렬, gap / 겹침 없음 (Domain Model Spec §5.3)
            // 인접 EphemeralPage 의 (endParaIndex, endCharInPara) == 다음 EphemeralPage 의
            // (startParaIndex, startCharInPara). 사전적 비교 기반.
            for (i in 1 until children.size) {
                val prev = children[i - 1].flowRange
                val curr = children[i].flowRange
                if (prev.endParaIndex != curr.startParaIndex ||
                    prev.endCharInPara != curr.startCharInPara
                ) {
                    throw DomainInvariantViolation(
                        message = "Invariant I-PP4 violation: " +
                            "EphemeralPage flowRanges have gap or overlap at char-level " +
                            "(parent=${page.id.raw}, " +
                            "between child[${i - 1}]=${children[i - 1].id.raw} " +
                            "(end=(${prev.endParaIndex}, ${prev.endCharInPara})) " +
                            "and child[$i]=${children[i].id.raw} " +
                            "(start=(${curr.startParaIndex}, ${curr.startCharInPara})))",
                        invariantId = "I-PP4"
                    )
                }
            }

            // I-PP3: 부모 표시 범위 ∪ 자식 flowRange 합집합 = parent flow [(0,0), (size,0)) cover.
            // - 자식 0 개 → flow.paragraphs 전체가 PermanentPage 본체에서 처리됨 (cover 만족)
            // - 자식 1 개 이상 → 마지막 자식 end == (parentParagraphsSize, 0) 만 검사한다.
            //   첫 자식 start 는 부모 자신의 표시 경계(fit 경계 — 측정 산출물, 모델 비저장)에서
            //   시작하며, 그 접합의 정확성은 LayoutEngine 소관 (Auto-Creation 런타임 보장 + 통합
            //   가드). 첫 자식 start 의 유효 구간 [(0,0), (size,0)] 은 I-EP3(사전순) + I-EP4(범위)
            //   + I-PP4(인접 연속) + 본 검사(last end) 의 결합이 함의하므로 별도 검사를 두지
            //   않는다 — 위반 시 실제로 위반된 원인 불변식 (I-EP3/I-EP4/I-PP4) 의 ID 로 보고되는
            //   것이 정확한 진단이다.
            if (children.isNotEmpty()) {
                val lastRange = children.last().flowRange
                val coverEndOk = lastRange.endParaIndex == parentParagraphsSize &&
                    lastRange.endCharInPara == 0
                if (!coverEndOk) {
                    throw DomainInvariantViolation(
                        message = "Invariant I-PP3 violation: " +
                            "last EphemeralPage.flowRange does not reach end of parent flow " +
                            "(parent=${page.id.raw}, parent.paragraphs.size=$parentParagraphsSize, " +
                            "lastEnd=(${lastRange.endParaIndex}, ${lastRange.endCharInPara}))",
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
        // identity-based map: java.util.IdentityHashMap 사용 (JVM 표준, Domain Layer 순수성 OK)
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

    /**
     * I-TF4: 각 [Paragraph] 인스턴스가 정확히 1 개의 [TextFlow.paragraphs] 안에만 등장
     * (spec §5.5).
     *
     * 인스턴스 identity (`===`) 기반 검증 — [java.util.IdentityHashMap] 으로 Paragraph 객체
     * 동일성 (`==` 의 referential equality) 만 비교. 동일 [ParagraphId] 인 다른 인스턴스는
     * 본 invariant 통과 (별도 I-D7 위반 — Document-level ParagraphId 유일성).
     *
     * I-TF1 (TextFlow 단일 owner) 통과 후 검증되므로, 본 invariant 의 위반은 한 PermanentPage
     * 안 두 paragraph slot 또는 두 PermanentPage 의 두 TextFlow 가 같은 Paragraph 인스턴스를
     * share 하는 케이스를 catch 합니다.
     */
    private fun validateTF4ParagraphSingleOwner(document: Document) {
        // identity-based map: java.util.IdentityHashMap 사용 (JVM 표준, Domain Layer 순수성 OK)
        val seen = java.util.IdentityHashMap<Paragraph, PageId>()
        for (page in document.pages) {
            if (page !is PermanentPage) continue
            for (para in page.flow.paragraphs) {
                val previousOwner = seen[para]
                if (previousOwner != null) {
                    throw DomainInvariantViolation(
                        message = "Invariant I-TF4 violation: " +
                            "Paragraph instance shared by multiple TextFlows " +
                            "(paragraph=${para.id.raw}, owners: ${previousOwner.raw}, ${page.id.raw})",
                        invariantId = "I-TF4"
                    )
                }
                seen[para] = page.id
            }
        }
    }
}
