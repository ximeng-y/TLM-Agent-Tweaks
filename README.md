# TLM Agent Tweaks

给 [Touhou Little Maid](https://github.com/TartaricAcid/TouhouLittleMaid)（车万女仆）添加「多协议接入 / 思考链显示 / 请求重试 / Token 与费用统计」等 AI 功能增强的附属 Mod。

## 功能

### 接口与请求

- **多协议接入**：新增了对于 OpenAI Responses、Anthropic Messages 格式的支持
- **流式请求支持**：支持流式输出模式
- **请求失败自动重试**：支持在遇到限流或部分服务器错误时自动重试
- **模型失效自动切换**：女仆绑定的站点或模型不可用时，自动改用其他已启用站点的可用模型

### 思考与对话

- **思考链显示**：支持在「少女思考中」气泡里滚动显示模型返回的思考内容
- **思考强度调节**：支持管理员在配置模型时配置可使用的思考强度，在聊天界面的模型列表中调整思考开关与思考强度
- **手动压缩聊天记录**：支持手动压缩聊天而非只能等待自动压缩

### 统计与费用

- **Token 明细统计**：分别记录输入、输出、缓存命中、缓存写入用量，支持按玩家查看及服务器总览
- **费用统计**：为每个站点下的模型设置价格，根据 Token 用量计算费用，支持人民币与美元计价
- **图表与玩家排行**：查看玩家用量排行、玩家明细、服务器用量与费用趋势，支持选择统计时间范围

## 环境要求

| 加载器 | Minecraft | Java | Touhou Little Maid |
| --- | --- | --- | --- |
| NeoForge | 1.21.1 | 21 | 1.5.3 |
| Forge | 1.20.1 | 17 | 1.5.3 |

请安装与 Minecraft 版本及加载器对应的文件。

Cloth Config 为可选依赖，用于在车万女仆设置页中显示「AI 功能增强」配置栏目。

## 安装

1. 安装对应版本的 Touhou Little Maid 及其前置依赖
2. 将本 Mod 对应版本的 jar 放入 `mods` 文件夹
3. 在车万女仆中配置可用的 AI 站点和模型

单人游戏正常安装即可。多人游戏仅服务端安装即可，但建议客户端也尽量安装

| 服务端 | 客户端 | 使用情况 |
| --- | --- | --- |
| ✓ | ✓ | 可使用完整功能 |
| ✓ | ✕ | 可以正常进服，服务端请求增强与统计继续运行，但该玩家看不到本 Mod 的按钮、统计界面和思考链显示 |
| ✕ | ✓ | 无法进入服务器，客户端会提示服务器缺少本 Mod |

## 使用

对着女仆打开 AI 聊天输入界面（通常是按 T 键），点击左侧 **🧩** 按钮打开 Agent Tweaks 设置。

### 接口与请求

#### 配置站点协议

打开车万女仆的 **LLM 站点编辑器**，点击 URL 输入框右侧的「协议设置」：

- **Chat Completions**：使用 OpenAI Chat Completions 兼容接口
- **Responses**：使用 OpenAI Responses 接口
- **Anthropic Messages**：使用 Anthropic Messages 接口

URL 支持两种填写方式：

- **基地址**：由 Mod 根据所选协议补全接口路径
- **完整端点**：直接使用填写的完整请求地址

页面会显示最终请求 URL，方便检查

#### 自动重试与流式回退

自动重试默认开启：

- 遇到 **429、500、502、503、504** 时，每次请求最多额外重试 **2 次**
- 站点明确不支持流式、流式中断或流式重试失败时，会改用非流模式重试

**重试和回退会重新向站点发送请求，可能产生额外费用**

#### 模型失效自动切换

女仆绑定的站点被禁用、删除或所选模型不可用时，会优先切换到同站点的其他可用模型，否则切换到其他站点，减少逐个调整女仆配置的操作

### 思考与对话

#### 思考链显示与对话可见性

- **显示思考链**：默认开启，只影响自己看到的气泡
- **我的对话设为私密**：管理员开启全局可见后，勾选此项可让自己与女仆的对话保持私密
- **服务器普通对话全局可见**：默认关闭，仅管理员可调整。开启后，未设为私密的玩家对话及女仆最终文字回复，会以灰色系统消息广播给其他在线玩家（就像正常的玩家对话一样）

#### 调整思考强度与思考配置

- **玩家调整**：在 AI 聊天输入界面点开模型下拉列表，被管理员配置了可调整思考强度的模型，行尾会显示 **🧠** 按钮。点击后自动选中该模型并展开思考强度调整滑块
- **支持的思考档位**：`none`、`default`、`low`、`medium`、`high`、`xhigh`、`max`
- **站点思考配置**：在 **LLM 站点编辑器**的模型行点击思考设置按钮（打开「模型思考设置」），配置「可开关思考模式」和「支持的思考强度」

#### 手动压缩聊天记录

打开女仆的历史聊天记录界面，点击「清空聊天记录」上方的 **「压缩聊天记录」**：

- 仅女仆主人可以发起压缩
- 将较早的聊天内容总结为摘要，降低上下文长度
- 默认要求上次对话用量达到 **8K Token 的阈值（管理员可调整）**，并有足够的历史内容可供压缩
- 压缩过程中不能重复发起，完成后会刷新摘要与聊天记录

**压缩会调用模型并产生 Token 消耗**

### 统计与费用

#### Token 与费用统计

进入 **Agent Tweaks 设置 → Token 统计**，打开统计界面，需要管理员权限：

- **玩家排行**：按玩家查看用量，通过不同颜色区分四类 Token
- **玩家明细**：查看具体用量、缓存命中率与费用，可通过下拉框切换玩家
- **服务器总览**：查看所选时间范围内的用量柱状图与费用趋势

统计按**女仆主人**归属，自言自语和互聊等女仆主动发起的请求也计入主人名下。

查看统计与设置模型价格默认需要 **OP 2 级权限**，管理员可调整权限要求

#### 设置模型价格

在 **LLM 站点编辑器**中，点击对应模型所在行的 **价格按钮**：

- 分别填写输入、输出、缓存命中、缓存写入四类价格
- 单位为**每百万 Token**
- 人民币与美元独立设置，**不会自动按汇率换算**
- 价格按站点和模型分别保存，同名模型在不同站点可以使用不同价格
- 价格需要手动填写，不会自动获取
- 历史费用按查询时的当前价格计算，修改价格也会影响历史费用显示

**费用仅供参考和估算，实际仍以服务商端消耗为准**

### 全局配置

安装 Cloth Config 后，在车万女仆设置页的 **「AI 功能 → AI 功能增强」** 中调整：

- **手动压缩阈值**：默认 8K Token
- **Token 统计**：默认开启
- **管理员权限等级**：默认 OP 2 级
- **记录摘要请求**：默认开启，将历史压缩摘要的用量计入统计

`retry.enabled` 目前只能编辑 `config/tlm_agent_tweaks-common.toml` 修改，游戏内没有该开关

## 与其他 Mod 的兼容

### [TLM Self-Talk](https://github.com/ximeng-y/TouhouLittleMaid-Self-Talk)

- 同装后，Self-Talk 发起的自言自语与互聊请求也可使用本 Mod 的协议适配、请求增强和 Token 统计
- 支持统一导航的版本可切换两个独立设置页；不支持的版本保留各自入口

### [TLM MIMO-TTS](https://github.com/ximeng-y/TouhouLittleMaid-MIMO-TTS)

可与 MiMo TTS 附属 Mod 配合使用

## 许可

MIT

---

# TLM Agent Tweaks (English)

An add-on for [Touhou Little Maid](https://github.com/TartaricAcid/TouhouLittleMaid) that enhances its AI features with **multiple API protocols / reasoning display / request retries / token and cost statistics**.

## Features

### APIs and requests

- **Multiple API protocols**: Adds support for OpenAI Responses and Anthropic Messages
- **Streaming request support**: Supports streaming output
- **Automatic request retries**: Automatically retries rate-limited requests and certain server errors
- **Automatic model switching**: If a maid's assigned site or model becomes unavailable, automatically switches to an available model on another enabled site

### Thinking and conversations

- **Reasoning display**: Scrolls the model's reasoning inside the "The maid is thinking..." bubble
- **Thinking effort adjustment**: Administrators can configure the available thinking efforts for each model; players can toggle thinking and adjust its effort in the chat screen's model list
- **Manual chat history compression**: Lets you compress chat history manually instead of waiting for automatic compression

### Statistics and costs

- **Detailed token statistics**: Tracks input, output, cache read, and cache write tokens separately, with per-player views and a server overview
- **Cost statistics**: Set model prices for each site and calculate costs from token usage, with support for CNY and USD
- **Charts and player rankings**: View player usage rankings, individual player details, and server-wide usage and cost trends over a selected time range

## Requirements

| Loader | Minecraft | Java | Touhou Little Maid |
| --- | --- | --- | --- |
| NeoForge | 1.21.1 | 21 | 1.5.3 |
| Forge | 1.20.1 | 17 | 1.5.3 |

Install the file that matches your Minecraft version and mod loader.

Cloth Config is an optional dependency that adds the Agent Tweaks configuration section to Touhou Little Maid's settings.

## Installation

1. Install the matching version of Touhou Little Maid and its required dependencies
2. Place the matching jar for this mod in the `mods` folder
3. Configure an available AI site and model in Touhou Little Maid

For single-player, install the mod normally. In multiplayer, only the server needs this mod, but installing it on clients is also recommended

| Server | Client | Behavior |
| --- | --- | --- |
| ✓ | ✓ | All features are available |
| ✓ | ✕ | The player can join normally. Server-side request enhancements and statistics remain active, but the player cannot see this mod's buttons, statistics screens, or reasoning display |
| ✕ | ✓ | The player cannot join; the client reports that the server is missing this mod |

## Usage

Open the maid's AI chat input screen while looking at her (usually by pressing T), then click the **🧩** button on the left to open Agent Tweaks settings.

### APIs and requests

#### Configure the site protocol

Open Touhou Little Maid's **LLM site editor** and click "Protocol Settings" to the right of the URL field:

- **Chat Completions**: Uses an OpenAI Chat Completions-compatible API
- **Responses**: Uses the OpenAI Responses API
- **Anthropic Messages**: Uses the Anthropic Messages API

There are two URL modes:

- **Base URL**: The mod appends the API path for the selected protocol
- **Exact endpoint**: Uses the complete request URL exactly as entered

The screen previews the final request URL for checking

#### Automatic retries and streaming fallback

Automatic retries are enabled by default:

- For **429, 500, 502, 503, and 504**, each request can be retried up to **2 additional times**
- If the site explicitly does not support streaming, the stream is interrupted, or streaming retries fail, the request is retried in non-streaming mode

**Retries and fallbacks send new requests to the site and may incur additional charges**

#### Automatic model switching

If a maid's assigned site is disabled or deleted, or the selected model becomes unavailable, the mod first switches to another available model on the same site, then to another site if needed, reducing the need to reconfigure each maid individually

### Thinking and conversations

#### Reasoning display and chat visibility

- **Show Thinking**: On by default. Only affects the bubbles you see
- **Keep my chats private**: When an administrator enables global chat visibility, check this option to keep your conversations with maids private
- **Server maid chats visible to everyone**: Off by default and adjustable only by administrators. When enabled, non-private player messages and the maids' final text replies are broadcast to other online players as gray system messages (just like normal player chat)

#### Adjust thinking effort and model thinking settings

- **Player controls**: Open the model dropdown in the AI chat input screen. Models with adjustable thinking effort configured by an administrator have a **🧠** button at the end of the row. Clicking it selects the model and opens the thinking effort slider
- **Supported thinking efforts**: `none`, `default`, `low`, `medium`, `high`, `xhigh`, `max`
- **Site configuration**: In the **LLM site editor**, click the thinking settings button on a model's row to open "Model Thinking Settings" and configure "Toggleable thinking mode" and "Supported thinking efforts"

#### Manually compress chat history

Open the maid's chat history screen and click **"Compress History"** above "Clear History Chat":

- Only the maid's owner can start compression
- Summarizes older conversations to reduce context length
- By default, the previous conversation's usage must reach the **8K-token threshold (adjustable by administrators)**, and there must be enough history to compress
- Another compression cannot be started while one is running; the summary and history refresh when it finishes

**Compression calls the model and consumes tokens**

### Statistics and costs

#### Token and cost statistics

Go to **Agent Tweaks settings → Token Stats** to open the statistics screen; administrator permission is required:

- **Ranking**: View usage by player, with different colors for the four token categories
- **Player**: View detailed usage, cache hit rate, and costs; switch players with the dropdown
- **Server**: View usage bar charts and cost trends for the selected time range

Usage is attributed to the **maid's owner**. Requests initiated by maids, such as self-talk and maid-to-maid chats, are also counted under their owner.

Viewing statistics and setting model prices requires **OP permission level 2** by default. Administrators can change this requirement

#### Set model prices

In the **LLM site editor**, click the **price button** on the corresponding model's row:

- Enter separate prices for input, output, cache read, and cache write tokens
- Prices are **per million tokens**
- CNY and USD are configured independently, with **no automatic exchange-rate conversion**
- Prices are saved separately for each site and model, so the same model can have different prices on different sites
- Prices must be entered manually and are not fetched automatically
- Historical costs are calculated using the current prices at query time; changing prices also changes the displayed historical costs

**Costs are for reference and estimation only; actual usage and charges are determined by the service provider**

### Global configuration

With Cloth Config installed, open the **AI features → Agent Tweaks** section in Touhou Little Maid's settings to adjust:

- **Manual Compress Threshold**: 8K tokens by default
- **Enable token statistics**: On by default
- **Stats view permission level**: OP level 2 by default
- **Count summary requests in stats**: On by default; includes usage from chat history compression summaries

`retry.enabled` can currently only be changed in `config/tlm_agent_tweaks-common.toml`; there is no in-game toggle

## Compatibility with other Mods

### [TLM Self-Talk](https://github.com/ximeng-y/TouhouLittleMaid-Self-Talk)

- When both are installed, Self-Talk's self-talk and maid-to-maid chat requests can also use this mod's protocol adaptation, request enhancements, and token statistics
- Versions supporting unified navigation can switch between the two independent settings pages; other versions retain separate entry buttons

### [TLM MIMO-TTS](https://github.com/ximeng-y/TouhouLittleMaid-MIMO-TTS)

Can be used alongside the MiMo TTS add-on

## License

MIT
