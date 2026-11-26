/**
 * 인증·사원 계정(auth).
 *
 * <p>사원(Employee) 계정, 로그인, JWT 발급·검증 설정을 둔다(NFR-03, D-44~D-49).
 *
 * <p>{@code auth}는 {@code common}만 참조한다. 도메인 패키지({@code course}, {@code enrollment})는 {@code auth}를
 * 참조하지 않는다(D-49와 설계명세 패키지 표). 도메인은 사용자를 {@code common.security.CurrentUser}로만 받는다.
 */
package com.example.eduhub.auth;
