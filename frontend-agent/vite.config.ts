import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig({
  plugins: [react()],
  server: {
    // 기존 frontend(3000)와 겹치지 않도록 별도 포트 사용.
    port: 3002,
  },
});
