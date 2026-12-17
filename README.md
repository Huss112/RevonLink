# RevonCountry

Paper plugin that shows each player's **real country flag** next to their name.

- Country comes from the player's connection IP, using an **offline database** (no API, no rate limit, no IP leaves the server).
- **Locked flag:** the first detected country is saved in `data.yml` and never changes on its own (not even with a VPN later). Players have no way to change it. Admins can: `/revoncountry set <player> <CC>` / `reset <player>`.
- **Checks:** the database is fully validated before use (sorted, sane ranges, enough countries), the last good copy is kept as a backup, and staff with `revoncountry.notify` are alerted when a locked player connects from a different country.
- Flag images are downloaded and packed into a resource pack by the GitHub build (blank pack description).
- PlaceholderAPI: `%revoncountry_flag%`, `%revoncountry_code%`, `%revoncountry_country%`.

## Setup
1. Push this repo to GitHub. The workflow builds the plugin and publishes `RevonCountry.jar`,
   `RevonCountry-Pack.zip` and `RevonCountry-Pack.sha1` to the `latest` release. Only the jar goes in `plugins/`.
2. Start the server. The plugin downloads the IP database on first start and refreshes it monthly.
3. In TAB's `groups.yml`: `_DEFAULT_: customtabname: '%revoncountry_flag% %player%'` then `/tab reload`.

## Commands (permission `revoncountry.admin`)
`/revoncountry check <player>` - IP, detected vs locked country, mismatch warning  
`/revoncountry set <player> <CC>` - lock a country manually  
`/revoncountry reset <player>` - forget the lock, detect again  
`/revoncountry stats` - online players by country  
`/revoncountry update` / `reload`

## Notes
- Behind BungeeCord/Velocity enable IP forwarding, otherwise the proxy's IP is seen.
- If a player's very first join is through a VPN, that country gets locked: fix it with `set` or `reset`.
- Flags: flagcdn.com. IP data: IP Geolocation by DB-IP (https://db-ip.com), CC BY 4.0.
