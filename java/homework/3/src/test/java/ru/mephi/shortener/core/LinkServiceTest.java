package ru.mephi.shortener.core;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import ru.mephi.shortener.TestClock;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LinkServiceTest {
    private static final String URL = "https://example.org/a?foo=bar#section";
    private static final Duration DAY = Duration.ofDays(1);

    private final TestClock clock = new TestClock();
    private final MemoryStore store = new MemoryStore();
    private final List<URI> opened = new ArrayList<>();
    private LinkService service;

    @BeforeEach
    void setUp() throws IOException {
        service = new LinkService(store, clock, DAY, 5, 10, opened::add);
    }

    @Test
    void firstCreationRegistersUserAndSetsDefaults() throws IOException {
        assertNull(service.activeUser());
        ShortLink first = service.create(URL, null);
        ShortLink second = service.create(URL, 2);

        assertEquals(first.owner(), service.activeUser());
        assertEquals(first.owner(), second.owner());
        assertNotEquals(first.code(), second.code());
        assertEquals(5, first.limit());
        assertEquals(clock.instant().plus(DAY), first.expiresAt());
        assertEquals(List.of(first, second), service.list());
    }

    @Test
    void sameUrlHasDifferentCodeAndIsListedOnlyForItsOwner() throws IOException {
        ShortLink first = service.create(URL, 3);
        service.newUser();
        assertNull(service.activeUser());
        ShortLink second = service.create(URL, 3);

        assertNotEquals(first.owner(), second.owner());
        assertNotEquals(first.code(), second.code());
        assertEquals(List.of(second), service.list());
        service.use(first.owner());
        assertEquals(List.of(first), service.list());
    }

    @Test
    void onlyOwnerCanEditOrDeleteEvenThoughAnyoneCanOpen() throws IOException {
        ShortLink first = service.create(URL, 2);
        service.newUser();
        assertThrows(IllegalArgumentException.class, () -> service.delete(first.code()));
        service.create(URL, 1);

        assertThrows(IllegalArgumentException.class, () -> service.setLimit(first.code(), 3));
        assertThrows(IllegalArgumentException.class, () -> service.setTarget(first.code(), "https://example.com"));
        assertThrows(IllegalArgumentException.class, () -> service.delete(first.code()));
        assertEquals(1, service.open(first.code()).visits());
        assertEquals(List.of(URI.create(URL)), opened);
    }

    @Test
    void lastAllowedVisitOpensBrowserAndFurtherVisitsAreBlocked() throws IOException {
        ShortLink link = service.create(URL, 2);

        assertEquals(1, service.open(link.code()).visits());
        assertTrue(service.open(link.code()).exhausted());
        assertThrows(IllegalArgumentException.class, () -> service.open(link.code()));
        assertEquals(List.of(URI.create(URL), URI.create(URL)), opened);
        assertEquals(List.of(new Notice(link.owner(), link.code(), Notice.Reason.LIMIT)), service.takeNotices());
        assertTrue(service.takeNotices().isEmpty());
    }

    @Test
    void ownerReceivesLimitNoticeAfterVisitorUsesLastVisit() throws IOException {
        ShortLink link = service.create(URL, 1);
        service.newUser();
        service.create(URL, 2);
        service.open(link.code());
        assertTrue(service.takeNotices().isEmpty());

        service.use(link.owner());
        assertEquals(Notice.Reason.LIMIT, service.takeNotices().get(0).reason());
    }

    @ParameterizedTest
    @ValueSource(strings = {"PT1H", "P1D"})
    void expirationDeletesAtTheExactDeadlineAndNotifiesOnce(String duration) throws IOException {
        Duration ttl = Duration.parse(duration);
        service = new LinkService(store, clock, ttl, 5, 10, opened::add);
        ShortLink link = service.create(URL, 2);
        clock.advance(ttl.minusNanos(1));
        service.purgeExpired();
        assertEquals(List.of(link), service.list());

        clock.advance(Duration.ofNanos(1));
        service.purgeExpired();
        assertTrue(store.state.links().isEmpty());
        assertTrue(service.list().isEmpty());
        assertEquals(List.of(new Notice(link.owner(), link.code(), Notice.Reason.EXPIRED)), service.takeNotices());
        assertTrue(service.takeNotices().isEmpty());
    }

    @Test
    void openChecksExpirationBetweenScheduledSweeps() throws IOException {
        ShortLink link = service.create(URL, 1);
        clock.advance(DAY);

        assertThrows(IllegalArgumentException.class, () -> service.open(link.code()));
        assertTrue(opened.isEmpty());
        assertTrue(store.state.links().isEmpty());
        assertEquals(Notice.Reason.EXPIRED, service.takeNotices().get(0).reason());
    }

    @Test
    void increasingLimitReopensLinkWithoutResettingVisits() throws IOException {
        ShortLink link = service.create(URL, 1);
        service.open(link.code());
        service.setLimit(link.code(), 3);

        assertFalse(service.list().get(0).exhausted());
        assertEquals(2, service.open(link.code()).visits());
        assertEquals(3, service.list().get(0).limit());
    }

    @Test
    void limitCannotBeLowerThanVisitsAndCanCloseLinkAtCurrentCount() throws IOException {
        ShortLink link = service.create(URL, 3);
        service.open(link.code());
        service.open(link.code());

        assertThrows(IllegalArgumentException.class, () -> service.setLimit(link.code(), 1));
        service.setLimit(link.code(), 2);
        assertThrows(IllegalArgumentException.class, () -> service.open(link.code()));
        assertEquals(Notice.Reason.LIMIT, service.takeNotices().get(0).reason());
    }

    @Test
    void editingDestinationKeepsExpirationAndVisitCount() throws IOException {
        ShortLink link = service.create(URL, 3);
        service.open(link.code());
        clock.advance(Duration.ofMinutes(3));
        String changedUrl = "https://example.net/навигация";
        service.setTarget(link.code(), changedUrl);

        ShortLink openedLink = service.open(link.code());
        assertEquals(link.expiresAt(), openedLink.expiresAt());
        assertEquals(2, openedLink.visits());
        assertEquals(URI.create(changedUrl), opened.get(1));
    }

    @Test
    void deletedCodeCannotBeUsedOrReassigned() throws IOException {
        ShortLink link = service.create(URL, 3);
        service.delete(link.code());

        assertThrows(IllegalArgumentException.class, () -> service.open(link.code()));
        assertNotEquals(link.code(), service.create(URL, 1).code());
        assertTrue(service.takeNotices().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"example.org/path", "https:///path", "file:///tmp/data", "https://user@localhost",
            "https://example.org:70000", "https://example.org/a b"})
    void invalidUrlDoesNotRegisterUser(String url) {
        assertThrows(IllegalArgumentException.class, () -> service.create(url, 1));
        assertNull(service.activeUser());
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 11})
    void limitMustBeWithinConfiguredRange(int limit) throws IOException {
        assertThrows(IllegalArgumentException.class, () -> service.create(URL, limit));
        ShortLink link = service.create(URL, 10);
        assertThrows(IllegalArgumentException.class, () -> service.setLimit(link.code(), limit));
    }

    @Test
    void unregisteredUuidCannotBeSelected() throws IOException {
        ShortLink link = service.create(URL, 2);

        assertThrows(IllegalArgumentException.class, () -> service.use(UUID.randomUUID()));
        assertEquals(link.owner(), service.activeUser());
    }

    @Test
    void browserFailureRestoresCounterAndPendingNotices() throws IOException {
        service = new LinkService(store, clock, DAY, 5, 10, ignored -> {
            throw new IOException("Browser unavailable");
        });
        ShortLink link = service.create(URL, 1);

        assertThrows(IOException.class, () -> service.open(link.code()));
        assertEquals(link, store.state.links().get(link.code()));
        assertTrue(service.takeNotices().isEmpty());
    }

    @Test
    void storageFailureDoesNotOpenBrowserOrChangeLink() throws IOException {
        ShortLink link = service.create(URL, 1);
        store.failed = true;

        assertThrows(IOException.class, () -> service.open(link.code()));
        assertEquals(link, service.list().get(0));
        assertTrue(opened.isEmpty());
    }

    @Test
    void concurrentOpensCannotExceedLimit() throws Exception {
        ShortLink link = service.create(URL, 3);
        var visitors = Executors.newFixedThreadPool(4);
        Callable<Void> visit = () -> {
            try {
                service.open(link.code());
            } catch (IllegalArgumentException exception) {
                assertEquals("Лимит переходов исчерпан.", exception.getMessage());
            }
            return null;
        };
        try {
            for (var result : visitors.invokeAll(List.of(visit, visit, visit, visit, visit, visit))) {
                result.get(5, TimeUnit.SECONDS);
            }
        } finally {
            visitors.shutdownNow();
        }
        assertEquals(3, opened.size());
        assertEquals(1, service.takeNotices().size());
    }

    private static final class MemoryStore implements LinkStore {
        private State state = State.empty();
        private boolean failed;

        @Override
        public State load() {
            return state;
        }

        @Override
        public void save(State next) throws IOException {
            if (failed) {
                throw new IOException("Disk unavailable");
            }
            state = next;
        }
    }
}
