package me.pafias.pffa.objects;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class FfaData {

    /** Defaults used to give existing players the XP they would have earned (data from before the XP system). */
    public static final int DEFAULT_KILL_XP = 10;
    public static final int DEFAULT_DEATH_XP = 5;

    private int kills;
    private int deaths;
    private int killstreak;
    private int xp;

    /** Old data without XP: the XP is worked out from the kills and deaths. */
    public FfaData(int kills, int deaths, int killstreak) {
        this(kills, deaths, killstreak, kills * DEFAULT_KILL_XP + deaths * DEFAULT_DEATH_XP);
    }

    public double getKDR() {
        return kills / (double) (deaths == 0 ? 1 : deaths);
    }

    public FfaData copy() {
        return new FfaData(kills, deaths, killstreak, xp);
    }

}
