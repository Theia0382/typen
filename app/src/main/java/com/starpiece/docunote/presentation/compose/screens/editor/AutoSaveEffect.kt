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
import com.starpiece.docunote.application.manager.DocumentManager
import com.starpiece.docunote.domain.editor.TextEditorEngine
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
 * Editor 자동 저장 hook (DOCUNOTE-138, Planning P1 / P7).
 *
 * # 책임
 *
 * Document mutation 발생 시 [DEBOUNCE_MS] 후 [DocumentManager.saveToLibrary] 를 호출하여
 * 자동 저장한다. 종료 / onPause 시 즉시 flush.
 *
 * # 동작 원리 (Planning §2.2)
 *
 * 1. **mutation 감지**: [TextEditorEngine.documentVersion] StateFlow.collect
 *    - `.drop(1)`: 초기 0L 무시 (load 직후 자동 저장 회피)
 *    - 새 값마다 [Channel.CONFLATED] 에 trigger 전송 (다중 trigger 합산)
 * 2. **debounce 저장**: trigger Flow.debounce([DEBOUNCE_MS]) → save 호출
 *    - 사용자가 연속 입력 중에는 저장 보류, 입력 정지 [DEBOUNCE_MS] 후 1회 저장
 *    - 저장 자체가 suspend 직렬 — 동시 저장 race 없음
 * 3. **즉시 flush**:
 *    - `ON_PAUSE`: [applicationScope] 에 launch + NonCancellable (백그라운드 진입 대비)
 *    - `onDispose` (popBackStack / 화면 전환): runBlocking + NonCancellable (Compose dispose 동기 보장)
 *
 * # 동시성 (Planning §2.2 R3)
 *
 * - debounce collector 와 onPause / onDispose flush 가 동일 [DocumentManager] 인스턴스를
 *   공유. [DocumentManager] 자체는 sequential I/O 보장 (Mutex 미사용이지만 단일 호출 흐름).
 * - 저장 도중 새 mutation 은 다음 cycle 로 자연 직렬화 (Channel.CONFLATED + Flow.debounce 결합).
 *
 * # 사용 예시
 *
 * ```kotlin
 * AutoSaveEffect(
 *     textEditorEngine = deps.textEditorEngine,
 *     documentManager = documentManager,
 *     libraryRepository = libraryRepository,
 *     item = item,
 *     applicationScope = applicationScope,
 * )
 * ```
 *
 * @param textEditorEngine [TextEditorEngine.documentVersion] 관찰 대상
 * @param documentManager 저장 호출 위임 대상
 * @param libraryRepository 저장 후 [LibraryRepository.notifyDocumentSaved] 콜백 라우팅
 * @param item 현재 [LibraryItem] (sourceUri / displayName / id 사용)
 * @param applicationScope onPause / onDispose flush 의 launch 대상 (Koin singleton)
 */
@Composable
fun AutoSaveEffect(
    textEditorEngine: TextEditorEngine,
    documentManager: DocumentManager,
    libraryRepository: LibraryRepository,
    item: LibraryItem,
    applicationScope: CoroutineScope,
) {
    // CONFLATED Channel — 다중 trigger 를 1회 저장으로 합산.
    // remember(item.id) 로 itemId 변경 시 새 channel (이전 cycle 격리).
    val saveTrigger = remember(item.id) { Channel<Unit>(Channel.CONFLATED) }

    // Producer: documentVersion → trigger
    LaunchedEffect(textEditorEngine, item.id) {
        textEditorEngine.documentVersion
            .drop(1)  // 초기 0L 무시 (load 직후 자동 저장 회피)
            .collect {
                saveTrigger.trySend(Unit)
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "documentVersion changed: itemId=${item.id}, scheduling save")
                }
            }
    }

    // Consumer: trigger.debounce → saveToLibrary
    LaunchedEffect(documentManager, libraryRepository, item.id) {
        @Suppress("OPT_IN_USAGE")
        saveTrigger.consumeAsFlow()
            .debounce(DEBOUNCE_MS)
            .collect {
                performSave(documentManager, libraryRepository, item)
            }
    }

    // 즉시 flush — onPause / onDispose
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, item.id) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "ON_PAUSE flush: itemId=${item.id}")
                }
                applicationScope.launch(NonCancellable) {
                    performSave(documentManager, libraryRepository, item)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // onDispose flush (popBackStack / destination 변경 시)
    // runBlocking + NonCancellable 로 Compose dispose 시점에 동기 저장 보장.
    // ANR 위험 완화: DocumentManager.saveToLibrary 자체가 짧은 I/O (수십~수백 ms 예상).
    DisposableEffect(item.id) {
        onDispose {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "onDispose flush: itemId=${item.id}")
            }
            // applicationScope 는 SupervisorJob — 본 launch 가 외부 cancel 되지 않음.
            // NonCancellable 추가로 framework cancel 도 차단.
            runBlocking(NonCancellable) {
                performSave(documentManager, libraryRepository, item)
            }
        }
    }
}

/**
 * 저장 실행 — [DocumentManager.saveToLibrary] 호출 + 결과 로그.
 *
 * 콜백 람다로 [LibraryRepository.notifyDocumentSaved] 결선 (DOCUNOTE-138 P11 패턴).
 *
 * 실패 시 로그만 남기고 throw 하지 않음 — 자동 저장은 best-effort. 사용자 데이터는
 * 다음 mutation 시점에 재시도되거나 onDispose flush 에서 재시도된다.
 */
private suspend fun performSave(
    documentManager: DocumentManager,
    libraryRepository: LibraryRepository,
    item: LibraryItem,
) {
    val result = documentManager.saveToLibrary(
        sourceUri = item.sourceUri,
        displayName = item.displayName,
        onSaved = { saved ->
            libraryRepository.notifyDocumentSaved(item.id, saved)
        }
    )
    result.fold(
        onSuccess = {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Auto-save succeeded: itemId=${item.id}")
            }
        },
        onFailure = { e ->
            Log.e(TAG, "Auto-save failed: itemId=${item.id}", e)
        }
    )
}

/**
 * 자동 저장 debounce 시간 (ms).
 *
 * Planning P7 = 2초. 사용자 입력 정지 후 2초 대기 → 저장.
 * 짧으면 I/O 부담, 길면 데이터 손실 위험. 노트 앱 컨벤션 (Notion: 0.5s, Obsidian: 2s 등) 참조.
 */
private const val DEBOUNCE_MS = 2_000L
