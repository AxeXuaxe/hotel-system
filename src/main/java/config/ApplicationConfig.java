package config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Properties;
import java.util.Set;

/**
 * Загружает настройки из внешнего файла и не хранит секреты в репозитории.
 * Путь к файлу: сначала -Dapp.config, затем переменная APP_CONFIG.
 * Ключ административной отмены читается только из APP_ADMIN_TOKEN.
 */
public final class ApplicationConfig {
    public static final String CONFIG_PROPERTY = "app.config";
    public static final String CONFIG_ENV = "APP_CONFIG";
    public static final String ADMIN_TOKEN_ENV = "APP_ADMIN_TOKEN";

    private static final Logger log = LoggerFactory.getLogger(ApplicationConfig.class);
    private static final Set<String> SUPPORTED_ENVIRONMENTS = Set.of("dev", "test");

    private final String environment;
    private final int maxGuestsPerRoom;
    private final int minStayDays;
    private final String adminToken;
    private final String source;

    public ApplicationConfig(String environment,
                             int maxGuestsPerRoom,
                             int minStayDays,
                             String adminToken,
                             String source) {
        this.environment = environment;
        this.maxGuestsPerRoom = maxGuestsPerRoom;
        this.minStayDays = minStayDays;
        this.adminToken = blankToNull(adminToken);
        this.source = source;
    }

    public static ApplicationConfig loadFromEnvironment() {
        String fromProperty = System.getProperty(CONFIG_PROPERTY);
        if (fromProperty != null && !fromProperty.isBlank()) {
            log.info("Configuration path taken from system property {}: {}",
                    CONFIG_PROPERTY, fromProperty.trim());
            return load(Path.of(fromProperty.trim()));
        }
        String fromEnv = System.getenv(CONFIG_ENV);
        if (fromEnv != null && !fromEnv.isBlank()) {
            log.info("Configuration path taken from environment variable {}: {}",
                    CONFIG_ENV, fromEnv.trim());
            return load(Path.of(fromEnv.trim()));
        }
        log.error("Configuration rejected: path is not set. Pass -D{} or {}",
                CONFIG_PROPERTY, CONFIG_ENV);
        throw new ConfigurationException(
                "Configuration path is not set. Use -Dapp.config or APP_CONFIG.");
    }

    public static ApplicationConfig load(Path path) {
        if (path == null) {
            log.error("Configuration rejected: path is empty");
            throw new ConfigurationException("Configuration path is empty.");
        }
        if (!Files.isRegularFile(path)) {
            log.error("Configuration rejected: file not found: {}", path);
            throw new ConfigurationException("Configuration file not found: " + path);
        }

        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            properties.load(reader);
        } catch (IOException ex) {
            log.error("Configuration rejected: cannot read file {}: {}", path, ex.getMessage());
            throw new ConfigurationException("Cannot read configuration file: " + path);
        }

        rejectSecretsInFile(properties);
        String selectedEnvironment = requireEnvironment(properties);
        int guests = requirePositiveInt(properties, "max.guests.per.room");
        int stay = requirePositiveInt(properties, "min.stay.days");
        String token = readAdminToken();
        log.info(
                "Configuration loaded: environment={}, maxGuestsPerRoom={}, minStayDays={}, adminTokenConfigured={}",
                selectedEnvironment,
                guests,
                stay,
                token != null);
        log.info("Configuration file: {}", path.toAbsolutePath());
        return new ApplicationConfig(selectedEnvironment, guests, stay, token, path.toString());
    }

    public String getEnvironment() {
        return environment;
    }

    public int getMaxGuestsPerRoom() {
        return maxGuestsPerRoom;
    }

    public int getMinStayDays() {
        return minStayDays;
    }

    public String getSource() {
        return source;
    }

    public boolean isAdminTokenConfigured() {
        return adminToken != null;
    }

    public boolean adminTokenMatches(String provided) {
        if (adminToken == null || provided == null || provided.isBlank()) {
            return false;
        }
        byte[] expected = adminToken.getBytes(StandardCharsets.UTF_8);
        byte[] actual = provided.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, actual);
    }

    @Override
    public String toString() {
        return "ApplicationConfig{environment=" + environment
                + ", maxGuestsPerRoom=" + maxGuestsPerRoom
                + ", minStayDays=" + minStayDays
                + ", adminTokenConfigured=" + isAdminTokenConfigured()
                + ", source=" + source
                + "}";
    }

    private static void rejectSecretsInFile(Properties properties) {
        if (properties.getProperty("admin.token") != null
                || properties.getProperty("app.admin.token") != null) {
            log.error("Configuration rejected: a secret is stored in the configuration file");
            throw new ConfigurationException(
                    "Secrets must not be stored in the configuration file. Use APP_ADMIN_TOKEN.");
        }
    }

    private static String requireEnvironment(Properties properties) {
        String raw = properties.getProperty("app.environment");
        if (raw == null || raw.isBlank()) {
            log.error("Configuration rejected: required parameter 'app.environment' is missing");
            throw new ConfigurationException("Required parameter is missing: app.environment");
        }
        String selected = raw.trim();
        if (!SUPPORTED_ENVIRONMENTS.contains(selected)) {
            log.error("Configuration rejected: unsupported environment '{}'", selected);
            throw new ConfigurationException("Unsupported environment: " + selected);
        }
        return selected;
    }

    private static int requirePositiveInt(Properties properties, String key) {
        String raw = properties.getProperty(key);
        if (raw == null || raw.isBlank()) {
            log.error("Configuration rejected: required parameter '{}' is missing", key);
            throw new ConfigurationException("Required parameter is missing: " + key);
        }
        int value;
        try {
            value = Integer.parseInt(raw.trim());
        } catch (NumberFormatException ex) {
            log.error("Configuration rejected: parameter '{}' is not an integer", key);
            throw new ConfigurationException("Parameter must be an integer: " + key);
        }
        if (value <= 0) {
            log.error("Configuration rejected: parameter '{}' must be positive, got {}", key, value);
            throw new ConfigurationException("Parameter must be positive: " + key);
        }
        return value;
    }

    private static String readAdminToken() {
        String value = System.getenv(ADMIN_TOKEN_ENV);
        if (value == null || value.isBlank()) {
            log.info("Admin access key is not set. Administrative cancellation will be unavailable");
            return null;
        }
        log.info("Admin access key is configured via {}", ADMIN_TOKEN_ENV);
        return value;
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value;
    }
}
