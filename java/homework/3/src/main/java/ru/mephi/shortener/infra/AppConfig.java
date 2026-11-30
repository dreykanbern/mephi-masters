package ru.mephi.shortener.infra;

import ru.mephi.shortener.core.ShortLink;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.util.Properties;

public record AppConfig(String baseUrl, Duration ttl, long cleanupMillis, int defaultLimit, int maxLimit,
                        Path dataFile) {
    public static AppConfig load(Path file) throws IOException {
        var properties = new Properties();
        try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            properties.load(reader);
        }

        String baseUrl = value(properties, "short.base-url");
        var base = ShortLink.parseUrl(baseUrl);
        if (!baseUrl.endsWith("/") || base.getQuery() != null || base.getFragment() != null) {
            throw new IllegalArgumentException("short.base-url должен оканчиваться на /, без запроса и фрагмента.");
        }

        Duration ttl = duration(properties, "link.ttl");
        long cleanupMillis;
        try {
            Instant.now().plus(ttl);
            cleanupMillis = duration(properties, "cleanup.interval").toMillis();
        } catch (DateTimeException | ArithmeticException exception) {
            throw new IllegalArgumentException("Слишком большой интервал в настройках.", exception);
        }
        if (cleanupMillis < 1) {
            throw new IllegalArgumentException("cleanup.interval должен быть не меньше PT0.001S.");
        }

        int defaultLimit = integer(properties, "limit.default");
        int maxLimit = integer(properties, "limit.max");
        if (defaultLimit < 1 || defaultLimit > maxLimit) {
            throw new IllegalArgumentException("Нужно соблюдать условие 1 <= limit.default <= limit.max.");
        }
        Path directory = file.toAbsolutePath().getParent();
        Path dataFile = directory.resolve(value(properties, "storage.path")).normalize();
        return new AppConfig(baseUrl, ttl, cleanupMillis, defaultLimit, maxLimit, dataFile);
    }

    private static String value(Properties properties, String key) {
        String value = properties.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("В файле настроек отсутствует " + key + ".");
        }
        return value.strip();
    }

    private static Duration duration(Properties properties, String key) {
        Duration duration;
        try {
            duration = Duration.parse(value(properties, key));
        } catch (DateTimeException exception) {
            throw new IllegalArgumentException(key + " должен быть интервалом в формате ISO 8601, например PT1H.");
        }
        if (duration.isZero() || duration.isNegative()) {
            throw new IllegalArgumentException(key + " должен быть больше нуля.");
        }
        return duration;
    }

    private static int integer(Properties properties, String key) {
        try {
            return Integer.parseInt(value(properties, key));
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(key + " должен быть целым числом.", exception);
        }
    }
}
