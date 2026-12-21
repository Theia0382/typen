package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.presentation.compose.screens.layers.isPageLocalOutsideSpan
import io.mockk.every
import io.mockk.mockk
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import com.starpiece.docunote.TestBodies

/**
 * 폭이 다른 페이지가 문서 최대 폭 중심축에 가로 정렬됨을 실측하는 오라클.
 *
 * 리터럴은 전부 160dpi([CoordinateSystem.DEFAULT_DPI]) 수기 산출 독립값이며, 프로덕션 원점
 * 산식을 재유도하지 않는다.
 *
 * # 실 production 사슬 구동(변하지 않는 시그니처만)
 *
 * [ViewportManagerImpl.getPageViewports] 의 실 산출값을 [RenderingPipelineImpl.renderViewport]
 * 에 그대로 넘겨 실 `Canvas.translate` 인자를 캡처한다. [PageViewport] 를 직접 생성하거나 그
 * 필드에 접근하지 않으므로 본 클래스는 원점 표현이 스칼라(`Float`)든 2D(`PointPx`)든 동일하게
 * 컴파일된다 — pre-fix 에서도 RED 로 구동 가능하다.
 *
 * # 입력 쪽 독립 오라클
 *
 * page-local→screen(forward)·content→owner-local(inverse)·page-local→content-global(forward)
 * 변환은 서로 다른 진입점이라 **각자 독립 대조**한다(production 사슬 캡처와 상호 비교 금지).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class PageOriginPlacementGuardTest : BaseTest() {

    private val dpi = CoordinateSystem.DEFAULT_DPI // 160f
    private lateinit var viewportManager: ViewportManagerImpl

    private val identityState = { TransformState.IDENTITY }
    private val zeroPivot = { 0f }

    @Before
    fun setup() {
        viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
    }

    // ==============================
    // getPageViewports → renderViewport 실 사슬
    // ==============================

    /**
     * [A4 세로, A4 가로, A5 세로] 전 page 가시(viewport 4000×8000) — translate X 가 각 page 의
     * 문서 최대 폭(A4 가로 1870.8661px) 중심축 정렬 원점과 일치한다. pre-fix 는 X 를 전부 `0f` 로
     * 넘겨 page0·page2 에서 RED. translate Y 는 앞 page 높이와 페이지 사이 간격(54,000 / 5,715 = 9.448819px)의 누적 —
     * page1 = 1870.8661 + 9.448819, page2 = 1870.8661 + 1322.8346 + 2 × 9.448819 = 3193.7007 + 18.897638.
     */
    @Test
    fun heterogeneousWidthDocument_pipelineTranslatesEachPageByOriginXAndY() {
        val document = buildDocument(
            PageSize.A4, // A4 세로 (page0)
            PageSize(widthEmu = 10_692_000L, heightEmu = 7_560_000L), // A4 가로 (page1)
            PageSize(widthEmu = 5_328_000L, heightEmu = 7_560_000L) // A5 세로 (page2)
        )

        val translateCalls = recordPipelineTranslateCalls(document)

        assertThat(translateCalls).hasSize(3)
        assertThat(translateCalls[0].first).isWithin(1e-3f).of(274.01575f)
        assertThat(translateCalls[0].second).isWithin(1e-3f).of(0f)
        assertThat(translateCalls[1].first).isWithin(1e-3f).of(0f)
        assertThat(translateCalls[1].second).isWithin(1e-3f).of(1870.8661f + 9.448819f)
        assertThat(translateCalls[2].first).isWithin(1e-3f).of(469.29132f)
        assertThat(translateCalls[2].second).isWithin(1e-3f).of(3193.7007f + 18.897638f)
    }

    /**
     * [A4 세로 ×3](폭 동일) 에서 translate X 가 **정확히** `0f` 다(비트 동치 봉인). 두 폭이 같은
     * [CoordinateSystem.emuToPixel] 호출 결과의 차를 먼저 구하는 산식
     * ([ViewportManagerImpl.halfDifferencePx]) 이라 `+0f` 가 근사가 아닌 정확값이다. translate Y 는
     * page 높이 1870.8661 과 페이지 사이 간격 9.448819 의 누적(0 · 1870.8661 + 9.448819 · 2 × 1870.8661 + 2 × 9.448819).
     */
    @Test
    fun equalWidthDocument_originXIsExactlyZero() {
        val document = buildDocument(PageSize.A4, PageSize.A4, PageSize.A4)

        val translateCalls = recordPipelineTranslateCalls(document)

        assertThat(translateCalls).hasSize(3)
        translateCalls.forEach { (x, _) -> assertThat(x).isEqualTo(0f) }
        assertThat(translateCalls[0].second).isWithin(1e-3f).of(0f)
        assertThat(translateCalls[1].second).isWithin(1e-3f).of(1870.8661f + 9.448819f)
        assertThat(translateCalls[2].second).isWithin(1e-3f).of(3741.7322f + 18.897638f)
    }

    /** [document] 를 실 `getPageViewports` → `renderViewport` 사슬로 구동해 translate 인자 전량을 캡처한다. */
    private fun recordPipelineTranslateCalls(document: Document): List<Pair<Float, Float>> {
        val pageRenderer = mockk<PageRenderer>(relaxed = true)
        val pipeline = RenderingPipelineImpl(pageRenderer)
        val translateCalls = mutableListOf<Pair<Float, Float>>()
        val canvas = mockk<Canvas>(relaxed = true)
        every { canvas.translate(any<Float>(), any<Float>()) } answers {
            translateCalls += firstArg<Float>() to secondArg<Float>()
        }
        val viewportPages = viewportManager.getPageViewports(
            document = document,
            transformState = TransformState.IDENTITY,
            viewportSize = IntSize(4000, 8000),
            dpi = dpi
        )
        val mediaContext = RenderMediaContext(target = RenderTarget.Screen, dpi = dpi, bodies = TestBodies.store)
        pipeline.renderViewport(canvas, document, viewportPages, mediaContext)
        return translateCalls
    }

    // ==============================
    // pageLocalEmuToScreenPx(pageId) 의 X px 가산 (forward)
    // ==============================

    /**
     * [A4 세로(첫 page), A4 가로] page0(A4 세로, 좁은 page) anchor (0, 0)·(1,000,000, 0) —
     * screen X 가 원점 X(274.01575px, px 도메인 가산)만큼 이동한다. pre-fix 는 원점 가산이
     * 없어 RED(0f / 174.97812f).
     */
    @Test
    fun pageLocalEmuToScreenPx_addsPageOriginXInPixelDomain() {
        val document = buildDocument(PageSize.A4, PageSize(widthEmu = 10_692_000L, heightEmu = 7_560_000L))
        val page0Id = document.pages[0].id

        val screenAtZero = viewportManager.pageLocalEmuToScreenPx(
            document = document,
            pageId = page0Id,
            anchor = PointEMU(0L, 0L),
            dpi = dpi,
            transformStateProvider = identityState,
            transformOriginScreenXProvider = zeroPivot,
            transformOriginScreenYProvider = zeroPivot
        )
        val screenAt1M = viewportManager.pageLocalEmuToScreenPx(
            document = document,
            pageId = page0Id,
            anchor = PointEMU(1_000_000L, 0L),
            dpi = dpi,
            transformStateProvider = identityState,
            transformOriginScreenXProvider = zeroPivot,
            transformOriginScreenYProvider = zeroPivot
        )

        assertThat(screenAtZero).isNotNull()
        assertThat(screenAtZero!!.x).isWithin(1e-3f).of(274.01575f)
        assertThat(screenAt1M).isNotNull()
        assertThat(screenAt1M!!.x).isWithin(1e-3f).of(448.99387f)
    }

    // ==============================
    // screenPixelToOwnerPageLocalEMU 의 X EMU 감산(convert-then-subtract, inverse)
    // ==============================

    /**
     * [A4 세로(첫 page), A4 가로] owner=page0(A4 세로) — cx 0/100 은 원점 X(1,566,000 EMU)
     * 감산으로 음수(page 밖)가 되어 RED(cx 100 은 `isPageLocalOutsideSpan` 술어도 true — 좌측 회색이
     * 페이지 밖으로 처분됨), cx 1800 은 중앙 정렬 후에도 page 폭(7,560,000 EMU) 밖이라 그 술어는
     * pre/post 동일(GREEN 인접) — 값 자체(10,287,000 → 8,721,000) 는 원점 감산으로 달라진다.
     */
    @Test
    fun screenPixelToOwnerPageLocalEMU_subtractsPageOriginXInEmuDomain() {
        val document = buildDocument(PageSize.A4, PageSize(widthEmu = 10_692_000L, heightEmu = 7_560_000L))
        val page0Id = document.pages[0].id
        val page0WidthEmu = PageSize.A4.widthEmu

        val hitAtLeft = viewportManager.screenPixelToOwnerPageLocalEMU(
            document = document,
            screenX = 0f,
            screenY = 500f,
            ownerPageId = page0Id,
            dpi = dpi,
            transformStateProvider = identityState,
            transformOriginScreenXProvider = zeroPivot,
            transformOriginScreenYProvider = zeroPivot
        )
        assertThat(hitAtLeft).isNotNull()
        assertWithinEmu(hitAtLeft!!.x, -1_566_000L)

        val hitAtRight = viewportManager.screenPixelToOwnerPageLocalEMU(
            document = document,
            screenX = 1800f,
            screenY = 500f,
            ownerPageId = page0Id,
            dpi = dpi,
            transformStateProvider = identityState,
            transformOriginScreenXProvider = zeroPivot,
            transformOriginScreenYProvider = zeroPivot
        )
        assertThat(hitAtRight).isNotNull()
        assertWithinEmu(hitAtRight!!.x, 8_721_000L)
        assertThat(isPageLocalOutsideSpan(hitAtRight.x, page0WidthEmu)).isTrue()

        val hitNearLeft = viewportManager.screenPixelToOwnerPageLocalEMU(
            document = document,
            screenX = 100f,
            screenY = 500f,
            ownerPageId = page0Id,
            dpi = dpi,
            transformStateProvider = identityState,
            transformOriginScreenXProvider = zeroPivot,
            transformOriginScreenYProvider = zeroPivot
        )
        assertThat(hitNearLeft).isNotNull()
        assertWithinEmu(hitNearLeft!!.x, -994_500L)
        // 좌측 회색(page0 좌단 274.01575px 보다 왼쪽) — 우측 회색(cx 1800)과 대칭으로 페이지 밖 처분.
        //   원점 무지 구현은 571,500(page 안)이라 이 술어가 false 가 된다.
        assertThat(isPageLocalOutsideSpan(hitNearLeft.x, page0WidthEmu)).isTrue()
    }

    // ==============================
    // pageLocalToContentGlobalEMU 의 X EMU 가산 (forward)
    // ==============================

    /**
     * [A4 세로(첫 page), A4 가로] page0 local (0, 0)·(1,000,000, 0) — content-global X 가
     * 원점 X(1,566,000 EMU, `pixelToEMU(origin.x)` 한 단계 가산)만큼 이동한다.
     */
    @Test
    fun pageLocalToContentGlobalEMU_addsPageOriginXInEmuDomain() {
        val document = buildDocument(PageSize.A4, PageSize(widthEmu = 10_692_000L, heightEmu = 7_560_000L))
        val page0Id = document.pages[0].id

        val globalAtZero = viewportManager.pageLocalToContentGlobalEMU(document, page0Id, PointEMU(0L, 0L), dpi)
        val globalAt1M = viewportManager.pageLocalToContentGlobalEMU(document, page0Id, PointEMU(1_000_000L, 0L), dpi)

        assertWithinEmu(globalAtZero.x, 1_566_000L)
        assertWithinEmu(globalAt1M.x, 2_566_000L)
    }

    // ==============================
    // 폭 동일 문서 — 4 경로 정확 동치(비트 동치)
    // ==============================

    /**
     * [A4 세로 ×2](폭 동일) — hit-test(inverse) · forward(screen) · owner-local(inverse) ·
     * page-local→content-global(forward) 네 경로 모두 원점 X 가 정확히 `0f`(EMU 로는 `0`)라
     * 현행(pre-fix)과 **비트 동일**하다. EMU(Long)·px(Float) 모두 `isEqualTo` 정확 비교다 — px 값
     * 174.97812f 는 `emuToPixel(1,000,000)` 의 float32 표현 그 자체라 원점 `+0f` 가산 뒤에도 같은
     * 비트여야 한다.
     */
    @Test
    fun equalWidthDocument_fourConversionsMatchBitExactly() {
        val document = buildDocument(PageSize.A4, PageSize.A4)
        val page0Id = document.pages[0].id

        val hitTest = viewportManager.screenPixelToPageLocalEMU(
            document = document,
            screenX = 500f,
            screenY = 500f,
            dpi = dpi,
            transformStateProvider = identityState,
            transformOriginScreenXProvider = zeroPivot,
            transformOriginScreenYProvider = zeroPivot
        )
        assertThat(hitTest).isNotNull()
        assertThat(hitTest!!.pageId).isEqualTo(page0Id)
        assertThat(hitTest.point.x).isEqualTo(2_857_500L)

        val forwardScreen = viewportManager.pageLocalEmuToScreenPx(
            document = document,
            pageId = page0Id,
            anchor = PointEMU(1_000_000L, 0L),
            dpi = dpi,
            transformStateProvider = identityState,
            transformOriginScreenXProvider = zeroPivot,
            transformOriginScreenYProvider = zeroPivot
        )
        assertThat(forwardScreen).isNotNull()
        assertThat(forwardScreen!!.x).isEqualTo(174.97812f)

        val ownerLocal = viewportManager.screenPixelToOwnerPageLocalEMU(
            document = document,
            screenX = 500f,
            screenY = 500f,
            ownerPageId = page0Id,
            dpi = dpi,
            transformStateProvider = identityState,
            transformOriginScreenXProvider = zeroPivot,
            transformOriginScreenYProvider = zeroPivot
        )
        assertThat(ownerLocal).isNotNull()
        assertThat(ownerLocal!!.x).isEqualTo(2_857_500L)

        val contentGlobal = viewportManager.pageLocalToContentGlobalEMU(document, page0Id, PointEMU(1_000_000L, 0L), dpi)
        assertThat(contentGlobal.x).isEqualTo(1_000_000L)
    }

    // ==============================
    // Helper
    // ==============================

    /** [actual] 이 [expected] 로부터 ±[toleranceEmu] EMU 이내임을 단언한다(RED 시 실측값 노출). */
    private fun assertWithinEmu(actual: Long, expected: Long, toleranceEmu: Long = 2L) {
        assertWithMessage("expected $actual to be within $toleranceEmu EMU of $expected")
            .that(abs(actual - expected) <= toleranceEmu)
            .isTrue()
    }

    /**
     * [sizes] 개수만큼 40mm 여백 PermanentPage 를 순서대로 갖는 Document 를 빌드한다
     * ([ViewportManagerPageExtentTest.buildDocument] 와 동형 지역 헬퍼 — 파일 간 공유 생성 없음).
     */
    private fun buildDocument(vararg sizes: PageSize): Document {
        val pages = sizes.map { size ->
            val run = Run(id = RunId.generate(), text = "", format = SimpleTextFormat().toTextFormat())
            val paragraph = Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = listOf(run))
            val flow = TextFlow(paragraphs = listOf(paragraph))
            PermanentPage(
                id = PageId.generate(),
                pageSettings = PageSettings(pageSize = size, margins = PageMargins.DEFAULT_40MM),
                overlays = emptyList(),
                flow = flow,
                ephemeralPageIds = emptyList()
            )
        }
        return Document(id = DocumentId.generate(), pages = pages, metadata = null)
    }
}
