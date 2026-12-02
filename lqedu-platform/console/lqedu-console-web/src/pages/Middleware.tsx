import InfraManager from '@/components/InfraManager';

export default function Middleware() {
  return (
    <InfraManager
      title="中间件"
      subTitle="Redis / RabbitMQ 接入；连接信息存于底座库，使用登记凭据做协议级探测"
      kinds={[
        { value: 'REDIS', label: 'Redis' },
        { value: 'RABBITMQ', label: 'RabbitMQ' },
      ]}
      addText="新增中间件"
      usernameLabel="用户名"
      secretLabel="口令 / 密钥"
      endpointPlaceholder="127.0.0.1:6379 或 127.0.0.1:5672"
      middlewareFields
    />
  );
}