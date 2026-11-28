# 极享 Plus（CarbitPlus）

在 Android 手机上扮演 **CarLife 车机端（HU）**，把手机侧原厂车联（CarWith / CarLife 组件）已经编码好的画面，原样转推给机车仪表。

不解码、不重编码——这是它能跑在中低端手机上的根本原因。

## 链路

```
手机原厂车联（CarWith 等）
   │  CASTING_CARLIFE_USB_ADB 拉起 carlife 组件
   ▼
com.baidu.carlife.* 组件在本机监听 7240 / 8240 / 9240 / 9340
   │  我们作为 HU 连上 127.0.0.1，走 CarLife 协议握手
   ▼
拿到 H.264 裸流 ──原样──▶ 仪表 10920 / 10921（P2P 组，仪表当 GO）
```

关键点：7240/8240/9240 同一时刻只能有一个 HU 会话，所以 CarWith 与独立 CarLife App 不能并存。

## 目录

| 路径 | 内容 |
|---|---|
| `src/io/carbit/plus/FakeHu.java` | 假车机：监听、CarLife 握手、把流吐给 Rig |
| `src/io/carbit/plus/Rig.java` | 转推核心：帧队列、水位丢弃、向仪表拉帧 |
| `src/io/carbit/plus/P2p.java` | Wi-Fi Direct 组网、组主地址推断 |
| `src/io/carbit/plus/Mdns.java` | `_carbit._tcp` 服务发现 |
| `src/io/carbit/plus/OutputProfile.java` | 输出预设：尺寸 / 队列容量 / 水位 |
| `src/io/carbit/plus/VendorBootstrap.java` | 四家厂商探测（小米 / vivo / 荣耀 / OPPO）与引导 |
| `src/io/carbit/plus/ScreenTimeoutLease.java` | 投屏期间延长系统息屏超时，停止后还原 |
| `src/io/carbit/plus/Proto.java` | CarLife / 仪表侧协议常量 |
| `server.py` | 日志接收服务（`TOKEN` 走环境变量，默认无鉴权） |
| `无极机车投屏逆向报告.md` | 协议与二维码字段的逆向记录 |

## 不包含

这个工程只做「取流 → 转推」，范围之外的东西一律不进来：

- **没有自建地图 / 导航模块**。高德、百度那套是另一条独立产品线，与本工程无代码交集。
- 没有 MediaProjection 截屏编码（画面由原厂车联自己编好）
- 没有云端服务，日志上传只是可选的本机 HTTP 接收器

## 输出预设

H.264 的 P 帧依赖前帧，**中途抽帧会导致花屏断链**，所以这里不改帧率，只控制「接多少、留多久、丢哪一帧」：

| 预设 | 尺寸 | 队列 | 水位 |
|---|---|---|---|
| `voge-stable` | 1024×608 | 90 帧 | 满才滑出最旧 |
| `voge-balanced` | 1024×608 | 60 帧 | 75% 滑出 |
| `voge-lowlat` | 1024×608 | 40 帧 | 60% 滑出 |
| `compat-600` | 1024×600 | 90 帧 | 满才滑出 |

仪表一次停拉实测可达 715ms，20 帧（0.67s）的队列顶不住就会永久等 IDR。这是把容量拉到 90 的直接原因。

## 熄屏保活

投影期间手机锁屏会把整个进程挂起，socket 跟着掉。这一层做了两件事，都能在面板上看到状态：

- `KeepAliveService` 持 **WifiLock**（API 29+ 用 `WIFI_MODE_FULL_LOW_LATENCY`，失败退 `WIFI_MODE_FULL_HIGH_PERF`）+ `PARTIAL_WAKE_LOCK`
- 灭屏后每 5 秒打一条 **熄屏观测**：取流字节/帧数、队列与已推帧数、网卡与 IPv4、系统省电白名单是否生效

实测同一 Wi-Fi 下灭屏 56 秒不中断：CarWith 侧帧数 520 → 2175（≈29.5fps），已推 178 → 2166，全程无重连。注意系统省电策略仍可能单独掐掉，需把本应用加入「不受限制」白名单。

## 预编译包

`dist/CarbitPlus-9.3-plus-oss.apk`（`io.carbit.plus.oss` / vc 204），由本仓库源码编译。

包名与开发者自用的 `io.carbit.plus` 不同，**两者可以同时装在同一个手机上**，互不覆盖、互不影响。应用名显示为「极享 Plus OSS」。

注意：这份包的日志上传地址是占位值 `YOUR-NAS-HOST`，要用上传功能需自行改 `MainActivity.java` 里的 `DEF_URL` / `DEF_TOKEN` 后重编。

## 构建

无 Gradle，直接用 build-tools 手工打包。需要 JDK、`aapt2/d8/zipalign/apksigner`、`android.jar`、`zxing.jar`。

```bash
export JAVA_HOME=/path/to/jdk
export BUILD_TOOLS=/path/to/build-tools
export ANDROID_JAR=/path/to/android.jar
export ZXING_JAR=/path/to/zxing.jar
bash ./build.sh
```

首次构建会在工程根目录生成 `keystore.jks`（示例口令 `000000`，仅本地调试用）。**发布请换成自己的签名库**，否则高德等按签名校验的 Key 无法复用。

## 已知限制

- 只搬运视频流，不接管触控回传（仪表侧触控另走 `TouchBridgeService`）
- 帧率由仪表侧拉取节奏决定，App 端无法指定
- 原厂车联是否可用取决于厂商是否放行 ADB 通道，非本 App 可控
- 仪表二维码内的 SSID / 密码 / SN 在源码里是占位值，需按自己设备改 `Proto.java`

## 许可

仅供个人设备调试与研究，请遵守当地法规与车辆保修条款。
