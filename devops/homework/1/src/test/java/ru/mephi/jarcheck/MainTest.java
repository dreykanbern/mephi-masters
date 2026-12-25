package ru.mephi.jarcheck;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.zip.ZipException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MainTest {
    @TempDir
    Path directory;

    @Test
    void enablesColorInActionsWithoutATerminalAndRespectsNoColor() {
        assertTrue(ConsoleArt.useColor(false, Map.of("GITHUB_ACTIONS", "true")));
        assertFalse(ConsoleArt.useColor(false, Map.of("GITHUB_ACTIONS", "true", "NO_COLOR", "1")));
        assertFalse(ConsoleArt.useColor(false, Map.of()));
        assertTrue(ConsoleArt.useColor(true, Map.of("TERM", "xterm")));
        assertFalse(ConsoleArt.useColor(true, Map.of("TERM", "dumb")));
        assertFalse(ConsoleArt.useColor(true, Map.of("NO_COLOR", "1")));
    }

    @Test
    void showsMainClassAndNewYearGreetingOnSuccess() throws IOException {
        Path jar = createJar(manifest("ru.mephi.jarcheck.Main"));
        String result = run(0, false, jar.toString());
        var lines = result.lines().toList();
        assertEquals("Main-Class: ru.mephi.jarcheck.Main", lines.get(0));
        assertTrue(result.replaceAll("\\s+", " ").contains("Всё прошло успешно! "
                + "Пусть в новом году будет побольше ёлочек и поменьше снеговиков! "
                + "С наступающим Новым годом!"));
        String top = lines.stream().filter(line -> line.contains("★")).findFirst().orElseThrow();
        int star = top.indexOf('★');
        assertTrue(star > 0);
        assertEquals(star, lines.get(lines.size() - 1).indexOf("███") + 1);
        for (String line : lines) {
            if (line.contains("◢")) {
                assertEquals(star * 2, line.indexOf('◢') + line.indexOf('◣'));
            }
        }
        String colored = run(0, true, jar.toString());
        assertTrue(colored.contains("\033[93m★"));
        assertEquals(result, colored.replaceAll("\033\\[[0-9]+m", ""));
    }

    @Test
    void showsSadSnowmanOnlyOnStderrWhenCheckFails() throws IOException {
        Path jar = createJar(manifest("other.Main"));
        String plain = run(1, false, jar.toString());
        assertTrue(plain.startsWith("Ошибка проверки JAR. В архиве нет файла other/Main.class."));
        assertTrue(plain.contains("╭───╮"));
        assertFalse(plain.contains("Всё прошло успешно!"));
        assertFalse(plain.contains("С наступающим"));
        String colored = run(1, true, jar.toString());
        assertTrue(colored.contains("\033[96m♦"));
        assertEquals(plain, colored.replaceAll("\033\\[[0-9]+m", ""));
    }

    @Test
    void showsSadSnowmanWithUsageError() {
        String error = run(2, false);
        assertTrue(error.startsWith("Укажите путь к JAR-файлу."));
        assertTrue(error.contains("╭───╮"));
        assertFalse(error.contains("Всё прошло успешно!"));
        assertEquals(error, run(2, false, "one.jar", "two.jar"));
    }

    private String run(int expectedStatus, boolean useColor, String... args) {
        var stdout = new ByteArrayOutputStream();
        var stderr = new ByteArrayOutputStream();
        try (var out = new PrintStream(stdout, true, StandardCharsets.UTF_8);
             var err = new PrintStream(stderr, true, StandardCharsets.UTF_8)) {
            assertEquals(expectedStatus, Main.run(args, out, err, useColor));
        }
        assertEquals(0, (expectedStatus == 0 ? stderr : stdout).size());
        return (expectedStatus == 0 ? stdout : stderr).toString(StandardCharsets.UTF_8);
    }

    @Test
    void rejectsArchiveWithoutManifest() throws IOException {
        Path jar = createJar(null);
        var error = assertThrows(IOException.class, () -> Main.checkJar(jar, false));
        assertEquals("В архиве нет манифеста.", error.getMessage());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void rejectsMissingOrBlankMainClass(String name) throws IOException {
        Path jar = createJar(manifest(name));
        var error = assertThrows(IOException.class, () -> Main.checkJar(jar, false));
        assertEquals("В манифесте не указан Main-Class.", error.getMessage());
    }

    @Test
    void rejectsClassFromAnotherPackage() throws IOException {
        Path jar = createJar(manifest("other.Main"));
        var error = assertThrows(IOException.class, () -> Main.checkJar(jar, false));
        assertEquals("В архиве нет файла other/Main.class.", error.getMessage());
    }

    @Test
    void rejectsDamagedArchive() throws IOException {
        Path file = Files.writeString(directory.resolve("broken.jar"), "broken");
        assertThrows(ZipException.class, () -> Main.checkJar(file, false));
    }

    @Test
    void limitsUncompressedManifestSize() throws IOException {
        var manifest = manifest("ru.mephi.jarcheck.Main");
        manifest.getMainAttributes().putValue("Description", "a".repeat(65536));
        Path jar = createJar(manifest);
        var error = assertThrows(IOException.class, () -> JarInspector.readMainClass(jar));
        assertEquals("Размер манифеста превышает 64 КиБ.", error.getMessage());
    }

    private Manifest manifest(String mainClass) {
        var manifest = new Manifest();
        var attributes = manifest.getMainAttributes();
        attributes.put(Attributes.Name.MANIFEST_VERSION, "1.0");
        if (mainClass != null) {
            attributes.put(Attributes.Name.MAIN_CLASS, mainClass);
        }
        return manifest;
    }

    private Path createJar(Manifest manifest) throws IOException {
        Path file = directory.resolve("test archive.jar");
        try (var output = Files.newOutputStream(file);
             var jar = manifest == null ? new JarOutputStream(output) : new JarOutputStream(output, manifest);
             var bytecode = Main.class.getResourceAsStream("Main.class")) {
            jar.putNextEntry(new JarEntry("ru/mephi/jarcheck/Main.class"));
            bytecode.transferTo(jar);
        }
        return file;
    }
}
