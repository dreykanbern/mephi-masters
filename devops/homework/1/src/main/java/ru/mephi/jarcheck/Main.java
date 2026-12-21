package ru.mephi.jarcheck;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.function.IntUnaryOperator;
import java.util.jar.Attributes;
import java.util.jar.JarFile;

public final class Main {
    private Main() {
    }

    public static void main(String[] args) {
        boolean useColor = System.console() != null && System.getenv("NO_COLOR") == null
                && !"dumb".equals(System.getenv("TERM"));
        int status = run(args, System.out, System.err, useColor);
        if (status != 0) {
            System.exit(status);
        }
    }

    static int run(String[] args, PrintStream out, PrintStream err, boolean useColor) {
        if (args.length != 1) {
            printError(err, "Укажите путь к JAR-файлу.", useColor);
            return 2;
        }

        try {
            String result = checkJar(Path.of(args[0]));
            out.print(useColor ? colorize(result, Main::treeColor) : result);
            return 0;
        } catch (IOException | IllegalArgumentException exception) {
            printError(err, "Ошибка проверки JAR. " + exception.getMessage(), useColor);
            return 1;
        }
    }

    private static void printError(PrintStream err, String message, boolean useColor) {
        err.println(message);
        String snowman = readDrawing("/snowman.txt");
        if (!snowman.isEmpty()) {
            err.println();
            err.print(useColor ? colorize(snowman, Main::snowmanColor) : snowman);
        }
    }

    static String checkJar(Path path) throws IOException {
        String mainClass = readMainClass(path);
        return """
                Main-Class: %s

                        С наступающим Новым годом!

                """.formatted(mainClass) + readDrawing("/tree.txt");
    }

    private static String readDrawing(String resource) {
        try (var input = Main.class.getResourceAsStream(resource)) {
            if (input != null) {
                return new String(input.readAllBytes(), StandardCharsets.UTF_8);
            }
        } catch (IOException ignored) {
            // Отсутствие рисунка не должно менять результат проверки JAR.
        }
        return "";
    }

    private static int treeColor(int symbol) {
        return switch (symbol) {
            case '▲', '◢', '◣', '▟', '▙', '▓' -> 92;
            case '★', '◆', '•', '✦', '╥', '║', '╨' -> 93;
            case '●', '╲', '╱', '┌', '─', '┐', '│', '└', '┘' -> 91;
            case '❄', '·' -> 96;
            case '█' -> 33;
            default -> 0;
        };
    }

    private static int snowmanColor(int symbol) {
        return switch (symbol) {
            case '▓', '▃', '▇' -> 94;
            case '▒', '╹', '╭', '─', '╮' -> 91;
            case '◆', '✦' -> 93;
            case '❄', '·', '♦' -> 96;
            case '╲', '╱', '│', '━', '▰', '▶' -> 33;
            case ' ', '\n', '\r' -> 0;
            default -> 97;
        };
    }

    private static String colorize(String text, IntUnaryOperator palette) {
        var result = new StringBuilder();
        int previous = 0;
        for (char symbol : text.toCharArray()) {
            int color = palette.applyAsInt(symbol);
            if (color != previous) {
                result.append("\033[").append(color).append('m');
                previous = color;
            }
            result.append(symbol);
        }
        return result.toString();
    }

    private static String readMainClass(Path path) throws IOException {
        try (var jar = new JarFile(path.toFile())) {
            var manifest = jar.getManifest();
            if (manifest == null) {
                throw new IOException("В архиве нет манифеста.");
            }
            String name = manifest.getMainAttributes().getValue(Attributes.Name.MAIN_CLASS);
            if (name == null || name.isBlank()) {
                throw new IOException("В манифесте не указан Main-Class.");
            }

            name = name.trim();
            String classFile = name.replace('.', '/') + ".class";
            var entry = jar.getJarEntry(classFile);
            if (entry == null || entry.isDirectory()) {
                throw new IOException("В архиве нет файла " + classFile + ".");
            }
            return name;
        }
    }
}
