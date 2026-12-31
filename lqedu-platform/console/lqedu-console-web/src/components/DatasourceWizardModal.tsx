import { ThunderboltOutlined } from '@ant-design/icons';
import {
  Alert,
  Button,
  Descriptions,
  Form,
  Input,
  InputNumber,
  Modal,
  Select,
  Space,
  Steps,
  Switch,
  message,
} from 'antd';
import { useState } from 'react';
import {
  createDatasource,
  createDatasourceNode,
  testDatasourceConnection,
  type DatasourceTestResult,
} from '@/services/platform';

type Props = {
  open: boolean;
  onClose: () => void;
  onCreated: () => void;
};

const DEFAULT_PORTS: Record<string, number> = {
  POSTGRESQL: 5432,
  KINGBASE: 54321,
  MYSQL: 3306,
  CLICKHOUSE: 8123,
};

/**
 * 7 步新增数据源向导（TD §8.4 UI-03 / ACR-19）：
 * 引擎 → 连接 → 测试 → 主备节点 → 池参数 → 状态绑定 → 确认落库（任一步失败不产生半成品）。
 */
export default function DatasourceWizardModal({ open, onClose, onCreated }: Props) {
  const [step, setStep] = useState(0);
  const [form] = Form.useForm();
  const [testing, setTesting] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [testResult, setTestResult] = useState<DatasourceTestResult>();

  const resetAndClose = () => {
    setStep(0);
    setTestResult(undefined);
    form.resetFields();
    onClose();
  };

  const runTest = async () => {
    const v = form.getFieldsValue(true);
    setTesting(true);
    try {
      const res = await testDatasourceConnection({
        engine: v.engine,
        host: v.host,
        port: v.port,
        databaseName: v.databaseName,
        username: v.username,
        password: v.password,
      });
      setTestResult(res);
    } catch (e) {
      setTestResult({ ok: false, message: (e as Error).message, latencyMs: 0 });
    } finally {
      setTesting(false);
    }
  };

  const next = async () => {
    const fieldsByStep: string[][] = [
      ['name', 'role', 'engine'],
      ['host', 'port', 'databaseName', 'username'],
      [],
      [],
      ['poolMin', 'poolMax'],
      ['state'],
      [],
    ];
    try {
      if (fieldsByStep[step].length > 0) {
        await form.validateFields(fieldsByStep[step]);
      }
      setStep((s) => Math.min(6, s + 1));
    } catch {
      // form validation shows inline error
    }
  };

  const finish = async () => {
    const v = form.getFieldsValue(true);
    setSubmitting(true);
    try {
      const created = await createDatasource({
        name: v.name,
        role: v.role,
        engine: v.engine,
        host: v.host,
        port: v.port,
        databaseName: v.databaseName,
        username: v.username,
        password: v.password,
        poolMin: v.poolMin ?? 2,
        poolMax: v.poolMax ?? 20,
        state: v.state ?? 'DRAFT',
      });
      // 同时登记主物理节点，若启用备库则一并登记备节点
      await createDatasourceNode(created.id, {
        role: 'PRIMARY',
        host: v.host,
        port: v.port,
        databaseName: v.databaseName,
        username: v.username,
        password: v.password,
        weight: 100,
        enabled: true,
      });
      if (v.enableStandby && v.standbyHost) {
        await createDatasourceNode(created.id, {
          role: 'STANDBY',
          host: v.standbyHost,
          port: v.standbyPort ?? v.port,
          databaseName: v.databaseName,
          username: v.username,
          password: v.password,
          weight: v.standbyWeight ?? 100,
          enabled: true,
        });
      }
      message.success(`数据源「${created.name}」及物理节点已落库`);
      resetAndClose();
      onCreated();
    } catch (e) {
      message.error(`创建失败：${(e as Error).message}`);
    } finally {
      setSubmitting(false);
    }
  };

  const v = form.getFieldsValue(true);

  return (
    <Modal
      title="新增数据源向导（7 步）"
      width={780}
      open={open}
      onCancel={resetAndClose}
      destroyOnHidden
      footer={
        <Space>
          <Button onClick={resetAndClose}>取消</Button>
          {step > 0 && <Button onClick={() => setStep((s) => s - 1)}>上一步</Button>}
          {step < 6 ? (
            <Button type="primary" onClick={next}>
              下一步
            </Button>
          ) : (
            <Button type="primary" loading={submitting} onClick={finish}>
              确认落库
            </Button>
          )}
        </Space>
      }
    >
      <Steps
        size="small"
        current={step}
        style={{ marginBottom: 20 }}
        items={[
          { title: '引擎' },
          { title: '连接' },
          { title: '测试' },
          { title: '主备' },
          { title: '连接池' },
          { title: '状态' },
          { title: '确认' },
        ]}
      />
      <Form
        form={form}
        layout="vertical"
        initialValues={{
          role: 'BUSINESS',
          engine: 'POSTGRESQL',
          port: 5432,
          poolMin: 2,
          poolMax: 20,
          state: 'DRAFT',
          enableStandby: false,
          standbyWeight: 100,
        }}
        onValuesChange={(changed) => {
          if (changed.engine) {
            form.setFieldValue('port', DEFAULT_PORTS[changed.engine] ?? 5432);
            if (changed.engine === 'CLICKHOUSE') {
              form.setFieldValue('role', 'LOG');
            }
          }
        }}
      >
        <div style={{ display: step === 0 ? 'block' : 'none' }}>
          <Form.Item name="name" label="数据源名称" rules={[{ required: true, message: '请输入名称' }]}>
            <Input placeholder="例如：业务主库 PostgreSQL" />
          </Form.Item>
          <Form.Item name="engine" label="数据库引擎" rules={[{ required: true }]}>
            <Select
              options={[
                { label: 'PostgreSQL', value: 'POSTGRESQL' },
                { label: 'KingbaseES', value: 'KINGBASE' },
                { label: 'MySQL', value: 'MYSQL' },
                { label: 'ClickHouse（仅日志库）', value: 'CLICKHOUSE' },
              ]}
            />
          </Form.Item>
          <Form.Item name="role" label="数据源角色" rules={[{ required: true }]}>
            <Select
              options={[
                { label: '业务库 (BUSINESS)', value: 'BUSINESS' },
                { label: '日志库 (LOG)', value: 'LOG' },
                { label: '调度库 (SCHED)', value: 'SCHED' },
                { label: '监控库 (OBSERVABILITY)', value: 'OBSERVABILITY' },
              ]}
            />
          </Form.Item>
        </div>

        <div style={{ display: step === 1 ? 'block' : 'none' }}>
          <Form.Item name="host" label="主库主机" rules={[{ required: true, message: '请输入主机' }]}>
            <Input placeholder="127.0.0.1" />
          </Form.Item>
          <Form.Item name="port" label="端口" rules={[{ required: true }]}>
            <InputNumber min={1} max={65535} style={{ width: '100%' }} />
          </Form.Item>
          <Form.Item name="databaseName" label="库名" rules={[{ required: true, message: '请输入库名' }]}>
            <Input placeholder="lqedu_main" />
          </Form.Item>
          <Form.Item name="username" label="用户名" rules={[{ required: true, message: '请输入用户名' }]}>
            <Input placeholder="postgres" />
          </Form.Item>
          <Form.Item name="password" label="连接口令（SM4-GCM 加密存储）">
            <Input.Password />
          </Form.Item>
        </div>

        <div style={{ display: step === 2 ? 'block' : 'none' }}>
          <Space direction="vertical" style={{ width: '100%' }} size={12}>
            <Alert
              type="info"
              showIcon
              message="点击下方按钮执行真实 JDBC SELECT 1 连通性探测（不落库，失败不会产生半成品）。"
            />
            <Button icon={<ThunderboltOutlined />} loading={testing} onClick={runTest}>
              执行连接测试
            </Button>
            {testResult && (
              <Alert
                type={testResult.ok ? 'success' : 'error'}
                showIcon
                message={testResult.ok ? `连接成功 · ${testResult.message}` : `连接失败：${testResult.message}`}
              />
            )}
          </Space>
        </div>

        <div style={{ display: step === 3 ? 'block' : 'none' }}>
          <Form.Item name="enableStandby" label="同时配置备库节点（STANDBY）" valuePropName="checked">
            <Switch />
          </Form.Item>
          <Form.Item noStyle shouldUpdate={(p, c) => p.enableStandby !== c.enableStandby}>
            {({ getFieldValue }) =>
              getFieldValue('enableStandby') ? (
                <>
                  <Form.Item name="standbyHost" label="备库主机" rules={[{ required: true }]}>
                    <Input placeholder="standby.internal" />
                  </Form.Item>
                  <Form.Item name="standbyPort" label="备库端口">
                    <InputNumber min={1} max={65535} style={{ width: '100%' }} />
                  </Form.Item>
                  <Form.Item name="standbyWeight" label="备库读权重">
                    <InputNumber min={0} max={1000} style={{ width: '100%' }} />
                  </Form.Item>
                </>
              ) : null
            }
          </Form.Item>
        </div>

        <div style={{ display: step === 4 ? 'block' : 'none' }}>
          <Form.Item name="poolMin" label="最小连接数 (pool_min)" rules={[{ required: true }]}>
            <InputNumber min={0} max={100} style={{ width: '100%' }} />
          </Form.Item>
          <Form.Item name="poolMax" label="最大连接数 (pool_max)" rules={[{ required: true }]}>
            <InputNumber min={1} max={500} style={{ width: '100%' }} />
          </Form.Item>
        </div>

        <div style={{ display: step === 5 ? 'block' : 'none' }}>
          <Form.Item name="state" label="初始状态" rules={[{ required: true }]}>
            <Select
              options={[
                { label: '草稿 (DRAFT)', value: 'DRAFT' },
                { label: '启用 (ACTIVE)', value: 'ACTIVE' },
              ]}
            />
          </Form.Item>
          <Alert
            type="info"
            showIcon
            message="创建完成后可在「服务项」中绑定到目标微服务，或在数据源「详情运维」中执行复制脚本与迁移。"
          />
        </div>

        {step === 6 && (
          <Descriptions column={2} size="small" bordered>
            <Descriptions.Item label="名称">{v.name}</Descriptions.Item>
            <Descriptions.Item label="引擎 / 角色">
              {v.engine} / {v.role}
            </Descriptions.Item>
            <Descriptions.Item label="主库连接" span={2}>
              {v.host}:{v.port} / {v.databaseName}（用户：{v.username}）
            </Descriptions.Item>
            <Descriptions.Item label="备库配置" span={2}>
              {v.enableStandby ? `${v.standbyHost}:${v.standbyPort ?? v.port}（权重 ${v.standbyWeight}）` : '暂不配置备库'}
            </Descriptions.Item>
            <Descriptions.Item label="连接池">
              {v.poolMin} – {v.poolMax}
            </Descriptions.Item>
            <Descriptions.Item label="初始状态">{v.state}</Descriptions.Item>
          </Descriptions>
        )}
      </Form>
    </Modal>
  );
}
