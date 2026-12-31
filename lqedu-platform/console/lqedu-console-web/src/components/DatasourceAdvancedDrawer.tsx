import {
  CheckCircleOutlined,
  CopyOutlined,
  PlusOutlined,
  ReloadOutlined,
  SyncOutlined,
} from '@ant-design/icons';
import {
  Alert,
  Button,
  Card,
  Descriptions,
  Drawer,
  Form,
  Input,
  InputNumber,
  Modal,
  Popconfirm,
  Select,
  Space,
  Table,
  Tabs,
  Tag,
  Typography,
  message,
} from 'antd';
import { useCallback, useEffect, useState } from 'react';
import {
  approveDatasourceChange,
  createDatasourceChange,
  createDatasourceNode,
  deleteDatasourceNode,
  disableDatasourceNode,
  enableDatasourceNode,
  executeDatasourceChange,
  generateReplicationScript,
  getDatasourceReplication,
  listDatasourceChanges,
  listDatasourceNodes,
  rejectDatasourceChange,
  reportReplicationLag,
  rollbackDatasourceChange,
  type DatasourceChangeRow,
  type DatasourceNodeInput,
  type DatasourceNodeRow,
  type DatasourceRow,
  type ReplicationDetail,
} from '@/services/platform';
import { formatLocalTime } from '@/utils/time';

type Props = {
  datasource?: DatasourceRow;
  open: boolean;
  onClose: () => void;
  onChanged?: () => void;
};

const CHANGE_KIND_OPTIONS = [
  { label: '参数调整 (PARAM)', value: 'PARAM' },
  { label: '新增备库 (ADD_STANDBY)', value: 'ADD_STANDBY' },
  { label: '主备切换 (PROMOTE)', value: 'PROMOTE' },
  { label: '引擎切换 (SWITCH_ENGINE)', value: 'SWITCH_ENGINE' },
  { label: '数据迁移 (MIGRATE)', value: 'MIGRATE' },
];

const CHANGE_STATE_META: Record<string, { text: string; color: string }> = {
  PENDING: { text: '待审批', color: 'orange' },
  APPROVED: { text: '已审批', color: 'blue' },
  REJECTED: { text: '已驳回', color: 'red' },
  RUNNING: { text: '执行中', color: 'processing' },
  DONE: { text: '已完成', color: 'green' },
  FAILED: { text: '失败', color: 'red' },
  ROLLED_BACK: { text: '已回滚', color: 'default' },
};

const REP_STATE_META: Record<string, { text: string; color: string }> = {
  HEALTHY: { text: '复制健康', color: 'green' },
  LAGGING: { text: '存在延迟', color: 'orange' },
  BROKEN: { text: '复制断开', color: 'red' },
  UNKNOWN: { text: '未观测', color: 'default' },
};

/**
 * 数据源详情与高级运维抽屉：物理主备节点（UI-04/ACR-3/5）、主备复制脚本与延迟（UI-06/ACR-7）、变更工单双人审批（UI-07/ACR-8）。
 */
export default function DatasourceAdvancedDrawer({ datasource, open, onClose, onChanged }: Props) {
  const [nodes, setNodes] = useState<DatasourceNodeRow[]>([]);
  const [replication, setReplication] = useState<ReplicationDetail>();
  const [changes, setChanges] = useState<DatasourceChangeRow[]>([]);
  const [loading, setLoading] = useState(false);

  const [nodeModalOpen, setNodeModalOpen] = useState(false);
  const [nodeForm] = Form.useForm<DatasourceNodeInput>();
  const [lagValue, setLagValue] = useState<number>(0.2);

  const [ticketModalOpen, setTicketModalOpen] = useState(false);
  const [ticketForm] = Form.useForm();

  const loadAll = useCallback(async () => {
    if (!datasource) return;
    setLoading(true);
    try {
      const [nodeList, repData, changeList] = await Promise.all([
        listDatasourceNodes(datasource.id),
        getDatasourceReplication(datasource.id),
        listDatasourceChanges(datasource.id),
      ]);
      setNodes(nodeList);
      setReplication(repData);
      setChanges(changeList);
    } catch (error) {
      message.error(`加载数据源详情失败：${(error as Error).message}`);
    } finally {
      setLoading(false);
    }
  }, [datasource]);

  useEffect(() => {
    if (open && datasource) {
      loadAll();
    }
  }, [open, datasource, loadAll]);

  const handleAddNode = async () => {
    if (!datasource) return;
    const values = await nodeForm.validateFields();
    try {
      await createDatasourceNode(datasource.id, values);
      message.success('物理节点已添加');
      setNodeModalOpen(false);
      nodeForm.resetFields();
      loadAll();
      onChanged?.();
    } catch (error) {
      message.error(`新增节点失败：${(error as Error).message}`);
    }
  };

  const handleGenerateScript = async () => {
    if (!datasource) return;
    try {
      await generateReplicationScript(datasource.id);
      message.success('主备复制配置脚本已生成');
      loadAll();
    } catch (error) {
      message.error(`生成脚本失败：${(error as Error).message}`);
    }
  };

  const handleReportLag = async (broken = false) => {
    if (!datasource) return;
    try {
      await reportReplicationLag(datasource.id, broken ? { broken: true } : { lagSeconds: lagValue });
      message.success(broken ? '已标记复制断链' : '已回填复制延迟');
      loadAll();
    } catch (error) {
      message.error(`回填延迟失败：${(error as Error).message}`);
    }
  };

  const handleCreateTicket = async () => {
    if (!datasource) return;
    const values = await ticketForm.validateFields();
    try {
      const targetSpec: Record<string, unknown> = {};
      if (values.poolMin !== undefined) targetSpec.poolMin = values.poolMin;
      if (values.poolMax !== undefined) targetSpec.poolMax = values.poolMax;
      if (values.targetNodeId) targetSpec.targetNodeId = values.targetNodeId;
      await createDatasourceChange({
        datasourceId: datasource.id,
        kind: values.kind,
        reason: values.reason,
        targetSpec,
      });
      message.success('变更工单已提交，等待其他审批人签署');
      setTicketModalOpen(false);
      ticketForm.resetFields();
      loadAll();
    } catch (error) {
      message.error(`提交工单失败：${(error as Error).message}`);
    }
  };

  const rep = replication?.replication;
  const repMeta = REP_STATE_META[rep?.state ?? 'UNKNOWN'] ?? REP_STATE_META.UNKNOWN;

  return (
    <Drawer
      title={datasource ? `数据源运维详情 · ${datasource.name}` : '数据源详情'}
      width={920}
      open={open}
      onClose={onClose}
      destroyOnHidden
      extra={
        <Button icon={<ReloadOutlined />} onClick={loadAll} loading={loading}>
          刷新
        </Button>
      }
    >
      {datasource && (
        <Tabs
          items={[
            {
              key: 'summary',
              label: `摘要与主备节点 (${nodes.length})`,
              children: (
                <Space direction="vertical" size={16} style={{ width: '100%' }}>
                  <Descriptions column={3} size="small" bordered>
                    <Descriptions.Item label="名称">{datasource.name}</Descriptions.Item>
                    <Descriptions.Item label="引擎">{datasource.engine}</Descriptions.Item>
                    <Descriptions.Item label="角色">{datasource.role}</Descriptions.Item>
                    <Descriptions.Item label="主连接目标" span={2}>
                      {datasource.host
                        ? `${datasource.host}:${datasource.port ?? '—'} / ${datasource.database_name ?? '—'}`
                        : '—'}
                    </Descriptions.Item>
                    <Descriptions.Item label="连接池">
                      {datasource.pool_min} – {datasource.pool_max}
                    </Descriptions.Item>
                    <Descriptions.Item label="状态">{datasource.state}</Descriptions.Item>
                    <Descriptions.Item label="锁定状态">
                      {Number(datasource.locked) === 1 ? (
                        <Tag color="gold">已锁定（{datasource.locked_by || '管理员'}）</Tag>
                      ) : (
                        <Tag color="default">未锁定</Tag>
                      )}
                    </Descriptions.Item>
                    <Descriptions.Item label="最近探测">
                      {datasource.last_tested_at ? formatLocalTime(datasource.last_tested_at) : '未测试'}
                    </Descriptions.Item>
                  </Descriptions>

                  <Card
                    size="small"
                    title="物理节点列表（主库唯一 SYS-1005 · 备库读权重）"
                    extra={
                      <Button
                        type="primary"
                        size="small"
                        icon={<PlusOutlined />}
                        disabled={Number(datasource.locked) === 1}
                        onClick={() => {
                          nodeForm.setFieldsValue({
                            role: nodes.some((n) => n.role === 'PRIMARY' && n.enabled === 1)
                              ? 'STANDBY'
                              : 'PRIMARY',
                            host: datasource.host || '127.0.0.1',
                            port: datasource.port || 5432,
                            databaseName: datasource.database_name || 'lqedu_main',
                            username: datasource.username || 'postgres',
                            weight: 100,
                            enabled: true,
                          });
                          setNodeModalOpen(true);
                        }}
                      >
                        添加物理节点
                      </Button>
                    }
                  >
                    <Table<DatasourceNodeRow>
                      rowKey="id"
                      size="small"
                      pagination={false}
                      dataSource={nodes}
                      columns={[
                        {
                          title: '角色',
                          dataIndex: 'role',
                          width: 96,
                          render: (val) => (
                            <Tag color={val === 'PRIMARY' ? 'blue' : 'cyan'}>
                              {val === 'PRIMARY' ? '主库 PRIMARY' : '备库 STANDBY'}
                            </Tag>
                          ),
                        },
                        {
                          title: '地址与库名',
                          render: (_, r) => `${r.host}:${r.port} / ${r.database_name}`,
                        },
                        { title: '读权重', dataIndex: 'weight', width: 80 },
                        {
                          title: '延迟(s)',
                          dataIndex: 'lag_seconds',
                          width: 85,
                          render: (val) => (val === null || val === undefined ? '—' : `${val}s`),
                        },
                        {
                          title: '状态',
                          width: 90,
                          render: (_, r) => (
                            <Tag color={r.enabled === 1 ? 'green' : 'red'}>
                              {r.enabled === 1 ? '启用' : '已禁用'}
                            </Tag>
                          ),
                        },
                        {
                          title: '操作',
                          width: 150,
                          render: (_, r) => (
                            <Space size={4}>
                              {r.enabled === 1 ? (
                                <Button
                                  type="link"
                                  size="small"
                                  onClick={async () => {
                                    try {
                                      await disableDatasourceNode(datasource.id, r.id);
                                      message.success('节点已禁用并移除读权重');
                                      loadAll();
                                    } catch (e) {
                                      message.error((e as Error).message);
                                    }
                                  }}
                                >
                                  禁用
                                </Button>
                              ) : (
                                <Button
                                  type="link"
                                  size="small"
                                  onClick={async () => {
                                    try {
                                      await enableDatasourceNode(datasource.id, r.id);
                                      message.success('节点已启用');
                                      loadAll();
                                    } catch (e) {
                                      message.error((e as Error).message);
                                    }
                                  }}
                                >
                                  启用
                                </Button>
                              )}
                              <Popconfirm
                                title="确认删除该物理节点？"
                                onConfirm={async () => {
                                  try {
                                    await deleteDatasourceNode(datasource.id, r.id);
                                    message.success('节点已删除');
                                    loadAll();
                                  } catch (e) {
                                    message.error((e as Error).message);
                                  }
                                }}
                              >
                                <Button type="link" danger size="small">
                                  删除
                                </Button>
                              </Popconfirm>
                            </Space>
                          ),
                        },
                      ]}
                    />
                  </Card>
                </Space>
              ),
            },
            {
              key: 'replication',
              label: '主备复制与延迟 (UI-06)',
              children: (
                <Space direction="vertical" size={16} style={{ width: '100%' }}>
                  <Alert
                    type="info"
                    showIcon
                    message="底座仅生成复制配置脚本并观测延迟，不直接执行 pg_basebackup 或 CHANGE REPLICATION SOURCE 等不可逆数据库操作。"
                  />
                  <Card
                    size="small"
                    title={
                      <Space>
                        <span>复制状态</span>
                        <Tag color={repMeta.color}>{repMeta.text}</Tag>
                        {rep?.lag_seconds !== null && rep?.lag_seconds !== undefined && (
                          <Tag color="blue">延迟 {rep.lag_seconds}s</Tag>
                        )}
                      </Space>
                    }
                    extra={
                      <Space>
                        <Button
                          type="primary"
                          size="small"
                          icon={<SyncOutlined />}
                          onClick={handleGenerateScript}
                        >
                          生成复制脚本
                        </Button>
                        {rep?.script_text && (
                          <Button
                            size="small"
                            icon={<CopyOutlined />}
                            onClick={async () => {
                              await navigator.clipboard.writeText(rep.script_text || '');
                              message.success('复制脚本已复制到剪贴板');
                            }}
                          >
                            复制脚本
                          </Button>
                        )}
                      </Space>
                    }
                  >
                    <Space style={{ marginBottom: 12 }} wrap>
                      <span>DBA 回填观测延迟（秒）：</span>
                      <InputNumber
                        min={0}
                        step={0.1}
                        value={lagValue}
                        onChange={(v) => setLagValue(Number(v ?? 0))}
                        style={{ width: 120 }}
                      />
                      <Button size="small" onClick={() => handleReportLag(false)}>
                        更新延迟
                      </Button>
                      <Button size="small" danger onClick={() => handleReportLag(true)}>
                        标记断链
                      </Button>
                      {rep?.checked_at && (
                        <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                          最近观测：{formatLocalTime(rep.checked_at)}
                        </Typography.Text>
                      )}
                    </Space>
                    <pre
                      style={{
                        background: '#f7f9fc',
                        padding: 12,
                        borderRadius: 6,
                        fontSize: 12,
                        maxHeight: 340,
                        overflow: 'auto',
                        margin: 0,
                      }}
                    >
                      {rep?.script_text || '尚未生成复制脚本，点击右上角「生成复制脚本」按当前引擎与主备节点信息生成。'}
                    </pre>
                  </Card>
                </Space>
              ),
            },
            {
              key: 'changes',
              label: `变更工单 (${changes.length})`,
              children: (
                <Space direction="vertical" size={12} style={{ width: '100%' }}>
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                    <Typography.Text type="secondary">
                      双人审批约束：审批人 ≠ 提交人；未审批通过禁止执行（403）；执行后进入 72h 切换冷却期。
                    </Typography.Text>
                    <Button
                      type="primary"
                      size="small"
                      icon={<PlusOutlined />}
                      onClick={() => {
                        ticketForm.setFieldsValue({
                          kind: 'PARAM',
                          poolMin: datasource.pool_min,
                          poolMax: datasource.pool_max,
                        });
                        setTicketModalOpen(true);
                      }}
                    >
                      提交变更工单
                    </Button>
                  </div>
                  <Table<DatasourceChangeRow>
                    rowKey="id"
                    size="small"
                    pagination={{ pageSize: 8 }}
                    dataSource={changes}
                    columns={[
                      { title: '类型', dataIndex: 'kind', width: 120 },
                      {
                        title: '状态',
                        dataIndex: 'state',
                        width: 90,
                        render: (s) => {
                          const meta = CHANGE_STATE_META[s] ?? { text: s, color: 'default' };
                          return <Tag color={meta.color}>{meta.text}</Tag>;
                        },
                      },
                      { title: '提交人', dataIndex: 'requested_by', width: 90 },
                      { title: '审批人', dataIndex: 'approved_by', width: 90, render: (v) => v || '—' },
                      { title: '变更原因', dataIndex: 'reason', ellipsis: true },
                      {
                        title: '操作',
                        width: 210,
                        render: (_, row) => (
                          <Space size={4}>
                            {row.state === 'PENDING' && (
                              <>
                                <Button
                                  type="link"
                                  size="small"
                                  icon={<CheckCircleOutlined />}
                                  onClick={async () => {
                                    try {
                                      await approveDatasourceChange(row.id);
                                      message.success('工单已审批通过');
                                      loadAll();
                                    } catch (e) {
                                      message.error((e as Error).message);
                                    }
                                  }}
                                >
                                  通过
                                </Button>
                                <Button
                                  type="link"
                                  danger
                                  size="small"
                                  onClick={async () => {
                                    try {
                                      await rejectDatasourceChange(row.id);
                                      message.success('工单已驳回');
                                      loadAll();
                                    } catch (e) {
                                      message.error((e as Error).message);
                                    }
                                  }}
                                >
                                  驳回
                                </Button>
                              </>
                            )}
                            {row.state === 'APPROVED' && (
                              <Button
                                type="link"
                                size="small"
                                onClick={async () => {
                                  try {
                                    await executeDatasourceChange(row.id);
                                    message.success('变更工单已执行');
                                    loadAll();
                                    onChanged?.();
                                  } catch (e) {
                                    message.error((e as Error).message);
                                  }
                                }}
                              >
                                执行
                              </Button>
                            )}
                            {(row.state === 'DONE' || row.state === 'FAILED') && (
                              <Popconfirm
                                title="确认回滚该变更工单？"
                                onConfirm={async () => {
                                  try {
                                    await rollbackDatasourceChange(row.id);
                                    message.success('工单已回滚');
                                    loadAll();
                                    onChanged?.();
                                  } catch (e) {
                                    message.error((e as Error).message);
                                  }
                                }}
                              >
                                <Button type="link" danger size="small">
                                  回滚
                                </Button>
                              </Popconfirm>
                            )}
                          </Space>
                        ),
                      },
                    ]}
                  />
                </Space>
              ),
            },
          ]}
        />
      )}

      <Modal
        title="添加物理节点"
        open={nodeModalOpen}
        onOk={handleAddNode}
        onCancel={() => setNodeModalOpen(false)}
        destroyOnHidden
      >
        <Form form={nodeForm} layout="vertical">
          <Form.Item name="role" label="节点角色" rules={[{ required: true }]}>
            <Select
              options={[
                { label: '主库 PRIMARY（每数据源唯一）', value: 'PRIMARY' },
                { label: '备库 STANDBY', value: 'STANDBY' },
              ]}
            />
          </Form.Item>
          <Form.Item name="host" label="主机地址" rules={[{ required: true }]}>
            <Input />
          </Form.Item>
          <Form.Item name="port" label="端口" rules={[{ required: true }]}>
            <InputNumber min={1} max={65535} style={{ width: '100%' }} />
          </Form.Item>
          <Form.Item name="databaseName" label="库名" rules={[{ required: true }]}>
            <Input />
          </Form.Item>
          <Form.Item name="username" label="用户名" rules={[{ required: true }]}>
            <Input />
          </Form.Item>
          <Form.Item name="password" label="连接口令（SM4 加密存储）">
            <Input.Password />
          </Form.Item>
          <Form.Item name="weight" label="读权重" initialValue={100}>
            <InputNumber min={0} max={1000} style={{ width: '100%' }} />
          </Form.Item>
        </Form>
      </Modal>

      <Modal
        title="提交数据源变更工单"
        open={ticketModalOpen}
        onOk={handleCreateTicket}
        onCancel={() => setTicketModalOpen(false)}
        destroyOnHidden
      >
        <Form form={ticketForm} layout="vertical">
          <Form.Item name="kind" label="变更类型" rules={[{ required: true }]}>
            <Select options={CHANGE_KIND_OPTIONS} />
          </Form.Item>
          <Form.Item name="reason" label="变更原因（必填）" rules={[{ required: true }]}>
            <Input.TextArea rows={3} placeholder="说明变更背景、窗口与风险评估" />
          </Form.Item>
          <Space style={{ width: '100%' }}>
            <Form.Item name="poolMin" label="目标池下限">
              <InputNumber min={0} />
            </Form.Item>
            <Form.Item name="poolMax" label="目标池上限">
              <InputNumber min={1} />
            </Form.Item>
          </Space>
        </Form>
      </Modal>
    </Drawer>
  );
}
