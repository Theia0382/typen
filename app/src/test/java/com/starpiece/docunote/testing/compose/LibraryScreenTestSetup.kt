package com.starpiece.docunote.testing.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.data.library.thumbnail.ThumbnailCache
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.thumbnail.ThumbnailGenerator
import com.starpiece.docunote.presentation.compose.screens.library.LibraryScreenContent
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import io.mockk.every
import io.mockk.mockk

/**
 * Tier 2 (Robolectric Compose) 시나리오 — [LibraryScreenContent] 진입점 setup helper
 * (DOCUNOTE-141 Stage 2, Planning §3.3.1, UDQ-3 적용).
 *
 * # 책임 / 진입점 정책 (UDQ-3 — 결정: B 안 — `LibraryScreenContent` 일관)
 *
 * Tier 2 의 모든 Library Compose 시나리오는 [LibraryScreenContent] 를 직접 호출한다.
 * `LibraryScreen` 자체의 SAF launcher / Dialog 결선은 Tier 3 (instrumented) 또는 Tier 4 (manual) 영역.
 *
 * 본 helper 는 LibraryScreenTest 의 setUp + setContent 패턴 (Lines 95~166 인용)을 재사용 가능한
 * 형태로 추출한다 (DRY).
 *
 * # 1280×800 dp Tablet Viewport
 *
 * Robolectric 의 `ComposeRoot` 는 기본 화면 사이즈가 0×0 으로 떨어질 수 있어 `LazyVerticalGrid` 가
 * 자식을 측정하지 못한다. 본 helper 는 [LibraryScreenTest.TabletViewport] (Lines 124~138 인용) 와
 * 동일한 800×1280 dp Box 로 [LibraryScreenContent] 를 래핑하여 일관된 측정 결과를 보장한다.
 *
 * # 사용 패턴
 *
 * ```kotlin
 * @Test
 * fun `import button click invokes onImport`() {
 *     var importClicked = false
 *     LibraryScreenTestSetup.setupLibraryScreen(
 *         rule = composeTestRule,
 *         items = emptyList(),
 *         callbacks = LibraryScreenCallbacks(
 *             onImport = { importClicked = true },
 *         ),
 *     )
 *
 *     composeTestRule.onNodeWithContentDescription("가져오기").performClick()
 *     assertThat(importClicked).isTrue()
 * }
 * ```
 *
 * # 콜백 기본값
 *
 * 모든 콜백은 기본값 `{ }` 또는 `{ _ -> }` 으로 비어 있어, 테스트가 검증하려는 콜백만 override 하면 된다.
 *
 * # 의존성 (mockk relaxed)
 *
 * - [ThumbnailCache] / [ThumbnailGenerator] / [DocumentRepository] 는 모두 `mockk(relaxed = true)`
 *   기본값. 메모리 cache lookup 은 항상 null (placeholder 렌더). 호출자가 필요 시 override 가능.
 */
object LibraryScreenTestSetup {

    /**
     * [LibraryScreenContent] 를 [DocunoteTheme] + 1280×800 dp Box 로 래핑하여 [rule.setContent]
     * 에 설치한다.
     *
     * @param rule Compose 테스트 룰 (`createComposeRule()` 결과)
     * @param items LibraryScreenContent 의 items 파라미터
     * @param callbacks 콜백 모음. 미지정 콜백은 no-op 기본값.
     * @param thumbnailCache 미지정 시 `mockk(relaxed = true)` (메모리 미스 강제)
     * @param thumbnailGenerator 미지정 시 `mockk(relaxed = true)`
     * @param documentRepository 미지정 시 `mockk(relaxed = true)`
     */
    fun setupLibraryScreen(
        rule: ComposeContentTestRule,
        items: List<LibraryItem>,
        callbacks: LibraryScreenCallbacks = LibraryScreenCallbacks(),
        thumbnailCache: ThumbnailCache = defaultThumbnailCache(),
        thumbnailGenerator: ThumbnailGenerator = mockk(relaxed = true),
        documentRepository: DocumentRepository = mockk(relaxed = true),
    ) {
        rule.setContent {
            DocunoteTheme {
                TabletViewport {
                    LibraryScreenContent(
                        items = items,
                        onOpenEditor = callbacks.onOpenEditor,
                        onCreateDocument = callbacks.onCreateDocument,
                        onImport = callbacks.onImport,
                        onRename = callbacks.onRename,
                        onExport = callbacks.onExport,
                        onPdfExport = callbacks.onPdfExport,
                        onDelete = callbacks.onDelete,
                        thumbnailCache = thumbnailCache,
                        thumbnailGenerator = thumbnailGenerator,
                        documentRepository = documentRepository,
                    )
                }
            }
        }
    }

    /**
     * 기본 [ThumbnailCache] mockk — 모든 lookup 이 null 을 반환 (placeholder 렌더 유지, R4).
     */
    private fun defaultThumbnailCache(): ThumbnailCache {
        val cache = mockk<ThumbnailCache>(relaxed = true)
        every { cache.get(any()) } returns null
        return cache
    }

    /**
     * Robolectric 환경에서 LazyVerticalGrid 의 viewport 측정을 안정화하는 800×1280 dp Box 래퍼
     * (LibraryScreenTest.TabletViewport — Lines 124~138 와 동일).
     */
    @Composable
    private fun TabletViewport(content: @Composable () -> Unit) {
        Box(modifier = Modifier.size(width = 1280.dp, height = 800.dp)) {
            content()
        }
    }
}

/**
 * [LibraryScreenContent] 의 콜백 묶음 — 테스트가 검증하지 않는 콜백은 기본값 (no-op) 을 그대로 사용한다.
 *
 * @property onOpenEditor 카드 클릭 → editor 진입 (default: no-op)
 * @property onCreateDocument FAB 클릭 → 새 문서 생성 (default: no-op)
 * @property onImport AppBar Import 버튼 클릭 → SAF OpenDocument 런칭 (default: no-op)
 * @property onRename 카드 ⋮ → "이름 변경" 클릭 (default: no-op)
 * @property onExport 카드 ⋮ → ".dnote 내보내기" 클릭 (default: no-op)
 * @property onPdfExport 카드 ⋮ → "PDF로 내보내기" 클릭 (default: no-op)
 * @property onDelete 카드 ⋮ → "삭제" 클릭 (default: no-op)
 */
data class LibraryScreenCallbacks(
    val onOpenEditor: (itemId: String) -> Unit = {},
    val onCreateDocument: () -> Unit = {},
    val onImport: () -> Unit = {},
    val onRename: (LibraryItem) -> Unit = {},
    val onExport: (LibraryItem) -> Unit = {},
    val onPdfExport: (LibraryItem) -> Unit = {},
    val onDelete: (LibraryItem) -> Unit = {},
)
