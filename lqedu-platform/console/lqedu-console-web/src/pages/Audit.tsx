import { PageContainer, ProCard } from '@ant-design/pro-components';
import { Empty } from 'antd';

export default function Audit() {
  return (
    <PageContainer title="审计与密钥">
      <ProCard>
        <Empty description="审计与密钥：接口与页面按 TD 后续里程碑接入" />
      </ProCard>
    </PageContainer>
  );
}
