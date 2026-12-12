import path from 'node:path';
import { defineConfig, loadEnv } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig(({ mode }) => {
  const rootEnvDir = path.resolve(process.cwd(), '..');
  const env = loadEnv(mode, rootEnvDir, '');
  const backendTarget = env.VITE_BACKEND_TARGET || 'http://127.0.0.1:8080';

  const proxyRoutes = [
    '/api',
    '/health',
    '/user',
    '/doctor',
    '/doctor-slots',
    '/appointment',
    '/medical-records',
  ];

  const proxyConfig = Object.fromEntries(
    proxyRoutes.map((route) => [
      route,
      {
        target: backendTarget,
        changeOrigin: true,
      },
    ])
  );

  return {
    envDir: '..',
    plugins: [react()],
    server: {
      host: true,
      port: 5173,
      proxy: proxyConfig,
    },
    preview: {
      host: true,
      port: 4173,
      proxy: proxyConfig,
    },
  };
});
