package com.starpiece.typen.presentation.compose.screens

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.PageId
import com.starpiece.typen.viewport.ViewportAnchor
import org.junit.Test

/**
 * [ViewportAnchorCaptureDecision.decide] 판정 표(사용자 조작 래치 × 진입 앵커 유무 × 캡처 결과 →
 * 기록/유지/지움)의 순수 JVM 단위 테스트. Android/Compose 비의존 순수 함수이므로 `@RunWith`
 * 없이 plain JUnit 으로 검증한다.
 */
class ViewportAnchorCaptureDecisionTest {

    private val sampleAnchor = ViewportAnchor(
        pageId = PageId.generate(),
        pageIndex = 1,
        point = PointEMU(Emu(100_000L), Emu(200_000L))
    )

    /** 래치가 참이고 캡처가 해상되면(진입 앵커 유무와 무관) 그 지점을 새 앵커로 기록한다. */
    @Test
    fun `사용자가 뷰포트를 조작한 뒤 캡처가 해상되면 그 지점을 기록한다`() {
        val withEntryAnchor = ViewportAnchorCaptureDecision.decide(
            userHasTransformed = true,
            hasRestoreAnchor = true,
            captured = sampleAnchor
        )
        val withoutEntryAnchor = ViewportAnchorCaptureDecision.decide(
            userHasTransformed = true,
            hasRestoreAnchor = false,
            captured = sampleAnchor
        )
        assertThat(withEntryAnchor).isEqualTo(ViewportAnchorCaptureOutcome.Record(sampleAnchor))
        assertThat(withoutEntryAnchor).isEqualTo(ViewportAnchorCaptureOutcome.Record(sampleAnchor))
    }

    /** 래치가 참이어도 캡처가 방어적으로 null(측정 전 · 빈 문서)이면 아무 것도 하지 않는다. */
    @Test
    fun `사용자가 뷰포트를 조작했지만 캡처가 null 이면 유지한다`() {
        val decision = ViewportAnchorCaptureDecision.decide(
            userHasTransformed = true,
            hasRestoreAnchor = true,
            captured = null
        )
        assertThat(decision).isEqualTo(ViewportAnchorCaptureOutcome.Retain)
    }

    /** 래치가 거짓인 구간에 진입 앵커가 있으면 재캡처로 덮어쓰지 않고 그대로 둔다. */
    @Test
    fun `사용자 미조작 구간에서 진입 앵커가 있으면 유지한다`() {
        val decision = ViewportAnchorCaptureDecision.decide(
            userHasTransformed = false,
            hasRestoreAnchor = true,
            captured = sampleAnchor
        )
        assertThat(decision).isEqualTo(ViewportAnchorCaptureOutcome.Retain)
    }

    /** 래치가 거짓인 구간에 진입 앵커도 없으면(순수 fit-whole 세션) 저장된 앵커를 지운다. */
    @Test
    fun `사용자 미조작 구간에서 진입 앵커도 없으면 지운다`() {
        val decision = ViewportAnchorCaptureDecision.decide(
            userHasTransformed = false,
            hasRestoreAnchor = false,
            captured = sampleAnchor
        )
        assertThat(decision).isEqualTo(ViewportAnchorCaptureOutcome.Clear)
    }
}
