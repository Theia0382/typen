package com.starpiece.docunote.presentation.compose.screens.editor

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * [AutoSaveEffect] 배선층(call-site) 회귀 가드 — AC4-b.
 *
 * # 배경
 *
 * `performSave` 가 본문 영속화 경로([LibraryRepository.saveDocument])를 호출하지 않고
 * 메타 알림만 수행하면 편집 내용이 디스크에 기록되지 않아 데이터가 유실된다(실제 발생한 회귀).
 * 본 테스트는 그 배선 지점을 고정한다 — `performSave` 가 `saveDocument(item.id, document)` 를
 * 정확한 인자로 호출함을 검증한다. 호출이 빠지거나 다른 경로로 바뀌면 RED.
 *
 * # 테스트 범위
 *
 * `performSave` 는 Compose 비의존 `internal suspend` 함수이므로 Robolectric 없이 JVM 단위
 * 테스트로 직접 호출·검증한다. debounce / flush 흐름(Compose Effect)은 본 테스트 범위 밖.
 *
 * @see AutoSaveEffect
 * @see performSave
 */
class AutoSaveEffectWiringTest {

    private fun libraryItem(id: String): LibraryItem =
        LibraryItem(
            id = id,
            displayName = "wiring-$id",
            sourceUri = "/tmp/library/$id.dnote",
            createdAt = 0L,
            modifiedAt = 0L,
        )

    /**
     * AC4-b: `performSave` 가 `libraryRepository.saveDocument(item.id, document)` 를
     * 정확한 인자로 1회 호출함을 고정.
     */
    @Test
    fun performSave_routesToSaveDocumentWithItemIdAndDocument() = runTest {
        val libraryRepository = mockk<LibraryRepository>(relaxed = true)
        val item = libraryItem("wiring-1")
        val document = Document.createEmpty()

        performSave(document, libraryRepository, item)

        coVerify(exactly = 1) { libraryRepository.saveDocument(item.id, document) }
    }

    /**
     * AC4-b: `saveDocument` 가 실패(예외)해도 `performSave` 는 `runCatching` 으로 흡수해
     * 전파하지 않음 — flush 경로(runBlocking/launch)의 크래시/ANR 회피.
     */
    @Test
    fun performSave_swallowsSaveDocumentFailure() = runTest {
        val libraryRepository = mockk<LibraryRepository>()
        val item = libraryItem("wiring-2")
        val document = Document.createEmpty()
        io.mockk.coEvery { libraryRepository.saveDocument(any(), any()) } throws RuntimeException("disk full")

        // 예외가 전파되지 않아야 한다 (runCatching 흡수)
        performSave(document, libraryRepository, item)

        coVerify(exactly = 1) { libraryRepository.saveDocument(item.id, document) }
    }
}
