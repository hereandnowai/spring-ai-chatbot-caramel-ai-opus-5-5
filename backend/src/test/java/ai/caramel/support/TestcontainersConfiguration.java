package ai.caramel.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * The PostgreSQL 17 database for every {@code @SpringBootTest} (research A-19).
 *
 * <p>Import it with {@code @Import(TestcontainersConfiguration.class)}. The container uses the
 * same image as {@code compose.yaml}, so the SQL that runs in tests is the SQL that runs in
 * production. No embedded database is used anywhere.
 *
 * <p><strong>The whole test run shares this one database.</strong> The container is a static
 * field, started once, and the bean is declared with {@code destroyMethod = ""} so closing one
 * cached Spring context never stops it. Testcontainers' Ryuk sidecar removes it when the JVM exits.
 * Because data written by one test class is visible to every later one, tests must never assume
 * a table is empty, and every test that creates a user must use a unique email, for example
 * {@code "u-" + UUID.randomUUID() + "@example.com"}.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
            DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"));

    @Bean(destroyMethod = "")
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return POSTGRES;
    }
}
