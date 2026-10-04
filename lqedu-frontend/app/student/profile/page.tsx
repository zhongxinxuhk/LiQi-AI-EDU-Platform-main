import { redirect } from "next/navigation";
import { getCurrentIdentity, UserNotFoundError } from "@/lib/auth/current-user";
import { deleteSession } from "@/lib/session";
import { ProfileContent } from "./profile-content";

export default async function Page() {
  let identity;
  try {
    identity = await getCurrentIdentity();
  } catch (error) {
    if (error instanceof UserNotFoundError) {
      await deleteSession();
      redirect("/login");
    }
    throw error;
  }
  return <ProfileContent identity={identity} />;
}
