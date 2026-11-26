/**
 * 특정 도메인에 속하지 않는 공통 코드.
 *
 * <ul>
 *   <li>{@code api}: 도메인과 무관한 API (예: 헬스 체크)
 *   <li>{@code config}: 애플리케이션 전역 설정 (예: OpenAPI)
 *   <li>{@code security}: 토큰의 현재 사용자({@code CurrentUser})와 401·403 ProblemDetail 응답 (NFR-03)
 * </ul>
 *
 * <p>common은 course, enrollment를 참조하지 않는다. 도메인 패키지는 사용자를 {@code CurrentUser}로만 받는다.
 */
package com.example.eduhub.common;
