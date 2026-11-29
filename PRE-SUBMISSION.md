# Pre-submission checklist for the Plugin Hub

Rules read on **29 November 2026**. They change, so check the sources before relying on this:

- [Plugin Hub instructions](https://github.com/runelite/plugin-hub)
- [Rejected or rolled back features](https://github.com/runelite/runelite/wiki/Rejected-or-Rolled-Back-Features)
  (also look at closed `wontfix` issues and pull requests)
- [Jagex's third party client guidelines](https://secure.runescape.com/m=news/third-party-client-guidelines?oldschool=1)

In RLPluginForge, open **Plugin Hub check** on the right (or Tools > Plugin Hub Check). It only gives out the
pull request details when there are no blockers, every box is ticked and the latest commit is pushed to a GitHub
`origin`. It searches text and doesn't understand code: passing it does not mean a plugin will be accepted.

## Checked automatically

**Blockers:** reflection; JNI/JNA; running programs; loading code at run time; `Thread.sleep`; `Client.menuAction`
(except the collection log call); `Desktop`/`LinkBrowser.open`; `Robot`; `KeyboardFocusManager`;
`java.lang.management`; network clients other than OkHttp; listening sockets; your own `Gson` or `OkHttpClient`;
`java.io` file access (use `Filepath`); `net.runelite` packages; Kotlin/Scala/Groovy; compiled files in the
repository; missing `runelite-plugin.properties` fields or plugin class; `icon.png` over 48x72; extra
dependencies with `build=standard`.

**Warnings, for you to judge:** menu changes, chat input, generated input events, unhiding or resizing the
interface, camera targets, controlling other plugins, passwords, world hopping, client scripts, projectiles or
protection prayers used by a plugin with an overlay, settings which take game IDs, a name or description matching
a rejected idea, extra dependencies, pinned client version, no licence.

## Checklist

### The idea

- [ ] No existing plugin already does this, or could take it as a contribution.
- [ ] No boss, raid or wave minigame help: predicted attacks or timings, attack counters, projectile targets or
      landing spots, prayer prompts, automatic places to stand, mechanic start/end alerts.
- [ ] No PvP advantage: opponents' targets, freezes or details, clan opponents, attackable players, loot drops.
- [ ] No automation or AFK help, and no autotyping or changing of messages being sent.
- [ ] No data about other players collected, shared or served over HTTP.
- [ ] No significant feature locked behind a paid outside service.
- [ ] No significant change or simulation of game content, and nothing adult.
- [ ] Not driven by game IDs which the user types in.

### The code

- [ ] No new menu entries which send actions; no changed PvP, attack or blackjack options; nothing removed
      conditionally.
- [ ] No interface unhidden, no click zones moved or resized, no world interaction from a detached camera.
- [ ] Java only, readable, not minified; I have the right to share all code and images.
- [ ] Dependencies are only those which come with the client, or are justified and have verification metadata.

### The repository and pull request

- [ ] `runelite-plugin.properties` has displayName, author, description, tags, plugins and build.
- [ ] BSD 2-Clause `LICENSE`; optional `icon.png` up to 48x72; resources loaded with `getResourceAsStream`.
- [ ] Tested in the developer client.
- [ ] Committed and pushed to a public GitHub repository.
- [ ] One file added to `plugin-hub/plugins/` with `repository=` and the full `commit=`, as the only change.
- [ ] Fixes go into the same pull request. Don't open a new one.
