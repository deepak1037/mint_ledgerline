FROM node:22-alpine
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --omit=dev --no-audit --no-fund
COPY server.js ./
ENV PORT=8787 LEDGERLINE_STORE=/data/items.json.enc
VOLUME /data
EXPOSE 8787
USER node
CMD ["node", "server.js"]
