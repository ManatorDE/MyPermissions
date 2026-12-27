# Entry on dev.manator.org

`mypermissions.json` holds the features and commands that [dev.manator.org](https://dev.manator.org/plugins/minecraft-plugins?plugin=mypermissions) shows. Change it together with the commands of the plugin. The build fails if a command from `plugin.yml` is missing.

## Interface

After a version was published, the pipeline sends one request:

```
PATCH https://dev.manator.org/api/public/minecraft-plugins/mypermissions
Authorization: Bearer <WEBSITE_API_TOKEN>
Content-Type: application/json
```

The body has the format of the import in the admin area of the website, with three new fields:

| Field | Content |
| --- | --- |
| `slug` | `mypermissions`, never changes |
| `features` | `[{ "name", "features": [text] }]` |
| `commands` | `[{ "base", "permission", "args": [{ "command", "description", "aliases": [text] }] }]` |
| `version` | New: the published version, for example `1.3.8` |
| `releasedAt` | New: time of the release in UTC, for example `2026-12-27T22:00:00Z` |
| `changelog` | New: the changes of this version as Markdown |

What the website has to do:

- Replace only the fields that were sent. Description, image, links and search texts stay as they are.
- Find the plugin by its slug, and answer with 404 if it doesn't exist.
- Answer with 401 if the token is wrong and with a status of the 200 range on success.
- Accept the same version again, because a failed request is repeated.
