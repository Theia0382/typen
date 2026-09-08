package com.starpiece.docunote.presentation.compose.screens.components

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * `AnchoredContextMenuPopup` 골격과 그 두 호출부(`TextContextMenu` / `SelectedElementContextMenu`)의
 * `dismissOnClickOutside` 결선 소스 드리프트 게이트.
 *
 * # 왜 소스 텍스트 게이트인가
 *
 * 골격은 non-focusable 로 고정되므로(editor Spec §18.7), 소거 권한이 앱 상태(텍스트 선택)와 밖
 * tap(element) 중 어느 쪽에 있는지는 오직 `dismissOnClickOutside` 인자값이 결정한다. 단위 테스트는
 * 호출부가 [AnchoredContextMenuPopup] 을 직접 호스팅하므로 이 값이 리터럴 상수로 굳어 있어도
 * 컴파일·실행 모두 통과한다 — 값 자체의 회귀는 어느 오라클도 실관측하지 못한다. 값이 조용히
 * 뒤바뀌면(텍스트가 `true` 로, element 가 `false` 로) 포커스 탈취는 막히지만 밖 tap 이 텍스트 메뉴만
 * 지우고 선택 하이라이트는 남기는 불일치가 생기거나, element 밖 첫 탭 pass-through 처분(실기기
 * 판정면)이 조용히 뒤집힌다. 이 공백을 소스 텍스트의 구조적 정규식으로 메운다(선례
 * `EditorFocusWiringSourceGateTest` — 호출 블록 추출 후 `containsMatch`).
 *
 * 골격 자신도 같은 게이트에 넣는다 — 골격이 파라미터를 무시하고 `dismissOnClickOutside = true` 를
 * 하드코딩하도록 회귀하면 flags 관측 게이트([TextContextMenuPopupFlagsGuardTest])는 `focusable`
 * 축만 보므로 GREEN 을 유지하지만, 호출부 인자만 보는 이 게이트의 골격 행은 여전히 `false` 리터럴이
 * 실제로 프레임워크에 전달되는지까지는 보지 못한다 — 그래서 골격 행은 "파라미터 pass-through" 형태
 * (`dismissOnClickOutside = dismissOnClickOutside`)를 구조적으로 요구해, 값을 무시하고 상수로 굳히는
 * 회귀를 매칭 실패로 드러낸다.
 *
 * # 오라클 성격
 *
 * "결선이 정해진 리터럴/파라미터를 인자로 넘기는가" 만 재고 런타임 동작은 재지 않는다(그건
 * [TextContextMenuPopupFlagsGuardTest] 및 실기기 소관).
 */
class ContextMenuPopupDismissPolicySourceGateTest {

    private val skeletonSource: String by lazy { File(SKELETON_SOURCE_PATH).readText() }
    private val textMenuSource: String by lazy { File(TEXT_MENU_SOURCE_PATH).readText() }
    private val elementMenuSource: String by lazy { File(ELEMENT_MENU_SOURCE_PATH).readText() }

    /** 텍스트 컨텍스트 메뉴는 소거 권한을 앱 상태(selection)에 전적으로 위임한다 — 밖 tap 이 메뉴
     *  자체를 닫지 않는다. */
    @Test
    fun textContextMenuPassesDismissOnClickOutsideFalse() {
        val block = Regex("""AnchoredContextMenuPopup\(([\s\S]{0,400}?)\n {4}\)""")
            .find(textMenuSource)
            ?.groupValues?.get(1)
        assertWithMessage(
            "TextContextMenu.kt 소스에서 AnchoredContextMenuPopup( 호출 블록을 찾지 못했다 — 결선이" +
                " 제거됐거나 형태가 이탈했다"
        ).that(block).isNotNull()

        assertWithMessage(
            "TextContextMenu 의 AnchoredContextMenuPopup 호출이 dismissOnClickOutside = false 를" +
                " 넘기지 않는다 — 값이 true 로 바뀌면 밖 tap 한 번이 메뉴만 지우고 선택 하이라이트는" +
                " 남겨 사용자 규칙(메뉴 없이 하이라이트만 잔존 금지)이 깨진다 — 실제 블록=$block"
        )
            .that(block)
            .containsMatch("""dismissOnClickOutside\s*=\s*false""")
    }

    /** 선택 element 컨텍스트 메뉴는 밖 tap 이 메뉴를 닫는 현행 동작을 보존한다. */
    @Test
    fun selectedElementContextMenuPassesDismissOnClickOutsideTrue() {
        val block = Regex("""AnchoredContextMenuPopup\(([\s\S]{0,400}?)\n {4}\)""")
            .find(elementMenuSource)
            ?.groupValues?.get(1)
        assertWithMessage(
            "SelectedElementContextMenu.kt 소스에서 AnchoredContextMenuPopup( 호출 블록을 찾지" +
                " 못했다 — 결선이 제거됐거나 형태가 이탈했다"
        ).that(block).isNotNull()

        assertWithMessage(
            "SelectedElementContextMenu 의 AnchoredContextMenuPopup 호출이" +
                " dismissOnClickOutside = true 를 넘기지 않는다 — 값이 false 로 바뀌면 현행 element" +
                " 밖 tap 소거 동작이 조용히 사라진다 — 실제 블록=$block"
        )
            .that(block)
            .containsMatch("""dismissOnClickOutside\s*=\s*true""")
    }

    /** 골격은 non-focusable 로 고정되며, dismissOnClickOutside 는 호출부 값을 그대로 전달만 한다
     *  (상수로 굳히지 않는다). */
    @Test
    fun skeletonFixesNonFocusableAndPassesThroughDismissPolicy() {
        val block = Regex("""PopupProperties\(([\s\S]{0,200}?)\n {8}\)""")
            .find(skeletonSource)
            ?.groupValues?.get(1)
        assertWithMessage(
            "AnchoredContextMenuPopup.kt 소스에서 PopupProperties( 호출 블록을 찾지 못했다 — 결선이" +
                " 제거됐거나 형태가 이탈했다"
        ).that(block).isNotNull()

        assertWithMessage(
            "골격의 PopupProperties 가 focusable = false 를 고정하지 않는다 — popup 이 window" +
                " focus·IME 타깃을 탈취할 수 있다(editor Spec §18.7 위반) — 실제 블록=$block"
        )
            .that(block)
            .containsMatch("""focusable\s*=\s*false""")

        assertWithMessage(
            "골격의 PopupProperties 가 dismissOnClickOutside 파라미터를 그대로 전달하지 않는다 —" +
                " 상수로 굳으면 호출부(텍스트/element)의 분기가 조용히 무력화된다 — 실제 블록=$block"
        )
            .that(block)
            .containsMatch("""dismissOnClickOutside\s*=\s*dismissOnClickOutside""")
    }

    private companion object {
        private const val SKELETON_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/components/AnchoredContextMenuPopup.kt"
        private const val TEXT_MENU_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/components/TextContextMenu.kt"
        private const val ELEMENT_MENU_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/components/SelectedElementContextMenu.kt"
    }
}
