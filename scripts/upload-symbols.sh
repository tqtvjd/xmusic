#!/usr/bin/env bash
# XMusic 可插拔 R8 符号表上传脚本（CI 独立步骤调用，不耦合 Gradle 构建）。

set -euo pipefail

VERSION_NAME="${XMUSIC_RELEASE_VERSION_NAME:?缺少 XMUSIC_RELEASE_VERSION_NAME}"
MAPPING_DIR="${XMUSIC_MAPPING_DIR:-composeApp/build/outputs/mapping/release}"
BUNDLE_ID="${XMUSIC_BUNDLE_ID:-com.xmusic.app}"

if [[ ! -f "${MAPPING_DIR}/mapping.txt" ]]; then
  echo "::warning::未找到 ${MAPPING_DIR}/mapping.txt，跳过符号表上传"
  exit 0
fi

uploaded=0

# --- 插件 1：Sentry（配置 SENTRY_AUTH_TOKEN / SENTRY_ORG / SENTRY_PROJECT 时自动启用）---
if [[ -n "${SENTRY_AUTH_TOKEN:-}" && -n "${SENTRY_ORG:-}" && -n "${SENTRY_PROJECT:-}" ]]; then
  if ! command -v sentry-cli >/dev/null 2>&1; then
    echo "正在安装 sentry-cli..."
    curl -sL https://sentry.io/get-cli/ | bash
  fi

  mapping_abs="$(cd "$MAPPING_DIR" && pwd)/mapping.txt"
  echo "正在上传 ${VERSION_NAME} 符号表至 Sentry (${SENTRY_ORG}/${SENTRY_PROJECT}, ${BUNDLE_ID})..."

  upload_args=(
    debug-files proguard upload
    --org "$SENTRY_ORG"
    --project "$SENTRY_PROJECT"
  )
  if [[ -n "${XMUSIC_SENTRY_PROGUARD_UUID:-}" ]]; then
    upload_args+=(--uuid "$XMUSIC_SENTRY_PROGUARD_UUID")
  fi
  upload_args+=("$mapping_abs")

  set +e
  sentry-cli "${upload_args[@]}"
  cmd_status=$?
  set -e
  if [[ "$cmd_status" -ne 0 ]]; then
    echo "::warning::Sentry 符号表上传未成功，请查看上方日志（mapping.txt 已保留在 Actions 私有产物中）"
    exit 1
  fi
  uploaded=1
fi

if [[ "$uploaded" -eq 0 ]]; then
  echo "本次未触发任何外部符号表上传插件，mapping.txt 已保留在 Actions 私有产物中。"
fi
