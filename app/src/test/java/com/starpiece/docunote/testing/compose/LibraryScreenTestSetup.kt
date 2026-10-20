package com.starpiece.docunote.testing.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.application.library.LibraryUiState
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.presentation.compose.screens.library.LibraryScreenContent
import com.starpiece.docunote.presentation.compose.screens.library.ThumbnailBitmapCache
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import io.mockk.every
import io.mockk.mockk

/**
 * Robolectric Compose 시나리오 — [LibraryScreenContent] 를 직접 합성하는 setup helper.
 *
 * # 책임 / 진입점
 *
 * 표시 · 콜백만 보는 Library Compose 시나리오가 [LibraryScreenContent] 를 상태 · 콜백 인자로 직접 합성할 때 쓴다.
 * 실제 [com.starpiece.docunote.presentation.compose.screens.library.LibraryScreen] 의 결선(대화상자 → 상태 보유자,
 * 새 문서, 가져오기 선택기 → SAF 결선 컴포넌트)을 보는 시나리오는 [LibraryScreenHarness] 를 쓴다.
 *
 * 본 helper 는 LibraryScreenTest 의 setUp + setContent 패턴을 재사용 가능한 형태로 추출한다 (DRY).
 *
 * # 태블릿 크기 상자
 *
 * [LibraryScreenContent] 를 [LibraryTabletViewport] 로 감싸 `LazyVerticalGrid` 가 칸을 배치하게 한다.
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
 * - [ThumbnailBitmapCache] 는 `mockk(relaxed = true)` 기본값. 메모리 cache lookup 은 항상 null
 *   (placeholder 렌더). `onEnsureThumbnail` 콜백은 기본값 `{ null }` — 호출자가 필요 시 override 가능.
 */
object LibraryScreenTestSetup {

    /**
     * [LibraryScreenContent] 를 [DocunoteTheme] + [LibraryTabletViewport] 로 래핑하여 [rule.setContent]
     * 에 설치한다.
     *
     * @param rule Compose 테스트 룰 (`createComposeRule()` 결과)
     * @param items 표시 순서대로의 목록 — `LibraryUiState.Ready(items)` 로 감싸 [LibraryScreenContent] 의 `uiState` 로 넘긴다
     * @param callbacks 콜백 모음. 미지정 콜백은 no-op 기본값.
     * @param thumbnailCache 미지정 시 `mockk(relaxed = true)` (메모리 미스 강제)
     * @param onEnsureThumbnail 미지정 시 항상 `null` 반환 (Repository 를 거치지 않는다)
     */
    fun setupLibraryScreen(
        rule: ComposeContentTestRule,
        items: List<LibraryItem>,
        callbacks: LibraryScreenCallbacks = LibraryScreenCallbacks(),
        thumbnailCache: ThumbnailBitmapCache = defaultThumbnailCache(),
        onEnsureThumbnail: suspend (String) -> String? = { null },
    ) {
        rule.setContent {
            DocunoteTheme {
                LibraryTabletViewport {
                    LibraryScreenContent(
                        uiState = LibraryUiState.Ready(items),
                        onOpenEditor = callbacks.onOpenEditor,
                        onCreateDocument = callbacks.onCreateDocument,
                        onImport = callbacks.onImport,
                        onOpenLicenses = callbacks.onOpenLicenses,
                        onRename = callbacks.onRename,
                        onExport = callbacks.onExport,
                        onPdfExport = callbacks.onPdfExport,
                        onDelete = callbacks.onDelete,
                        thumbnailCache = thumbnailCache,
                        onEnsureThumbnail = onEnsureThumbnail,
                    )
                }
            }
        }
    }

    /**
     * 기본 [ThumbnailBitmapCache] mockk — 모든 lookup 이 null 을 반환해 썸네일 자리를 빈 영역으로 둔다.
     */
    private fun defaultThumbnailCache(): ThumbnailBitmapCache {
        val cache = mockk<ThumbnailBitmapCache>(relaxed = true)
        every { cache.get(any(), any()) } returns null
        return cache
    }
}

/**
 * Library 화면 테스트의 태블릿 크기 상자 — 가로 1280 dp × 세로 800 dp(10인치 태블릿 가로 모드).
 *
 * Robolectric 의 `ComposeRoot` 는 측정 단계에서 기본 화면 크기가 0×0 으로 떨어질 수 있어, 크기를 정하지 않으면
 * `LazyVerticalGrid` 의 viewport 가 0 이 되어 첫 칸조차 배치되지 않는다. Library 화면을 합성하는 테스트는 모두 이 상자에
 * 화면을 넣는다.
 */
@Composable
fun LibraryTabletViewport(content: @Composable () -> Unit) {
    Box(modifier = Modifier.size(width = 1280.dp, height = 800.dp)) {
        content()
    }
}

/**
 * [LibraryScreenContent] 의 콜백 묶음 — 테스트가 검증하지 않는 콜백은 기본값 (no-op) 을 그대로 사용한다.
 *
 * @property onOpenEditor 카드 클릭 → editor 진입 (default: no-op)
 * @property onCreateDocument FAB 클릭 → 새 문서 생성 (default: no-op)
 * @property onImport AppBar Import 버튼 클릭 → SAF OpenDocument 런칭 (default: no-op)
 * @property onOpenLicenses AppBar 더보기 → "오픈소스 라이선스" 클릭 → 라이선스 화면 이동 (default: no-op)
 * @property onRename 카드 ⋮ → "이름 변경" 클릭 (default: no-op)
 * @property onExport 카드 ⋮ → ".dnote 내보내기" 클릭 (default: no-op)
 * @property onPdfExport 카드 ⋮ → "PDF로 내보내기" 클릭 (default: no-op)
 * @property onDelete 카드 ⋮ → "삭제" 클릭 (default: no-op)
 */
data class LibraryScreenCallbacks(
    val onOpenEditor: (itemId: String) -> Unit = {},
    val onCreateDocument: () -> Unit = {},
    val onImport: () -> Unit = {},
    val onOpenLicenses: () -> Unit = {},
    val onRename: (LibraryItem) -> Unit = {},
    val onExport: (LibraryItem) -> Unit = {},
    val onPdfExport: (LibraryItem) -> Unit = {},
    val onDelete: (LibraryItem) -> Unit = {},
)
