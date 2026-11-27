package com.example.eduhub.course;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/** 회차 등록·수정 요청 (FR-03). 시작일이 오늘 이전인지는 서비스가 검사한다 (D-29). */
public record SessionRequest(
    @Schema(description = "시작일. 오늘 이전 날짜는 안 된다 (D-29)", example = "2026-12-01") @NotNull
        LocalDate startDate,
    @Schema(description = "장소", example = "본사 3층 교육장") @NotBlank @Size(max = 200) String place,
    @Schema(description = "정원. 1~500명", example = "20")
        @NotNull
        @Min(1)
        @Max(CourseSession.MAX_CAPACITY)
        Integer capacity) {}
