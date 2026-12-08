package com.resolveiq.integration;

import com.resolveiq.StubAiConfig;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;

/**
 * Full application against real PostgreSQL with pgvector. Uses TEST_DB_URL if set, otherwise starts a
 * container. Skipped on machines that have neither, but never in CI, where a missing database must fail.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Inherited
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(StubAiConfig.class)
@ContextConfiguration(initializers = TestDatabase.class)
@EnabledIf("com.resolveiq.integration.TestDatabase#isAvailable")
@interface IntegrationTest {
}
