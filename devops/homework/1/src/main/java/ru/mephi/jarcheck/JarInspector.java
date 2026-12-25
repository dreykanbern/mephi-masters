package ru.mephi.jarcheck;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.jar.Manifest;

final class JarInspector {
    private static final int MAX_MANIFEST = 64 * 1024;

    private JarInspector() {
    }

    static String readMainClass(Path path) throws IOException {
        try (var jar = new JarFile(path.toFile())) {
            var manifest = readManifest(jar);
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

    private static Manifest readManifest(JarFile jar) throws IOException {
        var entry = jar.getJarEntry(JarFile.MANIFEST_NAME);
        if (entry == null) {
            throw new IOException("В архиве нет манифеста.");
        }
        try (var input = jar.getInputStream(entry)) {
            byte[] data = input.readNBytes(MAX_MANIFEST + 1);
            if (data.length > MAX_MANIFEST) {
                throw new IOException("Размер манифеста превышает 64 КиБ.");
            }
            return new Manifest(new ByteArrayInputStream(data));
        }
    }
}
