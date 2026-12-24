package com.starpiece.typen.presentation.compose.screens.input

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.BaseTest
import com.starpiece.typen.domain.document.model.Document
import com.starpiece.typen.domain.document.model.DocumentId
import com.starpiece.typen.domain.document.model.Page
import com.starpiece.typen.domain.document.model.PageId
import com.starpiece.typen.domain.document.model.PageMargins
import com.starpiece.typen.domain.document.model.PageSettings
import com.starpiece.typen.domain.document.model.PageSize
import com.starpiece.typen.domain.document.model.PermanentPage
import com.starpiece.typen.domain.layout.PageFlowAxis
import com.starpiece.typen.domain.layout.model.PointEMU
import com.starpiece.typen.presentation.rendering.ViewportManagerImpl
import org.junit.Test

/**
 * [PageBandTracker] 가 페이지를 옮기라고 하는 순간 — 포인터의 band 가 **바뀐** 프레임이고, 그 band 가 소유 페이지와 다를 때뿐이다.
 *
 * A5 두 장(여백 0)을 상하로 놓는다. 둘째 장은 높이 7,560,000 + 간격 54,000 = 7,614,000 EMU 에서 시작한다. 원점 차의 환산 반올림은
 * 1 EMU 까지 허용한다.
 */
class PageBandTrackerTest : BaseTest() {

    private val first = PageId.generate()
    private val second = PageId.generate()
    private val document = Document(
        id = DocumentId.generate(),
        pages = listOf(first, second).map<PageId, Page> { id ->
            PermanentPage(
                id = id,
                pageSettings = PageSettings(pageSize = PageSize.A5, margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)),
                overlays = emptyList(),
                flow = (Document.createEmpty().pages.first() as PermanentPage).flow,
                ephemeralPageIds = emptyList()
            )
        },
        metadata = null
    )
    private val mapping = testMapping({ document }, ViewportManagerImpl(PageFlowAxis.VERTICAL), dpi = 72f)
    private val onFirst = PointEMU(1_000_000L, 1_000_000L)
    private val onSecond = PointEMU(1_000_000L, 9_000_000L)

    @Test
    fun `잡은 뒤 첫 프레임에 다른 페이지로 넘어가도 옮긴다`() {
        val (owner, delta) = PageBandTracker(mapping, start = first).switchedTo(onSecond, currentOwner = first)!!
        assertThat(owner).isEqualTo(second)
        assertThat(delta.x).isEqualTo(0L)
        assertThat(delta.y).isIn(-7_614_001L..-7_613_999L)
    }

    @Test
    fun `소유 페이지 밖으로 돌출한 부분을 잡으면 경계를 넘기 전에는 옮기지 않는다`() {
        val tracker = PageBandTracker(mapping, start = second)
        assertThat(tracker.switchedTo(onSecond, currentOwner = first)).isNull()
        // 소유 페이지로 돌아온 것은 옮길 일이 아니다. 거기서 다시 넘어가면 옮긴다.
        assertThat(tracker.switchedTo(onFirst, currentOwner = first)).isNull()
        assertThat(tracker.switchedTo(onSecond, currentOwner = first)?.first).isEqualTo(second)
    }

    @Test
    fun `시작 페이지를 모르면 첫 관측은 기준만 세운다`() {
        val tracker = PageBandTracker(mapping, start = null)
        assertThat(tracker.switchedTo(onSecond, currentOwner = first)).isNull()
        assertThat(tracker.switchedTo(onFirst, currentOwner = second)?.first).isEqualTo(first)
    }
}
