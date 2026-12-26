package com.senne.betterui;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.core.io.ParsingException;
import com.electronwill.nightconfig.toml.TomlParser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.apache.maven.artifact.versioning.ArtifactVersion;
import org.apache.maven.artifact.versioning.InvalidVersionSpecificationException;
import org.apache.maven.artifact.versioning.VersionRange;
import org.jetbrains.annotations.Nullable;

/** What the jar of a single mod says about itself. */
record ModJar(String id, String version, List<Requirement> requirements) {
    private static final String METADATA = "META-INF/neoforge.mods.toml";
    private static final int MAX_METADATA_BYTES = 1 << 16;

    record Requirement(String id, VersionRange versions) {
    }

    static ModJar read(Path jar) throws IOException {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            ZipEntry entry = zip.getEntry(METADATA);
            if (entry == null) {
                throw new IOException("Not a NeoForge mod");
            }
            try (InputStream in = zip.getInputStream(entry)) {
                byte[] toml = in.readNBytes(MAX_METADATA_BYTES + 1);
                if (toml.length > MAX_METADATA_BYTES) {
                    throw new IOException("The mod metadata is too large");
                }
                return parse(new String(toml, StandardCharsets.UTF_8));
            }
        } catch (ParsingException | ClassCastException | InvalidVersionSpecificationException invalid) {
            throw new IOException("The mod metadata is not valid", invalid);
        }
    }

    private static ModJar parse(String toml) throws IOException, InvalidVersionSpecificationException {
        UnmodifiableConfig root = new TomlParser().parse(toml);
        List<UnmodifiableConfig> mods = root.getOrElse("mods", List.of());
        if (mods.size() != 1) {
            throw new IOException("Expected one mod, found " + mods.size());
        }
        String id = mods.getFirst().getOrElse("modId", "");
        List<Requirement> requirements = new ArrayList<>();
        List<UnmodifiableConfig> dependencies = root.getOrElse(List.of("dependencies", id), List.of());
        for (UnmodifiableConfig dependency : dependencies) {
            if (dependency.getOrElse("type", "required").equalsIgnoreCase("required")) {
                requirements.add(new Requirement(dependency.getOrElse("modId", ""),
                        VersionRange.createFromVersionSpec(dependency.getOrElse("versionRange", ""))));
            }
        }
        return new ModJar(id, mods.getFirst().getOrElse("version", ""), requirements);
    }

    /** True when this jar can start with these mods; a missing mod has no version. */
    boolean runsWith(Function<String, @Nullable ArtifactVersion> installed) {
        return requirements.stream().allMatch(requirement -> {
            ArtifactVersion version = installed.apply(requirement.id());
            return version != null && requirement.versions().containsVersion(version);
        });
    }
}
