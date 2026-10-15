package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.editor.RevealArea
import com.starpiece.docunote.domain.editor.RevealTarget
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.ViewportAnchor
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Test

/**
 * 뷰포트 기록의 DEBUG 로그 문면 표([debugLogLines]) — 실기기 판정의 로그 앵커가 이 문면에 기대므로 소리 없이 바뀌지 않게 잠근다.
 * 기대 문자열은 접두 9 종(`center basis=` · `restore anchor ` · `axis switch ` · `reclamp keep-axis ` · `follow offsetY ` ·
 * `reveal geometry unresolved ` · `reveal band ` · `reveal geometry fallback ` · `hold anchor=`)을 수기로 적은 리터럴이다.
 */
class DebugLogViewportWriteObserverTest {

    private val pageId = PageId("abcdefghij")
    private val before = TransformState(scale = 1f, offsetX = 0f, offsetY = 10f)
    private val after = TransformState(scale = 2f, offsetX = 3f, offsetY = 40f)
    private val anchor = ViewportAnchor(pageId = pageId, pageIndex = 2, point = PointEMU(3_780_000L, 2_000_000L))
    private val rect = RectEMU(left = 1L, top = 2L, right = 3L, bottom = 4L)

    private fun wrote(writer: ViewportWriter, detail: ViewportWriteDetail?) =
        ViewportWriteRecord(writer, ViewportWriteOutcome.Wrote(before, after, detail))

    @Test
    fun `초기 배치는 기준 크기 줄과 복원 앵커 줄을 낸다`() {
        val record = wrote(
            ViewportWriter.INITIAL_PLACEMENT,
            ViewportWriteDetail.InitialPlacement(IntSize(1000, 800), IntSize(1000, 700), PageFlowAxis.VERTICAL, anchor)
        )

        assertThat(debugLogLines(record)).containsExactly(
            "center basis=(1000,800) shrink=100 fit=2.0",
            "restore anchor page#=3 id=abcdefgh axis=VERTICAL x=3780000 y=2000000 fit=2.0 offsetX=3.0 offsetY=40.0",
        ).inOrder()
    }

    @Test
    fun `복원 앵커가 없는 초기 배치는 기준 크기 줄만 낸다`() {
        val record = wrote(
            ViewportWriter.INITIAL_PLACEMENT,
            ViewportWriteDetail.InitialPlacement(IntSize(1000, 700), IntSize(1000, 700), PageFlowAxis.HORIZONTAL, null)
        )

        assertThat(debugLogLines(record)).containsExactly("center basis=(1000,700) shrink=0 fit=2.0")
    }

    @Test
    fun `방향 전환 · 재-clamp 중심축 보존 · 커서 추종 · 화면 유지 문면`() {
        assertThat(
            debugLogLines(
                wrote(ViewportWriter.AXIS_SWITCH, ViewportWriteDetail.AxisSwitch(PageFlowAxis.VERTICAL, PageFlowAxis.HORIZONTAL, anchor))
            )
        ).containsExactly(
            "axis switch VERTICAL→HORIZONTAL anchor page#=3 point=PointEMU(x=3780000, y=2000000) scale=1.0→2.0 " +
                "offset (0.0,10.0)→(3.0,40.0)"
        )
        assertThat(
            debugLogLines(wrote(ViewportWriter.RECLAMP, ViewportWriteDetail.ReclampKeepAxis(PageFlowAxis.VERTICAL, 400f, 500f)))
        ).containsExactly("reclamp keep-axis VERTICAL cross 400.0→500.0 offset (0.0,10.0)→(3.0,40.0)")
        assertThat(
            debugLogLines(
                wrote(
                    ViewportWriter.CARET_FOLLOW,
                    ViewportWriteDetail.CaretFollow(CaretFollowKey(pageId, rect, 7f), TransformState(1f, 5f, 6f), 600)
                )
            )
        ).containsExactly(
            "follow offsetY 6.0→40.0 offsetX 5.0→3.0 key=(page=abcdefgh,rect=RectEMU(left=1, top=2, right=3, bottom=4)," +
                "pageMain=7.0) scale=2.0 vpH=600"
        )
        assertThat(
            debugLogLines(wrote(ViewportWriter.VIEWPORT_HOLD, ViewportWriteDetail.ViewportHold(textAnchor = true, anchor = anchor)))
        ).containsExactly("hold anchor=text page#=3 point=PointEMU(x=3780000, y=2000000) offset (0.0,10.0)→(3.0,40.0)")
        assertThat(
            debugLogLines(wrote(ViewportWriter.VIEWPORT_HOLD, ViewportWriteDetail.ViewportHold(textAnchor = false, anchor = anchor)))
        ).containsExactly("hold anchor=page page#=3 point=PointEMU(x=3780000, y=2000000) offset (0.0,10.0)→(3.0,40.0)")
    }

    @Test
    fun `되돌림 미해상 · 밴드 · 폴백 문면`() {
        val target = RevealTarget(pageId, RevealArea.WholePage)
        assertThat(
            debugLogLines(
                ViewportWriteRecord(
                    ViewportWriter.REVEAL,
                    ViewportWriteOutcome.Skipped(ViewportSkipReason.REVEAL_UNRESOLVED, ViewportWriteDetail.RevealUnresolved(target))
                )
            )
        ).containsExactly("reveal geometry unresolved target=RevealTarget(ownerPageId=PageId(raw=abcdefghij), area=WholePage)")
        assertThat(
            debugLogLines(wrote(ViewportWriter.REVEAL, ViewportWriteDetail.RevealBand(RevealResolution.OVERLAY, 3, rect)))
        ).containsExactly("reveal band resolution=OVERLAY page#=3 bandRect=RectEMU(left=1, top=2, right=3, bottom=4)")
        assertThat(
            debugLogLines(
                ViewportWriteRecord(
                    ViewportWriter.REVEAL,
                    ViewportWriteOutcome.Skipped(
                        ViewportSkipReason.REVEAL_SAME_TARGET,
                        ViewportWriteDetail.RevealBand(RevealResolution.TEXT_COLLAPSED_FALLBACK, 1, rect)
                    )
                )
            )
        ).containsExactly(
            "reveal band resolution=TEXT_COLLAPSED_FALLBACK page#=1 bandRect=RectEMU(left=1, top=2, right=3, bottom=4)",
            "reveal geometry fallback bandRect=RectEMU(left=1, top=2, right=3, bottom=4)",
        ).inOrder()
    }

    @Test
    fun `부가 관측이 없는 기록은 로그를 내지 않는다`() {
        assertThat(debugLogLines(wrote(ViewportWriter.GESTURE, null))).isEmpty()
        assertThat(debugLogLines(wrote(ViewportWriter.RECLAMP, null))).isEmpty()
        assertThat(debugLogLines(wrote(ViewportWriter.PAGE_JUMP, null))).isEmpty()
        assertThat(
            debugLogLines(ViewportWriteRecord(ViewportWriter.CARET_FOLLOW, ViewportWriteOutcome.Skipped(ViewportSkipReason.FOLLOW_ARMING)))
        ).isEmpty()
        assertThat(debugLogLines(ViewportWriteRecord(ViewportWriter.DOCUMENT_RESET, ViewportWriteOutcome.LatchCleared))).isEmpty()
    }
}
