package com.starpiece.docunote

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * 이 이슈가 신설한 소스 파일 전량에서 Planning/Investigation 결정·방침 ID(letter 축 + 숫자 —
 * "RC2", "C-242-3", "M26" 등)와 작업 기록 경로 인용이 남아 있지 않은지를 구조적 정규식으로
 * 검사한다.
 *
 * # 오라클 성격 — denylist 가 아니라 구조적 정규식 family
 *
 * 특정 ID 문자열을 나열해 막는 denylist 는 새 ID 가 추가될 때마다 누수된다. 대신 ID *형태*
 * (letter 축 D/P/AC/R/RC/M + 숫자, `C-숫자-숫자`, `UDQ-숫자`, `Planning-숫자`,
 * `Investigation-숫자`, "worklog"(대소문자 무관), "/Worklogs/", 그리고 guard-first 의 commit
 * 순서 서술 "commit①" · "commit②"(원문자 앞 공백 유무 무관 — 실재하는 commit 객체가 아니라
 * 작업 과정 서술이다) 를 구조적으로 매칭해 앞으로
 * 신설될 ID 도 자동으로 걸린다. family 정의는 [ID_RESIDUE_FAMILY] 상수 1곳이 SSoT다 — 코드
 * 저장소 루트의 층 1 diff-scope 스크립트(`tools/decision_id_sweep.py`)가 이 상수를 이 파일의
 * 소스에서 그대로 추출해 컴파일해 쓰며, family 사본은 어디에도 존재하지 않는다.
 *
 * # 두 층의 분업
 *
 * 이 게이트(층 2)는 이 이슈가 **신설**한 파일 전체를 상시 검사해 새 파일의 ID 잔여 회귀를
 * 막는다. **수정 파일**의 추가 라인은 이 게이트의 검사 범위 밖이다(수정 파일에 대해서는
 * no-op) — 그 검사는 층 1 스크립트가 diff 범위로 맡는다.
 *
 * # 검사 범위 — 신설 파일 전체(diff-scope 가 아니다)
 *
 * 이 목록의 파일들은 이 이슈가 **신설**한 파일이라 legacy 잔여가 있을 수 없다 — 그래서
 * diff 의 추가 라인만이 아니라 파일 **전체** 내용에 정규식을 돌려도 과잉 검출이 없다(선례
 * `TextClipboardWiringSourceGateTest` 의 `File(path).readText()` 패턴). 목록은 등재 이슈마다
 * `git diff --name-status --diff-filter=A <이슈 기점>..HEAD -- app/src` 재실행 결과를 누적해
 * 옮긴 것이며, 새 파일이 신설될 때마다 이 목록도 함께 갱신해야 한다 — 이 게이트 자신의 경로도
 * 예외 없이 등재한다(자기 검사 회피 금지).
 *
 * # 리터럴 제거 — 토큰형 리터럴만, 그리고 그 한계
 *
 * 리터럴 내용에 공백 문자도 한글 음절도 없는 **토큰형** 리터럴(예: `"RC2"`, `"C-242-3"`,
 * `"M26"`)은 검사 전에 제거한다 — 테스트 fixture 의 문단 라벨·식별자 값이 ID 형태와 우연히
 * 같아도 판별력 없는 오탐이 되지 않게 한다. 반면 공백이나 한글 음절을 포함한 **산문** 리터럴
 * (주석·assert 메시지에 조립되는 문장 등)은 제거하지 않고 그대로 스캔한다 — 산문 안에 ID 를
 * 따옴표로 감싸 넣는 우회를 막기 위해서다. 리터럴 안의 이스케이프(역슬래시 뒤 따옴표)는
 * 리터럴의 일부로 소비한다 — 이스케이프를 모르는 짝맞춤은 그 지점부터 파일 나머지의
 * 리터럴/비리터럴 판정을 뒤집는다(이 게이트 자신의 정규식 정의가 바로 그 형태다).
 *
 * 산문 안에 결정·방침 ID 를 적어야 할 상황이면 따옴표로 가리는 대신 ID 자체를 Spec 절·ADR
 * 지목으로 치환해야 한다.
 */
class DecisionIdResidueSourceGateTest {

    @Test
    fun newlyCreatedFilesCarryNoDecisionIdResidue() {
        for (path in NEWLY_CREATED_FILES) {
            val file = File(path)
            assertWithMessage("신설 파일이 존재하지 않는다 — 목록이 낡았을 수 있다: $path")
                .that(file.exists())
                .isTrue()
            val withoutStringLiterals = file.readText().stripTokenLikeLiterals()
            val matches = ID_RESIDUE_REGEX.findAll(withoutStringLiterals)
                .map { it.value }
                .toList()
            assertWithMessage(
                "$path 에 Planning/Investigation 결정·방침 ID 또는 작업 기록 경로 인용이 남아 있다" +
                    "(Spec 절·ADR 지목으로 치환해야 한다) — 매치: $matches"
            ).that(matches).isEmpty()
        }
    }

    /**
     * 리터럴 제거가 이스케이프된 따옴표를 리터럴 내부로 소비하는지 — 여기서 짝맞춤이 뒤집히면
     * 그 뒤 파일 전체의 판정이 반전되어 리터럴 텍스트가 산문으로 스캔된다.
     */
    @Test
    fun stringLiteralStrippingConsumesEscapedQuotesInsideLiterals() {
        val source = "a\"x\\\"y\"b \"x5\" c"
        assertWithMessage("이스케이프된 따옴표가 리터럴을 조기 종료시켰다")
            .that(source.replace(STRING_LITERAL_REGEX, ""))
            .isEqualTo("ab  c")
    }

    /**
     * family·토큰형 리터럴 제거 규칙의 검출력 자증. 산문 조각은 이 파일 자신이
     * [newlyCreatedFilesCarryNoDecisionIdResidue] 의 스캔 대상이므로(자기 검사 회피 금지) 소스에
     * 직접 적지 않고 런타임에 이어붙여 조립한다.
     */
    @Test
    fun tokenLikeLiteralStrippingAndFamilyMatchingBehaveAsDesigned() {
        // ⓐ 토큰형 리터럴 하나 — 완전히 제거된다.
        val singleTokenLiteral = "\"" + "P" + "5" + "\""
        assertWithMessage("토큰형 리터럴이 제거되지 않았다: $singleTokenLiteral")
            .that(singleTokenLiteral.stripTokenLikeLiterals())
            .isEmpty()

        // ⓑ 범위·목록 라벨(소스 형 개행 이스케이프 — 실제 개행 문자가 아니다) 도 토큰형으로 제거된다.
        val rangeLabel = "\"" + "P1~P4" + "\""
        val listLabel = "\"" + "P5" + "\\n" + "P6" + "\""
        assertWithMessage("범위 라벨이 제거되지 않았다: $rangeLabel")
            .that(rangeLabel.stripTokenLikeLiterals())
            .isEmpty()
        assertWithMessage("목록 라벨이 제거되지 않았다: $listLabel")
            .that(listLabel.stripTokenLikeLiterals())
            .isEmpty()

        // ⓒ 한글이 섞인 산문 리터럴은 제거되지 않고 그대로 스캔되어 매치된다.
        val proseLiteral = "\"" + "…한다(" + "P" + "38" + ")" + "\""
        val strippedProse = proseLiteral.stripTokenLikeLiterals()
        assertWithMessage("산문 리터럴이 잘못 제거됐다: $proseLiteral")
            .that(strippedProse)
            .isEqualTo(proseLiteral)
        assertWithMessage("산문 리터럴 안의 ID 가 검출되지 않았다: $strippedProse")
            .that(ID_RESIDUE_REGEX.containsMatchIn(strippedProse))
            .isTrue()

        // ⓓ family 의 letter+숫자 축 전부(RC 포함) · C-숫자-숫자 축 · 작업 기록 단어(대소문자 무관) ·
        //   guard-first commit 순서 서술이 매치된다.
        val positiveTokens = listOf(
            "R" + "C2", "C-" + "242" + "-3", "M" + "26", "work" + "log", "WORK" + "LOG",
            "com" + "mit ①", "com" + "mit②",
        )
        for (token in positiveTokens) {
            assertWithMessage("family 가 양성 토큰을 놓쳤다: $token")
                .that(ID_RESIDUE_REGEX.containsMatchIn(token))
                .isTrue()
        }

        // ⓔ 접두 문맥(하이픈·문자·숫자 직결)이 있으면 오탐하지 않는다 — 좌측 경계.
        val negativeTokens = listOf("I-" + "D5", "I-" + "P3", "EMU" + "12", "T-" + "D2")
        for (token in negativeTokens) {
            assertWithMessage("family 가 접두 문맥을 오탐했다: $token")
                .that(ID_RESIDUE_REGEX.containsMatchIn(token))
                .isFalse()
        }

        // ⓕ 이 게이트 KDoc 이 쓰는 큰따옴표 토큰형 예시는 리터럴로 감싸는 순간 면제된다.
        val kdocExample = "\"" + "RC2" + "\""
        assertWithMessage("KDoc 예시 토큰형 리터럴이 면제되지 않았다: $kdocExample")
            .that(kdocExample.stripTokenLikeLiterals())
            .isEmpty()
    }

    private companion object {
        /**
         * 등재 이슈별 `git diff --name-status --diff-filter=A <이슈 기점>..HEAD -- app/src` 재실행 결과의
         * 누적(신설 파일 전량, 이 게이트 자신 포함) — 기점 b464d1ba 분과 기점 3eb08463 분, 기점
         * c039602d 분, 기점 57286724 분, 기점 dd2849c8 분, 기점 a6ca1873 분, 기점 3f3e983a8 분, 그리고 기점
         * 1c055685f 분.
         */
        private val NEWLY_CREATED_FILES = listOf(
            "src/main/java/com/starpiece/docunote/domain/editor/PageTextSelection.kt",
            "src/main/java/com/starpiece/docunote/domain/editor/SelectionFormat.kt",
            "src/main/java/com/starpiece/docunote/domain/layout/model/CursorAffinity.kt",
            "src/main/java/com/starpiece/docunote/domain/editor/SelectionEdge.kt",
            "src/main/java/com/starpiece/docunote/domain/editor/TextBoundaryResolver.kt",
            "src/main/java/com/starpiece/docunote/domain/editor/TextSelectionUnit.kt",
            "src/main/java/com/starpiece/docunote/presentation/compose/toolbar/CustomColorPickerPopup.kt",
            "src/main/java/com/starpiece/docunote/presentation/compose/util/EditableFocusClaimModifier.kt",
            "src/main/java/com/starpiece/docunote/presentation/compose/util/EditableFocusClaimState.kt",
            "src/main/java/com/starpiece/docunote/presentation/util/ClipboardTextNormalizer.kt",
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/model/SelectionHandleGeometry.kt",
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/SelectionHandleLayer.kt",
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/TextSelectionEdgeScroll.kt",
            "src/main/java/com/starpiece/docunote/presentation/compose/theme/TextSelectionColors.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/model/SelectionHandleGeometryTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/layers/SelectionHandleLayerTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/layers/TextSelectionEdgeScrollTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/theme/TextSelectionColorsTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/layers/SelectionHandleDragAdapterTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/layers/TextMultiTapPolicyTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/layers/TextMultiTapRoutingTest.kt",
            "src/test/java/com/starpiece/docunote/DecisionIdResidueSourceGateTest.kt",
            "src/test/java/com/starpiece/docunote/application/viewmodel/EditorViewModelPendingFormatContinuationTest.kt",
            "src/test/java/com/starpiece/docunote/application/viewmodel/EditorViewModelSelectionPendingFormatTest.kt",
            "src/test/java/com/starpiece/docunote/domain/editor/EditorEngineImplAlignSelectionFocusTest.kt",
            "src/test/java/com/starpiece/docunote/domain/editor/EditorEngineImplDeleteSelectionTest.kt",
            "src/test/java/com/starpiece/docunote/domain/editor/EditorEngineImplParagraphMergeNormalizationTest.kt",
            "src/test/java/com/starpiece/docunote/domain/editor/EditorEngineImplRunBoundaryLandingTest.kt",
            "src/test/java/com/starpiece/docunote/domain/editor/EditorEngineImplSelectPageTextTest.kt",
            "src/test/java/com/starpiece/docunote/domain/editor/EditorEngineImplSelectionReplacementTest.kt",
            "src/test/java/com/starpiece/docunote/domain/editor/EditorEngineImplSelectTextUnitAtTest.kt",
            "src/test/java/com/starpiece/docunote/domain/editor/PageTextSelectionTest.kt",
            "src/test/java/com/starpiece/docunote/domain/editor/TextBoundaryResolverTest.kt",
            "src/test/java/com/starpiece/docunote/domain/editor/SelectionFormatTest.kt",
            "src/test/java/com/starpiece/docunote/domain/editor/integration/EditorEngineImplRealLayoutEngineInsertTextAffinityTest.kt",
            "src/test/java/com/starpiece/docunote/domain/editor/integration/EditorEngineImplRealLayoutEngineSelectionDeleteIntegrationTest.kt",
            "src/test/java/com/starpiece/docunote/domain/layout/LayoutEngineImplGridDivergenceDefenseTest.kt",
            "src/test/java/com/starpiece/docunote/domain/layout/model/ParagraphLineLayoutAffinityTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/DeletePageConfirmDialogTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/DropdownAnchorFocusGuardTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/DropdownAnchorOpenCommitGuardTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/PageMarginBandTapCollapseGuardTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/TextClipboardWiringSourceGateTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/TextSelectionImeBufferWiringSourceGateTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/toolbar/ColorPalettePopupFlagsGuardTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/toolbar/ColorPaletteSurfaceSourceGateTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/util/ClipboardTextNormalizerTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/HwKeyboardReadResidueGateTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/ImeSessionColorSurfaceGuardTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/ImeSessionEntryGuardTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/ImeSessionHwKeyGuardTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/ImeSessionKeyboardDismissGuardTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/ImeSessionResumeWiringSourceGateTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/ImeSessionTriggerGuardTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/ImeSessionWiringSourceGateTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/InactiveSessionKeyDispositionTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/layers/TapOutsidePageRectRealResolverTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/input/InputModeHygieneResidueGateTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/TextSelectionEdgeScrollGuardTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenShapeSelectionMirrorEffectGuardTest.kt",
            "src/test/java/com/starpiece/docunote/BaseTestMainLooperDrainGuardTest.kt",
            "src/test/java/com/starpiece/docunote/RobolectricBaseTestSourceGateTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/rendering/PageOriginPlacementGuardTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/layers/ElementCrossWidthReattributionGuardTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/ContentWidthCenterAxisReclampGuardTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/rendering/ContentWidthReclampDecisionTest.kt",
            "src/main/java/com/starpiece/docunote/domain/preferences/RecentColorPolicy.kt",
            "src/main/java/com/starpiece/docunote/domain/preferences/RecentColorRepository.kt",
            "src/test/java/com/starpiece/docunote/domain/preferences/RecentColorPolicyTest.kt",
            "src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesRecord.kt",
            "src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesSerializer.kt",
            "src/main/java/com/starpiece/docunote/data/preferences/UserPreferencesDataStore.kt",
            "src/main/java/com/starpiece/docunote/data/preferences/DataStoreRecentColorRepository.kt",
            "src/test/java/com/starpiece/docunote/data/preferences/UserPreferencesSerializerTest.kt",
            "src/test/java/com/starpiece/docunote/data/preferences/DataStoreRecentColorRepositoryTest.kt",
            "src/test/java/com/starpiece/docunote/di/RecentColorDataModuleWiringTest.kt",
            "src/main/java/com/starpiece/docunote/application/preferences/RecentColorController.kt",
            "src/test/java/com/starpiece/docunote/application/preferences/RecentColorControllerTest.kt",
            "src/main/java/com/starpiece/docunote/presentation/compose/toolbar/RecentColorRow.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/toolbar/RecentColorSwatchesTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/toolbar/ColorPaletteRecentRowTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/toolbar/CustomColorPickerRecordTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/RecentColorEndToEndGuardTest.kt",
            "src/main/java/com/starpiece/docunote/presentation/compose/toolbar/PaletteModalWindow.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/toolbar/PaletteModalPlacementTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/toolbar/PaletteModalWindowTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/toolbar/PaletteModalTestActions.kt",
            "src/main/java/com/starpiece/docunote/domain/layout/ViewportAnchor.kt",
            "src/test/java/com/starpiece/docunote/presentation/rendering/ViewportAnchorPlacementTest.kt",
            "src/main/java/com/starpiece/docunote/domain/library/repository/ViewportAnchorStore.kt",
            "src/main/java/com/starpiece/docunote/data/library/SidecarViewportAnchorStore.kt",
            "src/test/java/com/starpiece/docunote/data/library/SidecarViewportAnchorStoreTest.kt",
            "src/test/java/com/starpiece/docunote/data/library/LocalLibraryRepositoryViewportAnchorHookTest.kt",
            "src/test/java/com/starpiece/docunote/domain/library/fixtures/InMemoryViewportAnchorStore.kt",
            "src/main/java/com/starpiece/docunote/application/library/ViewportAnchorController.kt",
            "src/test/java/com/starpiece/docunote/application/library/ViewportAnchorControllerTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvasViewportRestoreGuardTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvasViewportAnchorCaptureGuardTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/ViewportAnchorCaptureDecisionTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/ViewportRestoreHostGuardTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/InitialPlacementBaseGuardTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/InitialPlacementBaseDecisionTest.kt",
            "src/test/java/com/starpiece/docunote/domain/document/model/PageElementKindTripwireTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/util/ImeInputCoordinatorRealInputConnectionComposingTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/util/ImeModelObservationFixtures.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorFocusEntryGuardTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorFocusEntryTargetTest.kt",
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorFocusEntry.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/toolbar/MmFieldPasteEchoGuardTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/library/dialogs/RenameDialogPasteEchoGuardTest.kt",
            "src/main/java/com/starpiece/docunote/presentation/compose/components/OutlinedStateTextField.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/components/OutlinedStateTextFieldGeometryTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/toolbar/MmFieldSelectionNoTruncationGuardTest.kt",
            "src/main/java/com/starpiece/docunote/application/library/PageFlowAxisController.kt",
            "src/main/java/com/starpiece/docunote/application/preferences/DefaultPageFlowAxisController.kt",
            "src/main/java/com/starpiece/docunote/data/library/SidecarPageFlowAxisStore.kt",
            "src/main/java/com/starpiece/docunote/data/preferences/DataStoreDefaultPageFlowAxisRepository.kt",
            "src/main/java/com/starpiece/docunote/data/serializer/PageFlowAxisWire.kt",
            "src/main/java/com/starpiece/docunote/domain/layout/PageFlowAxis.kt",
            "src/main/java/com/starpiece/docunote/domain/library/repository/PageFlowAxisStore.kt",
            "src/main/java/com/starpiece/docunote/domain/preferences/DefaultPageFlowAxisRepository.kt",
            "src/test/java/com/starpiece/docunote/application/library/PageFlowAxisControllerTest.kt",
            "src/test/java/com/starpiece/docunote/application/preferences/DefaultPageFlowAxisControllerTest.kt",
            "src/test/java/com/starpiece/docunote/data/library/LocalLibraryRepositoryPageFlowAxisHookTest.kt",
            "src/test/java/com/starpiece/docunote/data/library/SidecarPageFlowAxisStoreTest.kt",
            "src/test/java/com/starpiece/docunote/data/preferences/DataStoreDefaultPageFlowAxisRepositoryTest.kt",
            "src/test/java/com/starpiece/docunote/domain/layout/BringRectIntoViewYParityTest.kt",
            "src/test/java/com/starpiece/docunote/domain/layout/TransformStateAxisClampTest.kt",
            "src/test/java/com/starpiece/docunote/domain/library/fixtures/InMemoryPageFlowAxisStore.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvasPageFlowAxisSwitchGuardTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorAppBarPageFlowMenuTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorPageFlowAxisHostGuardTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/ResolveEntryPageFlowAxisTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/layers/InputLayerPageFlowAxisGuardTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/rendering/PanBoundaryClampGuardTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/rendering/ViewportManagerPageFlowAxisTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/rendering/ViewportWriterAxisGuardTest.kt",
            "src/main/java/com/starpiece/docunote/application/library/LatestValuePersister.kt",
            "src/main/java/com/starpiece/docunote/data/library/ItemSidecarFiles.kt",
            "src/main/java/com/starpiece/docunote/domain/preferences/DefaultPageFlowAxisPolicy.kt",
            "src/test/java/com/starpiece/docunote/application/library/LatestValuePersisterTest.kt",
            "src/test/java/com/starpiece/docunote/data/library/ItemSidecarFilesTest.kt",
            "src/test/java/com/starpiece/docunote/RobolectricSdkPinSourceGateTest.kt",
            "src/test/java/com/starpiece/docunote/testing/KotlinSourceComments.kt",
            "src/main/java/com/starpiece/docunote/presentation/util/SafDocuments.kt",
            "src/main/java/com/starpiece/docunote/presentation/util/ExportResultNotice.kt",
            "src/main/java/com/starpiece/docunote/presentation/saf/DnoteImportDisplayName.kt",
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/library/DnoteGenericMimeType.kt",
            "src/test/java/com/starpiece/docunote/presentation/util/SafDocumentsTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/util/ExportResultNoticeTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/util/ExportWiringSourceGateTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/saf/DnoteImportDisplayNameTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/library/DnoteGenericMimeTypeTest.kt",
            "src/main/java/com/starpiece/docunote/application/library/LibraryUiState.kt",
            "src/main/java/com/starpiece/docunote/application/library/LibraryViewModel.kt",
            "src/main/java/com/starpiece/docunote/application/notice/UserNotice.kt",
            "src/main/java/com/starpiece/docunote/application/notice/UserNotifier.kt",
            "src/main/java/com/starpiece/docunote/application/operation/CompletingOperations.kt",
            "src/main/java/com/starpiece/docunote/domain/document/format/DnoteFileType.kt",
            "src/main/java/com/starpiece/docunote/presentation/compose/navigation/ExternalOpenRequests.kt",
            "src/main/java/com/starpiece/docunote/presentation/compose/navigation/NavigationGuards.kt",
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SystemTextClipboardHost.kt",
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/library/ThumbnailBitmapCache.kt",
            "src/main/java/com/starpiece/docunote/presentation/notice/ToastUserNotifier.kt",
            "src/main/java/com/starpiece/docunote/presentation/saf/SafDocumentResolver.kt",
            "src/main/java/com/starpiece/docunote/presentation/saf/SafDocumentTransfers.kt",
            "src/test/java/com/starpiece/docunote/application/library/LibraryViewModelTest.kt",
            "src/test/java/com/starpiece/docunote/application/operation/CompletingOperationsTest.kt",
            "src/test/java/com/starpiece/docunote/di/LibraryViewModelWiringTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/LayerBoundarySourceGateTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/navigation/NavigationGuardsTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/SystemTextClipboardHostTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/library/LibraryScreenStateTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/library/ThumbnailBitmapCacheTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/notice/ToastUserNotifierTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/saf/SafDocumentTransfersTest.kt",
            "src/test/java/com/starpiece/docunote/testing/compose/LibraryScreenHarness.kt",
        )

        private val STRING_LITERAL_REGEX = Regex("\"(?:[^\"\\\\]|\\\\.)*\"")

        /** 리터럴 내용에 공백 문자도 한글 음절도 없으면 토큰형으로 보고 검사 전에 제거한다. */
        private fun String.stripTokenLikeLiterals(): String =
            STRING_LITERAL_REGEX.replace(this) { m ->
                val inner = m.value.substring(1, m.value.length - 1)
                if (inner.none { it.isWhitespace() || it in '가'..'힣' }) "" else m.value
            }

        /**
         * 결정·방침 ID·작업 기록 인용 family 의 SSoT — `tools/decision_id_sweep.py` 층 1
         * 스크립트가 이 상수를 이 파일의 소스에서 정규식으로 추출해 그대로 컴파일해 쓴다
         * (사본 상수를 별도로 두지 않는다). 우측 경계를 `\b` 대신 부정 lookahead 로 적는 이유는
         * JDK `java.util.regex` 의 `\b` 가 ASCII 단어 경계인 반면 Python 의 `\b` 는 한글을
         * 단어 문자로 보는 Unicode 경계라, 숫자 뒤에 한글이 직결된 형상에서 두 엔진의 판정이
         * 갈리기 때문이다. 좌측 경계는 이미 ASCII 클래스라 두 엔진에서 동일하다.
         */
        private val ID_RESIDUE_FAMILY = """(?<![A-Za-z0-9_\-])(?:D|P|AC|R|RC|M)[0-9]{1,3}(?![A-Za-z0-9_])|(?<![A-Za-z0-9_\-])C-[0-9]{2,3}-[0-9]{1,2}|UDQ-[0-9]+|Planning-[0-9]|Investigation-[0-9]|(?i:worklog)|/Worklogs/|commit\s?[①②]"""

        private val ID_RESIDUE_REGEX = Regex(ID_RESIDUE_FAMILY)
    }
}
