# ADR-0009: EMU 정수 좌표 단위 채택 (ISO/IEC 29500)

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2025-10-07 |
| 이슈 | — |
| 관련 모듈 | Layout, 전 모듈(좌표를 다루는 모든 지점) |
| 대체 | — |

## Context

문서 좌표를 어떤 단위로 저장할지는 레이아웃 모듈 설계 시점(2025-10-07)에 확정됐다. 당시 LLD 는 §3.1 "좌표계 선택"에 채택안과 사유 3가지, 변환 공식 3개를 기록했다(`:75-85`):

- ISO/IEC 29500(.docx) 표준 준수
- 디바이스 독립적 좌표
- 정밀도 보장 (1 inch = 914,400 EMU)

**주의 — 첫 번째 사유는 이후 무효가 됐다**: .docx 호환 목표 자체가 ADR-0004 로 폐기됐다. 단위 자체는 나머지 두 사유(디바이스 독립·정수 정밀)로 유지된다.

## Decision Drivers

- 화면 DPI 와 무관하게 문서 좌표가 불변이어야 한다
- 부동소수 누적 오차 없이 반복 변환이 가능해야 한다
- pt(1/72 inch) · mm · px 로의 변환이 정수 나눗셈으로 닫혀야 한다

## Considered Options

- 확인 불가 — 당시 기록 없음. LLD §3.1 은 채택안과 사유만 기록하며 기각 대안(float px / pt 직접 저장 등)의 비교를 담지 않는다.

## Decision Outcome

채택: **EMU 정수**. `1 inch = 914,400 EMU`, `1 pt = 12,700 EMU`, `1 cm = 360,000 EMU`. 변환은 Layout 모듈이 단독으로 소유하며 각 모듈이 자체 산식을 두지 않는다.

## Consequences

- (+) 문서 좌표가 기기·확대율과 무관하게 동일하고, PDF(pt) 변환이 정수비로 닫힌다
- (+) 상수의 SSoT 가 한 곳으로 모여 산식 중복이 구조적으로 차단된다
- (−) 화면 좌표와의 경계마다 DPI 를 통과해야 하고, **그 경계가 이후 좌표 결함의 주된 발생 지점**이 됐다 (ADR-0010 element 좌표 공간, ADR-0013 viewport pivot)

## 근거 기록

- Worklog: /Worklogs/Archive/202510/07/182641-design-architect-레이아웃모듈LLD작성 `:75-85`
- 코드 대응(대조 리비전 `refactor/DOCUNOTE-161-ui-rebuild` @ `0eb9e6e9`): `domain/layout/CoordinateSystem.kt:45`(`EMU_PER_INCH`), `:55`(`EMU_PER_CM`), `:82`(`EMU_PER_MM`), `:91`(`EMU_PER_PT`)
- `.claude/tech-stack.md` "표준 준수" 절 (워크스페이스 저장소)
- 후속 기록 (2027-01-01): 단위 환산과 상수의 자리가 전역 객체 `CoordinateSystem` 에서 `document` 루트의 길이 값 타입 `Emu` · `Px` · `Pt` 로 옮겨졌다 — 상수는 동반 객체(`EMU_PER_INCH` · `EMU_PER_CM` · `EMU_PER_MM` · `EMU_PER_PT` → `Emu.PER_INCH` · `Emu.PER_CM` · `Emu.PER_MM` · `Emu.PER_PT`), 환산은 멤버다. 정수 EMU 와 상수 값, 변환을 Layout 모듈(`document` 루트)이 단독으로 소유한다는 결정은 그대로다 — [ADR-0329](ADR-0329-길이는단위마다값타입으로나타내고환산은그타입의멤버가맡는다.md) ([#68](https://github.com/Theia0382/typen/issues/68), commit: 445745204)
