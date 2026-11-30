package ru.mephi.shortener.cli;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.mephi.shortener.TestClock;
import ru.mephi.shortener.core.LinkService;
import ru.mephi.shortener.infra.AppConfig;
import ru.mephi.shortener.infra.FileLinkStore;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PipedReader;
import java.io.PipedWriter;
import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConsoleIntegrationTest {
    @TempDir
    Path directory;

    private final TestClock clock = new TestClock();
    private final List<URI> opened = new ArrayList<>();

    @Test
    void opensPastedShortLinkAndKeepsCounterAndUuidAfterRestart() throws IOException {
        AppConfig config = config("P1D", 4, 8);
        String first = run(config, """
                create https://example.org/a 1
                https://s.example/1
                open 1
                exit
                """);
        assertTrue(first.contains("Короткая ссылка https://s.example/1"));
        assertTrue(first.contains("Адрес передан браузеру https://example.org/a"));
        assertTrue(first.contains("Уведомление https://s.example/1  Лимит переходов исчерпан."));
        assertTrue(first.contains("Ошибка. Лимит переходов исчерпан."));

        String second = run(config, "user\nlist\nopen 1\n");
        assertTrue(second.contains(userLine(first)));
        assertTrue(second.contains("1/1 переходов"));
        assertTrue(second.contains("Ошибка. Лимит переходов исчерпан."));
        assertFalse(second.contains("Уведомление"));
        assertEquals(List.of(URI.create("https://example.org/a")), opened);
    }

    @Test
    void profilesHaveSeparateLinksAndOwnerReceivesPendingNoticeAfterRestart() throws IOException {
        AppConfig config = config("P1D", 4, 8);
        String first = run(config, """
                create https://example.org/a 1
                new-user
                create https://example.org/a
                list
                delete 1
                open 1
                """);
        assertTrue(first.contains("Короткая ссылка https://s.example/2"));
        assertTrue(first.contains("https://s.example/2  https://example.org/a  0/4 переходов"));
        assertFalse(first.contains("https://s.example/1  https://example.org/a"));
        assertTrue(first.contains("только её владелец"));
        assertFalse(first.contains("Уведомление"));

        String second = run(config, "use " + userLine(first).substring("UUID ".length()) + "\n" + """
                limit 1 2
                url 1 https://example.net/b
                open 1
                delete 1
                list
                """);
        assertTrue(second.contains("Уведомление https://s.example/1  Лимит переходов исчерпан."));
        assertTrue(second.contains("Лимит обновлён."));
        assertTrue(second.contains("Исходный адрес обновлён."));
        assertTrue(second.contains("Ссылок пока нет."));
        assertEquals(List.of(URI.create("https://example.org/a"), URI.create("https://example.net/b")), opened);
    }

    @Test
    void startupPurgesLinksExpiredWhileApplicationWasClosed() throws IOException {
        AppConfig config = config("PT1H", 4, 8);
        String first = run(config, "create https://example.org\nnew-user\nexit\n");
        clock.advance(Duration.ofHours(1));
        String owner = userLine(first).substring("UUID ".length());

        String second = run(config, "use " + owner + "\nlist\nopen 1\ncreate https://example.net\n");
        assertTrue(second.contains("Срок действия истёк. Ссылка удалена."));
        assertTrue(second.contains("Ссылок пока нет."));
        assertTrue(second.contains("Ссылка не найдена"));
        assertTrue(second.contains("Короткая ссылка https://s.example/2"));
        assertTrue(opened.isEmpty());
    }

    @Test
    void idleConsoleReceivesExpirationNoticeAndFileNoLongerContainsLink() throws Exception {
        AppConfig config = config("PT1H", 4, 8);
        var waitingForInput = new CountDownLatch(1);
        var expired = new CountDownLatch(1);
        var output = new PrintWriter(new StringWriter(), true) {
            @Override
            public void println(String line) {
                super.println(line);
                if (line.contains("Срок действия истёк. Ссылка удалена.")) {
                    expired.countDown();
                }
            }
        };
        try (var store = new FileLinkStore(config.dataFile());
             var pipe = new PipedReader();
             var commands = new PipedWriter(pipe)) {
            LinkService service = service(config, store);
            service.create("https://example.org", null);
            var input = new BufferedReader(pipe) {
                @Override
                public String readLine() throws IOException {
                    waitingForInput.countDown();
                    return super.readLine();
                }
            };
            var session = Executors.newSingleThreadExecutor();
            try {
                var finished = session.submit(() -> {
                    new Console(service, input, output, config.baseUrl(), config.cleanupMillis()).run();
                    return null;
                });
                assertTrue(waitingForInput.await(5, TimeUnit.SECONDS));
                clock.advance(Duration.ofHours(1));
                assertTrue(expired.await(5, TimeUnit.SECONDS));
                commands.write("exit\n");
                commands.flush();
                finished.get(5, TimeUnit.SECONDS);
                assertTrue(store.load().links().isEmpty());
            } finally {
                session.shutdownNow();
            }
        }
    }

    @Test
    void invalidCommandsShowHintsAndApplicationStillAcceptsValidInput() throws IOException {
        String output = run(config("P1D", 4, 8), """
                help
                create
                create https://example.org a
                create https://example.org 9
                create file:///etc/hosts
                use 1-1-1-1-1
                open https://wrong.example/1
                what
                create https://example.org
                list
                """);
        assertTrue(output.contains("Пример создания"));
        assertTrue(output.contains("Неподходящее число аргументов"));
        assertTrue(output.contains("Лимит должен быть целым числом"));
        assertTrue(output.contains("Лимит должен быть от 1 до 8"));
        assertTrue(output.contains("Введите полный HTTP(S)-адрес"));
        assertTrue(output.contains("Введите UUID целиком"));
        assertTrue(output.contains("Введите короткую ссылку или её код"));
        assertTrue(output.contains("Неизвестная команда"));
        assertTrue(output.contains("0/4 переходов"));
    }

    @Test
    void settingsAndRelativeDataPathAreReadFromFile() throws IOException {
        AppConfig config = config("PT2H", 6, 12);
        assertEquals("https://s.example/", config.baseUrl());
        assertEquals(Duration.ofHours(2), config.ttl());
        assertEquals(20, config.cleanupMillis());
        assertEquals(6, config.defaultLimit());
        assertEquals(12, config.maxLimit());
        assertEquals(directory.resolve("data/links.tsv"), config.dataFile());
    }

    @Test
    void invalidSettingsAreRejectedAtStartup() {
        assertThrows(IllegalArgumentException.class, () -> config("P1D", 8, 4));
        assertThrows(IllegalArgumentException.class, () -> config("PT0S", 4, 8));
    }

    @Test
    void simultaneousAccessToSameFileIsRejectedUntilFirstStoreCloses() throws IOException {
        Path file = config("P1D", 4, 8).dataFile();
        try (var store = new FileLinkStore(file)) {
            assertTrue(store.load().links().isEmpty());
            assertThrows(IOException.class, () -> {
                try (var another = new FileLinkStore(file)) {
                    another.load();
                }
            });
        }
        try (var store = new FileLinkStore(file)) {
            assertTrue(store.load().links().isEmpty());
        }
    }

    @Test
    void corruptStateFailsToLoadWithoutOverwritingIt() throws IOException {
        Path file = directory.resolve("links.tsv");
        String badData = "2\nlink\t1\tinvalid-uuid\n";
        Files.writeString(file, badData);
        try (var store = new FileLinkStore(file)) {
            assertThrows(IOException.class, store::load);
        }
        assertEquals(badData, Files.readString(file));
    }

    private AppConfig config(String ttl, int defaultLimit, int maxLimit) throws IOException {
        Path file = directory.resolve("shortener.properties");
        Files.writeString(file, """
                short.base-url=https://s.example/
                link.ttl=%s
                cleanup.interval=PT0.02S
                limit.default=%d
                limit.max=%d
                storage.path=data/links.tsv
                """.formatted(ttl, defaultLimit, maxLimit));
        return AppConfig.load(file);
    }

    private String run(AppConfig config, String commands) throws IOException {
        var output = new StringWriter();
        try (var store = new FileLinkStore(config.dataFile())) {
            var input = new BufferedReader(new StringReader(commands));
            var writer = new PrintWriter(output, true);
            new Console(service(config, store), input, writer, config.baseUrl(), config.cleanupMillis()).run();
        }
        return output.toString();
    }

    private LinkService service(AppConfig config, FileLinkStore store) throws IOException {
        return new LinkService(store, clock, config.ttl(), config.defaultLimit(), config.maxLimit(), opened::add);
    }

    private String userLine(String output) {
        return output.lines().filter(line -> line.startsWith("UUID ")).findFirst().orElseThrow();
    }
}
