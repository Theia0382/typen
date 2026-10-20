package com.starpiece.docunote.di

import android.os.Bundle
import androidx.activity.ComponentActivity
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.library.LibraryViewModel
import com.starpiece.docunote.application.library.PendingExport
import com.starpiece.docunote.application.notice.ExportKind
import com.starpiece.docunote.application.notice.UserNotifier
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.document.body.BodyStore
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.domain.library.repository.SaveDocumentOutcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.androidx.viewmodel.ext.android.getViewModel
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.qualifier.named
import org.koin.dsl.module
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import java.io.InputStream
import java.io.OutputStream

/**
 * 실 [viewModelModule] 의 [LibraryViewModel] 정의가 Koin 의 ViewModel 해석 경로에서 만들어지고, 그 저장 상태 인자가
 * 소유자의 저장 상태(SavedStateRegistry)에 묶이는지 본다.
 *
 * 화면은 `koinViewModel()` 로 이 ViewModel 을 얻는다 — 소유자(백 스택 항목)의 생성 인자(CreationExtras)로 Koin 이
 * `SavedStateHandle` 을 만들어 정의의 `get()` 에 넣는다. 이 테스트는 같은 해석 경로를 Activity 소유자로 잰다: 대기 칸을
 * 둔 뒤 소유자의 상태를 저장하고 ViewModel 저장소까지 정리한 다음(프로세스 종료 뒤 복원과 같은 형상), 저장한 상태로 다시
 * 만든 소유자에서 얻은 새 ViewModel 이 그 대기 칸을 꺼낸다. 저장 상태 인자가 소유자와 묶이지 않은 핸들이면 새 ViewModel 의
 * 대기 칸은 비어 있다.
 *
 * Library 포트 · 알림 · 로그 · 앱 수명 스코프는 가장자리 모듈의 대역으로 덮는다(정의 해석만 보고 연산은 돌리지 않는다).
 */
@RunWith(RobolectricTestRunner::class)
class LibraryViewModelWiringTest : BaseTest() {

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    private object EmptyLibraryRepository : LibraryRepository {
        override fun observeAll(): Flow<List<LibraryItem>> = MutableStateFlow(emptyList())
        override suspend fun awaitLoaded() = Unit
        override suspend fun get(itemId: String): LibraryItem? = error("unused")
        override suspend fun createDocument(displayName: String?): LibraryItem = error("unused")
        override suspend fun delete(itemId: String): Boolean = error("unused")
        override suspend fun rename(itemId: String, newName: String): Boolean = error("unused")
        override suspend fun saveDocument(itemId: String, document: Document, bodies: BodyStore): SaveDocumentOutcome =
            error("unused")
        override suspend fun importFromStream(input: InputStream, displayName: String?): LibraryItem = error("unused")
        override suspend fun exportToStream(itemId: String, output: OutputStream): Boolean = error("unused")
        override suspend fun exportToPdfStream(itemId: String, output: OutputStream): Boolean = error("unused")
        override suspend fun ensureThumbnail(itemId: String): String? = error("unused")
    }

    private object SilentLogger : Logger {
        override fun verbose(tag: String, message: String) = Unit
        override fun debug(tag: String, message: String, throwable: Throwable?) = Unit
        override fun info(tag: String, message: String) = Unit
        override fun warning(tag: String, message: String, throwable: Throwable?) = Unit
        override fun error(tag: String, message: String, throwable: Throwable?) = Unit
    }

    @Before
    fun bootKoin() {
        try {
            stopKoin()
        } catch (e: Exception) {
            // 아직 시작되지 않은 경우 무시
        }
        val edgeModule = module {
            single<LibraryRepository> { EmptyLibraryRepository }
            single<UserNotifier> { UserNotifier { } }
            single<Logger> { SilentLogger }
            single<CoroutineScope>(named("applicationScope")) { applicationScope }
        }
        startKoin { modules(viewModelModule, edgeModule) }
    }

    @After
    fun cancelApplicationScope() {
        applicationScope.cancel()
    }

    @Test
    fun `저장 상태로 다시 만든 소유자의 새 ViewModel 이 내보내기 대기 칸을 꺼낸다`() {
        val first = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val original: LibraryViewModel = first.get().getViewModel()
        original.beginExport(ExportKind.PDF, "id-7", "회의록.pdf")
        val savedState = Bundle()
        first.saveInstanceState(savedState).pause().stop().destroy()

        val second = Robolectric.buildActivity(ComponentActivity::class.java).setup(savedState)
        val restored: LibraryViewModel = second.get().getViewModel()

        assertThat(restored).isNotSameInstanceAs(original)
        assertThat(restored.takePendingExport(ExportKind.PDF)).isEqualTo(PendingExport("id-7", "회의록.pdf"))
        second.pause().stop().destroy()
    }

    @Test
    fun `대조 - 저장 상태 없이 만든 소유자의 ViewModel 은 대기 칸이 비어 있다`() {
        val owner = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val viewModel: LibraryViewModel = owner.get().getViewModel()

        assertThat(viewModel.takePendingExport(ExportKind.PDF)).isNull()
        owner.pause().stop().destroy()
    }
}
