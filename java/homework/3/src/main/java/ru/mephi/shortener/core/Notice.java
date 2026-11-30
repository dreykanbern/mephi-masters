package ru.mephi.shortener.core;

import java.util.UUID;

public record Notice(UUID owner, String code, Reason reason) {
    public enum Reason {
        LIMIT,
        EXPIRED
    }
}
