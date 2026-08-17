package com.starpiece.docunote.presentation.compose.screens.editor

import android.graphics.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngineImpl
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.TextFormatPatch
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.presentation.compose.screens.EditorCanvas
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import io.mockk.mockk
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * DOCUNOTE-228 Iter02 축 2 — 오버플로 자식 [com.starpiece.docunote.domain.document.model.EphemeralPage]
 * id reflow 간 불안정성이 유발하는 `onCurrentPageChanged` 상향 통지 회귀 가드(증상 축, AC2/AC3).
 *
 * # 조립 경계 (DP-5 — Koin·`PageNavigationGuardHarness` 무경유)
 *
 * [CurrentPageDerivationChainGuardTest] (c) leg 의 [EditorCanvas] 단독 호스팅 형태를 그대로
 * 쓰되, `document` 인자를 [androidx.compose.runtime.MutableState] 로 바꾸고 **테스트가 소유한
 * 실 도메인 엔진**([LayoutEngineImpl] + [EditorEngineImpl], [MockSingleLineBreaker]/
 * [MockTextMeasurement]) 으로 reflow 를 구동해 그 state 에 대입한다. 파생·통지는 프로덕션
 * [EditorCanvas](Iter01 D4=A 단일 지점)가 수행하고, reflow 는 프로덕션 도메인 엔진이 수행한다
 * — 테스트가 대신하는 것은 `EditorViewModel` 의 결과 대입 1홉
 * ([com.starpiece.docunote.application.viewmodel.EditorViewModel] 의 `applyResult` 원자 대입)
 * 뿐이며, 그 1홉은 기존 ViewModel 테스트 소관이다.
 *
 * 오버플로 자식은 Robolectric 호스팅 밖 순수 JVM 도메인 엔진이 만든다 — Koin / `edgeModule` /
 * `AndroidLineBreaker` 를 전혀 경유하지 않으므로 "측정 stub 아래 자식 미형성" 위험이 원천
 * 소멸한다(Investigation §5.2(2)).
 *
 * # 통제 2단 (공허 GREEN 차단)
 *
 * `onCurrentPageChanged` 는 뷰포트 세로 중앙 페이지가 바뀔 때만 발화한다. 초기 top-pin
 * 상태에서 중앙점은 **부모 PermanentPage** 에 떨어져(자식으로 아직 이동하지 않음) 통제 없이는
 * "정당 소실 없이도 발화 0" 인 공허 GREEN 이 나온다. [setUpCenteredOnChild] 가 ① 오버플로
 * 자식 형성 ② `pageJumpRequest` 로 자식을 중앙에 올린 뒤 마지막 기록 id 가 부모
 * `ephemeralPageIds` 에 속함을 단언한다 — 이 전제 없이 관측된 GREEN 은 RED 근거로 삼지 않는다.
 *
 * # 대표 명령 3종 (leg 별 독립 @Test)
 *
 * InsertText / ApplyTextFormat / 개행(`'\n'` 포함 InsertText) — 각 명령은 부모의 문단 수만
 * (개행은 +1) 바꿀 뿐 자식 chain **길이**는 불변으로 유지되도록 fixture 기하를 골랐다 —
 * "페이지 불변 reflow" 를 대표한다(AC2). pre-fix 는 id 가 매 reflow 마다 전량 재발급되므로
 * 뷰포트 중앙에 놓인 자식의 id 도 매번 바뀌어 발화가 ≥1 회 추가된다(결정론 RED). D3=A 적용
 * 후에는 순번 재사용으로 같은 자식이 같은 id 를 유지해 발화가 0 회여야 한다. leg 를 분리해
 * JUnit 이 첫 실패에서 중단해도 나머지 leg 의 RED/GREEN 이 독립적으로 관측된다.
 *
 * @see CurrentPageDerivationChainGuardTest
 */
@RunWith(RobolectricTestRunner::class)
class EphemeralIdReflowNotificationGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private class NoOpRenderingPipeline : RenderingPipeline {
        override fun renderPage(
            canvas: Canvas,
            document: Document,
            page: Page,
            mediaContext: RenderMediaContext
        ) { /* no-op */ }

        override fun renderDocument(
            document: Document,
            mediaContext: RenderMediaContext,
            onPageBegin: (page: Page, pageIndex: Int) -> Canvas,
            onPageEnd: (page: Page, pageIndex: Int) -> Unit
        ) { /* no-op */ }

        override fun renderViewport(
            canvas: Canvas,
            document: Document,
            viewportPages: List<PageViewport>,
            mediaContext: RenderMediaContext,
            skipElementIds: Set<ElementId>
        ) { /* no-op */ }

        override fun invalidateAllCaches() { /* no-op */ }
    }

    /**
     * 페이지 기하 — [EditorCanvas] 뷰포트(500x250dp)가 한 페이지 전체를 담지 못할 만큼 각
     * 페이지를 viewport 대비 충분히 크게 잡는다([CurrentPageDerivationChainGuardTest] 의
     * `PAGE_HEIGHT_PX=900` 동형 규모) — 그래야 여러 페이지가 동시에 화면 안에 들어와 "중앙"
     * 판정이 흐려지는 함정을 피한다(하네스 재사용 없이 동일 규모만 독립 채택 — DP-5).
     * dpi=160(=mdpi qualifiers) 기준 EMU 환산.
     */
    private val pageHeightEmu = 5_000_000L
    private val pageWidthEmu = 2_286_000L
    private val singleLineHeightEmu = pageHeightEmu / 4 // 4 line/page fit — 10 paragraphs → 자식 2개.

    private fun newDomainEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(singleLineHeight = singleLineHeightEmu),
        cacheConfig = LayoutCacheConfig.default()
    )

    /** 10 paragraphs / 4-line fit → 부모 + 자식 2개 오버플로 문서. */
    private fun buildOverflowDocument(engine: LayoutEngineImpl): Document {
        val settings = LayoutEngineV2Fixtures.smallPageSettings(
            widthEmu = pageWidthEmu,
            heightEmu = pageHeightEmu
        )
        val page = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = (1..10).map { LayoutEngineV2Fixtures.paragraph(text = "P$it") }
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))
        return engine.applyTextFlowChange(doc, setOf(page.id), emptySet())
    }

    /** [setUpCenteredOnChild] 반환 — 구동에 필요한 실 도메인 엔진 + 상태 핸들 + 문서 좌표. */
    private class Scenario(
        val editorEngine: EditorEngineImpl,
        val documentState: androidx.compose.runtime.MutableState<Document>,
        val recordedPages: MutableList<PageId>,
        val parentId: PageId,
        val paragraph0Id: ParagraphId,
        val initialChildCount: Int
    ) {
        fun cursorAt(offset: Int) = Cursor(pageId = parentId, paragraphId = paragraph0Id, charOffset = offset)
    }

    /**
     * [EditorCanvas] 단독 호스팅 조립 — Koin·`PageNavigationGuardHarness` 무경유(DP-5). 문서 /
     * 점프 요청 provider 와 통지 콜백을 인자로 받아, 이 조립 형태를 재사용하는 모든 leg(축 2
     * 통지 가드 + 점프 소비 경합 가드)가 동일한 [ViewportManagerImpl] / [NoOpRenderingPipeline] /
     * [PositionCalculator] mock 구성을 공유하게 한다(중복 배선 방지).
     */
    private fun hostEditorCanvas(
        documentProvider: () -> Document,
        pageJumpRequestProvider: () -> PageId?,
        onPageJumpHandled: () -> Unit,
        onCurrentPageChanged: (PageId) -> Unit
    ) {
        val viewportManager = ViewportManagerImpl()
        val pipeline = NoOpRenderingPipeline()
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)

        composeTestRule.setContent {
            Box(modifier = Modifier.requiredSize(width = 500.dp, height = 250.dp)) {
                EditorCanvas(
                    document = documentProvider(),
                    inputMode = InputMode.TextInput,
                    renderingPipeline = pipeline,
                    viewportCalculator = viewportManager,
                    inputCoordinateResolver = viewportManager,
                    positionCalculator = positionCalculator,
                    handwritingViewModel = null,
                    cursor = null,
                    editorViewModel = null,
                    layoutEngine = null,
                    shapeViewModel = null,
                    imageViewModel = null,
                    elementControllers = null,
                    shapeRenderer = null,
                    imageRenderer = null,
                    pageJumpRequest = pageJumpRequestProvider(),
                    onPageJumpHandled = onPageJumpHandled,
                    onCurrentPageChanged = onCurrentPageChanged
                )
            }
        }
    }

    /**
     * 착수 Step — 오버플로 문서 구성 → [hostEditorCanvas] → 자식 중앙 이동 → 전제①②
     * 단언 → 기록 클리어. 이 반환 이후가 각 leg 의 "대표 명령 1회 구동 + 발화 0 확인" 구간이다.
     */
    private fun setUpCenteredOnChild(): Scenario {
        val domainEngine = newDomainEngine()
        val editorEngine = EditorEngineImpl(layoutEngine = domainEngine)

        val initialDocument = buildOverflowDocument(domainEngine)
        val parentId = initialDocument.pages.filterIsInstance<PermanentPage>().first().id
        val parentInitial = initialDocument.pages.first { it.id == parentId } as PermanentPage

        // ---- 착수 Step 전제 단언 ① — fixture 문서에 오버플로 자식이 존재한다 ----
        assertWithMessage("전제① — 오버플로 자식 미형성(fixture 기하 조정 필요)")
            .that(parentInitial.ephemeralPageIds).isNotEmpty()

        val recordedPages = mutableListOf<PageId>()
        val documentState = mutableStateOf(initialDocument)
        val pageJumpRequest = mutableStateOf<PageId?>(null)

        hostEditorCanvas(
            documentProvider = { documentState.value },
            pageJumpRequestProvider = { pageJumpRequest.value },
            onPageJumpHandled = { pageJumpRequest.value = null },
            onCurrentPageChanged = { recordedPages.add(it) }
        )
        composeTestRule.waitForIdle()

        // ---- 중앙 이동 + 전제 단언 ② — 자식을 뷰포트 중앙에 올린다 ----
        val targetChildId = parentInitial.ephemeralPageIds.last()
        pageJumpRequest.value = targetChildId
        composeTestRule.waitForIdle()

        assertWithMessage("전제② — 중앙 이동 후 마지막 기록 id 가 부모 자식 chain 에 속해야 한다(중앙이 부모가 아님)")
            .that(recordedPages.lastOrNull())
            .isIn(parentInitial.ephemeralPageIds)

        recordedPages.clear()

        return Scenario(
            editorEngine = editorEngine,
            documentState = documentState,
            recordedPages = recordedPages,
            parentId = parentId,
            paragraph0Id = parentInitial.flow.paragraphs.first().id,
            initialChildCount = parentInitial.ephemeralPageIds.size
        )
    }

    @Config(manifest = Config.NONE, sdk = [33], qualifiers = "mdpi")
    @Test
    fun `InsertText(페이지 불변 reflow) 는 뷰포트 중앙 자식 id 를 안정시켜 추가 통지 0 이어야 한다`() {
        val s = setUpCenteredOnChild()

        val result = s.editorEngine.execute(
            document = s.documentState.value,
            cursor = s.cursorAt(0),
            selection = Selection.collapsed(s.cursorAt(0)),
            command = EditorCommand.InsertText(text = "X")
        )
        val parentAfter = result.document.pages.first { it.id == s.parentId } as PermanentPage
        assertWithMessage("전제 — InsertText 는 자식 chain 길이를 바꾸지 않아야 한다(페이지 불변 reflow 대표)")
            .that(parentAfter.ephemeralPageIds).hasSize(s.initialChildCount)

        s.documentState.value = result.document
        composeTestRule.waitForIdle()

        assertWithMessage(
            "InsertText(페이지 불변 reflow) 후 추가 통지가 없어야 한다(D3=A) — pre-fix 는 id 전량 " +
                "재발급으로 뷰포트 중앙 자식 id 가 바뀌어 발화한다"
        ).that(s.recordedPages).isEmpty()
    }

    @Config(manifest = Config.NONE, sdk = [33], qualifiers = "mdpi")
    @Test
    fun `ApplyTextFormat(페이지 불변 reflow) 는 뷰포트 중앙 자식 id 를 안정시켜 추가 통지 0 이어야 한다`() {
        val s = setUpCenteredOnChild()

        val selection = Selection(anchor = s.cursorAt(0), focus = s.cursorAt(1))
        val result = s.editorEngine.execute(
            document = s.documentState.value,
            cursor = s.cursorAt(0),
            selection = selection,
            command = EditorCommand.ApplyTextFormat(patch = TextFormatPatch(bold = true))
        )
        val parentAfter = result.document.pages.first { it.id == s.parentId } as PermanentPage
        assertWithMessage("전제 — ApplyTextFormat 은 자식 chain 길이를 바꾸지 않아야 한다")
            .that(parentAfter.ephemeralPageIds).hasSize(s.initialChildCount)

        s.documentState.value = result.document
        composeTestRule.waitForIdle()

        assertWithMessage(
            "ApplyTextFormat(페이지 불변 reflow) 후 추가 통지가 없어야 한다(D3=A)"
        ).that(s.recordedPages).isEmpty()
    }

    @Config(manifest = Config.NONE, sdk = [33], qualifiers = "mdpi")
    @Test
    fun `개행(InsertText 개행 경유, 페이지 불변 reflow) 은 뷰포트 중앙 자식 id 를 안정시켜 추가 통지 0 이어야 한다`() {
        val s = setUpCenteredOnChild()

        // InsertText("\n") → executeInsertTextWithLineBreaks 경유. 문단 수 +1 이지만 remaining
        // paragraphs 가 여전히 4/child 로 나뉘어 chain 길이는 불변(10→11, 자식 2개 유지).
        val result = s.editorEngine.execute(
            document = s.documentState.value,
            cursor = s.cursorAt(0),
            selection = Selection.collapsed(s.cursorAt(0)),
            command = EditorCommand.InsertText(text = "\n")
        )
        val parentAfter = result.document.pages.first { it.id == s.parentId } as PermanentPage
        assertWithMessage("전제 — 개행은 chain 길이를 불변으로 유지해야 한다(fixture 기하 설계 조건)")
            .that(parentAfter.ephemeralPageIds).hasSize(s.initialChildCount)

        s.documentState.value = result.document
        composeTestRule.waitForIdle()

        assertWithMessage(
            "개행(페이지 불변 reflow) 후 추가 통지가 없어야 한다(D3=A)"
        ).that(s.recordedPages).isEmpty()
    }

    // ============================================================================
    // T-P1 — pageJumpRequest 소비 전 페이지 불변 reflow 경합에서도 점프가 성립해야 한다
    // ============================================================================

    /**
     * 사이드바 탭으로 자식 [PageId] 점프를 요청한 직후, 그 요청이 아직 소비(경합)되기 전에
     * 키 입력으로 reflow 가 끼어드는 경합을 재현한다.
     *
     * [hostEditorCanvas] 를 [setUpCenteredOnChild] 와 동일한 조립으로 재사용하되, 이 leg 는
     * 사전 중앙 이동을 하지 않는다 — 대신 `pageJumpRequest` 를 설정한 **같은 프레임**에 reflow
     * 결과를 `documentState` 에 대입해, 요청이 아직 소비되지 않은 채로 문서가 먼저 갱신되는
     * 경합을 만든다.
     *
     * pre-fix(자식 id 전량 재발급): reflow 후 문서에 요청 대상 id 가 더 이상 존재하지 않아
     * [com.starpiece.docunote.presentation.rendering.ViewportManager.computePageJumpTransform]
     * 의 `pageTopContentPx` 조회가 미발견으로 no-op 되어(`ViewportManager.kt:397`) 점프가
     * 조용히 소실된다. 자식 chain 길이가 불변인 reflow 아래 순번 재사용이 적용되면 요청 대상
     * id 가 reflow 후에도 존속해 점프가 정상 성립한다.
     */
    @Config(manifest = Config.NONE, sdk = [33], qualifiers = "mdpi")
    @Test
    fun `T-P1 - 점프 요청 소비 전 페이지 불변 reflow 가 끼어들어도 점프가 성립해야 한다`() {
        val domainEngine = newDomainEngine()
        val editorEngine = EditorEngineImpl(layoutEngine = domainEngine)

        val initialDocument = buildOverflowDocument(domainEngine)
        val parent = initialDocument.pages.filterIsInstance<PermanentPage>().first()
        assertWithMessage("전제 — 오버플로 자식 형성").that(parent.ephemeralPageIds).isNotEmpty()
        val targetChildId = parent.ephemeralPageIds.last()

        val recordedPages = mutableListOf<PageId>()
        val documentState = mutableStateOf(initialDocument)
        val pageJumpRequest = mutableStateOf<PageId?>(null)

        hostEditorCanvas(
            documentProvider = { documentState.value },
            pageJumpRequestProvider = { pageJumpRequest.value },
            onPageJumpHandled = { pageJumpRequest.value = null },
            onCurrentPageChanged = { recordedPages.add(it) }
        )
        composeTestRule.waitForIdle()
        recordedPages.clear()

        val cursor = Cursor(
            pageId = parent.id,
            paragraphId = parent.flow.paragraphs.first().id,
            charOffset = 0
        )
        val reflowResult = editorEngine.execute(
            document = initialDocument,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.InsertText(text = "X")
        )
        val reflowedParent = reflowResult.document.pages.first { it.id == parent.id } as PermanentPage
        assertWithMessage("전제 — InsertText 는 chain 길이를 바꾸지 않아야 한다(페이지 불변 reflow 대표)")
            .that(reflowedParent.ephemeralPageIds).hasSize(parent.ephemeralPageIds.size)

        // 경합 재현 — 점프 요청과 reflow 결과 대입을 같은 프레임(다음 waitForIdle 이전)에 겹친다.
        pageJumpRequest.value = targetChildId
        documentState.value = reflowResult.document
        composeTestRule.waitForIdle()

        assertWithMessage(
            "점프 요청 소비 전 페이지 불변 reflow 가 끼어들어도 대상 자식으로 점프가 성립해야 " +
                "한다(순번 재사용) — pre-fix 는 reflow 가 대상 id 를 재발급해 점프 조회가 미발견 " +
                "no-op 이 되어 점프가 조용히 소실된다"
        ).that(recordedPages.lastOrNull()).isEqualTo(targetChildId)
    }

    // 구조 확인 — EditorScreen.kt 의 `onCurrentPageChanged = { currentPageId = it }` 배선
    // (`EditorScreen.kt:1159`) 실존 확인은 소스 문면 직접 열람으로 수행한다(§2.4 축 2 —
    // 이 조립에는 EditorScreen 이 없어 단위 가드로 표현할 대상이 아니다). 확인 결과는 가드
    // 설치 근거 Worklog 에 file:line 근거로 기록한다 — 여기 vacuous placeholder 테스트를
    // 두지 않는다.
}
