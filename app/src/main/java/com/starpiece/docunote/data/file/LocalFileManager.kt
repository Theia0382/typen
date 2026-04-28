package com.starpiece.docunote.data.file

import android.content.Context
import android.net.Uri
import com.starpiece.docunote.data.serializer.dnote.DnoteFormat
import com.starpiece.docunote.domain.exception.FileNotFoundException
import com.starpiece.docunote.domain.exception.InsufficientStorageException
import com.starpiece.docunote.domain.exception.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * FileManager 구현 (Android Local Storage + SAF)
 *
 * Android Storage API를 사용한 로컬 파일 시스템 관리자입니다.
 * Stream 기반 atomic write/read를 제공합니다 (DOCUNOTE-125).
 *
 * # MVP Phase 1 기능
 * - 앱 전용 내부 저장소 사용 (DOCUNOTE-137, D4)
 * - 기본 디렉터리: `/data/data/[package]/files/library/`
 * - Atomic Write (cache tmp + 복사 패턴) — Path / Uri 모두 동일 방식
 * - Stream 기반 I/O (ByteArray 메모리 적재 회피)
 * - 자동 디렉터리 생성
 * - 저장 공간 확인
 *
 * # baseDir 정책 변경 (DOCUNOTE-137, D4)
 *
 * 이전: `getExternalFilesDir(DOCUMENTS)/Docunote` (외부 저장소 사용)
 * 이후: `filesDir/library` (앱 전용 내부 저장소)
 *
 * 변경 이유:
 * - 앱 제거 시 데이터 자동 정리 (사용자 명시적 export 외 잔존 방지)
 * - 외부 저장소 접근 권한 불필요 (Scoped Storage 미고민)
 * - SAF 통합 흐름 (Import / Export) 과 일관 (외부 ↔ 내부 명확 분리)
 *
 * 마이그레이션 코드는 도입하지 않습니다 (D8: 기존 사용자 데이터 없음).
 *
 * # Atomic Write 알고리즘 (DOCUNOTE-125 옵션 A)
 *
 * 1. `context.cacheDir/dnote-tmp/{uuid}.tmp`에 writer 콜백을 통해 결과 작성
 * 2. tmp 파일을 사용자 path/uri로 복사
 * 3. 정상 시 tmp 파일 즉시 삭제, 실패 시 tmp 파일 보존
 *
 * # Phase 2 추가
 * - Storage Access Framework 추가 통합
 * - 사용자 지정 저장 위치
 * - 파일 브라우저 UI 연동
 *
 * # Phase 3 추가
 * - Scoped Storage 완전 지원
 * - MediaStore API 통합
 *
 * @param context Android Context (Application Context 권장)
 */
class LocalFileManager(
    private val context: Context
) : FileManager {

    /**
     * 기본 저장 디렉터리 (DOCUNOTE-137, D4).
     *
     * Lazy initialization 으로 필요 시 생성됩니다.
     * 디렉터리 구조: `/data/data/com.starpiece.docunote/files/library/` (앱 전용 내부 저장소).
     *
     * 외부 저장소 접근 권한이 필요하지 않으며, 앱 제거 시 자동 정리됩니다.
     */
    private val baseDir: File by lazy {
        File(context.filesDir, "library").apply {
            if (!exists()) {
                mkdirs()
            }
        }
    }

    // ---------------------------------------------------------------------
    // Stream API (DOCUNOTE-125)
    // ---------------------------------------------------------------------

    override suspend fun writeAtomic(path: String, writer: (OutputStream) -> Unit) {
        return withContext(Dispatchers.IO) {
            val targetFile = File(path)

            // 사용자 path의 부모 디렉토리 자동 생성 (기존 writeFile 동작 유지)
            targetFile.parentFile?.let { parent ->
                if (!parent.exists() && !parent.mkdirs()) {
                    throw IOException("Failed to create parent directory: ${parent.absolutePath}")
                }
            }

            val tmp = newTmpFile()
            var copied = false
            try {
                // 1) tmp에 writer 결과 작성 (자동 close)
                FileOutputStream(tmp).use { os ->
                    writer(os)
                    os.flush()
                }

                // 2) 디스크 풀 사전 체크 (path는 usableSpace 사용 가능)
                val available = targetFile.parentFile?.usableSpace ?: 0L
                val tmpSize = tmp.length()
                if (available < tmpSize) {
                    throw InsufficientStorageException(
                        "Not enough storage space. Required: ${formatBytes(tmpSize)}, " +
                                "Available: ${formatBytes(available)}. " +
                                "Temporary file preserved at: ${tmp.absolutePath}"
                    )
                }

                // 3) tmp → 사용자 path 복사
                try {
                    FileInputStream(tmp).use { input ->
                        FileOutputStream(targetFile).use { out ->
                            input.copyTo(out)
                            out.flush()
                        }
                    }
                } catch (e: InsufficientStorageException) {
                    throw e
                } catch (e: java.io.IOException) {
                    throw IOException(
                        "Failed to copy temporary file to target: $path. " +
                                "Temporary file preserved at: ${tmp.absolutePath}",
                        e
                    )
                }

                copied = true
            } finally {
                // P4: 정상 시 즉시 삭제, 실패 시 보존
                if (copied) {
                    tmp.delete()
                }
            }
        }
    }

    override suspend fun writeAtomic(uri: Uri, writer: (OutputStream) -> Unit) {
        return withContext(Dispatchers.IO) {
            val tmp = newTmpFile()
            var copied = false
            try {
                // 1) tmp에 writer 결과 작성 (자동 close)
                FileOutputStream(tmp).use { os ->
                    writer(os)
                    os.flush()
                }

                // 2) tmp → 사용자 uri 복사 (ContentResolver)
                // SAF는 usableSpace API 부재 → 사전 체크 불가, 복사 도중 OS 예외에 의존
                val outStream: OutputStream = context.contentResolver.openOutputStream(uri)
                    ?: throw IOException(
                        "Cannot open output stream for URI: $uri. " +
                                "Temporary file preserved at: ${tmp.absolutePath}"
                    )

                try {
                    outStream.use { out ->
                        FileInputStream(tmp).use { input ->
                            input.copyTo(out)
                            out.flush()
                        }
                    }
                } catch (e: java.io.IOException) {
                    throw IOException(
                        "Failed to copy temporary file to URI: $uri. " +
                                "Temporary file preserved at: ${tmp.absolutePath}",
                        e
                    )
                }

                copied = true
            } finally {
                // P4: 정상 시 즉시 삭제, 실패 시 보존
                if (copied) {
                    tmp.delete()
                }
            }
        }
    }

    override suspend fun <T> readStream(path: String, reader: (InputStream) -> T): T {
        return withContext(Dispatchers.IO) {
            val file = File(path)

            if (!file.exists()) {
                throw FileNotFoundException("File not found: $path")
            }
            if (!file.isFile) {
                throw IOException("Path is not a file: $path")
            }

            try {
                FileInputStream(file).use { input -> reader(input) }
            } catch (e: FileNotFoundException) {
                throw e
            } catch (e: IOException) {
                throw e
            } catch (e: java.io.FileNotFoundException) {
                throw FileNotFoundException("File not found: $path")
            } catch (e: java.io.IOException) {
                throw IOException("Failed to read file: $path", e)
            }
            // reader 콜백 내부 도메인 예외 (DeserializationException 등)는 그대로 전파
        }
    }

    override suspend fun <T> readStream(uri: Uri, reader: (InputStream) -> T): T {
        return withContext(Dispatchers.IO) {
            val inStream: InputStream = context.contentResolver.openInputStream(uri)
                ?: throw IOException("Cannot open input stream for URI: $uri")

            try {
                inStream.use { input -> reader(input) }
            } catch (e: IOException) {
                throw e
            } catch (e: java.io.IOException) {
                throw IOException("Failed to read URI: $uri", e)
            }
            // reader 콜백 내부 도메인 예외는 그대로 전파
        }
    }

    override suspend fun deleteFile(path: String) {
        return withContext(Dispatchers.IO) {
            val file = File(path)

            if (!file.exists()) {
                throw FileNotFoundException("File not found: $path")
            }
            if (!file.isFile) {
                throw IOException("Path is not a file: $path")
            }

            try {
                if (!file.delete()) {
                    throw IOException("Failed to delete file: $path")
                }
            } catch (e: IOException) {
                throw e
            } catch (e: Exception) {
                throw IOException("Failed to delete file: $path", e)
            }
        }
    }

    override suspend fun fileExists(path: String): Boolean {
        return withContext(Dispatchers.IO) {
            val file = File(path)
            file.exists() && file.isFile
        }
    }

    // ---------------------------------------------------------------------
    // 내부 헬퍼
    // ---------------------------------------------------------------------

    /**
     * 임시 파일 디렉토리 경로.
     *
     * `cacheDir/dnote-tmp/`. 필요 시 mkdirs()를 자동 수행합니다.
     *
     * Android cache 디렉토리는 시스템이 디스크 부족 시 자동 정리하므로
     * stale 파일에 대한 별도 정리 로직 없이도 안전합니다.
     */
    private fun tmpDir(): File {
        val dir = File(context.cacheDir, "dnote-tmp")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    /**
     * UUID 기반 신규 tmp 파일 경로 (파일은 생성하지 않음).
     *
     * 동시 저장 시나리오에서 tmp 충돌을 방지합니다.
     */
    private fun newTmpFile(): File =
        File(tmpDir(), "${UUID.randomUUID()}.tmp")

    // ---------------------------------------------------------------------
    // 보조 메서드 (인터페이스 외 노출)
    // ---------------------------------------------------------------------

    /**
     * 기본 저장 디렉터리 경로 가져오기.
     *
     * UI에서 기본 저장 위치를 표시할 때 사용합니다.
     *
     * @return 기본 디렉터리 절대 경로
     */
    fun getDefaultDirectory(): String {
        return baseDir.absolutePath
    }

    /**
     * 기본 파일 이름 생성 (비라이브러리 용도).
     *
     * 새 문서 생성 시 기본 파일 이름을 생성합니다.
     * 형식: docunote_YYYYMMDD_HHmmss.dnote
     *
     * Prefix 와 확장자를 [com.starpiece.docunote.presentation.view.EditorActivity.generateDefaultFileName]
     * 와 통일하여 단일 진실 공급원(SSoT)을 유지합니다 (DRY, DOCUNOTE-127).
     *
     * # 라이브러리 용도에서는 [generateLibraryFileName] 사용 권장 (DOCUNOTE-134)
     *
     * 라이브러리 항목은 인덱스 자가 복구 (`fileName.removeSuffix(".dnote") = id`)를 위해
     * UUID 기반 파일명이 필요합니다. 본 메서드는 비라이브러리 용도 (예: 외부 export, 테스트 fixture)
     * 에만 사용해야 합니다.
     *
     * @return 생성된 파일 이름 (경로 제외)
     *
     * 예시: "docunote_20260427_143000.dnote"
     */
    fun generateDefaultFileName(): String {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())
            .format(Date())
        return "docunote_$timestamp${DnoteFormat.EXTENSION_WITH_DOT}"
    }

    /**
     * 라이브러리 항목용 파일 이름 생성 (DOCUNOTE-134).
     *
     * 형식: `{id}.dnote` (예: `550e8400-e29b-41d4-a716-446655440000.dnote`).
     *
     * # 결정 근거 (Planning §2.4)
     *
     * - **인덱스 자가 복구 보장**: `fileName.removeSuffix(".dnote") = id` (UUID).
     *   `LibraryIndexStore.parseManifestFromDnote` 가 이 invariant 에 의존.
     * - **DOCUNOTE-127 deferred 자연 흡수**: 동시 createDocument 시 timestamp 충돌 회피
     *   (UUID 발급은 시간 분해능과 무관).
     *
     * @param id 라이브러리 항목 ID (UUID 권장, 비공백 문자열)
     * @return `{id}.dnote` 형식 파일 이름
     */
    fun generateLibraryFileName(id: String): String =
        "$id${DnoteFormat.EXTENSION_WITH_DOT}"

    /**
     * 절대 경로 생성.
     *
     * 파일 이름을 기본 디렉터리의 절대 경로로 변환합니다.
     *
     * @param fileName 파일 이름 (경로 제외)
     * @return 절대 경로
     */
    fun getAbsolutePath(fileName: String): String {
        return File(baseDir, fileName).absolutePath
    }

    /**
     * 파일 크기 가져오기.
     *
     * @param path 파일 경로
     * @return 파일 크기 (바이트)
     * @throws FileNotFoundException 파일이 존재하지 않는 경우
     */
    suspend fun getFileSize(path: String): Long {
        return withContext(Dispatchers.IO) {
            val file = File(path)
            if (!file.exists()) {
                throw FileNotFoundException("File not found: $path")
            }
            file.length()
        }
    }

    /**
     * 사용 가능한 저장 공간 가져오기.
     *
     * 기본 디렉터리의 사용 가능한 저장 공간을 반환합니다.
     *
     * @return 사용 가능한 공간 (바이트)
     */
    fun getAvailableSpace(): Long {
        return baseDir.usableSpace
    }

    /**
     * 바이트 크기를 사람이 읽기 쉬운 형식으로 변환.
     *
     * @param bytes 바이트 크기
     * @return 포맷된 문자열 (예: "1.5 MB")
     */
    private fun formatBytes(bytes: Long): String {
        return when {
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 -> String.format("%.1f KB", bytes / 1024.0)
            bytes < 1024 * 1024 * 1024 -> String.format("%.1f MB", bytes / (1024.0 * 1024))
            else -> String.format("%.1f GB", bytes / (1024.0 * 1024 * 1024))
        }
    }
}
