package com.starpiece.typen.architecture

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** 디버그 소스의 판정([PreviewOnlySource])을 손으로 만든 파일로 본다. 지금 제품 모듈에는 디버그 소스가 없다. */
class PreviewOnlySourceTest {

    private val check = PreviewOnlySource()

    private val preview = Reference("androidx.compose.ui.tooling.preview.Preview", null, ReferenceSource.CLASS_FILE, exact = true)

    private fun file(declarations: List<Declaration>, references: Set<Reference> = setOf(preview), hasClasses: Boolean = true) =
        CodeFile("toolbar/ToolbarPreviews.kt", declarations, references, hasClasses, declaresCode = true)

    @Test
    fun `private 미리보기만 담은 파일은 결함이 없다`() {
        val previews = listOf(Declaration("toolbar.ToolbarPreview", DeclarationKind.COMPOSABLE, isPrivate = true))
        assertThat(check.problems(file(previews))).isEmpty()
    }

    @Test
    fun `미리보기를 쓰지 않거나 클래스가 없으면 결함이다`() {
        val previews = listOf(Declaration("toolbar.ToolbarPreview", DeclarationKind.COMPOSABLE, isPrivate = true))
        assertThat(check.problems(file(previews, references = emptySet(), hasClasses = false))).containsExactly(
            "클래스가 없다: toolbar/ToolbarPreviews.kt",
            "미리보기를 쓰지 않는다: toolbar/ToolbarPreviews.kt",
        )
    }

    @Test
    fun `private Composable 이 아닌 선언은 결함이다`() {
        val declarations = listOf(
            Declaration("toolbar.ToolbarPreview", DeclarationKind.COMPOSABLE, isPrivate = true),
            Declaration("toolbar.SharedPart", DeclarationKind.COMPOSABLE, isPrivate = false),
            Declaration("toolbar.Fake", DeclarationKind.CLASS, isPrivate = true),
            Declaration("toolbar.helper", DeclarationKind.FUNCTION, isPrivate = true),
        )
        assertThat(check.problems(file(declarations))).containsExactly(
            "미리보기가 아닌 선언: toolbar/ToolbarPreviews.kt — toolbar.SharedPart",
            "미리보기가 아닌 선언: toolbar/ToolbarPreviews.kt — toolbar.Fake",
            "미리보기가 아닌 선언: toolbar/ToolbarPreviews.kt — toolbar.helper",
        )
    }
}
