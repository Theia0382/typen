# ADR-0254: page-local 좌표를 content 픽셀에 놓는 위치 계산은 공개 위치 합성 함수 하나가 맡는다 — 명목 위치 권위 `PositionCalculator` 폐지

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-10-14 |
| 이슈 | DOCUNOTE-311 |
| 관련 모듈 | Layout (좌표 변환), Rendering (화면 레이어 · 렌더 스택), UI 조립 (편집 캔버스), Handwriting (지우개 커서), Foundation (domain 의존 경계) |
| 대체 | — |

## Context

element · 텍스트 기하는 owner page 의 page-local EMU 로 저장되고, 화면 레이어는 그것을 페이지 원점이 더해진 content 픽셀에 놓아야 한다. 이 "위치 계산" 의 유일 권위로 문서가 지정한 것은 domain 의 `PositionCalculator` 였지만, 그 클래스는 hit test · 원점 · 역변환이 다른 모듈로 옮겨 간 뒤 EMU → 픽셀 스칼라 환산의 래퍼와 dpi 보유자만 남았다. 그 계약은 음수 page-local 을 거부하고 원점 없는 점만 냈다. 그런데 element 는 owner page 밖으로 돌출할 수 있어 음수 page-local 이 합법 입력이다. 그래서 위치 계산을 하는 소비자 여덟 곳(caret · 선택 하이라이트 · 조합 밑줄이 공유하는 사각형 변환, 선택 핸들, 지우개 커서, 되돌림 강조, 화면 밖 이미지 원본 보존, 가시 페이지 사각형, 뷰포트 기계 내부 두 곳 — 뷰포트 앵커의 목표점 · 커서 추종과 되돌림 노출의 화면 들임 사각형)이 스칼라 환산과 원점 가산을 각자 손으로 조립했고, 명목 권위의 변환을 실제로 쓰는 곳은 셋뿐이었다. 원점 산출 자체는 이미 단일 권위(`pageOriginContentPx`)였고, 갈라진 것은 원점 가산의 소재와 dpi 의 출처였다. 명목 권위의 정의역 검사(최대 EMU)는 디버그 빌드에서만 돌아 domain 이 앱 빌드 설정 클래스에 의존하는 유일한 지점이기도 했다.

## Decision Drivers

- SSoT — 좌표 산식과 공간 이동은 지정된 한 곳에서만 일어난다. 원점 차(`pageOriginDeltaEmu`)는 이미 공개 함수로 모였다
- 정의역 — page-local 의 음수는 합법이므로 위치 계산의 진입점은 음수를 받아야 한다
- 렌더 계약 보존 — 렌더러는 페이지 원점으로 평행 이동한 캔버스 안에서 page-local 을 스칼라 환산만 하는 분리 합성을 쓴다. 이 경로는 위치 계산이 아니다
- 레이어 경계 — 원점은 문서 · 배열 축에 달린 presentation 산출이라 domain 이 계산할 수 없고, domain 은 Android · 빌드 산출물에 의존하지 않는다
- 동작 무변경 — 화면 · PDF · 썸네일의 픽셀 결과가 비트 단위로 같아야 한다

## Considered Options

- A: 명목 권위 확장 — `PositionCalculator` 를 음수 수용 · 원점 인자 위치 API · 길이 환산 · dpi 단일 보유로 넓혀 렌더러 · 레이어의 직접 환산까지 모두 수렴. 렌더러의 분리 합성 계약을 바꾸고 렌더 경로 전체를 고쳐야 한다
- B: 등재 정정 + 명목 권위 폐지 — 권위를 "스칼라 환산 + 원점 권위 + 소비자 조립" 현행대로 적는다. 원점 가산의 산재를 계약으로 굳힌다
- C: 명목 권위 폐지 + 공개 위치 합성 함수 — page-local EMU 점 · 사각형을 원점 · dpi 인자로 content 픽셀에 놓는 순수 함수 하나(음수 수용)를 원점 권위 옆 presentation 에 두고 손 조립을 모두 이 함수로 수렴. 캔버스 안 스칼라 환산 · 길이 환산은 직접 호출을 정규 경로로 둔다
- D: 등재만 정정 — `PositionCalculator` 를 "page 안 텍스트 기하 전용" 으로 좁혀 남긴다. 정의역이 다른 두 진입점이 남는다

## Decision Outcome

채택: **C** (사용자 확정). 위치 계산 — page-local EMU 를 content 픽셀의 점 · 사각형으로 놓는 일 — 은 `presentation/layout` 의 공개 순수 함수 `pageLocalToContentPx` · `pageLocalRectToContentPx` 가 맡는다. 두 함수는 원점(`PointPx`)과 dpi 를 인자로 받고, 음수 · page 밖 입력을 그대로 받으며, 축마다 스칼라 환산 한 번 뒤 원점 덧셈 한 번의 순서로 계산한다. 원점은 기존 원점 권위가, 스칼라 환산은 `CoordinateSystem.emuToPixel` 이 계속 맡는다. 페이지 원점으로 평행 이동한 캔버스 안의 page-local 스칼라 환산, 길이 · 치수 환산, 뷰포트 기계 내부의 content-global 산식은 `CoordinateSystem` 직접 호출이 정규 경로다. `PositionCalculator` · `PositionCalculatorImpl` 은 삭제하고, 그 정의역 검사(`requireValidEMU` · 최대 EMU 상수)와 domain 의 빌드 설정 의존도 함께 없앤다.

## Consequences

- (+) 위치 계산의 공개 진입점이 하나가 되고, 그 정의역(음수 포함)이 실제 입력과 맞는다
- (+) 렌더러의 분리 합성 계약과 생성자는 이 결정으로 바뀌지 않는다
- (+) domain 이 Android · 앱 빌드 산출물에 의존하는 지점이 사라지고 빌드 종류에 따라 domain 동작이 달라지지 않는다
- (+) 한 합성 안에서 원점과 점이 같은 dpi 인자 하나로 환산된다(지우개 커서 · 되돌림 강조의 dpi 출처 혼합 해소)
- (−) 위치 합성 함수와 `CoordinateSystem` 직접 호출이 공존한다 — 경계는 "원점 가산이 필요한가" 이며, 캔버스 평행 이동 뒤의 환산에 새 함수를 쓰지 않는다
- (−) 명목 권위를 관측 지점으로 쓰던 테스트(선택 하이라이트 · 조합 밑줄 · caret 점멸 재구성 가드)는 다른 관측 수단으로 다시 짠다
- (−) 큰 page-local 값(손편집 대형 페이지)에 대한 디버그 빌드 전용 거부가 없어진다 — 릴리스 빌드와 같은 동작이 된다

## 근거 기록

- 이슈: [DOCUNOTE-311](https://starpiecenet.atlassian.net/browse/DOCUNOTE-311) / commit: 등재 시점 topic 기점 `5d9d6d709`
- 후속 기록 (2027-01-01): 채택 문단과 Consequences 의 스칼라 환산 권위 `CoordinateSystem.emuToPixel` 은 `document` 루트의 길이 값 타입 멤버 `Emu.toPx` 로 옮겨졌다. 위치 합성 함수(지금 `PointPx.fromPageLocal` · `RectPx.fromPageLocal`)가 축마다 스칼라 환산 한 번 뒤 원점 덧셈 한 번을 하는 것, 원점이 필요 없는 환산은 환산을 직접 부르는 것이 정규 경로라는 경계는 그대로다 — [ADR-0329](ADR-0329-길이는단위마다값타입으로나타내고환산은그타입의멤버가맡는다.md) ([#68](https://github.com/Theia0382/typen/issues/68), commit: 445745204)
