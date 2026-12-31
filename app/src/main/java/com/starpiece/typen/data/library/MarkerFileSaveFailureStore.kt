package com.starpiece.typen.data.library

import com.starpiece.typen.core.storage.file.FileManager
import com.starpiece.typen.domain.library.model.SaveFailureKind
import com.starpiece.typen.domain.library.model.SaveFailureReason
import com.starpiece.typen.domain.library.repository.SaveFailureRecord
import com.starpiece.typen.domain.library.repository.SaveFailureStore
import com.starpiece.typen.platform.logging.api.Logger
import com.starpiece.typen.platform.logging.api.NoOpLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * [SaveFailureStore] 의 마커 파일 기반 구현이다.
 *
 * `filesDir/library/{itemId}.typen.savefail` 소형 JSON 파일에 실패 시각 + 원인(분류 · 진단 코드)만
 * 기록한다 — 문서 본문은 어떤 형태로도 담지 않는다. 실패 스냅샷 보존(검증 우회
 * 직렬화·복구 UX)은 이 스토어의 책임 밖이다.
 *
 * # 스캔 비오염
 *
 * 자가 복구 스캔([com.starpiece.typen.data.library.index.LibraryIndexStore.rebuildFromScan])
 * 은 `.typen` 확장자로 끝나는 파일만 필터한다. 본 마커의 파일명은 `.typen.savefail` 로 끝나
 * `.typen` 으로 끝나지 않으므로 스캔 대상에서 자연히 제외된다 — 인덱스 재구성이 마커를 소거하지도,
 * 오염시키지도 않는다.
 *
 * # Atomic Write
 *
 * [record] 는 [FileManager.writeAtomic] 을 재사용한다(atomic 정책은 그 계약에 봉인되어 있다).
 * [get] / [clear] 는 소형 단일 파일의 읽기/삭제라 원자성 요구가 없어 직접 [File] API 를 쓴다 —
 * `LibraryIndexStore.load()` 가 같은 이유로 읽기에 raw File 을 쓰는 선례와 동형이다.
 *
 * @property fileManager atomic write 위임 대상([FileManager.writeAtomic])
 * @property json 마커 페이로드 직렬화용 Json
 * @property baseDirProvider 라이브러리 .typen 디렉토리 제공자 — 마커가 본문과 같은 디렉토리에
 *   놓인다는 위 "스캔 비오염" 논거의 전제라, 경로 SSoT
 *   ([com.starpiece.typen.core.storage.file.LocalFileManager.getDefaultDirectory])를 상수 복제
 *   대신 주입으로 공유한다
 *   ([com.starpiece.typen.data.library.index.LibraryIndexStore] 와 동형)
 * @property logger 마커 읽기 · 삭제 실패를 남기는 로깅 포트
 */
class MarkerFileSaveFailureStore(
    private val fileManager: FileManager,
    private val json: Json,
    private val baseDirProvider: () -> File,
    private val logger: Logger = NoOpLogger,
) : SaveFailureStore {

    private companion object {
        private const val TAG = "MarkerFileSaveFailureStore"

        /** 마커 파일 접미사 — `.typen` 으로 끝나지 않아 인덱스 스캔 필터를 자연히 벗어난다. */
        private const val MARKER_SUFFIX = ".typen.savefail"
    }

    private fun markerFile(itemId: String): File =
        File(baseDirProvider(), "$itemId$MARKER_SUFFIX")

    override suspend fun record(itemId: String, record: SaveFailureRecord) {
        val payload = json.encodeToString(
            SaveFailureMarkerPayload.serializer(),
            SaveFailureMarkerPayload(
                failedAt = record.failedAt,
                reason = record.reason.kind.name,
                kind = record.reason.kind.name,
                diagnostic = record.reason.diagnostic,
            ),
        )
        fileManager.writeAtomic(markerFile(itemId).absolutePath) { output ->
            output.write(payload.toByteArray(Charsets.UTF_8))
        }
    }

    override suspend fun clear(itemId: String): Unit = withContext(Dispatchers.IO) {
        val file = markerFile(itemId)
        if (file.exists() && !file.delete()) {
            logger.warning(TAG, "Failed to delete save-failure marker: ${file.absolutePath}")
        }
    }

    /**
     * 마커를 조회한다 — 협조적 취소를 제외하면 던지지 않는다([SaveFailureStore.get] 예외 계약).
     *
     * 손상 payload(비 JSON / 스키마 불일치)·읽기 실패·그 밖의 어떤 실패도 `null`(기록 없음)로
     * 축약한다. 소비처(`EditorScreenHost` 의 재진입 표출)가 예외 처리 없이 호출하므로, 여기서
     * 새어나간 예외는 손상된 마커 한 개가 문서 진입 자체를 막는 크래시가 된다. 예외 타입을
     * 열거하지 않고 [Throwable] 전량을 흡수하는 이유다 — 열거는 곧 누락 목록이 된다.
     */
    override suspend fun get(itemId: String): SaveFailureRecord? = withContext(Dispatchers.IO) {
        var file: File? = null
        try {
            file = markerFile(itemId)
            if (!file.exists()) return@withContext null
            val text = file.readText(Charsets.UTF_8)
            val payload = json.decodeFromString(SaveFailureMarkerPayload.serializer(), text)
            SaveFailureRecord(
                failedAt = payload.failedAt,
                reason = SaveFailureReason(SaveFailureKind.fromName(payload.kind), payload.diagnostic),
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warning(TAG, "Unreadable save-failure marker, treating as absent: ${file?.absolutePath ?: itemId}", e)
            null
        }
    }
}

/**
 * [MarkerFileSaveFailureStore] 마커 파일의 wire 페이로드 — [SaveFailureRecord] 의 직렬화 형태.
 *
 * 실패 시각과 원인(분류 · 진단 코드)만 보유한다 — 문서 본문·스냅샷은 어떤 형태로도 포함하지 않는다.
 *
 * - [kind] · [diagnostic] 이 원인의 정본이다. [kind] 가 없거나 모르는 이름이면(분류 도입 전에 기록된
 *   마커 포함) 분류는 [SaveFailureKind.UNKNOWN] 이다.
 * - [reason] 은 **구 판독기 호환 전용**이며 이 판독기는 읽지 않는다. 분류 도입 전 빌드의 판독기는 이
 *   키를 기본값 없이 요구하므로, 같은 기기에 그 빌드가 다시 설치돼도 마커를 읽을 수 있게 분류 이름을
 *   써 둔다(경로 · 문서 ID 는 담지 않는다). 분류 도입 전 마커의 이 값(개발자용 예외 메시지 — 절대 경로가
 *   섞일 수 있다)은 화면에 다시 나오지 않는다.
 */
@Serializable
private data class SaveFailureMarkerPayload(
    val failedAt: Long,
    val reason: String = "",
    val kind: String? = null,
    val diagnostic: String? = null,
)
