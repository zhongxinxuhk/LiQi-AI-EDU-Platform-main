import { LockOutlined, UserOutlined } from '@ant-design/icons';
import { LoginForm, ProFormText } from '@ant-design/pro-components';
import { history, useModel } from '@umijs/max';
import { message } from 'antd';
import { sm2 } from 'sm-crypto';
import { fetchPublicKey, login, setToken } from '@/services/auth';

interface LoginValues {
  username: string;
  password: string;
}

export default function Login() {
  const { setInitialState } = useModel('@@initialState');

  const handleFinish = async (values: LoginValues) => {
    try {
      const publicKey = await fetchPublicKey();
      // sm-crypto 返回 C1C3C2（不含未压缩点前缀 04），补齐后与 BC SM2Engine 对齐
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
              subTitle="下一代资源管理与服务调度平台"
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
        <a href="/system-info" target="_blank" rel="noreferrer">
          系统信息与开源许可
        </a>
      </div>
    </div>
  );
}