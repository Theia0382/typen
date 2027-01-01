package com.starpiece.typen.application.viewmodel

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.model.domain.body.MemoryBodyStore
import com.starpiece.typen.document.StrokeBody
import com.starpiece.typen.document.StrokeBodyKey
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.model.domain.testing.ReachabilityProbe
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.DefaultUndoStack
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.Selection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.ref.WeakReference
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.document.BodyKey
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.platform.logging.api.NoOpLogger
import com.starpiece.typen.document.Pt

/**
 * 편집 화면 ViewModel 의 원본 결선 가드 — 원본 조회가 설치된 저장소를 따라가고, 확정한 획마다 원본 키가 따로 생기며,
 * Undo/Redo 이력이 쥔 획의 원본이 남는다.
 *
 * - **위임 조회**: [EditorViewModel.bodies] 는 고정 인스턴스이고, 부를 때마다 지금 설치된 저장소로 위임한다 — 복구 설치로
 *   저장소가 바뀌면 같은 인스턴스가 새 저장소의 원본을 보고, 설치가 무변화(같은 출처 키)면 앞 저장소를 그대로 본다.
 * - **키 정체성**: 같은 점 열의 획 둘을 확정하면 두 element 의 원본 키는 서로 다른 인스턴스이고 각자 자기 원본을 찾는다.
 * - **이력 보유**: 문서에서 빠진 획이라도 Undo · Redo 스냅샷이 그 키를 쥐는 동안은 원본이 남고, 스냅샷이 이력에서 빠지면
 *   (저장소가 그 키의 항목을 정리한 뒤) 풀린다.
 *
 * 회수 관측은 [ReachabilityProbe] 로 한다. 저장소는 풀린 키의 항목을 다음 접근에서 정리하므로, 원본은 키가 풀린 뒤
 * 저장소를 한 번 읽고 관측한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class EditorViewModelBodyGuardTest : BaseTest() {

    private val undoStack = DefaultUndoStack(bufferWindowMs = 0L)
    private lateinit var store: MemoryBodyStore
    private lateinit var editorViewModel: EditorViewModel
    private lateinit var handwritingViewModel: HandwritingViewModel

    @Before
    fun setUp() {
        Dispatchers.resetMain()
        val layoutEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        store = MemoryBodyStore()
        editorViewModel = EditorViewModel(
            editorEngine = EditorEngineImpl(layoutEngine = layoutEngine, undoStack = undoStack, pageTranslation = DefaultElementPageTranslation()),
            initialDocument = layoutEngine.layoutDocument(Document.createEmpty()),
            initialBodies = store
        )
        handwritingViewModel = HandwritingViewModel(editorViewModel)
    }

    private fun pageId() = editorViewModel.document.value.pages.first().id

    private fun points(): List<StrokePoint> =
        listOf(StrokePoint(x = Emu(100), y = Emu(200), pressure = 0.5f, timestamp = 0L), StrokePoint(x = Emu(900), y = Emu(600), pressure = 0.5f, timestamp = 8L))

    /** 손글씨 ViewModel 로 [points] 의 획을 그려 확정한다 — 생산 확정 경로(원본 고정 → 문서 추가). */
    private fun commitStroke(): StrokeElement {
        val points = points()
        handwritingViewModel.startLiveStroke(pageId(), points.first())
        points.drop(1).forEach { handwritingViewModel.continueLiveStroke(it) }
        return handwritingViewModel.endLiveStroke(PenType.PEN, 0xFF000000.toInt(), Pt(2.0f))!!
    }

    private fun strokesInDocument(): List<StrokeElement> =
        editorViewModel.document.value.pages.flatMap { it.overlays }.filterIsInstance<StrokeElement>()

    /** 저장소가 풀린 키의 항목을 정리하도록 한 번 읽는다. */
    private fun touchStore() {
        editorViewModel.bodies.peek(BodyKey.newStroke())
    }

    // ============================================================
    // 위임 조회
    // ============================================================

    private fun cursorOf(document: Document): Cursor =
        Cursor(paragraphId = (document.pages.first() as PermanentPage).flow.paragraphs.first().id, charOffset = 0)

    @Test
    fun `원본 조회는 같은 인스턴스로 지금 설치된 저장소를 따라간다`() {
        val bodies = editorViewModel.bodies
        val keyA = BodyKey.newStroke()
        val bodyA = StrokeBody(points())
        val storeA = MemoryBodyStore().apply { pin(keyA, bodyA) }
        val documentA = Document.createEmpty()
        editorViewModel.installDocument("source-a", documentA, storeA, cursorOf(documentA), Selection.collapsed(cursorOf(documentA)))

        assertThat(editorViewModel.bodies).isSameInstanceAs(bodies)
        assertThat(bodies.peek(keyA)).isSameInstanceAs(bodyA)

        val keyB = BodyKey.newStroke()
        val bodyB = StrokeBody(points())
        val storeB = MemoryBodyStore().apply { pin(keyB, bodyB) }
        val documentB = Document.createEmpty()
        editorViewModel.installRecoveredDocument("source-b", documentB, storeB, cursorOf(documentB), Selection.collapsed(cursorOf(documentB)))

        assertWithMessage("복구 설치 뒤에도 조회가 앞 저장소를 본다 — 설치 때 값을 복사했다")
            .that(bodies.peek(keyB)).isSameInstanceAs(bodyB)
        assertThat(bodies.peek(keyA)).isNull()
    }

    @Test
    fun `대조 - 같은 출처의 설치는 무변화라 앞 저장소를 그대로 본다`() {
        val keyA = BodyKey.newStroke()
        val bodyA = StrokeBody(points())
        val storeA = MemoryBodyStore().apply { pin(keyA, bodyA) }
        val documentA = Document.createEmpty()
        assertThat(editorViewModel.installDocument("source-a", documentA, storeA, cursorOf(documentA), Selection.collapsed(cursorOf(documentA))))
            .isTrue()

        val storeOther = MemoryBodyStore()
        val documentOther = Document.createEmpty()
        assertThat(
            editorViewModel.installDocument("source-a", documentOther, storeOther, cursorOf(documentOther), Selection.collapsed(cursorOf(documentOther)))
        ).isFalse()

        assertThat(editorViewModel.bodies.peek(keyA)).isSameInstanceAs(bodyA)
    }

    // ============================================================
    // 키 정체성
    // ============================================================

    @Test
    fun `같은 점 열의 획 둘을 확정하면 원본 키가 서로 다른 인스턴스이고 각자 자기 원본을 찾는다`() {
        val first = commitStroke()
        val second = commitStroke()

        assertThat(second.body).isNotSameInstanceAs(first.body)
        val firstBody = editorViewModel.bodies.peek(first.body)!!
        val secondBody = editorViewModel.bodies.peek(second.body)!!
        assertThat(secondBody).isNotSameInstanceAs(firstBody)
        assertThat(firstBody.points).isEqualTo(secondBody.points)
        assertThat(store.peek(first.body)).isSameInstanceAs(firstBody)
    }

    // ============================================================
    // 이력 보유
    // ============================================================

    /** 획을 확정하고 [then] 을 한 뒤, 그 원본 키 · 원본의 약한 참조만 돌려준다(강한 참조는 이 함수 밖으로 나가지 않는다). */
    private fun commitThen(then: (StrokeElement) -> Unit): Pair<WeakReference<StrokeBodyKey>, WeakReference<StrokeBody>> {
        val element = commitStroke()
        val body = store.peek(element.body)!!
        then(element)
        return WeakReference(element.body) to WeakReference(body)
    }

    private fun erase(element: StrokeElement) {
        editorViewModel.dispatch(EditorCommand.RemoveOverlay(pageId(), element.id))
        assertThat(strokesInDocument()).isEmpty()
    }

    /**
     * 획 추가를 Undo 로 되돌린다. Undo 는 되돌린 지점 강조 요청(되돌린 element 를 담는다)을 내고 화면이 그 요청을 처리하면
     * 소진한다 — 그 소진을 재현해, 뒤에서 관측하는 보유가 Redo 스냅샷만의 것이 되게 한다(강조 요청이 쥐면 Redo 스냅샷이
     * 키를 놓아도 원본이 남아 판정이 갈리지 않는다).
     */
    private fun undoAdd(@Suppress("UNUSED_PARAMETER") element: StrokeElement) {
        editorViewModel.undo()
        assertThat(strokesInDocument()).isEmpty()
        assertThat(editorViewModel.revealRequest.value).isNotNull()
        editorViewModel.onRevealHandled()
    }

    @Test
    fun `지운 획은 Undo 스냅샷이 키를 쥐는 동안 원본이 남는다`() {
        val (key, body) = commitThen(::erase)

        assertWithMessage("Undo 스냅샷이 쥔 원본 키가 풀렸다").that(ReachabilityProbe.awaitCollected(key)).isFalse()
        touchStore()
        assertWithMessage("Undo 스냅샷이 쥔 획의 원본이 풀렸다 — Undo 로 되살리면 그릴 원본이 없다")
            .that(ReachabilityProbe.awaitCollected(body)).isFalse()
    }

    @Test
    fun `Undo 로 문서에서 빠진 획은 Redo 스냅샷이 키를 쥐는 동안 원본이 남는다`() {
        val (key, body) = commitThen(::undoAdd)

        assertWithMessage("Redo 스냅샷이 쥔 원본 키가 풀렸다").that(ReachabilityProbe.awaitCollected(key)).isFalse()
        touchStore()
        assertWithMessage("Redo 스냅샷이 쥔 획의 원본이 풀렸다 — Redo 로 되살리면 그릴 원본이 없다")
            .that(ReachabilityProbe.awaitCollected(body)).isFalse()
    }

    @Test
    fun `대조 - 스냅샷이 이력에서 빠지면 그 획의 원본 키와 원본이 풀린다`() {
        val (key, body) = commitThen(::undoAdd)

        undoStack.clear()

        assertWithMessage("이력을 비웠는데 원본 키가 풀리지 않았다 — 이력 밖에서 키를 쥐고 있다")
            .that(ReachabilityProbe.awaitCollected(key)).isTrue()
        assertWithMessage("원본 키가 풀린 뒤 저장소를 읽었는데 원본이 풀리지 않았다")
            .that(ReachabilityProbe.awaitCollected(body) { touchStore() }).isTrue()
    }
}
