package com.starpiece.typen.sourcegate

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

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
 * diff 의 추가 라인만이 아니라 파일 **전체** 내용에 정규식을 돌려도 과잉 검출이 없다. 목록은 등재 이슈마다
 * `git diff --name-status --diff-filter=A <이슈 기점>..HEAD -- "*.kt"` 재실행 결과를 누적해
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
            val file = RepositorySources.repository.file(path)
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
         * 등재 이슈별 `git diff --name-status --diff-filter=A <이슈 기점>..HEAD -- "*.kt"` 재실행 결과의
         * 누적(신설 파일 전량, 이 게이트 자신 포함) — 기점 b464d1ba 분과 기점 3eb08463 분, 기점
         * c039602d 분, 기점 57286724 분, 기점 dd2849c8 분, 기점 a6ca1873 분, 기점 3f3e983a8 분, 기점
         * 1c055685f 분, 그리고 기점 ca26d573a 분.
         */
        private val NEWLY_CREATED_FILES = listOf(
            "app/src/main/java/com/starpiece/typen/domain/editor/PageTextSelection.kt",
            "app/src/main/java/com/starpiece/typen/domain/editor/SelectionFormat.kt",
            "core/layout/src/main/kotlin/com/starpiece/typen/core/layout/model/CursorAffinity.kt",
            "app/src/main/java/com/starpiece/typen/domain/editor/SelectionEdge.kt",
            "app/src/main/java/com/starpiece/typen/domain/editor/TextBoundaryResolver.kt",
            "app/src/main/java/com/starpiece/typen/domain/editor/TextSelectionUnit.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/toolbar/CustomColorPickerPopup.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/util/EditableFocusClaimModifier.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/util/EditableFocusClaimState.kt",
            "app/src/main/java/com/starpiece/typen/presentation/util/ClipboardTextNormalizer.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/screens/model/SelectionHandleGeometry.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/screens/layers/SelectionHandleLayer.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/TextSelectionEdgeScroll.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/theme/TextSelectionColors.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/model/SelectionHandleGeometryTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/layers/SelectionHandleLayerTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/layers/TextSelectionEdgeScrollTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/theme/TextSelectionColorsTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/layers/SelectionHandleDragAdapterTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/layers/TextMultiTapPolicyTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/layers/TextMultiTapRoutingTest.kt",
            "source-gate/src/test/kotlin/com/starpiece/typen/sourcegate/DecisionIdResidueSourceGateTest.kt",
            "app/src/test/java/com/starpiece/typen/application/viewmodel/EditorViewModelPendingFormatContinuationTest.kt",
            "app/src/test/java/com/starpiece/typen/application/viewmodel/EditorViewModelSelectionPendingFormatTest.kt",
            "app/src/test/java/com/starpiece/typen/domain/editor/EditorEngineImplAlignSelectionFocusTest.kt",
            "app/src/test/java/com/starpiece/typen/domain/editor/EditorEngineImplDeleteSelectionTest.kt",
            "app/src/test/java/com/starpiece/typen/domain/editor/EditorEngineImplParagraphMergeNormalizationTest.kt",
            "app/src/test/java/com/starpiece/typen/domain/editor/EditorEngineImplRunBoundaryLandingTest.kt",
            "app/src/test/java/com/starpiece/typen/domain/editor/EditorEngineImplSelectPageTextTest.kt",
            "app/src/test/java/com/starpiece/typen/domain/editor/EditorEngineImplSelectionReplacementTest.kt",
            "app/src/test/java/com/starpiece/typen/domain/editor/EditorEngineImplSelectTextUnitAtTest.kt",
            "app/src/test/java/com/starpiece/typen/domain/editor/PageTextSelectionTest.kt",
            "app/src/test/java/com/starpiece/typen/domain/editor/TextBoundaryResolverTest.kt",
            "app/src/test/java/com/starpiece/typen/domain/editor/SelectionFormatTest.kt",
            "app/src/test/java/com/starpiece/typen/domain/editor/integration/EditorEngineImplRealLayoutEngineInsertTextAffinityTest.kt",
            "app/src/test/java/com/starpiece/typen/domain/editor/integration/EditorEngineImplRealLayoutEngineSelectionDeleteIntegrationTest.kt",
            "core/layout/src/test/kotlin/com/starpiece/typen/core/layout/LayoutEngineImplGridDivergenceDefenseTest.kt",
            "core/layout/src/test/kotlin/com/starpiece/typen/core/layout/model/ParagraphLineLayoutAffinityTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/editor/DeletePageConfirmDialogTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/editor/DropdownAnchorFocusGuardTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/editor/DropdownAnchorOpenCommitGuardTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/editor/PageMarginBandTapCollapseGuardTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/editor/TextClipboardWiringSourceGateTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/editor/TextSelectionImeBufferWiringSourceGateTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/toolbar/ColorPalettePopupFlagsGuardTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/toolbar/ColorPaletteSurfaceSourceGateTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/util/ClipboardTextNormalizerTest.kt",
            "source-gate/src/test/kotlin/com/starpiece/typen/sourcegate/HwKeyboardReadResidueGateTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/editor/ImeSessionColorSurfaceGuardTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/editor/ImeSessionEntryGuardTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/editor/ImeSessionHwKeyGuardTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/editor/ImeSessionKeyboardDismissGuardTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/editor/ImeSessionResumeWiringSourceGateTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/editor/ImeSessionTriggerGuardTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/editor/ImeSessionWiringSourceGateTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/editor/InactiveSessionKeyDispositionTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/layers/TapOutsidePageRectRealResolverTest.kt",
            "source-gate/src/test/kotlin/com/starpiece/typen/sourcegate/InputModeHygieneResidueGateTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/editor/TextSelectionEdgeScrollGuardTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/editor/EditorScreenShapeSelectionMirrorEffectGuardTest.kt",
            "core/testing/src/test/kotlin/com/starpiece/typen/core/testing/BaseTestMainLooperDrainGuardTest.kt",
            "source-gate/src/test/kotlin/com/starpiece/typen/sourcegate/RobolectricBaseTestSourceGateTest.kt",
            "core/rendering/src/test/kotlin/com/starpiece/typen/core/rendering/PageOriginPlacementGuardTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/layers/ElementCrossWidthReattributionGuardTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/editor/ContentWidthCenterAxisReclampGuardTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/ContentWidthReclampDecisionTest.kt",
            "app/src/main/java/com/starpiece/typen/domain/preferences/RecentColorPolicy.kt",
            "app/src/main/java/com/starpiece/typen/domain/preferences/RecentColorRepository.kt",
            "app/src/test/java/com/starpiece/typen/domain/preferences/RecentColorPolicyTest.kt",
            "app/src/main/java/com/starpiece/typen/data/preferences/UserPreferencesRecord.kt",
            "app/src/main/java/com/starpiece/typen/data/preferences/UserPreferencesSerializer.kt",
            "app/src/main/java/com/starpiece/typen/data/preferences/UserPreferencesDataStore.kt",
            "app/src/main/java/com/starpiece/typen/data/preferences/DataStoreRecentColorRepository.kt",
            "app/src/test/java/com/starpiece/typen/data/preferences/UserPreferencesSerializerTest.kt",
            "app/src/test/java/com/starpiece/typen/data/preferences/DataStoreRecentColorRepositoryTest.kt",
            "app/src/test/java/com/starpiece/typen/di/RecentColorDataModuleWiringTest.kt",
            "app/src/main/java/com/starpiece/typen/application/preferences/RecentColorController.kt",
            "app/src/test/java/com/starpiece/typen/application/preferences/RecentColorControllerTest.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/toolbar/RecentColorRow.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/toolbar/RecentColorSwatchesTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/toolbar/ColorPaletteRecentRowTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/toolbar/CustomColorPickerRecordTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/editor/RecentColorEndToEndGuardTest.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/toolbar/PaletteModalWindow.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/toolbar/PaletteModalPlacementTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/toolbar/PaletteModalWindowTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/toolbar/PaletteModalTestActions.kt",
            "core/layout/src/main/kotlin/com/starpiece/typen/core/layout/ViewportAnchor.kt",
            "core/rendering/src/test/kotlin/com/starpiece/typen/core/rendering/ViewportAnchorPlacementTest.kt",
            "app/src/main/java/com/starpiece/typen/domain/library/repository/ViewportAnchorStore.kt",
            "app/src/main/java/com/starpiece/typen/data/library/SidecarViewportAnchorStore.kt",
            "app/src/test/java/com/starpiece/typen/data/library/SidecarViewportAnchorStoreTest.kt",
            "app/src/test/java/com/starpiece/typen/data/library/LocalLibraryRepositoryViewportAnchorHookTest.kt",
            "app/src/test/java/com/starpiece/typen/domain/library/fixtures/InMemoryViewportAnchorStore.kt",
            "app/src/main/java/com/starpiece/typen/application/library/ViewportAnchorController.kt",
            "app/src/test/java/com/starpiece/typen/application/library/ViewportAnchorControllerTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/EditorCanvasViewportRestoreGuardTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/EditorCanvasViewportAnchorCaptureGuardTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/ViewportAnchorCaptureDecisionTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/editor/ViewportRestoreHostGuardTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/editor/InitialPlacementBaseGuardTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/InitialPlacementBaseDecisionTest.kt",
            "core/storage/src/test/kotlin/com/starpiece/typen/core/storage/serializer/PageElementKindTripwireTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/util/ImeInputCoordinatorRealInputConnectionComposingTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/util/ImeModelObservationFixtures.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/editor/EditorFocusEntryGuardTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/editor/EditorFocusEntryTargetTest.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorFocusEntry.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/toolbar/MmFieldPasteEchoGuardTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/library/dialogs/RenameDialogPasteEchoGuardTest.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/components/OutlinedStateTextField.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/components/OutlinedStateTextFieldGeometryTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/toolbar/MmFieldSelectionNoTruncationGuardTest.kt",
            "app/src/main/java/com/starpiece/typen/application/library/PageFlowAxisController.kt",
            "app/src/main/java/com/starpiece/typen/application/preferences/DefaultPageFlowAxisController.kt",
            "app/src/main/java/com/starpiece/typen/data/library/SidecarPageFlowAxisStore.kt",
            "app/src/main/java/com/starpiece/typen/data/preferences/DataStoreDefaultPageFlowAxisRepository.kt",
            "core/layout/src/main/kotlin/com/starpiece/typen/core/layout/PageFlowAxisWire.kt",
            "core/layout/src/main/kotlin/com/starpiece/typen/core/layout/PageFlowAxis.kt",
            "app/src/main/java/com/starpiece/typen/domain/library/repository/PageFlowAxisStore.kt",
            "app/src/main/java/com/starpiece/typen/domain/preferences/DefaultPageFlowAxisRepository.kt",
            "app/src/test/java/com/starpiece/typen/application/library/PageFlowAxisControllerTest.kt",
            "app/src/test/java/com/starpiece/typen/application/preferences/DefaultPageFlowAxisControllerTest.kt",
            "app/src/test/java/com/starpiece/typen/data/library/LocalLibraryRepositoryPageFlowAxisHookTest.kt",
            "app/src/test/java/com/starpiece/typen/data/library/SidecarPageFlowAxisStoreTest.kt",
            "app/src/test/java/com/starpiece/typen/data/preferences/DataStoreDefaultPageFlowAxisRepositoryTest.kt",
            "core/layout/src/test/kotlin/com/starpiece/typen/core/layout/BringRectIntoViewYParityTest.kt",
            "core/layout/src/test/kotlin/com/starpiece/typen/core/layout/TransformStateAxisClampTest.kt",
            "app/src/test/java/com/starpiece/typen/domain/library/fixtures/InMemoryPageFlowAxisStore.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/EditorCanvasPageFlowAxisSwitchGuardTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/editor/EditorAppBarPageFlowMenuTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/editor/EditorPageFlowAxisHostGuardTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/editor/ResolveEntryPageFlowAxisTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/layers/InputLayerPageFlowAxisGuardTest.kt",
            "core/rendering/src/test/kotlin/com/starpiece/typen/core/rendering/PanBoundaryClampGuardTest.kt",
            "core/rendering/src/test/kotlin/com/starpiece/typen/core/rendering/ViewportManagerPageFlowAxisTest.kt",
            "core/rendering/src/test/kotlin/com/starpiece/typen/core/rendering/ViewportWriterAxisGuardTest.kt",
            "app/src/main/java/com/starpiece/typen/application/library/LatestValuePersister.kt",
            "app/src/main/java/com/starpiece/typen/data/library/ItemSidecarFiles.kt",
            "app/src/main/java/com/starpiece/typen/domain/preferences/DefaultPageFlowAxisPolicy.kt",
            "app/src/test/java/com/starpiece/typen/application/library/LatestValuePersisterTest.kt",
            "app/src/test/java/com/starpiece/typen/data/library/ItemSidecarFilesTest.kt",
            "source-gate/src/test/kotlin/com/starpiece/typen/sourcegate/RobolectricSdkPinSourceGateTest.kt",
            "source-gate/src/testFixtures/kotlin/com/starpiece/typen/sourcegate/KotlinSourceComments.kt",
            "app/src/main/java/com/starpiece/typen/presentation/util/SafDocuments.kt",
            "app/src/main/java/com/starpiece/typen/presentation/util/ExportResultNotice.kt",
            "app/src/main/java/com/starpiece/typen/presentation/saf/TypenImportDisplayName.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/screens/library/TypenGenericMimeType.kt",
            "app/src/test/java/com/starpiece/typen/presentation/util/SafDocumentsTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/util/ExportResultNoticeTest.kt",
            "source-gate/src/test/kotlin/com/starpiece/typen/sourcegate/ExportWiringSourceGateTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/saf/TypenImportDisplayNameTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/library/TypenGenericMimeTypeTest.kt",
            "app/src/main/java/com/starpiece/typen/application/library/LibraryUiState.kt",
            "app/src/main/java/com/starpiece/typen/application/library/LibraryViewModel.kt",
            "app/src/main/java/com/starpiece/typen/application/notice/UserNotice.kt",
            "app/src/main/java/com/starpiece/typen/application/notice/UserNotifier.kt",
            "app/src/main/java/com/starpiece/typen/application/operation/CompletingOperations.kt",
            "core/document/src/main/kotlin/com/starpiece/typen/core/document/format/TypenFileType.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/navigation/ExternalOpenRequests.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/navigation/NavigationGuards.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/SystemTextClipboardHost.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/screens/library/ThumbnailBitmapCache.kt",
            "app/src/main/java/com/starpiece/typen/presentation/notice/ToastUserNotifier.kt",
            "app/src/main/java/com/starpiece/typen/presentation/saf/SafDocumentResolver.kt",
            "app/src/main/java/com/starpiece/typen/presentation/saf/SafDocumentTransfers.kt",
            "app/src/test/java/com/starpiece/typen/application/library/LibraryViewModelTest.kt",
            "app/src/test/java/com/starpiece/typen/application/operation/CompletingOperationsTest.kt",
            "app/src/test/java/com/starpiece/typen/di/LibraryViewModelWiringTest.kt",
            "source-gate/src/test/kotlin/com/starpiece/typen/sourcegate/LayerBoundarySourceGateTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/navigation/NavigationGuardsTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/editor/SystemTextClipboardHostTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/library/LibraryScreenStateTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/library/ThumbnailBitmapCacheTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/notice/ToastUserNotifierTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/saf/SafDocumentTransfersTest.kt",
            "app/src/test/java/com/starpiece/typen/testing/compose/LibraryScreenHarness.kt",
            "core/document/src/main/kotlin/com/starpiece/typen/core/document/body/StrokeLodConstructor.kt",
            "core/layout/src/main/kotlin/com/starpiece/typen/core/layout/ElementPageTranslation.kt",
            "core/document/src/main/kotlin/com/starpiece/typen/core/document/geometry/Vec2.kt",
            "app/src/test/java/com/starpiece/typen/FakeImageIntake.kt",
            "build-logic/src/main/kotlin/TestOnlyConstructors.kt",
            "core/document/src/test/kotlin/com/starpiece/typen/core/document/ComposeStabilityListTest.kt",
            "source-gate/src/test/kotlin/com/starpiece/typen/sourcegate/DimScrimOwnerSourceGateTest.kt",
            "source-gate/src/test/kotlin/com/starpiece/typen/sourcegate/ModuleDependencyRuleTest.kt",
            "source-gate/src/test/kotlin/com/starpiece/typen/sourcegate/RepositorySources.kt",
            "source-gate/src/test/kotlin/com/starpiece/typen/sourcegate/RepositorySourcesTest.kt",
            "app/src/main/java/com/starpiece/typen/application/viewmodel/TextInteractionSession.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/DrawingLoop.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/EditorInputLayer.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/ElementInputHandler.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/EraserInputHandler.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GestureActionRouter.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GesturePump.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GestureSession.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/InputHitResolver.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/InputLog.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/InputViewportWriter.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/LassoInputHandler.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/PageBandTracker.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/PenInputHandler.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/PlacementInputHandler.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/ScreenPageMapping.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/ShapeInputHandler.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/TapChain.kt",
            "app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/TextInputHandler.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/input/DrawingLoopOrderTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/input/EraserInputHandlerTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/input/GestureActionRouterTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/input/InputPackageBoundaryGateTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/input/InputTestFactories.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/input/LassoInputHandlerTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/input/PageBandTrackerTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/input/PenInputHandlerTest.kt",
            "app/src/test/java/com/starpiece/typen/presentation/compose/screens/input/ScreenPageMappingTest.kt",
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
