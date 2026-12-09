#!/usr/bin/env bash
# notes-agent-service 一键部署（在服务器 root 下执行）
# 用法：
#   1) 先填 key：  echo "DEEPSEEK_API_KEY=sk-xxx" >> /etc/notes-agent.env   （脚本首次会自动建文件）
#   2) 或者直接跑，跑完再编辑 /etc/notes-agent.env 填 key，然后 systemctl restart notes-agent
# 变量：PORT=8090（默认）、JAR_URL（默认取 GitHub Release 最新版）
set -euo pipefail

APP=notes-agent
PORT=${PORT:-8090}
JAR_URL=${JAR_URL:-https://github.com/GeSangPengCuo/notes-agent-service/releases/download/v1.0.0/notes-agent-service-1.0.0.jar}
DIR=/opt/$APP

[ "$(id -u)" = "0" ] || { echo "请用 root 执行（宝塔终端默认就是 root）"; exit 1; }

echo "==> 1/5 准备目录"
mkdir -p "$DIR/data"

echo "==> 2/5 检查 Java 版本（需要 21+）"
JAVA_BIN="$(command -v java || true)"
NEED=1
if [ -n "$JAVA_BIN" ]; then
  V=$("$JAVA_BIN" -version 2>&1 | head -1 | sed -E 's/.*"([0-9]+).*/\1/')
  echo "    当前 java $V"
  [ "${V:-0}" -ge 21 ] && NEED=0
fi
if [ "$NEED" = "1" ]; then
  ARCH=x64; [ "$(uname -m)" = "aarch64" ] && ARCH=aarch64
  echo "    下载 Temurin JRE 21 ($ARCH) ..."
  curl -fL --retry 3 -o /tmp/jre21.tar.gz \
    "https://api.adoptium.net/v3/binary/latest/21/ga/linux/${ARCH}/jre/hotspot/normal/eclipse"
  mkdir -p "$DIR/jre"
  tar -xzf /tmp/jre21.tar.gz -C "$DIR/jre" --strip-components=1
  JAVA_BIN="$DIR/jre/bin/java"
fi
echo "    使用 $JAVA_BIN"

echo "==> 3/5 下载 jar"
curl -fL --retry 3 -o "$DIR/app.jar" "$JAR_URL"

echo "==> 4/5 写配置与 systemd"
if [ ! -f /etc/notes-agent.env ]; then
  cat > /etc/notes-agent.env <<EOF
DEEPSEEK_API_KEY=
JWT_SECRET=$(head -c 32 /dev/urandom | base64 | tr -d '\n')
EOF
  chmod 600 /etc/notes-agent.env
  echo "    已生成 /etc/notes-agent.env（key 待填）"
fi

cat > /etc/systemd/system/$APP.service <<EOF
[Unit]
Description=notes-agent-service
After=network.target

[Service]
Type=simple
EnvironmentFile=/etc/notes-agent.env
WorkingDirectory=$DIR
ExecStart=$JAVA_BIN -Xms256m -Xmx512m -jar $DIR/app.jar --server.port=$PORT
Restart=always
RestartSec=5

[Install]
WantedBy=multi-user.target
EOF

systemctl daemon-reload
systemctl enable "$APP" >/dev/null 2>&1 || true
systemctl restart "$APP"
sleep 10
systemctl --no-pager --lines=5 status "$APP" || true

echo "==> 5/5 本机健康检查"
curl -fsS "http://127.0.0.1:$PORT/api/health" && echo || echo "健康检查失败，请查看：journalctl -u $APP -n 50"

cat <<TXT

-------------- 最后一步：把 /agent/ 反代到 nginx --------------
如果服务器是宝塔：网站 → 找到本站 → 设置 → 配置文件，
在 server { } 内、其他 location 旁边插入：

location /agent/ {
    proxy_pass http://127.0.0.1:$PORT/;
    proxy_http_version 1.1;
    proxy_set_header Host \$host;
    proxy_set_header X-Real-IP \$remote_addr;
    proxy_buffering off;          # SSE 必须关，否则流式会被攒着一次性吐出
    proxy_cache off;
    proxy_read_timeout 300s;
}

保存后重载 nginx（宝塔会自动 reload），再访问：
  http://8.162.2.83/agent/api/health
TXT
