import { Configuration, CourseApi } from '@eduhub/api-client';

/**
 * 과정 API 클라이언트. 생성된 CourseApi 인스턴스는 여기서 한 번만 만든다.
 * basePath를 비워 같은 출처(/api/...)로 요청하고, 개발 서버 프록시가 백엔드(8080)로 넘긴다.
 */
export const courseApi = new CourseApi(new Configuration({ basePath: '' }));
