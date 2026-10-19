package com.starpiece.docunote.domain.editor

import java.util.ArrayDeque
import java.util.Deque

/**
 * Undo 항목 수 상한 — [DefaultUndoStack.push] · [DefaultUndoStack.commitGroup] 이 만드는 항목을 센다. 넘치면 가장
 * 오래된 항목을 버린다(ADR-0218).
 */
const val UNDO_MAX_DEPTH: Int = 100

/**
 * [UndoStack] 의 표준 구현 — 두 개의 LIFO [Deque] (undoStack / redoStack) + composing group
 * 상태 + time-based debounce buffering.
 *
 * # 알고리즘 (currentSnapshot 외부 주입)
 *
 * - [push] : undoStack 에 push + redoStack.clear (분기 stack 정책 — Redo branch 0).
 *   group 활성 시 첫 push 의 snapshot 만 group 복원 지점으로 보존. debounce 활성 시 buffer
 *   window 내 연속 push 는 skip.
 * - [undo] : undoStack 에서 pop (backward target 반환) + **인자 `currentSnapshot` 을 redoStack 으로
 *   push** (mutation 직후 state). group 활성 시 자동 commitGroup 후 진행.
 * - [redo] : redoStack 에서 pop (forward target 반환) + **인자 `currentSnapshot` 을 undoStack 으로
 *   push** (mutation 직전 state). group 활성 시 자동 commitGroup 후 진행.
 * - [clear] : undoStack + redoStack 모두 비움 + group 해제 + debounce 상태 초기화.
 *
 * # Composing group
 *
 * - [beginGroup] : group 시작. 이미 활성이면 기존 group 암묵 commit 후 새 group 시작.
 * - [commitGroup] : group 종료. 보존된 첫 snapshot 을 undoStack 에 push하며 barrier-after 를
 *   함께 확정 (빈 group 도 동일 — entry 만 만들지 않을 뿐 barrier 는 확정).
 * - [cancelGroup] : group 취소. 보존된 첫 snapshot 반환 (호출자가 RollbackToSnapshot 사용).
 * - [commitGroup] · [cancelGroup] 은 활성 group 의 소유자([UndoGroupOwner])와 같을 때만 닫는다.
 * - group 활성 중에는 debounce buffering 이 무시됩니다 (group 이 debounce 보다 우선).
 *
 * # Debounce buffering
 *
 * 흡수 여부는 두 독립 축으로 결정됩니다 — 전방 축 bufferable(이번 [push] 가 흡수될 수
 * 있는가) 과 후방 축 chainable(직전 push 가 남긴 entry 로 후속 흡수를 허용하는가) 이 모두
 * 참이고 이전 push 와의 시간 간격이 [bufferWindowMs] 미만이면 이전 entry 를 유지하고 새
 * push 를 skip 합니다 (연속 타이핑을 단일 Undo entry 로 묶기). [bufferable] 이 false
 * (서식/구조 변경 등) 이거나 직전 entry 의 chainable 이 false ([commitGroup] 의 barrier-after
 * 확정 포함) 이면 debounce 를 적용하지 않고 별도 entry 를 생성합니다.
 *
 * # 메모리 사용량
 *
 * 본 구현은 [DocumentSnapshot] 인스턴스의 reference 만 보유합니다. Document immutable 패턴의
 * 구조적 sharing 으로 변경되지 않은 paragraph / Run / overlay 등 하위 element 인스턴스는
 * 인스턴스 동일성이 보존되므로, 연속 mutation 으로 N 개의 snapshot 이 stack 에 쌓여도 실제
 * 메모리 증가량은 변경된 부분 트리만큼만 발생합니다.
 *
 * Undo 항목 수는 [maxDepth] 를 넘지 않습니다 — 넘치면 가장 오래된 스냅샷을 버리고, 그 스냅샷만 쥐던 element ·
 * 원본은 도달 불가가 되어 해제됩니다. 상한은 새 항목을 만드는 두 곳([push] · [commitGroup])에서 검사합니다.
 * [undo] · [redo] 는 한쪽에서 한 항목을 꺼낸 만큼 다른 쪽에 한 항목(현재 상태)을 넣어 Undo · Redo 합을 바꾸지
 * 않고, 그 두 곳 뒤에는 Redo 가 비어 있으므로 Undo · Redo 합도 상한을 넘지 않습니다.
 *
 * # Domain Layer 순수성
 *
 * 본 클래스는 `java.util.ArrayDeque` 만 사용 — JVM 표준 라이브러리 의존, `android.*` /
 * `androidx.*` 의존 0.
 *
 * # thread safety
 *
 * 본 구현은 thread-safe 하지 않습니다. EditorEngine 의 모든 dispatch 가 단일 스레드 (UI
 * 스레드 또는 Editor 의 단일 dispatcher) 에서 직렬 수행된다는 전제. 다중 스레드 동시 접근이
 * 필요한 경우 외부 동기화 책임은 호출자에 위임됩니다.
 *
 * @param bufferWindowMs debounce buffer window (ms). 연속 push 사이의 시간 간격이 이 값 미만이면
 *   이전 entry 를 유지하고 새 push 를 skip 합니다. default 800ms
 *   ([CursorPolicy.insertBufferWindowMs] 주입 권장).
 * @param timeProvider 현재 시각 (epoch ms) 제공 함수. 테스트에서 시간을 제어하기 위해
 *   생성자 주입합니다.
 * @param maxDepth Undo 항목 수 상한 (1 이상). default [UNDO_MAX_DEPTH].
 * @throws IllegalArgumentException [maxDepth] 가 1 미만인 경우.
 *
 * @see UndoStack
 * @see DocumentSnapshot
 */
class DefaultUndoStack(
    private val bufferWindowMs: Long = 800L,
    private val timeProvider: () -> Long = { System.currentTimeMillis() },
    private val maxDepth: Int = UNDO_MAX_DEPTH
) : UndoStack {

    init {
        require(maxDepth >= 1) { "maxDepth must be >= 1 (got $maxDepth)" }
    }

    private val undoDeque: Deque<DocumentSnapshot> = ArrayDeque()
    private val redoDeque: Deque<DocumentSnapshot> = ArrayDeque()

    // =========================================================================
    // Composing group 상태
    // =========================================================================

    /**
     * group 의 첫 push snapshot — composing 시작 직전 상태. group 확정 시 undoStack 에
     * 단일 entry 로 push 됩니다.
     */
    private var groupStartSnapshot: DocumentSnapshot? = null

    private var groupOwner: UndoGroupOwner? = null
    override val activeGroupOwner: UndoGroupOwner? get() = groupOwner

    // =========================================================================
    // Debounce buffering 상태
    // =========================================================================

    /**
     * 마지막 push 시각 (epoch ms). debounce window 판정에 사용.
     */
    private var lastPushTimeMs: Long = 0L

    /**
     * 마지막 push 가 후속 흡수를 허용했는지 여부(barrier-after). 이 값이 false 이면 다음
     * push 에서 debounce 를 적용하지 않습니다 — 이전 push 의 `bufferable` 이 아니라
     * `chainable` 축을 부기합니다(서식 변경 등 non-chainable push, 또는 [commitGroup] 의
     * barrier-after 확정이 debounce chain 을 끊음).
     */
    private var lastPushChainable: Boolean = false

    // =========================================================================
    // canUndo / canRedo
    // =========================================================================

    override val canUndo: Boolean get() = undoDeque.isNotEmpty()
    override val canRedo: Boolean get() = redoDeque.isNotEmpty()

    // =========================================================================
    // push — group + debounce 통합
    // =========================================================================

    override fun push(snapshot: DocumentSnapshot, bufferable: Boolean, chainable: Boolean) {
        if (groupOwner != null) {
            // group 활성: 첫 push 의 snapshot 만 group 복원 지점으로 보존.
            if (groupStartSnapshot == null) {
                groupStartSnapshot = snapshot
            }
            // group 진행 중: undoStack 에 push 하지 않음.
            // RedoStack 은 clear (분기 stack 정책 — 새 mutation 발생).
            redoDeque.clear()
            return
        }

        val now = timeProvider()
        val elapsed = now - lastPushTimeMs

        // debounce: 이번 push 가 bufferable(전방) 이고 직전 push 가 chainable(후방) 이며
        // window 내 → skip. 흡수된 push 는 entry 를 만들지 않으므로 직전 entry 의
        // chainable 이 그대로 유효 — lastPushChainable 은 갱신하지 않는다.
        if (bufferable && lastPushChainable && elapsed < bufferWindowMs) {
            // 이전 entry 유지 (새 push 무시) — 첫 snapshot 보존.
            redoDeque.clear()
            lastPushTimeMs = now
            return
        }

        // 일반 push.
        pushUndoEntry(snapshot)
        redoDeque.clear()
        lastPushTimeMs = now
        lastPushChainable = chainable
    }

    // =========================================================================
    // undo / redo — group 활성 시 자동 commit
    // =========================================================================

    override fun undo(currentSnapshot: DocumentSnapshot): DocumentSnapshot? {
        groupOwner?.let(::commitGroup)
        val snapshot = undoDeque.pollFirst() ?: return null
        redoDeque.push(currentSnapshot)
        return snapshot
    }

    override fun redo(currentSnapshot: DocumentSnapshot): DocumentSnapshot? {
        groupOwner?.let(::commitGroup)
        val snapshot = redoDeque.pollFirst() ?: return null
        undoDeque.push(currentSnapshot)
        return snapshot
    }

    // =========================================================================
    // clear — 모든 상태 초기화
    // =========================================================================

    override fun clear() {
        groupOwner = null
        groupStartSnapshot = null
        lastPushTimeMs = 0L
        lastPushChainable = false
        undoDeque.clear()
        redoDeque.clear()
    }

    // =========================================================================
    // Composing group API
    // =========================================================================

    override fun beginGroup(owner: UndoGroupOwner) {
        // 이미 활성이면(소유자 무관) 기존 group 을 암묵 commit 후 새 group 시작.
        groupOwner?.let(::commitGroup)
        groupOwner = owner
        groupStartSnapshot = null
    }

    override fun commitGroup(owner: UndoGroupOwner) {
        if (groupOwner != owner) return
        val startSnapshot = groupStartSnapshot
        if (startSnapshot != null) {
            pushUndoEntry(startSnapshot)
        }
        // barrier-after 확정 — group entry 뒤의 첫 push 가 이 entry 로 흡수되지 않는다.
        // 부기 소유자를 이 한 곳으로 닫아 group 경계를 새어 나가는 chainable 상태(예: 선택
        // 대체 뒤 열린 group)를 여기서 끊는다.
        lastPushChainable = false
        lastPushTimeMs = timeProvider()
        groupOwner = null
        groupStartSnapshot = null
    }

    override fun cancelGroup(owner: UndoGroupOwner): DocumentSnapshot? {
        if (groupOwner != owner) return null
        val snapshot = groupStartSnapshot
        groupOwner = null
        groupStartSnapshot = null
        return snapshot
    }

    // =========================================================================
    // 상한
    // =========================================================================

    /** 새 Undo 항목을 넣고, 항목 수가 [maxDepth] 를 넘으면 가장 오래된 항목(덱 꼬리)부터 버린다. */
    private fun pushUndoEntry(snapshot: DocumentSnapshot) {
        undoDeque.push(snapshot)
        while (undoDeque.size > maxDepth) {
            undoDeque.removeLast()
        }
    }
}
