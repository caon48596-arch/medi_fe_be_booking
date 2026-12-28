const { execSync, spawn } = require('child_process');
const path = require('path');

const rootDir = path.resolve(__dirname, '..');

function runSync(cmd, label) {
  console.log(`[DEV:LOCAL] ${label}...`);
  execSync(cmd, { cwd: rootDir, stdio: 'inherit' });
}

try {
  runSync('docker compose up -d postgres redis', 'Starting PostgreSQL & Redis containers');
  try {
    runSync(
      'docker compose stop backend frontend',
      'Stopping Docker backend/frontend to free ports 8080/80'
    );
  } catch {
    // Ignore if containers are not running
  }
} catch (err) {
  console.error('[DEV:LOCAL] Failed to prepare Docker services:', err.message);
  process.exit(1);
}

console.log('[DEV:LOCAL] Launching local Backend (localhost DB/Redis) & Frontend...');
const env = {
  ...process.env,
  DB_HOST: process.env.DB_HOST || 'localhost',
  REDIS_HOST: process.env.REDIS_HOST || 'localhost',
};

const child = spawn('npx concurrently -k -p "[{name}]" -n "BACKEND,FRONTEND" -c "cyan.bold,magenta.bold" "npm:dev:backend" "npm:dev:frontend"', {
  cwd: rootDir,
  stdio: 'inherit',
  shell: true,
  env,
});

child.on('exit', (code) => process.exit(code || 0));
process.on('SIGINT', () => child.kill('SIGINT'));
process.on('SIGTERM', () => child.kill('SIGTERM'));
