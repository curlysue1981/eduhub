# Eduhub

사내 교육과정 조회/수강 신청 시스템

- 요구사항과 결정 사항: [docs/requirements.md](docs/requirements.md)

## 백엔드 (backend/)

Java 21, Spring Boot 3, Gradle(Kotlin DSL). 데이터베이스는 SQL Server.

### 준비
1. JDK 21을 설치하고 `JAVA_HOME`을 JDK 21로 지정한다.
2. 저장소 루트에서 `.env.example`을 `.env`로 복사하고 SQL Server 접속 정보를 채운다. `.env`는 커밋하지 않는다.

### 명령 (backend 폴더에서 실행)
| 명령 | 하는 일 |
|---|---|
| `./gradlew test` | 테스트 실행. `.env`의 SQL Server에 접속한다 |
| `./gradlew check` | 테스트 + 포맷 검사(Spotless) |
| `./gradlew spotlessApply` | 코드 포맷 자동 수정 |
| `./gradlew bootRun` | dev 프로필로 서버 실행. `.env`의 DB 접속 정보가 필요하다 |

서버를 띄운 뒤 확인할 주소:
- 헬스 체크: http://localhost:8080/api/health
- API 문서(Swagger UI): http://localhost:8080/swagger-ui.html

### 패키지 구조 (`com.example.eduhub`)
| 패키지 | 역할 |
|---|---|
| `course` | 과정과 회차. enrollment를 참조하지 않는다 |
| `enrollment` | 신청, 대기, 취소, 승급, 수료. course를 참조한다 |
| `common` | 도메인과 무관한 공통 코드 (헬스 체크, OpenAPI 설정) |

### 설정 프로필
| 파일 | 용도 |
|---|---|
| `application.yml` | 모든 프로필 공통 설정. 기본 프로필은 dev |
| `application-dev.yml` | 개발용 SQL Server 접속. 접속 정보는 환경 변수(`.env`)로 받는다 |
| `application-test.yml` (src/test) | 테스트용 설정. dev와 같은 SQL Server에 Flyway 마이그레이션을 적용한다 |
