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

package com.dji.fh.feature.flightarea.spi.sdk;

import com.dji.fh.feature.flightarea.model.CreateFlightAreaRequest;
import com.dji.fh.feature.flightarea.model.FlightAreaItem;
import com.dji.fh.feature.flightarea.model.FlightAreaListRequest;
import com.dji.fh.feature.flightarea.model.FlightAreaStatus;
import com.dji.fh.feature.flightarea.model.UpdateFlightAreaRequest;
import com.dji.fh.feature.flightarea.service.FlightAreaOperationNotSupportedException;
import com.dji.fh.feature.flightarea.service.FlightAreaService;
import com.dji.fh.feature.flightarea.service.FlightAreaUpstreamException;
import com.dji.fh.kernel.spi.auth.SecurityContext;
import com.dji.fh.kernel.spi.auth.SecurityContextHolder;
import com.dji.flighthubsdk.bean.CreateCustomizedFlightAreasParams;
import com.dji.flighthubsdk.bean.CreateFlightAreasResults;
import com.dji.flighthubsdk.bean.FlightAreasContentData;
import com.dji.flighthubsdk.bean.FlightHubError;
import com.dji.flighthubsdk.bean.GetCustomizedFlightAreasParams;
import com.dji.flighthubsdk.bean.GetFlightAreasResults;
import com.dji.flighthubsdk.bean.UpdateCustomizedFlightAreasParams;
import com.dji.flighthubsdk.bean.UpdateFlightAreasResults;
import com.dji.flighthubsdk.core.SafetyServiceModule;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * SDK 模式下的飞行区域服务：以底座为唯一数据源。
 *
 * <p>通过 {@link SafetyServiceModule} 读写底座自定义飞行区域。SDK 3.3.7 的创建/修改接口
 * 不含启用状态字段，因此修改状态、创建即禁用均抛 {@link FlightAreaOperationNotSupportedException}。
 *
 * @author DJI DevKit Team
 */
public class SdkFlightAreaService implements FlightAreaService {

    /** 无登录上下文时的操作人，与 JpaFlightAreaService 保持一致 */
    static final String SYSTEM_USER = "system";
    static final String MSG_STATUS_NOT_SUPPORTED = "底座不支持通过 SDK 修改区域启用状态，请到底座上启用或禁用";
    static final String MSG_CREATE_DISABLED_NOT_SUPPORTED = "底座不支持创建时直接禁用区域，请创建后到底座上禁用";

    private static final Logger LOG = LoggerFactory.getLogger(SdkFlightAreaService.class);
    private static final String ACTION_QUERY = "查询飞行区域";
    private static final String ACTION_CREATE = "创建飞行区域";
    private static final String ACTION_UPDATE = "修改飞行区域";
    private static final String ACTION_DELETE = "删除飞行区域";
    private static final String FAILED_SUFFIX = "失败：";
    private static final String MSG_NAME_REQUIRED = "name 不能为空";
    private static final String MSG_TYPE_REQUIRED = "type 不能为空";
    private static final String MSG_NOTHING_TO_UPDATE = "name 或 content 至少提供一个";
    private static final String MSG_SDK_NOT_READY = "底座 SDK 未就绪：";
    private static final String MSG_MISSING_ID = "底座未返回区域 ID";
    private static final String MSG_NO_RESULT = "SDK 未返回结果";
    /** 按 ID 回查的页码 */
    private static final int LOOKUP_PAGE_INDEX = 1;
    /** 按 ID 回查的页大小，与列表最大页大小一致，防止底座忽略 ids 过滤时漏查 */
    private static final int LOOKUP_PAGE_SIZE = 200;

    /** {@inheritDoc} */
    @Override
    public List<FlightAreaItem> list(FlightAreaListRequest req) {
        GetCustomizedFlightAreasParams params = new GetCustomizedFlightAreasParams();
        if (!isBlank(req.name())) {
            params.setName(req.name());
        }
        if (req.type() != null) {
            params.setType(req.type().getValue());
        }
        if (req.status() != null) {
            params.setStatus(req.status().getValue());
        }
        params.setPageIndex(req.safePageIndex());
        params.setPageSize(req.safePageSize());
        return query(params);
    }

    /**
     * {@inheritDoc}
     *
     * <p>注意：SDK 调用超时可能已在底座创建成功，调用方重试前应先查询以免重复。
     * 创建成功后的回查失败不会让请求失败，而是记 WARN 并以请求内容兜底返回。
     */
    @Override
    public FlightAreaItem create(CreateFlightAreaRequest req) {
        validateCreate(req);
        String operator = currentOperator();
        CreateCustomizedFlightAreasParams params = new CreateCustomizedFlightAreasParams();
        params.setName(req.name());
        params.setType(req.type().getValue());
        FlightAreasContentData sdkContent = FlightAreaSdkMapper.toSdkContent(req.content());
        FlightAreaSdkMapper.requireGeometryMatchesType(req.type(), sdkContent);
        params.setContent(sdkContent);
        params.setCreatedBy(operator);

        CreateFlightAreasResults result = this.<CreateFlightAreasResults>call(ACTION_CREATE,
                future -> safetyModule().createCustomizedFlightAreas(params, (error, res) -> complete(future, error, res)));
        if (result == null || isBlank(result.getId())) {
            throw FlightAreaUpstreamException.failed(ACTION_CREATE + FAILED_SUFFIX + MSG_MISSING_ID, null);
        }
        String id = result.getId();
        LOG.info("底座创建飞行区域成功: id={}, name={}, type={}", id, req.name(), req.type());
        return lookupAfterWrite(ACTION_CREATE, id).orElseGet(() -> fallbackItem(id, req, operator));
    }

    /**
     * {@inheritDoc}
     *
     * <p>SDK 修改接口会无条件覆盖 name 与 content，因此先回读当前区域，用当前值补齐请求未提供的字段。
     * 回读（写入前）失败照常抛出；写入成功后的回查失败只记 WARN，以合并结果兜底返回。
     */
    @Override
    public Optional<FlightAreaItem> update(String id, UpdateFlightAreaRequest req) {
        validateUpdate(req);
        Optional<FlightAreaItem> current = findById(id);
        if (current.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(applyUpdate(id, req, current.get()));
    }

    /**
     * {@inheritDoc}
     *
     * <p>SDK 模式下删除不存在的区域由底座返回错误（映射 502），不会返回 false。
     */
    @Override
    public boolean delete(String id) {
        this.<Void>call(ACTION_DELETE,
                future -> safetyModule().deleteCustomizedFlightAreas(id, error -> complete(future, error, null)));
        LOG.info("底座删除飞行区域成功: id={}", id);
        return true;
    }

    /**
     * 底座 SDK 不支持修改启用状态。
     *
     * @return 恒为 false
     */
    @Override
    public boolean isStatusEditable() {
        return false;
    }

    /**
     * 获取安全服务模块；包级可见以便单测覆写注入 mock。
     *
     * @return SafetyServiceModule
     * @throws FlightAreaUpstreamException SDK 未就绪
     */
    SafetyServiceModule safetyModule() {
        try {
            return SdkBridge.requireSafetyModule();
        } catch (IllegalStateException e) {
            throw FlightAreaUpstreamException.unavailable(MSG_SDK_NOT_READY + e.getMessage(), e);
        }
    }

    /**
     * 当前操作人：已登录取 principalId，否则回退 system。
     *
     * @return 操作人标识
     */
    static String currentOperator() {
        SecurityContext ctx = SecurityContextHolder.current();
        if (ctx == null || !ctx.isAuthenticated()) {
            return SYSTEM_USER;
        }
        String principalId = ctx.principalId();
        return !isBlank(principalId) ? principalId : SYSTEM_USER;
    }

    private static void validateCreate(CreateFlightAreaRequest req) {
        if (isBlank(req.name())) {
            throw new IllegalArgumentException(MSG_NAME_REQUIRED);
        }
        if (req.type() == null) {
            throw new IllegalArgumentException(MSG_TYPE_REQUIRED);
        }
        if (req.status() == FlightAreaStatus.DISABLE) {
            throw new FlightAreaOperationNotSupportedException(MSG_CREATE_DISABLED_NOT_SUPPORTED);
        }
    }

    private static void validateUpdate(UpdateFlightAreaRequest req) {
        if (req.status() != null) {
            throw new FlightAreaOperationNotSupportedException(MSG_STATUS_NOT_SUPPORTED);
        }
        if (isBlank(req.name()) && req.content() == null) {
            throw new IllegalArgumentException(MSG_NOTHING_TO_UPDATE);
        }
    }

    /**
     * 用当前区域补齐未提供的字段后调用底座修改，并回查最新结果。
     *
     * @param id      区域 ID
     * @param req     修改请求
     * @param current 修改前的区域
     * @return 修改后的区域；回查未命中或失败时由当前区域与本次修改合并得到
     */
    private FlightAreaItem applyUpdate(String id, UpdateFlightAreaRequest req, FlightAreaItem current) {
        String name = isBlank(req.name()) ? current.name() : req.name();
        Map<String, Object> content = req.content() != null ? req.content() : current.content();
        String operator = currentOperator();
        UpdateCustomizedFlightAreasParams params = new UpdateCustomizedFlightAreasParams();
        params.setFlightAreaId(id);
        params.setName(name);
        FlightAreasContentData sdkContent = FlightAreaSdkMapper.toSdkContent(content);
        if (req.content() != null) {
            FlightAreaSdkMapper.requireGeometryMatchesType(current.type(), sdkContent);
        }
        params.setContent(sdkContent);
        params.setUpdateBy(operator);

        this.<UpdateFlightAreasResults>call(ACTION_UPDATE,
                future -> safetyModule().updateCustomizedFlightAreas(params, (error, res) -> complete(future, error, res)));
        LOG.info("底座修改飞行区域成功: id={}", id);
        return lookupAfterWrite(ACTION_UPDATE, id).orElseGet(() -> mergedItem(current, name, content, operator));
    }

    /**
     * 写入成功后按 ID 回查最新结果。
     *
     * <p>写入已在底座生效，回查失败不应让请求整体失败：底座错误只记 WARN 并返回空，由调用方兜底。
     *
     * @param action 写操作名称（用于日志）
     * @param id     区域 ID
     * @return 回查结果；未命中或回查失败时为空
     */
    private Optional<FlightAreaItem> lookupAfterWrite(String action, String id) {
        try {
            Optional<FlightAreaItem> item = findById(id);
            if (item.isEmpty()) {
                LOG.warn("底座{}成功但回查未命中，使用兜底结果: id={}", action, id);
            }
            return item;
        } catch (FlightAreaUpstreamException e) {
            LOG.warn("底座{}成功但回查失败，使用兜底结果: id={}, reason={}", action, id, e.getMessage());
            return Optional.empty();
        }
    }

    private Optional<FlightAreaItem> findById(String id) {
        GetCustomizedFlightAreasParams params = new GetCustomizedFlightAreasParams();
        params.setIds(List.of(id));
        params.setPageIndex(LOOKUP_PAGE_INDEX);
        params.setPageSize(LOOKUP_PAGE_SIZE);
        return query(params).stream().filter(item -> id.equals(item.id())).findFirst();
    }

    private List<FlightAreaItem> query(GetCustomizedFlightAreasParams params) {
        GetFlightAreasResults results = this.<GetFlightAreasResults>call(ACTION_QUERY,
                future -> safetyModule().getCustomizedFlightAreas(params, (error, res) -> complete(future, error, res)));
        if (results == null || results.getList() == null) {
            return List.of();
        }
        return results.getList().stream()
                .map(FlightAreaSdkMapper::toItem)
                .flatMap(Optional::stream)
                .toList();
    }

    /**
     * 发起一次 SDK 调用并同步等待结果。
     *
     * <p>SDK 错误、超时、同步抛出的运行时异常统一包装为 {@link FlightAreaUpstreamException#failed}；
     * {@link #safetyModule()} 抛出的「底座不可用」异常原样透传。
     *
     * @param action  操作名称（用于错误信息）
     * @param invoker 发起 SDK 调用并在回调中填充 future
     * @param <T>     结果类型
     * @return SDK 返回结果，可能为 null
     */
    private <T> T call(String action, Consumer<CompletableFuture<T>> invoker) {
        CompletableFuture<T> future = new CompletableFuture<>();
        try {
            invoker.accept(future);
            return SdkBridge.await(future);
        } catch (FlightAreaUpstreamException e) {
            throw e;
        } catch (RuntimeException e) {
            LOG.warn("{}失败: {}", action, e.getMessage());
            throw FlightAreaUpstreamException.failed(action + FAILED_SUFFIX + e.getMessage(), e);
        }
    }

    private static <T> void complete(CompletableFuture<T> future, FlightHubError error, T result) {
        if (error != null && error.isSuccess()) {
            future.complete(result);
            return;
        }
        future.completeExceptionally(new IllegalStateException(describe(error)));
    }

    private static String describe(FlightHubError error) {
        if (error == null) {
            return MSG_NO_RESULT;
        }
        return "errorCode=" + error.getErrorCode() + ", httpCode=" + error.getHttpCode()
                + ", message=" + error.getServerMessage();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static FlightAreaItem fallbackItem(String id, CreateFlightAreaRequest req, String operator) {
        long now = Instant.now().getEpochSecond();
        return new FlightAreaItem(id, req.name(), req.type(), FlightAreaStatus.ENABLE, req.content(),
                now, operator, now, operator);
    }

    private static FlightAreaItem mergedItem(FlightAreaItem current, String name, Map<String, Object> content,
                                             String operator) {
        long now = Instant.now().getEpochSecond();
        return new FlightAreaItem(current.id(), name, current.type(), current.status(), content,
                current.createdTime(), current.createdBy(), now, operator);
    }
}
