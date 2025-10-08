package com.starpiece.docunote.data.file

import android.content.Context
import android.os.Environment
import com.starpiece.docunote.domain.exception.FileNotFoundException
import com.starpiece.docunote.domain.exception.InsufficientStorageException
import com.starpiece.docunote.domain.exception.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * FileManager 구현 (Android External Storage)
 *
 * Android External Storage API를 사용한 로컬 파일 시스템 관리자입니다.
 *
 * MVP Phase 1 기능:
 * - getExternalFilesDir() 사용 (권한 불필요)
 * - 기본 디렉터리: /storage/emulated/0/Android/data/[package]/files/Documents/Docunote
 * - 자동 디렉터리 생성
 * - 저장 공간 확인
 *
 * Phase 2 추가:
 * - Storage Access Framework 통합
 * - 사용자 지정 저장 위치
 * - 파일 브라우저 UI 연동
 *
 * Phase 3 추가:
 * - Scoped Storage 완전 지원
 * - MediaStore API 통합
 *
 * @param context Android Context (Application Context 권장)
 */
class LocalFileManager(
    private val context: Context
) : FileManager {

    /**
     * 기본 저장 디렉터리
     *
     * Lazy initialization으로 필요 시 생성됩니다.
     * 디렉터리 구조: /Android/data/com.starpiece.docunote/files/Documents/Docunote
     */
    private val baseDir: File by lazy {
        File(
            context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS),
            "Docunote"
        ).apply {
            if (!exists()) {
                mkdirs()
            }
        }
    }

    override suspend fun readFile(path: String): ByteArray {
        return withContext(Dispatchers.IO) {
            val file = File(path)

            if (!file.exists()) {
                throw FileNotFoundException("File not found: $path")
            }

            if (!file.isFile) {
                throw IOException("Path is not a file: $path")
            }

            try {
                file.readBytes()
            } catch (e: Exception) {
                throw IOException("Failed to read file: $path", e)
            }
        }
    }

    override suspend fun writeFile(path: String, data: ByteArray) {
        return withContext(Dispatchers.IO) {
            val file = File(path)

            // 디렉터리 생성 (필요한 경우)
            file.parentFile?.let { parent ->
                if (!parent.exists()) {
                    if (!parent.mkdirs()) {
                        throw IOException("Failed to create parent directory: ${parent.absolutePath}")
                    }
                }
            }

            // 저장 공간 확인
            val availableSpace = file.parentFile?.usableSpace ?: 0L
            if (availableSpace < data.size) {
                throw InsufficientStorageException(
                    "Not enough storage space. Required: ${formatBytes(data.size.toLong())}, " +
                            "Available: ${formatBytes(availableSpace)}"
                )
            }

            // 파일 쓰기
            try {
                file.writeBytes(data)
            } catch (e: Exception) {
                throw IOException("Failed to write file: $path", e)
            }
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

    /**
     * 기본 저장 디렉터리 경로 가져오기
     *
     * UI에서 기본 저장 위치를 표시할 때 사용합니다.
     *
     * @return 기본 디렉터리 절대 경로
     */
    fun getDefaultDirectory(): String {
        return baseDir.absolutePath
    }

    /**
     * 기본 파일 이름 생성
     *
     * 새 문서 생성 시 기본 파일 이름을 생성합니다.
     * 형식: document_YYYYMMDD_HHmmss.json
     *
     * @return 생성된 파일 이름 (경로 제외)
     *
     * 예시: "document_20251007_143000.json"
     */
    fun generateDefaultFileName(): String {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())
            .format(Date())
        return "document_$timestamp.json"
    }

    /**
     * 절대 경로 생성
     *
     * 파일 이름을 기본 디렉터리의 절대 경로로 변환합니다.
     *
     * @param fileName 파일 이름 (경로 제외)
     * @return 절대 경로
     *
     * 예시:
     * ```kotlin
     * val path = fileManager.getAbsolutePath("document.json")
     * // /storage/emulated/0/Android/data/.../files/Documents/Docunote/document.json
     * ```
     */
    fun getAbsolutePath(fileName: String): String {
        return File(baseDir, fileName).absolutePath
    }

    /**
     * 파일 크기 가져오기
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
     * 사용 가능한 저장 공간 가져오기
     *
     * 기본 디렉터리의 사용 가능한 저장 공간을 반환합니다.
     *
     * @return 사용 가능한 공간 (바이트)
     */
    fun getAvailableSpace(): Long {
        return baseDir.usableSpace
    }

    /**
     * 바이트 크기를 사람이 읽기 쉬운 형식으로 변환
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
