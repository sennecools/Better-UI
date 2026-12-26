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
