package com.starpiece.docunote.presentation.compose.screens.editor

import android.content.Context
import android.view.View
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.material3.Scaffold
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 같은 테스트 트리의 [EditorInsetSingleCountGuardTest] (실 `EditorScreenHost` 조립 + 인셋 주입
 * 4변 오라클) 가 딛고 선 하네스의 자기진단이다 — 주입 경로와 밀도 전제가 성립하는지만 잰다.
 *
 * 이 클래스는 `ViewCompat.dispatchApplyWindowInsets` 로 Compose 트리에 인셋을 주입하는 경로가
 * Robolectric 환경에서 실제로 성립하는지(주입 → 리스너 발화 → `WindowInsetsHolder` 상태 갱신 →
 * Scaffold `paddingValues` 반영)를 격리해 실증한다.
 * `Scaffold`(topBar 없음)의 content 람다가 받는 `paddingValues` 4변이 주입 값과 일치하면
 * 본가드가 실 `EditorScreenHost` 조립 위에서 같은 경로에 의존해도 무방하다고 판정한다.
 *
 * 본가드가 RED 일 때 이 프로브를 함께 보면 원인이 갈린다 — 프로브도 RED 면 하네스 고장이고,
 * 프로브가 GREEN 인데 본가드만 RED 면 앱 회귀다. 그 원인 분리가 존치 이유다.
 *
 * 이 하네스는 밀도 전제를 자기진단 축으로 봉인한다 — px 로 주입한 리터럴(40/10/20/30)과
 * dp 기대값(40.dp/10.dp/20.dp/30.dp)을 잇는 유일한 전제이므로, qualifiers 의 `mdpi` 가
 * 실제로 density 1.0 을 만드는지를 이 클래스 안의 별도 `@Test` 로 단언해 둔다. 이 단언이
 * 실패하면 하네스 고장으로 판정하고, 본 주입 단언(RED/FAIL)과 원인을 구분한다.
 *
 * 같은 밀도 전제는 [EditorInsetSingleCountGuardTest] 도 자기 안에서 단언한다 — 두 클래스는
 * 각자의 `@Config` 를 자급하는 관계이고, 이 하네스의 밀도 단언은 주입 경로 자기진단의
 * 원인 분리 축이다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class WindowInsetsInjectionProbeTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /** 주입 인셋 4변 — statusBars top=40px, navigationBars left=10 / right=20 / bottom=30px. */
    private fun buildInjectedInsets(): WindowInsetsCompat =
        WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, 40, 0, 0))
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(10, 0, 20, 30))
            .build()

    /** 주입 ime 인셋 — bottom=300px, visible=true (키보드 표출 프레임 시뮬레이션). */
    private fun buildInjectedImeInsets(): WindowInsetsCompat =
        PageNavigationGuardHarness.imeInsets(bottomPx = 300)

    @Test
    fun `밀도 전제 — mdpi qualifiers 는 density 1_0 을 만든다`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val density = Density(context).density

        assertWithMessage(
            "qualifiers=mdpi 전제가 성립하지 않는다 — px 주입 리터럴과 dp 기대값을 잇는 " +
                "유일한 전제가 무너지면 본가드 4변 오라클 전체가 조용히 어긋난다"
        ).that(density.toDouble()).isWithin(0.0001).of(1.0)
    }

    @Test
    fun `주입된 4변 비대칭 systemBars 인셋이 맨 Scaffold paddingValues 에 반영된다`() {
        lateinit var capturedView: View
        var latestPadding: PaddingValues = PaddingValues()

        composeTestRule.setContent {
            capturedView = LocalView.current
            Scaffold { innerPadding -> latestPadding = innerPadding }
        }
        composeTestRule.waitForIdle()

        composeTestRule.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(capturedView, buildInjectedInsets())
        }
        composeTestRule.waitForIdle()

        assertWithMessage(
            "주입 top(40px) 이 Scaffold paddingValues.calculateTopPadding() 에 반영되지 않았다 " +
                "— 인셋 주입 경로가 이 하네스에서 성립하지 않는다"
        ).that(latestPadding.calculateTopPadding()).isEqualTo(40.dp)

        assertWithMessage(
            "주입 left(10px) 이 Scaffold paddingValues.calculateLeftPadding(Ltr) 에 반영되지 않았다"
        ).that(latestPadding.calculateLeftPadding(LayoutDirection.Ltr)).isEqualTo(10.dp)

        assertWithMessage(
            "주입 right(20px) 이 Scaffold paddingValues.calculateRightPadding(Ltr) 에 반영되지 않았다"
        ).that(latestPadding.calculateRightPadding(LayoutDirection.Ltr)).isEqualTo(20.dp)

        assertWithMessage(
            "주입 bottom(30px) 이 Scaffold paddingValues.calculateBottomPadding() 에 반영되지 않았다"
        ).that(latestPadding.calculateBottomPadding()).isEqualTo(30.dp)
    }

    /**
     * `EditorScreenHost` 의 D10 결선은 `WindowInsets.ime` 를 직접 읽어 `union` 하므로, 그 상류인
     * `WindowInsets.ime` 자체가 Robolectric 환경에서 주입에 반응하는지를 [Scaffold]
     * `paddingValues` 를 거치지 않고 직접 격리해 잰다 — bare `Scaffold {}` 는 기본 insets 가
     * systemBars 라 ime 주입에 위음성이므로 이 leg 에는 채택하지 않는다.
     */
    @Test
    fun `주입된 ime 인셋이 WindowInsets_ime 에 직접 반영된다`() {
        lateinit var capturedView: View
        var observedImeBottomPx = -1

        composeTestRule.setContent {
            capturedView = LocalView.current
            observedImeBottomPx = WindowInsets.ime.getBottom(LocalDensity.current)
        }
        composeTestRule.waitForIdle()

        composeTestRule.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(capturedView, buildInjectedImeInsets())
        }
        composeTestRule.waitForIdle()

        assertWithMessage(
            "주입 ime bottom(300px) 이 WindowInsets.ime.getBottom() 에 반영되지 않았다 " +
                "— ime 인셋 주입 경로가 이 하네스에서 성립하지 않는다"
        ).that(observedImeBottomPx).isEqualTo(300)
    }

    /**
     * 소프트 키보드 하강 시작 에지 관측(`InsetsListener.onApplyWindowInsets` 가 `prepared`/`runningAnimation`
     * 분기 이전에 무조건 부르는 `WindowInsetsHolder.updateImeAnimationTarget`)이 이 하네스에서
     * 실행 증거로 성립하는지를 격리해 잰다 — composition 에서 `imeAnimationTarget` 값을 직접
     * 읽는 이 형상은 composition 에서 인셋 값을 읽지 않는 프로덕션 규율의 예외이며, 이 프로브에
     * 한정된다.
     *
     * RED 면 이 자기진단이 하네스 한계를 뜻하므로, 하강 에지 본가드([ImeSessionKeyboardDismissGuardTest])는
     * JVM 포기 대상으로 좁아지고 실기기 판정면 단독으로 넘어간다.
     */
    @OptIn(ExperimentalLayoutApi::class)
    @Test
    fun `주입된 ime 인셋이 WindowInsets_imeAnimationTarget 에 반영된다`() {
        lateinit var capturedView: View
        var observedTargetBottomPx = -1

        composeTestRule.setContent {
            capturedView = LocalView.current
            observedTargetBottomPx = WindowInsets.imeAnimationTarget.getBottom(LocalDensity.current)
        }
        composeTestRule.waitForIdle()

        composeTestRule.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(
                capturedView,
                PageNavigationGuardHarness.imeInsets(bottomPx = 300),
            )
        }
        composeTestRule.waitForIdle()

        assertWithMessage(
            "주입 ime bottom(300px) 이 WindowInsets.imeAnimationTarget.getBottom() 에 반영되지 " +
                "않았다 — 하네스 한계(하강 에지 본가드는 JVM 포기 대상으로 좁아진다)"
        ).that(observedTargetBottomPx).isEqualTo(300)

        composeTestRule.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(
                capturedView,
                PageNavigationGuardHarness.imeInsets(bottomPx = 0, plantImeAtZero = true),
            )
        }
        composeTestRule.waitForIdle()

        assertWithMessage(
            "0 명시 재주입이 WindowInsets.imeAnimationTarget.getBottom() 을 0 으로 되돌리지 않았다"
        ).that(observedTargetBottomPx).isEqualTo(0)
    }
}
