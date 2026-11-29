# 宝塔 Nginx 后端 API 反向代理部署文档

## 问题现象

前端登录请求浏览器侧显示为：

```text
https://edu.sec.hn.cn/api/auth/login
```

这是正常的 Next.js 前端 Route Handler 地址。该接口会在前端服务端继续请求后端：

```text
https://eduspi.sec.hn.cn/api/auth/password-login
```

当前 `eduspi.sec.hn.cn` 的宝塔 Nginx 配置没有 `location /api/` 反向代理，Nginx 会按静态目录 `/www/wwwroot/lqedu-server` 查找 `/api/auth/password-login` 文件，因此返回 `openresty 404`。

## 修改位置

宝塔面板站点配置：

```text
/www/server/panel/vhost/nginx/lqeduBack-0.conf
```

将下面配置放入现有文件的 `#PROXY-LOCAl-START` 与 `#PROXY-LOCAl-END` 之间。

## 需要加入的配置

```nginx
    #PROXY-LOCAl-START 代理本地服务的相关配置
    location ^~ /api/ {
        proxy_pass http://127.0.0.1:8080;
        proxy_http_version 1.1;

        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_set_header X-Forwarded-Host $host;
        proxy_set_header X-Forwarded-Port $server_port;

        proxy_set_header Upgrade $http_upgrade;
        proxy_set_header Connection "upgrade";

        proxy_connect_timeout 10s;
        proxy_send_timeout 60s;
        proxy_read_timeout 60s;
        proxy_buffering off;
    }
    #PROXY-LOCAl-END
```

注意：`proxy_pass http://127.0.0.1:8080;` 末尾不能加 `/`。如果写成 `proxy_pass http://127.0.0.1:8080/;`，Nginx 会把 `/api/auth/password-login` 转成 `/auth/password-login`，后端仍然无法匹配。

## 完整放置示例

在你当前配置中找到这一段：

```nginx
    #PROXY-LOCAl-START 代理本地服务的相关配置
    
    #PROXY-LOCAl-END
```

替换为：

```nginx
    #PROXY-LOCAl-START 代理本地服务的相关配置
    location ^~ /api/ {
        proxy_pass http://127.0.0.1:8080;
        proxy_http_version 1.1;

        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_set_header X-Forwarded-Host $host;
        proxy_set_header X-Forwarded-Port $server_port;

        proxy_set_header Upgrade $http_upgrade;
        proxy_set_header Connection "upgrade";

        proxy_connect_timeout 10s;
        proxy_send_timeout 60s;
        proxy_read_timeout 60s;
        proxy_buffering off;
    }
    #PROXY-LOCAl-END
```

## 发布前检查

确认后端 Spring Boot 正在监听 `8080`：

```bash
ss -lntp | grep ':8080'
```

如果实际端口不是 `8080`，把 `proxy_pass` 改成真实端口。

检查 Nginx 配置：

```bash
nginx -t
```

重载 Nginx：

```bash
nginx -s reload
```

## 验证命令

健康检查应返回 `204 No Content`，不应再返回 `openresty 404`：

```bash
curl -i https://eduspi.sec.hn.cn/api/auth/health
```

登录接口用探测账号应进入 Spring Boot，并返回 JSON 错误或业务错误，不应返回 HTML 404：

```bash
curl -i -X POST https://eduspi.sec.hn.cn/api/auth/password-login \
  -H 'Content-Type: application/json' \
  --data '{"username":"__probe__","password":"__probe__"}'
```

如果仍然是 `openresty 404`，说明请求没有进入 Spring Boot，需要检查站点配置是否保存到了 `eduspi.sec.hn.cn` 对应的 Nginx server block，或者宝塔是否有额外 include 文件覆盖了 `/api/` 路由。
