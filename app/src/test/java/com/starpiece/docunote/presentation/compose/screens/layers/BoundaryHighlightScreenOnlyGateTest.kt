package com.starpiece.docunote.presentation.compose.screens.layers

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * 경계 막힘 하이라이트는 편집 화면 전용이다 — 렌더 파이프라인 · PDF 내보내기 · 썸네일 소스가 막힘 상태와 하이라이트를 참조하지
 * 않는다(렌더 파이프라인은 문서 상태만으로 정해지는 그림을 그리고, 편집 상태가 정하는 표시는 편집 캔버스의 형제 레이어가 그린다).
 *
 * # 우주와 공허한 통과 차단
 *
 * `git ls-files`(추적 + 무시 대상이 아닌 미추적)로 `app/src/main` 아래 세 디렉터리의 Kotlin 소스를 스캔한다. 우주가 비면 실패한다.
 * 대조: 같은 정규식이 편집 화면 레이어 조립(`EditorContentLayers.kt`)에서는 참조를 잡는다 — 정규식이 실제로 맞는다는 증명이다.
 */
class BoundaryHighlightScreenOnlyGateTest {

    private val repoRoot: File by lazy {
        val process = ProcessBuilder("git", "rev-parse", "--show-toplevel").redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader(Charsets.UTF_8).readText().trim()
        check(process.waitFor() == 0) { "git rev-parse --show-toplevel 실패: $output" }
        File(output)
    }

    private fun kotlinFiles(glob: String): List<File> {
        val process = ProcessBuilder(
            "git", "ls-files", "--cached", "--others", "--exclude-standard", "--full-name", "-z", "--", ":(top,glob)$glob"
        ).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader(Charsets.UTF_8).readText()
        check(process.waitFor() == 0) { "git ls-files 실패(glob=$glob): $output" }
        return output.split(Char(0)).map { it.trim() }.filter { it.isNotEmpty() }.map { File(repoRoot, it) }.filter { it.isFile }
    }

    @Test
    fun `렌더 파이프라인 · PDF · 썸네일 소스는 막힘 상태와 하이라이트를 참조하지 않는다`() {
        val perGlob = OUTPUT_GLOBS.associateWith { kotlinFiles(it) }
        for ((glob, files) in perGlob) {
            assertWithMessage("스캔 대상 디렉터리가 비었다 — 옮겨졌을 수 있다: $glob").that(files).isNotEmpty()
        }
        val universe = perGlob.values.flatten()
        assertWithMessage("스캔 우주가 비었다 — 디렉터리가 옮겨졌을 수 있다").that(universe.size).isAtLeast(MIN_SCANNED_FILES)

        val hits = universe.flatMap { file ->
            file.readLines(Charsets.UTF_8).withIndex()
                .filter { (_, line) -> REFERENCE.containsMatchIn(line) }
                .map { (index, line) -> "${file.name}:${index + 1} — ${line.trim()}" }
        }

        assertThat(hits).isEmpty()
    }

    @Test
    fun `대조 - 편집 화면 레이어 조립은 하이라이트 레이어를 참조한다`() {
        val contentLayers = kotlinFiles(CONTENT_LAYERS_GLOB).single()

        assertThat(contentLayers.readLines(Charsets.UTF_8).count { REFERENCE.containsMatchIn(it) }).isAtLeast(1)
    }

    private companion object {
        /** 문서 출력 경로 — 렌더 파이프라인 · PDF 내보내기 · 썸네일. */
        val OUTPUT_GLOBS = listOf(
            "app/src/main/java/com/starpiece/docunote/presentation/rendering/**/*.kt",
            "app/src/main/java/com/starpiece/docunote/presentation/export/**/*.kt",
            "app/src/main/java/com/starpiece/docunote/presentation/library/thumbnail/**/*.kt"
        )

        const val CONTENT_LAYERS_GLOB = "app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorContentLayers.kt"

        val REFERENCE = Regex("""\bBoundary(Block|Highlight\w*)\b""")

        /** 세 디렉터리의 Kotlin 소스 하한 — 우주 정의가 무너지면(디렉터리 이동 등) 실패한다. */
        const val MIN_SCANNED_FILES = 20
    }
}
