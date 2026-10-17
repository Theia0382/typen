package com.starpiece.docunote.data.serializer.dnote

import com.starpiece.docunote.domain.document.version.DnoteFormatVersion
import com.starpiece.docunote.domain.exception.CorruptedContainerException
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import java.io.ByteArrayInputStream

/**
 * .dnote 파일의 manifest.json 전체 스키마.
 *
 * .dnote ZIP 컨테이너 내 마지막 entry로 저장되며, 파일의 메타데이터와
 * part 목록(무결성 검증 정보 포함)을 담습니다.
 *
 * JSON 예시 (formatVersion 4.0):
 * ```json
 * {
 * "format": "dnote",
 * "formatVersion": "4.0",
 * "appVersion": "0.1.0",
 * "displayName": "회의록 2026-04-28",
 * "createdAt": "2026-04-26T12:34:56Z",
 * "modifiedAt": "2026-04-26T12:35:42Z",
 * "parts": [
 * { "name": "document.json", "type": "application/json", "required": true,
 * "checksum": "sha256:..." }
 * ]
 * }
 * ```
 *
 * # 시간 처리
 * - `createdAt` / `modifiedAt` 는 ISO-8601 UTC String으로 보관 (예: "2026-04-26T12:34:56Z")
 * - 본 모델은 String만 받고 시간 검증/생성 로직 없음
 * - 모델 생성 시 빈 문자열("") 허용 (writer 가 `Instant.now().toString()` 주입)
 *
 * # displayName
 *
 * 라이브러리 항목의 사용자 표시 이름을 manifest 에 영속화합니다.
 * 인덱스 손상 시 자가 복구 (.dnote 스캔 + manifest 부분 파싱)로 복원하기 위함.
 *
 * - 기본값 `""` → 이 필드가 없는 구세대 파일 로드 시 `ignoreUnknownKeys=true` 와 결합되어 안전
 * - 빈 문자열은 "displayName 미설정" 시그널 → 자가 복구 시 fileName(UUID) 등으로 fallback
 * - Loose 호환성 (Major 버전 일치) 정책에 따라 Minor 버전 간 양방향 forward compat 보장
 *
 * # 검증 (모델 단계)
 * - `format` 필드는 [DnoteFormat.FORMAT_IDENTIFIER] 와 정확히 일치해야 함
 * - 그 외 필드는 형식 검증 없음 (writer / reader 책임)
 *
 * @property format 형식 식별자 (반드시 "dnote")
 * @property formatVersion 형식 버전 (Custom Serializer로 String 변환)
 * @property appVersion 생성한 앱 버전 (예: "0.1.0", BuildConfig.VERSION_NAME)
 * @property displayName 라이브러리 표시 이름
 * @property createdAt 생성 시각 (ISO-8601 UTC String, 모델은 검증 안 함)
 * @property modifiedAt 수정 시각 (ISO-8601 UTC String, 모델은 검증 안 함)
 * @property parts ZIP entry 메타데이터 목록 (Loose: 빈 리스트 허용)
 * @throws IllegalArgumentException format이 [DnoteFormat.FORMAT_IDENTIFIER]와 다를 때
 */
@Serializable
data class DnoteManifest(
 val format: String = DnoteFormat.FORMAT_IDENTIFIER,
 val formatVersion: DnoteFormatVersion = DnoteFormatVersion.CURRENT,
 val appVersion: String = "",
 val displayName: String = "",
 val createdAt: String = "",
 val modifiedAt: String = "",
 val parts: List<DnotePartEntry> = emptyList()
) {
 init {
 require(format == DnoteFormat.FORMAT_IDENTIFIER) {
 "format must be \"${DnoteFormat.FORMAT_IDENTIFIER}\", got: \"$format\""
 }
 }

 companion object {

 /**
 * manifest.json 바이트 → [DnoteManifest] — 판과 무관한 해석 지점 하나. 해석 · 검증 실패는 모두
 * [CorruptedContainerException].
 */
 @OptIn(ExperimentalSerializationApi::class)
 internal fun parse(json: Json, bytes: ByteArray): DnoteManifest = try {
 json.decodeFromStream<DnoteManifest>(ByteArrayInputStream(bytes))
 } catch (e: kotlinx.serialization.SerializationException) {
 throw CorruptedContainerException("manifest.json 파싱에 실패했습니다 (.dnote 컨테이너 손상)", e)
 } catch (e: IllegalArgumentException) {
 // init require (format != "dnote") 또는 DnoteFormatVersion.parse 형식 오류
 throw CorruptedContainerException("manifest.json 검증에 실패했습니다: ${e.message}", e)
 }
 }
}
