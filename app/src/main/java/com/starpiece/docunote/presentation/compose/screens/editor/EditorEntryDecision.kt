package com.starpiece.docunote.presentation.compose.screens.editor

import com.starpiece.docunote.domain.document.repository.OpenedDocument
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.ViewportAnchor
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.repository.RecoverySnapshotMeta

/**
 * 편집 진입의 로드 결과 — [EditorScreenHost] 가 문서 · 복구 스냅샷 제안 · 뷰포트 앵커 · 페이지 넘김 방향을 같은 IO
 * 경로에서 읽어 만든다.
 */
internal sealed interface LoadResult {
    /** 아직 읽는 중. */
    data object Loading : LoadResult

    /**
     * 문서를 열었다.
     *
     * @property item 편집 대상 Library 항목.
     * @property opened 디스크 본을 연 문서와 그 원본 본문 저장소.
     * @property recovery 제시 가능한 복구 스냅샷(없으면 null).
     * @property anchor 재열기 뷰포트 앵커(없으면 null).
     * @property pageFlowAxis 진입 페이지 넘김 방향.
     */
    data class Success(
        val item: LibraryItem,
        val opened: OpenedDocument,
        val recovery: RecoverySnapshotMeta?,
        val anchor: ViewportAnchor?,
        val pageFlowAxis: PageFlowAxis,
    ) : LoadResult

    /** Library 에 그 항목이 없다. */
    data object NotFound : LoadResult

    /**
     * 문서를 열지 못했다.
     *
     * @property cause 실패 원인.
     * @property item 항목 조회가 성공했으면 그 항목(항목 조회 자체가 실패했으면 null).
     * @property recovery 제시 가능한 복구 스냅샷(없으면 null) — 디스크 본을 못 열어도 복구본으로 들어갈 수 있다.
     * @property anchor 재열기 뷰포트 앵커(없으면 null).
     * @property pageFlowAxis 진입 페이지 넘김 방향.
     */
    data class Error(
        val cause: Throwable,
        val item: LibraryItem?,
        val recovery: RecoverySnapshotMeta?,
        val anchor: ViewportAnchor?,
        val pageFlowAxis: PageFlowAxis,
    ) : LoadResult
}

/** 복구 제안에 대한 사용자 선택. 미선택은 null 이다 — 화면 재생성에 보존된다(enum 은 저장 가능). */
internal enum class RecoveryChoice {
    /** 복구본으로 들어간다. */
    ACCEPTED,

    /** 복구본을 버린다. */
    DECLINED,
}

/** 복구 사이드카 읽기 결과 — [Corrupted] 는 저장소의 손상 처분으로 사이드카 소거가 끝난 상태다. */
internal sealed interface RecoveredSnapshotResult {
    /** 복구본을 열었다. */
    data class Loaded(val opened: OpenedDocument) : RecoveredSnapshotResult

    /** 복구본이 손상돼 열 수 없다. */
    data object Corrupted : RecoveredSnapshotResult
}

/** 편집 진입 호스트가 지금 그릴 화면. */
internal sealed interface EditorEntryScreen {
    /** 로딩 표시. */
    data object Loading : EditorEntryScreen

    /** "항목을 찾을 수 없습니다" 실패 대화상자. */
    data object NotFound : EditorEntryScreen

    /** 복구 제안. [loadFailure] 가 있으면 디스크 로드가 실패한 분기 — 버리기는 화면을 떠난다. */
    data class RecoveryProposal(val loadFailure: Throwable?) : EditorEntryScreen

    /** 복구본을 읽는 중(로딩 표시). */
    data object ReadingRecovery : EditorEntryScreen

    /** 디스크 본 편집. [recoveryCorrupted] 면 손상 안내를 먼저 띄운다. */
    data class DiskEditor(val recoveryCorrupted: Boolean) : EditorEntryScreen

    /** 복구본 편집. [closesDiskOpening] 이면 디스크 본 열기를 정착 때 닫는다(디스크 본도 열린 분기). */
    data class RecoveredEditor(val closesDiskOpening: Boolean) : EditorEntryScreen

    /** 로드 실패 대화상자. [recoveryCorrupted] 면 손상 안내를 먼저 띄운다. */
    data class LoadFailed(val cause: Throwable, val recoveryCorrupted: Boolean) : EditorEntryScreen
}

/**
 * 로드 결과 · 복구 선택 · 복구본 읽기 결과로 편집 진입 화면을 정한다 — 저장 실패 복구 게이트의 분기 판정 단일 소재.
 *
 * - 디스크 본을 열었고 제시할 복구본이 없거나 사용자가 버리면 디스크 본 편집이다
 * - 제시할 복구본이 있으면 선택 전에는 복구 제안이다 — 디스크 로드가 실패한 분기는 항목을 알 때만 제안한다
 * - 복구를 고르면 복구본을 읽는 동안 로딩, 열리면 복구본 편집, 손상이면 디스크 본 편집(디스크 로드 실패 분기는 로드
 *   실패)으로 돌아가며 손상 안내를 띄운다
 * - 그 밖의 디스크 로드 실패는 로드 실패다
 *
 * @param load 로드 결과.
 * @param choice 복구 제안에 대한 선택(미선택 null).
 * @param recovered 복구본 읽기 결과(복구를 고르지 않았거나 읽는 중이면 null).
 * @return 그릴 화면.
 */
internal fun resolveEditorEntryScreen(
    load: LoadResult,
    choice: RecoveryChoice?,
    recovered: RecoveredSnapshotResult?,
): EditorEntryScreen = when (load) {
    LoadResult.Loading -> EditorEntryScreen.Loading
    LoadResult.NotFound -> EditorEntryScreen.NotFound
    is LoadResult.Success -> when {
        load.recovery != null && choice == null -> EditorEntryScreen.RecoveryProposal(loadFailure = null)
        load.recovery != null && choice == RecoveryChoice.ACCEPTED -> when (recovered) {
            null -> EditorEntryScreen.ReadingRecovery
            RecoveredSnapshotResult.Corrupted -> EditorEntryScreen.DiskEditor(recoveryCorrupted = true)
            is RecoveredSnapshotResult.Loaded -> EditorEntryScreen.RecoveredEditor(closesDiskOpening = true)
        }
        else -> EditorEntryScreen.DiskEditor(recoveryCorrupted = false)
    }
    is LoadResult.Error -> when {
        load.item != null && load.recovery != null && choice == null ->
            EditorEntryScreen.RecoveryProposal(loadFailure = load.cause)
        load.item != null && load.recovery != null && choice == RecoveryChoice.ACCEPTED -> when (recovered) {
            null -> EditorEntryScreen.ReadingRecovery
            RecoveredSnapshotResult.Corrupted -> EditorEntryScreen.LoadFailed(load.cause, recoveryCorrupted = true)
            is RecoveredSnapshotResult.Loaded -> EditorEntryScreen.RecoveredEditor(closesDiskOpening = false)
        }
        else -> EditorEntryScreen.LoadFailed(load.cause, recoveryCorrupted = false)
    }
}
