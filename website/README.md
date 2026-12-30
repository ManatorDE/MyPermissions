# Entry on dev.manator.org

`mypermissions.json` holds the features and commands that [dev.manator.org](https://dev.manator.org/plugins/minecraft-plugins?plugin=mypermissions) shows. Change it together with the commands of the plugin. The build fails if a command from `plugin.yml` is missing.

## Interface

After a version was published, the pipeline sends one request:

```
PATCH https://dev.manator.org/api/public/minecraft-plugins/mypermissions
Authorization: Bearer <MINECRAFT_RELEASE_TOKEN>
Content-Type: application/json
```

The secret `MINECRAFT_RELEASE_TOKEN` has the same value on both sides, random and at least 32 characters long. Without it, the pipeline sends nothing, so set it here only once the website has the endpoint.

The body describes one version of one channel:

| Field | Content |
| --- | --- |
| `channel` | `stable`, `beta` or `alpha` |
| `version` | The published version, for example `2.0.0` or `2.0.0-beta.1` |
| `releasedAt` | Time of the release in UTC, for example `2026-12-27T22:00:00Z` |
| `changelog` | Only the changes of this version as Markdown, without HTML and at most 20,000 characters |
| `platforms` | `[{ "platform": "paper", "minecraftVersions": ["26.4", "26.4.1"] }]`, taken from `.github/builds.json` |
| `slug` | `mypermissions`, the same as in the address, only with `stable` |
| `features` | `[{ "name", "features": [text] }]`, only with `stable` |
| `commands` | `[{ "base", "permission", "args": [{ "command", "description", "aliases": [text] }] }]`, only with `stable` |

What the website does:

- It keeps each channel separately, so a beta or alpha version doesn't change the stable one.
- It replaces only the fields that were sent, each of them completely. Description, image, links and search texts stay as they are.
- It answers with 200 on success, 400 for wrong data or unknown fields, 401 for a wrong token, 404 for an unknown plugin, 413 for too much data and 429 for too many requests.
- It accepts the same version again, because a failed request is repeated.
