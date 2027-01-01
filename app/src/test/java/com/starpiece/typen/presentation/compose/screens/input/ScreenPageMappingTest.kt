package com.starpiece.typen.presentation.compose.screens.input

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.viewport.TransformState
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.core.rendering.ViewportManagerImpl
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.PointEMU
import org.junit.Test
import com.starpiece.typen.document.Px

/**
 * [ScreenPageMapping] 이 문서 · 배율 · pivot 을 변환마다 제자리에 넘기는지 잰다. pivot X 와 Y 는 같은 `() -> Float` 라 맞바꿔도
 * 컴파일되고, pivot 이 (0, 0) 인 하네스로는 드러나지 않는다 — 여기서는 두 값이 다르다.
 *
 * 실 [ViewportManagerImpl](상하 넘김)에 A5 두 장(419.53 × 595.28 px, 여백 0)을 dpi 72(1 px = 12,700 EMU)로 놓는다. 배율 2, 이동 0,
 * pivot (300, 100) px 이면 content = (screen − pivot × (1 − 2)) ÷ 2 = (screen + pivot) ÷ 2 다. 화면 (100, 50) 은 content (200, 75) px =
 * (2,540,000, 952,500) EMU 다. pivot 이 뒤바뀌면 (100, 175) px 가 된다. 둘째 장은 높이 7,560,000 + 간격 54,000 = 7,614,000 EMU 에서
 * 시작한다. 환산 반올림은 1 EMU 까지 허용한다.
 */
class ScreenPageMappingTest : BaseTest() {

    private val first = PageId.generate()
    private val second = PageId.generate()
    private val document = documentOf(listOf(first, second))
    private val screen = PointPx(Px(100f), Px(50f))

    private var current = document
    private var transform = TransformState(scale = 2f)
    private val mapping = ScreenPageMapping(
        documentProvider = { current },
        resolver = ViewportManagerImpl(PageFlowAxis.VERTICAL),
        transformStateProvider = { transform },
        originXProvider = { Px(300f) },
        originYProvider = { Px(100f) },
        dpi = 72f
    )

    @Test
    fun `화면 점을 페이지 · 소유 페이지 · 문서 전체 좌표로 옮긴다`() {
        val hit = mapping.pageLocalAt(screen)!!
        assertThat(hit.pageId).isEqualTo(first)
        assertNear(hit.point, 2_540_000L, 952_500L)
        // 둘째 장 기준 — 952,500 − 7,614,000. 페이지 위쪽이라 음수 그대로다.
        assertNear(mapping.ownerLocalAt(screen, second)!!, 2_540_000L, -6_661_500L)
        assertNear(mapping.contentGlobalAt(screen)!!, 2_540_000L, 952_500L)
    }

    @Test
    fun `페이지 점을 화면과 문서 전체 좌표로 옮긴다`() {
        val px = mapping.screenPxOf(first, PointEMU(Emu(2_540_000L), Emu(952_500L)))!!
        assertThat(px.x.value).isWithin(0.01f).of(100f)
        assertThat(px.y.value).isWithin(0.01f).of(50f)
        assertNear(mapping.contentGlobalOf(second, PointEMU(Emu(10L), Emu(20L))), 10L, 7_614_020L)
        assertNear(mapping.originDelta(first, second)!!, 0L, -7_614_000L)
        assertNear(mapping.originDelta(second, first)!!, 0L, 7_614_000L)
    }

    @Test
    fun `문서 전체 좌표의 점이 놓인 페이지는 확대 · 이동과 무관하다`() {
        assertThat(mapping.pageBandOf(PointEMU(Emu(2_540_000L), Emu(952_500L)))).isEqualTo(first)
        assertThat(mapping.pageBandOf(PointEMU(Emu(2_540_000L), Emu(8_000_000L)))).isEqualTo(second)
        // 문서 끝 아래 — 가까운 끝 페이지.
        assertThat(mapping.pageBandOf(PointEMU(Emu(2_540_000L), Emu(90_000_000L)))).isEqualTo(second)
    }

    @Test
    fun `페이지 옆 회색은 밖이고 페이지 안은 밖이 아니다`() {
        // 화면 x 560 → content (560 + 300) ÷ 2 = 430 px. 페이지 폭 419.53 px 밖이다.
        val gray = PointPx(Px(560f), Px(50f))
        assertThat(mapping.isOutsidePageRect(gray, mapping.pageLocalAt(gray)!!)).isTrue()
        assertThat(mapping.isOutsidePageRect(screen, mapping.pageLocalAt(screen)!!)).isFalse()
    }

    @Test
    fun `화면 길이는 부를 때의 배율로 환산한다`() {
        // 24 px ÷ 2 = 12 px = 152,400 EMU, 배율 1 이면 304,800 EMU.
        assertThat(mapping.lengthToEmu(Px(24f))).isEqualTo(Emu(152_400L))
        transform = TransformState(scale = 1f)
        assertThat(mapping.lengthToEmu(Px(24f))).isEqualTo(Emu(304_800L))
    }

    @Test
    fun `문서를 고정한 변환은 문서만 붙들고 배율과 pivot 은 그대로 따른다`() {
        val basisReading = mapping.readingFrom(document)
        val replaced = PageId.generate()
        current = documentOf(listOf(replaced))

        assertThat(mapping.pageLocalAt(screen)!!.pageId).isEqualTo(replaced)
        val hit = basisReading.pageLocalAt(screen)!!
        assertThat(hit.pageId).isEqualTo(first)
        assertNear(hit.point, 2_540_000L, 952_500L)

        // 배율 1 이면 pivot 이 사라져 화면 점이 곧 content 점이다 — (100, 50) px.
        transform = TransformState(scale = 1f)
        assertNear(basisReading.pageLocalAt(screen)!!.point, 1_270_000L, 635_000L)
    }

    private fun assertNear(actual: PointEMU, x: Long, y: Long) {
        assertThat(actual.x.value).isIn(x - 1..x + 1)
        assertThat(actual.y.value).isIn(y - 1..y + 1)
    }

    private fun documentOf(ids: List<PageId>): Document {
        val flow = (Document.createEmpty().pages.first() as PermanentPage).flow
        val pages = ids.map<PageId, Page> { id ->
            PermanentPage(
                id = id,
                pageSettings = PageSettings(pageSize = PageSize.A5, margins = PageMargins(top = Emu(0L), right = Emu(0L), bottom = Emu(0L), left = Emu(0L))),
                overlays = emptyList(),
                flow = flow,
                ephemeralPageIds = emptyList()
            )
        }
        return Document(id = DocumentId.generate(), pages = pages, metadata = null)
    }
}
