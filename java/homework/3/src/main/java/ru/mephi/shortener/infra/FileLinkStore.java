package ru.mephi.shortener.infra;

import ru.mephi.shortener.core.LinkStore;
import ru.mephi.shortener.core.Notice;
import ru.mephi.shortener.core.ShortLink;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

public final class FileLinkStore implements LinkStore, AutoCloseable {
    private final Path file;
    private final FileChannel lock;

    public FileLinkStore(Path file) throws IOException {
        this.file = file.toAbsolutePath().normalize();
        Files.createDirectories(this.file.getParent());
        Path lockFile = this.file.resolveSibling(this.file.getFileName() + ".lock");
        lock = FileChannel.open(lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        try {
            if (lock.tryLock() == null) {
                throw new IOException("Файл уже открыт другим процессом.");
            }
        } catch (IOException | OverlappingFileLockException exception) {
            lock.close();
            throw new IOException("Не удалось заблокировать файл данных " + this.file + ".", exception);
        }
    }

    @Override
    public State load() throws IOException {
        if (Files.notExists(file)) {
            return State.empty();
        }
        List<String> rows = Files.readAllLines(file, StandardCharsets.UTF_8);
        try {
            return readState(rows);
        } catch (IllegalArgumentException | IndexOutOfBoundsException | DateTimeException exception) {
            throw new IOException("Повреждён файл данных " + file + ".", exception);
        }
    }

    private State readState(List<String> rows) {
        long lastCode = Long.parseLong(rows.get(0));
        UUID activeUser = null;
        var users = new HashSet<UUID>();
        var links = new HashMap<String, ShortLink>();
        var notices = new ArrayList<Notice>();
        for (String row : rows.subList(1, rows.size())) {
            String[] fields = row.split("\t", -1);
            switch (fields[0]) {
                case "active" -> activeUser = UUID.fromString(fields[1]);
                case "user" -> users.add(UUID.fromString(fields[1]));
                case "link" -> {
                    ShortLink link = readLink(fields);
                    if (links.put(link.code(), link) != null) {
                        throw new IllegalArgumentException("Повторяющийся код ссылки.");
                    }
                }
                case "notice" -> notices.add(new Notice(UUID.fromString(fields[1]), fields[2],
                        Notice.Reason.valueOf(fields[3])));
                default -> throw new IllegalArgumentException("Неизвестная запись в файле данных.");
            }
        }
        if (lastCode < 0 || (activeUser != null && !users.contains(activeUser))
                || links.values().stream().anyMatch(link -> !users.contains(link.owner())
                        || !validCode(link.code(), lastCode))
                || notices.stream().anyMatch(notice -> !users.contains(notice.owner())
                        || !validCode(notice.code(), lastCode))) {
            throw new IllegalArgumentException("В файле данных есть несогласованные записи.");
        }
        return new State(lastCode, activeUser, users, links, notices);
    }

    private ShortLink readLink(String[] fields) {
        return new ShortLink(fields[1], UUID.fromString(fields[2]), ShortLink.parseUrl(fields[3]),
                Instant.parse(fields[4]), Integer.parseInt(fields[5]), Integer.parseInt(fields[6]));
    }

    private boolean validCode(String code, long lastCode) {
        long number = Long.parseLong(code, 36);
        return number > 0 && number <= lastCode && Long.toString(number, 36).equals(code);
    }

    @Override
    public void save(State state) throws IOException {
        var rows = new ArrayList<String>();
        rows.add(Long.toString(state.lastCode()));
        if (state.activeUser() != null) {
            rows.add("active\t" + state.activeUser());
        }
        for (UUID user : state.users()) {
            rows.add("user\t" + user);
        }
        for (ShortLink link : state.links().values()) {
            rows.add(String.join("\t", "link", link.code(), link.owner().toString(), link.target().toString(),
                    link.expiresAt().toString(), Integer.toString(link.limit()), Integer.toString(link.visits())));
        }
        for (Notice notice : state.notices()) {
            rows.add(String.join("\t", "notice", notice.owner().toString(), notice.code(), notice.reason().name()));
        }

        Path temp = Files.createTempFile(file.getParent(), "links-", ".tmp");
        try {
            Files.write(temp, rows, StandardCharsets.UTF_8);
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    @Override
    public void close() throws IOException {
        lock.close();
    }
}
