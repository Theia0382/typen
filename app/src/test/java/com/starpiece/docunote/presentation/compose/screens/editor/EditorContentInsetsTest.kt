package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * 편집 화면 콘텐츠 인셋([editorContentInsets])과 하단 고정 해제 판정([shouldReleaseFrozenContentInset]) — 수식 편집 패널이 열린
 * 동안 편집 화면 크기를 연 순간 그대로 고정한다(ADR-0292).
 *
 * 기대값은 손으로 정한 리터럴이다. 기본 인셋은 좌 10 · 위 40 · 우 20 · 아래 30, IME 는 아래 400(px, density 1).
 */
class EditorContentInsetsTest {

    private val density = Density(1f)
    private val base = WindowInsets(left = 10, top = 40, right = 20, bottom = 30)
    private val ime = WindowInsets(bottom = 400)
    private val imeHidden = WindowInsets(bottom = 0)

    @Test
    fun `고정하지 않으면 기본 인셋과 IME 의 합집합이다`() {
        assertThat(editorContentInsets(base, ime, frozenBottomPx = null).getBottom(density)).isEqualTo(400)
    }

    @Test
    fun `열 때 키보드가 없었으면 고정 하단 30 이라 키보드가 떠도 편집 화면이 줄지 않는다`() {
        assertThat(editorContentInsets(base, ime, frozenBottomPx = 30).getBottom(density)).isEqualTo(30)
    }

    /** 키보드가 떠 있는 채 열면 고정 하단이 400 — 패널 창으로 넘겨받는 순간 IME 가 잠깐 0 이 되어도 편집 화면이 펴지지 않는다. */
    @Test
    fun `열 때 키보드가 있었으면 고정 하단 400 이라 IME 가 잠깐 사라져도 편집 화면이 펴지지 않는다`() {
        assertThat(editorContentInsets(base, imeHidden, frozenBottomPx = 400).getBottom(density)).isEqualTo(400)
    }

    @Test
    fun `고정해도 위 · 좌 · 우 인셋은 기본 인셋 그대로다`() {
        val insets = editorContentInsets(base, ime, frozenBottomPx = 30)

        assertThat(insets.getLeft(density, LayoutDirection.Ltr)).isEqualTo(10)
        assertThat(insets.getTop(density)).isEqualTo(40)
        assertThat(insets.getRight(density, LayoutDirection.Ltr)).isEqualTo(20)
    }

    @Test
    fun `하단 고정은 패널이 닫히고 IME 가 고정값 이하로 내려와야 풀린다`() {
        assertThat(shouldReleaseFrozenContentInset(formulaPanelOpen = true, frozenBottomPx = 30, liveImeBottomPx = 0)).isFalse()
        assertThat(shouldReleaseFrozenContentInset(formulaPanelOpen = false, frozenBottomPx = 30, liveImeBottomPx = 400)).isFalse()
        assertThat(shouldReleaseFrozenContentInset(formulaPanelOpen = false, frozenBottomPx = 30, liveImeBottomPx = 0)).isTrue()
        assertThat(shouldReleaseFrozenContentInset(formulaPanelOpen = false, frozenBottomPx = 400, liveImeBottomPx = 400)).isTrue()
    }
}
