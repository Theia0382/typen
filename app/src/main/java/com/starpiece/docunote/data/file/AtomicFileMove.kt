package com.starpiece.docunote.data.file

import com.starpiece.docunote.domain.common.logging.Logger
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

private const val TAG = "AtomicFileMove"

/**
 * [src] 를 [dst] 로 옮겨 목적지를 원자 교체한다 (rename) — Data 계층 목적지 교체 정책의 SSoT.
 *
 * # 절차
 *
 * `ATOMIC_MOVE` 를 우선 시도하고, 파일시스템이 이를 지원하지 않으면
 * ([AtomicMoveNotSupportedException]) `REPLACE_EXISTING` 단독 move 로 폴백한다(발생 시 경고 로그).
 *
 * # 보장 범위
 *
 * 정상 경로(`ATOMIC_MOVE` 성립)에서는 목적지가 단일 디렉터리 엔트리 교체로 갱신되므로, 읽기
 * 측은 어느 시점에도 빈/부분 파일을 보지 않는다 — 구 값 전체 또는 신 값 전체만 관측된다.
 * 폴백 경로는 JDK 규약상 copy + delete 로 강등될 수 있어 원자성이 보장되지 않는다 — 방어적
 * 안전망일 뿐이며, 앱 데이터 파티션 내부 이동(cacheDir → filesDir)에서는 발생하지 않는다.
 *
 * # 소비자
 *
 * [LocalFileManager] 의 `writeAtomic`(문서 본문 .dnote) 과
 * [com.starpiece.docunote.data.library.thumbnail.LibraryThumbnailLifecycle] 의 썸네일 webp 교체가 공유한다 —
 * 폴백 정책이 바뀌면 이 한 곳만 고치면 된다.
 *
 * @param src 교체에 쓸 원본 (일반적으로 tmp 스테이징 파일)
 * @param dst 최종 목적지 경로
 * @param logger 원자 이동 미지원 폴백을 남기는 로깅 포트
 * @throws java.io.IOException 이동 실패 (호출자가 자신의 실패 계약에 맞게 처리)
 */
internal fun moveReplacingAtomically(src: File, dst: File, logger: Logger) {
    try {
        Files.move(
            src.toPath(),
            dst.toPath(),
            StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.ATOMIC_MOVE,
        )
    } catch (e: AtomicMoveNotSupportedException) {
        logger.warning(
            TAG,
            "ATOMIC_MOVE unsupported for ${src.absolutePath} -> ${dst.absolutePath}; " +
                "falling back to non-atomic move",
            e,
        )
        Files.move(src.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
}
