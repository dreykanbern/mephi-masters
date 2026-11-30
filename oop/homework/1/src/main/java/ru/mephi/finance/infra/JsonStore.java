package ru.mephi.finance.infra;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import ru.mephi.finance.core.FinanceStore;
import ru.mephi.finance.core.Wallet;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Map;

public final class JsonStore implements FinanceStore, AutoCloseable {
    private static final JsonMapper JSON = JsonMapper.builder()
            .addModule(new JavaTimeModule())
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(SerializationFeature.INDENT_OUTPUT)
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .build();
    private static final TypeReference<Map<String, AccountData>> ACCOUNTS = new TypeReference<>() {
    };

    private final Path file;
    private final FileChannel lock;

    public JsonStore(Path file) throws IOException {
        this.file = file.toAbsolutePath().normalize();
        if (this.file.getFileName() == null || Files.isDirectory(this.file)) {
            throw new IllegalArgumentException("Укажите путь к файлу данных, например .finance/accounts.json.");
        }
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
    public Map<String, AccountData> load() throws IOException {
        if (Files.notExists(file)) {
            return Map.of();
        }
        try {
            Map<String, AccountData> accounts = JSON.readValue(file.toFile(), ACCOUNTS);
            if (accounts == null || accounts.values().stream().anyMatch(account -> account == null)) {
                throw new IOException("В файле данных отсутствуют записи пользователей.");
            }
            return accounts;
        } catch (JsonProcessingException exception) {
            throw new IOException("Не удалось прочитать файл данных " + file + ".", exception);
        }
    }

    @Override
    public void save(Map<String, AccountData> accounts) throws IOException {
        Path temp = Files.createTempFile(file.getParent(), "finance-", ".json");
        try {
            JSON.writeValue(temp.toFile(), accounts);
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    public static void exportWallet(Path file, Wallet.Snapshot snapshot) throws IOException {
        Files.write(file, JSON.writeValueAsBytes(snapshot), StandardOpenOption.CREATE_NEW);
    }

    public static Wallet.Snapshot importWallet(Path file) throws IOException {
        try {
            Wallet.Snapshot snapshot = JSON.readValue(file.toFile(), Wallet.Snapshot.class);
            if (snapshot == null) {
                throw new IOException("В файле отсутствует кошелёк.");
            }
            return snapshot;
        } catch (JsonProcessingException exception) {
            throw new IOException("Не удалось прочитать снимок кошелька " + file + ".", exception);
        }
    }

    @Override
    public void close() throws IOException {
        lock.close();
    }
}
