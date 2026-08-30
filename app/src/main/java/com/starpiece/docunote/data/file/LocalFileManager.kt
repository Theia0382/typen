package com.starpiece.docunote.data.file

import android.content.Context
import android.util.Log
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
 * FileManager 구현 (Android Local Storage 기반)
 *
 * Android Storage API를 사용한 로컬 파일 시스템 관리자입니다.
 * Stream 기반 atomic write/read를 제공합니다
 *
 * # Hybrid SafFileBridge
 *
 * Path-only Stream API 만 제공합니다. Uri 처리 책임은 [SafFileBridge] 가 위임받아
 * 처리하며, atomic 정책 봉인은 보존됩니다. 단, 아래 "path 목적지 원자화" 절이 설명하듯
 * 두 클래스의 atomic 정책은 **더 이상 동일하지 않습니다** — path 모드는 목적지 원자
 * 교체를 제공하지만 uri 모드는 ContentResolver 스트림 제약으로 제공하지 않습니다.
 *
 * Atomic 정책 봉인 메커니즘:
 * - tmp 디렉토리 / 신규 tmp 파일 발급은 [newTmpFile] / [tmpDir] (internal 가시성)
 * - [SafFileBridge] 가 동일 패키지 internal API 를 활용하여 SAF Uri 흐름에서도 tmp
 * 스테이징 절차를 재사용 — 단 목적지 교체 단계는 [SafFileBridge] 고유 정책을 따릅니다
 *
 * # MVP 기능
 * - 앱 전용 내부 저장소 사용
 * - 기본 디렉터리: `/data/data/[package]/files/library/`
 * - Atomic Write (cache tmp + 목적지 원자 교체)
 * - Stream 기반 I/O (ByteArray 메모리 적재 회피)
 * - 자동 디렉터리 생성
 * - 저장 공간 확인
 *
 * # baseDir 정책
 *
 * baseDir 은 `filesDir/library` (앱 전용 내부 저장소) 를 사용합니다. 이 정책의 근거:
 * - 앱 제거 시 데이터 자동 정리 (사용자 명시적 export 외 잔존 방지)
 * - 외부 저장소 접근 권한 불필요 (Scoped Storage 미고민)
 * - SAF 통합 흐름 (Import / Export) 과 일관 (외부 ↔ 내부 명확 분리)
 *
 * 별도 마이그레이션 코드는 두지 않습니다 (기존 사용자 데이터 없음).
 *
 * # Atomic Write 알고리즘 — path 목적지 원자화
 *
 * 1. `context.cacheDir/dnote-tmp/{uuid}.tmp`에 writer 콜백을 통해 결과 작성
 * 2. `os.fd.sync()` 로 tmp 파일 **내용**을 디스크에 내구성 확정(fsync) — rename 이전에
 * 수행하여 AOSP `AtomicFile.finishWrite`(flush → sync → close → rename)와 동형 순서를
 * 유지한다
 * 3. 디스크 풀 사전 체크 (`usableSpace` 기준) — rename 은 동일 볼륨 내 이동이라 추가
 * 공간이 원리상 불요하나, 공개 `InsufficientStorageException` 계약을 보존하는
 * 방어적 체크로 유지한다
 * 4. `Files.move(tmp, target, REPLACE_EXISTING, ATOMIC_MOVE)` 로 목적지를 원자 교체
 * (동일 파일시스템 내 rename — tmp 는 `cacheDir`, target 은 `filesDir` 로 디렉터리는
 * 다르지만 같은 앱 데이터 파티션이다. `ATOMIC_MOVE` 미지원 파일시스템에서는
 * `REPLACE_EXISTING` 단독 move 로 폴백)
 * 5. move 는 tmp 파일을 목적지로 옮기므로 성공 시 tmp 는 그 자리에 남지 않음.
 * 실패(writer 예외 / 디스크 부족 / move 실패) 시에는 tmp 를 best-effort 로 삭제
 * (삭제 실패는 로그만 남기고 전파하지 않음 — 소비자 0건 + purge 루틴 부재로 사문화된
 * "복구용 보존" 계약을 폐기하고, 실패마다 누적되는 tmp 파일을 정리한다)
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
 * 다른 예외와 동일하게 **원형 그대로 전파**합니다 — 아래 예외 매핑 사다리는 move 단계만
 * 도메인 `IOException` 으로 wrap 하고 write 단계(tmp 작성 + sync)는 wrap 하지 않으므로,
 * sync 전용 wrap 을 추가하지 않는 것이 최소 변경·일관 거동입니다. 지연 할당
 * 파일시스템에서는 디스크 풀이 `usableSpace` 사전 체크보다 먼저 `fd.sync()` 에서 드러날
 * 수 있으나, `InsufficientStorageException` 사전 체크는 원래부터 망라 계약이 아닌
 * 방어적 체크이며 그 계약·위치는 이 변경으로 바뀌지 않습니다.
 *
 * # 추가
 * - Storage Access Framework 추가 통합
 * - 사용자 지정 저장 위치
 * - 파일 브라우저 UI 연동
 *
 * # 추가
 * - Scoped Storage 완전 지원
 * - MediaStore API 통합
 *
 * @param context Android Context (Application Context 권장)
 */
class LocalFileManager(
 private val context: Context
) : FileManager {

 private companion object {
 private const val TAG = "LocalFileManager"
 }

 /**
 * 기본 저장 디렉터리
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
 // Stream API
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
 var moved = false
 try {
 // 1) tmp에 writer 결과 작성 (자동 close)
 FileOutputStream(tmp).use { os ->
 writer(os)
 os.flush()
 // 2) rename 전 내용 내구성 확정 — AtomicFile.finishWrite 순서 동형 (D7=B).
 // SyncFailedException 은 write 단계 예외와 동일하게 원형 전파한다(클래스 KDoc
 // "내구성 계약" 참조) — 여기서 별도로 잡지 않는다.
 os.fd.sync()
 }

 // 3) 디스크 풀 사전 체크 (path는 usableSpace 사용 가능)
 // rename 은 동일 볼륨 내 이동이라 추가 공간이 원리상 불요하나, 공개
 // InsufficientStorageException 계약과 기존 가드를 보존하는 방어적 체크로 유지한다.
 val available = targetFile.parentFile?.usableSpace ?: 0L
 val tmpSize = tmp.length()
 if (available < tmpSize) {
 throw InsufficientStorageException(
 "Not enough storage space. Required: ${formatBytes(tmpSize)}, " +
 "Available: ${formatBytes(available)}."
 )
 }

 // 4) tmp → 사용자 path 목적지 원자 교체 (rename). 성공 시 tmp 는 목적지로
 // 옮겨져 그 자리에 남지 않으므로 별도 삭제가 불필요하다.
 try {
 moveAtomically(tmp, targetFile)
 } catch (e: InsufficientStorageException) {
 throw e
 } catch (e: java.io.IOException) {
 throw IOException(
 "Failed to move temporary file to target: $path.",
 e
 )
 }

 moved = true
 } finally {
 // 5) moved 는 실패 계약의 판정 축이다: true 면 move 가 tmp 를 target 으로
 // 소비(rename)해 tmp 는 이미 그 자리에 없다 — 정리할 것이 없다.
 // false 면 writer 예외 / 디스크 부족 / move 실패 중 하나이고, 소비자 0건 +
 // purge 루틴 부재로 사문화된 "복구용 보존" 계약을 폐기하고 tmp 를
 // best-effort 로 삭제한다 (삭제 실패는 로그만 — 새 throw 를 만들지 않는다).
 if (!moved) {
 val deleted = tmp.delete()
 Log.d(TAG, "writeAtomic failed, tmp cleanup best-effort (deleted=$deleted): ${tmp.absolutePath}")
 }
 }
 }
 }

 /**
 * tmp 파일을 target 위치로 원자 교체(rename)한다.
 *
 * `ATOMIC_MOVE` 를 우선 시도하고, 파일시스템이 이를 지원하지 않으면
 * (`AtomicMoveNotSupportedException`) `REPLACE_EXISTING` 단독 move 로 폴백한다.
 * tmp(cacheDir)와 target(filesDir)은 Android·Robolectric 양쪽에서 동일 파일시스템
 * 위에 있으므로 정상 경로에서는 `ATOMIC_MOVE` 가 성립한다 — 폴백은 방어적 안전망이다.
 *
 * 교체 절차 자체는 [moveReplacingAtomically] 단일 정의에 위임한다 (Data 계층 SSoT).
 */
 private fun moveAtomically(tmp: File, target: File) = moveReplacingAtomically(tmp, target)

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
 *
 * # internal 가시성
 *
 * [SafFileBridge] 가 동일 패키지 내에서 tmp 디렉터리를 재사용하기 위한 internal API —
 * 목적지 교체(원자화) 정책은 위임 대상이 아니다.
 * 외부 모듈에서는 직접 사용 금지 — atomic write 봉인 메커니즘의 일부.
 */
 internal fun tmpDir(): File {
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
 *
 * # internal 가시성
 *
 * [SafFileBridge] 가 tmp 스테이징 절차(tmp 디렉터리·파일 발급)를 재사용하기 위한
 * internal API — 목적지 교체 정책은 위임 대상이 아닙니다.
 *
 * 호출 흐름:
 * 1. [SafFileBridge.writeAtomic] 호출
 * 2. [SafFileBridge] 가 [newTmpFile] 로 tmp 경로 획득
 * 3. tmp 작성 + ContentResolver.openOutputStream(uri) 복사
 * 4. [SafFileBridge] 가 정상 시 tmp 정리
 *
 * 외부 모듈에서는 직접 사용 금지 — atomic write 봉인 메커니즘의 일부.
 */
 internal fun newTmpFile(): File =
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
 * 와 통일하여 단일 진실 공급원(SSoT)을 유지합니다 (DRY).
 *
 * # 라이브러리 용도에서는 [generateLibraryFileName] 사용 권장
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
 * 라이브러리 항목용 파일 이름 생성
 *
 * 형식: `{id}.dnote` (예: `550e8400-e29b-41d4-a716-446655440000.dnote`).
 *
 * # 명명 근거
 *
 * - **인덱스 자가 복구 보장**: `fileName.removeSuffix(".dnote") = id` (UUID).
 * `LibraryIndexStore.parseManifestFromDnote` 가 이 invariant 에 의존.
 * - **동시 생성 안전**: 동시 createDocument 시 timestamp 충돌 회피
 * (UUID 발급은 시간 분해능과 무관).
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
