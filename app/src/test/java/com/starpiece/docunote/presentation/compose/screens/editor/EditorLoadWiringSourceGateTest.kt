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
 * DOCUNOTE-249 Stage 7 — 저장 실패 복구 게이트 결선 소스 드리프트 게이트 (T-AC2-6, 7항목).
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
     * ⑧ (229 잔여 F7 3축 흡수) savingState 하향 결선 · `→ Error` Snackbar 결선 · 재진입 표출
     * 결선이 문자열 매치가 아니라 구조로 pin 된다 — 세 축 중 하나만 소스에서 사라져도 이
     * 게이트가 RED 로 드러난다.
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
            "EditorScreenHost 소스에서 savingState = savingState (EditorAppBar 하향) 결선을 찾지" +
                " 못했다 — 구독한 값이 AppBar 로 실제로 내려가지 않을 수 있다"
        )
            .that(editorScreenHostSource)
            .containsMatch("""savingState\s*=\s*savingState""")

        assertWithMessage(
            "SaveFailureSnackbarEffect 소스에서 state is SavingState.Error 분기 안의 showSnackbar" +
                " 호출을 찾지 못했다 — → Error 전이가 Snackbar 로 표출되지 않을 수 있다"
        )
            .that(saveFailureSnackbarEffectSource)
            .containsMatch("""state\s+is\s+SavingState\.Error\s*\)\s*\{[\s\S]{0,200}?showSnackbar\(""")

        assertWithMessage(
            "EditorScreenHost 소스에서 saveFailureStore.get(item.id) 뒤의 showSnackbar 호출을" +
                " 찾지 못했다 — 재진입 시 지난 세션 실패 사실이 표출되지 않을 수 있다"
        )
            .that(editorScreenHostSource)
            .containsMatch("""saveFailureStore\.get\(\s*item\.id\s*\)[\s\S]{0,200}?showSnackbar\(""")
    }

    /**
     * ⑤ "지금 저장" action 선택이 저장 재시도로 결선된다.
     *
     * 결선이 `SaveFailureSnackbarEffect`(action 선택 판정)와 `EditorScreenHost`(그 seam 에 넘기는
     * `onManualSave` 인자 — 실 저장 호출)로 갈라져 있으므로 두 소스를 각각 잰다. 한 소스의 단일
     * 정규식으로는 두 파일에 걸친 결선을 표현할 수 없다.
     */
    @Test
    fun saveNowActionIsWiredToFlushNow() {
        assertWithMessage(
            "SaveFailureSnackbarEffect 소스에서 SnackbarResult.ActionPerformed 분기의" +
                " onManualSave() 호출을 찾지 못했다 — action 선택이 주입된 저장 재시도로 이어지지" +
                " 않는다(D8)"
        )
            .that(saveFailureSnackbarEffectSource)
            .containsMatch(
                """result\s*==\s*SnackbarResult\.ActionPerformed[\s\S]{0,120}?onManualSave\(\)"""
            )

        assertWithMessage(
            "EditorScreenHost 소스에서 onManualSave 인자 안의" +
                " editorViewModel.autoSave.flushNow() 호출을 찾지 못했다 — \"지금 저장\" 버튼이" +
                " 실제 저장 재시도를 트리거하지 않는다(D8)"
        )
            .that(editorScreenHostSource)
            .containsMatch(
                """onManualSave\s*=\s*\{[\s\S]{0,80}?editorViewModel\.autoSave\.flushNow\(\)"""
            )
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
            "branch 본문의 중괄호 균형이 맞는 종료 지점을 찾지 못했다 — 본문 창 계산이 깨졌다" +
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
    }
}
