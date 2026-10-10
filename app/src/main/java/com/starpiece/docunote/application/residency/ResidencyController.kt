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

/**
 * 편집 세션의 원본 상주 관리자 — 화면에 보이는 페이지와 바이트 예산으로 어느 페이지의 원본을 메모리에 둘지 정하고,
 * 설치된 본문 저장소에 내리기 · 올리기를 시킨다.
 *
 * 다음이 바뀔 때마다 다시 계획한다(앞 갱신은 버린다) — 묶인 저장소, 보이는 페이지 집합, 문서의 원본 구성([BodyLayout] —
 * 페이지 순서와 페이지별 원본 키 집합), 저장소의 고정 전환([BodyStore.pinTransitions] — 저장의 끌어올림 · 재결선처럼 문서
 * 변경 없이 고정 ↔ 상주가 바뀐 때). 텍스트 · 서식만 바뀐 문서는 원본 구성이 같아 다시 계획하지 않는다. 한 번의 갱신은:
 *
 * 1. 보이는 페이지가 없으면 아무것도 하지 않는다 — 화면을 재기 전이나 화면 크기 0 인 순간에 전부 내리지 않는다.
 * 2. 페이지마다 원본 무게(고정 · 내릴 수 있음)를 모으고, 어느 페이지에도 없는 고정 원본 무게(Undo 이력만 쥔 원본)를
 *    예산에서 먼저 뺀 뒤 [ResidencyPlanner] 로 남길 페이지를 정한다. 남길 페이지가 없으면(보이는 페이지가 지금 문서에
 *    없다) 아무것도 하지 않는다.
 * 3. 남길 페이지 밖의 상주 원본을 **먼저** 내린다 — 연속 스크롤 중에는 다음 갱신이 올리기 도중의 갱신을 버리므로,
 *    내리기가 뒤에 있으면 버려진 갱신마다 내리기를 건너뛰어 지나친 페이지가 쌓인다.
 * 4. 보이는 페이지부터 거리순으로 페이지마다 올린다. 한 페이지가 실패해도 나머지는 올리고, 실패한 페이지는 화면이
 *    LOD 로 그리다가 다음 갱신 때 다시 시도한다. 원본이 새로 올라온 페이지마다 [epoch] 를 올린다.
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
        val weights = layout.pages.map { weightOf(store, it) }
        val pinnedOutside = (store.pinnedBytes() - weights.sumOf { it.pinnedBytes }).coerceAtLeast(0)
        val keep = ResidencyPlanner.plan(weights, pages, (budgetBytes - pinnedOutside).coerceAtLeast(0))
        if (keep.isEmpty()) return

        val keysById = layout.pages.associate { it.id to it.keys }
        val keysOf = keep.associateWith { keysById.getValue(it) }
        val evicted = layout.pages.sumOf { page -> if (page.id in keep) 0 else page.keys.count { store.isResident(it) } }
        store.evictExcept(keysOf.values.flatMapTo(HashSet()) { it })
        val loadNanos = System.nanoTime()

        var loaded = 0
        var failed = 0
        for (pageId in keep) {
            try {
                if (loadMissing(store, keysOf.getValue(pageId))) {
                    loaded++
                    _epoch.update { it + 1 }
                }
            } catch (e: BodyUnavailableException) {
                failed++
                logger.warning(TAG, "page originals unavailable, drawing LOD: page=${pageId.raw} key=${e.keyRaw}")
            }
        }
        logger.debug(
            TAG,
            "residency plan visible=${pages.size} keep=${keep.size} evicted=$evicted loaded=$loaded failed=$failed " +
                "pinnedOutside=$pinnedOutside planMs=${(loadNanos - startNanos) / 1_000_000} " +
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

    /** [key] 의 원본이 내릴 수 있는 상주로 메모리에 있는가 — 고정 원본은 내리지 않으므로 세지 않는다. */
    private fun BodyStore.isResident(key: BodyKey): Boolean = peekAny(key) != null && !weightOf(key).pinned

    private fun BodyLookup.peekAny(key: BodyKey): Any? = when (key) {
        is StrokeBodyKey -> peek(key)
        is MediaBodyKey -> peek(key)
    }

    private companion object {
        const val TAG = "ResidencyController"
    }
}
