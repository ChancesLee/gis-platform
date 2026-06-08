# GIS Platform Frontend

Vue 前端源码目录。

开发模式：

```bash
npm install
npm run dev
```

默认访问：

```text
http://localhost:5173
```

Vite 会把 `/api` 和 `/actuator` 代理到 `http://localhost:8080`。

一体化部署：

```bash
npm run build
```

构建产物输出到：

```text
../src/main/resources/static
```

后端仍按 Spring Boot 静态资源方式发布页面。`emptyOutDir=false`，保留现有 `vendor` 与 `assets` 离线资源。
