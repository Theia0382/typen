package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * 화면 로드 경로의 **결선** 소스 드리프트 게이트 (ADR-0038 규정 1) — `ViewModelModule` scoped factory 의
 * 재-layout 채택 반환과 `EditorScreenHost` 의 install 대상 교체가 실제로 이어져 있는가를 잡는다.
 *
 * # 왜 소스 텍스트 게이트인가
 *
 * `LayoutEngine.layoutDocument` 자체의 계약(PermanentPage id·flow 보존, 자식 chain 재생성)은
 * 단위 오라클(`LayoutEngineImplLayoutTest`)이 봉인하고, `EditorViewModel.adoptRelayout` 이 chain
 * 형상을 통째로 재구성해도 cursor·selection 을 불변으로 유지함(재정착 부작용 0)은
 * `EditorViewModelTest`(XL-1)가 봉인한다. `ViewModelModule` scoped factory·`viewModel` 정의의
 * W1~W3 결선은 `EditorScopeRelayoutAdoptionGuardTest`(XE-1)가 Koin 실그래프를 그대로 태워 값·
 * 형상으로도 봉인하지만, `EditorScreenHost` 의 install 결선(Compose `DisposableEffect` —
 * `installTarget`·`installDocument`·no-op 분기의 `adoptRelayout` 호출)은 Android/Compose
 * 프레임워크 의존이라 JVM 단위 테스트로 직접 기동할 수 없다 — "함수는 옳은데 배선을 빠뜨린"
 * 결함(재-layout 산출을 폐기하고 디스크 원본을 그대로 `EditorDependencies.document`/install
 * 대상으로 넘기는 퇴화)이 다른 모든 스위트를 GREEN 인 채로 통과한다. 그 공백을 소스 텍스트의
 * 구조적 정규식으로 메운다 (선례 `PdfExporterWiringSourceGateTest` — export 축의 동형 게이트,
 * `EditorFocusWiringSourceGateTest` — 같은 파일을 같은 방식으로 스캔한다). `ViewModelModule` 축의
 * 두 케이스는 XE-1 이 값으로 이미 봉인하는 결선을 문면으로 한 번 더 pin 하는 셈이지만, 두 오라클이
 * 서로 독립(문면 vs 값)이라 한쪽의 위양성 축이 다른 쪽을 오염시키지 않는다 — 존치한다.
 *
 * # 오라클 성격
 *
 * "결선이 재-layout 산출 심볼을 실제로 이어받는가" 만 재고 값·동작은 재지 않는다(그건 위
 * 오라클 소관). denylist 가 아니라 구조적 형태 매칭이므로 **약한 증거**다 — 실질 판정은 코드
 * 리뷰(diff 확인)와 실기기 N5 가 담당한다.
 *
 * # legacy wrapper 부재 검사의 자기지시 회피
 *
 * 세 번째 케이스는 두 대상 파일에 삭제 예정 legacy 재계산 wrapper 메서드 호출이 남아있지
 * 않은지를 검사한다. 그 심볼명을 이 파일에 문자 그대로 이어 적으면 (repo 전역 잔여 0 을
 * 요구하는) zero-residue 스윕 자신이 이 검사 코드를 오탐 히트로 잡는다 — 검사기가 자기
 * 존재로 스스로의 판정 우주를 오염시키는 자기지시 문제다. [LEGACY_WRAPPER_SYMBOL] 은 그 심볼을
 * 문자열 조각으로 나눠 이어 붙여 구성한다 — 이 파일의 원시 텍스트에는 그 심볼이 연속 토큰으로
 * 등장하지 않으면서, 런타임에는 정확히 그 심볼을 잡는 정규식이 된다.
 */
class EditorLoadWiringSourceGateTest {

    private val viewModelModuleSource: String by lazy { File(VIEW_MODEL_MODULE_SOURCE_PATH).readText() }
    private val editorScreenHostSource: String by lazy { File(EDITOR_SCREEN_HOST_SOURCE_PATH).readText() }

    /**
     * `ViewModelModule` EditorDependencies scoped factory — `layoutEngine.layoutDocument(document)`
     * 산출이 `EditorDependencies(document = ...)` 로 반환되는 결선.
     */
    @Test
    fun editorDependenciesScopedFactoryReturnsTheRelaidDocument() {
        assertWithMessage(
            "ViewModelModule 소스에서 layoutEngine.layoutDocument(document) 호출을 찾지 못했다 —" +
                " scoped factory 가 재-layout 산출을 만들지 않는다"
        )
            .that(viewModelModuleSource)
            .containsMatch("""val\s+laidOutDocument\s*=\s*layoutEngine\.layoutDocument\(\s*document\s*\)""")

        assertWithMessage(
            "ViewModelModule 소스에서 EditorDependencies(document = laidOutDocument, 결선을 찾지" +
                " 못했다 — 재-layout 산출을 만들어도 EditorDependencies 가 디스크 원본 document 를" +
                " 그대로 반환하면 그 산출은 폐기된 계산이다"
        )
            .that(viewModelModuleSource)
            .containsMatch("""EditorDependencies\(\s*document\s*=\s*laidOutDocument\s*,""")
    }

    /**
     * `EditorScreenHost` — install 대상이 `document`(디스크 원본)가 아니라 `editorDeps.document`
     * (laid-out 본)로 바뀌었는가, 그리고 no-op(재생성) 분기가 `adoptRelayout` 으로 이어지는가.
     */
    @Test
    fun installTargetIsTheEditorDependenciesRelaidDocument() {
        assertWithMessage(
            "EditorScreenHost 소스에서 val installTarget = editorDeps.document 결선을 찾지 못했다 —" +
                " install 대상이 여전히 디스크 원본 document 를 가리키고 있을 수 있다"
        )
            .that(editorScreenHostSource)
            .containsMatch("""val\s+installTarget\s*=\s*editorDeps\.document""")

        assertWithMessage(
            "EditorScreenHost 소스에서 editorViewModel.installDocument(item.id, installTarget, ...)" +
                " 결선을 찾지 못했다 — installTarget 을 만들어도 실제 install 호출이 그것을 쓰지" +
                " 않으면 화면이 그리는 chain 과 install 되는 chain 이 다시 어긋난다"
        )
            .that(editorScreenHostSource)
            .containsMatch("""editorViewModel\.installDocument\(\s*item\.id\s*,\s*installTarget\s*,""")

        assertWithMessage(
            "EditorScreenHost 소스에서 installDocument 가 false 를 반환한 분기(Activity 재생성" +
                " no-op)에서 editorViewModel.adoptRelayout(editorDeps.layoutEngine.layoutDocument(...))" +
                " 결선을 찾지 못했다 — no-op 분기가 VM 의 현재 문서를 재-layout·채택하지 않으면" +
                " 신규 scope 엔진과 VM 이 t=0 부터 다른 격자를 본다"
        )
            .that(editorScreenHostSource)
            .containsMatch(
                """if\s*\(\s*!installed\s*\)\s*\{\s*editorViewModel\.adoptRelayout\(\s*editorDeps\.layoutEngine\.layoutDocument\("""
            )
    }

    /** 두 파일 모두 삭제 대상 legacy 재계산 wrapper 메서드 호출(문자열 잔여)이 0 건이다. */
    @Test
    fun neitherFileReferencesTheLegacyLayoutRecalculationWrapper() {
        val symbol = Regex("""\b""" + LEGACY_WRAPPER_SYMBOL + """\b""")
        val viewModelModuleMatches = symbol.findAll(viewModelModuleSource).map { it.value }.toList()
        val editorScreenHostMatches = symbol.findAll(editorScreenHostSource).map { it.value }.toList()

        assertWithMessage(
            "ViewModelModule.kt 소스에 legacy 재계산 wrapper($LEGACY_WRAPPER_SYMBOL) 문자열이" +
                " 잔존한다 — 재-layout 채택으로 대체된 호출-후-폐기 계산이 되돌아왔거나 산문" +
                " 잔여다 — 실제 매치=$viewModelModuleMatches"
        ).that(viewModelModuleMatches).isEmpty()

        assertWithMessage(
            "EditorScreenHost.kt 소스에 legacy 재계산 wrapper($LEGACY_WRAPPER_SYMBOL) 문자열이" +
                " 잔존한다 — install 대상 교체가 되돌아왔거나 산문 잔여다 — 실제 매치=" +
                "$editorScreenHostMatches"
        ).that(editorScreenHostMatches).isEmpty()
    }

    private companion object {
        // 심볼을 문자 조각으로 분리 조립 — 이 파일 원시 텍스트에 연속 토큰으로 남지 않게 하기
        // 위함이다 (클래스 KDoc "legacy wrapper 부재 검사의 자기지시 회피" 참조).
        private val LEGACY_WRAPPER_SYMBOL: String = listOf("calculate", "Layout").joinToString(separator = "")

        private const val VIEW_MODEL_MODULE_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/di/ViewModelModule.kt"
        private const val EDITOR_SCREEN_HOST_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt"
    }
}

/**
 * 저장 실패 복구 제안·표출 결선의 소스 드리프트 게이트 (T-AC2-6, 7항목) — 저장 실패 표출
 * seam([SaveFailureSnackbarEffect])의 소스도 함께 스캔한다.
 *
 * `LoadResult` 가 `EditorScreenHost.kt` 의 `private sealed interface` 라 Compose 프레임워크
 * 의존 없이는 JVM 런타임 오라클을 세울 수 없다 — AC2(제시·복구)·I-6(미선택 무통보 소거
 * 금지)의 1차 근거는 실기기(M3/M4/M9)이고, 본 게이트는 "결선이 실제로 이어져 있는가" 만
 * 재는 **약한 증거**다(Planning §4 표). 값·동작 판정은 그 실기기 매트릭스와 값 오라클
 * ([EditorScreenHostRecoveryMessageTest])이 담당한다.
 */
class EditorRecoveryGateWiringSourceGateTest {

    private val editorScreenHostSource: String by lazy { File(EDITOR_SCREEN_HOST_SOURCE_PATH).readText() }
    private val recoveryProposalDialogSource: String by lazy { File(RECOVERY_PROPOSAL_DIALOG_SOURCE_PATH).readText() }
    private val saveFailureSnackbarEffectSource: String by lazy { File(SAVE_FAILURE_SNACKBAR_EFFECT_SOURCE_PATH).readText() }

    /** ① 로드 경로가 findProposable 로 제시 가능한 복구 스냅샷을 조회한다. */
    @Test
    fun loadPathQueriesFindProposable() {
        assertWithMessage(
            "EditorScreenHost 소스에서 recoverySnapshotStore.findProposable(itemId) 호출을 찾지" +
                " 못했다 — 로드 경로가 제시 가능한 복구 스냅샷을 조회하지 않는다"
        )
            .that(editorScreenHostSource)
            .containsMatch("""recoverySnapshotStore\.findProposable\(\s*itemId\s*\)""")
    }

    /** ② RecoveryProposalDialog 결선 — 호출 site + 필수 선택(DialogProperties 비해제). */
    @Test
    fun recoveryProposalDialogIsWiredAndRequiresExplicitChoice() {
        assertWithMessage(
            "EditorScreenHost 소스에서 RecoveryProposalDialog( 호출을 찾지 못했다 — 복구 제안" +
                " 게이트가 결선되지 않았다"
        )
            .that(editorScreenHostSource)
            .contains("RecoveryProposalDialog(")

        assertWithMessage(
            "RecoveryProposalDialog.kt 소스에서 dismissOnBackPress = false 를 찾지 못했다 —" +
                " 뒤로가기로 필수 선택을 우회할 수 있다(D6(i) 위반)"
        )
            .that(recoveryProposalDialogSource)
            .containsMatch("""dismissOnBackPress\s*=\s*false""")

        assertWithMessage(
            "RecoveryProposalDialog.kt 소스에서 dismissOnClickOutside = false 를 찾지 못했다 —" +
                " 바깥 클릭으로 필수 선택을 우회할 수 있다(D6(i) 위반)"
        )
            .that(recoveryProposalDialogSource)
            .containsMatch("""dismissOnClickOutside\s*=\s*false""")
    }

    /** ③ 복구 선택 시 installRecoveredDocument 진입로로 분기한다(installDocument 대체가 아니다). */
    @Test
    fun recoveredEntryBranchesToInstallRecoveredDocument() {
        assertWithMessage(
            "EditorScreenHost 소스에서 if (recoveredEntry) { editorViewModel.installRecoveredDocument(" +
                "item.id, installTarget, ... 결선을 찾지 못했다 — 복구 진입이 표준 installDocument" +
                " 로 새어 clean 마킹돼(markInstalled) 복구본이 재유실될 수 있다(D-2c/I-5 위반)"
        )
            .that(editorScreenHostSource)
            .containsMatch(
                """if\s*\(\s*recoveredEntry\s*\)\s*\{\s*editorViewModel\.installRecoveredDocument\(""" +
                    """\s*item\.id\s*,\s*installTarget\s*,"""
            )
    }

    /**
     * ④ 세션 내 실패 Snackbar 가 duration/action 을 명시 봉인한다(암묵 기본값 의존 금지).
     *
     * 표출 seam([SaveFailureSnackbarEffect]) 소스를 대상으로 잰다 — 이 결선이 `EditorScreenHost`
     * 에서 그 seam 으로 이동했다.
     */
    @Test
    fun failureSnackbarPinsExplicitDurationAndActionLabel() {
        assertWithMessage(
            "SaveFailureSnackbarEffect 소스에서 duration = SnackbarDuration.Indefinite 를 찾지" +
                " 못했다 — material3 의 actionLabel 유무에 따른 암묵 기본값(Short/Indefinite)에" +
                " 의존하고 있을 수 있다"
        )
            .that(saveFailureSnackbarEffectSource)
            .containsMatch("""duration\s*=\s*SnackbarDuration\.Indefinite""")

        assertWithMessage(
            """SaveFailureSnackbarEffect 소스에서 actionLabel 할당 근방에 "지금 저장" 을 찾지""" +
                " 못했다 — 사용자 개시 수동 저장 action(D8) 이 결선되지 않았다"
        )
            .that(saveFailureSnackbarEffectSource)
            .containsMatch("""actionLabel\s*=[\s\S]{0,80}?"지금 저장"""")
    }

    /**
     * ⑧ savingState 하향 결선(a) · AppBar 결선(b) · 재진입 표출 결선(d) · Host→seam 결선(신규,
     * `savingState` 하향과 hoist 된 `onManualSave` 위임 결선 2 축을 한 정규식으로 묶어 잰다)이
     * 문자열 매치가 아니라 구조로 pin 된다 — 네 축 중 하나만 소스에서 사라져도 이 게이트가
     * RED 로 드러난다.
     *
     * (구) `state is SavingState.Error) { … showSnackbar(` 축은 **폐기 + 이설**한다 — seam
     * 최종형에서 그 분기가 `is SaveFailurePresentation.Show` 로 바뀌어 이 정규식이 무대상화됐다.
     * 보증의 이설처는 투영 단위 테스트([SaveFailurePresentationTest] — "Error → Show" 접기
     * 규칙)와 실행 오라클([SaveFailureSnackbarEffectExecutionTest] T-R1a — 표출 관측)이다.
     * seam 의 key 축([seamKeyIsFixedToUnitAndNotReboundToSavingState])이 별도 신설 가드다.
     */
    @Test
    fun savingStateWiringAndErrorSnackbarAndReentryDisplayAreStructurallyPinned() {
        assertWithMessage(
            "EditorScreenHost 소스에서 editorViewModel.autoSave.savingState 구독을 찾지 못했다 —" +
                " AutoSaveController.savingState 가 host state 로 하향되지 않는다"
        )
            .that(editorScreenHostSource)
            .containsMatch("""editorViewModel\.autoSave\.savingState""")

        assertWithMessage(
            "EditorScreenHost 소스에서 EditorAppBar( 호출 인자 안의 savingState = savingState" +
                " 결선을 찾지 못했다 — 구독한 값이 AppBar 로 실제로 내려가지 않을 수 있다." +
                " (이 정규식은 EditorAppBar( 호출 site 에 고정된다 — 같은 Stage 가 신설한" +
                " SaveFailureSnackbarEffect( 호출의 savingState = savingState 인자와 문자열이" +
                " 같아, 고정하지 않으면 두 site 가 서로를 가려 AppBar 하향 축의 판정력이 0 이" +
                " 된다.)"
        )
            .that(editorScreenHostSource)
            .containsMatch(
                """EditorAppBar\(\s*displayName\s*=[\s\S]{0,80}?savingState\s*=\s*savingState"""
            )

        assertWithMessage(
            "EditorScreenHost 소스에서 SaveFailureSnackbarEffect( 호출의 savingState = savingState" +
                " 뒤 onManualSave = onManualSave 결선을 찾지 못했다 — host 가 하향받은 저장" +
                " 상태·hoist 된 위임이 표출 seam 으로 실제로 전달되지 않으면 seam 이 stale 값만" +
                " 보거나(savingState) AppBar Error 팝업과 다른 저장 위임을 쓸 수 있다(hoist" +
                " drift)"
        )
            .that(editorScreenHostSource)
            .containsMatch(
                """SaveFailureSnackbarEffect\(\s*savingState\s*=\s*savingState[\s\S]{0,120}?onManualSave\s*=\s*onManualSave"""
            )

        assertWithMessage(
            "EditorScreenHost 소스에서 saveFailureStore.get(item.id) 뒤의 showSnackbar 호출을" +
                " 찾지 못했다 — 재진입 시 지난 세션 실패 사실이 표출되지 않을 수 있다"
        )
            .that(editorScreenHostSource)
            .containsMatch("""saveFailureStore\.get\(\s*item\.id\s*\)[\s\S]{0,200}?showSnackbar\(""")
    }

    /**
     * P-1 신규 — AppBar Error 팝업 "지금 저장" 결선 site 고정. 신규 인자 3종의 기본값 부재는
     * 컴파일이 강제하지만, `onManualSave = {}` 같은 빈 리터럴 결선(hoist 위임을 실제로 부르지
     * 않는 회귀)은 컴파일이 잡지 못한다 — 이 pin 이 `EditorAppBar(` 호출부 안에서 `onManualSave`
     * 인자가 실제로 hoist 된 `onManualSave()` 를 부르는 형태임을 앵커한다. 무앵커면 래퍼가
     * `EditorAppBar(` 호출 밖으로 이설돼도 이 pin 이 GREEN 을 유지한다(⑧ 1st 의 "동일 문자열
     * 상호 은폐" 근거와 동형).
     */
    @Test
    fun appBarManualSaveWrapperInvokesHoistedDelegate() {
        assertWithMessage(
            "EditorScreenHost 소스에서 EditorAppBar( 호출 인자 안의 onManualSave = { onManualSave()" +
                " 결선을 찾지 못했다 — AppBar Error 팝업 \"지금 저장\" 이 hoist 된 위임을 실제로" +
                " 부르지 않을 수 있다(빈 리터럴 회귀는 컴파일이 잡지 못한다)"
        )
            .that(editorScreenHostSource)
            .containsMatch(
                """EditorAppBar\(\s*displayName\s*=[\s\S]{0,300}?onManualSave\s*=\s*\{\s*onManualSave\(\)"""
            )
    }

    /** P-2 신규 — AppBar 전문 다이얼로그 문면이 정본 함수([composeSaveFailureMessage]) 재사용이다. */
    @Test
    fun appBarSaveFailureMessageReusesCanonicalComposer() {
        assertWithMessage(
            "EditorScreenHost 소스에서 saveFailureMessage = 뒤 composeSaveFailureMessage 호출을" +
                " 찾지 못했다 — AppBar 전문 다이얼로그 문면이 Snackbar 와 다른 신규 문면 함수를" +
                " 쓰고 있을 수 있다(DRY 위반)"
        )
            .that(editorScreenHostSource)
            .containsMatch("""saveFailureMessage\s*=[\s\S]{0,100}?composeSaveFailureMessage""")
    }

    /**
     * P-3 신규 — AppBar 팝업 "지금 저장" 활성 조건이 투영 파일의 순수 함수
     * ([isManualSaveEnabled]) 호출로 산출됨을 pin 한다. host·AppBar 어디서든 조건식을 인라인
     * 재작성하는 회귀를 막는다 — 극성(polarity) 판정은 정규식이 못하므로 단위 가드 T-P2 가
     * 별도로 담당한다.
     */
    @Test
    fun appBarManualSaveEnabledDelegatesToProjectionFunction() {
        assertWithMessage(
            "EditorScreenHost 소스에서 manualSaveEnabled = isManualSaveEnabled( 호출을 찾지" +
                " 못했다 — 활성 조건 산출이 투영 파일의 순수 함수를 거치지 않고 인라인 조건식으로" +
                " 재작성됐을 수 있다"
        )
            .that(editorScreenHostSource)
            .containsMatch("""manualSaveEnabled\s*=\s*isManualSaveEnabled\(""")
    }

    /**
     * ⑧ 신규 — seam 의 자기취소 금지 불변식(key pin). `LaunchedEffect` 의 key 가 `Unit` 고정이
     * 아니라 `savingState` 로 재바인딩되면, 저장 진행 전이가 이 effect 자신을 재시작시켜 진행
     * 중이던 표출 세션 루프([SaveFailureSnackbarEffect] 안의 `onManualSave().join()`
     * 대기 포함)를 통째로 취소한다 — 자기취소 회귀의 근본 재발 지점이다("자기 key 금지" 선례와
     * 동형).
     *
     * vacuous-green 차단(§9.4, (c) 3요소의 1·2 적용) — marker 를 idx ≥0 로 먼저 확정한 뒤에만
     * 부정 단언을 신뢰한다. marker 발견 지점이 실제 표출 진입점임은 그 직후 `snapshotFlow` 존재로
     * 교차 확인한다(블록 추출 없이도 "우연한 부분 문자열 매치"를 배제하는 긍정 앵커).
     *
     * 이 게이트가 key 축의 유일한 회귀 가드다 — [SaveFailureSnackbarEffectExecutionTest] 의
     * 실행 하네스는 `onManualSave` 가 `applicationScope` 위임형이라, seam 의 key 를
     * `savingState` 로 되돌려도 6건 전부 GREEN 이므로 이 축을 판별하지 못한다. 축소·통합 금지.
     */
    @Test
    fun seamKeyIsFixedToUnitAndNotReboundToSavingState() {
        // marker 뒤에 여는 중괄호가 바로 이어지는 지점만 인정한다 — 클래스 KDoc 의 산문 인용
        // (`LaunchedEffect(Unit)` 뒤에 백틱)은 브레이스가 이어지지 않아 자연히 배제된다.
        val keyPinIdx = markerBraceMatch(saveFailureSnackbarEffectSource, LAUNCHED_EFFECT_UNIT_MARKER)
            ?.range?.first ?: -1
        assertWithMessage(
            "SaveFailureSnackbarEffect 소스에서 $LAUNCHED_EFFECT_UNIT_MARKER { 를 찾지 못했다 —" +
                " effect 의 key 가 고정 Unit 이 아닐 수 있다(자기취소 금지 불변식 위반)"
        ).that(keyPinIdx).isAtLeast(0)

        val vicinity = saveFailureSnackbarEffectSource.substring(
            keyPinIdx,
            minOf(keyPinIdx + 200, saveFailureSnackbarEffectSource.length),
        )
        assertWithMessage(
            "$LAUNCHED_EFFECT_UNIT_MARKER 뒤 200자 내에 snapshotFlow 를 찾지 못했다 — 발견한" +
                " 위치가 표출 루프의 진입점이 아니라 우연한 부분 문자열 매치일 수 있다(vacuous-" +
                "green 차단 긍정 앵커). 주변 텍스트:\n$vicinity"
        ).that(vicinity).contains("snapshotFlow")

        assertWithMessage(
            "SaveFailureSnackbarEffect 소스에서 LaunchedEffect(savingState 를 찾았다 — effect 의" +
                " key 가 savingState 전이로 재시작되면(자기 key 재바인딩) 저장이 자기 자신을 매단" +
                " effect 를 취소하는 자기취소 회귀가 재발한다"
        ).that(saveFailureSnackbarEffectSource).doesNotContainMatch("""LaunchedEffect\(\s*savingState""")
    }

    /**
     * ⑨ 신규 — 재구성 배리어([withFrameNanos])·표출 세션 루프(`while (true)`)·[collectLatest]
     * 결선이 소스 게이트로 구조 pin 된다. 이 셋의 유일한 회귀 가드가 지금까지는 벽시계 부정
     * 단언([SaveFailureSnackbarEffectExecutionTest] T-R1d/T-R1e/T-R1g — `Thread.sleep(200)`)
     * 뿐이었다 — 부하 시 조용히 GREEN 이 될 수 있는 잔여(Iter02 Implementation Finalize R-5)를
     * 닫는다.
     *
     * `onManualSave().join()` → [withFrameNanos] → `projectSaveFailurePresentation(` 순서까지
     * 한 정규식으로 고정한다 — 배리어가 재평가보다 먼저 실행돼야 한다는 클래스 KDoc "표출 세션
     * 루프" 의 순서 불변식과 대응한다. 세 단언 모두 전체 소스 위의 양성 매치라 block 추출을
     * 거치지 않으므로(§9.4 의 vacuous-green 3요소는 block 추출 위 **부정** 단언에 적용되는
     * 것이며, 양성 `containsMatch` 는 매치 실패 자체가 곧 RED 라 별도 self-test 가 불필요하다)
     * 기존 pin 관용구([saveNowActionIsWiredToFlushNow] 의 거리 제한 정규식)를 그대로 승계한다.
     */
    @Test
    fun saveFailureSnackbarEffectPinsFrameBarrierSessionLoopAndCollectLatest() {
        assertWithMessage(
            "SaveFailureSnackbarEffect 소스에서 collectLatest 호출을 찾지 못했다 — 진행 중인 표출" +
                " 블록을 새 투영값이 취소하는 소거 경로(클래스 KDoc \"표출 세션 루프\" 참조)가" +
                " 사라졌을 수 있다"
        )
            .that(saveFailureSnackbarEffectSource)
            .contains("collectLatest")

        assertWithMessage(
            "SaveFailureSnackbarEffect 소스에서 is SaveFailurePresentation.Show -> while (true)" +
                " 표출 세션 루프를 찾지 못했다 — action 재공급 루프가 단발 표출로 퇴화했을 수 있다"
        )
            .that(saveFailureSnackbarEffectSource)
            .containsMatch("""is\s+SaveFailurePresentation\.Show\s*->\s*while\s*\(\s*true\s*\)""")

        assertWithMessage(
            "SaveFailureSnackbarEffect 소스에서 onManualSave().join() 뒤 withFrameNanos { } 뒤" +
                " projectSaveFailurePresentation( 순서를 찾지 못했다 — 재구성 배리어가 삭제됐거나" +
                " join() 직후 곧장 재평가로 넘어가면, join() 재개 경로(단일 dispatch 홉)가" +
                " collectAsState 재구성 경로(다중 홉)보다 짧아 재평가가 stale savingState 값을" +
                " 읽는다(클래스 KDoc \"표출 세션 루프\" 참조)"
        )
            .that(saveFailureSnackbarEffectSource)
            .containsMatch(
                """onManualSave\(\)\.join\(\)[\s\S]{0,150}?withFrameNanos\s*\{\s*\}""" +
                    """[\s\S]{0,400}?projectSaveFailurePresentation\("""
            )
    }

    /**
     * ⑤ "지금 저장" action 선택이 저장 재시도로 결선된다 — (a) seam 의 action 판정→재무장
     * 대기→위임 호출, (b) Host 의 위임 선언(hoist) 안 실 저장 호출·취소 면역 결선, (c) seam 이
     * 그 위임을 우회해 effect 코루틴 자신에서 직접 저장을 부르지 않는다는 부정 단언.
     *
     * (a)(b) 는 결선이 `SaveFailureSnackbarEffect`(action 선택 판정)와 `EditorScreenHost`(그
     * seam 에 넘기는 `onManualSave` 위임 선언(hoist) — 실 저장 호출)로 갈라져 있으므로 두
     * 소스를 각각 잰다.
     * 한 소스의 단일 정규식으로는 두 파일에 걸친 결선을 표현할 수 없다. (c) 는 별도 테스트
     * ([launchedEffectBlockHasNoDirectFlushNowCall])로 분리한다 — 블록 추출 vacuous-green 차단
     * 3요소(§9.4)가 붙는 부정 단언이라 (a)(b) 의 긍정 단언과 실패 메시지를 섞지 않는다.
     *
     * (a) 는 dismiss 재무장 도입으로 `break` 한 줄이 사라져 4개 하위 pin 으로 재명세했다 —
     * (a1-i) 캡처 위치(표출 개시 = 매 while 진입, `showSnackbar(` 호출보다 앞선다),
     * (a1-ii) 재무장 대기(dismiss 분기가 블록이 되어 그 안에서 새 확정 판별자를 기다린 뒤
     * `continue` 로 되돌아온다), (a1-iii) 캡처의 sticky 기준선(`?: shownIdentity` — 직전
     * 확정 판별자를 유지하는 폴백), (a2) action 경로 잔존(`continue` 뒤에도 여전히
     * `onManualSave().join()` 이 이어진다). (a1-ii) 만으로는 닫히지 않는 축(캡처가 dismiss
     * 분기 안으로 이동해도 "대기 후 continue" 형태 자체는 그대로 매치하는 맹점)을 (a1-i) 이
     * 구조 pin 으로 상보한다 — 이 조합의 실행 축(그 회귀가 실제로 재표출을 삼키는지)은
     * [SaveFailureSnackbarEffectExecutionTest] 의 T-R1j 가 담당한다. (a1-iii) 도 구조 pin
     * 뿐이다 — sticky 절이 실제로 재표출을 보존하는 경로(표출 세션 루프 안에서 이터레이션
     * 상단 캡처가 미확정 구간을 읽는 조합)를 재는 실행 가드는 없다(회귀 시
     * `SaveFailureSnackbarEffectExecutionTest` 의 어느 가드도 RED 가 되지 않는다).
     */
    @Test
    fun saveNowActionIsWiredToFlushNow() {
        assertWithMessage(
            "SaveFailureSnackbarEffect 소스에서 while (true) { 진입 직후 " +
                "saveFailureSuppressionIdentity 캡처가 showSnackbar( 호출보다 앞서는 지점(캡처" +
                " 시점 = 매 표출 개시)을 찾지 못했다 — 캡처가 dismiss 분기 안으로 옮겨지면" +
                " 표출 중 착지한 새 실패를 억제 대상으로 오인해 재표출을 삼킨다"
        )
            .that(saveFailureSnackbarEffectSource)
            .containsMatch(
                """while\s*\(\s*true\s*\)\s*\{[\s\S]{0,400}?saveFailureSuppressionIdentity""" +
                    """[\s\S]{0,400}?showSnackbar\("""
            )

        assertWithMessage(
            "SaveFailureSnackbarEffect 소스에서 이터레이션 상단 캡처의 sticky 기준선" +
                " (saveFailureSuppressionIdentity(currentState.value) ?: shownIdentity)을 찾지" +
                " 못했다 — 이 폴백이 삭제되면 표출 중 착지한 새 편집분을 억제 기준선으로" +
                " 오인하거나(미확정 구간 재캡처가 직전 확정 판별자를 null 로 덮어써) dismiss" +
                " 직후 재무장이 새지 못한다"
        )
            .that(saveFailureSnackbarEffectSource)
            .containsMatch(
                """saveFailureSuppressionIdentity\(currentState\.value\)\s*\?:\s*shownIdentity"""
            )

        assertWithMessage(
            "SaveFailureSnackbarEffect 소스에서 action 미선택(dismiss) 분기가 블록이 되어 그 안에서" +
                " suppressionIdentities.first { … } 대기 후 continue 로 되돌아오는 재무장 형태를" +
                " 찾지 못했다 — 재무장 대기가 사라지면 dismiss 가 영구 억제로 회귀한다"
        )
            .that(saveFailureSnackbarEffectSource)
            .containsMatch(
                """if\s*\(result\s*!=\s*SnackbarResult\.ActionPerformed\)\s*\{[\s\S]{0,600}?""" +
                    """\.first\s*\{[\s\S]{0,200}?continue"""
            )

        assertWithMessage(
            "SaveFailureSnackbarEffect 소스에서 재무장 continue 뒤 onManualSave().join() 호출을" +
                " 찾지 못했다 — action 선택이 저장 재시도로 이어지지 않거나(D8), join() 이 없어" +
                " 이 effect 가 저장 완주를 기다리지 않고 곧장 재표출 가드로 넘어갈 수 있다"
        )
            .that(saveFailureSnackbarEffectSource)
            .containsMatch("""continue[\s\S]{0,120}?onManualSave\(\)\.join\(\)""")

        assertWithMessage(
            "EditorScreenHost 소스에서 onManualSave 위임 선언(hoist) 안의 applicationScope.launch +" +
                " runCatching 로 감싼 editorViewModel.autoSave.flushNow() 호출을 찾지 못했다 —" +
                " \"지금 저장\" 버튼이 seam 자신의 코루틴(화면 이탈 시 취소됨)에서 직접 저장을" +
                " 부르거나(K3 위반), applicationScope 위임이 runCatching 없이 노출돼 있을 수" +
                " 있다"
        )
            .that(editorScreenHostSource)
            .containsMatch(
                """onManualSave\s*=\s*\{[\s\S]{0,150}?applicationScope\.launch""" +
                    """[\s\S]{0,80}?runCatching[\s\S]{0,80}?editorViewModel\.autoSave\.flushNow\(\)"""
            )
    }

    /**
     * ⑤(c) 부정 단언 — seam 의 `LaunchedEffect(Unit)` 블록 안에 `autoSave.flushNow(` 직호출이
     * 없다. (a)(b) 의 `onManualSave` 위임 결선이 있어도, effect 코루틴 자신이 별도로
     * `flushNow` 를 직접 부르는 경로가 남아있으면 그 직호출은 `applicationScope` 위임을 우회해
     * K3(effect 자신의 취소가 진행 중인 수동 저장을 끊지 않는다)를 다시 깨뜨린다 — 보존형
     * 결선(effect 코루틴 내 직호출)으로의 회귀를 잡는다.
     *
     * vacuous-green 차단 3요소(§9.4): 1) 추출 앵커(marker/blockEnd idx ≥0, [blockAfterMarker]
     * 내부에서 단언), 2) 블록 내 긍정 앵커(`showSnackbar(` 포함), 3) 합성 입력 self-test
     * ([blockAfterMarkerCapturesOnlyTargetBlockAndDetectsForbiddenSymbol]).
     */
    @Test
    fun launchedEffectBlockHasNoDirectFlushNowCall() {
        val block = blockAfterMarker(saveFailureSnackbarEffectSource, LAUNCHED_EFFECT_UNIT_MARKER)

        assertWithMessage(
            "추출된 LaunchedEffect(Unit) 블록에 showSnackbar( 가 없다 — 블록 추출이 빈 문자열이거나" +
                " 엉뚱한 구간을 담았을 수 있다(vacuous-green 차단 긍정 앵커). 추출 블록:\n$block"
        ).that(block).contains("showSnackbar(")

        assertWithMessage(
            "추출된 LaunchedEffect(Unit) 블록 안에 autoSave.flushNow( 직호출이 있다 — action" +
                " 선택이 onManualSave 위임을 우회해 effect 코루틴 자신에서 직접 저장을 부른다" +
                "(보존형 결선으로의 회귀, K3 위반). 추출 블록:\n$block"
        ).that(block).doesNotContain("autoSave.flushNow(")
    }

    /**
     * [blockAfterMarker] 가 (i) 목표 블록만 담고 (ii) 형제 블록으로 새지 않으며 (iii) 금지
     * 심볼이 실제로 있는 합성 입력에서는 그 심볼을 놓치지 않는지(부정 단언이 실제로 RED 가
     * 될 근거)를 합성 입력으로 고정한다 — [branchBodyByBraceBalanceHandlesArgumentLambdaInsideBody]
     * 와 동형의 self-test다.
     */
    @Test
    fun blockAfterMarkerCapturesOnlyTargetBlockAndDetectsForbiddenSymbol() {
        val syntheticClean = """
            LaunchedEffect(Unit) {
                snapshotFlow { currentState.value }
                    .collectLatest { presentation ->
                        showSnackbar(presentation.message)
                    }
            }
            LaunchedEffect(item.id) {
                autoSave.flushNow()
            }
        """.trimIndent()

        val cleanBlock = blockAfterMarker(syntheticClean, LAUNCHED_EFFECT_UNIT_MARKER)
        assertWithMessage(
            "합성 입력에서 목표 블록(LaunchedEffect(Unit))에 showSnackbar( 가 담기지 않았다." +
                " 추출:\n$cleanBlock"
        ).that(cleanBlock).contains("showSnackbar(")
        assertWithMessage(
            "합성 입력에서 형제 블록(LaunchedEffect(item.id))의 autoSave.flushNow( 가 목표" +
                " 블록으로 새어 들어왔다 — 블록 추출이 marker 뒤 첫 블록 경계를 넘어선다." +
                " 추출:\n$cleanBlock"
        ).that(cleanBlock).doesNotContain("autoSave.flushNow(")

        val syntheticForbidden = """
            LaunchedEffect(Unit) {
                autoSave.flushNow()
            }
        """.trimIndent()
        val forbiddenBlock = blockAfterMarker(syntheticForbidden, LAUNCHED_EFFECT_UNIT_MARKER)
        assertWithMessage(
            "금지 심볼(autoSave.flushNow()이 실제로 블록 안에 있는 합성 입력에서도 추출 블록이" +
                " 그 심볼을 담지 못했다 — 이 상태로는 [launchedEffectBlockHasNoDirectFlushNowCall]" +
                " 의 부정 단언이 회귀를 잡지 못하고 항상 통과(vacuous-green)한다. 추출:\n$forbiddenBlock"
        ).that(forbiddenBlock).contains("autoSave.flushNow(")
    }

    /** ⑥ 재진입 마커 Snackbar(③)가 이번 세션의 복구 채택(recoveredEntry) 시 억제된다. */
    @Test
    fun reentryMarkerSnackbarIsSuppressedWhenSnapshotWasAdoptedThisSession() {
        assertWithMessage(
            "EditorScreenHost 소스에서 if (!recoveredEntry) { LaunchedEffect(item.id) 결선을 찾지" +
                " 못했다 — 재진입 마커 Snackbar 가 이번 세션의 복구 채택 여부와 무관하게 항상" +
                " 표출되면, 이미 복구 제안 modal 로 같은 사실을 전달한 세션에서 중복 표출된다(§2.8 ③)"
        )
            .that(editorScreenHostSource)
            .containsMatch(
                """if\s*\(\s*!recoveredEntry\s*\)\s*\{\s*LaunchedEffect\(\s*item\.id\s*\)"""
            )
    }

    /**
     * ⑦ (I-6) 미선택 분기(`recoveryChoice == null`)가 `EditorContent` 를 composition 하지
     * 않는다.
     *
     * 정확한 AST 분기 경계 없이 소스 텍스트만으로 완전한 판정은 불가능하다 — 대신 소스에서
     * `recoveryChoice == null` 조건이 등장하는 지점부터, 그 branch 자신의 `->` 화살표 뒤 첫
     * `{` 부터 중괄호 균형이 0 이 되는 지점까지를 이 branch 의 본문으로 근사한다
     * ([branchBodyByBraceBalance]). 인자 있는 람다(`{ x -> ... }`)가 본문 안에 등장해도
     * 중괄호 균형만으로 경계를 잡으므로 "본문에 `->` 가 없다" 는 전제에 기대지 않는다 — 그
     * 전제 자체가 깨지지 않음은 [branchBodyByBraceBalanceHandlesArgumentLambdaInsideBody]
     * 가 합성 입력으로 별도 고정한다. 그 구간에 `EditorContent(` 호출이 없고
     * `RecoveryProposalDialog(` 호출이 있음을 검사한다.
     */
    @Test
    fun recoveryChoiceNullBranchesRenderProposalDialogNotEditorContent() {
        val text = editorScreenHostSource
        val guardMatches = Regex("""recoveryChoice\s*==\s*null""").findAll(text).toList()

        assertWithMessage(
            "EditorScreenHost 소스에 recoveryChoice == null 조건이 없다 — 미선택 게이트 분기" +
                " 자체가 삭제됐을 수 있다"
        ).that(guardMatches).isNotEmpty()

        for (guard in guardMatches) {
            val armArrow = text.indexOf("->", guard.range.last)
            assertWithMessage(
                "recoveryChoice == null 조건 뒤에서 이 branch 자신의 -> 화살표를 찾지 못했다" +
                    " (offset=${guard.range.last})"
            ).that(armArrow).isGreaterThan(-1)

            val body = branchBodyByBraceBalance(text, armArrow)

            assertWithMessage(
                "recoveryChoice == null 분기 본문에 EditorContent( 호출이 있다 — 미선택 상태에서" +
                    " EditorContent 가 composition 될 수 있다(I-6 위반). 본문:\n$body"
            ).that(body).doesNotContain("EditorContent(")

            assertWithMessage(
                "recoveryChoice == null 분기 본문에 RecoveryProposalDialog( 호출이 없다 — 미선택" +
                    " 상태에서 아무 것도 렌더하지 않을 수 있다. 본문:\n$body"
            ).that(body).contains("RecoveryProposalDialog(")
        }
    }

    /**
     * ⑦ 전제 자기검사 — [branchBodyByBraceBalance] 가 본문 안의 인자 있는 람다(`->` 포함)를
     * 만나도 조기 종료하지 않고, 형제 branch 로 새지 않으며 정확히 이 branch 만 담는지를
     * 합성 입력으로 고정한다. 옛 "다음 `->` 직전까지" 근사가 이 입력에서 실패했던 지점이다.
     */
    @Test
    fun branchBodyByBraceBalanceHandlesArgumentLambdaInsideBody() {
        val synthetic = """
            when {
                recoveryChoice == null -> {
                    RecoveryProposalDialog(
                        onRecover = { x -> handleRecover(x) },
                        onDiscard = { y -> handleDiscard(y) },
                    )
                }
                else -> {
                    EditorContent(document = doc)
                }
            }
        """.trimIndent()

        val armArrow = synthetic.indexOf("->", synthetic.indexOf("recoveryChoice == null"))
        val body = branchBodyByBraceBalance(synthetic, armArrow)

        assertWithMessage(
            "본문 안의 인자 있는 람다(-> 포함)에도 branch 자신의 RecoveryProposalDialog( 호출은" +
                " 본문에 남아 있어야 한다. 본문:\n$body"
        ).that(body).contains("RecoveryProposalDialog(")

        assertWithMessage(
            "본문 안의 인자 있는 람다 때문에 창이 조기 종료돼 형제 branch 의 EditorContent( 가" +
                " 새어 들어오면 안 된다. 본문:\n$body"
        ).that(body).doesNotContain("EditorContent(")
    }

    /**
     * `armArrow`(branch 의 `->`) 뒤 첫 `{` 부터 중괄호 균형이 0 이 되는 지점(그 branch 자신의
     * 닫는 `}`)까지를 branch 본문으로 반환한다. 문자열/주석 안의 중괄호는 고려하지 않는다 —
     * 대상 소스가 그런 중괄호를 branch 본문 최상위에 포함하지 않는 한 무해하다.
     */
    private fun branchBodyByBraceBalance(text: String, armArrow: Int): String {
        val openBrace = text.indexOf("{", armArrow + 2)
        assertWithMessage(
            "-> 뒤에서 branch 본문의 여는 중괄호 { 를 찾지 못했다 (armArrow=$armArrow)"
        ).that(openBrace).isGreaterThan(-1)

        return balancedBlockFrom(text, openBrace, "branch 본문")
    }

    /**
     * [marker] 뒤에 공백만 사이에 두고 여는 중괄호 `{` 가 바로 이어지는 첫 지점을 찾는다 —
     * 산문(KDoc 인용 등)에서 같은 문자열이 다른 문장부호를 뒤따르며 등장해도 그 지점은
     * 매치하지 않으므로, 코드상의 실제 선언부만 골라낸다.
     */
    private fun markerBraceMatch(text: String, marker: String): MatchResult? =
        Regex(Regex.escape(marker) + """\s*\{""").find(text)

    /**
     * [marker] 뒤에 이어지는 여는 `{` 부터 중괄호 균형이 0 이 되는 지점까지를 블록 본문으로
     * 반환한다(`{` 를 포함) — [balancedBlockFrom] 공용 균형 셈법을 [markerBraceMatch] 로 찾은
     * 지점에 적용한다. 추출 앵커(vacuous-green 차단 요소 1)는 2개다 — marker 뒤 여는 중괄호가
     * 바로 이어지는 지점([markerIdx] ≥0 단언)과 균형이 맞는 종료 지점([balancedBlockFrom] 내부
     * 단언). marker 자체의 매치 range 끝은 [markerBraceMatch] 성공 매치의 필연적 결과이므로
     * 별도 단언 대상이 아니다.
     */
    private fun blockAfterMarker(text: String, marker: String): String {
        val match = markerBraceMatch(text, marker)
        val markerIdx = match?.range?.first ?: -1
        assertWithMessage(
            "블록 추출 대상 marker(\"$marker\") 뒤에 여는 중괄호 { 가 바로 이어지는 지점을 소스" +
                "에서 찾지 못했다"
        ).that(markerIdx).isAtLeast(0)

        return balancedBlockFrom(text, match!!.range.last, "marker(\"$marker\") 블록")
    }

    /**
     * [openBrace] 부터 중괄호 균형이 0 이 되는 지점까지를 블록 본문으로 반환한다(`{` 를
     * 포함) — [branchBodyByBraceBalance] 와 [blockAfterMarker] 가 공유하는 균형 셈법이다.
     * 문자열/주석 안의 중괄호는 고려하지 않는다 — 대상 소스가 그런 중괄호를 블록 최상위에
     * 포함하지 않는 한 무해하다. [context] 는 종료 지점을 찾지 못했을 때의 실패 메시지에
     * 호출자를 식별해 넣는다.
     */
    private fun balancedBlockFrom(text: String, openBrace: Int, context: String): String {
        var depth = 0
        var closeBrace = -1
        var i = openBrace
        while (i < text.length) {
            when (text[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) {
                        closeBrace = i
                        break
                    }
                }
            }
            i++
        }
        assertWithMessage(
            "$context 의 중괄호 균형이 맞는 종료 지점을 찾지 못했다 — 본문 창 계산이 깨졌다" +
                " (openBrace=$openBrace)"
        ).that(closeBrace).isGreaterThan(-1)

        return text.substring(openBrace, closeBrace + 1)
    }

    private companion object {
        private const val EDITOR_SCREEN_HOST_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt"
        private const val RECOVERY_PROPOSAL_DIALOG_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/RecoveryProposalDialog.kt"
        private const val SAVE_FAILURE_SNACKBAR_EFFECT_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SaveFailureSnackbarEffect.kt"
        private const val LAUNCHED_EFFECT_UNIT_MARKER = "LaunchedEffect(Unit)"
    }
}
