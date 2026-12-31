-- 内置超星学习通 OAuth2 登录渠道元数据（控制台不保存组织的 APPID / APPKEY / AccessToken，
-- 由机构注册后通过 IAM 机构身份源接口自行填写开通）。

INSERT OR IGNORE INTO sys_idp_channel
  (id, code, name, protocol, authorization_url, token_url, userinfo_url,
   qr_login_url, scopes, icon, description, sort_order, enabled, builtin,
   created_at, updated_at, version)
VALUES
  ('builtin-chaoxing', 'CHAOXING', '学习通', 'OAUTH2',
   'https://auth.chaoxing.com/connect/oauth2/authorize',
   'https://auth.chaoxing.com/sns/oauth2/access_token/v1.0',
   'https://v1.chaoxing.com/backSchool/user/getUserByTokenNew',
   'https://auth.chaoxing.com/connect/oauth2/authorize?appid={clientId}&redirect_uri={redirectUri}&response_type=code&scope=snsapi_base&state={state}',
   'snsapi_base',
   '学习通',
   '超星学习通开放平台 OAuth2 授权登录；组织机构通过机构账户在 IAM 中配置 APPID、APPKEY、单位 FID 及 AccessToken 等凭据开通。',
   15, 1, 1,
   datetime('now'), datetime('now'), 0);

UPDATE sys_setting SET value = '16', updated_at = datetime('now')
WHERE key = 'schema.version';
