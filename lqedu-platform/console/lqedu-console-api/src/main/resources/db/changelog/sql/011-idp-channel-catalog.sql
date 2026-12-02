-- 第三方登录渠道目录：控制台只维护渠道默认元数据（接口地址、扫码入口、默认 scope）。
-- 组织机构的应用 ID / 密钥不落本表，由组织注册后通过 IAM 服务自行维护。

CREATE TABLE IF NOT EXISTS sys_idp_channel (
  id                TEXT PRIMARY KEY,
  code              TEXT NOT NULL UNIQUE,
  name              TEXT NOT NULL,
  protocol          TEXT NOT NULL
                    CHECK (protocol IN ('FEISHU','OAUTH2','OIDC','CAS','SAML','LDAP')),
  authorization_url TEXT,
  token_url         TEXT,
  userinfo_url      TEXT,
  qr_login_url      TEXT,
  scopes            TEXT,
  icon              TEXT,
  description       TEXT,
  sort_order        INTEGER NOT NULL DEFAULT 100 CHECK (sort_order >= 0),
  enabled           INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  builtin           INTEGER NOT NULL DEFAULT 0 CHECK (builtin IN (0,1)),
  created_at        TEXT NOT NULL,
  updated_at        TEXT NOT NULL,
  version           INTEGER NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS ix_sys_idp_channel_sort
  ON sys_idp_channel(sort_order, code);

INSERT OR IGNORE INTO sys_idp_channel
  (id, code, name, protocol, authorization_url, token_url, userinfo_url,
   qr_login_url, scopes, icon, description, sort_order, enabled, builtin,
   created_at, updated_at, version)
VALUES
  ('builtin-feishu', 'FEISHU', '飞书', 'FEISHU',
   'https://accounts.feishu.cn/open-apis/authen/v1/authorize',
   'https://accounts.feishu.cn/oauth/v3/token',
   'https://open.feishu.cn/open-apis/authen/v1/user_info',
   'https://accounts.feishu.cn/accounts/page/login?app_id={clientId}',
   'contact:user.base:readonly',
   '飞书', '飞书开放平台网页应用登录；应用凭据由组织在 IAM 中维护。', 10, 1, 1,
   datetime('now'), datetime('now'), 0),
  ('builtin-github', 'GITHUB', 'GitHub', 'OAUTH2',
   'https://github.com/login/oauth/authorize',
   'https://github.com/login/oauth/access_token',
   'https://api.github.com/user',
   'https://github.com/login/device',
   'read:user user:email',
   'GitHub', 'GitHub OAuth App 登录；应用凭据由组织在 IAM 中维护。', 20, 1, 1,
   datetime('now'), datetime('now'), 0),
  ('builtin-gitee', 'GITEE', 'Gitee', 'OAUTH2',
   'https://gitee.com/oauth/authorize',
   'https://gitee.com/oauth/token',
   'https://gitee.com/api/v5/user',
   'https://gitee.com/login',
   'user_info',
   'Gitee', 'Gitee OAuth 应用登录；应用凭据由组织在 IAM 中维护。', 30, 1, 1,
   datetime('now'), datetime('now'), 0),
  ('builtin-douyin', 'DOUYIN', '抖音', 'OAUTH2',
   'https://open.douyin.com/platform/oauth/connect/',
   'https://open.douyin.com/oauth/access_token/',
   'https://open.douyin.com/oauth/userinfo/',
   'https://open.douyin.com/platform/oauth/connect/',
   'user_info',
   '抖音', '抖音开放平台网站应用授权登录；应用凭据由组织在 IAM 中维护。', 40, 1, 1,
   datetime('now'), datetime('now'), 0),
  ('builtin-alipay', 'ALIPAY', '支付宝', 'OAUTH2',
   'https://openauth.alipay.com/oauth2/publicAppAuthorize.htm',
   'https://openapi.alipay.com/gateway.do',
   'https://openapi.alipay.com/gateway.do',
   'https://openauth.alipay.com/oauth2/publicAppAuthorize.htm',
   'auth_user',
   '支付宝', '支付宝开放平台网页/生活号授权登录；应用凭据由组织在 IAM 中维护。', 50, 1, 1,
   datetime('now'), datetime('now'), 0),
  ('builtin-modelscope', 'MODELSCOPE', '魔搭社区', 'OAUTH2',
   'https://modelscope.cn/oauth/authorize',
   'https://modelscope.cn/oauth/token',
   'https://modelscope.cn/api/v1/users/me',
   'https://modelscope.cn/login',
   'openid profile email',
   '魔搭', '魔搭社区 OAuth 登录；应用凭据由组织在 IAM 中维护。', 60, 1, 1,
   datetime('now'), datetime('now'), 0);

UPDATE sys_setting SET value = '11', updated_at = datetime('now')
WHERE key = 'schema.version';
