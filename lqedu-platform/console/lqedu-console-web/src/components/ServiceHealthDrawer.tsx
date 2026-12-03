import { ReloadOutlined, ThunderboltOutlined } from '@ant-design/icons';
import {
  Alert,
  Badge,
  Button,
  Descriptions,
  Drawer,
  Empty,
  Space,
  Table,
  Tag,
  Typography,
  message,
} from 'antd';
import { useCallback, useEffect, useState } from 'react';
import {
  getServiceHealth,
  probeService,
  type ServiceHealthMinute,
  type ServiceHealthResponse,
  type ServiceInstance,
  type ServiceRow,
} from '@/services/platform';
import { formatLocalTime } from '@/utils/time';

interface ServiceHealthDrawerProps {
  service?: ServiceRow;
  open: boolean;
  onClose: () => void;
  onChanged?: () => void;
}

const LIFECYCLE_META: Record<string, { color: string; text: string }> = {
  ACTIVE: { color: 'green', text: '正常' },
  BETA: { color: 'blue', text: '灰度' },
  DEPRECATED: { color: 'orange', text: '已弃用' },
  RETIRED: { color: 'default', text: '已下线' },
};

const DRIFT_META: Record<string, { color: string; text: string }> = {
  IN_SYNC: { color: 'green', text: '已同步' },
  DRIFT: { color: 'orange', text: '漂移' },
  UNKNOWN: { color: 'default', text: '未注册' },
};

function instanceState(state: string) {
  if (state === 'UP') return <Badge status="success" text="在线" />;
  if (state === 'DOWN') return <Badge status="error" text="离线" />;
  return <Badge status="warning" text="摘流中" />;
}

function sourceText(source?: string) {
  if (source === 'PASSIVE') return '心跳';
  if (source === 'ACTIVE') return '主动探测';
  if (source === 'MANUAL') return '手工配置';
  return '—';
}

export default function ServiceHealthDrawer({
  service,
  open,
  onClose,
  onChanged,
}: ServiceHealthDrawerProps) {
  const [data, setData] = useState<ServiceHealthResponse>();
  const [loading, setLoading] = useState(false);
  const [probing, setProbing] = useState(false);
  const code = service?.code;

  const load = useCallback(async () => {
    if (!code) return;
    setLoading(true);
    try {
      setData(await getServiceHealth(code, 60));
    } catch (error) {
      message.error((error as Error).message);
    } finally {
      setLoading(false);
    }
  }, [code]);

  useEffect(() => {
    if (!open || !code) {
      setData(undefined);
      return;
    }
    void load();
  }, [open, code, load]);

  const runProbe = async () => {
    if (!code) return;
    setProbing(true);
    try {
      const result = await probeService(code);
      if (result.ok) {
        message.success(`主动探测通过 · ${result.results.length} 个实例`);
      } else {
        message.warning('主动探测存在失败实例，请查看实例备注');
      }
      await load();
      onChanged?.();
    } catch (error) {
      message.error((error as Error).message);
    } finally {
      setProbing(false);
    }
  };

  const current = data?.service ?? service;
  const drift = current?.drift_state ?? 'UNKNOWN';
  const driftMeta = DRIFT_META[drift] ?? DRIFT_META.UNKNOWN;
  const lifecycle = current?.lifecycle ?? 'ACTIVE';
  const lifecycleMeta = LIFECYCLE_META[lifecycle] ?? LIFECYCLE_META.ACTIVE;
  const instances = data?.instances ?? [];
  const minutes = data?.minutes ?? [];

  return (
    <Drawer
      title={current ? `服务健康 · ${current.name}` : '服务健康'}
      width={920}
      open={open}
      onClose={onClose}
      destroyOnHidden
      extra={
        <Space>
          <Button icon={<ReloadOutlined />} loading={loading} onClick={() => void load()}>
            刷新
          </Button>
          <Button
            type="primary"
            icon={<ThunderboltOutlined />}
            loading={probing}
            onClick={() => void runProbe()}
          >
            立即探测
          </Button>
        </Space>
      }
    >
      {current && (
        <Space direction="vertical" size={18} style={{ width: '100%' }}>
          {drift !== 'IN_SYNC' && (
            <Alert
              type="warning"
              showIcon
              message="服务未上报 manifest（DRIFT）"
              description="目录中的契约信息可能与运行态不一致；请由服务启动器上报 manifest 后再启用路由。"
            />
          )}
          <Descriptions size="small" column={2} bordered>
            <Descriptions.Item label="服务编码">
              <Typography.Text copyable>{current.code}</Typography.Text>
            </Descriptions.Item>
            <Descriptions.Item label="注册状态">
              <Tag color={driftMeta.color}>{driftMeta.text}</Tag>
            </Descriptions.Item>
            <Descriptions.Item label="生命周期">
              <Tag color={lifecycleMeta.color}>{lifecycleMeta.text}</Tag>
            </Descriptions.Item>
            <Descriptions.Item label="应用 / 域">
              {current.app_id || 'platform'} / {current.domain || '—'}
            </Descriptions.Item>
            <Descriptions.Item label="对外健康地址" span={2}>
              {current.health_url ? (
                <Typography.Text copyable>{current.health_url}</Typography.Text>
              ) : (
                '—'
              )}
            </Descriptions.Item>
            <Descriptions.Item label="注册时间">
              {formatLocalTime(current.registered_at)}
            </Descriptions.Item>
            <Descriptions.Item label="最近心跳">
              {formatLocalTime(current.last_seen_at)}
            </Descriptions.Item>
          </Descriptions>

          <div>
            <Space style={{ marginBottom: 8 }}>
              <Typography.Text strong>实例矩阵</Typography.Text>
              <Tag bordered={false}>{instances.length}</Tag>
              <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                {instances.filter((item) => item.state === 'UP').length} 在线 ·{' '}
                {instances.filter((item) => item.state !== 'UP').length} 离线
              </Typography.Text>
            </Space>
            <Table<ServiceInstance>
              rowKey="id"
              size="small"
              loading={loading}
              dataSource={instances}
              pagination={false}
              locale={{ emptyText: <Empty description="暂无实例心跳" /> }}
              columns={[
                {
                  title: '实例',
                  dataIndex: 'instance_key',
                  width: 180,
                  ellipsis: true,
                  render: (_, row) => (
                    <span>
                      <Typography.Text>{row.host || '—'}</Typography.Text>
                      <Typography.Text type="secondary">:{row.port ?? '—'}</Typography.Text>
                      <div style={{ fontSize: 11, color: '#8c96a8' }}>{row.instance_key}</div>
                    </span>
                  ),
                },
                {
                  title: '状态',
                  dataIndex: 'state',
                  width: 76,
                  render: (value) => instanceState(String(value)),
                },
                {
                  title: '版本',
                  dataIndex: 'version',
                  width: 60,
                  render: (value) => value || '—',
                },
                {
                  title: '来源',
                  dataIndex: 'last_seen_source',
                  width: 72,
                  render: (value) => sourceText(value as string),
                },
                {
                  title: '最近心跳',
                  dataIndex: 'last_seen_at',
                  width: 170,
                  render: (value) => formatLocalTime(value as string),
                },
                {
                  title: '最近探测',
                  dataIndex: 'last_checked_at',
                  width: 165,
                  render: (value, row) => (
                    <span>
                      {formatLocalTime(value as string)}
                      {row.last_latency_ms !== undefined && (
                        <div style={{ fontSize: 11, color: '#8c96a8' }}>
                          {row.last_latency_ms}ms
                        </div>
                      )}
                    </span>
                  ),
                },
                {
                  title: '备注',
                  dataIndex: 'last_note',
                  width: 145,
                  ellipsis: true,
                  render: (value) => value || '—',
                },
              ]}
              scroll={{ x: 868 }}
            />
          </div>

          <div>
            <Space style={{ marginBottom: 8 }}>
              <Typography.Text strong>健康分钟聚合</Typography.Text>
              <Tag bordered={false}>最近 60 分钟</Tag>
            </Space>
            <Table<ServiceHealthMinute>
              rowKey={(row) => `${row.instance_key}-${row.minute}`}
              size="small"
              loading={loading}
              dataSource={minutes}
              pagination={{ pageSize: 8, showSizeChanger: false, size: 'small', hideOnSinglePage: true }}
              locale={{ emptyText: <Empty description="主动探测后生成分钟聚合" /> }}
              columns={[
                {
                  title: '实例',
                  dataIndex: 'instance_key',
                  width: 180,
                  ellipsis: true,
                },
                {
                  title: '分钟',
                  dataIndex: 'minute',
                  width: 160,
                  render: (value) => formatLocalTime(value as string),
                },
                { title: '探测', dataIndex: 'probes', width: 70 },
                {
                  title: '失败',
                  dataIndex: 'failures',
                  width: 70,
                  render: (value) => (
                    <Typography.Text type={Number(value) > 0 ? 'danger' : undefined}>
                      {value}
                    </Typography.Text>
                  ),
                },
                {
                  title: 'p95',
                  dataIndex: 'p95_latency_ms',
                  width: 90,
                  render: (value) => (value === undefined || value === null ? '—' : `${value}ms`),
                },
              ]}
              scroll={{ x: 620 }}
            />
          </div>
        </Space>
      )}
    </Drawer>
  );
}
