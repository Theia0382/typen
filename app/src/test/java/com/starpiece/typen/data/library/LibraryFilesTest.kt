package com.starpiece.typen.data.library

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * [LibraryFiles] — Library 의 `.typen` 디렉터리 정책과 항목 파일 이름.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class LibraryFilesTest : BaseTest() {

 private val realContext: Context = ApplicationProvider.getApplicationContext()

 // -----------------------------------------------------------------
 // LF-1: baseDir 정책 검증 — 앱 전용 내부 저장소
 // -----------------------------------------------------------------

 /**
 * LF-1: getDefaultDirectory 가 앱 전용 내부 저장소 경로(`filesDir/library`)를 반환한다.
 *
 * 외부 저장소 경로(`getExternalFilesDir(DOCUMENTS)/Typen` · `Android/data`)는 쓰지 않는다.
 */
 @Test
 fun getDefaultDirectory_returnsInternalLibraryPath_D4() {
 val baseDirPath = LibraryFiles(realContext.filesDir).getDefaultDirectory()
 val expectedRoot = realContext.filesDir.absolutePath

 // baseDir 가 filesDir 하위에 위치 (외부 저장소 미사용)
 assertThat(baseDirPath).startsWith(expectedRoot)

 // baseDir 의 마지막 segment 가 "library"
 assertThat(File(baseDirPath).name).isEqualTo("library")

 // 외부 저장소 경로 패턴 ("Documents/Typen") 미포함
 assertThat(baseDirPath).doesNotContain("Documents/Typen")
 assertThat(baseDirPath).doesNotContain("Android/data")

 // 디렉토리 자동 생성됨 (lazy by 호출 시 mkdirs)
 assertThat(File(baseDirPath).exists()).isTrue()
 assertThat(File(baseDirPath).isDirectory).isTrue()
 }

 /** LF-2: 항목 파일 이름은 `{id}.typen` 이고, 절대 경로는 `.typen` 디렉터리 아래다. */
 @Test
 fun fileNameAndAbsolutePath_areUnderLibraryDirectory() {
 val files = LibraryFiles(realContext.filesDir)

 assertThat(files.generateLibraryFileName("abc")).isEqualTo("abc.typen")
 assertThat(files.getAbsolutePath("abc.typen")).isEqualTo(realContext.filesDir.absolutePath + "/library/abc.typen")
 }
}
