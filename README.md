# RLPluginForge

A small IDE for writing RuneLite plugins. **This is an early first version**: feedback and bug reports
are very welcome. It has only been tried on Windows 11.

## Install a release

Download from the repository's **Releases** page, either:

- `RLPluginForge-<version>.exe`: the installer. It installs for your user only.
- `RLPluginForge-<version>-windows-portable.zip`: unzip anywhere and run `RLPluginForge.exe`.

The installer isn't code signed, so Windows SmartScreen will warn that the publisher is unknown. Check
the file against `SHA256SUMS.txt` from the same release if you're unsure.

A release includes the Java the IDE runs on. You still need a JDK to build plugins, the language server
for autocomplete (step 3 below) and, optionally, Git.

## Making a release

Set `version` in `build.gradle`, commit, then push a matching tag:

```powershell
git tag v0.1.0
```

```powershell
git push origin v0.1.0
```

GitHub Actions builds both downloads and attaches them to a **draft** release for you to check and
publish. To package on your own PC, run `.\gradlew.bat portableZip`, or `.\gradlew.bat installer` with
[WiX Toolset 3](https://github.com/wixtoolset/wix3/releases) on your PATH. Use a
[Temurin](https://adoptium.net/temurin/releases/?version=21) JDK for anything you share, as it gets
bundled.

## Build from source

You need:

1. **JDK 11 or newer** to build and run plugins ([Temurin](https://adoptium.net/temurin/releases/)).
2. **JDK 21** to run this IDE and for autocomplete. The Gradle version used here doesn't run on JDKs
   newer than 23.
3. **The Java language server**, for autocomplete: download the `.tar.gz` of
   [Eclipse JDT LS 1.57.0](https://download.eclipse.org/jdtls/milestones/1.57.0/) and unpack it into
   `%USERPROFILE%\.rlpluginforge\jdtls`, so that folder contains `plugins` and `config_win`:

   ```powershell
   mkdir "$env:USERPROFILE\.rlpluginforge\jdtls"
   ```

   ```powershell
   tar -xzf "<the downloaded file>.tar.gz" -C "$env:USERPROFILE\.rlpluginforge\jdtls"
   ```

4. Optional: [Git](https://git-scm.com/downloads) for the Commit panel.

Then, from this folder:

```powershell
.\gradlew.bat run
```

To open a plugin straight away:

```powershell
.\gradlew.bat run --args="C:\path\to\your-plugin"
```

The plugin project should be set up like the
[example plugin](https://github.com/runelite/example-plugin), with a `run` task in `build.gradle`.

## What it does

- **Plugin Hub check** before you submit: finds forbidden code, walks through a [checklist](PRE-SUBMISSION.md)
  and holds back the pull request details until both pass. Agents can run the code check too.
- **Run RuneLite** (F5), **Stop** and **Build**.
- Right click the project tree for new classes, packages and files, cut, copy, paste, rename (F2) and
  delete (to the Recycle Bin). Renaming a Java file renames the class and updates code using it.
- **Live reload** (Ctrl+F10): see below.
- Autocomplete (Ctrl+Space), error underlines, a Problems panel (click the error count) and go to
  definition (Ctrl+B or Ctrl+click), including into RuneLite classes such as `AnimationID`.
- Find in a file (Ctrl+F) and in the whole project (Ctrl+Shift+F). Brackets and quotes close
  themselves. Ctrl+S saves, Ctrl+W closes a tab.
- **RuneLite IDs**: search `net.runelite.api.gameval` by in-game name, constant or number. Double
  click to insert the constant and its import. It needs the `runelite-api` sources jar in your
  Gradle cache.
- **Git**: clone a repository (main menu, File), then in the Commit panel commit chosen files, push,
  pull (fast forward only), see diffs and switch branches.
  Sign-in is handled by Git itself.
- **Themes** (gear button): several built in, or make your own. Saved themes are JSON files in
  `%USERPROFILE%\.rlpluginforge\themes`. A theme controls code and file icon colours, and can swap in
  your own 16x16 PNGs: `"icons": {"java": "my-java.png"}`, with paths relative to that folder. Kinds
  are `folder`, `java`, `gradle`, `properties`, `markdown` and `other`.
- **Agents**: lets a coding agent connect over MCP (see below). Off until you turn it on.
- A Welcome page on first launch (main menu, Help, Welcome).

## Live reload

Start the client with **Run RuneLite**, change your code, then press the reload button or Ctrl+F10.
The IDE saves, compiles, and swaps your plugin inside the running client, with no restart or new login.

- Your plugin is shut down and started again, so anything it was tracking is reset. Whatever it adds in
  `startUp` (overlays, panels, message types) should be removed in `shutDown`, or it will pile up.
- If the code doesn't compile, or `startUp` throws, the previous version keeps running.
- Only your plugin's classes and resources are replaced. Changes to `build.gradle` or dependencies need
  a restart.
- It only works for a client started from this IDE window. It adds a small helper to the `run` task
  through a Gradle init script; your project isn't edited. The helper only listens on this computer and
  needs a token.

## Agents

Open the Agents panel on the right and tick **Allow agents to connect**. Then either launch an
agent from the panel (the default command starts Claude Code, which must be on your PATH), or copy
the setup command or JSON into an agent you already use.

Agents can see the open files and selection, open a file, read errors, search IDs, start
`build`, `test` or `run`, and read the console. The server only listens on this computer and needs
the token. Starting a Gradle task runs the project's build scripts.

## Troubleshooting

- The status bar says why autocomplete is off. The language server's error output goes to
  `%USERPROFILE%\.rlpluginforge\jdtls.log` and `jdtls\config_win`.
- "Lombok annotation handler ... failed" while the Gradle build succeeds: put a newer
  [Lombok jar](https://projectlombok.org/download) at `%USERPROFILE%\.rlpluginforge\lombok.jar`
  (1.18.48 works). Only the editor uses it.
- The language server writes a `bin` folder into your plugin. Add it to your `.gitignore`.

## Not yet

- Refactoring and debugger
- In-game inspector
- New plugin templates and Plugin Hub checks

## Contributing and license

Contributions are welcome: see [CONTRIBUTING.md](CONTRIBUTING.md).

RLPluginForge is free software under the [GPL v3 or later](LICENSE). Modified versions you distribute
must also be open source under the GPL and use a different name. See [NOTICE.md](NOTICE.md).
