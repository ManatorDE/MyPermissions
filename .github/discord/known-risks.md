# Known risks

The section of a version is part of the Discord message for its alpha and beta versions. Update it before each of them: remove what has been tested, and add what is new.

## 2.1.0

- **New platforms:** Folia, Velocity, Fabric, Forge and NeoForge are only tested automatically, not on live servers with many players and mods
- **Same data:** all platforms use the same files as before, but always try an update with a copy first

## 2.0.0

- **Update from alpha.1:** its web interface has a security hole. Anybody who can reach the port can fill the disk without a login. Update, or turn the web interface off.
- **Web interface:** it has no HTTPS of its own. Don't open its port to the internet.
- **Changed rights:** `/mp migrate confirm` changes which group decides if two groups disagree. Read the preview of `/mp migrate` first.
- **LuckPerms import:** not tested with the export of a real server yet
- **Shared database:** only tested automatically, not on several live servers over a longer time
- **Large servers:** the speed was only measured on a simulated server with 300 players, not on a real one
