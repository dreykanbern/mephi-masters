package ru.mephi.shortener.core;

import java.io.IOException;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class LinkService {
    @FunctionalInterface
    public interface Browser {
        void open(URI target) throws IOException;
    }

    private final LinkStore store;
    private final Clock clock;
    private final Duration ttl;
    private final int defaultLimit;
    private final int maxLimit;
    private final Browser browser;
    private LinkStore.State state;

    public LinkService(LinkStore store, Clock clock, Duration ttl, int defaultLimit, int maxLimit, Browser browser)
            throws IOException {
        this.store = store;
        this.clock = clock;
        this.ttl = ttl;
        this.defaultLimit = defaultLimit;
        this.maxLimit = maxLimit;
        this.browser = browser;
        state = store.load();
    }

    public synchronized UUID activeUser() {
        return state.activeUser();
    }

    public synchronized void newUser() throws IOException {
        if (state.activeUser() != null) {
            selectUser(null);
        }
    }

    public synchronized void use(UUID owner) throws IOException {
        if (!state.users().contains(owner)) {
            throw new IllegalArgumentException("Пользователь с таким UUID не найден.");
        }
        selectUser(owner);
    }

    public synchronized ShortLink create(String target, Integer requestedLimit) throws IOException {
        URI url = ShortLink.parseUrl(target);
        int limit = requestedLimit == null ? defaultLimit : requestedLimit;
        checkLimit(limit);
        if (state.lastCode() == Long.MAX_VALUE) {
            throw new IllegalArgumentException("Закончились свободные коды коротких ссылок.");
        }

        UUID owner = state.activeUser();
        var users = new HashSet<>(state.users());
        if (owner == null) {
            do {
                owner = UUID.randomUUID();
            } while (!users.add(owner));
        }
        long number = state.lastCode() + 1;
        String code = Long.toString(number, 36);
        ShortLink link = new ShortLink(code, owner, url, clock.instant().plus(ttl), limit, 0);
        var links = new HashMap<>(state.links());
        links.put(code, link);
        save(new LinkStore.State(number, owner, users, links, state.notices()));
        return link;
    }

    public synchronized List<ShortLink> list() throws IOException {
        purgeExpired();
        return state.links().values().stream()
                .filter(link -> link.owner().equals(state.activeUser()))
                .sorted(Comparator.comparing(ShortLink::code))
                .toList();
    }

    public synchronized ShortLink open(String code) throws IOException {
        ShortLink link = find(code);
        if (link.exhausted()) {
            throw new IllegalArgumentException("Лимит переходов исчерпан.");
        }

        LinkStore.State previous = state;
        ShortLink visited = link.visited();
        replace(link, visited);
        try {
            browser.open(link.target());
        } catch (IOException exception) {
            try {
                save(previous);
            } catch (IOException restoreError) {
                restoreError.addSuppressed(exception);
                throw restoreError;
            }
            throw exception;
        }
        return visited;
    }

    public synchronized void setLimit(String code, int limit) throws IOException {
        ShortLink link = ownedLink(code);
        checkLimit(limit);
        if (limit < link.visits()) {
            throw new IllegalArgumentException("Лимит не может быть меньше числа переходов (" + link.visits() + ").");
        }
        replace(link, link.withLimit(limit));
    }

    public synchronized void setTarget(String code, String target) throws IOException {
        ShortLink link = ownedLink(code);
        replace(link, link.withTarget(ShortLink.parseUrl(target)));
    }

    public synchronized void delete(String code) throws IOException {
        ownedLink(code);
        var links = new HashMap<>(state.links());
        links.remove(code);
        saveLinks(links, state.notices());
    }

    public synchronized void purgeExpired() throws IOException {
        Instant now = clock.instant();
        List<ShortLink> expired = state.links().values().stream()
                .filter(link -> !now.isBefore(link.expiresAt()))
                .toList();
        if (expired.isEmpty()) {
            return;
        }
        var links = new HashMap<>(state.links());
        var notices = new ArrayList<>(state.notices());
        for (ShortLink link : expired) {
            links.remove(link.code());
            notices.add(new Notice(link.owner(), link.code(), Notice.Reason.EXPIRED));
        }
        saveLinks(links, notices);
    }

    public synchronized List<Notice> takeNotices() throws IOException {
        UUID owner = state.activeUser();
        List<Notice> notices = state.notices().stream().filter(notice -> notice.owner().equals(owner)).toList();
        if (!notices.isEmpty()) {
            List<Notice> remaining = state.notices().stream()
                    .filter(notice -> !notice.owner().equals(owner))
                    .toList();
            saveLinks(state.links(), remaining);
        }
        return notices;
    }

    private ShortLink find(String code) throws IOException {
        purgeExpired();
        ShortLink link = state.links().get(code);
        if (link == null) {
            throw new IllegalArgumentException("Ссылка не найдена или срок её действия истёк.");
        }
        return link;
    }

    private ShortLink ownedLink(String code) throws IOException {
        ShortLink link = find(code);
        if (!link.owner().equals(state.activeUser())) {
            throw new IllegalArgumentException("Изменять и удалять ссылку может только её владелец.");
        }
        return link;
    }

    private void checkLimit(int limit) {
        if (limit < 1 || limit > maxLimit) {
            throw new IllegalArgumentException("Лимит должен быть от 1 до " + maxLimit + ".");
        }
    }

    private void replace(ShortLink before, ShortLink after) throws IOException {
        var links = new HashMap<>(state.links());
        links.put(after.code(), after);
        var notices = new ArrayList<>(state.notices());
        if (!before.exhausted() && after.exhausted()) {
            notices.add(new Notice(after.owner(), after.code(), Notice.Reason.LIMIT));
        }
        saveLinks(links, notices);
    }

    private void selectUser(UUID owner) throws IOException {
        save(new LinkStore.State(state.lastCode(), owner, state.users(), state.links(), state.notices()));
    }

    private void saveLinks(Map<String, ShortLink> links, List<Notice> notices) throws IOException {
        save(new LinkStore.State(state.lastCode(), state.activeUser(), state.users(), links, notices));
    }

    private void save(LinkStore.State next) throws IOException {
        store.save(next);
        state = next;
    }
}
