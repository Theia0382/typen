# ADR-0015: 3층 문서 위계 채택 + HLD 폐기 (2층 명칭 "Spec" 유지)

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-08-09 |
| 이슈 | DOCUNOTE-232 |
| 관련 모듈 | 문서 체계 (전 모듈 공통) |
| 대체 | — |

## Context

설계·정의 문서군이 소비 불가 상태였다. 실측:

- 진입점 4종(`Home` / `Docs` / `_Sidebar` / `Worklogs`)의 내부 링크 70개 중 **54개(77%)가 사망**했고, 네 진입점 전부 `Docs/Specs` 를 **0회** 언급했다. 현행 Spec 8종의 내비게이션 도달률은 **0/8** 이다.
- 진입점이 주는 정보 자체가 오답이었다 — `Home` 은 10개월 전 상태(".docx 호환", "PDF 내보내기 = 제외 기능", "Compose 검토 중")를 현재처럼 서술한다.
- HLD 20파일은 최장 260일 정지 상태이며, 부재 클래스(`StrokeEngine` / `CanvasStrokeRenderer` / `LayerManager`)와 폐기된 기술 결정(Ink API, `.docx`), 폐기된 도메인 계층(`Document → Section → Paragraph → Run`)을 서술한다.
- 원인은 갱신 게으름이 아니라 구조다. Spec 은 이슈의 구현 계약이라 틀리면 그 이슈가 틀어지지만(4단 체인: D 승격 → Stage → reviewer 검증 → fix-up), **HLD 는 어떤 Stage 의 입력도 아니라 틀려도 RED 가 되지 않는다**. 커밋 라벨이 이를 증명한다 — `Docs/Specs` 47커밋 중 `Stage N` 라벨 17건, `Docs/HLD` 28커밋 중 **0건**.
- 조립·횡단 지식(제스처 엔진, 렌더 스택 3매체, DI 배선)의 소유자는 아예 없다. 프로젝트가 스스로 "두 keystone 계약"이라 부르는 것의 어휘 `keystone` 은 Docs 0파일 / Worklogs 102파일이다.

## Decision Drivers

- 진입점에서 현행 문서 전체에 도달 가능해야 한다 (도달성)
- 문서 계층이 "소비되는가"에 의해서만 생존하는 구조를 **변경 영향 기반 갱신 의무**로 바꿔야 한다
- 능동적 오정보(부재 클래스·폐기 결정 서술)는 침묵보다 비싸다 — 유지 불가능한 계층은 갱신이 아니라 폐기해야 한다
- 결정 근거(rationale)를 담을 자리가 설계상 존재해야 한다

## Considered Options

- A: HLD 20파일 일괄 갱신 — 계층 구성은 유지하고 내용을 현행화
- B: 3층 위계(1층 Overview / 2층 모듈 Spec / 3층 코드 KDoc + ADR 결정 원장)로 재편하고 HLD 를 **명시 폐기**(Archives 이동)

## Decision Outcome

채택: **B**.

- **1층 Overview** — 시스템 전체 조망·모듈 지도·횡단 개념·SSoT 지정. 조립/횡단 지식의 소유자를 신설한다
- **2층 모듈 Spec** — 모듈별 수직 계약. 기존 `Docs/Specs` 를 계승한다
- **3층** — 코드 KDoc(구현 상세) + ADR 결정 원장(rationale)
- **HLD 폐기** — 일괄 갱신을 시도하지 않고 `Docs/Archives/` 로 이동한다. 261일간 갱신 이슈에 Jira 키조차 붙지 않은 계층을 다시 살리는 선택은 같은 실패를 반복한다

**D1 (2층 문서 명칭)** 은 이 결정의 하위 선택으로 함께 확정한다: 명칭은 **"Spec" 유지**하고, Bounded Context 는 문서 머리 메타데이터에 **행으로 병기**한다. 명칭만 따로 뒤집힐 여지가 없으므로 독립 ADR 로 분리하지 않는다.

## Consequences

- (+) 진입점 → 1층 → 2층 → 코드의 단일 경로가 생기고, 조립·횡단 지식에 소유자가 생긴다
- (+) 결정 근거가 ADR 원장으로 이관돼 Spec 의 메타 표현 금지 규약과 충돌하지 않는다 (ADR-0018)
- (−) HLD 를 가리키는 기존 링크가 깨진다 — 리라이트 없이 수용한다 (ADR-0016)
- (−) 2층 Spec 템플릿의 전면 확산은 본 이슈에서 완결되지 않는다 (파일럿 1종 우선, 나머지는 후속 백로그). 내비게이션 전환과 HLD 이동만 본 이슈 안에서 원자적으로 완결한다

## 근거 기록

- Worklog(실측): [/Worklogs/2xx/23x/DOCUNOTE-232/Iter01-Investigation-02-Docs현황전수실측](/Worklogs/2xx/23x/DOCUNOTE-232/Iter01-Investigation-02-Docs현황전수실측), [/Worklogs/2xx/23x/DOCUNOTE-232/Iter01-Investigation-03-문서소비실패실측](/Worklogs/2xx/23x/DOCUNOTE-232/Iter01-Investigation-03-문서소비실패실측) P1·P5·P6·P7
- Worklog(설계): [/Worklogs/2xx/23x/DOCUNOTE-232/Iter01-Planning-01-문서체계재설계](/Worklogs/2xx/23x/DOCUNOTE-232/Iter01-Planning-01-문서체계재설계)
- Worklog(사용자 확정): [/Worklogs/2xx/23x/DOCUNOTE-232/Iter01-Planning-02-확정결정기록](/Worklogs/2xx/23x/DOCUNOTE-232/Iter01-Planning-02-확정결정기록) §1 (D1=A)
