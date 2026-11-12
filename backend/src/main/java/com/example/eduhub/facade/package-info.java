/**
 * 상위 서비스(facade). course와 enrollment를 함께 아는 조회·조율 서비스를 둔다 (D-33).
 *
 * <p>의존 방향은 facade → course, enrollment이다. course와 enrollment는 facade를 참조하지 않는다(D-21).
 *
 * <p>과정 종료 시 회차 종료(D-10), 정원 증가 시 자동 승급(D-11), 정원 축소 검사(D-12) 조율 서비스도 여기에 둔다.
 */
package com.example.eduhub.facade;
