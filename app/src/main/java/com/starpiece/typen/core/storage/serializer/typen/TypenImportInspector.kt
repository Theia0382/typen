package com.starpiece.typen.core.storage.serializer.typen

import java.io.File
import com.starpiece.typen.core.document.exception.CorruptedContainerException
import com.starpiece.typen.core.document.exception.InputTooLargeException
import com.starpiece.typen.core.document.exception.InvalidTypenFormatException

/**
 * Import 게이트의 기술 상한 — 정상 문서가 닿지 않는, 앱이 메모리에 올릴 수 없는 크기다(크기 정책이 아니다).
 *
 * 값의 원칙: 측정 기기 힙(512 MiB)에서 `ZipFile` 경로의 항목 읽기는 항목 크기의 약 2 배를 한 순간에 쓰므로 256 MiB 넘는 항목은
 * 읽기만으로 힙을 넘는다. 3.x 판(Major 3 · 4)을 열 때 한꺼번에 오르는 항목(manifest · 구조 · 전 LOD)은 해독이 원 바이트의 최대 약 3 배라
 * 합이 256 MiB 면 그것만으로 힙을 넘는다. 2.x reader 는 전 항목을 메모리에 쥔 채 구조를 해석하므로 그 합도 같은 원칙이다.
 * 항목 수 · 이름 길이는 정상 문서(항목 수 = 3 + 2 × 이미지 수 + 2 × 획 있는 페이지 수, 이름 수십 바이트)가 닿지 않는 값이다.
 *
 * @property maxEntryUncompressedBytes 항목 하나의 풀린 크기 상한.
 * @property maxEagerUncompressedBytes 3.x 판의 열기 즉시 적재분(manifest · `document.json` · 페이지 LOD · 이미지 LOD) 풀린 크기 합 상한.
 * @property maxLegacyTotalUncompressedBytes 2.x(또는 판 미상) 파일의 전 항목 풀린 크기 합 상한.
 * @property maxEntryCount 항목 수 상한.
 * @property maxEntryNameBytes 항목 이름의 UTF-8 바이트 수 상한.
 */
data class ImportLimits(
    val maxEntryUncompressedBytes: Long,
    val maxEagerUncompressedBytes: Long,
    val maxLegacyTotalUncompressedBytes: Long,
    val maxEntryCount: Int,
    val maxEntryNameBytes: Int,
) {
    companion object {
        /** 앱의 Import 게이트가 쓰는 값. */
        val DEFAULT = ImportLimits(
            maxEntryUncompressedBytes = 256L * 1024 * 1024,
            maxEagerUncompressedBytes = 256L * 1024 * 1024,
            maxLegacyTotalUncompressedBytes = 256L * 1024 * 1024,
            maxEntryCount = 16_384,
            maxEntryNameBytes = 1_024,
        )
    }
}

/**
 * 외부 `.typen` 의 ZIP 검사 게이트 — Import 가 스테이징 파일을 열기 전에 부른다. 통과한 파일은 뒤의 모든 읽기가 같은 항목 ·
 * 같은 바이트를 보고, 그 읽기가 기술 상한 안에 묶인다.
 *
 * Import 뒤의 읽기는 해석이 둘이다 — 3.x 판 열기 · 컨테이너 세션 · 본문 선검증은 중앙 디렉터리([ZipFile]), 2.x reader 는 로컬
 * 헤더 순차([ZipInputStream]). 그래서 두 해석으로 각각 항목을 실제로 풀어 (이름 · 크기 · CRC-32) 를 세고 서로 대조한다:
 *
 * 1. [FormatDetector.verifyMagic] — 로컬 헤더 서명 · 첫 항목 이름 · mimetype 내용
 * 2. 로컬 순차 단계 — 항목마다 이름 길이 · 항목 수 · 같은 이름 · 두 구현의 판정이 갈리는 이름(NUL · `/` 시작 · `..` 요소 ·
 *    UTF-8 로 풀리지 않아 대체 문자가 든 이름)을
 *    판정하고, 내용을 흘려 세다 항목 상한을 넘는 순간 거부한다. `manifest.json` 은 바이트로도 받아 형식 Major 를 얻는다
 * 3. 합계 판정 — Major 가 [TypenV3Reader.MAJORS](3 · 4) 면 열기 즉시 적재분 합, 그 밖이면(2.x · 미상) 전 항목 합
 * 4. 중앙 디렉터리 단계 — 항목 수 · 순서 · 이름이 2 와 같은지, 선언 크기가 항목 상한 안인지(읽기 전), 흘려 센 실제 크기 ·
 *    CRC 가 중앙 디렉터리의 선언과 같고 2 의 같은 순번 기록과 같은지
 *
 * 선언 크기를 믿지 않는다 — 뒤의 `ZipFile` 읽기는 선언 크기만큼 버퍼를 먼저 잡으므로 선언이 실제와 같다는 것까지 여기서
 * 보장한다. 이름 판정은 기기(Android libcore)가 이미 거부하는 입력도 게이트가 스스로 거부해 단위 테스트(호스트 JDK)와 같은
 * 판정에 이르게 한다.
 *
 * 메모리에 항목을 쌓지 않는다 — 버퍼 하나로 흘려 보내며 바이트 수와 CRC 만 센다(manifest 한 항목만 바이트로 받는다).
 */
interface TypenImportInspector {

    /**
     * [file] 을 검사한다.
     *
     * @param limits 기술 상한 — 앱은 [ImportLimits.DEFAULT].
     * @throws InvalidTypenFormatException 첫 항목 · magic 위반
     * @throws CorruptedContainerException ZIP 손상 · 같은 이름 항목 · 두 구현의 판정이 갈리는 이름(NUL · `/` 시작 · `..` 요소 ·
     *   대체 문자) · 두 해석의 항목 열 · 크기 · CRC 불일치
     * @throws InputTooLargeException 기술 상한 초과
     * @throws java.io.IOException 그 밖의 파일 읽기 실패
     */
    fun inspect(file: File, limits: ImportLimits = ImportLimits.DEFAULT)
}
