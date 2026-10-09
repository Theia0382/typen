package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.foundation.focusGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import com.starpiece.docunote.presentation.compose.editor.shouldReclaimImeFocus
import com.starpiece.docunote.presentation.compose.util.EditableFocusClaimState

/**
 * 편집 창 focus 진입 홀더 — IME 기본 focus 소유자(편집 화면의 invisible BasicTextField)의
 * [FocusRequester] 와 편집형 양보(claim) 카운터를 한 객체로 묶는다.
 *
 * 편집 진입 호스트가 [rememberEditorFocusEntry] 로 만들어 두 곳에 같은 인스턴스를 넘긴다 —
 * 편집 화면(`EditorScreen`)은 IME 기본 소유자 결선 · 재획득 · 양보 집계에 쓰고, 호스트는 앱 바와
 * 편집 화면을 함께 감싸는 바깥 Scaffold 에 [editorFocusEntryRedirect] 를 건다. 앱 바는 편집
 * 화면 밖(호스트의 topBar)에 있으므로 진입 리다이렉트를 걸 자리가 호스트이고, 그 판정에 필요한
 * 두 상태를 편집 화면 안에만 두면 호스트가 읽을 수 없어 홀더로 올린다.
 *
 * 멤버는 모듈 안에서만 쓴다 — 양보 카운터 형식이 모듈 내부 형식이라 공개 화면 함수의 매개변수로
 * 그대로 노출할 수 없어, 홀더만 공개하고 내용은 내부로 둔다.
 */
class EditorFocusEntry internal constructor() {
    /** IME 기본 focus 소유자에게 붙는 요청자 — 편집 화면의 IME 통로 필드가 `focusRequester` 로 단다. */
    internal val imeFocusRequester: FocusRequester = FocusRequester()

    /** 편집형 양보 카운터 — 재획득 · 키 pass-through · 진입 판정이 같은 값을 읽는다. */
    internal val claimState: EditableFocusClaimState = EditableFocusClaimState()
}

/** [EditorFocusEntry] 를 composition 에 hoist 한다. */
@Composable
internal fun rememberEditorFocusEntry(): EditorFocusEntry = remember { EditorFocusEntry() }

/**
 * Compose focus 가 빈 상태에서 편집 창 focus 그룹으로 들어오는 첫 진입의 배정처를 정한다.
 *
 * 판정식은 재획득과 같다([shouldReclaimImeFocus] — 진입은 정의상 focus 가 비어 있을 때 일어나므로
 * `imeHasFocus = false`). 양보가 0 이면 IME 기본 focus 소유자로 보내고, 양보가 있으면 진입을
 * 취소([FocusRequester.Cancel])한다 — 편집형 필드가 양보를 요청하는 동안에는 기본 소유자가
 * focus 를 되찾지 않는다는 재획득 규약을 진입에도 적용한다. 취소 대신 기본 탐색
 * ([FocusRequester.Default])으로 두면 화면 좌상단의 앱 바 버튼 같은 clickable 이 focus 를 받아,
 * 같은 키의 KeyUp 이 그 버튼을 누를 수 있다.
 *
 * @param editableFocusClaims 편집형 필드의 양보 claim 카운터.
 * @param imeFocusRequester IME 기본 focus 소유자에게 붙은 요청자.
 * @return 진입을 보낼 요청자 — [imeFocusRequester] 또는 [FocusRequester.Cancel].
 */
@OptIn(ExperimentalComposeUiApi::class)
internal fun editorFocusEntryTarget(editableFocusClaims: Int, imeFocusRequester: FocusRequester): FocusRequester =
    if (shouldReclaimImeFocus(imeHasFocus = false, editableFocusClaims = editableFocusClaims)) {
        imeFocusRequester
    } else {
        FocusRequester.Cancel
    }

/**
 * 편집 창 focus 진입 리다이렉트 — 이 Modifier 를 단 노드를 focus 그룹으로 만들고, Compose focus 가
 * 빈 상태에서 그룹으로 들어오는 진입을 [editorFocusEntryTarget] 의 배정처로 보낸다.
 *
 * 하드웨어 키가 창을 터치 모드에서 끌어낸 뒤 편집형 필드가 `clearFocus()` 로 focus 를 비우면,
 * Android 가 루트에 새 focus 를 요청하고 Compose 의 초기 focus 탐색이 화면 좌상단의 clickable
 * (앱 바 뒤로가기 등)을 고른다. 재획득 effect 는 다음 프레임에야 돌아 그 사이에 도착한 같은 키의
 * KeyUp 이 그 버튼을 누를 수 있다. 이 리다이렉트는 배정이 일어나는 바로 그 순간에 배정처를 IME
 * 기본 소유자로 고정해 그 구간을 없앤다(재획득의 동기 형태). 그룹 안 이동(이미 그룹 안 노드가
 * focus 인 상태)에는 평가되지 않는다. focus 가 빈 상태에서 그룹 안 노드를 직접 요청하는 것도
 * 진입이다 — IME 기본 소유자 요청(첫 점유 · 재획득 · 세션 활성 전이)은 그대로 성립하고, 그 구간
 * (재획득 전 한 프레임)에 다른 필드를 tap 한 요청은 IME 기본 소유자로 돌려진다.
 *
 * **요청자 부착 전제** — 진입이 [EditorFocusEntry.imeFocusRequester] 를 돌려줄 때 그 요청자는
 * 그룹 안 노드에 붙어 있어야 한다(붙지 않은 요청자로 진입하면 focus 체계가 예외를 던진다). 그래서
 * 이 Modifier 는 IME 통로 필드와 함께 생기고 사라지는 노드(로드에 성공한 편집 콘텐츠의 바깥
 * Scaffold)에만 단다 — 로드 중 화면까지 그룹을 넓히거나 IME 통로 필드를 조건부로 합성하는
 * 변경은 이 전제를 깬다.
 *
 * @param entry 같은 편집 콘텐츠의 편집 화면에 넘긴 것과 같은 홀더.
 */
@OptIn(ExperimentalComposeUiApi::class)
internal fun Modifier.editorFocusEntryRedirect(entry: EditorFocusEntry): Modifier =
    this
        .focusProperties {
            enter = { editorFocusEntryTarget(entry.claimState.claims, entry.imeFocusRequester) }
        }
        .focusGroup()
