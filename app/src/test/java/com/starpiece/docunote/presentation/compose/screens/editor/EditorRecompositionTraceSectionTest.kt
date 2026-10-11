package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.test.junit4.createComposeRule
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTrace

/**
 * 편집 화면의 세 재구성 스코프(루트 · 루트의 Scaffold content · 콘텐츠 캔버스)가 본문을 실행할 때마다 재구성 구간을 하나씩
 * 남긴다.
 *
 * 프레임 측정은 이 구간들의 횟수를 시나리오 중 그 스코프가 몇 번 다시 구성됐는지의 기록으로 쓰고, 재구성 범위 가드는 같은
 * 구간의 증가 수로 "프레임 단위 상태가 그 스코프를 다시 구성하지 않는다"를 판정한다. 구간 이름은 앱 상수와 독립인 리터럴이다
 * — 앱 쪽 이름이 바뀌면 측정 모듈 사본 · 보고 도구와 함께 바뀌어야 하므로, 이 테스트가 그 어긋남을 드러낸다.
 *
 * 관측: 실 [com.starpiece.docunote.presentation.compose.screens.editor.EditorScreenHost] 조립을 첫 구성까지 띄우고
 * Robolectric `ShadowTrace` 가 남긴 완료 구간을 센다. 첫 구성은 세 스코프의 본문을 반드시 실행하므로 각 구간은 한 번 이상이다.
 */
@RunWith(RobolectricTestRunner::class)
class EditorRecompositionTraceSectionTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Before
    fun setUp() {
        ShadowTrace.reset()
    }

    @Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
    @Test
    fun `첫 구성은 루트 · Scaffold content · 콘텐츠 캔버스 재구성 구간을 각각 남긴다`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(pageCount = 1))
        PageNavigationGuardHarness.hostEditor(composeTestRule)
        composeTestRule.waitForIdle()

        val completed = ShadowTrace.getPreviousSections().toList()
        for (name in listOf(
            "Docunote:composeEditorScreen",
            "Docunote:composeEditorScreenContent",
            "Docunote:composeEditorCanvas"
        )) {
            assertWithMessage("$name 구간 수 — 첫 구성이 그 스코프 본문을 실행했는데 구간이 없다")
                .that(completed.count { it == name }).isAtLeast(1)
        }
    }

    @Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
    @Test
    fun `대조 - 재구성 구간은 열린 채 남지 않는다`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(pageCount = 1))
        PageNavigationGuardHarness.hostEditor(composeTestRule)
        composeTestRule.waitForIdle()

        // 본문 맨 앞의 빈 구간이라 열자마자 닫힌다 — 열린 구간 스택에 재구성 구간이 남아 있으면 본문 전체를 감싼 것이다
        assertWithMessage("idle 시점에 열린 구간")
            .that(ShadowTrace.getCurrentSections().filter { it.startsWith("Docunote:compose") }).isEmpty()
    }
}
