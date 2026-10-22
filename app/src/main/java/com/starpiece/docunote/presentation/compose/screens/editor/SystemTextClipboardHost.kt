package com.starpiece.docunote.presentation.compose.screens.editor

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.annotation.VisibleForTesting
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.element.ElementClipMarker
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.fragment.FlowFragment
import com.starpiece.docunote.domain.editor.fragment.FlowFragmentCodec
import com.starpiece.docunote.presentation.logging.AndroidLogger
import com.starpiece.docunote.presentation.util.normalizeClipboardLineBreaks

/**
 * 시스템 클립보드를 쓰는 [TextClipboardHost] 프로덕션 구현 — Editor 화면의 잘라내기 · 복사 · 붙여넣기 · 삭제 ·
 * 붙여넣기 가능 여부.
 *
 * 앱 진입 Activity 가 인스턴스를 만들어 합성 루트에서 [LocalTextClipboardHost] 로 provide 한다. 편집 화면은 이
 * 지역값만 읽는다 — 화면은 Activity 타입도 이 클래스도 알지 않는다(ADR-0074).
 *
 * Copy/Cut 은 [EditorViewModel.selectedFragment] (domain 순수 추출)로 얻은 조각의 평문을 평문 항목 하나로, 조각에 수식이
 * 있으면 그 앱 전용 표현([FlowFragmentCodec] 이 부호화한 문자열)을 같은 클립의 설명 extras 에 함께 [clipboardWriter] 로 시스템
 * 클립보드에 쓴다(ADR-0283 · ADR-0293 — 둘째 항목은 두지 않는다). Cut/Delete 는 [EditorCommand.DeleteSelection] 을 dispatch 해
 * 선택 범위를 삭제한다(editor Spec §4.2.4 — 단일 transaction, reflow 포함). Paste 는 클립보드 개행을 [normalizeClipboardLineBreaks] 로
 * 도메인 개행(`\n` 단일)으로 정규화하고, 같은 클립의 extras 표현이 해독되고 그 조각에 수식이 있으며 조각의 평문이 항목 평문과
 * 같으면 [EditorViewModel.pasteFragment] 로, 아니면 [EditorCommand.InsertText] 로 넣는다 — 다른 앱의 `$…$` 는 해석하지 않는다.
 *
 * element 묶음 복사의 표지([ElementClipMarker])도 이 클래스가 쓴다 — 시스템 클립보드 접근을 한 곳에 둔다. 표지 클립은 빈 평문
 * 항목 하나 + 클립 설명 extras 의 [ELEMENT_CLIP_EXTRA_KEY] 다. 빈 평문이라 텍스트 붙여넣기는 아무것도 넣지 않고, 표지가 최신이면
 * [canPaste] 는 거짓이다(텍스트 붙여넣기 항목을 열지 않는다 — 묶음 붙여넣기는 표지를 먼저 보는 쪽이 맡는다).
 *
 * @param context 클립보드 서비스 조회와 확인 Toast 의 문맥
 * @param fragmentCodec 클립 설명 extras 에 싣는 앱 전용 표현의 부호화 · 해독
 */
internal class SystemTextClipboardHost(
    private val context: Context,
    private val fragmentCodec: FlowFragmentCodec,
) : TextClipboardHost, ElementClipMarker {

    internal companion object {
        private const val TAG = "SystemTextClipboardHost"

        /** 클립 설명 extras 에서 앱 전용 표현(흐름 조각 문자열)을 싣는 키. */
        const val FRAGMENT_EXTRA_KEY = "com.starpiece.docunote.clip.fragment"

        /** 클립 설명 extras 에서 element 묶음 복사 표지(토큰)를 싣는 키. */
        const val ELEMENT_CLIP_EXTRA_KEY = "com.starpiece.docunote.clip.elements"
    }

    /**
     * 클립보드 쓰기 — 평문 [text] 항목 하나, [fragmentExtra] 가 있으면 클립 설명 extras 의 [FRAGMENT_EXTRA_KEY] 에 함께. 성공은
     * 예외 미발생을 뜻한다.
     *
     * `fun interface` + `@VisibleForTesting internal var` 로 두어 테스트가 쓰기 실패 경로(예외 시나리오)를 주입할
     * 수 있는 seam 을 제공한다(ADR-0051).
     *
     * 기본 구현의 예외 갈래(`RuntimeException` → `false`)는 테스트가 이 seam 을 교체해 실패를 주입하므로 기본 구현
     * 본체가 자동 테스트로 실행되지 않는다 — 실기기 관측 항목으로 남는다. 표현이 큰 선택은 시스템 클립보드 서비스로 넘기는
     * 거래 크기 한도로 이 갈래를 탈 수 있다.
     */
    fun interface ClipboardWriter {
        fun write(text: String, fragmentExtra: String?): Boolean
    }

    @VisibleForTesting
    var clipboardWriter: ClipboardWriter = ClipboardWriter { text, fragmentExtra ->
        try {
            val clip = ClipData.newPlainText("Docunote", text)
            if (fragmentExtra != null) {
                clip.description.extras = PersistableBundle().apply { putString(FRAGMENT_EXTRA_KEY, fragmentExtra) }
            }
            clipboardManager().setPrimaryClip(clip)
            true
        } catch (e: RuntimeException) {
            AndroidLogger.warning(TAG, "clipboard write failed (fragment=${fragmentExtra != null})", e)
            false
        }
    }

    /**
     * 선택 조각을 클립보드에 쓴다 — 쓴 평문 길이, 선택이 없거나(빈 평문) 쓰기가 실패하면 null.
     *
     * 수식이 있으면 앱 전용 표현을 함께 싣고, 그 쓰기가 실패하면 평문만으로 한 번 더 쓴다 — 큰 선택이 표현 때문에 복사 · 잘라내기
     * 자체를 잃지 않게 한다(그 복사는 앱 안에서도 평문으로 붙는다).
     */
    private fun writeSelection(editorViewModel: EditorViewModel): Int? {
        val fragment = editorViewModel.selectedFragment() ?: return null
        val text = fragment.plainText()
        if (text.isEmpty()) return null
        val fragmentExtra = if (fragment.containsFormula) fragmentCodec.encode(fragment) else null
        val written = clipboardWriter.write(text, fragmentExtra) || (fragmentExtra != null && clipboardWriter.write(text, null))
        return if (written) text.length else null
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
        val length = writeSelection(editorViewModel) ?: return
        editorViewModel.dispatch(EditorCommand.DeleteSelection)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(context, "잘라내기 완료", Toast.LENGTH_SHORT).show()
        }
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(TAG, "Text cut to clipboard: len=$length")
        }
    }

    /**
     * Copy — [EditorViewModel.selectedFragment] 로 추출한 선택 조각의 평문을 시스템 클립보드에 쓴다.
     *
     * 빈 문자열(선택 없음/collapsed)이면 클립보드를 건드리지 않는다. Android 13(API 33, TIRAMISU) 이상은 시스템이
     * 자체 복사 확인 UI 를 표시하므로 앱 Toast 를 생략해 이중 안내를 피한다.
     */
    override fun copy(editorViewModel: EditorViewModel) {
        val length = writeSelection(editorViewModel) ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(context, "복사 완료", Toast.LENGTH_SHORT).show()
        }
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(TAG, "Text copied to clipboard: len=$length")
        }
    }

    /**
     * Paste — 클립보드 텍스트를 [normalizeClipboardLineBreaks] 로 정규화한 뒤, 같은 클립의 앱 전용 표현이 맞으면([pastableFragment])
     * [EditorViewModel.pasteFragment] 로, 아니면 현재 위치에 [EditorCommand.InsertText] 로 dispatch 한다. 선택이 활성이면 프롤로그가
     * 선택을 대체한다(editor Spec §4.1.4 — 조각 붙여넣기는 진입 시점 선택을 대체한다).
     *
     * 확인 Toast 를 두지 않는다 — 삽입 텍스트의 가시화와 커서 추종이 곧 피드백이다(editor Spec §24.4).
     */
    override fun paste(editorViewModel: EditorViewModel) {
        val clipData = clipboardManager().primaryClip
        if (clipData != null && clipData.itemCount > 0) {
            val text = clipData.getItemAt(0).text?.toString()
            if (!text.isNullOrEmpty()) {
                val normalized = normalizeClipboardLineBreaks(text)
                val fragment = pastableFragment(clipData, normalized)
                if (fragment != null) {
                    editorViewModel.pasteFragment(fragment)
                } else {
                    editorViewModel.dispatch(EditorCommand.InsertText(normalized))
                }
                if (BuildConfig.DEBUG) {
                    AndroidLogger.debug(
                        TAG,
                        "Text pasted from clipboard: rawLen=${text.length} " +
                            "normalizedLen=${normalized.length} lineBreaksNormalized=${normalized != text} " +
                            "fragment=${fragment != null}",
                    )
                }
            }
        }
    }

    /**
     * [clipData] 설명 extras 의 앱 전용 표현을 붙여 넣을 조각으로 — 해독되고, 수식이 있고, 조각의 평문(개행 정규화)이
     * [normalizedText] 와 같을 때만. 아니면 null(평문 붙여넣기).
     *
     * 표현과 평문은 같은 클립 객체에서 읽는다 — 클립보드를 두 번 조회하면 그 사이 바뀐 다른 클립의 표현과 평문을 짝지을 수 있다.
     * 평문 대조는 표현만 남기고 평문을 바꾼 클립이 사용자가 본 평문과 다른 내용을 넣지 않게 한다. 수식 없는 조각은 평문 붙여넣기와
     * 결과가 같아 조각 경로를 타지 않는다.
     */
    private fun pastableFragment(clipData: ClipData, normalizedText: String): FlowFragment? {
        val encoded = clipData.description?.extras?.getString(FRAGMENT_EXTRA_KEY) ?: return null
        val fragment = fragmentCodec.decode(encoded)
        val usable = fragment != null && fragment.containsFormula &&
            normalizeClipboardLineBreaks(fragment.plainText()) == normalizedText
        if (!usable && BuildConfig.DEBUG) {
            AndroidLogger.debug(TAG, "clipboard fragment ignored: decoded=${fragment != null} formula=${fragment?.containsFormula}")
        }
        return fragment.takeIf { usable }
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
     * 여부(editor Spec §24.4 항목 활성 규칙) 결선용 술어다. 앱 전용 표현을 실은 Docunote 클립도 평문 항목 클립이라
     * `text/plain` 으로 활성이다.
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
            description?.extras?.getString(ELEMENT_CLIP_EXTRA_KEY) == null &&
            (description?.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) == true ||
                description?.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML) == true)
    }

    /**
     * element 묶음 복사 표지를 최신 클립으로 쓴다 — 빈 평문 항목 하나 + 클립 설명 extras 의 [ELEMENT_CLIP_EXTRA_KEY] = [token].
     * 쓰기가 실패하면 기록만 남긴다(그 복사는 붙여넣기 대상이 되지 않는다 — 표지가 최신이 아니므로).
     */
    override fun write(token: String) {
        try {
            val clip = ClipData.newPlainText("Docunote", "")
            clip.description.extras = PersistableBundle().apply { putString(ELEMENT_CLIP_EXTRA_KEY, token) }
            clipboardManager().setPrimaryClip(clip)
        } catch (e: RuntimeException) {
            AndroidLogger.warning(TAG, "element clip marker write failed", e)
        }
    }

    /** 최신 클립의 element 묶음 표지 — 클립 설명만 읽는다(내용 read 없음 — 클립보드 접근 알림을 띄우지 않는다). */
    override fun latestToken(): String? =
        clipboardManager().primaryClipDescription?.extras?.getString(ELEMENT_CLIP_EXTRA_KEY)
}
