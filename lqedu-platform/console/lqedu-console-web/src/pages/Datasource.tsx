import { PageContainer, ProTable } from '@ant-design/pro-components';
import { Tag } from 'antd';
import { fetchDatasources, type DatasourceRow } from '@/services/console';

const stateColor: Record<string, string> = {
  ACTIVE: 'green',
  DRAFT: 'default',
  DISABLED: 'default',
  FAULT: 'red',
  MAINTENANCE: 'orange',
};

export default function Datasource() {
  return (
    <PageContainer title="数据源">
      <ProTable<DatasourceRow>
        rowKey="id"
        search={false}
        options={false}
        pagination={false}
        request={async () => {
          try {
            const data = await fetchDatasources();
            return { data, success: true };
          } catch {
            return { data: [], success: false };
          }
        }}
        columns={[
          { title: '名称', dataIndex: 'name' },
          { title: '角色', dataIndex: 'role' },
          { title: '引擎', dataIndex: 'engine' },
          {
            title: '状态',
            dataIndex: 'state',
            render: (_, row) => <Tag color={stateColor[row.state]}>{row.state}</Tag>,
          },
          { title: '连接池', render: (_, row) => `${row.pool_min} – ${row.pool_max}` },
          { title: '最近探测', dataIndex: 'last_tested_at', render: (value) => value ?? '—' },
        ]}
      />
    </PageContainer>
  );
}