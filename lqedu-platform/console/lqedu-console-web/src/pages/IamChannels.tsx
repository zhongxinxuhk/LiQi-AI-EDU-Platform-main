import { PlusOutlined, SafetyCertificateOutlined, SyncOutlined } from '@ant-design/icons';
import {
  ModalForm,
  PageContainer,
  ProFormDependency,
  ProFormSelect,
  ProFormSwitch,
  ProFormText,
  ProTable,
  type ActionType,
  type ProColumns,
} from '@ant-design/pro-components';
import { Button, Popconfirm, Tag, Tooltip, message } from 'antd';
import { useRef, useState } from 'react';
import {
  createIamChannel,
  deleteIamChannel,
  listIamChannels,
  syncFeishuApps,
  updateIamChannel,
  type IamChannelInput,
  type IamChannelRow,
} from '@/services/platform';
import { formatLocalTime } from '@/utils/time';

const typeMeta: Record<string, { label: string; color: string }> = {
  FEISHU: { label: '飞书', color: 'blue' },
  WECOM: { label: '企业微信', color: 'green' },
  LDAP: { label: 'LDAP', color: 'purple' },
  OIDC: { label: 'OIDC', color: 'cyan' },
  SAML: { label: 'SAML', color: 'geekblue' },
};

const sceneMeta: Record<string, string> = {
  LOGIN: '登录认证',
  SYNC: '组织同步',
  GENERAL: '通用',
};

const stateMeta: Record<string, { text: string; color: string }> = {
  READY: { text: '已配置', color: 'green' },
  UNKNOWN: { text: '待完善', color: 'orange' },
  DISABLED: { text: '已停用', color: 'default' },
};

const syncMeta: Record<string, { text: string; color: string }> = {
  SYNCED: { text: '已同步 IAM', color: 'green' },
  PENDING: { text: '待同步', color: 'orange' },
  FAILED: { text: '同步失败', color: 'red' },
};

export default function IamChannels() {
  const actionRef = useRef<ActionType>();
  const [open, setOpen] = useState(false);
  const [editing, setEditing] = useState<IamChannelRow>();
  const [syncing, setSyncing] = useState(false);

  const submit = async (values: IamChannelInput) => {
    try {
      const saved = editing
        ? await updateIamChannel(editing.id, values)
        : await createIamChannel(values);
      if (saved.type === 'FEISHU' && saved.sync_state === 'FAILED') {
        message.warning(saved.sync_note || '配置已保存，但同步 IAM 失败，请重试。');
      } else {
        message.success(editing ? 'IAM 渠道已更新' : 'IAM 渠道已新增');
      }
    } catch (error) {
      message.error((error as Error).message);
      return false;
    }
    setOpen(false);
    setEditing(undefined);
    actionRef.current?.reload();
    return true;
  };

  const syncFeishu = async () => {
    setSyncing(true);
    try {
      const result = await syncFeishuApps();
      if (result.synced) {
        message.success(result.message);
      } else {
        message.warning(result.message);
      }
      actionRef.current?.reload();
    } catch (error) {
      message.error((error as Error).message);
    } finally {
      setSyncing(false);
    }
  };

  const columns: ProColumns<IamChannelRow>[] = [
    {
      title: '组织 / 渠道',
      dataIndex: 'organization',
      render: (_, row) => (
        <span>
          <strong>{row.organization || row.name}</strong>
          <div style={{ color: '#8c96a8', fontSize: 12 }}>
            {row.name} · {typeMeta[row.type]?.label ?? row.type} · {sceneMeta[row.scene] ?? row.scene}
          </div>
        </span>
      ),
    },
    {
      title: '类型',
      dataIndex: 'type',
      width: 110,
      render: (_, row) => <Tag color={typeMeta[row.type]?.color}>{typeMeta[row.type]?.label ?? row.type}</Tag>,
    },
    {
      title: '服务地址 / App ID',
      dataIndex: 'endpoint',
      ellipsis: true,
      render: (_, row) => {
        if (row.type === 'FEISHU') {
          return <span>{row.client_id ? `App ID：${row.client_id}` : '未填写 App ID'}</span>;
        }
        return (
          <span>
            <div>{row.endpoint || '—'}</div>
            <div style={{ color: '#8c96a8', fontSize: 12 }}>
              {row.client_id ? `应用 ID：${row.client_id}` : '未填写应用 ID'}
            </div>
          </span>
        );
      },
    },
    {
      title: 'IAM 同步',
      dataIndex: 'sync_state',
      width: 130,
      render: (_, row) => {
        if (row.type !== 'FEISHU') return '—';
        const meta = syncMeta[row.sync_state ?? 'PENDING'] ?? syncMeta.PENDING;
        const tag = <Tag color={meta.color}>{meta.text}</Tag>;
        return row.sync_note ? <Tooltip title={row.sync_note}>{tag}</Tooltip> : tag;
      },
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
    {
      title: '更新时间',
      dataIndex: 'updated_at',
      width: 170,
      render: (value) => formatLocalTime(value as string),
    },
    {
      title: '操作',
      valueType: 'option',
      width: 120,
      render: (_, row) => [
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
          title="删除该 IAM 渠道？"
          onConfirm={async () => {
            await deleteIamChannel(row.id);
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
      title="IAM 渠道"
      subTitle="按组织登记多个飞书应用；保存后自动同步 IAM，凭据加密存储"
    >
      <ProTable<IamChannelRow>
        rowKey="id"
        actionRef={actionRef}
        search={false}
        options={false}
        pagination={false}
        request={async () => ({ data: await listIamChannels(), success: true })}
        columns={columns}
        toolBarRender={() => [
          <Button
            key="sync"
            icon={<SyncOutlined spin={syncing} />}
            loading={syncing}
            onClick={() => void syncFeishu()}
          >
            同步飞书应用
          </Button>,
          <Button
            key="add"
            type="primary"
            icon={<PlusOutlined />}
            onClick={() => {
              setEditing(undefined);
              setOpen(true);
            }}
          >
            新增 IAM 渠道
          </Button>,
        ]}
      />

      <ModalForm<IamChannelInput>
        title={editing ? '编辑 IAM 渠道' : '新增 IAM 渠道'}
        open={open}
        onOpenChange={(value) => {
          setOpen(value);
          if (!value) setEditing(undefined);
        }}
        initialValues={
          editing
            ? {
                name: editing.name,
                type: editing.type,
                scene: editing.scene,
                organization: editing.organization,
                endpoint: editing.endpoint,
                clientId: editing.client_id,
                enabled: editing.enabled === 1,
              }
            : {
                type: 'FEISHU',
                scene: 'LOGIN',
                endpoint: 'https://open.feishu.cn',
                enabled: true,
              }
        }
        width={960}
        modalProps={{ destroyOnHidden: true, className: 'lqedu-resource-modal' }}
        onFinish={submit}
      >
        <div className="lqedu-form-grid">
          <div className="lqedu-field lqedu-field-span-2">
            <ProFormText
              name="organization"
              label="所属组织"
              placeholder="如：湖南大学"
              tooltip="同一组织可以登记多个飞书应用；留空时使用渠道名称"
            />
          </div>
          <div className="lqedu-field lqedu-field-span-2">
            <ProFormText name="name" label="渠道名称" rules={[{ required: true }]} />
          </div>
          <div className="lqedu-field">
            <ProFormSelect
              name="type"
              label="类型"
              options={Object.entries(typeMeta).map(([value, meta]) => ({ value, label: meta.label }))}
              rules={[{ required: true }]}
            />
          </div>
          <div className="lqedu-field">
            <ProFormSelect
              name="scene"
              label="应用场景"
              options={Object.entries(sceneMeta).map(([value, label]) => ({ value, label }))}
              rules={[{ required: true }]}
            />
          </div>
          <ProFormDependency name={['type']}>
            {({ type }) => (
              <>
                {type !== 'FEISHU' && (
                  <div className="lqedu-field lqedu-field-span-2">
                    <ProFormText
                      name="endpoint"
                      label="服务地址"
                      placeholder="ldap://10.0.0.10:389 或 https://idp.example.com"
                      rules={[{ required: true }]}
                    />
                  </div>
                )}
                <div className="lqedu-field">
                  <ProFormText
                    name="clientId"
                    label={type === 'FEISHU' ? 'App ID' : '应用 ID / Client ID'}
                    placeholder={type === 'FEISHU' ? 'cli_xxxxxx' : 'App ID 或 Bind DN'}
                    tooltip="LDAP 可填写 Bind DN"
                    rules={type === 'FEISHU' ? [{ required: true, message: '请输入 App ID' }] : []}
                  />
                </div>
                <div className="lqedu-field">
                  <ProFormText.Password
                    name="secret"
                    label={type === 'FEISHU' ? 'App Secret' : '应用密钥 / Secret'}
                    placeholder={editing ? '留空则不修改' : type === 'FEISHU' ? '请输入 App Secret' : '应用密钥或绑定口令'}
                    rules={type === 'FEISHU' && !editing ? [{ required: true, message: '请输入 App Secret' }] : []}
                  />
                </div>
              </>
            )}
          </ProFormDependency>
          <div className="lqedu-field">
            <ProFormSwitch name="enabled" label="启用" />
          </div>
          <div className="lqedu-field lqedu-field-span-4">
            <div style={{ color: '#8c96a8', fontSize: 12, display: 'flex', gap: 6, alignItems: 'center' }}>
              <SafetyCertificateOutlined />
              飞书只需要 App ID / App Secret；回调地址统一使用教学平台登录回调。密钥 SM4-GCM 加密，修改留空保留原值。
            </div>
          </div>
        </div>
      </ModalForm>
    </PageContainer>
  );
}
