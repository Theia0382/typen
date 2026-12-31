package com.starpiece.typen.di

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.core.document.body.BodyStore
import com.starpiece.typen.core.document.body.MediaBody
import com.starpiece.typen.core.document.body.MemoryBodyStore
import com.starpiece.typen.core.document.formula.FormulaTypesetter
import com.starpiece.typen.core.document.formula.UnavailableFormulaTypesetter
import com.starpiece.typen.core.document.image.MediaBytes
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.PageSettings
import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.document.model.ParagraphFormat
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.RunId
import com.starpiece.typen.core.document.model.TextFlow
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.core.rendering.image.cache.ImageBitmapCache
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.library.model.LibraryItem
import com.starpiece.typen.domain.library.repository.LibraryRepository
import com.starpiece.typen.domain.library.repository.SaveDocumentOutcome
import com.starpiece.typen.presentation.compose.screens.editor.EDITOR_SCOPE_QUALIFIER
import com.starpiece.typen.presentation.compose.screens.editor.EditorDependencies
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.parameter.parametersOf
import org.koin.core.scope.Scope
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import com.starpiece.typen.core.document.body.BodyKeyInterner

/**
 * 편집 ViewModel 정의(DI)가 편집 비트맵 캐시에 세션을 결선한다 — ViewModel 을 만들 때 그 ViewModel 의 원본 조회로 세션을
 * 시작하고, ViewModel 이 해제될 때 같은 원본 조회로 그 세션을 끝낸다.
 *
 * 실 Koin 모듈로 편집 ViewModel 두 개(앞 a · 다음 b)를 만들어 각자의 `ViewModelStore` 에 두고, 저장소 정리로 해제 콜백을
 * 실제로 돌린다. 캐시(앱 수명 single)에는 보존 항목 하나(4000 × 3000 원본 → 12,582,912 B)를 넣어 둔다.
 * - 다음 세션 b 가 시작한 뒤 a 가 해제되면 지금 세션이 아니라 보존 항목이 남는다.
 * - 이어 b 가 해제되면 지금 세션의 해제라 모두 놓는다.
 * 시작 · 해제 인자가 ViewModel 의 원본 조회가 아니거나 시작이 없으면 둘 가운데 한 단언이 깨진다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorBitmapCacheSessionWiringTest : BaseTest() {

    private val scopes = mutableListOf<Scope>()

    private val fakeItem = LibraryItem(
        id = ITEM_ID,
        displayName = "bitmap-cache-session",
        sourceUri = "/dev/null/bitmap-cache-session.typen",
        createdAt = 0L,
        modifiedAt = 0L,
    )

    private class FakeLibraryRepository(private val item: LibraryItem) : LibraryRepository {
        override fun observeAll(): Flow<List<LibraryItem>> = flowOf(listOf(item))
        override suspend fun awaitLoaded() = Unit
        override suspend fun get(itemId: String): LibraryItem? = item
        override suspend fun createDocument(displayName: String?): LibraryItem = item
        override suspend fun delete(itemId: String): Boolean = true
        override suspend fun rename(itemId: String, newName: String): Boolean = true
        override suspend fun saveDocument(itemId: String, document: Document, bodies: BodyStore) = SaveDocumentOutcome.SAVED
        override suspend fun importFromStream(input: InputStream, displayName: String?): LibraryItem = item
        override suspend fun exportToStream(itemId: String, output: OutputStream): Boolean = true
        override suspend fun exportToPdfStream(itemId: String, output: OutputStream): Boolean = true
        override suspend fun ensureThumbnail(itemId: String): String? = null
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            stopKoin()
        } catch (e: Exception) {
            // 아직 시작되지 않은 경우 무시
        }
        val edgeModule = module {
            single<LibraryRepository> { FakeLibraryRepository(fakeItem) }
            single<FormulaTypesetter> { UnavailableFormulaTypesetter() }
        }
        startKoin {
            androidContext(ApplicationProvider.getApplicationContext<Context>())
            modules(dataModule, domainModule, presentationModule, viewModelModule, edgeModule)
        }
    }

    @After
    fun tearDown() {
        scopes.forEach { it.close() }
        Dispatchers.resetMain()
    }

    @Test
    fun `편집 ViewModel 정의는 생성 때 그 원본 조회로 세션을 시작하고 해제 때 같은 원본 조회로 끝낸다`() {
        val koin = GlobalContext.get()
        val cache: ImageBitmapCache = koin.get()
        val shown = BodyKeyInterner.create().media("media/img-session-wiring.png")
        cache.retain(setOf(shown))
        cache.get(shown, MediaBody(MediaBytes(png(4000, 3000))))
        assertWithMessage("전제 - 보존 항목").that(cache.getCacheStatistics()["retainedSize"]).isEqualTo(12_582_912)

        val previousStore = ViewModelStore()
        val nextStore = ViewModelStore()
        hold(previousStore, editorViewModel("previous"))
        hold(nextStore, editorViewModel("next"))

        previousStore.clear()

        assertWithMessage("다음 세션이 시작한 뒤 앞 세션의 해제는 보존 항목을 둔다")
            .that(cache.getCacheStatistics()["retainedSize"]).isEqualTo(12_582_912)

        nextStore.clear()

        assertWithMessage("지금 세션의 해제는 모두 놓는다")
            .that(cache.getCacheStatistics()["retainedSize"]).isEqualTo(0)
    }

    /** 실 Koin 정의로 편집 ViewModel 을 만든다 — 생성이 정의의 `begin` 을 부른다. */
    private fun editorViewModel(name: String): EditorViewModel {
        val koin = GlobalContext.get()
        val scope = koin.getOrCreateScope("editor-session-wiring-$name", EDITOR_SCOPE_QUALIFIER).also { scopes += it }
        val deps: EditorDependencies = scope.get { parametersOf(document()) }
        return koin.get { parametersOf(deps, ITEM_ID, MemoryBodyStore()) }
    }

    /** [viewModel] 을 [store] 에 둔다 — 저장소 정리(`ViewModelStore.clear`)가 그 해제 콜백을 돌린다. */
    private fun hold(store: ViewModelStore, viewModel: EditorViewModel) {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = viewModel as T
        }
        ViewModelProvider(store, factory)[EditorViewModel::class.java]
    }

    private fun document(): Document {
        val run = Run(id = RunId.generate(), text = "", format = TextFormat())
        val paragraph = Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = listOf(run))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph)),
        )
        return Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
    }

    private fun png(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.RED)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        bitmap.recycle()
        return out.toByteArray()
    }

    private companion object {
        const val ITEM_ID = "bitmap-cache-session-item"
    }
}
