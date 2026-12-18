# Vehicle Service Center - Simple Backend Copy

This folder is a separate, simplified copy of the Vehicle Service Center project.
The React frontend and the database scripts are copied unchanged. Only the Java
backend was rewritten in a flat, beginner-friendly style.

The HTTP API is the same, so the existing frontend works without any changes.

## Folder layout

```
VehicleServiceCenter-Simple/
├── pom.xml
├── frontend/                  copied unchanged (dist/ is already built)
├── database/                  copied unchanged (schema.sql, sample_data.sql)
├── src/main/resources/
│   ├── application.properties         local MySQL settings (not committed)
│   └── application.properties.example
└── src/main/java/com/vsc/     the whole backend in ONE package
    ├── Main.java              starts the server and opens the browser
    ├── ApiServer.java         HTTP server, JSON in/out, CORS, error handling
    ├── Router.java            maps URL + method to a handler
    ├── ApiRequest.java        reads path/query/body values
    ├── ApiResponse.java       wrapper for "201 Created"
    ├── ApiError.java          friendly 400/404/409 errors
    ├── Json.java              tiny JSON reader/writer (no library)
    ├── Database.java          opens JDBC connections to MySQL
    ├── Helpers.java           text checks and BigDecimal money helpers
    ├── StaticFiles.java       serves frontend/dist (React app)
    ├── CustomerApi.java       /api/customers
    ├── VehicleApi.java        /api/vehicles
    ├── MechanicApi.java       /api/mechanics
    ├── ServiceApi.java        /api/services
    ├── PartApi.java           /api/parts
    ├── JobApi.java            /api/jobs
    ├── InvoiceApi.java        /api/invoices
    └── DashboardApi.java      /api/dashboard
```

Every `*Api` class has a `register(Router)` method that wires its URLs, and
small private static methods that run plain SQL with `PreparedStatement` and
build the JSON response. There are no service/DAO/model layers to jump through.

## Run it

Prerequisites: JDK 21, Maven, MySQL with `database/schema.sql` (and optionally
`database/sample_data.sql`) loaded, and your MySQL username/password in
`src/main/resources/application.properties`.

```bash
mvn clean compile
mvn exec:java
```

Open http://localhost:8080. The Java server also serves the already-built UI in
`frontend/dist`.

Useful options:

```bash
mvn exec:java -Dexec.args="--no-open"   # do not open the browser
mvn exec:java -Dvsc.port=9090           # use another port
```

Frontend development mode (optional):

```bash
cd frontend
npm install
npm run dev        # http://localhost:5173, proxies /api to :8080
```
