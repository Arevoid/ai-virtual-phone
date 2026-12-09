"use client";

import Script from "next/script";

export function AndroidShellController() {
  return <Script src="/android-shell-runtime.js" strategy="afterInteractive" />;
}
