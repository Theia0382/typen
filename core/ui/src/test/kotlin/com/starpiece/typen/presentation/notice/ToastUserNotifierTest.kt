package com.starpiece.typen.presentation.notice

import android.content.Context
import android.os.Looper
import android.widget.Toast
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.application.notice.ExportKind
import com.starpiece.typen.application.notice.UserNotice
import com.starpiece.typen.core.document.exception.InvalidTypenFormatException
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowToast

/**
 * [ToastUserNotifier] 의 알림 → Toast 문면 · 길이 사상.
 *
 * 문면 리터럴은 사용자에게 보이는 확정 문면이다(실패한 내보내기 대상이 남았을 수 있을 때의 "불완전한 파일이 남았을 수
 * 있습니다" 덧붙임 포함 — ADR-0244). 메인 루퍼에 넘긴
 * 표시를 루퍼를 비워 실행한 뒤 마지막 Toast 를 읽는다.
 */
@RunWith(RobolectricTestRunner::class)
class ToastUserNotifierTest : BaseTest() {

    private val notifier = ToastUserNotifier(ApplicationProvider.getApplicationContext<Context>())

    private fun shown(notice: UserNotice): Pair<String, Int> {
        notifier.notify(notice)
        shadowOf(Looper.getMainLooper()).idle()
        return ShadowToast.getTextOfLatestToast() to ShadowToast.getLatestToast().duration
    }

    @Test
    fun `가져오기 완료는 표시명을 붙인 짧은 Toast`() {
        assertThat(shown(UserNotice.ImportCompleted("보고서"))).isEqualTo("Import 완료: 보고서" to Toast.LENGTH_SHORT)
    }

    @Test
    fun `가져오기 실패는 분류 문면`() {
        assertThat(shown(UserNotice.ImportFailed(InvalidTypenFormatException(InvalidTypenFormatException.Reason.NOT_A_ZIP))))
            .isEqualTo("Import 실패: 이 형식은 가져올 수 없습니다 (.typen 파일이 아님)" to Toast.LENGTH_SHORT)
    }

    @Test
    fun `내보내기 완료 - 이름 충돌로 번호가 붙었으면 긴 Toast 로 실제 이름을 알린다`() {
        val notice = UserNotice.ExportCompleted(ExportKind.TYPEN, "보고서.typen", "보고서 (1).typen")
        assertThat(shown(notice)).isEqualTo("같은 이름의 파일이 있어 '보고서 (1).typen'(으)로 저장했습니다" to Toast.LENGTH_LONG)
    }

    @Test
    fun `내보내기 완료 - 제안 이름이 없으면 완료 문면`() {
        assertThat(shown(UserNotice.ExportCompleted(ExportKind.PDF, null, "x (1).pdf")))
            .isEqualTo("PDF 내보내기 완료" to Toast.LENGTH_SHORT)
    }

    @Test
    fun `내보내기 실패 - 대상이 남지 않았으면 짧은 실패 문면`() {
        assertThat(shown(UserNotice.ExportFailed(ExportKind.TYPEN, targetMayRemain = false)))
            .isEqualTo("내보내기 실패" to Toast.LENGTH_SHORT)
    }

    @Test
    fun `내보내기 실패 - 대상이 남았을 수 있으면 안내를 덧붙인 긴 Toast`() {
        assertThat(shown(UserNotice.ExportFailed(ExportKind.PDF, targetMayRemain = true)))
            .isEqualTo("PDF 내보내기 실패 — 불완전한 파일이 남았을 수 있습니다" to Toast.LENGTH_LONG)
    }

    @Test
    fun `생성 · 이름 변경 · 삭제 실패 문면`() {
        assertThat(shown(UserNotice.CreateFailed)).isEqualTo("문서 생성 실패" to Toast.LENGTH_SHORT)
        assertThat(shown(UserNotice.RenameFailed)).isEqualTo("이름 변경 실패" to Toast.LENGTH_SHORT)
        assertThat(shown(UserNotice.DeleteFailed)).isEqualTo("삭제 실패" to Toast.LENGTH_SHORT)
    }

    @Test
    fun `element 복사 실패 문면`() {
        assertThat(shown(UserNotice.CopyFailed)).isEqualTo("복사하지 못했습니다" to Toast.LENGTH_SHORT)
    }
}
