package com.starpiece.typen.files.adapter.local

import android.content.Context
import com.starpiece.typen.files.FileManager
import com.starpiece.typen.files.FileOperationException
import com.starpiece.typen.files.StorageFailureClassifier
import com.starpiece.typen.platform.logging.api.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/**
 * FileManager 구현 (Android Local Storage 기반)
 *
 * Android Storage API를 사용한 로컬 파일 시스템 관리자입니다.
 * Stream 기반 atomic write/read를 제공합니다
 *
 * # Path 전용 포트
 *
 * Path-only Stream API 만 제공합니다. SAF Uri ↔ 스트림 변환은 호출자(Presentation
 * Layer 의 SAF 결선 컴포넌트)가 맡습니다. Atomic 정책 봉인 메커니즘: tmp 디렉토리 / 신규
 * tmp 파일 발급은 [newTmpFile] / [tmpDir] (private, `writeAtomic` 내부 전용).
 *
 * 경로는 호출자가 정한다 — 이 클래스는 문서 형식도, Library 의 디렉터리 배치도 모른다.
 *
 * # 기능
 * - Atomic Write (cache tmp + 목적지 원자 교체)
 * - Stream 기반 I/O (ByteArray 메모리 적재 회피)
 * - 자동 디렉터리 생성
 * - 쓰기 실패 분류 (공간 부족 / 입출력 실패 — 판별은 [StorageFailureClassifier])
 *
 * # Atomic Write 알고리즘 — path 목적지 원자화
 *
 * 1. `context.cacheDir/typen-tmp/{uuid}.tmp`에 writer 콜백을 통해 결과 작성
 * 2. `os.fd.sync()` 로 tmp 파일 **내용**을 디스크에 내구성 확정(fsync) — rename 이전에
 *    수행하여 AOSP `AtomicFile.finishWrite`(flush → sync → close → rename)와 동형 순서를
 *    유지한다
 * 3. 1 · 2 단계(tmp 열기 · writer · flush · 동기화)의 표준 입출력 실패를 [StorageFailureClassifier.classifyWrite] 로
 *    분류한다 — 공간 부족(errno `ENOSPC` · `EDQUOT`, 또는 메시지의 같은 토큰)이면
 *    [FileOperationException.NoSpace], 그 밖이면 [FileOperationException.Failed](둘 다 원인 보존). writer 가
 *    던진 문서 예외 · 런타임 예외는 표준 입출력 예외가 아니라 그대로 나간다. 여유 공간을 따로
 *    검사하지 않는다 — 문서 크기는 스트림 직렬화라 쓰기 전에 알 수 없고, 쓰기 뒤에 검사하면
 *    tmp 가 이미 차지한 공간을 뺀 여유와 비교하게 되어 저장할 수 있는 문서까지 공간 부족으로
 *    실패시킨다(ADR-0190)
 * 4. `Files.move(tmp, target, REPLACE_EXISTING, ATOMIC_MOVE)` 로 목적지를 원자 교체
 *    (동일 파일시스템 내 rename — tmp 는 `cacheDir`, target 은 `filesDir` 로 디렉터리는
 *    다르지만 같은 앱 데이터 파티션이다. `ATOMIC_MOVE` 미지원 파일시스템에서는
 *    `REPLACE_EXISTING` 단독 move 로 폴백 — [moveReplacing] 과 같은 절차)
 * 5. move 는 tmp 파일을 목적지로 옮기므로 성공 시 tmp 는 그 자리에 남지 않음.
 *    실패(writer 예외 / 쓰기 · 동기화 실패 / move 실패) 시에는 tmp 를 best-effort 로 삭제
 *    (삭제 실패는 로그만 남기고 전파하지 않음 — 실패한 tmp 는 복구용으로 보존하지 않으며,
 *    실패마다 tmp 파일이 누적되지 않게 한다)
 *
 * rename 은 목적지에 대해 원자적입니다 — 읽기 측(reader)은 어느 시점에도 빈 파일이나
 * 부분적으로 쓰인 파일을 보지 않습니다(구 값 전체 또는 신 값 전체만 관측). 단, 이 단언은
 * `ATOMIC_MOVE` 가 성립하는 정상 경로 기준이며 폴백 경로는 보장 대상이 아닙니다.
 *
 * # 내구성 계약 (fsync — 파일 내용 한정)
 *
 * `os.fd.sync()` 가 확정하는 대상은 tmp 파일의 **내용**뿐입니다 — 목적지 디렉터리
 * 엔트리(rename 결과)의 sync 는 수행하지 않습니다. `AtomicFile` 도 디렉터리 sync 는
 * 하지 않는 동일 정책이라, 이 계약이 보장하는 것은 "rename 이 성공했다면 그 내용은
 * 이미 디스크에 내려가 있다"이지 "디렉터리 엔트리 자체의 durability"가 아닙니다
 * (과잉 주장 금지).
 *
 * `fd.sync()` 가 던지는 `SyncFailedException`(`java.io.IOException` 하위)은 write 단계의
 * 다른 표준 입출력 예외와 같은 분류(3단계)를 탑니다 — sync 전용 분기를 두지 않습니다.
 * 지연 할당 파일시스템에서는 디스크 풀이 쓰기가 아니라 `fd.sync()` 에서 드러날 수 있어,
 * 동기화 실패도 공간 부족 판별 대상입니다.
 *
 * @param context Android Context (Application Context 권장) — tmp 디렉터리(`cacheDir`)를 얻는다
 * @param logger 원자 쓰기 실패 정리 · 원자 이동 폴백 로그를 남기는 로깅 포트
 * @param classifier 쓰기 · 동기화 실패를 공간 부족과 입출력 실패로 가른다
 */
class LocalFileManager(
    private val context: Context,
    private val logger: Logger,
    private val classifier: StorageFailureClassifier,
) : FileManager {

    private companion object {
        private const val TAG = "LocalFileManager"
    }

    // ---------------------------------------------------------------------
    // Stream API
    // ---------------------------------------------------------------------

    override suspend fun writeAtomic(path: String, writer: (OutputStream) -> Unit) {
        return withContext(Dispatchers.IO) {
            val targetFile = File(path)

            // 목적지 path 의 부모 디렉토리 자동 생성
            targetFile.parentFile?.let { parent ->
                if (!parent.exists() && !parent.mkdirs()) {
                    throw FileOperationException.Failed("Failed to create parent directory: ${parent.absolutePath}")
                }
            }

            val tmp = newTmpFile()
            var moved = false
            try {
                try {
                    // 1) tmp에 writer 결과 작성 (자동 close)
                    FileOutputStream(tmp).use { os ->
                        writer(os)
                        os.flush()
                        // 2) rename 전 내용 내구성 확정 — AtomicFile.finishWrite 순서 동형.
                        // SyncFailedException 도 아래 3) 의 쓰기 단계 분류를 함께 탄다(클래스 KDoc
                        // "내구성 계약" 참조).
                        os.fd.sync()
                    }
                } catch (e: java.io.IOException) {
                    // 3) 쓰기 · 동기화 단계의 표준 입출력 실패 분류 — 공간 부족이면 NoSpace, 그 밖이면 Failed (ADR-0190).
                    // writer 가 던진 문서 예외 · 런타임 예외는 java.io.IOException 이 아니라 그대로 나간다.
                    throw classifier.classifyWrite(path, e)
                }

                // 4) tmp → 사용자 path 목적지 원자 교체 (rename). 성공 시 tmp 는 목적지로
                // 옮겨져 그 자리에 남지 않으므로 별도 삭제가 불필요하다.
                try {
                    replaceAtomically(tmp, targetFile)
                } catch (e: java.io.IOException) {
                    throw FileOperationException.Failed("Failed to move temporary file to target: $path.", e)
                }

                moved = true
            } finally {
                // 5) moved 는 실패 계약의 판정 축이다: true 면 move 가 tmp 를 target 으로
                // 소비(rename)해 tmp 는 이미 그 자리에 없다 — 정리할 것이 없다.
                // false 면 writer 예외 / 쓰기 · 동기화 실패 / move 실패 중 하나이고, 실패한 tmp 는
                // 복구용으로 보존하지 않고 best-effort 로 삭제한다 (삭제 실패는 로그만 — 새 throw 를
                // 만들지 않는다).
                if (!moved) {
                    val deleted = tmp.delete()
                    logger.debug(TAG, "writeAtomic failed, tmp cleanup best-effort (deleted=$deleted): ${tmp.absolutePath}")
                }
            }
        }
    }

    override suspend fun <T> readFile(path: String, reader: (File) -> T): T {
        return withContext(Dispatchers.IO) {
            val file = File(path)

            if (!file.exists()) {
                throw FileOperationException.NotFound("File not found: $path")
            }
            if (!file.isFile) {
                throw FileOperationException.Failed("Path is not a file: $path")
            }

            try {
                reader(file)
            } catch (e: java.io.FileNotFoundException) {
                throw FileOperationException.NotFound("File not found: $path", e)
            } catch (e: java.io.IOException) {
                throw FileOperationException.Failed("Failed to read file: $path", e)
            }
            // reader 콜백이 던진 그 밖의 예외(문서 예외 · 이 모듈의 예외 등)는 그대로 전파
        }
    }

    override suspend fun deleteFile(path: String) {
        return withContext(Dispatchers.IO) {
            val file = File(path)

            if (!file.exists()) {
                throw FileOperationException.NotFound("File not found: $path")
            }
            if (!file.isFile) {
                throw FileOperationException.Failed("Path is not a file: $path")
            }

            val deleted = try {
                file.delete()
            } catch (e: Exception) {
                throw FileOperationException.Failed("Failed to delete file: $path", e)
            }
            if (!deleted) {
                throw FileOperationException.Failed("Failed to delete file: $path")
            }
        }
    }

    override suspend fun fileExists(path: String): Boolean {
        return withContext(Dispatchers.IO) {
            val file = File(path)
            file.exists() && file.isFile
        }
    }

    override suspend fun moveReplacing(src: File, dst: File) {
        withContext(Dispatchers.IO) {
            try {
                replaceAtomically(src, dst)
            } catch (e: java.io.IOException) {
                throw FileOperationException.Failed("Failed to move ${src.absolutePath} to ${dst.absolutePath}", e)
            }
        }
    }

    // ---------------------------------------------------------------------
    // 내부 헬퍼
    // ---------------------------------------------------------------------

    /**
     * [src] 를 [dst] 로 옮겨 목적지를 원자 교체(rename)한다 — [writeAtomic] 과 [moveReplacing] 이 함께 쓰는 절차의 한 곳.
     *
     * `ATOMIC_MOVE` 를 우선 시도하고, 파일시스템이 이를 지원하지 않으면
     * (`AtomicMoveNotSupportedException`) `REPLACE_EXISTING` 단독 move 로 폴백한다(경고 로그).
     * tmp(cacheDir)와 target(filesDir)은 Android·Robolectric 양쪽에서 동일 파일시스템
     * 위에 있으므로 정상 경로에서는 `ATOMIC_MOVE` 가 성립한다 — 폴백은 방어적 안전망이다.
     *
     * @throws java.io.IOException 이동 실패 — 부르는 쪽이 자기 실패 계약의 예외로 바꾼다
     */
    private fun replaceAtomically(src: File, dst: File) {
        try {
            Files.move(src.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: AtomicMoveNotSupportedException) {
            logger.warning(
                TAG,
                "ATOMIC_MOVE unsupported for ${src.absolutePath} -> ${dst.absolutePath}; falling back to non-atomic move",
                e,
            )
            Files.move(src.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    /**
     * 임시 파일 디렉토리 경로.
     *
     * `cacheDir/typen-tmp/`. 필요 시 mkdirs()를 자동 수행합니다.
     *
     * Android cache 디렉토리는 시스템이 디스크 부족 시 자동 정리하므로
     * stale 파일에 대한 별도 정리 로직 없이도 안전합니다.
     */
    private fun tmpDir(): File {
        val dir = File(context.cacheDir, "typen-tmp")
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
}
