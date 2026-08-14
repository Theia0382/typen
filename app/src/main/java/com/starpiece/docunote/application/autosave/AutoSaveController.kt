package com.starpiece.docunote.application.autosave

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.common.logging.NoOpLogger
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.domain.library.repository.NoOpSaveFailureStore
import com.starpiece.docunote.domain.library.repository.SaveFailureRecord
import com.starpiece.docunote.domain.library.repository.SaveFailureStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.InputStream
import java.io.OutputStream

/**
 * Editor 자동 저장 오케스트레이션 — 트리거 구독 / debounce / flush / 직렬화 / 상태 생산의
 * 단일 소유자 (Application Layer).
 *
 * # dirty 모델 (트리거 재정의)
 *
 * 트리거를 이벤트 스트림이 아니라 **상태 비교**로 둔다 — `documentVersion` 은 이미 단조 증가
 * counter([com.starpiece.docunote.application.viewmodel.EditorViewModel.documentVersion])이고,
 * 본 컨트롤러가 "디스크에 반영된 마지막 documentVersion" 인 [savedVersion] 을 보유하면
 * `documentVersion > savedVersion` 이 dirty 판정이 된다. 이벤트를 잃을 수 없다 — 상태 비교는
 * 언제든 재평가 가능하므로 채널 기반 트리거의 소비자 취소 시 영구 사망(consumer 채널이 닫혀
 * 다시 열리지 않는 문제) 이나 `drop(1)` 의 "초기값 0" 전제 붕괴 같은 구조적 결함이 발생 지점째
 * 사라진다.
 *
 * # 저장 직렬화
 *
 * [saveMutex] 가 자동 저장 경로의 3 진입점 — (i) [start] 의 debounce/상한 루프 (ii) `ON_PAUSE`
 * flush (iii) `onDispose` flush — 를 직렬화한다. 두 flush 경로는 모두 [flushNow] 를 호출한다.
 *
 * # 실패 재진입 경계
 *
 * `saveOnce` 가 실패하면 그 실패 version 을 [lastFailedVersion] 에 기록한다. [start] 의 루프는
 * `documentVersion > max(savedVersion, lastFailedVersion)` 을 dirty 조건으로 삼으므로,
 * `documentVersion` 이 실패 version 을 넘어서거나 [flushNow] 가 명시 호출되기 전까지는 루프가
 * 재진입(=재시도)하지 않는다 — 영구 실패(디스크 풀 등) 상태에서 debounce 주기(2초)마다 저장·
 * 기록·Snackbar 가 폭주하는 것을 막는다. [flushNow] 는 이 경계를 우회한다(명시 호출은 항상
 * 재시도) — dispose 시점의 마지막 기회이기 때문이다.
 *
 * # 시간 산출
 *
 * [DEBOUNCE_MS] / [MAX_WAIT_MS] 판정은 전부 `delay` 기반([withTimeoutOrNull] + 독립
 * `launch` 타이머)으로 구현된다 — 벽시계(`System.currentTimeMillis`) 비교를 쓰지 않으므로
 * `kotlinx-coroutines-test` 가상시간에서 결정론적으로 검증 가능하다. 상한 판정은 매
 * debounce 이터레이션 경계([DEBOUNCE_MS] 간격)에서 재확인하므로 최대 [DEBOUNCE_MS] 만큼의
 * 오차를 허용한다 — "연속 입력 중에도 상한이 저장을 강제한다"는 성질에는 이 오차가 무해하다.
 *
 * # 예외 정책
 *
 * [kotlinx.coroutines.CancellationException] 은 rethrow(협조적 취소 관례) 한다. 그 외
 * [Throwable] 은 비전파(흡수)하되 [SavingState.Error] 전이 + [SaveFailureStore.record] 기록 +
 * [Logger.error] 로 관측 가능하게 통지한다 — `runCatching` 전량 흡수 관용구는 쓰지 않는다.
 * [SaveFailureStore.record] 자체가 던지는 경우(디스크 풀 등)도 흡수 대상이다 — 흡수 지점은
 * `recordFailure` 이며, 저장 실패 처리 도중의 기록 실패가 flush 경로로 새어나가 앱을
 * 종료시키는 것을 막는다.
 *
 * @property itemId 저장 대상 [LibraryItem.id]
 * @property documentVersion Document 인스턴스 변경 counter (읽기 전용 구독)
 * @property currentDocument 저장 시점의 최신 [Document] 스냅샷을 얻는 콜백
 * @property libraryRepository 본문 영속화 대상
 * @property saveFailureStore 저장 실패 사실의 영속 기록 포트
 * @property logger 비취소 저장 실패의 진단 로그 대상
 */
class AutoSaveController(
    private val itemId: String,
    private val documentVersion: StateFlow<Long>,
    private val currentDocument: () -> Document,
    private val libraryRepository: LibraryRepository,
    private val saveFailureStore: SaveFailureStore,
    private val logger: Logger,
) {
    companion object {
        private const val TAG = "AutoSaveController"

        /** 무입력 debounce — 마지막 mutation 후 이 시간 무변경이면 저장한다. */
        const val DEBOUNCE_MS = 2_000L

        /** 연속 입력 중에도 저장을 강제하는 최대 대기 상한 — dirty 시작 후 이 시간이 지나면 저장. */
        const val MAX_WAIT_MS = 10_000L

        /** 실패 원인 문자열 상한 — 마커의 "소용량 단일 write" 예산과 한 줄 표출을 강제한다. */
        const val MAX_REASON_LENGTH = 200

        /**
         * 저장 재료가 없을 때([com.starpiece.docunote.application.autosave.AutoSaveDeps] 가
         * `null`) 사용하는 no-op controller.
         *
         * `documentVersion` 을 고정된 [MutableStateFlow] 로 주입해 dirty 판정이 구성 자체로
         * 영구히 false 가 되도록 한다 — "저장 호출 0 / 상태 항상 [SavingState.Idle] / [flushNow]
         * 즉시 반환"이 협력자의 우연한 동작이 아니라 구조로 보장된다. 이 성질 때문에
         * [libraryRepository] / [saveFailureStore] 협력자는 실제로 호출될 수 없다 —
         * [libraryRepository] 는 도달 시 그 불변식이 깨졌음을 즉시 드러내도록 예외를 던지는
         * 방어적 구현([UnreachableLibraryRepository])을 쓴다.
         */
        fun noOp(): AutoSaveController = AutoSaveController(
            itemId = "",
            documentVersion = MutableStateFlow(0L).asStateFlow(),
            currentDocument = { Document.createEmpty() },
            libraryRepository = UnreachableLibraryRepository,
            saveFailureStore = NoOpSaveFailureStore,
            logger = NoOpLogger,
        )
    }

    private val savedVersion = MutableStateFlow(0L)
    private val lastFailedVersion = MutableStateFlow(-1L)
    private val saveMutex = Mutex()

    private val _savingState = MutableStateFlow<SavingState>(SavingState.Idle)

    /** 현재 저장 상태 — [SavingState.Idle] / [SavingState.Saving] / [SavingState.Error]. */
    val savingState: StateFlow<SavingState> = _savingState.asStateFlow()

    /**
     * 로드본을 "이미 저장된 상태"로 마킹한다 — `savedVersion = documentVersion` 로 dirty 를
     * 초기화한다. 문서 install 직후 호출 대상이며, 로드 직후의 불필요한 재저장을 근본에서
     * 차단한다.
     */
    fun markInstalled() {
        savedVersion.value = documentVersion.value
    }

    /**
     * debounce + 최대 대기 상한 루프를 시작한다.
     *
     * [scope] 가 취소되면 루프도 함께 종료된다 — 잔여 dirty 는 그 시점의 flush 경로
     * ([flushNow])가 마지막 기회로 처리한다. 반환된 [Job] 은 프로덕션 배선에서는 소비되지
     * 않으며(수명은 [scope] 자체가 결정), 테스트가 루프를 명시적으로 종료시킬 때 사용한다.
     *
     * @param scope 루프의 수명을 결정하는 [CoroutineScope] (배치에 따라 `viewModelScope` 등)
     */
    fun start(scope: CoroutineScope): Job = scope.launch {
        while (isActive) {
            combine(documentVersion, savedVersion, lastFailedVersion) { v, s, f -> v > maxOf(s, f) }
                .first { it }
            awaitDebounceOrMaxWait()
            saveOnce()
        }
    }

    /**
     * 생명주기 flush — dirty 면 즉시 저장(mutex 직렬화), 아니면 즉시 반환.
     *
     * 호출자 컨텍스트에서 실행된다(`ON_PAUSE`: `applicationScope` + `NonCancellable`,
     * `onDispose`: `runBlocking` + `NonCancellable`). [lastFailedVersion] 재진입 경계를
     * 우회한다 — 명시 호출은 dispose 시점의 마지막 기회이므로 항상 재시도한다.
     */
    suspend fun flushNow() {
        saveOnce()
    }

    /**
     * dirty 구간 진입 후 저장 시점을 정한다 — 두 조건 중 먼저 성립하는 쪽에서 반환한다.
     *
     * (a) 마지막 `documentVersion` 변경 후 [DEBOUNCE_MS] 무변경, (b) dirty 진입 후
     * [MAX_WAIT_MS] 경과(연속 입력 중에도 저장을 강제). [MAX_WAIT_MS] 판정은 독립 `launch`
     * 타이머의 완료 여부를 매 debounce 이터레이션 경계에서 재확인하는 형태라 최대
     * [DEBOUNCE_MS] 오차를 허용한다(KDoc "# 시간 산출" 참조) — 두 조건 모두 `delay` 기반이며
     * 벽시계를 참조하지 않는다.
     */
    private suspend fun awaitDebounceOrMaxWait() = coroutineScope {
        val maxWaitTimer = launch { delay(MAX_WAIT_MS) }
        try {
            while (!maxWaitTimer.isCompleted) {
                val versionAtWait = documentVersion.value
                val changed = withTimeoutOrNull(DEBOUNCE_MS) {
                    documentVersion.first { it != versionAtWait }
                }
                if (changed == null) return@coroutineScope // debounce 정착 — 저장
            }
        } finally {
            maxWaitTimer.cancel()
        }
    }

    /**
     * 스냅샷 캡처 → 직렬화 저장 → 상태 갱신을 [saveMutex] 안에서 수행한다.
     *
     * 캡처는 `version` 을 먼저, `document` 를 그다음에 읽는다 — document 가 version 보다
     * 신선한 것은 안전하지만 역은 저장 유실 오인이기 때문이다. dirty 가 아니면
     * ([documentVersion] <= [savedVersion]) no-op 로 즉시 반환한다.
     */
    private suspend fun saveOnce() {
        saveMutex.withLock {
            val version = documentVersion.value
            if (version <= savedVersion.value) return@withLock
            val document = currentDocument()

            _savingState.value = SavingState.Saving
            try {
                libraryRepository.saveDocument(itemId, document)
                savedVersion.update { maxOf(it, version) }
                _savingState.value = SavingState.Idle
                saveFailureStore.clear(itemId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                val reason = normalizeReason(e)
                _savingState.value = SavingState.Error(reason)
                if (lastFailedVersion.value != version) {
                    lastFailedVersion.value = version
                    recordFailure(reason)
                }
                logger.error(TAG, "auto-save failed: itemId=$itemId", e)
            }
        }
    }

    /**
     * 저장 실패 원인을 "한 줄" 로 정규화한다 — [SaveFailureRecord.reason] 과
     * [SavingState.Error.message] 가 공유하는 생산 지점(SSoT)이다.
     *
     * 예외 message 는 다중 행이거나(직렬화 오류의 인용 fragment 등) 수 KB 에 이를 수 있는데,
     * 두 소비처가 모두 "한 줄" 을 전제한다 — 마커는 소용량 단일 write 예산을,
     * [SavingState.Error] 는 Snackbar 한 줄 표출을 전제한다. 첫 줄만 취하고
     * [MAX_REASON_LENGTH] 로 절단해 두 전제를 생산 시점에 강제한다.
     */
    private fun normalizeReason(e: Throwable): String {
        val raw = e.message?.takeIf { it.isNotBlank() } ?: e::class.simpleName ?: "save failed"
        return raw.lineSequence().first().trim().take(MAX_REASON_LENGTH)
            .ifBlank { e::class.simpleName ?: "save failed" }
    }

    /**
     * 실패 사실 기록을 시도한다 — 기록 자체의 실패는 흡수한다.
     *
     * [SaveFailureStore.record] 구현은 I/O 를 수행하므로 던질 수 있다(마커 파일 구현은
     * atomic write 위임). 저장 실패 처리 도중의 기록 실패가 `saveOnce` 의 catch 를 탈출하면
     * flush 경로(`ON_PAUSE` / `onDispose`)로 전파되어 앱을 종료시킨다 — 저장 실패 비전파
     * 계약(editor Spec §12.3)이 깨지는 지점이므로 여기서 차단한다. 기록을 잃어도 세션 내
     * 표면화([SavingState.Error])는 이미 성립해 있다.
     */
    private suspend fun recordFailure(reason: String) {
        try {
            saveFailureStore.record(
                itemId,
                SaveFailureRecord(failedAt = System.currentTimeMillis(), reason = reason),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.error(TAG, "save-failure record write failed: itemId=$itemId", e)
        }
    }
}

/**
 * [AutoSaveController.noOp] 전용 방어적 no-op — 고정 `documentVersion` 구성상 이 구현이
 * 실제로 호출될 수 없다. 도달하면 no-op controller 의 구성 불변식이 깨진 것이므로 침묵하지
 * 않고 즉시 드러낸다.
 */
private object UnreachableLibraryRepository : LibraryRepository {
    private fun unreachable(): Nothing = error(
        "AutoSaveController.noOp() 의 documentVersion 은 고정값이라 dirty 가 될 수 없다 — " +
            "LibraryRepository 호출에 도달했다면 no-op controller 구성이 깨진 것이다",
    )

    override fun observeAll(): Flow<List<LibraryItem>> = unreachable()
    override suspend fun get(itemId: String): LibraryItem? = unreachable()
    override suspend fun createDocument(displayName: String?): LibraryItem = unreachable()
    override suspend fun delete(itemId: String): Boolean = unreachable()
    override suspend fun rename(itemId: String, newName: String): Boolean = unreachable()
    override suspend fun saveDocument(itemId: String, document: Document): Unit = unreachable()
    override suspend fun importFromStream(input: InputStream, displayName: String?): LibraryItem = unreachable()
    override suspend fun exportToStream(itemId: String, output: OutputStream): Boolean = unreachable()
    override suspend fun exportToPdfStream(itemId: String, output: OutputStream): Boolean = unreachable()
    override suspend fun ensureThumbnail(itemId: String): String? = unreachable()
}
