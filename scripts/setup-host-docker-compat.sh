#!/usr/bin/env bash
# FORGE AI LAB 砺器 · 宿主机基座与 Docker/Podman 多发行版兼容检测与初始化脚本
# 支持发行版：
#   - Ubuntu (20.04 / 22.04 / 24.04)
#   - Debian (11 / 12)
#   - Rocky Linux (8 / 9)
#   - openEuler (22.03 LTS / 24.03 LTS，支持 docker-engine 与 podman-docker)
#   - 银河麒麟高级服务器操作系统 V11 / V10 SP3 (Kylin V11，支持 x86_64 / aarch64 / loongarch64 与 KYSEC 核查)
#
# 用法：
#   bash scripts/setup-host-docker-compat.sh            # 只读巡检（默认）
#   sudo bash scripts/setup-host-docker-compat.sh --apply  # 授权 lqedu 宿主机基座访问 Docker Socket 并生成 systemd 配置

set -euo pipefail

MODE="check"
CONSOLE_USER="${LQEDU_CONSOLE_USER:-lqedu}"
CONSOLE_DIR="${LQEDU_CONSOLE_DIR:-/opt/lqedu-console}"

for arg in "$@"; do
  case "$arg" in
    --check|--check-only) MODE="check" ;;
    --apply) MODE="apply" ;;
    -h|--help)
      echo "用法: $0 [--check | --apply]"
      exit 0
      ;;
    *)
      echo "未知参数: $arg" >&2
      exit 1
      ;;
  esac
done

ARCH="$(uname -m)"
OS_FAMILY="unknown"
OS_PRETTY="$(uname -s)"
OS_VERSION=""

if [[ -f /etc/os-release ]]; then
  # shellcheck disable=SC1091
  source /etc/os-release
  OS_PRETTY="${PRETTY_NAME:-${NAME:-Linux}}"
  OS_VERSION="${VERSION_ID:-}"
  ID_LOWER="$(echo "${ID:-}" | tr '[:upper:]' '[:lower:]')"
  case "$ID_LOWER" in
    ubuntu) OS_FAMILY="ubuntu" ;;
    debian) OS_FAMILY="debian" ;;
    rocky) OS_FAMILY="rocky" ;;
    openeuler*) OS_FAMILY="openeuler" ;;
    kylin*) OS_FAMILY="kylin" ;;
    *)
      if [[ -f /etc/kylin-release ]]; then
        OS_FAMILY="kylin"
      elif [[ -f /etc/openEuler-release ]]; then
        OS_FAMILY="openeuler"
      else
        OS_FAMILY="${ID_LOWER:-linux-other}"
      fi
      ;;
  esac
elif [[ -f /etc/kylin-release ]]; then
  OS_FAMILY="kylin"
  OS_PRETTY="$(cat /etc/kylin-release)"
elif [[ -f /etc/openEuler-release ]]; then
  OS_FAMILY="openeuler"
  OS_PRETTY="$(cat /etc/openEuler-release)"
fi

echo "============================================================"
echo " FORGE AI LAB 砺器 · 宿主机基座 Docker 兼容性诊断"
echo "============================================================"
echo "操作系统   : ${OS_PRETTY} (family=${OS_FAMILY}, version=${OS_VERSION:-N/A})"
echo "CPU 架构   : ${ARCH}"

case "$OS_FAMILY" in
  ubuntu|debian|rocky|openeuler|kylin)
    echo "发行版兼容 : [PASS] 官方认证支持发行版"
    ;;
  *)
    echo "发行版兼容 : [WARN] 非官方认证发行版（标准 Linux Docker Socket 仍可尝试兼容）"
    ;;
esac

# 1. cgroup 版本
if [[ -f /sys/fs/cgroup/cgroup.controllers ]]; then
  echo "Cgroup     : cgroup v2"
else
  echo "Cgroup     : cgroup v1"
fi

# 2. SELinux / 银河麒麟 KYSEC 检测
if [[ -f /sys/fs/selinux/enforce ]]; then
  SE_VAL="$(cat /sys/fs/selinux/enforce 2>/dev/null || echo 0)"
  if [[ "$SE_VAL" == "1" ]]; then
    echo "SELinux    : [WARN] Enforcing（请确保容器挂载卷使用 :Z 或为 lqedu 放行 Docker Socket 访问）"
  else
    echo "SELinux    : Permissive"
  fi
else
  echo "SELinux    : Disabled / N/A"
fi

if [[ "$OS_FAMILY" == "kylin" ]]; then
  if command -v getstatus >/dev/null 2>&1; then
    KY_OUT="$(getstatus 2>/dev/null | tr '\n' ' ' || true)"
    echo "银河麒麟KYSEC: ${KY_OUT}"
    echo "  -> 若开启强制执行控制，请为基座 JAR 赋权："
    echo "     sudo kysec_set -n exectl -v verified ${CONSOLE_DIR}/lqedu-console-api-0.1.0-exec.jar"
  elif [[ -f /sys/kernel/security/kysec/status ]]; then
    echo "银河麒麟KYSEC: $(cat /sys/kernel/security/kysec/status 2>/dev/null || echo unknown)"
  else
    echo "银河麒麟KYSEC: 未启用或未检测到 getstatus"
  fi
fi

# 3. 探测容器引擎 Socket（兼容 Docker 与 openEuler/Rocky/Kylin 的 Podman 兼容 Socket）
ACTIVE_SOCKET=""
RUNTIME_KIND="unavailable"
for sock in \
  "${LQEDU_DOCKER_SOCKET:-/var/run/docker.sock}" \
  "/var/run/docker.sock" \
  "/run/docker.sock" \
  "/var/run/docker/docker.sock" \
  "/run/podman/podman.sock" \
  "/var/run/podman/podman.sock"; do
  if [[ -S "$sock" ]]; then
    ACTIVE_SOCKET="$sock"
    if [[ "$sock" == *podman* ]]; then
      RUNTIME_KIND="podman-compat"
    else
      RUNTIME_KIND="docker"
    fi
    break
  fi
done

if [[ -n "$ACTIVE_SOCKET" ]]; then
  echo "容器 Socket: [PASS] ${ACTIVE_SOCKET} (runtime=${RUNTIME_KIND})"
elif [[ -S /var/run/isulad.sock ]]; then
  echo "容器 Socket: [FAIL] 检测到 openEuler iSulad (/var/run/isulad.sock)，但未发现 Docker/Podman 兼容 Socket"
  echo "  -> 建议安装并启用 docker-engine 或 podman-docker："
  echo "     sudo dnf install -y docker-engine && sudo systemctl enable --now docker"
  echo "     # 或启用 Podman Docker 兼容接口："
  echo "     sudo dnf install -y podman podman-docker && sudo systemctl enable --now podman.socket"
else
  echo "容器 Socket: [WARN] 未检测到运行中的 Docker/Podman Socket"
  case "$OS_FAMILY" in
    ubuntu|debian)
      echo "  -> 安装指引: sudo apt-get update && sudo apt-get install -y docker.io docker-compose-v2 && sudo systemctl enable --now docker"
      ;;
    rocky)
      echo "  -> 安装指引: sudo dnf config-manager --add-repo https://download.docker.com/linux/centos/docker-ce.repo && sudo dnf install -y docker-ce docker-compose-plugin && sudo systemctl enable --now docker"
      ;;
    openeuler)
      echo "  -> 安装指引: sudo dnf install -y docker-engine docker-compose && sudo systemctl enable --now docker"
      ;;
    kylin)
      echo "  -> 安装指引: sudo dnf install -y docker docker-compose && sudo systemctl enable --now docker"
      echo "     （银河麒麟 V11 若内置 podman，可执行: sudo systemctl enable --now podman.socket）"
      ;;
  esac
fi

# 4. 检测 Compose 命令（兼容 v2 插件与旧版 docker-compose）
if command -v docker >/dev/null 2>&1 && docker compose version >/dev/null 2>&1; then
  echo "Compose    : [PASS] $(docker compose version 2>/dev/null | head -n 1)"
elif command -v docker-compose >/dev/null 2>&1; then
  echo "Compose    : [PASS] $(docker-compose version 2>/dev/null | head -n 1)"
else
  echo "Compose    : [WARN] 未检测到 docker compose / docker-compose"
fi

# 5. 检测 JDK 21 路径
JAVA_BIN=""
for candidate in \
  "${JAVA_HOME:-}/bin/java" \
  /usr/lib/jvm/java-21-openjdk*/bin/java \
  /usr/lib/jvm/temurin-21*/bin/java \
  /opt/jdk-21*/bin/java \
  "$(command -v java 2>/dev/null || true)"; do
  if [[ -n "$candidate" && -x "$candidate" ]]; then
    if "$candidate" -version 2>&1 | grep -Eq 'version "(21|22|23|24|25)\.'; then
      JAVA_BIN="$candidate"
      break
    fi
  fi
done

if [[ -n "$JAVA_BIN" ]]; then
  echo "Java 运行时: [PASS] ${JAVA_BIN} ($("$JAVA_BIN" -version 2>&1 | head -n 1))"
else
  echo "Java 运行时: [WARN] 未检测到 JDK 21+（openEuler/Kylin V11 可安装 java-21-openjdk）"
fi

if [[ "$MODE" != "apply" ]]; then
  echo "------------------------------------------------------------"
  echo "当前为只读巡检模式。如需自动创建 ${CONSOLE_USER} 用户、授权 Socket 并写入 systemd drop-in，请执行："
  echo "  sudo bash $0 --apply"
  exit 0
fi

# ==================== --apply 执行阶段 ====================
if [[ "$(id -u)" -ne 0 ]]; then
  echo "ERROR: --apply 模式需要 root 权限（请使用 sudo 运行）" >&2
  exit 1
fi

echo "------------------------------------------------------------"
echo "开始应用多系统宿主机兼容配置..."

if ! id -u "$CONSOLE_USER" >/dev/null 2>&1; then
  useradd -r -s /sbin/nologin "$CONSOLE_USER"
  echo "[OK] 已创建系统服务用户 ${CONSOLE_USER}"
fi

mkdir -p "${CONSOLE_DIR}/data" "${CONSOLE_DIR}/logs"
chown -R "${CONSOLE_USER}:${CONSOLE_USER}" "${CONSOLE_DIR}"

# 确保 docker 组存在并将 lqedu 加入对应容器组
if getent group docker >/dev/null 2>&1; then
  usermod -aG docker "$CONSOLE_USER"
  echo "[OK] 已将 ${CONSOLE_USER} 加入 docker 组"
fi

if [[ -n "$ACTIVE_SOCKET" ]]; then
  SOCK_GROUP="$(stat -c '%G' "$ACTIVE_SOCKET" 2>/dev/null || true)"
  if [[ -n "$SOCK_GROUP" && "$SOCK_GROUP" != "root" ]] && getent group "$SOCK_GROUP" >/dev/null 2>&1; then
    usermod -aG "$SOCK_GROUP" "$CONSOLE_USER"
    echo "[OK] 已将 ${CONSOLE_USER} 加入 Socket 属组 ${SOCK_GROUP}"
  fi
  if command -v setfacl >/dev/null 2>&1; then
    setfacl -m "u:${CONSOLE_USER}:rw" "$ACTIVE_SOCKET" || true
    echo "[OK] 已通过 POSIX ACL 授予 ${CONSOLE_USER} 对 ${ACTIVE_SOCKET} 的读写权限"
  fi
fi

# 写入 systemd override drop-in，自动适配本机 JDK 21 与活动 Socket 路径
DROPIN_DIR="/etc/systemd/system/lqedu-console-api.service.d"
mkdir -p "$DROPIN_DIR"
{
  echo "[Service]"
  if [[ -n "$ACTIVE_SOCKET" ]]; then
    echo "Environment=LQEDU_DOCKER_SOCKET=${ACTIVE_SOCKET}"
  fi
  if [[ -n "$JAVA_BIN" ]]; then
    echo "ExecStart="
    echo "ExecStart=${JAVA_BIN} -XX:+UseContainerSupport -Xms256m -Xmx512m -Dfile.encoding=UTF-8 -jar ${CONSOLE_DIR}/lqedu-console-api-0.1.0-exec.jar"
  fi
} > "${DROPIN_DIR}/10-host-compat.conf"
echo "[OK] 已生成 systemd 兼容配置 ${DROPIN_DIR}/10-host-compat.conf"

if command -v systemctl >/dev/null 2>&1; then
  systemctl daemon-reload || true
fi

if [[ -n "$ACTIVE_SOCKET" ]] && command -v curl >/dev/null 2>&1; then
  if su -s /bin/sh "$CONSOLE_USER" -c "curl -fsS --unix-socket '${ACTIVE_SOCKET}' http://localhost/version >/dev/null" 2>/dev/null; then
    echo "[PASS] 已实测 ${CONSOLE_USER} 用户可通过 ${ACTIVE_SOCKET} 正常调用容器引擎 API"
  else
    echo "[WARN] ${CONSOLE_USER} 访问 ${ACTIVE_SOCKET} 未通过，请检查 SELinux/KYSEC 策略或重启服务生效"
  fi
fi

echo "宿主机基座兼容配置完成！"
