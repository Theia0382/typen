package com.starpiece.typen.core.formula

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.core.document.testing.ComposeStabilityCheck
import com.starpiece.typen.core.formula.rendering.FormulaRendererImpl
import org.junit.Test

/** Compose 안정성 목록이 이 모듈의 불변 값 클래스와 정확히 같은지 본다 — 이유와 규칙은 [ComposeStabilityCheck] 에 있다. */
class ComposeStabilityListTest {

    private val check = ComposeStabilityCheck("com.starpiece.typen.core.formula")

    @Test
    fun `목록이 불변 값 클래스와 같다`() {
        assertWithMessage("config/compose-stability.conf 와 규칙이 고른 클래스가 다르다")
            .that(check.listed).containsExactlyElementsIn(check.immutableValueClasses.map { it.canonicalName })
    }

    @Test
    fun `엔진과 렌더러는 불변 값이 아니다`() {
        assertThat(check.immutableValueClasses).containsNoneOf(TypstFormulaTypesetter::class.java, FormulaRendererImpl::class.java)
    }
}
