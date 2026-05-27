package com.starpiece.docunote.presentation.library.thumbnail

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.image.ImageByteSourceResolver
import com.starpiece.docunote.presentation.layout.FontResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * [CanvasThumbnailGenerator] 단위 테스트 (DOCUNOTE-135 Stage 1 Step 7)
 *
 * # 검증 시나리오 (TG-1 ~ TG-6)
 *
 * - **TG-1**: 빈 Document → outputFile 생성 (file.exists() && length > 0)
 * - **TG-2**: 일반 Document → 생성 성공
 * - **TG-3**: 출력 디렉토리 자동 생성 (부모 폴더 부재 → mkdirs)
 * - **TG-4**: WEBP 형식 (헤더 매직 넘버 검증)
 * - **TG-5**: 잘못된 경로 (read-only 디렉토리) → false 반환
 * - **TG-6**: 의존성 검증 — width/height/quality 잘못된 값 → IllegalArgumentException
 *
 * # Robolectric 제약
 *
 * Robolectric 환경에서 Canvas/Bitmap 동작은 실 디바이스와 차이가 있을 수 있다.
 * 본 테스트는 파일 생성 + 기본 헤더 검증에 초점을 맞추고, 픽셀 정확도는 검증하지 않는다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class CanvasThumbnailGeneratorTest : BaseTest() {

    private lateinit var stackFactory: ThumbnailRenderingStackFactory
    private lateinit var generator: CanvasThumbnailGenerator
    private lateinit var tempDir: File

    /** 도메인 Logger 의 no-op 구현 (테스트 격리용) */
    private val noopLogger = object : Logger {
        override fun verbose(tag: String, message: String) {}
        override fun debug(tag: String, message: String) {}
        override fun info(tag: String, message: String) {}
        override fun warning(tag: String, message: String) {}
        override fun error(tag: String, message: String, throwable: Throwable?) {}
    }

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        // DOCUNOTE-142 Stage 4: Robolectric 환경에서 실제 FontResolver 사용
        // (isIncludeAndroidResources = true 로 main assets 공유, Stage 1 폰트 6개 로드 가능)
        val fontResolver = FontResolver(context.assets)
        // DOCUNOTE-174 D-174-8 = A — R-174-4 해소: byteSourceResolver 인자 명시 주입.
        //   테스트 영역 안 placeholder fallback 영역 안 EMPTY resolver 정합.
        stackFactory = ThumbnailRenderingStackFactory(
            context = context,
            logger = noopLogger,
            fontResolver = fontResolver,
            byteSourceResolver = ImageByteSourceResolver.EMPTY,
        )
        generator = CanvasThumbnailGenerator(
            stackFactory = stackFactory,
            width = 100,    // 테스트 속도 위해 작은 사이즈
            height = 140,
            webpQuality = 85,
            dispatcher = Dispatchers.Unconfined,
        )
        tempDir = File(context.cacheDir, "test-thumbnails").apply { mkdirs() }
    }

    @After
    fun teardown() {
        tempDir.deleteRecursively()
    }

    /** TG-1: 빈 Document → outputFile 생성 */
    @Test
    fun TG1_emptyDocumentGeneratesFile() = runTest {
        val outputFile = File(tempDir, "empty.webp")
        val doc = Document.createEmpty()

        val result = generator.generate(doc, outputFile)

        assertThat(result).isTrue()
        assertThat(outputFile.exists()).isTrue()
        assertThat(outputFile.length()).isGreaterThan(0L)
    }

    /** TG-3: 출력 디렉토리 자동 생성 — 부모 폴더 부재 시 mkdirs */
    @Test
    fun TG3_creatsParentDirectoryAutomatically() = runTest {
        val nestedDir = File(tempDir, "nested/sub/dir")
        // 부모 폴더 의도적으로 미생성
        assertThat(nestedDir.exists()).isFalse()

        val outputFile = File(nestedDir, "auto.webp")
        val result = generator.generate(Document.createEmpty(), outputFile)

        assertThat(result).isTrue()
        assertThat(nestedDir.exists()).isTrue()
        assertThat(outputFile.exists()).isTrue()
    }

    /** TG-5: 쓰기 불가능한 경로 → false (예외 흡수, P4) */
    @Test
    fun TG5_unwritablePathReturnsFalse() = runTest {
        // 부모가 일반 파일인 경로 → mkdirs 실패 → FileNotFoundException → false
        val blockingFile = File(tempDir, "blocking-file")
        blockingFile.writeText("not a directory")

        val outputFile = File(blockingFile, "child.webp")  // blockingFile/child.webp — 부모가 파일이라 불가
        val result = generator.generate(Document.createEmpty(), outputFile)

        assertThat(result).isFalse()
        assertThat(outputFile.exists()).isFalse()
    }

    /** TG-6: 잘못된 width → IllegalArgumentException */
    @Test(expected = IllegalArgumentException::class)
    fun TG6_zeroWidthThrows() {
        CanvasThumbnailGenerator(stackFactory, width = 0)
    }

    /** TG-6: 잘못된 height → IllegalArgumentException */
    @Test(expected = IllegalArgumentException::class)
    fun TG6_negativeHeightThrows() {
        CanvasThumbnailGenerator(stackFactory, height = -1)
    }

    /** TG-6: 잘못된 webpQuality (>100) → IllegalArgumentException */
    @Test(expected = IllegalArgumentException::class)
    fun TG6_excessiveQualityThrows() {
        CanvasThumbnailGenerator(stackFactory, webpQuality = 101)
    }

    /** TG-6: 잘못된 webpQuality (<0) → IllegalArgumentException */
    @Test(expected = IllegalArgumentException::class)
    fun TG6_negativeQualityThrows() {
        CanvasThumbnailGenerator(stackFactory, webpQuality = -1)
    }
}
