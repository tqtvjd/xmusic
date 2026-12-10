#!/bin/sh
# XMusic UI 原型先行通用校验脚本
# 用法：check-ui-prototype.sh <变更文件列表文件> <提交/PR信息文件>

FILES_FILE="$1"
MSG_FILE="$2"

if [ -z "$FILES_FILE" ] || [ -z "$MSG_FILE" ]; then
  echo "用法: $0 <变更文件列表文件> <提交信息文件>" >&2
  exit 2
fi

# 1. 若提交或 PR 信息包含 [skip-proto]，则跳过检查
if grep -qF "[skip-proto]" "$MSG_FILE"; then
  exit 0
fi

# 2. 若无变更文件，直接放行
if [ ! -s "$FILES_FILE" ]; then
  exit 0
fi

# 3. 匹配 UI 改动文件：
#    - feature/** 或 composeApp/src/**/ui/** 下的 *Screen.kt|*Sheet.kt|*Section.kt|*Bar.kt|*Components.kt|*Theme*.kt|*Color*.kt
#    - composeApp/src/androidMain/res/**
UI_FILES=$(grep -E '^(feature/.*/.*(Screen|Sheet|Section|Bar|Components|Theme.*|Color.*)\.kt|composeApp/src/.*/ui/.*(Screen|Sheet|Section|Bar|Components|Theme.*|Color.*)\.kt|composeApp/src/androidMain/res/.*)$' "$FILES_FILE" || true)

if [ -z "$UI_FILES" ]; then
  exit 0
fi

# 4. 检查变更列表是否包含 docs/ui-prototype/ 下的改动
PROTO_FILES=$(grep -E '^docs/ui-prototype/' "$FILES_FILE" || true)

if [ -z "$PROTO_FILES" ]; then
  echo ""
  echo "❌ [UI 原型门禁] 校验失败：检测到 UI 文件改动，但未包含 docs/ui-prototype/ 的原型同步。"
  echo ""
  echo "命中的 UI 文件："
  printf '%s\n' "$UI_FILES" | sed 's/^/  - /'
  echo ""
  echo "请按以下方式处理："
  echo "  1. 先在 docs/ui-prototype/ 更新 HTML 原型并一同提交；"
  echo "  2. 若本次仅为纯逻辑调整（不涉及视觉/交互变化），请在提交信息中加入 [skip-proto] 并简述原因。"
  echo ""
  exit 1
fi

exit 0
