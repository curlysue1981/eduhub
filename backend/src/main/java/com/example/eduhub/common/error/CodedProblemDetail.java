package com.example.eduhub.common.error;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * OpenAPI 문서 전용 타입. 409 응답의 {@code code} 필드를 생성 클라이언트 타입에 드러내려고 쓴다.
 *
 * <p>응답 생성에 쓰지 않는다. 실제 응답은 {@code ProblemDetail}({@link GlobalExceptionHandler})이 만들고, 필드는 그 JSON
 * 키와 같다.
 */
@Schema(description = "오류 응답(ProblemDetail)에 사유 코드(code)가 붙은 형태")
public record CodedProblemDetail(
    String type,
    String title,
    int status,
    String detail,
    String instance,
    @Schema(nullable = true, description = "409 사유 코드. 값은 각 API 설명 참고") String code) {}
