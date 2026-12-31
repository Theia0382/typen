package com.starpiece.typen.data.library.index

import com.starpiece.typen.files.FileManager
import com.starpiece.typen.core.storage.serializer.typen.TypenFormat
import com.starpiece.typen.core.storage.serializer.typen.TypenManifest
import com.starpiece.typen.domain.library.model.LibraryItem
import com.starpiece.typen.platform.logging.api.Logger
import com.starpiece.typen.platform.logging.api.NoOpLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.zip.ZipInputStream

/**
 * `library_index.json` 영속화 + 자가 복구 스토어
 *
 * # 책임 (SRP)
 *
 * - `library_index.json` 파일 I/O (load / save)
 * - 손상 인덱스 → null 반환 (호출자가 [rebuildFromScan] 결정)
 * - 라이브러리 디렉토리 스캔 + .typen manifest 부분 파싱 → [LibraryIndexFile] 재구성
 *
 * # 위치
 *
 * - 인덱스 파일: 라이브러리 디렉토리(`baseDirProvider()` — 운영 결선은 `filesDir/library`)의 `library_index.json`
 * - 라이브러리 .typen: 앱 전용 내부 baseDir ([com.starpiece.typen.data.library.LibraryFiles.getDefaultDirectory])
 *
 * # Atomic Write
 *
 * `save()` 는 [FileManager.writeAtomic] (path 모드)을 그대로 활용합니다 — DRY.
 * tmp 작성 → 목적지로 원자 rename (성공 시 tmp 는 남지 않고, 실패 시 best-effort 삭제).
 * 부모 디렉토리 자동 생성.
 *
 * # 손상 처리
 *
 * `load()` 가 파싱 실패 시 손상 파일을 `library_index.json.corrupted-{timestamp}` 로 백업한 뒤
 * `null` 을 반환합니다. 호출자는 `null` 을 받으면 [rebuildFromScan] 으로 자가 복구해야 합니다.
 * 백업은 항상 최신 1개만 보존됩니다 — 새 백업 생성 시 기존 백업을 먼저 삭제합니다
 * ([backupCorruptedIndex]) — 이벤트 구동이라 별도 sweep 없이 생성 시점 정리로 충분합니다.
 *
 * 또한 `schemaVersion` 이 [LibraryIndexFile.CURRENT_SCHEMA_VERSION] 보다 큰 경우 (forward incompat)
 * 동일하게 손상 처리합니다 — 버전 간 이행 경로는 없습니다.
 *
 * # manifest 부분 파싱
 *
 * `.typen` 은 ZIP 컨테이너로, 내부 entry 순서는 mimetype → media → document.json → manifest.json —
 * manifest 가 **마지막** entry다. [ZipInputStream] 은 entry 단위 순차 읽기만 지원하므로,
 * manifest.json 에 도달하려면 그 앞의 모든 entry(media·document.json)를 `closeEntry()` 로
 * 끝까지 읽어 넘겨야 한다 — 디스크 I/O 는 회피되지 않는다. 회피되는 것은 document.json 의
 * JSON 역직렬화 비용뿐이다(그 내용을 읽고 버릴 뿐 파싱하지 않는다).
 *
 * # 동시성
 *
 * 본 스토어는 Mutex 를 보유하지 않습니다. 호출자 ([com.starpiece.typen.data.library.LocalLibraryRepository])
 * 가 자체 Mutex 로 직렬화합니다 (단일 사용자 가정).
 *
 * @param fileManager Atomic write 위임 ([FileManager.writeAtomic])
 * @param json prettyPrint = true 인덱스 전용 Json
 * @param manifestJson ignoreUnknownKeys = true .typen manifest 부분 파싱용 Json (1.0/1.1 양립)
 * @param baseDirProvider 라이브러리 디렉토리 제공자 — `.typen` 스캔과 인덱스 파일 위치가 함께 쓰는 단일 경로 (테스트 주입성)
 *
 * @see LibraryIndexFile
 * @see com.starpiece.typen.data.library.LocalLibraryRepository
 * @param logger 인덱스 손상 · 백업 · manifest 해석 실패를 남기는 로깅 포트
 */
class LibraryIndexStore(
 private val fileManager: FileManager,
 private val json: Json,
 private val manifestJson: Json,
 private val baseDirProvider: () -> File,
 private val logger: Logger = NoOpLogger,
) {

 companion object {
 private const val TAG = "LibraryIndexStore"

 /** 인덱스 파일 이름. */
 private const val INDEX_FILE_NAME = "library_index.json"

 /** 손상 파일 백업 prefix. `{INDEX_FILE_NAME}.corrupted-{timestamp}` 형식. */
 private const val CORRUPTED_SUFFIX_PREFIX = ".corrupted-"
 }

 /**
 * 인덱스 파일 절대 경로.
 *
 * 라이브러리 디렉토리([baseDirProvider])의 `library_index.json` — 본문 `.typen` 과 같은 디렉토리다.
 * 디렉토리는 `save()` 호출 시 [FileManager.writeAtomic] 가 자동 생성합니다.
 */
 private val indexPath: String
 get() = File(baseDirProvider(), INDEX_FILE_NAME).absolutePath

 /**
 * 인덱스 파일을 읽어 [LibraryIndexFile] 로 역직렬화합니다.
 *
 * # 반환 정책
 *
 * - 파일 부재 (첫 실행): `null`
 * - JSON 파싱 실패 (손상): 손상 파일 백업 + `null`
 * - schemaVersion mismatch (`> CURRENT_SCHEMA_VERSION`): 손상과 동일 처리 (백업 + `null`)
 *
 * 호출자 ([com.starpiece.typen.data.library.LocalLibraryRepository]) 는 `null` 수신 시
 * [rebuildFromScan] 으로 자가 복구를 수행해야 합니다.
 *
 * @return 로드된 [LibraryIndexFile] 또는 부재/손상 시 `null`
 */
 suspend fun load(): LibraryIndexFile? = withContext(Dispatchers.IO) {
 val file = File(indexPath)
 if (!file.exists() || !file.isFile) {
 return@withContext null
 }

 val text = try {
 file.readText(Charsets.UTF_8)
 } catch (e: java.io.IOException) {
 logger.warning(TAG, "Failed to read index file: $indexPath", e)
 return@withContext null
 }

 val parsed: LibraryIndexFile = try {
 json.decodeFromString(LibraryIndexFile.serializer(), text)
 } catch (e: kotlinx.serialization.SerializationException) {
 logger.warning(TAG, "Corrupted index JSON, backing up: $indexPath", e)
 backupCorruptedIndex(file)
 return@withContext null
 } catch (e: IllegalArgumentException) {
 // LibraryItem.init require 검증 실패 등
 logger.warning(TAG, "Invalid index content, backing up: $indexPath", e)
 backupCorruptedIndex(file)
 return@withContext null
 }

 // schemaVersion forward incompat 검증
 if (parsed.schemaVersion > LibraryIndexFile.CURRENT_SCHEMA_VERSION) {
 logger.warning(
 TAG,
 "Unsupported schemaVersion=${parsed.schemaVersion} (current=" +
 "${LibraryIndexFile.CURRENT_SCHEMA_VERSION}), backing up"
 )
 backupCorruptedIndex(file)
 return@withContext null
 }

 parsed
 }

 /**
 * [LibraryIndexFile] 을 atomic write 로 인덱스 파일에 저장합니다.
 *
 * `modifiedAt` 필드를 현재 시각 (ISO-8601 UTC) 으로 자동 갱신합니다.
 *
 * @param index 저장할 인덱스 (items + schemaVersion)
 */
 suspend fun save(index: LibraryIndexFile) {
 val toWrite = index.copy(
 schemaVersion = LibraryIndexFile.CURRENT_SCHEMA_VERSION,
 modifiedAt = nowIsoUtc()
 )
 val payload = json.encodeToString(LibraryIndexFile.serializer(), toWrite)
 fileManager.writeAtomic(indexPath) { os ->
 os.write(payload.toByteArray(Charsets.UTF_8))
 }
 }

 /**
 * 라이브러리 디렉토리의 `.typen` 파일을 스캔하여 [LibraryIndexFile] 을 재구성합니다.
 *
 * 자가 복구의 핵심 경로 — 인덱스 부재/손상 시 호출됩니다.
 *
 * 알고리즘:
 * 1. baseDir 의 `.typen` 파일 목록 수집
 * 2. 각 파일의 manifest.json 부분 파싱 → [LibraryItem] 생성
 * - id = `file.nameWithoutExtension` (UUID 보장, fileName = `{uuid}.typen`)
 * - displayName = `manifest.displayName.ifBlank { id }` (1.0 파일 호환)
 * - createdAt / modifiedAt = manifest ISO-8601 → epochMillis 변환 (실패 시 file.lastModified)
 * 3. 손상 .typen (parse 실패) 는 무시 (null 반환)
 *
 * @return 스캔 결과로 재구성된 [LibraryIndexFile] (빈 목록도 가능)
 */
 suspend fun rebuildFromScan(): LibraryIndexFile = withContext(Dispatchers.IO) {
 val files = scanTypenFiles()
 val items = files.mapNotNull { parseManifestFromTypen(it) }
 LibraryIndexFile(
 schemaVersion = LibraryIndexFile.CURRENT_SCHEMA_VERSION,
 items = items,
 modifiedAt = nowIsoUtc()
 )
 }

 /**
 * 단일 `.typen` 파일에서 manifest 부분 파싱으로 [LibraryItem] 을 추출합니다.
 *
 * [com.starpiece.typen.data.library.LocalLibraryRepository] 의 reconcile 단계에서
 * orphan 파일을 인덱스에 흡수할 때도 사용합니다.
 *
 * @param file `.typen` 파일 (확장자 보장 안 됨, 호출자 책임)
 * @return 복원된 [LibraryItem] 또는 손상/검증 실패 시 `null`
 */
 suspend fun parseManifestFromTypen(file: File): LibraryItem? = withContext(Dispatchers.IO) {
 val manifest = readManifest(file) ?: return@withContext null
 try {
 buildLibraryItem(file, manifest)
 } catch (e: IllegalArgumentException) {
 // LibraryItem.init require 실패 (예: manifest 시각이 음수 epoch)
 logger.warning(TAG, "Invalid manifest in ${file.name}: ${e.message}")
 null
 }
 }

 /**
 * 단일 `.typen` 파일의 manifest.json 항목을 부분 파싱합니다 — manifest 앞의 항목은 읽어 넘기고 해석하지
 * 않습니다(클래스 KDoc "# manifest 부분 파싱").
 *
 * [parseManifestFromTypen] 가 이 결과로 [LibraryItem] 을 만듭니다.
 *
 * @param file `.typen` 파일 (확장자 보장 안 됨, 호출자 책임)
 * @return 해석한 [TypenManifest], manifest 항목이 없거나 ZIP · JSON · I/O 실패 · [TypenManifest] 제약 위반이면 `null`
 */
 private suspend fun readManifest(file: File): TypenManifest? = withContext(Dispatchers.IO) {
 try {
 ZipInputStream(file.inputStream()).use { zip ->
 var entry = zip.nextEntry
 while (entry != null) {
 if (entry.name == TypenFormat.MANIFEST_ENTRY_NAME) {
 val bytes = zip.readBytes()
 return@use manifestJson.decodeFromString(
 TypenManifest.serializer(),
 bytes.decodeToString()
 )
 }
 zip.closeEntry()
 entry = zip.nextEntry
 }
 null // manifest.json 없음 → 손상 .typen
 }
 } catch (e: kotlinx.serialization.SerializationException) {
 logger.warning(TAG, "Failed to parse manifest from ${file.name}: ${e.message}")
 null
 } catch (e: IllegalArgumentException) {
 // TypenManifest.init require 실패
 logger.warning(TAG, "Invalid manifest in ${file.name}: ${e.message}")
 null
 } catch (e: java.util.zip.ZipException) {
 logger.warning(TAG, "Corrupted ZIP for ${file.name}: ${e.message}")
 null
 } catch (e: java.io.IOException) {
 logger.warning(TAG, "I/O failure reading ${file.name}: ${e.message}")
 null
 }
 }

 // ------------------------------------------------------------
 // 내부 헬퍼
 // ------------------------------------------------------------

 /**
 * [TypenManifest] + 파일 메타데이터로 [LibraryItem] 을 구성합니다.
 *
 * - `id`: `file.nameWithoutExtension` (fileName = `{uuid}.typen` 보장)
 * - `displayName`: manifest.displayName 또는 빈 문자열일 시 id (UUID) 로 fallback
 * - `sourceUri`: `file.absolutePath`
 * - `createdAt` / `modifiedAt`: manifest ISO-8601 → epoch millis (실패 시 `file.lastModified()`)
 *
 * `LibraryItem.init` require (modifiedAt >= createdAt) 위반 시 `IllegalArgumentException`
 * 이 발생하며, 호출자 [parseManifestFromTypen] 에서 catch 하여 `null` 을 반환합니다.
 */
 private fun buildLibraryItem(file: File, manifest: TypenManifest): LibraryItem {
 val id = file.nameWithoutExtension
 val fallbackMillis = file.lastModified().coerceAtLeast(0L)
 val createdMillis = manifest.createdAt.toEpochMillisOrElse(fallbackMillis)
 val modifiedMillis = manifest.modifiedAt.toEpochMillisOrElse(fallbackMillis)
 .coerceAtLeast(createdMillis) // LibraryItem.init: modifiedAt >= createdAt

 // orphan 흡수 / rebuild 시 자가 복구 — file.length() 로 fileSize 채움
 val fileSize: Long? = try {
 if (file.exists() && file.isFile) file.length() else null
 } catch (e: SecurityException) {
 null
 }

 return LibraryItem(
 id = id,
 displayName = manifest.displayName.ifBlank { id },
 sourceUri = file.absolutePath,
 createdAt = createdMillis,
 modifiedAt = modifiedMillis,
 fileSize = fileSize,
 )
 }

 /**
 * 라이브러리 디렉토리에서 `.typen` 확장자 파일만 수집합니다.
 */
 private fun scanTypenFiles(): List<File> {
 val baseDir = baseDirProvider()
 if (!baseDir.exists() || !baseDir.isDirectory) {
 return emptyList()
 }
 return baseDir.listFiles()
 ?.filter { it.isFile && it.name.endsWith(TypenFormat.EXTENSION_WITH_DOT) }
 ?: emptyList()
 }

 /**
 * 손상 인덱스 파일을 `library_index.json.corrupted-{epochMillis}` 로 rename 합니다.
 *
 * rename 실패 (권한 / 디스크 부족) 시 로그만 남기고 무시 — 다음 save 호출 시 덮어쓰기됨.
 *
 * # 보존 상한 1
 *
 * 새 백업을 만들기 전 기존 백업을 모두 지운다 ([deleteExistingCorruptedBackups]) — 손상
 * 로드는 드문 이벤트라 별도 sweep 루틴 없이 생성 시점 정리만으로 무기한 누적을 막는다.
 * rename 실패 회차에는 구 백업도 남지 않는다(선삭제 순서의 의도된 처분 — 손상 로드가
 * 드문 이벤트라는 전제 위에서 진단 사료보다 상한 1 유지를 우선한다).
 */
 private fun backupCorruptedIndex(file: File) {
 deleteExistingCorruptedBackups(file)
 val backup = File(file.parentFile, "${file.name}$CORRUPTED_SUFFIX_PREFIX${System.currentTimeMillis()}")
 try {
 if (!file.renameTo(backup)) {
 logger.warning(TAG, "Failed to rename corrupted index to: ${backup.absolutePath}")
 } else {
 logger.info(TAG, "Backed up corrupted index to: ${backup.absolutePath}")
 }
 } catch (e: SecurityException) {
 logger.warning(TAG, "SecurityException backing up corrupted index", e)
 }
 }

 /**
 * [file] 에 대한 기존 손상 백업(`{file.name}.corrupted-*`)을 전부 삭제한다 — 최신 1개만
 * 보존하는 규율의 집행부. rename 실패로 백업 자체가 생기지 않은 회차는 지울 대상이 없어
 * no-op 이다.
 */
 private fun deleteExistingCorruptedBackups(file: File) {
 val parent = file.parentFile ?: return
 val prefix = "${file.name}$CORRUPTED_SUFFIX_PREFIX"
 val stale = parent.listFiles { candidate -> candidate.isFile && candidate.name.startsWith(prefix) }
 ?: return
 stale.forEach { old ->
 if (!old.delete()) {
 logger.warning(TAG, "Failed to delete stale corrupted index backup: ${old.absolutePath}")
 }
 }
 }

 /** 현재 시각을 ISO-8601 UTC 문자열로 반환. */
 private fun nowIsoUtc(): String =
 DateTimeFormatter.ISO_INSTANT.format(Instant.now())

 /**
 * ISO-8601 문자열을 epoch millis 로 변환. 실패 시 [fallback] 반환.
 */
 private fun String.toEpochMillisOrElse(fallback: Long): Long = try {
 if (isBlank()) fallback else Instant.parse(this).toEpochMilli()
 } catch (e: Exception) {
 fallback
 }
}
