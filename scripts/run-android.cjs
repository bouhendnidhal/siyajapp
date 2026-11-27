const fs = require('node:fs');
const path = require('node:path');
const { spawn } = require('node:child_process');

const env = { ...process.env };

if (process.platform === 'win32') {
  const studioJbr = path.join(
    env.ProgramFiles || 'C:\\Program Files',
    'Android',
    'Android Studio',
    'jbr',
  );
  if (!env.JAVA_HOME && fs.existsSync(path.join(studioJbr, 'bin', 'java.exe'))) {
    env.JAVA_HOME = studioJbr;
  }

  const localSdk = path.join(env.LOCALAPPDATA || '', 'Android', 'Sdk');
  if (!env.ANDROID_HOME && fs.existsSync(localSdk)) {
    env.ANDROID_HOME = localSdk;
  }

  const pathKey = Object.keys(env).find(key => key.toLowerCase() === 'path') || 'Path';
  const searchPaths = [];
  if (env.JAVA_HOME) {
    searchPaths.push(path.join(env.JAVA_HOME, 'bin'));
  }
  if (env.ANDROID_HOME) {
    searchPaths.push(path.join(env.ANDROID_HOME, 'platform-tools'));
    searchPaths.push(path.join(env.ANDROID_HOME, 'emulator'));
  }
  env[pathKey] = [...searchPaths, env[pathKey] || ''].join(path.delimiter);
}

const cli = path.join(__dirname, '..', 'node_modules', 'react-native', 'cli.js');
const child = spawn(process.execPath, [cli, 'run-android', ...process.argv.slice(2)], {
  env,
  stdio: 'inherit',
});

child.on('error', error => {
  console.error(error.message);
  process.exitCode = 1;
});

child.on('exit', code => {
  process.exitCode = code ?? 1;
});
