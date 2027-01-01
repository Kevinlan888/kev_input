# Rime 预编译库与词库集成指南

KevInput 默认只构建 `arm64-v8a`（适配 Zinwa Q25 等现代 64 位 Android 设备），无需在 Windows 本地从源码编译 Boost / LevelDB / OpenCC / `librime`。

## 1. 一键自动拉取（推荐）

在项目根目录执行：

```powershell
powershell -ExecutionPolicy Bypass -File scripts\fetch_rime_deps.ps1
```

脚本会自动完成三件事：
1. 从 `osfans/trime` 最新 Release 中提取 `arm64-v8a` 独立预编译库 `librime_jni.so`（静态内置了 `librime`、`librime-lua`、`opencc`、`leveldb`、`boost`，仅依赖系统库 `libdl/liblog/libm/libc`，并导出标准 C API `rime_get_api`），放到 `app/src/main/jniLibs/arm64-v8a/`。
2. 从 `rime/librime` 下载 `rime_api.h` 到 `app/src/main/cpp/include/rime_api.h`。
3. 从 `iDvel/rime-ice` 拉取精简后的小鹤双拼（`double_pinyin_flypy`）与雾凇全拼（`rime_ice`）词库到 `app/src/main/assets/rime/`，并保留仓库内的 `default.custom.yaml`（禁用 Rime `ascii_composer` 快捷键）。

## 2. 手动放置规范（离线环境）

如果无法自动联网下载，可从 `osfans/trime` 的 `arm64-v8a` APK 解压 `lib/arm64-v8a/librime_jni.so`（或放入任何导出 `rime_get_api` 的独立 `librime.so`），放置到以下目录：

```text
app/src/main/
├── cpp/
│   └── include/
│       └── rime_api.h
├── jniLibs/
│   └── arm64-v8a/
│       └── librime_jni.so   # 或独立的 librime.so（CMake 会优先链接 librime.so，其次 librime_jni.so）
└── assets/
    └── rime/
        ├── default.custom.yaml
        ├── default.yaml
        ├── rime.lua
        ├── double_pinyin_flypy.schema.yaml
        ├── rime_ice.schema.yaml
        ├── rime_ice.dict.yaml
        ├── melt_eng.schema.yaml
        ├── melt_eng.dict.yaml
        ├── cn_dicts/
        ├── en_dicts/
        ├── opencc/
        └── lua/
```

## 3. 真机 `adb push` 热更新词库

App 首次启动会将 `assets/rime/` 解压到 `filesDir/rime/`（即 `/data/data/com.kevinput.ime/files/rime/`），并将 Rime 共享目录与用户目录均指向该可读写路径。

在 Debug 包上通过 `adb` 推送自定义词库或配置：

```bash
adb push my_dict.dict.yaml /data/local/tmp/my_dict.dict.yaml
adb shell run-as com.kevinput.ime cp /data/local/tmp/my_dict.dict.yaml files/rime/
```

推送完成后，打开手机上的 **KevInput 设置 → 输入方案与 Rime → 重新部署 Rime**，即可立即生效，无需重启 App 或重新安装 APK。
