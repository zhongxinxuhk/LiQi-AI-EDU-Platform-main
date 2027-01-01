import { PlusOutlined, ThunderboltOutlined } from '@ant-design/icons';
import {
  ModalForm,
  PageContainer,
  ProFormDependency,
  ProFormDigit,
  ProFormSelect,
  ProFormSwitch,
  ProFormText,
  ProTable,
  type ActionType,
  type ProColumns,
} from '@ant-design/pro-components';
import { Button, Popconfirm, Tag, message } from 'antd';
import { useRef, useState } from 'react';
import { formatLocalTime } from '@/utils/time';
import {
  createMiddleware,
  deleteMiddleware,
  listMiddleware,
  probeMiddleware,
  updateMiddleware,
  type MiddlewareInput,
  type MiddlewareRow,
} from '@/services/platform';

export const INFRA_KIND_LABELS: Record<string, string> = {
  REDIS: 'Redis',
  RABBITMQ: 'RabbitMQ',
  OPENSTACK: 'OpenStack',
  PVE: 'PVE',
  S3: 'AWS S3',
};

const stateMeta: Record<string, { text: string; color: string }> = {
  UP: { text: '在线', color: 'green' },
  DOWN: { text: '连接断开', color: 'red' },
  UNKNOWN: { text: '未探测', color: 'orange' },
};

const readMiddlewareParams = (
  raw?: string,
): { redisDb: number; rabbitVhost: string; rabbitManagementUrl: string } => {
  const fallback = { redisDb: 0, rabbitVhost: '/', rabbitManagementUrl: '' };
  if (!raw) {
    return fallback;
  }
  try {
    const parsed = JSON.parse(raw);
    const db = Number(parsed?.db);
    return {
      redisDb: Number.isInteger(db) && db >= 0 ? db : 0,
      rabbitVhost:
        typeof parsed?.vhost === 'string' && parsed.vhost.trim() ? parsed.vhost : '/',
      rabbitManagementUrl:
        typeof parsed?.managementUrl === 'string' ? parsed.managementUrl.trim() : '',
    };
  } catch {
    return fallback;
  }
};

const readComputeParams = (raw?: string): {
  project: string;
  domain: string;
  pveCluster: string;
} => {
  const fallback = { project: '', domain: 'Default', pveCluster: '' };
  if (!raw) {
    return fallback;
  }
  try {
    const parsed = JSON.parse(raw);
    return {
      project: typeof parsed?.project === 'string' ? parsed.project : '',
      domain:
        typeof parsed?.domain === 'string' && parsed.domain.trim() ? parsed.domain : 'Default',
      pveCluster:
        typeof parsed?.cluster === 'string'
          ? parsed.cluster
          : typeof parsed?.node === 'string'
            ? parsed.node
            : '',
    };
  } catch {
    return fallback;
  }
};

const readS3Params = (raw?: string): { bucket?: string; region?: string } => {
  const fallback = { bucket: '', region: 'us-east-1' };
  if (!raw) {
    return fallback;
  }
  try {
    const parsed = JSON.parse(raw);
    return {
      bucket: typeof parsed?.bucket === 'string' ? parsed.bucket : '',
      region: typeof parsed?.region === 'string' && parsed.region.trim() ? parsed.region : 'us-east-1',
    };
  } catch {
    return { bucket: raw, region: 'us-east-1' };
  }
};

export interface InfraKindOption {
  value: string;
  label: string;
}

interface InfraManagerProps {
  title: string;
  subTitle: string;
  kinds: InfraKindOption[];
  fixedKind?: string;
  addText: string;
  usernameLabel?: string;
  secretLabel?: string;
  endpointPlaceholder?: string;
  paramsLabel?: string;
  paramsPlaceholder?: string;
  s3Fields?: boolean;
  middlewareFields?: boolean;
  computeFields?: boolean;
  embedded?: boolean;
}

export default function InfraManager({
  title,
  subTitle,
  kinds,
  fixedKind,
  addText,
  usernameLabel = '用户名',
  secretLabel = '口令 / 密钥',
  endpointPlaceholder = '127.0.0.1:6379 或 https://example.com',
  paramsLabel = '扩展参数（JSON）',
  paramsPlaceholder,
  s3Fields = false,
  middlewareFields = false,
  computeFields = false,
  embedded = false,
}: InfraManagerProps) {
  const actionRef = useRef<ActionType>();
  const [open, setOpen] = useState(false);
  const [editing, setEditing] = useState<MiddlewareRow>();

  const submit = async (values: MiddlewareInput) => {
    const {
      bucket,
      region,
      redisDb,
      rabbitVhost,
      rabbitManagementUrl,
      project,
      domain,
      pveCluster,
      ...rest
    } = values;
    const kind = fixedKind ?? values.kind;
    const payload: MiddlewareInput = {
      ...rest,
      kind,
      ...(s3Fields
        ? {
            paramsJson: JSON.stringify({
              ...(bucket?.trim() ? { bucket: bucket.trim() } : {}),
              ...(region?.trim() ? { region: region.trim() } : {}),
            }),
          }
        : middlewareFields
          ? {
              paramsJson: JSON.stringify(
                kind === 'RABBITMQ'
                  ? {
                      vhost: rabbitVhost?.trim() || '/',
                      ...(rabbitManagementUrl?.trim()
                        ? { managementUrl: rabbitManagementUrl.trim() }
                        : {}),
                    }
                  : { db: Number.isInteger(Number(redisDb)) ? Number(redisDb) : 0 },
              ),
            }
          : computeFields
            ? {
                paramsJson: JSON.stringify(
                  kind === 'PVE'
                    ? { ...(pveCluster?.trim() ? { cluster: pveCluster.trim() } : {}) }
                    : {
                        ...(project?.trim() ? { project: project.trim() } : {}),
                        ...(domain?.trim() ? { domain: domain.trim() } : {}),
                      },
                ),
              }
            : {}),
    };
    const action = editing ? '更新' : '新增';
    const saved = editing
      ? await updateMiddleware(editing.id, payload)
      : await createMiddleware(payload);
    setOpen(false);
    setEditing(undefined);
    try {
      const result = await probeMiddleware(saved.id);
      message[result.ok ? 'success' : 'warning'](
        `资源已${action}，${result.ok ? '连接正常' : `连接失败：${result.note}`}`,
      );
    } catch (error) {
      message.warning(`资源已${action}，自动探测失败：${(error as Error).message}`);
    }
    actionRef.current?.reload();
    return true;
  };

  const columns: ProColumns<MiddlewareRow>[] = [
    {
      title: '名称',
      dataIndex: 'name',
      render: (_, row) => (
        <span>
          <strong>{row.name}</strong>
          <div style={{ color: '#8c96a8', fontSize: 12 }}>{INFRA_KIND_LABELS[row.kind] ?? row.kind}</div>
        </span>
      ),
    },
    {
      title: '类型',
      dataIndex: 'kind',
      width: 120,
      render: (_, row) => <Tag>{INFRA_KIND_LABELS[row.kind] ?? row.kind}</Tag>,
    },
    { title: '地址', dataIndex: 'endpoint', copyable: true, ellipsis: true },
    {
      title: usernameLabel,
      dataIndex: 'username',
      width: 150,
      render: (value) => (value ? String(value) : '—'),
    },
    {
      title: '状态',
      dataIndex: 'state',
      width: 100,
      render: (_, row) => {
        const meta = stateMeta[row.state] ?? { text: row.state, color: 'default' };
        return <Tag color={meta.color}>{meta.text}</Tag>;
      },
    },
    { title: '最近探测', dataIndex: 'last_checked_at', width: 170, render: (value) => formatLocalTime(value as string) },
    {
      title: '备注',
      dataIndex: 'last_note',
      ellipsis: true,
      render: (value) => value ?? '—',
    },
    {
      title: '操作',
      valueType: 'option',
      width: 180,
      render: (_, row) => [
        <a
          key="probe"
          onClick={async () => {
            const result = await probeMiddleware(row.id);
            message[result.ok ? 'success' : 'error'](result.note);
            actionRef.current?.reload();
          }}
        >
          <ThunderboltOutlined /> 探测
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
          title="删除该资源？"
          onConfirm={async () => {
            await deleteMiddleware(row.id);
            message.success('已删除');
            actionRef.current?.reload();
          }}
        >
          <a style={{ color: '#cf1322' }}>删除</a>
        </Popconfirm>,
      ],
    },
  ];

  const addButton = (
    <Button
      key="add"
      type="primary"
      icon={<PlusOutlined />}
      onClick={() => {
        setEditing(undefined);
        setOpen(true);
      }}
    >
      {addText}
    </Button>
  );

  const content = (
    <>
      <ProTable<MiddlewareRow>
        rowKey="id"
        actionRef={actionRef}
        search={false}
        options={false}
        pagination={false}
        request={async () => {
          const data = (await listMiddleware()).filter((row) =>
            kinds.some((kind) => kind.value === row.kind),
          );
          return { data, success: true };
        }}
        columns={columns}
        toolBarRender={embedded ? () => [addButton] : false}
      />

      <ModalForm<MiddlewareInput>
        title={editing ? `编辑${title}` : addText}
        open={open}
        onOpenChange={(value) => {
          setOpen(value);
          if (!value) setEditing(undefined);
        }}
        initialValues={
          editing
            ? {
                name: editing.name,
                kind: editing.kind,
                endpoint: editing.endpoint,
                username: editing.username,
                enabled: editing.enabled === 1,
                ...(s3Fields
                  ? readS3Params(editing.params_json)
                  : middlewareFields
                    ? readMiddlewareParams(editing.params_json)
                    : computeFields
                      ? readComputeParams(editing.params_json)
                      : { paramsJson: editing.params_json }),
              }
            : {
                kind: fixedKind ?? kinds[0]?.value,
                enabled: true,
                ...(s3Fields ? { region: 'us-east-1' } : {}),
                ...(middlewareFields ? { redisDb: 0, rabbitVhost: '/' } : {}),
                ...(computeFields ? { domain: 'Default' } : {}),
              }
        }
        width={960}
        modalProps={{ destroyOnHidden: true, className: 'lqedu-resource-modal' }}
        onFinish={submit}
      >
        <div className="lqedu-form-grid">
          <div className="lqedu-field lqedu-field-span-2">
            <ProFormText name="name" label="名称" rules={[{ required: true }]} />
          </div>
          {s3Fields ? (
            <>
              <div className="lqedu-field">
                <ProFormText
                  name="bucket"
                  label="存储桶名称"
                  placeholder="例如：lqedu-artifacts"
                />
              </div>
              <div className="lqedu-field">
                <ProFormText name="region" label="区域" placeholder="例如：us-east-1" />
              </div>
              <div className="lqedu-field lqedu-field-span-2">
                <ProFormText
                  name="endpoint"
                  label="地址"
                  placeholder={endpointPlaceholder}
                  rules={[{ required: true }]}
                />
              </div>
              <div className="lqedu-field">
                <ProFormText name="username" label={usernameLabel} />
              </div>
              <div className="lqedu-field">
                <ProFormText.Password
                  name="secret"
                  label={secretLabel}
                  placeholder={editing ? '留空则不修改' : '连接凭据'}
                />
              </div>
              <div className="lqedu-field">
                <ProFormSwitch name="enabled" label="启用" />
              </div>
            </>
          ) : middlewareFields ? (
            <>
              {fixedKind ? null : (
                <div className="lqedu-field">
                  <ProFormSelect
                    name="kind"
                    label="类型"
                    options={kinds}
                    rules={[{ required: true }]}
                  />
                </div>
              )}
              <div className="lqedu-field">
                <ProFormSwitch name="enabled" label="启用" />
              </div>
              <div className="lqedu-field lqedu-field-span-2">
                <ProFormText
                  name="endpoint"
                  label="地址"
                  placeholder={endpointPlaceholder}
                  rules={[{ required: true }]}
                />
              </div>
              <div className="lqedu-field">
                <ProFormText name="username" label={usernameLabel} />
              </div>
              <div className="lqedu-field">
                <ProFormText.Password
                  name="secret"
                  label={secretLabel}
                  placeholder={editing ? '留空则不修改' : '连接凭据'}
                />
              </div>
              <ProFormDependency name={['kind']}>
                {({ kind }) =>
                  kind === 'RABBITMQ' ? (
                    <>
                      <div className="lqedu-field">
                        <ProFormText
                          name="rabbitVhost"
                          label="Vhost"
                          placeholder="/"
                          tooltip="RabbitMQ 虚拟主机，默认 /"
                        />
                      </div>
                      <div className="lqedu-field">
                        <ProFormText
                          name="rabbitManagementUrl"
                          label="管理 API 地址"
                          placeholder="http://127.0.0.1:15672"
                          tooltip="可选，用于性能指标采集；留空自动按地址主机派生 :15672"
                        />
                      </div>
                    </>
                  ) : (
                    <div className="lqedu-field lqedu-field-span-2">
                      <ProFormDigit
                        name="redisDb"
                        label="库号"
                        min={0}
                        max={15}
                        fieldProps={{ precision: 0 }}
                        tooltip="Redis 数据库编号，默认 0"
                      />
                    </div>
                  )
                }
              </ProFormDependency>
            </>
          ) : computeFields ? (
            <>
              {fixedKind ? null : (
                <div className="lqedu-field">
                  <ProFormSelect
                    name="kind"
                    label="类型"
                    options={kinds}
                    rules={[{ required: true }]}
                  />
                </div>
              )}
              <div className="lqedu-field">
                <ProFormSwitch name="enabled" label="启用" />
              </div>
              <div className="lqedu-field lqedu-field-span-2">
                <ProFormText
                  name="endpoint"
                  label="地址"
                  placeholder={endpointPlaceholder}
                  rules={[{ required: true }]}
                />
              </div>
              <div className="lqedu-field">
                <ProFormText name="username" label={usernameLabel} />
              </div>
              <div className="lqedu-field">
                <ProFormText.Password
                  name="secret"
                  label={secretLabel}
                  placeholder={editing ? '留空则不修改' : '连接凭据'}
                />
              </div>
              <ProFormDependency name={['kind']}>
                {({ kind }) =>
                  kind === 'PVE' ? (
                    <div className="lqedu-field lqedu-field-span-2">
                      <ProFormText
                        name="pveCluster"
                        label="节点/集群"
                        placeholder="例如：pve-node-1 或 lab-cluster"
                        tooltip="PVE 节点名或集群名，用于资源归属"
                      />
                    </div>
                  ) : (
                    <>
                      <div className="lqedu-field lqedu-field-span-2">
                        <ProFormText
                          name="project"
                          label="项目名"
                          placeholder="例如：demo"
                          tooltip="Keystone 项目名，用于限定凭据作用域"
                        />
                      </div>
                      <div className="lqedu-field lqedu-field-span-2">
                        <ProFormText
                          name="domain"
                          label="域名"
                          placeholder="Default"
                          tooltip="Keystone 用户所属域名"
                        />
                      </div>
                    </>
                  )
                }
              </ProFormDependency>
            </>
          ) : (
            <>
              {fixedKind ? null : (
                <div className="lqedu-field">
                  <ProFormSelect
                    name="kind"
                    label="类型"
                    options={kinds}
                    rules={[{ required: true }]}
                  />
                </div>
              )}
              <div className="lqedu-field">
                <ProFormSwitch name="enabled" label="启用" />
              </div>
              <div className="lqedu-field lqedu-field-span-2">
                <ProFormText
                  name="endpoint"
                  label="地址"
                  placeholder={endpointPlaceholder}
                  rules={[{ required: true }]}
                />
              </div>
              <div className="lqedu-field">
                <ProFormText name="username" label={usernameLabel} />
              </div>
              <div className="lqedu-field">
                <ProFormText.Password
                  name="secret"
                  label={secretLabel}
                  placeholder={editing ? '留空则不修改' : '连接凭据'}
                />
              </div>
              <div className="lqedu-field lqedu-field-span-4">
                <ProFormText name="paramsJson" label={paramsLabel} placeholder={paramsPlaceholder} />
              </div>
            </>
          )}
        </div>
      </ModalForm>
    </>
  );

  if (embedded) {
    return content;
  }

  return (
    <PageContainer title={title} subTitle={subTitle} extra={[addButton]}>
      {content}
    </PageContainer>
  );
}