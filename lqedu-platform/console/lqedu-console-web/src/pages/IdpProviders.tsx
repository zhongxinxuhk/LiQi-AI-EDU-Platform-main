import {
  PlusOutlined,
  SafetyCertificateOutlined,
} from '@ant-design/icons';
import {
  PageContainer,
  ProTable,
  type ProColumns,
} from '@ant-design/pro-components';
import {
  Alert,
  Button,
  Divider,
  Form,
  Input,
  InputNumber,
  Modal,
  Popconfirm,
  QRCode,
  Select,
  Space,
  Switch,
  Tag,
  Tooltip,
  Typography,
  message,
} from 'antd';
import { useEffect, useMemo, useState } from 'react';
import {
  createOrganization,
  createOrganizationIdp,
  deleteOrganizationIdp,
  listOrganizationIdps,
  listOrganizations,
  setDefaultOrganizationIdp,
  syncOrganizations,
  updateOrganizationIdp,
  type OrganizationIdpInput,
  type OrganizationIdpRow,
  type OrganizationRow,
} from '@/services/platform';
import { formatLocalTime } from '@/utils/time';

interface ProviderView extends OrganizationIdpRow {
  organization_name: string;
  organization_code: string;
}

interface ProviderFormValues {
  name: string;
  organizationId: string;
  type: string;
  endpoint?: string;
  clientId?: string;
  secret?: string;
  priority: number;
  enabled: boolean;
  isDefault: boolean;
  config?: Record<string, unknown>;
}

const LOGIN_BASE_URL = (
  typeof LQEDU_LOGIN_BASE_URL === 'string'
    ? LQEDU_LOGIN_BASE_URL
    : 'http://127.0.0.1:3000'
).replace(/\/+$/, '');

const TYPE_OPTIONS = [
  { value: 'FEISHU', label: '飞书应用' },
  { value: 'CAS', label: 'CAS' },
  { value: 'OAUTH2', label: 'OAuth2' },
  { value: 'OIDC', label: 'OIDC' },
  { value: 'SAML', label: 'SAML' },
];

const TYPE_META: Record<string, { label: string; color: string }> = {
  FEISHU: { label: '飞书应用', color: 'blue' },
  CAS: { label: 'CAS', color: 'purple' },
  OAUTH2: { label: 'OAuth2', color: 'cyan' },
  OIDC: { label: 'OIDC', color: 'geekblue' },
  SAML: { label: 'SAML', color: 'magenta' },
  WECOM: { label: '企业微信', color: 'green' },
  TODAY_CAMPUS: { label: '今日校园', color: 'orange' },
  LDAP: { label: 'LDAP', color: 'volcano' },
};

const STATE_META: Record<string, { label: string; color: string }> = {
  SYNCED: { label: '已同步', color: 'green' },
  PENDING: { label: '待同步', color: 'orange' },
  FAILED: { label: '同步失败', color: 'red' },
};

const TYPE_DEFAULTS: Record<string, { endpoint?: string; config: Record<string, unknown> }> = {
  FEISHU: {
    endpoint: 'https://open.feishu.cn',
    config: {
      scopes:
        'contact:user.base:readonly contact:user.email:readonly contact:user.phone:readonly contact:user.employee:readonly contact:user.department:readonly',
    },
  },
  CAS: {
    config: { loginUrl: '/login', validateUrl: '/serviceValidate' },
  },
  OAUTH2: {
    config: { scopes: 'openid profile email', roleClaim: 'roles' },
  },
  OIDC: {
    config: { scopes: 'openid profile email', roleClaim: 'roles' },
  },
  SAML: {
    config: {
      nameIdFormat: 'urn:oasis:names:tc:SAML:1.1:nameid-format:unspecified',
    },
  },
};

function feishuLoginUrl(clientId?: string) {
  if (!clientId?.trim()) {
    return '';
  }
  return `${LOGIN_BASE_URL}/api/auth/oauth/feishu?role=unified&app=${encodeURIComponent(
    clientId.trim(),
  )}`;
}

function cleanConfig(config?: Record<string, unknown>) {
  if (!config) {
    return {};
  }
  return Object.fromEntries(
    Object.entries(config).filter(([, value]) => {
      if (value === undefined || value === null) {
        return false;
      }
      return typeof value !== 'string' || value.trim() !== '';
    }),
  );
}

function typeLabel(type: string) {
  return TYPE_META[type]?.label ?? type;
}

function RoleMappingFields() {
  return (
    <>
      <Form.Item name={['config', 'roleAttribute']} label="角色属性">
        <Input placeholder="如：role、roles、eduPersonAffiliation" />
      </Form.Item>
      <Form.Item name={['config', 'teacherRoleValues']} label="教师角色值">
        <Input placeholder="逗号分隔，默认 teacher,staff,faculty,instructor" />
      </Form.Item>
      <Form.Item name={['config', 'adminRoleValues']} label="管理员角色值">
        <Input placeholder="逗号分隔，命中后授予管理员" />
      </Form.Item>
    </>
  );
}

export default function IdpProviders() {
  const [form] = Form.useForm<ProviderFormValues>();
  const type = Form.useWatch('type', form);
  const clientId = Form.useWatch('clientId', form);
  const [organizations, setOrganizations] = useState<OrganizationRow[]>([]);
  const [providers, setProviders] = useState<ProviderView[]>([]);
  const [organizationFilter, setOrganizationFilter] = useState('ALL');
  const [loading, setLoading] = useState(true);
  const [modalOpen, setModalOpen] = useState(false);
  const [editing, setEditing] = useState<OrganizationIdpRow | null>(null);
  const [saving, setSaving] = useState(false);

  const defaultOrganizationId = useMemo(
    () => organizations.find((organization) => organization.status === 'ACTIVE')?.id
      ?? organizations[0]?.id,
    [organizations],
  );

  const visibleProviders = useMemo(
    () => organizationFilter === 'ALL'
      ? providers
      : providers.filter((provider) => provider.organization_id === organizationFilter),
    [organizationFilter, providers],
  );

  const currentFeishuLoginUrl = useMemo(
    () => (type === 'FEISHU' ? feishuLoginUrl(clientId) : ''),
    [clientId, type],
  );

  const load = async (showError = true) => {
    setLoading(true);
    try {
      const organizationRows = await listOrganizations();
      setOrganizations(organizationRows);
      const providerGroups = await Promise.all(
        organizationRows.map(async (organization) => {
          const idps = await listOrganizationIdps(organization.id);
          return idps.map((idp) => ({
            ...idp,
            organization_name: organization.name,
            organization_code: organization.code,
          }));
        }),
      );
      setProviders(providerGroups.flat());
      setOrganizationFilter((current) => (
        current === 'ALL' || organizationRows.some((organization) => organization.id === current)
          ? current
          : 'ALL'
      ));
    } catch (error) {
      if (showError) {
        message.error((error as Error).message);
      }
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    void load();
  }, []);

  const syncIam = async () => {
    try {
      const result = await syncOrganizations();
      if (!result.synced) {
        message.warning(result.message);
      }
      return result;
    } catch (error) {
      message.warning(`配置已保存，但同步 IAM 失败：${(error as Error).message}`);
      return null;
    }
  };

  const openCreate = () => {
    if (!defaultOrganizationId) {
      message.warning('还没有可用组织，请先初始化默认组织。');
      return;
    }
    setEditing(null);
    form.resetFields();
    form.setFieldsValue({
      organizationId: organizationFilter === 'ALL'
        ? defaultOrganizationId
        : organizationFilter,
      type: 'FEISHU',
      endpoint: TYPE_DEFAULTS.FEISHU.endpoint,
      config: { ...TYPE_DEFAULTS.FEISHU.config },
      priority: 100,
      enabled: true,
      isDefault: false,
    });
    setModalOpen(true);
  };

  const bootstrapOrganization = async () => {
    try {
      const organization = await createOrganization({
        code: 'default',
        name: '默认组织',
        shortName: '默认',
        status: 'ACTIVE',
      });
      await load(false);
      message.success(`已初始化组织「${organization.name}」`);
      setEditing(null);
      form.resetFields();
      form.setFieldsValue({
        organizationId: organization.id,
        type: 'FEISHU',
        endpoint: TYPE_DEFAULTS.FEISHU.endpoint,
        config: { ...TYPE_DEFAULTS.FEISHU.config },
        priority: 100,
        enabled: true,
        isDefault: false,
      });
      setModalOpen(true);
    } catch (error) {
      message.error((error as Error).message);
    }
  };

  const openEdit = (provider: OrganizationIdpRow) => {
    setEditing(provider);
    form.resetFields();
    form.setFieldsValue({
      name: provider.name,
      organizationId: provider.organization_id,
      type: provider.type,
      endpoint: provider.endpoint,
      clientId: provider.client_id,
      priority: provider.priority,
      enabled: provider.enabled === 1,
      isDefault: provider.is_default === 1,
      config: { ...(provider.config ?? {}) },
    });
    setModalOpen(true);
  };

  const handleTypeChange = (nextType: string) => {
    if (editing) {
      return;
    }
    const defaults = TYPE_DEFAULTS[nextType];
    form.setFieldsValue({
      endpoint: defaults?.endpoint,
      clientId: undefined,
      secret: undefined,
      config: { ...(defaults?.config ?? {}) },
    });
  };

  const handleSubmit = async () => {
    const values = await form.validateFields();
    const organizationId = editing?.organization_id ?? values.organizationId;
    if (!organizationId) {
      message.error('请选择所属组织');
      return;
    }
    const payload: OrganizationIdpInput = {
      name: values.name.trim(),
      type: values.type,
      mode: values.type === 'LDAP' ? 'FORM' : 'REDIRECT',
      endpoint: values.endpoint?.trim() || undefined,
      clientId: values.clientId?.trim() || undefined,
      secret: values.secret?.trim() || undefined,
      config: cleanConfig(values.config),
      priority: values.priority ?? 100,
      isDefault: Boolean(values.isDefault),
      enabled: values.enabled !== false,
    };
    setSaving(true);
    try {
      if (editing) {
        await updateOrganizationIdp(organizationId, editing.id, payload);
      } else {
        await createOrganizationIdp(organizationId, payload);
      }
      const synced = await syncIam();
      if (synced?.synced) {
        message.success(editing ? '身份供应商已更新并同步 IAM' : '身份供应商已接入并同步 IAM');
      } else {
        message.success(editing ? '身份供应商已更新' : '身份供应商已接入');
      }
      setModalOpen(false);
      setEditing(null);
      await load(false);
    } catch (error) {
      message.error((error as Error).message);
    } finally {
      setSaving(false);
    }
  };

  const remove = async (provider: OrganizationIdpRow) => {
    try {
      await deleteOrganizationIdp(provider.organization_id, provider.id);
      await syncIam();
      message.success('身份供应商已停用');
      await load(false);
    } catch (error) {
      message.error((error as Error).message);
    }
  };

  const makeDefault = async (provider: OrganizationIdpRow) => {
    try {
      await setDefaultOrganizationIdp(provider.organization_id, provider.id);
      await syncIam();
      message.success(`已将「${provider.name}」设为默认登录方式`);
      await load(false);
    } catch (error) {
      message.error((error as Error).message);
    }
  };

  const columns: ProColumns<ProviderView>[] = [
    {
      title: '供应商',
      dataIndex: 'name',
      width: 210,
      render: (_, provider) => (
        <div>
          <Space size={6}>
            <strong>{provider.name}</strong>
            {provider.is_default === 1 && <Tag color="gold">默认</Tag>}
          </Space>
          <div style={{ color: '#8c8c8c', fontSize: 12, marginTop: 2 }}>
            {provider.organization_name} · {typeLabel(provider.type)}
          </div>
        </div>
      ),
    },
    {
      title: '类型',
      dataIndex: 'type',
      width: 100,
      render: (_, provider) => (
        <Tag color={TYPE_META[provider.type]?.color ?? 'default'}>
          {typeLabel(provider.type)}
        </Tag>
      ),
    },
    {
      title: 'App ID / 服务地址',
      dataIndex: 'client_id',
      ellipsis: true,
      render: (_, provider) => (
        <div>
          <div>{provider.client_id || provider.endpoint || '—'}</div>
          {provider.client_id && provider.endpoint && (
            <div style={{ color: '#8c8c8c', fontSize: 12 }}>{provider.endpoint}</div>
          )}
        </div>
      ),
    },
    {
      title: '状态',
      dataIndex: 'enabled',
      width: 110,
      render: (_, provider) => (
        <Space size={4} wrap>
          <Tag color={provider.enabled === 1 ? 'green' : 'default'}>
            {provider.enabled === 1 ? '已启用' : '已停用'}
          </Tag>
          {provider.has_secret && (
            <Tooltip title="密钥已加密保存">
              <Tag color="blue">密钥</Tag>
            </Tooltip>
          )}
        </Space>
      ),
    },
    {
      title: 'IAM 同步',
      dataIndex: 'sync_state',
      width: 120,
      render: (_, provider) => {
        const meta = STATE_META[provider.sync_state] ?? STATE_META.PENDING;
        const tag = <Tag color={meta.color}>{meta.label}</Tag>;
        return provider.sync_note ? <Tooltip title={provider.sync_note}>{tag}</Tooltip> : tag;
      },
    },
    {
      title: '更新时间',
      dataIndex: 'updated_at',
      width: 168,
      render: (value) => formatLocalTime(value as string),
    },
    {
      title: '操作',
      valueType: 'option',
      width: 180,
      render: (_, provider) => [
        <a key="edit" onClick={() => openEdit(provider)}>编辑</a>,
        provider.is_default !== 1 && provider.enabled === 1 ? (
          <a key="default" onClick={() => void makeDefault(provider)}>设为默认</a>
        ) : null,
        <Popconfirm
          key="delete"
          title="停用该身份供应商？"
          description="停用后 IAM 将不再使用该登录方式，账号与绑定关系保留。"
          okText="停用"
          cancelText="取消"
          onConfirm={() => void remove(provider)}
        >
          <a style={{ color: '#cf1322' }}>删除</a>
        </Popconfirm>,
      ],
    },
  ];

  const showFeishu = type === 'FEISHU';
  const showCas = type === 'CAS';
  const showOauth2 = type === 'OAUTH2';
  const showOidc = type === 'OIDC';
  const showSaml = type === 'SAML';

  return (
    <PageContainer
      title="身份供应商"
      subTitle="管理组织下的 IdP 身份供应商；保存后自动同步到 IAM，登录由 IAM 统一完成"
    >
      <div
        style={{
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'space-between',
          gap: 20,
          padding: '18px 22px',
          marginBottom: 16,
          background: '#fff',
          border: '1px solid #f0f0f0',
          borderRadius: 8,
        }}
      >
        <div>
          <Space size={8}>
            <SafetyCertificateOutlined style={{ color: '#1677ff', fontSize: 18 }} />
            <strong style={{ fontSize: 16 }}>身份认证服务</strong>
          </Space>
          <div style={{ color: '#8c8c8c', fontSize: 13, marginTop: 6 }}>
            飞书、CAS、OAuth2、OIDC、SAML 统一接入；一个组织可以有多个身份源。
          </div>
        </div>
        <Space>
          {organizations.length > 1 && (
            <Select
              value={organizationFilter}
              onChange={setOrganizationFilter}
              style={{ width: 180 }}
              options={[
                { value: 'ALL', label: '全部组织' },
                ...organizations.map((organization) => ({
                  value: organization.id,
                  label: organization.name,
                })),
              ]}
            />
          )}
          <Button
            type="primary"
            icon={<PlusOutlined />}
            onClick={() => {
              if (organizations.length === 0) {
                void bootstrapOrganization();
              } else {
                openCreate();
              }
            }}
          >
            {organizations.length === 0 ? '初始化默认组织' : '接入身份认证'}
          </Button>
        </Space>
      </div>

      <ProTable<ProviderView>
        rowKey="id"
        columns={columns}
        dataSource={visibleProviders}
        loading={loading}
        search={false}
        options={false}
        pagination={{ pageSize: 8, showSizeChanger: false }}
        headerTitle="已接入的身份供应商"
        locale={{
          emptyText: (
            <div style={{ padding: '38px 0', color: '#8c8c8c' }}>
              还没有身份供应商，点击上方“接入身份认证”开始配置。
            </div>
          ),
        }}
      />

      <Modal
        title={editing ? '编辑身份供应商' : '接入身份认证'}
        open={modalOpen}
        onCancel={() => {
          setModalOpen(false);
          setEditing(null);
        }}
        onOk={() => void handleSubmit()}
        confirmLoading={saving}
        okText={editing ? '保存修改' : '确认接入'}
        cancelText="取消"
        width={820}
        destroyOnHidden
        styles={{ body: { maxHeight: '68vh', overflowY: 'auto', paddingTop: 8 } }}
      >
        <Form form={form} layout="vertical">
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: '0 18px' }}>
            <Form.Item
              name="name"
              label="供应商名称"
              rules={[{ required: true, message: '请输入供应商名称' }]}
            >
              <Input placeholder="如：飞书主应用、学校 CAS" maxLength={160} />
            </Form.Item>
            <Form.Item
              name="organizationId"
              label="所属组织"
              rules={[{ required: true, message: '请选择所属组织' }]}
            >
              <Select
                disabled={Boolean(editing)}
                placeholder="选择组织"
                options={organizations.map((organization) => ({
                  value: organization.id,
                  label: `${organization.name}（${organization.code}）`,
                }))}
              />
            </Form.Item>
            <Form.Item
              name="type"
              label="认证类型"
              rules={[{ required: true, message: '请选择认证类型' }]}
            >
              <Select
                disabled={Boolean(editing)}
                options={TYPE_OPTIONS}
                onChange={handleTypeChange}
              />
            </Form.Item>
            <Form.Item name="priority" label="优先级">
              <InputNumber min={0} max={9999} style={{ width: '100%' }} />
            </Form.Item>
            <Form.Item name="enabled" label="启用" valuePropName="checked">
              <Switch />
            </Form.Item>
            <Form.Item
              name="isDefault"
              label="设为默认登录"
              valuePropName="checked"
              tooltip={editing?.is_default === 1 ? '当前已是默认登录方式；如需更换，请在列表中将其他供应商设为默认。' : undefined}
            >
              <Switch disabled={Boolean(editing && editing.is_default === 1)} />
            </Form.Item>
          </div>

          {showFeishu && (
            <>
              <Divider orientation="left" plain>飞书应用参数</Divider>
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: '0 18px' }}>
                <Form.Item
                  name="clientId"
                  label="App ID"
                  rules={[{ required: true, message: '请输入飞书 App ID' }]}
                >
                  <Input placeholder="cli_xxxxxxxxxxxxxxxx" />
                </Form.Item>
                <Form.Item
                  name="secret"
                  label="App Secret"
                  rules={editing?.has_secret ? [] : [{ required: true, message: '请输入飞书 App Secret' }]}
                >
                  <Input.Password placeholder={editing?.has_secret ? '已保存，留空不修改' : '请输入 App Secret'} />
                </Form.Item>
                <Form.Item name={['config', 'scopes']} label="权限范围">
                  <Input placeholder="contact:user.base:readonly ..." />
                </Form.Item>
                <Form.Item
                  label="登录接口 URL"
                  tooltip="平台按 App ID 自动生成，无需手动填写"
                  style={{ gridColumn: '1 / -1' }}
                >
                  <Input readOnly value={currentFeishuLoginUrl} placeholder="填写 App ID 后自动生成" />
                </Form.Item>
              </div>
              <div
                style={{
                  display: 'flex',
                  alignItems: 'center',
                  gap: 20,
                  padding: '4px 0 10px',
                }}
              >
                {currentFeishuLoginUrl ? (
                  <div style={{ padding: 8, border: '1px solid #f0f0f0', borderRadius: 8, background: '#fff' }}>
                    <QRCode value={currentFeishuLoginUrl} size={148} bordered={false} />
                  </div>
                ) : (
                  <div
                    style={{
                      width: 164,
                      height: 164,
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                      color: '#bfbfbf',
                      border: '1px dashed #d9d9d9',
                      borderRadius: 8,
                      fontSize: 12,
                      textAlign: 'center',
                      padding: 16,
                    }}
                  >
                    填写 App ID 后
                    <br />
                    生成登录二维码
                  </div>
                )}
                <div style={{ color: '#8c8c8c', fontSize: 12, lineHeight: 1.8 }}>
                  <div>飞书授权接口已内置：</div>
                  <Typography.Text code style={{ fontSize: 11 }}>
                    https://accounts.feishu.cn/open-apis/authen/v1/authorize
                  </Typography.Text>
                  <div style={{ marginTop: 6 }}>二维码内容为平台登录入口，扫码后进入飞书授权登录。</div>
                  <div>密钥使用 SM4-GCM 加密保存；编辑时留空保留原值。</div>
                </div>
              </div>
            </>
          )}

          {showCas && (
            <>
              <Divider orientation="left" plain>CAS 参数</Divider>
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: '0 18px' }}>
                <Form.Item
                  name="endpoint"
                  label="CAS 服务地址"
                  rules={[{ required: true, message: '请输入 CAS 服务地址' }]}
                >
                  <Input placeholder="https://cas.example.edu.cn/cas" />
                </Form.Item>
                <Form.Item name={['config', 'loginUrl']} label="登录地址">
                  <Input placeholder="留空自动拼接 /login" />
                </Form.Item>
                <Form.Item name={['config', 'validateUrl']} label="票据校验地址">
                  <Input placeholder="留空自动拼接 /serviceValidate" />
                </Form.Item>
                <RoleMappingFields />
              </div>
            </>
          )}

          {showOauth2 && (
            <>
              <Divider orientation="left" plain>OAuth2 参数</Divider>
              <Alert
                type="warning"
                showIcon
                style={{ marginBottom: 16 }}
                message="OAuth2 当前先开放配置管理；登录运行期适配器尚未启用。"
              />
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: '0 18px' }}>
                <Form.Item
                  name="endpoint"
                  label="服务地址"
                  rules={[{ required: true, message: '请输入 OAuth2 服务地址' }]}
                >
                  <Input placeholder="https://idp.example.com/oauth2" />
                </Form.Item>
                <Form.Item
                  name="clientId"
                  label="Client ID"
                  rules={[{ required: true, message: '请输入 Client ID' }]}
                >
                  <Input placeholder="client_id" />
                </Form.Item>
                <Form.Item name="secret" label="Client Secret">
                  <Input.Password placeholder={editing?.has_secret ? '已保存，留空不修改' : 'client_secret'} />
                </Form.Item>
                <Form.Item name={['config', 'scopes']} label="Scope">
                  <Input placeholder="openid profile email" />
                </Form.Item>
                <Form.Item name={['config', 'authorizationUrl']} label="授权端点">
                  <Input placeholder="https://idp.example.com/oauth2/authorize" />
                </Form.Item>
                <Form.Item name={['config', 'tokenUrl']} label="Token 端点">
                  <Input placeholder="https://idp.example.com/oauth2/token" />
                </Form.Item>
                <Form.Item name={['config', 'userinfoUrl']} label="用户信息端点">
                  <Input placeholder="https://idp.example.com/oauth2/userinfo" />
                </Form.Item>
                <RoleMappingFields />
              </div>
            </>
          )}

          {showOidc && (
            <>
              <Divider orientation="left" plain>OIDC 参数</Divider>
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: '0 18px' }}>
                <Form.Item
                  name="endpoint"
                  label="Issuer / 服务地址"
                  rules={[{ required: true, message: '请输入 OIDC Issuer' }]}
                >
                  <Input placeholder="https://id.example.com" />
                </Form.Item>
                <Form.Item
                  name="clientId"
                  label="Client ID"
                  rules={[{ required: true, message: '请输入 Client ID' }]}
                >
                  <Input placeholder="client_id" />
                </Form.Item>
                <Form.Item name="secret" label="Client Secret">
                  <Input.Password placeholder={editing?.has_secret ? '已保存，留空不修改' : 'client_secret'} />
                </Form.Item>
                <Form.Item name={['config', 'scopes']} label="Scope">
                  <Input placeholder="openid profile email" />
                </Form.Item>
                <Form.Item name={['config', 'roleClaim']} label="角色 Claim">
                  <Input placeholder="roles" />
                </Form.Item>
                <RoleMappingFields />
              </div>
            </>
          )}

          {showSaml && (
            <>
              <Divider orientation="left" plain>SAML 参数</Divider>
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: '0 18px' }}>
                <Form.Item
                  name="endpoint"
                  label="IdP SSO 地址"
                  rules={[{ required: true, message: '请输入 IdP SSO 地址' }]}
                >
                  <Input placeholder="https://idp.example.com/saml/sso" />
                </Form.Item>
                <Form.Item
                  name="clientId"
                  label="SP Entity ID"
                  rules={[{ required: true, message: '请输入 SP Entity ID' }]}
                >
                  <Input placeholder="https://lqedu.example.com/saml/metadata" />
                </Form.Item>
                <Form.Item name={['config', 'idpEntityId']} label="IdP Entity ID">
                  <Input placeholder="https://idp.example.com/metadata" />
                </Form.Item>
                <Form.Item name={['config', 'nameIdFormat']} label="NameID 格式">
                  <Input />
                </Form.Item>
                <Form.Item name={['config', 'certificate']} label="IdP 签名证书">
                  <Input.TextArea rows={3} placeholder="-----BEGIN CERTIFICATE-----" />
                </Form.Item>
                <RoleMappingFields />
              </div>
            </>
          )}

          <Typography.Text type="secondary" style={{ fontSize: 12, display: 'block', marginTop: 4 }}>
            保存后控制台会把组织与身份源快照推送到 IAM；密钥只以 SM4-GCM 密文保存，编辑时留空表示保留原值。
          </Typography.Text>
        </Form>
      </Modal>
    </PageContainer>
  );
}