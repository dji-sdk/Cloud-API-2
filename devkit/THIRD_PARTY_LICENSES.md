# THIRD_PARTY_LICENSES — 三方组件与再分发声明

本文件记录随本仓库分发的三方组件及其来源、版本、许可证状态与再分发义务，供接受方核对各厂商的再分发授权。

> **状态说明（2026-12-17，SDK 3.4.0）**：本清单按 `libs/amd64/flight-hub-sdk-3.4.0.jar` 与
> `libs/arm64/flight-hub-sdk-3.4.0.jar` 的实际 native 内容重新生成，并已与本地 paas-sdk 仓库的
> `third_party/ppe/LICENSE`、`platform/java/THIRD_PARTY_LICENSES/` 及 JAR 内二进制版本字符串交叉核对。
> SDK 3.1.5+ 已移除 Agora / VolcEngine / ByteRTC 等商业组件（CL-02 解除）。
>
> 配套机器可读清单：`sbom/flight-hub-sdk-3.4.0.cdx.json`（CycloneDX 1.5）。
> 对应许可证全文：`licenses/sdk-core/`、`licenses/deps-ubuntu/`、`licenses/spdx/`。
>
> 本文件为技术侧整理结果；正式对外声明前仍需法务按本清单完成最终确认（见文末待办）。

## 0. 分发对象与校验值

| 文件 | 架构 | SHA-256 |
|------|------|---------|
| `libs/amd64/flight-hub-sdk-3.4.0.jar` | Linux x86_64 / macOS arm64（另含 aarch64 公共库） | `fbd73d3d0b33b6043f776b5fe5d5a4be144d1b9d12dd785d53737b28aecdddb5` |
| `libs/arm64/flight-hub-sdk-3.4.0.jar` | Linux aarch64 | `e260efab5ebf63a6ecd34fd0b9352672827432d6db4e845cc4a4d40b883ad3c9` |

- 3.4.0 的 native 运行时由两部分组成：
  1. **核心库**：OpenSSL / libwebsockets / paho-mqtt-c 等（Linux 1.1.1f）及 DJI 专有库；
  2. **PPE 运行时依赖闭包**：`lib/linux-*/ppe/deps/` 下的大量共享库，随 `wpmz_convert` / `libPPAL.so` 的 WPMZ 转换能力分发。
- macOS arm64 目录（`lib/macosx-arm64/`）为本地开发构建产物（含 Homebrew OpenSSL 3.x），不属于官方 Linux 交付件。

## 一、SDK 3.4.0 分发的第三方组件

### 1.1 核心 native 组件

| 组件 | 版本 | 许可证 | 分发文件 | 说明 |
|------|------|--------|----------|------|
| OpenSSL | 1.1.1f | OpenSSL License + Original SSLeay License (dual) | `libcrypto.so.1.1`, `libssl.so.1.1` | Linux x86_64/aarch64 根目录及 ppe/deps 各一份；1.1.x 双许可，含 SSLeay 广告条款 |
| OpenSSL | 3.x (macOS arm64 本地开发构建) | Apache License 2.0 | `libcrypto.3.dylib`, `libssl.3.dylib` | macOS arm64 Homebrew 构建，非官方 Linux 交付件；官方交付为 Linux 1.1.1f |
| libwebsockets | 2.4.2 (SONAME 12) | LGPL-2.1 + warmcat static-linking/library exceptions | `libwebsockets.so.12`, `libwebsockets.12.dylib` | v2.4.2 为 LGPL-2.1（含 warmcat 例外），后续上游版本才改为 MIT |
| Eclipse Paho MQTT C | 1.3.14 | EPL 2.0 / EDL 1.0 (dual) | `libpaho-mqtt3as.so.1`, `libpaho-mqtt3as.1.dylib` | 异步 SSL 变体 libpaho-mqtt3as |
| octomap / octomath | 未标注（PPE 交付件） | BSD 3-Clause | `liboctomap.so`, `liboctomath.so` | 随 PPE 运行时交付；交付件未嵌入精确版本号 |

### 1.2 PPE `deps/` 运行时依赖闭包（间接依赖）

以下库位于 JAR 内 `lib/linux-x86_64/ppe/deps/` 与/或 `lib/linux-aarch64/ppe/deps/`，为 PPE 运行时动态链接依赖闭包；各库保留其上游许可证。版本号已按二进制内嵌字符串/构建路径与 Ubuntu 20.04 (focal) 对应软件包核对。

| 组件 | 版本 | 许可证 | 分发文件 | 说明 |
|------|------|--------|----------|------|
| Armadillo | 9.800.4 | Apache License 2.0 | `libarmadillo.so.9` |  |
| OpenCV | 4.3.0 | Apache License 2.0 | `libopencv_core.so`, `libopencv_core.so.4.3`, `libopencv_imgproc.so`, `libopencv_imgproc.so.4.3` | 仅 linux-x86_64；自定义构建（/home/user/workspace/opencv-4.3.0） |
| Xerces-C++ | 3.2.3 | Apache License 2.0 | `libxerces-c-3.2.so` |  |
| Brotli | 1.0.7 | MIT License | `libbrotlicommon.so.1`, `libbrotlidec.so.1` |  |
| cURL | 7.68.0 | curl License (MIT/X 衍生) | `libcurl-gnutls.so.4` | Ubuntu focal libcurl4（GnuTLS 变体） |
| Expat | 2.2.9 | MIT License | `libexpat.so.1` |  |
| libffi | 3.3 | MIT License | `libffi.so.7` |  |
| Fontconfig | 2.13.1 | MIT License (historical) | `libfontconfig.so.1` |  |
| FYBA | 4.1.1 | MIT License | `libfyba.so.0`, `libfygm.so.0`, `libfyut.so.0` | 上游 FYBA/FYGM/FYUT |
| GDAL | 3.0.4 | MIT/X License | `libgdal.so.26`, `libgdal.so.26.0.4` |  |
| giflib | 5.1.9 | MIT License | `libgif.so.7` |  |
| json-c | 0.13.1 | MIT License | `libjson-c.so.4` |  |
| Little CMS 2 | 2.9 | MIT License | `liblcms2.so.2` |  |
| nghttp2 | 1.40.0 | MIT License | `libnghttp2.so.14` |  |
| PROJ | 6.3.1 | MIT License | `libproj.so.15` |  |
| libpsl | 0.21.0 | MIT License | `libpsl.so.5` |  |
| libxml2 | 2.9.10 | MIT License | `libxml2.so.2` |  |
| libgeotiff | 1.5.1 | MIT / Public Domain | `libgeotiff.so.5` |  |
| MIT Kerberos | 1.17 | MIT License | `libgssapi_krb5.so.2`, `libk5crypto.so.3`, `libkrb5.so.3`, `libkrb5support.so.0` |  |
| com_err (e2fsprogs) | 1.45.5 | MIT License | `libcom_err.so.2` | Ubuntu focal libcom-err2；MIT Kerberos com_err 兼容实现 |
| CharLS | 2.0.0 | BSD 3-Clause | `libCharLS.so.2` |  |
| ARPACK-NG | 3.7.0 | BSD 3-Clause | `libarpack.so.2` |  |
| BLAS (reference) | 3.9.0 | BSD 3-Clause | `libblas.so.3` |  |
| libkml | 1.3.0 | BSD 3-Clause | `libkmlbase.so.1`, `libkmldom.so.1`, `libkmlengine.so.1` |  |
| LAPACK | 3.9.0 | BSD 3-Clause | `liblapack.so.3` |  |
| NetCDF | 4.7.3 | BSD 3-Clause | `libnetcdf.so.15` |  |
| p11-kit | 0.23.20 | BSD 3-Clause | `libp11-kit.so.0` |  |
| PCRE | 8.39 | BSD 3-Clause | `libpcre.so.3` |  |
| SuperLU | 5.2.1 | BSD 3-Clause | `libsuperlu.so.5` |  |
| uriparser | 0.9.3 | BSD 3-Clause | `liburiparser.so.1` |  |
| util-linux (libuuid) | 2.34 | BSD 3-Clause | `libuuid.so.1` |  |
| libwebp (WebP) | 0.6.1 | BSD 3-Clause | `libwebp.so.6` |  |
| Zstandard | 1.4.4 | BSD 3-Clause | `libzstd.so.1` |  |
| Heimdal Kerberos | 7.7.0 | BSD 3-Clause | `libasn1.so.8`, `libgssapi.so.3`, `libhcrypto.so.4`, `libheimbase.so.1`, `libheimntlm.so.0`, `libhx509.so.5`, `libkrb5.so.26`, `libroken.so.18`, `libwind.so.0` |  |
| HDF4 | 4.2.14 | HDF4 (BSD-style, HDF Group) | `libdfalt.so.0`, `libmfhdfalt.so.0` |  |
| HDF5 | 1.10.4 | HDF5 (BSD-style, HDF Group) | `libhdf5_serial.so.103`, `libhdf5_serial_hl.so.100` |  |
| libaec | 1.0.4 | BSD 2-Clause | `libaec.so.0`, `libsz.so.2` |  |
| OpenJPEG | 2.3.1 | BSD 2-Clause | `libopenjp2.so.7` |  |
| zlib | 1.2.11 | zlib License | `libz.so.1` |  |
| minizip | 1.1 | zlib License | `libminizip.so.1` |  |
| libpng | 1.6.37 | libpng License | `libpng16.so.16` |  |
| NSPR | 4.25 | Mozilla Public License 2.0 | `libnspr4.so`, `libplc4.so`, `libplds4.so` |  |
| NSS | 3.49.1 | Mozilla Public License 2.0 | `libnss3.so`, `libnssutil3.so`, `libsmime3.so` |  |
| GEOS | 3.8.0 | LGPL-2.1+ | `libgeos-3.8.0.so`, `libgeos_c.so.1` |  |
| libxcrypt | 4.4.10 | LGPL-2.1+ | `libcrypt.so.1` | 仅 linux-aarch64 |
| OPeNDAP libdap | 3.20.5 | LGPL-2.1 | `libdap.so.25`, `libdapclient.so.6` |  |
| GnuTLS | 3.6.13 | LGPL-2.1+ | `libgnutls.so.30` |  |
| keyutils | 1.6 | LGPL-2.1+ | `libkeyutils.so.1` |  |
| GNU Libtool (libltdl) | 2.4.6 | LGPL-2.1+ | `libltdl.so.7` |  |
| unixODBC | 2.3.6 | LGPL-2.1+ | `libodbc.so.2`, `libodbcinst.so.2` |  |
| librtmp | 2.4+20151223.gitfa8646d.1 | LGPL-2.1+ | `librtmp.so.1` |  |
| libssh | 0.9.3 | LGPL-2.1+ | `libssh.so.4` |  |
| GNU Libtasn1 | 4.16.0 | LGPL-2.1+ | `libtasn1.so.6` |  |
| GCC libquadmath | 10.x | LGPL-2.1+ (GCC Runtime Library Exception) | `libquadmath.so.0` | 仅 linux-x86_64；GCC 10 运行时 |
| GCC libgfortran | 10.x | GPL-3.0+ with GCC Runtime Library Exception | `libgfortran.so.5` | GCC 10 运行时 |
| GMP | 6.2.0 | LGPL-3.0+ / GPL-2.0+ (dual) | `libgmp.so.10` |  |
| Nettle | 3.5.1 | LGPL-2.1+ | `libnettle.so.7`, `libhogweed.so.5` |  |
| GNU Libidn2 | 2.2.0 | LGPL-3.0+ / GPL-2.0+ (dual) | `libidn2.so.0` |  |
| GNU libunistring | 0.9.10 | LGPL-3.0+ / GPL-2.0+ (dual) | `libunistring.so.2` |  |
| JBIG-KIT | 2.1 | GPL-2.0+ | `libjbig.so.0` |  |
| Poppler | 0.86.1 | GPL-2.0-only | `libpoppler.so.97` | 核心库 libpoppler.so.X 为 GPL v2 only |
| MySQL Client Library | 8.0.35 | GPL-2.0 + MySQL FOSS License Exception | `libmysqlclient.so.21` | FOSS Exception 适用于特定开源许可证程序 |
| FreeXL | 1.0.5 | MPL-1.1 / LGPL-2.1+ / GPL-2.0+ (tri-license) | `libfreexl.so.1` | 本 SDK 按 MPL-1.1 条款使用 |
| SpatiaLite | 4.3.0a | MPL-1.1 / LGPL-2.1+ / GPL-2.0+ (tri-license) | `libspatialite.so.7` | 本 SDK 按 MPL-1.1 条款使用 |
| EPSILON | 0.9.2 | GPL-3.0+ / LGPL-3.0+ (dual) | `libepsilon.so.1` | 本 SDK 按 LGPL-3.0+ 条款使用 |
| FreeType | 2.10.1 | FreeType License (FTL) / GPL-2.0+ (dual) | `libfreetype.so.6` | 本 SDK 按 FTL 使用 |
| OpenLDAP | 2.4.49 | OpenLDAP Public License 2.8 | `liblber-2.4.so.2`, `libldap_r-2.4.so.2` |  |
| ICU | 66.1 | ICU License (Unicode License) | `libicudata.so.66`, `libicuuc.so.66` |  |
| libjpeg-turbo | 2.0.3 | IJG License (libjpeg-turbo) | `libjpeg.so.8` |  |
| libtiff | 4.1.0 | libtiff License (BSD-like) | `libtiff.so.5` |  |
| bzip2 | 1.0.8 | bzip2 License (BSD-like) | `libbz2.so.1.0` |  |
| PostgreSQL (libpq) | 12.17 | PostgreSQL License (MIT-like) | `libpq.so.5` |  |
| Cyrus SASL | 2.1.27 | CMU BSD-4-Clause | `libsasl2.so.2` | 第 4 条款要求致谢 Carnegie Mellon University |
| CFITSIO | 3.470 | NASA/GSFC permissive (CFITSIO) | `libcfitsio.so.8` |  |
| Qhull | 7.2.0 (2015.2) | Qhull License (custom permissive) | `libqhull.so.7` |  |
| OGDI | 4.1.0 | OGDI permissive / MIT-like | `libogdi.so.4.1` |  |
| XZ Utils (liblzma) | 5.2.4 | Public Domain (core) / LGPL-2.1+ | `liblzma.so.5` |  |
| SQLite | 3.31.1 | Public Domain | `libsqlite3.so.0` |  |

> 平台差异：`libopencv_core.so.4.3` / `libopencv_imgproc.so.4.3`、`libgdal.so.26.0.4`、
> `libquadmath.so.0` 仅存在于 linux-x86_64；`libcrypt.so.1`（libxcrypt）仅存在于 linux-aarch64。

### 1.3 静态编入 JNI / PPE 的开源组件

| 组件 | 版本 | 许可证 | 编入位置 | 说明 |
|------|------|--------|----------|------|
| libwebrtc | branch-heads/6477 | BSD 3-Clause | libflighthubsdk_jni.so | 静态编入 libflighthubsdk_jni.so |
| aws-cpp-sdk-s3 | 1.11.642 | Apache License 2.0 | libflighthubsdk_jni.so | 静态编入 libflighthubsdk_jni.so |
| libcurl | 8.15.0-DEV | curl License (MIT/X 衍生) | libflighthubsdk_jni.so | 静态编入 libflighthubsdk_jni.so；与 ppe/deps 的 Ubuntu libcurl 7.68.0 为不同副本 |
| plog | 1.1.11 | MIT License | libflighthubsdk_jni.so | header-only 日志库，静态编入 libflighthubsdk_jni.so |
| AIGCJson | 1.0.2 | MIT License | libflighthubsdk_jni.so | 静态编入 libflighthubsdk_jni.so |
| RapidJSON | 1.1.0 | MIT License | libflighthubsdk_jni.so | 随 AIGCJson 头文件使用，静态编入 libflighthubsdk_jni.so / WPMZ |
| json11 | 未标注 | MIT License | libflighthubsdk_jni.so | 静态编入 libflighthubsdk_jni.so / WPMZ |
| PoissonRecon | 未标注 | BSD 3-Clause | libPPAL.so / libwpmz_core.so / wpmz_convert | [PPE] 静态编入 libPPAL.so |
| happly | v2 | MIT License | libPPAL.so / libwpmz_core.so / wpmz_convert | [PPE] 静态编入 libPPAL.so |
| json11 | 未标注 | MIT License | libPPAL.so / libwpmz_core.so / wpmz_convert | [共用] 静态编入 libPPAL.so / libwpmz_core.so |
| djiprotobuf (Protocol Buffers 派生) | 未标注 | BSD 3-Clause | libPPAL.so / libwpmz_core.so / wpmz_convert | [共用] DJI 定制命名空间 dji::protobuf；仅 Android dji_wpmz_converter 使用 .pb.cc 运行时 |
| Expat | 2.6.2 | MIT License | libPPAL.so / libwpmz_core.so / wpmz_convert | [WPMZ] 静态编入 libwpmz_core.so / wpmz_convert |
| Google libkml (裁剪版) | 1.3.x | BSD 3-Clause | libPPAL.so / libwpmz_core.so / wpmz_convert | [WPMZ] 裁剪版，静态编入 libwpmz_core.so / wpmz_convert |
| zlib (WPMZ 内置) | 1.2.3.1 | zlib License | libPPAL.so / libwpmz_core.so / wpmz_convert | [WPMZ] statically embedded in KML/base |
| Minizip (WPMZ 内置) | 1.01e | zlib License | libPPAL.so / libwpmz_core.so / wpmz_convert | [WPMZ] statically embedded (KMZ zip) |
| uriparser (WPMZ 内置) | 0.7.5 | BSD 3-Clause | libPPAL.so / libwpmz_core.so / wpmz_convert | [WPMZ] 静态编入 libwpmz_core.so / wpmz_convert |
| Boost (header-only subset) | 1.70.0 | Boost Software License 1.0 | libPPAL.so / libwpmz_core.so / wpmz_convert | [WPMZ] header-only 子集，静态编入 |
| RapidJSON (WPMZ 内置) | 1.1.0 | MIT License | libPPAL.so / libwpmz_core.so / wpmz_convert | [WPMZ] 静态编入 libwpmz_core.so / wpmz_convert |
| Eigen | 3.3.9 | Mozilla Public License 2.0 | libPPAL.so / libwpmz_core.so / wpmz_convert | [WPMZ] 条件编译（-DUSE_FSTRAJ=ON）时静态编入 libwpmz_core.so |
| miniz | 3.0.0 | Public Domain / Unlicense | libPPAL.so / libwpmz_core.so / wpmz_convert | [PPE] 源码静态编入 libPPAL.so / libwpmz_core.so |

> `Catch2 2.13.10` 仅用于构建期测试，不进入分发产物，故不列入上表。

### 1.4 DJI 专有组件

| 文件 | 说明 |
|------|------|
| `libflighthubsdk_jni.so` / `libflighthubsdk_jni.dylib` | SDK JNI 桥接层（含静态编入的开源组件，见上文） |
| `libdrtc_device_sdk.so` | DJI DRTC device SDK |
| `libdrpc.so` | DJI DRTC RPC |
| `libPPAL.so` | DJI PPE 航线路径算法库 |
| `libwpmz_core.so` | DJI WPMZ 航线解析/转换/打包库 |
| `wpmz_convert` | DJI WPMZ 转换 CLI |

> DJI 专有组件随 SDK 授权使用，再分发无需第三方授权。其中 `libflighthubsdk_jni.so`、
> `libPPAL.so`、`libwpmz_core.so` / `wpmz_convert` 静态编入了上表中的开源代码，主要采用
> MIT / BSD / BSL / zlib / Apache-2.0 等宽松许可，以及 MPL-2.0 弱 copyleft（修改相关源文件
> 需按 MPL-2.0 第 3.2 条提供修改源码），具体要求见下文合规提示。

### 1.5 已移除组件（SDK 3.1.5+ 不再包含）

- Agora RTC SDK (`libagora_rtc_sdk.so`)
- VolcEngine RTC / ByteRTC (`libVolcEngineRTC.*`, `libbytertc_*`)
- ByteEffect (`libeffect.*`)
- ByteNN (`libbytenn`)
- ByteVC0 (`libbytevc0`)
- FDK-AAC (`libagora-fdkaac.so`, `libbytertc_fdk-aac_extension.*`)

## 二、许可证合规义务与风险提示

1. **动态链接（LGPL / GPL）**：`deps/` 中 LGPL/GPL 许可库均以动态链接方式使用；终端用户可通过替换对应 `.so` 文件行使链接自由。对于要求源码可得的组件（LGPL / GPL / MPL），分发者需保留上游源码获取途径，或按许可证要求提供对应版本源代码。
2. **GPL 组件风险**：`libjbig.so.0`（GPL-2.0+）、`libpoppler.so.97`（GPL-2.0-only）、`libmysqlclient.so.21`（GPL-2.0，含 MySQL FOSS License Exception）以动态链接方式使用。GPL 的动态链接是否构成衍生作品存在法律争议，**对外发布前请法务确认策略**。
3. **GPL-3.0+ with GCC Runtime Library Exception**：`libgfortran.so.5` 适用 GCC Runtime Library Exception，允许与非 GPL 程序链接。
4. **MPL-2.0 静态编入（Eigen）**：`libwpmz_core.so` 在 `-DUSE_FSTRAJ=ON` 条件下静态编入 Eigen 3.3.9（MPL-2.0）。MPL-2.0 允许与专有代码混合编译，但若修改 Eigen 源文件需按 MPL-2.0 第 3.2 条提供修改后的源码；NSS / NSPR 同样为 MPL-2.0。
5. **OpenSSL 1.1.x 特殊条款**：OpenSSL/SSLeay 双许可含广告条款，宣传材料提及加密功能时应包含致谢 `"This product includes software developed by the OpenSSL Project for use in the OpenSSL Toolkit. (http://www.openssl.org/)"`；macOS arm64 本地构建使用 OpenSSL 3.x（Apache-2.0）。
6. **libwebsockets**：分发版本为 v2.4.2（SONAME 12），适用 LGPL-2.1 + warmcat 静态链接/文档例外条款（后续上游版本才改为 MIT；本包并非 MIT）。
7. **Cyrus SASL（BSD-4-Clause）**：第 4 条款要求包含致谢 `"This product includes software developed by Computing Services at Carnegie Mellon University (http://www.cmu.edu/computing/)."`。
8. **MySQL FOSS License Exception**：`libmysqlclient.so.21` 为 GPL-2.0，但提供 FOSS License Exception，适用于特定开源许可证下的链接使用；详见 https://www.mysql.com/about/legal/licensing/foss-exception/ 。
9. **双/多许可组件的选用**：本 SDK 按以下分支使用：FreeXL / SpatiaLite → MPL-1.1；EPSILON → LGPL-3.0+；FreeType → FTL；zlib / libpng / libtiff / bzip2 / PostgreSQL / OpenLDAP / ICU / CFITSIO / Qhull / OGDI 按各自上游宽松许可使用。
10. **macOS arm64 本地构建**：`libcrypto.3.dylib` / `libssl.3.dylib` 来自 Homebrew OpenSSL 3.x（Apache-2.0），`libpaho-mqtt3as.1.dylib` / `libwebsockets.12.dylib` 为本地构建产物，不作为官方 Linux 交付件；对外交付以 Linux 构建为准。

## 三、许可证文本位置

| 目录 | 内容 |
|------|------|
| `licenses/sdk-core/` | JAR 内 `THIRD_PARTY_LICENSES`、paas-sdk `platform/java/THIRD_PARTY_LICENSES/` 及 AIGCJson / RapidJSON / json11 / PPE-WPMZ 许可证声明 |
| `licenses/deps-ubuntu/` | PPE `deps/` 对应的 Ubuntu 20.04 (focal) 软件包 `copyright` 文件（含完整许可证文本与版权声明） |
| `licenses/spdx/` | 常用许可证官方 SPDX 全文 |

## 四、随 skeleton/ 分发的第三方运行时

| 组件 | 来源 | 许可证 | 说明 |
|------|------|--------|------|
| Wibu CodeMeter Runtime (`codemeter-lite_*.deb`) | Wibu Systems 官方发布包 | 专有 EULA | 仅私有化构建使用，见 `skeleton/packages/x86/NOTICE` |

> **注意**：CodeMeter .deb 未随 git 仓库分发（已加入 `.gitignore`），集成商需从 Wibu 官方或 DJI 安装包单独获取。

## 五、构建产物（MCP / skeleton BFF）依赖

构建产物依赖的标准开源组件（Spring Boot、Spring AI、Project Reactor、Jackson、Netty、Checkstyle、JaCoCo 等）在各自 POM 声明中遵循原始许可证，不在此赘述。

---

## 待办（发布前必须完成）

- [x] 向 Agora / 字节跳动（VolcEngine、ByteEffect）逐项取得再分发授权 — **不再需要（SDK 3.1.5+ 已移除）**
- [x] 确认 FDK-AAC 扩展的再分发条款 — **不再需要（SDK 3.1.5+ 已移除）**
- [x] 确认 libwebsockets MIT 许可证合规 — **2026-09-28 已更正为 LGPL-2.1 + warmcat 例外（v2.4.2）**
- [x] 按 SDK 3.4.0 JAR 实际 native 库生成完整组件清单（含版本、许可证、再分发义务）— **2026-12-17 完成**
- [x] 新增 CycloneDX SBOM（`sbom/flight-hub-sdk-3.4.0.cdx.json`）与许可证文本目录（`licenses/`）— **2026-12-17 完成**
- [ ] 法务对 3.4.0 清单（尤其 GPL/LGPL/MPL 组件）最终确认
- [ ] 核实完成后，将本文件标记为最终版

## 更新记录

- 2026-08-21：初始骨架创建（CL-02 开放项），商业组件再分发授权待业务/法务核实。
- 2026-08-31：按 SDK 3.1.6 JAR 内实际内容重写。移除已从 SDK 删除的商业组件，更新为 OpenSSL/libwebsockets/paho-mqtt 等实际包含的开源组件。
- 2026-09-28：按 SDK 3.3.5 JAR 内实际内容更新。新增 libwebrtc（BSD 3-clause）静态链接组件，补全 aws-cpp-sdk-s3（1.11.642）/libcurl（8.15.0-DEV）版本号；更正 libwebsockets 许可证标注为 LGPL-2.1 + warmcat 例外（v2.4.2）。
- 2026-12-17：按 SDK 3.4.0 JAR 实际内容重写。补齐 PPE `deps/` 运行时依赖闭包（GDAL / PROJ / GEOS / SpatiaLite / SQLite3 / HDF5 / NetCDF / OpenJPEG / Poppler / Xerces-C / CharLS / CFITSIO / Armadillo / LAPACK/BLAS / ICU / NSS/NSPR / OpenCV / octomap 等）与静态编入组件（PoissonRecon / happly / libkml / Boost / Eigen 等）的版本、许可证与再分发义务；新增 CycloneDX SBOM 与 `licenses/` 目录。
