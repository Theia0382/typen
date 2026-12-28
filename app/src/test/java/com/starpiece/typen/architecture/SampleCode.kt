package com.starpiece.typen.architecture

import java.io.File

/**
 * 견본 앱(`com.starpiece.typen.architecture.sample`) — 규칙마다 어긴 것과 지킨 것을 담은 작은 앱이다. 제품과 같은 읽기 · 규칙
 * 코드가 이것을 읽고, 배치표만 견본의 것([layout])을 쓴다.
 *
 * 모듈은 셋이다. `alpha` 는 `beta` 와 `doc` 을 쓰고, `doc` 은 하위 모듈 `model` · `layout` 을 가지며 문서 엔티티 `Note` 를 갖는다.
 * 진입점은 `SampleEntry.kt` 와 `di/` 다.
 */
internal class SampleCode {

    companion object {
        const val BASE = "com.starpiece.typen.architecture.sample"

        /** 견본의 의존 표. */
        val DEPENDENCIES: Map<String, Set<String>> = mapOf(
            "alpha" to setOf("beta", "doc"),
            "beta" to emptySet(),
            "doc" to emptySet(),
            "doc/model" to emptySet(),
            "doc/layout" to setOf("doc/model"),
        )

        /** 읽은 견본 — 테스트 클래스마다 다시 읽지 않는다. */
        val model: CodeModel by lazy {
            val root = checkNotNull(System.getProperty("typen.architecture.sampleSourceRoot")) {
                "system property typen.architecture.sampleSourceRoot 이 없다 — Gradle 의 :app:testDebugUnitTest 로 돌린다"
            }
            CodeModelReader(BASE, ClassFiles.ofTestClasspath(BASE), ProductSources(BASE, listOf(File(root))), KotlinKinds()).read()
        }

        /** 견본의 배치표. 의존 표만 바꿔 표의 결함을 만들 수 있다. */
        fun layout(dependencies: Map<String, Set<String>> = DEPENDENCIES): ModuleLayout = ModuleLayout(
            basePackage = BASE,
            placements = emptyList(),
            dependencies = dependencies,
            rootNames = setOf(RootName("doc", "doc.model.NoteId")),
            entityModule = "doc",
            entities = setOf("doc.model.Note"),
            rootClasses = setOf("beta.BetaKey"),
            entryPoints = setOf("SampleEntry.kt"),
        )
    }
}
