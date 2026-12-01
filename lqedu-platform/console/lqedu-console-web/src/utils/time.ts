/**
 * 后端按 TD 约定存储 UTC 时间文本（SQLite 为 "YYYY-MM-DD HH:mm:ss"）。
 * 展示层统一转成本地时区，避免控制台出现与系统时钟相差 8 小时的时间。
 */
export function formatLocalTime(value?: string | null): string {
  if (!value) return '—';

  const hasZone = /(?:Z|[+-]\d{2}:?\d{2})$/.test(value);
  const normalized = hasZone
    ? value
    : `${value.includes('T') ? value : value.replace(' ', 'T')}Z`;
  const date = new Date(normalized);
  if (Number.isNaN(date.getTime())) return value;

  return new Intl.DateTimeFormat('zh-CN', {
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
    hour12: false,
  })
    .format(date)
    .replace(/\//g, '-');
}