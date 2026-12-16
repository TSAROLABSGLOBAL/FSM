/** @type {import('next').NextConfig} */
const distDir = process.env.NEXT_DIST_DIR?.trim() || '.next'

const nextConfig = {
  env: {
    NEXT_PUBLIC_API_GATEWAY_URL: process.env.NEXT_PUBLIC_API_GATEWAY_URL || 'http://localhost:8002',
    NEXT_PUBLIC_PROCESS_ENGINE_URL: process.env.NEXT_PUBLIC_PROCESS_ENGINE_URL || 'http://localhost:8100',
    NEXT_PUBLIC_WFM_BACKEND_URL: process.env.NEXT_PUBLIC_WFM_BACKEND_URL || 'http://localhost:8080'
  },
  eslint: {
    ignoreDuringBuilds: true,
  },
  typescript: {
    ignoreBuildErrors: true,
  },
  images: {
    unoptimized: true,
  },
  serverExternalPackages: ['bpmn-js'],
  distDir
}

export default nextConfig
