import { EditOutlined, ThunderboltOutlined } from '@ant-design/icons';
import {
  PageContainer,
  ProTable,
  type ActionType,
  type ProColumns,
} from '@ant-design/pro-components';
import { Alert, Badge, Button, Form, Input, Modal, Space, Tag, Typography, message } from 'antd';
import { useEffect, useRef, useState } from 'react';
import { formatLocalTime } from '@/utils/time';
import {
  listServices,
  testServiceHost,
  updateServiceHost,
  type ServiceRow,
  type ServiceTestResult,
} from '@/services/platform';

export default function Services() {
  const actionRef = useRef<ActionType>();
  const [form] = Form.useForm<{ host: string }>();
  const [editing, setEditing] = useState<ServiceRow>();
  const [open, setOpen] = useState(false);
  const [testing, setTesting] = useState(false);
  const [saving, setSaving] = useState(false);
  const [testResult, setTestResult] = useState<ServiceTestResult>();
  const [summary, setSummary] = useState<ServiceRow[]>([]);

  useEffect(() => {
    if (open) {
      form.setFieldsValue({ host: editing?.host ?? '' });
      setTestResult(undefined);
    }
  }, [open, editing, form]);

  const openEdit = (row: ServiceRow) => {
    setEditing(row);
    setOpen(true);
  };

  const runTest = async () => {
    if (!editing) return;
    const { host } = await form.validateFields();
    setTesting(true);
    try {
      setTestResult(await testServiceHost(editing.code, host));
    } catch (error) {
      setTestResult({
        ok: false,
        statusCode: 0,
        latencyMs: 0,
        message: (error as Error).message,
        endpoint: '',
      });
    } finally {
      setTesting(false);
    }
  };

  const save = async () => {
    if (!editing) return;
    const { host } = await form.validateFields();
    setSaving(true);
    try {
      await updateServiceHost(editing.code, host);
      message.success('已保存，后台探测任务已启动');
      setOpen(false);
      actionRef.current?.reload();
    } finally {
      setSaving(false);
    }
  };

  const columns: ProColumns<ServiceRow>[] = [
    {
      title: '服务',
      dataIndex: 'name',
      render: (_, row) => (
        <span>
          <Typography.Text strong>{row.name}</Typography.Text>
          <Typography.Text type="secondary" style={{ fontSize: 11, marginLeft: 8 }}>
            {row.code}
          </Typography.Text>
        </span>
      ),
    },
    {
      title: '协议',
      dataIndex: 'protocol',
      width: 90,
      render: (_, row) => <Tag color="blue">{row.protocol}</Tag>,
    },
    { title: '端口', dataIndex: 'port', width: 90 },
    {
      title: '主机地址',
      width: 220,
      render: (_, row) =>
        row.configured ? (
          <Typography.Text copyable>{row.host}</Typography.Text>
        ) : (
          <Tag color="error">缺失</Tag>
        ),
    },
    {
      title: '版本',
      dataIndex: 'app_version',
      width: 130,
      render: (_, row) => row.app_version || '—',
    },
    {
      title: '健康状态',
      dataIndex: 'state',
      width: 120,
      render: (_, row) => (
        <Badge
          status={row.state === 'UP' ? 'success' : row.state === 'DOWN' ? 'error' : 'default'}
          text={row.state === 'UP' ? '在线' : row.state === 'DOWN' ? '离线' : '未探测'}
        />
      ),
    },
    {
      title: '最近探测',
      dataIndex: 'last_checked_at',
      width: 175,
      render: (value) => formatLocalTime(value as string),
    },
    {
      title: '操作',
      valueType: 'option',
      width: 100,
      render: (_, row) => [
        <a key="edit" onClick={() => openEdit(row)}>
          <EditOutlined /> 编辑
        </a>,
      ],
    },
  ];

  return (
    <PageContainer
      className="lqedu-services-page"
      title="服务项"
      subTitle="11 个平台服务；协议与端口由底座统一规划，只需填写主机地址"
    >
      <div className="lqedu-service-summary">
        <strong>运行概览</strong>
        <Space size={20} wrap>
          <Badge status="success" text={`在线 ${summary.filter((row) => row.state === 'UP').length}`} />
          <Badge status="error" text={`离线 ${summary.filter((row) => row.state === 'DOWN').length}`} />
          <Badge
            status="default"
            text={`未探测 ${summary.filter((row) => row.state !== 'UP' && row.state !== 'DOWN').length}`}
          />
          <Typography.Text type="secondary">
            配置完成 {summary.filter((row) => row.configured).length}/{summary.length || 11}
          </Typography.Text>
        </Space>
      </div>

      <ProTable<ServiceRow>
        className="lqedu-services-table"
        rowKey="code"
        size="small"
        actionRef={actionRef}
        search={false}
        options={false}
        pagination={false}
        polling={10000}
        request={async () => {
          const data = await listServices();
          setSummary(data);
          return { data, success: true };
        }}
        columns={columns}
      />

      <Modal
        title={editing ? `编辑服务 · ${editing.name}` : '编辑服务'}
        open={open}
        onCancel={() => setOpen(false)}
        width={520}
        footer={
          <Space style={{ width: '100%', justifyContent: 'space-between' }}>
            <Button icon={<ThunderboltOutlined />} loading={testing} onClick={runTest}>
              测试连接
            </Button>
            <Space>
              <Button onClick={() => setOpen(false)}>取消</Button>
              <Button type="primary" loading={saving} onClick={save}>
                保存
              </Button>
            </Space>
          </Space>
        }
      >
        <Space direction="vertical" size={12} style={{ width: '100%' }}>
          <Typography.Text type="secondary">
            {editing
              ? `通信方式：${editing.protocol}，固定端口 ${editing.port}，健康路径 ${editing.health_path}`
              : ''}
          </Typography.Text>
          <Form form={form} layout="vertical">
            <Form.Item
              name="host"
              label="主机地址"
              extra="填写域名、主机名或 IPv4 即可；不要带 http:// 或端口"
              rules={[
                { required: true, message: '请填写主机地址' },
                {
                  pattern: /^[A-Za-z0-9][A-Za-z0-9.-]*[A-Za-z0-9]$|^[A-Za-z0-9]$/,
                  message: '主机地址格式不正确',
                },
              ]}
            >
              <Input placeholder="例如 127.0.0.1 或 lqedu-api.internal" allowClear />
            </Form.Item>
          </Form>
          {testResult &&
            (testResult.ok ? (
              <Alert
                type="success"
                showIcon
                message={`连接成功 · ${
                  testResult.version ? `版本 ${testResult.version}` : '版本未知'
                } · ${testResult.latencyMs}ms`}
              />
            ) : (
              <Alert type="error" showIcon message={testResult.message} />
            ))}
        </Space>
      </Modal>
    </PageContainer>
  );
}