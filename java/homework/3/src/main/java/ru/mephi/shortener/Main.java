package ru.mephi.shortener;

import ru.mephi.shortener.cli.Console;
import ru.mephi.shortener.core.LinkService;
import ru.mephi.shortener.infra.AppConfig;
import ru.mephi.shortener.infra.DesktopBrowser;
import ru.mephi.shortener.infra.FileLinkStore;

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
                throw new IllegalArgumentException("Передайте только путь к файлу настроек.");
            }
            Path configFile = Path.of(args.length == 0 ? "shortener.properties" : args[0]);
            AppConfig config = AppConfig.load(configFile);
            try (var store = new FileLinkStore(config.dataFile())) {
                var service = new LinkService(store, Clock.systemUTC(), config.ttl(),
                        config.defaultLimit(), config.maxLimit(), DesktopBrowser::open);
                var input = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
                var output = new PrintWriter(System.out, true, StandardCharsets.UTF_8);
                new Console(service, input, output, config.baseUrl(), config.cleanupMillis()).run();
            }
        } catch (IOException | IllegalArgumentException exception) {
            System.err.println("Ошибка запуска. " + exception.getMessage());
            System.exit(1);
        }
    }
}
