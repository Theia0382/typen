package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.application.autosave.SavingState
import com.starpiece.docunote.domain.layout.PageFlowAxis

/**
 * Editor 화면 상단 AppBar.
 *
 * # 책임
 *
 * - 현재 문서 [displayName] 표시 (LibraryItem.displayName SSoT)
 * - 뒤로가기 버튼 → [onNavigateUp] (NavController.popBackStack)
 * - Undo / Redo 버튼 → [onUndo] / [onRedo] (가용 여부 [canUndo] / [canRedo] 로 enabled-gated)
 * - 저장 상태 표시 ([savingState] — [SavingState.Idle] 무표시 / [SavingState.Saving] spinner /
 *   [SavingState.Error] 오류 아이콘)
 * - 저장 실패 조치 표면 ([SavingState.Error] 팝업 — 전문 보기 / 지금 저장)
 * - overflow ⋮ → 페이지 넘김 방향(이 문서만) · "지금 방향을 기본값으로" · "PDF로 내보내기" 메뉴
 *
 * # 자동 저장 정책
 *
 * 상시 저장 버튼은 두지 않는다 — 저장 개시 표면은 실패 상태에서만 나타나는 Error 팝업
 * 한 곳이다. dirty asterisk 는 부재하며, 자동 저장(debounce 2초 + 최대 대기 상한 10초 +
 * 종료/onPause flush) 가 사용자에게 영속성을 자연스럽게 보장한다.
 *
 * # 디자인 결정
 *
 * - Material 3 [TopAppBar] (CenterAligned 미사용 — 일반 좌측 정렬)
 * - [SavingState.Saving]: 48dp 정렬 슬롯 안 24dp `CircularProgressIndicator` — Error(48dp
 *   IconButton)와의 배타 교체마다 actions 행 폭이 튀지 않도록 슬롯 폭을 맞춘다
 * - [SavingState.Error]: `Icons.Outlined.ErrorOutline` IconButton (동일 위치, 48dp,
 *   `colorScheme.error` 색) + contentDescription "저장 실패 — 마지막 변경이 저장되지
 *   않았습니다 (옵션 열기)". 클릭 시 [DropdownMenu] — "에러 전문 보기"(저장 실패 상세 문면을
 *   [AlertDialog] 로 표시, 문면은 [saveFailureMessage] — host 가 상세 표면 정본 함수로 산출)와 "지금 저장"
 *   ([manualSaveEnabled] 로 activate/disable, 클릭 시 [onManualSave]). 다음 저장 성공 시에만
 *   자동 해소된다
 * - displayName 한 줄 표시 + ellipsis (긴 이름 화면 깨짐 방지)
 *
 * # overflow 메뉴
 *
 * actions 슬롯에 저장 상태 표시 우측으로 [Icons.Filled.MoreVert] IconButton + [DropdownMenu].
 *
 * | 위치 | 텍스트 | 아이콘 | 활성 | 동작 |
 * |---|---|---|---|---|
 * | 1 | 페이지 넘김: 상하 | 선택이면 trailing [Icons.Filled.Check] | 언제나 | 선택이 아니면 [onPageFlowAxisSelected] (상하) |
 * | 2 | 페이지 넘김: 좌우 | 선택이면 trailing [Icons.Filled.Check] | 언제나 | 선택이 아니면 [onPageFlowAxisSelected] (좌우) |
 * | 3 | 지금 방향을 기본값으로 | — | [pageFlowAxis] ≠ [defaultPageFlowAxis] | [onSetPageFlowAxisAsDefault] |
 * | — | (구분선) | | | |
 * | 4 | 회전 90° 맞춤 | 켬이면 trailing [Icons.Filled.Check] | 언제나 | [onRotationSnapEnabledChange] (지금의 반대) |
 * | — | (구분선) | | | |
 * | 5 | PDF로 내보내기 | leading [Icons.Filled.PictureAsPdf] | 언제나 | [onPdfExport] |
 *
 * 1 · 2 는 라디오다 — 지금 방향에 체크 표시가 붙고, 그 줄을 다시 눌러도 메뉴만 닫힌다. 방향 전환은 이 문서만
 * 바꾼다(호출자가 문서별 값으로 저장). 3 은 지금 방향을 새 문서와 문서별 값이 없는 문서의 방향(앱 기본값)으로
 * 저장한다 — 이미 같으면 할 일이 없어 비활성이다. 방향 전환은 문서 편집이 아니다(Undo · 자동 저장 무관 —
 * 호출자가 dispatch 를 거치지 않는다).
 *
 * 4 는 체크 항목이다 — 도형 · 이미지 회전이 0 · 90 · 180 · 270° 근처에서 그 각도에 붙는 회전 스냅의 앱 전역 켬 · 끔이며,
 * 켜져 있으면 체크 표시가 붙고 누를 때마다 반대로 바뀐다. 체크 표시의 contentDescription 은 방향 라디오의 "선택됨" 과 다른
 * "켜짐" 이다(두 표시를 각각 셀 수 있게). 이 설정도 문서 편집이 아니다(Undo · 자동 저장 무관).
 *
 * 메뉴 클릭 시 즉시 `menuExpanded = false` → 콜백 호출. "PDF로 내보내기" 는 호출자(EditorScreenHost) 가 SAF
 * launcher 를 트리거한다 (Editor 직접 호출 — 메모리 Document 사용).
 *
 * # 호출자
 *
 * [EditorScreenHost] 내부 `Scaffold(topBar = ...)` 만 호출. 다른 화면에서 재사용 불가
 * (책임 한정).
 *
 * # Undo / Redo
 *
 * actions 슬롯 좌측(저장 상태 표시 앞)에 Undo / Redo 전용 [IconButton] 2개. 각 버튼은
 * [canUndo] / [canRedo] 로 `enabled` 가 직접 구동되어, 스택이 비어 있으면 Material 3 의
 * disabled(회색 alpha) 시각 상태로 표시된다. 클릭 시 [onUndo] / [onRedo] 호출 — 호출자
 * ([EditorScreenHost]) 가 단일 Undo / Redo dispatch 경로로 연결한다.
 *
 * @param displayName 현재 문서 이름 ([com.starpiece.docunote.domain.library.model.LibraryItem.displayName])
 * @param savingState 저장 상태 — [SavingState.Idle] 무표시 / [SavingState.Saving] spinner 표시 /
 *   [SavingState.Error] 오류 아이콘 표시
 * @param canUndo Undo 가능 여부 — false 시 Undo 버튼 disabled
 * @param canRedo Redo 가능 여부 — false 시 Redo 버튼 disabled
 * @param onUndo Undo 버튼 콜백 — 호출자가 단일 Undo dispatch 로 연결
 * @param onRedo Redo 버튼 콜백 — 호출자가 단일 Redo dispatch 로 연결
 * @param onNavigateUp 뒤로가기 액션 (NavController.popBackStack)
 * @param onPdfExport "PDF로 내보내기" 메뉴 콜백 — 호출자가 SAF `CreateDocument(application/pdf)` launcher 를 트리거하고,
 *   선택기 결과를 메모리의 현재 문서와 함께 SAF 결선 컴포넌트(`SafDocumentTransfers.exportDocumentPdf`)에 넘긴다
 * @param saveFailureMessage [SavingState.Error] 팝업 "에러 전문 보기" 다이얼로그 문면 —
 *   Error 일 때만 host 가 상세 표면 정본 함수(`composeSaveFailureDetail` — 분류 문면 + 진단 코드)로
 *   산출해 내려준다 (null = Error 아님)
 * @param manualSaveEnabled 팝업 "지금 저장" 항목 활성 여부 — host 가 투영 actionable 규칙으로
 *   산출한다 (TARGET_ABSENT·미확정 구간은 false)
 * @param onManualSave 팝업 "지금 저장" 클릭 콜백 — 호출자가 단일 수동 저장 위임으로 연결
 * @param pageFlowAxis 이 문서의 지금 페이지 넘김 방향(유효 축) — 라디오 체크 위치
 * @param defaultPageFlowAxis 앱 기본 방향 — [pageFlowAxis] 와 같으면 "지금 방향을 기본값으로" 비활성
 * @param onPageFlowAxisSelected 선택되지 않은 방향 줄을 눌렀을 때 그 방향으로 — 호출자가 유효 축을 바꾸고 문서별
 *   값으로 저장한다
 * @param onSetPageFlowAxisAsDefault "지금 방향을 기본값으로" 콜백 — 호출자가 앱 기본값으로 저장한다
 * @param rotationSnapEnabled 회전 스냅이 켜져 있는가 — "회전 90° 맞춤" 항목의 체크 표시
 * @param onRotationSnapEnabledChange "회전 90° 맞춤" 을 눌렀을 때 바꿀 값([rotationSnapEnabled] 의 반대)으로 — 호출자가
 *   앱 전역 설정으로 저장한다
 * @param modifier Compose Modifier
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorAppBar(
    displayName: String,
    savingState: SavingState,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onNavigateUp: () -> Unit,
    onPdfExport: () -> Unit,
    saveFailureMessage: String?,
    manualSaveEnabled: Boolean,
    onManualSave: () -> Unit,
    pageFlowAxis: PageFlowAxis,
    defaultPageFlowAxis: PageFlowAxis,
    onPageFlowAxisSelected: (PageFlowAxis) -> Unit,
    onSetPageFlowAxisAsDefault: () -> Unit,
    rotationSnapEnabled: Boolean,
    onRotationSnapEnabledChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var errorDetailMessage by remember { mutableStateOf<String?>(null) }

    TopAppBar(
        title = {
            Text(
                text = displayName,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        navigationIcon = {
            IconButton(onClick = onNavigateUp) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "뒤로가기",
                )
            }
        },
        actions = {
            IconButton(onClick = onUndo, enabled = canUndo) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Undo,
                    contentDescription = "실행 취소",
                )
            }
            IconButton(onClick = onRedo, enabled = canRedo) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Redo,
                    contentDescription = "다시 실행",
                )
            }
            when (savingState) {
                SavingState.Idle -> Unit
                SavingState.Saving -> {
                    Box(
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                }
                is SavingState.Error -> {
                    var errorMenuExpanded by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { errorMenuExpanded = true }) {
                            Icon(
                                imageVector = Icons.Outlined.ErrorOutline,
                                contentDescription = "저장 실패 — 마지막 변경이 저장되지 않았습니다 (옵션 열기)",
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                        DropdownMenu(
                            expanded = errorMenuExpanded,
                            onDismissRequest = { errorMenuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("에러 전문 보기") },
                                onClick = {
                                    errorMenuExpanded = false
                                    errorDetailMessage = saveFailureMessage
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("지금 저장") },
                                enabled = manualSaveEnabled,
                                onClick = {
                                    errorMenuExpanded = false
                                    onManualSave()
                                },
                            )
                        }
                    }
                }
            }
            // overflow ⋮ + DropdownMenu
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = "더보기",
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    PageFlowAxis.entries.forEach { axis ->
                        val selected = axis == pageFlowAxis
                        DropdownMenuItem(
                            text = { Text("페이지 넘김: ${pageFlowAxisLabel(axis)}") },
                            trailingIcon = if (selected) {
                                { Icon(imageVector = Icons.Filled.Check, contentDescription = "선택됨") }
                            } else {
                                null
                            },
                            onClick = {
                                menuExpanded = false
                                if (!selected) onPageFlowAxisSelected(axis)
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("지금 방향을 기본값으로") },
                        enabled = pageFlowAxis != defaultPageFlowAxis,
                        onClick = {
                            menuExpanded = false
                            onSetPageFlowAxisAsDefault()
                        },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("회전 90° 맞춤") },
                        trailingIcon = if (rotationSnapEnabled) {
                            { Icon(imageVector = Icons.Filled.Check, contentDescription = "켜짐") }
                        } else {
                            null
                        },
                        onClick = {
                            menuExpanded = false
                            onRotationSnapEnabledChange(!rotationSnapEnabled)
                        },
                    )
                    HorizontalDivider()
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
                }
            }
        },
        modifier = modifier,
    )

    errorDetailMessage?.let { detail ->
        AlertDialog(
            onDismissRequest = { errorDetailMessage = null },
            title = { Text("저장 실패 상세") },
            text = { Text(detail) },
            confirmButton = {
                TextButton(onClick = { errorDetailMessage = null }) { Text("닫기") }
            },
        )
    }
}

/** 메뉴 문구의 방향 이름 — 상하 · 좌우. */
private fun pageFlowAxisLabel(axis: PageFlowAxis): String = when (axis) {
    PageFlowAxis.VERTICAL -> "상하"
    PageFlowAxis.HORIZONTAL -> "좌우"
}
