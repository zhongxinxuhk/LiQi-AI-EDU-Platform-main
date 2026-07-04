import { NextResponse } from "next/server";
import { cookies } from "next/headers";
import { deleteSession } from "@/lib/session";

export async function POST() {
  await deleteSession();

  const cookieStore = await cookies();
  cookieStore.delete("feishu_oauth_state");
  cookieStore.delete("today_campus_oauth_state");

  return NextResponse.json({ success: true, redirectTo: "/login" });
}
