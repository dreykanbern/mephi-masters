package ru.mephi.jarcheck;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;

public final class Main {
    private Main() {
    }

    public static void main(String[] args) {
        int status = run(args, System.out, System.err, ConsoleArt.useColor());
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
            out.print(checkJar(Path.of(args[0]), useColor));
            return 0;
        } catch (IOException | IllegalArgumentException exception) {
            printError(err, "Ошибка проверки JAR. " + exception.getMessage(), useColor);
            return 1;
        }
    }

    private static void printError(PrintStream err, String message, boolean useColor) {
        err.println(message);
        String snowman = ConsoleArt.snowman(useColor);
        if (!snowman.isEmpty()) {
            err.println();
            err.print(snowman);
        }
    }

    static String checkJar(Path path, boolean useColor) throws IOException {
        String mainClass = JarInspector.readMainClass(path);
        return """
                Main-Class: %s

                           Всё прошло успешно!

                         Пусть в новом году будет
                  побольше ёлочек и поменьше снеговиков!
                        С наступающим Новым годом!

                """.formatted(mainClass) + ConsoleArt.tree(useColor);
    }
}
