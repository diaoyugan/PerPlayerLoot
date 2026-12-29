# PerPlayerLoot

PerPlayerLoot is a per-player loot plugin for Paper servers.

The plugin keeps a separate loot inventory and claim record for each player, so multiple players can explore the same natural structure and collect their own loot.

[简体中文](README.zh-CN.md)

## Features

- **Per-player loot containers.** Chests, barrels, chest minecarts, and other containers with a vanilla LootTable generate and save a separate inventory for each player. Vanilla opening and closing animations are preserved.
- **Per-player item-frame loot.** Players can individually claim eligible items such as the elytra in an End Ship. The original frame keeps its displayed item.
- **Per-player archaeology.** Each player can brush the same suspicious sand or gravel. Vanilla brushing animations, particles, and sounds are preserved.
- **Personal drops.** Only the owner can see and pick up loot dropped by item frames and archaeology.
- **Loot protection.** Configure who can break loot containers, item frames, and archaeology blocks, and control chest merging and hopper transfers.
- **Persistent storage.** SQLite stores inventories, claims, and personal drops. Database encryption is available.
- **Language support.** Messages follow the player's client language. Server owners can customize messages using external language files.

## Installation

Requirements

- Paper 26.2 or later (see tested versions below)
- Java 25
- ProtocolLib (required for personal item-frame and archaeology loot)

Place the plugin JAR in the server's `plugins/` directory and start the server.

Per-player loot containers work without ProtocolLib.

### Version compatibility

Use the same JAR across versions. PerPlayerLoot selects an adapter based on the Minecraft version reported by the server. For example, 26.3.1 uses Legacy, while 26.4.1, 26.10 and 27.1 use Modern.

On untested versions, the plugin logs a warning and checks the loot API required by the selected adapter. If the check passes, startup continues. If it fails, the plugin logs the cause and stops before opening the database. Passing the startup check does not guarantee full compatibility in gameplay.

| Paper | Adapter | Loot table behavior |
| --- | --- | --- |
| 26.2 up to, but excluding, 26.4 | Legacy | Paper uses the player's position when the player is supplied as `THIS_ENTITY`. Archaeology also uses `killer(player)` to pass the active brush. |
| 26.4 and later | Modern | The player and loot origin are set separately. Block containers and suspicious blocks use the block center. Chest minecarts use their current position. Archaeology supplies the active brush directly as `TOOL`. |

For example, a data pack that checks the height of a chest may give different results on Legacy if the player stands above it. Modern checks the parameters accepted and required by each loot table. If a required parameter is unavailable, generation stops and the server log identifies the table. The plugin does not save an empty inventory or mark the block as claimed on this error.

The same JAR was tested on Paper 26.2 build 135, 26.3 build 278 and 26.4 build 71 (alpha). Back up your world and plugin data before upgrading. Both adapters use the same storage keys and inventory format. Saved loot is loaded without rolling again. For new loot, both use the player's current Luck, including modifiers, and the same SHA-256 seed calculation.

### Building from source

Run `./gradlew build` on Linux or macOS, or `.\gradlew.bat build` on Windows.

Gradle compiles the shared code and Legacy adapter against Paper 26.2 and the Modern adapter against Paper 26.4. The `legacy` and `modern` source sets are packaged together in one JAR under `build/libs/`. Paper API classes are provided by the server.

## Configuration

The configuration file is located at `plugins/PerPlayerLoot/config.yml`. The complete default configuration is shown below.

```
config-version: 1

include-container-loot-table-seed: false

protect-natural-loot-containers-from-destruction: true

allow-destroy-natural-loot-containers: false

protect-natural-loot-containers-from-merging: true

allow-merge-natural-loot-containers: false

protect-natural-loot-containers-from-hoppers: true

protect-natural-loot-frames-from-destruction: true

allow-destroy-natural-loot-frames: false

allow-sneak-destroy-natural-loot-frames: false

protect-natural-loot-brushables-from-destruction: true

allow-destroy-natural-loot-brushables: false

allow-sneak-destroy-natural-loot-brushables: false

database:
  password: ""

personal-drop-timeout-seconds: 300

personal-drop-timeout-action: RECOVER

loot-frame-materials:
  - ELYTRA

advanced-logging:
  enabled: false

  max-file-size-mb: 10

  retained-files: 5
```

The plugin manages `config-version`, adds missing options, removes retired options, and updates the default comments.

### Loot containers

- `include-container-loot-table-seed`
  - Includes the original loot table seed when generating new container or archaeology loot. The default is `false`. Each player still gets an independent roll when enabled. Previously saved inventories keep their contents.

- `protect-natural-loot-containers-from-destruction`
  - Controls container destruction protection. When disabled, players and environmental damage can destroy containers regardless of the related `allow-*` settings and permissions.

- `allow-destroy-natural-loot-containers`
  - Only applies while container destruction protection is enabled.
  - `true`: everyone and environmental damage can destroy natural loot containers.
  - When set to `false`, only players with `perplayerloot.destroy.containers` can destroy them. Environmental damage is blocked.

- `protect-natural-loot-containers-from-merging`
  - Master switch for chest merge protection. Disabling it allows vanilla mixed double chests, which may consume the loot table and clear personal data.

- `allow-merge-natural-loot-containers`
  - Only applies while chest merge protection is enabled.
  - `true`: everyone can merge placed chests with natural loot containers.
  - `false`: only players with `perplayerloot.merge.containers` can merge them.

- `protect-natural-loot-containers-from-hoppers`
  - Blocks hopper/container transfer involving managed natural loot containers.

### Item frames

- `protect-natural-loot-frames-from-destruction`
  - Master switch for frame destruction protection. When disabled, attacks destroy the real frame instead of claiming personal loot.

- `allow-destroy-natural-loot-frames`
  - Only applies while frame destruction protection is enabled.
  - `true`: everyone can destroy natural loot item frames without sneaking, and environmental damage is allowed.
  - `false`: natural loot item frame destruction uses the sneak-destroy rule below.

- `allow-sneak-destroy-natural-loot-frames`
  - Only applies while frame destruction protection is enabled.
  - `true`: players can destroy natural loot item frames while sneaking.
  - `false`: only players with `perplayerloot.destroy.frames` can destroy them while sneaking.

- `loot-frame-materials`
  - Non-player-managed item frames containing these materials are treated as natural loot frames.

### Archaeology

- `protect-natural-loot-brushables-from-destruction`
  - Controls suspicious-block destruction protection. When disabled, players, explosions, and entity changes may remove these blocks. Normal brushing remains per-player.

- `allow-destroy-natural-loot-brushables`
  - Only applies while suspicious-block destruction protection is enabled.
  - `true`: everyone can directly destroy natural suspicious blocks, and explosions or other entity changes may remove them.
  - When set to `false`, ordinary players follow the sneak-destroy rule below. Players with `perplayerloot.destroy.brushables` can still break these blocks directly.

- `allow-sneak-destroy-natural-loot-brushables`
  - Only applies while suspicious-block destruction protection is enabled.
  - `true`: players can destroy natural suspicious blocks while sneaking.
  - When set to `false`, sneaking has no effect on protection. Players with `perplayerloot.destroy.brushables` can still break these blocks without sneaking.

### Database

- `database.password`
  - For plaintext storage, leave this field blank. Set a strong, quoted password to encrypt an existing plaintext database or create an encrypted database on the next server start.
  - Back up the database first. See [Data Storage](#data-storage) for upgrade instructions.

### Personal drops

- `personal-drop-timeout-seconds`
  - Timeout in seconds for personal item-frame and suspicious-block drops. The minimum is `1` second.

- `personal-drop-timeout-action`
  - `RECOVER` stores the drop until the owner next signs in. If the spawn chunk is unloaded, the drop waits for the player to return to that chunk.
  - `EXPIRE` removes the drop and deletes its record permanently.
  - Any other value behaves as `RECOVER`.

### Logging

- `advanced-logging.enabled`
  - Writes detailed creation, opening, saving, claiming, pickup, recovery, timeout, and cleanup events to both the console and plugin log directory.

- `advanced-logging.max-file-size-mb`
  - Maximum size of each advanced log file, with a minimum of `1` MiB.

- `advanced-logging.retained-files`
  - Number of rotated files to retain, from `1` to `100`.

Advanced logs are stored at `plugins/PerPlayerLoot/logs/advanced-*.log` and may include player names and UUIDs, world coordinates, block or entity sources, loot tables, and item summaries.

## Commands and permissions

| Command | Purpose | Access |
| --- | --- | --- |
| `/perplayerloot reload` | Reload the configuration and language files | `perplayerloot.reload` |
| `/perplayerloot cleanup containers` | Remove stale container records in loaded chunks | `perplayerloot.admin` |
| `/perplayerloot decrypt` | Export a plaintext database snapshot | Local server console only |

All commands also accept `/ppl` as an alias.

`perplayerloot.admin` includes `perplayerloot.reload`.

### Loot protection permissions

- `perplayerloot.destroy.containers`
  - Allows player destruction while container protection is enabled and ordinary destruction is disabled.
- `perplayerloot.merge.containers`
  - Allows merging while chest-merge protection is enabled and ordinary merging is disabled.
- `perplayerloot.destroy.frames`
  - Allows sneaking players to destroy natural loot item frames when both global frame destruction and ordinary sneak destruction are disabled.
- `perplayerloot.destroy.brushables`
  - Allows direct destruction of natural suspicious blocks without requiring the player to sneak.

## Data storage

The plugin stores data in `plugins/PerPlayerLoot/loot-data.sqlite`.

### Migrating legacy data

At startup, the plugin imports records from `loot-data.yml` if that file exists in the plugin directory and the SQLite database is empty.

After a successful migration, the old file is renamed to `loot-data.yml.migrated`.

### Database encryption

Set `database.password` in the configuration to enable database encryption. Older versions using the standard Xerial driver ignored this option. Check any existing password before upgrading.

An existing plaintext database is encrypted on the next server start. Stop the server and back up the plugin directory before enabling encryption.

Keep the password safe and restrict access to `config.yml`. An encrypted database requires the correct password. Old backups and exports keep the encryption state they had when they were created.

Editing or clearing the configured password cannot rotate the key or remove encryption. The plugin reads the database password when the server starts.

### Database encryption recovery

If encryption fails and the log names a `loot-data.sqlite.pre-rekey-*.bak` file, that plaintext backup contains the database as it was before migration.

1. Stop the server. Keep the backup and move the failed `loot-data.sqlite` together with any `-wal`, `-shm`, and `-journal` files to another directory. Keep them together for troubleshooting.
2. Copy the backup named in the log to `loot-data.sqlite` in the plugin data directory. You can open a copy in a standard SQLite tool first and confirm that `PRAGMA integrity_check` returns `ok`.
3. Leave `database.password` blank to start with the restored plaintext database. To retry encryption, resolve the error reported in the log and start with the password configured. Keep the backup until you have verified that the plugin loads and the inventories and claim records are available.

Restrict access to this plaintext backup. If the log gives no backup path, preserve the database files and restore from an earlier backup taken with the server stopped.

### Unsaved data at shutdown

If database writes still fail after a retry during normal shutdown, the plugin attempts to save the pending inventory and drop changes to `loot-recovery.sqlite`. The file uses the password settings in effect when the live database was opened. Keep it alongside the original database and restart after resolving the write failure. The plugin applies the pending changes before enabling loot features and removes the recovery file after the changes are saved. If recovery fails, the plugin keeps the file and stops loading.

A sudden power loss, forced process termination, or a disk that cannot accept writes can prevent the plugin from creating this file.

### Exporting the database

Run `perplayerloot decrypt` in the local server console to create a snapshot for backup, migration, or inspection with standard SQLite tools.

The command exports committed data to `loot-data-decrypted-*.sqlite` in the plugin data directory. It reports the path after checking the file's integrity.

The live database keeps its current data and encryption settings.

The exported file is plaintext. Store it as you would any other unencrypted backup.

## Language support

The plugin creates the following files in `plugins/PerPlayerLoot/lang/` on first startup.

- `en_us.json` (English)
- `zh_cn.json` (Simplified Chinese)

Messages follow the player's client language and fall back to English if a language or message is missing.

You can edit the existing files or add languages such as `zh_tw.json` or `ja_jp.json`.

Run `/perplayerloot reload` to apply language changes.

## Notes

- **Container detection.** The plugin identifies natural loot containers by their vanilla LootTable. It clears stored player inventories when a container is destroyed or loses its LootTable and leaves plugin management. Disabling hopper or chest merge protection can allow vanilla interactions to consume a container's LootTable.
- **Item-frame detection.** Frames placed or filled by players are excluded from natural loot. The default eligible item is the elytra (`ELYTRA`). Use `loot-frame-materials` to configure other items.
- **Personal drops.** Item frames and archaeology use the same personal drop system. A drop recovered on chunk unload returns when its owner re-enters the original spawn chunk. Use `personal-drop-timeout-action` to control what happens when a drop times out. If another mechanism transfers the item, the plugin clears the old record to avoid spawning a second copy.
- **Data consistency.** The plugin saves virtual inventories after item interactions. Minecraft player saves and the plugin database are written independently, so an unexpected server shutdown can leave the most recent item transfer out of sync.
