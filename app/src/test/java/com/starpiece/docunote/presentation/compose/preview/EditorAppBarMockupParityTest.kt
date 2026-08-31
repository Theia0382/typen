package com.starpiece.docunote.presentation.compose.preview

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.autosave.SavingState
import com.starpiece.docunote.domain.library.naming.DefaultFileNameGeneratorImpl
import com.starpiece.docunote.presentation.compose.screens.editor.EditorAppBar
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 실 [EditorAppBar] 노드와 [DesignPreviewChromeMockupGenerator] 의 Editor AppBar 밴드 목업
 * 사이의 콘텐츠·기하 parity 를 실 노드 semantics + Robolectric bounds 측정으로 검증한다.
 *
 * [DesignPreviewStructureManifestGateTest] 가 화면 구조(패널·섹션) 부재를 전담하고,
 * [ChromeTabMockupParityTest] 가 Toolbar 4탭 콘텐츠 parity 를 전담하는 것과 병렬로, 본 파일은
 * Editor AppBar 콘텐츠(P1·P2·P4)와 밴드 기하(P5) 를 전담한다(SRP). P3 는 대응 목업이 없는
 * 실 노드 단독 축이다(overflow 메뉴 실 배선 확인).
 *
 * # 상태 조성
 *
 * [EditorAppBar] 는 `savingState = SavingState.Idle / canUndo = false / canRedo = false` 로
 * 조성한다 — 실기기 신규 문서 진입 시의 default 상태([DefaultFileNameGeneratorImpl.generateDefault]
 * 빈 컬렉션 입력과 동일 조건)이자 목업(`HOME_DEFAULT`) 의 default 상태와 정확히 대응한다.
 *
 * # 목업 대응물 스코프
 *
 * [DesignPreviewChromeMockupGenerator.stageContent] 의 `HOME_DEFAULT` 변형에서 AppBar 단일
 * 라인(`chrome-appbar` 를 포함하는 유일한 줄)만 추출한다 — HOME 탭 콘텐츠(Bold/Italic/
 * Underline/Strikethrough 아이콘 버튼)의 `chrome-icon-btn` 과 계수가 섞이지 않도록 스코프를
 * AppBar 라인으로 한정한다.
 *
 * # 정직한 한계
 *
 * - **spinner (Saving 표시)**: [EditorAppBar] 의 `savingState = SavingState.Saving` 상태는
 *   어떤 실 노드 semantics 축으로도 검증 불가하다 — `CircularProgressIndicator` 자체가 별도
 *   semantics 를 노출하지 않기 때문이다(`EditorAppBarTest.EAB3_savingStateDoesNotBreakLayout`
 *   선례와 동일 한계, 레이아웃 무파손 단언으로 대체). 저장 상태는 이제
 *   [com.starpiece.docunote.application.autosave.AutoSaveController] 로 실 결선돼 있으나
 *   (`EditorScreenHost` 가 `savingState` 를 하향), 본 목업은 default 상태(Idle) 만 대응하므로
 *   Saving spinner 는 목업에도 표현되지 않는다. `SavingState.Error` 는 contentDescription 을
 *   부여해 실행형 가드가 가능하다 — `EditorAppBarTest.EAB12_errorStateShowsFailureIcon` 이
 *   전담한다(목업 대응물 없음, 실 노드 단독 축).
 * - contentDescription 문자열·아이콘 자형 자체는 매핑 제외 — 아이콘은 근사 글리프라 문자열
 *   대응이 불가하다(`ChromeTabMockupParityTest` 의 동일 한계 선례).
 *
 * # 테스트 환경
 *
 * Robolectric `RobolectricTestRunner` + `@Config(manifest = Config.NONE, sdk = [33])` +
 * `createComposeRule` — [com.starpiece.docunote.presentation.compose.screens.editor.EditorAppBarTest]
 * 와 동일 소스셋 선례. Koin/ViewModel/SAF 결선 불요.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class EditorAppBarMockupParityTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /** 실기기 신규 문서 default 표시명 — `EditorAppBar` 실 노드와 목업 title 이 공유하는 SSoT. */
    private val defaultDisplayName = DefaultFileNameGeneratorImpl().generateDefault(emptyList())

    /**
     * class 속성 내 임의 위치의 [token] 완전 일치 출현 수 — 2순위 클래스
     * (`class="chrome-icon-btn chrome-icon-btn--disabled"`)를 계수한다.
     * [DesignPreviewStructureManifestGateTest.countClassTokenAnywhere] 와 동일 의미론.
     */
    private fun String.countClassTokenAnywhere(token: String): Int =
        Regex("""class="([^"]*)"""").findAll(this)
            .sumOf { m -> m.groupValues[1].split(' ').count { it == token } }

    /** `HOME_DEFAULT` 목업에서 AppBar 단일 라인만 추출한다(단일 appendLine 중첩 subtree 의존). */
    private fun appbarMockupLine(): String =
        DesignPreviewChromeMockupGenerator(DesignPreviewProfile.BASE)
            .stageContent(DesignPreviewChromeMockupGenerator.ChromeStageVariant.HOME_DEFAULT)
            .lines()
            .single { "chrome-appbar" in it }

    private fun setDefaultEditorAppBar(
        onUndo: () -> Unit = {},
        onRedo: () -> Unit = {},
        onNavigateUp: () -> Unit = {},
        onPdfExport: () -> Unit = {},
        saveFailureMessage: String? = null,
        manualSaveEnabled: Boolean = false,
        onManualSave: () -> Unit = {},
    ) {
        composeTestRule.setContent {
            DocunoteTheme {
                EditorAppBar(
                    displayName = defaultDisplayName,
                    savingState = SavingState.Idle,
                    canUndo = false,
                    canRedo = false,
                    onUndo = onUndo,
                    onRedo = onRedo,
                    onNavigateUp = onNavigateUp,
                    onPdfExport = onPdfExport,
                    saveFailureMessage = saveFailureMessage,
                    manualSaveEnabled = manualSaveEnabled,
                    onManualSave = onManualSave,
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    /**
     * P1: 실 CD 4종("뒤로가기"/"실행 취소"/"다시 실행"/"더보기") 각 노드 수 1 ↔
     * 목업 `chrome-icon-btn` 계수 4.
     */
    @Test
    fun P1_iconButtonCountMatchesMockup() {
        setDefaultEditorAppBar()

        composeTestRule.onAllNodesWithContentDescription("뒤로가기").assertCountEquals(1)
        composeTestRule.onAllNodesWithContentDescription("실행 취소").assertCountEquals(1)
        composeTestRule.onAllNodesWithContentDescription("다시 실행").assertCountEquals(1)
        composeTestRule.onAllNodesWithContentDescription("더보기").assertCountEquals(1)

        assertWithMessage("목업 chrome-icon-btn 계수가 실 CD 4종 합계와 불일치")
            .that(appbarMockupLine().countClassTokenAnywhere("chrome-icon-btn"))
            .isEqualTo(4)
    }

    /**
     * P2: displayName 텍스트 노드 존재(SSoT 파생값) ↔ 목업 라인 동일 SSoT 값 포함 +
     * 독립 리터럴 "새 문서" 일치(SSoT 무언 drift 시 RED 로 강제 확인).
     */
    @Test
    fun P2_displayNameMatchesSsotAndIndependentLiteral() {
        setDefaultEditorAppBar()

        composeTestRule.onNodeWithText(defaultDisplayName).assertIsDisplayed()

        assertWithMessage("DefaultFileNameGeneratorImpl 기본값이 독립 리터럴 \"새 문서\" 에서 벗어났다")
            .that(defaultDisplayName)
            .isEqualTo("새 문서")

        assertWithMessage("목업 AppBar 라인에 displayName SSoT 값이 없다")
            .that(appbarMockupLine())
            .contains(defaultDisplayName)
    }

    /**
     * P3: "더보기" 클릭 → "PDF로 내보내기" 노드 정확 1건 — 목업 대응물 없음(default 닫힘
     * 상태 대응 정합). 실 배선(overflow 메뉴 실행형 경로)의 실노드 단독 앵커.
     */
    @Test
    fun P3_overflowClickShowsPdfExportItem_realNodeOnlyAxis() {
        setDefaultEditorAppBar()

        composeTestRule.onNodeWithContentDescription("더보기").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onAllNodesWithText("PDF로 내보내기").assertCountEquals(1)
    }

    /**
     * P4: canUndo=false/canRedo=false → "실행 취소"/"다시 실행" disabled(default 상태) ↔
     * 목업 `chrome-icon-btn--disabled` 계수 2 (D39=A opacity 0.38 적용 대상 개수).
     */
    @Test
    fun P4_undoRedoDisabledMatchesMockup() {
        setDefaultEditorAppBar()

        composeTestRule.onNodeWithContentDescription("실행 취소").assertIsNotEnabled()
        composeTestRule.onNodeWithContentDescription("다시 실행").assertIsNotEnabled()

        assertWithMessage("목업 chrome-icon-btn--disabled 계수가 실 disabled 2건과 불일치")
            .that(appbarMockupLine().countClassTokenAnywhere("chrome-icon-btn--disabled"))
            .isEqualTo(2)
    }

    /**
     * P5: 실노드 밴드 높이 == 64.dp 독립 리터럴 — 재분할 keystone(64dp → 112.00px/1736.00px
     * 산식 전체)이 파생되는 단일 실측치의 이중 앵커(javap 정적 실측 + 실 노드 측정).
     *
     * # 측정 대상 실증
     *
     * Robolectric `Config.NONE` 환경에서 `composeTestRule.onRoot()` 의 root 컴포저블은
     * `DocunoteTheme { EditorAppBar(...) }` 이며, `EditorAppBar` 자신이 [androidx.compose.material3.TopAppBar]
     * 의 최상위 레이아웃이라 호스트가 강제하는 tight constraints 아래에서도 `TopAppBar` 내부
     * 측정 로직이 자기 높이(64dp, 상단 windowInsets 0)를 그대로 반환한다 — 실측 결과
     * `DpRect(left=0.0.dp, top=0.0.dp, right=320.0.dp, bottom=64.0.dp)` (root 가 정확히 밴드로
     * wrap). 루트가 별도 wrapper 없이 밴드 자체이므로 TopAppBar 노드로의 selector 재타깃이
     * 불필요했다(R4 우려 미실현 — 완화 없이 원측정치 그대로 채택).
     */
    @Test
    fun P5_bandHeightMatchesGeometryAnchor() {
        setDefaultEditorAppBar()

        val rootBounds = composeTestRule.onRoot().getBoundsInRoot()

        assertWithMessage("Editor AppBar 밴드 실노드 높이가 64dp 독립 리터럴과 불일치")
            .that(rootBounds.height)
            .isEqualTo(64.dp)
    }
}
