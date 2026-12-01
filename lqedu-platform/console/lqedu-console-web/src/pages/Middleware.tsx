import { PlusOutlined, ThunderboltOutlined } from '@ant-design/icons';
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
import { Badge, Button, Popconfirm, Tag, message } from 'antd';
import { useRef, useState } from 'react';
import {
  createMiddleware,
  deleteMiddleware,
  listMiddleware,
  probeMiddleware,
  updateMiddleware,
  type MiddlewareInput,
  type MiddlewareRow,
} from '@/services/platform';

export default function Middleware() {
  const actionRef = useRef<ActionType>();
  const [open, setOpen] = useState(false);
  const [editing, setEditing] = useState<MiddlewareRow>();

  const submit = async (values: MiddlewareInput) => {
    if (editing) {
      await updateMiddleware(editing.id, values);
      message.success('中间件已更新');
    } else {
      await createMiddleware(values);
      message.success('中间件已新增');
    }
    setOpen(false);
    setEditing(undefined);
    actionRef.current?.reload();
    return true;
  };

  const columns: ProColumns<MiddlewareRow>[] = [
    { title: '名称', dataIndex: 'name' },
    { title: '类型', dataIndex: 'kind', width: 120, render: (_, row) => <Tag>{row.kind}</Tag> },
    { title: '地址', dataIndex: 'endpoint', copyable: true, ellipsis: true },
    { title: '用户名', dataIndex: 'username', width: 130, render: (v) => v ?? '—' },
    {
      title: '状态',
      dataIndex: 'state',
      width: 110,
      render: (_, row) => (
        <Badge
          status={row.state === 'UP' ? 'success' : row.state === 'DOWN' ? 'error' : 'default'}
          text={row.state === 'UP' ? '在线' : row.state === 'DOWN' ? '离线' : '未探测'}
        />
      ),
    },
    { title: '最近探测', dataIndex: 'last_checked_at', width: 170, render: (v) => v ?? '—' },
    { title: '备注', dataIndex: 'last_note', ellipsis: true, render: (v) => v ?? '—' },
    {
      title: '操作',
      valueType: 'option',
      width: 190,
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
          title="删除该中间件？"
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

  return (
    <PageContainer title="中间件" subTitle="连接信息存于底座库，不写入环境变量；探测为真实 TCP 连通性">
      <ProTable<MiddlewareRow>
        rowKey="id"
        actionRef={actionRef}
        search={false}
        options={false}
        request={async () => ({ data: await listMiddleware(), success: true })}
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
            新增中间件
          </Button>,
        ]}
      />

      <ModalForm<MiddlewareInput>
        title={editing ? '编辑中间件' : '新增中间件'}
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
                paramsJson: editing.params_json,
                enabled: editing.enabled === 1,
              }
            : { kind: 'REDIS', enabled: true }
        }
        modalProps={{ destroyOnHidden: true }}
        onFinish={submit}
      >
        <ProFormText name="name" label="名称" rules={[{ required: true }]} />
        <ProFormSelect
          name="kind"
          label="类型"
          options={['REDIS', 'RABBITMQ', 'S3', 'OPENSTACK', 'PVE'].map((v) => ({ label: v, value: v }))}
        />
        <ProFormText
          name="endpoint"
          label="地址"
          placeholder="127.0.0.1:6379 或 https://s3.example.com"
          rules={[{ required: true }]}
        />
        <ProFormText name="username" label="用户名" />
        <ProFormText.Password
          name="secret"
          label="口令 / 密钥"
          placeholder={editing ? '留空则不修改' : '连接凭据'}
        />
        <ProFormText name="paramsJson" label="扩展参数（JSON）" />
        <ProFormSwitch name="enabled" label="启用" />
      </ModalForm>
    </PageContainer>
  );
}