import { PlusOutlined, ThunderboltOutlined } from '@ant-design/icons';
import {
  ModalForm,
  PageContainer,
  ProFormDigit,
  ProFormSelect,
  ProFormText,
  ProTable,
  type ActionType,
  type ProColumns,
} from '@ant-design/pro-components';
import { Alert, Button, Form, Popconfirm, Space, Tag, Tooltip, message } from 'antd';
import { useRef, useState } from 'react';
import {
  createDatasource,
  deleteDatasource,
  listDatasources,
  testDatasource,
  testDatasourceConnection,
  updateDatasource,
  type DatasourceInput,
  type DatasourceRow,
  type DatasourceTestResult,
} from '@/services/platform';
import { formatLocalTime } from '@/utils/time';

const ROLE_OPTIONS = [
  { label: '业务库', value: 'BUSINESS' },
  { label: '日志库', value: 'LOG' },
  { label: '调度库', value: 'SCHED' },
  { label: '监控库', value: 'OBSERVABILITY' },
];

const ENGINE_OPTIONS = [
  { label: 'PostgreSQL', value: 'POSTGRESQL' },
  { label: 'KingBaseES', value: 'KINGBASE' },
  { label: 'MySQL', value: 'MYSQL' },
  { label: 'ClickHouse', value: 'CLICKHOUSE' },
];

const STATE_OPTIONS = [
  { label: '草稿', value: 'DRAFT' },
  { label: '启用', value: 'ACTIVE' },
  { label: '禁用', value: 'DISABLED' },
  { label: '维护中', value: 'MAINTENANCE' },
];

const roleLabels = Object.fromEntries(ROLE_OPTIONS.map((item) => [item.value, item.label]));
const engineLabels = Object.fromEntries(ENGINE_OPTIONS.map((item) => [item.value, item.label]));

const stateMeta: Record<string, { text: string; color: string }> = {
  ACTIVE: { text: '启用', color: 'green' },
  DISABLED: { text: '禁用', color: 'red' },
  DRAFT: { text: '草稿', color: 'orange' },
  MAINTENANCE: { text: '维护中', color: 'orange' },
};

export default function Datasource() {
  const actionRef = useRef<ActionType>();
  const [form] = Form.useForm<DatasourceInput>();
  const [open, setOpen] = useState(false);
  const [editing, setEditing] = useState<DatasourceRow>();
  const [testing, setTesting] = useState(false);
  const [testResult, setTestResult] = useState<DatasourceTestResult>();

  const submit = async (values: DatasourceInput) => {
    const action = editing ? '更新' : '新增';
    const saved = editing
      ? await updateDatasource(editing.id, values)
      : await createDatasource(values);
    setOpen(false);
    setEditing(undefined);
    setTestResult(undefined);
    message.success(`数据源已${action}，正在自动测试连接`);
    try {
      await testDatasource(saved.id);
    } catch {
      message.warning('自动测试任务提交失败，请手动测试连接');
    }
    actionRef.current?.reload();
    return true;
  };

  const runTest = async () => {
    let values: DatasourceInput;
    try {
      values = (await form.validateFields([
        'engine',
        'host',
        'port',
        'databaseName',
        'username',
        'password',
      ])) as DatasourceInput;
    } catch {
      return;
    }
    setTesting(true);
    try {
      setTestResult(
        await testDatasourceConnection({
          id: editing?.id,
          engine: values.engine,
          host: values.host,
          port: values.port,
          databaseName: values.databaseName,
          username: values.username,
          password: values.password,
        }),
      );
    } catch (error) {
      setTestResult({
        ok: false,
        message: (error as Error).message,
        latencyMs: 0,
      });
    } finally {
      setTesting(false);
    }
  };

  const columns: ProColumns<DatasourceRow>[] = [
    { title: '名称', dataIndex: 'name' },
    {
      title: '角色',
      dataIndex: 'role',
      width: 110,
      render: (_, row) => roleLabels[row.role] ?? row.role,
    },
    {
      title: '数据库类型',
      dataIndex: 'engine',
      width: 130,
      render: (_, row) => engineLabels[row.engine] ?? row.engine,
    },
    {
      title: '连接目标',
      width: 240,
      render: (_, row) =>
        row.host ? `${row.host}:${row.port ?? '—'} / ${row.database_name ?? '—'}` : '—',
    },
    {
      title: '状态',
      dataIndex: 'state',
      width: 110,
      render: (_, row) => {
        const meta = stateMeta[row.state] ?? { text: row.state, color: 'default' };
        return <Tag color={meta.color}>{meta.text}</Tag>;
      },
    },
    { title: '连接池', width: 100, render: (_, row) => `${row.pool_min}–${row.pool_max}` },
    {
      title: '最近探测',
      width: 220,
      render: (_, row) =>
        row.last_tested_at ? (
          <Tooltip title={row.last_test_note}>
            <Space size={6}>
              <Tag color={row.last_test_ok === 1 ? 'green' : 'red'}>
                {row.last_test_ok === 1 ? '连接正常' : '连接断开'}
              </Tag>
              <span style={{ fontSize: 12 }}>{formatLocalTime(row.last_tested_at)}</span>
            </Space>
          </Tooltip>
        ) : (
          <Tag color="orange">未测试</Tag>
        ),
    },
    {
      title: '操作',
      valueType: 'option',
      width: 220,
      render: (_, row) => [
        <a
          key="test"
          onClick={async () => {
            await testDatasource(row.id);
            message.success('已提交测试任务，见底部任务面板');
          }}
        >
          测试连接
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
          title="删除该数据源？"
          onConfirm={async () => {
            await deleteDatasource(row.id);
            message.success('已删除');
            actionRef.current?.reload();
          }}
        >
          <a style={{ color: '#cf1322' }}>删除</a>
        </Popconfirm>,
      ],
    },
  ];

  return (
    <PageContainer
      title="数据源"
      subTitle="业务库登记与维护；兼容 PostgreSQL 18+ / MySQL 5.7+，保存后自动测试连接，连接口令加密存储"
    >
      <ProTable<DatasourceRow>
        rowKey="id"
        actionRef={actionRef}
        search={false}
        options={false}
        polling={5000}
        request={async () => ({ data: await listDatasources(), success: true })}
        columns={columns}
        toolBarRender={() => [
          <Button
            key="add"
            type="primary"
            icon={<PlusOutlined />}
            onClick={() => {
              setEditing(undefined);
              setTestResult(undefined);
              setOpen(true);
            }}
          >
            新增数据源
          </Button>,
        ]}
      />

      <ModalForm<DatasourceInput>
        form={form}
        title={editing ? '编辑数据源' : '新增数据源'}
        open={open}
        width={960}
        onOpenChange={(value) => {
          setOpen(value);
          setTestResult(undefined);
          if (!value) setEditing(undefined);
        }}
        onValuesChange={() => {
          if (testResult) setTestResult(undefined);
        }}
        initialValues={
          editing
            ? {
                name: editing.name,
                role: editing.role,
                engine: editing.engine,
                host: editing.host,
                port: editing.port,
                databaseName: editing.database_name,
                username: editing.username,
                defaultSchema: editing.default_schema,
                poolMin: editing.pool_min,
                poolMax: editing.pool_max,
                state: editing.state,
              }
            : { role: 'BUSINESS', engine: 'POSTGRESQL', state: 'DRAFT', poolMin: 2, poolMax: 20 }
        }
        modalProps={{ destroyOnHidden: true, className: 'lqedu-datasource-modal' }}
        submitter={{
          searchConfig: { submitText: '确定', resetText: '取消' },
          render: (_, dom) => [
            dom[0],
            <Button
              key="test"
              icon={<ThunderboltOutlined />}
              loading={testing}
              onClick={runTest}
            >
              测试连接
            </Button>,
            dom[1],
          ],
        }}
        onFinish={submit}
      >
        {testResult && (
          <Alert
            style={{ marginBottom: 12 }}
            type={testResult.ok ? 'success' : 'error'}
            showIcon
            message={
              testResult.ok
                ? `连接成功 · ${testResult.version ?? '版本未知'} · ${testResult.latencyMs}ms`
                : `连接失败：${testResult.message}`
            }
          />
        )}
        <div className="lqedu-form-grid">
          <div className="lqedu-field lqedu-field-span-2">
            <ProFormText name="name" label="名称" rules={[{ required: true }]} />
          </div>
          <div className="lqedu-field">
            <ProFormSelect name="role" label="角色" options={ROLE_OPTIONS} />
          </div>
          <div className="lqedu-field">
            <ProFormSelect name="engine" label="数据库类型" options={ENGINE_OPTIONS} />
          </div>
          <div className="lqedu-field">
            <ProFormText name="host" label="主机" placeholder="127.0.0.1" />
          </div>
          <div className="lqedu-field">
            <ProFormDigit name="port" label="端口" min={1} max={65535} />
          </div>
          <div className="lqedu-field">
            <ProFormText name="databaseName" label="数据库" />
          </div>
          <div className="lqedu-field">
            <ProFormText name="defaultSchema" label="默认 Schema" />
          </div>
          <div className="lqedu-field">
            <ProFormText name="username" label="用户名" />
          </div>
          <div className="lqedu-field lqedu-field-span-2">
            <ProFormText.Password
              name="password"
              label="口令"
              placeholder={editing ? '留空则沿用已保存口令' : '连接口令'}
            />
          </div>
          <div className="lqedu-field">
            <ProFormSelect name="state" label="状态" options={STATE_OPTIONS} />
          </div>
          <div className="lqedu-field">
            <ProFormDigit name="poolMin" label="池下限" min={0} />
          </div>
          <div className="lqedu-field">
            <ProFormDigit name="poolMax" label="池上限" min={1} />
          </div>
        </div>
      </ModalForm>
    </PageContainer>
  );
}