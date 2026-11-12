package com.example.eduhub.course;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 과정 등록·수정 요청 (FR-03). 앞뒤 공백은 서비스에서 지운다. */
public record CourseRequest(
    @Schema(description = "과정명", example = "자바 기초") @NotBlank @Size(max = 200) String title,
    @Schema(description = "분류. 정해진 목록 없는 자유 문자열 (D-23)", example = "개발") @NotBlank @Size(max = 50)
        String category,
    @Schema(description = "설명. 비우면 없음", nullable = true) String description) {}
