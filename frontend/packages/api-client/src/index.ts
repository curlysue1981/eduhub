import { configuration, http } from './auth';
import { AuthApi, CourseAdminApi, CourseApi, EnrollmentApi } from './generated';

export * from './generated';
export * from './auth';
export * from './errors';

// API 인스턴스는 이 파일에서만 만든다. 세 앱이 같은 인스턴스(같은 axios, 같은 401 처리)를 쓴다.

/** 로그인·내 정보 API */
export const authApi = new AuthApi(configuration, undefined, http);

/** 과정·회차 조회 API */
export const courseApi = new CourseApi(configuration, undefined, http);

/** 관리자 과정·회차 관리, 명단·수료 API. ADMIN 권한 필요 (D-48). */
export const courseAdminApi = new CourseAdminApi(configuration, undefined, http);

/** 수강 신청·내 신청 내역 API */
export const enrollmentApi = new EnrollmentApi(configuration, undefined, http);
