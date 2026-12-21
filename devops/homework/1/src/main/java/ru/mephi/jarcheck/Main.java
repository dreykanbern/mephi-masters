package ru.mephi.jarcheck;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.jar.Attributes;
import java.util.jar.JarFile;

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
        String mainClass = readMainClass(path);
        return """
                Main-Class: %s

                           Всё прошло успешно!

                         Пусть в новом году будет
                  побольше ёлочек и поменьше снеговиков!
                        С наступающим Новым годом!

                """.formatted(mainClass) + ConsoleArt.tree(useColor);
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
