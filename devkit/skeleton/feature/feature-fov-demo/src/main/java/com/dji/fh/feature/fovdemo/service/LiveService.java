// Copyright (c) 2026 SZ DJI Technology Co., Ltd.
// SPDX-License-Identifier: Apache-2.0

package com.dji.fh.feature.fovdemo.service;

import com.dji.fh.feature.fovdemo.config.FovDemoLiveProperties;
import com.dji.fh.feature.fovdemo.config.FovDemoOryxProperties;
import com.dji.fh.feature.fovdemo.live.AnnexBCodec;
import com.dji.fh.feature.fovdemo.live.FFmpegPipeStreamer;
import com.dji.fh.feature.fovdemo.model.DeviceContext;
import com.dji.fh.feature.fovdemo.model.StreamUrlResponse;
import com.dji.flighthubsdk.bean.FlightHubError;
import com.dji.flighthubsdk.bean.LiveInfo;
import com.dji.flighthubsdk.core.Drone;
import com.dji.flighthubsdk.core.LiveModule;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 直播：SDK 拉流 → Annex-B（H264 或 HEVC）经 FFmpeg WHIP 推送到 Oryx → 前端 WHEP 播放。
 * <p>
 * 编码按码流自动识别（也可配置强制 h264/hevc）；HEVC 可选转 H264 再推 WHIP。
 * {@link DeviceContext#getLiveModule()} 在 startLive 后创建，供 SEI 订阅与 stopLive 释放。
 */
@Service
public class LiveService {

    private static final Logger log = LoggerFactory.getLogger(LiveService.class);


    private final FovDemoOryxProperties oryxProperties;
    private final FovDemoLiveProperties liveProperties;
    private final PayloadService payloadService;
    private final SeiSubscriptionService seiSubscriptionService;

    public LiveService(FovDemoOryxProperties oryxProperties, FovDemoLiveProperties liveProperties, PayloadService payloadService,
                       SeiSubscriptionService seiSubscriptionService) {
        this.oryxProperties = oryxProperties;
        this.liveProperties = liveProperties;
        this.payloadService = payloadService;
        this.seiSubscriptionService = seiSubscriptionService;
    }

    public void startLive(DeviceContext ctx) {
        Drone drone = ctx.getDrone();
        if (drone == null) {
            throw new IllegalStateException("drone not set");
        }
        if (ctx.getLiveModule() != null) {
            throw new IllegalStateException("live already started");
        }
        payloadService.requireConfigured(ctx);

        LiveInfo liveInfo = ctx.getSelectedLiveInfo();
        String streamKey = "demo_" + ctx.getGatewaySn();

        log.info("Starting drone live gateway={} drone={} payload={} videoId={}",
                ctx.getGatewaySn(), ctx.getDroneSn(), liveInfo.getPayloadIndex(), liveInfo.getVideoId());

        LiveModule liveModule = drone.getLiveStream(liveInfo);
        ctx.setLiveModule(liveModule);

        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicReference<FlightHubError> startError = new AtomicReference<>();
        liveModule.start(error -> {
            startError.set(error);
            startLatch.countDown();
        });

        try {
            if (!startLatch.await(20, TimeUnit.SECONDS)) {
                throw new IllegalStateException("live start timeout");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("live start interrupted", e);
        }
        if (startError.get() == null || !startError.get().isSuccess()) {
            ctx.setLiveModule(null);
            throw new IllegalStateException("live start failed: " + startError.get());
        }

        // 等参数集 AU 再启 FFmpeg；HEVC 转 H264 时还需 IDR/关键帧，避免从 P 帧中间解码
        FFmpegPipeStreamer streamer = new FFmpegPipeStreamer(liveProperties.getFfmpegPath());
        String whipUrl = buildWhipUrl(streamKey);
        String formatHint = liveProperties.getInputFormat();
        boolean transcodeHevc = liveProperties.isTranscodeToH264();
        ctx.setStreamer(streamer);

        AtomicLong frameCount = new AtomicLong();
        AtomicReference<Boolean> ffmpegStarted = new AtomicReference<>(false);
        AtomicInteger ffmpegStartFailures = new AtomicInteger(0);
        AtomicLong nextStartAttemptAt = new AtomicLong(0);
        Object startLock = new Object();
        int streamListenId = liveModule.subscribeLiveStream((data, frameInfo) -> {
            if (data == null || data.length == 0) {
                return;
            }
            synchronized (startLock) {
                if (Boolean.TRUE.equals(ffmpegStarted.get())) {
                    if (!streamer.isRunning()) {
                        return;
                    }
                    long n = frameCount.incrementAndGet();
                    if (n == 1 || n % 100 == 0) {
                        boolean key = frameInfo != null && frameInfo.isKeyFrame();
                        log.info("live frame #{} bytes={} key={}", n, data.length, key);
                    }
                    streamer.pushFrame(data);
                    return;
                }
                boolean keyFrame = frameInfo != null && frameInfo.isKeyFrame();
                AnnexBCodec.Codec codec = AnnexBCodec.resolveCodec(formatHint, data);
                if (codec == null) {
                    long dropped = frameCount.incrementAndGet();
                    if (dropped == 1 || dropped % 50 == 0) {
                        log.info("waiting bootstrap dropped={} hint={} sdkKey={} headHex={}",
                                dropped, formatHint, keyFrame, AnnexBCodec.hexPrefix(data, 24));
                    }
                    return;
                }
                String ffmpegFormat = codec == AnnexBCodec.Codec.HEVC ? "hevc" : "h264";
                boolean doTranscode = codec == AnnexBCodec.Codec.HEVC && transcodeHevc;
                if (!AnnexBCodec.canStartFfmpeg(data, codec, keyFrame, doTranscode)) {
                    long dropped = frameCount.incrementAndGet();
                    if (dropped == 1 || dropped % 50 == 0) {
                        log.info("waiting bootstrap dropped={} hint={} codec={} transcode={} sdkKey={} nals={}",
                                dropped, formatHint, codec, doTranscode, keyFrame,
                                AnnexBCodec.summarizeAnnexBNals(data, codec, 8));
                    }
                    return;
                }
                if (System.currentTimeMillis() < nextStartAttemptAt.get()) {
                    return;
                }
                try {
                    streamer.start(whipUrl, ffmpegFormat, doTranscode);
                    streamer.pushFrame(data);
                    ffmpegStarted.set(true);
                    ffmpegStartFailures.set(0);
                    log.info("FFmpeg started bytes={} codec={} ffmpegFormat={} transcode={} sdkKey={} nals={}",
                            data.length, codec, ffmpegFormat, doTranscode, keyFrame,
                            AnnexBCodec.summarizeAnnexBNals(data, codec, 12));
                } catch (Exception e) {
                    int failures = ffmpegStartFailures.incrementAndGet();
                    long delayMs = Math.min(30_000L, 1_000L << Math.min(failures, 5));
                    nextStartAttemptAt.set(System.currentTimeMillis() + delayMs);
                    log.error("ffmpeg WHIP start failed (attempt {}), retry after {}ms: {}",
                            failures, delayMs, e.getMessage(), e);
                }
            }
        });
        ctx.setLiveStreamListenId(streamListenId);
        ctx.setStreamKey(streamKey);
        ctx.setWhepPlayUrl(oryxProperties.getWhepUrlTemplate().replace("{streamKey}", streamKey));
        seiSubscriptionService.subscribe(ctx);
        log.info("Live subscribed gateway={} whip={} whep={} formatHint={}",
                ctx.getGatewaySn(), whipUrl, ctx.getWhepPlayUrl(), formatHint);
    }

    private String buildWhipUrl(String streamKey) {
        String url = oryxProperties.getWhipUrlTemplate().replace("{streamKey}", streamKey);
        String secret = oryxProperties.getPublishSecret();
        if (secret != null && !secret.isBlank() && !url.contains("secret=")) {
            url += (url.contains("?") ? "&" : "?") + "secret=" + secret.trim();
        }
        return url;
    }

    public void stopLive(DeviceContext ctx) {
        if (ctx == null) {
            return;
        }
        LiveModule live = ctx.getLiveModule();

        if (ctx.getLiveStreamListenId() >= 0 && live != null) {
            try {
                live.unSubscribeLiveStream(ctx.getLiveStreamListenId());
            } catch (Exception ignored) {
            }
            ctx.setLiveStreamListenId(-1);
        }
        seiSubscriptionService.unsubscribe(ctx);
        if (live != null) {
            try {
                live.stop();
            } catch (Exception ignored) {
            }
            ctx.setLiveModule(null);
        }
        if (ctx.getStreamer() != null) {
            ctx.getStreamer().stop();
            ctx.setStreamer(null);
        }
    }

    public StreamUrlResponse getStreamUrl(DeviceContext ctx) {
        if (ctx == null || ctx.getLiveModule() == null || ctx.getWhepPlayUrl() == null) {
            throw new IllegalStateException("直播未就绪（飞机离线或未开流）");
        }
        return new StreamUrlResponse(ctx.getWhepPlayUrl(), ctx.getStreamKey(), ctx.getPayloadIndex());
    }
}
