plugins {
    java
    jacoco
    id("org.springframework.boot") version "3.5.16"
    id("io.spring.dependency-management") version "1.1.7"
    id("com.diffplug.spotless") version "7.2.1"
}

group = "com.example"
version = "0.0.1-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.flywaydb:flyway-core")
    implementation("org.flywaydb:flyway-sqlserver")
    implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:2.8.17")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-oauth2-resource-server")
    runtimeOnly("com.microsoft.sqlserver:mssql-jdbc")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.security:spring-security-test")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// 소스와 테스트 실행 인코딩을 OS 기본값(Windows 한글: MS949)과 무관하게 UTF-8로 고정한다
tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
}

tasks.withType<Test> {
    useJUnitPlatform()
    defaultCharacterEncoding = "UTF-8"
}

// 커버리지 (NFR-05, D-73): 서비스 계층(*Service, 상위 서비스 *Facade) 클래스 하나라도 라인 커버리지 70% 미만이면 실패한다
// 실행: ./gradlew test jacocoTestCoverageVerification, 리포트: build/reports/jacoco/test/html
jacoco {
    toolVersion = "0.8.13"
}

val serviceLayerClasses =
    sourceSets.main.get().output.classesDirs.asFileTree.matching {
        include("**/*Service.class", "**/*Service$*.class", "**/*Facade.class", "**/*Facade$*.class")
    }

tasks.test {
    finalizedBy(tasks.jacocoTestReport)
}

tasks.jacocoTestReport {
    dependsOn(tasks.test)
    classDirectories.setFrom(serviceLayerClasses)
    reports {
        xml.required = true
        html.required = true
    }
}

tasks.jacocoTestCoverageVerification {
    dependsOn(tasks.test)
    classDirectories.setFrom(serviceLayerClasses)
    violationRules {
        // 합계가 아니라 클래스마다 70% 이상이어야 한다
        rule {
            element = "CLASS"
            limit {
                counter = "LINE"
                value = "COVEREDRATIO"
                minimum = "0.70".toBigDecimal()
            }
        }
    }
}

// 포맷 검사: ./gradlew spotlessCheck (check에 포함), 자동 수정: ./gradlew spotlessApply
spotless {
    // 줄바꿈은 OS와 무관하게 LF로 통일한다 (저장소 루트 .gitattributes와 같은 기준)
    lineEndings = com.diffplug.spotless.LineEnding.UNIX
    java {
        googleJavaFormat()
        removeUnusedImports()
        trimTrailingWhitespace()
        endWithNewline()
    }
    kotlinGradle {
        ktlint()
    }
}
