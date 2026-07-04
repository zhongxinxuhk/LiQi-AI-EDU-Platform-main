import SettingsContent from "./settings-content";
import { getCurrentIdentity } from "@/lib/auth/current-user";


export default async function SettingsPage() {
  const identity = await getCurrentIdentity();
  return <SettingsContent identity={identity} />;
}
