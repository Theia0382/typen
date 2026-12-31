package com.starpiece.typen.data.library

import com.starpiece.typen.core.document.body.bodyKeys
import com.starpiece.typen.core.document.body.BodyOrigins
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.repository.OpenedDocument
import com.starpiece.typen.files.FileManager
import com.starpiece.typen.core.storage.serializer.OpenMode
import com.starpiece.typen.core.storage.serializer.typen.TypenDocumentSerializer
import com.starpiece.typen.domain.library.model.SaveFailureKind
import com.starpiece.typen.domain.library.model.SaveFailureReason
import com.starpiece.typen.domain.library.repository.RecoverySnapshotMeta
import com.starpiece.typen.domain.library.repository.RecoverySnapshotStore
import com.starpiece.typen.platform.logging.api.Logger
import com.starpiece.typen.platform.logging.api.NoOpLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * [RecoverySnapshotStore] 의 사이드카 파일 기반 구현.
 *
 * `filesDir/library/recovery/` 전용 하위 디렉토리에 항목당 최대 2 파일을 둔다 — payload
 * (`{itemId}.typen.recovery`, 완전 `.typen` 컨테이너 사본)와 meta(`{itemId}.typen.recovery-meta`,
 * 소형 JSON). 두 파일 모두 `.typen` 으로 끝나지 않아, 라이브러리 인덱스 자가 복구 스캔
 * (`.typen` 확장자 필터 + 비재귀 `listFiles()`)이 이 하위 디렉토리와 그 안 파일을 자연히
 * 건드리지 않는다.
 *
 * # 2 파일 커밋 프로토콜
 *
 * [record] 는 4 단계로 진행한다: (1) 본 `.typen` 의 현재 mtime 을 기준선으로 캡처, (2) 기존
 * meta 를 먼저 삭제해 구 세대를 무효화, (3) payload 기록, (4) meta 기록. meta 를 **먼저
 * 지우는 이유**는 2 세대 이상 교체 시의 중단 창을 없애기 위해서다 — payload 만 새로 쓰고
 * meta 가 구 세대인 채로 중단되면, "meta 는 있는데 payload 가 최신"인 판정 불가 상태가
 * 남는다. meta 를 먼저 지우면 어떤 중단 지점에서도 상태가 "meta 부재 = 불완전 쌍"으로
 * 축약되어 다음 조회의 소거가 정확해진다. 이 순서상 meta 는 항상 그 시점의 payload 가
 * 완전히 쓰인 뒤에만 존재한다 — **meta 의 존재가 유효한 쌍의 커밋 포인트**다.
 *
 * # 세대 대조 (제시 판정)
 *
 * meta 는 기록 시점 본 `.typen` 의 mtime(기준선)을 함께 보유한다. [findProposable] 은
 * 현재 본 파일의 mtime 을 그 기준선과 비교해, 같으면(본 파일이 실패 당시 그대로) 제시하고
 * 다르면(그 사이 다른 저장이 본 파일을 갱신했거나 시각이 역행했다) 계보가 끊긴 것으로
 * 보아 소거한다. 본 파일이 아예 없는 경우는 이 비교보다 먼저 판정한다 — 그러지 않으면
 * "기록 당시에도 본 파일이 없었던"(기준선 0) 상태와 "현재도 본 파일이 없는" 상태가 우연히
 * 동률이 되어, 본 파일이 없는데도 사이드카가 제시되는 오판정이 생긴다.
 *
 * # 비승계 재기록과 계보 이월
 *
 * 이름 변경은 본 파일을 편집 내용과 무관하게 다시 쓴다 — 그 쓰기도 본 파일 mtime 을 바꾸므로, 그대로 두면
 * [findProposable] 이 계보 단절로 보고 미선택 사이드카를 소거한다. [rewriteMainPreservingLineage] 는 쓰기 직전
 * mtime 이 meta 기준선과 같을 때(제시 가능한 계보)만 쓰기 뒤 mtime 으로 기준선을 옮긴다. meta 의 나머지
 * 필드(실패 시각 · 원인)는 그대로 둔다. 기준선이 이미 어긋난 사이드카 · 불완전 쌍 · 해석할 수 없는 meta 는
 * 옮기지 않는다 — 다음 판정이 지금처럼 소거한다. 쓰기 자체가 실패하면 아무것도 옮기지 않는다.
 *
 * # 잠금
 *
 * 모든 연산은 이 저장소의 잠금 하나([lock])로 직렬화된다 — 저장 실패 기록([record])이 이월의 "읽기 → 쓰기 →
 * 기준선 갱신" 사이에 끼어 옛 meta 로 새 meta 를 덮거나, 이월이 기록의 "기준선 캡처 → meta 기록" 사이에 끼어
 * 옛 기준선의 meta 가 남는 창을 닫는다. 잠금은 인스턴스마다 하나이므로 이 직렬화는 같은 라이브러리 디렉터리를
 * 다루는 소비자가 모두 한 인스턴스(DI singleton)를 공유할 때 성립한다. 잠금은 IO 전환 **안쪽**에서 연다 — Editor
 * 화면이 사라질 때 Main 을 막은 채 기다리는 저장 사슬이 [record] 를 지나므로, 획득 대기 · 보유 · 해제가 Main 을
 * 요구하면 교착한다 (library Spec LIB-INV12 와 같은 이유). [rewriteMainPreservingLineage] 는 호출자의 쓰기를 잠금을
 * 쥔 채 실행한다 — 호출자(Library 저장소의 이름 변경)는 자기 저장소 잠금을 먼저 쥐고 이 잠금을 잡으며, 이 잠금을
 * 쥔 채 Library 저장소 잠금을 요구하는 경로는 없다. 잠금은 재진입을 허용하지 않으므로 그 쓰기 안에서 이 저장소의
 * 연산을 다시 부르면 교착한다(이름 변경의 쓰기는 본문 저장소만 부른다).
 *
 * # 손상 처분
 *
 * [readDocument] 의 읽기 실패(손상된 payload)와 [findProposable] 의 손상된 meta(파싱
 * 실패)는 모두 그 사이드카 양 파일을 저장소 스스로 소거한 뒤 `null` 을 반환한다 —
 * "제시 불가 = 소거" 로 통일한다. 어느 쪽이든 복구 수단이 없는 상태이므로, 소거하지
 * 않고 남겨두면 재진입마다 다시 판정을 시도할 뿐 아니라 완전 `.typen` 컨테이너 사본인
 * payload 가 회수 경로 없이 영구 잔존한다.
 *
 * # 본 `.typen` 명명 규약 소비
 *
 * [mainFileNameProvider] 는 본 라이브러리 파일의 이름 파생 규약
 * ([com.starpiece.typen.data.library.LibraryFiles.generateLibraryFileName]) 을 함수
 * 참조로 주입받는다 — 이 저장소가 `"$itemId.typen"` 형태 문자열을 직접 조립하면, 명명
 * 규약이 바뀔 때 이 클래스가 조용히 어긋나는 중복 지식이 생긴다. [FileManager] 는 경로 배치를 모르는 파일
 * 연산이라 그 파생 메서드가 없다 — 명명 규약은 [com.starpiece.typen.data.library.LibraryFiles] 가 갖고, 이 저장소는
 * 함수 참조로만 소비한다.
 *
 * @property fileManager atomic write/read 위임 대상([FileManager.writeAtomic])
 * @property serializer .typen payload 직렬화/복구 역직렬화 —
 *   [TypenDocumentSerializer.serialize] / [TypenDocumentSerializer.openForRecovery]
 * @property json meta payload 직렬화용 Json
 * @property baseDirProvider 라이브러리 디렉토리 제공자 — `recovery/` 하위 디렉토리가 이
 *   경로 아래 위치한다([com.starpiece.typen.data.library.MarkerFileSaveFailureStore] 와
 *   동형의 경로 SSoT 주입)
 * @property mainFileNameProvider 항목 ID → 본 `.typen` 파일 이름 파생 함수(소비 전용)
 * @property logger 스냅샷 계보 · 정리 실패를 남기는 로깅 포트
 */
class SidecarRecoverySnapshotStore(
    private val fileManager: FileManager,
    private val serializer: TypenDocumentSerializer,
    private val json: Json,
    private val baseDirProvider: () -> File,
    private val mainFileNameProvider: (String) -> String,
    private val logger: Logger = NoOpLogger,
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

        /** payload 접미사 — `.typen` 으로 끝나지 않아 인덱스 스캔 필터를 자연히 벗어난다. */
        private const val PAYLOAD_SUFFIX = ".typen.recovery"

        /** meta 접미사. */
        private const val META_SUFFIX = ".typen.recovery-meta"
    }

    /** 이 저장소의 모든 연산을 직렬화하는 잠금 — 클래스 KDoc "# 잠금". IO 전환 안쪽에서만 연다. */
    private val lock = Mutex()

    private fun recoveryDir(): File = File(baseDirProvider(), RECOVERY_DIR_NAME)

    private fun mainFile(itemId: String): File = File(baseDirProvider(), mainFileNameProvider(itemId))

    private fun payloadFile(itemId: String): File = File(recoveryDir(), "$itemId$PAYLOAD_SUFFIX")

    private fun metaFile(itemId: String): File = File(recoveryDir(), "$itemId$META_SUFFIX")

    override suspend fun record(
        itemId: String,
        document: Document,
        origins: BodyOrigins,
        failedAt: Long,
        reason: SaveFailureReason,
    ): Unit =
        withContext(Dispatchers.IO) { lock.withLock {
            val main = mainFile(itemId)
            // 1. 본 파일 현재 mtime 을 기준선으로 캡처 (부재 시 0L).
            val baselineMainMtime = if (main.exists()) main.lastModified() else 0L

            // 2. 구 meta 선삭제 — 구 세대를 먼저 무효화해 중단 창을 없앤다.
            val meta = metaFile(itemId)
            if (meta.exists() && !meta.delete()) {
                logger.warning(TAG, "Failed to delete stale recovery meta before re-record: ${meta.absolutePath}")
            }

            // 3. payload 기록 — 완전 .typen 컨테이너 사본 (media 포함).
            fileManager.writeAtomic(payloadFile(itemId).absolutePath) { output ->
                serializer.serialize(document, origins, output)
            }

            // 4. meta 기록 — 이 시점부터 쌍이 유효하다 (커밋 포인트).
            val wire = RecoverySnapshotWirePayload(
                failedAt = failedAt,
                reason = reason.kind.name,
                kind = reason.kind.name,
                diagnostic = reason.diagnostic,
                baselineMainMtime = baselineMainMtime,
            )
            writeMeta(itemId, wire)
        } }

    override suspend fun findProposable(itemId: String): RecoverySnapshotMeta? = withContext(Dispatchers.IO) { lock.withLock {
        // 경로를 얻는 일까지 감싼다 — 포트 계약은 "협조적 취소를 제외하면 던지지 않는다"
        try {
            proposableOrCull(itemId)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warning(TAG, "Recovery snapshot lookup failed, treating as not proposable: itemId=$itemId", e)
            null
        }
    } }

    /** [findProposable] 의 판정 — 잠금 안에서 부른다. 제시할 수 없는 사이드카는 소거하고 `null`. */
    private fun proposableOrCull(itemId: String): RecoverySnapshotMeta? {
        val main = mainFile(itemId)
        if (!main.exists()) {
            // 본 파일 부재 — orphan. mtime 비교보다 먼저 판정해야 "기록 시점에도 부재"
            // (기준선 0L) 와 우연히 동률이 되는 오판정을 막는다.
            deletePayloadAndMeta(itemId)
            return null
        }

        val meta = metaFile(itemId)
        if (!meta.exists() || !payloadFile(itemId).exists()) {
            // meta 또는 payload 가 없는 불완전 쌍 — 커밋되지 않았거나(meta 부재) 부분
            // 소거로 짝이 깨졌다(payload 부재, 예: deleteQuietly 의 payload 삭제 성공 +
            // meta 삭제 실패 조합). 어느 쪽이든 제시 불가이므로 소거한다.
            deletePayloadAndMeta(itemId)
            return null
        }

        val wire = try {
            readMeta(meta)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warning(TAG, "Unreadable recovery meta, culling: ${meta.absolutePath}", e)
            deletePayloadAndMeta(itemId)
            return null
        }

        val currentMainMtime = main.lastModified()
        return if (currentMainMtime == wire.baselineMainMtime) {
            RecoverySnapshotMeta(
                failedAt = wire.failedAt,
                reason = SaveFailureReason(SaveFailureKind.fromName(wire.kind), wire.diagnostic),
            )
        } else {
            // 계보 단절 — 그 사이 다른 저장이 본 파일을 갱신했거나(전진) 시각이
            // 역행했다. 어느 쪽이든 이 사이드카는 더 이상 본 파일의 실패 시점을
            // 대변하지 않으므로 소거한다.
            logger.debug(TAG, "lineage broken, culling: itemId=$itemId")
            deletePayloadAndMeta(itemId)
            null
        }
    }

    override suspend fun <T> rewriteMainPreservingLineage(itemId: String, write: suspend () -> T): T =
        withContext(Dispatchers.IO) { lock.withLock {
            // 1. 쓰기 직전 — 제시 가능한 계보(본 파일 · 완전한 쌍 · 해석 가능한 meta · 기준선 = 현재 mtime)면 이월 대상.
            //    경로를 얻지 못한 실패도 계보 기록의 실패라 흡수한다 — 호출자의 쓰기를 막지 않는다.
            val carry: RecoverySnapshotWirePayload? = try {
                val main = mainFile(itemId)
                val meta = metaFile(itemId)
                if (main.exists() && meta.exists() && payloadFile(itemId).exists()) {
                    readMeta(meta).takeIf { it.baselineMainMtime == main.lastModified() }
                } else {
                    null
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                // 해석할 수 없는 meta · 얻지 못한 경로 — 옮기지 않는다(다음 판정이 손상으로 소거한다).
                logger.warning(TAG, "Unreadable recovery meta before main rewrite, not carrying: itemId=$itemId", e)
                null
            }

            // 2. 호출자의 쓰기 — 예외 · 취소는 그대로 전파하고 아무것도 옮기지 않는다.
            val result = write()

            // 3. 쓰기 뒤 mtime 으로 기준선을 옮긴다 — 나머지 필드는 그대로. 실패는 흡수한다.
            if (carry != null) {
                try {
                    writeMeta(itemId, carry.copy(baselineMainMtime = mainFile(itemId).lastModified()))
                    logger.debug(TAG, "lineage carried: itemId=$itemId")
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    logger.warning(TAG, "Failed to carry recovery lineage over main rewrite: itemId=$itemId", e)
                }
            }
            result
        } }

    override suspend fun readDocument(itemId: String): OpenedDocument? {
        // 연 payload — 열린 뒤 취소되면 withContext 가 돌려줄 값을 버리므로(즉시 취소 보장) 받을 쪽이 없다. 그때 여기서 닫는다.
        var opened: OpenedDocument? = null
        try {
            return withContext(Dispatchers.IO) { lock.withLock {
                try {
                    val path = payloadFile(itemId).absolutePath
                    // 3.x 판 payload 는 열기가 본문 항목을 읽지 않는다 — 전 원본을 읽어 본문 항목까지 검증해야 "손상 payload 는 소거
                    // 뒤 null" 이 본문 손상에도 성립한다. 검증은 단발 세션으로 해 원본을 남기지 않는다 — 무엇을 메모리에 둘지는
                    // 돌려받는 쪽(편집 세션의 상주 관리자)이 정한다.
                    fileManager.readFile(path) { file ->
                        serializer.openForRecovery(file, OpenMode.SINGLE_OPERATION).also { opened = it }
                    }.use { it.bodies.verify(it.document.bodyKeys()) }
                    opened = null
                    fileManager.readFile(path) { file ->
                        serializer.openForRecovery(file).also { opened = it }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    // 경로를 얻지 못한 실패도 이 갈래로 온다 — 로그와 소거가 경로를 다시 얻다 던지지 않게 한다.
                    logger.warning(TAG, "Unreadable recovery snapshot payload, culling: itemId=$itemId", e)
                    try {
                        deletePayloadAndMeta(itemId)
                    } catch (cullFailure: Throwable) {
                        logger.warning(TAG, "Failed to cull recovery snapshot: itemId=$itemId", cullFailure)
                    }
                    null
                }
            } }
        } catch (e: kotlinx.coroutines.CancellationException) {
            opened?.close()
            throw e
        }
    }

    override suspend fun clear(itemId: String): Unit = withContext(Dispatchers.IO) { lock.withLock {
        deletePayloadAndMeta(itemId)
    } }

    override suspend fun purgeOrphans(liveItemIds: Set<String>): Unit = withContext(Dispatchers.IO) { lock.withLock {
        val files = recoveryDir().listFiles() ?: return@withContext
        val orphanIds = files.asSequence()
            .mapNotNull { extractItemId(it.name) }
            .filter { it !in liveItemIds }
            .toSet()
        orphanIds.forEach { deletePayloadAndMeta(it) }
    } }

    /** meta 파일을 해석한다 — 읽기 · 해석 실패는 호출자에게 던진다. */
    private fun readMeta(meta: File): RecoverySnapshotWirePayload =
        json.decodeFromString(RecoverySnapshotWirePayload.serializer(), meta.readText(Charsets.UTF_8))

    /** [itemId] 의 meta 를 원자 쓰기로 기록한다 — meta 가 있다는 것이 유효한 쌍의 커밋 포인트다. */
    private suspend fun writeMeta(itemId: String, wire: RecoverySnapshotWirePayload) {
        val payload = json.encodeToString(RecoverySnapshotWirePayload.serializer(), wire)
        fileManager.writeAtomic(metaFile(itemId).absolutePath) { output ->
            output.write(payload.toByteArray(Charsets.UTF_8))
        }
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
            logger.warning(TAG, "Failed to delete recovery sidecar file: ${file.absolutePath}")
        }
    }
}

/**
 * [SidecarRecoverySnapshotStore] meta 파일의 wire 페이로드.
 *
 * [baselineMainMtime] 은 사이드카 기록 시점 본 `.typen` 파일의 mtime(부재 시 0L) —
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
