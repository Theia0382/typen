package com.starpiece.docunote.presentation.util

import android.content.Context
import android.widget.Toast

/**
 * 내보내기 결과 Toast — 성공이면 [notice] 문면, 실패([notice] 가 `null`)면 [failureMessage].
 *
 * 이름 충돌 안내([ExportNotice.isCollision])는 실제 파일 이름이 들어가 문면이 길어 긴 Toast 로, 그 밖에는 짧은
 * Toast 로 띄운다. 소비처는 Library 화면의 `.dnote` · PDF 내보내기와 Editor 화면의 PDF 내보내기다.
 */
fun showExportResultToast(context: Context, notice: ExportNotice?, failureMessage: String) {
    Toast.makeText(
        context,
        notice?.message ?: failureMessage,
        if (notice?.isCollision == true) Toast.LENGTH_LONG else Toast.LENGTH_SHORT,
    ).show()
}
