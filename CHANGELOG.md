# Changelog

The section of a version is published as its changelog, also for its alpha and beta versions.

## 2.1.0

**Folia**

- MyPermissions now runs on Folia servers for Minecraft 1.21.11 or newer, with the same JAR
- Folia doesn't let plugins use teams. Prefixes and suffixes are shown in the chat and the player list there, but not above the heads of players.

**Fabric**

- There are separate JARs for Fabric servers: for Minecraft 26.1.2 to 26.4.1, for 1.21.9 to 1.21.11 and for 1.21.1 to 1.21.8. They need the Fabric API, and players don't have to install anything.
- Other mods get the permissions through the permission API of Fabric or the older fabric-permissions-api. If nothing is set, they still decide themselves.
- Commands, web interface, database, prefixes, suffixes and OP of groups work like on Paper. The menu `/group config` doesn't exist on Fabric.

**Forge**

- There are separate JARs for Forge servers: for Minecraft 1.21.11 to 26.4.1, for 1.21.9 to 1.21.10, for 1.21.6 to 1.21.8 and for 1.21.1 to 1.21.5. Players don't have to install anything.
- Other mods get the permissions through the permission API of Forge. MyPermissions chooses itself in the settings of Forge if no other mod was chosen.
- Everything else works like on Fabric

**NeoForge**

- There are separate JARs for NeoForge servers: for Minecraft 1.21.11 to 26.4.1, for 1.21.9 to 1.21.10 and for 1.21.1 to 1.21.8. Players don't have to install anything.
- Other mods get the permissions through the permission API of NeoForge. MyPermissions answers them if no other mod was chosen in the settings of NeoForge.
- Everything else works like on Fabric

**Velocity**

- There is a separate JAR for the proxy Velocity, version 3.4.0 or newer. It decides about the commands and plugins of the proxy, for example `/server` and `/glist`.
- On the proxy, all commands start with `/mpv`, for example `/mpv group create Admin`, so the commands of the servers behind it still work
- The proxy can share a database with the servers. OP, prefixes and suffixes have no effect on it.

## 2.0.0

**Before you update**

- If two groups of a player disagree about a permission, the group with the higher rank wins now. Until now, it was the group that the player got last. Existing servers keep the old rule until you run `/mp migrate`: it first shows which players would get or lose permissions, and `/mp migrate confirm` applies it.
- `/mp migrate confirm` also binds the files of players who are offline to their UUID

**In-game menu**

- `/group config` has a new design. It shows the current settings of the group and a preview of the prefix and suffix.
- Players and permissions each have one list with pages, a filter and a search. Left click grants a permission, right click negates it.
- The list also contains the permissions of the server and those that plugins register while running
- You type prefixes and suffixes into the chat instead of on a sign. The menu no longer replaces the block you stand in.
- The default group can be set in the menu, the button had no function before
- Several players can use the menu at the same time
- The menu closes if the group gets deleted or you lose the permission for `/group`

**Names and UUIDs**

- Groups and permissions now belong to the UUID of a player. Players keep them after changing their name, and nobody gets the rights of an admin by taking over an old name.
- Existing players are bound at their next join. You can turn this off with `UUID-Check: false` in the `config.yml`.

**Inheritance**

- Groups can inherit from each other: `/group setparent Admin Moderator`, or in the menu of `/group config`. The group gets the permissions of the other one, and its prefix and suffix if it has none itself. Rank and OP are not inherited.
- `/group info <group>` shows all settings of a group
- `/group create <group> <group to copy>` also copies negated permissions

**Temporary groups and permissions**

- `/group addplayer Steve Vip 30d` adds a player for some time. This also works with `/permissions add` and `/permissions negate`. Doing it again extends the time.
- It ends within a second, also if the player is offline. The time goes on while the server is stopped.
- `/permissions info <player>` shows everything that is saved about a player, including when it ends

**Moving from LuckPerms**

- `/mp import <export>` shows what an export of LuckPerms contains and what isn't supported, and imports groups and players with `confirm`. The README has the steps.

**Database for several servers**

- Groups and players can be saved in a MariaDB or MySQL database instead of files, and several servers can share them. Changes reach all servers within about a second.
- `/mp migrate database` copies everything from the files, `/mp migrate files` copies it back
- If the database fails, the servers go on and save all changes as soon as it is back
- If a file of a player or group can't be read, nothing overwrites it. Until now, it counted as empty, and the next change deleted what was in it.
- Mistakes in the `config.yml` no longer stop the plugin: an impossible port becomes 8080, and `True` or spaces behind a value count as `true`
- Files stay the default, and nothing changes in them

**Commands**

- `/mp check <player> <permission>` shows if a player has a permission, and which group or setting decides that
- Every command answers now. Mistakes are explained, with the right usage or a suggestion if you mistyped a command or group.
- Tab completion suggests all permissions that the server and the plugins know
- `/group help`, `/permissions help` and `/mp help` list all commands with their arguments
- Upper and lower case no longer matter for the names of players
- `/group setprefix` and `/group setsuffix` accept spaces. Quotes keep spaces at the start and end.
- `/group setdefault` immediately adds all players that are online
- `/group setop` and `/excludefromdefault` only accept `true` or `false`. Until now, a typo took OP away.
- Commands tell you if a permission has no effect, because it is also negated
- `/group create` tells you if players still belong to a deleted group with the same name, because they get the rights of the new one

**Performance**

- Groups and players are kept in memory instead of being read from the disk again for every check. Joining, commands and the menu stay fast with tens of thousands of known players.
- If you edit files by hand, run `/mp rl` afterwards. Until now, changes to some files worked without it.

- Only players whose permissions, prefix or suffix really changed are updated. Large updates are spread over several ticks, and `/mp rl` no longer blocks the server while it reads the players.
- Joining players no longer cause the commands of everyone else to be sent again
- All permissions of a player are applied in one step, even if there are hundreds

**Reliability**

- A mistake in the file of a group no longer makes groups disappear or takes OP away. The groups stay as they were, and `/mp rl` and the console tell which file to fix.
- Files are saved safely: a crash or a full disk no longer leaves empty files

**Fixed**

- Players who leave their last group lose its prefix and suffix immediately instead of at the next restart
- All commands except `/group config` now also work over RCON
- `/mp setnamecolor` works in the console and in command blocks, and reports unknown players
- `/group getdefault` works in the console and in command blocks, and no longer causes an error if there is no default group
- Tab completion of `/group` suggests the right values for the third argument

**Web interface**

- New design for all pages, with a light and a dark theme that follow your system. It also works well on phones.
- Permissions are one list with a search. It suggests the permissions of your server and all its plugins, and you allow or deny each with one click. You can still edit them as text.
- You type colors with `&`, like in the commands, or choose them from a palette. A preview shows the prefix and suffix with the colors of the game.
- Groups are sorted by rank, and marked if they are the default group or have OP
- The page of a player shows the groups and lets you change them. You can also keep a player out of the default group there.
- Players show the prefix, suffix and name color they have in the game
- You choose from which group another one inherits, and see what it gets
- You add groups and permissions for some time, and see when they end
- If the database can't be reached when the server starts, every page tells the reason
- Long lists of players have pages, a search and a filter by group, so the web interface stays fast on large servers
- Every change is confirmed, and errors say what went wrong
- You can log out. You stay logged in as long as you use the web interface, and are logged out after 30 minutes without a click.
- After 5 wrong passwords, an address has to wait a minute
- Requests have a maximum size, and the number of connections is limited. Until now, anybody who could reach the page could fill the disk of the server without logging in.
- Unknown groups and players show a page that says so
- The browser only loads scripts of the plugin itself, which protects against injected code

## 1.3.7

**Security**

- Fixed a security issue in the web interface that made it possible to get around the login. If you use the web interface, please update.
- If the web password is empty or still `admin`, a random one is generated on start. You find it in the `config.yml` under `Web-Password`.

**Fixed**

- OP, prefix, suffix and rank changed in the web interface are saved and apply to online players immediately
- `/group delete` deletes the right group
- `/group deletesuffix` no longer removes the prefix
- Prefixes and suffixes with spaces survive a restart
- Removed permissions no longer stay active until the player reconnects
- Name colors apply as soon as a player joins

**Changed**

- OP given with `/op` is kept when a player leaves a group. OP that comes from a group is removed as soon as none of the player's groups has OP. If an operator in an OP group should stay OP without the group, run `/op <player>` once after the update.
- Names of new groups may only contain letters, digits, `_` and `-`
