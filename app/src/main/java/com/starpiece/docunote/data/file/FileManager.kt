package com.starpiece.docunote.data.file

import com.starpiece.docunote.domain.exception.FileNotFoundException
import com.starpiece.docunote.domain.exception.InsufficientStorageException
import com.starpiece.docunote.domain.exception.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * 파일 시스템 Stream 기반 I/O 인터페이스
 *
 * 파일 읽기/쓰기/삭제 등 기본적인 파일 시스템 작업을 추상화합니다.
 * **Platform-agnostic interface** — Android Framework 의존성 없음
 *
 * # Hybrid SafFileBridge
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
 * 인터페이스는 Path 기반 API 만 노출하여 순수성을 유지하며 (Uri 오버로드 없음),
 * SAF Uri 처리 책임은 [SafFileBridge] 가 전담합니다 (atomic 정책 봉인 보존).
 *
 * # Atomic Write 정책 (모든 쓰기에 자동 적용) — path 목적지 원자화
 *
 * 모든 쓰기(`writeAtomic`)는 다음 절차를 따릅니다:
 * 1) `cacheDir/dnote-tmp/{uuid}.tmp`에 사용자 콜백을 통해 직렬화 결과 작성
 * 2) 작성된 tmp 파일 내용을 fsync 로 디스크에 내구성 확정 (rename 이전)
 * 3) `Files.move(tmp, target, REPLACE_EXISTING, ATOMIC_MOVE)` 로 목적지를 원자 교체
 * (rename — 지원되지 않는 파일시스템에서는 `REPLACE_EXISTING` 단독 move 로 폴백)
 * 4) move 가 성공하면 tmp 는 목적지로 옮겨져 남지 않는다. 실패(writer 예외 / 디스크
 * 부족 / move 실패 / fsync 실패) 시 tmp 파일을 best-effort 로 삭제하고(삭제 실패는
 * 로그만), target 은 어느 시점에도 변경되지 않는다
 *
 * 목적지가 rename 으로 원자 교체되므로, 읽기 측(reader)은 어느 시점에도 빈 파일이나
 * 부분적으로 쓰인 파일을 보지 않습니다 — 구 값 전체 또는 신 값 전체만 관측됩니다.
 *
 * 위 원자성 단언은 `ATOMIC_MOVE` 가 성립하는 정상 경로 기준입니다. 미지원 파일시스템
 * 폴백(`REPLACE_EXISTING` 단독 move)은 JDK 규약상 copy+delete 로 강등될 수 있어 그
 * 경로에서는 원자성이 보장되지 않습니다 — 방어적 안전망일 뿐입니다.
 *
 * 이 정책은 인터페이스 계약에 봉인되어 호출자가 우회할 수 없습니다.
 *
 * # 내구성 계약 (fsync — 파일 내용 한정)
 *
 * 2단계의 fsync 가 확정하는 대상은 tmp 파일의 **내용**뿐이며, 목적지 디렉터리
 * 엔트리(rename 결과) 자체의 sync 는 수행하지 않습니다 — 디렉터리 엔트리 durability
 * 는 이 계약의 목표 밖입니다(과잉 주장 방지). fsync 실패(`SyncFailedException`)는
 * 다른 write 단계 예외와 동일하게 원형 전파합니다 — move 단계만 도메인
 * `IOException` 으로 wrap 하는 기존 매핑은 fsync 에 확장되지 않습니다.
 *
 * # SAF Uri 흐름과의 정책 차이 (더 이상 동일하지 않음)
 *
 * [SafFileBridge] 는 tmp 스테이징 절차(1)는 동일하게 재사용하지만, 목적지 교체
 * 단계는 **동일 atomic 정책을 위임받지 않습니다** — `ContentResolver` 스트림
 * 제약으로 목적지 원자 교체가 불가능해 tmp 작성 + 스트리밍 복사까지만 보장합니다
 * (usableSpace 사전 체크도 부재). 내구성 계약(fsync)도 이 흐름에는 적용되지
 * 않습니다. 두 흐름의 정책 차이는 [SafFileBridge] KDoc 을 참조하십시오.
 *
 * # 콜백 패턴 채택 근거
 *
 * - Atomic write 정책이 인터페이스 계약에 봉인되어 호출자가 우회 불가
 * - Stream close 책임이 FileManager에 있어 자원 누수 방지
 * (writer/reader 콜백 종료 시 OutputStream/InputStream은 자동으로 close됨)
 *
 * # MVP 기능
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
 * cache 디렉토리에 tmp 파일을 작성하고 내용을 fsync 로 내구성 확정한 뒤 목적지 path로
 * 원자 교체(rename)합니다. writer 콜백 내에서 발생한 예외는 사용자 path를 변경하지
 * 않습니다.
 *
 * # 자원 관리 책임
 *
 * `writer`에 전달되는 OutputStream은 콜백 종료 시 FileManager가 자동으로 close합니다.
 * 호출자는 OutputStream을 직접 close하지 않아야 합니다.
 *
 * # 실패 시 동작
 *
 * - writer 콜백 예외 → tmp 파일 best-effort 삭제, target 미변경
 * - tmp 작성 중 디스크 부족 → 표준 입출력 예외(`java.io.IOException`) 원형 전파, tmp
 * best-effort 삭제, target 미변경
 * - 쓰기 뒤 검사에서 목적지 볼륨 여유 공간이 tmp 크기보다 작음 →
 * [InsufficientStorageException], tmp best-effort 삭제, target 미변경
 * - fsync 실패(`SyncFailedException`) → write 단계 예외와 동형(원형 전파), tmp
 * best-effort 삭제, target 미변경 — fsync 전용 wrap 은 없다
 * - 이동(move) 실패 → tmp best-effort 삭제, target 미변경
 *
 * tmp 삭제는 best-effort 다 — 삭제 자체가 실패해도 로그만 남기고 전파하지 않는다
 * (실패 경로에 새 throw 를 만들지 않는다).
 *
 * fsync 가 보장하는 것은 tmp **파일 내용**의 디스크 확정뿐이며, 목적지 디렉터리
 * 엔트리(rename 결과) 의 sync 는 하지 않습니다 (클래스 KDoc "내구성 계약" 참조).
 *
 * @param path 저장 경로 (절대 경로)
 * @param writer OutputStream에 데이터를 작성하는 콜백.
 * 콜백 종료 시 OutputStream은 자동으로 close됩니다 (호출자는 close 불필요).
 * @throws InsufficientStorageException tmp 작성·동기화 뒤 검사에서 목적지 볼륨 여유 공간이
 * tmp 크기보다 작을 때 (쓰기 도중의 디스크 부족은 표준 입출력 예외로 원형 전파)
 * @throws IOException 파일 쓰기 실패
 *
 * 예시:
 * ```kotlin
 * fileManager.writeAtomic("/path/to/document.dnote") { output ->
 * serializer.serialize(document, output)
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
 * serializer.deserialize(input)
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
