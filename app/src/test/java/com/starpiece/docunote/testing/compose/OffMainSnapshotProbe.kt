package com.starpiece.docunote.testing.compose

import androidx.compose.runtime.snapshots.ObserverHandle
import androidx.compose.runtime.snapshots.Snapshot
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * 기준 스레드(보통 Robolectric 메인 = 테스트 본문 스레드)가 아닌 곳에서 일어난 global snapshot
 * 상태 쓰기와 snapshot apply 통지를 모으는 실행 오라클.
 *
 * # 무엇을 재는가
 *
 * composition 범위 코루틴(`produceState` · `LaunchedEffect` · `rememberCoroutineScope().launch`)이
 * 메인이 아닌 스레드에서 끝나는 작업을 기다린 뒤, 그 결과를 메인이 아닌 스레드에서 상태에 쓰거나
 * 그 스레드에서 apply 통지를 보내면 여기에 기록된다. Compose UI 테스트 하니스의 기본 effect
 * 디스패처(`UnconfinedTestDispatcher`)는 재개를 완료 스레드에서 그대로 이어 가고, 재개 직후 그
 * 스레드에서 `Snapshot.sendApplyNotifications()` 를 부른다. 그 통지가 Recomposer 를 깨우면 재합성 ·
 * 레이아웃 변경까지 메인이 아닌 스레드에서 돌아 `CalledFromWrongThreadException` 과 slot table
 * 손상으로 이어질 수 있다. 그 마지막 단계(재합성이 어느 스레드에서 도느냐)는 테스트 스레드의 가상
 * 시계 전진과의 경합이라 비결정적이지만, 이 탐침이 보는 앞 단계(메인이 아닌 스레드의 상태 쓰기 ·
 * apply 통지)는 경합 없이 일어나므로 결정론적인 오라클이 된다.
 *
 * # 관측 근거
 *
 * - global write observer 는 상태를 쓰는 스레드에서 동기로 호출된다
 * - apply observer 는 `Snapshot.sendApplyNotifications()` 를 부른 스레드에서 호출된다
 *
 * 탐침이 꺼진 동안의 쓰기 · 통지는 기록되지 않는다. 기록 항목 형식은 `스레드 이름:대상` 이다
 * (쓰기는 상태 객체의 단순 클래스 이름, apply 는 바뀐 객체 수).
 *
 * # 쓰는 법
 *
 * 관측할 구간을 [start] 와 [close] 사이에 둔다. [start] 를 부른 스레드가 기준 스레드다. 공허한
 * GREEN 을 막으려면, 관측 구간 안에서 대상 경로가 실제로 끝났음을 화면 단언(도달 단언)으로 함께
 * 확인한다 — 경로가 돌지 않았으면 기록도 0 이기 때문이다.
 */
class OffMainSnapshotProbe private constructor(private val baseThread: Thread) : AutoCloseable {

    private val writes = ConcurrentLinkedQueue<String>()
    private val applies = ConcurrentLinkedQueue<String>()

    private val writeHandle: ObserverHandle = Snapshot.registerGlobalWriteObserver { written ->
        val thread = Thread.currentThread()
        if (thread !== baseThread) writes += "${thread.name}:${written.javaClass.simpleName}"
    }

    private val applyHandle: ObserverHandle = Snapshot.registerApplyObserver { changed, _ ->
        val thread = Thread.currentThread()
        if (thread !== baseThread) applies += "${thread.name}:${changed.size}"
    }

    /** 기준 스레드가 아닌 곳에서 일어난 global snapshot 상태 쓰기 기록 (`스레드 이름:대상 클래스`). */
    val offMainWrites: List<String> get() = writes.toList()

    /** 기준 스레드가 아닌 곳에서 보낸 apply 통지 기록 (`스레드 이름:바뀐 객체 수`). */
    val offMainApplies: List<String> get() = applies.toList()

    /** 두 관찰자를 해제한다. 해제 뒤의 쓰기 · 통지는 기록되지 않는다. 여러 번 불러도 무해하다. */
    override fun close() {
        writeHandle.dispose()
        applyHandle.dispose()
    }

    companion object {
        /** 호출 스레드를 기준 스레드로 잡고 관측을 시작한다. */
        fun start(): OffMainSnapshotProbe = OffMainSnapshotProbe(Thread.currentThread())
    }
}
