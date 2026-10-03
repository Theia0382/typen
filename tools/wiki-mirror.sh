#!/usr/bin/env bash
# GitLab Wiki 단방향 미러 — 코드 저장소 <source>:docs 트리를 Wiki 저장소 main 에 커밋 하나로 게시한다.
#
# 사용법 (코드 저장소 어디서든):
#   tools/wiki-mirror.sh [--dry-run] [--source <브랜치>] [--remote <url>] [--init-baseline]
#
#   --source         게시할 브랜치 (기본 dev)
#   --remote         Wiki 원격 URL (기본: 원격 'wiki' 의 URL, 없으면 docunote.wiki.git)
#   --dry-run        게시할 커밋을 만들어 변경 요약만 출력하고 push 하지 않는다
#   --init-baseline  게시 기준(refs/mirror/wiki-published)이 없을 때, 원격 main 에 직접 커밋이 없음을
#                    사람이 확인한 뒤 원격 main 트리를 기준으로 기록만 한다 (push 없음)
#
# 동작:
#   1. 원격 main 을 refs/remotes/wiki/main 으로 fetch (원격 설정은 만들지 않는다)
#   2. 무결성 점검 — 원격 main 트리가 게시 기준(refs/mirror/wiki-published, 마지막으로 게시한 트리)과
#      다르면 중단한다. Wiki 원본은 코드 저장소 docs/ 이고 Wiki 저장소에 직접 커밋하면 다음 게시가
#      트리를 통째로 바꿔 그 변경이 사라지기 때문이다
#   3. <source>:docs 트리가 원격 main 트리와 같으면 게시할 것이 없다
#   4. 그 트리로 원격 main 을 부모로 하는 커밋을 만들어 fast-forward push, 성공하면 게시 기준 갱신
#
# 종료 코드: 0 게시 · 변경 없음 · dry-run · 기준 기록 / 2 인자 오류 / 3 게시 기준 없음 / 4 무결성 점검 실패
#            / 그 밖 git 오류
set -euo pipefail

DEFAULT_REMOTE="https://gitlab.starpiece.net/docunote/docunote.wiki.git"
BASELINE_REF="refs/mirror/wiki-published"
REMOTE_REF="refs/remotes/wiki/main"

ROOT=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
SOURCE="dev" REMOTE="" DRY_RUN=0 INIT=0
while [ $# -gt 0 ]; do
  case "$1" in
    --source|--remote)
      [ $# -ge 2 ] && [ -n "$2" ] || { echo "$1 값 없음" >&2; exit 2; }
      if [ "$1" = --source ]; then SOURCE=$2; else REMOTE=$2; fi
      shift 2 ;;
    --dry-run) DRY_RUN=1; shift ;;
    --init-baseline) INIT=1; shift ;;
    -h|--help) sed -n '2,22p' "$0"; exit 0 ;;
    *) echo "알 수 없는 인자: $1" >&2; exit 2 ;;
  esac
done
g() { git -C "$ROOT" "$@"; }
[ -n "$REMOTE" ] || REMOTE=$(g remote get-url wiki 2>/dev/null || echo "$DEFAULT_REMOTE")

echo "원격: $REMOTE"
g fetch -q "$REMOTE" "+refs/heads/main:$REMOTE_REF"
remote_tree=$(g rev-parse "$REMOTE_REF^{tree}")

if [ "$INIT" = 1 ]; then
  g update-ref "$BASELINE_REF" "$remote_tree"
  echo "게시 기준 기록: $BASELINE_REF = $remote_tree (원격 main $(g rev-parse --short "$REMOTE_REF"))"
  exit 0
fi

if ! baseline=$(g rev-parse -q --verify "$BASELINE_REF"); then
  echo "중단: 게시 기준 $BASELINE_REF 가 없다 (이 ref 는 push · clone 되지 않는 로컬 ref 다)." >&2
  echo "  원격 main 에 직접 커밋이 없음을 확인한 뒤 --init-baseline 으로 기록한다." >&2
  exit 3
fi
if [ "$baseline" != "$remote_tree" ]; then
  echo "중단: 원격 main 트리($remote_tree)가 마지막 게시 트리($baseline)와 다르다." >&2
  echo "  Wiki 저장소에 직접 커밋된 변경이 있다 — 게시하면 사라진다. 그 변경을 docs/ 로 옮긴 뒤" >&2
  echo "  --init-baseline 으로 기준을 다시 기록한다." >&2
  echo "  원격 main 의 마지막 게시 이후 커밋 (트리가 게시 기준과 같은 커밋 직전까지, 최대 20개):" >&2
  for c in $(g rev-list -n 20 "$REMOTE_REF"); do
    [ "$(g rev-parse "$c^{tree}")" = "$baseline" ] && break
    g log -1 --format='    %h %an %s' "$c" >&2
  done
  exit 4
fi

source_tree=$(g rev-parse "$SOURCE:docs")
if [ "$source_tree" = "$remote_tree" ]; then
  echo "변경 없음: $SOURCE:docs 가 원격 main 과 같다"
  exit 0
fi

msg="[mirror] $SOURCE $(g rev-parse --short "$SOURCE"): $(g log -1 --format=%s "$SOURCE")"
commit=$(g commit-tree "$source_tree" -p "$REMOTE_REF" -m "$msg")
echo "게시 커밋: $commit — $msg"
g -c core.quotePath=false diff --stat=200 --stat-graph-width=20 "$REMOTE_REF" "$commit"

if [ "$DRY_RUN" = 1 ]; then
  echo "dry-run: push 하지 않았다"
  exit 0
fi
g push "$REMOTE" "$commit:refs/heads/main"
g update-ref "$BASELINE_REF" "$source_tree"
g update-ref "$REMOTE_REF" "$commit"
echo "게시 완료: 원격 main = $(g rev-parse --short "$commit"), 게시 기준 = $source_tree"
