package com.starpiece.typen.data.library

import com.starpiece.typen.core.document.format.TypenFileType
import java.io.File

/**
 * Library 의 `.typen` 디렉터리와 항목 파일 이름 — 경로 배치의 정본.
 *
 * # 디렉터리 정책
 *
 * 디렉터리는 `filesDir/library` (앱 전용 내부 저장소) 다. 이 정책의 근거:
 * - 앱 제거 시 데이터 자동 정리 (사용자 명시적 export 외 잔존 방지)
 * - 외부 저장소 접근 권한 불필요 (Scoped Storage 미고민)
 * - SAF 통합 흐름 (Import / Export) 과 일관 (외부 ↔ 내부 명확 분리)
 *
 * 인덱스 · 저장 실패 기록 · 복구 스냅샷 · 뷰포트 앵커 · 페이지 넘김 방향 사이드카도 이 디렉터리에 둔다.
 *
 * @param filesDir 앱 전용 내부 저장소(`Context.filesDir`)
 */
class LibraryFiles(private val filesDir: File) {

    /** `.typen` 디렉터리 — 처음 쓸 때 만든다. */
    private val baseDir: File by lazy {
        File(filesDir, DIRECTORY_NAME).apply {
            if (!exists()) {
                mkdirs()
            }
        }
    }

    /**
     * `.typen` 디렉터리의 절대 경로.
     *
     * @return 기본 디렉터리 절대 경로
     */
    fun getDefaultDirectory(): String = baseDir.absolutePath

    /**
     * 라이브러리 항목용 파일 이름 — `{id}.typen` (예: `550e8400-e29b-41d4-a716-446655440000.typen`).
     *
     * # 명명 근거
     *
     * - **인덱스 자가 복구 보장**: `fileName.removeSuffix(".typen") = id` (UUID).
     *   `LibraryIndexStore.parseManifestFromTypen` 이 이 invariant 에 의존.
     * - **동시 생성 안전**: 동시 createDocument 시 timestamp 충돌 회피
     *   (UUID 발급은 시간 분해능과 무관).
     *
     * @param id 라이브러리 항목 ID (UUID 권장, 비공백 문자열)
     * @return `{id}.typen` 형식 파일 이름
     */
    fun generateLibraryFileName(id: String): String = "$id${TypenFileType.EXTENSION_WITH_DOT}"

    /**
     * 파일 이름을 `.typen` 디렉터리의 절대 경로로 바꾼다.
     *
     * @param fileName 파일 이름 (경로 제외)
     * @return 절대 경로
     */
    fun getAbsolutePath(fileName: String): String = File(baseDir, fileName).absolutePath

    private companion object {
        /** `filesDir` 아래 `.typen` 디렉터리의 이름. */
        const val DIRECTORY_NAME = "library"
    }
}
