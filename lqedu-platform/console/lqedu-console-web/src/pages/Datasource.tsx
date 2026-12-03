import { LockOutlined, PlusOutlined, ThunderboltOutlined } from '@ant-design/icons';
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
import {
  Alert,
  Button,
  Checkbox,
  Form,
  Input,
  Modal,
  Popconfirm,
  Space,
  Tag,
  Tooltip,
  message,
} from 'antd';
import { useRef, useState } from 'react';
import {
  ApiRequestError,
  createDatasource,
  deleteDatasource,
  disableDatasource,
  enableDatasource,
  listDatasources,
  lockDatasource,
  testDatasource,
  testDatasourceConnection,
  unlockDatasource,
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

const ACTION_LINK_STYLE = { padding: 0, height: 22 };

function isLocked(row: DatasourceRow) {
  return Number(row.locked) === 1;
}

function lockTooltip(row: DatasourceRow) {
  const details = [
    row.lock_reason ? `原因：${row.lock_reason}` : null,
    row.locked_by ? `操作人：${row.locked_by}` : null,
    row.locked_at ? `时间：${formatLocalTime(row.locked_at)}` : null,
  ].filter(Boolean);
  return details.length > 0 ? details.join('；') : '锁定后禁止修改、删除和启停';
}

export default function Datasource() {
  const actionRef = useRef<ActionType>();
  const [form] = Form.useForm<DatasourceInput>();
  const [open, setOpen] = useState(false);
  const [editing, setEditing] = useState<DatasourceRow>();
  const [testing, setTesting] = useState(false);
  const [testResult, setTestResult] = useState<DatasourceTestResult>();
  const [busy, setBusy] = useState<string>();
  const [disableTarget, setDisableTarget] = useState<DatasourceRow>();
  const [disableReason, setDisableReason] = useState('');
  const [disableAcknowledged, setDisableAcknowledged] = useState(false);
  const [disabling, setDisabling] = useState(false);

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

  const runLifecycle = async (
    row: DatasourceRow,
    action: 'enable' | 'lock',
    task: () => Promise<unknown>,
    successText: string,
  ) => {
    if (busy) return;
    setBusy(`${row.id}:${action}`);
    try {
      await task();
      message.success(successText);
      actionRef.current?.reload();
    } catch (error) {
      message.error(`${action === 'enable' ? '启用' : '锁定'}失败：${(error as Error).message}`);
    } finally {
      setBusy(undefined);
    }
  };

  const unlockRow = async (row: DatasourceRow) => {
    if (busy) return;
    setBusy(`${row.id}:unlock`);
    try {
      await unlockDatasource(row.id);
      message.success(`数据源「${row.name}」已解锁`);
      actionRef.current?.reload();
    } catch (error) {
      if (error instanceof ApiRequestError && error.status === 403) {
        Modal.error({
          title: '无法解锁',
          content: error.message || '当前账号没有审批角色，无法解锁。',
          okText: '知道了',
        });
      } else {
        message.error(`解锁失败：${(error as Error).message}`);
      }
    } finally {
      setBusy(undefined);
    }
  };

  const openDisable = (row: DatasourceRow) => {
    setDisableTarget(row);
    setDisableReason('');
    setDisableAcknowledged(false);
  };

  const closeDisable = () => {
    if (disabling) return;
    setDisableTarget(undefined);
    setDisableReason('');
    setDisableAcknowledged(false);
  };

  const submitDisable = async () => {
    if (!disableTarget) return;
    const reason = disableReason.trim();
    if (!reason || !disableAcknowledged) return;
    setDisabling(true);
    try {
      await disableDatasource(disableTarget.id, { reason, confirm: true });
      message.success(`数据源「${disableTarget.name}」已禁用`);
      setDisableTarget(undefined);
      setDisableReason('');
      setDisableAcknowledged(false);
      actionRef.current?.reload();
    } catch (error) {
      message.error(`禁用失败：${(error as Error).message}`);
    } finally {
      setDisabling(false);
    }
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
      width: 160,
      render: (_, row) => {
        const meta = stateMeta[row.state] ?? { text: row.state, color: 'default' };
        return (
          <Space size={4} wrap>
            <Tag color={meta.color}>{meta.text}</Tag>
            {isLocked(row) && (
              <Tooltip title={lockTooltip(row)}>
                <Tag color="gold" icon={<LockOutlined />}>
                  已锁定
                </Tag>
              </Tooltip>
            )}
          </Space>
        );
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
      width: 300,
      render: (_, row) => {
        const locked = isLocked(row);
        const rowBusy = busy?.startsWith(`${row.id}:`) ?? false;
        const lockHint = locked ? '数据源已锁定，请先解锁' : undefined;
        return (
          <Space size={4} wrap>
            <Button
              type="link"
              size="small"
              style={ACTION_LINK_STYLE}
              disabled={locked || rowBusy}
              title={lockHint}
              onClick={async () => {
                try {
                  await testDatasource(row.id);
                  message.success('已提交测试任务，见底部任务面板');
                } catch (error) {
                  message.error(`测试连接提交失败：${(error as Error).message}`);
                }
              }}
            >
              测试连接
            </Button>
            <Button
              type="link"
              size="small"
              style={ACTION_LINK_STYLE}
              disabled={locked || rowBusy}
              title={lockHint}
              onClick={() => {
                setEditing(row);
                setOpen(true);
              }}
            >
              编辑
            </Button>
            <Button
              type="link"
              size="small"
              style={ACTION_LINK_STYLE}
              disabled={locked || rowBusy || row.state === 'ACTIVE'}
              loading={busy === `${row.id}:enable`}
              title={locked ? lockHint : row.state === 'ACTIVE' ? '数据源已是启用状态' : undefined}
              onClick={() =>
                runLifecycle(
                  row,
                  'enable',
                  () => enableDatasource(row.id),
                  `数据源「${row.name}」已启用`,
                )
              }
            >
              启用
            </Button>
            <Button
              type="link"
              size="small"
              style={ACTION_LINK_STYLE}
              disabled={locked || rowBusy || row.state === 'DISABLED'}
              title={
                locked ? lockHint : row.state === 'DISABLED' ? '数据源已是禁用状态' : undefined
              }
              onClick={() => openDisable(row)}
            >
              禁用
            </Button>
            <Popconfirm
              title={`锁定数据源「${row.name}」？`}
              description="锁定后禁止修改、删除和启停，只能由审批角色解锁。"
              okText="锁定"
              cancelText="取消"
              disabled={locked || rowBusy || row.state !== 'ACTIVE'}
              onConfirm={() =>
                runLifecycle(
                  row,
                  'lock',
                  () => lockDatasource(row.id),
                  `数据源「${row.name}」已锁定`,
                )
              }
            >
              <Button
                type="link"
                size="small"
                style={ACTION_LINK_STYLE}
                disabled={locked || rowBusy || row.state !== 'ACTIVE'}
                loading={busy === `${row.id}:lock`}
                title={
                  locked
                    ? lockHint
                    : row.state !== 'ACTIVE'
                      ? '只有启用状态的数据源可以锁定'
                      : undefined
                }
              >
                锁定
              </Button>
            </Popconfirm>
            <Button
              type="link"
              size="small"
              style={ACTION_LINK_STYLE}
              disabled={!locked || rowBusy}
              loading={busy === `${row.id}:unlock`}
              title={!locked ? '数据源未锁定' : undefined}
              onClick={() => unlockRow(row)}
            >
              解锁
            </Button>
            <Popconfirm
              title="删除该数据源？"
              description="删除后不可恢复；存在服务绑定时后端会拒绝。"
              okText="删除"
              cancelText="取消"
              okButtonProps={{ danger: true }}
              disabled={locked || rowBusy}
              onConfirm={async () => {
                try {
                  await deleteDatasource(row.id);
                  message.success('已删除');
                  actionRef.current?.reload();
                } catch (error) {
                  message.error(`删除失败：${(error as Error).message}`);
                }
              }}
            >
              <Button
                type="link"
                danger
                size="small"
                style={ACTION_LINK_STYLE}
                disabled={locked || rowBusy}
                title={lockHint}
              >
                删除
              </Button>
            </Popconfirm>
          </Space>
        );
      },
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

      <Modal
        open={Boolean(disableTarget)}
        title={disableTarget ? `禁用数据源「${disableTarget.name}」` : '禁用数据源'}
        okText="确认禁用"
        cancelText="取消"
        okButtonProps={{
          danger: true,
          disabled: !disableReason.trim() || !disableAcknowledged,
        }}
        confirmLoading={disabling}
        onOk={submitDisable}
        onCancel={closeDisable}
        destroyOnHidden
      >
        <Alert
          type="warning"
          showIcon
          message="禁用后该数据源不可用于新建绑定；已绑定服务继续使用最后快照。"
        />
        <div style={{ margin: '16px 0 8px', fontWeight: 500 }}>
          禁用原因 <span style={{ color: '#ff4d4f' }}>*</span>
        </div>
        <Input.TextArea
          rows={3}
          maxLength={200}
          showCount
          placeholder="请填写禁用原因，例如：数据库计划内迁移"
          value={disableReason}
          onChange={(event) => setDisableReason(event.target.value)}
        />
        <Checkbox
          style={{ marginTop: 12 }}
          checked={disableAcknowledged}
          onChange={(event) => setDisableAcknowledged(event.target.checked)}
        >
          我已了解禁用影响，确认继续禁用
        </Checkbox>
      </Modal>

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
              testResult.ok ? `连接成功 · ${testResult.message}` : `连接失败：${testResult.message}`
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
            <ProFormText name="username" label="用户名" />
          </div>
          <div className="lqedu-field">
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