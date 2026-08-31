package com.starpiece.docunote.data.library

import androidx.test.core.app.ApplicationProvider
import com.starpiece.docunote.data.file.LocalFileManager
import com.starpiece.docunote.data.image.MediaBytesStore
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import kotlinx.serialization.json.Json
import org.koin.core.context.stopKoin
import java.io.File

/**
 * [SidecarRecoverySnapshotStore] 단위 테스트([SidecarRecoverySnapshotStoreTest])와 격리
 * 통합 테스트([com.starpiece.docunote.data.library.recovery.RecoverySnapshotIsolationIntegrationTest])
 * 가 공유하는 조립 + 경로 헬퍼.
 *
 * # 재사용 범위
 *
 * [SidecarRecoverySnapshotStore] ctor 조립(FileManager/MediaBytesStore/DnoteDocumentSerializer/
 * Json/baseDirProvider/mainFileNameProvider)과 본 파일·payload·meta 경로 도출만 공유한다.
 * payload/meta 접미사 리터럴(`.dnote.recovery` / `.dnote.recovery-meta`)은
 * [SidecarRecoverySnapshotStore] 의 private 상수를 참조하지 않고 이 클래스가 독립적으로
 * 재기술한다 — 프로덕션 상수를 그대로 재사용하면 그 값이 바뀌어도 오라클이 함께 바뀌어
 * 회귀를 못 잡는 replica oracle 이 되기 때문이다.
 *
 * # Json 설정
 *
 * [com.starpiece.docunote.di.DataModule] 의 `saveFailureJson`(named qualifier) 설정과
 * 동일 값을 의도적으로 재기술한다 — 그 프로덕션 결선이 바뀌면 이 값도 함께 갱신해야 한다.
 */
internal class RecoverySidecarTestFixture {

    val fileManager: LocalFileManager
    val mediaStore: MediaBytesStore
    val serializer: DnoteDocumentSerializer
    val json: Json
    val store: SidecarRecoverySnapshotStore

    init {
        try {
            stopKoin()
        } catch (e: Exception) {
            // Koin 미시작 시 무시
        }

        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        fileManager = LocalFileManager(context)
        mediaStore = MediaBytesStore()
        serializer = DnoteDocumentSerializer(
            imageByteSourceResolver = mediaStore,
            imageByteSink = mediaStore,
        )
        json = Json {
            prettyPrint = false
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
        store = SidecarRecoverySnapshotStore(
            fileManager = fileManager,
            serializer = serializer,
            json = json,
            baseDirProvider = { File(fileManager.getDefaultDirectory()) },
            mainFileNameProvider = fileManager::generateLibraryFileName,
        )
    }

    /** `filesDir/library` 를 재귀 삭제한다 (테스트 격리 — 실패는 무시). */
    fun cleanup() {
        try {
            val context = ApplicationProvider.getApplicationContext<android.content.Context>()
            File(context.filesDir, "library").deleteRecursively()
        } catch (e: Exception) {
            // 정리 실패는 무시
        }
    }

    fun libraryDir(): File {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        return File(context.filesDir, "library")
    }

    fun mainFile(itemId: String): File = File(libraryDir(), fileManager.generateLibraryFileName(itemId))

    fun payloadFile(itemId: String): File = File(File(libraryDir(), "recovery"), "$itemId.dnote.recovery")

    fun metaFile(itemId: String): File = File(File(libraryDir(), "recovery"), "$itemId.dnote.recovery-meta")
}
