# Use Node.js 20-slim for better stability and performance
FROM node:20-slim AS base

# Install dependencies needed for native modules
RUN apt-get update && apt-get install -y \
    libc6 \
    python3 \
    make \
    g++ \
    && rm -rf /var/lib/apt/lists/*

# Set the working directory in the container
WORKDIR /app

# Copy package files
COPY package*.json ./

# Install dependencies using npm
RUN npm install

# Copy the rest of the application code
COPY . .

# Build-time env for Next.js (NEXT_PUBLIC_* are inlined at build time)
# Pass as build-args when building for cloud so auth and API point to deployed backend
ARG NEXT_PUBLIC_AZURE_CLIENT_ID
ARG NEXT_PUBLIC_AZURE_TENANT_ID
ARG NEXT_PUBLIC_REDIRECT_URI
ARG NEXT_PUBLIC_AUTH_SERVICE_URL
# Backend service URLs (required in cloud; optional for local — fallback to localhost in api.ts)
ARG NEXT_PUBLIC_API_GATEWAY_URL
ARG NEXT_PUBLIC_VENDOR_SERVICE_URL
ARG NEXT_PUBLIC_ORDER_SERVICE_URL
ARG NEXT_PUBLIC_PROCESS_SERVICE_URL
ARG NEXT_PUBLIC_SCHEDULER_SERVICE_URL
ARG NEXT_PUBLIC_TASK_SERVICE_URL
ARG NEXT_PUBLIC_BPMN_BACKEND_URL
# Enterprise: when "true", browser calls same-origin /api/backend/* and server proxies to internal URLs (backends stay VNet-only)
ARG NEXT_PUBLIC_USE_BACKEND_PROXY
# URL to open Paperless-ngx in browser (e.g. "Open Paperless" button); set in cloud to deployed Paperless FQDN
ARG NEXT_PUBLIC_PAPERLESS_UI_URL

ENV NEXT_PUBLIC_AZURE_CLIENT_ID=${NEXT_PUBLIC_AZURE_CLIENT_ID}
ENV NEXT_PUBLIC_AZURE_TENANT_ID=${NEXT_PUBLIC_AZURE_TENANT_ID}
ENV NEXT_PUBLIC_REDIRECT_URI=${NEXT_PUBLIC_REDIRECT_URI}
ENV NEXT_PUBLIC_AUTH_SERVICE_URL=${NEXT_PUBLIC_AUTH_SERVICE_URL}
ENV NEXT_PUBLIC_API_GATEWAY_URL=${NEXT_PUBLIC_API_GATEWAY_URL}
ENV NEXT_PUBLIC_VENDOR_SERVICE_URL=${NEXT_PUBLIC_VENDOR_SERVICE_URL}
ENV NEXT_PUBLIC_ORDER_SERVICE_URL=${NEXT_PUBLIC_ORDER_SERVICE_URL}
ENV NEXT_PUBLIC_PROCESS_SERVICE_URL=${NEXT_PUBLIC_PROCESS_SERVICE_URL}
ENV NEXT_PUBLIC_SCHEDULER_SERVICE_URL=${NEXT_PUBLIC_SCHEDULER_SERVICE_URL}
ENV NEXT_PUBLIC_TASK_SERVICE_URL=${NEXT_PUBLIC_TASK_SERVICE_URL}
ENV NEXT_PUBLIC_BPMN_BACKEND_URL=${NEXT_PUBLIC_BPMN_BACKEND_URL}
ENV NEXT_PUBLIC_USE_BACKEND_PROXY=${NEXT_PUBLIC_USE_BACKEND_PROXY}
ENV NEXT_PUBLIC_PAPERLESS_UI_URL=${NEXT_PUBLIC_PAPERLESS_UI_URL}

# Optional SSO: allow empty Azure vars (Microsoft sign-in stays disabled).
# If one of client/tenant is provided without the other, fail fast to avoid partial config.
RUN if [ -n "$NEXT_PUBLIC_AZURE_CLIENT_ID" ] && [ -z "$NEXT_PUBLIC_AZURE_TENANT_ID" ]; then \
  echo "ERROR: NEXT_PUBLIC_AZURE_CLIENT_ID is set but NEXT_PUBLIC_AZURE_TENANT_ID is missing."; \
  exit 1; \
elif [ -z "$NEXT_PUBLIC_AZURE_CLIENT_ID" ] && [ -n "$NEXT_PUBLIC_AZURE_TENANT_ID" ]; then \
  echo "ERROR: NEXT_PUBLIC_AZURE_TENANT_ID is set but NEXT_PUBLIC_AZURE_CLIENT_ID is missing."; \
  exit 1; \
fi

# Confirm Azure SSO build args were received (so you can verify when building)
RUN echo "Azure SSO build args: CLIENT_ID=$(echo $NEXT_PUBLIC_AZURE_CLIENT_ID | cut -c1-8)..., REDIRECT_URI=$NEXT_PUBLIC_REDIRECT_URI"

# Build the Next.js application
# Use CI=true to prevent interactive prompts or telemetry stalls
ENV CI=true
RUN npm run build

# Production stage
FROM node:20-slim AS production

# Install dependencies needed for native modules
RUN apt-get update && apt-get install -y \
    libc6 \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app

# Copy package files
COPY package*.json ./

# Install only production dependencies
RUN npm install --production

# Copy built application from build stage
COPY --from=base /app/.next ./.next
COPY --from=base /app/public ./public
COPY --from=base /app/next.config.mjs ./
COPY --from=base /app/package.json ./

# Expose the port the app runs on
EXPOSE 3000

# Start the application
CMD ["npm", "start"]
