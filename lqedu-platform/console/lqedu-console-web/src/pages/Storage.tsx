import {
  CloudUploadOutlined,
  DeleteOutlined,
  LinkOutlined,
  ReloadOutlined,
  SearchOutlined,
} from '@ant-design/icons';
import { PageContainer } from '@ant-design/pro-components';
import {
  Alert,
  Button,
  Card,
  Input,
  InputNumber,
  Modal,
  Popconfirm,
  Select,
  Space,
  Table,
  Tabs,
  Tag,
  Typography,
  Upload,
  message,
} from 'antd';
import { useCallback, useEffect, useState } from 'react';
import InfraManager from '@/components/InfraManager';
import {
  deleteStorageObject,
  listMiddleware,
  listStorageObjects,
  presignStorageObject,
  uploadStorageObject,
  type MiddlewareRow,
  type StorageObjectRow,
} from '@/services/platform';
import { formatLocalTime } from '@/utils/time';

function formatBytes(bytes: number) {
  if (!bytes) return '0 B';
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / 1024 / 1024).toFixed(2)} MB`;
}

/**
 * 对象存储接入（UI-10a）+ 实验模板对象浏览、上传与预签名下载（ACR-13）。
 */
export default function Storage() {
  const [s3List, setS3List] = useState<MiddlewareRow[]>([]);
  const [selectedInfraId, setSelectedInfraId] = useState<string>();
  const [prefix, setPrefix] = useState('templates/');
  const [bucket, setBucket] = useState<string>();
  const [objects, setObjects] = useState<StorageObjectRow[]>([]);
  const [loadingObjects, setLoadingObjects] = useState(false);

  const [labId, setLabId] = useState('lab-demo');
  const [version, setVersion] = useState('v1');
  const [expiryMinutes, setExpiryMinutes] = useState(15);
  const [presigned, setPresigned] = useState<{ key: string; url: string; expiryMinutes: number }>();

  const loadS3Configs = useCallback(async () => {
    try {
      const all = await listMiddleware();
      const s3 = all.filter((item) => item.kind === 'S3');
      setS3List(s3);
      setSelectedInfraId((prev) => prev || s3[0]?.id);
    } catch (error) {
      message.error(`加载对象存储配置失败：${(error as Error).message}`);
    }
  }, []);

  const loadObjects = useCallback(
    async (infraId?: string, nextPrefix = prefix) => {
      const targetId = infraId ?? selectedInfraId;
      if (!targetId) return;
      setLoadingObjects(true);
      try {
        const res = await listStorageObjects(targetId, nextPrefix);
        setBucket(res.bucket);
        setObjects(res.objects);
      } catch (error) {
        message.error(`列出对象失败：${(error as Error).message}`);
        setObjects([]);
      } finally {
        setLoadingObjects(false);
      }
    },
    [prefix, selectedInfraId],
  );

  useEffect(() => {
    loadS3Configs();
  }, [loadS3Configs]);

  return (
    <PageContainer
      title="对象存储"
      subTitle="AWS S3 / MinIO 独立接入、实验模板压缩包上传、对象列表与预签名下载（ACR-13）"
    >
      <Tabs
        items={[
          {
            key: 'configs',
            label: '存储实例接入 (UI-10a)',
            children: (
              <InfraManager
                title="对象存储"
                subTitle=""
                kinds={[{ value: 'S3', label: 'AWS S3' }]}
                fixedKind="S3"
                addText="新增对象存储"
                usernameLabel="Access Key"
                secretLabel="Secret Key"
                endpointPlaceholder="https://s3.amazonaws.com 或 http://127.0.0.1:9000"
                s3Fields
                embedded
              />
            ),
          },
          {
            key: 'objects',
            label: '实验模板与对象浏览 (ACR-13)',
            children: (
              <Card size="small">
                <Space direction="vertical" size={16} style={{ width: '100%' }}>
                  {s3List.length === 0 ? (
                    <Alert
                      type="warning"
                      showIcon
                      message="尚未配置 S3 对象存储实例，请先在「存储实例接入」页签新增并探测通过。"
                    />
                  ) : (
                    <>
                      <Space wrap>
                        <span>对象存储：</span>
                        <Select
                          style={{ width: 220 }}
                          value={selectedInfraId}
                          onChange={(id) => {
                            setSelectedInfraId(id);
                            loadObjects(id, prefix);
                          }}
                          options={s3List.map((item) => ({
                            value: item.id,
                            label: `${item.name} (${item.state})`,
                          }))}
                        />
                        <Input
                          style={{ width: 220 }}
                          prefix={<SearchOutlined />}
                          value={prefix}
                          onChange={(e) => setPrefix(e.target.value)}
                          placeholder="前缀，如 templates/"
                        />
                        <Button
                          icon={<ReloadOutlined />}
                          loading={loadingObjects}
                          onClick={() => loadObjects(selectedInfraId, prefix)}
                        >
                          列出对象
                        </Button>
                        {bucket && <Tag color="blue">Bucket: {bucket}</Tag>}
                      </Space>

                      <Card size="small" type="inner" title="上传实验模板压缩包（templates/{labId}/{version}/{file}）">
                        <Space wrap>
                          <Input
                            addonBefore="实验ID"
                            style={{ width: 180 }}
                            value={labId}
                            onChange={(e) => setLabId(e.target.value)}
                          />
                          <Input
                            addonBefore="版本"
                            style={{ width: 140 }}
                            value={version}
                            onChange={(e) => setVersion(e.target.value)}
                          />
                          <Upload
                            showUploadList={false}
                            customRequest={async ({ file, onSuccess, onError }) => {
                              if (!selectedInfraId) return;
                              try {
                                const res = await uploadStorageObject(selectedInfraId, file as File, {
                                  labId,
                                  version,
                                });
                                message.success(`上传成功：${res.key}`);
                                onSuccess?.(res);
                                loadObjects(selectedInfraId, prefix);
                              } catch (err) {
                                message.error(`上传失败：${(err as Error).message}`);
                                onError?.(err as Error);
                              }
                            }}
                          >
                            <Button type="primary" icon={<CloudUploadOutlined />}>
                              选择模板文件上传
                            </Button>
                          </Upload>
                          <Space size={4}>
                            <span>预签名有效期(分)：</span>
                            <InputNumber
                              min={1}
                              max={1440}
                              value={expiryMinutes}
                              onChange={(v) => setExpiryMinutes(Number(v ?? 15))}
                              style={{ width: 80 }}
                            />
                          </Space>
                        </Space>
                      </Card>

                      <Table<StorageObjectRow>
                        rowKey="key"
                        size="small"
                        loading={loadingObjects}
                        dataSource={objects}
                        pagination={{ pageSize: 10 }}
                        columns={[
                          {
                            title: '对象 Key',
                            dataIndex: 'key',
                            render: (v) => <Typography.Text copyable>{v}</Typography.Text>,
                          },
                          {
                            title: '大小',
                            dataIndex: 'size',
                            width: 110,
                            render: (v) => formatBytes(Number(v)),
                          },
                          {
                            title: '最近修改',
                            dataIndex: 'lastModified',
                            width: 180,
                            render: (v) => (v ? formatLocalTime(v) : '—'),
                          },
                          {
                            title: '操作',
                            width: 180,
                            render: (_, row) => (
                              <Space size={4}>
                                <Button
                                  type="link"
                                  size="small"
                                  icon={<LinkOutlined />}
                                  onClick={async () => {
                                    if (!selectedInfraId) return;
                                    try {
                                      const res = await presignStorageObject(
                                        selectedInfraId,
                                        row.key,
                                        expiryMinutes,
                                      );
                                      setPresigned(res);
                                    } catch (e) {
                                      message.error((e as Error).message);
                                    }
                                  }}
                                >
                                  预签名下载
                                </Button>
                                <Popconfirm
                                  title={`确认删除对象 ${row.key}？`}
                                  onConfirm={async () => {
                                    if (!selectedInfraId) return;
                                    try {
                                      await deleteStorageObject(selectedInfraId, row.key);
                                      message.success('对象已删除');
                                      loadObjects(selectedInfraId, prefix);
                                    } catch (e) {
                                      message.error((e as Error).message);
                                    }
                                  }}
                                >
                                  <Button type="link" danger size="small" icon={<DeleteOutlined />}>
                                    删除
                                  </Button>
                                </Popconfirm>
                              </Space>
                            ),
                          },
                        ]}
                      />
                    </>
                  )}
                </Space>
              </Card>
            ),
          },
        ]}
      />

      <Modal
        title="预签名下载链接已生成"
        open={Boolean(presigned)}
        onCancel={() => setPresigned(undefined)}
        footer={[
          <Button
            key="copy"
            type="primary"
            onClick={async () => {
              if (!presigned) return;
              await navigator.clipboard.writeText(presigned.url);
              message.success('链接已复制');
            }}
          >
            复制链接
          </Button>,
          <Button
            key="open"
            onClick={() => {
              if (presigned) window.open(presigned.url, '_blank', 'noreferrer');
            }}
          >
            浏览器打开
          </Button>,
          <Button key="close" onClick={() => setPresigned(undefined)}>
            关闭
          </Button>,
        ]}
      >
        {presigned && (
          <Space direction="vertical" style={{ width: '100%' }}>
            <Typography.Text strong>对象：{presigned.key}</Typography.Text>
            <Typography.Text type="secondary">
              有效期：{presigned.expiryMinutes} 分钟
            </Typography.Text>
            <Input.TextArea value={presigned.url} rows={4} readOnly />
          </Space>
        )}
      </Modal>
    </PageContainer>
  );
}
