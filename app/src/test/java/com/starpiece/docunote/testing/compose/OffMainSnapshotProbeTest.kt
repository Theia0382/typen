package com.starpiece.docunote.testing.compose

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import kotlin.concurrent.thread

/**
 * [OffMainSnapshotProbe] 자기진단 — 탐침을 쓰는 가드의 "기록 0건" 이 탐침 고장에 의한 공허한
 * GREEN 이 아님을 보장한다.
 *
 * 상태 객체는 [OffMainSnapshotProbe.start] **전에** 만든다. 같은 global snapshot 세대에서 만들고
 * 쓴 상태는 바뀐 집합에 들지 않아 `Snapshot.sendApplyNotifications()` 가 apply 통지를 내지 않는다.
 * 관찰자 등록이 global snapshot 을 한 세대 전진시키므로, 등록 전에 만든 상태는 다음 세대에서
 * 쓰여 apply 통지에 잡힌다. 이 순서를 어기면 양성 대조의 apply 가 0 이 되어 자기진단이 거짓으로
 * 실패한다. 하니스 대상(`produceState` 의 상태)은 composition 중에 만들어져 결과 쓰기보다 앞선
 * 세대이므로 이 조건을 늘 만족한다.
 */
class OffMainSnapshotProbeTest {

    /** 별도 스레드에서 [block] 을 실행하고 끝날 때까지 기다린다. */
    private fun onOtherThread(block: () -> Unit) {
        thread(name = "probe-self-test-worker") { block() }.join()
    }

    @Test
    fun `양성 대조 - 기준 스레드가 아닌 곳의 상태 쓰기와 apply 통지를 기록한다`() {
        val state = mutableStateOf(0)
        val probe = OffMainSnapshotProbe.start()
        try {
            onOtherThread {
                state.value = 1
                Snapshot.sendApplyNotifications()
            }
        } finally {
            probe.close()
        }

        assertWithMessage("별도 스레드의 상태 쓰기가 기록되지 않았다 — 쓰기 관찰자가 동작하지 않는다")
            .that(probe.offMainWrites).isNotEmpty()
        assertWithMessage("별도 스레드의 apply 통지가 기록되지 않았다 — apply 관찰자가 동작하지 않는다")
            .that(probe.offMainApplies).isNotEmpty()
        assertWithMessage("기록 항목이 쓰기를 한 스레드 이름을 담지 않는다")
            .that(probe.offMainWrites.first()).startsWith("probe-self-test-worker:")
    }

    @Test
    fun `음성 대조 - 기준 스레드의 상태 쓰기와 apply 통지는 기록하지 않는다`() {
        val state = mutableStateOf(0)
        val probe = OffMainSnapshotProbe.start()
        try {
            state.value = 1
            Snapshot.sendApplyNotifications()
        } finally {
            probe.close()
        }

        assertWithMessage("기준 스레드의 상태 쓰기가 off-main 으로 기록됐다")
            .that(probe.offMainWrites).isEmpty()
        assertWithMessage("기준 스레드의 apply 통지가 off-main 으로 기록됐다")
            .that(probe.offMainApplies).isEmpty()
    }

    @Test
    fun `해제 뒤에는 기준 스레드가 아닌 곳의 쓰기와 통지를 기록하지 않는다`() {
        val state = mutableStateOf(0)
        val probe = OffMainSnapshotProbe.start()
        probe.close()

        onOtherThread {
            state.value = 1
            Snapshot.sendApplyNotifications()
        }

        assertWithMessage("해제 뒤 별도 스레드의 상태 쓰기가 기록됐다")
            .that(probe.offMainWrites).isEmpty()
        assertWithMessage("해제 뒤 별도 스레드의 apply 통지가 기록됐다")
            .that(probe.offMainApplies).isEmpty()
    }
}
