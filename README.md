# MyPermissions

MyPermissions is a permissions plugin for Spigot, Paper and Folia servers, for Fabric, Forge and NeoForge servers, and for the proxy Velocity. You manage permissions, groups, prefixes and suffixes with commands, an in-game menu or a web interface.

This README describes version 2.1.0.

## Features

- **Groups** with their own permissions, prefix, suffix, rank and OP status
- **Player permissions** that take priority over group permissions
- **Negated permissions** to take single permissions away from a group or player
- **Default group** that players join automatically
- **Name colors** for individual players
- **In-game menu** to edit a group without typing commands, with filters and a search for players and permissions
- **Web interface** to manage groups and players in the browser

## Requirements

- A Spigot or Paper server for Minecraft 1.21 or newer, or a Folia server for Minecraft 1.21.11 or newer
- For Fabric: a server for Minecraft 1.21.1 to 1.21.11 or 26.1.2 to 26.4.1 with the [Fabric API](https://modrinth.com/mod/fabric-api), see [Fabric](#fabric)
- For Forge: a server for Minecraft 1.21.1 to 26.4.1, see [Forge](#forge)
- For NeoForge: a server for Minecraft 1.21.1 to 26.4.1, see [NeoForge](#neoforge)
- For the proxy: Velocity 3.4.0 or newer, see [Velocity](#velocity)
- Java 21 or newer, Java 25 for Minecraft 26.1 or newer
- Optional: [EssentialsX](https://essentialsx.net/), see [EssentialsX](#essentialsx)

## Installation

1. Download the plugin from [Modrinth](https://modrinth.com/plugin/mypermissions), [Hangar](https://hangar.papermc.io/ManatorDE/MyPermissions) or [BukkitDev](https://dev.bukkit.org/projects/mypermissions).
2. Put the JAR file into the `plugins` folder of your server.
3. Restart the server. MyPermissions creates its files in `plugins/MyPermissions`.

To update, stop the server, replace the JAR file and start the server again. Your groups and players are kept.

## Quick start

Run these commands in game as an operator, or in the console without the `/`. They create a default group for everyone and an admin group:

```
/group create Player
/group setdefault Player
/group add Player essentials.home

/group create Admin
/group setprefix Admin &c[Admin]
/group setrank Admin 10
/group add Admin mypermissions.admin
/group addplayer Steve Admin
```

Players who are online join the default group immediately, everyone else the next time they join the server. A player has to have been on the server once before you can add them to a group or give them permissions.

## Commands

All commands need the permission `mypermissions.admin`. Operators have it automatically. The commands also work in the console, in command blocks and over RCON.

### Groups

| Command | Description |
| --- | --- |
| `/group create <group> [group to copy]` | Creates a group. With a second group, its permissions, negations and rank are copied once. |
| `/group delete <group>` | Deletes a group |
| `/group config <group>` | Opens the in-game menu for a group (players only) |
| `/group add <group> <permission>` | Adds a permission |
| `/group remove <group> <permission>` | Removes a permission |
| `/group negate <group> <permission>` | Negates a permission |
| `/group removenegation <group> <permission>` | Removes a negation |
| `/group addplayer <player> <group> [duration]` | Adds a player to a group, optionally only for some time |
| `/group removeplayer <player> <group>` | Removes a player from a group |
| `/group getplayers <group>` | Lists the players of a group |
| `/group getgroups <player>` | Lists the groups of a player |
| `/group setdefault <group>` | Sets the default group |
| `/group getdefault` | Shows the default group |
| `/group setprefix <group> <prefix>` | Sets the prefix |
| `/group getprefix <group>` | Shows the prefix |
| `/group deleteprefix <group>` | Deletes the prefix |
| `/group setsuffix <group> <suffix>` | Sets the suffix |
| `/group getsuffix <group>` | Shows the suffix |
| `/group deletesuffix <group>` | Deletes the suffix |
| `/group info <group>` | Shows all settings of a group |
| `/group setparent <group> <parent>` | Lets a group inherit from another one, see [Permissions](#permissions) |
| `/group removeparent <group>` | Stops a group from inheriting |
| `/group setrank <group> <number>` | Sets the rank |
| `/group setop <group> <true\|false>` | Gives OP to all players of the group or takes it away |

Names of players and groups can be typed in upper or lower case. `/group help`, `/permissions help` and `/mp help` list all commands in the game.

Names of new groups may only contain letters, digits, `_` and `-`.

### Players

| Command | Description |
| --- | --- |
| `/permissions info <player>` | Shows the groups, permissions and settings of a player |
| `/permissions add <player> <permission> [duration]` | Gives a permission to a player |
| `/permissions remove <player> <permission>` | Removes a permission from a player |
| `/permissions negate <player> <permission> [duration]` | Negates a permission for a player |
| `/permissions removenegation <player> <permission>` | Removes a negation |
| `/excludefromdefault <player> <true\|false>` | With `true`, the player is no longer added to the default group. Players who are already in it stay in it. |

A duration is for example `30m`, `12h`, `30d` or `1d12h`. The units are `s`, `m`, `h`, `d`, `w`, `mo` (30 days) and `y` (365 days). If a player already has the group or permission for some time, the duration is added to it. Without a duration it becomes permanent.

### Plugin

| Command | Description |
| --- | --- |
| `/mp help` | Lists the commands |
| `/mp check <player> <permission>` | Shows if a player has a permission and why |
| `/mp migrate [confirm\|database\|files]` | Shows what changes with the rules of version 2.0.0. With `confirm`, it applies them. With `database` or `files`, it moves all groups and players, see [Database](#database). |
| `/mp import <export> [confirm]` | Shows what an export of LuckPerms contains. With `confirm`, it imports it, see [Moving from LuckPerms](#moving-from-luckperms). |
| `/mp reload` | Reads the config, groups and players again. `/mp rl` does the same. |
| `/mp setnamecolor <player> <color>` | Sets the name color of a player, for example `&b` |
| `/mp setprefixspace <true\|false>` | Adds a space between prefix and name |
| `/mp setsuffixspace <true\|false>` | Adds a space between name and suffix |
| `/mp enableEssentialsFix` | Turns the display name of EssentialsX off |
| `/mp disableEssentialsFix` | Turns the display name of EssentialsX on again |

## How it works

### Permissions

- A player gets the permissions of all their groups.
- Permissions and negations set for the player directly override those of the groups.
- If the same permission is both added and negated in one place, the negation wins.
- A group can inherit from another one with `/group setparent Admin Moderator`. It gets all permissions and negations of the parent, including those that the parent inherits. Its own settings override them. Prefix and suffix are inherited if the group has none. Rank and OP are not inherited.
- If two groups disagree about a permission, the group with the higher rank wins. If both have the same rank, the one listed last in the player's `groups.yml` wins.
- **Updating from a version before 2.0.0:** The rank doesn't decide until you run `/mp migrate confirm`, so that no permissions change by surprise. `/mp migrate` shows what would change.
- `/mp check <player> <permission>` shows which group or setting decides.
- Wildcards such as `essentials.*` only work if the other plugin supports them. MyPermissions does not expand them.

### Players and names

Groups and permissions belong to the UUID of a player. The folders in `players` are still named after the players, so they are easy to find.

- **A player has a new name:** The folder is renamed at the next join, and the player keeps everything.
- **Somebody else has the name now:** The new player starts without the old groups and permissions. The old folder gets the UUID as its name until its owner joins again.
- **Updating from a version before 2.0.0:** Every player is bound at the next join. The console warns if a player who has never been on the server gets rights that way.
- **Switching to online mode:** Players keep everything if they join with the same name. After switching to offline mode, everyone starts without rights, because anybody could join with the name of an admin. They come back when the server is in online mode again.

Behind a proxy, set up IP forwarding, so that the server gets the real UUIDs. If your players have changing UUIDs for another reason, set `UUID-Check: false`.

### Prefix, suffix and rank

If a player is in several groups, the group with the highest rank provides the prefix and suffix. The commands and the in-game menu accept color codes with `&`, for example `&c` for red. On Folia, prefix and suffix are in the chat and the player list, but not above the heads of players, because Folia doesn't let plugins use teams.

Put a prefix in quotes to keep spaces at the start or end, for example `"&c[Admin] "`, or turn on `Prefix-Space` if you only need a space before the name.

### OP through groups

If a group has OP, all its players get OP. As soon as none of a player's groups has OP, the player loses it again, even while offline.

OP that you give with `/op` is kept. MyPermissions marks it with `ManualOp: true` in the player's `config.yml`, and `/deop` removes the mark.

- **Updating from a version before 1.3.7:** On start, operators who are not in a group with OP are marked automatically. Operators who are in such a group are not marked. If they should stay OP without the group, run `/op <player>` once more.
- **Other plugins:** OP that another plugin or `/execute` gives is not marked. The player loses it at the next reload unless one of their groups has OP.

### Moving from LuckPerms

1. Run `/lp export backup` while LuckPerms is still installed. This works with every storage of LuckPerms.
2. Install MyPermissions and run `/mp import backup`. It only shows what would be imported and what isn't supported.
3. Run `/mp import backup confirm`.
4. Remove LuckPerms and restart the server.

Weights become ranks, and temporary groups and permissions of players keep their end. Existing groups stay as they are, and existing players keep what they have. These things don't exist in MyPermissions and are left out: entries for single servers or worlds, meta values, tracks, prefixes of single players, temporary entries of groups, and entries for several permissions at once. `*` only works for plugins that support it.

### EssentialsX

EssentialsX sets its own display names, which would hide the prefixes of MyPermissions. MyPermissions therefore sets `change-displayname: false` in the EssentialsX configuration. Use `/mp disableEssentialsFix` if you don't want that.

### Fabric

There are three files, because Minecraft changed too much for a single one:

| Minecraft | File |
| --- | --- |
| 26.1.2 to 26.4.1 | `MyPermissions-Fabric-<version>.jar` |
| 1.21.9 to 1.21.11 | `MyPermissions-Fabric-mc1.21.9-1.21.11-<version>.jar` |
| 1.21.1 to 1.21.8 | `MyPermissions-Fabric-mc1.21.1-1.21.8-<version>.jar` |

Put the right one and the [Fabric API](https://modrinth.com/mod/fabric-api) into the `mods` folder of the server and restart it. The files are in `config/mypermissions`. Players don't need the mod.

The commands, the web interface, the database, prefixes, suffixes and OP of groups work like on Paper. These things are different:

- MyPermissions decides about everything that mods ask through the permission API of Fabric or the older [fabric-permissions-api](https://github.com/lucko/fabric-permissions-api). Minecraft 1.21 only has the older one. If nothing is set, the mod or another permissions mod decides, usually by OP.
- Fabric writes permissions like `mymod:command/home`. In MyPermissions, you can also write `mymod.command.home`, like on other servers. The older API only has names with dots. Suggestions only contain permissions that a mod already asked for.
- The commands of Minecraft itself, for example `/gamemode`, don't ask for permissions. They still need OP.
- On Minecraft 1.21, everybody who can use `/op` can also use the commands of MyPermissions, unless `mypermissions.admin` is negated.
- The menu `/group config` doesn't exist. Use the commands or the [web interface](#web-interface).
- The mod is only for servers, not for worlds in single-player.

### Forge

There is a file for each of these versions of Minecraft:

| Minecraft | File |
| --- | --- |
| 1.21.11 to 26.4.1 | `MyPermissions-Forge-<version>.jar` |
| 1.21.9 to 1.21.10 | `MyPermissions-Forge-mc1.21.9-1.21.10-<version>.jar` |
| 1.21.6 to 1.21.8 | `MyPermissions-Forge-mc1.21.6-1.21.8-<version>.jar` |
| 1.21.1 to 1.21.5 | `MyPermissions-Forge-mc1.21.1-1.21.5-<version>.jar` |

Put the right one into the `mods` folder of the server and restart it. The files are in `config/mypermissions`. Players don't need the mod, and other mods aren't needed either.

The commands, the web interface, the database, prefixes, suffixes and OP of groups work like on Paper. These things are different:

- MyPermissions decides about everything that mods ask through the permission API of Forge. If nothing is set, they use their own default. Suggestions contain the permissions of all mods.
- Forge only lets one mod decide. MyPermissions chooses itself in `serverconfig/forge-server.toml` in the folder of the world, as long as `permissionHandler` has its default value there. If another mod is chosen, the log has a warning. Change it to `mypermissions:permissions` to use MyPermissions.
- Some mods have permissions that are a number or a text. MyPermissions can't set these.
- The commands of Minecraft itself, for example `/gamemode`, don't ask for permissions. They still need OP.
- Everybody who can use `/op` can also use the commands of MyPermissions, unless `mypermissions.admin` is negated.
- The menu `/group config` doesn't exist. Use the commands or the [web interface](#web-interface).
- The mod is only for servers, not for worlds in single-player.

### NeoForge

There is a file for each of these versions of Minecraft:

| Minecraft | File |
| --- | --- |
| 1.21.11 to 26.4.1 | `MyPermissions-NeoForge-<version>.jar` |
| 1.21.9 to 1.21.10 | `MyPermissions-NeoForge-mc1.21.9-1.21.10-<version>.jar` |
| 1.21.1 to 1.21.8 | `MyPermissions-NeoForge-mc1.21.1-1.21.8-<version>.jar` |

Put the right one into the `mods` folder of the server and restart it. The files are in `config/mypermissions`. Players don't need the mod, and other mods aren't needed either.

The commands, the web interface, the database, prefixes, suffixes and OP of groups work like on Paper. These things are different:

- MyPermissions decides about everything that mods ask through the permission API of NeoForge. If nothing is set, they use their own default. Suggestions contain the permissions of all mods.
- NeoForge only lets one mod decide. MyPermissions does it as long as `permissionHandler` has its default value in `config/neoforge-server.toml`, or since Minecraft 26.3 in `config/neoforge-synced.toml`. If another mod is chosen, the log has a warning. Change it to `mypermissions:permissions` to use MyPermissions.
- Some mods have permissions that are a number or a text. MyPermissions can't set these.
- The commands of Minecraft itself, for example `/gamemode`, don't ask for permissions. They still need OP.
- Everybody who can use `/op` can also use the commands of MyPermissions, unless `mypermissions.admin` is negated.
- The menu `/group config` doesn't exist. Use the commands or the [web interface](#web-interface).
- The mod is only for servers, not for worlds in single-player.

### Velocity

A proxy has commands of its own, for example `/server`, `/glist` and `/send`. To manage who can use them, put `MyPermissions-Velocity-<version>.jar` into the `plugins` folder of Velocity and restart it. The files are in `plugins/mypermissions`.

All commands are the same as on a server, but start with `/mpv`, so that they don't hide those of the servers behind the proxy:

| On a server | On the proxy |
| --- | --- |
| `/group …` | `/mpv group …` |
| `/permissions …` | `/mpv permissions …` |
| `/excludefromdefault …` | `/mpv excludefromdefault …` |
| `/mp …` | `/mpv …` |

The first admin needs the permission from the console: `mpv permissions add Steve mypermissions.admin`. A player has to be online or have been on the proxy with MyPermissions before.

- The proxy only decides about itself and its plugins. The servers behind it still need MyPermissions for theirs.
- To use the same groups everywhere, enter the same [database](#database) on the proxy and all servers. Without it, the proxy has its own groups.
- Everybody can use `/server` unless it is negated: `/mpv group negate Player velocity.command.server`.
- A proxy has no OP, so OP of groups is ignored. The console names these groups. Prefixes, suffixes and name colors only appear on the servers.
- The menu `/group config` only exists on servers. The [web interface](#web-interface) works on the proxy, too. If it also runs on a server on the same machine, they need different ports.

## Web interface

The web interface is turned off by default. To use it:

1. Set `Webserver-Enabled: true` in `plugins/MyPermissions/config.yml`.
2. Restart the server.
3. Open `http://<server address>:8080` and log in with the values of `Web-Username` and `Web-Password` from the `config.yml`.

MyPermissions generates a random password on the first start. It also replaces the password if it is empty or still `admin`. You can set your own in the `config.yml`.

You are logged out after 30 minutes without a click. After 5 wrong passwords, your address has to wait a minute. Behind a reverse proxy, all users share this limit.

> [!WARNING]
> The web interface uses HTTP without encryption, and anyone who logs in can give OP to groups. Don't open the port to the internet. If you need access from outside, use a VPN or a reverse proxy with HTTPS.

## Configuration

`plugins/MyPermissions/config.yml`:

| Setting | Default | Description |
| --- | --- | --- |
| `Webserver-Enabled` | `false` | Turns the web interface on (after a restart) |
| `Webserver-Port` | `8080` | Port of the web interface (after a restart) |
| `Web-Username` | `admin` | User name for the web interface |
| `Web-Password` | random | Password for the web interface |
| `Prefix-Space` | `false` | Space between prefix and name |
| `Suffix-Space` | `false` | Space between name and suffix |
| `Rank-Decides` | `true` | The group with the higher rank wins if two groups disagree. `false` on servers that were updated and not migrated yet. |
| `UUID-Check` | `true` | Binds groups and permissions to the UUID of a player instead of the name, see [Players and names](#players-and-names) |
| `Storage` | `files` | Where groups and players are saved: `files` or `database` (after a restart), see [Database](#database) |
| `Database-Host` | `localhost:3306` | Address of the database |
| `Database-Name` | `minecraft` | Name of the database. Options of the [driver](https://mariadb.com/docs/connectors/mariadb-connector-j) can follow, for example `minecraft?sslMode=verify-full`. |
| `Database-User` | `root` | User name for the database |
| `Database-Password` | empty | Password for the database |
| `essentials-displayname-disabled` | `true` | Turns the display name of EssentialsX off |

Groups and players are stored as text files:

```
plugins/MyPermissions/
├── config.yml
├── groups/
│   ├── default.yml                  name of the default group
│   └── <group>/
│       ├── data.yml                 name, rank, prefix, suffix, OP, parent
│       ├── permissions.yml          one permission per line
│       └── negated_permissions.yml
└── players/
    └── <player>/
        ├── config.yml               UUID, name color, default group exclusion, manual OP
        ├── groups.yml               one group per line, for example Vip until 2027-01-31T12:00:00Z
        ├── permissions.yml
        └── negated_permissions.yml
```

After editing these files by hand, run `/mp rl`. The files are only used with `Storage: files`.

### Database

Several servers can share their groups and players in a MariaDB or MySQL database. Changes reach all servers within about a second, and joining players always get the newest state.

1. Create a database and a user who can create tables in it.
2. Enter its address, name, user and password in the `config.yml` of the first server and run `/mp rl`.
3. Run `/mp migrate database`. It copies all groups and players and changes `Storage` to `database`. The files stay as a backup.
4. Restart the server.
5. On every other server, enter the same data, set `Storage: database` and restart. Their own files are not used anymore.

- The game never waits until something is saved. If the database fails while the servers are running, all changes are saved as soon as it is back. Until then, only players that the server still has in memory can join.
- If the database can't be reached when a server starts, nobody can join until it works, so that no one plays without permissions.
- All groups and permissions apply to all servers. Every server has its own `config.yml`, so use the same `Rank-Decides` and `UUID-Check` everywhere.
- All servers need the same kind of UUIDs: either online mode (also behind a proxy with player forwarding) or offline mode.
- `/mp migrate files` copies everything back. The folders `groups` and `players` have to be moved away before.
- For MySQL 8 without TLS, you may need `Database-Name: minecraft?allowPublicKeyRetrieval=true`.

MyPermissions sends anonymous usage statistics to [bStats](https://bstats.org/plugin/bukkit/My-Permissions/16698). You can turn this off for all plugins in `plugins/bStats/config.yml`.

## Building from source

You need JDK 25 or newer, because Fabric needs it to build. The plugins for the other servers still run on Java 21. [Gradle](https://gradle.org/) is downloaded automatically. The first build takes several minutes, because it puts Minecraft together for Fabric, Forge and NeoForge. On Windows, use `gradlew` instead of `./gradlew`.

```
git clone https://github.com/ManatorDE/MyPermissions.git
cd MyPermissions
./gradlew assemble
```

The finished plugin is `spigot/build/libs/MyPermissions-<version>.jar`, the one for Velocity is `velocity/build/libs/MyPermissions-Velocity-<version>.jar`, and the mods for Fabric are `MyPermissions-Fabric-….jar` in `build/libs` of `fabric`, `fabric-1.21.1` and `fabric-1.21.9`. The mods for Forge are `MyPermissions-Forge-….jar` in `build/libs` of `forge`, `forge-1.21.1`, `forge-1.21.6` and `forge-1.21.9`, and the ones for NeoForge are `MyPermissions-NeoForge-….jar` in `build/libs` of `neoforge`, `neoforge-1.21.1` and `neoforge-1.21.9`. The other files there, for example `-dev.jar`, don't work on a server.

### Modules

- `core` has everything that works without a Minecraft server: groups, players, permissions, commands, files, database and the `config.yml`. It must never depend on Bukkit, so that other platforms can use it. What it needs from the server is in the interface `Platform`, which every platform implements.
- `web` is the web interface. It only needs the `core`.
- `folia` has the scheduler for Folia, which needs the API of Paper. The rest of the plugin must not use that API, because Spigot doesn't have it.
- `spigot` is the plugin for Spigot, Paper and Folia: menus and events. Its JAR contains `core`, `web` and `folia`.
- `velocity` is the plugin for the proxy Velocity. Its JAR contains `core` and `web`.
- `fabric`, `fabric-1.21.1` and `fabric-1.21.9` are the mods for Fabric servers with Minecraft 26, 1.21.1 to 1.21.8 and 1.21.9 to 1.21.11. Their JARs contain `core` and `web`.
- `forge`, `forge-1.21.1`, `forge-1.21.6` and `forge-1.21.9` are the mods for Forge servers with Minecraft 1.21.11 and newer, 1.21.1 to 1.21.5, 1.21.6 to 1.21.8 and 1.21.9 to 1.21.10. Their JARs contain `core` and `web`, too.
- `neoforge`, `neoforge-1.21.1` and `neoforge-1.21.9` are the mods for NeoForge servers with Minecraft 1.21.11 and newer, 1.21.1 to 1.21.8 and 1.21.9 to 1.21.10. Their JARs contain `core` and `web`, too.
  - Everything that a server with mods needs, no matter which mod loader it has, is in the folder `mod` and gets built for each of them. `mod/main/shared` never uses anything of a mod loader, and what differs between versions of Minecraft is in the class `Game` in the other folders. `mod/main/1.21` is for all modules with `game = '1.21.…'`. The tests in `mod/test` work the same way.
  - `mod/commands` decides who can use the commands of MyPermissions since Minecraft 1.21.11. Only Forge and NeoForge need it, because Fabric has an own check for that.
  - `fabric/src/shared` connects it with Fabric, and both modules for 1.21 share `fabric-1.21.1/src/shared`. Tests that need Fabric are in `sharedTest`.
  - `forge/src/shared` does the same for Forge. The events of Forge are different since 1.21.6, these are in `forge/src/eventbus7`.
  - `neoforge/src/shared` does the same for NeoForge. Both modules for older versions share `neoforge-1.21.1/src/shared`.
  - Every module is built for one Minecraft version, but also has to run on all others it supports, so only use what all of them have.
  - `src/testmod` is a small mod for the end-to-end tests, for Forge most of it is in `forge/src/testmodShared`, for NeoForge in `neoforge/src/testmodShared`.

Every module has a small `build.gradle`. What they have in common is in `buildSrc/src/main/groovy`, and the versions of all libraries are in `gradle/libs.versions.toml`.

### Tests

`./gradlew build` runs everything that needs no real server:

- unit tests in `src/test` of each module, in `spigot` also tests on the simulated server of [MockBukkit](https://mockbukkit.org/)
- the tests of the database. They use a database in the memory, or a real one if `TEST_DATABASE` has its address, for example `localhost:3306/test`, with `TEST_DATABASE_USER` and `TEST_DATABASE_PASSWORD`. **They delete all tables of MyPermissions in it.**
- [SpotBugs](https://spotbugs.github.io/) with rules for security problems. Accepted findings are in `spotbugs-exclude.xml`.
- a check that the tests cover at least 90 % of the lines and 80 % of the branches, for all modules together and for each module of a mod loader alone. Without that, nothing can be published. The report for all modules together is `build/reports/jacoco/testCodeCoverageReport/html/index.html`.

The end-to-end tests in `e2e` install the finished plugin on a real Paper or Folia server and use it with a player and a browser. They need Node.js 22 or newer and a [Paper](https://papermc.io/downloads/paper) JAR, a Spigot JAR (`.github/scripts/build-spigot.sh` builds one) or a [Folia](https://papermc.io/downloads/folia) JAR together with `SERVER_TYPE=folia`. Running them accepts the [Minecraft EULA](https://www.minecraft.net/eula).

```
cd e2e
npm ci
npx playwright install chromium
SERVER_JAR=paper.jar PLUGIN_JAR=../spigot/build/libs/MyPermissions-<version>.jar PLAYER_VERSION=<Minecraft version> npm test
```

mineflayer, which simulates the player, supports new Minecraft versions late. Until then, use its newest version as `PLAYER_VERSION` and let [ViaProxy](https://github.com/ViaVersion/ViaProxy) translate: `.github/scripts/download-viaproxy.sh viaproxy.jar` downloads it, and all tests use it with `VIA_PROXY_JAR=viaproxy.jar`.

`npm run test:update` updates a Paper server from an older version of the plugin and checks that groups, players, settings and OP stay. It needs `OLD_PLUGIN_JAR` in addition, see `update.test.js`.

The tests for Velocity also need a [Velocity](https://papermc.io/downloads/velocity) JAR. They start the proxy with a Paper server behind it:

```
PROXY_JAR=velocity.jar SERVER_JAR=paper.jar VELOCITY_PLUGIN_JAR=../velocity/build/libs/MyPermissions-Velocity-<version>.jar \
  PLUGIN_JAR=../spigot/build/libs/MyPermissions-<version>.jar PLAYER_VERSION=<Minecraft version> npm run test:velocity
```

The tests for Fabric need the [launcher of a Fabric server](https://fabricmc.net/use/server/) and the Fabric API. `.github/scripts/download-fabric.sh` downloads both. For Minecraft 1.21, they also need `LEGACY_API_JAR`, see `mods.test.js`. An example:

```
SERVER_TYPE=fabric SERVER_JAR=fabric-server.jar FABRIC_API_JAR=fabric-api.jar TEST_MOD_JAR=../fabric/build/libs/testmod.jar \
  MOD_JAR=../fabric/build/libs/MyPermissions-Fabric-<version>.jar PLAYER_VERSION=<Minecraft version> npm run test:mods
```

The same tests run on Forge. `.github/scripts/install-forge.sh` installs a server:

```
SERVER_TYPE=forge SERVER_JAR=<folder of the server>/forge-<Forge version>-shim.jar TEST_MOD_JAR=../forge/build/libs/testmod.jar \
  MOD_JAR=../forge/build/libs/MyPermissions-Forge-<version>.jar PLAYER_VERSION=<Minecraft version> npm run test:mods
```

And on NeoForge, with `.github/scripts/install-neoforge.sh`:

```
SERVER_TYPE=neoforge SERVER_JAR=<folder of the server>/libraries/net/neoforged/neoforge/<NeoForge version>/unix_args.txt \
  TEST_MOD_JAR=../neoforge/build/libs/testmod.jar MOD_JAR=../neoforge/build/libs/MyPermissions-NeoForge-<version>.jar PLAYER_VERSION=<Minecraft version> npm run test:mods
```

The tests in `web/src/test/web` open every page of the web interface in a browser and search for accessibility problems. They use a simulated server with example data, which is also handy to look at the web interface while you change it. It runs on `http://localhost:8080`, log in with `admin` and `preview`:

```
./gradlew :web:preview
```

Then, in a second terminal:

```
cd web/src/test/web
npm ci
npx playwright install chromium
npm test
```

GitHub Actions runs all of this for every pull request, the end-to-end tests on several Minecraft versions.

### Web interface

The pages are built from small HTML templates in `web/src/main/resources/web`:

- `layout.html` is the frame of every page, `pages` has the structure of single pages.
- `components` has the parts that several pages share, for example fields, lists and name tags. `Components.java` has a method for each of them.
- `assets` has the styles, scripts and fonts. New files also have to be added to `Assets.java`.

A placeholder looks like `{{name}}`. Values are escaped automatically, and a missing or misspelled value fails the tests.

### Publishing a version

GitHub Actions publishes on CurseForge and Modrinth when something is merged into one of these branches. All tests and checks run again before that, also those for security, dependencies and the web interface. If one of them fails, nothing is published.

| Branch | Channel | Published version |
| --- | --- | --- |
| `main` | Stable | `2.0.0`, the version from `gradle.properties` |
| `beta` | Beta | `2.0.0-beta.1`, `2.0.0-beta.2` and so on |
| `alpha` | Alpha | `2.0.0-alpha.1`, `2.0.0-alpha.2` and so on |

Changes usually go from `development` to `alpha`, then to `beta` and `main`, but you can skip a branch. The version in the files stays `2.0.0` everywhere, the pipeline adds the rest itself.

1. Raise the version in `gradle.properties` and `spigot/src/main/resources/plugin.yml`, once for each stable version.
2. Add a section `## <version>` to `CHANGELOG.md`. Alpha and beta versions use the same section, so keep it up to date.
3. For new Minecraft versions, extend `.github/builds.json` and the versions of the `e2e` job in `.github/workflows/build.yml`. Also update ViaProxy in `.github/scripts/download-viaproxy.sh`, and let the job use it with `translate: true` as long as mineflayer does not know the version. `builds.json` lists each published JAR with its platforms and Minecraft versions. `curseforge` is the ID of the project on CurseForge: 269115 for plugins, 1917508 for mods. Leave it out if a JAR only goes to Modrinth. Mods that a JAR needs are listed in `requires`, for example `["fabric-api"]`. For Fabric, Forge and NeoForge, also change the versions in `gradle/libs.versions.toml`, the `build.gradle` of the module and the `e2e-fabric`, `e2e-forge` or `e2e-neoforge` job.
4. If features or commands changed, update `website/mypermissions.json`. It is the entry on dev.manator.org.
5. For `alpha` and `beta`, describe the known risks of the version in `.github/discord/known-risks.md`. They are part of the message on Discord. The texts of the messages are in the same folder, one file for each channel.
6. Merge into `alpha`, `beta` or `main`.

After publishing, the version is announced on Discord and entered on dev.manator.org. A new alpha or beta replaces the message of the previous one on Discord. A version published on CurseForge gets the Git tag `v<version>`. Don't delete these tags, because the pipeline finds the next number with them.

Nothing is published if:

- `main` has a version that is already published
- the stable version is already published, so `alpha` and `beta` need a higher one
- `alpha` or `beta` only got changes to tests, workflows or documentation

### Changing the plugin description

The text on Modrinth comes from `website/summary.txt` and `website/description.md`. When they change on `main`, GitHub Actions updates Modrinth. CurseForge has no interface for descriptions, so paste the text there by hand. Only describe features that are already released.

## Ideas for additions

- Permissions per world
- PlaceholderAPI extension

## Help and license

Please report bugs and suggestions in the [issues](https://github.com/ManatorDE/MyPermissions/issues). More information is on the [project page](https://dev.manator.org/plugins/minecraft-plugins?plugin=mypermissions).

MyPermissions is licensed under the [Apache License 2.0](LICENSE).
