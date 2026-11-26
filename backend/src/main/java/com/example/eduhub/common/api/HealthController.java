package com.example.eduhub.common.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 서버가 요청을 받을 수 있는지 확인하는 API. DB 연결 여부는 확인하지 않는다. */
@Tag(name = "Health", description = "서버 상태 확인")
@SecurityRequirements()
@RestController
@RequestMapping("/api/health")
public class HealthController {

  @Operation(summary = "서버 상태 조회", description = "서버가 살아 있으면 status=UP을 돌려준다.")
  @GetMapping
  public Map<String, String> health() {
    return Map.of("status", "UP");
  }
}
