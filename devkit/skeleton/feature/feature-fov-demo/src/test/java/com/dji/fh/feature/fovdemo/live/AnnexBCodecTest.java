// Copyright (c) 2026 SZ DJI Technology Co., Ltd.
// SPDX-License-Identifier: Apache-2.0

package com.dji.fh.feature.fovdemo.live;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AnnexBCodecTest {

    private static final byte[] H264 = {
            0, 0, 0, 1, 0x67, 0x42, 0, 0x1e,
            0, 0, 0, 1, 0x68, (byte) 0xce, 0x3c, (byte) 0x80,
            0, 0, 0, 1, 0x65, (byte) 0x88
    };

    private static final byte[] HEVC = {
            0, 0, 0, 1, 0x40, 0x01, 0x0c,
            0, 0, 0, 1, 0x42, 0x01, 0x01,
            0, 0, 0, 1, 0x44, 0x01, (byte) 0xc0
    };

    @Test
    void resolveCodec_shouldRespectExplicitHint() {
        assertThat(AnnexBCodec.resolveCodec("h264", HEVC)).isEqualTo(AnnexBCodec.Codec.H264);
        assertThat(AnnexBCodec.resolveCodec("hevc", H264)).isEqualTo(AnnexBCodec.Codec.HEVC);
    }

    @Test
    void detectAnnexBCodec_shouldDetectH264ParamSets() {
        assertThat(AnnexBCodec.detectAnnexBCodec(H264)).isEqualTo(AnnexBCodec.Codec.H264);
    }

    @Test
    void detectAnnexBCodec_shouldDetectHevcParamSets() {
        assertThat(AnnexBCodec.detectAnnexBCodec(HEVC)).isEqualTo(AnnexBCodec.Codec.HEVC);
    }

    @Test
    void hasBootstrapParamSets_shouldRequireVpsSpsPpsForHevc() {
        assertThat(AnnexBCodec.hasBootstrapParamSets(HEVC, AnnexBCodec.Codec.HEVC)).isTrue();
        assertThat(AnnexBCodec.hasBootstrapParamSets(H264, AnnexBCodec.Codec.HEVC)).isFalse();
    }

    @Test
    void hasRandomAccessNal_shouldDetectH264Idr() {
        assertThat(AnnexBCodec.hasRandomAccessNal(H264, AnnexBCodec.Codec.H264)).isTrue();
    }
}
