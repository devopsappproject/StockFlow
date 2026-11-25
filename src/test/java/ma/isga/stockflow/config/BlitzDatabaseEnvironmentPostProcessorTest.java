package ma.isga.stockflow.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

@Tag("unitaire")
class BlitzDatabaseEnvironmentPostProcessorTest {

    private final BlitzDatabaseEnvironmentPostProcessor processor = new BlitzDatabaseEnvironmentPostProcessor();

    @Test
    void convertitDatabaseUrlEtExtraitLesIdentifiants() {
        MockEnvironment environment = new MockEnvironment();
        environment.setProperty("DATABASE_URL", "postgres://stockflow:secret@db.blitz.internal:5432/stockflow?sslmode=require");

        processor.postProcessEnvironment(environment, null);

        assertThat(environment.getProperty("spring.datasource.url"))
                .isEqualTo("jdbc:postgresql://db.blitz.internal:5432/stockflow?sslmode=require&user=stockflow&password=secret");
        assertThat(environment.getProperty("spring.datasource.username")).isEqualTo("stockflow");
        assertThat(environment.getProperty("spring.datasource.password")).isEqualTo("secret");
    }

    @Test
    void springDatasourceUrlEstPrioritaire() {
        MockEnvironment environment = new MockEnvironment();
        environment.setProperty("SPRING_DATASOURCE_URL", "jdbc:postgresql://autre-hote:5432/stockflow");
        environment.setProperty("DATABASE_URL", "postgres://ignore:ignore@db.blitz.internal:5432/stockflow");

        processor.postProcessEnvironment(environment, null);

        assertThat(environment.getProperty("spring.datasource.url"))
                .isEqualTo("jdbc:postgresql://autre-hote:5432/stockflow");
    }

    @Test
    void neFaitRienSansUrlDeBase() {
        MockEnvironment environment = new MockEnvironment();

        processor.postProcessEnvironment(environment, null);

        assertThat(environment.getProperty("spring.datasource.url")).isNull();
    }
}
