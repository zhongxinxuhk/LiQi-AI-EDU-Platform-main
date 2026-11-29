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

export function useTranslations(namespace?: keyof Messages | `${keyof Messages}.${string}`) {
  const root = namespace ? resolveNamespace(namespace) : messages;

  return (key: string, values?: Record<string, string | number>) => {
    const translated = resolvePath(root, key);
    return interpolate(translated ?? key, values);
  };
}

function resolveNamespace(namespace: string): MessageNode {
  return namespace.split(".").reduce<MessageNode | undefined>((current, segment) => {
    if (!current || typeof current === "string") {
      return undefined;
    }
    return current[segment];
  }, messages) ?? {};
}
