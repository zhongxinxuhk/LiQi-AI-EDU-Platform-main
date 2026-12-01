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
      message.success('登录成功');
      history.push('/welcome');
    } catch (error) {
      message.error((error as Error).message);
      return false;
    }
    return true;
  };

  return (
    <div
      style={{
        minHeight: '100vh',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        background: 'linear-gradient(135deg, #0b1f3a 0%, #123c69 55%, #1b6ca8 100%)',
      }}
    >
      <div style={{ width: 420, padding: '8px 12px', background: '#fff', borderRadius: 12 }}>
        <LoginForm
          logo={<img src="/logo.svg" alt="FORGE AI LAB" style={{ height: 44 }} />}
          title="下一代资源管理与服务调度平台"
          subTitle="FORGE AI LAB · 资源管理与服务调度"
          onFinish={handleFinish}
          submitter={{ searchConfig: { submitText: '登录控制台' } }}
        >
          <ProFormText
            name="username"
            fieldProps={{ size: 'large', prefix: <UserOutlined /> }}
            placeholder="管理员账号"
            initialValue="admin"
            rules={[{ required: true, message: '请输入管理员账号' }]}
          />
          <ProFormText.Password
            name="password"
            fieldProps={{ size: 'large', prefix: <LockOutlined /> }}
            placeholder="口令（SM2 加密传输）"
            rules={[{ required: true, message: '请输入口令' }]}
          />
        </LoginForm>
      </div>
    </div>
  );
}