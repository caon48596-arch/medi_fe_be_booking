const { spawn, execSync } = require('child_process');
const fs = require('fs');
const path = require('path');

const rootDir = path.resolve(__dirname, '..');
const isWin = process.platform === 'win32';

function loadDotEnv(filePath) {
  if (!fs.existsSync(filePath)) return {};
  const loaded = {};
  const lines = fs.readFileSync(filePath, 'utf8').split(/\r?\n/);
  for (const rawLine of lines) {
    const line = rawLine.trim();
    if (!line || line.startsWith('#')) continue;
    const eqIndex = line.indexOf('=');
    if (eqIndex <= 0) continue;
    const key = line.slice(0, eqIndex).trim();
    let val = line.slice(eqIndex + 1).trim();
    if ((val.startsWith('"') && val.endsWith('"')) || (val.startsWith("'") && val.endsWith("'"))) {
      val = val.slice(1, -1);
    }
    if (process.env[key] === undefined) {
      loaded[key] = val;
    }
  }
  return loaded;
}

const dotEnvVars = loadDotEnv(path.join(rootDir, '.env'));

let wslKeeper = null;
if (isWin) {
  try {
    execSync('wsl -d Ubuntu bash -c "sudo service postgresql start && sudo service redis-server start"', {
      stdio: 'ignore',
      timeout: 10000,
    });
    wslKeeper = spawn('wsl', ['-d', 'Ubuntu', 'sleep', 'infinity'], { stdio: 'ignore' });
  } catch (err) {
    console.warn('[BACKEND] Note on auto-starting WSL services:', err.message);
  }
}

const cmd = isWin ? 'mvnw.cmd' : './mvnw';
const child = spawn(`${cmd} spring-boot:run`, {
  cwd: rootDir,
  stdio: 'inherit',
  shell: true,
  env: {
    ...dotEnvVars,
    ...process.env,
    JAVA_TOOL_OPTIONS: '-Duser.timezone=UTC',
  },
});

const cleanup = (code) => {
  if (wslKeeper) {
    try {
      wslKeeper.kill();
    } catch (e) {}
  }
  process.exit(code || 0);
};

child.on('exit', cleanup);
process.on('SIGINT', () => cleanup(0));
process.on('SIGTERM', () => cleanup(0));

