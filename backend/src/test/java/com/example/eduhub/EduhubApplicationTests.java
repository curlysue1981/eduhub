package com.example.eduhub;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/** test 프로필 설정으로 전체 애플리케이션 컨텍스트가 뜨는지 확인한다. */
@SpringBootTest
@ActiveProfiles("test")
class EduhubApplicationTests {

  @Test
  void contextLoads() {}
}
