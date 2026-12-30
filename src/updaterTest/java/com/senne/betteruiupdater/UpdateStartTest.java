package com.senne.betteruiupdater;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Enumeration;
import java.util.HexFormat;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarFile;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UpdateStartTest {
    private static final String OLD = "betterui-neoforge-1.21.1-4.2.0.jar";
    private static final String NEW = "betterui-neoforge-1.21.1-4.3.0.jar";
    private static final String FIXED = "betterui-neoforge-1.21.1-4.3.1.jar";
    private static final long DAY = Duration.ofDays(1).toMillis();

    @TempDir
    Path game;
    private final FakeGitHub web = new FakeGitHub();
    private Path mods;
    private Path config;
    private String neoForge = "21.1.268";
    private long now = 1_800_000_000_000L;

    @BeforeEach
    void installTheOldVersion() throws Exception {
        mods = Files.createDirectory(game.resolve("mods"));
        config = game.resolve("betterui-client.json");
        Files.write(mods.resolve(OLD), jar("4.2.0"));
        Files.write(mods.resolve("othermod.jar"), new byte[] {1, 2, 3});
        release("4.3.0");
    }

    @Test
    void thisStartAlreadyUsesTheNewVersion() throws Exception {
        start();
        assertJars(NEW);
        assertEquals(UpdateTrial.NONE.installed(new ModVersion(4, 3, 0), OLD).start(), UpdateTrial.load(mods));
    }

    @Test
    void aVersionThatReachedTheTitleScreenStays() throws Exception {
        start();
        titleScreen("4.3.0", NEW);
        start();
        assertJars(NEW);
        assertEquals(UpdateTrial.NONE, UpdateTrial.load(mods));
        assertFalse(Files.exists(mods.resolve(UpdateTrial.FOLDER).resolve(OLD + ".previous")));
    }

    @Test
    void aVersionThatNeverStartsGoesBackAndIsTriedOnceMoreAfterADay() throws Exception {
        start();
        web.requests.clear();
        start();
        assertJars(OLD);
        assertEquals(Set.of(), Set.copyOf(web.requests), "the way back needs no connection");
        titleScreen("4.2.0", OLD);

        now += DAY - 1;
        start();
        assertJars(OLD);
        now += 1;
        start();
        assertJars(NEW);
        start();
        assertJars(OLD);
        titleScreen("4.2.0", OLD);

        now += 100 * DAY;
        start();
        assertJars(OLD);
        release("4.3.1");
        start();
        assertJars(FIXED);
    }

    @Test
    void aVersionInstalledInTheGameIsOnTrialToo() throws Exception {
        byte[] file = jar("4.3.0");
        UpdateInstaller.of(mods, mods.resolve(OLD), new ModVersion(4, 2, 0), this::installed)
                .install(new Release(new ModVersion(4, 3, 0), file.length, sha256(file)), file);
        assertJars(OLD, NEW);
        web.requests.clear();
        start();
        assertJars(NEW);
        assertTrue(web.requests.isEmpty());
        start();
        assertJars(OLD);
    }

    @Test
    void aJarThatThePlayerRenamedComesBackUnderItsOwnName() throws Exception {
        Files.move(mods.resolve(OLD), mods.resolve("My UI.jar"));
        start();
        assertJars(NEW);
        start();
        assertJars("My UI.jar");
    }

    @Test
    void aPlayerWhoPutsTheOldVersionBackDoesNotGetTheBrokenOneAgain() throws Exception {
        start();
        Files.delete(mods.resolve(NEW));
        Files.write(mods.resolve(OLD), jar("4.2.0"));
        start();
        assertJars(OLD);
        titleScreen("4.2.0", OLD);
        start();
        assertJars(OLD);
        assertEquals(new ModVersion(4, 3, 0), UpdateTrial.load(mods).failed());
        release("4.3.1");
        start();
        assertJars(FIXED);
    }

    @Test
    void aPlayerWhoPutsAnEvenNewerVersionInGivesNoVerdict() throws Exception {
        start();
        Files.delete(mods.resolve(NEW));
        Files.write(mods.resolve(FIXED), jar("4.3.1"));
        start();
        assertJars(FIXED);
        assertEquals(UpdateTrial.NONE, UpdateTrial.load(mods));
    }

    @Test
    void anOldJarThatCannotBeDeletedDoesNotUndoTheVerdict() throws Exception {
        start();
        Path kept = mods.resolve(UpdateTrial.FOLDER).resolve(OLD + ".previous");
        Files.delete(kept);
        Path blocker = Files.createDirectories(kept).resolve("in use");
        Files.createFile(blocker);
        titleScreen("4.3.0", NEW);
        start();
        assertJars(NEW);
        assertEquals(UpdateTrial.NONE, UpdateTrial.load(mods));

        Files.delete(blocker);
        titleScreen("4.3.0", NEW);
        assertFalse(Files.exists(kept), "a later start cleans up");
    }

    @ParameterizedTest
    @ValueSource(strings = {"4.2.0", "4.1.9"})
    void anEqualOrOlderReleaseChangesNothing(String version) throws Exception {
        release(version);
        start();
        assertUntouched();
    }

    @Test
    void aWrongChecksumChangesNothing() throws Exception {
        web.serve("/files/v4.3.0/" + NEW, jar("4.3.0", "changed"));
        start();
        assertUntouched();
    }

    @Test
    void aVersionForAnotherNeoForgeIsDownloadedOnceUntilOneOfThemChanges() throws Exception {
        String needs = "[[dependencies.betterui]]\nmodId = \"neoforge\"\nversionRange = \"[21.1.900,)\"";
        release("4.3.0", needs);
        start();
        assertEquals(1, downloads("4.3.0"));
        titleScreen("4.2.0", OLD);
        start();
        assertJars(OLD);
        assertEquals(1, downloads("4.3.0"));
        UpdateInstaller game = UpdateInstaller.of(mods, mods.resolve(OLD), new ModVersion(4, 2, 0), this::installed);
        assertFalse(game.mayOffer(new ModVersion(4, 3, 0)));
        assertTrue(game.mayOffer(new ModVersion(4, 3, 1)));

        release("4.3.1", needs);
        start();
        assertEquals(1, downloads("4.3.1"));
        neoForge = "21.1.900";
        assertTrue(game.mayOffer(new ModVersion(4, 3, 1)));
        start();
        assertJars(FIXED);
    }

    @Test
    void aVersionThatNeedsAnotherModIsLeftToTheGame() throws Exception {
        release("4.3.0", "[[dependencies.betterui]]\nmodId = \"library\"\nversionRange = \"[1,)\"");
        start();
        start();
        assertJars(OLD);
        assertEquals(1, downloads("4.3.0"));
        assertTrue(UpdateInstaller.of(mods, mods.resolve(OLD), new ModVersion(4, 2, 0), this::installed).mayOffer(new ModVersion(4, 3, 0)));
    }

    @Test
    void noConnectionChangesNothing() throws Exception {
        web.down = true;
        start();
        assertUntouched();
    }

    @Test
    void noAnswerDelaysOneStartADayForThreeSeconds() throws Exception {
        web.silent = true;
        long before = System.nanoTime();
        start();
        assertTrue(System.nanoTime() - before < Duration.ofSeconds(5).toNanos());
        assertJars(OLD);
        web.silent = false;
        titleScreen("4.2.0", OLD);
        web.requests.clear();
        now += DAY - 1;
        start();
        assertJars(OLD);
        assertTrue(web.requests.isEmpty());
        now += 1;
        start();
        assertJars(NEW);
    }

    @Test
    void afterASlowStartThePlayerCanStillUpdateInTheGame() throws Exception {
        web.silent = true;
        start();
        web.silent = false;
        byte[] file = jar("4.3.0");
        UpdateInstaller game = UpdateInstaller.of(mods, mods.resolve(OLD), new ModVersion(4, 2, 0), this::installed);
        assertTrue(game.mayOffer(new ModVersion(4, 3, 0)));
        game.install(new Release(new ModVersion(4, 3, 0), file.length, sha256(file)), file);
        start();
        assertJars(NEW);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"updateCheck\": false}", "{\"autoUpdate\": false}", "{\"autoUpdate\": \"no\"}", "{"})
    void aSettingThatIsOffOrUnreadableAsksNothing(String settings) throws Exception {
        Files.writeString(config, settings);
        start();
        assertUntouched();
        assertTrue(web.requests.isEmpty());
    }

    @Test
    void aSecondGameOnTheSameFolderLeavesItAlone() throws Exception {
        try (FileChannel first = run()) {
            assertNotNull(first);
            release("4.3.1");
            assertNull(run());
        }
        assertJars(NEW);
    }

    @Test
    void aReadOnlyFolderOrNoJarOfOursAsksNothing() throws Exception {
        if (mods.toFile().setWritable(false)) {
            assertNull(run());
            mods.toFile().setWritable(true);
            assertFalse(Files.exists(mods.resolve(UpdateTrial.FOLDER)));
        }
        Files.delete(mods.resolve(OLD));
        start();
        assertJars();
        assertTrue(web.requests.isEmpty());
    }

    // The classes of the mod and the game do not exist yet when this jar runs.
    @Test
    void theJarNeedsNothingOfTheModOrTheGame() throws Exception {
        try (JarFile jar = new JarFile(System.getProperty("betterui.updater.jar"))) {
            assertNotNull(jar.getEntry("META-INF/services/net.neoforged.neoforgespi.locating.IModFileCandidateLocator"));
            for (Enumeration<? extends ZipEntry> entries = jar.entries(); entries.hasMoreElements(); ) {
                ZipEntry entry = entries.nextElement();
                if (entry.getName().endsWith(".class")) {
                    String code = new String(jar.getInputStream(entry).readAllBytes(), java.nio.charset.StandardCharsets.ISO_8859_1);
                    assertTrue(entry.getName().startsWith("com/senne/betteruiupdater/"), entry.getName());
                    assertFalse(code.contains("net/minecraft/") || code.contains("com/senne/betterui/"), entry.getName());
                }
            }
        }
    }

    private void start() throws IOException {
        try (FileChannel lock = run()) {
            assertNotNull(lock);
        }
    }

    private FileChannel run() {
        GitHubReleases github = new GitHubReleases(web, URI.create("https://github.test/latest"), "https://github.test/files/", Set.of());
        return new UpdateStart(mods, config, this::installed, github, () -> now, new UpdateStart.Screen() {
            @Override
            public void tick() {
            }

            @Override
            public void progress(Release release, int received) {
            }
        }).run();
    }

    private void titleScreen(String version, String jar) throws IOException {
        UpdateInstaller.of(mods, mods.resolve(jar), ModVersion.parse(version), this::installed).pass();
    }

    private void release(String version, String... more) throws Exception {
        byte[] file = jar(version, more);
        String name = "betterui-neoforge-1.21.1-" + version + ".jar";
        web.serve("/files/v" + version + "/" + name, file);
        web.serve("/latest", """
                {"tag_name": "v%s", "draft": false, "prerelease": false,
                 "assets": [{"name": "%s", "size": %d, "digest": "sha256:%s"}]}""".formatted(version, name, file.length, sha256(file)).getBytes());
    }

    private long downloads(String version) {
        return web.requests.stream().filter(path -> path.startsWith("/files/v" + version + "/")).count();
    }

    private void assertUntouched() throws IOException {
        assertJars(OLD);
        assertEquals(UpdateTrial.NONE, UpdateTrial.load(mods));
    }

    private void assertJars(String... names) throws IOException {
        Set<String> expected = new TreeSet<>(Set.of(names));
        expected.add("othermod.jar");
        try (Stream<Path> files = Files.list(mods)) {
            assertEquals(expected, files.filter(Files::isRegularFile).map(file -> file.getFileName().toString())
                    .collect(Collectors.toCollection(TreeSet::new)));
        }
    }

    private DefaultArtifactVersion installed(String id) {
        return switch (id) {
            case "neoforge" -> new DefaultArtifactVersion(neoForge);
            case "minecraft" -> new DefaultArtifactVersion("1.21.1");
            default -> null;
        };
    }

    private static String sha256(byte[] file) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(file));
    }

    private static byte[] jar(String version, String... more) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            ZipEntry entry = new ZipEntry("META-INF/neoforge.mods.toml");
            entry.setTime(0);
            zip.putNextEntry(entry);
            String extra = more.length > 0 && more[0].equals("changed") ? "# changed" : String.join("\n", more);
            zip.write(("[[mods]]\nmodId = \"betterui\"\nversion = \"" + version + "\"\n" + extra).getBytes());
        }
        return bytes.toByteArray();
    }
}
