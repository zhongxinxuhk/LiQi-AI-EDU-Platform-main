import { PlusOutlined, SafetyCertificateOutlined } from '@ant-design/icons';
import {
  ModalForm,
  PageContainer,
  ProFormSelect,
  ProFormSwitch,
  ProFormText,
  ProTable,
  type ActionType,
  type ProColumns,
} from '@ant-design/pro-components';
import { Button, Popconfirm, Tag, message } from 'antd';
import { useRef, useState } from 'react';
import {
  createIamChannel,
  deleteIamChannel,
  listIamChannels,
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

export default function IamChannels() {
  const actionRef = useRef<ActionType>();
  const [open, setOpen] = useState(false);
  const [editing, setEditing] = useState<IamChannelRow>();

  const submit = async (values: IamChannelInput) => {
    try {
      if (editing) {
        await updateIamChannel(editing.id, values);
        message.success('IAM 渠道已更新');
      } else {
        await createIamChannel(values);
        message.success('IAM 渠道已新增');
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

  const columns: ProColumns<IamChannelRow>[] = [
    {
      title: '渠道名称',
      dataIndex: 'name',
      render: (_, row) => (
        <span>
          <strong>{row.name}</strong>
          <div style={{ color: '#8c96a8', fontSize: 12 }}>
            {typeMeta[row.type]?.label ?? row.type} · {sceneMeta[row.scene] ?? row.scene}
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
      title: '服务地址 / 应用 ID',
      dataIndex: 'endpoint',
      ellipsis: true,
      render: (_, row) => (
        <span>
          <div>{row.endpoint || '—'}</div>
          <div style={{ color: '#8c96a8', fontSize: 12 }}>{row.client_id || '未填写应用 ID'}</div>
        </span>
      ),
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
      subTitle="接入飞书、企业微信、LDAP、OIDC、SAML 等身份渠道；凭据加密存储"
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
                endpoint: editing.endpoint,
                clientId: editing.client_id,
                enabled: editing.enabled === 1,
              }
            : { type: 'FEISHU', scene: 'LOGIN', enabled: true }
        }
        width={960}
        modalProps={{ destroyOnHidden: true, className: 'lqedu-resource-modal' }}
        onFinish={submit}
      >
        <div className="lqedu-form-grid">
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
          <div className="lqedu-field lqedu-field-span-2">
            <ProFormText
              name="endpoint"
              label="服务地址"
              placeholder="https://open.feishu.cn 或 ldap://10.0.0.10:389"
              rules={[{ required: true }]}
            />
          </div>
          <div className="lqedu-field">
            <ProFormText
              name="clientId"
              label="应用 ID / Client ID"
              placeholder="App ID 或 Bind DN"
              tooltip="LDAP 可填写 Bind DN"
            />
          </div>
          <div className="lqedu-field">
            <ProFormText.Password
              name="secret"
              label="应用密钥 / Secret"
              placeholder={editing ? '留空则不修改' : '应用密钥或绑定口令'}
            />
          </div>
          <div className="lqedu-field">
            <ProFormSwitch name="enabled" label="启用" />
          </div>
          <div className="lqedu-field lqedu-field-span-4">
            <div style={{ color: '#8c96a8', fontSize: 12, display: 'flex', gap: 6, alignItems: 'center' }}>
              <SafetyCertificateOutlined />
              IAM 凭据使用 SM4-GCM 加密存储；修改时留空密钥表示保留原值。
            </div>
          </div>
        </div>
      </ModalForm>
    </PageContainer>
  );
}