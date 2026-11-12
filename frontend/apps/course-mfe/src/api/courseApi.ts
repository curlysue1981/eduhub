import { Configuration, CourseAdminApi, CourseApi } from '@eduhub/api-client';

/**
 * 과정 API 클라이언트. 생성된 API 인스턴스는 여기서 한 번만 만든다.
 * basePath를 비워 같은 출처(/api/...)로 요청하고, 개발 서버 프록시가 백엔드(8080)로 넘긴다.
 */
const configuration = new Configuration({ basePath: '' });

export const courseApi = new CourseApi(configuration);

/** 관리자 과정·회차 관리 API (FR-03). 인증 전까지 권한 검사 없음 (D-27). */
export const courseAdminApi = new CourseAdminApi(configuration);
