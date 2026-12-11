package me.pafias.pffa.animations;

import org.bukkit.Material;

import java.util.Locale;

/**
 * One kill animation: an id, a menu entry (name / icon / description) and a {@link Frame} that is called once
 * per server tick. No resource pack is needed.
 * <ul>
 *     <li>{@link Category#CLASSIC}: made of particles and sounds only (menu page 1).</li>
 *     <li>{@link Category#BLOCKS}: made of temporary block entities (BlockDisplay) and sounds, NO particles
 *     (menu page 2). They are removed by the manager when the animation ends, so nothing stays in the world.
 *     Only for players with {@code ffa.animations.blocks} (default: operators).</li>
 * </ul>
 * <p>
 * The length is capped at {@link #MAX_TICKS} (3 seconds); a longer value is silently shortened.
 */
public final class KillAnimation {

    /** Hard limit: 3 seconds. */
    public static final int MAX_TICKS = 60;

    public enum Category {
        /** Particles + sounds. */
        CLASSIC,
        /** Block entities + sounds, no particles. Needs a permission (see {@code AnimationManager#canUse}). */
        BLOCKS,
        /** Swords (ItemDisplay) + particles + sounds, no blocks in the way (menu page 3). */
        SWORDS
    }

    @FunctionalInterface
    public interface Frame {
        /**
         * @param c    where / how to draw (all coordinates are relative to the place of the kill)
         * @param tick 0 .. {@link KillAnimation#ticks()} - 1
         */
        void render(AnimationContext c, int tick);
    }

    private final String id;
    private final String displayName;
    private final Material icon;
    private final String description;
    private final int ticks;
    private final Frame frame;
    private final Category category;

    public KillAnimation(String id, String displayName, Material icon, String description, int ticks, Frame frame) {
        this(Category.CLASSIC, id, displayName, icon, description, ticks, frame);
    }

    public KillAnimation(Category category, String id, String displayName, Material icon, String description, int ticks, Frame frame) {
        this.category = category;
        this.id = id.toLowerCase(Locale.ROOT);
        this.displayName = displayName;
        this.icon = icon;
        this.description = description;
        this.ticks = Math.max(1, Math.min(MAX_TICKS, ticks));
        this.frame = frame;
    }

    public Category category() {
        return category;
    }

    public boolean isBlocks() {
        return category == Category.BLOCKS;
    }

    public boolean isSwords() {
        return category == Category.SWORDS;
    }

    /** True when the animation spawns temporary entities (blocks / swords) that have to be cleaned up. */
    public boolean usesEntities() {
        return category != Category.CLASSIC;
    }

    /** Lower-case id, used in the command, in the config and in the permission. */
    public String id() {
        return id;
    }

    /** Name with &amp;-codes. */
    public String displayName() {
        return displayName;
    }

    public Material icon() {
        return icon;
    }

    public String description() {
        return description;
    }

    /** Length in ticks (1 .. 60). */
    public int ticks() {
        return ticks;
    }

    public double seconds() {
        return ticks / 20.0;
    }

    /** Permission that is needed when the animation is listed in {@code animations.permission_required}. */
    public String permission() {
        return "ffa.animations." + id;
    }

    void render(AnimationContext context, int tick) {
        frame.render(context, tick);
    }

}
