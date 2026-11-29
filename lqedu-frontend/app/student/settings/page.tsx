import { redirect } from "next/navigation";
import SettingsContent from "./settings-content";
import { getCurrentIdentity, UserNotFoundError } from "@/lib/auth/current-user";
import { deleteSession } from "@/lib/session";


export default async function SettingsPage() {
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
  return <SettingsContent identity={identity} />;
}
