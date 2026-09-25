package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.domain.editor.TextFormatPatch
import com.starpiece.docunote.domain.preferences.RecentColorRepository
import com.starpiece.docunote.presentation.compose.screens.components.TextContextMenuTestTags
import com.starpiece.docunote.presentation.compose.screens.layers.CursorLayerTestTags
import com.starpiece.docunote.presentation.compose.screens.layers.SelectionLayerTestTags
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 색상 팔레트 인라인 HEX 필드와 IME 세션의 결합을 HOME 표면 실호스팅으로 봉인한다
 * (editor Spec §18.9 — 커스텀 피커 인라인 이관의 claim 4홉 배선).
 *
 * HEX 필드로의 focus 획득이 [com.starpiece.docunote.presentation.compose.screens.ImeFocusReclaimEffect]
 * 의 즉시 재획득을 억제하고(claim 채널 결선) 그 순간 문서 세션이 비활성화됨(T32)을, 반대로
 * 스와치 탭(claim 무관 경로)은 선택·세션·caret 을 그대로 둠(T33, 서식 표면 유지 회귀 대조)을
 * 함께 봉인해 두 경로의 대비를 한 클래스에 담는다.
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
     * T50 계열(T50 · T50-u · T51 · T54) 공용 프렐류드 — 선택("page1")을 세우고 팔레트 →
     * 사용자 지정 → HEX 클릭으로 claim 을 건다. HEX claim 진입 뒤에도 선택이 range 로 유지됨
     * 을 여기서 확정해, 각 시나리오가 그 전제 위에서 자신의 조작만 잇는다.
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

        assertWithMessage("① RED 축 — HEX claim 진입 뒤 선택이 range 로 유지돼야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()
        composeTestRule.onNodeWithTag(SelectionLayerTestTags.SELECTION_CANVAS).assertExists()
        PageNavigationGuardHarness.assertDocumentSessionInactiveIgnoringOtherFocus(
            composeTestRule, "HEX claim 중에도 문서 세션은 비활성이어야 한다"
        )
        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertDoesNotExist()
        composeTestRule.onNodeWithTag("palettePicker-hex").assertIsFocused()
    }

    /**
     * T32 — HOME "사용자 지정…" → HEX 클릭은 claim 채널로 IME 기본 focus 재획득을 억제해
     * HEX 가 focus 를 유지하고, 그 순간(claims 0→1) 문서 세션은 이미 비활성이다(caret 소거 ∧
     * 문서 캐리어 필드 `SetText` 부재). 이어 유효 HEX 입력 뒤 완료(Done)하면 HEX 가 focus 를
     * 잃고(claims 1→0) 문서 필드가 reclaim 으로 focus 만 되찾되, `readOnly` 라 `SetText`
     * 액션이 없어 세션은 비활성인 채다(재상승 없음).
     */
    @Test
    fun `HEX 필드 claim 획득은 세션을 비활성화하고 완료 뒤 focus만 문서 필드로 복귀한다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        PageNavigationGuardHarness.hostEditor(composeTestRule)
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        PageNavigationGuardHarness.assertSessionActive(
            composeTestRule, "사전조건(T32) — 프렐류드 뒤 세션이 활성이어야 한다"
        )

        composeTestRule.onNodeWithTag("paletteTrigger-textColor").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("palettePicker-custom").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("palettePicker-hex").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("palettePicker-hex").assertIsFocused()
        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertDoesNotExist()
        PageNavigationGuardHarness.assertDocumentSessionInactiveIgnoringOtherFocus(
            composeTestRule,
            "T32 — HEX 필드 claim 획득 순간(claims 0→1) 문서 세션이 비활성화되지 않았다"
        )
        // focus 배타 — HEX 가 focus 를 쥔 순간에도 focus 소유자는 정확히 1개여야 한다. 이 leg 는
        // 선택을 세우지 않는 프렐류드라 텍스트 컨텍스트 메뉴가 뜨지 않으므로, 원시 isFocused()
        // 전역 계수가 오탐하지 않는다(T33 이 이 계수를 쓸 수 없는 사유와 대비된다).
        composeTestRule.onAllNodes(isFocused()).assertCountEquals(1)

        composeTestRule.onNodeWithTag("palettePicker-hex").performTextInput("FF0000")
        composeTestRule.onNodeWithTag("palettePicker-hex").performImeAction()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("palettePicker-hex").assertIsNotFocused()
        PageNavigationGuardHarness.assertSessionInactive(
            composeTestRule,
            "T32 — Done 뒤 문서 필드가 focus 만 되찾고(reclaim) 세션은 비활성인 채여야 한다" +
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
     *
     * Robolectric 은 팔레트 창의 실 IME 효과(창 flags)를 재현하지 않으므로 이 leg 는 창
     * 속성의 증명이 아니라 claim 무관 경로의 회귀 대조군이다 — 판정면은 실기기다.
     */
    @Test
    fun `팝업 스와치 탭은 세션과 선택을 그대로 둔다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        extendSelectionByWord(editorViewModel)
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건(T33) — 비-collapsed selection 이 성립해야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()

        composeTestRule.onNodeWithTag("paletteTrigger-textColor").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodes(SwatchNodesMatcher).onFirst().performClick()
        composeTestRule.waitForIdle()

        PageNavigationGuardHarness.assertSessionActive(
            composeTestRule, "T33 — 팝업 스와치 탭 뒤에도 세션은 활성이어야 한다(회귀 대조군)"
        )
        assertWithMessage("T33 — 팝업 스와치 탭 뒤에도 selection 은 비-collapsed 여야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()
    }

    /**
     * 최근 사용 색 행 스와치 탭은 팝업 그리드 탭과 같은 claim 무관 경로다(T33 과 동형) —
     * [ColorPalettePopup] 의 `onRecentSwatchSelected` 는 셀렉터의 팔레트 재선택 깔때기(열린
     * 커스텀 피커 절이 있으면 그 절에 재선택을 알리고 — 많아야 상태 쓰기 1회 — `onColorSelected`
     * 로 커밋)와 최근 사용 색 기록 콜백만 거치고 focus 를 요구하지 않으므로, 세션·선택·caret 이
     * 전부 유지된 채로 그 색이 선택 범위에 적용된다.
     * 호스팅 이전에 [RecentColorRepository] 에 직접 선기록해 최근 행을 채운다 — 절 닫힘 기록
     * 경로 자체(다른 표면 전파·명령 비경유)는 [RecentColorEndToEndGuardTest] 가 별도로 봉인한다.
     */
    @Test
    fun `최근 사용 색 행 탭은 세션과 선택을 유지한 채 선택 범위에 그 색을 적용한다`() {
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

        PageNavigationGuardHarness.assertSessionActive(
            composeTestRule, "최근 사용 색 행 탭 뒤에도 세션은 활성이어야 한다"
        )
        assertWithMessage("최근 사용 색 행 탭 뒤에도 selection 은 비-collapsed 여야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()
        val paragraphAfterApply = (editorViewModel.document.value.pages.first() as PermanentPage)
            .flow.paragraphs.first()
        assertWithMessage("선택 범위 전체가 그 색으로 칠해져야 한다")
            .that(paragraphAfterApply.runs.all { it.format.color == 0xFF2A9D8F.toInt() }).isTrue()
    }

    /**
     * 인라인 커스텀 피커의 HSV 면(Hue 슬라이더·SV 면)은 focus 를 요구하지 않는 `pointerInput`
     * 전용 표면이라 편집형 claim 채널을 타지 않는다 — 조작 중 문서 세션·선택·caret 이 그대로
     * 유지된다(editor Spec §18.9). 커스텀 피커가 팝업(별도 창)에서 편집 화면과 **같은 창**
     * 안 인라인 절로 옮겨온 뒤로는 HSV 컨트롤의 focusable 이 문서 focus 소유자와 같은 창에서
     * 경쟁할 수 있으므로, "claim 을 안 탄다" 는 논거만으로는 닫히지 않는다 — 이 leg 가 인라인
     * 위상에서 직접 잰다.
     *
     * Robolectric 은 실 IME 창 거동을 재현하지 않으므로 키보드 표출 자체는 이 leg 의 판정면이
     * 아니다(실기기 소관). 여기서 잡는 회귀는 HSV 조작이 focus 를 빼앗아 claim·세션 축을
     * 건드리는 형상이다.
     */
    @Test
    fun `인라인 HSV 조작은 세션과 선택을 그대로 둔다`() {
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

        PageNavigationGuardHarness.assertSessionActive(
            composeTestRule, "HSV — Hue·SV 조작 뒤에도 문서 세션은 활성이어야 한다"
        )
        // 선택이 서 있는 동안 caret 은 의도적으로 그려지지 않는다(`SelectionLayer` 가 대신
        // 하이라이트를 그린다) — 유지 축의 시각 증거는 선택 레이어 존속으로 잰다.
        composeTestRule.onNodeWithTag(SelectionLayerTestTags.SELECTION_CANVAS).assertExists()
        assertWithMessage("HSV — Hue·SV 조작 뒤에도 selection 은 비-collapsed 여야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()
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
     * **Done 없이** 문서를 tap(재개)하면 `MoveCursor` 가 `resumesEditing = true` 를 실어
     * pendingFormat 을 보존한다(참고: editor Spec §4.3.3.3). 재개 tap 뒤 첫 [EditorCommand.InsertText]
     * 가 그 색으로 착지하고, Undo 로 되돌릴 수 있다.
     */
    @Test
    fun `HEX 문자 단위 입력 뒤 Done 없이 재개 tap하면 pendingFormat이 보존되고 첫 입력에 적용된다`() {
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

        // Done 없이 문서 재개 tap.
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
     * 즉시 바뀌며(Undo 1) 선택은 range 로 유지된다. Done 뒤에는 claim 이 해제되며 접힌다.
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
        assertWithMessage("⑥ T50 — Done 뒤 선택이 collapse 돼야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
        composeTestRule.onNodeWithTag(SelectionLayerTestTags.SELECTION_CANVAS).assertDoesNotExist()
        PageNavigationGuardHarness.assertSessionInactive(
            composeTestRule,
            "T50 — Done 뒤 문서 필드가 focus 만 되찾고 세션은 비활성인 채여야 한다(재상승 없음)"
        )
    }

    /**
     * T50-u — T50 의 range 적용을 Undo 하면 색이 복원되고, 엔진 규약대로 선택은 collapse 된다.
     * collapsed selection 위에서 이어 치는 유효값은 collapsed 라 pendingFormat(β) 로 간다. HEX
     * 필드 텍스트가 Undo 뒤 커서 run 색(구색)으로 재동기되는 사실(`HsvColorField` 의 외부 색
     * 변경 재동기)과는 무관하다 — 이 leg 는 clearance 로 입력을 시작하므로 그 재동기 값을
     * 단언하지 않는다.
     */
    @Test
    fun `range 적용 Undo 뒤 색이 복원되고 선택은 collapse 되며 다음 값은 pending으로 간다`() {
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

        editorViewModel.undo()

        val paragraphAfterUndo = (editorViewModel.document.value.pages.first() as PermanentPage)
            .flow.paragraphs.first()
        assertWithMessage("T50-u — Undo 뒤 첫 run 색이 사전조건 색으로 복원돼야 한다")
            .that(paragraphAfterUndo.runs.first().format.color).isEqualTo(initialColor)
        assertWithMessage("T50-u — Undo 뒤 canUndo 는 false 여야 한다")
            .that(editorViewModel.canUndo.value).isFalse()
        assertWithMessage("T50-u — Undo 는 엔진 규약대로 선택을 collapse 한다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
        assertWithMessage("T50-u — Undo 뒤 pendingFormat 은 null 이어야 한다")
            .that(editorViewModel.pendingFormat.value).isNull()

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
     * T51 — 세션 활성 전이 지연 focus effect 와 claim 선택 보존의 순서 회귀 leg. HEX claim 중(선택 A 보존)
     * 다른 단어를 long-press 하면 `SelectWordAt` 이 그 결과 selection 으로 세션을 Active 로
     * 전이시킨다 — 접힘 해제 관측 분기는 Active 게이트로 침묵해 새 선택(B)을 지킨다.
     * `WordAbsentCaretPlaced` 갈래는 판별력이 없어 outcome 만 로그·분기 기록한다(Robolectric
     * 텍스트 measurement 퇴화 — [ImeSessionTriggerGuardTest] T16a KDoc 참조).
     */
    @Test
    fun `HEX claim 중 다른 단어 long-press는 세션 활성 전이 순서에서 그 선택을 지킨다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        establishSelectionThenClaimHexField(editorViewModel)

        // [ImeSessionTriggerGuardTest] T16a 와 동일 좌표(contentAnchorRootX/Y + 10f). 이 배치에서는
        //   T16a 좌표도, [CaretFollowScrollGuardTest] 의 폭 비율 0.5 좌표(viewportRect.left 기준)도
        //   WordSelected 에 닿지 않는다(후자는 page hit 자체가 성립하지 않아 outcome 이 갱신되지
        //   않는다) — 그래서 2갈래 형이며, 해제 분기의 Active 게이트 판별은 소스 게이트
        //   [ImeSessionWiringSourceGateTest] 가 담당한다. 실행된 갈래는 표준 출력에 남긴다.
        val touchX = PageNavigationGuardHarness.contentAnchorRootX(composeTestRule) + 10f
        val touchY = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule) + 10f
        // 선택 A 가 보존된 상태라 텍스트 context 메뉴 Popup 이, 그리고 HEX 필드 tap-focus 직후라 그
        //   필드의 cursor handle Popup 이 root 를 더 띄운다 — onRoot() 가 모호하므로 면적 최대
        //   root 로 특정한다([PageNavigationGuardHarness.mainContentRootNode]).
        assertWithMessage("전제 — Popup root 가 있어 isRoot() 노드는 2개 이상이다")
            .that(composeTestRule.onAllNodes(isRoot()).fetchSemanticsNodes().size).isAtLeast(2)
        composeTestRule.mainContentRootNode().performTouchInput { down(Offset(touchX, touchY)) }
        composeTestRule.mainClock.advanceTimeBy(longPressTimeoutMillis + 200L)
        composeTestRule.waitForIdle()

        val lastOutcome = editorViewModel.lastOutcome.value
        assertWithMessage(
            "T51 — long-press 가 page hit 성공으로 SelectWordAt 을 엔진까지 통과시켜야 한다" +
                "(실측 outcome=$lastOutcome)"
        ).that(lastOutcome).isAnyOf(ExecutionOutcome.WordSelected, ExecutionOutcome.WordAbsentCaretPlaced)
        PageNavigationGuardHarness.assertSessionActive(
            composeTestRule, "T51 — long-press 뒤 세션이 Active 로 전이해야 한다(outcome=$lastOutcome)"
        )
        composeTestRule.onNodeWithTag("palettePicker-hex").assertIsNotFocused()
        composeTestRule.onAllNodes(isFocused() and SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText))
            .assertCountEquals(1)
        when (lastOutcome) {
            ExecutionOutcome.WordSelected -> {
                println("T51 branch=WordSelected outcome=$lastOutcome")
                assertWithMessage(
                    "T51 — WordSelected 갈래는 해제 분기가 Active 게이트로 침묵해 선택 B 를 지켜야 한다"
                ).that(editorViewModel.selection.value.isCollapsed).isFalse()
            }
            ExecutionOutcome.WordAbsentCaretPlaced -> {
                println("T51 branch=WordAbsentCaretPlaced outcome=$lastOutcome")
                composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertExists()
            }
            else -> error("unreachable — 위 isAnyOf 단언이 먼저 실패한다")
        }

        composeTestRule.mainContentRootNode().performTouchInput { up() }
        composeTestRule.waitForIdle()
    }

    /** [PageNavigationGuardHarness.mainContentRootNode] 위임 — Popup 표출 중 `onRoot()` 모호성 회피. */
    private fun ComposeTestRule.mainContentRootNode() =
        PageNavigationGuardHarness.mainContentRootNode(this)

    /**
     * T54 — 혼합 상태(claim 중 range 선택 + 텍스트 컨텍스트 메뉴) 에서 메뉴 "복사" 항목을
     * 눌러도 non-focusable 팝업이라 HEX focus 를 빼앗지 않는다. 복사는 선택("page1")을
     * 그대로 host 로 넘기고, `collapseSelectionIfActive()` 허브가 선택·메뉴를 접는다.
     */
    @Test
    fun `혼합 상태 메뉴 복사는 선택을 접고 HEX focus를 유지한다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val host = RecordingTextClipboardHost().apply { canPasteResult = false }
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        establishSelectionThenClaimHexField(editorViewModel)
        assertWithMessage("사전조건(T54) — HEX claim 중에도 선택 텍스트가 \"page1\" 이어야 한다")
            .that(editorViewModel.selectedText()).isEqualTo("page1")

        composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).performClick()
        composeTestRule.waitForIdle()

        assertThat(host.copyCalls).isEqualTo(1)
        assertWithMessage("T54 — host 가 그 EditorViewModel 인스턴스를 받아야 한다")
            .that(host.lastViewModel).isSameInstanceAs(editorViewModel)
        assertWithMessage("T54 — 복사 뒤 선택이 collapse 돼야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
        PageNavigationGuardHarness.assertDocumentSessionInactiveIgnoringOtherFocus(
            composeTestRule, "T54 — 복사 뒤에도 문서 세션은 비활성이어야 한다(HEX focus 유지)"
        )
        composeTestRule.onNodeWithTag("palettePicker-hex").assertIsFocused()
    }

    private companion object {
        /** `paletteColor-` 접두 그리드 스와치 노드 전건 매처 — [ColorPaletteSelectorTest] 동형. */
        private val SwatchNodesMatcher =
            SemanticsMatcher("testTag starts with paletteColor-") {
                it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("paletteColor-") == true
            }

        /** 실 long-press 가상시간 경과분 — [ImeSessionTriggerGuardTest] 와 동형 산식. */
        private val longPressTimeoutMillis: Long =
            android.view.ViewConfiguration.getLongPressTimeout().toLong()
    }
}
