import InfraManager from '@/components/InfraManager';

export default function Storage() {
  return (
    <InfraManager
      title="对象存储"
      subTitle="AWS S3 等对象存储独立接入；Access Key / Secret Key 加密存于底座库"
      kinds={[{ value: 'S3', label: 'AWS S3' }]}
      fixedKind="S3"
      addText="新增对象存储"
      usernameLabel="Access Key"
      secretLabel="Secret Key"
      endpointPlaceholder="https://s3.amazonaws.com 或 https://s3.example.com"
      paramsLabel="Bucket / Region（JSON）"
      paramsPlaceholder='{"bucket":"lqedu","region":"ap-east-1"}'
    />
  );
}