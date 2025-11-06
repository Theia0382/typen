# Compose Preview 가이드라인

**버전**: v1.0
**작성일**: 2025-11-05
**대상**: Docunote Android 개발팀

---

## 목차

1. [Preview 기본 원칙](#1-preview-기본-원칙)
2. [Multi-Preview Annotations 사용법](#2-multi-preview-annotations-사용법)
3. [Preview 베스트 프랙티스](#3-preview-베스트-프랙티스)
4. [Preview 성능 최적화](#4-preview-성능-최적화)
5. [팀 워크플로우](#5-팀-워크플로우)
6. [예시 코드](#6-예시-코드)
7. [문제 해결](#7-문제-해결)

---

## 1. Preview 기본 원칙

### 1.1 모든 Composable은 Preview를 가져야 합니다

**규칙**: 새로운 Composable 컴포넌트를 작성할 때는 **반드시 최소 1개 이상의 @Preview**를 함께 작성합니다.

**이유**:
- UI를 즉시 확인하여 개발 속도 향상
- 빌드/실행 없이 다양한 상태 테스트 가능
- 컴포넌트 API의 사용 예시로 활용
- 리팩토링 시 회귀 테스트로 활용

**예외**:
- Internal helper composables (private, 단순 로직만)
- 외부 데이터 소스 필요한 경우 (Mock 데이터 사용)

### 1.2 Preview는 항상 DocunoteTheme으로 래핑합니다

**올바른 예시**:
```kotlin
@Preview
@Composable
private fun MyComponentPreview() {
    DocunoteTheme {  // ✅ Theme으로 래핑
        MyComponent()
    }
}
```

**잘못된 예시**:
```kotlin
@Preview
@Composable
private fun MyComponentPreview() {
    MyComponent()  // ❌ Theme 없이 렌더링
}
```

**이유**: DocunoteTheme이 없으면 Material 3 디자인 토큰(색상, 타이포그래피 등)이 적용되지 않아 실제 앱과 다르게 보입니다.

### 1.3 Preview 함수는 private으로 선언합니다

```kotlin
@Preview
@Composable
private fun MyComponentPreview() {  // ✅ private
    // ...
}
```

**이유**: Preview 함수는 툴링 전용이며 프로덕션 코드에서 호출되지 않아야 합니다.

---

## 2. Multi-Preview Annotations 사용법

Docunote 프로젝트는 재사용 가능한 Multi-Preview Annotations를 제공합니다.

**위치**: `com.starpiece.docunote.ui.preview.PreviewAnnotations`

### 2.1 @LightDarkPreviews

**용도**: Light 모드와 Dark 모드를 동시에 프리뷰합니다.

**사용 시나리오**:
- 거의 모든 Composable 컴포넌트 (기본값으로 사용)
- 색상이 중요한 UI
- 테마 전환 테스트

**예시**:
```kotlin
import com.starpiece.docunote.ui.preview.LightDarkPreviews

@LightDarkPreviews
@Composable
private fun MyButtonPreview() {
    DocunoteTheme {
        MyButton(text = "Click Me")
    }
}
```

**효과**: 2개의 프리뷰가 생성됩니다 (Light Mode, Dark Mode)

**Before/After 비교**:
```kotlin
// Before: 중복된 코드
@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)

// After: 간결한 코드
@LightDarkPreviews
```

### 2.2 @FontScalePreviews

**용도**: Normal(1.0x)과 Large(1.5x) 폰트 스케일을 프리뷰합니다.

**사용 시나리오**:
- 텍스트가 많은 컴포넌트 (Card, List Item)
- 레이아웃이 복잡한 UI (텍스트 잘림 확인)
- 접근성 테스트가 중요한 컴포넌트

**예시**:
```kotlin
import com.starpiece.docunote.ui.preview.FontScalePreviews

@FontScalePreviews
@Composable
private fun MyCardPreview() {
    DocunoteTheme {
        MyCard(
            title = "Document Title",
            content = "This is a long text content..."
        )
    }
}
```

**효과**: 2개의 프리뷰가 생성됩니다 (Normal Font, Large Font)

**확인 사항**:
- 텍스트가 잘리지 않는지
- 버튼이 너무 작아지지 않는지
- 레이아웃이 깨지지 않는지

### 2.3 @TabletPreviews

**용도**: 10인치와 12인치 태블릿 화면 크기를 프리뷰합니다.

**사용 시나리오**:
- 화면 전체를 사용하는 Screen Composables
- 화면 크기에 따라 레이아웃이 변경되는 UI (반응형)
- 태블릿 전용 레이아웃 검증

**예시**:
```kotlin
import com.starpiece.docunote.ui.preview.TabletPreviews

@TabletPreviews
@Composable
private fun EditorScreenPreview() {
    DocunoteTheme {
        EditorScreen()
    }
}
```

**효과**: 2개의 프리뷰가 생성됩니다 (10-inch, 12-inch)

**참고**: Docunote는 태블릿 전용 앱이므로 Screen-level 컴포넌트는 반드시 이 Annotation을 사용하세요.

### 2.4 @CompletePreviews

**용도**: Light/Dark 모드 × Normal/Large 폰트 조합 (총 4개 프리뷰)을 생성합니다.

**사용 시나리오**:
- 출시 전 최종 검증
- 핵심 UI 컴포넌트 (Button, Card, TextField)
- 접근성이 매우 중요한 컴포넌트

**예시**:
```kotlin
import com.starpiece.docunote.ui.preview.CompletePreviews

@CompletePreviews
@Composable
private fun DocunoteButtonCompletePreview() {
    DocunoteTheme {
        DocunoteButton(text = "Important Action")
    }
}
```

**효과**: 4개의 프리뷰가 생성됩니다
- Light Mode + Normal Font
- Light Mode + Large Font
- Dark Mode + Normal Font
- Dark Mode + Large Font

**주의**: 4개의 프리뷰가 생성되므로 렌더링 시간이 길어집니다. 모든 컴포넌트에 사용하지 말고, 중요한 컴포넌트에만 선택적으로 사용하세요.

---

## 3. Preview 베스트 프랙티스

### 3.1 항상 Light/Dark 모드를 테스트하세요

**규칙**: 모든 Composable은 **최소한 @LightDarkPreviews**를 사용해야 합니다.

**이유**:
- 사용자는 언제든지 다크 모드로 전환할 수 있습니다
- 색상 대비 문제를 사전에 발견할 수 있습니다
- Material 3의 다이나믹 컬러가 올바르게 적용되는지 확인합니다

**기본 패턴**:
```kotlin
@LightDarkPreviews  // ✅ 기본값으로 사용
@Composable
private fun MyComponentPreview() {
    DocunoteTheme {
        MyComponent()
    }
}
```

### 3.2 다양한 상태를 프리뷰하세요

**권장**: 하나의 컴포넌트에 여러 상태를 보여주는 Preview 함수를 추가하세요.

**예시**:
```kotlin
// 기본 프리뷰
@LightDarkPreviews
@Composable
private fun DocunoteButtonPreview() {
    DocunoteTheme {
        DocunoteButton(text = "Normal")
    }
}

// 상태별 프리뷰
@LightDarkPreviews
@Composable
private fun DocunoteButtonStatesPreview() {
    DocunoteTheme {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DocunoteButton(text = "Enabled", enabled = true)
            DocunoteButton(text = "Disabled", enabled = false)
            DocunoteButton(text = "Loading", isLoading = true)
            DocunoteButton(text = "With Icon", icon = { Icon(...) })
        }
    }
}
```

**테스트할 상태**:
- Enabled / Disabled
- Loading / Success / Error
- Empty / Content / Full
- With Icon / Without Icon

### 3.3 에러 상태와 엣지 케이스를 프리뷰하세요

**권장**: 정상 상태뿐만 아니라 에러 상태와 엣지 케이스도 프리뷰하세요.

**예시**:
```kotlin
// 에러 상태 프리뷰
@LightDarkPreviews
@Composable
private fun DocunoteTextFieldErrorPreview() {
    DocunoteTheme {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            DocunoteTextField(
                value = "",
                onValueChange = {},
                label = "Empty Field",
                isError = false
            )

            DocunoteTextField(
                value = "Invalid input",
                onValueChange = {},
                label = "Error Field",
                isError = true,
                errorMessage = "This field contains invalid characters"
            )
        }
    }
}
```

**테스트할 엣지 케이스**:
- 빈 문자열
- 매우 긴 텍스트
- 특수 문자/이모지
- 에러 메시지 표시

### 3.4 Preview 파라미터를 활용하세요

**권장**: `@Preview` 파라미터를 사용하여 프리뷰 환경을 세밀하게 제어하세요.

**유용한 파라미터**:
```kotlin
@Preview(
    name = "My Component - Custom Width",
    widthDp = 400,           // 고정 너비
    heightDp = 200,          // 고정 높이
    showBackground = true,    // 배경 표시
    backgroundColor = 0xFFFFFFFF,  // 배경 색상
    fontScale = 1.5f,        // 폰트 스케일
    locale = "ko",           // 로케일
    uiMode = Configuration.UI_MODE_NIGHT_YES  // 다크 모드
)
@Composable
private fun MyComponentCustomPreview() {
    // ...
}
```

### 3.5 Preview 네이밍 규칙

**규칙**: 일관된 네이밍으로 Preview 함수를 작성하세요.

**패턴**:
```kotlin
// 기본 프리뷰: {ComponentName}Preview
@LightDarkPreviews
@Composable
private fun DocunoteButtonPreview() { ... }

// 상태별 프리뷰: {ComponentName}{State}Preview
@LightDarkPreviews
@Composable
private fun DocunoteButtonDisabledPreview() { ... }

// 특정 시나리오: {ComponentName}{Scenario}Preview
@FontScalePreviews
@Composable
private fun DocunoteButtonLongTextPreview() { ... }
```

**Bad examples**:
- ❌ `Preview1()` - 의미 없는 이름
- ❌ `test()` - 용도 불명확
- ❌ `MyPreview()` - 컴포넌트 이름 없음

---

## 4. Preview 성능 최적화

### 4.1 무거운 연산은 피하세요

**문제**: Preview는 여러 번 재렌더링되므로 무거운 연산은 성능 저하를 유발합니다.

**Bad example**:
```kotlin
@Preview
@Composable
private fun BadPreview() {
    DocunoteTheme {
        val data = remember {
            // ❌ 복잡한 계산, 파일 I/O, 네트워크 호출
            processLargeDataset()
        }
        MyComponent(data)
    }
}
```

**Good example**:
```kotlin
@Preview
@Composable
private fun GoodPreview() {
    DocunoteTheme {
        // ✅ 간단한 Mock 데이터 사용
        val mockData = listOf("Item 1", "Item 2", "Item 3")
        MyComponent(mockData)
    }
}
```

### 4.2 Fake/Mock 데이터를 사용하세요

**권장**: Preview에서는 항상 가짜 데이터를 사용하세요.

**패턴**:
```kotlin
// Mock 데이터 객체 정의 (Preview 파일 또는 별도 파일)
object PreviewData {
    val sampleDocument = Document(
        id = "preview-1",
        title = "Sample Document",
        content = "This is preview content"
    )

    val sampleDocuments = List(5) { index ->
        Document(
            id = "preview-$index",
            title = "Document $index",
            content = "Content $index"
        )
    }
}

// Preview에서 사용
@Preview
@Composable
private fun DocumentCardPreview() {
    DocunoteTheme {
        DocumentCard(document = PreviewData.sampleDocument)
    }
}
```

### 4.3 Preview Composable은 간단하게 유지하세요

**규칙**: Preview 함수는 최소한의 로직만 포함해야 합니다.

**Good example**:
```kotlin
@Preview
@Composable
private fun SimplePreview() {
    DocunoteTheme {
        Surface {  // 배경 제공
            MyComponent(
                title = "Preview Title",
                onClick = {}  // 빈 람다
            )
        }
    }
}
```

**Bad example**:
```kotlin
@Preview
@Composable
private fun ComplexPreview() {
    val viewModel = viewModel<MyViewModel>()  // ❌ ViewModel 생성
    val state by viewModel.state.collectAsState()  // ❌ State 수집

    LaunchedEffect(Unit) {  // ❌ Side effect
        viewModel.loadData()
    }

    DocunoteTheme {
        MyComponent(state)
    }
}
```

### 4.4 @CompletePreviews는 선택적으로 사용하세요

**권장**: 4개의 프리뷰를 생성하는 `@CompletePreviews`는 중요한 컴포넌트에만 사용하세요.

**사용 기준**:
- ✅ 핵심 UI 컴포넌트 (Button, Card, TextField)
- ✅ 출시 전 최종 검증
- ✅ 접근성이 매우 중요한 경우
- ❌ 모든 일반 컴포넌트 (과도한 렌더링 시간)

---

## 5. 팀 워크플로우

### 5.1 새로운 Composable 작성 시

**체크리스트**:
1. ✅ Composable 함수 구현
2. ✅ 최소 1개의 `@LightDarkPreviews` 추가
3. ✅ 다양한 상태를 보여주는 Preview 추가 (선택적)
4. ✅ Android Studio Preview 패널에서 렌더링 확인
5. ✅ Light/Dark 모드 모두 정상 렌더링 확인

### 5.2 PR 리뷰 시

**리뷰어 체크리스트**:
1. ✅ 모든 새로운 Composable에 Preview가 있는가?
2. ✅ Preview가 DocunoteTheme으로 래핑되어 있는가?
3. ✅ Light/Dark 모드가 모두 테스트되는가? (최소 @LightDarkPreviews)
4. ✅ Preview 함수가 private으로 선언되어 있는가?
5. ✅ Preview 네이밍이 일관되는가?

**리뷰 코멘트 예시**:
```
이 Composable에 @LightDarkPreviews를 추가해주세요.
Dark 모드에서 색상 대비를 확인해야 합니다.
```

### 5.3 Preview 렌더링 확인 방법

**Android Studio에서**:
1. Composable 파일을 연다
2. 우측 상단의 "Split" 또는 "Design" 탭 선택
3. Preview 패널에서 각 Preview 확인
4. Interactive Preview 모드로 전환하여 클릭 동작 테스트 (선택적)

**문제 발생 시**:
- Preview가 보이지 않으면: Build > Clean Project → Rebuild
- Android Studio 재시작
- Gradle Sync 다시 실행

### 5.4 CI/CD에서의 Preview 검증

**미래 계획**: Phase 2 이후 CI/CD 파이프라인에서 Preview 컴파일 검증을 추가할 예정입니다.

```bash
# Preview 컴파일 테스트 (계획)
./gradlew compileDebugAndroidTestKotlin
```

---

## 6. 예시 코드

### 6.1 Button Component 예시

```kotlin
package com.starpiece.docunote.ui.components

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.starpiece.docunote.ui.preview.FontScalePreviews
import com.starpiece.docunote.ui.preview.LightDarkPreviews
import com.starpiece.docunote.ui.theme.DocunoteTheme

@Composable
fun DocunoteButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled
    ) {
        Text(text)
    }
}

// ===== Preview =====

// 기본 프리뷰: Light/Dark 모드
@LightDarkPreviews
@Composable
private fun DocunoteButtonPreview() {
    DocunoteTheme {
        Surface {
            DocunoteButton(
                text = "Click Me",
                onClick = {}
            )
        }
    }
}

// 상태별 프리뷰
@LightDarkPreviews
@Composable
private fun DocunoteButtonStatesPreview() {
    DocunoteTheme {
        Surface {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DocunoteButton(text = "Enabled", onClick = {})
                DocunoteButton(text = "Disabled", onClick = {}, enabled = false)
            }
        }
    }
}

// 폰트 스케일 프리뷰 (접근성)
@FontScalePreviews
@Composable
private fun DocunoteButtonFontScalePreview() {
    DocunoteTheme {
        Surface {
            DocunoteButton(
                text = "Button with Long Text",
                onClick = {}
            )
        }
    }
}
```

### 6.2 Card Component 예시

```kotlin
package com.starpiece.docunote.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.ui.preview.CompletePreviews
import com.starpiece.docunote.ui.preview.LightDarkPreviews
import com.starpiece.docunote.ui.theme.DocunoteTheme

@Composable
fun DocunoteCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(modifier = modifier) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content
        )
    }
}

// ===== Preview =====

// 기본 프리뷰
@LightDarkPreviews
@Composable
private fun DocunoteCardPreview() {
    DocunoteTheme {
        Surface {
            DocunoteCard(modifier = Modifier.fillMaxWidth()) {
                Text("Card Title", style = MaterialTheme.typography.titleLarge)
                Spacer(modifier = Modifier.height(8.dp))
                Text("Card content", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

// 종합 프리뷰 (4가지 조합)
@CompletePreviews
@Composable
private fun DocunoteCardCompletePreview() {
    DocunoteTheme {
        Surface {
            DocunoteCard(modifier = Modifier.fillMaxWidth()) {
                Text("Document Title", style = MaterialTheme.typography.titleLarge)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "This is a longer text that demonstrates accessibility.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}
```

### 6.3 Screen Component 예시

```kotlin
package com.starpiece.docunote.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.starpiece.docunote.ui.preview.TabletPreviews
import com.starpiece.docunote.ui.theme.DocunoteTheme

@Composable
fun EditorScreen(
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(title = { Text("Docunote Editor") })
        // ... 화면 컨텐츠
    }
}

// ===== Preview =====

// 태블릿 화면 크기 프리뷰
@TabletPreviews
@Composable
private fun EditorScreenPreview() {
    DocunoteTheme {
        EditorScreen()
    }
}
```

---

## 7. 문제 해결

### 7.1 Preview가 렌더링되지 않아요

**증상**: Preview 패널이 비어있거나 "No Previews Found" 메시지 표시

**해결 방법**:
1. **Build > Clean Project** 실행
2. **Build > Rebuild Project** 실행
3. Android Studio 재시작
4. Gradle Sync 재실행 (File > Sync Project with Gradle Files)
5. Invalidate Caches (File > Invalidate Caches / Restart)

### 7.2 Preview에 색상이 올바르게 적용되지 않아요

**증상**: Preview가 Material 2처럼 보이거나 색상이 이상함

**원인**: DocunoteTheme으로 래핑하지 않았거나, Theme 정의에 문제가 있습니다.

**해결 방법**:
```kotlin
// ❌ Wrong
@Preview
@Composable
private fun MyPreview() {
    MyComponent()  // Theme 없음
}

// ✅ Correct
@Preview
@Composable
private fun MyPreview() {
    DocunoteTheme {  // Theme으로 래핑
        MyComponent()
    }
}
```

### 7.3 "Cannot resolve symbol 'LightDarkPreviews'"

**원인**: Import가 누락되었습니다.

**해결 방법**:
```kotlin
import com.starpiece.docunote.ui.preview.LightDarkPreviews
import com.starpiece.docunote.ui.preview.FontScalePreviews
import com.starpiece.docunote.ui.preview.TabletPreviews
import com.starpiece.docunote.ui.preview.CompletePreviews
```

### 7.4 Preview 렌더링이 너무 느려요

**원인**:
- 너무 많은 Preview가 동시에 렌더링됨
- Preview 함수에 무거운 연산 포함
- @CompletePreviews 과다 사용

**해결 방법**:
1. 필요한 Preview만 렌더링 (나머지는 주석 처리)
2. Mock 데이터 사용 (복잡한 연산 제거)
3. @CompletePreviews 사용 최소화
4. Preview 함수 간소화

### 7.5 Interactive Preview에서 클릭이 동작하지 않아요

**원인**: Interactive Preview 모드는 완전한 런타임 환경이 아닙니다.

**해결 방법**:
- Navigation, ViewModel, 복잡한 State는 Preview에서 제한적
- 간단한 UI 동작만 테스트 (버튼 클릭 시각 효과 등)
- 복잡한 동작은 실제 디바이스/에뮬레이터에서 테스트

### 7.6 Preview에서 "Failed to instantiate one or more classes"

**원인**:
- Preview 함수가 `private`이 아님
- Preview에서 Android API 호출 (Context, Resources 등)
- ViewModel이나 의존성 주입 사용

**해결 방법**:
1. Preview 함수를 `private`으로 선언
2. Android API 대신 Compose API 사용
3. ViewModel 대신 Mock State 사용
4. 의존성은 Preview에서 직접 생성하지 않고 파라미터로 전달

---

## 8. 추가 리소스

### 8.1 공식 문서
- [Jetpack Compose Preview 공식 문서](https://developer.android.com/jetpack/compose/tooling/previews)
- [Material 3 Design System](https://m3.material.io/)

### 8.2 Docunote 내부 문서
- [Compose 마이그레이션 계획](/Docs/Plan/Compose-Migration/Phase1-구현계획)
- [디자인 시스템 가이드](/Docs/Plan/Compose-Migration/Design-System-Guide) (예정)

### 8.3 팀 연락처
- Compose 관련 질문: #compose-migration Slack 채널
- 긴급 이슈: @android-team

---

## 변경 이력

| 버전 | 날짜 | 변경 내용 | 작성자 |
|------|------|----------|--------|
| v1.0 | 2025-11-05 | 초안 작성 | android-developer |
