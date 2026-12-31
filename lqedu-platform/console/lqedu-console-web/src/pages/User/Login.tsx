import { LockOutlined, UserOutlined } from '@ant-design/icons';
import { LoginForm, ProFormText } from '@ant-design/pro-components';
import { history, useModel } from '@umijs/max';
import { message } from 'antd';
import { sm2 } from 'sm-crypto-v2';
import { useEffect, useState } from 'react';
import { SYSTEM_INFO } from '@/constants/system';
import { fetchPublicKey, login, setToken } from '@/services/auth';
import { fetchPing } from '@/services/console';

interface LoginValues {
  username: string;
  password: string;
}

export default function Login() {
  const { setInitialState } = useModel('@@initialState');
  // 页脚版本号以底座 /api/v1/ping 为准，构建版本仅作服务不可达时的兜底
  const [version, setVersion] = useState<string>(SYSTEM_INFO.consoleVersion);

  useEffect(() => {
    let active = true;
    fetchPing()
      .then((ping) => {
        if (active && ping.version) setVersion(ping.version);
      })
      .catch(() => {
        // 底座暂不可达时保留本地版本号，不阻断登录页
      });
    return () => {
      active = false;
    };
  }, []);

  const handleFinish = async (values: LoginValues) => {
    try {
      const publicKey = await fetchPublicKey();
      // sm-crypto-v2 返回 C1C3C2（不含未压缩点前缀 04），补齐后与 BC SM2Engine 对齐
      const cipher = `04${sm2.doEncrypt(values.password, publicKey, 1)}`;
      const result = await login(values.username, cipher);
      setToken(result.token);
      await setInitialState((state) => ({
        ...state,
        name: result.username,
        roles: result.roles,
        token: result.token,
      }));
      message.success('登录成功，正在进入控制台…');
      await new Promise((resolve) => setTimeout(resolve, 700));
      history.push('/welcome');
    } catch (error) {
      message.error((error as Error).message);
      return false;
    }
    return true;
  };

  return (
    <div className="lqedu-login-page">
      <div className="lqedu-login-card">
        <div className="lqedu-login-visual">
          <img src="/login-hero.svg" alt="资源管理与服务调度平台" />
        </div>
        <div className="lqedu-login-panel">
          <div className="lqedu-login-content">
            <img className="lqedu-login-brand" src="/logo.svg" alt="FORGE AI LAB" />
            <LoginForm
              className="lqedu-login-form"
              title="登录控制台"
              subTitle="资源管理与服务调度控制台"
            onFinish={handleFinish}
            submitter={{
              searchConfig: { submitText: '登录控制台' },
              resetButtonProps: false,
              submitButtonProps: { block: true, size: 'large' },
            }}
          >
            <ProFormText
              name="username"
              label="账号"
              fieldProps={{ size: 'large', prefix: <UserOutlined /> }}
              placeholder="管理员账号"
              initialValue="admin"
              rules={[{ required: true, message: '请输入管理员账号' }]}
            />
            <ProFormText.Password
              name="password"
              label="口令"
              fieldProps={{ size: 'large', prefix: <LockOutlined /> }}
              placeholder="请输入口令"
              rules={[{ required: true, message: '请输入口令' }]}
            />
            </LoginForm>
          </div>
        </div>
      </div>
      <div className="lqedu-login-legal">
        <a href="https://agisec.ac.cn" target="_blank" rel="noreferrer">
          通用人工智能安全研究院
        </a>
        <span className="lqedu-login-legal-sep" aria-hidden="true">
          ·
        </span>
        <a href="https://beian.miit.gov.cn/" target="_blank" rel="noreferrer">
          琼ICP备2025060601号-5
        </a>
        <span className="lqedu-login-legal-sep" aria-hidden="true">
          ·
        </span>
        <a
          href="https://beian.mps.gov.cn/#/query/webSearch?code=46010002002141"
          target="_blank"
          rel="noreferrer"
        >
          琼公网安备46010002002141号
        </a>
        <span className="lqedu-login-legal-sep" aria-hidden="true">
          ·
        </span>
        <span className="lqedu-login-legal-version" title="与当前调度系统服务版本一致">
          v{version}
        </span>
      </div>
    </div>
  );
}