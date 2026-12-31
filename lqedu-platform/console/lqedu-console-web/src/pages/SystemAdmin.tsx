import {
  DatabaseOutlined,
  KeyOutlined,
  PlusOutlined,
  ReloadOutlined,
  SafetyCertificateOutlined,
  SendOutlined,
  SyncOutlined,
} from '@ant-design/icons';
import { PageContainer } from '@ant-design/pro-components';
import {
  Alert,
  Button,
  Card,
  Col,
  Descriptions,
  Form,
  Input,
  Modal,
  Popconfirm,
  Row,
  Select,
  Space,
  Statistic,
  Switch,
  Table,
  Tabs,
  Tag,
  Typography,
  message,
} from 'antd';
import { useCallback, useEffect, useState } from 'react';
import {
  checkBackupIntegrity,
  createBackup,
  createSystemAdmin,
  getLogSinkStatus,
  getSecretStatus,
  ingestLogSinkEvent,
  listBackups,
  listLogSinkEvents,
  listSystemAdmins,
  replayLogSinkSpill,
  resetSystemAdminPassword,
  rotateSecretKey,
  unlockSystemAdmin,
  updateSystemAdmin,
  type BackupRecordRow,
  type LogEventRow,
  type LogSinkStatus,
  type SecretStatusResponse,
  type SystemAdminRow,
} from '@/services/platform';
import { formatLocalTime } from '@/utils/time';

const ROLE_OPTIONS = [
  { label: '超级管理员 (ADMIN)', value: 'ADMIN' },
  { label: '平台管理员 (PLATFORM_ADMIN)', value: 'PLATFORM_ADMIN' },
  { label: '运维操作员 (PLATFORM_OPERATOR)', value: 'PLATFORM_OPERATOR' },
  { label: '变更审批人 (PLATFORM_APPROVER)', value: 'PLATFORM_APPROVER' },
  { label: '只读审计员 (PLATFORM_VIEWER)', value: 'PLATFORM_VIEWER' },
];

function formatBytes(bytes: number) {
  if (!bytes) return '0 B';
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / 1024 / 1024).toFixed(2)} MB`;
}

/**
 * 系统底座管理（UI-18 + ACR-11）：
 * 账号与 RBAC 角色、SM4 密钥版本与在线轮换、SQLite 在线备份与自检、日志汇流 LogSink 与 Spill 回灌。
 */
export default function SystemAdmin() {
  const [admins, setAdmins] = useState<SystemAdminRow[]>([]);
  const [secretStatus, setSecretStatus] = useState<SecretStatusResponse>();
  const [backups, setBackups] = useState<BackupRecordRow[]>([]);
  const [logSink, setLogSink] = useState<LogSinkStatus>();
  const [logEvents, setLogEvents] = useState<LogEventRow[]>([]);
  const [loading, setLoading] = useState(false);

  const [adminModalOpen, setAdminModalOpen] = useState(false);
  const [editingAdmin, setEditingAdmin] = useState<SystemAdminRow>();
  const [adminForm] = Form.useForm();

  const [resetTarget, setResetTarget] = useState<SystemAdminRow>();
  const [resetPassword, setResetPassword] = useState('');

  const [backupNote, setBackupNote] = useState('');
  const [rotating, setRotating] = useState(false);
  const [backingUp, setBackingUp] = useState(false);
  const [testLogMsg, setTestLogMsg] = useState('控制台 LogSink 连通性自检事件');

  const loadAll = useCallback(async () => {
    setLoading(true);
    try {
      const [adminList, sec, bks, sink, evs] = await Promise.all([
        listSystemAdmins(),
        getSecretStatus(),
        listBackups(),
        getLogSinkStatus(),
        listLogSinkEvents(50),
      ]);
      setAdmins(adminList);
      setSecretStatus(sec);
      setBackups(bks);
      setLogSink(sink);
      setLogEvents(evs);
    } catch (error) {
      message.error(`加载系统管理数据失败：${(error as Error).message}`);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    loadAll();
  }, [loadAll]);

  const submitAdmin = async () => {
    const values = await adminForm.validateFields();
    try {
      if (editingAdmin) {
        await updateSystemAdmin(editingAdmin.id, {
          roles: values.roles,
          enabled: values.enabled,
        });
        message.success('管理员信息已更新');
      } else {
        await createSystemAdmin(values);
        message.success('底座管理员已创建');
      }
      setAdminModalOpen(false);
      setEditingAdmin(undefined);
      adminForm.resetFields();
      loadAll();
    } catch (error) {
      message.error(`保存管理员失败：${(error as Error).message}`);
    }
  };

  return (
    <PageContainer
      title="系统管理"
      subTitle="底座独立账号与 RBAC 角色、SM4 密钥版本与在线轮换、SQLite 在线备份恢复与日志汇流 LogSink（UI-18）"
      extra={
        <Button icon={<ReloadOutlined />} onClick={loadAll} loading={loading}>
          刷新
        </Button>
      }
    >
      <Tabs
        items={[
          {
            key: 'admins',
            label: `账号与角色 (${admins.length})`,
            children: (
              <Card
                size="small"
                title="底座管理员账号（与业务 IAM 物理隔离）"
                extra={
                  <Button
                    type="primary"
                    icon={<PlusOutlined />}
                    onClick={() => {
                      setEditingAdmin(undefined);
                      adminForm.setFieldsValue({
                        roles: ['PLATFORM_OPERATOR'],
                        enabled: true,
                      });
                      setAdminModalOpen(true);
                    }}
                  >
                    新增管理员
                  </Button>
                }
              >
                <Table<SystemAdminRow>
                  rowKey="id"
                  size="small"
                  loading={loading}
                  dataSource={admins}
                  pagination={false}
                  columns={[
                    { title: '用户名', dataIndex: 'username', width: 150 },
                    {
                      title: '角色',
                      dataIndex: 'roles',
                      render: (roles: string[]) => (
                        <Space wrap size={4}>
                          {roles.map((r) => (
                            <Tag key={r} color={r.includes('APPROVER') || r === 'ADMIN' ? 'gold' : 'blue'}>
                              {r}
                            </Tag>
                          ))}
                        </Space>
                      ),
                    },
                    {
                      title: '状态',
                      width: 110,
                      render: (_, r) => (
                        <Space size={4}>
                          <Tag color={r.enabled === 1 ? 'green' : 'red'}>
                            {r.enabled === 1 ? '启用' : '停用'}
                          </Tag>
                          {r.locked_until && <Tag color="orange">已锁定</Tag>}
                        </Space>
                      ),
                    },
                    { title: '失败次数', dataIndex: 'failed_count', width: 90 },
                    {
                      title: '更新时间',
                      dataIndex: 'updated_at',
                      width: 170,
                      render: (v) => formatLocalTime(v),
                    },
                    {
                      title: '操作',
                      width: 220,
                      render: (_, r) => (
                        <Space size={4}>
                          <Button
                            type="link"
                            size="small"
                            onClick={() => {
                              setEditingAdmin(r);
                              adminForm.setFieldsValue({
                                username: r.username,
                                roles: r.roles,
                                enabled: r.enabled === 1,
                              });
                              setAdminModalOpen(true);
                            }}
                          >
                            角色/启停
                          </Button>
                          <Button
                            type="link"
                            size="small"
                            onClick={() => {
                              setResetTarget(r);
                              setResetPassword('');
                            }}
                          >
                            重置口令
                          </Button>
                          {r.locked_until && (
                            <Button
                              type="link"
                              size="small"
                              onClick={async () => {
                                await unlockSystemAdmin(r.id);
                                message.success('已解锁');
                                loadAll();
                              }}
                            >
                              解锁
                            </Button>
                          )}
                        </Space>
                      ),
                    },
                  ]}
                />
              </Card>
            ),
          },
          {
            key: 'secrets',
            label: '密钥版本与轮换',
            children: (
              <Space direction="vertical" size={16} style={{ width: '100%' }}>
                <Row gutter={[12, 12]}>
                  <Col xs={24} sm={8}>
                    <Card size="small">
                      <Statistic
                        title="当前密钥版本"
                        value={`v${secretStatus?.keyVersion ?? 1}`}
                        prefix={<KeyOutlined />}
                      />
                    </Card>
                  </Col>
                  <Col xs={24} sm={8}>
                    <Card size="small">
                      <Statistic
                        title="加密算法"
                        value={secretStatus?.algorithm ?? 'SM4-GCM-128'}
                      />
                    </Card>
                  </Col>
                  <Col xs={24} sm={8}>
                    <Card size="small">
                      <Statistic
                        title="受保护凭据总数"
                        value={secretStatus?.protectedCount ?? 0}
                        suffix="条"
                      />
                    </Card>
                  </Col>
                </Row>

                <Card
                  size="small"
                  title="SM4 主密钥在线轮换"
                  extra={
                    <Popconfirm
                      title="确认立即轮换底座 SM4 主密钥？"
                      description="系统将生成新版本密钥并在线重加密全部数据源、节点、基础设施、身份源与通知凭据，历史密钥版本自动保留。"
                      okText="确认轮换"
                      cancelText="取消"
                      onConfirm={async () => {
                        setRotating(true);
                        try {
                          const res = await rotateSecretKey();
                          message.success(
                            `密钥已从 v${res.previousVersion} 轮换至 v${res.currentVersion}，共重加密 ${res.reencryptedCount} 条凭据`,
                          );
                          loadAll();
                        } catch (e) {
                          message.error(`轮换失败：${(e as Error).message}`);
                        } finally {
                          setRotating(false);
                        }
                      }}
                    >
                      <Button type="primary" icon={<SyncOutlined />} loading={rotating}>
                        立即轮换主密钥
                      </Button>
                    </Popconfirm>
                  }
                >
                  <Descriptions column={2} size="small" bordered>
                    <Descriptions.Item label="最近轮换时间">
                      {secretStatus?.lastRotatedAt ? formatLocalTime(secretStatus.lastRotatedAt) : '首次初始化'}
                    </Descriptions.Item>
                    <Descriptions.Item label="密钥保存位置">
                      SQLite sys_setting（不落环境变量）
                    </Descriptions.Item>
                    {secretStatus?.breakdown &&
                      Object.entries(secretStatus.breakdown).map(([k, v]) => (
                        <Descriptions.Item key={k} label={k}>
                          {v} 条
                        </Descriptions.Item>
                      ))}
                  </Descriptions>
                </Card>
              </Space>
            ),
          },
          {
            key: 'backups',
            label: `SQLite 在线备份 (${backups.length})`,
            children: (
              <Space direction="vertical" size={16} style={{ width: '100%' }}>
                <Card
                  size="small"
                  title="sys.db 热备（VACUUM INTO）与一致性校验"
                  extra={
                    <Space>
                      <Input
                        placeholder="备份备注（可选）"
                        value={backupNote}
                        onChange={(e) => setBackupNote(e.target.value)}
                        style={{ width: 220 }}
                      />
                      <Button
                        icon={<SafetyCertificateOutlined />}
                        onClick={async () => {
                          try {
                            const res = await checkBackupIntegrity();
                            if (res.ok) {
                              message.success(`PRAGMA integrity_check 通过：${res.result}`);
                            } else {
                              message.error(`完整性异常：${res.result}`);
                            }
                          } catch (e) {
                            message.error((e as Error).message);
                          }
                        }}
                      >
                        完整性自检
                      </Button>
                      <Button
                        type="primary"
                        icon={<DatabaseOutlined />}
                        loading={backingUp}
                        onClick={async () => {
                          setBackingUp(true);
                          try {
                            const res = await createBackup(backupNote || undefined);
                            message.success(`备份成功：${res.file_name}（${formatBytes(res.size_bytes)}）`);
                            setBackupNote('');
                            loadAll();
                          } catch (e) {
                            message.error(`备份失败：${(e as Error).message}`);
                          } finally {
                            setBackingUp(false);
                          }
                        }}
                      >
                        立即在线备份
                      </Button>
                    </Space>
                  }
                >
                  <Table<BackupRecordRow>
                    rowKey="id"
                    size="small"
                    loading={loading}
                    dataSource={backups}
                    pagination={{ pageSize: 8 }}
                    columns={[
                      { title: '备份文件', dataIndex: 'file_name', width: 260 },
                      {
                        title: '大小',
                        dataIndex: 'size_bytes',
                        width: 100,
                        render: (v) => formatBytes(Number(v)),
                      },
                      {
                        title: 'SHA-256',
                        dataIndex: 'sha256',
                        ellipsis: true,
                        render: (v) =>
                          v ? <Typography.Text copyable>{String(v).slice(0, 20)}…</Typography.Text> : '—',
                      },
                      {
                        title: '完整性校验',
                        dataIndex: 'integrity_check',
                        width: 110,
                        render: (v) => (
                          <Tag color={v === 'ok' ? 'green' : 'red'}>{v}</Tag>
                        ),
                      },
                      { title: '操作人', dataIndex: 'created_by', width: 90 },
                      { title: '备注', dataIndex: 'note', ellipsis: true },
                      {
                        title: '备份时间',
                        dataIndex: 'created_at',
                        width: 165,
                        render: (v) => formatLocalTime(v),
                      },
                    ]}
                  />
                </Card>
              </Space>
            ),
          },
          {
            key: 'logsink',
            label: '日志汇流 LogSink (ACR-11)',
            children: (
              <Space direction="vertical" size={16} style={{ width: '100%' }}>
                <Alert
                  type={logSink?.mode === 'CLICKHOUSE' ? 'success' : 'info'}
                  showIcon
                  message={
                    logSink?.mode === 'CLICKHOUSE'
                      ? `当前日志模式：CLICKHOUSE（${logSink.clickhouseDatasource?.name}）；ClickHouse 断开时自动写入本地 spill 缓冲文件，不丢日志。`
                      : '当前日志模式：LOCAL（未配置启用中的 ClickHouse LOG 数据源，日志自动落本地 sys_log_event 表）。'
                  }
                />
                <Row gutter={[12, 12]}>
                  <Col xs={24} sm={6}>
                    <Card size="small">
                      <Statistic title="当前模式" value={logSink?.mode ?? 'LOCAL'} />
                    </Card>
                  </Col>
                  <Col xs={24} sm={6}>
                    <Card size="small">
                      <Statistic title="本地日志条数" value={logSink?.localEventCount ?? 0} />
                    </Card>
                  </Col>
                  <Col xs={24} sm={6}>
                    <Card size="small">
                      <Statistic title="Spill 缓冲文件" value={logSink?.spillFileCount ?? 0} />
                    </Card>
                  </Col>
                  <Col xs={24} sm={6}>
                    <Card size="small">
                      <Statistic title="待回灌日志条数" value={logSink?.spillEventCount ?? 0} />
                    </Card>
                  </Col>
                </Row>

                <Card
                  size="small"
                  title="LogSink 写入探测与 Spill 回灌"
                  extra={
                    <Space>
                      <Input
                        value={testLogMsg}
                        onChange={(e) => setTestLogMsg(e.target.value)}
                        style={{ width: 260 }}
                      />
                      <Button
                        icon={<SendOutlined />}
                        onClick={async () => {
                          try {
                            const res = await ingestLogSinkEvent({
                              level: 'INFO',
                              service: 'lqedu-console-web',
                              action: 'LOGSINK_SELF_TEST',
                              message: testLogMsg,
                            });
                            message.success(
                              res.spilled
                                ? `ClickHouse 不可达，已写入缓冲文件 ${res.spillFile}`
                                : `写入成功（目标：${res.sink}）`,
                            );
                            loadAll();
                          } catch (e) {
                            message.error((e as Error).message);
                          }
                        }}
                      >
                        测试写入
                      </Button>
                      <Button
                        type="primary"
                        disabled={!logSink || logSink.spillFileCount === 0}
                        onClick={async () => {
                          try {
                            const res = await replayLogSinkSpill(false);
                            message.success(
                              `回灌完成：${res.replayedEvents} 条事件 → ${res.target}`,
                            );
                            loadAll();
                          } catch (e) {
                            message.error((e as Error).message);
                          }
                        }}
                      >
                        回灌至 ClickHouse
                      </Button>
                      <Button
                        disabled={!logSink || logSink.spillFileCount === 0}
                        onClick={async () => {
                          try {
                            const res = await replayLogSinkSpill(true);
                            message.success(`已回灌 ${res.replayedEvents} 条至本地表`);
                            loadAll();
                          } catch (e) {
                            message.error((e as Error).message);
                          }
                        }}
                      >
                        兜底回灌本地
                      </Button>
                    </Space>
                  }
                >
                  <Table<LogEventRow>
                    rowKey="id"
                    size="small"
                    dataSource={logEvents}
                    pagination={{ pageSize: 8 }}
                    columns={[
                      {
                        title: '时间',
                        dataIndex: 'ts',
                        width: 170,
                        render: (v) => formatLocalTime(v),
                      },
                      {
                        title: '级别',
                        dataIndex: 'level',
                        width: 80,
                        render: (v) => <Tag color={v === 'ERROR' ? 'red' : 'blue'}>{v}</Tag>,
                      },
                      { title: '服务', dataIndex: 'service', width: 160 },
                      { title: '动作', dataIndex: 'action', width: 140 },
                      { title: '消息', dataIndex: 'message', ellipsis: true },
                    ]}
                  />
                </Card>
              </Space>
            ),
          },
        ]}
      />

      <Modal
        title={editingAdmin ? `编辑管理员 · ${editingAdmin.username}` : '新增底座管理员'}
        open={adminModalOpen}
        onOk={submitAdmin}
        onCancel={() => setAdminModalOpen(false)}
        destroyOnHidden
      >
        <Form form={adminForm} layout="vertical">
          {!editingAdmin && (
            <>
              <Form.Item name="username" label="用户名" rules={[{ required: true }]}>
                <Input placeholder="例如：approver" />
              </Form.Item>
              <Form.Item
                name="password"
                label="初始口令（至少 6 位）"
                rules={[{ required: true, min: 6 }]}
              >
                <Input.Password />
              </Form.Item>
            </>
          )}
          <Form.Item name="roles" label="RBAC 角色" rules={[{ required: true }]}>
            <Select mode="multiple" options={ROLE_OPTIONS} />
          </Form.Item>
          <Form.Item name="enabled" label="启用账号" valuePropName="checked">
            <Switch />
          </Form.Item>
        </Form>
      </Modal>

      <Modal
        title={resetTarget ? `重置口令 · ${resetTarget.username}` : '重置口令'}
        open={Boolean(resetTarget)}
        onOk={async () => {
          if (!resetTarget || resetPassword.length < 6) {
            message.warning('新口令长度不能少于 6 位');
            return;
          }
          try {
            await resetSystemAdminPassword(resetTarget.id, resetPassword);
            message.success('口令已重置');
            setResetTarget(undefined);
            setResetPassword('');
          } catch (e) {
            message.error((e as Error).message);
          }
        }}
        onCancel={() => setResetTarget(undefined)}
        destroyOnHidden
      >
        <Input.Password
          placeholder="请输入新口令（至少 6 位）"
          value={resetPassword}
          onChange={(e) => setResetPassword(e.target.value)}
        />
      </Modal>
    </PageContainer>
  );
}
