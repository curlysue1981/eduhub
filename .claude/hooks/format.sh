#!/usr/bin/env bash
# PostToolUse(Edit|Write) 훅: 수정된 파일을 자동 포맷한다.
# 포맷 도구가 없거나 실패해도 Claude 작업을 막지 않도록 항상 exit 0.

PROJECT_DIR="${CLAUDE_PROJECT_DIR:-$(pwd)}"

command -v jq >/dev/null 2>&1 || exit 0
FILE_PATH="$(jq -r '.tool_input.file_path // empty' 2>/dev/null)"
[ -z "$FILE_PATH" ] && exit 0

# Windows 경로(D:\...)를 슬래시로 통일해 비교
NORM_PATH="${FILE_PATH//\\//}"
NORM_PROJECT="${PROJECT_DIR//\\//}"

# JDK 경로의 release 파일에서 주 버전을 읽는다 (예: 21). 못 읽으면 빈 값.
jdk_major() {
  [ -f "$1/release" ] || return 0
  sed -n 's/^JAVA_VERSION="\([0-9]*\).*/\1/p' "$1/release" 2>/dev/null
}

# Spring Boot 3 Gradle 플러그인은 JDK 17+가 필요하다(CLAUDE.md는 21 기준).
# JAVA_HOME이 21 미만이면 흔한 설치 위치에서 JDK 21 이상을 찾아 이 훅에서만 쓴다.
ensure_jdk21() {
  local major
  major="$(jdk_major "$JAVA_HOME")"
  if [ -n "$major" ] && [ "$major" -ge 21 ]; then
    return 0
  fi
  local candidate
  for candidate in \
    "$HOME"/.jdks/*21* \
    "$HOME"/.gradle/jdks/*21* \
    "/c/Program Files/Zulu"/*21* \
    "/c/Program Files/Eclipse Adoptium"/jdk-21* \
    "/c/Program Files/Microsoft"/jdk-21* \
    "/c/Program Files/Java"/jdk-21* \
    /usr/lib/jvm/*21*; do
    major="$(jdk_major "$candidate")"
    if [ -n "$major" ] && [ "$major" -ge 21 ]; then
      export JAVA_HOME="$candidate"
      return 0
    fi
  done
  return 1
}

case "$NORM_PATH" in
  *.java)
    # 이 저장소의 backend 파일만 대상 (.claude/worktrees 등은 제외)
    case "$NORM_PATH" in
      "$NORM_PROJECT"/backend/*|backend/*)
        if [ -f "$PROJECT_DIR/backend/gradlew" ] && ensure_jdk21; then
          (cd "$PROJECT_DIR/backend" && ./gradlew spotlessApply -q) >/dev/null 2>&1 || true
        fi
        ;;
    esac
    ;;
  *.ts|*.tsx)
    PRETTIER="$PROJECT_DIR/frontend/node_modules/.bin/prettier"
    if [ -f "$PRETTIER" ]; then
      (cd "$PROJECT_DIR/frontend" && "$PRETTIER" --write "$FILE_PATH") >/dev/null 2>&1 || true
    fi
    ;;
esac

exit 0
