package com.starpiece.typen.architecture

import java.io.File

/**
 * 이 저장소의 제품 코드와 그 배치표 — 구조 검사의 입력이다.
 *
 * 제품 소스 폴더 · 모듈 폴더 · 보고서 폴더는 빌드(`app/build.gradle.kts`)가 system property 로 넘긴다. 예외 목록과 루트로 갈
 * 이름은 테스트 리소스 `architecture/` 에 있다.
 */
internal class ProductCode {

    companion object {
        /** 읽은 제품 코드 — 테스트 클래스마다 다시 읽지 않는다. */
        val model: CodeModel by lazy {
            val roots = property("typen.architecture.sourceRoots").split(',').map(::File)
            CodeModelReader(
                TypenModuleLayout.BASE,
                ClassFiles.ofTestClasspath(TypenModuleLayout.BASE),
                ProductSources(TypenModuleLayout.BASE, roots),
                KotlinKinds(),
            ).read()
        }

        /**
         * 디버그 소스 폴더의 파일 — 제품 코드와 함께 읽어 디버그 파일이 제품의 선언을 가리키는 참조가 풀리게 하고, 디버그 파일만
         * 고른다. 디버그 소스가 없으면 다시 읽지 않는다.
         */
        val debugFiles: List<CodeFile> by lazy {
            val debugRoots = property("typen.architecture.debugSourceRoots").split(',').filter { it.isNotEmpty() }.map(::File)
            if (debugRoots.isEmpty()) return@lazy emptyList()
            val roots = property("typen.architecture.sourceRoots").split(',').map(::File) + debugRoots
            val debugPaths = ProductSources(TypenModuleLayout.BASE, debugRoots).files().map { it.path }.toSet()
            CodeModelReader(
                TypenModuleLayout.BASE,
                ClassFiles.ofTestClasspath(TypenModuleLayout.BASE),
                ProductSources(TypenModuleLayout.BASE, roots),
                KotlinKinds(),
            ).read().files.filter { it.path in debugPaths }
        }

        /** 루트로 갈 이름의 목록 줄. */
        val rootNameLines: List<String> by lazy { resourceLines("architecture/root-names.txt") }

        /** 이 저장소의 배치표. */
        val layout: ModuleLayout by lazy {
            val names = rootNameLines.filter { it.isNotBlank() }
                .map { RootName(it.substringBefore(": "), it.substringAfter(": ")) }.toSet()
            TypenModuleLayout(names).layout
        }

        /** 제품 모듈의 폴더. */
        val moduleDirs: List<File> by lazy { property("typen.architecture.moduleDirs").split(',').map(::File) }

        /** 구조 검사가 지금의 위반을 쓰는 폴더. */
        val reportDir: File by lazy { File(property("typen.architecture.reportDir")) }

        /** 규칙 [ruleId] 의 예외 목록 줄. 파일이 없으면 실패한다 — 이름이 틀린 목록이 빈 목록으로 읽히지 않게 한다. */
        fun exceptionLines(ruleId: String): List<String> = resourceLines("architecture/exceptions/$ruleId.txt")

        private fun resourceLines(path: String): List<String> {
            val stream = checkNotNull(ProductCode::class.java.classLoader.getResourceAsStream(path)) { "테스트 리소스 $path 가 없다" }
            return stream.bufferedReader().use { it.readLines() }
        }

        private fun property(name: String): String =
            checkNotNull(System.getProperty(name)) { "system property $name 이 없다 — Gradle 의 :app:testDebugUnitTest 로 돌린다" }
    }
}
