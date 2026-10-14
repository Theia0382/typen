package com.starpiece.docunote.application.residency

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.document.body.BodyKey
import com.starpiece.docunote.domain.document.body.BodyLookup
import com.starpiece.docunote.domain.document.body.BodyStore
import com.starpiece.docunote.domain.document.body.BodyUnavailableException
import com.starpiece.docunote.domain.document.body.MediaBodyKey
import com.starpiece.docunote.domain.document.body.PageWeight
import com.starpiece.docunote.domain.document.body.ResidencyPlanner
import com.starpiece.docunote.domain.document.body.StrokeBodyKey
import com.starpiece.docunote.domain.document.body.bodyKeys
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

/**
 * 편집 세션의 원본 상주 관리자 — 화면에 보이는 페이지와 바이트 예산으로 어느 페이지의 원본을 메모리에 둘지 정하고,
 * 설치된 본문 저장소에 내리기 · 올리기를 시킨다.
 *
 * 다음이 바뀔 때마다 다시 계획한다(앞 갱신은 버린다) — 묶인 저장소, 보이는 페이지 집합, 문서의 원본 구성([BodyLayout] —
 * 페이지 순서와 페이지별 원본 키 집합), 저장소의 고정 전환([BodyStore.pinTransitions] — 저장의 끌어올림 · 재결선처럼 문서
 * 변경 없이 고정 ↔ 상주가 바뀐 때). 텍스트 · 서식만 바뀐 문서는 원본 구성이 같아 다시 계획하지 않는다. 한 번의 갱신은:
 *
 * 1. 보이는 페이지가 없으면 아무것도 하지 않는다 — 화면을 재기 전이나 화면 크기 0 인 순간에 전부 내리지 않는다.
 * 2. [ResidencyPlanner] 로 남길 페이지를 정한다 — 보이지 않는 곳의 고정 원본 무게(저장소 고정 합 − 보이는 페이지 고정)를
 *    예산에서 먼저 빼고, 보이는 페이지와 거리순으로 방문한 페이지의 무게만 묻는다. 남길 페이지가 없으면(보이는 페이지가
 *    지금 문서에 없다) 아무것도 하지 않는다.
 * 3. 내릴 것이 생길 수 있는 계획(아래 기억 문단의 조건)이면 남길 페이지 밖의 상주 원본을 올리기보다 **먼저** 내린다 —
 *    연속 스크롤 중에는 다음 갱신이 올리기 도중의 갱신을 버리므로, 내리기가 뒤에 있으면 버려진 갱신마다 내리기를 건너뛰어
 *    지나친 페이지가 쌓인다. 로그의 내린 수는 저장소가 실제로 내린 수다(레이아웃 밖 상주 포함, 내리지 않은 계획은 0).
 * 4. 보이는 페이지부터 거리순으로 페이지마다 올린다 — 다 올라 있다고 기억한 페이지는 건너뛴다. 한 페이지가 실패해도
 *    나머지는 올리고, 실패한 페이지는 화면이 LOD 로 그리다가 다음 갱신 때 다시 시도한다. 원본이 새로 올라온 페이지마다
 *    [epoch] 를 올린다.
 *
 * 앞 계획의 페이지 기억(키 집합 · 무게 · 다 올라 있음)을 다음 계획에 다시 쓴다 — 저장소 세대
 * ([BodyStore.residencyGeneration])가 앞 계획이 끝났을 때 기대한 값(시작 세대 + 자기 축출 · 적재 호출 몫)과 같을 때만. 다르면
 * 다른 호출(편집 고정 · 스포이드 적재 · 상주를 옮긴 끌어올림)이 맵을 바꾼 것이라 기억을 버리고, 세대는 같고 고정 전환만
 * 늘었으면(저장의 끌어올림 · 재결선) 고정이 있거나 덜 올라간 페이지 기억만 버린다. 그래서 보통 계획은 바뀐 페이지만 저장소에
 * 묻고, 내릴 것이 생길 수 있을 때만 축출하며, 다 올라 있는 페이지는 적재 확인을 건너뛴다. 계획 결과는 기억이 없을 때와 같다.
 *
 * 내리기 · 올리기는 문서 값을 바꾸지 않는다 — 명령 · Undo · 자동 저장과 무관하다.
 *
 * @param scope 갱신을 돌리는 범위 — 편집 세션(ViewModel) 수명.
 * @param budgetBytes 보이는 페이지 밖 원본의 상한([ResidencyBudget]).
 * @param document 편집 중인 문서 — 페이지와 원본 키는 언제나 지금 문서에서 얻는다.
 * @param planDispatcher 계획 · 무게 계산을 돌리는 디스패처.
 */
class ResidencyController(
    scope: CoroutineScope,
    private val budgetBytes: Long,
    private val document: StateFlow<Document>,
    private val logger: Logger,
    private val planDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val bound = MutableStateFlow<BodyStore?>(null)
    private val visible = MutableStateFlow<Set<PageId>>(emptySet())
    private val _epoch = MutableStateFlow(0L)

    // 앞 계획의 페이지 기억과 그 기억이 맞는 저장소 상태 — 계획 디스패처의 수집 안에서만 읽고 쓴다(갱신은 하나씩 돈다).
    private val memo = HashMap<PageId, PageMemo>()
    private var token: MemoToken? = null
    private var lastKeep: Set<PageId> = emptySet()

    // 문서의 원본 구성 — 앞 구성과 overlay 목록이 같은 페이지는 키 집합을 재사용하고, 같은 구성이면 내보내지 않는다.
    private val layout: Flow<BodyLayout> = document
        .scan<Document, BodyLayout?>(null) { previous, doc -> BodyLayout.of(doc, previous) }
        .filterNotNull()
        .distinctUntilChanged()

    /** 상주 원본이 늘어날 때마다 1 씩 오른다 — 화면이 다시 그릴 신호. 문서 값 · 문서 버전과 무관하다. */
    val epoch: StateFlow<Long> = _epoch.asStateFlow()

    init {
        // 계획 · 무게 계산 · 적재 대기는 화면 스레드와 무관하다 — 수집부터 계획 디스패처에서 돈다. 저장소가 바뀌면 바깥
        // collectLatest 가 안쪽 수집(진행 중 계획 포함)을 버리고 새 저장소의 고정 전환으로 다시 수집한다.
        scope.launch(planDispatcher) {
            bound.collectLatest { store ->
                // 기억은 키를 쥐고 토큰은 저장소를 약하게 쥔다 — 저장소를 바꾸거나 놓으면 비워 놓은 저장소의 키 · 원본 수명을 늘리지 않는다.
                forget()
                if (store == null) return@collectLatest
                combine(visible, layout, store.pinTransitions) { pages, shape, _ -> pages to shape }
                    .collectLatest { (pages, shape) -> refresh(store, pages, shape) }
            }
        }
    }

    /** 설치된 저장소를 [bodies] 로 바꾼다 — 진행 중 갱신을 버리고 새 저장소로 다시 계획한다. */
    fun bind(bodies: BodyStore) {
        bound.value = bodies
    }

    /**
     * 저장소 참조를 놓는다 — 편집 세션이 끝날 때. 이 관리자를 붙든 것이 남아도 저장소의 원본은 붙들지 않는다. 이후
     * 갱신은 아무것도 하지 않고 [awaitOriginals] 는 실패한다.
     */
    fun unbind() {
        bound.value = null
    }

    /** 화면에 보이는 페이지 — 같은 집합이면 다시 계획하지 않는다. */
    fun onVisiblePages(pages: Set<PageId>) {
        visible.value = pages
    }

    /**
     * [pages] 의 원본을 메모리에 올릴 때까지 기다린다 — 원본으로 그린 그림이 필요한 연산(스포이드)이 그리기 전에 부른다.
     *
     * @throws BodyUnavailableException 묶인 저장소가 없거나 원본을 읽을 수 없는 경우.
     */
    suspend fun awaitOriginals(pages: Set<PageId>) {
        val store = bound.value ?: throw BodyUnavailableException("(상주 관리자에 묶인 본문 저장소 없음)")
        val keys = document.value.pages.filter { it.id in pages }.flatMapTo(HashSet()) { it.bodyKeys() }
        if (loadMissing(store, keys)) _epoch.update { it + 1 }
    }

    private suspend fun refresh(store: BodyStore, pages: Set<PageId>, layout: BodyLayout) {
        if (pages.isEmpty()) return
        val startNanos = System.nanoTime()

        // 앞 계획의 기억이 저장소와 맞는지 — 세대가 기대값과 같으면 그 사이 맵을 바꾼 호출이 없었다. 세대는 같고 고정 전환만
        // 늘었으면 저장의 끌어올림 · 재결선만 있었으므로 고정이 있거나 덜 올라간 페이지의 기억만 버린다(다 올라 있고 고정이
        // 없는 페이지의 무게는 그대로다). 이 계획이 끝까지 가야 토큰을 다시 세운다 — 취소 · 실패한 계획 뒤에는 기억 없이 돈다.
        val generation = store.residencyGeneration()
        val transitions = store.pinTransitions.value
        val previous = token
        token = null
        var forgotAll = false
        var partlyForgot = false
        if (previous == null || !previous.isFor(store) || generation != previous.generation) {
            memo.clear()
            forgotAll = true
        } else if (transitions != previous.pinTransitions) {
            memo.values.removeIf { it.weight.pinnedBytes > 0 || !it.allResident }
            partlyForgot = true
        }

        val pageById = layout.pages.associateBy { it.id }
        val visited = HashSet<PageId>()
        var keysChanged = false
        // 플래너는 보이는 페이지와 거리순으로 방문한 페이지의 무게만 묻는다 — 문서가 커도 예산 창 밖은 훑지 않고, 기억한
        // 페이지는 저장소에 묻지 않는다.
        val plan = ResidencyPlanner.plan(layout.pages.map { it.id }, pages, budgetBytes, store.pinnedBytes()) { id ->
            visited += id
            val page = pageById.getValue(id)
            val remembered = memo[id]
            if (remembered != null && remembered.keys == page.keys) {
                remembered.weight
            } else {
                if (remembered != null) keysChanged = true
                weightOf(store, page).also { memo[id] = PageMemo(page.keys, it, allResident = false) }
            }
        }
        val keep = plan.keep
        if (keep.isEmpty()) {
            memo.clear()
            return
        }

        // 내릴 것이 생길 수 있을 때만 축출한다 — 창을 떠난 페이지, 키 집합이 바뀐 페이지(지운 키의 상주), 기억을 버린 계획,
        // 저장의 재결선(창 밖 페이지에 편집이 고정한 원본이 상주로 바뀌었을 수 있다 — 떠난 페이지가 없어도 내려야 한다).
        val keysOf = keep.associateWith { pageById.getValue(it).keys }
        val mayEvict = forgotAll || partlyForgot || keysChanged || (lastKeep - keep).isNotEmpty()
        val evicted = if (mayEvict) store.evictExcept(keysOf.values.flatMapTo(HashSet()) { it }) else 0
        if (mayEvict) memo.keys.retainAll(keep)
        val loadNanos = System.nanoTime()

        var loaded = 0
        var failed = 0
        var loads = 0
        for (pageId in keep) {
            val page = pageById.getValue(pageId)
            val remembered = memo[pageId]
            if (remembered != null && remembered.allResident && remembered.keys == page.keys) continue
            try {
                val didLoad = loadMissing(store, page.keys)
                if (didLoad) {
                    loads++
                    loaded++
                    _epoch.update { it + 1 }
                }
                // 적재 뒤 무게는 메모리 무게 합이다. 같은 원본 키가 여러 페이지에 있으면 앞 페이지의 적재가 이 페이지 무게도
                // 바꾸므로, 이 계획에서 적재가 있었으면 이 페이지 키도 다시 묻는다.
                val weight = if (loads > 0 || remembered == null) weightOf(store, page) else remembered.weight
                memo[pageId] = PageMemo(page.keys, weight, allResident = true)
            } catch (e: BodyUnavailableException) {
                // loadMissing 은 load 를 부른 뒤에만 던진다 — 세대는 올랐지만 이 계획은 토큰을 세우지 않는다.
                loads++
                failed++
                memo.remove(pageId)
                logger.warning(TAG, "page originals unavailable, drawing LOD: page=${pageId.raw} key=${e.keyRaw}")
            }
        }

        // 기억은 이 계획이 방문한 페이지 것만 남긴다 — 지난 키 집합이 키 · 고정 원본의 수명을 늘리지 않게. 적재가 있었으면
        // 남기지 않을 페이지의 기억(공유 키로 무게가 바뀌었을 수 있다)도 버린다.
        memo.keys.retainAll(visited)
        if (loads > 0) memo.keys.retainAll(keep)
        lastKeep = keep
        if (failed == 0) token = MemoToken(store, generation + (if (evicted > 0) 1 else 0) + loads, transitions)
        logger.debug(
            TAG,
            "residency plan visible=${pages.size} keep=${keep.size} evicted=$evicted loaded=$loaded failed=$failed " +
                "pinnedOutside=${plan.pinnedElsewhere} planMs=${(loadNanos - startNanos) / 1_000_000} " +
                "loadMs=${(System.nanoTime() - loadNanos) / 1_000_000}",
        )
    }

    /** [page] 원본 무게를 고정 · 내릴 수 있음으로 나눠 합한다. */
    private fun weightOf(store: BodyStore, page: BodyLayout.PageBodies): PageWeight {
        var evictable = 0L
        var pinned = 0L
        for (key in page.keys) {
            val weight = store.weightOf(key)
            if (weight.pinned) pinned += weight.bytes else evictable += weight.bytes
        }
        return PageWeight(page.id, evictable, pinned)
    }

    /** [keys] 가운데 메모리에 없는 원본이 있으면 올리고 `true`, 모두 있으면 `false`. */
    private suspend fun loadMissing(store: BodyStore, keys: Collection<BodyKey>): Boolean {
        if (keys.none { store.peekAny(it) == null }) return false
        store.load(keys)
        return true
    }

    private fun forget() {
        memo.clear()
        token = null
        lastKeep = emptySet()
    }

    private fun BodyLookup.peekAny(key: BodyKey): Any? = when (key) {
        is StrokeBodyKey -> peek(key)
        is MediaBodyKey -> peek(key)
    }

    /** 페이지 하나의 기억 — [keys] 가 지금 구성의 그 페이지 키 집합과 같을 때만 쓴다. */
    private class PageMemo(val keys: Set<BodyKey>, val weight: PageWeight, val allResident: Boolean)

    /**
     * 기억이 맞는 저장소 상태 — 그 계획이 끝났을 때 기대하는 세대와 고정 전환 횟수.
     *
     * 저장소는 약하게 쥔다 — 토큰은 저장소를 바꾸거나 놓을 때 수집 안의 [forget] 이 비우지만, 편집 세션 해제는 갱신 범위
     * (ViewModel 범위)를 먼저 닫은 뒤 [unbind] 를 부르므로 그 [forget] 이 돌지 않는다. 강하게 쥐면 해제된 관리자를 붙든 것이
     * 남는 동안 닫힌 세션의 저장소와 상주 원본 전부가 남는다.
     */
    private class MemoToken(store: BodyStore, val generation: Long, val pinTransitions: Long) {
        private val store = WeakReference(store)

        /** 이 토큰이 [candidate] 저장소의 상태인가. */
        fun isFor(candidate: BodyStore): Boolean = store.get() === candidate
    }

    private companion object {
        const val TAG = "ResidencyController"
    }
}
