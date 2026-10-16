package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.application.library.PageFlowAxisController
import com.starpiece.docunote.application.preferences.DefaultPageFlowAxisController
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.library.fixtures.InMemoryPageFlowAxisStore
import com.starpiece.docunote.domain.preferences.DefaultPageFlowAxisRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.io.IOException

/** [resolveEntryPageFlowAxis] — 편집 진입의 유효 축 = 문서별 값 ?: 앱 기본값(읽기 실패는 상하). */
class ResolveEntryPageFlowAxisTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    private object SilentLogger : Logger {
        override fun verbose(tag: String, message: String) {}
        override fun debug(tag: String, message: String, throwable: Throwable?) {}
        override fun info(tag: String, message: String) {}
        override fun warning(tag: String, message: String, throwable: Throwable?) {}
        override fun error(tag: String, message: String, throwable: Throwable?) {}
    }

    private class FixedDefault(override val defaultAxis: Flow<PageFlowAxis>) : DefaultPageFlowAxisRepository {
        override suspend fun set(axis: PageFlowAxis) = Unit
    }

    private fun resolve(documentValue: PageFlowAxis?, default: Flow<PageFlowAxis>): PageFlowAxis = runBlocking {
        val store = InMemoryPageFlowAxisStore()
        if (documentValue != null) store.write("item", documentValue)
        resolveEntryPageFlowAxis(
            itemId = "item",
            pageFlowAxisController = PageFlowAxisController(store, scope, SilentLogger),
            defaultPageFlowAxisController = DefaultPageFlowAxisController(FixedDefault(default), scope, SilentLogger),
        )
    }

    @Test
    fun documentValueWins() {
        assertThat(resolve(PageFlowAxis.VERTICAL, flowOf(PageFlowAxis.HORIZONTAL))).isEqualTo(PageFlowAxis.VERTICAL)
    }

    @Test
    fun noDocumentValue_usesDefault() {
        assertThat(resolve(null, flowOf(PageFlowAxis.HORIZONTAL))).isEqualTo(PageFlowAxis.HORIZONTAL)
    }

    @Test
    fun noDocumentValueAndDefaultReadFails_isVertical() {
        assertThat(resolve(null, flow { throw IOException("읽기 실패") })).isEqualTo(PageFlowAxis.VERTICAL)
    }
}
