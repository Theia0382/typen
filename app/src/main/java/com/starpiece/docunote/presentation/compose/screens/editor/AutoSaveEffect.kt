package com.starpiece.docunote.presentation.compose.screens.editor

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

private const val TAG = "AutoSaveEffect"

/**
 * Editor 자동 저장 hook.
 *
 * # 책임
 *
 * Document mutation 발생 시 [DEBOUNCE_MS] 후 [LibraryRepository.notifyDocumentSaved] 호출 +
 * Document 영속화 위임. 종료 / onPause 시 즉시 flush.
 *
 * 본 컴포저블은 v2 [EditorViewModel.documentVersion] StateFlow 를 구독합니다.
 * 자동 저장 본문은 [EditorViewModel.document]
 * StateFlow 의 현재 값을 [LibraryRepository.notifyDocumentSaved] 에 전달하는 것으로 단순화
 * 됩니다.
 *
 * # 동작 원리
 *
 * 1. **mutation 감지**: [EditorViewModel.documentVersion] StateFlow.collect
 *    - `.drop(1)`: 초기 0L 무시 (load 직후 자동 저장 회피)
 *    - 새 값마다 [Channel.CONFLATED] 에 trigger 전송 (다중 trigger 합산)
 * 2. **debounce 저장**: trigger Flow.debounce([DEBOUNCE_MS]) → save 호출
 * 3. **즉시 flush**:
 *    - `ON_PAUSE`: [applicationScope] 에 launch + NonCancellable
 *    - `onDispose` (popBackStack / 화면 전환): runBlocking + NonCancellable
 *
 * @param editorViewModel v2 [EditorViewModel] — [EditorViewModel.documentVersion] /
 *   [EditorViewModel.document] StateFlow 구독 대상.
 * @param libraryRepository 저장 후 [LibraryRepository.notifyDocumentSaved] 콜백 라우팅
 * @param item 현재 [LibraryItem] (sourceUri / displayName / id 사용)
 * @param applicationScope onPause / onDispose flush 의 launch 대상 (Koin singleton)
 */
@Composable
fun AutoSaveEffect(
    editorViewModel: EditorViewModel,
    libraryRepository: LibraryRepository,
    item: LibraryItem,
    applicationScope: CoroutineScope,
) {
    // CONFLATED Channel — 다중 trigger 를 1회 저장으로 합산.
    val saveTrigger = remember(item.id) { Channel<Unit>(Channel.CONFLATED) }

    // Producer: documentVersion → trigger
    LaunchedEffect(editorViewModel, item.id) {
        editorViewModel.documentVersion
            .drop(1)
            .collect {
                saveTrigger.trySend(Unit)
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "documentVersion changed: itemId=${item.id}, scheduling save")
                }
            }
    }

    // Consumer: trigger.debounce → notifyDocumentSaved
    LaunchedEffect(libraryRepository, item.id) {
        @Suppress("OPT_IN_USAGE")
        saveTrigger.consumeAsFlow()
            .debounce(DEBOUNCE_MS)
            .collect {
                performSave(editorViewModel.document.value, libraryRepository, item)
            }
    }

    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, item.id) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "ON_PAUSE flush: itemId=${item.id}")
                }
                applicationScope.launch(NonCancellable) {
                    performSave(editorViewModel.document.value, libraryRepository, item)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(item.id) {
        onDispose {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "onDispose flush: itemId=${item.id}")
            }
            runBlocking(NonCancellable) {
                performSave(editorViewModel.document.value, libraryRepository, item)
            }
        }
    }
}

/**
 * 저장 실행 — [LibraryRepository.notifyDocumentSaved] 호출 + 결과 로그.
 *
 * 현재 [LibraryRepository.notifyDocumentSaved]
 * 만 호출하여 썸네일 trigger / index 갱신 흐름을 보존합니다.
 */
private suspend fun performSave(
    document: Document,
    libraryRepository: LibraryRepository,
    item: LibraryItem,
) {
    runCatching {
        libraryRepository.notifyDocumentSaved(item.id, document)
    }.onSuccess {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Auto-save succeeded: itemId=${item.id}")
        }
    }.onFailure { e ->
        Log.e(TAG, "Auto-save failed: itemId=${item.id}", e)
    }
}

private const val DEBOUNCE_MS = 2_000L
