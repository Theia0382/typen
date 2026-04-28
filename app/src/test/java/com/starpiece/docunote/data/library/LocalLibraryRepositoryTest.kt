package com.starpiece.docunote.data.library

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.data.file.LocalFileManager
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.exception.FileNotFoundException
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * [LocalLibraryRepository] 단위 테스트 (DOCUNOTE-133 Stage 1 Step 7)
 *
 * # 검증 시나리오 (Planning §2 / 사용자 prompt)
 *
 * - **T1**: createDocument → 파일 생성 + observeAll Flow에 항목 추가
 * - **T2**: observeAll Flow emit 검증 (구독 즉시 현재 값 emit)
 * - **T3**: get(id) → 정확한 LibraryItem
 * - **T4**: get(잘못된 id) → null
 * - **T5**: delete(id) → 파일 삭제 + 인덱스 갱신
 * - **T6**: rename(id) → displayName + modifiedAt 갱신
 * - **T7**: 다중 문서 생성/삭제 라운드트립
 *
 * # 추가 시나리오 (Planning §5.1)
 *
 * - **T8**: get(존재하지 않는 id) → null (T4와 동일)
 * - **T9**: rename(존재하지 않는 id) → false
 * - **T10**: createDocument 시 saveDocument 실패 → 인덱스에 추가되지 않음 (부분 상태 방지)
 * - **T11**: delete(존재하지 않는 id) → false
 * - **T12**: delete(이미 파일이 삭제된 경우) → true (멱등성)
 *
 * # Mock 전략
 *
 * - [LocalFileManager]: 실제 인스턴스 (Robolectric Context, [LocalFileManagerTest] 패턴 참조)
 * - [DocumentRepository]: MockK로 격리 (T10 실패 주입을 위해)
 *
 * @see LocalLibraryRepository
 * @see com.starpiece.docunote.data.file.LocalFileManagerTest
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class LocalLibraryRepositoryTest : BaseTest() {

    private lateinit var fileManager: LocalFileManager
    private lateinit var documentRepository: DocumentRepository
    private lateinit var repository: LocalLibraryRepository

    @Before
    fun setup() {
        // DocunoteApplication.onCreate가 startKoin을 호출하므로 정리
        try {
            stopKoin()
        } catch (e: Exception) {
            // Koin이 시작되지 않은 경우 무시
        }

        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        fileManager = LocalFileManager(context)
        documentRepository = mockk(relaxed = true)

        // 기본 mock 동작: createDocument는 빈 Document 반환
        coEvery { documentRepository.createDocument() } returns Document.createEmpty()
        // saveDocument는 실제로 파일을 생성 (T1, T5, T7 등에서 파일 존재 검증)
        coEvery { documentRepository.saveDocument(any(), any()) } answers {
            val path = secondArg<String>()
            File(path).writeText("test-content")
        }
        // deleteDocument는 실제로 파일을 삭제
        coEvery { documentRepository.deleteDocument(any()) } answers {
            val path = firstArg<String>()
            val file = File(path)
            if (!file.exists()) throw FileNotFoundException("File not found: $path")
            file.delete()
        }

        repository = LocalLibraryRepository(fileManager, documentRepository)
    }

    @After
    fun cleanup() {
        // baseDir 정리
        try {
            val context = ApplicationProvider.getApplicationContext<android.content.Context>()
            val externalDir = context.getExternalFilesDir(null)?.parentFile
            externalDir?.listFiles()?.forEach {
                if (it.isDirectory) it.deleteRecursively()
            }
        } catch (e: Exception) {
            // 정리 실패는 무시
        }
    }

    // -----------------------------------------------------------------
    // T1~T2: createDocument + observeAll
    // -----------------------------------------------------------------

    /** T1: createDocument → 파일 생성 + observeAll Flow에 항목 추가 */
    @Test
    fun createDocument_createsFileAndAddsToFlow() = runTest {
        val item = repository.createDocument()

        // 1. LibraryItem 검증
        assertThat(item.id).isNotEmpty()
        assertThat(item.displayName).isNotEmpty()
        assertThat(item.sourceUri).endsWith(".dnote")
        assertThat(item.createdAt).isAtLeast(0L)
        assertThat(item.modifiedAt).isEqualTo(item.createdAt)
        assertThat(item.thumbnailUri).isNull()
        assertThat(item.previewText).isNull()

        // 2. 디스크 파일 존재 검증
        assertThat(File(item.sourceUri).exists()).isTrue()

        // 3. observeAll Flow에 추가됨
        val items = repository.observeAll().first()
        assertThat(items).hasSize(1)
        assertThat(items.first()).isEqualTo(item)

        // 4. saveDocument 호출 검증
        coVerify(exactly = 1) { documentRepository.saveDocument(any(), eq(item.sourceUri)) }
    }

    /** T2: observeAll Flow emit 검증 (StateFlow 구독 즉시 현재 값 emit) */
    @Test
    fun observeAll_emitsCurrentValueImmediately() = runTest {
        // 빈 상태에서 즉시 emit
        val emptyList = repository.observeAll().first()
        assertThat(emptyList).isEmpty()

        // createDocument 후 변경 emit
        val item = repository.createDocument()
        val updatedList = repository.observeAll().first()
        assertThat(updatedList).hasSize(1)
        assertThat(updatedList.first().id).isEqualTo(item.id)
    }

    // -----------------------------------------------------------------
    // T3~T4: get
    // -----------------------------------------------------------------

    /** T3: get(id) → 정확한 LibraryItem 반환 */
    @Test
    fun get_returnsCorrectItem() = runTest {
        val created = repository.createDocument(displayName = "테스트 문서")

        val retrieved = repository.get(created.id)

        assertThat(retrieved).isEqualTo(created)
        assertThat(retrieved?.displayName).isEqualTo("테스트 문서")
    }

    /** T4: get(잘못된 id) → null 반환 */
    @Test
    fun get_returnsNullForUnknownId() = runTest {
        repository.createDocument()

        val retrieved = repository.get("non-existent-uuid")

        assertThat(retrieved).isNull()
    }

    // -----------------------------------------------------------------
    // T5: delete
    // -----------------------------------------------------------------

    /** T5: delete(id) → 파일 삭제 + 인덱스 갱신 */
    @Test
    fun delete_removesFileAndItem() = runTest {
        val item = repository.createDocument()
        assertThat(File(item.sourceUri).exists()).isTrue()

        val result = repository.delete(item.id)

        assertThat(result).isTrue()
        assertThat(File(item.sourceUri).exists()).isFalse()
        assertThat(repository.observeAll().first()).isEmpty()
        coVerify(exactly = 1) { documentRepository.deleteDocument(eq(item.sourceUri)) }
    }

    /** T11: delete(존재하지 않는 id) → false (Flow 변경 없음) */
    @Test
    fun delete_returnsFalseForUnknownId() = runTest {
        val item = repository.createDocument()

        val result = repository.delete("non-existent-uuid")

        assertThat(result).isFalse()
        // 기존 항목은 유지
        assertThat(repository.observeAll().first()).hasSize(1)
        assertThat(File(item.sourceUri).exists()).isTrue()
    }

    /** T12: delete(이미 파일이 삭제된 경우) → true (멱등성) */
    @Test
    fun delete_returnsTrueWhenFileAlreadyDeleted() = runTest {
        val item = repository.createDocument()

        // 외부에서 파일을 먼저 삭제 (디스크/인덱스 불일치 시뮬레이션)
        File(item.sourceUri).delete()
        assertThat(File(item.sourceUri).exists()).isFalse()

        // delete()는 FileNotFoundException을 흡수하고 인덱스 정리만 진행
        val result = repository.delete(item.id)

        assertThat(result).isTrue()
        assertThat(repository.observeAll().first()).isEmpty()
    }

    // -----------------------------------------------------------------
    // T6: rename
    // -----------------------------------------------------------------

    /** T6: rename(id) → displayName + modifiedAt 갱신, sourceUri 불변 */
    @Test
    fun rename_updatesDisplayNameAndModifiedAt() = runTest {
        val original = repository.createDocument(displayName = "원본")
        val originalSourceUri = original.sourceUri
        val originalCreatedAt = original.createdAt

        // modifiedAt이 createdAt보다 커지도록 약간 대기 — System.currentTimeMillis() 분해능 고려
        Thread.sleep(10)

        val result = repository.rename(original.id, "새 이름")

        assertThat(result).isTrue()
        val renamed = repository.get(original.id)!!
        assertThat(renamed.displayName).isEqualTo("새 이름")
        assertThat(renamed.sourceUri).isEqualTo(originalSourceUri)  // sourceUri 불변
        assertThat(renamed.createdAt).isEqualTo(originalCreatedAt)  // createdAt 불변
        assertThat(renamed.modifiedAt).isAtLeast(originalCreatedAt)  // modifiedAt >= createdAt
    }

    /** T9: rename(존재하지 않는 id) → false (Flow 변경 없음) */
    @Test
    fun rename_returnsFalseForUnknownId() = runTest {
        val item = repository.createDocument(displayName = "원본")

        val result = repository.rename("non-existent-uuid", "새 이름")

        assertThat(result).isFalse()
        // 기존 항목 변경 없음
        val unchanged = repository.get(item.id)!!
        assertThat(unchanged.displayName).isEqualTo("원본")
    }

    // -----------------------------------------------------------------
    // T7: 다중 문서 라운드트립
    // -----------------------------------------------------------------

    /** T7: 다중 문서 생성/삭제 라운드트립 — 인덱스 일관성 유지 */
    @Test
    fun createDelete_multipleDocuments_maintainsConsistency() = runTest {
        // 3개 문서 생성 — generateDefaultFileName은 초 단위 timestamp이므로,
        // 같은 초에 호출되면 같은 파일명이 발생할 수 있다. 이는 LocalFileManager의
        // 본 이슈 단계 보조 메서드 한계 (DOCUNOTE-134에서 UUID 접미사 도입 검토).
        // 테스트에서는 각 호출 사이에 1초 이상 대기하여 파일명 충돌 방지.
        val item1 = repository.createDocument(displayName = "문서 1")
        Thread.sleep(1100)
        val item2 = repository.createDocument(displayName = "문서 2")
        Thread.sleep(1100)
        val item3 = repository.createDocument(displayName = "문서 3")

        // 모든 ID는 고유해야 함 (UUID 보장)
        val ids = listOf(item1.id, item2.id, item3.id)
        assertThat(ids.toSet()).hasSize(3)

        // 모든 sourceUri도 고유해야 함 (1초 간격 보장)
        val uris = listOf(item1.sourceUri, item2.sourceUri, item3.sourceUri)
        assertThat(uris.toSet()).hasSize(3)

        // observeAll에 3개 항목
        val all = repository.observeAll().first()
        assertThat(all).hasSize(3)

        // 중간 항목 삭제
        repository.delete(item2.id)
        val afterDelete = repository.observeAll().first()
        assertThat(afterDelete).hasSize(2)
        assertThat(afterDelete.map { it.id }).containsExactly(item1.id, item3.id).inOrder()

        // 파일 시스템 일관성 검증
        assertThat(File(item1.sourceUri).exists()).isTrue()
        assertThat(File(item2.sourceUri).exists()).isFalse()
        assertThat(File(item3.sourceUri).exists()).isTrue()
    }

    // -----------------------------------------------------------------
    // T10: 부분 상태 방지
    // -----------------------------------------------------------------

    /** T10: createDocument에서 saveDocument 실패 → 인덱스에 추가되지 않음 */
    @Test
    fun createDocument_whenSaveFails_doesNotAddToIndex() = runTest {
        // saveDocument 실패 주입
        coEvery { documentRepository.saveDocument(any(), any()) } throws
            com.starpiece.docunote.domain.exception.IOException("simulated save failure")

        var thrown: Throwable? = null
        try {
            repository.createDocument()
        } catch (e: Throwable) {
            thrown = e
        }

        // 예외 전파 확인
        assertThat(thrown).isNotNull()
        // 인덱스에 추가되지 않음 (부분 상태 방지)
        assertThat(repository.observeAll().first()).isEmpty()
    }
}
