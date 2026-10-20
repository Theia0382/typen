package com.starpiece.docunote.application.autosave

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.common.logging.NoOpLogger
import com.starpiece.docunote.domain.document.body.BodyStore
import com.starpiece.docunote.domain.document.body.MemoryBodyStore
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.model.SaveFailureReason
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.domain.library.repository.NoOpRecoverySnapshotStore
import com.starpiece.docunote.domain.library.repository.NoOpSaveFailureStore
import com.starpiece.docunote.domain.library.repository.RecoverySnapshotStore
import com.starpiece.docunote.domain.library.repository.SaveDocumentOutcome
import com.starpiece.docunote.domain.library.repository.SaveFailureRecord
import com.starpiece.docunote.domain.library.repository.SaveFailureStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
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
import kotlinx.coroutines.withContext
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
 * [saveMutex] 가 저장 경로의 4 진입점(자동 3 + 사용자 개시 1) — (i) [start] 의 debounce/상한 루프
 * (ii) `ON_PAUSE` flush (iii) `onDispose` flush (iv) 사용자 개시 수동 저장("지금 저장") — 을
 * 직렬화한다. (ii)~(iv)
 * 는 모두 [flushNow] 를 호출한다. (iv) 는 다른 세 진입점과 실행 컨텍스트가 다르다 — 표출
 * seam(`SaveFailureSnackbarEffect`)의 composition 이 아니라 `applicationScope`(호출자 수명)
 * 에서 실행되므로, 화면 이탈로 그 composition 이 취소돼도 [flushNow] 호출 자체는 끊기지
 * 않는다. `applicationScope` 는 이 컨트롤러의 수명(`viewModelScope`)보다 길게 산다 — [flushNow]
 * 가 캡처하는 `document` 참조가 1회 완주 후에만 해제되는 유계 생존을 이룬다는 뜻이다(수용 —
 * ON_PAUSE flush 와 동일 성질).
 *
 * [saveMutex] 의 획득 대기 · 보유 · 해제는 전부 [lockDispatcher] 위에서 일어나며 Main 디스패처를
 * 요구하지 않는다 — `saveOnce` 가 `withLock` 바깥을 `withContext(lockDispatcher)` 로 감싼다(본문만
 * 옮기면 해제와 대기자 재개가 호출자 디스패처에 남는다). (iii) 은 Main 스레드를 `runBlocking` 으로
 * 막은 채 이 잠금을 기다리므로, 잠금을 쥔 쪽(Main 디스패처의 루프 포함)이나 해제 때 소유권을
 * 넘겨받는 대기자가 Main 을 요구하면 Main 이 풀리지 않아 화면 이탈이 교착한다(editor Spec §12.1).
 *
 * # 실패 재진입 경계 — 두 축의 분리
 *
 * 실패는 성질이 다른 두 상태로 기억된다.
 *
 * - [lastFailedVersion] (**루프 재진입 경계**): `saveOnce` 실패 시 기록 성패와 무관하게 항상
 *   그 version 으로 갱신된다. [start] 의 루프는
 *   `documentVersion > max(savedVersion, lastFailedVersion)` 을 dirty 조건으로 삼으므로,
 *   `documentVersion` 이 실패 version 을 넘어서거나 [flushNow] 가 명시 호출되기 전까지 루프가
 *   재진입(=재시도)하지 않는다 — 영구 실패(디스크 풀 등)에서 debounce 주기(2초)마다 저장·
 *   기록·Snackbar 가 폭주하는 것을 막는 유일한 방벽이라, 마커 기록이 실패했다고 해서 이 방벽을
 *   비워두면 안 된다.
 * - [recordedFailureVersion] (**마커 기록 memo**): [SaveFailureStore.record] 가 **성공했을
 *   때만** 그 version 으로 갱신된다. 기록이 실패한 version 은 미기록으로 남아, 같은 version 의
 *   후속 [flushNow](dispose 시점의 마지막 기회)가 마커를 다시 쓰려 시도한다 — 기록 실패가
 *   "이미 기록함" 으로 오인되어 세션 밖 표출을 영구히 잃는 경로를 차단한다.
 *
 * [flushNow] 는 [lastFailedVersion] 경계를 우회한다(명시 호출은 항상 재시도) — dispose 시점의
 * 마지막 기회이기 때문이다.
 *
 * # 시간 산출
 *
 * [DEBOUNCE_MS] / [MAX_WAIT_MS] 판정은 전부 `delay` 기반([withTimeoutOrNull] + 독립
 * `launch` 타이머)으로 구현된다 — 벽시계(`System.currentTimeMillis`) 비교를 쓰지 않으므로
 * `kotlinx-coroutines-test` 가상시간에서 결정론적으로 검증 가능하다. 상한 판정은 매
 * debounce 이터레이션 경계([DEBOUNCE_MS] 간격)에서 재확인하므로 최대 [DEBOUNCE_MS] 만큼의
 * 오차를 허용한다 — "연속 입력 중에도 상한이 저장을 강제한다"는 성질에는 이 오차가 무해하다.
 * 잠금 구간까지 가상 시간에 두려면 [lockDispatcher] 에 그 테스트 디스패처와 같은 인스턴스를
 * 주입한다(같은 디스패처면 `withContext` 가 디스패치하지 않는다).
 *
 * # 예외 정책
 *
 * [kotlinx.coroutines.CancellationException] 은 rethrow(협조적 취소 관례) 하되, rethrow 직전
 * [savingState] 를 저장 시도 **직전 값**으로 되돌린다 — 취소된 시도는 "저장하지 않았다" 이므로
 * [SavingState.Saving] 이 고착되면 AppBar 가 영구 "저장 중" 을 표시하게 된다(직전 값이
 * [SavingState.Error] 였다면 그 실패 표면화도 그대로 보존된다). 그 외 [Throwable] 은
 * 비전파(흡수)하되 [SavingState.Error] 전이 + [SaveFailureStore.record] 기록 + [Logger.error]
 * 로 관측 가능하게 통지한다 — `runCatching` 전량 흡수 관용구는 쓰지 않는다.
 *
 * 실패 처리 **주변부**의 예외도 전부 흡수 대상이다 — [SaveFailureStore.record] 가 던지는 경우는
 * `recordFailure` 가, 저장 성공 후 [SaveFailureStore.clear] 가 던지는 경우는
 * `clearFailureRecord` 가 각각 흡수한다. 특히 `clear` 는 저장이 **성공한 뒤**의 정리 단계이므로
 * 그 실패가 저장 실패로 오인되어서는 안 된다 — 성공 확정([savedVersion] 갱신 +
 * [SavingState.Idle] 전이) 이후의 독립 블록에 두어, `clear` 실패가 [SavingState.Error] 전이나
 * 실패 마커 기록을 유발하지 못하게 한다. [RecoverySnapshotStore.record] / `.clear` 도
 * 각각 `recordSnapshot` / `clearRecoverySnapshot` 이 동형으로 개별 흡수한다 — 마커와
 * 스냅샷은 서로 독립 기록이라 한쪽만 성공하는 상태가 정상 계약이다(editor Spec §12.1 I-3).
 * 이 독립성은 취소 축에서도 성립한다 — 성공 소거 사슬과 실패 기록 구간이 각각 하나의
 * [kotlinx.coroutines.NonCancellable] 블록으로 감싸여 있어, 한쪽 정리·기록이 취소
 * 요청과 무관하게 완주할 때 다른 쪽의 시도를 가로막지 않는다.
 *
 * # 취소 면역 구간 (CE rethrow 정책의 명시 예외)
 *
 * 성공 소거 사슬([clearFailureRecord] + [clearRecoverySnapshot], `saveLocked` 의 `SAVED` 분기)과
 * 실패 기록 → 확정 재전이 구간([handleSaveFailure] 의 [SaveFailureCause.TargetAbsent] 가 아닌
 * 분기)은 [kotlinx.coroutines.NonCancellable] 로 감싸 위 CE rethrow 관례의 명시 예외를 이룬다 —
 * 사용자 통지([SavingState.Error] 확정)와 마커·사이드카 정합이 저장 시도 자체의 취소보다
 * 우선한다. 두 블록 **안에서** 스토어 구현이 스스로 던진 CE 는 여전히 rethrow 된다
 * (아래 각 흡수 함수의 `catch (e: CancellationException) { throw e }` 분기 — [NonCancellable]
 * 은 취소 요청의 착지를 막을 뿐 명시적으로 던져진 CE 를 삼키지 않는다) — 이 rethrow 는
 * 더 이상 "저장이 취소됐다"가 아니라 "스토어 구현이 이상 동작했다"는 방어 신호다. 실패 기록 →
 * 확정 재전이 구간 안에서 이 rethrow 가 일어나면 그 구간의 두 번째 [SavingState.Error] 전이
 * (확정 재전이)에 도달하지 못한 채 예외가 전파된다 — editor Spec §21.3 I-8
 * ("1차 전이가 방출되면 확정 재전이도 반드시 방출된다")의 두 번째 예외이며, 이 경로에서는
 * 실패 Snackbar 표출이 의존하는
 * `settled` 확정값이 세워지지 않아 표출 유예가 해소되지 않는다.
 *
 * 실패 기록 → 확정 재전이 구간은 `viewModelScope` 취소(`onCleared`) 이후에도 완주하므로,
 * 저장 실패 시점의 [Document] 참조([currentDocument] 캡처값)를 VM 정리 후까지 쥔 채
 * 완주하는 유계 수명 역전이 있다 — 1회 기록 완주 후 참조가 해제되는 짧은 유계 생존이다
 * (`ON_PAUSE` flush 와 동일 성질).
 *
 * @property itemId 저장 대상 [LibraryItem.id]
 * @property documentVersion Document 인스턴스 변경 counter (읽기 전용 구독)
 * @property currentDocument 저장 시점의 최신 [Document] 스냅샷을 얻는 콜백
 * @property bodyStore 지금 설치된 편집 세션 본문 저장소를 돌려주는 제공자 — 문서 값 보유자가 주며 부르는 순간 설치된 저장소를
 *   본다. 저장 시도마다 그 보유를 하나 더 얻어([BodyStore.share]) 저장 · 복구 기록에 넘기고 시도가 끝나면 닫는다. 이미 닫힌
 *   저장소면 그 시도는 저장 없이 끝난다
 * @property libraryRepository 본문 영속화 대상
 * @property saveFailureStore 저장 실패 사실의 영속 기록 포트
 * @property recoverySnapshotStore 저장 실패 시점 편집 스냅샷의 격리 보존 포트
 * @property logger 비취소 저장 실패의 진단 로그 대상
 * @property lockDispatcher [saveMutex] 의 획득 대기 · 보유 · 해제가 일어나는 디스패처 — Main 이
 *   아니어야 한다(KDoc "# 저장 직렬화"). 프로덕션은 기본값을 쓴다
 */
class AutoSaveController(
    private val itemId: String,
    private val documentVersion: StateFlow<Long>,
    private val currentDocument: () -> Document,
    private val bodyStore: () -> BodyStore,
    private val libraryRepository: LibraryRepository,
    private val saveFailureStore: SaveFailureStore,
    private val recoverySnapshotStore: RecoverySnapshotStore,
    private val logger: Logger,
    private val lockDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    companion object {
        private const val TAG = "AutoSaveController"

        /** 무입력 debounce — 마지막 mutation 후 이 시간 무변경이면 저장한다. */
        const val DEBOUNCE_MS = 2_000L

        /** 연속 입력 중에도 저장을 강제하는 최대 대기 상한 — dirty 시작 후 이 시간이 지나면 저장. */
        const val MAX_WAIT_MS = 10_000L

        /** 잠금 보유자 식별(디버그 로그 전용) — 루프 / [flushNow] 경유. */
        private const val ENTRY_LOOP = "loop"
        private const val ENTRY_FLUSH = "flush"

        /** 잠금 해제 로그의 결과 라벨 — 예외로 빠진 경우가 [LOCK_OUTCOME_CANCELLED]. */
        private const val LOCK_OUTCOME_NOOP = "NOOP"
        private const val LOCK_OUTCOME_SAVED = "SAVED"
        private const val LOCK_OUTCOME_FAILED = "FAILED"
        private const val LOCK_OUTCOME_CANCELLED = "CANCELLED"

        /** [noOp] 의 본문 저장소 — 저장이 일어나지 않으므로 비어 있다. */
        private val NO_OP_BODIES: () -> BodyStore = MemoryBodyStore().let { store -> { store } }

        /**
         * 저장 재료가 없을 때([com.starpiece.docunote.application.autosave.AutoSaveDeps] 가
         * `null`) 사용하는 no-op controller.
         *
         * `documentVersion` 을 고정된 [MutableStateFlow] 로 주입해 dirty 판정이 구성 자체로
         * 영구히 false 가 되도록 한다 — "저장 호출 0 / 상태 항상 [SavingState.Idle] / [flushNow]
         * 저장 없이 반환"이 협력자의 우연한 동작이 아니라 구조로 보장된다. 이 성질 때문에
         * [libraryRepository] / [saveFailureStore] / [recoverySnapshotStore] 협력자는 실제로
         * 호출될 수 없다 — [libraryRepository] 는 도달 시 그 불변식이 깨졌음을 즉시 드러내도록
         * 예외를 던지는 방어적 구현([UnreachableLibraryRepository])을 쓴다.
         */
        fun noOp(): AutoSaveController = AutoSaveController(
            itemId = "",
            documentVersion = MutableStateFlow(0L).asStateFlow(),
            currentDocument = { Document.createEmpty() },
            bodyStore = NO_OP_BODIES,
            libraryRepository = UnreachableLibraryRepository,
            saveFailureStore = NoOpSaveFailureStore,
            recoverySnapshotStore = NoOpRecoverySnapshotStore,
            logger = NoOpLogger,
        )
    }

    private val savedVersion = MutableStateFlow(0L)

    /** 루프 재진입 경계 — 실패한 version (기록 성패 무관). KDoc "# 실패 재진입 경계" 참조. */
    private val lastFailedVersion = MutableStateFlow(-1L)

    /**
     * 마커 기록 memo — [SaveFailureStore.record] 가 **성공한** version.
     *
     * [lastFailedVersion] 과 분리된 축이다. 루프 재진입 경계는 폭주 차단이 목적이라 기록 성패와
     * 무관하게 서야 하지만, "이미 기록했다" 는 사실은 기록이 실제로 성공했을 때만 성립한다.
     * [MutableStateFlow] 가 아닌 평범한 필드로 두어도 무방하나(구독자 없음) [lastFailedVersion]
     * 과 형태를 맞춘다 — 두 축이 나란히 읽히는 편이 혼동을 줄인다.
     */
    private val recordedFailureVersion = MutableStateFlow(-1L)

    /**
     * 복구 스냅샷 기록 memo — [RecoverySnapshotStore.record] 가 **성공한** version.
     *
     * [recordedFailureVersion] 과 동형의 두 번째 memo 축이다. [flushNow] 는
     * [lastFailedVersion] 재진입 경계를 우회하므로, 이 memo 가 없으면 dispose 마다 전체
     * 문서(media 포함 완전 .dnote 사본)가 재직렬화된다 — `onDispose` flush 는 Main 스레드를
     * 막은 채 도므로, 실패 version 당 스냅샷 직렬화를 최대 1회로 제한하는 것이 그 경로 ANR
     * 예산의 핵심 완충이다.
     */
    private val recordedSnapshotVersion = MutableStateFlow(-1L)

    /**
     * 대상 항목 부재([SaveDocumentOutcome.TARGET_ABSENT]) latch — 한 번 세워지면 세션
     * 종료까지 해제되지 않는다.
     *
     * [lastFailedVersion] 만으로는 재시도가 종결되지 않는다 — 그 경계가 막는 것은 "동일
     * version 의 재시도" 뿐이라, 사용자가 계속 편집하면 [documentVersion] 이 전진해 dirty
     * 조건이 다시 참이 되고 삭제된 항목은 영구 부재이므로 debounce 주기마다 저장 시도가
     * 무한 반복된다. 이 latch 가 `saveOnce` 진입 자체를 조기 종결시켜 그 반복을 끊는다.
     *
     * 이 latch 는 저장 시도(I/O)를 끊을 뿐 dirty 조건 자체를 바꾸지 않으므로, 삭제된
     * 항목의 세션에서는 debounce 주기마다 [saveOnce] 가 즉시 반환하는 무동작 루프가
     * 남는다(수용 잔여 — I/O·직렬화 비용 0, 세션 종료로 소멸).
     */
    private var targetAbsent = false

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
            saveOnce(ENTRY_LOOP)
        }
    }.also { loop ->
        // 루프 종료 시각 — 프로덕션에서는 scope(viewModelScope) 취소 = ViewModel 정리 시각이다.
        loop.invokeOnCompletion { cause ->
            logger.debug(TAG, "autosave loop ended cause=${cause?.javaClass?.simpleName}")
        }
    }

    /**
     * 생명주기 flush — dirty 면 즉시 저장(mutex 직렬화), 아니면 저장 없이 반환.
     *
     * 취소 문맥은 호출자의 것을 따르고, 잠금 구간은 호출자 디스패처와 무관하게 [lockDispatcher]
     * 위에서 돈다(클래스 KDoc "# 저장 직렬화") — `ON_PAUSE`: `applicationScope` + `NonCancellable`,
     * `onDispose`: `runBlocking` + `NonCancellable`, **사용자 개시 수동 저장**: `applicationScope`
     * 단독(`NonCancellable` 을 붙이지 않는다 — 취소 면역은 호출자 scope 의 수명 자체가 이미
     * 보장하므로, composition 취소로 이 호출이 끊기지 않는다는 성질과 "이 시도 자체를 취소
     * 불가로 만든다"는 성질은 다르다). 사용자 개시 수동 저장의 호출자는 `runCatching` 으로
     * 이 호출을 감싼다 — `applicationScope` 는 [kotlinx.coroutines.CoroutineExceptionHandler]
     * 를 갖지 않으므로 감싸지 않으면 rethrow 된 [kotlinx.coroutines.CancellationException] 외의
     * 예외가 scope 밖으로 탈출한다. [lastFailedVersion] 재진입 경계를 우회한다 — 명시
     * 호출은 마지막 기회(dispose 시점 또는 사용자 개시)이므로 항상 재시도한다.
     *
     * @param reserved [reserveFlush] 로 미리 얻은 편집 세션 저장소 보유 — 있으면 이 저장이 그 보유에서 보유를 얻는다(편집
     *   화면의 보유가 그 사이 닫혔어도 저장이 원본을 읽는다). 닫는 것은 호출자다. 없으면 지금 설치된 저장소에서 얻는다
     */
    suspend fun flushNow(reserved: BodyStore? = null) {
        saveOnce(ENTRY_FLUSH, reserved)
    }

    /**
     * 화면 이탈 flush 를 예약한다 — 부르는 순간 편집 세션 저장소의 보유를 하나 더 얻어 돌려준다. 받은 쪽이
     * [flushNow] 에 넘기고 그 뒤 닫는다.
     *
     * 화면 이탈(`ON_PAUSE`)의 flush 는 앱 수명 범위에서 늦게 시작할 수 있다 — 그 사이 ViewModel 이 정리되며 편집 화면의
     * 보유를 닫아도, 이 예약 보유가 세션을 열어 둬 늦은 저장이 메모리에 없는 원본을 컨테이너에서 옮겨 쓸 수 있다. Main 에서
     * 부르므로 같은 Main 의 ViewModel 정리보다 앞선다.
     *
     * @return 예약 보유. 편집 세션 저장소가 이미 닫혔으면 `null` — 그때는 예약 없이 flush 한다(저장 없이 끝난다)
     */
    fun reserveFlush(): BodyStore? = try {
        bodyStore().share()
    } catch (e: IllegalStateException) {
        logger.warning(TAG, "flush reservation skipped: editor body store already closed: itemId=$itemId")
        null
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
     * 진입 즉시 [targetAbsent] latch 를 확인한다 — 세워져 있으면 [libraryRepository] 호출
     * 자체를 생략하고 즉시 반환한다(삭제된 항목에 대한 무한 재시도 차단).
     *
     * 캡처는 `version` 을 먼저, `document` 를 그다음에 읽는다 — document 가 version 보다
     * 신선한 것은 안전하지만 역은 저장 유실 오인이기 때문이다. dirty 가 아니면
     * ([documentVersion] <= [savedVersion]) no-op 로 즉시 반환한다.
     *
     * 저장 성공의 확정 지점은 [LibraryRepository.saveDocument] 의 정상 복귀 **+ `SAVED`
     * 반환** 하나뿐이다 — 그 뒤의 정리(마커 [clearFailureRecord] / 복구 스냅샷
     * [clearRecoverySnapshot])는 성공 확정 **밖**의 독립 블록이라 실패해도 성공 판정을
     * 뒤집지 않는다 (KDoc "# 예외 정책"). 그 정리는 [kotlinx.coroutines.NonCancellable] 로
     * 감싸 취소 요청에도 면역이다 — 사슬 전체가 원자적으로 완주한다. `SAVED` 이외의 정상 복귀(`TARGET_ABSENT`)는
     * [handleSaveFailure] 로 넘겨 실패 전이의 단일 진입을 유지한다(editor Spec §21.3).
     *
     * 잠금의 획득 대기 · 보유 · 해제는 [lockDispatcher] 위에서 일어난다 — `withLock` 바깥을
     * `withContext` 로 감싼다(클래스 KDoc "# 저장 직렬화"). 획득·해제마다 디버그 로그를 남긴다
     * (화면 이탈 시점에 잠금을 누가 쥐었는지와 보유 시간의 판정 근거).
     *
     * @param entry 보유자 식별 — [ENTRY_LOOP] 또는 [ENTRY_FLUSH](로그 전용)
     * @param reserved 저장이 보유를 얻을 예약 보유([flushNow]) — 없으면 지금 설치된 저장소
     */
    private suspend fun saveOnce(entry: String, reserved: BodyStore? = null) = withContext(lockDispatcher) {
        saveMutex.withLock {
            val acquiredAt = System.nanoTime()
            val versionAtAcquire = documentVersion.value
            logger.debug(
                TAG,
                "saveOnce lock acquired entry=$entry v=$versionAtAcquire thread=${Thread.currentThread().name}",
            )
            var lockOutcome = LOCK_OUTCOME_CANCELLED
            try {
                lockOutcome = saveLocked(reserved)
            } finally {
                logger.debug(
                    TAG,
                    "saveOnce lock released entry=$entry v=$versionAtAcquire outcome=$lockOutcome " +
                        "heldMs=${(System.nanoTime() - acquiredAt) / 1_000_000}",
                )
            }
        }
    }

    /**
     * [saveOnce] 의 잠금 안 본문 — [saveMutex] 를 쥔 채로만 부른다.
     *
     * @return 잠금 해제 로그의 결과 라벨 — 저장 없음 · 저장 성공 · 실패 전이
     */
    private suspend fun saveLocked(reserved: BodyStore?): String {
        if (targetAbsent) return LOCK_OUTCOME_NOOP
        val version = documentVersion.value
        if (version <= savedVersion.value) return LOCK_OUTCOME_NOOP
        val document = currentDocument()
        // 이 시도가 끝날 때까지 편집 세션 저장소를 쥔다 — 저장 · 복구 기록이 메모리에 없는 원본을 컨테이너에서 옮겨 쓰는 동안
        // 화면이 닫혀 세션의 다른 보유가 모두 닫혀도 컨테이너가 열려 있다.
        val hold = try {
            (reserved ?: bodyStore()).share()
        } catch (e: IllegalStateException) {
            // 세션이 이미 정리됐다 — 남은 저장은 화면 이탈 때 예약한 flush 가 맡는다.
            logger.warning(TAG, "save skipped: editor body store already closed: itemId=$itemId")
            return LOCK_OUTCOME_NOOP
        }
        try {
            return saveWith(version, document, hold)
        } finally {
            hold.close()
        }
    }

    /** [saveLocked] 의 저장 · 실패 처분 — [bodies] 는 이 시도가 쥔 편집 세션 저장소 보유다. */
    private suspend fun saveWith(version: Long, document: Document, bodies: BodyStore): String {
        val stateBeforeSave = _savingState.value
        _savingState.value = SavingState.Saving
        val outcome = try {
            libraryRepository.saveDocument(itemId, document, bodies)
        } catch (e: CancellationException) {
            // 취소된 시도는 "저장하지 않았다" — Saving 고착을 남기지 않고 직전 상태로 복원.
            _savingState.value = stateBeforeSave
            logger.warning(TAG, "save cancelled mid-save (landing=saveDocument): itemId=$itemId")
            throw e
        } catch (e: Throwable) {
            handleSaveFailure(version, document, bodies, SaveFailureCause.Thrown(e))
            null
        }

        return when (outcome) {
            SaveDocumentOutcome.SAVED -> {
                savedVersion.update { maxOf(it, version) }
                _savingState.value = SavingState.Idle
                withContext(NonCancellable) {
                    clearFailureRecord()
                    clearRecoverySnapshot()
                }
                LOCK_OUTCOME_SAVED
            }
            SaveDocumentOutcome.TARGET_ABSENT -> {
                handleSaveFailure(version, document, bodies, SaveFailureCause.TargetAbsent)
                LOCK_OUTCOME_FAILED
            }
            null -> LOCK_OUTCOME_FAILED // 이미 위 catch 분기에서 handleSaveFailure 로 처리됨
        }
    }

    /**
     * 저장 실패의 상태 전이 + 재진입 경계 + 마커/스냅샷 기록을 수행한다 (전부 비전파).
     *
     * # 2단 전이 — 관측 즉시성 보존
     *
     * 실패를 인지한 즉시 1차 전이로
     * `Error(reason, snapshotPreserved = null, settled = false, failedVersion = version)` 로
     * 전이한다 — 통상 실패의 1차 전이는 미확정값이며 확정 재전이가 뒤따른다. 스냅샷 기록(미디어
     * 포함 완전 .dnote 사본 직렬화 + fsync)이 취소되거나 지연되더라도 [savingState] 표면화가
     * [SavingState.Saving] 에 고착되거나 지연되지 않는다. 마커·스냅샷 기록이 끝나면
     * (`TARGET_ABSENT` 가 아닌 경로에서만) `snapshotPreserved` 를 3치 확정값으로 확정 재전이한다.
     *
     * # 실패 시각 단일 생산
     *
     * [failedAt] 은 이 함수 안에서 1회만 산출해 마커([recordFailure])와 스냅샷
     * ([recordSnapshot]) 양쪽에 동일하게 전달한다 — 두 기록이 각자 시각을 생산하면 재진입
     * Snackbar(마커 원본)와 복구 modal(스냅샷 meta 원본)의 문면 시각이 어긋난다.
     *
     * # 재진입 경계 두 축
     *
     * [lastFailedVersion] 은 기록 성패와 무관하게 즉시 세운다 — 루프 폭주 차단의 유일한
     * 방벽이기 때문이다. 반면 [recordedFailureVersion] / [recordedSnapshotVersion] 은 각
     * 기록이 성공을 보고했을 때만 세운다 — 기록에 실패한 version 을 "기록됨" 으로 오인하면
     * 같은 version 의 후속 [flushNow] 가 재기록을 건너뛰어 세션 밖 표출을 영구히 잃는다.
     *
     * 아래 구현에서 [lastFailedVersion] 대입이 1차 전이의 [SavingState.Error] 대입보다 앞에
     * 놓이는 순서는 계약이다 — [SavingState.Error.failedVersion] 이 [lastFailedVersion] 과
     * 항등이려면(`SavingState` KDoc "# Error.failedVersion") 두 대입이 같은 값을 싣는 것만으로는
     * 부족하고, 경계가 문면보다 먼저 서야 한다. 이 순서는 단일 스레드 테스트로는 RED 가 되지
     * 않아 이 KDoc 이 유일한 회귀 방벽이다.
     *
     * # `TARGET_ABSENT`
     *
     * 대상 항목이 삭제된 경로는 마커·스냅샷 어느 쪽도 기록하지 않는다 — 기록해도 즉시
     * orphan(접근 경로 없음 + reconcile purge 대상)이라 write-only 다. [targetAbsent] latch 를
     * 세워 이후 `saveOnce` 진입을 조기 종결시키고, `snapshotPreserved` 는 1차 전이에서 세운
     * `null` 이 최종값으로 유지된다(확정 재전이를 건너뛴다 — "삭제된 문서" 문면에
     * "보존 성공/실패" 축을 씌우면 오도이기 때문). 확정 재전이를 건너뛰므로 1차 전이에서
     * `settled = true` 로 세운다(아래 구현의 `SaveFailureCause.TargetAbsent` 분기 참조).
     */
    private suspend fun handleSaveFailure(version: Long, document: Document, bodies: BodyStore, cause: SaveFailureCause) {
        val reason = when (cause) {
            is SaveFailureCause.Thrown -> SaveFailureReason.from(cause.throwable)
            SaveFailureCause.TargetAbsent -> SaveFailureReason.TARGET_ABSENT
        }
        val failedAt = System.currentTimeMillis()
        lastFailedVersion.value = version
        _savingState.value = SavingState.Error(
            reason,
            snapshotPreserved = null,
            settled = cause is SaveFailureCause.TargetAbsent,
            failedVersion = version,
        )

        if (cause is SaveFailureCause.TargetAbsent) {
            targetAbsent = true
        } else {
            withContext(NonCancellable) {
                if (recordedFailureVersion.value != version && recordFailure(failedAt, reason)) {
                    recordedFailureVersion.value = version
                }
                val preserved = if (recordedSnapshotVersion.value != version) {
                    val ok = recordSnapshot(document, bodies, failedAt, reason)
                    if (ok) recordedSnapshotVersion.value = version
                    ok
                } else {
                    true // 같은 version 재실패(flushNow 재시도) — 이미 보존됨, 재직렬화 없음 (dispose ANR 예산)
                }
                _savingState.value = SavingState.Error(
                    reason,
                    snapshotPreserved = preserved,
                    settled = true,
                    failedVersion = version,
                )
            }
        }

        logger.error(TAG, "auto-save failed: itemId=$itemId", (cause as? SaveFailureCause.Thrown)?.throwable)
    }

    /**
     * 저장 성공 후 실패 마커를 해소한다 — 해소 자체의 실패는 흡수한다.
     *
     * 이 호출은 성공 확정([savedVersion] 갱신 + [SavingState.Idle] 전이) **이후**에 놓인다.
     * `saveLocked` 의 저장 try 블록 안에 있으면 `clear` 의 I/O 실패가 저장 실패로 오인되어
     * (i) 성공한 저장이 [SavingState.Error] 로 표시되고 (ii) 방금 성공한 저장에 대해 실패
     * 마커가 기록되는 이중 오류가 발생한다. 마커가 남는 최악은 "다음 세션의 첫 성공 저장까지
     * 재진입마다 반복 표출됨" 이며, 저장 성공 자체를 훼손하지 않는다.
     */
    private suspend fun clearFailureRecord() {
        try {
            saveFailureStore.clear(itemId)
        } catch (e: CancellationException) {
            logger.warning(TAG, "marker clear aborted by cancellation (landing=clearFailureRecord): itemId=$itemId")
            throw e
        } catch (e: Throwable) {
            logger.error(TAG, "save-failure record clear failed: itemId=$itemId", e)
        }
    }

    /**
     * 저장 성공 후 복구 스냅샷을 해소한다 — [clearFailureRecord] 와 동형의 독립 블록이다.
     * 소거 실패는 저장 성공 판정을 뒤집지 않는다(editor Spec §12.1 I-3) — 잔존한 stale
     * 사이드카는 다음 진입의 세대 대조([RecoverySnapshotStore.findProposable])와
     * reconcile sweep 이 회수한다.
     */
    private suspend fun clearRecoverySnapshot() {
        try {
            recoverySnapshotStore.clear(itemId)
        } catch (e: CancellationException) {
            logger.warning(TAG, "recovery snapshot clear aborted by cancellation (landing=clearRecoverySnapshot): itemId=$itemId")
            throw e
        } catch (e: Throwable) {
            logger.error(TAG, "recovery snapshot clear failed: itemId=$itemId", e)
        }
    }

    /**
     * 실패 사실 기록을 시도한다 — 기록 자체의 실패는 흡수하고 성패를 반환한다.
     *
     * [SaveFailureStore.record] 구현은 I/O 를 수행하므로 던질 수 있다(마커 파일 구현은
     * atomic write 위임). 저장 실패 처리 도중의 기록 실패가 `saveLocked` 의 catch 를 탈출하면
     * flush 경로(`ON_PAUSE` / `onDispose`)로 전파되어 앱을 종료시킨다 — 저장 실패 비전파
     * 계약(editor Spec §12.3)이 깨지는 지점이므로 여기서 차단한다. 기록을 잃어도 세션 내
     * 표면화([SavingState.Error])는 이미 성립해 있다 — 1차 전이가 이 기록 호출보다 먼저
     * 일어나기 때문이다(KDoc "# 2단 전이").
     *
     * @param failedAt [handleSaveFailure] 가 1회 산출한 실패 시각 — 마커와 복구 스냅샷이
     *   동일한 값을 공유한다(SSoT)
     * @return 기록이 실제로 성공했으면 `true` — 호출자([handleSaveFailure])는 이 값으로만
     *   [recordedFailureVersion] 을 갱신한다
     */
    private suspend fun recordFailure(failedAt: Long, reason: SaveFailureReason): Boolean {
        return try {
            saveFailureStore.record(itemId, SaveFailureRecord(failedAt = failedAt, reason = reason))
            true
        } catch (e: CancellationException) {
            logger.warning(TAG, "failure-record aborted by cancellation (landing=recordFailure): itemId=$itemId")
            throw e
        } catch (e: Throwable) {
            logger.error(TAG, "save-failure record write failed: itemId=$itemId", e)
            false
        }
    }

    /**
     * 실패 시점 편집 [document] 를 복구 스냅샷으로 기록한다 — 기록 자체의 실패는 흡수하고
     * 성패를 반환한다. [recordFailure] 와 동형의 개별 흡수다(editor Spec §12.1 I-3) — 한쪽
     * 기록의 실패가 다른 쪽의 성패를 좌우하지 않는다.
     *
     * @return 기록이 실제로 성공했으면 `true` — 호출자는 이 값을 [SavingState.Error]
     *   재전이의 `snapshotPreserved` 축으로 그대로 표출하고, 성공했을 때만
     *   [recordedSnapshotVersion] 을 갱신한다
     */
    private suspend fun recordSnapshot(document: Document, bodies: BodyStore, failedAt: Long, reason: SaveFailureReason): Boolean {
        return try {
            recoverySnapshotStore.record(itemId, document, bodies, failedAt, reason)
            true
        } catch (e: CancellationException) {
            logger.warning(TAG, "recovery snapshot record aborted by cancellation (landing=recordSnapshot): itemId=$itemId")
            throw e
        } catch (e: Throwable) {
            logger.error(TAG, "recovery snapshot record failed: itemId=$itemId", e)
            false
        }
    }
}

/**
 * 저장 실패의 원인 — 마커·복구 스냅샷 기록 여부와 표출 문면을 가르는 축이다.
 *
 * [Thrown] 은 [LibraryRepository.saveDocument] 가 던진 예외(디스크 풀 등 통상 실패)를,
 * [TargetAbsent] 는 예외 없이 [SaveDocumentOutcome.TARGET_ABSENT] 를 반환한 경로(저장 대상
 * 항목이 삭제됨)를 나타낸다. [handleSaveFailure] 가 이 값으로 마커/스냅샷 기록 여부를
 * 분기한다 — [TargetAbsent] 는 기록하지 않는다(editor Spec §21.3).
 */
private sealed class SaveFailureCause {
    data class Thrown(val throwable: Throwable) : SaveFailureCause()
    object TargetAbsent : SaveFailureCause()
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
    override suspend fun awaitLoaded(): Unit = unreachable()
    override suspend fun get(itemId: String): LibraryItem? = unreachable()
    override suspend fun createDocument(displayName: String?): LibraryItem = unreachable()
    override suspend fun delete(itemId: String): Boolean = unreachable()
    override suspend fun rename(itemId: String, newName: String): Boolean = unreachable()
    override suspend fun saveDocument(itemId: String, document: Document, bodies: BodyStore): SaveDocumentOutcome = unreachable()
    override suspend fun importFromStream(input: InputStream, displayName: String?): LibraryItem = unreachable()
    override suspend fun exportToStream(itemId: String, output: OutputStream): Boolean = unreachable()
    override suspend fun exportToPdfStream(itemId: String, output: OutputStream): Boolean = unreachable()
    override suspend fun ensureThumbnail(itemId: String): String? = unreachable()
}
