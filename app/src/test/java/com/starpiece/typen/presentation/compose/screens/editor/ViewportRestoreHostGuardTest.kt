package com.starpiece.typen.presentation.compose.screens.editor

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.application.autosave.SavingState
import com.starpiece.typen.application.library.ViewportAnchorController
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.viewport.ViewportAnchor
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.library.fixtures.InMemoryViewportAnchorStore
import com.starpiece.typen.domain.library.repository.ViewportAnchorStore
import com.starpiece.typen.presentation.compose.screens.PageThumbnailPanelTestTags
import com.starpiece.typen.presentation.compose.screens.layers.LocalUptimeClock
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 편집 진입 호스트([EditorScreenHost]) 의 뷰포트 앵커 읽기·기록 결선을 실
 * [EditorScreenHost] 호스팅 위에서 봉인한다.
 *
 * [PageNavigationGuardHarness] 가 조립하는 실 Koin 그래프(`dataModule`/`domainModule`/
 * `presentationModule`/`viewModelModule`) 위에, [ViewportAnchorStore] 하나만 [Koin.loadModules]
 * (기본 `allowOverride = true`)로 [InMemoryViewportAnchorStore] 로 덮는다 — 하네스가 결선하는
 * 실 사이드카 저장소([com.starpiece.typen.data.library.SidecarViewportAnchorStore])는 하네스의
 * 가짜 파일 연산(쓰기를 버리는 `FakeFileManager`) 위에서 관측 불가능하기 때문이다.
 * [ViewportAnchorController] 는 그대로 실물이며 `applicationScope` 가 `Dispatchers.Unconfined`
 * 라(하네스 KDoc 참조) [ViewportAnchorController.record] 의 영속 시도가 `waitForIdle` 안에서
 * 즉시 완결된다.
 *
 * [hostDetachableEditor] 는 [PageNavigationGuardHarness.hostEditor] 와 같은 조립 경계를
 * `attached` 로 여닫을 수 있게 재구성한 것이다(하네스 파일 자체는 고치지 않는다 — 선례 규율은
 * 클래스 KDoc "조립 경계" 참조). `attached` 를 false 로 내리면 [EditorScreenHost] 서브트리
 * 전체가 컴포지션에서 빠져 그 안의 이탈 캡처 효과(`ON_PAUSE`·`onDispose`)가 발화하고, 다시
 * true 로 올리면 같은 [ViewModelStore] 위에 새 컴포지션이 얹혀(재생성 경로와 동형 — production
 * 의 config change 재생성이 ViewModelStore 를 보존하는 것과 같다) [EditorScreenHost] 의
 * `produceState` 가 처음부터 다시 실행된다.
 *
 * @see PageNavigationGuardHarness
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
class ViewportRestoreHostGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /** [ViewportAnchorStore] 를 메모리 픽스처로 덮고 그 인스턴스를 돌려준다 — 반드시 [PageNavigationGuardHarness.startTestKoin] 뒤에 호출한다. */
    private fun overrideAnchorStore(): InMemoryViewportAnchorStore {
        val store = InMemoryViewportAnchorStore()
        GlobalContext.get().loadModules(
            listOf(module { single<ViewportAnchorStore> { store } })
        )
        return store
    }

    /** [PageNavigationGuardHarness.hostEditor] 와 동일 조립을 `attached` 로 여닫을 수 있게 재구성한다. */
    private fun hostDetachableEditor(attached: MutableState<Boolean>): ViewModelStore {
        val vmStore = ViewModelStore()
        val owner = object : ViewModelStoreOwner {
            override val viewModelStore: ViewModelStore = vmStore
        }
        val koin = GlobalContext.get()
        composeTestRule.setContent {
            org.koin.compose.KoinContext(context = koin) {
                CompositionLocalProvider(
                    LocalViewModelStoreOwner provides owner,
                    LocalTextClipboardHost provides FailingTextClipboardHost,
                    LocalElementClipMarker provides InertElementClipMarker,
                    LocalUptimeClock provides { composeTestRule.mainClock.currentTime },
                ) {
                    if (attached.value) {
                        EditorScreenHost(itemId = PageNavigationGuardHarness.ITEM_ID, onNavigateUp = {})
                    }
                }
            }
        }
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.onAllNodesWithTag(PageThumbnailPanelTestTags.PANEL)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.waitForIdle()
        return vmStore
    }

    @Test
    fun `저장된 앵커가 있으면 첫 진입 화면 중앙에 그 지점이 온다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(pageCount = 5)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = overrideAnchorStore()

        val anchorPageIndex = 2
        // 앵커 content Y = page 2 원점 2 × (900 + 페이지 사이 간격 9.448819) + page-local 450.
        val anchorContentYPx =
            anchorPageIndex * (PageNavigationGuardHarness.PAGE_HEIGHT_PX + PageNavigationGuardHarness.PAGE_GAP_PX) + 450f
        val anchor = ViewportAnchor(
            pageId = document.pages[anchorPageIndex].id,
            pageIndex = anchorPageIndex,
            point = PointEMU(
                x = Emu(200L * PageNavigationGuardHarness.EMU_PER_PX),
                y = Emu(450L * PageNavigationGuardHarness.EMU_PER_PX),
            ),
        )
        runBlocking { store.write(PageNavigationGuardHarness.ITEM_ID, anchor) }

        PageNavigationGuardHarness.hostEditor(composeTestRule)

        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        val measuredTop = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule)
        val measuredScale = PageNavigationGuardHarness.contentAnchorWidth(composeTestRule) /
            PageNavigationGuardHarness.PAGE_WIDTH_PX
        val anchorScreenY = measuredTop + anchorContentYPx * measuredScale
        val viewportCenterY = (viewportRect.top + viewportRect.bottom) / 2f

        assertWithMessage(
            "저장된 앵커(page index=$anchorPageIndex, content Y=$anchorContentYPx)가 화면 중앙에 " +
                "오지 않았다 — 앵커 화면 Y=$anchorScreenY, viewport 중앙 Y=$viewportCenterY, " +
                "측정 top=$measuredTop, 측정 scale=$measuredScale"
        ).that(abs(anchorScreenY - viewportCenterY)).isAtMost(1f)
    }

    @Test
    fun `무기록 두번째 진입이 첫 진입의 점프 지점을 앵커로 복원한다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(pageCount = 5)
        PageNavigationGuardHarness.startTestKoin(document)
        overrideAnchorStore()

        val attached = mutableStateOf(true)
        hostDetachableEditor(attached)

        composeTestRule.onNodeWithTag(PageThumbnailPanelTestTags.ITEM_PREFIX + "4").performClick()
        composeTestRule.waitForIdle()

        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        val measuredScale = PageNavigationGuardHarness.contentAnchorWidth(composeTestRule) /
            PageNavigationGuardHarness.PAGE_WIDTH_PX
        val firstEntryTop = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule)
        val viewportCenterY = (viewportRect.top + viewportRect.bottom) / 2f
        // page[3] 원점 3 × (900 + 페이지 사이 간격 9.448819) + 세로 중앙 450.
        val pageThreeCenterContentYPx =
            3 * (PageNavigationGuardHarness.PAGE_HEIGHT_PX + PageNavigationGuardHarness.PAGE_GAP_PX) +
                PageNavigationGuardHarness.PAGE_HEIGHT_PX / 2f
        // 전제 — 점프가 clamp 없이 page[3] 를 세로 중앙에 두었어야 이하 "위치 유지" 비교가
        //   의미를 갖는다(둘 다 clamp 로 수렴한 값끼리의 우연한 일치가 아니다).
        assertWithMessage(
            "전제 — 사이드바 점프가 page[3] 를 세로 중앙에 두지 못했다(clamp 접촉 의심) — " +
                "실측 top=$firstEntryTop, viewport 중앙 Y=$viewportCenterY"
        ).that(abs(firstEntryTop + pageThreeCenterContentYPx * measuredScale - viewportCenterY)).isAtMost(1f)

        attached.value = false
        composeTestRule.waitForIdle()

        val controller: ViewportAnchorController = GlobalContext.get().get()
        val recordedAnchor = runBlocking { controller.read(PageNavigationGuardHarness.ITEM_ID) }
        assertWithMessage("이탈 캡처가 보유자에 page[3] 앵커를 기록하지 않았다")
            .that(recordedAnchor).isNotNull()
        assertThat(recordedAnchor!!.pageId).isEqualTo(document.pages[3].id)
        assertThat(recordedAnchor.pageIndex).isEqualTo(3)

        attached.value = true
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.onAllNodesWithTag(PageThumbnailPanelTestTags.PANEL)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.waitForIdle()

        val secondEntryTop = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule)
        assertWithMessage(
            "두 번째 진입이 첫 진입 종료 위치를 복원하지 못했다 — 1차 top=$firstEntryTop, " +
                "2차 top=$secondEntryTop"
        ).that(abs(secondEntryTop - firstEntryTop)).isAtMost(1f)
    }

    @Test
    fun `기록 없는 항목은 현행 fit-whole 그대로 진입한다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(pageCount = 5)
        PageNavigationGuardHarness.startTestKoin(document)
        overrideAnchorStore() // 빈 저장소 — 기록 없는 항목

        PageNavigationGuardHarness.hostEditor(composeTestRule)

        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        val measuredTop = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule)
        val viewportCenterY = (viewportRect.top + viewportRect.bottom) / 2f

        // 오라클 — 기록 없는 진입은 fit 상자(첫 page) 중앙을 화면 중앙에 둔다: scale 1 에서
        //   offsetY = (PAGE_HEIGHT_PX − viewportHeightPx)/2 이고, 이 값은 주축 clamp 밴드
        //   [−viewportHeightPx/2, 5·PAGE_HEIGHT_PX + 4·PAGE_GAP_PX − viewportHeightPx/2] 안이라 clamp 가 개입하지
        //   않는다(PAGE_HEIGHT_PX > 0 이면 하한보다 크다). 그래서 첫 page 세로 중심
        //   (top + PAGE_HEIGHT_PX/2) 이 viewport 세로 중앙에 온다.
        val firstPageCenterY = measuredTop + PageNavigationGuardHarness.PAGE_HEIGHT_PX / 2f
        assertWithMessage(
            "기록 없는 항목의 진입이 첫 page 를 세로 중앙에 두지 않았다 — 실측 top=$measuredTop, " +
                "첫 page 중심 Y=$firstPageCenterY, viewport 중앙 Y=$viewportCenterY"
        ).that(abs(firstPageCenterY - viewportCenterY)).isAtMost(1f)
    }

    @Test
    fun `복원 진입에서도 초기 커서는 문서 처음이다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(pageCount = 5)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = overrideAnchorStore()
        val anchor = ViewportAnchor(
            pageId = document.pages[2].id,
            pageIndex = 2,
            point = PointEMU(
                x = Emu(200L * PageNavigationGuardHarness.EMU_PER_PX),
                y = Emu(450L * PageNavigationGuardHarness.EMU_PER_PX),
            ),
        )
        runBlocking { store.write(PageNavigationGuardHarness.ITEM_ID, anchor) }

        val vmStore = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(vmStore)

        val firstPage = document.pages.first() as PermanentPage
        val firstParagraphId = firstPage.flow.paragraphs.first().id
        val expectedCursor = Cursor(paragraphId = firstParagraphId, charOffset = 0)

        assertWithMessage("복원 진입에서도 초기 커서가 문서 처음이 아니다 — 실측=${editorViewModel.cursor.value}")
            .that(editorViewModel.cursor.value).isEqualTo(expectedCursor)
    }

    @Test
    fun `점프와 제거 동안 documentVersion과 savingState가 그대로다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(pageCount = 5)
        PageNavigationGuardHarness.startTestKoin(document)
        overrideAnchorStore()

        val attached = mutableStateOf(true)
        val vmStore = hostDetachableEditor(attached)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(vmStore)

        val versionBefore = editorViewModel.documentVersion.value
        val savingStateBefore = editorViewModel.autoSave.savingState.value
        assertWithMessage("전제 — 조작 전 저장 상태가 Idle 이 아니다").that(savingStateBefore)
            .isEqualTo(SavingState.Idle)

        // 저장 상태 전이 채록 — 표본 두 점(점프 뒤 · 제거 뒤)만 보면 그 사이 Saving → Idle 로
        //   끝난 저장(예: 제거 시점 flush)을 놓친다. Unconfined 수집기는 값이 대입되는 즉시
        //   재개되어 전이를 빠짐없이 남긴다.
        val savingTransitions = CopyOnWriteArrayList<SavingState>()
        val transitionScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        transitionScope.launch {
            editorViewModel.autoSave.savingState.collect { savingTransitions += it }
        }

        composeTestRule.onNodeWithTag(PageThumbnailPanelTestTags.ITEM_PREFIX + "4").performClick()
        composeTestRule.waitForIdle()

        assertWithMessage("사이드바 점프(뷰포트 pan)만으로 documentVersion 이 바뀌었다")
            .that(editorViewModel.documentVersion.value).isEqualTo(versionBefore)
        assertWithMessage("사이드바 점프 뒤에도 저장 상태가 Idle 이어야 한다(자동 저장 미개시)")
            .that(editorViewModel.autoSave.savingState.value).isEqualTo(SavingState.Idle)

        // 호스트 제거(이탈 캡처 발화) 자체도 순수 pull 읽기라 document 를 건드리지 않는다 —
        //   재합성(재진입)은 이 테스트의 범위 밖이다: adoptRelayout 재-layout 채택은 document
        //   인스턴스 교체와 무관하게 매번 documentVersion 을 1 증가시키는 기존 계약이고
        //   (참고: editor Spec §11.2), 뷰포트 앵커 결선과 무관하다.
        attached.value = false
        composeTestRule.waitForIdle()

        assertWithMessage("호스트 제거(이탈 캡처) 만으로 documentVersion 이 바뀌었다")
            .that(editorViewModel.documentVersion.value).isEqualTo(versionBefore)
        assertWithMessage("호스트 제거 뒤에도 저장 상태가 Idle 이어야 한다(자동 저장 미개시)")
            .that(editorViewModel.autoSave.savingState.value).isEqualTo(SavingState.Idle)

        transitionScope.cancel()
        assertWithMessage("점프 · 제거 구간에 저장이 한 번이라도 시작됐다(Saving 전이) — 전이=$savingTransitions")
            .that(savingTransitions.none { it is SavingState.Saving }).isTrue()
        assertWithMessage("전제 — 전이 채록이 수집을 시작하지 못했다(최초 값 미채록)")
            .that(savingTransitions).isNotEmpty()
    }
}
