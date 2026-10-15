package com.starpiece.docunote.presentation.compose.screens.editor

import com.starpiece.docunote.presentation.compose.screens.DebugLogViewportWriteObserver
import com.starpiece.docunote.presentation.compose.screens.LocalViewportWriteObserver
import com.starpiece.docunote.presentation.compose.screens.ViewportWriteObserver
import com.starpiece.docunote.data.serializer.OpenMode
import com.starpiece.docunote.domain.document.body.BodyOrigins
import java.io.File
import com.starpiece.docunote.domain.document.body.BodyStore
import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.data.file.FileManager
import com.starpiece.docunote.data.serializer.DocumentSerializer
import com.starpiece.docunote.di.dataModule
import com.starpiece.docunote.di.domainModule
import com.starpiece.docunote.di.presentationModule
import com.starpiece.docunote.di.viewModelModule
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.textLength
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.layout.DpiConstants
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.domain.library.repository.SaveDocumentOutcome
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.compose.screens.EditorCanvasTestTags
import com.starpiece.docunote.presentation.compose.screens.PageThumbnailPanelTestTags
import com.starpiece.docunote.presentation.compose.screens.layers.LocalUptimeClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.koin.android.ext.koin.androidContext
import org.koin.compose.KoinContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.qualifier.named
import org.koin.dsl.module
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream
import com.starpiece.docunote.testMedia
import com.starpiece.docunote.testImage
import com.starpiece.docunote.saveDocument
import com.starpiece.docunote.serialize
import com.starpiece.docunote.domain.document.body.BodyLookup
import com.starpiece.docunote.domain.document.repository.OpenedDocument
import com.starpiece.docunote.TestBodies

/**
 * 페이지 네비게이션 가드 공용 하네스 — 실 [EditorScreenHost] 조립 + N-페이지 fixture +
 * viewport 기하 측정을 한 곳에 모은다(DRY). 선례 [EditorInsetSingleCountGuardTest] 와 **동일한
 * 조립 경계를 별도로 구성**한다 — 코드를 공유하지 않고 같은 형태를 각자 세운다. 선례 가드의
 * 오라클·조립을 바꾸지 않기 위해 통합 리팩터를 하지 않는다.
 *
 * # 조립 경계
 *
 * 실 `dataModule`/`domainModule`/`presentationModule`/`viewModelModule` 을 그대로 싣고,
 * 호스트가 Koin(`koinInject`)으로 resolve 하는 경계 심볼만 fake 로 대체한다
 * ([LibraryRepository] / [FileManager] / [DocumentSerializer] / `applicationScope`).
 * `EditorDependencies`·[EditorViewModel] 등 editor 내부 그래프는 전부 실물이다.
 *
 * # 페이지 기하 — scale=1.0 고정 전제
 *
 * 각 페이지는 width=[PAGE_WIDTH_PX](400px)/height=[PAGE_HEIGHT_PX](900px, dpi=[DPI] 기준)로
 * 고정한다. `TransformState.computeFitScale` 은 `min(raw, DEFAULT_SCALE=1.0)` 상한을 씌우므로,
 * 실측 viewport 가 두 축 모두에서 `pageExtentPx <= 0.92 * viewportExtentPx` (MARGIN_FACTOR)
 * 를 만족하기만 하면 fitScale 은 항상 정확히 1.0 이다 — 각 테스트가 [assertFitScaleIsOne] 으로
 * 그 전제를 스스로 검증(단언)한다. scale=1.0 이면 화면 root Y = `viewportTop − offsetY`(center-pivot
 * 보정항 `P·(1−scale)` 이 0)이고, [ViewportManager.constrainTransform] 의 세로(주축) pan 경계는
 * 배율과 무관하게 `[−viewportHeightPx/2, cumulativeContentHeightPx − viewportHeightPx/2]`(화면
 * 세로 중앙이 문서 안)다. 진입 배치는 첫 page 세로 중앙(`offsetY = (PAGE_HEIGHT_PX −
 * viewportHeightPx)/2`), page 점프는 그 page 세로 중앙(`pageTop + (PAGE_HEIGHT_PX −
 * viewportHeightPx)/2`)이며 둘 다 이 경계 안이다 — 이 닫힌 형태가 본 하네스가 제공하는 모든 손계산
 * 리터럴 산식의 공통 전제다(프로덕션 clamp/jump 함수를 호출해 기대값을 산출하지 않는다).
 *
 * # viewport 기하 측정
 *
 * [measureViewportRect] 는 [EditorInsetSingleCountGuardTest] 와 동일하게 형제 노드
 * bounds(패널 [PageThumbnailPanelTestTags.PANEL] 태그 + ToolbarPanel 의 `Role.Tab` 노드)로
 * viewport rect 를 실측한다 — TopAppBar 높이·WindowInsets 기본값 등 환경 상수를 가정하지 않는다.
 */
internal object PageNavigationGuardHarness {

    const val ITEM_ID: String = "00000000-0000-4000-8000-000000000228"

    /** mdpi(density=1.0) 기준 dpi — [com.starpiece.docunote.domain.layout.DpiConstants.densityToDpi]. */
    const val DPI: Float = 160f

    /**
     * 1 px = 914_400/160 EMU (dpi=160) — [com.starpiece.docunote.domain.layout.CoordinateSystem]
     * 환산과 동형. `internal` 로 노출해 [CaretFollowScrollGuardTest]/[CaretFollowLatchGuardTest]
     * 의 px 변환 헬퍼가 값을 복제하지 않고 이 상수를 직접 참조하게 한다(단일 권위).
     *
     * 역할은 **래스터 160 페이지 기하 · EMU↔px 환산**([PAGE_WIDTH_PX] × `EMU_PER_PX` 로 페이지
     * 폭을 EMU 로 표현하거나 `px(emu)` 헬퍼가 역변환하는 용도)에 한정된다 — 텍스트 측정(glyph
     * advance)은 정준 측정 dpi=72f(`CanonicalLayoutDpi.DPI`)를 쓰므로 글자당 폭은 이 상수와
     * 무관하게 12,700 EMU 다.
     */
    internal const val EMU_PER_PX: Long = 5_715L

    const val PAGE_WIDTH_PX: Float = 400f
    const val PAGE_HEIGHT_PX: Float = 900f

    private val pageSettings = PageSettings(
        pageSize = PageSize(
            widthEmu = PAGE_WIDTH_PX.toLong() * EMU_PER_PX,
            heightEmu = PAGE_HEIGHT_PX.toLong() * EMU_PER_PX
        ),
        margins = PageMargins(left = 0L, top = 0L, right = 0L, bottom = 0L)
    )

    private val emptyDocPage = Document.createEmpty().pages.first() as PermanentPage
    private val baseParagraphFormat = emptyDocPage.flow.paragraphs.first().format
    private val baseRunFormat = emptyDocPage.flow.paragraphs.first().runs.first().format

    private fun paragraph(text: String): Paragraph = Paragraph(
        id = ParagraphId.generate(),
        format = baseParagraphFormat,
        runs = listOf(Run(id = RunId.generate(), text = text, format = baseRunFormat))
    )

    private fun page(vararg paragraphs: Paragraph): PermanentPage = PermanentPage(
        id = PageId.generate(),
        pageSettings = pageSettings,
        overlays = emptyList(),
        flow = TextFlow(paragraphs.toList()),
        ephemeralPageIds = emptyList()
    )

    /** N 개 단일-단락 [PermanentPage] 로 구성된 정적 N-페이지 문서 — 성장이 필요 없는 시나리오용. */
    fun buildStaticDocument(pageCount: Int): Document {
        val pages = (1..pageCount).map { page(paragraph("page$it")) }
        return Document(id = DocumentId.generate(), pages = pages, metadata = null)
    }

    /**
     * 1 페이지(margins 0) + [ShapeElement] RECTANGLE 1 개로 구성된 정적 문서 — element 트리거
     * (release 시점 IME 세션 비활성화, editor Spec §18.8) 가드 전용 fixture
     * ([ResolveHitPageOutRealResolverTest] `shapeAt` 헬퍼와 동형 구성). 요소는 페이지 경계·핸들
     * 영역과 겹치지 않도록 안쪽에 여유를 두고 배치한다(좌 100px·상 200px, 150×150px, 페이지
     * 400×900px 안). [ShapeFixture.elementCenterPageLocalPx] 는 이 요소 body 중앙의 페이지-local
     * px 좌표다 — 호출측이 [contentAnchorRootX]/[contentAnchorRootY] 를 더해 root 좌표로 사상한다.
     */
    fun buildStaticDocumentWithShape(): ShapeFixture {
        val shapeId = ElementId.generate()
        val leftPx = 100L
        val topPx = 200L
        val rightPx = 250L
        val bottomPx = 350L
        val bounds = RectEMU(
            left = leftPx * EMU_PER_PX,
            top = topPx * EMU_PER_PX,
            right = rightPx * EMU_PER_PX,
            bottom = bottomPx * EMU_PER_PX
        )
        val shape = ShapeElement(
            id = shapeId,
            bounds = bounds,
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(bounds.left, bounds.top), PointEMU(bounds.right, bounds.bottom))
            ),
            style = ShapeStyle.DEFAULT
        )
        val singlePage = PermanentPage(
            id = PageId.generate(),
            pageSettings = pageSettings,
            overlays = listOf(shape),
            flow = TextFlow(listOf(paragraph("page1"))),
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(singlePage), metadata = null)
        val centerPx = Offset((leftPx + rightPx) / 2f, (topPx + bottomPx) / 2f)
        return ShapeFixture(document, shapeId, centerPx)
    }

    data class ShapeFixture(
        val document: Document,
        val shapeId: ElementId,
        val elementCenterPageLocalPx: Offset
    )

    /**
     * [buildStaticDocumentWithShape] 의 image 갈래 — 같은 기하(좌 100px·상 200px, 150×150px)에
     * [ImageElement] 1 개를 둔다. 원본은 디코딩되지 않는 테스트 바이트(`testMedia` 기본값)이고 LOD 는
     * `Undecodable` 이라 렌더는 placeholder 로 떨어지지만, 선택·grab 히트테스트는 `bounds` 만 보므로 element 트리거 가드의
     * image 갈래(`selectedImageId` 기반 release 관측)를 실호스팅으로 재는 데 충분하다.
     */
    fun buildStaticDocumentWithImage(): ImageFixture {
        val imageId = ElementId.generate()
        val leftPx = 100L
        val topPx = 200L
        val rightPx = 250L
        val bottomPx = 350L
        val image = testImage(
            id = imageId,
            bounds = RectEMU(
                left = leftPx * EMU_PER_PX,
                top = topPx * EMU_PER_PX,
                right = rightPx * EMU_PER_PX,
                bottom = bottomPx * EMU_PER_PX
            ),
            zOrder = 0,
            media = testMedia("media/ime-session-trigger-guard.png"),
            mimeType = "image/png"
        )
        val singlePage = PermanentPage(
            id = PageId.generate(),
            pageSettings = pageSettings,
            overlays = listOf(image),
            flow = TextFlow(listOf(paragraph("page1"))),
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(singlePage), metadata = null)
        val centerPx = Offset((leftPx + rightPx) / 2f, (topPx + bottomPx) / 2f)
        return ImageFixture(document, imageId, centerPx)
    }

    data class ImageFixture(
        val document: Document,
        val imageId: ElementId,
        val elementCenterPageLocalPx: Offset
    )

    /**
     * [pageSettings] 와 동일 폭·margin 이나 높이만 [heightPx] 로 바꾼 [PageSettings] — 이종 높이
     * fixture 전용. 균일 높이 페이지는 [pageSettings] 를 그대로 쓴다(무수정).
     */
    private fun pageSettingsWithHeight(heightPx: Float): PageSettings = pageSettings.copy(
        pageSize = pageSettings.pageSize.copy(heightEmu = heightPx.toLong() * EMU_PER_PX)
    )

    private fun pageWithHeight(heightPx: Float, vararg paragraphs: Paragraph): PermanentPage = PermanentPage(
        id = PageId.generate(),
        pageSettings = pageSettingsWithHeight(heightPx),
        overlays = emptyList(),
        flow = TextFlow(paragraphs.toList()),
        ephemeralPageIds = emptyList()
    )

    /**
     * N 개 단일-단락 [PermanentPage] 로 구성된 정적 문서 — 각 페이지 높이를 [pageHeightsPx] 로
     * 개별 지정한다(px, [DPI] 기준 EMU 환산, 폭은 [PAGE_WIDTH_PX] 공통 고정). 이종 높이 fixture
     * 전용 — 균일 높이 시나리오는 [buildStaticDocument] 를 그대로 쓴다(무수정).
     */
    fun buildDocumentWithPageHeights(vararg pageHeightsPx: Float): Document {
        val pages = pageHeightsPx.mapIndexed { index, heightPx ->
            pageWithHeight(heightPx, paragraph("page${index + 1}"))
        }
        return Document(id = DocumentId.generate(), pages = pages, metadata = null)
    }

    /**
     * [pageSettings] 와 동일 폭·높이이나 하단 여백만 [bottomMarginPx] 로 바꾼 [PageSettings] —
     * 페이지 안 contentArea 밖(하단 여백 띠) tap fixture 전용([pageSettingsWithHeight] 동형).
     * 균일 여백(0) 페이지는 [pageSettings] 를 그대로 쓴다(무수정).
     */
    private fun pageSettingsWithBottomMargin(bottomMarginPx: Float): PageSettings = pageSettings.copy(
        margins = pageSettings.margins.copy(bottom = bottomMarginPx.toLong() * EMU_PER_PX)
    )

    private fun pageWithBottomMargin(bottomMarginPx: Float, vararg paragraphs: Paragraph): PermanentPage = PermanentPage(
        id = PageId.generate(),
        pageSettings = pageSettingsWithBottomMargin(bottomMarginPx),
        overlays = emptyList(),
        flow = TextFlow(paragraphs.toList()),
        ephemeralPageIds = emptyList()
    )

    /**
     * [pageCount] 개 단일-단락 [PermanentPage] 로 구성된 정적 문서 — 각 페이지 하단에
     * [bottomMarginPx] 여백을 둔다(contentArea 가 페이지 하단에 못 미쳐, 그 띠 안 tap 이
     * 페이지 히트는 성립하되 텍스트로는 해상되지 않는다).
     */
    fun buildStaticDocumentWithBottomMargin(pageCount: Int, bottomMarginPx: Float): Document {
        val pages = (1..pageCount).map { pageWithBottomMargin(bottomMarginPx, paragraph("page$it")) }
        return Document(id = DocumentId.generate(), pages = pages, metadata = null)
    }

    /**
     * [buildOverflowingDocument] 와 동형(단락 수 [OVERFLOW_PARAGRAPH_COUNT], 오버플로 자식
     * 강제)이나 하단에 [bottomMarginPx] 여백을 둔다 — 오버플로 뒤 자식 페이지에서도 하단 여백
     * 띠 tap 이 성립함을 확인하는 fixture 전용.
     */
    fun buildOverflowingDocumentWithBottomMargin(bottomMarginPx: Float): Document {
        val paragraphs = (1..OVERFLOW_PARAGRAPH_COUNT).map { paragraph("line$it") }
        val singlePage = pageWithBottomMargin(bottomMarginPx, *paragraphs.toTypedArray())
        return Document(id = DocumentId.generate(), pages = listOf(singlePage), metadata = null)
    }

    /**
     * 2-페이지 문서 + 성장 [Cursor] — [com.starpiece.docunote.domain.editor.EditorCommand.SplitPageAtCursor]
     * 1 회 dispatch 로 3-페이지로 성장한다(텍스트 측정 비의존, `EditorInputLayer` 의 `pointerInput` key 는
     * 바뀌지 않는다).
     *
     * page1 은 2 개 단락(`P1A`/`P1B`)을 가지며 [growthCursor] 를 `P1A` 끝(paragraph 경계, `charOffset
     * == paragraphLength`)에 둔다 — `executeSplitPageAtCursor` 의 "paragraph 끝" 분기가
     * `splitParaIndex = cursorParaIndexInAnchor + 1 = 1` 을 산출해 anchor(page1, [P1A,P1B])를
     * `[P1A]`(page1 id 승계) / `[P1B]`(신규 PermanentPage) 로 split 한다 — split 으로 생기는 신규
     * PermanentPage 도 anchor 의 [pageSettings] 를 그대로 승계하므로 3 페이지 모두 동일 기하다.
     */
    fun buildGrowableDocument(): GrowableFixture {
        val page0 = page(paragraph("page0"))
        val p1a = paragraph("P1A")
        val p1b = paragraph("P1B")
        val page1 = page(p1a, p1b)
        val document = Document(id = DocumentId.generate(), pages = listOf(page0, page1), metadata = null)
        val growthCursor = Cursor(paragraphId = p1a.id, charOffset = p1a.textLength())
        return GrowableFixture(document, growthCursor)
    }

    data class GrowableFixture(val document: Document, val growthCursor: Cursor)

    /**
     * [buildGrowableDocument] 와 동형이나 **split 대상이 page0(항상 viewport 최상단, pan 불필요)**
     * 이다 — 성장 페이지 탭 → 커서 가드가 [buildGrowableDocument] 를 그대로 쓰면, 신규 page 가
     * page1 자리(뒤쪽)에 생겨 pan 으로만 도달 가능해 pan 도달 범위 가드의 stale clamp 증상과
     * 뒤섞인다(pan 도달 범위 오라클이 탭 → 커서 오라클을 대신하지 못한다). page0 을 split 대상으로
     * 두면 신규 page(`P0B`) 의 content 범위(`[PAGE_HEIGHT_PX, 2×PAGE_HEIGHT_PX)`)의 위쪽 일부가
     * 초기 fit 배치(첫 page 세로 중앙)만으로 이미 화면 안에 들어와 — pan 을 전혀 거치지 않고
     * hit-test staleness 만 단독으로 관측할 수 있다.
     *
     * page1(`plainPage`) 은 성장과 무관한 고정 anchor — growth 이후 cursor 를 그 페이지로
     * 명시 리셋해([Cursor] 재구성), split 이 자동으로 부여하는 cursor(editor Spec §8.4.3, `P0B` 로 자동
     * 이동)와 탭이 실제로 부여하는 cursor 를 구별한다(vacuous 매치 차단).
     */
    fun buildFrontSplitGrowableDocument(): FrontSplitGrowableFixture {
        val p0a = paragraph("P0A")
        val p0b = paragraph("P0B")
        val page0 = page(p0a, p0b)
        val plainPage = page(paragraph("page1"))
        val document = Document(id = DocumentId.generate(), pages = listOf(page0, plainPage), metadata = null)
        val growthCursor = Cursor(paragraphId = p0a.id, charOffset = p0a.textLength())
        val resetCursor = Cursor(paragraphId = plainPage.flow.paragraphs.first().id, charOffset = 0)
        return FrontSplitGrowableFixture(document, growthCursor, resetCursor)
    }

    data class FrontSplitGrowableFixture(
        val document: Document,
        val growthCursor: Cursor,
        val resetCursor: Cursor
    )

    /**
     * 3-페이지 문서 — [EditorCommand.DeletePage][com.starpiece.docunote.domain.editor.EditorCommand.DeletePage]
     * 1 회 dispatch 로 2-페이지로 축소한다 — [GrowthPageTapCursorGuardTest] 가 `SplitPageAtCursor`
     * 대신 `DeletePage` 를 구동기로 쓰는 fixture.
     *
     * `[page0(P0A), victim(Victim), page1(P1A)]` 순서로 배치한다. [victimCursor] 는 `victim` 의
     * 유일 문단을 가리킨다 — 커서가 지워지는 `victim` 안이라 `DeletePage(victim)` 뒤 커서가 승계
     * 페이지로 옮겨진다. `victim` 삭제(무자식 단순 제거) 후 `page1` 은 자기 id 를 유지한 채
     * `victim` 이 차지하던 content 범위(`[PAGE_HEIGHT_PX, 2×PAGE_HEIGHT_PX)`)로 슬라이드한다 —
     * 이 위치 이동이 [buildFrontSplitGrowableDocument] 의 성장 축과 대칭인 축소 축(shrink)이다.
     *
     * 커서가 지워지는 페이지 안에 있으면 `DeletePage` 가 삭제 직후 커서를 승계 페이지(`page1`) 첫
     * 문단으로 옮기므로(이 fixture 가 그 경우 — [EditorEngineImpl] `executeDeletePagePermanent`), [resetCursor](`page0` 소속)로 명시
     * 리셋해야 vacuous 매치를 차단할 수 있다 — [buildFrontSplitGrowableDocument] 의 "커서
     * vacuous 매치 차단" 과 같은 방식.
     */
    fun buildFrontDeleteShrinkableDocument(): FrontDeleteShrinkableFixture {
        val p0a = paragraph("P0A")
        val page0 = page(p0a)
        val victimParagraph = paragraph("Victim")
        val victim = page(victimParagraph)
        val p1a = paragraph("P1A")
        val page1 = page(p1a)
        val document = Document(id = DocumentId.generate(), pages = listOf(page0, victim, page1), metadata = null)
        val victimCursor = Cursor(paragraphId = victimParagraph.id, charOffset = 0)
        val resetCursor = Cursor(paragraphId = p0a.id, charOffset = 0)
        return FrontDeleteShrinkableFixture(document, victimCursor, resetCursor)
    }

    data class FrontDeleteShrinkableFixture(
        val document: Document,
        val victimCursor: Cursor,
        val resetCursor: Cursor
    )

    /**
     * 1 페이지, 짧은 단락 [OVERFLOW_PARAGRAPH_COUNT]개(각 1줄)로 [pageSettings] 의 900px 높이를
     * 반드시 초과해 오버플로 자식([EphemeralPage]) 을 생성하는 문서 — [CaretFollowScrollGuardTest]
     * 포인터 배치 제외 leg(L9) 전용.
     *
     * 단일 거대 단락의 word-wrap 대신 짧은 단락 다수(단락 경계 줄바꿈, [page] 의 vararg 그대로)로
     * 구성한다 — 정적 로드 시점(`EditorDependencies` scoped factory 의 `layoutEngine
     * .layoutDocument`, [buildStaticDocument] 와 동일 경로) 의 실 Robolectric 텍스트 측정 하에서
     * word-wrap 기반 오버플로는 실측으로 성립하지 않았다(전제가 늘 실패). 단락 경계 줄바꿈은
     * word-wrap 계산 없이 줄 수를 그대로 보장한다(텍스트 측정 비의존 원리는 [buildGrowableDocument]
     * 와 같다) — [OVERFLOW_PARAGRAPH_COUNT](60)는 [CaretFollowScrollGuardTest]
     * 의 L6/L7 이 `InsertText` 개행 60회로 2 페이지(1800px)를 3 페이지로 성장시키는 것과 동일
     * 크기로, 단일 페이지(900px)를 넘기기에 충분한 여유를 둔다. 정확한 자식 수는 실 라인 높이에
     * 의존하므로 호출측이 `ephemeralPageIds.isNotEmpty()` 전제 단언으로 오버플로 성립을 스스로
     * 확인한다 — 이 fixture 는 강제만 하고 자식 수를 약속하지 않는다.
     */
    fun buildOverflowingDocument(): Document {
        val paragraphs = (1..OVERFLOW_PARAGRAPH_COUNT).map { paragraph("line$it") }
        val singlePage = page(*paragraphs.toTypedArray())
        return Document(id = DocumentId.generate(), pages = listOf(singlePage), metadata = null)
    }

    /**
     * [buildOverflowingDocument] 의 단락 수 — [CaretFollowScrollGuardTest] L6/L7 이 `InsertText`
     * 개행 60회로 성장시키는 폭과 동일 크기.
     */
    private const val OVERFLOW_PARAGRAPH_COUNT: Int = 60

    // ============================================================
    // Koin 조립 — EditorInsetSingleCountGuardTest 동형 (조립 경계 상단 KDoc 참조)
    // ============================================================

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

    private class FakeFileManager : FileManager {
        override suspend fun writeAtomic(path: String, writer: (OutputStream) -> Unit) = Unit
        override suspend fun <T> readFile(path: String, reader: (File) -> T): T = reader(File(path))
        override suspend fun deleteFile(path: String) = Unit
        override suspend fun fileExists(path: String): Boolean = true
    }

    /** JSON decode 0회 — 항상 [document] 를 그대로 반환한다([EditorInsetSingleCountGuardTest] 동형 사유). */
    private class FakeDocumentSerializer(private val document: Document) : DocumentSerializer {
        override fun serialize(document: Document, origins: BodyOrigins, output: OutputStream) = Unit
        override fun open(file: File, mode: OpenMode): OpenedDocument = OpenedDocument(document, TestBodies.store)
    }

    /**
     * 직전 [startTestKoin] 호출이 남긴 `applicationScope` — 다음 호출 시작 시점에 취소해
     * coroutine 라이프사이클을 테스트 경계에 맞춘다(아래 "테스트 간 coroutine 위생" 참조).
     */
    private var previousApplicationScope: CoroutineScope? = null

    /**
     * 실 Koin 그래프를 [document] 를 반환하는 fixture 로 기동한다(테스트 `@Before` 대체 진입점).
     *
     * # 테스트 간 coroutine 위생
     *
     * [stopKoin] 은 DI 컨테이너만 닫고, `single<CoroutineScope>` 이 반환한 순수 [CoroutineScope]
     * 객체(그 `SupervisorJob` 산하 실행 중 coroutine)는 자동으로 취소되지 않는다.
     * [previousApplicationScope] 를 다음 호출 시작 시점에 명시 취소해 이 누수를 막는다. 같은 JVM
     * 에서 호스트 테스트를 잇달아 실행할 때의 `org.koin.core.error.ClosedScopeException` 은 이
     * 취소와 별개다 — `koin-compose` 기본값 캐시가 닫힌 Koin 의 root scope 를 건네는 탓이고,
     * [hostEditor] 가 [KoinContext] 로 감싸 막는다([hostEditor] KDoc 참조).
     */
    fun startTestKoin(document: Document) {
        previousApplicationScope?.cancel()
        try {
            stopKoin()
        } catch (e: Exception) {
            // DocunoteApplication.onCreate 자동 startKoin 이 아직 없는 경우 — 무시.
        }
        val item = LibraryItem(
            id = ITEM_ID,
            displayName = "page-nav-guard",
            sourceUri = "/dev/null/page-nav-guard.dnote",
            createdAt = 0L,
            modifiedAt = 0L,
        )
        val edgeModule = module {
            single<LibraryRepository> { FakeLibraryRepository(item) }
            single<FileManager> { FakeFileManager() }
            single<DocumentSerializer> { FakeDocumentSerializer(document) }
            single<CoroutineScope>(named("applicationScope")) {
                CoroutineScope(SupervisorJob() + Dispatchers.Unconfined).also { previousApplicationScope = it }
            }
        }
        startKoin {
            androidContext(ApplicationProvider.getApplicationContext())
            modules(dataModule, domainModule, presentationModule, viewModelModule, edgeModule)
        }
    }

    /**
     * 실 [EditorScreenHost] 를 호스팅하고 [PageThumbnailPanelTestTags.PANEL] 노드 등장(=실 EditorScreen
     * 진입 완료)을 대기한다. 테스트가 소유한 [ViewModelStore] 를 [LocalViewModelStoreOwner] 로 주입해
     * `koinViewModel` 이 그 store 에서 resolve 하도록 만든다 — [resolveEditorViewModel] 이 동일 store 에서
     * "그 인스턴스" 를 되찾는 전제(프로덕션 그래프를 우회하지 않는다).
     *
     * # 왜 [KoinContext] 로 감싸는가 — JVM-static 기본값 캐시 우회
     *
     * `koin-compose` 의 `LocalKoinScope`/`LocalKoinApplication` 은 `compositionLocalOf` 로 선언돼
     * 있어(실측: `org.koin.compose.KoinApplicationKt.<clinit>` 의 `compositionLocalOf$default` 호출),
     * 아무도 provide 하지 않으면 Compose 가 그 **기본값 람다를 JVM 당 1 회만 계산해 static
     * `LazyValueHolder` 에 캐시**한다. 기본값은 `GlobalContext.get()` 의 root scope 이므로, 같은
     * JVM worker 에서 두 번째 이후로 실행되는 호스트 테스트는 [startTestKoin] 이 [stopKoin] 으로
     * 이미 닫아버린 첫 Koin 의 `_root_` scope 를 계속 건네받아 `koinViewModel()` 호출 지점에서
     * `ClosedScopeException` 으로 터진다(테스트 클래스 단독 실행은 JVM 이 매번 새로 떠서 GREEN —
     * 실행 순서에만 의존하는 위양성의 정체다).
     *
     * [KoinContext] 는 `LocalKoinApplication provides koin` + `LocalKoinScope provides
     * koin.scopeRegistry.rootScope` 를 명시 provide 하므로(실측: 같은 클래스의 `KoinContext` 본문),
     * 기본값 홀더를 아예 조회하지 않는다 — 매 컴포지션이 **현재 살아있는** Koin 의 root scope 를
     * 받는다. 프로덕션은 `DocunoteApplication` 이 [startKoin] 을 1 회만 호출하고 stop 하지 않으므로
     * 이 캐시가 문제되지 않는다(테스트 하네스 고유 문제이며, 프로덕션 조립 경계는 불변이다).
     *
     * @param clipboardHost `LocalTextClipboardHost` 로 provide 할 [TextClipboardHost]. 기본값은
     * fail-fast 한 `FailingTextClipboardHost` 이므로, 클립보드 액션(Cut/Copy/Paste/Delete)을
     * 관측하는 테스트는 `RecordingTextClipboardHost` 를 주입해야 한다.
     * @param lifecycleOwner non-null 이면 `LocalLifecycleOwner` 로 provide 한다(기본 null — 넘기지
     * 않으면 provide 하지 않는다). `ON_PAUSE` 등 lifecycle 이벤트를 hosted 로 구동하려는 호출부가 쓴다.
     * @param viewCapture non-null 이면 조립 root [View] 를 컴포지션 시점에 넘겨받는다(기본 null —
     * 넘기지 않으면 넘겨받지 않는다). `ViewCompat.dispatchApplyWindowInsets` 로 WindowInsets(예: IME)를
     * 주입하려는 호출부(`CaretFollowScrollGuardTest` L14)가 쓴다. 파라미터 순서는 호출 형태들이
     * 함께 성립하도록 고정한다 — `clipboardHost` 는 위치 인자로 넘기는 호출부
     * (`TextContextMenuEndToEndGuardTest`)가 있어 2번째여야 하고, `viewCapture` 는 trailing lambda
     * 로 넘기는 호출부(`CaretFollowScrollGuardTest` L14)가 있어 마지막이어야 한다 — `lifecycleOwner`
     * 는 그 사이 3번째, `onNavigateUp` 은 4번째에 둔다.
     * @param onNavigateUp [EditorScreenHost] 의 위로 이동 콜백(기본 무동작).
     * @param viewportWriteObserver 편집 캔버스의 뷰포트 기록 수신자(기본 = 프로덕션 DEBUG 로그 sink). writer 기록을 단언하는 가드가
     *   기록 수집기를 넘긴다.
     *   편집 화면 이탈(앱 바 뒤로가기 등)의 발생 횟수를 관측하려는 호출부가 카운터를 넘긴다.
     */
    fun hostEditor(
        composeTestRule: ComposeContentTestRule,
        clipboardHost: TextClipboardHost = FailingTextClipboardHost,
        lifecycleOwner: LifecycleOwner? = null,
        onNavigateUp: () -> Unit = {},
        viewportWriteObserver: ViewportWriteObserver = DebugLogViewportWriteObserver,
        viewCapture: ((View) -> Unit)? = null,
    ): ViewModelStore {
        val store = ViewModelStore()
        val owner = object : ViewModelStoreOwner {
            override val viewModelStore: ViewModelStore = store
        }
        val koin = GlobalContext.get()
        composeTestRule.setContent {
            KoinContext(context = koin) {
                if (viewCapture != null) {
                    viewCapture(LocalView.current)
                }
                CompositionLocalProvider(
                    LocalViewModelStoreOwner provides owner,
                    LocalTextClipboardHost provides clipboardHost,
                    // 가장자리 자동 스크롤 tick 의 Δt 시각 — 가상 시계(`mainClock`) 축. compose-ui-test
                    //   InputDispatcher 가 이벤트 시각을 이 축으로 찍으므로 tick 과 move 가 같은 축이 된다
                    //   (기본값 Robolectric SystemClock 은 mainClock 과 함께 전진하지 않는다).
                    LocalUptimeClock provides { composeTestRule.mainClock.currentTime },
                    LocalViewportWriteObserver provides viewportWriteObserver,
                ) {
                    if (lifecycleOwner != null) {
                        CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
                            EditorScreenHost(itemId = ITEM_ID, onNavigateUp = onNavigateUp)
                        }
                    } else {
                        EditorScreenHost(itemId = ITEM_ID, onNavigateUp = onNavigateUp)
                    }
                }
            }
        }
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.onAllNodesWithTag(PageThumbnailPanelTestTags.PANEL)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.waitForIdle()
        return store
    }

    /**
     * [hostEditor] 가 준 [store] 안에서 [EditorScreenHost] 가 `koinViewModel` 로 생성한 그 [EditorViewModel]
     * 인스턴스를 되찾는다(새 ViewModel 을 직접 만들지 않는다 — 프로덕션 그래프를 우회하지 않는다). [store] 는 `EditorScreen` 이
     * hoist 하는 [ShapeViewModel][com.starpiece.docunote.application.viewmodel.ShapeViewModel] /
     * [ImageViewModel][com.starpiece.docunote.application.viewmodel.ImageViewModel] /
     * [HandwritingViewModel][com.starpiece.docunote.application.viewmodel.HandwritingViewModel] 도
     * 동일 store 에서 resolve 하므로(같은 [LocalViewModelStoreOwner]), key 개수가 아니라 타입으로
     * 골라낸다.
     */
    fun resolveEditorViewModel(store: ViewModelStore): EditorViewModel {
        val editorViewModel = store.keys()
            .mapNotNull { key -> store.get(key) as? EditorViewModel }
            .singleOrNull()
        return editorViewModel
            ?: error("ViewModelStore 안 EditorViewModel 을 정확히 1개 찾지 못했다 (keys=${store.keys()})")
    }

    /**
     * viewport rect(root space, px) — [PageThumbnailPanelTestTags.PANEL] bounds(좌·상·하변) +
     * ToolbarPanel `Role.Tab` 노드 최소 left(우변)로 실측한다. TopAppBar 높이·WindowInsets
     * 기본값 등 환경 상수를 하드코딩하지 않는다([EditorInsetSingleCountGuardTest] 우변 측정 기법
     * 재사용 — 그 클래스의 "TabRow 폭 == ToolbarPanel 폭" 전제와 대칭으로, 여기서는 TabRow 좌변이
     * ToolbarPanel(=viewport 우변) 좌변을 대표한다고 전제한다).
     */
    fun measureViewportRect(composeTestRule: ComposeContentTestRule): Rect {
        // density=1.0 전제를 여기서 봉인한다 — 모든 가드가 기하 리터럴을 세우기 전에 반드시
        //   거치는 지점이라, 개별 호출부가 전제 검사를 빠뜨릴 수 없다.
        assertDensityIsOne(composeTestRule)
        val panelBounds = composeTestRule.onNodeWithTag(PageThumbnailPanelTestTags.PANEL)
            .fetchSemanticsNode().boundsInRoot
        val tabNodes = composeTestRule
            .onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
            .fetchSemanticsNodes()
        assertWithMessage("전제 — ToolbarPanel 탭 노드를 찾지 못했다 (viewport 우변 측정 불가)")
            .that(tabNodes).isNotEmpty()
        val viewportLeft = panelBounds.right
        val viewportRight = tabNodes.minOf { it.boundsInRoot.left }
        return Rect(left = viewportLeft, top = panelBounds.top, right = viewportRight, bottom = panelBounds.bottom)
    }

    /**
     * [EditorCanvasTestTags.CONTENT_ANCHOR] 의 화면(root) 상 실제 폭 — 배율 불변/재-fit 판별에
     * 공용으로 쓰는 실측 폭이다. `fetchSemanticsNode().size.width` 는 layout 단계 측정치라 조상
     * `graphicsLayer` 의 draw-time scale(`scaleX`)을 반영하지 않으므로, 좌·우 두 local 점을
     * `localToRoot` 로 사상해 그 차분을 폭으로 쓴다.
     */
    fun contentAnchorWidth(composeTestRule: ComposeContentTestRule): Float {
        val node = composeTestRule.onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR).fetchSemanticsNode()
        val left = node.layoutInfo.coordinates.localToRoot(Offset.Zero)
        val right = node.layoutInfo.coordinates.localToRoot(Offset(node.size.width.toFloat(), 0f))
        return right.x - left.x
    }

    /**
     * [EditorCanvasTestTags.CONTENT_ANCHOR] 좌상단의 화면(root) 상 Y 좌표 — 페이지 seam·캐럿
     * 추종 여부를 실측하는 가드 공용 지점이다.
     */
    fun contentAnchorRootY(composeTestRule: ComposeContentTestRule): Float = composeTestRule
        .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
        .fetchSemanticsNode().layoutInfo.coordinates.localToRoot(Offset.Zero).y

    /**
     * [EditorCanvasTestTags.CONTENT_ANCHOR] 좌상단의 화면(root) 상 X 좌표 — 페이지 사각형 좌변의
     * 실측 root X(페이지 밖 tap 판정 가드가 tap 좌표를 앵커하는 공용 지점). 실호스팅
     * 실측에서 `w1280dp-h1280dp-land-mdpi` + 좌측 패널 120px + 우측 툴바 240px 기하에서 이
     * 값이 예측식(뷰포트 폭 920px, 페이지 폭 400px, center-pivot `offsetX = (400 − 920)/2 = −260`
     * → `120 + 260 = 380`)과 1px 이내로 일치했다 — [contentAnchorRootY] 의 X 대응.
     */
    fun contentAnchorRootX(composeTestRule: ComposeContentTestRule): Float = composeTestRule
        .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
        .fetchSemanticsNode().layoutInfo.coordinates.localToRoot(Offset.Zero).x

    /**
     * 면적이 가장 넓은 `isRoot()` 노드 — 메인 콘텐츠 root. Popup 이 표출된 상태에서는 `isRoot()`
     * 노드가 둘 이상(메인 콘텐츠 root + Popup root 들)이라 `onRoot()` 가 모호해지는데 — 텍스트
     * context 메뉴 Popup, tap-focus 직후 텍스트 필드의 cursor handle Popup(첫 문자 입력 전까지
     * 유지) 이 실측된 예다 — Popup 은 자기 크기만큼만 차지해 면적이 항상 더 작으므로 면적 최대
     * root 로 골라내면 모호성이 사라진다(실측: `Failed to inject touch input` 진단 출력상 메인
     * 콘텐츠 root 만 면적이 viewport 전체와 일치).
     */
    fun mainContentRootNode(composeTestRule: ComposeTestRule): SemanticsNodeInteraction {
        val roots = composeTestRule.onAllNodes(isRoot()).fetchSemanticsNodes()
        val byAreaDesc = roots.sortedByDescending { it.boundsInRoot.width * it.boundsInRoot.height }
        val mainRoot = byAreaDesc.firstOrNull()
            ?: error("전제 — isRoot() 노드를 하나도 찾지 못했다")
        if (byAreaDesc.size > 1) {
            val runnerUpArea = byAreaDesc[1].boundsInRoot.let { it.width * it.height }
            val mainArea = mainRoot.boundsInRoot.let { it.width * it.height }
            assertWithMessage(
                "면적 최대 root 선택이 동률이면 안 된다(면적 동률 시 어느 root 가 뽑힐지 미정) — " +
                    "1위 area=$mainArea, 2위 area=$runnerUpArea"
            ).that(mainArea).isNotEqualTo(runnerUpArea)
        }
        return composeTestRule.onNode(SemanticsMatcher("메인 콘텐츠 root(id=${mainRoot.id})") { it.id == mainRoot.id })
    }

    /**
     * IME 세션을 페이지 안 실 tap 으로 활성화한다(실측 앵커 좌표 — 페이지 사각형 좌변
     * [contentAnchorRootX] + [PAGE_WIDTH_PX]/2, [contentAnchorRootY] + 100). [hostEditor] 직후
     * 진입 세션은 비활성(editor Spec §18.8)이므로, 세션 활성을 전제하는 실호스팅
     * 가드(`TextContextMenuEndToEndGuardTest` E2E-S12/E2E-S14·`CaretViewportTransitionRemountGuardTest`·
     * `CaretFollowScrollGuardTest`)가 필요로 하는 공용 프렐류드다 — 프렐류드 tap 이 커서를
     * 옮기므로, 각 사전조건(dispatch) 은 이 호출 **뒤**에 둔다.
     */
    fun activateImeSessionByPageTap(composeTestRule: ComposeContentTestRule) {
        val touchX = contentAnchorRootX(composeTestRule) + PAGE_WIDTH_PX / 2f
        val touchY = contentAnchorRootY(composeTestRule) + 100f
        composeTestRule.onRoot().performTouchInput { click(Offset(touchX, touchY)) }
        composeTestRule.waitForIdle()
    }

    /**
     * density=1.0 전제를 봉인한다 — 이 하네스의 모든 손계산 리터럴은 페이지 기하를 px 로 고정한
     * [pageSettings]([EMU_PER_PX] = 914_400/[DPI]) 위에 서 있고, 그 EMU→px 환산이 성립하려면
     * 실행 density 가 [DPI] 에 대응하는 1.0 이어야 한다(프로덕션 dpi 는 `ViewModelModule` 이
     * [com.starpiece.docunote.domain.layout.DpiConstants.densityToDpi] 로 density 에서 산출한다).
     *
     * [assertFitScaleIsOne] 은 fit >= 1.0 만 보므로 density 가 바뀌어도 통과할 수 있어 이 전제를
     * 대체하지 못한다 — `@Config` qualifiers 의 `mdpi` 가 바뀌기만 해도 이 하네스를 소비하는 각
     * 가드의 모든 리터럴이 조용히 어긋나므로, 그 전에 크게 실패시킨다.
     */
    fun assertDensityIsOne(composeTestRule: ComposeContentTestRule) {
        val density = composeTestRule.density.density
        assertWithMessage(
            "전제 — 실행 density 가 1.0 이 아니다(density=$density, 그에 대응하는 dpi=" +
                "${DpiConstants.densityToDpi(density)}, 하네스 리터럴이 전제하는 dpi=$DPI) — " +
                "@Config qualifiers 의 mdpi 가 바뀌면 이 하네스의 모든 손계산 리터럴이 무근거가 된다"
        ).that(DpiConstants.densityToDpi(density)).isEqualTo(DPI)
    }

    /**
     * fitScale=1.0 전제를 실측 [viewportRect] 로 자급 검증한다 — `PageSurfaceGeometry.computeContainPlacement`
     * 산식(`widthFit = surfaceW*MARGIN_FACTOR/pageW`, `heightFit = surfaceH*MARGIN_FACTOR/pageH`)을
     * 그대로 재현해 두 축 모두 >= 1.0 인지 확인한다(클래스 KDoc "페이지 기하" 참조). 위반 시 이후
     * 모든 손계산 리터럴이 조용히 어긋나므로, 그 전에 크게 실패시킨다.
     *
     * 여백 비율은 프로덕션 상수 [TransformState.MARGIN_FACTOR] 를 **참조**한다 — 이 값은 오라클이
     * 아니라 전제 검사이므로 독립성 요구 대상이 아니며, 사본을 두면 프로덕션 상수가 바뀔 때 전제
     * 검사만 조용히 어긋난다(리터럴 오라클 값 자체는 각 가드가 손계산으로 유지한다).
     */
    fun assertFitScaleIsOne(viewportRect: Rect, contentWidthPx: Float = PAGE_WIDTH_PX) {
        val marginFactor = TransformState.MARGIN_FACTOR
        val widthFit = viewportRect.width * marginFactor / contentWidthPx
        val heightFit = viewportRect.height * marginFactor / PAGE_HEIGHT_PX
        assertWithMessage(
            "전제 — fitScale=1.0 이 아니다(widthFit=$widthFit, heightFit=$heightFit, " +
                "viewport=${viewportRect.width}x${viewportRect.height}) — 하네스 페이지 기하가 " +
                "실측 viewport 대비 너무 크다"
        ).that(widthFit >= 1.0f && heightFit >= 1.0f).isTrue()
    }

    /**
     * `ViewCompat.dispatchApplyWindowInsets` 로 주입할 [WindowInsetsCompat] 을 조립한다 —
     * ime·systemBars 인셋 주입 호출부(`WindowInsetsInjectionProbeTest`·`EditorInsetSingleCountGuardTest`·
     * `CaretFollowScrollGuardTest` 등)가 각자 인라인 `WindowInsetsCompat.Builder` 를 두지 않고 이 한 곳을 쓴다.
     *
     * 계약(호출부가 이 문면에 기대는 의미론):
     * - `bottomPx == 0 ∧ !plantImeAtZero`(기본값) 면 ime 타입을 **아예 심지 않는다**
     *   ([EditorInsetSingleCountGuardTest] 가 기대는 의미론 — "0 이면 ime 를 아예 심지 않는다").
     * - `bottomPx != 0` 이면 bottom 인셋 `Insets.of(0, 0, 0, bottomPx)` 를 심고
     *   `setVisible(ime(), true)` 를 함께 심는다(키보드 표출 프레임 시뮬레이션).
     * - `plantImeAtZero == true` 면(`bottomPx` 와 무관하게) bottom 0 인셋과
     *   `setVisible(ime(), false)` 를 **명시 주입**한다 — "심지 않음" 과 "0 을 명시 주입"은
     *   플랫폼 Builder 의 타입별 기본 가시성이 앱 통제 밖이라 구분해야 하며, 하강 에지(키보드
     *   표출→비표출) leg 전용 축이다.
     * - `systemBars == true` 면 statusBars top=40px · navigationBars 좌 10 · 우 20 · 하 30px 4변을
     *   함께 심는다(`EditorInsetSingleCountGuardTest` 가 기대는 리터럴).
     */
    fun imeInsets(
        bottomPx: Int = 0,
        plantImeAtZero: Boolean = false,
        systemBars: Boolean = false,
    ): WindowInsetsCompat {
        val builder = WindowInsetsCompat.Builder()
        if (systemBars) {
            builder
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, 40, 0, 0))
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(10, 0, 20, 30))
        }
        when {
            bottomPx != 0 -> builder
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, bottomPx))
                .setVisible(WindowInsetsCompat.Type.ime(), true)
            plantImeAtZero -> builder
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, 0))
                .setVisible(WindowInsetsCompat.Type.ime(), false)
        }
        return builder.build()
    }

    /**
     * focus 를 쥔 텍스트 필드(`EditableText` semantics 보유 — readOnly 여부와 무관하게
     * `BasicTextField` 가 항상 방출) 가 정확히 1개임을 고정하고 그 노드를 돌려준다. 문서 context
     * 메뉴 골격은 항목을 키 focus 탐색에서 빼(`AnchoredContextMenuPopup`) 메뉴가 떠 있어도 항목이
     * 별도 focus 소유자로 함께 잡히지 않는다. 그래도 `EditableText` 필터를 방어적으로 유지한다 —
     * `isFocused()` 단독 계수는 이 배제가 다시 무너지는 회귀를 텍스트 필드와 구분하지 못하고 섞어
     * 세우므로, 어느 노드가 focus 를 쥐었는지까지 짚어야 그 회귀를 특정할 수 있다. focus 상실
     * 회귀(0개)는 그대로 실패한다.
     *
     * 세션 오라클을 이 하네스 한 벌로 두어 [ImeSessionTriggerGuardTest] 등 소비 테스트가 함께 쓴다 —
     * 복제본이 늘면 한 벌의 드리프트가 그 파일만 조용히 vacuous 로 만든다.
     */
    fun focusedTextFieldNode(composeTestRule: ComposeTestRule, message: String): SemanticsNode {
        val focusedFields = composeTestRule
            .onAllNodes(isFocused() and SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText))
            .fetchSemanticsNodes()
        assertWithMessage(
            "$message — focus 를 쥔 텍스트 필드가 정확히 1개여야 한다(focus 상실 회귀 의심, 실측 ${focusedFields.size}개)"
        ).that(focusedFields).hasSize(1)
        return focusedFields.single()
    }

    /** IME 세션이 활성(focus 필드가 `SetText` 액션을 가짐)임을 단언한다. [focusedTextFieldNode] 참조. */
    fun assertSessionActive(composeTestRule: ComposeTestRule, message: String) {
        val field = focusedTextFieldNode(composeTestRule, message)
        assertWithMessage("$message — focus 소유 IME 필드가 SetText 액션을 갖지 않는다(세션 비활성)")
            .that(hasSetTextAction().matches(field)).isTrue()
    }

    /** IME 세션이 비활성(focus 필드가 `SetText` 액션을 갖지 않음)임을 단언한다. [focusedTextFieldNode] 참조. */
    fun assertSessionInactive(composeTestRule: ComposeTestRule, message: String) {
        val field = focusedTextFieldNode(composeTestRule, message)
        assertWithMessage("$message — focus 소유 IME 필드가 SetText 액션을 갖는다(세션 활성)")
            .that(hasSetTextAction().matches(field)).isFalse()
    }

    /**
     * 문서 IME 캐리어 필드(`EditorScreen` 의 `readOnly = !imeSessionActive` invisible
     * `BasicTextField`)를 focus 여부와 무관하게 지목한다 — `.size(1.dp).alpha(0f)` 로 고정된
     * 1x1px 노드라는 물리 치수로 유일 식별한다.
     *
     * [focusedTextFieldNode] 계열이 쓸 수 없는 국면 전용이다: **문서가 아닌 편집형 필드**(색상
     * HEX·여백 mm)가 focus 를 쥐고 있으면 "focus 를 쥔 EditableText 필드가 정확히 1개" 라는
     * 전제가 그 필드 쪽으로 옮겨가 문서 세션을 판정할 수 없다. 그 순간의 세션 판정은 캐리어
     * 자신의 `SetText` 액션 유무로 직접 잰다.
     *
     * 세션 오라클을 이 하네스 한 벌로 두어 [ImeSessionColorSurfaceGuardTest] 등 소비 테스트가 함께
     * 쓴다 — 판정 규칙이 갈린 사본이 늘면 그 파일만 조용히 드리프트한다.
     * 1x1px 전제가 깨지면 `singleOrNull` 이 null 을 돌려 침묵이 아니라 RED 로 터진다.
     */
    fun documentImeCarrierNode(composeTestRule: ComposeTestRule): SemanticsNode {
        val editableFields = composeTestRule
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText))
            .fetchSemanticsNodes()
        val carrier = editableFields.singleOrNull { it.size.width <= 2 && it.size.height <= 2 }
        assertWithMessage(
            "EditableText 보유 노드 중 1x1px 문서 IME 캐리어 필드를 정확히 1개 찾지 못했다" +
                "(전체 실측 ${editableFields.size}개, 크기=${editableFields.map { it.size }}) —" +
                " 캐리어 지목이 깨졌다"
        ).that(carrier).isNotNull()
        return carrier!!
    }

    /**
     * 다른 편집형 필드가 focus 를 쥔 국면에서 **문서** 세션이 비활성임을 단언한다.
     * [documentImeCarrierNode] 의 `SetText` 부재로 판정하므로 focus 소유자가 누구든 무관하다.
     */
    fun assertDocumentSessionInactiveIgnoringOtherFocus(composeTestRule: ComposeTestRule, message: String) {
        val carrier = documentImeCarrierNode(composeTestRule)
        assertWithMessage("$message — 문서 IME 캐리어 필드가 SetText 액션을 갖는다(세션 활성)")
            .that(hasSetTextAction().matches(carrier)).isFalse()
    }
}
