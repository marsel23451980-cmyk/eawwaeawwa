package me.pafias.pffa.animations;

import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.data.BlockData;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.logging.Logger;

/**
 * All built-in kill animations (each lasts at most 3 seconds, no resource pack needed).
 * <ul>
 *     <li>Page 1 (this class): made of vanilla particles and sounds only, nothing to clean up.</li>
 *     <li>Page 2 ({@link BlockAnimations}): made of temporary block entities, no particles; only for players
 *     with {@code ffa.animations.blocks} (default: operators).</li>
 * </ul>
 * <p>
 * To add your own: write a method that returns a {@link KillAnimation} and add it to {@link #createAll(Logger)}.
 */
public final class KillAnimations {

    private static final double TAU = AnimationContext.TAU;

    private KillAnimations() {
    }

    public static List<KillAnimation> createAll(Logger logger) {
        final List<KillAnimation> list = new ArrayList<>();
        add(list, logger, "explosion", KillAnimations::explosion);
        add(list, logger, "lightning", KillAnimations::lightning);
        add(list, logger, "blood", KillAnimations::blood);
        add(list, logger, "soul", KillAnimations::soul);
        add(list, logger, "helix", KillAnimations::helix);
        add(list, logger, "fireworks", KillAnimations::fireworks);
        add(list, logger, "shockwave", KillAnimations::shockwave);
        add(list, logger, "blackHole", KillAnimations::blackHole);
        add(list, logger, "tornado", KillAnimations::tornado);
        add(list, logger, "meteor", KillAnimations::meteor);
        add(list, logger, "angel", KillAnimations::angel);
        add(list, logger, "hearts", KillAnimations::hearts);
        add(list, logger, "rainbow", KillAnimations::rainbow);
        add(list, logger, "totem", KillAnimations::totem);
        add(list, logger, "frost", KillAnimations::frost);
        add(list, logger, "inferno", KillAnimations::inferno);
        add(list, logger, "money", KillAnimations::money);
        add(list, logger, "smoke", KillAnimations::smoke);
        add(list, logger, "sakura", KillAnimations::sakura);
        add(list, logger, "ritual", KillAnimations::ritual);
        add(list, logger, "electric", KillAnimations::electric);
        add(list, logger, "galaxy", KillAnimations::galaxy);
        add(list, logger, "ender", KillAnimations::ender);
        add(list, logger, "slash", KillAnimations::slash);
        add(list, logger, "music", KillAnimations::music);
        add(list, logger, "splash", KillAnimations::splash);
        add(list, logger, "sonic", KillAnimations::sonic);
        add(list, logger, "matrix", KillAnimations::matrix);
        add(list, logger, "crown", KillAnimations::crown);
        add(list, logger, "confetti", KillAnimations::confetti);
        add(list, logger, "grave", KillAnimations::grave);
        add(list, logger, "nuke", KillAnimations::nuke);
        add(list, logger, "beacon", KillAnimations::beacon);
        add(list, logger, "cage", KillAnimations::cage);
        add(list, logger, "dragon", KillAnimations::dragon);
        add(list, logger, "volcano", KillAnimations::volcano);
        add(list, logger, "ghost", KillAnimations::ghost);
        add(list, logger, "starfall", KillAnimations::starfall);
        add(list, logger, "dome", KillAnimations::dome);
        add(list, logger, "skull", KillAnimations::skull);
        add(list, logger, "portal", KillAnimations::portal);
        add(list, logger, "phoenix", KillAnimations::phoenix);
        add(list, logger, "heartbeat", KillAnimations::heartbeat);
        add(list, logger, "atom", KillAnimations::atom);
        add(list, logger, "quake", KillAnimations::quake);
        // page 2 of the menu: block animations (no particles)
        list.addAll(BlockAnimations.createAll(logger));
        // page 3 of the menu: sword animations (swords + particles, nothing in the way)
        list.addAll(SwordAnimations.createAll(logger));
        return list;
    }

    // ------------------------------------------------------------------ helpers

    /**
     * Builds one animation. If something it uses does not exist on this server version (a Material / Particle / Sound
     * added in a newer Minecraft), only that animation is skipped instead of breaking the whole list.
     */
    private static void add(List<KillAnimation> list, Logger logger, String name, Supplier<KillAnimation> factory) {
        try {
            list.add(factory.get());
        } catch (Throwable ex) {
            logger.warning("[Animations] Animation '" + name + "' is not available on this server version: " + ex);
        }
    }

    /** A jagged lightning-like line starting in the middle of the body. */
    private static void arc(AnimationContext c, Particle particle, double length) {
        final double ang = c.rnd() * TAU;
        final double up = c.rnd() * 1.2 - 0.2;
        final double dx = Math.cos(ang), dz = Math.sin(ang);
        final int segments = 6;
        double x = 0, y = 1, z = 0;
        for (int i = 0; i < segments; i++) {
            final double nx = x + dx * length / segments + (c.rnd() - 0.5) * 0.5;
            final double ny = y + up * length / segments + (c.rnd() - 0.5) * 0.5;
            final double nz = z + dz * length / segments + (c.rnd() - 0.5) * 0.5;
            c.line(particle, x, y, z, nx, ny, nz, 3);
            x = nx;
            y = ny;
            z = nz;
        }
    }

    // ------------------------------------------------------------------ animations

    private static KillAnimation explosion() {
        return new KillAnimation("explosion", "&c&lExplosion", Material.TNT,
                "A powerful explosion where the victim died.", 24, (c, t) -> {
            if (t == 0) {
                c.particle(Particle.EXPLOSION_EMITTER, 0, 1, 0);
                c.particle(Particle.FLAME, 0, 1, 0, 50, 0.3, 0.3, 0.3, 0.25);
                c.particle(Particle.LARGE_SMOKE, 0, 1, 0, 25, 0.4, 0.4, 0.4, 0.08);
                c.sound(Sound.ENTITY_GENERIC_EXPLODE, 1.2f, 1f);
            }
            if (t > 0 && t <= 12 && t % 2 == 0) {
                final double radius = t * 0.35;
                c.ring(Particle.SMOKE, 0.3, radius, (int) (radius * 12));
                c.ring(Particle.FLAME, 0.15, radius * 0.8, (int) (radius * 8));
            }
        });
    }

    private static KillAnimation lightning() {
        return new KillAnimation("lightning", "&e&lLightning Strike", Material.LIGHTNING_ROD,
                "Lightning (no damage, no fire) strikes the place of the kill.", 30, (c, t) -> {
            if (t == 0) {
                c.world().strikeLightningEffect(c.location());
                c.particle(Particle.ELECTRIC_SPARK, 0, 1, 0, 50, 0.4, 0.8, 0.4, 0.6);
            }
            if (t < 8) {
                for (double y = 0; y <= 6; y += 0.5)
                    c.particle(Particle.ELECTRIC_SPARK, (c.rnd() - 0.5) * 0.3, y, (c.rnd() - 0.5) * 0.3);
            }
            if (t >= 2 && t <= 20) {
                c.dustRing(Color.fromRGB(255, 240, 120), 1.0f, 0.15, (t - 2) * 0.25, 24, 0);
            }
            if (t >= 4 && t <= 24 && t % 3 == 0) {
                arc(c, Particle.ELECTRIC_SPARK, 1.8 + c.rnd());
                arc(c, Particle.ELECTRIC_SPARK, 1.8 + c.rnd());
            }
        });
    }

    private static KillAnimation blood() {
        final BlockData blood = Material.REDSTONE_BLOCK.createBlockData();
        return new KillAnimation("blood", "&4&lBlood Burst", Material.REDSTONE,
                "A fountain of blood and splatters on the ground.", 40, (c, t) -> {
            if (t == 0) {
                c.particleData(Particle.BLOCK, blood, 0, 1.1, 0, 70, 0.3, 0.4, 0.3, 0.12);
                c.sound(Sound.ENTITY_PLAYER_ATTACK_CRIT, 1f, 0.8f);
                c.sound(Sound.ENTITY_SLIME_SQUISH, 1f, 0.6f);
            }
            if (t >= 2 && t <= 30 && t % 2 == 0) {
                c.particleData(Particle.BLOCK, blood, 0, 1.8 - t * 0.03, 0, 6, 0.5, 0.2, 0.5, 0.01);
            }
            if (t >= 6 && t % 2 == 0) {
                c.dust(Color.fromRGB(139, 0, 0), 1.3f, 0, 0.1, 0, 3, 0.8, 0.02, 0.8);
            }
        });
    }

    private static KillAnimation soul() {
        return new KillAnimation("soul", "&3&lSoul Release", Material.SOUL_LANTERN,
                "A soul rises into the sky in a spiral.", 50, (c, t) -> {
            if (t == 0) {
                c.particle(Particle.SCULK_SOUL, 0, 1, 0, 20, 0.3, 0.5, 0.3, 0.05);
                c.sound(Sound.ENTITY_VEX_AMBIENT, 0.8f, 0.6f);
            }
            if (t < 44) {
                for (int s = 0; s < 2; s++) {
                    final double a = t * 0.5 + s * Math.PI;
                    final double r = 0.7 * (1 - t / 70.0);
                    c.particle(Particle.SOUL, Math.cos(a) * r, t * 0.055, Math.sin(a) * r);
                }
            }
            if (t % 6 == 0 && t < 40)
                c.particle(Particle.SOUL_FIRE_FLAME, 0, 0.2, 0, 3, 0.3, 0.05, 0.3, 0.01);
            if (t == 44) {
                c.particle(Particle.SOUL, 0, 2.5, 0, 30, 0.3, 0.4, 0.3, 0.1);
                c.sound(Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 0.6f);
            }
        });
    }

    private static KillAnimation helix() {
        return new KillAnimation("helix", "&b&lDouble Helix", Material.END_ROD,
                "A glowing double helix with rungs.", 60, (c, t) -> {
            for (int k = 0; k < 3; k++) {
                final double tt = t + k / 3.0;
                final double a = tt * 0.45;
                final double h = tt * 0.05;
                c.particle(Particle.END_ROD, Math.cos(a) * 0.85, h, Math.sin(a) * 0.85);
                c.particle(Particle.END_ROD, Math.cos(a + Math.PI) * 0.85, h, Math.sin(a + Math.PI) * 0.85);
            }
            if (t % 4 == 0) {
                final double a = t * 0.45;
                final double h = t * 0.05;
                c.dustLine(Color.fromRGB(120, 200, 255), 0.8f,
                        Math.cos(a) * 0.85, h, Math.sin(a) * 0.85,
                        Math.cos(a + Math.PI) * 0.85, h, Math.sin(a + Math.PI) * 0.85, 6);
            }
            if (t % 12 == 0)
                c.sound(Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.7f, 0.8f + t / 60f);
            if (t == 59)
                c.particle(Particle.END_ROD, 0, 3, 0, 40, 0.3, 0.3, 0.3, 0.15);
        });
    }

    private static KillAnimation fireworks() {
        final Color[] palette = {Color.RED, Color.ORANGE, Color.YELLOW, Color.LIME, Color.AQUA, Color.FUCHSIA, Color.WHITE};
        final int[] start = {0, 12, 24};
        final double[] height = {1.6, 2.6, 2.0};
        final double[] ox = {0, 0.8, -0.8};
        final double[] oz = {0, -0.6, 0.7};
        return new KillAnimation("fireworks", "&6&lFireworks", Material.FIREWORK_ROCKET,
                "Three colourful fireworks above the place of the kill.", 40, (c, t) -> {
            for (int i = 0; i < 3; i++) {
                final int dt = t - start[i];
                if (dt < 0) continue;
                if (dt == 0) {
                    c.burst(Particle.FIREWORK, ox[i], height[i], oz[i], 30, 0.3);
                    c.sound(Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1f, 1f + i * 0.1f);
                }
                if (dt == 6)
                    c.sound(Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 1f, 1f);
                if (dt <= 8)
                    c.dustSphere(palette[(int) (c.noise(i, 5) * palette.length)], 1.0f, ox[i], height[i], oz[i], dt * 0.28, 48);
            }
        });
    }

    private static KillAnimation shockwave() {
        return new KillAnimation("shockwave", "&6&lShockwave", Material.ANVIL,
                "Two waves spread across the ground and kick up debris.", 26, (c, t) -> {
            if (t == 0) {
                c.particleData(Particle.BLOCK, c.groundBlock(), 0, 0.2, 0, 60, 0.5, 0.1, 0.5, 0.2);
                c.particle(Particle.EXPLOSION, 0, 0.5, 0);
                c.sound(Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 0.7f);
            }
            if (t <= 15) {
                final double radius = t * 0.4;
                c.ring(Particle.CLOUD, 0.15, radius, (int) (radius * 10));
                c.ring(Particle.CRIT, 0.4, radius, (int) (radius * 8));
            }
            if (t >= 4 && t <= 19) {
                final double radius = (t - 4) * 0.4;
                c.dustRing(Color.fromRGB(255, 170, 60), 1.1f, 0.2, radius, (int) Math.max(8, radius * 9), 0);
            }
        });
    }

    private static KillAnimation blackHole() {
        return new KillAnimation("blackhole", "&5&lBlack Hole", Material.CRYING_OBSIDIAN,
                "Everything is pulled into a vortex, ending with a flash.", 54, (c, t) -> {
            if (t == 0)
                c.sound(Sound.BLOCK_PORTAL_AMBIENT, 1f, 0.5f);
            if (t < 46) {
                final double p = t / 46.0;
                for (int arm = 0; arm < 5; arm++) {
                    final double a = t * 0.4 + arm * TAU / 5;
                    final double r = 3.0 * (1 - p) + 0.2;
                    final double y = 1.0 + Math.sin(t * 0.2 + arm) * 0.3;
                    c.particle(Particle.PORTAL, Math.cos(a) * r, y, Math.sin(a) * r, 2, 0.05, 0.05, 0.05, 0);
                    c.dust(Color.fromRGB(75, 0, 130), 1.1f, Math.cos(a) * r, y, Math.sin(a) * r);
                }
                c.particle(Particle.SMOKE, 0, 1, 0, 2, 0.12, 0.12, 0.12, 0);
                c.dust(Color.BLACK, 1.6f, 0, 1, 0, 2, 0.15, 0.15, 0.15);
            }
            if (t == 46) {
                c.burst(Particle.END_ROD, 0, 1, 0, 40, 0.35);
                c.particle(Particle.EXPLOSION, 0, 1, 0);
                c.sound(Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 0.5f);
                c.sound(Sound.ENTITY_GENERIC_EXPLODE, 0.5f, 1.5f);
            }
        });
    }

    private static KillAnimation tornado() {
        return new KillAnimation("tornado", "&7&lTornado", Material.PHANTOM_MEMBRANE,
                "A spinning whirl of clouds and dust.", 60, (c, t) -> {
            final double scale = Math.min(1.0, (60 - t) / 12.0);
            for (double h = 0; h <= 3.6; h += 0.3) {
                final double r = (0.25 + h * 0.32) * scale;
                final double a = t * 0.55 + h * 1.4;
                c.particle(Particle.CLOUD, Math.cos(a) * r, h, Math.sin(a) * r);
                c.particle(Particle.CLOUD, Math.cos(a + Math.PI) * r, h, Math.sin(a + Math.PI) * r);
            }
            c.particleData(Particle.BLOCK, c.groundBlock(), 0, 0.2, 0, 2, 0.6 * scale, 0.1, 0.6 * scale, 0.02);
            if (t == 0 || t == 30)
                c.sound(Sound.ENTITY_PHANTOM_SWOOP, 0.8f, 0.6f);
        });
    }

    private static KillAnimation meteor() {
        final int impact = 16;
        return new KillAnimation("meteor", "&4&lMeteor", Material.FIRE_CHARGE,
                "A fiery meteor falls from the sky.", 36, (c, t) -> {
            final double ang = c.noise(0, 0) * TAU;
            final double sx = Math.cos(ang) * 7, sz = Math.sin(ang) * 7, sy = 14;
            if (t == 0) {
                c.sound(Sound.ENTITY_GHAST_SHOOT, 0.8f, 0.6f);
                c.sound(Sound.ITEM_FIRECHARGE_USE, 1f, 0.6f);
            }
            if (t < impact) {
                final double p = (t + 1) / (double) impact;
                final double x = sx * (1 - p), y = 0.5 + sy * (1 - p), z = sz * (1 - p);
                c.particle(Particle.FLAME, x, y, z, 10, 0.25, 0.25, 0.25, 0.02);
                c.particle(Particle.LARGE_SMOKE, x, y, z, 3, 0.2, 0.2, 0.2, 0.01);
                c.particle(Particle.LAVA, x, y, z, 2, 0.2, 0.2, 0.2, 0);
                for (int k = 1; k <= 5; k++) {
                    final double tp = p - k * 0.03;
                    if (tp <= 0) break;
                    c.particle(Particle.SMOKE, sx * (1 - tp), 0.5 + sy * (1 - tp), sz * (1 - tp), 2, 0.1, 0.1, 0.1, 0);
                }
            }
            if (t == impact) {
                c.particle(Particle.EXPLOSION_EMITTER, 0, 0.5, 0);
                c.burst(Particle.FLAME, 0, 0.5, 0, 60, 0.4);
                c.burst(Particle.LAVA, 0, 0.5, 0, 15, 0.3);
                c.sound(Sound.ENTITY_GENERIC_EXPLODE, 1.3f, 0.8f);
            }
            if (t > impact && t <= impact + 10 && t % 2 == 0) {
                final double radius = (t - impact) * 0.35;
                c.ring(Particle.FLAME, 0.2, radius, (int) (radius * 8));
                c.ring(Particle.SMOKE, 0.4, radius, (int) (radius * 6));
            }
        });
    }

    private static KillAnimation angel() {
        final Color gold = Color.fromRGB(255, 215, 0);
        return new KillAnimation("angel", "&f&lAngel", Material.FEATHER,
                "A halo and white wings, then an ascension.", 54, (c, t) -> {
            if (t == 0) {
                c.sound(Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.4f);
                c.sound(Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1f);
            }
            if (t % 12 == 6)
                c.sound(Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.7f, 1f + t / 60f);
            final double rise = t * 0.025;
            if (t % 2 == 0) {
                c.dustRing(gold, 0.9f, 2.25 + rise, 0.38, 20, t * 0.2);
                if (t <= 46) {
                    final double flap = Math.sin(t * 0.35) * 0.25;
                    final double rx = c.bodyZ() * -1, rz = c.bodyX(); // right vector of the victim
                    for (int side = -1; side <= 1; side += 2) {
                        for (int i = 0; i < 6; i++) {
                            final double phi = Math.toRadians(8 + i * 16) + flap;
                            final double len = 1.9 - i * 0.2;
                            final double x1 = side * 0.22, y1 = 1.45 + rise, z1 = -0.2;
                            final double x2 = side * (0.22 + Math.cos(phi) * len), y2 = 1.45 + rise + Math.sin(phi) * len, z2 = -0.25 - i * 0.04;
                            c.dustLine(Color.WHITE, 0.8f,
                                    rx * x1 + c.bodyX() * z1, y1, rz * x1 + c.bodyZ() * z1,
                                    rx * x2 + c.bodyX() * z2, y2, rz * x2 + c.bodyZ() * z2, 6);
                        }
                    }
                }
            }
            if (t == 50) {
                c.burst(Particle.END_ROD, 0, 2.6, 0, 30, 0.2);
                c.sound(Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 1f, 1.2f);
            }
        });
    }

    private static KillAnimation hearts() {
        return new KillAnimation("hearts", "&d&lHearts", Material.POPPY,
                "A big heart made of particles and a scatter of small ones.", 44, (c, t) -> {
            if (t == 0) {
                c.burst(Particle.HEART, 0, 1.2, 0, 14, 0.15);
                c.sound(Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.6f);
            }
            if (t % 4 == 0 && t <= 32) {
                final double lift = 1.6 + t * 0.03;
                for (int i = 0; i < 36; i++) {
                    final double th = TAU * i / 36;
                    final double hx = 16 * Math.pow(Math.sin(th), 3);
                    final double hy = 13 * Math.cos(th) - 5 * Math.cos(2 * th) - 2 * Math.cos(3 * th) - Math.cos(4 * th);
                    final double lx = hx * 0.055, ly = hy * 0.055;
                    c.dust(Color.fromRGB(255, 40, 90), 1.0f, c.rightX() * lx, lift + ly, c.rightZ() * lx);
                }
            }
            if (t % 2 == 0 && t < 36)
                c.particle(Particle.HEART, 0, 1.2, 0, 2, 0.6, 0.7, 0.6, 0);
        });
    }

    private static KillAnimation rainbow() {
        return new KillAnimation("rainbow", "&a&lRainbow Swirl", Material.FIREWORK_STAR,
                "A rainbow spiral spreads upwards and outwards.", 60, (c, t) -> {
            for (int k = 0; k < 6; k++) {
                final double a = t * 0.32 + k * TAU / 6;
                final double r = 0.35 + t * 0.03;
                c.dust(AnimationContext.hsv(t * 0.02 + k / 6.0), 1.1f, Math.cos(a) * r, 0.15 + t * 0.042, Math.sin(a) * r);
            }
            if (t % 2 == 0) {
                for (int j = 0; j < 24; j++) {
                    final double a = TAU * j / 24;
                    c.dust(AnimationContext.hsv(j / 24.0 + t * 0.03), 1.0f, Math.cos(a) * 1.8, 0.1, Math.sin(a) * 1.8);
                }
            }
            if (t % 10 == 0)
                c.sound(Sound.BLOCK_NOTE_BLOCK_CHIME, 0.6f, Math.min(2f, 0.7f + (t / 10) * 0.15f));
            if (t == 59)
                c.burst(Particle.FIREWORK, 0, 2.6, 0, 30, 0.25);
        });
    }

    private static KillAnimation totem() {
        return new KillAnimation("totem", "&2&lTotem of Undying", Material.TOTEM_OF_UNDYING,
                "Golden-green totem particles.", 40, (c, t) -> {
            if (t == 0) {
                c.particle(Particle.TOTEM_OF_UNDYING, 0, 1, 0, 80, 0.35, 0.8, 0.35, 0.45);
                c.sound(Sound.ITEM_TOTEM_USE, 0.8f, 1f);
            }
            if (t > 0 && t <= 24 && t % 4 == 0)
                c.particle(Particle.TOTEM_OF_UNDYING, 0, 1, 0, 12, 0.4, 0.8, 0.4, 0.3);
        });
    }

    private static KillAnimation frost() {
        final BlockData ice = Material.BLUE_ICE.createBlockData();
        return new KillAnimation("frost", "&b&lFrost Burst", Material.BLUE_ICE,
                "Ice spikes grow and shatter into shards.", 36, (c, t) -> {
            if (t == 0) {
                c.particleData(Particle.BLOCK, ice, 0, 1, 0, 50, 0.3, 0.5, 0.3, 0.1);
                c.burst(Particle.SNOWFLAKE, 0, 1, 0, 40, 0.15);
                c.sound(Sound.BLOCK_POWDER_SNOW_BREAK, 1f, 0.8f);
            }
            if (t >= 2 && t <= 12) {
                final double h = 1.3 * Math.min(1.0, (t - 1) / 5.0);
                for (int i = 0; i < 8; i++) {
                    final double a = TAU * i / 8;
                    c.dustLine(Color.fromRGB(150, 230, 255), 1.0f,
                            Math.cos(a) * 1.1, 0, Math.sin(a) * 1.1,
                            Math.cos(a) * 0.9, h, Math.sin(a) * 0.9, 5);
                }
            }
            if (t == 14) {
                c.particleData(Particle.BLOCK, ice, 0, 0.8, 0, 80, 1.0, 0.6, 1.0, 0.2);
                c.burst(Particle.SNOWFLAKE, 0, 0.8, 0, 50, 0.3);
                c.sound(Sound.BLOCK_GLASS_BREAK, 1f, 1.4f);
            }
            if (t > 14 && t <= 32)
                c.particle(Particle.SNOWFLAKE, 0, 3, 0, 4, 1.2, 0.5, 1.2, 0);
        });
    }

    private static KillAnimation inferno() {
        return new KillAnimation("inferno", "&6&lPillar of Fire", Material.BLAZE_POWDER,
                "A spinning pillar of flame.", 50, (c, t) -> {
            if (t == 0) {
                c.sound(Sound.ENTITY_BLAZE_SHOOT, 1f, 0.7f);
                c.sound(Sound.ITEM_FIRECHARGE_USE, 1f, 0.8f);
            }
            final double scale = Math.min(1.0, (50 - t) / 10.0);
            for (double h = 0; h <= 3.2; h += 0.4) {
                final double r = (0.9 - h * 0.12) * scale;
                final double a = t * 0.5 + h * 1.1;
                c.particle(Particle.FLAME, Math.cos(a) * r, h, Math.sin(a) * r);
                c.particle(Particle.FLAME, Math.cos(a + Math.PI) * r, h, Math.sin(a + Math.PI) * r);
            }
            c.particle(Particle.FLAME, 0, 0.3, 0, 2, 0.1, 0.1, 0.1, 0.06);
            if (t % 4 == 0)
                c.particle(Particle.LAVA, 0, 1.5, 0, 1, 0.4, 0.8, 0.4, 0);
            if (t % 12 == 6)
                c.sound(Sound.BLOCK_FIRE_AMBIENT, 1f, 1f);
        });
    }

    private static KillAnimation money() {
        final ItemStack[] items = {new ItemStack(Material.GOLD_INGOT), new ItemStack(Material.EMERALD), new ItemStack(Material.GOLD_NUGGET)};
        return new KillAnimation("money", "&e&lMoney Rain", Material.GOLD_INGOT,
                "A rain of gold and emeralds.", 50, (c, t) -> {
            if (t == 0) {
                c.dust(Color.fromRGB(255, 215, 0), 1.1f, 0, 1, 0, 20, 0.4, 0.4, 0.4);
                c.sound(Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.6f);
            }
            if (t < 42)
                c.particleData(Particle.ITEM, items[t % 3], 0, 3.0, 0, 3, 1.1, 0.2, 1.1, 0.02);
            if (t % 3 == 0 && t < 42)
                c.sound(Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.5f, (float) (1.2 + c.rnd() * 0.8));
        });
    }

    private static KillAnimation smoke() {
        return new KillAnimation("smoke", "&8&lSmoke Bomb", Material.COAL,
                "A cloud of smoke, as if the player vanished.", 24, (c, t) -> {
            if (t == 0) {
                c.particle(Particle.LARGE_SMOKE, 0, 1, 0, 50, 0.6, 0.6, 0.6, 0.05);
                c.particle(Particle.POOF, 0, 1, 0, 40, 0.5, 0.6, 0.5, 0.2);
                c.particle(Particle.CLOUD, 0, 1, 0, 30, 0.5, 0.6, 0.5, 0.1);
                c.sound(Sound.ENTITY_GENERIC_EXTINGUISH_FIRE, 1f, 1f);
                c.sound(Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.4f);
            }
            if (t > 0 && t <= 16)
                c.particle(Particle.POOF, 0, 1, 0, 6, 0.6, 0.6, 0.6, 0.02);
        });
    }

    private static KillAnimation sakura() {
        return new KillAnimation("sakura", "&d&lSakura", Material.PINK_PETALS,
                "Sakura petals fall all around.", 60, (c, t) -> {
            if (t == 0)
                c.sound(Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.8f, 1.8f);
            c.particle(Particle.CHERRY_LEAVES, 0, 3.2, 0, 3, 1.4, 0.3, 1.4, 0);
            if (t < 50) {
                for (int k = 0; k < 2; k++) {
                    final double a = t * 0.3 + k * Math.PI;
                    final double r = 1.2 - t * 0.012;
                    c.dust(Color.fromRGB(255, 183, 197), 1.0f, Math.cos(a) * r, t * 0.045, Math.sin(a) * r);
                }
            }
        });
    }

    private static KillAnimation ritual() {
        final Color red = Color.fromRGB(200, 0, 0);
        final int[] order = {0, 2, 4, 1, 3, 0};
        return new KillAnimation("ritual", "&4&lPentagram", Material.WITHER_SKELETON_SKULL,
                "A dark ritual: a pentagram bursts into blue fire.", 60, (c, t) -> {
            if (t == 0)
                c.sound(Sound.ENTITY_EVOKER_CAST_SPELL, 1f, 0.7f);
            final double radius = 2.0;
            final double rot = t * 0.04;
            if (t % 2 == 0 && t <= 52) {
                c.dustRing(Color.fromRGB(120, 0, 0), 0.9f, 0.1, radius, 36, 0);
                for (int i = 0; i < 5; i++) {
                    final double a1 = -Math.PI / 2 + rot + order[i] * TAU / 5;
                    final double a2 = -Math.PI / 2 + rot + order[i + 1] * TAU / 5;
                    c.dustLine(red, 0.9f,
                            Math.cos(a1) * radius, 0.1, Math.sin(a1) * radius,
                            Math.cos(a2) * radius, 0.1, Math.sin(a2) * radius, 9);
                }
            }
            if (t >= 46 && t <= 58 && t % 2 == 0) {
                for (int i = 0; i < 5; i++) {
                    final double a = -Math.PI / 2 + rot + i * TAU / 5;
                    for (int k = 0; k < 4; k++)
                        c.particle(Particle.SOUL_FIRE_FLAME, Math.cos(a) * radius, 0.1, Math.sin(a) * radius,
                                0, (c.rnd() - 0.5) * 0.1, 1, (c.rnd() - 0.5) * 0.1, 0.3);
                }
            }
            if (t == 46)
                c.sound(Sound.ENTITY_BLAZE_SHOOT, 1f, 0.5f);
        });
    }

    private static KillAnimation electric() {
        return new KillAnimation("electric", "&b&lElectric Discharge", Material.COPPER_INGOT,
                "Electric arcs fly in every direction.", 40, (c, t) -> {
            if (t % 2 == 0 && t < 38) {
                for (int i = 0; i < 3; i++)
                    arc(c, Particle.ELECTRIC_SPARK, 1.6 + c.rnd() * 1.2);
                c.dust(Color.fromRGB(120, 220, 255), 1.3f, 0, 1, 0, 4, 0.15, 0.15, 0.15);
            }
            if (t % 6 == 0 && t < 36)
                c.sound(Sound.ENTITY_GUARDIAN_ATTACK, 0.3f, (float) (1.6 + c.rnd() * 0.4));
            if (t == 39) {
                c.burst(Particle.ELECTRIC_SPARK, 0, 1, 0, 30, 0.5);
                c.sound(Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 0.4f, 1.6f);
            }
        });
    }

    private static KillAnimation galaxy() {
        final Color violet = Color.fromRGB(138, 43, 226);
        final Color cyan = Color.fromRGB(0, 255, 255);
        final double[] radius = {1.5, 1.1};
        final double[] tilt = {Math.toRadians(62), Math.toRadians(-48)};
        return new KillAnimation("galaxy", "&9&lGalaxy", Material.ENDER_EYE,
                "Two spinning rings and stars.", 60, (c, t) -> {
            if (t == 0)
                c.sound(Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 0.5f);
            if (t % 15 == 8)
                c.sound(Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.7f, 0.5f);
            if (t % 2 == 0) {
                for (int ring = 0; ring < 2; ring++) {
                    final double dir = ring == 0 ? 1 : -1;
                    for (int j = 0; j < 28; j++) {
                        final double phi = TAU * j / 28 + t * 0.18 * dir;
                        final double lx = Math.cos(phi) * radius[ring];
                        final double lz = Math.sin(phi) * radius[ring];
                        final double ly2 = -lz * Math.sin(tilt[ring]);
                        final double lz2 = lz * Math.cos(tilt[ring]);
                        final double psi = t * 0.07;
                        final double x = lx * Math.cos(psi) + lz2 * Math.sin(psi);
                        final double z = -lx * Math.sin(psi) + lz2 * Math.cos(psi);
                        c.dustTransition(violet, cyan, 1.0f, x, 1.3 + ly2, z);
                    }
                }
                c.particle(Particle.END_ROD, 0, 1.3, 0, 1, 0.05, 0.05, 0.05, 0);
                c.particle(Particle.END_ROD, (c.rnd() - 0.5) * 4, 1.3 + (c.rnd() - 0.5) * 3, (c.rnd() - 0.5) * 4);
            }
            if (t == 58)
                c.burst(Particle.END_ROD, 0, 1.3, 0, 40, 0.3);
        });
    }

    private static KillAnimation ender() {
        final Color purple = Color.fromRGB(170, 0, 255);
        return new KillAnimation("ender", "&5&lEnder Teleport", Material.ENDER_PEARL,
                "A purple portal, like an Enderman's.", 36, (c, t) -> {
            if (t == 0)
                c.sound(Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1f);
            if (t < 24) {
                c.particle(Particle.PORTAL, 0, 1, 0, 12, 0.35, 0.9, 0.35, 0.6);
                c.particle(Particle.REVERSE_PORTAL, 0, 1, 0, 6, 0.4, 0.9, 0.4, 0.05);
                for (int s = 0; s < 2; s++) {
                    final double a = t * 0.7 + s * Math.PI;
                    c.dust(purple, 1.0f, Math.cos(a) * 0.5, t * 0.1, Math.sin(a) * 0.5);
                }
            }
            if (t == 24) {
                c.burst(Particle.DRAGON_BREATH, 0, 1, 0, 25, 0.12);
                c.burst(Particle.PORTAL, 0, 1, 0, 40, 0.8);
                c.sound(Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1.5f);
            }
        });
    }

    private static KillAnimation slash() {
        // each slash: start tick, x1, y1, x2, y2 (in the plane facing the killer)
        final double[][] slashes = {
                {0, -1.1, 2.2, 1.1, 0.3},
                {4, 1.1, 2.0, -1.1, 0.5},
                {8, -1.3, 1.2, 1.3, 1.2}
        };
        return new KillAnimation("slash", "&c&lTriple Slash", Material.DIAMOND_SWORD,
                "Three quick sword slashes.", 16, (c, t) -> {
            for (int i = 0; i < slashes.length; i++) {
                final double[] s = slashes[i];
                if (t != (int) s[0]) continue;
                for (int p = 0; p <= 14; p++) {
                    final double f = p / 14.0;
                    final double lx = s[1] + (s[3] - s[1]) * f;
                    final double ly = s[2] + (s[4] - s[2]) * f;
                    c.particle(Particle.CRIT, c.rightX() * lx, ly, c.rightZ() * lx);
                    c.dust(Color.WHITE, 0.9f, c.rightX() * lx, ly, c.rightZ() * lx);
                }
                final double mx = (s[1] + s[3]) / 2, my = (s[2] + s[4]) / 2;
                c.particle(Particle.SWEEP_ATTACK, c.rightX() * mx, my, c.rightZ() * mx);
                c.sound(Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1f, 0.9f + i * 0.15f);
            }
            if (t == 10) {
                c.burst(Particle.CRIT, 0, 1, 0, 40, 0.5);
                c.sound(Sound.ENTITY_PLAYER_ATTACK_STRONG, 1f, 1f);
            }
        });
    }

    private static KillAnimation music() {
        final float[] pentatonic = {0.5f, 0.56f, 0.63f, 0.75f, 0.84f, 1f, 1.12f, 1.26f, 1.5f, 1.68f, 2f};
        return new KillAnimation("music", "&a&lDisco", Material.NOTE_BLOCK,
                "Notes, a colourful dance floor and a melody.", 50, (c, t) -> {
            if (t % 2 == 0) {
                c.particle(Particle.NOTE, (c.rnd() - 0.5) * 1.6, 1 + t * 0.03 + c.rnd(), (c.rnd() - 0.5) * 1.6,
                        0, c.rnd(), 0, 0, 1);
                c.particle(Particle.NOTE, (c.rnd() - 0.5) * 1.6, 1 + t * 0.03 + c.rnd(), (c.rnd() - 0.5) * 1.6,
                        0, c.rnd(), 0, 0, 1);
                final double radius = 1.2 + 0.4 * Math.sin(t * 0.3);
                for (int j = 0; j < 20; j++) {
                    final double a = TAU * j / 20;
                    c.dust(AnimationContext.hsv(j / 20.0 + t * 0.04), 1.0f, Math.cos(a) * radius, 0.1, Math.sin(a) * radius);
                }
            }
            if (t % 3 == 0 && t < 45) {
                final float pitch = pentatonic[(int) (c.noise(t, 1) * pentatonic.length)];
                c.sound(t % 6 == 0 ? Sound.BLOCK_NOTE_BLOCK_PLING : Sound.BLOCK_NOTE_BLOCK_BELL, 0.7f, pitch);
            }
        });
    }

    private static KillAnimation splash() {
        final Color blue = Color.fromRGB(60, 120, 255);
        return new KillAnimation("splash", "&9&lSplash", Material.WATER_BUCKET,
                "Splashes, drops and ripples on the water.", 36, (c, t) -> {
            if (t == 0) {
                c.burst(Particle.SPLASH, 0, 0.6, 0, 40, 0.5);
                c.sound(Sound.ENTITY_GENERIC_SPLASH, 1f, 1f);
            }
            if (t < 24) {
                c.particle(Particle.FALLING_WATER, 0, 2.8, 0, 6, 0.6, 0.2, 0.6, 0);
                c.particle(Particle.SPLASH, 0, 0.2, 0, 6, 0.6, 0.05, 0.6, 0);
            }
            if (t % 2 == 0 && t < 30) {
                c.dustRing(blue, 1.0f, 0.1, 0.2 + (t % 12) * 0.25, 20, 0);
                c.particle(Particle.BUBBLE_POP, 0, 1, 0, 3, 0.6, 0.5, 0.6, 0.02);
            }
        });
    }

    private static KillAnimation sonic() {
        final Color cyan = Color.fromRGB(0, 220, 230);
        final Color dark = Color.fromRGB(0, 40, 80);
        return new KillAnimation("sonic", "&3&lSonic Boom", Material.ECHO_SHARD,
                "A sonic boom, like the Warden's.", 22, (c, t) -> {
            if (t == 0) {
                c.particle(Particle.SONIC_BOOM, 0, 1.2, 0);
                c.burst(Particle.SCULK_SOUL, 0, 1, 0, 16, 0.15);
                c.sound(Sound.ENTITY_WARDEN_SONIC_BOOM, 1f, 1f);
            }
            if (t == 4)
                c.particle(Particle.SONIC_BOOM, -c.faceX() * 1.2, 1.2, -c.faceZ() * 1.2);
            if (t == 8)
                c.particle(Particle.SONIC_BOOM, -c.faceX() * 2.4, 1.2, -c.faceZ() * 2.4);
            if (t <= 16) {
                final double radius = t * 0.45;
                for (int j = 0; j < 24; j++) {
                    final double a = TAU * j / 24;
                    c.dustTransition(cyan, dark, 1.2f, Math.cos(a) * radius, 1.1, Math.sin(a) * radius);
                }
            }
        });
    }

    private static KillAnimation matrix() {
        return new KillAnimation("matrix", "&2&lMatrix", Material.GREEN_CONCRETE,
                "Green digital rain.", 50, (c, t) -> {
            if (t % 2 == 0 && t < 46) {
                for (int i = 0; i < 9; i++) {
                    final double gx = (i % 3 - 1) * 0.7;
                    final double gz = (i / 3 - 1) * 0.7;
                    final int offset = (i * 7) % 22;
                    final double y = 3.4 - ((t / 2 + offset) % 11) * 0.32;
                    c.dust(Color.fromRGB(190, 255, 190), 1.1f, gx, y, gz);
                    for (int j = 1; j <= 4; j++)
                        c.dust(Color.fromRGB(0, 220 - j * 40, 0), 0.9f, gx, y + j * 0.25, gz);
                }
            }
            if (t % 6 == 0 && t < 44)
                c.sound(Sound.BLOCK_NOTE_BLOCK_BIT, 0.5f, (float) (0.6 + c.noise(t, 2) * 1.4));
        });
    }

    private static KillAnimation crown() {
        final Color gold = Color.fromRGB(255, 200, 0);
        return new KillAnimation("crown", "&6&lCrown", Material.GOLDEN_HELMET,
                "A golden crown with gems rises upwards.", 54, (c, t) -> {
            if (t == 0) {
                c.sound(Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.2f);
                c.sound(Sound.BLOCK_BEACON_ACTIVATE, 0.5f, 1.5f);
            }
            final double base = 2.1 + t * 0.018;
            final double spin = t * 0.12;
            if (t % 2 == 0 && t <= 48) {
                for (int i = 0; i < 40; i++) {
                    final double th = TAU * i / 40;
                    final double spike = Math.abs(Math.sin(2.5 * th));
                    c.dust(gold, 0.9f, Math.cos(th + spin) * 0.48, base + 0.32 * spike, Math.sin(th + spin) * 0.48);
                }
                c.dustRing(gold, 0.9f, base, 0.48, 20, spin);
                for (int k = 0; k < 5; k++) {
                    final double th = 0.2 * Math.PI + 0.4 * Math.PI * k;
                    c.dust(k % 2 == 0 ? Color.RED : Color.AQUA, 1.2f, Math.cos(th + spin) * 0.48, base + 0.37, Math.sin(th + spin) * 0.48);
                }
            }
            if (t == 50)
                c.burst(Particle.FIREWORK, 0, base + 0.2, 0, 20, 0.2);
        });
    }

    private static KillAnimation confetti() {
        return new KillAnimation("confetti", "&e&lConfetti", Material.CAKE,
                "A burst of colourful confetti.", 50, (c, t) -> {
            if (t == 0) {
                c.burst(Particle.FIREWORK, 0, 1, 0, 20, 0.3);
                c.sound(Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1f, 1.1f);
                c.sound(Sound.BLOCK_NOTE_BLOCK_BELL, 0.6f, 1.5f);
            }
            final double tau = t / 20.0;
            for (int i = 0; i < 36; i++) {
                final double ang = c.noise(i, 0) * TAU;
                final double horizontal = 1.0 + c.noise(i, 1) * 2.6;
                final double vy = 5 + c.noise(i, 2) * 4;
                final double x = Math.cos(ang) * horizontal * tau;
                final double z = Math.sin(ang) * horizontal * tau;
                final double y = Math.max(0.05, 1.0 + vy * tau - 5.0 * tau * tau);
                c.dust(AnimationContext.hsv(c.noise(i, 3)), 1.0f, x, y, z);
            }
        });
    }

    // ------------------------------------------------------------------ animations (part 2)

    private static KillAnimation grave() {
        final Color stone = Color.fromRGB(150, 150, 155);
        final Color dirt = Color.fromRGB(95, 65, 45);
        return new KillAnimation("grave", "&8&lGrave", Material.BONE,
                "A grave cross, a funeral bell and souls.", 56, (c, t) -> {
            if (t == 0) {
                c.sound(Sound.BLOCK_BELL_USE, 1f, 0.6f);
                c.particle(Particle.LARGE_SMOKE, 0, 0.3, 0, 20, 0.5, 0.1, 0.5, 0.02);
                c.particleData(Particle.BLOCK, c.groundBlock(), 0, 0.2, 0, 30, 0.4, 0.1, 0.4, 0.1);
            }
            if (t == 26)
                c.sound(Sound.BLOCK_BELL_USE, 0.8f, 0.45f);
            if (t % 2 == 0 && t <= 48) {
                final double grow = Math.min(1.0, (t + 2) / 8.0);
                final double h = 2.0 * grow;
                final double bar = h * 0.72;
                c.dustLine(stone, 1.0f, 0, 0, 0, 0, h, 0, 10);
                c.dustLine(stone, 1.0f, c.rightX() * -0.6, bar, c.rightZ() * -0.6, c.rightX() * 0.6, bar, c.rightZ() * 0.6, 8);
                c.dustRing(dirt, 1.0f, 0.05, 0.6, 14, 0);
            }
            if (t >= 6 && t < 50 && t % 3 == 0)
                c.particle(Particle.SOUL, (c.rnd() - 0.5) * 1.2, 0.3, (c.rnd() - 0.5) * 1.2, 0, 0, 1, 0, 0.06);
            if (t % 5 == 0 && t < 50)
                c.particle(Particle.SMOKE, 0, 0.1, 0, 3, 0.7, 0.05, 0.7, 0.005);
        });
    }

    private static KillAnimation nuke() {
        final Color stem = Color.fromRGB(110, 100, 90);
        final Color fire = Color.fromRGB(255, 120, 20);
        final Color ash = Color.fromRGB(70, 60, 60);
        return new KillAnimation("nuke", "&c&lMushroom Cloud", Material.GUNPOWDER,
                "A mushroom cloud above the place of the kill.", 56, (c, t) -> {
            if (t == 0) {
                c.particle(Particle.EXPLOSION_EMITTER, 0, 0.5, 0);
                c.sound(Sound.ENTITY_GENERIC_EXPLODE, 1.4f, 0.6f);
                c.sound(Sound.ENTITY_WITHER_BREAK_BLOCK, 0.6f, 0.5f);
            }
            if (t <= 14 && t % 2 == 0) {
                final double radius = 0.5 + t * 0.4;
                c.ring(Particle.CLOUD, 0.15, radius, (int) (radius * 10));
            }
            final double top = Math.min(4.0, t * 0.2);
            if (t < 40) {
                for (double y = 0; y <= top; y += 0.5)
                    c.dust(stem, 1.4f, (c.rnd() - 0.5) * 0.5, y, (c.rnd() - 0.5) * 0.5);
            }
            if (t >= 8 && t <= 50 && t % 2 == 0) {
                final double r = Math.min(1.8, 0.4 + (t - 8) * 0.045);
                c.dustSphere(fire, 1.3f, 0, top + 0.3, 0, r, 36);
                c.dustSphere(ash, 1.5f, 0, top + 0.1, 0, r * 0.7, 20);
                c.particle(Particle.FLAME, 0, top, 0, 4, r * 0.5, 0.3, r * 0.5, 0.02);
                c.particle(Particle.LARGE_SMOKE, 0, top + 0.5, 0, 2, r * 0.5, 0.3, r * 0.5, 0.01);
            }
        });
    }

    private static KillAnimation beacon() {
        final Color white = Color.fromRGB(235, 255, 255);
        final Color cyan = Color.fromRGB(80, 220, 255);
        return new KillAnimation("beacon", "&b&lBeacon", Material.BEACON,
                "A beam of light shoots into the sky above the place of the kill.", 56, (c, t) -> {
            if (t == 0) {
                c.sound(Sound.BLOCK_BEACON_ACTIVATE, 1f, 1.2f);
                c.burst(Particle.END_ROD, 0, 0.3, 0, 20, 0.2);
            }
            final double height = 12 * Math.max(0, Math.min(1, Math.min((t + 1) / 6.0, (56 - t) / 10.0)));
            if (t % 2 == 0) {
                for (double y = 0; y <= height; y += 0.6)
                    c.dust(white, 1.0f, (c.rnd() - 0.5) * 0.2, y, (c.rnd() - 0.5) * 0.2);
            }
            final double climb = (t * 0.4) % 12;
            if (climb < height)
                c.dustRing(cyan, 1.0f, climb, 0.6, 14, t * 0.3);
            c.dustRing(cyan, 1.0f, 0.1, 1.2, 18, t * 0.15);
            if (t % 8 == 0)
                c.ring(Particle.END_ROD, 0.1, 0.4 + (t % 24) * 0.1, 12);
            if (t == 54) {
                c.burst(Particle.END_ROD, 0, 1, 0, 30, 0.2);
                c.sound(Sound.BLOCK_BEACON_DEACTIVATE, 1f, 1.4f);
            }
        });
    }

    private static KillAnimation cage() {
        final Color iron = Color.fromRGB(200, 200, 210);
        final BlockData ironBlock = Material.IRON_BLOCK.createBlockData();
        final double w = 0.8, h = 2.4;
        final double[][] bars = {{-w, -w}, {w, -w}, {w, w}, {-w, w}, {0, -w}, {w, 0}, {0, w}, {-w, 0}};
        return new KillAnimation("cage", "&7&lCage", Material.IRON_BARS,
                "An iron cage drops on the place of the kill and bursts apart.", 44, (c, t) -> {
            if (t == 0) {
                c.sound(Sound.BLOCK_ANVIL_LAND, 0.6f, 1.4f);
                c.sound(Sound.ITEM_ARMOR_EQUIP_IRON, 1f, 0.8f);
            }
            if (t < 32 && t % 2 == 0) {
                final double lift = t < 6 ? (6 - t) * 0.4 : 0;
                for (double[] bar : bars)
                    c.dustLine(iron, 0.9f, bar[0], lift, bar[1], bar[0], lift + h, bar[1], 8);
                for (double y : new double[]{lift + 0.05, lift + h}) {
                    c.dustLine(iron, 0.9f, -w, y, -w, w, y, -w, 6);
                    c.dustLine(iron, 0.9f, w, y, -w, w, y, w, 6);
                    c.dustLine(iron, 0.9f, w, y, w, -w, y, w, 6);
                    c.dustLine(iron, 0.9f, -w, y, w, -w, y, -w, 6);
                }
            }
            if (t == 32) {
                c.particleData(Particle.BLOCK, ironBlock, 0, 1.2, 0, 60, 0.8, 1.0, 0.8, 0.15);
                c.burst(Particle.CRIT, 0, 1.2, 0, 30, 0.5);
                c.sound(Sound.ITEM_SHIELD_BREAK, 1f, 1f);
            }
        });
    }

    private static KillAnimation dragon() {
        return new KillAnimation("dragon", "&5&lDragon's Breath", Material.DRAGON_BREATH,
                "A purple spiral of dragon's breath.", 52, (c, t) -> {
            if (t == 0) {
                c.sound(Sound.ENTITY_ENDER_DRAGON_GROWL, 0.6f, 1f);
                c.burst(Particle.DRAGON_BREATH, 0, 1, 0, 30, 0.1);
            }
            if (t < 44) {
                for (int arm = 0; arm < 3; arm++) {
                    final double a = t * 0.35 + arm * TAU / 3;
                    final double r = 0.3 + t * 0.05;
                    c.particle(Particle.DRAGON_BREATH, Math.cos(a) * r, 0.2 + t * 0.05, Math.sin(a) * r, 2, 0.1, 0.1, 0.1, 0);
                }
            }
            if (t % 4 == 0 && t < 40)
                c.ring(Particle.DRAGON_BREATH, 0.2, 0.5 + t * 0.1, 14);
            if (t == 46) {
                c.burst(Particle.DRAGON_BREATH, 0, 2.5, 0, 40, 0.15);
                c.sound(Sound.ENTITY_ENDER_DRAGON_FLAP, 1f, 0.8f);
            }
        });
    }

    private static KillAnimation volcano() {
        final BlockData magma = Material.MAGMA_BLOCK.createBlockData();
        return new KillAnimation("volcano", "&6&lVolcano", Material.MAGMA_BLOCK,
                "An eruption with lava, ash and a rain of fire.", 50, (c, t) -> {
            if (t == 0) {
                c.particle(Particle.EXPLOSION, 0, 0.3, 0);
                c.particleData(Particle.BLOCK, magma, 0, 0.3, 0, 40, 0.5, 0.1, 0.5, 0.1);
                c.sound(Sound.ENTITY_GENERIC_EXPLODE, 1f, 0.5f);
                c.sound(Sound.BLOCK_LAVA_EXTINGUISH, 1f, 0.6f);
            }
            if (t < 40) {
                for (int i = 0; i < 4; i++)
                    c.particle(Particle.FLAME, 0, 0.3, 0, 0, (c.rnd() - 0.5) * 0.6, 0.9 + c.rnd() * 0.6, (c.rnd() - 0.5) * 0.6, 0.35);
                c.particle(Particle.LAVA, 0, 0.5, 0, 2, 0.2, 0.1, 0.2, 0);
                if (t % 2 == 0)
                    c.particle(Particle.LARGE_SMOKE, 0, 3.0, 0, 2, 0.4, 0.4, 0.4, 0.01);
                if (t % 8 == 0)
                    c.sound(Sound.BLOCK_LAVA_POP, 1f, 0.8f);
            }
            if (t >= 8 && t < 46)
                c.particle(Particle.FALLING_LAVA, 0, 3, 0, 2, 0.9, 0.5, 0.9, 0);
            if (t % 4 == 0 && t < 44)
                c.dustRing(Color.fromRGB(255, 110, 0), 1.0f, 0.05, 0.9, 14, t * 0.2);
        });
    }

    private static KillAnimation ghost() {
        final Color white = Color.fromRGB(245, 245, 255);
        final Color black = Color.fromRGB(15, 15, 25);
        return new KillAnimation("ghost", "&f&lGhost", Material.GHAST_TEAR,
                "A cute ghost looks at the killer and floats away.", 56, (c, t) -> {
            if (t == 0) {
                c.sound(Sound.ENTITY_GHAST_AMBIENT, 0.7f, 1.6f);
                c.particle(Particle.SOUL, 0, 1, 0, 12, 0.3, 0.5, 0.3, 0.04);
            }
            final double headY = 1.9 + t * 0.03;
            if (t % 2 == 0 && t <= 52) {
                c.dustSphere(white, 1.0f, 0, headY, 0, 0.38, 22);
                for (int k = 0; k < 5; k++)
                    c.dustRing(white, 0.9f, headY - 0.2 - k * 0.22, 0.38 + k * 0.05, 10, 0);
                final double lowY = headY - 1.3;
                for (int j = 0; j < 12; j++) {
                    final double a = TAU * j / 12;
                    c.dust(white, 0.9f, Math.cos(a) * 0.6, lowY + 0.08 * Math.sin(a * 3 + t * 0.5), Math.sin(a) * 0.6);
                }
                for (int side = -1; side <= 1; side += 2) {
                    c.dust(black, 1.4f, c.faceX() * 0.34 + c.rightX() * side * 0.14, headY + 0.06,
                            c.faceZ() * 0.34 + c.rightZ() * side * 0.14);
                }
                c.dust(black, 1.6f, c.faceX() * 0.35, headY - 0.14, c.faceZ() * 0.35);
            }
            if (t % 4 == 0 && t < 50)
                c.particle(Particle.SOUL, 0, headY - 1, 0, 0, 0, 1, 0, 0.03);
            if (t == 54) {
                c.burst(Particle.SOUL, 0, headY, 0, 20, 0.1);
                c.sound(Sound.ENTITY_VEX_DEATH, 0.7f, 1.2f);
            }
        });
    }

    private static KillAnimation starfall() {
        final int[] start = {0, 6, 12, 18, 24};
        final Color gold = Color.fromRGB(255, 220, 90);
        return new KillAnimation("starfall", "&e&lStarfall", Material.NETHER_STAR,
                "Five stars with bright tails fall from the sky.", 40, (c, t) -> {
            if (t == 0)
                c.sound(Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.6f, 1.6f);
            for (int i = 0; i < start.length; i++) {
                final int dt = t - start[i];
                if (dt < 0 || dt > 12) continue;
                final double ang = c.noise(i, 7) * TAU;
                final double sx = Math.cos(ang) * 5, sz = Math.sin(ang) * 5, sy = 10;
                final double tx = (c.noise(i, 8) - 0.5) * 2, tz = (c.noise(i, 9) - 0.5) * 2;
                if (dt < 12) {
                    final double p = (dt + 1) / 12.0;
                    for (int k = 0; k <= 4; k++) {
                        final double q = p - k * 0.04;
                        if (q <= 0) break;
                        final double x = sx + (tx - sx) * q, y = sy + (0.2 - sy) * q, z = sz + (tz - sz) * q;
                        if (k == 0) c.particle(Particle.END_ROD, x, y, z, 2, 0.05, 0.05, 0.05, 0);
                        c.dust(gold, k == 0 ? 1.3f : 0.9f, x, y, z);
                    }
                } else {
                    c.burst(Particle.FIREWORK, tx, 0.3, tz, 10, 0.15);
                    c.sound(Sound.BLOCK_AMETHYST_CLUSTER_BREAK, 1f, 1.2f + i * 0.1f);
                }
            }
            if (t >= 30 && t % 3 == 0)
                c.particle(Particle.END_ROD, 0, 1, 0, 3, 1.2, 0.8, 1.2, 0.01);
        });
    }

    private static KillAnimation dome() {
        final Color cyan = Color.fromRGB(0, 200, 255);
        final Color violet = Color.fromRGB(120, 0, 255);
        return new KillAnimation("dome", "&3&lEnergy Dome", Material.HEART_OF_THE_SEA,
                "An energy dome with sparks expands and collapses.", 50, (c, t) -> {
            if (t == 0)
                c.sound(Sound.BLOCK_BEACON_POWER_SELECT, 1f, 1.4f);
            final double r = 0.5 + 2.0 * Math.min(1.0, (t + 1) / 10.0);
            if (t % 2 == 0 && t <= 46) {
                for (int lat = 0; lat < 5; lat++) {
                    final double phi = (lat / 4.0) * (Math.PI / 2) * 0.95;
                    final double ringR = r * Math.cos(phi);
                    final int pts = Math.max(8, (int) (ringR * 10));
                    for (int j = 0; j < pts; j++) {
                        final double a = TAU * j / pts + t * 0.05;
                        c.dustTransition(cyan, violet, 1.0f, Math.cos(a) * ringR, Math.sin(phi) * r, Math.sin(a) * ringR);
                    }
                }
            }
            if (t >= 10 && t <= 44 && t % 3 == 0) {
                final double a = c.rnd() * TAU, phi = c.rnd() * Math.PI / 2;
                c.particle(Particle.ELECTRIC_SPARK, Math.cos(a) * r * Math.cos(phi), r * Math.sin(phi),
                        Math.sin(a) * r * Math.cos(phi), 2, 0.1, 0.1, 0.1, 0.05);
            }
            if (t == 46) {
                c.burst(Particle.ELECTRIC_SPARK, 0, 1, 0, 30, 0.5);
                c.sound(Sound.BLOCK_BEACON_DEACTIVATE, 1f, 1.4f);
            }
        });
    }

    private static KillAnimation skull() {
        final String[] bitmap = {
                "..XXXXXX..",
                ".XXXXXXXX.",
                "XXXXXXXXXX",
                "XXOOXXOOXX",
                "XXOOXXOOXX",
                "XXXXNNXXXX",
                ".XXXXXXXX.",
                "..XXXXXX..",
                "..X.X.X.X.",
        };
        final Color bone = Color.fromRGB(235, 235, 220);
        final Color dark = Color.fromRGB(20, 20, 20);
        return new KillAnimation("skull", "&f&lSkull", Material.SKELETON_SKULL,
                "A giant skull rises above the place of the kill.", 50, (c, t) -> {
            if (t == 0) {
                c.sound(Sound.ENTITY_SKELETON_DEATH, 1f, 0.7f);
                c.sound(Sound.ENTITY_WITHER_AMBIENT, 0.6f, 0.6f);
            }
            if (t % 2 == 0 && t <= 40) {
                final double cell = 0.17;
                final double base = 1.5 + Math.min(t, 10) * 0.04;
                final double shake = t > 30 ? (c.rnd() - 0.5) * 0.08 : 0;
                for (int row = 0; row < bitmap.length; row++) {
                    for (int col = 0; col < bitmap[row].length(); col++) {
                        final char ch = bitmap[row].charAt(col);
                        if (ch == '.') continue;
                        final double lx = (col - 4.5) * cell + shake;
                        final double ly = (bitmap.length - 1 - row) * cell;
                        final boolean solid = ch == 'X';
                        c.dust(solid ? bone : dark, solid ? 1.0f : 1.3f, c.rightX() * lx, base + ly, c.rightZ() * lx);
                    }
                }
            }
            if (t % 4 == 0 && t < 40)
                c.particle(Particle.SOUL, 0, 1.0, 0, 0, 0, 1, 0, 0.05);
            if (t == 44) {
                c.burst(Particle.LARGE_SMOKE, 0, 2.2, 0, 30, 0.08);
                c.sound(Sound.ENTITY_WITHER_BREAK_BLOCK, 0.5f, 1.2f);
            }
        });
    }

    // ------------------------------------------------------------------ new animations (page 1)

    private static KillAnimation portal() {
        final Color violet = Color.fromRGB(170, 60, 255);
        return new KillAnimation("portal", "&5&lPortal", Material.CRYING_OBSIDIAN,
                "A purple portal opens, swirls and collapses.", 50, (c, t) -> {
            final double scale = t < 6 ? t / 6.0 : t > 38 ? Math.max(0.05, 1 - (t - 38) / 10.0) : 1;
            final double rx = 0.9 * scale, ry = 1.4 * scale, cy = 1.3;
            if (t == 0) c.sound(Sound.BLOCK_END_PORTAL_SPAWN, 0.5f, 1.5f);
            if (t % 2 == 0) {
                for (int i = 0; i < 28; i++) {
                    final double a = TAU * i / 28;
                    final double lx = Math.cos(a) * rx, ly = Math.sin(a) * ry;
                    c.dust(violet, 1.2f, c.rightX() * lx, cy + ly, c.rightZ() * lx);
                }
            }
            for (int arm = 0; arm < 3; arm++) { // the swirl is pulled into the centre
                final double prog = (t * 0.045 + arm / 3.0) % 1.0;
                final double r = 1 - prog;
                final double a = t * 0.5 + arm * TAU / 3 + prog * 4;
                final double lx = Math.cos(a) * r * rx, ly = Math.sin(a) * r * ry;
                c.particle(Particle.PORTAL, c.rightX() * lx, cy + ly, c.rightZ() * lx, 3, 0.05, 0.05, 0.05, 0.1);
            }
            if (t == 46) {
                c.burst(Particle.REVERSE_PORTAL, 0, cy, 0, 40, 0.3);
                c.sound(Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 0.7f);
            }
        });
    }

    private static KillAnimation phoenix() {
        final Color orange = Color.fromRGB(255, 140, 0), gold = Color.fromRGB(255, 200, 40);
        return new KillAnimation("phoenix", "&6&lPhoenix", Material.BLAZE_POWDER,
                "A fiery bird spreads its wings and soars upwards.", 56, (c, t) -> {
            final double by = 0.8 + t * 0.045;
            if (t == 0) c.sound(Sound.ENTITY_BLAZE_SHOOT, 1f, 0.6f);
            if (t % 8 == 0 && t < 48) c.sound(Sound.ENTITY_ENDER_DRAGON_FLAP, 0.6f, 1.4f);
            if (t % 2 == 0 && t <= 48) {
                final double grow = Math.min(1, t / 10.0);
                final double flap = Math.sin(t * 0.4) * 0.3;
                for (int side = -1; side <= 1; side += 2) {
                    for (int i = 0; i < 7; i++) {
                        final double phi = Math.toRadians(-15 + i * 13) + flap;
                        final double len = (2.6 - i * 0.22) * grow;
                        final double x1 = side * 0.18, y1 = by + 0.3;
                        final double x2 = side * (0.18 + Math.cos(phi) * len), y2 = y1 + Math.sin(phi) * len;
                        c.line(Particle.FLAME, c.rightX() * x1, y1, c.rightZ() * x1, c.rightX() * x2, y2, c.rightZ() * x2, 4);
                        c.dust(i % 2 == 0 ? orange : gold, 1.1f, c.rightX() * x2, y2, c.rightZ() * x2);
                    }
                }
                c.line(Particle.FLAME, 0, by - 0.2, 0, 0, by + 0.6, 0, 4);
                c.particle(Particle.LAVA, 0, by - 0.3, 0);
            }
            if (t < 48) c.particle(Particle.FLAME, (c.rnd() - 0.5) * 0.3, by - 0.4, (c.rnd() - 0.5) * 0.3, 2, 0.1, 0.2, 0.1, 0.02);
            if (t == 50) {
                c.burst(Particle.FLAME, 0, by, 0, 40, 0.3);
                c.sound(Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1f, 0.9f);
            }
        });
    }

    private static double gauss(double p, double mid, double width) {
        final double d = (p - mid) / width;
        return Math.exp(-d * d);
    }

    /** One heartbeat of an ECG, p in [0, 1). */
    private static double ecg(double p) {
        return 0.12 * gauss(p, 0.2, 0.04) - 0.15 * gauss(p, 0.44, 0.012) + 0.95 * gauss(p, 0.5, 0.012)
                - 0.3 * gauss(p, 0.56, 0.012) + 0.2 * gauss(p, 0.78, 0.05);
    }

    private static KillAnimation heartbeat() {
        final Color green = Color.fromRGB(60, 255, 120);
        return new KillAnimation("heartbeat", "&c&lHeartbeat", Material.REDSTONE,
                "A pulse on the monitor... and it flatlines.", 56, (c, t) -> {
            final double cy = 1.3;
            final double head = -1.8 + Math.min(t, 36) * 0.1;
            final double amp = t < 38 ? 1 : Math.max(0, 1 - (t - 38) / 8.0);
            if (t % 12 == 6 && t < 36) c.sound(Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.6f);
            if (t >= 40 && t <= 52 && t % 3 == 0) c.sound(Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.6f);
            if (t % 2 == 0 && t <= 50) {
                final Color color = amp > 0.01 ? green : Color.RED;
                for (double x = -1.8; x <= head + 1.0E-6; x += 0.07) {
                    final double y = cy + amp * ecg(((x + 1.8) % 1.2) / 1.2);
                    c.dust(color, 1.0f, c.rightX() * x, y, c.rightZ() * x);
                }
                if (t < 36) {
                    final double y = cy + ecg(((head + 1.8) % 1.2) / 1.2);
                    c.particle(Particle.END_ROD, c.rightX() * head, y, c.rightZ() * head);
                }
            }
        });
    }

    private static KillAnimation atom() {
        final Color blue = Color.fromRGB(80, 200, 255), red = Color.fromRGB(255, 70, 70), light = Color.fromRGB(120, 140, 255);
        return new KillAnimation("atom", "&b&lAtom", Material.HEART_OF_THE_SEA,
                "A nucleus and three electron orbits that collapse into a flash.", 52, (c, t) -> {
            final double cy = 1.3;
            final double k = t < 6 ? t / 6.0 : t > 40 ? Math.max(0, 1 - (t - 40) / 8.0) : 1;
            if (t == 0) c.sound(Sound.BLOCK_BEACON_ACTIVATE, 0.5f, 2f);
            if (k > 0) {
                if (t % 2 == 0) {
                    c.dustSphere(red, 1.1f, 0, cy, 0, 0.16 * k + 0.04, 6);
                    c.dustSphere(blue, 1.1f, 0, cy, 0, 0.1 * k + 0.03, 4);
                }
                final double inc = Math.toRadians(60);
                for (int ring = 0; ring < 3; ring++) {
                    final double phi = ring * Math.PI / 3 + t * 0.03;
                    final double hx = Math.cos(phi), hz = Math.sin(phi);
                    final double px = -hz, pz = hx;
                    if (t % 2 == 0) {
                        for (int i = 0; i < 26; i++) {
                            final double a = TAU * i / 26;
                            final double u = Math.cos(a) * 1.15 * k, v = Math.sin(a) * 1.15 * k;
                            c.dust(light, 0.6f, hx * u + px * v * Math.cos(inc), cy + v * Math.sin(inc), hz * u + pz * v * Math.cos(inc));
                        }
                    }
                    final double e = t * 0.4 + ring * 2.1;
                    final double u = Math.cos(e) * 1.15 * k, v = Math.sin(e) * 1.15 * k;
                    final double ex = hx * u + px * v * Math.cos(inc), ey = cy + v * Math.sin(inc), ez = hz * u + pz * v * Math.cos(inc);
                    c.particle(Particle.END_ROD, ex, ey, ez);
                    c.dust(Color.WHITE, 1.4f, ex, ey, ez);
                }
            }
            if (t == 47) {
                c.burst(Particle.FIREWORK, 0, cy, 0, 40, 0.25);
                c.burst(Particle.ELECTRIC_SPARK, 0, cy, 0, 30, 0.4);
                c.sound(Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1f, 1.2f);
            }
        });
    }

    private static KillAnimation quake() {
        final Color dark = Color.fromRGB(35, 25, 20), glow = Color.fromRGB(255, 110, 20);
        return new KillAnimation("quake", "&6&lEarthquake", Material.CRACKED_STONE_BRICKS,
                "The ground cracks and lava bursts out of the cracks.", 50, (c, t) -> {
            final int cracks = 8, seg = 6;
            final double grow = Math.min(1, t / 14.0);
            if (t == 0) c.sound(Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 0.5f);
            if (t < 30 && t % 4 == 0) c.sound(Sound.BLOCK_STONE_BREAK, 0.9f, 0.5f);
            if (t % 2 == 0 && t <= 44) {
                for (int j = 0; j < cracks; j++) {
                    final double base = TAU * j / cracks + c.noise(j, 0) * 0.5;
                    final double len = 3.6 * grow * (0.7 + 0.3 * c.noise(j, 1));
                    double px = 0, pz = 0;
                    for (int i = 1; i <= seg; i++) {
                        final double d = len * i / seg;
                        final double side = (c.noise(j, i + 20) - 0.5) * 0.7;
                        final double nx = Math.cos(base) * d - Math.sin(base) * side;
                        final double nz = Math.sin(base) * d + Math.cos(base) * side;
                        c.dustLine(dark, 1.0f, px, 0.04, pz, nx, 0.04, nz, 3);
                        if (t > 8) c.dust(glow, 0.8f, nx, 0.06, nz);
                        if (t % 6 == 0)
                            c.particleData(Particle.BLOCK, c.groundBlock(), nx, 0.2, nz, 2, 0.1, 0.1, 0.1, 0.03);
                        px = nx;
                        pz = nz;
                    }
                }
            }
            if (t == 30) {
                c.particleData(Particle.BLOCK, c.groundBlock(), 0, 0.5, 0, 80, 0.5, 0.2, 0.5, 0.5);
                c.burst(Particle.LAVA, 0, 0.5, 0, 15, 0.3);
                c.sound(Sound.ENTITY_GENERIC_EXPLODE, 1f, 0.7f);
            }
        });
    }

}
