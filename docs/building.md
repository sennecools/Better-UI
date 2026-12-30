# Build Better-UI from source

You need Git and JDK 21.

```sh
git clone https://github.com/sennecools/Better-UI.git
cd Better-UI
./gradlew build
```

On Windows, use `gradlew.bat build`. This also runs the tests. The mod is
`build/libs/betterui-neoforge-1.21.1-<version>.jar`; the file that ends in `-sources.jar` is not the mod.
Use `./gradlew runClient` or `./gradlew runServer` to try it in a development game or server.

Pushing a tag that starts with `v` builds the mod and publishes it as a GitHub release. The jar is named after
`mod_version` in `gradle.properties`, so set that to the same version as the tag first.

## The updater

`src/updater` is a separate small jar that runs before the mods load. The build puts it in the mod jar, and the mod copies it
to the `mods` folder. It cannot use the classes of the mod, so the build gives it a copy of the update classes under another
package. `./gradlew updaterTest` tests it without the game.

To try an update without GitHub, build two versions:

```sh
./gradlew jar -Pmod_version=9.0.0
./gradlew jar -Pmod_version=9.0.1
```

Put 9.0.0 in the `mods` folder of a test game that has nothing you want to keep. Then start the stand-in with 9.0.1:

```sh
java tools/UpdateStandIn.java build/stand-in 8443 build/libs/betterui-neoforge-1.21.1-9.0.1.jar
```

It prints the Java arguments to start the game with. These are normal Java settings, so the jars you test are the real ones.
Add `silent`, `slow` or `checksum` as the last word for a GitHub that does not answer, a download of 10 seconds or a wrong
checksum. The first start only adds the updater, the second one updates.
