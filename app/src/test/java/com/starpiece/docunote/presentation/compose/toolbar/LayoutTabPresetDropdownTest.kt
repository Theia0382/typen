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
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [LayoutTab] 여백/용지 크기 프리셋 드롭다운 회귀 가드 — G1(AC1)·G2(AC1 괄호)·G3(AC2) 초판.
 *
 * # G1 — 여백 "사용자 정의" 선택 도달 불가 (AC1)
 *
 * 구 시그니처(`currentPageSettings`/`onPageSettingsChanged` echo 만) 하네스로 앵커 클릭 →
 * CUSTOM 항목 클릭 → mm 필드 4종 노출 + 앵커 "사용자 정의" 표시를 단언한다. **pre-fix
 * RED 실측**: 현행 `applyMarginPreset(CUSTOM)` 이 `currentPageSettings` 를 무변경 반환하므로
 * (`LayoutTab.kt` early-return), CUSTOM 클릭이 echo 상태를 전혀 바꾸지 못하고
 * `currentMarginPreset` 파생값이 그대로 NORMAL 로 남는다 — mm 필드가 노출되지 않고 앵커도
 * "보통" 그대로다(AC1 결함 그 자체의 직접 재현).
 *
 * # G2 — CUSTOM 4면이 프리셋 동치가 되면 sticky 하지 않고 즉시 이탈 (AC1 괄호, 2차 결함)
 *
 * 비프리셋 여백(720,000 EMU 사방, CUSTOM 파생) seed 로 mm 필드가 이미 노출된 상태에서
 * 4면을 순차로 40mm(NORMAL 동치)로 commit한다. **pre-fix RED 실측**: commit 자체(①)는
 * 정상 발생하지만, 4면이 전부 NORMAL 값과 일치하는 순간 `currentMarginPreset` 파생이
 * NORMAL 로 반전해 `MarginInputFields` 가 컴포지션을 이탈한다(②③ 실패) — "편집 중이던
 * 필드가 사용자 조작 없이 사라진다"는 2차 결함의 직접 재현이다. **성격은 신규 보강**(회귀
 * 복원이 아니라 sticky 요구사항 신설)이나, pre-fix 코드에서도 이 시퀀스로 결함이 실측
 * 재현되므로 RED 는 측정 가능하다(Planning §2.7.2 G2 행).
 *
 * # G3 — 용지 크기 열거에 CUSTOM 이 노출된다 (AC2)
 *
 * 현행 `PageSizePreset.entries.forEach` 는 필터가 없어 CUSTOM 항목이 그대로 열거된다.
 * **pre-fix RED 실측**: absence 오라클(①)이 CUSTOM 항목의 실재로 실패한다 — 태그
 * 미부착이었다면 이 absence 오라클이 vacuously PASS 했을 함정을 Step 1.3 의 선행 태그
 * 부착이 차단한다(§2.7.3-1 RED 유효성 규칙). 양성 컨트롤(②, A4/A5 존재)은 pre-fix 에서도
 * GREEN — absence 오라클의 matcher 도달 가능성을 스위트 안에서 고정한다. ③(P7)은 비프리셋
 * 용지 문서에서 앵커 표시("사용자 정의")는 pre-fix 에서도 이미 성립하고, 열거 부재만 결함
 * 재현으로 실패한다.
 *
 * # RED 유효성 판정 (§2.7.3-1)
 *
 * 각 테스트의 실패는 반드시 "결함 재현으로 인한 단언 실패" 여야 하며, 매체 실패(조작
 * 불달)나 양성 컨트롤 실패로 인한 RED 는 무효다. G1/G2 는 mm 라벨·앵커 텍스트 단언이
 * 실패하는 것으로, G3 는 absence 오라클이 CUSTOM 노드의 실재로 실패하는 것으로 각각
 * 결함 재현임을 확인한다 — 로그 채록은 본 파일과 짝인 Implementation Worklog 가 보존한다.
 *
 * # 식별 규약
 *
 * 드롭다운 앵커·메뉴 항목은 [LayoutTabTestTags] 상수로만 식별한다("사용자 정의" 3중
 * 중복 — Investigation §2.8). mm 필드 4종은 예외로 라벨 텍스트("상단"/"하단"/"좌측"/"우측",
 * `LayoutTab` 내 유일)를 쓴다(Planning §2.7.1).
 *
 * # 테스트 환경
 *
 * `RobolectricTestRunner` + `@Config(manifest = Config.NONE, sdk = [33],
 * qualifiers = "w1280dp-h800dp-land")` — 형제 규약(`InsertTabSliderCommitTest.kt:62-67`) 동형.
 * [LayoutTab] 을 240dp 툴바 폭으로 단독 호스팅한다. 하네스는 구 시그니처(파라미터 2개)만
 * 사용한다 — Stage 2 에서 신규 파라미터(`selectedMarginPreset`/`onMarginPresetSelected`)
 * 결선으로 v2 전환한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h800dp-land")
class LayoutTabPresetDropdownTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    /**
     * [LayoutTab] 을 240dp 폭으로 호스팅한다. `settings` 상태를 **composable 내부에서
     * `remember` 로 소유**해 [LayoutTab] 의 `currentPageSettings` 가 매 커밋마다 실제로
     * 재구독·재구성되도록 한다 — 외부에서 값만 캡처해 넘기면(구독 없는 plain 파라미터) 콜백이
     * 발화해도 컴포저블이 갱신을 관측하지 못해 다단계 순차 commit(G2)이 매번 최초 seed
     * 스냅샷을 기준으로 재계산되는 "last write wins" 결함을 낳는다(디버그 스파이크로 격리
     * 확인 — 하네스 결함이며 프로덕션 결함이 아니다).
     *
     * @param onChanged 매 `onPageSettingsChanged` 발화마다 그대로 전달받는 캡처 콜백(assert 용)
     */
    private fun hostLayoutTab(
        seed: PageSettings,
        onChanged: (PageSettings) -> Unit
    ) {
        composeRule.setContent {
            var settings by remember { mutableStateOf(seed) }
            DocunoteTheme {
                LayoutTab(
                    currentPageSettings = settings,
                    onPageSettingsChanged = {
                        settings = it
                        onChanged(it)
                    },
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
    fun `G1 v1 selecting CUSTOM margin preset reveals mm fields and updates anchor`() {
        hostLayoutTab(PageSettings()) {}

        composeRule.onNodeWithTag(LayoutTabTestTags.MARGIN_PRESET_ANCHOR).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LayoutTabTestTags.MARGIN_PRESET_ITEM_PREFIX + "CUSTOM").performClick()
        composeRule.waitForIdle()

        listOf("상단", "하단", "좌측", "우측").forEach { label ->
            composeRule.onNodeWithText(label).assertExists(
                "\"$label\" mm 입력 필드가 노출되지 않았다 — 여백 \"사용자 정의\" 선택이 " +
                    "반영되지 않았다(AC1 결함 재현)"
            )
        }

        assertWithMessage(
            "여백 프리셋 앵커 표시값이 \"사용자 정의\" 로 갱신되지 않았다(AC1 결함 재현) — " +
                "실제 표시값=\"${anchorText(LayoutTabTestTags.MARGIN_PRESET_ANCHOR)}\""
        )
            .that(anchorText(LayoutTabTestTags.MARGIN_PRESET_ANCHOR))
            .isEqualTo("사용자 정의")
    }

    // ===== G2 — AC1 괄호 =====

    @Test
    fun `G2 committing 4 fields to NORMAL-equivalent value keeps CUSTOM state (sticky)`() {
        val emitted = mutableListOf<PageSettings>()
        val seed = PageSettings(
            margins = PageMargins(left = 720_000L, top = 720_000L, right = 720_000L, bottom = 720_000L)
        )
        hostLayoutTab(seed) { emitted += it }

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
}
