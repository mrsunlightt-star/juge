#!/usr/bin/env bash
#
# 手动触发一次 lkl-pay-server 的数据库备份，并验证产物。
#
# ⚠️ 备份本身**跑在应用进程内**（DatabaseBackupService 的 @Scheduled 每日 03:00），
#    不在这个脚本里。原因：H2 文件库被应用独占，另一个 JVM 打开同一个 .mv.db 会直接
#    失败 —— 实测：
#      Database may be already in use: ".../paydb.mv.db".
#      Possible solutions: close all other connection(s); use the server mode [90020-240]
#    所以「外部 hot backup」和「运行中 cp」两种做法都拿不到一致快照。
#
# 本脚本的职责因此变成两件事：
#   1. 手动触发一次应用内备份（走 HTTP 管理端点，由应用执行 SCRIPT TO）
#   2. 校验备份目录里确实有当天的新文件；没有就非零退出
#
# 用法：
#   ./backup-db.sh                    # 触发 + 校验
#   ./backup-db.sh --check-only       # 只校验有没有新鲜备份（给监控/cron 用）
#
# 环境变量：
#   BACKUP_URL   管理端点地址，默认 http://127.0.0.1:8081/api/admin/backup
#                （2026-12-07 起 nginx 对公网 /api/admin/ 一律 404，只能走本机回环）
#   BACKUP_DIR   备份目录，默认 /opt/juge/data/backups（与 application.yml 的 juge.backup.dir 一致）
#   MAX_AGE_MIN  判定「新鲜」的最大分钟数，默认 90（一天一次备份，留足余量）
#   ADMIN_TOKEN  管理端点令牌，与 setenv 里的同名变量一致。
#                端点要求 `X-Admin-Token` 头；**不带它必然 403**——
#                早先本脚本完全没发这个头，于是 `./backup-db.sh` 的「触发」模式
#                在任何部署上都只会打印「备份端点返回 HTTP 403」，
#                而 --check-only 又因为从来没有备份而必然失败，形成「双头都红」的假象。
#                手动跑之前先 `source setenv`（或 set -a; . ../setenv; set +a）。

set -euo pipefail

BACKUP_URL="${BACKUP_URL:-http://127.0.0.1:8081/api/admin/backup}"
BACKUP_DIR="${BACKUP_DIR:-/opt/juge/data/backups}"
MAX_AGE_MIN="${MAX_AGE_MIN:-90}"
MODE="${1:-}"

log() { printf '%s %s\n' "$(date '+%Y-%m-%d %H:%M:%S')" "$*"; }
die() { log "错误：$*" >&2; exit 1; }

verify_fresh() {
  [[ -d "$BACKUP_DIR" ]] || die "备份目录不存在：$BACKUP_DIR"
  local newest
  newest="$(find "$BACKUP_DIR" -maxdepth 1 -type f -name 'paydb-*.sql' -print0 2>/dev/null \
            | xargs -0 ls -t 2>/dev/null | head -1 || true)"
  [[ -n "$newest" ]] || die "备份目录里没有任何 paydb-*.sql —— 备份从未成功过"

  local age_min
  age_min=$(( ( $(date +%s) - $(stat -c %Y "$newest" 2>/dev/null || stat -f %m "$newest") ) / 60 ))
  local size
  size="$(stat -c %s "$newest" 2>/dev/null || stat -f %z "$newest")"

  [[ "$size" -gt 0 ]] || die "最新备份是空文件：$newest"
  if [[ "$age_min" -gt "$MAX_AGE_MIN" ]]; then
    die "最新备份已有 ${age_min} 分钟未更新（阈值 ${MAX_AGE_MIN}）：$newest"
  fi
  log "备份新鲜 OK：${newest}（${size} 字节，${age_min} 分钟前）"
}

if [[ "$MODE" == "--check-only" ]]; then
  verify_fresh
  exit 0
fi

if [[ -z "${ADMIN_TOKEN:-}" ]]; then
  # 提前失败并说清原因：否则 curl 会拿到 403，而 403 看起来像「令牌错了」，
  # 实际是这个进程根本没拿到令牌（systemd 下由 EnvironmentFile 提供）。
  die "ADMIN_TOKEN 为空：管理端点要求 X-Admin-Token。请先 source setenv，或确认 unit 的 EnvironmentFile 已加载"
fi

log "触发应用内备份：$BACKUP_URL"
if ! command -v curl >/dev/null 2>&1; then
  die "缺少 curl，无法触发备份；可用 --check-only 只做校验"
fi

http_code="$(curl -s -o /tmp/juge-backup-resp.$$ -w '%{http_code}' \
  -X POST -H "X-Admin-Token: ${ADMIN_TOKEN:-}" "$BACKUP_URL" || echo 000)"
body="$(cat /tmp/juge-backup-resp.$$ 2>/dev/null || true)"
rm -f /tmp/juge-backup-resp.$$

if [[ "$http_code" != "200" ]]; then
  die "备份端点返回 HTTP ${http_code}：${body}"
fi
log "端点响应：$body"

verify_fresh
log "备份完成"
