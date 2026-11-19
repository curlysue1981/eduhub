#!/usr/bin/env bash
# PreToolUse(Edit|Write) 훅: 사람이 관리해야 하는 파일의 수정을 막는다.
# 막을 때는 stderr에 "이유 + 대신 할 일"을 쓰고 exit 2 (Claude에게 전달된다).
# jq가 없거나 입력을 읽지 못하면 막지 않는다(fail-open).

command -v jq >/dev/null 2>&1 || exit 0
FILE_PATH="$(jq -r '.tool_input.file_path // empty' 2>/dev/null)"
[ -z "$FILE_PATH" ] && exit 0

# Windows 경로(D:\...)를 슬래시로 통일
NORM_PATH="${FILE_PATH//\\//}"
BASE_NAME="${NORM_PATH##*/}"

block() {
  echo "차단: $1" >&2
  echo "대신: $2" >&2
  exit 2
}

# 1. 운영 설정
case "$BASE_NAME" in
  application-prod.yml | application-prod.yaml)
    block "운영 설정($BASE_NAME)은 사람이 PR로만 수정한다." \
      "개발 설정은 application-dev.yml을 수정한다."
    ;;
esac

# 2. 비밀 파일 (.env.example은 허용)
case "$BASE_NAME" in
  .env.example) ;;
  .env | .env.*)
    block "비밀 파일($BASE_NAME)은 수정하지 않는다." \
      ".env.example에 변수 이름만 추가한다(값은 쓰지 않는다)."
    ;;
esac

# 3. 이미 존재하는 Flyway 마이그레이션
case "$NORM_PATH" in
  */db/migration/V*.sql)
    if [ -e "$FILE_PATH" ] || [ -e "$NORM_PATH" ]; then
      block "기존 마이그레이션($BASE_NAME)은 수정 금지. 이미 적용된 DB와 체크섬이 어긋난다." \
        "변경 내용은 다음 버전의 새 V<n>__<설명>.sql 파일로 추가한다."
    fi
    ;;
esac

# 4. OpenAPI 생성 코드 (생성기 설정 .openapi-generator-ignore는 허용)
case "$NORM_PATH" in
  */packages/api-client/src/.openapi-generator-ignore | packages/api-client/src/.openapi-generator-ignore) ;;
  */packages/api-client/src/* | packages/api-client/src/*)
    block "frontend/packages/api-client/src/는 OpenAPI 생성 코드다." \
      "백엔드 API를 고친 뒤 frontend에서 npm run generate:api로 다시 생성한다."
    ;;
esac

exit 0
