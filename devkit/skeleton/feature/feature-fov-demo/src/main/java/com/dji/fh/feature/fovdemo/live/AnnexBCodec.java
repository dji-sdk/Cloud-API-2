// Copyright (c) 2026 SZ DJI Technology Co., Ltd.
// SPDX-License-Identifier: Apache-2.0

package com.dji.fh.feature.fovdemo.live;

/**
 * Annex-B 码流解析工具。
 *
 * <p>用于在启动 ffmpeg 前判断输入编码（H264 / HEVC）、是否包含参数集、是否存在随机访问 NAL。
 *
 * @author DJI DevKit Team
 */
public final class AnnexBCodec {

    /** 支持的视频编码。 */
    public enum Codec { H264, HEVC }

    private AnnexBCodec() {
    }

    /** 配置强制编码，或从 Annex-B 首个可识别 NAL 推断；尚无法判断时返回 null。 */
    public static Codec resolveCodec(String formatHint, byte[] data) {
        String hint = formatHint == null ? "auto" : formatHint.trim().toLowerCase();
        if ("hevc".equals(hint) || "h265".equals(hint)) {
            return Codec.HEVC;
        }
        if ("h264".equals(hint) || "avc".equals(hint)) {
            return Codec.H264;
        }
        return detectAnnexBCodec(data);
    }

    /**
     * 扫描 Annex-B：出现 HEVC VPS/SPS/PPS → HEVC；否则出现 H264 SPS/PPS → H264。
     *
     * @param data Annex-B 数据
     * @return 识别到的编码，无法判断时返回 null
     */
    public static Codec detectAnnexBCodec(byte[] data) {
        boolean sawH264 = false;
        int pos = 0;
        while (true) {
            int sc = findStartCode(data, pos);
            if (sc < 0) {
                break;
            }
            int scLen = startCodeLength(data, sc);
            int nalPos = sc + scLen;
            if (nalPos >= data.length) {
                break;
            }
            int hevcType = (data[nalPos] >> 1) & 0x3F;
            int h264Type = data[nalPos] & 0x1F;
            if (hevcType == 32 || hevcType == 33 || hevcType == 34) {
                return Codec.HEVC;
            }
            if (h264Type == 7 || h264Type == 8) {
                sawH264 = true;
            }
            pos = nalPos + 1;
        }
        return sawH264 ? Codec.H264 : null;
    }

    /** H264：SPS+PPS；HEVC 转码：VPS+SPS+PPS 且 SDK 关键帧或 Annex-B IDR/CRA。 */
    public static boolean canStartFfmpeg(byte[] data, Codec codec, boolean sdkKeyFrame, boolean transcodeHevc) {
        if (!hasBootstrapParamSets(data, codec)) {
            return false;
        }
        if (codec == Codec.HEVC && transcodeHevc) {
            return sdkKeyFrame || hasRandomAccessNal(data, codec);
        }
        return true;
    }

    public static boolean hasRandomAccessNal(byte[] data, Codec codec) {
        int pos = 0;
        while (true) {
            int sc = findStartCode(data, pos);
            if (sc < 0) {
                break;
            }
            int scLen = startCodeLength(data, sc);
            int nalPos = sc + scLen;
            if (nalPos >= data.length) {
                break;
            }
            if (codec == Codec.HEVC) {
                int t = (data[nalPos] >> 1) & 0x3F;
                if (t == 19 || t == 20 || t == 21) {
                    return true;
                }
            } else {
                int t = data[nalPos] & 0x1F;
                if (t == 5) {
                    return true;
                }
            }
            pos = nalPos + 1;
        }
        return false;
    }

    public static boolean hasBootstrapParamSets(byte[] data, Codec codec) {
        boolean vps = false;
        boolean sps = false;
        boolean pps = false;
        int pos = 0;
        while (true) {
            int sc = findStartCode(data, pos);
            if (sc < 0) {
                break;
            }
            int scLen = startCodeLength(data, sc);
            int nalPos = sc + scLen;
            if (nalPos >= data.length) {
                break;
            }
            if (codec == Codec.HEVC) {
                int t = (data[nalPos] >> 1) & 0x3F;
                if (t == 32) {
                    vps = true;
                } else if (t == 33) {
                    sps = true;
                } else if (t == 34) {
                    pps = true;
                }
                if (vps && sps && pps) {
                    return true;
                }
            } else {
                int t = data[nalPos] & 0x1F;
                if (t == 7) {
                    sps = true;
                } else if (t == 8) {
                    pps = true;
                }
                if (sps && pps) {
                    return true;
                }
            }
            pos = nalPos + 1;
        }
        return false;
    }

    public static String summarizeAnnexBNals(byte[] data, Codec codec, int max) {
        StringBuilder sb = new StringBuilder();
        int pos = 0;
        int count = 0;
        while (count < max) {
            int sc = findStartCode(data, pos);
            if (sc < 0) {
                break;
            }
            int scLen = startCodeLength(data, sc);
            int nalPos = sc + scLen;
            if (nalPos >= data.length) {
                break;
            }
            int nalType = codec == Codec.HEVC
                    ? ((data[nalPos] >> 1) & 0x3F)
                    : (data[nalPos] & 0x1F);
            if (count > 0) {
                sb.append(',');
            }
            sb.append(nalType);
            count++;
            pos = nalPos + 1;
        }
        return sb.toString();
    }

    public static String hexPrefix(byte[] data, int n) {
        if (data == null) {
            return "";
        }
        int len = Math.min(n, data.length);
        StringBuilder sb = new StringBuilder(len * 2);
        for (int i = 0; i < len; i++) {
            sb.append(String.format("%02x", data[i] & 0xFF));
        }
        return sb.toString();
    }

    static int startCodeLength(byte[] data, int sc) {
        return (sc + 2 < data.length && data[sc + 2] == 1) ? 3 : 4;
    }

    static int findStartCode(byte[] data, int from) {
        for (int i = Math.max(0, from); i + 3 < data.length; i++) {
            if (data[i] != 0 || data[i + 1] != 0) {
                continue;
            }
            if (data[i + 2] == 1) {
                return i;
            }
            if (data[i + 2] == 0 && data[i + 3] == 1) {
                return i;
            }
        }
        return -1;
    }
}
