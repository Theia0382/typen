package com.starpiece.docunote.presentation.notice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.starpiece.docunote.application.notice.ExportKind
import com.starpiece.docunote.application.notice.UserNotice
import com.starpiece.docunote.application.notice.UserNotifier
import com.starpiece.docunote.presentation.util.exportResultNotice
import com.starpiece.docunote.presentation.util.importFailureMessage

/**
 * [UserNotice] 를 Toast 로 띄우는 [UserNotifier] — 알림 문면의 단일 위치.
 *
 * 애플리케이션 문맥의 텍스트 Toast 라 지금 보이는 화면이 어느 것이든(앱이 배경이어도) 뜬다. 어느 스레드에서 불려도
 * 메인 루퍼로 넘겨 띄운다.
 *
 * @param context 애플리케이션 문맥
 */
class ToastUserNotifier(private val context: Context) : UserNotifier {

    private val mainHandler = Handler(Looper.getMainLooper())

    override fun notify(notice: UserNotice) {
        val (text, long) = toastOf(notice)
        mainHandler.post {
            Toast.makeText(context, text, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
        }
    }

    private companion object {
        const val IMPORT_COMPLETED_PREFIX = "Import 완료: "
        const val DNOTE_EXPORT_COMPLETED = "내보내기 완료"
        const val PDF_EXPORT_COMPLETED = "PDF 내보내기 완료"
        const val DNOTE_EXPORT_FAILED = "내보내기 실패"
        const val PDF_EXPORT_FAILED = "PDF 내보내기 실패"
        const val TARGET_MAY_REMAIN_SUFFIX = " — 불완전한 파일이 남았을 수 있습니다"
        const val CREATE_FAILED = "문서 생성 실패"
        const val RENAME_FAILED = "이름 변경 실패"
        const val DELETE_FAILED = "삭제 실패"
        const val COPY_FAILED = "복사하지 못했습니다"

        /** 알림 → (문면, 긴 Toast 여부). */
        fun toastOf(notice: UserNotice): Pair<String, Boolean> = when (notice) {
            is UserNotice.ImportCompleted -> (IMPORT_COMPLETED_PREFIX + notice.displayName) to false
            is UserNotice.ImportFailed -> importFailureMessage(notice.cause) to false
            is UserNotice.ExportCompleted -> {
                val completed = when (notice.kind) {
                    ExportKind.DNOTE -> DNOTE_EXPORT_COMPLETED
                    ExportKind.PDF -> PDF_EXPORT_COMPLETED
                }
                // 제안 이름이 없으면 실제 이름과 견줄 기준이 없다 — 완료 문면
                val result = notice.suggestedName
                    ?.let { exportResultNotice(completed, it, notice.actualName) }
                    ?: exportResultNotice(completed, "", null)
                result.message to result.isCollision
            }
            is UserNotice.ExportFailed -> {
                val failed = when (notice.kind) {
                    ExportKind.DNOTE -> DNOTE_EXPORT_FAILED
                    ExportKind.PDF -> PDF_EXPORT_FAILED
                }
                if (notice.targetMayRemain) (failed + TARGET_MAY_REMAIN_SUFFIX) to true else failed to false
            }
            UserNotice.CreateFailed -> CREATE_FAILED to false
            UserNotice.RenameFailed -> RENAME_FAILED to false
            UserNotice.DeleteFailed -> DELETE_FAILED to false
            UserNotice.CopyFailed -> COPY_FAILED to false
        }
    }
}
