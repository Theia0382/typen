package com.starpiece.typen.architecture

import java.io.File
import java.util.zip.ZipFile

/**
 * 클래스 경로에서 [basePackage] 아래의 클래스 파일 바이트를 꺼낸다.
 *
 * 단위 테스트의 클래스 경로에는 모든 모듈의 제품 클래스와 함께 테스트 · test fixtures 의 클래스도 있다. 여기서는 가리지 않고
 * 꺼내고, 제품 소스와 맞는 클래스만 남기는 일은 [CodeModelReader] 가 한다. 같은 이름의 클래스가 여러 곳에 있으면 처음 것을 쓴다.
 *
 * @param basePackage 꺼낼 패키지(`com.starpiece.typen`)
 * @param classpath 디렉터리와 jar 의 목록
 */
internal class ClassFiles(private val basePackage: String, private val classpath: List<File>) {

    /** 클래스 파일의 바이트 — 클래스 경로 안의 경로 순서. */
    fun read(): List<ByteArray> {
        val prefix = basePackage.replace('.', '/') + "/"
        val seen = HashSet<String>()
        val result = ArrayList<ByteArray>()
        for (entry in classpath) {
            when {
                entry.isDirectory -> entry.walkTopDown()
                    .filter { it.isFile && it.extension == "class" }
                    .forEach { file ->
                        val name = file.relativeTo(entry).invariantSeparatorsPath
                        if (name.startsWith(prefix) && seen.add(name)) result += file.readBytes()
                    }
                entry.isFile && entry.extension == "jar" -> ZipFile(entry).use { zip ->
                    zip.entries().asSequence()
                        .filter { !it.isDirectory && it.name.startsWith(prefix) && it.name.endsWith(".class") }
                        .forEach { zipEntry -> if (seen.add(zipEntry.name)) result += zip.getInputStream(zipEntry).readBytes() }
                }
            }
        }
        return result
    }

    companion object {
        /** 이 테스트 JVM 의 클래스 경로(`java.class.path`)에서 꺼낸다. */
        fun ofTestClasspath(basePackage: String): ClassFiles = ClassFiles(
            basePackage,
            System.getProperty("java.class.path").split(File.pathSeparator).filter { it.isNotEmpty() }.map(::File),
        )
    }
}
