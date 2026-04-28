package com.starpiece.docunote.presentation.util

import java.util.Locale

/**
 * 파일 크기를 사람이 읽기 쉬운 형식으로 포맷한다 (DOCUNOTE-137 Stage 2, Planning §3.4.1).
 *
 * # 정책
 *
 * - 1024 기반 자동 스위칭 (B / KB / MB / GB)
 * - 1KB 미만: `"{n} B"` (정수)
 * - 1MB 미만: `"{n.n} KB"` (소수 1자리)
 * - 1GB 미만: `"{n.nn} MB"` (소수 2자리)
 * - 그 이상: `"{n.nn} GB"` (소수 2자리)
 *
 * # null 처리 (D9 forward-compat)
 *
 * `bytes == null` 인 경우 빈 문자열을 반환한다. `LibraryItem.fileSize` 가 구 인덱스
 * (schemaVersion 1) 에서 `null` 로 로드되었을 때, 자가 복구 또는 다음 mutation 까지
 * UI 가 안전하게 빈 표시를 유지하도록 한다.
 *
 * # Locale 결정
 *
 * 소수 구분자를 `.` 으로 고정하기 위해 `Locale.US` 를 사용한다 (사용자 환경의
 * `Locale.getDefault()` 가 `,` 를 사용하는 지역에서도 일관된 표기 보장).
 *
 * # 위치 결정 (Investigation §2.4.3)
 *
 * UI 표시 전용 헬퍼이므로 `presentation/util` 에 배치한다. 도메인 정책 (예: 최대 파일
 * 크기 제한) 도입 시 그때 도메인 계층으로 이동한다 (YAGNI).
 *
 * @param bytes 바이트 단위 파일 크기 (null 가능)
 * @return 포맷된 문자열 (null 입력 시 빈 문자열)
 */
fun formatFileSize(bytes: Long?): String {
    if (bytes == null) return ""
    val kb = 1024.0
    val mb = kb * 1024
    val gb = mb * 1024
    return when {
        bytes >= gb.toLong() -> String.format(Locale.US, "%.2f GB", bytes / gb)
        bytes >= mb.toLong() -> String.format(Locale.US, "%.2f MB", bytes / mb)
        bytes >= kb.toLong() -> String.format(Locale.US, "%.1f KB", bytes / kb)
        else -> "$bytes B"
    }
}
