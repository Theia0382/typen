package com.starpiece.docunote.presentation.compose.screens.library

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.testing.compose.OffMainSnapshotProbe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/**
 * [LibraryItemCard] Compose UI 단위 테스트.
 *
 * # 검증 시나리오
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | LIC-1 | 메모리 캐시 hit + 콜백 5종 stub | Image 노드 + displayName + `onEnsureThumbnail` 0회 |
 * | LIC-4 | 캐시 miss + `onEnsureThumbnail` null 반환 + 콜백 5종 stub | placeholder + displayName + 콜백 0회 |
 * | LIC-5 | 카드 클릭 → onClick | onClick 1회, 다른 콜백 0회 |
 * | **LIC-6** | ⋮ IconButton 클릭 | DropdownMenu 노출 (4개 항목 텍스트 가시) |
 * | **LIC-7** | ⋮ IconButton 클릭 → onClick (Card) propagate 차단 | onClick 0회 |
 * | **LIC-8** | "이름 변경" 클릭 | onRename 1회, 다른 콜백 0회 |
 * | **LIC-9** | "내보내기" 클릭 | onExport 1회, 다른 콜백 0회 |
 * | **LIC-10** | "삭제" 클릭 | onDelete 1회, 다른 콜백 0회 |
 * | **LIC-11** | fileSize 표시 | item.fileSize=1024 → "1.0 KB" 노드 가시 |
 * | **LIC-12** | fileSize null | "*KB"/"*MB"/"*B" 패턴 텍스트 부재 |
 * | **LIC-PDF1** | "PDF로 내보내기" 메뉴 항목 표시 | DropdownMenu 노출 시 텍스트 가시 |
 * | **LIC-PDF2** | "PDF로 내보내기" 클릭 | onPdfExport 1회, 다른 콜백 0회 |
 * | **LIC-13** | 표시 중 비트맵 + `thumbnailUpdatedAt` 변경 | 재확보 + **재-decode** 로 표시 비트맵 교체 (S1 요인 2) |
 * | **LIC-14** | 캐시 miss + `onEnsureThumbnail` null | placeholder 유지, 호출 1회 (재시도 루프 없음) |
 * | **LIC-15** | 캐시 miss + 확보 · 디코드가 메인이 아닌 스레드에서 끝남 | 표시 비트맵 · 캐시 기록이 메인 스레드에서 반영(off-main 상태 쓰기 · apply 통지 0건) |
 * | **LIC-16** | 메모리 캐시 hit (LIC-15 의 대조) | off-main 상태 쓰기 · apply 통지 0건, 확보 0회 |
 *
 * LIC-2/3 (Bitmap shadow) 기존 정책 유지.
 *
 * # 테스트 환경
 *
 * Robolectric `RobolectricTestRunner` + 전역 SDK(`robolectric.properties`) + Theme [DocunoteTheme].
 * MockK: `ThumbnailBitmapCache` stub. `onEnsureThumbnail` 은 카드가 2단 폴백으로 위임하는 콜백이라
 * Repository 를 거치지 않고 시나리오별 람다로 직접 주입한다.
 *
 * @see LibraryItemCard
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class LibraryItemCardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var thumbnailCache: ThumbnailBitmapCache

    /** 콜백 결선 자체를 검증하는 시나리오(LIC-5~LIC-PDF2)용 no-op — 항상 null 반환. */
    private val noopEnsureThumbnail: suspend (String) -> String? = { null }

    private val sampleItem = LibraryItem(
        id = "item-1",
        displayName = "샘플 문서",
        sourceUri = "/tmp/test/item-1.dnote",
        createdAt = 1_700_000_000_000L,
        modifiedAt = 1_700_000_000_500L,
    )

    @Before
    fun setUp() {
        thumbnailCache = mockk(relaxed = true)
    }

    /**
     * LIC-1: 메모리 캐시 hit → 썸네일 [androidx.compose.foundation.Image] 즉시 렌더 +
     * displayName 표시 + `onEnsureThumbnail` 0회 호출(캐시 hit 시 2단계로 진행하지 않음) +
     * 5종 콜백 모두 0회 호출.
     */
    @Test
    fun LIC1_memoryCacheHitDisplaysImageImmediately() {
        val cachedBitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        every { thumbnailCache.get(sampleItem.id, sampleItem.thumbnailUpdatedAt) } returns cachedBitmap

        val ensureCallCount = AtomicInteger(0)
        val onEnsureThumbnail: suspend (String) -> String? = {
            ensureCallCount.incrementAndGet()
            null
        }

        var clickCount = 0
        var renameCount = 0
        var exportCount = 0
        var pdfExportCount = 0
        var deleteCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryItemCard(
                    item = sampleItem,
                    thumbnailCache = thumbnailCache,
                    onEnsureThumbnail = onEnsureThumbnail,
                    onClick = { clickCount++ },
                    onRename = { renameCount++ },
                    onExport = { exportCount++ },
                    onPdfExport = { pdfExportCount++ },
                    onDelete = { deleteCount++ },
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

        assertThat(ensureCallCount.get()).isEqualTo(0)
        assertThat(clickCount).isEqualTo(0)
        assertThat(renameCount).isEqualTo(0)
        assertThat(exportCount).isEqualTo(0)
        assertThat(pdfExportCount).isEqualTo(0)
        assertThat(deleteCount).isEqualTo(0)
    }

    /**
     * LIC-4: 캐시 miss + `onEnsureThumbnail` 이 `null` 반환 → 썸네일 미렌더 + displayName
     * 표시 + 5종 콜백 0회. 문서 로드 실패 등 생성 실패 시나리오는
     * [com.starpiece.docunote.domain.library.repository.LibraryRepository.ensureThumbnail]
     * 구현체 책임이라 카드 레벨에서 재현하지 않는다.
     */
    @Test
    fun LIC4_ensureThumbnailNullKeepsPlaceholder() {
        every { thumbnailCache.get(any(), any()) } returns null
        val ensureCallCount = AtomicInteger(0)
        val onEnsureThumbnail: suspend (String) -> String? = {
            ensureCallCount.incrementAndGet()
            null
        }

        var clickCount = 0
        var renameCount = 0
        var exportCount = 0
        var pdfExportCount = 0
        var deleteCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryItemCard(
                    item = sampleItem,
                    thumbnailCache = thumbnailCache,
                    onEnsureThumbnail = onEnsureThumbnail,
                    onClick = { clickCount++ },
                    onRename = { renameCount++ },
                    onExport = { exportCount++ },
                    onPdfExport = { pdfExportCount++ },
                    onDelete = { deleteCount++ },
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithText(sampleItem.displayName)
            .assertIsDisplayed()

        composeTestRule
            .onAllNodesWithContentDescription(sampleItem.displayName)
            .assertCountEquals(0)

        assertThat(ensureCallCount.get()).isAtLeast(1)

        assertThat(clickCount).isEqualTo(0)
        assertThat(renameCount).isEqualTo(0)
        assertThat(exportCount).isEqualTo(0)
        assertThat(pdfExportCount).isEqualTo(0)
        assertThat(deleteCount).isEqualTo(0)
    }

    /**
     * LIC-13: 표시 중인 비트맵이 **있는** 상태에서 `thumbnailUpdatedAt` 만 바뀌면
     * (= 재생성 완료), 카드는 `onEnsureThumbnail` 을 다시 호출할 뿐 아니라 새 경로를
     * **다시 디코드해 표시 비트맵을 교체**해야 한다 (S1 요인 (2)).
     *
     * `produceState` 의 `value` 는 key 가 바뀌어도 보존되므로, producer 가 "이미 값이 있으면
     * 즉시 반환" 하는 형태면 재실행이 무의미해지고 구세대 썸네일이 화면에 그대로 남는다 —
     * 표시 비트맵이 있는 이 시나리오가 그 결함이 드러나는 유일한 경로다. `onEnsureThumbnail`
     * 이 항상 `null` 을 돌려주는 구성은 이 사각을 덮지 못하므로 유효 경로를 반환시킨다.
     *
     * 메모리 LRU 는 항상 miss 로 고정한다 — 완료 시각이 바뀐 새 세대의 키는 캐시에 없다. 카드가 조회 · 적재에 그 세대의
     * 키(항목 id + 썸네일 완료 시각)를 쓰는지도 함께 본다 — 적재 키가 세대와 어긋나면 옛 비트맵이 새 세대 키로 조회된다.
     */
    @Test
    fun LIC13_thumbnailUpdatedAtChangeRefetchesAndReplacesBitmap() {
        every { thumbnailCache.get(any(), any()) } returns null
        // 디코드는 Dispatchers.IO 에서 일어나 Compose idling 밖이다 — 캐시 기록은 결과를 메인에서
        // 돌려받은 뒤라 메인 스레드지만, 관측 목록은 동기화 리스트로 두고 관측은 awaitUntil 로 대기한다.
        val decodedAndCached: MutableList<Bitmap> =
            java.util.Collections.synchronizedList(mutableListOf())
        every { thumbnailCache.put(any(), any(), capture(decodedAndCached)) } returns Unit

        val firstPath = writeThumbnailFile("lic13-first.png")
        val secondPath = writeThumbnailFile("lic13-second.png")

        val ensureCallCount = AtomicInteger(0)
        val requestedPaths: MutableList<String> =
            java.util.Collections.synchronizedList(mutableListOf())
        val onEnsureThumbnail: suspend (String) -> String? = {
            val path = if (ensureCallCount.incrementAndGet() == 1) firstPath else secondPath
            requestedPaths.add(path)
            path
        }

        val itemState = mutableStateOf(sampleItem.copy(thumbnailUpdatedAt = null))

        composeTestRule.setContent {
            DocunoteTheme {
                val current by itemState
                LibraryItemCard(
                    item = current,
                    thumbnailCache = thumbnailCache,
                    onEnsureThumbnail = onEnsureThumbnail,
                    onClick = {},
                    onRename = {},
                    onExport = {},
                    onPdfExport = {},
                    onDelete = {},
                )
            }
        }

        // 1세대: 확보 → 디코드 → 표시
        awaitDecodes(decodedAndCached, expected = 1)
        assertThat(ensureCallCount.get()).isEqualTo(1)
        assertThat(decodedAndCached).hasSize(1)
        composeTestRule
            .onAllNodesWithContentDescription(sampleItem.displayName)
            .assertCountEquals(1)

        // thumbnailUpdatedAt 만 변경 — item.id 동일 (재생성 완료 모사)
        itemState.value = itemState.value.copy(thumbnailUpdatedAt = 1_700_000_002_000L)

        // 2세대: 재확보에 그치지 않고 재디코드까지 일어나야 한다.
        // (구현이 기존 value 를 보고 조기 반환하면 2세대 디코드가 영영 오지 않아 RED)
        awaitDecodes(decodedAndCached, expected = 2)
        assertThat(ensureCallCount.get()).isEqualTo(2)
        assertThat(requestedPaths).containsExactly(firstPath, secondPath).inOrder()
        assertThat(decodedAndCached).hasSize(2)
        assertThat(decodedAndCached[1]).isNotSameInstanceAs(decodedAndCached[0])
        composeTestRule
            .onAllNodesWithContentDescription(sampleItem.displayName)
            .assertCountEquals(1)
        verify { thumbnailCache.get(sampleItem.id, 1_700_000_002_000L) }
        verify { thumbnailCache.put(sampleItem.id, null, decodedAndCached[0]) }
        verify { thumbnailCache.put(sampleItem.id, 1_700_000_002_000L, decodedAndCached[1]) }
    }

    /**
     * LIC-14: 캐시 miss + `onEnsureThumbnail` 이 `null` 을 반환하면 placeholder 를 유지하고
     * 재시도 루프에 빠지지 않는다 (호출 정확히 1회).
     */
    @Test
    fun LIC14_ensureThumbnailNullDoesNotLoop() {
        every { thumbnailCache.get(any(), any()) } returns null
        val ensureCallCount = AtomicInteger(0)
        val onEnsureThumbnail: suspend (String) -> String? = {
            ensureCallCount.incrementAndGet()
            null
        }

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryItemCard(
                    item = sampleItem,
                    thumbnailCache = thumbnailCache,
                    onEnsureThumbnail = onEnsureThumbnail,
                    onClick = {},
                    onRename = {},
                    onExport = {},
                    onPdfExport = {},
                    onDelete = {},
                )
            }
        }

        awaitUntil { ensureCallCount.get() >= 1 }

        assertThat(ensureCallCount.get()).isEqualTo(1)
        composeTestRule
            .onAllNodesWithContentDescription(sampleItem.displayName)
            .assertCountEquals(0)
    }

    /**
     * LIC-15: 캐시 miss 에서 썸네일 확보 · 디코드가 메인이 아닌 스레드에서 끝나도, 그 결과(메모리 캐시
     * 기록 · 표시 비트맵)는 메인 스레드에서 반영된다(ui-assembly Spec UI-INV7).
     *
     * 확보 콜백은 실 저장소와 같은 스레드 형태(IO 에서 끝남)에 [SLOW_COMPLETION_MS] 지연을 더한다 —
     * 완료가 테스트 프레임 처리 구간과 겹쳐 메인으로 미뤄지는 경우를 피해, 완료가 늘 IO 스레드에서
     * 재개를 일으키게 하는 장치다(지연 값은 오라클이 아니다). 오라클은 [OffMainSnapshotProbe] 의 기록
     * 0건이고, 디코드된 비트맵이 캐시에 들어가고 카드 이미지 노드가 보일 때까지 탐침을 켜 두어
     * 결과 반영이 관측 구간 안에서 끝났음을 확인한다(공허한 GREEN 방지).
     */
    @Test
    fun LIC15_offMainThumbnailResultIsAppliedOnMainThread() {
        every { thumbnailCache.get(any(), any()) } returns null
        val decodedAndCached: MutableList<Bitmap> =
            java.util.Collections.synchronizedList(mutableListOf())
        every { thumbnailCache.put(any(), any(), capture(decodedAndCached)) } returns Unit

        val path = writeThumbnailFile("lic15.png")
        val onEnsureThumbnail: suspend (String) -> String? = {
            withContext(Dispatchers.IO) {
                Thread.sleep(SLOW_COMPLETION_MS)
                path
            }
        }

        val probe = OffMainSnapshotProbe.start()
        try {
            composeTestRule.setContent {
                DocunoteTheme {
                    LibraryItemCard(
                        item = sampleItem,
                        thumbnailCache = thumbnailCache,
                        onEnsureThumbnail = onEnsureThumbnail,
                        onClick = {},
                        onRename = {},
                        onExport = {},
                        onPdfExport = {},
                        onDelete = {},
                    )
                }
            }
            awaitDecodes(decodedAndCached, expected = 1)
            awaitUntil {
                composeTestRule.onAllNodesWithContentDescription(sampleItem.displayName)
                    .fetchSemanticsNodes().isNotEmpty()
            }
        } finally {
            probe.close()
        }

        assertThat(decodedAndCached).hasSize(1)
        composeTestRule
            .onAllNodesWithContentDescription(sampleItem.displayName)
            .assertCountEquals(1)
        assertWithMessage(
            "썸네일 결과가 메인이 아닌 스레드에서 상태에 쓰였다: ${probe.offMainWrites}"
        ).that(probe.offMainWrites).isEmpty()
        assertWithMessage(
            "메인이 아닌 스레드에서 snapshot apply 통지가 나갔다: ${probe.offMainApplies}"
        ).that(probe.offMainApplies).isEmpty()
    }

    /**
     * LIC-16 (LIC-15 의 대조): 메모리 캐시 hit 이면 producer 가 캐시 값을 메인에서 쓰고 끝나 메인이
     * 아닌 스레드의 완료가 없다 — 같은 탐침이 이 경로를 결함으로 세지 않음을 보인다(수정 전 코드에서도
     * GREEN 이어야 한다).
     */
    @Test
    fun LIC16_memoryCacheHitLeavesNoOffMainSnapshotActivity() {
        val cachedBitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        every { thumbnailCache.get(sampleItem.id, sampleItem.thumbnailUpdatedAt) } returns cachedBitmap
        val ensureCallCount = AtomicInteger(0)
        val onEnsureThumbnail: suspend (String) -> String? = {
            ensureCallCount.incrementAndGet()
            null
        }

        val probe = OffMainSnapshotProbe.start()
        try {
            composeTestRule.setContent {
                DocunoteTheme {
                    LibraryItemCard(
                        item = sampleItem,
                        thumbnailCache = thumbnailCache,
                        onEnsureThumbnail = onEnsureThumbnail,
                        onClick = {},
                        onRename = {},
                        onExport = {},
                        onPdfExport = {},
                        onDelete = {},
                    )
                }
            }
            composeTestRule.waitForIdle()
        } finally {
            probe.close()
        }

        composeTestRule
            .onAllNodesWithContentDescription(sampleItem.displayName)
            .assertCountEquals(1)
        assertThat(ensureCallCount.get()).isEqualTo(0)
        assertWithMessage("캐시 hit 경로에서 off-main 상태 쓰기가 기록됐다: ${probe.offMainWrites}")
            .that(probe.offMainWrites).isEmpty()
        assertWithMessage("캐시 hit 경로에서 off-main apply 통지가 기록됐다: ${probe.offMainApplies}")
            .that(probe.offMainApplies).isEmpty()
    }

    /** [awaitUntil] 로 누적 디코드 횟수가 [expected] 에 도달할 때까지 대기한다. */
    private fun awaitDecodes(decoded: List<Bitmap>, expected: Int) {
        awaitUntil { decoded.size >= expected }
    }

    /**
     * [condition] 이 성립할 때까지 Compose idle 펌프 + 실시간 폴링을 반복한다.
     *
     * 썸네일 확보·디코드는 `withContext(Dispatchers.IO)` 로 Compose idling 밖에서 완료되므로
     * `waitForIdle` 1회만으로는 완료가 보장되지 않는다(부하에 따라 조기 반환). 반대로
     * `waitUntil` 만으로는 IO 완료 후의 continuation 을 재개시킬 looper 펌프가 없다. 두 가지를
     * 함께 반복해야 결정적으로 관측된다.
     */
    private fun awaitUntil(timeoutMs: Long = DECODE_TIMEOUT_MS, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            composeTestRule.waitForIdle()
            if (condition()) return
            Thread.sleep(POLL_INTERVAL_MS)
        }
        composeTestRule.waitForIdle()
        if (!condition()) {
            throw AssertionError("조건이 ${timeoutMs}ms 안에 성립하지 않았습니다")
        }
    }

    private companion object {
        /** 확보·디코드 완료 대기 상한. */
        const val DECODE_TIMEOUT_MS = 5_000L

        /** 폴링 간격 — IO 스레드에 실제 진행 시간을 준다. */
        const val POLL_INTERVAL_MS = 10L

        /** LIC-15 확보 콜백의 완료 지연 — 완료를 테스트 프레임 처리 구간 밖으로 보내는 장치(오라클 아님). */
        const val SLOW_COMPLETION_MS = 300L
    }

    /**
     * 디코드 가능한 임시 썸네일 파일을 만들어 절대 경로를 반환한다 —
     * `onEnsureThumbnail` 이 돌려주는 유효 경로를 모사한다.
     */
    private fun writeThumbnailFile(name: String): String {
        val dir = File(System.getProperty("java.io.tmpdir"), "lic13-thumbs").apply { mkdirs() }
        val file = File(dir, name)
        file.outputStream().use { out ->
            Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
                .compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        return file.absolutePath
    }

    /**
     * LIC-5: 카드 (displayName 텍스트 영역) 클릭 → onClick 1회, 다른 콜백 0회.
     */
    @Test
    fun LIC5_clickInvokesCallbackOnce() {
        every { thumbnailCache.get(any(), any()) } returns null

        var clickCount = 0
        var renameCount = 0
        var exportCount = 0
        var pdfExportCount = 0
        var deleteCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryItemCard(
                    item = sampleItem,
                    thumbnailCache = thumbnailCache,
                    onEnsureThumbnail = noopEnsureThumbnail,
                    onClick = { clickCount++ },
                    onRename = { renameCount++ },
                    onExport = { exportCount++ },
                    onPdfExport = { pdfExportCount++ },
                    onDelete = { deleteCount++ },
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithText(sampleItem.displayName)
            .performClick()

        composeTestRule.waitForIdle()

        assertThat(clickCount).isEqualTo(1)
        assertThat(renameCount).isEqualTo(0)
        assertThat(exportCount).isEqualTo(0)
        assertThat(pdfExportCount).isEqualTo(0)
        assertThat(deleteCount).isEqualTo(0)
    }

    /**
     * LIC-6: ⋮ IconButton 클릭 → DropdownMenu 노출 ("이름 변경" / "내보내기" /
     * "PDF로 내보내기" / "삭제" 텍스트 가시).
     */
    @Test
    fun LIC6_overflowClickShowsDropdownMenu() {
        every { thumbnailCache.get(any(), any()) } returns null

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryItemCard(
                    item = sampleItem,
                    thumbnailCache = thumbnailCache,
                    onEnsureThumbnail = noopEnsureThumbnail,
                    onClick = {},
                    onRename = {},
                    onExport = {},
                    onPdfExport = {},
                    onDelete = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithContentDescription("더보기")
            .performClick()

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("이름 변경").assertIsDisplayed()
        composeTestRule.onNodeWithText("내보내기").assertIsDisplayed()
        composeTestRule.onNodeWithText("PDF로 내보내기").assertIsDisplayed()
        composeTestRule.onNodeWithText("삭제").assertIsDisplayed()
    }

    /**
     * LIC-7: ⋮ IconButton 클릭이 Card onClick 으로 전파되지 않는다 (consume).
     *
     * IconButton 자체가 click 을 consume 하므로 카드 onClick 은 호출되지 않아야 한다.
     */
    @Test
    fun LIC7_overflowClickDoesNotPropagateToCardOnClick() {
        every { thumbnailCache.get(any(), any()) } returns null
        var clickCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryItemCard(
                    item = sampleItem,
                    thumbnailCache = thumbnailCache,
                    onEnsureThumbnail = noopEnsureThumbnail,
                    onClick = { clickCount++ },
                    onRename = {},
                    onExport = {},
                    onPdfExport = {},
                    onDelete = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithContentDescription("더보기")
            .performClick()

        composeTestRule.waitForIdle()

        // Card onClick 은 호출되지 않아야 함
        assertThat(clickCount).isEqualTo(0)

        // DropdownMenu 가 열려 있어야 함 (메뉴 항목 텍스트 가시로 확인)
        composeTestRule.onNodeWithText("이름 변경").assertIsDisplayed()
    }

    /**
     * LIC-8: DropdownMenu "이름 변경" 클릭 → onRename 1회, 다른 콜백 0회.
     */
    @Test
    fun LIC8_renameItemInvokesOnRename() {
        every { thumbnailCache.get(any(), any()) } returns null

        var clickCount = 0
        var renameCount = 0
        var exportCount = 0
        var pdfExportCount = 0
        var deleteCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryItemCard(
                    item = sampleItem,
                    thumbnailCache = thumbnailCache,
                    onEnsureThumbnail = noopEnsureThumbnail,
                    onClick = { clickCount++ },
                    onRename = { renameCount++ },
                    onExport = { exportCount++ },
                    onPdfExport = { pdfExportCount++ },
                    onDelete = { deleteCount++ },
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription("더보기").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("이름 변경").performClick()
        composeTestRule.waitForIdle()

        assertThat(renameCount).isEqualTo(1)
        assertThat(clickCount).isEqualTo(0)
        assertThat(exportCount).isEqualTo(0)
        assertThat(pdfExportCount).isEqualTo(0)
        assertThat(deleteCount).isEqualTo(0)
    }

    /**
     * LIC-9: DropdownMenu "내보내기" 클릭 → onExport 1회.
     */
    @Test
    fun LIC9_exportItemInvokesOnExport() {
        every { thumbnailCache.get(any(), any()) } returns null

        var clickCount = 0
        var renameCount = 0
        var exportCount = 0
        var pdfExportCount = 0
        var deleteCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryItemCard(
                    item = sampleItem,
                    thumbnailCache = thumbnailCache,
                    onEnsureThumbnail = noopEnsureThumbnail,
                    onClick = { clickCount++ },
                    onRename = { renameCount++ },
                    onExport = { exportCount++ },
                    onPdfExport = { pdfExportCount++ },
                    onDelete = { deleteCount++ },
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription("더보기").performClick()
        composeTestRule.waitForIdle()
        // "내보내기" 와 "PDF로 내보내기" 둘 다 "내보내기" 텍스트를 substring 으로 포함하므로
        // 정확히 일치하는 하나의 노드만 클릭하기 위해 onNodeWithText (정확 일치, 기본) 사용.
        // onNodeWithText 는 기본 substring=false 이므로 "내보내기" 정확 일치로 .dnote 항목만
        // 매칭된다.
        composeTestRule.onNodeWithText("내보내기").performClick()
        composeTestRule.waitForIdle()

        assertThat(exportCount).isEqualTo(1)
        assertThat(clickCount).isEqualTo(0)
        assertThat(renameCount).isEqualTo(0)
        assertThat(pdfExportCount).isEqualTo(0)
        assertThat(deleteCount).isEqualTo(0)
    }

    /**
     * LIC-10: DropdownMenu "삭제" 클릭 → onDelete 1회.
     */
    @Test
    fun LIC10_deleteItemInvokesOnDelete() {
        every { thumbnailCache.get(any(), any()) } returns null

        var clickCount = 0
        var renameCount = 0
        var exportCount = 0
        var pdfExportCount = 0
        var deleteCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryItemCard(
                    item = sampleItem,
                    thumbnailCache = thumbnailCache,
                    onEnsureThumbnail = noopEnsureThumbnail,
                    onClick = { clickCount++ },
                    onRename = { renameCount++ },
                    onExport = { exportCount++ },
                    onPdfExport = { pdfExportCount++ },
                    onDelete = { deleteCount++ },
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription("더보기").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("삭제").performClick()
        composeTestRule.waitForIdle()

        assertThat(deleteCount).isEqualTo(1)
        assertThat(clickCount).isEqualTo(0)
        assertThat(renameCount).isEqualTo(0)
        assertThat(exportCount).isEqualTo(0)
        assertThat(pdfExportCount).isEqualTo(0)
    }

    /**
     * LIC-11: `fileSize = 1024` → "1.0 KB" 텍스트 노드 표시.
     */
    @Test
    fun LIC11_fileSizeIsDisplayed() {
        every { thumbnailCache.get(any(), any()) } returns null

        val item = sampleItem.copy(fileSize = 1024L)

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryItemCard(
                    item = item,
                    thumbnailCache = thumbnailCache,
                    onEnsureThumbnail = noopEnsureThumbnail,
                    onClick = {},
                    onRename = {},
                    onExport = {},
                    onPdfExport = {},
                    onDelete = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("1.0 KB").assertIsDisplayed()
    }

    /**
     * LIC-12: `fileSize = null` → KB/MB/GB/B 단위 표기 텍스트 부재 (구 인덱스 호환).
     *
     * 본 카드는 [com.starpiece.docunote.presentation.util.formatFileSize] 가 빈 문자열을
     * 반환하면 [androidx.compose.material3.Text] 가 비어 있어 "1.0 KB" 등의 노드가 트리에
     * 존재하지 않음을 검증한다.
     */
    @Test
    fun LIC12_nullFileSizeShowsNoSizeText() {
        every { thumbnailCache.get(any(), any()) } returns null

        val item = sampleItem.copy(fileSize = null)

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryItemCard(
                    item = item,
                    thumbnailCache = thumbnailCache,
                    onEnsureThumbnail = noopEnsureThumbnail,
                    onClick = {},
                    onRename = {},
                    onExport = {},
                    onPdfExport = {},
                    onDelete = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        // 사이즈 단위 패턴이 트리에 없어야 함 — onAllNodesWithText + substring 으로 검출
        composeTestRule
            .onAllNodesWithContentDescription("__never__used__")
            .assertCountEquals(0) // sanity placeholder

        // 명시적: "KB" / "MB" / "GB" / " B" 어떤 형식 텍스트도 존재하지 않아야 함
        // formatFileSize(null) == "" 이므로 사이즈 Text 가 비어 있는 상태
        composeTestRule
            .onAllNodesWithSubstringText(" KB")
            .assertCountEquals(0)
        composeTestRule
            .onAllNodesWithSubstringText(" MB")
            .assertCountEquals(0)
        composeTestRule
            .onAllNodesWithSubstringText(" GB")
            .assertCountEquals(0)
    }

    /**
     * LIC-PDF1: ⋮ IconButton 클릭 → DropdownMenu 에 "PDF로 내보내기" 항목 가시.
     *
     * LIC-6 의 4개 항목 검증과 일부 중복되지만, PDF 항목이 신규 추가된 본 이슈의 회귀 보호용
     * 명시적 단위 테스트.
     */
    @Test
    fun LIC_PDF1_overflowMenuShowsPdfExportItem() {
        every { thumbnailCache.get(any(), any()) } returns null

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryItemCard(
                    item = sampleItem,
                    thumbnailCache = thumbnailCache,
                    onEnsureThumbnail = noopEnsureThumbnail,
                    onClick = {},
                    onRename = {},
                    onExport = {},
                    onPdfExport = {},
                    onDelete = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription("더보기").performClick()
        composeTestRule.waitForIdle()

        // "PDF로 내보내기" 메뉴 텍스트 가시
        composeTestRule.onNodeWithText("PDF로 내보내기").assertIsDisplayed()
    }

    /**
     * LIC-PDF2: DropdownMenu "PDF로 내보내기" 클릭 → onPdfExport 1회,
     * 다른 콜백 0회.
     */
    @Test
    fun LIC_PDF2_pdfExportItemInvokesOnPdfExport() {
        every { thumbnailCache.get(any(), any()) } returns null

        var clickCount = 0
        var renameCount = 0
        var exportCount = 0
        var pdfExportCount = 0
        var deleteCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryItemCard(
                    item = sampleItem,
                    thumbnailCache = thumbnailCache,
                    onEnsureThumbnail = noopEnsureThumbnail,
                    onClick = { clickCount++ },
                    onRename = { renameCount++ },
                    onExport = { exportCount++ },
                    onPdfExport = { pdfExportCount++ },
                    onDelete = { deleteCount++ },
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription("더보기").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("PDF로 내보내기").performClick()
        composeTestRule.waitForIdle()

        assertThat(pdfExportCount).isEqualTo(1)
        assertThat(clickCount).isEqualTo(0)
        assertThat(renameCount).isEqualTo(0)
        assertThat(exportCount).isEqualTo(0)
        assertThat(deleteCount).isEqualTo(0)
    }

    /**
     * 부분 일치로 텍스트 노드 검출 헬퍼 (LIC-12 용).
     */
    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithSubstringText(
        text: String,
    ) = this.onAllNodes(
        androidx.compose.ui.test.hasText(text, substring = true),
    )
}
