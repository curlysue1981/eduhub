// remote 모듈 타입 선언. 플러그인 타입 생성은 끄고(dts: false) 여기서 직접 선언한다.
declare module 'courseMfe/CourseListPage' {
  import type { ComponentType } from 'react';
  const CourseListPage: ComponentType;
  export default CourseListPage;
}

declare module 'courseMfe/CourseDetailPage' {
  import type { SessionResponse } from '@eduhub/api-client';
  import type { ComponentType, ReactNode } from 'react';
  const CourseDetailPage: ComponentType<{
    renderSessionAction?: (session: SessionResponse, ctx: { onChanged: () => void }) => ReactNode;
  }>;
  export default CourseDetailPage;
}

declare module 'courseMfe/AdminRoutes' {
  import type { ComponentType } from 'react';
  const AdminRoutes: ComponentType;
  export default AdminRoutes;
}

declare module 'enrollmentMfe/EnrollButton' {
  import type { SessionResponseStatusEnum } from '@eduhub/api-client';
  import type { ComponentType } from 'react';
  const EnrollButton: ComponentType<{
    sessionId: number;
    sessionStatus: SessionResponseStatusEnum;
    loggedIn: boolean;
    onEnrolled?: () => void;
  }>;
  export default EnrollButton;
}

declare module 'enrollmentMfe/MyEnrollmentsPage' {
  import type { ComponentType } from 'react';
  const MyEnrollmentsPage: ComponentType;
  export default MyEnrollmentsPage;
}

declare module 'enrollmentMfe/RosterPage' {
  import type { ComponentType } from 'react';
  const RosterPage: ComponentType;
  export default RosterPage;
}
