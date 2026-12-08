package com.resolveiq.integration;

import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** One database for the whole test run. TEST_DB_URL must point to a database that may be written to. */
class TestDatabase implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    private static PostgreSQLContainer<?> container;

    static boolean isAvailable() {
        return System.getenv("CI") != null || System.getenv("TEST_DB_URL") != null
                || DockerClientFactory.instance().isDockerAvailable();
    }

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        String url = System.getenv("TEST_DB_URL");
        String username = System.getenv("TEST_DB_USERNAME");
        String password = System.getenv("TEST_DB_PASSWORD");
        if (url == null) {
            PostgreSQLContainer<?> db = startContainer();
            url = db.getJdbcUrl();
            username = db.getUsername();
            password = db.getPassword();
        }
        TestPropertyValues.of("spring.datasource.url=" + url, "spring.datasource.username=" + username,
                "spring.datasource.password=" + password).applyTo(context);
    }

    private static synchronized PostgreSQLContainer<?> startContainer() {
        if (container == null) {
            container = new PostgreSQLContainer<>(
                    DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"));
            container.start(); // removed by Testcontainers when the JVM exits
        }
        return container;
    }
}
