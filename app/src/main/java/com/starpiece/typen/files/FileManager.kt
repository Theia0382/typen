package com.starpiece.typen.files

import java.io.File
import java.io.OutputStream

/**
 * 파일 시스템 Stream 기반 I/O 인터페이스
 *
 * 파일 읽기/쓰기/삭제 등 기본적인 파일 시스템 작업을 추상화합니다.
 * **Platform-agnostic interface** — Android Framework 의존성 없음
 *
 * 문서 형식을 모른다. 실패는 이 모듈의 예외([FileOperationException])로 알리고, 문서 예외로 바꾸는 일은 쓰는 쪽(문서
 * 저장소 · Library)이 한다. writer · reader 콜백이 던진 예외는 표준 입출력 예외가 아니면 그대로 지나간다.
 *
 * # Path 전용 포트
 *
 * 본 interface 는 **로컬 파일 path 기반** Stream API 만 제공합니다. SAF Uri ↔
 * 스트림 변환은 호출자(Presentation Layer 의 SAF 결선 컴포넌트)가 맡습니다 — Import 와
 * `.typen` · PDF 내보내기는 호출자가 연 스트림을 Library 가 받아 처리합니다.
 *
 * 인터페이스는 Path 기반 API 만 노출하여 순수성을 유지합니다 (Uri 오버로드 없음).
 *
 * # Atomic Write 정책 (모든 쓰기에 자동 적용) — path 목적지 원자화
 *
 * 모든 쓰기(`writeAtomic`)는 다음 절차를 따릅니다:
 * 1) `cacheDir/typen-tmp/{uuid}.tmp`에 사용자 콜백을 통해 직렬화 결과 작성
 * 2) 작성된 tmp 파일 내용을 fsync 로 디스크에 내구성 확정 (rename 이전)
 * 3) [moveReplacing] 으로 목적지를 원자 교체
 *    (rename — 지원되지 않는 파일시스템에서는 `REPLACE_EXISTING` 단독 move 로 폴백)
 * 4) move 가 성공하면 tmp 는 목적지로 옮겨져 남지 않는다. 실패(writer 예외 / 디스크
 *    부족 / move 실패 / fsync 실패) 시 tmp 파일을 best-effort 로 삭제하고(삭제 실패는
 *    로그만), target 은 어느 시점에도 변경되지 않는다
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
 * 쓰기 단계의 다른 표준 입출력 실패와 같은 분류를 탑니다 — 공간 부족으로 판별되면
 * [FileOperationException.NoSpace], 그 밖이면 [FileOperationException.Failed] 입니다(`writeAtomic` 의
 * "실패 시 동작"). fsync 전용 분기는 없습니다.
 *
 * # 콜백 패턴 채택 근거
 *
 * - Atomic write 정책이 인터페이스 계약에 봉인되어 호출자가 우회 불가
 * - Stream close 책임이 FileManager에 있어 자원 누수 방지
 *   (writer/reader 콜백 종료 시 OutputStream/InputStream은 자동으로 close됨)
 *
 * # 기능
 * - Stream 기반 atomic 쓰기 / 읽기 (path 만)
 * - 파일 삭제 (path)
 * - 파일 존재 여부 확인 (path)
 * - 목적지를 원자 교체하는 이동 (path)
 *
 * # 구현체
 * - `adapter/local` 의 `LocalFileManager`: Android 로컬 파일 시스템 기반 구현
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
     * - writer 콜백이 던진 예외(표준 입출력 예외가 아닌 것 — 문서 예외 · 런타임 예외) → 그대로 전파, tmp
     *   best-effort 삭제, target 미변경
     * - tmp 열기 · 쓰기 · 동기화(fsync) 단계의 표준 입출력 실패 → 공간 부족으로 판별되면
     *   [FileOperationException.NoSpace], 그 밖이면 [FileOperationException.Failed] (둘 다 원인 보존), tmp
     *   best-effort 삭제, target 미변경. 여유 공간을 미리 조회하지 않는다 — 공간이 충분한
     *   쓰기는 공간 부족으로 실패하지 않는다(ADR-0190)
     * - 이동(move) 실패 → [FileOperationException.Failed], tmp best-effort 삭제, target 미변경
     *
     * tmp 삭제는 best-effort 다 — 삭제 자체가 실패해도 로그만 남기고 전파하지 않는다
     * (실패 경로에 새 throw 를 만들지 않는다).
     *
     * fsync 가 보장하는 것은 tmp **파일 내용**의 디스크 확정뿐이며, 목적지 디렉터리
     * 엔트리(rename 결과) 의 sync 는 하지 않습니다 (클래스 KDoc "내구성 계약" 참조).
     *
     * @param path 저장 경로 (절대 경로)
     * @param writer OutputStream에 데이터를 작성하는 콜백.
     *               콜백 종료 시 OutputStream은 자동으로 close됩니다 (호출자는 close 불필요).
     * @throws FileOperationException.NoSpace tmp 쓰기 · 동기화가 공간 부족으로 실패했을 때
     * @throws FileOperationException.Failed 그 밖의 tmp 쓰기 · 동기화 실패, 부모 디렉터리 생성 실패, 이동 실패
     *
     * 예시:
     * ```kotlin
     * fileManager.writeAtomic("/path/to/document.typen") { output ->
     *     serializer.serialize(document, bodies, output)
     * }
     * ```
     */
    @Throws(FileOperationException::class)
    suspend fun writeAtomic(path: String, writer: (OutputStream) -> Unit)

    /**
     * 파일 기반 읽기 — 로컬 파일 path 기반. 존재 · 종류를 검사한 뒤 콜백에 [File] 을 넘긴다 — 콜백이 스스로 연다(임의 접근 읽기).
     *
     * 콜백 안에서 난 표준 입출력 예외는 이 모듈의 예외로 바꾸고(없는 파일 → [FileOperationException.NotFound], 그 밖 →
     * [FileOperationException.Failed]), 콜백이 던진 그 밖의 예외(문서 예외 등)는 그대로 나간다.
     *
     * @param path 파일 절대 경로
     * @param reader 파일을 받아 결과를 반환하는 콜백
     * @return reader 콜백의 반환값
     * @throws FileOperationException.NotFound 파일이 존재하지 않는 경우
     * @throws FileOperationException.Failed 읽기 실패 (path가 디렉토리인 경우 등)
     */
    @Throws(FileOperationException::class)
    suspend fun <T> readFile(path: String, reader: (File) -> T): T

    /**
     * 파일 삭제 (path 전용).
     *
     * 지정된 경로의 파일을 삭제합니다.
     * 디렉터리는 삭제할 수 없습니다 (파일만 삭제 가능).
     *
     * URI 기반 삭제는 SAF에서 사용자 권한 흐름이 다르므로 본 인터페이스에서 제공하지 않습니다.
     *
     * @param path 삭제할 파일 경로 (절대 경로)
     * @throws FileOperationException.NotFound 파일이 존재하지 않는 경우
     * @throws FileOperationException.Failed 삭제 실패 (권한 문제 등)
     */
    @Throws(FileOperationException::class)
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

    /**
     * [src] 를 [dst] 로 옮겨 목적지를 원자 교체한다 (rename) — 목적지 교체 정책의 정본.
     *
     * `ATOMIC_MOVE` 를 우선 시도하고, 파일시스템이 이를 지원하지 않으면 `REPLACE_EXISTING` 단독 move 로 폴백한다(발생 시
     * 경고 로그). 정상 경로에서는 목적지가 단일 디렉터리 엔트리 교체로 갱신되므로 읽기 측은 어느 시점에도 빈/부분 파일을 보지
     * 않는다 — 구 값 전체 또는 신 값 전체만 관측된다. 폴백 경로는 JDK 규약상 copy + delete 로 강등될 수 있어 원자성이 보장되지
     * 않는다 — 방어적 안전망일 뿐이며, 앱 데이터 파티션 내부 이동(cacheDir → filesDir)에서는 발생하지 않는다.
     *
     * [writeAtomic] 의 마지막 단계와 Library 썸네일의 교체가 같은 절차를 쓴다.
     *
     * @param src 교체에 쓸 원본 (일반적으로 tmp 스테이징 파일)
     * @param dst 최종 목적지 경로
     * @throws FileOperationException.Failed 이동 실패 (원인 보존)
     */
    @Throws(FileOperationException::class)
    suspend fun moveReplacing(src: File, dst: File)
}
