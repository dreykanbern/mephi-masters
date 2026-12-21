package ru.mephi.jarcheck;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.function.IntUnaryOperator;

final class ConsoleArt {
    private ConsoleArt() {
    }

    // При ошибке Maven workflow запускает этот файл напрямую, без собранного JAR.
    public static void main(String[] args) {
        System.err.print(snowman(useColor()));
    }

    static boolean useColor() {
        return useColor(System.console() != null, System.getenv());
    }

    static boolean useColor(boolean terminal, Map<String, String> env) {
        boolean actions = Boolean.parseBoolean(env.get("GITHUB_ACTIONS"));
        boolean interactive = terminal && !"dumb".equals(env.get("TERM"));
        return !env.containsKey("NO_COLOR") && (actions || interactive);
    }

    static String tree(boolean useColor) {
        String tree = readDrawing("/tree.txt");
        return useColor ? colorize(tree, ConsoleArt::treeColor) : tree;
    }

    static String snowman(boolean useColor) {
        String snowman = readDrawing("/snowman.txt");
        return useColor ? colorize(snowman, ConsoleArt::snowmanColor) : snowman;
    }

    private static String readDrawing(String resource) {
        try (var input = ConsoleArt.class.getResourceAsStream(resource)) {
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
}
