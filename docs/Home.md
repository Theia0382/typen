# Docunote Wiki

Docunote 는 Android 태블릿 전용 하이브리드 노트 앱이다. 구조화된 텍스트 편집과 자유로운 손글씨를 한 문서 안에서 함께 다루고, 앱 내장 폰트와 결정론적 벡터 브러시로 디바이스가 달라도 같은 시각 결과를 보장한다. 문서는 자체 ZIP 컨테이너 `.dnote` 로 저장되며, 네트워크 없이 로컬에서만 동작한다. 가로 방향 태블릿 전용이고 스타일러스와 하드웨어 키보드를 함께 쓰는 사용을 전제한다.

## 문서 체계

- **1층 Overview** — 시스템 전체 조망. 품질 목표·모듈 지도·횡단 규약(좌표·SSoT·keystone).
- **2층 Spec** — 각 모듈이 **무엇을 보장하는가**. 도메인당 파일 하나이며, 개정 이력의 정본은 git 이력이다.
- **3층 코드 최근접** — 클래스 구조·알고리즘 상세·실 시그니처의 정본은 KDoc·테스트·코드다. 1·2층은 이 지식을 중복 기재하지 않는다.
- **ADR 원장** — **왜 그렇게 결정했는가**. append-only, 전역 유일 번호. 결정의 이유는 Spec 이 아니라 원장이 소유한다.

## 시작점

| 문서 | 무엇이 있는가 |
|---|---|
| [Docs 인덱스](/Docs) | 위계 안내 + 갱신 트리거 + 현행 문서 전량 표 |
| [Overview](/Docs/Overview) | 시스템 컨텍스트·모듈 지도·횡단 개념 |
| [Specs 인덱스](/Docs/Specs) | 도메인별 현행 Spec 과 Status |
| [ADR 인덱스](/Docs/Decisions) | 아키텍처 결정 원장 |
| [QA](/Docs/QA) | 테스트 실행·검증 문서 인덱스 — 테스트 실행 정책 · 테스트 전략 (현행 수동 검증 문서 없음) |
| [Guidelines](/Docs/Guidelines) | 개발 가이드 (How-to) |
| [Worklogs](/Worklogs/README) | 이슈별 작업 기록 |

> [Archives](/Docs/Archives) 는 동결 사료다 — 현행 규범이 아니며 인용을 금지한다.

## 저장소

- 코드 · 문서: [docunote](https://gitlab.starpiece.net/docunote/docunote) — 이 Wiki 의 원본은 코드 저장소의 `docs/` 다. 문서는 코드와 같은 브랜치에서 고치고 `dev` 로 merge 된다
- Wiki: [docunote.wiki](https://gitlab.starpiece.net/docunote/docunote.wiki) — `dev` 의 `docs/` 를 그대로 옮긴 읽기 전용 미러다. push 때 게시되므로 진행 중인 이슈의 문서는 merge 와 게시 전까지 여기 나타나지 않는다. 이 저장소에 직접 커밋하지 않는다 — 다음 게시가 멈춘다
