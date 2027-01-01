package com.starpiece.typen.di

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.sourcegate.stripKotlinComments
import org.junit.Test
import java.io.File

/**
 * 수식 결선의 소스 게이트 — 기본값이 있는 결선이 빠져도 컴파일 · 기동이 성공하는 자리를 고정한다.
 *
 * 1. 편집 엔진(`EditorEngineImpl`)의 `formulaTypesetter` 는 기본값이 엔진 없는 조판기라, DI 가 넘기지 않으면 글자 크기 서식의
 *    수식 재조판이 조용히 "결과 없음" 이 된다 — DI 블록이 `formulaTypesetter = get()` 을 넘긴다.
 * 2. 조판 포트가 typst 어댑터로 등록된다.
 * 3. 편집 화면 열기 · 복구 읽기가 첫 레이아웃 전에 결과를 채우고(ADR-0287), 열기 뒤 엔진을 선적재한다.
 * 4. 연 뒤 단계(수식 채움 등)가 실패하면 열기 · 복구 읽기 모두 연 문서(본문 저장소)를 닫는다 — 실패 결과에는 연 문서가 실리지
 *    않아 다른 자리가 닫지 않는다.
 * 5. 편집 ViewModel 의 `fragmentLayoutFill` 은 기본값이 항등이라, DI 가 넘기지 않으면 붙여넣기 준비가 결과 없는 수식을 채우지
 *    않아 붙여 넣은 수식이 자리 표지로 남는다 — DI 블록이 조각 결과 채움을 넘긴다.
 */
class FormulaWiringSourceGateTest {

    // 주석을 걷고 읽는다 — KDoc 이 결선 문면을 예시로 적어도 실제 코드로 오인하지 않는다.
    private fun source(path: String): String = stripKotlinComments(File(path).readText())

    @Test
    fun `DI 의 편집 엔진 블록이 조판 포트 조회를 넘긴다`() {
        val block = EDITOR_ENGINE_BLOCK.find(source(VIEW_MODEL_MODULE))?.groupValues?.get(1)
        assertWithMessage("ViewModelModule 소스에서 EditorEngineImpl( 블록을 찾지 못했다").that(block).isNotNull()
        assertWithMessage("편집 엔진의 formulaTypesetter 결선 — 실제 블록=$block").that(block).containsMatch(TYPESETTER_LOOKUP.pattern)
    }

    @Test
    fun `조판 포트는 typst 어댑터로 등록된다`() {
        assertThat(source(PRESENTATION_MODULE)).containsMatch(TYPESETTER_REGISTRATION.pattern)
    }

    @Test
    fun `편집 화면 열기 · 복구 읽기가 결과를 채우고 열기 뒤 엔진을 선적재한다`() {
        val host = source(EDITOR_SCREEN_HOST)
        assertWithMessage("열기의 채움").that(host).containsMatch(OPEN_FILL.pattern)
        assertWithMessage("복구 읽기의 채움").that(host).containsMatch(RECOVERY_FILL.pattern)
        assertWithMessage("엔진 선적재").that(host).containsMatch(WARM_UP.pattern)
    }

    @Test
    fun `열기 · 복구 읽기가 연 뒤 단계에서 실패하면 연 문서를 닫는다`() {
        assertWithMessage("실패 갈래에서 연 문서를 닫는 자리 수 — 열기 · 복구 읽기")
            .that(FAILURE_CLOSE.findAll(source(EDITOR_SCREEN_HOST)).count()).isEqualTo(2)
    }

    @Test
    fun `DI 의 편집 ViewModel 블록이 붙여넣기 조각 결과 채움을 넘긴다`() {
        val block = EDITOR_VIEW_MODEL_BLOCK.find(source(VIEW_MODEL_MODULE))?.groupValues?.get(1)
        assertWithMessage("ViewModelModule 소스에서 EditorViewModel( 블록을 찾지 못했다").that(block).isNotNull()
        assertWithMessage("편집 ViewModel 의 fragmentLayoutFill 결선 — 실제 블록=$block").that(block).containsMatch(FRAGMENT_FILL.pattern)
    }

    @Test
    fun `대조 - 판정식은 결선 형태를 잡고 퇴화 형태는 잡지 않는다`() {
        assertThat(FRAGMENT_FILL.containsMatchIn("fragmentLayoutFill = run {\n val ff = FlowFragmentLayoutFill(x)\n val fill = { f -> ff.fillInvalid(f, s) }")).isTrue()
        assertThat(FRAGMENT_FILL.containsMatchIn("residencyBudgetBytes = 1L,\n)")).isFalse()
        assertThat(FRAGMENT_FILL.containsMatchIn("fragmentLayoutFill = { it }")).isFalse()
        assertThat(TYPESETTER_LOOKUP.containsMatchIn("logger = get(),\n formulaTypesetter = get()")).isTrue()
        assertThat(TYPESETTER_LOOKUP.containsMatchIn("logger = get()\n")).isFalse()
        assertThat(TYPESETTER_LOOKUP.containsMatchIn("formulaTypesetter = UnavailableFormulaTypesetter")).isFalse()
        assertThat(OPEN_FILL.containsMatchIn("OpenedDocument(formulaOpenFill.fill(verified.document), verified.bodies)")).isTrue()
        assertThat(OPEN_FILL.containsMatchIn("LoadResult.Success(item, verified, ")).isFalse()
        assertThat(FAILURE_CLOSE.containsMatchIn("} catch (e: Throwable) {\n    pending?.close()")).isTrue()
        assertThat(FAILURE_CLOSE.containsMatchIn("} catch (e: Throwable) {\n    AndroidLogger.error(TAG, \"x\", e)")).isFalse()
    }

    private companion object {
        const val VIEW_MODEL_MODULE = "src/main/java/com/starpiece/typen/di/ViewModelModule.kt"
        const val PRESENTATION_MODULE = "src/main/java/com/starpiece/typen/di/PresentationModule.kt"
        const val EDITOR_SCREEN_HOST = "src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorScreenHost.kt"

        /** DI 의 `EditorEngineImpl(` 생성부터 닫는 괄호 줄까지. */
        val EDITOR_ENGINE_BLOCK = Regex("""EditorEngineImpl\(([\s\S]{0,400}?)\n\s*\)""")
        /** DI 의 `EditorViewModel(` 생성부터 `).also` 까지. */
        val EDITOR_VIEW_MODEL_BLOCK = Regex("""EditorViewModel\(([\s\S]{0,1500}?)\n\s*\)\.also""")
        val FRAGMENT_FILL = Regex("""fragmentLayoutFill\s*=[\s\S]{0,300}?FlowFragmentLayoutFill\([\s\S]{0,300}?\.fillInvalid\(""")
        val TYPESETTER_LOOKUP = Regex("""formulaTypesetter\s*=\s*get\(\s*\)""")
        val TYPESETTER_REGISTRATION = Regex("""single<FormulaTypesetter>\s*\{\s*TypstFormulaTypesetter\(""")
        val OPEN_FILL = Regex("""OpenedDocument\(\s*formulaOpenFill\.fill\(\s*verified\.document\s*\)\s*,\s*verified\.bodies\s*\)""")
        val RECOVERY_FILL = Regex("""OpenedDocument\(\s*formulaOpenFill\.fill\(\s*read\.document\s*\)\s*,\s*read\.bodies\s*\)""")
        val WARM_UP = Regex("""formulaOpenFill\.warmUp\(""")
        val FAILURE_CLOSE = Regex("""catch \(e: Throwable\) \{\s*pending\?\.close\(\)""")
    }
}
