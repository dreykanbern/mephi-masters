package ru.mephi.finance.cli;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.mephi.finance.core.FinanceService;
import ru.mephi.finance.infra.JsonStore;
import ru.mephi.finance.infra.PasswordHasher;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FinanceConsoleTest {
    @TempDir
    Path directory;

    @Test
    void supportsQuotedNamesAndPathsExportsImportsAndSavesOnExit() throws IOException {
        Path report = directory.resolve("отчёт ноябрь.txt");
        Path snapshot = directory.resolve("снимок ноября.json");
        String output = run("""
                register anna
                test-password
                login anna
                test-password
                category add "Коммунальные услуги"
                budget "Коммунальные услуги" 2500
                expense "Коммунальные услуги" 3000,50
                report --file "%s"
                export "%s"
                category rename "Коммунальные услуги" "Новые расходы"
                import "%s"
                exit
                """.formatted(report, snapshot, snapshot));
        assertFalse(output.contains("Ошибка."));
        assertTrue(output.contains("превышен на 500.50"));
        assertTrue(output.contains("Расходы превысили доходы"));
        assertTrue(output.contains("Кошелёк восстановлен из снимка"));
        String savedReport = Files.readString(report);
        assertTrue(savedReport.contains("Общие расходы 3,000.50"));
        assertTrue(savedReport.contains("Коммунальные услуги"));
        assertTrue(savedReport.contains("-500.50"));

        String restored = run("""
                login anna
                test-password
                report --category "Коммунальные услуги" --from 2026-11-01 --to 2026-11-01
                """);
        assertTrue(restored.contains("Общие расходы 3,000.50"));
        assertFalse(restored.contains("Новые расходы"));
    }

    @Test
    void reportsInvalidInputAndContinuesReadingCommands() throws IOException {
        String output = run("""
                help
                report
                register anna
                test-password
                login anna
                wrong-password
                login anna
                test-password
                category add "Еда
                category add "Еда"
                expense Еда 1.012
                expense Еда 10 2026-11-31
                report --category "Такси"
                report --from 2026-11-03 --to 2026-11-01
                report --from
                report --from 2026-11-02
                """);
        assertTrue(output.contains("Пример расхода"));
        assertTrue(output.contains("Сначала войдите через login"));
        assertTrue(output.contains("Неверный логин или пароль"));
        assertTrue(output.contains("Проверьте кавычки"));
        assertTrue(output.contains("Укажите неотрицательную сумму"));
        assertTrue(output.contains("Укажите дату"));
        assertTrue(output.contains("Категория «Такси» не найдена"));
        assertTrue(output.contains("Начало периода"));
        assertTrue(output.contains("Для каждого параметра"));
        assertTrue(output.contains("В выборке нет операций"));
    }

    @Test
    void savesOnEndOfInputAndPrintsCombinedCategoryReport() throws IOException {
        run("""
                register anna
                test-password
                login anna
                test-password
                category add "Еда"
                category add "Зарплата"
                category add "Такси"
                income "Зарплата" 40
                expense "Еда" 12
                expense "Такси" 15
                """);
        String report = run("""
                login anna
                test-password
                report --category "Еда" --category "Зарплата"
                """);
        assertTrue(report.contains("Общий доход 40.00"));
        assertTrue(report.contains("Общие расходы 12.00"));
        assertTrue(report.contains("Баланс в выборке 28.00"));
        assertFalse(report.contains("Такси"));
    }

    private String run(String commands) throws IOException {
        var result = new StringWriter();
        try (var store = new JsonStore(directory.resolve("accounts.json"))) {
            var service = new FinanceService(store, new PasswordHasher());
            var input = new BufferedReader(new StringReader(commands));
            var output = new PrintWriter(result, true);
            var clock = Clock.fixed(Instant.parse("2026-11-01T00:00:00Z"), ZoneOffset.UTC);
            new FinanceConsole(service, input, output, clock, null).run();
        }
        return result.toString();
    }
}
