import { useQueryClient } from '@tanstack/react-query'
import { lazy, Suspense, useCallback, useEffect, useMemo, useState } from 'react'
import { Navigate, NavLink, Route, Routes, useLocation } from 'react-router-dom'
import { Button, ErrorBox, Loading, Page } from './components/ui'
import { logout, refresh, setSignedOutHandler } from './lib/api'
import { useGet, useToast } from './lib/hooks'
import { SessionContext } from './lib/session'
import Login from './pages/Login'

const page = (load, name) => lazy(() => load().then((m) => ({ default: m[name] })))
const sales = () => import('./pages/Orders')
const billing = () => import('./pages/Invoices')
const inventory = () => import('./pages/Inventory')
const production = () => import('./pages/Manufacturing')
const finance = () => import('./pages/Finance')
const reports = () => import('./pages/Reports')
const people = () => import('./pages/People')
const payroll = () => import('./pages/Payroll')
const admin = () => import('./pages/Admin')
const partners = () => import('./pages/Partners')

const Dashboard = page(() => import('./pages/Dashboard'), 'Dashboard')
const Leads = page(() => import('./pages/Leads'), 'Leads')
const Customers = page(partners, 'Customers')
const Suppliers = page(partners, 'Suppliers')
const OrderList = page(sales, 'OrderList')
const OrderDetail = page(sales, 'OrderDetail')
const OrderEditor = page(sales, 'OrderEditor')
const InvoiceList = page(billing, 'InvoiceList')
const InvoiceDetail = page(billing, 'InvoiceDetail')
const InvoiceEditor = page(billing, 'InvoiceEditor')
const Payments = page(billing, 'Payments')
const Products = page(inventory, 'Products')
const Stock = page(inventory, 'Stock')
const Movements = page(inventory, 'Movements')
const Warehouses = page(inventory, 'Warehouses')
const Categories = page(inventory, 'Categories')
const Boms = page(production, 'Boms')
const WorkOrders = page(production, 'WorkOrders')
const WorkOrderDetail = page(production, 'WorkOrderDetail')
const Accounts = page(finance, 'Accounts')
const Journals = page(finance, 'Journals')
const JournalEditor = page(finance, 'JournalEditor')
const Reports = page(reports, 'Reports')
const Employees = page(people, 'Employees')
const Departments = page(people, 'Departments')
const Leave = page(people, 'Leave')
const Attendance = page(people, 'Attendance')
const PayrollList = page(payroll, 'PayrollList')
const PayrollDetail = page(payroll, 'PayrollDetail')
const Users = page(admin, 'Users')
const Roles = page(admin, 'Roles')
const Audit = page(admin, 'Audit')
const Settings = page(admin, 'Settings')
const Account = page(admin, 'Account')

/** Navigation and access rules in one place. A page opens when the user has any of its permissions. */
const SECTIONS = [
  { items: [{ to: '/', label: 'Dashboard', el: <Dashboard /> }] },
  { title: 'CRM', perms: ['CRM_READ'], items: [{ to: '/leads', label: 'Leads', el: <Leads /> }] },
  {
    title: 'Sales', perms: ['SALES_READ'], items: [
      { to: '/sales-orders', label: 'Sales orders', el: <OrderList kind="sales" /> },
      { to: '/invoices', label: 'Invoices', perms: ['SALES_READ', 'FINANCE_READ'], el: <InvoiceList kind="CUSTOMER" /> },
      { to: '/customers', label: 'Customers', perms: ['SALES_READ', 'CRM_READ', 'FINANCE_READ'], el: <Customers /> },
    ],
  },
  {
    title: 'Purchasing', perms: ['PURCHASE_READ'], items: [
      { to: '/purchase-orders', label: 'Purchase orders', el: <OrderList kind="purchase" /> },
      { to: '/bills', label: 'Bills', perms: ['PURCHASE_READ', 'FINANCE_READ'], el: <InvoiceList kind="SUPPLIER" /> },
      { to: '/suppliers', label: 'Suppliers', perms: ['PURCHASE_READ', 'FINANCE_READ'], el: <Suppliers /> },
    ],
  },
  {
    title: 'Inventory', perms: ['INVENTORY_READ'], items: [
      { to: '/stock', label: 'Stock', el: <Stock /> },
      { to: '/products', label: 'Products', el: <Products /> },
      { to: '/movements', label: 'Movements', el: <Movements /> },
      { to: '/warehouses', label: 'Warehouses', el: <Warehouses /> },
      { to: '/categories', label: 'Categories', el: <Categories /> },
    ],
  },
  {
    title: 'Manufacturing', perms: ['MANUFACTURING_READ'], items: [
      { to: '/work-orders', label: 'Work orders', el: <WorkOrders /> },
      { to: '/boms', label: 'Bills of materials', el: <Boms /> },
    ],
  },
  {
    title: 'Finance', perms: ['FINANCE_READ'], items: [
      { to: '/payments', label: 'Payments', el: <Payments /> },
      { to: '/journals', label: 'Journal', el: <Journals /> },
      { to: '/accounts', label: 'Chart of accounts', el: <Accounts /> },
      { to: '/reports', label: 'Reports', el: <Reports /> },
    ],
  },
  {
    title: 'People', perms: ['HR_READ'], items: [
      { to: '/employees', label: 'Employees', el: <Employees /> },
      { to: '/departments', label: 'Departments', el: <Departments /> },
      { to: '/leave', label: 'Leave', el: <Leave /> },
      { to: '/attendance', label: 'Attendance', el: <Attendance /> },
      { to: '/payroll', label: 'Payroll', perms: ['PAYROLL_READ'], el: <PayrollList /> },
    ],
  },
  {
    title: 'Administration', perms: ['ADMIN'], items: [
      { to: '/users', label: 'Users', el: <Users /> },
      { to: '/roles', label: 'Roles', el: <Roles /> },
      { to: '/audit', label: 'Audit log', el: <Audit /> },
      { to: '/settings', label: 'Company settings', el: <Settings /> },
    ],
  },
]

const HIDDEN = [
  { to: '/sales-orders/new', perms: ['SALES_WRITE'], el: <OrderEditor key="new" kind="sales" /> },
  { to: '/sales-orders/:id', perms: ['SALES_READ'], el: <OrderDetail kind="sales" /> },
  { to: '/sales-orders/:id/edit', perms: ['SALES_WRITE'], el: <OrderEditor kind="sales" /> },
  { to: '/purchase-orders/new', perms: ['PURCHASE_WRITE'], el: <OrderEditor key="new" kind="purchase" /> },
  { to: '/purchase-orders/:id', perms: ['PURCHASE_READ'], el: <OrderDetail kind="purchase" /> },
  { to: '/purchase-orders/:id/edit', perms: ['PURCHASE_WRITE'], el: <OrderEditor kind="purchase" /> },
  { to: '/invoices/new', perms: ['FINANCE_WRITE'], el: <InvoiceEditor kind="CUSTOMER" /> },
  { to: '/invoices/:id', perms: ['SALES_READ', 'FINANCE_READ'], el: <InvoiceDetail /> },
  { to: '/bills/new', perms: ['FINANCE_WRITE'], el: <InvoiceEditor kind="SUPPLIER" /> },
  { to: '/bills/:id', perms: ['PURCHASE_READ', 'FINANCE_READ'], el: <InvoiceDetail /> },
  { to: '/work-orders/:id', perms: ['MANUFACTURING_READ'], el: <WorkOrderDetail /> },
  { to: '/journals/new', perms: ['FINANCE_WRITE'], el: <JournalEditor /> },
  { to: '/payroll/:id', perms: ['PAYROLL_READ'], el: <PayrollDetail /> },
  { to: '/account', el: <Account /> },
]

export default function App() {
  const [user, setUser] = useState(undefined) // undefined: not known yet, null: signed out
  const [startError, setStartError] = useState(null)
  const client = useQueryClient()

  const clear = useCallback(() => {
    client.clear() // the next user must not see cached data
    setUser(null)
  }, [client])

  useEffect(() => {
    setSignedOutHandler(clear)
    refresh().then(setUser, (e) => (e.status === 401 ? setUser(null) : setStartError(e)))
  }, [clear])

  if (startError) return <div className="center"><ErrorBox error={startError} /><Button onClick={() => location.reload()}>Try again</Button></div>
  if (user === undefined) return <Loading />
  if (user === null) return <Login onSignedIn={setUser} />
  return <Shell user={user} onSignedOut={clear} />
}

function Shell({ user, onSignedOut }) {
  const toast = useToast()
  const { pathname } = useLocation()
  const [menuFor, setMenuFor] = useState(null) // the menu closes by itself when the path changes
  const settings = useGet('/settings')

  const session = useMemo(() => ({
    user,
    settings: settings.data,
    can: (...permissions) => permissions.some((p) => user.permissions.includes(p)),
    signOut: () => logout().then(onSignedOut, (e) => toast(e.message, 'error')),
  }), [user, settings.data, onSignedOut, toast])

  if (settings.isError) return <div className="center"><ErrorBox error={settings.error} /></div>
  if (!settings.data) return <Loading />

  const visible = (item, section) => {
    const perms = item.perms ?? section?.perms
    return !perms || session.can(...perms)
  }
  const sections = SECTIONS.map((s) => ({ ...s, items: s.items.filter((i) => visible(i, s)) })).filter((s) => s.items.length)
  const routes = [...sections.flatMap((s) => s.items), ...HIDDEN.filter((h) => visible(h))]
  const menuOpen = menuFor === pathname

  return (
    <SessionContext value={session}>
      <div className={menuOpen ? 'shell menu-open' : 'shell'}>
        <button type="button" className="menu-btn" aria-expanded={menuOpen} onClick={() => setMenuFor(menuOpen ? null : pathname)}>☰ Menu</button>
        <aside className="sidebar">
          <div className="brand">{settings.data.companyName}</div>
          <nav aria-label="Main">
            {sections.map((s) => (
              <div key={s.title ?? 'home'} className="nav-group">
                {s.title && <h3>{s.title}</h3>}
                {s.items.map((i) => <NavLink key={i.to} to={i.to} end={i.to === '/'}>{i.label}</NavLink>)}
              </div>
            ))}
          </nav>
          <div className="sidebar-foot">
            <NavLink to="/account">{user.fullName}</NavLink>
            <div>
              <ThemeButton />
              <button type="button" className="link" onClick={session.signOut}>Sign out</button>
            </div>
          </div>
        </aside>
        <main>
          <Suspense fallback={<Loading />}>
            <Routes>
              {routes.map((r) => <Route key={r.to} path={r.to} element={r.el} />)}
              <Route path="/login" element={<Navigate to="/" replace />} />
              <Route path="*" element={<Page title="Page not found"><p>This page does not exist, or you have no access to it.</p></Page>} />
            </Routes>
          </Suspense>
        </main>
      </div>
    </SessionContext>
  )
}

function ThemeButton() {
  const isDark = () => (document.documentElement.dataset.theme ?? (matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light')) === 'dark'
  const [dark, setDark] = useState(isDark)
  return (
    <button type="button" className="link" onClick={() => {
      const theme = dark ? 'light' : 'dark'
      document.documentElement.dataset.theme = theme
      localStorage.setItem('erp-theme', theme)
      setDark(!dark)
    }}>
      {dark ? 'Light mode' : 'Dark mode'}
    </button>
  )
}
