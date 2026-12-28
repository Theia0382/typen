package com.starpiece.typen.architecture

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** 예외 목록이 두 방향 — 목록에 없는 위반, 목록에만 남은 줄 — 을 모두 잡고 꼴을 지키게 하는지 본다. */
class ExceptionListTest {

    private val actual = setOf(Violation("a/A.kt", "b.B"), Violation("a/A.kt", "c.C"))

    @Test
    fun `목록과 위반이 같으면 더할 줄도 지울 줄도 없다`() {
        val list = ExceptionList(listOf("a/A.kt -> b.B", "a/A.kt -> c.C"))
        assertThat(list.missing(actual)).isEmpty()
        assertThat(list.stale(actual)).isEmpty()
        assertThat(list.formatProblems()).isEmpty()
    }

    @Test
    fun `목록에 없는 위반은 더할 줄로 나온다`() {
        val list = ExceptionList(listOf("a/A.kt -> b.B"))
        assertThat(list.missing(actual)).containsExactly("a/A.kt -> c.C")
        assertThat(list.stale(actual)).isEmpty()
    }

    @Test
    fun `고친 위반의 줄은 지울 줄로 나온다`() {
        val list = ExceptionList(listOf("a/A.kt -> b.B", "a/A.kt -> c.C", "z/Z.kt -> y.Y"))
        assertThat(list.missing(actual)).isEmpty()
        assertThat(list.stale(actual)).containsExactly("z/Z.kt -> y.Y")
    }

    @Test
    fun `빈 목록은 위반을 모두 더할 줄로 낸다`() {
        assertThat(ExceptionList(emptyList()).missing(actual)).containsExactly("a/A.kt -> b.B", "a/A.kt -> c.C")
    }

    @Test
    fun `꼴이 다르거나 정렬되지 않았거나 겹친 줄은 꼴의 결함이다`() {
        assertThat(ExceptionList(listOf("a/A.kt b.B")).formatProblems()).containsExactly("꼴이 다르다: a/A.kt b.B")
        assertThat(ExceptionList(listOf("a/A.kt -> c.C", "a/A.kt -> b.B")).formatProblems())
            .containsExactly("정렬되지 않았거나 겹친다: a/A.kt -> c.C / a/A.kt -> b.B")
        assertThat(ExceptionList(listOf("a/A.kt -> b.B", "a/A.kt -> b.B")).formatProblems())
            .containsExactly("정렬되지 않았거나 겹친다: a/A.kt -> b.B / a/A.kt -> b.B")
        assertThat(ExceptionList(listOf("a/A.kt -> b.B", "")).formatProblems()).isEmpty()
    }
}
