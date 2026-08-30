package com.starpiece.docunote.presentation.compose.preview

import java.io.File
import java.util.Base64

/**
 * 커밋된 Noto Sans KR 서브셋 폰트(`docs/design-preview/fonts/`)를 읽어 인라인 data URI 로 변환합니다.
 *
 * 서브셋 파일은 `pyftsubset` 사전 처리 산출물이다(Preview 규약 C5 폰트 자산 예외 — 값의 수동
 * 전사가 아니라 자산 준비 단계). 생성기는 커밋된 파일을 읽기만 할 뿐 손으로 만들지 않는다.
 */
object DesignPreviewFontEmbed {

    private const val FONT_SUBSET_DIR = "docs/design-preview/fonts"
    private const val REGULAR_FILE_NAME = "notosans-kr-subset-regular.woff2"
    private const val BOLD_FILE_NAME = "notosans-kr-subset-bold.woff2"

    /** 하나의 웨이트에 대한 임베드용 폰트 자산. */
    data class FontAsset(val weight: Int, val dataUri: String)

    /**
     * 리포지토리 루트에서 서브셋 Regular(400)/Bold(700) 폰트를 읽어 data URI 로 반환합니다.
     *
     * @throws IllegalStateException 서브셋 파일을 찾지 못한 경우 (pyftsubset 사전 처리 단계 누락)
     */
    fun loadSubsetFonts(): List<FontAsset> {
        val dir = File(findRepoRoot(), FONT_SUBSET_DIR)
        val regular = File(dir, REGULAR_FILE_NAME)
        val bold = File(dir, BOLD_FILE_NAME)
        check(regular.isFile && bold.isFile) {
            "서브셋 폰트 파일을 찾지 못했다 (${regular.path}, ${bold.path}) — " +
                "pyftsubset 사전 처리 단계(Preview 규약 C5 폰트 자산 예외)를 먼저 실행해야 한다"
        }
        return listOf(
            FontAsset(weight = 400, dataUri = regular.toWoff2DataUri()),
            FontAsset(weight = 700, dataUri = bold.toWoff2DataUri())
        )
    }

    private fun File.toWoff2DataUri(): String =
        "data:font/woff2;base64," + Base64.getEncoder().encodeToString(readBytes())

    /**
     * 현재 작업 디렉터리에서 위로 탐색해 `settings.gradle.kts` 가 있는 리포지토리 루트를 찾습니다.
     *
     * Gradle 유닛 테스트의 작업 디렉터리는 `:app` 모듈 디렉터리이므로, 산출물 위치(`docs/`,
     * 리포지토리 루트 기준)를 안정적으로 찾기 위해 마커 파일 탐색이 필요합니다.
     */
    fun findRepoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        repeat(6) {
            val candidate = dir ?: error("리포지토리 루트를 찾지 못했다 (settings.gradle.kts 부재)")
            if (File(candidate, "settings.gradle.kts").isFile) return candidate
            dir = candidate.parentFile
        }
        error("리포지토리 루트(settings.gradle.kts 위치)를 찾지 못했다 (시작 위치: ${System.getProperty("user.dir")})")
    }
}
