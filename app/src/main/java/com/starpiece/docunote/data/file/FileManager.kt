package com.starpiece.docunote.data.file

import com.starpiece.docunote.domain.exception.FileNotFoundException
import com.starpiece.docunote.domain.exception.InsufficientStorageException
import com.starpiece.docunote.domain.exception.IOException

/**
 * 파일 시스템 기본 I/O 인터페이스
 *
 * 파일 읽기/쓰기/삭제 등 기본적인 파일 시스템 작업을 추상화합니다.
 * Android Storage API를 감싸는 래퍼 역할을 합니다.
 *
 * MVP Phase 1 기능:
 * - 파일 읽기/쓰기
 * - 파일 삭제
 * - 파일 존재 여부 확인
 *
 * Phase 2 추가:
 * - 디렉터리 조회
 * - 파일 목록 조회
 * - 파일 이동/복사
 * - 파일 메타데이터 조회 (크기, 수정일 등)
 *
 * Phase 3 추가:
 * - Storage Access Framework 통합
 * - Scoped Storage 완전 지원
 * - 클라우드 스토리지 연동
 *
 * 구현체:
 * - LocalFileManager: Android External Storage 기반 구현 (MVP)
 * - CloudFileManager: 클라우드 스토리지 기반 구현 (Phase 3)
 *
 * @see com.starpiece.docunote.data.file.LocalFileManager
 */
interface FileManager {

    /**
     * 파일 읽기
     *
     * 지정된 경로의 파일을 읽어 바이트 배열로 반환합니다.
     *
     * @param path 파일 절대 경로
     * @return 파일 내용 (바이트 배열)
     * @throws FileNotFoundException 파일이 존재하지 않는 경우
     * @throws IOException 읽기 실패 (권한 문제, 디스크 오류 등)
     *
     * 예시:
     * ```kotlin
     * val data = fileManager.readFile("/path/to/document.json")
     * val text = String(data, Charsets.UTF_8)
     * ```
     */
    @Throws(FileNotFoundException::class, IOException::class)
    suspend fun readFile(path: String): ByteArray

    /**
     * 파일 쓰기
     *
     * 바이트 배열을 지정된 경로에 파일로 저장합니다.
     * 파일이 이미 존재하면 덮어씁니다.
     * 상위 디렉터리가 없으면 자동으로 생성합니다.
     *
     * @param path 저장 경로 (절대 경로)
     * @param data 저장할 데이터 (바이트 배열)
     * @throws InsufficientStorageException 저장 공간 부족
     * @throws IOException 쓰기 실패 (권한 문제, 디스크 오류 등)
     *
     * 예시:
     * ```kotlin
     * val data = "Hello, World!".toByteArray(Charsets.UTF_8)
     * fileManager.writeFile("/path/to/document.json", data)
     * ```
     */
    @Throws(InsufficientStorageException::class, IOException::class)
    suspend fun writeFile(path: String, data: ByteArray)

    /**
     * 파일 삭제
     *
     * 지정된 경로의 파일을 삭제합니다.
     * 디렉터리는 삭제할 수 없습니다 (파일만 삭제 가능).
     *
     * @param path 삭제할 파일 경로 (절대 경로)
     * @throws FileNotFoundException 파일이 존재하지 않는 경우
     * @throws IOException 삭제 실패 (권한 문제 등)
     *
     * 예시:
     * ```kotlin
     * fileManager.deleteFile("/path/to/document.json")
     * ```
     */
    @Throws(FileNotFoundException::class, IOException::class)
    suspend fun deleteFile(path: String)

    /**
     * 파일 존재 여부 확인
     *
     * 지정된 경로에 파일이 존재하는지 확인합니다.
     * 디렉터리인 경우 false를 반환합니다 (파일만 확인).
     *
     * @param path 확인할 파일 경로 (절대 경로)
     * @return 파일이 존재하면 true, 그렇지 않으면 false
     *
     * 예시:
     * ```kotlin
     * if (fileManager.fileExists("/path/to/document.json")) {
     *     // 파일 존재
     * } else {
     *     // 파일 없음
     * }
     * ```
     */
    suspend fun fileExists(path: String): Boolean
}
