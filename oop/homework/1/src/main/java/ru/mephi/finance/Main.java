package ru.mephi.finance;

import ru.mephi.finance.cli.FinanceConsole;
import ru.mephi.finance.core.FinanceService;
import ru.mephi.finance.infra.JsonStore;
import ru.mephi.finance.infra.PasswordHasher;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;

public final class Main {
    private Main() {
    }

    public static void main(String[] args) {
        try {
            if (args.length > 1) {
                throw new IllegalArgumentException("Передайте только путь к файлу кошельков.");
            }
            Path dataFile = Path.of(args.length == 0 ? ".finance/accounts.json" : args[0]);
            try (var store = new JsonStore(dataFile)) {
                var terminal = System.console();
                var input = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
                var output = terminal == null ? new PrintWriter(System.out, true, StandardCharsets.UTF_8)
                        : terminal.writer();
                var service = new FinanceService(store, new PasswordHasher());
                new FinanceConsole(service, input, output, Clock.systemDefaultZone(), terminal).run();
            }
        } catch (IOException | IllegalArgumentException | IllegalStateException exception) {
            System.err.println("Ошибка. " + exception.getMessage());
            System.exit(1);
        }
    }
}
