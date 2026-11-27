/**
 * 상위 서비스(facade). course와 enrollment를 함께 아는 조회·조율 서비스를 둔다 (D-33).
 *
 * <p>의존 방향은 facade → course, enrollment이다. course와 enrollment는 facade를 참조하지 않는다(D-21).
 *
 * <p>과정 종료 시 회차 종료(D-10), 정원 증가 시 자동 승급(D-11), 정원 축소 검사(D-12) 조율 서비스도 여기에 둔다.
 *
 * <p>정원 변경 상위 서비스(D-12, D-37): {@code SessionAdminFacade}가 정원 축소 검사 후 회차 수정을 호출한다.
 *
 * <p>facade는 명단의 사원 정보 조회({@code RosterFacade}, FR-08, D-58)와 dev 데이터 초기화({@code
 * DevEnrollmentDataInitializer}, NFR-03, D-50)를 위해 {@code auth}를 참조할 수 있다.
 */
package com.example.eduhub.facade;
