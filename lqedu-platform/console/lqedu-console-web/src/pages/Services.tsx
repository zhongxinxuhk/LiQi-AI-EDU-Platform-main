import {
  ContainerOutlined,
  DatabaseOutlined,
  DeleteOutlined,
  DownloadOutlined,
  EditOutlined,
  MonitorOutlined,
  PlayCircleOutlined,
  PoweroffOutlined,
  ReloadOutlined,
  RetweetOutlined,
  SyncOutlined,
  ThunderboltOutlined,
} from '@ant-design/icons';
import {
  PageContainer,
  ProTable,
  type ActionType,
  type ProColumns,
} from '@ant-design/pro-components';
import {
  Alert,
  Badge,
  Button,
  Descriptions,
  Divider,
  Drawer,
  Empty,
  Form,
  Input,
  InputNumber,
  Modal,
  Popconfirm,
  Segmented,
  Select,
  Space,
  Switch,
  Table,
  Tag,
  Typography,
  message,
} from 'antd';
import { useEffect, useRef, useState } from 'react';
import ServiceHealthDrawer from '@/components/ServiceHealthDrawer';
import {
  deleteDockerContainer,
  downloadDockerContainerLogs,
  fetchDockerOverview,
  replaceDockerContainer,
  restartDockerContainer,
  scaleDockerService,
  startDockerContainer,
  stopDockerContainer,
  type DockerContainerRow,
  type DockerOverviewResponse,
} from '@/services/docker';
import { formatLocalTime } from '@/utils/time';
import {
  getServiceDatasources,
  listServices,
  saveServiceDatasources,
  selfCheckServiceDatasources,
  syncServicesFromDocker,
  testServiceHost,
  updateServiceHost,
  type ServiceDatasourceResponse,
  type ServiceDatasourceSelfCheck,
  type ServiceRow,
  type ServiceTestResult,
  type ServiceUpdateInput,
} from '@/services/platform';

export default function Services() {
  const actionRef = useRef<ActionType>();
  const [form] = Form.useForm<ServiceUpdateInput>();
  const watchedAuthType = Form.useWatch('authType', form) ?? 'NONE';
  const [editing, setEditing] = useState<ServiceRow>();
  const [open, setOpen] = useState(false);
  const [testing, setTesting] = useState(false);
  const [saving, setSaving] = useState(false);
  const [testResult, setTestResult] = useState<ServiceTestResult>();
  const [summary, setSummary] = useState<ServiceRow[]>([]);
  const [dsOpen, setDsOpen] = useState(false);
  const [dsService, setDsService] = useState<ServiceRow>();
  const [dsData, setDsData] = useState<ServiceDatasourceResponse>();
  const [dsLoading, setDsLoading] = useState(false);
  const [dsSaving, setDsSaving] = useState(false);
  const [dsChecking, setDsChecking] = useState(false);
  const [dsCheck, setDsCheck] = useState<ServiceDatasourceSelfCheck>();
  const [primaryId, setPrimaryId] = useState<string>();
  const [standbyId, setStandbyId] = useState<string>();
  const [healthService, setHealthService] = useState<ServiceRow>();
  const [healthOpen, setHealthOpen] = useState(false);

  // 同宿主机 Docker 编排与负载均衡直控
  const [dockerData, setDockerData] = useState<DockerOverviewResponse>();
  const [dockerDrawerSvc, setDockerDrawerSvc] = useState<ServiceRow>();
  const [dockerReplicas, setDockerReplicas] = useState(2);
  const [dockerFailover, setDockerFailover] = useState(true);
  const [dockerStrategy, setDockerStrategy] = useState('ROUND_ROBIN');
  const [dockerBusy, setDockerBusy] = useState(false);
  const [syncingDocker, setSyncingDocker] = useState(false);

  const handleSyncDockerAddresses = async () => {
    setSyncingDocker(true);
    try {
      const res = await syncServicesFromDocker();
      if (!res.connected) {
        message.warning(res.message || '宿主机 Docker 未连接');
      } else {
        message.success(
          `已自动同步 ${res.syncedServices} 个服务（${res.syncedInstances} 个实例，${res.discoveredMiddleware.length} 个中间件）`,
        );
      }
      await reloadDocker();
      actionRef.current?.reload();
    } catch (error) {
      message.error((error as Error).message || '同步容器地址失败');
    } finally {
      setSyncingDocker(false);
    }
  };

  const restoreAutoDiscovery = async () => {
    if (!editing) return;
    setSaving(true);
    try {
      await updateServiceHost(editing.code, { host: editing.host || '', autoDiscovery: true });
      message.success(`已为 ${editing.name} 恢复容器自动发现`);
      setOpen(false);
      await reloadDocker();
      actionRef.current?.reload();
    } catch (error) {
      message.error((error as Error).message || '恢复自动发现失败');
    } finally {
      setSaving(false);
    }
  };

  const reloadDocker = async () => {
    try {
      setDockerData(await fetchDockerOverview());
    } catch {
      // 非阻塞加载，不影响服务目录主表
    }
  };

  const openDockerDrawer = (row: ServiceRow) => {
    setDockerDrawerSvc(row);
    const group = dockerData?.services?.find((s) => s.service === row.code);
    const policy = dockerData?.policies?.find((p) => p.serviceCode === row.code);
    setDockerReplicas(group?.desiredReplicas ?? policy?.desiredReplicas ?? 2);
    setDockerFailover(group?.autoFailover ?? policy?.autoFailover ?? true);
    setDockerStrategy(group?.lbStrategy ?? policy?.lbStrategy ?? 'ROUND_ROBIN');
  };

  const applyServiceScale = async () => {
    if (!dockerDrawerSvc) return;
    setDockerBusy(true);
    try {
      const res = await scaleDockerService(dockerDrawerSvc.code, {
        desiredReplicas: dockerReplicas,
        autoFailover: dockerFailover,
        lbStrategy: dockerStrategy,
      });
      message.success(
        `已落库至基座并应用：${dockerDrawerSvc.name} 期望 ${res.policy.desiredReplicas} 副本（新增 ${res.createdContainers.length}，停机保留 ${res.stoppedRetainedContainers.length}）`,
      );
      await reloadDocker();
      actionRef.current?.reload();
    } catch (error) {
      message.error((error as Error).message || '扩缩容操作失败');
    } finally {
      setDockerBusy(false);
    }
  };

  const runContainerOp = async (
    c: DockerContainerRow,
    op: 'start' | 'stop' | 'restart' | 'replace' | 'delete',
  ) => {
    setDockerBusy(true);
    try {
      if (op === 'start') await startDockerContainer(c.id);
      if (op === 'stop') await stopDockerContainer(c.id);
      if (op === 'restart') await restartDockerContainer(c.id);
      if (op === 'replace') {
        const res = await replaceDockerContainer(c.id, '服务项面板零停机替换');
        message.success(`新副本已顶替上线，旧容器已断网保留为 ${res.retainedOldContainer}`);
      } else if (op === 'delete') {
        await deleteDockerContainer(c.id);
        message.success(`已删除保留容器 ${c.name}`);
      } else {
        message.success(`容器 ${c.name} 已执行 ${op}`);
      }
      await reloadDocker();
      actionRef.current?.reload();
    } catch (error) {
      message.error((error as Error).message || '容器操控失败');
    } finally {
      setDockerBusy(false);
    }
  };

  useEffect(() => {
    if (open) {
      form.setFieldsValue({
        host: editing?.host ?? '',
        authType: (editing?.auth_type as ServiceUpdateInput['authType']) || 'NONE',
        authUsername: editing?.auth_username ?? '',
        authSecret: '',
        authHeader: editing?.auth_header || 'X-LQEdu-Internal-Token',
      });
      setTestResult(undefined);
    }
  }, [open, editing, form]);

  const openEdit = (row: ServiceRow) => {
    setEditing(row);
    setOpen(true);
  };

  const runTest = async () => {
    if (!editing) return;
    const values = await form.validateFields();
    setTesting(true);
    try {
      setTestResult(
        await testServiceHost(editing.code, {
          host: values.host,
          authType: values.authType || 'NONE',
          authUsername: values.authType === 'BASIC' ? values.authUsername : undefined,
          authSecret: values.authType !== 'NONE' && values.authSecret ? values.authSecret : undefined,
          authHeader: values.authType === 'TOKEN' ? values.authHeader : undefined,
        }),
      );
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
    const values = await form.validateFields();
    setSaving(true);
    try {
      await updateServiceHost(editing.code, {
        host: values.host,
        authType: values.authType || 'NONE',
        authUsername: values.authType === 'BASIC' ? values.authUsername : undefined,
        authSecret: values.authType !== 'NONE' && values.authSecret ? values.authSecret : undefined,
        authHeader: values.authType === 'TOKEN' ? values.authHeader : undefined,
      });
      message.success('已保存，服务配置与后台探测已更新');
      setOpen(false);
      actionRef.current?.reload();
    } catch (error) {
      message.error((error as Error).message || '保存服务配置失败');
    } finally {
      setSaving(false);
    }
  };

  const openDatasources = async (row: ServiceRow) => {
    setDsService(row);
    setDsOpen(true);
    setDsLoading(true);
    setDsData(undefined);
    setDsCheck(undefined);
    setPrimaryId(undefined);
    setStandbyId(undefined);
    try {
      const data = await getServiceDatasources(row.code);
      setDsData(data);
      const primary = data.assignments.find((item) => item.role === 'PRIMARY');
      const standby = data.assignments.find((item) => item.role === 'STANDBY');
      setPrimaryId(primary?.datasource_id);
      setStandbyId(standby?.datasource_id);
    } catch (error) {
      message.error((error as Error).message);
    } finally {
      setDsLoading(false);
    }
  };

  const saveDatasources = async () => {
    if (!dsService) return;
    if (!primaryId) {
      message.warning('请选择主数据源');
      return;
    }
    setDsSaving(true);
    try {
      const assignments = [
        { datasourceId: primaryId, role: 'PRIMARY' as const },
        ...(standbyId ? [{ datasourceId: standbyId, role: 'STANDBY' as const }] : []),
      ];
      await saveServiceDatasources(dsService.code, { datasources: assignments });
      message.success('数据源分配已保存，注册/建表任务已提交');
      setDsOpen(false);
      actionRef.current?.reload();
    } catch (error) {
      message.error((error as Error).message);
    } finally {
      setDsSaving(false);
    }
  };

  const runDsSelfCheck = async () => {
    if (!dsService) return;
    setDsChecking(true);
    try {
      const result = await selfCheckServiceDatasources(dsService.code);
      setDsCheck(result);
      if (result.ok) {
        message.success(`切换自检通过 · 当前 ${result.activeRole ?? 'PRIMARY'}`);
      } else {
        message.error(result.message || '切换自检失败');
      }
    } catch (error) {
      const errMsg = (error as Error).message || '切换自检失败';
      setDsCheck({ ok: false, message: errMsg });
      message.error(errMsg);
    } finally {
      setDsChecking(false);
    }
  };

  const columns: ProColumns<ServiceRow>[] = [
    {
      title: '服务',
      dataIndex: 'name',
      width: 260,
      render: (_, row) => {
        const lifecycle = row.lifecycle ?? 'ACTIVE';
        const lifecycleMeta =
          lifecycle === 'ACTIVE'
            ? { color: 'green', text: '正常' }
            : lifecycle === 'BETA'
              ? { color: 'blue', text: '灰度' }
              : lifecycle === 'DEPRECATED'
                ? { color: 'orange', text: '已弃用' }
                : { color: 'default', text: '已下线' };
        return (
          <span>
            <Space size={6}>
              <Typography.Text strong>{row.name}</Typography.Text>
              <Tag color={lifecycleMeta.color} bordered={false}>
                {lifecycleMeta.text}
              </Tag>
              {row.auth_type === 'BASIC' && (
                <Tag color="blue" bordered={false}>
                  Basic
                </Tag>
              )}
              {row.auth_type === 'TOKEN' && (
                <Tag color="cyan" bordered={false}>
                  Token
                </Tag>
              )}
            </Space>
            <div style={{ color: '#8c96a8', fontSize: 12 }}>
              {row.code} · {row.protocol} :{row.port}
              {row.app_version ? ` · v${row.app_version}` : ''}
            </div>
            <div style={{ fontSize: 12, marginTop: 2 }}>
              {row.internal_endpoint ? (
                <>
                  <Space size={4} wrap>
                    <Typography.Text copyable style={{ fontSize: 12, fontWeight: 500 }}>
                      {row.internal_endpoint}
                    </Typography.Text>
                    <Tag
                      color={row.address_source === 'MANUAL' ? 'gold' : 'green'}
                      bordered={false}
                      style={{ fontSize: 11, marginInlineEnd: 0 }}
                    >
                      {row.address_source === 'MANUAL' ? '手工锁定' : 'Docker 自动'}
                    </Tag>
                  </Space>
                  {row.host ? (
                    <div style={{ color: '#8c96a8', fontSize: 11 }}>
                      宿主机直连 {row.host}:{row.port}
                      {(row.instance_up ?? 0) > 0 ? ` · ${row.instance_up} 实例在线` : ''}
                    </div>
                  ) : null}
                </>
              ) : row.host ? (
                <Space size={4} wrap>
                  <Typography.Text type="secondary" copyable style={{ fontSize: 12 }}>
                    {row.host}:{row.port}
                  </Typography.Text>
                  {row.address_source === 'MANUAL' && (
                    <Tag color="gold" bordered={false} style={{ fontSize: 11, marginInlineEnd: 0 }}>
                      手工锁定
                    </Tag>
                  )}
                </Space>
              ) : (
                <Tag color="error">未配置主机</Tag>
              )}
            </div>
          </span>
        );
      },
    },
    {
      title: '注册',
      dataIndex: 'drift_state',
      width: 85,
      render: (_, row) => {
        const drift = row.drift_state ?? 'UNKNOWN';
        if (drift === 'IN_SYNC') return <Tag color="green">已同步</Tag>;
        if (drift === 'DRIFT') return <Tag color="orange">漂移</Tag>;
        return <Tag>未注册</Tag>;
      },
    },
    {
      title: '实例',
      width: 80,
      render: (_, row) => {
        const total = row.instance_count ?? 0;
        if (total === 0) return <Typography.Text type="secondary">—</Typography.Text>;
        const up = row.instance_up ?? 0;
        const status = up === total ? 'success' : up > 0 ? 'warning' : 'error';
        return <Badge status={status} text={`${up}/${total}`} />;
      },
    },
    {
      title: '健康状态',
      dataIndex: 'state',
      width: 95,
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
      width: 160,
      render: (value) => formatLocalTime(value as string),
    },
    {
      title: '数据源',
      width: 200,
      render: (_, row) =>
        row.datasources && row.datasources.length > 0 ? (
          <Space direction="vertical" size={2}>
            {row.datasources.map((item) => (
              <span key={item.id} style={{ fontSize: 12 }}>
                <Tag color={item.role === 'PRIMARY' ? 'geekblue' : 'purple'}>
                  {item.role === 'PRIMARY' ? '主' : '备'}
                </Tag>
                {item.datasource_name}
                <Tag
                  style={{ marginLeft: 4 }}
                  color={item.sync_state === 'SYNCED' ? 'green' : item.sync_state === 'FAILED' ? 'red' : 'orange'}
                >
                  {item.sync_state === 'SYNCED' ? '已注册' : item.sync_state === 'FAILED' ? '失败' : '待注册'}
                </Tag>
              </span>
            ))}
          </Space>
        ) : (
          <Tag>未分配</Tag>
        ),
    },
    {
      title: '容器 / LB',
      width: 150,
      render: (_, row) => {
        if (row.code === 'console-api') {
          return <Tag color="geekblue">宿主机进程（前后端一体）</Tag>;
        }
        const group = dockerData?.services?.find((s) => s.service === row.code);
        const policy = dockerData?.policies?.find((p) => p.serviceCode === row.code);
        if (!group) {
          return policy ? (
            <Typography.Text type="secondary" style={{ fontSize: 12 }}>
              期望 {policy.desiredReplicas} 副本
            </Typography.Text>
          ) : (
            <Typography.Text type="secondary">—</Typography.Text>
          );
        }
        return (
          <Space direction="vertical" size={2}>
            <Space size={4}>
              <Badge
                status={group.runningReplicas >= group.desiredReplicas && group.runningReplicas > 0 ? 'success' : 'warning'}
                text={`${group.runningReplicas}/${group.desiredReplicas}`}
              />
              {group.loadBalanced && <Tag color="green">LB</Tag>}
            </Space>
            {group.retainedStoppedReplicas > 0 && (
              <Tag color="orange" style={{ fontSize: 11 }}>
                {group.retainedStoppedReplicas} 停机保留
              </Tag>
            )}
          </Space>
        );
      },
    },
    {
      title: '操作',
      valueType: 'option',
      width: 260,
      render: (_, row) => [
        <a
          key="health"
          onClick={() => {
            setHealthService(row);
            setHealthOpen(true);
          }}
        >
          <MonitorOutlined /> 监控
        </a>,
        ...(row.code !== 'console-api'
          ? [
              <a key="docker" onClick={() => openDockerDrawer(row)}>
                <ContainerOutlined /> 容器/LB
              </a>,
            ]
          : []),
        ...(row.code === 'iam'
          ? [
              <a key="datasource" onClick={() => void openDatasources(row)}>
                <DatabaseOutlined /> 数据源
              </a>,
            ]
          : []),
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
      subTitle="服务目录与实例状态"
      extra={[
        <Button
          key="sync-docker"
          icon={<SyncOutlined />}
          loading={syncingDocker}
          onClick={() => void handleSyncDockerAddresses()}
        >
          同步容器地址
        </Button>,
        <Button key="refresh" icon={<ReloadOutlined />} onClick={() => actionRef.current?.reload()}>
          刷新
        </Button>,
      ]}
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
          <Badge
            status="warning"
            text={`注册漂移 ${summary.filter((row) => (row.drift_state ?? 'UNKNOWN') !== 'IN_SYNC').length}`}
          />
          <Typography.Text type="secondary">
            实例 {summary.reduce((total, row) => total + (row.instance_up ?? 0), 0)}/
            {summary.reduce((total, row) => total + (row.instance_count ?? 0), 0)} 在线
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
        toolBarRender={false}
        pagination={false}
        polling={10000}
        scroll={{ x: 1240 }}
        request={async () => {
          const [data] = await Promise.all([listServices(), reloadDocker()]);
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
            <Space>
              <Button icon={<ThunderboltOutlined />} loading={testing} onClick={runTest}>
                测试连接
              </Button>
              {editing && editing.code !== 'console-api' && editing.address_source === 'MANUAL' && (
                <Button icon={<SyncOutlined />} loading={saving} onClick={() => void restoreAutoDiscovery()}>
                  恢复自动发现
                </Button>
              )}
            </Space>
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

            <Divider orientation="left" plain style={{ margin: '8px 0 12px' }}>
              服务间通信认证（加密存储，修改即生效）
            </Divider>

            <Form.Item name="authType" label="认证方式">
              <Segmented
                block
                options={[
                  { label: '无需认证', value: 'NONE' },
                  { label: '用户名 / 密码（Basic）', value: 'BASIC' },
                  { label: '服务令牌（Token）', value: 'TOKEN' },
                ]}
              />
            </Form.Item>

            {watchedAuthType === 'BASIC' && (
              <>
                <Form.Item
                  name="authUsername"
                  label="通信用户名"
                  rules={[{ required: true, message: '请填写通信用户名' }]}
                >
                  <Input placeholder="例如 admin" autoComplete="off" />
                </Form.Item>
                <Form.Item
                  name="authSecret"
                  label="通信密码"
                  rules={
                    editing?.has_auth_secret && editing?.auth_type === 'BASIC'
                      ? []
                      : [{ required: true, message: '请填写通信密码' }]
                  }
                  extra={
                    editing?.has_auth_secret && editing?.auth_type === 'BASIC'
                      ? '已加密保存密码；留空则保持原密码不变'
                      : '将使用底座主密钥加密落库，用于控制台主动推送配置与自检'
                  }
                >
                  <Input.Password
                    placeholder={
                      editing?.has_auth_secret && editing?.auth_type === 'BASIC'
                        ? '留空保持原密码不变'
                        : '请输入目标服务管理密码'
                    }
                    autoComplete="new-password"
                  />
                </Form.Item>
              </>
            )}

            {watchedAuthType === 'TOKEN' && (
              <>
                <Form.Item
                  name="authHeader"
                  label="令牌请求头"
                  extra="填写 Authorization 时自动按 Bearer 方式携带；其他名称直接传令牌值"
                  rules={[
                    { required: true, message: '请填写请求头名称' },
                    { pattern: /^[A-Za-z0-9-]+$/, message: '仅支持字母、数字与连字符' },
                  ]}
                >
                  <Input placeholder="X-LQEdu-Internal-Token 或 Authorization" />
                </Form.Item>
                <Form.Item
                  name="authSecret"
                  label="通信令牌"
                  rules={
                    editing?.has_auth_secret && editing?.auth_type === 'TOKEN'
                      ? []
                      : [{ required: true, message: '请填写通信令牌' }]
                  }
                  extra={
                    editing?.has_auth_secret && editing?.auth_type === 'TOKEN'
                      ? '已加密保存令牌；留空则保持原令牌不变'
                      : '推荐使用高强度随机令牌，支持单服务独立轮换'
                  }
                >
                  <Input.Password
                    placeholder={
                      editing?.has_auth_secret && editing?.auth_type === 'TOKEN'
                        ? '留空保持原令牌不变'
                        : '请输入服务间共享令牌'
                    }
                    autoComplete="new-password"
                  />
                </Form.Item>
              </>
            )}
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

      <Modal
        title={dsService ? `分配数据源 · ${dsService.name}` : '分配数据源'}
        open={dsOpen}
        onCancel={() => setDsOpen(false)}
        width={640}
        footer={
          <Space>
            <Button onClick={() => setDsOpen(false)}>取消</Button>
            <Button
              loading={dsChecking}
              disabled={dsLoading || !dsData || dsData.assignments.length === 0}
              onClick={runDsSelfCheck}
            >
              切换自检
            </Button>
            <Button type="primary" loading={dsSaving} disabled={dsLoading || !dsData} onClick={saveDatasources}>
              保存并注册
            </Button>
          </Space>
        }
      >
        <Space direction="vertical" size={14} style={{ width: '100%' }}>
          <Alert
            type="info"
            showIcon
            message="一个服务最多一主一备；仅支持 PostgreSQL / KingbaseES。"
            description="保存后由 IAM 建 schema/表、迁移旧主库数据并切换登录/用户流量到新主库；主库连接失败时自动切到备库，点击「切换自检」可验证当前生效数据源。"
          />
          {dsLoading ? (
            <Typography.Text type="secondary">正在读取数据源分配…</Typography.Text>
          ) : dsData ? (
            <>
              {dsData.available.length === 0 ? (
                <Empty description="暂无已启用的 PostgreSQL / KingbaseES 数据源，请先在「数据源」页面新增并启用。" />
              ) : (
                <Form layout="vertical">
                  <Form.Item label="主数据源" required>
                    <Select
                      placeholder="选择主数据源"
                      value={primaryId}
                      onChange={(value) => {
                        setPrimaryId(value);
                        if (standbyId === value) setStandbyId(undefined);
                      }}
                      options={dsData.available.map((item) => ({
                        value: item.id,
                        label: `${item.name} · ${item.engine} · ${item.host ?? '—'}:${item.port ?? '—'}/${item.database_name ?? '—'}`,
                        disabled: item.id === standbyId,
                      }))}
                    />
                  </Form.Item>
                  <Form.Item label="备数据源">
                    <Select
                      allowClear
                      placeholder="可不选；选择后登记为备库"
                      value={standbyId}
                      onChange={(value) => setStandbyId(value)}
                      options={dsData.available.map((item) => ({
                        value: item.id,
                        label: `${item.name} · ${item.engine} · ${item.host ?? '—'}:${item.port ?? '—'}/${item.database_name ?? '—'}`,
                        disabled: item.id === primaryId,
                      }))}
                    />
                  </Form.Item>
                </Form>
              )}
              {dsData.assignments.length > 0 && (
                <Descriptions size="small" column={1} bordered title="当前注册信息">
                  {dsData.assignments.map((item) => (
                    <Descriptions.Item
                      key={item.id}
                      label={item.role === 'PRIMARY' ? '主库' : '备库'}
                    >
                      <Space wrap>
                        <span>{item.datasource_name}</span>
                        <Tag color={item.engine === 'KINGBASE' ? 'purple' : 'blue'}>{item.engine}</Tag>
                        <Tag color={item.sync_state === 'SYNCED' ? 'green' : item.sync_state === 'FAILED' ? 'red' : 'orange'}>
                          {item.sync_state === 'SYNCED' ? '已注册' : item.sync_state === 'FAILED' ? '失败' : '待注册'}
                        </Tag>
                        <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                          {item.sync_note || '—'}
                        </Typography.Text>
                      </Space>
                    </Descriptions.Item>
                  ))}
                </Descriptions>
              )}
              {dsCheck && (
                <Alert
                  type={dsCheck.ok ? 'success' : 'error'}
                  showIcon
                  message={
                    dsCheck.ok
                      ? `运行自检通过 · 当前 ${dsCheck.activeRole ?? 'PRIMARY'} · ${dsCheck.userCount ?? 0} 个用户 · ${dsCheck.latencyMs ?? 0}ms`
                      : `运行自检失败 · ${dsCheck.message ?? '未知错误'}`
                  }
                  description={
                    dsCheck.status
                      ? `主库${dsCheck.status.primaryAvailable ? '可用' : '不可用'} / 备库${dsCheck.status.standbyAvailable ? '可用' : '不可用'} · 累计切换 ${dsCheck.status.switches ?? 0} 次${dsCheck.status.lastError ? ` · ${dsCheck.status.lastError}` : ''}`
                      : undefined
                  }
                />
              )}
            </>
          ) : (
            <Typography.Text type="secondary">暂无分配信息</Typography.Text>
          )}
        </Space>
      </Modal>

      <ServiceHealthDrawer
        service={healthService}
        open={healthOpen}
        onClose={() => setHealthOpen(false)}
        onChanged={() => actionRef.current?.reload()}
      />

      <Drawer
        title={dockerDrawerSvc ? `宿主机 Docker 与负载均衡控制 · ${dockerDrawerSvc.name} (${dockerDrawerSvc.code})` : '容器控制'}
        width={760}
        open={Boolean(dockerDrawerSvc)}
        onClose={() => setDockerDrawerSvc(undefined)}
      >
        {dockerDrawerSvc && (
          <Space direction="vertical" size={16} style={{ width: '100%' }}>
            <Alert
              type={dockerData?.connected ? 'info' : 'warning'}
              showIcon
              message={
                dockerData?.connected
                  ? `已直连同宿主机 Docker Engine v${dockerData.engineVersion} · 策略持久化至基座 SQLite 数据库`
                  : dockerData?.message || '未检测到同宿主机 Docker Engine（请确认 /var/run/docker.sock 权限）'
              }
            />

            <Descriptions bordered size="small" column={2}>
              <Descriptions.Item label="期望副本数">
                <InputNumber
                  min={1}
                  max={16}
                  size="small"
                  value={dockerReplicas}
                  onChange={(v) => setDockerReplicas(Number(v) || 1)}
                />
              </Descriptions.Item>
              <Descriptions.Item label="负载均衡策略">
                <Select
                  size="small"
                  value={dockerStrategy}
                  onChange={setDockerStrategy}
                  style={{ width: 170 }}
                  options={[
                    { value: 'ROUND_ROBIN', label: '轮询 ROUND_ROBIN' },
                    { value: 'LEAST_CONN', label: '最少连接 LEAST_CONN' },
                    { value: 'IP_HASH', label: '粘滞 IP_HASH' },
                  ]}
                />
              </Descriptions.Item>
              <Descriptions.Item label="故障秒级自动顶替" span={2}>
                <Space>
                  <Switch checked={dockerFailover} onChange={setDockerFailover} />
                  <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                    容器主动或被动停止时自动启动全新副本顶替，并保留旧容器供人工提取或删除
                  </Typography.Text>
                </Space>
              </Descriptions.Item>
            </Descriptions>

            <Space>
              <Button type="primary" loading={dockerBusy} onClick={() => void applyServiceScale()}>
                保存策略并应用扩缩容
              </Button>
              <Button
                loading={dockerBusy}
                onClick={() => {
                  setDockerReplicas((prev) => Math.min(16, prev + 1));
                }}
              >
                +1 负载均衡副本
              </Button>
            </Space>

            <Divider style={{ margin: '4px 0' }} />

            <Table<DockerContainerRow>
              rowKey="id"
              size="small"
              pagination={false}
              dataSource={(dockerData?.containers ?? []).filter((c) => c.service === dockerDrawerSvc.code)}
              locale={{ emptyText: '宿主机 Docker 中暂无该服务的容器实例' }}
              columns={[
                {
                  title: '容器',
                  dataIndex: 'name',
                  render: (v: string, r: DockerContainerRow) => (
                    <Space direction="vertical" size={0}>
                      <Space size={4}>
                        <Typography.Text strong>{v}</Typography.Text>
                        {r.state !== 'running' && <Tag color="orange">已停止保留</Tag>}
                      </Space>
                      <Typography.Text type="secondary" style={{ fontSize: 11 }}>
                        {r.shortId} · {r.status}
                      </Typography.Text>
                    </Space>
                  ),
                },
                {
                  title: '状态',
                  dataIndex: 'state',
                  width: 90,
                  render: (st: string) => <Tag color={st === 'running' ? 'success' : 'warning'}>{st}</Tag>,
                },
                {
                  title: '操作',
                  width: 240,
                  render: (_: unknown, r: DockerContainerRow) => (
                    <Space size={2}>
                      {r.state !== 'running' ? (
                        <>
                          <Button size="small" type="link" icon={<PlayCircleOutlined />} loading={dockerBusy} onClick={() => void runContainerOp(r, 'start')}>
                            启动
                          </Button>
                          <Popconfirm title={`彻底删除保留容器 ${r.name}？`} onConfirm={() => void runContainerOp(r, 'delete')}>
                            <Button size="small" type="link" danger icon={<DeleteOutlined />} loading={dockerBusy}>
                              删除
                            </Button>
                          </Popconfirm>
                        </>
                      ) : (
                        <>
                          <Popconfirm title="启动新容器顶替，并保留当前旧容器？" onConfirm={() => void runContainerOp(r, 'replace')}>
                            <Button size="small" type="link" icon={<RetweetOutlined />} loading={dockerBusy}>
                              替换
                            </Button>
                          </Popconfirm>
                          <Button size="small" type="link" icon={<SyncOutlined />} loading={dockerBusy} onClick={() => void runContainerOp(r, 'restart')}>
                            重启
                          </Button>
                          <Popconfirm title={`确认停止 ${r.name}？`} onConfirm={() => void runContainerOp(r, 'stop')}>
                            <Button size="small" type="link" danger icon={<PoweroffOutlined />} loading={dockerBusy}>
                              停止
                            </Button>
                          </Popconfirm>
                        </>
                      )}
                      <Button
                        size="small"
                        type="link"
                        icon={<DownloadOutlined />}
                        onClick={() => void downloadDockerContainerLogs(r.id, r.name, 500).then(() => message.success(`已导出 ${r.name}.log`)).catch((e: Error) => message.error(e.message))}
                      >
                        日志
                      </Button>
                    </Space>
                  ),
                },
              ]}
            />
          </Space>
        )}
      </Drawer>
    </PageContainer>
  );
}