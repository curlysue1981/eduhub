#!/usr/bin/env bash
# Stop 훅: 응답을 마칠 때 backend/src가 바뀌었으면 테스트를 돌린다.
# 실패하면 {"decision":"block","reason":"..."}를 stdout으로 내보내 Claude가 계속 고치게 한다.
# 도구가 없거나 판단할 수 없으면 막지 않는다(exit 0).

PROJECT_DIR="${CLAUDE_PROJECT_DIR:-$(pwd)}"

command -v jq >/dev/null 2>&1 || exit 0
INPUT="$(cat)"

# 이미 Stop 훅 때문에 이어서 작업 중이면 다시 막지 않는다(무한 반복 방지).
ACTIVE="$(printf '%s' "$INPUT" | jq -r '.stop_hook_active // false' 2>/dev/null)"
[ "$ACTIVE" = "true" ] && exit 0

cd "$PROJECT_DIR" 2>/dev/null || exit 0

# backend/src에 변경(수정·추가·삭제·미추적)이 없으면 테스트하지 않는다.
CHANGES="$(git status --porcelain -- backend/src 2>/dev/null)"
[ -z "$CHANGES" ] && exit 0

# Spring Boot 3 Gradle 플러그인은 JDK 17+가 필요하다(CLAUDE.md는 21 기준).
# JAVA_HOME이 21 미만이면 흔한 설치 위치에서 JDK 21 이상을 찾아 이 훅에서만 쓴다. (format.sh와 같은 방식)
jdk_major() {
  [ -f "$1/release" ] || return 0
  sed -n 's/^JAVA_VERSION="\([0-9]*\).*/\1/p' "$1/release" 2>/dev/null
}
ensure_jdk21() {
  local major candidate
  major="$(jdk_major "$JAVA_HOME")"
  if [ -n "$major" ] && [ "$major" -ge 21 ]; then return 0; fi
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
ensure_jdk21 || exit 0

OUTPUT="$(cd backend && ./gradlew test -q 2>&1)"
STATUS=$?
[ "$STATUS" -eq 0 ] && exit 0

# -q 출력에는 실패한 테스트 이름이 없으므로 JUnit 결과 XML에서
# "클래스 > 메서드 FAILED"와 예외 메시지 줄을 만든다.
FROM_XML="$(awk '
  /<testcase / {
    name = $0; sub(/.* name="/, "", name); sub(/".*/, "", name)
    cls = $0; sub(/.* classname="/, "", cls); sub(/".*/, "", cls)
  }
  /<failure / {
    msg = $0; sub(/.* message="/, "", msg); sub(/" type=".*/, "", msg)
    print cls " > " name " FAILED"
    print "    " substr(msg, 1, 300)
  }
' backend/build/test-results/test/*.xml 2>/dev/null |
  sed -e 's/&quot;/"/g' -e 's/&lt;/</g' -e 's/&gt;/>/g' -e "s/&apos;/'/g" -e 's/&amp;/\&/g')"

FAILURES="$(printf '%s\n%s\n' "$FROM_XML" "$OUTPUT" | grep -E 'FAILED|Exception|Error|tests completed' | head -n 20)"
[ -z "$FAILURES" ] && FAILURES="$(printf '%s\n' "$OUTPUT" | tail -n 20)"

REASON="backend/src가 바뀌었고 ./gradlew test가 실패했다(exit $STATUS). 원인을 고친 뒤 cd backend && ./gradlew test로 통과를 확인하라. 실패 줄(최대 20줄):
$FAILURES"

jq -n --arg reason "$REASON" '{decision: "block", reason: $reason}'
exit 0
