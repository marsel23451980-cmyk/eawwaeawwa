package me.pafias.pffa.animations;

import me.pafias.pffa.animations.AnimationContext.Cube;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.data.BlockData;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.logging.Logger;

/**
 * Menu page 2: "crazy" kill animations made of BLOCKS (BlockDisplay entities) and sounds. No particles at all.
 * <p>
 * Every block is created through {@link AnimationContext#cube} and is removed by the {@link AnimationManager}
 * when the animation ends / is stopped / is deleted / the plugin is disabled. One animation never has more than
 * {@link AnimationContext#MAX_CUBES} blocks alive.
 * <p>
 * Tips for writing your own: spawn a block, then call {@code cube.to(x, y, z, size, rotation, ticks)} - the client
 * smoothly moves / scales / rotates it over {@code ticks}. Use {@code c.state(key, init)} to remember things between ticks.
 * Only for players with {@code ffa.animations.blocks} (default: operators).
 */
final class BlockAnimations {

    private static final double TAU = AnimationContext.TAU;

    private static final Material[] RAINBOW = {
            Material.RED_CONCRETE, Material.ORANGE_CONCRETE, Material.YELLOW_CONCRETE, Material.LIME_CONCRETE,
            Material.CYAN_CONCRETE, Material.LIGHT_BLUE_CONCRETE, Material.BLUE_CONCRETE, Material.PURPLE_CONCRETE,
            Material.MAGENTA_CONCRETE, Material.PINK_CONCRETE
    };

    private BlockAnimations() {
    }

    static List<KillAnimation> createAll(Logger logger) {
        final List<KillAnimation> list = new ArrayList<>();
        add(list, logger, "pillars", BlockAnimations::pillars);
        add(list, logger, "rubik", BlockAnimations::rubik);
        add(list, logger, "blocktornado", BlockAnimations::blockTornado);
        add(list, logger, "singularity", BlockAnimations::singularity);
        add(list, logger, "debris", BlockAnimations::debris);
        add(list, logger, "blockmeteor", BlockAnimations::blockMeteor);
        add(list, logger, "blockskull", BlockAnimations::blockSkull);
        add(list, logger, "blockheart", BlockAnimations::blockHeart);
        add(list, logger, "tntrain", BlockAnimations::tntRain);
        add(list, logger, "equalizer", BlockAnimations::equalizer);
        add(list, logger, "jenga", BlockAnimations::jenga);
        add(list, logger, "dna", BlockAnimations::dna);
        add(list, logger, "divine", BlockAnimations::divine);
        add(list, logger, "crewmate", BlockAnimations::crewmate);
        add(list, logger, "ow", BlockAnimations::ow);
        return list;
    }

    // ------------------------------------------------------------------ helpers

    private static void add(List<KillAnimation> list, Logger logger, String name, Supplier<KillAnimation> factory) {
        try {
            list.add(factory.get());
        } catch (Throwable ex) {
            logger.warning("[Animations] Block animation '" + name + "' is not available on this server version: " + ex);
        }
    }

    private static KillAnimation make(String id, String name, Material icon, String description, int ticks, KillAnimation.Frame frame) {
        return new KillAnimation(KillAnimation.Category.BLOCKS, id, name, icon, description, ticks, frame);
    }

    private static BlockData bd(Material material) {
        return material.createBlockData();
    }

    private static BlockData rainbow(int index) {
        return RAINBOW[Math.floorMod(index, RAINBOW.length)].createBlockData();
    }

    private static Quaternionf rotY(double angle) {
        return new Quaternionf().rotateY((float) angle);
    }

    private static Quaternionf axis(double angle, double x, double y, double z) {
        return new Quaternionf().rotationAxis((float) angle, (float) x, (float) y, (float) z);
    }

    private static Quaternionf euler(double x, double y, double z) {
        return new Quaternionf().rotateXYZ((float) x, (float) y, (float) z);
    }

    /** Random unit vector (uses the animation's own random generator). */
    private static Vector3f randomDirection(AnimationContext c) {
        final double u = c.rnd() * 2 - 1;
        final double a = c.rnd() * TAU;
        final double r = Math.sqrt(Math.max(0, 1 - u * u));
        return new Vector3f((float) (Math.cos(a) * r), (float) u, (float) (Math.sin(a) * r));
    }

    /** A block flying along a parabola; lands on the ground and stays there. */
    private static final class Shard {
        double x, y, z, vx, vy, vz, size;
        boolean landed;
        Cube cube;

        /** @return true in the tick the shard lands */
        boolean step(int tick, int index) {
            if (landed || cube == null) return false;
            x += vx;
            y += vy;
            z += vz;
            vy -= 0.07;
            vx *= 0.985;
            vz *= 0.985;
            final boolean hit = vy < 0 && y <= size / 2;
            if (hit) {
                y = size / 2;
                landed = true;
            }
            cube.to(x, y, z, size, euler(tick * 0.3 + index, tick * 0.2, index * 0.7), hit ? 3 : 2);
            return hit;
        }
    }

    // ------------------------------------------------------------------ 1. pillars

    private static KillAnimation pillars() {
        final int n = 12;
        return make("pillars", "&5&lPillars of the Abyss", Material.CRYING_OBSIDIAN,
                "Pillars grow out of the ground, lightning strikes the centre, then everything collapses.", 56, (c, t) -> {
            final Cube[] p = c.state("p", () -> new Cube[n]);
            final Cube[] mid = c.state("mid", () -> new Cube[1]);
            final double[] h = c.state("h", () -> new double[n]);

            if (t < n) { // the pillars erupt one after another
                final double a = TAU * t / n;
                final double x = Math.cos(a) * 2.4, z = Math.sin(a) * 2.4;
                h[t] = 2.6 + c.noise(t, 1) * 2.4;
                p[t] = c.cube(bd(t % 2 == 0 ? Material.OBSIDIAN : Material.CRYING_OBSIDIAN), x, 0.05, z, 0.1);
                p[t].to(x, h[t] / 2, z, 0.8, h[t], 0.8, rotY(a), 5);
                c.sound(Sound.BLOCK_STONE_BREAK, 0.8f, 0.5f + t * 0.04f);
            }
            if (t == 14) {
                mid[0] = c.cube(bd(Material.AMETHYST_BLOCK), 0, 0.05, 0, 0.1);
                mid[0].to(0, 4.5, 0, 1.2, 9, 1.2, null, 4);
                c.world().strikeLightningEffect(c.location());
                c.sound(Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 1f, 0.8f);
            }
            if (t == 18 && mid[0] != null) mid[0].block(bd(Material.SEA_LANTERN));
            if (t == 30) { // every pillar bows outwards
                c.sound(Sound.BLOCK_ANVIL_LAND, 0.8f, 0.5f);
                final double theta = Math.toRadians(80);
                for (int i = 0; i < n; i++) {
                    if (p[i] == null) continue;
                    final double a = TAU * i / n;
                    final double ox = Math.cos(a), oz = Math.sin(a);
                    final Quaternionf q = axis(theta, oz, 0, -ox).mul(rotY(a));
                    p[i].to(ox * 2.4 + ox * Math.sin(theta) * h[i] / 2, Math.cos(theta) * h[i] / 2 + 0.2,
                            oz * 2.4 + oz * Math.sin(theta) * h[i] / 2, 0.8, h[i], 0.8, q, 8);
                }
            }
            if (t == 42) {
                c.sound(Sound.ENTITY_GENERIC_EXPLODE, 0.7f, 0.6f);
                for (int i = 0; i < n; i++) if (p[i] != null) p[i].size(0.02, 10);
                if (mid[0] != null) mid[0].to(0, 0.05, 0, 1.2, 0.02, 1.2, null, 8);
            }
        });
    }

    // ------------------------------------------------------------------ 2. rubik

    private static KillAnimation rubik() {
        final Material[] faces = {Material.RED_CONCRETE, Material.ORANGE_CONCRETE, Material.YELLOW_CONCRETE,
                Material.WHITE_CONCRETE, Material.LIME_CONCRETE, Material.BLUE_CONCRETE};
        final double sp = 0.64, size = 0.6, cy = 1.7;
        // axis (0 x, 1 y, 2 z), layer (-1..1), direction, start tick
        final int[][] moves = {{1, 1, 1, 14}, {0, -1, 1, 22}, {2, 0, -1, 30}, {1, -1, -1, 38}};
        return make("rubik", "&e&lRubik's Cube", Material.YELLOW_CONCRETE,
                "A giant Rubik's cube assembles, turns its layers and explodes.", 58, (c, t) -> {
            final Cube[] cs = c.state("cs", () -> new Cube[27]);
            final Vector3f[] pos = c.state("pos", () -> new Vector3f[27]);
            final Vector3f[] startPos = c.state("sp", () -> new Vector3f[27]);
            final Quaternionf[] ori = c.state("ori", () -> new Quaternionf[27]);
            final Quaternionf[] startOri = c.state("so", () -> new Quaternionf[27]);

            if (t == 0) {
                int i = 0;
                for (int x = -1; x <= 1; x++) {
                    for (int y = -1; y <= 1; y++) {
                        for (int z = -1; z <= 1; z++) {
                            pos[i] = new Vector3f((float) (x * sp), (float) (y * sp), (float) (z * sp));
                            ori[i] = new Quaternionf();
                            cs[i] = c.cube(bd(faces[(int) (c.noise(i, 3) * faces.length)]), 0, 0.3, 0, 0.1);
                            cs[i].to(pos[i].x, cy + pos[i].y, pos[i].z, size, null, 10);
                            i++;
                        }
                    }
                }
                c.sound(Sound.BLOCK_BEACON_ACTIVATE, 0.7f, 1.5f);
            }

            for (int[] move : moves) {
                final int start = move[3];
                if (t < start || t >= start + 6 || (t - start) % 2 != 0) continue;
                if (t == start) {
                    c.sound(Sound.BLOCK_IRON_TRAPDOOR_OPEN, 1f, 0.7f);
                    for (int i = 0; i < 27; i++) {
                        startPos[i] = new Vector3f(pos[i]);
                        startOri[i] = new Quaternionf(ori[i]);
                    }
                }
                final int step = (t - start) / 2 + 1; // 1..3 (30 degrees each)
                final double angle = move[2] * Math.PI / 2 * step / 3;
                final Quaternionf q = move[0] == 0 ? axis(angle, 1, 0, 0) : move[0] == 1 ? axis(angle, 0, 1, 0) : axis(angle, 0, 0, 1);
                for (int i = 0; i < 27; i++) {
                    final float coord = move[0] == 0 ? startPos[i].x : move[0] == 1 ? startPos[i].y : startPos[i].z;
                    if (Math.round(coord / sp) != move[1]) continue;
                    final Vector3f np = q.transform(new Vector3f(startPos[i]));
                    final Quaternionf no = new Quaternionf(q).mul(startOri[i]);
                    cs[i].to(np.x, cy + np.y, np.z, size, no, 2);
                    if (step == 3) { // keep the grid exact
                        pos[i].set((float) (Math.round(np.x / sp) * sp), (float) (Math.round(np.y / sp) * sp), (float) (Math.round(np.z / sp) * sp));
                        ori[i] = no;
                    }
                }
            }

            if (t == 48) {
                c.sound(Sound.ENTITY_GENERIC_EXPLODE, 1f, 1.1f);
                c.sound(Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1f, 0.8f);
                for (int i = 0; i < 27; i++) {
                    final Vector3f d = new Vector3f(pos[i]);
                    if (d.lengthSquared() < 1.0E-4f) d.set(0, 1, 0);
                    d.normalize();
                    cs[i].to(d.x * 4.5, cy + d.y * 3.5 + 0.5, d.z * 4.5, 0.15,
                            euler(c.rnd() * TAU, c.rnd() * TAU, c.rnd() * TAU), 10);
                }
            }
        });
    }

    // ------------------------------------------------------------------ 3. block tornado

    private static KillAnimation blockTornado() {
        final int n = 44, life = 30;
        final Material[] debris = {Material.DIRT, Material.GRAVEL, Material.COBBLESTONE, Material.OAK_PLANKS,
                Material.HAY_BLOCK, Material.MOSSY_COBBLESTONE, Material.STONE};
        return make("blocktornado", "&7&lBlock Tornado", Material.HAY_BLOCK,
                "A whirl of dirt blocks rises above the place of the kill.", 54, (c, t) -> {
            final Cube[] cs = c.state("cs", () -> new Cube[n]);
            final int[] born = c.state("born", () -> new int[n]);

            if (t == 0) c.sound(Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.4f, 0.6f);
            if (t % 5 == 0 && t < 50) c.sound(Sound.ENTITY_PHANTOM_FLAP, 0.7f, 0.6f);

            for (int k = 0; k < 2; k++) { // two new blocks every tick
                final int i = t * 2 + k;
                if (i >= n) continue;
                final BlockData data = i % 8 == 0 ? c.groundBlock() : bd(debris[i % debris.length]);
                cs[i] = c.cube(data, 0.4, 0.15, 0, 0.3);
                born[i] = t;
            }

            for (int i = 0; i < n; i++) {
                if (cs[i] == null) continue;
                final int age = t - born[i];
                if (age > life) continue;
                if (age == life) {
                    cs[i].size(0.02, 3);
                    continue;
                }
                final double f = age / (double) life;
                final double y = 0.2 + f * 5.5;
                final double r = 0.3 + f * (1.4 + c.noise(i, 5) * 1.2);
                final double a = c.noise(i, 6) * TAU + age * 0.5 + f * 2;
                final double size = (0.3 + c.noise(i, 7) * 0.35) * (1 - Math.pow(f, 4) * 0.5);
                cs[i].to(Math.cos(a) * r, y, Math.sin(a) * r, size, euler(age * 0.4 + i, age * 0.3, age * 0.2), 2);
            }
        });
    }

    // ------------------------------------------------------------------ 4. singularity

    private static KillAnimation singularity() {
        final int n = 48;
        final double cy = 1.5;
        final Material[] mats = {Material.END_STONE, Material.PURPUR_BLOCK, Material.CRYING_OBSIDIAN,
                Material.AMETHYST_BLOCK, Material.OBSIDIAN, Material.MAGENTA_CONCRETE};
        return make("singularity", "&5&lSingularity", Material.END_CRYSTAL,
                "Blocks orbit a dark core, collapse and blow apart.", 58, (c, t) -> {
            final Cube[] cs = c.state("cs", () -> new Cube[n]);
            final Cube[] core = c.state("core", () -> new Cube[1]);
            final double[] r0 = c.state("r0", () -> new double[n]);
            final double[] a0 = c.state("a0", () -> new double[n]);
            final double[] spd = c.state("spd", () -> new double[n]);
            final Quaternionf[] tilt = c.state("tilt", () -> new Quaternionf[n]);

            if (t == 0) {
                core[0] = c.cube(bd(Material.OBSIDIAN), 0, cy, 0, 0.1);
                core[0].to(0, cy, 0, 0.9, euler(0.5, 0.5, 0), 8);
                for (int i = 0; i < n; i++) {
                    r0[i] = 1.4 + c.rnd() * 2.2;
                    a0[i] = c.rnd() * TAU;
                    spd[i] = 0.16 + c.rnd() * 0.2;
                    tilt[i] = euler(c.rnd() * TAU, c.rnd() * TAU, c.rnd() * TAU);
                    final Vector3f v = new Vector3f((float) (Math.cos(a0[i]) * r0[i]), 0, (float) (Math.sin(a0[i]) * r0[i]));
                    tilt[i].transform(v);
                    cs[i] = c.cube(bd(mats[i % mats.length]), v.x, cy + v.y, v.z, 0.05);
                }
                c.sound(Sound.BLOCK_BEACON_ACTIVATE, 0.8f, 0.6f);
            }
            if (t == 30) {
                core[0].to(0, cy, 0, 1.3, euler(1, 1, 0.5), 8);
                c.sound(Sound.BLOCK_PORTAL_AMBIENT, 0.6f, 1f);
            }
            if (t == 40) core[0].to(0, cy, 0, 0.5, euler(2, 2, 1), 4);

            if (t < 44 && t % 2 == 0) {
                final double k = t < 28 ? 1 - t * 0.004 : Math.max(0, 0.89 * (1 - (t - 28) / 14.0));
                for (int i = 0; i < n; i++) {
                    final double ang = a0[i] + t * spd[i] * (1 + (t >= 28 ? (t - 28) * 0.12 : 0));
                    final Vector3f v = new Vector3f((float) (Math.cos(ang) * r0[i] * k), 0, (float) (Math.sin(ang) * r0[i] * k));
                    tilt[i].transform(v);
                    final double size = t >= 34 ? Math.max(0.03, 0.3 * (1 - (t - 34) / 10.0)) : 0.3;
                    cs[i].to(v.x, cy + v.y, v.z, size, euler(t * 0.2 + i, t * 0.15, i), 2);
                }
            }

            if (t == 44) {
                core[0].block(bd(Material.WHITE_CONCRETE));
                core[0].to(0, cy, 0, 4.0, null, 3);
                c.sound(Sound.ENTITY_GENERIC_EXPLODE, 1f, 0.7f);
                c.sound(Sound.ENTITY_WARDEN_SONIC_BOOM, 0.8f, 1f);
                for (int i = 0; i < n; i++) {
                    final Vector3f d = randomDirection(c);
                    cs[i].to(d.x * 5, Math.max(0.3, cy + d.y * 5), d.z * 5, 0.35,
                            euler(c.rnd() * TAU, c.rnd() * TAU, c.rnd() * TAU), 8);
                }
            }
            if (t == 48) core[0].to(0, cy, 0, 0.02, null, 6);
            if (t == 50) for (int i = 0; i < n; i++) cs[i].size(0.02, 6);
        });
    }

    // ------------------------------------------------------------------ 5. debris

    private static KillAnimation debris() {
        final int n = 40;
        final Material[] mats = {Material.STONE, Material.COBBLESTONE, Material.DIRT, Material.DEEPSLATE, Material.ANDESITE};
        return make("debris", "&6&lStone Blast", Material.COBBLESTONE,
                "The place of the kill bursts into chunks of dirt and stone.", 50, (c, t) -> {
            final Shard[] shards = c.state("shards", () -> new Shard[n]);
            final Cube[] blast = c.state("blast", () -> new Cube[1]);

            if (t == 0) {
                blast[0] = c.cube(bd(Material.WHITE_STAINED_GLASS), 0, 1, 0, 0.5);
                blast[0].to(0, 1, 0, 4, null, 3);
                c.sound(Sound.ENTITY_GENERIC_EXPLODE, 1.2f, 0.9f);
                c.sound(Sound.BLOCK_STONE_BREAK, 1f, 0.5f);
                for (int i = 0; i < n; i++) {
                    final Shard s = new Shard();
                    s.size = 0.25 + c.rnd() * 0.35;
                    final double a = c.rnd() * TAU, speed = 0.12 + c.rnd() * 0.3;
                    s.vx = Math.cos(a) * speed;
                    s.vz = Math.sin(a) * speed;
                    s.vy = 0.35 + c.rnd() * 0.4;
                    s.y = 0.8;
                    s.cube = c.cube(i % 3 == 0 ? c.groundBlock() : bd(mats[i % mats.length]), 0, 0.8, 0, s.size);
                    shards[i] = s;
                }
            }
            if (t == 3) blast[0].size(0.02, 3);
            if (t >= 1 && t < 36) {
                int landed = 0;
                for (int i = 0; i < n; i++)
                    if (shards[i] != null && shards[i].step(t, i) && ++landed % 5 == 1)
                        c.sound(Sound.BLOCK_GRAVEL_BREAK, 0.5f, 0.7f + (float) c.rnd() * 0.4f);
            }
            if (t == 38) for (int i = 0; i < n; i++) if (shards[i] != null) shards[i].cube.size(0.02, 10);
        });
    }

    // ------------------------------------------------------------------ 6. meteor

    private static KillAnimation blockMeteor() {
        final int trailCount = 6, ringCubes = 12, debrisCount = 14;
        return make("blockmeteor", "&c&lMeteor", Material.MAGMA_BLOCK,
                "A fiery block falls from the sky, with a ground shockwave and debris.", 56, (c, t) -> {
            final Cube[] m = c.state("m", () -> new Cube[1]);
            final Cube[] flash = c.state("flash", () -> new Cube[1]);
            final Cube[] trail = c.state("trail", () -> new Cube[trailCount]);
            final Cube[][] rings = c.state("rings", () -> new Cube[2][ringCubes]);
            final Shard[] shards = c.state("shards", () -> new Shard[debrisCount]);
            final int[] ringStart = {10, 13};

            if (t == 0) {
                m[0] = c.cube(bd(Material.MAGMA_BLOCK), 0, 20, 0, 2.2);
                m[0].to(0, 1.1, 0, 2.2, euler(1.2, 0.8, 0.5), 10);
                for (int k = 0; k < trailCount; k++)
                    trail[k] = c.cube(bd(k % 2 == 0 ? Material.SHROOMLIGHT : Material.MAGMA_BLOCK), 0, 20, 0, 1.7 - k * 0.2);
                c.sound(Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1f, 0.5f);
                c.sound(Sound.ENTITY_BLAZE_SHOOT, 1f, 0.5f);
            }
            for (int k = 0; k < trailCount; k++)
                if (t == k + 1) trail[k].to(0, 1.1, 0, 1.7 - k * 0.2, euler(k, 1, 0.5), 10);
            if (t == 11) for (int k = 0; k < trailCount; k++) trail[k].size(0.02, 3);

            if (t == 10) { // impact
                c.sound(Sound.ENTITY_GENERIC_EXPLODE, 1.3f, 0.6f);
                c.sound(Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 1f, 0.7f);
                flash[0] = c.cube(bd(Material.WHITE_STAINED_GLASS), 0, 1.2, 0, 1);
                flash[0].to(0, 1.2, 0, 7, null, 3);
                for (int i = 0; i < debrisCount; i++) {
                    final Shard s = new Shard();
                    s.size = 0.3 + c.rnd() * 0.4;
                    final double a = c.rnd() * TAU, speed = 0.15 + c.rnd() * 0.25;
                    s.vx = Math.cos(a) * speed;
                    s.vz = Math.sin(a) * speed;
                    s.vy = 0.5 + c.rnd() * 0.5;
                    s.y = 1.2;
                    s.cube = c.cube(i % 2 == 0 ? bd(Material.MAGMA_BLOCK) : c.groundBlock(), 0, 1.2, 0, s.size);
                    shards[i] = s;
                }
            }
            if (t == 13 && flash[0] != null) flash[0].size(0.02, 3);
            if (t > 10 && t < 40)
                for (int i = 0; i < debrisCount; i++) if (shards[i] != null) shards[i].step(t, i);

            // two shock rings made of ground blocks
            for (int j = 0; j < 2; j++) {
                final int age = t - ringStart[j];
                if (age < 0 || age > 11) continue;
                for (int i = 0; i < ringCubes; i++) {
                    final double a = TAU * i / ringCubes + j * 0.3;
                    final double r = 1.6 + age * 0.55;
                    final double hgt = 0.3 + Math.sin(Math.min(1, age / 10.0) * Math.PI) * 0.9;
                    if (age == 0) rings[j][i] = c.cube(c.groundBlock(), Math.cos(a) * r, hgt, Math.sin(a) * r, 0.5);
                    if (rings[j][i] == null) continue;
                    if (age == 11) rings[j][i].size(0.02, 3);
                    else rings[j][i].to(Math.cos(a) * r, hgt, Math.sin(a) * r, 0.5, euler(age * 0.4 + i, age * 0.3, 0), 2);
                }
            }

            if (t == 28) m[0].block(bd(Material.NETHERRACK));
            if (t == 34) m[0].block(bd(Material.OBSIDIAN));
            if (t == 44) m[0].size(0.02, 10);
            if (t == 44) for (int i = 0; i < debrisCount; i++) if (shards[i] != null) shards[i].cube.size(0.02, 8);
        });
    }

    // ------------------------------------------------------------------ 7. pixel skull

    private static final String[] SKULL = {
            "..####..",
            ".######.",
            "#oo##oo#",
            "#oo##oo#",
            ".######.",
            "...nn...",
            "..#.#.#.",
    };

    private static final String[] HEART = {
            ".##.##.",
            "#h#####",
            "#######",
            ".#####.",
            "..###..",
            "...#...",
    };

    /** Local coordinates (column offset from the centre, row from the bottom) of every non-empty cell. */
    private static List<double[]> cells(String[] bitmap, double cell) {
        final List<double[]> list = new ArrayList<>();
        for (int row = 0; row < bitmap.length; row++) {
            for (int col = 0; col < bitmap[row].length(); col++) {
                final char ch = bitmap[row].charAt(col);
                if (ch == '.') continue;
                list.add(new double[]{(col - (bitmap[row].length() - 1) / 2.0) * cell, (bitmap.length - 1 - row) * cell, ch});
            }
        }
        return list;
    }

    private static KillAnimation blockSkull() {
        final double cell = 0.3, base = 0.7;
        final List<double[]> cells = cells(SKULL, cell);
        final int n = cells.size();
        return make("blockskull", "&f&lBlock Skull", Material.SKELETON_SKULL,
                "A skull assembles from flying blocks, its eyes flash red and it falls apart.", 56, (c, t) -> {
            final Cube[] cs = c.state("cs", () -> new Cube[n]);
            final int[] start = c.state("start", () -> new int[n]);
            final Quaternionf rot = rotY(c.facingAngle());

            if (t == 0) {
                for (int i = 0; i < n; i++) start[i] = (int) (c.noise(i, 2) * 8);
                c.sound(Sound.ENTITY_WITHER_AMBIENT, 0.7f, 0.6f);
            }
            for (int i = 0; i < n; i++) {
                final double[] cl = cells.get(i);
                final double tx = c.rightX() * cl[0], ty = base + cl[1] + cell / 2, tz = c.rightZ() * cl[0];
                if (t == start[i]) {
                    final double u = c.noise(i, 10) * 2 - 1, a = c.noise(i, 11) * TAU, rr = 4 + c.noise(i, 12) * 3;
                    final double s = Math.sqrt(Math.max(0, 1 - u * u));
                    final Material m = cl[2] == 'o' || cl[2] == 'n' ? Material.BLACK_CONCRETE : Material.WHITE_CONCRETE;
                    cs[i] = c.cube(bd(m), Math.cos(a) * s * rr, Math.max(0.3, base + 1 + u * 3), Math.sin(a) * s * rr, 0.05);
                    cs[i].to(tx, ty, tz, cell * 0.96, rot, 12);
                } else if (cs[i] != null) {
                    if (t >= 22 && t < 34 && t % 4 == 0) {
                        cs[i].move(tx, ty + Math.sin(t * 0.4) * 0.06, tz, 4);
                    } else if (t >= 34 && t < 44 && t % 2 == 0) { // glitch
                        cs[i].move(tx + (c.rnd() - 0.5) * 0.14, ty + (c.rnd() - 0.5) * 0.14, tz + (c.rnd() - 0.5) * 0.14, 1);
                    } else if (t == 44) {
                        final Vector3f d = new Vector3f((float) tx, (float) (ty - (base + 1.0)), (float) tz);
                        if (d.lengthSquared() < 1.0E-4f) d.set(0, 1, 0);
                        d.normalize().mul((float) (3 + c.rnd() * 2));
                        cs[i].to(d.x, Math.max(0.2, base + 1.0 + d.y), d.z, 0.05,
                                euler(c.rnd() * TAU, c.rnd() * TAU, c.rnd() * TAU), 10);
                    }
                    if (t == 28 && cl[2] == 'o') cs[i].block(bd(Material.REDSTONE_BLOCK));
                }
            }
            if (t == 28) c.sound(Sound.ENTITY_WITHER_SPAWN, 0.5f, 1.6f);
            if (t == 44) c.sound(Sound.ENTITY_WITHER_BREAK_BLOCK, 0.7f, 1.1f);
        });
    }

    // ------------------------------------------------------------------ 8. pixel heart

    private static KillAnimation blockHeart() {
        final double cell = 0.34, base = 1.0;
        final List<double[]> cells = cells(HEART, cell);
        final int n = cells.size();
        return make("blockheart", "&c&lBlock Heart", Material.RED_CONCRETE,
                "A giant pixel heart beats three times and bursts apart.", 60, (c, t) -> {
            final Cube[] cs = c.state("cs", () -> new Cube[n]);
            final Shard[] shards = c.state("shards", () -> new Shard[n]);
            final Quaternionf rot = rotY(c.facingAngle());

            if (t == 0) {
                for (int i = 0; i < n; i++) {
                    final double[] cl = cells.get(i);
                    cs[i] = c.cube(bd(cl[2] == 'h' ? Material.PINK_CONCRETE : Material.RED_CONCRETE), 0, 0.2, 0, 0.1);
                    cs[i].to(c.rightX() * cl[0], base + cl[1] + cell / 2, c.rightZ() * cl[0], cell * 0.96, rot, 10);
                }
                c.sound(Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 0.6f);
            }
            // lub-dub, three times
            for (int beat = 0; beat < 3; beat++) {
                final int at = 16 + beat * 10;
                if (t == at || t == at + 4) {
                    final boolean big = t == at;
                    final double k = big ? 1.28 : 1.12;
                    c.sound(Sound.BLOCK_NOTE_BLOCK_BASEDRUM, 1f, big ? 0.6f : 0.5f);
                    for (int i = 0; i < n; i++) {
                        final double[] cl = cells.get(i);
                        final double ly = base + cl[1] + cell / 2 - (base + 0.85);
                        cs[i].to(c.rightX() * cl[0] * k, base + 0.85 + ly * k, c.rightZ() * cl[0] * k, cell * 0.96 * k, rot, 2);
                    }
                } else if (t == at + 2 || t == at + 6) {
                    for (int i = 0; i < n; i++) {
                        final double[] cl = cells.get(i);
                        cs[i].to(c.rightX() * cl[0], base + cl[1] + cell / 2, c.rightZ() * cl[0], cell * 0.96, rot, 3);
                    }
                }
            }
            if (t == 44) {
                c.sound(Sound.ENTITY_GENERIC_EXPLODE, 0.9f, 1.2f);
                c.sound(Sound.ENTITY_PLAYER_LEVELUP, 1f, 0.6f);
                for (int i = 0; i < n; i++) {
                    final double[] cl = cells.get(i);
                    final Shard s = new Shard();
                    s.size = cell * 0.96;
                    s.x = c.rightX() * cl[0];
                    s.y = base + cl[1] + cell / 2;
                    s.z = c.rightZ() * cl[0];
                    final Vector3f d = new Vector3f((float) s.x, (float) (s.y - (base + 0.85)), (float) s.z);
                    if (d.lengthSquared() < 1.0E-4f) d.set(0, 1, 0);
                    d.normalize();
                    s.vx = d.x * 0.22;
                    s.vz = d.z * 0.22;
                    s.vy = 0.2 + d.y * 0.2 + c.rnd() * 0.15;
                    s.cube = cs[i];
                    shards[i] = s;
                }
            }
            if (t > 44 && t < 56) for (int i = 0; i < n; i++) if (shards[i] != null) shards[i].step(t, i);
            if (t == 54) for (int i = 0; i < n; i++) cs[i].size(0.02, 5);
        });
    }

    // ------------------------------------------------------------------ 9. TNT rain

    private static KillAnimation tntRain() {
        final int n = 14;
        return make("tntrain", "&c&lTNT Rain", Material.TNT,
                "TNT falls from the sky and flashes before exploding (no damage, no block damage).", 52, (c, t) -> {
            final Cube[] cs = c.state("cs", () -> new Cube[n]);
            final double[] px = c.state("px", () -> new double[n]);
            final double[] pz = c.state("pz", () -> new double[n]);

            if (t == 0) {
                for (int i = 0; i < n; i++) {
                    final double a = c.rnd() * TAU, r = 0.3 + c.rnd() * 3.2;
                    px[i] = Math.cos(a) * r;
                    pz[i] = Math.sin(a) * r;
                }
            }
            for (int i = 0; i < n; i++) {
                final int age = t - i * 2;
                if (age < 0) continue;
                final double x = px[i], z = pz[i];
                switch (age) {
                    case 0 -> {
                        cs[i] = c.cube(bd(Material.TNT), x, 16, z, 1.0);
                        cs[i].to(x, 0.5, z, 1.0, rotY(c.rnd() * TAU), 7);
                    }
                    case 7 -> c.sound(Sound.ENTITY_TNT_PRIMED, 0.7f, 1f);
                    case 11 -> cs[i].block(bd(Material.WHITE_CONCRETE)).to(x, 0.6, z, 1.25, null, 2);
                    case 13 -> cs[i].block(bd(Material.TNT)).to(x, 0.5, z, 1.0, null, 1);
                    case 15 -> cs[i].block(bd(Material.WHITE_CONCRETE)).to(x, 0.7, z, 1.35, null, 2);
                    case 17 -> {
                        cs[i].block(bd(Material.WHITE_STAINED_GLASS)).to(x, 1.5, z, 3.4, null, 3);
                        c.sound(Sound.ENTITY_GENERIC_EXPLODE, 0.7f, 0.9f + (float) c.rnd() * 0.3f);
                    }
                    case 21 -> cs[i].to(x, 1.5, z, 0.02, null, 3);
                    default -> {
                    }
                }
            }
        });
    }

    // ------------------------------------------------------------------ 10. equalizer

    private static KillAnimation equalizer() {
        final int g = 7;
        final double sp = 0.72;
        return make("equalizer", "&b&lEqualizer", Material.NOTE_BLOCK,
                "Colourful bars dance to the beat like in a disco.", 58, (c, t) -> {
            final Cube[] cs = c.state("cs", () -> new Cube[g * g]);
            final double centre = (g - 1) / 2.0;

            if (t == 0) {
                for (int ix = 0; ix < g; ix++)
                    for (int iz = 0; iz < g; iz++)
                        cs[ix * g + iz] = c.cube(rainbow(ix + iz), (ix - centre) * sp, 0.1, (iz - centre) * sp, 0.1);
            }
            if (t % 6 == 0 && t < 48) c.sound(Sound.BLOCK_NOTE_BLOCK_BASEDRUM, 0.8f, 0.8f);
            if (t % 12 == 3 && t < 48) c.sound(Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, 0.8f + (t / 12) * 0.15f);

            if (t % 2 == 0) {
                final double env = t < 8 ? t / 8.0 : t > 46 ? Math.max(0, (56 - t) / 10.0) : 1;
                for (int ix = 0; ix < g; ix++) {
                    for (int iz = 0; iz < g; iz++) {
                        final int i = ix * g + iz;
                        final double dist = Math.hypot(ix - centre, iz - centre);
                        final double wave = 0.5 + 0.5 * Math.sin(t * 0.42 - dist * 0.9 + (c.noise(i, 1) - 0.5) * 0.8);
                        final double h = 0.15 + env * (0.2 + wave * 2.6);
                        cs[i].to((ix - centre) * sp, h / 2, (iz - centre) * sp, 0.62, h, 0.62, null, 2);
                        if (t % 6 == 0) cs[i].block(rainbow((int) (dist * 1.5) + t / 6));
                    }
                }
            }
        });
    }

    // ------------------------------------------------------------------ 11. jenga

    private static KillAnimation jenga() {
        final int n = 14;
        final double size = 0.75;
        return make("jenga", "&6&lTower", Material.OAK_PLANKS,
                "A colourful tower grows, wobbles and falls right onto the killer.", 58, (c, t) -> {
            final Cube[] cs = c.state("cs", () -> new Cube[n]);

            if (t < n) {
                final double y = (t + 0.5) * size;
                cs[t] = c.cube(rainbow(t), 0, y + 7, 0, size);
                cs[t].to(0, y, 0, size, rotY(t * 0.35), 4);
                c.sound(Sound.BLOCK_ANVIL_PLACE, 0.35f, 0.7f + t * 0.05f);
            }
            if (t >= 18 && t < 30 && t % 2 == 0) { // wobble
                final double amp = (t - 18) * 0.012;
                for (int i = 0; i < n; i++)
                    cs[i].move(Math.sin(t * 1.3 + i * 0.6) * amp * i / n, (i + 0.5) * size, Math.cos(t * 1.1 + i * 0.5) * amp * i / n, 2);
                if (t == 22) c.sound(Sound.BLOCK_WOOD_BREAK, 0.8f, 0.6f);
            }
            if (t >= 30 && t <= 46) { // topple towards the killer
                final double tau = t - 30;
                final double theta = Math.min(Math.PI / 2, 0.0072 * tau * tau);
                if (t == 30) c.sound(Sound.ENTITY_ZOMBIE_ATTACK_WOODEN_DOOR, 0.8f, 0.6f);
                for (int i = 0; i < n; i++) {
                    final double h = (i + 0.5) * size;
                    final double lateral = theta > 1.0 ? (c.noise(i, 3) - 0.5) * (theta - 1.0) * 2.5 : 0;
                    final double x = c.faceX() * Math.sin(theta) * h + c.rightX() * lateral;
                    final double z = c.faceZ() * Math.sin(theta) * h + c.rightZ() * lateral;
                    final Quaternionf q = axis(theta, c.rightX(), 0, c.rightZ()).mul(rotY(i * 0.35));
                    cs[i].to(x, Math.max(size / 2, Math.cos(theta) * h), z, size, q, 2);
                }
            }
            if (t == 45) {
                c.sound(Sound.BLOCK_ANVIL_LAND, 1f, 0.5f);
                c.sound(Sound.ENTITY_GENERIC_EXPLODE, 0.6f, 0.6f);
            }
            if (t == 48) for (int i = 0; i < n; i++) cs[i].size(0.02, 8);
        });
    }

    // ------------------------------------------------------------------ 12. DNA

    private static KillAnimation dna() {
        final int n = 22;
        final double radius = 0.85;
        return make("dna", "&a&lDNA", Material.LIME_CONCRETE,
                "A double helix of blocks grows upwards and spins.", 56, (c, t) -> {
            final Cube[] a = c.state("a", () -> new Cube[n]);
            final Cube[] b = c.state("b", () -> new Cube[n]);
            final Cube[] rung = c.state("rung", () -> new Cube[n / 2 + 1]);

            if (t % 6 == 0 && t < 46) c.sound(Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.8f, 0.8f + t / 60f);
            if (t < 46) {
                final int visible = (int) Math.min(n, t * 1.2 + 1);
                for (int i = 0; i < visible; i++) {
                    final double y = 0.15 + i * 0.2;
                    final double ang = i * 0.55 + t * 0.22;
                    if (a[i] == null) {
                        a[i] = c.cube(bd(Material.LIGHT_BLUE_CONCRETE), Math.cos(ang) * radius, y, Math.sin(ang) * radius, 0.05);
                        b[i] = c.cube(bd(Material.ORANGE_CONCRETE), Math.cos(ang + Math.PI) * radius, y, Math.sin(ang + Math.PI) * radius, 0.05);
                        if (i % 2 == 0)
                            rung[i / 2] = c.cube(bd(i % 4 == 0 ? Material.WHITE_CONCRETE : Material.YELLOW_CONCRETE), 0, y, 0, 0.05);
                    }
                    if (t % 2 == 0 || a[i].alive() && i == visible - 1) {
                        a[i].to(Math.cos(ang) * radius, y, Math.sin(ang) * radius, 0.28, euler(t * 0.1 + i, t * 0.1, 0), 2);
                        b[i].to(Math.cos(ang + Math.PI) * radius, y, Math.sin(ang + Math.PI) * radius, 0.28, euler(t * 0.1 + i, t * 0.1, 0), 2);
                        if (i % 2 == 0 && rung[i / 2] != null)
                            rung[i / 2].to(0, y, 0, radius * 2, 0.1, 0.1, rotY(-ang), 2);
                    }
                }
            }
            if (t == 46) {
                c.sound(Sound.ENTITY_FIREWORK_ROCKET_BLAST, 0.8f, 1.4f);
                for (int i = 0; i < n; i++) {
                    if (a[i] != null) a[i].size(0.02, 8);
                    if (b[i] != null) b[i].size(0.02, 8);
                    if (i % 2 == 0 && rung[i / 2] != null) rung[i / 2].to(0, 0.15 + i * 0.2, 0, 0.02, 0.02, 0.02, null, 8);
                }
            }
        });
    }

    // ------------------------------------------------------------------ helpers for the figure animations

    private static Quaternionf yawQ(AnimationContext c) {
        return rotY(c.facingAngle());
    }

    private static final class Part {
        final Cube cube;
        final double x, y, z, sx, sy, sz;

        Part(Cube cube, double x, double y, double z, double sx, double sy, double sz) {
            this.cube = cube;
            this.x = x;
            this.y = y;
            this.z = z;
            this.sx = sx;
            this.sy = sy;
            this.sz = sz;
        }
    }

    /**
     * A humanoid made of cubes. Parts are given relative to the feet (x = right, y = up, z = forward, the figure looks
     * at the killer). {@link #pose} moves / rotates / squashes the whole body at once.
     */
    private static final class Figure {
        static final double CENTER = 0.9;
        final List<Part> parts = new ArrayList<>();

        void add(AnimationContext c, Material material, double x, double y, double z, double sx, double sy, double sz) {
            parts.add(new Part(c.cube(bd(material), 0, CENTER, 0, 0.05), x, y, z, sx, sy, sz));
        }

        /**
         * @param px,py,pz where the feet are
         * @param q        rotation of the body around its centre
         * @param squash   vertical scale (1 = normal)
         * @param grow     overall scale
         */
        void pose(double px, double py, double pz, Quaternionf q, double squash, double grow, int ticks) {
            for (Part part : parts) {
                final Vector3f v = new Vector3f((float) (part.x * grow), (float) ((part.y - CENTER) * squash * grow), (float) (part.z * grow));
                q.transform(v);
                part.cube.to(px + v.x, py + CENTER * squash * grow + v.y, pz + v.z,
                        part.sx * grow, part.sy * squash * grow, part.sz * grow, q, ticks);
            }
        }
    }

    private static void spawnShards(AnimationContext c, Shard[] shards, Material[] mats, double y0, double speed,
                                    double up, double minSize, double sizeRange) {
        for (int i = 0; i < shards.length; i++) {
            final Shard s = new Shard();
            s.size = minSize + c.rnd() * sizeRange;
            final double a = c.rnd() * TAU, sp = speed * (0.4 + c.rnd() * 0.6);
            s.vx = Math.cos(a) * sp;
            s.vz = Math.sin(a) * sp;
            s.vy = up * (0.5 + c.rnd() * 0.7);
            s.y = y0;
            s.cube = c.cube(bd(mats[i % mats.length]), 0, y0, 0, s.size);
            shards[i] = s;
        }
    }

    private static void stepShards(AnimationContext c, Shard[] shards, int t, boolean sound) {
        int landed = 0;
        for (int i = 0; i < shards.length; i++)
            if (shards[i] != null && shards[i].step(t, i) && sound && ++landed == 1)
                c.sound(Sound.BLOCK_GRAVEL_BREAK, 0.4f, 0.8f + (float) c.rnd() * 0.4f);
    }

    private static void shrinkShards(Shard[] shards, int ticks) {
        for (Shard s : shards) if (s != null && s.cube != null) s.cube.size(0.02, ticks);
    }

    // ------------------------------------------------------------------ 13. divine execution

    private static KillAnimation divine() {
        final int n = 10, cracks = 9;
        final Material[] stones = {Material.STONE, Material.COBBLESTONE, Material.ANDESITE, Material.DEEPSLATE};
        return make("divine", "&6&lDivine Execution", Material.GOLDEN_CHESTPLATE,
                "A golden figure spirals up, hangs in the air and crashes down, leaving cracks in the ground.", 58, (c, t) -> {
            final Figure fig = c.state("fig", Figure::new);
            final Cube[] ring = c.state("ring", () -> new Cube[n]);
            final Cube[][] crack = c.state("crack", () -> new Cube[cracks][2]);
            final Shard[] shards = c.state("shards", () -> new Shard[8]);
            final Quaternionf flat = yawQ(c).mul(euler(-Math.PI / 2, 0, 0));

            if (t == 0) {
                fig.add(c, Material.RAW_GOLD_BLOCK, 0, 1.55, 0, 0.5, 0.5, 0.5);
                fig.add(c, Material.GOLD_BLOCK, 0, 1.0, 0, 0.5, 0.75, 0.28);
                fig.add(c, Material.GOLD_BLOCK, -0.37, 1.0, 0, 0.22, 0.75, 0.22);
                fig.add(c, Material.GOLD_BLOCK, 0.37, 1.0, 0, 0.22, 0.75, 0.22);
                fig.add(c, Material.RAW_GOLD_BLOCK, -0.13, 0.31, 0, 0.24, 0.62, 0.26);
                fig.add(c, Material.RAW_GOLD_BLOCK, 0.13, 0.31, 0, 0.24, 0.62, 0.26);
                for (int i = 0; i < n; i++) ring[i] = c.cube(bd(Material.DIAMOND_BLOCK), 0, 0.9, 0, 0.05);
                c.sound(Sound.BLOCK_BEACON_ACTIVATE, 0.9f, 1.3f);
                c.sound(Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1f, 0.8f);
            }
            if (t <= 30) { // spiral up
                final double u = t / 30.0, h = 7 * (1 - (1 - u) * (1 - u));
                final Quaternionf q = yawQ(c).mul(rotY(t * 0.5)).mul(euler(Math.sin(t * 0.3) * 0.35, 0, 0));
                fig.pose(0, h, 0, q, 1, 1, 1);
                for (int i = 0; i < n; i++) {
                    final double a = TAU * i / n + t * 0.4;
                    ring[i].to(Math.cos(a) * 0.95, h + 0.9 + Math.sin(t * 0.2 + i) * 0.12, Math.sin(a) * 0.95,
                            0.12, 0.12, 0.4, rotY(-a), 1);
                }
                if (t % 6 == 0) c.sound(Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 0.6f + t / 40f);
            }
            if (t == 32) { // slam
                fig.pose(0, -0.65, 0, flat, 1, 1, 3);
                for (Cube cube : ring) cube.size(0.02, 3);
                c.sound(Sound.ENTITY_PHANTOM_SWOOP, 1f, 0.6f);
            }
            if (t == 35) { // impact
                c.sound(Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 0.9f, 0.9f);
                c.sound(Sound.BLOCK_ANVIL_LAND, 1f, 0.5f);
                c.sound(Sound.ENTITY_GENERIC_EXPLODE, 0.6f, 0.7f);
                for (int i = 0; i < cracks; i++) {
                    final double a = TAU * i / cracks + (c.noise(i, 1) - 0.5) * 0.5;
                    final double len = 1.3 + c.noise(i, 2) * 1.7;
                    crack[i][0] = c.cube(bd(Material.BLACK_CONCRETE), 0, 0.02, 0, 0.03);
                    crack[i][0].to(Math.cos(a) * len / 2, 0.02, Math.sin(a) * len / 2, len, 0.03, 0.11, rotY(-a), 3);
                    final double b = a + (c.noise(i, 3) - 0.5) * 1.4, len2 = len * 0.5;
                    crack[i][1] = c.cube(bd(Material.BLACK_CONCRETE), 0, 0.02, 0, 0.03);
                    crack[i][1].to(Math.cos(a) * len + Math.cos(b) * len2 / 2, 0.02, Math.sin(a) * len + Math.sin(b) * len2 / 2,
                            len2, 0.03, 0.08, rotY(-b), 3);
                }
                spawnShards(c, shards, stones, 0.3, 0.2, 0.4, 0.2, 0.2);
            }
            if (t == 36) fig.pose(0, -0.55, 0, flat, 1, 1, 1);
            if (t == 38) fig.pose(0, -0.65, 0, flat, 1, 1, 2);
            if (t >= 36 && t < 50) stepShards(c, shards, t, true);
            if (t == 50) {
                fig.pose(0, -0.65, 0, flat, 1, 0.05, 8);
                shrinkShards(shards, 8);
                c.sound(Sound.BLOCK_AMETHYST_CLUSTER_BREAK, 1f, 0.7f);
            }
            if (t == 52) for (Cube[] pair : crack) for (Cube cube : pair) if (cube != null) cube.size(0.02, 5);
        });
    }

    // ------------------------------------------------------------------ 14. red crewmate

    private static KillAnimation crewmate() {
        final int puddle = 14;
        final Material[] blood = {Material.RED_CONCRETE, Material.REDSTONE_BLOCK, Material.NETHER_WART_BLOCK};
        final Material[] rockMats = {Material.STONE, Material.ANDESITE};
        return make("crewmate", "&c&lRed Crewmate", Material.RED_CONCRETE,
                "A red crewmate falls, splatters into blood and is ejected into space.", 58, (c, t) -> {
            final Figure fig = c.state("fig", Figure::new);
            final Cube[] pool = c.state("pool", () -> new Cube[puddle]);
            final Shard[] drops = c.state("drops", () -> new Shard[10]);
            final Shard[] rocks = c.state("rocks", () -> new Shard[3]);

            if (t == 0) {
                fig.add(c, Material.RED_CONCRETE, 0, 0.78, 0, 0.7, 0.85, 0.5);
                fig.add(c, Material.RED_CONCRETE, -0.18, 0.2, 0, 0.28, 0.4, 0.3);
                fig.add(c, Material.RED_CONCRETE, 0.18, 0.2, 0, 0.28, 0.4, 0.3);
                fig.add(c, Material.LIGHT_BLUE_CONCRETE, 0.1, 1.0, 0.27, 0.5, 0.28, 0.12);
                fig.add(c, Material.RED_NETHER_BRICKS, 0, 0.8, -0.36, 0.5, 0.6, 0.22);
                c.sound(Sound.ENTITY_PHANTOM_SWOOP, 1f, 1.4f);
            }
            if (t < 9) { // falling and flipping
                final double u = t / 9.0;
                fig.pose(0, 5 * (1 - u * u), 0, yawQ(c).mul(euler(t * 0.55, 0, 0)), 1, 1, 1);
            }
            if (t == 9) { // splat
                fig.pose(0, 0, 0, yawQ(c), 0.09, 1.35, 2);
                c.sound(Sound.ENTITY_SLIME_SQUISH, 1.2f, 0.6f);
                c.sound(Sound.ENTITY_PLAYER_BIG_FALL, 1f, 0.7f);
                c.sound(Sound.BLOCK_HONEY_BLOCK_BREAK, 1f, 0.6f);
                for (int i = 0; i < puddle; i++) {
                    final double a = c.noise(i, 1) * TAU, r = Math.sqrt(c.noise(i, 2)) * 1.3;
                    final double size = 0.5 + c.noise(i, 3) * 0.6, y = 0.012 + (i % 3) * 0.004;
                    pool[i] = c.cube(bd(blood[i % blood.length]), 0, y, 0, 0.03);
                    pool[i].to(Math.cos(a) * r, y, Math.sin(a) * r, size, 0.02, size, rotY(c.noise(i, 4) * TAU), 4);
                }
                spawnShards(c, drops, new Material[]{Material.RED_CONCRETE, Material.REDSTONE_BLOCK}, 0.2, 0.12, 0.45, 0.1, 0.1);
                spawnShards(c, rocks, rockMats, 0.3, 0.14, 0.3, 0.3, 0.15);
            }
            if (t >= 10 && t < 42) {
                stepShards(c, drops, t, false);
                stepShards(c, rocks, t, true);
            }
            if (t == 34) { // pops back up
                fig.pose(0, 0, 0, yawQ(c), 1, 1, 5);
                c.sound(Sound.BLOCK_SLIME_BLOCK_PLACE, 1f, 1.2f);
            }
            if (t == 38) c.sound(Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1f, 1.0f);
            if (t >= 38 && t < 57) { // ejected into space
                final int k = t - 38;
                final Quaternionf q = yawQ(c).mul(rotY(k * 0.5)).mul(euler(0.3, 0, k * 0.25));
                fig.pose(0, 0.03 * k * k, 0, q, 1, Math.max(0.05, 1 - k / 22.0), 1);
            }
            if (t == 42) {
                shrinkShards(drops, 8);
                shrinkShards(rocks, 8);
            }
            if (t == 52) for (Cube cube : pool) if (cube != null) cube.size(0.02, 6);
        });
    }

    // ------------------------------------------------------------------ 15. comic "OW!"

    private static final String[] OW_TEXT = {
            ".###..#...#",
            "#...#.#...#",
            "#...#.#.#.#",
            "#...#.#.#.#",
            ".###...#.#."
    };

    private static KillAnimation ow() {
        final double cell = 0.28, base = 1.9;
        final List<double[]> cells = cells(OW_TEXT, cell);
        final int n = cells.size();
        final Material[] rows = {Material.RED_CONCRETE, Material.RED_CONCRETE, Material.ORANGE_CONCRETE,
                Material.ORANGE_CONCRETE, Material.YELLOW_CONCRETE};
        return make("ow", "&c&lOW!", Material.FIRE_CHARGE,
                "A huge comic-style \"OW!\" pops up above the place of the kill, shakes and blasts apart.", 54, (c, t) -> {
            final Cube[] cs = c.state("cs", () -> new Cube[n]);
            final Shard[] sparks = c.state("sparks", () -> new Shard[8]);
            final Shard[] rocks = c.state("rocks", () -> new Shard[4]);

            if (t == 0) {
                for (int i = 0; i < n; i++) {
                    final int row = (int) Math.round(cells.get(i)[1] / cell);
                    cs[i] = c.cube(bd(rows[Math.max(0, Math.min(rows.length - 1, row))]), 0, base, 0, 0.05);
                }
                c.sound(Sound.ENTITY_PLAYER_HURT, 1f, 1.3f);
                c.sound(Sound.BLOCK_STONE_BREAK, 1f, 0.6f);
            }
            if (t == 1) {
                spawnShards(c, sparks, new Material[]{Material.GOLD_BLOCK, Material.YELLOW_CONCRETE}, base, 0.1, 0.35, 0.1, 0.08);
                spawnShards(c, rocks, new Material[]{Material.STONE, Material.COBBLESTONE}, 0.8, 0.14, 0.35, 0.3, 0.15);
                c.sound(Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.5f);
            }
            if (t < 40 && (t == 0 || t == 3 || (t >= 6 && t % 2 == 0))) {
                final double s = t < 3 ? 1.3 : 1.0;
                final int ticks = t < 3 ? 3 : 2;
                final double roll = t >= 6 ? Math.sin(t * 0.8) * 0.12 * Math.max(0, 1 - (t - 6) / 34.0) : 0;
                final Quaternionf q = yawQ(c).mul(euler(0, 0, roll));
                for (int i = 0; i < n; i++) {
                    final double[] cl = cells.get(i);
                    final Vector3f v = new Vector3f((float) (cl[0] * s), (float) ((cl[1] - 2 * cell) * s), 0);
                    q.transform(v);
                    cs[i].to(v.x, base + v.y, v.z, cell * 0.96 * s, q, ticks);
                }
            }
            if (t >= 2 && t < 46) {
                stepShards(c, sparks, t, false);
                stepShards(c, rocks, t, true);
            }
            if (t == 40) {
                c.sound(Sound.ENTITY_FIREWORK_ROCKET_BLAST, 0.8f, 1.2f);
                for (int i = 0; i < n; i++) {
                    final Vector3f d = randomDirection(c).mul((float) (2.5 + c.rnd() * 2));
                    cs[i].to(d.x, Math.max(0.2, base + d.y - 1.0), d.z, 0.04, euler(c.rnd() * TAU, c.rnd() * TAU, c.rnd() * TAU), 10);
                }
            }
            if (t == 46) {
                shrinkShards(sparks, 6);
                shrinkShards(rocks, 6);
            }
        });
    }

}
