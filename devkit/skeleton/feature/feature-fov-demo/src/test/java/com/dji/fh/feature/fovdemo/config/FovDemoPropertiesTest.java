// Copyright (c) 2026 SZ DJI Technology Co., Ltd.
// SPDX-License-Identifier: Apache-2.0

package com.dji.fh.feature.fovdemo.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FovDemoPropertiesTest {

    @Test
    void liveProperties_shouldHaveSensibleDefaults() {
        FovDemoLiveProperties props = new FovDemoLiveProperties();
        assertThat(props.getInputFormat()).isEqualTo("auto");
        assertThat(props.isTranscodeToH264()).isTrue();
        assertThat(props.getFfmpegPath()).isEqualTo("ffmpeg");
    }

    @Test
    void controlProperties_shouldDefaultStickInterval() {
        FovDemoControlProperties props = new FovDemoControlProperties();
        assertThat(props.getStickDefaultIntervalMs()).isEqualTo(50);
    }
}
