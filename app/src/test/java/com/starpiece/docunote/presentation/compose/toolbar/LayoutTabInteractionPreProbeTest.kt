package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.width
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
import com.starpiece.docunote.domain.layout.model.MarginPreset
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [LayoutTab] `ExposedDropdownMenuBox` 상호작용과 mm 필드 commit modality 가 이 Robolectric
 * 환경에서 실제로 재현되는지 선확정하는 pre-probe다. 두 축을 독립적으로 실증한다.
 *
 * # 축 1 — ExposedDropdownMenuBox 3단 (여백 프리셋 드롭다운)
 *
 * (i) 앵커(`OutlinedTextField`) `performClick` → (ii) 메뉴 항목 노드 semantics 트리 출현
 * (`assertExists`) → (iii) 항목 `performClick` 이 상태 갱신 콜백(`onMarginPresetSelected`)을
 * 정확히 1회 발화. **실측: 3단 전부 GREEN** — `ExposedDropdownMenuBox` 는 `LibraryItemCardTest`
 * 의 plain `DropdownMenu` 선례와 마찬가지로 이 환경에서 열림·항목 클릭이 정상 재현된다(R1 이
 * 우려한 Popup 미컴포즈·클릭 미전달 어느 쪽도 발생하지 않았다). CUSTOM 은 값 공간에 대응점이
 * 없어 값 채널 콜백(`onPageSettingsChanged`)은 발화하지 않는다 — 클릭이 실제로 핸들러를
 * 구동했는지는 상태 갱신 콜백으로 판정한다.
 *
 * **측정 이력**: 최초 실측은 드롭다운 콜백의 상태/값 결선 분리 이전 코드에서 수행했고, 분리
 * 이후 CUSTOM 축의 오라클을 `onMarginPresetSelected` 발화 확인으로 교정했다 — 매체 판정의
 * 결론(`ExposedDropdownMenuBox` 3단이 이 환경에서 재현된다)은 두 시점 모두 동일하다.
 *
 * [dropdownAxisPositiveControlSelectingNonCustomItemAppliesPresetValue] 는 CUSTOM 이 아닌
 * 일반 프리셋("좁게") 선택이 실제 값 변환을 동반한 콜백을 발화하는지 확인하는 통제 실험이다
 * — CUSTOM 단독 테스트만으로는 "클릭이 아무 결과나 만들면 통과"하는 공허 통과 가능성을
 * 배제하지 못하므로, 값 변환까지 정확한 별도 시나리오로 오라클 도달 가능성을 고정한다.
 *
 * # 축 2 — mm 필드 commit modality
 *
 * 필드 텍스트 교체(`performTextReplacement`) → 포커스 이탈(다른 필드 클릭으로 실 포커스
 * 이동) → `onCommit` 경유 콜백 발화. **실측: GREEN** — `OutlinedTextField.onFocusChanged`
 * 기반 커밋이 이 환경에서 정상 재현된다(R2 가 우려한 포커스 이탈 미발화는 발생하지 않았다).
 *
 * **부수 실측 (mount-time 잡음)**: `MarginInputFields` 가 최초로 컴포지션에 진입하는 순간
 * (= CUSTOM 파생으로 4개 필드가 처음 mount 될 때) `onFocusChanged` 가 **4개 필드 전부에서
 * 무조건 1회씩 발화**하고, 각각 `onCommit`(수정 없는 원래 값)을 구동해 `onMarginsChanged`
 * 가 즉시 4회 호출된다 — 사용자의 어떤 조작보다도 먼저, `setContent` 직후 `waitForIdle` 만으로
 * 관측된다(디버그 스파이크로 타이밍 격리 확인: `performScrollTo`/`performClick`/
 * `performTextReplacement` 이전부터 이미 4회). 이는 Compose `onFocusChanged` 가 **최초
 * attach 시 현재 FocusState 를 무조건 1회 보고**하는 특성(진짜 focus 전이가 아니어도 콜백이
 * 온다) 때문이며, Robolectric 특유의 결함이 아니라 실기기에서도 재현되는 실 프로덕션 동작이다.
 * 값이 원본과 동일해 지금은 무해하지만(구조적 동치), 이는 §2.2.3-(4) 가 "포커스 이동만으로
 * 동일 값 `onMarginsChanged` 발화" 로 이미 특정한 P1 guard 폐쇄 대상의 실측 증거이기도 하다.
 * 이 잡음 때문에 축 2 오라클은 **mount 직후 baseline 카운트 대비 증분**으로 판정한다 —
 * 절대 0/1 카운트를 쓰면 이 mount 잡음과 뒤섞여 오라클이 부정확해진다.
 *
 * [commitAxisPositiveControlDifferentFieldAlsoCommitsExactlyOnce] 는 다른 필드(좌측)에서도
 * 동일 modality 가 성립하는지 확인하는 통제 실험이다 — "상단" 필드 1건만으로는 그 필드에
 * 특유한 우연(예: 리스트 첫 항목이라 다른 이유로 재조합됨)일 가능성을 배제하지 못한다.
 *
 * # 매체 판정 (Step 1.2)
 *
 * **판정: ① 실 조작 경로 확정** — 축 1·축 2 모두 폴백 없이 1급 매체(`performClick` /
 * `performTextReplacement` + 실 포커스 이동)로 GREEN 이다(축 2 는 mount 잡음을 baseline
 * 보정으로 격리한 뒤 GREEN). [LayoutTabPresetDropdownTest] 는 본 pre-probe 와 동일한 매체
 * (텍스트 식별 대신 [LayoutTabTestTags] 태그 식별로 전환)로 회귀 가드를 작성한다.
 *
 * 다만 mount 잡음의 처리 방식은 가드마다 다르다 — 회귀 가드의 G2 는 카운트 오라클을 쓰지
 * 않고 **최종 emit 값 단언**으로 잡음을 우회하며(마지막 S-L 단언만 직전 카운트 대비 증분을
 * 본다), "CUSTOM 이 값 채널을 발화하지 않는다" 는 사실은 필드가 mount 되지 않는 관측 전용
 * 배선(G1-b)으로 격리해 잰다.
 *
 * # 테스트 환경
 *
 * `RobolectricTestRunner` + `@Config(manifest = Config.NONE, sdk = [33],
 * qualifiers = "w1280dp-h800dp-land")` — 형제 규약(`InsertTabSliderCommitTest.kt:62-67`) 동형.
 * [LayoutTab] 을 240dp 툴바 폭으로 단독 호스팅한다(호스팅 선례
 * `InsertTabSliderCommitTest.kt:104-110`). 노드 식별은 **의도적으로** 텍스트 매칭
 * (`onNodeWithText` — `SemanticsProperties.Text`·`EditableText` 겸용, 형제 선례
 * `RenameDialogTest.kt`)을 쓴다 — 본 파일의 목적은 매체(Popup 컴포즈·클릭 전달·포커스 커밋)
 * 자체를 태그 도입 여부와 무관하게 실증하는 것이다. 태그 오라클 기반 회귀 가드는
 * [LayoutTabPresetDropdownTest] 가 담당한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h800dp-land")
class LayoutTabInteractionPreProbeTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    /** 어느 [MarginPreset] 에도 매칭되지 않는 4면 서로 다른 값 — 진입 즉시 CUSTOM 파생. */
    private val nonPresetMargins = PageMargins(
        left = 792_000L, // 22mm
        top = 720_000L, // 20mm
        right = 828_000L, // 23mm
        bottom = 756_000L // 21mm
    )

    private fun hostLayoutTab(
        settings: PageSettings,
        onChanged: (PageSettings) -> Unit,
        onPresetSelected: (MarginPreset) -> Unit = {}
    ) {
        composeRule.setContent {
            DocunoteTheme {
                LayoutTab(
                    currentPageSettings = settings,
                    onPageSettingsChanged = onChanged,
                    onMarginPresetSelected = onPresetSelected,
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeRule.waitForIdle()
    }

    /**
     * 축 1 (i)(ii)(iii) — 기본 문서(margins=NORMAL, 앵커 텍스트 "보통")에서 앵커 클릭 →
     * "사용자 정의" 항목 노드 출현 → 항목 클릭 → 콜백 정확히 1회.
     *
     * CUSTOM 은 값 공간에 대응점이 없어 `onPageSettingsChanged` 는 발화하지 않는다 —
     * 클릭이 `onClick` 핸들러를 실제로 구동했는지는 상태 갱신 콜백(
     * `onMarginPresetSelected`)의 발화 횟수로 판정한다.
     */
    @Test
    fun `axis1 anchor click opens menu then item click invokes callback exactly once`() {
        val emitted = mutableListOf<PageSettings>()
        val selectedPresets = mutableListOf<MarginPreset>()
        hostLayoutTab(
            PageSettings(),
            onChanged = { emitted += it },
            onPresetSelected = { selectedPresets += it }
        )

        // (i) 앵커 클릭 — 여백 프리셋 드롭다운 anchor 는 기본값 NORMAL("보통")으로 유일 식별
        composeRule.onNodeWithText("보통").performScrollTo().performClick()
        composeRule.waitForIdle()

        // (ii) 메뉴 항목 노드 출현 — CUSTOM 항목("사용자 정의")
        composeRule.onNodeWithText("사용자 정의").assertExists()

        // (iii) 항목 클릭 → 상태 갱신 콜백 정확히 1회, 값 채널 콜백은 0회(CUSTOM 은 값
        // 공간에 대응점이 없어 dispatch 경로에 진입하지 않는다)
        composeRule.onNodeWithText("사용자 정의").performClick()
        composeRule.waitForIdle()

        assertWithMessage(
            "여백 프리셋 드롭다운 CUSTOM 항목 클릭이 onMarginPresetSelected 를 정확히 1회 " +
                "발화하지 않았다 — ExposedDropdownMenuBox 항목 클릭이 이 환경에서 " +
                "onClick 핸들러까지 도달하지 못했을 수 있다"
        ).that(selectedPresets).containsExactly(MarginPreset.CUSTOM)

        assertWithMessage(
            "CUSTOM 선택이 값 공간에 대응점이 없는데도 onPageSettingsChanged 가 발화했다"
        ).that(emitted).isEmpty()
    }

    /**
     * 축 1 양성 컨트롤 — CUSTOM 이 아닌 일반 프리셋("좁게") 선택은 실제 값 변환을 동반한다.
     * CUSTOM 만으로는 매처가 "무엇이든 클릭되면 통과"하는 공허 통과 가능성을 배제하지
     * 못하므로, 값 변환까지 정확한 시나리오로 오라클 도달 가능성을 고정한다.
     */
    @Test
    fun `dropdownAxisPositiveControlSelectingNonCustomItemAppliesPresetValue`() {
        val emitted = mutableListOf<PageSettings>()
        hostLayoutTab(PageSettings(), onChanged = { emitted += it })

        composeRule.onNodeWithText("보통").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("좁게").assertExists().performClick()
        composeRule.waitForIdle()

        assertWithMessage("비-CUSTOM 프리셋(\"좁게\") 선택 콜백이 정확히 1회 발화하지 않았다")
            .that(emitted)
            .hasSize(1)
        assertWithMessage("\"좁게\" 선택 결과 margins 가 NARROW 리터럴(사방 457,200 EMU)과 다르다")
            .that(emitted.single().margins)
            .isEqualTo(PageMargins(left = 457_200L, top = 457_200L, right = 457_200L, bottom = 457_200L))
    }

    /**
     * 축 2 (i)(ii)(iii) — 비프리셋 여백(CUSTOM 파생) 문서에서 "상단" 필드 텍스트 교체 →
     * (커밋 전 증분 0회 중간 관측) → 다른 필드("21" — 하단) 클릭으로 포커스 이탈 →
     * `onCommit` 경유 콜백 증분 정확히 1회, 상단 값만 교체된 독립 리터럴 margins.
     *
     * mount 잡음(KDoc 상단 "부수 실측" 참조) 때문에 절대 카운트가 아니라 `baseline`
     * (mount 직후 카운트) 대비 증분으로 판정한다.
     */
    @Test
    fun `axis2 field text replace then focus loss invokes commit exactly once`() {
        val emitted = mutableListOf<PageSettings>()
        hostLayoutTab(PageSettings(margins = nonPresetMargins), onChanged = { emitted += it })

        // 전제 — CUSTOM 파생으로 mm 필드가 이미 노출돼 있다 (상단 = 20mm)
        composeRule.onNodeWithText("20").assertExists()
        val baseline = emitted.size

        // (i) 텍스트 교체 — 아직 포커스 보유 상태, 커밋 전 (mount 잡음 이후 증분 없음을 확인)
        composeRule.onNodeWithText("20").performScrollTo().performTextReplacement("99")
        composeRule.waitForIdle()
        assertWithMessage("텍스트 교체 직후(포커스 이탈 전) 콜백이 baseline 대비 추가 발화했다 " +
            "— 커밋이 onFocusChanged 가 아닌 onValueChange 에서 일어나고 있다")
            .that(emitted.size)
            .isEqualTo(baseline)

        // (ii) 포커스 이탈 — 다른 필드(하단, "21") 클릭
        composeRule.onNodeWithText("21").performScrollTo().performClick()
        composeRule.waitForIdle()

        // (iii) 커밋 콜백 baseline 대비 증분 정확히 1회, 상단만 99mm(3,564,000 EMU)로 교체
        assertWithMessage(
            "포커스 이탈 후 onMarginsChanged 경유 콜백이 baseline 대비 정확히 1회 증분하지 " +
                "않았다 — 이 환경에서 onFocusChanged(isFocused=false) 가 재현되지 않을 수 있다"
        ).that(emitted.size).isEqualTo(baseline + 1)
        assertWithMessage("커밋 결과 margins 가 상단만 교체된 독립 리터럴과 다르다")
            .that(emitted.last().margins)
            .isEqualTo(
                PageMargins(left = 792_000L, top = 3_564_000L, right = 828_000L, bottom = 756_000L)
            )
    }

    /**
     * 축 2 양성 컨트롤 — 다른 필드(좌측)에서도 동일 modality 가 성립한다. "상단" 필드
     * 1건만으로는 그 필드에 특유한 우연일 가능성을 배제하지 못하므로 별도 필드로 재확인한다.
     */
    @Test
    fun `commitAxisPositiveControlDifferentFieldAlsoCommitsExactlyOnce`() {
        val emitted = mutableListOf<PageSettings>()
        hostLayoutTab(PageSettings(margins = nonPresetMargins), onChanged = { emitted += it })
        val baseline = emitted.size

        composeRule.onNodeWithText("22").performScrollTo().performTextReplacement("55")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("23").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertWithMessage("좌측 필드 커밋 콜백이 baseline 대비 정확히 1회 증분하지 않았다")
            .that(emitted.size)
            .isEqualTo(baseline + 1)
        assertWithMessage("커밋 결과 margins 가 좌측만 55mm(1,980,000 EMU)로 교체된 값과 다르다")
            .that(emitted.last().margins)
            .isEqualTo(
                PageMargins(left = 1_980_000L, top = 720_000L, right = 828_000L, bottom = 756_000L)
            )
    }
}
