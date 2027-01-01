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
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.PageSizePreset
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.core.ui.theme.TypenTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [LayoutTab] 용지 크기 사용자 정의 폭·높이 mm 필드([PageSizeInputFields]) 회귀 가드 —
 * T29(표출)·T31/T32(commit·여백 clamp 연동)·T33(UI 하한/상한 범위 · 정수 제한 · 로드 값 실값
 * 표시)·T37(소프트 Done 의 blur 계약)·T46(프리셋 host 의 필드 부재).
 *
 * # 하네스 — raw/dispatched 2채널
 *
 * [hostLayoutTab] 은 [LayoutTabPresetDropdownTest.hostLayoutTab] 과 동형이다 — 값-무변동
 * guard **이전**(`onRawInvoked`)과 guard 통과 뒤(`onDispatched`)를 분리해 노출한다. T32 는
 * 두 채널의 값이 동일함을 확인해 `withPageSize` 단일 관문 경유를 증명한다.
 *
 * [hostWithoutFeedback] 은 [LayoutTabMarginCommitTest.hostWithoutFeedback] 동형이다 —
 * host 가 `currentPageSettings` 를 되먹이지 않는 상태에서 로컬 committed snapshot 만으로
 * 연속 commit 이 이전 변경을 잃지 않음을 잰다(T31 의 W6 동형 케이스).
 *
 * # 테스트 환경
 *
 * `RobolectricTestRunner` + `@Config(manifest = Config.NONE,
 * qualifiers = "w1280dp-h800dp-land")` — 형제 규약(`LayoutTabPresetDropdownTest`) 동형.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h800dp-land")
class LayoutTabPageSizeInputTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private fun hostLayoutTab(
        seed: PageSettings,
        seedPreset: PageSizePreset? = null,
        onRawInvoked: (PageSettings) -> Unit = {},
        onDispatched: (PageSettings) -> Unit = {}
    ) {
        composeRule.setContent {
            var settings by remember { mutableStateOf(seed) }
            var preset by remember { mutableStateOf(seedPreset) }
            TypenTheme {
                LayoutTab(
                    currentPageSettings = settings,
                    onPageSettingsChanged = { newSettings ->
                        onRawInvoked(newSettings)
                        if (newSettings != settings) {
                            settings = newSettings
                            onDispatched(newSettings)
                        }
                    },
                    selectedPageSizePreset = preset,
                    onPageSizePresetSelected = { preset = it },
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeRule.waitForIdle()
    }

    /**
     * host 가 `currentPageSettings` 를 되먹이지 않는다 — pageSize 는 테스트 전 구간 고정.
     *
     * @param onClaim 폭·높이 mm 필드의 편집형 양보(claim) 전이마다(획득=true/상실=false)
     * 전달받는 캡처 콜백 — 미지정 시 무시.
     */
    private fun hostWithoutFeedback(
        seed: PageSettings,
        onClaim: (Boolean) -> Unit = {},
        onEmitted: (PageSettings) -> Unit
    ) {
        composeRule.setContent {
            TypenTheme {
                LayoutTab(
                    currentPageSettings = seed,
                    onPageSettingsChanged = { onEmitted(it) },
                    selectedPageSizePreset = PageSizePreset.CUSTOM,
                    onFocusClaimChanged = onClaim,
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeRule.waitForIdle()
    }

    // ===== T29 — 표출 =====

    /**
     * ⓐ A4 host + `selectedPageSizePreset = CUSTOM` 명시 seed → "폭" "210"·"높이" "297" 표출,
     * 방향 세그먼트 부재, 앵커 "사용자 정의".
     */
    @Test
    fun `T29a explicit CUSTOM seed on A4 host shows width 210 and height 297 with no orientation segment`() {
        hostLayoutTab(PageSettings(), seedPreset = PageSizePreset.CUSTOM) {}

        assertWithMessage(
            "\"폭\" 필드 표시값이 A4 폭(7,560,000 EMU) 의 표시 문자열 \"210\" 이 아니다 — 실제=" +
                "\"${fieldValueText("폭")}\""
        )
            .that(fieldValueText("폭"))
            .isEqualTo("210")
        assertWithMessage(
            "\"높이\" 필드 표시값이 A4 높이(10,692,000 EMU) 의 표시 문자열 \"297\" 이 아니다 — " +
                "실제=\"${fieldValueText("높이")}\""
        )
            .that(fieldValueText("높이"))
            .isEqualTo("297")

        composeRule.onNodeWithTag(LayoutTabTestTags.ORIENTATION_TALL).assertDoesNotExist()
        composeRule.onNodeWithTag(LayoutTabTestTags.ORIENTATION_WIDE).assertDoesNotExist()

        assertWithMessage(
            "명시 CUSTOM seed(A4 값) 의 용지 앵커가 \"사용자 정의\" 를 표시하지 않는다 — " +
                "실제=\"${anchorText(LayoutTabTestTags.PAGE_SIZE_ANCHOR)}\""
        )
            .that(anchorText(LayoutTabTestTags.PAGE_SIZE_ANCHOR))
            .isEqualTo("사용자 정의")
    }

    /** ⓑ 정사각 host(7,200,000²) + seed `null` → 같은 표출("200"/"200") — 파생 CUSTOM. */
    @Test
    fun `T29b square host with null seed shows width 200 and height 200 via derived CUSTOM`() {
        val squarePageSize = PageSize(widthEmu = Emu(7_200_000L), heightEmu = Emu(7_200_000L))
        hostLayoutTab(PageSettings(pageSize = squarePageSize)) {}

        assertWithMessage(
            "정사각 host 의 \"폭\" 필드 표시값이 \"200\" 이 아니다 — 실제=\"${fieldValueText("폭")}\""
        )
            .that(fieldValueText("폭"))
            .isEqualTo("200")
        assertWithMessage(
            "정사각 host 의 \"높이\" 필드 표시값이 \"200\" 이 아니다 — 실제=" +
                "\"${fieldValueText("높이")}\""
        )
            .that(fieldValueText("높이"))
            .isEqualTo("200")
    }

    /** 태그 없는 mm 필드 — 라벨 텍스트로 식별한 노드의 현재 표시값. */
    private fun fieldValueText(label: String): String? =
        composeRule.onNodeWithText(label).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.EditableText)?.text

    /** 태그로 식별한 앵커 노드의 현재 표시값([SemanticsProperties.EditableText]). */
    private fun anchorText(tag: String): String? =
        composeRule.onNodeWithTag(tag).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.EditableText)?.text

    // ===== T31 — commit =====

    @Test
    fun `T31 committing width then height on A4 host round-trips through withPageSize while margins stay unchanged`() {
        val dispatched = mutableListOf<PageSettings>()
        hostLayoutTab(PageSettings(), seedPreset = PageSizePreset.CUSTOM) { dispatched += it }

        composeRule.onNodeWithText("폭").performScrollTo().performTextReplacement("200")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("높이").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "폭 200 commit 후 dispatched pageSize 가 (7,200,000, 10,692,000) 이 아니다 — " +
                "실제=${dispatched.lastOrNull()?.pageSize}"
        )
            .that(dispatched.last().pageSize)
            .isEqualTo(PageSize(widthEmu = Emu(7_200_000L), heightEmu = Emu(10_692_000L)))
        assertWithMessage(
            "폭 commit 이 여백(40mm 4면) 을 건드렸다 — 실제=${dispatched.last().margins}"
        )
            .that(dispatched.last().margins)
            .isEqualTo(PageMargins.DEFAULT_40MM)

        composeRule.onNodeWithText("높이").performScrollTo().performTextReplacement("200")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("폭").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "높이 200 commit 후 dispatched pageSize 가 (7,200,000, 7,200,000) 이 아니다 — " +
                "실제=${dispatched.lastOrNull()?.pageSize}"
        )
            .that(dispatched.last().pageSize)
            .isEqualTo(PageSize(widthEmu = Emu(7_200_000L), heightEmu = Emu(7_200_000L)))
    }

    /**
     * T31 — W6 동형. 상류가 되먹여지지 않는 상태에서 폭 commit → 높이 commit(첫 변경을
     * 잃지 않고) → 두 번째 emit 이 (7,200,000, 7,200,000) 이어야 한다(첫 변경 포함).
     */
    @Test
    fun `T31 W6-equivalent second commit includes the first change across a stale-upstream window`() {
        val emitted = mutableListOf<PageSettings>()
        hostWithoutFeedback(PageSettings()) { emitted += it }

        composeRule.onNodeWithText("폭").performScrollTo().performTextReplacement("200")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("높이").performScrollTo().performClick()
        composeRule.waitForIdle()

        // 높이에 텍스트만 입력(아직 blur 안 함) — PageSizeInputFields recomposition 강제.
        composeRule.onNodeWithText("높이").performTextReplacement("200")
        composeRule.waitForIdle()

        composeRule.onNodeWithText("폭").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "두 번째 commit(높이) 의 emit pageSize 가 첫 번째 commit(폭=7,200,000)을 " +
                "포함하지 않았다 — stale pageSize 캡처로 첫 변경이 소실됐다(W6) — 실제=" +
                "${emitted.lastOrNull()?.pageSize}"
        )
            .that(emitted.last().pageSize)
            .isEqualTo(PageSize(widthEmu = Emu(7_200_000L), heightEmu = Emu(7_200_000L)))
    }

    // ===== T32 — 여백 clamp 연동 =====

    /**
     * seed 여백(좌 3,600,000 · 우 0)은 `withPageSize`(minContent=1)만으로는 흡수되지 않는
     * 위반을 만들어(cap 1,799,999) `withContentFloor`(minContent=720,000) 2단 cascade 가
     * 둘 다 실행되는 경로를 잰다 — 100mm(3,600,000) 자체는 개정 전후 범위 모두 안이라 이
     * 재설계본은 범위 상수와 무관한 UI cascade 봉인이며 pre-fix 에도 GREEN 이다(R69).
     */
    @Test
    fun `T32 committing a width whose seed margins violate both cascade stages runs withPageSize then withContentFloor`() {
        val raw = mutableListOf<PageSettings>()
        val dispatched = mutableListOf<PageSettings>()
        hostLayoutTab(
            PageSettings(
                pageSize = PageSize.A4,
                margins = PageMargins(left = Emu(3_600_000L), top = Emu(1_440_000L), right = Emu(0L), bottom = Emu(1_440_000L))
            ),
            seedPreset = PageSizePreset.CUSTOM,
            onRawInvoked = { raw += it },
            onDispatched = { dispatched += it }
        )

        composeRule.onNodeWithText("폭").performScrollTo().performTextReplacement("100")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("높이").performScrollTo().performClick()
        composeRule.waitForIdle()

        val expectedPageSize = PageSize(widthEmu = Emu(3_600_000L), heightEmu = Emu(10_692_000L))
        val expectedMargins = PageMargins(
            left = Emu(1_440_000L), top = Emu(1_440_000L), right = Emu(1_440_000L), bottom = Emu(1_440_000L)
        )

        assertWithMessage(
            "폭 100 commit 후 dispatched pageSize 가 (3,600,000, 10,692,000) 이 아니다 — " +
                "실제=${dispatched.lastOrNull()?.pageSize}"
        )
            .that(dispatched.last().pageSize)
            .isEqualTo(expectedPageSize)
        assertWithMessage(
            "폭 100 commit 후 dispatched margins 가 두 단 cascade(withPageSize 의 1,799,999 " +
                "→ withContentFloor 의 1,440,000)를 모두 거치지 않았다 — 실제=" +
                "${dispatched.last().margins}"
        )
            .that(dispatched.last().margins)
            .isEqualTo(expectedMargins)

        assertWithMessage(
            "raw 채널의 값이 dispatched 채널과 다르다 — LayoutTab 이 withPageSize 로 조립하지 " +
                "않고 다른 경로로 값을 만들었을 수 있다 — raw=${raw.lastOrNull()?.pageSize}, " +
                "dispatched=${dispatched.last().pageSize}"
        )
            .that(raw.last().pageSize)
            .isEqualTo(dispatched.last().pageSize)
        assertThat(raw.last().margins).isEqualTo(dispatched.last().margins)
    }

    // ===== T33 — UI 범위 clamp(하한·상한·파싱 실패·무편집 gate) =====

    /**
     * 새 하한(3,600,000) 은 "본문 하한 + NORMAL 여백 축별 합" 과 정확히 등호로 성립하도록
     * 설계됐다(`LayoutTabMarginClampTest` 부등식 가드) — 그래서 기본 40mm 여백(seed)은
     * 폭이 하한으로 clamp 돼도 **추가로 절사되지 않는다**(등호는 `>` 위반이 아니다).
     */
    @Test
    fun `T33 width 0 clamps to lower bound 100 without an additional margin cascade at the exact floor`() {
        val dispatched = mutableListOf<PageSettings>()
        hostLayoutTab(PageSettings(), seedPreset = PageSizePreset.CUSTOM) { dispatched += it }

        composeRule.onNodeWithText("폭").performScrollTo().performTextReplacement("0")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("높이").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "폭 \"0\" commit 후 dispatched pageSize 가 (3,600,000, 10,692,000) 이 아니다 — " +
                "실제=${dispatched.lastOrNull()?.pageSize}"
        )
            .that(dispatched.last().pageSize)
            .isEqualTo(PageSize(widthEmu = Emu(3_600_000L), heightEmu = Emu(10_692_000L)))
        assertWithMessage(
            "폭 \"0\" commit 후 dispatched margins 가 기본 40mm(1,440,000) 에서 절사됐다 — " +
                "새 하한(3,600,000) − 본문 하한(720,000) = NORMAL 여백 폭 합(2,880,000) 으로 " +
                "등호라 `>` 위반이 아니어서 clamp 를 유발하지 않는다 — 실제=${dispatched.last().margins}"
        )
            .that(dispatched.last().margins)
            .isEqualTo(
                PageMargins(left = Emu(1_440_000L), top = Emu(1_440_000L), right = Emu(1_440_000L), bottom = Emu(1_440_000L))
            )
        assertWithMessage(
            "폭 \"0\" commit 후 필드 표시가 \"100\" 으로 재표시되지 않았다 — 실제=" +
                "\"${fieldValueText("폭")}\""
        )
            .that(fieldValueText("폭"))
            .isEqualTo("100")
    }

    @Test
    fun `T33 width 3000 clamps to upper bound literal 1500`() {
        val dispatched = mutableListOf<PageSettings>()
        hostLayoutTab(PageSettings(), seedPreset = PageSizePreset.CUSTOM) { dispatched += it }

        composeRule.onNodeWithText("폭").performScrollTo().performTextReplacement("3000")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("높이").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "폭 \"3000\" commit 후 dispatched pageSize.widthEmu 가 54,000,000 이 아니다 — 실제=" +
                "${dispatched.lastOrNull()?.pageSize?.widthEmu}"
        )
            .that(dispatched.last().pageSize.widthEmu.value)
            .isEqualTo(54_000_000L)
        assertWithMessage(
            "폭 \"3000\" commit 후 필드 표시가 \"1500\" 으로 재표시되지 않았다 — 실제=" +
                "\"${fieldValueText("폭")}\""
        )
            .that(fieldValueText("폭"))
            .isEqualTo("1500")
    }

    /** 범위 안 정사각 형상(300mm x 300mm)은 clamp 없이 그대로 수용된다. */
    @Test
    fun `T33 square 300 by 300 within range is accepted without clamping`() {
        val dispatched = mutableListOf<PageSettings>()
        hostLayoutTab(PageSettings(), seedPreset = PageSizePreset.CUSTOM) { dispatched += it }

        composeRule.onNodeWithText("폭").performScrollTo().performTextReplacement("300")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("높이").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("높이").performScrollTo().performTextReplacement("300")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("폭").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "정사각 300mm x 300mm 가 clamp 없이 그대로 수용되지 않았다 — 실제=" +
                "${dispatched.lastOrNull()?.pageSize}"
        )
            .that(dispatched.last().pageSize)
            .isEqualTo(PageSize(widthEmu = Emu(10_800_000L), heightEmu = Emu(10_800_000L)))
    }

    /** 범위 양끝의 극단 종횡비(폭 100mm x 높이 1,500mm)도 범위 안이면 그대로 수용된다. */
    @Test
    fun `T33 extreme aspect ratio width 100 height 1500 within range is accepted`() {
        val dispatched = mutableListOf<PageSettings>()
        hostLayoutTab(PageSettings(), seedPreset = PageSizePreset.CUSTOM) { dispatched += it }

        composeRule.onNodeWithText("폭").performScrollTo().performTextReplacement("100")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("높이").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("높이").performScrollTo().performTextReplacement("1500")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("폭").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "극단 종횡비 폭 100mm x 높이 1,500mm 가 그대로 수용되지 않았다 — 실제=" +
                "${dispatched.lastOrNull()?.pageSize}"
        )
            .that(dispatched.last().pageSize)
            .isEqualTo(PageSize(widthEmu = Emu(3_600_000L), heightEmu = Emu(54_000_000L)))
    }

    /**
     * 정수 제한 — 소수 입력 `"99.9"` 는 입력 필터가 거부해 필드 상태가 바뀌지 않고, blur 는
     * 무편집 gate 로 발행 0 이다(표시는 원값 `"210"` 유지). 개정 전 필터(`^\d*\.?\d*$`)는
     * `"99.9"` 를 받아 하한 clamp 3,600,000 을 dispatch 하고 `"100"` 을 재표시하므로 세 단언이
     * 모두 RED 다. 하한 최근접 clamp 축 자체는 정수 leg(`"99"` → `"100"`)가 그대로 진다 —
     * 이 케이스가 재는 것은 "소수 문자열이 commit 경로에 도달하지 않는다" 다. 비수치 `"abc"`
     * 거부 leg 와 달리 숫자·소수점만으로 이뤄진 문자열이라, 소수점 통과 필터에서만 RED 가
     * 나는 판별 leg 다.
     */
    @Test
    fun `T33 decimal width input 99point9 is rejected by the integer filter and dispatches nothing`() {
        val dispatched = mutableListOf<PageSettings>()
        hostLayoutTab(PageSettings(), seedPreset = PageSizePreset.CUSTOM) { dispatched += it }

        composeRule.onNodeWithText("폭").performScrollTo().performTextReplacement("99.9")
        composeRule.waitForIdle()
        assertWithMessage(
            "소수 입력 \"99.9\" 가 입력 필터를 통과해 필드 상태를 바꿨다 — 실제=\"${fieldValueText("폭")}\""
        )
            .that(fieldValueText("폭"))
            .isEqualTo("210")

        composeRule.onNodeWithText("높이").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "소수 입력 \"99.9\" 뒤 blur 가 dispatch 를 발생시켰다 — 소수 문자열이 commit 경로에 " +
                "도달했다 — 실제 dispatch=${dispatched.map { it.pageSize }}"
        )
            .that(dispatched)
            .isEmpty()
        assertWithMessage(
            "소수 입력 거부 뒤 필드 표시가 원값 \"210\" 이 아니다 — 실제=\"${fieldValueText("폭")}\""
        )
            .that(fieldValueText("폭"))
            .isEqualTo("210")
    }

    /** mm 정수 레벨 최근접 경계 — 하한(100mm) 바로 아래 정수 mm 입력도 하한으로 clamp 된다. */
    @Test
    fun `T33 width 99 nearest mm boundary clamps up to lower bound 100`() {
        val dispatched = mutableListOf<PageSettings>()
        hostLayoutTab(PageSettings(), seedPreset = PageSizePreset.CUSTOM) { dispatched += it }

        composeRule.onNodeWithText("폭").performScrollTo().performTextReplacement("99")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("높이").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "폭 \"99\"(3,564,000) commit 후 dispatched widthEmu 가 하한(3,600,000) 으로 " +
                "clamp 되지 않았다 — 실제=${dispatched.lastOrNull()?.pageSize?.widthEmu}"
        )
            .that(dispatched.last().pageSize.widthEmu.value)
            .isEqualTo(3_600_000L)
        assertWithMessage(
            "폭 \"99\" commit 후 필드 표시가 \"100\" 으로 재표시되지 않았다 — 실제=" +
                "\"${fieldValueText("폭")}\""
        )
            .that(fieldValueText("폭"))
            .isEqualTo("100")
    }

    /** mm 정수 레벨 최근접 경계 — 상한(1,500mm) 바로 위 정수 mm 입력도 상한으로 clamp 된다. */
    @Test
    fun `T33 width 1501 nearest mm boundary clamps down to upper bound 1500`() {
        val dispatched = mutableListOf<PageSettings>()
        hostLayoutTab(PageSettings(), seedPreset = PageSizePreset.CUSTOM) { dispatched += it }

        composeRule.onNodeWithText("폭").performScrollTo().performTextReplacement("1501")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("높이").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "폭 \"1501\"(54,036,000) commit 후 dispatched widthEmu 가 상한(54,000,000) 으로 " +
                "clamp 되지 않았다 — 실제=${dispatched.lastOrNull()?.pageSize?.widthEmu}"
        )
            .that(dispatched.last().pageSize.widthEmu.value)
            .isEqualTo(54_000_000L)
        assertWithMessage(
            "폭 \"1501\" commit 후 필드 표시가 \"1500\" 으로 재표시되지 않았다 — 실제=" +
                "\"${fieldValueText("폭")}\""
        )
            .that(fieldValueText("폭"))
            .isEqualTo("1500")
    }

    /**
     * P67 — `detectPageSizePreset` 의 `Long → Int` 좁힘이 손편집 초과 치수를 카탈로그와
     * 우연히 일치시켜 CUSTOM 대신 다른 프리셋으로 오라벨할 수 있었다. `Int` 로 좁히면
     * 하위 32비트가 A4 EMU 와 정확히 같아지는 값(A4 리터럴 + 2^32)으로 재현한다 — D15 가
     * 이 범위 밖 로드를 계약 경로로 승격시켰으므로 이 좁힘은 잠복 결함이었다.
     */
    @Test
    fun `T33 an int-overflowing width that would wrap to the A4 literal is still detected as CUSTOM`() {
        val overflowWidth = 7_560_000L + 4_294_967_296L // toInt() 좁힘 시 A4 폭과 wrap-일치
        val overflowHeight = 10_692_000L + 4_294_967_296L // toInt() 좁힘 시 A4 높이와 wrap-일치
        hostLayoutTab(
            PageSettings(pageSize = PageSize(widthEmu = Emu(overflowWidth), heightEmu = Emu(overflowHeight)))
        ) {}

        assertWithMessage(
            "Int 좁힘 시 A4 EMU 와 우연히 일치하는 초과 치수(폭=$overflowWidth)가 CUSTOM 이 " +
                "아니라 다른 프리셋으로 오라벨됐다 — 실제 앵커=" +
                "\"${anchorText(LayoutTabTestTags.PAGE_SIZE_ANCHOR)}\""
        )
            .that(anchorText(LayoutTabTestTags.PAGE_SIZE_ANCHOR))
            .isEqualTo("사용자 정의")
    }

    /**
     * `MmTextField` 의 입력 필터(`LayoutTab.kt` `MmInputTransformation`)가 "abc" 를 애초에
     * 거부해 `widthState` 텍스트가 전혀 바뀌지 않는다 — blur 시 표시 텍스트가 committed 값의
     * 표시 문자열과 그대로 같아 P28 무편집 gate 가 `parseMmToEmu` 호출 전에 되돌아간다.
     * 즉 이 케이스는 `parseMmToEmu` 의 파싱 실패 fallback 축을 재지 **않는다** — 입력 필터와
     * P28 gate 의 조합만 잰다. fallback 축 자체는 아래 빈 문자열 커밋 케이스가 잰다.
     */
    @Test
    fun `T33 non-numeric width input is rejected by the input filter before parseMmToEmu ever runs`() {
        val dispatched = mutableListOf<PageSettings>()
        hostLayoutTab(PageSettings(), seedPreset = PageSizePreset.CUSTOM) { dispatched += it }

        composeRule.onNodeWithText("폭").performScrollTo().performTextReplacement("abc")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("높이").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "\"abc\" 입력 commit 이 dispatch 를 발생시켰다 — 입력 필터가 거부해 필드 상태가 " +
                "무변경이어야 한다 — 실제 dispatch 건수=${dispatched.size}"
        )
            .that(dispatched)
            .isEmpty()
        assertWithMessage(
            "\"abc\" 입력 commit 후 필드 표시가 원값 \"210\" 으로 복귀하지 않았다 — 실제=" +
                "\"${fieldValueText("폭")}\""
        )
            .that(fieldValueText("폭"))
            .isEqualTo("210")
    }

    /**
     * 입력 필터가 실제로 허용하는 유일한 비수치 값인 빈 문자열을 커밋한다 — `widthText` 가
     * committed 값의 표시 문자열과 달라 P28 gate 를 통과하고, `parseMmToEmu` 가 빈 문자열을
     * `toFloatOrNull() == null` 로 판정해 `fallbackEmu`(직전 committed 값)를 반환한다.
     * `next`(재조립된 `PageSize`)가 직전 committed 값과 완전히 동일하므로 `LayoutTab` 은
     * raw 채널(`onPageSettingsChanged`)을 값-무변동인 채로 1회 발화한다 — `withPageSize`
     * 호출부(`LayoutTab.kt` `PageSizeInputFields` 의 `onPageSizeChanged`)에는 guard 가
     * 없다. 흡수는 `withPageSize` **하류** 의 값-무변동 guard 가 한다: 프로덕션은
     * `EditorViewModel.applyPageSettingsToCurrentPage` 의 `newPageSettings ==
     * owner.pageSettings` 조기 반환이고, 본 하네스는 `onDispatched` 앞 `newSettings !=
     * settings` 비교가 그 자리를 모사한다. 필드 표시는 직전 committed 값("210")으로
     * 되돌아간다 — `parseMmToEmu` fallback 축을 실제로 재는 케이스는 이것 하나다.
     */
    @Test
    fun `T33 blank width commit falls back to the prior committed value via parseMmToEmu and dispatches nothing`() {
        val seed = PageSettings()
        val raw = mutableListOf<PageSettings>()
        val dispatched = mutableListOf<PageSettings>()
        hostLayoutTab(
            seed,
            seedPreset = PageSizePreset.CUSTOM,
            onRawInvoked = { raw += it }
        ) { dispatched += it }

        composeRule.onNodeWithText("폭").performScrollTo().performTextReplacement("")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("높이").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "빈 문자열 폭 commit 이 raw 채널을 1회 발화시키지 않았다 — P28 gate 를 통과해 " +
                "fallback 경로를 탄 뒤 값-무변동인 채로 발화해야 한다 — 실제 raw=$raw"
        )
            .that(raw)
            .containsExactly(seed)
        assertWithMessage(
            "빈 문자열 폭 commit 이 dispatch 를 발생시켰다 — parseMmToEmu fallback 이 직전 " +
                "committed 값으로 복귀해 값-무변동이어야 하고, withPageSize 하류의 " +
                "값-무변동 guard 가 이를 흡수해야 한다 — 실제 dispatch 건수=" +
                "${dispatched.size}"
        )
            .that(dispatched)
            .isEmpty()
        assertWithMessage(
            "빈 문자열 폭 commit 후 필드 표시가 직전 committed 값 \"210\" 으로 복귀하지 않았다 " +
                "— 실제=\"${fieldValueText("폭")}\""
        )
            .that(fieldValueText("폭"))
            .isEqualTo("210")
    }

    /**
     * P28 무편집 gate — 비프리셋 문서(폭 6,000,000, 높이 8,000,000 EMU — 표시 "166.7" →
     * 재파싱 6,001,200 로 드리프트 1,200 이 나는 값, Planning-02 §2.11 T33·부록 A 원장)를
     * 조작 없이 focus→blur 만 해도 raw 채널이 발화하지 않아야 한다. 표시·재파싱 드리프트가
     * 있는 seed 라야 gate 부재가 값 변경(재파싱값 dispatch)으로 관측된다 — 정수 mm 로 정확히
     * 왕복되는 seed(예: 정사각)는 gate 를 지워도 `withPageSize(동일 pageSize)` 가 항등이라
     * 값-무변동 guard 에 걸려 이 테스트가 검출력을 갖지 못한다.
     */
    @Test
    fun `T33 unedited focus-then-blur on a non-preset width field dispatches nothing`() {
        var rawInvocations = 0
        val nonPresetPageSize = PageSize(widthEmu = Emu(6_000_000L), heightEmu = Emu(8_000_000L))
        hostLayoutTab(
            PageSettings(pageSize = nonPresetPageSize),
            onRawInvoked = { rawInvocations++ }
        )

        composeRule.onNodeWithText("폭").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("높이").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "무편집 폭 필드 focus→blur 가 raw 채널을 발화시켰다(P28 무편집 gate 부재) — " +
                "실제 발화 횟수=$rawInvocations"
        )
            .that(rawInvocations)
            .isEqualTo(0)
    }

    /**
     * D15 로드 값의 표시는 저장값 실값이다 — 150,000,000 EMU(4166.67mm)는 `"4166.7"` 로
     * 보이고, 건드리지 않은 focus→blur 는 발행 0 · 표시 무변동이다. 정수 제한이 표시 경로나
     * 무편집 경로에서 반올림을 유발하면 회귀다.
     */
    @Test
    fun `T33 a loaded out-of-range width displays its fractional real value and unedited focus-then-blur keeps it`() {
        var rawInvocations = 0
        hostLayoutTab(
            PageSettings(pageSize = PageSize(widthEmu = Emu(150_000_000L), heightEmu = Emu(150_000_000L))),
            onRawInvoked = { rawInvocations++ }
        )

        assertWithMessage(
            "로드 값 150,000,000 EMU 의 표시가 실값 \"4166.7\" 이 아니다 — 실제=\"${fieldValueText("폭")}\""
        )
            .that(fieldValueText("폭"))
            .isEqualTo("4166.7")

        composeRule.onNodeWithText("폭").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("높이").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertWithMessage("로드 값 필드의 무편집 focus→blur 가 raw 채널을 발화시켰다 — 실제 발화 횟수=$rawInvocations")
            .that(rawInvocations)
            .isEqualTo(0)
        assertWithMessage("무편집 focus→blur 뒤 표시가 \"4166.7\" 에서 바뀌었다 — 실제=\"${fieldValueText("폭")}\"")
            .that(fieldValueText("폭"))
            .isEqualTo("4166.7")
    }

    /**
     * D15 로드 값 `"4166.7"` 을 편집하기 시작하면(`"4166.75"`) 소수부가 떨어져 `"4166"` 이
     * 되고, blur 시 그 정수가 상한 1,500mm 로 clamp 돼 54,000,000 이 dispatch 되며 필드는
     * `"1500"` 을 재표시한다 — 범위 밖 로드 값은 편집하는 순간에만 범위로 접힌다는 계약과
     * 정수 제한이 같은 경로에서 함께 성립한다. 개정 전 필터는 `"4166.75"` 를 그대로 받아
     * 편집 직후 표시 단언이 RED 다.
     */
    @Test
    fun `T33 editing a loaded fractional width drops the fraction and the integer is clamped on commit`() {
        val dispatched = mutableListOf<PageSettings>()
        hostLayoutTab(
            PageSettings(pageSize = PageSize(widthEmu = Emu(150_000_000L), heightEmu = Emu(150_000_000L)))
        ) { dispatched += it }

        composeRule.onNodeWithText("폭").performScrollTo().performTextReplacement("4166.75")
        composeRule.waitForIdle()
        assertWithMessage(
            "로드 소수 표시값 \"4166.7\" 을 편집한 직후(\"4166.75\") 소수부가 떨어지지 않았다 — " +
                "실제=\"${fieldValueText("폭")}\""
        )
            .that(fieldValueText("폭"))
            .isEqualTo("4166")

        composeRule.onNodeWithText("높이").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "편집된 정수 4166mm 가 상한 1,500mm(54,000,000) 로 clamp 돼 dispatch 되지 않았다 — " +
                "실제=${dispatched.lastOrNull()?.pageSize?.widthEmu}"
        )
            .that(dispatched.last().pageSize.widthEmu.value)
            .isEqualTo(54_000_000L)
        assertWithMessage("commit 후 필드가 clamp 확정값 \"1500\" 을 표시하지 않는다 — 실제=\"${fieldValueText("폭")}\"")
            .that(fieldValueText("폭"))
            .isEqualTo("1500")
    }

    // ===== T37 — 소프트 Done 의 blur 계약 =====

    /**
     * 소프트 Done 이 폭 필드의 편집형 양보(claim)를 상실시키고([EditableFocusClaimModifier]
     * 결선), 그 claim 상실이 commit 보다 먼저 일어나며, commit 이 정확히 1건·정확한 값으로
     * 착지함을 같은 trace 리스트(선후 비교 가능 — 별도 리스트 둘로는 선후를 잴 수 없다)로
     * 잰다. 끝 상태 focus 단독 오라클(과거 `assertIsNotFocused`)은 대리 관측이라 재앵커했다
     * — claim 이벤트 자체가 editor Spec §26.4 blur 단독 commit 계약의 직접 측정면이다.
     */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `T37 soft done blurs the width field and commits exactly once`() {
        val recorded = mutableListOf<PageSettings>()
        val trace = mutableListOf<String>()
        hostWithoutFeedback(
            PageSettings(),
            onClaim = { trace += "claim:$it" }
        ) {
            trace += "commit"
            recorded += it
        }

        composeRule.onNodeWithText("폭").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("폭").performScrollTo().performTextReplacement("200")
        composeRule.waitForIdle()

        val traceBaseline = trace.size
        val recordedBaseline = recorded.size

        composeRule.onNodeWithText("폭").performImeAction()
        composeRule.waitForIdle()

        val afterTrace = trace.drop(traceBaseline)
        assertWithMessage(
            "소프트 완료 직후 첫 claim 이벤트가 \"claim:false\" 가 아니다 — trace=$afterTrace"
        )
            .that(afterTrace.firstOrNull { it.startsWith("claim:") })
            .isEqualTo("claim:false")
        assertWithMessage(
            "\"claim:false\" 가 \"commit\" 보다 먼저 발화하지 않았다 — trace=$afterTrace"
        )
            .that(afterTrace.indexOf("claim:false"))
            .isLessThan(afterTrace.indexOf("commit"))

        val afterDone = recorded.drop(recordedBaseline)
        assertWithMessage(
            "소프트 완료 이후 commit 증분이 정확히 1건이 아니다 — 실제=${afterDone.size}건 " +
                "— 값들=$afterDone"
        )
            .that(afterDone)
            .hasSize(1)
        assertWithMessage(
            "소프트 완료로 commit 된 폭이 입력값 200mm(7,200,000 EMU)와 다르다 — 실제=" +
                "${afterDone.single().pageSize}"
        )
            .that(afterDone.single().pageSize.widthEmu.value)
            .isEqualTo(7_200_000L)
    }

    // ===== T46 — 프리셋 host 의 필드 부재 =====

    /**
     * 프리셋 host 에서는 폭·높이 필드가 표출되지 않고 방향 세그먼트가 존재한다 — 사용자 정의
     * 용지의 폭·높이 필드 설계가 프리셋 상태의 LAYOUT 탭을 건드리지 않는다는 것을 고정한다.
     */
    @Test
    fun `T46 preset hosts show no width height fields and keep the orientation segment`() {
        hostLayoutTab(PageSettings()) {}
        composeRule.onNodeWithText("폭").assertDoesNotExist()
        composeRule.onNodeWithText("높이").assertDoesNotExist()
        composeRule.onNodeWithTag(LayoutTabTestTags.ORIENTATION_TALL).assertExists()
    }

    @Test
    fun `T46 preset host with custom margins still shows no width height fields`() {
        val marginedA4 = PageSettings(
            margins = PageMargins(
                left = Emu(720_000L), top = Emu(720_000L), right = Emu(720_000L), bottom = Emu(720_000L)
            )
        )
        hostLayoutTab(marginedA4) {}
        composeRule.onNodeWithText("폭").assertDoesNotExist()
        composeRule.onNodeWithText("높이").assertDoesNotExist()
        composeRule.onNodeWithTag(LayoutTabTestTags.ORIENTATION_TALL).assertExists()
    }
}
