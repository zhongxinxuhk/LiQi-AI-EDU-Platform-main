import Link from "next/link";
import { redirect, usePathname, useRouter } from "next/navigation";

function getPathname({ href }: { href: string }) {
  return href;
}

export { Link, redirect, usePathname, useRouter, getPathname };
