# ADR-0277: 이미지 crop 은 source 분율 공간의 평행사변형으로 표현하고 .dnote 형식을 4.0 으로 올리며, committed 렌더를 clip 과 행렬의 한 경로로 둔다

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-10-17 |
| 이슈 | DOCUNOTE-324 |
| 관련 모듈 | Image (`ImageCrop` 모델 · committed 렌더), Document Management (`.dnote` 형식 버전 · reader 판 선택 · Import 검사), Element Control (crop 산식), Text Editor (문서 검증 advisory) |
| 대체 | — |

## Context

이미지 crop 은 `ImageCrop` 의 정규화 분율 네 개(`left` · `top` · `right` · `bottom`, 계약 `0 ≤ left < right ≤ 1` · `0 ≤ top < bottom ≤ 1`)로 저장되었다. 이 값은 이미지 원본 전체가 놓이는 사각형(source rect)에 축 정렬된 잘린 사각형(crop rect)만 표현한다. committed 렌더는 분율을 소스 픽셀 `Rect` 로 반올림해 `drawBitmap(src, dst)` 한 번으로 그렸고, 화면 · PDF · 썸네일이 이 한 지점을 공유한다.

자르기 모드에서 crop rect 를 이미지는 화면에 둔 채 돌리게 되면서(ADR-0276) source rect 가 crop rect 에 대해 기운 상태를 저장하고 그려야 한다. 처음 검토한 표현은 분율 네 개를 "기울기를 되돌린 축 기준 crop rect" 로 읽고 기울기 각도 하나를 더하는 것이었다. 그런데 비균일 scale 로 저장된 구 문서의 이미지는 crop rect 를 돌리면 element 로컬 source 가 전단된 평행사변형이 되어, 사각형 + 각도로는 그 상태를 담지 못한다. 또 자르기 모드 밖 리사이즈는 crop rect 기준(반대편 고정)이어야 한다(사용자 확정: "사용자가 보는 건 crop이 완료된 이미지 … crop rect 기준을 지키면 돼") — 다만 기운 crop 의 한 축 리사이즈는 이미지를 전단하므로 제공하지 않는다(결정 2).

`.dnote` 형식 Spec 의 bump 정책은 "새 필드 추가(default 있음)" 만 minor 로, 기존 필드의 시맨틱 변경을 major 로 정한다. reader 는 manifest 의 Major 로 판을 고르고 같은 Major 의 다른 minor 는 모르는 키를 버리고 읽는다.

## Decision Drivers

- 덮임(source rect 가 crop rect 를 다 덮음)을 저장 값 차원에서 검사할 수 있어야 한다
- 자르기 모드 밖 이동 · 리사이즈 · 회전은 crop 을 다시 계산하지 않아야 한다 — 리사이즈는 crop rect 기준으로 반대편 고정을 지키고, 이미지를 전단하지 않는다
- 기울지 않은 crop 의 저장 값 · 산식 · 가드가 그대로 성립해야 한다
- 구 앱이 새 파일을 잘못 그리거나 값을 바꿔 저장하지 않아야 한다(데이터 무결성)
- 세 매체가 한 렌더 지점을 공유하고, 기울기가 0 에 붙고 떨어질 때 내용이 튀지 않아야 한다

## Considered Options

- 표현: A 분율 네 개 + source 기울기 각도 / B source 분율 공간의 평행사변형 — 꼭짓점 셋(기존 네 값 + 오프셋 둘) / C source 배치를 element 로컬 EMU affine(숫자 여섯)으로 저장
- 형식 bump: A minor 3.1 — 정책 예외 / B major 4.0
- 무-crop 접기: A 분율이 전체면 접음(현행) / B 꼭짓점이 항등일 때만 접음
- committed 렌더: A 기울지 않으면 소스 `Rect` 경로, 기울면 clip 경로 / B crop rect clip + 행렬로 그린 부분 비트맵 한 경로

## Decision Outcome

채택: 표현 B · 형식 B · 접기 B · 렌더 B.

1. **표현** — crop rect 의 왼쪽 위 · 오른쪽 위 · 왼쪽 아래 꼭짓점을 source 분율 공간으로 옮긴 평행사변형을 저장한다. TL = `(left, top)`, TR = `(right, top + topRightDy)`, BL = `(left + bottomLeftDx, bottom)` — 오프셋 둘(기본 0)이 새 필드다. 오프셋이 0 이면 지금 뜻과 정확히 같다. 덮임은 "네 꼭짓점이 모두 `[0, 1]²` 안" 이다. 방향은 꼭짓점 대응으로 담겨 180° 돈 source 는 `left = 1 · right = 0` 처럼 기록되고 순서를 보정하지 않는다.
2. **조작별 값** — 자르기 모드 밖 이동 · 리사이즈 · element 회전은 `bounds` · `transform` 만 바꾸고 crop 을 그대로 둔다. 평행사변형이 crop rect 에 붙어 있으므로 리사이즈는 보정 없이 crop rect 기준(반대편 고정)으로 크기를 바꾼다. crop rect 가 이미지 축에 나란하면(0 · 90 · 180 · 270°) 꼭짓점(종횡비 고정) · 변 중점 리사이즈 모두이고, 기울어 있으면 꼭짓점 리사이즈만이다 — 한 축(변 중점) 리사이즈는 기운 source 를 crop rect 축으로 늘려 이미지를 전단하므로 그 핸들을 내지 않는다(판정 술어 `ImageCrop?.isAlignedToImageAxes` 하나 — 핸들 판정 · 그림이 같은 집합). 꼭짓점 리사이즈는 균일 배율이라 전단이 없다. 자르기 모드의 crop 마크 · 회전 · crop rect 이동은 이미지를 화면에 둔 채 crop rect 를 바꿔(회전이면 element 회전도) 평행사변형을 다시 구한다.
3. **형식 4.0** — `.dnote` 형식을 3.0 에서 4.0 으로 올린다. 기존 필드의 뜻이 바뀌기 때문이다 — `right` 는 TR 꼭짓점 x, `bottom` 은 BL 꼭짓점 y 로 읽히고 순서 계약이 풀린다. 컨테이너 구조는 바뀌지 않으므로 3.x 판 reader 가 Major 3 · 4 를 함께 읽고, 그 Major 집합은 한 곳에 둔다. 3.0 파일은 계속 열리고(오프셋 키 없음 → 0) 다시 저장하면 4.0 으로 기록된다.
4. **접기** — 무-crop(`null`) 표현은 꼭짓점이 항등(`(0,0)(1,0)(0,1)` ± 허용 오차)일 때만 쓴다. 180° 처럼 방향만 다른 전체 crop 은 접지 않는다.
5. **committed 렌더** — crop 이 있으면 element transform 안에서 crop rect 로 clip 하고, source 배치 행렬로 평행사변형의 비트맵 픽셀 경계 상자(바깥 반올림)만 그린다. 기울기와 무관하게 한 경로다.

근거:

- 표현: A 는 구 문서 비균일 scale 의 전단된 source 를 담지 못한다. C 는 리사이즈 · 이동마다 crop 을 함께 고쳐야 해 "crop rect 기준" 이 산식 보정이 된다. B 는 crop rect 에 붙은 값이라 보정이 필요 없고 덮임이 저장 값의 범위 검사로 떨어진다.
- 형식: 초안은 minor 3.1 이었다. 검증에서 이 변경이 기존 필드의 시맨틱 변경이라 형식 정책상 major 대상임이 드러났다 — 기본값 있는 `style` 을 더한 v2.6 은 구 reader 가 키를 버려도 기존 필드 뜻이 그대로였지만 이 변경은 그렇지 않다. minor 로 두면 구 앱(3.x reader)이 오프셋을 버리고 남은 네 값을 그린다. 기운 crop 은 축 정렬 사각형을 늘인 그림이 되고, 90° 넘게 돌린 crop(`left > right`)은 소스 `Rect` 반올림 clamp 로 1 소스 픽셀 띠를 늘인 그림이 된다. 구 앱에서 그 이미지를 자르면 순서 보정으로 값이 바뀐 채 저장된다. major 는 구 앱이 "더 새로운 버전의 앱에서 만든 문서입니다" 로 열기를 거부해 데이터를 바꾸지 않는다. minor 는 정책 예외를 새로 두어야 해 기각했다.
- 렌더: 소스 `Rect` 경로는 분율을 정수 픽셀로 반올림하고 clip 경로는 반올림하지 않아, 두 경로를 오가면 기울기가 0 에 붙고 떨어질 때 변이 최대 반 소스 픽셀 × 확대비만큼 튄다. 부분 비트맵만 넘겨 PDF 에 실리는 이미지 데이터를 crop 범위 근처로 묶는다.

## Consequences

- (+) 리사이즈 · 이동 · element 회전 산식이 바뀌지 않는다. 기울지 않은 crop 의 저장 값 · 동작이 그대로다.
- (+) 구 앱은 새 파일을 잘못 그리거나 고쳐 저장하지 않고 열기를 거부한다.
- (+) 세 매체가 한 렌더 경로를 공유하고, 기울기 0 경계에서 경로 전환이 없다.
- (−) 4.0 으로 저장한 문서는 3.x 앱에서 열 수 없다. 앱 배포 전이라 영향은 개발 기기의 구 빌드뿐이다.
- (−) 기울지 않은 crop 의 그림도 소스 픽셀 반올림이 없어져 이전보다 최대 반 소스 픽셀 × 확대비만큼 다를 수 있다 — 이전이 근사, 새 경로가 정확한 쪽이다.
- (−) 기운 crop 이미지는 변 중점(한 축) 리사이즈가 없다 — 한 축으로 늘리려면 자르기 모드에서 crop rect 를 이미지 축에 스냅으로 붙여 나란하게 둔 뒤 한다.
- (−) 비균일 scale 로 저장된 구 이미지는 자르기 모드에서 crop rect 를 돌리면 element 로컬 source 가 전단된 평행사변형이 된다(화면의 이미지는 그대로) — 리사이즈 첫 회가 scale 을 1 로 되돌리므로 리사이즈 전의 구 문서에만 해당한다.

## 근거 기록

- 이슈: [DOCUNOTE-324](https://starpiecenet.atlassian.net/browse/DOCUNOTE-324) / commit: 등재 시점 topic 기점 `b0bdfa63d` (분율 네 개 `ImageCrop` · 순서 보정 `ImageCropGeometry.normalizeAndFold` · 소스 `Rect` 반올림 `ImageRendererImpl.cropToSrcRect` · 형식 `DnoteFormatVersion.CURRENT = 3.0`)
- 사용자 확정(2026-10-17): 기울인 이미지의 리사이즈는 반대편 고정 · crop rect 기준(변 중점 핸들 처분 선택지를 철회하고 보정으로 해소)
- 사용자 확정(2026-10-18, Iteration 03 — 위 철회의 부분 철회): "추가로 D4 부분 철회. 90도 배수에서만 모서리 리사이즈를 제공한다." · 기준 "crop rect 와 이미지 사이 (Recommended)" · 기울면 "꼭짓점은 비율 고정으로"(변 중점 숨김). 구현 topic `5dd640323`(정정 `1deb3ccc5`) — `ImageCrop?.isAlignedToImageAxes` · `HandlePosition.boundsHandlePositions(…, includeEdgeMidpoints)`
- 경위: 형식 bump 는 설계 초안이 minor 3.1 이었고, 설계 검증이 형식 정책상 시맨틱 변경(major)으로 판정해 major 4.0 으로 확정했다
- 관련 결정: [ADR-0276](/Decisions/ADR-0276-이미지자르기모드의회전은croprect를돌리고이미지는화면에고정하며croprect드래그는source안에서옮긴다)(자르기 모드 crop rect 회전 — 이 표현의 소비자) · [ADR-0215](/Decisions/ADR-0215-문서원본의문서값밖보유와페이지단위컨테이너형식30)(형식 3.0 — 컨테이너 구조는 그대로, Major 판 선택 규칙 유지)
