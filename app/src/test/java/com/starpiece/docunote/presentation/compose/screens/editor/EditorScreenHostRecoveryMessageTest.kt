package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.application.autosave.SavingState
import com.starpiece.docunote.domain.library.model.SaveFailureKind
import com.starpiece.docunote.domain.library.model.SaveFailureReason
import com.starpiece.docunote.domain.library.repository.RecoverySnapshotMeta
import com.starpiece.docunote.domain.library.repository.SaveFailureRecord
import org.junit.Test

/**
 * 복구 제안 modal · 저장 실패 문면 조립 함수의 단위 계약.
 *
 * 문면 정책(ADR-0189): Snackbar([composeSaveFailureMessage])는 분류 문면만, 상세 표면(AppBar 상세
 * [composeSaveFailureDetail] · 복구 제안 [composeRecoveryProposalMessage])은 분류 문면 + 진단 코드. 원인은
 * [SaveFailureReason] 으로 오고, 예외 메시지는 문면에 들어오지 않는다.
 */
class EditorScreenHostRecoveryMessageTest {

    private val writeFailed = SaveFailureReason(SaveFailureKind.WRITE_FAILED, "IOException ← ErrnoException")
    private val noSpace = SaveFailureReason(SaveFailureKind.INSUFFICIENT_STORAGE, "InsufficientStorageException")

    // ── resolveRecoveryFailureInfo — 마커 정본 / 메타 폴백 ──

    @Test
    fun resolveRecoveryFailureInfo_markerPresent_prefersMarkerOverMeta() {
        val marker = SaveFailureRecord(failedAt = 1_000L, reason = writeFailed)
        val meta = RecoverySnapshotMeta(failedAt = 2_000L, reason = noSpace)

        val info = resolveRecoveryFailureInfo(marker, meta)

        assertThat(info.failedAt).isEqualTo(1_000L)
        assertThat(info.reason).isEqualTo(writeFailed)
    }

    @Test
    fun resolveRecoveryFailureInfo_markerAbsent_fallsBackToMeta() {
        val meta = RecoverySnapshotMeta(failedAt = 2_000L, reason = noSpace)

        val info = resolveRecoveryFailureInfo(marker = null, meta = meta)

        assertThat(info.failedAt).isEqualTo(2_000L)
        assertThat(info.reason).isEqualTo(noSpace)
    }

    // ── composeRecoveryProposalMessage — 사유 줄(분류 문면 + 진단) + (Error 분기) 열기 실패 사유 병기 ──

    @Test
    fun composeRecoveryProposalMessage_successBranch_showsClassifiedReasonWithDiagnostic() {
        val message = composeRecoveryProposalMessage(failedAt = 0L, reason = writeFailed, loadFailureReason = null)

        assertThat(message.lines()).contains("사유: 파일을 쓰지 못했습니다 (진단: IOException ← ErrnoException)")
        assertThat(message).doesNotContain("문서 열기 실패")
    }

    @Test
    fun composeRecoveryProposalMessage_errorBranch_prependsLoadFailureReason() {
        val loadFailure = "문서 열기 실패: 문서 구조 검증에 실패했습니다 (진단: DeserializationException ← I-PP3)"

        val message = composeRecoveryProposalMessage(failedAt = 0L, reason = noSpace, loadFailureReason = loadFailure)

        assertThat(message).startsWith("$loadFailure\n\n")
        assertThat(message.lines()).contains("사유: 저장 공간이 부족합니다 (진단: InsufficientStorageException)")
    }

    /** 분류 도입 전 레코드(UNKNOWN · 진단 없음) — 사유는 고정 문면, 진단 괄호 없음. */
    @Test
    fun composeRecoveryProposalMessage_unknownReasonWithoutDiagnostic_showsUnknownText() {
        val message = composeRecoveryProposalMessage(
            failedAt = 0L,
            reason = SaveFailureReason(SaveFailureKind.UNKNOWN, null),
            loadFailureReason = null,
        )

        assertThat(message.lines()).contains("사유: 원인을 알 수 없습니다")
    }

    /**
     * `failedAt` 축 — 함수가 시각을 실제로 문면에 반영하는지를 locale 비의존 차등 단언으로 고정한다. 리터럴
     * 시각 문자열은 locale 에 따라 달라지므로, 서로 다른 두 `failedAt` 이 서로 다른 문면을 만든다는 사실 +
     * 연도 4자리 형태가 포함된다는 구조만 검사한다.
     */
    @Test
    fun composeRecoveryProposalMessage_differentFailedAt_producesDifferentMessage_withYear() {
        val messageAtEpoch = composeRecoveryProposalMessage(failedAt = 0L, reason = writeFailed, loadFailureReason = null)
        val messageOneDayLater =
            composeRecoveryProposalMessage(failedAt = 86_400_000L, reason = writeFailed, loadFailureReason = null)

        assertThat(messageAtEpoch).isNotEqualTo(messageOneDayLater)
        assertThat(messageAtEpoch).containsMatch("""\d{4}""")
        assertThat(messageOneDayLater).containsMatch("""\d{4}""")
    }

    // ── composeSaveFailureMessage (Snackbar) — 분류 문면 + snapshotPreserved 3치 접미사, 진단 없음 ──

    @Test
    fun composeSaveFailureMessage_preservedTrue_appendsPreservedSuffixWithoutDiagnostic() {
        val state = SavingState.Error(reason = writeFailed, snapshotPreserved = true, settled = true, failedVersion = 1L)

        assertThat(composeSaveFailureMessage(state))
            .isEqualTo("저장 실패: 파일을 쓰지 못했습니다. 편집 내용은 복구용으로 보존되었습니다.")
    }

    @Test
    fun composeSaveFailureMessage_preservedFalse_appendsPreservationFailedSuffix() {
        val state = SavingState.Error(reason = noSpace, snapshotPreserved = false, settled = true, failedVersion = 1L)

        assertThat(composeSaveFailureMessage(state))
            .isEqualTo("저장 실패: 저장 공간이 부족합니다. 복구 스냅샷 보존도 실패했습니다.")
    }

    @Test
    fun composeSaveFailureMessage_preservedNull_noSuffix() {
        val state = SavingState.Error(
            reason = SaveFailureReason(SaveFailureKind.TARGET_ABSENT, null),
            snapshotPreserved = null,
            settled = true,
            failedVersion = 1L,
        )

        assertThat(composeSaveFailureMessage(state)).isEqualTo("저장 실패: 문서가 삭제되어 저장할 수 없습니다.")
    }

    // ── composeSaveFailureDetail (AppBar 상세) — 분류 문면 + 진단 코드 + 접미사 ──

    @Test
    fun composeSaveFailureDetail_withDiagnostic_appendsDiagnosticBeforeSuffix() {
        val state = SavingState.Error(reason = writeFailed, snapshotPreserved = true, settled = true, failedVersion = 1L)

        assertThat(composeSaveFailureDetail(state)).isEqualTo(
            "저장 실패: 파일을 쓰지 못했습니다 (진단: IOException ← ErrnoException). 편집 내용은 복구용으로 보존되었습니다.",
        )
    }

    @Test
    fun composeSaveFailureDetail_withoutDiagnostic_equalsSnackbarText() {
        val state = SavingState.Error(
            reason = SaveFailureReason(SaveFailureKind.TARGET_ABSENT, null),
            snapshotPreserved = null,
            settled = true,
            failedVersion = 1L,
        )

        assertThat(composeSaveFailureDetail(state)).isEqualTo("저장 실패: 문서가 삭제되어 저장할 수 없습니다.")
    }
}
