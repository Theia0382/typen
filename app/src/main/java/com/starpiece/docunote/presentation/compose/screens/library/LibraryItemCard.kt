package com.starpiece.docunote.presentation.compose.screens.library

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.data.library.thumbnail.ThumbnailCache
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.thumbnail.ThumbnailGenerator
import com.starpiece.docunote.presentation.util.formatFileSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "LibraryItemCard"

/**
 * Library 항목 카드 (DOCUNOTE-137 Stage 2 재설계, Planning §3.4.3 / D1 / D9 / D11 / A3 / A4).
 *
 * # 책임
 *
 * - 단일 [LibraryItem] 을 5:7 비율 카드로 표시 (썸네일 + displayName + fileSize + modifiedAt)
 * - 썸네일 3단 폴백 흐름 수행 (메모리 LRU → 디스크 캐시 → lazy 생성, DOCUNOTE-136 보존)
 * - 카드 클릭 시 [onClick] 콜백 호출 — Editor 진입은 호출자(LibraryScreen)가 라우팅
 * - 우하단 ⋮ IconButton + [DropdownMenu] 로 항목별 액션 (이름 변경 / 내보내기 / 삭제) 노출
 *
 * # 카드 구조 (Planning §3.4.3 P2 / D1)
 *
 * ```
 * Card(aspectRatio 5:7, clickable = onClick)
 *   └─ Column
 *        ├─ Box (weight 1f, surfaceVariant 배경)         // 썸네일 영역
 *        │   └─ Image(asImageBitmap, ContentScale.Crop) | placeholder Box
 *        └─ Column(padding horizontal 8dp, vertical 4dp)  // 메타 영역 (2줄)
 *             ├─ Row: Text(displayName, weight=1f) + IconButton(MoreVert) + DropdownMenu
 *             └─ Row: Text(formatFileSize, 좌) + Spacer(weight=1f) + Text(formatModifiedAt, 우)
 * ```
 *
 * # DropdownMenu 항목 (D7, A3, DOCUNOTE-99 D2 확장)
 *
 * | 위치 | 텍스트 | leadingIcon | 동작 |
 * |---|---|---|---|
 * | 1 | 이름 변경 | [Icons.Filled.Edit] | [onRename] 호출 |
 * | 2 | 내보내기 | [Icons.Filled.FileUpload] (D11) | [onExport] 호출 (.dnote) |
 * | 3 | PDF로 내보내기 | [Icons.Filled.PictureAsPdf] (DOCUNOTE-99) | [onPdfExport] 호출 |
 * | (구분선) | [HorizontalDivider] | — | 시각적 구분 (destructive 액션 격리) |
 * | 4 | 삭제 | [Icons.Filled.Delete] (error tint) | [onDelete] 호출 |
 *
 * 항목 클릭 시 즉시 `menuExpanded = false` 로 메뉴 닫힘 + 콜백 호출.
 *
 * # IconButton 클릭 propagation 차단 (A3 / Planning §3.4.3)
 *
 * Compose 의 [Card] `onClick` modifier 는 자식 [IconButton] 의 자체 click handler 와
 * 충돌하지 않는다 — IconButton 은 자신의 click 을 자연스럽게 consume 하므로 Card onClick
 * 으로 전파되지 않는다. 본 카드의 단위 테스트 LIC-7 에서 회귀 검증한다.
 *
 * # IconButton 크기 (A3)
 *
 * Material 3 표준 48dp 사용 — 사용자 결정 A3 로 카드 displayName 영역 보존 불필요로
 * 합의되어 안전한 touch target 보장.
 *
 * # 썸네일 3단 폴백 (DOCUNOTE-136 흐름 그대로 보존)
 *
 * 1. **메모리 LRU hit**: [produceState] `initialValue = thumbnailCache.get(item.id)` —
 *    동기 lookup, 메인 스레드 안전. hit 시 즉시 표시 + 후속 작업 skip.
 * 2. **디스크 캐시 hit**: `cacheDir/library/{thumbnailUri}` 경로의 WEBP 파일을
 *    [BitmapFactory.decodeFile] 로 디코드 ([Dispatchers.IO]). 성공 시 LRU 갱신 + 표시.
 * 3. **lazy 생성**: [DocumentRepository.loadDocument] → [ThumbnailGenerator.generate] →
 *    [BitmapFactory.decodeFile]. 실패 시 placeholder 유지 (예외 비전파).
 *
 * # 중요 규약 (DOCUNOTE-136 P6 — SSoT 보존)
 *
 * - lazy 생성 성공 시 [thumbnailCache] 만 갱신. [LibraryItem.thumbnailUri] 인덱스는 mutate 하지 않음.
 * - [BitmapFactory.decodeFile] 는 항상 [Dispatchers.IO] 에서 실행.
 * - 실패 시 `value = null` 유지 → 무한 루프 방지.
 *
 * # `produceState` key 구성
 *
 * `key1 = item.id, key2 = item.thumbnailUri` — 인덱스가 갱신되어 `thumbnailUri` 가
 * 변경되면 자동 재실행하여 디스크 hit 흐름으로 회복된다.
 *
 * @param item 표시 대상 라이브러리 항목
 * @param thumbnailCache 메모리 LRU 캐시 (DI by LibraryScreen)
 * @param thumbnailGenerator 썸네일 생성기 (lazy fallback 용, DI by LibraryScreen)
 * @param documentRepository 문서 로더 (lazy fallback 용, DI by LibraryScreen)
 * @param onClick 카드 클릭 콜백 — LibraryScreen 이 Editor 진입으로 라우팅
 * @param onRename "이름 변경" 메뉴 콜백 — LibraryScreen 이 [com.starpiece.docunote
 *   .presentation.compose.screens.library.dialogs.RenameDialog] 표시
 * @param onExport "내보내기" 메뉴 콜백 — LibraryScreen 이 SAF CreateDocument launcher 를
 *   런칭하여 [com.starpiece.docunote.domain.library.repository.LibraryRepository.exportToStream] 호출
 * @param onPdfExport "PDF로 내보내기" 메뉴 콜백 (DOCUNOTE-99 D2) — LibraryScreen 이 SAF
 *   CreateDocument(application/pdf) launcher 를 런칭하여
 *   [com.starpiece.docunote.domain.library.repository.LibraryRepository.exportToPdfStream] 호출
 * @param onDelete "삭제" 메뉴 콜백 — LibraryScreen 이 [com.starpiece.docunote
 *   .presentation.compose.screens.library.dialogs.DeleteConfirmDialog] 표시
 * @param modifier Compose Modifier (호출자가 그리드 cell padding 적용)
 */
@Composable
fun LibraryItemCard(
    item: LibraryItem,
    thumbnailCache: ThumbnailCache,
    thumbnailGenerator: ThumbnailGenerator,
    documentRepository: DocumentRepository,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onExport: () -> Unit,
    onPdfExport: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var menuExpanded by remember { mutableStateOf(false) }

    // 썸네일 3단 폴백 (DOCUNOTE-136 P6 — 변경 없음)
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

            // 메타데이터 영역 (Planning §3.4.3 D1: 2줄 — displayName+menu / fileSize+modifiedAt)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                // Row 1: displayName (좌) + IconButton ⋮ (우) + DropdownMenu
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = item.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.size(48.dp), // A3: Material 3 표준 touch target
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = "더보기",
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("이름 변경") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Edit,
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onRename()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("내보내기") },
                                leadingIcon = {
                                    // D11: Export 아이콘 = Icons.Filled.FileUpload
                                    Icon(
                                        imageVector = Icons.Filled.FileUpload,
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onExport()
                                },
                            )
                            // DOCUNOTE-99 D2: PDF Export 신규 항목
                            DropdownMenuItem(
                                text = { Text("PDF로 내보내기") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.PictureAsPdf,
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onPdfExport()
                                },
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "삭제",
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onDelete()
                                },
                            )
                        }
                    }
                }

                // Row 2: fileSize (좌) / modifiedAt (우) — D9
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = formatFileSize(item.fileSize),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
}

/**
 * `modifiedAt` epoch millis 를 `yyyy-MM-dd` 문자열로 포맷 (DOCUNOTE-136 KISS 보존).
 *
 * KISS 원칙으로 [SimpleDateFormat] 채택 — 본 이슈에서 상대 시간 표기 등 부가 기능 미도입.
 */
private fun formatModifiedAt(epochMillis: Long): String {
    val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
    return formatter.format(Date(epochMillis))
}
