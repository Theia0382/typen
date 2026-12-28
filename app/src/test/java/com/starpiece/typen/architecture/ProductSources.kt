package com.starpiece.typen.architecture

import com.starpiece.typen.sourcegate.stripKotlinComments
import java.io.File

/**
 * 소스 폴더에서 [basePackage] 아래의 Kotlin 소스를 읽는다.
 *
 * 파일의 경로는 폴더 안의 자리가 아니라 소스가 선언한 패키지와 파일 이름으로 만든다 — 클래스 파일이 적는 것과 같은 열쇠다.
 *
 * @param basePackage 앱 패키지(`com.starpiece.typen`). 이 패키지 밖의 파일은 읽지 않는다
 * @param roots 소스 폴더
 */
internal class ProductSources(private val basePackage: String, private val roots: List<File>) {

    /** 읽은 소스 파일 — 경로 순서. 같은 경로가 두 번 나오면 실패한다. */
    fun files(): List<SourceFile> {
        val files = roots.flatMap { root -> root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
            .mapNotNull { read(it) }
            .sortedBy { it.path }
        val duplicates = files.groupBy { it.path }.filterValues { it.size > 1 }.keys
        check(duplicates.isEmpty()) { "같은 패키지 · 이름의 소스 파일이 둘 이상이다: $duplicates" }
        return files
    }

    private fun read(file: File): SourceFile? {
        val code = stripKotlinComments(file.readText())
        val packageName = PACKAGE.find(code)?.groupValues?.get(1).orEmpty()
        val relative = when {
            packageName == basePackage -> ""
            packageName.startsWith("$basePackage.") -> packageName.removePrefix("$basePackage.")
            else -> return null
        }
        val path = if (relative.isEmpty()) file.name else relative.replace('.', '/') + "/" + file.name
        val imports = IMPORT.findAll(code).filter { it.groups[2] == null }.map { it.groupValues[1] }.toList()
        val body = code.lineSequence().filterNot { HEADER_LINE.matches(it) }.joinToString("\n")
        return SourceFile(path, imports, DECLARATION.containsMatchIn(body))
    }

    private companion object {
        val PACKAGE = Regex("""(?m)^\s*package\s+([\w.]+)""")

        /** `import a.b.C`, `import a.b.C as D` — 별표 import(2번 묶음)는 이름을 모르므로 쓰지 않는다. */
        val IMPORT = Regex("""(?m)^\s*import\s+([\w.]+?)(\.\*)?(?:\s+as\s+\w+)?\s*$""")

        val HEADER_LINE = Regex("""\s*(?:package|import)\s.*""")
        val DECLARATION = Regex("""\b(?:class|interface|object|fun|val|var|typealias)\b""")
    }
}

/**
 * 소스 파일 하나에서 읽은 것.
 *
 * @property path 앱 패키지 아래의 경로
 * @property imports import 한 이름 — 별칭을 붙인 import 는 원래 이름이고, 별표 import 는 뺀다
 * @property declaresCode 패키지 · import 문 밖에 선언이 있는가
 */
internal class SourceFile(val path: String, val imports: List<String>, val declaresCode: Boolean)
