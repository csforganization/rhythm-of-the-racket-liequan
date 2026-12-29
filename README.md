# <img src="common/src/main/resources/assets/ballsports/icon.png" width="36" height="36" alt=""> 方庭球韵：洌泉

[![方庭球韵 1.0.7](https://img.shields.io/badge/Release-1.0.7-11675D)](https://github.com/csforganization/rhythm-of-the-racket-liequan/releases/tag/v1.0.7%2Bmc26.2) ![Minecraft 26.2](https://img.shields.io/badge/Minecraft-26.2-477A34) [![Fabric Loader 0.19.3 及以上](https://img.shields.io/badge/Fabric%20Loader-0.19.3%2B-855B24)](https://fabricmc.net/use/installer/) [![Fabric API 0.154.0 及以上](https://img.shields.io/badge/Fabric%20API-0.154.0%2B-216A82)](https://modrinth.com/mod/fabric-api/versions?g=26.2) ![Java 25](https://img.shields.io/badge/Java-25-B44C28) [![MIT 许可证](https://img.shields.io/badge/License-MIT-515A95)](LICENSE)

在基地摆一张**桌游牌桌**，今晚打斗地主，明天换成大富翁。朋友还没上线，可以让电脑补位，也可以请自己的女仆入座。凑齐四个人，就拿上球拍，去打一场羽毛球双打。

**[下载](https://github.com/csforganization/rhythm-of-the-racket-liequan/releases/latest)** · [玩家指南](docs/player-guide.md) · [服主指南](docs/server-guide.md) · [联动](#女仆和模型联动) · [更新日志](CHANGELOG.md)

## 安装

准备好 **Minecraft Java 版 26.2** 和 **Java 25**。先安装 [Fabric Loader](https://fabricmc.net/use/installer/) 0.19.3 或更高兼容版本，再把这两份 JAR 放进实例的 `mods/` 目录。

- [Fabric API](https://modrinth.com/mod/fabric-api/versions?g=26.2) 选适用于 **26.2** 的 0.154.0 或更高兼容版本。
- [方庭球韵：洌泉](https://github.com/csforganization/rhythm-of-the-racket-liequan/releases/latest) 在 **Assets** 中选文件名以 `mc26.2-fabric.jar` 结尾的包。

**联机时，服主也要在 Fabric 专服安装这两个模组。** 方庭球韵两端共用同一份 JAR。若只装在客户端，球桌可能出现在创造栏里，却无法取出或放置。

从旧开发包升级，请先[备份并移除旧包](docs/server-guide.md#升级与备份)。洌泉版与原版 `ballsports` 不能同时加载。

## 第一局

在创造栏搜索「方庭球韵图鉴」，右键翻看器材配方和规则。找块空地放好桌子或机台就能开始。

**一个人打斗地主**　空手潜行右键「桌游牌桌」，选斗地主和人数。等牌桌变形完成，松开潜行，右键入座。点「准备」再点「开局」，电脑会补齐空位。和朋友一起玩时，等大家都准备好，由房主开局。

**两个人打乒乓球**　站在球台两端，发球方主手拿球拍、副手拿乒乓球，按住右键再松开抛球。左键攻球，右键搓球。要计分时，在记分牌上选项目、加入队伍并准备。

**合作打地鼠**　拿「软胶红锤」或「黄金连击锤」，潜行右键街机台切到双人合作，右键开局。瞄准冒出的地鼠右键敲击，打中时钟地鼠能加 3 秒。

同一张桌游牌桌还可以玩 **UNO、11 点、21 点、炸金花、德州扑克、飞行棋、大富翁和星辉派对**。象棋和麻将各有专用桌，麻将支持四套规则。球类还有羽毛球、排球、棒球、八球、九球和斯诺克。

### 常用按键

- **看清棋盘**　入座后按 `M` 打开菜单，按 `U` 切换俯视，移动鼠标平移，滚轮缩放。
- **查看聊天**　对局会暂时隐藏无关界面，保留近期聊天。按 `T` 打开聊天，按住 `Tab` 临时查看普通界面。
- **收起球拍**　用滚轮或数字键切走球拍，蓄力会自动取消。

[查看各项操作、悔棋和押注规则](docs/player-guide.md) · [和女仆练习棒球](docs/player-guide.md#和女仆自由投打)

## 女仆和模型联动

**女仆和模型可以分别选装。** 只装基础模组就能和朋友或电脑对战。

| 功能 | 客户端 | 专用服务器 |
| --- | --- | --- |
| 女仆参赛 | [车万女仆：洌泉](https://github.com/csforganization/TouhouLittleMaid-liequan) 及其依赖 | 同一份女仆包及依赖 |
| 仅本机显示模型 | [OpenYSM Showcase](https://github.com/csforganization/openysm_showcase) 通用客户端包 | 无需安装 Showcase |
| 同步公开外观 | 展示者和观看者都装 Showcase 客户端包 | 按平台选 Showcase 专服包 |

**请女仆上场**　把她的工作切到「方庭球韵」。打羽毛球时给她装备羽毛球拍，在记分牌上点「绑定女仆」。下棋或打牌时带她到桌旁，空手潜行右键打开设置，给她安排席位。比赛期间她会暂停跟随或返家，结束后恢复原来的行为。

**换上模型打牌**　按 `Y` 打开 Showcase，选好外观后再入座。纸牌游戏里，模型的左手托牌，右手跟着鼠标选牌。模型缺少哪侧手臂，那一侧就用玩家皮肤。两项联动都装好后，方庭球韵还会适配女仆模型的双手握棒和投球动作。

[查看联动依赖和选包说明](docs/server-guide.md#可选联动)

## 服主管理

进服后按 `Ctrl + ]` 打开设置。**只有 2 级及以上 OP 才能查看和修改「服务端设置 · OP」**。可以禁用单件物品、整项运动，或只关掉牌桌上的某一种玩法。普通玩家可以调整自己的界面、音效和操作。

[配置文件与禁用示例](docs/server-guide.md#配置和权限) · [联机排查](docs/server-guide.md#联机排查)

## 上游与贡献者

《方庭球韵：洌泉》是 [HIROaaaa 的《方庭球韵》（Rhythm of the Racket）](https://github.com/HIROaaaa/rhythm-of-the-racket) 的独立 Fabric 移植版。洌泉版将上游 [1.3.0 开发版 `94b51de`](https://github.com/HIROaaaa/rhythm-of-the-racket/commit/94b51de191d79fd6c57acbecd8135f26da4f83d3) 移植到 Minecraft 26.2，使用独立模组 ID `ballsports-liequan` 和版本号，按需跟进上游更新。

原作的 Touhou Little Maid 联动在这里由《车万女仆：洌泉》承接。玩家模型手和女仆棒球姿势是移植版为 OpenYSM Showcase 增加的适配。安装时请选本页链接的洌泉版，原版女仆和旧版 Yes Steve Model 不能替代这两项联动。

原作由 HIROaaaa 开发，麻将牌面素材由 FluffyStuff 提供。[素材与署名](CREDITS.md) · [MIT 许可证](LICENSE) · [从源码构建](docs/build.md)

## 服务器推荐

### 洌泉 MC 生存服务器｜来方块世界，建一处自己的家

想在熟悉的方块世界里开垦一片天地、搭起自己的家园，再和伙伴们一起探索与生活？欢迎来「洌泉」开启你的生存日常：从第一份物资、第一间小屋开始，把喜欢的风景一点点变成自己的世界。

**种田建造 · 结伴探索 · 书写你的生存故事**

➡️ **[访问洌泉服务器官网](https://洌泉.cn/)**，了解服务器详情与加入方式。

[![洌泉 MC 生存服务器宣传海报](docs/images/liequan-server-poster.jpg)](https://洌泉.cn/)
