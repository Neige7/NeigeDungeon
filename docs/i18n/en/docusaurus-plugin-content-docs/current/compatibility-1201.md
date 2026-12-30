# Versions and downloads

| Minecraft | Backend and Java | Plugin | Optional map |
| --- | --- | --- | --- |
| 1.20.1 | Paper #117, Java 17 | `NeigeDungeon-MC1.20.1-ServerPlugin-Paper-v1.0.2.jar` | `NeigeDungeon-MC1.20.1-EchoChamber-v1.0.2.zip` |
| 26.3 | Paper #277 (1f0289c), Java 25 | `NeigeDungeon-MC26.3-ServerPlugin-Paper-v1.0.2.jar` | `NeigeDungeon-MC26.3-EchoChamber-v1.0.2.zip` |

Download the [release](https://github.com/Neige7/NeigeDungeon/releases) and follow the [installation order](getting-started.md). Both JARs call version-specific Paper internals and verify the build on startup. Other Paper builds, Spigot and Folia are unsupported. Renaming a JAR or editing its descriptor cannot make another platform compatible.

| Feature | Dependency |
| --- | --- |
| All runs and map API | NeigeItems and NeigeEngine on the backend. The engine needs MySQLSaferModified connected to its database. Disabling a required plugin shuts down NeigeDungeon |
| Party screen and projections | Matching NeigeEngine mod on Forge for 1.20.1 or NeoForge for 26.3. Vanilla players use commands and text entities |
| Custom creatures | [NeigeMobs](https://github.com/Neige7/NeigeMobs/releases) for the target game version. Load the definitions before their waves. Vanilla mobs need no provider |
| External placeholders | A PlaceholderAPI release compatible with your Paper build. Built-in variables work without it |

Share encounter YAML across versions, but generate terrain for each target. Region files retain blocks and block entities. Never replace older terrain with a newer save. [Back up](upgrading.md) before switching versions.
