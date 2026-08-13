package com.starpiece.docunote.presentation.view

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.starpiece.docunote.testing.MainActivityTestHelper
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * T2′ — 인셋 이중 계상 회귀의 실기기(instrumented) 가드. §6.7 폴백 발동에 따른 산출물이다.
 *
 * # 발동 근거
 *
 * `EditorInsetSingleCountGuardTest`(JVM/Robolectric, 실 `EditorScreenHost` 조립 + 인셋 주입 4변
 * 오라클)로 이 결선의 행동을 실측하려 했으나, 실 Koin DI 그래프를 통해 `produceState`+
 * `withContext(Dispatchers.IO)` 안에서 `DnoteDocumentSerializer.deserialize`(manifest+document
 * 순차 decode 후 `DocumentValidator.validate`)를 호출하면 `createComposeRule` 하네스가
 * `CalledFromWrongThreadException`/`SlotTable` 손상으로 재현 가능하게 실패했다(Stage Worklog
 * 채록 — 이 이슈의 fix 대상과 무관한 별도 환경 상호작용). Planning §6.7 폴백 발동 조건 2 항
 * ("Stage 2 조립 불성립 — 실 호스트가 Robolectric 에서 구동 불가")에 해당해 instrumented 가드로
 * 전환한다. 구조 게이트 `EditorScreenHostInsetConsumptionStructuralGateTest`(T5′)가 결선 존재를
 * CI 상시 감지하고, 본 클래스가 기하 참양성(실제로 4변이 단일 계상되는가)을 분담한다(D3 (b) —
 * 구조 게이트 단독 GREEN 은 AC3 충족으로 계상하지 않는다).
 *
 * # 이 Stage(2a) 의 범위 — 작성 + 컴파일 확인
 *
 * 본 클래스는 DevContainer 안에서 **실행되지 않는다**(`connectedAndroidTest`/`adb shell am
 * instrument` 는 실기기 세션 전용, workflow.md Android Device Testing Process). 이 세션에서는
 * `./gradlew assembleDebugAndroidTest` 컴파일 성공만 확인한다. pre-fix RED / post-fix GREEN
 * 실측은 Phase 경계 실기기 세션(Stage 2b)이 수행한다.
 *
 * # R7 lifecycle race 주의 (선례 인용)
 *
 * `LibraryNewDocumentE2ETest`(§KDoc "R7 검증 결과")가 `createAndroidComposeRule<MainActivity>`
 * 로 FAB 클릭 → `navController.navigate(editor/{id})` 진입 후 `composeRule` teardown 이 editor
 * `NavBackStackEntry` 를 `INITIALIZED` 상태에서 강제 `DESTROYED` 로 전이시켜
 * `IllegalStateException` 이 발생하는 race 를 문서화했다. 본 클래스는 그 문서가 권고한 회피
 * 조합(FAB 클릭 진입 + 측정 직후 `Espresso.pressBackUnconditionally()` 로 Library 복귀)을
 * 채택한다 — Stage 2b 실기기 세션에서 이 조합 자체의 안전성도 함께 확인한다(불안정하면 그
 * 결과를 Stage Worklog 에 채록하고 패턴을 조정한다).
 *
 * # 오라클 (D3=A 의 "디바이스 의존 값 — 순수 리터럴 불가" 한계 그대로)
 *
 * 콘텐츠 원점 top(측정 노드 = `PageThumbnailPanel` 의 `LazyColumn`,
 * `VerticalScrollAxisRange` semantics 로 특정 — Planning §6.4)을 런타임 실측
 * `ViewCompat.getRootWindowInsets(decorView)` 의 `systemBars().top` + 독립 리터럴 64dp(AppBar
 * 밴드, M3 토큰 값 재유도 아님)로 합성한 기대값과 대조한다. tolerance 는 V-M1″ 규약(C7)을
 * 승계해 ±2dp 로 둔다.
 *
 * @see EditorScreenHostInsetConsumptionStructuralGateTest T5′ — 구조 게이트 (결선 존재 상시 감지)
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class EditorScreenHostInsetSingleCountDeviceTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val helper = MainActivityTestHelper(context)

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun setup() {
        helper.clearLibraryDir()
    }

    @After
    fun tearDown() {
        helper.cleanupAll()
    }

    private val verticalScrollMatcher =
        SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)

    /**
     * FAB(`contentDescription = "새 문서"`) 클릭으로 새 문서를 생성하며 Editor 로 진입한다
     * (`LibraryScreen.onCreateDocument` → `onOpenEditor` → `navController.navigate`) — 측정
     * 직후 즉시 `pressBackUnconditionally()` 로 Library 복귀해 R7 race 를 회피한다.
     */
    @Test
    fun editorContentOriginTopIsSingleCounted() {
        composeRule.onNodeWithContentDescription("새 문서").performClick()

        // produceState 의 Dispatchers.IO 경유 문서 로드 완료까지 대기 — PageThumbnailPanel
        // LazyColumn 의 VerticalScrollAxisRange semantics 가 실 EditorScreen 진입의 신호다.
        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onAllNodes(verticalScrollMatcher).fetchSemanticsNodes().isNotEmpty()
        }

        val decorView = composeRule.activity.window.decorView
        val rootInsets = ViewCompat.getRootWindowInsets(decorView)
        val statusBarInsetPx = rootInsets
            ?.getInsets(WindowInsetsCompat.Type.statusBars())
            ?.top ?: 0

        val thumbnailPanelNode = composeRule.onNode(verticalScrollMatcher).fetchSemanticsNode()

        val measuredTopDp: Float
        val expectedTopDp: Float
        with(composeRule.density) {
            measuredTopDp = thumbnailPanelNode.boundsInRoot.top.toDp().value
            expectedTopDp = Dp(statusBarInsetPx.toFloat()).let { it.value / this.density } + APP_BAR_BAND_DP
        }

        try {
            assertTrue(
                "EditorScreenHost 인셋 이중 계상 회귀 — 콘텐츠 원점 top 실측(${measuredTopDp}dp) 이" +
                    " 단일 계상 기대값(상태바 인셋 ${statusBarInsetPx}px + AppBar ${APP_BAR_BAND_DP}dp" +
                    " = ${expectedTopDp}dp, tolerance ±${TOLERANCE_DP}dp) 을 벗어났다 — 이중 계상" +
                    "(기대값 + 상태바 인셋) 으로 회귀했을 가능성",
                kotlin.math.abs(measuredTopDp - expectedTopDp) <= TOLERANCE_DP,
            )
        } finally {
            // R7 race 회피 — 측정 성패와 무관하게 항상 즉시 Library 로 복귀한다.
            Espresso.pressBackUnconditionally()
        }
    }

    private companion object {
        /** AppBar 밴드 — M3 `TopAppBar` 표준 높이 (독립 리터럴, `DesignPreviewGeometryReference` 미인용). */
        private const val APP_BAR_BAND_DP = 64f

        /** V-M1″ 규약(C7) 승계 — 실기기 렌더 tolerance. */
        private const val TOLERANCE_DP = 2f
    }
}
