import { getTranslations } from "@/lib/static-translations";

export const APPLICATION_CATEGORIES = {
  COMPUTE_RESOURCE: "category.computeResource", ENVIRONMENT: "category.environment",
  COMPETITION: "category.competition", AI_TOOL: "category.aiTool",
  RESOURCE: "category.resource", SECURITY: "category.security",
} as const;

export type ApplicationDetail = {
  id: string; studentId: string; studentName: string; title: string;
  category: keyof typeof APPLICATION_CATEGORIES; detail: string | null;
  status: "PENDING" | "APPROVED" | "REJECTED"; createdAt: string;
  reviewComment: string | null; reviewedAt: string | null;
};

export function readApplicationDetail(value: unknown): ApplicationDetail {
  const v = value as Partial<ApplicationDetail> | null;
  if (!v || typeof v !== "object" || typeof v.id !== "string" || typeof v.studentId !== "string"
    || typeof v.studentName !== "string" || typeof v.title !== "string" || typeof v.createdAt !== "string"
    || typeof v.category !== "string" || !Object.hasOwn(APPLICATION_CATEGORIES, v.category)
    || !["PENDING", "APPROVED", "REJECTED"].includes(v.status ?? "")
    || !(v.detail === null || typeof v.detail === "string")
    || !(v.reviewComment === null || typeof v.reviewComment === "string")
    || !(v.reviewedAt === null || typeof v.reviewedAt === "string")) {
    throw new Error(getTranslations("Student.applications")("invalidResponse"));
  }
  return v as ApplicationDetail;
}

export async function applicationJson(response: Response): Promise<unknown> {
  const body = await response.json().catch(() => null);
  if (!response.ok) throw new Error(typeof body?.message === "string" ? body.message
    : getTranslations("Student.applications")("requestFailed"));
  return body;
}
