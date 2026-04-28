package com.starpiece.docunote.data.library

import android.util.Log
import com.starpiece.docunote.data.file.LocalFileManager
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.exception.FileNotFoundException
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

/**
 * [LibraryRepository]의 로컬 인메모리 구현 (DOCUNOTE-133)
 *
 * # 본 이슈 (DOCUNOTE-133) 단순화 (P4)
 *
 * - 인메모리 [MutableStateFlow]만 보유 — 앱 재시작 시 항목 손실
 * - DOCUNOTE-134에서 `library_index.json` atomic write로 영속화 예정
 *
 * # 동시성 (Mutex)
 *
 * 단일 사용자 가정(Library Module HLD §10.2)이지만,
 * - `createDocument` / `delete` / `rename`은 [Mutex.withLock]으로 직렬화한다.
 * - 인덱스 손상 / 부분 상태 (디스크와 메모리 불일치) 방지.
 *
 * # 부분 상태 방지 (T10)
 *
 * `createDocument`에서 디스크 쓰기 실패 시 인덱스에 추가하지 않는다.
 * 따라서 `_items`는 디스크의 SSoT 부분집합 (orphan 항목 없음)을 유지한다.
 *
 * # 멱등성 (T6)
 *
 * `delete`에서 디스크 파일이 이미 사라진 경우에도 인덱스 정리만 진행하고 `true`를 반환한다.
 * 인덱스 자체에 항목이 없는 경우에만 `false`를 반환한다.
 *
 * @property fileManager [LocalFileManager] (`getAbsolutePath`/`generateDefaultFileName` 보조 메서드 사용)
 * @property documentRepository 단일 문서 I/O 위임 (createDocument / saveDocument / deleteDocument)
 */
class LocalLibraryRepository(
    private val fileManager: LocalFileManager,
    private val documentRepository: DocumentRepository,
) : LibraryRepository {

    companion object {
        private const val TAG = "LocalLibraryRepo"
    }

    private val mutex = Mutex()
    private val _items = MutableStateFlow<List<LibraryItem>>(emptyList())

    override fun observeAll(): Flow<List<LibraryItem>> = _items.asStateFlow()

    override suspend fun get(itemId: String): LibraryItem? =
        _items.value.firstOrNull { it.id == itemId }

    override suspend fun createDocument(displayName: String?): LibraryItem = mutex.withLock {
        val id = UUID.randomUUID().toString()
        val fileName = fileManager.generateDefaultFileName()  // docunote_YYYYMMDD_HHmmss.dnote
        val sourceUri = fileManager.getAbsolutePath(fileName)
        val now = System.currentTimeMillis()

        // 빈 Document를 즉시 디스크에 저장 (LibraryItem과 파일 1:1 일관성, P5)
        val emptyDocument = documentRepository.createDocument()
        try {
            documentRepository.saveDocument(emptyDocument, sourceUri)
        } catch (e: Exception) {
            // 부분 상태 방지: 인덱스에 추가하지 않음 (T10)
            Log.e(TAG, "Failed to save empty document at $sourceUri", e)
            throw e
        }

        val item = LibraryItem(
            id = id,
            displayName = displayName ?: deriveDisplayName(fileName),
            sourceUri = sourceUri,
            createdAt = now,
            modifiedAt = now,
        )
        _items.update { it + item }
        Log.d(TAG, "Created LibraryItem: id=$id, sourceUri=$sourceUri")
        item
    }

    override suspend fun delete(itemId: String): Boolean = mutex.withLock {
        val item = _items.value.firstOrNull { it.id == itemId } ?: return@withLock false

        try {
            documentRepository.deleteDocument(item.sourceUri)
        } catch (e: FileNotFoundException) {
            // 멱등성 (T6): 이미 디스크에서 삭제된 경우에도 인덱스 정리 진행
            Log.w(TAG, "File already deleted: ${item.sourceUri}")
        }

        _items.update { list -> list.filterNot { it.id == itemId } }
        Log.d(TAG, "Deleted LibraryItem: id=$itemId")
        true
    }

    override suspend fun rename(itemId: String, newName: String): Boolean = mutex.withLock {
        require(newName.isNotBlank()) { "newName must not be blank" }

        var changed = false
        val now = System.currentTimeMillis()
        _items.update { list ->
            list.map { item ->
                if (item.id == itemId) {
                    changed = true
                    // modifiedAt은 항상 createdAt 이상이어야 함 (LibraryItem.init 검증)
                    item.copy(displayName = newName, modifiedAt = maxOf(now, item.createdAt))
                } else {
                    item
                }
            }
        }
        if (changed) Log.d(TAG, "Renamed LibraryItem: id=$itemId, newName=$newName")
        changed
    }

    /**
     * 파일명에서 표시 이름 파생 (확장자 제거).
     *
     * 예: `docunote_20260428_114829.dnote` → `docunote_20260428_114829`
     */
    private fun deriveDisplayName(fileName: String): String =
        fileName.removeSuffix(".dnote")
}
