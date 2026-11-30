package ru.mephi.shortener.core;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public interface LinkStore {
    State load() throws IOException;

    void save(State state) throws IOException;

    record State(long lastCode, UUID activeUser, Set<UUID> users, Map<String, ShortLink> links, List<Notice> notices) {
        public State {
            users = Set.copyOf(users);
            links = Map.copyOf(links);
            notices = List.copyOf(notices);
        }

        public static State empty() {
            return new State(0, null, Set.of(), Map.of(), List.of());
        }
    }
}
