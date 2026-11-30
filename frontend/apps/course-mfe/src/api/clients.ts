import { AuthApi, EnrollmentApi } from '@eduhub/api-client';
import { configuration, http } from './http';

/** 로그인·내 정보 API */
export const authApi = new AuthApi(configuration, undefined, http);

/** 수강 신청·내 신청 내역 API (명단·수료 API는 courseApi.ts의 courseAdminApi에 있다) */
export const enrollmentApi = new EnrollmentApi(configuration, undefined, http);
