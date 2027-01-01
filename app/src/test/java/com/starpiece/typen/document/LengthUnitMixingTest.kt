package com.starpiece.typen.document

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSourceLocation
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import org.jetbrains.kotlin.config.Services
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * 단위가 다른 길이를 섞은 코드는 컴파일되지 않는다 — 견본을 Kotlin 컴파일러로 실제로 컴파일해 본다.
 *
 * 견본은 테스트 자원 `length-samples/` 의 `*.kt.txt` 다. `bad-` 견본은 틀린 줄 끝에 `// EXPECT-ERROR: <낱말>` 을 적는다 — 그
 * 줄에 낱말을 담은 ERROR 진단이 있어야 하고, 표지 없는 줄에 ERROR 가 있으면 안 된다. 그래서 클래스 경로 누락처럼 견본과 무관한
 * 이유로 컴파일이 실패하면(표지 없는 줄의 미해결 참조 등) 통과로 세지 않는다. `good-` 견본은 ERROR 없이 컴파일되어야 한다 — 같은
 * 틀이 올바른 코드를 받는다는 대조다.
 *
 * 진단 문면은 컴파일러 판마다 바뀔 수 있어 문면 전체가 아니라 종류를 가르는 낱말로만 단언한다.
 *
 * 컴파일러는 테스트 JVM 안에서 돌며 IntelliJ 플랫폼의 시스템 속성(`idea.io.use.nio2` 등)을 남긴다. 테스트 JVM 은 여러 테스트 클래스를
 * 이어 돌므로 컴파일마다 시스템 속성을 되돌린다.
 */
class LengthUnitMixingTest {

    private class Diagnostic(val line: Int?, val message: String)

    private val samples: List<Pair<String, String>> by lazy {
        val index = requireNotNull(javaClass.classLoader?.getResource(SAMPLE_DIR)) { "견본 폴더가 없다: $SAMPLE_DIR" }
        File(index.toURI()).listFiles { f -> f.name.endsWith(SAMPLE_SUFFIX) }!!
            .sortedBy { it.name }
            .map { it.name.removeSuffix(SAMPLE_SUFFIX) to it.readText() }
    }

    @Test
    fun `sample set has both mixing samples and a control sample`() {
        assertThat(samples.map { it.first }.filter { it.startsWith("bad-") }).isNotEmpty()
        assertThat(samples.map { it.first }.filter { it.startsWith("good-") }).isNotEmpty()
    }

    @Test
    fun `every mixing sample fails on its marked lines with the expected kind`() {
        for ((name, source) in samples.filter { it.first.startsWith("bad-") }) {
            val expected = source.lines().mapIndexedNotNull { i, line ->
                MARKER.find(line)?.let { (i + 1) to it.groupValues[1].trim().lowercase() }
            }.toMap()
            assertWithMessage("$name: 표지가 없다").that(expected).isNotEmpty()

            val (exit, errors) = compile(name, source)

            assertWithMessage("$name: 종료").that(exit).isEqualTo(ExitCode.COMPILATION_ERROR)
            for ((line, word) in expected) {
                assertWithMessage("$name:$line 에 '$word' 진단이 없다 — 받은 ERROR: ${errors.map { "${it.line}: ${it.message}" }}")
                    .that(errors.any { it.line == line && it.message.lowercase().contains(word) }).isTrue()
            }
            val stray = errors.filter { it.line !in expected.keys }
            assertWithMessage("$name: 표지 없는 줄의 ERROR").that(stray.map { "${it.line}: ${it.message}" }).isEmpty()
        }
    }

    @Test
    fun `control samples compile without errors`() {
        for ((name, source) in samples.filter { it.first.startsWith("good-") }) {
            val (exit, errors) = compile(name, source)
            assertWithMessage("$name: ERROR").that(errors.map { "${it.line}: ${it.message}" }).isEmpty()
            assertWithMessage("$name: 종료").that(exit).isEqualTo(ExitCode.OK)
        }
    }

    private fun compile(name: String, source: String): Pair<ExitCode, List<Diagnostic>> {
        val savedProperties = System.getProperties().stringPropertyNames().associateWith { System.getProperty(it) }
        val dir = Files.createTempDirectory("length-sample").toFile()
        try {
            val file = File(dir, "$name.kt").apply { writeText(source) }
            val errors = ArrayList<Diagnostic>()
            val collector = object : MessageCollector {
                override fun clear() = errors.clear()
                override fun hasErrors() = errors.isNotEmpty()
                override fun report(severity: CompilerMessageSeverity, message: String, location: CompilerMessageSourceLocation?) {
                    if (severity.isError) errors += Diagnostic(location?.line, message)
                }
            }
            val arguments = K2JVMCompilerArguments().apply {
                freeArgs = listOf(file.absolutePath)
                classpath = System.getProperty("java.class.path")
                destination = File(dir, "out").absolutePath
                noStdlib = true
                noReflect = true
                jvmTarget = "11"
            }
            return K2JVMCompiler().exec(collector, Services.EMPTY, arguments) to errors
        } finally {
            dir.deleteRecursively()
            for (key in System.getProperties().stringPropertyNames() - savedProperties.keys) System.clearProperty(key)
            for ((key, value) in savedProperties) if (System.getProperty(key) != value) System.setProperty(key, value)
        }
    }

    private companion object {
        const val SAMPLE_DIR = "length-samples"
        const val SAMPLE_SUFFIX = ".kt.txt"
        val MARKER = Regex("""//\s*EXPECT-ERROR:\s*(.+)$""")
    }
}
