package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusRequester
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * 편집 창 focus 진입의 배정처 판정([editorFocusEntryTarget]) 표를 고정한다
 * (editor Spec §18.1 · §18.5). 판정식은 재획득과 같은 프로덕션 함수를 그대로 부른다 — 테스트가
 * 판정식을 따로 베껴 쓰지 않는다. 양보가 없으면 IME 기본 focus 소유자, 양보가 있으면 진입 취소다.
 */
@OptIn(ExperimentalComposeUiApi::class)
class EditorFocusEntryTargetTest {

    private val imeFocusRequester = FocusRequester()

    @Test
    fun `양보가 없으면 빈 focus 진입은 IME 기본 소유자로 간다`() {
        assertWithMessage("양보 0 의 진입이 IME 기본 소유자 요청자가 아니다")
            .that(editorFocusEntryTarget(editableFocusClaims = 0, imeFocusRequester = imeFocusRequester))
            .isSameInstanceAs(imeFocusRequester)
    }

    @Test
    fun `양보가 있으면 빈 focus 진입을 취소한다`() {
        assertWithMessage("양보 1 의 진입이 취소가 아니다")
            .that(editorFocusEntryTarget(editableFocusClaims = 1, imeFocusRequester = imeFocusRequester))
            .isSameInstanceAs(FocusRequester.Cancel)
        assertWithMessage("양보 2 의 진입이 취소가 아니다")
            .that(editorFocusEntryTarget(editableFocusClaims = 2, imeFocusRequester = imeFocusRequester))
            .isSameInstanceAs(FocusRequester.Cancel)
    }
}
