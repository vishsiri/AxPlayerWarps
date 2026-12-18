"""Build with the AxAPI 2.3 library in the verified upstream 1.20.0 release."""

import argparse
import hashlib
from pathlib import Path
import shutil
import subprocess
import tempfile
import urllib.request
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[1]
UPSTREAM_RELEASE = "1.20.0"
AXAPI_VERSION = "2.3.0-DEV-NEW-VERSION-5"
LOCAL_VERSION = f"{AXAPI_VERSION}-from-axplayerwarps-{UPSTREAM_RELEASE}"
RELEASE_URL = (
    "https://github.com/Artillex-Studios/AxPlayerWarps/releases/download/"
    f"{UPSTREAM_RELEASE}/AxPlayerWarps-{UPSTREAM_RELEASE}.jar"
)
RELEASE_SHA256 = "820aec137509fa348012ec7bd816ce72d5aed9015e725848fe4dbb316c2105e1"
SHADED = "com/artillexstudios/axplayerwarps/libs/"
LIBRARY_PREFIXES = (
    f"{SHADED}axapi/",
    f"{SHADED}lamp/",
    "net/kyori/adventure/",
    "net/kyori/option/",
    "org/intellij/lang/",
    "org/jetbrains/annotations/",
    "META-INF/versions/9/com/artillexstudios/axapi/",
    "META-INF/services/net.kyori.adventure.",
    "META-INF/maven/dev.dejvokep/",
    "META-INF/maven/org.snakeyaml/",
    "META-INF/maven/com.zaxxer/",
    "META-INF/maven/org.yaml/",
    "lamp_",
    "lamp-bukkit_",
)
LIBRARY_FILES = {"LICENSE", "META-INF/common.shadow.kotlin_module", "META-INF/bukkit.shadow.kotlin_module"}
RELOCATIONS = {
    "axapi": "com.artillexstudios.axapi",
    "lamp": "revxrsal.commands",
    "gui": "com.artillexstudios.axguiframework",
    "axintegrations": "com.artillexstudios.axintegrations",
    "bstats": "org.bstats",
    "hikari": "com.zaxxer.hikari",
    "mysql": "com.mysql",
    "postgresql": "org.postgresql",
}


def run(command, directory):
    subprocess.run(command, cwd=directory, check=True)


def assert_axapi_version(jar, class_name):
    output = subprocess.check_output(
        ["javap", "-classpath", str(jar), "-constants", class_name], text=True
    )
    if f'VERSION = "{AXAPI_VERSION}"' not in output:
        raise RuntimeError(f"Unexpected AxAPI version in {jar}")


def is_library_entry(name):
    return name.startswith(LIBRARY_PREFIXES) or name in LIBRARY_FILES


def extract_library(release, resources):
    with ZipFile(release) as archive:
        for entry in archive.infolist():
            name = entry.filename
            if entry.is_dir() or not is_library_entry(name):
                continue
            destination = resources / name
            if not destination.resolve().is_relative_to(resources.resolve()):
                raise RuntimeError(f"Invalid archive entry: {name}")
            destination.parent.mkdir(parents=True, exist_ok=True)
            destination.write_bytes(archive.read(entry))


def recovery_pom():
    relocations = "\n".join(
        "<relocation>"
        f"<pattern>com.artillexstudios.axplayerwarps.libs.{name}</pattern>"
        f"<shadedPattern>{original}</shadedPattern>"
        "</relocation>"
        for name, original in RELOCATIONS.items()
    )
    return f"""<project xmlns="http://maven.apache.org/POM/4.0.0">
    <modelVersion>4.0.0</modelVersion>
    <groupId>com.artillexstudios.axapi</groupId>
    <artifactId>axapi</artifactId>
    <version>{LOCAL_VERSION}</version>
    <properties>
        <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
    </properties>
    <build>
        <plugins>
            <plugin>
                <groupId>org.apache.maven.plugins</groupId>
                <artifactId>maven-shade-plugin</artifactId>
                <version>3.6.2</version>
                <executions>
                    <execution>
                        <phase>package</phase>
                        <goals><goal>shade</goal></goals>
                        <configuration>
                            <createDependencyReducedPom>false</createDependencyReducedPom>
                            <shadedArtifactAttached>true</shadedArtifactAttached>
                            <shadedClassifierName>all</shadedClassifierName>
                            <relocations>{relocations}</relocations>
                        </configuration>
                    </execution>
                </executions>
            </plugin>
        </plugins>
    </build>
</project>"""


def library_class_names(archive):
    return {
        name for name in archive.namelist()
        if name.endswith(".class") and name.startswith((f"{SHADED}axapi/", f"{SHADED}lamp/"))
    }


def verify_shaded_build(release, built_jar):
    assert_axapi_version(built_jar, "com.artillexstudios.axplayerwarps.libs.axapi.BuildConstants")
    with ZipFile(release) as upstream, ZipFile(built_jar) as built:
        expected = library_class_names(upstream)
        actual = library_class_names(built)
        if expected != actual:
            raise RuntimeError(f"Unexpected AxAPI/Lamp classes: missing={expected - actual}, extra={actual - expected}")
        entries = {entry.filename for entry in upstream.infolist()
                   if not entry.is_dir() and is_library_entry(entry.filename)}
        built_names = set(built.namelist())
        missing = entries - built_names
        different = {name for name in entries & built_names if upstream.read(name) != built.read(name)}
        if missing or different:
            raise RuntimeError(f"Upstream library verification failed: missing={missing}, different={different}")
        print(f"Verified {len(expected)} AxAPI/Lamp classes and {len(entries)} library entries byte-identical to upstream.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--release-jar", type=Path, help="Already downloaded official upstream release JAR")
    args = parser.parse_args()
    maven = shutil.which("mvn")
    if maven is None:
        raise RuntimeError("Maven must be on PATH")

    with tempfile.TemporaryDirectory(prefix="axapi-recovery-") as temporary:
        workspace = Path(temporary)
        release = args.release_jar.resolve() if args.release_jar else workspace / "upstream.jar"
        if args.release_jar is None:
            with urllib.request.urlopen(RELEASE_URL, timeout=60) as response:
                release.write_bytes(response.read())
        if hashlib.sha256(release.read_bytes()).hexdigest() != RELEASE_SHA256:
            raise RuntimeError("Upstream release SHA-256 does not match the pinned official asset")
        assert_axapi_version(release, "com.artillexstudios.axplayerwarps.libs.axapi.BuildConstants")

        extract_library(release, workspace / "src/main/resources")
        (workspace / "pom.xml").write_text(recovery_pom(), encoding="utf-8")
        run([maven, "-B", "-ntp", "install"], workspace)
        recovered = workspace / "target" / f"axapi-{LOCAL_VERSION}-all.jar"
        assert_axapi_version(recovered, "com.artillexstudios.axapi.BuildConstants")

        run([maven, "-B", "-ntp", "clean", "package", f"-Daxapi.version={LOCAL_VERSION}"], ROOT)
        built_jar = ROOT / "target" / f"AxPlayerWarps-{UPSTREAM_RELEASE}.jar"
        verify_shaded_build(release, built_jar)
        print(f"Build succeeded: {built_jar}")


if __name__ == "__main__":
    main()
