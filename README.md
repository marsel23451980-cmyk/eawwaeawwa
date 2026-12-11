# pFFA

The best FFA (Free For All) plugin.

#

### pFFA

This is the default plugin version, which **supports server version 1.17 or newer**.

[Download here](https://pafias.me/minecraft/pFFA/latest/pFFA.jar)

#### Requirements

- **Java 21** or newer (the plugin is compiled for Java 21)
- *(Optional) [packetevents](https://www.spigotmc.org/resources/packetevents-api.80279/)*
  - Required for the following features:
    - NPCs, unless you're using Citizens
    - "sprint-glitch" fix, unless you're running 1.21.4 or newer
- *(Optional) [PlaceholderAPI](https://www.spigotmc.org/resources/placeholderapi.6245/)*
  - Required if you wish to get kills/deaths/kdr placeholders for, for example, with a scoreboard plugin

### pFFA Legacy

This version is meant for those who are running ancient server versions, or just anything before 1.17 really.

[Download here](https://pafias.me/minecraft/pFFA/legacy/pFFA.jar)

#### Requirements

- **Java 8** or higher
- *(Optional) [ProtocolLib](https://www.spigotmc.org/resources/protocollib.1997/)*
- *(Optional) [PlaceholderAPI](https://www.spigotmc.org/resources/placeholderapi.6245/)*
  - For the same reason as in the latest version

## Changes in this build

- **`/disguise`** (alias `/nickname`) and **`/undisguise`** (`ffa.disguise`, default: operators only). `/disguise` gives a random nickname that never
  joined the server and that no premium account has, plus a random skin. Using it again gives another one. The real name is hidden in the tab list,
  above the head, in chat (sent as an unsigned system message, no rank / tag / guild prefix), in `/msg` `/tell` `/w` `/r`, in command output,
  tab-complete and in all pFFA messages. Typing the fake name in a command works; the real name finds nobody. Needs packetevents and 1.20.2+.
  Settings: `disguise` section in `config.yml`.
  - Staff (`ffa.disguise.see`) see every real name (hover the nickname in chat); `/disguise whois <name>` and `/disguise list` show who is who.
    `ffa.disguise.auto` disguises a player automatically on every join.
  - A nickname is only given out when the Mojang API says no premium account has it (a rate limit / outage never counts as "free").
  - Chat, `/msg` and every disguise are also written to `plugins/pFFA/disguise.log`. Skins are cached in `disguise_skins.yml`.
  - Also hidden: death screen, titles, boss bars, action bar. The spectator menu (teleport by UUID) works for disguised players.
  - Placeholders: `%ffa_name%` (the nickname while disguised), `%ffa_realname%`, `%ffa_disguised%`. Use `%ffa_name%` instead of `%player_name%` in public displays.
  - Also hidden: the hover (show entity) and shift-click insertion of vanilla name components (they carried the real UUID / name), and the action bar packet.
  - Not allowed in combat or in a duel (`disguise.block_in_combat`). At most `disguise.max_changes_per_hour` changes per hour (`ffa.disguise.bypass` ignores it).
  - `/disguise <nickname>` (`ffa.disguise.set`): staff choose the nickname themselves.
  - `disguise.name_pool_size`: verified nicknames are kept ready, `/disguise` is instant and works during a Mojang outage.
  - `disguise.keep_chat_color`: the `/chatcolor` colour still applies in chat. `disguise.remember`: same nickname and skin after a rejoin (`disguise_saved.yml`).
  - `disguise.skin_mode` (`mixed` / `list` / `default`) and `disguise.learn_player_skins` for more skin variety.
  - API events: `PlayerDisguiseEvent`, `PlayerUndisguiseEvent`. `/ffa reload` now shows every disguised player under their real identity again.

- **Spawn selector GUI is now fully configurable** (`spawn_menu.yml`, apply with `/ffa reload`): title, 1-6 rows (3 rows = 27 slots),
  a slot / item / name / lore / glow / custom model data per spawn, a default look for all spawns, optional filler item and colors (`&` codes).
  Lore placeholders: `{name}`, `{players}` (live player count shown when hovering the item), `{permission}`. Open menus refresh every
  `update_interval_ticks`. Players-per-spawn uses the spawn's detection radius (`player_detection_radius` in `spawns/<name>.json`, default 20).
  - `/ffa savespawn <name> [permission]` now also adds the spawn to `spawn_menu.yml` (first free slot, held item = material) and warns if the name exists.
  - `/ffa deletespawn <spawn>` (`ffa.deletespawn`): deletes the spawn file and its menu entry.
  - `/ffa spawnslot <spawn> <slot>` (`ffa.savespawn`): moves a spawn to another slot in-game.

- **`/ft3`, `/ft5`, `/ft10`, `/ft15`, `/ft20`, `/ft50`**: first-to-N duels. `/ftN <player>` challenges a player within 10 blocks
  (`ft10.max_distance`), `/ftN accept|deny [player]`, `/ftN leave` to forfeit (accept/deny/leave work with any of them).
  - Score is shown in chat and in a green "FFA PvP" sidebar scoreboard (score, "1st to N!", both players' ping, `eu.ffa.gg`).
  - Every round both players are teleported to their start positions, healed to full health (no saturation),
    get the duel kit again; the round starts immediately (no countdown). There is a single duel kit (`ft10.kit`, default: first kit).
  - Both players only see each other (everybody else is hidden, chat is isolated, other players' sounds are muted
    when packetevents is installed). Nobody else can damage them, and they cannot damage anybody else.
  - Duel kills never count towards FFA stats. Leaving the server forfeits the duel.
  - Everybody else can watch the duelists (`ft10.visible_to_others`, default `true`), but cannot interfere
    (no damage, no chat). Duelists only see each other.
  - Settings: `ft10` section in `config.yml`. Permission: `ffa.ft10` (default: everyone).
- `/spawn` is blocked during combat (combatlog) and during duels; the old "You cannot do that here" restriction was removed.
- Auto-update was removed.
- **`/trims`**: menu with every armor trim pattern and every trim material (all colours) known to the server. The choice is saved
  and re-applied to the armor every time a kit is given. `/trims remove` takes it off. Permission: `ffa.trims`.
- **`/tags`**: chat tags / titles. Admins (`ffa.tags.admin`) create them in game:
  `/tags create <id> <display>` (with `&` colour codes), `/tags setdisplay|setdesc|setperm|delete`, `/tags give|take <player> <id>`.
  Players open `/tags`, or use `/tags set <id>` and `/tags none`. A tag with a permission set is only usable by players with that
  permission or those it was given to. Placeholders: `%ffa_tag%`, `%ffa_tag_id%`. Tags are stored in `tags.yml`, selections in `cosmetics.yml`.
- **`/guilds`** (aliases `/guild`, `/clan`, `/clans`): guilds (clans) for the FFA server. Everything is configured in the `guilds` section of `config.yml`.
  - `/guilds create <name> <tag>`, `info [guild|player]`, `members [guild]`, `list [page]`, `top` (by kills).
  - Roles: **Leader**, **Officer**, **Member**. Officers+ can `invite <player>` / `kick <player>`; the leader can `promote|demote|transfer <player>`,
    `color <color>`, `desc <text>` and `disband confirm`.
  - Invites have clickable `[ACCEPT]` / `[DENY]` buttons and expire (`invite_timeout_seconds`). Players answer with `/guilds accept|deny [guild]`.
  - Guild chat: `/gc <message>` or `/guilds chat` to toggle (all your messages go to the guild). Admins with `ffa.guilds.spy` see every guild chat.
  - By default the guild tag is NOT shown in chat (`guilds.chat_prefix: false`); show it next to the nick through TAB with `%ffa_guild_tag%` (`guilds.tag_format` controls its look). Tags (`/tags`) are likewise hidden from chat (`tags.chat_prefix: false`) and shown only via `%ffa_tag%` in TAB. Guild kills/deaths are counted from FFA kills only
    (never duels, never guildmate kills). Guildmates can hit each other (there is no friendly-fire protection); killing a guildmate does not count for the guild stats.
  - Admin: `/guilds admin disband <guild>`, `/guilds admin kick <player>` (`ffa.guilds.admin`).
  - Data: `guilds.yml`. Placeholders: `%ffa_guild%`, `%ffa_guild_display%` (name in the guild colour), `%ffa_guild_color%`, `%ffa_guild_tag%`, `%ffa_guild_tag_raw%`, `%ffa_guild_role%`, `%ffa_guild_members%`,
    `%ffa_guild_kills%`, `%ffa_guild_deaths%`, `%ffa_guild_kdr%`. Permissions: `ffa.guilds`, `ffa.guilds.create` (both default: everyone).
- **`/chatcolor`** (aliases `/chatcolour`, `/mycolor`): choose the colour of your chat messages. `/chatcolor` opens a menu with the 16 colours,
  `/chatcolor <color>` picks one, `/chatcolor #RRGGBB` sets a hex colour (`ffa.chatcolor.hex`), `/chatcolor bold|italic` toggles a format
  (`ffa.chatcolor.format`), `/chatcolor reset` removes it. Colours can be locked per permission with `chatcolor.permission_required`
  (then `ffa.chatcolor.<name>` is needed). Stored in `chatcolors.yml`. Placeholder: `%ffa_chatcolor%`. Permission: `ffa.chatcolor` (default: everyone).
- **XP**: every kill gives `xp.per_kill` (default 10) and every death `xp.per_death` (default 5); duel rounds count too. There are no chat
  messages about it: use `%ffa_xp%` (and `%ffa_xp_needed%`, the XP still missing for a guild) in the TAB scoreboard. Creating a guild needs
  `guilds.create_min_xp` XP (default 1000). XP is stored with the other stats (file / MySQL `xp` column, added automatically / Mongo `xp`);
  players from before the XP system get `kills * 10 + deaths * 5` once.
- **`/animations`** (aliases `/animation`, `/killanimations`): kill animations. The animation the killer picked is played where the victim died.
  **Page 1** of the menu: 45 animations made only of vanilla particles and sounds (nothing to clean up).
  **Page 2: 12 "crazy" block animations** (`pillars`, `rubik`, `blocktornado`, `singularity`, `debris`, `blockmeteor`, `blockskull`, `blockheart`,
  `tntrain`, `equalizer`, `jenga`, `dna`) made of temporary `BlockDisplay` blocks and sounds, **no particles**. The blocks are removed when the
  animation ends / is stopped / deleted / the plugin is disabled and are never saved with the chunk (max 100 blocks per animation,
  `animations.max_concurrent_blocks` at a time). **Block animations are for operators only** (`ffa.animations.blocks`, default: op); later give
  `ffa.animations.blocks` to a donator rank (all of them) or `ffa.animations.<id>` (one of them). Each animation lasts **at most 3 seconds**
  (hard limit in code). `/animations` opens a menu (LMB select, RMB preview, Shift+RMB delete for admins), `/animations select <id>`, `random`,
  `preview <id>`, `remove` (take your own animation away: nothing is played), `stop` (stop the one that is running).
  **Page 3: 12 sword animations** (`heavenly`, `excalibur`, `bladestorm`, `swordrain`, `crossblades`, `frostblade`, `hellblade`, `sakurablade`, `thunderblade`, `soulreaper`, `voidblade`, `swordhalo`):
  giant swords (`ItemDisplay`, no resource pack) with particles, sounds and flat ground cracks; no blocks in the way, nothing stays behind.
  Admins (`ffa.animations.admin`): `delete <id>` (or Shift+RMB in the menu) deletes an animation **for good, for everybody** and always asks
  to confirm (a window in the menu, `/animations delete <id> confirm` within 20 seconds in chat). **It can not be undone**: the animation is
  removed from memory, from every player's selection and from `animations.default` / `disabled` / `permission_required`, and its id is
  stored in `animations.yml` (`purged`) so it is not loaded again. Because animations are part of the plugin jar, to get rid of the code
  itself also delete its method from `KillAnimations.java` / `BlockAnimations.java` / `SwordAnimations.java`. Also `stopall`.
  Settings in the `animations` section of `config.yml`: `default`, `show_to_all`, `sounds`, `in_duels` (also in /ft duels), `max_concurrent`, `max_concurrent_blocks`, `disabled`, `permission_required`
  (then `ffa.animations.<id>` / `ffa.animations.*` is needed). Own animations: add a method to `KillAnimations.java` (particles), `BlockAnimations.java` (blocks) or `SwordAnimations.java` (swords). Stored in `animations.yml`.
  Placeholder: `%ffa_animation%`. Permission: `ffa.animations` (default: everyone).
- **`/ma`** (alias `/mediaarena`): media arena. `/ma` teleports you to the arena, `/ma invite <player>` invites a player
  (clickable [ACCEPT] / [DENY], or `/ma accept|deny`), `/ma leave` returns to the lobby, `/ma setspawn` sets the arena spawn
  (stored in `mediaarena.yml`). Blocked during duels and combat. Permissions: `ffa.ma` (default: op), `ffa.ma.admin` (default: op).

- **`/cases`** (aliases `/case`, `/crate`, `/crates`): **configurable cosmetic cases.** A case holds **armor trims, tags, chat colours and kill animations**,
  each with a weight (higher = drops more often). Players hold cases, open them in a menu (a scrolling roulette) and the reward is added
  to their `/trims`, `/tags`, `/chatcolor` or `/animations` like anything given by an admin. Everything is edited in game, no restart needed.
  * **Cases are opened at an Ender Chest.** Look at an Ender Chest and run `/cases setchest` (`/cases removechest` undoes it, `/cases chests` lists them).
    Players right-click it: the lid opens, the menu with their cases shows up (left-click opens, right-click shows the contents and the chances)
    and the roulette scrolls. Case chests can't be broken (admins: sneak + break) or blown up. `cases.any_ender_chest: true` makes every Ender Chest a case chest.
    `/cases` / `/cases open` only show the player his balance unless `cases.allow_command_open: true` (operators can always use them to test).
  * Players: `/cases balance` (and the chest above).
  * Admins (`ffa.cases.admin`): `/cases give <player> <case> [amount]`, `/cases take <player> <case> [amount]` (the player can be offline),
    `/cases giveall <case> [amount]`, `/cases create <id> [name]`, `/cases edit <id>`, `/cases admin` (menu with all cases),
    `/cases delete <id> confirm`, `/cases list`, `/cases preview <id>`, `/cases reload`.
  * The **case editor** (`/cases edit <id>`): rename (colour codes and `&#RRGGBB` work), icon (the item in your main hand), description (`|` = new line),
    "no duplicates" switch, give yourself one to test. **Add rewards** opens a picker per category (trims = every pattern of the server, tags = your `/tags`,
    chat colours = the 16 colours + `hex` + `format`, animations = every kill animation): click an entry to add or remove it, or "Add all".
    Left-click a reward to change its weight (type the number in chat), Shift + right-click removes it.
  * **No duplicates** (default on): a player never gets something he already owns (also counting the battle pass); if he owns everything in the case,
    it can't be opened and is not used up. The reward is given the moment the case is opened, closing the roulette early changes nothing.
  * Trim rewards give the *pattern*; the player picks the material in `/trims`. The chat colour rewards `hex` and `format` unlock custom hex colours and bold / italic.
  * Files: `cases.yml` (the cases), `case_balances.yml` (who holds how many). Config: `cases.default_weight`. Permissions: `ffa.cases` (everyone), `ffa.cases.admin` (op).

## NPC management (`/ffa npc`, permission `ffa.npc`)

- `/ffa npc list`: list all NPCs
- `/ffa npc move <name>`: move the NPC to your current location
- `/ffa npc rename <name> "<nametag>"`: change the displayed nametag (`&` codes and `&#rrggbb` work).
  The NPC id (`<name>`) stays the same, so its kit/spawn link is not broken.
- `/ffa npc color <name> <color>`: recolor the nametag. `<color>` is a name (`red`, `gold`...), a code (`&c`) or hex (`#ff8800`)
- Works with both the Citizens and the built-in packet NPCs.
