import { PlusOutlined } from '@ant-design/icons';
import {
  ModalForm,
  PageContainer,
  ProFormDigit,
  ProFormSelect,
  ProFormText,
  ProTable,
  type ActionType,
  type ProColumns,
} from '@ant-design/pro-components';
import { Badge, Button, Popconfirm, Space, Tag, Tooltip, message } from 'antd';
import { useRef, useState } from 'react';
import { formatLocalTime } from '@/utils/time';
import {
  createDatasource,
  deleteDatasource,
  listDatasources,
  testDatasource,
  updateDatasource,
  type DatasourceInput,
  type DatasourceRow,
} from '@/services/platform';

const stateColor: Record<string, string> = {
  ACTIVE: 'green',
  DRAFT: 'default',
  DISABLED: 'default',
  FAULT: 'red',
  MAINTENANCE: 'orange',
};

export default function Datasource() {
  const actionRef = useRef<ActionType>();
  const [open, setOpen] = useState(false);
  const [editing, setEditing] = useState<DatasourceRow>();

  const submit = async (values: DatasourceInput) => {
    if (editing) {
      await updateDatasource(editing.id, values);
      message.success('数据源已更新');
    } else {
      await createDatasource(values);
      message.success('数据源已新增');
    }
    setOpen(false);
    setEditing(undefined);
    actionRef.current?.reload();
    return true;
  };

  const columns: ProColumns<DatasourceRow>[] = [
    { title: '名称', dataIndex: 'name' },
    { title: '角色', dataIndex: 'role', width: 130 },
    { title: '引擎', dataIndex: 'engine', width: 120 },
    {
      title: '连接目标',
      width: 240,
      render: (_, row) =>
        row.host ? `${row.host}:${row.port ?? '—'} / ${row.database_name ?? '—'}` : '—',
    },
    {
      title: '状态',
      dataIndex: 'state',
      width: 110,
      render: (_, row) => <Tag color={stateColor[row.state]}>{row.state}</Tag>,
    },
    { title: '连接池', width: 100, render: (_, row) => `${row.pool_min}–${row.pool_max}` },
    {
      title: '最近探测',
      width: 190,
      render: (_, row) =>
        row.last_tested_at ? (
          <Tooltip title={row.last_test_note}>
            <Space size={4}>
              <Badge
                status={row.last_test_ok === 1 ? 'success' : 'error'}
                text={row.last_test_ok === 1 ? '通过' : '失败'}
              />
              <span style={{ fontSize: 12 }}>{formatLocalTime(row.last_tested_at)}</span>
            </Space>
          </Tooltip>
        ) : (
          '—'
        ),
    },
    {
      title: '操作',
      valueType: 'option',
      width: 220,
      render: (_, row) => [
        <a
          key="test"
          onClick={async () => {
            await testDatasource(row.id);
            message.success('已提交测试任务，见底部任务面板');
          }}
        >
          测试连接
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
          title="删除该数据源？"
          onConfirm={async () => {
            await deleteDatasource(row.id);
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
    <PageContainer title="数据源" subTitle="业务库登记与维护；连接口令加密存储，仅写不读">
      <ProTable<DatasourceRow>
        rowKey="id"
        actionRef={actionRef}
        search={false}
        options={false}
        request={async () => ({ data: await listDatasources(), success: true })}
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
            新增数据源
          </Button>,
        ]}
      />

      <ModalForm<DatasourceInput>
        title={editing ? '编辑数据源' : '新增数据源'}
        open={open}
        onOpenChange={(value) => {
          setOpen(value);
          if (!value) setEditing(undefined);
        }}
        initialValues={
          editing
            ? {
                name: editing.name,
                role: editing.role,
                engine: editing.engine,
                host: editing.host,
                port: editing.port,
                databaseName: editing.database_name,
                username: editing.username,
                defaultSchema: editing.default_schema,
                poolMin: editing.pool_min,
                poolMax: editing.pool_max,
                state: editing.state,
              }
            : { role: 'BUSINESS', engine: 'POSTGRESQL', state: 'DRAFT', poolMin: 2, poolMax: 20 }
        }
        width={960}
        modalProps={{ destroyOnHidden: true, className: 'lqedu-datasource-modal' }}
        onFinish={submit}
      >
        <div className="lqedu-datasource-form-grid">
          <div className="lqedu-field lqedu-field-span-2">
            <ProFormText name="name" label="名称" rules={[{ required: true }]} />
          </div>
          <div className="lqedu-field">
            <ProFormSelect
              name="role"
              label="角色"
              options={['BUSINESS', 'LOG', 'SCHED', 'OBSERVABILITY'].map((v) => ({ label: v, value: v }))}
            />
          </div>
          <div className="lqedu-field">
            <ProFormSelect
              name="engine"
              label="引擎"
              options={['POSTGRESQL', 'KINGBASE', 'MYSQL', 'CLICKHOUSE'].map((v) => ({ label: v, value: v }))}
            />
          </div>
          <div className="lqedu-field">
            <ProFormText name="host" label="主机" placeholder="127.0.0.1" />
          </div>
          <div className="lqedu-field">
            <ProFormDigit name="port" label="端口" min={1} max={65535} />
          </div>
          <div className="lqedu-field">
            <ProFormText name="databaseName" label="数据库" />
          </div>
          <div className="lqedu-field">
            <ProFormText name="defaultSchema" label="默认 Schema" />
          </div>
          <div className="lqedu-field">
            <ProFormText name="username" label="用户名" />
          </div>
          <div className="lqedu-field lqedu-field-span-2">
            <ProFormText.Password
              name="password"
              label="口令"
              placeholder={editing ? '留空则不修改' : '连接口令'}
            />
          </div>
          <div className="lqedu-field">
            <ProFormSelect
              name="state"
              label="状态"
              options={['DRAFT', 'ACTIVE', 'DISABLED', 'MAINTENANCE'].map((v) => ({ label: v, value: v }))}
            />
          </div>
          <div className="lqedu-field">
            <ProFormDigit name="poolMin" label="池下限" min={0} />
          </div>
          <div className="lqedu-field">
            <ProFormDigit name="poolMax" label="池上限" min={1} />
          </div>
        </div>
      </ModalForm>
    </PageContainer>
  );
}