package com.starpiece.typen.presentation.compose.screens

import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.Px
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.core.rendering.PageViewport
import org.junit.Test

/**
 * [ViewportPagesReuse] — 같은 페이지 인스턴스 · 같은 원점 · 같은 순서의 새 목록이면 직전 인스턴스를 돌려주고, 하나라도
 * 다르면 새 목록을 돌려준다.
 *
 * 원점은 하네스 기하가 아닌 손으로 고른 리터럴이다(첫 페이지 `(0, 0)`, 둘째 페이지 `(0, 1123)`). 같음 판정은 인스턴스
 * 동일성(`isSameInstanceAs`)으로 잰다 — 돌려준 목록이 직전 인스턴스인지가 콘텐츠 Canvas 재기록 여부를 정하기 때문이다.
 */
class ViewportPagesReuseTest {

    private val firstPage = newPage()
    private val secondPage = newPage()

    @Test
    fun `첫 산출은 받은 목록을 그대로 돌려준다`() {
        val reuse = ViewportPagesReuse()
        val fresh = listOf(PageViewport(firstPage, PointPx(Px(0f), Px(0f))))

        assertWithMessage("첫 산출").that(reuse.reuseIfSame(fresh)).isSameInstanceAs(fresh)
    }

    @Test
    fun `같은 페이지와 원점의 새 목록이면 직전 인스턴스를 돌려준다`() {
        val reuse = ViewportPagesReuse()
        val first = reuse.reuseIfSame(twoPages(secondOrigin = PointPx(Px(0f), Px(1123f))))

        val again = reuse.reuseIfSame(twoPages(secondOrigin = PointPx(Px(0f), Px(1123f))))

        assertWithMessage("같은 내용의 새 목록에는 직전 인스턴스").that(again).isSameInstanceAs(first)
    }

    @Test
    fun `대조 - 같은 내용의 다른 페이지 인스턴스면 새 목록을 돌려준다`() {
        val reuse = ViewportPagesReuse()
        reuse.reuseIfSame(listOf(PageViewport(firstPage, PointPx(Px(0f), Px(0f)))))
        val rebuilt = PermanentPage(
            id = firstPage.id,
            pageSettings = firstPage.pageSettings,
            overlays = firstPage.overlays,
            flow = firstPage.flow,
            ephemeralPageIds = firstPage.ephemeralPageIds
        )
        val fresh = listOf(PageViewport(rebuilt, PointPx(Px(0f), Px(0f))))

        assertWithMessage("페이지 인스턴스가 바뀐 목록").that(reuse.reuseIfSame(fresh)).isSameInstanceAs(fresh)
    }

    @Test
    fun `대조 - 원점 하나가 다르면 새 목록을 돌려준다`() {
        val reuse = ViewportPagesReuse()
        reuse.reuseIfSame(twoPages(secondOrigin = PointPx(Px(0f), Px(1123f))))
        val shifted = twoPages(secondOrigin = PointPx(Px(0f), Px(1124f)))

        assertWithMessage("원점이 다른 목록").that(reuse.reuseIfSame(shifted)).isSameInstanceAs(shifted)
    }

    @Test
    fun `대조 - 페이지가 늘면 새 목록을 돌려주고 그 뒤로는 늘어난 목록을 기준으로 삼는다`() {
        val reuse = ViewportPagesReuse()
        reuse.reuseIfSame(listOf(PageViewport(firstPage, PointPx(Px(0f), Px(0f)))))
        val grown = twoPages(secondOrigin = PointPx(Px(0f), Px(1123f)))

        assertWithMessage("페이지가 늘어난 목록").that(reuse.reuseIfSame(grown)).isSameInstanceAs(grown)
        assertWithMessage("늘어난 목록과 같은 내용의 새 목록")
            .that(reuse.reuseIfSame(twoPages(secondOrigin = PointPx(Px(0f), Px(1123f))))).isSameInstanceAs(grown)
    }

    private fun twoPages(secondOrigin: PointPx): List<PageViewport> = listOf(
        PageViewport(firstPage, PointPx(Px(0f), Px(0f))),
        PageViewport(secondPage, secondOrigin)
    )

    private fun newPage(): PermanentPage = Document.createEmpty().pages.first() as PermanentPage
}
