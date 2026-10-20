package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowRightAlt
import androidx.compose.material.icons.filled.ChangeHistory
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.FlipToBack
import androidx.compose.material.icons.filled.FlipToFront
import androidx.compose.material.icons.filled.Functions
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PostAdd
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.R
import com.starpiece.docunote.domain.document.OverlayReorder
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.shape.model.FillType
import com.starpiece.docunote.domain.shape.model.LineDash
import com.starpiece.docunote.domain.shape.model.LineStyle
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.presentation.compose.util.rememberSystemPointerCancelLatch
import com.starpiece.docunote.presentation.input.InputMode

/**
 * INSERT 탭 컨텐츠 (도형 도구)
 *
 * DrawTab의 UI 패턴(State Hoisting, Immutable Config, Material 3 컴포넌트)을 따라
 * 도형 타입 선택, 선 색상/두께/패턴, 채우기 설정을 제공합니다. 위쪽에는 페이지 · 이미지 · 수식 넣기 진입이 있습니다.
 *
 * ## UI 섹션:
 * - Section 1: 도형 타입 선택 (FlowRow + ShapeTypeButton, 3x2 그리드)
 * - Section 2: 선 색상 (ColorPaletteSelector — 인라인 프리셋 3색 + 팝업 트리거,
 *   LINE_PALETTE 전체 5색은 팝업 그리드)
 * - Section 3: 선 두께 Slider (1~10pt) — drag 중 emit 없이 로컬 표시만 갱신하고
 *   pointer-up(onValueChangeFinished) 시점에 onShapeStyleChanged 를 1회 emit (시스템 터치
 *   취소로 끝난 drag 는 emit 0 — 끌기 전 두께로 돌아온다)
 * - Section 4: 선 패턴 (SegmentedButton 4개: 실선/파선/점선/혼합)
 * - Section 5: 채우기 (닫힌 도형만: on/off + ColorPaletteSelector — FILL_PALETTE)
 *
 * Section 1 다음, Section 2(또는 Image 테두리 섹션) 앞에는 겹침 층 순서 조정 섹션이 도형·이미지
 * 선택 공통 위치로 놓입니다 — `enabledReorders` 가 `null`(무선택)이면 섹션 자체가 렌더되지
 * 않고, non-null 이면 라벨 없는 아이콘 버튼 4개(맨 앞으로/앞으로/뒤로/맨 뒤로)가 한 줄로
 * 노출됩니다.
 *
 * 도형 타입 선택 시 자동으로 ShapeDrawing 모드로 전환됩니다 (별도 모드 Switch 불필요).
 *
 * ## 패널 전환 (Image 선택 중):
 *
 * `selectedImageStyle != null` (Image 선택 중) 이면 Section 2~5 Shape 스타일 그룹이
 * Image 테두리 섹션(토글/색상/두께 Slider/패턴)으로 전환됩니다 — "패널은 현재 선택
 * 대상의 스타일을 보여준다" 단일 멘탈 모델. 새 페이지 삽입 / 페이지 삭제 / 이미지 삽입 /
 * 수식 넣기 버튼 / Section 1 도형 타입 grid 는 스타일 편집과 직교한 액션·도구 진입이므로 잔존합니다.
 * Image 선택 중 grid 탭 시 ShapeDrawing 진입 → element 선택 해제(ModeSelectionGuard)
 * → 패널 Shape 모드 자연 복귀 — 모드 전이 불변에 기대며 이 전환을 위한 별도 게이트 코드는 없습니다.
 * 모든 Image 테두리 컨트롤의 emit base 는 항상 selectedImageStyle (표시 = base
 * 동일-source) 이며 onImageStyleChanged 단일 콜백 + with* builder 패턴을 따릅니다.
 * 테두리 섹션 아래에는 crop 편집 진입/종료를 토글하는 '자르기' 버튼이 위치합니다
 * (onEnterCrop / onCommitCrop 결선, cropActive 로 활성 표시).
 *
 * ## Recomposition 최적화:
 * - ToolbarPanel에서 currentInputMode 직접 수신 (타입 안전성)
 * - ShapeType/ShapeStyle은 각각 개별 파라미터로 수신 (불필요한 recomposition 방지)
 *
 * ## 조건부 UI:
 * - 채우기 섹션: ShapeType.isClosed == true인 경우에만 표시 (RECTANGLE, ELLIPSE, POLYGON, TEXT_BOX)
 * - 채우기 색상: FillType.SOLID 선택 시에만 표시
 *
 * @param currentInputMode 현재 입력 모드 (TextInput/ShapeDrawing)
 * @param selectedShapeType effective 도형 타입 — 도형 선택 중이면 선택 element 의
 *   shapeType, 비선택이면 다음-그리기 도구 타입 (도형 타입 grid selected 강조 비교 —
 *   ShapeDrawing 모드 1차 게이트 하 — 와 채우기 섹션 노출 조건 isClosed 판정에 사용)
 * @param currentShapeStyle effective 도형 스타일 (선 + 채우기) — 도형 선택 중이면 선택
 *   element 의 style, 비선택이면 다음-그리기 기본 스타일. 표시값이자 모든 조작의
 *   with* builder base (표시 = base 동일-source)
 * @param onShapeTypeChanged 도형 타입 변경 콜백
 * @param onShapeStyleChanged 도형 스타일 변경 콜백
 * @param selectedImageStyle 선택 Image 의 스타일 — non-null 이면 Image 선택 중으로
 *   패널이 Image 테두리 섹션으로 전환 (표시값 + with* builder base 동일-source),
 *   null 이면 Image 비선택 (Shape 스타일 그룹 표시)
 * @param onImageStyleChanged Image 스타일 변경 콜백
 * @param cropActive 선택 Image 가 crop 편집 mode 인지 여부 — true 면 crop 토글이 활성 표시로
 *   전환되고 재탭이 [onCommitCrop] (종료) 로, false 면 [onEnterCrop] (진입) 으로 결선된다
 * @param onEnterCrop crop 편집 진입 콜백 (crop 토글 off→on)
 * @param onCommitCrop crop 편집 종료·커밋 콜백 (crop 토글 on→off)
 * @param onImageInsertRequested 이미지 삽입 요청 콜백 (SAF 갤러리 열기)
 * @param onFormulaInsertRequested "수식 넣기" 요청 콜백 — 호출자가 수식 편집 패널을 연다(수식 하나만 고른 상태면 그 수식의
 *   재편집 — ADR-0289)
 * @param onPageInsertRequested 새 페이지 삽입 요청 콜백 (사이드바 하이라이트 페이지의 소유
 *   PermanentPage chain 뒤에 삽입)
 * @param onPageDeleteRequested 페이지 삭제 요청 콜백 (사이드바 하이라이트 페이지 파괴적 삭제 — 참고: editor Spec §8.7.1) — [canDeleteCurrentPage]
 *   가 false 면 버튼이 비활성화되어 클릭이 발화하지 않는다. 파괴될 콘텐츠 유무에 따른 확인
 *   다이얼로그 게이팅은 호출자(EditorScreen) 책임이다 — 본 콜백은 항상 삭제 트리거 자체다
 * @param canDeleteCurrentPage 페이지 삭제 버튼 활성 여부 — 문서에 2개 이상의 page 가 남아있는지
 *   (VM 파생 상태, `DocumentLookups.canDeletePage()` 위임)
 * @param enabledReorders 선택 도형/이미지가 겹침 층 안에서 지금 받을 수 있는 [OverlayReorder]
 *   집합 — `null` 이면 "순서" 섹션 자체가 노출되지 않는다(선택 인지 섹션의 선례, 이미지 테두리
 *   섹션과 같은 형태). non-null 이면 각 방향 버튼의 `enabled` 는 그 [OverlayReorder] 의
 *   [Set.contains] 여부다(crop 세션 중에는 호출부가 빈 집합을 내려보내 전 버튼 비활성).
 * @param onReorder 순서 조정 버튼 tap 콜백 — 선택된 [OverlayReorder] 전달
 * @param onFocusClaimChanged 색상 팔레트 모달 창이 열린 동안의 양보(claim) 신호 — 필수
 *   파라미터(기본값 없음, editor Spec §18.2 [계약]). [ToolbarPanel] 이 그대로 중계한다.
 * @param recentColors 앱 전역 최근 사용 색 목록 (RGB, 최신 우선) — 선 색상·채우기 색상·
 *   [ImageBorderSection] 테두리 색상 [ColorPaletteSelector] 로 그대로 관통한다. 기본값
 *   (`emptyList()`)은 이 탭을 단독 호스팅하는 계약 테스트가 배선 없이도 동작하게 한다
 * @param onRecentColorUsed 최근 행 탭 또는 커스텀 색 편집 팝업 닫힘 시 기록할 RGB 콜백 — 위
 *   [ColorPaletteSelector] 3곳으로 그대로 관통한다. 기본값(`{}`)은 단독 호스팅 계약 테스트가
 *   배선 없이도 동작하게 한다
 * @param documentColorSnapshotProvider 색상 팔레트 스포이드용 효과 없는 문서 그림 provider —
 *   편집 화면이 편집 캔버스에서 받아 내린 것을 팔레트까지 그대로 관통한다. null 이면 팔레트에
 *   "스포이드" 항목이 뜨지 않는다
 * @param modifier Modifier
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun InsertTab(
    currentInputMode: InputMode,
    selectedShapeType: ShapeType,
    currentShapeStyle: ShapeStyle,
    onShapeTypeChanged: (ShapeType) -> Unit,
    onShapeStyleChanged: (ShapeStyle) -> Unit,
    selectedImageStyle: ImageStyle? = null,
    onImageStyleChanged: (ImageStyle) -> Unit = {},
    cropActive: Boolean = false,
    onEnterCrop: () -> Unit = {},
    onCommitCrop: () -> Unit = {},
    onImageInsertRequested: () -> Unit = {},
    onFormulaInsertRequested: () -> Unit = {},
    onPageInsertRequested: () -> Unit = {},
    onPageDeleteRequested: () -> Unit = {},
    canDeleteCurrentPage: Boolean = false,
    enabledReorders: Set<OverlayReorder>? = null,
    onReorder: (OverlayReorder) -> Unit = {},
    onFocusClaimChanged: (Boolean) -> Unit,
    recentColors: List<Int> = emptyList(),
    onRecentColorUsed: (Int) -> Unit = {},
    documentColorSnapshotProvider: (suspend () -> DocumentColorSnapshot?)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .padding(ToolbarDimens.PanelContentPadding)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ===== 페이지 관리 섹션 =====
        Text(
            text = "페이지",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // ===== 새 페이지 삽입 — 항상 활성, 대상 해상 부담 없음 =====
        OutlinedButton(
            onClick = onPageInsertRequested,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Filled.PostAdd,
                contentDescription = "새 페이지 삽입",
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("새 페이지 삽입")
        }

        // ===== 페이지 삭제 (파괴적 삭제, 확인 다이얼로그 게이팅은 호출자 책임) =====
        OutlinedButton(
            onClick = onPageDeleteRequested,
            enabled = canDeleteCurrentPage,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Filled.DeleteForever,
                contentDescription = "페이지 삭제",
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("페이지 삭제")
        }

        HorizontalDivider()

        // ===== 이미지 삽입 섹션 =====
        Text(
            text = "이미지",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        OutlinedButton(
            onClick = onImageInsertRequested,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Default.Image,
                contentDescription = "이미지 삽입",
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("갤러리에서 선택")
        }

        // ===== 구분선 =====
        HorizontalDivider()

        // ===== 수식 섹션 — 편집 위치에 수식 편집 패널을 연다 =====
        Text(
            text = "수식",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        OutlinedButton(
            onClick = onFormulaInsertRequested,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Filled.Functions,
                contentDescription = "수식 넣기",
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("수식 넣기")
        }

        HorizontalDivider()

        // ===== Section 1: 도형 타입 선택 (FlowRow 3x2 그리드) =====
        Text(
            text = "도형 타입",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        FlowRow(
            maxItemsInEachRow = 3,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            // 단일-선택 라디오 그룹 컨테이너 — TalkBack 그룹 컨텍스트("N개 중 M번째") 안내
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup()
        ) {
            ShapeType.entries.forEach { type ->
                ShapeTypeButton(
                    shapeType = type,
                    // ShapeDrawing 모드가 1차 게이트 — selectedShapeType 이 effective 값
                    //   (선택 element 타입) 이어도 grid 강조에 새지 않는다. element 선택은
                    //   TextInput 모드에서만 성립하는 불변 (ShapeDrawing 진입 시
                    //   ModeSelectionGuard deselect) 에 의존한다.
                    selected = currentInputMode == InputMode.ShapeDrawing && selectedShapeType == type,
                    onClick = { onShapeTypeChanged(type) }
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // ===== 겹침 층 순서 조정 섹션 (순서 조정의 주 진입점 — 도형·이미지 선택 시에만 노출) =====
        // 도형·이미지 선택 공통 위치 — 도형 타입 grid 다음, 선택 스타일 블록(이미지 테두리 /
        // 도형 스타일) 앞. enabledReorders 가 null 이면(무선택) 이 섹션 자체가 렌더되지 않는다.
        if (enabledReorders != null) {
            HorizontalDivider()

            Text(
                text = stringResource(id = R.string.insert_section_order),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                OverlayReorderButton(
                    icon = Icons.Filled.FlipToFront,
                    contentDescription = stringResource(id = R.string.menu_bring_to_front),
                    enabled = OverlayReorder.TO_FRONT in enabledReorders,
                    onClick = { onReorder(OverlayReorder.TO_FRONT) }
                )
                OverlayReorderButton(
                    icon = Icons.Filled.KeyboardArrowUp,
                    contentDescription = stringResource(id = R.string.menu_bring_forward),
                    enabled = OverlayReorder.FORWARD in enabledReorders,
                    onClick = { onReorder(OverlayReorder.FORWARD) }
                )
                OverlayReorderButton(
                    icon = Icons.Filled.KeyboardArrowDown,
                    contentDescription = stringResource(id = R.string.menu_send_backward),
                    enabled = OverlayReorder.BACKWARD in enabledReorders,
                    onClick = { onReorder(OverlayReorder.BACKWARD) }
                )
                OverlayReorderButton(
                    icon = Icons.Filled.FlipToBack,
                    contentDescription = stringResource(id = R.string.menu_send_to_back),
                    enabled = OverlayReorder.TO_BACK in enabledReorders,
                    onClick = { onReorder(OverlayReorder.TO_BACK) }
                )
            }
        }

        if (selectedImageStyle != null) {
            // ===== Image 테두리 섹션 (Image 선택 중 — Shape 스타일 그룹 대체) =====
            ImageBorderSection(
                selectedImageStyle = selectedImageStyle,
                onImageStyleChanged = onImageStyleChanged,
                onFocusClaimChanged = onFocusClaimChanged,
                recentColors = recentColors,
                onRecentColorUsed = onRecentColorUsed,
                documentColorSnapshotProvider = documentColorSnapshotProvider,
            )

            // ===== 자르기 (crop) 토글 =====
            // 테두리 섹션 아래 crop 편집 진입 토글. off→on 은 crop 편집 진입([onEnterCrop]),
            // on→off 는 종료·커밋([onCommitCrop]) 이다 — 별도 완료 버튼 없이 토글 자체가 종료
            // 트리거 (deselect / 타 element select 와 함께 crop 세션을 커밋한다). 활성 상태는
            // FilledTonalButton (강조) / 비활성은 OutlinedButton 으로 구분한다. 라벨은 "자르기"
            // 로 고정해 상태와 무관하게 동일 target 을 유지한다 (별도 섹션 헤더 없이 버튼 라벨이
            // 곧 섹션 식별자).
            Spacer(modifier = Modifier.height(4.dp))
            val onCropToggle = { if (cropActive) onCommitCrop() else onEnterCrop() }
            if (cropActive) {
                FilledTonalButton(
                    onClick = onCropToggle,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    CropToggleContent()
                }
            } else {
                OutlinedButton(
                    onClick = onCropToggle,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    CropToggleContent()
                }
            }
        } else {
            // ===== Section 2: 선 색상 =====
            Text(
                text = "선 색상",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            ColorPaletteSelector(
                palette = ShapeColors.LINE_PALETTE,
                currentColor = currentShapeStyle.lineStyle.color,
                onColorSelected = { color ->
                    onShapeStyleChanged(currentShapeStyle.withLineColor(color))
                },
                surfaceTag = "lineColor",
                onFocusClaimChanged = onFocusClaimChanged,
                recentColors = recentColors,
                onRecentColorUsed = onRecentColorUsed,
                documentColorSnapshotProvider = documentColorSnapshotProvider,
            )

            // ===== Section 3: 선 두께 Slider — drag-로컬 state, commit-시점 emit =====
            // drag 중에는 emit 0 (thumb/pt 라벨만 로컬 갱신), onValueChangeFinished(pointer-up)
            // 에서 onShapeStyleChanged 를 정확히 1회 emit 한다 — 손을 떼어 끝난 drag 1회 = 명령 1회.
            // 이산 조작(선 색/패턴/채우기)은 현행대로 매 변경 즉시 1 emit.
            //   currentShapeStyle 을 remember key 로 사용: 외부 base 가 바뀌면(선택 해제/전환,
            //   외부 스타일 변경) 진행 중 drag 를 자동 폐기한다 — commit↔deselect race 가드 (stale
            //   drag 의 late commit 드롭). UI-ephemeral 상태로 stateless presenter 계약의 '명령
            //   상태'가 아니다 (TextField 내부 조성 상태와 동급).
            //   잔존 corner: base 변경 전후의 ShapeStyle 이 내용 동일(data class 구조적 equality)
            //   이면 key 가 바뀌지 않아 drag 가 드롭되지 않는다 — 귀결이 패널 표시 값과 일관된
            //   대상 적용이라 수용한다.
            //   Image 선택으로 패널이 전환되면 본 섹션이 composition 에서 떠나며 진행 중
            //   drag state 도 함께 소멸한다 — 전환 시 잔존 drag 없음.
            var draggingWidth by remember(currentShapeStyle) { mutableStateOf<Float?>(null) }
            val displayedWidth = draggingWidth ?: currentShapeStyle.lineStyle.width
            // 시스템 터치 취소로 끝난 끌기는 커밋하지 않는다 — Slider 는 취소에서도 onValueChangeFinished 를
            //   부르므로 바깥 래치가 취소를 먼저 관찰한다.
            val widthCancelLatch = rememberSystemPointerCancelLatch()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "선 두께",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = widthLabel(displayedWidth),  // drag 중 실시간 시각 피드백
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Slider(
                value = displayedWidth,
                onValueChange = { newWidth -> draggingWidth = newWidth },  // 로컬만 — emit 0
                onValueChangeFinished = {
                    if (!widthCancelLatch.takeCancelled()) {
                        draggingWidth?.let { width ->
                            onShapeStyleChanged(currentShapeStyle.withLineWidth(snappedWidth(width)))  // commit 1회
                        }
                    }
                    draggingWidth = null  // 시스템 취소면 커밋 없이 끌기 전 두께로
                },
                valueRange = 1f..10f,
                steps = 8,  // 1, 2, 3, ..., 9, 10 (8개 중간점)
                modifier = widthCancelLatch.modifier.fillMaxWidth()
            )

            // ===== Section 4: 선 패턴 (SegmentedButton) =====
            Text(
                text = "선 패턴",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            SingleChoiceSegmentedButtonRow(
                modifier = Modifier.fillMaxWidth()
            ) {
                val dashEntries = LineDash.entries
                dashEntries.forEachIndexed { index, dash ->
                    SegmentedButton(
                        selected = currentShapeStyle.lineStyle.dashPattern == dash,
                        onClick = {
                            onShapeStyleChanged(currentShapeStyle.withDashPattern(dash))
                        },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = dashEntries.size
                        )
                    ) {
                        Text(
                            text = dash.displayName(),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }

            // ===== Section 5: 채우기 (닫힌 도형만) =====
            if (selectedShapeType.isClosed) {
                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = "채우기",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // 채우기 타입: 없음 / 단색
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SegmentedButton(
                        selected = currentShapeStyle.fillStyle.type == FillType.NONE,
                        onClick = {
                            onShapeStyleChanged(currentShapeStyle.withFillType(FillType.NONE))
                        },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                    ) {
                        Text("없음")
                    }
                    SegmentedButton(
                        selected = currentShapeStyle.fillStyle.type == FillType.SOLID,
                        onClick = {
                            onShapeStyleChanged(currentShapeStyle.withFillType(FillType.SOLID))
                        },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                    ) {
                        Text("단색")
                    }
                }

                // 채우기 색상 팔레트 (SOLID 선택 시만 표시)
                if (currentShapeStyle.fillStyle.type == FillType.SOLID) {
                    Spacer(modifier = Modifier.height(4.dp))

                    ColorPaletteSelector(
                        palette = ShapeColors.FILL_PALETTE,
                        currentColor = currentShapeStyle.fillStyle.color,
                        onColorSelected = { color ->
                            onShapeStyleChanged(currentShapeStyle.withFillColor(color))
                        },
                        surfaceTag = "fillColor",
                        onFocusClaimChanged = onFocusClaimChanged,
                        recentColors = recentColors,
                        onRecentColorUsed = onRecentColorUsed,
                        documentColorSnapshotProvider = documentColorSnapshotProvider,
                    )
                }
            }
        }
    }
}

// ===== Image 테두리 섹션 =====

/**
 * Image 선택 중 표시되는 테두리 편집 섹션 (토글 + 색상 + 두께 Slider + 패턴 4그룹)
 *
 * Shape 선 스타일 그룹과 동형의 구성으로, 모든 emit 은 [onImageStyleChanged] 단일 콜백
 * + [ImageStyle] with* builder base 패턴을 따릅니다. emit base 는 항상
 * [selectedImageStyle] (표시 = base 동일-source).
 *
 * - **토글**: 없음 → `withBorder(null)`, 있음 → 기존 테두리 보존 (`border ?: LineStyle()`,
 *   off 상태에서 검정 2pt 실선 기본 활성). 있음 재탭의 내용-동일 emit 은 ViewModel
 *   mutator 의 dirty-guard 가 차단합니다 — 재탭으로 기존 테두리가 초기화되지 않습니다.
 * - **색상**: [ShapeColors.LINE_PALETTE] 5색 재사용 — 전부 불투명(0xFF alpha).
 *   테두리 색상 UI 는 alpha 채널을 노출하지 않습니다 (반투명 border 파일은
 *   렌더러가 color 를 그대로 적용하므로 정상 표시).
 * - **두께 Slider**: drag 중 emit 0 (로컬 표시만), onValueChangeFinished 시점 1회 commit.
 *   시스템 터치 취소로 끝난 drag 는 commit 없이 끌기 전 두께로 돌아온다.
 *   `remember(selectedImageStyle)` key 로 외부 base 변경 시 진행 중 drag 자동 폐기
 *   (stale drag 의 late commit 드롭). 선택 해제로 섹션이 composition 에서 떠나면
 *   drag state 도 함께 소멸합니다.
 * - **패턴**: [LineDash.entries] SegmentedButton (Shape 선 패턴 displayName 재사용).
 *
 * 색상/두께/패턴 컨트롤은 테두리 있음(border non-null) 상태에서만 표시됩니다.
 *
 * @param selectedImageStyle 선택 Image 의 스타일 (표시값 + with* builder base)
 * @param onImageStyleChanged Image 스타일 변경 콜백
 * @param onFocusClaimChanged 테두리 색상 팔레트 모달 창이 열린 동안의 양보(claim) 신호 —
 *   [InsertTab] 파라미터 단순 중계
 * @param recentColors 앱 전역 최근 사용 색 목록 (RGB, 최신 우선) — 테두리 색상
 *   [ColorPaletteSelector] 로 그대로 관통한다. [InsertTab] 파라미터 단순 중계
 * @param onRecentColorUsed 최근 행 탭 또는 커스텀 색 편집 팝업 닫힘 시 기록할 RGB 콜백 —
 *   [InsertTab] 파라미터 단순 중계
 * @param documentColorSnapshotProvider 색상 팔레트 스포이드용 효과 없는 문서 그림 provider —
 *   편집 화면이 편집 캔버스에서 받아 내린 것을 팔레트까지 그대로 관통한다. null 이면 팔레트에
 *   "스포이드" 항목이 뜨지 않는다
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ImageBorderSection(
    selectedImageStyle: ImageStyle,
    onImageStyleChanged: (ImageStyle) -> Unit,
    onFocusClaimChanged: (Boolean) -> Unit,
    recentColors: List<Int>,
    onRecentColorUsed: (Int) -> Unit,
    documentColorSnapshotProvider: (suspend () -> DocumentColorSnapshot?)?,
) {
    // ===== 테두리 토글 (없음 / 있음) =====
    Text(
        text = "테두리",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    SingleChoiceSegmentedButtonRow(
        modifier = Modifier.fillMaxWidth()
    ) {
        SegmentedButton(
            selected = selectedImageStyle.border == null,
            onClick = {
                onImageStyleChanged(selectedImageStyle.withBorder(null))
            },
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
        ) {
            Text("없음")
        }
        SegmentedButton(
            selected = selectedImageStyle.border != null,
            onClick = {
                // off 상태에서만 기본 LineStyle(검정 2pt 실선) 활성 — on 재탭은 기존
                // 테두리를 보존한 내용-동일 emit (ViewModel dirty-guard 가 차단)
                onImageStyleChanged(
                    selectedImageStyle.withBorder(selectedImageStyle.border ?: LineStyle())
                )
            },
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
        ) {
            Text("있음")
        }
    }

    // 이하 컨트롤은 테두리 있음 상태에서만 표시 (FillType.SOLID 시 팔레트 표시 선례 동형)
    val borderLine = selectedImageStyle.border
    if (borderLine != null) {
        // ===== 테두리 색상 =====
        Text(
            text = "테두리 색상",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        ColorPaletteSelector(
            palette = ShapeColors.LINE_PALETTE,
            currentColor = borderLine.color,
            onColorSelected = { color ->
                onImageStyleChanged(selectedImageStyle.withBorderColor(color))
            },
            surfaceTag = "imageBorderColor",
            onFocusClaimChanged = onFocusClaimChanged,
            recentColors = recentColors,
            onRecentColorUsed = onRecentColorUsed,
            documentColorSnapshotProvider = documentColorSnapshotProvider,
        )

        // ===== 테두리 두께 Slider — drag-로컬 state, commit-시점 emit =====
        // Shape 선 두께 Slider 와 동형: drag 중 emit 0, 손을 떼어 끝난 drag 의 onValueChangeFinished 에서 1회 commit.
        //   selectedImageStyle 을 remember key 로 사용 — 외부 base 변경(선택 해제/전환,
        //   외부 스타일 변경 — ImageStyle data class equality 기준) 시 진행 중 drag 자동 폐기.
        var draggingBorderWidth by remember(selectedImageStyle) { mutableStateOf<Float?>(null) }
        val displayedBorderWidth = draggingBorderWidth ?: borderLine.width
        // 시스템 터치 취소로 끝난 끌기는 커밋하지 않는다(선 두께 Slider 와 같은 래치).
        val borderWidthCancelLatch = rememberSystemPointerCancelLatch()

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "테두리 두께",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = widthLabel(displayedBorderWidth),  // drag 중 실시간 시각 피드백
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Slider(
            value = displayedBorderWidth,
            onValueChange = { newWidth -> draggingBorderWidth = newWidth },  // 로컬만 — emit 0
            onValueChangeFinished = {
                if (!borderWidthCancelLatch.takeCancelled()) {
                    draggingBorderWidth?.let { width ->
                        onImageStyleChanged(selectedImageStyle.withBorderWidth(snappedWidth(width)))  // commit 1회
                    }
                }
                draggingBorderWidth = null  // 시스템 취소면 커밋 없이 끌기 전 두께로
            },
            valueRange = 1f..10f,
            steps = 8,  // 1, 2, 3, ..., 9, 10 (8개 중간점)
            modifier = borderWidthCancelLatch.modifier.fillMaxWidth()
        )

        // ===== 테두리 패턴 (SegmentedButton) =====
        Text(
            text = "테두리 패턴",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        SingleChoiceSegmentedButtonRow(
            modifier = Modifier.fillMaxWidth()
        ) {
            val dashEntries = LineDash.entries
            dashEntries.forEachIndexed { index, dash ->
                SegmentedButton(
                    selected = borderLine.dashPattern == dash,
                    onClick = {
                        onImageStyleChanged(selectedImageStyle.withBorderDash(dash))
                    },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = dashEntries.size
                    )
                ) {
                    Text(
                        text = dash.displayName(),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
    }
}

/**
 * 겹침 층 순서 조정 버튼 — 라벨 없는 아이콘 버튼(48dp), [contentDescription] 이 접근성 라벨을
 * 대신한다. [InsertTab] "순서" 섹션 내부 전용.
 *
 * @param enabled false 면 흐리게 표시되고 tap 이 무시된다([IconButton] 의 `enabled` 가 클릭
 *   처리를 차단). 대상이 그 방향으로 더 옮길 곳이 없으면(겹침 층 경계) 호출부가 `false` 를
 *   내려보낸다.
 */
@Composable
private fun OverlayReorderButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(48.dp)
    ) {
        Icon(imageVector = icon, contentDescription = contentDescription)
    }
}

/**
 * crop 토글 버튼의 아이콘 + 라벨 내용 (활성 FilledTonalButton / 비활성 OutlinedButton 공용).
 *
 * 라벨을 "자르기" 로 고정해 활성 상태와 무관하게 동일 노드 target 을 유지한다 — 활성 여부는
 * 컨테이너 버튼 스타일 (강조 vs 외곽선) 로만 구분한다.
 */
@Composable
private fun CropToggleContent() {
    Icon(
        imageVector = Icons.Filled.Crop,
        contentDescription = "이미지 자르기",
        modifier = Modifier.size(20.dp)
    )
    Spacer(modifier = Modifier.width(8.dp))
    Text("자르기")
}

// ===== 도형 타입 버튼 컴포넌트 =====

/**
 * 도형 타입에 대응하는 Material Icon을 반환합니다.
 *
 * Material Icons Extended 의존성을 사용합니다.
 * (build.gradle.kts: implementation("androidx.compose.material:material-icons-extended"))
 *
 * @return 도형 타입에 해당하는 ImageVector
 */
private fun ShapeType.icon(): ImageVector = when (this) {
    ShapeType.LINE -> Icons.Default.HorizontalRule
    ShapeType.RECTANGLE -> Icons.Default.CropSquare
    ShapeType.ELLIPSE -> Icons.Default.Circle
    ShapeType.ARROW -> Icons.AutoMirrored.Filled.ArrowRightAlt
    ShapeType.POLYGON -> Icons.Default.ChangeHistory
    ShapeType.TEXT_BOX -> Icons.Default.TextFields
}

/**
 * 도형 타입의 한글 표시 이름을 반환합니다.
 *
 * @return 한글 도형 이름
 */
private fun ShapeType.displayLabel(): String = when (this) {
    ShapeType.LINE -> "직선"
    ShapeType.RECTANGLE -> "사각형"
    ShapeType.ELLIPSE -> "타원"
    ShapeType.ARROW -> "화살표"
    ShapeType.POLYGON -> "다각형"
    ShapeType.TEXT_BOX -> "텍스트"
}

/**
 * 도형 타입 선택 버튼
 *
 * FlowRow 그리드에 배치되는 아이콘 + 텍스트 버튼입니다.
 * 선택 상태에 따라 배경색과 테두리가 변경됩니다.
 *
 * **시각적 특성**:
 * - 선택: PrimaryContainer 배경 + onPrimaryContainer 텍스트/아이콘 + Primary 테두리(2dp)
 * - 비선택: Surface 배경 + onSurface 텍스트/아이콘 + outline 테두리(1dp)
 * - 크기: 아이콘 20dp + 텍스트, 패딩 포함
 * - RoundedCorner (MaterialTheme.shapes.small)
 *
 * **접근성/semantics**: [selectable] (role = [Role.RadioButton] — 단일 선택 grid) 로
 * selected semantics 를 노출합니다 — 접근성 서비스와 UI 테스트가 선택 상태를 시각 차이
 * 없이 식별할 수 있습니다.
 *
 * @param shapeType 도형 타입
 * @param selected 선택 상태
 * @param onClick 클릭 콜백
 * @param modifier Modifier
 */
@Composable
private fun ShapeTypeButton(
    shapeType: ShapeType,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val backgroundColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outline
    }
    val borderWidth = if (selected) 2.dp else 1.dp

    val shape = MaterialTheme.shapes.small  // RoundedCorner 4dp

    Column(
        modifier = modifier
            .clip(shape)
            .background(backgroundColor, shape)
            .border(borderWidth, borderColor, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(
            imageVector = shapeType.icon(),
            contentDescription = shapeType.displayLabel(),
            tint = contentColor,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = shapeType.displayLabel(),
            style = MaterialTheme.typography.labelSmall,
            color = contentColor
        )
    }
}

/**
 * LineDash의 한글 표시 이름을 반환합니다.
 *
 * InsertTab의 선 패턴 SegmentedButton에서 사용됩니다.
 *
 * @return 한글 패턴 이름
 */
private fun LineDash.displayName(): String = when (this) {
    LineDash.SOLID -> "실선"
    LineDash.DASH -> "파선"
    LineDash.DOT -> "점선"
    LineDash.DASH_DOT -> "혼합"
}

// ===== Previews =====

/**
 * Preview 1: ShapeDrawing 모드, RECTANGLE 선택 (기본 상태)
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Preview(showBackground = true, widthDp = 240, heightDp = 700)
@Composable
fun InsertTabRectanglePreview() {
    DocunoteTheme {
        InsertTab(
            currentInputMode = InputMode.ShapeDrawing,
            selectedShapeType = ShapeType.RECTANGLE,
            currentShapeStyle = ShapeStyle.DEFAULT,
            onShapeTypeChanged = {},
            onShapeStyleChanged = {},
            onFocusClaimChanged = {}
        )
    }
}

/**
 * Preview 2: TextInput 모드, LINE 선택 (도형 모드 비활성)
 *
 * 모드 스위치 OFF 상태. LINE은 isClosed=false이므로 채우기 섹션 숨김.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Preview(showBackground = true, widthDp = 240, heightDp = 700)
@Composable
fun InsertTabLinePreview() {
    DocunoteTheme {
        InsertTab(
            currentInputMode = InputMode.TextInput,
            selectedShapeType = ShapeType.LINE,
            currentShapeStyle = ShapeStyle.DEFAULT.withLineColor(ShapeColors.BLUE).withLineWidth(3f),
            onShapeTypeChanged = {},
            onShapeStyleChanged = {},
            onFocusClaimChanged = {}
        )
    }
}

/**
 * Preview 3: ELLIPSE 선택, 단색 채우기 활성 (연한 빨강)
 *
 * 닫힌 도형이므로 채우기 섹션 표시. SOLID 선택 시 채우기 색상 팔레트 표시.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Preview(showBackground = true, widthDp = 240, heightDp = 750)
@Composable
fun InsertTabEllipseFillPreview() {
    DocunoteTheme {
        InsertTab(
            currentInputMode = InputMode.ShapeDrawing,
            selectedShapeType = ShapeType.ELLIPSE,
            currentShapeStyle = ShapeStyle.DEFAULT
                .withLineColor(ShapeColors.RED)
                .withLineWidth(4f)
                .withDashPattern(LineDash.DASH)
                .withFillColor(0xFFFFCDD2.toInt()),  // 연한 빨강
            onShapeTypeChanged = {},
            onShapeStyleChanged = {},
            onFocusClaimChanged = {}
        )
    }
}

/**
 * Preview 4: ARROW 선택, 파선 패턴
 *
 * isClosed=false이므로 채우기 섹션 숨김.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Preview(showBackground = true, widthDp = 240, heightDp = 700)
@Composable
fun InsertTabArrowDashPreview() {
    DocunoteTheme {
        InsertTab(
            currentInputMode = InputMode.ShapeDrawing,
            selectedShapeType = ShapeType.ARROW,
            currentShapeStyle = ShapeStyle.DEFAULT
                .withLineColor(ShapeColors.GREEN)
                .withLineWidth(5f)
                .withDashPattern(LineDash.DASH_DOT),
            onShapeTypeChanged = {},
            onShapeStyleChanged = {},
            onFocusClaimChanged = {}
        )
    }
}

/**
 * Preview 5: Dark Theme, POLYGON 선택, 채우기 없음
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Preview(showBackground = true, widthDp = 240, heightDp = 700)
@Composable
fun InsertTabDarkPreview() {
    DocunoteTheme(darkTheme = true) {
        InsertTab(
            currentInputMode = InputMode.ShapeDrawing,
            selectedShapeType = ShapeType.POLYGON,
            currentShapeStyle = ShapeStyle.DEFAULT.withLineColor(ShapeColors.ORANGE).withLineWidth(6f),
            onShapeTypeChanged = {},
            onShapeStyleChanged = {},
            onFocusClaimChanged = {}
        )
    }
}

/**
 * Preview 6: TEXT_BOX 선택, 단색 채우기 (흰색)
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Preview(showBackground = true, widthDp = 240, heightDp = 750)
@Composable
fun InsertTabTextBoxFillPreview() {
    DocunoteTheme {
        InsertTab(
            currentInputMode = InputMode.ShapeDrawing,
            selectedShapeType = ShapeType.TEXT_BOX,
            currentShapeStyle = ShapeStyle.DEFAULT
                .withLineColor(ShapeColors.BLACK)
                .withLineWidth(2f)
                .withFillColor(0xFFFFFFFF.toInt()),  // 흰색
            onShapeTypeChanged = {},
            onShapeStyleChanged = {},
            onFocusClaimChanged = {}
        )
    }
}

/**
 * Preview 7: Image 선택 중 — 패널이 Image 테두리 섹션으로 전환
 *
 * selectedImageStyle non-null (빨강 파선 3pt 테두리). Shape 스타일 그룹 대신
 * 테두리 토글/색상/두께/패턴 4그룹이 표시되고, 새 페이지 삽입/이미지 삽입/도형
 * 타입 grid 는 잔존한다.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Preview(showBackground = true, widthDp = 240, heightDp = 750)
@Composable
fun InsertTabImageSelectedPreview() {
    DocunoteTheme {
        InsertTab(
            currentInputMode = InputMode.TextInput,
            selectedShapeType = ShapeType.RECTANGLE,
            currentShapeStyle = ShapeStyle.DEFAULT,
            onShapeTypeChanged = {},
            onShapeStyleChanged = {},
            selectedImageStyle = ImageStyle(
                border = LineStyle(
                    color = ShapeColors.RED,
                    width = 3f,
                    dashPattern = LineDash.DASH
                )
            ),
            onImageStyleChanged = {},
            onFocusClaimChanged = {}
        )
    }
}
