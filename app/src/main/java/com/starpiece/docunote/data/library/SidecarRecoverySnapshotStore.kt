package com.starpiece.docunote.data.library

import android.util.Log
import com.starpiece.docunote.data.file.FileManager
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.library.model.SaveFailureKind
import com.starpiece.docunote.domain.library.model.SaveFailureReason
import com.starpiece.docunote.domain.library.repository.RecoverySnapshotMeta
import com.starpiece.docunote.domain.library.repository.RecoverySnapshotStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * [RecoverySnapshotStore] 의 사이드카 파일 기반 구현.
 *
 * `filesDir/library/recovery/` 전용 하위 디렉토리에 항목당 최대 2 파일을 둔다 — payload
 * (`{itemId}.dnote.recovery`, 완전 `.dnote` 컨테이너 사본)와 meta(`{itemId}.dnote.recovery-meta`,
 * 소형 JSON). 두 파일 모두 `.dnote` 로 끝나지 않아, 라이브러리 인덱스 자가 복구 스캔
 * (`.dnote` 확장자 필터 + 비재귀 `listFiles()`)이 이 하위 디렉토리와 그 안 파일을 자연히
 * 건드리지 않는다.
 *
 * # 2 파일 커밋 프로토콜
 *
 * [record] 는 4 단계로 진행한다: (1) 본 `.dnote` 의 현재 mtime 을 기준선으로 캡처, (2) 기존
 * meta 를 먼저 삭제해 구 세대를 무효화, (3) payload 기록, (4) meta 기록. meta 를 **먼저
 * 지우는 이유**는 2 세대 이상 교체 시의 중단 창을 없애기 위해서다 — payload 만 새로 쓰고
 * meta 가 구 세대인 채로 중단되면, "meta 는 있는데 payload 가 최신"인 판정 불가 상태가
 * 남는다. meta 를 먼저 지우면 어떤 중단 지점에서도 상태가 "meta 부재 = 불완전 쌍"으로
 * 축약되어 다음 조회의 소거가 정확해진다. 이 순서상 meta 는 항상 그 시점의 payload 가
 * 완전히 쓰인 뒤에만 존재한다 — **meta 의 존재가 유효한 쌍의 커밋 포인트**다.
 *
 * # 세대 대조 (제시 판정)
 *
 * meta 는 기록 시점 본 `.dnote` 의 mtime(기준선)을 함께 보유한다. [findProposable] 은
 * 현재 본 파일의 mtime 을 그 기준선과 비교해, 같으면(본 파일이 실패 당시 그대로) 제시하고
 * 다르면(그 사이 다른 저장이 본 파일을 갱신했거나 시각이 역행했다) 계보가 끊긴 것으로
 * 보아 소거한다. 본 파일이 아예 없는 경우는 이 비교보다 먼저 판정한다 — 그러지 않으면
 * "기록 당시에도 본 파일이 없었던"(기준선 0) 상태와 "현재도 본 파일이 없는" 상태가 우연히
 * 동률이 되어, 본 파일이 없는데도 사이드카가 제시되는 오판정이 생긴다.
 *
 * # 손상 처분
 *
 * [readDocument] 의 읽기 실패(손상된 payload)와 [findProposable] 의 손상된 meta(파싱
 * 실패)는 모두 그 사이드카 양 파일을 저장소 스스로 소거한 뒤 `null` 을 반환한다 —
 * "제시 불가 = 소거" 로 통일한다. 어느 쪽이든 복구 수단이 없는 상태이므로, 소거하지
 * 않고 남겨두면 재진입마다 다시 판정을 시도할 뿐 아니라 완전 `.dnote` 컨테이너 사본인
 * payload 가 회수 경로 없이 영구 잔존한다.
 *
 * # 본 `.dnote` 명명 규약 소비
 *
 * [mainFileNameProvider] 는 본 라이브러리 파일의 이름 파생 규약
 * ([com.starpiece.docunote.data.file.LocalFileManager.generateLibraryFileName]) 을 함수
 * 참조로 주입받는다 — 이 저장소가 `"$itemId.dnote"` 형태 문자열을 직접 조립하면, 명명
 * 규약이 바뀔 때 이 클래스가 조용히 어긋나는 중복 지식이 생긴다. [FileManager] 인터페이스
 * 자체에는 그 파생 메서드가 없어([FileManager] 는 path 기반 4 연산만 제공) 함수 참조
 * 주입이 유일한 소비 경로다.
 *
 * @property fileManager atomic write/read 위임 대상([FileManager.writeAtomic])
 * @property serializer .dnote payload 직렬화/복구 역직렬화 —
 *   [DnoteDocumentSerializer.serialize] / [DnoteDocumentSerializer.deserializeForRecovery]
 * @property json meta payload 직렬화용 Json
 * @property baseDirProvider 라이브러리 디렉토리 제공자 — `recovery/` 하위 디렉토리가 이
 *   경로 아래 위치한다([com.starpiece.docunote.data.library.MarkerFileSaveFailureStore] 와
 *   동형의 경로 SSoT 주입)
 * @property mainFileNameProvider 항목 ID → 본 `.dnote` 파일 이름 파생 함수(소비 전용)
 */
class SidecarRecoverySnapshotStore(
    private val fileManager: FileManager,
    private val serializer: DnoteDocumentSerializer,
    private val json: Json,
    private val baseDirProvider: () -> File,
    private val mainFileNameProvider: (String) -> String,
) : RecoverySnapshotStore {

    private companion object {
        private const val TAG = "SidecarRecoverySnapshotStore"

        /**
         * 사이드카 전용 하위 디렉토리 이름 — `filesDir/library/recovery/`.
         *
         * `app/src/main/res/xml/data_extraction_rules.xml` 의 exclude path
         * (`library/recovery`)와 함께 바뀌어야 한다(ADR-0049) — 값이 어긋나면 백업/기기
         * 전송 제외 대상이 조용히 빗나간다.
         */
        private const val RECOVERY_DIR_NAME = "recovery"

        /** payload 접미사 — `.dnote` 로 끝나지 않아 인덱스 스캔 필터를 자연히 벗어난다. */
        private const val PAYLOAD_SUFFIX = ".dnote.recovery"

        /** meta 접미사. */
        private const val META_SUFFIX = ".dnote.recovery-meta"
    }

    private fun recoveryDir(): File = File(baseDirProvider(), RECOVERY_DIR_NAME)

    private fun mainFile(itemId: String): File = File(baseDirProvider(), mainFileNameProvider(itemId))

    private fun payloadFile(itemId: String): File = File(recoveryDir(), "$itemId$PAYLOAD_SUFFIX")

    private fun metaFile(itemId: String): File = File(recoveryDir(), "$itemId$META_SUFFIX")

    override suspend fun record(
        itemId: String,
        document: Document,
        failedAt: Long,
        reason: SaveFailureReason,
    ): Unit =
        withContext(Dispatchers.IO) {
            val main = mainFile(itemId)
            // 1. 본 파일 현재 mtime 을 기준선으로 캡처 (부재 시 0L).
            val baselineMainMtime = if (main.exists()) main.lastModified() else 0L

            // 2. 구 meta 선삭제 — 구 세대를 먼저 무효화해 중단 창을 없앤다.
            val meta = metaFile(itemId)
            if (meta.exists() && !meta.delete()) {
                Log.w(TAG, "Failed to delete stale recovery meta before re-record: ${meta.absolutePath}")
            }

            // 3. payload 기록 — 완전 .dnote 컨테이너 사본 (media 포함).
            fileManager.writeAtomic(payloadFile(itemId).absolutePath) { output ->
                serializer.serialize(document, output)
            }

            // 4. meta 기록 — 이 시점부터 쌍이 유효하다 (커밋 포인트).
            val wire = RecoverySnapshotWirePayload(
                failedAt = failedAt,
                reason = reason.kind.name,
                kind = reason.kind.name,
                diagnostic = reason.diagnostic,
                baselineMainMtime = baselineMainMtime,
            )
            val payload = json.encodeToString(RecoverySnapshotWirePayload.serializer(), wire)
            fileManager.writeAtomic(meta.absolutePath) { output ->
                output.write(payload.toByteArray(Charsets.UTF_8))
            }
        }

    override suspend fun findProposable(itemId: String): RecoverySnapshotMeta? = withContext(Dispatchers.IO) {
        val main = mainFile(itemId)
        if (!main.exists()) {
            // 본 파일 부재 — orphan. mtime 비교보다 먼저 판정해야 "기록 시점에도 부재"
            // (기준선 0L) 와 우연히 동률이 되는 오판정을 막는다.
            deletePayloadAndMeta(itemId)
            return@withContext null
        }

        val meta = metaFile(itemId)
        if (!meta.exists() || !payloadFile(itemId).exists()) {
            // meta 또는 payload 가 없는 불완전 쌍 — 커밋되지 않았거나(meta 부재) 부분
            // 소거로 짝이 깨졌다(payload 부재, 예: deleteQuietly 의 payload 삭제 성공 +
            // meta 삭제 실패 조합). 어느 쪽이든 제시 불가이므로 소거한다.
            deletePayloadAndMeta(itemId)
            return@withContext null
        }

        val wire = try {
            val text = meta.readText(Charsets.UTF_8)
            json.decodeFromString(RecoverySnapshotWirePayload.serializer(), text)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.w(TAG, "Unreadable recovery meta, culling: ${meta.absolutePath}", e)
            deletePayloadAndMeta(itemId)
            return@withContext null
        }

        val currentMainMtime = main.lastModified()
        if (currentMainMtime == wire.baselineMainMtime) {
            RecoverySnapshotMeta(
                failedAt = wire.failedAt,
                reason = SaveFailureReason(SaveFailureKind.fromName(wire.kind), wire.diagnostic),
            )
        } else {
            // 계보 단절 — 그 사이 다른 저장이 본 파일을 갱신했거나(전진) 시각이
            // 역행했다. 어느 쪽이든 이 사이드카는 더 이상 본 파일의 실패 시점을
            // 대변하지 않으므로 소거한다.
            deletePayloadAndMeta(itemId)
            null
        }
    }

    override suspend fun readDocument(itemId: String): Document? = withContext(Dispatchers.IO) {
        try {
            fileManager.readStream(payloadFile(itemId).absolutePath) { input ->
                serializer.deserializeForRecovery(input)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.w(
                TAG,
                "Unreadable recovery snapshot payload, culling: ${payloadFile(itemId).absolutePath}",
                e,
            )
            deletePayloadAndMeta(itemId)
            null
        }
    }

    override suspend fun clear(itemId: String): Unit = withContext(Dispatchers.IO) {
        deletePayloadAndMeta(itemId)
    }

    override suspend fun purgeOrphans(liveItemIds: Set<String>): Unit = withContext(Dispatchers.IO) {
        val files = recoveryDir().listFiles() ?: return@withContext
        val orphanIds = files.asSequence()
            .mapNotNull { extractItemId(it.name) }
            .filter { it !in liveItemIds }
            .toSet()
        orphanIds.forEach { deletePayloadAndMeta(it) }
    }

    /** 파일 이름에서 접미사를 벗겨 itemId 를 복원한다 — 어느 접미사도 아니면 `null`. */
    private fun extractItemId(fileName: String): String? = when {
        fileName.endsWith(META_SUFFIX) -> fileName.removeSuffix(META_SUFFIX)
        fileName.endsWith(PAYLOAD_SUFFIX) -> fileName.removeSuffix(PAYLOAD_SUFFIX)
        else -> null
    }

    /** payload + meta 를 함께 소거한다 (멱등, best-effort — 실패는 로그만). */
    private fun deletePayloadAndMeta(itemId: String) {
        deleteQuietly(payloadFile(itemId))
        deleteQuietly(metaFile(itemId))
    }

    private fun deleteQuietly(file: File) {
        if (file.exists() && !file.delete()) {
            Log.w(TAG, "Failed to delete recovery sidecar file: ${file.absolutePath}")
        }
    }
}

/**
 * [SidecarRecoverySnapshotStore] meta 파일의 wire 페이로드.
 *
 * [baselineMainMtime] 은 사이드카 기록 시점 본 `.dnote` 파일의 mtime(부재 시 0L) —
 * [RecoverySnapshotStore] 의 도메인 소비자에게는 노출되지 않는 내부 대조 필드다.
 *
 * [kind] · [diagnostic] 이 원인의 정본이다(없거나 모르는 이름이면 [SaveFailureKind.UNKNOWN]).
 * [reason] 은 **구 판독기 호환 전용**이며 이 판독기는 읽지 않는다 — 분류 도입 전 빌드의 판독기는 이 키를
 * 기본값 없이 요구해, 키가 빠지면 meta 를 손상으로 보고 payload 까지 지운다. 같은 기기에 그 빌드가 다시
 * 설치돼도 복구 사본이 지워지지 않게 분류 이름을 써 둔다(경로 · 문서 ID 는 담지 않는다).
 */
@Serializable
private data class RecoverySnapshotWirePayload(
    val failedAt: Long,
    val reason: String = "",
    val kind: String? = null,
    val diagnostic: String? = null,
    val baselineMainMtime: Long,
)
