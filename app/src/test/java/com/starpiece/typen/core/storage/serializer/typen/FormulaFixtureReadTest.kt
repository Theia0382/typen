package com.starpiece.typen.core.storage.serializer.typen

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.formula.FormulaDisplay
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.TextAlignment
import com.starpiece.typen.core.storage.serializer.OpenMode
import com.starpiece.typen.core.storage.testing.testTypenSerializer
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * 시험 문서 생성기(`tools/typen_testdoc.py --set formula`)가 쓴 4.1 수식 문서 둘(인라인 · 블록)을 앱의 Import 검사 · 표준
 * 읽기로 연다.
 *
 * 생성기는 앱 직렬화기와 별개의 writer 라, 두 쪽 wire 가 어긋나면 실기기 검증 전에 여기서 드러난다. 기대값은 생성기의 배치
 * (머리 주석)에서 손으로 센 리터럴이다 — 인라인 문서는 단락 48 개 · 수식 run 113 개, 블록 문서는 단락 27 개 · 블록 수식
 * 문단 6 개(블록 수식 문단은 run 하나 — I-PA4 를 앱 생성자가 검사한다), 모두 결과 없음.
 */
class FormulaFixtureReadTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun fixtureFile(name: String = "formula-inline.typen"): File {
        val bytes = requireNotNull(javaClass.classLoader?.getResourceAsStream("typen-formula/$name")) {
            "시험 입력이 없습니다: typen-formula/$name"
        }.use { it.readBytes() }
        return temp.newFile(name).apply { writeBytes(bytes) }
    }

    @Test
    fun `생성기의 수식 문서는 Import 검사를 통과하고 표준 읽기로 수식 run 을 그대로 연다`() {
        val file = fixtureFile()
        DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(file)

        testTypenSerializer().open(file, OpenMode.EDIT).use { opened ->
            val paragraphs = (opened.document.pages.single() as PermanentPage).flow.paragraphs
            val runs = paragraphs.flatMap { it.runs }
            val formulas = runs.mapNotNull { it.formula }

            assertThat(paragraphs).hasSize(48)
            assertThat(formulas).hasSize(113)
            assertThat(formulas.first().source).isEqualTo("pi r^2")
            assertThat(formulas.map { it.display }.toSet()).containsExactly(FormulaDisplay.INLINE)
            assertThat(formulas.all { it.layout == null }).isTrue()
            assertThat(paragraphs[4].runs.mapNotNull { it.formula?.source }).containsExactly("frac(a,", "undefinedfn(x)").inOrder()
            assertThat(paragraphs[3].format.alignment).isEqualTo(TextAlignment.JUSTIFY)

            val textWithObjectChar = paragraphs[6].runs.filter { Run.FORMULA_CHAR in it.text }
            assertThat(textWithObjectChar).hasSize(1)
            assertThat(textWithObjectChar.single().formula).isNull()
        }
    }

    @Test
    fun `생성기의 블록 수식 문서는 Import 검사를 통과하고 블록 수식 문단을 그대로 연다`() {
        val file = fixtureFile("formula-block.typen")
        DefaultTypenImportInspector(DefaultFormatDetector(), ContainerCodecs()).inspect(file)

        testTypenSerializer().open(file, OpenMode.EDIT).use { opened ->
            val paragraphs = (opened.document.pages.single() as PermanentPage).flow.paragraphs
            val blockIndices = paragraphs.indices.filter { i -> paragraphs[i].runs.any { it.formula?.display == FormulaDisplay.BLOCK } }

            assertThat(paragraphs).hasSize(27)
            assertThat(blockIndices).containsExactly(2, 4, 6, 7, 9, 25).inOrder()
            blockIndices.forEach { i ->
                assertThat(paragraphs[i].runs).hasSize(1)
                assertThat(paragraphs[i].format.alignment).isEqualTo(TextAlignment.CENTER)
                assertThat(paragraphs[i].format.firstLineIndent).isEqualTo(0L)
            }
            assertThat(paragraphs[2].runs.single().formula!!.source).isEqualTo("sum_(i=1)^n i = frac(n(n+1), 2)")
            assertThat(paragraphs[5].runs.mapNotNull { it.formula?.display }).containsExactly(FormulaDisplay.INLINE)
            assertThat(paragraphs.flatMap { it.runs }.mapNotNull { it.formula }.all { it.layout == null }).isTrue()
        }
    }
}
