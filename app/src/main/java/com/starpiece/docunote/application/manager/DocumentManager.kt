package com.starpiece.docunote.application.manager

import android.content.Context
import android.net.Uri
import android.util.Log
import com.starpiece.docunote.data.file.FileManager
import com.starpiece.docunote.data.file.SafFileBridge
import com.starpiece.docunote.data.serializer.DocumentSerializer
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.editor.TextEditorEngineImpl
import com.starpiece.docunote.domain.exception.IOException as DomainIOException
import com.starpiece.docunote.domain.exception.InvalidDocumentException
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.application.viewstate.DocumentViewState
import com.starpiece.docunote.application.viewstate.SavingState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * 문서 관리자 (DOCUNOTE-64 Stage 1)
 *
 * EditorViewModel에서 문서 I/O 관련 책임을 분리한 클래스입니다.
 * 문서 생성, 저장, 불러오기 기능을 담당합니다.
 *
 * 책임:
 * - 새 문서 생성
 * - 파일 경로 기반 문서 저장/불러오기 (DocumentRepository 위임)
 * - URI 기반 문서 저장/불러오기 (FileManager 위임 — DOCUNOTE-125)
 * - TextEditorEngine 및 LayoutEngine과의 연동
 *
 * 분리된 함수:
 * - createNewDocument()
 * - saveDocument(path)
 * - loadDocument(path)
 * - saveDocumentToUri(uri, context)
 * - loadDocumentFromUri(uri, context)
 *
 * # P1.5: DocumentSerializer 의존성 주입 추가 (DOCUNOTE-64)
 * - Clean Architecture 원칙 준수 (DIP)
 * - 테스트 가능성 향상 (Mock DocumentSerializer 주입)
 * - 향후 .docx serializer 교체 시 확장 용이
 *
 * # DOCUNOTE-125: FileManager 의존성 추가, ContentResolver 직접 호출 제거
 * - URI 메서드의 atomic write 자동 적용 (사용자 데이터 보호)
 * - SRP 강화: ContentResolver (Android API) 직접 의존 제거
 * - `context` 매개변수는 호환 유지 (DOCUNOTE-126에서 정리 예정)
 *
 * # DOCUNOTE-138: saveToLibrary 추가 + dnoteSerializer 의존성 추가
 *
 * - [saveToLibrary] 메서드 추가 — Library 흐름 전용 저장 (sourceUri + displayName + onSaved 람다)
 * - [dnoteSerializer]: `displayName` overload 호출을 위해 구체 타입 직접 의존
 *   (DOCUNOTE-134 [LocalLibraryRepository] 와 동일 패턴)
 * - SAF Export 메서드 ([saveDocumentToUri] / [loadDocumentFromUri]) 는 Deprecated 처리
 *
 * # DOCUNOTE-149 Stage 4: FileManager Hybrid SafFileBridge (D2 = C)
 *
 * - SAF Uri 흐름은 [SafFileBridge] 위임 — [FileManager] interface 의 Uri 오버로드 제거에 따른 정합
 * - atomic write 정책 봉인 보존 (LocalFileManager.newTmpFile() internal API 활용)
 * - [saveDocumentToUri] / [loadDocumentFromUri] 는 [SafFileBridge] 호출
 * - path 기반 흐름은 [FileManager] 그대로 사용 ([saveToLibrary] 등)
 *
 * @property textEditorEngine 텍스트 편집 엔진
 * @property documentRepository 문서 저장소
 * @property layoutEngine 레이아웃 엔진
 * @property onDocumentChanged 문서 변경 콜백
 * @property serializer Document 직렬화/역직렬화 담당 (DOCUNOTE-126: DI 강제, default 값 제거)
 * @property fileManager 파일 시스템 Stream 매니저 (DOCUNOTE-125, path 모드)
 * @property safFileBridge SAF Uri ↔ atomic 정책 어댑터 (DOCUNOTE-149 Stage 4, uri 모드)
 * @property dnoteSerializer .dnote 형식 직렬화기 (DOCUNOTE-138: displayName overload 호출용)
 */
class DocumentManager(
    private val textEditorEngine: TextEditorEngine,
    private val documentRepository: DocumentRepository,
    private val layoutEngine: LayoutEngine,
    private val onDocumentChanged: (Document) -> Unit,
    private val serializer: DocumentSerializer,  // DOCUNOTE-126: default 값 제거 (DI 강제)
    private val fileManager: FileManager,
    private val safFileBridge: SafFileBridge,  // DOCUNOTE-149 Stage 4: SAF Uri 흐름 위임
    private val dnoteSerializer: DnoteDocumentSerializer  // DOCUNOTE-138: displayName overload 호출용
) {
    companion object {
        private const val TAG = "DocumentManager"
    }

    // Phase 3 Stage 8-3: StateFlow 추가
    private val _documentState = MutableStateFlow(DocumentViewState())
    val documentState: StateFlow<DocumentViewState> = _documentState.asStateFlow()

    /**
     * 현재 문서 조회 (Phase 3 Stage 7)
     *
     * EditorScreen에서 렌더링할 Document를 가져오는 메서드입니다.
     *
     * @return 현재 편집 중인 Document
     */
    fun getDocument(): Document {
        return textEditorEngine.getDocument()
    }

    /**
     * 줌 레벨 설정 (Phase 3 Stage 8-3)
     *
     * @param level 줌 레벨 (1.0 = 100%)
     */
    fun setZoomLevel(level: Float) {
        _documentState.value = _documentState.value.copy(zoomLevel = level)
    }

    /**
     * 문서 수정 여부 설정 (Phase 3 Stage 8-3)
     *
     * @param modified 문서가 수정되었는지 여부
     */
    fun markModified(modified: Boolean) {
        _documentState.value = _documentState.value.copy(documentModified = modified)
    }

    /**
     * 페이지 상태 업데이트 (Phase 3 Stage 8-3)
     *
     * @param current 현재 페이지 번호 (1-based)
     * @param total 전체 페이지 수
     */
    fun updatePageState(current: Int, total: Int) {
        _documentState.value = _documentState.value.copy(
            currentPage = current,
            totalPages = total
        )
    }

    /**
     * Undo/Redo 상태 업데이트 (Phase 3 Stage 8-3)
     *
     * CommandManager의 canUndo/canRedo 상태를 반영합니다.
     *
     * @param canUndo Undo 가능 여부
     * @param canRedo Redo 가능 여부
     */
    fun updateUndoRedoState(canUndo: Boolean, canRedo: Boolean) {
        _documentState.value = _documentState.value.copy(
            canUndo = canUndo,
            canRedo = canRedo
        )
    }

    /**
     * 새 문서 생성
     *
     * TextEditorEngine에서 이미 빈 문서가 생성되어 있으므로,
     * 문서 상태를 콜백을 통해 전달합니다.
     *
     * MVP Phase 1:
     * - TextEditorEngine의 현재 문서를 가져와서 전달
     * - 커서는 문서 시작 위치
     */
    fun createNewDocument() {
        // MVP: TextEditorEngine에서 이미 빈 문서 생성됨
        val document = textEditorEngine.getCursorPosition().section.parentDocument ?: Document()
        onDocumentChanged(document)
    }

    /**
     * 문서 저장
     *
     * 현재 편집 중인 문서를 지정된 경로에 저장합니다.
     *
     * MVP Phase 1:
     * - JSON 형식으로 저장
     * - 동기식 저장 (UI 차단)
     *
     * Phase 2:
     * - 비동기 저장 (Progress Dialog)
     * - 자동 저장 (Auto-save)
     * - .docx 형식 지원
     *
     * @param path 저장할 파일 경로 (절대 경로)
     * @throws com.starpiece.docunote.domain.exception.InvalidDocumentException 문서 검증 실패
     * @throws com.starpiece.docunote.domain.exception.SerializationException 직렬화 실패
     * @throws com.starpiece.docunote.domain.exception.IOException 파일 쓰기 실패
     */
    suspend fun saveDocument(path: String) {
        _documentState.value = _documentState.value.copy(savingState = SavingState.Saving)

        try {
            val document = textEditorEngine.getDocument()
            documentRepository.saveDocument(document, path)
            _documentState.value = _documentState.value.copy(
                savingState = SavingState.Idle,
                documentModified = false
            )
            Log.d(TAG, "Document saved to: $path")
        } catch (e: Exception) {
            _documentState.value = _documentState.value.copy(
                savingState = SavingState.Error(e.message ?: "Unknown error")
            )
            throw e
        }
    }

    /**
     * 문서 불러오기
     *
     * 지정된 경로의 파일에서 문서를 로드하고 편집기에 표시합니다.
     *
     * MVP Phase 1:
     * - JSON 형식에서 로드
     * - 커서를 문서 시작으로 이동
     * - 레이아웃 재계산
     *
     * Phase 2:
     * - 이전 커서 위치 복원
     * - 최근 문서 목록 업데이트
     * - .docx 형식 지원
     *
     * @param path 불러올 파일 경로 (절대 경로)
     * @throws com.starpiece.docunote.domain.exception.FileNotFoundException 파일이 존재하지 않는 경우
     * @throws com.starpiece.docunote.domain.exception.InvalidDocumentException 문서 검증 실패
     * @throws com.starpiece.docunote.domain.exception.DeserializationException 역직렬화 실패
     * @throws com.starpiece.docunote.domain.exception.IOException 파일 읽기 실패
     */
    suspend fun loadDocument(path: String) {
        val document = documentRepository.loadDocument(path)
        (textEditorEngine as? TextEditorEngineImpl)?.setDocument(document)
        layoutEngine.calculateLayout(document)
        onDocumentChanged(document)
        Log.d(TAG, "Document loaded from: $path")
    }

    /**
     * Library 흐름 저장 (DOCUNOTE-138, Planning P11).
     *
     * 현재 편집 중인 [Document] 를 [sourceUri] 절대 경로에 .dnote 형식으로 저장하고,
     * 저장 성공 시 [onSaved] 콜백을 호출한다 (썸네일 갱신 등 후속 작업용).
     *
     * # 콜백 패턴 채택 근거 (Planning P11)
     *
     * Document Management 모듈이 Library 모듈을 직접 의존하지 않도록 (DIP 준수) 람다 콜백으로
     * `LibraryRepository.notifyDocumentSaved` 호출 시점만 노출한다. 결선 책임은
     * [com.starpiece.docunote.presentation.compose.screens.editor.EditorScreenHost] 가 담당.
     *
     * # 흐름
     *
     * 1. `savingState = Saving`
     * 2. Document 검증 ([Document.validate]) — 실패 시 [InvalidDocumentException]
     * 3. [FileManager.writeAtomic] 으로 tmp + 복사 패턴 (사용자 데이터 보호)
     * 4. [DnoteDocumentSerializer.serialize] (displayName overload) 호출
     * 5. `savingState = Idle`, `documentModified = false`
     * 6. [onSaved] 콜백 호출 (suspend) — 백그라운드 썸네일 트리거
     * 7. [Result.success] 반환
     *
     * # 실패 처리
     *
     * - 검증 실패: [Result.failure] + `savingState = Error`
     * - I/O 실패: [Result.failure] + `savingState = Error` + tmp 파일 보존
     * - [onSaved] 콜백 자체 실패: 로그만 — 저장 자체는 성공 (Result.success)
     *
     * # 사용 예시
     *
     * ```kotlin
     * documentManager.saveToLibrary(
     *     sourceUri = item.sourceUri,
     *     displayName = item.displayName,
     *     onSaved = { saved -> libraryRepository.notifyDocumentSaved(item.id, saved) }
     * ).onFailure { e -> Log.e(TAG, "Save failed", e) }
     * ```
     *
     * @param sourceUri 저장 대상 절대 경로 (LibraryItem.sourceUri)
     * @param displayName manifest.displayName 영속화 값 (DOCUNOTE-134, formatVersion 1.1)
     * @param onSaved 저장 성공 후 호출되는 suspend 콜백 (썸네일 트리거 등)
     * @return [Result.success] 시 Unit, 실패 시 cause 포함 [Result.failure]
     */
    suspend fun saveToLibrary(
        sourceUri: String,
        displayName: String,
        onSaved: suspend (Document) -> Unit
    ): Result<Unit> {
        return withContext(Dispatchers.IO) {
            _documentState.value = _documentState.value.copy(savingState = SavingState.Saving)

            try {
                val document = textEditorEngine.getDocument()

                // 검증
                if (!document.validate()) {
                    throw InvalidDocumentException("Cannot save invalid document")
                }

                // FileManager.writeAtomic 으로 tmp + 복사 패턴 적용 (사용자 데이터 보호)
                fileManager.writeAtomic(sourceUri) { outputStream ->
                    dnoteSerializer.serialize(document, outputStream, displayName = displayName)
                }

                _documentState.value = _documentState.value.copy(
                    savingState = SavingState.Idle,
                    documentModified = false
                )
                Log.d(TAG, "Document saved to library: sourceUri=$sourceUri, displayName=$displayName")

                // 저장 성공 후 콜백 호출 (썸네일 갱신 등)
                // 콜백 자체 실패는 저장 결과에 영향 없음 — 로그만 남김
                try {
                    onSaved(document)
                } catch (e: Exception) {
                    Log.w(TAG, "onSaved callback failed (save succeeded): ${e.message}", e)
                }

                Result.success(Unit)

            } catch (e: InvalidDocumentException) {
                _documentState.value = _documentState.value.copy(
                    savingState = SavingState.Error(e.message ?: "Invalid document")
                )
                Log.e(TAG, "Invalid document: ${e.message}", e)
                Result.failure(e)
            } catch (e: DomainIOException) {
                _documentState.value = _documentState.value.copy(
                    savingState = SavingState.Error(e.message ?: "IO error")
                )
                Log.e(TAG, "IO error: ${e.message}", e)
                Result.failure(e)
            } catch (e: IOException) {
                _documentState.value = _documentState.value.copy(
                    savingState = SavingState.Error(e.message ?: "IO error")
                )
                Log.e(TAG, "IO error: ${e.message}", e)
                Result.failure(e)
            } catch (e: SecurityException) {
                _documentState.value = _documentState.value.copy(
                    savingState = SavingState.Error(e.message ?: "Security error")
                )
                Log.e(TAG, "Security error: ${e.message}", e)
                Result.failure(e)
            } catch (e: Exception) {
                _documentState.value = _documentState.value.copy(
                    savingState = SavingState.Error(e.message ?: "Unknown error")
                )
                Log.e(TAG, "Unexpected error: ${e.message}", e)
                Result.failure(e)
            }
        }
    }

    /**
     * URI를 통해 문서 저장 (SAF 지원).
     *
     * Storage Access Framework를 통해 사용자가 선택한 위치에 문서를 저장합니다.
     *
     * # DOCUNOTE-125: FileManager 위임으로 atomic write 자동 적용
     * - 기존: ContentResolver.openOutputStream 직접 호출 → 부분 쓰기 위험
     * - 변경: FileManager.writeAtomic(uri) { ... } → cache tmp + 복사 패턴
     *
     * # DOCUNOTE-138: Deprecated
     * - SAF Export 흐름은 본 이슈 범위 외 (Planning P9). Library 통합 저장은 [saveToLibrary] 사용.
     * - 별도 이슈에서 Export 메뉴 도입 시 본 메서드 재활용 또는 제거 예정.
     *
     * @param uri 저장 위치 URI (SAF CREATE_DOCUMENT 결과)
     * @param context Context (호환 유지용; FileManager가 자체 Context 보유하므로 미사용 — DOCUNOTE-126에서 제거 예정)
     * @return Result<Unit> 성공/실패 결과
     *
     * 사용 예시:
     * ```kotlin
     * viewModelScope.launch {
     *     val result = documentManager.saveDocumentToUri(uri, context)
     *     result.fold(
     *         onSuccess = { showToast("저장 완료") },
     *         onFailure = { e -> showToast("저장 실패: ${e.message}") }
     *     )
     * }
     * ```
     */
    @Deprecated(
        "DOCUNOTE-138: SAF Export 는 본 이슈 범위 외. Library 통합 저장은 saveToLibrary 사용.",
        ReplaceWith("saveToLibrary(sourceUri, displayName, onSaved)")
    )
    @Suppress("UNUSED_PARAMETER")
    suspend fun saveDocumentToUri(uri: Uri, context: Context): Result<Unit> {
        return withContext(Dispatchers.IO) {
            _documentState.value = _documentState.value.copy(savingState = SavingState.Saving)

            try {
                val document = textEditorEngine.getDocument()

                // 문서 검증
                if (!document.validate()) {
                    throw IllegalStateException("Cannot save invalid document")
                }

                // SafFileBridge.writeAtomic 위임 (DOCUNOTE-149 Stage 4: D2 = C Hybrid)
                // - DOCUNOTE-125 atomic 정책 봉인 보존 (LocalFileManager.newTmpFile() 위임)
                // - FileManager interface Uri 오버로드 제거에 따른 정합
                // tmp 파일에 직렬화 후 URI로 복사 → 사용자 데이터 보호
                safFileBridge.writeAtomic(uri) { outputStream ->
                    serializer.serialize(document, outputStream)
                }

                _documentState.value = _documentState.value.copy(
                    savingState = SavingState.Idle,
                    documentModified = false
                )
                Log.d(TAG, "Document saved to URI: $uri")
                Result.success(Unit)

            } catch (e: IllegalStateException) {
                _documentState.value = _documentState.value.copy(
                    savingState = SavingState.Error(e.message ?: "Invalid document")
                )
                Log.e(TAG, "Invalid document: ${e.message}", e)
                Result.failure(e)
            } catch (e: DomainIOException) {
                _documentState.value = _documentState.value.copy(
                    savingState = SavingState.Error(e.message ?: "IO error")
                )
                Log.e(TAG, "IO error: ${e.message}", e)
                Result.failure(e)
            } catch (e: IOException) {
                _documentState.value = _documentState.value.copy(
                    savingState = SavingState.Error(e.message ?: "IO error")
                )
                Log.e(TAG, "IO error: ${e.message}", e)
                Result.failure(e)
            } catch (e: SecurityException) {
                _documentState.value = _documentState.value.copy(
                    savingState = SavingState.Error(e.message ?: "Security error")
                )
                Log.e(TAG, "Security error: ${e.message}", e)
                Result.failure(e)
            } catch (e: Exception) {
                _documentState.value = _documentState.value.copy(
                    savingState = SavingState.Error(e.message ?: "Unknown error")
                )
                Log.e(TAG, "Unexpected error: ${e.message}", e)
                Result.failure(IOException("Failed to save document", e))
            }
        }
    }

    /**
     * URI를 통해 문서 불러오기 (SAF 지원).
     *
     * Storage Access Framework를 통해 사용자가 선택한 파일을 불러옵니다.
     *
     * # DOCUNOTE-125: FileManager 위임으로 ContentResolver 의존 제거
     * - 기존: ContentResolver.openInputStream 직접 호출
     * - 변경: FileManager.readStream(uri) { ... } → 자원 close 책임 봉인
     *
     * # DOCUNOTE-138: Deprecated
     * - Library 통합 진입은 [com.starpiece.docunote.presentation.compose.screens.editor.EditorScreenHost]
     *   가 itemId → sourceUri → loadDocument 직접 수행. SAF Import 흐름은 별도 이슈에서 재도입.
     *
     * @param uri 불러올 파일 URI (SAF OPEN_DOCUMENT 결과)
     * @param context Context (호환 유지용; FileManager가 자체 Context 보유하므로 미사용 — DOCUNOTE-126에서 제거 예정)
     * @return Result<Document> 불러온 Document 또는 에러
     *
     * 사용 예시:
     * ```kotlin
     * viewModelScope.launch {
     *     val result = documentManager.loadDocumentFromUri(uri, context)
     *     result.fold(
     *         onSuccess = { document -> showToast("불러오기 완료") },
     *         onFailure = { e -> showToast("불러오기 실패: ${e.message}") }
     *     )
     * }
     * ```
     */
    @Deprecated(
        "DOCUNOTE-138: SAF Import 는 본 이슈 범위 외. Library 진입은 EditorScreenHost 가 직접 로드.",
        ReplaceWith("documentRepository.loadDocument(path)")
    )
    @Suppress("UNUSED_PARAMETER")
    suspend fun loadDocumentFromUri(uri: Uri, context: Context): Result<Document> {
        return withContext(Dispatchers.IO) {
            try {
                // SafFileBridge.readStream 위임 (DOCUNOTE-149 Stage 4: D2 = C Hybrid)
                // - FileManager interface Uri 오버로드 제거에 따른 정합
                val document = safFileBridge.readStream(uri) { inputStream ->
                    serializer.deserialize(inputStream)
                }

                // 문서 검증
                if (!document.validate()) {
                    throw IllegalStateException("Loaded document is invalid")
                }

                // Document를 TextEditorEngine에 설정
                (textEditorEngine as? TextEditorEngineImpl)?.setDocument(document)

                // 레이아웃 재계산
                layoutEngine.calculateLayout(document)

                // 문서 변경 콜백
                onDocumentChanged(document)

                Log.d(TAG, "Document loaded from URI: $uri")
                Result.success(document)

            } catch (e: java.io.FileNotFoundException) {
                Log.e(TAG, "File not found: ${e.message}", e)
                Result.failure(e)
            } catch (e: IllegalStateException) {
                Log.e(TAG, "Invalid document: ${e.message}", e)
                Result.failure(e)
            } catch (e: DomainIOException) {
                Log.e(TAG, "IO error: ${e.message}", e)
                Result.failure(e)
            } catch (e: IOException) {
                Log.e(TAG, "IO error: ${e.message}", e)
                Result.failure(e)
            } catch (e: SecurityException) {
                Log.e(TAG, "Security error: ${e.message}", e)
                Result.failure(e)
            } catch (e: Exception) {
                Log.e(TAG, "Unexpected error: ${e.message}", e)
                Result.failure(IOException("Failed to load document", e))
            }
        }
    }
}
