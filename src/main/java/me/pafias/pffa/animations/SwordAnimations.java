package me.pafias.pffa.animations;

import me.pafias.pffa.animations.AnimationContext.Cube;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.data.BlockData;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.logging.Logger;

/**
 * Menu page 3: SWORD animations. Giant glowing swords (ItemDisplay entities, a thin sprite that is drawn twice,
 * crossed, so it looks solid from every side) + particles + sounds. Ground cracks are flat 3 cm decals.
 * There are NO big blocks in the way: nothing here has a hitbox, nothing hides the fight, and everything is
 * removed by the {@link AnimationManager} when the animation ends / is stopped / deleted / the plugin is disabled.
 * <p>
 * Every animation lasts at most {@link KillAnimation#MAX_TICKS} ticks (3 seconds).
 */
final class SwordAnimations {

    private static final double TAU = AnimationContext.TAU;

    /** The tip of a sword sprite points to the upper right. */
    private static final Vector3f TIP = new Vector3f(1, 1, 0).normalize();
    /** Half of the length of a sword, per block of sprite size (the blade runs corner to corner of the sprite). */
    private static final double HALF = 0.6;

    private SwordAnimations() {
    }

    static List<KillAnimation> createAll(Logger logger) {
        final List<KillAnimation> list = new ArrayList<>();
        add(list, logger, "heavenly", SwordAnimations::heavenly);
        add(list, logger, "excalibur", SwordAnimations::excalibur);
        add(list, logger, "bladestorm", SwordAnimations::bladeStorm);
        add(list, logger, "swordrain", SwordAnimations::swordRain);
        add(list, logger, "crossblades", SwordAnimations::crossBlades);
        add(list, logger, "frostblade", SwordAnimations::frostBlade);
        add(list, logger, "hellblade", SwordAnimations::hellBlade);
        add(list, logger, "sakurablade", SwordAnimations::sakuraBlade);
        add(list, logger, "thunderblade", SwordAnimations::thunderBlade);
        add(list, logger, "soulreaper", SwordAnimations::soulReaper);
        add(list, logger, "voidblade", SwordAnimations::voidBlade);
        add(list, logger, "swordhalo", SwordAnimations::swordHalo);
        return list;
    }

    // ------------------------------------------------------------------ helpers

    private static void add(List<KillAnimation> list, Logger logger, String name, Supplier<KillAnimation> factory) {
        try {
            list.add(factory.get());
        } catch (Throwable ex) {
            logger.warning("[Animations] Sword animation '" + name + "' is not available on this server version: " + ex);
        }
    }

    private static KillAnimation make(String id, String name, Material icon, String description, int ticks, KillAnimation.Frame frame) {
        return new KillAnimation(KillAnimation.Category.SWORDS, id, name, icon, description, ticks, frame);
    }

    private static double clamp01(double f) {
        return f < 0 ? 0 : Math.min(f, 1);
    }

    /** Smooth start and end. */
    private static double ease(double f) {
        f = clamp01(f);
        return f * f * (3 - 2 * f);
    }

    private static double easeIn(double f) {
        f = clamp01(f);
        return f * f;
    }

    private static double easeOut(double f) {
        f = clamp01(f);
        return 1 - (1 - f) * (1 - f);
    }

    private static double lerp(double a, double b, double f) {
        return a + (b - a) * f;
    }

    private static Vector3f vec(double x, double y, double z) {
        return new Vector3f((float) x, (float) y, (float) z);
    }

    private static Vector3f mix(Vector3f a, Vector3f b, double f) {
        return new Vector3f(a).lerp(b, (float) f).normalize();
    }

    /** Offset in world x for "a blocks to the killer's right and d blocks towards the killer". */
    private static double wx(AnimationContext c, double a, double d) {
        return c.rightX() * a + c.faceX() * d;
    }

    private static double wz(AnimationContext c, double a, double d) {
        return c.rightZ() * a + c.faceZ() * d;
    }

    /** A direction that lies in the plane the killer looks at: a to the right, h up. */
    private static Vector3f planeDir(AnimationContext c, double a, double h) {
        return vec(c.rightX() * a, h, c.rightZ() * a);
    }

    /** Rotation that makes the sword sprite point along {@code dir}, turned by {@code roll} around that axis. */
    private static Quaternionf orient(Vector3f dir, double roll) {
        final Vector3f d = new Vector3f(dir).normalize();
        final Quaternionf q = new Quaternionf().rotateTo(TIP, d);
        return new Quaternionf().rotationAxis((float) roll, d.x, d.y, d.z).mul(q);
    }

    private static ItemStack stack(Material material, boolean glint) {
        final ItemStack item = new ItemStack(material);
        if (glint) {
            final ItemMeta meta = item.getItemMeta();
            meta.setEnchantmentGlintOverride(true);
            item.setItemMeta(meta);
        }
        return item;
    }

    /** Points along a sword from the hilt to the tip. */
    private static void along(AnimationContext c, Particle particle, double x, double y, double z, Vector3f dir, double scale, int points) {
        final Vector3f d = new Vector3f(dir).normalize();
        final double half = HALF * scale;
        for (int i = 0; i <= points; i++) {
            final double f = (i / (double) points) * 2 - 1;
            c.particle(particle, x + d.x * half * f, y + d.y * half * f, z + d.z * half * f);
        }
    }

    private static void dustAlong(AnimationContext c, Color color, float size, double x, double y, double z, Vector3f dir, double scale, int points) {
        final Vector3f d = new Vector3f(dir).normalize();
        final double half = HALF * scale;
        for (int i = 0; i <= points; i++) {
            final double f = (i / (double) points) * 2 - 1;
            c.dust(color, size, x + d.x * half * f, y + d.y * half * f, z + d.z * half * f);
        }
    }

    /** Expanding shockwave on the ground. */
    private static void shockwave(AnimationContext c, int age, double speed, double max, Color color, Particle particle) {
        final double r = age * speed;
        if (r <= 0.1 || r > max) return;
        c.dustRing(color, 1.5f, 0.15, r, (int) (r * 9) + 6, age * 0.3);
        c.ring(particle, 0.2, r, (int) (r * 5) + 4);
    }

    /** Light rays running over the ground. */
    private static void rays(AnimationContext c, Particle particle, int count, double from, double to, double rot) {
        for (int k = 0; k < count; k++) {
            final double a = rot + TAU * k / count;
            c.line(particle, Math.cos(a) * from, 0.15, Math.sin(a) * from, Math.cos(a) * to, 0.15, Math.sin(a) * to, 12);
        }
    }

    /** A sword: the item sprite twice, crossed, so it has volume from every side. */
    private static final class Sword {
        final Cube a, b;
        final double thin;

        Sword(AnimationContext c, Material material, boolean glint, double x, double y, double z, double scale, Vector3f dir) {
            this.thin = 0.99;
            a = c.item(stack(material, glint), x, y, z, scale, orient(dir, 0));
            b = c.item(stack(material, glint), x, y, z, scale * thin, orient(dir, Math.PI / 2));
        }

        void to(double x, double y, double z, double scale, Vector3f dir, double roll, int ticks) {
            a.to(x, y, z, scale, orient(dir, roll), ticks);
            b.to(x, y, z, scale * thin, orient(dir, roll + Math.PI / 2), ticks);
        }

        /** Same with ready-made rotations (for things that are not swords). */
        void to(double x, double y, double z, double scale, Quaternionf qa, Quaternionf qb, int ticks) {
            a.to(x, y, z, scale, qa, ticks);
            b.to(x, y, z, scale * thin, qb, ticks);
        }
    }

    /** Black / glowing cracks in the floor: thin flat decals that grow outwards from the centre. */
    private static final class Cracks {
        private static final class Seg {
            Cube cube;
            double x0, z0, mx, mz, len, width, yaw;
            int delay;
        }

        private final AnimationContext c;
        private final List<Seg> segs = new ArrayList<>();

        Cracks(AnimationContext c, BlockData data, int mains, double reach, double width) {
            this.c = c;
            for (int i = 0; i < mains; i++) {
                double ang = TAU * i / mains + (c.rnd() - 0.5) * 0.6;
                double x = 0, z = 0;
                final int n = 4 + (int) (c.rnd() * 2);
                for (int k = 0; k < n; k++) {
                    final double len = reach / n * (0.8 + c.rnd() * 0.5);
                    ang += (c.rnd() - 0.5) * 0.9;
                    final double w = width * (1 - k * 0.14);
                    final Seg s = add(data, x, z, ang, len, w, k);
                    x = s.x0 + Math.cos(ang) * len;
                    z = s.z0 + Math.sin(ang) * len;
                    if (k >= 1 && k < n - 1 && c.rnd() < 0.55) { // a side branch
                        double ba = ang + (c.rnd() < 0.5 ? -1 : 1) * (0.6 + c.rnd() * 0.5);
                        double bx = x, bz = z;
                        for (int j = 0; j < 2; j++) {
                            final Seg b = add(data, bx, bz, ba, len * 0.7, w * 0.6, k + 1 + j);
                            bx = b.x0 + Math.cos(ba) * b.len;
                            bz = b.z0 + Math.sin(ba) * b.len;
                            ba += (c.rnd() - 0.5) * 0.7;
                        }
                    }
                }
            }
        }

        private Seg add(BlockData data, double x, double z, double ang, double len, double width, int delay) {
            final Seg s = new Seg();
            s.x0 = x;
            s.z0 = z;
            s.len = len;
            s.width = width;
            s.yaw = -ang; // a block's long side points along +x; rotateY(-ang) turns it to (cos ang, sin ang)
            s.mx = x + Math.cos(ang) * len / 2;
            s.mz = z + Math.sin(ang) * len / 2;
            s.delay = delay;
            s.cube = c.flat(data, x, z, 0.001, width, s.yaw);
            segs.add(s);
            return s;
        }

        /** Lets the cracks run out of the centre; call every tick, {@code start} = the tick they begin. */
        void grow(int t, int start) {
            for (Seg s : segs)
                if (t == start + s.delay)
                    s.cube.to(s.mx, 0.03, s.mz, s.len, 0.03, s.width, new Quaternionf().rotateY((float) s.yaw), 2);
        }

        void fade(int ticks) {
            for (Seg s : segs)
                s.cube.to(s.mx, 0.03, s.mz, s.len, 0.03, 0.001, new Quaternionf().rotateY((float) s.yaw), ticks);
        }

        /** Particles that leak out of the cracks. */
        void sparkle(Particle particle, int count) {
            if (segs.isEmpty()) return;
            for (int i = 0; i < count; i++) {
                final Seg s = segs.get((int) (c.rnd() * segs.size()));
                final double f = c.rnd();
                c.particle(particle, s.x0 + (s.mx - s.x0) * 2 * f, 0.12, s.z0 + (s.mz - s.z0) * 2 * f, 0, 0, 1, 0, 0.04 + c.rnd() * 0.06);
            }
        }
    }

    // ------------------------------------------------------------------ 1. Heavenly Punishment

    private static KillAnimation heavenly() {
        final BlockData crackBlock = Material.BLACK_CONCRETE.createBlockData();
        final double s = 5.5, restY = HALF * s - 0.9, startY = 17;
        final Color gold = Color.fromRGB(255, 205, 80), white = Color.fromRGB(255, 250, 220);
        return make("heavenly", "&6&lHeavenly Punishment", Material.GOLDEN_SWORD,
                "A giant holy sword falls from the sky and cracks the ground.", 56, (c, t) -> {
            final Sword[] sw = c.state("sw", () -> new Sword[1]);
            final Cracks[] ck = c.state("ck", () -> new Cracks[1]);
            final Vector3f down = vec(0, -1, 0);

            if (t == 0) {
                sw[0] = new Sword(c, Material.GOLDEN_SWORD, true, 0, startY, 0, s, down);
                ck[0] = new Cracks(c, crackBlock, 7, 4.8, 0.24);
                c.sound(Sound.BLOCK_BEACON_POWER_SELECT, 1f, 1.6f);
            }
            // a golden seal on the ground and a column of light
            if (t <= 14) {
                final double r = 1.0 + t * 0.12;
                c.dustRing(gold, 1.0f, 0.1, r, 30, t * 0.2);
                c.dustRing(white, 0.8f, 0.1, r * 0.6, 20, -t * 0.25);
                for (double y = 0; y < startY; y += 1.5)
                    c.particle(Particle.END_ROD, (c.rnd() - 0.5) * 0.3, y, (c.rnd() - 0.5) * 0.3);
            }
            // the fall
            if (t >= 1 && t <= 14) {
                final double f = (t - 1) / 13.0;
                final double y = lerp(startY, restY, f * f);
                sw[0].to(0, y, 0, s, down, t * 0.45, 1);
                along(c, Particle.END_ROD, 0, y, 0, down, s, 9);
                dustAlong(c, gold, 1.6f, 0, y, 0, down, s, 6);
                if (t == 3) c.sound(Sound.ENTITY_PHANTOM_SWOOP, 1f, 0.5f);
            }
            // the impact
            if (t == 14) {
                c.sound(Sound.ENTITY_GENERIC_EXPLODE, 1.1f, 0.7f);
                c.sound(Sound.ITEM_TRIDENT_THUNDER, 1f, 0.9f);
                c.sound(Sound.BLOCK_ANVIL_LAND, 1f, 0.5f);
                c.particle(Particle.EXPLOSION, 0, 0.4, 0);
                c.burst(Particle.END_ROD, 0, 0.5, 0, 60, 0.5);
                c.burst(Particle.FIREWORK, 0, 0.5, 0, 30, 0.35);
                c.particleData(Particle.BLOCK, c.groundBlock(), 0, 0.3, 0, 90, 1.3, 0.1, 1.3, 0.25);
            }
            if (t >= 14) ck[0].grow(t, 14);
            if (t >= 14 && t <= 26) shockwave(c, t - 14, 0.65, 8, white, Particle.CLOUD);
            // the sword stands in the ground and glows
            if (t > 14 && t < 40) {
                sw[0].to(0, restY, 0, s, down, 3.0 + t * 0.07, 2);
                for (int k = 0; k < 2; k++) {
                    final double a = t * 0.35 + k * Math.PI;
                    final double h = ((t - 15) * 0.2 + k * 2.7) % 5.5;
                    c.particle(Particle.END_ROD, Math.cos(a) * 1.3, h, Math.sin(a) * 1.3);
                }
                if (t % 2 == 0) dustAlong(c, gold, 1.2f, 0, restY, 0, down, s, 8);
                if (t % 3 == 0) ck[0].sparkle(Particle.END_ROD, 4);
                if (t % 6 == 0) c.dustRing(gold, 1.0f, 0.15, 2.4, 28, t * 0.1);
            }
            // the sword rises and fades into light
            if (t == 40) {
                c.sound(Sound.BLOCK_BEACON_DEACTIVATE, 1f, 1.5f);
                ck[0].fade(10);
            }
            if (t >= 40 && t <= 54) {
                final double f = (t - 40) / 14.0;
                sw[0].to(0, restY + f * f * 9, 0, Math.max(0.2, s * (1 - f * 0.85)), down, 4 + t * 0.4, 2);
                c.burst(Particle.END_ROD, 0, restY + f * f * 9, 0, 3, 0.12);
                c.dust(gold, 1.6f, (c.rnd() - 0.5) * 2, restY + f * f * 9 + (c.rnd() - 0.5) * 3, (c.rnd() - 0.5) * 2);
            }
            if (t == 54) {
                c.burst(Particle.END_ROD, 0, 10, 0, 40, 0.3);
                c.burst(Particle.FIREWORK, 0, 10, 0, 20, 0.2);
                c.sound(Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 0.8f);
            }
        });
    }

    // ------------------------------------------------------------------ 2. Excalibur

    private static KillAnimation excalibur() {
        final double s = 3.4, half = HALF * s;
        final Color gold = Color.fromRGB(255, 215, 90), white = Color.fromRGB(255, 255, 235);
        final double hoverY = 3.0, restY = half - 0.5;
        return make("excalibur", "&e&lExcalibur", Material.DIAMOND_SWORD,
                "A sword of light rises from a golden seal, turns over and strikes the ground.", 60, (c, t) -> {
            final Sword[] sw = c.state("sw", () -> new Sword[1]);
            final double rx = c.rightX(), rz = c.rightZ();

            // the seal: two counter-rotating rings and spokes
            if (t <= 42) {
                final double r = Math.min(2.4, 0.4 + t * 0.2);
                final double rot = t * 0.12;
                c.dustRing(gold, 1.0f, 0.1, r, 36, rot);
                c.dustRing(white, 0.8f, 0.1, r * 0.62, 24, -rot * 1.4);
                if (t % 2 == 0)
                    for (int k = 0; k < 6; k++) {
                        final double a = rot + TAU * k / 6;
                        c.dustLine(gold, 0.8f, Math.cos(a) * r * 0.62, 0.1, Math.sin(a) * r * 0.62,
                                Math.cos(a) * r, 0.1, Math.sin(a) * r, 4);
                    }
            }
            // light rising out of the seal
            if (t >= 4 && t <= 42) {
                for (int k = 0; k < 3; k++) {
                    final double a = c.rnd() * TAU, rr = c.rnd() * 1.1;
                    c.particle(Particle.END_ROD, Math.cos(a) * rr, 0.1, Math.sin(a) * rr, 0, 0, 1, 0, 0.18 + c.rnd() * 0.1);
                }
            }
            if (t == 0) c.sound(Sound.BLOCK_BEACON_ACTIVATE, 1f, 1.4f);

            // 6..26: the sword emerges from the ground, tip up
            if (t == 6) {
                sw[0] = new Sword(c, Material.DIAMOND_SWORD, true, 0, 0.4 - half, 0, s, vec(0, 1, 0));
                c.sound(Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 1f, 0.7f);
            }
            if (t > 6 && t <= 26) {
                final double y = lerp(0.4 - half, hoverY, easeOut((t - 6) / 20.0));
                sw[0].to(0, y, 0, s, vec(0, 1, 0), t * 0.14, 2);
                along(c, Particle.END_ROD, 0, y, 0, vec(0, 1, 0), s, 5);
            }
            // 26..36: it floats, then turns over in the plane the killer looks at
            if (t > 26 && t <= 36) {
                final double f = ease((t - 28) / 8.0);
                final double phi = lerp(Math.PI / 2, -Math.PI / 2, f);
                final Vector3f dir = planeDir(c, Math.cos(phi), Math.sin(phi));
                final double y = hoverY + Math.sin((t - 26) * 0.3) * 0.15 + f * 1.0;
                sw[0].to(0, y, 0, s, dir, (t - 26) * 0.2, 2);
                along(c, Particle.END_ROD, 0, y, 0, dir, s, 6);
                if (t == 30) c.sound(Sound.ITEM_TRIDENT_RIPTIDE_3, 0.8f, 1.5f);
            }
            // 30..40: light gathers in the sword
            if (t >= 30 && t < 40) {
                for (int k = 0; k < 3; k++) {
                    final double a = t * 0.8 + k * 2.1;
                    final double r = Math.max(0.3, 2.2 - (t - 30) * 0.2);
                    c.dust(gold, 1.3f, Math.cos(a) * r, 0.3 + (t - 30) * 0.45, Math.sin(a) * r);
                }
            }
            if (t == 36) c.sound(Sound.BLOCK_BEACON_POWER_SELECT, 1f, 1.9f);
            // 37..39: raised
            if (t > 36 && t < 40)
                sw[0].to(0, 4.2, 0, s, vec(0, -1, 0), 1, 2);
            // 40..43: the strike
            if (t >= 40 && t <= 43) {
                final double f = (t - 39) / 4.0;
                final double y = lerp(4.2, restY, f * f);
                sw[0].to(0, y, 0, s, vec(0, -1, 0), 1.5, 1);
                along(c, Particle.END_ROD, 0, y, 0, vec(0, -1, 0), s, 7);
            }
            if (t == 43) {
                c.sound(Sound.ENTITY_GENERIC_EXPLODE, 0.9f, 0.8f);
                c.sound(Sound.ITEM_TRIDENT_THUNDER, 1f, 1.1f);
                c.sound(Sound.BLOCK_ANVIL_LAND, 0.8f, 0.6f);
                c.particle(Particle.EXPLOSION, 0, 0.4, 0);
                c.burst(Particle.END_ROD, 0, 0.6, 0, 70, 0.55);
                c.burst(Particle.FIREWORK, 0, 0.6, 0, 30, 0.3);
                rays(c, Particle.END_ROD, 12, 0.6, 6.5, 0);
                c.particleData(Particle.BLOCK, c.groundBlock(), 0, 0.3, 0, 70, 1.2, 0.1, 1.2, 0.22);
            }
            if (t >= 43 && t <= 54) {
                shockwave(c, t - 43, 0.8, 9, white, Particle.END_ROD);
                // beam of light
                for (double y = 0; y < 14; y += 0.7)
                    c.particle(Particle.END_ROD, (c.rnd() - 0.5) * 0.25, y, (c.rnd() - 0.5) * 0.25);
                c.dustRing(gold, 1.4f, 0.2 + (t - 43) * 0.1, 1.1, 16, t * 0.3);
                sw[0].to(0, restY, 0, s, vec(0, -1, 0), 1.5 + (t - 43) * 0.05, 2);
            }
            // the sword turns into light
            if (t >= 52 && t <= 59) {
                final double f = (t - 52) / 7.0;
                sw[0].to(0, restY + f * f * 6, 0, Math.max(0.2, s * (1 - f)), vec(0, -1, 0), 2 + t * 0.4, 2);
                c.burst(Particle.END_ROD, 0, restY + f * f * 6, 0, 3, 0.1);
            }
            if (t == 56) {
                c.burst(Particle.END_ROD, 0, 6, 0, 40, 0.25);
                c.sound(Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 0.9f);
            }
        });
    }

    // ------------------------------------------------------------------ 3. Blade Storm

    private static KillAnimation bladeStorm() {
        final int n = 8;
        final double s = 1.5;
        final Material[] mats = {Material.DIAMOND_SWORD, Material.NETHERITE_SWORD, Material.IRON_SWORD, Material.GOLDEN_SWORD};
        final Color cyan = Color.fromRGB(120, 220, 255);
        return make("bladestorm", "&b&lBlade Storm", Material.DIAMOND_SWORD,
                "Eight swords whirl around the victim, rise together and plunge down.", 56, (c, t) -> {
            final Sword[] sw = c.state("sw", () -> new Sword[n]);
            final double[] ang = c.state("ang", () -> new double[1]);

            final double omega = t < 20 ? 0.18 + t * 0.012 : (t < 36 ? 0.42 + (t - 20) * 0.02 : 0.75);
            if (t < 44) ang[0] += omega;

            final double radius, height;
            if (t < 20) {
                radius = lerp(0.6, 2.2, ease(t / 20.0));
                height = lerp(0.4, 1.8, ease(t / 20.0));
            } else if (t < 36) {
                radius = lerp(2.2, 1.2, ease((t - 20) / 16.0));
                height = lerp(1.8, 3.2, ease((t - 20) / 16.0));
            } else if (t < 44) {
                radius = lerp(1.2, 0.5, ease((t - 36) / 8.0));
                height = lerp(3.2, 3.9, ease((t - 36) / 8.0));
            } else {
                radius = 0.45;
                height = lerp(3.9, 0.7, easeIn((t - 44) / 3.0));
            }

            if (t == 0) c.sound(Sound.ITEM_TRIDENT_RIPTIDE_1, 1f, 1.2f);
            if (t > 0 && t < 36 && t % 8 == 0) c.sound(Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.7f, 0.7f + t * 0.01f);
            if (t == 36) c.sound(Sound.BLOCK_BEACON_POWER_SELECT, 1f, 1.8f);

            if (t <= 50) {
                for (int i = 0; i < n; i++) {
                    final double a = ang[0] + TAU * i / n;
                    final double x = Math.cos(a) * radius, z = Math.sin(a) * radius;
                    final Vector3f tangent = vec(-Math.sin(a), 0.2 * Math.sin(t * 0.3 + i), Math.cos(a));
                    final Vector3f dir;
                    final int ticks;
                    if (t < 36) {
                        dir = tangent.normalize();
                        ticks = 2;
                    } else if (t < 44) {
                        dir = mix(tangent.normalize(), vec(0, -1, 0), ease((t - 36) / 8.0));
                        ticks = 2;
                    } else {
                        dir = vec(Math.cos(a) * 0.12, -1, Math.sin(a) * 0.12).normalize();
                        ticks = 1;
                    }
                    if (sw[i] == null) sw[i] = new Sword(c, mats[i % mats.length], true, x, height, z, s, dir);
                    else sw[i].to(x, height, z, s, dir, t * 0.2 + i, ticks);

                    if (t < 44) {
                        final double half = HALF * s;
                        c.particle(Particle.END_ROD, x - dir.x * half, height - dir.y * half, z - dir.z * half);
                        if (t % 2 == 0)
                            c.particle(Particle.ENCHANTED_HIT, x + dir.x * half, height + dir.y * half, z + dir.z * half);
                    }
                }
            }
            if (t < 44 && t % 2 == 0)
                c.dustRing(cyan, 1.1f, 0.1, radius + 0.2, 20, ang[0]);

            if (t == 47) {
                c.sound(Sound.ITEM_TRIDENT_THUNDER, 1f, 1.2f);
                c.sound(Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1f, 0.6f);
                c.sound(Sound.BLOCK_ANVIL_LAND, 0.7f, 0.8f);
                for (int k = 0; k < 8; k++) {
                    final double a = TAU * k / 8;
                    c.particle(Particle.SWEEP_ATTACK, Math.cos(a) * 1.3, 0.5, Math.sin(a) * 1.3);
                }
                c.burst(Particle.CRIT, 0, 0.6, 0, 60, 0.6);
                c.burst(Particle.END_ROD, 0, 0.6, 0, 40, 0.4);
                c.particleData(Particle.BLOCK, c.groundBlock(), 0, 0.3, 0, 60, 0.8, 0.1, 0.8, 0.2);
            }
            if (t >= 47 && t <= 56) shockwave(c, t - 47, 0.7, 6, cyan, Particle.CLOUD);

            // the swords turn into sparks
            if (t >= 51 && t <= 55) {
                final double f = (t - 51) / 4.0;
                for (int i = 0; i < n; i++) {
                    final double a = ang[0] + TAU * i / n;
                    final Vector3f dir = vec(Math.cos(a) * 0.12, -1, Math.sin(a) * 0.12).normalize();
                    sw[i].to(Math.cos(a) * radius, 0.7 + f * 1.5, Math.sin(a) * radius, Math.max(0.1, s * (1 - f)), dir, t * 0.4, 1);
                }
            }
            if (t == 52) {
                c.burst(Particle.END_ROD, 0, 1.2, 0, 60, 0.35);
                c.sound(Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.3f);
            }
        });
    }

    // ------------------------------------------------------------------ 4. Sword Rain

    private static KillAnimation swordRain() {
        final int n = 16;
        final double s = 1.8, half = HALF * s;
        final int fall = 7;
        final Color gold = Color.fromRGB(255, 220, 110);
        final Material[] mats = {Material.DIAMOND_SWORD, Material.IRON_SWORD, Material.GOLDEN_SWORD, Material.NETHERITE_SWORD};
        return make("swordrain", "&f&lSword Rain", Material.IRON_SWORD,
                "A circle of swords rains down from the sky, then rises as light.", 58, (c, t) -> {
            final Sword[] sw = c.state("sw", () -> new Sword[n]);
            final boolean[] landed = c.state("landed", () -> new boolean[n]);

            for (int i = 0; i < n; i++) {
                final boolean inner = i < 5;
                final double r = inner ? 0.9 : 2.3;
                final double a = inner ? TAU * i / 5 + 0.3 : TAU * (i - 5) / 11 + 0.1;
                final double ox = Math.cos(a), oz = Math.sin(a);
                final Vector3f dir = vec(-ox * 0.14, -1, -oz * 0.14).normalize();
                final double restY = half * dir.y * -1 - 0.35;
                final double x = ox * r, z = oz * r;
                final int start = (int) (c.noise(i, 1) * 20);
                final int land = start + fall;

                if (t == start) {
                    sw[i] = new Sword(c, mats[i % mats.length], true, x, 11, z, s, dir);
                    if (i % 3 == 0) c.sound(Sound.ENTITY_PHANTOM_SWOOP, 0.5f, 1.4f);
                }
                if (sw[i] == null) continue;

                if (t > start && t <= land) {
                    final double f = (t - start) / (double) fall;
                    final double y = lerp(11, restY, Math.pow(f, 1.6));
                    sw[i].to(x, y, z, s, dir, t * 0.3, 1);
                    final double hy = y - dir.y * half;
                    c.line(Particle.END_ROD, x - dir.x * half, hy, z - dir.z * half, x - dir.x * half, hy + 2.5, z - dir.z * half, 3);
                }
                if (t == land) {
                    landed[i] = true;
                    c.particleData(Particle.BLOCK, c.groundBlock(), x, 0.2, z, 10, 0.2, 0.05, 0.2, 0.12);
                    c.burst(Particle.CRIT, x, 0.3, z, 6, 0.25);
                    if (i % 2 == 0)
                        c.sound(Sound.ITEM_TRIDENT_HIT_GROUND, 0.6f, 0.8f + (float) c.noise(i, 2) * 0.6f);
                }
                // they hum while they stand
                if (landed[i] && t > land && t < 36) {
                    sw[i].to(x, restY, z, s, dir, t * 0.05 + i, 2);
                    if ((t + i) % 4 == 0) c.particle(Particle.END_ROD, x, restY + half, z, 0, 0, 1, 0, 0.05);
                }
                // and rise into the sky, one after another
                final int rise = 38 + (int) (c.noise(i, 3) * 8);
                if (landed[i] && t >= rise && t <= rise + 8) {
                    final double f = (t - rise) / 8.0;
                    sw[i].to(x, restY + f * f * 7, z, Math.max(0.1, s * (1 - f * 0.9)), dir, t * 0.4, 2);
                    c.particle(Particle.END_ROD, x, restY + f * f * 7, z, 0, 0, -1, 0, 0.08);
                }
                if (t == rise + 8) c.burst(Particle.END_ROD, x, restY + 7, z, 8, 0.15);
            }
            if (t >= 34 && t <= 42) c.dustRing(gold, 1.3f, 0.15, (t - 34) * 0.5 + 0.5, 28, t * 0.2);
            if (t == 34) c.sound(Sound.BLOCK_BEACON_POWER_SELECT, 1f, 1.7f);
            if (t == 50) c.sound(Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.1f);
        });
    }

    // ------------------------------------------------------------------ 5. Crossed Blades

    private static KillAnimation crossBlades() {
        final double s = 2.8, half = HALF * s;
        final double cy = 1.7;
        final Color ice = Color.fromRGB(190, 235, 255);
        final Color white = Color.fromRGB(255, 255, 255);
        final double k = Math.sqrt(0.5);
        return make("crossblades", "&3&lCrossed Blades", Material.NETHERITE_SWORD,
                "Two swords clash in the air, spin like a wheel and are driven into the ground.", 50, (c, t) -> {
            final Sword[] sw = c.state("sw", () -> new Sword[2]);
            final double[] last = c.state("last", () -> new double[1]);

            // directions in the plane the killer looks at
            final Vector3f xA = planeDir(c, k, k), xB = planeDir(c, -k, k);
            final Vector3f gA = planeDir(c, 0.38, -0.92), gB = planeDir(c, -0.38, -0.92);

            if (t == 0) {
                sw[0] = new Sword(c, Material.NETHERITE_SWORD, true, wx(c, -5.5, 0), 3.2, wz(c, -5.5, 0), s, planeDir(c, 1, -0.27));
                sw[1] = new Sword(c, Material.DIAMOND_SWORD, true, wx(c, 5.5, 0), 3.2, wz(c, 5.5, 0), s, planeDir(c, -1, -0.27));
                c.sound(Sound.ITEM_TRIDENT_RIPTIDE_1, 1f, 1.4f);
            }
            // 1..12: they fly in
            if (t >= 1 && t <= 12) {
                final double f = easeOut(t / 12.0);
                final double a = 5.5 * (1 - f);
                final double y = lerp(3.2, cy, f);
                final Vector3f dA = mix(planeDir(c, 1, -0.27), xA, f), dB = mix(planeDir(c, -1, -0.27), xB, f);
                sw[0].to(wx(c, -a, 0), y, wz(c, -a, 0), s, dA, 0, 1);
                sw[1].to(wx(c, a, 0), y, wz(c, a, 0), s, dB, 0, 1);
                c.dust(ice, 1.4f, wx(c, -a - 1.2, 0), y, wz(c, -a - 1.2, 0));
                c.dust(ice, 1.4f, wx(c, a + 1.2, 0), y, wz(c, a + 1.2, 0));
                c.particle(Particle.END_ROD, wx(c, -a - 0.8, 0), y, wz(c, -a - 0.8, 0));
                c.particle(Particle.END_ROD, wx(c, a + 0.8, 0), y, wz(c, a + 0.8, 0));
            }
            // 12: the clash
            if (t == 12) {
                c.sound(Sound.BLOCK_ANVIL_LAND, 1f, 1.9f);
                c.sound(Sound.ITEM_TRIDENT_HIT, 1f, 1.5f);
                c.sound(Sound.ENTITY_PLAYER_ATTACK_CRIT, 1f, 1.2f);
                c.burst(Particle.ELECTRIC_SPARK, 0, cy, 0, 60, 0.6);
                c.burst(Particle.CRIT, 0, cy, 0, 40, 0.5);
                c.particle(Particle.SWEEP_ATTACK, 0, cy, 0);
                c.dustLine(white, 1.3f, wx(c, -2.6 * k, 0), cy - 2.6 * k, wz(c, -2.6 * k, 0), wx(c, 2.6 * k, 0), cy + 2.6 * k, wz(c, 2.6 * k, 0), 18);
                c.dustLine(white, 1.3f, wx(c, 2.6 * k, 0), cy - 2.6 * k, wz(c, 2.6 * k, 0), wx(c, -2.6 * k, 0), cy + 2.6 * k, wz(c, -2.6 * k, 0), 18);
            }
            // 13..27: they spin like a wheel inside a ring of light
            if (t >= 13 && t <= 27) {
                final double psi = 0.02 * (t - 12) * (t - 12);
                last[0] = psi;
                final Vector3f dA = planeDir(c, Math.cos(Math.PI / 4 + psi), Math.sin(Math.PI / 4 + psi));
                final Vector3f dB = planeDir(c, Math.cos(3 * Math.PI / 4 + psi), Math.sin(3 * Math.PI / 4 + psi));
                sw[0].to(wx(c, 0, 0), cy, wz(c, 0, 0), s, dA, t * 0.2, 2);
                sw[1].to(wx(c, 0, 0), cy, wz(c, 0, 0), s, dB, t * 0.2, 2);
                for (int i = 0; i < 28; i++) {
                    final double a = TAU * i / 28 + psi * 0.5;
                    c.dust(i % 2 == 0 ? ice : white, 1.0f, wx(c, Math.cos(a) * 1.9, 0), cy + Math.sin(a) * 1.9, wz(c, Math.cos(a) * 1.9, 0));
                }
                c.particle(Particle.CRIT, dA.x * half, cy + dA.y * half, dA.z * half);
                c.particle(Particle.CRIT, dB.x * half, cy + dB.y * half, dB.z * half);
                if (t % 4 == 0) c.sound(Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.7f, 0.8f + (t - 13) * 0.05f);
            }
            // 28..33: they swing down into the ground, crossed
            if (t >= 28 && t <= 33) {
                final double e = ease((t - 28) / 5.0);
                final double psi = last[0];
                final Vector3f wA = planeDir(c, Math.cos(Math.PI / 4 + psi), Math.sin(Math.PI / 4 + psi));
                final Vector3f wB = planeDir(c, Math.cos(3 * Math.PI / 4 + psi), Math.sin(3 * Math.PI / 4 + psi));
                final Vector3f dA = mix(wA, gA, e), dB = mix(wB, gB, e);
                // sword centre for a tip at (+-0.42 right, -0.15 up)
                final double cxA = 0.42 - 0.38 * half, cyA = -0.15 + 0.92 * half;
                sw[0].to(wx(c, lerp(0, cxA, e), 0), lerp(cy, cyA, e), wz(c, lerp(0, cxA, e), 0), s, dA, 0.3 * e, 1);
                sw[1].to(wx(c, lerp(0, -cxA, e), 0), lerp(cy, cyA, e), wz(c, lerp(0, -cxA, e), 0), s, dB, 0.3 * e, 1);
            }
            if (t == 33) {
                c.sound(Sound.ITEM_TRIDENT_HIT_GROUND, 1f, 0.7f);
                c.sound(Sound.BLOCK_ANVIL_LAND, 0.8f, 0.8f);
                c.sound(Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.2f);
                c.burst(Particle.CRIT, 0, 0.5, 0, 40, 0.4);
                c.burst(Particle.END_ROD, 0, 0.5, 0, 30, 0.3);
                c.particleData(Particle.BLOCK, c.groundBlock(), 0, 0.3, 0, 50, 0.6, 0.1, 0.6, 0.2);
            }
            if (t >= 33 && t <= 42) shockwave(c, t - 33, 0.55, 5, ice, Particle.END_ROD);
            // 34..45: they stand crossed and shimmer
            if (t > 33 && t <= 45) {
                if (t % 2 == 0) c.particle(Particle.END_ROD, wx(c, (c.rnd() - 0.5) * 1.2, 0), 0.9 + c.rnd() * 2, wz(c, (c.rnd() - 0.5) * 1.2, 0), 0, 0, 1, 0, 0.04);
                if (t % 4 == 0) c.dustRing(ice, 1.0f, 0.15, 1.2, 20, t * 0.2);
            }
            // 46..49: they fade
            if (t >= 46 && t <= 49) {
                final double f = (t - 45) / 4.0;
                final double cxA = 0.42 - 0.38 * half, cyA = -0.15 + 0.92 * half;
                sw[0].to(wx(c, cxA, 0), cyA + f * 2, wz(c, cxA, 0), Math.max(0.1, s * (1 - f)), gA, 0.3 + t * 0.4, 1);
                sw[1].to(wx(c, -cxA, 0), cyA + f * 2, wz(c, -cxA, 0), Math.max(0.1, s * (1 - f)), gB, 0.3 + t * 0.4, 1);
            }
            if (t == 47) c.burst(Particle.END_ROD, 0, 1.8, 0, 40, 0.3);
        });
    }

    // ------------------------------------------------------------------ 6. Frost Blade

    private static KillAnimation frostBlade() {
        final double s = 4.6, restY = HALF * s - 0.8, startY = 15;
        final Color ice = Color.fromRGB(170, 230, 255), white = Color.fromRGB(245, 252, 255);
        final BlockData crackBlock = Material.LIGHT_BLUE_CONCRETE.createBlockData();
        final BlockData iceData = Material.PACKED_ICE.createBlockData();
        final int crystals = 7;
        return make("frostblade", "&b&lFrost Blade", Material.DIAMOND_SWORD,
                "A giant frozen sword shatters the ground into ice and grows crystals.", 52, (c, t) -> {
            final Sword[] sw = c.state("sw", () -> new Sword[1]);
            final Cracks[] ck = c.state("ck", () -> new Cracks[1]);
            final Sword[] cr = c.state("cr", () -> new Sword[crystals]);
            final Vector3f down = vec(0, -1, 0);

            if (t == 0) {
                sw[0] = new Sword(c, Material.DIAMOND_SWORD, true, 0, startY, 0, s, down);
                ck[0] = new Cracks(c, crackBlock, 8, 5.0, 0.18);
                c.sound(Sound.ITEM_ELYTRA_FLYING, 1f, 0.5f);
            }
            if (t >= 1 && t <= 11) {
                final double f = (t - 1) / 10.0;
                final double y = lerp(startY, restY, f * f);
                sw[0].to(0, y, 0, s, down, t * 0.4, 1);
                along(c, Particle.SNOWFLAKE, 0, y, 0, down, s, 8);
                along(c, Particle.END_ROD, 0, y, 0, down, s, 4);
                dustAlong(c, ice, 1.6f, 0, y, 0, down, s, 6);
            }
            if (t == 11) {
                c.sound(Sound.BLOCK_GLASS_BREAK, 1f, 0.6f);
                c.sound(Sound.ITEM_TRIDENT_THUNDER, 1f, 0.8f);
                c.sound(Sound.BLOCK_AMETHYST_CLUSTER_BREAK, 1f, 0.7f);
                c.burst(Particle.SNOWFLAKE, 0, 0.5, 0, 80, 0.4);
                c.burst(Particle.END_ROD, 0, 0.5, 0, 40, 0.4);
                c.particleData(Particle.BLOCK, iceData, 0, 0.4, 0, 80, 1.2, 0.2, 1.2, 0.25);
                // the crystals start to grow
                for (int i = 0; i < crystals; i++) {
                    final double a = TAU * i / crystals + 0.4;
                    final double r = 1.7 + c.noise(i, 5) * 1.5;
                    cr[i] = new Sword(c, Material.PRISMARINE_CRYSTALS, true, Math.cos(a) * r, 0.05, Math.sin(a) * r, 0.05, vec(0, 1, 0));
                }
            }
            if (t >= 11) ck[0].grow(t, 11);
            if (t >= 11 && t <= 23) shockwave(c, t - 11, 0.6, 7.5, ice, Particle.SNOWFLAKE);
            // crystals grow one after another
            for (int i = 0; i < crystals; i++) {
                final int g = 13 + i;
                if (cr[i] != null && t >= g && t <= g + 4) {
                    final double a = TAU * i / crystals + 0.4;
                    final double r = 1.7 + c.noise(i, 5) * 1.5;
                    final double size = 1.5 * easeOut((t - g + 1) / 5.0) + 0.05;
                    final Quaternionf q1 = new Quaternionf().rotateY((float) (c.facingAngle() + c.noise(i, 6) - 0.5)).rotateZ((float) ((c.noise(i, 7) - 0.5) * 0.4));
                    final Quaternionf q2 = new Quaternionf().rotateY((float) Math.PI / 2).mul(q1);
                    cr[i].to(Math.cos(a) * r, size * 0.5 - 0.05, Math.sin(a) * r, size, q1, q2, 2);
                    if (t == g) c.burst(Particle.SNOWFLAKE, Math.cos(a) * r, 0.4, Math.sin(a) * r, 8, 0.1);
                }
            }
            // the sword stands in the ice
            if (t > 11 && t < 38) {
                sw[0].to(0, restY, 0, s, down, 4.4 + t * 0.03, 2);
                c.particle(Particle.SNOWFLAKE, 0, 4.5, 0, 3, 3, 1, 3, 0);
                if (t % 3 == 0) along(c, Particle.END_ROD, 0, restY, 0, down, s, 6);
                if (t % 2 == 0) ck[0].sparkle(Particle.SNOWFLAKE, 3);
                if (t % 6 == 0) c.dustRing(white, 1.1f, 0.15, 2.6, 28, t * 0.1);
            }
            // it shatters
            if (t == 38) {
                c.sound(Sound.BLOCK_GLASS_BREAK, 1f, 1.2f);
                c.sound(Sound.BLOCK_AMETHYST_CLUSTER_BREAK, 1f, 1.0f);
                c.particleData(Particle.BLOCK, iceData, 0, restY, 0, 90, 0.5, 2.0, 0.5, 0.35);
                c.burst(Particle.SNOWFLAKE, 0, restY, 0, 60, 0.4);
                c.burst(Particle.END_ROD, 0, restY, 0, 40, 0.35);
                sw[0].to(0, restY, 0, 0.05, down, 0, 2);
                for (int i = 0; i < crystals; i++) {
                    if (cr[i] == null) continue;
                    final double a = TAU * i / crystals + 0.4;
                    final double r = 1.7 + c.noise(i, 5) * 1.5;
                    cr[i].to(Math.cos(a) * r, 0.1, Math.sin(a) * r, 0.05, new Quaternionf(), new Quaternionf(), 3);
                    c.particleData(Particle.BLOCK, iceData, Math.cos(a) * r, 0.6, Math.sin(a) * r, 15, 0.2, 0.3, 0.2, 0.12);
                }
                ck[0].fade(10);
            }
            if (t >= 38 && t <= 46) c.particle(Particle.SNOWFLAKE, 0, 2.5, 0, 6, 2.5, 1.2, 2.5, 0);
        });
    }

    // ------------------------------------------------------------------ 7. Hell Blade

    private static KillAnimation hellBlade() {
        final double s = 5.0, half = HALF * s;
        final Color orange = Color.fromRGB(255, 140, 30);
        final BlockData crackBlock = Material.ORANGE_CONCRETE.createBlockData();
        return make("hellblade", "&c&lHellblade", Material.NETHERITE_SWORD,
                "A burning sword dives out of the sky at an angle and sets the ground on fire.", 54, (c, t) -> {
            final Sword[] sw = c.state("sw", () -> new Sword[1]);
            final Cracks[] ck = c.state("ck", () -> new Cracks[1]);
            // the sword comes from the killer's side and dives towards the victim
            final Vector3f dir = vec(-c.faceX() * 0.55, -0.83, -c.faceZ() * 0.55).normalize();
            final double endX = -dir.x * half + 0.0, endY = -0.5 - dir.y * half, endZ = -dir.z * half;
            final double dist = 20;
            final double startX = endX - dir.x * dist, startY = endY - dir.y * dist, startZ = endZ - dir.z * dist;

            if (t == 0) {
                sw[0] = new Sword(c, Material.NETHERITE_SWORD, true, startX, startY, startZ, s, dir);
                ck[0] = new Cracks(c, crackBlock, 7, 5.0, 0.24);
                c.sound(Sound.ENTITY_BLAZE_SHOOT, 1f, 0.6f);
            }
            if (t >= 1 && t <= 11) {
                final double f = easeIn((t - 1) / 10.0);
                final double x = lerp(startX, endX, f), y = lerp(startY, endY, f), z = lerp(startZ, endZ, f);
                sw[0].to(x, y, z, s, dir, t * 0.6, 1);
                along(c, Particle.FLAME, x, y, z, dir, s, 10);
                along(c, Particle.LARGE_SMOKE, x, y, z, dir, s, 3);
                // a long fiery tail behind the hilt
                final double hx = x - dir.x * half, hy = y - dir.y * half, hz = z - dir.z * half;
                c.line(Particle.FLAME, hx, hy, hz, hx - dir.x * 6, hy - dir.y * 6, hz - dir.z * 6, 10);
                if (t % 2 == 0) c.particle(Particle.LAVA, hx, hy, hz);
                if (t == 3) c.sound(Sound.ENTITY_PHANTOM_SWOOP, 1f, 0.5f);
            }
            if (t == 11) {
                c.sound(Sound.ENTITY_GENERIC_EXPLODE, 1.2f, 0.6f);
                c.sound(Sound.ITEM_TRIDENT_THUNDER, 1f, 0.7f);
                c.sound(Sound.BLOCK_ANVIL_LAND, 1f, 0.5f);
                c.sound(Sound.ENTITY_BLAZE_SHOOT, 1f, 0.5f);
                c.particle(Particle.EXPLOSION, 0, 0.5, 0);
                c.particle(Particle.EXPLOSION, 0.8, 0.4, 0.5);
                c.particle(Particle.EXPLOSION, -0.7, 0.4, -0.6);
                c.burst(Particle.FLAME, 0, 0.5, 0, 90, 0.45);
                c.burst(Particle.LAVA, 0, 0.5, 0, 25, 0.3);
                c.burst(Particle.LARGE_SMOKE, 0, 0.5, 0, 30, 0.25);
                c.particleData(Particle.BLOCK, c.groundBlock(), 0, 0.3, 0, 90, 1.3, 0.1, 1.3, 0.25);
            }
            if (t >= 11) ck[0].grow(t, 11);
            if (t >= 11 && t <= 23) {
                shockwave(c, t - 11, 0.6, 7.5, orange, Particle.FLAME);
                c.ring(Particle.LARGE_SMOKE, 0.2, (t - 11) * 0.5, 8);
            }
            // the sword burns
            if (t > 11 && t < 40) {
                sw[0].to(endX, endY, endZ, s, dir, 6 + t * 0.08, 2);
                along(c, Particle.FLAME, endX, endY, endZ, dir, s, 8);
                if (t % 2 == 0) along(c, Particle.SMALL_FLAME, endX, endY, endZ, dir, s, 6);
                if (t % 4 == 0) c.particle(Particle.LAVA, endX, endY + half * 0.8, endZ);
                for (int k = 0; k < 2; k++) {
                    final double a = t * 0.3 + k * Math.PI;
                    final double h = ((t - 12) * 0.22 + k * 2.4) % 5.0;
                    c.particle(Particle.FLAME, Math.cos(a) * 1.4, h, Math.sin(a) * 1.4, 0, 0, 1, 0, 0.02);
                }
                if (t % 2 == 0) ck[0].sparkle(Particle.FLAME, 5);
                if (t % 3 == 0) {
                    for (int k = 0; k < 10; k++) {
                        final double a = TAU * k / 10 + t * 0.2;
                        c.particle(Particle.FLAME, Math.cos(a) * 2.5, 0.1, Math.sin(a) * 2.5, 0, 0, 1, 0, 0.03);
                    }
                }
            }
            // it burns out
            if (t == 40) {
                c.sound(Sound.BLOCK_FIRE_EXTINGUISH, 1f, 0.7f);
                c.sound(Sound.ENTITY_GENERIC_EXPLODE, 0.7f, 1.1f);
                c.burst(Particle.FLAME, endX, endY, endZ, 70, 0.4);
                c.burst(Particle.LARGE_SMOKE, endX, endY, endZ, 25, 0.2);
                sw[0].to(endX, endY, endZ, 0.05, dir, 0, 3);
                ck[0].fade(10);
            }
            if (t >= 40 && t <= 48) c.particle(Particle.LARGE_SMOKE, 0, 0.5 + (t - 40) * 0.3, 0, 3, 1.5, 0.3, 1.5, 0.01);
        });
    }

    // ------------------------------------------------------------------ 8. Sakura Blade

    private static KillAnimation sakuraBlade() {
        final double s = 2.6, half = HALF * s;
        final Color pink = Color.fromRGB(255, 175, 210), light = Color.fromRGB(255, 225, 240);
        return make("sakurablade", "&d&lSakura Blade", Material.IRON_SWORD,
                "A katana drifts down in a storm of cherry petals, slashes three times and strikes.", 56, (c, t) -> {
            final Sword[] sw = c.state("sw", () -> new Sword[1]);
            final double rotX = c.rightX(), rotZ = c.rightZ();

            // petals spiral up around the place
            if (t < 44) {
                for (int k = 0; k < 2; k++) {
                    final double a = t * 0.4 + k * Math.PI;
                    final double h = (t * 0.12 + k * 1.8) % 3.6;
                    final double r = 0.9 + h * 0.25;
                    c.particle(Particle.CHERRY_LEAVES, Math.cos(a) * r, h, Math.sin(a) * r);
                }
            }
            if (t <= 16) c.dustRing(pink, 1.0f, 0.1, Math.min(2.2, 0.4 + t * 0.15), 28, t * 0.15);
            if (t == 0) {
                sw[0] = new Sword(c, Material.IRON_SWORD, true, 0, 8, 0, s, vec(0, -1, 0));
                c.sound(Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.5f);
            }
            // 1..22: it drifts down like a leaf
            if (t >= 1 && t <= 22) {
                final double f = easeOut(t / 22.0);
                final double y = lerp(8, 3.2, f);
                final double sway = Math.sin(t * 0.35) * 0.25 * (1 - f * 0.6);
                final Vector3f dir = planeDir(c, sway, -1);
                sw[0].to(0, y + Math.sin(t * 0.2) * 0.1, 0, s, dir, t * 0.12, 2);
                c.particle(Particle.CHERRY_LEAVES, (c.rnd() - 0.5) * 0.6, y + half * 0.5, (c.rnd() - 0.5) * 0.6);
                if (t % 3 == 0) c.particle(Particle.END_ROD, 0, y - half, 0);
            }
            // 23..: three slashes, each in the plane the killer looks at
            final int[] st = {24, 29, 34};
            final double[][] arc = {{150, 30}, {30, 150}, {125, -55}};
            final double[] rad = {2.6, 2.2, 3.0};
            final double[] tilt = {0, -20, 25};
            for (int i = 0; i < 3; i++) {
                final int a0 = st[i];
                if (t >= a0 && t <= a0 + 3) {
                    final double f = (t - a0) / 3.0;
                    final double phi = Math.toRadians(lerp(arc[i][0], arc[i][1], ease(f)) + tilt[i]);
                    final Vector3f dir = planeDir(c, Math.cos(phi), Math.sin(phi));
                    sw[0].to(0, 2.4, 0, s, dir, 0.5, 1);
                    c.particle(Particle.END_ROD, Math.cos(phi) * half * rotX, 2.4 + Math.sin(phi) * half, Math.cos(phi) * half * rotZ);
                }
                if (t == a0 + 1) {
                    // the slash: a crescent of light
                    final double p0 = Math.toRadians(arc[i][0] + tilt[i]), p1 = Math.toRadians(arc[i][1] + tilt[i]);
                    final int steps = 18;
                    for (int j = 0; j <= steps; j++) {
                        final double p = lerp(p0, p1, j / (double) steps);
                        final double a = Math.cos(p) * rad[i], h = 2.4 + Math.sin(p) * rad[i];
                        c.dust(j % 2 == 0 ? pink : light, 1.5f, a * rotX, h, a * rotZ);
                        if (j % 3 == 0) c.particle(Particle.END_ROD, a * rotX, h, a * rotZ);
                        if (j % 4 == 0) c.particle(Particle.CHERRY_LEAVES, a * rotX, h, a * rotZ);
                    }
                    final double mid = (p0 + p1) / 2;
                    c.particle(Particle.SWEEP_ATTACK, Math.cos(mid) * rad[i] * rotX, 2.4 + Math.sin(mid) * rad[i], Math.cos(mid) * rad[i] * rotZ);
                    c.sound(Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1f, 1.1f + i * 0.15f);
                }
            }
            // 38..41: the strike
            if (t >= 38 && t <= 41) {
                final double f = (t - 37) / 4.0;
                final double y = lerp(2.4, half - 0.35, f * f);
                sw[0].to(0, y, 0, s, vec(0, -1, 0), 0.8, 1);
                along(c, Particle.END_ROD, 0, y, 0, vec(0, -1, 0), s, 6);
            }
            if (t == 41) {
                c.sound(Sound.ITEM_TRIDENT_HIT_GROUND, 1f, 0.8f);
                c.sound(Sound.ENTITY_PLAYER_ATTACK_STRONG, 1f, 0.8f);
                c.sound(Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 0.9f);
                c.burst(Particle.CHERRY_LEAVES, 0, 0.5, 0, 70, 0.35);
                c.burst(Particle.END_ROD, 0, 0.5, 0, 30, 0.3);
                c.particleData(Particle.BLOCK, c.groundBlock(), 0, 0.3, 0, 40, 0.6, 0.1, 0.6, 0.18);
            }
            if (t >= 41 && t <= 50) {
                shockwave(c, t - 41, 0.6, 5.5, pink, Particle.CHERRY_LEAVES);
                c.particle(Particle.CHERRY_LEAVES, 0, 4, 0, 4, 2.5, 0.8, 2.5, 0);
            }
            if (t > 41 && t < 50) {
                sw[0].to(0, half - 0.35, 0, s, vec(0, -1, 0), 0.8 + t * 0.03, 2);
                if (t % 3 == 0) c.particle(Particle.END_ROD, 0, half + 0.5, 0, 0, 0, 1, 0, 0.05);
            }
            // it dissolves into petals
            if (t >= 50 && t <= 55) {
                final double f = (t - 50) / 5.0;
                sw[0].to(0, half - 0.35 + f * 2.5, 0, Math.max(0.1, s * (1 - f)), vec(0, -1, 0), 1 + t * 0.4, 1);
            }
            if (t == 52) {
                c.burst(Particle.CHERRY_LEAVES, 0, 2.2, 0, 50, 0.25);
                c.burst(Particle.END_ROD, 0, 2.2, 0, 25, 0.25);
                c.sound(Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.4f);
            }
        });
    }

    // ------------------------------------------------------------------ 9. Thunder Blade

    /** A jagged bolt of lightning made of particles. */
    private static void bolt(AnimationContext c, double x0, double y0, double z0, double x1, double y1, double z1, int segments, double jitter) {
        double px = x0, py = y0, pz = z0;
        for (int i = 1; i <= segments; i++) {
            final double f = i / (double) segments;
            final double j = i == segments ? 0 : jitter;
            final double nx = lerp(x0, x1, f) + (c.rnd() - 0.5) * j;
            final double ny = lerp(y0, y1, f);
            final double nz = lerp(z0, z1, f) + (c.rnd() - 0.5) * j;
            c.line(Particle.ELECTRIC_SPARK, px, py, pz, nx, ny, nz, 4);
            c.dustLine(Color.fromRGB(255, 255, 200), 1.2f, px, py, pz, nx, ny, nz, 3);
            px = nx;
            py = ny;
            pz = nz;
        }
    }

    /** Electric arcs crawling over the ground away from the centre. */
    private static void groundArcs(AnimationContext c, int count, double reach) {
        for (int k = 0; k < count; k++) {
            double ang = c.rnd() * TAU;
            double x = 0, z = 0;
            final int n = 4;
            for (int i = 0; i < n; i++) {
                ang += (c.rnd() - 0.5) * 1.1;
                final double len = reach / n * (0.7 + c.rnd() * 0.6);
                final double nx = x + Math.cos(ang) * len, nz = z + Math.sin(ang) * len;
                c.line(Particle.ELECTRIC_SPARK, x, 0.12, z, nx, 0.12, nz, 4);
                x = nx;
                z = nz;
            }
        }
    }

    private static KillAnimation thunderBlade() {
        final double s = 3.6, half = HALF * s, restY = half - 0.7;
        final Color yellow = Color.fromRGB(255, 240, 120);
        final BlockData scorch = Material.BLACK_CONCRETE.createBlockData();
        final int[] strikes = {12, 21, 30};
        return make("thunderblade", "&e&lThunder Blade", Material.LIGHTNING_ROD,
                "A sword is driven into the ground and calls down three bolts of lightning.", 54, (c, t) -> {
            final Sword[] sw = c.state("sw", () -> new Sword[1]);
            final Cracks[] ck = c.state("ck", () -> new Cracks[1]);
            final Vector3f down = vec(0, -1, 0);

            if (t == 0) {
                sw[0] = new Sword(c, Material.DIAMOND_SWORD, true, 0, 13, 0, s, down);
                ck[0] = new Cracks(c, scorch, 6, 4.0, 0.14);
                c.sound(Sound.ITEM_ELYTRA_FLYING, 1f, 0.6f);
            }
            if (t >= 1 && t <= 7) {
                final double f = (t - 1) / 6.0;
                final double y = lerp(13, restY, f * f);
                sw[0].to(0, y, 0, s, down, t * 0.5, 1);
                along(c, Particle.ELECTRIC_SPARK, 0, y, 0, down, s, 8);
            }
            if (t == 7) {
                c.sound(Sound.ITEM_TRIDENT_HIT_GROUND, 1f, 0.7f);
                c.sound(Sound.BLOCK_ANVIL_LAND, 1f, 1.2f);
                c.burst(Particle.ELECTRIC_SPARK, 0, 0.4, 0, 40, 0.4);
                c.particleData(Particle.BLOCK, c.groundBlock(), 0, 0.3, 0, 50, 0.8, 0.1, 0.8, 0.2);
            }
            // the sword crackles
            if (t > 7 && t < 40) {
                final double shake = t > 10 ? (c.rnd() - 0.5) * 0.06 : 0;
                sw[0].to(shake, restY, shake, s, down, 3.5 + t * 0.1, 1);
                if (t % 2 == 0) {
                    along(c, Particle.ELECTRIC_SPARK, 0, restY, 0, down, s, 5);
                    c.particle(Particle.ELECTRIC_SPARK, (c.rnd() - 0.5) * 1.6, restY + (c.rnd() - 0.2) * half, (c.rnd() - 0.5) * 1.6);
                }
            }
            // three bolts
            for (int i = 0; i < strikes.length; i++) {
                final int st = strikes[i];
                if (t == st) {
                    if (i == 0) c.world().strikeLightningEffect(c.location());
                    c.sound(Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 1f, 1.2f - i * 0.15f);
                    bolt(c, (c.rnd() - 0.5) * 1.2, 18, (c.rnd() - 0.5) * 1.2, 0, restY + half, 0, 9, 1.4);
                    groundArcs(c, 6, 4.2);
                    c.burst(Particle.ELECTRIC_SPARK, 0, restY + half, 0, 40, 0.5);
                    c.burst(Particle.END_ROD, 0, restY + half, 0, 12, 0.3);
                    if (i == 0) ck[0].grow(t, t);
                }
                if (t > st && t <= st + 6) {
                    c.dustRing(yellow, 1.3f, 0.15, (t - st) * 0.7, (int) ((t - st) * 6) + 8, t * 0.4);
                    if (i > 0 && t == st + 1) groundArcs(c, 4, 3.5);
                }
            }
            if (t >= 12) ck[0].grow(t, 12);
            if (t == 36) c.sound(Sound.BLOCK_BEACON_POWER_SELECT, 1f, 2f);
            if (t >= 33 && t < 38) c.burst(Particle.ELECTRIC_SPARK, 0, restY, 0, 6, 0.3);
            // the final discharge
            if (t == 38) {
                c.world().strikeLightningEffect(c.location());
                c.sound(Sound.ENTITY_GENERIC_EXPLODE, 1f, 0.9f);
                c.sound(Sound.ITEM_TRIDENT_THUNDER, 1f, 1.0f);
                c.particle(Particle.EXPLOSION, 0, 0.5, 0);
                c.burst(Particle.ELECTRIC_SPARK, 0, restY, 0, 90, 0.8);
                c.burst(Particle.END_ROD, 0, restY, 0, 40, 0.5);
                rays(c, Particle.ELECTRIC_SPARK, 10, 0.5, 6, 0.2);
                bolt(c, 0.3, 18, 0.2, 0, restY + half, 0, 9, 1.6);
                sw[0].to(0, restY, 0, 0.05, down, 0, 3);
                ck[0].fade(8);
            }
            if (t >= 38 && t <= 48) shockwave(c, t - 38, 0.7, 7, yellow, Particle.ELECTRIC_SPARK);
        });
    }

    // ------------------------------------------------------------------ 10. Soul Reaper

    private static KillAnimation soulReaper() {
        final double s = 4.0, half = HALF * s, restY = half - 0.8, hoverY = 5.2;
        final Color cyan = Color.fromRGB(90, 230, 255), dark = Color.fromRGB(20, 70, 110);
        final BlockData crackBlock = Material.CYAN_CONCRETE.createBlockData();
        return make("soulreaper", "&3&lSoul Reaper", Material.SOUL_LANTERN,
                "A spectral sword gathers the souls around it, strikes down and sets them free.", 56, (c, t) -> {
            final Sword[] sw = c.state("sw", () -> new Sword[1]);
            final Cracks[] ck = c.state("ck", () -> new Cracks[1]);
            final Vector3f down = vec(0, -1, 0);

            if (t == 0) {
                sw[0] = new Sword(c, Material.NETHERITE_SWORD, true, 0, hoverY, 0, 0.2, down);
                ck[0] = new Cracks(c, crackBlock, 6, 4.2, 0.16);
                c.sound(Sound.PARTICLE_SOUL_ESCAPE, 1f, 0.7f);
                c.sound(Sound.ENTITY_VEX_AMBIENT, 0.8f, 0.5f);
            }
            // the seal and the sword appear
            if (t <= 24) {
                final double r = Math.min(2.6, 0.5 + t * 0.12);
                c.dustRing(cyan, 1.1f, 0.1, r, 30, t * 0.18);
                c.dustRing(dark, 1.4f, 0.12, r * 0.65, 22, -t * 0.22);
            }
            if (t >= 1 && t <= 10) sw[0].to(0, hoverY, 0, lerp(0.2, s, ease(t / 10.0)), down, t * 0.3, 2);
            // souls are drawn into the sword
            if (t >= 2 && t <= 21) {
                for (int k = 0; k < 3; k++) {
                    final double a = t * 0.55 + k * TAU / 3;
                    final double f = ((t * 0.07) + k * 0.33) % 1.0;
                    final double r = 2.6 * (1 - f) + 0.2;
                    c.particle(Particle.SOUL, Math.cos(a) * r, 0.2 + f * (hoverY - 0.5), Math.sin(a) * r);
                }
                if (t % 3 == 0) c.particle(Particle.SCULK_SOUL, (c.rnd() - 0.5) * 3, 0.3, (c.rnd() - 0.5) * 3, 0, 0, 1, 0, 0.12);
            }
            if (t > 10 && t <= 21) sw[0].to(0, hoverY + Math.sin(t * 0.5) * 0.1, 0, s, down, t * 0.3, 2);
            if (t == 20) c.sound(Sound.ITEM_TRIDENT_RIPTIDE_3, 1f, 0.6f);
            // the strike
            if (t >= 22 && t <= 25) {
                final double f = (t - 21) / 4.0;
                final double y = lerp(hoverY, restY, f * f);
                sw[0].to(0, y, 0, s, down, 3.5, 1);
                along(c, Particle.SOUL_FIRE_FLAME, 0, y, 0, down, s, 8);
            }
            if (t == 25) {
                c.sound(Sound.ENTITY_WITHER_BREAK_BLOCK, 0.8f, 0.8f);
                c.sound(Sound.ITEM_TRIDENT_THUNDER, 1f, 0.7f);
                c.sound(Sound.BLOCK_ANVIL_LAND, 0.8f, 0.6f);
                c.burst(Particle.SOUL_FIRE_FLAME, 0, 0.5, 0, 70, 0.35);
                c.burst(Particle.SCULK_SOUL, 0, 0.5, 0, 40, 0.25);
                c.particleData(Particle.BLOCK, c.groundBlock(), 0, 0.3, 0, 80, 1.1, 0.1, 1.1, 0.22);
            }
            if (t >= 25) ck[0].grow(t, 25);
            if (t >= 25 && t <= 36) shockwave(c, t - 25, 0.6, 7, cyan, Particle.SOUL_FIRE_FLAME);
            // the souls are released
            if (t > 25 && t < 44) {
                sw[0].to(0, restY, 0, s, down, 3.5 + t * 0.05, 2);
                for (int k = 0; k < 3; k++) {
                    final double a = t * 0.4 + k * TAU / 3;
                    final double h = ((t - 26) * 0.25 + k * 1.7) % 7;
                    final double r = 0.6 + h * 0.18;
                    c.particle(Particle.SOUL, Math.cos(a) * r, h, Math.sin(a) * r, 0, 0, 1, 0, 0.03);
                }
                if (t % 2 == 0) along(c, Particle.SOUL_FIRE_FLAME, 0, restY, 0, down, s, 6);
                if (t % 3 == 0) ck[0].sparkle(Particle.SOUL_FIRE_FLAME, 4);
                if (t % 6 == 0) c.dustRing(cyan, 1.0f, 0.15, 2.3, 26, t * 0.1);
            }
            // the sword turns into souls and flies away
            if (t == 44) {
                c.sound(Sound.PARTICLE_SOUL_ESCAPE, 1f, 0.9f);
                ck[0].fade(10);
            }
            if (t >= 44 && t <= 54) {
                final double f = (t - 44) / 10.0;
                final double y = restY + f * f * 9;
                sw[0].to(0, y, 0, Math.max(0.2, s * (1 - f * 0.9)), down, 5 + t * 0.4, 2);
                c.particle(Particle.SOUL, (c.rnd() - 0.5) * 1.2, y, (c.rnd() - 0.5) * 1.2, 0, 0, 1, 0, 0.08);
                c.particle(Particle.SOUL_FIRE_FLAME, (c.rnd() - 0.5), y, (c.rnd() - 0.5), 0, 0, 1, 0, 0.05);
            }
            if (t == 54) {
                c.burst(Particle.SOUL, 0, 9, 0, 40, 0.2);
                c.burst(Particle.SCULK_SOUL, 0, 9, 0, 20, 0.15);
            }
        });
    }

    // ------------------------------------------------------------------ 11. Void Blade

    private static KillAnimation voidBlade() {
        final double s = 3.2, half = HALF * s, restY = half - 0.6;
        final Color violet = Color.fromRGB(160, 70, 255), magenta = Color.fromRGB(230, 120, 255);
        final BlockData crackBlock = Material.PURPLE_CONCRETE.createBlockData();
        final double riftH = 4.4, riftW = 1.3;
        return make("voidblade", "&5&lVoid Blade", Material.ENDER_EYE,
                "A sword is driven into the ground and tears a rift in space.", 58, (c, t) -> {
            final Sword[] sw = c.state("sw", () -> new Sword[1]);
            final Cracks[] ck = c.state("ck", () -> new Cracks[1]);
            final Vector3f down = vec(0, -1, 0);

            if (t == 0) {
                sw[0] = new Sword(c, Material.NETHERITE_SWORD, true, 0, 8.5, 0, s, down);
                ck[0] = new Cracks(c, crackBlock, 6, 4.4, 0.2);
                c.sound(Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 0.6f);
            }
            // seal
            if (t <= 18) {
                final double r = Math.min(2.4, 0.4 + t * 0.12);
                c.dustRing(violet, 1.2f, 0.1, r, 30, t * 0.2);
                c.dustRing(magenta, 0.9f, 0.1, r * 0.55, 20, -t * 0.25);
                c.particle(Particle.PORTAL, 0, 1.5, 0, 8, 1.4, 1.2, 1.4, 0.6);
            }
            if (t >= 1 && t <= 14) {
                final double y = lerp(8.5, 4.4, ease(t / 14.0));
                sw[0].to(0, y, 0, s, down, t * 0.25, 2);
                along(c, Particle.END_ROD, 0, y, 0, down, s, 4);
                c.dust(violet, 1.5f, (c.rnd() - 0.5) * 1.0, y + (c.rnd() - 0.5) * 2, (c.rnd() - 0.5) * 1.0);
            }
            if (t >= 15 && t <= 18) {
                final double f = (t - 14) / 4.0;
                final double y = lerp(4.4, restY, f * f);
                sw[0].to(0, y, 0, s, down, 3.5, 1);
                along(c, Particle.PORTAL, 0, y, 0, down, s, 8);
            }
            if (t == 18) {
                c.sound(Sound.ITEM_TRIDENT_THUNDER, 0.8f, 0.6f);
                c.sound(Sound.BLOCK_END_PORTAL_SPAWN, 0.6f, 1.4f);
                c.sound(Sound.BLOCK_ANVIL_LAND, 0.8f, 0.5f);
                c.burst(Particle.PORTAL, 0, 0.5, 0, 90, 0.9);
                c.burst(Particle.END_ROD, 0, 0.5, 0, 30, 0.35);
                c.particleData(Particle.BLOCK, c.groundBlock(), 0, 0.3, 0, 70, 1.1, 0.1, 1.1, 0.22);
            }
            if (t >= 18) ck[0].grow(t, 18);
            if (t >= 18 && t <= 29) shockwave(c, t - 18, 0.6, 7, violet, Particle.PORTAL);

            // the rift: a tall slit in the plane the killer looks at, behind the sword
            final double open = t < 44 ? ease((t - 19) / 9.0) : 1 - ease((t - 44) / 8.0);
            if (t >= 19 && t <= 52 && open > 0.02) {
                final int n = 14;
                final double bx = 0, bz = 0;
                for (int j = 0; j <= n; j++) {
                    final double v = j / (double) n;
                    final double y = 0.3 + v * riftH;
                    final double w = riftW * open * Math.pow(Math.sin(Math.PI * v), 0.8) * (1 + 0.06 * Math.sin(t * 0.7 + j));
                    for (int side = -1; side <= 1; side += 2) {
                        c.dust(j % 2 == 0 ? violet : magenta, 1.3f, wx(c, side * w, -0.8) + bx, y, wz(c, side * w, -0.8) + bz);
                    }
                    if (j % 2 == 0) c.particle(Particle.PORTAL, wx(c, 0, -0.8), y, wz(c, 0, -0.8), 3, w * 0.6, 0.15, 0.1, 0.5);
                    if (j % 4 == 0) c.particle(Particle.END_ROD, wx(c, (c.rnd() - 0.5) * w, -0.8), y, wz(c, (c.rnd() - 0.5) * w, -0.8), 0, 0, 0.4, 0, 0.05);
                }
                if (t % 6 == 0) c.sound(Sound.BLOCK_PORTAL_AMBIENT, 0.5f, 1.4f);
            }
            if (t > 18 && t < 48) {
                sw[0].to(0, restY, 0, s, down, 3.5 + t * 0.04, 2);
                if (t % 2 == 0) along(c, Particle.PORTAL, 0, restY, 0, down, s, 6);
                if (t % 3 == 0) ck[0].sparkle(Particle.PORTAL, 4);
                if (t % 6 == 0) c.dustRing(violet, 1.0f, 0.15, 2.4, 26, t * 0.1);
            }
            // the rift closes, the sword is sucked in
            if (t == 44) {
                c.sound(Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 0.5f);
                ck[0].fade(10);
            }
            if (t >= 48 && t <= 56) {
                final double f = (t - 48) / 8.0;
                sw[0].to(wx(c, 0, -0.8) * f, restY + f * 2.4, wz(c, 0, -0.8) * f, Math.max(0.1, s * (1 - f)), down, 4 + t * 0.5, 2);
            }
            if (t == 56) {
                c.burst(Particle.PORTAL, wx(c, 0, -0.8), 2.5, wz(c, 0, -0.8), 80, 0.9);
                c.burst(Particle.END_ROD, wx(c, 0, -0.8), 2.5, wz(c, 0, -0.8), 30, 0.3);
                c.sound(Sound.BLOCK_END_PORTAL_SPAWN, 0.5f, 1.8f);
            }
        });
    }

    // ------------------------------------------------------------------ 12. Sword Halo

    private static KillAnimation swordHalo() {
        final int n = 7;
        final double s = 1.8, half = HALF * s;
        final double ringR = 2.6, ringY = 5.2;
        final Color gold = Color.fromRGB(255, 225, 120), white = Color.fromRGB(255, 255, 240);
        final Material[] mats = {Material.GOLDEN_SWORD, Material.DIAMOND_SWORD, Material.NETHERITE_SWORD};
        return make("swordhalo", "&f&lSword Halo", Material.GOLDEN_SWORD,
                "Seven swords form a halo over the victim and all strike the same point.", 58, (c, t) -> {
            final Sword[] sw = c.state("sw", () -> new Sword[n]);
            final double rot = Math.min(t, 28) * 0.05;

            if (t == 0) c.sound(Sound.BLOCK_BEACON_ACTIVATE, 1f, 1.6f);
            // the ring of light
            if (t < 32) {
                final double grow = ease(t / 10.0);
                for (int i = 0; i < 36; i++) {
                    final double a = TAU * i / 36 + rot;
                    c.dust(i % 2 == 0 ? gold : white, 1.0f, wx(c, Math.cos(a) * ringR * grow, 0), ringY + Math.sin(a) * ringR * grow, wz(c, Math.cos(a) * ringR * grow, 0));
                }
                if (t % 3 == 0) c.dustRing(gold, 1.0f, 0.1, 1.6, 22, t * 0.2);
            }
            for (int i = 0; i < n; i++) {
                final double phi = TAU * i / n + rot;
                final double a = Math.cos(phi) * ringR, h = ringY + Math.sin(phi) * ringR;
                final double px = wx(c, a, 0), pz = wz(c, a, 0);
                final Vector3f aim = vec(-px, 0.1 - h, -pz).normalize();
                final int launch = 30 + 2 * i;
                final int born = 2 * i;
                if (t == born) {
                    sw[i] = new Sword(c, mats[i % mats.length], true, px, h, pz, 0.2, aim);
                    c.sound(Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.7f, 1.0f + i * 0.1f);
                }
                if (sw[i] == null) continue;
                final double stabX = -aim.x * half, stabY = 0.05 - aim.y * half, stabZ = -aim.z * half;
                if (t > born && t <= born + 3)
                    sw[i].to(px, h, pz, lerp(0.2, s, (t - born) / 3.0), aim, t * 0.3, 1);
                if (t > born + 3 && t <= launch) {
                    sw[i].to(px, h + Math.sin(t * 0.4 + i) * 0.06, pz, s, aim, t * 0.3 + i, 2);
                    if (t % 2 == 0) c.particle(Particle.END_ROD, px, h, pz, 0, 0, 0.5, 0, 0.04);
                    // a line of light towards the target
                    if (t >= 24 && t % 2 == 0) {
                        final double tipX = px + aim.x * half, tipY = h + aim.y * half, tipZ = pz + aim.z * half;
                        c.line(Particle.END_ROD, tipX, tipY, tipZ, tipX + aim.x * 2.5, tipY + aim.y * 2.5, tipZ + aim.z * 2.5, 4);
                    }
                }
                if (t > launch && t <= launch + 3) {
                    final double f = (t - launch) / 3.0;
                    final double e = f * f;
                    sw[i].to(lerp(px, stabX, e), lerp(h, stabY, e), lerp(pz, stabZ, e), s, aim, t * 0.3, 1);
                    along(c, Particle.END_ROD, lerp(px, stabX, e), lerp(h, stabY, e), lerp(pz, stabZ, e), aim, s, 4);
                }
                if (t == launch + 3) {
                    c.burst(Particle.CRIT, 0, 0.2, 0, 8, 0.3);
                    c.particleData(Particle.BLOCK, c.groundBlock(), 0, 0.2, 0, 8, 0.3, 0.05, 0.3, 0.15);
                    c.sound(Sound.ITEM_TRIDENT_HIT_GROUND, 0.6f, 0.9f + i * 0.08f);
                }
                if (t > launch + 3 && t < 52)
                    sw[i].to(stabX, stabY, stabZ, s, aim, t * 0.3 + i, 2);
                if (t >= 52 && t <= 56) {
                    final double f = (t - 51) / 5.0;
                    sw[i].to(stabX, stabY + f * 2, stabZ, Math.max(0.1, s * (1 - f)), aim, t * 0.5, 1);
                }
            }
            // all swords have landed
            if (t == 45) {
                c.sound(Sound.ENTITY_GENERIC_EXPLODE, 0.9f, 0.9f);
                c.sound(Sound.ITEM_TRIDENT_THUNDER, 1f, 1.0f);
                c.particle(Particle.EXPLOSION, 0, 0.5, 0);
                c.burst(Particle.END_ROD, 0, 0.5, 0, 70, 0.5);
                c.burst(Particle.FIREWORK, 0, 0.5, 0, 30, 0.3);
                rays(c, Particle.END_ROD, 14, 0.5, 5.5, 0);
            }
            if (t >= 45 && t <= 54) {
                shockwave(c, t - 45, 0.7, 7, white, Particle.END_ROD);
                for (double y = 0; y < 10; y += 0.8)
                    c.particle(Particle.END_ROD, (c.rnd() - 0.5) * 0.3, y, (c.rnd() - 0.5) * 0.3);
            }
            if (t == 54) {
                c.burst(Particle.END_ROD, 0, 1.5, 0, 50, 0.3);
                c.sound(Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 0.8f);
            }
        });
    }

}
