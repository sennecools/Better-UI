package com.senne.betterui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;

class UpdateHelperTest {
    @TempDir
    Path mods;

    @Test
    void addsRenewsAndRemovesTheUpdater() throws IOException {
        UpdateHelper.write(mods, new byte[] {1});
        assertEquals(List.of(UpdateHelper.FILE), jars());
        UpdateHelper.write(mods, new byte[] {2, 3});
        assertEquals(List.of(UpdateHelper.FILE), jars());
        assertEquals(2, Files.size(mods.resolve(UpdateHelper.FILE)));

        UpdateHelper.set(mods, false);
        assertEquals(List.of(), jars());
        UpdateHelper.set(mods, false);
        assertEquals(List.of(), jars());
    }

    @Test
    void anUpdaterThatIsUpToDateIsNotWrittenAgain() throws IOException {
        UpdateHelper.write(mods, new byte[] {1});
        Object key = Files.readAttributes(mods.resolve(UpdateHelper.FILE), "*").get("fileKey");
        UpdateHelper.write(mods, new byte[] {1});
        assertEquals(key, Files.readAttributes(mods.resolve(UpdateHelper.FILE), "*").get("fileKey"));
    }

    private List<String> jars() throws IOException {
        try (Stream<Path> files = Files.list(mods)) {
            return files.filter(Files::isRegularFile).map(file -> file.getFileName().toString()).toList();
        }
    }
}
