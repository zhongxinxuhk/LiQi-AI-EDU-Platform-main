import { PlusOutlined } from '@ant-design/icons';
import {
  PageContainer,
  ProTable,
  type ProColumns,
} from '@ant-design/pro-components';
import {
  Button,
  Col,
  Divider,
  Empty,
  Form,
  Input,
  InputNumber,
  Modal,
  Popconfirm,
  Row,
  Select,
  Space,
  Switch,
  Tag,
  Tooltip,
  Typography,
  message,
} from 'antd';
import { useCallback, useEffect, useState } from 'react';
import {
  createIdpLoginChannel,
  deleteIdpLoginChannel,
  listIdpLoginChannels,
  updateIdpLoginChannel,
  type IdpLoginChannelInput,
  type IdpLoginChannelRow,
} from '@/services/platform';

const { Text } = Typography;

const PROTOCOL_OPTIONS = [
  { value: 'FEISHU', label: '飞书开放平台' },
  { value: 'OAUTH2', label: 'OAuth 2.0' },
  { value: 'OIDC', label: 'OpenID Connect' },
  { value: 'CAS', label: 'CAS' },
  { value: 'SAML', label: 'SAML 2.0' },
  { value: 'LDAP', label: 'LDAP' },
];

const PROTOCOL_META: Record<string, { label: string; color: string }> = {
  FEISHU: { label: '飞书', color: 'blue' },
  OAUTH2: { label: 'OAuth2', color: 'cyan' },
  OIDC: { label: 'OIDC', color: 'geekblue' },
  CAS: { label: 'CAS', color: 'purple' },
  SAML: { label: 'SAML', color: 'magenta' },
  LDAP: { label: 'LDAP', color: 'orange' },
};

interface ChannelFormValues {
  code?: string;
  name: string;
  protocol: string;
  authorizationUrl: string;
  tokenUrl?: string;
  userinfoUrl?: string;
  qrLoginUrl?: string;
  scopes?: string;
  icon?: string;
  description?: string;
  sortOrder: number;
  enabled: boolean;
}

const DEFAULT_FORM: ChannelFormValues = {
  protocol: 'OAUTH2',
  name: '',
  authorizationUrl: '',
  sortOrder: 100,
  enabled: true,
};

function toInput(row: IdpLoginChannelRow, overrides: Partial<IdpLoginChannelInput> = {}): IdpLoginChannelInput {
  return {
    code: row.code,
    name: row.name,
    protocol: row.protocol,
    authorizationUrl: row.authorization_url,
    tokenUrl: row.token_url,
    userinfoUrl: row.userinfo_url,
    qrLoginUrl: row.qr_login_url,
    scopes: row.scopes,
    icon: row.icon,
    description: row.description,
    sortOrder: row.sort_order,
    enabled: row.enabled === 1,
    ...overrides,
  };
}

export default function IdpProvidersPage() {
  const [form] = Form.useForm<ChannelFormValues>();
  const watchedProtocol = Form.useWatch('protocol', form);
  const isLdap = watchedProtocol === 'LDAP';
  const isCas = watchedProtocol === 'CAS';
  const isSaml = watchedProtocol === 'SAML';
  const [rows, setRows] = useState<IdpLoginChannelRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [loaded, setLoaded] = useState(false);
  const [open, setOpen] = useState(false);
  const [saving, setSaving] = useState(false);
  const [editing, setEditing] = useState<IdpLoginChannelRow | null>(null);

  const loadChannels = useCallback(async () => {
    setLoading(true);
    try {
      const data = await listIdpLoginChannels();
      setRows(data);
    } catch (error) {
      message.error(error instanceof Error ? error.message : '加载渠道列表失败');
    } finally {
      setLoading(false);
      setLoaded(true);
    }
  }, []);

  useEffect(() => {
    void loadChannels();
  }, [loadChannels]);

  const openCreate = () => {
    setEditing(null);
    form.resetFields();
    form.setFieldsValue(DEFAULT_FORM);
    setOpen(true);
  };

  const openEdit = (row: IdpLoginChannelRow) => {
    setEditing(row);
    form.setFieldsValue({
      code: row.code,
      name: row.name,
      protocol: row.protocol,
      authorizationUrl: row.authorization_url,
      tokenUrl: row.token_url,
      userinfoUrl: row.userinfo_url,
      qrLoginUrl: row.qr_login_url,
      scopes: row.scopes,
      icon: row.icon,
      description: row.description,
      sortOrder: row.sort_order,
      enabled: row.enabled === 1,
    });
    setOpen(true);
  };

  const submit = async () => {
    const values = await form.validateFields();
    const body: IdpLoginChannelInput = {
      ...values,
      code: values.code?.trim().toUpperCase(),
    };
    setSaving(true);
    try {
      if (editing) {
        await updateIdpLoginChannel(editing.id, body);
        message.success('渠道默认信息已更新');
      } else {
        await createIdpLoginChannel(body);
        message.success('渠道已创建');
      }
      setOpen(false);
      await loadChannels();
    } catch (error) {
      message.error(error instanceof Error ? error.message : '保存渠道失败');
    } finally {
      setSaving(false);
    }
  };

  const toggleEnabled = async (row: IdpLoginChannelRow, enabled: boolean) => {
    try {
      await updateIdpLoginChannel(row.id, toInput(row, { enabled }));
      message.success(enabled ? '渠道已启用' : '渠道已停用');
      await loadChannels();
    } catch (error) {
      message.error(error instanceof Error ? error.message : '更新渠道状态失败');
    }
  };

  const remove = async (row: IdpLoginChannelRow) => {
    try {
      await deleteIdpLoginChannel(row.id);
      message.success('渠道已删除');
      await loadChannels();
    } catch (error) {
      message.error(error instanceof Error ? error.message : '删除渠道失败');
    }
  };

  const columns: ProColumns<IdpLoginChannelRow>[] = [
    {
      title: '渠道',
      dataIndex: 'name',
      width: 190,
      render: (_, row) => (
        <Space direction="vertical" size={2}>
          <Space size={6}>
            <Text strong>{row.name}</Text>
            {row.builtin === 1 ? <Tag color="gold">内置</Tag> : <Tag>自定义</Tag>}
          </Space>
          <Text type="secondary" style={{ fontSize: 12 }}>
            {row.code}
          </Text>
        </Space>
      ),
    },
    {
      title: '协议',
      dataIndex: 'protocol',
      width: 100,
      render: (_, row) => {
        const meta = PROTOCOL_META[row.protocol] || { label: row.protocol, color: 'default' };
        return <Tag color={meta.color}>{meta.label}</Tag>;
      },
    },
    {
      title: '登录 / 授权接口 URL',
      dataIndex: 'authorization_url',
      width: 330,
      render: (_, row) => (
        <Space direction="vertical" size={1} style={{ maxWidth: 320 }}>
          {row.authorization_url ? (
            <Text copyable={{ text: row.authorization_url }} ellipsis={{ tooltip: row.authorization_url }}>
              {row.authorization_url}
            </Text>
          ) : (
            <Text type="secondary">未配置授权地址</Text>
          )}
          {row.qr_login_url ? (
            <Text
              type="secondary"
              style={{ fontSize: 12 }}
              copyable={{ text: row.qr_login_url }}
              ellipsis={{ tooltip: row.qr_login_url }}
            >
              扫码：{row.qr_login_url}
            </Text>
          ) : null}
        </Space>
      ),
    },
    {
      title: '默认 Scope',
      dataIndex: 'scopes',
      width: 160,
      render: (_, row) => row.scopes || <Text type="secondary">—</Text>,
    },
    {
      title: '状态',
      dataIndex: 'enabled',
      width: 96,
      render: (_, row) => (
        <Switch
          checked={row.enabled === 1}
          checkedChildren="启用"
          unCheckedChildren="停用"
          onChange={(checked) => toggleEnabled(row, checked)}
        />
      ),
    },
    {
      title: '操作',
      valueType: 'option',
      width: 120,
      render: (_, row) => [
        <Button key="edit" type="link" size="small" onClick={() => openEdit(row)}>
          编辑
        </Button>,
        row.builtin === 1 ? (
          <Tooltip key="delete" title="内置渠道不可删除，可停用后保留历史组织数据">
            <Button type="link" size="small" danger disabled>
              删除
            </Button>
          </Tooltip>
        ) : (
          <Popconfirm
            key="delete"
            title="删除这个渠道？"
            description="已使用该渠道的组织需要重新选择供应商。"
            onConfirm={() => remove(row)}
          >
            <Button type="link" size="small" danger>
              删除
            </Button>
          </Popconfirm>
        ),
      ],
    },
  ];

  return (
    <PageContainer
      title="身份供应商"
      subTitle="第三方登录渠道默认配置"
      extra={[
        <Button key="create" type="primary" icon={<PlusOutlined />} onClick={openCreate}>
          新增渠道
        </Button>,
      ]}
    >
      <ProTable<IdpLoginChannelRow>
        rowKey="id"
        columns={columns}
        dataSource={rows}
        loading={loading}
        search={false}
        options={false}
        toolBarRender={false}
        pagination={false}
        cardProps={{ bodyStyle: { padding: 0 } }}
        tableLayout="fixed"
        scroll={{ x: 960 }}
        locale={{
          emptyText: loaded ? (
            <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="暂无身份供应商渠道" />
          ) : (
            <div className="lqedu-table-placeholder" />
          ),
        }}
      />

      <Modal
        title={editing ? `编辑渠道 · ${editing.name}` : '新增登录渠道'}
        open={open}
        width={780}
        okText={editing ? '保存' : '创建'}
        cancelText="取消"
        confirmLoading={saving}
        onCancel={() => setOpen(false)}
        onOk={submit}
        destroyOnClose
      >
        <Form<ChannelFormValues> form={form} layout="vertical" initialValues={DEFAULT_FORM}>
          <Row gutter={16}>
            <Col span={12}>
              <Form.Item
                name="name"
                label="渠道名称"
                rules={[{ required: true, message: '请输入渠道名称' }]}
              >
                <Input placeholder="例如：飞书、GitHub" maxLength={80} />
              </Form.Item>
            </Col>
            <Col span={12}>
              <Form.Item
                name="code"
                label="渠道编码"
                normalize={(value?: string) => value?.toUpperCase()}
                rules={[
                  { required: true, message: '请输入渠道编码' },
                  {
                    pattern: /^[A-Za-z][A-Za-z0-9_]{1,31}$/,
                    message: '以字母开头，仅包含字母、数字和下划线',
                  },
                ]}
                extra="保存后不可修改；组织身份源按该编码选择供应商。"
              >
                <Input
                  placeholder="例如：GITHUB"
                  maxLength={32}
                  disabled={Boolean(editing)}
                />
              </Form.Item>
            </Col>
          </Row>
          <Row gutter={16}>
            <Col span={12}>
              <Form.Item
                name="protocol"
                label="协议类型"
                rules={[{ required: true, message: '请选择协议类型' }]}
              >
                <Select options={PROTOCOL_OPTIONS} />
              </Form.Item>
            </Col>
            <Col span={6}>
              <Form.Item name="sortOrder" label="排序" rules={[{ required: true }]}>
                <InputNumber min={0} max={9999} style={{ width: '100%' }} />
              </Form.Item>
            </Col>
            <Col span={6}>
              <Form.Item name="enabled" label="启用" valuePropName="checked">
                <Switch checkedChildren="启用" unCheckedChildren="停用" />
              </Form.Item>
            </Col>
          </Row>

          <Divider orientation="left" plain>
            默认接口地址
          </Divider>
          <Form.Item
            name="authorizationUrl"
            label={
              isLdap
                ? 'LDAP 目录服务 URL'
                : isCas
                  ? 'CAS 登录地址 URL'
                  : isSaml
                    ? 'SAML IdP SSO 地址 URL'
                    : '登录 / 授权接口 URL'
            }
            rules={[
              { required: true, message: isLdap ? '请输入 LDAP 服务地址' : '请输入授权地址' },
              {
                pattern: isLdap ? /^(ldaps?|https?):\/\//i : /^https?:\/\//i,
                message: isLdap ? '必须是 ldap(s):// 或 http(s):// 地址' : '必须是 http(s) 地址',
              },
            ]}
            extra={
              isLdap
                ? 'LDAP 采用 FORM 账号密码认证；Bind DN、口令与 Base DN 由组织在 IAM 中维护。'
                : undefined
            }
          >
            <Input
              placeholder={
                isLdap
                  ? 'ldaps://ldap.example.edu:636'
                  : isCas
                    ? 'https://cas.example.edu/cas/login'
                    : isSaml
                      ? 'https://idp.example.edu/saml2/sso'
                      : 'https://example.com/oauth/authorize'
              }
            />
          </Form.Item>
          {!isLdap && (
            <>
              <Row gutter={16}>
                <Col span={12}>
                  <Form.Item
                    name="tokenUrl"
                    label={
                      isCas
                        ? 'CAS 票据校验 URL（serviceValidate）'
                        : isSaml
                          ? 'IdP Metadata URL（可选）'
                          : 'Token 接口 URL'
                    }
                    rules={[{ pattern: /^https?:\/\//i, message: '必须是 http(s) 地址' }]}
                  >
                    <Input
                      placeholder={
                        isCas
                          ? 'https://cas.example.edu/cas/serviceValidate'
                          : 'https://example.com/oauth/token'
                      }
                    />
                  </Form.Item>
                </Col>
                <Col span={12}>
                  <Form.Item
                    name="userinfoUrl"
                    label={isCas || isSaml ? '扩展属性接口 URL（可选）' : '用户信息接口 URL'}
                    rules={[{ pattern: /^https?:\/\//i, message: '必须是 http(s) 地址' }]}
                  >
                    <Input placeholder="https://example.com/api/user" />
                  </Form.Item>
                </Col>
              </Row>
              <Form.Item
                name="qrLoginUrl"
                label="扫码登录 URL"
                rules={[{ pattern: /^https?:\/\//i, message: '必须是 http(s) 地址' }]}
                extra="可使用 {clientId}、{redirectUri} 占位符；组织实际凭据由 IAM 在跳转时填充。"
              >
                <Input placeholder="https://example.com/login?app_id={clientId}" />
              </Form.Item>
            </>
          )}
          <Row gutter={16}>
            <Col span={12}>
              <Form.Item name="scopes" label="默认 Scope">
                <Input placeholder="例如：read:user user:email" />
              </Form.Item>
            </Col>
            <Col span={12}>
              <Form.Item name="icon" label="图标标识">
                <Input placeholder="可选，例如：GitHub" maxLength={40} />
              </Form.Item>
            </Col>
          </Row>
          <Form.Item name="description" label="说明">
            <Input.TextArea rows={3} placeholder="渠道用途、申请入口或注意事项" maxLength={500} />
          </Form.Item>
        </Form>
      </Modal>
    </PageContainer>
  );
}
