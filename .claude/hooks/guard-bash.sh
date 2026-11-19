#!/usr/bin/env bash
# PreToolUse(Bash) 훅: 운영 환경 접속과 되돌릴 수 없는 명령을 막는다.
# 막을 때는 stderr에 "이유 + 대신 할 일"을 쓰고 exit 2 (Claude에게 전달된다).
# 문자열 패턴 검사만 한다(git·네트워크 호출 없음). jq가 없거나 입력을 읽지 못하면 막지 않는다.

command -v jq >/dev/null 2>&1 || exit 0
CMD="$(jq -r '.tool_input.command // empty' 2>/dev/null)"
[ -z "$CMD" ] && exit 0

block() {
  echo "차단: $1" >&2
  echo "대신: $2" >&2
  exit 2
}

# bash 내장 정규식으로 검사한다(대소문자 무시, 외부 프로세스 없음).
shopt -s nocasematch
has() { [[ $CMD =~ $1 ]]; }

# 한 명령 구간 안에서만 보도록 ; & | 를 넘지 않는다.
SEG='[^;&|]*'

# 1. 운영 호스트·DB 이름 (팀 명명 규칙)
if has 'eduhub-prod|prod-db'; then
  block "운영 환경(eduhub-prod / prod-db)에 접속하거나 참조하는 명령은 Claude가 실행하지 않는다." \
    "개발 DB(.env의 EDUHUB_DB_*)로 작업하고, 운영 작업은 사람이 직접 수행한다."
fi

# 2. flywayClean (스키마 전체 삭제)
if has 'flywayclean'; then
  block "flywayClean은 DB의 모든 객체를 지운다. 되돌릴 수 없다." \
    "스키마 변경은 새 V<n>__<설명>.sql 마이그레이션으로 하고, 초기화가 필요하면 사람에게 요청한다."
fi

# 3. 강제 푸시 (--force, --force-with-lease, -f, -uf 같은 묶음 플래그)
if has "git${SEG}[[:space:]]push${SEG}[[:space:]](--force[-a-z]*|-[a-z]*f)([[:space:]=]|\$)"; then
  block "강제 푸시는 원격 이력을 덮어써 되돌리기 어렵다." \
    "git pull --rebase로 맞춘 뒤 일반 git push를 하거나, 새 커밋으로 되돌린다(git revert)."
fi

# 4. main 직접 푸시 (origin main, origin HEAD:main 등)
if has "git${SEG}[[:space:]]push${SEG}[[:space:]]origin[[:space:]]+([^[:space:];&|]*:)?main([[:space:]]|\$)"; then
  block "main 브랜치에 직접 푸시하지 않는다." \
    "기능 브랜치(feature/...)에 푸시하고 PR을 만든다."
fi

exit 0
