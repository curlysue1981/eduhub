/**
 * 수강 신청(Enrollment) 도메인.
 *
 * <p>신청, 대기, 취소, 승급, 수료를 관리한다.
 *
 * <p>의존 방향은 enrollment → course이다(D-21). 과정 쪽 변경이 신청에 영향을 주는 작업은 상위 서비스가 조율한다.
 */
package com.example.eduhub.enrollment;
