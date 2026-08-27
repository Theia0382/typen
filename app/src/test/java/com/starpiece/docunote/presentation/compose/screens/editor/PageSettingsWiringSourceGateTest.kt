package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * `EditorScreen` 의 LAYOUT 탭 PageSettings **결선 좌표** 소스 드리프트 게이트.
 *
 * # 왜 소스 텍스트 게이트인가
 *
 * LAYOUT 탭 대상 페이지 해상은 [com.starpiece.docunote.application.viewmodel.EditorViewModel]
 * 의 `currentPageSettings` 파생 + `applyPageSettingsToCurrentPage` 헬퍼가 소유한다(SSoT). 그러나
 * `EditorScreen` 이 실제로 그 SSoT 를 표시·조립 인자로 넘기는가는 어느 단위 오라클도 덮지
 * 않는다 — `currentPageSettings = displayedPageSettings` 가 리터럴 `PageSettings()` 로
 * 퇴화하거나, `document.pages.firstOrNull { ... }` 형태의 첫 페이지 직접 산출이 되돌아와도
 * VM 헬퍼 단위 테스트는 전건 GREEN 이다(호출부를 결선하지 않으므로). 실 `EditorScreen` 기동은
 * device instrumented 영역이라 DevContainer 에서 실행할 수 없으므로, 그 공백을 소스 텍스트의
 * 구조적 정규식으로 메운다 (선례 `EditorFocusWiringSourceGateTest`).
 *
 * # 오라클 성격
 *
 * "결선이 SSoT 심볼을 인자로 넘기는가" 와 "결선 좌표 부근에 첫 페이지 직접 산출 형태가 없는가"
 * 만 재고 값·동작은 재지 않는다(그건 VM 단위 가드 소관). denylist 가 아니라 **구조적 형태
 * 매칭**이므로, 결선을 리터럴·상수·별도 사본·인덱스 접근으로 바꾸는 변경은 표현을 어떻게
 * 고르든 매칭 실패로 드러난다.
 */
class PageSettingsWiringSourceGateTest {

    private val editorScreenSource: String by lazy { File(EDITOR_SCREEN_SOURCE_PATH).readText() }

    /** [ToolbarPanel] 호출 블록 — 위 sibling 게이트와 동일 추출 정규식(들여쓰기 16칸 종결). */
    private fun toolbarPanelCallBlock(): String? =
        Regex("""ToolbarPanel\(([\s\S]{0,30000}?)\n {16}\)""")
            .find(editorScreenSource)
            ?.groupValues
            ?.get(1)

    /**
     * "seed 블록" — `selectedMarginPreset` 초기화 람다 + 그 값을 산출하던
     * `firstPermanentPageSettings()` 사설 헬퍼(P1 로 삭제 대상)의 정의부. 둘 다 seed 산출
     * 경로에 속하므로 함께 스캔한다. 두 조각을 개별 좁은 범위로 각각 추출해 이어 붙인다 — 파일
     * 전체(seed 지점~EOF)로 넓히면 그 사이에 위치한 [toolbarPanelCallBlock] 과 겹쳐 같은 매치가
     * 중복 집계된다.
     *
     * `selectedMarginPreset` 초기화 람다 조각은 소스에 반드시 존재해야 하는 필수 앵커다 —
     * 추출에 실패하면(선언 형태 이탈) null 을 반환해 호출부가 명시 실패로 단정하게 한다. 이미
     * P1 로 삭제된 `firstPermanentPageSettings` 헬퍼 조각은 부재가 정상이므로 빈 문자열
     * 폴백을 유지한다.
     */
    private fun seedBlocks(): String? {
        val initializerMarker =
            "var selectedMarginPreset by rememberSaveable(stateSaver = MarginPresetSaver)"
        val initializerIdx = editorScreenSource.indexOf(initializerMarker)
        if (initializerIdx < 0) return null
        val closeIdx = editorScreenSource.indexOf("\n    }", initializerIdx)
        if (closeIdx < 0) return null
        val initializer = editorScreenSource.substring(initializerIdx, closeIdx)

        val helperMarker = "private fun Document.firstPermanentPageSettings()"
        val helperIdx = editorScreenSource.indexOf(helperMarker)
        val helper = if (helperIdx < 0) {
            ""
        } else {
            val end = minOf(helperIdx + 400, editorScreenSource.length)
            editorScreenSource.substring(helperIdx, end)
        }

        return "$initializer\n$helper"
    }

    /** G-A — `firstPermanentPageSettings` 잔재 소거(P1). 정의·호출·주석 어디에도 없어야 한다. */
    @Test
    fun firstPermanentPageSettingsHelperIsFullyRemoved() {
        val matches = Regex("""firstPermanentPageSettings""").findAll(editorScreenSource).toList()
        assertWithMessage(
            "EditorScreen.kt 에 firstPermanentPageSettings 잔재가 남아 있다(정의/호출/주석 무관) —" +
                " LAYOUT 대상 해상은 EditorViewModel.currentPageSettings 로 완전 이전돼야 한다." +
                " 매치=${matches.map { it.range }}"
        ).that(matches).isEmpty()
    }

    /**
     * G-B — ToolbarPanel 호출 블록 + seed 블록(그 헬퍼 정의 포함) 안에서 첫 페이지 직접 산출
     * family(`pages.first()`/`pages.firstOrNull{}`/`pages.get(...)`) 매치가 없어야 한다. 첫
     * 페이지 하드코딩이 다른 표현으로 되돌아오는 것을 G-A 보다 넓게 잡는다(이름 우회 방어).
     */
    @Test
    fun noBareFirstPageIndexAccessNearPageSettingsWiring() {
        val toolbarBlock = toolbarPanelCallBlock()
        assertWithMessage(
            "EditorScreen 소스에서 ToolbarPanel( 호출 블록을 찾지 못했다 — 툴바 결선이 제거됐거나" +
                " 형태가 이탈했다"
        ).that(toolbarBlock).isNotNull()

        val seedBlock = seedBlocks()
        assertWithMessage(
            "selectedMarginPreset seed 초기화 블록을 찾지 못했다 — seed 결선 형태가 이탈했다"
        ).that(seedBlock).isNotNull()

        val scanned = (toolbarBlock ?: "") + "\n" + (seedBlock ?: "")
        val family = Regex("""pages\s*\.\s*(first|firstOrNull|get)\s*[({\[]""")
        val matches = family.findAll(scanned).toList()
        assertWithMessage(
            "ToolbarPanel 호출 블록 + seed 블록 안에 첫 페이지 직접 산출 형태" +
                "(pages.first/firstOrNull/get) 가 남아 있다 — LAYOUT 대상은 반드시" +
                " EditorViewModel SSoT(currentPageSettings / applyPageSettingsToCurrentPage) 를" +
                " 경유해야 한다. 매치 개수=${matches.size}, 매치=${matches.map { it.value }}"
        ).that(matches).isEmpty()
    }

    /** G-C — ToolbarPanel 호출 블록이 표시·조립 두 인자 모두 SSoT 원천에 결선돼 있다. */
    @Test
    fun toolbarPanelCallIsWiredToPageSettingsSsot() {
        val block = toolbarPanelCallBlock()
        assertWithMessage(
            "EditorScreen 소스에서 ToolbarPanel( 호출 블록을 찾지 못했다 — 툴바 결선이 제거됐거나" +
                " 형태가 이탈했다"
        ).that(block).isNotNull()

        assertWithMessage(
            "ToolbarPanel 의 currentPageSettings 인자가 displayedPageSettings 에 결선돼 있지" +
                " 않다 — 표시가 커서 소유 페이지 SSoT 를 벗어나면 AC2 가 무너진다. 실제 블록=$block"
        )
            .that(block)
            .containsMatch("""currentPageSettings\s*=\s*displayedPageSettings""")

        assertWithMessage(
            "onPageSettingsChanged 콜백이 EditorViewModel.applyPageSettingsToCurrentPage 헬퍼로" +
                " 조립·dispatch 되지 않는다 — 대상 산출이 presentation 으로 되돌아갈 위험이 있다." +
                " 실제 블록=$block"
        )
            .that(block)
            .containsMatch("""applyPageSettingsToCurrentPage\(""")

        assertWithMessage(
            "applyPageSettingsToCurrentPage 호출이 basePageSettings 인자로 displayedPageSettings" +
                " 를 동반하지 않는다 — base 미동반이면 D5⒜ 의 조립 세대 대조가 성립하지 않는다." +
                " 실제 블록=$block"
        )
            .that(block)
            .containsMatch("""basePageSettings\s*=\s*displayedPageSettings""")
    }

    /** G-D — `currentPageSettings` StateFlow collect 신설 확인. */
    @Test
    fun currentPageSettingsIsCollected() {
        assertWithMessage(
            "EditorScreen 소스에 editorViewModel.currentPageSettings.collectAsState() 결선이" +
                " 없다 — LAYOUT 탭 표시가 SSoT StateFlow 를 구독하지 않는다"
        )
            .that(editorScreenSource)
            .containsMatch("""editorViewModel\.currentPageSettings\.collectAsState\(\)""")
    }

    /**
     * G-E — `displayedPageSettings` 선언 형태 고정. 평문 `val` 대입이어야 한다(`by` 위임 대입
     * 금지) — 위임 프로퍼티로 바뀌면 콜백 클로저가 호출 시점의 최신 값을 직독하게 되어 D5⒜ 의
     * base 대조가 공허해진다(R1).
     */
    @Test
    fun displayedPageSettingsIsPlainValAssignment() {
        assertWithMessage(
            "displayedPageSettings 가 `val displayedPageSettings =" +
                " currentPageSettingsState.pageSettings` 평문 대입 형태로 존재하지 않는다 — `by`" +
                " 위임 등으로 바뀌면 컴포지션 동결이 깨져 D5⒜ base 대조가 무력화된다"
        )
            .that(editorScreenSource)
            .containsMatch(
                """val\s+displayedPageSettings\s*=\s*currentPageSettingsState\.pageSettings"""
            )
    }

    /**
     * G-F — `EditorCommand.ApplyPageSettings` 조립이 EditorScreen 에서 완전히 사라졌다.
     * 대상 산출뿐 아니라 명령 조립 자체가 EditorViewModel 헬퍼로 이동했음을 측정한다(명령
     * dispatch SSoT keystone). 다른 `EditorCommand` 조립(`ApplyTextFormat` 등)은 범위 밖이라
     * 이 단정에 걸리지 않는다.
     */
    @Test
    fun applyPageSettingsCommandIsNoLongerAssembledInEditorScreen() {
        val matches = Regex("""EditorCommand\.ApplyPageSettings""").findAll(editorScreenSource).toList()
        assertWithMessage(
            "EditorScreen.kt 에 EditorCommand.ApplyPageSettings 조립이 남아 있다 — 명령 dispatch" +
                " SSoT 는 EditorViewModel.applyPageSettingsToCurrentPage 헬퍼 하나여야 한다." +
                " 매치=${matches.map { it.range }}"
        ).that(matches).isEmpty()
    }

    /**
     * G-G — 직전 owner 보유 state 가 `rememberSaveable(stateSaver = PageIdSaver)` 로 선언돼
     * 있다(D6 구현 불변 ② — saveable 강등 금지). `remember` 로 강등되면 config change /
     * process death 에 복원된 명시 CUSTOM 의도가 첫 컴포지션에서 owner 전환으로 오판정돼
     * 파생값에 덮인다(219 재발).
     */
    @Test
    fun lastMarginSeedOwnerIsSaveableWithPageIdSaver() {
        assertWithMessage(
            "EditorScreen 소스에 rememberSaveable(stateSaver = PageIdSaver) 결선이 없다 — 직전" +
                " owner 보유 state 가 saveable 이 아니면 D6 구현 불변 ②가 깨진다"
        )
            .that(editorScreenSource)
            .containsMatch("""rememberSaveable\(stateSaver\s*=\s*PageIdSaver\)""")
    }

    /**
     * G-H — 재-seed 발화 [LaunchedEffect] 의 키가 `currentPage.ownerPageId` **단독**이다(D6
     * 구현 불변 ① — 컴포지션 동결 래퍼 전체를 키로 두면 같은 페이지 안 여백 mm 편집이 effect 를
     * 재시작시켜 219 결함이 재발한다).
     */
    @Test
    fun reseedEffectKeyIsOwnerPageIdAlone() {
        assertWithMessage(
            "EditorScreen 소스에 LaunchedEffect(currentPage.ownerPageId) 결선이 없다 — 재-seed" +
                " effect 의 키가 ownerPageId 단독이 아니면 같은 페이지 안 값 변화로도 effect 가" +
                " 재시작해 명시 CUSTOM 의도가 파생 판정에 덮인다"
        )
            .that(editorScreenSource)
            .containsMatch("""LaunchedEffect\(currentPage\.ownerPageId\)""")
    }

    /**
     * G-I — 그 [LaunchedEffect] 블록 안에서 실제로 `shouldReseedMarginPreset(` 을 호출한다(판정
     * 우회 금지). 게이트가 키 형태(G-H)만 고정하고 호출 여부는 확인하지 않으면, 판정 없이
     * 무조건 재-seed 하는 형태로 퇴행해도 G-H 는 여전히 GREEN 이다.
     *
     * 블록 추출은 `seedBlocks()` 와 동일한 종결자 관용구(`\n    }`, 4칸 들여쓰기 닫는 중괄호)로
     * 봉인한다 — 고정 문자 수 창은 effect 본문 길이가 늘거나 줄면 호출 지점을 창 밖으로 흘리거나
     * 근거 없이 자른다.
     *
     * 호출 인자 형태(`lastMarginSeedOwnerPageId, currentPage.ownerPageId`)와 직전 owner 갱신문
     * (`lastMarginSeedOwnerPageId = currentPage.ownerPageId`)도 함께 고정한다 — 인자만 바꿔
     * 판정을 항상 false 로 퇴행시키거나 갱신문을 삭제해도 호출 존재 단정만으로는 잡히지 않는다.
     */
    @Test
    fun reseedEffectBodyCallsPolicyFunction() {
        val marker = "LaunchedEffect(currentPage.ownerPageId)"
        val idx = editorScreenSource.indexOf(marker)
        assertWithMessage(
            "EditorScreen 소스에 LaunchedEffect(currentPage.ownerPageId) 결선이 없다 — 블록 본문을" +
                " 스캔할 기준점이 없다"
        ).that(idx).isAtLeast(0)

        val blockEnd = editorScreenSource.indexOf("\n    }", idx)
        assertWithMessage(
            "LaunchedEffect(currentPage.ownerPageId) 블록의 종결 지점(4칸 들여쓰기 닫는 중괄호)을" +
                " 찾지 못했다 — 블록 형태가 이탈했다"
        ).that(blockEnd).isAtLeast(0)

        val block = if (idx < 0 || blockEnd < 0) "" else editorScreenSource.substring(idx, blockEnd)

        assertWithMessage(
            "LaunchedEffect(currentPage.ownerPageId) 블록 안에 shouldReseedMarginPreset( 호출이" +
                " 없다 — 판정 함수를 우회하고 무조건 재-seed 하면 219 재발 방지가 무력화된다." +
                " 실제 블록=$block"
        )
            .that(block)
            .containsMatch("""shouldReseedMarginPreset\(""")

        assertWithMessage(
            "LaunchedEffect(currentPage.ownerPageId) 블록 안에서 shouldReseedMarginPreset 호출" +
                " 인자가 (lastMarginSeedOwnerPageId, currentPage.ownerPageId) 형태가 아니다 —" +
                " 인자를 바꿔 판정을 항상 false 로 퇴행시켜도 다른 단정은 GREEN 을 유지한다." +
                " 실제 블록=$block"
        )
            .that(block)
            .containsMatch(
                """shouldReseedMarginPreset\(\s*lastMarginSeedOwnerPageId\s*,\s*""" +
                    """currentPage\.ownerPageId\s*\)"""
            )

        assertWithMessage(
            "LaunchedEffect(currentPage.ownerPageId) 블록 안에서" +
                " lastMarginSeedOwnerPageId = currentPage.ownerPageId 갱신문이 없다 — D6 의" +
                " '직전 owner 갱신' 이 삭제되는 퇴행을 이 게이트가 놓친다. 실제 블록=$block"
        )
            .that(block)
            .containsMatch(
                """lastMarginSeedOwnerPageId\s*=\s*currentPage\.ownerPageId"""
            )
    }

    private companion object {
        private const val EDITOR_SCREEN_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorScreen.kt"
    }
}
