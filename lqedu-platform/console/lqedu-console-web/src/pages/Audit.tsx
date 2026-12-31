import { AuditOutlined, ReloadOutlined, SearchOutlined } from '@ant-design/icons';
import { PageContainer, ProTable, type ProColumns } from '@ant-design/pro-components';
import {
  Button,
  Card,
  Col,
  Descriptions,
  Drawer,
  Empty,
  Input,
  Row,
  Select,
  Space,
  Statistic,
  Table,
  Tag,
  Typography,
  message,
} from 'antd';
import { useCallback, useEffect, useMemo, useState } from 'react';
import { listAudit, type AuditRow } from '@/services/platform';
import { formatLocalTime } from '@/utils/time';

const actionLabels: Record<string, string> = {
  ORGANIZATION_CREATE: '创建组织',
  ORGANIZATION_UPDATE: '修改组织',
  ORGANIZATION_DELETE: '删除组织',
  ORGANIZATION_SYNC: '同步组织到 IAM',
  ORG_IDP_CREATE: '接入身份供应商',
  ORG_IDP_UPDATE: '修改身份供应商',
  ORG_IDP_DELETE: '停用身份供应商',
  ORG_IDP_SET_DEFAULT: '设置默认身份供应商',
  IAM_CHANNEL_CREATE: '新增 IAM 渠道',
  IDP_CHANNEL_CREATE: '新增登录渠道',
  IDP_CHANNEL_UPDATE: '修改登录渠道',
  IDP_CHANNEL_DELETE: '删除登录渠道',
  IAM_CHANNEL_UPDATE: '修改 IAM 渠道',
  IAM_CHANNEL_DELETE: '删除 IAM 渠道',
  NOTIFY_CHANNEL_CREATE: '新增通知渠道',
  NOTIFY_CHANNEL_UPDATE: '修改通知渠道',
  NOTIFY_CHANNEL_DELETE: '删除通知渠道',
  MIDDLEWARE_CREATE: '新增中间件',
  MIDDLEWARE_UPDATE: '修改中间件',
  MIDDLEWARE_DELETE: '删除中间件',
  DATASOURCE_CREATE: '新增数据源',
  DATASOURCE_UPDATE: '修改数据源',
  DATASOURCE_DELETE: '删除数据源',
  DATASOURCE_ENABLE: '启用数据源',
  DATASOURCE_DISABLE: '禁用数据源',
  DATASOURCE_LOCK: '锁定数据源',
  DATASOURCE_UNLOCK: '解锁数据源',
  SERVICE_UPDATE: '修改服务地址',
  SERVICE_DATASOURCE_ASSIGN: '分配服务数据源',
  DATASOURCE_NODE_CREATE: '新增数据源物理节点',
  DATASOURCE_NODE_UPDATE: '修改数据源物理节点',
  DATASOURCE_NODE_ENABLE: '启用数据源物理节点',
  DATASOURCE_NODE_DISABLE: '禁用数据源物理节点',
  DATASOURCE_NODE_DELETE: '删除数据源物理节点',
  DATASOURCE_REPLICATION_SCRIPT: '生成主备复制脚本',
  DATASOURCE_REPLICATION_LAG: '更新复制延迟观测',
  DATASOURCE_CHANGE_SUBMIT: '提交数据源变更工单',
  DATASOURCE_CHANGE_APPROVE: '审批通过变更工单',
  DATASOURCE_CHANGE_REJECT: '驳回变更工单',
  DATASOURCE_CHANGE_EXECUTE: '执行变更工单',
  DATASOURCE_CHANGE_ROLLBACK: '回滚变更工单',
  DATASOURCE_MIGRATION_CREATE: '发起数据源自动迁移',
  STORAGE_OBJECT_UPLOAD: '上传对象存储模板',
  STORAGE_OBJECT_DELETE: '删除对象存储文件',
  TASK_QUEUE_UPDATE: '更新任务队列配置',
  COMPUTE_POOL_CREATE: '新增算力池',
  COMPUTE_POOL_UPDATE: '修改算力池',
  COMPUTE_POOL_DELETE: '删除算力池',
  GPU_MODEL_CREATE: '新增加速卡型号',
  GPU_MODEL_UPDATE: '修改加速卡型号',
  GPU_MODEL_DELETE: '删除加速卡型号',
  GPU_MODEL_RECALIBRATE: '重新标定加速卡 κ 当量',
  SYSTEM_ADMIN_CREATE: '新增底座管理员',
  SYSTEM_ADMIN_UPDATE: '修改底座管理员',
  SYSTEM_ADMIN_RESET_PASSWORD: '重置底座管理员口令',
  SYSTEM_ADMIN_UNLOCK: '解锁底座管理员',
  SYSTEM_SECRET_ROTATE: '轮换 SM4 主密钥',
  SYSTEM_BACKUP_CREATE: '执行 SQLite 在线备份',
  LOGSINK_SPILL_REPLAY: '回灌日志 Spill 缓冲',
};

const targetLabels: Record<string, string> = {
  ORGANIZATION: '组织',
  ORG_IDP: '身份供应商',
  IAM_CHANNEL: 'IAM 渠道',
  IDP_CHANNEL: '登录渠道',
  NOTIFY_CHANNEL: '通知渠道',
  MIDDLEWARE: '中间件',
  DATASOURCE: '数据源',
  DATASOURCE_NODE: '数据源节点',
  DATASOURCE_CHANGE: '变更工单',
  MIGRATION: '数据迁移',
  STORAGE: '对象存储',
  TASK_QUEUE: '任务队列',
  COMPUTE_POOL: '算力池',
  GPU_MODEL: '加速卡型号',
  SYSTEM_ADMIN: '底座管理员',
  SYSTEM_SECRET: '底座密钥',
  SYSTEM_BACKUP: '底座备份',
  LOGSINK: '日志汇流',
  SERVICE: '服务项',
};

type DiffItem = { key: string; before: unknown; after: unknown };

function parseJson(value?: string): Record<string, unknown> | undefined {
  if (!value) return undefined;
  try {
    const parsed = JSON.parse(value);
    return parsed && typeof parsed === 'object' && !Array.isArray(parsed)
      ? (parsed as Record<string, unknown>)
      : undefined;
  } catch {
    return undefined;
  }
}

function display(value: unknown) {
  if (value === undefined) return '—';
  if (value === null) return 'null';
  if (typeof value === 'object') return JSON.stringify(value);
  return String(value);
}

function buildDiff(row: AuditRow): DiffItem[] {
  const before = parseJson(row.before_json);
  const after = parseJson(row.after_json);
  if (!before && !after) return [];
  const keys = Array.from(new Set([...Object.keys(before ?? {}), ...Object.keys(after ?? {})]));
  return keys
    .filter((key) => JSON.stringify(before?.[key]) !== JSON.stringify(after?.[key]))
    .map((key) => ({ key, before: before?.[key], after: after?.[key] }));
}

export default function Audit() {
  const [rows, setRows] = useState<AuditRow[]>([]);
  const [loading, setLoading] = useState(false);
  const [keyword, setKeyword] = useState('');
  const [targetType, setTargetType] = useState<string>();
  const [selected, setSelected] = useState<AuditRow>();
  const [drawerOpen, setDrawerOpen] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      setRows(await listAudit(300));
    } catch (error) {
      message.error(`审计日志加载失败：${(error as Error).message}`);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  const filtered = useMemo(() => {
    const needle = keyword.trim().toLowerCase();
    return rows.filter((row) => {
      if (targetType && row.target_type !== targetType) return false;
      if (!needle) return true;
      return [row.actor, row.action, actionLabels[row.action], row.target_type, row.target_id, row.ip]
        .filter(Boolean)
        .some((value) => String(value).toLowerCase().includes(needle));
    });
  }, [keyword, rows, targetType]);

  const today = formatLocalTime(new Date().toISOString()).slice(0, 10);
  const counts = useMemo(
    () => ({
      total: rows.length,
      today: rows.filter((row) => formatLocalTime(row.created_at).slice(0, 10) === today).length,
      iam: rows.filter((row) =>
        row.action.startsWith('IAM_') ||
        row.action.startsWith('ORG_IDP_') ||
        row.action.startsWith('ORGANIZATION_'),
      ).length,
      notify: rows.filter((row) => row.action.startsWith('NOTIFY_')).length,
    }),
    [rows, today],
  );

  const typeOptions = useMemo(
    () =>
      Array.from(new Set(rows.map((row) => row.target_type))).map((value) => ({
        value,
        label: targetLabels[value] ?? value,
      })),
    [rows],
  );

  const columns: ProColumns<AuditRow>[] = [
    {
      title: '时间',
      dataIndex: 'created_at',
      width: 170,
      render: (_, row) => formatLocalTime(row.created_at),
    },
    { title: '操作人', dataIndex: 'actor', width: 100 },
    {
      title: '动作',
      dataIndex: 'action',
      width: 180,
      render: (_, row) => (
        <span>
          <Tag color={row.action.endsWith('_DELETE') ? 'red' : 'blue'}>
            {actionLabels[row.action] ?? row.action}
          </Tag>
        </span>
      ),
    },
    {
      title: '审计对象',
      dataIndex: 'target_id',
      ellipsis: true,
      render: (_, row) => (
        <span>
          <div>{targetLabels[row.target_type] ?? row.target_type}</div>
          <Typography.Text type="secondary" style={{ fontSize: 12 }} copyable>
            {row.target_id || '—'}
          </Typography.Text>
        </span>
      ),
    },
    { title: '来源 IP', dataIndex: 'ip', width: 130, render: (_, row) => row.ip || '—' },
    {
      title: '请求 ID',
      dataIndex: 'request_id',
      width: 180,
      ellipsis: true,
      render: (_, row) =>
        row.request_id ? <Typography.Text copyable>{row.request_id}</Typography.Text> : '—',
    },
    {
      title: '操作',
      valueType: 'option',
      width: 70,
      render: (_, row) => [
        <a
          key="detail"
          onClick={(event) => {
            event.stopPropagation();
            setSelected(row);
            setDrawerOpen(true);
          }}
        >
          详情
        </a>,
      ],
    },
  ];

  const diff = selected ? buildDiff(selected) : [];

  return (
    <PageContainer
      title="审计与密钥"
      subTitle="操作留痕只追加；查看 IAM、通知与基础设施变更的 before/after 差异"
    >
      <Row gutter={[12, 12]} style={{ marginBottom: 16 }}>
        {[
          { label: '审计记录', value: counts.total, color: undefined },
          { label: '今日操作', value: counts.today, color: '#1677ff' },
          { label: 'IAM 变更', value: counts.iam, color: '#722ed1' },
          { label: '通知变更', value: counts.notify, color: '#d48806' },
        ].map((item) => (
          <Col key={item.label} flex="1 1 180px">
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

      <ProTable<AuditRow>
        rowKey="id"
        search={false}
        options={false}
        loading={loading}
        dataSource={filtered}
        columns={columns}
        pagination={{ pageSize: 10, showSizeChanger: false, showTotal: (total) => `共 ${total} 条` }}
        headerTitle={
          <Space>
            <AuditOutlined />
            <Typography.Text strong>操作记录</Typography.Text>
            <Typography.Text type="secondary" style={{ fontSize: 12 }}>
              最近 300 条
            </Typography.Text>
          </Space>
        }
        toolBarRender={() => [
          <Input
            key="search"
            allowClear
            prefix={<SearchOutlined />}
            placeholder="搜索操作人、动作、对象或 IP"
            style={{ width: 280 }}
            value={keyword}
            onChange={(event) => setKeyword(event.target.value)}
          />,
          <Select
            key="type"
            allowClear
            placeholder="对象类型"
            style={{ width: 130 }}
            options={typeOptions}
            value={targetType}
            onChange={setTargetType}
          />,
          <Button key="refresh" icon={<ReloadOutlined />} onClick={load}>
            刷新
          </Button>,
        ]}
        locale={{
          emptyText: (
            <Empty
              image={Empty.PRESENTED_IMAGE_SIMPLE}
              description="暂无审计记录；新增或修改资源后会在这里留下 before/after"
            />
          ),
        }}
        onRow={(row) => ({
          onClick: () => {
            setSelected(row);
            setDrawerOpen(true);
          },
          style: { cursor: 'pointer' },
        })}
      />

      <Drawer
        title="审计详情"
        width={720}
        open={drawerOpen}
        onClose={() => setDrawerOpen(false)}
        destroyOnHidden
      >
        {selected && (
          <>
            <Descriptions column={2} size="small" bordered>
              <Descriptions.Item label="审计 ID" span={2}>
                <Typography.Text copyable>{selected.id}</Typography.Text>
              </Descriptions.Item>
              <Descriptions.Item label="操作时间">{formatLocalTime(selected.created_at)}</Descriptions.Item>
              <Descriptions.Item label="操作人">{selected.actor}</Descriptions.Item>
              <Descriptions.Item label="动作">
                {actionLabels[selected.action] ?? selected.action}
              </Descriptions.Item>
              <Descriptions.Item label="对象类型">
                {targetLabels[selected.target_type] ?? selected.target_type}
              </Descriptions.Item>
              <Descriptions.Item label="对象 ID" span={2}>
                <Typography.Text copyable>{selected.target_id || '—'}</Typography.Text>
              </Descriptions.Item>
              <Descriptions.Item label="来源 IP">{selected.ip || '—'}</Descriptions.Item>
              <Descriptions.Item label="请求 ID">{selected.request_id || '—'}</Descriptions.Item>
            </Descriptions>

            <div style={{ marginTop: 24 }}>
              <Typography.Title level={5} style={{ marginBottom: 12 }}>
                字段差异
              </Typography.Title>
              {diff.length > 0 ? (
                <Table<DiffItem>
                  rowKey="key"
                  size="small"
                  pagination={false}
                  dataSource={diff}
                  columns={[
                    { title: '字段', dataIndex: 'key', width: 160 },
                    { title: '变更前', dataIndex: 'before', render: (value) => display(value) },
                    { title: '变更后', dataIndex: 'after', render: (value) => display(value) },
                  ]}
                />
              ) : (
                <pre
                  style={{
                    background: '#f7f9fc',
                    padding: 12,
                    borderRadius: 8,
                    whiteSpace: 'pre-wrap',
                    wordBreak: 'break-all',
                    fontSize: 12,
                  }}
                >
                  {selected.before_json || selected.after_json || '暂无 JSON 快照'}
                </pre>
              )}
            </div>
          </>
        )}
      </Drawer>
    </PageContainer>
  );
}