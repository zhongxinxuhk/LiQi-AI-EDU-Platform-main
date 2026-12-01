import { PageContainer, ProCard } from '@ant-design/pro-components';
import { Empty } from 'antd';

export default function Datasource() {
  return (
    <PageContainer title="数据源">
      <ProCard>
        <Empty description="数据源：接口与页面按 TD 后续里程碑接入" />
      </ProCard>
    </PageContainer>
  );
}
