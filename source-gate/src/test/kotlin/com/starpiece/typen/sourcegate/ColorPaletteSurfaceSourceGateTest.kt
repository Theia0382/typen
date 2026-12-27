package com.starpiece.typen.sourcegate

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * 색상 팔레트의 모달 창 이관·claim 배선의 **결선 좌표** 소스 드리프트 게이트 — 값·동작은
 * 실호스팅 가드(`ColorPalettePopupFlagsGuardTest` · `ColorPaletteSelectorTest` ·
 * `ImeSessionColorSurfaceGuardTest`)가 재고, 이 게이트는 그 값이 실제로 프레임워크·다음
 * 홉에 전달되는지만 구조적 정규식으로 pin 한다(`ImeSessionWiringSourceGateTest` 동형).
 */
class ColorPaletteSurfaceSourceGateTest {

    private val popupSource: String by lazy { sourceOf(POPUP_SOURCE_PATH) }
    private val selectorSource: String by lazy { sourceOf(SELECTOR_SOURCE_PATH) }
    private val customPickerSource: String by lazy { sourceOf(CUSTOM_PICKER_SOURCE_PATH) }
    private val paletteModalWindowSource: String by lazy { sourceOf(PALETTE_MODAL_WINDOW_SOURCE_PATH) }
    private val homeTabSource: String by lazy { sourceOf(HOME_TAB_SOURCE_PATH) }
    private val drawTabSource: String by lazy { sourceOf(DRAW_TAB_SOURCE_PATH) }
    private val insertTabSource: String by lazy { sourceOf(INSERT_TAB_SOURCE_PATH) }
    private val hsvColorFieldSource: String by lazy { sourceOf(HSV_COLOR_FIELD_SOURCE_PATH) }
    private val toolbarPanelSource: String by lazy { sourceOf(TOOLBAR_PANEL_SOURCE_PATH) }
    private val editorScreenSource: String by lazy { sourceOf(EDITOR_SCREEN_SOURCE_PATH) }
    private val editorScreenHostSource: String by lazy { sourceOf(EDITOR_SCREEN_HOST_SOURCE_PATH) }

    /**
     * 앱 패키지 아래 경로 [path] 의 main 소스 — 어느 모듈에 있는지와 무관하다. 주석 행은 지운다: KDoc 이 결선을 예로 적어 두면
     * 호출 블록 추출이 실제 호출보다 그 예를 먼저 찾아, 코드가 바뀌어도 통과한다.
     */
    private fun sourceOf(path: String): String =
        RepositorySources.repository.run { mainKotlin().single { packagePathOf(it) == path }.readText().stripCommentLines() }

    /**
     * (a) 팔레트 창의 골격 `ModalCardWindow` 가 `DialogProperties(usePlatformDefaultWidth = false,
     * decorFitsSystemWindows = false, dismissOnClickOutside = false)` 를 채택하는 유일한 창
     * 속성 지정점이고(창 속성 일곱 — dim 끔 · 전이 0 · `ADJUST_NOTHING` · `fitInsetsTypes` ·
     * 창 크기 `MATCH_PARENT × MATCH_PARENT` · gravity `TOP | START` · 시스템 바 배경 그리기
     * (`FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS`) — 은 `configureModalCardWindow` 한 곳이 공개
     * `Window` API 로 건다), 이 파일 비주석 행에
     * `Popup(`/`PopupProperties(`/`SideEffect` 가 없고 `Dialog(` 호출이 1회뿐이며, 두 카드
     * 콘텐츠 파일 + `RecentColorRow` + `ColorPaletteSelector` + 스포이드 카드(`EyedropperCard`) 어디에도
     * `Popup(`/`DropdownMenu(`/`Dialog(`/`PopupProperties(`/`DialogProperties(` 호출이 없다 —
     * 카드는 창을 만들지 않는다(창은 `PaletteModalWindow` 가 쓰는 골격 `ModalCardWindow` 한 곳뿐이다).
     */
    @Test
    fun paletteModalWindowIsTheSoleWindowPropertySite() {
        val block = DIALOG_PROPERTIES_REGEX.find(paletteModalWindowSource)?.groupValues?.get(1)
        assertWithMessage(
            "ModalCardWindow.kt 소스에서 DialogProperties( 호출 블록을 찾지 못했다 — 결선이" +
                " 제거됐거나 형태가 이탈했다"
        ).that(block).isNotNull()

        assertWithMessage(
            "ModalCardWindow 의 DialogProperties 가 usePlatformDefaultWidth = false 를 채택하지" +
                " 않는다 — 콘텐츠가 플랫폼 기본 폭으로 좁아진다 — 실제 블록=$block"
        ).that(block).containsMatch("""usePlatformDefaultWidth\s*=\s*false""")
        assertWithMessage(
            "ModalCardWindow 의 DialogProperties 가 decorFitsSystemWindows = false 를 채택하지" +
                " 않는다 — 창 frame 이 화면 전체로 넓어지지 않아 fitInsetsTypes 조정을 건너뛰지" +
                " 못한다 — 실제 블록=$block"
        ).that(block).containsMatch("""decorFitsSystemWindows\s*=\s*false""")
        assertWithMessage(
            "ModalCardWindow 의 DialogProperties 가 dismissOnClickOutside = false 를 채택하지" +
                " 않는다 — 창 자신의 바깥 클릭 판정이 루트 pointerInput 판정과 겹친다 — 실제" +
                " 블록=$block"
        ).that(block).containsMatch("""dismissOnClickOutside\s*=\s*false""")

        assertWithMessage("ModalCardWindow.kt 비주석 행에 Popup( 호출이 남아 있다")
            .that(paletteModalWindowSource).doesNotContainMatch("""(?<![A-Za-z0-9_])Popup\(""")
        assertWithMessage("ModalCardWindow.kt 비주석 행에 PopupProperties( 호출이 남아 있다")
            .that(paletteModalWindowSource).doesNotContain("PopupProperties(")
        assertWithMessage(
            "ModalCardWindow.kt 비주석 행에 SideEffect 가 남아 있다 — 창 속성은 재구성마다" +
                " 다시 걸면 안 된다(DisposableEffect 로 1회)"
        ).that(paletteModalWindowSource).doesNotContain("SideEffect")
        val dialogCallCount = Regex("""(?<![A-Za-z0-9_])Dialog\(""").findAll(paletteModalWindowSource).count()
        assertWithMessage(
            "ModalCardWindow.kt 비주석 행의 Dialog( 호출이 1회가 아니다(실측=$dialogCallCount)"
        ).that(dialogCallCount).isEqualTo(1)

        assertWithMessage("ModalCardWindow.kt 에 FLAG_DIM_BEHIND 해제가 없다")
            .that(paletteModalWindowSource).contains("FLAG_DIM_BEHIND")
        assertWithMessage("ModalCardWindow.kt 에 SOFT_INPUT_ADJUST_NOTHING 이 없다")
            .that(paletteModalWindowSource).contains("SOFT_INPUT_ADJUST_NOTHING")
        assertWithMessage("ModalCardWindow.kt 에 fitInsetsTypes 지정이 없다")
            .that(paletteModalWindowSource).contains("fitInsetsTypes")
        assertWithMessage(
            "ModalCardWindow.kt 비주석 행에 setLayout(MATCH_PARENT, MATCH_PARENT) 호출이 없다" +
                " — 창 크기를 화면 전체로 고정하지 않는다"
        ).that(paletteModalWindowSource).containsMatch(
            """setLayout\(\s*[\w.]*MATCH_PARENT\s*,\s*[\w.]*MATCH_PARENT\s*\)"""
        )
        assertWithMessage("ModalCardWindow.kt 비주석 행에 setGravity( 호출이 없다")
            .that(paletteModalWindowSource).containsMatch("""setGravity\(""")
        assertWithMessage(
            "ModalCardWindow.kt 에 창 전이 0 지정(setWindowAnimations(0) 또는" +
                " windowAnimations = 0)이 없다"
        ).that(paletteModalWindowSource).containsMatch("""setWindowAnimations\(0\)|windowAnimations\s*=\s*0""")

        val universe = listOf(
            POPUP_SOURCE_PATH to popupSource,
            CUSTOM_PICKER_SOURCE_PATH to customPickerSource,
            RECENT_COLOR_ROW_SOURCE_PATH to sourceOf(RECENT_COLOR_ROW_SOURCE_PATH),
            SELECTOR_SOURCE_PATH to selectorSource,
            EYEDROPPER_CARD_SOURCE_PATH to sourceOf(EYEDROPPER_CARD_SOURCE_PATH),
        )
        universe.forEach { (path, source) ->
            val matches = FORBIDDEN_WINDOW_CALL_REGEX.findAll(source)
                .map { it.value }
                .toList()
            assertWithMessage(
                "$path 소스에 Popup(/DropdownMenu(/Dialog(/PopupProperties(/DialogProperties(" +
                    " 호출이 있다 — 카드 콘텐츠·셀렉터는 창을 만들지 않는다(창은" +
                    " ModalCardWindow.kt 한 곳) — 실측=$matches"
            ).that(matches).isEmpty()
        }

        assertWithMessage(
            "ModalCardWindow.kt 비주석 행에 addFlags(…FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS) 호출이" +
                " 없다 — 창 관리자가 이 창을 상태바·내비게이션 바 배경 창으로 잡을 때마다 그 바를" +
                " 불투명으로 바꾸는 것을 막는 플래그가 없다"
        ).that(paletteModalWindowSource).containsMatch(
            """addFlags\(\s*[\w.]*FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS\s*\)"""
        )
    }

    /** (b) `ColorPaletteSelector` 소스에 `BackHandler(` 호출이 없다 — `Back` 은 모달 창이 직접 받는다. */
    @Test
    fun colorPaletteSelectorHasNoBackHandler() {
        assertWithMessage(
            "ColorPaletteSelector.kt 소스에 BackHandler( 호출이 남아 있다 — Back 은 이제 " +
                "PaletteModalWindow 가 창 자체에서 받으므로(activity dispatcher 비경유), 셀렉터가" +
                " 별도로 Back 을 소비하면 안 된다"
        )
            .that(selectorSource)
            .doesNotContainMatch("""BackHandler\(""")
    }

    /**
     * (c) HOME·DRAW·INSERT(×3) 의 `ColorPaletteSelector(` 호출 5곳 전부가
     * `onFocusClaimChanged = onFocusClaimChanged` 를 관통한다 — `ColorPaletteSelector` 의
     * 이 파라미터는 단독 호스팅 계약 테스트를 위해 기본값 `{}` 를 갖는다. 그래서 호출부가
     * 인자를 빠뜨려도 **컴파일이 막아주지 않고**, 그 표면의 색상 팔레트 모달 창만 조용히
     * claim 을 올리지 못한 채 문서 세션을 끊지 못한다(침묵 단선). 컴파일러가 잡지 못하는 이 누락을
     * 잡는 것이 이 게이트의 존재 이유이므로, 기본값을 지우지 않는 한 삭제해선 안 된다.
     */
    @Test
    fun allFiveColorPaletteSelectorCallSitesPassThroughFocusClaimChanged() {
        val callSites = listOf(
            "HomeTab.kt" to extractColorPaletteSelectorBlocks(homeTabSource),
            "DrawTab.kt" to extractColorPaletteSelectorBlocks(drawTabSource),
            "InsertTab.kt" to extractColorPaletteSelectorBlocks(insertTabSource),
        )

        val totalBlocks = callSites.sumOf { it.second.size }
        assertWithMessage(
            "ColorPaletteSelector( 호출 블록이 HOME(1)+DRAW(1)+INSERT(3) = 5곳이어야 하는데" +
                " 실측 $totalBlocks 곳이다 — 호출부가 늘거나 줄었다. 파일별 실측=" +
                callSites.map { (name, blocks) -> "$name=${blocks.size}" }
        ).that(totalBlocks).isEqualTo(5)

        callSites.forEach { (fileName, blocks) ->
            blocks.forEachIndexed { i, block ->
                assertWithMessage(
                    "$fileName 의 ColorPaletteSelector( 호출 [$i] 이" +
                        " onFocusClaimChanged = onFocusClaimChanged 를 관통하지 않는다 — 실제 블록=$block"
                ).that(block).containsMatch("""onFocusClaimChanged\s*=\s*onFocusClaimChanged""")
            }
        }
    }

    /**
     * (d) `HexColorField` 소스에 `.editableFocusClaim(` 결선이 없고(별도 focus 창 안이라
     * 문서 재획득과 경쟁하지 않는다), `PaletteModalWindow` 의 골격 `ModalCardWindow` 가 `EditableFocusClaimHold(` 로
     * 컴포지션 수명 양보를 쥔다.
     */
    @Test
    fun hexColorFieldHasNoOwnClaimAndPaletteModalWindowHoldsCompositionLifecycleClaim() {
        val block = extractHexColorFieldBlock()

        assertWithMessage(
            "HsvColorField.kt 소스의 HexColorField 블록에 .editableFocusClaim( 결선이 남아 있다" +
                " — 별도 focus 창 안이라 이 필드 자신은 양보를 발화하지 않아야 한다. 실제 블록=$block"
        )
            .that(block)
            .doesNotContainMatch("""\.editableFocusClaim\(""")

        assertWithMessage(
            "ModalCardWindow.kt 소스에서 EditableFocusClaimHold( 호출을 찾지 못했다 — 모달 창이" +
                " 컴포지션에 존재하는 동안 양보 1을 쥐지 못하면 열린 동안 문서 IME 세션이 끝나지 않는다"
        )
            .that(paletteModalWindowSource)
            .containsMatch("""EditableFocusClaimHold\(""")
    }

    /**
     * (g) 최근 사용 색 값·콜백이 팔레트 호출 5곳(HOME·DRAW·INSERT×3) + `ToolbarPanel` 의
     * HOME·DRAW·INSERT 3탭 호출 + `InsertTab` 의 `ImageBorderSection(` 호출 + `EditorScreen`
     * 의 `ToolbarPanel(` 호출 + `EditorScreenHost` 의 결선까지 전 홉을 관통한다 — 각 파라미터가
     * 기본값을 갖는 홉마다 컴파일이 누락을 막아주지 않으므로, 관통을 구조적으로 pin 한다.
     */
    @Test
    fun recentColorValueAndCallbackPassThroughAllHops() {
        val selectorCallSites = listOf(
            "HomeTab.kt" to extractColorPaletteSelectorBlocks(homeTabSource),
            "DrawTab.kt" to extractColorPaletteSelectorBlocks(drawTabSource),
            "InsertTab.kt" to extractColorPaletteSelectorBlocks(insertTabSource),
        )
        // 호출 수 자체를 먼저 고정한다 — 추출 결과가 비면 아래 순회가 아무것도 검사하지 않고 통과한다.
        val totalBlocks = selectorCallSites.sumOf { it.second.size }
        assertWithMessage(
            "ColorPaletteSelector( 호출 블록이 HOME(1)+DRAW(1)+INSERT(3) = 5곳이어야 하는데" +
                " 실측 $totalBlocks 곳이다 — 파일별 실측=" +
                selectorCallSites.map { (name, blocks) -> "$name=${blocks.size}" }
        ).that(totalBlocks).isEqualTo(5)

        selectorCallSites.forEach { (fileName, blocks) ->
            blocks.forEachIndexed { i, block ->
                assertWithMessage(
                    "$fileName 의 ColorPaletteSelector( 호출 [$i] 이" +
                        " recentColors = recentColors 를 관통하지 않는다 — 실제 블록=$block"
                ).that(block).containsMatch(RECENT_COLORS_PASS_THROUGH)
                assertWithMessage(
                    "$fileName 의 ColorPaletteSelector( 호출 [$i] 이" +
                        " onRecentColorUsed = onRecentColorUsed 를 관통하지 않는다 — 실제 블록=$block"
                ).that(block).containsMatch(RECENT_COLOR_USED_PASS_THROUGH)
            }
        }

        listOf("HomeTab(", "DrawTab(", "InsertTab(").forEach { callPrefix ->
            val block = extractCallBlock(toolbarPanelSource, callPrefix)
            assertWithMessage(
                "ToolbarPanel.kt 의 $callPrefix 호출이 recentColors = recentColors 를 관통하지" +
                    " 않는다 — 실제 블록=$block"
            ).that(block).containsMatch(RECENT_COLORS_PASS_THROUGH)
            assertWithMessage(
                "ToolbarPanel.kt 의 $callPrefix 호출이 onRecentColorUsed = onRecentColorUsed 를" +
                    " 관통하지 않는다 — 실제 블록=$block"
            ).that(block).containsMatch(RECENT_COLOR_USED_PASS_THROUGH)
        }

        val imageBorderBlock = extractCallBlock(insertTabSource, "ImageBorderSection(")
        assertWithMessage(
            "InsertTab.kt 의 ImageBorderSection( 호출이 recentColors = recentColors 를 관통하지" +
                " 않는다 — 실제 블록=$imageBorderBlock"
        ).that(imageBorderBlock).containsMatch(RECENT_COLORS_PASS_THROUGH)
        assertWithMessage(
            "InsertTab.kt 의 ImageBorderSection( 호출이 onRecentColorUsed = onRecentColorUsed 를" +
                " 관통하지 않는다 — 실제 블록=$imageBorderBlock"
        ).that(imageBorderBlock).containsMatch(RECENT_COLOR_USED_PASS_THROUGH)

        val editorScreenToolbarPanelBlock = extractCallBlock(editorScreenSource, "ToolbarPanel(")
        assertWithMessage(
            "EditorScreen.kt 의 ToolbarPanel( 호출이 recentColors = recentColors 를 관통하지" +
                " 않는다 (블록 길이=${editorScreenToolbarPanelBlock.length})"
        ).that(editorScreenToolbarPanelBlock).containsMatch(RECENT_COLORS_PASS_THROUGH)
        assertWithMessage(
            "EditorScreen.kt 의 ToolbarPanel( 호출이 onRecentColorUsed = onRecentColorUsed 를" +
                " 관통하지 않는다 (블록 길이=${editorScreenToolbarPanelBlock.length})"
        ).that(editorScreenToolbarPanelBlock).containsMatch(RECENT_COLOR_USED_PASS_THROUGH)

        assertWithMessage(
            "EditorScreenHost.kt 소스에서 onRecentColorUsed = recentColorController::record" +
                " 결선을 찾지 못했다"
        ).that(editorScreenHostSource).containsMatch(HOST_RECORD_WIRING)
    }

    /**
     * (i) 스포이드용 효과 없는 문서 그림 provider 가 편집 캔버스 → 편집 화면 → `ToolbarPanel` →
     * HOME · DRAW · INSERT 3탭 → `InsertTab` 의 `ImageBorderSection(` → 팔레트 호출 5곳까지 전 홉을
     * 관통한다 — 각 홉 파라미터가 기본값(`null`)을 가지므로 한 홉이 빠져도 컴파일되고 그 표면에만
     * "스포이드" 항목이 사라진다. 관통을 구조적으로 pin 한다(실행 증거는 편집 캔버스 등록 가드와
     * 실기기 항목 — 이 게이트는 보조 등급이다).
     */
    @Test
    fun documentColorSnapshotProviderPassesThroughAllHops() {
        val selectorCallSites = listOf(
            "HomeTab.kt" to extractColorPaletteSelectorBlocks(homeTabSource),
            "DrawTab.kt" to extractColorPaletteSelectorBlocks(drawTabSource),
            "InsertTab.kt" to extractColorPaletteSelectorBlocks(insertTabSource),
        )
        val totalBlocks = selectorCallSites.sumOf { it.second.size }
        assertWithMessage(
            "ColorPaletteSelector( 호출 블록이 5곳이어야 하는데 실측 $totalBlocks 곳이다 — 파일별 실측=" +
                selectorCallSites.map { (name, blocks) -> "$name=${blocks.size}" }
        ).that(totalBlocks).isEqualTo(5)
        selectorCallSites.forEach { (fileName, blocks) ->
            blocks.forEachIndexed { i, block ->
                assertWithMessage(
                    "$fileName 의 ColorPaletteSelector( 호출 [$i] 이" +
                        " documentColorSnapshotProvider = documentColorSnapshotProvider 를 관통하지 않는다 — 실제 블록=$block"
                ).that(block).containsMatch(SNAPSHOT_PROVIDER_PASS_THROUGH)
            }
        }

        listOf("HomeTab(", "DrawTab(", "InsertTab(").forEach { callPrefix ->
            val block = extractCallBlock(toolbarPanelSource, callPrefix)
            assertWithMessage(
                "ToolbarPanel.kt 의 $callPrefix 호출이 documentColorSnapshotProvider 를 관통하지 않는다 — 실제 블록=$block"
            ).that(block).containsMatch(SNAPSHOT_PROVIDER_PASS_THROUGH)
        }

        val imageBorderBlock = extractCallBlock(insertTabSource, "ImageBorderSection(")
        assertWithMessage(
            "InsertTab.kt 의 ImageBorderSection( 호출이 documentColorSnapshotProvider 를 관통하지 않는다 — 실제 블록=$imageBorderBlock"
        ).that(imageBorderBlock).containsMatch(SNAPSHOT_PROVIDER_PASS_THROUGH)

        val editorScreenToolbarPanelBlock = extractCallBlock(editorScreenSource, "ToolbarPanel(")
        assertWithMessage(
            "EditorScreen.kt 의 ToolbarPanel( 호출이 documentColorSnapshotProvider 를 관통하지 않는다" +
                " (블록 길이=${editorScreenToolbarPanelBlock.length})"
        ).that(editorScreenToolbarPanelBlock).containsMatch(SNAPSHOT_PROVIDER_PASS_THROUGH)

        val editorScreenCanvasBlock = extractCallBlock(editorScreenSource, "EditorCanvas(")
        assertWithMessage(
            "EditorScreen.kt 의 EditorCanvas( 호출이 뷰포트 콜백 묶음(canvasViewportCallbacks)을 넘기지 않는다" +
                " (블록 길이=${editorScreenCanvasBlock.length})"
        ).that(editorScreenCanvasBlock).containsMatch("""viewportCallbacks\s*=\s*canvasViewportCallbacks""")
        val viewportCallbacksBlock = extractCallBlock(editorScreenSource, "ViewportCallbacks(")
        assertWithMessage(
            "EditorScreen.kt 의 뷰포트 콜백 묶음(ViewportCallbacks()이 onDocumentColorSnapshotProviderChanged 로 받은 provider 를" +
                " documentColorSnapshotProvider 상태에 쓰지 않는다" +
                " (블록 길이=${viewportCallbacksBlock.length})"
        ).that(viewportCallbacksBlock).containsMatch(SNAPSHOT_PROVIDER_REGISTRATION)
    }

    /**
     * (h) `HexColorField` 블록이 `TextFieldState` 기반 결선(`TextFieldState` · `inputTransformation`
     * 출현, 레거시 `onValueChange` · `OutlinedTextField(` 부재)임을 구조적으로 pin 한다 — 레거시
     * `mutableStateOf` 텍스트 상태 + `onValueChange` 로 되돌아가는 회귀는 값 산식만으로는 잡히지
     * 않는다(같은 값을 다른 API 경로로 낼 수 있다).
     */
    @Test
    fun hexColorFieldUsesTextFieldStateWiring() {
        val block = extractHexColorFieldBlock()

        assertWithMessage("HexColorField 블록에 TextFieldState 결선이 없다 — 실제 블록=$block")
            .that(block).contains("TextFieldState")
        assertWithMessage("HexColorField 블록에 inputTransformation 결선이 없다 — 실제 블록=$block")
            .that(block).contains("inputTransformation")
        assertWithMessage("HexColorField 블록에 레거시 onValueChange 결선이 남아 있다 — 실제 블록=$block")
            .that(block).doesNotContain("onValueChange")
        assertWithMessage("HexColorField 블록에 레거시 OutlinedTextField( 호출이 남아 있다 — 실제 블록=$block")
            .that(block).doesNotContainMatch(OUTLINED_TEXT_FIELD_CALL_PATTERN)
    }

    /**
     * (f) 정규식 양성/음성 자기 대조 — 판정식이 실제로 매치 능력을 보유함을 리터럴로 직접
     * 확인한다(`ImeSessionWiringSourceGateTest` 의 자기 대조 형태와 동형).
     */
    @Test
    fun wiringRegexesMatchPositiveLiteralsAndRejectNegativeOnes() {
        // (a) 단일행·다중행 양성·음성 — ModalCardWindow.kt 의 실 형상은 다중행이다. 블록
        // 추출([DIALOG_PROPERTIES_REGEX])은 `DialogProperties(...)` 존재 자체만 재므로,
        // 값 판정은 추출된 블록에 각 값 정규식을 다시 먹여야 한다(판정 (a) 가 실제로 쓰는
        // 2단 구조와 동일).
        val singleLineBlock = DIALOG_PROPERTIES_REGEX.find(
            "properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false),"
        )?.groupValues?.get(1)
        assertThat(singleLineBlock).isNotNull()
        assertThat(Regex("""usePlatformDefaultWidth\s*=\s*false""").containsMatchIn(singleLineBlock!!)).isTrue()
        assertThat(Regex("""decorFitsSystemWindows\s*=\s*false""").containsMatchIn(singleLineBlock)).isTrue()
        assertThat(Regex("""dismissOnClickOutside\s*=\s*false""").containsMatchIn(singleLineBlock)).isTrue()

        val multiLineBlock = DIALOG_PROPERTIES_REGEX.find(
            "properties = DialogProperties(\n" +
                "    usePlatformDefaultWidth = false,\n" +
                "    decorFitsSystemWindows = false,\n" +
                "    dismissOnClickOutside = false,\n" +
                "),"
        )?.groupValues?.get(1)
        assertThat(multiLineBlock).isNotNull()
        assertThat(Regex("""decorFitsSystemWindows\s*=\s*false""").containsMatchIn(multiLineBlock!!)).isTrue()

        val negativeBlock = DIALOG_PROPERTIES_REGEX.find("properties = DialogProperties(usePlatformDefaultWidth = true),")
            ?.groupValues?.get(1)
        assertThat(negativeBlock).isNotNull()
        assertThat(Regex("""usePlatformDefaultWidth\s*=\s*false""").containsMatchIn(negativeBlock!!)).isFalse()

        // 주석 행을 지운 소스에서는 KDoc 의 예가 아니라 실제 호출의 블록을 잡는다
        val blockBelowKDoc = DIALOG_PROPERTIES_REGEX.find(
            ("/**\n * `DialogProperties(dismissOnClickOutside = false)` 로 만든다.\n */\n" +
                "properties = DialogProperties(dismissOnClickOutside = true),").stripCommentLines()
        )?.groupValues?.get(1)
        assertThat(blockBelowKDoc).isEqualTo("dismissOnClickOutside = true")

        // (a) 창 부재 판정 — 식별자 경계를 앞에 두어 ColorPalettePopup(/CustomColorPickerPopup(
        // 선언·호출은 오검출하지 않고, 주석 행은 제외한다. DialogProperties( 도 잡는다(부재
        // 판정이 검출해야 하는 대상 — Dialog( 만 걸리고 DialogProperties( 는 새지 않는지 함께 본다).
        assertThat(FORBIDDEN_WINDOW_CALL_REGEX.containsMatchIn("    Popup(")).isTrue()
        assertThat(FORBIDDEN_WINDOW_CALL_REGEX.containsMatchIn("    DropdownMenu(")).isTrue()
        assertThat(FORBIDDEN_WINDOW_CALL_REGEX.containsMatchIn("    Dialog(")).isTrue()
        assertThat(FORBIDDEN_WINDOW_CALL_REGEX.containsMatchIn("    DialogProperties(")).isTrue()
        assertThat(FORBIDDEN_WINDOW_CALL_REGEX.containsMatchIn("ColorPalettePopup(")).isFalse()
        assertThat(FORBIDDEN_WINDOW_CALL_REGEX.containsMatchIn("CustomColorPickerPopup(")).isFalse()
        assertThat(
            " * Popup( 을 두지 않는다".stripCommentLines().let(FORBIDDEN_WINDOW_CALL_REGEX::containsMatchIn)
        ).isFalse()

        // (b)
        assertThat(Regex("""BackHandler\(""").containsMatchIn("BackHandler(enabled = expanded) { expanded = false }"))
            .isTrue()
        assertThat(Regex("""BackHandler\(""").containsMatchIn("val paletteMode by remember { mutableStateOf<PaletteModalMode?>(null) }"))
            .isFalse()

        // (c)
        val claimRegex = Regex("""onFocusClaimChanged\s*=\s*onFocusClaimChanged""")
        assertThat(claimRegex.containsMatchIn("onFocusClaimChanged = onFocusClaimChanged,")).isTrue()
        assertThat(claimRegex.containsMatchIn("onFocusClaimChanged = {},")).isFalse()

        // (d) — 필드 자체 claim 부재 판정과 골격의 컴포지션 수명 claim 판정.
        val editableFocusClaimRegex = Regex("""\.editableFocusClaim\(""")
        assertThat(editableFocusClaimRegex.containsMatchIn(".editableFocusClaim(onFocusClaimChanged)")).isTrue()
        assertThat(editableFocusClaimRegex.containsMatchIn(".onFocusChanged { }")).isFalse()
        val claimHoldRegex = Regex("""EditableFocusClaimHold\(""")
        assertThat(claimHoldRegex.containsMatchIn("EditableFocusClaimHold(onFocusClaimChanged)")).isTrue()
        assertThat(claimHoldRegex.containsMatchIn("editableFocusClaim(onFocusClaimChanged)")).isFalse()

        // (g) — 관통 판정은 같은 이름의 인자 전달만 잡고, 기본값·빈 람다·다른 값 전달은 잡지 않는다.
        val recentColorsRegex = Regex(RECENT_COLORS_PASS_THROUGH)
        assertThat(recentColorsRegex.containsMatchIn("recentColors = recentColors,")).isTrue()
        assertThat(recentColorsRegex.containsMatchIn("recentColors = emptyList(),")).isFalse()
        assertThat(recentColorsRegex.containsMatchIn("recentColors: List<Int> = emptyList(),")).isFalse()
        val recentColorUsedRegex = Regex(RECENT_COLOR_USED_PASS_THROUGH)
        assertThat(recentColorUsedRegex.containsMatchIn("onRecentColorUsed = onRecentColorUsed,")).isTrue()
        assertThat(recentColorUsedRegex.containsMatchIn("onRecentColorUsed = {},")).isFalse()
        val hostRecordRegex = Regex(HOST_RECORD_WIRING)
        assertThat(hostRecordRegex.containsMatchIn("onRecentColorUsed = recentColorController::record,")).isTrue()
        assertThat(hostRecordRegex.containsMatchIn("onRecentColorUsed = {},")).isFalse()

        // (h) — 식별자 경계 정규식은 실 호출("OutlinedTextField(")은 잡되, 그 이름을 접두어로
        // 갖는 다른 선언("OutlinedTextFieldDefaults.DecorationBox(")은 비매치여야 한다.
        val outlinedTextFieldCallRegex = Regex(OUTLINED_TEXT_FIELD_CALL_PATTERN)
        assertThat(outlinedTextFieldCallRegex.containsMatchIn("    OutlinedTextField(")).isTrue()
        assertThat(outlinedTextFieldCallRegex.containsMatchIn("OutlinedTextFieldDefaults.DecorationBox(")).isFalse()
    }

    /**
     * `ColorPaletteSelector(` 의 모든 출현을 괄호 깊이 계수로 블록 추출한다 — 5곳의 들여쓰기가
     * 서로 달라([InsertTab.kt] 최상위 8칸 · 조건부 분기 12칸/16칸) 고정 길이 창 정규식으로는
     * 잡히지 않는다.
     */
    private fun extractColorPaletteSelectorBlocks(source: String): List<String> {
        val blocks = mutableListOf<String>()
        var searchFrom = 0
        while (true) {
            val start = source.indexOf("ColorPaletteSelector(", searchFrom)
            if (start < 0) break
            blocks += extractBalancedBlockFrom(source, start, "ColorPaletteSelector".length)
            searchFrom = start + "ColorPaletteSelector".length
        }
        return blocks
    }

    /**
     * `callPrefix`(예: `"ToolbarPanel("`, 여는 괄호까지 포함)로 시작하는 첫 호출을 괄호 깊이
     * 계수로 블록 추출한다. 호출을 정확히 1개만 기대한다 — 후보가 여럿인 소스는 개별 호출부가
     * 각자의 `indexOf` 오프셋으로 특정해야 한다.
     */
    private fun extractCallBlock(source: String, callPrefix: String): String {
        val start = source.indexOf(callPrefix)
        assertWithMessage(
            "소스에서 $callPrefix 호출을 찾지 못했다 — 결선이 제거됐거나 형태가 이탈했다"
        ).that(start).isAtLeast(0)
        return extractBalancedBlockFrom(source, start, callPrefix.length - 1)
    }

    private fun extractBalancedBlockFrom(source: String, start: Int, openLength: Int): String {
        var depth = 0
        var index = start + openLength
        var blockEnd = -1
        while (index < source.length) {
            when (source[index]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) blockEnd = index
                }
            }
            if (blockEnd >= 0) break
            index++
        }
        assertWithMessage(
            "괄호 깊이가 0 으로 돌아오는 지점을 찾지 못했다(불균형 또는 파일 끝까지 닫히지 않음)" +
                " — start=$start"
        ).that(blockEnd).isAtLeast(0)
        return source.substring(start, blockEnd + 1)
    }

    /**
     * `internal fun HexColorField(` 선언부터 함수 본문이 끝나는(중괄호 깊이 0 복귀) 지점까지를
     * 잘라낸다 — 같은 파일의 `HsvColorField` 본문과 섞이지 않게 한다. 파라미터 목록에 빈 람다
     * 기본값(`… = {}`)이 들어오면 선언 뒤 첫 `{` 를 곧장 본문 시작으로 보는 판정은 그 빈 `{}` 를
     * 본문으로 오인한다 — 그 형상이 다시 생겨도 무너지지 않도록 괄호 깊이 계수로 파라미터 목록을
     * 먼저 건너뛴 뒤에야 진짜 본문 여는 중괄호를 찾는다.
     */
    private fun extractHexColorFieldBlock(): String {
        val declIndex = hsvColorFieldSource.indexOf("internal fun HexColorField(")
        assertWithMessage(
            "HsvColorField.kt 소스에서 internal fun HexColorField( 선언을 찾지 못했다"
        ).that(declIndex).isAtLeast(0)
        val parenStart = hsvColorFieldSource.indexOf('(', declIndex)
        val parenEnd = extractBalancedBlockFrom(hsvColorFieldSource, parenStart, 0).length + parenStart - 1
        val braceStart = hsvColorFieldSource.indexOf('{', parenEnd)
        assertWithMessage(
            "HsvColorField.kt 소스에서 HexColorField 함수 본문의 여는 중괄호를 찾지 못했다" +
                "(파라미터 목록 끝=$parenEnd)"
        ).that(braceStart).isAtLeast(0)

        var depth = 0
        var index = braceStart
        var blockEnd = -1
        while (index < hsvColorFieldSource.length) {
            when (hsvColorFieldSource[index]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) blockEnd = index
                }
            }
            if (blockEnd >= 0) break
            index++
        }
        assertWithMessage(
            "HsvColorField.kt 소스에서 HexColorField 함수 본문의 닫는 중괄호를 찾지 못했다"
        ).that(blockEnd).isAtLeast(0)
        return hsvColorFieldSource.substring(braceStart, blockEnd + 1)
    }

    private companion object {
        private const val POPUP_SOURCE_PATH =
            "presentation/compose/toolbar/ColorPalettePopup.kt"
        private const val SELECTOR_SOURCE_PATH =
            "presentation/compose/toolbar/ColorPaletteSelector.kt"
        private const val CUSTOM_PICKER_SOURCE_PATH =
            "presentation/compose/toolbar/CustomColorPickerPopup.kt"
        private const val EYEDROPPER_CARD_SOURCE_PATH =
            "presentation/compose/toolbar/EyedropperCard.kt"
        // 창 속성 지정점 · 양보 보유는 팔레트 창이 쓰는 모달 창 골격(ModalCardWindow.kt) 한 곳이다.
        private const val PALETTE_MODAL_WINDOW_SOURCE_PATH =
            "core/ui/components/ModalCardWindow.kt"
        private const val HOME_TAB_SOURCE_PATH =
            "presentation/compose/toolbar/HomeTab.kt"
        private const val DRAW_TAB_SOURCE_PATH =
            "presentation/compose/toolbar/DrawTab.kt"
        private const val INSERT_TAB_SOURCE_PATH =
            "presentation/compose/toolbar/InsertTab.kt"
        /** 최근 사용 색 값 관통 — 같은 이름 인자를 그대로 넘기는 형상. */
        private const val RECENT_COLORS_PASS_THROUGH = """recentColors\s*=\s*recentColors"""

        /** 스포이드 그림 provider 관통 — 같은 이름 인자를 그대로 넘기는 형상. */
        private const val SNAPSHOT_PROVIDER_PASS_THROUGH =
            """documentColorSnapshotProvider\s*=\s*documentColorSnapshotProvider"""

        /**
         * 편집 화면의 편집 캔버스 등록 콜백 결선 — 받은 provider 를 `ToolbarPanel(` 로 넘기는 같은 이름 상태에
         * 쓰는 형상. 인자만 있고 상태에 쓰지 않는 콜백(`= {}`)은 다섯 표면의 항목을 모두 지우므로 통과시키지 않는다.
         */
        private const val SNAPSHOT_PROVIDER_REGISTRATION =
            """onDocumentColorSnapshotProviderChanged\s*=\s*\{\s*documentColorSnapshotProviderState\.value\s*=\s*it\s*\}"""

        /** 최근 사용 색 기록 콜백 관통 — 같은 이름 인자를 그대로 넘기는 형상. */
        private const val RECENT_COLOR_USED_PASS_THROUGH = """onRecentColorUsed\s*=\s*onRecentColorUsed"""

        /** 편집 화면 호스트의 기록 콜백 결선 — 앱 수명 보유자의 기록 함수 참조를 넘기는 형상. */
        private const val HOST_RECORD_WIRING = """onRecentColorUsed\s*=\s*recentColorController::record"""

        /**
         * 레거시 `OutlinedTextField(` 호출 부재 판정식 — 식별자 경계를 앞에 둬
         * `OutlinedTextFieldDefaults.DecorationBox(` 같은 다른 선언의 접두 일치를 걸러낸다
         * (`OutlinedTextField` 바로 뒤에 `(` 가 오는 형태만 잡는다 — `Defaults` 로 이어지는
         * 형태는 애초에 문자 자체가 달라 이 정규식이 아니라도 매치되지 않지만, 자기 대조로
         * 그 비매치를 직접 확인해 둔다).
         */
        private const val OUTLINED_TEXT_FIELD_CALL_PATTERN = """(?<![A-Za-z0-9_])OutlinedTextField\("""

        private const val HSV_COLOR_FIELD_SOURCE_PATH =
            "presentation/compose/toolbar/HsvColorField.kt"
        private const val RECENT_COLOR_ROW_SOURCE_PATH =
            "presentation/compose/toolbar/RecentColorRow.kt"
        private const val TOOLBAR_PANEL_SOURCE_PATH =
            "presentation/compose/toolbar/ToolbarPanel.kt"
        private const val EDITOR_SCREEN_SOURCE_PATH =
            "presentation/compose/screens/editor/EditorScreen.kt"
        private const val EDITOR_SCREEN_HOST_SOURCE_PATH =
            "presentation/compose/screens/editor/EditorScreenHost.kt"

        /**
         * `DialogProperties(` 블록 추출 — 중첩 괄호가 없는 전제(`DialogProperties` 의 인자에
         * 함수 호출이 없다)를 쓰는 이 판정식은 단일행·다중행 양 형상을 수용한다(문자 클래스
         * `[^()]` 가 개행도 포함하므로 `ModalCardWindow.kt` 의 실제 다중행 형상에도 매치된다).
         */
        private val DIALOG_PROPERTIES_REGEX = Regex("""DialogProperties\(([^()]{0,200}?)\)""")

        /**
         * 카드 콘텐츠·셀렉터 파일에 창을 만드는 호출이 없음을 재는 부재 판정식 — 식별자 경계
         * (`(?<![A-Za-z0-9_])`)를 앞에 둬 `ColorPalettePopup(`·`CustomColorPickerPopup(` 같은
         * 선언·호출을 오검출하지 않는다. [sourceOf] 가 주석 행을 지우므로 KDoc 산문 안의
         * 언급도 오검출하지 않는다.
         */
        private val FORBIDDEN_WINDOW_CALL_REGEX =
            Regex("""(?<![A-Za-z0-9_])(?:Popup|DropdownMenu|Dialog|PopupProperties|DialogProperties)\(""")

        /** 행머리 공백 뒤 별표 · 두 빗금 · 블록 주석 여는 표시로 시작하는 주석 행을 제거한다. */
        private fun String.stripCommentLines(): String =
            lineSequence().filterNot { line -> COMMENT_LINE_REGEX.containsMatchIn(line) }.joinToString("\n")

        private val COMMENT_LINE_REGEX = Regex("""^\s*(?:/?\*|//)""")
    }
}
