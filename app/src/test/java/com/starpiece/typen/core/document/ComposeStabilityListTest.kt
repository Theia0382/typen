package com.starpiece.typen.core.document

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.Page
import com.starpiece.typen.core.document.model.PageSettings
import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.document.testing.ComposeStabilityCheck
import org.junit.Test

/** Compose 안정성 목록이 이 모듈의 불변 값 클래스와 정확히 같은지 본다 — 이유와 규칙은 [ComposeStabilityCheck] 에 있다. */
class ComposeStabilityListTest {

    private val check = ComposeStabilityCheck("com.starpiece.typen.core.document")

    @Test
    fun `목록이 불변 값 클래스와 같다`() {
        assertWithMessage("config/compose-stability.conf 와 규칙이 고른 클래스가 다르다")
            .that(check.listed).containsExactlyElementsIn(check.immutableValueClasses.map { it.canonicalName })
    }

    @Test
    fun `규칙이 불변 값과 그렇지 않은 것을 가른다`() {
        assertThat(check.immutableValueClasses).contains(PageSettings::class.java)
        assertThat(check.immutableValueClasses).containsNoneOf(Document::class.java, Page::class.java, Paragraph::class.java)
    }
}
