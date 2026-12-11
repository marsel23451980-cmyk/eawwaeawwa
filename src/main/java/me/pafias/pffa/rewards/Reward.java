package me.pafias.pffa.rewards;

/**
 * One reward of a quest, achievement, login day, advent door or guild war.
 * <ul>
 *     <li>XP: {@code amount} XP (this is the XP of the battle pass)</li>
 *     <li>TAG / ANIMATION / KILLSOUND / CHATCOLOR: unlocks the item with the id/name in {@code value}</li>
 *     <li>CASE: {@code amount} cases with the id in {@code value}</li>
 *     <li>COMMAND: console command in {@code value}; %player% is the player's name</li>
 * </ul>
 */
public record Reward(Type type, String value, int amount) {

    public enum Type {XP, TAG, ANIMATION, KILLSOUND, CHATCOLOR, CASE, COMMAND}

    public static Reward xp(int amount) {
        return new Reward(Type.XP, "", amount);
    }
}
