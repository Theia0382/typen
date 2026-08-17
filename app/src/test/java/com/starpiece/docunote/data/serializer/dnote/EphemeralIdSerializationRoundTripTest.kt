package com.starpiece.docunote.data.serializer.dnote

import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/**
 * 오버플로 자식 [com.starpiece.docunote.domain.document.model.EphemeralPage] id 안정화가
 * `.dnote` 직렬화 round-trip 을 거쳐도 성립하는지 확인하는 흡수 검증 가드 — 순수 JVM.
 *
 * 자식 chain 길이가 불변인 두 reflow 를 각각 저장하면, 순번 재사용(pool = 로드된 문서 자신의
 * 기존 `ephemeralPageIds`) 아래 연속 저장본의 자식 id 가 동일해야 한다 — id 안정성이 인메모리
 * 상태를 넘어 저장본까지 전파됨을 봉인한다.
 *
 * legacy 진입점 [LayoutEngineImpl.calculateLayout] (`Document` 인자 없이 `getPages()` 를
 * 조회하는 구 호출자를 위한 wrapper) 도 동일한 [LayoutEngineImpl.layoutDocument] 를 경유하므로,
 * 로드 직후 이 legacy 경로를 타도 로드된 문서의 기존 자식 id 를 그대로 재사용해야 한다 — 두
 * 진입 경로(`layoutDocument` 직접 호출 vs `calculateLayout` legacy wrapper) 사이의 id 갈림이
 * 없음을 함께 확인한다.
 */
class EphemeralIdSerializationRoundTripTest {

    private val serializer = DnoteDocumentSerializer()

    private fun newEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L),
        cacheConfig = LayoutCacheConfig.default()
    )

    /** 10 paragraphs / 4-fit — 오버플로 자식 chain 이 결정론으로 형성되는 1-페이지 문서. */
    private fun overflowingDocument(): Pair<Document, PageId> {
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 200_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..10).map { LayoutEngineV2Fixtures.paragraph(text = "P$it") }
        )
        return LayoutEngineV2Fixtures.document(pages = listOf(page)) to page.id
    }

    private fun roundTrip(document: Document): Document {
        val out = ByteArrayOutputStream()
        serializer.serialize(document, out)
        return serializer.deserialize(ByteArrayInputStream(out.toByteArray()))
    }

    @Test
    fun `T-P4 - reflow 후 연속 저장본 2개의 ephemeral PageId 는 직렬화 round-trip 을 거쳐도 동일하다`() {
        val engine = newEngine()
        val (doc, pageId) = overflowingDocument()
        val page = doc.pages.first { it.id == pageId }

        // 1차 reflow + 저장 + 로드.
        val reflowed1 = engine.applyTextFlowChange(doc, setOf(page.id), emptySet())
        val savedParent1 = reflowed1.pages.first { it.id == page.id } as PermanentPage
        val restored1 = roundTrip(reflowed1)
        val restoredParent1 = restored1.pages.first { it.id == page.id } as PermanentPage

        assertWithMessage("직렬화 round-trip — 저장 전후 자식 id 리스트가 보존돼야 한다")
            .that(restoredParent1.ephemeralPageIds).isEqualTo(savedParent1.ephemeralPageIds)

        // 2차 reflow(로드된 문서에 재적용 — chain 길이 불변) + 저장 + 로드.
        val reflowed2 = engine.applyTextFlowChange(restored1, setOf(page.id), emptySet())
        val reflowedParent2 = reflowed2.pages.first { it.id == page.id } as PermanentPage
        assertWithMessage("전제 — 2차 reflow 도 자식 chain 길이가 불변이어야 한다(흡수 조건)")
            .that(reflowedParent2.ephemeralPageIds).hasSize(savedParent1.ephemeralPageIds.size)
        val restored2 = roundTrip(reflowed2)
        val restoredParent2 = restored2.pages.first { it.id == page.id } as PermanentPage

        assertWithMessage(
            "연속 저장본 2개 — 로드 후 재reflow 를 거쳐도 자식 ephemeral PageId 가 동일해야 한다"
        ).that(restoredParent2.ephemeralPageIds).isEqualTo(restoredParent1.ephemeralPageIds)
    }

    /**
     * legacy 진입점 확인은 독립 leg 로 둔다 — 같은 @Test 안 후행 단언으로 두면 앞 단언이 먼저
     * 실패할 때 이 경로가 아예 실행되지 않아 독립 RED/GREEN 관측이 불가능하다 (R3).
     */
    @Test
    fun `T-P4b - 로드 직후 legacy calculateLayout 경로도 로드된 문서의 자식 id 를 재사용한다`() {
        val engine = newEngine()
        val (doc, pageId) = overflowingDocument()

        val reflowed = engine.applyTextFlowChange(doc, setOf(pageId), emptySet())
        val restored = roundTrip(reflowed)
        val restoredParent = restored.pages.first { it.id == pageId } as PermanentPage
        assertWithMessage("전제 — 로드된 문서가 자식 chain 을 보유해야 본 leg 이 공허하지 않다")
            .that(restoredParent.ephemeralPageIds).isNotEmpty()

        @Suppress("DEPRECATION")
        engine.calculateLayout(restored)
        @Suppress("DEPRECATION")
        val legacyParent = engine.getPages().first { it.id == pageId } as PermanentPage

        assertWithMessage(
            "로드 직후 legacy calculateLayout 경로도 동일 layoutDocument 를 경유하므로 로드된 " +
                "문서의 기존 자식 id 를 그대로 재사용해야 한다(id 갈림 없음)"
        ).that(legacyParent.ephemeralPageIds).isEqualTo(restoredParent.ephemeralPageIds)
    }
}
