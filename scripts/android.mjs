// Run Gradle tasks for the native Android app from the repository root.
// Used by `npm run android:*` and by the VS Code tasks in .vscode/tasks.json.
// It finds the Android SDK and a JDK 17 automatically, then runs the wrapper
// in android-native/ so Gradle sees the right project directory.
import { spawnSync } from 'node:child_process';
import { existsSync, readFileSync, readdirSync } from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.dirname(path.dirname(fileURLToPath(import.meta.url)));
const androidDir = path.join(root, 'android-native');
const tasks = process.argv.slice(2);

if (tasks.length === 0) {
  console.error('Usage: node scripts/android.mjs <gradle-task> [more-gradle-tasks...]');
  process.exit(1);
}

const env = { ...process.env };

function existing(candidates) {
  return candidates.find((candidate) => candidate && existsSync(candidate)) ?? null;
}

function directoriesUnder(base, matchesName) {
  if (!base || !existsSync(base)) return [];
  try {
    return readdirSync(base, { withFileTypes: true })
      .filter((entry) => entry.isDirectory() && matchesName(entry.name))
      .map((entry) => path.join(base, entry.name));
  } catch {
    return [];
  }
}

function sdkFromLocalProperties() {
  const file = path.join(androidDir, 'local.properties');
  if (!existsSync(file)) return null;
  const match = readFileSync(file, 'utf8').match(/^\s*sdk\.dir\s*=\s*(.+?)\s*$/m);
  if (!match) return null;
  // Java properties files escape Windows backslashes and colons.
  return match[1].replace(/\\:/g, ':').replace(/\\\\/g, '\\');
}

function findAndroidSdk() {
  const home = env.USERPROFILE || env.HOME || '';
  const localAppData = env.LOCALAPPDATA || path.join(home, 'AppData', 'Local');
  return existing([
    env.ANDROID_HOME,
    env.ANDROID_SDK_ROOT,
    sdkFromLocalProperties(),
    path.join(localAppData, 'Android', 'Sdk'), // Windows (Android Studio default)
    path.join(home, 'Library', 'Android', 'sdk'), // macOS
    path.join(home, 'Android', 'Sdk'), // Linux
    'C:\\Android\\Sdk',
  ]);
}

function javaMajor(home) {
  const executable = path.join(home, 'bin', process.platform === 'win32' ? 'java.exe' : 'java');
  if (!existsSync(executable)) return null;
  const result = spawnSync(executable, ['-version'], { encoding: 'utf8', windowsHide: true });
  const output = `${result.stdout ?? ''}${result.stderr ?? ''}`;
  const match = output.match(/version\s+"(?:1\.)?(\d+)/) || output.match(/major version\s+"?(\d+)/);
  return match ? Number(match[1]) : null;
}

function javaHomeOnPath() {
  const program = process.platform === 'win32' ? 'where' : 'which';
  const result = spawnSync(program, ['java'], { encoding: 'utf8', windowsHide: true });
  const executable = result.stdout?.split(/\r?\n/).find((line) => line.trim())?.trim();
  return executable ? path.dirname(path.dirname(executable)) : null;
}

function findJdk17() {
  const candidates = [env.JAVA_HOME, javaHomeOnPath()];
  const isJdk17 = (name) => /^jdk-17(?:[.-]|$)/i.test(name);

  if (process.platform === 'win32') {
    for (const base of [env.ProgramFiles, env['ProgramFiles(x86)'], 'C:\\Program Files', 'C:\\Program Files (x86)']) {
      candidates.push(
        ...directoriesUnder(path.join(base, 'Eclipse Adoptium'), isJdk17),
        ...directoriesUnder(path.join(base, 'Java'), isJdk17),
      );
    }
  } else if (process.platform === 'darwin') {
    candidates.push(
      ...directoriesUnder('/Library/Java/JavaVirtualMachines', isJdk17).map((dir) =>
        path.join(dir, 'Contents', 'Home'),
      ),
      '/Applications/Android Studio.app/Contents/jbr/Contents/Home',
    );
  } else {
    for (const base of ['/usr/lib/jvm', '/opt/java', path.join(env.HOME || '', '.gradle', 'jdks')]) {
      candidates.push(...directoriesUnder(base, (name) => /^(java|jdk)-17/i.test(name)));
    }
  }

  return [...new Set(candidates)].find((home) => javaMajor(home) === 17) ?? null;
}

const sdk = findAndroidSdk();
if (!sdk) {
  console.error('Android SDK not found. Install Android Studio, or set ANDROID_HOME to your SDK folder.');
  process.exit(1);
}
env.ANDROID_HOME = sdk;
env.ANDROID_SDK_ROOT = sdk;
console.log(`Android SDK: ${sdk}`);

const jdk = findJdk17();
if (jdk) {
  env.JAVA_HOME = jdk;
  console.log(`Java: ${jdk} (17)`);
} else if (env.JAVA_HOME) {
  console.log(`Java: using JAVA_HOME (${env.JAVA_HOME}); JDK 17 was not found.`);
}

const wrapper = path.join(androidDir, process.platform === 'win32' ? 'gradlew.bat' : 'gradlew');
if (!existsSync(wrapper)) {
  console.error(`Gradle wrapper not found: ${wrapper}`);
  process.exit(1);
}

const options = { cwd: androidDir, env, stdio: 'inherit', windowsHide: true };
const result =
  process.platform === 'win32'
    ? spawnSync(wrapper, tasks, { ...options, shell: true })
    : spawnSync(wrapper, tasks, options);

if (result.error) {
  console.error(result.error.message);
  process.exit(1);
}

if (result.status === 0) {
  const apkByTask = {
    assembleDebug: path.join(androidDir, 'app', 'build', 'outputs', 'apk', 'debug', 'app-debug.apk'),
    assembleRelease: path.join(androidDir, 'app', 'build', 'outputs', 'apk', 'release', 'app-release.apk'),
  };
  for (const task of tasks) {
    const apk = apkByTask[task];
    if (apk && existsSync(apk)) console.log(`\nAPK: ${path.relative(root, apk)}`);
  }
}

process.exit(result.status ?? 1);
