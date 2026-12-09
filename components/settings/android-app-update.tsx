"use client";

import { useEffect, useState } from "react";
import { getAndroidShell } from "@/lib/android-shell";

export function AndroidAppUpdate() {
  const [version, setVersion] = useState<string | null>(null);
  const [supported, setSupported] = useState(false);
  useEffect(() => {
    const shell = getAndroidShell();
    setVersion(shell?.getVersion?.() ?? null);
    setSupported(typeof shell?.checkForUpdates === "function");
  }, []);
  if (!version) return <span data-android-update hidden />;
  return (
    <div className="g-card" data-android-update>
      <span className="menu-label font-semibold">安卓应用 v{version}</span>
      <p className="menu-desc ts-13 leading-relaxed">网页功能随站点部署更新；安卓应用的新版本可在此检测并安装。</p>
      <button type="button" className="ui-btn ui-btn-primary" disabled={!supported}
        onClick={() => getAndroidShell()?.checkForUpdates?.()}>
        {supported ? "检查应用更新" : "请先安装支持应用内更新的新版 APK"}
      </button>
    </div>
  );
}
