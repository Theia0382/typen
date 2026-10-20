package com.starpiece.docunote.presentation.compose.screens.editor

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.annotation.VisibleForTesting
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.presentation.logging.AndroidLogger
import com.starpiece.docunote.presentation.util.normalizeClipboardLineBreaks

/**
 * 시스템 클립보드를 쓰는 [TextClipboardHost] 프로덕션 구현 — Editor 화면의 잘라내기 · 복사 · 붙여넣기 · 삭제 ·
 * 붙여넣기 가능 여부.
 *
 * 앱 진입 Activity 가 인스턴스를 만들어 합성 루트에서 [LocalTextClipboardHost] 로 provide 한다. 편집 화면은 이
 * 지역값만 읽는다 — 화면은 Activity 타입도 이 클래스도 알지 않는다(ADR-0074).
 *
 * Copy/Cut 은 [EditorViewModel.selectedFragment] (domain 순수 추출)로 얻은 조각의 평문을 [clipboardWriter] 로 시스템
 * 클립보드에 쓴다. Cut/Delete 는 [EditorCommand.DeleteSelection] 을 dispatch 해 선택 범위를 삭제한다
 * (editor Spec §4.2.4 — 단일 transaction, reflow 포함). Paste 는 클립보드 개행을 [normalizeClipboardLineBreaks] 로 도메인
 * 개행(`\n` 단일)으로 정규화한 뒤 [EditorCommand.InsertText] 로 dispatch 한다.
 *
 * @param context 클립보드 서비스 조회와 확인 Toast 의 문맥
 */
internal class SystemTextClipboardHost(private val context: Context) : TextClipboardHost {

    private companion object {
        const val TAG = "SystemTextClipboardHost"
    }

    /**
     * 클립보드 plain text 쓰기 — 성공은 예외 미발생을 뜻한다.
     *
     * `fun interface` + `@VisibleForTesting internal var` 로 두어 테스트가 쓰기 실패 경로(예외 시나리오)를 주입할
     * 수 있는 seam 을 제공한다(ADR-0051).
     *
     * 기본 구현의 예외 갈래(`RuntimeException` → `false`)는 테스트가 이 seam 을 교체해 실패를 주입하므로 기본 구현
     * 본체가 자동 테스트로 실행되지 않는다 — 실기기 관측 항목으로 남는다.
     */
    fun interface PlainTextClipboardWriter {
        fun write(text: String): Boolean
    }

    @VisibleForTesting
    var clipboardWriter: PlainTextClipboardWriter = PlainTextClipboardWriter { text ->
        try {
            clipboardManager().setPrimaryClip(ClipData.newPlainText("Docunote", text))
            true
        } catch (e: RuntimeException) {
            AndroidLogger.warning(TAG, "clipboard write failed", e)
            false
        }
    }

    private fun clipboardManager(): ClipboardManager = context.getSystemService(ClipboardManager::class.java)

    /**
     * Cut — 선택 조각의 평문을 클립보드에 쓴 뒤 [EditorCommand.DeleteSelection] 을 dispatch 한다.
     *
     * 순서(쓰기 → dispatch)가 원자성 근거다 — 쓰기가 실패하면 삭제를 생략해 "클립보드는 비어 있는데 원문이
     * 삭제됨" 을 막는다. 반대로 쓰기는 성공했는데 문서가 바뀌지 않는 경로가 둘 있다 — 해상 불가 selection
     * ([com.starpiece.docunote.domain.editor.ExecutionOutcome.NoOp] 강등)과 흐름 경계만 덮은 선택(실 삭제 구간이
     * 0 개인 [com.starpiece.docunote.domain.editor.ExecutionOutcome.Success]). 둘 다 실사용 노출이 낮고 클립보드
     * 내용은 그대로 유지되므로 수용한다.
     */
    override fun cut(editorViewModel: EditorViewModel) {
        val text = editorViewModel.selectedFragment()?.plainText().orEmpty()
        if (text.isEmpty()) return
        if (!clipboardWriter.write(text)) return
        editorViewModel.dispatch(EditorCommand.DeleteSelection)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(context, "잘라내기 완료", Toast.LENGTH_SHORT).show()
        }
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(TAG, "Text cut to clipboard: len=${text.length}")
        }
    }

    /**
     * Copy — [EditorViewModel.selectedFragment] 로 추출한 선택 조각의 평문을 시스템 클립보드에 쓴다.
     *
     * 빈 문자열(선택 없음/collapsed)이면 클립보드를 건드리지 않는다. Android 13(API 33, TIRAMISU) 이상은 시스템이
     * 자체 복사 확인 UI 를 표시하므로 앱 Toast 를 생략해 이중 안내를 피한다.
     */
    override fun copy(editorViewModel: EditorViewModel) {
        val text = editorViewModel.selectedFragment()?.plainText().orEmpty()
        if (text.isEmpty()) return
        if (!clipboardWriter.write(text)) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(context, "복사 완료", Toast.LENGTH_SHORT).show()
        }
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(TAG, "Text copied to clipboard: len=${text.length}")
        }
    }

    /**
     * Paste — 클립보드 텍스트를 [normalizeClipboardLineBreaks] 로 정규화한 뒤 현재 위치에 [EditorCommand.InsertText]
     * 로 dispatch 한다. 선택이 활성이면 프롤로그가 선택을 대체한다(editor Spec §4.1.4).
     *
     * 확인 Toast 를 두지 않는다 — 삽입 텍스트의 가시화와 커서 추종이 곧 피드백이다(editor Spec §24.4).
     */
    override fun paste(editorViewModel: EditorViewModel) {
        val clipData = clipboardManager().primaryClip
        if (clipData != null && clipData.itemCount > 0) {
            val text = clipData.getItemAt(0).text?.toString()
            if (!text.isNullOrEmpty()) {
                val normalized = normalizeClipboardLineBreaks(text)
                editorViewModel.dispatch(EditorCommand.InsertText(normalized))
                if (BuildConfig.DEBUG) {
                    AndroidLogger.debug(
                        TAG,
                        "Text pasted from clipboard: rawLen=${text.length} " +
                            "normalizedLen=${normalized.length} lineBreaksNormalized=${normalized != text}",
                    )
                }
            }
        }
    }

    /**
     * Delete — [EditorCommand.DeleteSelection] dispatch. Toast 없음 — 하이라이트 소멸이 곧 삭제 완료의 시각
     * 피드백이라 별도 안내가 불필요하다.
     */
    override fun delete(editorViewModel: EditorViewModel) {
        editorViewModel.dispatch(EditorCommand.DeleteSelection)
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(TAG, "Selection deleted via EditorCommand.DeleteSelection")
        }
    }

    /**
     * 클립보드에 `text/plain` 또는 `text/html` MIME 타입 데이터가 있는지 조회한다 — 붙여넣기 항목의 활성
     * 여부(editor Spec §24.4 항목 활성 규칙) 결선용 술어다.
     *
     * 두 MIME 타입을 개별 조회하는 이유: [ClipDescription.hasMimeType] 에 `text` 타입의 전체 서브타입 와일드카드를
     * 넘기면 `text/uri-list` 등 텍스트가 아닌 서브타입까지 매치되어 URI · Intent 클립에서도 활성으로 오판한다.
     * `text/plain` 은 [ClipData.newPlainText] 클립을, `text/html` 은 [ClipData.newHtmlText] 클립(description 이
     * `text/html` 단독을 싣고 `text/plain` 을 포함하지 않는다)을 포착한다.
     *
     * 클립보드 **내용**을 읽지 않고 [ClipboardManager.getPrimaryClipDescription] 의 MIME 타입만 조회한다 —
     * Android 12(API 31)+ 의 클립보드 접근 알림 Toast 는 내용 read 에서만 발화하므로, 이 조회 자체는 그 알림을
     * 유발하지 않는다.
     *
     * 앱 전환 후 복귀 직후에는 이 조회가 창이 실제 focus 를 되찾기 전에 먼저 일어날 수 있어, 그 짧은 창에서는
     * 클립보드 서비스가 갱신 전 값을 돌려줄 수 있다 — 텍스트 메뉴는 이 조회 시점보다 뒤늦게 새로 열리므로
     * 실사용 경로에서는 드러나지 않는다.
     */
    override fun canPaste(): Boolean {
        val clipboardManager = clipboardManager()
        val description = clipboardManager.primaryClipDescription
        return clipboardManager.hasPrimaryClip() &&
            (description?.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) == true ||
                description?.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML) == true)
    }
}
