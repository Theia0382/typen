package com.starpiece.typen.document.model.domain.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.model.FlowRange
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.TextFlow
import org.junit.Test

/**
 * [Page] sealed class 분기 covering 단위 테스트.
 *
 * spec §3.2 의 sealed 분기 (PermanentPage / EphemeralPage) 가 컴파일 타임에 exhaustive
 * 함을 검증합니다. `else` branch 가 없는 `when` 문이 컴파일되어야 합니다.
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class PageSealedTest {

    @Test
    fun `PermanentPage matches PermanentPage branch`() {
        val page: Page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = emptyList()),
            ephemeralPageIds = emptyList()
        )
        val description: String = when (page) {
            is PermanentPage -> "permanent"
            is EphemeralPage -> "ephemeral"
            // sealed exhaustive — else 불필요
        }
        assertThat(description).isEqualTo("permanent")
    }

    @Test
    fun `EphemeralPage matches EphemeralPage branch`() {
        val page: Page = EphemeralPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flowRange = FlowRange(0, 0, 0, 0)
        )
        val description: String = when (page) {
            is PermanentPage -> "permanent"
            is EphemeralPage -> "ephemeral"
        }
        assertThat(description).isEqualTo("ephemeral")
    }

    @Test
    fun `Page hierarchy provides id pageSettings overlays via abstract members`() {
        val pageId = PageId.generate()
        val page: Page = PermanentPage(
            id = pageId,
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = emptyList()),
            ephemeralPageIds = emptyList()
        )
        // Page 추상 멤버 접근 (공통 인터페이스)
        assertThat(page.id).isEqualTo(pageId)
        assertThat(page.pageSettings).isEqualTo(PageSettings.DEFAULT)
        assertThat(page.overlays).isEmpty()
    }
}
