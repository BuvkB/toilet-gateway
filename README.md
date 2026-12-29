# Toilet Bridge · 智能马桶蓝牙网关 APK

适用于京东京造「黑鲸 Ultra」等采用涂鸦（Tuya / ThingClips）蓝牙协议智能马桶的开源 **BLE → HTTP 网关** Android 应用。

它可以常驻运行在**闲置 Android 机顶盒（电视盒子）或旧手机**上，把马桶的蓝牙连接转换为局域网 HTTP 接口，并配套 Home Assistant 自定义集成与侧边栏 3D 控制界面，**完全不占用你的手机**，支持开机自启与断线自动重连。

- **纯 Java 实现**，无 C/C++ `.so` 库依赖，**32 位（armeabi-v7a）和 64 位（arm64-v8a）** Android 设备通用（最低 Android 6.0 / API 23）。
- **所有个人参数图形化配置**：开箱即用，**无需为了填密钥去修改代码或重新编译**。

> 当前版本：`v0.3.0`（`versionCode=3`）

## 界面预览（示例数据渲染）

| 网页参数配置页（`/settings`） | 内置实时控制台（`/`） |
|---|---|
| ![参数设置](docs/screenshots/web-settings.png) | ![实时控制台](docs/screenshots/web-console.png) |

## 项目三件套（相互独立、边界清晰）

| 组件 | 作用 | 仓库 |
|---|---|---|
| **Toilet Bridge APK（本仓库）** | 常驻 Android 盒子/手机，负责蓝牙连接、加解密与局域网 HTTP 服务（默认端口 `8765`） | 本仓库 |
| **HA 原生集成 `jzz_toilet`** | 在 HA「设备与服务」里提供 **47 个原生实体**和图形配置界面 | [jzz-toilet-integration](https://github.com/BuvkB/jzz-toilet-integration) |
| **侧边导航栏 3D 控制界面 `toilet-card`** | 挂在 HA 左侧导航栏「智能马桶」的独立 3D 视觉控制前端卡片 | [toilet-3d-panel](https://github.com/BuvkB/toilet-3d-panel) |

## 哪些东西放在编译期？哪些放在图形界面？

本项目遵循「**通用协议留在编译期，用户私有参数放在图形界面**」的原则：

### 放在编译期（通用、对所有同型号马桶一致的协议常量）
- BLE GATT 服务 `0x1910`、写特征 `0x2b11`、通知特征 `0x2b10`、涂鸦广播 UUID `0xa201`
- 蓝牙帧格式（seq/ack/code/len + CRC16）、AES-128-CBC 信封加密、20B MTU 分包与重组算法
- `DEVICE_INFO` → `PAIR` 配对握手流程（MD5 推导 `login_key` / `session_key`）
- 黑鲸 Ultra 型号的 DP 功能码与档位映射表（`DpTable.java`）

### 放在图形界面（每个用户、每台马桶/盒子都不一样）
在 APK 主界面（或浏览器访问 `http://<设备IP>:8765/settings`）即可直接修改并保存，**重启后自动保留**：

| 参数 | 默认值 | 说明 |
|---|---|---|
| `localKey` | 空 | 你家马桶的 16 位涂鸦密钥（**必填**，密码框显示，默认打码） |
| `deviceId` | 空 | 涂鸦设备 ID（**必填**） |
| `uuid` | 空（自动取 `deviceId`） | 配对报文中的 uuid 字段，大部分设备留空即可 |
| `targetMac` | 空（首次连上后自动记住） | 目标蓝牙 MAC，绑定后只连这台马桶，避免误连邻居同名设备 |
| `advName` | `TY` | 未指定 MAC 时的兜底广播名匹配 |
| `minRssi` | `-82` dBm | 自动搜索时的最低信号强度过滤 |
| `httpPort` | `8765` | 局域网 HTTP 服务端口（1024~65535） |
| `autoReconnect` / `reconnectDelaySec` | 开启 / `3` 秒 | 断线自动重连开关与重试间隔 |
| `autoBoot` | 开启 | 开机自启动（监听 `BOOT_COMPLETED`） |
| 附近蓝牙扫描 | — | **不掉线后台扫描**附近所有蓝牙设备，点选即可绑定 MAC |

**特别注意：APK 中不包含也不需要输入 Home Assistant Token。**
HA 与网关在同一局域网内直接通信，认证与连接参数统一在 **HA 集成插件的配置界面**中填写，职责清晰、更安全。

## 安装与首次配置（零编译使用）

### 1. 获取 APK
- 直接从仓库 [Releases](https://github.com/BuvkB/toilet-gateway/releases) 或 [GitHub Actions 构建产物（Artifacts）](https://github.com/BuvkB/toilet-gateway/actions) 下载 `toilet-bridge-x.x.x.apk`。
- 或使用你自己的 keystore 本地编译（见下文）。

### 2. 安装到 Android 机顶盒 / 手机
```bash
adb connect <盒子IP>:5555
adb install -r toilet-bridge-0.3.0.apk
```
如果是全新设备首次安装，**不要**与普通调试签名混装；同一台设备请始终使用同一份签名文件覆盖安装。

### 3. 图形界面配置
1. 在盒子桌面点击 **Toilet Bridge** 图标打开应用。
2. 首次打开会看到提示未配置，此时**HTTP 服务已经启动**。
3. 你可以直接在盒子的界面上填写 `localKey` 和 `deviceId`，也可以更省事地——**用同一局域网的电脑或手机浏览器打开 `http://<盒子IP>:8765/settings`**，在网页里填写。
4. 点击「**扫描附近蓝牙设备**」找到你家的马桶，点击「**绑定此设备**」（会自动填入 MAC 并保存重连）。
5. 当顶部状态条变成绿色 `READY` 即表示加密握手与配对成功，开始实时同步马桶 DP 数据。

> 关于如何获取马桶的 `localKey` 和 `deviceId`：只能从京东小家抓包获取，见下方「如何获取 localKey」。请只用于你自己的设备。

## 接入 Home Assistant

### 方式一（推荐）：安装原生自定义集成（47 个实体）
1. 将 [`jzz-toilet-integration`](https://github.com/BuvkB/jzz-toilet-integration) 中的 `custom_components/jzz_toilet` 复制到 HA 的 `/config/custom_components/jzz_toilet`（可通过 HACS 自定义仓库添加）。
2. 重启 Home Assistant。
3. 打开 **设置 → 设备与服务 → 添加集成**，搜索 **「京东京造智能马桶」**（域名 `jzz_toilet`）。
4. 在图形表单中输入**网关 IP**（即盒子的局域网 IP）和**端口**（默认 `8765`）。
5. 后续如果改了网关端口或换了盒子 IP，直接在集成的「**配置**」按钮里修改即可，保存时会自动测试连通性，无需删除重装。

### 方式二：使用侧边导航栏 3D 控制界面
安装上述集成后，再结合 [`toilet-3d-panel`](https://github.com/BuvkB/toilet-3d-panel) 部署 `toilet-card` 卡片，即可在 HA 左侧导航栏看到独立的「智能马桶」3D 控制页。

## HTTP API（供开发者或其他智能家居平台调用）

默认端口 `8765`：

| 路径 | 方法 | 说明 |
|---|---|---|
| `/` | GET | 内置实时网页控制台 |
| `/settings` | GET | **网页版图形配置页** |
| `/status` | GET | 网关状态、`paired`、`state`、全部实时 `dp` JSON |
| `/schema` | GET | DP 功能定义与枚举范围 |
| `/dp?name=<名称或code>&v=<值>` | GET | 下发控制指令（布尔传 `0/1`，枚举传档位索引或枚举字符串） |
| `/api/config` | GET / POST | 查询或修改运行参数（GET 默认将 `localKey` 打码为 `****`，POST 支持 JSON 或表单） |
| `/api/scan/start` / `/api/scan/results` | POST / GET | 触发不掉线周边蓝牙扫描 / 获取设备列表 |
| `/api/ble/reconnect` | POST | 立即断开并重新连接马桶 |
| `/scan` `/disconnect` `/handshake` | GET | 传统调试接口 |

> 安全提示：默认情况下网关面向受信任的家庭局域网开放 HTTP 接口，请不要把 `8765` 端口直接暴露到公网。

## 如何获取 `localKey`（简要指引）

先说清楚：这马桶在京东小家生态里，和涂鸦智能 App 没关系，配不进去。底层是京东魔改的涂鸦 ThingClips 协议，所以网上「涂鸦开发者平台拿 localKey」的教程对它没用，只能从京东小家抓包拿。实际方法：

1. 电脑装 mitmproxy（`pip install mitmproxy`），跑 `mitmdump -w mitm.flows` 开始抓。
2. 安卓手机和电脑连同一个 WiFi，手机开 USB 调试连电脑，用 adb 把手机代理指到电脑：`adb shell settings put global http_proxy <电脑IP>:8080`。再把 mitmproxy 的 CA 证书装到手机上（浏览器打开 mitm.it 下载安装，装成用户证书）。京东小家信任用户证书，HTTPS 能解开，不用 root。抓完记得清代理：`adb shell settings delete global http_proxy`。
3. 打开京东小家，先退出登录，再用京东快捷登录重新登进去，然后点进马桶的设备页。已登录状态下抓不到，要的东西在登录响应里。
4. `deviceId` 在 `jdsmart.house.getAllDevices` 接口响应里，马桶那条的 deviceId 字段。
5. `localKey` 在 `a1.tuyacn.com/api.json` 的加密响应里（result 字段 base64）。解密需要登录响应里的 ecode，再调用京东小家 APK 里 ThingClips 安全库的 `SecureNativeApi.getEncryptoKey(requestId, ecode)` 算密钥，AES 解开响应即得 localKey。这步最硬，可以把 flows 文件和京东小家 APK 丢给 AI 照这个思路解。
6. 两个值填入 APK 图形设置页即可，**切勿把包含你个人 `localKey` 的文件提交到公开仓库**。

## 自行本地编译（跨平台脚本）

环境要求：**JDK 17+**、**Android SDK Platform `android-33`**、**Build-Tools `34.0.0`**。

```bash
export ANDROID_HOME=/path/to/android-sdk   # 或在 local.properties 中写 sdk.dir=...
bash build.sh
# 编译产物自动按清单版本号命名：toilet-bridge-0.3.0.apk
```

`build.sh` 会自动完成：生成网页内嵌类与 `BuildConfig` → `aapt2` → `javac` → `d8` → `zipalign` → `apksigner` 签名验证。
如果没有指定签名文件，脚本会自动在本地生成一个 `toiletbridge.keystore`（默认密码 `changeit`，**该文件已被 `.gitignore` 忽略，不会进入版本库**）。

如果你希望首次启动时预填自己的值（仅限个人本地使用），可以在 gitignored 的 `local.properties` 中写入：
```properties
sdk.dir=/path/to/android-sdk
keystore.file=/path/to/your.keystore
keystore.password=你的签名库密码
keystore.key.alias=tb
keystore.key.password=你的私钥密码
# 可选：本地首次安装预填（公开仓库和云端构建默认全部为空）
default.localKey=你的localKey
default.deviceId=你的deviceId
default.uuid=
default.mac=
```

## 云端自动编译（GitHub Actions）

仓库内置了 `.github/workflows/build.yml`，推送到 GitHub 后**完全免费在 GitHub 云端 Linux Runner 上编译**（无需在本地安装任何 JDK / Android SDK）：
- 每次推送到 `main` 分支或手动点 Actions 页面的 **Run workflow**，云端会自动编译并在 **Actions → 对应运行记录 → Artifacts** 里提供 `toilet-bridge-apk` 安装包下载。
- 推送形如 `v0.3.0` 的 tag 时，会自动把编译好的 APK 发布到仓库的 **Releases** 页面。
- **云端构建不注入任何 `localKey` / 密码 / keystore**：生成的安装包所有个人参数为空，使用者装好后在图形界面填写自己的参数即可。

## 常见问题

**1. 状态一直卡在 `PAIR_FAIL` 或提示 PAIR 被拒绝？**
检查 `localKey` 是否 16 位字符、是否多复制了空格，以及 `deviceId` 是否与该 `localKey` 属于同一台马桶。

**2. 握手超时（`HS_FAIL`）？**
马桶 BLE 是**一对一独占连接**。如果手机上的京东小家 App 正在后台连着马桶，机顶盒会搜不到或握不上手。请先关闭手机上的京东小家 App 蓝牙连接，再点击「重新连接马桶」。

**3. 盒子重启后没有自动启动？**
确认「开机自启动」开关已开启。部分魔改固件限制了第三方应用的自启动权限或限制了后台启动，可在盒子的系统应用管理里给予「自启动 / 后台运行 / 忽略电池优化」权限。

**4. 编译出来的 APK 覆盖安装提示签名冲突？**
说明之前装的包签名不同。先备份好参数（记下来重新填很快），然后 `adb uninstall com.toiletbridge` 后重新安装新包。

## 免责声明

本项目为个人逆向与学习交流作品，与京东、京东京造、涂鸦智能无任何官方关联。协议常量与 DP 映射基于公开通信分析还原，仅用于 interoperability（互操作）目的。使用本项目造成的任何设备异常或财产损失由使用者自行承担。

## License

MIT License
