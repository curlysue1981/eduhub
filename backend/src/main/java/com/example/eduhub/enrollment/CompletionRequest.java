package com.example.eduhub.enrollment;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 수료·수료 취소 요청 (FR-08, D-56, D-59). 중복 ID는 처음 것만 쓴다. */
@Schema(description = "수료·수료 취소 대상 사원 ID 목록")
public record CompletionRequest(
    @Schema(description = "사원 ID 목록. 1~500개, 중복은 처음 것만 쓴다 (D-59)", example = "[122, 123]")
        @NotEmpty
        @Size(max = CompletionService.MAX_EMPLOYEES)
        List<@NotNull @Positive Long> employeeIds) {}
