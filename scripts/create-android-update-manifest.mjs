import { createHash } from 'node:crypto';
import { readFile, writeFile } from 'node:fs/promises';

const [apk, output] = process.argv.slice(2);
const versionCode = Number(process.env.SHELL_VERSION_CODE);
const versionName = process.env.SHELL_VERSION_NAME;
const repository = process.env.SHELL_UPDATE_REPOSITORY;
if (!apk || !output || !Number.isInteger(versionCode) || versionCode < 2 || versionCode > 2100000000 ||
    !/^\d+\.\d+\.\d+$/.test(versionName ?? '') || !/^[\w.-]+\/[\w.-]+$/.test(repository ?? '')) {
  throw new Error('APK path, output path and valid Android release environment are required');
}
const manifest = {
  versionCode,
  versionName,
  apkUrl: `https://github.com/${repository}/releases/download/android-${versionCode}/float-phone.apk`,
  sha256: createHash('sha256').update(await readFile(apk)).digest('hex'),
  notes: '改进移动端体验与应用内更新。',
  commit: process.env.GITHUB_SHA ?? null,
};
await writeFile(output, JSON.stringify(manifest, null, 2) + '\n');
