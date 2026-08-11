package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.layout.model.MarginPreset
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import java.util.Locale
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [LayoutTab] 여백 mm commit 의 P19(W6/W6-b — stale 캡처)·P20(W1 — ±1 EMU 드리프트)·
 * P21(로케일) 국소 결함 회귀 가드. Stage 내 guard-first — 이 파일은 pre-fix HEAD 에서
 * W6/W1/로케일 RED 실측을 목적으로 먼저 작성됐고, `MarginInputFields` 의 committed
 * snapshot(상류 변화 keying) + `resolveCommittedEmu` + `Locale.ROOT` 수정으로 GREEN
 * 전환된다(Stage Worklog 에 RED 실패 메시지 원문을 채록).
 *
 * # W6 — stale 캡처 (무관 recomposition 강제 포함)
 *
 * host 가 `currentPageSettings` 를 되먹이지 않는 상태(비동기 dispatch 왕복 창 재현)에서
 * ⓐ 좌측 필드 commit → ⓑ 우측 필드에 텍스트만 입력(아직 blur 안 함 — `MarginInputFields`
 * 가 우측 텍스트 상태 변경으로 recomposition 됨을 강제) → ⓒ 우측 필드 commit. 두 번째
 * commit(우측)의 emit 이 첫 번째 commit(좌측)의 변경을 포함해야 한다. ⓑ 단계가 없으면
 * "매 recomposition 마다 무조건 상위 값으로 덮어쓰는" 잘못된 설계도 이 가드를 통과해버려
 * (recomposition 이 애초에 일어나지 않으므로) 실패 모드를 놓친다 — 그래서 ⓑ 를 필수로 둔다.
 *
 * # W6-b — 외부 유입 재동기화
 *
 * W6 흐름 중간에 host 가 (예: 상류 clamp 보정처럼) 방금 commit 한 값과 다른 margins 를
 * 명시적으로 되먹인다. 그 이후 commit 의 base 는 로컬 스냅샷이 아니라 그 유입값을
 * 반영해야 한다 — "상류가 실제로 바뀐 순간에만 재동기화" 규칙이 다음 commit 을 영구히
 * 옛 로컬 스냅샷에 가두지 않는지 잰다.
 *
 * # W1 — ±1 EMU 표시 포맷 왕복 드리프트
 *
 * 절사 cap 값(A5 폭 기준 2,663,999 EMU — `73.99997mm` → `formatMm` → `"74.0"`)으로 mount 한
 * 필드를 아무 편집 없이 focus→unfocus 만 하면, 표시 포맷 → 재파싱 왕복에서 `2,664,000` 으로
 * +1 EMU 드리프트한다. 오라클은 emit 된 전체 [PageMargins] 값 동일성이다(절대 카운트가
 * 아니라 값 리터럴 비교 — mount 잡음이 섞여도 최종 emit 값 자체가 원본과 달라야만 실패한다).
 *
 * # 로케일 — 소수부 mm 값의 소수점 표기
 *
 * 기본 로케일을 GERMANY 로 강제한 상태에서 소수부가 있는 mm 값(12.7mm = 457,200 EMU)이
 * 필드에 `"12.7"` (점 소수점)로 렌더돼야 한다. 정수 mm(`formatMm` 의 정수 분기)는 로케일
 * 경로에 도달하지 않으므로 RED 성립 대상이 아니다 — 소수부가 있는 값으로 고정한다.
 * `finally` 로 원래 기본 로케일을 복원해 다른 테스트에 영향을 주지 않는다.
 *
 * # 테스트 환경
 *
 * `RobolectricTestRunner` + `@Config(manifest = Config.NONE, sdk = [33],
 * qualifiers = "w1280dp-h800dp-land")` — 형제 규약([LayoutTabPresetDropdownTest]) 동형.
 * mm 필드 노출을 위해 `selectedMarginPreset = MarginPreset.CUSTOM` 을 명시 주입한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h800dp-land")
class LayoutTabMarginCommitTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var originalLocale: Locale

    @Before
    fun captureOriginalLocale() {
        originalLocale = Locale.getDefault()
    }

    @After
    fun restoreOriginalLocale() {
        Locale.setDefault(originalLocale)
    }

    /** host 가 [currentPageSettings] 를 되먹이지 않는다 — margins 는 테스트 전 구간 고정. */
    private fun hostWithoutFeedback(seed: PageSettings, onEmitted: (PageMargins) -> Unit) {
        composeRule.setContent {
            DocunoteTheme {
                LayoutTab(
                    currentPageSettings = seed,
                    onPageSettingsChanged = { onEmitted(it.margins) },
                    selectedMarginPreset = MarginPreset.CUSTOM,
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeRule.waitForIdle()
    }

    // ===== W6 =====

    @Test
    fun `W6 second field commit must include the first field change across a stale-upstream window`() {
        val recorded = mutableListOf<PageMargins>()
        val seed = PageSettings(
            margins = PageMargins(left = 1_440_000L, top = 1_440_000L, right = 1_440_000L, bottom = 1_440_000L)
        )
        hostWithoutFeedback(seed) { recorded += it }

        // ⓐ 좌측 commit — 40mm → 55mm. 우측 클릭으로 좌측 blur(=commit) + 우측 focus.
        composeRule.onNodeWithText("좌측").performScrollTo().performTextReplacement("55")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("우측").performScrollTo().performClick()
        composeRule.waitForIdle()

        // ⓑ 우측에 텍스트만 입력(아직 blur 안 함) — MarginInputFields recomposition 강제.
        composeRule.onNodeWithText("우측").performTextReplacement("66")
        composeRule.waitForIdle()

        // ⓒ 우측 commit — 상단 클릭으로 우측 blur.
        composeRule.onNodeWithText("상단").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "두 번째 commit(우측) 의 emit margins 가 첫 번째 commit(좌측=1,980,000)을 " +
                "포함하지 않았다 — stale margins 캡처로 첫 변경이 소실됐다(W6) — " +
                "실제=${recorded.last()}"
        )
            .that(recorded.last())
            .isEqualTo(
                PageMargins(left = 1_980_000L, top = 1_440_000L, right = 2_376_000L, bottom = 1_440_000L)
            )
    }

    // ===== W6-b =====

    @Test
    fun `W6-b upstream feed-back after a commit resynchronizes the base for the next commit`() {
        val recorded = mutableListOf<PageMargins>()
        var settings: PageSettings? = null
        lateinit var injectSettings: (PageSettings) -> Unit
        composeRule.setContent {
            var current by remember { mutableStateOf(PageSettings()) }
            settings = current
            injectSettings = { current = it }
            DocunoteTheme {
                LayoutTab(
                    currentPageSettings = current,
                    onPageSettingsChanged = { recorded += it.margins },
                    selectedMarginPreset = MarginPreset.CUSTOM,
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeRule.waitForIdle()

        // ⓐ 좌측 commit — 40mm → 55mm (host 는 이 emit 을 자동으로 되먹이지 않는다).
        composeRule.onNodeWithText("좌측").performScrollTo().performTextReplacement("55")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("우측").performScrollTo().performClick()
        composeRule.waitForIdle()

        // 외부 유입 — host 가 방금 commit 한 값과 다른 margins 를 명시적으로 되먹인다
        // (상류 clamp 보정 등을 흉내).
        val injected = PageMargins(left = 2_000_000L, top = 1_440_000L, right = 1_440_000L, bottom = 1_440_000L)
        injectSettings(PageSettings(margins = injected))
        composeRule.waitForIdle()

        // ⓒ 우측을 무편집 commit — 상단 클릭으로 blur. base 가 유입값과 일치해야 한다.
        composeRule.onNodeWithText("상단").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "외부 유입 후 다음 commit 의 base 가 유입값(left=2,000,000)과 일치하지 않았다 " +
                "— 상류 변화 keying 이 다음 commit 을 옛 로컬 스냅샷에 가뒀다 — " +
                "실제=${recorded.last()}"
        )
            .that(recorded.last().left)
            .isEqualTo(2_000_000L)
    }

    // ===== W1 =====

    @Test
    fun `W1 unedited blur of a cap-value margin field must not drift by plus-or-minus one EMU`() {
        val recorded = mutableListOf<PageMargins>()
        val capMargins = PageMargins(left = 2_663_999L, top = 1_440_000L, right = 2_663_999L, bottom = 1_440_000L)
        val seed = PageSettings(
            pageSize = PageSize(widthEmu = 5_328_000L, heightEmu = 7_560_000L), // A5
            margins = capMargins
        )
        hostWithoutFeedback(seed) { recorded += it }

        // 무편집 focus → unfocus (텍스트 교체 없음).
        composeRule.onNodeWithText("좌측").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("우측").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "무편집 focus→unfocus 로 유입된 margins 가 원값(cap 리터럴)과 다르다 — 표시 포맷" +
                "(\"74.0\")→재파싱 왕복에서 ±1 EMU 드리프트가 발생했다(W1) — 실제=${recorded.last()}"
        )
            .that(recorded.last())
            .isEqualTo(capMargins)
    }

    // ===== 로케일 =====

    @Test
    fun `locale fixed formatMm renders a fractional mm margin with a dot decimal separator under GERMANY default locale`() {
        Locale.setDefault(Locale.GERMANY)
        val seed = PageSettings(
            margins = PageMargins(left = 457_200L, top = 1_440_000L, right = 1_440_000L, bottom = 1_440_000L)
        )
        hostWithoutFeedback(seed) {}

        composeRule.onNodeWithText("12.7").performScrollTo().assertExists(
            "GERMANY 기본 로케일 하에서 소수부가 있는 mm 값(12.7mm)이 점 소수점(\"12.7\")으로 " +
                "렌더되지 않았다 — formatMm 이 기본 로케일을 따른다(로케일 미고정, P21)"
        )
    }
}
