package com.starpiece.docunote.data.file

import com.starpiece.docunote.domain.exception.FileNotFoundException
import com.starpiece.docunote.domain.exception.InsufficientStorageException
import com.starpiece.docunote.domain.exception.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * 파일 시스템 Stream 기반 I/O 인터페이스 (DOCUNOTE-125, DOCUNOTE-149 D2)
 *
 * 파일 읽기/쓰기/삭제 등 기본적인 파일 시스템 작업을 추상화합니다.
 * **Platform-agnostic interface** — Android Framework 의존성 없음 (DOCUNOTE-149 Stage 4).
 *
 * # DOCUNOTE-149 Stage 4 — Hybrid SafFileBridge (D2 = C)
 *
 * 본 interface 는 **로컬 파일 path 기반** Stream API 만 제공합니다.
 * SAF Uri 처리는 [SafFileBridge] 가 위임받아 처리하며, atomic write 정책의 봉인은
 * 그대로 보존됩니다 ([SafFileBridge] 내부에서 [LocalFileManager] 의 internal tmp
 * 헬퍼를 활용).
 *
 * 책임 분리:
 * - **FileManager**: Path 기반 atomic write/read (Platform-agnostic)
 * - **[SafFileBridge]**: SAF Uri 처리 (Android Framework 의존 — Data Layer 어댑터)
 *
 * 변경 전 (Stage 4 이전):
 * - `writeAtomic(uri: Uri, ...)` 오버로드 보유 → Android Framework 의존
 * - `readStream(uri: Uri, ...)` 오버로드 보유 → Android Framework 의존
 *
 * 변경 후 (Stage 4):
 * - Uri 오버로드 모두 제거 → interface 순수성 확보
 * - Uri 처리 책임은 [SafFileBridge] 로 이관 (atomic 정책 봉인 보존)
 *
 * # Atomic Write 정책 (모든 쓰기에 자동 적용)
 *
 * 모든 쓰기(`writeAtomic`)는 다음 절차를 따릅니다:
 *   1) `cacheDir/dnote-tmp/{uuid}.tmp`에 사용자 콜백을 통해 직렬화 결과 작성
 *   2) tmp 파일을 사용자 path로 복사
 *   3) 정상 종료 시 tmp 파일 즉시 삭제, 실패 시 tmp 파일 보존 (복구 경로 제공)
 *
 * 이 정책은 인터페이스 계약에 봉인되어 호출자가 우회할 수 없습니다.
 * SAF Uri 흐름은 [SafFileBridge] 가 동일 atomic 정책을 위임받아 보존합니다.
 *
 * # 콜백 패턴 채택 근거 (DOCUNOTE-125 P1, P5)
 *
 * - Atomic write 정책이 인터페이스 계약에 봉인되어 호출자가 우회 불가
 * - Stream close 책임이 FileManager에 있어 자원 누수 방지
 *   (writer/reader 콜백 종료 시 OutputStream/InputStream은 자동으로 close됨)
 *
 * # MVP Phase 1 기능
 * - Stream 기반 atomic 쓰기 / 읽기 (path 만)
 * - 파일 삭제 (path)
 * - 파일 존재 여부 확인 (path)
 *
 * # 구현체
 * - [LocalFileManager]: Android 로컬 파일 시스템 기반 구현 (MVP)
 *
 * @see com.starpiece.docunote.data.file.LocalFileManager
 * @see com.starpiece.docunote.data.file.SafFileBridge
 */
interface FileManager {

    /**
     * Atomic write — 로컬 파일 path 기반.
     *
     * cache 디렉토리에 tmp 파일을 작성한 후 path로 복사합니다.
     * writer 콜백 내에서 발생한 예외는 사용자 path를 변경하지 않습니다.
     *
     * # 자원 관리 책임
     *
     * `writer`에 전달되는 OutputStream은 콜백 종료 시 FileManager가 자동으로 close합니다.
     * 호출자는 OutputStream을 직접 close하지 않아야 합니다.
     *
     * # 실패 시 동작
     *
     * - writer 콜백 예외 → tmp 파일 보존, target 미변경
     * - 디스크 부족 (tmp 작성 또는 복사 단계) → tmp 보존, target 미변경
     * - 복사 실패 → tmp 보존, target 미변경 (재시도 / 수동 복구 가능)
     *
     * @param path 저장 경로 (절대 경로)
     * @param writer OutputStream에 데이터를 작성하는 콜백.
     *               콜백 종료 시 OutputStream은 자동으로 close됩니다 (호출자는 close 불필요).
     * @throws InsufficientStorageException tmp 작성 또는 복사 단계에서 디스크 부족
     * @throws IOException 파일 쓰기 실패. 복사 단계 실패 시 메시지에 tmp 파일 경로 포함.
     *
     * 예시:
     * ```kotlin
     * fileManager.writeAtomic("/path/to/document.dnote") { output ->
     *     serializer.serialize(document, output)
     * }
     * ```
     */
    @Throws(InsufficientStorageException::class, IOException::class)
    suspend fun writeAtomic(path: String, writer: (OutputStream) -> Unit)

    /**
     * Stream 기반 읽기 — 로컬 파일 path 기반.
     *
     * # 자원 관리 책임
     *
     * `reader`에 전달되는 InputStream은 콜백 종료 시 FileManager가 자동으로 close합니다.
     * 호출자는 InputStream을 직접 close하지 않아야 합니다.
     *
     * @param path 파일 절대 경로
     * @param reader InputStream을 받아 결과를 반환하는 콜백 (자동 close)
     * @return reader 콜백의 반환값
     * @throws FileNotFoundException 파일이 존재하지 않는 경우
     * @throws IOException 읽기 실패 (path가 디렉토리인 경우 등)
     *
     * 예시:
     * ```kotlin
     * val document = fileManager.readStream("/path/to/document.dnote") { input ->
     *     serializer.deserialize(input)
     * }
     * ```
     */
    @Throws(FileNotFoundException::class, IOException::class)
    suspend fun <T> readStream(path: String, reader: (InputStream) -> T): T

    /**
     * 파일 삭제 (path 전용).
     *
     * 지정된 경로의 파일을 삭제합니다.
     * 디렉터리는 삭제할 수 없습니다 (파일만 삭제 가능).
     *
     * URI 기반 삭제는 SAF에서 사용자 권한 흐름이 다르므로 본 인터페이스에서 제공하지 않습니다.
     *
     * @param path 삭제할 파일 경로 (절대 경로)
     * @throws FileNotFoundException 파일이 존재하지 않는 경우
     * @throws IOException 삭제 실패 (권한 문제 등)
     */
    @Throws(FileNotFoundException::class, IOException::class)
    suspend fun deleteFile(path: String)

    /**
     * 파일 존재 여부 확인 (path 전용).
     *
     * 지정된 경로에 파일이 존재하는지 확인합니다.
     * 디렉터리인 경우 false를 반환합니다 (파일만 확인).
     *
     * @param path 확인할 파일 경로 (절대 경로)
     * @return 파일이 존재하면 true, 그렇지 않으면 false
     */
    suspend fun fileExists(path: String): Boolean
}
