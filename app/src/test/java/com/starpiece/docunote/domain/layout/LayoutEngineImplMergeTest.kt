package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.exception.MergeFailureException
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Assert.assertThrows
import org.junit.Test
import com.starpiece.docunote.testStroke

/**
 *   — `LayoutEngineImpl.merge` 6-step atomic transaction 자체 검증 단위 테스트.
 *
 * # 책임 ( 영역 — 자체 검증 한정)
 *
 * 본 테스트는  산출 (LayoutEngineImpl.merge 본문 + helper) 의 **기본 정상 동작 자체 검증**
 * 만 수행한다. 본격 시나리오 매트릭스 (Merge 6 시나리오 + 통합 5 시나리오 + Pre-condition 검증
 * 등) 는 **** 영역 (`LayoutEngineMergeTest.kt` + `SplitMergeFixtures.kt` — Planning §3.4.3).
 *
 * # 검증 매트릭스 ( 자체 검증 — 11 케이스)
 *
 * | # | 시나리오 | 검증 항목 |
 * |---|---------|----------|
 * | 1 | 단순 merge (자식 0 / overlay 0) | merge 성공 + combinedAnchor.paragraphs 결합 + merged 제거 |
 * | 2 | combinedAnchor.id 보존 (D11) | combinedAnchor.id == anchor.id |
 * | 3 | combinedAnchor.pageSettings 가 anchor 우선 (D11) | combinedAnchor.pageSettings == anchor.pageSettings |
 * | 4 | merged 인스턴스 제거 | resultDocument.pages 안에 merged.id 없음 |
 * | 5 | overlay 평행 이동 (D6 — translatedY) | merged 측 overlay 의 bounds.top 이 deltaY 만큼 이동 |
 * | 6 | Pre-condition: anchor 미발견 → MergeFailureException | exception throw + cause exception 확인 |
 * | 7 | Pre-condition: 비인접 → MergeFailureException | 사이에 다른 PermanentPage 가 있으면 throw |
 * | 8 | atomic 보장 — 실패 시 외부 Document 영향 0 | catch 후 외부 Document 인스턴스 보존 |
 * | 9 | Pre-condition: anchor / merged 가 동일 PageId | exception throw |
 * | 10 | Pre-condition: anchor 가 EphemeralPage | exception throw ("is not PermanentPage") |
 * | 11 | merge staged 사후조건 오라벨 (`validateMergeInvariants`) | 3 건 중 combinedAnchor 부재 1 건이 `invariantId == "I-LE2"` (Document 관계 invariant I-PP3 과 별개 namespace) |
 *
 * # 본 영역 외 ( 영역)
 *
 * - 자식 EphemeralPage chain 결합 (anchor.children + merged.children) 시각 검증
 * - merged 자식의 pageSettings 교체 (R3 /  surgical fix) 시각 검증
 * - PageSettings 충돌 (anchor != merged.pageSettings) 정밀 시각 검증
 * - Merge 후 cascading reflow 의 자식 chain 재산출 시각 검증
 * - SplitMergeFixtures  신규 객체 + 통합 시나리오
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0 — Mock [ITextMeasurement] / Mock [ILineBreaker] 만 사용.
 */
class LayoutEngineImplMergeTest {

    // =============================================================
    // Helper: 엔진 / fixture 생성
    // =============================================================

    private fun newEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(),
        cacheConfig = LayoutCacheConfig.default()
    )

    private fun runWith(text: String): Run = Run(
        id = RunId.generate(),
        text = text,
        format = TextFormat()
    )

    private fun paragraphWith(text: String): Paragraph = Paragraph(
        id = ParagraphId.generate(),
        format = ParagraphFormat(),
        runs = listOf(runWith(text))
    )

    /**
     * 큰 PageSettings — single line 모든 paragraph 가 fit (cascading reflow Step 9 가 자식
     * EphemeralPage 자동 생성하지 않도록). MockSingleLineBreaker 의 lineHeight = 50,000 EMU.
     *
     * heightEmu = 1,000,000 — 모든 paragraph fit 보장 + Test 5 의 translated overlay 좌표가
     * MAX_EMU_COORDINATE (100,000,000) 안에 들어가도록.
     */
    private fun largePageSettings(): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = 10_000_000L, heightEmu = 1_000_000L),
        margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
    )

    /**
     * StrokeElement overlay 생성 helper.
     */
    private fun overlayAt(
        bounds: RectEMU,
        id: ElementId = ElementId.generate(),
        zOrder: Int = 0
    ): StrokeElement = testStroke(
        id = id,
        bounds = bounds,
        zOrder = zOrder,
        penType = PenType.PEN,
        color = 0xFF000000.toInt(),
        baseWidth = 2.0f,
        points = listOf(
            StrokePoint(x = bounds.left, y = bounds.top, pressure = 0.5f, timestamp = 0L),
            StrokePoint(x = bounds.right, y = bounds.bottom, pressure = 0.5f, timestamp = 1L)
        )
    )

    /**
     * 두 인접한 PermanentPage fixture (anchor + merged, 자식 0, overlay 0).
     */
    private fun fixtureTwoAdjacentPermanents(
        anchorParagraphs: List<Paragraph> = listOf(
            paragraphWith("anchor-p0"),
            paragraphWith("anchor-p1")
        ),
        mergedParagraphs: List<Paragraph> = listOf(
            paragraphWith("merged-p0"),
            paragraphWith("merged-p1")
        ),
        anchorOverlays: List<StrokeElement> = emptyList(),
        mergedOverlays: List<StrokeElement> = emptyList(),
        anchorPageSettings: PageSettings = largePageSettings(),
        mergedPageSettings: PageSettings = largePageSettings()
    ): Document {
        val anchor = PermanentPage(
            id = PageId.generate(),
            pageSettings = anchorPageSettings,
            overlays = anchorOverlays,
            flow = TextFlow(anchorParagraphs),
            ephemeralPageIds = emptyList()
        )
        val merged = PermanentPage(
            id = PageId.generate(),
            pageSettings = mergedPageSettings,
            overlays = mergedOverlays,
            flow = TextFlow(mergedParagraphs),
            ephemeralPageIds = emptyList()
        )
        return Document(
            id = DocumentId.generate(),
            pages = listOf(anchor, merged),
            metadata = null
        )
    }

    // =============================================================
    // Test 1 — 단순 merge (자식 0 / overlay 0)
    // =============================================================

    @Test
    fun `simple merge combines anchor and merged paragraphs into combinedAnchor`() {
        val engine = newEngine()
        val originalDocument = fixtureTwoAdjacentPermanents()
        val anchor = originalDocument.pages[0] as PermanentPage
        val merged = originalDocument.pages[1] as PermanentPage

        val resultDocument = engine.merge(
            document = originalDocument,
            anchorPermanentPageId = anchor.id,
            mergedPermanentPageId = merged.id
        )

        // 결과 Document 안 PermanentPage 가 정확히 1 개 (combinedAnchor)
        val permanentPages = resultDocument.pages.filterIsInstance<PermanentPage>()
        assertThat(permanentPages).hasSize(1)

        val combinedAnchor = permanentPages[0]
        // paragraph 결합 (anchor.paragraphs + merged.paragraphs)
        assertThat(combinedAnchor.flow.paragraphs).hasSize(4)
        assertThat(combinedAnchor.flow.paragraphs[0]).isSameInstanceAs(anchor.flow.paragraphs[0])
        assertThat(combinedAnchor.flow.paragraphs[1]).isSameInstanceAs(anchor.flow.paragraphs[1])
        assertThat(combinedAnchor.flow.paragraphs[2]).isSameInstanceAs(merged.flow.paragraphs[0])
        assertThat(combinedAnchor.flow.paragraphs[3]).isSameInstanceAs(merged.flow.paragraphs[1])
    }

    // =============================================================
    // Test 2 — combinedAnchor.id 보존 (D11)
    // =============================================================

    @Test
    fun `merge preserves anchor PageId for combinedAnchor (D11)`() {
        val engine = newEngine()
        val originalDocument = fixtureTwoAdjacentPermanents()
        val anchor = originalDocument.pages[0] as PermanentPage
        val merged = originalDocument.pages[1] as PermanentPage

        val resultDocument = engine.merge(
            document = originalDocument,
            anchorPermanentPageId = anchor.id,
            mergedPermanentPageId = merged.id
        )

        // combinedAnchor 의 PageId == anchor.id
        assertThat(resultDocument.pages.any { it.id == anchor.id }).isTrue()
    }

    // =============================================================
    // Test 3 — combinedAnchor.pageSettings 가 anchor 우선 (D11)
    // =============================================================

    @Test
    fun `merge preserves anchor pageSettings as combinedAnchor pageSettings (D11)`() {
        val engine = newEngine()
        // anchor 와 merged 의 pageSettings 가 다름
        val anchorSettings = largePageSettings()
        val mergedSettings = PageSettings(
            pageSize = PageSize(widthEmu = 5_328_000L, heightEmu = 7_560_000L),  // A5
            margins = PageMargins(top = 100L, right = 100L, bottom = 100L, left = 100L)
        )
        val originalDocument = fixtureTwoAdjacentPermanents(
            anchorPageSettings = anchorSettings,
            mergedPageSettings = mergedSettings
        )
        val anchor = originalDocument.pages[0] as PermanentPage
        val merged = originalDocument.pages[1] as PermanentPage

        val resultDocument = engine.merge(
            document = originalDocument,
            anchorPermanentPageId = anchor.id,
            mergedPermanentPageId = merged.id
        )

        val combinedAnchor = resultDocument.pages.first { it.id == anchor.id } as PermanentPage
        // combinedAnchor.pageSettings == anchor.pageSettings (D11)
        assertThat(combinedAnchor.pageSettings).isEqualTo(anchorSettings)
        // merged.pageSettings 는 유실
        assertThat(combinedAnchor.pageSettings).isNotEqualTo(mergedSettings)
    }

    // =============================================================
    // Test 4 — merged 인스턴스 제거
    // =============================================================

    @Test
    fun `merge removes merged PermanentPage instance from Document pages`() {
        val engine = newEngine()
        val originalDocument = fixtureTwoAdjacentPermanents()
        val anchor = originalDocument.pages[0] as PermanentPage
        val merged = originalDocument.pages[1] as PermanentPage

        val resultDocument = engine.merge(
            document = originalDocument,
            anchorPermanentPageId = anchor.id,
            mergedPermanentPageId = merged.id
        )

        // resultDocument.pages 안에 merged.id 없음
        assertThat(resultDocument.pages.any { it.id == merged.id }).isFalse()
    }

    // =============================================================
    // Test 5 — overlay 평행 이동 (D6 — translatedY)
    // =============================================================

    @Test
    fun `merge translates merged overlays by deltaY into combinedAnchor coordinates (D6)`() {
        val engine = newEngine()
        // merged 측 overlay (Page-local 좌표 — top=10000, bottom=20000)
        val mergedOverlay = overlayAt(RectEMU(left = 100, top = 10_000, right = 200, bottom = 20_000))
        val originalDocument = fixtureTwoAdjacentPermanents(
            mergedOverlays = listOf(mergedOverlay)
        )
        val anchor = originalDocument.pages[0] as PermanentPage
        val merged = originalDocument.pages[1] as PermanentPage

        // Step 1 의 deltaY = anchor.pageSize.heightEmu (자식 0) = 100,000,000
        val expectedDeltaY = anchor.pageSettings.pageSize.heightEmu

        val resultDocument = engine.merge(
            document = originalDocument,
            anchorPermanentPageId = anchor.id,
            mergedPermanentPageId = merged.id
        )

        val combinedAnchor = resultDocument.pages.first { it.id == anchor.id } as PermanentPage
        // overlay 가 combinedAnchor.overlays 에 결합 (anchor.overlays + translatedMergedOverlays)
        assertThat(combinedAnchor.overlays).hasSize(1)
        val translatedOverlay = combinedAnchor.overlays[0] as StrokeElement
        assertThat(translatedOverlay.id).isEqualTo(mergedOverlay.id)
        // bounds.top / bottom 이 deltaY 만큼 이동
        assertThat(translatedOverlay.bounds.top.toLong()).isEqualTo(10_000L + expectedDeltaY)
        assertThat(translatedOverlay.bounds.bottom.toLong()).isEqualTo(20_000L + expectedDeltaY)
    }

    // =============================================================
    // Test 6 — Pre-condition: anchor 미발견 → MergeFailureException
    // =============================================================

    @Test
    fun `merge throws MergeFailureException when anchor PageId not found`() {
        val engine = newEngine()
        val originalDocument = fixtureTwoAdjacentPermanents()
        val merged = originalDocument.pages[1] as PermanentPage
        val nonExistentAnchorId = PageId.generate()

        val exception = assertThrows(MergeFailureException::class.java) {
            engine.merge(
                document = originalDocument,
                anchorPermanentPageId = nonExistentAnchorId,
                mergedPermanentPageId = merged.id
            )
        }
        assertThat(exception.message).contains("anchor PageId=${nonExistentAnchorId.raw}")
        assertThat(exception.message).contains("not found")
    }

    // =============================================================
    // Test 7 — Pre-condition: 비인접 → MergeFailureException
    // =============================================================

    @Test
    fun `merge throws MergeFailureException when anchor and merged are not adjacent`() {
        val engine = newEngine()
        // 3 PermanentPages — anchor / middle / merged (사이에 middle PermanentPage 가 있음 → 비인접)
        val anchor = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(listOf(paragraphWith("anchor-p0"))),
            ephemeralPageIds = emptyList()
        )
        val middle = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(listOf(paragraphWith("middle-p0"))),
            ephemeralPageIds = emptyList()
        )
        val merged = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(listOf(paragraphWith("merged-p0"))),
            ephemeralPageIds = emptyList()
        )
        val originalDocument = Document(
            id = DocumentId.generate(),
            pages = listOf(anchor, middle, merged),
            metadata = null
        )

        val exception = assertThrows(MergeFailureException::class.java) {
            engine.merge(
                document = originalDocument,
                anchorPermanentPageId = anchor.id,
                mergedPermanentPageId = merged.id
            )
        }
        assertThat(exception.message).contains("not adjacent")
    }

    // =============================================================
    // Test 8 — atomic 보장 — 실패 시 외부 Document 영향 0
    // =============================================================

    @Test
    fun `merge atomic guarantee — failure preserves external Document instance`() {
        val engine = newEngine()
        val originalDocument = fixtureTwoAdjacentPermanents()
        val originalPagesSize = originalDocument.pages.size
        val originalPageIds = originalDocument.pages.map { it.id }.toList()
        val merged = originalDocument.pages[1] as PermanentPage
        val nonExistentAnchorId = PageId.generate()

        try {
            engine.merge(
                document = originalDocument,
                anchorPermanentPageId = nonExistentAnchorId,
                mergedPermanentPageId = merged.id
            )
        } catch (_: MergeFailureException) {
            // expected
        }

        // 외부 Document 인스턴스의 pages list 는 그대로 (atomic 보장)
        assertThat(originalDocument.pages.size).isEqualTo(originalPagesSize)
        assertThat(originalDocument.pages.map { it.id }).isEqualTo(originalPageIds)
    }

    // =============================================================
    // Test 9 — Pre-condition: anchor / merged 가 동일 PageId → MergeFailureException
    // =============================================================

    @Test
    fun `merge throws MergeFailureException when anchor and merged are the same PageId`() {
        val engine = newEngine()
        val originalDocument = fixtureTwoAdjacentPermanents()
        val anchor = originalDocument.pages[0] as PermanentPage

        val exception = assertThrows(MergeFailureException::class.java) {
            engine.merge(
                document = originalDocument,
                anchorPermanentPageId = anchor.id,
                mergedPermanentPageId = anchor.id              // 동일 PageId
            )
        }
        assertThat(exception.message).contains("same PageId")
    }

    // =============================================================
    // Test 10 — Pre-condition: anchor 가 EphemeralPage → MergeFailureException
    // =============================================================

    @Test
    fun `merge throws MergeFailureException when anchor PageId is EphemeralPage`() {
        val engine = newEngine()
        // EphemeralPage 를 anchor 자리에 시도 → Pre-condition 거부
        val parent = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(listOf(paragraphWith("p0"), paragraphWith("p1"))),
            ephemeralPageIds = emptyList()
        )
        val ephemeral = EphemeralPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(0, 0, 1, 0)
        )
        // Note: ephemeral 가 parent.ephemeralPageIds 에 등록되지 않으면 I-D3 위반이지만,
        // 본 테스트는 Pre-condition 검증 목적 — DocumentValidator 호출 전 Pre-condition 에서 throw.
        // 다만 Document 생성 시점 invariant 위반은 발생 안 함 (init 검증은 자체 invariant 만).
        val merged = PermanentPage(
            id = PageId.generate(),
            pageSettings = largePageSettings(),
            overlays = emptyList(),
            flow = TextFlow(listOf(paragraphWith("merged-p0"))),
            ephemeralPageIds = emptyList()
        )
        val originalDocument = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, ephemeral, merged),
            metadata = null
        )

        val exception = assertThrows(MergeFailureException::class.java) {
            engine.merge(
                document = originalDocument,
                anchorPermanentPageId = ephemeral.id,         // EphemeralPage 시도
                mergedPermanentPageId = merged.id
            )
        }
        assertThat(exception.message).contains("is not PermanentPage")
    }

    // =============================================================
    // Test 11 — merge staged 사후조건 오라벨 (invariantId == "I-LE2")
    // =============================================================

    /**
     * `validateMergeInvariants` 의 자체 검증 3건(combinedAnchor 존재 / PermanentPage 타입 /
     * merged 제거) 가운데 **combinedAnchor 부재 1건**이 `invariantId = "I-LE2"` 로 보고함을
     * 검증합니다 (나머지 2건은 미가드).
     *
     * 정상 [merge] 호출로는 도달하지 않는 방어적 자체 검증입니다 (staged 빌드가 항상
     * combinedAnchorId 를 포함하고 merged.id 를 제외하도록 구성) — private helper 를
     * reflection 으로 직접 구동해 조건을 유도합니다 ([DocumentValidatorTest] 의 I-TF4
     * reflection 선례와 동일 기법). 이 계약을 단언하는 가드는 본 케이스가 신설되기 전까지
     * 0 건이었습니다.
     */
    @Test
    fun `validateMergeInvariants reports I-LE2 when combinedAnchor missing from staged Document`() {
        val engine = newEngine()
        val stagedDocument = Document(id = DocumentId.generate(), pages = emptyList(), metadata = null)
        val missingAnchorId = PageId.generate()
        val removedMergedId = PageId.generate()

        // PageId 는 @JvmInline value class — JVM erasure 는 파라미터를 String 으로 평탄화하고
        // 메서드명에 hash suffix 를 덧붙인다 (name mangling). suffix 는 컴파일러 구현 세부라
        // 하드코딩하지 않고 이름 prefix 로 declaredMethods 를 검색한다.
        val method = LayoutEngineImpl::class.java.declaredMethods
            .single { it.name.startsWith("validateMergeInvariants") }
        method.isAccessible = true

        val invocationException = assertThrows(java.lang.reflect.InvocationTargetException::class.java) {
            method.invoke(engine, stagedDocument, missingAnchorId.raw, removedMergedId.raw)
        }

        val cause = invocationException.cause
        assertThat(cause).isInstanceOf(DomainInvariantViolation::class.java)
        assertThat((cause as DomainInvariantViolation).invariantId).isEqualTo("I-LE2")
    }
}
