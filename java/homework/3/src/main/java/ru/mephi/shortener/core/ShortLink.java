package ru.mephi.shortener.core;

import java.net.URI;
import java.time.Instant;
import java.util.UUID;

public record ShortLink(String code, UUID owner, URI target, Instant expiresAt, int limit, int visits) {
    public ShortLink {
        if (limit < 1 || visits < 0 || visits > limit) {
            throw new IllegalArgumentException("Некорректный счётчик переходов.");
        }
    }

    public boolean exhausted() {
        return visits == limit;
    }

    ShortLink withLimit(int newLimit) {
        return new ShortLink(code, owner, target, expiresAt, newLimit, visits);
    }

    ShortLink withTarget(URI newTarget) {
        return new ShortLink(code, owner, newTarget, expiresAt, limit, visits);
    }

    ShortLink visited() {
        return new ShortLink(code, owner, target, expiresAt, limit, visits + 1);
    }

    public static URI parseUrl(String value) {
        String message = "Введите полный HTTP(S)-адрес без логина и пароля, например https://example.org/page.";
        URI url;
        try {
            url = URI.create(value);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException(message, exception);
        }
        String scheme = url.getScheme();
        if ((!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))
                || url.getHost() == null || url.getUserInfo() != null || url.getPort() == 0 || url.getPort() > 65535) {
            throw new IllegalArgumentException(message);
        }
        return url;
    }
}
