import { PageContainer, ProCard } from '@ant-design/pro-components';
import { Empty } from 'antd';

export default function Compute() {
  return (
    <PageContainer title="算力节点">
      <ProCard>
        <Empty description="算力节点：接口与页面按 TD 后续里程碑接入" />
      </ProCard>
    </PageContainer>
  );
}
