package com.starpiece.typen.di

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.data.library.LibraryFiles
import com.starpiece.typen.data.library.LocalLibraryRepository
import com.starpiece.typen.domain.library.repository.LibraryRepository
import com.starpiece.typen.files.FileManager
import com.starpiece.typen.files.StorageFailureClassifier
import com.starpiece.typen.files.adapter.local.AndroidStorageFailureClassifier
import com.starpiece.typen.files.adapter.local.LocalFileManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.qualifier.named
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * 파일 연산 · Library 디렉터리의 DI 결선 — 데이터 모듈이 [FileManager] 를 Android 판별을 쓰는 [LocalFileManager] 로,
 * [LibraryFiles] 를 앱 `filesDir` 위로 만들고, Library 저장소가 그 정의들로 조립되는지 본다.
 *
 * 대조: 결선된 파일 연산으로 실제 원자 쓰기를 한 번 해, 정의가 남는 것만이 아니라 쓸 수 있는 인스턴스인지 확인한다.
 */
@RunWith(RobolectricTestRunner::class)
class FilesDataModuleWiringTest : BaseTest() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun cleanup() {
        stopKoin()
        scope.cancel()
        File(context.filesDir, "files-wiring").deleteRecursively()
    }

    @Test
    fun dataModuleWiresFileOperationsLibraryFilesAndTheLibraryRepository() = runBlocking {
        boot()
        val koin = GlobalContext.get()

        val fileManager = koin.get<FileManager>()
        assertThat(fileManager).isInstanceOf(LocalFileManager::class.java)
        assertThat(koin.get<StorageFailureClassifier>()).isInstanceOf(AndroidStorageFailureClassifier::class.java)
        assertThat(koin.get<LibraryFiles>().getDefaultDirectory()).isEqualTo(context.filesDir.absolutePath + "/library")
        assertThat(koin.get<LibraryRepository>()).isInstanceOf(LocalLibraryRepository::class.java)

        val target = File(context.filesDir, "files-wiring/probe.bin")
        fileManager.writeAtomic(target.absolutePath) { it.write(byteArrayOf(1, 2, 3)) }
        assertThat(target.readBytes()).isEqualTo(byteArrayOf(1, 2, 3))
    }

    private fun boot() {
        try {
            stopKoin()
        } catch (e: Exception) {
            // 아직 시작되지 않은 경우 무시
        }
        startKoin {
            androidContext(context)
            modules(dataModule, domainModule, presentationModule, viewModelModule, module { single<CoroutineScope>(named("applicationScope")) { scope } })
        }
    }
}
