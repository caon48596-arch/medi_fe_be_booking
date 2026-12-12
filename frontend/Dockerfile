# Stage 1: Build React Vite Frontend
FROM node:20-alpine AS build
WORKDIR /app

ARG VITE_API_URL=
ENV VITE_API_URL=${VITE_API_URL}

COPY package*.json ./
RUN npm ci || npm install
COPY . ./
RUN npm run build

# Stage 2: Production Nginx Reverse Proxy & Static Server (EC2 Ready)
FROM nginx:1.27-alpine

# Chỉ thay thế biến ${BACKEND_UPSTREAM}, giữ nguyên các biến nội bộ của Nginx ($host, $uri, $http_cookie...)
ENV BACKEND_UPSTREAM=http://backend:8080
ENV NGINX_ENVSUBST_FILTER=^BACKEND_

COPY --from=build /app/dist /usr/share/nginx/html
COPY nginx.conf /tmp/nginx.conf
RUN mkdir -p /etc/nginx/templates && \
    sed 's|http://backend:8080|${BACKEND_UPSTREAM}|g' /tmp/nginx.conf > /etc/nginx/templates/default.conf.template && \
    rm /tmp/nginx.conf

EXPOSE 80

HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
    CMD wget --no-verbose --tries=1 --spider http://127.0.0.1:80/ || exit 1

CMD ["nginx", "-g", "daemon off;"]
