package com.starpiece.docunote.application.library

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.starpiece.docunote.application.notice.ExportKind
import com.starpiece.docunote.application.notice.UserNotice
import com.starpiece.docunote.application.notice.UserNotifier
import com.starpiece.docunote.application.operation.CompletingOperations
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Library 화면의 상태 보유자 — 목록 상태 · 생성 진행 중 · 생성 완료 이동 · 내보내기 대기 칸을 들고, 생성 · 이름 변경 · 삭제를
 * 시작한다.
 *
 * Library 라우트의 백 스택 항목이 소유한다(시작 destination 이라 Editor 로 이동해도 남는다).
 *
 * - **목록**: [uiState] 는 이 ViewModel 이 만들어질 때 한 번 저장소 목록을 구독한다. 첫 로드가 끝나기 전에는
 *   [LibraryUiState.Loading] 이다. 상류 수집이 메인에서 돌아 상태 갱신도 메인이다
 * - **생성 · 이름 변경 · 삭제**: 앱 수명 실행기([CompletingOperations])에서 끝까지 간다 — 화면을 떠나거나 이 ViewModel 이
 *   정리돼도 결과가 같다. 실패는 [UserNotifier] 로 알리고, 취소는 실패로 알리지 않는다. 성공은 목록 변화가 곧 결과다
 * - **연타**: 생성 진행 중에는 새 생성을 받지 않고([creating]), 화면은 그동안 카드 열기도 막는다 — 생성 중 카드로 이동하면
 *   생성 완료 이동이 그 위에 또 쌓인다. 생성이 끝나면 완료 항목 id 를 [openCreated] 로 보낸 뒤 [creating] 을 거짓으로 돌린다
 * - **내보내기 대기 칸**: [SavedStateHandle] 에 두어 선택기가 떠 있는 동안의 Activity 재생성 · 프로세스 복원을 넘어 남는다
 *
 * @param libraryRepository Library 포트
 * @param operations 앱 수명 실행기
 * @param notifier 결과 알림 포트
 * @param logger 실패 로그
 * @param savedState 내보내기 대기 칸 저장소
 */
class LibraryViewModel(
    private val libraryRepository: LibraryRepository,
    private val operations: CompletingOperations,
    private val notifier: UserNotifier,
    private val logger: Logger,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    /** 목록 상태 — 첫 로드 전 [LibraryUiState.Loading], 뒤로 수정 시각 내림차순 목록. */
    val uiState: StateFlow<LibraryUiState> = flow {
        libraryRepository.awaitLoaded()
        emitAll(
            libraryRepository.observeAll().map { items ->
                LibraryUiState.Ready(items.sortedByDescending { it.modifiedAt })
            },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, LibraryUiState.Loading)

    private val _creating = MutableStateFlow(false)

    /** 새 문서를 만드는 중 — 참인 동안 새 생성 · 카드 열기를 받지 않는다. */
    val creating: StateFlow<Boolean> = _creating.asStateFlow()

    private val openCreatedChannel = Channel<String>(Channel.BUFFERED)

    /** 생성이 끝난 항목 id — 화면이 받아 그 항목의 Editor 로 이동한다. */
    val openCreated: Flow<String> = openCreatedChannel.receiveAsFlow()

    /** 새 문서를 만든다 — 만드는 중이면 무시한다. 성공하면 [openCreated] 로 항목 id 를 보낸다. */
    fun createDocument() {
        if (_creating.value) return
        _creating.value = true
        viewModelScope.launch {
            try {
                val created = operations.complete {
                    try {
                        libraryRepository.createDocument()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        logger.error(TAG, "Failed to create new document", t)
                        notifier.notify(UserNotice.CreateFailed)
                        null
                    }
                }
                created?.let { openCreatedChannel.send(it.id) }
            } finally {
                _creating.value = false
            }
        }
    }

    /** [itemId] 의 이름을 [newName] 으로 바꾼다 — 실패하면 알린다. */
    fun rename(itemId: String, newName: String) {
        operations.launch {
            val renamed = try {
                libraryRepository.rename(itemId, newName)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                logger.error(TAG, "Rename failed: $itemId", t)
                false
            }
            if (!renamed) notifier.notify(UserNotice.RenameFailed)
        }
    }

    /** [itemId] 를 지운다 — 실패하면 알린다. */
    fun delete(itemId: String) {
        operations.launch {
            val deleted = try {
                libraryRepository.delete(itemId)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                logger.error(TAG, "Delete failed: $itemId", t)
                false
            }
            if (!deleted) notifier.notify(UserNotice.DeleteFailed)
        }
    }

    /** [kind] 내보내기 선택기를 열기 전에 대상 항목과 제안 파일 이름을 대기 칸에 둔다. */
    fun beginExport(kind: ExportKind, itemId: String, suggestedName: String) {
        savedState[itemIdKey(kind)] = itemId
        savedState[suggestedNameKey(kind)] = suggestedName
    }

    /** [kind] 내보내기 대기 칸을 꺼내며 비운다 — 선택을 취소해도 부른다. 비어 있으면 `null`. */
    fun takePendingExport(kind: ExportKind): PendingExport? {
        val itemId = savedState.remove<String>(itemIdKey(kind))
        val suggestedName = savedState.remove<String>(suggestedNameKey(kind))
        return if (itemId != null && suggestedName != null) PendingExport(itemId, suggestedName) else null
    }

    private companion object {
        const val TAG = "LibraryViewModel"

        fun itemIdKey(kind: ExportKind) = "pendingExport.${kind.name}.itemId"

        fun suggestedNameKey(kind: ExportKind) = "pendingExport.${kind.name}.suggestedName"
    }
}
