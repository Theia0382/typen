package com.starpiece.docunote.data.library.index

import android.content.Context
import android.util.Log
import com.starpiece.docunote.data.file.FileManager
import com.starpiece.docunote.data.serializer.dnote.DnoteFormat
import com.starpiece.docunote.data.serializer.dnote.DnoteManifest
import com.starpiece.docunote.domain.library.model.LibraryItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.zip.ZipInputStream

/**
 * `library_index.json` 영속화 + 자가 복구 스토어 (DOCUNOTE-134).
 *
 * # 책임 (SRP)
 *
 * - `library_index.json` 파일 I/O (load / save)
 * - 손상 인덱스 → null 반환 (호출자가 [rebuildFromScan] 결정)
 * - 라이브러리 디렉토리 스캔 + .dnote manifest 부분 파싱 → [LibraryIndexFile] 재구성
 *
 * # 위치 (Planning P1)
 *
 * - 인덱스 파일: `context.filesDir/library/library_index.json` (HLD §4.2 준수)
 * - 라이브러리 .dnote: 외부 baseDir (LocalFileManager 의 `getDefaultDirectory()`)
 *
 * # Atomic Write (Planning P7)
 *
 * `save()` 는 [FileManager.writeAtomic] (path 모드)을 그대로 활용합니다 — DRY.
 * tmp 작성 → 사용자 path 복사 → tmp 정리. 부모 디렉토리 자동 생성.
 *
 * # 손상 처리 (Planning P5)
 *
 * `load()` 가 파싱 실패 시 손상 파일을 `library_index.json.corrupted-{timestamp}` 로 백업한 뒤
 * `null` 을 반환합니다. 호출자는 `null` 을 받으면 [rebuildFromScan] 으로 자가 복구해야 합니다.
 *
 * 또한 `schemaVersion` 이 [LibraryIndexFile.CURRENT_SCHEMA_VERSION] 보다 큰 경우 (forward incompat)
 * 동일하게 손상 처리합니다 — 향후 마이그레이션 도입 시 본 로직을 변경합니다.
 *
 * # manifest 부분 파싱 (Planning §2.6 / §2.9)
 *
 * `.dnote` 는 ZIP 컨테이너로, 내부 entry 순서는 mimetype → media → document.json → manifest.json.
 * [ZipInputStream] 은 entry 단위로 순차 읽기를 지원하므로, manifest.json 을 만나면
 * 즉시 break 하여 document.json / media 의 디스크 I/O 를 회피합니다.
 *
 * # 동시성
 *
 * 본 스토어는 Mutex 를 보유하지 않습니다. 호출자 ([com.starpiece.docunote.data.library.LocalLibraryRepository])
 * 가 자체 Mutex 로 직렬화합니다 (Library Module HLD §10.2 단일 사용자 가정).
 *
 * @param context Application Context (filesDir 접근용)
 * @param fileManager Atomic write 위임 ([FileManager.writeAtomic])
 * @param json prettyPrint = true 인덱스 전용 Json (P6)
 * @param manifestJson ignoreUnknownKeys = true .dnote manifest 부분 파싱용 Json (1.0/1.1 양립)
 * @param baseDirProvider 라이브러리 .dnote 디렉토리 제공자 (테스트 주입성)
 *
 * @see LibraryIndexFile
 * @see com.starpiece.docunote.data.library.LocalLibraryRepository
 */
class LibraryIndexStore(
    private val context: Context,
    private val fileManager: FileManager,
    private val json: Json,
    private val manifestJson: Json,
    private val baseDirProvider: () -> File
) {

    companion object {
        private const val TAG = "LibraryIndexStore"

        /** 인덱스 파일 디렉토리 이름 (filesDir 내). */
        private const val INDEX_DIR_NAME = "library"

        /** 인덱스 파일 이름. */
        private const val INDEX_FILE_NAME = "library_index.json"

        /** 손상 파일 백업 prefix. `{INDEX_FILE_NAME}.corrupted-{timestamp}` 형식. */
        private const val CORRUPTED_SUFFIX_PREFIX = ".corrupted-"
    }

    /**
     * 인덱스 파일 절대 경로.
     *
     * `context.filesDir/library/library_index.json` (P1).
     * 디렉토리는 `save()` 호출 시 [FileManager.writeAtomic] 가 자동 생성합니다.
     */
    private val indexPath: String
        get() = File(File(context.filesDir, INDEX_DIR_NAME), INDEX_FILE_NAME).absolutePath

    /**
     * 인덱스 파일을 읽어 [LibraryIndexFile] 로 역직렬화합니다.
     *
     * # 반환 정책 (Planning §2.6)
     *
     * - 파일 부재 (첫 실행): `null`
     * - JSON 파싱 실패 (손상): 손상 파일 백업 + `null`
     * - schemaVersion mismatch (`> CURRENT_SCHEMA_VERSION`): 손상과 동일 처리 (백업 + `null`)
     *
     * 호출자 ([com.starpiece.docunote.data.library.LocalLibraryRepository]) 는 `null` 수신 시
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
            Log.w(TAG, "Failed to read index file: $indexPath", e)
            return@withContext null
        }

        val parsed: LibraryIndexFile = try {
            json.decodeFromString(LibraryIndexFile.serializer(), text)
        } catch (e: kotlinx.serialization.SerializationException) {
            Log.w(TAG, "Corrupted index JSON, backing up: $indexPath", e)
            backupCorruptedIndex(file)
            return@withContext null
        } catch (e: IllegalArgumentException) {
            // LibraryItem.init require 검증 실패 등
            Log.w(TAG, "Invalid index content, backing up: $indexPath", e)
            backupCorruptedIndex(file)
            return@withContext null
        }

        // schemaVersion forward incompat 검증 (P4)
        if (parsed.schemaVersion > LibraryIndexFile.CURRENT_SCHEMA_VERSION) {
            Log.w(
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
     * 라이브러리 디렉토리의 `.dnote` 파일을 스캔하여 [LibraryIndexFile] 을 재구성합니다.
     *
     * 자가 복구의 핵심 경로 — 인덱스 부재/손상 시 호출됩니다.
     *
     * 알고리즘:
     * 1. baseDir 의 `.dnote` 파일 목록 수집
     * 2. 각 파일의 manifest.json 부분 파싱 → [LibraryItem] 생성
     *    - id = `file.nameWithoutExtension` (UUID 보장, fileName = `{uuid}.dnote`)
     *    - displayName = `manifest.displayName.ifBlank { id }` (1.0 파일 호환)
     *    - createdAt / modifiedAt = manifest ISO-8601 → epochMillis 변환 (실패 시 file.lastModified)
     * 3. 손상 .dnote (parse 실패) 는 무시 (null 반환)
     *
     * @return 스캔 결과로 재구성된 [LibraryIndexFile] (빈 목록도 가능)
     */
    suspend fun rebuildFromScan(): LibraryIndexFile = withContext(Dispatchers.IO) {
        val files = scanDnoteFiles()
        val items = files.mapNotNull { parseManifestFromDnote(it) }
        LibraryIndexFile(
            schemaVersion = LibraryIndexFile.CURRENT_SCHEMA_VERSION,
            items = items,
            modifiedAt = nowIsoUtc()
        )
    }

    /**
     * 단일 `.dnote` 파일에서 manifest 부분 파싱으로 [LibraryItem] 을 추출합니다.
     *
     * [com.starpiece.docunote.data.library.LocalLibraryRepository] 의 reconcile 단계에서
     * orphan 파일을 인덱스에 흡수할 때도 사용합니다.
     *
     * @param file `.dnote` 파일 (확장자 보장 안 됨, 호출자 책임)
     * @return 복원된 [LibraryItem] 또는 손상/검증 실패 시 `null`
     */
    suspend fun parseManifestFromDnote(file: File): LibraryItem? = withContext(Dispatchers.IO) {
        try {
            ZipInputStream(file.inputStream()).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (entry.name == DnoteFormat.MANIFEST_ENTRY_NAME) {
                        val bytes = zip.readBytes()
                        val manifest = manifestJson.decodeFromString(
                            DnoteManifest.serializer(),
                            bytes.decodeToString()
                        )
                        return@use buildLibraryItem(file, manifest)
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
                null  // manifest.json 없음 → 손상 .dnote
            }
        } catch (e: kotlinx.serialization.SerializationException) {
            Log.w(TAG, "Failed to parse manifest from ${file.name}: ${e.message}")
            null
        } catch (e: IllegalArgumentException) {
            // DnoteManifest.init require / LibraryItem.init require 실패
            Log.w(TAG, "Invalid manifest in ${file.name}: ${e.message}")
            null
        } catch (e: java.util.zip.ZipException) {
            Log.w(TAG, "Corrupted ZIP for ${file.name}: ${e.message}")
            null
        } catch (e: java.io.IOException) {
            Log.w(TAG, "I/O failure reading ${file.name}: ${e.message}")
            null
        }
    }

    // ------------------------------------------------------------
    // 내부 헬퍼
    // ------------------------------------------------------------

    /**
     * [DnoteManifest] + 파일 메타데이터로 [LibraryItem] 을 구성합니다.
     *
     * - `id`: `file.nameWithoutExtension` (fileName = `{uuid}.dnote` 보장)
     * - `displayName`: manifest.displayName 또는 빈 문자열일 시 id (UUID) 로 fallback
     * - `sourceUri`: `file.absolutePath`
     * - `createdAt` / `modifiedAt`: manifest ISO-8601 → epoch millis (실패 시 `file.lastModified()`)
     *
     * `LibraryItem.init` require (modifiedAt >= createdAt) 위반 시 `IllegalArgumentException`
     * 이 발생하며, 호출자 [parseManifestFromDnote] 에서 catch 하여 `null` 을 반환합니다.
     */
    private fun buildLibraryItem(file: File, manifest: DnoteManifest): LibraryItem {
        val id = file.nameWithoutExtension
        val fallbackMillis = file.lastModified().coerceAtLeast(0L)
        val createdMillis = manifest.createdAt.toEpochMillisOrElse(fallbackMillis)
        val modifiedMillis = manifest.modifiedAt.toEpochMillisOrElse(fallbackMillis)
            .coerceAtLeast(createdMillis)  // LibraryItem.init: modifiedAt >= createdAt

        // DOCUNOTE-137 D9: orphan 흡수 / rebuild 시 자가 복구 — file.length() 로 fileSize 채움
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
     * 라이브러리 디렉토리에서 `.dnote` 확장자 파일만 수집합니다.
     */
    private fun scanDnoteFiles(): List<File> {
        val baseDir = baseDirProvider()
        if (!baseDir.exists() || !baseDir.isDirectory) {
            return emptyList()
        }
        return baseDir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(DnoteFormat.EXTENSION_WITH_DOT) }
            ?: emptyList()
    }

    /**
     * 손상 인덱스 파일을 `library_index.json.corrupted-{epochMillis}` 로 rename 합니다.
     *
     * rename 실패 (권한 / 디스크 부족) 시 로그만 남기고 무시 — 다음 save 호출 시 덮어쓰기됨.
     */
    private fun backupCorruptedIndex(file: File) {
        val backup = File(file.parentFile, "${file.name}$CORRUPTED_SUFFIX_PREFIX${System.currentTimeMillis()}")
        try {
            if (!file.renameTo(backup)) {
                Log.w(TAG, "Failed to rename corrupted index to: ${backup.absolutePath}")
            } else {
                Log.i(TAG, "Backed up corrupted index to: ${backup.absolutePath}")
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException backing up corrupted index", e)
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
