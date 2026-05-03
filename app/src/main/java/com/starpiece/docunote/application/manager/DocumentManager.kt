package com.starpiece.docunote.application.manager

import android.util.Log
import com.starpiece.docunote.data.file.FileManager
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentMetadata
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.document.validation.DocumentValidator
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
import java.time.Instant

/**
 * 문서 관리자 (DOCUNOTE-64 Stage 1)
 *
 * EditorViewModel에서 문서 I/O 관련 책임을 분리한 클래스입니다.
 * 문서 생성, 저장, 불러오기 기능을 담당합니다.
 *
 * 책임:
 * - 새 문서 생성
 * - 파일 경로 기반 문서 저장/불러오기 (DocumentRepository 위임)
 * - Library 흐름 저장 ([saveToLibrary]) — DOCUNOTE-138
 * - TextEditorEngine 및 LayoutEngine과의 연동
 *
 * 분리된 함수:
 * - createNewDocument()
 * - saveDocument(path)
 * - loadDocument(path)
 * - saveToLibrary(sourceUri, displayName, onSaved)
 *
 * # DOCUNOTE-125: FileManager 의존성 추가, ContentResolver 직접 호출 제거
 * - path 기반 atomic write 적용 (사용자 데이터 보호)
 * - SRP 강화: ContentResolver (Android API) 직접 의존 제거
 *
 * # DOCUNOTE-138: saveToLibrary 추가 + dnoteSerializer 의존성 추가
 *
 * - [saveToLibrary] 메서드 추가 — Library 흐름 전용 저장 (sourceUri + displayName + onSaved 람다)
 * - [dnoteSerializer]: `displayName` overload 호출을 위해 구체 타입 직접 의존
 *   (DOCUNOTE-134 [com.starpiece.docunote.data.repository.LocalLibraryRepository] 와 동일 패턴)
 *
 * # DOCUNOTE-149 Stage 10 (D4 + UDQ-3): SAF Export/Import dead code 제거
 *
 * 제거된 책임 (외부 호출 사이트 0건 실측 검증):
 * - `saveDocumentToUri(uri, context)` — DOCUNOTE-138 부터 Deprecated, MainActivity SAF
 *   launcher 흐름이 본 Stage 에서 함께 제거됨에 따라 dead code 가 됨.
 * - `loadDocumentFromUri(uri, context)` — 동일 사유.
 * - `safFileBridge: SafFileBridge` ctor 의존 — 위 두 메서드에서만 사용되었으므로 함께 제거.
 *   `SafFileBridge` 클래스 자체는 [com.starpiece.docunote.data.file.SafFileBridge] 에 보존
 *   (단위 테스트 + 향후 SAF 재설계 가능성 — DOCUNOTE-138 후속 이슈에서 재검토).
 * - `serializer: DocumentSerializer` ctor 의존 — 위 두 Deprecated 메서드 본체에서만 사용되었으므로
 *   함께 제거. path 모드 ([saveDocument] / [loadDocument]) 는 [DocumentRepository] 가 내부적으로
 *   serializer 를 보유하며, Library 흐름 ([saveToLibrary]) 는 [dnoteSerializer] 직접 사용.
 *
 * # DOCUNOTE-151 Stage 4 (UDQ-3 옵션 B + R-NEW1 회복 + D7 displayName SSoT)
 *
 * - **UDQ-3 옵션 B (modifiedAt 자동 갱신)**: [saveToLibrary] 가 save 직전 자동으로
 *   `metadata.modifiedAt = Instant.now()` 갱신. Editor / ViewModel 호출처는 displayName
 *   변경만 명시적으로 수행하면 되며, modifiedAt 은 본 Manager 가 책임 (호출처 단순화).
 * - **R-NEW1 회복**: v1 의 [Document]`.validate()` 가 v2 에서 폐기됨 — 본 Manager 의
 *   검증 호출 경로도 [DocumentValidator.validate] (외부 검증기) 로 동기화.
 * - **D7 displayName SSoT 동기화**: [saveToLibrary] 호출 시 전달된 [displayName] 인자를
 *   `Document.metadata.displayName` 에 반영한 뒤 [DnoteDocumentSerializer.serialize]
 *   1-arg 호출. 2-arg displayName overload 폐기에 따른 호출 패턴 재정렬.
 *
 * # SAF Save/Load 흐름이 필요할 때
 *
 * Library Module 의 Import / Export 흐름 (`LibraryRepository.importFromStream` /
 * `exportToStream` / `exportToPdfStream`) 를 사용하세요. 본 클래스는 더 이상 SAF Uri 를
 * 직접 처리하지 않습니다.
 *
 * @property textEditorEngine 텍스트 편집 엔진
 * @property documentRepository 문서 저장소
 * @property layoutEngine 레이아웃 엔진
 * @property onDocumentChanged 문서 변경 콜백
 * @property fileManager 파일 시스템 Stream 매니저 (DOCUNOTE-125, path 모드)
 * @property dnoteSerializer .dnote 형식 직렬화기 (DOCUNOTE-138: displayName overload 호출용)
 */
class DocumentManager(
    private val textEditorEngine: TextEditorEngine,
    private val documentRepository: DocumentRepository,
    private val layoutEngine: LayoutEngine,
    private val onDocumentChanged: (Document) -> Unit,
    private val fileManager: FileManager,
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
     * # 흐름 (DOCUNOTE-151 Stage 4 갱신)
     *
     * 1. `savingState = Saving`
     * 2. **metadata 갱신** (Stage 4): `metadata.displayName ← displayName`,
     *    `metadata.modifiedAt ← Instant.now()` (UDQ-3 옵션 B), `metadata.createdAt`
     *    은 기존 값 보존 (없으면 `Instant.now()` 로 fallback)
     * 3. **Document 검증** ([DocumentValidator.validate], R-NEW1 회복) —
     *    실패 시 [InvalidDocumentException]
     * 4. [FileManager.writeAtomic] 으로 tmp + 복사 패턴 (사용자 데이터 보호)
     * 5. [DnoteDocumentSerializer.serialize] **1-arg** 호출 (D7 — manifest.displayName
     *    이 metadata.displayName 에서 자동 동기화됨, 별도 인자 폐기)
     * 6. `savingState = Idle`, `documentModified = false`
     * 7. [onSaved] 콜백 호출 (suspend) — 백그라운드 썸네일 트리거
     * 8. [Result.success] 반환
     *
     * # UDQ-3 옵션 B — modifiedAt 자동 갱신
     *
     * Editor / ViewModel 호출처는 displayName 변경만 명시적으로 수행하면 되며,
     * `modifiedAt` 은 본 Manager 의 [saveToLibrary] 가 직접 책임 (호출처 단순화).
     * 이는 v0.x 정책 — 향후 협업 / 동시성 모델 도입 시 별도 설계 영역.
     *
     * # D7 — displayName SSoT 동기화
     *
     * displayName 의 단일 진실 공급원 (SSoT) 은 `Document.metadata.displayName` 입니다.
     * 본 메서드는 [displayName] 인자를 받아 메타데이터에 반영한 뒤 1-arg `serialize` 를
     * 호출하므로, manifest.displayName 은 자동으로 메타데이터에서 추출되어 영속화됩니다
     * (별도 displayName 인자 패턴 폐기).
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
     * @param displayName manifest.displayName 영속화 값 — `Document.metadata.displayName`
     *                    에 반영된 뒤 manifest 로 자동 동기화 (D7).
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
                val originalDocument = textEditorEngine.getDocument()

                // Stage 4 — metadata 갱신 (displayName SSoT + modifiedAt 자동 갱신).
                //
                // - displayName: 호출처 인자 그대로 metadata 에 반영 (D7 — SSoT).
                //   serialize 가 metadata.displayName 을 자동 추출하여 manifest 에 영속화.
                // - modifiedAt: Instant.now() 로 갱신 (UDQ-3 옵션 B — Editor / ViewModel 호출처
                //   단순화). createdAt 은 기존 값 보존 (없으면 now 로 fallback).
                // - immutable copy-on-write 패턴 — Document.metadata 는 data class 이므로 copy()
                //   가 안전 (D7 / UDQ-5 결정에 일치).
                val now = Instant.now()
                val previousMetadata = originalDocument.metadata
                val updatedMetadata = previousMetadata?.copy(
                    displayName = displayName,
                    modifiedAt = now
                ) ?: DocumentMetadata(
                    displayName = displayName,
                    createdAt = now,
                    modifiedAt = now
                )
                val document = Document(
                    id = originalDocument.id,
                    pages = originalDocument.pages,
                    metadata = updatedMetadata
                )

                // 검증 (DOCUNOTE-151 Stage 4 R-NEW1 회복: DocumentValidator 외부 검증기)
                try {
                    DocumentValidator.validate(document)
                } catch (e: DomainInvariantViolation) {
                    throw InvalidDocumentException(
                        "Cannot save invalid document (${e.invariantId}: ${e.message})",
                        e
                    )
                }

                // FileManager.writeAtomic 으로 tmp + 복사 패턴 적용 (사용자 데이터 보호).
                // Stage 4 (D7): 1-arg serialize — manifest.displayName 은 metadata.displayName 에서 자동 동기화.
                fileManager.writeAtomic(sourceUri) { outputStream ->
                    dnoteSerializer.serialize(document, outputStream)
                }

                _documentState.value = _documentState.value.copy(
                    savingState = SavingState.Idle,
                    documentModified = false
                )
                Log.d(
                    TAG,
                    "Document saved to library: sourceUri=$sourceUri, " +
                        "displayName=$displayName, modifiedAt=$now"
                )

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

}
