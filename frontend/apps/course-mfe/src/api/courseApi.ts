import { CourseAdminApi, CourseApi } from '@eduhub/api-client';
import { configuration, http } from './http';

/**
 * 과정 API 클라이언트. 생성된 API 인스턴스는 여기서 한 번만 만든다.
 * basePath를 비워 같은 출처(/api/...)로 요청하고, 개발 서버 프록시가 백엔드(8080)로 넘긴다.
 */
export const courseApi = new CourseApi(configuration, undefined, http);

/** 관리자 과정·회차 관리 API (FR-03). ADMIN 권한 필요 (D-48). */
export const courseAdminApi = new CourseAdminApi(configuration, undefined, http);
