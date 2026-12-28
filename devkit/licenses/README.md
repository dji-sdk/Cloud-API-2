# licenses/ — 第三方许可证文本目录

本目录随 devkit 外发包与 skeleton 交付包分发，提供 SDK 3.4.0 / PPE 运行时涉及的第三方许可证文本。

- `sdk-core/`：SDK 核心（JNI/JAR 内 THIRD_PARTY_LICENSES）与 PPE/WPMZ 的许可证声明（来源：paas-sdk 仓库 `platform/java/THIRD_PARTY_LICENSES/`、`third_party/*/LICENSE`、`third_party/ppe/LICENSE`）。
- `deps-ubuntu/`：PPE `deps/` 运行时依赖闭包对应的 Ubuntu 20.04 (focal) 软件包版权与许可证文件（`/usr/share/doc/<pkg>/copyright`）。
- `spdx/`：常用许可证的官方 SPDX 全文（来源：https://github.com/spdx/license-list-data）。

组件与许可证的对应关系见仓库根目录 `THIRD_PARTY_LICENSES.md` 与 `sbom/flight-hub-sdk-3.4.0.cdx.json`。
