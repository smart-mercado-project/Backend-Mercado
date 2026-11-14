plugins {
    alias(libs.plugins.spring.boot)
    alias(libs.plugins.dependency.management)
    alias(libs.plugins.spotless)
    java
}

group = "com.mercado"
version = "0.0.1-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-oauth2-resource-server")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-restclient")
    implementation(libs.firebase.admin)
    implementation("com.github.ben-manes.caffeine:caffeine")
    implementation(libs.springdoc.scalar)
    implementation(libs.micrometer.prometheus)
    runtimeOnly(libs.postgresql)
    runtimeOnly(libs.flyway.postgresql)

    compileOnly(libs.lombok)
    annotationProcessor(libs.lombok)
    annotationProcessor("org.springframework.boot:spring-boot-configuration-processor")

    developmentOnly("org.springframework.boot:spring-boot-devtools")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-resttestclient")
    testImplementation("org.springframework.security:spring-security-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation(platform(libs.testcontainers.bom))
    testImplementation(libs.testcontainers.postgresql)
    testImplementation(libs.testcontainers.junit)
    testImplementation(libs.archunit.junit5)
    testCompileOnly(libs.lombok)
    testAnnotationProcessor(libs.lombok)
}

sourceSets {
    test {
        java.setSrcDirs(listOf("tests/java"))
        resources.setSrcDirs(listOf("tests/resources"))
    }
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}

tasks.test {
    useJUnitPlatform { excludeTags("capture-eval") }
}

// Manual evaluation of label reading on tests/resources/capture/labels; calls the real model when
// GEMINI_API_KEY is set. Not part of check: it costs money and its results vary.
val captureEval by tasks.registering(Test::class) {
    group = "verification"
    description = "Compares rule-based and LLM label reading on recorded labels."
    testClassesDirs =
        sourceSets.test
            .get()
            .output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform { includeTags("capture-eval") }
    outputs.upToDateWhen { false }
    environment(
        "CAPTURE_EVAL_REPORT",
        layout.buildDirectory
            .file("reports/capture-eval.md")
            .get()
            .asFile.path,
    )
}

tasks.register("resolveAllDependencies") {
    group = "build setup"
    description = "Downloads artifacts for every resolvable project configuration."
    doLast {
        configurations.filter { it.isCanBeResolved }.forEach { it.resolve() }
    }
}

spotless {
    java {
        googleJavaFormat()
        target("src/**/*.java", "tests/**/*.java")
    }
    kotlinGradle {
        ktlint()
    }
}
