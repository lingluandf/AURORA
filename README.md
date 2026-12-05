# AURORA

> 按播放会话挂载的多段均衡叠加。为小米全系列与澎湃 OS 而做。

[![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0-blue.svg)](https://www.gnu.org/licenses/gpl-3.0)
[![Platform: Android 13+](https://img.shields.io/badge/Android-13%2B-green.svg)](https://developer.android.com)
[![Root: KernelSU / Magisk](https://img.shields.io/badge/Root-KernelSU%20%7C%20Magisk-orange.svg)](#安装)
[![Framework: LSPosed](https://img.shields.io/badge/Framework-LSPosed-9cf.svg)](#安装)

**官网与下载：[https://aurora.lingluandf.online](https://aurora.lingluandf.online)**

<!-- TODO: 在此处加入 App 主界面与均衡器曲线截图，例如 docs/screenshot-main.png -->

---

## 目录

- [AURORA 是什么](#aurora-是什么)
- [它和普通均衡器有什么不同](#它和普通均衡器有什么不同)
- [音频链路](#音频链路)
- [功能一览](#功能一览)
- [快速开始](#快速开始)
- [兼容性](#兼容性)
- [工作原理](#工作原理)
- [诊断与反馈](#诊断与反馈)
- [构建](#构建)
- [更新](#更新)
- [常见问题](#常见问题)
- [许可与致谢](#许可与致谢)
- [作者](#作者)

---

## AURORA 是什么

很多均衡器改的是全局混音。一旦系统开了空间音频、音频走了独立的输出线程，这些改动就完全失效——用户看到的是「我调了，但没变化」。

AURORA 换了个位置：它找到每一个**正在播放的音频会话**，逐个挂上去，在音轨末端叠加一条六段曲线。所以开不开空间音频都一样有效。

关掉开关，效果器立刻释放，声音回到出厂状态。不写 `/odm` 里的 Dolby 配置，不重启 `audioserver`，不替换任何系统文件。

## 它和普通均衡器有什么不同

| 对比项 | 全局混音均衡器 | AURORA |
| --- | --- | --- |
| 作用位置 | 全局混音 | 每个正在播放的音频会话，音轨末端 |
| 空间音频开启时 | 可能失效 | 同样有效 |
| 关闭后 | 可能残留效果 | 效果器立刻释放，声音回到出厂状态 |
| 系统文件 | 可能需要修改 | 不写 `/odm` Dolby 配置，不替换系统文件 |
| `audioserver` | 可能需要重启 | 不重启 |

## 音频链路

```
App 会话  ──▶  系统混音  ──▶  AURORA  ──▶  扬声器
 session        AudioFlinger   实时 EQ      最后一道还原
                                80 Hz – 10 kHz
```

六段取 80 / 200 / 500 / 1.5k / 4k / 10k Hz：低频管冲击和浑浊，中频管人声，高频管空气感。不再往两端堆段，是因为手机扬声器在极低频和极高频上给不出可信的还原，段数堆多了只是曲线好看。

### 为什么不是 Dolby DAP

这台设备的固件里，Dolby 的 `dap_hw`（UUID `9d4921da-8225-4f29-aefa-39537a04bcaa`）接受厂商参数、写入返回 `rc=0`、效果器在链上、框架里 `Enabled=y`——但音乐完全没变化。它是控制面，不处理 PCM。

真正作用在 PCM 上的是 `android.media.audiofx.DynamicsProcessing`，一个 AOSP 软件均衡器。AURORA 驱动的是它。

## 功能一览

| 功能 | 说明 |
| --- | --- |
| 逐会话挂载 | 系统一报告活跃会话就挂载，换歌不重建效果器 |
| 六段均衡 | 80 / 200 / 500 / 1.5k / 4k / 10k Hz，曲线按最大绝对值等比缩放到 ±12 dB |
| 九套预设 | 预设保留各自的倾斜形状，不做减均值归一化 |
| 声场宽度 | 左右声道在中高频错开，靠双耳声级差做宽；默认关闭 |
| 感知响度 | `LoudnessEnhancer`，抬听感不抬峰值；默认关闭 |
| 链路自检 | 启动时在 `system_server` 里探测音频链路，失败时在 App 里说明卡在哪一步 |
| 频点回退 | 频点被本机拒绝时自动回退到 250 Hz–6.3 kHz，App 里写明用的是哪套频点 |
| 诊断页 | 显示引擎实际下发到系统的增益，可放测试音自检 |
| 应用内更新 | 从 `https://lingluandf.online/aurora/latest.json` 读取版本信息；没有新版本时完全不打扰 |

## 快速开始

### 环境要求

| 要求 | 说明 |
| --- | --- |
| Root | KernelSU 或 Magisk |
| 框架 | LSPosed |
| 系统 | Android 13 及以上（`minSdk 33`） |
| 设备 | 小米全系列可用；其它品牌只要能装 LSPosed、把作用域勾到「系统框架」，同样可用 |

### 安装步骤

1. 设备已用 KernelSU 或 Magisk 取得 Root，并装好 LSPosed。
2. 安装 APK，先打开一次，让系统注册这个应用。
3. 在 LSPosed 里启用 AURORA，作用域勾选**系统**。
4. 重启设备，让模块进入 `system_server`。
5. 打开 App，开启「叠加调音」，播放任意音频。

> ⚠️ 第 3、4 步缺一不可。模块没生效时 App 会直接说「模块没有运行」，不会让你对着一个没反应的界面猜。

## 兼容性

**小米全系列可用。** 其它品牌只要能装 LSPosed、把作用域勾到「系统框架」，同样可用。

能不能出声取决于本机音频链路。模块启动时在 `system_server` 里探一遍：能不能拿到 `AudioManager`、有没有播放会话接口、`DynamicsProcessing` 能不能构造、全局效果器与输出设备有哪些。全通过才继续。失败分两种，不要混为一谈：

| 情况 | 表现 | 怎么办 |
| --- | --- | --- |
| **没有匹配的设备包** | 引擎照常运行，用默认六段曲线；频点被本机拒绝时自动回退到 250 Hz–6.3 kHz，App 里会写明用的是哪套频点 | 正常使用即可 |
| **链路不可用** | 例如拿不到播放会话、本机没有 `DynamicsProcessing`。此时引擎无法生效，App 会说明卡在哪一步（`stage` 编号） | 在「设置 → 关于 AURORA → 反馈问题」里带上链路档案提交 |

两种情况都可以在「设置 → 关于 AURORA → 反馈问题」里带上链路档案提交，适配时按这份档案对照。适配结果通过服务器下发，不需要重新安装 APK。

> ⚠️ **已知未验证**：只有开发机（小米 17 Pro，`pandora`，澎湃 OS 4 / Android 17）做过完整实测。其它机型「能装」和「已逐台验证」是两件事。

## 工作原理

- 通过 LSPosed 注入 `system_server`，Hook `com.android.server.audio.AudioService#systemReady()`。
- 所有音频调用都在私有的 `aurora-engine` 线程上执行。**绝不在 `system_server` 主线程上碰音频 HAL**——那会让 watchdog 杀掉系统进程，表现为 SystemUI 连环重启、壁纸变黑。
- 播放回调驱动：系统一报告活跃会话就挂载，回调按 60 ms 合并，另有 2 秒兜底扫描。
- 每个会话只建一次 `DynamicsProcessing`，之后只更新参数，不随换歌重建；会话结束后回收。
- 曲线按最大绝对值等比缩放到 ±12 dB，不做减均值归一化。减均值会把预设的倾斜形状抹平，九套预设听起来就都一样了。
- 除了六段曲线，还有两个不进曲线的参数：**声场宽度**（左右声道在中高频错开，靠双耳声级差做宽）和**感知响度**（`LoudnessEnhancer`，抬听感不抬峰值）。两者默认关闭。

## 诊断与反馈

- **诊断页**显示引擎实际下发到系统的增益，可以放一段测试音自检（听到一强一弱说明链路通）。
- **反馈**在设置页，可以附运行日志一起提交。日志默认开启，因为**没有日志的问题基本无法定位**。
- 每日反馈汇总在服务器端自动生成。

## 构建

```bash
cd aurora-lsp
bash build.sh          # 产物：out/AURORA-<versionName>.apk，版本号从 build.gradle.kts 读
```

需要：JDK 17、Gradle 9.3.1、Android SDK `platforms/android-37` 与 `build-tools/37.0.0`，compileSdk 37 / minSdk 33 / targetSdk 36。

## 更新

App 内可检查更新，客户端从 `https://lingluandf.online/aurora/latest.json` 读取版本信息。没有新版本时完全不打扰；选「以后再说」会记住该版本，同一版本不再提示。

## 常见问题

**调了均衡器，但声音没变化？**

先确认安装步骤的第 3、4 步都完成了：LSPosed 里已启用 AURORA、作用域勾选「系统」，并且已经重启过设备。模块没生效时 App 会直接提示「模块没有运行」。

**App 提示链路不可用 / 卡在某个 `stage`？**

说明本机音频链路不满足条件（例如拿不到播放会话、没有 `DynamicsProcessing`）。在「设置 → 关于 AURORA → 反馈问题」里带上链路档案提交。

**频点和我设的不一样？**

频点被本机拒绝时会自动回退到 250 Hz–6.3 kHz，App 里会写明当前用的是哪套频点。

**其它品牌手机能用吗？**

只要能装 LSPosed、把作用域勾到「系统框架」，同样可用。但只有小米 17 Pro（`pandora`，澎湃 OS 4 / Android 17）做过完整实测。

## 许可与致谢

本项目沿用 **GPL-3.0**。

- 界面组件移植自 [KernelSU](https://github.com/tiann/KernelSU)（GPL-3.0）
- 液态玻璃折射效果来自 [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)（Apache-2.0）

第三方组件详见 [docs/THIRD-PARTY.md](docs/THIRD-PARTY.md)。

## 作者

凌乱的风 · https://lingluandf.online
