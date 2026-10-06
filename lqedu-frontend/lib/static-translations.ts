import messages from "@/messages/zh.json";

type Messages = typeof messages;
type MessageNode = string | { [key: string]: MessageNode };

function resolvePath(root: MessageNode, path: string): string | null {
  const value = path.split(".").reduce<MessageNode | undefined>((current, segment) => {
    if (!current || typeof current === "string") {
      return undefined;
    }
    return current[segment];
  }, root);

  return typeof value === "string" ? value : null;
}

function interpolate(template: string, values?: Record<string, string | number>) {
  if (!values) {
    return template;
  }

  return template.replace(/\{(\w+)}/g, (match, key) => {
    const value = values[key];
    return value === undefined ? match : String(value);
  });
}

/** 取词函数签名。 */
export type Translator = (key: string, values?: Record<string, string | number>) => string;

/**
 * 命名空间 → 取词函数。
 *
 * <p>{@code messages} 是构建期静态导入（{@code zh.json}），运行期不会变化，
 * 取词函数因此是「无响应式输入的纯函数」，可以按命名空间缓存复用。
 */
const TRANSLATOR_CACHE = new Map<string, Translator>();

function buildTranslator(namespace?: keyof Messages | `${keyof Messages}.${string}`): Translator {
  const root = namespace ? resolveNamespace(namespace) : messages;

  return (key, values) => {
    const translated = resolvePath(root, key);
    return interpolate(translated ?? key, values);
  };
}

/**
 * 取指定命名空间下的文案。
 *
 * <p><b>返回的函数身份稳定</b>（同一命名空间恒定返回同一个引用），
 * 因此可以安全地放进 {@code useCallback} / {@code useEffect} 的依赖数组。
 *
 * <p>这一点是硬约束，不是优化：早期实现每次调用都返回新箭头函数，
 * 一旦页面写成 {@code useCallback(fn, [t])} 再由 {@code useEffect(..., [fn])} 消费，
 * 就会形成「渲染 → fn 变 → effect 重跑 → setState → 再渲染」的无限重取
 * （课表页 {@code schedule-content.tsx} 曾因此每帧打一次接口）。
 *
 * <p>本函数是普通同步函数，<b>内部不使用任何 React Hook</b>，
 * 故服务端组件亦可直接调用（如 {@code app/admin/settings/page.tsx}）；
 * 正因如此，这里用模块级缓存而非 {@code useCallback} 来实现身份稳定。
 * 命名由 {@code useTranslations} 改为 {@code getTranslations}（第 8 期），
 * 去掉「看起来是 Hook」的误导 —— 但<b>身份稳定契约不变</b>，勿改回 Hook 形态。
 */
export function getTranslations(namespace?: keyof Messages | `${keyof Messages}.${string}`): Translator {
  const cacheKey = namespace ?? "";
  const cached = TRANSLATOR_CACHE.get(cacheKey);
  if (cached) {
    return cached;
  }

  const translator = buildTranslator(namespace);
  TRANSLATOR_CACHE.set(cacheKey, translator);
  return translator;
}

function resolveNamespace(namespace: string): MessageNode {
  return namespace.split(".").reduce<MessageNode | undefined>((current, segment) => {
    if (!current || typeof current === "string") {
      return undefined;
    }
    return current[segment];
  }, messages) ?? {};
}
