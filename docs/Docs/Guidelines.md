# Guidelines — 개발 가이드

특정 작업을 **어떻게 하는가**를 안내하는 How-to 문서 모음이다. 모듈이 무엇을 보장하는지(Reference)는 [Spec](/Docs/Specs)이, 왜 그렇게 결정했는지(Explanation)는 [ADR 원장](/Docs/Decisions)이 소유한다.

## 현행 가이드

| 가이드 | 다루는 것 | 적용 범위 |
|---|---|---|
| [에러 처리 가이드](/Docs/Guidelines/에러처리가이드) | Fail-Fast 원칙, 레이어별 예외 타입, `require`/`check` 관용구, `@throws` 계약 문서화, 로깅 규약(hot-path 로깅 금지), 안티패턴 | Domain / Data / Presentation 전 레이어 |
| [element 종류 추가 가이드](/Docs/Guidelines/element종류추가가이드) | PageElement 에 새 자식 종류를 더할 때 손대야 하는 지점 — 타입 프로필별 행 목록, 누락 증상, 검출 기제, 문서 지점 | domain · data · application · presentation · di 전 층 |

## 폐기된 가이드

좌표 검증 가이드와 Compose Preview 가이드라인은 규범으로 성립하지 않아 사료로 이동했다 — 이동 사유는 [Archives](/Docs/Archives) 참조. 좌표 체계의 현행 정본은 [Overview](/Docs/Overview) §5 와 [renderer Spec](/Docs/Specs/renderer/docunote-renderer-spec) 의 좌표 공간 체인이다.
