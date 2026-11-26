package com.example.eduhub.enrollment;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * 수료·수료 취소 결과 (FR-08, D-56). 되는 사람만 처리하고 안 된 사람은 사유와 함께 돌려준다. 두 목록 모두 요청 순서를 따른다.
 *
 * @param processed 처리된 사원 ID
 * @param failed 처리하지 못한 사원과 사유
 */
public record CompletionResult(List<Long> processed, List<Failure> failed) {

  /** 처리하지 못한 사원 하나. */
  @Schema(name = "CompletionFailure")
  public record Failure(Long employeeId, CompletionFailureReason reason) {}
}
