# 航线任务管理、控制与记录导出

## 目标

实现航线任务的全生命周期接入：

- **管理**：创建 / 编辑 / 删除任务，查列表 / 详情 / 轨迹，更新或批量更新状态
- **调度增强**：设备推荐、TCAS 查询与更新、漫游调度、飞行中拓扑查询与订阅
- **运行中控制**：暂停 / 恢复任务，订阅任务事件
- **记录导出**：导出飞行记录并查询导出进度

> 本文覆盖 SDK `3.3.7`（`libs/amd64|arm64`）实际存在的能力，方法名与回调签名均已用 `javap` 核对。
> 官方文档可能先于本地 JAR 发布，版本差异见「版本边界」一节。

---

## 模块划分（最容易搞混，先分清作用域）

官方把「航线任务」拆成三个作用域不同的模块，不要混用：

| 模块 | 获取方式 | 作用域 | 职责 |
|---|---|---|---|
| `FlightTaskModule` | `workspace.getFlightTaskModule()` | 工作空间级 | 任务创建 / 编辑 / 删除 / 查询 / 状态编排 / 设备推荐 / TCAS / 漫游 / 拓扑订阅 |
| `FlightTaskControlModule` | `drone.getFlightTaskControlModule()` | 飞机级 | 运行中任务的 `pause()` / `resume()` 与任务事件订阅，**不负责**创建 / 查询 / 删除 |
| `FlightTaskRecordModule` | `workspace.getFlightTaskRecordModule()` | 工作空间级 | 飞行记录导出与导出进度查询，**不负责**任务状态查询 |

**关键边界**：

- 立即任务（`taskType=1`）创建后自动下发执行，**没有独立的「执行」接口**；不存在 `executeFlightTask()`。
- 暂停 / 恢复是**飞机级** `FlightTaskControlModule.pause()` / `resume()`，**不是** `FlightTaskModule.updateFlightTaskStatus()`。
- 取消 / 终止任务走 `FlightTaskModule.updateFlightTaskStatus(taskUuid, 4, cb)`；不存在 `cancelFlightTask()`。
- `getFlightTaskList()` / `getFlightTaskDetail()` / `getFlightTaskTrack()` 的任务归属由服务端按当前 workspace token 过滤，SDK 方法本身没有 workspaceId 参数。

---

## 版本边界（反幻觉，必须遵守）

| 官方文档能力 | 3.3.7 JAR 是否存在 | 处理方式 |
|---|---|---|
| `FlightTaskModule` 17 个方法（见下表） | ✅ | 可按本文生成 |
| `FlightTaskControlModule` 4 个方法 | ✅ | 可按本文生成 |
| `FlightTaskRecordModule` 3 个重载/方法 | ✅ | 可按本文生成 |
| `getFlightRisks(params, cb)`（查询飞行安全风险） | ❌ | **当前 SDK 不支持**，禁止生成调用；需要时告知用户升级 SDK 或走平台 REST API |

> 不要因为官方文档里出现了 `getFlightRisks` 就凭记忆写出该方法，3.3.7 的 `FlightTaskModule` 没有这个签名，生成后必然编译失败。

---

## 核心概念

| 概念 | 说明 |
|---|---|
| 航线任务 | 一次「用某条航线、在某台机场、按某种触发方式执行」的作业，云端以 `taskUuid`（`uuid`）唯一标识 |
| 任务类型 `taskType` | `1` = 立即任务；`2` = 条件任务（必须设置 `beginAt` / `endAt`，且 `endAt > beginAt`） |
| 任务状态 `status` | javadoc 枚举：`0` 待开始、`1` 启动失败、`2` 执行中、`3` 已暂停、`4` 已终止、`5` 成功、`6` 挂起、`7` 超时、`8` 部分执行、`9` 准备中、`10` 起飞排队中 |
| 失控动作 `outOfControlActionInFlight` | 飞行中失去链路时的动作：`1` = 返航、`2` = 继续执行；创建任务时必填 |
| 返航高度与模式 | `rthAltitude`（米，必填）配合 `rthMode`（`0` 智能高度 / `1` 设定高度，`-1` 未设置） |
| 起飞 / 降落机场 | `sn` 为起飞机场序列号（必填）；`landingDockSn` 为降落机场，留空表示与起飞机场一致 |
| 设备占用 | 同一设备同时只能执行一个航线任务；立即任务创建前必须自行校验，见「立即任务的设备互斥」 |

> ⚠️ **`taskType` 取值口径**：PaaS SDK `CreateTaskReq` 的可靠创建入参只使用 `1`（立即） / `2`（时间窗条件任务）；
> `3/4/5/6` 是平台 / SaaS 侧更细的任务类型取值，不出现在 `CreateTaskReq` 的创建文档里，不要用于 `createFlightTask`。
> 知识库 `flight-task-capabilities.md` 的设备占用判定会提到这些平台内部值，不能反推为创建入参。

---

## FlightTaskModule 能力清单（工作空间级，17 个方法）

### 任务 CRUD 与状态编排

| 方法 | 回调 | 说明 |
|---|---|---|
| `createFlightTask(CreateTaskReq req, CreateFlightTaskCallback cb)` | `(FlightHubError, CreateTaskResp)` | 创建任务，返回 `uuid` 与航线有效性校验码 |
| `editFlightTask(String taskUuid, EditTaskReq req, CreateFlightTaskCallback cb)` | `(FlightHubError, CreateTaskResp)` | 编辑任务，复用创建回调 |
| `deleteFlightTask(String taskUuid, ResultCallbackWithError cb)` | `(FlightHubError)` | 删除任务 |
| `updateFlightTaskStatus(String taskUuid, int status, ResultCallbackWithError cb)` | `(FlightHubError)` | 更新单条任务状态，终止用 `status=4` |
| `batchUpdateFlightTaskStatus(BatchUpdateStatusReq req, ResultCallbackWithError cb)` | `(FlightHubError)` | 批量更新状态，入参含 `taskUuids` + 目标 `status` |

### 查询

| 方法 | 回调 | 说明 |
|---|---|---|
| `getFlightTaskList(FlightTaskListParams params, GetFlightTaskListCallback cb)` | `(FlightHubError, FlightTaskListResult)` | 分页查询任务列表，支持按 SN / 状态 / 类型 / 名称 / 时间过滤 |
| `getFlightTaskDetail(String taskUuid, GetFlightTaskDetailCallback cb)` | `(FlightHubError, TaskDetail)` | 查询任务详情（状态、航点进度、执行时间等） |
| `getFlightTaskTrack(GetFlightTaskTrackParams params, GetFlightTaskTrackCallback cb)` | `(FlightHubError, GetFlightTaskTrackResults)` | 查询任务轨迹 |
| `getCommandTaskList(GetCommandTaskListParams params, GetCommandTaskListCallback cb)` | `(FlightHubError, GetCommandTaskListResults)` | 查询指令任务列表（与航线任务不是同一类任务） |

### 设备推荐 / TCAS / 漫游 / 拓扑

| 方法 | 回调 | 说明 |
|---|---|---|
| `getDeviceRecommendation(DeviceRecommendationReq req, GetDeviceRecommendationCallback cb)` | `(FlightHubError, DeviceRecommendationResp)` | 依据航线坐标与策略，从候选 SN 中推荐最优设备 |
| `getDeviceTcas(List<String> centerSns, GetDeviceTcasCallback cb)` | `(FlightHubError, GetTCAInfosResp)` | 查询设备 TCAS，入参是**中心设备 SN 列表** |
| `updateDeviceTcas(List<String> centerSns, ResultCallbackWithError cb)` | `(FlightHubError)` | 更新设备 TCAS，入参是**中心设备 SN 列表** |
| `startRoaming(StartRoamingParams params, StartRoamingCallback cb)` | `(FlightHubError)` | 开始漫游调度，**回调仅返回 error** |
| `setRoamingStationSn(SetRoamingStationSnParams params, SetRoamingStationSnCallback cb)` | `(FlightHubError, SetRoamingStationSnResult)` | 设置飞机级漫游基站白名单 |
| `getInFlightTaskTopos(List<String> droneSns, GetInFlightTaskToposCallback cb)` | `(FlightHubError, GetInFlightTaskToposResult)` | 查询飞行中任务拓扑，无人机 SN 数量范围 1–10 |
| `listenTaskTopoChanged(TaskTopoChangedCallback cb)` | 返回 `int listenId`；回调仅 `(TaskTopoChangedEvent)` | 订阅漫游任务拓扑变更 |
| `cancelListenTaskTopoChanged(int listenId)` | 同步返回 | 取消拓扑变更订阅 |

> ⚠️ **回调形态不统一**：`startRoaming` 与 `listenTaskTopoChanged` 的回调**没有 error 参数**；
> `listenTaskTopoChanged` 返回的 `listenId == -1` 表示订阅失败，此时不应调用 cancel。
> 其余方法均为 `(error, result)` 或仅 `(error)`。

---

## FlightTaskControlModule 能力清单（飞机级，4 个方法）

| 方法 | 回调 | 说明 |
|---|---|---|
| `pause(ResultCallbackWithError cb)` | `(FlightHubError)` | 暂停当前航线任务，飞机原地悬停等待 |
| `resume(ResultCallbackWithError cb)` | `(FlightHubError)` | 从暂停点恢复执行 |
| `listenWaylineTaskEvent(WaylineTaskEventCallback cb)` | 返回 `int listenId`；回调仅 `(WaylineTaskEvent)` | 订阅该飞机的航线任务事件 |
| `cancelListenWaylineTaskEvent(int listenId)` | 同步返回 | 取消任务事件订阅 |

### 任务事件动作 `action`

| action | 含义 |
|---|---|
| `wayline_task_created` | 任务创建 |
| `wayline_task_attr_updated` | 任务属性更新（含状态、航点进度） |
| `wayline_task_deleted` | 任务删除 |
| `wayline_task_obstracle_changed` | 障碍物变更（注意：这是官方文档的原始拼写，不是 `obstacle`） |
| `wayline_task_execute_output` | 任务执行输出 |

> `action` 字符串由服务端下发，3.3.7 JAR 内查不到这些字面量；上表拼写来自官方《航线任务控制》文档。
> `wayline_task_obstracle_changed` 的 `obstracle` 是官方原始拼写，不要自行改成 `obstacle`，否则匹配不到事件。

### `WaylineTaskEvent` 字段

| 字段 | 类型 | 说明 |
|---|---|---|
| `eventId` | `String` | 事件 ID |
| `action` | `String` | 事件动作，见上表 |
| `uuid` | `String` | 任务 UUID |
| `timestamp` | `long` | 毫秒时间戳 |
| `taskData` | `WaylineTaskData` | 任务快照，可用于驱动作业面板 |

`WaylineTaskData` 常用字段：`name`、`uuid`、`taskType`、`status`、`sn`、`landingDockSn`、`waylineUuid`、
`waylinePrecisionType`、`waylineDuration`、`waylineSegmentIndexes`、`totalWaypoints`、`currentWaypointIndex`、
`bid`、`beginAt`、`endAt`、`runAt`、`completedAt`、`outOfControlActionInFlight`、`rthAltitude`、`rthMode`、
`minBatteryCapacity`、`tags`、`cloudToCloudId`、`breakPoint`、`breakPointResume`、`mediaUploadStatus`、
`fastReconstruction`、`deviceType`、`obstacles`、`createdAt`、`updatedAt`、`deletedAt`。

---

## 请求参数对象

### `CreateTaskReq`（22 个字段）

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `name` | `String` | ✅ | 任务名称 |
| `sn` | `String` | ✅ | 起飞机场 SN |
| `taskType` | `int` | ✅ | `1` 立即 / `2` 条件 |
| `timeZone` | `String` | ✅ | 时区，如 `Asia/Shanghai` |
| `waylineUuid` | `String` | ✅ | 航线 UUID，来自航线资产管理模块 |
| `outOfControlActionInFlight` | `int` | ✅ | `1` 返航 / `2` 继续执行 |
| `rthAltitude` | `double` | ✅ | 返航高度（米） |
| `rthMode` | `int` | — | `0` 智能高度 / `1` 设定高度 / `-1` 未设置 |
| `beginAt` / `endAt` | `Long` | 条件任务必填 | 秒级时间戳，`endAt > beginAt` |
| `deviceType` | `int` | — | 设备类型 |
| `landingDockSn` | `String` | — | 降落机场，留空表示与起飞机场一致 |
| `minBatteryCapacity` | `int` | — | 最低电量 |
| `waylinePrecisionType` | `int` | — | 航线精度类型 |
| `waylineSegmentIndexes` | `List<Integer>` | — | 航线分段索引 |
| `waylineDuration` | `double` | — | 航线时长 |
| `uuid` | `String` | — | 任务 UUID |
| `tags` | `List<String>` | — | 标签 |
| `breakPointResume` | `boolean` | — | 是否为断点续飞任务 |
| `breakPoint` | `WaylineBreakPoint` | — | 断点信息 |
| `signalType` | `int` | — | 信号类型 |
| `resumableStatus` | `String` | — | 续飞策略，`auto` / `manual` |

> ⚠️ `setResumableStatus(null)` 不等于「不设置」：setter 会把 null 写成空串。Java 侧必须先判空再调用。
> ⚠️ 重复调度（`repeat_type` / `interval` 等）在 3.3.7 的 `CreateTaskReq` 里**没有承载字段**，
> 提交后会静默丢失；不要用 `taskType` 拼重复计划，详见知识库 `knowledge/api-reference/flight-task-capabilities.md`。

### `EditTaskReq` 与创建请求的差异

`EditTaskReq` 是独立类，字段更少：**没有** `deviceType`、`waylineDuration`、`signalType`、`resumableStatus`。
因此：

- 续飞策略只在创建时可写，编辑态无法修改；
- 编辑历史任务时不要盲发策略字段，否则用户会误以为改动生效。

### 常用查询参数

| 类 | 字段 |
|---|---|
| `FlightTaskListParams` | `page`、`pageSize`、`sn`（`List<String>`）、`beginAt`、`endAt`、`name`、`status`（`List<Integer>`）、`taskType`、`mediaUploadType` |
| `GetCommandTaskListParams` | `page`、`pageSize`、`sn`、`droneSn`、`beginAt`（`long`）、`endAt`（`long`）、`status`（`List<Integer>`） |
| `GetFlightTaskTrackParams` | `taskUuid` |
| `BatchUpdateStatusReq` | `taskUuids`（`List<String>`）、`status` |

### 进阶参数

| 类 | 字段 |
|---|---|
| `DeviceRecommendationReq` | `sn`（候选 SN 列表）、`strategyId`、`flyToLatitude`、`flyToLongitude`、`flyToHeight`、`hasFlyToPosition` |
| `DeviceRecommendationResp` | `devices`（`List<RecommendedDevice>`：`droneSn`、`gatewaySn`、`distance`、`matched`） |
| `StartRoamingParams` | `droneSn`、`flightId`、`sourceTaskType`（`1` 航线 / `2` 一键起飞） |
| `SetRoamingStationSnParams` | `droneSn`、`stationSns`（`List<String>`） |
| `GetInFlightTaskToposResult` | `list`（`List<InFlightTaskTopoItem>`：`droneSn`、`flightId`、`takeoffSn`） |

---

## 实现步骤

1. **创建 `FlightTaskService`（工作空间级）**
   - 获取 `FlightTaskModule`
   - 封装创建 / 编辑 / 删除 / 列表 / 详情 / 轨迹 / 状态更新
   - 封装设备推荐、TCAS、漫游、拓扑查询与订阅（按需）
2. **创建 `FlightTaskControlService`（飞机级）**
   - 获取 `FlightTaskControlModule`（需要先知道目标飞机 SN）
   - 封装暂停 / 恢复，订阅任务事件驱动作业面板
3. **创建 Controller**
   - `POST /api/flight-task` — 创建任务（立即任务自动执行）
   - `GET /api/flight-task` — 分页查询任务列表
   - `GET /api/flight-task/{uuid}` — 查询任务详情
   - `PATCH /api/flight-task/{uuid}/status` — 更新状态（终止等，**不包括**暂停 / 恢复）
   - `DELETE /api/flight-task/{uuid}` — 删除任务
   - `POST /api/drone/{sn}/flight-task/pause` — 暂停
   - `POST /api/drone/{sn}/flight-task/resume` — 恢复

### 任务状态流转

```
待开始(0) → 执行中(2) → 成功(5)
               ↓ pause()      ↑ resume()
            已暂停(3) ─────────┘
               ↓ updateFlightTaskStatus(4)
            已终止(4)
```

---

## 代码示例

### 1. 创建立即任务 → 查列表 → 查详情 → 终止 → 删除

```java
public class FlightTaskManager {

    /** 创建一个立即执行的航线任务（异步，通过回调带出 taskUuid） */
    public void createImmediateTask(String dockSn, String waylineUuid,
                                    Consumer<String> onCreated) {
        FlightTaskModule module = FlightHubSDK.getWorkspaceInstance().getFlightTaskModule();
        if (module == null) {
            return;
        }

        CreateTaskReq req = new CreateTaskReq();
        req.setName("巡检任务-" + System.currentTimeMillis());
        req.setSn(dockSn);                          // 起飞机场 SN（必填）
        req.setTaskType(1);                         // 1=立即任务（必填）
        req.setTimeZone("Asia/Shanghai");           // 时区（必填）
        req.setWaylineUuid(waylineUuid);            // 航线 UUID（必填）
        req.setOutOfControlActionInFlight(1);       // 1=返航, 2=继续执行（必填）
        req.setRthAltitude(100.0);                  // 返航高度，单位：米（必填）

        module.createFlightTask(req, (error, result) -> {
            if (error != null && !error.isSuccess()) {
                log.error("创建任务失败: serverCode={}, msg={}",
                        error.getServerCode(), error.getServerMessage());
                return;
            }
            if (result == null) {
                return;
            }
            // 航线有效性校验码非空时代表航线存在告警，建议展示给用户确认
            log.info("任务已创建: uuid={}, 航线校验码={}",
                    result.getUuid(), result.getWaylineValidityCheckCodes());
            if (onCreated != null) {
                onCreated.accept(result.getUuid());
            }
        });
    }

    /** 分页查询任务列表 */
    public void listTasks(String dockSn, int page, int pageSize) {
        FlightTaskModule module = FlightHubSDK.getWorkspaceInstance().getFlightTaskModule();
        if (module == null) {
            return;
        }

        FlightTaskListParams params = new FlightTaskListParams();
        params.setPage(page);                       // 页码从 1 开始
        params.setPageSize(pageSize);
        params.setSn(Collections.singletonList(dockSn));
        // params.setStatus(Collections.singletonList(2)); // 只看执行中

        module.getFlightTaskList(params, (error, result) -> {
            if (error != null && !error.isSuccess()) {
                log.error("查询任务列表失败: {}", error);
                return;
            }
            if (result == null || result.getList() == null) {
                return;
            }
            for (TaskDetail task : result.getList()) {
                log.info("任务 uuid={}, 名称={}, 状态={}, 机场={}",
                        task.getUuid(), task.getName(), task.getStatus(), task.getSn());
            }

            // 必须处理分页，只取第一页会漏数据
            PaginationInfo pg = result.getPagination();
            if (pg != null && (long) pg.getPage() * pg.getPageSize() < pg.getTotal()) {
                listTasks(dockSn, pg.getPage() + 1, pg.getPageSize());
            }
        });
    }

    /** 查询任务详情 */
    public void showDetail(String taskUuid) {
        FlightTaskModule module = FlightHubSDK.getWorkspaceInstance().getFlightTaskModule();
        if (module == null) {
            return;
        }

        module.getFlightTaskDetail(taskUuid, (error, result) -> {
            if (error != null && !error.isSuccess()) {
                log.error("查询任务详情失败: {}", error);
                return;
            }
            if (result == null) {
                return;
            }
            log.info("详情: 状态={}, 当前航点={}/{}, 实际执行时间={}, 完成时间={}",
                    result.getStatus(), result.getCurrentWaypointIndex(),
                    result.getTotalWaypoints(), result.getRunAt(), result.getCompletedAt());
        });
    }

    /** 终止任务：把状态更新为 4=已终止 */
    public void terminate(String taskUuid) {
        FlightTaskModule module = FlightHubSDK.getWorkspaceInstance().getFlightTaskModule();
        if (module == null) {
            return;
        }

        module.updateFlightTaskStatus(taskUuid, 4, error -> {
            if (error != null && !error.isSuccess()) {
                log.error("终止任务失败: {}", error);
            }
        });
    }

    /** 删除任务 */
    public void delete(String taskUuid) {
        FlightTaskModule module = FlightHubSDK.getWorkspaceInstance().getFlightTaskModule();
        if (module == null) {
            return;
        }

        module.deleteFlightTask(taskUuid, error -> {
            if (error != null && !error.isSuccess()) {
                log.error("删除任务失败: {}", error);
            }
        });
    }
}
```

### 2. 暂停 / 恢复 + 订阅任务事件

```java
public class WaylineTaskControlService {

    private static final String ACTION_ATTR_UPDATED = "wayline_task_attr_updated";

    private int listenId = -1;
    private final String droneSn;

    public WaylineTaskControlService(String droneSn) {
        this.droneSn = droneSn;
    }

    /** 订阅任务事件（回调仅返回 event，无 error 参数） */
    public void startListening() {
        Drone drone = FlightHubSDK.getDroneInstance(droneSn);
        if (drone == null) {
            log.warn("Drone not found: {}", droneSn);
            return;
        }

        FlightTaskControlModule module = drone.getFlightTaskControlModule();
        if (module == null) {
            log.warn("FlightTaskControlModule not available: {}", droneSn);
            return;
        }

        listenId = module.listenWaylineTaskEvent(event -> {
            if (event == null) {
                return;                         // 订阅回调无 error 参数，需对 event 判空
            }
            log.info("[任务事件] action={}, uuid={}, ts={}",
                    event.getAction(), event.getUuid(), event.getTimestamp());

            WaylineTaskData data = event.getTaskData();
            if (data != null) {
                log.info("状态={}, 航点={}/{}, 机场={}",
                        data.getStatus(), data.getCurrentWaypointIndex(),
                        data.getTotalWaypoints(), data.getSn());
            }

            if (ACTION_ATTR_UPDATED.equals(event.getAction())) {
                // 用 event.getTaskData() 刷新作业面板
            }
        });

        if (listenId == -1) {
            log.error("订阅任务事件失败: {}", droneSn);
        }
    }

    /** 暂停任务（飞机原地悬停） */
    public void pause() {
        Drone drone = FlightHubSDK.getDroneInstance(droneSn);
        if (drone == null || drone.getFlightTaskControlModule() == null) {
            return;
        }
        // 无正在执行的任务时暂停会失败，需读取 error 判断原因
        drone.getFlightTaskControlModule().pause(error -> {
            if (error != null && !error.isSuccess()) {
                log.error("暂停任务失败: {}", error);
            }
        });
    }

    /** 恢复任务（从暂停点继续） */
    public void resume() {
        Drone drone = FlightHubSDK.getDroneInstance(droneSn);
        if (drone == null || drone.getFlightTaskControlModule() == null) {
            return;
        }
        drone.getFlightTaskControlModule().resume(error -> {
            if (error != null && !error.isSuccess()) {
                log.error("恢复任务失败: {}", error);
            }
        });
    }

    /** 退出前取消订阅，否则订阅泄漏（Spring Boot 中在 @PreDestroy 里调用本方法） */
    public void stopListening() {
        if (listenId == -1) {
            return;
        }
        Drone drone = FlightHubSDK.getDroneInstance(droneSn);
        if (drone != null && drone.getFlightTaskControlModule() != null) {
            drone.getFlightTaskControlModule().cancelListenWaylineTaskEvent(listenId);
        }
        listenId = -1;
    }
}
```

### 3. 创建设备推荐

```java
FlightTaskModule module = FlightHubSDK.getWorkspaceInstance().getFlightTaskModule();
if (module == null) {
    return;
}

DeviceRecommendationReq req = new DeviceRecommendationReq();
req.setSn(candidateDockSns);                 // 候选机场 SN 列表
req.setStrategyId(strategyId);
req.setHasFlyToPosition(true);
req.setFlyToLatitude(latitude);
req.setFlyToLongitude(longitude);
req.setFlyToHeight(height);

module.getDeviceRecommendation(req, (error, result) -> {
    if (error != null && !error.isSuccess()) {
        log.error("设备推荐失败: {}", error);
        return;
    }
    if (result == null || result.getDevices() == null) {
        return;
    }
    for (RecommendedDevice device : result.getDevices()) {
        log.info("推荐: droneSn={}, gatewaySn={}, distance={}, matched={}",
                device.getDroneSn(), device.getGatewaySn(),
                device.getDistance(), device.isMatched());
    }
});
```

### 4. 查询 / 更新设备 TCAS

```java
FlightTaskModule module = FlightHubSDK.getWorkspaceInstance().getFlightTaskModule();
if (module == null) {
    return;
}

List<String> centerSns = List.of("CENTER_SN_1", "CENTER_SN_2");

// 查询：回调查询结果 GetTCAInfosResp
module.getDeviceTcas(centerSns, (error, result) -> {
    if (error != null && !error.isSuccess()) {
        log.error("查询 TCAS 失败: {}", error);
        return;
    }
    if (result == null || result.getTcas() == null) {
        return;
    }
    for (TCAInfo tcas : result.getTcas()) {
        log.info("TCAS: centerSn={}, dataJson={}", tcas.getCenterSn(), tcas.getDataJson());
    }
});

// 更新：回调仅返回 error
module.updateDeviceTcas(centerSns, error -> {
    if (error != null && !error.isSuccess()) {
        log.error("更新 TCAS 失败: {}", error);
    }
});
```

### 5. 漫游调度 + 飞行中拓扑 + 拓扑订阅

```java
FlightTaskModule module = FlightHubSDK.getWorkspaceInstance().getFlightTaskModule();
if (module == null) {
    return;
}

// 开始漫游：sourceTaskType 1=航线任务，2=一键起飞
StartRoamingParams start = new StartRoamingParams();
start.setDroneSn(droneSn);
start.setFlightId(flightId);
start.setSourceTaskType(1);
module.startRoaming(start, error -> {                // 回调仅返回 error
    if (error != null && !error.isSuccess()) {
        log.error("开始漫游失败: {}", error);
    }
});

// 设置飞机级漫游基站白名单
SetRoamingStationSnParams whitelist = new SetRoamingStationSnParams();
whitelist.setDroneSn(droneSn);
whitelist.setStationSns(stationSns);
module.setRoamingStationSn(whitelist, (error, result) -> {
    if (error != null && !error.isSuccess()) {
        log.error("设置漫游白名单失败: {}", error);
        return;
    }
    if (result == null || result.getResults() == null) {
        return;
    }
    for (RoamingStationSnResult item : result.getResults()) {
        log.info("基站: sn={}, success={}, failReason={}",
                item.getStationSn(), item.isSuccess(), item.getFailReason());
    }
});

// 查询飞行中拓扑：无人机 SN 数量范围 1–10
module.getInFlightTaskTopos(List.of(droneSn), (error, result) -> {
    if (error != null && !error.isSuccess()) {
        log.error("查询飞行中拓扑失败: {}", error);
        return;
    }
    if (result == null || result.getList() == null) {
        return;
    }
    for (InFlightTaskTopoItem item : result.getList()) {
        log.info("拓扑: droneSn={}, flightId={}, takeoffSn={}",
                item.getDroneSn(), item.getFlightId(), item.getTakeoffSn());
    }
});

// 拓扑订阅的生命周期见下方 RoamingTopoListener：listenId 必须保存为字段，
// 在应用退出时 cancel；不要在订阅成功后立刻 cancel，否则收不到任何事件。
```

```java
public class RoamingTopoListener {

    private final FlightTaskModule module;
    private int topoListenId = -1;

    public RoamingTopoListener(FlightTaskModule module) {
        this.module = module;
    }

    /** 订阅拓扑变更：回调仅返回 event，listenId == -1 表示失败 */
    public void start() {
        topoListenId = module.listenTaskTopoChanged(event -> {
            if (event == null) {
                return;
            }
            log.info("拓扑变更: droneSn={}, flightId={}, takeoffSn={}",
                    event.getDroneSn(), event.getFlightId(), event.getTakeoffSn());
        });
        if (topoListenId == -1) {
            log.error("订阅拓扑变更失败");
        }
    }

    /** 退出前取消订阅（Spring Boot 中在 @PreDestroy 里调用） */
    public void stop() {
        if (topoListenId == -1) {
            return;
        }
        module.cancelListenTaskTopoChanged(topoListenId);
        topoListenId = -1;
    }
}
```

### 6. 查询指令任务列表

```java
FlightTaskModule module = FlightHubSDK.getWorkspaceInstance().getFlightTaskModule();
if (module == null) {
    return;
}

GetCommandTaskListParams params = new GetCommandTaskListParams();
params.setPage(1);
params.setPageSize(20);
params.setSn(dockSn);                       // 机场 SN
params.setDroneSn(droneSn);                 // 无人机 SN
params.setStatus(Collections.singletonList(2)); // 可选：执行中

module.getCommandTaskList(params, (error, result) -> {
    if (error != null && !error.isSuccess()) {
        log.error("查询指令任务列表失败: {}", error);
        return;
    }
    if (result == null || result.getList() == null) {
        return;
    }
    for (CommandTaskListItemData task : result.getList()) {
        log.info("指令任务: uuid={}, status={}, errCode={}",
                task.getUuid(), task.getStatus(), task.getErrCode());
    }
});
```

---

## 必须遵守的规则

- ✅ 规则 2：所有回调检查 `errorCode` / `isSuccess()`
- ✅ 规则 5：`getWorkspaceInstance` / `getDroneInstance` / 模块 getter 必须判空
- ✅ 规则 3：`listenTaskTopoChanged` / `listenWaylineTaskEvent` 返回的 `listenId` 必须保存，退出时 cancel
- ⚠️ 航线任务的创建 / 编辑 / 删除 / 查询**不需要** `acquireFlightControlAuthority`（任务模块自管理控制权）
- ⚠️ `getFlightTaskModule()` 挂在 `Workspace`，`getFlightTaskControlModule()` 挂在 `Drone`，不要调反
- ⚠️ 订阅类回调**没有 error 参数**，只能对 `event` 判空；不要写 `(event, error)` 的 lambda

### 立即任务的设备互斥

立即任务（`taskType=1`）创建即下发，**没有 `begin_at` / `end_at` 时间窗**。平台创建接口只校验参数与任务名，不校验同设备是否已有任务，连续创建会互相抢占。ISV 侧必须前置拦截：

1. 创建前用 `getFlightTaskList` 按 `sn` 拉取该设备任务；
2. 命中**进行中**状态即不下发：准备中（`9`）、起飞排队中（`10`）、执行中（`2`）、已暂停（`3`）；
3. 同设备上另一条**待起飞的立即任务**（`status=0` 且 `taskType=1`）同样视为占用设备；
4. 排期在未来的定时任务（`status=0` 且 `taskType=2`）不占用当前设备，不应误拦。

> 这是「先查后写」，两个并发请求仍可能同时通过；彻底消除需平台侧在落库事务内增加设备占用约束。

---

## 常见错误

- ❌ 航线任务创建前调用 `acquireFlightControlAuthority`（任务模块自管理）
- ❌ 创建任务后不监听状态就认为执行成功
- ❌ 不处理任务执行失败的回调
- ❌ 误用 `executeFlightTask()`（**该方法不存在**，立即任务创建后自动执行）
- ❌ 误用 `pauseFlightTask()` / `resumeFlightTask()` / `cancelFlightTask()`（这些方法不存在）
- ❌ 用 `FlightTaskModule.updateFlightTaskStatus()` 实现暂停 / 恢复（**不会生效**，暂停 / 恢复是飞机级 `FlightTaskControlModule.pause()` / `resume()`）
- ❌ 把 `getDeviceTcas` / `updateDeviceTcas` 的入参写成单个 `String`（实际是 `List<String>` 中心设备 SN 列表）
- ❌ 把 `startRoaming` 的回调写成 `(error, result)`（实际只有 `error`）
- ❌ 把 `listenTaskTopoChanged` / `listenWaylineTaskEvent` 的回调写成 `(event, error)`（实际只有 `event`）
- ❌ 用 `taskType` 拼重复调度：`CreateTaskReq` 上没有重复规则的承载字段，接口会成功但规则丢失
- ❌ 不做设备占用校验直接连发两条立即任务
- ❌ 生成 `getFlightRisks`（3.3.7 不存在）

---

## 飞行记录导出（FlightTaskRecordModule）

### 模块位置

```java
FlightTaskRecordModule record = workspace.getFlightTaskRecordModule();
```

挂在 **Workspace** 上（标准 try/catch → null + log 判空模式）。全部 HTTP。

### 3 个方法 —— 导出与查进度参数形状不对称

| 方法 | 参数形状 | 回调形态 | 链路 |
|---|---|---|---|
| `exportFlightRecords(userId, ExportFlightRecordsRequestParams, callback)` | **结构化 bean** | `(FlightHubError, ExportFlightRecordsResults)` | HTTP `POST .../records/export` |
| `exportFlightRecords(userId, contentType, fileName, timeZone, locale, fileType, flightTaskIds, metrics, callback)` | 便捷重载，同上封装为 bean | `(FlightHubError, ExportFlightRecordsResults)` | 同上 |
| `getExportFlightRecordsProgress(contentType, status, sort, page, pageSize, exportId, callback)` | **全平铺参数，没有 params bean** | `(FlightHubError, GetExportFlightRecordsProgressResults)` | HTTP `GET .../records/export` |

> ⚠️ **导出用结构化 bean，查进度用平铺参数——两者不对称**：`exportFlightRecords` 接受一个
> `ExportFlightRecordsRequestParams` 对象（或其字段展开的便捷重载），而
> `getExportFlightRecordsProgress` 的公开签名直接是 6 个平铺参数
> （`contentType/status/sort/page/pageSize/exportId`），**没有**对应的 params bean 暴露给应用层。
> 不要假设两个方法用同一种调用风格。

`exportFlightRecords` 必填字段：`contentType`、`fileType`、`fileName`、`flightTaskIds`（源码 javadoc 明确标注，缺任一个会返回错误）。

### 示例

```java
FlightTaskRecordModule record = workspace.getFlightTaskRecordModule();
if (record == null) {
    return;
}

record.exportFlightRecords(
    userId,
    "details",                      // contentType
    "flight-report.xlsx",           // fileName
    "Asia/Shanghai",
    "zh",
    List.of("Excel"),               // fileType
    List.of(taskId1, taskId2),      // flightTaskIds
    List.of("altitude", "speed"),   // metrics
    (error, result) -> {
        if (error != null && !error.isSuccess()) {
            return;
        }
        // result.exportId 用于后续查进度
    });

record.getExportFlightRecordsProgress(
    "details", 0, "desc", 1, 20, exportId,
    (error, result) -> {
        // 没有 params bean，6 个参数直接平铺传入
    });
```

### 常见错误

- ❌ 以为 `getExportFlightRecordsProgress` 也接受一个 params 对象 —— 它的公开 API 是平铺参数，没有 bean 入口
- ❌ 调 `exportFlightRecords` 时漏填 `contentType`/`fileType`/`fileName`/`flightTaskIds` 任一项 —— 四者均为必填，源码 javadoc 已明确
- ❌ 把本模块当作任务状态查询的入口 —— 任务本身的状态/详情查询在 `FlightTaskModule.getFlightTaskDetail`，本模块只负责「导出记录」这一件事
- ❌ `export` 后直接读文件 —— 它返回的是 `exportId` + 处理中状态，必须再调 `getExportFlightRecordsProgress` 轮询到完成
