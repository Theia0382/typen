package com.starpiece.typen.core.storage.serializer.typen

import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import com.starpiece.typen.core.document.exception.InvalidTypenFormatException
import java.io.BufferedInputStream
import java.util.zip.ZipException

/**
 * .typen 형식 식별 — ZIP 로컬 헤더 서명 · 첫 항목 이름 · mimetype 내용(magic bytes, EPUB 방식) 검사.
 *
 * 파일 이름 · 확장자는 보지 않는다 — 식별 문맥(Import 의 스테이징 파일 · 3.x 판 열기)은 이름을 믿지 않는다.
 *
 * 형식 식별만 수행하며, 직렬화/역직렬화는 [TypenDocumentSerializer] 책임입니다.
 *
 * 첫 항목 판정은 [verifyFirstEntry] 한 지점이다 — 이름을 내용보다 먼저 보고, mimetype 내용은 판정에 필요한
 * 만큼(구현의 `MIMETYPE_READ_LIMIT`)만 읽는다. [verifyMagic] 과 2.x reader 가 함께 쓴다.
 *
 * 자원 관리 계약:
 * - 받은 [InputStream] 을 close 하지 않음 (호출자 책임)
 * - 내부적으로 [BufferedInputStream] 으로 자동 래핑하므로 호출자는 mark 지원 여부 신경 X
 *
 * 예외 정책:
 * - 검사 실패는 [InvalidTypenFormatException] (Reason 포함)
 * - 진정한 I/O 실패 (디스크 오류 등) 는 [java.io.IOException] 그대로 전파
 */
interface FormatDetector {

 /** Import 스테이징 복사가 [verifyHead] 에 넘길 앞부분의 크기 (바이트) — 로컬 헤더 고정부 + `mimetype` 이름. */
 val headProbeSize: Int

 /**
 * Magic bytes 검사 (EPUB 방식).
 *
 * 절차:
 * 1. ZIP 로컬 헤더 (PK\x03\x04, 4 bytes) 검증
 * 2. 첫 entry 를 [verifyFirstEntry] 로 판정 — 이름이 [TypenFormat.MIMETYPE_ENTRY_NAME] 인지 먼저, 그다음 내용이
 *    [TypenFormat.MIME_TYPE] 인지 (UTF-8, 끝 개행 trim, [MIMETYPE_READ_LIMIT] 바이트까지만 읽음)
 *
 * 자원 관리:
 * - [input] 을 close 하지 않음 (호출자 책임)
 * - [ZipInputStream] 사용 시 [NoCloseInputStream] 으로 underlying 보호
 * - [ZipInputStream] 자체는 try-finally로 명시적 close
 *
 * Import 게이트([TypenImportInspector])와 3.x 판 reader([com.starpiece.typen.core.storage.serializer.typen.v3.TypenV3Reader])가
 * 본 메서드로 mimetype 을 검증하고, 2.x 순차 reader([com.starpiece.typen.core.storage.serializer.typen.v2.TypenV2Reader])는
 * 항목을 읽으며 [verifyFirstEntry] 로 같은 판정을 한다 — 로컬 헤더 서명 값 검사는 본 메서드만 한다.
 *
 * @param input 검사할 [InputStream]. mark 미지원 시 자동 [BufferedInputStream] 래핑.
 * @throws InvalidTypenFormatException 검증 실패 시 (Reason 포함)
 * @throws java.io.IOException 진정한 I/O 실패 시
 */
 fun verifyMagic(input: InputStream)

 /**
 * 스테이징 복사가 받은 앞부분 [head] 의 첫 [length] 바이트로 ZIP 로컬 헤더 서명과 첫 항목 이름을 검사한다 — 입력을 끝까지
 * 복사하기 전에 `.typen` 이 아닌 입력을 거부하는 조기 판정. 판정 reason 은 같은 입력에 대한 [verifyMagic] 과 같다.
 *
 * - 서명(앞 4 바이트)이 다르면 거부한다. 4 바이트를 받기 전에 입력이 끝났으면([ended]) 빈 파일로 거부한다
 * - 로컬 헤더의 이름 길이 · 이름이 `mimetype` 이 아니면 거부한다 — 이름까지 아직 받지 못했으면(길이 < [HEAD_PROBE_SIZE])
 *   받은 데까지만 보고 통과시킨다. 나머지(첫 항목 내용)는 복사 뒤 [verifyMagic] 이 한다
 *
 * @param head 앞부분 버퍼.
 * @param length [head] 에서 유효한 바이트 수.
 * @param ended 입력이 [length] 바이트에서 끝났는가.
 * @throws InvalidTypenFormatException 서명 불일치(`NOT_A_ZIP`) · 4 바이트 미만으로 끝남(`EMPTY_FILE`) · 첫 이름이 mimetype 아님
 *   (`MISSING_MIMETYPE_ENTRY`)
 */
 fun verifyHead(head: ByteArray, length: Int, ended: Boolean)

 /**
 * 첫 항목 [entry] 가 mimetype 인지 이름부터 보고, 내용을 [MIMETYPE_READ_LIMIT] + 1 바이트까지만 읽어 판정한다 — 첫 항목이
 * 크거나 이름이 틀린 입력을 끝까지 읽기 전에 거부한다.
 *
 * @param entry [zipIn] 이 방금 연 첫 항목.
 * @param zipIn 첫 항목에 놓인 스트림 — 내용을 최대 [MIMETYPE_READ_LIMIT] + 1 바이트 소비한다.
 * @return 읽은 mimetype 내용 바이트(판정을 통과했으면 [MIMETYPE_READ_LIMIT] 이하).
 * @throws InvalidTypenFormatException 이름이 mimetype 아님(`MISSING_MIMETYPE_ENTRY`) · 내용 불일치(`MIMETYPE_CONTENT_MISMATCH`)
 * @throws ZipException 항목 데이터를 풀지 못한 경우 — 호출자가 자기 문맥의 예외로 바꾼다
 */
 fun verifyFirstEntry(entry: ZipEntry, zipIn: ZipInputStream): ByteArray
}
