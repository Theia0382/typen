package com.starpiece.typen.architecture

/**
 * 디버그 소스 폴더(`src/debug`)의 파일이 미리보기만 담는지 본다.
 *
 * 구조 검사는 `src/main` 만 규칙에 걸므로 디버그 소스는 규칙을 받지 않는다. 그 대신 디버그 소스에는 Compose 미리보기만 둔다 —
 * 미리보기는 인자를 받지 못해 화면 부품의 구현을 직접 만들어야 하는 개발 도구다. 그 밖의 코드가 디버그 소스로 들어가면 규칙을
 * 피하는 길이 되므로 막는다.
 *
 * 판정은 컴파일된 클래스로 읽은 [CodeFile] 로 한다 — 소스 텍스트로 찾으면 애너테이션 · 수식어가 붙은 선언을 놓친다.
 *
 * - 미리보기(`androidx.compose.ui.tooling.preview`)를 쓴다
 * - 선언은 모두 `private` Composable 이다 — 클래스 · `object` · 공개 함수 · 속성을 두지 않는다
 * - 선언이 있으면 클래스가 있다 — 읽지 못한 파일이 통과하지 않는다
 */
internal class PreviewOnlySource {

    /** 디버그 소스 파일 [file] 의 결함 — 비어 있으면 미리보기만 담았다. */
    fun problems(file: CodeFile): List<String> {
        val problems = ArrayList<String>()
        if (file.declaresCode && !file.hasClasses) problems += "클래스가 없다: ${file.path}"
        if (file.references.none { it.target.startsWith("${PreviewPlacementRule.PREVIEW}.") }) problems += "미리보기를 쓰지 않는다: ${file.path}"
        file.declarations.filterNot { it.isPrivate && it.kind == DeclarationKind.COMPOSABLE }
            .forEach { problems += "미리보기가 아닌 선언: ${file.path} — ${it.name}" }
        return problems
    }
}
