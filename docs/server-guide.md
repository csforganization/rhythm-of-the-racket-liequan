# 方庭球韵服主指南

[返回首页](../README.md) · [可选联动](#可选联动) · [配置和权限](#配置和权限) · [升级与备份](#升级与备份) · [联机排查](#联机排查) · [玩家指南](player-guide.md)

## 开服清单

1. 在客户端和专服准备 Minecraft Java 版 **26.2**、Java **25**、Fabric Loader **0.19.3** 或更高兼容版本。
2. 两端的 `mods/` 都放入 [Fabric API](https://modrinth.com/mod/fabric-api/versions?g=26.2)（适用于 26.2 的 0.154.0 或更新兼容版本）和[方庭球韵：洌泉](https://github.com/csforganization/rhythm-of-the-racket-liequan/releases/latest)。两端使用同一份方庭球韵 JAR，1.0.7 的文件名为 `Rhythm-of-the-Racket-liequan-1.0.7-mc26.2-fabric.jar`。
3. 启动后在两端的 `logs/latest.log` 里搜索 `ballsports-liequan`，核对版本。进服放一张桌游牌桌，空手潜行右键检查能否选玩法。可以先用电脑补位开一局，再按需加装女仆和外观。

## 可选联动

### 车万女仆：洌泉

想让女仆参加比赛，客户端和专服都要安装[车万女仆：洌泉](https://github.com/csforganization/TouhouLittleMaid-liequan)的[通用 JAR](https://github.com/csforganization/TouhouLittleMaid-liequan/releases/latest)。女仆模组需要 Fabric 版 Forge Config API Port 26.2.1 或更高兼容版本。若已有其他模组内嵌了满足要求的版本，无需重复安装。

本移植版把原项目的 Touhou Little Maid 适配改接到 `touhoulittlemaid-liequan`。方庭球韵通过女仆的扩展接口注册「方庭球韵」工作，提供比赛行为、难度选项、器材动作、配音和字幕。女仆的物品和存档仍使用 `touhou_little_maid:`，看到这个前缀无需再装上游女仆包。

进入游戏后，给自己的女仆切换工作，再根据项目[装备器材或安排席位](player-guide.md#邀请女仆)。不用自定义外观也可以参赛，原生 Bedrock 和 Gecko 模型有对应的动作适配。

### OpenYSM Showcase

[OpenYSM Showcase](https://github.com/csforganization/openysm_showcase) 负责模型选择、显示和公开外观同步。方庭球韵使用它的客户端渲染接口绘制纸牌游戏中的第一人称手臂。只想让自己的模型托牌、选牌，可以单独搭配 Showcase，无需安装女仆。

| 使用场景 | 客户端 | 服务器 |
| --- | --- | --- |
| 单机或仅在本机看模型 | 安装 Showcase 通用客户端包，按 `Y` 选择「本地」外观 | 无需 Showcase 专服包 |
| 在专服公开外观 | 玩家和观看者都装通用客户端包。要展示模型的玩家选择「公开」 | 服主安装与运行平台匹配的 Showcase 专服包，按服规开放外观功能 |
| 给女仆更换模型 | 加装洌泉女仆，在女仆面板打开「OpenYSM 女仆外观」 | 联机时安装洌泉女仆。需要同步公开外观时再装 Showcase 专服包 |

以联测的 1.2.6 为例，[通用客户端包](https://github.com/csforganization/openysm_showcase/releases/tag/showcase-client-1.2.6)和[分平台专服包](https://github.com/csforganization/openysm_showcase/releases/tag/showcase-server-1.2.6)各自包含核心。专服只选与 Java 进程匹配的一份。局域网房主需要公开外观时，请按 [Showcase 安装说明](https://github.com/csforganization/openysm_showcase)配包。不要混装旧单体包或 Yes Steve Model。

三者一起使用时，女仆的工作和比赛规则仍由洌泉女仆与方庭球韵处理。Showcase 提供模型和手臂骨骼，方庭球韵根据投打状态调整双手握棒、挥棒和投球姿势。模型缺少对应骨骼时，动作效果可能不同。

### 其他客户端模组

- **Hold My Items** 保留日常持物动画。入座看牌、棒球就位和排球击球时，方庭球韵暂时接管第一人称动作，结束后恢复。无需手动切换设置。
- **Mod Menu** 可以从模组列表进入设置。没装时也可以在游戏里按 `Ctrl + ]`。

方庭球韵没有把联动版本锁到某个补丁号。曾用洌泉女仆 `1.7.10+mc26.2` 和 `1.7.12+mc26.2`、Showcase `1.2.6+mc26.2`、Hold My Items `6.0.1`、Mod Menu `20.0.5` 进行联测。升级时还需分别满足各项目的依赖和迁移要求。

## 配置和权限

进服后按 `Ctrl + ]`，右上角会显示当前权限。从游戏主菜单进入时只显示本机选项。

| 谁能操作 | 在哪里改 | 保存位置 |
| --- | --- | --- |
| 每位玩家 | 「运动设置」「客户端设置」，包括操作、音效、字幕和「对局隐藏无关界面」`focusHud` | 本机 `config/ballsports-client.json` |
| 2 级及以上 OP | 「服务端设置 · OP」中的「物品开关」「游戏开关」「牌桌玩法」 | 服务端 `config/ballsports-server.json` |
| 2 级及以上 OP | 「全服规则」中的乒乓球、羽毛球和麻将等默认规则 | 服务端 `config/ballsports-match.json` |

服务器只向有权限的玩家发送禁用清单和全服规则，保存时再次检查权限。在线授权或撤权会刷新入口。单人世界开启作弊后，房主也能使用这个入口。参赛者按玩法调整单场比赛的权限与全服管理权限分开。

**只关一项桌游**　打开「牌桌玩法」，关闭「星辉派对」即可。已开的对局能打完，其他玩法仍可开局。如果在「游戏开关」关闭整张牌桌，牌桌下的所有玩法都会被禁用。

**关闭一项运动或一件器材**　「游戏开关」会同时禁用相关物品，关闭记分牌正在进行的项目会结束该场比赛。「物品开关」可以按名称或 ID 搜索。显示「随上级禁用」时，先开启对应玩法。

### 手动编辑示例

在游戏内更改会即时保存。手动修改时先停服，保留其他设置，改完后重新启动。下面的 `config/ballsports-server.json` 示例会禁用球拍制作台、打地鼠和星辉派对，保留其他牌桌玩法。

```json
{
  "configVersion": 1,
  "disabledItems": ["racket_workbench"],
  "disabledGames": ["whacamole", "starlight"]
}
```

`disabledItems` 填物品 ID，可省略 `ballsports:` 前缀。`disabledGames` 使用下列名称。

| 分类 | 取值 |
| --- | --- |
| 运动 | 乒乓球 `pingpong`、羽毛球 `badminton`、台球 `billiards`、排球 `volleyball`、棒球 `baseball` |
| 独立桌具和机台 | 麻将 `mahjong`、象棋 `xiangqi`、打地鼠 `whacamole` |
| 整张桌游牌桌 | `card`，包括下面两行的全部玩法 |
| 纸牌单项 | 斗地主 `dou_dizhu`、11 点 `eleven_points`、21 点 `blackjack`、UNO `uno`、德州扑克 `texas_holdem`、炸金花 `zha_jin_hua` |
| 棋盘单项 | 飞行棋 `aeroplane`、大富翁 `monopoly`、星辉派对 `starlight` |

## 停服与拆桌

请先让玩家[结清押注](player-guide.md#物品押注)，再清理场地。麻将下注期间只有管理员能强制结束大局。强制结束会退还未弃权玩家仍有效的真实押注。正常拆桌会在桌心掉落真实押注，直接用 `/setblock` 替换可能跳过掉落和清算。

服务器重启后保留麻将押注和桌面设置，手牌需要重发。象棋桌所在区块卸载时会结束对局并退回押注。

## 升级与备份

1. 保存并关闭服务器，退出客户端。备份世界、配置和旧 JAR，先在副本上验证。
2. 两端移除旧方庭球韵 JAR，包括早期的 `Rhythm-of-the-Racket-1.3.0-mc26.2-fabric.jar`。旧 ID `ballsports` 与洌泉版 `ballsports-liequan` 不能同时加载。
3. 安装同一份洌泉版，保留原世界及 `config/ballsports-*.json`。方块、物品、实体、配方、网络通道和女仆任务仍沿用 `ballsports:`。已有命令和禁用清单无需改写，按 Fabric 模组 ID 检测安装情况的整合包或插件请改查 `ballsports-liequan`。

以上仅适用于本项目的 26.2 Fabric 版本。旧 Forge 或 NeoForge 世界跨版本转换未经验证。女仆和 Showcase 的存档、外观数据有各自的升级步骤，请在更换对应模组前查阅其项目文档。

## 联机排查

| 现象 | 优先检查 |
| --- | --- |
| 看得到球桌，取出就消失，所有桌子都放不下 | 查看正在连接的那台专服的 `logs/latest.log`。如果没有 `ballsports-liequan`，保存停服，给专服补装方庭球韵和 Fabric API。重启重连后从创造栏重新取物。 |
| 只有个别器材不可用 | 请 OP 检查「游戏开关」「物品开关」和「牌桌玩法」。 |
| 看不到服务端设置 | 确认已进入世界并有 2 级及以上 OP 权限。普通玩家只会看到自己的设置。 |
| 女仆没有「方庭球韵」工作或无法上场 | 核对两端是否都加载了 `touhoulittlemaid-liequan` 和 `ballsports-liequan`，再查任务、器材、记分牌绑定或桌边席位。 |
| 自己能看到模型，其他人看不到 | 核对 Showcase 是否处在「本地」模式。公开外观还需要服主安装专服包、允许该外观，观看者安装客户端包。 |
| 选牌时只有皮肤手 | 检查是否加载 `openysm_showcase_client`，所选模型是否提供第一人称手臂。缺少哪一侧时，那一侧会使用皮肤手。 |

### 多人同步与网络压缩

台球运动时，支持紧凑同步的客户端接收球位和旋转数据，停球后再接收完整桌面。未声明支持的旧客户端仍接收完整桌面。规则和计分由服务端处理。

方庭球韵可以与 ZstdNet 共用，无需在方庭球韵里开启压缩。联测的 ZstdNet `1.4.2-m2.6` 代理入口要求客户端也使用 ZstdNet。请查日志确认代理是否启动，以及玩家是否通过 ZSTD 模式连接。保留后端端口原有的访问限制。
