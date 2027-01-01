package com.starpiece.typen.presentation.compose.screens.editor

import androidx.compose.runtime.Composable
import com.starpiece.typen.document.Pt
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.starpiece.typen.domain.handwriting.model.PenConfig
import com.starpiece.typen.document.PenType
import com.starpiece.typen.presentation.compose.toolbar.PenToolMemory
import com.starpiece.typen.application.viewmodel.element.LassoKind
import com.starpiece.typen.presentation.input.InputMode

/**
 * 편집 화면의 도구 상태 — 입력 모드 · 손가락 펜 · 펜 설정 · 도구별 기억. 화면 재생성(구성 변경 · 프로세스 재생성)에 보존된다.
 *
 * 편집 화면이 네 상태의 SSoT 다 — 툴바(HOME · DRAW · INSERT)의 조작이 명령 허브를 거쳐 이 상태를 바꾸고, 툴바 패널 · 콘텐츠
 * 캔버스 · 입력 계층이 읽는다. 상태 객체는 [rememberEditorToolState] 가 만든다.
 *
 * - 입력 모드: 텍스트 입력 / 도형 그리기
 * - 손가락 펜: 켜면 손가락의 드래그가 획이 된다. 꺼져 있으면(초기값) 손가락은 커서 배치, 스타일러스는 켜짐과 무관하게 언제나
 *   획이다. 켜져 있어도 손가락의 짧은 tap · 정지 long-press · 텍스트 선택 핸들 · 선택된 element 조작은 손가락 조작으로 돌아간다
 *   (입력 계층의 손가락 펜 판정). 입력 모드와는 분리된 별도 상태다
 * - 펜 설정: 펜 종류 · 색 · 두께 · 필압 범위 · 지우개 필압. 초기값 [PenConfig.default](펜 · 검정 · 2.0pt)
 * - 도구별 기억: 펜 종류별 마지막 사용 색(펜 · 필압 펜 · 형광펜)과 두께(지우개는 크기). 펜 설정 변경 때 함께 갱신된다
 * - 올가미 종류 필터: 올가미가 고를 종류(손글씨 · 도형 · 이미지). 초기값 셋 모두 켬, 하나 이상은 늘 켜져 있다
 */
@Stable
internal class EditorToolState(
    inputMode: MutableState<InputMode>,
    fingerAsPenEnabled: MutableState<Boolean>,
    penConfig: MutableState<PenConfig>,
    penToolMemory: MutableState<PenToolMemory>,
    lassoKinds: MutableState<Set<LassoKind>>,
) {
    /** 입력 모드. */
    var inputMode: InputMode by inputMode

    /** 손가락 펜 켬. */
    var fingerAsPenEnabled: Boolean by fingerAsPenEnabled

    /** 펜 설정. */
    var penConfig: PenConfig by penConfig

    /** 펜 종류별 마지막 사용 색 · 두께 기억. */
    var penToolMemory: PenToolMemory by penToolMemory

    /** 올가미 종류 필터 — 켠 종류만 올가미가 고른다. */
    var lassoKinds: Set<LassoKind> by lassoKinds
}

/**
 * 도구 상태를 만들고 화면 재생성에 보존한다 — 다섯 상태를 각자의 Saver 로 저장한다(입력 모드 [InputModeSaver] · 손가락 펜 기본
 * Saver · 펜 설정 [PenConfigSaver] · 도구별 기억 [PenToolMemory.Saver] · 올가미 종류 필터 [LassoKindsSaver]).
 *
 * @param initialInputMode 첫 진입의 입력 모드.
 */
@Composable
internal fun rememberEditorToolState(initialInputMode: InputMode): EditorToolState {
    val inputMode = rememberSaveable(stateSaver = InputModeSaver) { mutableStateOf(initialInputMode) }
    val fingerAsPenEnabled = rememberSaveable { mutableStateOf(false) }
    val penConfig = rememberSaveable(stateSaver = PenConfigSaver) { mutableStateOf(PenConfig.default()) }
    val penToolMemory = rememberSaveable(stateSaver = PenToolMemory.Saver) { mutableStateOf(PenToolMemory.default()) }
    val lassoKinds = rememberSaveable(stateSaver = LassoKindsSaver) { mutableStateOf(LassoKind.entries.toSet()) }
    return remember(inputMode, fingerAsPenEnabled, penConfig, penToolMemory, lassoKinds) {
        EditorToolState(inputMode, fingerAsPenEnabled, penConfig, penToolMemory, lassoKinds)
    }
}

/**
 * InputMode Custom Saver — sealed class 를 String 으로 직렬화.
 */
private val InputModeSaver = Saver<InputMode, String>(
    save = { inputMode ->
        when (inputMode) {
            InputMode.TextInput -> "TextInput"
            InputMode.ShapeDrawing -> "ShapeDrawing"
            InputMode.Lasso -> "Lasso"
        }
    },
    restore = { saved ->
        when (saved) {
            "TextInput" -> InputMode.TextInput
            "ShapeDrawing" -> InputMode.ShapeDrawing
            "Lasso" -> InputMode.Lasso
            // 인식 불가 문자열(구버전 Bundle 의 "ElementSelect" 및 제거된 손글씨 전용 값
            // 포함)은 기본 모드로 폴백.
            else -> InputMode.TextInput
        }
    }
)

/**
 * 올가미 종류 필터 Saver — 종류 이름 목록으로 저장한다. 인식할 수 없는 이름은 버리고, 남은 것이 없으면 셋 모두 켠다(하나 이상
 * 켜져 있어야 한다는 불변식을 복원에서도 지킨다).
 */
private val LassoKindsSaver = Saver<Set<LassoKind>, ArrayList<String>>(
    save = { kinds -> ArrayList(kinds.map { it.name }) },
    restore = { names ->
        names.mapNotNull { name -> LassoKind.entries.firstOrNull { it.name == name } }.toSet()
            .ifEmpty { LassoKind.entries.toSet() }
    }
)

/**
 * [PenConfig] 의 Compose listSaver.
 *
 * # 책임
 *
 * [rememberSaveable] 으로 hoist 된 [PenConfig] state 가 process death / configuration change
 * (rotation / theme 변경 / locale 변경 등) 시 Bundle 직렬화 path 를 통해 회복되도록 6 필드 직접
 * [listSaver] 로 직렬화한다.
 *
 * # 6 필드 직접 listSaver (KISS)
 *
 * [PenConfig] 의 6 필드 ([PenConfig.penType] / [PenConfig.color] / [PenConfig.baseWidth] /
 * [PenConfig.minWidth] / [PenConfig.maxWidth] / [PenConfig.eraserPressureEnabled]) 를 list 로 직접
 * 저장한다 — 별도 wrapper / Bundle helper 도입 0 (KISS / YAGNI 정합).
 *
 * **타입 정합**:
 * - [PenType] 은 [Enum.ordinal] 으로 [Int] 직렬화 → [PenType.entries] index 로 복원.
 * - [PenConfig.color] 는 [Int] (ARGB).
 * - [PenConfig.baseWidth] / [PenConfig.minWidth] / [PenConfig.maxWidth] 은 [Float] (Points 단위).
 * - [PenConfig.eraserPressureEnabled] 는 [Boolean].
 *
 * **복원 폴백**: 인덱스마다 타입을 검사하고, 결손이거나 타입이 다르면 예외 대신 [PenConfig.default]
 * 필드값으로 폴백한다. 앱 업데이트 경계에서 오는 옛 Bundle 도 이 규칙으로 처리된다 — 5필드 Bundle 은
 * 6번째가 없어 필압 반영이 꺼짐으로, 그보다 옛 6필드 Bundle 은 6번째 자리에 [Int] alpha 가 있어
 * [Boolean] 검사에 걸리지 않으므로 역시 꺼짐으로 복원된다.
 *
 * # 위치 — Presentation Layer
 *
 * 본 Saver 는 Presentation Layer (편집 화면 도구 상태 [rememberEditorToolState] 와 같은 파일의
 * internal val) 에 위치한다. Domain Layer 의 [PenConfig] 가 Compose Saveable runtime 에
 * 의존하지 않도록 분리 (Clean Architecture 정합 — Domain Layer 는 Android Framework 비의존).
 * Presentation Layer 의 [InputModeSaver] 와 동일 sibling pattern. `internal` 가시성은
 * `PenConfigSaverTest` (같은 모듈 test 소스셋)의 직접 접근을 위한 것이다.
 *
 * # 사용 예
 *
 * ```
 * var penConfig by rememberSaveable(stateSaver = PenConfigSaver) {
 *     mutableStateOf(PenConfig.default())
 * }
 * ```
 *
 * **`stateSaver` (vs `saver`)**: 본 Saver 는 [androidx.compose.runtime.MutableState] 안의
 * value 를 직렬화하는 용도이므로 [rememberSaveable] 의 `stateSaver` 인자에 결선한다 (
 * [InputModeSaver] 와 동일 pattern). `saver` 인자는 value 직접 직렬화 용도로 별개.
 *
 * @see PenConfig
 * @see PenType
 * @see InputModeSaver
 */
internal val PenConfigSaver = listSaver<PenConfig, Any>(
    save = { config ->
        listOf(
            config.penType.ordinal,
            config.color,
            config.baseWidth.value,
            config.minWidth.value,
            config.maxWidth.value,
            config.eraserPressureEnabled
        )
    },
    restore = { saved ->
        val default = PenConfig.default()
        PenConfig(
            penType = (saved.getOrNull(0) as? Int)?.let { PenType.entries.getOrNull(it) } ?: default.penType,
            color = saved.getOrNull(1) as? Int ?: default.color,
            baseWidth = savedPoints(saved, 2, default.baseWidth),
            minWidth = savedPoints(saved, 3, default.minWidth),
            maxWidth = savedPoints(saved, 4, default.maxWidth),
            eraserPressureEnabled = saved.getOrNull(5) as? Boolean ?: default.eraserPressureEnabled
        )
    }
)

/*
 * 저장 목록 [index] 자리의 굵기 — 저장은 `Float` 포인트 수로 한다(값 타입은 `Bundle` 에 넣을 수 없다). 없거나 종류가 다르면 [fallback].
 * nullable 값 타입을 거치지 않아 굵기가 객체로 감싸지지 않는다.
 */
private fun savedPoints(saved: List<Any>, index: Int, fallback: Pt): Pt {
    val points = saved.getOrNull(index) as? Float ?: return fallback
    return Pt(points)
}
