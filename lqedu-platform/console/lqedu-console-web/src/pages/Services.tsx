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
  createService,
  deleteService,
  listServices,
  probeService,
  updateService,
  type ServiceInput,
  type ServiceRow,
} from '@/services/platform';

const protocolColor: Record<string, string> = {
  HTTP: 'blue',
  HTTPS: 'geekblue',
  WS: 'purple',
  WSS: 'magenta',
};

export default function Services() {
  const actionRef = useRef<ActionType>();
  const [open, setOpen] = useState(false);
  const [editing, setEditing] = useState<ServiceRow>();

  const submit = async (values: ServiceInput) => {
    if (editing) {
      await updateService(editing.id, values);
      message.success('服务已更新');
    } else {
      await createService(values);
      message.success('服务已新增');
    }
    setOpen(false);
    setEditing(undefined);
    actionRef.current?.reload();
    return true;
  };

  const columns: ProColumns<ServiceRow>[] = [
    { title: '服务名称', dataIndex: 'name' },
    {
      title: '服务地址',
      dataIndex: 'endpoint',
      copyable: true,
      ellipsis: true,
    },
    {
      title: '协议',
      dataIndex: 'protocol',
      width: 90,
      render: (_, row) => <Tag color={protocolColor[row.protocol]}>{row.protocol}</Tag>,
    },
    { title: '健康路径', dataIndex: 'health_path', width: 150 },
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
    {
      title: '操作',
      valueType: 'option',
      width: 190,
      render: (_, row) => [
        <a
          key="probe"
          onClick={async () => {
            await probeService(row.id);
            message.success('已提交探测任务，见底部任务面板');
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
          title="删除该服务？"
          onConfirm={async () => {
            await deleteService(row.id);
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
    <PageContainer title="服务项" subTitle="注册服务地址与通信协议，点击探测生成真实任务">
      <ProTable<ServiceRow>
        rowKey="id"
        actionRef={actionRef}
        search={false}
        options={false}
        request={async () => ({ data: await listServices(), success: true })}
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
            新增服务
          </Button>,
        ]}
      />

      <ModalForm<ServiceInput>
        title={editing ? '编辑服务' : '新增服务'}
        open={open}
        onOpenChange={(value) => {
          setOpen(value);
          if (!value) setEditing(undefined);
        }}
        initialValues={
          editing
            ? {
                name: editing.name,
                endpoint: editing.endpoint,
                protocol: editing.protocol,
                healthPath: editing.health_path,
                description: editing.description,
                enabled: editing.enabled === 1,
              }
            : { protocol: 'HTTP', healthPath: '/api/v1/ping', enabled: true }
        }
        modalProps={{ destroyOnHidden: true }}
        onFinish={submit}
      >
        <ProFormText
          name="name"
          label="服务名称"
          rules={[{ required: true, message: '请输入服务名称' }]}
        />
        <ProFormText
          name="endpoint"
          label="服务地址"
          placeholder="http://127.0.0.1:8000 或 ws://127.0.0.1:9000"
          rules={[{ required: true, message: '请输入服务地址' }]}
        />
        <ProFormSelect
          name="protocol"
          label="通信协议"
          options={['HTTP', 'HTTPS', 'WS', 'WSS'].map((value) => ({ label: value, value }))}
        />
        <ProFormText
          name="healthPath"
          label="健康检查路径"
          placeholder="/api/v1/ping"
        />
        <ProFormText name="description" label="说明" />
        <ProFormSwitch name="enabled" label="启用" />
      </ModalForm>
    </PageContainer>
  );
}