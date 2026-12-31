# Source and build

Install Git, Python 3 and JDK 25. Point `JAVA_HOME` at JDK 25. From the repository root run the following commands. On Windows use `gradlew.bat buildBoth`.

```bash
python3 .github/scripts/prepare-platforms.py
bash gradlew buildBoth
```

The script verifies SHA-256 digests of Paper, Mojang and plugin downloads. Paperclip runs in patch-only mode without launching a server. Inputs default to `platforms/`. Use `-Pplatform_root=path` for an equivalent directory. Gradle resolves NeigeItems API 1.22.3 and Colonel Common 1.0.13. The script prepares NeigeEngine 1.10.0, NeigeMobs 1.3.0 and PlaceholderAPI 2.11.6. Install full runtime plugins separately.

Both Paper versions use the NeigeItems hook for admission conditions and encounter scripts. The full NeigeItems 1.22.3 plugin supplies the Nashorn 15.11.10 fork. There is no separate Nashorn dependency to install or bundle.

| Directory | Contents |
| --- | --- |
| `common/` | Java 17 chunk bounds, region reader and unit tests |
| `server-plugin/src/main/` | Shared plugin entry, commands, encounters, runtime, public interfaces and resources |
| `server-1201/src/main/` | Paper 1.20.1 adapter targeting Java 17 |
| `server-plugin/src/modern/` | Paper 26.3 adapter targeting Java 25 |
| `examples/` | Encounter files, integrations and versioned terrain |

`build1201` builds 1.20.1, `buildAll` builds 26.3 and `buildBoth` builds both. The outputs are `server-1201/build/libs/NeigeDungeon-paper-1.20.1-1.2.0.jar` and `server-plugin/build/libs/NeigeDungeon-paper-26.3-1.2.0.jar`. Both bundle Colonel Common and multiple-string-searcher. [package.sh](../../../../../.github/scripts/package.sh) creates the [release files](compatibility-1201.md).

## Documentation site

In `docs/` use Node.js 22 or newer, run `npm ci` and then `npm run build`. Use `npm start` for Chinese or `npm start -- --locale en` for English preview. The build extracts YAML from source and generates separate search indexes for both languages.
