/**
 * 外部身份认证服务商图标组件
 * SVG 图标使用 24x24，飞书和学习通使用官方图片资源。
 */

import Image, { type ImageProps } from "next/image";
import type { SVGProps } from "react";
import { getTranslations } from "@/lib/static-translations";

type IconProps = SVGProps<SVGSVGElement>;
type ImageIconProps = Omit<ImageProps, "alt" | "height" | "src" | "width"> & {
  alt?: string;
  size?: number;
};

/** 微信 */
export function WeChatIcon(props: IconProps) {
  return (
    <svg viewBox="0 0 24 24" fill="none" {...props}>
      <path
        d="M9.5 4C5.91 4 3 6.46 3 9.5c0 1.7.91 3.22 2.34 4.24L4.5 16l2.44-1.22c.8.26 1.66.41 2.56.41.17 0 .34-.01.5-.02A5.49 5.49 0 0 1 9.5 13c0-3.31 3.13-6 7-6 .34 0 .67.02 1 .06C16.61 5.62 13.32 4 9.5 4Z"
        fill="#07C160"
      />
      <path
        d="M21 13c0-2.76-2.69-5-6-5s-6 2.24-6 5 2.69 5 6 5c.67 0 1.31-.1 1.91-.28L20 19l-.6-2.12A5.94 5.94 0 0 0 21 13Z"
        fill="#07C160"
      />
      <circle cx="7.5" cy="9" r="0.8" fill="white" />
      <circle cx="11.5" cy="9" r="0.8" fill="white" />
      <circle cx="17" cy="12.5" r="0.65" fill="white" />
      <circle cx="20" cy="12.5" r="0.65" fill="white" />
    </svg>
  );
}

/** QQ */
export function QQIcon(props: IconProps) {
  return (
    <svg viewBox="0 0 24 24" fill="none" {...props}>
      <path
        d="M12 2C8.13 2 5 5.13 5 9v1.28c-.62 1.14-1 2.44-1 3.82 0 1.2.3 2.34.82 3.35-.37.65-.57 1.39-.57 2.18 0 .78.28 1.5.74 2.07-.06.02-.12.05-.18.08A.75.75 0 0 0 5.5 22.5c1.82.27 3.95.5 6.5.5s4.67-.23 6.5-.5a.75.75 0 0 0 .65-.75c0-.26-.14-.5-.35-.63.5-.57.8-1.33.8-2.12 0-.79-.2-1.53-.57-2.18.52-1 .82-2.14.82-3.35 0-1.38-.38-2.68-1-3.82V9c0-3.87-3.13-7-7-7Z"
        fill="#12B7F5"
      />
      <ellipse cx="9" cy="9.5" rx="1" ry="1.2" fill="white" />
      <ellipse cx="15" cy="9.5" rx="1" ry="1.2" fill="white" />
      <path
        d="M10 15.5c.5.5 1.2.8 2 .8s1.5-.3 2-.8"
        stroke="white"
        strokeWidth="1.2"
        strokeLinecap="round"
        fill="none"
      />
    </svg>
  );
}

/** 抖音 */
export function DouyinIcon(props: IconProps) {
  return (
    <svg viewBox="0 0 24 24" fill="none" {...props}>
      <path
        d="M16.6 5.82A4.28 4.28 0 0 1 13.4 4h-2.5v11.1a2.58 2.58 0 0 1-2.6 2.5 2.58 2.58 0 0 1-2.6-2.5 2.58 2.58 0 0 1 2.6-2.5c.28 0 .55.04.8.1v-2.6a5.18 5.18 0 0 0-.8-.06 5.18 5.18 0 0 0-5.2 5.16A5.18 5.18 0 0 0 8.3 20.7a5.18 5.18 0 0 0 5.2-5.16V9.4a6.87 6.87 0 0 0 4 1.26V8a4.28 4.28 0 0 1-.9-.18Z"
        fill="#FE2C55"
      />
      <path
        d="M17.5 5.82A4.28 4.28 0 0 0 14.3 4h-.9v11.1a2.58 2.58 0 0 0 2.6 2.5c.28 0 .55-.04.8-.1V15a5.18 5.18 0 0 1-.8.06 2.58 2.58 0 0 1-2.6-2.5V9.4a6.87 6.87 0 0 1-4-1.26V8a4.28 4.28 0 0 0 .9.18"
        fill="#25F4EE"
      />
      <path
        d="M17.5 5.82A4.28 4.28 0 0 0 14.3 4h-.9v11.1a2.58 2.58 0 0 0 2.6 2.5c.28 0 .55-.04.8-.1V15a5.18 5.18 0 0 1-.8.06 2.58 2.58 0 0 1-2.6-2.5V9.4"
        fill="white"
        opacity="0.3"
      />
    </svg>
  );
}

/** 飞书 */
export function FeishuIcon({ alt, size = 64, ...props }: ImageIconProps) {
  const t = getTranslations("Login.university");
  return <Image src="/feishu-logo.png" alt={alt ?? t("methodFeishu")} width={size} height={size} {...props} />;
}

/** 学习通 */
export function ChaoxingIcon({ alt, size = 64, ...props }: ImageIconProps) {
  const t = getTranslations("Login.university");
  return <Image src="/chaoxing-logo.png" alt={alt ?? t("methodChaoxing")} width={size} height={size} {...props} />;
}

/** 今日校园 */
export function TodayCampusIcon({ alt, size = 64, ...props }: ImageIconProps) {
  const t = getTranslations("Login.university");
  return <Image src="/today-campus-logo.png" alt={alt ?? t("methodTodayCampus")} width={size} height={size} {...props} />;
}

/** 国家网络身份认证 */
export function NationalAuthIcon(props: IconProps) {
  return (
    <svg viewBox="0 0 24 24" fill="none" {...props}>
      <path
        d="M12 2L3 7v6c0 5.55 3.84 10.74 9 12 5.16-1.26 9-6.45 9-12V7l-9-5Z"
        fill="#C41D22"
      />
      <path
        d="M12 2L3 7v6c0 5.55 3.84 10.74 9 12 5.16-1.26 9-6.45 9-12V7l-9-5Z"
        fill="url(#national-grad)"
      />
      <path
        d="M12 6.5l-4 2.25v4.5L12 15.5l4-2.25v-4.5L12 6.5Z"
        fill="white"
        opacity="0.9"
      />
      <circle cx="12" cy="11" r="1.8" fill="white" />
      <path
        d="M10.2 11a1.8 1.8 0 0 1 3.6 0"
        stroke="#C41D22"
        strokeWidth="0.8"
        fill="none"
      />
      <defs>
        <linearGradient id="national-grad" x1="12" y1="2" x2="12" y2="22">
          <stop stopColor="white" stopOpacity="0.1" />
          <stop offset="1" stopColor="white" stopOpacity="0" />
        </linearGradient>
      </defs>
    </svg>
  );
}

/** LDAP */
export function LdapIcon(props: IconProps) {
  return (
    <svg viewBox="0 0 24 24" fill="none" {...props}>
      <rect x="2" y="2" width="20" height="20" rx="4" fill="#4A90D9" />
      <path d="M7 7h4v10H7V7Z" fill="white" opacity="0.9" />
      <path d="M13 7h4v10h-4V7Z" fill="white" opacity="0.7" />
      <circle cx="9" cy="10" r="1.2" fill="#4A90D9" />
      <circle cx="15" cy="10" r="1.2" fill="#4A90D9" />
      <path d="M9 14h6" stroke="white" strokeWidth="0.8" opacity="0.5" />
    </svg>
  );
}

/** SSO */
export function SSOIcon(props: IconProps) {
  return (
    <svg viewBox="0 0 24 24" fill="none" {...props}>
      <circle cx="12" cy="12" r="10" fill="#6366F1" />
      <path
        d="M8 10a4 4 0 1 1 8 0"
        stroke="white"
        strokeWidth="2"
        strokeLinecap="round"
        fill="none"
      />
      <circle cx="12" cy="10" r="1.5" fill="white" />
      <path
        d="M7 17c0-2.76 2.24-5 5-5s5 2.24 5 5"
        stroke="white"
        strokeWidth="2"
        strokeLinecap="round"
        fill="none"
      />
    </svg>
  );
}

/** SAML */
export function SamlIcon(props: IconProps) {
  return (
    <svg viewBox="0 0 24 24" fill="none" {...props}>
      <rect x="2" y="2" width="20" height="20" rx="4" fill="#F59E0B" />
      <path
        d="M12 6v4l3 2"
        stroke="white"
        strokeWidth="2"
        strokeLinecap="round"
        fill="none"
      />
      <circle cx="12" cy="12" r="5" stroke="white" strokeWidth="1.5" fill="none" />
      <circle cx="12" cy="12" r="1.5" fill="white" />
      <path d="M8 17h8" stroke="white" strokeWidth="1.2" strokeLinecap="round" />
    </svg>
  );
}

/** OIDC */
export function OidcIcon(props: IconProps) {
  return (
    <svg viewBox="0 0 24 24" fill="none" {...props}>
      <circle cx="12" cy="12" r="10" fill="#10B981" />
      <circle cx="12" cy="12" r="6" stroke="white" strokeWidth="1.5" fill="none" />
      <circle cx="12" cy="12" r="2" fill="white" />
      <path d="M12 2v4M12 18v4M2 12h4M18 12h4" stroke="white" strokeWidth="1.5" strokeLinecap="round" />
    </svg>
  );
}

/** OAuth 2.0 */
export function OAuthIcon(props: IconProps) {
  return (
    <svg viewBox="0 0 24 24" fill="none" {...props}>
      <rect x="2" y="2" width="20" height="20" rx="4" fill="#3B82F6" />
      <path
        d="M7 12h2.5a2.5 2.5 0 0 0 0-5H7v10"
        stroke="white"
        strokeWidth="2"
        strokeLinecap="round"
        strokeLinejoin="round"
        fill="none"
      />
      <path
        d="M14 7l3 5-3 5"
        stroke="white"
        strokeWidth="2"
        strokeLinecap="round"
        strokeLinejoin="round"
        fill="none"
      />
    </svg>
  );
}
