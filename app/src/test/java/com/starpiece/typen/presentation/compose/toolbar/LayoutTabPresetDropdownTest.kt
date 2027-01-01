package com.starpiece.typen.presentation.compose.toolbar

import com.starpiece.typen.document.Emu
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.application.viewstate.FormattingViewState
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.MarginPreset
import com.starpiece.typen.document.PageSizePreset
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.core.ui.theme.TypenTheme
import com.starpiece.typen.domain.handwriting.model.PenConfig
import com.starpiece.typen.presentation.input.InputMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [LayoutTab] 여백/용지 크기 프리셋 드롭다운 회귀 가드 — G1·G1-b(여백 "사용자 정의" 선택)·
 * G2(CUSTOM sticky)·G3(용지 크기 열거)·G4·G5-a·G5-b(clamp 결선 UI 경유)·G5-c(프리셋 적용 방향 유지 결선)·T4(탭 전환 상태 생존).
 *
 * # G1 / G1-b — 여백 "사용자 정의" 선택 (AC1)
 *
 * G1 은 신규 파라미터(`selectedMarginPreset`/`onMarginPresetSelected`)를 실 화면 결선과
 * 동형으로 결선한 하네스에서 앵커 클릭 → CUSTOM 항목 클릭 → mm 필드 4종 노출 + 앵커
 * "사용자 정의" 표시 + 문서 값 무변동을 단언한다.
 *
 * G1-b 는 "CUSTOM 이 값 채널 콜백 자체를 발화하지 않는다"(드롭다운 콜백의 상태/값 결선
 * 분리)를 따로 격리해 잰다 — 명시 상태를 되돌리지 않는 관측 전용 배선을 쓰는 이유는 필드
 * mount 시의 `onFocusChanged` 잡음(4회 무변경 commit)과 CUSTOM 의 항등 반환이 겹쳐 통상
 * 하네스에서는 이 사실이 관측 불가능하기 때문이다.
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
 * # G3 — 용지 크기 열거는 CUSTOM 을 포함한 6종 전건이며 앵커 표시는 유지된다 (AC2·D8·T30)
 *
 * D8(용지 CUSTOM UI) 이후로는 용지 크기 드롭다운도 여백 드롭다운과 같은 형태다 — 열거는
 * [PageSizePreset.entries] 6종을 전부 노출하고(선택형 입력 UI 가 폭·높이 mm 필드로
 * 생겼으므로 더 이상 죽은 항목이 아니다), CUSTOM 선택은 상태 갱신만 하고 값 채널을
 * 발화하지 않는다(G1-b 동형, T36 이 재확인). 존재 오라클(6종 전건, 필터 술어 재유도
 * 금지 — entry 이름을 손으로 적는다) + 비프리셋 용지 문서의 앵커 표시("사용자 정의")
 * 유지·CUSTOM 항목 존재·폭·높이 mm 필드 표출 동시 성립(G3-3)을 단언한다.
 *
 * # G4 / G5-a / G5-b — clamp 결선의 UI 경유 가드 (경로 (i)(ii)(iii))
 *
 * G4 는 (i) mm 직접 commit 경로다. A5 용지(148 × 210mm) + 명시 CUSTOM 하네스에서 좌측
 * 100mm 를 먼저 commit 하면 본문 20mm 보장 상한 `148mm - 40mm - 20mm = 3,168,000 EMU` 로
 * 절사되고, 이어서 우측 100mm 를 commit 할 때 편집 면(우측) clamp 가
 * `148mm - 88mm(좌 3,168,000 환산) - 20mm = 1,440,000 EMU` 로 절사한다 — 예외 없이
 * 최종 emit 의 `margins.right` 가 이 리터럴과 일치함을 단언한다.
 *
 * G5-a/G5-b 는 (ii) 용지 프리셋 / (iii) 여백 프리셋 적용의 **호출부** 를 메뉴 항목 실클릭으로
 * 고정한다. 함수 내부의 clamp 호출은 `LayoutTabMarginClampTest`(T5)가 직접 단언하지만,
 * 호출부를 인라인 `copy` 로 되돌리는 회귀는 T5 로 검출되지 않는다.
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
 * # 조작 규약 — `performScrollTo`
 *
 * [LayoutTab] 본문 노드(앵커 2종·mm 필드 4종)는 조작 전 `performScrollTo()` 로 뷰포트에
 * 들여놓는다 — 형제 규약과 동형이며, 명시 CUSTOM 상태에서 mm 필드 4개가 상시 노출돼 콘텐츠
 * 높이가 늘어나는 이 화면에서 특히 필요하다. **드롭다운 메뉴 항목은 예외** 다: 항목은
 * `Popup` 안에 컴포즈되어 [LayoutTab] 의 `verticalScroll` 조상 밖에 있으므로
 * `performScrollTo()` 가 성립하지 않는다. 탭 라벨("HOME"/"LAYOUT") 도 같은 이유로 제외한다.
 *
 * # 테스트 환경
 *
 * `RobolectricTestRunner` + `@Config(manifest = Config.NONE,
 * qualifiers = "w1280dp-h800dp-land")` — 형제 규약(`InsertTabSliderCommitTest.kt:62-67`) 동형.
 * [LayoutTab]/[ToolbarPanel] 을 240dp 툴바 폭으로 단독 호스팅한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h800dp-land")
class LayoutTabPresetDropdownTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    /**
     * [LayoutTab] 을 240dp 폭으로 호스팅한다. `settings`/`preset` 상태를 **composable
     * 내부에서 `remember` 로 소유**해 [LayoutTab] 의 파라미터가 매 커밋마다 실제로
     * 재구독·재구성되도록 한다 — 외부에서 값만 캡처해 넘기면(구독 없는 plain 파라미터) 콜백이
     * 발화해도 컴포저블이 갱신을 관측하지 못해 다단계 순차 commit(G2)이 매번 최초 seed
     * 스냅샷을 기준으로 재계산되는 "last write wins" 로 앞선 커밋이 유실된다.
     *
     * 이 유실은 **액션 사이 recomposition flush 부재라는 측정 조건 문제**로 격리 확인됐다
     * (디버그 스파이크). 프로덕션 쪽 동형 위험은 이후 닫혔다 — `MarginInputFields` 의
     * `onCommit` 클로저는 상위 `margins` 를 직접 캡처하지 않고 로컬 committed snapshot(상류
     * 변화 keying)을 읽으므로, 재구성 왕복 창(dispatch 는 동기로 끝나지만 host 가 다음 재구성
     * 에서야 값을 되먹이는 구간) 안에서도 직전 commit 값이 다음 commit
     * 의 base 가 된다. 실 사용 재현 여부가 "미확인" 이던 상태는
     * [LayoutTabMarginCommitTest] 의 W6/W6-b 가드가 결정론적으로 확정·해소했다. 아래 액션별
     * `waitForIdle` 은 이제 결함 회피가 아니라 **측정 안정성** 목적으로만 유지한다.
     *
     * `onPageSettingsChanged` 결선은 실 화면 결선과 동형으로 값-무변동 guard 를 포함한다 —
     * 다만 그 guard 는 **실 화면 P1 guard(EditorScreen)의 replica** 이지 프로덕션 코드가
     * 아니다. 따라서 두 관측 채널을 분리해 노출한다:
     * - [onRawInvoked] — guard **이전**, `onPageSettingsChanged` 콜백이 호출된 사실 자체.
     *   "CUSTOM 이 dispatch 경로에 진입하지 않는다"(G1)는 [LayoutTab] 의 결선 분리를 재는
     *   유일한 채널이다(guard 뒤에서 세면 CUSTOM 의 항등 반환에 가려 pre-fix 코드에서도
     *   0 이 나온다 — false-green).
     * - [onDispatched] — guard 를 통과해 값이 실제로 바뀐 발화. 실 화면에서 명령이
     *   dispatch 되는 조건과 동등하다.
     *
     * @param seedPreset 명시 여백 프리셋 초기 상태. `null` 은 의도 미주입(파생 판정만).
     * @param onRawInvoked guard 이전의 원시 콜백 호출마다 전달받는 캡처 콜백(assert 용).
     * @param onDispatched 값이 실제로 바뀌어 guard 를 통과한 발화마다 전달받는 캡처 콜백.
     */
    private fun hostLayoutTab(
        seed: PageSettings,
        seedPreset: MarginPreset? = null,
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
                    selectedMarginPreset = preset,
                    onMarginPresetSelected = { preset = it },
                    onFocusClaimChanged = {},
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

    /** 라벨 텍스트로 식별한 mm 필드 노드의 현재 표시값([SemanticsProperties.EditableText]). */
    private fun fieldValueText(label: String): String? =
        composeRule.onNodeWithText(label).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.EditableText)?.text

    // ===== G1 — AC1 =====

    @Test
    fun `G1 v2 selecting CUSTOM margin preset reveals mm fields and updates anchor`() {
        var dispatchCount = 0
        hostLayoutTab(PageSettings(), onDispatched = { dispatchCount++ })

        composeRule.onNodeWithTag(LayoutTabTestTags.MARGIN_PRESET_ANCHOR)
            .performScrollTo()
            .performClick()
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

        // CUSTOM 선택은 문서 값을 바꾸지 않는다. 이 단언의 검출 범위는 "값 변경 없음" 까지다
        // — "값 채널 콜백 자체가 발화하지 않는다"(결선 분리)는 mount 잡음에 가려 이 하네스에서
        // 측정할 수 없으므로 G1-b 가 격리해 잰다.
        assertWithMessage(
            "CUSTOM 선택이 문서 값을 변경했다(값 공간에 대응점이 없어 무변동이어야 한다) — " +
                "실제 dispatch 횟수=$dispatchCount"
        )
            .that(dispatchCount)
            .isEqualTo(0)
    }

    /**
     * G1-b — CUSTOM 선택이 **값 채널 콜백 자체를 발화하지 않는다**(드롭다운 콜백의 결선 분리).
     *
     * 명시 상태를 되돌리지 않는 관측 전용 배선이다 — `selectedMarginPreset` 이 계속 `null`
     * 이라 CUSTOM 을 눌러도 mm 필드가 mount 되지 않고, 따라서 `MarginInputFields` mount 시의
     * `onFocusChanged` 잡음(필드 4개가 즉시 무변경 commit 을 1회씩 발화 — pre-probe 실측)이
     * 섞이지 않는다. 이 격리가 없으면 수정 전 코드
     * (`onPageSettingsChanged(applyMarginPreset(CUSTOM))`)의 발화가 CUSTOM 의 항등 반환 때문에
     * 값-무변동 guard 뒤에서 사라져, guard 통과 카운트로는 pre/post 를 구분할 수 없다.
     */
    @Test
    fun `G1b CUSTOM selection does not invoke the value channel callback at all`() {
        val rawInvocations = mutableListOf<PageSettings>()
        composeRule.setContent {
            TypenTheme {
                LayoutTab(
                    currentPageSettings = PageSettings(),
                    onPageSettingsChanged = { rawInvocations += it },
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(LayoutTabTestTags.MARGIN_PRESET_ANCHOR)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LayoutTabTestTags.MARGIN_PRESET_ITEM_PREFIX + "CUSTOM").performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "CUSTOM 항목 선택이 값 채널(onPageSettingsChanged)을 발화했다 — 드롭다운 콜백이 " +
                "상태 갱신과 값 dispatch 를 분리하지 않았다 — 실제 발화=$rawInvocations"
        )
            .that(rawInvocations)
            .isEmpty()
    }

    // ===== G2 — AC1 괄호 =====

    @Test
    fun `G2 committing 4 fields to NORMAL-equivalent value keeps CUSTOM state, exits only on explicit NORMAL select`() {
        val emitted = mutableListOf<PageSettings>()
        val seed = PageSettings(
            margins = PageMargins(left = Emu(720_000L), top = Emu(720_000L), right = Emu(720_000L), bottom = Emu(720_000L))
        )
        // 실 seed 산식과 동형 — 명시 상태를 파생 판정(720,000 EMU 사방 → CUSTOM) 결과로 seed.
        val seedPreset = detectMarginPreset(seed.margins)
        hostLayoutTab(seed, seedPreset = seedPreset) { emitted += it }

        // 전제 — 720,000 EMU 는 어느 프리셋에도 매칭되지 않아 CUSTOM 파생, 필드 이미 노출
        composeRule.onNodeWithText("상단").performScrollTo().assertExists()

        // 4면 순차 commit — 각 필드 교체 후 다음 필드 클릭으로 포커스 이탈(=commit).
        // 각 단일 액션 직후 waitForIdle 로 recomposition 을 완전히 flush 한다 — 하네스 측
        // 측정 안정성 목적이다. 프로덕션 onCommit 은 committed snapshot 을 읽으므로
        // "last write wins" 유실 경로 자체는 닫혀 있다(LayoutTabMarginCommitTest W6 가드).
        composeRule.onNodeWithText("상단").performScrollTo().performTextReplacement("40")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("하단").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("하단").performTextReplacement("40")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("좌측").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("좌측").performTextReplacement("40")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("우측").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("우측").performTextReplacement("40")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR).performScrollTo().performClick()
        composeRule.waitForIdle()

        // ① commit 실발생 증명 (vacuous 방지) — 최종 margins 가 NORMAL 동치 독립 리터럴
        assertWithMessage(
            "4면 40mm 순차 commit 후 최종 emit margins 가 NORMAL 동치 리터럴과 다르다 " +
                "— commit 자체가 발생하지 않았을 수 있다"
        )
            .that(emitted.last().margins)
            .isEqualTo(PageMargins(left = Emu(1_440_000L), top = Emu(1_440_000L), right = Emu(1_440_000L), bottom = Emu(1_440_000L)))

        // ② mm 라벨 4종 유지 — 명시 CUSTOM 이 파생 반전(NORMAL)을 이기는 sticky 계약을
        // 고정한다. sticky 가 깨지면 편집 중이던 필드가 컴포지션을 이탈한다(AC1 괄호).
        listOf("상단", "하단", "좌측", "우측").forEach { label ->
            composeRule.onNodeWithText(label).assertExists(
                "4면이 NORMAL 프리셋 동치값이 되자 \"$label\" mm 필드가 사라졌다 — CUSTOM " +
                    "선택이 sticky 하지 않다(AC1 괄호)"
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
        // (①에서 확인) applyMarginPreset(NORMAL) 의 산출값도 현재값과 완전히 같다.
        // **이 단언이 실제로 고정하는 사실은 그 항등성이다** — 여기서 dispatch 를 막는 guard 는
        // 하네스가 보유한 replica 이며, 프로덕션 P1 guard(EditorScreen 의 결선)는 이 테스트
        // 경로에 존재하지 않는다. 프로덕션 guard 자체의 동작 확인은 자동 가드 밖이며
        // AC4 실기기 체크리스트 (h)(i) 가 유일 증거다.
        val dispatchCountBeforeExit = emitted.size
        composeRule.onNodeWithTag(LayoutTabTestTags.MARGIN_PRESET_ANCHOR)
            .performScrollTo()
            .performClick()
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
            "applyMarginPreset(NORMAL) 이 이미 NORMAL 동치인 현재값에 대해 항등이 아니다 — " +
                "값이 실제로 바뀌어 추가 dispatch 가 관측됐다(실 화면에서는 이 항등성이 P1 " +
                "guard 의 차단 조건이다) — 발화 전=$dispatchCountBeforeExit, " +
                "발화 후=${emitted.size}"
        )
            .that(emitted.size)
            .isEqualTo(dispatchCountBeforeExit)
    }

    // ===== G3 — AC2·D8 =====

    /**
     * T30 — 용지 크기 드롭다운 열거가 **6종 전건**(CUSTOM 포함)을 손열거 독립 리터럴로
     * 노출한다. 필터 술어를 재도입하는 회귀는 CUSTOM 항목 부재로 이 단언이 잡는다 — 프로덕션
     * 필터식을 오라클에서 재유도하면 그 회귀가 오라클에도 반영돼 false-green 이 되므로 entry
     * 이름을 손으로 적는다(Planning-01 선례 그대로 유지, 대상만 CUSTOM 포함 6종으로 확장).
     */
    @Test
    fun `G3 assertion 1-2 page size enumeration lists all six presets including CUSTOM`() {
        hostLayoutTab(PageSettings()) {}

        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "A4").assertExists()
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "A5").assertExists()
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "B5").assertExists()
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "LETTER").assertExists()
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "LEGAL").assertExists()
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "CUSTOM").assertExists(
            "용지 크기 드롭다운 열거에 CUSTOM 항목이 없다 — D8 이후로는 CUSTOM 도 6종 전건에 " +
                "포함돼야 한다(필터 술어가 남아 있다)"
        )
    }

    /**
     * T30 — 비프리셋 용지 문서에서 앵커 "사용자 정의" 표시 + CUSTOM 항목 존재(더 이상 숨지
     * 않는다) + 폭·높이 mm 필드가 파생 CUSTOM 만으로(드롭다운 조작 없이) 표출된다.
     */
    @Test
    fun `G3 assertion 3 non-preset page size shows CUSTOM anchor, CUSTOM item, and width height fields`() {
        val nonPresetPageSize = PageSize(widthEmu = Emu(6_000_000L), heightEmu = Emu(8_000_000L))
        hostLayoutTab(PageSettings(pageSize = nonPresetPageSize)) {}

        assertWithMessage(
            "비프리셋 용지 크기 문서의 용지 앵커가 \"사용자 정의\" 를 표시하지 않는다 — " +
                "실제 표시값=\"${anchorText(LayoutTabTestTags.PAGE_SIZE_ANCHOR)}\""
        )
            .that(anchorText(LayoutTabTestTags.PAGE_SIZE_ANCHOR))
            .isEqualTo("사용자 정의")

        composeRule.onNodeWithText("폭").performScrollTo().assertExists(
            "비프리셋 용지 문서에서 \"폭\" mm 필드가 표출되지 않았다(파생 CUSTOM 인데도 " +
                "드롭다운 조작 없이 열려야 한다)"
        )
        composeRule.onNodeWithText("높이").performScrollTo().assertExists(
            "비프리셋 용지 문서에서 \"높이\" mm 필드가 표출되지 않았다"
        )
        assertWithMessage(
            "\"폭\" 필드 표시값이 6,000,000 EMU 의 표시 문자열 \"166.7\" 이 아니다 — 실제=" +
                "\"${fieldValueText("폭")}\""
        )
            .that(fieldValueText("폭"))
            .isEqualTo("166.7")
        assertWithMessage(
            "\"높이\" 필드 표시값이 8,000,000 EMU 의 표시 문자열 \"222.2\" 가 아니다 — 실제=" +
                "\"${fieldValueText("높이")}\""
        )
            .that(fieldValueText("높이"))
            .isEqualTo("222.2")

        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "A4").assertExists()
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "CUSTOM").assertExists(
            "비프리셋 용지 문서에서도 열거에 CUSTOM 항목이 있어야 한다"
        )
    }

    // ===== G4 — D3-(i) clamp UI 경유 =====

    /**
     * 좌·우 입력 리터럴 100mm 과 A5 seed 조합에서 좌 커밋이 본문 하한 상한
     * (`W − R − F ≤ MAX`)으로 절사되어 우측 clamp 값(1,440,000)이 seed 우측 기본값과
     * 같아지는 항등이 성립한다 — 리터럴·seed 를 바꾸면 항등이 깨진다. 이 항등 때문에
     * `onDispatched`(값-무변동 guard 뒤 채널)는 앵커 클릭이 만드는 blur commit에서
     * 침묵하며, guard **이전**(`onRawInvoked`)이 유일한 발화 증인이다 — 그래서 raw 채널
     * 증분을 앵커 클릭 전후로 직접 잰다.
     */
    @Test
    fun `G4 right margin commit lands on clamp literal after left margin commit overflows A5 width`() {
        val emitted = mutableListOf<PageSettings>()
        val raw = mutableListOf<PageSettings>()
        val seed = PageSettings(
            pageSize = PageSize(widthEmu = Emu(5_328_000L), heightEmu = Emu(7_560_000L)) // A5, 148 x 210mm
        )
        hostLayoutTab(seed, seedPreset = MarginPreset.CUSTOM, onRawInvoked = { raw += it }) {
            emitted += it
        }

        // 전제 — 명시 CUSTOM 상태로 mm 필드가 이미 노출돼 있다.
        composeRule.onNodeWithText("좌측").performScrollTo().assertExists()

        // 좌 100mm commit — 기본 40mm 우측(1,440,000) 대비 합 140mm < 148mm 로 I-P2 는
        // 무위반이지만, 본문 20mm 보장 상한 5,328,000-1,440,000-720,000=3,168,000 으로 cap 된다.
        composeRule.onNodeWithText("좌측").performTextReplacement("100")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("우측").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "좌 100mm commit 후 margins.left 가 본문 20mm 보장 상한 3,168,000 과 일치하지 " +
                "않는다 — 실제 margins=${emitted.lastOrNull()?.margins}"
        )
            .that(emitted.last().margins.left.value)
            .isEqualTo(3_168_000L)

        // 우 100mm commit — 좌 3,168,000 과 합쳐 편집 면(우측)이
        // 5,328,000-3,168,000-720,000=1,440,000 으로 절사된다(D3-(i)).
        composeRule.onNodeWithText("우측").performTextReplacement("100")
        composeRule.waitForIdle()
        val rawBefore = raw.size
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR).performScrollTo().performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "앵커 클릭이 만드는 blur commit 의 raw 채널(guard 이전) 증분이 정확히 1이 아니다 " +
                "— 실제=${raw.size - rawBefore}"
        )
            .that(raw.size - rawBefore)
            .isEqualTo(1)
        assertWithMessage(
            "우 100mm commit 후 최종 emit margins.right 가 clamp 리터럴 1,440,000 과 " +
                "일치해야 한다(예외 없이, D3-(i)) — 실제 margins=${emitted.last().margins}"
        )
            .that(emitted.last().margins.right.value)
            .isEqualTo(1_440_000L)
    }

    // ===== G5 — D3-(ii)(iii) 프리셋 적용 호출부의 UI 경유 가드(clamp 범위 + T17 방향 유지) =====

    /**
     * G5-a — 용지 프리셋 **메뉴 항목을 실제로 클릭**해 `applyPagePreset` 호출부(D3-(ii))를
     * 고정한다.
     *
     * T5 는 `applyPagePreset` **함수 내부**가 clamp 를 호출하는지만 본다 — 호출부를 인라인
     * `copy(pageSize = …)` 로 되돌려도 T5 는 전량 GREEN 이고 축소 용지 선택 시 I-P2 크래시가
     * 재발한다. 이 가드가 그 구멍을 닫는다: A4 + 사방 75mm(2,700,000 EMU) 문서에서 A5 를
     * 고르면 폭 축만 위반(5,400,000 >= 5,328,000)해 좌/우가 본문 20mm 보장 상한
     * 독립 리터럴 2,304,000 으로 cap 되고 상/하는 항등이며, 어떤 예외도 발생하지 않아야 한다.
     */
    @Test
    fun `G5a selecting A5 page size clamps overflowing margins through the wired call site`() {
        val emitted = mutableListOf<PageSettings>()
        val seed = PageSettings(
            pageSize = PageSize(widthEmu = Emu(7_560_000L), heightEmu = Emu(10_692_000L)), // A4
            margins = PageMargins(
                left = Emu(2_700_000L), top = Emu(2_700_000L), right = Emu(2_700_000L), bottom = Emu(2_700_000L)
            ) // 사방 75mm
        )
        hostLayoutTab(seed) { emitted += it }

        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "A5").performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "A5 선택 후 최종 emit 의 pageSize 가 A5 리터럴(5,328,000 x 7,560,000)이 아니다 — " +
                "실제=${emitted.lastOrNull()?.pageSize}"
        )
            .that(emitted.last().pageSize)
            .isEqualTo(PageSize(widthEmu = Emu(5_328_000L), heightEmu = Emu(7_560_000L)))

        assertWithMessage(
            "A5 로 좁아지면서 폭 축만 위반한 여백이 본문 20mm 보장 상한 " +
                "(5,328,000-720,000)/2=2,304,000 으로 cap 되지 않았다(용지 프리셋 호출부가 " +
                "clamp 를 경유하지 않는다 — D3-(ii)) — 실제=${emitted.last().margins}"
        )
            .that(emitted.last().margins)
            .isEqualTo(
                PageMargins(
                    left = Emu(2_304_000L), top = Emu(2_700_000L), right = Emu(2_304_000L), bottom = Emu(2_700_000L)
                )
            )
    }

    /**
     * G5-b — 여백 프리셋 **메뉴 항목을 실제로 클릭**해 `applyMarginPreset` 호출부(D3-(iii))를
     * 고정한다.
     *
     * 폭 76mm(2,736,000 EMU) 비프리셋 용지에서 "보통"(NORMAL, 사방 1,440,000)을 고르면 폭 축이
     * 위반(2,880,000 >= 2,736,000)하므로 좌/우가 본문 20mm 보장 상한 독립 리터럴 1,008,000 으로
     * cap 되고 상/하는 프리셋 값 그대로여야 한다 — 예외 없이. G2 ④ 는 값이 이미 동일한
     * 상황이라 호출부가 통째로 사라져도 구분하지 못하므로, 값이 실제로 바뀌는 이 시나리오가
     * 따로 필요하다.
     */
    @Test
    fun `G5b selecting NORMAL margin preset clamps against a narrow page through the wired call site`() {
        val emitted = mutableListOf<PageSettings>()
        val seed = PageSettings(
            pageSize = PageSize(widthEmu = Emu(2_736_000L), heightEmu = Emu(7_200_000L)), // 76 x 200mm
            margins = PageMargins(left = Emu(0L), top = Emu(0L), right = Emu(0L), bottom = Emu(0L))
        )
        hostLayoutTab(seed) { emitted += it }

        composeRule.onNodeWithTag(LayoutTabTestTags.MARGIN_PRESET_ANCHOR)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LayoutTabTestTags.MARGIN_PRESET_ITEM_PREFIX + "NORMAL").performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "협소 용지(폭 2,736,000)에 NORMAL 프리셋을 적용할 때 폭 축이 본문 20mm 보장 상한 " +
                "(2,736,000-720,000)/2=1,008,000 으로 cap 되지 않았다(여백 프리셋 호출부가 " +
                "clamp 를 경유하지 않는다 — D3-(iii)) — 실제=${emitted.lastOrNull()?.margins}"
        )
            .that(emitted.last().margins)
            .isEqualTo(
                PageMargins(
                    left = Emu(1_008_000L), top = Emu(1_440_000L), right = Emu(1_008_000L), bottom = Emu(1_440_000L)
                )
            )
    }

    /**
     * G5-c — wide A4 호스트에서 용지 프리셋 메뉴 항목(A5)을 실제로 클릭해 방향 유지
     * 분기(T17)의 UI 경유를 고정한다. `applyPagePreset` 함수 자체의 직접 호출 오라클은
     * `LayoutTabMarginClampTest` 가 보므로, 이 가드는 호출부가 그 분기를 실제로 태우는지만
     * 본다.
     */
    @Test
    fun `G5c selecting A5 page size on a wide A4 host preserves wide orientation through the wired call site`() {
        val emitted = mutableListOf<PageSettings>()
        val seed = PageSettings(
            pageSize = PageSize(widthEmu = Emu(10_692_000L), heightEmu = Emu(7_560_000L)), // wide A4
            margins = PageMargins.DEFAULT_40MM
        )
        hostLayoutTab(seed) { emitted += it }

        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "A5").performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "wide A4 호스트에서 A5 를 고르면 전치된 (7,560,000 x 5,328,000) 이 dispatch " +
                "되어야 한다 — 카탈로그 그대로면 방향이 세로로 되돌아간다 — 실제=" +
                "${emitted.lastOrNull()?.pageSize}"
        )
            .that(emitted.last().pageSize)
            .isEqualTo(PageSize(widthEmu = Emu(7_560_000L), heightEmu = Emu(5_328_000L)))
    }

    // ===== T4 — 탭 전환 상태 생존 =====

    /**
     * [ToolbarPanel] 을 필수 인자 구성만으로 호스팅한다. `settings`/`preset` state 는 이 하네스가
     * 소유한다 — [ToolbarPanel] 은 상태를 소유하지 않고 [LayoutTab] 에 파라미터를 그대로
     * 중계만 하므로, 명시 상태가 [ToolbarPanel]/[LayoutTab] 컴포지션 이탈(다른 탭 선택)과
     * 무관하게 생존하는지가 이 하네스(실 화면에서는 EditorScreen)레벨 state 에 달렸다.
     */
    private fun hostToolbarPanel() {
        composeRule.setContent {
            var settings by remember { mutableStateOf(PageSettings()) }
            var preset by remember { mutableStateOf<MarginPreset?>(null) }
            TypenTheme {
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
                    onPageSettingsChanged = { settings = it },
                    selectedMarginPreset = preset,
                    onMarginPresetSelected = { preset = it },
                    onFocusClaimChanged = {},
                    onTabSelected = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeRule.waitForIdle()
    }

    /**
     * 툴바 탭 노드 매처 — 라벨 텍스트와 `contentDescription` 을 함께 받는다.
     *
     * 현행 [ToolbarPanel] 의 탭은 `text = { Text("LAYOUT") }` 이지만 병렬 진행 중인 툴바
     * overflow 작업이 4개 탭 전부를 아이콘 + `contentDescription` 으로 교체한다. 한쪽 축만
     * 보는 매처는 그 병합 시점에 노드 미발견으로 죽어 T4 가드가 통째로 소실되므로, 두 축을
     * or 로 묶어 라벨 표현 변경에 불변이게 둔다([MarginFocusClaimIntegrationTest] 와 동형).
     */
    private fun tabNode(label: String, description: String) =
        composeRule.onNode(hasText(label) or hasContentDescription(description))

    @Test
    fun `T4 CUSTOM state survives LAYOUT to HOME to LAYOUT tab round trip`() {
        hostToolbarPanel()

        tabNode("LAYOUT", "레이아웃").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(LayoutTabTestTags.MARGIN_PRESET_ANCHOR)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LayoutTabTestTags.MARGIN_PRESET_ITEM_PREFIX + "CUSTOM").performClick()
        composeRule.waitForIdle()

        tabNode("HOME", "홈").performClick()
        composeRule.waitForIdle()
        tabNode("LAYOUT", "레이아웃").performClick()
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

    // ===== T34~T36·T48 — 용지 CUSTOM 명시 채널(one-shot, P26·P33) =====

    /** [hostToolbarPanelWithOwner] 가 테스트에 돌려주는 조작 핸들. */
    private data class ToolbarPanelHandles(val ownerPageId: MutableState<PageId?>)

    /**
     * [ToolbarPanel] 을 `ownerPageId` 상태와 함께 호스팅한다 — [hostToolbarPanel] 동형이되,
     * 용지 프리셋 명시 상태의 리셋 키 중 하나인 `ownerPageId` 를 테스트가 외부에서 갈아끼울
     * 수 있도록 [MutableState] 핸들을 반환한다(T48 owner 전환 리셋 시나리오).
     *
     * 초기값은 `null` 이 아니라 실제 [PageId] 다 — `null` 을 기점으로 삼으면 "null → 값"
     * 전이가 owner 전환과 리셋 판정 없이 섞여 T48 이 재는 것("owner 값이 바뀌었다")과
     * 다른 축(첫 결선)을 재게 된다.
     */
    private fun hostToolbarPanelWithOwner(): ToolbarPanelHandles {
        lateinit var ownerState: MutableState<PageId?>
        composeRule.setContent {
            var settings by remember { mutableStateOf(PageSettings()) }
            var preset by remember { mutableStateOf<MarginPreset?>(null) }
            val owner = remember { mutableStateOf<PageId?>(PageId("owner-a")) }
            ownerState = owner
            TypenTheme {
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
                    onPageSettingsChanged = { settings = it },
                    ownerPageId = owner.value,
                    selectedMarginPreset = preset,
                    onMarginPresetSelected = { preset = it },
                    onFocusClaimChanged = {},
                    onTabSelected = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeRule.waitForIdle()
        return ToolbarPanelHandles(ownerState)
    }

    /** CUSTOM 클릭 → 폭 commit → 앵커·필드 상태 왕복(T34 본체). */
    private fun clickCustomThenCommitWidth(width: String) {
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "CUSTOM").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("폭").performScrollTo().performTextReplacement(width)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("높이").performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    /**
     * T34 — AC6-d 종단 시나리오. LAYOUT 탭에서 CUSTOM 항목을 클릭하면 A4 값 그대로(210×297)
     * 필드가 열리고, 폭을 297 로 commit 하면(정사각 297×297, 여전히 비프리셋) 앵커는 "사용자
     * 정의" 를 유지하며 필드도 유지된다. 이어 높이를 210 으로 commit 하면 pageSize 가
     * 카탈로그 A4 wide(10,692,000×7,560,000) 와 정확히 일치해 `fromDimensions` 역추론으로
     * 앵커가 "A4" 로 전환되고, 필드는 사라지며 "가로" 세그먼트가 선택된다.
     *
     * pre-fix 에는 CUSTOM 항목 자체가 열거에 없어(필터) 오라클 도달 전에 node-not-found 로
     * 죽는다 — 기능 부재 RED(봉인). 2단 probe: 비프리셋 host 에서 "폭" 라벨이 **부재**함을
     * 먼저 관측해 pre-fix 행동을 기록한다(별도 테스트 [t34Probe]).
     */
    @Test
    fun `T34 selecting CUSTOM then committing width then height round-trips to A4 wide preset label`() {
        hostToolbarPanel()
        tabNode("LAYOUT", "레이아웃").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "CUSTOM").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("폭").performScrollTo().performTextReplacement("297")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("높이").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "폭 297 commit(정사각) 직후 앵커가 \"사용자 정의\" 를 유지하지 못했다 — 실제=" +
                "\"${anchorText(LayoutTabTestTags.PAGE_SIZE_ANCHOR)}\""
        )
            .that(anchorText(LayoutTabTestTags.PAGE_SIZE_ANCHOR))
            .isEqualTo("사용자 정의")
        composeRule.onNodeWithText("폭").performScrollTo().assertExists(
            "폭 297 commit 직후 필드가 사라졌다(one-shot 이 조기 소멸했다)"
        )

        composeRule.onNodeWithText("높이").performScrollTo().performTextReplacement("210")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR).performScrollTo().performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "높이 210 commit 후(A4 wide 일치) 앵커가 \"A4\" 로 전환되지 " +
                "않았다 — 실제=\"${anchorText(LayoutTabTestTags.PAGE_SIZE_ANCHOR)}\""
        )
            .that(anchorText(LayoutTabTestTags.PAGE_SIZE_ANCHOR))
            .isEqualTo("A4")
        composeRule.onNodeWithText("폭").assertDoesNotExist()
        composeRule.onNodeWithText("높이").assertDoesNotExist()
        composeRule.onNodeWithTag(LayoutTabTestTags.ORIENTATION_WIDE).assertIsSelected()
    }

    /**
     * T34 — 2단 probe ⑴ (사후 사실 기록). 비프리셋 host 에 "폭" 라벨이 노출됨을 확인한다.
     * CUSTOM UI 도입 이전 코드에서는 이 단언이 RED 였다 — 그 관측 기록은 구현 당시
     * Implementation Worklog 에 남아 있다.
     */
    @Test
    fun `t34Probe non-preset host exposes the width field`() {
        val nonPresetPageSize = PageSize(widthEmu = Emu(6_000_000L), heightEmu = Emu(8_000_000L))
        hostLayoutTab(PageSettings(pageSize = nonPresetPageSize)) {}

        composeRule.onNodeWithText("폭").assertExists(
            "비프리셋 host 에 \"폭\" 필드가 노출되지 않았다"
        )
    }

    /**
     * T35 — one-shot 생존·소멸 대조(T4 동형). CUSTOM 클릭 → 필드 표출 → HOME↔LAYOUT 왕복 →
     * 필드 유지(ToolbarPanel 상주로 생존, P26) → 폭 200 commit(비프리셋 유지) → 필드 유지(파생
     * CUSTOM) → 폭 210 commit(A4 일치, 높이 기본 297 그대로이므로 A4 세로) → 필드 숨김·세그먼트
     * 복귀(sticky 였다면 필드가 잔존했을 것 — one-shot 증명).
     */
    @Test
    fun `T35 CUSTOM channel survives tab round trip but resets on preset-matching commit`() {
        hostToolbarPanel()
        tabNode("LAYOUT", "레이아웃").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "CUSTOM").performClick()
        composeRule.waitForIdle()

        tabNode("HOME", "홈").performClick()
        composeRule.waitForIdle()
        tabNode("LAYOUT", "레이아웃").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("폭").performScrollTo().assertExists(
            "HOME 왕복 후 \"폭\" 필드가 사라졌다(one-shot 채널이 탭 전환에 생존하지 않는다)"
        )

        composeRule.onNodeWithText("폭").performScrollTo().performTextReplacement("200")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("높이").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("폭").performScrollTo().assertExists(
            "비프리셋 값(200x297) commit 후 필드가 사라졌다(파생 CUSTOM 이 유지돼야 한다)"
        )

        composeRule.onNodeWithText("폭").performScrollTo().performTextReplacement("210")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR).performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("폭").assertDoesNotExist()
        assertWithMessage(
            "A4 일치(210x297) commit 후 앵커가 \"A4\" 로 전환되지 않았다 — " +
                "실제=\"${anchorText(LayoutTabTestTags.PAGE_SIZE_ANCHOR)}\""
        )
            .that(anchorText(LayoutTabTestTags.PAGE_SIZE_ANCHOR))
            .isEqualTo("A4")
        composeRule.onNodeWithTag(LayoutTabTestTags.ORIENTATION_TALL).assertIsSelected()
    }

    /**
     * T36 — G1-b 동형(용지 축) + 드롭다운 재선택 경로. CUSTOM 클릭은 값 채널
     * (`onPageSettingsChanged`)을 발화하지 않는다. 이어 A5 를 클릭하면 raw 1건 발화하고,
     * 필드는 닫히며 "A5" 앵커 + "세로" 세그먼트로 전환된다. 마지막으로 현재
     * pageSize 와 같은 프리셋(A4)을 재선택해도(값 무변동 구간) 필드가 닫힌 채임을 확인한다.
     *
     * 명시 의도 채널(`selectedPageSizePreset`/`onPageSizePresetSelected`)을 실 화면과 동형으로
     * 결선한다 — 미결선 host 에서는 CUSTOM 클릭이 파생 판정(effectivePagePreset)에 반영되지
     * 않아 필드가 애초에 열리지 않고, "A5 선택으로 필드가 닫힌다" 단언이 공허하게 통과한다.
     */
    @Test
    fun `T36 selecting CUSTOM does not invoke value channel, reselecting a preset closes fields`() {
        var rawInvocations = 0
        composeRule.setContent {
            var settings by remember { mutableStateOf(PageSettings()) }
            var preset by remember { mutableStateOf<PageSizePreset?>(null) }
            TypenTheme {
                LayoutTab(
                    currentPageSettings = settings,
                    onPageSettingsChanged = { newSettings ->
                        rawInvocations++
                        settings = newSettings
                    },
                    selectedPageSizePreset = preset,
                    onPageSizePresetSelected = { preset = it },
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "CUSTOM").performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "CUSTOM 항목 클릭이 값 채널(onPageSettingsChanged)을 발화했다 — 실제 발화 횟수=" +
                "$rawInvocations"
        )
            .that(rawInvocations)
            .isEqualTo(0)

        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "A5").performClick()
        composeRule.waitForIdle()

        assertWithMessage("A5 선택 후 raw 발화가 1건이어야 한다 — 실제=$rawInvocations")
            .that(rawInvocations)
            .isEqualTo(1)
        composeRule.onNodeWithText("폭").assertDoesNotExist()
        composeRule.onNodeWithText("높이").assertDoesNotExist()
        composeRule.onNodeWithTag(LayoutTabTestTags.ORIENTATION_TALL).assertIsSelected()
        assertWithMessage(
            "A5 선택 후 앵커가 \"A5\" 가 아니다 — 실제=" +
                "\"${anchorText(LayoutTabTestTags.PAGE_SIZE_ANCHOR)}\""
        )
            .that(anchorText(LayoutTabTestTags.PAGE_SIZE_ANCHOR))
            .isEqualTo("A5")

        // 값 무변동 구간 — 현재(A5) 와 같은 프리셋을 재선택해도 필드는 닫힌 채다.
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "A5").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("폭").assertDoesNotExist()
    }

    /**
     * T48 — owner 전환 리셋. CUSTOM 클릭으로 필드를 연 뒤 `pageSize` 는 그대로 두고
     * `ownerPageId` 만 다른 [PageId] 로 바꾸면(LAYOUT 대상 페이지 전환) 필드가 닫히고
     * 세그먼트가 복귀한다(명시 의도 소멸) — `pageSize` 단일 키였다면 이 전이가 아무 효과도
     * 내지 못했을 것이다(누수 증명). 대조군 — `ownerPageId` 를 바꾸지 않으면 필드가 유지된다.
     */
    @Test
    fun `T48 changing ownerPageId while pageSize is unchanged resets the CUSTOM channel`() {
        val handles = hostToolbarPanelWithOwner()
        tabNode("LAYOUT", "레이아웃").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "CUSTOM").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("폭").performScrollTo().assertExists(
            "CUSTOM 클릭 직후 \"폭\" 필드가 표출되지 않았다"
        )

        // owner 를 다른 페이지로 전환 — pageSize 는 손대지 않는다.
        handles.ownerPageId.value = PageId("owner-b")
        composeRule.waitForIdle()

        composeRule.onNodeWithText("폭").assertDoesNotExist()
        composeRule.onNodeWithTag(LayoutTabTestTags.ORIENTATION_TALL).assertIsSelected()
    }

    /**
     * T48 대조군 — `ownerPageId` 를 바꾸지 않으면(같은 페이지) 필드가 유지된다.
     *
     * `PageId` 는 `value class`(구조적 동등성)라 같은 문자열의 새 인스턴스를 재대입해도
     * `mutableStateOf` 의 구조적 동등 정책상 상태 변경으로 기록되지 않는다 — 그래서 이
     * 대조군은 owner 는 그대로 둔 채 owner 와 무관한 recomposition(HOME↔LAYOUT 탭 왕복,
     * T4·T35 동형)만 유발해 "owner 가 같으면 무관한 recomposition 을 거쳐도 유지된다" 를
     * 실제로 잰다.
     */
    @Test
    fun `T48 control - keeping the same ownerPageId keeps the CUSTOM channel open`() {
        hostToolbarPanelWithOwner()
        tabNode("LAYOUT", "레이아웃").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "CUSTOM").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("폭").performScrollTo().assertExists()

        // owner 는 손대지 않고, 무관한 recomposition(탭 왕복)만 유발한다.
        tabNode("HOME", "홈").performClick()
        composeRule.waitForIdle()
        tabNode("LAYOUT", "레이아웃").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("폭").performScrollTo().assertExists(
            "ownerPageId 가 바뀌지 않았는데도 \"폭\" 필드가 사라졌다(대조군 실패)"
        )
    }
}
