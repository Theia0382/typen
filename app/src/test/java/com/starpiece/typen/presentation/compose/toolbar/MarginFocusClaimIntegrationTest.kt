package com.starpiece.typen.presentation.compose.toolbar

import com.starpiece.typen.document.Emu
import android.view.KeyEvent as NativeKeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.application.viewstate.FormattingViewState
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.MarginPreset
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.core.ui.util.rememberEditableFocusClaimState
import com.starpiece.typen.domain.handwriting.model.PenConfig
import com.starpiece.typen.presentation.compose.screens.editor.ImeFocusReclaimEffect
import com.starpiece.typen.presentation.input.InputMode
import com.starpiece.typen.testing.compose.keyDown
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [ToolbarPanel] LAYOUT 탭의 사용자 정의 여백 mm 필드가 편집형 양보(claim) 신호를 실 4홉
 * 배관(`MmTextField`→`MarginInputFields/PageSizeInputFields`→`LayoutTab`→`ToolbarPanel`→호출부)으로 실제로
 * production claim state 까지 전달하는지 검증하는 통합 하네스(P30 2차 하네스).
 *
 * `EditorImeFocusOwnershipTest`(`…compose.screens.editor` 패키지) 의 최소 동거 트리
 * (1차 하네스, C-1~C-7)는 victim 의
 * `onFocusChanged` 가 claim SSoT 를 직접 호출해 재획득 판정 로직 자체를 검증한다 — 4홉 배관
 * 자체가 침묵 단선되는 결함(신설 필드가 claim 배선을 누락하는 등)은 그 하네스가 포착하지
 * 못한다. 본 하네스는 실 [ToolbarPanel]·[LayoutTab] 을 그대로 host 하고
 * `onFocusClaimChanged` 를 claim SSoT 까지 실제로 연결해 그 배관 자체를 가드한다.
 *
 * 여백 프리셋은 [MarginPreset.CUSTOM] 으로 seed 해 mm 필드 4종이 진입 즉시 노출되도록 한다
 * (드롭다운 상호작용은 [LayoutTabPresetDropdownTest] 가 별도로 담당).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h800dp-land")
class MarginFocusClaimIntegrationTest : BaseTest() {

    // T43(b) 의 Back 닫힘 leg 가 activity.onBackPressedDispatcher 에 닿아야 하므로
    // createComposeRule() (Robolectric 합성 activity) 대신 실 ComponentActivity 를 호스트한다
    // — 두 rule 의 조립 의미는 동일하다.
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val imeTag = "ime"

    private fun hostEditorLikeTree(
        initialSettings: PageSettings = PageSettings(),
        onMarginsChanged: (PageSettings) -> Unit = {},
        trace: MutableList<String>? = null,
    ): FocusHandles {
        lateinit var imeRequester: FocusRequester
        composeRule.setContent {
            val requester = remember { FocusRequester() }
            imeRequester = requester
            var imeHasFocus by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { requester.requestFocus() }

            val claimState = rememberEditableFocusClaimState()
            ImeFocusReclaimEffect(
                imeHasFocus = imeHasFocus,
                editableFocusClaims = claimState.claims,
                imeFocusRequester = requester,
            )

            var settings by remember { mutableStateOf(initialSettings) }
            var preset by remember { mutableStateOf<MarginPreset?>(MarginPreset.CUSTOM) }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onPreviewKeyEvent { false }
            ) {
                ToolbarPanel(
                    formattingState = FormattingViewState(),
                    currentInputMode = InputMode.TextInput,
                    currentPenConfig = PenConfig.default(),
                    onFormatToggled = { _, _ -> },
                    onFontSizeChanged = {},
                    onAlignmentChanged = {},
                    onLineSpacingChanged = {},
                    onColorSelected = {},
                    onPenConfigChanged = {},
                    currentPageSettings = settings,
                    onPageSettingsChanged = { newSettings ->
                        settings = newSettings
                        trace?.add("commit")
                        onMarginsChanged(newSettings)
                    },
                    selectedMarginPreset = preset,
                    onMarginPresetSelected = { preset = it },
                    onFocusClaimChanged = { claiming ->
                        trace?.add("claim:$claiming")
                        claimState.onClaimChanged(claiming)
                    },
                    onTabSelected = {},
                    modifier = Modifier.width(240.dp)
                )

                BasicTextField(
                    value = TextFieldValue(""),
                    onValueChange = {},
                    modifier = Modifier
                        .size(1.dp)
                        .alpha(0f)
                        .focusRequester(requester)
                        .onFocusChanged {
                            imeHasFocus = it.isFocused
                            trace?.add("carrier:${it.isFocused}")
                        }
                        .testTag(imeTag)
                )
            }
        }
        composeRule.waitForIdle()
        return FocusHandles(imeRequester)
    }

    private data class FocusHandles(val imeRequester: FocusRequester)

    /**
     * 툴바 탭 노드 매처 — 라벨 텍스트와 `contentDescription` 을 함께 받는다.
     *
     * 현행 [ToolbarPanel] 의 탭은 `text = { Text("LAYOUT") }` 이지만 병렬 진행 중인 툴바
     * overflow 작업이 4개 탭 전부를 아이콘 + `contentDescription` 으로 교체한다. 한쪽 축만
     * 보는 매처는 그 병합 시점에 노드 미발견으로 죽어 4홉 배관 가드가 통째로 소실되므로,
     * 두 축을 or 로 묶어 라벨 표현 변경에 불변이게 둔다.
     */
    private fun tabNode(label: String, description: String) =
        composeRule.onNode(hasText(label) or hasContentDescription(description))

    /**
     * 한 면의 종단 시나리오 — LAYOUT 탭 진입 → [label] 필드 탭 → **focus 유지 단언**(AC-1
     * 본체) → [inputMm] 입력 → [blurLabel] 필드 탭으로 focus 이탈(commit 발화).
     *
     * 네 면이 같은 `MmTextField` 컴포저블·같은 `onFocusClaimChanged` 콜백을 공유하므로
     * 시나리오 본문은 면마다 동일하다 — 면별로 갈리는 것은 입력값과 검사할 `margins` 필드뿐이다.
     * 따라서 본문은 여기 한 곳에 두고 면별 기대값만 호출부가 독립 리터럴로 단언한다.
     *
     * [initialSettings] 는 여백 4면 시나리오에서는 기본값(A4 + 40mm)을 쓰고, T47 의 용지
     * 폭·높이 2면 시나리오에서는 비프리셋 치수(파생 CUSTOM — 드롭다운 조작 없이 필드가
     * 열린다)를 주입한다.
     *
     * @return 호스트가 관측한 `onPageSettingsChanged` emit 순열
     */
    private fun focusFieldTypeAndBlur(
        label: String,
        blurLabel: String,
        inputMm: String,
        initialSettings: PageSettings = PageSettings()
    ): List<PageSettings> {
        val emitted = mutableListOf<PageSettings>()
        hostEditorLikeTree(initialSettings = initialSettings, onMarginsChanged = { emitted += it })

        tabNode("LAYOUT", "레이아웃").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(label).performScrollTo().performClick()
        composeRule.waitForIdle()

        // 실 4홉 claim 배관을 통해 IME 필드로 재요청되지 않고 focus 를 유지한다.
        composeRule.onNodeWithText(label).assertIsFocused()

        composeRule.onNodeWithText(label).performTextReplacement(inputMm)
        composeRule.waitForIdle()

        // focus 이탈(반대 면 필드 탭) → commit 발화.
        composeRule.onNodeWithText(blurLabel).performScrollTo().performClick()
        composeRule.waitForIdle()

        return emitted
    }

    /**
     * C-5 — 실 4홉 claim 배관을 경유해 mm 필드가 focus 를 유지하고(AC-1 본체), 입력이
     * 반영되며, focus 이탈 시 commit 콜백이 발화한다 — 배관 무단선의 증거.
     *
     * 입력 반영 축은 emit 된 `margins.left` 를 **독립 리터럴**로 단언한다. 단순
     * `isNotEmpty()` 는 준-공허하다 — `MmTextField` 는 표시 텍스트가 commit 확정값의 표시
     * 문자열과 달라진 focus 이탈마다 commit 을 발화하므로(무편집 focus 이탈은 여백 4면
     * 무편집 gate 가 흡수한다), 최종 clamp 결과값이 소실되거나 다른 면이 commit 돼도
     * 통과한다. 입력값은 seed 기본 여백(40mm)과 **다른** 55mm 를 쓴다(같은 값이면 단언
     * 자체가 공허해진다).
     */
    @Test
    fun c5_marginFieldFocusRetained_throughRealClaimWiring_andCommitFires() {
        val emitted = focusFieldTypeAndBlur(label = "좌측", blurLabel = "우측", inputMm = "55")

        assertWithMessage(
            "실 4홉 claim 배관을 경유한 mm 필드 입력이 onPageSettingsChanged 로 commit 되지 않았다" +
                " — claim 배선이 침묵 단선됐을 수 있다"
        ).that(emitted).isNotEmpty()
        assertWithMessage(
            "commit 된 좌측 여백이 입력값 55mm(1,980,000 EMU)와 다르다 — 입력이 필드에 반영되지" +
                " 않았거나 다른 면의 commit 만 관측됐다 — 실제=${emitted.last().margins}"
        )
            .that(emitted.last().margins.left.value)
            .isEqualTo(1_980_000L)
    }

    /**
     * C-5c — **상단** 면. C-5(좌측)와 동형이며, AC-1 문면("mm 필드 4개")의 나머지 세 면을
     * 자동 증거로 끌어올린다.
     *
     * 네 면의 claim 배선은 단일 컴포저블·단일 콜백이라 구조적 위험은 낮지만, AC 문면 그대로의
     * 자동 증거가 좌측 1면뿐이면 "네 면 중 하나만 배선됐다" 는 가설을 오라클이 배제하지
     * 못한다(예: 세로 축 두 면만 다른 Row 에서 콜백을 누락하는 회귀). 입력값은 seed 기본
     * 여백(40mm)·다른 면들과 모두 다른 값을 써서 면 사이 혼선까지 가른다.
     */
    @Test
    fun c5c_topMarginFieldRetainsFocus_andCommitsItsOwnSide() {
        val emitted = focusFieldTypeAndBlur(label = "상단", blurLabel = "하단", inputMm = "33")

        assertWithMessage(
            "commit 된 상단 여백이 입력값 33mm(1,188,000 EMU)와 다르다 — 상단 면이 focus 를" +
                " 유지하지 못했거나 자기 면을 commit 하지 않았다 — 실제=${emitted.last().margins}"
        )
            .that(emitted.last().margins.top.value)
            .isEqualTo(1_188_000L)
    }

    /** C-5d — **하단** 면. [c5c_topMarginFieldRetainsFocus_andCommitsItsOwnSide] 와 동형. */
    @Test
    fun c5d_bottomMarginFieldRetainsFocus_andCommitsItsOwnSide() {
        val emitted = focusFieldTypeAndBlur(label = "하단", blurLabel = "상단", inputMm = "44")

        assertWithMessage(
            "commit 된 하단 여백이 입력값 44mm(1,584,000 EMU)와 다르다 — 하단 면이 focus 를" +
                " 유지하지 못했거나 자기 면을 commit 하지 않았다 — 실제=${emitted.last().margins}"
        )
            .that(emitted.last().margins.bottom.value)
            .isEqualTo(1_584_000L)
    }

    /** C-5e — **우측** 면. [c5c_topMarginFieldRetainsFocus_andCommitsItsOwnSide] 와 동형. */
    @Test
    fun c5e_rightMarginFieldRetainsFocus_andCommitsItsOwnSide() {
        val emitted = focusFieldTypeAndBlur(label = "우측", blurLabel = "좌측", inputMm = "66")

        assertWithMessage(
            "commit 된 우측 여백이 입력값 66mm(2,376,000 EMU)와 다르다 — 우측 면이 focus 를" +
                " 유지하지 못했거나 자기 면을 commit 하지 않았다 — 실제=${emitted.last().margins}"
        )
            .that(emitted.last().margins.right.value)
            .isEqualTo(2_376_000L)
    }

    /**
     * C-5b — mm 필드 focus 중 LAYOUT 탭을 이탈(다른 탭 선택)해 서브트리가 dispose 되면,
     * `DisposableEffect` 의 release 보증으로 claim 이 복귀하고 IME 필드가 focus 를 회수한다
     * (R1 — dispose stale 로 claim 이 고착되지 않음을 실 배관으로 확인).
     */
    @Test
    fun c5b_leavingLayoutTabWhileFieldFocused_releasesClaimAndReclaimsIme() {
        hostEditorLikeTree()

        tabNode("LAYOUT", "레이아웃").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("좌측").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("좌측").assertIsFocused()

        // LayoutTab 서브트리 dispose(HOME 탭 전환) — DisposableEffect release 가 claim 을 해제해야 한다.
        tabNode("HOME", "홈").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(imeTag).assertIsFocused()
    }

    /**
     * C-5f (G-b) — mm 필드 focus 중 HW Enter 를 누르면 필드가 focus 를 잃고, IME 기본 소유자
     * (invisible `BasicTextField`)가 focus 를 회수하며(claim 해제 축), `editableFocusClaim`
     * 의 claim 토글 → `onLoseFocus`(=onCommit) 순서 보존에 따라 입력값이 commit 된다(commit
     * 값 축) — 문서 키 라우팅 복귀의 충분조건(`isEditableFieldFocused` 의
     * `claims`/`imeHasFocus` 두 항이 동시에 붕괴, C-5b 오라클 선례 동형). 조상은
     * `.onPreviewKeyEvent { false }` 스텁이라 command 축은 관측하지 않는다 — 그 축은 실기기
     * 관측 항목으로 회수한다.
     */
    @Test
    fun c5f_enterOnMarginField_blursAndReclaimsIme() {
        val emitted = mutableListOf<PageSettings>()
        hostEditorLikeTree(onMarginsChanged = { emitted += it })

        tabNode("LAYOUT", "레이아웃").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("좌측").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("좌측").assertIsFocused()

        composeRule.onNodeWithText("좌측").performScrollTo().performTextReplacement("55")
        composeRule.waitForIdle()

        composeRule.onNodeWithText("좌측").performKeyPress(keyDown(NativeKeyEvent.KEYCODE_ENTER))
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(imeTag).assertIsFocused()
        assertWithMessage(
            "HW Enter 로 commit 된 좌측 여백이 입력값 55mm(1,980,000 EMU)와 다르다 — 실제=" +
                "${emitted.lastOrNull()?.margins}"
        )
            .that(emitted.lastOrNull()?.margins?.left?.value)
            .isEqualTo(1_980_000L)
    }

    /**
     * C-5g — focus 상실 시 **claim 해제가 커밋보다 먼저** 일어난다. 나머지 leg 들은 "커밋 값" 과
     * "claim 해제" 가 둘 다 일어났는지만 재고 둘의 선후는 재지 않는데, claim 획득이 IME 세션
     * 종료 트리거로 승격된 뒤로는 이 선후가 관측 가능한 차이가 됐다 — 커밋이 먼저 발화하면
     * 커밋으로 유발된 재구성이 claim 해제 이전에 흘러 세션·focus 축이 한 프레임 어긋난다.
     *
     * 순서는 `Modifier.editableFocusClaim` 이 claim 토글과 `onLoseFocus` 를 **한**
     * `FocusEventModifierNode` 안에 두는 구조로만 보증되므로(노드를 둘로 쪼개면 Compose 의
     * focus 이벤트 전파 순서에 맡겨진다), 그 구조가 깨지면 이 leg 만 RED 가 된다. 두 콜백을
     * 공용 기록 리스트 1개에 시각순으로 남겨 판정한다.
     */
    @Test
    fun c5g_focusLoss_releasesClaimBeforeCommit() {
        val trace = mutableListOf<String>()
        hostEditorLikeTree(trace = trace)

        tabNode("LAYOUT", "레이아웃").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("좌측").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("좌측").performScrollTo().performTextReplacement("55")
        composeRule.waitForIdle()

        trace.clear()
        composeRule.onNodeWithText("우측").performScrollTo().performClick()
        composeRule.waitForIdle()

        val releaseIndex = trace.indexOf("claim:false")
        val commitIndex = trace.indexOf("commit")
        assertWithMessage("claim 해제와 커밋이 둘 다 관측돼야 한다 — 실제 기록=$trace")
            .that(releaseIndex >= 0 && commitIndex >= 0)
            .isTrue()
        assertWithMessage(
            "focus 상실 시 claim 해제가 커밋보다 먼저 일어나야 한다 — 실제 기록=$trace"
        )
            .that(releaseIndex)
            .isLessThan(commitIndex)
    }

    /**
     * 비프리셋 seed(파생 CUSTOM) — 용지 폭·높이 2필드가 드롭다운 조작 없이 곧장 열린다.
     */
    private val nonPresetPageSettings =
        PageSettings(pageSize = PageSize(widthEmu = Emu(6_000_000L), heightEmu = Emu(8_000_000L)))

    /**
     * T47 — 용지 **폭** 필드의 4홉 claim 배관 가드. 이 파일 KDoc 이 스스로 적은 실패 모드
     * ("4홉 배관이 침묵 단선되는 결함 — 신설 필드가 claim 배선을 누락하는 등 — 은 1차
     * 하네스가 포착하지 못한다")의 대응이 여백 C-5c~C-5e 4면 복제이므로, 신설 폭·높이
     * 2필드도 같은 규율로 각각 잰다. 배선이 빠지면 폭 입력 중 문서 키 라우팅이 키를
     * 가져가는 실 UX 결함이 되는데 T37(IME action 축)은 이를 잡지 못한다.
     */
    @Test
    fun t47_pageWidthFieldRetainsFocus_throughRealClaimWiring_andCommitsItsOwnSide() {
        val emitted = focusFieldTypeAndBlur(
            label = "폭",
            blurLabel = "높이",
            inputMm = "200",
            initialSettings = nonPresetPageSettings
        )

        assertWithMessage(
            "commit 된 폭이 입력값 200mm(7,200,000 EMU)와 다르다 — 폭 필드가 focus 를" +
                " 유지하지 못했거나 claim 배선이 침묵 단선됐을 수 있다 — 실제=" +
                "${emitted.lastOrNull()?.pageSize}"
        )
            .that(emitted.last().pageSize.widthEmu.value)
            .isEqualTo(7_200_000L)
    }

    /** T47 — 용지 **높이** 필드. [t47_pageWidthFieldRetainsFocus_throughRealClaimWiring_andCommitsItsOwnSide] 와 동형. */
    @Test
    fun t47_pageHeightFieldRetainsFocus_throughRealClaimWiring_andCommitsItsOwnSide() {
        val emitted = focusFieldTypeAndBlur(
            label = "높이",
            blurLabel = "폭",
            inputMm = "200",
            initialSettings = nonPresetPageSettings
        )

        assertWithMessage(
            "commit 된 높이가 입력값 200mm(7,200,000 EMU)와 다르다 — 높이 필드가 focus 를" +
                " 유지하지 못했거나 claim 배선이 침묵 단선됐을 수 있다 — 실제=" +
                "${emitted.lastOrNull()?.pageSize}"
        )
            .that(emitted.last().pageSize.heightEmu.value)
            .isEqualTo(7_200_000L)
    }

    /** 라벨 텍스트로 식별한 mm 필드 노드의 현재 표시값([SemanticsProperties.EditableText]). */
    private fun fieldValueText(label: String): String? =
        composeRule.onNodeWithText(label).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.EditableText)?.text

    // ===== T43·T44 — 앵커 열기의 claim 조건부 clearFocus =====

    /**
     * T43(a) — 게이트 leg. claim 을 보유하지 않은 평상시(문서 Active, claims==0)에 용지
     * 앵커를 열어도 캐리어(IME 기본 focus 소유자)가 blur 되지 않고 claim 이벤트가 전혀
     * 발화하지 않는다 — 앵커 열기는 claim 미보유 상태에 무영향이다. 메뉴는 정상적으로 열린다.
     *
     * 캐리어 `assertIsFocused` 는 메뉴가 열린 채의 끝 상태 단언이라 선례가 없다 — 이 leg 가
     * 이 구현 이전 코드에서 공허 GREEN 인지는 그 코드에 이 테스트를 얹어 실행해 확인한다.
     */
    @Test
    fun t43a_openingAnchorWithoutClaim_doesNotBlurCarrierOrEmitClaimEvents() {
        val trace = mutableListOf<String>()
        hostEditorLikeTree(trace = trace)

        tabNode("LAYOUT", "레이아웃").performClick()
        composeRule.waitForIdle()

        val baseline = trace.size
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR).performScrollTo().performClick()
        composeRule.waitForIdle()

        val after = trace.drop(baseline)
        assertWithMessage(
            "claim 을 보유하지 않은 상태에서 앵커를 열었는데 캐리어가 blur 됐다 — 실제 기록=$after"
        ).that(after.contains("carrier:false")).isFalse()
        assertWithMessage(
            "claim 을 보유하지 않은 상태에서 앵커 열기가 claim 이벤트를 발화했다 — 실제 기록=$after"
        ).that(after.any { it.startsWith("claim:") }).isFalse()
        composeRule.onNodeWithTag(imeTag).assertIsFocused()
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "A4").assertExists()
    }

    /**
     * T43(b) — Back 닫힘 leg. claims==0 인 평상시에 용지 앵커를 먼저 연 뒤(그래서 이 열기
     * 자체는 아무 필드도 blur 하지 않는다 — T43(a) 와 같은 전제) 메뉴가 열린 채로 좌측
     * 여백 필드를 눌러 claim 을 얻고 편집(값 "55" — 무편집 gate `LayoutTab.kt`
     * `MmTextField.onCommit` 를 지나게 하는 필수 입력)한 뒤 시스템 Back 으로 메뉴를 닫으면
     * (같은 `onExpandedChange` 람다를 `false` 로 지나는 두 경로 중 하나, Material 3
     * `BackHandler(expanded)`) 그 닫는 행위 자체는 claim 을 해제하지도 commit 을
     * 발화하지도 않는다 — 편집 중 텍스트("55")가 그대로 남는다.
     *
     * Back 구동 직전 전제 단언 3건(A4 항목 존재 · 좌측 focus · `hasEnabledCallbacks()`)을
     * 두어, 전제가 Robolectric 에서 깨지면 공허가 아니라 전제 단언 RED 로 드러나게 한다.
     */
    @Test
    fun t43b_backDismissWhileClaimHeld_doesNotCommitOrReleaseClaim() {
        val trace = mutableListOf<String>()
        hostEditorLikeTree(trace = trace)

        tabNode("LAYOUT", "레이아웃").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR).performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("좌측").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("좌측").performTextReplacement("55")
        composeRule.waitForIdle()

        // 전제 단언 3건 — Back 구동 직전.
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "A4").assertExists()
        composeRule.onNodeWithText("좌측").assertIsFocused()
        assertWithMessage("메뉴가 열려 있는데 onBackPressedDispatcher 에 활성 콜백이 없다")
            .that(composeRule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
            .isTrue()

        val baseline = trace.size
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()

        val after = trace.drop(baseline)
        assertWithMessage("Back 닫힘이 claim 을 해제했다 — 실제 기록=$after")
            .that(after.count { it == "claim:false" }).isEqualTo(0)
        assertWithMessage("Back 닫힘이 commit 을 발화했다 — 실제 기록=$after")
            .that(after.count { it == "commit" }).isEqualTo(0)
        composeRule.onNodeWithText("좌측").assertIsFocused()
        assertWithMessage("Back 닫힘 뒤 편집 중 텍스트가 존치되지 않았다 — 실제=\"${fieldValueText("좌측")}\"")
            .that(fieldValueText("좌측"))
            .isEqualTo("55")
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "A4").assertDoesNotExist()
    }

    /**
     * T44 — 양성 leg. claim 보유 중(좌측 필드 focus + 편집 값 "55")에 앵커를 열면 claim
     * 해제가 commit 보다 먼저 일어나고, commit 이 정확히 1건 · 정확한 값으로 착지하며, 메뉴가
     * 열린 상태에서 실 [ImeFocusReclaimEffect] 결선을 거쳐 캐리어가 focus 를 되찾는다 — 끝
     * 상태 `assertIsFocused` 는 [t43a_openingAnchorWithoutClaim_doesNotBlurCarrierOrEmitClaimEvents]
     * 가 공허 GREEN 여부를 먼저 확인한 것과 같은 자동 판정면이다.
     */
    @Test
    fun t44_openingAnchorWithClaimHeld_releasesClaimBeforeCommitAndLandsExactlyOnce() {
        val trace = mutableListOf<String>()
        val emitted = mutableListOf<PageSettings>()
        hostEditorLikeTree(trace = trace, onMarginsChanged = { emitted += it })

        tabNode("LAYOUT", "레이아웃").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("좌측").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("좌측").performTextReplacement("55")
        composeRule.waitForIdle()

        trace.clear()
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR).performScrollTo().performClick()
        composeRule.waitForIdle()

        val releaseIndex = trace.indexOf("claim:false")
        val commitIndex = trace.indexOf("commit")
        assertWithMessage("claim 해제와 커밋이 둘 다 관측돼야 한다 — 실제 기록=$trace")
            .that(releaseIndex >= 0 && commitIndex >= 0)
            .isTrue()
        assertWithMessage("claim 해제가 커밋보다 먼저 일어나야 한다 — 실제 기록=$trace")
            .that(releaseIndex)
            .isLessThan(commitIndex)
        assertWithMessage("commit 이 정확히 1건이 아니다 — 실제 기록=$trace")
            .that(trace.count { it == "commit" })
            .isEqualTo(1)
        assertWithMessage(
            "commit 된 좌측 여백이 입력값 55mm(1,980,000 EMU)와 다르다 — 실제=" +
                "${emitted.lastOrNull()?.margins}"
        )
            .that(emitted.lastOrNull()?.margins?.left?.value)
            .isEqualTo(1_980_000L)
        composeRule.onNodeWithTag(imeTag).assertIsFocused()
    }

    // ===== T43(c)·T44(b) — 여백 앵커 leg (용지 앵커와 대칭, 두 훅이 각자 자동 판정면을 갖는다) =====

    /**
     * T43(c) — 여백 앵커의 Back 닫힘 leg. [t43b_backDismissWhileClaimHeld_doesNotCommitOrReleaseClaim]
     * 과 같은 시나리오를 여백 프리셋 앵커([LayoutTabTestTags.MARGIN_PRESET_ANCHOR])에서 수행한다
     * — 용지 앵커 leg 만으로는 `MarginPresetDropdown` 훅의 열림 갈래 게이트가 자동 판정면
     * 밖에 남기 때문이다. 메뉴 항목은 CUSTOM seed 와 무관하게 `NORMAL` 이 항상 존재한다.
     */
    @Test
    fun t43c_backDismissOfMarginMenuWhileClaimHeld_doesNotCommitOrReleaseClaim() {
        val trace = mutableListOf<String>()
        hostEditorLikeTree(trace = trace)

        tabNode("LAYOUT", "레이아웃").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(LayoutTabTestTags.MARGIN_PRESET_ANCHOR).performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("좌측").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("좌측").performTextReplacement("55")
        composeRule.waitForIdle()

        // 전제 단언 3건 — Back 구동 직전.
        composeRule.onNodeWithTag(LayoutTabTestTags.MARGIN_PRESET_ITEM_PREFIX + "NORMAL").assertExists()
        composeRule.onNodeWithText("좌측").assertIsFocused()
        assertWithMessage("여백 메뉴가 열려 있는데 onBackPressedDispatcher 에 활성 콜백이 없다")
            .that(composeRule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
            .isTrue()

        val baseline = trace.size
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()

        val after = trace.drop(baseline)
        assertWithMessage("여백 메뉴 Back 닫힘이 claim 을 해제했다 — 실제 기록=$after")
            .that(after.count { it == "claim:false" }).isEqualTo(0)
        assertWithMessage("여백 메뉴 Back 닫힘이 commit 을 발화했다 — 실제 기록=$after")
            .that(after.count { it == "commit" }).isEqualTo(0)
        composeRule.onNodeWithText("좌측").assertIsFocused()
        assertWithMessage("Back 닫힘 뒤 편집 중 텍스트가 존치되지 않았다 — 실제=\"${fieldValueText("좌측")}\"")
            .that(fieldValueText("좌측"))
            .isEqualTo("55")
        composeRule.onNodeWithTag(LayoutTabTestTags.MARGIN_PRESET_ITEM_PREFIX + "NORMAL").assertDoesNotExist()
    }

    /**
     * T44(b) — 여백 앵커의 양성 leg. [t44_openingAnchorWithClaimHeld_releasesClaimBeforeCommitAndLandsExactlyOnce]
     * 와 같은 오라클(claim 해제 < commit · commit 정확히 1건 · 좌측 1,980,000 EMU · 캐리어 재획득)을
     * 여백 프리셋 앵커에서 잰다 — `MarginPresetDropdown` 에 결선된 `onOpening` 이 실제로 focus 를
     * 해제하는지의 자동 판정면이다(결선을 빈 람다로 바꾸면 commit 0 으로 RED).
     */
    @Test
    fun t44b_openingMarginAnchorWithClaimHeld_releasesClaimBeforeCommitAndLandsExactlyOnce() {
        val trace = mutableListOf<String>()
        val emitted = mutableListOf<PageSettings>()
        hostEditorLikeTree(trace = trace, onMarginsChanged = { emitted += it })

        tabNode("LAYOUT", "레이아웃").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("좌측").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("좌측").performTextReplacement("55")
        composeRule.waitForIdle()

        trace.clear()
        composeRule.onNodeWithTag(LayoutTabTestTags.MARGIN_PRESET_ANCHOR).performScrollTo().performClick()
        composeRule.waitForIdle()

        val releaseIndex = trace.indexOf("claim:false")
        val commitIndex = trace.indexOf("commit")
        assertWithMessage("여백 앵커 — claim 해제와 커밋이 둘 다 관측돼야 한다 — 실제 기록=$trace")
            .that(releaseIndex >= 0 && commitIndex >= 0)
            .isTrue()
        assertWithMessage("여백 앵커 — claim 해제가 커밋보다 먼저 일어나야 한다 — 실제 기록=$trace")
            .that(releaseIndex)
            .isLessThan(commitIndex)
        assertWithMessage("여백 앵커 — commit 이 정확히 1건이 아니다 — 실제 기록=$trace")
            .that(trace.count { it == "commit" })
            .isEqualTo(1)
        assertWithMessage(
            "여백 앵커 — commit 된 좌측 여백이 입력값 55mm(1,980,000 EMU)와 다르다 — 실제=" +
                "${emitted.lastOrNull()?.margins}"
        )
            .that(emitted.lastOrNull()?.margins?.left?.value)
            .isEqualTo(1_980_000L)
        composeRule.onNodeWithTag(imeTag).assertIsFocused()
    }
}
