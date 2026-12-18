**Bug Reports and Feature Requests:** https://github.com/Artillex-Studios/Issues

**Support:** https://dc.artillex-studios.com/

### Build

Use `mvn clean package` with Java 25. The fork targets AxAPI
`2.3.0-DEV-NEW-VERSION-5`, matching upstream AxPlayerWarps 1.20.0.

If the Artillex Maven repository cannot deliver that AxAPI JAR, run
`python scripts/build-with-upstream-axapi.py` with Maven and Java on `PATH`.
The fallback verifies the official 1.20.0 GitHub release SHA-256, recovers its
embedded AxAPI and Lamp libraries under a distinct local Maven version, builds
and tests the fork, and verifies that the final JAR's recovered library entries
are byte-identical to the official release. The project's default AxAPI
dependency remains the original upstream Maven coordinate.

### Fork collection API compatibility

`WarpManager.getWarps()` supports callers compiled against both the legacy
`ArrayList` return descriptor and this fork's `List` descriptor. Both resolve to
the same live registry. Its individual operations are synchronized and traversal
uses read-only snapshots, so adding/removing warps remains live without exposing
an unsynchronized `ArrayList`. Compound read-then-write sequences still require
coordination by the caller.

`CategoryManager.getCategories()` supports the legacy `LinkedHashMap` descriptor
using an ordered defensive snapshot. The fork's inherited `Map` descriptor still
returns the published immutable snapshot. Editing a legacy snapshot does not
modify the configured categories.

The `*ManagerApi` superclasses intentionally retain the widened JVM descriptors:
static method resolution searches the superclass when a precompiled caller asks
for the `List`/`Map` signature. Do not remove them merely because source callers
resolve to the concrete return types.

Run `mvn -Dtest=CollectionApiCompatibilityTest,SnapshotArrayListTest test` for the
binary-linkage, live-registry mutation and concurrent traversal regression tests.
These tests compile separate callers against both API shapes before linking them
to the real managers. Run `mvn package` to build and test the shaded plugin;
the existing MySQL integration suite requires `AXPLAYERWARPS_TEST_MYSQL_URL`.

![axplayerwarps-banner](https://github.com/user-attachments/assets/3be94525-3746-45e7-82c4-cf58e14f9062)
