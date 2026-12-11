package me.pafias.pffa.animations;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Logger;

/**
 * Drawing helpers handed to a {@link KillAnimation.Frame}.
 * <p>
 * Every coordinate is <b>relative</b> to the place of the kill (the feet of the victim, snapped to the ground):
 * x / z are world axes, y is "up". The helpers {@link #rightX()} / {@link #rightZ()} give you a horizontal axis
 * that is perpendicular to the line killer -&gt; victim, so flat figures (hearts, slashes) face the killer.
 * <p>
 * Particles are spawned through {@link World#spawnParticle}, i.e. every player within the normal particle range sees them.
 */
public final class AnimationContext {

    public static final double TAU = Math.PI * 2;

    private static final Set<Particle> WARNED = new HashSet<>();

    private final World world;
    private final Location origin;
    private final Logger logger;
    private final long seed;
    private final Random random;
    private final Collection<Player> viewers; // null = everybody around
    private final boolean sounds;

    private final double bodyX, bodyZ; // where the victim was looking
    private final double faceX, faceZ; // from the victim towards the killer (or where the victim was looking)

    private BlockData ground;

    // block animations (BlockDisplay entities, no particles)
    private final Plugin plugin; // needed to show entities to a limited set of viewers; may be null
    private final List<Cube> cubes = new ArrayList<>();
    private final Map<String, Object> state = new HashMap<>();
    private int clock;

    /** Hard limit of block entities one animation may have alive at the same time. */
    public static final int MAX_CUBES = 100;
    /** Scoreboard tag of every block entity created here. */
    public static final String CUBE_TAG = "pffa_anim";

    /**
     * @param origin place of the kill
     * @param killer may be null; used to turn flat figures towards the killer
     */
    public AnimationContext(Location origin, Player killer, Logger logger) {
        this(origin, killer, logger, null, true);
    }

    /**
     * @param viewers only these players see / hear the animation; {@code null} = every player nearby
     * @param sounds  {@code false} = particles only
     */
    public AnimationContext(Location origin, Player killer, Logger logger, Collection<Player> viewers, boolean sounds) {
        this(origin, killer, logger, viewers, sounds, null);
    }

    /**
     * @param plugin used to show block entities only to {@code viewers} (null = they are visible to everybody)
     */
    public AnimationContext(Location origin, Player killer, Logger logger, Collection<Player> viewers, boolean sounds, Plugin plugin) {
        this.plugin = plugin;
        this.viewers = viewers;
        this.sounds = sounds;
        this.origin = origin.clone();
        this.world = origin.getWorld();
        this.logger = logger;
        this.seed = new Random().nextLong();
        this.random = new Random(seed);

        final double yaw = Math.toRadians(origin.getYaw());
        this.bodyX = -Math.sin(yaw);
        this.bodyZ = Math.cos(yaw);

        double fx = bodyX, fz = bodyZ;
        if (killer != null && killer.getWorld().equals(world)) {
            final double dx = killer.getLocation().getX() - origin.getX();
            final double dz = killer.getLocation().getZ() - origin.getZ();
            final double len = Math.sqrt(dx * dx + dz * dz);
            if (len > 0.05) {
                fx = dx / len;
                fz = dz / len;
            }
        }
        this.faceX = fx;
        this.faceZ = fz;
    }

    // ------------------------------------------------------------------ info

    public World world() {
        return world;
    }

    /** A copy of the place of the kill. */
    public Location location() {
        return origin.clone();
    }

    /** Unit vector: the direction the victim was looking at (x). */
    public double bodyX() {
        return bodyX;
    }

    /** Unit vector: the direction the victim was looking at (z). */
    public double bodyZ() {
        return bodyZ;
    }

    /** Unit vector from the victim towards the killer (x). Without a killer: where the victim looked. */
    public double faceX() {
        return faceX;
    }

    /** Unit vector from the victim towards the killer (z). */
    public double faceZ() {
        return faceZ;
    }

    /** Horizontal axis "to the right" as the killer sees it (x). */
    public double rightX() {
        return faceZ;
    }

    /** Horizontal axis "to the right" as the killer sees it (z). */
    public double rightZ() {
        return -faceX;
    }

    /** The block under the victim, for BLOCK particles (never air / liquid). */
    public BlockData groundBlock() {
        if (ground == null) {
            BlockData data = null;
            try {
                final Block block = world.getBlockAt(origin.getBlockX(), origin.getBlockY() - 1, origin.getBlockZ());
                if (block.getType().isSolid() && block.getType().isBlock())
                    data = block.getBlockData();
            } catch (Throwable ignored) {
            }
            ground = data != null ? data : Material.STONE.createBlockData();
        }
        return ground;
    }

    // ------------------------------------------------------------------ randomness

    /** Random number in [0, 1), different every run. */
    public double rnd() {
        return random.nextDouble();
    }

    /**
     * Stable pseudo random number in [0, 1): the same (a, b) always returns the same value during ONE run
     * (and a different value in the next run). Handy for things that must not "flicker" from tick to tick.
     */
    public double noise(int a, int b) {
        long h = seed ^ ((long) a * 0x9E3779B97F4A7C15L) ^ ((long) b * 0xC2B2AE3D27D4EB4FL);
        h ^= h >>> 33;
        h *= 0xFF51AFD7ED558CCDL;
        h ^= h >>> 33;
        h *= 0xC4CEB9FE1A85EC53L;
        h ^= h >>> 33;
        return (h >>> 11) * (1.0 / (1L << 53));
    }

    /** Hue 0..1 (wraps around) to a fully saturated colour. */
    public static Color hsv(double hue) {
        hue = hue - Math.floor(hue);
        final double h = hue * 6;
        final int i = (int) Math.floor(h);
        final double f = h - i;
        final double q = 1 - f;
        final double r, g, b;
        switch (i % 6) {
            case 0 -> { r = 1; g = f; b = 0; }
            case 1 -> { r = q; g = 1; b = 0; }
            case 2 -> { r = 0; g = 1; b = f; }
            case 3 -> { r = 0; g = q; b = 1; }
            case 4 -> { r = f; g = 0; b = 1; }
            default -> { r = 1; g = 0; b = q; }
        }
        return Color.fromRGB((int) Math.round(r * 255), (int) Math.round(g * 255), (int) Math.round(b * 255));
    }

    // ------------------------------------------------------------------ sound

    public void sound(Sound sound, float volume, float pitch) {
        if (!sounds) return;
        try {
            if (viewers == null) {
                world.playSound(origin, sound, SoundCategory.PLAYERS, volume, pitch);
            } else {
                for (Player viewer : viewers)
                    if (viewer.isOnline() && viewer.getWorld().equals(world))
                        viewer.playSound(origin, sound, SoundCategory.PLAYERS, volume, pitch);
            }
        } catch (Throwable ex) {
            logger.warning("[Animations] Sound failed: " + ex);
        }
    }

    // ------------------------------------------------------------------ particles

    public void particle(Particle particle, double dx, double dy, double dz) {
        spawn(particle, null, dx, dy, dz, 1, 0, 0, 0, 0);
    }

    /**
     * Note: with count = 0 the offsets are not a random spread but the direction of the particle
     * (and speed is its velocity); some particles (NOTE: colour in offsetX) use it for other things.
     */
    public void particle(Particle particle, double dx, double dy, double dz, int count,
                         double offX, double offY, double offZ, double speed) {
        spawn(particle, null, dx, dy, dz, count, offX, offY, offZ, speed);
    }

    /** BLOCK (BlockData), ITEM (ItemStack), ... particles. */
    public void particleData(Particle particle, Object data, double dx, double dy, double dz, int count,
                             double offX, double offY, double offZ, double speed) {
        spawn(particle, data, dx, dy, dz, count, offX, offY, offZ, speed);
    }

    public void dust(Color color, float size, double dx, double dy, double dz) {
        spawn(Particle.DUST, new Particle.DustOptions(color, size), dx, dy, dz, 1, 0, 0, 0, 0);
    }

    public void dust(Color color, float size, double dx, double dy, double dz, int count,
                     double offX, double offY, double offZ) {
        spawn(Particle.DUST, new Particle.DustOptions(color, size), dx, dy, dz, count, offX, offY, offZ, 0);
    }

    public void dustTransition(Color from, Color to, float size, double dx, double dy, double dz) {
        spawn(Particle.DUST_COLOR_TRANSITION, new Particle.DustTransition(from, to, size), dx, dy, dz, 1, 0, 0, 0, 0);
    }

    /** A straight line of {@code points} particles. */
    public void line(Particle particle, double x1, double y1, double z1, double x2, double y2, double z2, int points) {
        final int n = Math.max(1, points);
        for (int i = 0; i <= n; i++) {
            final double f = i / (double) n;
            particle(particle, x1 + (x2 - x1) * f, y1 + (y2 - y1) * f, z1 + (z2 - z1) * f);
        }
    }

    public void dustLine(Color color, float size, double x1, double y1, double z1, double x2, double y2, double z2, int points) {
        final int n = Math.max(1, points);
        for (int i = 0; i <= n; i++) {
            final double f = i / (double) n;
            dust(color, size, x1 + (x2 - x1) * f, y1 + (y2 - y1) * f, z1 + (z2 - z1) * f);
        }
    }

    /** A horizontal circle around the victim at height {@code y}. */
    public void ring(Particle particle, double y, double radius, int points) {
        if (points < 1) return;
        for (int i = 0; i < points; i++) {
            final double a = TAU * i / points;
            particle(particle, Math.cos(a) * radius, y, Math.sin(a) * radius);
        }
    }

    public void dustRing(Color color, float size, double y, double radius, int points, double rotation) {
        if (points < 1) return;
        for (int i = 0; i < points; i++) {
            final double a = TAU * i / points + rotation;
            dust(color, size, Math.cos(a) * radius, y, Math.sin(a) * radius);
        }
    }

    /** Dust spread evenly over the surface of a sphere. */
    public void dustSphere(Color color, float size, double cx, double cy, double cz, double radius, int points) {
        if (points < 1) return;
        final double golden = Math.PI * (3 - Math.sqrt(5));
        for (int i = 0; i < points; i++) {
            final double y = points == 1 ? 0 : 1 - (i / (double) (points - 1)) * 2;
            final double r = Math.sqrt(Math.max(0, 1 - y * y));
            final double a = golden * i;
            dust(color, size, cx + Math.cos(a) * r * radius, cy + y * radius, cz + Math.sin(a) * r * radius);
        }
    }

    /**
     * Particles flying out of a point in random directions (like a firework burst).
     *
     * @param speed how fast they fly
     */
    public void burst(Particle particle, double dx, double dy, double dz, int count, double speed) {
        for (int i = 0; i < count; i++) {
            final double u = rnd() * 2 - 1;
            final double a = rnd() * TAU;
            final double r = Math.sqrt(1 - u * u);
            spawn(particle, null, dx, dy, dz, 0, Math.cos(a) * r, u, Math.sin(a) * r, speed);
        }
    }


    // ------------------------------------------------------------------ block entities (no particles)

    /**
     * A block made of a {@link BlockDisplay} entity. Everything is relative to the place of the kill; x / y / z is the
     * CENTRE of the block. Moving, scaling and rotating is smoothly interpolated by the client over {@code ticks}.
     * All cubes are removed automatically when the animation ends (or is stopped / deleted / the server stops).
     */
    public static final class Cube {
        private final AnimationContext ctx;
        private final Display entity; // null = limit reached / spawn failed: every call is a no-op
        private final boolean centered; // ItemDisplay: the model is centred on the entity (a block starts at its corner)
        private final int born;
        private double x, y, z, sx = 1, sy = 1, sz = 1;
        private Quaternionf rot = new Quaternionf();
        private Transformation pending;
        private int pendingTicks;

        private Cube(AnimationContext ctx, Display entity, boolean centered, int born) {
            this.ctx = ctx;
            this.entity = entity;
            this.centered = centered;
            this.born = born;
        }

        public boolean alive() {
            return entity != null && entity.isValid();
        }

        /** Moves, scales (per axis) and rotates the block. {@code rot} may be null (no rotation). */
        public Cube to(double x, double y, double z, double sx, double sy, double sz, Quaternionf rot, int ticks) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.sx = sx;
            this.sy = sy;
            this.sz = sz;
            this.rot = rot == null ? new Quaternionf() : new Quaternionf(rot);
            return apply(ticks);
        }

        /** Same as {@link #to} with a cube of the given size. */
        public Cube to(double x, double y, double z, double size, Quaternionf rot, int ticks) {
            return to(x, y, z, size, size, size, rot, ticks);
        }

        /** Moves the block, keeping its size and rotation. */
        public Cube move(double x, double y, double z, int ticks) {
            return to(x, y, z, sx, sy, sz, rot, ticks);
        }

        /** Resizes the block (uniform), keeping its centre and rotation. */
        public Cube size(double size, int ticks) {
            return to(x, y, z, size, size, size, rot, ticks);
        }

        /** Changes the block type at once. */
        public Cube block(BlockData data) {
            if (alive() && entity instanceof BlockDisplay display) {
                try {
                    display.setBlock(data);
                } catch (Throwable ignored) {
                }
            }
            return this;
        }

        /** Changes the item of an item entity (see {@link AnimationContext#item}) at once. */
        public Cube item(ItemStack stack) {
            if (alive() && entity instanceof ItemDisplay display) {
                try {
                    display.setItemStack(stack);
                } catch (Throwable ignored) {
                }
            }
            return this;
        }

        /** Coloured outline around the entity ({@code null} = no outline). */
        public Cube glow(Color color) {
            if (alive()) {
                try {
                    entity.setGlowing(color != null);
                    if (color != null) entity.setGlowColorOverride(color);
                } catch (Throwable ignored) {
                }
            }
            return this;
        }

        public void remove() {
            if (entity != null) {
                try {
                    entity.remove();
                } catch (Throwable ignored) {
                }
            }
        }

        private Cube apply(int ticks) {
            if (!alive()) return this;
            final Transformation transformation = build(centered, x, y, z, sx, sy, sz, rot);
            if (ctx.clock == born) {
                // The client does not interpolate a block that was spawned in this very tick: do it in the next one
                pending = transformation;
                pendingTicks = ticks;
            } else {
                push(transformation, ticks);
            }
            return this;
        }

        private void push(Transformation transformation, int ticks) {
            try {
                entity.setInterpolationDelay(0);
                entity.setInterpolationDuration(Math.max(0, ticks));
                entity.setTransformation(transformation);
            } catch (Throwable ex) {
                ctx.logger.warning("[Animations] Block update failed: " + ex);
            }
        }

        private void flush() {
            if (pending != null) {
                push(pending, pendingTicks);
                pending = null;
            }
        }
    }

    /** Transformation that puts the CENTRE of a {@code sx * sy * sz} block at (cx, cy, cz), rotated by {@code rot} around its centre. */
    private static Transformation build(boolean centered, double cx, double cy, double cz, double sx, double sy, double sz, Quaternionf rot) {
        final Quaternionf q = rot == null ? new Quaternionf() : new Quaternionf(rot);
        if (centered) // item entities are drawn around their own centre: no correction needed
            return new Transformation(new Vector3f((float) cx, (float) cy, (float) cz), q,
                    new Vector3f((float) sx, (float) sy, (float) sz), new Quaternionf());
        final Vector3f half = new Vector3f((float) (sx / 2), (float) (sy / 2), (float) (sz / 2));
        q.transform(half); // where the centre ends up after the rotation (rotation is around the corner)
        final Vector3f translation = new Vector3f((float) cx - half.x, (float) cy - half.y, (float) cz - half.z);
        return new Transformation(translation, q, new Vector3f((float) sx, (float) sy, (float) sz), new Quaternionf());
    }

    /**
     * Spawns a block (a cube of {@code size}) at the given place. Returns a harmless dummy when the per-animation limit
     * ({@link #MAX_CUBES}) is reached, so animations never have to check for null.
     */
    public Cube cube(BlockData data, double dx, double dy, double dz, double size) {
        return spawnDisplay(BlockDisplay.class, false, dx, dy, dz, size, size, size, null, e -> e.setBlock(data));
    }

    /**
     * A flat, ground-hugging block (a "decal", e.g. a crack in the floor): {@code length} x {@code width} blocks,
     * only 3 cm high, turned by {@code yaw} radians around Y. It has no hitbox and nothing can be blocked by it.
     */
    public Cube flat(BlockData data, double dx, double dz, double length, double width, double yaw) {
        return spawnDisplay(BlockDisplay.class, false, dx, 0.03, dz, length, 0.03, width,
                new Quaternionf().rotateY((float) yaw), e -> e.setBlock(data));
    }

    /**
     * An item (a sword, a crystal ...) made of an {@link ItemDisplay}: a flat sprite with a bit of thickness, centred
     * on (dx, dy, dz), {@code size} blocks wide. Moves / scales / rotates exactly like a {@link Cube}.
     * The sprite of a sword points to the upper right; {@code rot} is the starting rotation (null = none).
     * Counts towards {@link #MAX_CUBES}.
     */
    public Cube item(ItemStack stack, double dx, double dy, double dz, double size, Quaternionf rot) {
        return spawnDisplay(ItemDisplay.class, true, dx, dy, dz, size, size, size, rot, e -> {
            e.setItemStack(stack);
            e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
        });
    }

    private <T extends Display> Cube spawnDisplay(Class<T> type, boolean centered, double dx, double dy, double dz,
                                                  double sx, double sy, double sz, Quaternionf rot, Consumer<T> init) {
        if (cubes.size() >= MAX_CUBES) return new Cube(this, null, centered, clock);
        T display = null;
        try {
            final Location at = origin.clone();
            at.setYaw(0f);
            at.setPitch(0f);
            final Transformation start = build(centered, dx, dy, dz, sx, sy, sz, rot);
            display = world.spawn(at, type, e -> {
                init.accept(e);
                e.setPersistent(false); // never saved with the chunk: it can not survive a restart
                e.setGravity(false);
                e.setInvulnerable(true);
                e.setBrightness(new Display.Brightness(15, 15));
                e.setInterpolationDelay(0);
                e.setInterpolationDuration(0);
                e.setTransformation(start);
                e.addScoreboardTag(CUBE_TAG);
                if (viewers != null && plugin != null) e.setVisibleByDefault(false);
            });
            if (viewers != null && plugin != null) {
                for (Player viewer : viewers)
                    if (viewer.isOnline() && viewer.getWorld().equals(world)) viewer.showEntity(plugin, display);
            }
        } catch (Throwable ex) {
            if (display != null) display.remove();
            display = null;
            logger.warning("[Animations] Could not spawn an entity: " + ex);
        }
        final Cube cube = new Cube(this, display, centered, clock);
        cube.x = dx;
        cube.y = dy;
        cube.z = dz;
        cube.sx = sx;
        cube.sy = sy;
        cube.sz = sz;
        if (rot != null) cube.rot = new Quaternionf(rot);
        if (display != null) cubes.add(cube);
        return cube;
    }

    /** Called by the manager once per tick, before the frame is rendered. */
    void advance() {
        clock++;
        for (Cube cube : cubes) cube.flush();
    }

    /** Removes every block of this animation. Safe to call many times. */
    void cleanup() {
        for (Cube cube : cubes) cube.remove();
        cubes.clear();
    }

    /** Per-run storage for animations that need to remember things between ticks (created on first use). */
    @SuppressWarnings("unchecked")
    public <T> T state(String key, Supplier<T> init) {
        return (T) state.computeIfAbsent(key, k -> init.get());
    }

    /** Angle (radians, rotation around Y) that turns the world X axis into {@link #rightX()}/{@link #rightZ()}. */
    public double facingAngle() {
        return Math.atan2(-rightZ(), rightX());
    }

    // ------------------------------------------------------------------ internals

    private void spawn(Particle particle, Object data, double dx, double dy, double dz, int count,
                       double offX, double offY, double offZ, double speed) {
        try {
            if (data == null) {
                // A few particles need a value (e.g. DRAGON_BREATH takes a Float on newer versions)
                final Class<?> type = particle.getDataType();
                if (type == Float.class) data = 1.0f;
            }
            final double x = origin.getX() + dx, y = origin.getY() + dy, z = origin.getZ() + dz;
            if (viewers == null) {
                world.spawnParticle(particle, x, y, z, count, offX, offY, offZ, speed, data);
            } else {
                for (Player viewer : viewers)
                    if (viewer.isOnline() && viewer.getWorld().equals(world))
                        viewer.spawnParticle(particle, x, y, z, count, offX, offY, offZ, speed, data);
            }
        } catch (Throwable ex) {
            // One broken particle must never break the whole animation (or flood the console)
            if (WARNED.add(particle))
                logger.warning("[Animations] Could not spawn particle " + particle + ": " + ex);
        }
    }

}
