#!/usr/bin/env bash
# XMusic 可插拔 R8 符号表上传脚本（CI 独立步骤调用，不耦合 Gradle 构建）。
# 后续切换至 Sentry 等其他平台时，只需在此追加/替换对应分支，无需修改构建脚本。

set -euo pipefail

VERSION_NAME="${XMUSIC_RELEASE_VERSION_NAME:?缺少 XMUSIC_RELEASE_VERSION_NAME}"
MAPPING_DIR="${XMUSIC_MAPPING_DIR:-composeApp/build/outputs/mapping/release}"
BUNDLE_ID="${XMUSIC_BUNDLE_ID:-com.xmusic.app}"

if [[ ! -f "${MAPPING_DIR}/mapping.txt" ]]; then
  echo "::warning::未找到 ${MAPPING_DIR}/mapping.txt，跳过符号表上传"
  exit 0
fi

uploaded=0

# --- 插件 1：腾讯 Bugly（配置 XMUSIC_BUGLY_APP_ID 与 XMUSIC_BUGLY_APP_KEY 时自动启用）---
if [[ -n "${XMUSIC_BUGLY_APP_ID:-}" && -n "${XMUSIC_BUGLY_APP_KEY:-}" ]]; then
  jar_path=""
  if [[ -f "scripts/tools/buglyqq-upload-symbol.jar" ]]; then
    jar_path="scripts/tools/buglyqq-upload-symbol.jar"
  elif [[ -n "${XMUSIC_BUGLY_SYMBOL_JAR_URL:-}" ]]; then
    jar_path="${RUNNER_TEMP:-/tmp}/buglyqq-upload-symbol.jar"
    echo "正在下载 Bugly 符号表上传工具..."
    curl -fsSL -o "$jar_path" "$XMUSIC_BUGLY_SYMBOL_JAR_URL"
  fi

  if [[ -n "$jar_path" ]]; then
    mapping_abs="$(cd "$MAPPING_DIR" && pwd)/mapping.txt"
    echo "正在上传 ${VERSION_NAME} 符号表至 Bugly (${BUNDLE_ID})..."
    log_file="${RUNNER_TEMP:-/tmp}/bugly-symbol-upload.log"
    set +e
    java -jar "$jar_path" \
      -appid "$XMUSIC_BUGLY_APP_ID" \
      -appkey "$XMUSIC_BUGLY_APP_KEY" \
      -bundleid "$BUNDLE_ID" \
      -version "$VERSION_NAME" \
      -platform Android \
      -inputMapping "$mapping_abs" 2>&1 | tee "$log_file"
    cmd_status=${PIPESTATUS[0]}
    set -e
    if [[ "$cmd_status" -ne 0 ]] || grep -Eq 'plugin execute result status: failure|上传符号表出错' "$log_file"; then
      echo "::warning::Bugly 符号表上传未成功，请查看上方日志（mapping.txt 已保留在 Actions 私有产物中）"
      exit 1
    fi
    uploaded=1
  else
    echo "::notice::已配置 Bugly 凭证，但未提供 scripts/tools/buglyqq-upload-symbol.jar 或 XMUSIC_BUGLY_SYMBOL_JAR_URL，已跳过自动上传（mapping.txt 已归档在 Actions 产物中）。"
  fi
fi

# --- 未来扩展位：例如 Sentry（配置 SENTRY_AUTH_TOKEN / SENTRY_ORG / SENTRY_PROJECT 后调用 sentry-cli）---

if [[ "$uploaded" -eq 0 ]]; then
  echo "本次未触发任何外部符号表上传插件，mapping.txt 已保留在 Actions 私有产物中。"
fi
