package com.starpiece.docunote.presentation.compose.screens.editor

import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.application.autosave.SavingState
import com.starpiece.docunote.application.library.PageFlowAxisController
import com.starpiece.docunote.application.library.ViewportAnchorController
import com.starpiece.docunote.application.preferences.DefaultPageFlowAxisController
import com.starpiece.docunote.application.preferences.RecentColorController
import com.starpiece.docunote.application.residency.EditorBodyPreload
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.di.EDITOR_SCOPE_QUALIFIER
import com.starpiece.docunote.di.EditorDependencies
import com.starpiece.docunote.domain.common.logging.identityHex
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.document.repository.OpenedDocument
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.exception.failureDiagnosticCode
import com.starpiece.docunote.domain.export.PdfExporter
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.ViewportAnchor
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.model.SaveFailureReason
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.domain.library.repository.RecoverySnapshotMeta
import com.starpiece.docunote.domain.library.repository.RecoverySnapshotStore
import com.starpiece.docunote.domain.library.repository.SaveFailureRecord
import com.starpiece.docunote.domain.library.repository.SaveFailureStore
import com.starpiece.docunote.presentation.compose.editor.EditorScreen
import com.starpiece.docunote.presentation.compose.util.withMainResume
import com.starpiece.docunote.presentation.export.PdfFormat
import com.starpiece.docunote.presentation.util.exportResultNotice
import com.starpiece.docunote.presentation.util.loadFailureReasonText
import com.starpiece.docunote.presentation.util.openExportOutputStream
import com.starpiece.docunote.presentation.util.queryDisplayName
import com.starpiece.docunote.presentation.util.sanitizeForFileName
import com.starpiece.docunote.presentation.util.saveFailureReasonText
import com.starpiece.docunote.presentation.util.showExportResultToast
import com.starpiece.docunote.presentation.util.withDiagnostic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.androidx.compose.koinViewModel
import org.koin.core.context.GlobalContext
import org.koin.core.parameter.parametersOf
import org.koin.core.qualifier.named
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.IdentityHashMap
import java.util.Locale

private const val TAG = "EditorScreenHost"

/**
 * Editor destination 어댑터.
 *
 * # EditorViewModel 단일 진입점
 *
 * 본 호스트는 단일
 * [EditorViewModel] 만 koinViewModel 으로 주입하고 EditorScreen 으로 cascading 합니다.
 *
 * - 호스트는 문서 흐름을 구독하지 않는다 — 재그리기는 [EditorScreen] 이 구독하는 문서 · 커서 ·
 *   선택 상태가 일으킨다(별도 RenderingViewModel 없음).
 * - [AutoSaveEffect] 는 [EditorViewModel.autoSave] 로 Compose 생명주기 flush 를 위임하는
 *   얇은 어댑터다 — 트리거 구독/저장은 controller 소관.
 * - [EditorViewModel.autoSave] 의 `savingState` 를 collect 해 [EditorAppBar] 로 하향하고,
 *   `→ Error` 전이를 host 전용 [SaveFailureSnackbarHost] 로 상주 표출한다(EditorScreen 내부의
 *   dispatch 결과 Snackbar 와 분리된 채널). 그 host content 가 hoist 된 저장 위임을 "지금
 *   저장" action 에 직접 결선한다 — action 을 눌러도 Snackbar 는 소거·재생성되지 않는다.
 * - Editor 재진입 시 [SaveFailureStore] 를 조회해 지난 세션의 저장 실패 사실을 같은 채널로
 *   표출한다 (세션 밖 관측) — 단, 이번 진입에서 복구 스냅샷을 실제로 채택했으면 억제한다.
 * - 항목별 마지막 뷰포트 앵커([ViewportAnchorController])를 문서 로드와 같은 IO 경로에서 읽어
 *   [LoadResult.Success]/[LoadResult.Error] 양쪽에 싣고, [EditorContent] 를 거쳐 [EditorScreen]
 *   의 초기 배치 목표점으로 하향한다(재열기 위치 복원). 기록은 콘텐츠 캔버스의 이탈 캡처
 *   통지를 항목 id 로 그대로 보유자에 위임한다 — 값·콜백 어느 쪽도 이 호스트가 산출하지
 *   않으며, 문서 편집 명령이 아니라 Undo·자동 저장 dirty 와 무관하다.
 * - 페이지 넘김 방향(유효 축)을 같은 IO 경로에서 정한다 — 문서별 값([PageFlowAxisController])이 있으면
 *   그것, 없으면 앱 기본값([DefaultPageFlowAxisController] — 첫 값을 기다려 읽음)이다
 *   ([resolveEntryPageFlowAxis]). 결과에 실어 캔버스 합성 전에 확정하므로 첫 프레임부터 그 축으로 초기
 *   배치한다. 편집 콘텐츠가 그 축을 상태로 들고 앱 바 메뉴(방향 전환 · 기본값으로)와 캔버스에 내린다 — 메뉴의
 *   방향 전환은 상태를 바꾸고 문서별 값으로, "기본값으로" 는 앱 기본값으로 보유자에 저장한다. 어느 쪽도 문서
 *   편집 명령이 아니다(dispatch · Undo · 자동 저장 dirty 무관).
 *
 * # 저장 실패 복구 게이트
 *
 * 로드 시점에 [RecoverySnapshotStore.findProposable] 로 제시 가능한 복구 스냅샷을 함께
 * 조회한다. 제시 가능하면 [EditorContent] composition 이전에 [RecoveryProposalDialog] 를
 * 강제 표출해 사용자가 복구/폐기를 명시 선택하게 한다 — 선택 전에는 자동 저장이 기동하지
 * 않는다. 다만 Library 이름 변경이 본 파일 수정 시각을 바꾸면 다음 진입의 제시 판정이 미선택
 * 사이드카를 지운다. 복구를 선택하면
 * [RecoverySnapshotStore.readDocument] 로 읽은 문서를 [EditorViewModel.installRecoveredDocument]
 * 로 주입한다(clean 마킹 없이 dirty 로 남아 표준 자동 저장이 본 파일에 영속화한다).
 *
 * @param itemId LibraryItem.id (UUID, 항상 유효)
 * @param onNavigateUp NavController.popBackStack 콜백
 * @param modifier Compose Modifier
 */
@Composable
fun EditorScreenHost(
    itemId: String,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (BuildConfig.DEBUG) {
        Log.d(TAG, "EditorScreenHost composed - itemId=$itemId")
    }

    val koin = remember { GlobalContext.get() }
    val libraryRepository: LibraryRepository = remember { koin.get() }
    val documentRepository: DocumentRepository = remember { koin.get() }
    val recoverySnapshotStore: RecoverySnapshotStore = remember { koin.get() }
    val saveFailureStore: SaveFailureStore = remember { koin.get() }
    val viewportAnchorController: ViewportAnchorController = remember { koin.get() }
    val pageFlowAxisController: PageFlowAxisController = remember { koin.get() }
    val defaultPageFlowAxisController: DefaultPageFlowAxisController = remember { koin.get() }
    val applicationScope: CoroutineScope = remember {
        koin.get(named("applicationScope"))
    }

    // 복구 제안에 대한 사용자 선택 — "accepted" / "declined" / null(미선택). itemId 를 Bundle
    // key 로 사용해 재진입 시에도 선택을 복원한다(Activity 재생성 엣지, editor Spec §21.4). 선택 전에는
    // EditorContent 가 composition 되지 않으므로 자동 저장이 기동하지 않는다. 다만 Library
    // 이름 변경이 본 파일 수정 시각을 바꾸면 다음 진입의 제시 판정이 미선택 사이드카를 지운다.
    var recoveryChoice by rememberSaveable(key = itemId) { mutableStateOf<String?>(null) }

    // 0. 연 문서(본문 저장소 보유)의 소유 — 편집 화면에 넘긴 열기는 설치되면 ViewModel 이 가져가고(편집 세션 수명), 설치되지
    //    않으면 편집 화면이 닫는다. 그 어느 쪽에도 닿지 않은 열기(복구를 고른 뒤의 디스크 본 · 복구 제안 중 이탈 · 설치 전에
    //    버려진 결과)는 이 호스트가 닫는다 — 열린 컨테이너 핸들을 남기지 않는다. 같은 열기를 두 번 닫지 않게 처분을 기록한다.
    val settledOpenings = remember(itemId) { Collections.newSetFromMap(IdentityHashMap<OpenedDocument, Boolean>()) }
    val settle: (OpenedDocument) -> Unit = remember(settledOpenings) { { opened -> settledOpenings += opened } }
    val closeUnsettled: (OpenedDocument) -> Unit = remember(settledOpenings) {
        { opened -> if (settledOpenings.add(opened)) opened.close() }
    }

    // 1. itemId → LoadResult — domain 포트(DocumentRepository)만을 경유하는 단일 로드 경로.
    //    Presentation 계층이 FileManager/DocumentSerializer 를 직접 조립하지 않음으로써
    //    레이어 방향(Presentation → Domain)을 지키고, LocalDocumentRepository.openDocument
    //    와 로드 로직이 두 곳에 중복되지 않게 한다. LibraryItem 조회 실패와 문서 로드 실패를
    //    분리해, 후자만 제시 가능한 복구 스냅샷([RecoverySnapshotStore.findProposable])을
    //    함께 싣는다 — 판정(본 파일 존재·세대 대조)은 저장소 내부에 봉인되어 있다.
    val loadState = produceState<LoadResult>(
        initialValue = LoadResult.Loading,
        key1 = itemId,
    ) {
        // 연 문서 — 열린 뒤 Main 복귀 전에 취소되면 withContext 가 돌려줄 값을 버린다(즉시 취소 보장). 그때 여기서 닫는다.
        var pending: OpenedDocument? = null
        // 결과 반영은 메인 스레드 — IO 완료 뒤 재개를 메인으로 되돌린다(ui-assembly Spec UI-INV7).
        try { value = withMainResume {
            withContext(Dispatchers.IO) {
                // 취소(화면 이탈로 producer 가 끝남)는 로드 실패가 아니다 — 실패 로그 없이 그대로 전파한다.
                val item = try {
                    libraryRepository.get(itemId)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    Log.e(TAG, "Failed to load document: itemId=$itemId", e)
                    // 항목이 없어 편집 콘텐츠를 합성하지 않는 갈래 — 축은 쓰이지 않는다.
                    return@withContext LoadResult.Error(e, item = null, recovery = null, anchor = null, pageFlowAxis = PageFlowAxis.VERTICAL)
                }
                if (item == null) {
                    // 항목 ID 는 로그에만 남긴다 — 다이얼로그 문면에는 싣지 않는다(내부 식별자).
                    Log.w(TAG, "Library item not found: itemId=$itemId")
                    return@withContext LoadResult.NotFound
                }
                // 항목별 마지막 뷰포트 앵커 — 문서 로드와 같은 IO 경로에서 읽어 캔버스 합성 전에
                //   확정한다(재열기 위치 복원). Success/Error 두 결과 모두 싣는다 — 로드 실패 + 복구
                //   경로에서도 복원을 예외 없이 같은 규칙으로 적용하기 위해서다.
                val anchor = viewportAnchorController.read(itemId)
                // 페이지 넘김 방향 — 앵커와 같은 이유로 같은 IO 경로에서 캔버스 합성 전에 확정한다.
                val pageFlowAxis = resolveEntryPageFlowAxis(itemId, pageFlowAxisController, defaultPageFlowAxisController)
                try {
                    // 설치 전에 전 원본을 올린다(편집 화면의 상주 규칙) — 원본을 읽을 수 없으면 연 문서를 닫고 열기 실패다.
                    val opened = EditorBodyPreload.preloaded(documentRepository.openDocument(item.sourceUri))
                    pending = opened
                    LoadResult.Success(item, opened, recoverySnapshotStore.findProposable(itemId), anchor, pageFlowAxis)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    Log.e(TAG, "Failed to load document: itemId=$itemId", e)
                    LoadResult.Error(e, item, recoverySnapshotStore.findProposable(itemId), anchor, pageFlowAxis)
                }
            }
        } } catch (e: CancellationException) {
            pending?.close()
            throw e
        }
    }

    // 2. 재진입 실패 사실의 표출 정본 — SaveFailureStore.get 이 정본, 복구 제안 modal 은
    //    이 값을 우선 사용하고 부재 시에만 사이드카 meta 로 폴백한다(editor Spec §21.6 ①).
    //    복구 제안이 있는 진입에서만 조회한다 — 재진입 Snackbar(9-3)는 이 값을 쓰지 않고 별도로 직접
    //    saveFailureStore.get 을 호출하므로, 절대다수인 표준 진입 경로에서 이 조회를 생략해도
    //    표출이 빠지지 않는다.
    val failureMarkerState = produceState<SaveFailureRecord?>(initialValue = null, key1 = itemId, key2 = loadState.value) {
        val recoveryPresent = when (val state = loadState.value) {
            is LoadResult.Success -> state.recovery != null
            is LoadResult.Error -> state.recovery != null
            else -> false
        }
        value = if (recoveryPresent) {
            withMainResume { withContext(Dispatchers.IO) { saveFailureStore.get(itemId) } }
        } else {
            null
        }
    }

    // 3. "복구" 선택 후 사이드카 본문 읽기 — 복구 선택 시에만 동작한다. 손상 payload
    //    (readDocument == null)는 저장소가 이미 cull 을 끝낸 상태이며, 여기서는 표출만 한다. 읽은 뒤 원본을 올리지 못하면
    //    여기서 사이드카를 소거하고 같은 손상으로 표출한다 — Corrupted 는 어느 갈래든 소거가 끝난 상태다.
    val recoveredSnapshotState = produceState<RecoveredSnapshotResult?>(
        initialValue = null,
        key1 = itemId,
        key2 = recoveryChoice,
    ) {
        // 읽은 복구 문서 — 열린 뒤 Main 복귀 전에 취소되면 값이 버려진다. 그때 여기서 닫는다.
        var pending: OpenedDocument? = null
        value = if (recoveryChoice == "accepted") {
            try { withMainResume {
                withContext(Dispatchers.IO) {
                    val opened = recoverySnapshotStore.readDocument(itemId)
                    if (opened != null) {
                        // 열기와 같은 상주 규칙 — 설치 전에 전 원본을 올린다. 저장소가 본문 항목까지 검증했으므로 여기서의 실패는
                        // 검증과 올리기 사이의 읽기 실패뿐이다 — 연 문서는 닫히고, 저장소의 손상 처분과 같게 사이드카를 소거한 뒤
                        // "복구할 수 없음" 으로 표출한다(남기면 다음 진입에서 다시 제안된다).
                        try {
                            RecoveredSnapshotResult.Loaded(EditorBodyPreload.preloaded(opened).also { pending = it })
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Throwable) {
                            Log.e(TAG, "Failed to load recovered snapshot bodies, culling: itemId=$itemId", e)
                            recoverySnapshotStore.clear(itemId)
                            RecoveredSnapshotResult.Corrupted
                        }
                    } else {
                        RecoveredSnapshotResult.Corrupted
                    }
                }
            } } catch (e: CancellationException) {
                pending?.close()
                throw e
            }
        } else {
            null
        }
    }

    // 3-b. 설치되지 않은 채 버려지는 열기의 닫기 — 결과가 바뀌거나 화면이 사라질 때 편집 화면이 처분하지 않은 열기를 닫는다
    //      (복구 제안 중 이탈 · 복구 진입에서 읽기 결과를 쓰지 않음 등). 설치된 열기는 ViewModel 이 닫는다.
    val loadedForDisposal = loadState.value
    DisposableEffect(loadedForDisposal) {
        onDispose { if (loadedForDisposal is LoadResult.Success) closeUnsettled(loadedForDisposal.opened) }
    }
    val recoveredForDisposal = recoveredSnapshotState.value
    DisposableEffect(recoveredForDisposal) {
        onDispose { if (recoveredForDisposal is RecoveredSnapshotResult.Loaded) closeUnsettled(recoveredForDisposal.opened) }
    }

    when (val state = loadState.value) {
        LoadResult.Loading -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        LoadResult.NotFound -> {
            LoadFailedDialog(
                reason = "항목을 찾을 수 없습니다",
                onDismiss = onNavigateUp,
            )
        }
        is LoadResult.Success -> {
            when {
                state.recovery != null && recoveryChoice == null -> {
                    val info = resolveRecoveryFailureInfo(failureMarkerState.value, state.recovery)
                    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                        RecoveryProposalDialog(
                            message = composeRecoveryProposalMessage(
                                failedAt = info.failedAt,
                                reason = info.reason,
                                loadFailureReason = null,
                            ),
                            onRecover = { recoveryChoice = "accepted" },
                            onDiscard = {
                                applicationScope.launch { runCatching { recoverySnapshotStore.clear(itemId) } }
                                recoveryChoice = "declined"
                            },
                        )
                    }
                }
                state.recovery != null && recoveryChoice == "accepted" -> {
                    RecoveredSnapshotContent(
                        itemId = itemId,
                        recovered = recoveredSnapshotState.value,
                        modifier = modifier,
                        corruptedFallback = {
                            EditorContent(
                                item = state.item,
                                opened = state.opened,
                                recoveredEntry = false,
                                onSettled = settle,
                                libraryRepository = libraryRepository,
                                saveFailureStore = saveFailureStore,
                                applicationScope = applicationScope,
                                viewportAnchorController = viewportAnchorController,
                                pageFlowAxisController = pageFlowAxisController,
                                defaultPageFlowAxisController = defaultPageFlowAxisController,
                                restoreAnchor = state.anchor,
                                initialPageFlowAxis = state.pageFlowAxis,
                                onNavigateUp = onNavigateUp,
                                modifier = modifier,
                            )
                        },
                    ) { recoveredDocument ->
                        EditorContent(
                            item = state.item,
                            opened = recoveredDocument,
                            recoveredEntry = true,
                            // 복구 문서가 처분되면(설치 · 재생성 no-op 닫기) 쓰이지 않는 디스크 본 열기를 바로 닫는다.
                            onSettled = { settledOpening -> settle(settledOpening); closeUnsettled(state.opened) },
                            libraryRepository = libraryRepository,
                            saveFailureStore = saveFailureStore,
                            applicationScope = applicationScope,
                            viewportAnchorController = viewportAnchorController,
                            pageFlowAxisController = pageFlowAxisController,
                            defaultPageFlowAxisController = defaultPageFlowAxisController,
                            restoreAnchor = state.anchor,
                            initialPageFlowAxis = state.pageFlowAxis,
                            onNavigateUp = onNavigateUp,
                            modifier = modifier,
                        )
                    }
                }
                else -> {
                    EditorContent(
                        item = state.item,
                        opened = state.opened,
                        recoveredEntry = false,
                        onSettled = settle,
                        libraryRepository = libraryRepository,
                        saveFailureStore = saveFailureStore,
                        applicationScope = applicationScope,
                        viewportAnchorController = viewportAnchorController,
                        pageFlowAxisController = pageFlowAxisController,
                        defaultPageFlowAxisController = defaultPageFlowAxisController,
                        restoreAnchor = state.anchor,
                        initialPageFlowAxis = state.pageFlowAxis,
                        onNavigateUp = onNavigateUp,
                        modifier = modifier,
                    )
                }
            }
        }
        is LoadResult.Error -> {
            when {
                state.item != null && state.recovery != null && recoveryChoice == null -> {
                    val info = resolveRecoveryFailureInfo(failureMarkerState.value, state.recovery)
                    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                        RecoveryProposalDialog(
                            message = composeRecoveryProposalMessage(
                                failedAt = info.failedAt,
                                reason = info.reason,
                                loadFailureReason = formatLoadFailureReason(state.cause),
                            ),
                            onRecover = { recoveryChoice = "accepted" },
                            onDiscard = {
                                applicationScope.launch { runCatching { recoverySnapshotStore.clear(itemId) } }
                                recoveryChoice = "declined"
                                onNavigateUp()
                            },
                        )
                    }
                }
                state.item != null && state.recovery != null && recoveryChoice == "accepted" -> {
                    val item = state.item
                    RecoveredSnapshotContent(
                        itemId = itemId,
                        recovered = recoveredSnapshotState.value,
                        modifier = modifier,
                        corruptedFallback = {
                            LoadFailedDialog(
                                reason = formatLoadFailureReason(state.cause),
                                onDismiss = onNavigateUp,
                            )
                        },
                    ) { recoveredDocument ->
                        EditorContent(
                            item = item,
                            opened = recoveredDocument,
                            recoveredEntry = true,
                            onSettled = settle,
                            libraryRepository = libraryRepository,
                            saveFailureStore = saveFailureStore,
                            applicationScope = applicationScope,
                            viewportAnchorController = viewportAnchorController,
                            pageFlowAxisController = pageFlowAxisController,
                            defaultPageFlowAxisController = defaultPageFlowAxisController,
                            restoreAnchor = state.anchor,
                            initialPageFlowAxis = state.pageFlowAxis,
                            onNavigateUp = onNavigateUp,
                            modifier = modifier,
                        )
                    }
                }
                else -> {
                    LoadFailedDialog(
                        reason = formatLoadFailureReason(state.cause),
                        onDismiss = onNavigateUp,
                    )
                }
            }
        }
    }
}

/**
 * 복구 스냅샷 읽기 결과 gate — 로딩 중(null) / 손상([Corrupted]) / 정상([Loaded]) 3분기를
 * 공통 렌더한다. 손상 시에는 사이드카 소거가 이미 끝난 상태이므로 host 는 Toast 표출만
 * 담당하고 [corruptedFallback] (디스크 본 진입 또는 [LoadFailedDialog] — 호출자가 결정)으로
 * 폴백한다.
 *
 * @param itemId Toast [LaunchedEffect] 의 key 겸 [RecoverySnapshotStore] 조회 키
 * @param recovered [RecoveredSnapshotResult] — `null` 이면 아직 읽는 중
 * @param modifier 로딩 중 배경(Box) 에 적용하는 Compose Modifier
 * @param corruptedFallback 손상 시 표시할 대체 콘텐츠
 * @param content 정상 읽기 시 복구된 열린 문서([OpenedDocument] — 문서 값과 그 원본 본문 저장소)로 호출된다
 *   (`recoveredEntry = true` 진입)
 */
@Composable
private fun RecoveredSnapshotContent(
    itemId: String,
    recovered: RecoveredSnapshotResult?,
    modifier: Modifier,
    corruptedFallback: @Composable () -> Unit,
    content: @Composable (opened: OpenedDocument) -> Unit,
) {
    when (recovered) {
        null -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        RecoveredSnapshotResult.Corrupted -> {
            val context = LocalContext.current
            LaunchedEffect(itemId) {
                Toast.makeText(context, "스냅샷이 손상되어 복구할 수 없습니다", Toast.LENGTH_SHORT).show()
            }
            corruptedFallback()
        }
        is RecoveredSnapshotResult.Loaded -> {
            content(recovered.opened)
        }
    }
}

/** 복구 사이드카 읽기 결과 — [Corrupted] 는 사이드카 소거가 끝난 상태다(저장소의 손상 처분 또는 원본 올리기 실패 뒤 소거). */
private sealed interface RecoveredSnapshotResult {
    data class Loaded(val opened: OpenedDocument) : RecoveredSnapshotResult
    data object Corrupted : RecoveredSnapshotResult
}

@Composable
private fun EditorContent(
    item: LibraryItem,
    opened: OpenedDocument,
    recoveredEntry: Boolean,
    onSettled: (OpenedDocument) -> Unit,
    libraryRepository: LibraryRepository,
    saveFailureStore: SaveFailureStore,
    applicationScope: CoroutineScope,
    viewportAnchorController: ViewportAnchorController,
    pageFlowAxisController: PageFlowAxisController,
    defaultPageFlowAxisController: DefaultPageFlowAxisController,
    restoreAnchor: ViewportAnchor?,
    initialPageFlowAxis: PageFlowAxis,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 문서 값과 그 원본 본문 저장소는 한 쌍이다 — 문서는 화면 의존 묶음 · ViewModel 에, 저장소는 ViewModel 에 함께 넘긴다.
    val document = opened.document
    val context = LocalContext.current
    val clipboardHost = LocalTextClipboardHost.current
    val coroutineScope = rememberCoroutineScope()

    val koin = remember { GlobalContext.get() }
    val pdfExporter: PdfExporter = remember { koin.get() }

    // 1-b. 최근 사용 색 앱 수명 보유자 — 문서·scope 와 무관한 앱 전역 singleton 이므로 item.id
    //   재구성에도 재조회하지 않는다(remember(Unit) 동형의 무열쇠 remember).
    val recentColorController: RecentColorController = remember { koin.get() }
    //    최근 사용 색은 앱 수명 스코프(IO)에서 갱신되므로 수집 문맥을 메인으로 둔다(ui-assembly Spec UI-INV7).
    val recentColors by recentColorController.recentColors.collectAsStateWithLifecycle(context = Dispatchers.Main.immediate)

    // 1-c. 페이지 넘김 방향 — 유효 축은 이 문서의 상태다(진입 값은 로드 경로가 정한 [initialPageFlowAxis]).
    //   메뉴의 방향 전환이 상태를 바꾸면 캔버스의 전환 프로토콜이 화면 중앙 지점 · 배율을 유지한 채 배치를 바꾼다.
    //   앱 기본값은 "기본값으로" 항목의 활성 판정에만 쓰인다 — 최근 사용 색과 같은 앱 수명 보유자 관찰이라 수집
    //   문맥을 메인으로 둔다(ui-assembly Spec UI-INV7). 두 보유자는 호스트가 로드 경로에서 쓴 것과 같은 인스턴스다.
    var pageFlowAxis by remember(item.id) { mutableStateOf(initialPageFlowAxis) }
    val defaultPageFlowAxis by defaultPageFlowAxisController.defaultAxis
        .collectAsStateWithLifecycle(context = Dispatchers.Main.immediate)

    // 2. Koin custom scope 생성
    val scopeId = remember(item.id) { "editor-${item.id}" }
    val editorScope = remember(scopeId) {
        koin.getOrCreateScope(scopeId, EDITOR_SCOPE_QUALIFIER)
    }

    // 3. EditorDependencies
    val editorDeps: EditorDependencies = remember(editorScope, document) {
        editorScope.get { parametersOf(document) }
    }

    // 4. EditorViewModel 단일 주입 (itemId — AutoSaveController 조립 재료)
    val editorViewModel: EditorViewModel = koinViewModel(
        parameters = { parametersOf(editorDeps, item.id, opened.bodies) }
    )

    // 5. 로드된 Document 를 EditorViewModel 에 명시 적용 — installDocument/installRecoveredDocument
    //    의 멱등 가드가 Activity 재생성으로 인한 재호출(같은 item.id)을 no-op 으로 흡수한다.
    //    install 대상은 디스크 원본이 아니라 editorDeps.document(이 scope 엔진 격자로 재-layout
    //    된 산출)이다 — 화면이 그리는 chain 과 install 되는 chain 을 자기정합시킨다.
    //    [recoveredEntry] 가 true 면 복구 스냅샷 진입로([installRecoveredDocument] — clean
    //    마킹 없이 dirty 유지)를, false 면 표준 진입로([installDocument] — clean 마킹)를 탄다.
    //    재호출이 no-op(재생성)이면 신규 scope 의 layoutEngine 으로 VM 의 현재(편집 반영)
    //    문서를 재-layout·채택한다(EditorViewModel.adoptRelayout — 디스크 재독이 아니므로
    //    세션 편집분을 덮지 않는다). 편집 엔진을 같은 엔진으로 재바인딩해 편집·질의·렌더가
    //    한 세대를 공유한다.
    DisposableEffect(editorViewModel, document) {
        val installTarget = editorDeps.document
        Log.d(TAG, "EditorScreenHost install: itemId=${item.id} pages=${editorDeps.document.pages.size}")
        val firstPage = installTarget.pages.first()
        val firstPermanentPage =
            firstPage as? PermanentPage
                ?: error("Document.pages.first() 가 PermanentPage 가 아님 (load 직후 invariant 위반)")
        val firstParagraph = firstPermanentPage.flow.paragraphs.first()
        val initialCursor = Cursor(
            paragraphId = firstParagraph.id,
            charOffset = 0
        )
        val initialSelection = Selection.collapsed(initialCursor)
        val installed = if (recoveredEntry) {
            editorViewModel.installRecoveredDocument(item.id, installTarget, opened.bodies, initialCursor, initialSelection)
        } else {
            editorViewModel.installDocument(item.id, installTarget, opened.bodies, initialCursor, initialSelection)
        }
        if (installed) onSettled(opened)
        if (!installed) {
            editorViewModel.adoptRelayout(
                document = editorDeps.layoutEngine.layoutDocument(editorViewModel.document.value),
                layoutEngine = editorDeps.layoutEngine
            )
            // 이 열기는 설치되지 않았다(Activity 재생성 — ViewModel 이 지금 쥔 문서 · 저장소를 그대로 쓴다) — 닫는다.
            opened.close()
            onSettled(opened)
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "adoptRelayout: scopeId=$scopeId engine=${identityHex(editorDeps.layoutEngine)} documentVersion=${editorViewModel.documentVersion.value}")
            }
        }
        onDispose { /* no-op */ }
    }

    // 6. scope 라이프사이클 (Koin custom scope 해제)
    DisposableEffect(scopeId, editorViewModel) {
        onDispose {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Closing editor scope: scopeId=$scopeId")
            }
            editorScope.close()
        }
    }

    // 7. 자동 저장 생명주기 flush 어댑터 (트리거/저장은 EditorViewModel.autoSave 소관)
    AutoSaveEffect(
        editorViewModel = editorViewModel,
        applicationScope = applicationScope,
    )

    // 7-b. 앱 전환(ON_PAUSE) 시 활성 텍스트 selection 소거 어댑터
    TextSelectionPauseCollapseEffect(editorViewModel = editorViewModel)

    // 8. AppBar displayName 실시간 반영 — 자기 항목의 표시명만 수집한다. 목록의 다른 변화(편집 저장의 수정
    //    시각 · 썸네일 완료 시각)는 표시명이 같아 방출되지 않으므로 이 호스트를 재구성하지 않는다.
    //    저장소 목록은 IO 에서 갱신되므로 수집 문맥을 메인으로 둔다(ui-assembly Spec UI-INV7).
    val displayNameFlow = remember(item.id) {
        libraryRepository.observeAll()
            .map { list -> list.firstOrNull { it.id == item.id }?.displayName }
            .distinctUntilChanged()
    }
    val observedDisplayName by displayNameFlow.collectAsState(initial = null, context = Dispatchers.Main.immediate)
    val currentDisplayName = observedDisplayName ?: item.displayName

    // 9-1. 저장 상태 — AutoSaveController.savingState 하향 (AppBar Idle/Saving/Error 표시 SSoT)
    //    저장 상태는 저장 잠금 디스패처(IO)에서 바뀌므로 수집 문맥을 메인으로 둔다(ui-assembly Spec UI-INV7).
    val savingState by editorViewModel.autoSave.savingState.collectAsStateWithLifecycle(context = Dispatchers.Main.immediate)

    // 9-1b. "지금 저장" 활성 조건 — 한 재구성에서 AppBar 팝업과 Snackbar host content 두
    //       소비처가 같은 값을 보도록 1 회 산출해 하향한다(재구성마다 라이브 재산출 — Saving·
    //       미확정 구간은 일시 비활성).
    val manualSaveEnabled = isManualSaveEnabled(savingState)

    // 9-2. 저장 실패 전이 Snackbar — host 전용 독립 채널. EditorScreen 내부의 dispatch 결과
    //      Snackbar (EditorViewModel.lastOutcome) 와 분리한다 — 명령 dispatch 관문(ADR-0012)의
    //      결과 채널에 저장 실패를 얹지 않는다는 금지선이다. 표출 명령은
    //      SaveFailureSnackbarEffect seam 이 소유하고(KDoc 참조 — 확정 실패값만 표출, 투영이
    //      Saving·미확정 전이를 접는다) 렌더는 SaveFailureSnackbarHost 가 소유한다(상주
    //      표출 — action 탭·재시도 실패는 Snackbar 를 소거·재생성하지 않는다). 사용자
    //      dismiss(X) 는 그때까지 착지한 확정 판별자 전부를 억제하고, 그와 다른 확정 실패가
    //      착지하면 재무장한다(ADR-0053). 저장 개시 표면이 둘(Snackbar action · AppBar Error
    //      팝업, ADR-0054)이라 연타를 표출면 하나로 제한할 수 없다 — 연타 직렬화의 방벽은
    //      `AutoSaveController` 의 saveMutex 다.
    //      `snapshotPreserved == null` 인 확정값(TARGET_ABSENT — 대상 항목 삭제로 latch 가
    //      세워진 최종값)에는 action 을 붙이지 않는다 — "지금 저장" 은 targetAbsent latch 에
    //      걸려 무반응이기 때문이다(1차 전이의 일시적 null 은 투영이 표출 유예로 접어 이 seam
    //      에 도달하지 않는다).
    //      결선 SSoT — host content("지금 저장" action)와 AppBar Error 팝업("지금 저장")이
    //      같은 위임을 공유한다. 타입 주석을 붙이지 않는다 — 소스 게이트 ⑤(b) 의
    //      `onManualSave = {` 정규식이 이 선언을 pin 한다. applicationScope 로 위임하는
    //      이유는 이 composition(화면 이탈 등)의 취소가 진행 중인 수동 저장을 끊지 않게
    //      하기 위함이다 — applicationScope 는 CoroutineExceptionHandler 를 갖지 않아
    //      runCatching 이 필수이고, `RecoveryProposalDialog` 의 `onDiscard` 콜백에서
    //      `recoverySnapshotStore.clear` 를 호출할 때도 같은 형태를 쓴다.
    val onManualSave = {
        applicationScope.launch { runCatching { editorViewModel.autoSave.flushNow() } }
    }
    val autoSaveSnackbarHostState = remember { SnackbarHostState() }
    SaveFailureSnackbarEffect(
        savingState = savingState,
        snackbarHostState = autoSaveSnackbarHostState,
    )

    // 9-3. 세션 밖 표출 — Editor 재진입 시 지난 세션 저장 실패 기록 조회. 표출 범위는 Editor
    //      재진입 한정이며 Library 카드 표출은 범위 밖이다. 조회는 기록을 소거하지 않는다 —
    //      해소는 오직 다음 저장 성공(saveOnce) 또는 문서 삭제 시에만 일어난다. composition
    //      진입마다 1회 실행되므로 Activity 재생성 시에는 다시 표출된다(설계상 허용 — 저장
    //      성공 없이 재진입만 반복하면 계속 표출되는 것이 의도된 계약이다). [recoveredEntry] 가
    //      true(복구 스냅샷을 이번 진입에서 채택)면 표출을 억제한다 — 복구 제안 modal 이 이미
    //      같은 사실을 전달했고, 지금 표출하면 중복이다. 사용자가 복구를 폐기한 세션에서는
    //      마커가 별개 기록이므로 억제하지 않는다(세션 밖 실패 사실 관측을 폐기 선택이 삼키지
    //      않는다).
    if (!recoveredEntry) {
        LaunchedEffect(item.id) {
            val failure = withMainResume { saveFailureStore.get(item.id) }
            if (failure != null) {
                autoSaveSnackbarHostState.showSnackbar(
                    "이전 세션에서 마지막 저장이 실패했습니다 (${formatFailureTimestamp(failure.failedAt)})",
                )
            }
        }
    }

    // 9-4. Undo/Redo 가용 상태 — host 가 표시 전용으로 collect 후 AppBar 하향.
    //      가용 상태로 분기 로직을 두지 않으며, 트리거는 단일 undo()/redo() dispatch 로만 연결.
    val canUndo by editorViewModel.canUndo.collectAsStateWithLifecycle()
    val canRedo by editorViewModel.canRedo.collectAsStateWithLifecycle()

    // 10. PDF Export launcher
    //   제안 파일 이름을 대기 칸에 두었다가 결과 문서의 실제 이름과 비교해 이름 충돌 안내를 정한다. 콜백 진입
    //   즉시 비운다(선택을 취소해도 비워진다). 대기 이름이 없으면(재생성 등) 안내 판별 없이 완료 문면을 쓴다.
    //   출력 대상은 openExportOutputStream(잘라 내기 모드)으로 연다 — 저장 화면에서 기존 PDF 를 골라
    //   "바꾸기" 하면 그 기존 문서가 대상이 된다.
    var pendingPdfExportName by remember { mutableStateOf<String?>(null) }
    val pdfExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(PdfFormat.MIME_TYPE),
    ) { uri: Uri? ->
        val suggestedName = pendingPdfExportName
        pendingPdfExportName = null
        if (uri == null) return@rememberLauncherForActivityResult
        val currentDocument = editorViewModel.document.value
        coroutineScope.launch {
            val notice = try {
                val outputStream = openExportOutputStream(context.contentResolver, uri)
                if (outputStream == null) {
                    Log.w(TAG, "PDF Export failed (Editor): cannot open OutputStream uri=$uri")
                    null
                } else {
                    val ok = outputStream.use { stream ->
                        withMainResume { pdfExporter.export(currentDocument, editorViewModel.bodies, stream) }.isSuccess
                    }
                    if (ok) {
                        // 대기 이름이 없으면 실제 이름을 조회하지 않는다 — 판별할 기준이 없어 완료 문면이 된다
                        exportResultNotice(
                            "PDF 내보내기 완료",
                            suggestedName.orEmpty(),
                            suggestedName?.let { queryDisplayName(context.contentResolver, uri) },
                        )
                    } else {
                        null
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "PDF Export failed (Editor)", t)
                null
            }
            showExportResultToast(context, notice, failureMessage = "PDF 내보내기 실패")
        }
    }

    // 소프트 키보드가 뜨면 에디터 전체(이 호스트가 감싸는 화면 전부)가 그 위로
    //   축소된다. union 은 각 변의 max 를 취하는 연산이다 — add(합) 로 바꾸면 navigationBars
    //   와 ime 의 bottom 인셋이 이중 계상돼(IME 뒤에 숨은 nav bar 여백까지 더해짐) 콘텐츠가
    //   과도하게 줄어든다. 이 결선의 회귀는 EditorInsetSingleCountGuardTest 의 ime leg
    //   (기대 bottom 980dp / add 오구현 시 950dp)가 감시한다.
    //   baseInsets/contentInsets 를 val 로 hoist 하는 것은 아래 imeShrinkPx 파생이 같은
    //   union 표현식을 다시 쓰지 않고 그 결과를 그대로 재사용하도록 하기 위해서다 (SSoT — union
    //   을 add 등으로 바꾸면 파생값도 자동으로 따라간다).
    val baseInsets = ScaffoldDefaults.contentWindowInsets
    val contentInsets = baseInsets.union(WindowInsets.ime)
    val density = LocalDensity.current
    // 호스트가 IME 로 인해 **추가로** 소비한 bottom px — EditorCanvas 의 초기 center(fit) 기준
    //   높이가 IME 인셋 이전 측정 높이를 쓰도록 지연 람다로 하향한다. union 은 각 변의
    //   max 이므로 증분은 항상 0 이상이고, ime.bottom 이 systemBars.bottom 이하인 애니메이션
    //   초입 구간에서는 0 이다 — 그 구간은 캔버스도 아직 줄지 않으므로 정합한다.
    //   지연 람다인 이유: 이 값을 composition 에서 즉시 읽어 파라미터로 넘기면 (i) IME 슬라이드
    //   애니메이션 프레임마다 하위 subtree 가 재구성되고 (ii) EditorCanvas 의 onSizeChanged 가
    //   포착하는 layout 프레임과 한 프레임 어긋나는 프레임 스큐가 생겨 재-fit 이 매 프레임 도는
    //   회귀가 재현된다. onSizeChanged 콜백 안에서 호출하면 그 프레임의 layout 과 같은
    //   시점의 인셋 값을 읽어 스큐가 0 이 된다.
    val imeShrinkPx: () -> Int = remember(contentInsets, baseInsets, density) {
        { contentInsets.getBottom(density) - baseInsets.getBottom(density) }
    }

    // 편집 창 focus 진입 홀더 — IME 기본 focus 소유자의 요청자와 편집형 양보 카운터. 앱 바(topBar)는
    //   편집 화면 밖이라, 둘을 함께 감싸는 이 Scaffold 에 진입 리다이렉트를 걸고 같은 홀더를 편집
    //   화면에 넘긴다 — 하드웨어 키로 터치 모드를 벗어난 뒤 편집형 필드가 focus 를 비워도 빈 focus
    //   의 첫 배정이 앱 바 버튼이 아니라 IME 기본 소유자로 간다. 이 Scaffold 와 편집 화면의 IME
    //   통로 필드는 로드 성공 뒤에만 함께 합성된다(리다이렉트의 요청자 부착 전제).
    val focusEntry = rememberEditorFocusEntry()

    // 11. Scaffold + EditorAppBar + EditorScreen
    Scaffold(
        modifier = modifier.editorFocusEntryRedirect(focusEntry),
        contentWindowInsets = contentInsets,
        topBar = {
            EditorAppBar(
                displayName = currentDisplayName,
                savingState = savingState,
                saveFailureMessage = (savingState as? SavingState.Error)?.let(::composeSaveFailureDetail),
                manualSaveEnabled = manualSaveEnabled,
                onManualSave = { onManualSave() },
                canUndo = canUndo,
                canRedo = canRedo,
                onUndo = { editorViewModel.undo() },
                onRedo = { editorViewModel.redo() },
                onNavigateUp = onNavigateUp,
                onPdfExport = {
                    val suggestedName = "${sanitizeForFileName(currentDisplayName)}${PdfFormat.EXTENSION_WITH_DOT}"
                    pendingPdfExportName = suggestedName
                    pdfExportLauncher.launch(suggestedName)
                },
                pageFlowAxis = pageFlowAxis,
                defaultPageFlowAxis = defaultPageFlowAxis,
                onPageFlowAxisSelected = { axis ->
                    pageFlowAxis = axis
                    pageFlowAxisController.record(item.id, axis)
                },
                onSetPageFlowAxisAsDefault = { defaultPageFlowAxisController.set(pageFlowAxis) },
            )
        },
        snackbarHost = {
            SaveFailureSnackbarHost(
                hostState = autoSaveSnackbarHostState,
                manualSaveEnabled = manualSaveEnabled,
                onManualSave = { onManualSave() },
            )
        },
    ) { padding ->
        EditorScreen(
            // 인셋 소비 신호 게시 — padding 은 공간 축소일 뿐 소비 신호가 아니므로,
            //   consumeWindowInsets(padding) 으로 4변 소비를 신고한다. EditorScreen 내부
            //   Scaffold(topBar/bottomBar/FAB 없음)는 이 신호를 onConsumedWindowInsetsChanged
            //   로 수신해 자신의 contentWindowInsets(systemBars)를 exclude 하는 자기보정을
            //   수행한다 — 이 결선이 없으면 내부 Scaffold 가 topBar 부재로 systemBars 원값을
            //   그대로 재계상해 4변 인셋이 이중 계상된다.
            //   성립 근거는 material3 1.3.0 / foundation-layout 1.7.3 (BOM 2024.09.03) 구현이며,
            //   BOM 상향으로 이 자기보정 거동이 바뀌면 EditorInsetSingleCountGuardTest 가
            //   콘텐츠 원점 4변 실측으로 감지한다 (소스 텍스트가 아니라 기하를 잰다).
            //   전제: EditorScreen 은 받은 modifier 를 내부 Scaffold 에 그대로 싣는다 — 소비
            //   신고 노드가 내부 Scaffold 의 onConsumedWindowInsetsChanged 콜백보다 상류에
            //   있어야 자기보정이 성립한다. EditorScreen 이 향후 이 modifier 를 내부 Box 등
            //   하류로 옮기면 소비 신호가 밀려 조용히 회귀할 수 있다.
            modifier = Modifier
                .padding(padding)
                .consumeWindowInsets(padding),
            editorViewModel = editorViewModel,
            editorDependencies = editorDeps,
            focusEntry = focusEntry,
            onCutAction = { clipboardHost.cut(editorViewModel) },
            onCopyAction = { clipboardHost.copy(editorViewModel) },
            onPasteAction = { clipboardHost.paste(editorViewModel) },
            onDeleteAction = { clipboardHost.delete(editorViewModel) },
            canPasteFromHost = { clipboardHost.canPaste() },
            imeShrinkPx = imeShrinkPx,
            recentColors = recentColors,
            onRecentColorUsed = recentColorController::record,
            // 뷰포트 앵커 재열기 복원 — 읽기는 로드 경로(위 produceState), 기록은 이탈 캡처
            //   판정 결과를 항목 id 로 보유자에 위임한다(문서 편집 명령이 아니다).
            initialViewportAnchor = restoreAnchor,
            onViewportAnchorCaptured = { viewportAnchorController.record(item.id, it) },
            pageFlowAxis = pageFlowAxis,
        )
    }
}

private sealed interface LoadResult {
    data object Loading : LoadResult
    data class Success(
        val item: LibraryItem,
        val opened: OpenedDocument,
        val recovery: RecoverySnapshotMeta?,
        val anchor: ViewportAnchor?,
        val pageFlowAxis: PageFlowAxis,
    ) : LoadResult
    data object NotFound : LoadResult
    data class Error(
        val cause: Throwable,
        val item: LibraryItem?,
        val recovery: RecoverySnapshotMeta?,
        val anchor: ViewportAnchor?,
        val pageFlowAxis: PageFlowAxis,
    ) : LoadResult
}

/**
 * 편집 진입 시 [itemId] 문서를 열 페이지 넘김 방향 — 문서별 값이 있으면 그것, 없으면 앱 기본값이다. 두 보유자
 * 모두 실패를 흡수하므로(문서별 → null, 기본값 →
 * [com.starpiece.docunote.domain.preferences.DefaultPageFlowAxisPolicy.INITIAL]) 이 해상은 던지지 않는다(협조적
 * 취소 제외).
 */
internal suspend fun resolveEntryPageFlowAxis(
    itemId: String,
    pageFlowAxisController: PageFlowAxisController,
    defaultPageFlowAxisController: DefaultPageFlowAxisController,
): PageFlowAxis = pageFlowAxisController.read(itemId) ?: defaultPageFlowAxisController.current()

/**
 * 로드 실패 원인을 사용자 표시용 문구로 변환한다 — 로드 실패 다이얼로그와 복구 제안 modal 의 열기 실패
 * 줄이 쓴다. 두 표면 모두 상세 표면이라 분류 문면 + 진단 코드다(ADR-0189):
 * `문서 열기 실패: {사유} (진단: {코드})`.
 *
 * 사유는 [loadFailureReasonText] 가 원인 사슬에서 고르고, 진단 코드는 [failureDiagnosticCode] 가 원인 사슬의
 * 클래스 이름 · 불변식 ID 로 만든다 — 예외 메시지(절대 경로 · 문서 ID 가 섞일 수 있다)는 화면에 싣지 않는다.
 * 문서 저장소는 불변식 위반을 `DeserializationException` 으로 감싸 내보내지만, 그 `invariantId` 는 진단
 * 코드에 남는다. 진단에 필요한 전문은 호출 지점의 `Log.e` 가 stack 과 함께 보존한다.
 *
 * @param cause [LoadResult.Error.cause]
 * @return 사용자 표시용 실패 사유 문구
 */
internal fun formatLoadFailureReason(cause: Throwable): String =
    "문서 열기 실패: ${withDiagnostic(loadFailureReasonText(cause), failureDiagnosticCode(cause))}"

/** 세션 밖 저장 실패 표출 Snackbar 문구용 시각 포맷 — 상대 시간 등 부가 기능은 미도입(KISS). */
private fun formatFailureTimestamp(epochMillis: Long): String {
    val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
    return formatter.format(Date(epochMillis))
}

/** 복구 제안 modal 문면에 실을 실패 시각·사유 — 마커([SaveFailureRecord])가 정본, 마커가 없을 때만 사이드카 메타로 폴백한다. */
internal data class RecoveryFailureInfo(val failedAt: Long, val reason: SaveFailureReason)

/**
 * 복구 제안 표출 값의 출처를 정한다 — [SaveFailureStore] 마커가 정본, 마커 부재 시에만
 * 사이드카 [RecoverySnapshotMeta] 로 폴백한다.
 *
 * 두 기록은 독립적으로 흡수되므로(I-3) 한쪽만 성공하는 상태가 정상 계약이다 — 정본을
 * 정하지 않으면 복구 제안 modal 과 재진입 Snackbar(마커 원본)의 문면이 서로 어긋난다.
 * meta 가 값을 계속 보유하는 이유는 마커 write 만 실패한 경우에도 modal 이 문면을
 * 조립할 수 있어야 하기 때문이다.
 *
 * @param marker [SaveFailureStore.get] 조회 결과
 * @param meta [LoadResult.Success.recovery] / [LoadResult.Error.recovery]
 */
internal fun resolveRecoveryFailureInfo(
    marker: SaveFailureRecord?,
    meta: RecoverySnapshotMeta,
): RecoveryFailureInfo =
    if (marker != null) {
        RecoveryFailureInfo(marker.failedAt, marker.reason)
    } else {
        RecoveryFailureInfo(meta.failedAt, meta.reason)
    }

/**
 * 복구 제안 modal 본문 문면 — 실패 시각·사유([resolveRecoveryFailureInfo] 로 이미 정본이
 * 정해진 값) + (Editor 재진입 로드 실패 분기라면) 열기 실패 사유를 병기한다.
 *
 * modal 은 상세 표면이라 사유 줄은 분류 문면 + 진단 코드다(ADR-0189). 분류가 없는 레코드(분류 도입 전에
 * 기록된 마커 · 사이드카)는 "원인을 알 수 없습니다" 로 나온다 — 그 레코드에 남은 개발자용 메시지는 읽지 않는다.
 *
 * @param failedAt [RecoveryFailureInfo.failedAt]
 * @param reason [RecoveryFailureInfo.reason]
 * @param loadFailureReason [LoadResult.Success] 분기라면 `null`, [LoadResult.Error] 분기라면
 *   [formatLoadFailureReason] 산출값
 */
internal fun composeRecoveryProposalMessage(
    failedAt: Long,
    reason: SaveFailureReason,
    loadFailureReason: String?,
): String {
    val reasonText = withDiagnostic(saveFailureReasonText(reason.kind), reason.diagnostic)
    val base = "마지막 저장이 실패했습니다 (${formatFailureTimestamp(failedAt)}).\n사유: $reasonText" +
        "\n\n이전 편집 내용을 복구하시겠습니까?"
    return if (loadFailureReason != null) {
        "$loadFailureReason\n\n$base"
    } else {
        base
    }
}

/**
 * 저장 실패 Snackbar 문면 — `저장 실패: {사유}.{보존 접미}`. Snackbar 는 한 줄 알림이라 분류 문면만 싣고
 * 진단 코드는 싣지 않는다(ADR-0189 — 진단 코드는 [composeSaveFailureDetail] 의 상세 표면 몫).
 *
 * 호출 지점은 Snackbar 표출 seam 이며, seam 에는 확정값만 도달한다([projectSaveFailurePresentation] 이
 * 미확정 전이를 표출 유예로 접는다).
 */
internal fun composeSaveFailureMessage(state: SavingState.Error): String =
    "저장 실패: ${saveFailureReasonText(state.reason.kind)}.${snapshotPreservedSuffix(state)}"

/**
 * AppBar "저장 실패 상세" 대화상자 문면 — `저장 실패: {사유} (진단: {코드}).{보존 접미}`. 사용자가 일부러
 * 여는 상세 표면이라 분류 문면에 진단 코드를 붙인다(ADR-0189). 대상 부재처럼 진단 코드가 없는 실패는
 * Snackbar 문면과 같다.
 *
 * AppBar 에는 미확정 `Error` 도 도달한다 — 미확정의 `snapshotPreserved = null` 은 접미사 없는 실패 사실만
 * 전달하므로 보존 여부를 오도하지 않는다.
 */
internal fun composeSaveFailureDetail(state: SavingState.Error): String {
    val reasonText = withDiagnostic(saveFailureReasonText(state.reason.kind), state.reason.diagnostic)
    return "저장 실패: $reasonText.${snapshotPreservedSuffix(state)}"
}

/** [SavingState.Error.snapshotPreserved] 3치에 따른 보존 접미 — `null` 은 접미사 없이 실패 사실만 전달한다. */
private fun snapshotPreservedSuffix(state: SavingState.Error): String = when (state.snapshotPreserved) {
    true -> " 편집 내용은 복구용으로 보존되었습니다."
    false -> " 복구 스냅샷 보존도 실패했습니다."
    null -> ""
}
