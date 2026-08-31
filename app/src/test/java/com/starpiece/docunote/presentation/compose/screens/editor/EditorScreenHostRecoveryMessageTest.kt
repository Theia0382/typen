package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.application.autosave.SavingState
import com.starpiece.docunote.domain.library.repository.RecoverySnapshotMeta
import com.starpiece.docunote.domain.library.repository.SaveFailureRecord
import org.junit.Test

/**
 * [resolveRecoveryFailureInfo] / [composeRecoveryProposalMessage] / [composeSaveFailureMessage]
 * 단위 테스트 — T-AC2-7 (DOCUNOTE-249 Stage 7, §2.8/§1.3).
 *
 * Compose 계층 없이도 복구 표출 문면 조합의 값 정합(마커 정본·메타 폴백, 열기 실패 사유
 * 병기, `snapshotPreserved` 3치 접미사)이 성립함을 확인하는 순수 함수 가드다
 * ([EditorScreenHostLoadFailureMessageTest] 선례와 동형).
 */
class EditorScreenHostRecoveryMessageTest {

    // ── resolveRecoveryFailureInfo — 마커 정본 / 메타 폴백 (§1.3) ──

    @Test
    fun resolveRecoveryFailureInfo_markerPresent_prefersMarkerOverMeta() {
        val marker = SaveFailureRecord(failedAt = 1_000L, reason = "marker reason")
        val meta = RecoverySnapshotMeta(failedAt = 2_000L, reason = "meta reason")

        val info = resolveRecoveryFailureInfo(marker, meta)

        assertThat(info.failedAt).isEqualTo(1_000L)
        assertThat(info.reason).isEqualTo("marker reason")
    }

    @Test
    fun resolveRecoveryFailureInfo_markerAbsent_fallsBackToMeta() {
        val meta = RecoverySnapshotMeta(failedAt = 2_000L, reason = "meta reason")

        val info = resolveRecoveryFailureInfo(marker = null, meta = meta)

        assertThat(info.failedAt).isEqualTo(2_000L)
        assertThat(info.reason).isEqualTo("meta reason")
    }

    // ── composeRecoveryProposalMessage — failedAt·reason + (Error 분기) 열기 실패 사유 병기 ──

    @Test
    fun composeRecoveryProposalMessage_successBranch_omitsLoadFailureReason() {
        val message = composeRecoveryProposalMessage(
            failedAt = 0L,
            reason = "disk full",
            loadFailureReason = null,
        )

        assertThat(message).contains("disk full")
        assertThat(message).doesNotContain("문서 검증 실패")
        assertThat(message).doesNotContain("문서 열기 실패")
    }

    @Test
    fun composeRecoveryProposalMessage_errorBranch_prependsLoadFailureReason() {
        val message = composeRecoveryProposalMessage(
            failedAt = 0L,
            reason = "disk full",
            loadFailureReason = "문서 검증 실패 (I-PP3)",
        )

        assertThat(message).contains("문서 검증 실패 (I-PP3)")
        assertThat(message).contains("disk full")
        // 열기 실패 사유가 실패 시각·사유보다 먼저 온다 — 재진입 시 가장 급한 정보(왜 못 열렸는지)를 먼저 전달.
        assertThat(message.indexOf("문서 검증 실패")).isLessThan(message.indexOf("disk full"))
    }

    /**
     * `failedAt` 축 — 함수가 시각을 실제로 문면에 반영하는지를 locale 비의존 차등 단언으로
     * 고정한다. 리터럴 시각 문자열은 locale 에 따라 달라지므로, 서로 다른 두 `failedAt` 이
     * 서로 다른 문면을 만든다는 사실 + 연도 4자리 형태가 포함된다는 구조만 검사한다 — 이
     * 함수가 `failedAt` 을 통째로 무시하고 `formatFailureTimestamp` 호출을 잃어도 이전에는
     * 두 테스트 모두 `failedAt = 0L` 만 넘겨 무가드였다(§1.3 시각 SSoT 축).
     */
    @Test
    fun composeRecoveryProposalMessage_differentFailedAt_producesDifferentMessage_withYear() {
        val messageAtEpoch = composeRecoveryProposalMessage(
            failedAt = 0L,
            reason = "disk full",
            loadFailureReason = null,
        )
        val messageOneDayLater = composeRecoveryProposalMessage(
            failedAt = 86_400_000L,
            reason = "disk full",
            loadFailureReason = null,
        )

        assertThat(messageAtEpoch).isNotEqualTo(messageOneDayLater)
        assertThat(messageAtEpoch).containsMatch("""\d{4}""")
        assertThat(messageOneDayLater).containsMatch("""\d{4}""")
    }

    // ── composeSaveFailureMessage — snapshotPreserved 3치 접미사 ──

    @Test
    fun composeSaveFailureMessage_preservedTrue_appendsPreservedSuffix() {
        val state = SavingState.Error(message = "네트워크 오류", snapshotPreserved = true, settled = true, failedVersion = 1L)

        val text = composeSaveFailureMessage(state)

        assertThat(text).contains("네트워크 오류")
        assertThat(text).contains("보존되었습니다")
        assertThat(text).doesNotContain("보존도 실패")
    }

    @Test
    fun composeSaveFailureMessage_preservedFalse_appendsPreservationFailedSuffix() {
        val state = SavingState.Error(message = "디스크 풀", snapshotPreserved = false, settled = true, failedVersion = 1L)

        val text = composeSaveFailureMessage(state)

        assertThat(text).contains("디스크 풀")
        assertThat(text).contains("보존도 실패")
    }

    @Test
    fun composeSaveFailureMessage_preservedNull_noSuffix() {
        val state = SavingState.Error(message = "문서가 삭제되어 저장할 수 없습니다", snapshotPreserved = null, settled = true, failedVersion = 1L)

        val text = composeSaveFailureMessage(state)

        assertThat(text).isEqualTo("저장 실패: 문서가 삭제되어 저장할 수 없습니다.")
    }
}
