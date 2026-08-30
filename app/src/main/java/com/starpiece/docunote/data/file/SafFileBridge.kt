package com.starpiece.docunote.data.file

import android.content.Context
import android.net.Uri
import com.starpiece.docunote.domain.exception.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream

/**
 * SAF Uri ↔ FileManager atomic 정책 어댑터 (Hybrid 패턴).
 *
 * # 책임
 *
 * - Android Uri (SAF 결과) 를 [FileManager] 의 atomic write/read 정책 흐름에 통합
 * - [LocalFileManager] 의 tmp 디렉토리 발급 절차를 재사용 (목적지 원자 교체 정책은 재사용 대상 아님)
 *
 * # 책임 분리 (Hybrid 패턴)
 *
 * - [FileManager] / [LocalFileManager]: Path 기반 atomic write/read (Platform-agnostic interface).
 *   Android Framework 의존 0.
 * - [SafFileBridge] (본 클래스): SAF Uri 처리 (Android Framework 의존 — Data Layer 어댑터, 정당).
 *
 * # 사용 위치
 *
 * - **현재 production 호출자 0**: LocalLibraryRepository 가 InputStream / OutputStream
 *   추상화로 SAF Uri I/O 를 직접 처리하므로 SafFileBridge 는 production 흐름에서 미사용.
 * - **본 클래스 보존 사유**: 단위 테스트 (`SafFileBridgeTest`) 가 atomic 정책 봉인 보존
 *   계약을 검증 중 + 향후 SAF Export / Import 메뉴 재도입 시 재활용 가능.
 *
 * # Atomic Write 정책 — path 모드(FileManager)와 다른 정책
 *
 * 1. [LocalFileManager.newTmpFile] 로 tmp 경로 획득 (internal API 위임)
 * 2. tmp 파일에 writer 콜백을 통해 직렬화 결과 작성
 * 3. ContentResolver.openOutputStream(uri) 로 tmp → uri **스트리밍 복사**
 * 4. 정상 시 tmp 즉시 삭제, 실패 시 tmp 를 삭제하지 않고 남긴다 — 다만 production
 *    호출자가 0 건인 현재는 그 잔존 tmp 를 읽어 재개하는 소비자·purge 루틴이 없다.
 *    이 파일은 격리 사이드카 기반 편집 스냅샷 복구(별도 층)의 일부가 아니다 — 수동
 *    회수(디버깅) 목적의 부산물일 뿐, 사용자 대면 복구 경로를 제공하지 않는다
 *
 * tmp 스테이징 절차(1~2)는 [FileManager]/[LocalFileManager] 의 path 모드와 동일하게
 * 재사용하지만, **목적지 교체 단계(3)는 동일 atomic 정책이 아닙니다** — path 모드는
 * `Files.move(..., ATOMIC_MOVE)` 로 목적지를 원자 교체해 reader 가 빈/부분 파일을
 * 보지 않는 창(window)이 없는 반면, 본 클래스는 `ContentResolver` 가 노출하는 것이
 * 스트림 API 뿐이라(파일시스템 rename 접근 불가) uri 목적지를 원자적으로 교체할 수
 * 없습니다 — 복사 도중 실패하면 uri 가 가리키는 대상이 부분 내용 상태로 남을 수
 * 있습니다. usableSpace 기반 사전 디스크 풀 체크도 SAF 에는 없습니다 (아래 "SAF 한계" 참조).
 *
 * tmp 디렉토리 SSoT 는 [LocalFileManager] 가 보유 — 동일 패키지 internal 가시성 활용으로
 * SSoT 분산 회피.
 *
 * # Resource 관리 책임
 *
 * `writer` / `reader` 에 전달되는 OutputStream / InputStream 은 콜백 종료 시 본 클래스가
 * 자동으로 close 합니다. 호출자는 직접 close 하지 않아야 합니다.
 *
 * # 호출 예시
 *
 * ```kotlin
 * // 저장
 * safFileBridge.writeAtomic(uri) { output ->
 *     serializer.serialize(document, output)
 * }
 *
 * // 불러오기
 * val document = safFileBridge.readStream(uri) { input ->
 *     serializer.deserialize(input)
 * }
 * ```
 *
 * @property context Android Context (Application Context 권장 — ContentResolver 접근용)
 * @property fileManager [LocalFileManager] — atomic 정책 위임 (internal tmp 헬퍼 활용)
 *
 * @see FileManager
 * @see LocalFileManager
 */
class SafFileBridge(
    private val context: Context,
    private val fileManager: LocalFileManager
) {

    /**
     * Atomic write — SAF Uri 기반.
     *
     * cache 디렉토리에 tmp 파일을 작성한 후 ContentResolver를 통해 uri 로 복사합니다.
     * writer 콜백 내에서 발생한 예외는 사용자 uri 를 변경하지 않습니다.
     *
     * # 자원 관리 책임
     *
     * `writer` 에 전달되는 OutputStream 은 콜백 종료 시 자동으로 close 됩니다.
     * ContentResolver 로부터 얻은 OutputStream 또한 본 메서드가 close 책임을 가집니다.
     *
     * # SAF 한계
     *
     * SAF URI 는 `usableSpace` API 가 부재하므로 사전 디스크 풀 체크가 어렵습니다.
     * 복사 도중 디스크 풀 발생 시 IOException 으로 자연 전파되며, tmp 는 삭제되지 않고
     * 남습니다 (수동 회수 목적 — 이를 읽어 재개하는 자동 소비자는 없습니다).
     *
     * # 실패 시 동작
     *
     * - writer 콜백 예외 → tmp 보존, ContentResolver 미호출, target uri 미변경
     * - openOutputStream null → IOException + tmp 보존
     * - 복사 실패 (IO) → IOException (tmp 경로 메시지 포함) + tmp 보존
     *
     * @param uri 저장 위치 URI (SAF CREATE_DOCUMENT 결과)
     * @param writer OutputStream에 데이터를 작성하는 콜백 (자동 close)
     * @throws IOException openOutputStream 결과 null 또는 복사 실패. 메시지에 tmp 경로 포함.
     * @throws SecurityException URI 권한 없음 (Java 표준, 호출자가 처리)
     */
    @Throws(IOException::class)
    suspend fun writeAtomic(uri: Uri, writer: (OutputStream) -> Unit) {
        withContext(Dispatchers.IO) {
            // 1) tmp 경로 발급 — atomic 정책 SSoT 위임
            val tmp = fileManager.newTmpFile()
            var copied = false
            try {
                // 2) tmp에 writer 결과 작성 (자동 close)
                FileOutputStream(tmp).use { os ->
                    writer(os)
                    os.flush()
                }

                // 3) tmp → 사용자 uri 복사 (ContentResolver)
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
                // 4) atomic 정책: 정상 시 즉시 삭제, 실패 시 보존
                if (copied) {
                    tmp.delete()
                }
            }
        }
    }

    /**
     * Stream 기반 읽기 — SAF Uri 기반.
     *
     * # 자원 관리 책임
     *
     * `reader` 에 전달되는 InputStream 은 콜백 종료 시 자동으로 close 됩니다.
     * ContentResolver 로부터 얻은 InputStream 또한 본 메서드가 close 책임을 가집니다.
     *
     * @param uri 파일 URI (SAF OPEN_DOCUMENT 결과)
     * @param reader InputStream을 받아 결과를 반환하는 콜백 (자동 close)
     * @return reader 콜백의 반환값
     * @throws IOException openInputStream 결과 null 또는 읽기 실패
     * @throws SecurityException URI 권한 없음 (Java 표준, 호출자가 처리)
     */
    @Throws(IOException::class)
    suspend fun <T> readStream(uri: Uri, reader: (InputStream) -> T): T {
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
}
