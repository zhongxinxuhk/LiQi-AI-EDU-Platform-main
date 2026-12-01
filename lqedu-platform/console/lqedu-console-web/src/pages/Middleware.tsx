import { PageContainer, ProCard } from '@ant-design/pro-components';
import { Empty } from 'antd';

export default function Middleware() {
  return (
    <PageContainer title="中间件">
      <ProCard>
        <Empty description="中间件：接口与页面按 TD 后续里程碑接入" />
      </ProCard>
    </PageContainer>
  );
}
