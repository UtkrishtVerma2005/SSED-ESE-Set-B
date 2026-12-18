# Online Food Ordering System ("Campus Eats") — SSED ESE Set B

Deployment, containerization, Kubernetes orchestration, Prometheus monitoring, Grafana dashboarding, and alerting for the **Online Food Ordering System** (`Campus Eats`).

## Student & Submission Details

| Field | Value |
|---|---|
| **Name** | Utkrisht Verma |
| **University Roll Number** | `202401100400204` |
| **GitHub Fork** | https://github.com/UtkrishtVerma2005/SSED-ESE-Set-B |
| **Upstream Repository** | https://github.com/atindeRR/SSED-ESE-Set-B |
| **Practical Report PDF** | [SSED_ESE_Set_B_Practical_Report.pdf](SSED_ESE_Set_B_Practical_Report.pdf) |
| **Backend Docker Image** | `utkrisht1234/food-ordering-backend:1.0` (built locally, 373 MB) |
| **Frontend Docker Image** | `utkrisht1234/food-ordering-frontend:1.0` (built locally, 73.9 MB) |

---

## Project Structure

```text
.
├── .env.example
├── docker-compose.yml
├── SSED_ESE_Set_B_Practical_Report.pdf
├── backend/
│   ├── .dockerignore
│   ├── Dockerfile                     # Multi-stage Maven + Eclipse Temurin 17 JRE Alpine build
│   ├── pom.xml                        # Spring Boot 3.3.5 + Actuator + Micrometer Prometheus + MySQL JDBC
│   └── src/main/...
│       ├── java/edu/lab/food/
│       │   ├── FoodApiApplication.java
│       │   └── MenuController.java    # /api/menu, /api/orders (MySQL persisted), /api/health, /health, /api/simulate-error
│       └── resources/
│           └── application.properties # Env-configured MySQL, probes, and Prometheus histogram buckets
├── frontend/
│   ├── .dockerignore
│   ├── Dockerfile                     # Multi-stage Node 20 Alpine Angular 18 build + Nginx 1.27 Alpine
│   ├── nginx.conf                     # Serves SPA & proxies /api/ and /actuator/ to backend:8080
│   └── src/...                        # Campus Eats Angular 18 standalone UI
├── k8s/
│   ├── 00-namespace.yaml              # Namespace: food-ordering
│   ├── 01-configmap.yaml              # ConfigMap: food-config (Service DNS, port, DB name)
│   ├── 02-secret.yaml                 # Secret: food-secret (MySQL credentials)
│   ├── 03-database-pvc.yaml           # PVC: mysql-pvc (1Gi ReadWriteOnce)
│   ├── 04-database.yaml               # MySQL 8.0 Deployment + ClusterIP Service (mysql:3306)
│   ├── 05-backend.yaml                # Backend Deployment (/health probes, resource limits) + ClusterIP (backend:8080)
│   ├── 06-frontend.yaml               # Frontend Deployment + NodePort Service (30080 -> 80)
│   ├── 07-ingress.yaml                # Ingress routing /api, /actuator -> backend, / -> frontend
│   └── monitoring/
│       ├── 00-monitoring-namespace.yaml # Namespace: monitoring
│       ├── 01-kube-state-metrics.yaml   # kube-state-metrics + RBAC for Pod readiness metrics
│       ├── 02-prometheus.yaml           # Prometheus Deployment + ConfigMap + NodePort (30090)
│       └── 03-grafana.yaml              # Grafana Deployment + provisioned datasource/dashboard/alert + NodePort (30300)
├── prometheus/
│   ├── prometheus.yml                 # Cluster scrape config (backend.food-ordering.svc.cluster.local:8080)
│   └── prometheus-compose.yml         # Local Docker Compose scrape config (backend:8080)
├── grafana/
│   ├── datasource-prometheus.yaml     # Kubernetes Prometheus datasource provisioning
│   ├── datasource-compose.yaml        # Docker Compose Prometheus datasource provisioning
│   ├── dashboard-provider.yaml        # Grafana file dashboard provider
│   ├── food-ordering-dashboard.json   # Dashboard export: Food Ordering Application Performance
│   ├── alert-rule-latency.yaml        # Alert rule provisioning (p95 > 1s for 2m + min traffic guard)
│   └── alert-rule-latency.json        # Alert rule JSON export
└── screenshots/
    ├── lab_1/                         # Q1 screenshots (Docker/kind, K8s pods/services/PVC, DNS, UI & MySQL)
    └── lab_2/                         # Q2 screenshots (monitoring pods, targets UP, PromQL, Grafana dashboard & alert)
```

---

## Q1 — Containerization & Kubernetes Deployment

### 1. Build Multi-Stage Docker Images

Both images use multi-stage Docker builds ([backend/Dockerfile](backend/Dockerfile) and [frontend/Dockerfile](frontend/Dockerfile)):

```powershell
docker build -t utkrisht1234/food-ordering-backend:1.0 ./backend
docker build -t utkrisht1234/food-ordering-frontend:1.0 ./frontend
```

### 2. Local Verification with Docker Compose

```powershell
# Application stack (MySQL + Spring Boot Backend + Angular/Nginx Frontend)
docker compose up -d --build

# Optional local monitoring stack
docker compose --profile monitoring up -d --build
```

- **Local Compose Frontend URL**: `http://localhost:4200`
- **Local Compose Backend Health**: `http://localhost:8080/health` and `http://localhost:8080/api/health`

### 3. Load Local Images into Docker Desktop `kind` & Deploy to Kubernetes

When using Docker Desktop in `kind` mode without pushing to a remote registry, load the local images directly into the `k8s.io` containerd runtime:

```powershell
docker save -o q1-images.tar utkrisht1234/food-ordering-backend:1.0 utkrisht1234/food-ordering-frontend:1.0 mysql:8.0
cmd.exe /c "docker exec -i desktop-control-plane ctr --namespace=k8s.io images import --platform linux/amd64 - < q1-images.tar"
```

*(For remote clusters, push `utkrisht1234/food-ordering-backend:1.0` and `utkrisht1234/food-ordering-frontend:1.0` to Docker Hub after signing in as `utkrisht1234`.)*

Apply the Q1 Kubernetes manifests (`food-ordering` namespace):

```powershell
kubectl apply -f k8s/00-namespace.yaml
kubectl apply -f k8s/
```

### 4. Q1 Verification Commands & URLs

```powershell
kubectl get nodes -o wide
kubectl get pods,svc,pvc,ingress -n food-ordering -o wide
kubectl exec -n food-ordering deploy/frontend -- getent hosts backend.food-ordering.svc.cluster.local mysql.food-ordering.svc.cluster.local
kubectl exec -n food-ordering deploy/frontend -- wget -qO- http://backend.food-ordering.svc.cluster.local:8080/api/health
kubectl exec -n food-ordering deploy/mysql -- mysql -ufood -pchange-me -e "SELECT id, order_id, items_summary, created_at FROM food.demo_orders;"
```

- **Frontend (NodePort inside kind node)**: `http://127.0.0.1:30080`
- **Frontend (Host Access via Port-Forward)**:
  ```powershell
  kubectl port-forward -n food-ordering svc/frontend 8081:80
  ```
  Then open `http://localhost:8081`. *(Docker Desktop kind mode publishes only API port `6443` onto host `127.0.0.1`, so `kubectl port-forward` is used for Windows browser access.)*
- **Frontend (Ingress manifest)**: [k8s/07-ingress.yaml](k8s/07-ingress.yaml) (`food-ordering.local`).
- **Verified Endpoints**:
  - `GET /api/menu` — returns demo food menu (`Margherita Pizza`, `Veg Burger`, `Pasta Alfredo`)
  - `POST /api/orders` — places a demo order and persists it in MySQL (`food.demo_orders`)
  - `GET /api/orders` — lists persisted orders from MySQL
  - `GET /health` & `GET /api/health` — liveness/readiness probe & DB health check (`{"status":"ok","database":"connected"}`)

---

## Q2 — Performance Monitoring, Grafana Dashboard & Alerting

### 1. Deploy Monitoring Stack (`monitoring` Namespace)

```powershell
kubectl apply -f k8s/monitoring/00-monitoring-namespace.yaml
kubectl apply -f k8s/monitoring/
kubectl get pods,svc -n monitoring -o wide
```

- **Spring Boot Prometheus Endpoint** (via frontend proxy): `http://localhost:8081/actuator/prometheus`
- **Prometheus UI** (`NodePort: 30090` / Port-Forward):
  ```powershell
  kubectl port-forward -n monitoring svc/prometheus 9091:9090
  ```
  Open `http://localhost:9091` (Targets: `http://localhost:9091/targets`)
- **Grafana UI** (`NodePort: 30300` / Port-Forward, credentials `admin` / `admin`):
  ```powershell
  kubectl port-forward -n monitoring svc/grafana 3001:3000
  ```
  Open `http://localhost:3001`

### 2. Required PromQL Queries & Verified Values

1. **HTTP Request Rate**:
   ```promql
   sum(rate(http_server_requests_seconds_count[5m]))
   ```
   Observed: `0.1927 req/s` (baseline), `0.800 req/s` (peak during load).
2. **95th Percentile HTTP Response Latency** (histograms enabled via `management.metrics.distribution.percentiles-histogram.http.server.requests=true`):
   ```promql
   histogram_quantile(
     0.95,
     sum by (le) (
       rate(http_server_requests_seconds_bucket[5m])
     )
   )
   ```
   Observed: `0.0149 s` (normal), `1.39 s` (controlled delay test).
3. **HTTP 5xx Response Rate**:
   ```promql
   sum(rate(http_server_requests_seconds_count{status=~"5.."}[5m]))
   ```
   Observed: `0.0255 req/s` during controlled HTTP 500 testing.
4. **Backend Pod Readiness (`kube-state-metrics`)**:
   ```promql
   sum(kube_pod_status_ready{namespace="food-ordering", pod=~"backend-.*", condition="true"})
   ```
   Observed: `1` (after configuring `honor_labels: true` on `kube-state-metrics` in [prometheus/prometheus.yml](prometheus/prometheus.yml)).

### 3. Grafana Dashboard (`Food Ordering Application Performance`)

Provisioned from [food-ordering-dashboard.json](grafana/food-ordering-dashboard.json):

1. **HTTP Request Rate Over Time** (`timeseries`, `reqps`)
2. **95th Percentile HTTP Response Latency** (`timeseries`, `s`, with 1s threshold line)
3. **HTTP 5xx Response Rate** (`timeseries`, `reqps`)
4. **Backend Pod Availability & Readiness** (`stat`, Ready Pods & Desired Replicas)

### 4. Grafana Alert Rule (`High P95 HTTP Response Latency (> 1s for 2m)`)

Configured in [alert-rule-latency.yaml](grafana/alert-rule-latency.yaml) and [alert-rule-latency.json](grafana/alert-rule-latency.json):

- **Rule Name**: `High P95 HTTP Response Latency (> 1s for 2m)`
- **Evaluation Interval / Pending Duration**: Evaluated every `30s`, fires after `2m` (`for: 2m`).
- **Condition & False-Alert Protection**:
  ```promql
  histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket{uri!~"/health|/actuator.*"}[2m])))
  and
  (sum(rate(http_server_requests_seconds_count{uri!~"/health|/actuator.*"}[2m])) >= 0.05)
  ```
  - Threshold: `Is above 1` second.
  - Excludes `/health` and `/actuator.*` probes and applies a minimum-traffic guard (`>= 0.05 req/s`) with `noDataState: OK` and `execErrState: OK` so idle periods resolve cleanly to `Normal` (`OK`).
- **Controlled Verification Commands**:
  ```powershell
  # Trigger HTTP 500 errors for Query 3 verification
  for ($i=0; $i -lt 5; $i++) { try { Invoke-WebRequest -Uri "http://localhost:8081/api/simulate-error" -UseBasicParsing } catch {} }

  # Trigger >1s API latency for 2+ minutes to verify Grafana alert Firing state
  for ($i=0; $i -lt 95; $i++) { Invoke-RestMethod "http://localhost:8081/api/menu?delayMs=1350" | Out-Null; Start-Sleep -Milliseconds 150 }
  ```

---

## Screenshots & Evidence

### Q1 Evidence (`screenshots/lab_1/`)
- [Docker Images & Kind Containerd Import](screenshots/lab_1/01_docker_images_and_kind_import.png)
- [Kubernetes Pods, Services, PVC & Ingress](screenshots/lab_1/01_k8s_pods_svc_pvc_ingress.png)
- [Kubernetes Service DNS & MySQL Persistence](screenshots/lab_1/02_k8s_dns_and_mysql_persistence.png)
- [Campus Eats Menu UI (Kubernetes)](screenshots/lab_1/04_k8s_campus_eats_menu_ui.png)
- [Campus Eats Order Confirmation (Kubernetes)](screenshots/lab_1/05_k8s_campus_eats_order_placed.png)
- [Persisted Orders API JSON](screenshots/lab_1/06_k8s_orders_persisted_api.png)

### Q2 Evidence (`screenshots/lab_2/`)
- [Monitoring Namespace Pods & Services](screenshots/lab_2/00_k8s_monitoring_pods_svc.png)
- [Spring Boot /actuator/prometheus Histogram Buckets](screenshots/lab_2/02_k8s_actuator_prometheus_buckets.png)
- [Prometheus Targets UP](screenshots/lab_2/03_prometheus_targets_up.png)
- [PromQL Query 1 — Request Rate](screenshots/lab_2/01_promql_http_request_rate.png)
- [PromQL Query 2 — p95 Latency](screenshots/lab_2/02_promql_p95_latency.png)
- [PromQL Query 3 — 5xx Error Rate](screenshots/lab_2/03_promql_http_5xx_rate.png)
- [Grafana Dashboard — Food Ordering Application Performance](screenshots/lab_2/01_grafana_food_ordering_dashboard.png)
- [Grafana Alert Rule — Normal / Recovered State](screenshots/lab_2/01_grafana_alert_normal_recovered.png)
- [Grafana Alert Rule — Firing State](screenshots/lab_2/02_grafana_alert_firing.png)
- [Grafana Alert Rule — Firing Detail & Traffic Guard](screenshots/lab_2/03_grafana_alert_rule_firing_detail.png)
