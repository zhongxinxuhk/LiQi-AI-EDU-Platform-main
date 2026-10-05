import { getCurrentIdentity, redirectToLoginAfterUserRemoved, UserNotFoundError } from "@/lib/auth/current-user";
import { ProfileContent } from "./profile-content";

export default async function Page() {
  let identity;
  try {
    identity = await getCurrentIdentity();
  } catch (error) {
    if (error instanceof UserNotFoundError) {
      // 不能在此直接 deleteSession()（RSC 渲染期写 cookie 会 500），见该函数注释
      redirectToLoginAfterUserRemoved();
    }
    throw error;
  }
  return <ProfileContent identity={identity} />;
}
