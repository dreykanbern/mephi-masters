package ru.mephi.shortener.cli;

import ru.mephi.shortener.core.LinkService;
import ru.mephi.shortener.core.Notice;
import ru.mephi.shortener.core.ShortLink;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public final class Console {
    private final LinkService service;
    private final BufferedReader input;
    private final PrintWriter output;
    private final String baseUrl;
    private final long cleanupMillis;
    private boolean stopped;

    public Console(LinkService service, BufferedReader input, PrintWriter output, String baseUrl, long cleanupMillis) {
        this.service = service;
        this.input = input;
        this.output = output;
        this.baseUrl = baseUrl;
        this.cleanupMillis = cleanupMillis;
    }

    public void run() throws IOException {
        output.println("Сокращение ссылок. Введите help для списка команд.");
        refresh();
        var cleanup = Executors.newSingleThreadScheduledExecutor();
        cleanup.scheduleWithFixedDelay(this::refresh, cleanupMillis, cleanupMillis, TimeUnit.MILLISECONDS);
        try {
            String line;
            while ((line = input.readLine()) != null) {
                if (!execute(line.strip())) {
                    break;
                }
            }
        } finally {
            cleanup.shutdown();
            synchronized (this) {
                stopped = true;
            }
        }
    }

    private synchronized boolean execute(String line) {
        if (line.isEmpty()) {
            return true;
        }
        try {
            if (line.startsWith(baseUrl)) {
                open(line);
            } else if (!command(line.split("\\s+"))) {
                return false;
            }
        } catch (IllegalArgumentException | IOException exception) {
            printError(exception);
        }
        refresh();
        return true;
    }

    private boolean command(String[] words) throws IOException {
        String command = words[0].toLowerCase(Locale.ROOT);
        switch (command) {
            case "create" -> {
                checkArguments(words, 2, 3);
                create(words[1], words.length == 3 ? number(words[2]) : null);
            }
            case "open" -> {
                checkArguments(words, 2, 2);
                open(words[1]);
            }
            case "list" -> {
                checkArguments(words, 1, 1);
                list();
            }
            case "limit" -> {
                checkArguments(words, 3, 3);
                service.setLimit(code(words[1]), number(words[2]));
                output.println("Лимит обновлён.");
            }
            case "url" -> {
                checkArguments(words, 3, 3);
                service.setTarget(code(words[1]), words[2]);
                output.println("Исходный адрес обновлён.");
            }
            case "delete" -> {
                checkArguments(words, 2, 2);
                service.delete(code(words[1]));
                output.println("Ссылка удалена.");
            }
            case "user" -> {
                checkArguments(words, 1, 1);
                showUser();
            }
            case "use" -> {
                checkArguments(words, 2, 2);
                service.use(uuid(words[1]));
                showUser();
            }
            case "new-user" -> {
                checkArguments(words, 1, 1);
                service.newUser();
                output.println("Новый UUID появится после команды create.");
            }
            case "help" -> {
                checkArguments(words, 1, 1);
                help();
            }
            case "exit" -> {
                checkArguments(words, 1, 1);
                return false;
            }
            default -> throw new IllegalArgumentException("Неизвестная команда. Введите help.");
        }
        return true;
    }

    private void create(String url, Integer limit) throws IOException {
        boolean firstLink = service.activeUser() == null;
        ShortLink link = service.create(url, limit);
        if (firstLink) {
            showUser();
        }
        output.println("Короткая ссылка " + baseUrl + link.code());
    }

    private void open(String shortLink) throws IOException {
        ShortLink link = service.open(code(shortLink));
        output.println("Адрес передан браузеру " + link.target());
    }

    private void list() throws IOException {
        List<ShortLink> links = service.list();
        if (links.isEmpty()) {
            output.println("Ссылок пока нет.");
        }
        for (ShortLink link : links) {
            String status = link.exhausted() ? "лимит исчерпан" : "доступна";
            output.printf("%s  %s  %d/%d переходов  до %s  (%s)%n", baseUrl + link.code(),
                    link.target(), link.visits(), link.limit(), link.expiresAt(), status);
        }
    }

    private void showUser() {
        UUID current = service.activeUser();
        output.println(current == null ? "UUID появится после команды create." : "UUID " + current);
    }

    private synchronized void refresh() {
        if (stopped) {
            return;
        }
        try {
            service.purgeExpired();
            for (Notice notice : service.takeNotices()) {
                String reason = switch (notice.reason()) {
                    case LIMIT -> "Лимит переходов исчерпан.";
                    case EXPIRED -> "Срок действия истёк. Ссылка удалена.";
                };
                output.println("Уведомление " + baseUrl + notice.code() + "  " + reason);
            }
        } catch (IOException exception) {
            printError(exception);
        }
    }

    private void printError(Exception exception) {
        output.println("Ошибка. " + exception.getMessage());
    }

    private String code(String input) {
        String code = input.startsWith(baseUrl) ? input.substring(baseUrl.length()) : input;
        if (!code.matches("[a-z0-9]+")) {
            throw new IllegalArgumentException("Введите короткую ссылку или её код.");
        }
        return code;
    }

    private void checkArguments(String[] words, int min, int max) {
        if (words.length < min || words.length > max) {
            throw new IllegalArgumentException("Неподходящее число аргументов. Введите help.");
        }
    }

    private int number(String text) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Лимит должен быть целым числом.");
        }
    }

    private UUID uuid(String text) {
        try {
            UUID owner = UUID.fromString(text);
            if (!owner.toString().equalsIgnoreCase(text)) {
                throw new IllegalArgumentException();
            }
            return owner;
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Введите UUID целиком.");
        }
    }

    private void help() {
        output.println("""
                create <URL> [лимит]      Сократить ссылку
                open <ссылка или код>    Открыть исходный URL
                list                     Показать свои ссылки
                limit <ссылка> <лимит>   Изменить общее число разрешённых переходов
                url <ссылка> <URL>       Изменить исходный адрес
                delete <ссылка>          Удалить свою ссылку
                user                     Показать текущий UUID
                use <UUID>               Переключить профиль
                new-user                 Начать работу с новым профилем
                help                     Показать команды
                exit                     Выйти

                Короткую ссылку можно ввести без команды open.
                Пример создания
                create https://example.org/page 3
                """);
    }
}
