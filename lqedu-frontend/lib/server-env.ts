export function requiredServerEnv(value: string | undefined, name: string, developmentFallback: string) {
  if (value) {
    return value;
  }

  if (process.env.NODE_ENV === "production") {
    throw new Error(`Missing required frontend server environment variable: ${name}`);
  }

  return developmentFallback;
}
