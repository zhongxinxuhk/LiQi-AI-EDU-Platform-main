import { PlusOutlined, ReloadOutlined, SyncOutlined } from '@ant-design/icons';
import { PageContainer } from '@ant-design/pro-components';
import {
  Alert,
  Button,
  Card,
  Form,
  Input,
  InputNumber,
  Modal,
  Popconfirm,
  Select,
  Space,
  Switch,
  Table,
  Tabs,
  Tag,
  Typography,
  message,
} from 'antd';
import { useCallback, useEffect, useState } from 'react';
import InfraManager from '@/components/InfraManager';
import {
  createComputePool,
  createGpuModel,
  deleteComputePool,
  deleteGpuModel,
  listComputePools,
  listGpuModels,
  listMiddleware,
  recalibrateGpuModels,
  updateComputePool,
  updateGpuModel,
  type ComputePoolRow,
  type GpuModelRow,
  type MiddlewareRow,
} from '@/services/platform';

const POOL_TYPE_META: Record<string, { label: string; color: string }> = {
  TEACHING: { label: '教学池', color: 'blue' },
  RESEARCH: { label: '科研池', color: 'purple' },
  SHARED: { label: '共享弹性池', color: 'cyan' },
};

/**
 * 计算资源中心：算力节点（UI-10）、算力池策略（UI-11）、加速卡型号与 κ 算力当量标定（UI-12）。
 */
export default function Compute() {
  const [pools, setPools] = useState<ComputePoolRow[]>([]);
  const [gpus, setGpus] = useState<GpuModelRow[]>([]);
  const [computeInfras, setComputeInfras] = useState<MiddlewareRow[]>([]);
  const [loading, setLoading] = useState(false);

  const [poolModalOpen, setPoolModalOpen] = useState(false);
  const [editingPool, setEditingPool] = useState<ComputePoolRow>();
  const [poolForm] = Form.useForm();

  const [gpuModalOpen, setGpuModalOpen] = useState(false);
  const [editingGpu, setEditingGpu] = useState<GpuModelRow>();
  const [gpuForm] = Form.useForm();

  const loadData = useCallback(async () => {
    setLoading(true);
    try {
      const [poolList, gpuList, infras] = await Promise.all([
        listComputePools(),
        listGpuModels(),
        listMiddleware(),
      ]);
      setPools(poolList);
      setGpus(gpuList);
      setComputeInfras(infras.filter((i) => i.kind === 'OPENSTACK' || i.kind === 'PVE'));
    } catch (error) {
      message.error(`加载计算资源配置失败：${(error as Error).message}`);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    loadData();
  }, [loadData]);

  const submitPool = async () => {
    const values = await poolForm.validateFields();
    try {
      if (editingPool) {
        await updateComputePool(editingPool.id, values);
        message.success('算力池已更新');
      } else {
        await createComputePool(values);
        message.success('算力池已创建');
      }
      setPoolModalOpen(false);
      setEditingPool(undefined);
      poolForm.resetFields();
      loadData();
    } catch (error) {
      message.error(`保存算力池失败：${(error as Error).message}`);
    }
  };

  const submitGpu = async () => {
    const values = await gpuForm.validateFields();
    try {
      if (editingGpu) {
        await updateGpuModel(editingGpu.id, values);
        message.success('加速卡型号已更新并重新标定 κ 当量');
      } else {
        await createGpuModel(values);
        message.success('加速卡型号已新增并重新标定 κ 当量');
      }
      setGpuModalOpen(false);
      setEditingGpu(undefined);
      gpuForm.resetFields();
      loadData();
    } catch (error) {
      message.error(`保存加速卡型号失败：${(error as Error).message}`);
    }
  };

  return (
    <PageContainer
      title="计算资源"
      subTitle="统一管理 OpenStack/PVE 算力节点（UI-10）、算力池预留与借用策略（UI-11）及加速卡 κ 算力当量标定（UI-12）"
    >
      <Tabs
        items={[
          {
            key: 'nodes',
            label: '算力节点 (UI-10)',
            children: (
              <InfraManager
                title="算力节点"
                subTitle=""
                kinds={[
                  { value: 'OPENSTACK', label: 'OpenStack' },
                  { value: 'PVE', label: 'PVE' },
                ]}
                addText="新增算力资源"
                usernameLabel="用户名 / Token ID"
                secretLabel="口令 / Token Secret"
                endpointPlaceholder="https://openstack.example.com 或 https://pve.example.com:8006"
                computeFields
                embedded
              />
            ),
          },
          {
            key: 'pools',
            label: `算力池 (${pools.length}) (UI-11)`,
            children: (
              <Card
                size="small"
                title="算力池预留、跨池借用阈值与检查点抢占策略"
                extra={
                  <Space>
                    <Button icon={<ReloadOutlined />} onClick={loadData} loading={loading}>
                      刷新
                    </Button>
                    <Button
                      type="primary"
                      icon={<PlusOutlined />}
                      onClick={() => {
                        setEditingPool(undefined);
                        poolForm.setFieldsValue({
                          poolType: 'TEACHING',
                          reservedRatio: 0.3,
                          borrowThreshold: 0.8,
                          maxBorrowMinutes: 120,
                          preemptEnabled: true,
                          enabled: true,
                        });
                        setPoolModalOpen(true);
                      }}
                    >
                      新增算力池
                    </Button>
                  </Space>
                }
              >
                <Table<ComputePoolRow>
                  rowKey="id"
                  size="small"
                  loading={loading}
                  dataSource={pools}
                  pagination={false}
                  columns={[
                    { title: '编码', dataIndex: 'code', width: 150 },
                    { title: '算力池名称', dataIndex: 'name', width: 180 },
                    {
                      title: '类型',
                      dataIndex: 'pool_type',
                      width: 110,
                      render: (val) => {
                        const meta = POOL_TYPE_META[val] ?? { label: val, color: 'default' };
                        return <Tag color={meta.color}>{meta.label}</Tag>;
                      },
                    },
                    {
                      title: '绑定算力节点',
                      render: (_, r) => (r.infra_name ? `${r.infra_name} (${r.infra_kind})` : '本地 Docker'),
                    },
                    {
                      title: '预留 / 借用阈值',
                      width: 150,
                      render: (_, r) =>
                        `${Math.round(r.reserved_ratio * 100)}% / ${Math.round(r.borrow_threshold * 100)}%`,
                    },
                    {
                      title: '最大借用(分)',
                      dataIndex: 'max_borrow_minutes',
                      width: 110,
                    },
                    {
                      title: '抢占',
                      width: 75,
                      render: (_, r) => (
                        <Tag color={r.preempt_enabled === 1 ? 'green' : 'default'}>
                          {r.preempt_enabled === 1 ? '开启' : '关闭'}
                        </Tag>
                      ),
                    },
                    {
                      title: '状态',
                      width: 75,
                      render: (_, r) => (
                        <Tag color={r.enabled === 1 ? 'green' : 'red'}>
                          {r.enabled === 1 ? '启用' : '停用'}
                        </Tag>
                      ),
                    },
                    {
                      title: '操作',
                      width: 120,
                      render: (_, r) => (
                        <Space size={4}>
                          <Button
                            type="link"
                            size="small"
                            onClick={() => {
                              setEditingPool(r);
                              poolForm.setFieldsValue({
                                code: r.code,
                                name: r.name,
                                poolType: r.pool_type,
                                infraId: r.infra_id || undefined,
                                reservedRatio: r.reserved_ratio,
                                borrowThreshold: r.borrow_threshold,
                                maxBorrowMinutes: r.max_borrow_minutes,
                                preemptEnabled: r.preempt_enabled === 1,
                                enabled: r.enabled === 1,
                                description: r.description || '',
                              });
                              setPoolModalOpen(true);
                            }}
                          >
                            编辑
                          </Button>
                          <Popconfirm
                            title={`确认删除算力池「${r.name}」？`}
                            onConfirm={async () => {
                              try {
                                await deleteComputePool(r.id);
                                message.success('算力池已删除');
                                loadData();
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
            ),
          },
          {
            key: 'gpu',
            label: `加速卡型号与 κ 标定 (${gpus.length}) (UI-12)`,
            children: (
              <Space direction="vertical" size={12} style={{ width: '100%' }}>
                <Alert
                  type="info"
                  showIcon
                  message="混合 GPU 算力当量公式：κi = α·(Ci/C0) + β·(Mi/M0) + γ·(Bi/B0)，其中 α+β+γ=1；C0/M0/B0 取基准型号的 FP16 算力、显存容量与显存带宽。"
                />
                <Card
                  size="small"
                  title="加速卡型号目录"
                  extra={
                    <Space>
                      <Button
                        icon={<SyncOutlined />}
                        onClick={async () => {
                          try {
                            await recalibrateGpuModels();
                            message.success('已完成全部加速卡 κ 当量重算');
                            loadData();
                          } catch (e) {
                            message.error((e as Error).message);
                          }
                        }}
                      >
                        重新标定 κ
                      </Button>
                      <Button
                        type="primary"
                        icon={<PlusOutlined />}
                        onClick={() => {
                          setEditingGpu(undefined);
                          gpuForm.setFieldsValue({
                            vendor: 'NVIDIA',
                            alpha: 0.45,
                            beta: 0.35,
                            gamma: 0.2,
                            isBaseline: false,
                            enabled: true,
                          });
                          setGpuModalOpen(true);
                        }}
                      >
                        新增加速卡型号
                      </Button>
                    </Space>
                  }
                >
                  <Table<GpuModelRow>
                    rowKey="id"
                    size="small"
                    loading={loading}
                    dataSource={gpus}
                    pagination={false}
                    columns={[
                      {
                        title: '型号编码',
                        dataIndex: 'model_code',
                        width: 140,
                        render: (v, r) => (
                          <Space size={4}>
                            <Typography.Text strong>{v}</Typography.Text>
                            {r.is_baseline === 1 && <Tag color="gold">基准 C0</Tag>}
                          </Space>
                        ),
                      },
                      { title: '名称', dataIndex: 'name' },
                      { title: '厂商', dataIndex: 'vendor', width: 90 },
                      { title: 'FP16 (TFLOPS)', dataIndex: 'fp16_tflops', width: 120 },
                      { title: '显存 (GB)', dataIndex: 'vram_gb', width: 95 },
                      { title: '带宽 (GB/s)', dataIndex: 'bandwidth_gbps', width: 110 },
                      {
                        title: '权重 (α/β/γ)',
                        width: 130,
                        render: (_, r) => `${r.alpha} / ${r.beta} / ${r.gamma}`,
                      },
                      {
                        title: '算力当量 κ',
                        dataIndex: 'kappa',
                        width: 110,
                        render: (v) => <Tag color="blue">{Number(v).toFixed(4)}</Tag>,
                      },
                      {
                        title: '操作',
                        width: 120,
                        render: (_, r) => (
                          <Space size={4}>
                            <Button
                              type="link"
                              size="small"
                              onClick={() => {
                                setEditingGpu(r);
                                gpuForm.setFieldsValue({
                                  modelCode: r.model_code,
                                  name: r.name,
                                  vendor: r.vendor,
                                  fp16Tflops: r.fp16_tflops,
                                  vramGb: r.vram_gb,
                                  bandwidthGbps: r.bandwidth_gbps,
                                  alpha: r.alpha,
                                  beta: r.beta,
                                  gamma: r.gamma,
                                  isBaseline: r.is_baseline === 1,
                                  enabled: r.enabled === 1,
                                });
                                setGpuModalOpen(true);
                              }}
                            >
                              编辑
                            </Button>
                            <Popconfirm
                              title={`确认删除型号「${r.model_code}」？`}
                              disabled={r.is_baseline === 1}
                              onConfirm={async () => {
                                try {
                                  await deleteGpuModel(r.id);
                                  message.success('已删除');
                                  loadData();
                                } catch (e) {
                                  message.error((e as Error).message);
                                }
                              }}
                            >
                              <Button
                                type="link"
                                danger
                                size="small"
                                disabled={r.is_baseline === 1}
                              >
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
        ]}
      />

      <Modal
        title={editingPool ? '编辑算力池' : '新增算力池'}
        open={poolModalOpen}
        onOk={submitPool}
        onCancel={() => setPoolModalOpen(false)}
        destroyOnHidden
      >
        <Form form={poolForm} layout="vertical">
          <Form.Item name="code" label="算力池编码" rules={[{ required: true }]}>
            <Input placeholder="例如：teaching-gpu-a100" />
          </Form.Item>
          <Form.Item name="name" label="算力池名称" rules={[{ required: true }]}>
            <Input />
          </Form.Item>
          <Form.Item name="poolType" label="算力池类型" rules={[{ required: true }]}>
            <Select
              options={[
                { label: '教学池 (TEACHING)', value: 'TEACHING' },
                { label: '科研池 (RESEARCH)', value: 'RESEARCH' },
                { label: '共享弹性池 (SHARED)', value: 'SHARED' },
              ]}
            />
          </Form.Item>
          <Form.Item name="infraId" label="绑定算力节点（可选）">
            <Select
              allowClear
              placeholder="留空默认使用本地 Docker"
              options={computeInfras.map((i) => ({ value: i.id, label: `${i.name} (${i.kind})` }))}
            />
          </Form.Item>
          <Space style={{ width: '100%' }}>
            <Form.Item name="reservedRatio" label="预留比例 (0~1)">
              <InputNumber min={0} max={1} step={0.05} />
            </Form.Item>
            <Form.Item name="borrowThreshold" label="借用阈值 (0~1)">
              <InputNumber min={0} max={1} step={0.05} />
            </Form.Item>
            <Form.Item name="maxBorrowMinutes" label="最大借用(分)">
              <InputNumber min={10} max={1440} />
            </Form.Item>
          </Space>
          <Space size={24}>
            <Form.Item name="preemptEnabled" label="允许检查点抢占" valuePropName="checked">
              <Switch />
            </Form.Item>
            <Form.Item name="enabled" label="启用" valuePropName="checked">
              <Switch />
            </Form.Item>
          </Space>
          <Form.Item name="description" label="说明">
            <Input.TextArea rows={2} />
          </Form.Item>
        </Form>
      </Modal>

      <Modal
        title={editingGpu ? '编辑加速卡型号' : '新增加速卡型号'}
        open={gpuModalOpen}
        onOk={submitGpu}
        onCancel={() => setGpuModalOpen(false)}
        destroyOnHidden
      >
        <Form form={gpuForm} layout="vertical">
          <Form.Item name="modelCode" label="型号编码" rules={[{ required: true }]}>
            <Input placeholder="如 H100-80G / ASCEND-910B" />
          </Form.Item>
          <Form.Item name="name" label="显示名称" rules={[{ required: true }]}>
            <Input />
          </Form.Item>
          <Form.Item name="vendor" label="厂商" rules={[{ required: true }]}>
            <Select
              options={[
                { label: 'NVIDIA', value: 'NVIDIA' },
                { label: 'HUAWEI 昇腾', value: 'HUAWEI' },
                { label: 'AMD', value: 'AMD' },
                { label: 'CAMBRICON', value: 'CAMBRICON' },
                { label: 'HYGON', value: 'HYGON' },
              ]}
            />
          </Form.Item>
          <Space style={{ width: '100%' }}>
            <Form.Item name="fp16Tflops" label="FP16 TFLOPS" rules={[{ required: true }]}>
              <InputNumber min={1} step={10} />
            </Form.Item>
            <Form.Item name="vramGb" label="显存 GB" rules={[{ required: true }]}>
              <InputNumber min={1} step={8} />
            </Form.Item>
            <Form.Item name="bandwidthGbps" label="带宽 GB/s" rules={[{ required: true }]}>
              <InputNumber min={1} step={50} />
            </Form.Item>
          </Space>
          <Space style={{ width: '100%' }}>
            <Form.Item name="alpha" label="α (算力权重)">
              <InputNumber min={0} max={1} step={0.05} />
            </Form.Item>
            <Form.Item name="beta" label="β (显存权重)">
              <InputNumber min={0} max={1} step={0.05} />
            </Form.Item>
            <Form.Item name="gamma" label="γ (带宽权重)">
              <InputNumber min={0} max={1} step={0.05} />
            </Form.Item>
          </Space>
          <Space size={24}>
            <Form.Item name="isBaseline" label="设为基准型号 (κ=1.0)" valuePropName="checked">
              <Switch />
            </Form.Item>
            <Form.Item name="enabled" label="启用" valuePropName="checked">
              <Switch />
            </Form.Item>
          </Space>
        </Form>
      </Modal>
    </PageContainer>
  );
}
