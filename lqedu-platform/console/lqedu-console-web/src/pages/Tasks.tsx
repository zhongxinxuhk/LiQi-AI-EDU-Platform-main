import { PageContainer, ProCard } from '@ant-design/pro-components';
import { Empty } from 'antd';

export default function Tasks() {
  return (
    <PageContainer title="任务中心">
      <ProCard>
        <Empty description="任务中心：接口与页面按 TD 后续里程碑接入" />
      </ProCard>
    </PageContainer>
  );
}
