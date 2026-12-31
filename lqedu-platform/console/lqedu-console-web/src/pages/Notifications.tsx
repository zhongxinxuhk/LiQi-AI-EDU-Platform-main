import {
  BellOutlined,
  MailOutlined,
  PlusOutlined,
  ReloadOutlined,
  SearchOutlined,
  SendOutlined,
  ThunderboltOutlined,
} from '@ant-design/icons';
import {
  ModalForm,
  PageContainer,
  ProFormDependency,
  ProFormDigit,
  ProFormSelect,
  ProFormSwitch,
  ProFormText,
  ProTable,
  type ActionType,
  type ProColumns,
} from '@ant-design/pro-components';
import {
  Alert,
  Button,
  Card,
  Col,
  Empty,
  Form,
  Input,
  Modal,
  Popconfirm,
  Row,
  Segmented,
  Space,
  Statistic,
  Tag,
  Tooltip,
  Typography,
  message,
} from 'antd';
import { useCallback, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import {
  createNotifyChannel,
  deleteNotifyChannel,
  listNotifyChannels,
  listNotifyPools,
  listServices,
  testNotifyChannel,
  updateNotifyChannel,
  type NotifyChannelInput,
  type NotifyChannelRow,
  type NotifyPool,
  type NotifyTestResult,
  type ServiceRow,
} from '@/services/platform';

const typeMeta: Record<string, { label: string; color: string; icon: ReactNode }> = {
  FEISHU_WEBHOOK: { label: '飞书 WebHook', color: 'blue', icon: <ThunderboltOutlined /> },
  EMAIL: { label: '邮件服务', color: 'green', icon: <MailOutlined /> },
};

const sceneMeta: Record<string, string> = {
  GENERAL: '通用',
  ALERT: '告警通知',
  TASK: '任务通知',
  AUDIT: '审计通知',
  TEACHING: '教学通知',
};

const sceneOptions = Object.entries(sceneMeta).map(([value, label]) => ({ value, label }));

const filterOptions = [
  { label: '全部', value: 'ALL' },
  { label: '飞书 WebHook', value: 'FEISHU_WEBHOOK' },
  { label: '邮件服务', value: 'EMAIL' },
];

export default function Notifications() {
  const actionRef = useRef<ActionType>();
  const [channels, setChannels] = useState<NotifyChannelRow[]>([]);
  const [pools, setPools] = useState<NotifyPool[]>([]);
  const [services, setServices] = useState<ServiceRow[]>([]);
  const [loading, setLoading] = useState(false);
  const [typeFilter, setTypeFilter] = useState('ALL');
  const [keyword, setKeyword] = useState('');
  const [open, setOpen] = useState(false);
  const [editing, setEditing] = useState<NotifyChannelRow>();
  const [testTarget, setTestTarget] = useState<NotifyChannelRow>();
  const [testing, setTesting] = useState(false);
  const [testResult, setTestResult] = useState<NotifyTestResult>();
  const [testForm] = Form.useForm<{ toEmail?: string; message?: string }>();

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const [channelRows, poolRows, serviceRows] = await Promise.all([
        listNotifyChannels(),
        listNotifyPools(),
        listServices().catch(() => []),
      ]);
      setChannels(channelRows);
      setPools(poolRows);
      setServices(serviceRows);
    } catch (error) {
      message.error(`通知渠道加载失败：${(error as Error).message}`);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  const filtered = useMemo(() => {
    const needle = keyword.trim().toLowerCase();
    return channels.filter((channel) => {
      if (typeFilter !== 'ALL' && channel.type !== typeFilter) return false;
      if (!needle) return true;
      return [channel.name, channel.scene, channel.from_address, channel.smtp_host, ...channel.service_names]
        .filter(Boolean)
        .some((value) => String(value).toLowerCase().includes(needle));
    });
  }, [channels, keyword, typeFilter]);

  const counts = useMemo(
    () => ({
      total: channels.length,
      feishu: channels.filter((channel) => channel.type === 'FEISHU_WEBHOOK').length,
      email: channels.filter((channel) => channel.type === 'EMAIL').length,
      pools: pools.length,
      remaining: pools.reduce((total, pool) => total + pool.remaining_quota, 0),
    }),
    [channels, pools],
  );

  const poolByService = useMemo(
    () => new Map(pools.map((pool) => [pool.service_id, pool])),
    [pools],
  );

  const submit = async (values: NotifyChannelInput) => {
    const payload: NotifyChannelInput = { ...values, serviceIds: values.serviceIds ?? [] };
    try {
      if (editing) {
        await updateNotifyChannel(editing.id, payload);
        message.success('通知渠道已更新');
      } else {
        await createNotifyChannel(payload);
        message.success('通知渠道已新增');
      }
    } catch (error) {
      message.error((error as Error).message);
      return false;
    }
    setOpen(false);
    setEditing(undefined);
    actionRef.current?.reload();
    await load();
    return true;
  };

  const openTest = (row: NotifyChannelRow) => {
    setTestTarget(row);
    setTestResult(undefined);
    testForm.setFieldsValue({
      toEmail: row.type === 'EMAIL' ? row.from_address : undefined,
      message: `FORGE AI LAB 通知渠道「${row.name}」连通性测试消息`,
    });
  };

  const runTest = async () => {
    if (!testTarget) return;
    const values = await testForm.validateFields();
    setTesting(true);
    setTestResult(undefined);
    try {
      const res = await testNotifyChannel(testTarget.id, values);
      setTestResult(res);
      if (res.ok) {
        message.success(res.message);
      } else {
        message.warning(res.message);
      }
      await load();
    } catch (error) {
      message.error(`测试调用失败：${(error as Error).message}`);
    } finally {
      setTesting(false);
    }
  };

  const columns: ProColumns<NotifyChannelRow>[] = [
    {
      title: '渠道名称',
      dataIndex: 'name',
      width: 240,
      render: (_, row) => (
        <span>
          <Typography.Text strong ellipsis style={{ maxWidth: 220 }}>
            {row.name}
          </Typography.Text>
          <div style={{ color: '#8c96a8', fontSize: 12 }}>
            {sceneMeta[row.scene] ?? row.scene}
          </div>
        </span>
      ),
    },
    {
      title: '类型',
      dataIndex: 'type',
      width: 140,
      render: (_, row) => {
        const meta = typeMeta[row.type];
        return (
          <Tag color={meta?.color} icon={meta?.icon}>
            {meta?.label ?? row.type}
          </Tag>
        );
      },
    },
    {
      title: '发送目标',
      dataIndex: 'from_address',
      width: 230,
      ellipsis: true,
      render: (_, row) =>
        row.type === 'EMAIL' ? (
          <span>
            <div>{row.from_address || '—'}</div>
            <div style={{ color: '#8c96a8', fontSize: 12 }}>
              {row.smtp_host}:{row.smtp_port}
            </div>
          </span>
        ) : (
          <Typography.Text type="secondary" ellipsis>
            飞书群机器人 WebHook
          </Typography.Text>
        ),
    },
    {
      title: '分配服务',
      dataIndex: 'service_names',
      render: (_, row) => (
        <Space size={[4, 4]} wrap>
          {row.service_names.length ? (
            row.service_names.map((name) => (
              <Tag key={name} color="processing" style={{ marginInlineEnd: 0 }}>
                {name}
              </Tag>
            ))
          ) : (
            <Typography.Text type="secondary">未分配</Typography.Text>
          )}
          {row.type === 'EMAIL' &&
            Math.max(
              0,
              ...row.service_ids.map((id) => poolByService.get(id)?.email_count ?? 0),
            ) > 1 && <Tag color="gold">资源池</Tag>}
        </Space>
      ),
    },
    {
      title: '邮件额度',
      dataIndex: 'daily_limit',
      width: 120,
      render: (_, row) =>
        row.type === 'EMAIL' ? (
          <span>
            {row.sent_today} / {row.daily_limit}
            <div style={{ color: '#8c96a8', fontSize: 12 }}>今日已用 / 上限</div>
          </span>
        ) : (
          <Typography.Text type="secondary">不限</Typography.Text>
        ),
    },
    {
      title: '状态',
      dataIndex: 'state',
      width: 100,
      render: (_, row) => (
        <Tooltip title={row.last_note || undefined}>
          <Tag color={row.enabled === 1 ? (row.state === 'UNKNOWN' ? 'orange' : 'green') : 'default'}>
            {row.enabled === 1 ? (row.state === 'UNKNOWN' ? '异常' : '已启用') : '已停用'}
          </Tag>
        </Tooltip>
      ),
    },
    {
      title: '操作',
      valueType: 'option',
      width: 165,
      render: (_, row) => [
        <a key="test" onClick={() => openTest(row)}>
          测试
        </a>,
        <a
          key="edit"
          onClick={() => {
            setEditing(row);
            setOpen(true);
          }}
        >
          编辑
        </a>,
        <Popconfirm
          key="delete"
          title="删除该通知渠道？"
          description="删除后，该渠道上的服务绑定也会一并解除。"
          onConfirm={async () => {
            await deleteNotifyChannel(row.id);
            message.success('已删除');
            actionRef.current?.reload();
            await load();
          }}
        >
          <a style={{ color: '#cf1322' }}>删除</a>
        </Popconfirm>,
      ],
    },
  ];

  return (
    <PageContainer
      title="通知管理"
      subTitle="飞书 WebHook 与邮件渠道"
      extra={[
        <Input
          key="search"
          allowClear
          prefix={<SearchOutlined />}
          placeholder="搜索名称、发件邮箱或服务"
          style={{ width: 240 }}
          value={keyword}
          onChange={(event) => setKeyword(event.target.value)}
        />,
        <Button key="refresh" icon={<ReloadOutlined />} onClick={load}>
          刷新
        </Button>,
        <Button
          key="add"
          type="primary"
          icon={<PlusOutlined />}
          onClick={() => {
            setEditing(undefined);
            setOpen(true);
          }}
        >
          新增通知渠道
        </Button>,
      ]}
    >
      <Row gutter={[12, 12]} style={{ marginBottom: 16 }}>
        {[
          { label: '通知渠道', value: counts.total, color: undefined },
          { label: '飞书 WebHook', value: counts.feishu, color: '#1677ff' },
          { label: '邮件账号', value: counts.email, color: '#389e0d' },
          { label: '邮件资源池', value: counts.pools, color: '#d48806' },
          { label: '池内剩余额度', value: counts.remaining, color: '#cf1322' },
        ].map((item) => (
          <Col key={item.label} flex="1 1 160px">
            <Card size="small">
              <Statistic
                title={item.label}
                value={item.value}
                valueStyle={item.color ? { color: item.color } : undefined}
              />
            </Card>
          </Col>
        ))}
      </Row>

      <div style={{ display: 'flex', alignItems: 'center', gap: 12, flexWrap: 'wrap', marginBottom: 12 }}>
        <Segmented
          options={filterOptions.map((filter) => ({
            ...filter,
            label: `${filter.label} ${filter.value === 'ALL'
              ? counts.total
              : filter.value === 'EMAIL' ? counts.email : counts.feishu}`,
          }))}
          value={typeFilter}
          onChange={(value) => setTypeFilter(String(value))}
        />
      </div>

      <ProTable<NotifyChannelRow>
        rowKey="id"
        actionRef={actionRef}
        search={false}
        options={false}
        toolBarRender={false}
        loading={loading}
        dataSource={filtered}
        columns={columns}
        pagination={false}
        locale={{
          emptyText: (
            <Empty
              image={Empty.PRESENTED_IMAGE_SIMPLE}
              description="还没有通知渠道；先添加飞书 WebHook 或邮件服务"
            />
          ),
        }}
      />

      <Card
        title={
          <Space>
            <BellOutlined />
            邮件资源池
          </Space>
        }
        extra={<Typography.Text type="secondary">多个邮箱绑定同一服务时自动汇总</Typography.Text>}
        style={{ marginTop: 16 }}
      >
        {pools.length === 0 ? (
          <Empty
            image={Empty.PRESENTED_IMAGE_SIMPLE}
            description="将两个以上邮件账号分配给同一服务后，会自动组成资源池"
          />
        ) : (
          <Row gutter={[16, 16]}>
            {pools.map((pool) => (
              <Col key={pool.service_id} xs={24} lg={12}>
                <Card size="small" style={{ background: '#f8fafc' }}>
                  <Space direction="vertical" size={8} style={{ width: '100%' }}>
                    <Space wrap>
                      <Typography.Text strong>{pool.service_name}</Typography.Text>
                      <Tag color="gold">{pool.email_count} 个邮箱</Tag>
                      <Tag color="green">
                        剩余 {pool.remaining_quota} / {pool.total_limit}
                      </Tag>
                    </Space>
                    <Space size={[6, 6]} wrap>
                      {pool.channels.map((channel) => (
                        <Tag key={channel.id}>
                          {channel.name} · {channel.remaining_quota}
                        </Tag>
                      ))}
                    </Space>
                  </Space>
                </Card>
              </Col>
            ))}
          </Row>
        )}
      </Card>

      <ModalForm<NotifyChannelInput>
        title={editing ? '编辑通知渠道' : '新增通知渠道'}
        open={open}
        onOpenChange={(value) => {
          setOpen(value);
          if (!value) setEditing(undefined);
        }}
        initialValues={
          editing
            ? {
                name: editing.name,
                type: editing.type,
                scene: editing.scene,
                enabled: editing.enabled === 1,
                smtpHost: editing.smtp_host,
                smtpPort: editing.smtp_port ?? 465,
                smtpUsername: editing.smtp_username,
                fromAddress: editing.from_address,
                fromName: editing.from_name,
                sslEnabled: editing.ssl_enabled !== 0,
                starttlsEnabled: editing.starttls_enabled === 1,
                dailyLimit: editing.daily_limit,
                priority: editing.priority,
                serviceIds: editing.service_ids,
              }
            : {
                type: 'FEISHU_WEBHOOK',
                scene: 'GENERAL',
                enabled: true,
                smtpPort: 465,
                sslEnabled: true,
                starttlsEnabled: false,
                dailyLimit: 400,
                priority: 100,
                serviceIds: [],
              }
        }
        width={960}
        modalProps={{ destroyOnHidden: true, className: 'lqedu-resource-modal' }}
        onFinish={submit}
      >
        <div className="lqedu-form-grid">
          <div className="lqedu-field lqedu-field-span-2">
            <ProFormText name="name" label="渠道名称" rules={[{ required: true }]} />
          </div>
          <div className="lqedu-field">
            <ProFormSelect
              name="type"
              label="类型"
              options={[
                { value: 'FEISHU_WEBHOOK', label: '飞书 WebHook' },
                { value: 'EMAIL', label: '邮件服务' },
              ]}
              rules={[{ required: true }]}
            />
          </div>
          <div className="lqedu-field">
            <ProFormSelect
              name="scene"
              label="应用场景"
              options={sceneOptions}
              rules={[{ required: true }]}
            />
          </div>

          <ProFormDependency name={['type']}>
            {({ type }) =>
              type === 'EMAIL' ? (
                <>
                  <div className="lqedu-field lqedu-field-span-2">
                    <ProFormText
                      name="smtpHost"
                      label="SMTP 主机"
                      placeholder="smtp.example.com"
                      rules={[{ required: true }]}
                    />
                  </div>
                  <div className="lqedu-field">
                    <ProFormDigit name="smtpPort" label="端口" min={1} max={65535} />
                  </div>
                  <div className="lqedu-field">
                    <ProFormText name="smtpUsername" label="SMTP 用户名" placeholder="留空默认使用发件邮箱" />
                  </div>
                  <div className="lqedu-field lqedu-field-span-2">
                    <ProFormText.Password
                      name="smtpPassword"
                      label="SMTP 口令"
                      placeholder={editing?.has_secret ? '已保存，留空不修改' : 'SMTP 授权码或口令'}
                    />
                  </div>
                  <div className="lqedu-field">
                    <ProFormText
                      name="fromAddress"
                      label="发件邮箱"
                      placeholder="noreply@example.com"
                      rules={[{ required: true }]}
                    />
                  </div>
                  <div className="lqedu-field">
                    <ProFormText name="fromName" label="发件人名称" />
                  </div>
                  <div className="lqedu-field">
                    <ProFormSwitch name="sslEnabled" label="SSL" />
                  </div>
                  <div className="lqedu-field">
                    <ProFormSwitch name="starttlsEnabled" label="STARTTLS" />
                  </div>
                  <div className="lqedu-field">
                    <ProFormDigit name="dailyLimit" label="每日额度" min={1} max={100000} />
                  </div>
                  <div className="lqedu-field">
                    <ProFormDigit
                      name="priority"
                      label="优先级"
                      min={0}
                      max={9999}
                      tooltip="数字越小，资源池优先使用"
                    />
                  </div>
                </>
              ) : (
                <div className="lqedu-field lqedu-field-span-4">
                  <ProFormText
                    name="webhookUrl"
                    label="飞书 WebHook 地址"
                    placeholder={
                      editing?.has_secret
                        ? '已保存，留空不修改'
                        : 'https://open.feishu.cn/open-apis/bot/v2/hook/...'
                    }
                    rules={editing ? [] : [{ required: true }]}
                  />
                </div>
              )
            }
          </ProFormDependency>

          <div className="lqedu-field lqedu-field-span-4">
            <ProFormSelect
              name="serviceIds"
              label="分配服务"
              tooltip="同一个服务可绑定多个通知渠道；邮件渠道绑定多个时自动组成资源池"
              options={services.map((service) => ({ value: service.id, label: service.name }))}
              fieldProps={{
                mode: 'multiple',
                showSearch: true,
                optionFilterProp: 'label',
                placeholder: '选择需要接收通知的服务，可多选',
              }}
            />
          </div>
          <div className="lqedu-field">
            <ProFormSwitch name="enabled" label="启用" />
          </div>
          <div className="lqedu-field lqedu-field-span-3">
            <Typography.Text type="secondary" style={{ fontSize: 12 }}>
              凭据使用 SM4-GCM 加密存储；同一服务绑定两个以上邮件渠道后，自动按优先级与剩余额度组成资源池。
            </Typography.Text>
          </div>
        </div>
      </ModalForm>

      <Modal
        title={
          <Space>
            <SendOutlined />
            {testTarget
              ? `测试通知渠道 · ${testTarget.name}（${typeMeta[testTarget.type]?.label ?? testTarget.type}）`
              : '测试通知渠道'}
          </Space>
        }
        open={Boolean(testTarget)}
        onCancel={() => {
          setTestTarget(undefined);
          setTestResult(undefined);
        }}
        onOk={runTest}
        okText={testTarget?.type === 'EMAIL' ? '发送测试邮件' : '发送测试消息'}
        cancelText="关闭"
        confirmLoading={testing}
        destroyOnHidden
      >
        <Form form={testForm} layout="vertical">
          {testTarget?.type === 'EMAIL' && (
            <Form.Item
              name="toEmail"
              label="测试收件邮箱"
              rules={[
                { required: true, message: '请输入测试收件邮箱' },
                { type: 'email', message: '请输入合法的邮箱地址' },
              ]}
              extra={`将通过 ${testTarget.smtp_host}:${testTarget.smtp_port}（发件人 ${testTarget.from_address}）真实发送一封测试邮件`}
            >
              <Input placeholder="recipient@example.com" />
            </Form.Item>
          )}
          <Form.Item name="message" label="测试消息内容">
            <Input.TextArea rows={3} maxLength={500} showCount />
          </Form.Item>
        </Form>

        {testResult && (
          <Alert
            type={testResult.ok ? 'success' : 'error'}
            showIcon
            message={testResult.ok ? `测试通过（耗时 ${testResult.latencyMs} ms）` : `测试失败（耗时 ${testResult.latencyMs} ms）`}
            description={testResult.message}
          />
        )}
      </Modal>
    </PageContainer>
  );
}