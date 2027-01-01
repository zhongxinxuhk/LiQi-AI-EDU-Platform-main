import { AuditLogViewer } from "@/components/account/audit-log-viewer";

export default async function AdminAuditPage() {
  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div>
        <h1 className="text-2xl font-bold">审计日志</h1>
        <p className="text-sm text-muted-foreground">查看全量登录与操作审计记录。</p>
      </div>
      <AuditLogViewer
        endpoint="/api/admin/audit/logs"
        statsEndpoint="/api/admin/audit/stats"
        exportEndpoint="/api/admin/audit/export"
        title="全量审计日志"
        description="管理员可查看所有用户的登录日志、操作审计统计并一键导出 CSV。"
        showActor
      />
    </div>
  );
}
