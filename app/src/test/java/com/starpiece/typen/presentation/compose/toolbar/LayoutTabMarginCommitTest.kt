package com.starpiece.typen.presentation.compose.toolbar

import com.starpiece.typen.document.Emu
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.MarginPreset
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.core.ui.theme.TypenTheme
import java.util.Locale
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [LayoutTab] 여백 mm commit 회귀 가드 — W6/W6-b(stale 캡처·재동기화), W1′(동치 문자열
 * 편집의 ±1 EMU 드리프트 흡수), T18(여백 4면 무편집 gate), 로케일(소수점 표기).
 *
 * # W6 — stale 캡처 (무관 recomposition 강제 포함)
 *
 * host 가 `currentPageSettings` 를 되먹이지 않는 상태(재구성 왕복 창 재현 — dispatch 는 동기로
 * 끝나지만 host 가 다음 재구성에서야 값을 되먹이는 구간)에서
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
 * 옛 로컬 스냅샷에 가두지 않는지 잰다. ⓒ 단계는 편집 commit(우측 값 변경)으로 재동기 관측을
 * 유지한다 — 무편집 commit 은 T18 gate 가 발행 자체를 막기 때문이다.
 *
 * # T18 — 여백 4면 무편집 gate
 *
 * `MarginInputFields` 의 각 필드는 mount 시 `onFocusChanged(false)` 를 무조건 1회 보고해
 * 무변경 commit 을 발화한다(용지 mm 필드에는 이미 있는 무편집 gate 가 여백 4면에는 없다).
 * 표시 포맷 왕복 드리프트가 있는 값이나 범위 밖 로드 문서에서는 이 mount 시점 commit 이
 * 그 자체로 값을 옮긴다 — mount 를 포함한 총 발화 수가 0 이어야 함을 직접 잰다
 * (`drop(mountBaseline)` 을 쓰지 않는다 — mount 자체가 관측 대상이다).
 *
 * # W1′ — 동치 문자열 편집의 ±1 EMU 표시 포맷 왕복 드리프트
 *
 * 절사 cap 값(A5 폭 기준 2,663,999 EMU — `73.99997mm` → `formatMm` → `"74.0"`)으로 mount 한
 * 필드에 표시값과 동치인 문자열("74")을 타이핑하고 blur 하면, 표시 포맷 → 재파싱 왕복에서
 * 생기는 `2,664,000` 으로의 +1 EMU 드리프트를 `resolveCommittedEmu` 가 흡수해 원값 그대로
 * commit 돼야 한다. 무편집 blur 는 T18 gate 가 이미 발행 자체를 막으므로, 이 관측은 "값은
 * 같지만 텍스트가 다른" 편집 경로로 옮겨 지킨다 — mount 잡음은 baseline 증분 규율로 뺀다.
 *
 * # 로케일 — 소수부 mm 값의 소수점 표기
 *
 * 기본 로케일을 GERMANY 로 강제한 상태에서 소수부가 있는 mm 값(12.7mm = 457,200 EMU)이
 * 필드에 `"12.7"` (점 소수점)로 렌더돼야 한다. 정수 mm(`formatMm` 의 정수 분기)는 로케일
 * 경로에 도달하지 않으므로 RED 성립 대상이 아니다 — 소수부가 있는 값으로 고정한다.
 * 기본 로케일은 `@Before` 에서 캡처하고 `@After` 에서 복원해 다른 테스트에 영향을 주지 않는다.
 *
 * # 정수 제한 — 입력은 정수 mm, 표시는 저장값 실값
 *
 * `MmTextField` 의 입력 필터는 정수 문자열(빈 문자열 포함)만 통과시킨다. 소수가 표시된
 * 필드(NARROW 12.7mm 등 비정수 저장값)를 편집하면 첫 편집에서 소수부가 떨어져(소수점 앞
 * 정수부만 남는다) 정수 입력으로 이어지고, 정수가 표시된 필드에 소수점을 넣는 편집은
 * 절사가 아니라 **거부**된다(`"40"` 에 `"4.0"` 을 넣어도 `"40"` — 절사였다면 `"4"` 로
 * 값이 바뀐다). 무편집 focus→blur 는 소수 표시값을 건드리지 않는다 — 표시를 위해
 * 저장값을 반올림하지 않는다는 보존 조건이다.
 *
 * # 테스트 환경
 *
 * `RobolectricTestRunner` + `@Config(manifest = Config.NONE,
 * qualifiers = "w1280dp-h800dp-land")` — 형제 규약([LayoutTabPresetDropdownTest]) 동형.
 * mm 필드 노출을 위해 `selectedMarginPreset = MarginPreset.CUSTOM` 을 명시 주입한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h800dp-land")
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

    /** host 가 `currentPageSettings` 를 되먹이지 않는다 — margins 는 테스트 전 구간 고정. */
    private fun hostWithoutFeedback(seed: PageSettings, onEmitted: (PageMargins) -> Unit) {
        composeRule.setContent {
            TypenTheme {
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
            margins = PageMargins(left = Emu(1_440_000L), top = Emu(1_440_000L), right = Emu(1_440_000L), bottom = Emu(1_440_000L))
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
                PageMargins(left = Emu(1_980_000L), top = Emu(1_440_000L), right = Emu(2_376_000L), bottom = Emu(1_440_000L))
            )
    }

    // ===== W6-b =====

    @Test
    fun `W6-b upstream feed-back after a commit resynchronizes the base for the next commit`() {
        val recorded = mutableListOf<PageMargins>()
        lateinit var injectSettings: (PageSettings) -> Unit
        composeRule.setContent {
            var current by remember { mutableStateOf(PageSettings()) }
            injectSettings = { current = it }
            TypenTheme {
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
        val injected = PageMargins(left = Emu(2_000_000L), top = Emu(1_440_000L), right = Emu(1_440_000L), bottom = Emu(1_440_000L))
        injectSettings(PageSettings(margins = injected))
        composeRule.waitForIdle()

        // ⓒ 우측을 편집 commit(66mm) — 상단 클릭으로 blur. 여백 4면 무편집 gate 는 텍스트
        //   변경이 있는 commit 은 통과시키므로, base 재동기 관측을 gate 밖에서 유지한다.
        composeRule.onNodeWithText("우측").performScrollTo().performTextReplacement("66")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("상단").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "외부 유입 후 다음 commit 의 base 가 유입값(left=2,000,000)과 일치하지 않았다 " +
                "— 상류 변화 keying 이 다음 commit 을 옛 로컬 스냅샷에 가뒀다 — " +
                "실제=${recorded.last()}"
        )
            .that(recorded.last().left.value)
            .isEqualTo(2_000_000L)
    }

    // ===== T18 — 여백 4면 무편집 gate =====

    /**
     * (i) 표시 포맷 왕복 드리프트가 있는 seed(좌 600,000 EMU = 16.6667mm → 표시 "16.7" →
     * 재파싱 601,200, 드리프트 1,200 > `resolveCommittedEmu` tolerance 1)를 조작 없이 host
     * mount 만 해도, 여백 4면 무편집 gate 가 없으면 좌측 필드의 mount 시 무조건 commit
     * (`onFocusChanged(false)`)이 드리프트값을 그대로 dispatch 한다. gate 가 있으면 mount
     * 포함 총 발화 수가 0 이어야 한다 — `drop(mountBaseline)` 은 쓰지 않는다(mount 자체가
     * 관측 대상이다).
     */
    @Test
    fun `T18 mounting a drift-prone margin field alone dispatches nothing`() {
        val recorded = mutableListOf<PageMargins>()
        val seed = PageSettings(
            pageSize = PageSize.A4,
            margins = PageMargins(left = Emu(600_000L), top = Emu(1_440_000L), right = Emu(1_440_000L), bottom = Emu(1_440_000L))
        )
        hostWithoutFeedback(seed) { recorded += it }

        assertWithMessage(
            "드리프트 seed(좌 600,000) mount 단독이 commit 을 발화시켰다 — 여백 4면 무편집 " +
                "gate 가 없다(R47) — 실제 발화 건수=${recorded.size}, 값=$recorded"
        )
            .that(recorded)
            .isEmpty()
    }

    /**
     * (ii) 범위 밖 구세대 로드 문서(x6legacy — A5 전치 210x148mm, 상·하 2,663,999 EMU)를 조작
     * 없이 mount 만 해도, gate 가 없으면 무편집 mount 자체가 commit 을 발화시킨다 — 현행 HEAD
     * 에서는 발화 값이 seed 와 같아(상·하 = 2,663,999) 값 이동이 없고, 이 leg 이 잡는 결함은
     * "발화 자체" 다. D16 본문 하한이 얹힌 뒤에는 값도 함께 옮겨간다 — A5 전치 짧은 변
     * 5,328,000 에서 상단이 5,328,000 − 2,663,999 − 720,000 = 1,944,001 로 접혀 발행된다.
     * X-6 "조작 0회" 축과 같은 계열의 결함이다. gate 가 있으면 mount 포함 총 발화 수가 0
     * 이어야 한다.
     */
    @Test
    fun `T18 mounting a legacy out-of-range document alone dispatches nothing`() {
        val recorded = mutableListOf<PageMargins>()
        val seed = PageSettings(
            pageSize = PageSize(widthEmu = Emu(7_560_000L), heightEmu = Emu(5_328_000L)), // x6legacy — A5 전치
            margins = PageMargins(left = Emu(1_440_000L), top = Emu(2_663_999L), right = Emu(1_440_000L), bottom = Emu(2_663_999L))
        )
        hostWithoutFeedback(seed) { recorded += it }

        assertWithMessage(
            "x6legacy seed mount 단독이 commit 을 발화시켰다 — 여백 4면 무편집 gate 가 없다" +
                "(R47) — 실제 발화 건수=${recorded.size}, 값=$recorded"
        )
            .that(recorded)
            .isEmpty()
    }

    /**
     * (iii) 드리프트가 없는 정상 seed 에서도, mount 뒤 명시적 focus→unfocus(텍스트 교체 없음)
     * 를 한 번 더 거쳐도 gate 가 있으면 mount 포함 총 발화 수가 0 이어야 한다 — 무편집 blur
     * 트리거 자체가 gate 를 우회하지 않음을 mount 단독 케이스((i)(ii))와 별도로 고정한다.
     */
    @Test
    fun `T18 unedited focus then blur after mount dispatches nothing in total`() {
        val recorded = mutableListOf<PageMargins>()
        hostWithoutFeedback(PageSettings()) { recorded += it }

        composeRule.onNodeWithText("좌측").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("우측").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "mount + 무편집 focus→unfocus 총 발화 수가 0 이 아니다 — 여백 4면 무편집 gate 가 " +
                "없다(R47) — 실제 발화 건수=${recorded.size}, 값=$recorded"
        )
            .that(recorded)
            .isEmpty()
    }

    // ===== W1′ =====

    /**
     * cap 값 seed(좌 2,663,999 · 우 0 — 본문 20mm 보장 상한 `148mm-0mm-20mm=128mm` 안이라
     * 이 값에서는 접히지 않는다)에 표시값과 동치인 문자열("74")을 **타이핑**하고 blur 한다.
     * 무편집 blur 는 T18 gate 가 이미 0 건으로 봉인하므로, W1 이 잡던 ±1 EMU 표시 포맷 왕복
     * 드리프트(`resolveCommittedEmu`)의 관측력은 "값은 같지만 텍스트가 다른" 이 편집 경로로
     * 옮겨 보존한다 — gate 는 텍스트 동일성만 보므로 이 commit 은 gate 를 통과한다.
     */
    @Test
    fun `W1 prime typing an equal-value string into a cap-value margin field commits exactly once unchanged`() {
        val recorded = mutableListOf<PageMargins>()
        val seed = PageSettings(
            pageSize = PageSize(widthEmu = Emu(5_328_000L), heightEmu = Emu(7_560_000L)), // A5
            margins = PageMargins(left = Emu(2_663_999L), top = Emu(1_440_000L), right = Emu(0L), bottom = Emu(1_440_000L))
        )
        hostWithoutFeedback(seed) { recorded += it }

        // mount 잡음(gate 유무와 무관하게 안전한) 이후를 기준선으로 잡는다.
        val mountBaseline = recorded.size

        // 동치 문자열 타이핑("74" — 원값 74.00003mm... 표시 "74.0" 과 다른 텍스트) — 우측
        //   클릭으로 좌측 blur(=commit).
        composeRule.onNodeWithText("좌측").performScrollTo().performTextReplacement("74")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("우측").performScrollTo().performClick()
        composeRule.waitForIdle()

        val afterBlur = recorded.drop(mountBaseline)
        assertWithMessage(
            "동치 문자열 타이핑 commit 이 정확히 1건 발화해야 하는데 실제=${afterBlur.size}건 " +
                "이었다 — 값들=$afterBlur"
        )
            .that(afterBlur)
            .hasSize(1)
        assertWithMessage(
            "동치 문자열 commit 후 margins 가 원값(cap 리터럴 2,663,999)과 달라졌다 — " +
                "resolveCommittedEmu 의 ±1 EMU tolerance 흡수가 소실됐다 — 실제=${afterBlur.single()}"
        )
            .that(afterBlur.single())
            .isEqualTo(seed.margins)
    }

    // ===== 로케일 =====

    @Test
    fun `locale fixed formatMm renders a fractional mm margin with a dot decimal separator under GERMANY default locale`() {
        Locale.setDefault(Locale.GERMANY)
        val seed = PageSettings(
            margins = PageMargins(left = Emu(457_200L), top = Emu(1_440_000L), right = Emu(1_440_000L), bottom = Emu(1_440_000L))
        )
        hostWithoutFeedback(seed) {}

        // assertExists 를 먼저 세운다 — performScrollTo() 가 노드 미해소 시 자체 예외를 먼저
        //   던져 아래 진단 메시지가 도달 불가가 되기 때문이다(pre-fix RED 출력이 이를 실증).
        composeRule.onNodeWithText("12.7").assertExists(
            "GERMANY 기본 로케일 하에서 소수부가 있는 mm 값(12.7mm)이 점 소수점(\"12.7\")으로 " +
                "렌더되지 않았다 — formatMm 이 기본 로케일을 따른다(로케일 미고정, P21)"
        )
        composeRule.onNodeWithText("12.7").performScrollTo()
    }

    // ===== 필드 재표시 불변식 (빈 칸 잔존 폐쇄) =====

    /**
     * 필드를 지운(빈 칸) 뒤 blur 하면, commit 은 파싱 불가로 fallback(원값 무변동)을 emit 하지만
     * 필드 텍스트 state 는 그대로 빈 칸에 머문다 — "필드는 언제나 commit 확정값을 표시한다"는
     * 불변식이 아직 없기 때문이다. 오라클 3단: ⓐ 양성 컨트롤(clearance 가 blur 전에 실제로
     * 빈 칸을 만들었음 — 아니면 이후 단언이 부작위로 통과할 수 있다) ⓑ 본 오라클(blur 후 필드가
     * 원값 "40" 을 재표시) ⓒ 부작용 부재(추가 dispatch 없이 정확히 1건만 emit, emit 값은
     * 원값과 동일).
     */
    @Test
    fun `field redisplays the committed value after blur when cleared to empty`() {
        val recorded = mutableListOf<PageMargins>()
        val seed = PageSettings(
            margins = PageMargins(left = Emu(1_440_000L), top = Emu(1_440_000L), right = Emu(1_440_000L), bottom = Emu(1_440_000L))
        )
        hostWithoutFeedback(seed) { recorded += it }
        val mountBaseline = recorded.size

        // ⓐ 양성 컨트롤 — clearance 가 blur 전에 실제로 필드를 비웠음을 확정한다.
        composeRule.onNodeWithText("좌측").performScrollTo().performTextClearance()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("좌측").assert(
            hasText("40", substring = true).not()
        ) { "clearance 가 실효하지 않아 필드에 \"40\" 이 여전히 남아있다 — 양성 컨트롤 실패" }

        // blur — 우측 클릭으로 좌측 필드가 focus 를 잃는다(commit 트리거).
        composeRule.onNodeWithText("우측").performScrollTo().performClick()
        composeRule.waitForIdle()

        // ⓑ 본 오라클 — 빈 칸으로 남지 않고 commit 확정값("40")을 재표시해야 한다.
        composeRule.onNodeWithText("좌측").assertTextContains("40")

        // ⓒ 부작용 부재 — 이 blur 로 정확히 1건만 emit 되고, 그 값은 원값(fallback)과 같다.
        val afterBlur = recorded.drop(mountBaseline)
        assertWithMessage(
            "빈 칸 blur 로 정확히 1건이 emit 돼야 하는데 실제=${afterBlur.size}건이었다 — 허위 dispatch 혼입"
        )
            .that(afterBlur)
            .hasSize(1)
        assertWithMessage(
            "빈 칸 commit 은 fallback(원값) 그대로 emit 돼야 하는데 값이 달라졌다 — 실제=${afterBlur.last()}"
        )
            .that(afterBlur.last())
            .isEqualTo(seed.margins)
    }

    /**
     * R9 — **이미 상한(100mm)인 면**에 다시 상한 초과값("500")을 입력하고 blur 하면, commit 은
     * clamp 로 100mm 에 포화하지만 필드 텍스트는 재표시 없이 초과 입력값("500")에 머문다
     * (clamp 포화 시 미보정 텍스트 잔존).
     *
     * # seed 를 상한값으로 두는 이유 — 하네스가 모사하는 실 결선 조건
     *
     * 상한 seed 에서는 commit 의 emit 값이 상류 [PageSettings] 와 **동일**해지고, 그러면 실
     * 결선의 값 무변동 guard(`EditorScreen` 의 `onPageSettingsChanged`)가 dispatch 를 생략한다
     * — 상류가 바뀌지 않으니 `MarginInputFields` 의 상류 변화 keying(재키잉)도 일어나지 않아
     * 잘못된 텍스트가 **지속**된다. 이것이 재표시 불변식이 없을 때 실제로 남는 R9 다.
     *
     * seed 가 상한 미만(예: 40mm)이면 emit ≠ 상류라 dispatch 가 성립하고, 상류 왕복이 필드를
     * 재키잉해 텍스트를 복원해버린다 — 잔존이 왕복 창 동안만 보이는 일시 현상으로 축소되므로
     * 그 seed 로는 지속 결함을 모사하지 못한다.
     *
     * 오라클 3단은 위 빈 칸 케이스와 동형이다.
     */
    @Test
    fun `field already at the max margin redisplays the clamped value after blur on an over-max re-entry`() {
        val recorded = mutableListOf<PageMargins>()
        // 좌측을 상한(100mm)으로 seed — commit emit 이 상류와 동일해져 실 결선에서 dispatch 가
        //   생략되는(=재키잉 부재) 조건을 모사한다. A4 폭 7,560,000 EMU 기준 100+40mm 는 I-P2 충족.
        val seed = PageSettings(
            margins = PageMargins(left = Emu(3_600_000L), top = Emu(1_440_000L), right = Emu(1_440_000L), bottom = Emu(1_440_000L))
        )
        hostWithoutFeedback(seed) { recorded += it }
        val mountBaseline = recorded.size

        // ⓐ 양성 컨트롤 — 입력이 blur 전에 실제로 "500" 으로 반영됐음을 확정한다(seed 표시값
        //   "100" 이 그대로 남아있으면 ⓑ 가 부작위로 통과할 수 있다).
        composeRule.onNodeWithText("좌측").performScrollTo().performTextReplacement("500")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("좌측").assertTextContains("500")

        // blur — 우측 클릭으로 좌측 필드가 focus 를 잃는다(commit 트리거, clamp 포화 발생).
        composeRule.onNodeWithText("우측").performScrollTo().performClick()
        composeRule.waitForIdle()

        // ⓑ 본 오라클 — 미보정 "500" 이 아니라 clamp 결과("100")를 재표시해야 한다.
        composeRule.onNodeWithText("좌측").assertTextContains("100")
        composeRule.onNodeWithText("좌측").assert(
            hasText("500", substring = true).not()
        ) { "clamp 포화 후에도 필드가 미보정 입력값 \"500\" 을 여전히 표시한다(R9)" }

        // ⓒ 부작용 부재 — 이 blur 로 정확히 1건만 emit 되고, clamp 상한(100mm=3,600,000)에
        //   포화하며, 그 emit 은 상류 seed 와 동일하다(=실 결선의 dispatch 생략 조건 성립).
        val afterBlur = recorded.drop(mountBaseline)
        assertWithMessage(
            "초과값 blur 로 정확히 1건이 emit 돼야 하는데 실제=${afterBlur.size}건이었다 — 허위 dispatch 혼입"
        )
            .that(afterBlur)
            .hasSize(1)
        assertWithMessage(
            "초과값 commit 이 100mm 상한(3,600,000 EMU)에 포화하지 않았다 — 실제=${afterBlur.last().left}"
        )
            .that(afterBlur.last().left.value)
            .isEqualTo(3_600_000L)
        assertWithMessage(
            "emit 이 상류 seed 와 달라졌다 — 실 결선의 값 무변동 guard 가 dispatch 를 생략하는 " +
                "조건(emit == 상류)이 모사되지 않아 이 케이스가 지속 R9 를 대표하지 못한다 — " +
                "실제=${afterBlur.last()}"
        )
            .that(afterBlur.last())
            .isEqualTo(seed.margins)
    }

    // ===== 정수 제한 — 입력은 정수 mm, 표시는 저장값 실값 =====

    /** 태그 없는 mm 필드 — 라벨 텍스트로 식별한 노드의 현재 표시값. */
    private fun fieldValueText(label: String): String? =
        composeRule.onNodeWithText(label).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.EditableText)?.text

    /**
     * 소수 표시값(NARROW 12.7mm = 457,200 EMU → `"12.7"`)의 꼬리 한 자를 지우는 편집
     * (`"12."`) — 소수부가 떨어져 필드가 `"12"` 가 돼야 한다. 소수점이 남은 `"12."` 를
     * 그대로 받는 필터(개정 전 `^\d*\.?\d*$`)면 필드가 `"12."` 에 머물러 RED 다. blur 후
     * commit 값은 12mm(432,000)이고, 표시는 그 확정값 `"12"` 다.
     */
    @Test
    fun `editing a fractional margin display by deleting its last digit drops the fraction to the integer part`() {
        val recorded = mutableListOf<PageMargins>()
        val seed = PageSettings(
            margins = PageMargins(left = Emu(457_200L), top = Emu(1_440_000L), right = Emu(1_440_000L), bottom = Emu(1_440_000L))
        )
        hostWithoutFeedback(seed) { recorded += it }
        val mountBaseline = recorded.size

        composeRule.onNodeWithText("좌측").performScrollTo().performTextReplacement("12.")
        composeRule.waitForIdle()
        assertWithMessage(
            "소수 표시값 \"12.7\" 의 꼬리 한 자를 지운 편집(\"12.\")에서 소수부가 떨어지지 않았다 — " +
                "입력 필터가 소수점을 통과시킨다 — 실제=\"${fieldValueText("좌측")}\""
        )
            .that(fieldValueText("좌측"))
            .isEqualTo("12")

        composeRule.onNodeWithText("우측").performScrollTo().performClick()
        composeRule.waitForIdle()

        val afterBlur = recorded.drop(mountBaseline)
        assertWithMessage("blur 로 정확히 1건이 emit 돼야 하는데 실제=${afterBlur.size}건 — 값들=$afterBlur")
            .that(afterBlur)
            .hasSize(1)
        assertWithMessage("commit 값이 12mm(432,000 EMU)가 아니다 — 실제=${afterBlur.single().left}")
            .that(afterBlur.single().left.value)
            .isEqualTo(432_000L)
        assertWithMessage("commit 후 필드가 확정값 \"12\" 를 표시하지 않는다 — 실제=\"${fieldValueText("좌측")}\"")
            .that(fieldValueText("좌측"))
            .isEqualTo("12")
    }

    /**
     * 소수 표시값 `"12.7"` 뒤에 한 자를 덧붙이는 편집(`"12.75"`) — 같은 규칙으로 소수부가
     * 떨어져 `"12"` 가 된다(덧붙인 자리는 소수부와 함께 버려진다). 개정 전 필터는 `"12.75"`
     * 를 받아 12.75mm(459,000)를 commit 하므로 표시·값 두 단언이 모두 RED 다.
     */
    @Test
    fun `editing a fractional margin display by appending a digit drops the fraction and the appended digit`() {
        val recorded = mutableListOf<PageMargins>()
        val seed = PageSettings(
            margins = PageMargins(left = Emu(457_200L), top = Emu(1_440_000L), right = Emu(1_440_000L), bottom = Emu(1_440_000L))
        )
        hostWithoutFeedback(seed) { recorded += it }
        val mountBaseline = recorded.size

        composeRule.onNodeWithText("좌측").performScrollTo().performTextReplacement("12.75")
        composeRule.waitForIdle()
        assertWithMessage(
            "소수 표시값 \"12.7\" 에 한 자를 덧붙인 편집(\"12.75\")에서 소수부가 떨어지지 않았다 — " +
                "실제=\"${fieldValueText("좌측")}\""
        )
            .that(fieldValueText("좌측"))
            .isEqualTo("12")

        composeRule.onNodeWithText("우측").performScrollTo().performClick()
        composeRule.waitForIdle()

        val afterBlur = recorded.drop(mountBaseline)
        assertWithMessage("blur 로 정확히 1건이 emit 돼야 하는데 실제=${afterBlur.size}건 — 값들=$afterBlur")
            .that(afterBlur)
            .hasSize(1)
        assertWithMessage(
            "commit 값이 12mm(432,000 EMU)가 아니다 — 소수 입력이 commit 까지 도달했다 — 실제=${afterBlur.single().left}"
        )
            .that(afterBlur.single().left.value)
            .isEqualTo(432_000L)
    }

    /**
     * 정수 표시값(`"40"`)에 소수점을 넣는 편집(`"4.0"`)은 **거부**돼 필드가 `"40"` 그대로다 —
     * 절사 규칙을 정수 표시 필드에도 적용했다면 `"4"` 로 값이 바뀐다(소수점 뒤 `0` 소실).
     * blur 는 무편집 gate 에 걸려 발행 0 이어야 한다. 개정 전 필터는 `"4.0"` 을 받아 4mm
     * (144,000)를 emit 하므로 표시·발행 두 단언이 RED 다.
     */
    @Test
    fun `inserting a decimal point into an integer margin display is rejected rather than truncated`() {
        val recorded = mutableListOf<PageMargins>()
        hostWithoutFeedback(PageSettings()) { recorded += it }

        composeRule.onNodeWithText("좌측").performScrollTo().performTextReplacement("4.0")
        composeRule.waitForIdle()
        assertWithMessage(
            "정수 표시값 \"40\" 에 소수점을 넣은 편집(\"4.0\")이 거부되지 않았다 — 실제=" +
                "\"${fieldValueText("좌측")}\" (\"4\" 면 절사가 정수 필드까지 번진 것, \"4.0\" 이면 필터가 소수점을 받은 것)"
        )
            .that(fieldValueText("좌측"))
            .isEqualTo("40")

        composeRule.onNodeWithText("우측").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "거부된 편집 뒤 blur 가 발행을 일으켰다 — 무편집 gate 를 지나야 한다 — 실제 발화 건수=" +
                "${recorded.size}, 값=$recorded"
        )
            .that(recorded)
            .isEmpty()
    }

    /**
     * 소수 표시값 `"12.7"` 필드를 건드리지 않고 focus→blur 만 해도 발행 0 · 표시 무변동이다 —
     * 정수 제한이 무편집 경로에서 반올림·재commit 을 유발하면 회귀다(표시는 저장값 실값 —
     * 표시를 위해 반올림하지 않는다).
     */
    @Test
    fun `unedited focus then blur on a fractional margin display dispatches nothing and keeps the fraction`() {
        val recorded = mutableListOf<PageMargins>()
        val seed = PageSettings(
            margins = PageMargins(left = Emu(457_200L), top = Emu(1_440_000L), right = Emu(1_440_000L), bottom = Emu(1_440_000L))
        )
        hostWithoutFeedback(seed) { recorded += it }

        composeRule.onNodeWithText("좌측").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("우측").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "소수 표시 필드의 무편집 focus→blur 가 발행을 일으켰다 — 실제 발화 건수=${recorded.size}, 값=$recorded"
        )
            .that(recorded)
            .isEmpty()
        assertWithMessage("무편집 focus→blur 뒤 소수 표시 \"12.7\" 이 바뀌었다 — 실제=\"${fieldValueText("좌측")}\"")
            .that(fieldValueText("좌측"))
            .isEqualTo("12.7")
    }
}
