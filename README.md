# StRCode

一款运行在 Android 设备上的本地 AI 助手客户端。配置好 OpenAI 兼容的模型接口后，即可进行对话、执行终端命令、管理文件与文档，并支持技能广场、人格广场、定时任务、数据管理等功能。

- 官网：https://strcode.stryinl.xyz
- 版本：11.27.0（versionCode 11270）
- 包名：`com.shuochen`
- 最低系统：Android 7.0（API 24）

## 源码结构

| 目录 | 说明 |
|---|---|
| `strcode_src/` | 主工程，Android Studio 可直接打开编译 |

主工程采用 Gradle 8.7 + Android Gradle Plugin 8.5，Java 源码位于 `strcode_src/app/src/main/java/com/shuochen/`。

## 编译

使用 Android Studio 打开 `strcode_src/` 直接编译，或在项目目录执行（需本机安装 Gradle 8.7）：

```bash
cd strcode_src
gradle assembleDebug
```

产物位于 `strcode_src/app/build/outputs/apk/debug/app-debug.apk`。debug 构建使用工程内的调试签名，可直接安装。

## 主要功能

- AI 对话：支持多轮会话、模型切换、图片生成、语音朗读、Markdown 渲染
- 终端：内置 rootfs 环境，可执行命令、安装软件包，工作区与本机 `StRCode/Workspace` 互通
- 工具调用：AI 可调用本地工具读写文件、生成 Word/Excel/PPT/CSV 等文档
- 广场：技能广场与人格广场，内容由服务端目录动态加载
- 管理：数据管理（缓存、聊天记录、文件清理）、定时任务、MCP 服务配置
- 平板适配：常驻侧栏 + 右侧内容区切换

## 许可与声明

本项目源码采用 [MIT License](LICENSE)。

项目使用的第三方开源组件及其许可见 [OPEN_SOURCE_NOTICES.md](OPEN_SOURCE_NOTICES.md)。

内置字体与品牌资源版权归原权利人所有，仅随本软件分发使用，未经许可不得单独提取、转售或再分发。
