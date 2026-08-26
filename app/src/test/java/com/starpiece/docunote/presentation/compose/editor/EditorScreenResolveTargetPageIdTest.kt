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
 * 2. **fallback**: cursor.pageId 가 dangling 이면 첫 PermanentPage 로 fallback — 선두에 놓인
 *    EphemeralPage 는 건너뛴다 (술어의 타입 필터를 실제로 가르는 배치로 봉인).
 * 3. **null**: PermanentPage 가 문서에 전혀 없으면 `null` — EphemeralPage 만 있는 문서와 빈
 *    문서를 각각 leg 로 둔다.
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
    fun `dangling cursor pageId falls back to the first PermanentPage, skipping EphemeralPages`() {
        // 합성 배치 — pages[0] 이 EphemeralPage 다. 실 문서라면 I-D4(부모 직후 자식 연속 배치)로
        // 나올 수 없는 순서지만, fallback 술어가 `firstOrNull { it is PermanentPage }` 인지 단순
        // `firstOrNull()` 인지를 가르는 유일한 형태이므로 의도적으로 손조립한다
        // ([com.starpiece.docunote.domain.document.model.Document] 는 pages 에 require 가 없다).
        val permanentA = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(LayoutEngineV2Fixtures.paragraph(text = "Hello"))
        )
        val permanentB = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(LayoutEngineV2Fixtures.paragraph(text = "World"))
        )
        val leadingEphemeral = LayoutEngineV2Fixtures.ephemeralPage(
            id = PageId.generate(),
            flowRange = FlowRange(0, 0, 1, 0)
        )
        val document = LayoutEngineV2Fixtures.document(
            pages = listOf(leadingEphemeral, permanentA, permanentB)
        )
        val cursor = Cursor(
            pageId = PageId.generate(),
            paragraphId = permanentA.flow.paragraphs[0].id,
            charOffset = 0
        )

        val resolved = resolveTargetPageIdForOverlay(document, cursor)

        assertThat(resolved).isEqualTo(permanentA.id)
        // 타입 필터 봉인 — 선두 EphemeralPage 는 선택되지 않는다.
        assertThat(resolved).isNotEqualTo(leadingEphemeral.id)
        // "첫" PermanentPage 봉인 — 뒤쪽 PermanentPage 가 아니다.
        assertThat(resolved).isNotEqualTo(permanentB.id)
    }

    @Test
    fun `document made only of EphemeralPages resolves to null`() {
        val document = LayoutEngineV2Fixtures.document(
            pages = listOf(
                LayoutEngineV2Fixtures.ephemeralPage(
                    id = PageId.generate(),
                    flowRange = FlowRange(0, 0, 1, 0)
                )
            )
        )
        val cursor = Cursor(
            pageId = PageId.generate(),
            paragraphId = ParagraphId.generate(),
            charOffset = 0
        )

        val resolved = resolveTargetPageIdForOverlay(document, cursor)

        assertThat(resolved).isNull()
    }

    @Test
    fun `empty document resolves to null`() {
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
