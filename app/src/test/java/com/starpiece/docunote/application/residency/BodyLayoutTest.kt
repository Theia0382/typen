package com.starpiece.docunote.application.residency

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.createPermanentPage
import com.starpiece.docunote.domain.document.body.BodyKeys
import com.starpiece.docunote.domain.document.body.LodFactory
import com.starpiece.docunote.domain.document.body.StrokeBody
import com.starpiece.docunote.domain.document.body.StrokeBodyKey
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Test

/**
 * 원본 구성 — 페이지 id 순서와 페이지별 원본 키 집합이 같으면 같은 구성이고, 앞 구성과 overlay 목록이 같은 인스턴스인
 * 페이지는 키 집합을 재사용한다.
 */
class BodyLayoutTest {

    private val keys = BodyKeys.interner()
    private val k0 = keys.stroke("k0")
    private val k1 = keys.stroke("k1")
    private val p0 = page("p0", k0)
    private val p1 = page("p1", k1)
    private val documentId = DocumentId.generate()

    @Test
    fun sameOverlayList_reusesTheKeySet_andIsTheSameLayout() {
        val before = BodyLayout.of(document(p0, p1), null)

        // 텍스트만 바뀐 p1 — overlay 목록 인스턴스가 같다.
        val p1Edited = PermanentPage(id = p1.id, pageSettings = p1.pageSettings, overlays = p1.overlays, flow = createPermanentPage("edited").flow)
        val after = BodyLayout.of(document(p0, p1Edited), before)

        assertThat(after).isEqualTo(before)
        assertThat(after.pages[1].keys).isSameInstanceAs(before.pages[1].keys)
    }

    @Test
    fun newOverlayListWithTheSameKeys_isTheSameLayout_withAFreshKeySet() {
        val before = BodyLayout.of(document(p0, p1), null)

        val p1Copied = PermanentPage(id = p1.id, pageSettings = p1.pageSettings, overlays = ArrayList(p1.overlays), flow = p1.flow)
        val after = BodyLayout.of(document(p0, p1Copied), before)

        assertThat(after).isEqualTo(before)
        assertThat(after.pages[1].keys).isNotSameInstanceAs(before.pages[1].keys)
        assertThat(after.pages[1].keys).containsExactly(k1)
    }

    @Test
    fun aDifferentKeyOnAPage_isADifferentLayout() {
        val before = BodyLayout.of(document(p0, p1), null)

        val p1WithK2 = PermanentPage(
            id = p1.id, pageSettings = p1.pageSettings, overlays = p1.overlays + stroke("p1-k2", keys.stroke("k2")), flow = p1.flow,
        )
        val after = BodyLayout.of(document(p0, p1WithK2), before)

        assertThat(after).isNotEqualTo(before)
    }

    @Test
    fun aChangedPageOrder_isADifferentLayout() {
        val before = BodyLayout.of(document(p0, p1), null)

        val after = BodyLayout.of(document(p1, p0), before)

        assertThat(after).isNotEqualTo(before)
        assertThat(after.pages.map { it.id }).containsExactly(p1.id, p0.id).inOrder()
    }

    private fun document(vararg pages: PermanentPage) = Document(id = documentId, pages = pages.toList())

    private fun page(name: String, vararg strokeKeys: StrokeBodyKey): PermanentPage {
        val base = createPermanentPage(name)
        val overlays = strokeKeys.mapIndexed { i, key -> stroke("$name-$i", key) }
        return PermanentPage(id = base.id, pageSettings = base.pageSettings, overlays = overlays, flow = base.flow)
    }

    private fun stroke(id: String, key: StrokeBodyKey) = StrokeElement(
        id = ElementId(id),
        bounds = RectEMU(0, 0, 10, 10),
        zOrder = 0,
        penType = PenType.PEN,
        color = 0,
        baseWidth = 2f,
        body = key,
        lod = LodFactory.strokeLod(BODY),
    )

    private companion object {
        val BODY = StrokeBody(listOf(StrokePoint(0, 0, 0.5f, 0), StrokePoint(5, 5, 0.5f, 8)))
    }
}
