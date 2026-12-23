# ERP System

An ERP for a small or medium-sized company: CRM, sales, purchasing, inventory, manufacturing, finance, HR and payroll.

- **Backend:** Java 21, Spring Boot 4, PostgreSQL 16, Flyway
- **Frontend:** React 19, Vite

## Start with Docker

```bash
cp .env.example .env
```

```bash
docker compose up --build
```

Open <http://localhost:3000>. `.env.example` loads a sample company, and every demo login has the password `demo1234`:

| User | Works in |
|---|---|
| `admin` | everything |
| `sales` | leads, customers, sales orders |
| `buyer` | purchase orders, but cannot approve them |
| `manager` | purchase orders, including approval |
| `warehouse` | stock, receipts, shipments |
| `production` | bills of materials, work orders |
| `accountant` | invoices, payments, ledger, reports |
| `hr` | employees, leave, attendance, payroll |

For real use, set `ERP_DEMO_DATA=false`, a strong `POSTGRES_PASSWORD` and an `ERP_JWT_SECRET` **before the first start**, and serve the site over HTTPS with `ERP_SECURE_COOKIES=true`.

## Start for development

You need Java 21, Maven, Node 22 and PostgreSQL. Create the databases once, as a PostgreSQL superuser:

```sql
create role erp login password 'erp';
create database erp owner erp;
create database erp_test owner erp;
```

```bash
cd backend && ERP_DEMO_DATA=true mvn spring-boot:run
```

```bash
cd frontend && npm install && npm run dev
```

Open <http://localhost:5173>. The API documentation is at <http://localhost:8080/swagger-ui.html>.

Run the backend tests with `mvn test`. They **erase** the test database (`ERP_TEST_DB_URL`, by default `erp_test`) and refuse to run on a database whose name does not contain `test`. Check the frontend with `npm run lint`.

## What it does

| Module | Main features |
|---|---|
| CRM | Pipeline board, activities, turning a lead into a customer |
| Sales | Orders, credit limits, partial shipments, invoices |
| Purchasing | Orders with separate approval, partial receipts, supplier bills |
| Inventory | Several warehouses, moving average cost, adjustments, transfers, low-stock warnings |
| Manufacturing | Bills of materials, work orders, material and overhead costing |
| Finance | Chart of accounts, journal, payments, income statement, balance sheet, trial balance, account ledger, aging, period closing |
| People | Employees, departments, leave with balances, attendance, monthly payroll |
| Administration | Users, roles with permissions, audit log, company settings |

### How documents reach the ledger

Users never post these entries themselves:

| Event | Debit | Credit |
|---|---|---|
| Goods received | Inventory | Goods received not invoiced |
| Supplier bill | Goods received not invoiced, input tax | Accounts payable |
| Goods shipped | Cost of goods sold | Inventory |
| Customer invoice | Accounts receivable | Sales, output tax |
| Payment received / made | Bank / accounts payable | Accounts receivable / bank |
| Production started | Work in progress | Inventory |
| Production completed | Inventory | Work in progress, overhead applied |
| Payroll posted | Salaries | Wages payable, payroll tax payable |

Posted entries are never changed. Voiding a document posts a reversal. Control accounts (receivables, payables, inventory and so on) cannot be used in manual entries, so they always match their documents; the tests check this after every scenario.

## Code layout

```
backend/src/main/java/com/erp
  security, admin     login, permissions, users, audit log
  finance             Ledger: the only class that writes journal entries
  inventory           StockService: the only class that changes stock
  trade               sales and purchase orders, which share OrderService
  billing             invoices, bills, payments
  manufacturing, crm, hr, partner, reporting
  setup               first administrator, demo data
backend/src/main/resources/db/migration   database schema
frontend/src
  components          table, form, lookup, dialogs
  pages               one file per module
```

## Limits

- One company and one currency. No exchange rates.
- No returns or credit notes. An unpaid invoice can be voided, and stock corrected with an adjustment.
- Tax is a percentage per line, and payroll tax a flat percentage per employee. Local tax rules and filings are not covered.
- Working days are Monday to Friday; public holidays are not known.
- No email sending and no file attachments.
