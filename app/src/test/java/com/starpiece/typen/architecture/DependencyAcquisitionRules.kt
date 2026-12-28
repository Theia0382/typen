package com.starpiece.typen.architecture

/**
 * 함수를 가진 `object` 를 직접 쓰지 않는다 — 인터페이스로 받고 인스턴스는 DI 가 준다.
 *
 * 컴파일된 클래스만 본다. import 로 보면 `object` 안의 `const val` 만 쓰는 파일이 위반으로 나온다(상수는 값으로 박혀 클래스에
 * 흔적이 없다). `object` 자체를 가리키는 참조만 센다 — 그 안의 중첩 타입을 쓰는 것은 `object` 를 부르는 것이 아니다.
 * 함수 없는 상수 묶음 · 직렬화기 · `data object` 는 대상이 아니다. 진입점과 앱의 `di`, 모듈의 `di/` 는 보지 않는다.
 */
internal class GlobalObjectRule : ArchitectureRule {
    override val id = "global-object"

    override fun violations(code: CodeModel, layout: ModuleLayout): Set<Violation> =
        ReferenceSites(code, layout).all().filter { site ->
            !site.place.isEntry && site.place.layer != Layer.DI &&
                site.reference.source == ReferenceSource.CLASS_FILE && site.reference.exact &&
                site.declaration?.kind == DeclarationKind.OBJECT_WITH_FUNCTIONS
        }.mapTo(sortedSetOf(compareBy { it.line })) { Violation(it.file.path, it.reference.target) }
}

/**
 * 다른 파일의 함수를 함수만 가져다 쓰지 않는다 — 함수는 타입의 멤버이거나 주입받는 클래스의 메서드여야 한다.
 *
 * 최상위 함수, 확장 함수, 계산하는 최상위 속성(확장 속성 · 접근자를 쓴 속성)이 대상이다. Composable 은 Compose 가 최상위
 * 함수로 쓰게 하므로 뺀다. `private` 은 다른 파일에서 쓸 수 없다. 컴파일된 클래스만 본다. 진입점과 앱의 `di`, 모듈의 `di/` 는
 * 보지 않는다.
 */
internal class FreeFunctionRule : ArchitectureRule {
    override val id = "free-function"

    override fun violations(code: CodeModel, layout: ModuleLayout): Set<Violation> =
        ReferenceSites(code, layout).all().filter { site ->
            !site.place.isEntry && site.place.layer != Layer.DI &&
                site.reference.source == ReferenceSource.CLASS_FILE &&
                site.declaration?.kind in FUNCTIONS
        }.mapTo(sortedSetOf(compareBy { it.line })) { Violation(it.file.path, it.reference.target) }

    private companion object {
        val FUNCTIONS = setOf(DeclarationKind.FUNCTION, DeclarationKind.COMPUTED_PROPERTY)
    }
}

/**
 * 화면은 DI 컨테이너를 부르지 않는다 — 필요한 것은 넘겨받는다. 진입점과 앱의 `di`, 모듈의 `di/` 밖에서 Koin(`org.koin`)을 쓰면
 * 위반이다. 위반은 파일마다 하나다.
 */
internal class DiContainerRule : ArchitectureRule {
    override val id = "di-container"

    override fun violations(code: CodeModel, layout: ModuleLayout): Set<Violation> =
        ReferenceSites(code, layout).all().filter { site ->
            !site.place.isEntry && site.place.layer != Layer.DI && site.reference.target.startsWith(KOIN)
        }.mapTo(sortedSetOf(compareBy { it.line })) { Violation(it.file.path, KOIN.removeSuffix(".")) }

    private companion object {
        const val KOIN = "org.koin."
    }
}

/**
 * 제품 소스에 Compose 미리보기를 두지 않는다 — 미리보기는 디버그 전용 소스 폴더에 둔다.
 *
 * 미리보기 함수는 인자를 받지 못해 화면 부품의 인스턴스를 넘겨받을 수 없다. 그래서 부품의 구현을 직접 만들어야 하고, 제품
 * 소스에 있으면 그것이 루트 규칙의 위반이 된다. 미리보기는 개발 도구라 앱에 들어갈 이유도 없다. 구조 검사는 제품 소스만
 * 읽으므로 디버그 소스 폴더의 미리보기는 보지 않는다.
 *
 * 미리보기 애너테이션(`androidx.compose.ui.tooling.preview`)은 클래스에 남아, import 없이 전체 이름으로 붙여도 보인다. 위반은
 * 파일마다 하나다. 진입점도 본다.
 */
internal class PreviewPlacementRule : ArchitectureRule {
    override val id = "preview-placement"

    override fun violations(code: CodeModel, layout: ModuleLayout): Set<Violation> =
        ReferenceSites(code, layout).all().filter { it.reference.target.startsWith("$PREVIEW.") }
            .mapTo(sortedSetOf(compareBy { it.line })) { Violation(it.file.path, PREVIEW) }

    companion object {
        /** Compose 미리보기 애너테이션의 패키지. */
        const val PREVIEW = "androidx.compose.ui.tooling.preview"
    }
}
