package com.kasper.orbitalarsenal.bukkit.ballistics;

import com.kasper.orbitalarsenal.bukkit.visual.PackVisuals;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

/**
 * Spatial 3D audio engine for OrbitalArsenal missiles, ABM Dome air defense, orbital station, and Open Frontier.
 * Routes all 19 mono {@code orbitalarsenal:rockets.*} events to resource-pack viewers while delivering
 * multi-layered vanilla audio synthesis to non-pack players.
 *
 * <p>Compensates for Minecraft OpenAL early linear attenuation by projecting distant audio sources within
 * {@value #CINEMA_SPATIAL_CLAMP} blocks along the true directional vector, preserving stereo bearing and
 * full theatrical punch across long distances.</p>
 */
public final class RocketSoundUtil {

    public static final String SOUND_SIREN = "orbitalarsenal:rockets.siren";
    public static final String SOUND_IGNITION = "orbitalarsenal:rockets.ignition";
    public static final String SOUND_LOCK = "orbitalarsenal:rockets.lock";
    public static final String SOUND_STAGE = "orbitalarsenal:rockets.stage";
    public static final String SOUND_BOOM = "orbitalarsenal:rockets.boom";
    public static final String SOUND_SONIC = "orbitalarsenal:rockets.sonic";
    public static final String SOUND_SONIC_BOOM = "orbitalarsenal:rockets.sonic_boom";
    public static final String SOUND_INCOMING_WHISTLE = "orbitalarsenal:rockets.incoming_whistle";
    public static final String SOUND_REENTRY_ROAR = "orbitalarsenal:rockets.reentry_roar";
    public static final String SOUND_SCANNER_PING = "orbitalarsenal:rockets.scanner_ping";
    public static final String SOUND_JET_WHINE = "orbitalarsenal:rockets.jet_whine";
    public static final String SOUND_DEEP_RUMBLE = "orbitalarsenal:rockets.deep_rumble";
    public static final String SOUND_EMP = "orbitalarsenal:rockets.emp";
    public static final String SOUND_CRYO = "orbitalarsenal:rockets.cryo";
    public static final String SOUND_FORGE = "orbitalarsenal:rockets.forge";
    public static final String SOUND_SCAN = "orbitalarsenal:rockets.scan";
    public static final String SOUND_DRILL = "orbitalarsenal:rockets.drill";
    public static final String SOUND_CATAPULT = "orbitalarsenal:rockets.catapult";
    public static final String SOUND_MONOLITH = "orbitalarsenal:rockets.monolith";

    private static final double SPEED_OF_SOUND_MPS = 340.0;
    private static final double CINEMA_SPATIAL_CLAMP = 6.0;

    private final JavaPlugin plugin;

    public RocketSoundUtil(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void playSiren(Location origin, double radius) {
        if (origin == null || origin.getWorld() == null || radius <= 0.0) {
            return;
        }
        World world = origin.getWorld();
        double maxDistSq = radius * radius;
        for (Player viewer : world.getPlayers()) {
            double distSq = viewer.getLocation().distanceSquared(origin);
            if (distSq > maxDistSq) {
                continue;
            }
            double dist = Math.sqrt(distSq);
            float att = cinemaAttenuation(dist, radius);
            Location spatialPos = spatialPoint(viewer, origin, CINEMA_SPATIAL_CLAMP);
            float vol = compensatedVolume(att * 1.15f, Math.min(dist, CINEMA_SPATIAL_CLAMP));
            if (PackVisuals.enabled(viewer)) {
                viewer.playSound(spatialPos, SOUND_SIREN, SoundCategory.MASTER, vol, 1.0f);
            } else {
                playVanillaSiren(viewer, origin, att);
            }
        }
    }

    private void playVanillaSiren(Player viewer, Location origin, float att) {
        float vol = compensatedVolume(att * 0.95f, CINEMA_SPATIAL_CLAMP);
        int[] delays = {0, 8, 16, 26, 36, 46};
        float[] pitches = {0.62f, 0.88f, 1.12f, 0.86f, 0.64f, 0.94f};
        for (int i = 0; i < delays.length; i++) {
            final float pitch = pitches[i];
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!viewer.isOnline() || !viewer.getWorld().equals(origin.getWorld())) {
                    return;
                }
                Location p = spatialPoint(viewer, origin, CINEMA_SPATIAL_CLAMP);
                viewer.playSound(p, Sound.BLOCK_NOTE_BLOCK_BELL, SoundCategory.MASTER, vol * 0.85f, pitch);
                viewer.playSound(p, Sound.BLOCK_BEACON_DEACTIVATE, SoundCategory.MASTER, vol * 0.68f, Math.min(2.0f, pitch + 0.15f));
            }, delays[i]);
        }
    }

    public void playHeavyLiftoff(Location origin, boolean heavy) {
        playHeavyLiftoff(origin, heavy ? 220.0 : 165.0, heavy);
    }

    public void playHeavyLiftoff(Location origin, double maxDist, boolean heavy) {
        if (origin == null || origin.getWorld() == null || maxDist <= 0.0) {
            return;
        }
        World world = origin.getWorld();
        double maxDistSq = maxDist * maxDist;
        float rumblePitch = heavy ? 0.78f : 0.96f;

        for (Player viewer : world.getPlayers()) {
            double distSq = viewer.getLocation().distanceSquared(origin);
            if (distSq > maxDistSq) {
                continue;
            }
            double dist = Math.sqrt(distSq);
            float att = cinemaAttenuation(dist, maxDist);
            double clampedDist = Math.min(dist, CINEMA_SPATIAL_CLAMP);
            Location spatialPos = spatialPoint(viewer, origin, CINEMA_SPATIAL_CLAMP);
            float vol = compensatedVolume(att * (heavy ? 1.38f : 1.22f), clampedDist);

            viewer.playSound(spatialPos, Sound.BLOCK_ANVIL_LAND, SoundCategory.MASTER, vol * 0.55f, 0.55f);
            viewer.playSound(spatialPos, Sound.BLOCK_PISTON_EXTEND, SoundCategory.MASTER, vol * 0.62f, 0.60f);

            if (PackVisuals.enabled(viewer)) {
                viewer.playSound(spatialPos, SOUND_IGNITION, SoundCategory.MASTER, vol, heavy ? 0.92f : 1.0f);
                viewer.playSound(spatialPos, SOUND_DEEP_RUMBLE, SoundCategory.MASTER, vol * 0.95f, rumblePitch);
                if (heavy) {
                    viewer.playSound(spatialPos, Sound.ENTITY_GENERIC_EXPLODE, SoundCategory.MASTER, vol * 0.42f, 0.46f);
                }
            } else {
                viewer.playSound(spatialPos, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, SoundCategory.MASTER, vol, 0.52f);
                viewer.playSound(spatialPos, Sound.ENTITY_BLAZE_SHOOT, SoundCategory.MASTER, vol * 0.95f, 0.42f);
                viewer.playSound(spatialPos, Sound.ENTITY_GENERIC_EXPLODE, SoundCategory.MASTER, vol * 0.65f, 0.48f);
                viewer.playSound(spatialPos, Sound.ENTITY_ENDER_DRAGON_GROWL, SoundCategory.MASTER, vol * 0.58f, 0.50f);
                if (heavy) {
                    viewer.playSound(spatialPos, Sound.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.MASTER, vol * 0.52f, 0.46f);
                }
            }

            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!viewer.isOnline() || !viewer.getWorld().equals(world)) {
                    return;
                }
                Location p2 = spatialPoint(viewer, origin, CINEMA_SPATIAL_CLAMP);
                if (PackVisuals.enabled(viewer)) {
                    if (heavy) {
                        viewer.playSound(p2, SOUND_REENTRY_ROAR, SoundCategory.MASTER, vol * 0.72f, 0.85f);
                    }
                } else {
                    viewer.playSound(p2, Sound.ENTITY_GHAST_SHOOT, SoundCategory.MASTER, vol * 0.70f, 0.42f);
                    viewer.playSound(p2, Sound.BLOCK_CAMPFIRE_CRACKLE, SoundCategory.MASTER, vol * 0.95f, 0.60f);
                }
            }, 10L);
        }
    }

    public void playIgnition(Location origin, double radius) {
        if (origin == null || origin.getWorld() == null || radius <= 0.0) {
            return;
        }
        World world = origin.getWorld();
        double maxDistSq = radius * radius;
        for (Player viewer : world.getPlayers()) {
            double distSq = viewer.getLocation().distanceSquared(origin);
            if (distSq > maxDistSq) {
                continue;
            }
            double dist = Math.sqrt(distSq);
            float att = cinemaAttenuation(dist, radius);
            Location spatialPos = spatialPoint(viewer, origin, CINEMA_SPATIAL_CLAMP);
            float vol = compensatedVolume(att * 1.25f, Math.min(dist, CINEMA_SPATIAL_CLAMP));
            if (PackVisuals.enabled(viewer)) {
                viewer.playSound(spatialPos, SOUND_IGNITION, SoundCategory.MASTER, vol, 1.0f);
                viewer.playSound(spatialPos, SOUND_DEEP_RUMBLE, SoundCategory.MASTER, vol * 0.65f, 0.95f);
            } else {
                viewer.playSound(spatialPos, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, SoundCategory.MASTER, vol, 0.55f);
                viewer.playSound(spatialPos, Sound.ENTITY_BLAZE_SHOOT, SoundCategory.MASTER, vol * 0.9f, 0.45f);
                viewer.playSound(spatialPos, Sound.ENTITY_GENERIC_EXPLODE, SoundCategory.MASTER, vol * 0.55f, 0.55f);
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (viewer.isOnline() && viewer.getWorld().equals(world)) {
                        Location p2 = spatialPoint(viewer, origin, CINEMA_SPATIAL_CLAMP);
                        viewer.playSound(p2, Sound.ENTITY_GHAST_SHOOT, SoundCategory.MASTER, vol * 0.7f, 0.45f);
                        viewer.playSound(p2, Sound.BLOCK_CAMPFIRE_CRACKLE, SoundCategory.MASTER, vol * 0.9f, 0.65f);
                    }
                }, 10L);
            }
        }
    }

    public void playTerminalApproach(Location targetLoc, Location rocketLoc, double warnRadius, float progress01) {
        if (targetLoc == null || targetLoc.getWorld() == null || warnRadius <= 0.0) {
            return;
        }
        float p = Math.max(0.0f, Math.min(1.0f, Float.isFinite(progress01) ? progress01 : 0.5f));
        float whistlePitch = 0.78f + p * 0.68f;
        Location audioOrigin = (rocketLoc != null && targetLoc.getWorld().equals(rocketLoc.getWorld())) ? rocketLoc : targetLoc;
        playIncomingWhistle(audioOrigin, warnRadius, whistlePitch);
        if (p >= 0.30f) {
            playReentryRoar(audioOrigin, warnRadius * 0.95);
        }
    }

    public void playLock(Player player, Location target) {
        if (player == null || !player.isOnline()) {
            return;
        }
        Location source = (target != null && target.getWorld() != null && target.getWorld().equals(player.getWorld()))
                ? spatialPoint(player, target, CINEMA_SPATIAL_CLAMP)
                : player.getLocation();
        if (PackVisuals.enabled(player)) {
            player.playSound(source, SOUND_LOCK, SoundCategory.MASTER, 1.15f, 1.0f);
        } else {
            player.playSound(source, Sound.BLOCK_NOTE_BLOCK_PLING, SoundCategory.MASTER, 0.9f, 1.25f);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, SoundCategory.MASTER, 0.9f, 1.55f);
                }
            }, 4L);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.MASTER, 0.95f, 1.85f);
                    player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.MASTER, 0.65f, 1.75f);
                }
            }, 8L);
        }
    }

    public void playStage(Location origin, double radius) {
        if (origin == null || origin.getWorld() == null || radius <= 0.0) {
            return;
        }
        World world = origin.getWorld();
        double maxDistSq = radius * radius;
        for (Player viewer : world.getPlayers()) {
            double distSq = viewer.getLocation().distanceSquared(origin);
            if (distSq > maxDistSq) {
                continue;
            }
            double dist = Math.sqrt(distSq);
            float att = cinemaAttenuation(dist, radius);
            Location spatialPos = spatialPoint(viewer, origin, CINEMA_SPATIAL_CLAMP);
            float vol = compensatedVolume(att * 1.15f, Math.min(dist, CINEMA_SPATIAL_CLAMP));
            if (PackVisuals.enabled(viewer)) {
                viewer.playSound(spatialPos, SOUND_STAGE, SoundCategory.MASTER, vol, 1.0f);
            } else {
                viewer.playSound(spatialPos, Sound.BLOCK_PISTON_EXTEND, SoundCategory.MASTER, vol, 1.45f);
                viewer.playSound(spatialPos, Sound.ENTITY_FIREWORK_ROCKET_BLAST, SoundCategory.MASTER, vol * 0.95f, 0.85f);
                viewer.playSound(spatialPos, Sound.ENTITY_BREEZE_WIND_BURST, SoundCategory.MASTER, vol * 0.78f, 1.15f);
            }
        }
    }

    public void playSonicBoom(Location origin) {
        playSonicBoom(origin, 210.0);
    }

    public void playSonicBoom(Location origin, double radius) {
        if (origin == null || origin.getWorld() == null || radius <= 0.0) {
            return;
        }
        World world = origin.getWorld();
        double maxDistSq = radius * radius;
        for (Player viewer : world.getPlayers()) {
            double distSq = viewer.getLocation().distanceSquared(origin);
            if (distSq > maxDistSq) {
                continue;
            }
            double dist = Math.sqrt(distSq);
            float att = cinemaAttenuation(dist, radius);
            Location spatialPos = spatialPoint(viewer, origin, CINEMA_SPATIAL_CLAMP);
            float vol = compensatedVolume(att * 1.28f, Math.min(dist, CINEMA_SPATIAL_CLAMP));
            if (PackVisuals.enabled(viewer)) {
                viewer.playSound(spatialPos, SOUND_SONIC_BOOM, SoundCategory.MASTER, vol, 1.0f);
            } else {
                viewer.playSound(spatialPos, Sound.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.MASTER, vol * 0.90f, 1.32f);
                viewer.playSound(spatialPos, Sound.ENTITY_FIREWORK_ROCKET_LARGE_BLAST, SoundCategory.MASTER, vol, 0.70f);
                viewer.playSound(spatialPos, Sound.ENTITY_LIGHTNING_BOLT_IMPACT, SoundCategory.MASTER, vol * 0.62f, 1.50f);
            }
        }
    }

    public void playIncomingWhistle(Location loc, float pitch) {
        playIncomingWhistle(loc, 165.0, pitch);
    }

    public void playIncomingWhistle(Location origin, double radius, float pitch) {
        if (origin == null || origin.getWorld() == null || radius <= 0.0) {
            return;
        }
        float clampedPitch = Math.max(0.55f, Math.min(2.0f, Float.isFinite(pitch) ? pitch : 1.0f));
        World world = origin.getWorld();
        double maxDistSq = radius * radius;
        for (Player viewer : world.getPlayers()) {
            double distSq = viewer.getLocation().distanceSquared(origin);
            if (distSq > maxDistSq) {
                continue;
            }
            double dist = Math.sqrt(distSq);
            float att = cinemaAttenuation(dist, radius);
            Location spatialPos = spatialPoint(viewer, origin, CINEMA_SPATIAL_CLAMP);
            float vol = compensatedVolume(att * 1.22f, Math.min(dist, CINEMA_SPATIAL_CLAMP));
            if (PackVisuals.enabled(viewer)) {
                viewer.playSound(spatialPos, SOUND_INCOMING_WHISTLE, SoundCategory.MASTER, vol, clampedPitch);
            } else {
                viewer.playSound(spatialPos, Sound.ENTITY_BREEZE_WIND_BURST, SoundCategory.MASTER, vol, clampedPitch);
                viewer.playSound(spatialPos, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, SoundCategory.MASTER, vol * 0.9f, Math.min(2.0f, clampedPitch * 1.12f));
                viewer.playSound(spatialPos, Sound.BLOCK_BEACON_DEACTIVATE, SoundCategory.MASTER, vol * 0.5f, Math.min(2.0f, clampedPitch * 0.9f));
            }
        }
    }

    public void playReentryRoar(Location loc) {
        playReentryRoar(loc, 150.0);
    }

    public void playReentryRoar(Location origin, double radius) {
        if (origin == null || origin.getWorld() == null || radius <= 0.0) {
            return;
        }
        World world = origin.getWorld();
        double maxDistSq = radius * radius;
        for (Player viewer : world.getPlayers()) {
            double distSq = viewer.getLocation().distanceSquared(origin);
            if (distSq > maxDistSq) {
                continue;
            }
            double dist = Math.sqrt(distSq);
            float att = cinemaAttenuation(dist, radius);
            Location spatialPos = spatialPoint(viewer, origin, CINEMA_SPATIAL_CLAMP);
            float vol = compensatedVolume(att * 1.22f, Math.min(dist, CINEMA_SPATIAL_CLAMP));
            if (PackVisuals.enabled(viewer)) {
                viewer.playSound(spatialPos, SOUND_REENTRY_ROAR, SoundCategory.MASTER, vol, 1.0f);
            } else {
                viewer.playSound(spatialPos, Sound.ENTITY_BLAZE_SHOOT, SoundCategory.MASTER, vol * 0.9f, 0.46f);
                viewer.playSound(spatialPos, Sound.BLOCK_CAMPFIRE_CRACKLE, SoundCategory.MASTER, vol, 0.60f);
                viewer.playSound(spatialPos, Sound.ENTITY_BREEZE_IDLE_AIR, SoundCategory.MASTER, vol * 0.95f, 0.52f);
            }
        }
    }

    public void playJetWhine(Location origin, double maxDist) {
        playJetWhine(origin, maxDist, 1.0f);
    }

    public void playJetWhine(Location origin, double maxDist, float pitch) {
        if (origin == null || origin.getWorld() == null || maxDist <= 0.0) {
            return;
        }
        float clampedPitch = Math.max(0.55f, Math.min(1.85f, Float.isFinite(pitch) ? pitch : 1.0f));
        World world = origin.getWorld();
        double maxDistSq = maxDist * maxDist;
        for (Player viewer : world.getPlayers()) {
            double distSq = viewer.getLocation().distanceSquared(origin);
            if (distSq > maxDistSq) {
                continue;
            }
            double dist = Math.sqrt(distSq);
            float att = cinemaAttenuation(dist, maxDist);
            Location spatialPos = spatialPoint(viewer, origin, CINEMA_SPATIAL_CLAMP);
            float vol = compensatedVolume(att * 1.20f, Math.min(dist, CINEMA_SPATIAL_CLAMP));
            if (PackVisuals.enabled(viewer)) {
                viewer.playSound(spatialPos, SOUND_JET_WHINE, SoundCategory.MASTER, vol, clampedPitch);
            } else {
                viewer.playSound(spatialPos, Sound.ENTITY_BREEZE_IDLE_AIR, SoundCategory.MASTER, vol * 0.95f, Math.min(2.0f, clampedPitch * 1.15f));
                viewer.playSound(spatialPos, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, SoundCategory.MASTER, vol * 0.70f, Math.min(2.0f, clampedPitch * 1.35f));
                viewer.playSound(spatialPos, Sound.BLOCK_BEACON_AMBIENT, SoundCategory.MASTER, vol * 0.55f, Math.min(2.0f, clampedPitch * 1.45f));
            }
        }
    }

    public void playDeepRumble(Location origin, double maxDist) {
        playDeepRumble(origin, maxDist, 1.0f);
    }

    public void playDeepRumble(Location origin, double maxDist, float pitch) {
        if (origin == null || origin.getWorld() == null || maxDist <= 0.0) {
            return;
        }
        float clampedPitch = Math.max(0.45f, Math.min(1.6f, Float.isFinite(pitch) ? pitch : 1.0f));
        World world = origin.getWorld();
        double maxDistSq = maxDist * maxDist;
        for (Player viewer : world.getPlayers()) {
            double distSq = viewer.getLocation().distanceSquared(origin);
            if (distSq > maxDistSq) {
                continue;
            }
            double dist = Math.sqrt(distSq);
            float att = cinemaAttenuation(dist, maxDist);
            Location spatialPos = spatialPoint(viewer, origin, CINEMA_SPATIAL_CLAMP);
            float vol = compensatedVolume(att * 1.38f, Math.min(dist, CINEMA_SPATIAL_CLAMP));
            if (PackVisuals.enabled(viewer)) {
                viewer.playSound(spatialPos, SOUND_DEEP_RUMBLE, SoundCategory.MASTER, vol, clampedPitch);
            } else {
                viewer.playSound(spatialPos, Sound.ENTITY_RAVAGER_ROAR, SoundCategory.MASTER, vol * 0.80f, Math.max(0.35f, clampedPitch * 0.44f));
                viewer.playSound(spatialPos, Sound.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.MASTER, vol * 0.60f, Math.max(0.35f, clampedPitch * 0.48f));
                viewer.playSound(spatialPos, Sound.ENTITY_GENERIC_EXPLODE, SoundCategory.MASTER, vol * 0.68f, Math.max(0.35f, clampedPitch * 0.42f));
            }
        }
    }

    public void playCataclysmImpact(Location epicenter, double maxDist, boolean megaton) {
        if (epicenter == null || epicenter.getWorld() == null || maxDist <= 0.0) {
            return;
        }
        World world = epicenter.getWorld();
        double maxDistSq = maxDist * maxDist;
        for (Player viewer : world.getPlayers()) {
            double distSq = viewer.getLocation().distanceSquared(epicenter);
            if (distSq > maxDistSq) {
                continue;
            }
            double dist = Math.sqrt(distSq);
            long delayTicks = dist < 18.0 ? 0L : Math.min(180L, Math.max(2L, (long) (dist / 26.0)));
            Runnable deliver = () -> playCataclysmImpactForPlayer(viewer, epicenter, dist, maxDist, megaton ? 2.0f : 1.55f, megaton);
            if (delayTicks == 0L) {
                deliver.run();
            } else {
                Bukkit.getScheduler().runTaskLater(plugin, deliver, delayTicks);
            }
        }
    }

    public void playEmpBlast(Location origin, double radius) {
        if (origin == null || origin.getWorld() == null || radius <= 0.0) {
            return;
        }
        World world = origin.getWorld();
        double maxDistSq = radius * radius;
        for (Player viewer : world.getPlayers()) {
            double distSq = viewer.getLocation().distanceSquared(origin);
            if (distSq > maxDistSq) {
                continue;
            }
            double dist = Math.sqrt(distSq);
            float att = cinemaAttenuation(dist, radius);
            Location spatialPos = spatialPoint(viewer, origin, CINEMA_SPATIAL_CLAMP);
            float vol = compensatedVolume(att * 1.30f, Math.min(dist, CINEMA_SPATIAL_CLAMP));
            if (PackVisuals.enabled(viewer)) {
                viewer.playSound(spatialPos, SOUND_EMP, SoundCategory.MASTER, vol, 1.0f);
                viewer.playSound(spatialPos, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.MASTER, vol * 0.72f, 0.85f);
            } else {
                viewer.playSound(spatialPos, Sound.BLOCK_BEACON_DEACTIVATE, SoundCategory.MASTER, vol, 0.55f);
                viewer.playSound(spatialPos, Sound.BLOCK_RESPAWN_ANCHOR_DEPLETE, SoundCategory.MASTER, vol * 0.9f, 0.75f);
                viewer.playSound(spatialPos, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.MASTER, vol * 0.85f, 1.45f);
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (viewer.isOnline() && viewer.getWorld().equals(world)) {
                        Location p2 = spatialPoint(viewer, origin, CINEMA_SPATIAL_CLAMP);
                        viewer.playSound(p2, Sound.BLOCK_CONDUIT_DEACTIVATE, SoundCategory.MASTER, vol * 0.85f, 0.65f);
                    }
                }, 8L);
            }
        }
    }

    public void playCryoFreeze(Location origin, double radius) {
        if (origin == null || origin.getWorld() == null || radius <= 0.0) {
            return;
        }
        World world = origin.getWorld();
        double maxDistSq = radius * radius;
        for (Player viewer : world.getPlayers()) {
            double distSq = viewer.getLocation().distanceSquared(origin);
            if (distSq > maxDistSq) {
                continue;
            }
            double dist = Math.sqrt(distSq);
            float att = cinemaAttenuation(dist, radius);
            Location spatialPos = spatialPoint(viewer, origin, CINEMA_SPATIAL_CLAMP);
            float vol = compensatedVolume(att * 1.28f, Math.min(dist, CINEMA_SPATIAL_CLAMP));
            if (PackVisuals.enabled(viewer)) {
                viewer.playSound(spatialPos, SOUND_CRYO, SoundCategory.MASTER, vol, 1.0f);
            } else {
                viewer.playSound(spatialPos, Sound.BLOCK_GLASS_BREAK, SoundCategory.MASTER, vol, 0.58f);
                viewer.playSound(spatialPos, Sound.BLOCK_AMETHYST_CLUSTER_BREAK, SoundCategory.MASTER, vol * 1.1f, 0.72f);
                viewer.playSound(spatialPos, Sound.ENTITY_PLAYER_HURT_FREEZE, SoundCategory.MASTER, vol * 0.95f, 0.65f);
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (viewer.isOnline() && viewer.getWorld().equals(world)) {
                        Location p2 = spatialPoint(viewer, origin, CINEMA_SPATIAL_CLAMP);
                        viewer.playSound(p2, Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.MASTER, vol, 1.55f);
                        viewer.playSound(p2, Sound.ENTITY_BREEZE_IDLE_AIR, SoundCategory.MASTER, vol * 0.85f, 0.65f);
                    }
                }, 6L);
            }
        }
    }

    public void playForgeCraft(Location loc) {
        if (loc == null || loc.getWorld() == null) {
            return;
        }
        World world = loc.getWorld();
        double maxDistSq = 28.0 * 28.0;
        for (Player viewer : world.getPlayers()) {
            double distSq = viewer.getLocation().distanceSquared(loc);
            if (distSq > maxDistSq) {
                continue;
            }
            float att = cinemaAttenuation(Math.sqrt(distSq), 28.0);
            if (PackVisuals.enabled(viewer)) {
                viewer.playSound(loc, SOUND_FORGE, SoundCategory.MASTER, Math.max(0.35f, att * 1.15f), 1.0f);
            } else {
                float vol = Math.max(0.3f, att * 0.95f);
                viewer.playSound(loc, Sound.BLOCK_SMITHING_TABLE_USE, SoundCategory.BLOCKS, vol, 1.25f);
                viewer.playSound(loc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.BLOCKS, vol, 1.45f);
                viewer.playSound(loc, Sound.BLOCK_ENCHANTMENT_TABLE_USE, SoundCategory.BLOCKS, vol * 0.85f, 1.35f);
            }
        }
    }

    public void playForgeCraft(Player player) {
        if (player != null && player.isOnline()) {
            playForgeCraft(player.getLocation());
        }
    }

    public void playScannerPing(Player player, float pitch, float volume) {
        if (player == null || !player.isOnline()) {
            return;
        }
        float clampedPitch = Math.max(0.5f, Math.min(2.0f, Float.isFinite(pitch) ? pitch : 1.0f));
        float clampedVol = Math.max(0.05f, Math.min(1.5f, Float.isFinite(volume) ? volume : 0.75f));
        Location loc = player.getLocation();
        if (PackVisuals.enabled(player)) {
            player.playSound(loc, SOUND_SCANNER_PING, SoundCategory.MASTER, clampedVol, clampedPitch);
        } else {
            player.playSound(loc, Sound.BLOCK_NOTE_BLOCK_BIT, SoundCategory.MASTER, clampedVol * 0.85f, clampedPitch);
            player.playSound(loc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.MASTER, clampedVol * 0.45f, Math.min(2.0f, clampedPitch * 1.15f));
        }
    }

    public void playScannerPing(Player player, boolean discovered) {
        if (player == null || !player.isOnline()) {
            return;
        }
        Location loc = player.getLocation();
        if (PackVisuals.enabled(player)) {
            player.playSound(loc, SOUND_SCAN, SoundCategory.MASTER, discovered ? 1.1f : 0.9f, discovered ? 1.18f : 0.96f);
            if (discovered) {
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (player.isOnline()) {
                        player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.MASTER, 0.9f, 1.55f);
                    }
                }, 6L);
            }
        } else {
            player.playSound(loc, Sound.BLOCK_BEACON_POWER_SELECT, SoundCategory.MASTER, 0.85f, discovered ? 1.55f : 1.15f);
            player.playSound(loc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.MASTER, 0.9f, discovered ? 1.65f : 1.25f);
            if (discovered) {
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (player.isOnline()) {
                        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, SoundCategory.MASTER, 0.55f, 1.45f);
                    }
                }, 6L);
            }
        }
    }

    public void playLaserDrill(Location origin, double radius) {
        if (origin == null || origin.getWorld() == null || radius <= 0.0) {
            return;
        }
        World world = origin.getWorld();
        double maxDistSq = radius * radius;
        for (Player viewer : world.getPlayers()) {
            double distSq = viewer.getLocation().distanceSquared(origin);
            if (distSq > maxDistSq) {
                continue;
            }
            double dist = Math.sqrt(distSq);
            float att = cinemaAttenuation(dist, radius);
            Location spatialPos = spatialPoint(viewer, origin, CINEMA_SPATIAL_CLAMP);
            float vol = compensatedVolume(att * 1.20f, Math.min(dist, CINEMA_SPATIAL_CLAMP));
            if (PackVisuals.enabled(viewer)) {
                viewer.playSound(spatialPos, SOUND_DRILL, SoundCategory.MASTER, vol, 1.0f);
            } else {
                viewer.playSound(spatialPos, Sound.BLOCK_BEACON_AMBIENT, SoundCategory.BLOCKS, vol, 0.65f);
                viewer.playSound(spatialPos, Sound.BLOCK_BLASTFURNACE_FIRE_CRACKLE, SoundCategory.BLOCKS, vol * 1.1f, 0.72f);
                viewer.playSound(spatialPos, Sound.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.BLOCKS, vol * 0.45f, 0.52f);
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (viewer.isOnline() && viewer.getWorld().equals(world)) {
                        Location p2 = spatialPoint(viewer, origin, CINEMA_SPATIAL_CLAMP);
                        viewer.playSound(p2, Sound.BLOCK_DEEPSLATE_BREAK, SoundCategory.BLOCKS, vol, 0.65f);
                    }
                }, 12L);
            }
        }
    }

    public void playCatapultWarp(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        Location loc = player.getLocation();
        if (PackVisuals.enabled(player)) {
            player.playSound(loc, SOUND_CATAPULT, SoundCategory.MASTER, 1.1f, 1.0f);
        } else {
            player.playSound(loc, Sound.ENTITY_BREEZE_WIND_BURST, SoundCategory.MASTER, 1.0f, 1.25f);
            player.playSound(loc, Sound.ENTITY_ENDER_EYE_DEATH, SoundCategory.MASTER, 0.85f, 1.45f);
            player.playSound(loc, Sound.ITEM_TRIDENT_RIPTIDE_2, SoundCategory.MASTER, 0.65f, 1.35f);
        }
    }

    public void playCatapultWarp(Location origin, double radius) {
        if (origin == null || origin.getWorld() == null || radius <= 0.0) {
            return;
        }
        World world = origin.getWorld();
        double maxDistSq = radius * radius;
        for (Player viewer : world.getPlayers()) {
            double distSq = viewer.getLocation().distanceSquared(origin);
            if (distSq > maxDistSq) {
                continue;
            }
            double dist = Math.sqrt(distSq);
            float att = cinemaAttenuation(dist, radius);
            Location spatialPos = spatialPoint(viewer, origin, CINEMA_SPATIAL_CLAMP);
            float vol = compensatedVolume(att * 1.12f, Math.min(dist, CINEMA_SPATIAL_CLAMP));
            if (PackVisuals.enabled(viewer)) {
                viewer.playSound(spatialPos, SOUND_CATAPULT, SoundCategory.MASTER, vol, 1.0f);
            } else {
                viewer.playSound(spatialPos, Sound.ENTITY_BREEZE_WIND_BURST, SoundCategory.MASTER, vol, 1.25f);
                viewer.playSound(spatialPos, Sound.ENTITY_ENDER_EYE_DEATH, SoundCategory.MASTER, vol * 0.85f, 1.45f);
                viewer.playSound(spatialPos, Sound.ITEM_TRIDENT_RIPTIDE_2, SoundCategory.MASTER, vol * 0.6f, 1.35f);
            }
        }
    }

    public void playMonolithChord(Location origin, double radius) {
        playMonolithChord(origin, radius, 1.0f);
    }

    public void playMonolithChord(Location origin, double radius, float pitch) {
        if (origin == null || origin.getWorld() == null || radius <= 0.0) {
            return;
        }
        float clampedPitch = Math.max(0.5f, Math.min(2.0f, Float.isFinite(pitch) ? pitch : 1.0f));
        World world = origin.getWorld();
        double maxDistSq = radius * radius;
        for (Player viewer : world.getPlayers()) {
            double distSq = viewer.getLocation().distanceSquared(origin);
            if (distSq > maxDistSq) {
                continue;
            }
            double dist = Math.sqrt(distSq);
            float att = cinemaAttenuation(dist, radius);
            Location spatialPos = spatialPoint(viewer, origin, CINEMA_SPATIAL_CLAMP);
            float vol = compensatedVolume(att * 1.15f, Math.min(dist, CINEMA_SPATIAL_CLAMP));
            if (PackVisuals.enabled(viewer)) {
                viewer.playSound(spatialPos, SOUND_MONOLITH, SoundCategory.MASTER, vol, clampedPitch);
            } else {
                viewer.playSound(spatialPos, Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.MASTER, vol, clampedPitch);
                viewer.playSound(spatialPos, Sound.BLOCK_BEACON_POWER_SELECT, SoundCategory.MASTER, vol * 0.85f, Math.min(2.0f, clampedPitch * 0.92f));
                viewer.playSound(spatialPos, Sound.BLOCK_NOTE_BLOCK_CHIME, SoundCategory.MASTER, vol * 0.9f, Math.min(2.0f, clampedPitch * 1.08f));
            }
        }
    }

    public void playBoom(Location epicenter, double maxRadius) {
        playBoom(epicenter, maxRadius, 1.0f);
    }

    public void playBoom(Location epicenter, double maxRadius, float intensity) {
        if (epicenter == null || epicenter.getWorld() == null || maxRadius <= 0.0) {
            return;
        }
        World world = epicenter.getWorld();
        double maxDistSq = maxRadius * maxRadius;
        float clampedIntensity = Math.max(0.35f, Math.min(2.2f, intensity));

        for (Player viewer : world.getPlayers()) {
            double distSq = viewer.getLocation().distanceSquared(epicenter);
            if (distSq > maxDistSq) {
                continue;
            }
            double dist = Math.sqrt(distSq);
            long delayTicks = dist < 18.0
                    ? 0L
                    : Math.min(120L, Math.max(1L, Math.round((dist / SPEED_OF_SOUND_MPS) * 20.0)));
            float att = cinemaAttenuation(dist, maxRadius);
            float pitchDrop = (float) Math.max(0.64, 1.04 - (dist / Math.max(120.0, maxRadius)) * 0.38);

            Runnable deliver = () -> {
                if (!viewer.isOnline() || !viewer.getWorld().equals(world)) {
                    return;
                }
                Location spatialPos = spatialPoint(viewer, epicenter, CINEMA_SPATIAL_CLAMP);
                float vol = compensatedVolume(att * 1.25f * Math.min(1.5f, clampedIntensity), Math.min(dist, CINEMA_SPATIAL_CLAMP));
                if (PackVisuals.enabled(viewer)) {
                    viewer.playSound(spatialPos, SOUND_BOOM, SoundCategory.MASTER, vol, pitchDrop);
                    if (dist < 110.0) {
                        viewer.playSound(spatialPos, Sound.ENTITY_GENERIC_EXPLODE, SoundCategory.MASTER, vol * 0.55f, 0.46f);
                    }
                } else {
                    viewer.playSound(spatialPos, Sound.ENTITY_GENERIC_EXPLODE, SoundCategory.MASTER, vol, Math.max(0.42f, pitchDrop * 0.62f));
                    viewer.playSound(spatialPos, Sound.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.MASTER, vol * 0.68f, Math.max(0.5f, pitchDrop * 0.72f));
                    viewer.playSound(spatialPos, Sound.ITEM_TRIDENT_THUNDER, SoundCategory.MASTER, vol * 0.78f, Math.max(0.48f, pitchDrop * 0.68f));
                }
            };

            if (delayTicks == 0L) {
                deliver.run();
            } else {
                Bukkit.getScheduler().runTaskLater(plugin, deliver, delayTicks);
            }
        }
    }

    public void playNuclearInitialDetonation(Location epicenter, boolean tsar) {
        if (epicenter == null || epicenter.getWorld() == null) {
            return;
        }
        World world = epicenter.getWorld();
        double maxRadius = tsar ? 420.0 : 280.0;
        double maxDistSq = maxRadius * maxRadius;

        for (Player viewer : world.getPlayers()) {
            if (viewer == null || !viewer.isOnline() || viewer.isDead()) {
                continue;
            }
            double distSq = viewer.getLocation().distanceSquared(epicenter);
            if (distSq > maxDistSq) {
                continue;
            }
            double dist = Math.sqrt(distSq);
            float att = cinemaAttenuation(dist, maxRadius);
            double clampedDist = Math.min(dist, CINEMA_SPATIAL_CLAMP);
            Location spatialPos = spatialPoint(viewer, epicenter, CINEMA_SPATIAL_CLAMP);
            float vol = compensatedVolume(att * (tsar ? 1.85f : 1.48f), clampedDist);

            if (PackVisuals.enabled(viewer)) {
                viewer.playSound(spatialPos, SOUND_BOOM, SoundCategory.MASTER, vol, tsar ? 0.62f : 0.80f);
                viewer.playSound(spatialPos, SOUND_DEEP_RUMBLE, SoundCategory.MASTER, vol, tsar ? 0.54f : 0.74f);
                viewer.playSound(spatialPos, SOUND_SONIC_BOOM, SoundCategory.MASTER, vol * 0.82f, tsar ? 0.64f : 0.82f);
            } else {
                viewer.playSound(spatialPos, Sound.ENTITY_GENERIC_EXPLODE, SoundCategory.MASTER, vol, tsar ? 0.40f : 0.50f);
                viewer.playSound(spatialPos, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.MASTER, vol * 0.92f, tsar ? 0.46f : 0.60f);
            }
            viewer.playSound(spatialPos, Sound.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.MASTER, vol * (tsar ? 0.82f : 0.64f), tsar ? 0.44f : 0.56f);
            viewer.playSound(spatialPos, Sound.ENTITY_WITHER_SPAWN, SoundCategory.MASTER, vol * (tsar ? 0.48f : 0.34f), tsar ? 0.42f : 0.54f);
            if (tsar) {
                viewer.playSound(spatialPos, Sound.ENTITY_ENDER_DRAGON_DEATH, SoundCategory.MASTER, vol * 0.44f, 0.40f);
            }
        }
    }

    public void playNuclearShockFrontAndEchoesForPlayer(
            Player viewer,
            Location epicenter,
            double dist,
            double maxRadius,
            boolean tsar
    ) {
        if (viewer == null || !viewer.isOnline() || epicenter == null || epicenter.getWorld() == null
                || !viewer.getWorld().equals(epicenter.getWorld())) {
            return;
        }
        World world = epicenter.getWorld();
        float att = cinemaAttenuation(dist, maxRadius);
        float pitchDrop = (float) Math.max(0.50, 1.02 - (dist / Math.max(150.0, maxRadius)) * 0.44);
        double clampedDist = Math.min(dist, CINEMA_SPATIAL_CLAMP);
        Location spatialPos = spatialPoint(viewer, epicenter, CINEMA_SPATIAL_CLAMP);
        float vol = compensatedVolume(att * (tsar ? 1.80f : 1.48f), clampedDist);

        if (PackVisuals.enabled(viewer)) {
            viewer.playSound(spatialPos, SOUND_BOOM, SoundCategory.MASTER, vol, Math.max(0.50f, pitchDrop * (tsar ? 0.78f : 0.92f)));
            viewer.playSound(spatialPos, SOUND_DEEP_RUMBLE, SoundCategory.MASTER, vol, Math.max(0.46f, pitchDrop * (tsar ? 0.66f : 0.82f)));
            if (dist < (tsar ? 190.0 : 125.0)) {
                viewer.playSound(spatialPos, SOUND_SONIC_BOOM, SoundCategory.MASTER, vol * 0.74f, tsar ? 0.62f : 0.74f);
            }
        } else {
            viewer.playSound(spatialPos, Sound.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.MASTER, vol * 0.88f, Math.max(0.42f, pitchDrop * 0.62f));
            viewer.playSound(spatialPos, Sound.ENTITY_RAVAGER_ROAR, SoundCategory.MASTER, vol * 0.68f, 0.40f);
        }
        viewer.playSound(spatialPos, Sound.ENTITY_GENERIC_EXPLODE, SoundCategory.MASTER, vol * 0.76f, tsar ? 0.38f : 0.46f);
        viewer.playSound(spatialPos, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.MASTER, vol * 0.86f, tsar ? 0.48f : 0.60f);

        double ringCutoff = tsar ? 92.0 : 60.0;
        if (dist < ringCutoff) {
            viewer.playSound(viewer.getLocation(), Sound.BLOCK_BEACON_AMBIENT, SoundCategory.MASTER,
                    Math.max(0.20f, (float) (1.0 - dist / ringCutoff) * 0.54f), 1.95f);
        }

        long[] echoDelays = tsar ? new long[]{22L, 52L, 90L} : new long[]{14L, 36L};
        float[] echoScales = tsar ? new float[]{0.80f, 0.62f, 0.44f} : new float[]{0.72f, 0.48f};
        float[] echoPitches = tsar ? new float[]{0.60f, 0.50f, 0.42f} : new float[]{0.66f, 0.52f};

        for (int i = 0; i < echoDelays.length; i++) {
            final int idx = i;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!viewer.isOnline() || viewer.isDead() || !viewer.getWorld().equals(world)) {
                    return;
                }
                Location echoPos = spatialPoint(viewer, epicenter, CINEMA_SPATIAL_CLAMP);
                float eVol = Math.max(0.20f, vol * echoScales[idx]);
                float ePitch = echoPitches[idx];
                if (PackVisuals.enabled(viewer)) {
                    viewer.playSound(echoPos, SOUND_DEEP_RUMBLE, SoundCategory.MASTER, eVol, ePitch);
                    if (tsar && idx == 0) {
                        viewer.playSound(echoPos, SOUND_BOOM, SoundCategory.MASTER, eVol * 0.78f, 0.58f);
                    }
                }
                viewer.playSound(echoPos, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.MASTER, eVol * 0.72f, ePitch);
                if (tsar && idx == 1) {
                    viewer.playSound(echoPos, Sound.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.MASTER, eVol * 0.52f, 0.44f);
                }
            }, echoDelays[idx]);
        }
    }

    public void playShockwaveArrivalForPlayer(
            Player viewer,
            Location epicenter,
            double dist,
            double maxRadius,
            float intensity
    ) {
        playCataclysmImpactForPlayer(viewer, epicenter, dist, maxRadius, intensity, intensity >= 1.85f);
    }

    public void playCataclysmImpactForPlayer(
            Player viewer,
            Location epicenter,
            double dist,
            double maxRadius,
            float intensity,
            boolean megaton
    ) {
        if (viewer == null || !viewer.isOnline() || epicenter == null || epicenter.getWorld() == null
                || !viewer.getWorld().equals(epicenter.getWorld())) {
            return;
        }
        World world = epicenter.getWorld();
        float clampedIntensity = Math.max(0.40f, Math.min(2.2f, intensity));
        float att = cinemaAttenuation(dist, maxRadius);
        float pitchDrop = (float) Math.max(0.58, 1.04 - (dist / Math.max(120.0, maxRadius)) * 0.42);
        double clampedDist = Math.min(dist, CINEMA_SPATIAL_CLAMP);
        Location spatialPos = spatialPoint(viewer, epicenter, CINEMA_SPATIAL_CLAMP);
        float vol = compensatedVolume(att * (megaton ? 1.55f : 1.32f) * Math.min(1.35f, clampedIntensity * 0.75f + 0.35f), clampedDist);
        float rumblePitch = megaton ? 0.68f : (clampedIntensity >= 1.55f ? 0.82f : 0.95f);

        if (PackVisuals.enabled(viewer)) {
            viewer.playSound(spatialPos, SOUND_BOOM, SoundCategory.MASTER, vol, pitchDrop);
            if (megaton || clampedIntensity >= 1.15f) {
                viewer.playSound(spatialPos, SOUND_DEEP_RUMBLE, SoundCategory.MASTER, vol, Math.max(0.52f, rumblePitch * pitchDrop));
            }
            viewer.playSound(spatialPos, Sound.ENTITY_GENERIC_EXPLODE, SoundCategory.MASTER, vol * 0.62f, megaton ? 0.40f : 0.46f);
            viewer.playSound(spatialPos, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.MASTER, vol * 0.70f, megaton ? 0.54f : 0.68f);
            if (dist < 110.0) {
                viewer.playSound(spatialPos, SOUND_SONIC_BOOM, SoundCategory.MASTER, vol * 0.62f, 0.72f);
            }
        } else {
            viewer.playSound(spatialPos, Sound.ENTITY_GENERIC_EXPLODE, SoundCategory.MASTER, vol, Math.max(0.38f, pitchDrop * 0.58f));
            viewer.playSound(spatialPos, Sound.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.MASTER, vol * 0.78f, Math.max(0.44f, pitchDrop * 0.68f));
            viewer.playSound(spatialPos, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.MASTER, vol * 0.85f, megaton ? 0.52f : 0.66f);
            viewer.playSound(spatialPos, Sound.ENTITY_RAVAGER_ROAR, SoundCategory.MASTER, vol * 0.62f, 0.42f);
        }

        if (megaton || clampedIntensity >= 1.30f) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!viewer.isOnline() || !viewer.getWorld().equals(world)) {
                    return;
                }
                Location echoPos = spatialPoint(viewer, epicenter, CINEMA_SPATIAL_CLAMP);
                float echoVol = Math.max(0.22f, vol * 0.72f);
                if (PackVisuals.enabled(viewer)) {
                    viewer.playSound(echoPos, SOUND_DEEP_RUMBLE, SoundCategory.MASTER, echoVol, megaton ? 0.56f : 0.70f);
                }
                viewer.playSound(echoPos, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.MASTER, echoVol * 0.62f, 0.48f);
            }, 16L);
        }

        if (dist < 56.0 && clampedIntensity >= 1.0f) {
            viewer.playSound(viewer.getLocation(), Sound.BLOCK_BEACON_AMBIENT, SoundCategory.MASTER,
                    Math.max(0.18f, (float) (1.0 - dist / 56.0) * 0.50f), 1.95f);
        }
    }

    public void playRcsPuff(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        Location loc = player.getLocation();
        World world = loc.getWorld();
        if (world == null) {
            return;
        }
        world.playSound(loc, Sound.ENTITY_BREEZE_WIND_BURST, SoundCategory.PLAYERS, 0.55f, 1.55f);
        world.playSound(loc, Sound.BLOCK_FIRE_EXTINGUISH, SoundCategory.PLAYERS, 0.25f, 1.85f);
    }

    public void playDocking(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        Location loc = player.getLocation();
        if (PackVisuals.enabled(player)) {
            player.playSound(loc, SOUND_STAGE, SoundCategory.MASTER, 0.75f, 1.15f);
        }
        player.playSound(loc, Sound.BLOCK_BEACON_ACTIVATE, SoundCategory.MASTER, 0.8f, 1.15f);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                player.playSound(player.getLocation(), Sound.BLOCK_CONDUIT_ACTIVATE, SoundCategory.MASTER, 0.7f, 1.3f);
            }
        }, 12L);
    }

    public void playMeteorChime(Location loc) {
        if (loc == null || loc.getWorld() == null) {
            return;
        }
        loc.getWorld().playSound(loc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.BLOCKS, 1.2f, 1.35f);
        loc.getWorld().playSound(loc, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.PLAYERS, 0.8f, 1.45f);
    }

    public void playCountdownTick(Location origin, double radius, int secondsLeft) {
        if (origin == null || origin.getWorld() == null || radius <= 0.0) {
            return;
        }
        boolean finalThree = secondsLeft <= 3;
        float pitch = finalThree ? 1.55f : 1.05f;
        double maxDistSq = radius * radius;
        for (Player viewer : origin.getWorld().getPlayers()) {
            double distSq = viewer.getLocation().distanceSquared(origin);
            if (distSq > maxDistSq) {
                continue;
            }
            double dist = Math.sqrt(distSq);
            float att = cinemaAttenuation(dist, radius);
            Location p = spatialPoint(viewer, origin, CINEMA_SPATIAL_CLAMP);
            viewer.playSound(p, Sound.BLOCK_NOTE_BLOCK_PLING, SoundCategory.MASTER,
                    compensatedVolume(att * 0.92f, Math.min(dist, CINEMA_SPATIAL_CLAMP)), pitch);
        }
    }

    public void playUiClick(Player player) {
        if (player != null && player.isOnline()) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, SoundCategory.MASTER, 0.7f, 1.15f);
        }
    }

    public void playUiSuccess(Player player) {
        if (player != null && player.isOnline()) {
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.MASTER, 0.75f, 1.25f);
        }
    }

    public void playUiError(Player player) {
        if (player != null && player.isOnline()) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, SoundCategory.MASTER, 0.8f, 0.65f);
        }
    }

    private static float cinemaAttenuation(double dist, double maxRadius) {
        if (maxRadius <= 0.0) {
            return 1.0f;
        }
        double plateau = maxRadius * 0.40;
        if (dist <= plateau) {
            return 1.0f;
        }
        double norm = Math.max(0.0, Math.min(1.0, (dist - plateau) / Math.max(1.0, maxRadius - plateau)));
        return (float) (1.0 - 0.82 * Math.pow(norm, 0.88));
    }

    private static float compensatedVolume(float desiredGain, double clampedSpatialDist) {
        float openAlFactor = (float) Math.max(0.55, 1.0 - (clampedSpatialDist / 16.0));
        float adjusted = desiredGain / openAlFactor;
        return Math.max(0.18f, Math.min(2.4f, adjusted));
    }

    private static Location spatialPoint(Player viewer, Location source, double maxClampedDist) {
        Location eye = viewer.getEyeLocation();
        Vector delta = source.toVector().subtract(eye.toVector());
        double len = delta.length();
        if (len <= maxClampedDist || len < 0.001) {
            return source;
        }
        return eye.clone().add(delta.normalize().multiply(maxClampedDist));
    }
}
