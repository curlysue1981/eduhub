package com.example.eduhub.auth;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 도메인 밖(facade)에 공개하는 읽기 전용 사원 조회 API (FR-08, D-58). */
@Service
@Transactional(readOnly = true)
public class EmployeeQueryService {

  /** 한 번에 조회할 ID 수. SQL Server 파라미터 한도(2100) 안쪽이다. */
  static final int CHUNK_SIZE = 1000;

  private final EmployeeRepository employeeRepository;

  public EmployeeQueryService(EmployeeRepository employeeRepository) {
    this.employeeRepository = employeeRepository;
  }

  /**
   * 사원 ID별 요약을 준다. 입력을 중복 제거한 뒤 {@value #CHUNK_SIZE}개 단위로 나눠 조회한다(SQL Server 파라미터 한도 2100 때문,
   * NFR-02). 없는 ID는 결과에 없고, 빈 입력이면 조회하지 않는다. 비밀번호 해시는 읽지 않는다.
   */
  public Map<Long, EmployeeSummary> findSummaries(Collection<Long> employeeIds) {
    Map<Long, EmployeeSummary> result = new HashMap<>();
    List<Long> ids = employeeIds.stream().distinct().toList();
    for (int from = 0; from < ids.size(); from += CHUNK_SIZE) {
      List<Long> chunk = ids.subList(from, Math.min(from + CHUNK_SIZE, ids.size()));
      for (EmployeeSummary summary : employeeRepository.findSummariesByIdIn(chunk)) {
        result.put(summary.employeeId(), summary);
      }
    }
    return result;
  }
}
