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
 * 편집 화면의 세 재구성 스코프(루트 · 본문 `EditorScreenBody` · 콘텐츠 캔버스)가 본문을 실행할 때마다 재구성 구간을 하나씩
 * 남긴다.
 *
 * 프레임 측정은 이 구간들의 횟수를 시나리오 중 그 스코프가 몇 번 다시 구성됐는지의 기록으로 쓰고, 재구성 범위 가드는 같은
 * 구간의 증가 수로 "프레임 단위 상태가 그 스코프를 다시 구성하지 않는다"를 판정한다. 구간 이름은 앱 상수와 독립인 리터럴이다
 * — 앱 쪽 이름이 바뀌면 측정 모듈 사본 · 보고 도구와 함께 바뀌어야 하므로, 이 테스트가 그 어긋남을 드러낸다.
 *
 * 관측: 실 [com.starpiece.docunote.presentation.compose.screens.editor.EditorScreenHost] 조립을 첫 구성까지 띄우고
 * Robolectric `ShadowTrace` 가 남긴 완료 구간을 센다. 첫 구성은 세 스코프의 본문을 반드시 실행하므로 각 구간은 한 번 이상이다.
 *
 * 대조: 같은 첫 구성에서 콘텐츠 캔버스의 가시 페이지 산출 구간(`Docunote:pageViewports` — 캔버스 첫 구성의 remember 계산이
 * 반드시 한 번 연다)이 기록된다. 하네스가 캔버스까지 구성했고 `ShadowTrace` 가 구간을 기록한다는 것을 보여, 재구성 구간이
 * 0 일 때 그 원인이 구간 호출의 부재뿐임을 가린다.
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
    fun `첫 구성은 루트 · 본문 · 콘텐츠 캔버스 · 콘텐츠 레이어 재구성 구간을 각각 남긴다`() {
        val completed = hostAndCollectCompletedSections()

        val counts = listOf(
            "Docunote:composeEditorScreen",
            "Docunote:composeEditorScreenContent",
            "Docunote:composeEditorCanvas",
            "Docunote:composeEditorContentLayers"
        ).associateWith { name -> completed.count { it == name } }
        assertWithMessage("구간이 없는 재구성 스코프 — 첫 구성이 네 스코프 본문을 모두 실행했다(구간별 수 $counts)")
            .that(counts.filterValues { it < 1 }.keys).isEmpty()
    }

    @Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
    @Test
    fun `대조 - 같은 첫 구성에서 콘텐츠 캔버스의 가시 페이지 산출 구간은 기록된다`() {
        val completed = hostAndCollectCompletedSections()

        assertWithMessage("Docunote:pageViewports 구간 수 — 하네스가 콘텐츠 캔버스까지 구성하지 못했거나 구간이 기록되지 않는다")
            .that(completed.count { it == "Docunote:pageViewports" }).isAtLeast(1)
    }

    /** 실 편집 화면 조립(1 페이지 문서)을 idle 까지 띄우고 그때까지 완료된 trace 구간 이름을 돌려준다. */
    private fun hostAndCollectCompletedSections(): List<String> {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(pageCount = 1))
        PageNavigationGuardHarness.hostEditor(composeTestRule)
        composeTestRule.waitForIdle()
        return ShadowTrace.getPreviousSections().toList()
    }
}
