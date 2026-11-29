# 迁移：2026-11-28 单一设备授权 + 唯一约束 + 定价 ￥2.99

> **执行状态：已于 2026-11-29 08:04–08:06 在生产服务器（1.15.174.33）执行完毕。**
>
> | 步骤 | 结果 |
> |---|---|
> | 备份 | `paydb-20261129-080418.sql`（5840 字节，迁移前） |
> | 停服 → 换 jar → 启动 | 成功，旧 jar 留档为 `app.jar.bak-20261129` |
> | 启动自检 | `keyReady=true recoveryReady=true entitlementReady=true` |
> | 新表 `ENTITLEMENT_BINDING` | 已建，6 列齐全 |
> | 两个唯一索引 | 已建（`IDX_..._ORDER_UNIQUE_INDEX_*`） |
> | 数据完整性 | pay_order 7 / web_pay_token 9 / redeem_code 1，未丢数据 |
> | 端点验证 | `/health` → `{"ok":true}`；`/health/detail` 无令牌 403；`/webpay/create` 200 且金额 2.99；`/webpay/redeem` 缺 deviceKey → 400 `DEVICE_KEY_REQUIRED` |
>
> 迁移过程中由探针产生的 2 笔 CREATED 测试订单（299 分）已删除，库内未留下痕迹。
> 本节保留为**下一次结构变更的操作手册**。

本次改动包含**结构性**变更。`ddl-auto: update` 会加表、加列，**并且会为
`@Index(unique = true)` 建出唯一索引**（这是 2026-11-29 在生产上实测确认的：
Hibernate 把 `unique=true` 当索引处理，只是它不会建 UNIQUE **约束**）。
它唯一**不会**做的是清理历史重复行 —— 一旦库里存在重复数据，建唯一索引会失败，
而 Hibernate 对这类失败只记一条 WARN、不会中断启动。

因此顺序仍然是：**先检查/清理重复行，再重启**。否则会出现「服务起来了，
唯一约束却没建上」的最差情形 —— 看起来部署成功，并发缺陷却还在。

> 实测记录（2026-11-29）：生产库检查后确认两张表**零重复行**（`web_pay_token` 9 行、
> `redeem_code` 1 行，按 out_trade_no 分组均无 >1），因此重启后两个唯一索引
> 由 Hibernate 自动建出（`IDX_..._UNIQUE_INDEX_*`），无需手工执行下面的 SQL。
> 下面的清理语句保留给「有重复数据的库」使用，属于应急预案。

---

## 0. 先备份

```bash
# 走应用内端点（H2 文件库被进程独占，外部进程打不开，见 backup-db.sh 的说明）
ADMIN_TOKEN=... ./scripts/backup-db.sh
ls -l /opt/juge/data/backups/paydb-*.sql | tail -3
```

没有一份新鲜备份就不要往下做。

---

## 1. 停服

```bash
sudo systemctl stop juge-pay
# 确认进程真的退了（H2 文件锁没释放时下一步会失败）
ss -lntp | grep 8081 || echo "已停止"
```

---

## 2. 清理会撞唯一约束的重复行

### 2.1 `web_pay_token`（同一订单多枚令牌）

症状：`issue()` 用 `findByOutTradeNo` 返回单实体，两行同订单会让它抛
`IncorrectResultSizeDataAccessException`，结果页直接 500。

```sql
-- 先看清楚有多少
SELECT out_trade_no, COUNT(*) FROM web_pay_token GROUP BY out_trade_no HAVING COUNT(*) > 1;

-- 每单只保留一条：优先留「已消费的」> 「未过期的」> 最早的
DELETE FROM web_pay_token WHERE token NOT IN (
  SELECT token FROM (
    SELECT token,
           ROW_NUMBER() OVER (
             PARTITION BY out_trade_no
             ORDER BY (CASE WHEN consumed_at IS NULL THEN 1 ELSE 0 END),
                      expires_at DESC, created_at ASC, token ASC
           ) AS rn
      FROM web_pay_token
  ) ranked WHERE rn = 1
);
```

> 令牌是 45 分钟级的短命凭据，删掉哪个都不影响用户拿凭证
> （兑换码才是长期凭据，那张表见下）。

### 2.2 `redeem_code`（同一订单多张码）

症状：一笔付款产出多个可用码 = 一份权益卖成多份。

```sql
SELECT out_trade_no, COUNT(*) FROM redeem_code GROUP BY out_trade_no HAVING COUNT(*) > 1;

-- 每单保留**已兑换的那张**（有的话），否则留最早签发的
DELETE FROM redeem_code WHERE code NOT IN (
  SELECT code FROM (
    SELECT code,
           ROW_NUMBER() OVER (
             PARTITION BY out_trade_no
             ORDER BY (CASE WHEN redeemed_at IS NULL THEN 1 ELSE 0 END),
                      created_at ASC, code ASC
           ) AS rn
      FROM redeem_code
  ) ranked WHERE rn = 1
);
```

> ⚠️ 如果某单有多张**都已被不同兑换人使用**，说明一码多单已经发生过，
> 先把这些订单号抄下来（`SELECT ... WHERE redeemed_at IS NOT NULL` 再按单分组），
> 人工确认后再执行删除——这种情况不能靠脚本静默裁决。

---

## 3. 建唯一索引（仅在「有重复数据、需手工干预」时执行）

如果第 2 步清出了重复行，Hibernate 的自动建索引可能已经先跑过并失败了。
此时停服后手工补建：

```sql
CREATE UNIQUE INDEX IF NOT EXISTS idx_web_pay_token_order_unique ON web_pay_token(out_trade_no);
CREATE UNIQUE INDEX IF NOT EXISTS idx_redeem_code_order_unique   ON redeem_code(out_trade_no);
```

失败通常意味着还有残留重复行（H2 会报 duplicate key）。

**验证索引确实建成了**（不要只看启动日志）：

```sql
SELECT index_name FROM information_schema.indexes
 WHERE table_name = 'WEB_PAY_TOKEN' AND index_type_name = 'INDEX';
-- 期望能看到 IDX_WEB_PAY_TOKEN_ORDER_UNIQUE_INDEX_E（或手工建的那个名字）

SELECT index_name FROM information_schema.indexes
 WHERE table_name = 'REDEEM_CODE';
-- 期望能看到 IDX_REDEEM_CODE_ORDER_UNIQUE_INDEX_B
```

> 这一步必须在**停服**状态下做：H2 文件库被应用进程独占，
> 带连接读会报 `Database may be already in use`。或者走应用自身导出快照再查
> （`/api/admin/backup` → 恢复到临时目录 → 查 information_schema）。

---

## 4. 新表由 Hibernate 自动创建

`entitlement_binding`（单一设备授权的绑定记录）是新表、只有主键与普通索引，
`ddl-auto: update` 会正常建出来。确认一下：

```sql
SELECT table_name FROM information_schema.tables WHERE table_name = 'ENTITLEMENT_BINDING';
-- 期望 1 行
```

---

## 5. 定价 ￥2.99

`application.yml` 里 `pay.products.pro_permanent.amount-fen` 已是 `299`，部署新 jar 即生效。

### 老订单：**不做兼容**（已决策，2026-11-28）

`isProEntitling` 用「订单金额 == 当前目录价」判定，所以按 ￥3.99 买过的订单
在找回时不再满足条件。这一点经确认后**有意保留**：

- 生产库里按 ￥3.99 成交的订单只有 **1 笔，是开发者自己的联调首单**
  （2026-11-26 真机真实付款），不存在需要服务的外部老用户；
- 为该单加一条「历史价豁免」判据，等于在资损入口上加一个**永久**分支，
  而它保护的对象数量是 1 且不需要被保护 —— 收益为负；
- 那笔订单的权益仍可人工处理（`/api/webpay/redeem` 可手工签发兑换码，
  或直接按交易记录补发凭证），不必为它改代码。

因此这条判据保持原样。**将来真出现了按旧价成交的外部订单**，正确做法是在
`isProEntitling` 里引入历史价表（而不是 `paidAt < 某时刻` 的时间窗判据 ——
时间窗会在下一次调价时又一次失效，且没法覆盖「同一时刻两种价格」的灰度期）。

`EntitlementPredicateTest.目录价变化后旧订单不再满足条件` 钉住了这个行为，
改判据时它会红。

---

## 6. 启动并验证

```bash
sudo systemctl start juge-pay
journalctl -u juge-pay -n 60 --no-pager | grep -E "配置自检|自检提醒|ERROR|entitlementReady"
```

必须是：

- `keyReady=true` `recoveryReady=true` `entitlementReady=true`
- **没有** 「webpay.enabled=false」那条 ERROR
- 没有 pid 缺失导致的启动失败（设备绑定后找回是换机唯一通道，prod 下缺 pid 现在直接拒绝启动）

功能验证（四条都不该是 nginx 的 HTML 404）：

```bash
curl -s https://puretxt.cn/api/admin/health
# → {"ok":true}

curl -s -o /dev/null -w '%{http_code}\n' -X POST https://puretxt.cn/api/webpay/create \
  -H 'Content-Type: application/json' -d '{"productId":"pro_permanent"}'
# → 200（已开闸）或 503（未开闸），不应是 404

curl -s -X POST https://puretxt.cn/api/webpay/redeem \
  -H 'Content-Type: application/json' -d '{"code":"x","deviceKey":"x"}'
# → 400 + JSON（CODE_INVALID / DEVICE_KEY_REQUIRED），不应是 HTML

curl -s -H "X-Admin-Token: $ADMIN_TOKEN" https://puretxt.cn/api/admin/health/detail
# → 含 recovery 段的完整指标；不带令牌应 403
```

---

## 7. 回滚

```bash
sudo systemctl stop juge-pay
cp /opt/juge/data/backups/paydb-<备份时间戳>.sql /tmp/restore.sql
java -cp h2.jar org.h2.tools.RunScript \
  -url "jdbc:h2:file:/opt/juge/data/paydb-restore" -user sa -password "$PAY_DB_PASSWORD" \
  -script /tmp/restore.sql
# 核对 pay_order 行数无误后替换回 PAY_DB_PATH 指向的文件
sudo systemctl start juge-pay
```

唯一索引不影响旧版本代码运行（旧代码不会写入冲突行），所以「只回滚 jar、
不回滚库」也是安全的；反过来「只回滚库、不回滚 jar」则会缺 `entitlement_binding` 表。
