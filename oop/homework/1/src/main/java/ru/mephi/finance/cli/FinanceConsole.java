package ru.mephi.finance.cli;

import ru.mephi.finance.core.FinanceService;
import ru.mephi.finance.core.Transaction;
import ru.mephi.finance.infra.JsonStore;

import java.io.BufferedReader;
import java.io.Console;
import java.io.IOException;
import java.io.PrintWriter;
import java.math.BigDecimal;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

public final class FinanceConsole {
    private static final Pattern WORD = Pattern.compile("\\s*(?:\"([^\"]*)\"|([^\\s\"]+))(?=\\s|$)");

    private final FinanceService service;
    private final BufferedReader input;
    private final PrintWriter output;
    private final Clock clock;
    private final Console terminal;

    public FinanceConsole(FinanceService service, BufferedReader input, PrintWriter output, Clock clock,
                          Console terminal) {
        this.service = service;
        this.input = input;
        this.output = output;
        this.clock = clock;
        this.terminal = terminal;
    }

    public void run() throws IOException {
        output.println("Личные финансы. Введите help для списка команд.");
        String line;
        while ((line = terminal == null ? input.readLine() : terminal.readLine()) != null) {
            if (line.isBlank()) {
                continue;
            }
            try {
                if (!execute(words(line.strip()))) {
                    return;
                }
            } catch (FileAlreadyExistsException exception) {
                output.println("Ошибка. Файл уже существует. Укажите другое имя.");
            } catch (IllegalArgumentException | IOException exception) {
                output.println("Ошибка. " + exception.getMessage());
            }
        }
        service.save();
    }

    private boolean execute(List<String> words) throws IOException {
        String command = words.get(0).toLowerCase(Locale.ROOT);
        switch (command) {
            case "register", "login" -> authenticate(words, command.equals("register"));
            case "logout" -> {
                arguments(words, 1, 1);
                service.logout();
                output.println("Кошельки сохранены. Сеанс завершён.");
            }
            case "category" -> category(words);
            case "budget" -> budget(words);
            case "income", "expense" -> transaction(words, command.equals("income")
                    ? Transaction.Type.INCOME : Transaction.Type.EXPENSE);
            case "transfer" -> {
                arguments(words, 3, 4);
                List<String> warnings = service.transfer(words.get(1), amount(words.get(2)), operationDate(words, 3));
                output.println("Перевод записан в оба кошелька.");
                showWarnings(warnings);
            }
            case "report" -> report(words);
            case "export" -> {
                arguments(words, 2, 2);
                JsonStore.exportWallet(path(words.get(1)), service.wallet().snapshot());
                output.println("Снимок кошелька сохранён.");
            }
            case "import" -> {
                arguments(words, 2, 2);
                service.wallet();
                service.restore(JsonStore.importWallet(path(words.get(1))));
                output.println("Кошелёк восстановлен из снимка.");
            }
            case "help" -> {
                arguments(words, 1, 1);
                help();
            }
            case "exit" -> {
                arguments(words, 1, 1);
                service.save();
                return false;
            }
            default -> throw new IllegalArgumentException("Неизвестная команда. Введите help.");
        }
        return true;
    }

    private void authenticate(List<String> words, boolean registration) throws IOException {
        arguments(words, 2, 2);
        char[] password = readPassword();
        try {
            if (registration) {
                service.register(words.get(1), password);
                output.println("Пользователь создан. Войдите через login.");
            } else {
                service.login(words.get(1), password);
                output.println("Вход выполнен для " + service.currentLogin() + ".");
            }
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    private char[] readPassword() throws IOException {
        if (terminal != null) {
            char[] password = terminal.readPassword("Пароль ");
            if (password != null) {
                return password;
            }
        } else {
            output.println("Введите пароль");
            String line = input.readLine();
            if (line != null) {
                return line.toCharArray();
            }
        }
        throw new IOException("Ввод закончился до пароля.");
    }

    private void category(List<String> words) {
        arguments(words, 3, 4);
        var wallet = service.wallet();
        switch (words.get(1)) {
            case "add" -> {
                arguments(words, 3, 3);
                wallet.addCategory(words.get(2));
                output.println("Категория добавлена.");
            }
            case "rename" -> {
                arguments(words, 4, 4);
                wallet.renameCategory(words.get(2), words.get(3));
                output.println("Категория переименована.");
            }
            case "delete" -> {
                arguments(words, 3, 3);
                wallet.deleteCategory(words.get(2));
                output.println("Категория удалена.");
            }
            default -> throw new IllegalArgumentException("Укажите category add, category rename или category delete.");
        }
    }

    private void budget(List<String> words) {
        arguments(words, 3, 3);
        var wallet = service.wallet();
        String category = words.get(1);
        if (words.get(2).equals("remove")) {
            wallet.removeBudget(category);
            output.println("Бюджет снят.");
        } else {
            List<String> warnings = wallet.setBudget(category, amount(words.get(2)));
            output.println("Бюджет обновлён.");
            showWarnings(warnings);
        }
    }

    private void transaction(List<String> words, Transaction.Type type) {
        arguments(words, 3, 4);
        List<String> warnings = service.wallet().add(type, words.get(1), amount(words.get(2)), operationDate(words, 3));
        output.println("Операция добавлена.");
        showWarnings(warnings);
    }

    private void report(List<String> words) throws IOException {
        if (words.size() % 2 == 0) {
            throw new IllegalArgumentException("Для каждого параметра отчёта укажите значение.");
        }
        List<String> categories = new ArrayList<>();
        LocalDate from = null;
        LocalDate to = null;
        Path file = null;
        for (int i = 1; i < words.size(); i += 2) {
            String value = words.get(i + 1);
            switch (words.get(i)) {
                case "--category" -> categories.add(value);
                case "--from" -> from = date(value);
                case "--to" -> to = date(value);
                case "--file" -> file = path(value);
                default -> throw new IllegalArgumentException("Неизвестный параметр отчёта " + words.get(i) + ".");
            }
        }
        String report = ReportFormatter.format(service.wallet().report(categories, from, to));
        if (file == null) {
            output.print(report);
            output.flush();
        } else {
            Files.writeString(file, report, StandardOpenOption.CREATE_NEW);
            output.println("Отчёт сохранён.");
        }
    }

    private void showWarnings(List<String> warnings) {
        warnings.forEach(message -> output.println("Предупреждение. " + message));
    }

    private List<String> words(String line) {
        var words = new ArrayList<String>();
        var matcher = WORD.matcher(line);
        int position = 0;
        while (position < line.length()) {
            matcher.region(position, line.length());
            if (!matcher.lookingAt()) {
                throw new IllegalArgumentException("Проверьте кавычки и пробелы в команде.");
            }
            words.add(matcher.group(1) != null ? matcher.group(1) : matcher.group(2));
            position = matcher.end();
        }
        return words;
    }

    private void arguments(List<String> words, int min, int max) {
        if (words.size() < min || words.size() > max) {
            throw new IllegalArgumentException("Проверьте число аргументов команды в help.");
        }
    }

    private BigDecimal amount(String value) {
        if (!value.matches("[0-9]+([.,][0-9]{1,2})?")) {
            throw new IllegalArgumentException("Укажите неотрицательную сумму, например 300 или 12,50.");
        }
        return new BigDecimal(value.replace(',', '.'));
    }

    private LocalDate operationDate(List<String> words, int index) {
        return words.size() > index ? date(words.get(index)) : LocalDate.now(clock);
    }

    private LocalDate date(String value) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("Укажите дату в формате ГГГГ-ММ-ДД.");
        }
    }

    private Path path(String value) {
        if (value.isBlank()) {
            throw new IllegalArgumentException("Укажите путь к файлу.");
        }
        return Path.of(value);
    }

    private void help() {
        output.println("""
                register <логин>                    Создать пользователя
                login <логин>                       Войти и загрузить кошелёк
                logout                              Сохранить кошельки и завершить сеанс
                category add <название>             Добавить категорию
                category rename <старое> <новое>    Переименовать категорию
                category delete <название>          Удалить категорию без операций
                budget <категория> <сумма|remove>    Установить или снять бюджет
                income <категория> <сумма> [дата]    Добавить доход
                expense <категория> <сумма> [дата]   Добавить расход
                transfer <логин> <сумма> [дата]      Перевести деньги
                report [--category имя] [--from дата] [--to дата] [--file путь]
                export <путь.json>                  Сохранить снимок кошелька
                import <путь.json>                  Восстановить текущий кошелёк
                help                                Показать справку
                exit                                Сохранить данные и выйти

                Пароль вводится отдельно. Даты указываются в формате ГГГГ-ММ-ДД.
                Категории и пути с пробелами пишите в кавычках.
                Пример расхода
                expense "Коммунальные услуги" 3000 2026-11-01
                """);
    }
}
