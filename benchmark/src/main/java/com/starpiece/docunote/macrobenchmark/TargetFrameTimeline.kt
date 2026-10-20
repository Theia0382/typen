package com.starpiece.docunote.macrobenchmark

/**
 * 측정 대상 앱의 Perfetto FrameTimeline 슬라이스를 고르는 SQL — 사용자 지표들이 대상 프로세스를 같은 조건으로 고른다.
 *
 * [table] 은 `expected_frame_timeline_slice` · `actual_frame_timeline_slice` 처럼 `upid` 를 가진 FrameTimeline 표,
 * [select] 는 그 표를 `s` 로 부르는 선택 목록이다. 대상 프로세스는 이름이 [packageName] 으로 시작하는 프로세스다.
 */
internal fun targetFrameTimelineQuery(table: String, select: String, packageName: String): String =
    """
    SELECT $select FROM $table s
    JOIN process p USING (upid)
    WHERE p.name LIKE '$packageName%'
    """.trimIndent()
