package com.starpiece.docunote.testing

import java.io.File
import java.nio.file.Files

/**
 * Library 단위/통합 테스트의 임시 디렉터리 격리 helper (DOCUNOTE-141 Stage 2, Planning §3.3.3).
 *
 * # 책임
 *
 * - 테스트 메서드 단위로 격리된 `filesDir` / `cacheDir` 임시 디렉터리를 생성한다 (D7 — 테스트 메서드 단위 cleanup).
 * - 사용 후 [cleanup] 호출만으로 모든 임시 자원을 회수한다.
 * - LibraryRepository / LocalFileManager / LibraryIndexStore 가 의존하는 file 시스템 격리에 사용한다.
 *
 * # 사용 패턴 (Tier 1, JVM)
 *
 * ```kotlin
 * class XxxTest : BaseTest() {
 *     private val env = LibraryTestEnvironment()
 *
 *     @After
 *     override fun baseTearDown() {
 *         env.close()
 *         super.baseTearDown()
 *     }
 *
 *     @Test
 *     fun `should isolate temp dir per test`() {
 *         val file = File(env.filesDir, "test.dnote")
 *         file.writeText("hello")
 *         // ...
 *     }
 * }
 * ```
 *
 * # AutoCloseable
 *
 * `use { ... }` 와 함께 사용하면 단일 메서드 내부에서도 안전하게 격리할 수 있다.
 *
 * ```kotlin
 * @Test
 * fun `single-method isolation`() {
 *     LibraryTestEnvironment().use { env ->
 *         // env.filesDir 사용
 *     }
 * }
 * ```
 *
 * # Robolectric 통합 정책 (Planning §3.3.1)
 *
 * 본 helper 는 의도적으로 [android.content.Context] 에 의존하지 않는다.
 * Robolectric 환경에서는 `ApplicationProvider.getApplicationContext()` 의 `filesDir` /
 * `cacheDir` 를 직접 사용하는 것이 권장되는 패턴이며, 본 helper 는 그것을 대체하지 않는다.
 * 본 helper 는 (a) 순수 JVM 단위 테스트 (Robolectric 미사용) 또는 (b) Robolectric 환경에서
 * 추가적인 임시 격리가 필요한 경우 (예: 동일 클래스 내 여러 @Test 가 동일 baseDir 을 공유하는 회귀 회피)
 * 에 사용한다.
 *
 * # 격리 디렉터리 구조
 *
 * ```
 * <tempRoot>/
 *   ├── files/         (filesDir 모방, library 항목 .dnote 저장 위치)
 *   │   └── library/   (LocalFileManager.baseDir 모방)
 *   └── cache/         (cacheDir 모방, 썸네일 / dnote-tmp 위치)
 *       └── library/   (ThumbnailCache 디스크 캐시 모방)
 * ```
 *
 * @param namePrefix `Files.createTempDirectory` prefix (디버깅 친화)
 */
class LibraryTestEnvironment(
    namePrefix: String = "docunote-library-test",
) : AutoCloseable {

    /**
     * 임시 디렉터리 root. 테스트 메서드 종료 시 [cleanup] 또는 [close] 가 recursive delete.
     */
    val tempRoot: File = Files.createTempDirectory(namePrefix).toFile()

    /**
     * `filesDir` 모방 디렉터리. LocalFileManager 의 baseDir 후보.
     *
     * 실제 production 코드에서 `LocalFileManager.baseDir` 는 `filesDir/library` 이므로,
     * 직접 LocalFileManager 를 인스턴스화하는 테스트에서는 [libraryDir] 을 사용한다.
     */
    val filesDir: File = File(tempRoot, "files").apply { mkdirs() }

    /**
     * `filesDir/library` 모방 — production 의 [com.starpiece.docunote.data.file.LocalFileManager]
     * 의 baseDir 정책 (`filesDir/library`) 과 동일.
     */
    val libraryDir: File = File(filesDir, "library").apply { mkdirs() }

    /**
     * `cacheDir` 모방 디렉터리. 썸네일 디스크 캐시 / dnote-tmp 위치.
     */
    val cacheDir: File = File(tempRoot, "cache").apply { mkdirs() }

    /**
     * `cacheDir/library` — 썸네일 디스크 캐시 위치 (DOCUNOTE-135).
     */
    val thumbnailCacheDir: File = File(cacheDir, "library").apply { mkdirs() }

    /**
     * 임시 파일 경로를 [filesDir] 또는 [libraryDir] 하위로 발급한다.
     *
     * @param relativePath libraryDir 기준 상대 경로 (예: `"abc.dnote"`)
     */
    fun fileInLibrary(relativePath: String): File =
        File(libraryDir, relativePath).apply { parentFile?.mkdirs() }

    /**
     * 임시 파일 경로를 [cacheDir] 하위로 발급한다.
     *
     * @param relativePath cacheDir 기준 상대 경로
     */
    fun fileInCache(relativePath: String): File =
        File(cacheDir, relativePath).apply { parentFile?.mkdirs() }

    /**
     * [tempRoot] 를 recursive 로 삭제한다.
     *
     * 동일 인스턴스에 대해 여러 번 호출해도 안전하다 (idempotent).
     */
    fun cleanup() {
        if (tempRoot.exists()) {
            tempRoot.deleteRecursively()
        }
    }

    /**
     * [AutoCloseable.close] — `use { }` 블록 종료 시 자동 cleanup.
     */
    override fun close() {
        cleanup()
    }
}
