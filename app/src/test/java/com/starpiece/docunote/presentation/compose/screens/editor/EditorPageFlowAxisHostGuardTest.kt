package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.preferences.DefaultPageFlowAxisController
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.library.fixtures.InMemoryPageFlowAxisStore
import com.starpiece.docunote.domain.library.repository.PageFlowAxisStore
import com.starpiece.docunote.presentation.compose.screens.EditorCanvasTestTags
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * 편집 진입의 유효 축 해상과 더보기 메뉴의 방향 전환 — 실 [EditorScreenHost] 를 실 Koin 그래프(실 설정 DataStore ·
 * 실 문서별 사이드카 저장소)로 띄운다([PageNavigationGuardHarness]).
 *
 * 캔버스의 축은 content 노드 크기(누적 치수)로 판정한다 — 문서는 400×900 px page 3장(margins 0, dpi 160)이라 상하는
 * 400 × 2700, 좌우는 1200 × 900 이다. 설정 파일 경로(`datastore/user_preferences.json`)와 사이드카 파일명
 * (`{itemId}.dnote.pageflow`) · payload 는 제품 상수를 쓰지 않는 리터럴이다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
class EditorPageFlowAxisHostGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val filesDir: File get() = ApplicationProvider.getApplicationContext<android.content.Context>().filesDir
    private val preferencesFile: File get() = File(filesDir, "datastore/user_preferences.json")
    private val sidecarFile: File get() = File(filesDir, "library/${PageNavigationGuardHarness.ITEM_ID}.dnote.pageflow")

    @Before
    fun clearStoredAxes() {
        preferencesFile.delete()
        sidecarFile.delete()
    }

    private fun writeDefault(axis: String) {
        preferencesFile.apply { parentFile?.mkdirs(); writeText("""{"recentColors":[],"defaultPageFlowAxis":"$axis"}""") }
    }

    private fun writeDocumentValue(axis: String) {
        sidecarFile.apply { parentFile?.mkdirs(); writeText("""{"axis":"$axis"}""") }
    }

    /**
     * content 노드 크기 — 400×900 page 3 장이라 상하는 (400, round(3 × 900 + 이웃한 page 사이 간격 2 × 9.448819 = 2718.90) =
     * 2719), 좌우는 (round(3 × 400 + 2 × 9.448819 = 1218.90) = 1219, 900) 이다(간격 54,000 EMU = 9.448819 px @160dpi, 노드
     * 크기는 정수 px 반올림).
     */
    private fun contentSize(): Pair<Int, Int> {
        val size = composeTestRule.onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode().layoutInfo.coordinates.size
        return size.width to size.height
    }

    private fun host() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(3))
    }

    /** 아무것도 저장돼 있지 않으면 상하로 연다(앱 기본값의 초기값). */
    @Test
    fun entry_nothingStored_opensVertical() {
        host()
        PageNavigationGuardHarness.hostEditor(composeTestRule)
        assertThat(contentSize()).isEqualTo(400 to 2719)
    }

    /**
     * 문서별 값이 없으면 앱 기본값(좌우)으로 연다. 이 단언은 열린 뒤의 축만 잰다 — 상하로 연 뒤 좌우로 전환해도 이
     * 문서에서는 같은 치수가 되므로, "첫 프레임부터 그 축" 은 이 테스트가 아니라 편집 콘텐츠의 축 상태 초기값이 로드
     * 결과라는 구조가 보장한다.
     */
    @Test
    fun entry_noDocumentValue_usesAppDefault() {
        writeDefault("horizontal")
        host()
        PageNavigationGuardHarness.hostEditor(composeTestRule)
        assertThat(contentSize()).isEqualTo(1219 to 900)
    }

    /** 문서별 값(상하)이 앱 기본값(좌우)보다 우선한다. */
    @Test
    fun entry_documentValueWinsOverDefault() {
        writeDefault("horizontal")
        writeDocumentValue("vertical")
        host()
        PageNavigationGuardHarness.hostEditor(composeTestRule)
        assertThat(contentSize()).isEqualTo(400 to 2719)
    }

    /**
     * 메뉴 — "페이지 넘김: 좌우" 를 누르면 캔버스가 좌우로 바뀌고 이 문서의 값이 좌우로 기록된다. 그 뒤 "지금 방향을
     * 기본값으로" 가 활성이 되고(지금 좌우 ≠ 기본 상하), 누르면 앱 기본값이 좌우가 된다. 진입 직후(상하 = 기본 상하)
     * 에는 그 항목이 비활성이다(대조).
     *
     * 하네스의 파일 관리자는 쓰기를 무시하므로 문서별 저장소를 메모리 대역으로 덮어써 기록을 읽는다(앱 기본값은 실
     * DataStore 파일).
     */
    @Test
    fun menu_switchesAxisRecordsDocumentValueAndSetsDefault() {
        host()
        val documentValues = InMemoryPageFlowAxisStore()
        GlobalContext.get().loadModules(listOf(module { single<PageFlowAxisStore> { documentValues } }), allowOverride = true)
        PageNavigationGuardHarness.hostEditor(composeTestRule)
        assertThat(contentSize()).isEqualTo(400 to 2719)

        composeTestRule.onNodeWithContentDescription("더보기").performClick()
        composeTestRule.onNodeWithText("지금 방향을 기본값으로").assertIsNotEnabled()
        composeTestRule.onNodeWithText("페이지 넘김: 좌우").performClick()
        composeTestRule.waitForIdle()

        assertThat(contentSize()).isEqualTo(1219 to 900)
        assertThat(documentValues.snapshot()[PageNavigationGuardHarness.ITEM_ID]).isEqualTo(PageFlowAxis.HORIZONTAL)

        composeTestRule.onNodeWithContentDescription("더보기").performClick()
        composeTestRule.onNodeWithText("지금 방향을 기본값으로").assertIsEnabled().performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            GlobalContext.get().get<DefaultPageFlowAxisController>().defaultAxis.value == PageFlowAxis.HORIZONTAL
        }
        assertThat(preferencesFile.readText()).contains(""""defaultPageFlowAxis":"horizontal"""")
    }
}
