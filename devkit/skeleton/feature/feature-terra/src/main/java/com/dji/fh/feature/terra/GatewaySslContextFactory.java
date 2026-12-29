/*
 * Copyright 2025-2026 DJI. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.dji.fh.feature.terra;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.util.Collection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

/**
 * 由 CA 证书文件构造访问网关用的 {@link SSLContext}.
 *
 * <p>私有化部署的网关使用自签名证书链，JVM 默认信任库无法校验。这里只信任调用方显式提供的
 * CA 证书（不是 trust-all），且仅用于访问网关换取读取链接。
 *
 * @author DJI DevKit Team
 */
final class GatewaySslContextFactory {

    /** TLS 协议名. */
    private static final String TLS_PROTOCOL = "TLS";

    /** 证书工厂类型. */
    private static final String CERTIFICATE_TYPE = "X.509";

    private GatewaySslContextFactory() {
    }

    /**
     * 构造只信任指定 CA 证书的 SSLContext.
     *
     * @param trustedCertPath CA 证书文件路径（PEM / DER，可含多张证书），为空时返回 {@code null}
     * @return SSLContext；路径为空时返回 {@code null}，表示使用 JVM 默认信任库
     * @throws IllegalStateException 证书文件不可读或不含有效证书
     */
    static SSLContext create(final String trustedCertPath) {
        if (trustedCertPath == null || trustedCertPath.isBlank()) {
            return null;
        }
        try (InputStream in = Files.newInputStream(Path.of(trustedCertPath))) {
            Collection<? extends Certificate> certs =
                    CertificateFactory.getInstance(CERTIFICATE_TYPE).generateCertificates(in);
            if (certs.isEmpty()) {
                throw new IllegalStateException("网关 CA 证书文件不含有效证书: " + trustedCertPath);
            }
            KeyStore store = KeyStore.getInstance(KeyStore.getDefaultType());
            store.load(null, null);
            int index = 0;
            for (Certificate cert : certs) {
                store.setCertificateEntry("terra-gateway-ca-" + index++, cert);
            }
            TrustManagerFactory factory =
                    TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            factory.init(store);
            SSLContext context = SSLContext.getInstance(TLS_PROTOCOL);
            context.init(null, factory.getTrustManagers(), null);
            return context;
        } catch (IOException | GeneralSecurityException e) {
            throw new IllegalStateException("加载网关 CA 证书失败: " + trustedCertPath, e);
        }
    }
}
