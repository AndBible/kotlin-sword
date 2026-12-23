# kotlin-sword

A Kotlin Multiplatform library for reading [SWORD](https://crosswire.org/sword) modules: Bibles, commentaries,
dictionaries, daily devotionals and general books. It runs on the JVM (Android and desktop) and on iOS.

It is the SWORD engine of [AndBible](https://github.com/AndBible/and-bible), which uses it as a Git submodule.

## Relation to JSword

kotlin-sword is derived from [JSword](https://github.com/crosswire/jsword), the Java library of the
[CrossWire Bible Society](https://crosswire.org): the Java code was converted to Kotlin, moved to common code, and has
since diverged from the original. This repository contains JSword's full commit history, and the packages are still named
`org.crosswire.*`.

**kotlin-sword is not an official CrossWire project.** Please report its problems here or to AndBible, not to CrossWire.
If you need a Java library, use the original [crosswire/jsword](https://github.com/crosswire/jsword).

Many thanks to the JSword authors, whose work this library is built on.

## What it covers

- **Modules**: discovering installed modules, their `.conf` metadata, and reading raw and compressed texts, commentaries,
  dictionaries, daily devotionals and general books (`org.crosswire.jsword.book`).
- **Markup**: OSIS, ThML, GBF and plain text sources, converted to an OSIS tree (`org.crosswire.jsword.book.filter`).
- **References**: verses, ranges and passages, parsed and formatted with localized book names (`org.crosswire.jsword.passage`).
- **Versifications**: the SWORD versification systems and mapping between them (`org.crosswire.jsword.versification`).
- **Installing**: repository catalogs, downloading and unpacking modules (`org.crosswire.jsword.book.install`).
- **Search**: a full-text index on SQLite FTS5 with language-specific analyzers (`org.crosswire.jsword.index`).

## Source layout

| Directory | Content |
|---|---|
| `src/commonMain`, `src/jvmMain`, `src/iosMain` | the library |
| `src/embeddedResources` | resource files that the build embeds in the code of every target |
| `src/iosEmbeddedResources`, `src/openjdkThai` | Thai word-break data and code, for iOS only (see the license section) |
| `oracle`, `parity` | the frozen Java baseline and the tests' approved differences from it |
| `docs` | notes on the conversion from Java |

## Building and testing

Requirements: JDK 17. The library depends on [kdom](https://github.com/Sykero-Software/kdom), which is not published
to a Maven repository, so a standalone build needs a checkout of it beside this one:

```bash
git clone https://github.com/AndBible/kotlin-sword.git
git clone https://github.com/Sykero-Software/kdom.git
cd kotlin-sword
./gradlew jvmTest                                                # JVM unit tests
./gradlew parityTest                                             # comparison with the Java baseline
./gradlew compileKotlinIosArm64 compileKotlinIosSimulatorArm64   # iOS compile check
./gradlew iosSimulatorArm64Test                                  # iOS tests (macOS only)
```

The parity tests and many of the unit tests read real SWORD modules, which must be installed in `~/.sword`.

In an and-bible checkout the library is the Gradle module `:kotlin-sword`:

```bash
./gradlew :kotlin-sword:jvmTest :kotlin-sword:parityTest
```

The library is not published to any Maven repository. To use it, include it in your build as a submodule, as and-bible does.

## License

GNU Lesser General Public License, version 2.1 or later. The text is in [LICENSE](LICENSE). The copyright notices in the
source files belong to the CrossWire Bible Society and the other authors named there.

Parts ported or derived from other projects (Apache Lucene, Snowball, mmseg4j, OpenJDK) have their own licenses, listed in
[NOTICE-third-party.md](NOTICE-third-party.md).
