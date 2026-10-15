package com.starpiece.docunote.presentation.compose.screens

/**
 * 테스트용 뷰포트 기록 수집기 — 편집 캔버스에 [LocalViewportWriteObserver] 로 주입해 writer 기록을 모은다. 기록은 메인 스레드(효과 ·
 * 입력 처리)에서 쌓이고, 테스트는 `waitForIdle` 뒤 같은 스레드에서 읽는다.
 */
internal class ViewportWriteRecorder : ViewportWriteObserver {
    /** 받은 순서대로의 기록. */
    val records = mutableListOf<ViewportWriteRecord>()

    override fun onRecord(record: ViewportWriteRecord) {
        records += record
    }

    /** 모은 기록을 비운다 — 관측 구간의 시작. */
    fun clear() = records.clear()

    /** [writer] 가 변환을 쓴 기록. */
    fun wrote(writer: ViewportWriter): List<ViewportWriteOutcome.Wrote> =
        records.filter { it.writer == writer }.mapNotNull { it.outcome as? ViewportWriteOutcome.Wrote }

    /** [writer] 가 변환을 쓰지 않은 기록. */
    fun skipped(writer: ViewportWriter): List<ViewportWriteOutcome.Skipped> =
        records.filter { it.writer == writer }.mapNotNull { it.outcome as? ViewportWriteOutcome.Skipped }
}
