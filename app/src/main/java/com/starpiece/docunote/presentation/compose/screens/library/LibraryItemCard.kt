package com.starpiece.docunote.presentation.compose.screens.library

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.thumbnail.ThumbnailGenerator
import com.starpiece.docunote.data.library.thumbnail.ThumbnailCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "LibraryItemCard"

/**
 * Library 항목 카드 (DOCUNOTE-136 Stage 2, Planning §3.4 / P2 / P6).
 *
 * # 책임
 *
 * - 단일 [LibraryItem] 을 5:7 비율 카드로 표시 (썸네일 + displayName + modifiedAt)
 * - 썸네일 3단 폴백 흐름 수행 (메모리 LRU → 디스크 캐시 → lazy 생성)
 * - 카드 클릭 시 [onClick] 콜백 호출 — Editor 진입은 호출자(LibraryScreen)가 라우팅
 *
 * # 카드 구조 (Planning P2)
 *
 * ```
 * Card(aspectRatio 5:7, clickable)
 *   └─ Column
 *        ├─ Box (weight 1f, surfaceVariant 배경)
 *        │   └─ Image(asImageBitmap, ContentScale.Crop) | placeholder Box
 *        └─ Column(padding 8dp)
 *             ├─ Text(displayName, bodyMedium, maxLines=1, ellipsis)
 *             └─ Text(formatModifiedAt(modifiedAt), bodySmall, onSurfaceVariant)
 * ```
 *
 * 카드 비율 5:7 은 [com.starpiece.docunote.data.library.thumbnail.CanvasThumbnailGenerator]
 * 출력 (400×560) 과 1:1 일치하여 [ContentScale.Crop] 으로 자연스러운 배치를 얻는다.
 *
 * # 썸네일 3단 폴백 (Planning §3.4, P6)
 *
 * 1. **메모리 LRU hit**: [produceState] `initialValue = thumbnailCache.get(item.id)` —
 *    동기 lookup, 메인 스레드 안전. hit 시 즉시 표시 + 후속 작업 skip.
 * 2. **디스크 캐시 hit**: `cacheDir/library/{thumbnailUri}` 경로의 WEBP 파일을
 *    [BitmapFactory.decodeFile] 로 디코드 ([Dispatchers.IO]). 성공 시 LRU 갱신 + 표시.
 * 3. **lazy 생성**: [DocumentRepository.loadDocument] → [ThumbnailGenerator.generate] →
 *    [BitmapFactory.decodeFile]. 실패 시 placeholder 유지 (예외 비전파).
 *
 * # 중요 규약 (P6 — SSoT 보존)
 *
 * - lazy 생성 성공 시 [thumbnailCache] 만 갱신 ([ThumbnailCache.put]). [LibraryItem.thumbnailUri]
 *   인덱스는 **mutate 하지 않음**. 다음 저장 시 `notifyDocumentSaved` 가 자연 영속화.
 * - [com.starpiece.docunote.domain.library.repository.LibraryRepository.notifyDocumentSaved]
 *   호출 **금지** — 인덱스 SSoT 는 `LocalLibraryRepository` 에 위임.
 * - [BitmapFactory.decodeFile] 는 항상 [Dispatchers.IO] 에서 실행 (Disk I/O 보호).
 * - 실패 시 `value = null` 유지 → recomposition 트리거 없음 (R5 무한 루프 방지).
 *
 * # `produceState` key 구성
 *
 * `key1 = item.id, key2 = item.thumbnailUri` — 인덱스가 갱신되어 `thumbnailUri` 가
 * 변경되면 자동 재실행하여 디스크 hit 흐름으로 회복된다.
 *
 * # SRP
 *
 * - 카드 자체는 단일 항목 표시만 담당
 * - 데이터 구독 / 정렬 / 그리드 배치는 호출자 (LibraryScreen, Stage 3) 책임
 *
 * @param item 표시 대상 라이브러리 항목
 * @param thumbnailCache 메모리 LRU 캐시 (DI by LibraryScreen)
 * @param thumbnailGenerator 썸네일 생성기 (lazy fallback 용, DI by LibraryScreen)
 * @param documentRepository 문서 로더 (lazy fallback 용, DI by LibraryScreen)
 * @param onClick 카드 클릭 콜백 — LibraryScreen 이 Editor 진입으로 라우팅
 * @param modifier Compose Modifier (호출자가 그리드 cell padding 적용)
 */
@Composable
fun LibraryItemCard(
    item: LibraryItem,
    thumbnailCache: ThumbnailCache,
    thumbnailGenerator: ThumbnailGenerator,
    documentRepository: DocumentRepository,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    // 썸네일 3단 폴백 (Planning §3.4, P6)
    val bitmap: Bitmap? by produceState<Bitmap?>(
        initialValue = thumbnailCache.get(item.id),
        key1 = item.id,
        key2 = item.thumbnailUri,
    ) {
        // Step 1: 메모리 LRU hit — 이미 initialValue 로 반영됨
        if (value != null) return@produceState

        // Step 2: 디스크 캐시 (cacheDir/library/{thumbnailUri})
        val rel = item.thumbnailUri
        if (rel != null) {
            val diskFile = File(File(context.cacheDir, "library"), rel)
            if (diskFile.exists()) {
                val decoded = withContext(Dispatchers.IO) {
                    BitmapFactory.decodeFile(diskFile.absolutePath)
                }
                if (decoded != null) {
                    thumbnailCache.put(item.id, decoded)
                    value = decoded
                    return@produceState
                }
            }
        }

        // Step 3: lazy fallback — UI 캐시만 갱신 (P6, 인덱스 SSoT 보존)
        val outFile = File(
            File(context.cacheDir, "library"),
            "thumbnails/${item.id}.webp",
        )
        try {
            val doc = withContext(Dispatchers.IO) {
                documentRepository.loadDocument(item.sourceUri)
            }
            if (thumbnailGenerator.generate(doc, outFile)) {
                val decoded = withContext(Dispatchers.IO) {
                    BitmapFactory.decodeFile(outFile.absolutePath)
                }
                if (decoded != null) {
                    thumbnailCache.put(item.id, decoded)
                    value = decoded
                }
                // decode 실패 시 placeholder 유지 (R4 — 무한 루프 방지)
            }
            // generate 실패 시 placeholder 유지 (P4 — boolean false 흡수)
        } catch (t: Throwable) {
            // loadDocument 실패 / 기타 예외 — placeholder 유지, 비전파 (R4)
            Log.w(TAG, "lazy thumbnail failed: ${item.id}", t)
        }
    }

    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(5f / 7f),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 썸네일 영역 (Image 또는 placeholder)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                val current = bitmap
                if (current != null) {
                    Image(
                        bitmap = current.asImageBitmap(),
                        contentDescription = item.displayName,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                }
                // current == null → 빈 surfaceVariant Box 가 placeholder 역할
            }

            // 메타데이터 영역 (displayName + modifiedAt)
            Column(modifier = Modifier.padding(8.dp)) {
                Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = formatModifiedAt(item.modifiedAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * `modifiedAt` epoch millis 를 `yyyy-MM-dd` 문자열로 포맷 (Planning §3.4, KISS).
 *
 * KISS 원칙으로 [SimpleDateFormat] 채택 — 본 이슈에서 상대 시간 표기 (`DateUtils
 * .getRelativeTimeSpanString`) 등 부가 기능 미도입. UI 다국어/표기 정책 확장은 후속.
 */
private fun formatModifiedAt(epochMillis: Long): String {
    val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
    return formatter.format(Date(epochMillis))
}
