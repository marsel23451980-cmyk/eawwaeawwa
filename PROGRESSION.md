# pFFA progression update

All new systems are edited **in game** with a chest GUI (`... admin`), no yml editing needed. Every list of rewards
is edited with the same reward editor: XP (battle pass XP), tag, kill animation, kill sound, chat colour, case, console command.
New tags can be created straight from the reward editor.

| Command | What | Admin panel | Permissions |
|---|---|---|---|
| `/rewards` (`/progress`) | hub that opens everything below | | `ffa.rewards` |
| `/quests` (`/quest`, `/missions`) | daily + weekly quests, claim in the menu | `/quests admin`, `/quests reroll daily\|weekly` | `ffa.quests`, `ffa.quests.admin` |
| `/daily` (`/login`) | login streak, day 7 (cycle length is configurable) is the big reward | `/daily admin` | `ffa.daily`, `ffa.daily.admin` |
| `/advent` (`/calendar`) | advent calendar, door N opens on start date + N-1 | `/advent admin` | `ffa.advent`, `ffa.advent.admin` |
| `/achievements` (`/ach`) | achievements -> tags (wear with `/tags`) | `/achievements admin`, `grant\|reset <player> <id>` | `ffa.achievements`, `ffa.achievements.admin` |
| `/killsounds` (`/ks`, `/kill sounds`) | kill sounds, also in `/cosmetic` | `/killsounds admin`, `give\|take <player> <id>` | `ffa.killsounds`, `.admin`, `.all`, `.vip` |
| `/guildwar` (`/gw`) | guild vs guild wars + guild leaderboard | `/guildwar admin`, `/guildwar stop <guild>` | `ffa.guildwar`, `ffa.guildwar.admin` |
| `/boards` | hologram leaderboards for the spawn | `/boards admin`, `create\|delete\|move\|tp\|list` | `ffa.boards.admin` |

## Quest objectives
Kills, killstreak in one life, duel wins (forfeits do not count), kill players that have a killstreak of N+, minutes online.

## Achievement types
Kills, deaths, best killstreak, XP, duel wins, quests completed, login streak, guild wars won.

## Guild wars
A guild leader/officer runs `/gw challenge <guild> [minutes]`, an officer of the other guild clicks the chat message or runs `/gw accept`.
Kills between the two guilds score points. The winner's online members get XP (and optional extra rewards), the loser gets consolation XP.
Wins/points are saved and shown in `/gw top` (sort by wins, points, kills, K/D).

## Hologram boards
Types: player kills / deaths / best killstreak, guild kills, guild war wins. Uses text displays (not saved in the world, respawned from `boards.yml`).
Online players are read from memory so the board is live, offline players from the database.

## Files (plugins/pFFA/)
`quests.yml`, `daily.yml`, `advent.yml`, `achievements.yml`, `killsounds.yml`, `guildwars.yml`, `boards.yml`.
Defaults are written on the first start. Time zone for daily/weekly/advent resets: `/daily admin` (and `/quests admin` -> settings).

## PlaceholderAPI
`%pffa_killsound%`, `%pffa_quests_claimable%`, `%pffa_daily_streak%`, `%pffa_daily_ready%`, `%pffa_achievements_unlocked%`, `%pffa_guildwar_wins%`
