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

The body has the format of the import in the admin area of the website, with three new fields:

| Field | Content |
| --- | --- |
| `slug` | `mypermissions`, the same as in the address |
| `features` | `[{ "name", "features": [text] }]` |
| `commands` | `[{ "base", "permission", "args": [{ "command", "description", "aliases": [text] }] }]` |
| `version` | New: the published version, for example `1.3.8` |
| `releasedAt` | New: time of the release in UTC, for example `2026-12-27T22:00:00Z` |
| `changelog` | New: only the changes of this version as Markdown, without HTML and at most 20,000 characters |

What the website has to do:

- Replace only the fields that were sent, each of them completely. `features` and `commands` are therefore always sent in full. Description, image, links and search texts stay as they are.
- Find the plugin by its slug, and answer with 404 if it doesn't exist.
- Answer with 200 on success, 400 for wrong data, 401 for a wrong token, 413 for too much data and 429 for too many requests.
- Accept the same version again, because a failed request is repeated.
