# PerPlayerLoot

PerPlayerLoot 是一款适用于 Paper 服务端的独立战利品插件。

插件为每位玩家提供独立的战利品库存和领取记录，让多人能够探索同一座自然结构，而不必担心战利品已被其他玩家取走。

[English](README.md)

## 功能

- **独立战利品容器**：为箱子、木桶、运输矿车等带有原版 LootTable 的容器生成并保存独立的玩家库存，保留原版容器开关动画。
- **独立展示框战利品**：支持按玩家领取指定展示框中的物品，例如末地船中的鞘翅。领取不会移除原有展示框及其中的物品。
- **独立考古战利品**：每位玩家均可刷取同一个可疑的沙子或可疑的沙砾，保留原版刷取动画、粒子和音效。
- **个人掉落物**：展示框和考古产生的战利品仅对所属玩家可见，且只能由该玩家拾取。
- **战利品保护**：支持配置战利品容器、展示框和考古方块的破坏权限，以及箱子拼接和漏斗搬运限制。
- **持久化存储**：使用 SQLite 保存玩家库存、领取记录和个人掉落物，支持数据库加密。
- **多语言支持**：根据玩家客户端语言显示提示，支持通过外部语言文件自定义文本。

## 安装

运行环境

- Paper 26.2 或更高版本（已实测版本见下文）
- Java 25
- ProtocolLib（可选，展示框和考古功能需要）

将插件 JAR 文件放入服务端的 `plugins/` 目录，启动服务端即可。

如果仅使用独立战利品容器功能，则无需安装 ProtocolLib。

### 版本兼容性

各版本使用同一个插件 JAR。插件按服务端报告的 Minecraft 版本选择适配器。例如，26.3.1 使用 Legacy，26.4.1、26.10 和 27.1 使用 Modern。

在未经实测的版本上，插件会先输出警告，再检查所选适配器需要的战利品 API。检查通过后继续启用，检查失败时会在打开数据库前停止启用并记录原因。启动检查不能替代实服功能测试。

| Paper 版本 | 适配器 | 战利品表的处理方式 |
| --- | --- | --- |
| 26.2 至 26.4 之前 | Legacy | 将玩家作为 `THIS_ENTITY` 传入后，Paper 会使用玩家所在的位置。考古时还需要通过 `killer(player)` 传入正在使用的刷子。 |
| 26.4 及以上 | Modern | 分别设置玩家和战利品生成位置。方块容器及考古方块使用方块中心，运输矿车使用矿车的当前位置。考古时直接将正在使用的刷子作为 `TOOL` 传入。 |

例如，自定义数据包按箱子所在高度判断掉落物时，如果玩家站在箱子上方，Legacy 可能会得到不同的结果。Modern 会检查战利品表允许和必需的参数。缺少必要参数时，插件会停止本次生成并在日志中指出对应的战利品表，不会因此保存空库存或将考古方块标记为已领取。

同一份 JAR 已在 Paper 26.2 构建 135、26.3 构建 278 和 26.4 构建 71（Alpha）上测试。升级前请备份世界和插件数据。两套适配器使用相同的存储键和库存格式，已保存的战利品会直接读取，不会重新生成。生成新战利品时，两者均使用包含修饰器在内的玩家当前幸运值（Luck），并通过相同的 SHA-256 算法计算种子。

### 从源码构建

在 Linux 或 macOS 上执行 `./gradlew build`，在 Windows 上执行 `.\gradlew.bat build`。

Gradle 使用 Paper 26.2 API 编译公共代码和 Legacy 适配器，使用 Paper 26.4 API 编译 Modern 适配器。`legacy` 和 `modern` 两个源集会打包到 `build/libs/` 目录下的同一个 JAR 中。Paper API 由服务端提供。

## 配置

配置文件位于 `plugins/PerPlayerLoot/config.yml`。以下是完整的默认配置。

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

`config-version` 由插件管理。插件会补齐新增配置项，移除已废弃的配置项，并同步更新默认注释。

### 战利品容器

- `include-container-loot-table-seed`
  - 是否在生成新的容器和考古战利品时计入原版战利品表种子，默认为 `false`。启用后，每位玩家仍会获得独立的随机战利品。此选项不影响已保存的库存。

- `protect-natural-loot-containers-from-destruction`
  - 容器破坏保护的总开关。关闭后所有玩家和环境都能破坏，`allow-destroy-*` 与相关权限不再生效。

- `allow-destroy-natural-loot-containers`
  - 仅在容器破坏保护开启时生效。
  - `true`：所有玩家和环境伤害都可以破坏自然战利品容器。
  - `false`：只有拥有 `perplayerloot.destroy.containers` 权限的玩家可以破坏，环境伤害会被阻止。

- `protect-natural-loot-containers-from-merging`
  - 箱子拼接保护的总开关。关闭后允许原版混合大箱子，并可能消耗 loot table、清除独立数据。

- `allow-merge-natural-loot-containers`
  - 仅在箱子拼接保护开启时生效。
  - `true`：所有玩家都可以将放置的箱子与自然战利品箱拼接。
  - `false`：只有拥有 `perplayerloot.merge.containers` 权限的玩家可以进行拼接。

- `protect-natural-loot-containers-from-hoppers`
  - 阻止漏斗或其他容器搬运受管理自然战利品容器中的物品。

### 展示框

- `protect-natural-loot-frames-from-destruction`
  - 展示框破坏保护的总开关。关闭后攻击会破坏真实展示框，不再触发个人领取。

- `allow-destroy-natural-loot-frames`
  - 仅在展示框破坏保护开启时生效。
  - `true`：所有玩家都可以不蹲下直接破坏自然战利品展示框，同时允许环境伤害。
  - `false`：自然战利品展示框破坏行为使用下面的蹲下破坏规则。

- `allow-sneak-destroy-natural-loot-frames`
  - 仅在展示框破坏保护开启时生效。
  - `true`：玩家蹲下时可以破坏自然战利品展示框。
  - `false`：只有拥有 `perplayerloot.destroy.frames` 权限的玩家可以蹲下破坏。

- `loot-frame-materials`
  - 未被标记为玩家管理、且包含这些物品的展示框会被视为自然战利品展示框。

### 考古

- `protect-natural-loot-brushables-from-destruction`
  - 可疑方块破坏保护的总开关。关闭后玩家、爆炸及实体变化都能移除方块，但正常刷取仍为玩家独立。

- `allow-destroy-natural-loot-brushables`
  - 仅在可疑方块破坏保护开启时生效。
  - `true`：所有玩家都可以直接破坏自然生成的可疑方块，爆炸和其他实体变化也可以移除它们。
  - `false`：普通玩家使用下面的蹲下破坏规则；拥有 `perplayerloot.destroy.brushables` 权限的玩家仍可直接破坏。

- `allow-sneak-destroy-natural-loot-brushables`
  - 仅在可疑方块破坏保护开启时生效。
  - `true`：玩家蹲下时可以破坏自然生成的可疑方块。
  - `false`：蹲下不能绕过保护；`perplayerloot.destroy.brushables` 权限仍允许玩家无需蹲下直接破坏。

### 数据库

- `database.password`
  - 新建数据库或继续使用明文数据库时可留空。设置强密码并用引号括起来，服务端下次启动时会新建加密数据库或加密已有的明文数据库。
  - 请先备份数据库，升级步骤见[数据存储](#数据存储)。

### 个人掉落物

- `personal-drop-timeout-seconds`
  - 个人展示框和可疑方块掉落物的超时时间，单位为秒，最小为 `1`。

- `personal-drop-timeout-action`
  - `RECOVER`：回收掉落物。所属玩家下次登录后恢复，生成区块未加载时等玩家回到该区块。
  - `EXPIRE`：移除掉落物并删除记录，之后无法恢复。
  - 其他值均按 `RECOVER` 处理。

### 日志

- `advanced-logging.enabled`
  - 开启后将独立战利品的创建、打开、保存、领取、拾取、回收、超时和数据清理详情同时输出到控制台与插件日志目录。

- `advanced-logging.max-file-size-mb`
  - 每个高级日志文件的大小上限，最小为 `1` MiB。

- `advanced-logging.retained-files`
  - 轮转日志保留数量，可填写 `1` 至 `100`。

高级日志文件位于 `plugins/PerPlayerLoot/logs/advanced-*.log`。记录可能包含玩家名称、UUID、世界坐标、方块或实体来源、loot table 与物品摘要。

## 命令与权限

| 命令 | 说明 | 执行条件 |
| --- | --- | --- |
| `/perplayerloot reload` | 重载配置和语言文件 | `perplayerloot.reload` |
| `/perplayerloot cleanup containers` | 清理已加载区块中的失效容器记录 | `perplayerloot.admin` |
| `/perplayerloot decrypt` | 导出当前数据库的明文副本 | 仅限本地服务端控制台 |

所有命令均可使用 `/ppl` 作为简写。

`perplayerloot.admin` 包含 `perplayerloot.reload` 权限。

### 战利品保护权限

- `perplayerloot.destroy.containers`：容器保护开启且普通破坏关闭时，允许玩家破坏自然战利品容器。
- `perplayerloot.merge.containers`：箱子拼接保护开启且普通拼接关闭时，允许进行拼接。
- `perplayerloot.destroy.frames`：当全局展示框破坏和普通玩家蹲下破坏都关闭时，允许蹲下破坏自然战利品展示框。
- `perplayerloot.destroy.brushables`：允许玩家无需蹲下直接破坏自然可疑方块。

## 数据存储

插件使用 SQLite 保存数据，数据库位于 `plugins/PerPlayerLoot/loot-data.sqlite`。

### 旧版数据迁移

如果插件目录中存在旧版 `loot-data.yml`，且 SQLite 数据库尚无数据，插件将在启动时自动导入旧版记录。

迁移成功后，原文件将被重命名为 `loot-data.yml.migrated`。

### 数据库加密

在配置文件中设置 `database.password` 即可启用数据库加密。使用标准 Xerial 驱动的旧版本会忽略此配置，升级前请核对已经填写的密码。

如果已有明文数据库，插件将在下次启动时自动进行加密。建议在启用加密前停止服务端并备份插件目录。

请妥善保管数据库密码，并限制对 `config.yml` 的访问。加密后的数据库必须使用正确的密码才能打开。旧备份和导出文件的加密状态取决于文件本身。

直接修改或清空配置中的密码不会更换密钥或解除加密。数据库密码相关配置仅在服务端启动时生效，不支持热重载。

### 加密失败后恢复数据库

如果日志指出加密迁移失败，并给出了 `loot-data.sqlite.pre-rekey-*.bak` 的路径，可以使用这份迁移前的明文备份恢复。

1. 停止服务端。保留日志中的备份，并将失败的 `loot-data.sqlite` 连同存在的 `-wal`、`-shm` 和 `-journal` 文件移到另一个目录。将这些文件一起留存，以便排查。
2. 将日志指定的备份**复制**为插件数据目录中的 `loot-data.sqlite`。也可以先用普通 SQLite 工具打开备份副本，确认 `PRAGMA integrity_check` 返回 `ok`。
3. 如果要先使用明文数据库，将 `database.password` 留空后启动。如果要重试加密，请先解决日志中报告的问题，再保留密码启动。确认插件正常加载、库存及领取记录可用后，再处理备份。

备份包含明文数据。保护它的访问权限，并保留一份副本直至确认恢复成功。如果日志没有给出备份路径，请保留现有数据库并使用此前的停服备份恢复。

### 停服时未保存的数据

如果正常停服时数据库写入重试仍失败，插件会尝试将未写入的库存和掉落物状态保存到 `loot-recovery.sqlite`。文件使用本次运行打开数据库时的密码设置。应保留该文件和原数据库，在排除写入故障后重启。插件会在开放战利品功能前恢复数据，写入成功后删除应急文件。重试失败时，插件会保留文件并停止加载。

突然断电、强制终止进程，或磁盘无法写入时，应急文件可能无法生成。

### 数据库导出

如需备份、迁移或使用普通 SQLite 工具查看数据库，可在本地服务端控制台执行 `perplayerloot decrypt`。

插件将当前数据库中已提交的数据导出至数据目录下的 `loot-data-decrypted-*.sqlite` 文件，并在完成完整性检查后输出文件路径。

导出操作不会修改源数据库或其加密状态。

请注意，导出的文件未经过加密，应妥善保管。

## 多语言支持

首次启动时，插件将在 `plugins/PerPlayerLoot/lang/` 目录下生成以下语言文件。

- `en_us.json`（英语）
- `zh_cn.json`（简体中文）

插件会根据玩家的客户端语言自动选择对应的语言文件。如果对应语言或文本不存在，则使用英语。

你可以自行添加其他语言文件，例如 `zh_tw.json` 或 `ja_jp.json`，也可以修改现有语言文件中的文本。

修改完成后，执行 `/perplayerloot reload` 即可应用。

## 注意事项

- **容器识别**：插件通过原版 LootTable 识别自然战利品容器。当容器被破坏或失去 LootTable 并退出插件管理时，对应的个人库存记录将被清理。关闭漏斗或箱子拼接保护后，相关原版操作可能导致容器失去 LootTable。
- **展示框识别**：玩家放置的展示框，以及由玩家放入物品的展示框，不会作为自然战利品展示框处理。默认支持领取鞘翅（`ELYTRA`），可通过 `loot-frame-materials` 配置其他物品。
- **个人掉落物**：展示框和考古战利品共用个人掉落物机制。因区块卸载而回收的掉落物会在所属玩家回到原生成区块时恢复。超时后的处理方式由 `personal-drop-timeout-action` 决定。如果实体已被其他机制转移，插件会清理原记录，避免另外生成一份。
- **数据一致性**：虚拟库存会在物品操作后保存。但由于原版玩家存档与插件数据库采用独立的保存机制，服务器异常中止时，最近一次物品转移仍可能出现数据不一致。
