# RevonCountry

Paper plugin that shows each player's **real country flag** next to their name.

- Country comes from the player's connection IP, using an **offline database** (no API, no rate limit, no IP leaves the server).
- Flag images are downloaded and packed into a resource pack by the GitHub build.
- PlaceholderAPI: `%revoncountry_flag%`, `%revoncountry_code%`, `%revoncountry_country%`.

## Setup
1. Push this repo to GitHub. The workflow in `.github/workflows/build.yml` builds the plugin and publishes
   `RevonCountry.jar`, `RevonCountry-Pack.zip` and `RevonCountry-Pack.sha1` to the `latest` release.
2. Put `RevonCountry.jar` in `plugins/` and restart. The plugin downloads the IP database on first start
   and refreshes it monthly. It sends the flag pack to players on join.
3. In TAB's config use `format: '%revoncountry_flag% %player%'` then `/tab reload`.

## Commands (permission `revoncountry.admin`)
`/revoncountry check <player>` - shows the IP and detected country  
`/revoncountry update` - force a database refresh  
`/revoncountry reload`

## Notes
- Behind BungeeCord/Velocity enable IP forwarding, otherwise the proxy's IP is seen.
- A player using a VPN is shown as the VPN's country.
- Flags: flagcdn.com. IP data: IP Geolocation by DB-IP (https://db-ip.com), CC BY 4.0.
