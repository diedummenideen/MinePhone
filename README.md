# MinePhone

A client-side **Fabric** mod that gives you an iPhone-style phone in Minecraft: real phone calls and FaceTime video calls to players on **any server**, contacts, messages, wallpapers, profile pictures, an App Store of safe mini apps, and a built-in browser.

Calls, video and messages do not go through the game server. They run over a small **relay** (included, a single Java jar), so you can talk to friends even when you are on different servers. The mod is client-only: nothing has to be installed on the Minecraft server.

> **Status:** every supported version compiles and builds, but in-game testing has been limited. Please open an issue if something looks wrong on your version.

## Features

- **Phone** with keypad, recents, contacts and your own number.
- **Calls** with voice over the relay (built-in microphone and speaker, no Simple Voice Chat needed).
- **Group calls:** add more people to a running call (voice only).
- **FaceTime:** live video of what the other player sees (portrait view, your own view as picture-in-picture), plus a rotating 3D head and health display.
- **Messages:** text chat between contacts, history stored locally.
- **Contacts, wallpapers, profile pictures, ringtones, Do Not Disturb.**
- **App Store:** data-only mini apps (no code is ever executed). Apps are validated by the relay and must be approved by an admin.
- **Browser apps** (YouTube, Twitch, TikTok, browser) via MCEF on Minecraft 1.21 to 1.21.4. On newer versions the app offers "Open in browser".
- **3D phone** that you can dock to a screen edge, move, rotate and stow away (real 3D on 1.21 to 1.21.4, an affine approximation on newer versions).
- Everything in English.

## Supported versions

One jar per range. Pick the file that matches your Minecraft version.

| Jar | Minecraft | Browser (MCEF) |
|---|---|---|
| `phone-1.21-1.21.1` | 1.21, 1.21.1 | bundled |
| `phone-1.21.2-1.21.4` | 1.21.2 to 1.21.4 | bundled |
| `phone-1.21.5` | 1.21.5 | open in system browser |
| `phone-1.21.6-1.21.8` | 1.21.6 to 1.21.8 | open in system browser |
| `phone-1.21.9-1.21.10` | 1.21.9, 1.21.10 | open in system browser |
| `phone-1.21.11` | 1.21.11 | open in system browser |
| `phone-26.1` | 26.1 | open in system browser |
| `phone-26.2` | 26.2 | open in system browser |
| `phone-26.3` | 26.3 | open in system browser |

Requires [Fabric Loader](https://fabricmc.net/) and [Fabric API](https://modrinth.com/mod/fabric-api). 26.3 has no native file dialog yet: drag an image into the window to set a wallpaper or picture.

## Install (players)

1. Put the matching jar and Fabric API into your `mods` folder.
2. Start the game. In **Settings** you can change the relay address (see below).
3. Press **P** in a world to open the phone.

| Key | Action |
|---|---|
| `P` | open / close the phone |
| `K` | answer a call |
| `J` | decline / hang up |
| `O` | dock the phone to the screen edge |
| `M` | mute |

All keys can be changed in the controls menu (category "Phone"). In the layout editor: drag to move, right-drag to rotate, `Q`/`E` to roll.

## Relay server

All players who want to call each other must use the same relay. The relay verifies identities with Mojang (`hasJoined`), so nobody can pretend to be somebody else.

```sh
# needs Java 17+
sh relay-java/build.sh
java -jar relay-java/phone-relay.jar
```

Or use `relay-java/dist/start.sh`, which downloads a portable Java 17 if none is installed.

| Option | Default | Meaning |
|---|---|---|
| `--port` | `45590` | WebSocket port the mod connects to |
| `--web-port` | `80` | port of the web page (phone-style site, App Store admin) |
| `--data` | `./data` | where numbers, known users and the admin token are stored |
| `--insecure` | off | skip Mojang verification (testing only, never use publicly) |

The admin token is printed at startup and stored in `admin_token.txt`. Open `/admin` on the web port to approve or reject mini apps.

`relay/` contains the older Node.js version of the relay. It is kept for reference; the Java relay is the maintained one.

Binary protocol on the same socket: `2` pose, `3` video frame (JPEG), `4` voice (G.711 µ-law, 16 kHz). Group calls forward voice only.

## Building the mod

The mod is built once per Minecraft era. `tools/genport.py` generates a Gradle project under `ports/<version>/`, `tools/compile-all.sh` builds them.

```sh
# JDK 25 (set JAVA_HOME), python 3, bash
tools/compile-all.sh build 1.21.1 1.21.4 1.21.5 1.21.8 1.21.10 1.21.11 26.1 26.2 26.3
# jars: ports/<version>/build/libs/phone-*.jar
```

Source layout:

```
src/main/java      shared code (UI, calls, messages, relay client, mini apps)
src/era/a..i       per-version compatibility (rendering, input, screens) - one folder per API era
src/phone2d        2D/affine phone renderer for 1.21.5+
src/mcef, nomcef   real MCEF browser vs. stub
relay-java         the relay server
relay              legacy Node.js relay
tools              project generator and build script
```

## Privacy and safety

- Logins are verified by Mojang session, never by passwords. Nothing is stored on the relay except numbers, known names and approved apps.
- Mini apps are **data only** (pages, text, links). The relay rejects anything else and an admin has to approve every app.
- Links open only after a confirmation dialog.
- Video is sent only while your camera is on. Messages and calls are not end-to-end encrypted: the relay operator can technically see what passes through it. Run your own relay if you do not trust somebody else's.

## License

Code: [CC0 1.0](LICENSE). The jars for 1.21 to 1.21.4 bundle the unmodified [MCEF](https://github.com/CinemaMod/mcef) library, which is licensed under the **LGPL v2.1**; see `src/main/resources/NOTICE-MCEF.txt`.
