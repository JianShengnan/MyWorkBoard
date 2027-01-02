#!/usr/bin/env bash
# 本地打包部署包：使用 git archive 仅打包已提交源码，避免误将 .env / 私钥 / node_modules / 临时文件打入归档
set -euo pipefail
cd "$(dirname "$0")/.."

PKG="salary-tracker-deploy-$(date +%Y%m%d-%H%M).tar.gz"
git archive --format=tar.gz -o "$PKG" HEAD

echo "打包完成: $(pwd)/$PKG"
ls -lh "$PKG" | awk '{print $5, $9}'
