package ru.mephi.shortener.infra;

import java.awt.Desktop;
import java.io.IOException;
import java.net.URI;

public final class DesktopBrowser {
    private DesktopBrowser() {
    }

    public static void open(URI target) throws IOException {
        String message = "Не удалось открыть браузер. Проверьте графический сеанс и браузер по умолчанию.";
        try {
            if (Desktop.isDesktopSupported()) {
                Desktop desktop = Desktop.getDesktop();
                if (desktop.isSupported(Desktop.Action.BROWSE)) {
                    desktop.browse(target);
                    return;
                }
            }
        } catch (IOException | UnsupportedOperationException | SecurityException exception) {
            throw new IOException(message, exception);
        }
        throw new IOException(message);
    }
}
