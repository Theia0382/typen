package com.starpiece.typen.presentation.formula.panel

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.starpiece.typen.application.formula.FormulaPanelFailure
import com.starpiece.typen.application.formula.FormulaPanelState
import com.starpiece.typen.core.document.body.BodyLookup
import com.starpiece.typen.core.document.formula.FormulaDiagnostic
import com.starpiece.typen.core.document.formula.FormulaDisplay
import com.starpiece.typen.core.document.formula.FormulaFailureKind
import com.starpiece.typen.core.document.formula.FormulaLayout
import com.starpiece.typen.core.document.geometry.CoordinateSystem
import com.starpiece.typen.core.document.geometry.CoordinateValidator
import com.starpiece.typen.domain.layout.DpiConstants
import com.starpiece.typen.presentation.rendering.FormulaRenderer
import com.starpiece.typen.presentation.rendering.RenderMediaContext
import com.starpiece.typen.presentation.rendering.RenderTarget
import kotlin.math.ceil

/**
 * 수식 편집 패널의 카드 — 위는 미리보기 그림, 아래는 typst 소스 칸, 그 아래 인라인 / 블록 선택과 닫기(ADR-0289).
 *
 * - **미리보기**: 문서와 같은 수식 렌더러([FormulaRenderer])로 그리는 화면 전용 그림이다. 크기는 문서 배율과 무관한 패널 고정
 *   배율([previewDpi])이고, 넘치는 폭 · 높이는 스크롤한다. [FormulaPanelState.preview] 는 마지막 성공 결과라, 지금 입력이
 *   실패 · 대기 중이면 흐리게 그린다. 성공한 적이 없으면 비운다.
 * - **진단**: 실패 종류를 소스 오류 / 시간 초과 / 엔진 사정으로 갈라 보이고, 첫 진단의 엔진 원문 메시지를 덧붙인다. 진단이 소스
 *   범위를 가리키면 소스 칸에서 그 범위를 오류 색 밑줄 · 배경으로 표시한다(위치 없는 진단은 메시지만).
 * - **소스 칸**: 열리면 focus 를 받고 화면 키보드를 부른다. 하드웨어 Enter(Shift 없음)와 IME 완료 액션은 닫기다 — 닫아도 입력은
 *   문서에 남는다. Shift+Enter 는 줄바꿈이다. 칸은 양보(claim)를 스스로 올리지 않는다 — 카드를 담은 모달 창이 쥔다.
 * - 닫는 중([FormulaPanelState.closing])에는 칸 · 버튼이 입력을 받지 않는다.
 *
 * @param state 패널 표시 상태
 * @param formulaRenderer 문서와 같은 수식 렌더러
 * @param bodies 렌더 매체 문맥의 원본 조회(수식 그림은 읽지 않는다)
 * @param onSourceChanged 소스 칸이 바뀌었다
 * @param onDisplayChanged 인라인 / 블록 선택이 바뀌었다
 * @param onDismiss 닫기(닫기 버튼 · Enter · IME 완료)
 */
@Composable
internal fun FormulaPanelCard(
    state: FormulaPanelState,
    formulaRenderer: FormulaRenderer,
    bodies: BodyLookup,
    onSourceChanged: (String) -> Unit,
    onDisplayChanged: (FormulaDisplay) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val windowWidthPx = LocalView.current.resources.displayMetrics.widthPixels
    val cardWidthPx = with(density) {
        minOf(FormulaPanelMetrics.CARD_WIDTH.roundToPx(), windowWidthPx - FormulaPanelMetrics.SCREEN_GUTTER.roundToPx())
    }.coerceAtLeast(0)
    val enabled = !state.closing
    Column(
        modifier = modifier
            .fixedWidthPx(cardWidthPx)
            .padding(FormulaPanelMetrics.CARD_PADDING),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FormulaPreview(state = state, formulaRenderer = formulaRenderer, bodies = bodies)
        state.failure?.let { FormulaDiagnosticLine(it) }
        FormulaSourceField(
            source = state.source,
            failure = state.failure,
            enabled = enabled,
            onSourceChanged = onSourceChanged,
            onDismiss = onDismiss,
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            SingleChoiceSegmentedButtonRow {
                FormulaDisplay.entries.forEachIndexed { index, display ->
                    SegmentedButton(
                        selected = state.display == display,
                        onClick = { onDisplayChanged(display) },
                        enabled = enabled,
                        shape = SegmentedButtonDefaults.itemShape(index, FormulaDisplay.entries.size),
                        modifier = Modifier.testTag(displayTestTag(display)),
                    ) {
                        Text(displayLabel(display))
                    }
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            TextButton(onClick = onDismiss, enabled = enabled, modifier = Modifier.testTag(FormulaPanelTestTags.CLOSE)) {
                Text("닫기")
            }
        }
    }
}

/** 미리보기 — 마지막 성공 결과를 패널 고정 배율로 그린다. */
@Composable
private fun FormulaPreview(state: FormulaPanelState, formulaRenderer: FormulaRenderer, bodies: BodyLookup) {
    val density = LocalDensity.current
    val dpi = previewDpi(density.density)
    val padding = FormulaPanelMetrics.PREVIEW_PADDING
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = FormulaPanelMetrics.PREVIEW_MIN_HEIGHT, max = FormulaPanelMetrics.PREVIEW_MAX_HEIGHT)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.shapes.small)
            .verticalScroll(rememberScrollState())
            .horizontalScroll(rememberScrollState())
            .semantics { contentDescription = "수식 미리보기" }
            .testTag(FormulaPanelTestTags.PREVIEW),
    ) {
        val layout = state.preview ?: return@Box
        val size = previewSize(layout, dpi)
        val paddingPx = with(density) { padding.toPx() }
        Canvas(
            modifier = Modifier
                .fixedSizePx(
                    widthPx = ceil(size.widthPx + paddingPx * 2).toInt(),
                    heightPx = ceil(size.ascentPx + size.descentPx + paddingPx * 2).toInt(),
                )
                .alpha(if (state.previewCurrent) 1f else FormulaPanelMetrics.STALE_PREVIEW_ALPHA)
                .testTag(FormulaPanelTestTags.PREVIEW_IMAGE),
        ) {
            drawIntoCanvas { canvas ->
                drawFormulaPreview(canvas.nativeCanvas, layout, state.runColor, dpi, paddingPx, formulaRenderer, bodies)
            }
        }
    }
}

/**
 * 미리보기 그림 한 장 — [layout] 의 왼쪽 baseline 점을 `(paddingPx, paddingPx + ascent px)` 에 두고 [formulaRenderer] 로 그린다.
 * 매체 문맥은 화면 · 미리보기 [dpi] 다.
 */
internal fun drawFormulaPreview(
    canvas: android.graphics.Canvas,
    layout: FormulaLayout,
    runColor: Int,
    dpi: Float,
    paddingPx: Float,
    formulaRenderer: FormulaRenderer,
    bodies: BodyLookup,
) {
    formulaRenderer.render(
        canvas = canvas,
        layout = layout,
        originX = paddingPx,
        baselineY = paddingPx + previewSize(layout, dpi).ascentPx,
        runColor = runColor,
        mediaContext = RenderMediaContext(target = RenderTarget.Screen, dpi = dpi, bodies = bodies),
    )
}

/** 폭을 [widthPx] 로 고정해 잰다(높이는 내용). */
private fun Modifier.fixedWidthPx(widthPx: Int): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = widthPx, maxWidth = widthPx))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

/** 크기를 [widthPx] × [heightPx] 로 고정한다 — 미리보기 그림은 px 로 잰 결과 크기 그대로다. */
private fun Modifier.fixedSizePx(widthPx: Int, heightPx: Int): Modifier = layout { measurable, _ ->
    val placeable = measurable.measure(Constraints.fixed(widthPx, heightPx))
    layout(widthPx, heightPx) { placeable.place(0, 0) }
}

/** 진단 줄 — 실패 종류 문구와 첫 진단의 엔진 원문. */
@Composable
private fun FormulaDiagnosticLine(failure: FormulaPanelFailure) {
    Column(modifier = Modifier.testTag(FormulaPanelTestTags.DIAGNOSTIC)) {
        Text(
            text = failureLabel(failure.kind),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.error,
        )
        failure.diagnostics.firstOrNull()?.let { diagnostic ->
            Text(
                text = diagnostic.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 소스 칸 — 열리면 focus · 키보드, Enter 는 닫기, Shift+Enter 는 줄바꿈, 진단 범위 표시. */
@Composable
private fun FormulaSourceField(
    source: String,
    failure: FormulaPanelFailure?,
    enabled: Boolean,
    onSourceChanged: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var fieldValue by remember { mutableStateOf(TextFieldValue(source, TextRange(source.length))) }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        // 창이 붙은 다음 프레임에 요청한다 — 창 루트의 첫 focus 요청보다 뒤에 와서 칸이 focus 를 갖는다.
        withFrameNanos { }
        focusRequester.requestFocus()
        keyboard?.show()
    }
    val errorColor = MaterialTheme.colorScheme.error
    val highlight = remember(failure, errorColor) { DiagnosticHighlight(failure?.diagnostics.orEmpty(), errorColor) }
    OutlinedTextField(
        value = fieldValue,
        onValueChange = { value ->
            fieldValue = value
            onSourceChanged(value.text)
        },
        enabled = enabled,
        label = { Text("typst 수식") },
        maxLines = FormulaPanelMetrics.SOURCE_MAX_LINES,
        visualTransformation = highlight,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, autoCorrectEnabled = false),
        keyboardActions = KeyboardActions(onDone = { onDismiss() }),
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Enter && !event.isShiftPressed) {
                    onDismiss()
                    true
                } else {
                    false
                }
            }
            .testTag(FormulaPanelTestTags.SOURCE),
    )
}

/**
 * 진단 범위 표시 — 소스 범위를 가진 진단마다 그 UTF-16 범위에 오류 색 밑줄 · 옅은 오류 색 배경을 입힌다. 글자는 바꾸지 않아
 * offset 대응은 항등이다. 칸 텍스트 밖으로 넘친 범위는 텍스트 끝에서 자른다.
 */
internal class DiagnosticHighlight(
    private val diagnostics: List<FormulaDiagnostic>,
    private val errorColor: Color,
) : VisualTransformation {

    override fun filter(text: AnnotatedString): TransformedText {
        val ranges = diagnostics.mapNotNull { it.sourceRange?.let { range -> clampedRange(range, text.length) } }
        if (ranges.isEmpty()) return TransformedText(text, OffsetMapping.Identity)
        val style = SpanStyle(textDecoration = TextDecoration.Underline, color = errorColor, background = errorColor.copy(alpha = 0.12f))
        val builder = AnnotatedString.Builder(text)
        ranges.forEach { builder.addStyle(style, it.first, it.last + 1) }
        return TransformedText(builder.toAnnotatedString(), OffsetMapping.Identity)
    }

    override fun equals(other: Any?): Boolean =
        other is DiagnosticHighlight && other.diagnostics == diagnostics && other.errorColor == errorColor

    override fun hashCode(): Int = 31 * diagnostics.hashCode() + errorColor.hashCode()

    private companion object {
        /** [range] 를 `[0, length)` 안으로 자른 범위 — 남는 글자가 없으면 null. */
        fun clampedRange(range: IntRange, length: Int): IntRange? {
            val first = range.first.coerceAtLeast(0)
            val last = range.last.coerceAtMost(length - 1)
            return if (first <= last) first..last else null
        }
    }
}

/** 미리보기 그림의 px 크기. */
internal data class PreviewSize(val widthPx: Float, val ascentPx: Float, val descentPx: Float)

/** [layout] 의 EMU 크기를 미리보기 [dpi] 의 px 로 — 환산은 [CoordinateSystem.emuToPixel] 하나. */
internal fun previewSize(layout: FormulaLayout, dpi: Float) = PreviewSize(
    widthPx = CoordinateSystem.emuToPixel(layout.advance, dpi),
    ascentPx = CoordinateSystem.emuToPixel(layout.ascent, dpi),
    descentPx = CoordinateSystem.emuToPixel(layout.descent, dpi),
)

/**
 * 미리보기 dpi — 화면 래스터 dpi([DpiConstants.densityToDpi])의 [FormulaPanelMetrics.PREVIEW_SCALE] 배. 문서 배율과 무관하고,
 * 좌표 환산이 받는 dpi 상한([CoordinateValidator.MAX_DPI])을 넘지 않는다.
 */
internal fun previewDpi(density: Float): Float =
    (DpiConstants.densityToDpi(density) * FormulaPanelMetrics.PREVIEW_SCALE).coerceAtMost(CoordinateValidator.MAX_DPI)

/** 실패 종류의 표시 문구 — 소스 탓이 아닌 실패는 그렇게 알린다. */
internal fun failureLabel(kind: FormulaFailureKind): String = when (kind) {
    FormulaFailureKind.SOURCE_ERROR -> "수식 오류"
    FormulaFailureKind.TIMEOUT -> "조판 시간 초과 — 소스 문제가 아닐 수 있습니다"
    FormulaFailureKind.ENGINE_PANIC, FormulaFailureKind.ENGINE_UNAVAILABLE -> "수식 엔진을 쓸 수 없습니다"
}

private fun displayLabel(display: FormulaDisplay): String = when (display) {
    FormulaDisplay.INLINE -> "인라인"
    FormulaDisplay.BLOCK -> "블록"
}

private fun displayTestTag(display: FormulaDisplay): String = when (display) {
    FormulaDisplay.INLINE -> FormulaPanelTestTags.INLINE
    FormulaDisplay.BLOCK -> FormulaPanelTestTags.BLOCK
}

/** 수식 편집 패널 카드의 화면 상수. */
internal object FormulaPanelMetrics {
    /** 카드 폭 — 화면이 좁으면 화면 폭 − [SCREEN_GUTTER]. */
    val CARD_WIDTH: Dp = 480.dp

    /** 카드 폭을 화면에 맞출 때 남기는 좌우 합계 여백. */
    val SCREEN_GUTTER: Dp = 32.dp

    /** 카드 안쪽 여백. */
    val CARD_PADDING: Dp = 16.dp

    /** 미리보기 영역 최소 · 최대 높이 — 넘치면 세로 스크롤. */
    val PREVIEW_MIN_HEIGHT: Dp = 72.dp
    val PREVIEW_MAX_HEIGHT: Dp = 200.dp

    /** 미리보기 그림 둘레 여백. */
    val PREVIEW_PADDING: Dp = 12.dp

    /** 미리보기 배율 — 화면 래스터 dpi 의 배수. */
    const val PREVIEW_SCALE: Float = 1.5f

    /** 지금 입력의 결과가 아닌 미리보기의 불투명도. */
    const val STALE_PREVIEW_ALPHA: Float = 0.38f

    /** 소스 칸이 늘어나는 최대 줄 수 — 넘치면 칸 안 스크롤. */
    const val SOURCE_MAX_LINES: Int = 4
}

/** 수식 편집 패널 카드의 테스트 태그. */
internal object FormulaPanelTestTags {
    const val PREVIEW = "formulaPanel-preview"
    const val PREVIEW_IMAGE = "formulaPanel-previewImage"
    const val DIAGNOSTIC = "formulaPanel-diagnostic"
    const val SOURCE = "formulaPanel-source"
    const val INLINE = "formulaPanel-inline"
    const val BLOCK = "formulaPanel-block"
    const val CLOSE = "formulaPanel-close"
}
