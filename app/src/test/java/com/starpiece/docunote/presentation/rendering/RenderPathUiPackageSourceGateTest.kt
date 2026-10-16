package com.starpiece.docunote.presentation.rendering

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.testing.stripKotlinComments
import org.junit.Test
import java.io.File

/**
 * 렌더 경로 → 앱 UI 패키지 의존 0 게이트 — 렌더 파이프라인 · sub-renderer 구현 · 매체 출력(PDF · 썸네일) · 레이아웃
 * 측정 코드가 화면 Compose 패키지(`com.starpiece.docunote.presentation.compose`)를 참조하지 않는가를 소스 구조로 본다.
 *
 * 렌더 경로는 편집 화면 · PDF 내보내기 · Library 썸네일이 함께 쓴다. 그 코드가 화면 레이어 패키지를 참조하면 PDF ·
 * 썸네일까지 화면 코드에 묶이고, 화면 쪽 정리가 출력 매체를 깨뜨릴 수 있다. 화면 레이어가 렌더 코드를 참조하는
 * 방향(UI → 렌더)만 허용한다.
 *
 * # 판정
 *
 * - 스캔 범위: `presentation/rendering`(하위 포함) · `presentation/handwriting` · `presentation/shape` · `presentation/image`
 *   · `presentation/export` · `presentation/library/thumbnail` · `presentation/layout`
 * - 주석을 걷은 소스([stripKotlinComments])에서 앱 UI 패키지 이름 `com.starpiece.docunote.presentation.compose.` 가 import
 *   줄에도, 코드 속 완전한 이름으로도 나오지 않는다. KDoc 이 화면 레이어를 링크로 가리키는 것은 의존이 아니라 세지 않는다
 * - Compose 라이브러리의 값 타입(`androidx.compose.ui.geometry` · `androidx.compose.ui.unit`)은 판정 대상이 아니다 — 앱 UI
 *   패키지가 아니고, 화면 매체 전용 표면(뷰포트 산출 · 입력 좌표)에서만 쓴다
 *
 * 스캔 범위가 비어 공허하게 통과하지 않도록 파일 수 하한과, 스캐너가 import 줄을 실제로 읽는다는 대조를 함께 단언한다.
 */
class RenderPathUiPackageSourceGateTest {

    private val sources: Map<String, String> by lazy {
        SCAN_ROOTS.flatMap { root ->
            File("$PRESENTATION_ROOT/$root").walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .map { it.invariantSeparatorsPath.removePrefix("$PRESENTATION_ROOT/") to stripKotlinComments(it.readText()) }
                .toList()
        }.toMap()
    }

    @Test
    fun `스캔 범위가 비어 있지 않다`() {
        assertWithMessage("렌더 경로 스캔 파일 수").that(sources.size).isAtLeast(MIN_SCANNED_FILES)
    }

    @Test
    fun `렌더 경로는 앱 UI 패키지를 참조하지 않는다`() {
        val violations = sources.flatMap { (path, code) ->
            UI_PACKAGE_REFERENCE.findAll(code).map { "$path: ${lineAt(code, it.range.first)}" }.toList()
        }
        assertWithMessage("렌더 경로의 앱 UI 패키지(presentation.compose) 참조 — UI → 렌더 방향만 허용한다")
            .that(violations).isEmpty()
    }

    @Test
    fun `대조 - 스캔이 렌더 경로의 presentation import 줄을 실제로 읽는다`() {
        val presentationImports = sources.values.sumOf { code -> PRESENTATION_IMPORT.findAll(code).count() }
        assertWithMessage("스캔한 소스의 presentation.layout · presentation.rendering import 줄 수 — 0 이면 스캐너가 import 줄을 읽지 못한 것이다")
            .that(presentationImports).isAtLeast(1)
    }

    @Test
    fun `대조 - 판정식은 import 줄과 코드 속 완전한 이름을 잡고 주석 · Compose 값 타입은 잡지 않는다`() {
        assertThat(UI_PACKAGE_REFERENCE.containsMatchIn("import com.starpiece.docunote.presentation.compose.screens.layers.Foo\n")).isTrue()
        assertThat(UI_PACKAGE_REFERENCE.containsMatchIn("import com.starpiece.docunote.presentation.compose.screens.layers.*\n")).isTrue()
        assertThat(UI_PACKAGE_REFERENCE.containsMatchIn("val x = com.starpiece.docunote.presentation.compose.screens.Bar()\n")).isTrue()
        assertThat(UI_PACKAGE_REFERENCE.containsMatchIn(stripKotlinComments("/** [com.starpiece.docunote.presentation.compose.screens.layers.Foo] */ val y = 1"))).isFalse()
        assertThat(UI_PACKAGE_REFERENCE.containsMatchIn(stripKotlinComments("// com.starpiece.docunote.presentation.compose.Foo\n"))).isFalse()
        assertThat(UI_PACKAGE_REFERENCE.containsMatchIn(stripKotlinComments("val z = 1 // com.starpiece.docunote.presentation.compose.Foo\n"))).isFalse()
        assertThat(UI_PACKAGE_REFERENCE.containsMatchIn("import androidx.compose.ui.geometry.Offset\n")).isFalse()
        assertThat(UI_PACKAGE_REFERENCE.containsMatchIn("import com.starpiece.docunote.presentation.composer.Foo\n")).isFalse()
    }

    private fun lineAt(code: String, index: Int): String {
        val start = code.lastIndexOf('\n', index) + 1
        val end = code.indexOf('\n', index).let { if (it < 0) code.length else it }
        return code.substring(start, end).trim()
    }

    private companion object {
        const val PRESENTATION_ROOT = "src/main/java/com/starpiece/docunote/presentation"

        val SCAN_ROOTS = listOf("rendering", "handwriting", "shape", "image", "export", "library/thumbnail", "layout")

        /** 스캔 파일 수 하한 — 실측(51)의 여유. 범위가 통째로 비는 공허 통과만 막는다. */
        const val MIN_SCANNED_FILES = 45

        /** 앱 UI 패키지 이름 — import 줄과 코드 속 완전한 이름 모두(주석은 판정 전에 걷는다). */
        val UI_PACKAGE_REFERENCE = Regex("""\bcom\.starpiece\.docunote\.presentation\.compose\.""")

        val PRESENTATION_IMPORT = Regex("""(?m)^import com\.starpiece\.docunote\.presentation\.(?:layout|rendering)\.""")
    }
}
