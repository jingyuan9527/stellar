# 01 站内事件 → 钉钉推送

> 状态：已实现 / 2026-09-03 / 关联：`ai/service/AiNotifyPublisher.java`、`infra/SharedHttpClient.java`、`system/service/SysSettingService.java` / 待本地构建验证
> 方向：自己的效率/自动化

## 需求澄清结论（已与用户确认）
- **仅钉钉**：自定义机器人 webhook + 加签（timestamp+sign），首版不做飞书/Discord/Server酱。
- **推送 3 类事件**：①备忘同步/打标完成；②商城订单/核销；③AI 任务完成（图片/视频/对话）。
- **触发范围**：个人站单管理员，推"成功"事件即可，不限用户；AI 任务仅推 `completed`（failed 不推，避免噪音）。
- **配置方式**：复用 `sys_setting` + 后台「系统设置」页（已有读写范式）。

## 架构
- 新增出站通知缝 `infra.notify.OutboundNotifier`（接口）+ `DingTalkNotifier`（实现）。
- `DingTalkNotifier` 依赖：`SharedHttpClient.CLIENT`（出站）、`SysSettingService`（读配置）、HMAC-SHA256（加签，JDK `Mac` 自带，无需新依赖）。
- 钉钉加签：`https://oapi.dingtalk.com/robot/send?access_token=XXX&timestamp={ts}&sign={BASE64(HMAC_SHA256(secret, ts+"\n"+secret))}`；body `{"msgtype":"text","text":{"content":title+"\n"+content}}`。
- 出站失败仅记日志（复用 `ExternalCallLogger` 思路落 `sys_log` module=外部调用），**不阻断主流程**。
- 复用 `infra` 包（不依赖特性模块），特性模块（ai/memos/shop）调用 `OutboundNotifier.notify(...)` 方向合规。

## 配置项（sys_setting，热加载）
- `notify.dingtalk.enabled`（bool，默认 false）
- `notify.dingtalk.webhook`（URL）
- `notify.dingtalk.secret`（加签密钥）

## 改动落点
| 文件 | 改动 |
|---|---|
| `infra/notify/OutboundNotifier.java`（新） | 接口 `notify(String eventKey, String title, String content)` |
| `infra/notify/DingTalkNotifier.java`（新） | 钉钉实现，读配置 + 加签 + 出站 |
| `ai/service/AiImageTaskWorker.java` | `completed` 分支（:103 附近）追加 `outboundNotifier.notify(...)` |
| `ai/service/AiVideoTaskWorker.java` | `completed` 分支（:80）追加通知 |
| `memos/service/MemosService.java` | 同步完成（:310 附近）追加通知（打标完成另接 AI 标签落库处） |
| `shop/service/ShopOrderService.java` | mark-paid 交付完成后通知 |
| `shop/service/ShopConsumeService.java` | 核销登记完成后通知 |
| 前端系统设置页 | 新增「通知推送 / 钉钉」分组（webhook/secret/启用开关）+「测试连通」按钮 |

## 实现步骤
1. `OutboundNotifier` 接口 + `DingTalkNotifier`（含加签、出站、失败降级、enabled 短路）。
2. 在 5 个完成点注入并调用 `notify`；打标完成需定位 AI 标签写回落点。
3. 前端系统设置页加钉钉配置分组，复用 `SysSettingService` 读写接口。
4. `schema.sql` 不需要新表（配置走 `sys_setting`）。

## 测试
- 单元：钉钉加签算法正确性（mock webhook 验证签名串）。
- 集成：enabled=false 时短路不请求；webhook 错误时主流程不受阻。
- 连通测试：设置页「测试连通」用表单当前配置（未保存也可）真实推送一条测试消息（`POST /setting/notify/dingtalk/test`，不入库、不依赖 enabled），以钉钉 `errcode==0` 判定连通，失败返回 errmsg。
- 手动：配置真实机器人，触发一次备忘同步/下单交付，确认钉钉收到。

## 备注
- 钉钉机器人频率限制约 20 条/分钟，失败不做重试（防刷）。
- 后续若加其他 IM，仅新增 `OutboundNotifier` 实现类，调用点不变。
