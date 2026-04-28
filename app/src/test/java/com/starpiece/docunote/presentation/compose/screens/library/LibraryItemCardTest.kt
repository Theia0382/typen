package com.starpiece.docunote.presentation.compose.screens.library

import android.graphics.Bitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.data.library.thumbnail.ThumbnailCache
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.thumbnail.ThumbnailGenerator
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

/**
 * [LibraryItemCard] Compose UI 단위 테스트 (DOCUNOTE-136 Stage 4, Planning §5).
 *
 * # 검증 시나리오 (작성)
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | LIC-1 | 메모리 캐시 hit | `ThumbnailCache.get` 즉시 hit → Image 노드 (role=Image) 1개 + displayName 표시 |
 * | LIC-4 | 모든 단계 실패 | cache miss + thumbnailUri null + loadDocument throws → placeholder 유지 (Image 노드 0개) |
 * | LIC-5 | 카드 클릭 | onClick 콜백 1회 호출 |
 *
 * # 통합 테스트로 이관 (작성 안 함)
 *
 * - **LIC-2 (디스크 캐시 hit)**: `cacheDir/library/{thumbnailUri}` 에 실제 WEBP 파일을 생성하고
 *   [android.graphics.BitmapFactory.decodeFile] 이 정상 디코드해야 검증 가능. Robolectric 의
 *   `BitmapFactory` Shadow 는 파일 디코딩을 stub-level 로만 지원하여 실제 비트맵 픽셀 데이터를
 *   만들어내지 못한다 ([Bitmap] 객체는 반환되지만 내부 상태가 부정확). 따라서 본 시나리오는
 *   `androidTest/` (Instrumentation) 또는 향후 디바이스 통합 테스트에서 검증한다.
 *
 * - **LIC-3 (lazy fallback)**: `ThumbnailGenerator.generate` mock 이 실제 파일을 생성하고
 *   [android.graphics.BitmapFactory.decodeFile] 이 디코드까지 성공해야 검증 완결. LIC-2 와 동일한
 *   Robolectric 한계로 통합 테스트로 이관. Lazy fallback **호출 흐름** (loadDocument →
 *   thumbnailGenerator.generate) 의 검증은 LIC-4 의 throw 분기 + verify { } 로 부분적으로 보장됨.
 *
 * # 테스트 환경
 *
 * - Robolectric `RobolectricTestRunner` + `@Config(sdk = [33])` — `BackgroundRendererTest` 등
 *   기존 패턴 계승.
 * - Theme 래핑: [DocunoteTheme].
 * - MockK: `LibraryRepository` / `ThumbnailCache` / `ThumbnailGenerator` / `DocumentRepository`
 *   등을 stub.
 *
 * @see LibraryItemCard
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class LibraryItemCardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var thumbnailCache: ThumbnailCache
    private lateinit var thumbnailGenerator: ThumbnailGenerator
    private lateinit var documentRepository: DocumentRepository

    private val sampleItem = LibraryItem(
        id = "item-1",
        displayName = "샘플 문서",
        sourceUri = "/tmp/test/item-1.dnote",
        createdAt = 1_700_000_000_000L,
        modifiedAt = 1_700_000_000_500L,
        thumbnailUri = null,
    )

    @Before
    fun setUp() {
        thumbnailCache = mockk(relaxed = true)
        thumbnailGenerator = mockk(relaxed = true)
        documentRepository = mockk(relaxed = true)
    }

    /**
     * LIC-1: 메모리 캐시 hit → 썸네일 [Image] 가 즉시 렌더되고 displayName 이 표시된다.
     *
     * # 검증 흐름
     *
     * 1. `thumbnailCache.get(item.id)` stub → 1×1 ARGB_8888 [Bitmap] 반환
     * 2. [LibraryItemCard] 렌더
     * 3. `contentDescription = item.displayName` 인 [androidx.compose.foundation.Image] 노드
     *    1개 존재 (썸네일이 표시됨)
     * 4. `displayName` 텍스트 노드도 표시 (메타데이터 영역)
     *
     * # 검출 전략
     *
     * 본 카드는 cache hit 시 `Image(contentDescription = item.displayName)` 로 썸네일을
     * 그리므로, `onNodeWithContentDescription(displayName)` 으로 정확히 1개 검출된다. 같은
     * 텍스트가 메타데이터 영역에 있지만 그것은 [androidx.compose.material3.Text] 이므로
     * `contentDescription` 검색 결과에는 포함되지 않는다.
     */
    @Test
    fun LIC1_memoryCacheHitDisplaysImageImmediately() {
        val cachedBitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        every { thumbnailCache.get(sampleItem.id) } returns cachedBitmap

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryItemCard(
                    item = sampleItem,
                    thumbnailCache = thumbnailCache,
                    thumbnailGenerator = thumbnailGenerator,
                    documentRepository = documentRepository,
                    onClick = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        // displayName 텍스트 노드 (메타데이터 영역)
        composeTestRule
            .onNodeWithText(sampleItem.displayName)
            .assertIsDisplayed()

        // 썸네일 Image 노드 (contentDescription = displayName)
        composeTestRule
            .onAllNodesWithContentDescription(sampleItem.displayName)
            .assertCountEquals(1)
    }

    /**
     * LIC-4: 모든 단계 실패 → 썸네일 Image 미렌더, displayName 은 그대로, 예외 비전파.
     *
     * # 시나리오
     *
     * - `thumbnailCache.get` → null (메모리 miss)
     * - `item.thumbnailUri` = null (디스크 fallback skip)
     * - `documentRepository.loadDocument` throws (lazy fallback 실패)
     *
     * # 검증
     *
     * - `contentDescription = displayName` 인 Image 노드 0개 (placeholder Box 만 존재)
     * - displayName 텍스트 노드는 여전히 표시됨 (메타데이터 영역은 항상 렌더)
     * - `loadDocument` 호출 발생 (lazy fallback 분기 진입 확인 — `coVerify`)
     * - 예외가 비전파되어 [LibraryItemCard] 가 정상 렌더 (no crash, setContent 가 throw 안 함)
     */
    @Test
    fun LIC4_allStepsFailKeepsPlaceholder() {
        every { thumbnailCache.get(sampleItem.id) } returns null
        coEvery { documentRepository.loadDocument(any()) } throws IOException("test failure")

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryItemCard(
                    item = sampleItem,
                    thumbnailCache = thumbnailCache,
                    thumbnailGenerator = thumbnailGenerator,
                    documentRepository = documentRepository,
                    onClick = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        // displayName 텍스트 노드는 항상 표시 (메타데이터 영역)
        composeTestRule
            .onNodeWithText(sampleItem.displayName)
            .assertIsDisplayed()

        // 썸네일 Image 노드 (contentDescription = displayName) 는 0개 (placeholder 만 표시)
        composeTestRule
            .onAllNodesWithContentDescription(sampleItem.displayName)
            .assertCountEquals(0)

        // lazy fallback 분기 진입 확인 — loadDocument 호출 발생
        runBlocking {
            coVerifyLoadDocumentCalled()
        }
    }

    /**
     * LIC-5: 카드 클릭 → [onClick] 콜백이 1회 호출된다.
     *
     * # 검증 전략
     *
     * - [LibraryItemCard] 의 [androidx.compose.material3.Card] 자체가 `onClick` 을 받으므로
     *   카드 표면 어디든 클릭하면 콜백이 발생한다.
     * - displayName 텍스트 노드는 카드 트리 내부에 있으므로 클릭 가능하지만, [Card] 자체의
     *   `onClick` semantics 를 직접 클릭하기 위해 `Role.Button` 노드 (Card 의 click 핸들러가
     *   부여) 를 매처로 잡는다.
     */
    @Test
    fun LIC5_clickInvokesCallbackOnce() {
        every { thumbnailCache.get(sampleItem.id) } returns null
        var clickCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryItemCard(
                    item = sampleItem,
                    thumbnailCache = thumbnailCache,
                    thumbnailGenerator = thumbnailGenerator,
                    documentRepository = documentRepository,
                    onClick = { clickCount++ },
                )
            }
        }

        composeTestRule.waitForIdle()

        // displayName 노드를 통해 카드 표면 클릭 — Card 가 클릭 가능 영역
        composeTestRule
            .onNodeWithText(sampleItem.displayName)
            .performClick()

        composeTestRule.waitForIdle()

        assertThat(clickCount).isEqualTo(1)
    }

    /**
     * LIC-4 보조 검증: `loadDocument` 가 lazy fallback 흐름에서 호출되었는지 coVerify.
     *
     * MockK 의 [io.mockk.coVerify] 는 suspend 함수 검증을 지원한다. 메인 테스트 본문에서
     * `runBlocking` + `coVerify` 를 한 번에 호출하면 코루틴 컨텍스트 충돌 가능성이 있어
     * 별도 헬퍼로 분리.
     */
    private suspend fun coVerifyLoadDocumentCalled() {
        io.mockk.coVerify(atLeast = 1) {
            documentRepository.loadDocument(sampleItem.sourceUri)
        }
    }
}

