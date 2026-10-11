package com.starpiece.docunote.presentation.compose.screens.library

import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.presentation.compose.util.withMainResume
import com.starpiece.docunote.presentation.util.formatFileSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Library 항목 카드.
 *
 * # 책임
 *
 * - 단일 [LibraryItem] 을 5:7 비율 카드로 표시 (썸네일 + displayName + fileSize + modifiedAt)
 * - 썸네일 2단 폴백 흐름 수행 (메모리 LRU → [onEnsureThumbnail] 위임)
 * - 카드 클릭 시 [onClick] 콜백 호출 — Editor 진입은 호출자(LibraryScreen)가 라우팅
 * - 우하단 ⋮ IconButton + [DropdownMenu] 로 항목별 액션 (이름 변경 / 내보내기 / PDF로 내보내기 / 삭제) 노출
 *
 * # 카드 구조
 *
 * ```
 * Card(aspectRatio 5:7, clickable = onClick)
 *   └─ Column
 *        ├─ Box (weight 1f, surfaceContainerHighest 배경) // 썸네일 영역
 *        │   └─ Image(asImageBitmap, ContentScale.Fit) | placeholder Box
 *        └─ Column(padding horizontal 8dp, vertical 4dp)  // 메타 영역 (2줄)
 *             ├─ Row: Text(displayName, weight=1f) + IconButton(MoreVert) + DropdownMenu
 *             └─ Row: Text(formatFileSize, 좌) + Spacer(weight=1f) + Text(formatModifiedAt, 우)
 * ```
 *
 * # DropdownMenu 항목
 *
 * | 위치 | 텍스트 | leadingIcon | 동작 |
 * |---|---|---|---|
 * | 1 | 이름 변경 | [Icons.Filled.Edit] | [onRename] 호출 |
 * | 2 | 내보내기 | [Icons.Filled.FileUpload] | [onExport] 호출 (.dnote) |
 * | 3 | PDF로 내보내기 | [Icons.Filled.PictureAsPdf] | [onPdfExport] 호출 |
 * | (구분선) | [HorizontalDivider] | — | 시각적 구분 (destructive 액션 격리) |
 * | 4 | 삭제 | [Icons.Filled.Delete] (error tint) | [onDelete] 호출 |
 *
 * 항목 클릭 시 즉시 `menuExpanded = false` 로 메뉴 닫힘 + 콜백 호출.
 *
 * # IconButton 클릭 propagation 차단
 *
 * Compose 의 [Card] `onClick` modifier 는 자식 [IconButton] 의 자체 click handler 와
 * 충돌하지 않는다 — IconButton 은 자신의 click 을 자연스럽게 consume 하므로 Card onClick
 * 으로 전파되지 않는다.
 *
 * # IconButton 크기
 *
 * Material 3 표준 48dp 사용 — 안전한 touch target 보장.
 *
 * # 썸네일 2단 폴백
 *
 * 1. **메모리 LRU hit**: [produceState] `initialValue = thumbnailCache.get(item.id, item.thumbnailUpdatedAt)` —
 *    동기 lookup, 메인 스레드 안전. hit 시 즉시 표시 + 후속 작업 skip.
 * 2. **[onEnsureThumbnail] 위임**: 카드는 디스크 경로도, 문서 로더도, 생성기도 직접 알지 못한다.
 *    `id` 를 콜백에 넘기면 [com.starpiece.docunote.domain.library.repository.LibraryRepository
 *    .ensureThumbnail] (디스크 캐시 hit fast-path + 부재 시 생성, 단일-flight 직렬화) 이 절대
 *    경로 또는 `null` 을 반환한다. 경로가 있으면 [BitmapFactory.decodeFile] 로 디코드
 *    ([Dispatchers.IO]). `null` 또는 디코드 실패 시 placeholder 유지 (예외 비전파는 콜백
 *    구현체의 책임).
 *
 * # 중요 규약 (SSoT 보존)
 *
 * - 디코드 성공 시 [thumbnailCache] 만 갱신. 항목 · 인덱스는 mutate 하지 않음.
 * - [BitmapFactory.decodeFile] 는 항상 [Dispatchers.IO] 에서 실행.
 * - 확보 · 디코드 결과의 반영(캐시 넣기 · 표시 값)은 메인 스레드에서 한다 — 확보와 디코드를
 *   `withMainResume` 안에서 기다려 돌려받는다(ui-assembly Spec UI-INV7).
 * - 실패 시 `value = null` 유지 → 무한 루프 방지.
 * - 디스크 경로 지식·문서 로드·생성기 호출은 전부 [onEnsureThumbnail] 뒤(Repository)에 있어, 카드가
 *   두 번째 writer 가 되지 않는다 (단일 writer = Repository).
 *
 * # `produceState` key 구성
 *
 * `key1 = item.id, key2 = item.thumbnailUpdatedAt` — 재생성이 완료되어 `thumbnailUpdatedAt` 이
 * 갱신되면 producer 가 자동 재실행된다. 썸네일 경로는 [LibraryRepository.ensureThumbnail] 이
 * 반환하므로 key 가 될 필요가 없다.
 *
 * `produceState` 의 `value` 는 key 가 바뀌어도 보존되므로(내부 `remember` 에 key 가 없다),
 * producer 는 재실행될 때마다 메모리 LRU 를 그 세대의 키(항목 id + 썸네일 완료 시각)로 **다시 읽어** 현재 세대 값으로
 * 맞춘다. 재생성으로 완료 시각이 바뀌면 새 키는 miss 이므로 `value = null` 로 구세대 비트맵을 먼저
 * 걷어낸 뒤 [onEnsureThumbnail] 로 최신 썸네일을 확보한다 — 이 두 절차가 없으면 갱신된
 * 썸네일이 있어도 화면에는 구 비트맵이 그대로 남는다.
 *
 * @param item 표시 대상 라이브러리 항목
 * @param thumbnailCache 메모리 LRU 캐시 — 키는 (항목 id, 썸네일 완료 시각) (DI by LibraryScreen)
 * @param onEnsureThumbnail `id` → 썸네일 절대 경로(또는 `null`) 콜백. LibraryScreen 이
 *   [com.starpiece.docunote.domain.library.repository.LibraryRepository.ensureThumbnail] 을
 *   닫아 전달한다 (단일 writer — 카드는 Repository 표면을 직접 쥐지 않는다)
 * @param onClick 카드 클릭 콜백 — LibraryScreen 이 Editor 진입으로 라우팅
 * @param onRename "이름 변경" 메뉴 콜백 — LibraryScreen 이 [com.starpiece.docunote
 *   .presentation.compose.screens.library.dialogs.RenameDialog] 표시
 * @param onExport "내보내기" 메뉴 콜백 — LibraryScreen 이 SAF CreateDocument 선택기
 *   ([DNOTE_GENERIC_MIME_TYPE])를 띄우고, 선택기 결과를 SAF 결선 컴포넌트가
 *   [com.starpiece.docunote.domain.library.repository.LibraryRepository.exportToStream] 으로 내보낸다
 * @param onPdfExport "PDF로 내보내기" 메뉴 콜백 — LibraryScreen 이 SAF
 *   CreateDocument(application/pdf) 선택기를 띄우고, 선택기 결과를 SAF 결선 컴포넌트가
 *   [com.starpiece.docunote.domain.library.repository.LibraryRepository.exportToPdfStream] 으로 내보낸다
 * @param onDelete "삭제" 메뉴 콜백 — LibraryScreen 이 [com.starpiece.docunote
 *   .presentation.compose.screens.library.dialogs.DeleteConfirmDialog] 표시
 * @param modifier Compose Modifier (호출자가 그리드 cell padding 적용)
 */
@Composable
fun LibraryItemCard(
    item: LibraryItem,
    thumbnailCache: ThumbnailBitmapCache,
    onEnsureThumbnail: suspend (String) -> String?,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onExport: () -> Unit,
    onPdfExport: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    // 썸네일 2단 폴백 (메모리 LRU → onEnsureThumbnail 위임)
    val bitmap: Bitmap? by produceState<Bitmap?>(
        initialValue = thumbnailCache.get(item.id, item.thumbnailUpdatedAt),
        key1 = item.id,
        key2 = item.thumbnailUpdatedAt,
    ) {
        // Step 1: 메모리 LRU 재조회. `produceState` 의 value 는 key 가 바뀌어도 보존되므로
        // (내부적으로 key 없는 remember), key 변경 시 initialValue 는 다시 반영되지 않는다.
        // 따라서 세대가 바뀔 때마다 현재 세대의 캐시 상태를 producer 안에서 직접 읽는다.
        // 이 producer 가 시작된 세대의 키 — 적재도 같은 키로 해 키와 비트맵 세대가 어긋나지 않는다
        val generation = item.thumbnailUpdatedAt
        val cached = thumbnailCache.get(item.id, generation)
        if (cached != null) {
            value = cached
            return@produceState
        }

        // 캐시 miss — 이전 세대(재생성 전 비트맵 / 재사용된 다른 항목)의 값이 남아 있으면
        // 즉시 걷어낸다. 남겨두면 stale 썸네일이 그대로 표시된다.
        value = null

        // Step 2: Repository 단일 writer 위임 — 경로 지식·문서 로드·생성기 호출은 전부 Repository 몫
        // 확보 · 디코드는 메인이 아닌 스레드에서 끝난다 — 결과는 메인에서 돌려받아 반영한다(ui-assembly Spec UI-INV7)
        val decoded = withMainResume {
            onEnsureThumbnail(item.id)?.let { path ->
                withContext(Dispatchers.IO) { BitmapFactory.decodeFile(path) }
            }
        }
        if (decoded != null) {
            thumbnailCache.put(item.id, generation, decoded)
            value = decoded
        }
        // path == null 또는 decode 실패 시 placeholder 유지 (무한 루프 방지)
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
                    // 썸네일은 페이지 밖이 투명이라 이 바탕이 흰 페이지의 모양을 드러낸다 — 흰 용지와 구분되는 면 색 토큰.
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            ) {
                val current = bitmap
                if (current != null) {
                    Image(
                        bitmap = current.asImageBitmap(),
                        contentDescription = item.displayName,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
                }
                // current == null → 빈 썸네일 영역 Box 가 placeholder 역할
            }

            // 메타데이터 영역 (2줄 — displayName+menu / fileSize+modifiedAt)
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
                            modifier = Modifier.size(48.dp), // Material 3 표준 touch target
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
                                    // Export 아이콘 = Icons.Filled.FileUpload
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
                            // PDF Export 항목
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

                // Row 2: fileSize (좌) / modifiedAt (우)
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
 * `modifiedAt` epoch millis 를 `yyyy-MM-dd` 문자열로 포맷.
 *
 * KISS 원칙으로 [SimpleDateFormat] 채택 — 상대 시간 표기 등 부가 기능은 현재 미도입.
 */
private fun formatModifiedAt(epochMillis: Long): String {
    val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
    return formatter.format(Date(epochMillis))
}
