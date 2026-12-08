#!/usr/bin/env bash
set -Eeuo pipefail

# 只允许发布工作流上传的指定版本，不接受任意文件路径。
component=${1:-}
revision=${2:-}
[[ "$component" == frontend || "$component" == backend || "$component" == web ]] || exit 2
[[ "$revision" =~ ^[0-9a-f]{40}$ ]] || exit 2
[[ $EUID == 0 ]] || { echo '请通过 sudo 运行部署命令。'; exit 2; }

source /etc/acgbox/deploy.env
incoming="/var/lib/acgbox-deploy/incoming/$component/$revision"
release="/opt/acgbox/releases/$component/$revision-$(date +%Y%m%d%H%M%S)"
exec 9>"/run/lock/acgbox-$component.lock"
flock -w 300 9
[[ -d "$incoming" && ! -L "$incoming" ]] || exit 2
install -d -m 700 "$release"

check_backend() {
    local code
    for ((attempt=0; attempt<45; attempt++)); do
        code=$(curl --noproxy '*' -s -o /dev/null -w '%{http_code}' --max-time 3 "$BACKEND_CHECK_URL") || true
        if [[ "$code" == 401 ]] && [[ "$(docker inspect -f '{{.State.Running}}' "$BACKEND_CONTAINER")" == true ]]; then
            return 0
        fi
        sleep 2
    done
    return 1
}

if [[ "$component" == frontend || "$component" == web ]]; then
    site_root=$FRONTEND_ROOT
    site_host=$FRONTEND_HOST
    site_check_url=$FRONTEND_CHECK_URL
    if [[ "$component" == web ]]; then
        # 兼容已有 deploy.env，用户端独立使用 8082 站点和发布记录。
        site_root=${WEB_ROOT:-/www/wwwroot/acgbox-web}
        site_host=${WEB_HOST:-$FRONTEND_HOST}
        site_check_url=${WEB_CHECK_URL:-http://127.0.0.1:8082/anime}
    fi
    [[ -f "$incoming/index.html" && -f "$site_root/index.html" ]] || exit 2
    # 保留完整旧版本；资源先上传，入口最后原子替换，旧哈希资源继续保留。
    mkdir "$release/previous" "$release/new"
    rsync -a "$site_root/" "$release/previous/"
    if [[ "$component" == web ]]; then
        [[ -z "$(find "$incoming" ! -type f ! -type d -print -quit)" ]] || { echo '上传内容包含非普通文件，停止发布。'; exit 2; }
        # 只把常规文件复制到 root 管理的快照；保留宝塔创建的站点控制文件。
        rsync -rlt --exclude='/.user.ini' --exclude='/.htaccess' "$incoming/" "$release/new/"
        [[ -f "$release/new/index.html" ]] || exit 2
    else
        rsync -a --no-owner --no-group "$incoming/" "$release/new/"
    fi
    [[ -z "$(find "$release/new" ! -type f ! -type d -print -quit)" ]] || { echo '上传内容包含非普通文件，停止发布。'; exit 2; }
    rollback_frontend() {
        trap - ERR HUP INT TERM
        echo '前端发布失败，恢复旧页面。'
        rsync -a --exclude=index.html "$release/previous/" "$site_root/"
        install -m 644 "$release/previous/index.html" "$site_root/.index-rollback.html"
        mv -f "$site_root/.index-rollback.html" "$site_root/index.html"
        exit 1
    }
    trap rollback_frontend ERR HUP INT TERM
    rsync -a --chmod=D755,F644 --exclude=index.html "$release/new/" "$site_root/"
    install -m 644 "$release/new/index.html" "$site_root/.index-$revision.html"
    mv -f "$site_root/.index-$revision.html" "$site_root/index.html"
    curl --noproxy '*' -fsS --max-time 10 -H "Host: $site_host" \
        -H 'Cache-Control: no-cache' "$site_check_url" -o "$release/served.html"
    cmp "$release/new/index.html" "$release/served.html"
    trap - ERR HUP INT TERM
else
    [[ -f "$incoming/acgbox-app-0.0.1-SNAPSHOT.jar" && -f "$BACKEND_JAR" ]] || exit 2
    # 沿用当前容器的网络、私有配置和启动命令，确认部署文件确实挂载给它。
    jar_source=$(docker inspect -f '{{range .Mounts}}{{if eq .Destination "/app/acgbox-app-0.0.1-SNAPSHOT.jar"}}{{.Source}}{{end}}{{end}}' "$BACKEND_CONTAINER")
    [[ "$jar_source" == "$BACKEND_JAR" ]] || { echo '现有容器的 JAR 挂载与部署配置不一致。'; exit 2; }
    [[ "$(docker inspect -f '{{.State.Running}}' "$BACKEND_CONTAINER")" == true ]] || { echo '现有容器未运行，停止发布。'; exit 2; }
    install -m 644 "$BACKEND_JAR" "$release/previous.jar"
    cp -P "$incoming/acgbox-app-0.0.1-SNAPSHOT.jar" "$release/new.jar"
    [[ -f "$release/new.jar" && ! -L "$release/new.jar" ]] || exit 2
    rollback_backend() {
        trap - ERR HUP INT TERM
        echo '后端发布失败，恢复旧 JAR。'
        docker stop -t 30 "$BACKEND_CONTAINER" || true
        install -m 644 "$release/previous.jar" "$BACKEND_JAR"
        docker start "$BACKEND_CONTAINER"
        if ! check_backend; then echo '旧版本未恢复，请检查容器日志。'; fi
        exit 1
    }
    trap rollback_backend ERR HUP INT TERM
    docker stop -t 30 "$BACKEND_CONTAINER"
    # 在容器停止时原位替换，保留文件挂载关系，随后重新启动原容器。
    cat "$release/new.jar" > "$BACKEND_JAR"
    docker start "$BACKEND_CONTAINER"
    check_backend
    trap - ERR HUP INT TERM
fi
printf '%s\n' "$revision" > "/opt/acgbox/releases/$component/current-revision"
echo "$component 发布完成：$revision"
