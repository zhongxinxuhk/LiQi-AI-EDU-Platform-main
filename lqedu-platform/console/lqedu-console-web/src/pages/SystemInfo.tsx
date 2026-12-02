import {
  CheckCircleOutlined,
  CopyOutlined,
  InfoCircleOutlined,
  SafetyCertificateOutlined,
} from '@ant-design/icons';
import { PageContainer, ProCard } from '@ant-design/pro-components';
import { Alert, Button, Descriptions, Space, Tag, Typography, message } from 'antd';
import { useEffect, useState } from 'react';
import LicenseAttribution from '@/components/LicenseAttribution';
import { SYSTEM_INFO } from '@/constants/system';
import { fetchHealth, fetchPing, type HealthResponse, type PingResponse } from '@/services/console';

const healthColor = (status?: string) =>
  status === 'UP' ? 'green' : status === 'DOWN' ? 'red' : 'default';

export default function SystemInfo() {
  const [ping, setPing] = useState<PingResponse>();
  const [health, setHealth] = useState<HealthResponse>();
  const [error, setError] = useState<string>();
  const [origin, setOrigin] = useState('');
  const serviceName = ping?.service === 'lqedu-console-api' ? '控制台 API' : ping?.service ?? '控制台 API';

  useEffect(() => {
    setOrigin(window.location.origin);
    let active = true;
    Promise.all([fetchPing(), fetchHealth()])
      .then(([pingBody, healthBody]) => {
        if (!active) return;
        setPing(pingBody);
        setHealth(healthBody);
        setError(undefined);
      })
      .catch((exception) => {
        if (!active) return;
        setError((exception as Error).message);
      });
    return () => {
      active = false;
    };
  }, []);

  const copySummary = async () => {
    const lines = [
      `${SYSTEM_INFO.platformName}（${SYSTEM_INFO.consoleName}）`,
      `控制台版本：v${SYSTEM_INFO.consoleVersion}`,
      `底座服务：${serviceName}`,
      `底座版本：${ping?.version ?? '未连接'}`,
      `平台后端版本：${SYSTEM_INFO.backendVersion}`,
      `Java：${SYSTEM_INFO.javaVersion}`,
      `Spring Boot：${SYSTEM_INFO.springBootVersion}`,
      `控制台技术栈：${SYSTEM_INFO.frontendStack}`,
      `系统库：${ping?.storage ?? SYSTEM_INFO.database}`,
      `Schema 版本：${ping?.schema ?? '未连接'}`,
      `系统库表数：${ping?.tables ?? '未连接'}`,
      `健康状态：${health?.status ?? '未知'}`,
      `原始仓库：${SYSTEM_INFO.repoUrl}`,
      `许可证：${SYSTEM_INFO.licenseName}`,
      `开发者：${SYSTEM_INFO.developer}`,
      `版权人：${SYSTEM_INFO.copyright}`,
      `联系方式：${SYSTEM_INFO.contact}`,
    ];
    try {
      await navigator.clipboard.writeText(lines.join('\n'));
      message.success('系统信息已复制');
    } catch {
      message.error('复制失败，请检查浏览器剪贴板权限');
    }
  };

  return (
    <PageContainer
      className="lqedu-system-info-page"
      title="系统信息"
      subTitle="版本、运行状态、开源仓库与许可证"
      extra={
        <Button icon={<CopyOutlined />} onClick={copySummary}>
          复制信息
        </Button>
      }
    >
      {error && (
        <Alert
          style={{ marginBottom: 16 }}
          type="warning"
          showIcon
          message="底座运行信息暂不可达"
          description={`${error}。以下静态版本信息仍可查看；恢复后刷新页面即可读取底座版本与 Schema。`}
        />
      )}

      <ProCard className="lqedu-system-hero" bordered>
        <div className="lqedu-system-hero-main">
          <img className="lqedu-system-hero-logo" src="/logo.svg" alt="FORGE AI LAB" />
          <div className="lqedu-system-hero-content">
            <Space align="center" wrap size={10}>
              <Typography.Title level={3} className="lqedu-system-title">
                {SYSTEM_INFO.platformName}
              </Typography.Title>
              <Tag color="blue">v{SYSTEM_INFO.consoleVersion}</Tag>
              <Tag icon={<CheckCircleOutlined />} color="green">
                {health?.status === 'UP' ? '运行正常' : health?.status === 'DOWN' ? '异常' : '状态未知'}
              </Tag>
            </Space>
            <Typography.Paragraph type="secondary" className="lqedu-system-subtitle">
              {SYSTEM_INFO.consoleName}
            </Typography.Paragraph>
            <div className="lqedu-system-tags">
              <Tag icon={<SafetyCertificateOutlined />}>{SYSTEM_INFO.licenseShortName}</Tag>
              <Tag>Java {SYSTEM_INFO.javaVersion}</Tag>
              <Tag>Spring Boot {SYSTEM_INFO.springBootVersion}</Tag>
              <Tag>React 18</Tag>
            </div>
          </div>
        </div>
      </ProCard>

      <ProCard
        className="lqedu-system-card"
        title={
          <Space>
            <InfoCircleOutlined />
            <span>版本信息</span>
          </Space>
        }
        bordered
      >
        <Descriptions
          column={{ xs: 1, sm: 1, md: 2 }}
          size="small"
          bordered
          className="lqedu-system-descriptions"
        >
          <Descriptions.Item label="平台名称">{SYSTEM_INFO.platformName}</Descriptions.Item>
          <Descriptions.Item label="控制台版本">v{SYSTEM_INFO.consoleVersion}</Descriptions.Item>
          <Descriptions.Item label="底座服务">{serviceName}</Descriptions.Item>
          <Descriptions.Item label="底座版本">{ping?.version ?? '未连接'}</Descriptions.Item>
          <Descriptions.Item label="平台后端版本">{SYSTEM_INFO.backendVersion}</Descriptions.Item>
          <Descriptions.Item label="Java 运行时">{SYSTEM_INFO.javaVersion}</Descriptions.Item>
          <Descriptions.Item label="Spring Boot">{SYSTEM_INFO.springBootVersion}</Descriptions.Item>
          <Descriptions.Item label="控制台技术栈">{SYSTEM_INFO.frontendStack}</Descriptions.Item>
          <Descriptions.Item label="系统库">{ping?.storage ?? SYSTEM_INFO.database}</Descriptions.Item>
          <Descriptions.Item label="Schema 版本">{ping?.schema ?? '未连接'}</Descriptions.Item>
          <Descriptions.Item label="系统库表数">
            {ping?.tables === undefined ? '未连接' : `${ping.tables} 张`}
          </Descriptions.Item>
          <Descriptions.Item label="健康状态">
            <Tag color={healthColor(health?.status)}>{health?.status ?? '未知'}</Tag>
          </Descriptions.Item>
          <Descriptions.Item label="控制台地址" span={2}>
            <Typography.Text copyable>{origin || '—'}</Typography.Text>
          </Descriptions.Item>
        </Descriptions>
      </ProCard>

      <ProCard
        className="lqedu-system-card"
        title={
          <Space>
            <SafetyCertificateOutlined />
            <span>开源仓库与项目标识</span>
          </Space>
        }
        bordered
      >
        <LicenseAttribution variant="panel" />
      </ProCard>
    </PageContainer>
  );
}