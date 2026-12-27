# Typen (타이픈)

문서처럼 정리하고 노트처럼 쓰는 태블릿 필기 앱입니다.

키보드로 쓴 글과 펜으로 쓴 손글씨를 한 페이지에 함께 담습니다. 강의 노트의 본문은 타자로 깔끔하게 정리하고, 그 위에 수식 · 그림 · 메모를 펜으로 자유롭게 더하는 식입니다. 이름은 Type + Pen 에서 왔습니다.

- **글은 문서처럼** — 서식 · 문단 정렬 · 줄 간격을 주고, 내용이 넘치면 다음 페이지로 이어집니다. 용지 크기 · 방향 · 여백은 페이지마다 정합니다.
- **손글씨는 노트처럼** — 펜 · 필압 펜 · 형광펜 · 지우개로 페이지 어디에나 씁니다. 확대해도 선이 깨지지 않습니다.
- **수식 · 도형 · 이미지** — typst 문법으로 수식을 넣고, 선 · 사각형 · 화살표 같은 도형과 이미지를 놓아 옮기고 돌립니다.
- **올가미로 한꺼번에** — 손글씨 · 도형 · 이미지를 함께 골라 옮기거나 복사합니다.
- **어느 기기에서나 같은 모습** — 폰트를 앱에 내장하고 손글씨를 같은 방식으로 그려, 다른 태블릿에서 열어도 줄바꿈 · 쪽수까지 같습니다. PDF 로 내보내도 화면과 같습니다.
- **오프라인 · 로컬 저장** — 문서는 기기 안에만 저장되고, `.typen` 파일로 내보내 옮길 수 있습니다.

> 개발 중입니다. Android 12 이상의 10인치 이상 태블릿, 가로 방향에서 동작하며, 스타일러스와 하드웨어 키보드를 함께 쓰는 환경을 기준으로 만듭니다.

## 저장소 구조

| 경로 | 내용 |
|---|---|
| [`app/`](app/) | Android 앱 — 아직 모듈로 나누지 않은 소스(`src/main`), JVM 단위 테스트(`src/test`), 계측 테스트(`src/androidTest`) |
| [`core/`](core/) | 여러 기능이 함께 쓰는 모듈 — 문서 모델(`document`), 레이아웃 계산(`layout`), 텍스트 측정과 폰트(`typography`), 렌더링(`rendering`), 수식 엔진과 Rust 크레이트(`formula`), 파일 저장(`storage`), 테마와 공용 화면 부품(`ui`), 테스트 환경(`testing`) |
| [`platform/`](platform/) | 앱의 내용을 모르는 기반 모듈 — 로깅 |
| [`source-gate/`](source-gate/) | 저장소 전체의 소스 · 빌드 파일을 검사하는 테스트 |
| [`build-logic/`](build-logic/) | 모듈이 함께 쓰는 빌드 설정 |
| [`benchmark/`](benchmark/) | 프레임 시간 측정 모듈 (Macrobenchmark) |
| [`docs/`](docs/README.md) | 설계 문서 — 시스템 개요, 모듈 Spec, 아키텍처 결정 기록(ADR), 테스트 전략 |
| [`tools/`](tools/) | 저장소 도구 — 문서 게이트 · ADR 원장 생성기, 단위 테스트 결과 집계, 시험 문서 생성기, 측정 결과 정리 |
| [`CONTRIBUTING.md`](CONTRIBUTING.md) | 개발 환경, 이슈 · 브랜치 · 커밋 · PR 규약 |

## 개발

JDK 25, Android SDK · NDK, Rust(cargo-ndk)가 필요합니다. 판과 설정은 [`CONTRIBUTING.md`](CONTRIBUTING.md#1-개발-환경)에 있습니다. 저장소 루트에서 실행합니다.

```sh
./gradlew assembleDebug          # 디버그 APK 빌드 (수식 엔진 Rust 라이브러리 포함)
./gradlew test                   # 모든 모듈의 JVM 단위 테스트
python3 tools/docs_gate.py       # 문서 게이트
```

## 문서

설계 문서는 [`docs/README.md`](docs/README.md)부터 읽으면 됩니다. 시스템 전체 그림은 [`docs/Overview.md`](docs/Overview.md), 모듈별 계약은 [`docs/Specs.md`](docs/Specs.md), 결정 기록은 [`docs/Decisions.md`](docs/Decisions.md)에 있습니다.

## 라이선스

앱 자체의 라이선스는 아직 정하지 않았습니다. 앱에 포함된 폰트 · 아이콘 · 라이브러리의 고지는 [`app/src/main/assets/LICENSE.txt`](app/src/main/assets/LICENSE.txt)에 있습니다.
