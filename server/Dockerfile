FROM node:20-bookworm-slim

# better-sqlite3 原生模块编译所需（无预编译时兜底）
RUN apt-get update && apt-get install -y python3 make g++ && rm -rf /var/lib/apt/lists/*

WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY tsconfig.json ./
COPY src ./src
RUN npm run build

ENV PORT=8080
ENV DB_PATH=/data/nuanban.db
EXPOSE 8080
CMD ["node", "dist/src/index.js"]
