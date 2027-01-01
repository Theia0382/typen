package com.starpiece.typen.architecture

/**
 * 앱 패키지 아래 경로 — 클래스의 내부 이름에서 그 폴더 부분을 낸다.
 *
 * @param basePackage 앱 패키지(`com.starpiece.typen`)
 */
internal class PackagePaths(basePackage: String) {

    private val basePath = basePackage.replace('.', '/')

    /** 앱 패키지 아래 경로의 폴더 부분(`document/model/`, 앱 패키지 바로 아래면 빈 문자열). */
    fun folderOf(internalName: String): String {
        val folder = internalName.substringBeforeLast('/', "")
        return if (folder == basePath) "" else folder.removePrefix("$basePath/") + "/"
    }
}

/**
 * 클래스마다 나온 소스 파일(앱 패키지 아래 경로, `document/Length.kt`)을 찾는다.
 *
 * 패키지와 클래스 파일이 적은 소스 파일 이름으로 찾는다. 중첩 클래스는 바깥 클래스의 파일에 붙인다 — 인라인 함수의 본문을 옮겨
 * 만든 클래스(`…$$inlined$map$1`)는 소스 파일 이름으로 그 인라인 함수의 파일을 적는다. 바깥 클래스가 없는 클래스
 * (`ComposableSingletons$XKt`)는 자기가 적은 이름을 쓴다.
 *
 * @param paths 앱 패키지 아래 경로
 * @param classes 읽은 클래스 전부(내부 이름 → 클래스)
 */
internal class ClassSourceFiles(private val paths: PackagePaths, private val classes: Map<String, BytecodeClass>) {

    private val cache = HashMap<String, String?>()

    /** 클래스 [internalName] 이 나온 소스 파일. 소스 파일 이름이 없으면 `null`. */
    fun fileOf(internalName: String): String? = cache.getOrPut(internalName) {
        val top = internalName.substringBeforeLast('/') + "/" + internalName.substringAfterLast('/').substringBefore('$')
        if (top != internalName && top in classes) fileOf(top)
        else classes[internalName]?.sourceFile?.let { paths.folderOf(internalName) + it }
    }
}
