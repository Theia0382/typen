package com.starpiece.docunote.presentation.compose.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import org.junit.Test

/**
 * [resolveTargetPageIdForOverlay] 순수 함수 단위 테스트 — 이미지 삽입 targetPageId 결정 정책
 * (cursor-first + 첫 [com.starpiece.docunote.domain.document.model.PermanentPage] fallback)을
 * Compose 호스팅 없이 직접 검증한다 (255 D2=A — REQ-6 재발 방지 가드).
 *
 * # 순수 JUnit 근거
 *
 * `app/build.gradle.kts:48` 의 `isReturnDefaultValues = true` 로 fallback/null 분기가 호출하는
 * `android.util.Log.w` 는 단위 테스트에서 기본값을 반환한다 — Robolectric 은 불필요하다
 * (같은 파일 선례 [EditorOutcomeMessageTest] — `@RunWith` 없음).
 *
 * # 3분기 계약 — GREEN seal (현행 동작 봉인, RED 축 아님)
 *
 * 1. **cursor-first**: [Cursor.pageId] 가 [com.starpiece.docunote.domain.document.model.Document.pages]
 *    안에 존재하면 그 page 종류(EphemeralPage 포함)와 무관하게 무필터 반환 — 격상 직행 정책의
 *    명시 봉인(255 기전의 정상 진입 조건).
 * 2. **fallback**: cursor.pageId 가 dangling 이면 첫 PermanentPage 로 fallback.
 * 3. **null**: PermanentPage 가 문서에 전혀 없으면 `null`.
 */
class EditorScreenResolveTargetPageIdTest {

    @Test
    fun `cursor pageId pointing at an EphemeralPage is returned unfiltered — promotion-direct entry`() {
        val parent = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(LayoutEngineV2Fixtures.paragraph(text = "Hello")),
            ephemeralPageIds = listOf(PageId.generate())
        )
        val child = LayoutEngineV2Fixtures.ephemeralPage(
            id = parent.ephemeralPageIds[0],
            flowRange = FlowRange(0, 0, 1, 0)
        )
        val document = LayoutEngineV2Fixtures.document(pages = listOf(parent, child))
        val cursor = Cursor(
            pageId = child.id,
            paragraphId = parent.flow.paragraphs[0].id,
            charOffset = 0
        )

        val resolved = resolveTargetPageIdForOverlay(document, cursor)

        assertThat(resolved).isEqualTo(child.id)
    }

    @Test
    fun `dangling cursor pageId falls back to the first PermanentPage`() {
        val parent = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(LayoutEngineV2Fixtures.paragraph(text = "Hello"))
        )
        val document = LayoutEngineV2Fixtures.document(pages = listOf(parent))
        val cursor = Cursor(
            pageId = PageId.generate(),
            paragraphId = parent.flow.paragraphs[0].id,
            charOffset = 0
        )

        val resolved = resolveTargetPageIdForOverlay(document, cursor)

        assertThat(resolved).isEqualTo(parent.id)
    }

    @Test
    fun `no PermanentPage in the document resolves to null`() {
        val document = LayoutEngineV2Fixtures.document(pages = emptyList())
        val cursor = Cursor(
            pageId = PageId.generate(),
            paragraphId = ParagraphId.generate(),
            charOffset = 0
        )

        val resolved = resolveTargetPageIdForOverlay(document, cursor)

        assertThat(resolved).isNull()
    }
}
