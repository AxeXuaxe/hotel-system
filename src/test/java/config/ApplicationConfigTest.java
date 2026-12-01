package config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ApplicationConfigTest {

    @TempDir
    Path tempDir;

    @Test
    void devAndTestConfigurationsDiffer() {
        ApplicationConfig dev = ApplicationConfig.load(Path.of("config/dev.properties"));
        ApplicationConfig test = ApplicationConfig.load(Path.of("config/test.properties"));

        assertEquals("dev", dev.getEnvironment());
        assertEquals(2, dev.getMaxGuestsPerRoom());
        assertEquals(2, dev.getMinStayDays());
        assertEquals("test", test.getEnvironment());
        assertEquals(4, test.getMaxGuestsPerRoom());
        assertEquals(3, test.getMinStayDays());
    }

    @Test
    void systemPropertySelectsConfigurationFile() {
        String previous = System.getProperty(ApplicationConfig.CONFIG_PROPERTY);
        System.setProperty(ApplicationConfig.CONFIG_PROPERTY, "config/test.properties");
        try {
            ApplicationConfig config = ApplicationConfig.loadFromEnvironment();
            assertEquals("test", config.getEnvironment());
            assertEquals(4, config.getMaxGuestsPerRoom());
        } finally {
            restoreProperty(previous);
        }
    }

    @Test
    void missingFileIsRejected() {
        ConfigurationException ex = assertThrows(ConfigurationException.class,
                () -> ApplicationConfig.load(tempDir.resolve("missing.properties")));
        assertTrue(ex.getMessage().contains("not found"));
    }

    @Test
    void missingRequiredParameterIsRejected() throws IOException {
        Path file = write("""
                app.environment=dev
                max.guests.per.room=2
                """);
        ConfigurationException ex = assertThrows(ConfigurationException.class, () -> ApplicationConfig.load(file));
        assertTrue(ex.getMessage().contains("min.stay.days"));
    }

    @Test
    void textInsteadOfNumberIsRejected() throws IOException {
        Path file = write("""
                app.environment=dev
                max.guests.per.room=abc
                min.stay.days=2
                """);
        ConfigurationException ex = assertThrows(ConfigurationException.class, () -> ApplicationConfig.load(file));
        assertTrue(ex.getMessage().contains("max.guests.per.room"));
    }

    @Test
    void zeroLimitIsRejected() throws IOException {
        Path file = write("""
                app.environment=dev
                max.guests.per.room=0
                min.stay.days=2
                """);
        ConfigurationException ex = assertThrows(ConfigurationException.class, () -> ApplicationConfig.load(file));
        assertTrue(ex.getMessage().contains("positive"));
    }

    @Test
    void negativeStayIsRejected() throws IOException {
        Path file = write("""
                app.environment=test
                max.guests.per.room=4
                min.stay.days=-3
                """);
        ConfigurationException ex = assertThrows(ConfigurationException.class, () -> ApplicationConfig.load(file));
        assertTrue(ex.getMessage().contains("positive"));
    }

    @Test
    void unsupportedEnvironmentIsRejected() throws IOException {
        Path file = write("""
                app.environment=prod
                max.guests.per.room=2
                min.stay.days=2
                """);
        ConfigurationException ex = assertThrows(ConfigurationException.class, () -> ApplicationConfig.load(file));
        assertTrue(ex.getMessage().contains("prod"));
    }

    @Test
    void secretInsideFileIsRejected() throws IOException {
        Path file = write("""
                app.environment=dev
                max.guests.per.room=2
                min.stay.days=2
                admin.token=must-not-be-here
                """);
        ConfigurationException ex = assertThrows(ConfigurationException.class, () -> ApplicationConfig.load(file));
        assertTrue(ex.getMessage().contains("Secrets"));
    }

    @Test
    void tokenIsNotExposedByToString() {
        ApplicationConfig config = new ApplicationConfig("dev", 2, 2, "lab-token", "unit-test");

        assertTrue(config.isAdminTokenConfigured());
        assertTrue(config.adminTokenMatches("lab-token"));
        assertFalse(config.adminTokenMatches("other-token"));
        assertFalse(config.toString().contains("lab-token"));
    }

    private Path write(String content) throws IOException {
        Path file = tempDir.resolve("app.properties");
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file;
    }

    private static void restoreProperty(String previous) {
        if (previous == null) {
            System.clearProperty(ApplicationConfig.CONFIG_PROPERTY);
        } else {
            System.setProperty(ApplicationConfig.CONFIG_PROPERTY, previous);
        }
    }
}
