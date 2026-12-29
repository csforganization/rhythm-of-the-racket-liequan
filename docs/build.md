# 从源码构建方庭球韵

[返回首页](../README.md) · [安装与服主指南](server-guide.md) · [版本记录](../CHANGELOG.md)

日常游玩直接使用[发布页的 JAR](https://github.com/csforganization/rhythm-of-the-racket-liequan/releases/latest)。以下步骤适用于 Minecraft 26.2 的 Fabric 源码。

## 准备环境

使用 JDK 25、Node.js 和仓库自带的 Gradle Wrapper，在仓库根目录运行命令。Windows 可把 `./gradlew` 换成 `.\gradlew.bat`。

- [common/](../common/) 包含共享玩法、资源和测试。
- [fabric/](../fabric/) 提供 Fabric 入口、平台适配、构建和测试任务。
- [compat-maid/](../compat-maid/) 提供女仆联动。[neoforge/](../neoforge/) 仅保留旧版源码供对照，不参与当前构建。

## 完整构建

需要一份已构建的[车万女仆：洌泉通用 JAR](https://github.com/csforganization/TouhouLittleMaid-liequan/releases/latest)来编译联动接口。Gradle 还会从 Modrinth Maven 获取 Mod Menu 20.0.0 的编译接口。两者均为 `compileOnly`，都不会打进成品，玩家不使用这些功能时无需安装。

以洌泉版 1.0.7 为例，把女仆 JAR 路径换成本机实际路径。构建和验包要传入相同的版本号。

```bash
./gradlew :fabric:build -Pmod_version=1.0.7 -PmaidJar="/path/to/TouhouLittleMaid-liequan-1.7.12+mc26.2.jar"
node tools/verify_jar.js 1.0.7
./gradlew --stop
```

构建会运行测试，成品位于仓库根目录的 `build/libs/Rhythm-of-the-Racket-liequan-1.0.7-mc26.2-fabric.jar`。校验脚本检查入口、分端、资源、语言、音效和版本，输出 SHA-256。构建中断时也请运行 `./gradlew --stop`。

### 女仆编译依赖的查找顺序

1. `-PmaidJar` 或环境变量 `MAID_JAR` 直接指定 JAR。
2. `-PmaidDir` 或环境变量 `MAID_DIR` 指定女仆项目根目录。构建从该目录的 `fabric-port/build/libs/` 选择最近修改的 26.2 主包。
3. 都未指定时，使用相对目录 `../../dsh工作区/TouhouLittleMaid-liequan/fabric-port/build/libs/`。其他目录布局建议直接指定 JAR。

## 仅检查共享规则和资源

没有女仆开发包也可以运行以下检查。共享测试不编译 Fabric 入口和女仆适配，不产出发行包。

```bash
node tools/java8_check.js
node tools/arch_check.js
node tools/pre_push_check.js --all
./gradlew :fabric:sharedTest
./gradlew --stop
```

## 版本与来源

洌泉版独立使用语义化版本，预发布后缀为 `-beta.N`。默认版本读取 [gradle.properties](../gradle.properties) 的 `mod_version`，发布构建通过 `-Pmod_version` 指定对应版本。Minecraft 版本和加载器写入文件名。Fabric 模组 ID 为 `ballsports-liequan`，内容命名空间仍为 `ballsports`。

最初移植自 [HIROaaaa 的上游提交 `94b51de`](https://github.com/HIROaaaa/rhythm-of-the-racket/commit/94b51de191d79fd6c57acbecd8135f26da4f83d3)，包含当时的 1.2.0 玩法和开发中的打地鼠。上游版本号只标明移植来源。原始许可和素材信息见 [LICENSE](../LICENSE) 与 [CREDITS.md](../CREDITS.md)。
