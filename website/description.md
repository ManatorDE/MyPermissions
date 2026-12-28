![MyPermissions](https://cdn.modrinth.com/data/EQHnxEy5/images/a2857a3170544407692ad99cb72de47cf53af9a8.png)

## Permissions without the headache

Who may fly? Who may ban? Who gets the gold **[VIP]** in front of their name? MyPermissions answers all of that with a handful of short commands, without digging through config files.

Drop it into your `plugins` folder, restart, and set up your first rank in under a minute. There is no database to run and no other plugin to install.

**More than 68,000 downloads** across CurseForge and Modrinth, on CurseForge for nine years, and fully open source.

## Three ways to manage your server

- **Commands** with tab completion, in game or from the console
- **In-game menu:** `/group config <group>` opens a group and lets you change it by clicking
- **Web interface:** manage groups and players from your browser. It is off until you turn it on.

## What you get

### Groups and ranks

- Give a group its own permissions, prefix, suffix and rank
- Put every new player into a default group automatically
- Copy an existing group as the starting point for a new one
- Give OP to a whole group. Players lose it again when they leave the group.

### Full control over single players

- Give a player extra permissions that override those of their groups
- Block a single permission with a negation, for a player or a whole group
- Set a name color for individual players

### Names that stand out

- Prefixes and suffixes with color codes, shown in the tab list and above the player's head, and in chat through the display name
- With several groups, the one with the highest rank decides
- Works alongside EssentialsX. MyPermissions takes care of the display name conflict for you.

### Easy to live with

- Changes made with commands, in the menu or in the web interface apply to online players right away, no relog needed
- Everything is stored in readable text files that you can back up or edit by hand

## Your first rank in four commands

```
/group create VIP
/group setprefix VIP &6[VIP]
/group add VIP essentials.fly
/group addplayer Steve VIP
```

That's it, Steve is a VIP. The player only has to have joined your server once before. The `essentials.fly` permission in this example comes from EssentialsX, but MyPermissions works with the permissions of any plugin.

## Requirements

- Spigot or Paper for Minecraft 1.21 or newer, or Folia for Minecraft 1.21.11 or newer
- Java 21 or newer
- All commands need the permission `mypermissions.admin`, which operators have automatically

If you use the web interface, keep its port off the open internet. It has no encryption of its own, so use a VPN or a reverse proxy with HTTPS for access from outside.

## Help, ideas and links

- [All commands and features](https://dev.manator.org/plugins/minecraft-plugins?plugin=mypermissions)
- [Discord](https://discord.gg/7URCZM7XXp) for questions and feature requests
- [Bug reports](https://github.com/ManatorDE/MyPermissions/issues) and [source code](https://github.com/ManatorDE/MyPermissions) on GitHub
- [Usage statistics](https://bstats.org/plugin/bukkit/My-Permissions/16698) on bStats
