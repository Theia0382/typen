# ADR-0222: 획 본문 · LOD 의 이진 부호와 무압축 항목 — `.dnote` 3.0 의 페이지별 획 원본 · 획 LOD 항목은 앱 정의 이진 부호로, 본문 · LOD 항목은 ZIP STORED 로 두고 저장은 옛 항목을 표준 ZIP API 바이트 복사로 옮겨 쓴다

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-10-10 |
| 이슈 | DOCUNOTE-348 |
| 관련 모듈 | Document Management (`.dnote` 형식 3.0 · 직렬화 · 컨테이너 세션), Library (이름 변경 · Import · 복구 기록), Handwriting (획 원본 · 획 LOD 의 저장 표현) |
| 대체 | — |

## Context

`.dnote` 형식 3.0 은 획 원본(점 좌표 · 필압 · 시각)을 페이지별 본문 항목에, 획 LOD 를 페이지별 LOD 항목에 나눠 두고, 열 때는 구조 · LOD 만 읽으며 저장은 메모리에 없는 원본을 옛 컨테이너의 항목에서 옮겨 쓴 뒤 원자 교체한다. 그 항목의 표현과 압축은 형식이 정할 몫이다.

손글씨 시험 문서(A4 100 쪽 · 획 10,000 · 점 999,321)에서 잰 크기다. 지금의 점 JSON 그대로 두면 본문은 원 크기 70.2 MB · DEFLATE 6 압축 15.6 MB, 획 LOD 는 13.5 MB · 5.7 MB 다. 원점 상대 좌표 차분 varint · 필압 float · 시각 차분 varint 의 이진 부호로 두면 본문 10.7 MB · 압축 8.5 MB, LOD(좌표 차분 + 필압 1 바이트) 5.1 MB · 4.5 MB 다. 지금 파일 전체는 15.9 MB 다.

표준 ZIP API(`java.util.zip`)는 STORED(무압축) 항목을 바이트 그대로 옮겨 쓸 수 있고, 그때 `ZipOutputStream` 이 CRC-32 를 다시 계산해 옛 항목의 손상을 잡는다. DEFLATED 항목은 압축 바이트 그대로 옮기는 방법이 없다 — `ZipFile` 은 풀린 스트림만 주고 `ZipOutputStream` 은 DEFLATED 를 언제나 다시 압축한다. 또 분할 · 병합으로 다른 페이지에 옮겨진 획은 저장 때 새 페이지 항목으로 획 단위로 옮겨야 한다.

## Decision Drivers

- 저장이 바뀌지 않은 원본을 해석하지 않고 옮겨 쓸 수 있어야 한다 — 항목째든 획 단위든
- 열 때 해석하는 양(구조 + LOD)이 작아야 한다
- 저장 CPU 가 저장소 잠금 안에서 문서 크기에 비례해 늘지 않아야 한다 — 화면 이탈 저장은 Main 을 막은 채 그 잠금을 기다린다
- 파일이 지금보다 크게 늘지 않아야 한다
- ZIP 쓰기를 직접 구현하거나 의존성을 더하지 않는다

## Considered Options

표현:

- A: 앱 정의 이진 부호 — 본문 · LOD 모두 획 레코드(원본 키 · 점 수 · 점 차분) 목록
- B: 지금의 점 JSON 을 페이지별 항목으로 — JSON 2 계층 원칙 유지, 압축 필수

압축 · 옮겨 쓰기:

- A: ZIP STORED · 무압축 — 표준 API 바이트 복사로 항목 · 레코드를 옮긴다
- B: ZIP STORED + 항목 안을 앱이 압축 — 크기는 C · D 와 같고 레코드 단위 복사는 풀고 다시 압축
- C: ZIP DEFLATED + 저장 때 풀고 다시 압축 — 저장마다 문서 전체 본문 · LOD 재압축이 잠금 안
- D: ZIP DEFLATED + 압축 바이트 그대로 옮기는 ZIP 쓰기 직접 구현 또는 외부 라이브러리

## Decision Outcome

채택: 표현 **A**, 압축 · 옮겨 쓰기 **A** (사용자 확정 2026-10-10 — 게이트 ① D1 = A · D2 = A). 같은 압축에서 이진 부호가 JSON 보다 본문 1.8 배 · LOD 1.3 배 작아 열기 해석이 가장 작고, 무압축으로도 파일(약 16.3 MB)이 지금(15.9 MB)과 비슷하다. STORED 는 표준 API 바이트 복사 하나로 항목째 · 레코드 단위 복사가 모두 되고 손상 검출이 따라온다. 압축하는 B · C · D 는 파일이 약 2.8 MB(17 %) 작지만, 레코드 복사에 압축 층이 들거나(B) 저장마다 전체 재압축이 잠금 안에 들거나(C) ZIP writer 를 직접 갖는다(D).

적용 형태:

1. 본문 · LOD 항목은 매직 · 부호 판 · 레코드 수 머리 뒤에 획 레코드(원본 키 · 길이 · 점 차분)를 둔다. 좌표는 element 원점 상대 EMU 그대로(본문 64 bit, LOD 32 bit), 필압 float 는 비트 그대로다. 모르는 부호 판 · 매직 · 길이 초과는 손상이다. 바이트 배치의 정본은 `.dnote` 형식 Spec 이다.
2. 구조 항목(`document.json` — 문서 · 텍스트 · 도형 · element 머리)과 manifest 는 JSON · DEFLATED 그대로다. 이진은 획 본문 · 획 LOD 두 항목 종류뿐이다.
3. 본문 · 획 LOD · 이미지 LOD · 이미지 원본 항목은 STORED 다. 옛 항목을 옮겨 쓸 때는 표준 API 로 바이트를 복사하고, 복사 중 CRC 재계산이 손상을 잡으면 그 저장은 원자 교체 전에 실패한다.

[ADR-0004](/Decisions/ADR-0004-dnote자체포맷채택) · [ADR-0003](/Decisions/ADR-0003-KotlinxSerialization채택) 과의 관계: 두 ADR 은 `.dnote` 를 "ZIP + JSON(Kotlinx Serialization) 2 계층" 으로 세웠다. 이 결정은 획 본문 · 획 LOD 두 항목 종류만 이진으로 두고 구조 · manifest 는 그 원칙대로 남긴다 — 두 ADR 을 대체하지 않는다. `.dnote` 의 항목 구성을 넓힌 것은 [ADR-0215](/Decisions/ADR-0215-문서원본의문서값밖보유와페이지단위컨테이너형식30) 4항이고, 이 ADR 은 그 항이 형식에 맡긴 바이트 배치 · 압축의 선택이다.

## Consequences

- (+) 저장이 메모리에 없는 원본을 해석 없이 바이트 복사로 옮기고, 페이지를 옮긴 획도 레코드 바이트 그대로 새 페이지 항목에 넣는다
- (+) 열기 해석량이 구조 JSON 약 2.1 MB + 이진 LOD 약 5.1 MB 로 줄어든다(손글씨 시험 문서)
- (+) 저장 CPU 에 압축이 없다 — 새로 쓰는 원본만 부호화한다
- (−) 획 점이 사람이 읽는 JSON 이 아니다 — 외부 도구가 보려면 디코더가 필요하고, 형식 Spec 이 이진 규격 · 부호 판 · 확장 규칙을 소유한다
- (−) JSON 의 모르는 키 무시 같은 관용이 없다 — 부호를 바꾸려면 부호 판을 올리고, 옛 앱은 새 판을 손상으로 거부한다
- (−) 압축하는 선택지보다 파일이 약 2.8 MB(17 %) 크다(손글씨 시험 문서)
- (−) 2.x 와 3.0 의 획 표현이 달라 2.x reader 와 3.0 reader 가 따로 있다

## 근거 기록

- 이슈: [DOCUNOTE-348](https://starpiecenet.atlassian.net/browse/DOCUNOTE-348) / 분석 기점 commit: `eeeae57a9` (획 점이 `document.json` 하나에 JSON 으로 · 순차 전량 읽기 · 메모리 원본 전체 재직렬화)
- 사용자 확정: 2026-10-10 (게이트 ① D1 = A · D2 = A)
- 실측: 손글씨 시험 문서(`tools/dnote_testdoc.py --rng-seed 346`)의 표현별 크기, OpenJDK `java.util.zip` 의 STORED 복사 · CRC 손상 검출 · DEFLATED 복사 불가 확인. Android libcore 거동은 이 이슈의 instrumented 특성 테스트로 확인한다
- 등재 판정: 실질 대안 표현 2 · 압축 4, 파일 형식이라 되돌리기 비쌈(부호 판 상향 · 옛 앱 거부), 직렬화 · 저장 · Library · 복구를 가로지르는 형식 규약, "왜 획만 이진인가 · 왜 압축하지 않나" 는 6개월 뒤 다시 물을 결정
- 관련 결정: [ADR-0215](/Decisions/ADR-0215-문서원본의문서값밖보유와페이지단위컨테이너형식30) (형식 3.0 항목 구성 — 이 ADR 이 배치 · 압축을 정함) · [ADR-0004](/Decisions/ADR-0004-dnote자체포맷채택) · [ADR-0003](/Decisions/ADR-0003-KotlinxSerialization채택) (관련 — 대체 아님) · [ADR-0216](/Decisions/ADR-0216-획LOD의element별벡터형태) (획 LOD 의 element 별 벡터 형태)
