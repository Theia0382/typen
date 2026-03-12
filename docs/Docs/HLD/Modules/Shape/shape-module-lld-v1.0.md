# Shape Module - Low-Level Design (LLD)

## 1. 문서 정보

| 항목 | 내용 |
|------|------|
| **문서 버전** | v1.0 |
| **작성일** | 2026-03-12 |
| **작성자** | Claude (design-architect) |
| **Jira Issue** | [DOCUNOTE-21](https://starpiecenet.atlassian.net/browse/DOCUNOTE-21) |
| **상위 문서** | [Shape Module HLD v1.2](/Docs/HLD/Modules/Shape/shape-module-hld-v1.2) |
| **상태** | 초안 |

### 변경 이력

| 버전 | 날짜 | 작성자 | 변경 내용 |
|------|------|--------|----------|
| v1.0 | 2026-03-12 | Claude (design-architect) | 초기 작성 - HLD v1.2 기반 상세 설계, 전체 클래스/인터페이스 API, 데이터 흐름, 작업 분해 |

---

## 2. 개요

### 2.1 목적

본 문서는 Shape Module HLD v1.2에서 정의한 아키텍처를 구현 가능한 수준으로 상세화합니다. 각 클래스의 전체 공개 API 시그니처, 내부 알고리즘, 데이터 흐름 시퀀스, 그리고 Stage 단위 작업 분해를 제공합니다.

### 2.2 참조 문서

- [Shape Module HLD v1.2](/Docs/HLD/Modules/Shape/shape-module-hld-v1.2) - 아키텍처, 렌더링 경로, 모듈 구조
- [DOCUNOTE-21 Investigation](/Worklogs/202603/05/103353-DOCUNOTE-21-design-architect-도형모듈-Investigation) - 초기 조사
- [DOCUNOTE-21 추가 Investigation](/Worklogs/202603/12/093828-DOCUNOTE-21-design-architect-Shape-Module-추가Investigation) - DOCUNOTE-110 반영 갭 분석

### 2.3 설계 원칙

| 원칙 | 적용 |
|------|------|
| **SRP** | 각 클래스는 단일 책임만 가짐 (ShapeRenderer는 렌더링만, ShapeEngine은 CRUD만) |
| **OCP** | ShapeType enum 확장으로 새 도형 추가 가능, 기존 코드 수정 불필요 |
| **DIP** | ShapeViewModel은 ShapeEngine 인터페이스에 의존, 구현체에 직접 의존 X |
| **DRY** | 좌표 변환은 반드시 CoordinateSystem/PositionCalculator 통해서만 수행 |
| **YAGNI** | Bezier 곡선, 그룹화, 그라데이션 등 v0.x 범위 외 기능 미구현 |

### 2.4 코드베이스 현황 (실제 코드 기반)

LLD 작성 시 확인한 실제 코드베이스 상태:

| 항목 | 파일 경로 | 현황 |
|------|----------|------|
| `ParagraphElement` | `domain/document/model/ParagraphElement.kt` | `@Serializable sealed interface`, `id: String`, `validate(): Boolean` |
| `DrawingElement` | `domain/document/model/DrawingElement.kt` | `@Serializable data class`, `bounds: RectEMU`, `_strokes: MutableList<Stroke>` |
| `Paragraph.addElement()` | `domain/document/model/Paragraph.kt:92` | Run만 `parentParagraph` 설정 (line 99), ShapeElement 처리 추가 필요 |
| `RectEMU` | `domain/layout/model/DocumentPosition.kt:178` | `@Serializable data class(left, top, right, bottom)`, `contains()`, `intersects()`, `empty()` |
| `CoordinateSystem` | `domain/layout/CoordinateSystem.kt` | `object`, `pixelToEMU()`, `emuToPixel()`, `EMU_PER_INCH=914400` |
| `RenderingPipeline` | `presentation/rendering/RenderingPipeline.kt:93` | 생성자에 `handwritingRenderer: HandwritingRenderer? = null` |
| `renderHandwritingLayer()` | 같은 파일 line 914 | Document 순회 -> `element is DrawingElement` -> `handwritingRenderer.renderDrawingElement()` |
| `renderDocumentOnlyWithTransform()` | 같은 파일 line 454 | line 507에서 `renderHandwritingLayer()` 호출, 이후 `renderShapeLayer()` 추가 지점 |
| `HandwritingRenderer` | `presentation/handwriting/rendering/HandwritingRenderer.kt:59` | `class(dpi: Float)`, LRU Path 캐시(100), WeakReference, Paint 풀링 |
| `InkLayer` | `presentation/compose/screens/layers/InkLayer.kt` | Composable, `liveStroke`, `eraserPosition`, `transformState`, `nativeCanvas` 패턴 |
| `EditorDependencies` | `di/EditorDependencies.kt:90` | `data class`, `handwritingRenderer`, `renderingPipeline` 포함 |
| `ViewModelModule` | `di/ViewModelModule.kt:331` | EditorDependencies factory, line 348에서 RenderingPipeline 생성 |
| `HandwritingViewModel` | `application/viewmodel/HandwritingViewModel.kt:54` | `class(textEditorEngine)`, `addStroke()`, `viewModelScope.launch` |
| `InputMode.ShapeDrawing` | `presentation/input/InputMode.kt` | 이미 정의됨, `displayName() = "도형 그리기"` |
| `DefaultGestureManager` | `presentation/input/gesture/DefaultGestureManager.kt:310-311` | ShapeDrawing 모드는 현재 `GestureResult.noChange()` (no-op) |

---

## 3. Domain Layer 상세 설계

### 3.1 PointEMU

**패키지**: `com.starpiece.docunote.domain.shape.model`
**파일**: `domain/shape/model/PointEMU.kt`

EMU 좌표계의 점을 나타내는 불변 데이터 클래스입니다.

```kotlin
package com.starpiece.docunote.domain.shape.model

import kotlinx.serialization.Serializable

/**
 * EMU 좌표계의 점
 *
 * ISO/IEC 29500 표준의 EMU (English Metric Unit) 좌표를 사용합니다.
 * 1 inch = 914,400 EMU
 *
 * @property x X좌표 (EMU)
 * @property y Y좌표 (EMU)
 */
@Serializable
data class PointEMU(
    val x: Int,
    val y: Int
) {
    /**
     * 다른 점과의 거리 (EMU 단위)
     */
    fun distanceTo(other: PointEMU): Double {
        val dx = (other.x - x).toDouble()
        val dy = (other.y - y).toDouble()
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }

    /**
     * 오프셋 적용
     */
    fun offset(dx: Int, dy: Int): PointEMU = PointEMU(x + dx, y + dy)

    /**
     * 두 점의 중간점
     */
    fun midpoint(other: PointEMU): PointEMU = PointEMU(
        (x + other.x) / 2,
        (y + other.y) / 2
    )

    companion object {
        val ZERO = PointEMU(0, 0)
    }
}
```

**설계 결정**:
- `Int` 사용: EMU는 정수 단위이며, RectEMU(DocumentPosition.kt:178)와 일관성 유지
- `@Serializable`: Kotlinx Serialization으로 JSON 직렬화 자동 지원
- 불변(data class): 스레드 안전성, ShapeGeometry 내에서 안전하게 공유 가능

---

### 3.2 ShapeType

**패키지**: `com.starpiece.docunote.domain.shape.model`
**파일**: `domain/shape/model/ShapeType.kt`

```kotlin
package com.starpiece.docunote.domain.shape.model

import kotlinx.serialization.Serializable

/**
 * 도형 타입 열거형
 *
 * 각 도형 타입의 기하학적 특성을 정의합니다.
 * DrawingML prstGeom 매핑: LINE->line, RECTANGLE->rect, ELLIPSE->ellipse,
 * ARROW->rightArrow, POLYGON->custGeom, TEXT_BOX->rect+txbx
 *
 * @property minVertices 최소 필요 꼭짓점 수
 * @property isClosed 닫힌 도형 여부
 * @property supportsText 텍스트 내용 지원 여부
 */
@Serializable
enum class ShapeType(
    val minVertices: Int,
    val isClosed: Boolean,
    val supportsText: Boolean
) {
    /** 직선 (두 끝점) */
    LINE(minVertices = 2, isClosed = false, supportsText = false),

    /** 사각형 (대각선 두 꼭짓점) */
    RECTANGLE(minVertices = 2, isClosed = true, supportsText = false),

    /** 타원 (바운딩 박스 두 꼭짓점) */
    ELLIPSE(minVertices = 2, isClosed = true, supportsText = false),

    /** 화살표 (시작점 + 끝점) */
    ARROW(minVertices = 2, isClosed = false, supportsText = false),

    /** 다각형 (N개 꼭짓점) */
    POLYGON(minVertices = 3, isClosed = true, supportsText = false),

    /** 텍스트 박스 (사각형 + 텍스트) */
    TEXT_BOX(minVertices = 2, isClosed = true, supportsText = true);

    /**
     * 해당 타입의 기본 ShapeGeometry 생성
     *
     * 시작점과 끝점으로 기본 도형을 생성합니다.
     *
     * @param start 시작점 (EMU)
     * @param end 끝점 (EMU)
     * @return 기본 ShapeGeometry
     */
    fun createGeometry(start: PointEMU, end: PointEMU): ShapeGeometry {
        return when (this) {
            LINE, RECTANGLE, ELLIPSE, ARROW, TEXT_BOX -> ShapeGeometry(
                vertices = listOf(start, end),
                controlPoints = emptyList()
            )
            POLYGON -> ShapeGeometry(
                vertices = listOf(start, end, PointEMU(start.x, end.y)),
                controlPoints = emptyList()
            )
        }
    }
}
```

---

### 3.3 ShapeGeometry

**패키지**: `com.starpiece.docunote.domain.shape.model`
**파일**: `domain/shape/model/ShapeGeometry.kt`

```kotlin
package com.starpiece.docunote.domain.shape.model

import kotlinx.serialization.Serializable

/**
 * 도형의 기하학적 정보
 *
 * 꼭짓점과 제어점으로 도형의 형태를 정의합니다.
 * 모든 좌표는 EMU (English Metric Unit) 단위입니다.
 *
 * 도형별 꼭짓점 해석:
 * - LINE/ARROW: vertices[0] = 시작점, vertices[1] = 끝점
 * - RECTANGLE/ELLIPSE/TEXT_BOX: vertices[0] = 좌상단, vertices[1] = 우하단
 * - POLYGON: vertices[0..N-1] = 순서대로 연결되는 꼭짓점
 *
 * @property vertices 꼭짓점 리스트 (EMU 좌표)
 * @property controlPoints 베지어 제어점 (향후 확장, 초기에는 빈 리스트)
 */
@Serializable
data class ShapeGeometry(
    val vertices: List<PointEMU>,
    val controlPoints: List<PointEMU> = emptyList()
) {
    /**
     * 꼭짓점 수
     */
    val vertexCount: Int get() = vertices.size

    /**
     * 유효성 검증
     *
     * @param shapeType 검증 대상 도형 타입
     * @return 꼭짓점 수가 최소 요구사항을 충족하면 true
     */
    fun validate(shapeType: ShapeType): Boolean {
        return vertices.size >= shapeType.minVertices
    }

    /**
     * 바운딩 박스 계산
     *
     * 모든 꼭짓점을 포함하는 최소 사각형을 계산합니다.
     *
     * @return RectEMU 바운딩 박스
     */
    fun calculateBounds(): com.starpiece.docunote.domain.layout.model.RectEMU {
        if (vertices.isEmpty()) {
            return com.starpiece.docunote.domain.layout.model.RectEMU.empty()
        }

        var minX = Int.MAX_VALUE
        var minY = Int.MAX_VALUE
        var maxX = Int.MIN_VALUE
        var maxY = Int.MIN_VALUE

        for (vertex in vertices) {
            if (vertex.x < minX) minX = vertex.x
            if (vertex.y < minY) minY = vertex.y
            if (vertex.x > maxX) maxX = vertex.x
            if (vertex.y > maxY) maxY = vertex.y
        }

        return com.starpiece.docunote.domain.layout.model.RectEMU(minX, minY, maxX, maxY)
    }

    /**
     * 정규화된 꼭짓점 반환
     *
     * RECTANGLE/ELLIPSE/TEXT_BOX의 경우 vertices[0]이 항상 좌상단,
     * vertices[1]이 항상 우하단이 되도록 정규화합니다.
     *
     * @return 정규화된 꼭짓점 리스트
     */
    fun normalizedVertices(): List<PointEMU> {
        if (vertices.size != 2) return vertices

        val v0 = vertices[0]
        val v1 = vertices[1]
        val minX = minOf(v0.x, v1.x)
        val minY = minOf(v0.y, v1.y)
        val maxX = maxOf(v0.x, v1.x)
        val maxY = maxOf(v0.y, v1.y)

        return listOf(PointEMU(minX, minY), PointEMU(maxX, maxY))
    }
}
```

---

### 3.4 LineStyle, FillStyle, FillType, LineDash, LineCap, LineJoin

**패키지**: `com.starpiece.docunote.domain.shape.model`
**파일**: `domain/shape/model/ShapeStyle.kt`

```kotlin
package com.starpiece.docunote.domain.shape.model

import android.graphics.Color
import kotlinx.serialization.Serializable

/**
 * 선 끝 모양
 */
@Serializable
enum class LineCap {
    BUTT, ROUND, SQUARE
}

/**
 * 선 연결 모양
 */
@Serializable
enum class LineJoin {
    MITER, ROUND, BEVEL
}

/**
 * 선 패턴
 */
@Serializable
enum class LineDash {
    SOLID, DASH, DOT, DASH_DOT;

    /**
     * Android DashPathEffect 간격으로 변환
     *
     * @param strokeWidth 선 두께 (pixel)
     * @return FloatArray(on, off) 패턴, SOLID이면 null
     */
    fun toDashIntervals(strokeWidth: Float): FloatArray? {
        return when (this) {
            SOLID -> null
            DASH -> floatArrayOf(strokeWidth * 4, strokeWidth * 2)
            DOT -> floatArrayOf(strokeWidth, strokeWidth * 2)
            DASH_DOT -> floatArrayOf(strokeWidth * 4, strokeWidth * 2, strokeWidth, strokeWidth * 2)
        }
    }
}

/**
 * 채우기 타입
 */
@Serializable
enum class FillType {
    /** 채우기 없음 */
    NONE,
    /** 단색 채우기 */
    SOLID
}

/**
 * 선 스타일
 *
 * 불변 패턴 (Immutable)으로 설계하여 스레드 안전성을 보장합니다.
 *
 * @property color 선 색상 (ARGB Int)
 * @property width 선 두께 (Points 단위). CoordinateSystem.pointToPixel()로 변환 후 렌더링
 * @property dashPattern 선 패턴
 * @property capStyle 선 끝 모양
 * @property joinStyle 선 연결 모양
 */
@Serializable
data class LineStyle(
    val color: Int = Color.BLACK,
    val width: Float = 2.0f,
    val dashPattern: LineDash = LineDash.SOLID,
    val capStyle: LineCap = LineCap.ROUND,
    val joinStyle: LineJoin = LineJoin.ROUND
)

/**
 * 채우기 스타일
 *
 * @property type 채우기 타입 (NONE, SOLID)
 * @property color 채우기 색상 (ARGB Int)
 * @property alpha 채우기 투명도 (0-255)
 */
@Serializable
data class FillStyle(
    val type: FillType = FillType.NONE,
    val color: Int = Color.WHITE,
    val alpha: Int = 255
)

/**
 * 도형 스타일 (선 + 채우기)
 *
 * 불변 패턴으로 설계. with* 메서드로 복사본 생성하여 스타일 변경.
 *
 * @property lineStyle 선 스타일
 * @property fillStyle 채우기 스타일
 */
@Serializable
data class ShapeStyle(
    val lineStyle: LineStyle = LineStyle(),
    val fillStyle: FillStyle = FillStyle()
) {
    fun withLineColor(color: Int): ShapeStyle =
        copy(lineStyle = lineStyle.copy(color = color))

    fun withLineWidth(width: Float): ShapeStyle =
        copy(lineStyle = lineStyle.copy(width = width))

    fun withFillColor(color: Int): ShapeStyle =
        copy(fillStyle = fillStyle.copy(type = FillType.SOLID, color = color))

    fun withFillType(type: FillType): ShapeStyle =
        copy(fillStyle = fillStyle.copy(type = type))

    fun withDashPattern(pattern: LineDash): ShapeStyle =
        copy(lineStyle = lineStyle.copy(dashPattern = pattern))

    companion object {
        /** 기본 스타일: 검정 2pt 실선, 채우기 없음 */
        val DEFAULT = ShapeStyle()
    }
}
```

---

### 3.5 ShapeTransform

**패키지**: `com.starpiece.docunote.domain.shape.model`
**파일**: `domain/shape/model/ShapeTransform.kt`

```kotlin
package com.starpiece.docunote.domain.shape.model

import kotlinx.serialization.Serializable
import kotlin.math.cos
import kotlin.math.sin

/**
 * 도형에 적용되는 아핀 변환
 *
 * ISO/IEC 29500의 a:xfrm (CT_Transform2D)에 대응합니다.
 * 변환 순서: Scale -> Rotate -> Translate
 *
 * @property offsetX X 이동량 (EMU)
 * @property offsetY Y 이동량 (EMU)
 * @property rotation 회전 각도 (도 단위, 시계 방향)
 * @property scaleX X 스케일 (1.0 = 원본)
 * @property scaleY Y 스케일 (1.0 = 원본)
 */
@Serializable
data class ShapeTransform(
    val offsetX: Int = 0,
    val offsetY: Int = 0,
    val rotation: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f
) {
    /**
     * 항등 변환인지 확인 (변환 없음)
     */
    fun isIdentity(): Boolean =
        offsetX == 0 && offsetY == 0 && rotation == 0f && scaleX == 1f && scaleY == 1f

    /**
     * 점에 변환 적용
     *
     * 변환 순서: Scale -> Rotate -> Translate
     * 회전 중심은 도형의 바운딩 박스 중심입니다.
     *
     * @param point 변환할 점
     * @param pivotX 회전 중심 X (EMU)
     * @param pivotY 회전 중심 Y (EMU)
     * @return 변환된 점
     */
    fun apply(point: PointEMU, pivotX: Int = 0, pivotY: Int = 0): PointEMU {
        // 1. Scale (중심 기준)
        var x = ((point.x - pivotX) * scaleX + pivotX).toInt()
        var y = ((point.y - pivotY) * scaleY + pivotY).toInt()

        // 2. Rotate (중심 기준)
        if (rotation != 0f) {
            val rad = Math.toRadians(rotation.toDouble())
            val cosR = cos(rad)
            val sinR = sin(rad)
            val dx = x - pivotX
            val dy = y - pivotY
            x = (dx * cosR - dy * sinR + pivotX).toInt()
            y = (dx * sinR + dy * cosR + pivotY).toInt()
        }

        // 3. Translate
        return PointEMU(x + offsetX, y + offsetY)
    }

    /**
     * 두 변환 결합
     *
     * 이동량 합산, 회전 합산, 스케일 곱산
     */
    fun combine(other: ShapeTransform): ShapeTransform = ShapeTransform(
        offsetX = offsetX + other.offsetX,
        offsetY = offsetY + other.offsetY,
        rotation = rotation + other.rotation,
        scaleX = scaleX * other.scaleX,
        scaleY = scaleY * other.scaleY
    )

    companion object {
        /** 항등 변환 (변환 없음) */
        val IDENTITY = ShapeTransform()
    }
}
```

---

### 3.6 HandlePosition

**패키지**: `com.starpiece.docunote.domain.shape.model`
**파일**: `domain/shape/model/HandlePosition.kt`

```kotlin
package com.starpiece.docunote.domain.shape.model

import kotlinx.serialization.Serializable

/**
 * 편집 핸들 위치
 *
 * 선택된 도형의 크기 조절/회전 핸들 위치를 나타냅니다.
 * 바운딩 박스의 8방향 + 회전 핸들 + 선형 도형의 시작/끝점
 */
@Serializable
enum class HandlePosition {
    TOP_LEFT,
    TOP_CENTER,
    TOP_RIGHT,
    MIDDLE_LEFT,
    MIDDLE_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_CENTER,
    BOTTOM_RIGHT,
    ROTATION,
    LINE_START,
    LINE_END;

    /**
     * 크기 조절 핸들인지 확인
     */
    fun isResizeHandle(): Boolean = this != ROTATION && this != LINE_START && this != LINE_END

    /**
     * 선형 도형 핸들인지 확인
     */
    fun isLineHandle(): Boolean = this == LINE_START || this == LINE_END
}
```

---

### 3.7 ShapeElement

**패키지**: `com.starpiece.docunote.domain.shape.model`
**파일**: `domain/shape/model/ShapeElement.kt`

핵심 도메인 모델입니다. `ParagraphElement` sealed interface의 새로운 구현체로, `DrawingElement`(손글씨)와 완전 독립입니다.

```kotlin
package com.starpiece.docunote.domain.shape.model

import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphElement
import com.starpiece.docunote.domain.layout.model.RectEMU
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import java.util.UUID

/**
 * 도형 요소 (ParagraphElement 구현체)
 *
 * Paragraph 내에 포함되는 도형 데이터 모델입니다.
 * DrawingElement(손글씨)와 동일한 계층 위치에서 독립적으로 운영됩니다.
 *
 * ParagraphElement 계층:
 * - Run (텍스트) - Phase 1
 * - DrawingElement (손글씨) - Phase 2
 * - ShapeElement (도형) - Phase 3 (본 클래스)
 *
 * 좌표계: 모든 좌표는 EMU (English Metric Unit) 단위
 * 직렬화: @SerialName("ShapeElement")으로 ParagraphElement 다형적 직렬화 자동 지원
 *
 * @property id 요소 고유 ID (UUID)
 * @property shapeType 도형 타입
 * @property geometry 꼭짓점/제어점 (EMU 좌표)
 * @property style 선 스타일 + 채우기 스타일
 * @property transform 변환 정보 (이동, 회전, 스케일)
 * @property bounds 바운딩 박스 (EMU 좌표, 자동 계산)
 */
@Serializable
@SerialName("ShapeElement")
data class ShapeElement(
    override val id: String = UUID.randomUUID().toString(),
    val shapeType: ShapeType,
    val geometry: ShapeGeometry,
    val style: ShapeStyle = ShapeStyle.DEFAULT,
    val transform: ShapeTransform = ShapeTransform.IDENTITY,
    var bounds: RectEMU = RectEMU.empty()
) : ParagraphElement {

    /**
     * 소속 Paragraph 참조 (양방향)
     *
     * Serialization에서 제외하여 순환 참조를 방지합니다.
     * Paragraph.addElement() 시 설정됩니다.
     *
     * 패턴 참조: Run.parentParagraph (domain/document/model/Run.kt)
     */
    @Transient
    var parentParagraph: Paragraph? = null

    /**
     * 유효성 검증
     *
     * ParagraphElement.validate() 구현
     *
     * 규칙:
     * - geometry.vertices가 도형 타입의 최소 요구 꼭짓점 수를 충족
     * - lineStyle.width > 0
     * - bounds가 비어있지 않음 (빈 bounds는 updateBounds() 미호출 의미)
     *
     * @return 유효하면 true
     */
    override fun validate(): Boolean {
        return geometry.validate(shapeType) &&
                style.lineStyle.width > 0f &&
                !bounds.isEmpty()
    }

    /**
     * 바운딩 박스 업데이트
     *
     * geometry로부터 바운딩 박스를 재계산합니다.
     * ShapeEngine에서 도형 생성/수정 시 호출합니다.
     *
     * 패턴 참조: DrawingElement.updateBounds() (domain/document/model/DrawingElement.kt:89)
     */
    fun updateBounds() {
        bounds = geometry.calculateBounds()
    }

    /**
     * 점이 도형 내부에 있는지 확인 (히트 테스트)
     *
     * 도형 타입별로 다른 알고리즘을 적용합니다:
     * - LINE/ARROW: 점-선분 거리 기반 (threshold 이내)
     * - RECTANGLE/TEXT_BOX: 바운딩 박스 내부 판정
     * - ELLIPSE: 타원 방정식 기반
     * - POLYGON: Ray casting 알고리즘
     *
     * @param x 검사할 X 좌표 (EMU)
     * @param y 검사할 Y 좌표 (EMU)
     * @param threshold 선형 도형의 근접 판정 임계값 (EMU). 기본 45720 EMU (~0.5mm)
     * @return 도형 내부이면 true
     */
    fun containsPoint(x: Int, y: Int, threshold: Int = 45720): Boolean {
        val nv = geometry.normalizedVertices()

        return when (shapeType) {
            ShapeType.LINE, ShapeType.ARROW -> {
                // 점-선분 거리 계산
                pointToSegmentDistance(x, y, nv[0], nv[1]) <= threshold
            }
            ShapeType.RECTANGLE, ShapeType.TEXT_BOX -> {
                // 바운딩 박스 내부 판정
                x in nv[0].x..nv[1].x && y in nv[0].y..nv[1].y
            }
            ShapeType.ELLIPSE -> {
                // 타원 방정식: ((x-cx)/a)^2 + ((y-cy)/b)^2 <= 1
                val cx = (nv[0].x + nv[1].x) / 2.0
                val cy = (nv[0].y + nv[1].y) / 2.0
                val a = (nv[1].x - nv[0].x) / 2.0
                val b = (nv[1].y - nv[0].y) / 2.0
                if (a == 0.0 || b == 0.0) return false
                val dx = (x - cx) / a
                val dy = (y - cy) / b
                (dx * dx + dy * dy) <= 1.0
            }
            ShapeType.POLYGON -> {
                // Ray casting algorithm
                raycastContains(x, y, geometry.vertices)
            }
        }
    }

    /**
     * 지정한 좌표에 위치한 편집 핸들 반환
     *
     * @param x 검사할 X 좌표 (EMU)
     * @param y 검사할 Y 좌표 (EMU)
     * @param handleRadius 핸들 판정 반경 (EMU). 기본 91440 EMU (~1mm)
     * @return 해당 위치의 HandlePosition, 없으면 null
     */
    fun getHandleAt(x: Int, y: Int, handleRadius: Int = 91440): HandlePosition? {
        val handles = getHandlePositions()
        for ((handle, point) in handles) {
            if (point.distanceTo(PointEMU(x, y)) <= handleRadius) {
                return handle
            }
        }
        return null
    }

    /**
     * 도형의 모든 편집 핸들 좌표 반환
     *
     * @return HandlePosition과 EMU 좌표의 Map
     */
    fun getHandlePositions(): Map<HandlePosition, PointEMU> {
        val nv = geometry.normalizedVertices()
        val b = bounds

        return when (shapeType) {
            ShapeType.LINE, ShapeType.ARROW -> mapOf(
                HandlePosition.LINE_START to geometry.vertices[0],
                HandlePosition.LINE_END to geometry.vertices[1]
            )
            else -> mapOf(
                HandlePosition.TOP_LEFT to PointEMU(b.left, b.top),
                HandlePosition.TOP_CENTER to PointEMU(b.centerX, b.top),
                HandlePosition.TOP_RIGHT to PointEMU(b.right, b.top),
                HandlePosition.MIDDLE_LEFT to PointEMU(b.left, b.centerY),
                HandlePosition.MIDDLE_RIGHT to PointEMU(b.right, b.centerY),
                HandlePosition.BOTTOM_LEFT to PointEMU(b.left, b.bottom),
                HandlePosition.BOTTOM_CENTER to PointEMU(b.centerX, b.bottom),
                HandlePosition.BOTTOM_RIGHT to PointEMU(b.right, b.bottom),
                HandlePosition.ROTATION to PointEMU(b.centerX, b.top - ROTATION_HANDLE_OFFSET)
            )
        }
    }

    // ========== Private 헬퍼 ==========

    /**
     * 점에서 선분까지의 최단 거리 (EMU 단위)
     */
    private fun pointToSegmentDistance(px: Int, py: Int, a: PointEMU, b: PointEMU): Double {
        val dx = (b.x - a.x).toDouble()
        val dy = (b.y - a.y).toDouble()
        val lenSq = dx * dx + dy * dy
        if (lenSq == 0.0) return PointEMU(px, py).distanceTo(a)

        val t = ((px - a.x) * dx + (py - a.y) * dy) / lenSq
        val clamped = t.coerceIn(0.0, 1.0)
        val projX = a.x + clamped * dx
        val projY = a.y + clamped * dy
        val ddx = px - projX
        val ddy = py - projY
        return kotlin.math.sqrt(ddx * ddx + ddy * ddy)
    }

    /**
     * Ray casting 알고리즘으로 점이 다각형 내부인지 판정
     */
    private fun raycastContains(px: Int, py: Int, vertices: List<PointEMU>): Boolean {
        var inside = false
        val n = vertices.size
        var j = n - 1
        for (i in 0 until n) {
            val vi = vertices[i]
            val vj = vertices[j]
            if ((vi.y > py) != (vj.y > py) &&
                px < (vj.x - vi.x).toLong() * (py - vi.y) / (vj.y - vi.y) + vi.x
            ) {
                inside = !inside
            }
            j = i
        }
        return inside
    }

    companion object {
        /** 회전 핸들의 바운딩 박스 상단으로부터의 오프셋 (EMU, ~5mm) */
        private const val ROTATION_HANDLE_OFFSET = 180000
    }
}
```

**핵심 설계 포인트**:

1. **`@SerialName("ShapeElement")`**: ParagraphElement sealed interface의 다형적 직렬화에서 타입 식별자로 사용. 기존 `Run`, `DrawingElement`와 충돌 없음
2. **`parentParagraph: @Transient`**: Run.kt의 패턴과 동일. 순환 참조 방지
3. **`containsPoint()` 히트 테스트**: 도형 타입별 알고리즘 분리 (SRP 내 타입별 분기)
4. **`updateBounds()`**: DrawingElement.updateBounds() 패턴 (line 89) 대응
5. **threshold 기본값 45720 EMU**: 약 0.5mm, 스타일러스 정밀도 고려

---

### 3.8 ShapeEngine (인터페이스)

**패키지**: `com.starpiece.docunote.domain.shape`
**파일**: `domain/shape/ShapeEngine.kt`

```kotlin
package com.starpiece.docunote.domain.shape

import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.shape.model.*

/**
 * 도형 CRUD 인터페이스
 *
 * 도형의 생성, 조회, 수정, 삭제를 담당하는 도메인 레이어 인터페이스입니다.
 * Document 구조와의 통합 (Paragraph.addElement/removeElement)을 관리합니다.
 *
 * DIP: ShapeViewModel은 이 인터페이스에 의존하며, 구현체(ShapeEngineImpl)에 직접 의존하지 않습니다.
 * 패턴 참조: StrokeEngine (domain/handwriting/StrokeEngine.kt)
 *
 * @see ShapeEngineImpl
 */
interface ShapeEngine {
    // ========== 생성 ==========

    /**
     * 도형 생성 및 Paragraph에 추가
     *
     * 1. ShapeElement 인스턴스 생성
     * 2. bounds 자동 계산 (updateBounds)
     * 3. targetParagraph.addElement(shapeElement) 호출
     * 4. 레이아웃 무효화
     *
     * @param type 도형 타입
     * @param startEMU 시작점 (EMU)
     * @param endEMU 끝점 (EMU)
     * @param style 도형 스타일 (기본: ShapeStyle.DEFAULT)
     * @param targetParagraph 대상 Paragraph
     * @return 생성된 ShapeElement
     */
    fun createShape(
        type: ShapeType,
        startEMU: PointEMU,
        endEMU: PointEMU,
        style: ShapeStyle = ShapeStyle.DEFAULT,
        targetParagraph: Paragraph
    ): ShapeElement

    // ========== 조회 ==========

    /**
     * ID로 도형 조회
     *
     * Document 전체를 순회하여 해당 ID의 ShapeElement를 찾습니다.
     *
     * @param shapeId 도형 ID
     * @return ShapeElement 또는 null
     */
    fun getShape(shapeId: String): ShapeElement?

    /**
     * 특정 Paragraph 내 모든 도형 조회
     *
     * @param paragraph 대상 Paragraph
     * @return ShapeElement 리스트
     */
    fun getShapesInParagraph(paragraph: Paragraph): List<ShapeElement>

    /**
     * 문서 전체의 모든 도형 조회
     *
     * @return ShapeElement 리스트
     */
    fun getAllShapes(): List<ShapeElement>

    // ========== 수정 ==========

    /**
     * 도형 기하 정보 업데이트
     *
     * @param shapeId 대상 도형 ID
     * @param geometry 새 기하 정보
     * @return 업데이트 성공 여부
     */
    fun updateGeometry(shapeId: String, geometry: ShapeGeometry): Boolean

    /**
     * 도형 스타일 업데이트
     *
     * @param shapeId 대상 도형 ID
     * @param style 새 스타일
     * @return 업데이트 성공 여부
     */
    fun updateStyle(shapeId: String, style: ShapeStyle): Boolean

    /**
     * 도형 변환 적용
     *
     * @param shapeId 대상 도형 ID
     * @param transform 적용할 변환
     * @return 업데이트 성공 여부
     */
    fun applyTransform(shapeId: String, transform: ShapeTransform): Boolean

    // ========== 삭제 ==========

    /**
     * 도형 삭제
     *
     * ShapeElement를 소속 Paragraph에서 제거합니다.
     *
     * @param shapeId 대상 도형 ID
     * @return 삭제 성공 여부
     */
    fun deleteShape(shapeId: String): Boolean

    // ========== 히트 테스트 ==========

    /**
     * 지정 좌표의 도형 검색
     *
     * Document 전체에서 해당 좌표를 포함하는 ShapeElement를 찾습니다.
     * 여러 도형이 겹치는 경우 가장 나중에 추가된 도형(Z-order 상위)을 반환합니다.
     *
     * @param x X좌표 (EMU)
     * @param y Y좌표 (EMU)
     * @return ShapeElement 또는 null
     */
    fun findShapeAt(x: Int, y: Int): ShapeElement?
}
```

---

### 3.9 ShapeEngineImpl

**패키지**: `com.starpiece.docunote.domain.shape`
**파일**: `domain/shape/ShapeEngineImpl.kt`

```kotlin
package com.starpiece.docunote.domain.shape

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.shape.model.*

/**
 * ShapeEngine 구현체
 *
 * Document 구조와 통합하여 도형을 관리합니다.
 * 패턴 참조: StrokeEngineImpl (domain/handwriting/StrokeEngineImpl.kt)
 *
 * @property document 현재 편집 중인 Document (EditorDependencies에서 주입)
 */
class ShapeEngineImpl(
    private val document: Document
) : ShapeEngine {

    companion object {
        private const val TAG = "ShapeEngineImpl"
    }

    // ========== 생성 ==========

    override fun createShape(
        type: ShapeType,
        startEMU: PointEMU,
        endEMU: PointEMU,
        style: ShapeStyle,
        targetParagraph: Paragraph
    ): ShapeElement {
        // 1. Geometry 생성
        val geometry = type.createGeometry(startEMU, endEMU)

        // 2. ShapeElement 생성
        val shapeElement = ShapeElement(
            shapeType = type,
            geometry = geometry,
            style = style
        )

        // 3. bounds 계산
        shapeElement.updateBounds()

        // 4. Paragraph에 추가
        targetParagraph.addElement(shapeElement)

        return shapeElement
    }

    // ========== 조회 ==========

    override fun getShape(shapeId: String): ShapeElement? {
        return iterateAllShapes().find { it.id == shapeId }
    }

    override fun getShapesInParagraph(paragraph: Paragraph): List<ShapeElement> {
        return paragraph.elements.filterIsInstance<ShapeElement>()
    }

    override fun getAllShapes(): List<ShapeElement> {
        return iterateAllShapes().toList()
    }

    // ========== 수정 ==========

    override fun updateGeometry(shapeId: String, geometry: ShapeGeometry): Boolean {
        val shape = getShape(shapeId) ?: return false
        // data class이므로 필드 직접 수정 불가 → 부모 Paragraph에서 교체
        val parent = shape.parentParagraph ?: return false
        val index = parent.elements.indexOfFirst { it.id == shapeId }
        if (index < 0) return false

        val updated = shape.copy(geometry = geometry)
        updated.updateBounds()
        updated.parentParagraph = parent
        parent.removeElement(shape)
        parent.addElement(updated, index)
        return true
    }

    override fun updateStyle(shapeId: String, style: ShapeStyle): Boolean {
        val shape = getShape(shapeId) ?: return false
        val parent = shape.parentParagraph ?: return false
        val index = parent.elements.indexOfFirst { it.id == shapeId }
        if (index < 0) return false

        val updated = shape.copy(style = style)
        updated.updateBounds()
        updated.parentParagraph = parent
        parent.removeElement(shape)
        parent.addElement(updated, index)
        return true
    }

    override fun applyTransform(shapeId: String, transform: ShapeTransform): Boolean {
        val shape = getShape(shapeId) ?: return false
        val parent = shape.parentParagraph ?: return false
        val index = parent.elements.indexOfFirst { it.id == shapeId }
        if (index < 0) return false

        val combined = shape.transform.combine(transform)
        val updated = shape.copy(transform = combined)
        updated.updateBounds()
        updated.parentParagraph = parent
        parent.removeElement(shape)
        parent.addElement(updated, index)
        return true
    }

    // ========== 삭제 ==========

    override fun deleteShape(shapeId: String): Boolean {
        val shape = getShape(shapeId) ?: return false
        val parent = shape.parentParagraph ?: return false
        return parent.removeElement(shape)
    }

    // ========== 히트 테스트 ==========

    override fun findShapeAt(x: Int, y: Int): ShapeElement? {
        // 역순 순회: 나중에 추가된 도형이 Z-order 상위
        return iterateAllShapes()
            .filter { it.containsPoint(x, y) }
            .lastOrNull()
    }

    // ========== Private ==========

    /**
     * Document 전체의 ShapeElement를 순회하는 Sequence
     *
     * 패턴 참조: RenderingPipeline.renderHandwritingLayer() (line 929-932)
     */
    private fun iterateAllShapes(): Sequence<ShapeElement> = sequence {
        document.sections.forEach { section ->
            section.paragraphs.forEach { paragraph ->
                paragraph.elements.forEach { element ->
                    if (element is ShapeElement) {
                        yield(element)
                    }
                }
            }
        }
    }
}
```

**핵심 설계 포인트**:

1. **data class 교체 패턴**: ShapeElement는 data class이므로 필드 수정이 불가. `copy()` + `removeElement()` + `addElement(index)` 패턴으로 교체. 이는 불변성 유지와 직렬화 안전성을 보장
2. **`iterateAllShapes()`**: `Sequence`로 lazy 순회. RenderingPipeline.renderHandwritingLayer() (line 929-932)의 Document 순회 패턴과 동일
3. **`findShapeAt()` 역순**: Z-order 상위(나중에 추가된) 도형 우선 반환

---

## 4. Application Layer 상세 설계

### 4.1 ShapeMode

**파일**: `application/viewmodel/ShapeViewModel.kt` 내부 또는 별도 파일

```kotlin
/**
 * 도형 모듈의 상태 머신
 *
 * HLD v1.2 섹션 6.3의 상태 다이어그램 구현
 */
enum class ShapeMode {
    /** 초기 상태: 도형 조작 없음 */
    IDLE,
    /** 도형 그리기 중 (Touch Down → Move → Up) */
    DRAWING,
    /** 도형 선택됨 (핸들 표시) */
    SELECTED,
    /** 선택된 도형 이동 중 */
    MOVING,
    /** 선택된 도형 크기 조절 중 */
    RESIZING,
    /** 선택된 도형 회전 중 */
    ROTATING
}
```

### 4.2 ShapeViewState

```kotlin
/**
 * Shape UI 상태
 *
 * ShapeLayer Composable에 전달되는 상태 데이터입니다.
 * State Hoisting 패턴: 상태는 ViewModel이 관리하고, UI는 읽기만 합니다.
 *
 * @property liveShapeStart 그리기 중인 도형의 시작점 (null이면 그리기 중 아님)
 * @property liveShapeEnd 그리기 중인 도형의 현재 끝점
 * @property selectedShapeElement 현재 선택된 도형 (null이면 선택 없음)
 */
data class LiveShapeState(
    val shapeType: ShapeType,
    val start: PointEMU,
    val end: PointEMU,
    val style: ShapeStyle
)
```

### 4.3 ShapeViewModel

**패키지**: `com.starpiece.docunote.application.viewmodel`
**파일**: `application/viewmodel/ShapeViewModel.kt`

```kotlin
package com.starpiece.docunote.application.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.shape.ShapeEngine
import com.starpiece.docunote.domain.shape.model.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 도형 상태 관리 ViewModel
 *
 * Application Layer에서 UI(ShapeLayer, EditorCanvas)와
 * Domain Layer(ShapeEngine)를 연결합니다.
 *
 * 패턴 참조: HandwritingViewModel (application/viewmodel/HandwritingViewModel.kt:54)
 *
 * 상태 머신:
 *   IDLE → DRAWING → IDLE (commitShape/cancelDrawing)
 *   IDLE → SELECTED (selectShape)
 *   SELECTED → IDLE (deselectShape/deleteSelectedShape)
 *   SELECTED → MOVING/RESIZING/ROTATING → SELECTED (변환 완료)
 *
 * @property shapeEngine 도형 CRUD 엔진 (DIP: 인터페이스)
 * @property textEditorEngine 현재 Paragraph 접근 (커서 위치 기반)
 */
class ShapeViewModel(
    private val shapeEngine: ShapeEngine,
    private val textEditorEngine: TextEditorEngine
) : ViewModel() {

    companion object {
        private const val TAG = "ShapeViewModel"
    }

    // ==================== StateFlow ====================

    private val _shapeMode = MutableStateFlow(ShapeMode.IDLE)
    /** 현재 도형 모드 */
    val shapeMode: StateFlow<ShapeMode> = _shapeMode.asStateFlow()

    private val _selectedShapeType = MutableStateFlow(ShapeType.RECTANGLE)
    /** 현재 선택된 도형 타입 (도구 패널에서 변경) */
    val selectedShapeType: StateFlow<ShapeType> = _selectedShapeType.asStateFlow()

    private val _currentStyle = MutableStateFlow(ShapeStyle.DEFAULT)
    /** 현재 도형 스타일 */
    val currentStyle: StateFlow<ShapeStyle> = _currentStyle.asStateFlow()

    private val _selectedShapeId = MutableStateFlow<String?>(null)
    /** 현재 선택된 도형 ID */
    val selectedShapeId: StateFlow<String?> = _selectedShapeId.asStateFlow()

    private val _liveShapeState = MutableStateFlow<LiveShapeState?>(null)
    /** 실시간 도형 프리뷰 상태 (그리기 중에만 non-null) */
    val liveShapeState: StateFlow<LiveShapeState?> = _liveShapeState.asStateFlow()

    private val _selectedShapeElement = MutableStateFlow<ShapeElement?>(null)
    /** 선택된 도형 요소 (핸들 렌더링용) */
    val selectedShapeElement: StateFlow<ShapeElement?> = _selectedShapeElement.asStateFlow()

    // ==================== 도형 타입/스타일 선택 ====================

    /**
     * 도형 타입 변경 (도구 패널에서 호출)
     */
    fun setShapeType(type: ShapeType) {
        _selectedShapeType.value = type
        Log.d(TAG, "setShapeType: $type")
    }

    /**
     * 도형 스타일 변경 (스타일 패널에서 호출)
     */
    fun setStyle(style: ShapeStyle) {
        _currentStyle.value = style
    }

    // ==================== 도형 그리기 ====================

    /**
     * 도형 그리기 시작 (Touch Down)
     *
     * UnifiedGestureLayer → EditorCanvas → ShapeViewModel 흐름
     *
     * @param startEMU 시작점 (EMU, 좌표 변환 완료)
     */
    fun startDrawing(startEMU: PointEMU) {
        _shapeMode.value = ShapeMode.DRAWING
        _liveShapeState.value = LiveShapeState(
            shapeType = _selectedShapeType.value,
            start = startEMU,
            end = startEMU,
            style = _currentStyle.value
        )
        Log.d(TAG, "startDrawing at $startEMU, type=${_selectedShapeType.value}")
    }

    /**
     * 도형 그리기 업데이트 (Touch Move)
     *
     * liveShapeState를 업데이트하여 ShapeLayer에서 실시간 프리뷰를 렌더링합니다.
     *
     * @param currentEMU 현재 터치 위치 (EMU)
     */
    fun updateDrawing(currentEMU: PointEMU) {
        val current = _liveShapeState.value ?: return
        _liveShapeState.value = current.copy(end = currentEMU)
    }

    /**
     * 도형 그리기 확정 (Touch Up)
     *
     * 1. liveShapeState에서 start/end 추출
     * 2. ShapeEngine.createShape() 호출
     * 3. liveShapeState 초기화
     * 4. 상태 IDLE 전환
     *
     * @param paragraph 대상 Paragraph (null이면 현재 커서 위치의 Paragraph)
     */
    fun commitShape(paragraph: Paragraph? = null) {
        viewModelScope.launch {
            try {
                val live = _liveShapeState.value ?: return@launch

                // 최소 크기 검증 (너무 작은 도형 무시)
                if (live.start.distanceTo(live.end) < MIN_SHAPE_SIZE_EMU) {
                    Log.d(TAG, "commitShape: shape too small, discarding")
                    cancelDrawing()
                    return@launch
                }

                // 대상 Paragraph 결정
                val targetParagraph = paragraph
                    ?: textEditorEngine.getCursorPosition().paragraph

                // 도형 생성
                val shape = shapeEngine.createShape(
                    type = live.shapeType,
                    startEMU = live.start,
                    endEMU = live.end,
                    style = live.style,
                    targetParagraph = targetParagraph
                )

                Log.d(TAG, "commitShape: created ${shape.shapeType} id=${shape.id}")

                // 상태 초기화
                _liveShapeState.value = null
                _shapeMode.value = ShapeMode.IDLE

            } catch (e: Exception) {
                Log.e(TAG, "commitShape failed", e)
                cancelDrawing()
            }
        }
    }

    /**
     * 도형 그리기 취소
     */
    fun cancelDrawing() {
        _liveShapeState.value = null
        _shapeMode.value = ShapeMode.IDLE
        Log.d(TAG, "cancelDrawing")
    }

    // ==================== 도형 선택/해제 ====================

    /**
     * 도형 선택
     *
     * @param shapeId 선택할 도형 ID
     */
    fun selectShape(shapeId: String) {
        val shape = shapeEngine.getShape(shapeId) ?: return
        _selectedShapeId.value = shapeId
        _selectedShapeElement.value = shape
        _shapeMode.value = ShapeMode.SELECTED
        // 선택 시 스타일을 현재 스타일로 동기화
        _currentStyle.value = shape.style
        Log.d(TAG, "selectShape: $shapeId (${shape.shapeType})")
    }

    /**
     * 도형 선택 해제
     */
    fun deselectShape() {
        _selectedShapeId.value = null
        _selectedShapeElement.value = null
        _shapeMode.value = ShapeMode.IDLE
        Log.d(TAG, "deselectShape")
    }

    /**
     * 선택된 도형 삭제
     */
    fun deleteSelectedShape() {
        viewModelScope.launch {
            val shapeId = _selectedShapeId.value ?: return@launch
            if (shapeEngine.deleteShape(shapeId)) {
                Log.d(TAG, "deleteSelectedShape: $shapeId")
                deselectShape()
            }
        }
    }

    // ==================== 도형 편집 ====================

    /**
     * 선택된 도형 스타일 변경
     */
    fun updateSelectedStyle(style: ShapeStyle) {
        viewModelScope.launch {
            val shapeId = _selectedShapeId.value ?: return@launch
            if (shapeEngine.updateStyle(shapeId, style)) {
                _currentStyle.value = style
                refreshSelectedShape()
            }
        }
    }

    /**
     * 선택된 도형 이동
     *
     * @param deltaX X 이동량 (EMU)
     * @param deltaY Y 이동량 (EMU)
     */
    fun moveSelectedShape(deltaX: Int, deltaY: Int) {
        viewModelScope.launch {
            val shapeId = _selectedShapeId.value ?: return@launch
            _shapeMode.value = ShapeMode.MOVING
            val moveTransform = ShapeTransform(offsetX = deltaX, offsetY = deltaY)
            if (shapeEngine.applyTransform(shapeId, moveTransform)) {
                refreshSelectedShape()
            }
            _shapeMode.value = ShapeMode.SELECTED
        }
    }

    /**
     * 선택된 도형 크기 조절
     *
     * @param handle 드래그 중인 핸들
     * @param deltaX X 변화량 (EMU)
     * @param deltaY Y 변화량 (EMU)
     */
    fun resizeSelectedShape(handle: HandlePosition, deltaX: Int, deltaY: Int) {
        viewModelScope.launch {
            val shapeId = _selectedShapeId.value ?: return@launch
            val shape = shapeEngine.getShape(shapeId) ?: return@launch
            _shapeMode.value = ShapeMode.RESIZING

            // 핸들 위치에 따라 geometry 조정
            val newGeometry = calculateResizedGeometry(shape, handle, deltaX, deltaY)
            if (shapeEngine.updateGeometry(shapeId, newGeometry)) {
                refreshSelectedShape()
            }
            _shapeMode.value = ShapeMode.SELECTED
        }
    }

    /**
     * 선택된 도형 회전
     *
     * @param angleDelta 회전 각도 변화량 (도 단위)
     */
    fun rotateSelectedShape(angleDelta: Float) {
        viewModelScope.launch {
            val shapeId = _selectedShapeId.value ?: return@launch
            _shapeMode.value = ShapeMode.ROTATING
            val rotateTransform = ShapeTransform(rotation = angleDelta)
            if (shapeEngine.applyTransform(shapeId, rotateTransform)) {
                refreshSelectedShape()
            }
            _shapeMode.value = ShapeMode.SELECTED
        }
    }

    // ==================== 히트 테스트 ====================

    /**
     * 지정 좌표의 도형 검색 (탭 히트 테스트)
     *
     * @param x X좌표 (EMU)
     * @param y Y좌표 (EMU)
     * @return 해당 위치의 ShapeElement ID, 없으면 null
     */
    fun hitTest(x: Int, y: Int): String? {
        return shapeEngine.findShapeAt(x, y)?.id
    }

    // ==================== Private ====================

    /**
     * 선택된 도형 상태 갱신 (수정 후 StateFlow 업데이트)
     */
    private fun refreshSelectedShape() {
        val shapeId = _selectedShapeId.value ?: return
        _selectedShapeElement.value = shapeEngine.getShape(shapeId)
    }

    /**
     * 핸들 기반 크기 조절 geometry 계산
     *
     * 핸들 위치에 따라 vertices를 조정합니다.
     */
    private fun calculateResizedGeometry(
        shape: ShapeElement,
        handle: HandlePosition,
        deltaX: Int,
        deltaY: Int
    ): ShapeGeometry {
        val nv = shape.geometry.normalizedVertices()
        if (nv.size < 2) return shape.geometry

        val (topLeft, bottomRight) = nv[0] to nv[1]

        val newTopLeft: PointEMU
        val newBottomRight: PointEMU

        when (handle) {
            HandlePosition.TOP_LEFT -> {
                newTopLeft = PointEMU(topLeft.x + deltaX, topLeft.y + deltaY)
                newBottomRight = bottomRight
            }
            HandlePosition.TOP_CENTER -> {
                newTopLeft = PointEMU(topLeft.x, topLeft.y + deltaY)
                newBottomRight = bottomRight
            }
            HandlePosition.TOP_RIGHT -> {
                newTopLeft = PointEMU(topLeft.x, topLeft.y + deltaY)
                newBottomRight = PointEMU(bottomRight.x + deltaX, bottomRight.y)
            }
            HandlePosition.MIDDLE_LEFT -> {
                newTopLeft = PointEMU(topLeft.x + deltaX, topLeft.y)
                newBottomRight = bottomRight
            }
            HandlePosition.MIDDLE_RIGHT -> {
                newTopLeft = topLeft
                newBottomRight = PointEMU(bottomRight.x + deltaX, bottomRight.y)
            }
            HandlePosition.BOTTOM_LEFT -> {
                newTopLeft = PointEMU(topLeft.x + deltaX, topLeft.y)
                newBottomRight = PointEMU(bottomRight.x, bottomRight.y + deltaY)
            }
            HandlePosition.BOTTOM_CENTER -> {
                newTopLeft = topLeft
                newBottomRight = PointEMU(bottomRight.x, bottomRight.y + deltaY)
            }
            HandlePosition.BOTTOM_RIGHT -> {
                newTopLeft = topLeft
                newBottomRight = PointEMU(bottomRight.x + deltaX, bottomRight.y + deltaY)
            }
            HandlePosition.LINE_START -> {
                // 선형 도형: 시작점만 이동
                return shape.geometry.copy(
                    vertices = listOf(
                        shape.geometry.vertices[0].offset(deltaX, deltaY),
                        shape.geometry.vertices[1]
                    )
                )
            }
            HandlePosition.LINE_END -> {
                // 선형 도형: 끝점만 이동
                return shape.geometry.copy(
                    vertices = listOf(
                        shape.geometry.vertices[0],
                        shape.geometry.vertices[1].offset(deltaX, deltaY)
                    )
                )
            }
            HandlePosition.ROTATION -> {
                // 회전은 rotateSelectedShape()에서 처리
                return shape.geometry
            }
        }

        return shape.geometry.copy(vertices = listOf(newTopLeft, newBottomRight))
    }

    companion object {
        /**
         * 최소 도형 크기 (EMU)
         *
         * 이 크기 미만의 도형은 의도하지 않은 탭으로 간주하고 무시합니다.
         * 91440 EMU = 약 1mm
         */
        private const val MIN_SHAPE_SIZE_EMU = 91440.0
    }
}
```

---

## 5. Presentation Layer 상세 설계

### 5.1 ShapeRenderer

**패키지**: `com.starpiece.docunote.presentation.shape.rendering`
**파일**: `presentation/shape/rendering/ShapeRenderer.kt`

```kotlin
package com.starpiece.docunote.presentation.shape.rendering

import android.graphics.*
import android.util.Log
import android.util.LruCache
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.shape.model.*
import java.lang.ref.WeakReference

/**
 * Canvas 기반 도형 렌더러
 *
 * 두 가지 렌더링 경로를 제공합니다:
 * 1. renderShapeElement(): 완성된 도형 (RenderingPipeline에서 호출)
 * 2. renderLiveShape(): 실시간 프리뷰 (Compose ShapeLayer에서 호출)
 *
 * 패턴 참조: HandwritingRenderer (presentation/handwriting/rendering/HandwritingRenderer.kt:59)
 * - LRU Path 캐시 (100개)
 * - WeakReference로 메모리 효율
 * - Paint 풀링 (미리 생성된 Paint 객체 재사용)
 *
 * @property dpi 화면 DPI (EMU → Pixel 변환용)
 */
class ShapeRenderer(private val dpi: Float) {

    companion object {
        private const val TAG = "ShapeRenderer"
        private const val PATH_CACHE_SIZE = 100
        private const val HANDLE_RADIUS_PX = 8f
        private const val HANDLE_STROKE_WIDTH_PX = 2f
    }

    // ========== Path 캐시 (LRU + WeakReference) ==========

    /**
     * 도형 Path 캐시
     *
     * Key: ShapeElement ID
     * Value: WeakReference<Path> (메모리 압박 시 GC 회수 가능)
     *
     * 패턴 참조: HandwritingRenderer.pathCache (line 107)
     */
    private val pathCache = LruCache<String, WeakReference<Path>>(PATH_CACHE_SIZE)

    // ========== Paint 풀링 ==========

    /** 선 렌더링용 Paint (재사용) */
    private val linePaint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
    }

    /** 채우기 렌더링용 Paint (재사용) */
    private val fillPaint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.FILL
    }

    /** 핸들 렌더링용 Paint (고정 스타일) */
    private val handlePaint = Paint().apply {
        isAntiAlias = true
        color = Color.BLUE
        style = Paint.Style.STROKE
        strokeWidth = HANDLE_STROKE_WIDTH_PX
    }

    /** 핸들 채우기 Paint */
    private val handleFillPaint = Paint().apply {
        isAntiAlias = true
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    // ========== 공개 API: 완성된 도형 렌더링 ==========

    /**
     * 완성된 도형 렌더링 (RenderingPipeline에서 호출)
     *
     * 호출 경로:
     *   Compose TextLayer(Z=0) → nativeCanvas
     *   → RenderingPipeline.renderDocumentOnlyWithTransform()
     *   → renderShapeLayer() → 본 메서드
     *
     * Canvas Transform은 RenderingPipeline이 이미 적용한 상태입니다.
     *
     * @param canvas Android Canvas (nativeCanvas)
     * @param element 렌더링할 ShapeElement
     */
    fun renderShapeElement(canvas: Canvas, element: ShapeElement) {
        // 캐시에서 Path 조회 또는 생성
        val path = getOrCreatePath(element)

        // 채우기 렌더링 (닫힌 도형이고 SOLID 채우기인 경우)
        if (element.shapeType.isClosed && element.style.fillStyle.type == FillType.SOLID) {
            configureFillPaint(element.style.fillStyle)
            canvas.drawPath(path, fillPaint)
        }

        // 선 렌더링
        configureLinePaint(element.style.lineStyle)
        canvas.drawPath(path, linePaint)

        // 화살표 머리 (ARROW 타입)
        if (element.shapeType == ShapeType.ARROW) {
            renderArrowHead(canvas, element)
        }
    }

    // ========== 공개 API: 실시간 프리뷰 렌더링 ==========

    /**
     * 드로잉 중인 임시 도형 렌더링 (Compose ShapeLayer에서 호출)
     *
     * 호출 경로:
     *   Compose ShapeLayer(Z=2.5) → Canvas.nativeCanvas → 본 메서드
     *
     * Canvas Transform은 ShapeLayer에서 적용한 상태입니다.
     *
     * @param canvas Android Canvas (nativeCanvas)
     * @param type 도형 타입
     * @param start 시작점 (EMU)
     * @param end 현재 끝점 (EMU)
     * @param style 도형 스타일
     */
    fun renderLiveShape(
        canvas: Canvas,
        type: ShapeType,
        start: PointEMU,
        end: PointEMU,
        style: ShapeStyle
    ) {
        val path = createPathForType(type, start, end)

        // 채우기 (반투명)
        if (type.isClosed && style.fillStyle.type == FillType.SOLID) {
            configureFillPaint(style.fillStyle)
            fillPaint.alpha = (style.fillStyle.alpha * 0.5f).toInt()  // 프리뷰는 반투명
            canvas.drawPath(path, fillPaint)
        }

        // 선
        configureLinePaint(style.lineStyle)
        canvas.drawPath(path, linePaint)

        // 화살표 머리
        if (type == ShapeType.ARROW) {
            renderArrowHeadFromPoints(canvas, start, end, style.lineStyle)
        }
    }

    // ========== 공개 API: 편집 핸들 렌더링 ==========

    /**
     * 선택된 도형의 편집 핸들 렌더링 (Compose ShapeLayer에서 호출)
     *
     * @param canvas Android Canvas (nativeCanvas)
     * @param element 선택된 ShapeElement
     */
    fun renderHandles(canvas: Canvas, element: ShapeElement) {
        val handles = element.getHandlePositions()
        for ((_, point) in handles) {
            val px = CoordinateSystem.emuToPixel(point.x, dpi)
            val py = CoordinateSystem.emuToPixel(point.y, dpi)

            // 흰색 채우기 원
            canvas.drawCircle(px, py, HANDLE_RADIUS_PX, handleFillPaint)
            // 파란색 테두리 원
            canvas.drawCircle(px, py, HANDLE_RADIUS_PX, handlePaint)
        }
    }

    // ========== 캐시 관리 ==========

    /**
     * 특정 도형의 캐시 무효화
     *
     * 도형 수정 시 호출하여 다음 렌더링에서 Path를 재생성합니다.
     */
    fun invalidateCache(shapeId: String) {
        pathCache.remove(shapeId)
    }

    /**
     * 전체 캐시 초기화
     */
    fun clearCache() {
        pathCache.evictAll()
    }

    // ========== Private: Path 생성 및 캐싱 ==========

    private fun getOrCreatePath(element: ShapeElement): Path {
        val cached = pathCache.get(element.id)?.get()
        if (cached != null) return cached

        val path = createPathForElement(element)
        pathCache.put(element.id, WeakReference(path))
        return path
    }

    private fun createPathForElement(element: ShapeElement): Path {
        val nv = element.geometry.normalizedVertices()
        return createPathForType(element.shapeType, nv[0], nv[1])
    }

    /**
     * 도형 타입별 Path 생성
     *
     * EMU 좌표를 Pixel로 변환하여 Path를 구성합니다.
     * 좌표 변환: CoordinateSystem.emuToPixel() 사용 (DRY 원칙)
     */
    private fun createPathForType(type: ShapeType, start: PointEMU, end: PointEMU): Path {
        val sx = CoordinateSystem.emuToPixel(start.x, dpi)
        val sy = CoordinateSystem.emuToPixel(start.y, dpi)
        val ex = CoordinateSystem.emuToPixel(end.x, dpi)
        val ey = CoordinateSystem.emuToPixel(end.y, dpi)

        // 정규화 (좌상단/우하단)
        val left = minOf(sx, ex)
        val top = minOf(sy, ey)
        val right = maxOf(sx, ex)
        val bottom = maxOf(sy, ey)

        return Path().apply {
            when (type) {
                ShapeType.LINE, ShapeType.ARROW -> {
                    moveTo(sx, sy)
                    lineTo(ex, ey)
                }
                ShapeType.RECTANGLE, ShapeType.TEXT_BOX -> {
                    addRect(left, top, right, bottom, Path.Direction.CW)
                }
                ShapeType.ELLIPSE -> {
                    addOval(left, top, right, bottom, Path.Direction.CW)
                }
                ShapeType.POLYGON -> {
                    // 기본: 삼각형 (start, end, (start.x, end.y))
                    moveTo(sx, sy)
                    lineTo(ex, ey)
                    lineTo(CoordinateSystem.emuToPixel(start.x, dpi), ey)
                    close()
                }
            }
        }
    }

    // ========== Private: Paint 설정 ==========

    private fun configureLinePaint(lineStyle: LineStyle) {
        linePaint.color = lineStyle.color
        linePaint.strokeWidth = CoordinateSystem.pointToPixel(lineStyle.width, dpi)
        linePaint.strokeCap = when (lineStyle.capStyle) {
            LineCap.BUTT -> Paint.Cap.BUTT
            LineCap.ROUND -> Paint.Cap.ROUND
            LineCap.SQUARE -> Paint.Cap.SQUARE
        }
        linePaint.strokeJoin = when (lineStyle.joinStyle) {
            LineJoin.MITER -> Paint.Join.MITER
            LineJoin.ROUND -> Paint.Join.ROUND
            LineJoin.BEVEL -> Paint.Join.BEVEL
        }
        // DashPathEffect
        val intervals = lineStyle.dashPattern.toDashIntervals(linePaint.strokeWidth)
        linePaint.pathEffect = if (intervals != null) {
            DashPathEffect(intervals, 0f)
        } else {
            null
        }
    }

    private fun configureFillPaint(fillStyle: FillStyle) {
        fillPaint.color = fillStyle.color
        fillPaint.alpha = fillStyle.alpha
    }

    // ========== Private: 화살표 렌더링 ==========

    private fun renderArrowHead(canvas: Canvas, element: ShapeElement) {
        val vertices = element.geometry.vertices
        if (vertices.size < 2) return
        renderArrowHeadFromPoints(canvas, vertices[0], vertices[1], element.style.lineStyle)
    }

    private fun renderArrowHeadFromPoints(
        canvas: Canvas,
        start: PointEMU,
        end: PointEMU,
        lineStyle: LineStyle
    ) {
        val ex = CoordinateSystem.emuToPixel(end.x, dpi)
        val ey = CoordinateSystem.emuToPixel(end.y, dpi)
        val sx = CoordinateSystem.emuToPixel(start.x, dpi)
        val sy = CoordinateSystem.emuToPixel(start.y, dpi)

        val angle = kotlin.math.atan2((ey - sy).toDouble(), (ex - sx).toDouble())
        val arrowLength = CoordinateSystem.pointToPixel(lineStyle.width * 4, dpi)
        val arrowAngle = Math.toRadians(30.0)

        val path = Path().apply {
            moveTo(ex, ey)
            lineTo(
                (ex - arrowLength * kotlin.math.cos(angle - arrowAngle)).toFloat(),
                (ey - arrowLength * kotlin.math.sin(angle - arrowAngle)).toFloat()
            )
            moveTo(ex, ey)
            lineTo(
                (ex - arrowLength * kotlin.math.cos(angle + arrowAngle)).toFloat(),
                (ey - arrowLength * kotlin.math.sin(angle + arrowAngle)).toFloat()
            )
        }

        configureLinePaint(lineStyle)
        canvas.drawPath(path, linePaint)
    }
}
```

---

### 5.2 ShapeLayer (Compose)

**패키지**: `com.starpiece.docunote.presentation.compose.editor.layers`
**파일**: `presentation/compose/screens/layers/ShapeLayer.kt`

> **주의**: 패키지는 `editor.layers`이지만, 실제 파일 경로는 `screens/layers/`입니다. 이는 InkLayer.kt의 기존 패턴을 그대로 따릅니다 (추가 Investigation에서 확인된 경로/패키지 불일치).

```kotlin
package com.starpiece.docunote.presentation.compose.editor.layers

import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.shape.model.ShapeElement
import com.starpiece.docunote.application.viewmodel.LiveShapeState
import com.starpiece.docunote.presentation.shape.rendering.ShapeRenderer

/**
 * ShapeLayer Composable - 도형 렌더링 레이어
 *
 * EditorCanvas Box 내에서 zIndex(2.5f)에 배치됩니다.
 * InkLayer(Z=2) 위, CursorLayer(Z=3) 아래.
 *
 * 책임 (SRP):
 * - liveShape 실시간 프리뷰 렌더링 (도형 그리기 중)
 * - 선택된 도형의 편집 핸들 렌더링
 *
 * 렌더링하지 않는 것:
 * - 완성된 도형 (RenderingPipeline 경로에서 처리)
 *
 * 패턴 참조: InkLayer (presentation/compose/screens/layers/InkLayer.kt)
 * - Canvas.nativeCanvas 패턴
 * - TransformState 기반 Canvas Transform 적용
 * - Box + fillMaxSize 구조
 *
 * @param liveShapeState 실시간 도형 프리뷰 (null이면 그리기 중 아님)
 * @param selectedShapeElement 선택된 도형 (null이면 선택 없음)
 * @param shapeRenderer 도형 렌더러
 * @param transformState 줌/패닝 변환 상태
 * @param modifier Compose Modifier
 */
@Composable
fun ShapeLayer(
    liveShapeState: LiveShapeState?,
    selectedShapeElement: ShapeElement?,
    shapeRenderer: ShapeRenderer,
    transformState: TransformState = TransformState.IDENTITY,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val canvas = drawContext.canvas.nativeCanvas

            // 1. liveShape 렌더링 (Canvas Transform 적용)
            if (liveShapeState != null) {
                // Content -> Screen 변환 (InkLayer Stage 24 패턴)
                canvas.save()
                canvas.translate(
                    -transformState.offsetX * transformState.scale,
                    -transformState.offsetY * transformState.scale
                )
                canvas.scale(transformState.scale, transformState.scale)

                shapeRenderer.renderLiveShape(
                    canvas = canvas,
                    type = liveShapeState.shapeType,
                    start = liveShapeState.start,
                    end = liveShapeState.end,
                    style = liveShapeState.style
                )

                canvas.restore()

                if (BuildConfig.DEBUG) {
                    Log.v("ShapeLayer", "Rendered liveShape: ${liveShapeState.shapeType}")
                }
            }

            // 2. 선택된 도형 핸들 렌더링 (Canvas Transform 적용)
            if (selectedShapeElement != null) {
                canvas.save()
                canvas.translate(
                    -transformState.offsetX * transformState.scale,
                    -transformState.offsetY * transformState.scale
                )
                canvas.scale(transformState.scale, transformState.scale)

                shapeRenderer.renderHandles(canvas, selectedShapeElement)

                canvas.restore()

                if (BuildConfig.DEBUG) {
                    Log.v("ShapeLayer", "Rendered handles for: ${selectedShapeElement.id}")
                }
            }
        }
    }

    SideEffect {
        if (BuildConfig.DEBUG) {
            Log.d("ShapeLayer", "ShapeLayer visible (liveShape=${liveShapeState != null}, selected=${selectedShapeElement != null})")
        }
    }
}
```

---

## 6. Data Layer 상세 설계

### 6.1 Kotlinx Serialization 자동 다형적 직렬화

ShapeElement의 직렬화는 ParagraphElement sealed interface의 `@Serializable` 어노테이션에 의해 자동 처리됩니다. 추가 코드 작성이 필요하지 않습니다.

**동작 원리**:
1. `ParagraphElement`는 `@Serializable sealed interface` (ParagraphElement.kt:28-29)
2. `ShapeElement`는 `@Serializable @SerialName("ShapeElement") data class` (ParagraphElement 구현)
3. Kotlinx Serialization이 컴파일 타임에 sealed interface의 모든 구현체를 자동 등록
4. JSON 직렬화 시 `"type": "ShapeElement"` 필드가 자동 추가/판별

**역호환성**:
- 기존 JSON(ShapeElement 없음): 정상 역직렬화. ShapeElement 타입이 없으므로 무시
- 새 JSON(ShapeElement 포함): `@SerialName("ShapeElement")` 식별자로 자동 역직렬화
- `PointEMU`, `ShapeGeometry`, `ShapeStyle`, `ShapeTransform` 등 모든 하위 데이터 클래스에 `@Serializable` 필수

### 6.2 직렬화 검증 사항

ShapeElement 추가 시 코드 변경이 필요한 곳:
- **변경 없음**: `ParagraphElement.kt` (sealed interface에 구현체 추가는 자동)
- **변경 없음**: `Paragraph.kt` (`_elements: MutableList<ParagraphElement>` 이미 다형적)
- **변경 필요**: `Paragraph.addElement()` (line 92-101) - ShapeElement의 `parentParagraph` 설정 추가

```kotlin
// Paragraph.kt line 92-101 수정 (기존 코드 + 추가)
fun addElement(element: ParagraphElement, index: Int = _elements.size) {
    require(index in 0.._elements.size) {
        "Invalid index: $index. Must be in range [0, ${_elements.size}]"
    }
    _elements.add(index, element)

    // 양방향 참조 설정
    if (element is Run) {
        element.parentParagraph = this
    }
    // Phase 3: ShapeElement 양방향 참조 추가
    if (element is com.starpiece.docunote.domain.shape.model.ShapeElement) {
        element.parentParagraph = this
    }
}
```

동일하게 `removeElement()` (line 119-127), `removeElementAt()` (line 136-147)에도 ShapeElement 처리 추가.

---

## 7. DI 통합 상세 설계

### 7.1 EditorDependencies 변경

```kotlin
// di/EditorDependencies.kt 변경
data class EditorDependencies(
    val document: Document,
    val paintPool: PaintPool,
    val textMeasurement: AndroidTextMeasurement,
    val textRenderer: TextRenderer,
    val positionCalculator: PositionCalculator,
    val layoutEngine: LayoutEngine,
    val textEditorEngine: TextEditorEngine,
    val strokeEngine: StrokeEngine,
    val selectionManager: SelectionManager,
    val cursorManager: CursorManager,
    val handwritingRenderer: HandwritingRenderer,
    val renderingPipeline: RenderingPipeline,
    // Phase 3: Shape Module 추가
    val shapeEngine: ShapeEngine,       // 신규
    val shapeRenderer: ShapeRenderer    // 신규
)
```

### 7.2 ViewModelModule 변경

```kotlin
// ViewModelModule.kt 추가 사항

// ShapeRenderer Factory (HandwritingRenderer 패턴, line 200-202)
factory { (dpi: Float) ->
    ShapeRenderer(dpi)
}

// ShapeEngine Factory (StrokeEngine 패턴, line 344)
factory { (document: Document) ->
    ShapeEngineImpl(document) as ShapeEngine
}

// RenderingPipeline Factory 변경 (line 214-221)
factory { (positionCalculator: PositionCalculator, textRenderer: TextRenderer,
           handwritingRenderer: HandwritingRenderer, paintPool: PaintPool,
           shapeRenderer: ShapeRenderer) ->  // shapeRenderer 파라미터 추가
    RenderingPipeline(
        positionCalculator = positionCalculator,
        textRenderer = textRenderer,
        handwritingRenderer = handwritingRenderer,
        paintPool = paintPool,
        shapeRenderer = shapeRenderer  // 신규
    )
}

// EditorDependencies factory 변경 (line 331-367)
factory { (document: Document) ->
    // ... 기존 코드 ...
    val shapeEngine: ShapeEngine = get { parametersOf(document) }      // 신규
    val shapeRenderer: ShapeRenderer = get { parametersOf(dpi) }       // 신규
    val renderingPipeline: RenderingPipeline = get {
        parametersOf(positionCalculator, textRenderer, handwritingRenderer, paintPool, shapeRenderer)
    }

    EditorDependencies(
        // ... 기존 프로퍼티 ...
        shapeEngine = shapeEngine,         // 신규
        shapeRenderer = shapeRenderer      // 신규
    )
}

// ShapeViewModel (viewModel scope)
viewModel { (deps: EditorDependencies) ->
    ShapeViewModel(
        shapeEngine = deps.shapeEngine,
        textEditorEngine = deps.textEditorEngine
    )
}
```

---

## 8. 기존 모듈 변경 상세

### 8.1 RenderingPipeline 변경

**변경 파일**: `presentation/rendering/RenderingPipeline.kt`

#### 8.1.1 생성자 변경 (line 93-102)

```kotlin
class RenderingPipeline(
    private val positionCalculator: PositionCalculator,
    internal val textRenderer: TextRenderer,
    internal val cursorRenderer: CursorRenderer = CursorRenderer(),
    internal val handwritingRenderer: HandwritingRenderer? = null,
    private val viewportManager: ViewportManager = ViewportManager(),
    private val renderCache: RenderCache = RenderCache(),
    paintPool: PaintPool? = null,
    private val backgroundRenderer: BackgroundRenderer? = null,
    // Phase 3: Shape Module 추가
    internal val shapeRenderer: ShapeRenderer? = null  // 신규
)
```

#### 8.1.2 renderDocumentOnlyWithTransform() 변경 (line 507 이후)

```kotlin
// 기존 line 507
renderHandwritingLayer(canvas, document, getParagraphBounds)

// 신규: 도형 레이어 렌더링 (line 507 이후 추가)
renderShapeLayer(canvas, document, getParagraphBounds)
```

#### 8.1.3 renderShapeLayer() 신규 메서드

`renderHandwritingLayer()` (line 914-955) 패턴을 그대로 적용합니다.

```kotlin
/**
 * 도형 레이어 렌더링
 *
 * Document를 순회하여 모든 ShapeElement를 ShapeRenderer에 위임합니다.
 * renderHandwritingLayer() 패턴과 동일합니다.
 *
 * 호출 시점: renderDocumentOnlyWithTransform() 내부,
 *           renderHandwritingLayer() 이후 (Canvas Transform 적용 상태)
 *
 * @param canvas Android Canvas
 * @param document 렌더링할 Document
 * @param getParagraphBounds Paragraph bounds 조회 함수
 */
private fun renderShapeLayer(
    canvas: Canvas,
    document: Document,
    getParagraphBounds: (Paragraph) -> RectEMU
) {
    if (shapeRenderer == null) return

    var shapeCount = 0

    document.sections.forEach { section ->
        section.paragraphs.forEach { paragraph ->
            paragraph.elements.forEach { element ->
                if (element is com.starpiece.docunote.domain.shape.model.ShapeElement) {
                    if (element.bounds.isEmpty()) return@forEach

                    try {
                        shapeRenderer.renderShapeElement(canvas, element)
                        shapeCount++
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to render ShapeElement: ${element.id}", e)
                    }
                }
            }
        }
    }

    if (shapeCount > 0) {
        Log.d(TAG, "renderShapeLayer() - completed, shapes=$shapeCount")
    }
}
```

### 8.2 DefaultGestureManager 변경

**변경 파일**: `presentation/input/gesture/DefaultGestureManager.kt`

Line 310-311 (현재 no-op)을 확장하여 ShapeDrawing 모드의 제스처를 처리합니다.

```kotlin
// 기존 (line 310-311):
// else -> GestureResult.noChange(_currentState)

// 변경:
context.isShapeDrawingMode() -> {
    GestureResult(
        newState = GestureState.ShapeDrawing(
            startPosition = event.position,
            lastPosition = event.position,
            pointerType = event.pointerType
        ),
        actions = listOf(
            GestureAction.ShapeDrawStart(event.position)
        )
    )
}
```

**GestureState 확장** (GestureState.kt에 추가):
```kotlin
data class ShapeDrawing(
    val startPosition: Offset,
    val lastPosition: Offset,
    val pointerType: PointerType
) : GestureState()
```

**GestureAction 확장** (GestureAction.kt에 추가):
```kotlin
data class ShapeDrawStart(val position: Offset) : GestureAction()
data class ShapeDrawMove(val position: Offset) : GestureAction()
object ShapeDrawEnd : GestureAction()
data class ShapeTap(val position: Offset) : GestureAction()
```

### 8.3 Paragraph.addElement/removeElement 변경

**변경 파일**: `domain/document/model/Paragraph.kt`

Line 92-101 (addElement), Line 119-127 (removeElement), Line 136-147 (removeElementAt)에 ShapeElement 양방향 참조 처리 추가. 상세 코드는 섹션 6.2 참조.

### 8.4 EditorCanvas 변경

**변경 파일**: `presentation/compose/screens/EditorCanvas.kt`

ShapeLayer 추가 (InkLayer와 CursorLayer 사이):
```kotlin
// 기존 구조 (EditorCanvas.kt Box 내부):
// InkLayer(...)           // zIndex(2f)
// CursorLayer(...)        // zIndex(3f)

// 변경: ShapeLayer 추가
InkLayer(...)              // zIndex(2f)
ShapeLayer(                // zIndex(2.5f) - 신규
    liveShapeState = shapeViewModel.liveShapeState.collectAsState().value,
    selectedShapeElement = shapeViewModel.selectedShapeElement.collectAsState().value,
    shapeRenderer = shapeRenderer,
    transformState = transformState,
    modifier = Modifier.fillMaxSize().zIndex(2.5f)
)
CursorLayer(...)           // zIndex(3f)
```

---

## 9. 데이터 흐름 시퀀스

### 9.1 도형 생성 시퀀스 (상세)

```
1. [User]       Touch Down on screen (ShapeDrawing 모드)
2. [UGL]        detectDragGestures.onDragStart(screenOffset)
3. [UGL]        DefaultGestureManager.processEvent(PointerDown)
4. [DGM]        → GestureState.ShapeDrawing, action=ShapeDrawStart
5. [UGL]        Screen → Content: transformState.screenToContent(offset)
6. [UGL]        Content → EMU: CoordinateSystem.pixelToEMU(contentX, dpi)
7. [UGL]        onShapeDrawStart(startEMU) 콜백
8. [EC]         shapeViewModel.startDrawing(startEMU)
9. [SVM]        _shapeMode = DRAWING, _liveShapeState 설정
10. [ShapeLayer] Recomposition → liveShapeState != null
11. [ShapeLayer] Canvas.nativeCanvas → transform → ShapeRenderer.renderLiveShape()

12. [User]      Touch Move
13. [UGL]       Screen → Content → EMU 변환
14. [UGL]       onShapeDrawMove(currentEMU) 콜백
15. [EC]        shapeViewModel.updateDrawing(currentEMU)
16. [SVM]       _liveShapeState.end 업데이트
17. [ShapeLayer] Recomposition → 실시간 프리뷰 업데이트

18. [User]      Touch Up
19. [UGL]       onShapeDrawEnd() 콜백
20. [EC]        shapeViewModel.commitShape(paragraph)
21. [SVM]       viewModelScope.launch → shapeEngine.createShape(type, start, end, style, paragraph)
22. [SEng]      ShapeElement 생성 → updateBounds() → paragraph.addElement(shapeElement)
23. [Para]      _elements.add(shapeElement), shapeElement.parentParagraph = this
24. [SVM]       _liveShapeState = null, _shapeMode = IDLE
25. [ShapeLayer] liveShapeState == null → 프리뷰 제거
26. [TextLayer]  Recomposition → RenderingPipeline.renderDocumentOnlyWithTransform()
27. [RP]        renderShapeLayer() → ShapeRenderer.renderShapeElement(canvas, element)
28. [SR]        getOrCreatePath() → Canvas.drawPath()
```

**약어**: UGL=UnifiedGestureLayer, DGM=DefaultGestureManager, EC=EditorCanvas, SVM=ShapeViewModel, SEng=ShapeEngineImpl, Para=Paragraph, RP=RenderingPipeline, SR=ShapeRenderer

### 9.2 도형 선택/이동 시퀀스

```
1. [User]       Tap on screen (ShapeDrawing 모드)
2. [UGL]        onShapeTap(screenOffset) 콜백
3. [EC]         Screen → Content → EMU 변환
4. [EC]         shapeViewModel.hitTest(emuX, emuY)
5. [SVM]        shapeEngine.findShapeAt(x, y) → ShapeElement or null
6a. [SVM]       if found: selectShape(shapeId) → _shapeMode = SELECTED
6b. [SVM]       if not found: deselectShape() → _shapeMode = IDLE
7. [ShapeLayer] selectedShapeElement != null → renderHandles()

8. [User]       Drag on selected shape
9. [UGL]        Screen → Content → EMU delta 계산
10. [EC]        shapeViewModel.moveSelectedShape(deltaX, deltaY)
11. [SVM]       _shapeMode = MOVING → shapeEngine.applyTransform(id, move)
12. [SEng]      shape.copy(transform=combined) → parent.removeElement → parent.addElement
13. [SVM]       refreshSelectedShape() → _shapeMode = SELECTED
14. [TextLayer] Recomposition → RenderingPipeline → ShapeRenderer
```

---

## 10. 작업 분해 (Task Breakdown)

### 10.1 Phase 구조

본 Shape Module 구현은 단일 Phase 내에서 Stage 단위로 진행합니다. 총 12개 Stage로 구성됩니다.

### 10.2 Stage 목록

| Stage | 제목 | 의존성 | 난이도 | 예상 LOC |
|-------|------|--------|--------|---------|
| 1 | Domain 모델 생성 | 없음 | 중 | ~350 |
| 2 | ShapeEngine 구현 | Stage 1 | 중 | ~200 |
| 3 | Paragraph.addElement 확장 | Stage 1 | 하 | ~15 |
| 4 | ShapeRenderer 구현 | Stage 1 | 상 | ~350 |
| 5 | RenderingPipeline 통합 | Stage 2, 4 | 중 | ~50 |
| 6 | ShapeViewModel 구현 | Stage 2 | 중 | ~300 |
| 7 | ShapeLayer Compose 구현 | Stage 4, 6 | 중 | ~80 |
| 8 | DI 통합 (EditorDependencies, ViewModelModule) | Stage 2, 4, 6 | 중 | ~60 |
| 9 | DefaultGestureManager 확장 | Stage 6 | 중 | ~80 |
| 10 | EditorCanvas/UnifiedGestureLayer 통합 | Stage 7, 8, 9 | 상 | ~120 |
| 11 | 단위 테스트 | Stage 1-6 | 중 | ~500 |
| 12 | 통합 테스트 및 검증 | Stage 1-10 | 상 | ~200 |

### 10.3 Stage 상세

---

#### Stage 1: Domain 모델 생성

**목표**: Shape Module의 도메인 모델 클래스를 생성합니다.

**생성 파일**:
- `domain/shape/model/PointEMU.kt`
- `domain/shape/model/ShapeType.kt`
- `domain/shape/model/ShapeGeometry.kt`
- `domain/shape/model/ShapeStyle.kt` (LineStyle, FillStyle, FillType, LineDash, LineCap, LineJoin 포함)
- `domain/shape/model/ShapeTransform.kt`
- `domain/shape/model/HandlePosition.kt`
- `domain/shape/model/ShapeElement.kt`

**완료 기준**:
- 모든 data class에 `@Serializable` 어노테이션
- ShapeElement에 `@SerialName("ShapeElement")` 설정
- ShapeElement.validate(), containsPoint(), getHandleAt() 구현
- ShapeGeometry.calculateBounds(), normalizedVertices() 구현
- 컴파일 성공

---

#### Stage 2: ShapeEngine 구현

**목표**: 도형 CRUD 도메인 로직을 구현합니다.

**생성 파일**:
- `domain/shape/ShapeEngine.kt` (인터페이스)
- `domain/shape/ShapeEngineImpl.kt` (구현체)

**완료 기준**:
- createShape(), getShape(), getAllShapes(), getShapesInParagraph() 구현
- updateGeometry(), updateStyle(), applyTransform() 구현
- deleteShape(), findShapeAt() 구현
- Document 순회 패턴 (renderHandwritingLayer 참조)

---

#### Stage 3: Paragraph.addElement 확장

**목표**: Paragraph의 양방향 참조에 ShapeElement 처리를 추가합니다.

**변경 파일**:
- `domain/document/model/Paragraph.kt`

**변경 내용**:
- `addElement()`: ShapeElement의 parentParagraph 설정 추가
- `removeElement()`: ShapeElement의 parentParagraph 해제 추가
- `removeElementAt()`: 동일

**완료 기준**:
- 기존 Run, DrawingElement 동작 변경 없음 (역호환성)
- ShapeElement 추가/제거 시 parentParagraph 올바르게 설정/해제

---

#### Stage 4: ShapeRenderer 구현

**목표**: Canvas 기반 도형 렌더러를 구현합니다.

**생성 파일**:
- `presentation/shape/rendering/ShapeRenderer.kt`

**완료 기준**:
- renderShapeElement() 구현 (6개 도형 타입)
- renderLiveShape() 구현
- renderHandles() 구현
- LRU Path 캐시 (100개)
- Paint 풀링 (linePaint, fillPaint)
- 화살표 머리 렌더링
- DashPathEffect 지원

---

#### Stage 5: RenderingPipeline 통합

**목표**: RenderingPipeline에 ShapeRenderer를 통합합니다.

**변경 파일**:
- `presentation/rendering/RenderingPipeline.kt`

**변경 내용**:
- 생성자에 `shapeRenderer: ShapeRenderer? = null` 파라미터 추가
- `renderShapeLayer()` private 메서드 추가
- `renderDocumentOnlyWithTransform()` 내에서 `renderShapeLayer()` 호출 추가

**완료 기준**:
- shapeRenderer가 null이면 기존 동작과 완전히 동일 (역호환성)
- ShapeElement가 포함된 Document 렌더링 시 도형 표시

---

#### Stage 6: ShapeViewModel 구현

**목표**: 도형 상태 관리 ViewModel을 구현합니다.

**생성 파일**:
- `application/viewmodel/ShapeViewModel.kt` (ShapeMode, LiveShapeState 포함)

**완료 기준**:
- ShapeMode 상태 머신 (IDLE, DRAWING, SELECTED, MOVING, RESIZING, ROTATING)
- startDrawing(), updateDrawing(), commitShape(), cancelDrawing()
- selectShape(), deselectShape(), deleteSelectedShape()
- moveSelectedShape(), resizeSelectedShape(), rotateSelectedShape()
- hitTest() 구현
- 모든 StateFlow 올바르게 업데이트

---

#### Stage 7: ShapeLayer Compose 구현

**목표**: Compose ShapeLayer를 구현합니다.

**생성 파일**:
- `presentation/compose/screens/layers/ShapeLayer.kt`

**완료 기준**:
- liveShapeState 렌더링 (Canvas Transform 적용)
- selectedShapeElement 핸들 렌더링
- InkLayer 패턴과 일관된 구조

---

#### Stage 8: DI 통합

**목표**: Koin DI에 Shape Module 의존성을 등록합니다.

**변경 파일**:
- `di/EditorDependencies.kt` - shapeEngine, shapeRenderer 프로퍼티 추가
- `di/ViewModelModule.kt` - ShapeRenderer factory, ShapeEngine factory, ShapeViewModel viewModel, EditorDependencies factory 변경, RenderingPipeline factory 변경

**완료 기준**:
- EditorDependencies에서 shapeEngine, shapeRenderer 접근 가능
- ShapeViewModel이 Koin에서 주입 가능
- RenderingPipeline에 shapeRenderer 주입
- 기존 ViewModel 주입 정상 동작 (역호환성)

---

#### Stage 9: DefaultGestureManager 확장

**목표**: ShapeDrawing 모드의 제스처 처리를 구현합니다.

**변경 파일**:
- `presentation/input/gesture/DefaultGestureManager.kt`
- `presentation/input/gesture/GestureState.kt` (ShapeDrawing 상태 추가)
- `presentation/input/gesture/GestureAction.kt` (Shape 액션 추가)

**완료 기준**:
- ShapeDrawing 모드에서 Touch Down → ShapeDrawStart 액션
- Touch Move → ShapeDrawMove 액션
- Touch Up → ShapeDrawEnd 액션
- Tap → ShapeTap 액션
- 기존 TextInput, HandwritingInput 모드 동작 변경 없음

---

#### Stage 10: EditorCanvas/UnifiedGestureLayer 통합

**목표**: EditorCanvas에 ShapeLayer를 배치하고, UnifiedGestureLayer에 도형 콜백을 추가합니다.

**변경 파일**:
- `presentation/compose/screens/EditorCanvas.kt` - ShapeLayer 추가 (zIndex 2.5f), ShapeViewModel 파라미터 추가
- `presentation/compose/screens/layers/UnifiedGestureLayer.kt` - 도형 콜백 파라미터 추가 (onShapeDrawStart, onShapeDrawMove, onShapeDrawEnd, onShapeTap)

**완료 기준**:
- ShapeLayer가 zIndex(2.5f)에 올바르게 배치
- 도형 그리기 입력이 ShapeViewModel로 전달
- 좌표 변환 (Screen → Content → EMU) 올바르게 적용
- 기존 텍스트/손글씨 입력 동작 변경 없음

---

#### Stage 11: 단위 테스트

**목표**: Domain Layer 및 Application Layer 단위 테스트를 작성합니다.

**생성 파일**:
- `test/.../domain/shape/model/ShapeElementTest.kt`
- `test/.../domain/shape/model/ShapeGeometryTest.kt`
- `test/.../domain/shape/model/ShapeTransformTest.kt`
- `test/.../domain/shape/ShapeEngineImplTest.kt`
- `test/.../application/viewmodel/ShapeViewModelTest.kt`

**테스트 항목**:
- ShapeElement: validate(), containsPoint() (6타입), getHandleAt()
- ShapeGeometry: calculateBounds(), normalizedVertices(), validate()
- ShapeTransform: isIdentity(), apply(), combine()
- ShapeEngineImpl: createShape, getShape, updateGeometry, updateStyle, applyTransform, deleteShape, findShapeAt
- ShapeViewModel: 상태 머신 전이, commitShape, selectShape, hitTest

---

#### Stage 12: 통합 테스트 및 검증

**목표**: 전체 데이터 흐름을 검증합니다.

**검증 항목**:
- 도형 생성 → Document 저장 → JSON 직렬화 → 역직렬화 → 렌더링
- 도형 선택 → 이동/크기 조절/회전 → 렌더링 업데이트
- RenderingPipeline으로 완성된 도형 렌더링
- ShapeLayer로 liveShape 실시간 렌더링
- 기존 텍스트/손글씨 기능 역호환성 확인
- InputMode 전환 (TextInput ↔ HandwritingInput ↔ ShapeDrawing) 정상 동작

---

## 11. 성능 고려사항

### 11.1 렌더링 성능

| 최적화 기법 | 적용 위치 | 효과 |
|------------|----------|------|
| Path 캐시 (LRU 100) | ShapeRenderer | 도형 Path 재계산 방지, 캐시 히트 시 0ms |
| WeakReference | ShapeRenderer pathCache | 메모리 압박 시 GC 자동 회수 |
| Paint 풀링 | ShapeRenderer linePaint/fillPaint | Paint 생성 비용 제거 (GC 압박 감소) |
| Viewport 기반 렌더링 | RenderingPipeline | 화면 밖 도형 렌더링 스킵 (향후 추가) |
| liveShape 분리 렌더링 | ShapeLayer (Z=2.5) | 실시간 도형만 리컴포지션 |

### 11.2 메모리 고려

- ShapeElement는 data class (불변) → GC 친화적
- Path 캐시 최대 100개 (HandwritingRenderer와 동일)
- ShapeRenderer 단일 인스턴스 (EditorDependencies에서 공유)

### 11.3 120Hz 프레임 목표

- liveShape 렌더링: Path 생성 + drawPath 1회 → 예상 < 1ms
- 완성 도형 렌더링: 캐시된 Path 사용 → 도형당 < 0.5ms
- 100개 도형 시 총 렌더링 시간: < 50ms (향후 viewport 최적화로 개선)

---

## 12. 관련 문서

### 상위 문서
- [Shape Module HLD v1.2](/Docs/HLD/Modules/Shape/shape-module-hld-v1.2)
- [Master HLD v1.0](/Docs/HLD/Master/docunote-master-hld-v1.0)

### 참조 Module HLD
- [Handwriting Module HLD v1.0](/Docs/HLD/Modules/Handwriting/handwriting-module-hld-v1.0)
- [Rendering Module HLD v1.0](/Docs/HLD/Modules/Rendering/rendering-module-hld-v1.0)
- [Layout Module HLD v1.0](/Docs/HLD/Modules/Layout/layout-module-hld-v1.0)

### Investigation Worklog
- [DOCUNOTE-21 Investigation](/Worklogs/202603/05/103353-DOCUNOTE-21-design-architect-도형모듈-Investigation)
- [DOCUNOTE-21 추가 Investigation](/Worklogs/202603/12/093828-DOCUNOTE-21-design-architect-Shape-Module-추가Investigation)

### 참조 표준
- ISO/IEC 29500 (Office Open XML) - DrawingML Shape 구조

### 관련 Jira 이슈
- [DOCUNOTE-21](https://starpiecenet.atlassian.net/browse/DOCUNOTE-21): 도형 모듈 구현

---

**문서 끝**
