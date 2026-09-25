package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.domain.editor.TextFormatPatch
import com.starpiece.docunote.domain.preferences.RecentColorRepository
import com.starpiece.docunote.presentation.compose.screens.layers.CursorLayerTestTags
import com.starpiece.docunote.presentation.compose.screens.layers.SelectionLayerTestTags
import com.starpiece.docunote.presentation.compose.toolbar.TextColors
import com.starpiece.docunote.presentation.compose.toolbar.toColorHexTag
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 색상 팔레트 모달 창과 IME 세션의 결합을 HOME 표면 실호스팅으로 봉인한다.
 *
 * 모달 창이 여는 컴포지션 수명 양보(claim)가 [com.starpiece.docunote.presentation.compose.screens.ImeFocusReclaimEffect]
 * 의 즉시 재획득을 억제해 그 순간 문서 세션이 비활성화됨(T32)을, 그리드·최근 행 탭(창은 열지만
 * 스와치 탭 자체는 커밋과 동시에 닫힘)이 세션·선택에 미치는 영향(T33·최근 행)을, HSV 조작 중
 * 세션·선택이 유지됨을, 그리고 하강 에지·창 claim 순서(G89·G90)를 함께 봉인한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class ImeSessionColorSurfaceGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun extendSelectionByWord(editorViewModel: EditorViewModel) {
        editorViewModel.dispatch(
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.ParagraphStart, MoveGranularity.Character))
        )
        repeat(5) {
            editorViewModel.dispatch(
                EditorCommand.ExtendSelection(CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character))
            )
        }
    }

    /**
     * T50 계열(T50 · T50-u) 공용 프렐류드 — 선택("page1")을 세우고 팔레트 → 사용자 지정 →
     * HEX 클릭으로 모달 창을 연다. 창이 열린 뒤에도 선택이 range 로 유지됨을 여기서 확정해,
     * 각 시나리오가 그 전제 위에서 자신의 조작만 잇는다.
     */
    private fun establishSelectionThenClaimHexField(editorViewModel: EditorViewModel) {
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        extendSelectionByWord(editorViewModel)
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건 — 비-collapsed selection(\"page1\")이 성립해야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()
        assertWithMessage("사전조건 — 선택 텍스트가 \"page1\" 이어야 한다")
            .that(editorViewModel.selectedText()).isEqualTo("page1")

        composeTestRule.onNodeWithTag("paletteTrigger-textColor").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("palettePicker-custom").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("palettePicker-hex").performClick()
        composeTestRule.waitForIdle()

        assertWithMessage("① RED 축 — 모달 창이 열린 뒤 선택이 range 로 유지돼야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()
        composeTestRule.onNodeWithTag(SelectionLayerTestTags.SELECTION_CANVAS).assertExists()
        PageNavigationGuardHarness.assertDocumentSessionInactiveIgnoringOtherFocus(
            composeTestRule, "모달 창이 열린 동안에도 문서 세션은 비활성이어야 한다"
        )
        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertDoesNotExist()
        composeTestRule.onNodeWithTag("palettePicker-hex").assertIsFocused()
    }

    /**
     * 트리거 클릭이 모달 창의 컴포지션 수명 양보(claim)로 IME 기본 focus 재획득을 억제해
     * 그 순간(claims 0→1) 문서 세션이 이미 비활성이다(caret 소거 ∧ 문서 캐리어 필드
     * `SetText` 부재) — 창은 열려 있는 한 클레임을 쥐므로, HEX 유효 입력 뒤 완료(Done)해도
     * 선택은 range 로 유지된다(모달 창의 claim 은 Done 으로 풀리지 않는다). 카드 헤더의
     * 닫기 버튼으로 창을 닫아야 비로소 claim 이 풀려 선택이 collapse 되고, 그 시점에도
     * 문서 필드는 reclaim 으로 focus 만 되찾되 `readOnly` 라 `SetText` 액션이 없어 세션은
     * 비활성인 채다(재상승 없음).
     */
    @Test
    fun `모달 창 claim은 세션을 비활성화하고 Done 뒤에도 range를 유지하며 닫혀야 collapse된다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        establishSelectionThenClaimHexField(editorViewModel)

        // focus 를 쥔 EditableText 노드는 창마다 소유자가 있다 — 모달 창의 HEX 필드 · 활동
        // 창의 IME 캐리어(창 focus 를 잃어도 Compose focus 를 유지한다) 두 곳이라 계수는
        // 2다(range 선택이 함께 띄우는 텍스트 컨텍스트 메뉴 항목은 EditableText 가 없어
        // 원시 isFocused() 전역 계수를 쓰면 3으로 오염된다 — T33 과 같은 사유).
        composeTestRule.onAllNodes(isFocused() and SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText))
            .assertCountEquals(2)

        composeTestRule.onNodeWithTag("palettePicker-hex").performImeAction()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("palettePicker-hex").assertIsNotFocused()
        assertWithMessage("Done 뒤에도 모달 창이 열려 있는 한 range 로 유지돼야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()
        PageNavigationGuardHarness.assertDocumentSessionInactiveIgnoringOtherFocus(
            composeTestRule, "Done 뒤에도 모달 창이 열려 있는 한 문서 세션은 비활성이어야 한다"
        )

        composeTestRule.onNodeWithContentDescription("사용자 지정 색 닫기").performClick()
        composeTestRule.waitForIdle()

        assertWithMessage("닫힌 뒤 선택이 collapse 돼야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
        PageNavigationGuardHarness.assertSessionInactive(
            composeTestRule,
            "닫힌 뒤 문서 필드가 focus 만 되찾고(reclaim) 세션은 비활성인 채여야 한다" +
                "(readOnly 유지 — SetText 부재, 재상승 없음)"
        )
    }

    /**
     * T33 — 서식 표면 유지 회귀 대조군. 스와치 탭은 claim 채널을 타지 않으므로(팝업 그리드
     * 탭은 [ColorPalettePopup] 의 `onColorSelected` 직결, focus 요구 없음) 세션·선택·caret 이
     * 전부 유지된다. [PageNavigationGuardHarness.assertSessionActive] 는 focus 를 쥔
     * `EditableText` 필드가 정확히 1개임을 이미 내부에서 강제하므로(문서 필드 focus 배타
     * 유지), 비-collapsed selection 이 함께 띄우는 텍스트 컨텍스트 메뉴([TextContextMenuController])
     * 항목의 별도 focus 소유와는 간섭하지 않는다 — 원시 `isFocused()` 전역 계수는 그 메뉴
     * 항목까지 세어 오탐하므로 쓰지 않는다.
     * 그리드가 열려 있는 동안에도 이 창이 컴포지션 수명 claim 을 쥐므로, 스와치를
     * 고르면 즉시 그 색을 범위에 적용·기록하고(그리드 탭은 커밋 콜백이 기록도 겸한다면 그
     * 값을) 창을 닫는다 — 닫힘이 claim 을 풀어 선택이 collapse 된다.
     *
     * Robolectric 은 팔레트 창의 실 IME 효과(창 flags)를 재현하지 않으므로 이 leg 는 창
     * 속성의 증명이 아니라 값·선택 종단의 회귀 대조군이다 — 판정면은 실기기다.
     */
    @Test
    fun `그리드 스와치 탭은 범위를 칠하고 창을 닫아 선택을 접는다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        extendSelectionByWord(editorViewModel)
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건 — 비-collapsed selection 이 성립해야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()

        composeTestRule.onNodeWithTag("paletteTrigger-textColor").performClick()
        composeTestRule.waitForIdle()
        PageNavigationGuardHarness.assertDocumentSessionInactiveIgnoringOtherFocus(
            composeTestRule, "그리드가 열린 동안에도 문서 세션은 비활성이어야 한다"
        )

        // 하네스 기본 텍스트 색(검정, TextFormat 기본값)과 다른 스와치를 지목한다.
        val swatchArgb = TextColors.Red.toArgb()
        assertWithMessage("사전조건 — 지목한 스와치가 하네스 기본 텍스트 색과 같다")
            .that(swatchArgb).isNotEqualTo(0xFF000000.toInt())
        composeTestRule.onNodeWithTag("paletteColor-${swatchArgb.toColorHexTag()}").performClick()
        composeTestRule.waitForIdle()

        val paragraphAfterApply = (editorViewModel.document.value.pages.first() as PermanentPage)
            .flow.paragraphs.first()
        assertWithMessage("선택 범위 전체가 그 스와치 색으로 칠해져야 한다")
            .that(paragraphAfterApply.runs.all { it.format.color == swatchArgb }).isTrue()
        composeTestRule.onAllNodes(SwatchNodesMatcher).assertCountEquals(0)
        assertWithMessage("창이 닫히면 선택이 collapse 돼야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
        PageNavigationGuardHarness.assertSessionInactive(
            composeTestRule, "그리드 탭 뒤에도 세션은 비활성인 채여야 한다(재상승 없음)"
        )
    }

    /**
     * 최근 사용 색 행 스와치 탭은 그리드 스와치 탭과 같은 형상이다(창이 닫혀 선택이 접힌다) —
     * [ColorPalettePopup] 의 `onRecentSwatchSelected` 가 `onColorSelected`(커밋) +
     * `onRecentColorUsed`(기록) 뒤 창을 닫는다. 호스팅 이전에 [RecentColorRepository] 에 직접
     * 선기록해 최근 행을 채운다 — 절 닫힘 기록 경로 자체(다른 표면 전파·명령 비경유)는
     * [RecentColorEndToEndGuardTest] 가 별도로 봉인한다.
     */
    @Test
    fun `최근 사용 색 행 탭은 선택 범위에 그 색을 적용하고 창을 닫아 선택을 접는다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val repository = GlobalContext.get().get<RecentColorRepository>()
        runBlocking { repository.record(0x2A9D8F) }

        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        extendSelectionByWord(editorViewModel)
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건 — 비-collapsed selection 이 성립해야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()
        // 선택 범위 = 첫 문단 전체("page1") — 아래 "문단의 run 전건이 그 색" 판정이 곧 "선택 범위가
        // 그 색" 판정이 되는 근거다.
        assertWithMessage("사전조건 — 선택 텍스트가 \"page1\" 이어야 한다")
            .that(editorViewModel.selectedText()).isEqualTo("page1")

        composeTestRule.onNodeWithTag("paletteTrigger-textColor").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodesWithTag("recentColor-textColor-FF2A9D8F")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("recentColor-textColor-FF2A9D8F").performClick()
        composeTestRule.waitForIdle()

        val paragraphAfterApply = (editorViewModel.document.value.pages.first() as PermanentPage)
            .flow.paragraphs.first()
        assertWithMessage("선택 범위 전체가 그 색으로 칠해져야 한다")
            .that(paragraphAfterApply.runs.all { it.format.color == 0xFF2A9D8F.toInt() }).isTrue()
        assertWithMessage("최근 행 탭 뒤 창이 닫혀 selection 이 collapse 돼야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
        PageNavigationGuardHarness.assertSessionInactive(
            composeTestRule, "최근 행 탭 뒤에도 세션은 비활성인 채여야 한다(재상승 없음)"
        )
    }

    /**
     * 편집 카드의 HSV 면(Hue 슬라이더·SV 면)은 이 카드를 감싸는 모달 창이 컴포지션 수명으로
     * 이미 claim 을 쥐고 있으므로, 카드가 열리는 순간부터 문서 세션은 비활성이고
     * 선택은 range 로 유지된다 — Hue·SV 조작 자체는 그 상태를 바꾸지 않는다(조작 중 focus
     * 이동이 claim·세션 축을 건드리지 않음을 확인). 카드를 닫아야 비로소 선택이 collapse 된다.
     */
    @Test
    fun `편집 카드의 HSV 조작 중에는 세션 비활성과 range가 유지되고 닫으면 collapse된다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        extendSelectionByWord(editorViewModel)
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건(HSV) — 비-collapsed selection 이 성립해야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()

        composeTestRule.onNodeWithTag("paletteTrigger-textColor").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("palettePicker-custom").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("palettePicker-hue").performTouchInput { swipeRight() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("palettePicker-sv").performTouchInput { swipeRight() }
        composeTestRule.waitForIdle()

        PageNavigationGuardHarness.assertDocumentSessionInactiveIgnoringOtherFocus(
            composeTestRule, "HSV — Hue·SV 조작 뒤에도 모달 창이 열려 있는 한 문서 세션은 비활성이어야 한다"
        )
        // 선택이 서 있는 동안 caret 은 의도적으로 그려지지 않는다(`SelectionLayer` 가 대신
        // 하이라이트를 그린다) — 유지 축의 시각 증거는 선택 레이어 존속으로 잰다.
        composeTestRule.onNodeWithTag(SelectionLayerTestTags.SELECTION_CANVAS).assertExists()
        assertWithMessage("HSV — Hue·SV 조작 뒤에도 selection 은 range 로 유지돼야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()

        composeTestRule.onNodeWithContentDescription("사용자 지정 색 닫기").performClick()
        composeTestRule.waitForIdle()

        assertWithMessage("HSV — 카드를 닫으면 selection 이 collapse 돼야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
        PageNavigationGuardHarness.assertSessionInactive(
            composeTestRule, "HSV — 닫힌 뒤에도 세션은 비활성인 채여야 한다(재상승 없음)"
        )
    }

    /**
     * T42(a) — HOME 표면의 HEX 즉시 commit 은 Done 없이도 [EditorViewModel.pendingFormat]
     * 에 즉시 반영되고, collapsed selection 위 서식 명령은 [EditorEngineImpl] 이 NoOp 처리해
     * Undo entry 를 남기지 않는다(push 0). 문자 단위 입력(6키)만으로 판정한다 —
     * `performImeAction()` 호출 없음.
     *
     * 하네스 정적 문서의 기본 텍스트 색은 0x1976D2 와 달라야 한다(값 멱등 게이트·"마지막 값
     * 우선" 병합의 비공허 전제) — 착수 시 이를 먼저 확인한다.
     */
    @Test
    fun `HEX 문자 단위 입력은 Done 없이 pendingFormat에 즉시 반영되고 Undo를 남기지 않는다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        composeTestRule.waitForIdle()

        val initialColor = (editorViewModel.document.value.pages.first() as PermanentPage)
            .flow.paragraphs.first().runs.first().format.color
        assertWithMessage("사전조건 — 하네스 기본 텍스트 색이 입력 리터럴(0x1976D2)과 같으면 " +
            "값 멱등 게이트가 이 leg 를 공허하게 만든다")
            .that(initialColor).isNotEqualTo(0xFF1976D2.toInt())
        assertWithMessage("사전조건 — 프렐류드 뒤 canUndo 는 false 여야 한다")
            .that(editorViewModel.canUndo.value).isFalse()

        composeTestRule.onNodeWithTag("paletteTrigger-textColor").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("palettePicker-custom").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("palettePicker-hex").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("palettePicker-hex").performTextClearance()
        for (ch in "1976D2") {
            composeTestRule.onNodeWithTag("palettePicker-hex").performTextInput(ch.toString())
            composeTestRule.waitForIdle()
        }

        assertWithMessage("T42(a) — Done 없이 문자 단위 입력만으로 pendingFormat 이 즉시 반영돼야 한다")
            .that(editorViewModel.pendingFormat.value?.color).isEqualTo(0xFF1976D2.toInt())
        assertWithMessage("T42(a) — collapsed selection 위 pendingFormat 반영은 NoOp 이라 Undo 를 남기지 않는다")
            .that(editorViewModel.canUndo.value).isFalse()
    }

    /**
     * T46(a) — HOME 에서 HEX 로 정한 색이 문서 텍스트에 입혀지는 본체 시나리오. HEX 6자 커밋 뒤
     * **Done 없이** 카드 밖(scrim) 탭으로 창을 닫고 문서를 tap(재개)하면 `MoveCursor` 가
     * `resumesEditing = true` 를 실어 pendingFormat 을 보존한다(참고: editor Spec §4.3.3.3).
     * 재개 tap 뒤 첫 [EditorCommand.InsertText] 가 그 색으로 착지하고, Undo 로 되돌릴 수 있다.
     * 창이 열린 채로는 문서 tap 이 JVM 에서 창 겹침을 재현하지 못해 거짓 통과가 되므로,
     * 반드시 scrim 으로 먼저 닫는다.
     */
    @Test
    fun `HEX 문자 단위 입력 뒤 scrim으로 닫고 재개 tap하면 pendingFormat이 보존되고 첫 입력에 적용된다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        composeTestRule.waitForIdle()

        val initialColor = (editorViewModel.document.value.pages.first() as PermanentPage)
            .flow.paragraphs.first().runs.first().format.color
        assertWithMessage("사전조건 — 하네스 기본 텍스트 색이 입력 리터럴(0x1976D2)과 같으면 " +
            "값 멱등 게이트가 이 leg 를 공허하게 만든다")
            .that(initialColor).isNotEqualTo(0xFF1976D2.toInt())
        assertWithMessage("사전조건 — 프렐류드 뒤 canUndo 는 false 여야 한다")
            .that(editorViewModel.canUndo.value).isFalse()

        composeTestRule.onNodeWithTag("paletteTrigger-textColor").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("palettePicker-custom").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("palettePicker-hex").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("palettePicker-hex").performTextClearance()
        for (ch in "1976D2") {
            composeTestRule.onNodeWithTag("palettePicker-hex").performTextInput(ch.toString())
            composeTestRule.waitForIdle()
        }
        assertWithMessage("중간 확인 — 문자 단위 입력만으로 pendingFormat 이 즉시 반영돼야 한다")
            .that(editorViewModel.pendingFormat.value?.color).isEqualTo(0xFF1976D2.toInt())

        composeTestRule.onNodeWithTag("paletteModal-scrim")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.waitForIdle()
        PageNavigationGuardHarness.assertSessionInactive(
            composeTestRule, "닫힌 직후 세션은 비활성인 채여야 한다"
        )

        // Done 없이 문서 재개 tap(닫힌 뒤라 JVM 에서도 도달 가능한 순서).
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)

        assertWithMessage("① RED 축 — 재개 tap 뒤 pendingFormat 이 해제됐다(resumesEditing 미보존)")
            .that(editorViewModel.pendingFormat.value?.color).isEqualTo(0xFF1976D2.toInt())
        PageNavigationGuardHarness.assertSessionActive(
            composeTestRule, "② 재개 tap 뒤 문서 세션은 활성이어야 한다"
        )
        assertWithMessage("③ 재개 tap 자체는 Undo 대상이 아니다")
            .that(editorViewModel.canUndo.value).isFalse()

        editorViewModel.dispatch(EditorCommand.InsertText("Ω"))

        val cursorParagraphId = editorViewModel.cursor.value.paragraphId
        val paragraphAfterInsert = (editorViewModel.document.value.pages.first() as PermanentPage)
            .flow.paragraphs.first { it.id == cursorParagraphId }
        assertWithMessage("④ 첫 입력이 보존된 pendingFormat 색으로 착지해야 한다")
            .that(
                paragraphAfterInsert.runs.any {
                    it.text.contains("Ω") && it.format.color == 0xFF1976D2.toInt()
                }
            ).isTrue()
        assertWithMessage("⑤ 첫 입력이 pendingFormat 을 소비해야 한다")
            .that(editorViewModel.pendingFormat.value).isNull()
        assertWithMessage("⑥ 소비 뒤 canUndo 는 true 여야 한다")
            .that(editorViewModel.canUndo.value).isTrue()

        editorViewModel.undo()

        val paragraphAfterUndo = (editorViewModel.document.value.pages.first() as PermanentPage)
            .flow.paragraphs.first { it.id == cursorParagraphId }
        assertWithMessage("⑦ undo 뒤 삽입 문자가 사라져야 한다")
            .that(paragraphAfterUndo.runs.any { it.text.contains("Ω") }).isFalse()
        assertWithMessage("⑦ undo 뒤 pendingFormat 도 null 이어야 한다(⑤ 소비로 이미 null — 보완 단언)")
            .that(editorViewModel.pendingFormat.value).isNull()
    }

    /**
     * T46(b) — 대조군. Active 중(무 claim) 서식 선언 뒤 다른 위치 tap 은 통상 이동
     * (`resumesEditing = false`)이라 현행대로 pendingFormat 을 해제한다(참고: editor Spec §4.3.3.3
     * 현행 유지).
     */
    @Test
    fun `Active 중 서식 선언 뒤 다른 위치 tap은 통상 이동이라 pendingFormat을 해제한다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        composeTestRule.waitForIdle()

        editorViewModel.dispatch(EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true)))
        assertWithMessage("사전조건(T46(b)) — Active 중 서식 선언 뒤 pendingFormat 이 non-null 이어야 한다")
            .that(editorViewModel.pendingFormat.value).isNotNull()

        // Active 중 tap(resumesEditing = false) — 이동으로 해제.
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)

        assertWithMessage("T46(b) — Active 중 tap 뒤 pendingFormat 은 해제돼야 한다(대조군)")
            .that(editorViewModel.pendingFormat.value).isNull()
    }

    /**
     * T50 — 선택 범위가 있으면 HEX 유효 6자리 커밋이 그 범위에 즉시 적용된다.
     * claim 진입(HEX click)이 더 이상 선택을 접지 않고, 문자 단위 입력만으로 문서 텍스트 색이
     * 즉시 바뀌며(Undo 1) 선택은 range 로 유지된다. Done 은 모달 창의 claim 을 풀지 않으므로
     * Done 뒤에도 range 로 유지되고, 카드를 닫아야(X) 비로소 claim 이 풀리며 접힌다.
     */
    @Test
    fun `선택 범위가 있으면 HEX 유효값이 즉시 그 범위에 적용된다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        val initialColor = (editorViewModel.document.value.pages.first() as PermanentPage)
            .flow.paragraphs.first().runs.first().format.color
        assertWithMessage("사전조건 — 하네스 기본 텍스트 색이 입력 리터럴(0x1976D2)과 같으면 " +
            "값 멱등 게이트가 이 leg 를 공허하게 만든다")
            .that(initialColor).isNotEqualTo(0xFF1976D2.toInt())
        assertWithMessage("사전조건 — canUndo 는 false 여야 한다")
            .that(editorViewModel.canUndo.value).isFalse()

        establishSelectionThenClaimHexField(editorViewModel)

        composeTestRule.onNodeWithTag("palettePicker-hex").performTextClearance()
        for (ch in "1976D2") {
            composeTestRule.onNodeWithTag("palettePicker-hex").performTextInput(ch.toString())
            composeTestRule.waitForIdle()
        }

        val paragraphAfterApply = (editorViewModel.document.value.pages.first() as PermanentPage)
            .flow.paragraphs.first()
        assertWithMessage("② T50 — 선택 범위 전체가 즉시 그 색으로 칠해져야 한다")
            .that(paragraphAfterApply.runs.all { it.format.color == 0xFF1976D2.toInt() }).isTrue()
        assertWithMessage("② T50 — 문단 텍스트는 변형 없이 그대로 \"page1\" 이어야 한다")
            .that(paragraphAfterApply.runs.joinToString("") { it.text }).isEqualTo("page1")
        assertWithMessage("③ T50 — range 적용은 Undo 대상이어야 한다")
            .that(editorViewModel.canUndo.value).isTrue()
        assertWithMessage("④ T50 — 적용 뒤에도 선택은 range 로 유지돼야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()
        assertWithMessage("⑤ T50 — range 적용은 pendingFormat 경로가 아니다")
            .that(editorViewModel.pendingFormat.value).isNull()

        composeTestRule.onNodeWithTag("palettePicker-hex").performImeAction()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("palettePicker-hex").assertIsNotFocused()
        assertWithMessage("⑥ T50 — Done 은 모달 창의 claim 을 풀지 않아 range 로 유지돼야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()
        composeTestRule.onNodeWithTag(SelectionLayerTestTags.SELECTION_CANVAS).assertExists()
        PageNavigationGuardHarness.assertDocumentSessionInactiveIgnoringOtherFocus(
            composeTestRule, "T50 — Done 뒤에도 모달 창이 열려 있는 한 문서 세션은 비활성이어야 한다"
        )

        composeTestRule.onNodeWithContentDescription("사용자 지정 색 닫기").performClick()
        composeTestRule.waitForIdle()

        assertWithMessage("⑦ T50 — 카드를 닫으면 선택이 collapse 돼야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
        composeTestRule.onNodeWithTag(SelectionLayerTestTags.SELECTION_CANVAS).assertDoesNotExist()
        PageNavigationGuardHarness.assertSessionInactive(
            composeTestRule,
            "T50 — 닫힌 뒤 문서 필드가 focus 만 되찾고 세션은 비활성인 채여야 한다(재상승 없음)"
        )
    }

    /**
     * T50-u — T50 의 range 적용을 카드 닫기(X)로 먼저 닫고(선택이 collapse 된다),
     * Undo(AppBar·Ctrl+Z 대리 — [editorViewModel.undo] 직접 호출)로 색을 복원한다. Undo 는
     * 이미 collapsed 인 선택에 영향을 주지 않는다. 카드를 다시 열어(재열기) collapsed selection
     * 위에서 이어 치는 유효값은 pendingFormat(β) 로 간다. HEX 필드 텍스트가 재열기 시 커서 run
     * 색(구색)으로 재동기되는 사실(`HsvColorField` 의 외부 색 변경 재동기)과는 무관하다 — 이
     * leg 는 clearance 로 입력을 시작하므로 그 재동기 값을 단언하지 않는다.
     */
    @Test
    fun `range 적용 뒤 닫아 collapse하고 Undo로 색을 복원한 뒤 재열기하면 다음 값은 pending으로 간다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        val initialColor = (editorViewModel.document.value.pages.first() as PermanentPage)
            .flow.paragraphs.first().runs.first().format.color
        assertWithMessage("사전조건 — 하네스 기본 텍스트 색이 입력 리터럴(0x1976D2)과 같으면 " +
            "값 멱등 게이트가 이 leg 를 공허하게 만든다")
            .that(initialColor).isNotEqualTo(0xFF1976D2.toInt())

        establishSelectionThenClaimHexField(editorViewModel)

        composeTestRule.onNodeWithTag("palettePicker-hex").performTextClearance()
        for (ch in "1976D2") {
            composeTestRule.onNodeWithTag("palettePicker-hex").performTextInput(ch.toString())
            composeTestRule.waitForIdle()
        }
        assertWithMessage("중간 확인(T50-u) — range 적용은 Undo 대상이어야 한다")
            .that(editorViewModel.canUndo.value).isTrue()
        assertWithMessage("중간 확인(T50-u) — 적용 뒤에도 선택은 range 로 유지돼야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()

        composeTestRule.onNodeWithContentDescription("사용자 지정 색 닫기").performClick()
        composeTestRule.waitForIdle()
        assertWithMessage("T50-u — 카드를 닫으면 선택이 collapse 돼야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()

        editorViewModel.undo()

        val paragraphAfterUndo = (editorViewModel.document.value.pages.first() as PermanentPage)
            .flow.paragraphs.first()
        assertWithMessage("T50-u — Undo 뒤 첫 run 색이 사전조건 색으로 복원돼야 한다")
            .that(paragraphAfterUndo.runs.first().format.color).isEqualTo(initialColor)
        assertWithMessage("T50-u — Undo 뒤 canUndo 는 false 여야 한다")
            .that(editorViewModel.canUndo.value).isFalse()
        assertWithMessage("T50-u — Undo 뒤 pendingFormat 은 null 이어야 한다")
            .that(editorViewModel.pendingFormat.value).isNull()

        composeTestRule.onNodeWithTag("paletteTrigger-textColor").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("palettePicker-custom").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("palettePicker-hex").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("palettePicker-hex").performTextClearance()
        for (ch in "FF0000") {
            composeTestRule.onNodeWithTag("palettePicker-hex").performTextInput(ch.toString())
            composeTestRule.waitForIdle()
        }

        assertWithMessage("T50-u — collapsed selection 위 다음 유효값은 pendingFormat 으로 간다(β)")
            .that(editorViewModel.pendingFormat.value?.color).isEqualTo(0xFFFF0000.toInt())
        assertWithMessage("T50-u — collapsed selection 위 pendingFormat 반영은 NoOp 이라 Undo 를 남기지 않는다")
            .that(editorViewModel.canUndo.value).isFalse()
    }

    /**
     * G89 — 모달 창이 열린 동안의 소프트 키보드 하강 시작 에지는 range 선택을 접지 않는다
     * (claim 이 걸린 동안의 하강은 세션을 끝내되 선택을 보존하는 트리거로 간다). IME
     * 인셋은 [PageNavigationGuardHarness.imeInsets] 로 `viewCapture` 가 얻은 실 [android.view.View]
     * 위에 주입한다([ImeSessionKeyboardDismissGuardTest] 동형).
     */
    @Test
    fun `모달 창이 열린 동안의 소프트 키보드 하강은 range 선택을 접지 않는다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        lateinit var capturedView: android.view.View
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule) { view -> capturedView = view }
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        extendSelectionByWord(editorViewModel)
        composeTestRule.waitForIdle()

        composeTestRule.runOnUiThread {
            androidx.core.view.ViewCompat.dispatchApplyWindowInsets(
                capturedView,
                PageNavigationGuardHarness.imeInsets(bottomPx = 300),
            )
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("paletteTrigger-textColor").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.runOnUiThread {
            androidx.core.view.ViewCompat.dispatchApplyWindowInsets(
                capturedView,
                PageNavigationGuardHarness.imeInsets(bottomPx = 0, plantImeAtZero = true),
            )
        }
        composeTestRule.waitForIdle()

        assertWithMessage("모달 창이 열린 동안의 하강은 range 선택을 접지 않아야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()
        composeTestRule.onNodeWithTag(SelectionLayerTestTags.SELECTION_CANVAS).assertExists()
    }

    /**
     * G90 — 그리드에서 "사용자 지정…" 으로 카드를 바꿔도(한 창 안 카드 교체 — 창 추가·제거 없음) 세션 비활성과
     * range 가 그대로 유지된다.
     */
    @Test
    fun `그리드에서 사용자 지정으로 카드를 바꿔도 세션 비활성과 range가 유지된다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        extendSelectionByWord(editorViewModel)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("paletteTrigger-textColor").performClick()
        composeTestRule.waitForIdle()
        PageNavigationGuardHarness.assertDocumentSessionInactiveIgnoringOtherFocus(
            composeTestRule, "그리드가 열린 동안에도 문서 세션은 비활성이어야 한다"
        )
        assertWithMessage("그리드가 열린 동안에도 선택은 range 로 유지돼야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()

        composeTestRule.onNodeWithTag("palettePicker-custom").performClick()
        composeTestRule.waitForIdle()

        PageNavigationGuardHarness.assertDocumentSessionInactiveIgnoringOtherFocus(
            composeTestRule, "카드 교체 뒤에도 문서 세션은 비활성이어야 한다(한 창 · 카드 교체)"
        )
        assertWithMessage("카드 교체 뒤에도 선택은 range 로 유지돼야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()
    }

    private companion object {
        /** `paletteColor-` 접두 그리드 스와치 노드 전건 매처 — [ColorPaletteSelectorTest] 동형. */
        private val SwatchNodesMatcher =
            SemanticsMatcher("testTag starts with paletteColor-") {
                it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("paletteColor-") == true
            }
    }
}
