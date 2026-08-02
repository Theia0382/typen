package com.starpiece.docunote.presentation.compose.preview

/**
 * 계측 대상 행의 세로 방향 성장 계급 — [DesignPreviewGeometryReference] 가 fs 별 행 높이를
 * 산출하는 산식 분기를 결정한다.
 *
 * `A`(텍스트-랩 성장, [ChromeFontScaleLineCounts] 표 소비 — 등재 행)와 `B`(min-height 클램프,
 * 표 불요 — 항상 1줄 전제)는 [DesignPreviewGeometryReference] 관점에서 동일한 성장 산식(클램프
 * 하한 대비 텍스트 슬롯 높이)을 쓴다 — 둘의 차이는 [RowTextSlot.lcRef] 유무(등재 여부)로만
 * 갈리고, 성장 계급 값 자체가 산식을 바꾸지 않는다. `C`/`D`(고정 — 구분선·스와치·아이콘 버튼
 * 등)는 fs 와 무관하게 emit 시점 값을 그대로 유지한다. [isGrowing] 이 이 이분법을 노출한다.
 *
 * # invariant — A/B 구분은 텍스트 슬롯의 lcRef 유무로만 결정된다
 *
 * `A` ⇔ 텍스트 슬롯 중 [RowTextSlot.lcRef] 를 보유한 슬롯이 하나 이상 있다(census 등재 행).
 * `B` ⇔ 텍스트 슬롯을 보유하되 전 슬롯이 `lcRef == null` 이다(census 비대상, 항상 1줄 전제).
 * [forTexts] 가 이 invariant 의 유도 지점이다 — 다만 lcRef 가 구조적으로 없는 일부 호출부는
 * `B` 를 직접 지정하므로, 실 배선이 invariant 를 지키는지는 census 전수 계약 게이트
 * (`RowRecorderGeometryReferenceTest` — lcRef 보유 ⟺ A)가 방어한다(손전사 회귀 검출).
 */
enum class RowGrowthClass {
    A, B, C, D;

    /** 이 행이 [DesignPreviewGeometryReference] 의 fs-파라메트릭 높이 산식 대상인지. */
    val isGrowing: Boolean get() = this == A || this == B

    companion object {
        /**
         * [texts] 중 [RowTextSlot.lcRef] 보유 슬롯이 하나라도 있으면 [A], 텍스트 슬롯은 있되
         * 전부 `lcRef == null` 이면 [B] — A/B invariant 의 유일한 유도 지점(SSoT).
         *
         * @throws IllegalArgumentException [texts] 가 비어있을 때 — 성장 계급은 텍스트 슬롯을
         * 전제하므로(고정 행은 [C]/[D] 를 호출부가 직접 고른다), 빈 목록으로 이 함수를 부르는
         * 것은 호출부 오류다
         */
        fun forTexts(texts: List<RowTextSlot>): RowGrowthClass {
            require(texts.isNotEmpty()) { "forTexts 는 텍스트 슬롯이 있는 성장 행 전용이다 — 빈 목록으로 호출됨" }
            return if (texts.any { it.lcRef != null }) A else B
        }
    }
}

/** 행의 텍스트 슬롯 여럿을 결합하는 방식 — 세로로 쌓이면 [SUM], 같은 y 를 공유하면 [MAX]. */
enum class TextSlotCombine { SUM, MAX }

/**
 * 행 내부 텍스트 조각 하나 — typescale 역할([DesignPreviewGeometryReference.ROLE_LINE_HEIGHT_SP]
 * 의 키, 예: `"body-medium"`)과 [ChromeFontScaleLineCounts] 표의 행 인스턴스 주소([lcRef]).
 *
 * @property role typescale line-height sp 표의 키
 * @property lcRef [ChromeFontScaleLineCounts.table] 의 행 인스턴스 주소 — 없으면(census
 * 비대상 텍스트) [DesignPreviewGeometryReference] 가 항상 1줄로 간주한다(fs=1.0 전제 유지)
 */
data class RowTextSlot(val role: String, val lcRef: String? = null)

/**
 * 행이 emit 하는 패널-직속 자식 div 하나가 fs 변화에 어떻게 반응해야 하는지를 표현한다 —
 * [RowElement.heightMode] 의 값 도메인.
 */
sealed interface ElementHeightMode {
    /** top 만 fs 에 따라 재기입 대상 — 자기 높이는 emit 시점 값에서 fs 와 무관하게 유지된다. */
    data object None : ElementHeightMode

    /** 소속 행의 fs-파라메트릭 높이를 그대로 추종한다 — outlinedButton/dropdown/segmented/tab 류 단일 박스. */
    data object Row : ElementHeightMode

    /** 소속 행 높이와 독립적으로 자기 typescale [role] 의 fs-파라메트릭 줄높이를 추종한다. */
    data class Text(val role: String) : ElementHeightMode

    /** switchRow 내부 title/subtitle/track/thumb — 엔진의 switchRow 전용 fs-가변 배치 산식을 따른다. */
    data object SwitchRowSpecial : ElementHeightMode
}

/**
 * 컨테이너-상대 중첩 자식(segmented 셀)의 높이 재기입 방식 — 현재 ROW(행 높이 추종) 단일.
 */
enum class NestedCellHeightMode { ROW }

/**
 * 패널-직속 요소의 컨테이너-상대 중첩 자식 하나 — (부모 서수, 자식 인덱스) 2단 주소의 자식
 * 축. top 좌표 필드를 두지 않는다: 셀 top 은 컨테이너-상대 0 으로 커밋되고 fs 와 무관하게
 * 불변이므로, 패널-공간 top 산식이 오적용될 통로 자체를 스키마에서 제거한다.
 *
 * @property childIndex 부모 요소의 실 DOM 직속 자식 중 이 셀의 순서(0-base, 문서 순서 항등)
 * @property heightMode fs 변화에 대한 이 셀의 높이 재기입 방식
 */
data class NestedCell(val childIndex: Int, val heightMode: NestedCellHeightMode = NestedCellHeightMode.ROW)

/**
 * 행이 emit 한 패널-직속 자식 div 하나 — [RowRecorder] 가 emit 순서 그대로 부여하는 전역
 * 서수([ordinal])를 보유한다. `apply()` 의 positional order-manifest 주소화가 이 서수를 그대로
 * `panelEl.children[ordinal]` 로 해석한다(중첩 div 는 이 패널-직속 서수 공간에 참여하지 않고,
 * top 은 컨테이너-상대 좌표로 조상 이동에 자동 추종한다). [nestedCells] 가 있으면
 * (segmented 처럼) 이 요소 자신의 실 DOM 직속 자식 중 일부가 2단 주소(이 요소의 [ordinal],
 * 자식의 [NestedCell.childIndex])로 별도 재기입 대상이 된다.
 *
 * @property ordinal 이 [RowRecorder] 인스턴스가 등록한 패널-직속 div 전체에서 emit 순서로 매긴
 * 0-base 서수 — 탭 밴드([RowRecorder] 별도 인스턴스)와 콘텐츠 행 사이의 오프셋은 소비자(생성기)
 * 가 결합 시점에 더한다
 * @property dyDp 행 top 대비 이 요소의 수직 오프셋(dp) — emit 시점의 `divTop − rowTop`.
 * [heightMode] 가 [ElementHeightMode.None]/[ElementHeightMode.Row]/[ElementHeightMode.Text]
 * 면 fs-불변 오프셋으로 그대로 소비되지만, [ElementHeightMode.SwitchRowSpecial](switchRow
 * 4요소)은 **fs=1.0 시점 스냅샷**이다 — 그 요소들의 실 오프셋은 fs-가변(센터링 산식 유래)
 * 이라 엔진의 switchRow 전용 산식이 이 스냅샷과 행 성장분에서 재유도한다(fs-불변으로 신뢰
 * 하면 안 된다)
 * @property heightMode fs 변화에 대한 이 요소의 재기입 방식
 * @property nestedCells 이 요소의 컨테이너-상대 중첩 자식 전수(문서 순서) — 없으면 빈 목록
 * @property gridRowIndex 이 요소가 속한 **격자 DOM 행 인덱스**(0-base) — 0 이 아니면 실 수직
 * 오프셋이 `dyDp + gridRowIndex x (행 높이(fs) + 격자 행간)` 이다. 격자 셀 높이는 fs 를 따라
 * 자라므로 행 오프셋을 fs=1.0 스냅샷으로 고정하면 고 fontScale 에서 아래 행이 위 행을 파고든다
 * — 이 축이 오프셋을 셀 높이에 결속해 그 침범을 구조적으로 배제한다. 격자가 아닌 요소는 항상 0
 */
data class RowElement(
    val ordinal: Int,
    val dyDp: Double,
    val heightMode: ElementHeightMode,
    val nestedCells: List<NestedCell> = emptyList(),
    val gridRowIndex: Int = 0
)

/**
 * [DesignPreviewChromeMockupGenerator.Cursor]/`tabRow`/`libraryEmptyState` 의 emit 헬퍼가 HTML
 * 을 [StringBuilder] 에 쓰는 그 자리에서 [RowRecorder.record] 로 적재하는 행 레코드 하나 —
 * emit 문자열 경로와 완전히 독립인 부수 출력이라 이 레코드의 존재·내용은 emit 되는 byte 에
 * 어떤 영향도 주지 않는다(세로 예산 부수 출력 채널 `chainBottomDpOut` 이 이미 확립한 "emit
 * 실행 그 자체가 값 SSoT" 패턴의 확장).
 *
 * @property kind 행 종류 식별자(예: `"switchRow"`/`"tab"`/`"outlinedButton"`) — 참고·디버깅용,
 * 산식 분기는 [growthClass] 가 전담한다
 * @property growthClass 세로 성장 모델
 * @property hasDom `true` 면 실 DOM div 를 하나 이상 보유([elements] 참조), `false` 면 `Spacer`
 * 처럼 DOM 을 보유하지 않고 [Cursor] 의 y 진행에만 기여한다
 * @property texts 행이 보유한 텍스트 슬롯([RowGrowthClass.isGrowing] 행만 비어있지 않다)
 * @property combine [texts] 가 둘 이상일 때 결합 방식 — switchRow 의 제목+설명은 세로로 쌓여
 * [TextSlotCombine.SUM], segmented 의 형제 항목은 같은 행에서 최대값을 취해 [TextSlotCombine.MAX]
 * @property minH `growthClass`.[RowGrowthClass.isGrowing] 행의 클램프 하한(dp) — 그 값 자체가
 * fs=1.0 시점의 emit 높이이므로, fs=1.0 에서는 항상 이 값이 [DesignPreviewGeometryReference]
 * 산출과 일치한다
 * @property fixedHeightDp 고정 행(`growthClass` 가 [RowGrowthClass.isGrowing] 아님)의 실 emit
 * 높이(dp) — fs 와 무관하게 그대로 쓰인다
 * @property gapAfterDp 이 행 뒤에 다음 행 시작까지의 간격(dp) — [Cursor.advance] 의
 * `spacing` 인자와 동일 값을 기본으로 쓰되, `swatchGrid`/`shapeGrid`/`textFieldGrid` 처럼 그룹
 * 내부 행간이 컨테이너 `spacing` 과 다른 특수 primitive 는 행마다 실제 간격을 그대로 기록한다
 * @property elements 이 행이 emit 한 패널-직속 자식 div 전수(문서 순서) — [hasDom] 이 `false`
 * 면 비어있다. 여러 div 를 emit 하는 행(switchRow 4개, valueRow/textFieldGrid 필드 2개,
 * swatchRow/iconButtonRow/slider/shapeGridRow 는 항목 수만큼)은 그 수만큼의 원소를 갖는다
 * @property vPad 성장 행([RowGrowthClass.isGrowing])에서 텍스트 슬롯 결합 높이에 더해지는
 * fs-불변 세로 상수(dp) — 실 컴포저블의 수직 패딩·내부 간격 등 텍스트 외 성분(예: switchRow
 * Section 0 의 `padding(vertical = 8.dp)` ×2 = 16, outlinedButton 의
 * `ButtonDefaults.ContentPadding` 수직 성분 8×2 = 16, dropdown 의 `OutlinedTextField` 수직
 * `contentPadding` 16×2 = 32). 고정 행([RowGrowthClass.isGrowing] 아님)에서는 쓰이지 않는다
 * (기본값 0.0)
 * @property layoutFloorDp 이 행이 [Cursor][DesignPreviewChromeMockupGenerator.Cursor] 진행·
 * chainBottom 누적에서 실제로 예약하는 세로 슬롯의 추가 하한(dp) — 가시 박스 자체의 클램프
 * 하한([minH])과 별개다. 0.0(기본값)이면 슬롯 = 가시 높이(변화 없음). 0.0 초과면 슬롯 =
 * `max(layoutFloorDp, 가시 높이)`이고, 가시 박스는 그 슬롯 안에서 수직 중앙 정렬된다(슬롯이
 * 가시 높이보다 클 때만 상단에 `(슬롯 − 가시 높이) / 2` 만큼 밀림). `outlinedButton`/
 * `segmented`/`slider` 행 한정(`ACCESSIBILITY_TOUCH_TARGET_LAYOUT_FLOOR_DP` 참고) — 그 외
 * 행은 항상 0.0.
 */
data class RowRecord(
    val kind: String,
    val growthClass: RowGrowthClass,
    val hasDom: Boolean,
    val texts: List<RowTextSlot>,
    val combine: TextSlotCombine,
    val minH: Double,
    val fixedHeightDp: Double,
    val gapAfterDp: Double,
    val elements: List<RowElement>,
    val vPad: Double = 0.0,
    val layoutFloorDp: Double = 0.0
)

/**
 * [hasDom]·[growthClass] 만으로 결정되는 기본 요소 명세 — 정확히 1개의 패널-직속 div 를 emit
 * 하는 대다수 행(label/divider/outlinedButton/dropdown/segmented/tab 등)이 별도 인자 없이
 * 쓰는 경로다. 한 행이 2개 이상의 div 를 emit 하거나(switchRow/valueRow/swatchRow/
 * iconButtonRow/slider/swatchGrid/shapeGrid/textFieldGrid 류) dyDp 가 0 이 아닌 요소를 가지면
 * [RowRecorder.record] 호출부가 `elementSpecs` 를 명시적으로 넘긴다.
 */
internal fun defaultElementSpecs(
    hasDom: Boolean,
    growthClass: RowGrowthClass
): List<Pair<Double, ElementHeightMode>> =
    if (!hasDom) {
        emptyList()
    } else {
        listOf(0.0 to (if (growthClass.isGrowing) ElementHeightMode.Row else ElementHeightMode.None))
    }

/**
 * 컨테이너(Toolbar 패널 내부의 한 탭 콘텐츠, 탭 밴드, Library 빈 상태 centered block) 하나의
 * 행 레코드를 문서 순서로 적재하는 계측기 — 동시에 그 컨테이너가 emit 하는 패널-직속 자식
 * div 전체에 emit 순서 서수를 부여하는 등록기다([RowElement.ordinal]).
 *
 * 인스턴스 하나가 컨테이너 하나에 대응한다 — [DesignPreviewChromeMockupGenerator.Cursor] 는
 * 자기 소유 인스턴스를 갖고, `tabRow`/`libraryEmptyState` 는 호출마다 로컬 인스턴스를 만들어
 * 선택적 out-lambda 로 노출한다(`chainBottomDpOut` 과 동형의 부수 출력 관례). 탭 밴드와 콘텐츠
 * 영역처럼 서로 다른 컨테이너가 같은 패널의 서수 공간을 나눠 쓰는 경우, 서수 오프셋 결합은
 * 소비자([DesignPreviewGeometryEngineGenerator])의 몫이다.
 */
class RowRecorder {
    private val _records = mutableListOf<RowRecord>()
    private var _nextElementOrdinal = 0

    /**
     * 레코드 하나를 적재하고 반환한다. [elementSpecs] 는 이 행이 emit 하는 패널-직속 div 전수를
     * emit 순서로 (dyDp, heightMode) 쌍으로 나열한 것 — 생략하면 [defaultElementSpecs] 가
     * [hasDom]/[growthClass] 만으로 정확히 1개(또는 0개) 요소를 유도한다.
     *
     * @param nestedSpecs 요소별 [NestedCell] 목록 — 키는 **그 행 [elementSpecs] 의 0-base 지역
     * 인덱스**다(전역 서수 아님). 셀은 [_nextElementOrdinal] 소비 경로 밖에서 생성되므로 서수
     * 붕괴가 구조적으로 불가능하다. 키가 [elementSpecs] 범위 밖이면 오키 지정이 무음 kids 0건
     * 으로 새지 않도록 즉시 실패한다.
     * @param gridRowSpecs 요소별 [RowElement.gridRowIndex] — 키는 [nestedSpecs] 와 동일한 지역
     * 인덱스이고, 등재되지 않은 요소는 0(격자 아님)이다. 범위 밖 키는 즉시 실패한다.
     */
    fun record(
        kind: String,
        growthClass: RowGrowthClass,
        gapAfterDp: Double,
        hasDom: Boolean = true,
        texts: List<RowTextSlot> = emptyList(),
        combine: TextSlotCombine = TextSlotCombine.SUM,
        minH: Double = 0.0,
        fixedHeightDp: Double = 0.0,
        vPad: Double = 0.0,
        layoutFloorDp: Double = 0.0,
        elementSpecs: List<Pair<Double, ElementHeightMode>> = defaultElementSpecs(hasDom, growthClass),
        nestedSpecs: Map<Int, List<NestedCell>> = emptyMap(),
        gridRowSpecs: Map<Int, Int> = emptyMap()
    ): RowRecord {
        // 텍스트 슬롯을 등록한 행이 고정 계급(C/D)으로 조용히 기록되는 방향을 막는다 — 반대
        // 방향(텍스트-역할 div 를 emit 하면서 texts 인자 자체를 누락하는 결함)은 이 가드의
        // 사정거리 밖이라, kind→emit 텍스트-역할 class 표 기반 폐쇄 단언이 별도로 담당한다
        // (RowRecorderGeometryReferenceTest).
        require(texts.isEmpty() || growthClass.isGrowing) {
            "kind=$kind — 텍스트 슬롯을 보유한 행은 growthClass 가 A 또는 B 여야 한다(현재: $growthClass)"
        }
        require(nestedSpecs.keys.all { it in elementSpecs.indices }) {
            "kind=$kind — nestedSpecs 키가 elementSpecs 지역 인덱스 범위 밖이다(size=${elementSpecs.size}): ${nestedSpecs.keys}"
        }
        require(gridRowSpecs.keys.all { it in elementSpecs.indices }) {
            "kind=$kind — gridRowSpecs 키가 elementSpecs 지역 인덱스 범위 밖이다(size=${elementSpecs.size}): ${gridRowSpecs.keys}"
        }
        val elements = elementSpecs.mapIndexed { index, (dyDp, heightMode) ->
            RowElement(
                ordinal = _nextElementOrdinal++,
                dyDp = dyDp,
                heightMode = heightMode,
                nestedCells = nestedSpecs[index] ?: emptyList(),
                gridRowIndex = gridRowSpecs[index] ?: 0
            )
        }
        val row = RowRecord(
            kind = kind,
            growthClass = growthClass,
            hasDom = hasDom,
            texts = texts,
            combine = combine,
            minH = minH,
            fixedHeightDp = fixedHeightDp,
            gapAfterDp = gapAfterDp,
            elements = elements,
            vPad = vPad,
            layoutFloorDp = layoutFloorDp
        )
        _records += row
        return row
    }

    /** 지금까지 적재된 레코드 전수(문서 순서). */
    val records: List<RowRecord> get() = _records
}
