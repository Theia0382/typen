package com.starpiece.docunote.testing

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.library.thumbnail.ThumbnailGenerator
import java.io.File

/**
 * 테스트용 [ThumbnailGenerator] fake 구현.
 *
 * # 책임
 *
 * - 비트맵 렌더링 없이 가짜 WEBP 헤더 (RIFF magic prefix) 만 기록하여 디스크 캐시 검증을 가능하게 한다.
 * - [generate] 의 결과 (성공/실패) 와 호출 이력을 테스트가 검증할 수 있도록 노출한다.
 *
 * # 기존 코드 인용
 *
 * 본 fake 는 [com.starpiece.docunote.data.library.LocalLibraryRepositoryTest] 의 `setup()` 내부
 * anonymous object 패턴 (Lines 154~165) 을 단일 재사용 가능한 클래스로 추출한 것이다 (DRY 적용,
 * Planning §3.3.3 의 "신규 helper 카탈로그" 참조).
 *
 * # 사용 패턴
 *
 * ```kotlin
 * private val thumbnailGenerator = FakeThumbnailGenerator()
 *
 * @Test
 * fun `should generate thumbnail file`() = runTest {
 *     val doc = Document.createEmpty()
 *     val out = File(env.thumbnailCacheDir, "thumbnail.webp")
 *
 *     val result = thumbnailGenerator.generate(doc, out)
 *
 *     assertThat(result).isTrue()
 *     assertThat(out.exists()).isTrue()
 *     assertThat(thumbnailGenerator.invocations).hasSize(1)
 * }
 * ```
 *
 * # 실패 시뮬레이션
 *
 * ```kotlin
 * thumbnailGenerator.shouldSucceed = false
 * val result = thumbnailGenerator.generate(doc, file)  // false 반환, 파일 미생성
 * ```
 *
 * @param shouldSucceed [generate] 호출 시 반환할 기본 성공 여부 (true → WEBP magic 작성, false → 빈 결과)
 */
class FakeThumbnailGenerator(
    var shouldSucceed: Boolean = true,
) : ThumbnailGenerator {

    /**
     * 본 fake 가 [generate] 를 **완료**(파일 쓰기 성공)한 outputFile 목록 (완료 순서 보존).
     *
     * 진입 시점이 아니라 완료 시점에 기록한다 — 진입 시점 기록은 "호출이 시작됨" 만 보장하고
     * "파일이 실제로 준비됨" 을 보장하지 않아, 이 목록을 폴링 배리어로 쓰는 소비자에게
     * 조기 만족(파일 쓰기 완료 전 관측)을 재생산시킬 수 있다. 테스트는 이 목록을 검증하여
     * "특정 itemId 에 대해 썸네일 생성이 완료되었는가" 를 확인할 수 있다.
     */
    private val _invocations: MutableList<File> = mutableListOf()
    val invocations: List<File> get() = _invocations.toList()

    /**
     * RIFF magic prefix — WebP 의 첫 4 바이트 ("RIFF").
     *
     * 실제 WebP decode 는 불가능하지만, "유효한 무언가가 기록되었음" 을 디스크 캐시 존재성 검증에 사용한다.
     */
    private val webpMagic: ByteArray = byteArrayOf(0x52, 0x49, 0x46, 0x46) // R I F F

    override suspend fun generate(document: Document, outputFile: File): Boolean {
        if (!shouldSucceed) return false

        outputFile.parentFile?.mkdirs()
        outputFile.writeBytes(webpMagic)
        _invocations.add(outputFile)
        return true
    }

    /**
     * 호출 이력을 초기화한다 (cleanup 시 호출 권장).
     */
    fun reset() {
        _invocations.clear()
        shouldSucceed = true
    }
}
