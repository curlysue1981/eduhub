package com.example.eduhub.auth;

import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 사번·비밀번호 로그인 (NFR-03, D-44, D-45). */
@Service
@Transactional(readOnly = true)
public class AuthService {

  private final EmployeeRepository employeeRepository;
  private final PasswordEncoder passwordEncoder;
  private final TokenService tokenService;

  /** 없는 사번일 때도 해시 비교를 한 번 하려고 미리 만들어 두는 값. 응답 시간 차이를 줄인다. */
  private final String dummyHash;

  public AuthService(
      EmployeeRepository employeeRepository,
      PasswordEncoder passwordEncoder,
      TokenService tokenService) {
    this.employeeRepository = employeeRepository;
    this.passwordEncoder = passwordEncoder;
    this.tokenService = tokenService;
    this.dummyHash = passwordEncoder.encode("dummy-password-for-timing");
  }

  /**
   * 로그인하고 토큰을 발급한다.
   *
   * @throws LoginFailedException 사번이 없거나 비밀번호가 틀릴 때(구분하지 않는다, D-45)
   */
  public LoginResponse login(LoginRequest request) {
    Optional<Employee> found = employeeRepository.findByEmployeeNo(request.employeeNo());
    if (found.isEmpty()) {
      passwordEncoder.matches(request.password(), dummyHash);
      throw new LoginFailedException();
    }
    Employee employee = found.get();
    if (!passwordEncoder.matches(request.password(), employee.getPasswordHash())) {
      throw new LoginFailedException();
    }
    return LoginResponse.of(
        tokenService.issue(employee), tokenService.ttlSeconds(), UserResponse.from(employee));
  }
}
