package com.senne.betterui;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class UpdateInstallerTest {
    private static final String RUNNING = "betterui-neoforge-1.21.1-3.3.0.jar";
    private static final String NEW = "betterui-neoforge-1.21.1-3.3.1.jar";
    private static final String METADATA = "META-INF/neoforge.mods.toml";
    private static final ModVersion VERSION = new ModVersion(3, 3, 0);
    private static final Map<String, String> GAME = Map.of("neoforge", "21.1.268", "minecraft", "1.21.1");

    @TempDir
    Path mods;
    private Path running;

    @BeforeEach
    void installTheRunningJar() throws Exception {
        running = Files.write(mods.resolve(RUNNING), jar("betterui", "3.3.0"));
    }

    @Test
    void putsACheckedJarNextToTheRunningOne() throws Exception {
        byte[] jar = jar("betterui", "3.3.1");
        installer().install(release("3.3.1", jar), jar);
        assertEquals(Set.of(RUNNING, NEW), files());
        assertArrayEquals(jar, Files.readAllBytes(mods.resolve(NEW)));
    }

    @Test
    void installsTheSameVersionAgain() throws Exception {
        byte[] jar = jar("betterui", "3.3.1");
        installer().install(release("3.3.1", jar), jar);
        installer().install(release("3.3.1", jar), jar);
        assertEquals(Set.of(RUNNING, NEW), files());
    }

    @Test
    void twoGamesThatUpdateAtOnceNeverLeaveHalfAJar() throws Exception {
        byte[] jar = largeJar("betterui", "3.3.1");
        Release release = release("3.3.1", jar);
        Callable<byte[]> game = () -> {
            installer().install(release, jar);
            return Files.readAllBytes(mods.resolve(NEW));
        };
        try (ExecutorService games = Executors.newFixedThreadPool(2)) {
            for (int round = 0; round < 20; round++) {
                for (Future<byte[]> installed : games.invokeAll(List.of(game, game))) {
                    assertArrayEquals(jar, installed.get());
                }
                assertEquals(Set.of(RUNNING, NEW), files());
                Files.delete(mods.resolve(NEW));
            }
        }
    }

    @Test
    void deletesOnlyDownloadsThatWereAbandoned() throws Exception {
        String busy = "betterui-update-6f9619ff-8b86-4d01-b42d-00cf4fc964ff.part";
        String abandoned = "betterui-update-0b0c0d0e-8b86-4d01-b42d-00cf4fc964ff.part";
        String other = "betterui-update-notes.part";
        Files.writeString(mods.resolve(busy), "other game");
        for (String old : List.of(abandoned, other)) {
            Files.writeString(mods.resolve(old), "half a file");
            Files.setLastModifiedTime(mods.resolve(old), FileTime.from(Instant.now().minus(Duration.ofHours(25))));
        }
        installer().deleteOlder();
        assertEquals(Set.of(RUNNING, busy, other), files());
    }

    @Test
    void refusesAWrongChecksum() throws Exception {
        assertRefused(release("3.3.1", jar("betterui", "3.3.1")), jar("betterui", "3.3.1", "# changed"));
    }

    @ParameterizedTest
    @CsvSource({"othermod, 3.3.1, 3.3.1", "betterui, 3.3.2, 3.3.1", "betterui, 3.3.0, 3.3.0", "betterui, 3.2.9, 3.2.9",
            "betterui, '', 3.3.1"})
    void refusesAnotherModOrVersion(String id, String version, String announced) throws Exception {
        byte[] jar = jar(id, version);
        assertRefused(release(announced, jar), jar);
    }

    @Test
    void refusesAFileThatIsNotAMod() throws Exception {
        byte[] text = "not a jar".getBytes();
        assertRefused(release("3.3.1", text), text);
        byte[] invalid = zip(METADATA, "[[mods]\n???");
        assertRefused(release("3.3.1", invalid), invalid);
        byte[] empty = zip("readme.txt", "hello");
        assertRefused(release("3.3.1", empty), empty);
        byte[] two = jar("betterui", "3.3.1", "[[mods]]\nmodId = \"second\"");
        assertRefused(release("3.3.1", two), two);
    }

    @Test
    void refusesAJarThatWouldStopTheGameFromStarting() throws Exception {
        String needs = "[[dependencies.betterui]]\nmodId = \"%s\"\ntype = \"%s\"\nversionRange = \"%s\"";
        byte[] newer = jar("betterui", "3.3.1", needs.formatted("neoforge", "required", "[21.1.300,21.2)"));
        assertThrows(UpdateInstaller.UnsupportedGameException.class, () -> installer().install(release("3.3.1", newer), newer));
        byte[] missing = jar("betterui", "3.3.1", needs.formatted("library", "required", ""));
        assertThrows(UpdateInstaller.UnsupportedGameException.class, () -> installer().install(release("3.3.1", missing), missing));
        assertEquals(Set.of(RUNNING), files());

        byte[] fine = jar("betterui", "3.3.1", needs.formatted("library", "optional", "[1,)") + "\n"
                + needs.formatted("neoforge", "required", "[21.1.268,21.2)"));
        installer().install(release("3.3.1", fine), fine);
        assertEquals(Set.of(RUNNING, NEW), files());
    }

    @Test
    void neverReplacesTheRunningJar() throws Exception {
        Path renamed = Files.move(running, mods.resolve(NEW));
        byte[] before = Files.readAllBytes(renamed);
        byte[] jar = jar("betterui", "3.3.1");
        UpdateInstaller installer = UpdateInstaller.of(mods, renamed, VERSION, UpdateInstallerTest::installed);
        assertThrows(IOException.class, () -> installer.install(release("3.3.1", jar), jar));
        assertArrayEquals(before, Files.readAllBytes(renamed));
        assertEquals(Set.of(NEW), files());
    }

    @Test
    void worksOnlyForAJarInTheModsFolder(@TempDir Path elsewhere) throws Exception {
        assertNotNull(installer());
        assertNull(of(Files.createDirectory(mods.resolve("classes"))));
        assertNull(of(Files.copy(running, elsewhere.resolve(RUNNING))));
        assertNull(of(Files.copy(running, Files.createDirectory(mods.resolve("nested")).resolve(RUNNING))));
        assertNull(of(mods.resolve("gone.jar")));
        try (var inside = java.nio.file.FileSystems.newFileSystem(running)) {
            assertNull(of(inside.getPath("/META-INF/neoforge.mods.toml")));
        }
        if (mods.toFile().setWritable(false)) {
            try {
                assertNull(installer());
            } finally {
                mods.toFile().setWritable(true);
            }
        }
    }

    @Test
    void deletesOnlyOlderJarsOfThisMod() throws Exception {
        Files.write(mods.resolve("betterui-neoforge-1.21.1-3.2.2.jar"), jar("betterui", "3.2.2"));
        String name = "betterui-neoforge-1.21.1-%s";
        String renamed = "Better-UI backup 3.2.0.jar";
        String addon = name.formatted("1.0.0.jar");
        String pack = name.formatted("3.1.1.jar");
        String same = name.formatted("3.3.jar");
        String broken = name.formatted("3.1.2.jar");
        String odd = name.formatted("3.1.3.jar");
        String disabled = name.formatted("3.1.0.jar.disabled");
        String directory = name.formatted("3.0.0.jar");
        Set<String> kept = Set.of(RUNNING, NEW, renamed, addon, pack, same, broken, odd, disabled, directory, "economy-1.0.0.jar");
        Files.write(mods.resolve(renamed), jar("betterui", "3.2.0"));
        Files.write(mods.resolve(NEW), jar("betterui", "3.3.1"));
        Files.write(mods.resolve(addon), jar("betteruiaddon", "1.0.0"));
        Files.write(mods.resolve(pack), jar("betterui", "3.1.0", "[[mods]]\nmodId = \"second\""));
        Files.write(mods.resolve(same), jar("betterui", "3.3.0"));
        Files.writeString(mods.resolve(broken), "broken");
        Files.write(mods.resolve(odd), jar("betterui", "3.1.0-beta"));
        Files.write(mods.resolve(disabled), jar("betterui", "3.1.0"));
        Files.createDirectory(mods.resolve(directory));
        Files.write(mods.resolve("economy-1.0.0.jar"), jar("betterui", "3.1.0"));

        installer().deleteOlder();

        assertEquals(kept, files());
    }

    private UpdateInstaller installer() {
        return of(running);
    }

    private UpdateInstaller of(Path jar) {
        return UpdateInstaller.of(mods, jar, VERSION, UpdateInstallerTest::installed);
    }

    private static DefaultArtifactVersion installed(String id) {
        return GAME.containsKey(id) ? new DefaultArtifactVersion(GAME.get(id)) : null;
    }

    private void assertRefused(Release release, byte[] file) throws IOException {
        assertThrows(IOException.class, () -> installer().install(release, file));
        assertEquals(Set.of(RUNNING), files());
    }

    private Set<String> files() throws IOException {
        try (Stream<Path> files = Files.list(mods)) {
            return files.map(file -> file.getFileName().toString()).filter(name -> !name.equals(UpdateTrial.FOLDER)).collect(Collectors.toSet());
        }
    }

    private static Release release(String version, byte[] file) throws Exception {
        String sha256 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(file));
        return new Release(ModVersion.parse(version), file.length, sha256);
    }

    private static byte[] jar(String id, String version, String... more) throws IOException {
        return zip(Map.of(METADATA, metadata(id, version, more)));
    }

    private static byte[] metadata(String id, String version, String... more) {
        return ("modLoader = \"javafml\"\n[[mods]]\nmodId = \"" + id + "\"\nversion = \"" + version + "\"\n"
                + String.join("\n", more)).getBytes();
    }

    private static byte[] largeJar(String id, String version) throws IOException {
        byte[] noise = new byte[4 << 20];
        new Random(1).nextBytes(noise);
        return zip(Map.of(METADATA, metadata(id, version), "noise", noise));
    }

    private static byte[] zip(String name, String text) throws IOException {
        return zip(Map.of(name, text.getBytes()));
    }

    private static byte[] zip(Map<String, byte[]> files) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (Map.Entry<String, byte[]> file : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(file.getKey()));
                zip.write(file.getValue());
            }
        }
        return bytes.toByteArray();
    }
}
