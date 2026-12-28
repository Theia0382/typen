package com.starpiece.typen.architecture

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** 견본 앱([SampleCode])으로 선언의 종류와 이름 잇기를 본다. */
class CodeModelReaderTest {

    private val code = SampleCode.model

    private fun kindOf(name: String): DeclarationKind? = code.declarationOf(name)?.kind

    private fun referencesOf(path: String): Set<Reference> = code.files.single { it.path == path }.references

    @Test
    fun `클래스의 종류를 메타데이터로 가린다`() {
        assertThat(kindOf("doc.model.Note")).isEqualTo(DeclarationKind.CLASS)
        assertThat(kindOf("doc.model.NoteId")).isEqualTo(DeclarationKind.VALUE_CLASS)
        assertThat(kindOf("doc.layout.Measure")).isEqualTo(DeclarationKind.DATA_CLASS)
        assertThat(kindOf("beta.BetaPort")).isEqualTo(DeclarationKind.INTERFACE)
        assertThat(kindOf("beta.BetaState")).isEqualTo(DeclarationKind.SEALED)
        assertThat(kindOf("beta.BetaFailure")).isEqualTo(DeclarationKind.EXCEPTION)
        assertThat(kindOf("beta.domain.BetaDeepFailure")).isEqualTo(DeclarationKind.EXCEPTION)
        assertThat(kindOf("beta.domain.BetaColor")).isEqualTo(DeclarationKind.ENUM)
        assertThat(kindOf("beta.domain.BetaNone")).isEqualTo(DeclarationKind.DATA_OBJECT)
        assertThat(kindOf("beta.domain.BetaMarker")).isEqualTo(DeclarationKind.ANNOTATION)
        assertThat(kindOf("beta.domain.BetaRecordSerializer")).isEqualTo(DeclarationKind.SERIALIZER_OBJECT)
        assertThat(kindOf("beta.BetaTools")).isEqualTo(DeclarationKind.OBJECT_WITH_FUNCTIONS)
        assertThat(kindOf("beta.BetaDefault")).isEqualTo(DeclarationKind.OBJECT_WITH_FUNCTIONS)
        assertThat(kindOf("beta.BetaLimits")).isEqualTo(DeclarationKind.CONSTANT_OBJECT)
    }

    @Test
    fun `최상위 함수 · 속성 · 타입 별칭의 종류를 가린다`() {
        assertThat(kindOf("alpha.domain.double")).isEqualTo(DeclarationKind.FUNCTION)
        assertThat(kindOf("alpha.domain.triple")).isEqualTo(DeclarationKind.FUNCTION)
        assertThat(kindOf("alpha.domain.scaled")).isEqualTo(DeclarationKind.FUNCTION)
        assertThat(kindOf("alpha.domain.half")).isEqualTo(DeclarationKind.COMPUTED_PROPERTY)
        assertThat(kindOf("alpha.domain.ORIGIN")).isEqualTo(DeclarationKind.CONSTANT)
        assertThat(kindOf("alpha.domain.STEP")).isEqualTo(DeclarationKind.CONSTANT)
        assertThat(kindOf("alpha.adapter.screen.AlphaBadge")).isEqualTo(DeclarationKind.COMPOSABLE)
        assertThat(kindOf("beta.domain.BetaRecords")).isEqualTo(DeclarationKind.TYPE_ALIAS)
        assertThat(code.declarationOf("alpha.domain.local")?.isPrivate).isTrue()
    }

    @Test
    fun `최상위 함수 · 속성의 인라인 여부를 읽는다`() {
        assertThat(code.declarationOf("alpha.domain.doubledInline")?.isInline).isTrue()
        assertThat(code.declarationOf("alpha.domain.halfInline")?.isInline).isTrue()
        assertThat(code.declarationOf("alpha.domain.tripledInline")?.let { it.isInline && it.isPrivate }).isTrue()
        assertThat(code.declarationOf("alpha.domain.double")?.isInline).isFalse()
    }

    @Test
    fun `import 없이 추론된 타입도 클래스에서 찾는다`() {
        val note = referencesOf("alpha/application/AlphaReader.kt").filter { it.target == "doc.model.Note" }
        assertThat(note.map { it.source }).containsExactly(ReferenceSource.CLASS_FILE)
        assertThat(note.single().targetFile).isEqualTo("doc/model/Note.kt")
    }

    @Test
    fun `JVM 이름을 Kotlin 이름으로 잇는다 - 속성의 getter · 값 타입의 해시 · 기본 인자`() {
        val targets = referencesOf("alpha/domain/AlphaCalc.kt").filter { it.source == ReferenceSource.CLASS_FILE }.map { it.target }
        assertThat(targets).containsAtLeast("alpha.domain.half", "alpha.domain.scaled", "alpha.domain.ORIGIN")
    }

    @Test
    fun `인라인 본문을 옮긴 클래스와 호출 가능 참조도 그 파일의 참조로 푼다`() {
        val targets = referencesOf("alpha/domain/AlphaCalc.kt").filter { it.source == ReferenceSource.CLASS_FILE }.map { it.target }
        assertThat(targets).contains("alpha.domain.double")
        assertThat(code.unresolved.filter { it.startsWith("alpha/domain/AlphaCalc.kt") }).isEmpty()
    }

    @Test
    fun `const val 은 클래스에 흔적이 없고 import 로만 보인다`() {
        val tools = referencesOf("alpha/adapter/screen/AlphaLimits.kt").filter { it.target == "beta.BetaTools" && it.exact }
        assertThat(tools.map { it.source }).containsExactly(ReferenceSource.IMPORT)
    }

    @Test
    fun `object 의 중첩 타입을 쓰는 클래스의 참조는 object 자체를 가리키지 않는다`() {
        val tools = referencesOf("alpha/adapter/screen/AlphaLimits.kt")
            .filter { it.target == "beta.BetaTools" && it.source == ReferenceSource.CLASS_FILE }
        assertThat(tools.map { it.exact }).containsExactly(false)
    }

    @Test
    fun `값 타입만 쓰면 클래스에 흔적이 없고 import 로만 보인다`() {
        val value = referencesOf("alpha/domain/AlphaCalc.kt").filter { it.target == "beta.BetaValue" }
        assertThat(value.map { it.source }).containsExactly(ReferenceSource.IMPORT)
    }

    @Test
    fun `같은 파일 안의 참조는 담지 않는다`() {
        val targets = referencesOf("alpha/domain/AlphaMath.kt").map { it.target }
        assertThat(targets).containsNoneOf("alpha.domain.double", "alpha.domain.local", "alpha.domain.triple")
    }

    @Test
    fun `바깥 이름은 바깥 클래스로 줄인다`() {
        val targets = referencesOf("beta/application/BetaPainter.kt").filter { it.targetFile == null }.map { it.target }
        assertThat(targets).contains("android.graphics.Paint")
    }

    @Test
    fun `선언이 있는 파일은 클래스가 있다`() {
        assertThat(code.files.filter { it.declaresCode && !it.hasClasses }).isEmpty()
        assertThat(code.unresolved).isEmpty()
    }
}
