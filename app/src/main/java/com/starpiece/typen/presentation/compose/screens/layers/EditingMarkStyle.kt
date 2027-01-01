package com.starpiece.typen.presentation.compose.screens.layers

import androidx.compose.ui.graphics.Color
import com.starpiece.typen.document.Px

/**
 * 편집 표지 — caret([CursorLayer])과 조합 구간 밑줄([ComposingUnderlineLayer]) — 의 공유 색 · 두께.
 *
 * 조합 구간 밑줄은 caret 과 같은 색 · 같은 두께로 긋는다(글자 서식과 무관하게 일정 — editor Spec §32,
 * ADR-0193). 두 레이어가 이 한 정의를 참조하므로 caret 의 색 · 두께가 바뀌면 밑줄도 함께 바뀐다.
 *
 * 두께는 content px 다 — 두 레이어는 EditorCanvas 의 확대 · 이동 `graphicsLayer` 안에 있으므로
 * 확대하면 글자와 함께 굵어진다. 선택 하이라이트 색(`TextSelectionColors`)은 채움이라 대상이 아니다.
 */
internal object EditingMarkStyle {

    /** 편집 표지의 색. */
    val COLOR: Color = Color.Black

    /** 편집 표지의 선 두께(content px). */
    val STROKE_WIDTH_PX: Px = Px(2f)
}
