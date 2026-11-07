# TLM-Agent-Tweaks 项目指令

## 项目概况

本项目是 Touhou Little Maid（车万女仆）的附属 Mod，提供多协议接入、流式响应、思考展示、请求重试、Token 与费用统计、手动历史压缩及相关设置界面。

| 平台 | Minecraft | Java |
| --- | --- | --- |
| Forge | 1.20.1 | 17 |
| NeoForge | 1.21.1 | 21 |

两个平台在同一条开发线上维护，通过不同模块出包。TLM 与其他依赖的版本以 `gradle.properties` 和各模块构建脚本为准。

## 工程结构与代码入口

- `common/`：纯 Java 统计、协议、流式与思考配置引擎，生产依赖为 Gson 与 slf4j compileOnly，测试使用 JUnit。
- `neoforge/`：NeoForge 接入层，负责入口、配置、Mixin、网络、GUI 和游戏生命周期。
- `forge/`：Forge 接入层，职责与 NeoForge 相同。
- 两个接入层通过 `sourceSets.java.srcDir` 编译同一份 common 源码。Minecraft、TLM 与加载器 API 接入放在各自接入层。
- common 独立构建使用 JDK 21，共同源码须兼容 Java 17。

Java 包根目录为 `com/xm2nd/tlmagenttweaks/`，common 位于其 `common/` 子包。

主要入口：

- 协议转换：common 的 `protocol/`；接入层的 `TlmProtocolIntegration`、`ProtocolBridge`、`ProtocolLLMSite`。
- 流式与重试：common 的 `stream/`；接入层的 `protocol/stream/` 与 `api/LlmConversationLifecycle`。
- 思考配置与展示：common 的 `thinking/`、接入层的 `thinking/` 与 `client/thinking/`。
- 统计与价格：common 统计引擎与接入层的 `stats/TokenStatsService`。
- 历史压缩：`compress/ManualCompressService` 及历史摘要相关 Mixin。
- 对话可见性：`chat/`。
- 网络与生命周期：`network/TweakPackets`、`server/ServerLifecycleHandler`。
- 客户端界面：`client/gui/`、`ClientPacketHandlers` 及客户端缓存。
- 注入清单：各模块的 `src/main/resources/tlm_agent_tweaks.mixins.json`。

## 开发约定

- 修改 common 公开接口或两平台共同功能时，同批完成 Forge 与 NeoForge 的对应修改，保留各自的加载器 API 差异。
- `assets/**` 由 `neoforge/src/main/resources/` 统一持有，Forge 在构建时复制；语言资源在 NeoForge 侧修改。
- 服务端需要安装本 Mod，客户端可选。客户端已安装而服务端未安装时，由 `ServerPresenceGate` 拒绝连接。
- Cloth Config 配置页按可选依赖处理，未安装时保持核心功能可用。
- 涉及 Minecraft、加载器或 TLM API 时，按目标平台与构建声明的依赖版本核对。
- 涉及 Mixin、协议、网络、GUI 或存档行为时，分别记录编译、单测、启动和游戏内验证结果，并说明未验证项。
- 代码注释默认使用中文。

## 构建

Gradle 版本与 CI 保持一致，见 `.github/workflows/build.yml`。在仓库根目录使用 `gradle <task>` 执行任务。

构建环境提供 JDK 17 与 JDK 21，各模块通过 Java toolchain 选择对应版本。JDK 路径可通过 Gradle 的 `org.gradle.java.installations.paths` 配置。

| 用途 | Gradle 任务 |
| --- | --- |
| common 单测 | `:common:test` |
| NeoForge 构建 | `:neoforge:build` |
| Forge 构建 | `:forge:build` |
| 开发服务端 | `:neoforge:runServer`、`:forge:runServer` |
| 开发客户端 | `:neoforge:runClient`、`:forge:runClient` |

产物位于各接入层的 `build/libs/`。

CI 入口为 `.github/workflows/build.yml`，产物校验与服务端冒烟脚本位于 `.github/scripts/`。

## Forge Mixin 约定

TLM 自有方法保持可读名称；生产 jar 中覆写的原版方法使用 SRG 名。

- TLM 成员注入及其字段的 `@Shadow`、`@Accessor` 使用 `remap = false`。
- `remap = false` 按字面名称匹配。开发环境经 `fg.deobf` 使用 Mojang 名，生产环境使用 SRG 名；原版覆写方法的注入名称须明确适用环境。
- 优先注入 TLM 自有方法。
- 确需注入原版覆写方法时，用 `javap` 核对目标版本生产 jar 的名称与描述符。
- 原版方法通过编译期调用，避免以字符串反射查找方法名。
- 目标屏幕继承 `Screen` 时，Mixin 可继承 `Screen` 并调用 protected 的 `addRenderableWidget`；父类不参与合并，Mixin 构造器不会执行。
- Forge Mixin 配置通过 jar manifest 的 `MixinConfigs` 声明，`mods.toml` 不解析 `[[mixins]]`。

### TLM 源码参考

当前开发基线为 TLM 1.5.3。以下链接固定在对应提交，上游分支继续更新时仍指向该开发基线：

- Forge 1.5.3：[8a3ac5e](https://github.com/TartaricAcid/TouhouLittleMaid/commit/8a3ac5e9eacf0c6d63adf8832949f3ce81484fe6)
- NeoForge 1.5.3：[773681f](https://github.com/TartaricAcid/TouhouLittleMaid/commit/773681fb07f154159c8f065e8b3066fb7b7d7a1e)

| 入口 | Forge 1.5.3 | NeoForge 1.5.3 |
| --- | --- | --- |
| LLM 客户端 | [LLMOpenAIClient](https://github.com/TartaricAcid/TouhouLittleMaid/blob/8a3ac5e9eacf0c6d63adf8832949f3ce81484fe6/src/main/java/com/github/tartaricacid/touhoulittlemaid/ai/service/llm/openai/LLMOpenAIClient.java) | [LLMOpenAIClient](https://github.com/TartaricAcid/TouhouLittleMaid/blob/773681fb07f154159c8f065e8b3066fb7b7d7a1e/src/main/java/com/github/tartaricacid/touhoulittlemaid/ai/service/llm/openai/LLMOpenAIClient.java) |
| 历史摘要 | [HistorySummaryManager](https://github.com/TartaricAcid/TouhouLittleMaid/blob/8a3ac5e9eacf0c6d63adf8832949f3ce81484fe6/src/main/java/com/github/tartaricacid/touhoulittlemaid/ai/manager/entity/summary/HistorySummaryManager.java) | [HistorySummaryManager](https://github.com/TartaricAcid/TouhouLittleMaid/blob/773681fb07f154159c8f065e8b3066fb7b7d7a1e/src/main/java/com/github/tartaricacid/touhoulittlemaid/ai/manager/entity/summary/HistorySummaryManager.java) |
| 聊天界面 | [AIChatScreen](https://github.com/TartaricAcid/TouhouLittleMaid/blob/8a3ac5e9eacf0c6d63adf8832949f3ce81484fe6/src/main/java/com/github/tartaricacid/touhoulittlemaid/client/gui/entity/maid/ai/AIChatScreen.java) | [AIChatScreen](https://github.com/TartaricAcid/TouhouLittleMaid/blob/773681fb07f154159c8f065e8b3066fb7b7d7a1e/src/main/java/com/github/tartaricacid/touhoulittlemaid/client/gui/entity/maid/ai/AIChatScreen.java) |
| 历史界面 | [HistoryAIChatScreen](https://github.com/TartaricAcid/TouhouLittleMaid/blob/8a3ac5e9eacf0c6d63adf8832949f3ce81484fe6/src/main/java/com/github/tartaricacid/touhoulittlemaid/client/gui/entity/maid/ai/HistoryAIChatScreen.java) | [HistoryAIChatScreen](https://github.com/TartaricAcid/TouhouLittleMaid/blob/773681fb07f154159c8f065e8b3066fb7b7d7a1e/src/main/java/com/github/tartaricacid/touhoulittlemaid/client/gui/entity/maid/ai/HistoryAIChatScreen.java) |

升级 TLM 基线时，同步更新以上提交号与链接。

## 兼容源码

`compat/` 下通过本机 junction 提供对照源码：

- `compat/TouhouLittleMaid-MIMO-TTS`：MiMo 语音合成附属 Mod。
- `compat/TouhouLittleMaid-Self-Talk`：自言自语、主人登录欢迎语与女仆互聊附属 Mod。

兼容修改时读取对应源码。`compat/` 已被 gitignore 忽略；目录缺失时，可从 [MIMO-TTS](https://github.com/ximeng-y/TouhouLittleMaid-MIMO-TTS) 和 [Self-Talk](https://github.com/ximeng-y/TouhouLittleMaid-Self-Talk) 获取对应平台源码。

## 界面与文案

- 优先复用本项目与 TLM 已有控件、界面和布局。
- 可见文案使用现有语言资源，沿用 TLM 术语。
- 界面与气泡面向玩家，直接说明功能、状态和操作结果；开发说明放在代码注释或开发文档中。
- 需要说明限制时，写清具体原因或影响，保持简洁。

## 版本控制与 PR

- 提交信息使用 Conventional Commits 前缀，后接简洁中文描述。
- 主分支为 `main`，功能分支使用 `feat/xxx`，个人定制分支使用 `cc/xxx`。
- 版本 tag 使用语义化版本，格式为 `vX.Y.Z`。
- PR 合并保留提交粒度；仅在用户明确指定时使用 Squash and merge。
- 本仓库仅接受维护者 PR；Agent 按用户明确要求创建 PR。
- Agent 创建 PR 时，使用填写后的 `.agents/github/PR.md` 作为完整正文，保留全部标题，不适用项说明原因。

## 文档维护

本文件随目标平台、模块职责、构建方式或核心开发约定的实质变化更新。依赖版本、配置默认值与实现细节由构建配置和源码维护。
