<p align="center"><img src="docs/images/social-preview.png" width="840" alt="OrbitalArsenal — Server-side 15-class ballistic missiles, ABM Dome air defense, crash-safe megacrater rollback, and 20,000×20,000 Open Space Frontier"></p>

<p align="center"><b>English</b> · <a href="README.ru.md">Русский</a></p>

<p align="center">A free, <strong>100% server-side ballistic missile, ABM "Dome" air-defense, and 20,000×20,000 Open Space Frontier engine</strong> for Paper and Purpur — complete with crash-safe overlapping megacrater rollback, crewed orbital flights, and an optional 3D &amp; cinema audio resource pack. <strong>Vanilla clients welcome</strong> with zero required dependencies.</p>

<p align="center">
<a href="https://github.com/Shamanalle/orbital-arsenal/releases"><img src="https://img.shields.io/github/v/release/Shamanalle/orbital-arsenal?include_prereleases&logo=github&color=brightgreen" alt="Release"></a>
<a href="#versions-and-files"><img src="https://img.shields.io/badge/Minecraft-1.21.4%20%E2%80%93%2026.3-blue.svg" alt="Minecraft 1.21.4 – 26.3"></a>
<a href="#versions-and-files"><img src="https://img.shields.io/badge/loaders-Paper%20%C2%B7%20Purpur-6d4aff.svg" alt="Loaders"></a>
<a href="https://github.com/Shamanalle/orbital-arsenal/actions/workflows/build.yml"><img src="https://github.com/Shamanalle/orbital-arsenal/actions/workflows/build.yml/badge.svg" alt="Build &amp; Verify"></a>
<a href="https://github.com/Shamanalle/orbital-arsenal/actions/workflows/ingame.yml"><img src="https://github.com/Shamanalle/orbital-arsenal/actions/workflows/ingame.yml/badge.svg" alt="In-game smoke tests"></a>
<a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-yellow.svg" alt="License: MIT"></a>
</p>

| 15-Class Missile Arsenal & Launch Pad | Tsar Bomba, Wilson Rings & Crater Rollback |
|---|---|
| ![15-Class Missile Arsenal and Launch Pad](docs/images/showcase-arsenal.png) | ![Tsar Bomba Detonation, Wilson Rings and Crater Rollback](docs/images/showcase-detonation.png) |

| ABM "Dome" Air Defense & Radar | 20,000×20,000 Space Frontier & Vanguard-1 |
|---|---|
| ![ABM Dome Air Defense Interception](docs/images/showcase-dome.png) | ![Open Space Frontier and Vanguard-1 Station](docs/images/showcase-frontier.png) |

**OrbitalArsenal** brings ICBM-scale strategic rocketry, Iron Dome missile interception, and Galacticraft-style orbital exploration to **Paper and Purpur `1.21.4 – 26.3`** while welcoming **100% vanilla clients**:

- **Zero hard dependencies.** Drops straight into a bare Paper or Purpur server — includes its own built-in `SpaceFrontierChunkGenerator` and `VoidChunkGenerator` (`load: STARTUP`), so neither external void generators nor `Multiverse-Core` are required.
- **DualVisual rendering.** Every missile, mushroom cloud, Wilson ring, satellite, and orbital hologram renders via shader-safe Display Entities for vanilla players and automatically upgrades to 72 custom 3D models + 19 mono 44.1 kHz cinema sound effects for players who opt into the optional `orbitalarsenal:` resource pack.
- **Crash-safe overlapping crater rollback.** Binary GZIP palette snapshots (`crater-snapshots.bin.gz`) with **Canonical True-Original Block Ownership** track overlapping salvos of 230,000+ blocks (such as back-to-back Tsar Bomba strikes) and restore original terrain radially at `<= 3,000` blocks/tick without TPS drops.
- **4-zone cover physics & anti-farm guards.** Ray-traced terrain cover shields players inside bunkers, `SAFE` mode guarantees 0 damage / 0 block edits / 0 debuffs, and crater replacement palettes never generate farmable ores or valuables.
- **Multi-loader ready architecture.** Pure-Java ballistics, cover physics, binary rollback codec, and Space Frontier field mathematics live inside `:common` with zero Bukkit imports.

## Contents

- [Quick start](#quick-start)
- [15-class missile and spacecraft arsenal](#15-class-missile-and-spacecraft-arsenal)
- [Open Space Frontier and Vanguard-1](#open-space-frontier-and-vanguard-1)
- [Commands and permissions](#commands-and-permissions)
- [Configuration files](#configuration-files)
- [Optional integrations and PlaceholderAPI](#optional-integrations-and-placeholderapi)
- [Versions and files](#versions-and-files)
- [Developer API](#developer-api)
- [Building](#building)
- [License](#license)

## Quick start

1. Download `orbital-arsenal-bukkit-1.0.0.jar` from [GitHub Releases](https://github.com/Shamanalle/orbital-arsenal/releases).
2. Drop the JAR into your Paper or Purpur (`1.21.4 – 26.3`, Java 21+) `plugins/` folder and start the server — **no dependencies required**.
3. *(Optional)* Host `OrbitalArsenal-Pack-1.0.0.zip` and set its URL + SHA-1 in `plugins/OrbitalArsenal/config.yml` so players can opt into custom 3D missile models and mono cinema audio with `/arsenal pack on`.
4. Run `/arsenal` in-game to open the control panel, deploy a 3×3 Launch Pad, lock coordinates with the Laser Target Designator, and launch!

## 15-class missile and spacecraft arsenal

Every class is fully configurable in `warheads.yml` (blast radius, damage multiplier, power, flight time, submunitions, launch cost, cooldown, default impact mode, and Survival crafting).

| Class ID | Designation | Role | Default Radius | Default Power | Flight Time | Signature Mechanics |
| :--- | :--- | :--- | :---: | :---: | :---: | :--- |
| `NUKE` | Saturn Nuclear ICBM | Strategic | 52 (Ø 104) | 1.65 | 10.5s | 108-block mushroom cloud, 2 Wilson rings, 115-block shockwave & twilight shift |
| `TSAR` | AN602 Tsar Bomba | Super-Heavy | 76 (Ø 152) | 2.80 | 12.5s | 3D drogue parachute, double flash, 180-block stratospheric cloud, 3 Wilson rings, vacuum back-blast & lightning |
| `MIRV` | Squall MIRV | Multi-Warhead | 32 | 1.30 | 9.5s | Splits mid-descent into **14** independently guided reentry vehicles across a dispersion ellipse |
| `THERMOBARIC` | Vacuum Thermobaric | Fuel-Air | 30 | 1.35 | 8.5s | Aerosol cloud followed by deep vacuum implosion and searing incendiary dome |
| `KINETIC` | Spear Orbital Rod | Hypersonic | 16 | 1.45 | 7.8s | Mach 8 vertical orbital strike with 100-block plasma column & seismic shock |
| `SINGULARITY` | Singularity Vortex | Experimental | 32 | 1.25 | 8.8s | Collapsing 55-block gravitational vortex ending in a violet Hawking flash |
| `EMP` | Eclipse EMP | Electromagnetic | 38 | 1.20 | 8.0s | High-altitude electromagnetic burst with **14** cascading lightning arcs, shield stripping & redstone disruption |
| `CRYO` | Absolute Zero Cryo | Cryogenic | 34 | 1.25 | 8.5s | Creeping flash-freeze wave raising 26-block translucent glacier spires |
| `CRUISE` | Caliber Cruise | Terrain-Following | 24 | 1.30 | 11.0s | Low-altitude 10–14 block nap-of-the-earth cruise with terminal pop-up dive |
| `BUNKER_BUSTER` | Penetrator | Earth Penetrator | 26 | 1.40 | 8.5s | Drills 18 blocks deep through terrain before subterranean bunker detonation |
| `CLUSTER` | Hurricane MLRS | Saturation | 28 | 1.25 | 8.2s | High-altitude canister burst saturating target area with **32** submunitions |
| `INCENDIARY` | Napalm Phosphorus | Incendiary | 36 | 1.20 | 8.2s | Airburst scattering **30** white-phosphorus comets, dense smokescreens & fire walls |
| `SUPERNOVA` | Supernova Show | Show Pyrotechnics | 24 | 0.0 (`SAFE`) | 7.0s | Always-safe 4-cascade ceremonial fireworks & rotating 3D Saturn ring |
| `INTERCEPTOR` | ABM "Dome" | Air Defense | 10 (220m radar) | 1.0 (`SAFE`) | 4.5s | Automatic & manual hypersonic interception of incoming warheads with 0 ground damage |
| `SPACECRAFT` | Vanguard-1 | Crewed Orbital | — (`SAFE`) | 0.0 | 60.0s | Multi-stage crewed vehicle for **1–4 astronauts**, booster separation & insertion into `Vanguard-1` |

> **Impact Modes:** `SAFE` (cinematic visuals & audio, strictly 0 damage / 0 block edits / 0 debuffs) · `ROLLBACK` (full destruction with timed crash-safe restoration) · `DESTROY` (permanent terrain modification).

## Open Space Frontier and Vanguard-1

Board a `SPACECRAFT` on any launch pad for a 60-second crewed ascent (up to 4 players) or return swiftly with `/orbit`. The `Vanguard-1` orbital hub (`R < 385`, customizable in `config.yml`) features a Mission Control hologlobe, Astro-Forge gadget synthesizer, supply cargo airlock, and four Outer Belt Gates leading into five deterministic Frontier belts:

| Belt | Radial Distance | Environment & Highlights |
| :--- | :---: | :--- |
| **Vanguard-1 Core Hub** | `0 – 385` | Orbital station (`1.0g` deck), Astro-Forge, Helios Reactor, Mission Control & Drop Pods |
| **Rocky Archipelago** | `385 – 1,100` | Dense mineral planetoids, harvestable meteor shard geodes, starter salvage caches |
| **Ice Ring** | `1,100 – 2,100` *(NW, `x + z < 0`)* | Glacial asteroids, crystalline formations, high-speed comet-stream corridors |
| **Pyroclastic Rift** | `1,100 – 2,100` *(SE, `x + z >= 0`)* | Volcanic twin hemisphere with magma-veined planetoids and high-yield salvage |
| **Deep Abyss** | `2,100 – 3,000` | Void anomalies, harmonic Echo Monolith shrines, and deep-space relics |
| **Far Reach** | `3,000 – 9,950` | Colossal Mega-Moons with dual hidden caches, long-range radio bearings & EVA cruise |

### 3-Mode Orbital Gravity Engine

| Gravity Mode | Value | Where It Activates |
| :--- | :---: | :--- |
| **Artificial Deck Gravity** | `1.0g` | Inside the `Vanguard-1` orbital station core |
| **Lunar Microgravity** | `0.22g` | Inside gravity wells of major Frontier planetoids (`R >= 22`) |
| **Deep Vacuum EVA** | `0.0g` | Open space between bodies with Ion Gravity Thruster, Gravity Grapple & Comet Stream highways |

## Commands and permissions

| Command | Description | Default Permission |
| :--- | :--- | :--- |
| `/arsenal` | Open the main OrbitalArsenal control panel, pad overview & orbital atlas | `orbitalarsenal.use` (`true`) |
| `/orbit` | Quick transfer to the `Vanguard-1` Orbital Station & Space Frontier | `orbitalarsenal.use` (`true`) |
| `/arsenal pack <on\|off\|local\|status>` | Toggle the optional 3D & cinema audio resource pack or check pack status | `orbitalarsenal.use` (`true`) |
| `/arsenal status` | Show active missiles, pending craters, launch pads, and integration status | `orbitalarsenal.admin` (`op`) |
| `/arsenal undo` | Trigger immediate radial rollback of active blast craters | `orbitalarsenal.admin` (`op`) |
| `/arsenal reload` | Reload `config.yml`, `warheads.yml`, `recipes.yml`, and language bundles | `orbitalarsenal.admin` (`op`) |

Additional permissions:
- `orbitalarsenal.bypass.restrictions` (`op`) — Bypass combat-tag and creative-mode restrictions for orbital transfers and launch pads.
- `orbitalarsenal.orbit.free` (`op`) — Bypass Vault economy charges for express `/orbit` transfers and returns.

## Configuration files

All configuration files are generated automatically under `plugins/OrbitalArsenal/`:

- **`config.yml`** — Station & spacecraft names (`Vanguard-1`), active rocket caps, designator range, rollback delay, ABM Dome radius & probability, Astro-Forge costs, transfer economy fees, world protection lists, resource pack URL/SHA-1, and language mode (`auto` | `en_US` | `ru_RU`).
- **`warheads.yml`** — Per-class tuning for all 15 warheads (enabled flag, blast radius, damage multiplier, power, mushroom height, flight seconds, submunitions, launch cost, cooldown, default impact mode, craftable toggle).
- **`recipes.yml`** — Shaped and shapeless Survival crafting recipes for launch pads, designators, consoles, and warheads.
- **`lang/en_US.yml`** & **`lang/ru_RU.yml`** — Complete English and Russian message catalogs with automatic per-player client locale resolution.

## Optional integrations and PlaceholderAPI

OrbitalArsenal works standalone and automatically hooks into installed soft-dependencies:

| Plugin | Integration |
| :--- | :--- |
| **Vault** | Optional economy pricing for missile launches and `/orbit` express transfers |
| **WorldGuard** | Respects build permissions inside protected regions; built-in Frontier protection works even without WG |
| **Multiverse-Core** | Bridges `space_orbit` world management when installed; falls back cleanly to native `Bukkit.createWorld` |
| **ViaVersion** | Client protocol version awareness for multi-version 1.21.4–26.3 networks |
| **Essentials** | Optional home-bed / home-return destination for orbital drop pods and evacuation beacons |
| **PlaceholderAPI** | Live telemetry placeholders for scoreboards, tablists, and holograms |

### PlaceholderAPI Placeholders

| Placeholder | Output |
| :--- | :--- |
| `%orbitalarsenal_in_orbit%` | `true` / `false` — whether the player is currently in the Space Frontier world |
| `%orbitalarsenal_gravity%` | Current effective gravity (`1.0g`, `0.22g`, `0.0g`) |
| `%orbitalarsenal_belt%` | Current Space Frontier belt name (`Vanguard-1`, `Rocky Archipelago`, `Ice Ring`, `Pyroclastic Rift`, `Deep Abyss`, `Far Reach`) |
| `%orbitalarsenal_active_missiles%` | Number of missiles and capsules currently in flight |
| `%orbitalarsenal_active_craters%` | Number of pending rollback crater snapshots |

## Versions and files

| Component | Minecraft | File | Java | Notes |
|---|---|---|---|---|
| **Paper / Purpur plugin** | `1.21.4 – 26.3` | `orbital-arsenal-bukkit-….jar` | 21 / 25 (matches MC) | Single standalone JAR; zero required dependencies; Vault, WorldGuard, Multiverse-Core, ViaVersion, PlaceholderAPI & Essentials optional |
| **3D & Audio Resource Pack** *(optional)* | `1.21.4 – 26.3` | `OrbitalArsenal-Pack-….zip` | — | Optional companion (`pack_format` `46 – 97`) with `.sha1` sidecar & `pack-manifest.properties`; vanilla clients work cleanly without it |

- **One server JAR covers the entire `1.21.4 – 26.3` range** on Paper and Purpur.
- **Vanilla clients need nothing installed.** Players who want custom 3D missile models and mono spatial sound can toggle the optional pack in-game via `/arsenal pack on`.
- Each GitHub Release also includes `SHA256SUMS.txt` for verifying downloaded files.

## Developer API

Add `orbital-arsenal-bukkit` (or `:common`) as a `compileOnly` dependency to integrate with `com.kasper.orbitalarsenal.api`:

```java
import com.kasper.orbitalarsenal.api.MissileLaunchEvent;
import com.kasper.orbitalarsenal.api.OrbitalArsenalAPI;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

public final class ExampleHook implements Listener {

    @EventHandler
    public void onMissileLaunch(MissileLaunchEvent event) {
        OrbitalArsenalAPI api = OrbitalArsenalAPI.get();
        if (api != null && api.getActiveMissileCount() >= 4) {
            event.setCancelled(true);
        }
    }
}
```

### API Surface (`com.kasper.orbitalarsenal.api`)

- **`OrbitalArsenalAPI`** — Static `get()` entry point exposing `launchMissile(...)`, `getActiveMissileCount()`, `getActiveCraterCount()`, `isInOrbit(Player)`, `getEffectiveGravityG(Player)`, `getFrontierBeltName(Location)`, and `getWarheadCatalog()`.
- **`MissileLaunchEvent`** *(Cancellable)* — Fired before a missile or spacecraft ignites from a launch pad.
- **`MissileInterceptEvent`** *(Cancellable)* — Fired when an ABM "Dome" interceptor locks onto and neutralizes an incoming warhead.
- **`WarheadDetonateEvent`** *(Cancellable)* — Fired at terminal impact prior to terrain modification and 4-zone cover damage.
- **`OrbitTransferEvent`** *(Cancellable)* — Fired on `TO_ORBIT` / `TO_SURFACE` transitions via `SPACECRAFT`, `EXPRESS`, `DROP_POD`, or `EVAC_BEACON`.
- **`CraterRollbackEvent`** *(Cancellable)* — Fired at `Phase.STARTED` and `Phase.COMPLETED` of crash-safe crater restoration.

## Building

Requires **Java 21+** (verified on JDK 21 and JDK 25):

```bash
# Build & test :common + package Paper/Purpur plugin JAR
./gradlew clean :common:test :bukkit:shadowJar

# Build & validate standalone 3D + mono 44.1 kHz OGG resource pack (requires Python 3.12+, Pillow, numpy, FFmpeg)
python resourcepack/build_pack.py --check
```

Artifacts are written to:
- `bukkit/build/libs/orbital-arsenal-bukkit-1.0.0.jar`
- `build/resourcepack/OrbitalArsenal-Pack-1.0.0.zip` (+ `.sha1` & `pack-manifest.properties`)

See [CONTRIBUTING.md](CONTRIBUTING.md) for the module map, architectural guidelines, and local testing workflow.

## License

[MIT](LICENSE).
