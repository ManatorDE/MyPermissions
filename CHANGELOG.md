# Changelog

The section of a version is published as its changelog on CurseForge.

## 1.3.8

**Fixed**

- All commands except `/group config` now also work over RCON
- `/mp setnamecolor` works in the console and in command blocks, and reports unknown players
- `/group getdefault` works in the console and in command blocks, and no longer causes an error if there is no default group
- Tab completion of `/group` suggests the right values for the third argument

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
