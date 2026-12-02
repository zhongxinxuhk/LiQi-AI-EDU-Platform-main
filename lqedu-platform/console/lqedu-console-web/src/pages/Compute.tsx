import InfraManager from '@/components/InfraManager';

export default function Compute() {
  return (
    <InfraManager
      title="算力节点"
      subTitle="OpenStack / PVE 计算资源统一接入；连接信息存于底座库，探测为协议级凭据校验"
      kinds={[
        { value: 'OPENSTACK', label: 'OpenStack' },
        { value: 'PVE', label: 'PVE' },
      ]}
      addText="新增算力资源"
      usernameLabel="用户名 / Token ID"
      secretLabel="口令 / Token Secret"
      endpointPlaceholder="https://openstack.example.com 或 https://pve.example.com:8006"
      paramsLabel="项目 / 集群参数（JSON）"
      paramsPlaceholder='{"project":"demo","domain":"Default","cluster":"lab"}'
    />
  );
}