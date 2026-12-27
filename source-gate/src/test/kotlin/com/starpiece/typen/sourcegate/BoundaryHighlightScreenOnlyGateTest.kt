package com.starpiece.typen.sourcegate

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/**
 * 경계 막힘 하이라이트는 편집 화면 전용이다 — 렌더 파이프라인 · PDF 내보내기 · 썸네일 소스가 막힘 상태와 하이라이트를 참조하지
 * 않는다(렌더 파이프라인은 문서 상태만으로 정해지는 그림을 그리고, 편집 상태가 정하는 표시는 편집 캔버스의 형제 레이어가 그린다).
 *
 * 범위는 [OUTPUT_PACKAGES] 다 — 어느 모듈에 있든 찾고, 하나라도 비면 실패한다([RepositorySources.mainKotlinIn]).
 * 대조: 같은 정규식이 편집 화면 레이어 조립(`EditorContentLayers.kt`)에서는 참조를 잡는다 — 정규식이 실제로 맞는다는 증명이다.
 */
class BoundaryHighlightScreenOnlyGateTest {

    private val sources = RepositorySources.repository

    @Test
    fun `렌더 파이프라인 · PDF · 썸네일 소스는 막힘 상태와 하이라이트를 참조하지 않는다`() {
        assertThat(sources.mainKotlinIn(OUTPUT_PACKAGES).flatMap(::hits)).isEmpty()
    }

    @Test
    fun `대조 - 편집 화면 레이어 조립은 하이라이트 레이어를 참조한다`() {
        val contentLayers = sources.mainKotlin().single { it.name == "EditorContentLayers.kt" }

        assertThat(hits(contentLayers)).isNotEmpty()
    }

    private fun hits(file: File): List<String> = file.readLines(Charsets.UTF_8).withIndex()
        .filter { (_, line) -> REFERENCE.containsMatchIn(line) }
        .map { (index, line) -> "${file.name}:${index + 1} — ${line.trim()}" }

    private companion object {
        /** 문서 출력 경로 — 렌더 파이프라인 · PDF 내보내기 · 썸네일. */
        val OUTPUT_PACKAGES = listOf("presentation/rendering", "presentation/export", "presentation/library/thumbnail")

        val REFERENCE = Regex("""\bBoundary(Block|Highlight\w*)\b""")
    }
}
