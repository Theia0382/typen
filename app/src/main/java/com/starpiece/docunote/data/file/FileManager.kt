package com.starpiece.docunote.data.file

import android.net.Uri
import com.starpiece.docunote.domain.exception.FileNotFoundException
import com.starpiece.docunote.domain.exception.InsufficientStorageException
import com.starpiece.docunote.domain.exception.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * 파일 시스템 Stream 기반 I/O 인터페이스 (DOCUNOTE-125)
 *
 * 파일 읽기/쓰기/삭제 등 기본적인 파일 시스템 작업을 추상화합니다.
 * Android Storage API를 감싸는 래퍼 역할을 합니다.
 *
 * # Atomic Write 정책 (모든 쓰기에 자동 적용)
 *
 * 모든 쓰기(`writeAtomic`)는 다음 절차를 따릅니다:
 *   1) `context.cacheDir/dnote-tmp/{uuid}.tmp`에 사용자 콜백을 통해 직렬화 결과 작성
 *   2) tmp 파일을 사용자 path/uri로 복사
 *   3) 정상 종료 시 tmp 파일 즉시 삭제, 실패 시 tmp 파일 보존 (복구 경로 제공)
 *
 * 이 정책은 인터페이스 계약에 봉인되어 호출자가 우회할 수 없습니다.
 *
 * # 콜백 패턴 채택 근거 (DOCUNOTE-125 P1, P5)
 *
 * - Atomic write 정책이 인터페이스 계약에 봉인되어 호출자가 우회 불가
 * - Stream close 책임이 FileManager에 있어 자원 누수 방지
 *   (writer/reader 콜백 종료 시 OutputStream/InputStream은 자동으로 close됨)
 * - SAF Uri / File path를 동일한 콜백 시그니처로 통합 처리
 *
 * # MVP Phase 1 기능
 * - Stream 기반 atomic 쓰기 / 읽기 (path, uri 오버로드)
 * - 파일 삭제 (path)
 * - 파일 존재 여부 확인 (path)
 *
 * # Phase 2 추가
 * - 디렉터리 조회
 * - 파일 목록 조회
 * - 파일 이동/복사
 * - 파일 메타데이터 조회 (크기, 수정일 등)
 *
 * # Phase 3 추가
 * - Storage Access Framework 완전 통합
 * - Scoped Storage 완전 지원
 * - 클라우드 스토리지 연동
 *
 * # 구현체
 * - LocalFileManager: Android Storage 기반 구현 (MVP)
 * - CloudFileManager: 클라우드 스토리지 기반 구현 (Phase 3)
 *
 * @see com.starpiece.docunote.data.file.LocalFileManager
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
     * Atomic write — SAF Uri 기반.
     *
     * cache 디렉토리에 tmp 파일을 작성한 후 ContentResolver를 통해 uri로 복사합니다.
     * writer 콜백 내에서 발생한 예외는 사용자 uri를 변경하지 않습니다.
     *
     * # 자원 관리 책임
     *
     * `writer`에 전달되는 OutputStream은 콜백 종료 시 FileManager가 자동으로 close합니다.
     * ContentResolver로부터 얻은 OutputStream도 FileManager가 close 책임을 가집니다.
     *
     * # SAF 한계
     *
     * SAF URI는 `usableSpace` API가 부재하므로 사전 디스크 풀 체크가 어렵습니다.
     * 복사 도중 디스크 풀 발생 시 IOException으로 자연 전파되며, tmp 보존으로 복구 가능합니다.
     *
     * @param uri 저장 위치 URI (SAF CREATE_DOCUMENT 결과)
     * @param writer OutputStream에 데이터를 작성하는 콜백 (자동 close)
     * @throws InsufficientStorageException tmp 작성 또는 복사 단계에서 디스크 부족
     * @throws IOException openOutputStream 결과 null 또는 복사 실패. 메시지에 tmp 경로 포함.
     * @throws SecurityException URI 권한 없음 (Java 표준, 호출자가 처리)
     *
     * 예시:
     * ```kotlin
     * fileManager.writeAtomic(uri) { output ->
     *     serializer.serialize(document, output)
     * }
     * ```
     */
    @Throws(InsufficientStorageException::class, IOException::class)
    suspend fun writeAtomic(uri: Uri, writer: (OutputStream) -> Unit)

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
     * Stream 기반 읽기 — SAF Uri 기반.
     *
     * # 자원 관리 책임
     *
     * `reader`에 전달되는 InputStream은 콜백 종료 시 FileManager가 자동으로 close합니다.
     * ContentResolver로부터 얻은 InputStream도 FileManager가 close 책임을 가집니다.
     *
     * @param uri 파일 URI (SAF OPEN_DOCUMENT 결과)
     * @param reader InputStream을 받아 결과를 반환하는 콜백 (자동 close)
     * @return reader 콜백의 반환값
     * @throws IOException openInputStream 결과 null 또는 읽기 실패
     * @throws SecurityException URI 권한 없음 (Java 표준, 호출자가 처리)
     *
     * 예시:
     * ```kotlin
     * val document = fileManager.readStream(uri) { input ->
     *     serializer.deserialize(input)
     * }
     * ```
     */
    @Throws(IOException::class)
    suspend fun <T> readStream(uri: Uri, reader: (InputStream) -> T): T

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
