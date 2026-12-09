/** Methods are exposed only inside the Android app. Keep every method optional for older APKs. */
export type AndroidShellBridge = {
  getVersion?: () => string;
  checkForUpdates?: () => void;
  openAppSettings?: () => void;
  requestIgnoreBatteryOptimization?: () => void;
};

export function getAndroidShell(): AndroidShellBridge | undefined {
  if (typeof window === "undefined") return undefined;
  return (window as Window & { AndroidShell?: AndroidShellBridge }).AndroidShell;
}
