package com.example.eduhub.common.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 현재 시각을 주입 가능하게 하는 설정. 날짜 경계 규칙(D-30)을 테스트에서 고정 Clock으로 검증하기 위해 쓴다.
 *
 * <p>시간대는 Asia/Seoul로 고정한다. 서버가 UTC로 돌아도 신청 기한(D-30)의 "오늘"은 KST 기준이어야 하기 때문이다.
 */
@Configuration
public class ClockConfig {

  @Bean
  public Clock clock() {
    return Clock.system(ZoneId.of("Asia/Seoul"));
  }
}
