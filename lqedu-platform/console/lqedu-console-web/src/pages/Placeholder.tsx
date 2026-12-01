import { Card, Empty } from 'antd';

export default function Placeholder({ title }: { title: string }) {
  return (
    <Card title={title}>
      <Empty description={`${title}：接口与页面按 TD 后续里程碑接入`} />
    </Card>
  );
}
