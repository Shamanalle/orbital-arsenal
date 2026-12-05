# Contributing to OrbitalArsenal

Thank you for your interest in contributing to **OrbitalArsenal** ([Shamanalle/orbital-arsenal](https://github.com/Shamanalle/orbital-arsenal))! Whether you are fixing a bug, refining ballistic visuals, adding translations, or integrating a new soft-dependency adapter, this guide walks you through our setup and standards.

## Prerequisites

- **Java 21+** (JDK 21 LTS recommended; bytecode targets Java 21 and is verified on JDK 21 and JDK 25)
- **Python 3.12+** with `Pillow` and `numpy` (only needed if modifying the 3D/audio resource pack)
- **FFmpeg** on `PATH` (or passed via `FFMPEG_PATH` / `--ffmpeg`) for mono 44.1 kHz Ogg Vorbis audio synthesis

## Project Layout

```text
orbital-arsenal/
├── common/        # Pure-Java ballistics, cover physics, GZIP snapshot codec, rollback ownership, Frontier field (zero Bukkit imports)
├── bukkit/        # Paper / Purpur 1.21.4–26.3 server plugin, built-in Frontier generator, DualVisuals, soft adapters, Developer API
├── resourcepack/  # Standalone procedural 2D/3D model, skybox, and mono OGG audio pack builder (orbitalarsenal: namespace)
└── docs/images/   # README banner and feature showcase artwork
```

## Building & Testing Locally

1. **Compile, test `:common`, and build the Paper/Purpur plugin JAR:**
   ```bash
   ./gradlew clean :common:test :bukkit:shadowJar
   ```
   The shaded plugin JAR is written to `bukkit/build/libs/orbital-arsenal-bukkit-<version>.jar`. All Java modules compile with `-Xlint:unchecked -Xlint:deprecation` and must pass with **0 errors and 0 compiler warnings**.

2. **Build and verify the standalone 3D/audio resource pack:**
   ```bash
   python resourcepack/build_pack.py --check
   ```
   If `ffmpeg` is not on your `PATH`, pass `--ffmpeg /path/to/ffmpeg` or set `FFMPEG_PATH`. The `--check` flag validates ZIP integrity, JSON/mcmeta syntax, PNG readability, strict mono 44.1 kHz Ogg Vorbis headers, custom model data carrier wiring (`index: 7`), and namespace hygiene.

## Architectural Guidelines

- **Keep `:common` 100% platform-agnostic:** Do not introduce `org.bukkit.*`, `io.papermc.*`, or `net.kyori.*` imports into `:common`.
- **Zero hard dependencies:** OrbitalArsenal must start cleanly on bare Paper/Purpur with no other plugins installed. Optional integrations (`Vault`, `WorldGuard`, `Multiverse-Core`, `ViaVersion`, `PlaceholderAPI`, `Essentials`) belong behind adapter interfaces in `:bukkit`.
- **Vanilla-client friendly:** Every 3D missile, effect, and station prop must preserve clean vanilla Display Entity fallbacks when a player disables the optional resource pack (`/arsenal pack off`).
- **Localization:** Add player-facing strings to both `bukkit/src/main/resources/lang/en_US.yml` and `bukkit/src/main/resources/lang/ru_RU.yml`.

## Pull Requests & Commit Hygiene

- Open pull requests against `main` at [https://github.com/Shamanalle/orbital-arsenal](https://github.com/Shamanalle/orbital-arsenal).
- Keep commits focused, descriptive, and free of auto-generated co-author or assistant trailers.
- Keep `CHANGELOG.md` strictly player- and server-owner-facing (English, then Russian): write plain sentences about visible features, commands, and toggles without mentioning tests, CI, build scripts, or internal implementation details.
- Verify both `./gradlew clean :common:test :bukkit:shadowJar` and `python resourcepack/build_pack.py --check` pass before opening a PR.
