package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewstate.FormattingViewState
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.layout.model.MarginPreset
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.presentation.input.InputMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [LayoutTab] 여백/용지 크기 프리셋 드롭다운 회귀 가드 — G1(AC1)·G2(AC1 괄호)·G3(AC2)·
 * G4(D3-(i) clamp UI 경유)·T4(탭 전환 상태 생존).
 *
 * # G1 v2 — 여백 "사용자 정의" 선택 (AC1)
 *
 * 신규 파라미터(`selectedMarginPreset`/`onMarginPresetSelected`)를 실 화면 결선과 동형으로
 * 하네스에 결선한 상태에서, 앵커 클릭 → CUSTOM 항목 클릭 → mm 필드 4종 노출 + 앵커
 * "사용자 정의" 표시를 단언한다. CUSTOM 은 값 공간에 대응점이 없어 `onPageSettingsChanged`
 * 가 발화하지 않는다 — 상태 갱신(`onMarginPresetSelected`)만으로 게이트가 열림을
 * 추가 단언한다(dispatch 경로 미진입).
 *
 * # G2 — CUSTOM sticky + "보통" 재선택으로만 이탈 (AC1 괄호, S-L)
 *
 * 비프리셋 여백(720,000 EMU 사방) seed 로, [detectMarginPreset] 파생 결과(CUSTOM)를 명시
 * 상태 seed 로도 주입한다(실 seed 산식과 동형). mm 필드가 이미 노출된 상태에서 4면을
 * 순차로 40mm(NORMAL 동치)로 commit해도 ①commit 자체는 발생(vacuous 방지)하되 ②③ 필드·
 * 앵커는 CUSTOM 유지(명시 상태가 파생 반전을 이긴다 — sticky). 이어서 "보통" 을 명시
 * 선택하면 ④ 필드가 사라지고 앵커가 "보통" 으로 전환되며, 이때 `applyMarginPreset(NORMAL)`
 * 이 산출하는 값이 이미 commit 된 현재값과 완전히 동일하므로(값 무변동) 하네스에 결선한
 * 값-무변동 guard(P1 과 동형)가 추가 dispatch 를 차단한다.
 *
 * # G3 — 용지 크기 열거에서 CUSTOM 은 숨겨지고 앵커 표시는 유지된다 (AC2·P7)
 *
 * 용지 크기 드롭다운 열거는 CUSTOM 을 필터링한다(선택형 입력 UI 부재 — 죽은 항목).
 * absence 오라클(CUSTOM 항목 부재) + 양성 컨트롤(A4/A5 존재, matcher 도달성 고정) + 비프리셋
 * 용지 문서의 앵커 표시("사용자 정의") 유지·열거 부재 동시 성립(P7 — 열거 필터 1줄이
 * 앵커 표시까지 건드리지 않았음을 같은 테스트가 고정한다)을 단언한다.
 *
 * # G4 — clamp 결선의 UI 경유 가드 (D3-(i))
 *
 * A5 용지(148 × 210mm) + 명시 CUSTOM 하네스에서 좌측 100mm 를 먼저 commit 하면(기본
 * 40mm 우측 대비 합 140mm < 148mm 로 무보정 통과) 이어서 우측 100mm 를 commit 할 때
 * 편집 면(우측) clamp 가 `148mm - 100mm - 1EMU = 1,727,999 EMU` 로 절사한다 — 예외 없이
 * 최종 emit 의 `margins.right` 가 이 리터럴과 일치함을 단언한다.
 *
 * # T4 — 탭 전환 상태 생존
 *
 * [ToolbarPanel] 전체를 호스팅해(설정·프리셋 state 는 하네스가 보유, [LayoutTab] 은
 * 컴포지션을 이탈했다 재진입한다) LAYOUT 탭에서 CUSTOM 을 선택한 뒤 HOME → LAYOUT 으로
 * 왕복해도 명시 상태가 [ToolbarPanel] 이 아니라 이 하네스(실 화면에서는 EditorScreen)
 * 레벨에 상주하므로 앵커·필드가 그대로 유지됨을 확인한다.
 *
 * # 식별 규약
 *
 * 드롭다운 앵커·메뉴 항목은 [LayoutTabTestTags] 상수로만 식별한다 — 앵커 표시값·항목
 * 라벨에서 "사용자 정의" 가 3중으로 중복되어 텍스트 단독 식별은 노드 오귀속 위험이 있다.
 * mm 필드 4종은 예외로 라벨 텍스트("상단"/"하단"/"좌측"/"우측", [LayoutTab] 내 유일)를 쓴다.
 *
 * # 테스트 환경
 *
 * `RobolectricTestRunner` + `@Config(manifest = Config.NONE, sdk = [33],
 * qualifiers = "w1280dp-h800dp-land")` — 형제 규약(`InsertTabSliderCommitTest.kt:62-67`) 동형.
 * [LayoutTab]/[ToolbarPanel] 을 240dp 툴바 폭으로 단독 호스팅한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h800dp-land")
class LayoutTabPresetDropdownTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    /**
     * [LayoutTab] 을 240dp 폭으로 호스팅한다. `settings`/`preset` 상태를 **composable
     * 내부에서 `remember` 로 소유**해 [LayoutTab] 의 파라미터가 매 커밋마다 실제로
     * 재구독·재구성되도록 한다 — 외부에서 값만 캡처해 넘기면(구독 없는 plain 파라미터) 콜백이
     * 발화해도 컴포저블이 갱신을 관측하지 못해 다단계 순차 commit(G2)이 매번 최초 seed
     * 스냅샷을 기준으로 재계산되는 "last write wins" 결함을 낳는다(디버그 스파이크로 격리
     * 확인 — 하네스 결함이며 프로덕션 결함이 아니다).
     *
     * `onPageSettingsChanged` 결선은 실 화면 결선과 동형으로 값-무변동 guard 를 포함한다
     * ([newSettings] 이 현재 `settings` 와 구조적으로 같으면 state 갱신도 [onDispatched]
     * 통지도 생략한다) — 이 하네스의 [onDispatched] 가 실 화면의 dispatch 발화 여부와
     * 동등하게 관측된다.
     *
     * @param seedPreset 명시 여백 프리셋 초기 상태. `null` 은 의도 미주입(파생 판정만).
     * @param onDispatched 값이 실제로 바뀌어 guard 를 통과한 `onPageSettingsChanged` 발화마다
     *   전달받는 캡처 콜백(assert 용) — 값 무변동 호출은 이 콜백에 도달하지 않는다.
     */
    private fun hostLayoutTab(
        seed: PageSettings,
        seedPreset: MarginPreset? = null,
        onDispatched: (PageSettings) -> Unit = {}
    ) {
        composeRule.setContent {
            var settings by remember { mutableStateOf(seed) }
            var preset by remember { mutableStateOf(seedPreset) }
            DocunoteTheme {
                LayoutTab(
                    currentPageSettings = settings,
                    onPageSettingsChanged = { newSettings ->
                        if (newSettings != settings) {
                            settings = newSettings
                            onDispatched(newSettings)
                        }
                    },
                    selectedMarginPreset = preset,
                    onMarginPresetSelected = { preset = it },
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeRule.waitForIdle()
    }

    /** 태그로 식별한 앵커 노드의 현재 표시값([SemanticsProperties.EditableText]). */
    private fun anchorText(tag: String): String? =
        composeRule.onNodeWithTag(tag).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.EditableText)?.text

    // ===== G1 — AC1 =====

    @Test
    fun `G1 v2 selecting CUSTOM margin preset reveals mm fields, updates anchor, and dispatches nothing`() {
        var dispatchCount = 0
        hostLayoutTab(PageSettings(), onDispatched = { dispatchCount++ })

        composeRule.onNodeWithTag(LayoutTabTestTags.MARGIN_PRESET_ANCHOR).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LayoutTabTestTags.MARGIN_PRESET_ITEM_PREFIX + "CUSTOM").performClick()
        composeRule.waitForIdle()

        listOf("상단", "하단", "좌측", "우측").forEach { label ->
            composeRule.onNodeWithText(label).assertExists(
                "\"$label\" mm 입력 필드가 노출되지 않았다 — 여백 \"사용자 정의\" 선택이 " +
                    "반영되지 않았다(AC1)"
            )
        }

        assertWithMessage(
            "여백 프리셋 앵커 표시값이 \"사용자 정의\" 로 갱신되지 않았다(AC1) — " +
                "실제 표시값=\"${anchorText(LayoutTabTestTags.MARGIN_PRESET_ANCHOR)}\""
        )
            .that(anchorText(LayoutTabTestTags.MARGIN_PRESET_ANCHOR))
            .isEqualTo("사용자 정의")

        assertWithMessage(
            "CUSTOM 은 값 공간에 대응점이 없어 onPageSettingsChanged 가 발화하지 않아야 " +
                "한다(dispatch 경로 미진입) — 실제 발화 횟수=$dispatchCount"
        )
            .that(dispatchCount)
            .isEqualTo(0)
    }

    // ===== G2 — AC1 괄호 =====

    @Test
    fun `G2 committing 4 fields to NORMAL-equivalent value keeps CUSTOM state, exits only on explicit NORMAL select`() {
        val emitted = mutableListOf<PageSettings>()
        val seed = PageSettings(
            margins = PageMargins(left = 720_000L, top = 720_000L, right = 720_000L, bottom = 720_000L)
        )
        // 실 seed 산식과 동형 — 명시 상태를 파생 판정(720,000 EMU 사방 → CUSTOM) 결과로 seed.
        val seedPreset = detectMarginPreset(seed.margins)
        hostLayoutTab(seed, seedPreset = seedPreset) { emitted += it }

        // 전제 — 720,000 EMU 는 어느 프리셋에도 매칭되지 않아 CUSTOM 파생, 필드 이미 노출
        composeRule.onNodeWithText("상단").assertExists()

        // 4면 순차 commit — 각 필드 교체 후 다음 필드 클릭으로 포커스 이탈(=commit).
        // 각 단일 액션 직후 waitForIdle 로 recomposition 을 완전히 flush 한다 —
        // replace/click 을 waitForIdle 없이 묶으면 onCommit 클로저가 이전 커밋 반영 전
        // margins 스냅샷을 캡처해 "last write wins" 로 앞선 커밋이 유실된다(디버그 스파이크로
        // 격리 확인, 프로덕션 결함이 아니라 액션 사이 flush 부재였다).
        composeRule.onNodeWithText("상단").performTextReplacement("40")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("하단").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("하단").performTextReplacement("40")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("좌측").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("좌측").performTextReplacement("40")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("우측").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("우측").performTextReplacement("40")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR).performClick()
        composeRule.waitForIdle()

        // ① commit 실발생 증명 (vacuous 방지) — 최종 margins 가 NORMAL 동치 독립 리터럴
        assertWithMessage(
            "4면 40mm 순차 commit 후 최종 emit margins 가 NORMAL 동치 리터럴과 다르다 " +
                "— commit 자체가 발생하지 않았을 수 있다"
        )
            .that(emitted.last().margins)
            .isEqualTo(PageMargins(left = 1_440_000L, top = 1_440_000L, right = 1_440_000L, bottom = 1_440_000L))

        // ② mm 라벨 4종 유지 — AC1 괄호(2차 결함): CUSTOM 선택이 sticky 하지 않아
        // 파생값이 NORMAL 로 반전하는 순간 필드가 컴포지션을 이탈한다
        listOf("상단", "하단", "좌측", "우측").forEach { label ->
            composeRule.onNodeWithText(label).assertExists(
                "4면이 NORMAL 프리셋 동치값이 되자 \"$label\" mm 필드가 사라졌다 — CUSTOM " +
                    "선택이 sticky 하지 않다(AC1 괄호 2차 결함 재현)"
            )
        }

        // ③ 앵커 EditableText == 사용자 정의 유지
        assertWithMessage(
            "4면이 NORMAL 동치가 되자 여백 앵커가 \"보통\" 으로 되돌아갔다(sticky 결함 재현) " +
                "— 실제 표시값=\"${anchorText(LayoutTabTestTags.MARGIN_PRESET_ANCHOR)}\""
        )
            .that(anchorText(LayoutTabTestTags.MARGIN_PRESET_ANCHOR))
            .isEqualTo("사용자 정의")

        // ④ (S-L) CUSTOM 이탈의 유일 조작 — "보통" 을 명시 선택하면 필드가 사라지고
        // 앵커가 "보통" 으로 전환된다. 이 시점의 margins 는 이미 NORMAL 리터럴과 동일하므로
        // (①에서 확인) applyMarginPreset(NORMAL) 의 산출값도 현재값과 완전히 같다 — 값
        // 무변동 guard 가 추가 dispatch 를 막는다.
        val dispatchCountBeforeExit = emitted.size
        composeRule.onNodeWithTag(LayoutTabTestTags.MARGIN_PRESET_ANCHOR).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LayoutTabTestTags.MARGIN_PRESET_ITEM_PREFIX + "NORMAL").performClick()
        composeRule.waitForIdle()

        listOf("상단", "하단", "좌측", "우측").forEach { label ->
            composeRule.onNodeWithText(label).assertDoesNotExist()
        }

        assertWithMessage(
            "\"보통\" 명시 선택 후 여백 앵커가 \"보통\" 으로 전환되지 않았다(CUSTOM 이탈 실패) " +
                "— 실제 표시값=\"${anchorText(LayoutTabTestTags.MARGIN_PRESET_ANCHOR)}\""
        )
            .that(anchorText(LayoutTabTestTags.MARGIN_PRESET_ANCHOR))
            .isEqualTo("보통")

        assertWithMessage(
            "\"보통\" 재선택이 산출하는 margins 가 이미 commit 된 현재값과 같은데도 추가 " +
                "onPageSettingsChanged 발화가 관측됐다(값-무변동 guard 미작동) — " +
                "발화 전=$dispatchCountBeforeExit, 발화 후=${emitted.size}"
        )
            .that(emitted.size)
            .isEqualTo(dispatchCountBeforeExit)
    }

    // ===== G3 — AC2 =====

    @Test
    fun `G3 assertion 1-2 CUSTOM absent from page size enumeration, A4-A5 present`() {
        hostLayoutTab(PageSettings()) {}

        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR).performClick()
        composeRule.waitForIdle()

        // ① absence — CUSTOM 항목 부재 (AC2)
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "CUSTOM").assertDoesNotExist()

        // ② 양성 컨트롤 — matcher 도달 가능성 고정
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "A4").assertExists()
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "A5").assertExists()
    }

    @Test
    fun `G3 assertion 3 (P7) non-preset page size shows CUSTOM anchor while enumeration hides it`() {
        val nonPresetPageSize = PageSize(widthEmu = 6_000_000L, heightEmu = 8_000_000L)
        hostLayoutTab(PageSettings(pageSize = nonPresetPageSize)) {}

        assertWithMessage(
            "비프리셋 용지 크기 문서의 용지 앵커가 \"사용자 정의\" 를 표시하지 않는다(P7) — " +
                "실제 표시값=\"${anchorText(LayoutTabTestTags.PAGE_SIZE_ANCHOR)}\""
        )
            .that(anchorText(LayoutTabTestTags.PAGE_SIZE_ANCHOR))
            .isEqualTo("사용자 정의")

        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "CUSTOM").assertDoesNotExist()
    }

    // ===== G4 — D3-(i) clamp UI 경유 =====

    @Test
    fun `G4 right margin commit lands on clamp literal after left margin commit overflows A5 width`() {
        val emitted = mutableListOf<PageSettings>()
        val seed = PageSettings(
            pageSize = PageSize(widthEmu = 5_328_000L, heightEmu = 7_560_000L) // A5, 148 x 210mm
        )
        hostLayoutTab(seed, seedPreset = MarginPreset.CUSTOM) { emitted += it }

        // 전제 — 명시 CUSTOM 상태로 mm 필드가 이미 노출돼 있다.
        composeRule.onNodeWithText("좌측").assertExists()

        // 좌 100mm commit — 기본 40mm 우측(1,440,000) 대비 합 140mm < 148mm 로 무보정 통과.
        composeRule.onNodeWithText("좌측").performTextReplacement("100")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("우측").performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "좌 100mm commit 은 무보정 통과해야 한다(합 140mm < 148mm) — " +
                "실제 margins=${emitted.lastOrNull()?.margins}"
        )
            .that(emitted.last().margins.left)
            .isEqualTo(3_600_000L)

        // 우 100mm commit — 좌 100mm(3,600,000)과 합이 200mm >= 148mm 로 위반, 편집 면
        // (우측)이 5,328,000-3,600,000-1=1,727,999 로 절사된다(D3-(i)).
        composeRule.onNodeWithText("우측").performTextReplacement("100")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR).performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "우 100mm commit 후 최종 emit margins.right 가 clamp 리터럴 1,727,999 와 " +
                "일치해야 한다(예외 없이, D3-(i)) — 실제 margins=${emitted.last().margins}"
        )
            .that(emitted.last().margins.right)
            .isEqualTo(1_727_999L)
    }

    // ===== T4 — 탭 전환 상태 생존 =====

    /**
     * [ToolbarPanel] 을 필수 인자 구성만으로 호스팅한다(레시피 —
     * `ToolbarPanelFontScaleProbeTest.kt:113`). `settings`/`preset` state 는 이 하네스가
     * 소유한다 — [ToolbarPanel] 은 상태를 소유하지 않고 [LayoutTab] 에 파라미터를 그대로
     * 중계만 하므로, 명시 상태가 [ToolbarPanel]/[LayoutTab] 컴포지션 이탈(다른 탭 선택)과
     * 무관하게 생존하는지가 이 하네스(실 화면에서는 EditorScreen)레벨 state 에 달렸다.
     */
    private fun hostToolbarPanel() {
        composeRule.setContent {
            var settings by remember { mutableStateOf(PageSettings()) }
            var preset by remember { mutableStateOf<MarginPreset?>(null) }
            DocunoteTheme {
                ToolbarPanel(
                    formattingState = FormattingViewState(),
                    renderingState = ToolbarRenderingState(),
                    currentInputMode = InputMode.TextInput,
                    currentPenConfig = PenConfig.default(),
                    onFormatChanged = {},
                    onFontSizeChanged = {},
                    onAlignmentChanged = {},
                    onColorSelected = {},
                    onInputModeChanged = {},
                    onPenConfigChanged = {},
                    currentPageSettings = settings,
                    onPageSettingsChanged = { settings = it },
                    selectedMarginPreset = preset,
                    onMarginPresetSelected = { preset = it },
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `T4 CUSTOM state survives LAYOUT to HOME to LAYOUT tab round trip`() {
        hostToolbarPanel()

        composeRule.onNodeWithText("LAYOUT").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(LayoutTabTestTags.MARGIN_PRESET_ANCHOR).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LayoutTabTestTags.MARGIN_PRESET_ITEM_PREFIX + "CUSTOM").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("HOME").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("LAYOUT").performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "HOME 왕복 후 여백 프리셋 앵커가 \"사용자 정의\" 를 유지하지 못했다(명시 상태가 " +
                "탭 전환에 생존하지 않는다) — 실제 표시값=" +
                "\"${anchorText(LayoutTabTestTags.MARGIN_PRESET_ANCHOR)}\""
        )
            .that(anchorText(LayoutTabTestTags.MARGIN_PRESET_ANCHOR))
            .isEqualTo("사용자 정의")

        listOf("상단", "하단", "좌측", "우측").forEach { label ->
            composeRule.onNodeWithText(label).assertExists(
                "HOME 왕복 후 \"$label\" mm 입력 필드가 사라졌다(명시 상태 미생존)"
            )
        }
    }
}
