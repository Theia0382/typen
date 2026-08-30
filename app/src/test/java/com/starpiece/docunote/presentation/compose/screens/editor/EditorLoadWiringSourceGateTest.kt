package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * 화면 로드 경로의 **결선** 소스 드리프트 게이트([ADR-0038] 규정 1) — `ViewModelModule` scoped factory 의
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
