# 交接：在 Claude Code 中完成 1.4.0 发版（2026-12-11）

## 先读

1. `AGENTS.md`（协作规则：需要取舍先停下来问）
2. `docs/上线前审查报告-2026-12-11.md`
3. `docs/上线前检查修复记录-2026-12-11.md`

## 当前状态

- 工作区：`versionCode 5 / versionName 1.4.0`，约 75 个变更/未跟踪文件，**尚未提交**。
- 服务端：本轮代码已在 Linux 沙箱用 JDK 21 跑过
  `./mvnw -B -ntp test` → **141 tests / 0 failures**；
  已执行 `-DskipTests package`，产物在
  `lkl-pay-server/target/lkl-pay-server-0.0.1-SNAPSHOT.jar`（约 104 MB，平台无关）。
- App：**未跑单测/lint/构建**。当前 Mac 的 `java -version` 是 JDK 25，
  CI 用的是 JDK 21；建议先切 21：
  `export JAVA_HOME="$(/usr/libexec/java_home -v 21)"`
  或使用 `/Applications/Android Studio.app/Contents/jbr/Contents/Home`。
- 官网：`pay-result.js` 已重新指纹为 `pay-result.00a30c07.js`；
  `juge-website/version.json` 仍是 1.3.0，等新 APK 构建后由 `release.sh` 写。
- `juge-website/privacy-harmony.html`、`软著登记材料/archive/` 等未跟踪文件是否入库/上线，
  需要用户决定；不要直接 `git add -A`。

## 下一步

### 1. App 单测 + lint

```bash
cd /Users/sunqiqi/ans
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
./gradlew :app:testDebugUnitTest --continue
./gradlew :app:lintDebug --continue
```

若 `MainUiBaselineTest` 因底部 inset / 占位文字变化报红：先看
`app/build/ui-shots/*.png`，确认符合预期后删
`app/src/test/resources/ui-baseline/main.tsv` 与 `main/`，跑两次测试重新生成。
`PrivacyDialogUiBaselineTest` 本轮不应变化。

### 2. 提交与 CI

按 `git status` 逐个确认要提交的文件（重点：新的
`juge-website/assets/js/pay-result.00a30c07.js`、新增的三个测试文件、docs 修复记录）。
排除 `软著登记材料/` 与未决定的 `privacy-harmony.html`。
提交后 `git push origin main`，等四个 CI job 全绿。

### 3. 构建与发布

按 `docs/上线前检查修复记录-2026-12-11.md` 和先前对话中的发版手册执行：

```bash
./gradlew :app:clean :app:assembleRelease
# aapt2/apksigner 校验 5 / 1.4.0
cd juge-website && ./release.sh
# 提交 version.json 后 push
# 服务端：备份 DB → 上传 target/lkl-pay-server-0.0.1-SNAPSHOT.jar →
#        install 到 /opt/juge/lkl-pay-server/app.jar（保留 app.jar.prev）→ restart
cd juge-website && ./deploy.sh
```

## 已知未闭环

- P2-5 首启隐私摘要措辞**已改**（第 3 条限定“本应用自身”、第 5 条补支付宝 SDK 设备信息），
  但 `privacy.tsv` 像素基线需在本地重建：删 `app/src/test/resources/ui-baseline/privacy.tsv`
  与 `privacy/`，跑 `PrivacyDialogUiBaselineTest` 两次，人工确认 `app/build/ui-shots/` 后提交。
- 完整凭证**已按方案 A 落地**：App 先本地验签 + 设备比对，再提交服务端确认订单仍为 PAID；
  退款单会被服务端拒绝。结果页通过购买链接的 `dk` 参数拿到设备标识并展示完整凭证。
  服务端新增 `pay_order.checkout_device_key_hash` 列（`ddl-auto=update` 自动加），
  发版前需在测试库跑一遍升级。
- 公开仓库历史中的真机备份仍按 12-07 决策保留。
- 依赖升级、instrumented 测试、测试接缝按报告排到发版后。

## 约束

- 任何生产部署、退款、`git push`、历史重写、删除线上文件前先让用户确认。
- 需要产品取舍（退款条款、隐私文案、付费墙策略）时停下来汇报，不要自行决定。
